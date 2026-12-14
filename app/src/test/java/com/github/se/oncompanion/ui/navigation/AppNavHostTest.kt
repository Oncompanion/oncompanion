// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>
// Co-authored-by: Codex <noreply@openai.com>

package com.github.se.oncompanion.ui.navigation

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.testing.TestNavHostController
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.planning.PlanningRepositoryProvider
import com.github.se.oncompanion.domain.planning.signedInPatient
import com.github.se.oncompanion.model.appointment.Appointment
import com.github.se.oncompanion.model.appointment.AppointmentRepositoryProvider
import com.github.se.oncompanion.model.appointment.AppointmentType
import com.github.se.oncompanion.model.appointment.FakeAppointmentRepository
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CareCircleInvite
import com.github.se.oncompanion.model.carecircle.CareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.CareCircleInviteRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CareCircleMember
import com.github.se.oncompanion.model.carecircle.CareCircleMemberDetails
import com.github.se.oncompanion.model.carecircle.CareCircleRepository
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.FakeCareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.FakeCareCircleRepository
import com.github.se.oncompanion.model.carecircle.FakeLastOpened
import com.github.se.oncompanion.model.carecircle.JoinedCareCircle
import com.github.se.oncompanion.model.carecircle.LastOpenedProvider
import com.github.se.oncompanion.model.carecircle.Relationship
import com.github.se.oncompanion.model.event.Event
import com.github.se.oncompanion.model.event.EventRegistrationRepositoryProvider
import com.github.se.oncompanion.model.event.EventRepository
import com.github.se.oncompanion.model.event.EventRepositoryProvider
import com.github.se.oncompanion.model.event.FakeEventRegistrationRepository
import com.github.se.oncompanion.model.event.FakeEventRepository
import com.github.se.oncompanion.model.medication.FakeMedicationRepository
import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.MedicationRepository
import com.github.se.oncompanion.model.medication.MedicationRepositoryProvider
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.medication.PrescriptionConfirmation
import com.github.se.oncompanion.model.note.FakeNoteRepository
import com.github.se.oncompanion.model.note.NoteRepositoryProvider
import com.github.se.oncompanion.model.notification.FakeNotificationRepository
import com.github.se.oncompanion.model.notification.NotificationRepository
import com.github.se.oncompanion.model.notification.NotificationRepositoryProvider
import com.github.se.oncompanion.model.planning.*
import com.github.se.oncompanion.model.reminder.FakeNotificationPreferencesRepository
import com.github.se.oncompanion.model.reminder.NotificationCategory
import com.github.se.oncompanion.model.reminder.NotificationPreferences
import com.github.se.oncompanion.model.reminder.NotificationPreferencesRepositoryProvider
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.model.session.RejectedWritesProvider
import com.github.se.oncompanion.model.speech.FakeSpeechRecognizer
import com.github.se.oncompanion.model.speech.SpeechEvent
import com.github.se.oncompanion.model.speech.SpeechRecognizerProvider
import com.github.se.oncompanion.model.symptom.FakeSymptomRepository
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomRepository
import com.github.se.oncompanion.model.symptom.SymptomRepositoryProvider
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.model.user.FakeUserProfileRepository
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.model.user.UserProfile
import com.github.se.oncompanion.model.user.UserProfileRepository
import com.github.se.oncompanion.model.user.UserProfileRepositoryProvider
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.PlannedDay
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.auth.FakeGoogleCredentialProvider
import com.github.se.oncompanion.ui.auth.GoogleCredentialProvider
import com.github.se.oncompanion.ui.carecircle.WhoseCareViewModel
import com.github.se.oncompanion.ui.overview.OverviewShortcut
import com.github.se.oncompanion.ui.overview.caregiver.HelpAction
import com.github.se.oncompanion.ui.reminder.ReminderTarget
import com.github.se.oncompanion.ui.symptom.PickedSymptoms
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Tests of [AppNavHost]. */
@RunWith(AndroidJUnit4::class)
class AppNavHostTest {

  @get:Rule val composeTestRule = createComposeRule()

  private lateinit var navController: TestNavHostController

  /** The activity showing the NavHost, to answer the permission dialogs its screens open. */
  private lateinit var activity: Activity

  private val context: Context = ApplicationProvider.getApplicationContext()

  // Models a notification arriving after the caregiver has already navigated into another care.
  private var queuedReminder by mutableStateOf<ReminderTarget?>(null)

  // The app's repositories, put back after each test
  private val appPlanningRepository = PlanningRepositoryProvider.repository
  private val appCareCircleRepository = CareCircleRepositoryProvider.repository
  private val appCareCircleInviteRepository = CareCircleInviteRepositoryProvider.repository
  private val appEventRepository = EventRepositoryProvider.repository
  private val appAuthRepository = AuthRepositoryProvider.repository
  private val appAppointmentRepository = AppointmentRepositoryProvider.repository
  private val appMedicationRepository = MedicationRepositoryProvider.repository
  private val appSymptomRepository = SymptomRepositoryProvider.repository
  private val appUserProfileRepository = UserProfileRepositoryProvider.repository
  private val appNotificationRepository = NotificationRepositoryProvider.repository
  private val appNoteRepository = NoteRepositoryProvider.repository
  private val appNotificationPreferences = NotificationPreferencesRepositoryProvider.repository
  private val appLastOpened = LastOpenedProvider.store

  @After
  fun restoreProviders() {
    PlanningRepositoryProvider.repository = appPlanningRepository
    CareCircleRepositoryProvider.repository = appCareCircleRepository
    CareCircleInviteRepositoryProvider.repository = appCareCircleInviteRepository
    EventRepositoryProvider.repository = appEventRepository
    AuthRepositoryProvider.repository = appAuthRepository
    AppointmentRepositoryProvider.repository = appAppointmentRepository
    MedicationRepositoryProvider.repository = appMedicationRepository
    SymptomRepositoryProvider.repository = appSymptomRepository
    UserProfileRepositoryProvider.repository = appUserProfileRepository
    NotificationRepositoryProvider.repository = appNotificationRepository
    NoteRepositoryProvider.repository = appNoteRepository
    NotificationPreferencesRepositoryProvider.repository = appNotificationPreferences
    LastOpenedProvider.store = appLastOpened
    SpeechRecognizerProvider.reset()
  }

  /** Shows the NavHost with these repositories in the providers its ViewModels read. */
  private fun setNavHost(
      startRoute: String? = null,
      planningRepository: PlanningRepository = EmptyPlanningRepository,
      careCircleRepository: CareCircleRepository = FakeCareCircleRepository(),
      eventRepository: EventRepository = FakeEventRepository(),
      careCircleInviteRepository: CareCircleInviteRepository = FakeCareCircleInviteRepository(),
      authRepository: AuthRepository = FakeAuthRepository(),
      medicationRepository: MedicationRepository = FakeMedicationRepository(),
      symptomRepository: SymptomRepository = FakeSymptomRepository(),
      notificationRepository: NotificationRepository = FakeNotificationRepository(),
      credentialProvider: GoogleCredentialProvider = FakeGoogleCredentialProvider(),
      restoration: StateRestorationTester? = null,
      clock: Clock = Clock.systemDefaultZone(),
      reminder: ReminderTarget? = null,
      onReminderHandled: () -> Boolean = { true },
  ) {
    PlanningRepositoryProvider.repository = planningRepository
    // The Overview and Planning read the user's role: a test that sets no profiles gets a patient,
    // or a caregiver for the "caregiver" account
    if (UserProfileRepositoryProvider.repository === appUserProfileRepository) {
      UserProfileRepositoryProvider.repository = rolesByUid()
    }
    CareCircleRepositoryProvider.repository = careCircleRepository
    CareCircleInviteRepositoryProvider.repository = careCircleInviteRepository
    EventRepositoryProvider.repository = eventRepository
    AuthRepositoryProvider.repository = authRepository
    MedicationRepositoryProvider.repository = medicationRepository
    SymptomRepositoryProvider.repository = symptomRepository
    // The "Your circle" sheet reads the patient's appointments for its cards: a test that sets none
    // gets an empty fake rather than Firestore, which never answers here
    if (AppointmentRepositoryProvider.repository === appAppointmentRepository) {
      AppointmentRepositoryProvider.repository = FakeAppointmentRepository()
    }
    // The patient's Overview reads the care circle's notifications for its button
    NotificationRepositoryProvider.repository = notificationRepository
    NoteRepositoryProvider.repository = FakeNoteRepository()
    // "Whose care?" remembers which days the caregiver opened: each test starts with none
    LastOpenedProvider.store = FakeLastOpened()
    // MainActivity installs the phone's recognizer, which this test doesn't start
    SpeechRecognizerProvider.recognizer = FakeSpeechRecognizer()
    // Restoring the state needs the app's own NavController, which saves where the user was
    if (restoration != null) {
      restoration.setContent {
        activity = checkNotNull(LocalActivity.current)
        AppNavHost(
            startRoute = startRoute ?: Route.AUTH,
            credentialProvider = credentialProvider,
            clock = clock,
            reminderTarget = reminder ?: queuedReminder,
            onReminderHandled = onReminderHandled,
        )
      }
      return
    }
    composeTestRule.setContent {
      activity = checkNotNull(LocalActivity.current)
      val localContext = LocalContext.current
      navController =
          remember(localContext) {
            TestNavHostController(localContext).apply {
              navigatorProvider.addNavigator(ComposeNavigator())
            }
          }
      if (startRoute == null) {
        AppNavHost(
            navController = navController,
            credentialProvider = credentialProvider,
            clock = clock,
            reminderTarget = reminder ?: queuedReminder,
            onReminderHandled = onReminderHandled,
        )
      } else {
        AppNavHost(
            navController = navController,
            startRoute = startRoute,
            credentialProvider = credentialProvider,
            clock = clock,
            reminderTarget = reminder ?: queuedReminder,
            onReminderHandled = onReminderHandled,
        )
      }
    }
  }

  @Test
  fun reminderTap_opensMissingAppointmentDetailOnce_andBackReturnsToOverview() {
    val auth = FakeAuthRepository { AuthUser("patient") }
    runBlocking { auth.signInWithGoogle("token") }
    var consumed = 0
    setNavHost(
        Route.OVERVIEW,
        authRepository = auth,
        reminder = ReminderTarget(ReminderTarget.Kind.APPOINTMENT, "deleted-visit"),
        onReminderHandled = {
          if (consumed > 0) false
          else {
            consumed++
            true
          }
        },
    )
    composeTestRule.waitForIdle()
    composeTestRule.runOnIdle {
      assertEquals(Screen.APPOINTMENT_DETAIL, navController.currentDestination?.route)
      assertEquals(
          "deleted-visit",
          navController.currentBackStackEntry?.arguments?.getString(Screen.APPOINTMENT_ID),
      )
      assertEquals(1, consumed)
      NavigationActions(navController).goBack()
    }
    composeTestRule.waitForIdle()
    composeTestRule.runOnIdle {
      assertEquals(Screen.OVERVIEW, navController.currentDestination?.route)
      assertEquals(1, consumed)
    }
  }

  @Test fun caregiverEventReminderSelectsItsPatient() = openCaregiverEventReminder(false)

  @Test
  fun caregiverEventReminderSwitchesPatientAndClearsPreviousScreens() =
      openCaregiverEventReminder(true)

  private fun openCaregiverEventReminder(anotherPatientOpen: Boolean) {
    val (auth, invites, circles) =
        followingCaregiver(
            "p-anne" to "Anne",
            "p-paul" to "Paul",
            shared = setOf(CarePermission.EVENTS),
        )
    val previous = EventRegistrationRepositoryProvider.repository
    val registrations = FakeEventRegistrationRepository()
    registrations.confirm("p-paul", "workshop")
    EventRegistrationRepositoryProvider.repository = registrations
    val event =
        com.github.se.oncompanion.model.event.Event(
            "workshop",
            "Community workshop",
            "Hall",
            java.time.LocalDateTime.now().plusHours(2),
            summary = "",
            description = "",
        )
    var consumed = false
    try {
      setNavHost(
          Route.WHOSE_CARE,
          careCircleRepository = circles,
          careCircleInviteRepository = invites,
          eventRepository = FakeEventRepository(listOf(event)),
          authRepository = auth,
          onReminderHandled = {
            if (consumed) false
            else {
              consumed = true
              true
            }
          },
      )
      if (anotherPatientOpen) {
        waitForTag(C.Tag.whoseCarePatient("p-anne"))
        composeTestRule.onNodeWithTag(C.Tag.whoseCarePatient("p-anne")).performClick()
        waitForTag(C.Tag.caregiver_overview_screen)
        composeTestRule.runOnIdle {
          NavigationActions(navController).navigateTo(Screen.eventDetail("workshop"))
        }
        waitForTag(C.Tag.event_detail_screen)
      }
      composeTestRule.runOnIdle {
        queuedReminder =
            ReminderTarget(ReminderTarget.Kind.CAREGIVER_EVENT, "p-paul/workshop", "Paul")
      }
      val registered =
          context.getString(
              R.string.event_detail_registration_confirmed_supporting_caregiver,
              "Paul",
          )
      composeTestRule.waitUntil(5_000) {
        composeTestRule.onAllNodesWithText(registered).fetchSemanticsNodes().isNotEmpty()
      }
      composeTestRule.onNodeWithText(registered).assertIsDisplayed()
      composeTestRule.runOnIdle {
        assertEquals(Screen.EVENT_DETAIL, navController.currentDestination?.route)
        assertTrue(consumed)
        NavigationActions(navController).goBack()
      }
      waitForTag(C.Tag.caregiver_overview_screen)
      composeTestRule
          .onNodeWithTag(C.Tag.caregiver_overview_day_title)
          .assertTextContains(context.getString(R.string.caregiver_overview_day, "Paul"))
      composeTestRule.runOnIdle {
        assertEquals(Screen.OVERVIEW, navController.currentDestination?.route)
        assertEquals(null, navController.previousBackStackEntry)
      }
    } finally {
      EventRegistrationRepositoryProvider.repository = previous
    }
  }

  @Test
  fun caregiverReminder_selectsItsPatientBeforeOpeningTheAppointment() =
      openCaregiverReminder(anotherPatientOpen = false)

  @Test
  fun caregiverReminder_switchesPatientAndClearsThePreviousPatientsScreens() =
      openCaregiverReminder(anotherPatientOpen = true)

  private fun openCaregiverReminder(anotherPatientOpen: Boolean) {
    val (auth, invites, circles) =
        followingCaregiver(
            "p-anne" to "Anne",
            "p-paul" to "Paul",
            shared = setOf(CarePermission.PLANNING),
        )
    val appointments = FakeAppointmentRepository()
    appointments.seed(
        "p-paul",
        Appointment(
            "visit",
            "Paul consultation",
            Instant.now().plusSeconds(7200),
            AppointmentType.CONSULTATION,
        ),
    )
    appointments.seed(
        "p-anne",
        Appointment(
            "visit",
            "Anne consultation",
            Instant.now().plusSeconds(7200),
            AppointmentType.CONSULTATION,
        ),
    )
    AppointmentRepositoryProvider.repository = appointments
    var consumed = false
    setNavHost(
        Route.WHOSE_CARE,
        careCircleRepository = circles,
        careCircleInviteRepository = invites,
        authRepository = auth,
        onReminderHandled = {
          if (consumed) false
          else {
            consumed = true
            true
          }
        },
    )
    if (anotherPatientOpen) {
      waitForTag(C.Tag.whoseCarePatient("p-anne"))
      composeTestRule.onNodeWithTag(C.Tag.whoseCarePatient("p-anne")).performClick()
      waitForTag(C.Tag.caregiver_overview_screen)
      composeTestRule.runOnIdle {
        NavigationActions(navController).navigateTo(Screen.appointmentDetail("visit"))
      }
      waitForTag(C.Tag.appointment_detail_content)
      composeTestRule.onNodeWithText("Anne consultation").assertIsDisplayed()
    }
    composeTestRule.runOnIdle {
      queuedReminder =
          ReminderTarget(ReminderTarget.Kind.CAREGIVER_APPOINTMENT, "p-paul/visit", "Paul")
    }
    composeTestRule.waitUntil(5_000) {
      composeTestRule.onAllNodesWithText("Paul consultation").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.runOnIdle {
      assertEquals(Screen.APPOINTMENT_DETAIL, navController.currentDestination?.route)
      assertTrue(consumed)
      NavigationActions(navController).goBack()
    }
    waitForTag(C.Tag.caregiver_overview_screen)
    composeTestRule
        .onNodeWithTag(C.Tag.caregiver_overview_day_title)
        .assertTextContains(context.getString(R.string.caregiver_overview_day, "Paul"))
    composeTestRule.runOnIdle {
      assertEquals(Screen.OVERVIEW, navController.currentDestination?.route)
      assertEquals(null, navController.previousBackStackEntry)
    }
  }

  @Test
  fun caregiverMedicationReminder_selectsItsPatient_thenOpensTheirPrescription() =
      openCaregiverMedicationReminder(anotherPatientOpen = false)

  @Test
  fun caregiverMedicationReminder_replacesTheOpenPatient_evenWithTheSamePrescriptionId() =
      openCaregiverMedicationReminder(anotherPatientOpen = true)

  private fun openCaregiverMedicationReminder(anotherPatientOpen: Boolean) {
    val (auth, invites, circles) =
        followingCaregiver(
            "p-anne" to "Anne",
            "p-paul" to "Paul",
            shared = setOf(CarePermission.PRESCRIPTIONS),
        )
    val day = LocalDate.of(2026, 9, 29)
    // Both patients have a prescription "rx": only the medication tells whose is open
    fun rx(medication: String) =
        Prescription(
            id = "rx",
            prescribedOn = day,
            medications = listOf(Medication("med", "rx", medication, startDate = day)),
            confirmation = PrescriptionConfirmation.CONFIRMED,
        )
    var consumed = false
    setNavHost(
        Route.WHOSE_CARE,
        careCircleRepository = circles,
        careCircleInviteRepository = invites,
        authRepository = auth,
        medicationRepository =
            FakeMedicationRepository().apply {
              seed("p-paul", rx("Ondansetron"))
              seed("p-anne", rx("Dexamethasone"))
            },
        onReminderHandled = { !consumed.also { consumed = true } },
    )
    if (anotherPatientOpen) {
      waitForTag(C.Tag.whoseCarePatient("p-anne"))
      composeTestRule.onNodeWithTag(C.Tag.whoseCarePatient("p-anne")).performClick()
      waitForTag(C.Tag.caregiver_overview_screen)
      composeTestRule.runOnIdle {
        NavigationActions(navController).navigateTo(Screen.prescriptionDetail("rx"))
      }
      waitForTag(C.Tag.prescription_detail_content)
      composeTestRule.onAllNodesWithText("Dexamethasone").onFirst().assertIsDisplayed()
    }
    composeTestRule.runOnIdle {
      queuedReminder =
          ReminderTarget(ReminderTarget.Kind.CAREGIVER_PRESCRIPTION, "p-paul/rx", "Paul")
    }
    composeTestRule.waitUntil(5_000) {
      composeTestRule.onAllNodesWithText("Ondansetron").fetchSemanticsNodes().isNotEmpty()
    }
    // The detail's title and its medication list both name it
    composeTestRule.onAllNodesWithText("Ondansetron").onFirst().assertIsDisplayed()
    composeTestRule.onNodeWithText("Dexamethasone").assertDoesNotExist()
    composeTestRule.runOnIdle {
      assertEquals(Screen.PRESCRIPTION_DETAIL, navController.currentDestination?.route)
      assertTrue(consumed)
      NavigationActions(navController).goBack()
    }
    waitForTag(C.Tag.caregiver_overview_screen)
    composeTestRule
        .onNodeWithTag(C.Tag.caregiver_overview_day_title)
        .assertTextContains(context.getString(R.string.caregiver_overview_day, "Paul"))
    // Back never returns to Anne's screens
    composeTestRule.runOnIdle { assertEquals(null, navController.previousBackStackEntry) }
  }

  @Test
  fun medicationReminderTap_opensItsPrescription() {
    var opened = false
    val auth = FakeAuthRepository { AuthUser("patient") }
    runBlocking { auth.signInWithGoogle("token") }
    val day = LocalDate.of(2026, 9, 29)
    val rx =
        Prescription(
            id = "rx",
            prescribedOn = day,
            medications = listOf(Medication("med", "rx", "Ondansetron", startDate = day)),
        )
    setNavHost(
        Route.OVERVIEW,
        authRepository = auth,
        medicationRepository = FakeMedicationRepository().apply { seed("patient", rx) },
        reminder = ReminderTarget(ReminderTarget.Kind.PRESCRIPTION, "rx"),
        // As the ViewModel, the request is consumed once
        onReminderHandled = { !opened.also { opened = true } },
    )
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_content).assertIsDisplayed()
    composeTestRule.runOnIdle {
      assertEquals(Screen.PRESCRIPTION_DETAIL, navController.currentDestination?.route)
      assertEquals(
          "rx",
          navController.currentBackStackEntry?.arguments?.getString(Screen.PRESCRIPTION_ID),
      )
    }
  }

