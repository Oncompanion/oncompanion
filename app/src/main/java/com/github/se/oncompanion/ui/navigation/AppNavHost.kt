// Co-authored-by: ChatGPT <noreply@openai.com>

// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>
// Co-authored-by: Codex <noreply@openai.com>

package com.github.se.oncompanion.ui.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.navigation
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.github.se.oncompanion.domain.auth.SignOutProvider
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.medication.scan.ScanPhotoStore
import com.github.se.oncompanion.model.session.SyncState
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.ui.appointment.AppointmentDetailScreen
import com.github.se.oncompanion.ui.appointment.AppointmentDetailViewModel
import com.github.se.oncompanion.ui.appointment.AppointmentFormScreen
import com.github.se.oncompanion.ui.appointment.AppointmentFormViewModel
import com.github.se.oncompanion.ui.auth.AccountCheckScreen
import com.github.se.oncompanion.ui.auth.AccountSwitchViewModel
import com.github.se.oncompanion.ui.auth.AfterSignIn
import com.github.se.oncompanion.ui.auth.GoogleCredentialProvider
import com.github.se.oncompanion.ui.auth.SessionBoundary
import com.github.se.oncompanion.ui.auth.SignInScreen
import com.github.se.oncompanion.ui.auth.rememberGoogleCredentialProvider
import com.github.se.oncompanion.ui.carecircle.CareCircleInviteScreen
import com.github.se.oncompanion.ui.carecircle.CareCircleInviteViewModel
import com.github.se.oncompanion.ui.carecircle.CareCircleMemberFormScreen
import com.github.se.oncompanion.ui.carecircle.CareCircleMemberFormViewModel
import com.github.se.oncompanion.ui.carecircle.CareCircleMemberScreen
import com.github.se.oncompanion.ui.carecircle.CareCircleMemberViewModel
import com.github.se.oncompanion.ui.carecircle.CareCircleScreen
import com.github.se.oncompanion.ui.carecircle.CareCircleViewModel
import com.github.se.oncompanion.ui.carecircle.CaregiverModeViewModel
import com.github.se.oncompanion.ui.carecircle.ChosenPatient
import com.github.se.oncompanion.ui.carecircle.FollowedPatient
import com.github.se.oncompanion.ui.carecircle.JoinCareCircleScreen
import com.github.se.oncompanion.ui.carecircle.JoinCareCircleViewModel
import com.github.se.oncompanion.ui.carecircle.WhoseCareScreen
import com.github.se.oncompanion.ui.carecircle.WhoseCareSwitch
import com.github.se.oncompanion.ui.carecircle.WhoseCareViewModel
import com.github.se.oncompanion.ui.common.RejectedWriteSnackbar
import com.github.se.oncompanion.ui.common.SyncStatusViewModel
import com.github.se.oncompanion.ui.directory.HelpContactsScreen
import com.github.se.oncompanion.ui.events.EventDetailScreen
import com.github.se.oncompanion.ui.events.EventDetailViewModel
import com.github.se.oncompanion.ui.events.EventsScreen
import com.github.se.oncompanion.ui.events.EventsViewModel
import com.github.se.oncompanion.ui.onboarding.InformationScreen
import com.github.se.oncompanion.ui.onboarding.OnboardingViewModel
import com.github.se.oncompanion.ui.onboarding.RoleScreen
import com.github.se.oncompanion.ui.overview.OverviewScreen
import com.github.se.oncompanion.ui.overview.OverviewViewModel
import com.github.se.oncompanion.ui.overview.caregiver.CaregiverOverviewScreen
import com.github.se.oncompanion.ui.overview.caregiver.CaregiverOverviewViewModel
import com.github.se.oncompanion.ui.planning.PlanningScreen
import com.github.se.oncompanion.ui.planning.PlanningViewModel
import com.github.se.oncompanion.ui.prescription.MedicationDetailScreen
import com.github.se.oncompanion.ui.prescription.MedicationDetailViewModel
import com.github.se.oncompanion.ui.prescription.PrescriptionDetailScreen
import com.github.se.oncompanion.ui.prescription.PrescriptionDetailViewModel
import com.github.se.oncompanion.ui.prescription.PrescriptionFormScreen
import com.github.se.oncompanion.ui.prescription.PrescriptionFormViewModel
import com.github.se.oncompanion.ui.prescription.PrescriptionsScreen
import com.github.se.oncompanion.ui.prescription.PrescriptionsViewModel
import com.github.se.oncompanion.ui.prescription.scan.ScanHandoffViewModel
import com.github.se.oncompanion.ui.prescription.scan.ScanScreen
import com.github.se.oncompanion.ui.profile.EditProfileScreen
import com.github.se.oncompanion.ui.profile.EditProfileViewModel
import com.github.se.oncompanion.ui.profile.ProfileScreen
import com.github.se.oncompanion.ui.profile.ProfileViewModel
import com.github.se.oncompanion.ui.reminder.ReminderPermissionViewModel
import com.github.se.oncompanion.ui.reminder.ReminderTarget
import com.github.se.oncompanion.ui.settings.AboutScreen
import com.github.se.oncompanion.ui.settings.AppearanceScreen
import com.github.se.oncompanion.ui.settings.CaregiverNotificationSettingsScreen
import com.github.se.oncompanion.ui.settings.CaregiverNotificationSettingsViewModel
import com.github.se.oncompanion.ui.settings.DateFormatScreen
import com.github.se.oncompanion.ui.settings.DateTimeSettingsScreen
import com.github.se.oncompanion.ui.settings.LanguageScreen
import com.github.se.oncompanion.ui.settings.NotificationSettingsScreen
import com.github.se.oncompanion.ui.settings.NotificationSettingsViewModel
import com.github.se.oncompanion.ui.settings.ScanNoticeScreen
import com.github.se.oncompanion.ui.settings.SettingsScreen
import com.github.se.oncompanion.ui.settings.SettingsViewModel
import com.github.se.oncompanion.ui.settings.TimeFormatScreen
import com.github.se.oncompanion.ui.symptom.AddSymptomScreen
import com.github.se.oncompanion.ui.symptom.AddSymptomViewModel
import com.github.se.oncompanion.ui.symptom.PickedSymptoms
import com.github.se.oncompanion.ui.symptom.SymptomDetailScreen
import com.github.se.oncompanion.ui.symptom.SymptomDetailViewModel
import com.github.se.oncompanion.ui.symptom.SymptomJournalScreen
import com.github.se.oncompanion.ui.symptom.SymptomJournalViewModel
import com.github.se.oncompanion.ui.symptom.SymptomSummaryScreen
import com.github.se.oncompanion.ui.symptom.SymptomSummaryViewModel
import com.github.se.oncompanion.ui.symptom.label
import com.github.se.oncompanion.ui.tour.CaregiverTour
import com.github.se.oncompanion.ui.tour.PatientTour
import java.time.Clock
import java.time.LocalDate

