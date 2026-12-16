// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>
// Co-authored-by: Codex <noreply@openai.com>

package com.github.se.oncompanion.ui.planning

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.planning.PlanningItem
import com.github.se.oncompanion.model.planning.PlanningSource
import com.github.se.oncompanion.model.planning.PlanningTiming
import com.github.se.oncompanion.model.session.SyncState
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.DateTimeFormats
import com.github.se.oncompanion.ui.common.DoseActions
import com.github.se.oncompanion.ui.common.LARGE_FONT_SCALE
import com.github.se.oncompanion.ui.common.LakeButton
import com.github.se.oncompanion.ui.common.LakeButtonStyle
import com.github.se.oncompanion.ui.common.MedicationDosesSheet
import com.github.se.oncompanion.ui.common.NotSharedMessage
import com.github.se.oncompanion.ui.common.StoneCard
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import com.github.se.oncompanion.ui.common.hiddenPlanningText
import com.github.se.oncompanion.ui.common.isCompactHeight
import com.github.se.oncompanion.ui.common.rememberTimeColumnWidth
import com.github.se.oncompanion.ui.navigation.BottomBarUiState
import com.github.se.oncompanion.ui.navigation.NavigationActions
import com.github.se.oncompanion.ui.navigation.Tab
import com.github.se.oncompanion.ui.navigation.TopLevelNavigation
import com.github.se.oncompanion.ui.reminder.ReminderPermissionViewModel
import com.github.se.oncompanion.ui.reminder.rememberReminderPermissionNotice
import com.github.se.oncompanion.ui.theme.Spacing
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/**
 * Calendar and agenda events supplied by the screen or preview.
 *
 * @property onDateSelected selects a day
 * @property onPreviousPeriod moves to the period before
 * @property onNextPeriod moves to the period after
 * @property onToday goes back to today
 * @property onRetry reads the planning again after an error
 * @property onAddAppointment opens the appointment form on a day; `null` when adding isn't offered
 * @property onItemClick opens an entry; `null` when entries can't be opened
 * @property canOpenItem whether an entry can be opened
 * @property onSelectView shows another view
 * @property onOpenInList shows a day of a grid in the List, with the keys of the entries tapped
 * @property onJumpShown the List is done with the entries a grid opened
 *   ([PlanningUiState.pendingJump]): it scrolled to them, found none, or the user's scroll stopped
 *   it
 * @property doseActions ticks today's doses and opens their sheet; `null` shows no dose button. A
 *   caregiver's planning gets them too, but lists no medication to tick, so it shows none
 */
data class PlanningActions(
    val onDateSelected: (LocalDate) -> Unit,
    val onPreviousPeriod: () -> Unit,
    val onNextPeriod: () -> Unit,
    val onToday: () -> Unit,
    val onRetry: () -> Unit,
    val onAddAppointment: ((LocalDate) -> Unit)? = null,
    val onItemClick: ((PlanningItem) -> Unit)? = null,
    val canOpenItem: (PlanningItem) -> Boolean = { true },
    val onSelectView: (PlanningView) -> Unit = {},
    val onOpenInList: (LocalDate, Set<String>) -> Unit = { _, _ -> },
    val onJumpShown: (PlanningListJump) -> Unit = {},
    val doseActions: DoseActions? = null,
)

/**
 * The Planning tab, collecting calendar state and reusing the app's bottom navigation. A caregiver
 * opens it as a page of the patient's day instead (design: M3, "← Alex's planning"): with [onBack],
 * it has a back arrow and its bar shows Overview selected.
 *
 * @param caregiverOf the first name of the patient a caregiver follows, `null` for a patient
 * @param bottomBar what the navigation shows on every tab: its tabs and the Prescriptions badge
 * @param onBack returns to the screen below; `null` on the patient's tab, which has no back
 * @param syncStatus the app's sync status, for the line under the title while a change waits
 */
