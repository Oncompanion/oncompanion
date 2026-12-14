// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.overview.caregiver

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.se.oncompanion.model.session.SyncState
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.carecircle.CareCircleButton
import com.github.se.oncompanion.ui.carecircle.CareCircleButtonSide
import com.github.se.oncompanion.ui.carecircle.CareCircleButtonState
import com.github.se.oncompanion.ui.carecircle.ChosenPatient
import com.github.se.oncompanion.ui.carecircle.FollowedPatient
import com.github.se.oncompanion.ui.carecircle.LakeBoats
import com.github.se.oncompanion.ui.carecircle.WhoseCareSheet
import com.github.se.oncompanion.ui.carecircle.WhoseCareSwitch
import com.github.se.oncompanion.ui.common.PaperLakeHeader
import com.github.se.oncompanion.ui.common.PaperLakeStatusBar
import com.github.se.oncompanion.ui.common.SyncStatusLine
import com.github.se.oncompanion.ui.common.isPaperLakeHeaderBand
import com.github.se.oncompanion.ui.navigation.BottomBarUiState
import com.github.se.oncompanion.ui.navigation.NavigationActions
import com.github.se.oncompanion.ui.navigation.Screen
import com.github.se.oncompanion.ui.navigation.Tab
import com.github.se.oncompanion.ui.navigation.TopLevelNavigation
import com.github.se.oncompanion.ui.overview.Greeting
import com.github.se.oncompanion.ui.overview.OverviewShortcut
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.lakeColors
import com.github.se.oncompanion.ui.tour.tourTarget
import java.time.LocalTime

/**
 * The caregiver's own Overview (design: M3, "Overview · Caregiver · Alex's day"): "Good morning,
 * Marc" on the Paper lake header, then "Alex's day", with only what Alex shares.
 *
 * @param patient the patient the caregiver follows
 * @param onOpenAppointment opens the appointment in Next up
 * @param onOpenEvent opens the event in Next up
 * @param whoseCare what the three-people button in the header opens: "Whose care?", as a sheet; its
 *   ViewModel also says whether someone logged something new, for the button's dot
 * @param bottomBar what the navigation shows: a caregiver's has no Prescriptions tab
 * @param note the gentle note the caregiver writes to the patient, and the last one sent
 * @param syncStatus the app's sync status, for the line under the title while a change waits
 */
@Composable
fun CaregiverOverviewScreen(
    viewModel: CaregiverOverviewViewModel,
    patient: ChosenPatient,
    navigationActions: NavigationActions,
    onOpenAppointment: (String) -> Unit,
    onOpenEvent: (String) -> Unit,
    whoseCare: WhoseCareSwitch,
    modifier: Modifier = Modifier,
    bottomBar: BottomBarUiState = BottomBarUiState(caregiverMode = true),
    note: GentleNoteViewModel =
        viewModel(key = "note-${patient.uid}") { GentleNoteViewModel(patient.uid) },
    syncStatus: SyncState = SyncState.SYNCED,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val noteState by note.uiState.collectAsStateWithLifecycle()
  // "Note sent" stays while the caregiver is on the Overview, rotation included, not once they left
  val activity = LocalActivity.current
  DisposableEffect(note) {
    onDispose { if (activity?.isChangingConfigurations != true) note.forgetSent() }
  }
  val whoseCareState by whoseCare.viewModel.uiState.collectAsStateWithLifecycle()
  // Kept open across a rotation, as the patient's sheets
  var isWhoseCareOpen by rememberSaveable { mutableStateOf(false) }
  var isHelpOpen by rememberSaveable { mutableStateOf(false) }
  // Keeps the date, the greeting and Next up current while the Overview is shown
  LifecycleResumeEffect(viewModel) {
    val following = viewModel.followToday()
    onPauseOrDispose { following.cancel() }
  }
  // Only while it is on screen: what the person logs with the phone locked isn't seen yet
  LifecycleResumeEffect(whoseCare.viewModel, patient.uid) {
    whoseCare.viewModel.show(patient.uid)
    onPauseOrDispose { whoseCare.viewModel.show(null) }
  }
  TopLevelNavigation(
      selectedTab = Tab.OVERVIEW,
      onTabSelected = { tab -> navigationActions.navigateToTab(tab.route) },
      state = bottomBar,
  ) { navigationBar ->
    CaregiverOverviewContent(
        uiState = uiState,
        patientName = patient.firstName,
        newsKey = whoseCareState.newsKey,
        lake = patient to whoseCareState.lakeBoats(patient.uid),
        actions =
            CaregiverOverviewActions(
                onOpenPlanning = {
                  navigationActions.navigateToPlanningOn(uiState.now.toLocalDate())
                },
                onOpenAppointment = onOpenAppointment,
                onOpenEvent = onOpenEvent,
                onOpenJournal = { navigationActions.navigateTo(OverviewShortcut.SYMPTOMS.route) },
                onRetry = viewModel::retry,
                onSwitchPatient = { isWhoseCareOpen = true },
                onChoosePatient = whoseCare.onChoose,
                onOpenProfile = { navigationActions.navigateTo(OverviewShortcut.PROFILE.route) },
                onOpenShortcut = { navigationActions.navigateTo(it.route) },
                onOpenHelp = { isHelpOpen = true },
                onWriteNote = note::open,
            ),
        modifier = modifier,
        noteSentAt = noteState.sentAt,
        bottomBar = navigationBar ?: {},
        syncStatus = syncStatus,
    )
  }
  if (isWhoseCareOpen) {
    // Closed first, so Back from the invite code never comes back to it open
    WhoseCareSheet(
        viewModel = whoseCare.viewModel,
        currentUid = patient.uid,
        onDismiss = { isWhoseCareOpen = false },
        onChoose = {
          isWhoseCareOpen = false
          whoseCare.onChoose(it)
        },
        onFollowSomeoneNew = {
          isWhoseCareOpen = false
          whoseCare.onFollowSomeoneNew()
        },
        onSignedOut = whoseCare.onSignedOut,
    )
  }
  if (isHelpOpen) {
    HelpSheet(
        actions = uiState.helpActions,
        patientName = patient.firstName,
        onDismiss = { isHelpOpen = false },
        // Closed first, so Back from the form comes back to the Overview without it
        onHelp = { action ->
          isHelpOpen = false
          action.route(uiState.now.toLocalDate())?.let(navigationActions::navigateTo) ?: note.open()
        },
        onScanPrescription = {
          isHelpOpen = false
          navigationActions.navigateTo(Screen.PRESCRIPTION_SCAN)
        },
    )
  }
  if (noteState.isWriting) {
    GentleNoteSheet(
        uiState = noteState,
        patientName = patient.firstName,
        onClose = note::close,
        onPick = note::pick,
        onEdit = note::edit,
        onSend = note::send,
    )
  }
}