/**
 * The app's navigation graph. Each feature lives in its own nested graph ([Route]).
 *
 * Every feature added with [placeholderGraph] is a placeholder until its PR lands.
 *
 * The ViewModels take their repositories from the providers; tests put fakes there to check the
 * screens together, e.g. that a route's argument reaches its ViewModel.
 *
 * @param credentialProvider gets the Google ID token, for signing in and out; end-to-end tests pass
 *   one that signs in against the Auth emulator, as Google's account picker can't be driven
 * @param clock gives the current time to the screens that start from it (Overview, Planning, the
 *   event page, a new appointment); tests pass a fixed one so they don't depend on the day they run
 */
@Composable
fun AppNavHost(
    navController: NavHostController? = null,
    startRoute: String = Route.AUTH,
    credentialProvider: GoogleCredentialProvider = rememberGoogleCredentialProvider(),
    clock: Clock = Clock.systemDefaultZone(),
    reminderTarget: ReminderTarget? = null,
    onReminderHandled: () -> Boolean = { true },
    onReminderAccessChanged: () -> Unit = {},
) {
  SessionBoundary(credentialProvider) { afterCleanup, savedState, accountChanged ->
    val route =
        if (accountChanged && !afterCleanup) {
          // External account switches must resolve the new role instead of restoring the old graph.
          val start: StartViewModel = viewModel()
          val resolved by start.startRoute.collectAsStateWithLifecycle()
          resolved
        } else if (afterCleanup) Route.AUTH else startRoute
    if (route != null) {
      // One snackbar over every screen tells the user when the server undid one of their changes
      Box(Modifier.fillMaxSize()) {
        SessionNavHost(
            navController ?: rememberNavController(),
            route,
            credentialProvider,
            savedState,
            clock,
            reminderTarget,
            onReminderHandled,
            onReminderAccessChanged,
        )
        RejectedWriteSnackbar(Modifier.align(Alignment.BottomCenter))
      }
    }
  }
}

@Composable
private fun SessionNavHost(
    navController: NavHostController,
    startRoute: String,
    credentialProvider: GoogleCredentialProvider,
    savedState: androidx.lifecycle.SavedStateHandle,
    clock: Clock,
    reminderTarget: ReminderTarget?,
    onReminderHandled: () -> Boolean,
    onReminderAccessChanged: () -> Unit,
) {
  val navigationActions = remember(navController) { NavigationActions(navController) }
  // Caregiver mode: the patient chosen in "Whose care?" (null for a patient), for every screen
  val caregiverMode: CaregiverModeViewModel = viewModel { CaregiverModeViewModel(savedState) }
  val chosenPatient = caregiverMode.patient.collectAsStateWithLifecycle()
  // What every tab's bottom bar shows: one count of the prescriptions to confirm for all of them
  val bottomBarViewModel: BottomBarViewModel = viewModel { BottomBarViewModel() }
  val counted = bottomBarViewModel.uiState.collectAsStateWithLifecycle()
  // Whether a change waits to sync, for every main tab: one wait for the session, whichever tab
  val syncStatusViewModel: SyncStatusViewModel = viewModel { SyncStatusViewModel() }
  val syncing = syncStatusViewModel.uiState.collectAsStateWithLifecycle()
  // Removed from the chosen patient's circle: the patients still followed, or joining a circle.
  // The list shows even with one left, so the caregiver sees who removed them is gone
  val lostAccess by caregiverMode.lostAccess.collectAsStateWithLifecycle()
  // Who removed them, until the message saying so went away on the screen they land on
  val removedFrom = rememberSaveable { mutableStateOf<String?>(null) }
  LaunchedEffect(lostAccess) {
    lostAccess?.let { firstName ->
      removedFrom.value = firstName
      caregiverMode.accessLossHandled()
      navigationActions.navigateAndClearBackStack(Screen.WHOSE_CARE_SWITCH)
    }
  }
  // Built once for this session: its screens read the patient, the bar and the message live
  val currentCredentialProvider = rememberUpdatedState(credentialProvider)
  val currentClock = rememberUpdatedState(clock)
  val currentOnReminderAccessChanged = rememberUpdatedState(onReminderAccessChanged)
  val graph =
      remember(navController) {
        SessionGraph(
            navController,
            navigationActions,
            caregiverMode,
            currentCredentialProvider,
            currentClock,
            currentOnReminderAccessChanged,
            chosenPatient,
            counted,
            syncing,
            removedFrom,
        )
      }

  val currentEntry by navController.currentBackStackEntryAsState()
  LaunchedEffect(reminderTarget, currentEntry, chosenPatient.value) {
    // Wait until sign-in/onboarding/account resolution has installed the patient's graph.
    if (reminderTarget == null || !canOpenReminder(currentEntry?.destination)) return@LaunchedEffect
    // The section a caregiver's reminder opens, which its access check confirmed is shared
    val shared =
        when (reminderTarget.kind) {
          ReminderTarget.Kind.CAREGIVER_APPOINTMENT -> CarePermission.PLANNING
          ReminderTarget.Kind.CAREGIVER_EVENT -> CarePermission.EVENTS
          ReminderTarget.Kind.CAREGIVER_PRESCRIPTION -> CarePermission.PRESCRIPTIONS
          else -> null
        }
    val patient = reminderTarget.id.substringBefore('/')
    if (shared != null && chosenPatient.value?.uid != patient) {
      caregiverMode.choose(
          FollowedPatient(patient, requireNotNull(reminderTarget.patientFirstName), setOf(shared))
      )
      navigationActions.navigateAndClearBackStack(Route.OVERVIEW)
      return@LaunchedEffect
    }
    if (onReminderHandled()) navigationActions.navigateTo(reminderTarget.route())
  }

  NavHost(navController = navController, startDestination = startRoute) {
    accountGraphs(graph)
    caregiverStartGraphs(graph)
    overviewGraph(graph)
    planningGraph(graph)
    eventsGraph(graph)
    symptomsGraph(graph)
    prescriptionsGraph(graph)
    careCircleGraph(graph)
    settingsAndProfileGraphs(graph)
  }
}

/**
 * What the session's screens share, read when each screen shows rather than when the graph is
 * built, so a new patient, count or message never rebuilds the navigation graph.
 *
 * @property navController the session's navigation
 * @property navigationActions the moves its screens make
 * @property caregiverMode the patient chosen in "Whose care?"
 * @param credentialProviderState gets the Google ID token, for signing in and out
 * @param clockState the current time, for the screens that start from it
 * @param onReminderAccessChangedState tells the app that the reminders' access changed
 * @param chosenPatientState the chosen patient, `null` for a patient
 * @param countedState what the bottom bar counts
 * @param syncStatusState whether a change waits to sync, as the main tabs show it
 * @param removedFromState who removed the caregiver, until the message saying so went away
 */