@Composable
fun PlanningScreen(
    navigationActions: NavigationActions,
    viewModel: PlanningViewModel,
    modifier: Modifier = Modifier,
    onAddAppointment: ((LocalDate) -> Unit)? = null,
    onOpenAppointment: (String) -> Unit,
    onOpenEvent: (String) -> Unit,
    onOpenMedication: (String, String) -> Unit,
    caregiverOf: String? = null,
    reminderPermissions: ReminderPermissionViewModel? = null,
    onReminderAccessChanged: () -> Unit = {},
    bottomBar: BottomBarUiState = BottomBarUiState(),
    onBack: (() -> Unit)? = null,
    syncStatus: SyncState = SyncState.SYNCED,
) {
  val reminderNotice = reminderPermissions?.let {
    rememberReminderPermissionNotice(it, onAccessChanged = onReminderAccessChanged)
  }
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  // One clock for every row: their status moves on at each new minute while Planning is shown
  val now by viewModel.now.collectAsStateWithLifecycle()
  val openItem: (PlanningItem) -> Unit = {
    openPlanningItem(it, onOpenAppointment, onOpenEvent, onOpenMedication)
  }
  // While Planning is on screen: keeps the today marker right (refreshed when it comes back, then
  // at each midnight), and marks the patient's news about the appointments it lists seen
  LifecycleResumeEffect(viewModel) {
    val following = viewModel.followToday()
    val marking = viewModel.markSeenWhileShown()
    onPauseOrDispose {
      following.cancel()
      marking.cancel()
    }
  }
  TopLevelNavigation(
      // A page of the patient's day belongs to the Overview
      selectedTab = if (onBack == null) Tab.PLANNING else Tab.OVERVIEW,
      onTabSelected = {
        if (onBack == null) navigationActions.navigateToTab(it.route)
        else navigationActions.navigateToTabFromPage(it.route)
      },
      state = bottomBar,
  ) { navigationBar ->
    PlanningContent(
        state = state,
        today = state.today,
        zoneId = viewModel.zoneId,
        now = now,
        actions =
            PlanningActions(
                viewModel::selectDate,
                viewModel::previousPeriod,
                viewModel::nextPeriod,
                viewModel::goToToday,
                viewModel::retry,
                onAddAppointment = onAddAppointment,
                onItemClick = openItem,
                onSelectView = viewModel::selectView,
                onOpenInList = viewModel::openInList,
                onJumpShown = viewModel::jumpShown,
                doseActions = DoseActions(viewModel::tickDose, viewModel::openDoses),
            ),
        modifier = modifier,
        bottomBar = navigationBar ?: {},
        caregiverOf = caregiverOf,
        reminderNotice = reminderNotice,
        onBack = onBack,
        syncStatus = syncStatus,
    )
  }
  // The doses sheet, shared with the Overview: only Done saves
  state.dosesSheet?.let { sheet ->
    MedicationDosesSheet(
        sheet,
        onLess = viewModel::lessDoses,
        onMore = viewModel::moreDoses,
        onDone = viewModel::saveDoses,
        onClose = viewModel::closeDoses,
    )
  }
}

/** Opens the page of the feature that owns [item], preserving its source identifiers. */
internal fun openPlanningItem(
    item: PlanningItem,
    onOpenAppointment: (String) -> Unit,
    onOpenEvent: (String) -> Unit,
    onOpenMedication: (String, String) -> Unit,
) {
  when (val source = item.source) {
    is PlanningSource.Appointment -> onOpenAppointment(source.appointmentId)
    is PlanningSource.Event -> onOpenEvent(source.eventId)
    is PlanningSource.Medication -> onOpenMedication(source.prescriptionId, source.medicationId)
  }
}

/**
 * Stateless calendar and agenda; unavailable appointment actions are omitted.
 *
 * @param now the time the rows' status is worked out at: [PlanningViewModel.now], a fixed time in
 *   tests
 * @param caregiverOf the first name of the patient a caregiver follows, `null` for a patient
 * @param onBack shows "← Alex's planning" in place of the "Planning" heading; `null` on the tab
 * @param syncStatus the app's sync status, for the line under the title while a change waits
 */
