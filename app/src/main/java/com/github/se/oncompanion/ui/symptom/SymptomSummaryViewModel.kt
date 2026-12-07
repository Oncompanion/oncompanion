// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.se.oncompanion.domain.carecircle.CareSection
import com.github.se.oncompanion.domain.carecircle.ObserveCareSection
import com.github.se.oncompanion.domain.carecircle.ResolveCareCircleAccess
import com.github.se.oncompanion.domain.carecircle.ResolveSectionAccess
import com.github.se.oncompanion.domain.symptom.GenerateAppointmentSummary
import com.github.se.oncompanion.domain.symptom.SummaryPeriod
import com.github.se.oncompanion.domain.symptom.SymptomSummary
import com.github.se.oncompanion.model.appointment.AppointmentRepository
import com.github.se.oncompanion.model.appointment.AppointmentRepositoryProvider
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CareCircleRepository
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.addedByName
import com.github.se.oncompanion.model.carecircle.observeMemberNames
import com.github.se.oncompanion.model.symptom.SymptomRepository
import com.github.se.oncompanion.model.symptom.SymptomRepositoryProvider
import com.github.se.oncompanion.model.user.UserProfileRepository
import com.github.se.oncompanion.model.user.UserProfileRepositoryProvider
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch

/** What the symptoms summary shows. */
sealed interface SymptomSummaryUiState {

  /** The access or the symptoms aren't known yet. */
  data object Loading : SymptomSummaryUiState

  /** The symptoms couldn't be read, or nobody is signed in: the screen offers to retry. */
  data object Error : SymptomSummaryUiState

  /**
   * The summary of the chosen period; it may have no entries, and the screen then says so.
   *
   * @property summary what was logged over the period
   * @property days the entries of the period by day, oldest first, each with its local time and who
   *   added it
   * @property today the current date, to call a day "Today"
   * @property appointment the appointment the summary is for, as its header shows it; `null`
   *   without one
   * @property loggedBy who logged the period's entries, for the doctor's view ("Logged by Alex and
   *   Marc"): the patient's first name if they logged any, then each caregiver who added one, in
   *   the order of their first entry. The patient is left out when their name isn't known
   * @property patientName the patient's first name, for the PDF to say whose record it is; `null`
   *   when it isn't known
   */
  data class Shown(
      val summary: SymptomSummary,
      val days: List<JournalDay>,
      val today: LocalDate,
      val appointment: SummaryAppointment? = null,
      val loggedBy: List<String> = emptyList(),
      val patientName: String? = null,
  ) : SymptomSummaryUiState
}

/**
 * The appointment a summary is for, as the top of the summary shows it.
 *
 * @property title what the appointment is for
 * @property at when it is, in the phone's time zone
 * @property location where it is, if the patient said
 */
data class SummaryAppointment(val title: String, val at: LocalDateTime, val location: String?)

/**
 * Loads the summary of the symptoms the signed-in patient logged over a period, for them to show
 * their doctor, and keeps it up to date as they choose another period. It reads only what is on the
 * phone, so it works offline. The period chosen survives a rotation with the ViewModel.
 *
 * @param appointmentId the appointment the summary is for, `null` when opened from the journal
 * @param clock the current time and the phone's time zone, in which the days are counted
 */
