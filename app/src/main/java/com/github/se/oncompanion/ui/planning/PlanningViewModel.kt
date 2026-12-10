// Co-authored-by: Claude Code <noreply@anthropic.com>
// Co-authored-by: Codex <noreply@openai.com>

package com.github.se.oncompanion.ui.planning

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.se.oncompanion.domain.notification.markSeenWhileShown
import com.github.se.oncompanion.domain.notification.unseenListedIn
import com.github.se.oncompanion.domain.planning.CarePlanning
import com.github.se.oncompanion.domain.planning.ObserveCarePlanning
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.auth.signedInUid
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.medication.TakenDosesRepository
import com.github.se.oncompanion.model.medication.TakenDosesRepositoryProvider
import com.github.se.oncompanion.model.notification.NotificationRepository
import com.github.se.oncompanion.model.notification.NotificationRepositoryProvider
import com.github.se.oncompanion.model.planning.PlanningItem
import com.github.se.oncompanion.model.planning.PlanningRange
import com.github.se.oncompanion.model.planning.PlanningSource
import com.github.se.oncompanion.model.planning.PlanningTiming
import com.github.se.oncompanion.model.planning.PlanningViewRepository
import com.github.se.oncompanion.model.planning.PlanningViewRepositoryProvider
import com.github.se.oncompanion.ui.common.DoseTicks
import com.github.se.oncompanion.ui.common.DosesSheet
import com.github.se.oncompanion.ui.common.TodayMedication
import com.github.se.oncompanion.ui.common.currentDay
import com.github.se.oncompanion.ui.common.currentTime
import com.github.se.oncompanion.ui.common.todayMedicationsOf
import java.text.Collator
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Selected calendar day, the days loaded around it, and the agenda currently available.
 *
 * @property selectedDate the day the user picked
 * @property period the days of the chosen view around [selectedDate]; the grids load its range
 * @property listWindow the days the List loads around [selectedDate]: kept while it holds the day,
 *   else rebuilt around it; it only grows ([PlanningViewModel.showEarlier],
 *   [PlanningViewModel.showLater]) and isn't saved, so a restored day gets a new one
 * @property itemsByDay every loaded entry under the day it starts in the display zone, in agenda
 *   order; only days with entries are keys. An entry that goes past midnight is listed on its start
 *   day only: showing it on each day it covers is up to the view that needs it
 * @property untimedItems the selected day's medications, by name
 * @property scheduledItems the selected day's timed entries, by time
 * @property isLoading a read is pending. With [isLoadingMore], the entries of the days that stay
 *   loaded are shown while the others load (the List grew, or the view changed over the same days);
 *   without it, nothing is known yet (the first read, another account, or new days only)
 * @property readDays the days whose entries [itemsByDay] holds from an answer: a day outside them
 *   isn't read yet, so the List can't say it has nothing planned. Null before any answer, after a
 *   change of account or access, or when a read keeps none of them; a failed read keeps them
 * @property hasError the last read failed
 * @property pendingJump the List's jump asked by [PlanningViewModel.openInList], until the List
 *   plays it ([PlanningViewModel.jumpShown]); null when there is none or the view left the List
 * @property today the phone's today, in [PlanningViewModel.zoneId]
 * @property isNotShared in caregiver mode, the patient doesn't share their planning: no entries
 * @property hiddenSections in caregiver mode, the sections of the planning the patient doesn't
 *   share (medications, events): a day without entries isn't free then. Empty in the user's own
 *   planning
 * @property canAdd whether adding an appointment is offered: always in the user's own planning, and
 *   in caregiver mode once the patient's planning shows and they let the caregiver add
 * @property todayMedications today's medications with the doses the patient ticked, as on the
 *   Overview, in their own planning only (a caregiver ticks nothing); their keys are those of
 *   today's entries. Empty while today isn't loaded
 * @property dosesSheet the sheet correcting a medication's doses, or `null` when it is closed
 */