private class SessionGraph(
    val navController: NavHostController,
    val navigationActions: NavigationActions,
    val caregiverMode: CaregiverModeViewModel,
    private val credentialProviderState: State<GoogleCredentialProvider>,
    private val clockState: State<Clock>,
    private val onReminderAccessChangedState: State<() -> Unit>,
    private val chosenPatientState: State<ChosenPatient?>,
    private val countedState: State<BottomBarUiState>,
    private val syncStatusState: State<SyncState>,
    removedFromState: MutableState<String?>,
) {
  /** Gets the Google ID token, for signing in and out. */
  val credentialProvider: GoogleCredentialProvider
    get() = credentialProviderState.value

  /** The current time, for the screens that start from it. */
  val clock: Clock
    get() = clockState.value

  /** Tells the app that the reminders' access changed. */
  val onReminderAccessChanged: () -> Unit
    get() = onReminderAccessChangedState.value

  /** The patient chosen in "Whose care?", `null` for a patient. */
  val chosenPatient: ChosenPatient?
    get() = chosenPatientState.value

  /** What every tab's bottom bar shows, in caregiver mode while a patient is chosen. */
  val bottomBar: BottomBarUiState
    get() = countedState.value.copy(caregiverMode = chosenPatient != null)

  /** Whether a change waits to sync, for the line under each main tab's title. */
  val syncStatus: SyncState
    get() = syncStatusState.value

  /** Who removed the caregiver from their circle, until the message saying so went away. */
  var removedFrom by removedFromState

  /** Leaves caregiver mode and returns to sign-in, with nothing to go back to. */
  val signOut: () -> Unit = {
    caregiverMode.leave()
    navigationActions.navigateAndClearBackStack(Route.AUTH)
  }
}

/** Signing in, checking the account at startup, onboarding, and the tour that follows it. */
private fun NavGraphBuilder.accountGraphs(graph: SessionGraph) =
    with(graph) {
      navigation(startDestination = Screen.SIGN_IN, route = Route.AUTH) {
        composable(Screen.SIGN_IN) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          SignInScreen(
              credentialProvider = credentialProvider,
              onSignedIn = { next ->
                SignOutProvider.signOut.sessionStarted()
                // Whoever signs in starts in patient mode; a caregiver chooses again in
                // "Whose care?"
                caregiverMode.leave()
                navigationActions.complete {
                  navigateAndClearBackStack(
                      when (next) {
                        AfterSignIn.ONBOARDING -> Route.ONBOARDING
                        AfterSignIn.OVERVIEW -> Route.OVERVIEW
                        AfterSignIn.JOIN_CIRCLE -> Route.JOIN_CIRCLE
                        AfterSignIn.WHOSE_CARE -> Route.WHOSE_CARE
                      }
                  )
                }
              },
          )
        }
      }

      // The account couldn't be checked at startup: no role is guessed until Retry knows it
      navigation(startDestination = Screen.ACCOUNT_CHECK, route = Route.ACCOUNT_CHECK) {
        composable(Screen.ACCOUNT_CHECK) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          AccountCheckScreen(
              viewModel = viewModel { StartViewModel(decided = Route.ACCOUNT_CHECK) },
              switchViewModel = viewModel { AccountSwitchViewModel() },
              credentialProvider = credentialProvider,
              onChecked = { route ->
                navigationActions.complete { navigateAndClearBackStack(route) }
              },
              onSignedOut = signOut,
          )
        }
      }

      navigation(startDestination = Screen.ONBOARDING_ROLE, route = Route.ONBOARDING) {
        composable(Screen.ONBOARDING_ROLE) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          RoleScreen(
              viewModel = onboardingViewModel(navController, entry),
              onContinue = { navigationActions.navigateTo(Screen.ONBOARDING_INFORMATION) },
              onSignedOut = signOut,
              credentialProvider = credentialProvider,
          )
        }
        composable(Screen.ONBOARDING_INFORMATION) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          InformationScreen(
              viewModel = onboardingViewModel(navController, entry),
              // Onboarding is done: Back must not return to it. The tour comes first
              onSaved = { role ->
                navigationActions.complete { navigateAndClearBackStack(Screen.tour(role)) }
              },
              onSignedOut = signOut,
              onBack = { navigationActions.goBack() },
              credentialProvider = credentialProvider,
          )
        }
      }

      composable(
          Screen.TOUR,
          arguments =
              listOf(
                  navArgument(Screen.TOUR_ROLE) { type = NavType.StringType },
                  navArgument(Screen.TOUR_FROM_SETTINGS) {
                    type = NavType.BoolType
                    defaultValue = false
                  },
              ),
      ) { entry ->
        TourRoute(graph, entry)
      }
    }

/** The tour after onboarding or from Settings, which leaves for the role's first screen or back. */
@Composable
private fun TourRoute(graph: SessionGraph, entry: NavBackStackEntry) =
    with(graph) {
      val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
      // The route always carries both: its role is required, fromSettings has a default
      val args = entry.savedStateHandle
      val role =
          if (args.get<String>(Screen.TOUR_ROLE) == Role.CAREGIVER.name) Role.CAREGIVER
          else Role.PATIENT
      val fromSettings = args.get<Boolean>(Screen.TOUR_FROM_SETTINGS) == true
      // Skip and Finish lead to the same place: back to Settings, or the role's first screen,
      // which Back can't leave for the tour
      val leave = {
        if (fromSettings) navigationActions.goBack()
        else navigationActions.navigateAndClearBackStack(firstRouteOf(role))
      }
      if (role == Role.CAREGIVER) CaregiverTour(onSkip = leave, onFinish = leave)
      else PatientTour(onSkip = leave, onFinish = leave)
    }