  @Test
  fun eventReminderTap_opensItsEventOnce_andBackReturnsToOverview() {
    val auth = FakeAuthRepository { AuthUser("patient") }
    runBlocking { auth.signInWithGoogle("token") }
    var opened = false
    setNavHost(
        Route.OVERVIEW,
        authRepository = auth,
        reminder = ReminderTarget(ReminderTarget.Kind.EVENT, "gentle-yoga"),
        onReminderHandled = { !opened.also { opened = true } },
    )
    composeTestRule.waitForIdle()
    composeTestRule.runOnIdle {
      assertEquals(Screen.EVENT_DETAIL, navController.currentDestination?.route)
      assertEquals(
          "gentle-yoga",
          navController.currentBackStackEntry?.arguments?.getString(Screen.EVENT_ID),
      )
      NavigationActions(navController).goBack()
    }
    composeTestRule.waitForIdle()
    composeTestRule.runOnIdle {
      assertEquals(Screen.OVERVIEW, navController.currentDestination?.route)
    }
  }

  @Test
  fun reminderTap_waitsOnSignIn_andDoesNotConsumeWhileBlocked() {
    var consumed = 0
    setNavHost(
        Route.AUTH,
        reminder = ReminderTarget(ReminderTarget.Kind.APPOINTMENT, "visit"),
        onReminderHandled = {
          if (consumed > 0) false
          else {
            consumed++
            true
          }
        },
    )
    composeTestRule.waitForIdle()
    composeTestRule.runOnIdle {
      assertEquals(Screen.SIGN_IN, navController.currentDestination?.route)
      assertEquals(0, consumed)
    }
  }

