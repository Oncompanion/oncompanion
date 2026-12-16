// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.events

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.se.oncompanion.domain.carecircle.CareSection
import com.github.se.oncompanion.domain.carecircle.CaregiverEditSession
import com.github.se.oncompanion.domain.carecircle.CaregiverName
import com.github.se.oncompanion.domain.carecircle.ObserveCareSection
import com.github.se.oncompanion.domain.carecircle.ResolveSectionAccess
import com.github.se.oncompanion.domain.notification.NotifyThePatient
import com.github.se.oncompanion.domain.notification.markSeenWhileShown
import com.github.se.oncompanion.domain.notification.unseenAmong
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.auth.signedInUid
import com.github.se.oncompanion.model.carecircle.CareCircleRepository
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.addedByName
import com.github.se.oncompanion.model.carecircle.observeMemberNames
import com.github.se.oncompanion.model.event.Event
import com.github.se.oncompanion.model.event.EventRegistration
import com.github.se.oncompanion.model.event.EventRegistrationRepository
import com.github.se.oncompanion.model.event.EventRegistrationRepositoryProvider
import com.github.se.oncompanion.model.event.EventRepository
import com.github.se.oncompanion.model.event.EventRepositoryProvider
import com.github.se.oncompanion.model.event.webLinkOrNull
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.notification.NotificationRepository
import com.github.se.oncompanion.model.notification.NotificationRepositoryProvider
import com.github.se.oncompanion.model.user.UserProfileRepository
import com.github.se.oncompanion.model.user.UserProfileRepositoryProvider
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the event page offers about the patient's registration with the organizer. */
enum class RegistrationStatus {
  /** Not known yet. */
  LOADING,
  /** Not confirmed, and the event hasn't started: the patient can confirm. */
  CAN_CONFIRM,
  /** Confirmed, until a day after the event: the patient can remove it. */
  CONFIRMED,
  /**
   * Not confirmed, or confirmed but more than a day after the event, and the event has started:
   * nothing can be confirmed.
   */
  CLOSED,
  /** The registration couldn't be read or changed. */
  ERROR,
  /**
   * The patient a caregiver follows doesn't share Events with them: the page says so, so the
   * caregiver doesn't take it for "not registered".
   */
  NOT_SHARED,
  /** Nothing is shown about it: the caregiver has no access to the patient anymore. */
  HIDDEN,
}

/**
 * What the event detail screen shows.
 *
 * @property event the event, once loaded; null once loaded means no event has this id
 * @property isLoading true until the event is loaded
 * @property hasError true if the event couldn't be loaded
 * @property registration what the screen offers about the patient's registration
 * @property isConfirmingRemoval the viewer asked to remove the confirmation and has yet to decide
 * @property caregiverCanConfirm a caregiver the patient lets confirm events may confirm the
 *   registration for them
 * @property caregiverCanRemove whether the patient lets the caregiver remove confirmations
 * @property addedByName who confirmed it, if a caregiver did: for the patient, the name they gave
 *   that member in their circle
 */
data class EventDetailUiState(
    val event: Event? = null,
    val isLoading: Boolean = true,
    val hasError: Boolean = false,
    val registration: RegistrationStatus = RegistrationStatus.LOADING,
    val isConfirmingRemoval: Boolean = false,
    val caregiverCanConfirm: Boolean = false,
    val addedByName: String? = null,
    val caregiverCanRemove: Boolean = false,
) {
  /**
   * Whether the viewer only looks: a caregiver the patient doesn't let confirm events.
   * [caregiverOf] is the followed patient's first name, null for the patient.
   */
  fun isReadOnly(caregiverOf: String?) = caregiverOf != null && !caregiverCanConfirm

  /** Whether a patient, or a caregiver they allow, can remove the confirmation. */
  fun canRemove(caregiverOf: String?) =
      !isReadOnly(caregiverOf) && (caregiverOf == null || caregiverCanRemove)

  /** Whether the dock has a button for this user: without one, the page has no dock. */
  fun hasActions(event: Event, caregiverOf: String?) =
      webLinkOrNull(event.websiteUrl) != null ||
          when (registration) {
            RegistrationStatus.CAN_CONFIRM,
            RegistrationStatus.CLOSED,
            RegistrationStatus.ERROR -> !isReadOnly(caregiverOf)
            RegistrationStatus.CONFIRMED -> canRemove(caregiverOf)
            RegistrationStatus.LOADING,
            RegistrationStatus.NOT_SHARED,
            RegistrationStatus.HIDDEN -> false
          }
}