/** Where a caregiver starts: joining a circle, then choosing whose care to follow. */
private fun NavGraphBuilder.caregiverStartGraphs(graph: SessionGraph) =
    with(graph) {
      navigation(startDestination = Screen.JOIN_CIRCLE, route = Route.JOIN_CIRCLE) {
        composable(Screen.JOIN_CIRCLE) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          JoinCareCircleScreen(
              viewModel = viewModel { JoinCareCircleViewModel(createSavedStateHandle()) },
              onBack =
                  { navigationActions.goBack() }.takeIf {
                    navController.previousBackStackEntry != null
                  },
              // Joined: choose whose care to follow (straight to them with a single patient)
              onDone = {
                navigationActions.complete { navigateAndClearBackStack(Route.WHOSE_CARE) }
              },
              onOpenProfile = { navigationActions.navigateTo(Screen.PROFILE) },
              onSignedOut = signOut,
              removedFrom = removedFrom,
              onRemovalShown = { removedFrom = null },
          )
        }
      }

      navigation(startDestination = Screen.WHOSE_CARE, route = Route.WHOSE_CARE) {
        composable(
            Screen.WHOSE_CARE,
            arguments =
                listOf(
                    navArgument(Screen.WHOSE_CARE_AUTO_SELECT) {
                      type = NavType.BoolType
                      defaultValue = true
                    }
                ),
        ) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          WhoseCareScreen(
              viewModel = viewModel { WhoseCareViewModel() },
              // No back arrow when it is the first screen (after joining, or at start)
              onBack =
                  navigationActions::goBack.takeIf { navController.previousBackStackEntry != null },
              // Their Overview, in caregiver mode
              onPatientChosen = { patient ->
                // Chosen while the message showed: it must not come back next time
                navigationActions.complete {
                  removedFrom = null
                  caregiverMode.choose(patient)
                  navigateAndClearBackStack(Route.OVERVIEW)
                }
              },
              onJoinAnother = { navigationActions.navigateTo(Screen.JOIN_CIRCLE) },
              autoSelectSingle = entry.arguments?.getBoolean(Screen.WHOSE_CARE_AUTO_SELECT) ?: true,
              onSignedOut = signOut,
              onNoPatient = {
                navigationActions.complete { navigateAndClearBackStack(Route.JOIN_CIRCLE) }
              },
              removedFrom = removedFrom,
              onRemovalShown = { removedFrom = null },
          )
        }
      }
    }

/** The Overview, the patient's or, in caregiver mode, the chosen patient's day. */
private fun NavGraphBuilder.overviewGraph(graph: SessionGraph) =
    with(graph) {
      navigation(startDestination = Screen.OVERVIEW, route = Route.OVERVIEW) {
        composable(Screen.OVERVIEW) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          // Only in caregiver mode: a patient never opens "Whose care?", so it never listens
          val whoseCare: @Composable () -> WhoseCareSwitch = {
            WhoseCareSwitch(
                viewModel = viewModel { WhoseCareViewModel() },
                // The Overview's ViewModel is keyed by the patient: their day replaces this one
                onChoose = caregiverMode::choose,
                // Back from the invite code returns to the Overview
                onFollowSomeoneNew = { navigationActions.navigateTo(Screen.JOIN_CIRCLE) },
                onSignedOut = signOut,
            )
          }
          OverviewRoute(navigationActions, chosenPatient, clock, bottomBar, syncStatus, whoseCare)
        }
      }
    }

/** The Planning tab, next to the Overview, and the appointments opened from it. */
private fun NavGraphBuilder.planningGraph(graph: SessionGraph) =
    with(graph) {
      navigation(startDestination = Screen.PLANNING, route = Route.PLANNING) {
        composable(Screen.PLANNING) { entry -> PlanningRoute(graph, entry) }
        composable(
            Screen.APPOINTMENT_DETAIL,
            arguments = listOf(navArgument(Screen.APPOINTMENT_ID) { type = NavType.StringType }),
        ) { entry ->
          AppointmentDetailRoute(graph, entry)
        }
        composable(
            Screen.APPOINTMENT_EDIT,
            arguments = listOf(navArgument(Screen.APPOINTMENT_ID) { type = NavType.StringType }),
        ) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          val id = requireNotNull(entry.arguments?.getString(Screen.APPOINTMENT_ID))
          // In caregiver mode, the chosen patient's appointment
          val form: AppointmentFormViewModel = viewModel {
            AppointmentFormViewModel(
                LocalDate.now(clock),
                appointmentId = id,
                patientUid = chosenPatient?.uid,
            )
          }
          AppointmentFormScreen(
              form,
              onBack = { navigationActions.goBack() },
              onSaved = { navigationActions.complete { goBack() } },
              onSignedOut = signOut,
              caregiverOf = chosenPatient?.firstName,
          )
        }
        composable(
            Screen.APPOINTMENT_ADD,
            arguments =
                listOf(
                    navArgument(Screen.APPOINTMENT_DATE) {
                      type = NavType.StringType
                      nullable = true
                      defaultValue = null
                    }
                ),
        ) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          val date =
              runCatching { LocalDate.parse(entry.arguments?.getString(Screen.APPOINTMENT_DATE)) }
                  .getOrNull()
                  ?.takeIf { it.year in 1..9999 } ?: LocalDate.now(clock)
          // In caregiver mode, the appointment goes in the chosen patient's planning
          val form: AppointmentFormViewModel = viewModel {
            AppointmentFormViewModel(date, patientUid = chosenPatient?.uid)
          }
          AppointmentFormScreen(
              form,
              onBack = { navigationActions.goBack() },
              caregiverOf = chosenPatient?.firstName,
              onSaved = { instant ->
                // A completion during an exit animation must not pop the calendar as well.
                navigationActions.complete {
                  navController.previousBackStackEntry
                      ?.savedStateHandle
                      ?.set(
                          Screen.APPOINTMENT_SAVED_DATE,
                          instant.atZone(form.zoneId).toLocalDate().toString(),
                      )
                  goBack()
                }
              },
          )
        }
      }
    }

/** The Events tab and an event's page. */
private fun NavGraphBuilder.eventsGraph(graph: SessionGraph) =
    with(graph) {
      navigation(startDestination = Screen.EVENTS, route = Route.EVENTS) {
        composable(Screen.EVENTS) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          EventsScreen(
              navigationActions,
              viewModel = viewModel { EventsViewModel() },
              bottomBar = bottomBar,
              syncStatus = syncStatus,
          )
        }
        composable(
            Screen.EVENT_DETAIL,
            arguments = listOf(navArgument(Screen.EVENT_ID) { type = NavType.StringType }),
        ) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          val eventId = entry.arguments?.getString(Screen.EVENT_ID).orEmpty()
          EventDetailScreen(
              eventId = eventId,
              // A second tap during the exit animation must not pop the screen below as well
              onBack = { navigationActions.goBack() },
              // In caregiver mode, the chosen patient's registration, read-only, when they
              // share Events
              viewModel =
                  viewModel {
                    EventDetailViewModel(eventId, clock = clock, patientUid = chosenPatient?.uid)
                  },
              caregiverOf = chosenPatient?.firstName,
          )
        }
      }
    }

