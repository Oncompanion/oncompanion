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

  /** The node with this test [tag]. */
  private fun tag(tag: String) = composeTestRule.onNodeWithTag(tag)

  /** Asserts the node with this test [tag] is displayed. */
  private fun shown(tag: String) = tag(tag).assertIsDisplayed()

  /** Asserts no node has this test [tag]. */
  private fun gone(tag: String) = tag(tag).assertDoesNotExist()

  /** Clicks the node with this test [tag]. */
  private fun tap(tag: String) = tag(tag).performClick()

  /** Asserts the NavHost is on [screen], once the UI is idle. */
  private fun assertRoute(screen: String) = composeTestRule.runOnIdle {
    assertEquals(screen, NavigationActions(navController).currentRoute())
  }

  /** Scrolls to the node with this test [tag], then clicks it. */
  private fun scrollTap(tag: String) = tag(tag).performScrollTo().performClick()

  /** Goes back through the NavHost's own controller, once the UI is idle. */
  private fun goBack() = composeTestRule.runOnIdle { NavigationActions(navController).goBack() }

  /** An auth fake already signed in as [uid]. */
  private fun signedInAs(uid: String) =
      FakeAuthRepository(onSignIn = { AuthUser(uid = uid) }).also {
        runBlocking { it.signInWithGoogle("token") }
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
      caregiver: Caregiver? = null,
  ) {
    PlanningRepositoryProvider.repository = planningRepository
    // The Overview and Planning read the user's role: a test that sets no profiles gets a patient,
    // or a caregiver for the "caregiver" account
    if (UserProfileRepositoryProvider.repository === appUserProfileRepository) {
      UserProfileRepositoryProvider.repository = rolesByUid()
    }
    CareCircleRepositoryProvider.repository = caregiver?.circles ?: careCircleRepository
    CareCircleInviteRepositoryProvider.repository = caregiver?.invites ?: careCircleInviteRepository
    EventRepositoryProvider.repository = eventRepository
    AuthRepositoryProvider.repository = caregiver?.auth ?: authRepository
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
        tap(C.Tag.whoseCarePatient("p-anne"))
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
          context.getString(R.string.event_detail_registration_confirmed_by_patient, "Paul")
      waitForText(registered)
      composeTestRule.onNodeWithText(registered).assertIsDisplayed()
      composeTestRule.runOnIdle {
        assertEquals(Screen.EVENT_DETAIL, navController.currentDestination?.route)
        assertTrue(consumed)
        NavigationActions(navController).goBack()
      }
      waitForTag(C.Tag.caregiver_overview_screen)
      tag(C.Tag.caregiver_overview_day_title)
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
        caregiver =
            followingCaregiver(
                "p-anne" to "Anne",
                "p-paul" to "Paul",
                shared = setOf(CarePermission.PLANNING),
            ),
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
      tap(C.Tag.whoseCarePatient("p-anne"))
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
    waitForText("Paul consultation")
    composeTestRule.runOnIdle {
      assertEquals(Screen.APPOINTMENT_DETAIL, navController.currentDestination?.route)
      assertTrue(consumed)
      NavigationActions(navController).goBack()
    }
    waitForTag(C.Tag.caregiver_overview_screen)
    tag(C.Tag.caregiver_overview_day_title)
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
        caregiver =
            followingCaregiver(
                "p-anne" to "Anne",
                "p-paul" to "Paul",
                shared = setOf(CarePermission.PRESCRIPTIONS),
            ),
        medicationRepository =
            FakeMedicationRepository().apply {
              seed("p-paul", rx("Ondansetron"))
              seed("p-anne", rx("Dexamethasone"))
            },
        onReminderHandled = { !consumed.also { consumed = true } },
    )
    if (anotherPatientOpen) {
      waitForTag(C.Tag.whoseCarePatient("p-anne"))
      tap(C.Tag.whoseCarePatient("p-anne"))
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
    waitForText("Ondansetron")
    // The detail's title and its medication list both name it
    composeTestRule.onAllNodesWithText("Ondansetron").onFirst().assertIsDisplayed()
    composeTestRule.onNodeWithText("Dexamethasone").assertDoesNotExist()
    composeTestRule.runOnIdle {
      assertEquals(Screen.PRESCRIPTION_DETAIL, navController.currentDestination?.route)
      assertTrue(consumed)
      NavigationActions(navController).goBack()
    }
    waitForTag(C.Tag.caregiver_overview_screen)
    tag(C.Tag.caregiver_overview_day_title)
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
    shown(C.Tag.prescription_detail_content)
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
    assertRoute(Screen.OVERVIEW)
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
    shown(C.Tag.sign_in_screen)
    composeTestRule.onNodeWithText(context.getString(R.string.sign_in_welcome)).assertIsDisplayed()
    shown(C.Tag.google_sign_in_button)
    gone(C.Tag.sign_in_loading)
    assertRoute(Screen.SIGN_IN)
  }

  @Test
  fun authStartRoute_displaysSignInScreen() {
    setNavHost(Route.AUTH)
    shown(C.Tag.sign_in_screen)
    assertRoute(Screen.SIGN_IN)
  }

  @Test
  fun onboardingStartRoute_displaysOnboardingRoleScreen() {
    setNavHost(Route.ONBOARDING)
    shown(C.Tag.onboarding_role_screen)
    composeTestRule
        .onNodeWithText(context.getString(R.string.onboarding_role_title))
        .assertIsDisplayed()
    gone(C.Tag.sign_in_screen)
    assertRoute(Screen.ONBOARDING_ROLE)
  }

  @Test
  fun theCircleButton_opensYourCircle_whoseManageOpensTheCareCircle_andBackReturnsToTheOverview() {
    val auth = signedInAs("patient")
    val circle = FakeCareCircleRepository()
    circle.setMembers("patient", listOf(CareCircleMember("marc", "Marc")))
    setNavHost(Route.OVERVIEW, authRepository = auth, careCircleRepository = circle)

    tap(C.Tag.circle_button)
    shown(C.Tag.circle_sheet)
    tap(C.Tag.circle_sheet_manage)
    shown(C.Tag.care_circle_screen)
    assertRoute(Screen.CARE_CIRCLE)

    // Back returns to the Overview, the sheet closed behind the page it opened
    composeTestRule.runOnIdle { navController.popBackStack() }
    shown(C.Tag.overview_screen)
    gone(C.Tag.circle_sheet)
  }

  @Test
  fun overviewStartRoute_displaysOverviewScreen() {
    setNavHost(Route.OVERVIEW)
    shown(C.Tag.overview_screen)
    // The default ViewModel works without Firebase: a greeting and the empty day
    shown(C.Tag.overview_greeting)
    shown(C.Tag.overview_nothing_planned)
    gone(C.Tag.sign_in_screen)
    assertRoute(Screen.OVERVIEW)
  }

  @Test
  fun onboardingRoleScreen_patientIsSelectedByDefault_andCaregiverCanBeChosen() {
    setNavHost(Route.ONBOARDING)
    tag(C.Tag.onboarding_role_patient).assertIsSelected()
    tag(C.Tag.onboarding_role_caregiver).assertIsEnabled()
    tag(C.Tag.onboarding_continue_button).assertIsEnabled()
  }

  @Test
  fun onboardingAsCaregiver_informationScreenHasNoCancerType() {
    setNavHost(Route.ONBOARDING)
    scrollTap(C.Tag.onboarding_role_caregiver)
    scrollTap(C.Tag.onboarding_continue_button)

    shown(C.Tag.onboarding_information_screen)
    tag(C.Tag.onboarding_first_name_field).assertExists()
    gone(C.Tag.cancer_type_field)

    // Going back keeps the choice, and picking patient brings the cancer type back
    goBack()
    tag(C.Tag.onboarding_role_caregiver).assertIsSelected()
    scrollTap(C.Tag.onboarding_role_patient)
    scrollTap(C.Tag.onboarding_continue_button)
    tag(C.Tag.cancer_type_field).assertExists()
  }

  @Test
  fun caregiverOnboarding_offersTheTour_thenSkipJoinsACircle_whichBackCantLeave() {
    val profiles = onboardUntilTheTour("caregiver", Role.CAREGIVER)
    assertTourStep(1, 8)
    composeTestRule.runOnIdle {
      assertEquals(Role.CAREGIVER, profiles.profiles["caregiver"]?.role)
      assertEquals(Screen.TOUR, NavigationActions(navController).currentRoute())
    }

    tap(C.Tag.tour_skip)

    waitForTag(C.Tag.join_circle_screen)
    // Onboarding and its tour are done: Back returns to neither
    composeTestRule.runOnIdle {
      assertNull(navController.previousBackStackEntry)
      NavigationActions(navController).goBack()
    }
    shown(C.Tag.join_circle_screen)
    gone(C.Tag.tour_overlay)
  }

  @Test
  fun patientOnboarding_offersTheTour_thenFinishingItOpensTheOverview() {
    onboardUntilTheTour("patient", Role.PATIENT)
    assertTourStep(1, 10)

    repeat(10) { tap(C.Tag.tour_next) }

    waitForTag(C.Tag.overview_screen)
    gone(C.Tag.tour_overlay)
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
    repeat(2) { tap(C.Tag.tour_next) }
    assertTourStep(3, 10)

    restoration.emulateSavedInstanceStateRestore()

    assertTourStep(3, 10)
    tap(C.Tag.tour_skip)
    waitForTag(C.Tag.overview_screen)
    gone(C.Tag.tour_overlay)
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

    tap(C.Tag.tour_skip)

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
    val auth = signedInAs(uid)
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
      scrollTap(C.Tag.onboarding_role_caregiver)
    }
    scrollTap(C.Tag.onboarding_continue_button)
    tag(C.Tag.onboarding_first_name_field).performTextInput("Sam")
    scrollTap(C.Tag.onboarding_save_button)
    waitForTag(C.Tag.tour_overlay)
    return profiles
  }

  /** The tour shows its step [step] of [count]. */
  private fun assertTourStep(step: Int, count: Int) =
      tag(C.Tag.tour_progress)
          .assertTextEquals(context.getString(R.string.tour_progress, step, count))

  @Test
  fun joinACareCircle_withAValidCode_joinsThenOpensTheirCare() {
    val auth = signedInAs("caregiver")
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

    tag(C.Tag.join_circle_code_field).performTextInput("abcde-fghjk")
    scrollTap(C.Tag.join_circle_join_button)
    waitForTag(C.Tag.join_circle_joined)
    scrollTap(C.Tag.join_circle_continue)

    // "Whose care?" chooses Marie by itself, the only patient, and opens her Overview
    waitForTag(C.Tag.caregiver_overview_screen)
    tag(C.Tag.caregiver_overview_day_title)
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

  /** The fakes behind a signed-in caregiver: give them to [setNavHost] as its `caregiver`. */
  private data class Caregiver(
      val auth: FakeAuthRepository,
      val invites: FakeCareCircleInviteRepository,
      val circles: FakeCareCircleRepository,
  )

  /**
   * A signed-in caregiver following [patients] (uid to first name), for "Whose care?", who sees the
   * [shared] sections of each.
   */
  private fun followingCaregiver(
      vararg patients: Pair<String, String>,
      shared: Set<CarePermission> = emptySet(),
      canAdd: Set<CarePermission> = emptySet(),
      canEditAndDelete: Set<CarePermission> = emptySet(),
  ): Caregiver {
    val auth = signedInAs("caregiver")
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
    return Caregiver(auth, invites, circles)
  }

  @Test
  fun whoseCare_withSeveralPatients_listsThem_andChoosingOneOpensTheirOverview() {
    setNavHost(
        Route.WHOSE_CARE,
        caregiver = followingCaregiver("p-anne" to "Anne", "p-paul" to "Paul"),
    )
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule
          .onAllNodesWithTag(C.Tag.whoseCarePatient("p-paul"))
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
    // The first screen: no back arrow
    gone(C.Tag.whose_care_back)

    tap(C.Tag.whoseCarePatient("p-paul"))
    tag(C.Tag.caregiver_overview_day_title)
        .assertTextContains(context.getString(R.string.caregiver_overview_day, "Paul"))
    // Ready on the Overview before its sheet opens, so the list is confirmed by then
    composeTestRule.runOnIdle { assertTrue(overviewHasWhoseCare()) }
  }

  @Test
  fun patientsOverview_neverListensForWhoseCare() {
    setNavHost(Route.OVERVIEW)
    shown(C.Tag.overview_screen)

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
    val caregiver =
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
        caregiver = caregiver,
        restoration = restoration,
    )
    waitForTag(C.Tag.caregiver_overview_day_title)
    return caregiver.circles
  }

  /**
   * The caregiver's tabs, in the bar or the rail: Overview selected, Events, and no Planning nor
   * Prescriptions.
   */
  private fun assertCaregiverBarOnOverview() {
    tag(Tab.OVERVIEW.testTag).assertIsSelected()
    tag(Tab.EVENTS.testTag).assertIsNotSelected()
    listOf(Tab.PLANNING, Tab.PRESCRIPTIONS).forEach { gone(it.testTag) }
  }

  @Test
  fun caregiverMode_annesPlanning_isAPageOfHerDay_thatEachWayBackLeaves() {
    onAnnesDay()
    val leaves =
        listOf<() -> Unit>(
            { tap(C.Tag.planning_back) },
            { Espresso.pressBack() },
            { tap(Tab.OVERVIEW.testTag) },
        )
    for (leave in leaves) {
      openThePatientsPlanning()
      composeTestRule
          .onNodeWithText(context.getString(R.string.planning_title_for, "Anne"))
          .assertIsDisplayed()
      assertCaregiverBarOnOverview()

      leave()

      waitForTag(C.Tag.caregiver_overview_day_title)
      gone(C.Tag.planning_screen)
      assertRoute(Screen.OVERVIEW)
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
    scrollTap(page.link)
    waitForTag(page.page)
  }

  private fun assertBackOnAnnesDay(page: AnnesPage) {
    waitForTag(C.Tag.caregiver_overview_day_title)
    // Still Anne's day: the tabs never switch the patient chosen
    tag(C.Tag.caregiver_overview_day_title)
        .assertTextEquals(context.getString(R.string.caregiver_overview_day, "Anne"))
    gone(page.page)
    assertRoute(Screen.OVERVIEW)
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
      tag(shown).assertExists()
      gone(hidden)
    }
    onAnnesDay()
    for (page in annesPages()) {
      openAnnes(page)
      page.title?.let { composeTestRule.onNodeWithText(it).assertIsDisplayed() }
      assertNavigation()
      assertCaregiverBarOnOverview()

      // The Overview tab brings back Anne's day
      tap(Tab.OVERVIEW.testTag)
      assertBackOnAnnesDay(page)

      // From the page, the Events tab opens Events as from the day...
      openAnnes(page)
      tap(Tab.EVENTS.testTag)
      waitForTag(C.Tag.events_screen)
      assertNavigation()
      tag(Tab.EVENTS.testTag).assertIsSelected()
      // ...and the Overview tab from Events is Anne's day, not the page left for Events
      tap(Tab.OVERVIEW.testTag)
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
    gone(C.Tag.planning_screen)
    composeTestRule.runOnIdle { assertNull(navController.previousBackStackEntry) }
  }

  /** Opens the patient's planning from their day: Next up's "Planning ›", or the empty day card. */
  private fun openThePatientsPlanning() {
    val links = listOf(C.Tag.overview_next_up_planning_link, C.Tag.overview_nothing_planned)
    fun shown() = links.filter {
      composeTestRule.onAllNodesWithTag(it).fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.waitUntil(timeoutMillis = 5_000) { shown().isNotEmpty() }
    tag(shown().first()).performScrollTo().performClick()
    waitForTag(C.Tag.planning_screen)
  }

  /** Waits until a node with [tag] is on screen. */
  private fun waitForTag(tag: String) =
      composeTestRule.waitUntil(timeoutMillis = 5_000) {
        composeTestRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
      }

  /** Waits until some node shows this [text], or text containing it with [substring]. */
  private fun waitForText(text: String, substring: Boolean = false) =
      composeTestRule.waitUntil(timeoutMillis = 5_000) {
        composeTestRule.onAllNodesWithText(text, substring).fetchSemanticsNodes().isNotEmpty()
      }

  @Test
  fun accountCheck_retry_startsWhereTheProfileSays() {
    val auth = signedInAs("newcomer")
    setNavHost(Route.ACCOUNT_CHECK, authRepository = auth)
    waitForTag(C.Tag.account_check_retry)

    // Read this time: no profile yet, so the newcomer starts onboarding
    tap(C.Tag.account_check_retry)

    waitForTag(C.Tag.onboarding_role_screen)
    gone(C.Tag.account_check_screen)
    // Back can't return to the account check
    composeTestRule.runOnIdle { assertNull(navController.previousBackStackEntry) }
  }

  @Test
  fun caregiverMode_removedByTheOnlyPatient_goesBackToJoiningACircle() {
    val caregiver = followingCaregiver("p-anne" to "Anne")
    setNavHost(
        Route.WHOSE_CARE,
        caregiver = caregiver,
    )
    waitForTag(C.Tag.overview_whose_care)

    // Anne removes the caregiver while they look at her Overview
    caregiver.circles.setMembers("p-anne", emptyList())

    waitForTag(C.Tag.join_circle_screen)
    gone(C.Tag.overview_screen)
    composeTestRule.onNodeWithText(removedMessage("Anne")).assertIsDisplayed()
    composeTestRule.runOnIdle { assertNull(navController.previousBackStackEntry) }
  }

  @Test
  fun caregiverMode_notificationsSettings_showOneGroupPerFollowedPatient() {
    val caregiver = followingCaregiver("p-anne" to "Anne", shared = setOf(CarePermission.PLANNING))
    val preferences = FakeNotificationPreferencesRepository()
    preferences.join("caregiver", "p-anne")
    NotificationPreferencesRepositoryProvider.repository = preferences
    setNavHost(
        Route.WHOSE_CARE,
        caregiver = caregiver,
    )
    waitForTag(C.Tag.overview_whose_care)
    composeTestRule.runOnUiThread { navController.navigate(Route.SETTINGS) }
    waitForTag(C.Tag.settings_notifications)
    scrollTap(C.Tag.settings_notifications)

    val appointments =
        C.Tag.notificationSettingsSwitch("p-anne_${NotificationCategory.APPOINTMENTS.name}")
    waitForTag(appointments)
    scrollTap(appointments)
    composeTestRule.runOnIdle {
      assertEquals(
          NotificationPreferences(appointments = false),
          preferences.followed.value["caregiver"]?.get("p-anne"),
      )
    }
    // Back, then opened again: the choice is read back, not kept by the screen
    composeTestRule.runOnUiThread { navController.popBackStack() }
    waitForTag(C.Tag.settings_notifications)
    scrollTap(C.Tag.settings_notifications)
    waitForTag(appointments)
    tag(appointments).performScrollTo().assertIsOff()
    // Anne doesn't share her prescriptions: no switch for the caregiver's own reminders either
    gone(C.Tag.notificationSettingsSwitch(NotificationCategory.MEDICATIONS.name))
  }

  private fun removedMessage(firstName: String) =
      ApplicationProvider.getApplicationContext<Context>()
          .getString(R.string.removed_from_circle, firstName)

  @Test
  fun caregiverMode_removedByOneOfTwoPatients_listsTheOtherOne_thenTheLastOneToo() {
    // Two patients with the same first name: the second removal must be noticed all the same
    val caregiver = followingCaregiver("p-anne" to "Anne", "p-anne-b" to "Anne")
    setNavHost(
        Route.WHOSE_CARE,
        caregiver = caregiver,
    )
    waitForTag(C.Tag.whoseCarePatient("p-anne"))
    tap(C.Tag.whoseCarePatient("p-anne"))
    waitForTag(C.Tag.overview_whose_care)

    caregiver.circles.setMembers("p-anne", emptyList())

    // Back to "Whose care?", where only the other one is left, without choosing for the caregiver
    waitForTag(C.Tag.whoseCarePatient("p-anne-b"))
    shown(C.Tag.whose_care_screen)
    gone(C.Tag.whoseCarePatient("p-anne"))
    composeTestRule.onNodeWithText(removedMessage("Anne")).assertIsDisplayed()
    composeTestRule.runOnIdle { assertNull(navController.previousBackStackEntry) }

    // The last one removes them too: straight to joining a circle
    tap(C.Tag.whoseCarePatient("p-anne-b"))
    waitForTag(C.Tag.overview_whose_care)
    caregiver.circles.setMembers("p-anne-b", emptyList())

    waitForTag(C.Tag.join_circle_screen)
    composeTestRule.onNodeWithText(removedMessage("Anne")).assertIsDisplayed()
    composeTestRule.runOnIdle { assertNull(navController.previousBackStackEntry) }
  }

  /** Follows Anne and Paul, opens Anne's care, then Anne removes the caregiver. */
  private fun removedByAnneWhileFollowingPaul(restoration: StateRestorationTester? = null) {
    val caregiver = followingCaregiver("p-anne" to "Anne", "p-paul" to "Paul")
    setNavHost(
        Route.WHOSE_CARE,
        caregiver = caregiver,
        restoration = restoration,
    )
    waitForTag(C.Tag.whoseCarePatient("p-anne"))
    tap(C.Tag.whoseCarePatient("p-anne"))
    waitForTag(C.Tag.overview_whose_care)
    caregiver.circles.setMembers("p-anne", emptyList())
    waitForTag(C.Tag.whoseCarePatient("p-paul"))
    composeTestRule.onNodeWithText(removedMessage("Anne")).assertIsDisplayed()
  }

  @Test
  fun caregiverMode_removalMessage_choosingAnotherPatient_doesNotBringItBackLater() {
    removedByAnneWhileFollowingPaul()

    // Paul is chosen while the message still shows, so it never finished
    tap(C.Tag.whoseCarePatient("p-paul"))
    waitForTag(C.Tag.overview_whose_care)
    tap(C.Tag.overview_whose_care)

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
    val caregiver =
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
        caregiver = caregiver,
    )
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule
          .onAllNodesWithTag(C.Tag.whoseCarePatient("p-paul"))
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
    tap(C.Tag.whoseCarePatient("p-paul"))
    waitForText("Paul's scan")

    // The header's "Whose care?" opens the list again, to choose Anne instead
    tap(C.Tag.overview_whose_care)
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule
          .onAllNodesWithTag(C.Tag.whoseCarePatient("p-anne"))
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
    tap(C.Tag.whoseCarePatient("p-anne"))
    tag(C.Tag.caregiver_overview_day_title)
        .assertTextContains(context.getString(R.string.caregiver_overview_day, "Anne"))
    waitForText("Anne's chemotherapy")
    composeTestRule.onNodeWithText("Paul's scan").assertDoesNotExist()
    gone(C.Tag.overview_shortcuts)

    // Without the patient's permission, a caregiver can't add appointments
    openThePatientsPlanning()
    gone(C.Tag.planning_add)
  }

  @Test
  fun caregiverMode_whoseCare_followSomeoneNew_opensJoin_andBackReturnsToTheOverview() {
    val caregiver = followingCaregiver("p-anne" to "Anne")
    setNavHost(
        Route.WHOSE_CARE,
        caregiver = caregiver,
    )
    waitForTag(C.Tag.overview_whose_care)

    tap(C.Tag.overview_whose_care)
    waitForTag(C.Tag.whose_care_follow_new)
    scrollTap(C.Tag.whose_care_follow_new)
    waitForTag(C.Tag.join_circle_screen)

    scrollTap(C.Tag.join_circle_back)

    // Back on Anne's day, the sheet closed rather than opened again over it
    waitForTag(C.Tag.overview_whose_care)
    gone(C.Tag.whose_care_sheet)
    tag(C.Tag.caregiver_overview_day_title)
        .assertTextContains(context.getString(R.string.caregiver_overview_day, "Anne"))
  }

  /** Anne's Overview, for a caregiver she lets add to every section of her day. */
  private fun showAnneWhoLetsTheCaregiverHelp() {
    val all = setOf(CarePermission.PLANNING, CarePermission.PRESCRIPTIONS, CarePermission.SYMPTOMS)
    setNavHost(
        Route.WHOSE_CARE,
        caregiver = followingCaregiver("p-anne" to "Anne", shared = all, canAdd = all),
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
    tap(C.Tag.caregiver_overview_help)
    waitForTag(C.Tag.caregiverHelpAction(action.name))
    tap(C.Tag.caregiverHelpAction(action.name))
    if (action == HelpAction.ADD_PRESCRIPTION) {
      scrollTap(prescription)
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
        gone(C.Tag.prescription_scan_screen)
        scrollTap(C.Tag.prescription_scan_notice_back)
      } else {
        Espresso.pressBack()
      }

      waitForTag(C.Tag.caregiver_overview_help)
      gone(C.Tag.caregiver_help_sheet)
      tag(C.Tag.caregiver_overview_day_title)
          .assertTextContains(context.getString(R.string.caregiver_overview_day, "Anne"))
    }
  }

  @Test
  fun caregiverMode_helpAddsAPrescription_typedIn_andClosingTheFormReturnsToTheOverview() {
    showAnneWhoLetsTheCaregiverHelp()
    helpAnne(HelpAction.ADD_PRESCRIPTION, C.Tag.prescriptions_enter_manually_button)
    waitForTag(C.Tag.prescription_form_screen)

    // The form for Anne, straight from the sheet
    shown(C.Tag.prescription_form_screen)
    assertTrue(
        composeTestRule
            .onAllNodesWithText("Anne", substring = true)
            .fetchSemanticsNodes()
            .isNotEmpty()
    )
    assertRoute(Screen.PRESCRIPTION_ADD)
    tap(C.Tag.prescription_form_back_button)
    waitForTag(C.Tag.caregiver_overview_screen)
    gone(C.Tag.prescription_scan_screen)
  }

  @Test
  fun caregiverMode_showsThePatientsSharedPlanning_neverTheCaregiversOwn() {
    val caregiver = followingCaregiver("p-anne" to "Anne", shared = setOf(CarePermission.PLANNING))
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
        caregiver = caregiver,
    )
    waitForText("Anne's chemotherapy")
    openThePatientsPlanning()

    composeTestRule.runOnIdle {
      // The Overview and Planning only read Anne's planning, never the caregiver's
      assertTrue(planning.owners.isNotEmpty())
      assertTrue(planning.owners.all { it == "p-anne" })
    }
  }

  @Test
  fun caregiverMode_symptomsShared_opensThePatientsJournal_readOnly() {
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
        caregiver = followingCaregiver("p-anne" to "Anne", shared = setOf(CarePermission.SYMPTOMS)),
        symptomRepository = symptoms,
    )
    waitForTag(C.Tag.caregiver_overview_full_journal)

    // The journal card on Anne's day opens her journal
    scrollTap(C.Tag.caregiver_overview_full_journal)

    waitForText("Anne felt tired", substring = true)
    gone(C.Tag.symptom_journal_add)
    // The summary is the patient's to show their doctor
    gone(C.Tag.symptom_journal_summary)
  }

  @Test
  fun caregiverMode_allowedToAdd_logsTheSymptomInThePatientsJournal() {
    val symptomsOnly = setOf(CarePermission.SYMPTOMS)
    val caregiver =
        followingCaregiver("p-anne" to "Anne", shared = symptomsOnly, canAdd = symptomsOnly)
    val symptoms = FakeSymptomRepository()
    setNavHost(
        Route.WHOSE_CARE,
        caregiver = caregiver,
        symptomRepository = symptoms,
    )
    waitForTag(C.Tag.caregiver_overview_full_journal)
    // The journal card on Anne's day opens her journal
    scrollTap(C.Tag.caregiver_overview_full_journal)
    waitForTag(C.Tag.symptom_journal_add)

    tap(C.Tag.symptom_journal_add)
    // The form says whose journal the symptom goes in
    composeTestRule
        .onNodeWithText(context.getString(R.string.symptom_add_title_for, "Anne"))
        .assertIsDisplayed()
    scrollTap(C.Tag.symptomAddType(SymptomType.FATIGUE.name))
    tap(C.Tag.symptom_add_save)

    // Back on Anne's journal: the symptom is hers, signed by the caregiver, and not in their own
    shown(C.Tag.symptoms_screen)
    composeTestRule.runOnIdle {
      assertEquals("caregiver", symptoms.symptoms("p-anne").single().addedBy)
      assertTrue(symptoms.symptoms("caregiver").isEmpty())
    }
  }

  @Test
  fun caregiverMode_allowedToAdd_addsTheAppointmentToThePatientsPlanning() {
    val planningOnly = setOf(CarePermission.PLANNING)
    val caregiver =
        followingCaregiver("p-anne" to "Anne", shared = planningOnly, canAdd = planningOnly)
    val appointments = FakeAppointmentRepository()
    AppointmentRepositoryProvider.repository = appointments
    setNavHost(
        Route.WHOSE_CARE,
        caregiver = caregiver,
    )
    openThePatientsPlanning()
    waitForTag(C.Tag.planning_add)

    tap(C.Tag.planning_add)
    // The form says whose planning the appointment goes in
    composeTestRule
        .onNodeWithText(context.getString(R.string.appointment_add_for, "Anne"))
        .assertIsDisplayed()
    tag(C.Tag.appointment_title).performTextInput("Oncology check-up")
    tap(C.Tag.appointment_time)
    tap(C.Tag.appointment_confirm)
    tap(C.Tag.appointment_save)

    // Back on Anne's planning: the appointment is hers, signed by the caregiver
    waitForTag(C.Tag.planning_screen)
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
    val caregiver =
        followingCaregiver(
            "p-anne" to "Anne",
            shared = prescriptionsOnly,
            canAdd = prescriptionsOnly,
        )
    val medications = FakeMedicationRepository()
    setNavHost(
        Route.WHOSE_CARE,
        caregiver = caregiver,
        medicationRepository = medications,
    )
    waitForTag(C.Tag.caregiver_overview_prescriptions_link)
    // A caregiver's bar has no Prescriptions tab: the patient's list opens from the medications
    // card, there even on a day without any
    tag(Tab.OVERVIEW.testTag).assertIsSelected()
    gone(Tab.PRESCRIPTIONS.testTag)
    scrollTap(C.Tag.caregiver_overview_prescriptions_link)
    waitForTag(C.Tag.prescriptions_enter_manually_button)
    // A page of Anne's day: a back arrow, under the caregiver's Overview tab
    shown(C.Tag.prescriptions_back_button)
    assertCaregiverBarOnOverview()

    tap(C.Tag.prescriptions_enter_manually_button)
    // The form says whose prescriptions it goes to
    composeTestRule
        .onNodeWithText(context.getString(R.string.prescription_form_add_title_for, "Anne"))
        .assertIsDisplayed()
    tag(C.Tag.prescription_form_medication_name_field)
        .performScrollTo()
        .performTextInput("Ondansetron 8 mg")
    tap(C.Tag.prescription_form_save_button)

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
    val caregiver =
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
        caregiver = caregiver,
        medicationRepository = medications,
    )
    // Anne takes Ondansetron today: her medications card opens her prescriptions
    waitForTag(C.Tag.caregiver_overview_prescriptions_link)
    scrollTap(C.Tag.caregiver_overview_prescriptions_link)
    waitForTag(C.Tag.prescriptionsItem("chemo"))
    tap(C.Tag.prescriptionsItem("chemo"))
    waitForTag(C.Tag.prescription_detail_edit_button)
    tap(C.Tag.prescription_detail_edit_button)
    waitForTag(C.Tag.prescription_form_prescribed_by_field)
    composeTestRule
        .onNodeWithText(context.getString(R.string.prescription_form_edit_title_for, "Anne"))
        .assertIsDisplayed()
    tag(C.Tag.prescription_form_prescribed_by_field).performTextReplacement("Dr. Rossi")
    tap(C.Tag.prescription_form_save_button)
    waitForTag(C.Tag.prescription_detail_edit_button)
    tag(C.Tag.edited_by).assertExists()
    composeTestRule.runOnIdle {
      val updated = medications.prescriptionsOf("p-anne").single()
      assertEquals("Dr. Rossi", updated.prescribedBy)
      assertEquals("caregiver", updated.editedBy)
      assertTrue(medications.prescriptionsOf("caregiver").isEmpty())
    }
    tap(C.Tag.prescription_detail_delete_button)
    tap(C.Tag.prescription_delete_confirm)
    waitForTag(C.Tag.prescriptions_screen)
    gone(C.Tag.prescriptionsItem("chemo"))
    composeTestRule.runOnIdle { assertTrue(medications.prescriptionsOf("p-anne").isEmpty()) }
  }

  @Test
  fun caregiverMode_planningNotShared_isLockedOnTheOverview_andHasNoWayToPlanning() {
    val caregiver = followingCaregiver("p-anne" to "Anne")
    val planning = FakePlanningRepository()
    setNavHost(
        Route.WHOSE_CARE,
        planningRepository = planning,
        caregiver = caregiver,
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
        .forEach { gone(it) }
    composeTestRule.runOnIdle { assertTrue(planning.owners.isEmpty()) }
    // Shared, then taken back while the caregiver looks at it: the page says so
    caregiver.circles.setMembers(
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
    caregiver.circles.setMembers(
        "p-anne",
        listOf(CareCircleMember(uid = "caregiver", firstName = "Sam", permissions = emptySet())),
    )
    waitForText(notShared)
    shown(C.Tag.planning_back)
  }

  @Test
  fun signingIn_leavesCaregiverMode() {
    val caregiver = followingCaregiver("p-anne" to "Anne")
    val profiles = FakeUserProfileRepository()
    profiles.seed(UserProfile("patient", Role.PATIENT, "Alex"))
    UserProfileRepositoryProvider.repository = profiles
    setNavHost(
        Route.WHOSE_CARE,
        caregiver = caregiver,
    )
    waitForTag(C.Tag.overview_whose_care)

    // Back on sign-in without signing out (e.g. the session expired), then a patient signs in
    composeTestRule.runOnIdle {
      NavigationActions(navController).navigateAndClearBackStack(Route.AUTH)
    }
    caregiver.auth.onSignIn = { AuthUser(uid = "patient") }
    tap(C.Tag.google_sign_in_button)

    waitForTag(C.Tag.overview_greeting)
    gone(C.Tag.overview_whose_care)
  }

  @Test
  fun whoseCare_joinAnother_opensTheJoinScreen_andBackReturns() {
    setNavHost(
        Route.WHOSE_CARE,
        caregiver = followingCaregiver("p-anne" to "Anne", "p-paul" to "Paul"),
    )
    waitForTag(C.Tag.whose_care_join_another)
    tap(C.Tag.whose_care_join_another)
    shown(C.Tag.join_circle_screen)

    scrollTap(C.Tag.join_circle_back)
    shown(C.Tag.whose_care_screen)
  }

  @Test
  fun joinAnother_repeatedBackDoesNotPopThePreviousScreen() {
    setNavHost(
        Route.WHOSE_CARE,
        caregiver = followingCaregiver("p-anne" to "Anne"),
    )
    waitForTag(C.Tag.overview_whose_care)
    composeTestRule.runOnIdle { navController.navigate(Screen.WHOSE_CARE_SWITCH) }
    waitForTag(C.Tag.whose_care_join_another)
    tap(C.Tag.whose_care_join_another)
    waitForTag(C.Tag.join_circle_back)
    val back =
        tag(C.Tag.join_circle_back).fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
    // Both taps use the leaving screen's callback, without a frame between them.
    composeTestRule.runOnUiThread {
      back()
      back()
    }
    waitForTag(C.Tag.whose_care_screen)
    assertRoute(Screen.WHOSE_CARE)
  }

  @Test
  fun whoseCare_openedToSwitch_showsTheListAndABackArrow_evenWithOnePatient() {
    setNavHost(
        Route.OVERVIEW,
        caregiver = followingCaregiver("p-anne" to "Anne"),
    )
    composeTestRule.runOnIdle { navController.navigate(Screen.WHOSE_CARE_SWITCH) }
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule
          .onAllNodesWithTag(C.Tag.whoseCarePatient("p-anne"))
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
    tap(C.Tag.whose_care_back)
    shown(C.Tag.overview_screen)
  }

  @Test
  fun whoseCare_signedOut_opensSignIn() {
    // Nobody signed in, as when the session expired
    setNavHost(Route.WHOSE_CARE)
    waitForTag(C.Tag.sign_in_screen)
    assertRoute(Screen.SIGN_IN)
  }

  @Test
  fun joinACareCircle_signedOut_joiningOpensSignIn() {
    // Nobody signed in, as when the session expired
    setNavHost(Route.JOIN_CIRCLE)
    tag(C.Tag.join_circle_code_field).performTextInput("abcde-fghjk")
    scrollTap(C.Tag.join_circle_join_button)

    waitForTag(C.Tag.sign_in_screen)
    assertRoute(Screen.SIGN_IN)
  }

  @Test
  fun joinACareCircle_profileOpensTheProfile_andBackReturnsToJoin() {
    setNavHost(Route.JOIN_CIRCLE)
    shown(C.Tag.join_circle_screen)
    gone(C.Tag.join_circle_back)
    tag(C.Tag.join_circle_join_button).assertIsNotEnabled()
    tap(C.Tag.join_circle_profile)
    composeTestRule.runOnIdle {
      assertEquals(Screen.PROFILE, NavigationActions(navController).currentRoute())
      NavigationActions(navController).goBack()
    }
    shown(C.Tag.join_circle_screen)
  }

  @Test
  fun onboardingInformationBackArrow_returnsToTheRoleStep_withTheRoleKeptAfterRotating() {
    val restoration = StateRestorationTester(composeTestRule)
    setNavHost(Route.ONBOARDING, restoration = restoration)
    scrollTap(C.Tag.onboarding_role_caregiver)
    scrollTap(C.Tag.onboarding_continue_button)
    waitForTag(C.Tag.onboarding_information_screen)

    restoration.emulateSavedInstanceStateRestore()
    tap(C.Tag.onboarding_back)

    waitForTag(C.Tag.onboarding_role_screen)
    gone(C.Tag.onboarding_information_screen)
    tag(C.Tag.onboarding_role_caregiver).assertIsSelected()
  }

  @Test
  fun onboardingRoleContinue_opensInformationScreen_andBackReturnsToRoleScreen() {
    setNavHost(Route.ONBOARDING)
    scrollTap(C.Tag.onboarding_continue_button)

    shown(C.Tag.onboarding_information_screen)
    gone(C.Tag.onboarding_role_screen)
    assertRoute(Screen.ONBOARDING_INFORMATION)

    goBack()
    shown(C.Tag.onboarding_role_screen)
    gone(C.Tag.onboarding_information_screen)
    assertRoute(Screen.ONBOARDING_ROLE)
  }

  @Test
  fun onboardingInformationScreen_displaysItsTagAndTitle() {
    setNavHost(Route.ONBOARDING)
    composeTestRule.runOnIdle { navController.navigate(Screen.ONBOARDING_INFORMATION) }
    shown(C.Tag.onboarding_information_screen)
    composeTestRule
        .onNodeWithText(context.getString(R.string.onboarding_information_title))
        .assertIsDisplayed()
  }

  @Test
  fun onboardingInformationScreen_showsTheFormWithTheDefaultViewModel() {
    setNavHost(Route.ONBOARDING)
    scrollTap(C.Tag.onboarding_continue_button)

    shown(C.Tag.onboarding_information_screen)
    tag(C.Tag.onboarding_first_name_field).assertExists()
    tag(C.Tag.onboarding_family_name_field).assertExists()
    tag(C.Tag.cancer_type_field).assertExists()
    // No Firebase user in tests: nothing is pre-filled, so the first name is still missing
    tag(C.Tag.onboarding_save_button).assertIsNotEnabled()

    tag(C.Tag.onboarding_first_name_field).performTextInput("Sam")
    tag(C.Tag.onboarding_save_button).assertIsEnabled()
  }

  @Test
  fun onboardingSteps_shareTheViewModel_soInformationIsKeptWhenGoingBackAndForth() {
    setNavHost(Route.ONBOARDING)
    scrollTap(C.Tag.onboarding_continue_button)
    tag(C.Tag.onboarding_first_name_field).performTextInput("Sam")

    goBack()
    shown(C.Tag.onboarding_role_screen)
    scrollTap(C.Tag.onboarding_continue_button)

    shown(C.Tag.onboarding_information_screen)
    tag(C.Tag.onboarding_first_name_field).assertTextContains("Sam")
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
      shown(destination.testTag)
      // Tabs also show their label in the bottom bar, so look for the title inside the screen
      composeTestRule
          .onNode(
              hasText(context.getString(destination.titleRes)) and
                  hasAnyAncestor(hasTestTag(destination.testTag)) and
                  !hasAnyAncestor(hasTestTag(C.Tag.bottom_navigation_bar))
          )
          .assertIsDisplayed()
      gone(C.Tag.overview_screen)
      assertRoute(destination.screen)

      composeTestRule.runOnIdle { navigationActions.goBack() }
      shown(C.Tag.overview_screen)
      gone(destination.testTag)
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
      val button = tag(tag)
      // The profile button is in the header, which scrolls with the day
      button.performScrollTo()
      button.performClick()
      shown(section.testTag)
      assertRoute(section.screen)

      goBack()
      shown(C.Tag.overview_screen)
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
    shown(navigation)
    gone(other)

    tap(OverviewShortcut.PROFILE.testTag)
    shown(C.Tag.profile_screen)
    gone(C.Tag.navigation_rail)
    gone(C.Tag.bottom_navigation_bar)
    tag(C.Tag.profile_back).assertIsFullyVisible()
    tap(C.Tag.profile_back)

    shown(navigation)
    gone(other)
    assertOnTab(Tab.OVERVIEW, C.Tag.overview_screen)
    assertRoute(Screen.OVERVIEW)
    tap(Tab.EVENTS.testTag)
    assertOnTab(Tab.EVENTS, C.Tag.events_screen)
  }

  @Test
  fun careCircleMember_opensFromTheCircle_andBackReturnsToIt() {
    val auth = signedInAs("owner")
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
    tap(C.Tag.careCircleMember("marc"))
    tag(C.Tag.care_circle_member_name).assertTextEquals("Marc Dubois")
    gone(C.Tag.care_circle_member_error)
    composeTestRule.runOnIdle {
      assertEquals(Screen.CARE_CIRCLE_MEMBER, NavigationActions(navController).currentRoute())
      assertEquals(
          "marc",
          navController.currentBackStackEntry?.arguments?.getString(Screen.CARE_CIRCLE_MEMBER_ARG),
      )
    }

    tap(C.Tag.care_circle_member_back_button)
    shown(C.Tag.care_circle_screen)
    gone(C.Tag.care_circle_member_screen)
  }

  @Test
  fun careCircle_listsPendingInvitesWithTheMembers() {
    val auth = signedInAs("owner")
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
    shown(C.Tag.careCircleMember("sophie"))
    shown(C.Tag.careCircleInvite("JJJJJ23456"))
  }

  @Test
  fun careCircle_addingAMemberFromOverview_showsTheInviteCode_thenThemAsPending() {
    val auth = signedInAs("owner")
    val invites = FakeCareCircleInviteRepository().apply { nextInviteCode = { "K7M2PQ9XRT" } }
    UserProfileRepositoryProvider.repository =
        FakeUserProfileRepository().apply {
          seed(UserProfile(uid = "owner", role = Role.PATIENT, firstName = "Anne"))
        }
    setNavHost(Route.OVERVIEW, careCircleInviteRepository = invites, authRepository = auth)

    // Two taps from Overview: the circle button, then "Add someone you trust" in the empty circle
    tap(C.Tag.circle_button)
    shown(C.Tag.circle_sheet_nobody_yet)
    scrollTap(C.Tag.circle_sheet_add_someone)
    shown(C.Tag.care_circle_form_screen)
    assertRoute(Screen.CARE_CIRCLE_ADD)

    tag(C.Tag.care_circle_form_first_name).performTextInput("Julie")
    tap(C.Tag.care_circle_form_relationship)
    tap(C.Tag.careCircleFormRelationshipOption(Relationship.DAUGHTER.name))
    scrollTap(C.Tag.careCircleFormPermission(CarePermission.SYMPTOMS.name))
    scrollTap(C.Tag.care_circle_form_save_button)

    // The form is replaced by Julie's invite code, to send or share
    shown(C.Tag.care_circle_invite_screen)
    tag(C.Tag.care_circle_invite_code).assertTextEquals("K7M2P-Q9XRT")
    assertRoute(Screen.CARE_CIRCLE_INVITE)

    // Back skips the filled form: on the list, Julie waits to join with the access she was given
    tap(C.Tag.care_circle_invite_back_button)
    shown(C.Tag.care_circle_screen)
    gone(C.Tag.care_circle_form_screen)
    shown(C.Tag.care_circle_pending_section)
    tag(C.Tag.careCircleInvite("K7M2PQ9XRT"))
        .assertIsDisplayed()
        .assertTextContains("Julie", substring = true)
        .assertTextContains(context.getString(R.string.permission_symptoms), substring = true)
    assertRoute(Screen.CARE_CIRCLE)
  }

  @Test
  fun careCircleInvite_opensFromTheList_andShowsWhenThePersonJoins() {
    val auth = signedInAs("owner")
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
    tap(C.Tag.careCircleInvite("JJJJJ23456"))
    tag(C.Tag.care_circle_invite_code).assertTextEquals("JJJJJ-23456")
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
    tap(C.Tag.care_circle_invite_back_to_circle_button)
    shown(C.Tag.careCircleMember("julie-uid"))
    gone(C.Tag.careCircleInvite("JJJJJ23456"))
    gone(C.Tag.care_circle_pending_section)
  }

  @Test
  fun careCircleForm_emailAlreadyInvited_opensThatInvitation_andBackReturnsToTheForm() {
    val auth = signedInAs("owner")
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

    tap(C.Tag.care_circle_add_member_fab)
    tag(C.Tag.care_circle_form_email).performTextInput("julie@example.com")
    tap(C.Tag.care_circle_form_open_invite)

    // Julie's invitation, with the access she was given and her code
    tag(C.Tag.care_circle_invite_code).assertTextEquals("JJJJJ-23456")
    tap(C.Tag.care_circle_invite_back_button)
    shown(C.Tag.care_circle_form_screen)
    assertRoute(Screen.CARE_CIRCLE_ADD)
  }

  @Test
  fun careCircleForm_saveFinishingAfterLeaving_keepsTheList() {
    val auth = signedInAs("owner")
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
    tap(C.Tag.care_circle_empty_add_button)
    tag(C.Tag.care_circle_form_first_name).performTextInput("Julie")
    tap(C.Tag.care_circle_form_relationship)
    tap(C.Tag.careCircleFormRelationshipOption(Relationship.DAUGHTER.name))
    scrollTap(C.Tag.care_circle_form_save_button)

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
    shown(C.Tag.care_circle_screen)
  }

  @Test
  fun careCircleForm_backArrow_returnsToTheList() {
    val auth = signedInAs("owner")
    setNavHost(Route.CARE_CIRCLE, authRepository = auth)

    tap(C.Tag.care_circle_empty_add_button)
    tap(C.Tag.care_circle_form_back_button)

    shown(C.Tag.care_circle_screen)
    gone(C.Tag.care_circle_form_screen)
  }

  @Test
  fun careCircleMember_editingTheirAccess_showsItOnTheMemberThenInTheList() {
    val auth = signedInAs("owner")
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
    tap(C.Tag.careCircleMember("marc"))
    tap(C.Tag.care_circle_member_edit_button)
    tag(C.Tag.care_circle_form_first_name).assertTextContains("Marc")
    assertRoute(Screen.CARE_CIRCLE_EDIT_MEMBER)

    // Symptoms on, then Save: back on Marc, who says he was just updated
    scrollTap(C.Tag.careCircleFormPermission(CarePermission.SYMPTOMS.name))
    scrollTap(C.Tag.care_circle_form_save_button)
    tag(C.Tag.care_circle_member_subtitle).assertTextEquals("Son · Updated just now")
    gone(C.Tag.care_circle_form_screen)

    // The list shows his new access
    tap(C.Tag.care_circle_member_back_button)
    tag(C.Tag.careCircleMember("marc")).assertTextContains("Planning & symptoms", substring = true)
  }

  @Test
  fun careCircleMember_removingThem_asksFirst_thenTheListNoLongerHasThem() {
    val auth = signedInAs("owner")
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
    tap(C.Tag.careCircleMember("marc"))
    tap(C.Tag.care_circle_member_remove_button)
    composeTestRule.onNodeWithText("Remove Marc from your circle?").assertIsDisplayed()
    tap(C.Tag.care_circle_member_remove_dismiss)
    tag(C.Tag.care_circle_member_name).assertTextEquals("Marc")
    composeTestRule.runOnIdle { assertTrue(careCircle.removed.isEmpty()) }

    // Confirming removes Marc and returns to the list, without him
    tap(C.Tag.care_circle_member_remove_button)
    tap(C.Tag.care_circle_member_remove_confirm)
    shown(C.Tag.care_circle_screen)
    gone(C.Tag.careCircleMember("marc"))
    shown(C.Tag.careCircleMember("sophie"))
    composeTestRule.runOnIdle {
      assertEquals(listOf("marc"), careCircle.removed)
      assertEquals(Screen.CARE_CIRCLE, NavigationActions(navController).currentRoute())
    }
  }

  private fun assertOnTab(tab: Tab, screenTag: String) {
    shown(screenTag)
    tag(tab.testTag).assertIsSelected()
    Tab.entries.filter { it != tab }.forEach { tag(it.testTag).assertIsNotSelected() }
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
      tap(tab.testTag)
      assertOnTab(tab, screenTag)
    }
  }

  @Test
  fun bottomBar_badgesPrescriptionsWithThoseToConfirm_onEveryTab() {
    val medications = FakeMedicationRepository().apply { seed("owner", samsPrescription()) }
    val auth = signedInAs("owner")
    setNavHost(Route.OVERVIEW, authRepository = auth, medicationRepository = medications)

    for ((tab, screenTag) in tabScreens) {
      tap(tab.testTag)
      shown(screenTag)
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
        tap(from.testTag)
        tap(to.testTag)
        shown(screenTag)
        Espresso.pressBack()
        assertOnTab(Tab.OVERVIEW, C.Tag.overview_screen)
      }
    }
  }

  @Test
  fun bottomBar_backFromAnotherTab_returnsToOverview() {
    setNavHost(Route.OVERVIEW)

    tabScreens.drop(1).forEach { (tab, screenTag) ->
      tap(tab.testTag)
      shown(screenTag)

      goBack()
      assertOnTab(Tab.OVERVIEW, C.Tag.overview_screen)
    }
  }

  @Test
  fun bottomBar_isNotShownOnSections() {
    setNavHost(Route.OVERVIEW)
    shown(C.Tag.bottom_navigation_bar)

    scrollTap(C.Tag.overview_journal_link)

    shown(C.Tag.symptoms_screen)
    gone(C.Tag.bottom_navigation_bar)
  }

  @Test
  fun planningTabOpensRealCalendarAndRetainsSelectionBetweenTabs() {
    setNavHost(Route.OVERVIEW)
    tap(Tab.PLANNING.testTag)
    shown(C.Tag.planning_week)
    shown(C.Tag.planning_empty)
    shown(C.Tag.planning_add)
    tap(C.Tag.planning_next)
    val heading =
        tag(C.Tag.planning_heading)
            .fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.Text]
    tap(Tab.EVENTS.testTag)
    tap(Tab.PLANNING.testTag)
    tag(C.Tag.planning_heading).assertTextContains(heading.single().text)
    tag(Tab.PLANNING.testTag).assertIsSelected()
  }

  @Test
  fun overviewEmptyDayOpensRealCalendar() {
    setNavHost(Route.OVERVIEW)
    scrollTap(C.Tag.overview_nothing_planned)
    shown(C.Tag.planning_week)
    tag(Tab.PLANNING.testTag).assertIsSelected()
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
      tap(Tab.PLANNING.testTag)
      val today = planningHeading()
      tap(C.Tag.planning_next)
      composeTestRule.runOnIdle { assertNotEquals(today, planningHeading()) }
      tap(Tab.OVERVIEW.testTag)

      scrollTap(link)

      tag(Tab.PLANNING.testTag).assertIsSelected()
      composeTestRule.runOnIdle { assertEquals(link, today, planningHeading()) }
      tap(Tab.OVERVIEW.testTag)
    }
  }

  /** The day Planning shows, as its heading reads it. */
  private fun planningHeading() =
      tag(C.Tag.planning_heading)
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
    tap(Tab.PLANNING.testTag)
    tag(C.Tag.planning_list).performScrollToNode(hasTestTag(C.Tag.planningItem(entries.last().key)))
    tap(Tab.EVENTS.testTag)
    tap(Tab.PLANNING.testTag)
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
    scrollTap(C.Tag.overviewCheckIn(SymptomType.FEVER.name))

    tag(C.Tag.overviewCheckInSheet(SymptomType.FEVER.name)).performScrollTo().assertIsOn()
    scrollTap(C.Tag.overview_check_in_sheet_save)
    composeTestRule.waitForIdle()

    gone(C.Tag.overview_check_in_sheet)
    shown(C.Tag.overview_screen)
    composeTestRule.runOnIdle {
      assertEquals(listOf(SymptomType.FEVER), symptoms.symptoms("patient").single().types)
    }
  }

  /** Taps "Speak how you feel" with the microphone allowed; returns the recognizer. */
  private fun speakFromTheOverview(symptoms: SymptomRepository = FakeSymptomRepository()) = run {
    shadowOf(context as Application).grantPermissions(Manifest.permission.RECORD_AUDIO)
    setNavHost(Route.OVERVIEW, authRepository = signedInPatient(), symptomRepository = symptoms)
    scrollTap(C.Tag.overview_speak)
    composeTestRule.waitForIdle()
    SpeechRecognizerProvider.recognizer as FakeSpeechRecognizer
  }

  @Test
  fun mic_opensTheVoiceScreenListening_andSavingReturnsToTheOverview() {
    val symptoms = FakeSymptomRepository()
    val speech = speakFromTheOverview(symptoms)

    // Listening at once: no symptom to pick, no form first
    tag(C.Tag.symptom_voice_headline)
        .assertTextEquals(context.getString(R.string.symptom_voice_listening))
    assertTrue(speech.isListening)

    composeTestRule.runOnIdle { speech.send(SpeechEvent.FinalText("I feel sick")) }
    tap(C.Tag.symptom_voice_done)
    // The form, filled and marked to check, saves nothing until Save
    shown(C.Tag.symptom_add_drafted)
    assertTrue(symptoms.symptoms("patient").isEmpty())

    tap(C.Tag.symptom_add_save)
    shown(C.Tag.overview_screen)
    assertEquals(listOf(SymptomType.NAUSEA), symptoms.symptoms("patient").single().types)
  }

  @Test
  fun mic_closeReturnsToTheOverview_withoutSaving() {
    val symptoms = FakeSymptomRepository()
    speakFromTheOverview(symptoms)

    tap(C.Tag.symptom_voice_close)

    shown(C.Tag.overview_screen)
    assertTrue(symptoms.symptoms("patient").isEmpty())
  }

  @Test
  fun journalLink_opensTheJournal_andBackReturnsToOverview() {
    setNavHost(Route.OVERVIEW)
    scrollTap(C.Tag.overview_journal_link)

    // Without Firebase nobody is signed in: the journal shows its error state
    shown(C.Tag.symptoms_screen)
    shown(C.Tag.symptom_journal_error)
    assertRoute(Screen.SYMPTOMS)

    tap(C.Tag.symptom_back_button)
    assertOnTab(Tab.OVERVIEW, C.Tag.overview_screen)
  }

  @Test
  fun symptomDetailRoute_opensTheDetailOfThatSymptom_andBackReturns() {
    setNavHost(Route.SYMPTOMS)
    composeTestRule.runOnIdle {
      NavigationActions(navController).navigateTo(Screen.symptomDetail("abc"))
    }

    // Without Firebase nobody is signed in: the detail shows its error state
    shown(C.Tag.symptom_detail_screen)
    shown(C.Tag.symptom_detail_error)
    composeTestRule.runOnIdle {
      assertEquals(Screen.SYMPTOM_DETAIL, NavigationActions(navController).currentRoute())
      assertEquals(
          "abc",
          navController.currentBackStackEntry?.arguments?.getString(Screen.SYMPTOM_DETAIL_ID),
      )
    }

    tap(C.Tag.symptom_back_button)
    shown(C.Tag.symptoms_screen)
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
    val alice = signedInAs("alice")
    setNavHost(Route.OVERVIEW, authRepository = alice, symptomRepository = symptoms)
    openTheJournalFromOverview()

    tap(C.Tag.symptomJournalItem("s1"))
    tap(C.Tag.symptom_detail_delete)
    tap(C.Tag.symptom_delete_confirm)
    // Back on the journal before doing anything else, as the user sees it
    shown(C.Tag.symptoms_screen)
    composeTestRule.waitForIdle()
    return symptoms
  }

  private fun openTheJournalFromOverview() {
    scrollTap(C.Tag.overview_journal_link)
    shown(C.Tag.symptoms_screen)
  }

  /** After going back from the journal, reopening it still doesn't show the deleted symptom. */
  private fun assertTheDeletedSymptomStaysGone() {
    assertOnTab(Tab.OVERVIEW, C.Tag.overview_screen)
    openTheJournalFromOverview()
    gone(C.Tag.symptomJournalItem("s1"))
    shown(C.Tag.symptom_journal_empty)
  }

  @Test
  fun deletedSymptom_returnsToTheJournalWithoutIt() {
    val symptoms = deleteTheOnlySymptomFromTheJournal()

    shown(C.Tag.symptoms_screen)
    gone(C.Tag.symptomJournalItem("s1"))
    composeTestRule.runOnIdle {
      assertEquals(Screen.SYMPTOMS, NavigationActions(navController).currentRoute())
      assertTrue(symptoms.symptoms("alice").isEmpty())
    }
  }

  @Test
  fun deletedSymptom_staysGone_afterTheBackArrow() {
    deleteTheOnlySymptomFromTheJournal()

    // The detail of the deleted symptom is no longer behind the journal
    tap(C.Tag.symptom_back_button)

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
    tag(C.Tag.symptomAddType(SymptomType.FEVER.name)).performScrollTo().assertIsSelected()
    tag(C.Tag.symptomAddType(SymptomType.PAIN.name)).performScrollTo().assertIsNotSelected()

    // Several symptoms, each with its strength if it has one
    composeTestRule.runOnIdle {
      navController.popBackStack()
      navController.navigate("symptoms_add?picked=NAUSEA:4,FATIGUE")
    }
    listOf(SymptomType.NAUSEA, SymptomType.FATIGUE).forEach {
      tag(C.Tag.symptomAddType(it.name)).performScrollTo().assertIsSelected()
    }
    composeTestRule.onNodeWithText("Nausea · 4/10").assertExists()

    composeTestRule.runOnIdle {
      navController.popBackStack()
      navController.navigate("symptoms_add?picked=SNEEZING")
    }
    SymptomType.entries.forEach {
      tag(C.Tag.symptomAddType(it.name)).performScrollTo().assertIsNotSelected()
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
    tap(C.Tag.symptom_journal_summary)

    shown(C.Tag.symptom_summary_screen)
    shown(C.Tag.symptom_summary_period)
    composeTestRule.runOnIdle {
      assertEquals(Screen.SYMPTOM_SUMMARY, NavigationActions(navController).currentRoute())
      // From the journal, the summary isn't for an appointment
      assertNull(
          navController.currentBackStackEntry
              ?.arguments
              ?.getString(Screen.SYMPTOM_SUMMARY_APPOINTMENT)
      )
    }

    tap(C.Tag.symptom_back_button)
    shown(C.Tag.symptoms_screen)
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

    shown(C.Tag.symptom_summary_appointment)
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

    shown(C.Tag.symptom_summary_appointment)
    composeTestRule.onNodeWithText("Oncology check-up").assertIsDisplayed()
    tap(C.Tag.symptom_back_button)
    assertRoute(Screen.OVERVIEW)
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

    shown(C.Tag.symptom_summary_period)
    gone(C.Tag.symptom_summary_appointment)
    gone(C.Tag.symptom_summary_error)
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

    scrollTap(C.Tag.appointment_summary_card)

    shown(C.Tag.symptom_summary_appointment)
    composeTestRule.runOnIdle {
      assertEquals(
          "next",
          navController.currentBackStackEntry
              ?.arguments
              ?.getString(Screen.SYMPTOM_SUMMARY_APPOINTMENT),
      )
    }
    tap(C.Tag.symptom_back_button)
    shown(C.Tag.appointment_detail_screen)
    assertRoute(Screen.APPOINTMENT_DETAIL)
  }

  @Test
  fun caregiverMode_thePatientsAppointment_hasNoSummaryCard() {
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
        caregiver = followingCaregiver("p-anne" to "Anne", shared = setOf(CarePermission.PLANNING)),
    )
    openThePatientsPlanning()
    composeTestRule.runOnIdle { navController.navigate(Screen.appointmentDetail("chemo")) }

    waitForTag(C.Tag.appointment_detail_content)
    composeTestRule.onNodeWithText("Anne's chemotherapy").assertIsDisplayed()
    gone(C.Tag.appointment_summary_card)
  }

  @Test
  fun symptomJournalAddButton_opensTheAddScreen_andCloseReturns() {
    setNavHost(Route.SYMPTOMS, authRepository = signedInPatient())
    tap(C.Tag.symptom_journal_add)

    shown(C.Tag.symptom_add_screen)
    assertRoute(Screen.SYMPTOM_ADD)

    tap(C.Tag.symptom_add_back)
    shown(C.Tag.symptoms_screen)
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
    val alice = signedInAs("alice")
    setNavHost(Route.OVERVIEW, authRepository = alice, symptomRepository = symptoms)
    openTheJournalFromOverview()
    tap(C.Tag.symptomJournalItem("s1"))
    tap(C.Tag.symptom_detail_edit)

    shown(C.Tag.symptom_add_screen)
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

    scrollTap(C.Tag.symptomAddType(SymptomType.PAIN.name))
    tap(C.Tag.symptom_add_save)

    // Back on the detail of the same symptom, which shows the change
    shown(C.Tag.symptom_detail_screen)
    composeTestRule.onNodeWithText(fatigueAndPain).assertIsDisplayed()
    composeTestRule.runOnIdle {
      assertEquals(Screen.SYMPTOM_DETAIL, NavigationActions(navController).currentRoute())
      assertEquals(
          listOf(SymptomType.FATIGUE, SymptomType.PAIN),
          symptoms.symptoms("alice").single().types,
      )
    }

    // And so does the journal behind it
    tap(C.Tag.symptom_back_button)
    shown(C.Tag.symptoms_screen)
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

    tap(C.Tag.symptom_add_back)

    shown(C.Tag.symptom_detail_screen)
    composeTestRule.runOnIdle {
      assertEquals(Screen.SYMPTOM_DETAIL, NavigationActions(navController).currentRoute())
      assertEquals(listOf(SymptomType.FATIGUE), symptoms.symptoms("alice").single().types)
    }
  }

  /** Opens the prescriptions list from its tab in the bottom bar, as the patient does. */
  private fun openPrescriptionsFromOverview(medicationRepository: MedicationRepository) {
    val auth = signedInAs("owner")
    setNavHost(Route.OVERVIEW, authRepository = auth, medicationRepository = medicationRepository)
    tap(Tab.PRESCRIPTIONS.testTag)
    shown(C.Tag.prescriptions_screen)
  }

  @Test
  fun prescriptionsTab_opensTheList_withoutBackArrow_andBackReturnsToOverview() {
    openPrescriptionsFromOverview(FakeMedicationRepository())

    shown(C.Tag.prescriptions_empty)
    gone(C.Tag.prescriptions_back_button)
    assertOnTab(Tab.PRESCRIPTIONS, C.Tag.prescriptions_screen)
    assertRoute(Screen.PRESCRIPTIONS)

    Espresso.pressBack()
    assertOnTab(Tab.OVERVIEW, C.Tag.overview_screen)
  }

  @Test
  fun prescriptionACaregiverAdded_thePatientReviewsAndConfirmsIt_fromTheList() {
    val sams = samsPrescription()
    val medications = FakeMedicationRepository().apply { seed("owner", sams) }
    openPrescriptionsFromOverview(medications)

    // Tapping it opens the review, and Confirm saves it as confirmed
    tap(C.Tag.prescriptionsItem("sams"))
    shown(C.Tag.prescription_confirm_notice)
    tap(C.Tag.prescription_form_save_button)

    shown(C.Tag.prescriptions_screen)
    gone(C.Tag.prescriptions_waiting_header)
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
    tap(C.Tag.prescription_detail_edit_button)
    tap(C.Tag.prescription_form_reject_button)
    tap(C.Tag.prescription_reject_confirm)

    // Its detail no longer exists: the list, not "This prescription no longer exists"
    shown(C.Tag.prescriptions_screen)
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

    tap(C.Tag.prescriptionsItem("chemo"))

    shown(C.Tag.prescription_detail_content)
    composeTestRule.runOnIdle {
      assertEquals(Screen.PRESCRIPTION_DETAIL, NavigationActions(navController).currentRoute())
      assertEquals(
          "chemo",
          navController.currentBackStackEntry?.arguments?.getString(Screen.PRESCRIPTION_ID),
      )
    }

    tap(C.Tag.prescription_detail_back_button)
    shown(C.Tag.prescriptionsItem("chemo"))
    assertRoute(Screen.PRESCRIPTIONS)
  }

  @Test
  fun prescriptionDetail_repeatedEditAndBack_keepExactlyOneFormAndTheList() {
    val prescription = samsPrescription().copy(confirmation = PrescriptionConfirmation.CONFIRMED)
    openPrescriptionsFromOverview(FakeMedicationRepository().apply { seed("owner", prescription) })
    tap(C.Tag.prescriptionsItem("sams"))
    val edit =
        tag(C.Tag.prescription_detail_edit_button)
            .fetchSemanticsNode()
            .config[SemanticsActions.OnClick]
            .action!!
    composeTestRule.runOnUiThread {
      edit()
      edit()
    }
    shown(C.Tag.prescription_form_back_button)
    composeTestRule.runOnIdle {
      assertEquals(
          1,
          navController.backStack.count { it.destination.route == Screen.PRESCRIPTION_EDIT },
      )
    }
    tap(C.Tag.prescription_form_back_button)
    val back =
        tag(C.Tag.prescription_detail_back_button)
            .fetchSemanticsNode()
            .config[SemanticsActions.OnClick]
            .action!!
    composeTestRule.runOnUiThread {
      back()
      back()
    }
    shown(C.Tag.prescriptions_screen)
    assertRoute(Screen.PRESCRIPTIONS)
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
    tap(C.Tag.prescriptionsItem("chemo"))

    tap(C.Tag.prescription_detail_edit_button)

    // The form corrects the saved prescription
    shown(C.Tag.prescription_form_screen)
    gone(C.Tag.prescription_detail_screen)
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
    tag(C.Tag.prescription_form_prescribed_by_field).performTextReplacement("Dr. Dubois")
    tap(C.Tag.prescription_form_save_button)

    // Saving returns to the detail, which shows the correction
    shown(C.Tag.prescription_detail_content)
    tag(C.Tag.prescription_detail_prescribed_by).assertTextEquals("Dr. Dubois")
    composeTestRule.runOnIdle {
      assertEquals(Screen.PRESCRIPTION_DETAIL, NavigationActions(navController).currentRoute())
      assertEquals("Dr. Dubois", repository.prescriptionsOf("owner").single().prescribedBy)
    }

    // And so does the list
    tap(C.Tag.prescription_detail_back_button)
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
    tap(C.Tag.prescriptionsItem("chemo"))

    // Cancel keeps the prescription and stays on its detail
    tap(C.Tag.prescription_detail_delete_button)
    tap(C.Tag.prescription_delete_cancel)
    gone(C.Tag.prescription_delete_dialog)
    shown(C.Tag.prescription_detail_content)
    composeTestRule.runOnIdle { assertEquals(listOf(chemo), repository.prescriptionsOf("owner")) }

    // Confirm deletes it and returns to the list
    tap(C.Tag.prescription_detail_delete_button)
    tap(C.Tag.prescription_delete_confirm)

    shown(C.Tag.prescriptions_empty)
    composeTestRule.runOnIdle {
      assertEquals(Screen.PRESCRIPTIONS, NavigationActions(navController).currentRoute())
      assertEquals(emptyList<Prescription>(), repository.prescriptionsOf("owner"))
    }
  }

  @Test
  fun prescriptionsEnterManually_opensTheForm_andCloseReturnsToTheList() {
    openPrescriptionsFromOverview(FakeMedicationRepository())

    tap(C.Tag.prescriptions_enter_manually_button)

    shown(C.Tag.prescription_form_screen)
    gone(C.Tag.prescriptions_screen)
    assertRoute(Screen.PRESCRIPTION_ADD)

    tap(C.Tag.prescription_form_back_button)
    shown(C.Tag.prescriptions_screen)
    shown(C.Tag.prescriptions_empty)
    assertRoute(Screen.PRESCRIPTIONS)
  }

  /** Refuses the camera in Android's permission dialog, which the scan screen opened. */
  private fun refuseCamera() {
    scrollTap(C.Tag.prescription_scan_notice_accept)
    // The scan screen asks once its tip to hold the phone upright is closed
    tap(C.Tag.prescription_scan_tip_got_it)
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

    tap(C.Tag.prescriptions_scan_button)

    shown(C.Tag.prescription_scan_notice)
    gone(C.Tag.prescriptions_screen)
    assertRoute(Screen.PRESCRIPTION_SCAN)

    tap(C.Tag.prescription_scan_notice_back)
    shown(C.Tag.prescriptions_screen)
    gone(C.Tag.prescription_scan_notice)
    assertRoute(Screen.PRESCRIPTIONS)
  }

  @Test
  fun scanEnterManually_opensTheForm_andCloseReturnsToTheList() {
    openPrescriptionsFromOverview(FakeMedicationRepository())
    tap(C.Tag.prescriptions_scan_button)
    refuseCamera()

    tap(C.Tag.prescription_scan_enter_manually_button)

    shown(C.Tag.prescription_form_screen)
    gone(C.Tag.prescription_scan_screen)
    assertRoute(Screen.PRESCRIPTION_ADD)

    // The form replaced the scan screen: leaving it doesn't return to "Camera access is off"
    tap(C.Tag.prescription_form_back_button)
    shown(C.Tag.prescriptions_screen)
    gone(C.Tag.prescription_scan_screen)
    assertRoute(Screen.PRESCRIPTIONS)
  }

  @Test
  fun savingAPrescription_returnsToTheList_whichShowsIt() {
    val medications = FakeMedicationRepository()
    openPrescriptionsFromOverview(medications)
    tap(C.Tag.prescriptions_enter_manually_button)

    tag(C.Tag.prescription_form_medication_name_field)
        .performScrollTo()
        .performTextInput("Ondansetron 8 mg")
    tap(C.Tag.prescription_form_save_button)

    // The form and the list share the repository: the list shows what was just saved
    shown(C.Tag.prescriptions_screen)
    gone(C.Tag.prescription_form_screen)
    val saved = medications.prescriptionsOf("owner").single()
    shown(C.Tag.prescriptionsItem(saved.id))
    composeTestRule
        .onNode(
            hasText("Ondansetron 8 mg") and
                hasAnyAncestor(hasTestTag(C.Tag.prescriptionsItem(saved.id))),
            useUnmergedTree = true,
        )
        .assertExists()
    assertRoute(Screen.PRESCRIPTIONS)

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
    tap(OverviewShortcut.PROFILE.testTag)
    composeTestRule.runOnIdle { NavigationActions(navController).navigateTo(Screen.EDIT_PROFILE) }
    shown(C.Tag.edit_profile_screen)
    assertRoute(Screen.EDIT_PROFILE)
    tap(C.Tag.edit_profile_back)
    shown(C.Tag.profile_screen)
    tap(C.Tag.profile_back)
    shown(C.Tag.overview_screen)
  }

  @Test
  fun eventCard_opensItsDetail_andBackReturnsToTheList() {
    setNavHost(Route.EVENTS)
    val first = FakeEventRepository.sampleEvents(LocalDate.now()).first()

    tap(C.Tag.eventCard(first.id))

    shown(C.Tag.event_detail_screen)
    tag(C.Tag.event_detail_event_title).assertIsDisplayed().assertTextEquals(first.title)
    assertRoute(Screen.EVENT_DETAIL)

    tap(C.Tag.event_detail_back)

    shown(C.Tag.events_list)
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
    tap(C.Tag.planning_next)
    val heading =
        tag(C.Tag.planning_heading)
            .fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.Text]
            .single()
            .text
    composeTestRule.onNodeWithText(event.title).performClick()
    shown(C.Tag.event_detail_screen)
    return heading
  }

  private fun assertBackOnPlanning(heading: String) {
    shown(C.Tag.planning_screen)
    tag(C.Tag.planning_heading).assertTextEquals(heading)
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

    tag(C.Tag.event_detail_event_title).assertTextEquals(event.title)
    tag(C.Tag.event_detail_location)
        .assertTextContains(
            event.place,
            substring = true,
        )
    tag(C.Tag.event_detail_date_time).assertExists()
    tag(C.Tag.event_detail_description).assertTextEquals(event.description)

    tap(C.Tag.event_detail_back)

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
    tap(Tab.PLANNING.testTag)
    val heading = openEventFromNextWeek(event)

    // Both taps land before the event page has left the screen
    val backClick =
        tag(C.Tag.event_detail_back)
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

    shown(C.Tag.event_detail_not_found)
    composeTestRule
        .onNodeWithText(context.getString(R.string.event_detail_not_found))
        .assertIsDisplayed()

    tap(C.Tag.event_detail_go_back)

    assertBackOnPlanning(heading)
  }

  @Test
  fun caregiver_opensAPlanningEvent_withoutRegistrationActions() {
    val registrations = EventRegistrationRepositoryProvider.repository
    EventRegistrationRepositoryProvider.repository = FakeEventRegistrationRepository()
    try {
      val event = eventNextWeek()
      setNavHost(
          Route.WHOSE_CARE,
          planningRepository = planningWith(event),
          caregiver =
              followingCaregiver("p-anne" to "Anne", shared = setOf(CarePermission.PLANNING)),
          eventRepository = FakeEventRepository(listOf(event)),
          clock = PlannedDay.clock,
      )
      waitForTag(C.Tag.overview_whose_care)
      openThePatientsPlanning()

      openEventFromNextWeek(event)

      tag(C.Tag.event_detail_event_title).assertTextEquals(event.title)
      composeTestRule.waitForIdle()
      gone(C.Tag.event_detail_confirm)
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

      waitForTag(C.Tag.event_detail_registration_closed)
      tag(C.Tag.event_detail_confirm).assertIsNotEnabled()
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
      shown(C.Tag.planning_add)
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
      gone(C.Tag.planning_error)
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
      val bottomBar = tag(C.Tag.bottom_navigation_bar).getUnclippedBoundsInRoot()
      assertTrue(snackbar.bottom <= bottomBar.top)
    } finally {
      RejectedWritesProvider.rejectedWrites = appRejectedWrites
    }
  }
}
