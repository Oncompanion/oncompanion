// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.appointment

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.se.oncompanion.domain.carecircle.CareSection
import com.github.se.oncompanion.domain.carecircle.CaregiverEditSession
import com.github.se.oncompanion.domain.carecircle.CaregiverName
import com.github.se.oncompanion.domain.carecircle.ObserveCareSection
import com.github.se.oncompanion.domain.carecircle.ResolveSectionAccess
import com.github.se.oncompanion.domain.notification.NotifyThePatient
import com.github.se.oncompanion.model.appointment.Appointment
import com.github.se.oncompanion.model.appointment.AppointmentReminder
import com.github.se.oncompanion.model.appointment.AppointmentRepository
import com.github.se.oncompanion.model.appointment.AppointmentRepositoryProvider
import com.github.se.oncompanion.model.appointment.AppointmentType
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.auth.signedInUid
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.notification.NotificationRepository
import com.github.se.oncompanion.model.notification.NotificationRepositoryProvider
import com.github.se.oncompanion.model.user.UserProfileRepository
import com.github.se.oncompanion.model.user.UserProfileRepositoryProvider
import com.github.se.oncompanion.ui.common.SavePhase
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Immediate failures that keep the draft available for correction or retry. */
enum class AppointmentFormError {
  NOT_SIGNED_IN,
  SAVE_FAILED,
}

/** Whether an existing appointment can be corrected using the shared form. */
enum class AppointmentFormLoad {
  READY,
  LOADING,
  UNAVAILABLE,
  NOT_SIGNED_IN,
  FAILED,
}

/**
 * Patient-entered values, including incomplete input that must never become a saved appointment.
 *
 * @property date the day of the appointment
 * @property zoneId the time zone [date] and [time] are in
 * @property title what the appointment is (e.g. "Oncology check-up")
 * @property time when it starts, or `null` until the patient picks it
 * @property location where it takes place, if the patient enters it
 * @property type the kind of appointment
 * @property notes the patient's notes, if any
 * @property reminder how long before the appointment the patient is reminded, or `NONE` for no
 *   reminder
 * @property titleTouched the title was ever changed: a blank title only shows as an error then
 * @property chosenOffset the UTC offset the patient chose for a time that happens twice, when the
 *   clocks go back; `null` when [time] has only one
 * @property save where saving is
 * @property savedAt when the saved appointment starts, once [save] is [SavePhase.SAVED]
 * @property completionHandled the screen already reacted to the save, so it doesn't twice
 * @property error why the last save failed, if it did
 * @property isEditing the form corrects a saved appointment instead of adding one
 * @property discardedDraft unsaved add input was cleared when access changed
 * @property isAddingForPatient whether this creates an entry under live caregiver add access
 * @property load where reading the appointment to correct is; [AppointmentFormLoad.READY] for a new
 *   one
 */