/** The symptom journal, opened from the Overview shortcuts, and its forms and summary. */
private fun NavGraphBuilder.symptomsGraph(graph: SessionGraph) =
    with(graph) {
      navigation(startDestination = Screen.SYMPTOMS, route = Route.SYMPTOMS) {
        composable(Screen.SYMPTOMS) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          // In caregiver mode, the chosen patient's journal, read-only, when they share it
          val journal: @Composable ((@Composable () -> Unit)?) -> Unit = { navigationBar ->
            SymptomJournalScreen(
                navigationActions,
                viewModel = viewModel { SymptomJournalViewModel(patientUid = chosenPatient?.uid) },
                caregiverOf = chosenPatient?.firstName,
                bottomBar = navigationBar ?: {},
            )
          }
          // A caregiver's journal is a page of the patient's day, under their Overview tab
          if (chosenPatient != null) {
            TopLevelNavigation(
                selectedTab = Tab.OVERVIEW,
                onTabSelected = { navigationActions.navigateToTabFromPage(it.route) },
                state = bottomBar,
                content = journal,
            )
          } else {
            journal(null)
          }
        }
        composable(
            Screen.SYMPTOM_DETAIL,
            arguments = listOf(navArgument(Screen.SYMPTOM_DETAIL_ID) { type = NavType.StringType }),
        ) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          val symptomId = entry.arguments?.getString(Screen.SYMPTOM_DETAIL_ID).orEmpty()
          SymptomDetailScreen(
              navigationActions = navigationActions,
              // Scoped to this back stack entry, so each opened symptom has its own ViewModel
              viewModel =
                  viewModel { SymptomDetailViewModel(symptomId, patientUid = chosenPatient?.uid) },
              caregiverOf = chosenPatient?.firstName,
          )
        }
        composable(
            Screen.SYMPTOM_ADD,
            arguments =
                listOf(
                        Screen.SYMPTOM_PICKED,
                        Screen.SYMPTOM_DAY,
                        Screen.SYMPTOM_TIME,
                        Screen.SYMPTOM_NOTE,
                        Screen.SYMPTOM_OTHER,
                    )
                    .map {
                      navArgument(it) {
                        type = NavType.StringType
                        nullable = true
                        defaultValue = null
                      }
                    } +
                    navArgument(Screen.SYMPTOM_SPEAK) {
                      type = NavType.BoolType
                      defaultValue = false
                    },
        ) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          // Speak instead in the Overview's check-in sheet keeps what was filled in there;
          // what can't be read is left out
          val args = entry.arguments
          val picked =
              PickedSymptoms.fromArgs(
                  picked = args?.getString(Screen.SYMPTOM_PICKED),
                  date = args?.getString(Screen.SYMPTOM_DAY),
                  time = args?.getString(Screen.SYMPTOM_TIME),
                  notes = args?.getString(Screen.SYMPTOM_NOTE),
                  otherName = args?.getString(Screen.SYMPTOM_OTHER),
              )
          // "Speak how you feel" on the Overview, or Speak instead in its sheet, opens it listening
          val speak = entry.arguments?.getBoolean(Screen.SYMPTOM_SPEAK) == true
          // Saving returns to where the form was opened: the journal, where the new entry is at the
          // top, or the Overview
          // In caregiver mode, the symptom goes in the chosen patient's journal
          // The app's context, not the activity's: the ViewModel outlives a rotation
          val app = LocalContext.current.applicationContext
          AddSymptomScreen(
              viewModel =
                  viewModel {
                    AddSymptomViewModel(
                        patientUid = chosenPatient?.uid,
                        picked = picked,
                        symptomName = { app.getString(it.label) },
                        speakOnOpen = speak,
                    )
                  },
              onBack = navigationActions::goBack,
              onSaved = { navigationActions.complete { goBack() } },
              caregiverOf = chosenPatient?.firstName,
          )
        }
        composable(
            Screen.SYMPTOM_EDIT,
            arguments = listOf(navArgument(Screen.SYMPTOM_DETAIL_ID) { type = NavType.StringType }),
        ) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          val symptomId = entry.arguments?.getString(Screen.SYMPTOM_DETAIL_ID).orEmpty()
          // Saving returns to the detail, which shows the change
          // In caregiver mode, the chosen patient's symptom
          val app = LocalContext.current.applicationContext
          AddSymptomScreen(
              viewModel =
                  viewModel {
                    AddSymptomViewModel(
                        symptomId = symptomId,
                        patientUid = chosenPatient?.uid,
                        symptomName = { app.getString(it.label) },
                    )
                  },
              onBack = navigationActions::goBack,
              onSaved = { navigationActions.complete { goBack() } },
              caregiverOf = chosenPatient?.firstName,
          )
        }
        // The patient's own summary: the journal and their appointments offer it only to them
        composable(
            Screen.SYMPTOM_SUMMARY,
            arguments =
                listOf(
                    navArgument(Screen.SYMPTOM_SUMMARY_APPOINTMENT) {
                      type = NavType.StringType
                      nullable = true
                      defaultValue = null
                    }
                ),
        ) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          val appointmentId = entry.arguments?.getString(Screen.SYMPTOM_SUMMARY_APPOINTMENT)
          SymptomSummaryScreen(
              onBack = navigationActions::goBack,
              viewModel = viewModel { SymptomSummaryViewModel(appointmentId) },
          )
        }
      }
    }