@Composable
fun PlanningContent(
    state: PlanningUiState,
    today: LocalDate,
    zoneId: ZoneId,
    actions: PlanningActions,
    now: Instant,
    modifier: Modifier = Modifier,
    bottomBar: @Composable () -> Unit = {},
    caregiverOf: String? = null,
    reminderNotice: (@Composable () -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    syncStatus: SyncState = SyncState.SYNCED,
) {
  val locale = LocalConfiguration.current.locales[0]
  // Large text also needs the calendar to scroll so it cannot consume the agenda.
  val compact = isCompactHeight() || LocalDensity.current.fontScale >= 1.8f
  val showAdd = state.canAdd && actions.onAddAppointment != null
  val density = LocalDensity.current
  val largeText = density.fontScale >= LARGE_FONT_SCALE
  val largeFont = !compact && largeText
  // The bar keeps a fixed height: at a large font the switcher's labels wouldn't fit in it, so on a
  // short window it scrolls with the calendar instead
  val switcherInBar = compact && !largeText
  val isMonth = state.view == PlanningView.MONTH
  // On portrait windows, large text keeps Add in the bar and leaves the full width for labels. On
  // short windows, the hour grids put it in the bar too, so it never floats over their blocks.
  // Month puts its own + beside the month's arrows
  val isHourGrid = state.view == PlanningView.THREE_DAYS || state.view == PlanningView.WEEK
  val addInBar = showAdd && if (isCompactHeight()) isHourGrid else largeText && !isMonth
  val floatingAdd = showAdd && !addInBar && !isMonth
  // The Add button grows with the font: the list ends that far below it, so its last row can scroll
  // clear of the button (a floating action never covers another one)
  var addHeight by remember { mutableStateOf(0.dp) }
  val listEnd = if (floatingAdd) addHeight + Spacing.lg * 2 else Spacing.lg
  // At a large font only the calendar stays put: the rest scrolls with the rows, so they keep room
  val header =
      @Composable {
        PlanningHeader(
            state,
            today,
            locale,
            actions,
            caregiverOf,
            showSwitcher = !switcherInBar,
            onSelectView = actions.onSelectView,
            withCalendar = !largeFont,
        )
      }
  Scaffold(
      modifier = modifier.fillMaxSize().testTag(C.Tag.planning_screen),
      topBar = {
        PlanningTopBar(
            caregiverOf,
            state.view,
            actions.onSelectView,
            switcherInBar = switcherInBar,
            onBack = onBack,
            onAdd = actions.onAddAppointment?.takeIf { addInBar }?.let { { it(state.addDate) } },
            syncStatus = syncStatus,
        )
      },
      bottomBar = bottomBar,
  ) { innerPadding ->
    Box(Modifier.fillMaxSize().padding(innerPadding)) {
      // On short screens, keep the floating action clear of the scrolling calendar and agenda.
      Column(Modifier.padding(end = if (compact && floatingAdd) FLOATING_ADD_ROOM else 0.dp)) {
        SelectedView(
            state,
            today,
            zoneId,
            locale,
            now,
            actions,
            caregiverOf,
            PlanningLayout(compact, largeFont, switcherInBar, listEnd),
            actions.onSelectView,
            reminderNotice,
            header,
        )
      }
      actions.onAddAppointment?.let { onAdd ->
        // A caregiver only gets "+" when the patient lets them add appointments
        if (!floatingAdd) return@let
        val addLabel = stringResource(R.string.planning_add)
        FloatingActionButton(
            onClick = { onAdd(state.addDate) },
            modifier =
                Modifier.align(Alignment.BottomEnd)
                    .padding(Spacing.lg)
                    .onSizeChanged { addHeight = with(density) { it.height.toDp() } }
                    .testTag(C.Tag.planning_add)
                    .semantics { contentDescription = addLabel },
        ) {
          Text("+", style = MaterialTheme.typography.headlineMedium)
        }
      }
    }
  }
}

/**
 * How [PlanningContent] fits its view in the window, worked out once for every view.
 *
 * @property compact a short window or a very large font: the calendar scrolls with the rows
 * @property largeFont a large font on a tall window: only the calendar stays put
 * @property switcherInBar the view switcher is in the top bar, not above the calendar
 * @property listEnd the room left below the last row, clear of the floating Add button
 */
private data class PlanningLayout(
    val compact: Boolean,
    val largeFont: Boolean,
    val switcherInBar: Boolean,
    val listEnd: Dp,
)

/** The selected view's calendar and rows, below [PlanningContent]'s top bar. */
@Composable
private fun ColumnScope.SelectedView(
    state: PlanningUiState,
    today: LocalDate,
    zoneId: ZoneId,
    locale: Locale,
    now: Instant,
    actions: PlanningActions,
    caregiverOf: String?,
    layout: PlanningLayout,
    onSelectView: (PlanningView) -> Unit,
    reminderNotice: (@Composable () -> Unit)?,
    header: @Composable () -> Unit,
) {
  val (compact, largeFont, switcherInBar, listEnd) = layout
  // 3 days, Week and Month draw their own days: the header above them keeps only the title and the
  // arrows
  val top: @Composable () -> Unit = {
    PlanningHeader(
        state,
        today,
        locale,
        actions,
        caregiverOf,
        showSwitcher = !switcherInBar,
        onSelectView = onSelectView,
        withDays = false,
    )
    reminderNotice?.invoke()
  }
  when (state.view) {
    PlanningView.THREE_DAYS,
    PlanningView.WEEK ->
        PlanningHourGrid(
            state,
            zoneId,
            locale,
            now,
            actions,
            caregiverOf,
            gridEnd = listEnd,
            scrollsTop = compact || largeFont || reminderNotice != null,
            modifier = Modifier.weight(1f),
            top = top,
        )
    PlanningView.MONTH ->
        PlanningMonth(
            state,
            zoneId,
            locale,
            now,
            actions,
            caregiverOf,
            sideBySide = isCompactHeight(),
            pinsTop = !compact && !largeFont,
            listEnd = listEnd,
            modifier = Modifier.weight(1f),
            top = top,
        )
    else -> {
      if (largeFont) PlanningCalendar(state, today, locale, actions) else if (!compact) header()
      PlanningAgenda(
          state,
          zoneId,
          actions.onRetry,
          actions.onItemClick,
          now,
          Modifier.weight(1f),
          listEnd = listEnd,
          canOpenItem = actions.canOpenItem,
          doseActions = actions.doseActions,
          onJumpShown = actions.onJumpShown,
          header =
              if (compact || largeFont || reminderNotice != null) {
                {
                  if (compact || largeFont) header()
                  reminderNotice?.invoke()
                }
              } else null,
          caregiverOf = caregiverOf,
      )
    }
  }
}

@Composable
internal fun WeekStrip(
    weekStart: LocalDate,
    selectedDate: LocalDate,
    today: LocalDate,
    locale: Locale,
    onDateSelected: (LocalDate) -> Unit,
) {
  Row(
      Modifier.fillMaxWidth().padding(horizontal = 16.dp).testTag(C.Tag.planning_week),
      horizontalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    repeat(7) { offset ->
      val date = weekStart.plusDays(offset.toLong())
      WeekDay(date, selectedDate, today, locale, onDateSelected, Modifier.weight(1f))
    }
  }
}

@Composable
private fun WeekDay(
    date: LocalDate,
    selectedDate: LocalDate,
    today: LocalDate,
    locale: Locale,
    onDateSelected: (LocalDate) -> Unit,
    modifier: Modifier = Modifier,
) {
  val selected = date == selectedDate
  val formats = displayDateTimeFormats()
  val supported = PlanningDates.isSupported(date)
  val unavailableLabel = stringResource(R.string.planning_date_unavailable)
  val todayText = stringResource(R.string.planning_today)
  Surface(
      color =
          if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
      contentColor =
          if (selected) MaterialTheme.colorScheme.onPrimary
          else MaterialTheme.colorScheme.onSurface,
      shape = RoundedCornerShape(24.dp),
      border =
          if (date == today && !selected)
              androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
          else null,
      modifier =
          modifier
              .testTag(C.Tag.planningDay(date.toString()))
              .selectable(
                  selected,
                  enabled = supported,
                  role = Role.Tab,
                  onClick = { onDateSelected(date) },
              )
              .semantics(mergeDescendants = true) {
                contentDescription =
                    dayDescription(date, today, supported, todayText, unavailableLabel, formats)
              },
  ) {
    Column(
        Modifier.padding(horizontal = 2.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(
          date.dayOfWeek.getDisplayName(TextStyle.SHORT, locale),
          style = MaterialTheme.typography.bodySmall,
      )
      Text(
          if (supported) String.format(Locale.ROOT, "%02d", date.dayOfMonth) else "—",
          style = MaterialTheme.typography.titleMedium,
      )
    }
  }
}

private fun dayDescription(
    date: LocalDate,
    today: LocalDate,
    supported: Boolean,
    todayText: String,
    unavailableLabel: String,
    formats: DateTimeFormats,
): String {
  if (!supported) return unavailableLabel
  val formattedDate = formats.date(date)
  return if (date == today) "$formattedDate, $todayText" else formattedDate
}

@Composable
internal fun PlanningAgenda(
    state: PlanningUiState,
    zoneId: ZoneId,
    onRetry: () -> Unit,
    onItemClick: ((PlanningItem) -> Unit)?,
    now: Instant,
    modifier: Modifier = Modifier,
    listEnd: Dp = 96.dp,
    canAdd: Boolean = false,
    canOpenItem: (PlanningItem) -> Boolean = { true },
    doseActions: DoseActions? = null,
    header: (@Composable () -> Unit)? = null,
    caregiverOf: String? = null,
    onJumpShown: (PlanningListJump) -> Unit,
) {
  // Save scrolling with the tab, but start at the top when a different day is selected.
  val listState =
      rememberSaveable(state.selectedDate.toString(), saver = LazyListState.Saver) {
        LazyListState()
      }
  val timeFormatter = displayDateTimeFormats().clockFormatter()
  val isToday = state.selectedDate == state.today
  // One column of times for the whole list, as wide as its widest time, so the cards line up
  val timeColumnWidth =
      rememberTimeColumnWidth(
          state.scheduledItems.mapNotNull {
            (it.timing as? PlanningTiming.Timed)?.instant?.atZone(zoneId)?.format(timeFormatter)
          } +
              listOfNotNull(
                  stringResource(R.string.planning_today).takeIf {
                    isToday && state.untimedItems.isNotEmpty()
                  }
              )
      )
  val row =
      @Composable { item: PlanningItem ->
        PlanningRow(
            item,
            now,
            zoneId,
            timeFormatter,
            isToday,
            timeColumnWidth,
            onItemClick.takeIf { canOpenItem(item) }?.let { open -> { open(item) } },
            // Today's medications get their doses to tick, found by the entry's key
            medication = state.todayMedications.find { it.key == item.key }.takeIf { isToday },
            doseActions = doseActions,
        )
      }
  val hasItems = state.untimedItems.isNotEmpty() || state.scheduledItems.isNotEmpty()
  val errorTitle =
      caregiverOf?.let { stringResource(R.string.planning_error_for, it) }
          ?: stringResource(R.string.planning_error)
  val errorCard = @Composable { PlanningErrorCard(errorTitle, onRetry) }
  Column(modifier.fillMaxWidth()) {
    when {
      state.isNotShared && caregiverOf != null -> NotSharedAgenda(header, caregiverOf)
      !hasItems && (state.isLoading || state.hasError) ->
          PlaceholderAgenda(header, state.hasError, errorCard)
      !hasItems ->
          EmptyAgenda(
              header,
              canAdd,
              caregiverOf?.let { hiddenPlanningText(it, state.hiddenSections) },
          )
      else -> CachedAgenda(state, listState, listEnd, header, errorCard, onJumpShown, row)
    }
  }
}

/** A caregiver's agenda when the patient doesn't share it: the calendar and the sharing note. */
@Composable
private fun NotSharedAgenda(header: (@Composable () -> Unit)?, caregiverOf: String) {
  // Keep calendar navigation available without showing the patient's unshared entries.
  Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
    header?.invoke()
    NotSharedMessage(caregiverOf, CarePermission.PLANNING)
  }
}

/** The agenda before any entry is known: placeholder rows while reading, or the error. */
@Composable
private fun PlaceholderAgenda(
    header: (@Composable () -> Unit)?,
    hasError: Boolean,
    errorCard: @Composable () -> Unit,
) {
  // Nothing to show yet: placeholder rows while reading, or the error and its Retry
  Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
    header?.invoke()
    if (hasError) errorCard() else PlanningSkeleton()
  }
}

