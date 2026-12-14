// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.appointment

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.se.oncompanion.domain.carecircle.CareSection
import com.github.se.oncompanion.domain.carecircle.CaregiverName
import com.github.se.oncompanion.domain.carecircle.ObserveCareSection
import com.github.se.oncompanion.domain.carecircle.ResolveCareCircleAccess
import com.github.se.oncompanion.domain.carecircle.ResolveSectionAccess
import com.github.se.oncompanion.domain.carecircle.SectionAccess
import com.github.se.oncompanion.domain.symptom.GenerateAppointmentSummary
import com.github.se.oncompanion.domain.symptom.SummaryPeriod
import com.github.se.oncompanion.domain.symptom.SummaryRange
import com.github.se.oncompanion.model.appointment.Appointment
import com.github.se.oncompanion.model.appointment.AppointmentRepository
import com.github.se.oncompanion.model.appointment.AppointmentRepositoryProvider
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CareCircleRepository
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.addedByName
import com.github.se.oncompanion.model.carecircle.observeMemberNames
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.symptom.SymptomRepository
import com.github.se.oncompanion.model.symptom.SymptomRepositoryProvider
import com.github.se.oncompanion.model.user.UserProfileRepository
import com.github.se.oncompanion.model.user.UserProfileRepositoryProvider
import com.github.se.oncompanion.ui.common.DeleteConfirmation
import com.github.se.oncompanion.ui.common.DeletePhase
import com.github.se.oncompanion.ui.common.HasDeletePhase
import java.time.Clock
import java.time.Instant
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Exclusive states prevent old appointment content from remaining visible after a read failure. */
sealed interface AppointmentDetailUiState : HasDeletePhase {
  override val delete: DeletePhase
    get() = DeletePhase.IDLE

  override val canDelete: Boolean
    get() = this is Loaded && canChange && !delete.isUnderWay

  /** Waiting for this patient's locally available appointment. */
  data object Loading : AppointmentDetailUiState

  /**
   * All recorded patient fields are available for display.
   *
   * @property appointment the appointment shown
   * @property isOwn whether it is the user's own appointment, not the patient's a caregiver follows
   * @property canChange whether it can be edited and deleted: the user's own, or the patient's when
   *   they let the caregiver edit and delete in Planning
   * @property addedByName who added it, if a caregiver did: for the patient, the name they gave
   *   that member in their circle; otherwise the name stored with it
   * @property editedByName who last edited it, if a caregiver did, named like [addedByName]
   * @property summaryCount how many entries the symptoms summary of the patient's own appointment
   *   holds; `null` until known, if the symptoms can't be read, or for a caregiver, who has no
   *   summary to open
   */
  data class Loaded(
      val appointment: Appointment,
      override val delete: DeletePhase = DeletePhase.IDLE,
      val isOwn: Boolean = true,
      val canChange: Boolean = isOwn,
      val addedByName: String? = appointment.addedByName,
      val editedByName: String? = appointment.editedByName,
      val summaryCount: SummaryCount? = null,
  ) : AppointmentDetailUiState

  /** In caregiver mode, the patient doesn't share their planning. */
  data object NotShared : AppointmentDetailUiState

  /** No readable local appointment, which does not confirm server-side deletion. */
  data object Unavailable : AppointmentDetailUiState

  /** The observation failed and can be restarted explicitly. */
  data object Error : AppointmentDetailUiState
}

/**
 * How many entries the symptoms summary of an appointment holds, for the card that opens it.
 *
 * @property entries the entries logged over the summary's period
 * @property period the period the summary covers, which the card names
 */
data class SummaryCount(val entries: Int, val period: SummaryCountPeriod)

/** The period of a [SummaryCount]: the summary's default one, as the card names it. */
enum class SummaryCountPeriod {
  /** Since the appointment before this one. */
  SINCE_LAST_APPOINTMENT,
  /** The last 30 days, without an appointment before this one. */
  LAST_30_DAYS,
  /** The last 90 days, when the appointment before this one is older. */
  LAST_90_DAYS;