data class PlanningUiState(
    val selectedDate: LocalDate,
    val period: PlanningPeriod = PlanningPeriod.of(PlanningView.LIST, selectedDate),
    val listWindow: PlanningListWindow = PlanningListWindow.around(selectedDate),
    val itemsByDay: Map<LocalDate, List<PlanningItem>> = emptyMap(),
    val untimedItems: List<PlanningItem> = emptyList(),
    val scheduledItems: List<PlanningItem> = emptyList(),
    val isLoading: Boolean = true,
    val readDays: PlanningRange? = null,
    val hasError: Boolean = false,
    val pendingJump: PlanningListJump? = null,
    val today: LocalDate = selectedDate,
    val isNotShared: Boolean = false,
    val hiddenSections: Set<CarePermission> = emptySet(),
    val canAdd: Boolean = true,
    val todayMedications: List<TodayMedication> = emptyList(),
    val dosesSheet: DosesSheet? = null,
) {
  /** The complete agenda in section order, derived from the two displayed sections. */
  val items: List<PlanningItem>
    get() = untimedItems + scheduledItems

  /**
   * While [isLoading], whether some days are already read ([readDays]): the List keeps their
   * entries with a small loader instead of its first load's.
   */
  val isLoadingMore: Boolean
    get() = isLoading && readDays != null

  /** The view the period belongs to. */
  val view: PlanningView
    get() = period.view

  /**
   * The days loaded in [zoneId]: the [listWindow] in List, the [period]'s range in Month, and in an
   * hour grid its days and the [NEXT_ENTRY_WEEKS] weeks after them, so an empty period can say what
   * comes next ([nextEntry]).
   */
  fun loadedRange(zoneId: ZoneId): PlanningRange =
      when (view) {
        PlanningView.LIST -> listWindow.range(zoneId)
        PlanningView.MONTH -> period.range(zoneId)
        PlanningView.THREE_DAYS,
        PlanningView.WEEK ->
            PlanningRange(
                period.loadStart,
                minOf(nextEntryEnd, PlanningDates.END_OF_MAX_DAY),
                zoneId,
            )
      }

  /** The day after the last one [nextEntry] looks at. */
  private val nextEntryEnd: LocalDate
    get() = minOf(period.end, PlanningDates.END_OF_MAX_DAY).plusWeeks(NEXT_ENTRY_WEEKS)

  /**
   * In an hour grid, the first appointment or event that starts after its days, within
   * [NEXT_ENTRY_WEEKS] weeks, which its empty card names; null when there is none.
   */
  val nextEntry: PlanningItem?
    get() =
        itemsByDay
            .filterKeys { it >= period.end && it < nextEntryEnd }
            .values
            .flatten()
            .firstOrNull { it.timing is PlanningTiming.Timed }

  /**
   * The entries on screen: all of [itemsByDay] in List and Month, and in an hour grid those up to
   * the end of its [period], not of the weeks after it that [nextEntry] looks through.
   */
  val shownItems: List<PlanningItem>
    get() =
        when (view) {
          PlanningView.LIST,
          PlanningView.MONTH -> itemsByDay.values.flatten()
          PlanningView.THREE_DAYS,
          PlanningView.WEEK -> itemsByDay.filterKeys { it < period.end }.values.flatten()
        }

  /** The Monday of the selected day's week, which the List view's strip shows. */
  val weekStart: LocalDate
    get() = PlanningPeriod.of(PlanningView.LIST, selectedDate).start

  /** Whether the previous period is within years 1 to 9999. */
  val canGoToPreviousPeriod: Boolean
    get() = period.moved(selectedDate, -1) != null

  /** Whether the next period is within years 1 to 9999. */
  val canGoToNextPeriod: Boolean
    get() = period.moved(selectedDate, 1) != null

  /**
   * The day Add opens on: the selected day in List and Month, which show it; in an hour grid,
   * [today] when the grid shows it, else its first day.
   */
  val addDate: LocalDate
    get() =
        if (view == PlanningView.LIST || view == PlanningView.MONTH) selectedDate
        else today.takeIf { it in period } ?: period.start

  /** The days a grid shows: its [period], cut at the last supported day of year 9999. */
  val gridDays: List<LocalDate>
    get() =
        generateSequence(period.start) { it.plusDays(1) }
            .takeWhile { it < period.end }
            .filter(PlanningDates::isSupported)
            .toList()

  /**
   * Whether a grid shows its hours: always once read, and while [isLoading] or after an error when
   * one of its [gridDays] already has entries; otherwise placeholders or the error stand in for it.
   */
  val showsGrid: Boolean
    get() = gridDays.any { !itemsByDay[it].isNullOrEmpty() } || !(isLoading || hasError)
}