/** The Prescriptions tab: the list, the details, the form and the scan. */
private fun NavGraphBuilder.prescriptionsGraph(graph: SessionGraph) =
    with(graph) {
      navigation(startDestination = Screen.PRESCRIPTIONS, route = Route.PRESCRIPTIONS) {
        composable(Screen.PRESCRIPTIONS) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          // The patient's tab, or a page of the patient's day under the caregiver's Overview tab
          TopLevelNavigation(
              selectedTab = if (chosenPatient == null) Tab.PRESCRIPTIONS else Tab.OVERVIEW,
              onTabSelected = {
                if (chosenPatient == null) navigationActions.navigateToTab(it.route)
                else navigationActions.navigateToTabFromPage(it.route)
              },
              state = bottomBar,
          ) { navigationBar ->
            PrescriptionsScreen(
                // In caregiver mode, the chosen patient's prescriptions, read-only, when they
                // share them
                viewModel = viewModel { PrescriptionsViewModel(patientUid = chosenPatient?.uid) },
                // The patient's tab has the navigation bar or rail; a caregiver came from the
                // Overview and goes back
                onBack = navigationActions::goBack.takeIf { chosenPatient != null },
                // A second tap while the form is already opening is dropped, so it opens once
                onAdd = { navigationActions.navigateTo(Screen.PRESCRIPTION_ADD) },
                onScan = { navigationActions.navigateTo(Screen.PRESCRIPTION_SCAN) },
                onOpen = { id -> navigationActions.navigateTo(Screen.prescriptionDetail(id)) },
                caregiverOf = chosenPatient?.firstName,
                // The patient reviews a prescription a caregiver added in the form
                onReview = { id -> navigationActions.navigateTo(Screen.prescriptionEdit(id)) },
                bottomBar = navigationBar,
                syncStatus = syncStatus,
            )
          }
        }
        composable(
            Screen.MEDICATION_DETAIL,
            arguments =
                listOf(
                    navArgument(Screen.PRESCRIPTION_ID) { type = NavType.StringType },
                    navArgument(Screen.MEDICATION_ID) { type = NavType.StringType },
                ),
        ) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          MedicationDetailScreen(
              viewModel =
                  viewModel {
                    MedicationDetailViewModel(
                        prescriptionId =
                            requireNotNull(entry.arguments?.getString(Screen.PRESCRIPTION_ID)),
                        medicationId =
                            requireNotNull(entry.arguments?.getString(Screen.MEDICATION_ID)),
                        patientUid = chosenPatient?.uid,
                    )
                  },
              onBack = { navigationActions.goBack() },
              onViewPrescription = detailOpener(navigationActions, Screen::prescriptionDetail),
              caregiverOf = chosenPatient?.firstName,
          )
        }
        composable(
            Screen.PRESCRIPTION_DETAIL,
            arguments = listOf(navArgument(Screen.PRESCRIPTION_ID) { type = NavType.StringType }),
        ) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          val prescriptionId = entry.arguments?.getString(Screen.PRESCRIPTION_ID).orEmpty()
          PrescriptionDetailScreen(
              // Scoped to this back stack entry, so each opened prescription has its own ViewModel
              viewModel =
                  viewModel {
                    PrescriptionDetailViewModel(prescriptionId, patientUid = chosenPatient?.uid)
                  },
              onBack = navigationActions::goBack,
              onEdit = { navigationActions.navigateTo(Screen.prescriptionEdit(prescriptionId)) },
              // Back to the list, which no longer shows it
              onDeleted = { navigationActions.complete { goBack() } },
              caregiverOf = chosenPatient?.firstName,
          )
        }
        composable(
            Screen.PRESCRIPTION_EDIT,
            arguments = listOf(navArgument(Screen.PRESCRIPTION_ID) { type = NavType.StringType }),
        ) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          val prescriptionId = entry.arguments?.getString(Screen.PRESCRIPTION_ID).orEmpty()
          PrescriptionFormScreen(
              viewModel =
                  viewModel {
                    PrescriptionFormViewModel(
                        prescriptionId = prescriptionId,
                        patientUid = chosenPatient?.uid,
                    )
                  },
              caregiverOf = chosenPatient?.firstName,
              // A second tap while the form is already leaving is dropped, so Back happens once
              onBack = { navigationActions.goBack() },
              // Saving returns to the detail, which shows the correction
              onSaved = { navigationActions.complete { goBack() } },
              // A rejected prescription has no detail any more: back to the list
              onRejected = { navigationActions.complete { returnTo(Screen.PRESCRIPTIONS) } },
          )
        }
        composable(Screen.PRESCRIPTION_SCAN) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          val handoff = scanHandoffViewModel(navController, entry)
          ScanScreen(
              // The form replaces the scan screen, so closing or saving it returns to the list
              onEnterManually = { navigationActions.navigateReplacing(Screen.PRESCRIPTION_ADD) },
              onBack = { navigationActions.goBack() },
              // The form opens with what was read, in place of the scan screen as for manual entry
              onRead = { scan ->
                navigationActions.complete {
                  handoff.hand(scan)
                  navigateReplacing(Screen.PRESCRIPTION_ADD)
                }
              },
          )
        }
        composable(Screen.PRESCRIPTION_ADD) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          val handoff = scanHandoffViewModel(navController, entry)
          PrescriptionFormScreen(
              // Reviews the scanned prescription if it was just read, empty otherwise. In caregiver
              // mode, it goes in the chosen patient's prescriptions, waiting for them
              viewModel =
                  viewModel {
                    PrescriptionFormViewModel(
                        scan = handoff.scanned,
                        patientUid = chosenPatient?.uid,
                    )
                  },
              // A second tap while the form is already leaving is dropped, so Back happens
              // once. The scan's photo is no longer needed once the form is done
              onBack = {
                navigationActions.perform {
                  handoff.finish()
                  goBack()
                }
              },
              // Saving returns to the screen the form was opened from
              onSaved = {
                navigationActions.complete {
                  handoff.finish()
                  goBack()
                }
              },
              caregiverOf = chosenPatient?.firstName,
          )
        }
      }
    }

/** The patient's care circle: its members, invitations and access. */
private fun NavGraphBuilder.careCircleGraph(graph: SessionGraph) =
    with(graph) {
      navigation(startDestination = Screen.CARE_CIRCLE, route = Route.CARE_CIRCLE) {
        composable(Screen.CARE_CIRCLE) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          CareCircleScreen(
              navigationActions = navigationActions,
              viewModel = viewModel { CareCircleViewModel() },
          )
        }
        composable(
            Screen.CARE_CIRCLE_MEMBER,
            arguments =
                listOf(navArgument(Screen.CARE_CIRCLE_MEMBER_ARG) { type = NavType.StringType }),
        ) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          // The SavedStateHandle holds the route's member uid
          val memberViewModel = viewModel { CareCircleMemberViewModel(createSavedStateHandle()) }
          // Set by the edit form once it saved this member
          val updated by
              entry.savedStateHandle
                  .getStateFlow(Screen.CARE_CIRCLE_MEMBER_UPDATED, false)
                  .collectAsStateWithLifecycle()
          LaunchedEffect(updated) { if (updated) memberViewModel.onMemberUpdated() }
          CareCircleMemberScreen(navigationActions = navigationActions, viewModel = memberViewModel)
        }
        composable(Screen.CARE_CIRCLE_ADD) { entry -> CareCircleAddRoute(graph, entry) }
        composable(
            Screen.CARE_CIRCLE_INVITE,
            arguments =
                listOf(navArgument(Screen.CARE_CIRCLE_INVITE_ARG) { type = NavType.StringType }),
        ) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          CareCircleInviteScreen(
              onBack = { navigationActions.goBack() },
              // The new invite code replaces the expired one: Back still returns to where it was
              // opened from, the list or the add form
              onRenewed = { inviteCode ->
                navigationActions.complete {
                  navigateReplacing(Screen.careCircleInvite(inviteCode))
                }
              },
              // The SavedStateHandle holds the route's invite code
              viewModel = viewModel { CareCircleInviteViewModel(createSavedStateHandle()) },
          )
        }
        composable(
            Screen.CARE_CIRCLE_EDIT_MEMBER,
            arguments =
                listOf(navArgument(Screen.CARE_CIRCLE_MEMBER_ARG) { type = NavType.StringType }),
        ) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          val memberUid = entry.arguments?.getString(Screen.CARE_CIRCLE_MEMBER_ARG).orEmpty()
          CareCircleMemberFormScreen(
              onBack = { navigationActions.goBack() },
              // Saving returns to the member, who shows "Updated just now" for this visit
              onSaved = {
                // A save finishing during the exit animation must not pop the member as well
                navigationActions.complete {
                  navController.previousBackStackEntry
                      ?.savedStateHandle
                      ?.set(Screen.CARE_CIRCLE_MEMBER_UPDATED, true)
                  goBack()
                }
              },
              // Editing never compares the email, so it never links to an invitation
              onOpenInvite = {},
              viewModel = viewModel { CareCircleMemberFormViewModel(memberUid = memberUid) },
          )
        }
      }
    }