data class AppointmentFormUiState(
    val date: LocalDate,
    val zoneId: ZoneId,
    val title: String = "",
    val time: LocalTime? = null,
    val location: String = "",
    val type: AppointmentType = AppointmentType.OTHER,
    val notes: String = "",
    val reminder: AppointmentReminder = AppointmentReminder.ONE_HOUR,
    val titleTouched: Boolean = false,
    val chosenOffset: ZoneOffset? = null,
    val save: SavePhase = SavePhase.EDITING,
    val savedAt: Instant? = null,
    val completionHandled: Boolean = false,
    val error: AppointmentFormError? = null,
    val isEditing: Boolean = false,
    val isAddingForPatient: Boolean = false,
    val discardedDraft: Boolean = false,
    val load: AppointmentFormLoad = AppointmentFormLoad.READY,
) {
  /** Valid offsets distinguish ordinary times, missing spring times and repeated autumn times. */
  val offsets: List<ZoneOffset>
    get() = time?.let { zoneId.rules.getValidOffsets(date.atTime(it)) }.orEmpty()

  /** Only an explicitly resolved local time can be recorded as an instant. */
  val instant: Instant?
    get() = time?.let { value ->
      val offset = offsets.singleOrNull() ?: chosenOffset?.takeIf { it in offsets }
      offset?.let { date.atTime(value).toInstant(it) }
    }

  /** Saving and completed forms cannot be edited or submitted again. */
  val editable: Boolean
    get() = load == AppointmentFormLoad.READY && save == SavePhase.EDITING

  /** Whether the stored title would exceed the appointment schema's limit after trimming. */
  val titleTooLong: Boolean
    get() = title.trim().length > Appointment.MAX_TITLE_LENGTH

  /** Whether the stored location would exceed the appointment schema's limit after trimming. */
  val locationTooLong: Boolean
    get() = location.trim().length > Appointment.MAX_LOCATION_LENGTH

  /** Whether the stored notes would exceed the appointment schema's limit after trimming. */
  val notesTooLong: Boolean
    get() = notes.trim().length > Appointment.MAX_NOTES_LENGTH

  /** All patient input fits the existing appointment schema and resolves to a real time. */
  val canSave: Boolean
    get() =
        editable &&
            title.isNotBlank() &&
            !titleTooLong &&
            !locationTooLong &&
            !notesTooLong &&
            instant?.let {
              it >= Appointment.MIN_SCHEDULED_AT && it <= Appointment.MAX_SCHEDULED_AT
            } == true
}

/**
 * Creates or corrects a confirmed appointment locally; navigation remains outside this ViewModel.
 *
 * In caregiver mode, it adds the appointment to the planning of [patientUid], signed with the
 * caregiver's uid and first name; the rules only accept it if the patient lets them add
 * appointments. It edits one of the patient's the same way, signed as its last editor, if the
 * patient lets them edit and delete in Planning. A new appointment a caregiver adds also tells the
 * patient, in their "Your circle" sheet; an edit doesn't.
 *
 * @property zoneId the time zone the form's days and times are in
 * @param patientUid in caregiver mode, the patient whose planning gets the new or edited
 *   appointment; null for the user's own
 * @param profileRepository the caregiver's profile, for the first name the appointment is signed
 *   with
 * @param notificationRepository where the patient is told of an appointment a caregiver added or
 *   edited for them
 */