  @Test
  fun defaultStartRoute_displaysSignInScreen() {
    setNavHost()
    composeTestRule.onNodeWithTag(C.Tag.sign_in_screen).assertIsDisplayed()
    composeTestRule.onNodeWithText(context.getString(R.string.sign_in_welcome)).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.google_sign_in_button).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.sign_in_loading).assertDoesNotExist()
    composeTestRule.runOnIdle {
      assertEquals(Screen.SIGN_IN, navController.currentDestination?.route)
    }
  }

  @Test
  fun authStartRoute_displaysSignInScreen() {
    setNavHost(Route.AUTH)
    composeTestRule.onNodeWithTag(C.Tag.sign_in_screen).assertIsDisplayed()
    composeTestRule.runOnIdle {
      assertEquals(Screen.SIGN_IN, NavigationActions(navController).currentRoute())
    }
  }

  @Test
  fun onboardingStartRoute_displaysOnboardingRoleScreen() {
    setNavHost(Route.ONBOARDING)
    composeTestRule.onNodeWithTag(C.Tag.onboarding_role_screen).assertIsDisplayed()
    composeTestRule
        .onNodeWithText(context.getString(R.string.onboarding_role_title))
        .assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.sign_in_screen).assertDoesNotExist()
    composeTestRule.runOnIdle {
      assertEquals(Screen.ONBOARDING_ROLE, NavigationActions(navController).currentRoute())
    }
  }

  @Test
  fun theCircleButton_opensYourCircle_whoseManageOpensTheCareCircle_andBackReturnsToTheOverview() {
    val auth = FakeAuthRepository(onSignIn = { AuthUser(uid = "patient") })
    runBlocking { auth.signInWithGoogle("token") }
    val circle = FakeCareCircleRepository()
    circle.setMembers("patient", listOf(CareCircleMember("marc", "Marc")))
    setNavHost(Route.OVERVIEW, authRepository = auth, careCircleRepository = circle)

    composeTestRule.onNodeWithTag(C.Tag.circle_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.circle_sheet).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.circle_sheet_manage).performClick()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_screen).assertIsDisplayed()
    composeTestRule.runOnIdle {
      assertEquals(Screen.CARE_CIRCLE, NavigationActions(navController).currentRoute())
    }

    // Back returns to the Overview, the sheet closed behind the page it opened
    composeTestRule.runOnIdle { navController.popBackStack() }
    composeTestRule.onNodeWithTag(C.Tag.overview_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.circle_sheet).assertDoesNotExist()
  }

  @Test
  fun overviewStartRoute_displaysOverviewScreen() {
    setNavHost(Route.OVERVIEW)
    composeTestRule.onNodeWithTag(C.Tag.overview_screen).assertIsDisplayed()
    // The default ViewModel works without Firebase: a greeting and the empty day
    composeTestRule.onNodeWithTag(C.Tag.overview_greeting).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.overview_nothing_planned).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.sign_in_screen).assertDoesNotExist()
    composeTestRule.runOnIdle {
      assertEquals(Screen.OVERVIEW, NavigationActions(navController).currentRoute())
    }
  }

  @Test
  fun onboardingRoleScreen_patientIsSelectedByDefault_andCaregiverCanBeChosen() {
    setNavHost(Route.ONBOARDING)
    composeTestRule.onNodeWithTag(C.Tag.onboarding_role_patient).assertIsSelected()
    composeTestRule.onNodeWithTag(C.Tag.onboarding_role_caregiver).assertIsEnabled()
    composeTestRule.onNodeWithTag(C.Tag.onboarding_continue_button).assertIsEnabled()
  }

  @Test
  fun onboardingAsCaregiver_informationScreenHasNoCancerType() {
    setNavHost(Route.ONBOARDING)
    composeTestRule.onNodeWithTag(C.Tag.onboarding_role_caregiver).performScrollTo().performClick()
    composeTestRule.onNodeWithTag(C.Tag.onboarding_continue_button).performScrollTo().performClick()

    composeTestRule.onNodeWithTag(C.Tag.onboarding_information_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.onboarding_first_name_field).assertExists()
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).assertDoesNotExist()

    // Going back keeps the choice, and picking patient brings the cancer type back
    composeTestRule.runOnIdle { NavigationActions(navController).goBack() }
    composeTestRule.onNodeWithTag(C.Tag.onboarding_role_caregiver).assertIsSelected()
    composeTestRule.onNodeWithTag(C.Tag.onboarding_role_patient).performScrollTo().performClick()
    composeTestRule.onNodeWithTag(C.Tag.onboarding_continue_button).performScrollTo().performClick()
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).assertExists()
  }

  @Test
  fun caregiverOnboarding_offersTheTour_thenSkipJoinsACircle_whichBackCantLeave() {
    val profiles = onboardUntilTheTour("caregiver", Role.CAREGIVER)
    assertTourStep(1, 8)
    composeTestRule.runOnIdle {
      assertEquals(Role.CAREGIVER, profiles.profiles["caregiver"]?.role)
      assertEquals(Screen.TOUR, NavigationActions(navController).currentRoute())
    }

    composeTestRule.onNodeWithTag(C.Tag.tour_skip).performClick()

    waitForTag(C.Tag.join_circle_screen)
    // Onboarding and its tour are done: Back returns to neither
    composeTestRule.runOnIdle {
      assertNull(navController.previousBackStackEntry)
      NavigationActions(navController).goBack()
    }
    composeTestRule.onNodeWithTag(C.Tag.join_circle_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.tour_overlay).assertDoesNotExist()
  }

  @Test
  fun patientOnboarding_offersTheTour_thenFinishingItOpensTheOverview() {
    onboardUntilTheTour("patient", Role.PATIENT)
    assertTourStep(1, 10)

    repeat(10) { composeTestRule.onNodeWithTag(C.Tag.tour_next).performClick() }

    waitForTag(C.Tag.overview_screen)
    composeTestRule.onNodeWithTag(C.Tag.tour_overlay).assertDoesNotExist()
    composeTestRule.runOnIdle {
      assertEquals(Screen.OVERVIEW, NavigationActions(navController).currentRoute())
      assertNull(navController.previousBackStackEntry)
    }
  }

  @Test
  fun backOnTheTourFirstStep_leavesItLikeSkip() {
    onboardUntilTheTour("patient", Role.PATIENT)

    Espresso.pressBack()

    waitForTag(C.Tag.overview_screen)
    composeTestRule.runOnIdle { assertNull(navController.previousBackStackEntry) }
  }

  @Test
  fun theTourAfterOnboarding_keepsItsStepWhenRestored_thenStillLeavesForTheOverview() {
    val restoration = StateRestorationTester(composeTestRule)
    onboardUntilTheTour("patient", Role.PATIENT, restoration)
    repeat(2) { composeTestRule.onNodeWithTag(C.Tag.tour_next).performClick() }
    assertTourStep(3, 10)

    restoration.emulateSavedInstanceStateRestore()

    assertTourStep(3, 10)
    composeTestRule.onNodeWithTag(C.Tag.tour_skip).performClick()
    waitForTag(C.Tag.overview_screen)
    composeTestRule.onNodeWithTag(C.Tag.tour_overlay).assertDoesNotExist()
  }

  @Test
  fun aReminderTappedDuringTheTour_opensOnceTheTourIsLeft() {
    var handled = 0
    onboardUntilTheTour(
        "patient",
        Role.PATIENT,
        reminder = ReminderTarget(ReminderTarget.Kind.APPOINTMENT, "a1"),
        // Like the activity, it hands the reminder over once
        onReminderHandled = { handled++ == 0 },
    )
    // Not even asked while the tour shows
    composeTestRule.runOnIdle { assertEquals(0, handled) }

    composeTestRule.onNodeWithTag(C.Tag.tour_skip).performClick()

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      NavigationActions(navController).currentRoute() == Screen.APPOINTMENT_DETAIL
    }
    composeTestRule.runOnIdle {
      assertEquals(
          "a1",
          navController.currentBackStackEntry?.arguments?.getString(Screen.APPOINTMENT_ID),
      )
    }
  }

  /**
   * Signs [uid] in and onboards them as [role], named Sam, until their tour shows. The saved
   * profiles are returned.
   */
  private fun onboardUntilTheTour(
      uid: String,
      role: Role,
      restoration: StateRestorationTester? = null,
      reminder: ReminderTarget? = null,
      onReminderHandled: () -> Boolean = { true },
  ): FakeUserProfileRepository {
    val auth = FakeAuthRepository(onSignIn = { AuthUser(uid = uid) })
    runBlocking { auth.signInWithGoogle("token") }
    val profiles = FakeUserProfileRepository()
    UserProfileRepositoryProvider.repository = profiles
    setNavHost(
        Route.ONBOARDING,
        authRepository = auth,
        restoration = restoration,
        reminder = reminder,
        onReminderHandled = onReminderHandled,
    )
    if (role == Role.CAREGIVER) {
      composeTestRule
          .onNodeWithTag(C.Tag.onboarding_role_caregiver)
          .performScrollTo()
          .performClick()
    }
    composeTestRule.onNodeWithTag(C.Tag.onboarding_continue_button).performScrollTo().performClick()
    composeTestRule.onNodeWithTag(C.Tag.onboarding_first_name_field).performTextInput("Sam")
    composeTestRule.onNodeWithTag(C.Tag.onboarding_save_button).performScrollTo().performClick()
    waitForTag(C.Tag.tour_overlay)
    return profiles
  }

  /** The tour shows its step [step] of [count]. */
  private fun assertTourStep(step: Int, count: Int) =
      composeTestRule
          .onNodeWithTag(C.Tag.tour_progress)
          .assertTextEquals(context.getString(R.string.tour_progress, step, count))

  @Test
  fun joinACareCircle_withAValidCode_joinsThenOpensTheirCare() {
    val auth = FakeAuthRepository(onSignIn = { AuthUser(uid = "caregiver") })
    runBlocking { auth.signInWithGoogle("token") }
    // Joining adds the caregiver to Marie's circle, which "Whose care?" then reads
    val circle = FakeCareCircleRepository()
    val invites = FakeCareCircleInviteRepository(circle)
    invites.setInvites(
        listOf(
            CareCircleInvite(
                inviteCode = "ABCDEFGHJK",
                ownerUid = "patient",
                ownerFirstName = "Marie",
                details = CareCircleMemberDetails(firstName = "Sam"),
            )
        )
    )
    setNavHost(
        Route.JOIN_CIRCLE,
        careCircleRepository = circle,
        careCircleInviteRepository = invites,
        authRepository = auth,
    )

    composeTestRule.onNodeWithTag(C.Tag.join_circle_code_field).performTextInput("abcde-fghjk")
    composeTestRule.onNodeWithTag(C.Tag.join_circle_join_button).performScrollTo().performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag(C.Tag.join_circle_joined).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag(C.Tag.join_circle_continue).performScrollTo().performClick()

    // "Whose care?" chooses Marie by itself, the only patient, and opens her Overview
    waitForTag(C.Tag.caregiver_overview_screen)
    composeTestRule
        .onNodeWithTag(C.Tag.caregiver_overview_day_title)
        .assertTextContains(context.getString(R.string.caregiver_overview_day, "Marie"))
    composeTestRule.runOnIdle {
      assertEquals("patient", invites.joinedCircles("caregiver").single().patientUid)
    }
  }

  /**
   * Profiles of a patient for every uid but "caregiver"'s, without a name, so no greeting changes.
   */
  private fun rolesByUid() =
      object : UserProfileRepository by FakeUserProfileRepository() {
        override fun observeProfile(uid: String): Flow<UserProfile?> =
            flowOf(
                UserProfile(
                    uid,
                    if (uid == "caregiver") Role.CAREGIVER else Role.PATIENT,
                    firstName = "",
                )
            )
      }

  /**
   * A signed-in caregiver following [patients] (uid to first name), for "Whose care?", who sees the
   * [shared] sections of each.
   */
  private fun followingCaregiver(
      vararg patients: Pair<String, String>,
      shared: Set<CarePermission> = emptySet(),
      canAdd: Set<CarePermission> = emptySet(),
      canEditAndDelete: Set<CarePermission> = emptySet(),
  ): Triple<FakeAuthRepository, FakeCareCircleInviteRepository, FakeCareCircleRepository> {
    val auth = FakeAuthRepository(onSignIn = { AuthUser(uid = "caregiver") })
    runBlocking { auth.signInWithGoogle("token") }
    val invites = FakeCareCircleInviteRepository()
    val circles = FakeCareCircleRepository()
    for ((uid, _) in patients) {
      circles.setMembers(
          uid,
          listOf(
              CareCircleMember(
                  uid = "caregiver",
                  firstName = "Sam",
                  permissions = shared,
                  canAdd = canAdd,
                  canEditAndDelete = canEditAndDelete,
              )
          ),
      )
    }
    invites.setJoinedCircles(
        "caregiver",
        patients.map { (uid, name) -> JoinedCareCircle(uid, name) },
    )
    return Triple(auth, invites, circles)
  }

  @Test
  fun whoseCare_withSeveralPatients_listsThem_andChoosingOneOpensTheirOverview() {
    val (auth, invites, circles) = followingCaregiver("p-anne" to "Anne", "p-paul" to "Paul")
    setNavHost(
        Route.WHOSE_CARE,
        careCircleRepository = circles,
        careCircleInviteRepository = invites,
        authRepository = auth,
    )
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule
          .onAllNodesWithTag(C.Tag.whoseCarePatient("p-paul"))
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
    // The first screen: no back arrow
    composeTestRule.onNodeWithTag(C.Tag.whose_care_back).assertDoesNotExist()

    composeTestRule.onNodeWithTag(C.Tag.whoseCarePatient("p-paul")).performClick()
    composeTestRule
        .onNodeWithTag(C.Tag.caregiver_overview_day_title)
        .assertTextContains(context.getString(R.string.caregiver_overview_day, "Paul"))
    // Ready on the Overview before its sheet opens, so the list is confirmed by then
    composeTestRule.runOnIdle { assertTrue(overviewHasWhoseCare()) }
  }

  @Test
  fun patientsOverview_neverListensForWhoseCare() {
    setNavHost(Route.OVERVIEW)
    composeTestRule.onNodeWithTag(C.Tag.overview_screen).assertIsDisplayed()

    composeTestRule.runOnIdle { assertFalse(overviewHasWhoseCare()) }
  }

  /** Whether the Overview's entry holds a [WhoseCareViewModel]. */
  private fun overviewHasWhoseCare(): Boolean =
      navController.getBackStackEntry(Screen.OVERVIEW).viewModelStore.keys().any {
        "$it".endsWith(WhoseCareViewModel::class.java.canonicalName!!)
      }

  /**
   * Anne's caregiver, with everything shared, on Anne's empty day: nothing planned, no medication
   * and nothing logged.
   */
  private fun onAnnesDay(restoration: StateRestorationTester? = null): FakeCareCircleRepository {
    val (auth, invites, circles) =
        followingCaregiver(
            "p-anne" to "Anne",
            shared =
                setOf(
                    CarePermission.PLANNING,
                    CarePermission.SYMPTOMS,
                    CarePermission.PRESCRIPTIONS,
                ),
        )
    setNavHost(
        Route.WHOSE_CARE,
        planningRepository = FakePlanningRepository(),
        careCircleRepository = circles,
        careCircleInviteRepository = invites,
        authRepository = auth,
        restoration = restoration,
    )
    waitForTag(C.Tag.caregiver_overview_day_title)
    return circles
  }

  /**
   * The caregiver's tabs, in the bar or the rail: Overview selected, Events, and no Planning nor
   * Prescriptions.
   */
  private fun assertCaregiverBarOnOverview() {
    composeTestRule.onNodeWithTag(Tab.OVERVIEW.testTag).assertIsSelected()
    composeTestRule.onNodeWithTag(Tab.EVENTS.testTag).assertIsNotSelected()
    listOf(Tab.PLANNING, Tab.PRESCRIPTIONS).forEach {
      composeTestRule.onNodeWithTag(it.testTag).assertDoesNotExist()
    }
  }

  @Test
  fun caregiverMode_annesPlanning_isAPageOfHerDay_thatEachWayBackLeaves() {
    onAnnesDay()
    val leaves =
        listOf<() -> Unit>(
            { composeTestRule.onNodeWithTag(C.Tag.planning_back).performClick() },
            { Espresso.pressBack() },
            { composeTestRule.onNodeWithTag(Tab.OVERVIEW.testTag).performClick() },
        )
    for (leave in leaves) {
      openThePatientsPlanning()
      composeTestRule
          .onNodeWithText(context.getString(R.string.planning_title_for, "Anne"))
          .assertIsDisplayed()
      assertCaregiverBarOnOverview()

      leave()

      waitForTag(C.Tag.caregiver_overview_day_title)
      composeTestRule.onNodeWithTag(C.Tag.planning_screen).assertDoesNotExist()
      composeTestRule.runOnIdle {
        assertEquals(Screen.OVERVIEW, NavigationActions(navController).currentRoute())
      }
    }
  }

  /** One of Anne's pages: the link on her empty day that opens it, and its title, if checked. */
  private data class AnnesPage(val link: String, val page: String, val title: String?)

  private fun annesPages() =
      listOf(
          AnnesPage(
              C.Tag.overview_nothing_planned,
              C.Tag.planning_screen,
              context.getString(R.string.planning_title_for, "Anne"),
          ),
          AnnesPage(
              C.Tag.caregiver_overview_full_journal,
              C.Tag.symptoms_screen,
              context.getString(R.string.symptom_journal_title_for, "Anne"),
          ),
          // No medication today: the medications card says so, and its link opens them
          AnnesPage(
              C.Tag.caregiver_overview_prescriptions_link,
              C.Tag.prescriptions_screen,
              null,
          ),
      )

  private fun openAnnes(page: AnnesPage) {
    composeTestRule.onNodeWithTag(page.link).performScrollTo().performClick()
    waitForTag(page.page)
  }

  private fun assertBackOnAnnesDay(page: AnnesPage) {
    waitForTag(C.Tag.caregiver_overview_day_title)
    // Still Anne's day: the tabs never switch the patient chosen
    composeTestRule
        .onNodeWithTag(C.Tag.caregiver_overview_day_title)
        .assertTextEquals(context.getString(R.string.caregiver_overview_day, "Anne"))
    composeTestRule.onNodeWithTag(page.page).assertDoesNotExist()
    composeTestRule.runOnIdle {
      assertEquals(Screen.OVERVIEW, NavigationActions(navController).currentRoute())
    }
  }

  @Test
  fun caregiverMode_annesEmptyDay_opensEachPageUnderTheOverviewTab_andTheTabsBringTheDayBack() =
      checkAnnesPagesAndTabs(rail = false)

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun caregiverMode_inLandscape_annesPagesAndTheRailsTabs_bringTheDayBackTheSameWay() =
      checkAnnesPagesAndTabs(rail = true)

  /**
   * Each of Anne's pages, opened from her day, with the [rail] or the bar beside it: its Overview
   * tab brings the day back, and so does Events then Overview, never the page left for Events.
   */
  private fun checkAnnesPagesAndTabs(rail: Boolean) {
    val (shown, hidden) =
        if (rail) C.Tag.navigation_rail to C.Tag.bottom_navigation_bar
        else C.Tag.bottom_navigation_bar to C.Tag.navigation_rail
    val assertNavigation = {
      composeTestRule.onNodeWithTag(shown).assertExists()
      composeTestRule.onNodeWithTag(hidden).assertDoesNotExist()
    }
    onAnnesDay()
    for (page in annesPages()) {
      openAnnes(page)
      page.title?.let { composeTestRule.onNodeWithText(it).assertIsDisplayed() }
      assertNavigation()
      assertCaregiverBarOnOverview()

      // The Overview tab brings back Anne's day
      composeTestRule.onNodeWithTag(Tab.OVERVIEW.testTag).performClick()
      assertBackOnAnnesDay(page)

      // From the page, the Events tab opens Events as from the day...
      openAnnes(page)
      composeTestRule.onNodeWithTag(Tab.EVENTS.testTag).performClick()
      waitForTag(C.Tag.events_screen)
      assertNavigation()
      composeTestRule.onNodeWithTag(Tab.EVENTS.testTag).assertIsSelected()
      // ...and the Overview tab from Events is Anne's day, not the page left for Events
      composeTestRule.onNodeWithTag(Tab.OVERVIEW.testTag).performClick()
      assertBackOnAnnesDay(page)
      assertNavigation()
    }
  }

  @Test
  fun caregiverMode_annesPlanning_staysOpenWhenItsSavedStateIsRestored() {
    val restoration = StateRestorationTester(composeTestRule)
    onAnnesDay(restoration)
    openThePatientsPlanning()

    restoration.emulateSavedInstanceStateRestore()

    waitForTag(C.Tag.planning_back)
    composeTestRule
        .onNodeWithText(context.getString(R.string.planning_title_for, "Anne"))
        .assertIsDisplayed()
    assertCaregiverBarOnOverview()
  }

  @Test
  fun caregiverMode_removedWhileOnAnnesPlanning_goesBackToJoiningACircle() {
    val circles = onAnnesDay()
    openThePatientsPlanning()

    circles.setMembers("p-anne", emptyList())

    waitForTag(C.Tag.join_circle_screen)
    composeTestRule.onNodeWithTag(C.Tag.planning_screen).assertDoesNotExist()
    composeTestRule.runOnIdle { assertNull(navController.previousBackStackEntry) }
  }

  /** Opens the patient's planning from their day: Next up's "Planning ›", or the empty day card. */
  private fun openThePatientsPlanning() {
    val links = listOf(C.Tag.overview_next_up_planning_link, C.Tag.overview_nothing_planned)
    fun shown() = links.filter {
      composeTestRule.onAllNodesWithTag(it).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.waitUntil(timeoutMillis = 5_000) { shown().isNotEmpty() }
    composeTestRule.onNodeWithTag(shown().first()).performScrollTo().performClick()
    waitForTag(C.Tag.planning_screen)
  }

  /** Waits until a node with [tag] is on screen. */
  private fun waitForTag(tag: String) =
      composeTestRule.waitUntil(timeoutMillis = 5_000) {
        composeTestRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
      }

  @Test
  fun accountCheck_retry_startsWhereTheProfileSays() {
    val auth = FakeAuthRepository(onSignIn = { AuthUser(uid = "newcomer") })
    runBlocking { auth.signInWithGoogle("token") }
    setNavHost(Route.ACCOUNT_CHECK, authRepository = auth)
    waitForTag(C.Tag.account_check_retry)

    // Read this time: no profile yet, so the newcomer starts onboarding
    composeTestRule.onNodeWithTag(C.Tag.account_check_retry).performClick()

    waitForTag(C.Tag.onboarding_role_screen)
    composeTestRule.onNodeWithTag(C.Tag.account_check_screen).assertDoesNotExist()
    // Back can't return to the account check
    composeTestRule.runOnIdle { assertNull(navController.previousBackStackEntry) }
  }

  @Test
  fun caregiverMode_removedByTheOnlyPatient_goesBackToJoiningACircle() {
    val (auth, invites, circles) = followingCaregiver("p-anne" to "Anne")
    setNavHost(
        Route.WHOSE_CARE,
        careCircleRepository = circles,
        careCircleInviteRepository = invites,
        authRepository = auth,
    )
    waitForTag(C.Tag.overview_whose_care)

    // Anne removes the caregiver while they look at her Overview
    circles.setMembers("p-anne", emptyList())

    waitForTag(C.Tag.join_circle_screen)
    composeTestRule.onNodeWithTag(C.Tag.overview_screen).assertDoesNotExist()
    composeTestRule.onNodeWithText(removedMessage("Anne")).assertIsDisplayed()
    composeTestRule.runOnIdle { assertNull(navController.previousBackStackEntry) }
  }

  @Test
  fun caregiverMode_notificationsSettings_showOneGroupPerFollowedPatient() {
    val (auth, invites, circles) =
        followingCaregiver("p-anne" to "Anne", shared = setOf(CarePermission.PLANNING))
    val preferences = FakeNotificationPreferencesRepository()
    preferences.join("caregiver", "p-anne")
    NotificationPreferencesRepositoryProvider.repository = preferences
    setNavHost(
        Route.WHOSE_CARE,
        careCircleRepository = circles,
        careCircleInviteRepository = invites,
        authRepository = auth,
    )
    waitForTag(C.Tag.overview_whose_care)
    composeTestRule.runOnUiThread { navController.navigate(Route.SETTINGS) }
    waitForTag(C.Tag.settings_notifications)
    composeTestRule.onNodeWithTag(C.Tag.settings_notifications).performScrollTo().performClick()

    val appointments =
        C.Tag.notificationSettingsSwitch("p-anne_${NotificationCategory.APPOINTMENTS.name}")
    waitForTag(appointments)
    composeTestRule.onNodeWithTag(appointments).performScrollTo().performClick()
    composeTestRule.runOnIdle {
      assertEquals(
          NotificationPreferences(appointments = false),
          preferences.followed.value["caregiver"]?.get("p-anne"),
      )
    }
    // Back, then opened again: the choice is read back, not kept by the screen
    composeTestRule.runOnUiThread { navController.popBackStack() }
    waitForTag(C.Tag.settings_notifications)
    composeTestRule.onNodeWithTag(C.Tag.settings_notifications).performScrollTo().performClick()
    waitForTag(appointments)
    composeTestRule.onNodeWithTag(appointments).performScrollTo().assertIsOff()
    // Anne doesn't share her prescriptions: no switch for the caregiver's own reminders either
    composeTestRule
        .onNodeWithTag(C.Tag.notificationSettingsSwitch(NotificationCategory.MEDICATIONS.name))
        .assertDoesNotExist()
  }

  private fun removedMessage(firstName: String) =
      ApplicationProvider.getApplicationContext<Context>()
          .getString(R.string.removed_from_circle, firstName)

  @Test
  fun caregiverMode_removedByOneOfTwoPatients_listsTheOtherOne_thenTheLastOneToo() {
    // Two patients with the same first name: the second removal must be noticed all the same
    val (auth, invites, circles) = followingCaregiver("p-anne" to "Anne", "p-anne-b" to "Anne")
    setNavHost(
        Route.WHOSE_CARE,
        careCircleRepository = circles,
        careCircleInviteRepository = invites,
        authRepository = auth,
    )
    waitForTag(C.Tag.whoseCarePatient("p-anne"))
    composeTestRule.onNodeWithTag(C.Tag.whoseCarePatient("p-anne")).performClick()
    waitForTag(C.Tag.overview_whose_care)

    circles.setMembers("p-anne", emptyList())

    // Back to "Whose care?", where only the other one is left, without choosing for the caregiver
    waitForTag(C.Tag.whoseCarePatient("p-anne-b"))
    composeTestRule.onNodeWithTag(C.Tag.whose_care_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.whoseCarePatient("p-anne")).assertDoesNotExist()
    composeTestRule.onNodeWithText(removedMessage("Anne")).assertIsDisplayed()
    composeTestRule.runOnIdle { assertNull(navController.previousBackStackEntry) }

    // The last one removes them too: straight to joining a circle
    composeTestRule.onNodeWithTag(C.Tag.whoseCarePatient("p-anne-b")).performClick()
    waitForTag(C.Tag.overview_whose_care)
    circles.setMembers("p-anne-b", emptyList())

    waitForTag(C.Tag.join_circle_screen)
    composeTestRule.onNodeWithText(removedMessage("Anne")).assertIsDisplayed()
    composeTestRule.runOnIdle { assertNull(navController.previousBackStackEntry) }
  }

  /** Follows Anne and Paul, opens Anne's care, then Anne removes the caregiver. */
  private fun removedByAnneWhileFollowingPaul(restoration: StateRestorationTester? = null) {
    val (auth, invites, circles) = followingCaregiver("p-anne" to "Anne", "p-paul" to "Paul")
    setNavHost(
        Route.WHOSE_CARE,
        careCircleRepository = circles,
        careCircleInviteRepository = invites,
        authRepository = auth,
        restoration = restoration,
    )
    waitForTag(C.Tag.whoseCarePatient("p-anne"))
    composeTestRule.onNodeWithTag(C.Tag.whoseCarePatient("p-anne")).performClick()
    waitForTag(C.Tag.overview_whose_care)
    circles.setMembers("p-anne", emptyList())
    waitForTag(C.Tag.whoseCarePatient("p-paul"))
    composeTestRule.onNodeWithText(removedMessage("Anne")).assertIsDisplayed()
  }

  @Test
  fun caregiverMode_removalMessage_choosingAnotherPatient_doesNotBringItBackLater() {
    removedByAnneWhileFollowingPaul()

    // Paul is chosen while the message still shows, so it never finished
    composeTestRule.onNodeWithTag(C.Tag.whoseCarePatient("p-paul")).performClick()
    waitForTag(C.Tag.overview_whose_care)
    composeTestRule.onNodeWithTag(C.Tag.overview_whose_care).performClick()

    waitForTag(C.Tag.whoseCarePatient("p-paul"))
    composeTestRule.onNodeWithText(removedMessage("Anne")).assertDoesNotExist()
  }

  @Test
  fun caregiverMode_removalMessage_survivesTheActivityBeingRecreated() {
    val restoration = StateRestorationTester(composeTestRule)
    removedByAnneWhileFollowingPaul(restoration)

    restoration.emulateSavedInstanceStateRestore()

    waitForTag(C.Tag.whoseCarePatient("p-paul"))
    composeTestRule.onNodeWithText(removedMessage("Anne")).assertIsDisplayed()
  }

  @Test
  fun caregiverMode_titleSwitchesPatient_andPlanningCantAdd() {
    val (auth, invites, circles) =
        followingCaregiver(
            "p-anne" to "Anne",
            "p-paul" to "Paul",
            shared = setOf(CarePermission.PLANNING),
        )
    // Each patient has their own next appointment, so a switch must change it with the name
    val planning = FakePlanningRepository()
    fun appointment(id: String, title: String) =
        MutableStateFlow(
            listOf(
                PlanningItem(
                    PlanningSource.Appointment(id),
                    PlanningTiming.Timed(Instant.now().plus(1, ChronoUnit.HOURS)),
                    title,
                )
            )
        )
    planning.itemsOf["p-paul"] = appointment("paul-scan", "Paul's scan")
    planning.itemsOf["p-anne"] = appointment("anne-chemo", "Anne's chemotherapy")
    setNavHost(
        Route.WHOSE_CARE,
        planningRepository = planning,
        careCircleRepository = circles,
        careCircleInviteRepository = invites,
        authRepository = auth,
    )
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule
          .onAllNodesWithTag(C.Tag.whoseCarePatient("p-paul"))
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
    composeTestRule.onNodeWithTag(C.Tag.whoseCarePatient("p-paul")).performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithText("Paul's scan").fetchSemanticsNodes().isNotEmpty()
    }

    // The header's "Whose care?" opens the list again, to choose Anne instead
    composeTestRule.onNodeWithTag(C.Tag.overview_whose_care).performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule
          .onAllNodesWithTag(C.Tag.whoseCarePatient("p-anne"))
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
    composeTestRule.onNodeWithTag(C.Tag.whoseCarePatient("p-anne")).performClick()
    composeTestRule
        .onNodeWithTag(C.Tag.caregiver_overview_day_title)
        .assertTextContains(context.getString(R.string.caregiver_overview_day, "Anne"))
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithText("Anne's chemotherapy").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithText("Paul's scan").assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.overview_shortcuts).assertDoesNotExist()

    // Without the patient's permission, a caregiver can't add appointments
    openThePatientsPlanning()
    composeTestRule.onNodeWithTag(C.Tag.planning_add).assertDoesNotExist()
  }

  @Test
  fun caregiverMode_whoseCare_followSomeoneNew_opensJoin_andBackReturnsToTheOverview() {
    val (auth, invites, circles) = followingCaregiver("p-anne" to "Anne")
    setNavHost(
        Route.WHOSE_CARE,
        careCircleRepository = circles,
        careCircleInviteRepository = invites,
        authRepository = auth,
    )
    waitForTag(C.Tag.overview_whose_care)

    composeTestRule.onNodeWithTag(C.Tag.overview_whose_care).performClick()
    waitForTag(C.Tag.whose_care_follow_new)
    composeTestRule.onNodeWithTag(C.Tag.whose_care_follow_new).performScrollTo().performClick()
    waitForTag(C.Tag.join_circle_screen)

    composeTestRule.onNodeWithTag(C.Tag.join_circle_back).performScrollTo().performClick()

    // Back on Anne's day, the sheet closed rather than opened again over it
    waitForTag(C.Tag.overview_whose_care)
    composeTestRule.onNodeWithTag(C.Tag.whose_care_sheet).assertDoesNotExist()
    composeTestRule
        .onNodeWithTag(C.Tag.caregiver_overview_day_title)
        .assertTextContains(context.getString(R.string.caregiver_overview_day, "Anne"))
  }

  /** Anne's Overview, for a caregiver she lets add to every section of her day. */
  private fun showAnneWhoLetsTheCaregiverHelp() {
    val all = setOf(CarePermission.PLANNING, CarePermission.PRESCRIPTIONS, CarePermission.SYMPTOMS)
    val (auth, invites, circles) =
        followingCaregiver("p-anne" to "Anne", shared = all, canAdd = all)
    setNavHost(
        Route.WHOSE_CARE,
        careCircleRepository = circles,
        careCircleInviteRepository = invites,
        authRepository = auth,
    )
  }

  /**
   * Taps "Help Anne", then its [action]; for a prescription, then the way to add it, [prescription]
   * (Scan by default).
   */
  private fun helpAnne(
      action: HelpAction,
      prescription: String = C.Tag.prescriptions_scan_button,
  ) {
    waitForTag(C.Tag.caregiver_overview_help)
    composeTestRule.onNodeWithTag(C.Tag.caregiver_overview_help).performClick()
    waitForTag(C.Tag.caregiverHelpAction(action.name))
    composeTestRule.onNodeWithTag(C.Tag.caregiverHelpAction(action.name)).performClick()
    if (action == HelpAction.ADD_PRESCRIPTION) {
      composeTestRule.onNodeWithTag(prescription).performScrollTo().performClick()
    }
  }

  @Test
  fun caregiverMode_eachHelpAction_opensItsForm_andBackReturnsToTheOverviewWithoutTheSheet() {
    showAnneWhoLetsTheCaregiverHelp()
    val forms =
        mapOf(
            HelpAction.LOG_SYMPTOM to C.Tag.symptom_add_screen,
            HelpAction.ADD_PRESCRIPTION to C.Tag.prescription_scan_notice,
            HelpAction.ADD_APPOINTMENT to C.Tag.appointment_screen,
        )
    for ((action, form) in forms) {
      helpAnne(action)
      waitForTag(form)

      // A caregiver sees the same notice before any camera access.
      if (form == C.Tag.prescription_scan_notice) {
        composeTestRule.onNodeWithTag(C.Tag.prescription_scan_screen).assertDoesNotExist()
        composeTestRule
            .onNodeWithTag(C.Tag.prescription_scan_notice_back)
            .performScrollTo()
            .performClick()
      } else {
        Espresso.pressBack()
      }

      waitForTag(C.Tag.caregiver_overview_help)
      composeTestRule.onNodeWithTag(C.Tag.caregiver_help_sheet).assertDoesNotExist()
      composeTestRule
          .onNodeWithTag(C.Tag.caregiver_overview_day_title)
          .assertTextContains(context.getString(R.string.caregiver_overview_day, "Anne"))
    }
  }

  @Test
  fun caregiverMode_helpAddsAPrescription_typedIn_andClosingTheFormReturnsToTheOverview() {
    showAnneWhoLetsTheCaregiverHelp()
    helpAnne(HelpAction.ADD_PRESCRIPTION, C.Tag.prescriptions_enter_manually_button)
    waitForTag(C.Tag.prescription_form_screen)

    // The form for Anne, straight from the sheet
    composeTestRule.onNodeWithTag(C.Tag.prescription_form_screen).assertIsDisplayed()
    assertTrue(
        composeTestRule
            .onAllNodesWithText("Anne", substring = true)
            .fetchSemanticsNodes()
            .isNotEmpty()
    )
    composeTestRule.runOnIdle {
      assertEquals(Screen.PRESCRIPTION_ADD, NavigationActions(navController).currentRoute())
    }
    composeTestRule.onNodeWithTag(C.Tag.prescription_form_back_button).performClick()
    waitForTag(C.Tag.caregiver_overview_screen)
    composeTestRule.onNodeWithTag(C.Tag.prescription_scan_screen).assertDoesNotExist()
  }

  @Test
  fun caregiverMode_showsThePatientsSharedPlanning_neverTheCaregiversOwn() {
    val (auth, invites, circles) =
        followingCaregiver("p-anne" to "Anne", shared = setOf(CarePermission.PLANNING))
    val planning = FakePlanningRepository()
    planning.items.value =
        listOf(
            PlanningItem(
                PlanningSource.Appointment("chemo"),
                PlanningTiming.Timed(Instant.now().plus(1, ChronoUnit.HOURS)),
                "Anne's chemotherapy",
            )
        )
    setNavHost(
        Route.WHOSE_CARE,
        planningRepository = planning,
        careCircleRepository = circles,
        careCircleInviteRepository = invites,
        authRepository = auth,
    )
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithText("Anne's chemotherapy").fetchSemanticsNodes().isNotEmpty()
    }
    openThePatientsPlanning()

    composeTestRule.runOnIdle {
      // The Overview and Planning only read Anne's planning, never the caregiver's
      assertTrue(planning.owners.isNotEmpty())
      assertTrue(planning.owners.all { it == "p-anne" })
    }
  }

  @Test
  fun caregiverMode_symptomsShared_opensThePatientsJournal_readOnly() {
    val (auth, invites, circles) =
        followingCaregiver("p-anne" to "Anne", shared = setOf(CarePermission.SYMPTOMS))
    val symptoms = FakeSymptomRepository()
    symptoms.seed(
        "p-anne",
        SymptomEntry(
            id = "anne-fatigue",
            types = listOf(SymptomType.FATIGUE),
            occurredAt = Instant.now().minus(1, ChronoUnit.HOURS),
            notes = "Anne felt tired",
        ),
    )
    setNavHost(
        Route.WHOSE_CARE,
        careCircleRepository = circles,
        careCircleInviteRepository = invites,
        authRepository = auth,
        symptomRepository = symptoms,
    )
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule
          .onAllNodesWithTag(C.Tag.caregiver_overview_full_journal)
          .fetchSemanticsNodes()
          .isNotEmpty()
    }

    // The journal card on Anne's day opens her journal
    composeTestRule
        .onNodeWithTag(C.Tag.caregiver_overview_full_journal)
        .performScrollTo()
        .performClick()

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule
          .onAllNodesWithText("Anne felt tired", substring = true)
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_add).assertDoesNotExist()
    // The summary is the patient's to show their doctor
    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_summary).assertDoesNotExist()
  }

  @Test
  fun caregiverMode_allowedToAdd_logsTheSymptomInThePatientsJournal() {
    val symptomsOnly = setOf(CarePermission.SYMPTOMS)
    val (auth, invites, circles) =
        followingCaregiver("p-anne" to "Anne", shared = symptomsOnly, canAdd = symptomsOnly)
    val symptoms = FakeSymptomRepository()
    setNavHost(
        Route.WHOSE_CARE,
        careCircleRepository = circles,
        careCircleInviteRepository = invites,
        authRepository = auth,
        symptomRepository = symptoms,
    )
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule
          .onAllNodesWithTag(C.Tag.caregiver_overview_full_journal)
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
    // The journal card on Anne's day opens her journal
    composeTestRule
        .onNodeWithTag(C.Tag.caregiver_overview_full_journal)
        .performScrollTo()
        .performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule
          .onAllNodesWithTag(C.Tag.symptom_journal_add)
          .fetchSemanticsNodes()
          .isNotEmpty()
    }

    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_add).performClick()
    // The form says whose journal the symptom goes in
    composeTestRule
        .onNodeWithText(context.getString(R.string.symptom_add_title_for, "Anne"))
        .assertIsDisplayed()
    composeTestRule
        .onNodeWithTag(C.Tag.symptomAddType(SymptomType.FATIGUE.name))
        .performScrollTo()
        .performClick()
    composeTestRule.onNodeWithTag(C.Tag.symptom_add_save).performClick()

    // Back on Anne's journal: the symptom is hers, signed by the caregiver, and not in their own
    composeTestRule.onNodeWithTag(C.Tag.symptoms_screen).assertIsDisplayed()
    composeTestRule.runOnIdle {
      assertEquals("caregiver", symptoms.symptoms("p-anne").single().addedBy)
      assertTrue(symptoms.symptoms("caregiver").isEmpty())
    }
  }

  @Test
  fun caregiverMode_allowedToAdd_addsTheAppointmentToThePatientsPlanning() {
    val planningOnly = setOf(CarePermission.PLANNING)
    val (auth, invites, circles) =
        followingCaregiver("p-anne" to "Anne", shared = planningOnly, canAdd = planningOnly)
    val appointments = FakeAppointmentRepository()
    AppointmentRepositoryProvider.repository = appointments
    setNavHost(
        Route.WHOSE_CARE,
        careCircleRepository = circles,
        careCircleInviteRepository = invites,
        authRepository = auth,
    )
    openThePatientsPlanning()
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag(C.Tag.planning_add).fetchSemanticsNodes().isNotEmpty()
    }

    composeTestRule.onNodeWithTag(C.Tag.planning_add).performClick()
    // The form says whose planning the appointment goes in
    composeTestRule
        .onNodeWithText(context.getString(R.string.appointment_add_for, "Anne"))
        .assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.appointment_title).performTextInput("Oncology check-up")
    composeTestRule.onNodeWithTag(C.Tag.appointment_time).performClick()
    composeTestRule.onNodeWithTag(C.Tag.appointment_confirm).performClick()
    composeTestRule.onNodeWithTag(C.Tag.appointment_save).performClick()

    // Back on Anne's planning: the appointment is hers, signed by the caregiver
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag(C.Tag.planning_screen).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.runOnIdle {
      val added = appointments.appointments("p-anne").single()
      assertEquals("Oncology check-up", added.title)
      assertEquals("caregiver", added.addedBy)
      assertTrue(appointments.appointments("caregiver").isEmpty())
    }
  }

  @Test
  fun caregiverMode_allowedToAdd_addsThePrescriptionWaitingForThePatient() {
    val prescriptionsOnly = setOf(CarePermission.PRESCRIPTIONS)
    val (auth, invites, circles) =
        followingCaregiver(
            "p-anne" to "Anne",
            shared = prescriptionsOnly,
            canAdd = prescriptionsOnly,
        )
    val medications = FakeMedicationRepository()
    setNavHost(
        Route.WHOSE_CARE,
        careCircleRepository = circles,
        careCircleInviteRepository = invites,
        authRepository = auth,
        medicationRepository = medications,
    )
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule
          .onAllNodesWithTag(C.Tag.caregiver_overview_prescriptions_link)
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
    // A caregiver's bar has no Prescriptions tab: the patient's list opens from the medications
    // card, there even on a day without any
    composeTestRule.onNodeWithTag(Tab.OVERVIEW.testTag).assertIsSelected()
    composeTestRule.onNodeWithTag(Tab.PRESCRIPTIONS.testTag).assertDoesNotExist()
    composeTestRule
        .onNodeWithTag(C.Tag.caregiver_overview_prescriptions_link)
        .performScrollTo()
        .performClick()
    waitForTag(C.Tag.prescriptions_enter_manually_button)
    // A page of Anne's day: a back arrow, under the caregiver's Overview tab
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_back_button).assertIsDisplayed()
    assertCaregiverBarOnOverview()

    composeTestRule.onNodeWithTag(C.Tag.prescriptions_enter_manually_button).performClick()
    // The form says whose prescriptions it goes to
    composeTestRule
        .onNodeWithText(context.getString(R.string.prescription_form_add_title_for, "Anne"))
        .assertIsDisplayed()
    composeTestRule
        .onNodeWithTag(C.Tag.prescription_form_medication_name_field)
        .performScrollTo()
        .performTextInput("Ondansetron 8 mg")
    composeTestRule.onNodeWithTag(C.Tag.prescription_form_save_button).performClick()

    // Back on Anne's list: the prescription is hers, signed by the caregiver, and waits for her
    waitForTag(C.Tag.prescriptions_screen)
    composeTestRule.runOnIdle {
      val added = medications.prescriptionsOf("p-anne").single()
      assertEquals("caregiver", added.addedBy)
      assertEquals(PrescriptionConfirmation.PENDING, added.confirmation)
      assertTrue(medications.prescriptionsOf("caregiver").isEmpty())
    }
  }

  @Test
  fun caregiverPrescriptionEditAndDelete_useTheChosenPatientAndExistingNavigation() {
    val section = setOf(CarePermission.PRESCRIPTIONS)
    val (auth, invites, circles) =
        followingCaregiver(
            "p-anne" to "Anne",
            shared = section,
            canAdd = section,
            canEditAndDelete = section,
        )
    val date = LocalDate.of(2026, 9, 29)
    val prescription =
        Prescription(
            "chemo",
            prescribedBy = "Dr. Martin",
            prescribedOn = date,
            medications = listOf(Medication("m1", "chemo", "Ondansetron", startDate = date)),
        )
    val medications = FakeMedicationRepository().apply { seed("p-anne", prescription) }
    setNavHost(
        Route.WHOSE_CARE,
        careCircleRepository = circles,
        careCircleInviteRepository = invites,
        authRepository = auth,
        medicationRepository = medications,
    )
    // Anne takes Ondansetron today: her medications card opens her prescriptions
    waitForTag(C.Tag.caregiver_overview_prescriptions_link)
    composeTestRule
        .onNodeWithTag(C.Tag.caregiver_overview_prescriptions_link)
        .performScrollTo()
        .performClick()
    waitForTag(C.Tag.prescriptionsItem("chemo"))
    composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem("chemo")).performClick()
    waitForTag(C.Tag.prescription_detail_edit_button)
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_edit_button).performClick()
    waitForTag(C.Tag.prescription_form_prescribed_by_field)
    composeTestRule
        .onNodeWithText(context.getString(R.string.prescription_form_edit_title_for, "Anne"))
        .assertIsDisplayed()
    composeTestRule
        .onNodeWithTag(C.Tag.prescription_form_prescribed_by_field)
        .performTextReplacement("Dr. Rossi")
    composeTestRule.onNodeWithTag(C.Tag.prescription_form_save_button).performClick()
    waitForTag(C.Tag.prescription_detail_edit_button)
    composeTestRule.onNodeWithTag(C.Tag.edited_by).assertExists()
    composeTestRule.runOnIdle {
      val updated = medications.prescriptionsOf("p-anne").single()
      assertEquals("Dr. Rossi", updated.prescribedBy)
      assertEquals("caregiver", updated.editedBy)
      assertTrue(medications.prescriptionsOf("caregiver").isEmpty())
    }
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_delete_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.prescription_delete_confirm).performClick()
    waitForTag(C.Tag.prescriptions_screen)
    composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem("chemo")).assertDoesNotExist()
    composeTestRule.runOnIdle { assertTrue(medications.prescriptionsOf("p-anne").isEmpty()) }
  }

  @Test
  fun caregiverMode_planningNotShared_isLockedOnTheOverview_andHasNoWayToPlanning() {
    val (auth, invites, circles) = followingCaregiver("p-anne" to "Anne")
    val planning = FakePlanningRepository()
    setNavHost(
        Route.WHOSE_CARE,
        planningRepository = planning,
        careCircleRepository = circles,
        careCircleInviteRepository = invites,
        authRepository = auth,
    )
    val notShared =
        context.getString(
            R.string.not_shared_title,
            "Anne",
            context.getString(R.string.permission_planning),
        )
    // The caregiver's own Overview locks the planning card, with no link nor tab to Planning
    waitForTag(C.Tag.caregiverOverviewPrivate(CarePermission.PLANNING.name))
    listOf(
            Tab.PLANNING.testTag,
            C.Tag.overview_next_up_planning_link,
            C.Tag.overview_nothing_planned,
        )
        .forEach { composeTestRule.onNodeWithTag(it).assertDoesNotExist() }
    composeTestRule.runOnIdle { assertTrue(planning.owners.isEmpty()) }
    // Shared, then taken back while the caregiver looks at it: the page says so
    circles.setMembers(
        "p-anne",
        listOf(
            CareCircleMember(
                uid = "caregiver",
                firstName = "Sam",
                permissions = setOf(CarePermission.PLANNING),
            )
        ),
    )
    openThePatientsPlanning()
    circles.setMembers(
        "p-anne",
        listOf(CareCircleMember(uid = "caregiver", firstName = "Sam", permissions = emptySet())),
    )
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithText(notShared).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag(C.Tag.planning_back).assertIsDisplayed()
  }

  @Test
  fun signingIn_leavesCaregiverMode() {
    val (auth, invites, circles) = followingCaregiver("p-anne" to "Anne")
    val profiles = FakeUserProfileRepository()
    profiles.seed(UserProfile("patient", Role.PATIENT, "Alex"))
    UserProfileRepositoryProvider.repository = profiles
    setNavHost(
        Route.WHOSE_CARE,
        careCircleRepository = circles,
        careCircleInviteRepository = invites,
        authRepository = auth,
    )
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule
          .onAllNodesWithTag(C.Tag.overview_whose_care)
          .fetchSemanticsNodes()
          .isNotEmpty()
    }

    // Back on sign-in without signing out (e.g. the session expired), then a patient signs in
    composeTestRule.runOnIdle {
      NavigationActions(navController).navigateAndClearBackStack(Route.AUTH)
    }
    auth.onSignIn = { AuthUser(uid = "patient") }
    composeTestRule.onNodeWithTag(C.Tag.google_sign_in_button).performClick()

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag(C.Tag.overview_greeting).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag(C.Tag.overview_whose_care).assertDoesNotExist()
  }

  @Test
  fun whoseCare_joinAnother_opensTheJoinScreen_andBackReturns() {
    val (auth, invites, circles) = followingCaregiver("p-anne" to "Anne", "p-paul" to "Paul")
    setNavHost(
        Route.WHOSE_CARE,
        careCircleRepository = circles,
        careCircleInviteRepository = invites,
        authRepository = auth,
    )
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule
          .onAllNodesWithTag(C.Tag.whose_care_join_another)
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
    composeTestRule.onNodeWithTag(C.Tag.whose_care_join_another).performClick()
    composeTestRule.onNodeWithTag(C.Tag.join_circle_screen).assertIsDisplayed()

    composeTestRule.onNodeWithTag(C.Tag.join_circle_back).performScrollTo().performClick()
    composeTestRule.onNodeWithTag(C.Tag.whose_care_screen).assertIsDisplayed()
  }

  @Test
  fun joinAnother_repeatedBackDoesNotPopThePreviousScreen() {
    val (auth, invites, circles) = followingCaregiver("p-anne" to "Anne")
    setNavHost(
        Route.WHOSE_CARE,
        careCircleRepository = circles,
        careCircleInviteRepository = invites,
        authRepository = auth,
    )
    waitForTag(C.Tag.overview_whose_care)
    composeTestRule.runOnIdle { navController.navigate(Screen.WHOSE_CARE_SWITCH) }
    waitForTag(C.Tag.whose_care_join_another)
    composeTestRule.onNodeWithTag(C.Tag.whose_care_join_another).performClick()
    waitForTag(C.Tag.join_circle_back)
    val back =
        composeTestRule
            .onNodeWithTag(C.Tag.join_circle_back)
            .fetchSemanticsNode()
            .config[SemanticsActions.OnClick]
            .action!!
    // Both taps use the leaving screen's callback, without a frame between them.
    composeTestRule.runOnUiThread {
      back()
      back()
    }
    waitForTag(C.Tag.whose_care_screen)
    composeTestRule.runOnIdle {
      assertEquals(Screen.WHOSE_CARE, navController.currentDestination?.route)
    }
  }

  @Test
  fun whoseCare_openedToSwitch_showsTheListAndABackArrow_evenWithOnePatient() {
    val (auth, invites, circles) = followingCaregiver("p-anne" to "Anne")
    setNavHost(
        Route.OVERVIEW,
        careCircleRepository = circles,
        careCircleInviteRepository = invites,
        authRepository = auth,
    )
    composeTestRule.runOnIdle { navController.navigate(Screen.WHOSE_CARE_SWITCH) }
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule
          .onAllNodesWithTag(C.Tag.whoseCarePatient("p-anne"))
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
    composeTestRule.onNodeWithTag(C.Tag.whose_care_back).performClick()
    composeTestRule.onNodeWithTag(C.Tag.overview_screen).assertIsDisplayed()
  }

  @Test
  fun whoseCare_signedOut_opensSignIn() {
    // Nobody signed in, as when the session expired
    setNavHost(Route.WHOSE_CARE)
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag(C.Tag.sign_in_screen).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.runOnIdle {
      assertEquals(Screen.SIGN_IN, NavigationActions(navController).currentRoute())
    }
  }

  @Test
  fun joinACareCircle_signedOut_joiningOpensSignIn() {
    // Nobody signed in, as when the session expired
    setNavHost(Route.JOIN_CIRCLE)
    composeTestRule.onNodeWithTag(C.Tag.join_circle_code_field).performTextInput("abcde-fghjk")
    composeTestRule.onNodeWithTag(C.Tag.join_circle_join_button).performScrollTo().performClick()

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag(C.Tag.sign_in_screen).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.runOnIdle {
      assertEquals(Screen.SIGN_IN, NavigationActions(navController).currentRoute())
    }
  }

  @Test
  fun joinACareCircle_profileOpensTheProfile_andBackReturnsToJoin() {
    setNavHost(Route.JOIN_CIRCLE)
    composeTestRule.onNodeWithTag(C.Tag.join_circle_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.join_circle_back).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.join_circle_join_button).assertIsNotEnabled()
    composeTestRule.onNodeWithTag(C.Tag.join_circle_profile).performClick()
    composeTestRule.runOnIdle {
      assertEquals(Screen.PROFILE, NavigationActions(navController).currentRoute())
      NavigationActions(navController).goBack()
    }
    composeTestRule.onNodeWithTag(C.Tag.join_circle_screen).assertIsDisplayed()
  }

  @Test
  fun onboardingInformationBackArrow_returnsToTheRoleStep_withTheRoleKeptAfterRotating() {
    val restoration = StateRestorationTester(composeTestRule)
    setNavHost(Route.ONBOARDING, restoration = restoration)
    composeTestRule.onNodeWithTag(C.Tag.onboarding_role_caregiver).performScrollTo().performClick()
    composeTestRule.onNodeWithTag(C.Tag.onboarding_continue_button).performScrollTo().performClick()
    waitForTag(C.Tag.onboarding_information_screen)

    restoration.emulateSavedInstanceStateRestore()
    composeTestRule.onNodeWithTag(C.Tag.onboarding_back).performClick()

    waitForTag(C.Tag.onboarding_role_screen)
    composeTestRule.onNodeWithTag(C.Tag.onboarding_information_screen).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.onboarding_role_caregiver).assertIsSelected()
  }

  @Test
  fun onboardingRoleContinue_opensInformationScreen_andBackReturnsToRoleScreen() {
    setNavHost(Route.ONBOARDING)
    composeTestRule.onNodeWithTag(C.Tag.onboarding_continue_button).performScrollTo().performClick()

    composeTestRule.onNodeWithTag(C.Tag.onboarding_information_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.onboarding_role_screen).assertDoesNotExist()
    composeTestRule.runOnIdle {
      assertEquals(Screen.ONBOARDING_INFORMATION, NavigationActions(navController).currentRoute())
    }

    composeTestRule.runOnIdle { NavigationActions(navController).goBack() }
    composeTestRule.onNodeWithTag(C.Tag.onboarding_role_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.onboarding_information_screen).assertDoesNotExist()
    composeTestRule.runOnIdle {
      assertEquals(Screen.ONBOARDING_ROLE, NavigationActions(navController).currentRoute())
    }
  }

  @Test
  fun onboardingInformationScreen_displaysItsTagAndTitle() {
    setNavHost(Route.ONBOARDING)
    composeTestRule.runOnIdle { navController.navigate(Screen.ONBOARDING_INFORMATION) }
    composeTestRule.onNodeWithTag(C.Tag.onboarding_information_screen).assertIsDisplayed()
    composeTestRule
        .onNodeWithText(context.getString(R.string.onboarding_information_title))
        .assertIsDisplayed()
  }

  @Test
  fun onboardingInformationScreen_showsTheFormWithTheDefaultViewModel() {
    setNavHost(Route.ONBOARDING)
    composeTestRule.onNodeWithTag(C.Tag.onboarding_continue_button).performScrollTo().performClick()

    composeTestRule.onNodeWithTag(C.Tag.onboarding_information_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.onboarding_first_name_field).assertExists()
    composeTestRule.onNodeWithTag(C.Tag.onboarding_family_name_field).assertExists()
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).assertExists()
    // No Firebase user in tests: nothing is pre-filled, so the first name is still missing
    composeTestRule.onNodeWithTag(C.Tag.onboarding_save_button).assertIsNotEnabled()

    composeTestRule.onNodeWithTag(C.Tag.onboarding_first_name_field).performTextInput("Sam")
    composeTestRule.onNodeWithTag(C.Tag.onboarding_save_button).assertIsEnabled()
  }

  @Test
  fun onboardingSteps_shareTheViewModel_soInformationIsKeptWhenGoingBackAndForth() {
    setNavHost(Route.ONBOARDING)
    composeTestRule.onNodeWithTag(C.Tag.onboarding_continue_button).performScrollTo().performClick()
    composeTestRule.onNodeWithTag(C.Tag.onboarding_first_name_field).performTextInput("Sam")

    composeTestRule.runOnIdle { NavigationActions(navController).goBack() }
    composeTestRule.onNodeWithTag(C.Tag.onboarding_role_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.onboarding_continue_button).performScrollTo().performClick()

    composeTestRule.onNodeWithTag(C.Tag.onboarding_information_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.onboarding_first_name_field).assertTextContains("Sam")
  }

  /** A feature destination and the title its screen displays. */
  private data class Destination(
      val route: String,
      val screen: String,
      val testTag: String,
      val titleRes: Int,
  )

  private val featureDestinations =
      listOf(
          Destination(
              Route.PLANNING,
              Screen.PLANNING,
              C.Tag.planning_screen,
              R.string.planning_title,
          ),
          Destination(
              Route.EVENTS,
              Screen.EVENTS,
              C.Tag.events_screen,
              R.string.events_screen_title,
          ),
          Destination(
              Route.SYMPTOMS,
              Screen.SYMPTOMS,
              C.Tag.symptoms_screen,
              R.string.symptoms_title,
          ),
          Destination(
              Route.PRESCRIPTIONS,
              Screen.PRESCRIPTIONS,
              C.Tag.prescriptions_screen,
              R.string.prescriptions_list_title,
          ),
          Destination(
              Route.CARE_CIRCLE,
              Screen.CARE_CIRCLE,
              C.Tag.care_circle_screen,
              R.string.care_circle_title,
          ),
          Destination(
              Route.PROFILE,
              Screen.PROFILE,
              C.Tag.profile_screen,
              R.string.profile_screen_title,
          ),
      )

  @Test
  fun everyFeatureRoute_opensItsScreenFromOverview_andBackReturnsToOverview() {
    setNavHost(Route.OVERVIEW)
    val navigationActions = NavigationActions(navController)

    featureDestinations.forEach { destination ->
      composeTestRule.runOnIdle { navigationActions.navigateTo(destination.route) }
      composeTestRule.onNodeWithTag(destination.testTag).assertIsDisplayed()
      // Tabs also show their label in the bottom bar, so look for the title inside the screen
      composeTestRule
          .onNode(
              hasText(context.getString(destination.titleRes)) and
                  hasAnyAncestor(hasTestTag(destination.testTag)) and
                  !hasAnyAncestor(hasTestTag(C.Tag.bottom_navigation_bar))
          )
          .assertIsDisplayed()
      composeTestRule.onNodeWithTag(C.Tag.overview_screen).assertDoesNotExist()
      composeTestRule.runOnIdle {
        assertEquals(destination.screen, navigationActions.currentRoute())
      }

      composeTestRule.runOnIdle { navigationActions.goBack() }
      composeTestRule.onNodeWithTag(C.Tag.overview_screen).assertIsDisplayed()
      composeTestRule.onNodeWithTag(destination.testTag).assertDoesNotExist()
    }
  }

  @Test
  fun overviewShortcuts_openTheirSection_andBackReturnsToOverview() {
    setNavHost(Route.OVERVIEW)

    // The patient's Prescriptions is a tab of the bottom bar, not a tile
    (OverviewShortcut.entries - OverviewShortcut.PRESCRIPTIONS).forEach { shortcut ->
      val section = featureDestinations.single { it.route == shortcut.route }

      // The patient opens the journal from the check-in's "Journal ›"
      val tag =
          if (shortcut == OverviewShortcut.SYMPTOMS) C.Tag.overview_journal_link
          else shortcut.testTag
      val button = composeTestRule.onNodeWithTag(tag)
      // The profile button is in the header, which scrolls with the day
      button.performScrollTo()
      button.performClick()
      composeTestRule.onNodeWithTag(section.testTag).assertIsDisplayed()
      composeTestRule.runOnIdle {
        assertEquals(section.screen, NavigationActions(navController).currentRoute())
      }

      composeTestRule.runOnIdle { NavigationActions(navController).goBack() }
      composeTestRule.onNodeWithTag(C.Tag.overview_screen).assertIsDisplayed()
    }
  }

  @Test fun profileBackArrow_returnsToOverview_withTheBar() = checkProfileRoundTrip(rail = false)

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun profileBackArrow_inLandscape_returnsToOverview_withTheRail() =
      checkProfileRoundTrip(rail = true)

  /**
   * Overview, then Profile, then Back: the [rail] or the bar is gone on Profile, so it covers
   * nothing of it, and comes back alone with its tabs still working.
   */
  private fun checkProfileRoundTrip(rail: Boolean) {
    val navigation = if (rail) C.Tag.navigation_rail else C.Tag.bottom_navigation_bar
    val other = if (rail) C.Tag.bottom_navigation_bar else C.Tag.navigation_rail
    setNavHost(Route.OVERVIEW)
    composeTestRule.onNodeWithTag(navigation).assertIsDisplayed()
    composeTestRule.onNodeWithTag(other).assertDoesNotExist()

    composeTestRule.onNodeWithTag(OverviewShortcut.PROFILE.testTag).performClick()
    composeTestRule.onNodeWithTag(C.Tag.profile_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.navigation_rail).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.bottom_navigation_bar).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.profile_back).assertIsFullyVisible()
    composeTestRule.onNodeWithTag(C.Tag.profile_back).performClick()

    composeTestRule.onNodeWithTag(navigation).assertIsDisplayed()
    composeTestRule.onNodeWithTag(other).assertDoesNotExist()
    assertOnTab(Tab.OVERVIEW, C.Tag.overview_screen)
    composeTestRule.runOnIdle {
      assertEquals(Screen.OVERVIEW, NavigationActions(navController).currentRoute())
    }
    composeTestRule.onNodeWithTag(Tab.EVENTS.testTag).performClick()
    assertOnTab(Tab.EVENTS, C.Tag.events_screen)
  }

  @Test
  fun careCircleMember_opensFromTheCircle_andBackReturnsToIt() {
    val auth = FakeAuthRepository(onSignIn = { AuthUser(uid = "owner") })
    runBlocking { auth.signInWithGoogle("token") }
    val careCircle = FakeCareCircleRepository()
    careCircle.setMembers(
        "owner",
        listOf(
            CareCircleMember(uid = "sophie", firstName = "Sophie", familyName = "Dubois"),
            CareCircleMember(
                uid = "marc",
                firstName = "Marc",
                familyName = "Dubois",
                relationship = Relationship.SON,
            ),
        ),
    )
    setNavHost(Route.CARE_CIRCLE, careCircleRepository = careCircle, authRepository = auth)

    // The route's argument must reach the destination's ViewModel: it shows Marc, not an error
    composeTestRule.onNodeWithTag(C.Tag.careCircleMember("marc")).performClick()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_member_name).assertTextEquals("Marc Dubois")
    composeTestRule.onNodeWithTag(C.Tag.care_circle_member_error).assertDoesNotExist()
    composeTestRule.runOnIdle {
      assertEquals(Screen.CARE_CIRCLE_MEMBER, NavigationActions(navController).currentRoute())
      assertEquals(
          "marc",
          navController.currentBackStackEntry?.arguments?.getString(Screen.CARE_CIRCLE_MEMBER_ARG),
      )
    }

    composeTestRule.onNodeWithTag(C.Tag.care_circle_member_back_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_member_screen).assertDoesNotExist()
  }

  @Test
  fun careCircle_listsPendingInvitesWithTheMembers() {
    val auth = FakeAuthRepository(onSignIn = { AuthUser(uid = "owner") })
    runBlocking { auth.signInWithGoogle("token") }
    val careCircle = FakeCareCircleRepository()
    careCircle.setMembers("owner", listOf(CareCircleMember(uid = "sophie", firstName = "Sophie")))
    val invites = FakeCareCircleInviteRepository()
    invites.setInvites(
        listOf(
            CareCircleInvite(
                inviteCode = "JJJJJ23456",
                ownerUid = "owner",
                ownerFirstName = "Anne",
                details = CareCircleMemberDetails(firstName = "Julie"),
            )
        )
    )
    setNavHost(
        Route.CARE_CIRCLE,
        careCircleRepository = careCircle,
        careCircleInviteRepository = invites,
        authRepository = auth,
    )

    // The shared invite repository reaches the list's ViewModel
    composeTestRule.onNodeWithTag(C.Tag.careCircleMember("sophie")).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.careCircleInvite("JJJJJ23456")).assertIsDisplayed()
  }

  @Test
  fun careCircle_addingAMemberFromOverview_showsTheInviteCode_thenThemAsPending() {
    val auth = FakeAuthRepository(onSignIn = { AuthUser(uid = "owner") })
    runBlocking { auth.signInWithGoogle("token") }
    val invites = FakeCareCircleInviteRepository().apply { nextInviteCode = { "K7M2PQ9XRT" } }
    UserProfileRepositoryProvider.repository =
        FakeUserProfileRepository().apply {
          seed(UserProfile(uid = "owner", role = Role.PATIENT, firstName = "Anne"))
        }
    setNavHost(Route.OVERVIEW, careCircleInviteRepository = invites, authRepository = auth)

    // Two taps from Overview: the circle button, then "Add someone you trust" in the empty circle
    composeTestRule.onNodeWithTag(C.Tag.circle_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.circle_sheet_nobody_yet).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.circle_sheet_add_someone).performScrollTo().performClick()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_form_screen).assertIsDisplayed()
    composeTestRule.runOnIdle {
      assertEquals(Screen.CARE_CIRCLE_ADD, NavigationActions(navController).currentRoute())
    }

    composeTestRule.onNodeWithTag(C.Tag.care_circle_form_first_name).performTextInput("Julie")
    composeTestRule.onNodeWithTag(C.Tag.care_circle_form_relationship).performClick()
    composeTestRule
        .onNodeWithTag(C.Tag.careCircleFormRelationshipOption(Relationship.DAUGHTER.name))
        .performClick()
    composeTestRule
        .onNodeWithTag(C.Tag.careCircleFormPermission(CarePermission.SYMPTOMS.name))
        .performScrollTo()
        .performClick()
    composeTestRule
        .onNodeWithTag(C.Tag.care_circle_form_save_button)
        .performScrollTo()
        .performClick()

    // The form is replaced by Julie's invite code, to send or share
    composeTestRule.onNodeWithTag(C.Tag.care_circle_invite_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_invite_code).assertTextEquals("K7M2P-Q9XRT")
    composeTestRule.runOnIdle {
      assertEquals(Screen.CARE_CIRCLE_INVITE, NavigationActions(navController).currentRoute())
    }

    // Back skips the filled form: on the list, Julie waits to join with the access she was given
    composeTestRule.onNodeWithTag(C.Tag.care_circle_invite_back_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_form_screen).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_pending_section).assertIsDisplayed()
    composeTestRule
        .onNodeWithTag(C.Tag.careCircleInvite("K7M2PQ9XRT"))
        .assertIsDisplayed()
        .assertTextContains("Julie", substring = true)
        .assertTextContains(context.getString(R.string.permission_symptoms), substring = true)
    composeTestRule.runOnIdle {
      assertEquals(Screen.CARE_CIRCLE, NavigationActions(navController).currentRoute())
    }
  }

  @Test
  fun careCircleInvite_opensFromTheList_andShowsWhenThePersonJoins() {
    val auth = FakeAuthRepository(onSignIn = { AuthUser(uid = "owner") })
    runBlocking { auth.signInWithGoogle("token") }
    val careCircle = FakeCareCircleRepository()
    val invites = FakeCareCircleInviteRepository(careCircle)
    invites.setInvites(
        listOf(
            CareCircleInvite(
                inviteCode = "JJJJJ23456",
                ownerUid = "owner",
                ownerFirstName = "Anne",
                details = CareCircleMemberDetails(firstName = "Julie"),
            )
        )
    )
    setNavHost(
        Route.CARE_CIRCLE,
        careCircleRepository = careCircle,
        careCircleInviteRepository = invites,
        authRepository = auth,
    )

    // The route's argument must reach the invite code screen's ViewModel
    composeTestRule.onNodeWithTag(C.Tag.careCircleInvite("JJJJJ23456")).performClick()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_invite_code).assertTextEquals("JJJJJ-23456")
    composeTestRule.runOnIdle {
      assertEquals(
          "JJJJJ23456",
          navController.currentBackStackEntry?.arguments?.getString(Screen.CARE_CIRCLE_INVITE_ARG),
      )
    }

    // Julie uses the invite code on her phone: the screen says she joined
    runBlocking { invites.redeem("jjjjj-23456", "julie-uid", "julie@example.com") }
    composeTestRule.onNodeWithText("Julie has joined your circle").assertIsDisplayed()

    // Back on the list, she is a regular member and no longer waiting to join
    composeTestRule.onNodeWithTag(C.Tag.care_circle_invite_back_to_circle_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.careCircleMember("julie-uid")).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.careCircleInvite("JJJJJ23456")).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_pending_section).assertDoesNotExist()
  }

  @Test
  fun careCircleForm_emailAlreadyInvited_opensThatInvitation_andBackReturnsToTheForm() {
    val auth = FakeAuthRepository(onSignIn = { AuthUser(uid = "owner") })
    runBlocking { auth.signInWithGoogle("token") }
    val invites = FakeCareCircleInviteRepository()
    invites.setInvites(
        listOf(
            CareCircleInvite(
                inviteCode = "JJJJJ23456",
                ownerUid = "owner",
                ownerFirstName = "Anne",
                details = CareCircleMemberDetails(firstName = "Julie"),
                email = "julie@example.com",
            )
        )
    )
    setNavHost(Route.CARE_CIRCLE, careCircleInviteRepository = invites, authRepository = auth)

    composeTestRule.onNodeWithTag(C.Tag.care_circle_add_member_fab).performClick()
    composeTestRule
        .onNodeWithTag(C.Tag.care_circle_form_email)
        .performTextInput("julie@example.com")
    composeTestRule.onNodeWithTag(C.Tag.care_circle_form_open_invite).performClick()

    // Julie's invitation, with the access she was given and her code
    composeTestRule.onNodeWithTag(C.Tag.care_circle_invite_code).assertTextEquals("JJJJJ-23456")
    composeTestRule.onNodeWithTag(C.Tag.care_circle_invite_back_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_form_screen).assertIsDisplayed()
    composeTestRule.runOnIdle {
      assertEquals(Screen.CARE_CIRCLE_ADD, NavigationActions(navController).currentRoute())
    }
  }

  @Test
  fun careCircleForm_saveFinishingAfterLeaving_keepsTheList() {
    val auth = FakeAuthRepository(onSignIn = { AuthUser(uid = "owner") })
    runBlocking { auth.signInWithGoogle("token") }
    val gate = CompletableDeferred<Unit>()
    val invites =
        FakeCareCircleInviteRepository().apply {
          nextInviteCode = { "K7M2PQ9XRT" }
          createGate = gate
        }
    UserProfileRepositoryProvider.repository =
        FakeUserProfileRepository().apply {
          seed(UserProfile(uid = "owner", role = Role.PATIENT, firstName = "Anne"))
        }
    setNavHost(Route.CARE_CIRCLE, careCircleInviteRepository = invites, authRepository = auth)

    // A save that takes a while: the invite isn't written yet
    composeTestRule.onNodeWithTag(C.Tag.care_circle_empty_add_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_form_first_name).performTextInput("Julie")
    composeTestRule.onNodeWithTag(C.Tag.care_circle_form_relationship).performClick()
    composeTestRule
        .onNodeWithTag(C.Tag.careCircleFormRelationshipOption(Relationship.DAUGHTER.name))
        .performClick()
    composeTestRule
        .onNodeWithTag(C.Tag.care_circle_form_save_button)
        .performScrollTo()
        .performClick()

    // The save finishes, and the patient taps Back before the next frame shows it
    composeTestRule.mainClock.autoAdvance = false
    gate.complete(Unit)
    composeTestRule.waitForIdle()
    // Back without a frame in between (a click would first draw the saved state)
    composeTestRule.runOnUiThread { navController.popBackStack() }
    // The leaving form still recomposes with the saved state while it animates out
    repeat(3) { composeTestRule.mainClock.advanceTimeByFrame() }
    composeTestRule.mainClock.autoAdvance = true
    composeTestRule.waitForIdle()

    // The list stays: the late save doesn't replace it with the invite code
    composeTestRule.runOnIdle {
      assertEquals(Screen.CARE_CIRCLE, NavigationActions(navController).currentRoute())
      assertEquals(
          0,
          navController.currentBackStack.value.count {
            it.destination.route == Screen.CARE_CIRCLE_INVITE
          },
      )
    }
    composeTestRule.onNodeWithTag(C.Tag.care_circle_screen).assertIsDisplayed()
  }

  @Test
  fun careCircleForm_backArrow_returnsToTheList() {
    val auth = FakeAuthRepository(onSignIn = { AuthUser(uid = "owner") })
    runBlocking { auth.signInWithGoogle("token") }
    setNavHost(Route.CARE_CIRCLE, authRepository = auth)

    composeTestRule.onNodeWithTag(C.Tag.care_circle_empty_add_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_form_back_button).performClick()

    composeTestRule.onNodeWithTag(C.Tag.care_circle_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_form_screen).assertDoesNotExist()
  }

  @Test
  fun careCircleMember_editingTheirAccess_showsItOnTheMemberThenInTheList() {
    val auth = FakeAuthRepository(onSignIn = { AuthUser(uid = "owner") })
    runBlocking { auth.signInWithGoogle("token") }
    val careCircle = FakeCareCircleRepository()
    careCircle.setMembers(
        "owner",
        listOf(
            CareCircleMember(
                uid = "marc",
                firstName = "Marc",
                relationship = Relationship.SON,
                permissions = setOf(CarePermission.PLANNING),
            )
        ),
    )
    setNavHost(Route.CARE_CIRCLE, careCircleRepository = careCircle, authRepository = auth)

    // List, then Marc, then "Edit member": the route's argument fills in the form with Marc
    composeTestRule.onNodeWithTag(C.Tag.careCircleMember("marc")).performClick()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_member_edit_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_form_first_name).assertTextContains("Marc")
    composeTestRule.runOnIdle {
      assertEquals(Screen.CARE_CIRCLE_EDIT_MEMBER, NavigationActions(navController).currentRoute())
    }

    // Symptoms on, then Save: back on Marc, who says he was just updated
    composeTestRule
        .onNodeWithTag(C.Tag.careCircleFormPermission(CarePermission.SYMPTOMS.name))
        .performScrollTo()
        .performClick()
    composeTestRule
        .onNodeWithTag(C.Tag.care_circle_form_save_button)
        .performScrollTo()
        .performClick()
    composeTestRule
        .onNodeWithTag(C.Tag.care_circle_member_subtitle)
        .assertTextEquals("Son · Updated just now")
    composeTestRule.onNodeWithTag(C.Tag.care_circle_form_screen).assertDoesNotExist()

    // The list shows his new access
    composeTestRule.onNodeWithTag(C.Tag.care_circle_member_back_button).performClick()
    composeTestRule
        .onNodeWithTag(C.Tag.careCircleMember("marc"))
        .assertTextContains("Planning & symptoms", substring = true)
  }

  @Test
  fun careCircleMember_removingThem_asksFirst_thenTheListNoLongerHasThem() {
    val auth = FakeAuthRepository(onSignIn = { AuthUser(uid = "owner") })
    runBlocking { auth.signInWithGoogle("token") }
    val careCircle = FakeCareCircleRepository()
    careCircle.setMembers(
        "owner",
        listOf(
            CareCircleMember(uid = "marc", firstName = "Marc", relationship = Relationship.SON),
            CareCircleMember(uid = "sophie", firstName = "Sophie"),
        ),
    )
    setNavHost(Route.CARE_CIRCLE, careCircleRepository = careCircle, authRepository = auth)

    // Cancelling changes nothing
    composeTestRule.onNodeWithTag(C.Tag.careCircleMember("marc")).performClick()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_member_remove_button).performClick()
    composeTestRule.onNodeWithText("Remove Marc from your circle?").assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_member_remove_dismiss).performClick()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_member_name).assertTextEquals("Marc")
    composeTestRule.runOnIdle { assertTrue(careCircle.removed.isEmpty()) }

    // Confirming removes Marc and returns to the list, without him
    composeTestRule.onNodeWithTag(C.Tag.care_circle_member_remove_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_member_remove_confirm).performClick()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.careCircleMember("marc")).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.careCircleMember("sophie")).assertIsDisplayed()
    composeTestRule.runOnIdle {
      assertEquals(listOf("marc"), careCircle.removed)
      assertEquals(Screen.CARE_CIRCLE, NavigationActions(navController).currentRoute())
    }
  }

  private fun assertOnTab(tab: Tab, screenTag: String) {
    composeTestRule.onNodeWithTag(screenTag).assertIsDisplayed()
    composeTestRule.onNodeWithTag(tab.testTag).assertIsSelected()
    Tab.entries
        .filter { it != tab }
        .forEach { composeTestRule.onNodeWithTag(it.testTag).assertIsNotSelected() }
  }

  /** Each tab with its screen, in the bar's order. */
  private val tabScreens =
      listOf(
          Tab.OVERVIEW to C.Tag.overview_screen,
          Tab.PLANNING to C.Tag.planning_screen,
          Tab.PRESCRIPTIONS to C.Tag.prescriptions_screen,
          Tab.EVENTS to C.Tag.events_screen,
      )

  @Test
  fun bottomBar_switchesBetweenTheFourTabs_andHighlightsTheCurrentOne() {
    setNavHost(Route.OVERVIEW)
    assertOnTab(Tab.OVERVIEW, C.Tag.overview_screen)

    for ((tab, screenTag) in tabScreens.drop(1) + tabScreens.first()) {
      composeTestRule.onNodeWithTag(tab.testTag).performClick()
      assertOnTab(tab, screenTag)
    }
  }

  @Test
  fun bottomBar_badgesPrescriptionsWithThoseToConfirm_onEveryTab() {
    val medications = FakeMedicationRepository().apply { seed("owner", samsPrescription()) }
    val auth = FakeAuthRepository(onSignIn = { AuthUser(uid = "owner") })
    runBlocking { auth.signInWithGoogle("token") }
    setNavHost(Route.OVERVIEW, authRepository = auth, medicationRepository = medications)

    for ((tab, screenTag) in tabScreens) {
      composeTestRule.onNodeWithTag(tab.testTag).performClick()
      composeTestRule.onNodeWithTag(screenTag).assertIsDisplayed()
      composeTestRule
          .onNodeWithTag(C.Tag.bottom_navigation_prescriptions_badge, useUnmergedTree = true)
          .assertIsDisplayed()
          .assertContentDescriptionEquals("1 prescription to confirm")
    }
  }

  @Test
  fun bottomBar_fromEachTabToAnother_keepsOnlyOverviewBelow() {
    setNavHost(Route.OVERVIEW)

    // Each tab's own bar switches tabs: Back from the next one still returns to Overview
    for ((from, _) in tabScreens.drop(1)) {
      for ((to, screenTag) in tabScreens.drop(1).filter { it.first != from }) {
        composeTestRule.onNodeWithTag(from.testTag).performClick()
        composeTestRule.onNodeWithTag(to.testTag).performClick()
        composeTestRule.onNodeWithTag(screenTag).assertIsDisplayed()
        Espresso.pressBack()
        assertOnTab(Tab.OVERVIEW, C.Tag.overview_screen)
      }
    }
  }

  @Test
  fun bottomBar_backFromAnotherTab_returnsToOverview() {
    setNavHost(Route.OVERVIEW)

    tabScreens.drop(1).forEach { (tab, screenTag) ->
      composeTestRule.onNodeWithTag(tab.testTag).performClick()
      composeTestRule.onNodeWithTag(screenTag).assertIsDisplayed()

      composeTestRule.runOnIdle { NavigationActions(navController).goBack() }
      assertOnTab(Tab.OVERVIEW, C.Tag.overview_screen)
    }
  }

  @Test
  fun bottomBar_isNotShownOnSections() {
    setNavHost(Route.OVERVIEW)
    composeTestRule.onNodeWithTag(C.Tag.bottom_navigation_bar).assertIsDisplayed()

    composeTestRule.onNodeWithTag(C.Tag.overview_journal_link).performScrollTo().performClick()

    composeTestRule.onNodeWithTag(C.Tag.symptoms_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.bottom_navigation_bar).assertDoesNotExist()
  }

  @Test
  fun planningTabOpensRealCalendarAndRetainsSelectionBetweenTabs() {
    setNavHost(Route.OVERVIEW)
    composeTestRule.onNodeWithTag(Tab.PLANNING.testTag).performClick()
    composeTestRule.onNodeWithTag(C.Tag.planning_week).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.planning_empty).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.planning_add).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.planning_next).performClick()
    val heading =
        composeTestRule
            .onNodeWithTag(C.Tag.planning_heading)
            .fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.Text]
    composeTestRule.onNodeWithTag(Tab.EVENTS.testTag).performClick()
    composeTestRule.onNodeWithTag(Tab.PLANNING.testTag).performClick()
    composeTestRule.onNodeWithTag(C.Tag.planning_heading).assertTextContains(heading.single().text)
    composeTestRule.onNodeWithTag(Tab.PLANNING.testTag).assertIsSelected()
  }

  @Test
  fun overviewEmptyDayOpensRealCalendar() {
    setNavHost(Route.OVERVIEW)
    composeTestRule.onNodeWithTag(C.Tag.overview_nothing_planned).performScrollTo().performClick()
    composeTestRule.onNodeWithTag(C.Tag.planning_week).assertIsDisplayed()
    composeTestRule.onNodeWithTag(Tab.PLANNING.testTag).assertIsSelected()
  }

  @Test
  fun overviewLinks_openPlanningOnToday_evenAfterBrowsingAnotherWeek() {
    // Three medications today, so the card shows "1 more" under the first two
    val medications =
        FakePlanningRepository().apply {
          items.value =
              listOf("Ondansetron", "Dexamethasone", "Paracetamol").map {
                PlanningItem(
                    PlanningSource.Medication("rx", it),
                    PlanningTiming.DateOnly(PlannedDay.today),
                    it,
                )
              }
        }
    setNavHost(
        Route.OVERVIEW,
        medications,
        authRepository = signedInPatient(),
        clock = PlannedDay.clock,
    )

    for (link in listOf(C.Tag.overview_more_medications, C.Tag.overview_planning_link)) {
      // Browse next week from the Planning tab, then come back to the Overview
      composeTestRule.onNodeWithTag(Tab.PLANNING.testTag).performClick()
      val today = planningHeading()
      composeTestRule.onNodeWithTag(C.Tag.planning_next).performClick()
      composeTestRule.runOnIdle { assertNotEquals(today, planningHeading()) }
      composeTestRule.onNodeWithTag(Tab.OVERVIEW.testTag).performClick()

      composeTestRule.onNodeWithTag(link).performScrollTo().performClick()

      composeTestRule.onNodeWithTag(Tab.PLANNING.testTag).assertIsSelected()
      composeTestRule.runOnIdle { assertEquals(link, today, planningHeading()) }
      composeTestRule.onNodeWithTag(Tab.OVERVIEW.testTag).performClick()
    }
  }

  /** The day Planning shows, as its heading reads it. */
  private fun planningHeading() =
      composeTestRule
          .onNodeWithTag(C.Tag.planning_heading)
          .fetchSemanticsNode()
          .config[androidx.compose.ui.semantics.SemanticsProperties.Text]
          .single()
          .text

  @Test
  fun planningAgendaKeepsScrollAndSingleObservationAcrossTabs() {
    val repository = FakePlanningRepository()
    val instant = PlannedDay.today.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant()
    val entries =
        (0 until 30).map {
          PlanningItem(
              PlanningSource.Appointment("item-$it"),
              PlanningTiming.Timed(instant.plusSeconds(it.toLong())),
              "Appointment $it",
          )
        }
    repository.items.value = entries
    setNavHost(
        Route.OVERVIEW,
        repository,
        authRepository = signedInPatient(),
        clock = PlannedDay.clock,
    )
    composeTestRule.onNodeWithTag(Tab.PLANNING.testTag).performClick()
    composeTestRule
        .onNodeWithTag(C.Tag.planning_list)
        .performScrollToNode(hasTestTag(C.Tag.planningItem(entries.last().key)))
    composeTestRule.onNodeWithTag(Tab.EVENTS.testTag).performClick()
    composeTestRule.onNodeWithTag(Tab.PLANNING.testTag).performClick()
    composeTestRule.onNodeWithTag(C.Tag.planningItem(entries.last().key)).assertIsDisplayed()
    // The Overview reads the same planning data over a month; the List's window is read once
    composeTestRule.runOnIdle {
      assertEquals(
          1,
          repository.ranges.count {
            ChronoUnit.DAYS.between(it.startDateInclusive, it.endDateExclusive) == 85L
          },
      )
    }
  }

  @Test
  fun checkInTile_opensTheSheet_withItsSymptomPicked_andSavingStoresItInTheJournal() {
    val symptoms = FakeSymptomRepository()
    setNavHost(Route.OVERVIEW, authRepository = signedInPatient(), symptomRepository = symptoms)
    composeTestRule
        .onNodeWithTag(C.Tag.overviewCheckIn(SymptomType.FEVER.name))
        .performScrollTo()
        .performClick()

    composeTestRule
        .onNodeWithTag(C.Tag.overviewCheckInSheet(SymptomType.FEVER.name))
        .performScrollTo()
        .assertIsOn()
    composeTestRule
        .onNodeWithTag(C.Tag.overview_check_in_sheet_save)
        .performScrollTo()
        .performClick()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(C.Tag.overview_check_in_sheet).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.overview_screen).assertIsDisplayed()
    composeTestRule.runOnIdle {
      assertEquals(listOf(SymptomType.FEVER), symptoms.symptoms("patient").single().types)
    }
  }

  /** Taps "Speak how you feel" with the microphone allowed; returns the recognizer. */
  private fun speakFromTheOverview(symptoms: SymptomRepository = FakeSymptomRepository()) = run {
    shadowOf(context as Application).grantPermissions(Manifest.permission.RECORD_AUDIO)
    setNavHost(Route.OVERVIEW, authRepository = signedInPatient(), symptomRepository = symptoms)
    composeTestRule.onNodeWithTag(C.Tag.overview_speak).performScrollTo().performClick()
    composeTestRule.waitForIdle()
    SpeechRecognizerProvider.recognizer as FakeSpeechRecognizer
  }

  @Test
  fun mic_opensTheVoiceScreenListening_andSavingReturnsToTheOverview() {
    val symptoms = FakeSymptomRepository()
    val speech = speakFromTheOverview(symptoms)

    // Listening at once: no symptom to pick, no form first
    composeTestRule
        .onNodeWithTag(C.Tag.symptom_voice_headline)
        .assertTextEquals(context.getString(R.string.symptom_voice_listening))
    assertTrue(speech.isListening)

    composeTestRule.runOnIdle { speech.send(SpeechEvent.FinalText("I feel sick")) }
    composeTestRule.onNodeWithTag(C.Tag.symptom_voice_done).performClick()
    // The form, filled and marked to check, saves nothing until Save
    composeTestRule.onNodeWithTag(C.Tag.symptom_add_drafted).assertIsDisplayed()
    assertTrue(symptoms.symptoms("patient").isEmpty())

    composeTestRule.onNodeWithTag(C.Tag.symptom_add_save).performClick()
    composeTestRule.onNodeWithTag(C.Tag.overview_screen).assertIsDisplayed()
    assertEquals(listOf(SymptomType.NAUSEA), symptoms.symptoms("patient").single().types)
  }

  @Test
  fun mic_closeReturnsToTheOverview_withoutSaving() {
    val symptoms = FakeSymptomRepository()
    speakFromTheOverview(symptoms)

    composeTestRule.onNodeWithTag(C.Tag.symptom_voice_close).performClick()

    composeTestRule.onNodeWithTag(C.Tag.overview_screen).assertIsDisplayed()
    assertTrue(symptoms.symptoms("patient").isEmpty())
  }

  @Test
  fun journalLink_opensTheJournal_andBackReturnsToOverview() {
    setNavHost(Route.OVERVIEW)
    composeTestRule.onNodeWithTag(C.Tag.overview_journal_link).performScrollTo().performClick()

    // Without Firebase nobody is signed in: the journal shows its error state
    composeTestRule.onNodeWithTag(C.Tag.symptoms_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_error).assertIsDisplayed()
    composeTestRule.runOnIdle {
      assertEquals(Screen.SYMPTOMS, NavigationActions(navController).currentRoute())
    }

    composeTestRule.onNodeWithTag(C.Tag.symptom_back_button).performClick()
    assertOnTab(Tab.OVERVIEW, C.Tag.overview_screen)
  }

  @Test
  fun symptomDetailRoute_opensTheDetailOfThatSymptom_andBackReturns() {
    setNavHost(Route.SYMPTOMS)
    composeTestRule.runOnIdle {
      NavigationActions(navController).navigateTo(Screen.symptomDetail("abc"))
    }

    // Without Firebase nobody is signed in: the detail shows its error state
    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_error).assertIsDisplayed()
    composeTestRule.runOnIdle {
      assertEquals(Screen.SYMPTOM_DETAIL, NavigationActions(navController).currentRoute())
      assertEquals(
          "abc",
          navController.currentBackStackEntry?.arguments?.getString(Screen.SYMPTOM_DETAIL_ID),
      )
    }

    composeTestRule.onNodeWithTag(C.Tag.symptom_back_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.symptoms_screen).assertIsDisplayed()
  }

  /**
   * Opens the journal from Overview as Alice, who has one symptom (`s1`), then deletes it from its
   * detail. Returns the repository, which no longer holds it.
   */
  private fun deleteTheOnlySymptomFromTheJournal(): FakeSymptomRepository {
    val symptoms =
        FakeSymptomRepository().apply {
          seed(
              "alice",
              SymptomEntry(
                  id = "s1",
                  types = listOf(SymptomType.FATIGUE),
                  occurredAt = Instant.now().minus(Duration.ofHours(1)),
              ),
          )
        }
    val alice =
        FakeAuthRepository(onSignIn = { AuthUser(uid = "alice") }).also {
          runBlocking { it.signInWithGoogle("token") }
        }
    setNavHost(Route.OVERVIEW, authRepository = alice, symptomRepository = symptoms)
    openTheJournalFromOverview()

    composeTestRule.onNodeWithTag(C.Tag.symptomJournalItem("s1")).performClick()
    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_delete).performClick()
    composeTestRule.onNodeWithTag(C.Tag.symptom_delete_confirm).performClick()
    // Back on the journal before doing anything else, as the user sees it
    composeTestRule.onNodeWithTag(C.Tag.symptoms_screen).assertIsDisplayed()
    composeTestRule.waitForIdle()
    return symptoms
  }

  private fun openTheJournalFromOverview() {
    composeTestRule.onNodeWithTag(C.Tag.overview_journal_link).performScrollTo().performClick()
    composeTestRule.onNodeWithTag(C.Tag.symptoms_screen).assertIsDisplayed()
  }

  /** After going back from the journal, reopening it still doesn't show the deleted symptom. */
  private fun assertTheDeletedSymptomStaysGone() {
    assertOnTab(Tab.OVERVIEW, C.Tag.overview_screen)
    openTheJournalFromOverview()
    composeTestRule.onNodeWithTag(C.Tag.symptomJournalItem("s1")).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_empty).assertIsDisplayed()
  }

  @Test
  fun deletedSymptom_returnsToTheJournalWithoutIt() {
    val symptoms = deleteTheOnlySymptomFromTheJournal()

    composeTestRule.onNodeWithTag(C.Tag.symptoms_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptomJournalItem("s1")).assertDoesNotExist()
    composeTestRule.runOnIdle {
      assertEquals(Screen.SYMPTOMS, NavigationActions(navController).currentRoute())
      assertTrue(symptoms.symptoms("alice").isEmpty())
    }
  }

  @Test
  fun deletedSymptom_staysGone_afterTheBackArrow() {
    deleteTheOnlySymptomFromTheJournal()

    // The detail of the deleted symptom is no longer behind the journal
    composeTestRule.onNodeWithTag(C.Tag.symptom_back_button).performClick()

    assertTheDeletedSymptomStaysGone()
  }

  @Test
  fun deletedSymptom_staysGone_afterSystemBack() {
    deleteTheOnlySymptomFromTheJournal()

    Espresso.pressBack()

    assertTheDeletedSymptomStaysGone()
  }

  @Test
  fun symptomSpeakRoute_carriesWhatTheSheetHeld_whateverCharactersItsTextsHave() {
    setNavHost(Route.SYMPTOMS, authRepository = signedInPatient())
    val picked =
        PickedSymptoms(
            listOf(SymptomType.OTHER, SymptomType.NAUSEA),
            mapOf(SymptomType.NAUSEA to 4),
            date = LocalDate.of(2026, 12, 1),
            time = LocalTime.of(21, 0),
            notes = "Après 2 doses: 3/4 & ça va?\n100% + #fatigue, {ok}",
            otherName = "Hiccups, =1",
        )

    composeTestRule.runOnIdle { navController.navigate(Screen.symptomSpeak(picked)) }

    composeTestRule.runOnIdle {
      val args = navController.currentBackStackEntry?.arguments
      val read =
          PickedSymptoms.fromArgs(
              args?.getString(Screen.SYMPTOM_PICKED),
              args?.getString(Screen.SYMPTOM_DAY),
              args?.getString(Screen.SYMPTOM_TIME),
              args?.getString(Screen.SYMPTOM_NOTE),
              args?.getString(Screen.SYMPTOM_OTHER),
          )
      assertEquals(picked, read)
    }
  }

  @Test
  fun symptomAddRoute_picksTheGivenSymptoms_andAnUnknownOneOpensItEmpty() {
    setNavHost(Route.SYMPTOMS, authRepository = signedInPatient())

    composeTestRule.runOnIdle { navController.navigate(Screen.symptomAdd(SymptomType.FEVER)) }
    composeTestRule
        .onNodeWithTag(C.Tag.symptomAddType(SymptomType.FEVER.name))
        .performScrollTo()
        .assertIsSelected()
    composeTestRule
        .onNodeWithTag(C.Tag.symptomAddType(SymptomType.PAIN.name))
        .performScrollTo()
        .assertIsNotSelected()

    // Several symptoms, each with its strength if it has one
    composeTestRule.runOnIdle {
      navController.popBackStack()
      navController.navigate("symptoms_add?picked=NAUSEA:4,FATIGUE")
    }
    listOf(SymptomType.NAUSEA, SymptomType.FATIGUE).forEach {
      composeTestRule
          .onNodeWithTag(C.Tag.symptomAddType(it.name))
          .performScrollTo()
          .assertIsSelected()
    }
    composeTestRule.onNodeWithText("Nausea · 4/10").assertExists()

    composeTestRule.runOnIdle {
      navController.popBackStack()
      navController.navigate("symptoms_add?picked=SNEEZING")
    }
    SymptomType.entries.forEach {
      composeTestRule
          .onNodeWithTag(C.Tag.symptomAddType(it.name))
          .performScrollTo()
          .assertIsNotSelected()
    }
  }

  @Test
  fun symptomJournalSummaryButton_opensTheSummary_andBackReturns() {
    val symptoms =
        FakeSymptomRepository().apply {
          seed(
              "patient",
              SymptomEntry(
                  id = "s1",
                  types = listOf(SymptomType.FATIGUE),
                  occurredAt = Instant.now().minus(1, ChronoUnit.HOURS),
              ),
          )
        }
    // The summary also reads the appointments, which the default repository can't here
    AppointmentRepositoryProvider.repository = FakeAppointmentRepository()
    setNavHost(Route.SYMPTOMS, authRepository = signedInPatient(), symptomRepository = symptoms)
    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_summary).performClick()

    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_period).assertIsDisplayed()
    composeTestRule.runOnIdle {
      assertEquals(Screen.SYMPTOM_SUMMARY, NavigationActions(navController).currentRoute())
      // From the journal, the summary isn't for an appointment
      assertNull(
          navController.currentBackStackEntry
              ?.arguments
              ?.getString(Screen.SYMPTOM_SUMMARY_APPOINTMENT)
      )
    }

    composeTestRule.onNodeWithTag(C.Tag.symptom_back_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.symptoms_screen).assertIsDisplayed()
  }

  @Test
  fun symptomSummaryRoute_withAnAppointment_startsWithIt() {
    AppointmentRepositoryProvider.repository =
        FakeAppointmentRepository().apply {
          seed(
              "patient",
              Appointment(
                  id = "next",
                  title = "Oncology check-up",
                  scheduledAt = Instant.now().plus(1, ChronoUnit.DAYS),
                  type = AppointmentType.CONSULTATION,
              ),
          )
        }
    setNavHost(Route.SYMPTOMS, authRepository = signedInPatient())

    composeTestRule.runOnIdle { navController.navigate(Screen.symptomSummary("next")) }

    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_appointment).assertIsDisplayed()
    composeTestRule.onNodeWithText("Oncology check-up").assertIsDisplayed()
  }

  @Test
  fun reminderSummaryAction_opensTheAppointmentsSummaryOnce_andBackReturnsToOverview() {
    AppointmentRepositoryProvider.repository =
        FakeAppointmentRepository().apply {
          seed(
              "patient",
              Appointment(
                  id = "next",
                  title = "Oncology check-up",
                  scheduledAt = Instant.now().plus(1, ChronoUnit.HOURS),
                  type = AppointmentType.CONSULTATION,
              ),
          )
        }
    var opened = false
    setNavHost(
        Route.OVERVIEW,
        authRepository = signedInPatient(),
        reminder = ReminderTarget(ReminderTarget.Kind.SYMPTOM_SUMMARY, "next"),
        onReminderHandled = { !opened.also { opened = true } },
    )

    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_appointment).assertIsDisplayed()
    composeTestRule.onNodeWithText("Oncology check-up").assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptom_back_button).performClick()
    composeTestRule.runOnIdle {
      assertEquals(Screen.OVERVIEW, navController.currentDestination?.route)
    }
  }

  @Test
  fun reminderSummaryAction_ofADeletedAppointment_opensTheDefaultSummary() {
    AppointmentRepositoryProvider.repository = FakeAppointmentRepository()
    var opened = false
    setNavHost(
        Route.OVERVIEW,
        authRepository = signedInPatient(),
        reminder = ReminderTarget(ReminderTarget.Kind.SYMPTOM_SUMMARY, "deleted-visit"),
        onReminderHandled = { !opened.also { opened = true } },
    )

    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_period).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_appointment).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_error).assertDoesNotExist()
  }

  @Test
  fun appointmentSummaryCard_opensItsSummary_andBackReturns() {
    AppointmentRepositoryProvider.repository =
        FakeAppointmentRepository().apply {
          seed(
              "patient",
              Appointment(
                  id = "next",
                  title = "Oncology check-up",
                  scheduledAt = Instant.now().plus(1, ChronoUnit.DAYS),
                  type = AppointmentType.CONSULTATION,
              ),
          )
        }
    setNavHost(Route.PLANNING, authRepository = signedInPatient())
    composeTestRule.runOnIdle { navController.navigate(Screen.appointmentDetail("next")) }

    composeTestRule.onNodeWithTag(C.Tag.appointment_summary_card).performScrollTo().performClick()

    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_appointment).assertIsDisplayed()
    composeTestRule.runOnIdle {
      assertEquals(
          "next",
          navController.currentBackStackEntry
              ?.arguments
              ?.getString(Screen.SYMPTOM_SUMMARY_APPOINTMENT),
      )
    }
    composeTestRule.onNodeWithTag(C.Tag.symptom_back_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.appointment_detail_screen).assertIsDisplayed()
    composeTestRule.runOnIdle {
      assertEquals(Screen.APPOINTMENT_DETAIL, NavigationActions(navController).currentRoute())
    }
  }

  @Test
  fun caregiverMode_thePatientsAppointment_hasNoSummaryCard() {
    val (auth, invites, circles) =
        followingCaregiver("p-anne" to "Anne", shared = setOf(CarePermission.PLANNING))
    AppointmentRepositoryProvider.repository =
        FakeAppointmentRepository().apply {
          seed(
              "p-anne",
              Appointment(
                  id = "chemo",
                  title = "Anne's chemotherapy",
                  scheduledAt = Instant.now().plus(1, ChronoUnit.DAYS),
                  type = AppointmentType.TREATMENT,
              ),
          )
        }
    setNavHost(
        Route.WHOSE_CARE,
        careCircleRepository = circles,
        careCircleInviteRepository = invites,
        authRepository = auth,
    )
    openThePatientsPlanning()
    composeTestRule.runOnIdle { navController.navigate(Screen.appointmentDetail("chemo")) }

    waitForTag(C.Tag.appointment_detail_content)
    composeTestRule.onNodeWithText("Anne's chemotherapy").assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.appointment_summary_card).assertDoesNotExist()
  }

  @Test
  fun symptomJournalAddButton_opensTheAddScreen_andCloseReturns() {
    setNavHost(Route.SYMPTOMS, authRepository = signedInPatient())
    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_add).performClick()

    composeTestRule.onNodeWithTag(C.Tag.symptom_add_screen).assertIsDisplayed()
    composeTestRule.runOnIdle {
      assertEquals(Screen.SYMPTOM_ADD, NavigationActions(navController).currentRoute())
    }

    composeTestRule.onNodeWithTag(C.Tag.symptom_add_back).performClick()
    composeTestRule.onNodeWithTag(C.Tag.symptoms_screen).assertIsDisplayed()
  }

  /**
   * Opens the edit screen of Alice's only symptom (`s1`, fatigue) from the journal and its detail,
   * as the user does. Returns the repository holding it.
   */
  private fun openTheEditScreenFromTheJournal(): FakeSymptomRepository {
    val symptoms =
        FakeSymptomRepository().apply {
          seed(
              "alice",
              SymptomEntry(
                  id = "s1",
                  types = listOf(SymptomType.FATIGUE),
                  occurredAt = Instant.now().minus(Duration.ofHours(1)),
              ),
          )
        }
    val alice =
        FakeAuthRepository(onSignIn = { AuthUser(uid = "alice") }).also {
          runBlocking { it.signInWithGoogle("token") }
        }
    setNavHost(Route.OVERVIEW, authRepository = alice, symptomRepository = symptoms)
    openTheJournalFromOverview()
    composeTestRule.onNodeWithTag(C.Tag.symptomJournalItem("s1")).performClick()
    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_edit).performClick()

    composeTestRule.onNodeWithTag(C.Tag.symptom_add_screen).assertIsDisplayed()
    composeTestRule.runOnIdle {
      assertEquals(Screen.SYMPTOM_EDIT, NavigationActions(navController).currentRoute())
      assertEquals(
          "s1",
          navController.currentBackStackEntry?.arguments?.getString(Screen.SYMPTOM_DETAIL_ID),
      )
    }
    return symptoms
  }

  @Test
  fun editedSymptom_returnsToTheDetail_andBothItAndTheJournalShowTheChange() {
    val symptoms = openTheEditScreenFromTheJournal()
    val fatigueAndPain =
        listOf(R.string.symptom_type_fatigue, R.string.symptom_type_pain).joinToString(", ") {
          context.getString(it)
        }

    composeTestRule
        .onNodeWithTag(C.Tag.symptomAddType(SymptomType.PAIN.name))
        .performScrollTo()
        .performClick()
    composeTestRule.onNodeWithTag(C.Tag.symptom_add_save).performClick()

    // Back on the detail of the same symptom, which shows the change
    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_screen).assertIsDisplayed()
    composeTestRule.onNodeWithText(fatigueAndPain).assertIsDisplayed()
    composeTestRule.runOnIdle {
      assertEquals(Screen.SYMPTOM_DETAIL, NavigationActions(navController).currentRoute())
      assertEquals(
          listOf(SymptomType.FATIGUE, SymptomType.PAIN),
          symptoms.symptoms("alice").single().types,
      )
    }

    // And so does the journal behind it
    composeTestRule.onNodeWithTag(C.Tag.symptom_back_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.symptoms_screen).assertIsDisplayed()
    composeTestRule
        .onNode(
            hasText(fatigueAndPain, substring = true) and
                hasAnyAncestor(hasTestTag(C.Tag.symptomJournalItem("s1"))),
            useUnmergedTree = true,
        )
        .assertExists()
  }

  @Test
  fun closingTheEditScreen_returnsToTheDetail_withoutSaving() {
    val symptoms = openTheEditScreenFromTheJournal()

    composeTestRule.onNodeWithTag(C.Tag.symptom_add_back).performClick()

    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_screen).assertIsDisplayed()
    composeTestRule.runOnIdle {
      assertEquals(Screen.SYMPTOM_DETAIL, NavigationActions(navController).currentRoute())
      assertEquals(listOf(SymptomType.FATIGUE), symptoms.symptoms("alice").single().types)
    }
  }

  /** Opens the prescriptions list from its tab in the bottom bar, as the patient does. */
  private fun openPrescriptionsFromOverview(medicationRepository: MedicationRepository) {
    val auth = FakeAuthRepository(onSignIn = { AuthUser(uid = "owner") })
    runBlocking { auth.signInWithGoogle("token") }
    setNavHost(Route.OVERVIEW, authRepository = auth, medicationRepository = medicationRepository)
    composeTestRule.onNodeWithTag(Tab.PRESCRIPTIONS.testTag).performClick()
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_screen).assertIsDisplayed()
  }

  @Test
  fun prescriptionsTab_opensTheList_withoutBackArrow_andBackReturnsToOverview() {
    openPrescriptionsFromOverview(FakeMedicationRepository())

    composeTestRule.onNodeWithTag(C.Tag.prescriptions_empty).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_back_button).assertDoesNotExist()
    assertOnTab(Tab.PRESCRIPTIONS, C.Tag.prescriptions_screen)
    composeTestRule.runOnIdle {
      assertEquals(Screen.PRESCRIPTIONS, NavigationActions(navController).currentRoute())
    }

    Espresso.pressBack()
    assertOnTab(Tab.OVERVIEW, C.Tag.overview_screen)
  }

  @Test
  fun prescriptionACaregiverAdded_thePatientReviewsAndConfirmsIt_fromTheList() {
    val sams = samsPrescription()
    val medications = FakeMedicationRepository().apply { seed("owner", sams) }
    openPrescriptionsFromOverview(medications)

    // Tapping it opens the review, and Confirm saves it as confirmed
    composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem("sams")).performClick()
    composeTestRule.onNodeWithTag(C.Tag.prescription_confirm_notice).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.prescription_form_save_button).performClick()

    composeTestRule.onNodeWithTag(C.Tag.prescriptions_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_waiting_header).assertDoesNotExist()
    composeTestRule.runOnIdle {
      val confirmed = medications.prescriptionsOf("owner").single()
      assertEquals(PrescriptionConfirmation.CONFIRMED, confirmed.confirmation)
      assertEquals("Sam", confirmed.addedByName)
    }
  }

  @Test
  fun prescriptionACaregiverAdded_rejectedFromItsDetail_returnsToTheList() {
    val medications = FakeMedicationRepository().apply { seed("owner", samsPrescription()) }
    openPrescriptionsFromOverview(medications)
    // Its detail, e.g. opened from Planning, offers Edit, which opens the same review
    composeTestRule.runOnIdle { navController.navigate(Screen.prescriptionDetail("sams")) }
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_edit_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.prescription_form_reject_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.prescription_reject_confirm).performClick()

    // Its detail no longer exists: the list, not "This prescription no longer exists"
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_screen).assertIsDisplayed()
    composeTestRule.runOnIdle {
      assertEquals(Screen.PRESCRIPTIONS, NavigationActions(navController).currentRoute())
      assertTrue(medications.prescriptionsOf("owner").isEmpty())
      assertEquals(listOf("sams"), medications.rejectedOf("owner").map { it.id })
    }
  }

  /** A prescription Sam added for the patient "owner", waiting for them. */
  private fun samsPrescription(): Prescription {
    val date = LocalDate.of(2026, 9, 29)
    return Prescription(
        id = "sams",
        prescribedOn = date,
        medications =
            listOf(
                Medication(
                    id = "m1",
                    prescriptionId = "sams",
                    name = "Ondansetron",
                    startDate = date,
                )
            ),
        addedBy = "sam",
        addedByName = "Sam",
        confirmation = PrescriptionConfirmation.PENDING,
    )
  }

  @Test
  fun prescriptionItem_opensItsDetail_andBackReturnsToTheList() {
    val date = LocalDate.of(2026, 9, 29)
    val chemo =
        Prescription(
            id = "chemo",
            prescribedOn = date,
            medications =
                listOf(
                    Medication(
                        id = "m1",
                        prescriptionId = "chemo",
                        name = "Ondansetron",
                        startDate = date,
                    )
                ),
        )
    openPrescriptionsFromOverview(FakeMedicationRepository().apply { seed("owner", chemo) })

    composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem("chemo")).performClick()

    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_content).assertIsDisplayed()
    composeTestRule.runOnIdle {
      assertEquals(Screen.PRESCRIPTION_DETAIL, NavigationActions(navController).currentRoute())
      assertEquals(
          "chemo",
          navController.currentBackStackEntry?.arguments?.getString(Screen.PRESCRIPTION_ID),
      )
    }

    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_back_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem("chemo")).assertIsDisplayed()
    composeTestRule.runOnIdle {
      assertEquals(Screen.PRESCRIPTIONS, NavigationActions(navController).currentRoute())
    }
  }

  @Test
  fun prescriptionDetail_repeatedEditAndBack_keepExactlyOneFormAndTheList() {
    val prescription = samsPrescription().copy(confirmation = PrescriptionConfirmation.CONFIRMED)
    openPrescriptionsFromOverview(FakeMedicationRepository().apply { seed("owner", prescription) })
    composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem("sams")).performClick()
    val edit =
        composeTestRule
            .onNodeWithTag(C.Tag.prescription_detail_edit_button)
            .fetchSemanticsNode()
            .config[SemanticsActions.OnClick]
            .action!!
    composeTestRule.runOnUiThread {
      edit()
      edit()
    }
    composeTestRule.onNodeWithTag(C.Tag.prescription_form_back_button).assertIsDisplayed()
    composeTestRule.runOnIdle {
      assertEquals(
          1,
          navController.backStack.count { it.destination.route == Screen.PRESCRIPTION_EDIT },
      )
    }
    composeTestRule.onNodeWithTag(C.Tag.prescription_form_back_button).performClick()
    val back =
        composeTestRule
            .onNodeWithTag(C.Tag.prescription_detail_back_button)
            .fetchSemanticsNode()
            .config[SemanticsActions.OnClick]
            .action!!
    composeTestRule.runOnUiThread {
      back()
      back()
    }
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_screen).assertIsDisplayed()
    composeTestRule.runOnIdle {
      assertEquals(Screen.PRESCRIPTIONS, navController.currentDestination?.route)
    }
  }

  @Test
  fun prescriptionEdit_savesTheCorrection_shownInTheDetailAndTheList() {
    val date = LocalDate.of(2026, 9, 29)
    val chemo =
        Prescription(
            id = "chemo",
            prescribedBy = "Dr. Martin",
            prescribedOn = date,
            medications =
                listOf(
                    Medication(
                        id = "m1",
                        prescriptionId = "chemo",
                        name = "Ondansetron",
                        startDate = date,
                    )
                ),
        )
    val repository = FakeMedicationRepository().apply { seed("owner", chemo) }
    openPrescriptionsFromOverview(repository)
    composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem("chemo")).performClick()

    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_edit_button).performClick()

    // The form corrects the saved prescription
    composeTestRule.onNodeWithTag(C.Tag.prescription_form_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_screen).assertDoesNotExist()
    composeTestRule
        .onNode(
            hasText("Edit prescription") and
                hasAnyAncestor(hasTestTag(C.Tag.prescription_form_screen)),
            useUnmergedTree = true,
        )
        .assertExists()
    composeTestRule.runOnIdle {
      assertEquals(Screen.PRESCRIPTION_EDIT, NavigationActions(navController).currentRoute())
      assertEquals(
          "chemo",
          navController.currentBackStackEntry?.arguments?.getString(Screen.PRESCRIPTION_ID),
      )
    }
    composeTestRule
        .onNodeWithTag(C.Tag.prescription_form_prescribed_by_field)
        .performTextReplacement("Dr. Dubois")
    composeTestRule.onNodeWithTag(C.Tag.prescription_form_save_button).performClick()

    // Saving returns to the detail, which shows the correction
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_content).assertIsDisplayed()
    composeTestRule
        .onNodeWithTag(C.Tag.prescription_detail_prescribed_by)
        .assertTextEquals("Dr. Dubois")
    composeTestRule.runOnIdle {
      assertEquals(Screen.PRESCRIPTION_DETAIL, NavigationActions(navController).currentRoute())
      assertEquals("Dr. Dubois", repository.prescriptionsOf("owner").single().prescribedBy)
    }

    // And so does the list
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_back_button).performClick()
    composeTestRule
        .onNode(
            hasText("Dr. Dubois", substring = true) and
                hasAnyAncestor(hasTestTag(C.Tag.prescriptionsItem("chemo"))),
            useUnmergedTree = true,
        )
        .assertExists()
  }

  @Test
  fun prescriptionDelete_cancelKeepsIt_confirmReturnsToTheListWithoutIt() {
    val date = LocalDate.of(2026, 9, 29)
    val chemo =
        Prescription(
            id = "chemo",
            prescribedOn = date,
            medications =
                listOf(
                    Medication(
                        id = "m1",
                        prescriptionId = "chemo",
                        name = "Ondansetron",
                        startDate = date,
                    )
                ),
        )
    val repository = FakeMedicationRepository().apply { seed("owner", chemo) }
    openPrescriptionsFromOverview(repository)
    composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem("chemo")).performClick()

    // Cancel keeps the prescription and stays on its detail
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_delete_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.prescription_delete_cancel).performClick()
    composeTestRule.onNodeWithTag(C.Tag.prescription_delete_dialog).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_content).assertIsDisplayed()
    composeTestRule.runOnIdle { assertEquals(listOf(chemo), repository.prescriptionsOf("owner")) }

    // Confirm deletes it and returns to the list
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_delete_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.prescription_delete_confirm).performClick()

    composeTestRule.onNodeWithTag(C.Tag.prescriptions_empty).assertIsDisplayed()
    composeTestRule.runOnIdle {
      assertEquals(Screen.PRESCRIPTIONS, NavigationActions(navController).currentRoute())
      assertEquals(emptyList<Prescription>(), repository.prescriptionsOf("owner"))
    }
  }

  @Test
  fun prescriptionsEnterManually_opensTheForm_andCloseReturnsToTheList() {
    openPrescriptionsFromOverview(FakeMedicationRepository())

    composeTestRule.onNodeWithTag(C.Tag.prescriptions_enter_manually_button).performClick()

    composeTestRule.onNodeWithTag(C.Tag.prescription_form_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_screen).assertDoesNotExist()
    composeTestRule.runOnIdle {
      assertEquals(Screen.PRESCRIPTION_ADD, NavigationActions(navController).currentRoute())
    }

    composeTestRule.onNodeWithTag(C.Tag.prescription_form_back_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_empty).assertIsDisplayed()
    composeTestRule.runOnIdle {
      assertEquals(Screen.PRESCRIPTIONS, NavigationActions(navController).currentRoute())
    }
  }

  /** Refuses the camera in Android's permission dialog, which the scan screen opened. */
  private fun refuseCamera() {
    composeTestRule
        .onNodeWithTag(C.Tag.prescription_scan_notice_accept)
        .performScrollTo()
        .performClick()
    // The scan screen asks once its tip to hold the phone upright is closed
    composeTestRule.onNodeWithTag(C.Tag.prescription_scan_tip_got_it).performClick()
    composeTestRule.waitForIdle()
    val request = shadowOf(activity).lastRequestedPermission
    assertNotNull("the scan screen should have asked for the camera", request)
    composeTestRule.runOnUiThread {
      @Suppress("DEPRECATION")
      activity.onRequestPermissionsResult(
          request!!.requestCode,
          request.requestedPermissions,
          intArrayOf(PackageManager.PERMISSION_DENIED),
      )
    }
    composeTestRule.waitForIdle()
  }

  @Test
  fun prescriptionsScan_opensTheScanScreen_andCloseReturnsToTheList() {
    openPrescriptionsFromOverview(FakeMedicationRepository())

    composeTestRule.onNodeWithTag(C.Tag.prescriptions_scan_button).performClick()

    composeTestRule.onNodeWithTag(C.Tag.prescription_scan_notice).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_screen).assertDoesNotExist()
    composeTestRule.runOnIdle {
      assertEquals(Screen.PRESCRIPTION_SCAN, NavigationActions(navController).currentRoute())
    }

    composeTestRule.onNodeWithTag(C.Tag.prescription_scan_notice_back).performClick()
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.prescription_scan_notice).assertDoesNotExist()
    composeTestRule.runOnIdle {
      assertEquals(Screen.PRESCRIPTIONS, NavigationActions(navController).currentRoute())
    }
  }

  @Test
  fun scanEnterManually_opensTheForm_andCloseReturnsToTheList() {
    openPrescriptionsFromOverview(FakeMedicationRepository())
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_scan_button).performClick()
    refuseCamera()

    composeTestRule.onNodeWithTag(C.Tag.prescription_scan_enter_manually_button).performClick()

    composeTestRule.onNodeWithTag(C.Tag.prescription_form_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.prescription_scan_screen).assertDoesNotExist()
    composeTestRule.runOnIdle {
      assertEquals(Screen.PRESCRIPTION_ADD, NavigationActions(navController).currentRoute())
    }

    // The form replaced the scan screen: leaving it doesn't return to "Camera access is off"
    composeTestRule.onNodeWithTag(C.Tag.prescription_form_back_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.prescription_scan_screen).assertDoesNotExist()
    composeTestRule.runOnIdle {
      assertEquals(Screen.PRESCRIPTIONS, NavigationActions(navController).currentRoute())
    }
  }

  @Test
  fun savingAPrescription_returnsToTheList_whichShowsIt() {
    val medications = FakeMedicationRepository()
    openPrescriptionsFromOverview(medications)
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_enter_manually_button).performClick()

    composeTestRule
        .onNodeWithTag(C.Tag.prescription_form_medication_name_field)
        .performScrollTo()
        .performTextInput("Ondansetron 8 mg")
    composeTestRule.onNodeWithTag(C.Tag.prescription_form_save_button).performClick()

    // The form and the list share the repository: the list shows what was just saved
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.prescription_form_screen).assertDoesNotExist()
    val saved = medications.prescriptionsOf("owner").single()
    composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem(saved.id)).assertIsDisplayed()
    composeTestRule
        .onNode(
            hasText("Ondansetron 8 mg") and
                hasAnyAncestor(hasTestTag(C.Tag.prescriptionsItem(saved.id))),
            useUnmergedTree = true,
        )
        .assertExists()
    composeTestRule.runOnIdle {
      assertEquals(Screen.PRESCRIPTIONS, NavigationActions(navController).currentRoute())
    }

    // Back from the list returns to Overview, not to the form
    Espresso.pressBack()
    assertOnTab(Tab.OVERVIEW, C.Tag.overview_screen)
  }

  @Test
  fun routeAndScreenConstants_haveExpectedValues() {
    assertEquals("auth", Route.AUTH)
    assertEquals("onboarding", Route.ONBOARDING)
    assertEquals("overview", Route.OVERVIEW)
    assertEquals("prescriptions_add", Screen.PRESCRIPTION_ADD)
    assertEquals("prescriptions_scan", Screen.PRESCRIPTION_SCAN)
    assertEquals("symptoms_add", Screen.symptomAdd())
    assertEquals("symptoms_add?picked=FEVER", Screen.symptomAdd(SymptomType.FEVER))
    assertEquals("sign_in", Screen.SIGN_IN)
    assertEquals("onboarding_role", Screen.ONBOARDING_ROLE)
    assertEquals("onboarding_information", Screen.ONBOARDING_INFORMATION)
    assertEquals("overview_home", Screen.OVERVIEW)
  }

  @Test
  fun editProfile_isDistinctDestination_andBackReturnsThroughProfileToOverview() {
    setNavHost(Route.OVERVIEW)
    composeTestRule.onNodeWithTag(OverviewShortcut.PROFILE.testTag).performClick()
    composeTestRule.runOnIdle { NavigationActions(navController).navigateTo(Screen.EDIT_PROFILE) }
    composeTestRule.onNodeWithTag(C.Tag.edit_profile_screen).assertIsDisplayed()
    composeTestRule.runOnIdle {
      assertEquals(Screen.EDIT_PROFILE, navController.currentDestination?.route)
    }
    composeTestRule.onNodeWithTag(C.Tag.edit_profile_back).performClick()
    composeTestRule.onNodeWithTag(C.Tag.profile_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.profile_back).performClick()
    composeTestRule.onNodeWithTag(C.Tag.overview_screen).assertIsDisplayed()
  }

  @Test
  fun eventCard_opensItsDetail_andBackReturnsToTheList() {
    setNavHost(Route.EVENTS)
    val first = FakeEventRepository.sampleEvents(LocalDate.now()).first()

    composeTestRule.onNodeWithTag(C.Tag.eventCard(first.id)).performClick()

    composeTestRule.onNodeWithTag(C.Tag.event_detail_screen).assertIsDisplayed()
    composeTestRule
        .onNodeWithTag(C.Tag.event_detail_event_title)
        .assertIsDisplayed()
        .assertTextEquals(first.title)
    composeTestRule.runOnIdle {
      assertEquals(Screen.EVENT_DETAIL, NavigationActions(navController).currentRoute())
    }

    composeTestRule.onNodeWithTag(C.Tag.event_detail_back).performClick()

    composeTestRule.onNodeWithTag(C.Tag.events_list).assertIsDisplayed()
  }

  /** An event a week after [PlannedDay.today], on a different week of Planning than it opens on. */
  private fun eventNextWeek() =
      FakeEventRepository.sampleEvents(PlannedDay.today)
          .first()
          .copy(startDateTime = PlannedDay.today.plusWeeks(1).atTime(15, 0), endDateTime = null)

  /** A Planning source listing [event], whatever the event repository says about it. */
  private fun planningWith(event: Event) =
      FakePlanningRepository().apply {
        items.value =
            listOf(
                PlanningItem(
                    PlanningSource.Event(event.id),
                    PlanningTiming.Timed(
                        event.startDateTime.atZone(ZoneId.systemDefault()).toInstant()
                    ),
                    event.title,
                )
            )
      }

  /** On Planning, moves to next week, opens [event] from there and returns the day's heading. */
  private fun openEventFromNextWeek(event: Event): String {
    composeTestRule.onNodeWithTag(C.Tag.planning_next).performClick()
    val heading =
        composeTestRule
            .onNodeWithTag(C.Tag.planning_heading)
            .fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.Text]
            .single()
            .text
    composeTestRule.onNodeWithText(event.title).performClick()
    composeTestRule.onNodeWithTag(C.Tag.event_detail_screen).assertIsDisplayed()
    return heading
  }

  private fun assertBackOnPlanning(heading: String) {
    composeTestRule.onNodeWithTag(C.Tag.planning_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.planning_heading).assertTextEquals(heading)
  }

  @Test
  fun planningEvent_opensItsPage_andBackArrowKeepsTheSelectedDay() {
    val event = eventNextWeek()
    setNavHost(
        authRepository = signedInPatient(),
        startRoute = Route.PLANNING,
        planningRepository = planningWith(event),
        eventRepository = FakeEventRepository(listOf(event)),
        clock = PlannedDay.clock,
    )

    val heading = openEventFromNextWeek(event)

    composeTestRule.onNodeWithTag(C.Tag.event_detail_event_title).assertTextEquals(event.title)
    composeTestRule
        .onNodeWithTag(C.Tag.event_detail_location)
        .assertTextContains(
            event.place,
            substring = true,
        )
    composeTestRule.onNodeWithTag(C.Tag.event_detail_date_time).assertExists()
    composeTestRule
        .onNodeWithTag(C.Tag.event_detail_description)
        .assertTextEquals(event.description)

    composeTestRule.onNodeWithTag(C.Tag.event_detail_back).performClick()

    assertBackOnPlanning(heading)
  }

  @Test
  fun planningEvent_systemBackKeepsTheSelectedDay() {
    val event = eventNextWeek()
    setNavHost(
        authRepository = signedInPatient(),
        startRoute = Route.PLANNING,
        planningRepository = planningWith(event),
        eventRepository = FakeEventRepository(listOf(event)),
        clock = PlannedDay.clock,
    )
    val heading = openEventFromNextWeek(event)

    Espresso.pressBack()

    assertBackOnPlanning(heading)
  }

  @Test
  fun planningEvent_tappingBackTwiceStaysOnPlanning() {
    val event = eventNextWeek()
    setNavHost(
        authRepository = signedInPatient(),
        startRoute = Route.OVERVIEW,
        planningRepository = planningWith(event),
        eventRepository = FakeEventRepository(listOf(event)),
        clock = PlannedDay.clock,
    )
    composeTestRule.onNodeWithTag(Tab.PLANNING.testTag).performClick()
    val heading = openEventFromNextWeek(event)

    // Both taps land before the event page has left the screen
    val backClick =
        composeTestRule
            .onNodeWithTag(C.Tag.event_detail_back)
            .fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsActions.OnClick]
            .action!!
    composeTestRule.runOnUiThread {
      backClick()
      backClick()
    }

    assertBackOnPlanning(heading)
  }

  @Test
  fun planningEvent_thatNoLongerExists_explainsAndGoesBackToPlanning() {
    val event = eventNextWeek()
    setNavHost(
        authRepository = signedInPatient(),
        startRoute = Route.PLANNING,
        planningRepository = planningWith(event),
        eventRepository = FakeEventRepository(emptyList()),
        clock = PlannedDay.clock,
    )
    val heading = openEventFromNextWeek(event)

    composeTestRule.onNodeWithTag(C.Tag.event_detail_not_found).assertIsDisplayed()
    composeTestRule
        .onNodeWithText(context.getString(R.string.event_detail_not_found))
        .assertIsDisplayed()

    composeTestRule.onNodeWithTag(C.Tag.event_detail_go_back).performClick()

    assertBackOnPlanning(heading)
  }

  @Test
  fun caregiver_opensAPlanningEvent_withoutRegistrationActions() {
    val (auth, invites, circles) =
        followingCaregiver("p-anne" to "Anne", shared = setOf(CarePermission.PLANNING))
    val registrations = EventRegistrationRepositoryProvider.repository
    EventRegistrationRepositoryProvider.repository = FakeEventRegistrationRepository()
    try {
      val event = eventNextWeek()
      setNavHost(
          Route.WHOSE_CARE,
          planningRepository = planningWith(event),
          careCircleRepository = circles,
          careCircleInviteRepository = invites,
          authRepository = auth,
          eventRepository = FakeEventRepository(listOf(event)),
          clock = PlannedDay.clock,
      )
      composeTestRule.waitUntil(timeoutMillis = 5_000) {
        composeTestRule
            .onAllNodesWithTag(C.Tag.overview_whose_care)
            .fetchSemanticsNodes()
            .isNotEmpty()
      }
      openThePatientsPlanning()

      openEventFromNextWeek(event)

      composeTestRule.onNodeWithTag(C.Tag.event_detail_event_title).assertTextEquals(event.title)
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag(C.Tag.event_detail_confirm).assertDoesNotExist()
    } finally {
      EventRegistrationRepositoryProvider.repository = registrations
    }
  }

  /**
   * The event page reads the same clock as Planning: an event that started this morning can't be
   * confirmed anymore, whatever the real date.
   */
  @Test
  fun planningEvent_thatStartedThisMorning_closesItsRegistration() {
    val registrations = EventRegistrationRepositoryProvider.repository
    EventRegistrationRepositoryProvider.repository = FakeEventRegistrationRepository()
    try {
      val event =
          FakeEventRepository.sampleEvents(PlannedDay.today)
              .first()
              .copy(startDateTime = PlannedDay.today.atTime(9, 0), endDateTime = null)
      setNavHost(
          authRepository = signedInPatient(),
          startRoute = Route.PLANNING,
          planningRepository = planningWith(event),
          eventRepository = FakeEventRepository(listOf(event)),
          clock = PlannedDay.clock,
      )

      composeTestRule.onNodeWithText(event.title).performClick()

      composeTestRule.waitUntil(timeoutMillis = 5_000) {
        composeTestRule
            .onAllNodesWithTag(C.Tag.event_detail_registration_closed)
            .fetchSemanticsNodes()
            .isNotEmpty()
      }
      composeTestRule.onNodeWithTag(C.Tag.event_detail_confirm).assertIsNotEnabled()
    } finally {
      EventRegistrationRepositoryProvider.repository = registrations
    }
  }

  /**
   * Verifies the default Planning source reads the appointment, auth, event and registration
   * providers: it shows the appointments and only the events the patient confirmed.
   */
  @Test
  fun defaultPlanningSourceShowsAppointmentsAndConfirmedEvents() {
    val auth = FakeAuthRepository()
    runTest { auth.signInWithGoogle("planning-owner") }
    val appointments = FakeAppointmentRepository()
    appointments.seed(
        auth.currentUser!!.uid,
        Appointment(
            id = "saved",
            title = "Saved consultation",
            scheduledAt = PlannedDay.today.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant(),
            type = AppointmentType.CONSULTATION,
        ),
    )
    AppointmentRepositoryProvider.repository = appointments
    // Two events later today: the patient confirmed only the first one
    val today = PlannedDay.today
    val (confirmed, other) =
        FakeEventRepository.sampleEvents(today).take(2).map {
          it.copy(startDateTime = today.atTime(15, 0))
        }
    val registrations = EventRegistrationRepositoryProvider.repository
    EventRegistrationRepositoryProvider.repository =
        FakeEventRegistrationRepository().apply { confirm(auth.currentUser!!.uid, confirmed.id) }
    try {
      // The planning provider keeps its default, so the entries can only come through it
      setNavHost(
          Route.PLANNING,
          planningRepository = appPlanningRepository,
          authRepository = auth,
          eventRepository = FakeEventRepository(listOf(confirmed, other)),
          clock = PlannedDay.clock,
      )
      composeTestRule.onNodeWithText("Saved consultation").assertIsDisplayed()
      composeTestRule.onNodeWithText(confirmed.title).assertIsDisplayed()
      composeTestRule.onNodeWithText(other.title).assertDoesNotExist()
      composeTestRule.onNodeWithTag(C.Tag.planning_add).assertIsDisplayed()
    } finally {
      EventRegistrationRepositoryProvider.repository = registrations
    }
  }

  /** Events are optional: if the confirmations can't be read, Planning still shows appointments. */
  @Test
  fun failingEventConfirmations_keepTheAppointments_withoutAnError() {
    val auth = FakeAuthRepository()
    runTest { auth.signInWithGoogle("planning-owner") }
    val appointments = FakeAppointmentRepository()
    appointments.seed(
        auth.currentUser!!.uid,
        Appointment(
            id = "saved",
            title = "Saved consultation",
            scheduledAt = PlannedDay.today.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant(),
            type = AppointmentType.CONSULTATION,
        ),
    )
    AppointmentRepositoryProvider.repository = appointments
    val registrations = EventRegistrationRepositoryProvider.repository
    EventRegistrationRepositoryProvider.repository =
        FakeEventRegistrationRepository().apply {
          observeError = IllegalStateException("Confirmations couldn't be read")
        }
    try {
      setNavHost(
          Route.PLANNING,
          planningRepository = appPlanningRepository,
          authRepository = auth,
          clock = PlannedDay.clock,
      )
      composeTestRule.onNodeWithText("Saved consultation").assertIsDisplayed()
      composeTestRule.onNodeWithTag(C.Tag.planning_error).assertDoesNotExist()
    } finally {
      EventRegistrationRepositoryProvider.repository = registrations
    }
  }

  @Test
  fun rejectedWrite_showsTheSnackbarAboveTheBottomBar() {
    val appRejectedWrites = RejectedWritesProvider.rejectedWrites
    val rejectedWrites = RejectedWrites()
    RejectedWritesProvider.rejectedWrites = rejectedWrites
    try {
      setNavHost(Route.OVERVIEW)
      val message = context.getString(R.string.rejected_write_message)
      composeTestRule.onNodeWithText(message).assertDoesNotExist()

      rejectedWrites.report()

      composeTestRule.onNodeWithText(message).assertIsDisplayed()
      // The tabs stay visible and usable under the message
      val snackbar = composeTestRule.onNodeWithText(message).getUnclippedBoundsInRoot()
      val bottomBar =
          composeTestRule.onNodeWithTag(C.Tag.bottom_navigation_bar).getUnclippedBoundsInRoot()
      assertTrue(snackbar.bottom <= bottomBar.top)
    } finally {
      RejectedWritesProvider.rejectedWrites = appRejectedWrites
    }
  }
}