/**
 * The agenda of a day without entries, with a hint to add something when [canAdd]. With [hidden],
 * the line naming what the patient keeps private, the day says "Nothing shared" rather than
 * "Nothing planned": a caregiver who doesn't see everything can't tell the day is free.
 */
@Composable
private fun EmptyAgenda(header: (@Composable () -> Unit)?, canAdd: Boolean, hidden: String?) {
  Column(
      Modifier.fillMaxSize()
          .then(if (header != null) Modifier.verticalScroll(rememberScrollState()) else Modifier)
          .padding(bottom = if (header != null) 96.dp else 0.dp),
      verticalArrangement = if (header == null) Arrangement.Center else Arrangement.Top,
      horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    header?.invoke()
    Column(
        Modifier.padding(24.dp).testTag(C.Tag.planning_empty),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Text(
          stringResource(
              if (hidden != null) R.string.planning_empty_shared else R.string.planning_empty
          ),
          style = MaterialTheme.typography.titleLarge,
      )
      Spacer(Modifier.height(8.dp))
      if (hidden != null)
          Text(
              hidden,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              textAlign = TextAlign.Center,
          )
      if (canAdd)
          Text(
              stringResource(R.string.planning_empty_hint),
              style = MaterialTheme.typography.bodyMedium,
          )
    }
  }
}