/**
 * Loads one of the Ligue's events for its detail screen, with whether the patient confirmed their
 * registration for it: the signed-in patient, or the patient a caregiver follows when they share
 * Events. Caregiver actions depend on the patient’s Events permissions. A caregiver's confirmation
 * also tells the patient, in their "Your circle" sheet.
 *
 * @param patientUid the followed patient in caregiver mode, null for the user's own registration
 * @param clock the current time, in the time zone the event's times are given in
 * @property notifications where the patient is told of a registration a caregiver confirmed for
 *   them, and whose news about it the patient's page marks seen
 */
class EventDetailViewModel(
    private val eventId: String,
    private val repository: EventRepository = EventRepositoryProvider.repository,
    private val registrationRepository: EventRegistrationRepository =
        EventRegistrationRepositoryProvider.repository,
    private val authRepository: AuthRepository = AuthRepositoryProvider.repository,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val patientUid: String? = null,
    resolveSection: ResolveSectionAccess = ResolveSectionAccess(auth = authRepository),
    private val careCircleRepository: CareCircleRepository =
        CareCircleRepositoryProvider.repository,
    profileRepository: UserProfileRepository = UserProfileRepositoryProvider.repository,
    private val notifications: NotificationRepository = NotificationRepositoryProvider.repository,
) : ViewModel() {

  private val notifyThePatient = NotifyThePatient(notifications)

  private val observeSection = ObserveCareSection(resolveSection)

  private val caregiverName = CaregiverName(profileRepository, authRepository)

  private val _uiState = MutableStateFlow(EventDetailUiState())
  val uiState: StateFlow<EventDetailUiState> = _uiState.asStateFlow()

  private var registrationObservation: Job? = null

  /**
   * The loaded event and whether the patient confirmed it, to recompute the status as time passes.
   */
  private var lastRegistration: Pair<Event, Boolean>? = null

  /** Whose registration the current viewer may remove. */
  private var editableOwner: RemovalOwner? = null

  private data class RemovalOwner(val ownerUid: String, val caregiverUid: String?)

  /**
   * Whose registration may be confirmed, once known: the user's own, or the followed patient's when
   * they let the caregiver confirm events.
   */
  private var confirmableOwner: String? = null

  /** A caregiver's confirmation being signed, so repeated taps save only one. */
  private var signing: Job? = null
  private val confirmationAccess = CaregiverEditSession()

  /** The caregiver's permission to remove, as confirmations follow [confirmationAccess]. */
  private val removalAccess = CaregiverEditSession()

  init {
    loadEvent()
  }

  /** Loads (or, after an error, reloads) the event, then observes the patient's registration. */
  fun loadEvent() {
    registrationObservation?.cancel()
    confirmationAccess.invalidate()
    removalAccess.invalidate()
    signing?.cancel()
    lastRegistration = null
    editableOwner = null
    confirmableOwner = null
    _uiState.value = EventDetailUiState()
    viewModelScope.launch {
      // Null when the event no longer exists: the page then says it wasn't found
      val event: Event? =
          try {
            repository.getEvent(eventId)
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            Log.e(TAG, "Failed to load event $eventId", e)
            _uiState.value = EventDetailUiState(isLoading = false, hasError = true)
            return@launch
          }
      _uiState.value = EventDetailUiState(event = event, isLoading = false)
      if (event != null) observeRegistration(event)
    }
  }

  /**
   * Saves that the patient registered with the organizer. Only offered before the event starts; the
   * page then shows the confirmation once it is saved on the device.
   */
  fun confirmRegistration() {
    // The event may have started since the status was last computed
    refreshStatus()
    val owner = confirmableOwner
    if (_uiState.value.registration != RegistrationStatus.CAN_CONFIRM || owner == null) return
    if (patientUid == null) {
      changeRegistration("confirm", owner) { uid -> registrationRepository.confirm(uid, eventId) }
      return
    }
    // A caregiver signs it with their first name, read once per confirmation
    if (signing?.isActive == true) return
    val caregiverUid = authRepository.signedInUid(TAG) ?: return
    val attempt = confirmationAccess.generation
    signing = viewModelScope.launch {
      if (!confirmationAccess.permits(caregiverUid, attempt)) return@launch
      val name = caregiverName(caregiverUid)
      val by = EventRegistration(caregiverUid, name)
      if (
          !confirmationAccess.permitsCurrent(authRepository.signedInUid(TAG), caregiverUid, attempt)
      )
          return@launch
      // The patient may have taken the permission away, or confirmed it, while the name was read
      refreshStatus()
      if (
          confirmableOwner != owner || _uiState.value.registration != RegistrationStatus.CAN_CONFIRM
      )
          return@launch
      val confirmed =
          changeRegistration("confirm", owner) { uid ->
            registrationRepository.confirm(uid, eventId, by)
          }
      // Once it is saved on the device, as for an added item: the rules check it exists
      if (confirmed) {
        notifyThePatient(owner, NotificationKind.EVENT_CONFIRMED, eventId, caregiverUid, name)
      }
    }
  }

  /**
   * While the patient's page shows their registration, marks as seen their news about it, until the
   * returned job is cancelled: a caregiver confirmed it, while it shows as confirmed; a caregiver
   * removed it, while it shows as not confirmed. A removal's news can reach the phone before the
   * removal itself, so it is only marked once the page shows the registration gone. Nothing while
   * the registration isn't known, and nothing for a caregiver, whose news is never about the
   * patient's registration. The screen runs it while it is shown.
   */
  fun markSeenWhileShown(): Job = viewModelScope.launch {
    if (patientUid == null) {
      val confirmed = CircleNotification.idOf(NotificationKind.EVENT_CONFIRMED, eventId)
      val removed = CircleNotification.idOf(NotificationKind.REGISTRATION_REMOVED, eventId)
      notifications.markSeenWhileShown(
          notifications.unseenAmong(
              authRepository,
              uiState.map { state ->
                when (state.registration) {
                  RegistrationStatus.CONFIRMED -> setOf(confirmed)
                  RegistrationStatus.CAN_CONFIRM,
                  RegistrationStatus.CLOSED -> setOf(removed)
                  else -> emptySet()
                }
              },
          )
      )
    }
  }

  /**
   * Recomputes the registration status at the current time, e.g. once the event has started (the
   * screen calls it each time it comes back).
   */
  fun refreshStatus() {
    lastRegistration?.let { (event, isRegistered) ->
      showRegistration(statusOf(event, isRegistered))
    }
  }

  /** Asks the viewer to confirm removal before [removeRegistration] writes anything. */
  fun requestRemoval() {
    _uiState.update {
      if (it.registration == RegistrationStatus.CONFIRMED && editableOwner != null)
          it.copy(isConfirmingRemoval = true)
      else it
    }
  }

  /** Closes the removal confirmation and keeps the patient's confirmation. */
  fun cancelRemoval() {
    _uiState.update { it.copy(isConfirmingRemoval = false) }
  }

  /**
   * Removes the patient's confirmation, once they confirmed the removal. It doesn't cancel anything
   * with the organizer. A caregiver's removal tells the patient in the same write, signed with
   * their first name.
   */
  fun removeRegistration() {
    refreshStatus()
    val owner = editableOwner ?: return
    // Authentication can change before the registration observer clears the previous owner.
    if (patientUid != null && authRepository.signedInUid(TAG) != owner.caregiverUid) return
    val state = _uiState.value
    if (!state.isConfirmingRemoval || state.registration != RegistrationStatus.CONFIRMED) return
    _uiState.update { it.copy(isConfirmingRemoval = false) }
    val caregiverUid = owner.caregiverUid
    if (caregiverUid == null) {
      changeRegistration("remove", owner.ownerUid) { uid ->
        registrationRepository.remove(uid, eventId)
      }
      return
    }
    val attempt = removalAccess.generation
    viewModelScope.launch {
      val name = caregiverName(caregiverUid)
      // The patient may have taken the permission away (even if they gave it back), the account
      // changed, or the registration was removed, meanwhile
      refreshStatus()
      if (
          !removalAccess.permitsCurrent(authRepository.signedInUid(TAG), caregiverUid, attempt) ||
              editableOwner != owner ||
              _uiState.value.registration != RegistrationStatus.CONFIRMED
      )
          return@launch
      val notice =
          CircleNotification(
              kind = NotificationKind.REGISTRATION_REMOVED,
              itemId = eventId,
              actorUid = caregiverUid,
              actorFirstName = name,
              // Ignored: the server sets it
              createdAt = Instant.now(),
          )
      changeRegistration("remove", owner.ownerUid) { uid ->
        registrationRepository.remove(uid, eventId, notice)
      }
    }
  }

  /**
   * Shows the registration of whoever [observeSection] says the page shows, and follows changes:
   * signing out, or the patient no longer sharing Events, hides the previous person's registration.
   */
  private fun observeRegistration(event: Event) {
    registrationObservation = viewModelScope.launch {
      observeSection(CarePermission.EVENTS, patientUid, ::registrationOf).collect { section ->
        showRegistration(statusOf(event, section))
      }
    }
  }

  /**
   * [ownerUid]'s registration, with who confirmed it as the patient named them in their circle (a
   * caregiver sees the stored name instead).
   */
  private fun registrationOf(ownerUid: String): Flow<ShownRegistration> {
    val registration = registrationRepository.observeRegistration(ownerUid, eventId)
    if (patientUid != null) {
      return registration.map { ShownRegistration(ownerUid, it, it?.addedByName) }
    }
    return registration.combine(careCircleRepository.observeMemberNames(ownerUid)) { it, names ->
      ShownRegistration(ownerUid, it, it?.let { addedByName(it.addedBy, it.addedByName, names) })
    }
  }

  /** What [section] lets the page show about [event]'s registration. */
  private fun statusOf(
      event: Event,
      section: CareSection<ShownRegistration>,
  ): RegistrationStatus {
    val actor = if (patientUid == null) null else authRepository.signedInUid(TAG)
    if (actor != null && section is CareSection.Shown && section.canAdd) {
      confirmationAccess.grant(actor)
    } else {
      confirmationAccess.invalidate()
      signing?.cancel()
    }
    if (actor != null && section is CareSection.Shown && section.canEditEntries) {
      removalAccess.grant(actor)
    } else {
      removalAccess.invalidate()
    }
    if (section !is CareSection.Shown) {
      // Another person's registration never shows, and nothing can be changed, until it is read
      lastRegistration = null
      editableOwner = null
      confirmableOwner = null
      _uiState.update {
        it.copy(caregiverCanConfirm = false, caregiverCanRemove = false, addedByName = null)
      }
    }
    return when (section) {
      is CareSection.Loading -> RegistrationStatus.LOADING
      // A patient who isn't signed in can't confirm anything
      CareSection.NoAccess ->
          if (patientUid == null) RegistrationStatus.ERROR else RegistrationStatus.HIDDEN
      CareSection.NotShared -> RegistrationStatus.NOT_SHARED
      is CareSection.Failed -> RegistrationStatus.ERROR
      is CareSection.Shown -> {
        val (ownerUid, registration, addedByName) = section.data
        val isRegistered = registration != null
        lastRegistration = event to isRegistered
        // Each action follows the corresponding Events permission.
        editableOwner =
            RemovalOwner(ownerUid, actor).takeIf {
              section.canEditEntries && (patientUid == null || actor != null)
            }
        confirmableOwner = ownerUid.takeIf { section.canAdd }
        _uiState.update {
          it.copy(
              caregiverCanConfirm = patientUid != null && section.canAdd,
              caregiverCanRemove = patientUid != null && section.canEditEntries,
              addedByName = addedByName,
          )
        }
        statusOf(event, isRegistered)
      }
    }
  }

  /**
   * Shows [status]. The removal confirmation only stays open while there is a confirmation to
   * remove, e.g. not once it was removed on another device.
   */
  private fun showRegistration(status: RegistrationStatus) {
    _uiState.update {
      it.copy(
          registration = status,
          isConfirmingRemoval =
              it.isConfirmingRemoval &&
                  status == RegistrationStatus.CONFIRMED &&
                  editableOwner != null,
      )
    }
  }

  /**
   * Runs [change] for [owner], whose registration this is; the observation then shows the new
   * status. Returns whether it was saved on the device; if it fails, shows the error.
   */
  private fun changeRegistration(
      action: String,
      owner: String,
      change: (uid: String) -> Unit,
  ): Boolean =
      try {
        change(owner)
        true
      } catch (e: Exception) {
        Log.e(TAG, "Failed to $action the registration for event $eventId", e)
        showError()
        false
      }

  /** Shows the registration error, which coming back to the screen doesn't hide. */
  private fun showError() {
    lastRegistration = null
    showRegistration(RegistrationStatus.ERROR)
  }

  /**
   * A confirmation stays shown until a day after the event ends (or starts, when its end isn't
   * known), then the page treats it as if there were none.
   */
  private fun statusOf(event: Event, isRegistered: Boolean): RegistrationStatus {
    val now = LocalDateTime.now(clock)
    val confirmationShownUntil = (event.endDateTime ?: event.startDateTime) + CONFIRMATION_KEPT
    return when {
      isRegistered && !now.isAfter(confirmationShownUntil) -> RegistrationStatus.CONFIRMED
      now.isBefore(event.startDateTime) -> RegistrationStatus.CAN_CONFIRM
      else -> RegistrationStatus.CLOSED
    }
  }

  /** Whose registration is shown, the registration if any, and who confirmed it. */
  private data class ShownRegistration(
      val ownerUid: String,
      val registration: EventRegistration?,
      val addedByName: String?,
  )

  private companion object {
    const val TAG = "EventDetailViewModel"

    /** How long after an event its confirmation stays shown. */
    val CONFIRMATION_KEPT: Duration = Duration.ofHours(24)
  }
}
