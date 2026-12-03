// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.se.oncompanion.domain.carecircle.CareSection
import com.github.se.oncompanion.domain.carecircle.ObserveCareSection
import com.github.se.oncompanion.domain.carecircle.ResolveCareCircleAccess
import com.github.se.oncompanion.domain.carecircle.ResolveSectionAccess
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CareCircleRepository
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.addedByName
import com.github.se.oncompanion.model.carecircle.observeMemberNames
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomRepository
import com.github.se.oncompanion.model.symptom.SymptomRepositoryProvider
import com.github.se.oncompanion.ui.common.currentDay
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * An entry of the journal, with the local [time] it happened at.
 *
 * @property entry the symptom entry itself
 * @property time when it happened, in the phone's time zone
 * @property addedByName who added it, if a caregiver did: for the patient, the name they gave that
 *   member in their circle
 */
data class JournalEntry(
    val entry: SymptomEntry,
    val time: LocalTime,
    val addedByName: String? = entry.addedByName,
)

/** The entries of one day of the journal, newest first. */
data class JournalDay(val date: LocalDate, val entries: List<JournalEntry>)

/**
 * What the symptom journal shows.
 *
 * @property days the days with symptoms, newest first (design: M3, "Journal · My symptoms")
 * @property today the current date, to call the days "Today" and "Yesterday"
 * @property isLoading true until the entries arrive
 * @property hasError true if they couldn't be loaded (or nobody is signed in)
 * @property canAdd whether a symptom can be added: to the user's own journal, or to the patient's
 *   if they let this caregiver add symptoms, once the access is known
 * @property isNotShared in caregiver mode, the patient doesn't share their symptoms: no entries
 * @property canOpenSummary whether the symptoms summary is offered: it is the patient's, to show
 *   their doctor, so a caregiver isn't offered it
 */
data class SymptomJournalUiState(
    val today: LocalDate,
    val days: List<JournalDay> = emptyList(),
    val isLoading: Boolean = true,
    val hasError: Boolean = false,
    val canAdd: Boolean = false,
    val isNotShared: Boolean = false,
    val canOpenSummary: Boolean = false,
)

/**
 * Loads a symptom journal, grouped by day, and keeps it up to date: the signed-in user's, or in
 * caregiver mode that of the patient they follow, when shared. The caregiver can also add to it if
 * the patient allows it.
 *
 * @param clock the current time and the time zone the days are counted in
 * @param patientUid in caregiver mode, the patient whose journal is shown; null for the user's own
 */
class SymptomJournalViewModel(
    private val authRepository: AuthRepository = AuthRepositoryProvider.repository,
    private val symptomRepository: SymptomRepository = SymptomRepositoryProvider.repository,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val patientUid: String? = null,
    resolveSection: ResolveSectionAccess =
        ResolveSectionAccess(ResolveCareCircleAccess(auth = authRepository), authRepository),
    private val careCircleRepository: CareCircleRepository =
        CareCircleRepositoryProvider.repository,
) : ViewModel() {

  private val observeSection = ObserveCareSection(resolveSection)

  private val _uiState =
      MutableStateFlow(
          SymptomJournalUiState(today = LocalDate.now(clock), canOpenSummary = patientUid == null)
      )
  val uiState: StateFlow<SymptomJournalUiState> = _uiState.asStateFlow()

  private var observation: Job? = null

  init {
    load()
  }

  /** Starts (or, after an error, restarts) observing the journal. */
  fun load() {
    observation?.cancel()
    _uiState.update { it.copy(isLoading = true, hasError = false) }
    observation = viewModelScope.launch {
      observeSection(CarePermission.SYMPTOMS, patientUid) { ownerUid ->
            combine(symptomRepository.observeSymptoms(ownerUid), namesOf(ownerUid), ::Pair)
          }
          .collect { section -> _uiState.update { it.showing(section) } }
    }
  }

  /**
   * The journal for [section]: its entries, or why there are none. Every flag is set each time, so
   * nothing from the previous access stays (e.g. an error after "not shared").
   */
  private fun SymptomJournalUiState.showing(
      section: CareSection<Pair<List<SymptomEntry>, Map<String, String>>>
  ): SymptomJournalUiState =
      when (section) {
        // Whose journal it is is known before its entries: adding doesn't wait for them
        is CareSection.Loading -> withoutEntries(isLoading = true).copy(canAdd = section.canAdd)
        // Nobody signed in, or no longer in the patient's circle: nothing can be read
        CareSection.NoAccess -> withoutEntries(hasError = true)
        CareSection.NotShared -> withoutEntries(isNotShared = true)
        // A patient can still log a symptom if their journal fails; a caregiver can't
        is CareSection.Failed -> withoutEntries(hasError = true).copy(canAdd = section.canAdd)
        is CareSection.Shown ->
            withoutEntries()
                .copy(
                    days = daysOf(section.data.first, section.data.second),
                    canAdd = section.canAdd,
                )
      }

  /**
   * The names the patient gave their circle, to show who added each entry. A caregiver gets none:
   * they see the name stored with the entry, never what the patient calls them.
   */
  private fun namesOf(ownerUid: String): Flow<Map<String, String>> =
      if (patientUid == null) careCircleRepository.observeMemberNames(ownerUid)
      else flowOf(emptyMap())

  /** No entries and nothing to add, for one of the reasons given. */
  private fun SymptomJournalUiState.withoutEntries(
      isLoading: Boolean = false,
      hasError: Boolean = false,
      isNotShared: Boolean = false,
  ) =
      copy(
          days = emptyList(),
          isLoading = isLoading,
          hasError = hasError,
          isNotShared = isNotShared,
          canAdd = false,
      )

  /**
   * Keeps the current date right, so "Today" and "Yesterday" stay right while the journal is open:
   * updates it now, then at each midnight, until the returned job is cancelled. The screen runs it
   * while it is shown.
   */
  fun followToday(): Job = viewModelScope.launch {
    currentDay(clock).collect { today -> _uiState.update { it.copy(today = today) } }
  }

  /** Groups [entries] (newest first) by their local day, keeping the order. */
  private fun daysOf(entries: List<SymptomEntry>, names: Map<String, String>): List<JournalDay> =
      entries
          .map { entry ->
            val local = entry.occurredAt.atZone(clock.zone)
            val addedBy = addedByName(entry.addedBy, entry.addedByName, names)
            local.toLocalDate() to JournalEntry(entry, local.toLocalTime(), addedBy)
          }
          .groupBy({ it.first }, { it.second })
          .map { (date, dayEntries) -> JournalDay(date, dayEntries) }
}