/**
 * The day's entries, untimed ones first. They stay readable while they refresh or after a failed
 * read, with the [errorCard] scrolling at the top of the list.
 */
@Composable
private fun CachedAgenda(
    state: PlanningUiState,
    listState: LazyListState,
    listEnd: Dp,
    header: (@Composable () -> Unit)?,
    errorCard: @Composable () -> Unit,
    onJumpShown: (PlanningListJump) -> Unit,
    row: @Composable (PlanningItem) -> Unit,
) {
  // The list keeps its first row in place when the card appears above it, which would leave the
  // card off screen: show it when a read fails, but not again when the screen is recreated
  val errorIndex = if (header != null) 1 else 0
  var errorShown by rememberSaveable { mutableStateOf(state.hasError) }
  LaunchedEffect(state.hasError) {
    if (state.hasError && !errorShown) listState.animateScrollToItem(errorIndex)
    errorShown = state.hasError
  }
  val flash = rememberJumpFlash(state, listState, header != null, onJumpShown)
  val flashed =
      @Composable { item: PlanningItem ->
        RowSpacing {
          if (item.key in flash.keys) FlashedRow(item, flash.alpha) { row(item) } else row(item)
        }
      }
  if (state.isLoading) {
    val label = stringResource(R.string.planning_loading)
    LinearProgressIndicator(
        Modifier.fillMaxWidth().testTag(C.Tag.planning_loading).semantics {
          contentDescription = label
        }
    )
  }
  LazyColumn(
      Modifier.testTag(C.Tag.planning_list),
      state = listState,
      contentPadding = PaddingValues(bottom = listEnd),
  ) {
    // Compact windows give the header and agenda one viewport, without nested lazy lists.
    if (header != null) item(key = "calendar-header") { header() }
    // A pinned card would leave no room for the rows on a short window at a large font.
    if (state.hasError) item(key = "error") { errorCard() }
    // A single scrolling agenda keeps untimed medications before all timed entries.
    if (state.untimedItems.isNotEmpty()) {
      item(key = "section:no-time") {
        AgendaHeading(R.string.planning_no_set_time, C.Tag.planning_no_set_time)
      }
      items(state.untimedItems, key = { it.key }) { item -> flashed(item) }
    }
    if (state.scheduledItems.isNotEmpty()) {
      item(key = "section:scheduled") {
        AgendaHeading(R.string.planning_scheduled, C.Tag.planning_scheduled)
      }
      items(state.scheduledItems, key = { it.key }) { item -> flashed(item) }
    }
  }
}