/** Settings and the profile. */
private fun NavGraphBuilder.settingsAndProfileGraphs(graph: SessionGraph) =
    with(graph) {
      navigation(startDestination = Screen.SETTINGS, route = Route.SETTINGS) {
        composable(
            Screen.SETTINGS,
            arguments =
                listOf(
                    navArgument(Screen.SETTINGS_TOUR_ROLE) {
                      type = NavType.StringType
                      nullable = true
                    }
                ),
        ) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          // The role comes from Profile, which read it: without it, Settings offers no tour and no
          // care circle
          val tourRole =
              entry.savedStateHandle.get<String>(Screen.SETTINGS_TOUR_ROLE)?.let(Role::valueOf)
          SettingsScreen(
              viewModel { SettingsViewModel() },
              onBack = navigationActions::goBack,
              onAppearance = { navigationActions.navigateTo(Screen.APPEARANCE) },
              onLanguage = { navigationActions.navigateTo(Screen.LANGUAGE) },
              onDateTime = { navigationActions.navigateTo(Screen.DATE_TIME_SETTINGS) },
              onNotifications = { navigationActions.navigateTo(Screen.NOTIFICATION_SETTINGS) },
              // Only a patient has a care circle to manage
              onCareCircle =
                  { navigationActions.navigateTo(Screen.CARE_CIRCLE) }.takeIf {
                    tourRole == Role.PATIENT
                  },
              onTour =
                  tourRole?.let { role ->
                    { navigationActions.navigateTo(Screen.tour(role, fromSettings = true)) }
                  },
              onHelpContacts = { navigationActions.navigateTo(Screen.HELP_CONTACTS) },
              onAbout = { navigationActions.navigateTo(Screen.ABOUT) },
          )
        }
        composable(Screen.ABOUT) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          AboutScreen(
              onBack = navigationActions::goBack,
              onScanNotice = { navigationActions.navigateTo(Screen.SCAN_NOTICE) },
          )
        }
        composable(Screen.SCAN_NOTICE) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          ScanNoticeScreen(onBack = navigationActions::goBack)
        }
        composable(Screen.HELP_CONTACTS) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          HelpContactsScreen(onBack = navigationActions::goBack)
        }
        composable(Screen.NOTIFICATION_SETTINGS) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          // A caregiver has no reminders of their own, only one set per patient they follow
          if (chosenPatient != null) {
            CaregiverNotificationSettingsScreen(
                viewModel { CaregiverNotificationSettingsViewModel() },
                onBack = navigationActions::goBack,
            )
            return@composable
          }
          NotificationSettingsScreen(
              viewModel { NotificationSettingsViewModel() },
              onBack = navigationActions::goBack,
          )
        }
        composable(Screen.LANGUAGE) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          LanguageScreen(onBack = navigationActions::goBack)
        }
        composable(Screen.APPEARANCE) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          AppearanceScreen(viewModel { SettingsViewModel() }, onBack = navigationActions::goBack)
        }
        composable(Screen.DATE_TIME_SETTINGS) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          DateTimeSettingsScreen(
              viewModel { SettingsViewModel() },
              onBack = navigationActions::goBack,
              onTimeFormat = { navigationActions.navigateTo(Screen.TIME_FORMAT_SETTINGS) },
              onDateFormat = { navigationActions.navigateTo(Screen.DATE_FORMAT_SETTINGS) },
          )
        }
        composable(Screen.TIME_FORMAT_SETTINGS) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          TimeFormatScreen(viewModel { SettingsViewModel() }, navigationActions::goBack)
        }
        composable(Screen.DATE_FORMAT_SETTINGS) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          DateFormatScreen(viewModel { SettingsViewModel() }, navigationActions::goBack)
        }
      }

      navigation(startDestination = Screen.PROFILE, route = Route.PROFILE) {
        composable(Screen.PROFILE) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          ProfileScreen(
              onBack = navigationActions::goBack,
              onEdit = { navigationActions.navigateTo(Screen.EDIT_PROFILE) },
              onSettings = { role -> navigationActions.navigateTo(Screen.settings(role)) },
              onSignedOut = signOut,
              viewModel = viewModel { ProfileViewModel() },
              credentialProvider = credentialProvider,
          )
        }
        composable(Screen.EDIT_PROFILE) { entry ->
          val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
          EditProfileScreen(
              onBack = navigationActions::goBack,
              onSaved = { navigationActions.complete { goBack() } },
              viewModel = viewModel { EditProfileViewModel() },
          )
        }
      }
    }

/** The Planning tab, which reveals the day handed over by a saved appointment or the Overview. */
@Composable
private fun PlanningRoute(graph: SessionGraph, entry: NavBackStackEntry) =
    with(graph) {
      val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
      val planningViewModel: PlanningViewModel = viewModel {
        PlanningViewModel(
            clock = clock,
            savedStateHandle = createSavedStateHandle(),
            patientUid = chosenPatient?.uid,
        )
      }
      // Reveal the day handed over (a saved appointment's, or today from the Overview)
      val savedDate by
          entry.savedStateHandle
              .getStateFlow<String?>(Screen.APPOINTMENT_SAVED_DATE, null)
              .collectAsStateWithLifecycle()
      LaunchedEffect(savedDate) {
        savedDate?.let { date ->
          planningViewModel.selectDate(LocalDate.parse(date))
          entry.savedStateHandle[Screen.APPOINTMENT_SAVED_DATE] = null
        }
      }
      PlanningScreen(
          navigationActions,
          planningViewModel,
          // A caregiver only sees "Add" when the patient lets them add appointments
          onAddAppointment = { navigationActions.navigateTo(Screen.appointmentAdd(it)) },
          onOpenAppointment = appointmentOpener(navigationActions),
          onOpenEvent = eventOpener(navigationActions),
          onOpenMedication = medicationOpener(navigationActions),
          caregiverOf = chosenPatient?.firstName,
          reminderPermissions =
              if (chosenPatient == null) viewModel { ReminderPermissionViewModel(clock = clock) }
              else null,
          bottomBar = bottomBar,
          onReminderAccessChanged = onReminderAccessChanged,
          // A caregiver's bar has no Planning tab: the patient's planning is a page of their day.
          // A second tap while it is leaving is dropped, so Back happens once
          onBack = { navigationActions.goBack() }.takeIf { chosenPatient != null },
          syncStatus = syncStatus,
      )
    }