/**
 * What the caregiver can do from their Overview.
 *
 * @property onOpenPlanning opens the patient's Planning
 * @property onOpenAppointment opens the appointment with this ID
 * @property onOpenEvent opens the event with this ID
 * @property onOpenJournal opens the patient's symptom journal
 * @property onRetry loads the Overview again after an error
 * @property onSwitchPatient opens "Whose care?" to follow another patient
 * @property onOpenProfile opens the caregiver's profile
 * @property onOpenShortcut opens the section of a shortcut tile
 * @property onOpenHelp opens "Help Alex", what the caregiver may add for the patient
 * @property onWriteNote opens "A note for Alex", a new gentle note for the patient
 */
data class CaregiverOverviewActions(
    val onOpenPlanning: () -> Unit = {},
    val onOpenAppointment: (String) -> Unit = {},
    val onOpenEvent: (String) -> Unit = {},
    val onOpenJournal: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onSwitchPatient: () -> Unit = {},
    val onChoosePatient: (FollowedPatient) -> Unit = {},
    val onOpenProfile: () -> Unit = {},
    val onOpenShortcut: (OverviewShortcut) -> Unit = {},
    val onOpenHelp: () -> Unit = {},
    val onWriteNote: () -> Unit = {},
)

/**
 * Stateless content of the caregiver's Overview, so each state can be tested without a ViewModel.
 * Everything scrolls together, so a large font or a phone held sideways never hides the day.
 *
 * @param newsKey which entries of the people followed are new, for the header button's dot and
 *   glow; `null` when none is
 * @param lake the person shown and who sails behind them, on the header's lake; none without it
 * @param noteSentAt when the caregiver last sent the patient a note, for "Note sent to Alex at
 *   09:12 · Send another" at the bottom; `null` hides it
 * @param syncStatus the app's sync status, for the line under the title while a change waits
 */