/**
 * A request to the List: scroll to [date] and flash the entries with [keys]. It stays in
 * [PlanningUiState.pendingJump] until the List is done with it ([PlanningViewModel.jumpShown]), so
 * a List rebuilt before then (a rotation mid-scroll) plays it again, and the entries flash once. It
 * isn't saved: after process death, the List opens on [date] without it.
 *
 * What the List can rely on:
 * - The state that holds it already shows List on [date], in a window that holds it.
 * - The entries may not be loaded yet (a new window is read after the request): wait for [keys] to
 *   appear under [date] in [PlanningUiState.itemsByDay]; if the read ends without one of them (it
 *   was deleted meanwhile), show the day without flashing it.
 *
 * @property keys the [PlanningItem.key]s of entries listed under [date] (their start day); empty to
 *   only scroll to the day
 */
data class PlanningListJump(val date: LocalDate, val keys: Set<String>)

/**
 * Owns calendar selection: the selected day, the period of the chosen view, and the List's window
 * of days; it loads the window in List and the period in the grids. Presentation and date labels
 * belong to the view.
 *
 * @property zoneId the time zone the days are shown in
 * @param patientUid in caregiver mode, the patient whose planning is shown; null for the user's own
 * @param clock the current time, which the rows' status follows ([now])
 * @property authRepository the signed-in patient, who ticks today's doses and whose news about the
 *   appointments listed is marked seen ([markSeenWhileShown])
 * @param takenDosesRepository the doses ticked each day, shared with the Overview
 * @property notificationRepository the patient's news from their circle
 * @property planningViewRepository the view the signed-in account used last: Planning opens on it
 *   (List when there is none, or it is no view the app knows). Only a view picked in the switcher
 *   ([selectView]) is saved: a day a grid opens in the List ([openInList]) keeps the grid saved
 */