  companion object {
    /** The period of a summary that covers [range]. */
    fun of(range: SummaryRange): SummaryCountPeriod =
        when {
          range.isLimited -> LAST_90_DAYS
          range.previousAppointment == null -> LAST_30_DAYS
          else -> SINCE_LAST_APPOINTMENT
        }
  }
}

/**
 * Observes one appointment while ensuring account changes clear the previous patient's data. In
 * caregiver mode, the appointment is the followed patient's, when they share their planning:
 * read-only, unless they let the caregiver edit and delete in Planning.
 *
 * @param patientUid in caregiver mode, the patient whose appointment is shown; null for the user's
 *   own
 * @param careCircleRepository the patient's circle, for the name of the caregiver who added it
 * @param symptomRepository the patient's symptoms, counted for the summary of their own appointment
 * @param clock the current time and the phone's time zone, in which the summary's days are counted
 * @param profileRepository the caregiver's profile, for the first name the patient is told deleted
 *   it
 */
class AppointmentDetailViewModel(
    private val appointmentId: String,
    private val repository: AppointmentRepository = AppointmentRepositoryProvider.repository,
    private val authRepository: AuthRepository = AuthRepositoryProvider.repository,
    private val patientUid: String? = null,
    private val resolveSection: ResolveSectionAccess =
        ResolveSectionAccess(ResolveCareCircleAccess(auth = authRepository), authRepository),
    private val careCircleRepository: CareCircleRepository =
        CareCircleRepositoryProvider.repository,
    symptomRepository: SymptomRepository = SymptomRepositoryProvider.repository,
    clock: Clock = Clock.systemDefaultZone(),
    profileRepository: UserProfileRepository = UserProfileRepositoryProvider.repository,
) : ViewModel() {
  private val caregiverName = CaregiverName(profileRepository, authRepository)
  private val generateSummary = GenerateAppointmentSummary(symptomRepository, repository, clock)
  private val state = MutableStateFlow<AppointmentDetailUiState>(AppointmentDetailUiState.Loading)
  /** Current read state, cleared when its owner changes. */
  val uiState = state.asStateFlow()
  private var observation: Job? = null

  private var authentication: Job? = null
  private var owner: String? = null
  private var session = 0L
  private val deletion =
      DeleteConfirmation(
          state,
          viewModelScope,
          "AppointmentDetail",
          "appointment $appointmentId",
          withDelete = { current, delete ->
            if (current is AppointmentDetailUiState.Loaded) current.copy(delete = delete)
            else current
          },
      )

  /** Opens the shared confirmation without changing storage. */
  fun requestDelete() = deletion.request()

  /** Dismisses confirmation, unless the deletion is already being submitted. */
  fun cancelDelete() = deletion.cancel()

  /** Queues deletion for the displayed owner, suppressing results from replaced sessions. */
  fun confirmDelete() {
    if (patientUid != null) return confirmPatientDelete(patientUid)
    val uid = owner ?: return
    val generation = session
    deletion.confirm(
        signedInUid = { uid.takeIf { isCurrentSession(uid, generation) } },
        stopObserving = { observation?.cancel() },
        delete = {
          // The shared helper must not apply an old completion to a new patient's Loaded state.
          try {
            checkSession(uid, generation)
            repository.deleteAppointment(uid, appointmentId)
          } catch (error: Exception) {
            checkSession(uid, generation)
            throw error
          }
          checkSession(uid, generation)
        },
        onFailure = { if (isCurrentSession(uid, generation)) observe(uid, retainLoaded = true) },
    )
  }

  /**
   * In caregiver mode, deletes the patient's appointment, which the rules only accept while the
   * patient lets the caregiver edit and delete in Planning. The patient is told in the same write,
   * with the appointment's title and time, as they will no longer find it. A failure reads it
   * again, keeping the dialog and its error.
   */
  private fun confirmPatientDelete(patientUid: String) {
    // Its own state: a previous attempt dropped for lost access doesn't stop this one
    val attempt = DeletionAttempt()
    deletion.confirm(
        signedInUid = { runCatching { authRepository.currentUser?.uid }.getOrNull() },
        stopObserving = { authentication?.cancel() },
        delete = { caregiverUid -> deleteForThePatient(patientUid, caregiverUid, attempt) },
        onFailure = {
          deletionAccess.cancel()
          followPatient(patientUid)
        },
        isCurrent = { !attempt.accessLost },
    )
  }

  /**
   * One confirmed deletion by a caregiver.
   *
   * @property accessLost their account or their permission to delete changed while it was read
   */
  private class DeletionAttempt(var accessLost: Boolean = false)

  /** Watches the caregiver's access while their deletion reads what it needs; see below. */
  private var deletionAccess: Job = Job().apply { cancel() }

  /**
   * While a caregiver's deletion reads their name and the appointment, the page no longer follows
   * the access (it would show the appointment as missing before it closes): this follows
   * [caregiverUid]'s account and permission to delete in its place. Once either changes, [attempt]
   * is dropped before anything is queued, and the page reads the appointment again, which closes
   * the dialog when deleting is no longer allowed.
   */
  private fun watchAccessWhileDeleting(
      patientUid: String,
      caregiverUid: String,
      attempt: DeletionAttempt,
  ) {
    deletionAccess.cancel()
    deletionAccess = viewModelScope.launch {
      combine(
              flow { emitAll(authRepository.observeCurrentUser()) }.map { it?.uid },
              resolveSection(CarePermission.PLANNING, patientUid),
          ) { uid, access ->
            uid != caregiverUid ||
                (access !is SectionAccess.Loading &&
                    (access as? SectionAccess.Readable)?.canEditEntries != true)
          }
          .first { it }
      attempt.accessLost = true
      // The deletion is dropped: its dialog closes, and the page shows the access as it is now
      state.update {
        if (it is AppointmentDetailUiState.Loaded) it.copy(delete = DeletePhase.IDLE) else it
      }
      followPatient(patientUid)
    }
  }

  /**
   * Deletes the appointment of [patient] for the caregiver [caregiverUid], with the notice that
   * tells the patient. Does nothing if it is already gone, or if the caregiver's account or
   * permission changed during [attempt].
   */
  private suspend fun deleteForThePatient(
      patient: String,
      caregiverUid: String,
      attempt: DeletionAttempt,
  ) {
    watchAccessWhileDeleting(patient, caregiverUid, attempt)
    val name = caregiverName(caregiverUid)
    // What the patient knew of it, from this device: the server checks it is what it deletes
    val saved = repository.observeAppointment(patient, appointmentId).first() ?: return
    if (attempt.accessLost) return
    // Queued from here on: the page then closes, whatever the access does
    deletionAccess.cancel()
    repository.deleteAppointment(
        patient,
        appointmentId,
        CircleNotification(
            kind = NotificationKind.APPOINTMENT_DELETED,
            itemId = appointmentId,
            actorUid = caregiverUid,
            actorFirstName = name,
            // Ignored: the server sets it
            createdAt = Instant.now(),
            title = listOf(saved.title),
            date = saved.scheduledAt,
        ),
    )
  }

  /** Whether completion still belongs to the patient whose detail is on screen. */
  fun canLeaveAfterDeletion(): Boolean =
      state.value.delete == DeletePhase.DELETED &&
          (patientUid != null || owner?.let { isCurrentSession(it, session) } == true)

  private fun isCurrentSession(uid: String, generation: Long): Boolean =
      generation == session &&
          owner == uid &&
          runCatching { authRepository.currentUser?.uid }.getOrNull() == uid

  private suspend fun checkSession(uid: String, generation: Long) {
    currentCoroutineContext().ensureActive()
    if (!isCurrentSession(uid, generation))
        throw CancellationException("Appointment session changed")
  }

  init {
    if (patientUid == null) observeAuthentication() else followPatient(patientUid)
  }

  /**
   * In caregiver mode, reads the patient's appointment while they share their planning. An account
   * or access change restarts the read from [AppointmentDetailUiState.Loading], and a read error
   * doesn't stop following the access (e.g. "not shared" once the patient stops sharing). Once the
   * access is known, the appointment on screen stays until it is read again, so a failed deletion
   * keeps its dialog.
   */
  private fun followPatient(patientUid: String) {
    authentication?.cancel()
    authentication = viewModelScope.launch {
      ObserveCareSection(resolveSection)(CarePermission.PLANNING, patientUid) { ownerUid ->
            repository.observeAppointment(ownerUid, appointmentId)
          }
          .collect { section ->
            val current = state.value
            val keepsShown =
                section is CareSection.Loading &&
                    section.accessKnown &&
                    current is AppointmentDetailUiState.Loaded
            if (!keepsShown) state.value = patientAppointment(section, current.delete)
          }
    }
  }

  /** What the caregiver sees for [section]: the patient's appointment, or why it isn't shown. */
  private fun patientAppointment(
      section: CareSection<Appointment?>,
      delete: DeletePhase,
  ): AppointmentDetailUiState =
      when (section) {
        is CareSection.Shown ->
            section.data?.let {
              AppointmentDetailUiState.Loaded(
                  it,
                  // Closed for good when the patient no longer lets the caregiver delete it
                  delete.afterRead(deletable = section.canEditEntries),
                  isOwn = false,
                  canChange = section.canEditEntries,
              )
            } ?: AppointmentDetailUiState.Unavailable
        CareSection.NotShared -> AppointmentDetailUiState.NotShared
        is CareSection.Loading -> AppointmentDetailUiState.Loading
        CareSection.NoAccess -> AppointmentDetailUiState.Unavailable
        is CareSection.Failed -> AppointmentDetailUiState.Error
      }

  private fun observeAuthentication() {
    authentication?.cancel()
    authentication = viewModelScope.launch {
      flow { emitAll(authRepository.observeCurrentUser()) }
          .map { it?.uid }
          .distinctUntilChanged()
          .catch {
            observation?.cancel()
            owner = null
            session++
            state.value = AppointmentDetailUiState.Error
          }
          .collect { observe(it) }
    }
  }

  /** Restarts a failed or unavailable observation without keeping duplicate listeners. */
  fun retry() {
    if (state.value.delete.isUnderWay) return
    if (patientUid != null) return followPatient(patientUid)
    observe(runCatching { authRepository.currentUser?.uid }.getOrNull())
    observeAuthentication()
  }

  private fun observe(uid: String?, retainLoaded: Boolean = false) {
    observation?.cancel()
    if (!retainLoaded) {
      owner = uid
      session++
      state.value =
          if (uid == null) AppointmentDetailUiState.Unavailable
          else AppointmentDetailUiState.Loading
    }
    if (uid == null) return
    observation = viewModelScope.launch {
      // Late emissions belonging to a replaced session must never repopulate its private data.
      // An appointment a caregiver added shows the name the patient gave them (a rename shows)
      combine(
              flow { emitAll(repository.observeAppointment(uid, appointmentId)) },
              careCircleRepository.observeMemberNames(uid),
              summaryCount(uid),
          ) { appointment, names, count ->
            appointment?.let {
              AppointmentDetailUiState.Loaded(
                  it,
                  state.value.delete.afterRead(deletable = true),
                  addedByName = addedByName(it.addedBy, it.addedByName, names),
                  editedByName = addedByName(it.editedBy, it.editedByName, names),
                  summaryCount = count,
              )
            } ?: AppointmentDetailUiState.Unavailable
          }
          .catch { emit(AppointmentDetailUiState.Error) }
          .collect {
            if (runCatching { authRepository.currentUser?.uid }.getOrNull() == uid) state.value = it
          }
    }
  }

  /**
   * How many entries [uid]'s summary of this appointment holds, computed as the summary does so
   * both show the same number. `null` first, so the appointment shows without waiting for the
   * symptoms, and if they can't be read: the card then opens the summary without a count.
   */
  private fun summaryCount(uid: String): Flow<SummaryCount?> = flow {
    emitAll(generateSummary(uid, appointmentId, flowOf(SummaryPeriod.SinceLastAppointment)))
  }
      .map<_, SummaryCount?> { SummaryCount(it.entries.size, SummaryCountPeriod.of(it.range)) }
      .onStart { emit(null) }
      .catch { emit(null) }
}