@Composable
fun CaregiverOverviewContent(
    uiState: CaregiverOverviewUiState,
    patientName: String,
    actions: CaregiverOverviewActions,
    modifier: Modifier = Modifier,
    newsKey: String? = null,
    lake: Pair<ChosenPatient, LakeBoats>? = null,
    bottomBar: @Composable () -> Unit = {},
    noteSentAt: LocalTime? = null,
    syncStatus: SyncState = SyncState.SYNCED,
) {
  Scaffold(
      modifier = modifier.testTag(C.Tag.caregiver_overview_screen),
      bottomBar = bottomBar,
      containerColor = MaterialTheme.lakeColors.stone.page,
  ) { innerPadding ->
    val layoutDirection = LocalLayoutDirection.current
    // The header draws behind the status bar, so the top inset is kept inside it
    Box(
        Modifier.fillMaxSize()
            .padding(
                start = innerPadding.calculateStartPadding(layoutDirection),
                end = innerPadding.calculateEndPadding(layoutDirection),
                bottom = innerPadding.calculateBottomPadding(),
            )
    ) {
      // The day ends above "Note sent", which is drawn over it: a message never covers an action
      var noteSentHeight by remember { mutableIntStateOf(0) }
      Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PaperLakeHeader(
            uiState.now.toLocalTime(),
            Modifier.testTag(C.Tag.overview_header),
            lifted = lake != null,
        ) {
          // Not on the band (sideways, large font): no room, the header's button switches
          if (lake != null && !isPaperLakeHeaderBand()) {
            CaregiverLake(
                shown = lake.first,
                boats = lake.second,
                onChoose = actions.onChoosePatient,
                onOpenWhoseCare = actions.onSwitchPatient,
                modifier = Modifier.matchParentSize(),
            )
          }
          CaregiverHeader(uiState, newsKey, actions, syncStatus)
        }
        // Rises over the lake's lower edge with rounded corners, as in the design
        CaregiverDay(
            uiState,
            patientName,
            actions,
            Modifier.overLake()
                .background(
                    MaterialTheme.lakeColors.stone.page,
                    MaterialTheme.shapes.extraLarge.top(),
                )
                .testTag(C.Tag.caregiver_overview_day),
        )
        if (noteSentAt != null) {
          Spacer(Modifier.height(with(LocalDensity.current) { noteSentHeight.toDp() }))
        }
      }
      if (noteSentAt != null) {
        NoteSent(
            patientName,
            noteSentAt,
            actions.onWriteNote,
            Modifier.align(Alignment.BottomCenter).onSizeChanged { noteSentHeight = it.height },
        )
      }
      // Drawn last, so scrolled content passes under it rather than under the clock and icons
      PaperLakeStatusBar(uiState.now.toLocalTime(), Modifier.testTag(C.Tag.overview_status_bar))
    }
  }
}

/**
 * "Good morning, Marc", today's date, "Whose care?" and the profile, on the sky of the header, and
 * under them the line saying a change waits to sync.
 */
@Composable
private fun CaregiverHeader(
    uiState: CaregiverOverviewUiState,
    newsKey: String?,
    actions: CaregiverOverviewActions,
    syncStatus: SyncState,
) {
  val titleStyle =
      if (isPaperLakeHeaderBand()) MaterialTheme.typography.headlineMedium
      else MaterialTheme.typography.headlineLarge
  CompositionLocalProvider(LocalContentColor provides MaterialTheme.lakeColors.onHorizon) {
    Column(
        Modifier.fillMaxWidth()
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(
                start = Spacing.lgPlus,
                top = Spacing.lg,
                end = Spacing.sm,
                bottom = Spacing.lg,
            ),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
      Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Box(Modifier.weight(1f)) { Greeting(uiState.firstName, uiState.now, titleStyle) }
        CareCircleButton(
            CareCircleButtonSide.CAREGIVER,
            CareCircleButtonState(newsKey),
            onClick = actions.onSwitchPatient,
        )
        val profile = OverviewShortcut.PROFILE
        IconButton(
            onClick = actions.onOpenProfile,
            modifier = Modifier.testTag(profile.testTag).tourTarget(profile.testTag),
        ) {
          Icon(painterResource(profile.icon), contentDescription = stringResource(profile.label))
        }
      }
      // Across the whole width, under the greeting and the buttons
      SyncStatusLine(syncStatus, Modifier.padding(end = Spacing.md))
    }
  }
}

/** Moves "Alex's day" up over the lake's lower edge without leaving a gap under it. */
private fun Modifier.overLake(): Modifier = layout { measurable, constraints ->
  val placeable = measurable.measure(constraints)
  val overlap = DAY_OVER_LAKE.roundToPx()
  layout(placeable.width, placeable.height - overlap) { placeable.place(0, -overlap) }
}

/** How far "Alex's day" reaches up over the lake (design: M3, header 315, day at 303). */
private val DAY_OVER_LAKE = 12.dp

/** [this] with square bottom corners, for a page that rises over the lake. */
private fun CornerBasedShape.top() = copy(bottomStart = ZeroCornerSize, bottomEnd = ZeroCornerSize)