class PlanningViewModel(
    private val observePlanning: ObserveCarePlanning = ObserveCarePlanning(),
    private val clock: Clock = Clock.systemDefaultZone(),
    val zoneId: ZoneId = ZoneId.systemDefault(),
    private val savedStateHandle: SavedStateHandle,
    private val patientUid: String? = null,
    private val authRepository: AuthRepository = AuthRepositoryProvider.repository,
    takenDosesRepository: TakenDosesRepository = TakenDosesRepositoryProvider.repository,
    private val notificationRepository: NotificationRepository =
        NotificationRepositoryProvider.repository,
    private val planningViewRepository: PlanningViewRepository =
        PlanningViewRepositoryProvider.repository,
) : ViewModel() {
  private val today = LocalDate.now(clock.withZone(zoneId))
  private val initialSelection = restoreSelection()
  private val mutableState =
      MutableStateFlow(
          PlanningUiState(
              initialSelection.first,
              initialSelection.second,
              today = today,
              canAdd = patientUid == null,
          )
      )
  val uiState: StateFlow<PlanningUiState> = mutableState.asStateFlow()

  /**
   * The time the rows' status is worked out at: now, then again at each new minute while the screen
   * watches it, so "In 25 min" becomes "Happening now" without reopening Planning.
   */
  val now: StateFlow<Instant> =
      currentTime(clock)
          .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), clock.instant())
  private var observation: Job? = null

  /** Today's doses and their sheet, with the Overview's rules; followed from [init]. */
  private val doseTicks =
      DoseTicks(viewModelScope, takenDosesRepository, authRepository) {
        publish(mutableState.value)
      }

  init {
    save(mutableState.value)
    // The observation follows account and access changes itself
    observePeriod()
    followDoses(today)
  }

  /**
   * Selects a day. The period stays while it holds the day (three days don't move under a day
   * picked inside them); otherwise the view's period of that day is loaded. Likewise, the List's
   * window stays while it holds the day, else a new one is built around it.
   */
  fun selectDate(date: LocalDate) {
    require(date.year in 1..9999) { "Date must have a four-digit positive year" }
    val period = mutableState.value.period
    select(date, period.takeIf { date in it } ?: PlanningPeriod.of(period.view, date))
  }

  /**
   * Shows [view], picked in the switcher, keeping the selected day; three days then start on it. It
   * becomes the view Planning opens on at the next launch, also when it is already shown (List
   * after a grid opened a day in it).
   */
  fun selectView(view: PlanningView) {
    keepView(view)
    val state = mutableState.value
    if (view != state.view) select(state.selectedDate, PlanningPeriod.of(view, state.selectedDate))
  }

  /**
   * Loads four more weeks before the List's window; the List calls it near its first day. Nothing
   * happens in the grids, which load their period.
   */
  fun showEarlier() = growListWindow(PlanningListWindow::earlier)

  /**
   * Loads four more weeks after the List's window; the List calls it near its last day. Nothing
   * happens in the grids, which load their period.
   */
  fun showLater() = growListWindow(PlanningListWindow::later)

  /**
   * Shows [date] in the List, from a grid, and asks the List, through
   * [PlanningUiState.pendingJump], to scroll to it and flash the entries with [keys]. A newer jump
   * replaces one not played yet. The grid stays the view Planning opens on at the next launch.
   */
  fun openInList(date: LocalDate, keys: Set<String>) {
    require(PlanningDates.isSupported(date)) { "Date must have a four-digit positive year" }
    select(date, PlanningPeriod.of(PlanningView.LIST, date), PlanningListJump(date, keys))
  }

  /**
   * The List is done with [jump] (it scrolled to its entries, found none of them, or the user's own
   * scroll stopped it): it is cleared, unless a newer one replaced it meanwhile, which stays to be
   * played.
   */
  fun jumpShown(jump: PlanningListJump) {
    val state = mutableState.value
    if (state.pendingJump == jump) mutableState.value = state.copy(pendingJump = null)
  }

  /** Moves to the previous period, if it is within the supported years. */
  fun previousPeriod() = move(-1)

  /** Moves to the next period, if it is within the supported years. */
  fun nextPeriod() = move(1)

  /** Updates the today marker without changing the selected day or restarting observation. */
  fun refreshToday() = showToday(LocalDate.now(clock.withZone(zoneId)))

  /**
   * Keeps the today marker right while Planning is open: updates it now, then at each midnight,
   * until the returned job is cancelled. Like [refreshToday], it keeps the selected day. The screen
   * runs it while it is shown.
   */
  fun followToday(): Job = viewModelScope.launch {
    currentDay(clock.withZone(zoneId)).collect(::showToday)
  }

  /** Marks [today]; on a new day, the doses followed are that day's, and an open sheet closes. */
  private fun showToday(today: LocalDate) {
    val newDay = today != mutableState.value.today
    publish(mutableState.value.copy(today = today))
    if (newDay) followDoses(today)
  }

  /** Follows the doses the patient ticks on [day], in their own planning only. */
  private fun followDoses(day: LocalDate) {
    if (patientUid == null) doseTicks.follow(authRepository.signedInUid(TAG), day)
  }

  private fun medication(medicationId: String) =
      mutableState.value.todayMedications.find { it.medicationId == medicationId }

  /** Ticks a dose of [medicationId], as on the Overview: the next one, or toggles a daily one. */
  fun tickDose(medicationId: String) = doseTicks.tick(medication(medicationId))

  /** Opens the sheet correcting the doses of [medicationId], taken several times a day. */
  fun openDoses(medicationId: String) = doseTicks.openSheet(medication(medicationId))

  /** One dose fewer in the sheet's draft. */
  fun lessDoses() = doseTicks.lessDoses()

  /** One dose more in the sheet's draft. */
  fun moreDoses() = doseTicks.moreDoses()

  /** Done: closes the sheet and saves its draft if it changed. */
  fun saveDoses() = doseTicks.saveSheet()

  /** Closes the sheet without saving. */
  fun closeDoses() = doseTicks.closeSheet()

  /**
   * While the patient's Planning is on screen, marks as seen their news about the appointments and
   * the confirmed events it lists (a caregiver added or confirmed them), until the returned job is
   * cancelled: those listed now, then each one listed later. One that isn't listed stays unseen
   * until it is: not on the phone, or outside the days shown ([PlanningUiState.shownItems]). The
   * screen runs it while it is shown. Does nothing for a caregiver, whose news is never about the
   * patient's planning.
   */
  fun markSeenWhileShown(): Job = viewModelScope.launch {
    if (patientUid == null) {
      launch {
        markSeenListed(CarePermission.PLANNING) {
          (it as? PlanningSource.Appointment)?.appointmentId
        }
      }
      launch { markSeenListed(CarePermission.EVENTS) { (it as? PlanningSource.Event)?.eventId } }
    }
  }

  /** Marks seen the news of [section] about the entries listed, by their ID in that section. */
  private suspend fun markSeenListed(section: CarePermission, idOf: (PlanningSource) -> String?) {
    notificationRepository.markSeenWhileShown(
        notificationRepository.unseenListedIn(
            section,
            authRepository,
            mutableState.map { state -> state.shownItems.mapNotNull { idOf(it.source) }.toSet() },
        )
    )
  }

  /** Selects the current day, including after the screen has crossed midnight. */
  fun goToToday() {
    refreshToday()
    selectDate(mutableState.value.today)
  }

  /**
   * Retries observation while keeping previously displayed items, and reads today's doses again, as
   * the Overview's Retry does: doses that couldn't be read can't be ticked until then.
   */
  fun retry() {
    observePeriod()
    followDoses(mutableState.value.today)
  }

  /**
   * The selected day and period saved before the activity was recreated, as a whole: if any part
   * can't be used, or nothing was saved (a new launch), today in the view the account used last. A
   * save from the previous version, with the date only, shows that date in List.
   */
  private fun restoreSelection(): Pair<LocalDate, PlanningPeriod> {
    val fallback = today to PlanningPeriod.of(lastView(), today)
    val date =
        savedStateHandle.get<String>(SELECTED_DATE)?.let {
          runCatching { LocalDate.parse(it) }.getOrNull()?.takeIf(PlanningDates::isSupported)
        } ?: return fallback
    val view = savedStateHandle.get<String>(VIEW)
    val start = savedStateHandle.get<String>(PERIOD_START)
    if (view == null && start == null) return date to PlanningPeriod.of(PlanningView.LIST, date)
    val period =
        if (view == null || start == null) null
        else
            runCatching { PlanningPeriod(PlanningView.valueOf(view), LocalDate.parse(start)) }
                .getOrNull()
    return if (period != null && date in period) date to period else fallback
  }

  /** The view the signed-in account used last; List without one, or for a name it doesn't know. */
  private fun lastView(): PlanningView {
    val saved = authRepository.signedInUid(TAG)?.let(planningViewRepository::lastView)
    return PlanningView.entries.find { it.name == saved } ?: PlanningView.LIST
  }

  /** Saves [view] as the one the signed-in account used last, for the next launch. */
  private fun keepView(view: PlanningView) {
    authRepository.signedInUid(TAG)?.let { planningViewRepository.save(it, view.name) }
  }

  private fun move(steps: Int) {
    val state = mutableState.value
    state.period.moved(state.selectedDate, steps)?.let { select(it.selectedDate, it.period) }
  }

  private fun growListWindow(grow: (PlanningListWindow) -> PlanningListWindow) {
    val state = mutableState.value
    if (state.view == PlanningView.LIST) show(state.copy(listWindow = grow(state.listWindow)))
  }

  /**
   * Selects [date] in [period]; the List's window stays while it holds the day. A [jump] not played
   * yet stays while the view is List.
   */
  private fun select(date: LocalDate, period: PlanningPeriod, jump: PlanningListJump? = null) {
    val previous = mutableState.value
    val window = previous.listWindow.takeIf { date in it } ?: PlanningListWindow.around(date)
    val pendingJump = if (period.view == PlanningView.LIST) jump ?: previous.pendingJump else null
    show(
        previous.copy(
            selectedDate = date,
            period = period,
            listWindow = window,
            pendingJump = pendingJump,
        )
    )
  }

  /** Shows [next], loading again only when the days to load change. */
  private fun show(next: PlanningUiState) {
    save(next)
    val previousRange = mutableState.value.loadedRange(zoneId)
    val range = next.loadedRange(zoneId)
    // Days that are still loaded don't need a new read. Either way the new selection is published
    // once, with its own agenda
    if (range == previousRange) publish(next) else observePeriod(next)
  }

  /**
   * Publishes [state] with the selected day's agenda and today's medications with their doses, and
   * keeps the doses sheet only while its medication is still among them.
   */
  private fun publish(state: PlanningUiState) {
    val agenda = state.withDayAgenda()
    val medications =
        if (patientUid != null) emptyList()
        else
            todayMedicationsOf(
                agenda.itemsByDay[agenda.today].orEmpty(),
                agenda.today.atStartOfDay(),
                zoneId,
                doseTicks.taken,
            )
    doseTicks.keepSheetFor(medications)
    mutableState.value = agenda.copy(todayMedications = medications, dosesSheet = doseTicks.sheet)
  }

  private fun save(state: PlanningUiState) {
    savedStateHandle[SELECTED_DATE] = state.selectedDate.toString()
    savedStateHandle[VIEW] = state.view.name
    savedStateHandle[PERIOD_START] = state.period.start.toString()
  }

  /**
   * Observes the days [from] loads, published at once as loading. The entries of the days that stay
   * loaded are kept until the first answer (a retry, a wider window, a grid within the List's
   * days).
   */
  private fun observePeriod(from: PlanningUiState = mutableState.value) {
    observation?.cancel()
    val range = from.loadedRange(zoneId)
    // Only the entries of the days still loaded are kept, so only those days stay read
    publish(
        from.copy(
            isLoading = true,
            readDays = from.readDays?.intersect(range),
            hasError = false,
            itemsByDay = from.itemsByDay.filterKeys { it in range },
        )
    )
    // The kept items stay until the first answer, whatever it is; after that, an account change
    // clears them again
    var keepItems = true
    observation = viewModelScope.launch {
      try {
        observePlanning(patientUid, range).collect { planning ->
          // A failure keeps what is shown, like a retry until new entries arrive
          val itemsByDay =
              if (
                  planning !is CarePlanning.Failed &&
                      (planning !is CarePlanning.Loading || !keepItems)
              ) {
                (planning as? CarePlanning.Shown)
                    ?.items
                    ?.filter { it.timing in range }
                    .orEmpty()
                    .groupedByDay(zoneId)
              } else null
          val state = mutableState.value
          val readDays = state.readDaysAfter(planning, range, keepItems)
          if (planning !is CarePlanning.Loading) keepItems = false
          // The entries, the flags and the selected day's agenda are published together
          publish(
              state.copy(
                  itemsByDay = itemsByDay ?: state.itemsByDay,
                  isLoading = planning is CarePlanning.Loading,
                  readDays = readDays,
                  hasError = planning is CarePlanning.Failed,
                  isNotShared = planning is CarePlanning.NotShared,
                  hiddenSections = state.hiddenSectionsAfter(planning),
                  // A caregiver only gets "Add" with the patient's planning on screen
                  canAdd = patientUid == null || (planning as? CarePlanning.Shown)?.canAdd == true,
              )
          )
        }
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        mutableState.value = mutableState.value.copy(isLoading = false, hasError = true)
      }
    }
  }

  /**
   * The sections of the patient's planning a caregiver doesn't see once [planning] arrives: kept
   * while a read loads or after it fails, like the entries, and none without the planning.
   */
  private fun PlanningUiState.hiddenSectionsAfter(planning: CarePlanning): Set<CarePermission> =
      when (planning) {
        is CarePlanning.Shown -> planning.hidden
        CarePlanning.Loading,
        CarePlanning.Failed -> hiddenSections
        CarePlanning.NotShared,
        CarePlanning.NoAccess -> emptySet()
      }

  /**
   * The days read once [planning] arrives for [range]: all of them for entries, the same after a
   * failure (it keeps what is shown), and none without entries to show.
   */
  private fun PlanningUiState.readDaysAfter(
      planning: CarePlanning,
      range: PlanningRange,
      keepItems: Boolean,
  ): PlanningRange? =
      when (planning) {
        is CarePlanning.Shown -> range
        CarePlanning.Failed -> readDays
        // An account or access change after the first answer clears the entries
        CarePlanning.Loading -> readDays.takeIf { keepItems }
        CarePlanning.NotShared,
        CarePlanning.NoAccess -> null
      }

  private companion object {
    const val TAG = "PlanningViewModel"
    const val SELECTED_DATE = "planning_selected_date"
    const val VIEW = "planning_view"
    const val PERIOD_START = "planning_period_start"
  }
}