class AppointmentFormViewModel(
    private val initialDate: LocalDate,
    val zoneId: ZoneId = ZoneId.systemDefault(),
    private val repository: AppointmentRepository = AppointmentRepositoryProvider.repository,
    private val authRepository: AuthRepository = AuthRepositoryProvider.repository,
    private val appointmentId: String? = null,
    private val patientUid: String? = null,
    profileRepository: UserProfileRepository = UserProfileRepositoryProvider.repository,
    notificationRepository: NotificationRepository = NotificationRepositoryProvider.repository,
    resolveSection: ResolveSectionAccess = ResolveSectionAccess(),
) : ViewModel() {
  /** The first name a caregiver's appointment is signed with. */
  private val caregiverName = CaregiverName(profileRepository, authRepository)

  private val notifyThePatient = NotifyThePatient(notificationRepository)

  private val caregiverForm = patientUid != null
  /** The demo build fills in a new appointment, starting at least 30 minutes from now. */
  private val demoStart = com.github.se.oncompanion.demo.DemoBuild.appointmentStart(zoneId)
  private val state = MutableStateFlow(emptyState(initialDate))
  /** Draft and load/save feedback, shared by creation and editing. */
  val uiState = state.asStateFlow()
  private val editAccess = CaregiverEditSession()
  private val observeSection = ObserveCareSection(resolveSection)
  private var session = 0
  private var ownerUid = runCatching { authRepository.currentUser?.uid }.getOrNull()

  private var authentication: Job? = null
  private var observation: Job? = null
  private var original: Appointment? = null

  init {
    observeAuthentication()
  }

  private fun emptyState(date: LocalDate) =
      AppointmentFormUiState(
          if (appointmentId == null) demoStart.toLocalDate() else date,
          zoneId,
          title =
              if (appointmentId == null) com.github.se.oncompanion.demo.DemoBuild.APPOINTMENT_TITLE
              else "",
          time = if (appointmentId == null) demoStart.toLocalTime() else null,
          location =
              if (appointmentId == null)
                  com.github.se.oncompanion.demo.DemoBuild.APPOINTMENT_LOCATION
              else "",
          type = if (appointmentId == null) AppointmentType.CONSULTATION else AppointmentType.OTHER,
          isEditing = appointmentId != null,
          load =
              if (appointmentId == null && !caregiverForm) AppointmentFormLoad.READY
              else AppointmentFormLoad.LOADING,
          isAddingForPatient = caregiverForm && appointmentId == null,
      )

  private fun observeAuthentication() {
    authentication?.cancel()
    authentication = viewModelScope.launch {
      flow { emitAll(authRepository.observeCurrentUser()) }
          .map { it?.uid }
          .distinctUntilChanged()
          .catch { resetOwner(null) }
          .collect { uid ->
            if (uid != ownerUid) resetOwner(uid)
            if (caregiverForm || appointmentId != null) observeAppointment(uid, appointmentId)
          }
    }
  }

  private fun resetOwner(uid: String?) {
    session++
    editAccess.invalidate()
    ownerUid = uid
    observation?.cancel()
    original = null
    state.value =
        emptyState(initialDate)
            .copy(
                load =
                    if ((caregiverForm || appointmentId != null) && uid == null)
                        AppointmentFormLoad.NOT_SIGNED_IN
                    else emptyState(initialDate).load,
            )
  }

  /** Retries loading an existing appointment without replacing an edited draft. */
  fun load() {
    if ((!caregiverForm && appointmentId == null) || state.value.save != SavePhase.EDITING) return
    if (caregiverForm) clearCaregiverDraft(AppointmentFormLoad.LOADING)
    else state.update { it.copy(load = AppointmentFormLoad.LOADING) }
    observeAuthentication()
  }

  private fun observeAppointment(uid: String?, id: String?) {
    observation?.cancel()
    if (uid == null) {
      state.update { it.copy(load = AppointmentFormLoad.NOT_SIGNED_IN) }
      return
    }
    if (caregiverForm) {
      observeCaregiverAppointment(uid, id)
      return
    }
    val attempt = session
    observation = viewModelScope.launch {
      // A caregiver edits the patient's appointment
      val owner = patientUid ?: uid
      flow { emitAll(repository.observeAppointment(owner, checkNotNull(id))) }
          .catch {
            if (isCurrentAttempt(uid, attempt))
                state.update { it.copy(load = AppointmentFormLoad.FAILED) }
          }
          .collect { saved -> if (isCurrentAttempt(uid, attempt)) show(saved) }
    }
  }

  private fun observeCaregiverAppointment(uid: String, id: String?) {
    observation = viewModelScope.launch {
      observeSection(CarePermission.PLANNING, patientUid) { owner ->
            if (id == null) flowOf(null) else repository.observeAppointment(owner, id)
          }
          .collect { section ->
            if (authRepository.signedInUid("AppointmentForm") == uid)
                applyCaregiverAccess(uid, id, section)
          }
    }
  }

  private fun applyCaregiverAccess(uid: String, id: String?, section: CareSection<Appointment?>) {
    when (section) {
      is CareSection.Shown -> showCaregiverDraft(uid, id, section)
      is CareSection.Loading ->
          if (id != null || !section.accessKnown || !section.canAdd)
              clearCaregiverDraft(AppointmentFormLoad.LOADING)
      is CareSection.Failed -> clearCaregiverDraft(AppointmentFormLoad.FAILED)
      else -> clearCaregiverDraft(AppointmentFormLoad.UNAVAILABLE)
    }
  }

  private fun showCaregiverDraft(
      uid: String,
      id: String?,
      section: CareSection.Shown<Appointment?>,
  ) {
    if (id == null && section.canAdd) {
      editAccess.grant(uid)
      state.update { it.copy(load = AppointmentFormLoad.READY, discardedDraft = false) }
    } else if (id != null && section.canEditEntries && section.data != null) {
      editAccess.grant(uid)
      show(section.data)
    } else clearCaregiverDraft(AppointmentFormLoad.UNAVAILABLE)
  }

  // A new grant must start from the saved appointment instead of the discarded draft.
  private fun clearCaregiverDraft(load: AppointmentFormLoad) {
    editAccess.invalidate()
    original = null
    val old = state.value
    val discarded =
        old.discardedDraft ||
            (old.isAddingForPatient &&
                (old.title.isNotBlank() ||
                    old.notes.isNotBlank() ||
                    old.location.isNotBlank() ||
                    old.time != null ||
                    old.date != initialDate ||
                    old.type != emptyState(initialDate).type ||
                    old.reminder != emptyState(initialDate).reminder))
    state.value = emptyState(initialDate).copy(load = load, discardedDraft = discarded)
  }

  private fun show(saved: Appointment?) {
    val draft = state.value
    if (draft.save == SavePhase.SAVED) return
    if (saved == null) {
      state.update { it.copy(load = AppointmentFormLoad.UNAVAILABLE) }
      return
    }
    if (draft.save == SavePhase.SAVING) return
    if (original == null || draft.matches(requireNotNull(original))) {
      val local = saved.scheduledAt.atZone(zoneId)
      original = saved
      state.value =
          AppointmentFormUiState(
              local.toLocalDate(),
              zoneId,
              title = saved.title,
              time = local.toLocalTime(),
              location = saved.location.orEmpty(),
              type = saved.type,
              notes = saved.notes.orEmpty(),
              reminder = saved.reminder,
              chosenOffset = local.offset,
              isEditing = true,
          )
    } else state.update { it.copy(load = AppointmentFormLoad.READY, discardedDraft = false) }
  }

  private fun AppointmentFormUiState.matches(saved: Appointment) =
      title == saved.title &&
          instant == saved.scheduledAt &&
          type == saved.type &&
          location == saved.location.orEmpty() &&
          notes == saved.notes.orEmpty() &&
          reminder == saved.reminder

  /** Keeps title input, marking a missing name after the patient edits it. */
  fun onTitleChange(value: String) = edit { it.copy(title = value, titleTouched = true) }

  /** Chooses a calendar date without silently resolving a repeated local time. */
  fun onDateChange(value: LocalDate) = edit {
    if (it.date == value) it else it.copy(date = value, chosenOffset = null)
  }

  /** Chooses an exact time, clearing any offset selected for an earlier value. */
  fun onTimeChange(value: LocalTime) = edit {
    if (it.time == value) it else it.copy(time = value, chosenOffset = null)
  }

  /** Keeps manually entered location text; overlong values remain visible for correction. */
  fun onLocationChange(value: String) = edit { it.copy(location = value) }

  /** Records the category selected by the patient. */
  fun onTypeChange(value: AppointmentType) = edit { it.copy(type = value) }

  /** Records the single reminder choice without requesting notification permission. */
  fun onReminderChange(value: AppointmentReminder) = edit { it.copy(reminder = value) }

  /** Keeps optional patient notes without rewriting their content. */
  fun onNotesChange(value: String) = edit { it.copy(notes = value) }

  /** Resolves a repeated clock time using one of its actual offsets. */
  fun onOffsetChange(value: ZoneOffset) = edit {
    if (value in it.offsets) it.copy(chosenOffset = value) else it
  }

  /** Dismisses a displayed immediate-save error. */
  fun clearError() {
    state.update { it.copy(error = null) }
  }

  /** Marks navigation as delivered so recreation cannot return from the form twice. */
  fun onCompletionHandled(): Boolean {
    val saved = state.value
    val uid = ownerUid ?: return false
    if (
        saved.savedAt == null ||
            saved.completionHandled ||
            !isCurrentAttempt(uid, mutationAttempt())
    )
        return false
    state.update { it.copy(completionHandled = true) }
    return true
  }

  /** Enqueues exactly one valid appointment, retaining the draft if an immediate write fails. */
  fun save() {
    val draft = state.value
    if (!draft.canSave) return
    val uid = validatedOwner() ?: return
    val attempt = mutationAttempt()
    if (!isCurrentAttempt(uid, attempt)) return
    val appointment = draft.toAppointment()
    state.update { it.copy(save = SavePhase.SAVING, error = null) }
    viewModelScope.launch { writeAppointment(uid, appointment, attempt) }
  }

  // Authentication can change before observer delivery; reject the old patient's draft.
  private fun validatedOwner(): String? {
    val uid = runCatching { authRepository.currentUser?.uid }.getOrNull()
    if (uid != ownerUid) {
      resetOwner(uid)
      state.update { it.copy(error = AppointmentFormError.NOT_SIGNED_IN) }
      return null
    }
    if (uid == null) state.update { it.copy(error = AppointmentFormError.NOT_SIGNED_IN) }
    return uid
  }

  private fun AppointmentFormUiState.toAppointment() =
      Appointment(
          id = original?.id.orEmpty(),
          createdAt = original?.createdAt,
          reminder = reminder,
          title = title.trim(),
          scheduledAt = requireNotNull(instant),
          type = type,
          location = location.trim().ifEmpty { null },
          notes = notes.trim().ifEmpty { null },
      )

  private fun mutationAttempt() = if (caregiverForm) editAccess.generation else session

  private fun isCurrentAttempt(uid: String, attempt: Int) =
      runCatching { authRepository.currentUser?.uid }.getOrNull() == uid &&
          if (caregiverForm) editAccess.permits(uid, attempt) else attempt == session

  // Only the session that submitted the write may receive its completion.
  private suspend fun writeAppointment(uid: String, appointment: Appointment, attempt: Int) {
    try {
      if (!isCurrentAttempt(uid, attempt) || !store(uid, appointment, attempt)) return
      if (isCurrentAttempt(uid, attempt))
          state.update {
            // Done only if the form still shows its appointment (e.g. it wasn't deleted meanwhile)
            val done = it.load == AppointmentFormLoad.READY
            it.copy(
                save = if (done) SavePhase.SAVED else SavePhase.EDITING,
                savedAt = appointment.scheduledAt.takeIf { done },
            )
          }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      if (isCurrentAttempt(uid, attempt))
          state.update {
            it.copy(save = SavePhase.EDITING, error = AppointmentFormError.SAVE_FAILED)
          }
    }
  }

  /**
   * Adds or updates [appointment] in the planning it belongs to. A caregiver's goes in the
   * patient's planning, signed with who added or edited it, and tells the patient once saved.
   * Returns false, writing nothing, if the account changed while the caregiver's name was read.
   */
  private suspend fun store(uid: String, appointment: Appointment, attempt: Int): Boolean {
    val patient = patientUid
    if (patient == null) {
      // The patient's own appointment is news to nobody
      if (appointmentId != null) repository.updateAppointment(uid, appointment)
      else repository.addAppointment(uid, appointment)
      return true
    }
    val name = caregiverName(uid)
    // Reading the name can take a while: the account may have changed meanwhile
    currentCoroutineContext().ensureActive()
    if (!isCurrentAttempt(uid, attempt)) return false
    if (appointmentId != null) {
      val edited = appointment.copy(editedBy = uid, editedByName = name)
      notifyThePatient.saveThenNotify(patient, NotificationKind.APPOINTMENT_EDITED, uid, name) {
        repository.updateAppointment(patient, edited)
        appointmentId
      }
    } else {
      val added = appointment.copy(addedBy = uid, addedByName = name)
      notifyThePatient.saveThenNotify(patient, NotificationKind.APPOINTMENT_ADDED, uid, name) {
        repository.addAppointment(patient, added)
      }
    }
    return true
  }

  private fun edit(change: (AppointmentFormUiState) -> AppointmentFormUiState) {
    state.update { if (it.editable) change(it).copy(error = null) else it }
  }
}