class SymptomSummaryViewModel(
    private val appointmentId: String? = null,
    private val authRepository: AuthRepository = AuthRepositoryProvider.repository,
    symptomRepository: SymptomRepository = SymptomRepositoryProvider.repository,
    appointmentRepository: AppointmentRepository = AppointmentRepositoryProvider.repository,
    private val clock: Clock = Clock.systemDefaultZone(),
    resolveSection: ResolveSectionAccess =
        ResolveSectionAccess(ResolveCareCircleAccess(auth = authRepository), authRepository),
    private val careCircleRepository: CareCircleRepository =
        CareCircleRepositoryProvider.repository,
    private val profileRepository: UserProfileRepository = UserProfileRepositoryProvider.repository,
) : ViewModel() {

  private val observeSection = ObserveCareSection(resolveSection)
  private val generateSummary =
      GenerateAppointmentSummary(symptomRepository, appointmentRepository, clock)

  /** The period the patient chose; by default since their last appointment. */
  private val period = MutableStateFlow<SummaryPeriod>(SummaryPeriod.SinceLastAppointment)

  private val _uiState = MutableStateFlow<SymptomSummaryUiState>(SymptomSummaryUiState.Loading)
  val uiState: StateFlow<SymptomSummaryUiState> = _uiState.asStateFlow()

  private var observation: Job? = null

  init {
    load()
  }

  /** Starts (or, after an error, restarts) observing the summary. */
  fun load() {
    observation?.cancel()
    _uiState.value = SymptomSummaryUiState.Loading
    observation = viewModelScope.launch {
      observeSection(CarePermission.SYMPTOMS, patientUid = null) { ownerUid ->
            combine(
                generateSummary(ownerUid, appointmentId, period),
                careCircleRepository.observeMemberNames(ownerUid),
                patientName(ownerUid),
                ::Loaded,
            )
          }
          .collect { section -> _uiState.value = section.toUiState() }
    }
  }

  /** Shows the summary over [chosen]; it updates right away. */
  fun choose(chosen: SummaryPeriod) {
    period.value = chosen
  }

  /** Shows the summary over the days from [start] to [end], both included. */
  fun chooseDates(start: LocalDate, end: LocalDate) {
    choose(SummaryPeriod.Dates(start, end))
  }

  /**
   * The patient's first name for "Logged by": the one in their profile, or else their Google
   * account's. It never holds up the summary: until the profile is read, or if it can't be, the
   * account's name is used.
   */
  private fun patientName(ownerUid: String): Flow<String?> {
    val accountName = authRepository.currentUser?.firstNameGuess()
    // Inside the flow, so a repository that fails right away is caught below too
    return flow { emitAll(profileRepository.observeProfile(ownerUid)) }
        .map { profile -> profile?.firstName?.takeIf { it.isNotBlank() } ?: accountName }
        .onStart { emit(accountName) }
        .catch { error ->
          if (error is CancellationException) throw error
          emit(accountName)
        }
        .distinctUntilChanged()
  }

  private fun CareSection<Loaded>.toUiState(): SymptomSummaryUiState =
      when (this) {
        is CareSection.Loading -> SymptomSummaryUiState.Loading
        is CareSection.Shown -> shown(data)
        // Nobody signed in, or a read failure: the patient's own summary can only be retried
        is CareSection.Failed,
        CareSection.NoAccess,
        CareSection.NotShared -> SymptomSummaryUiState.Error
      }

  /**
   * The summary with its entries by day, each saying who added it: for an entry a caregiver added,
   * the name the patient gave them in the circle.
   */
  private fun shown(loaded: Loaded): SymptomSummaryUiState.Shown {
    val summary = loaded.summary
    val days =
        summary.entries
            .groupBy { it.occurredAt.atZone(clock.zone).toLocalDate() }
            .map { (date, entries) ->
              JournalDay(
                  date,
                  entries.map { entry ->
                    JournalEntry(
                        entry = entry,
                        time = entry.occurredAt.atZone(clock.zone).toLocalTime(),
                        addedByName = addedByName(entry.addedBy, entry.addedByName, loaded.names),
                    )
                  },
              )
            }
    return SymptomSummaryUiState.Shown(
        summary = summary,
        days = days,
        today = LocalDate.now(clock),
        appointment =
            summary.appointment?.let {
              SummaryAppointment(
                  title = it.title,
                  at = LocalDateTime.ofInstant(it.scheduledAt, clock.zone),
                  location = it.location,
              )
            },
        loggedBy = loggedBy(days, loaded.patientName),
        patientName = loaded.patientName,
    )
  }

  /**
   * The patient first, if they logged an entry, then each caregiver by their first entry. People
   * are told apart by uid, not name: two caregivers called Marc are both listed, and a removed
   * caregiver whose entries saved different names is listed once, by their first entry's name.
   */
  private fun loggedBy(days: List<JournalDay>, patientName: String?): List<String> {
    val entries = days.flatMap { it.entries }
    val patient = patientName?.takeIf { entries.any { it.entry.addedBy == null } }
    val caregivers =
        entries
            .filter { it.entry.addedBy != null }
            .distinctBy { it.entry.addedBy }
            .mapNotNull { it.addedByName }
    return listOfNotNull(patient) + caregivers
  }

  /** What the summary is built from, as the repositories last gave it. */
  private data class Loaded(
      val summary: SymptomSummary,
      val names: Map<String, String>,
      val patientName: String?,
  )
}