/** The days [this] and [other] have in common, or null if none. */
private fun PlanningRange.intersect(other: PlanningRange): PlanningRange? {
  val start = maxOf(startDateInclusive, other.startDateInclusive)
  val end = minOf(endDateExclusive, other.endDateExclusive)
  return if (start < end) PlanningRange(start, end, zoneId) else null
}

/**
 * [this] with the selected day's entries, already in agenda order in [itemsByDay], as its lists.
 */
private fun PlanningUiState.withDayAgenda(): PlanningUiState {
  val (untimed, scheduled) =
      itemsByDay[selectedDate].orEmpty().partition { it.timing is PlanningTiming.DateOnly }
  return copy(untimedItems = untimed, scheduledItems = scheduled)
}

/**
 * [this] grouped under the day each entry starts in [zoneId], days in order, each in agenda order:
 * medications first by name in the phone's locale (case and accents included), then timed entries
 * by time; the key keeps entries with the same name or time in a stable order. Medications keep
 * their calendar day in any zone. An entry is listed on its start day only.
 */
internal fun List<PlanningItem>.groupedByDay(zoneId: ZoneId): Map<LocalDate, List<PlanningItem>> {
  val titles = Collator.getInstance()
  val agendaOrder =
      compareBy<PlanningItem> { it.timing is PlanningTiming.Timed }
          .thenBy { (it.timing as? PlanningTiming.Timed)?.instant }
          .thenBy(titles) { if (it.timing is PlanningTiming.DateOnly) it.title else "" }
          .thenBy { it.key }
  return groupBy { it.timing.dateIn(zoneId) }
      .toSortedMap()
      .mapValues { (_, items) -> items.sortedWith(agendaOrder) }
}

/** How many weeks after an empty 3 days or week its card looks for the next entry. */
internal const val NEXT_ENTRY_WEEKS = 8L

/** Keeps the minute ticking through a rotation instead of starting it again. */
private const val STOP_TIMEOUT_MS = 5_000L