/** An appointment's page, which leaves only itself once the appointment is deleted. */
@Composable
private fun AppointmentDetailRoute(graph: SessionGraph, entry: NavBackStackEntry) =
    with(graph) {
      val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
      val id = requireNotNull(entry.arguments?.getString(Screen.APPOINTMENT_ID))
      // In caregiver mode, the chosen patient's appointment, which the patient may let the
      // caregiver edit and delete
      val detail: AppointmentDetailViewModel = viewModel {
        AppointmentDetailViewModel(id, patientUid = chosenPatient?.uid)
      }
      AppointmentDetailScreen(
          detail,
          onBack = { navigationActions.goBack() },
          onEdit = { navigationActions.navigateTo(Screen.appointmentEdit(id)) },
          onDeleted = {
            // A completion may only pop the detail entry that initiated this deletion.
            navigationActions.complete { goBack() }
          },
          caregiverOf = chosenPatient?.firstName,
          // The patient's summary since their last appointment, for this one; Back returns here
          onOpenSummary = { navigationActions.navigateTo(Screen.symptomSummary(id)) },
      )
    }

/** The form that invites someone into the circle, then shows their invite code in its place. */
@Composable
private fun CareCircleAddRoute(graph: SessionGraph, entry: NavBackStackEntry) =
    with(graph) {
      val navigationActions = remember(entry) { graph.navigationActions.forEntry(entry) }
      CareCircleMemberFormScreen(
          onBack = { navigationActions.goBack() },
          // Saving shows the new invite code in place of the form: Back then returns to
          // the list
          onSaved = { inviteCode ->
            // A save finishing after the patient left must not replace the screen they are on
            navigationActions.complete {
              if (inviteCode == null) goBack()
              else navigateReplacing(Screen.careCircleInvite(inviteCode))
            }
          },
          // The invitation the typed email already has: Back returns to the form
          onOpenInvite = { inviteCode ->
            navigationActions.complete { navigateTo(Screen.careCircleInvite(inviteCode)) }
          },
          viewModel = viewModel { CareCircleMemberFormViewModel() },
      )
    }

/**
 * The [ScanHandoffViewModel] shared by the prescriptions screens: it belongs to the prescriptions
 * graph, so it passes the scanned prescription from the scan screen to the form, and is cleared,
 * deleting the photo, when that graph ends (Back from the list, or signing out). Switching tabs
 * keeps the graph, but only the list has the bar, and the form deletes the photo when it closes.
 */
@Composable
private fun scanHandoffViewModel(
    navController: NavHostController,
    entry: NavBackStackEntry,
): ScanHandoffViewModel {
  val prescriptionsGraph = remember(entry) { navController.getBackStackEntry(Route.PRESCRIPTIONS) }
  val cacheDir = LocalContext.current.cacheDir
  return viewModel(viewModelStoreOwner = prescriptionsGraph) {
    ScanHandoffViewModel(ScanPhotoStore(cacheDir))
  }
}

/**
 * The [OnboardingViewModel] shared by the onboarding screens: it belongs to the onboarding graph,
 * so it keeps the user's answers while they move between the steps.
 */
@Composable
private fun onboardingViewModel(
    navController: NavHostController,
    entry: NavBackStackEntry,
): OnboardingViewModel {
  val onboardingGraph = remember(entry) { navController.getBackStackEntry(Route.ONBOARDING) }
  return viewModel(viewModelStoreOwner = onboardingGraph) { OnboardingViewModel() }
}

/**
 * The patient's Overview, or in caregiver mode the caregiver's own, with the chosen [patient]'s
 * day. Its ViewModel is keyed by the patient, so switching patient never shows the previous one's
 * day.
 */
@Composable
private fun OverviewRoute(
    navigationActions: NavigationActions,
    patient: ChosenPatient?,
    clock: Clock,
    bottomBar: BottomBarUiState,
    syncStatus: SyncState,
    whoseCare: @Composable () -> WhoseCareSwitch,
) {
  val onOpenAppointment = appointmentOpener(navigationActions)
  val onOpenEvent = eventOpener(navigationActions)
  if (patient == null) {
    OverviewScreen(
        navigationActions,
        viewModel = viewModel { OverviewViewModel(clock = clock) },
        onOpenAppointment = onOpenAppointment,
        onOpenEvent = onOpenEvent,
        bottomBar = bottomBar,
        syncStatus = syncStatus,
    )
    return
  }
  CaregiverOverviewScreen(
      viewModel =
          viewModel(key = patient.uid) {
            CaregiverOverviewViewModel(patientUid = patient.uid, clock = clock)
          },
      patient = patient,
      navigationActions = navigationActions,
      onOpenAppointment = onOpenAppointment,
      onOpenEvent = onOpenEvent,
      whoseCare = whoseCare(),
      bottomBar = bottomBar,
      syncStatus = syncStatus,
  )
}

/** Shares the resumed-only guard for appointment navigation from either bottom tab. */
@Composable
private fun appointmentOpener(navigationActions: NavigationActions): (String) -> Unit =
    detailOpener(navigationActions, Screen::appointmentDetail)

/** Opens an event's page from the current entry, with the same guard as [appointmentOpener]. */
@Composable
private fun eventOpener(navigationActions: NavigationActions): (String) -> Unit =
    detailOpener(navigationActions, Screen::eventDetail)

/** Opens the [route] of a detail argument only while the current entry is resumed. */
@Composable
private fun <T> detailOpener(
    navigationActions: NavigationActions,
    route: (T) -> String,
): (T) -> Unit {
  return { id -> navigationActions.navigateTo(route(id)) }
}

/**
 * Opens the medication's exact source while Planning is resumed, like other detail entry points.
 */
@Composable
private fun medicationOpener(navigationActions: NavigationActions): (String, String) -> Unit {
  val open =
      detailOpener<Pair<String, String>>(navigationActions) { (prescriptionId, medicationId) ->
        Screen.medicationDetail(prescriptionId, medicationId)
      }
  return { prescriptionId, medicationId -> open(prescriptionId to medicationId) }
}