/**
 * The hour grid of [state]'s period, 3 days or Week, under the controls of [top], or what stands in
 * for it: the not-shared message for a caregiver, then placeholders while nothing is read yet, or
 * the error and its Retry.
 *
 * @param gridEnd room below the end of the day, for the floating Add button
 * @param scrollsTop whether [top] scrolls away above the grid, on a short window or at a large
 *   font, so the hours keep the whole height
 */
@Composable
private fun PlanningHourGrid(
    state: PlanningUiState,
    zoneId: ZoneId,
    locale: Locale,
    now: Instant,
    actions: PlanningActions,
    caregiverOf: String?,
    gridEnd: Dp,
    scrollsTop: Boolean,
    modifier: Modifier,
    top: @Composable () -> Unit,
) {
  val notShared = state.isNotShared && caregiverOf != null
  val showsGrid = !notShared && state.showsGrid
  val errorTitle =
      caregiverOf?.let { stringResource(R.string.planning_error_for, it) }
          ?: stringResource(R.string.planning_error)
  val scrolls = scrollsTop || !showsGrid
  val outer = rememberScrollState()
  // Scrolling up first moves the controls out of sight, then the hours
  val controlsFirst =
      remember(outer) {
        object : NestedScrollConnection {
          override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset =
              if (available.y < 0) Offset(0f, -outer.dispatchRawDelta(-available.y))
              else Offset.Zero
        }
      }
  BoxWithConstraints(modifier.fillMaxWidth()) {
    val viewport = maxHeight
    Column(
        Modifier.fillMaxSize()
            .then(
                if (scrolls) Modifier.nestedScroll(controlsFirst).verticalScroll(outer)
                else Modifier
            )
    ) {
      top()
      when {
        notShared -> NotSharedMessage(caregiverOf.orEmpty(), CarePermission.PLANNING)
        !showsGrid ->
            if (state.hasError) PlanningErrorCard(errorTitle, actions.onRetry)
            else PlanningSkeleton()
        else -> {
          // Cached entries stay readable while they refresh or after a failed read
          if (state.isLoading) {
            val label = stringResource(R.string.planning_loading)
            LinearProgressIndicator(
                Modifier.fillMaxWidth().testTag(C.Tag.planning_loading).semantics {
                  contentDescription = label
                }
            )
          }
          if (state.hasError) PlanningErrorCard(errorTitle, actions.onRetry)
          // Nothing planned on these days, once read: a card over the empty hours says so
          val isEmpty =
              !state.isLoading &&
                  !state.hasError &&
                  !hasGridEntries(state.itemsByDay, state.gridDays, zoneId)
          PlanningGrid(
              state.view,
              state.gridDays,
              state.itemsByDay,
              HourGridSizes,
              state.today,
              zoneId,
              locale,
              now = now,
              onOpenInList = actions.onOpenInList,
              modifier =
                  (if (scrolls) Modifier.height(viewport) else Modifier.weight(1f)).periodSwipe(
                      state,
                      actions,
                  ),
              gridEnd = gridEnd,
          ) {
            // Below the time, which the grid opens a third of the way down
            if (isEmpty) {
              NothingPlannedCard(
                  state.view,
                  state.nextEntry,
                  zoneId,
                  Modifier.align(EMPTY_CARD_ALIGNMENT).padding(horizontal = Spacing.md),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun AgendaHeading(@StringRes label: Int, tag: String) {
  Text(
      stringResource(label),
      Modifier.padding(horizontal = 16.dp, vertical = 12.dp).testTag(tag).semantics { heading() },
      style = MaterialTheme.typography.titleSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
}

/**
 * The space around a row of the agenda: 16 dp at the sides, 8 dp between rows. Rows stop at
 * [ROW_MAX_WIDTH], so held sideways a line stays easy to read and the Add button sits beside them.
 */
@Composable
private fun RowSpacing(content: @Composable () -> Unit) {
  Box(
      Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs).widthIn(max = ROW_MAX_WIDTH)
  ) {
    content()
  }
}

/**
 * Three gray rows in the shape of the agenda's cards while nothing is known yet, so the list
 * doesn't jump when the entries arrive. Read out as loading.
 */
@Composable
private fun PlanningSkeleton() {
  val label = stringResource(R.string.planning_loading)
  Column(
      Modifier.fillMaxWidth().testTag(C.Tag.planning_loading).semantics {
        contentDescription = label
      }
  ) {
    repeat(SKELETON_ROWS) {
      RowSpacing {
        Box(
            Modifier.fillMaxWidth()
                .height(SKELETON_ROW_HEIGHT)
                .background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.large)
                .testTag(C.Tag.planning_skeleton)
        )
      }
    }
  }
}

/**
 * Why the planning couldn't be read, with a Retry. A caregiver reads the patient's name in it, so
 * they know whose planning failed.
 */
@Composable
private fun PlanningErrorCard(title: String, onRetry: () -> Unit) {
  RowSpacing {
    StoneCard(Modifier.testTag(C.Tag.planning_error)) {
      Column(
          Modifier.padding(Spacing.lg),
          verticalArrangement = Arrangement.spacedBy(Spacing.sm),
      ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(
            stringResource(R.string.planning_error_hint),
            Modifier.testTag(C.Tag.planning_error_hint),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LakeButton(
            text = stringResource(R.string.planning_retry),
            onClick = onRetry,
            style = LakeButtonStyle.Outlined,
            modifier = Modifier.testTag(C.Tag.planning_retry),
        )
      }
    }
  }
}

private const val SKELETON_ROWS = 3

/** About one row: a title and a detail line in their card. */
private val SKELETON_ROW_HEIGHT = 72.dp

/** Rows stop at 512 dp, on the left, in a wide window. */
private val ROW_MAX_WIDTH = 512.dp

/** Room kept at the end of a compact row for the floating Add button beside it. */
private val FLOATING_ADD_ROOM = 88.dp

/** Where an empty grid's card lies over its days: three quarters down, below the time. */
private val EMPTY_CARD_ALIGNMENT = BiasAlignment(0f, 0.5f)
