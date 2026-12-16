// Co-authored-by: Claude Code <noreply@anthropic.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: GitHub Copilot <copilot@github.com>

package com.github.se.oncompanion

import android.Manifest
import android.app.NotificationManager
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.ViewModelProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.github.se.oncompanion.domain.auth.SignOutProvider
import com.github.se.oncompanion.domain.reminder.AppointmentReminderSync
import com.github.se.oncompanion.domain.reminder.MedicationReminderSync
import com.github.se.oncompanion.domain.reminder.ReconcileAppointmentReminders
import com.github.se.oncompanion.domain.reminder.ReconcileMedicationReminders
import com.github.se.oncompanion.domain.reminder.ReminderRestoration
import com.github.se.oncompanion.domain.reminder.RestoreReminders
import com.github.se.oncompanion.domain.reminder.installReminderRuntime
import com.github.se.oncompanion.model.appointment.*
import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.MedicationRepositoryProvider
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.medication.scan.ScanNoticeSettingsProvider
import com.github.se.oncompanion.model.reminder.*
import com.github.se.oncompanion.model.settings.AppearancePreference
import com.github.se.oncompanion.model.settings.DateFormatPreference
import com.github.se.oncompanion.model.settings.SettingsRepositoryProvider
import com.github.se.oncompanion.model.settings.TimeFormatPreference
import com.github.se.oncompanion.model.speech.SpeechRecognizer
import com.github.se.oncompanion.model.speech.SpeechRecognizerProvider
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.navigation.Tab
import com.github.se.oncompanion.ui.reminder.RemindersViewModel
import com.github.se.oncompanion.utils.EmulatorGoogleSignIn
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.EndToEndTestDriver
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.ScriptedSpeechRecognizer
import com.github.se.oncompanion.utils.awaitScrolledTo
import com.github.se.oncompanion.utils.hasRegisteredAlarm
import com.github.se.oncompanion.utils.registeredAlarmCount
import com.google.firebase.firestore.Source
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The end-to-end journey of a new patient, who goes through the whole app like a real user, against
 * the Firebase emulators. It signs in, goes through onboarding, then uses every main feature, and
 * checks the links between them: an appointment added in Planning shows on the Overview, a Ligue
 * event the patient confirms in Events shows in Planning, the first name given at onboarding shows
 * on the Overview and the profile, and signing in again finds everything where it was.
 *
 * Only Google's account picker is replaced, as a test can't drive it: [EmulatorGoogleSignIn]
 * returns a token the Auth emulator accepts, for a new account on every run.
 */
@RunWith(AndroidJUnit4::class)
class M1EndToEndTest {

  // Shows the app like MainActivity does, so it survives Android relaunching the screen
  @get:Rule val compose = createAndroidComposeRule<AppHostActivity>()

  private val ui = EndToEndTestDriver(compose)

  // A new account each run, so the test always starts with onboarding and empty data
  private val run = UUID.randomUUID().toString().take(8)
  private val signIn =
      EmulatorGoogleSignIn(
          FirebaseEmulator.fakeGoogleIdToken(
              sub = "m1-$run",
              email = "m1-$run@example.com",
              name = "Sam Rivera",
              givenName = "Sam",
          )
      )

  // A Ligue event for tomorrow. Events are added from the Firebase console, never by the app, and
  // the collection is shared by every test run: its own id, deleted after the test
  private val ligueEvent = "m1-event-$run"

  // The phone's recognizer the activity installed on launch, put back after a test sets a fake.
  // Read in setUp: the activity isn't launched yet when the test class is built
  private var phoneRecognizer: SpeechRecognizer? = null

  // The phone's language, put back after a test that sets its own
  private val deviceLocale = Locale.getDefault()

  @Before
  fun setUp(): Unit = runBlocking {
    phoneRecognizer = SpeechRecognizerProvider.installed
    SettingsRepositoryProvider.install(compose.activity.applicationContext)
    SettingsRepositoryProvider.repository.setAppearance(AppearancePreference.FOLLOW_DEVICE)
    SettingsRepositoryProvider.repository.setDateFormat(DateFormatPreference.FOLLOW_DEVICE)
    SettingsRepositoryProvider.repository.setTimeFormat(TimeFormatPreference.FOLLOW_DEVICE)
    EmulatorTestData.signOut()
  }

  @After
  fun tearDown(): Unit = runBlocking {
    AppHostActivity.content.value = {}
    phoneRecognizer?.let { SpeechRecognizerProvider.recognizer = it }
    Locale.setDefault(deviceLocale)
    SettingsRepositoryProvider.repository.setAppearance(AppearancePreference.FOLLOW_DEVICE)
    SettingsRepositoryProvider.repository.setDateFormat(DateFormatPreference.FOLLOW_DEVICE)
    SettingsRepositoryProvider.repository.setTimeFormat(TimeFormatPreference.FOLLOW_DEVICE)
    EmulatorTestData.signOut()
    runCatching { EmulatorTestData.deleteRawDocument("events/$ligueEvent") }
  }

  @Test
  fun scanNotice_precedesCamera_worksOffline_andReturnsAfterSignOut() {
    val context = compose.activity.applicationContext
    ScanNoticeSettingsProvider.install(context)
    SignOutProvider.signOut.register(ScanNoticeSettingsProvider)
    try {
      InstrumentationRegistry.getInstrumentation()
          .uiAutomation
          .grantRuntimePermission(context.packageName, Manifest.permission.CAMERA)
      ui.startApp(signIn)
      signInAndOnboard(firstName = "Sam")
      ui.open(Tab.PRESCRIPTIONS.testTag, hasTestTag(C.Tag.prescriptions_scan_button))
      runBlocking { FirebaseEmulator.firestore.disableNetwork().await() }
      fun rereadFromSettings(accepted: Boolean) {
        ui.open(Tab.OVERVIEW.testTag, hasTestTag(C.Tag.overview_shortcut_profile))
        ui.open(C.Tag.overview_shortcut_profile, hasTestTag(C.Tag.profile_sign_out))
        ui.open(C.Tag.profile_settings, hasTestTag(C.Tag.settings_screen))
        ui.open(C.Tag.settings_about, hasTestTag(C.Tag.settings_about_screen))
        ui.open(C.Tag.settings_scan_notice, hasTestTag(C.Tag.prescription_scan_notice))
        compose.onNodeWithTag(C.Tag.prescription_scan_notice_accept).assertDoesNotExist()
        val uid = FirebaseEmulator.auth.currentUser!!.uid
        assertEquals(accepted, ScanNoticeSettingsProvider.forAccount(uid).accepted)
        ui.open(C.Tag.prescription_scan_notice_back, hasTestTag(C.Tag.settings_about_screen))
        ui.open(C.Tag.settings_back, hasTestTag(C.Tag.settings_screen))
        ui.open(C.Tag.settings_back, hasTestTag(C.Tag.profile_screen))
        ui.open(C.Tag.profile_back, hasTestTag(C.Tag.overview_shortcut_profile))
        ui.open(Tab.PRESCRIPTIONS.testTag, hasTestTag(C.Tag.prescriptions_scan_button))
      }
      try {
        rereadFromSettings(false)
        ui.open(C.Tag.prescriptions_scan_button, hasTestTag(C.Tag.prescription_scan_notice))
        compose.onNodeWithTag(C.Tag.prescription_scan_tip).assertDoesNotExist()
        compose.onNodeWithTag(C.Tag.prescription_scan_screen).assertDoesNotExist()
        ui.open(C.Tag.prescription_scan_notice_back, hasTestTag(C.Tag.prescriptions_scan_button))
        ui.open(C.Tag.prescriptions_scan_button, hasTestTag(C.Tag.prescription_scan_notice))
        ui.open(C.Tag.prescription_scan_notice_accept, hasTestTag(C.Tag.prescription_scan_tip))
        ui.open(C.Tag.prescription_scan_tip_got_it, hasTestTag(C.Tag.prescription_scan_screen))
        ui.waitFor(hasTestTag(C.Tag.prescription_scan_screen))
        ui.open(C.Tag.prescription_scan_close_button, hasTestTag(C.Tag.prescriptions_scan_button))
        rereadFromSettings(true)
        ui.open(C.Tag.prescriptions_scan_button, hasTestTag(C.Tag.prescription_scan_tip))
        compose.onNodeWithTag(C.Tag.prescription_scan_notice).assertDoesNotExist()
      } finally {
        runBlocking { FirebaseEmulator.firestore.enableNetwork().await() }
      }
      ui.open(C.Tag.prescription_scan_tip_got_it, hasTestTag(C.Tag.prescription_scan_screen))
      ui.open(C.Tag.prescription_scan_close_button, hasTestTag(C.Tag.prescriptions_scan_button))
      ui.open(Tab.OVERVIEW.testTag, hasTestTag(C.Tag.overview_shortcut_profile))
      ui.open(C.Tag.overview_shortcut_profile, hasTestTag(C.Tag.profile_sign_out))
      signOut()
      ui.open(C.Tag.google_sign_in_button, hasTestTag(C.Tag.overview_greeting))
      ui.open(Tab.PRESCRIPTIONS.testTag, hasTestTag(C.Tag.prescriptions_scan_button))
      ui.open(C.Tag.prescriptions_scan_button, hasTestTag(C.Tag.prescription_scan_notice))
    } finally {
      SignOutProvider.signOut.unregister(ScanNoticeSettingsProvider)
    }
  }

  @Test
  fun newPatient_usesEveryMainFeature() {
    addLigueEventTomorrow(title = "Gentle yoga")
    ui.startApp(signIn)

    signInAndOnboard(firstName = "Sam")
    addPrescription(doctor = "Dr Martin", medication = "Tamoxifen")
    addAppointmentTomorrow(title = "Oncology check-up")
    checkPlanningLandscape(title = "Oncology check-up")
    openMedicationAndItsPrescription("Tamoxifen")
    seeNextAppointmentOnOverview(title = "Oncology check-up")
    confirmRegistrationForLigueEvent(title = "Gentle yoga", place = "Ligue, Geneva")
    seeConfirmedEventInPlanning(title = "Gentle yoga", appointment = "Oncology check-up")
    logSymptom()
    deleteSymptom()
    seeProfileAndAddHospital(firstName = "Sam", hospital = "HUG Geneva")
    checkProfileLandscape()
    openSettingsAndReturnToProfile()
    signOut()
    signInAgain(firstName = "Sam", nextAppointment = "Oncology check-up")
    ui.open(C.Tag.overview_shortcut_profile, hasTestTag(C.Tag.profile_screen))
    ui.open(C.Tag.profile_settings, hasTestTag(C.Tag.settings_appearance))
    ui.waitFor(
        hasTestTag(C.Tag.settings_appearance) and
            (hasText(string(R.string.appearance_dark), substring = true) or
                hasAnyDescendant(hasText(string(R.string.appearance_dark))))
    )
  }

  /** A cached appointment reaches Android's real notification service and its tap opens details. */
  @Test
  fun appointmentReminder_deliversAndOpensItsAppointment() {
    ui.startApp(signIn)
    signInAndOnboard(firstName = "Sam")
    val context = compose.activity.applicationContext
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val device = UiDevice.getInstance(instrumentation)
    if (Build.VERSION.SDK_INT >= 33) {
      instrumentation.uiAutomation.grantRuntimePermission(
          context.packageName,
          Manifest.permission.POST_NOTIFICATIONS,
      )
    }
    if (Build.VERSION.SDK_INT >= 31) {
      instrumentation.uiAutomation
          .executeShellCommand("appops set ${context.packageName} SCHEDULE_EXACT_ALARM allow")
          .use { java.io.FileInputStream(it.fileDescriptor).readBytes() }
    }
    ReminderSchedulerProvider.install(context)
    AppointmentReminderPlansProvider.install(context)
    val scheduler = ReminderSchedulerProvider.scheduler
    val owner = checkNotNull(FirebaseEmulator.auth.currentUser).uid
    val id = runBlocking {
      AppointmentRepositoryProvider.repository.addAppointment(
          owner,
          Appointment(
              "",
              "Fictional reminder visit",
              Instant.now().plusSeconds(120),
              AppointmentType.OTHER,
          ),
      )
    }
    val manager = context.getSystemService(NotificationManager::class.java)
    val key = ReminderKey(owner, "appointment", id)
    val monitor = instrumentation.addMonitor(MainActivity::class.java.name, null, false)
    var opened: android.app.Activity? = null
    try {
      runBlocking {
        val result =
            kotlinx.coroutines.withTimeout(15_000) {
              ReconcileAppointmentReminders(AndroidAppointmentReminderText(context))
                  .observe()
                  .first { it != AppointmentReminderSync.IDLE }
            }
        org.junit.Assert.assertEquals(AppointmentReminderSync.SYNCHRONIZED, result)
      }
      compose.waitUntil(timeoutMillis = 15_000) {
        manager.activeNotifications.any {
          it.notification.extras.getString(android.app.Notification.EXTRA_TITLE) ==
              "Fictional reminder visit"
        }
      }
      val posted =
          manager.activeNotifications.first {
            it.notification.extras.getString(android.app.Notification.EXTRA_TITLE) ==
                "Fictional reminder visit"
          }
      posted.notification.contentIntent.send()
      opened = instrumentation.waitForMonitorWithTimeout(monitor, 10_000)
      assertTrue("Notification tap opens MainActivity", opened != null)
      compose.waitForIdle()
      // Through Compose's wait, which lets the app's coroutines run: the toolbar can render before
      // the repository answers, so wait for the loaded appointment
      ui.waitFor(
              hasTestTag(C.Tag.appointment_detail_content) and
                  hasAnyDescendant(hasText("Fictional reminder visit")),
              failure = "The notification must open the matching appointment.",
          )
          .assertIsDisplayed()
    } finally {
      scheduler.cancel(key)
      opened?.let { activity -> instrumentation.runOnMainSync { activity.finish() } }
      instrumentation.removeMonitor(monitor)
    }
  }

  /** A boot broadcast restores a real caregiver alarm offline without opening MainActivity. */
  @Test
  fun caregiverAppointmentReminders_restoreOfflineThroughTheBootJob() {
    val context = compose.activity.applicationContext
    installReminderRuntime(context)
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    if (Build.VERSION.SDK_INT >= 33)
        instrumentation.uiAutomation.grantRuntimePermission(
            context.packageName,
            Manifest.permission.POST_NOTIFICATIONS,
        )
    if (Build.VERSION.SDK_INT >= 31)
        instrumentation.uiAutomation
            .executeShellCommand("appops set ${context.packageName} SCHEDULE_EXACT_ALARM allow")
            .use { java.io.FileInputStream(it.fileDescriptor).readBytes() }
    val patient = "recovery-patient-$run"
    val owner = runBlocking {
      val caregiver = EmulatorTestData.createUser("caregiver-recovery")
      EmulatorTestData.createProfile("CAREGIVER", "Sam")
      EmulatorTestData.createRawDocument(
          "users/$patient/circle",
          caregiver,
          """{"firstName":{"stringValue":"Sam"},"permissions":{"arrayValue":{"values":[{"stringValue":"PLANNING"}]}}}""",
      )
      EmulatorTestData.createRawDocument(
          "users/$caregiver/patients",
          patient,
          """{"patientFirstName":{"stringValue":"Alex"},"remindAppointments":{"booleanValue":true}}""",
      )
      EmulatorTestData.createRawDocument(
          "users/$patient/appointments",
          "visit",
          """{"title":{"stringValue":"Cached recovery visit"},"createdAt":{"timestampValue":"${Instant.now()}"},"scheduledAt":{"timestampValue":"${Instant.now().plusSeconds(7200)}"},"type":{"stringValue":"OTHER"},"reminder":{"stringValue":"ONE_HOUR"}}""",
      )
      // Prime exactly the data a prior foreground session synchronized, then go fully offline.
      val db = FirebaseEmulator.firestore
      for (path in listOf("users/$caregiver", "users/$patient/circle/$caregiver")) db.document(path)
          .get(com.google.firebase.firestore.Source.SERVER)
          .await()
      for (path in listOf("users/$caregiver/patients", "users/$patient/appointments")) db
          .collection(path)
          .get(com.google.firebase.firestore.Source.SERVER)
          .await()
      caregiver
    }
    val key = ReminderKey(owner, "caregiver-appointment", "$patient/visit")
    try {
      runBlocking {
        assertEquals(
            com.github.se.oncompanion.domain.reminder.ReminderRestoration.COMPLETE,
            com.github.se.oncompanion.domain.reminder.RestoreReminders().restore(),
        )
      }
      assertEquals(1, registeredAlarmCount(key))
      ReminderSchedulerProvider.scheduler.cancel(key)
      assertEquals(0, registeredAlarmCount(key))
      runBlocking { FirebaseEmulator.firestore.disableNetwork().await() }
      com.github.se.oncompanion.model.reminder
          .ReminderBootReceiver()
          .onReceive(
              context,
              android.content.Intent(android.content.Intent.ACTION_BOOT_COMPLETED),
          )
      compose.waitUntil(15_000) { registeredAlarmCount(key) == 1 }
      // Repeated boot work replaces the same identity, rather than creating a second alarm.
      runBlocking {
        assertEquals(
            com.github.se.oncompanion.domain.reminder.ReminderRestoration.COMPLETE,
            com.github.se.oncompanion.domain.reminder.RestoreReminders().restore(),
        )
      }
      assertEquals(1, registeredAlarmCount(key))
    } finally {
      com.github.se.oncompanion.model.reminder.ReminderRecovery.foreground(context)
      ReminderSchedulerProvider.scheduler.cancel(key)
      runBlocking { FirebaseEmulator.firestore.enableNetwork().await() }
    }
  }

  /** A boot broadcast restores a real caregiver alarm offline without opening MainActivity. */
  @Test
  fun caregiverEventReminders_restoreOfflineThroughTheBootJob() {
    val context = compose.activity.applicationContext
    installReminderRuntime(context)
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    if (Build.VERSION.SDK_INT >= 33)
        instrumentation.uiAutomation.grantRuntimePermission(
            context.packageName,
            Manifest.permission.POST_NOTIFICATIONS,
        )
    if (Build.VERSION.SDK_INT >= 31)
        instrumentation.uiAutomation
            .executeShellCommand("appops set ${context.packageName} SCHEDULE_EXACT_ALARM allow")
            .use { java.io.FileInputStream(it.fileDescriptor).readBytes() }
    val patient = "event-recovery-patient-$run"
    val owner = runBlocking {
      val caregiver = EmulatorTestData.createUser("caregiver-event-recovery")
      EmulatorTestData.createProfile("CAREGIVER", "Sam")
      EmulatorTestData.createRawDocument(
          "users/$patient/circle",
          caregiver,
          """{"firstName":{"stringValue":"Sam"},"permissions":{"arrayValue":{"values":[{"stringValue":"EVENTS"}]}}}""",
      )
      EmulatorTestData.createRawDocument(
          "users/$caregiver/patients",
          patient,
          """{"patientFirstName":{"stringValue":"Alex"},"remindEvents":{"booleanValue":true}}""",
      )
      EmulatorTestData.createRawDocument(
          "events",
          "recovery-event-$run",
          """{"title":{"stringValue":"Cached recovery event"},"place":{"stringValue":"Fictional hall"},"summary":{"stringValue":"Fictional group"},"description":{"stringValue":"Fictional event"},"startAt":{"timestampValue":"${Instant.now().plusSeconds(7200)}"}}""",
      )
      EmulatorTestData.createRawDocument(
          "users/$patient/eventRegistrations",
          "recovery-event-$run",
          """{"confirmedAt":{"timestampValue":"${Instant.now()}"}}""",
      )
      // Prime exactly the data a prior foreground session synchronized, then go fully offline.
      val db = FirebaseEmulator.firestore
      for (path in
          listOf(
              "users/$caregiver",
              "users/$patient/circle/$caregiver",
              "events/recovery-event-$run",
          )) db.document(path).get(com.google.firebase.firestore.Source.SERVER).await()
      for (path in listOf("users/$caregiver/patients", "users/$patient/eventRegistrations")) db
          .collection(path)
          .get(com.google.firebase.firestore.Source.SERVER)
          .await()
      caregiver
    }
    val key = ReminderKey(owner, "caregiver-event", "$patient/recovery-event-$run")
    try {
      runBlocking {
        assertEquals(
            com.github.se.oncompanion.domain.reminder.ReminderRestoration.COMPLETE,
            com.github.se.oncompanion.domain.reminder.RestoreReminders().restore(),
        )
      }
      assertEquals(1, registeredAlarmCount(key))
      ReminderSchedulerProvider.scheduler.cancel(key)
      assertEquals(0, registeredAlarmCount(key))
      runBlocking { FirebaseEmulator.firestore.disableNetwork().await() }
      com.github.se.oncompanion.model.reminder
          .ReminderBootReceiver()
          .onReceive(
              context,
              android.content.Intent(android.content.Intent.ACTION_BOOT_COMPLETED),
          )
      compose.waitUntil(15_000) { registeredAlarmCount(key) == 1 }
      // Repeated boot work replaces the same identity, rather than creating a second alarm.
      runBlocking {
        assertEquals(
            com.github.se.oncompanion.domain.reminder.ReminderRestoration.COMPLETE,
            com.github.se.oncompanion.domain.reminder.RestoreReminders().restore(),
        )
      }
      assertEquals(1, registeredAlarmCount(key))
    } finally {
      com.github.se.oncompanion.model.reminder.ReminderRecovery.foreground(context)
      ReminderSchedulerProvider.scheduler.cancel(key)
      runBlocking { FirebaseEmulator.firestore.enableNetwork().await() }
    }
  }

  /** Real caregiver startup schedules and delivers without a manually collected coordinator. */
  @Test
  fun caregiverAppointmentReminder_activatesAndOpensThePatientsAppointment() {
    val context = compose.activity.applicationContext
    installReminderRuntime(context)
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    if (Build.VERSION.SDK_INT >= 33)
        instrumentation.uiAutomation.grantRuntimePermission(
            context.packageName,
            Manifest.permission.POST_NOTIFICATIONS,
        )
    if (Build.VERSION.SDK_INT >= 31)
        instrumentation.uiAutomation
            .executeShellCommand("appops set ${context.packageName} SCHEDULE_EXACT_ALARM allow")
            .use { java.io.FileInputStream(it.fileDescriptor).readBytes() }
    val patient = "reminder-patient-$run"
    val owner = runBlocking {
      val caregiver = EmulatorTestData.createUser("caregiver-reminder")
      EmulatorTestData.createProfile("CAREGIVER", "Sam")
      EmulatorTestData.createRawDocument(
          "users/$patient/circle",
          caregiver,
          """{"firstName":{"stringValue":"Sam"},"permissions":{"arrayValue":{"values":[{"stringValue":"PLANNING"}]}}}""",
      )
      EmulatorTestData.createRawDocument(
          "users/$caregiver/patients",
          patient,
          """{"patientFirstName":{"stringValue":"Alex"}}""",
      )
      EmulatorTestData.createRawDocument(
          "users/$patient/appointments",
          "visit",
          """{"title":{"stringValue":"Alex reminder visit"},"createdAt":{"timestampValue":"${Instant.now()}"},"scheduledAt":{"timestampValue":"${Instant.now().plusSeconds(1800)}"},"type":{"stringValue":"OTHER"},"reminder":{"stringValue":"ONE_HOUR"}}""",
      )
      caregiver
    }
    val key = ReminderKey(owner, "caregiver-appointment", "$patient/visit")
    val manager = context.getSystemService(NotificationManager::class.java)
    val monitor = instrumentation.addMonitor(MainActivity::class.java.name, null, false)
    var opened: android.app.Activity? = null
    try {
      context.startActivity(
          android.content
              .Intent(context, MainActivity::class.java)
              .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
      )
      opened = instrumentation.waitForMonitorWithTimeout(monitor, 10_000)
      assertTrue(opened != null)
      compose.waitUntil(15_000) {
        manager.activeNotifications.any { it.tag == key.uri().toString() }
      }
      val posted = manager.activeNotifications.single { it.tag == key.uri().toString() }
      assertTrue(
          posted.notification.extras
              .getString(android.app.Notification.EXTRA_TITLE)
              .orEmpty()
              .startsWith("Alex")
      )
      posted.notification.contentIntent.send()
      ui.waitFor(
              hasTestTag(C.Tag.appointment_detail_content) and
                  hasAnyDescendant(hasText("Alex reminder visit")),
              failure = "The caregiver reminder must open the patient's appointment",
          )
          .assertIsDisplayed()
    } finally {
      ReminderSchedulerProvider.scheduler.cancel(key)
      opened?.let { activity -> instrumentation.runOnMainSync { activity.finish() } }
      instrumentation.removeMonitor(monitor)
    }
  }

  /** A live caregiver event alarm posts and opens the matching patient registration. */
  @Test
  fun caregiverEventReminder_activatesAndOpensThePatientsEvent() {
    val context = compose.activity.applicationContext
    installReminderRuntime(context)
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    if (Build.VERSION.SDK_INT >= 33)
        instrumentation.uiAutomation.grantRuntimePermission(
            context.packageName,
            Manifest.permission.POST_NOTIFICATIONS,
        )
    if (Build.VERSION.SDK_INT >= 31)
        instrumentation.uiAutomation
            .executeShellCommand("appops set ${context.packageName} SCHEDULE_EXACT_ALARM allow")
            .use { java.io.FileInputStream(it.fileDescriptor).readBytes() }
    val patient = "reminder-patient-$run"
    val owner = runBlocking {
      val caregiver = EmulatorTestData.createUser("caregiver-event-reminder")
      EmulatorTestData.createProfile("CAREGIVER", "Sam")
      EmulatorTestData.createRawDocument(
          "users/$patient/circle",
          caregiver,
          """{"firstName":{"stringValue":"Sam"},"permissions":{"arrayValue":{"values":[{"stringValue":"EVENTS"}]}}}""",
      )
      EmulatorTestData.createRawDocument(
          "users/$caregiver/patients",
          patient,
          """{"patientFirstName":{"stringValue":"Alex"}}""",
      )
      EmulatorTestData.createRawDocument(
          "events",
          ligueEvent,
          """{"title":{"stringValue":"Community workshop"},"place":{"stringValue":"Fictional hall"},"summary":{"stringValue":"Fictional workshop"},"description":{"stringValue":"Fictional event for testing"},"startAt":{"timestampValue":"${Instant.now().plusSeconds(1800)}"}}""",
      )
      EmulatorTestData.createRawDocument(
          "users/$patient/eventRegistrations",
          ligueEvent,
          """{"confirmedAt":{"timestampValue":"${Instant.now()}"}}""",
      )
      caregiver
    }
    val key = ReminderKey(owner, "caregiver-event", "$patient/$ligueEvent")
    val manager = context.getSystemService(NotificationManager::class.java)
    val monitor = instrumentation.addMonitor(MainActivity::class.java.name, null, false)
    var opened: android.app.Activity? = null
    try {
      context.startActivity(
          android.content
              .Intent(context, MainActivity::class.java)
              .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
      )
      opened = instrumentation.waitForMonitorWithTimeout(monitor, 10_000)
      assertTrue(opened != null)
      compose.waitUntil(15_000) {
        manager.activeNotifications.any { it.tag == key.uri().toString() }
      }
      val posted = manager.activeNotifications.single { it.tag == key.uri().toString() }
      assertTrue(
          posted.notification.extras
              .getString(android.app.Notification.EXTRA_TITLE)
              .orEmpty()
              .startsWith("Alex")
      )
      val device = UiDevice.getInstance(instrumentation)
      device.openNotification()
      val notification = device.wait(Until.findObject(By.text("Alex · Community workshop")), 5_000)
      assertTrue("The Android shade shows the caregiver event notification", notification != null)
      notification.click()
      ui.waitFor(
              hasTestTag(C.Tag.event_detail_screen),
              failure = "The caregiver reminder opens the patient's event",
          )
          .assertIsDisplayed()
      // The screen can appear before its registration snapshot arrives.
      ui.waitFor(
              hasText(
                  context.getString(
                      R.string.event_detail_registration_confirmed_supporting_caregiver,
                      "Alex",
                  )
              ),
              failure = "The patient's confirmed registration loads",
          )
          .performScrollTo()
          .assertIsDisplayed()
    } finally {
      ReminderSchedulerProvider.scheduler.cancel(key)
      opened?.let { activity -> instrumentation.runOnMainSync { activity.finish() } }
      instrumentation.removeMonitor(monitor)
    }
  }

  /** A caregiver's medication reminder opens the prescription the patient shares with them. */
  @Test
  fun caregiverMedicationReminder_opensThePatientsPrescription() {
    val context = compose.activity.applicationContext
    installReminderRuntime(context)
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    if (Build.VERSION.SDK_INT >= 33)
        instrumentation.uiAutomation.grantRuntimePermission(
            context.packageName,
            Manifest.permission.POST_NOTIFICATIONS,
        )
    if (Build.VERSION.SDK_INT >= 31)
        instrumentation.uiAutomation
            .executeShellCommand("appops set ${context.packageName} SCHEDULE_EXACT_ALARM allow")
            .use { java.io.FileInputStream(it.fileDescriptor).readBytes() }
    val patient = "reminder-patient-$run"
    val owner = runBlocking {
      val caregiver = EmulatorTestData.createUser("caregiver-medication-reminder")
      EmulatorTestData.createProfile("CAREGIVER", "Sam")
      EmulatorTestData.createRawDocument(
          "users/$patient/circle",
          caregiver,
          """{"firstName":{"stringValue":"Sam"},"permissions":{"arrayValue":{"values":[{"stringValue":"PRESCRIPTIONS"}]}}}""",
      )
      EmulatorTestData.createRawDocument(
          "users/$caregiver/patients",
          patient,
          """{"patientFirstName":{"stringValue":"Alex"}}""",
      )
      // The app drops a medication without a start date, and a prescription without medications
      EmulatorTestData.createRawDocument(
          "users/$patient/prescriptions",
          "rx",
          """{"prescribedOn":{"timestampValue":"${Instant.now()}"},"createdAt":{"timestampValue":"${Instant.now()}"},"medications":{"arrayValue":{"values":[{"mapValue":{"fields":{"id":{"stringValue":"med"},"name":{"stringValue":"Fictional tablet"},"dosage":{"stringValue":"1 tablet"},"startDate":{"timestampValue":"${Instant.now()}"}}}}]}},"confirmation":{"stringValue":"CONFIRMED"}}""",
      )
      caregiver
    }
    // Scheduled for now, so Android rings it at once
    val key = ReminderKey(owner, "caregiver-medication", "$patient/rx/med@2030-01-01T09:00")
    ReminderSchedulerProvider.scheduler.schedule(
        Reminder(key, Instant.now(), "Alex · Fictional tablet", "1 tablet")
    )
    val manager = context.getSystemService(NotificationManager::class.java)
    val monitor = instrumentation.addMonitor(MainActivity::class.java.name, null, false)
    var opened: android.app.Activity? = null
    try {
      context.startActivity(
          android.content
              .Intent(context, MainActivity::class.java)
              .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
      )
      opened = instrumentation.waitForMonitorWithTimeout(monitor, 10_000)
      assertTrue(opened != null)
      compose.waitUntil(15_000) {
        manager.activeNotifications.any { it.tag == key.uri().toString() }
      }
      manager.activeNotifications
          .single { it.tag == key.uri().toString() }
          .notification
          .contentIntent
          .send()
      ui.waitFor(
              hasTestTag(C.Tag.prescription_detail_content) and
                  hasAnyDescendant(hasText("Fictional tablet")),
              failure = "The caregiver reminder must open the patient's prescription",
          )
          .assertIsDisplayed()
    } finally {
      ReminderSchedulerProvider.scheduler.cancel(key)
      opened?.let { activity -> instrumentation.runOnMainSync { activity.finish() } }
      instrumentation.removeMonitor(monitor)
    }
  }

  /**
   * A confirmation delivers an event reminder and its Android tap opens the existing event page.
   */
  @Test
  fun eventReminder_confirmationDeliversAndOpensItsEvent() {
    runBlocking {
      val token = signIn.getGoogleIdToken(compose.activity)
      FirebaseEmulator.auth
          .signInWithCredential(
              com.google.firebase.auth.GoogleAuthProvider.getCredential(token, null)
          )
          .await()
      EmulatorTestData.createProfile("PATIENT", "Sam")
      EmulatorTestData.signOut()
    }
    ui.startApp(signIn)
    ui.open(C.Tag.google_sign_in_button, hasTestTag(C.Tag.bottom_navigation_tab_events))
    val context = compose.activity.applicationContext
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val device = UiDevice.getInstance(instrumentation)
    val title = "Fictional reminder workshop"
    val starts = Instant.now().plusSeconds(1800)
    runBlocking {
      EmulatorTestData.createRawDocument(
          "events",
          ligueEvent,
          """{"title":{"stringValue":"$title"},"place":{"stringValue":"Ligue, Geneva"},
          "summary":{"stringValue":"Fictional class"},"description":{"stringValue":"Fictional workshop"},
          "startAt":{"timestampValue":"$starts"}}""",
      )
    }
    if (Build.VERSION.SDK_INT >= 33)
        instrumentation.uiAutomation.grantRuntimePermission(
            context.packageName,
            Manifest.permission.POST_NOTIFICATIONS,
        )
    if (Build.VERSION.SDK_INT >= 31)
        instrumentation.uiAutomation
            .executeShellCommand("appops set ${context.packageName} SCHEDULE_EXACT_ALARM allow")
            .use { java.io.FileInputStream(it.fileDescriptor).readBytes() }
    confirmRegistrationForLigueEvent(title, "Ligue, Geneva")
    ReminderSchedulerProvider.install(context)
    com.github.se.oncompanion.domain.reminder.EventRemindersProvider.install(context)
    val owner = checkNotNull(FirebaseEmulator.auth.currentUser).uid
    val scheduler = AlarmReminderScheduler(context)
    val key = ReminderKey(owner, "event", ligueEvent)
    val manager = context.getSystemService(NotificationManager::class.java)
    val monitor = instrumentation.addMonitor(MainActivity::class.java.name, null, false)
    var opened: android.app.Activity? = null
    try {
      runBlocking {
        val coordinator =
            com.github.se.oncompanion.domain.reminder.ReconcileEventReminders(
                AndroidEventReminderText(context),
                clock = Clock.offset(Clock.systemUTC(), Duration.ofSeconds(-2)),
            )
        val result =
            kotlinx.coroutines.withTimeout(15_000) {
              coordinator.observe().first {
                it != com.github.se.oncompanion.domain.reminder.EventReminderSync.IDLE
              }
            }
        org.junit.Assert.assertEquals(
            com.github.se.oncompanion.domain.reminder.EventReminderSync.SYNCHRONIZED,
            result,
        )
      }
      compose.waitUntil(15_000) {
        manager.activeNotifications.any {
          it.notification.extras.getString(android.app.Notification.EXTRA_TITLE) == title
        }
      }
      device.openNotification()
      val notification =
          device.wait(Until.findObject(By.pkg("com.android.systemui").text(title)), 10_000)
      assertTrue("The system shade shows the event notification", notification != null)
      notification.click()
      opened = instrumentation.waitForMonitorWithTimeout(monitor, 10_000)
      compose.waitForIdle()
      val detailShown =
          device.wait(
              Until.hasObject(By.text(context.getString(R.string.event_detail_title))),
              15_000,
          )
      val hierarchy = java.io.ByteArrayOutputStream()
      if (!detailShown) device.dumpWindowHierarchy(hierarchy)
      assertTrue("Event detail opens from the Android notification: $hierarchy", detailShown)
      assertTrue(device.wait(Until.hasObject(By.text(title)), 10_000))
    } finally {
      scheduler.cancel(key)
      opened?.let { activity -> instrumentation.runOnMainSync { activity.finish() } }
      instrumentation.removeMonitor(monitor)
    }
  }

  /** A medication reminder reaches Android's notifications, and its tap opens its prescription. */
  @Test
  fun medicationReminder_deliversAndOpensItsPrescription() {
    ui.startApp(signIn)
    signInAndOnboard(firstName = "Sam")
    val context = compose.activity.applicationContext
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val device = UiDevice.getInstance(instrumentation)
    if (Build.VERSION.SDK_INT >= 33) {
      instrumentation.uiAutomation.grantRuntimePermission(
          context.packageName,
          Manifest.permission.POST_NOTIFICATIONS,
      )
    }
    if (Build.VERSION.SDK_INT >= 31) {
      instrumentation.uiAutomation
          .executeShellCommand("appops set ${context.packageName} SCHEDULE_EXACT_ALARM allow")
          .use { java.io.FileInputStream(it.fileDescriptor).readBytes() }
    }
    ReminderSchedulerProvider.install(context)
    MedicationReminderPlansProvider.install(context)
    com.github.se.oncompanion.domain.reminder.EventRemindersProvider.install(context)
    val owner = checkNotNull(FirebaseEmulator.auth.currentUser).uid
    // The reminder is set a minute ago, for a clock two minutes behind: it's still to come for the
    // app, so it's scheduled, and Android rings it at once instead of in a minute
    val zone = ZoneId.systemDefault()
    val clock = Clock.offset(Clock.system(zone), Duration.ofMinutes(-2))
    val time = LocalTime.now(zone).minusMinutes(1).truncatedTo(ChronoUnit.MINUTES)
    val repository = MedicationRepositoryProvider.repository
    val prescriptionId = repository.newId()
    val medicationId = repository.newId()
    val today = LocalDate.now(clock)
    runBlocking {
      repository.addPrescription(
          owner,
          Prescription(
              prescriptionId,
              prescribedOn = today,
              medications =
                  listOf(
                      Medication(
                          medicationId,
                          prescriptionId,
                          "Fictional tablet",
                          dosage = "1 tablet",
                          startDate = today,
                          durationDays = 1,
                          reminderTimes = listOf(time),
                      )
                  ),
          ),
      )
    }
    val manager = context.getSystemService(NotificationManager::class.java)
    val key = ReminderKey(owner, "medication", "$prescriptionId/$medicationId@${today}T$time")
    val monitor = instrumentation.addMonitor(MainActivity::class.java.name, null, false)
    var opened: android.app.Activity? = null
    try {
      runBlocking {
        val result =
            kotlinx.coroutines.withTimeout(15_000) {
              ReconcileMedicationReminders(clock = clock, zoneId = zone).observe().first {
                it != MedicationReminderSync.IDLE
              }
            }
        org.junit.Assert.assertEquals(MedicationReminderSync.SYNCHRONIZED, result)
      }
      val posted = { notification: android.service.notification.StatusBarNotification ->
        notification.notification.extras.getString(android.app.Notification.EXTRA_TITLE) ==
            "Fictional tablet"
      }
      compose.waitUntil(timeoutMillis = 15_000) { manager.activeNotifications.any(posted) }
      device.openNotification()
      device.wait(Until.hasObject(By.text("Fictional tablet")), 5_000)
      device.pressBack()
      manager.activeNotifications.first(posted).notification.contentIntent.send()
      opened = instrumentation.waitForMonitorWithTimeout(monitor, 10_000)
      assertTrue("Notification tap opens MainActivity", opened != null)
      compose.waitForIdle()
      // Advance Compose while the asynchronously loaded prescription becomes visible.
      ui.waitFor(
              hasTestTag(C.Tag.prescription_detail_content) and
                  hasAnyDescendant(hasText("Fictional tablet")),
              failure = "The notification must open the matching prescription.",
          )
          .assertIsDisplayed()
    } finally {
      ReminderSchedulerProvider.scheduler.cancel(key)
      opened?.let { activity -> instrumentation.runOnMainSync { activity.finish() } }
      instrumentation.removeMonitor(monitor)
    }
  }

  @Test
  fun appointmentReminders_restoreOffline_andReturnAfterSignOutAndSignIn() {
    val context = compose.activity.applicationContext
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    if (Build.VERSION.SDK_INT >= 33)
        instrumentation.uiAutomation.grantRuntimePermission(
            context.packageName,
            Manifest.permission.POST_NOTIFICATIONS,
        )
    if (Build.VERSION.SDK_INT >= 31)
        instrumentation.uiAutomation
            .executeShellCommand("appops set ${context.packageName} SCHEDULE_EXACT_ALARM allow")
            .use { java.io.FileInputStream(it.fileDescriptor).readBytes() }
    installReminderRuntime(context)
    // AppHostActivity hosts navigation only; start the same observer MainActivity owns.
    compose.runOnUiThread { ViewModelProvider(compose.activity)[RemindersViewModel::class.java] }
    ui.startApp(signIn)
    signInAndOnboard(firstName = "Sam")
    val owner = checkNotNull(FirebaseEmulator.auth.currentUser).uid
    val id = runBlocking {
      AppointmentRepositoryProvider.repository.addAppointment(
          owner,
          Appointment(
              "",
              "Fictional recovery visit",
              Instant.now().plusSeconds(86400),
              AppointmentType.OTHER,
          ),
      )
    }
    val key = ReminderKey(owner, "appointment", id)
    val restore = com.github.se.oncompanion.domain.reminder.RestoreReminders()
    try {
      runBlocking {
        // Model category choices already cached by a previous foreground session.
        NotificationPreferencesRepositoryProvider.repository.set(
            owner,
            NotificationCategory.APPOINTMENTS,
            true,
        )
        NotificationPreferencesRepositoryProvider.repository.set(
            owner,
            NotificationCategory.MEDICATIONS,
            true,
        )
        FirebaseEmulator.firestore.waitForPendingWrites().await()
        FirebaseEmulator.firestore.disableNetwork().await()
        try {
          org.junit.Assert.assertEquals(
              com.github.se.oncompanion.domain.reminder.ReminderRestoration.COMPLETE,
              restore(),
          )
          assertTrue(AppointmentReminderPlansProvider.repository.read(owner).containsKey(id))
          assertTrue(hasRegisteredAlarm(key))
          ReminderSchedulerProvider.scheduler.cancel(key)
          org.junit.Assert.assertFalse(hasRegisteredAlarm(key))
          // Scheduling receipts survive Android losing alarms, as on reboot.
          org.junit.Assert.assertEquals(
              com.github.se.oncompanion.domain.reminder.ReminderRestoration.COMPLETE,
              restore(),
          )
          assertTrue("Offline recovery must register the Android alarm", hasRegisteredAlarm(key))
        } finally {
          FirebaseEmulator.firestore.enableNetwork().await()
        }
      }
      ui.open(C.Tag.overview_shortcut_profile, hasTestTag(C.Tag.profile_screen))
      signOut()
      assertTrue(AppointmentReminderPlansProvider.repository.read(owner).isEmpty())
      signInAgain(firstName = "Sam", nextAppointment = "Fictional recovery visit")
      compose.waitUntil(15_000) { hasRegisteredAlarm(key) }
      assertTrue(AppointmentReminderPlansProvider.repository.read(owner).containsKey(id))
    } finally {
      ReminderSchedulerProvider.scheduler.cancel(key)
    }
  }

  @Test
  fun eventReminder_restoresWithDefaultSettingsOffline_andAutomaticallyAfterSignIn() {
    val context = compose.activity.applicationContext
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    if (Build.VERSION.SDK_INT >= 33)
        instrumentation.uiAutomation.grantRuntimePermission(
            context.packageName,
            Manifest.permission.POST_NOTIFICATIONS,
        )
    if (Build.VERSION.SDK_INT >= 31)
        instrumentation.uiAutomation
            .executeShellCommand("appops set ${context.packageName} SCHEDULE_EXACT_ALARM allow")
            .use { java.io.FileInputStream(it.fileDescriptor).readBytes() }
    installReminderRuntime(context)
    // The test host needs the same auth observers MainActivity owns, before the user signs in.
    compose.runOnUiThread { ViewModelProvider(compose.activity)[RemindersViewModel::class.java] }
    ui.startApp(signIn)
    signInAndOnboard(firstName = "Sam")
    val owner = checkNotNull(FirebaseEmulator.auth.currentUser).uid
    val starts = Instant.now().plusSeconds(10800)
    runBlocking {
      EmulatorTestData.createRawDocument(
          "events",
          ligueEvent,
          """{"title":{"stringValue":"Fictional recovery workshop"},"place":{"stringValue":"Community room"},
          "summary":{"stringValue":"Summary"},"description":{"stringValue":"Description"},
          "startAt":{"timestampValue":"$starts"}}""",
      )
    }
    val key = ReminderKey(owner, "event", ligueEvent)
    try {
      confirmRegistrationForLigueEvent("Fictional recovery workshop", "Community room")
      compose.waitUntil(15_000) { registeredAlarmCount(key) == 1 }
      runBlocking {
        val db = FirebaseEmulator.firestore
        db.waitForPendingWrites().await()
        // Normal foreground observation must cache defaults without a settings write.
        assertEquals(
            NotificationPreferences(),
            NotificationPreferencesRepositoryProvider.repository.getCached(owner),
        )
        assertTrue(
            !db.collection("users")
                .document(owner)
                .collection("preferences")
                .document("notifications")
                .get(Source.CACHE)
                .await()
                .exists()
        )
        db.disableNetwork().await()
        try {
          ReminderSchedulerProvider.scheduler.cancel(key)
          assertEquals(0, registeredAlarmCount(key))
          // Only this offline reboot simulation invokes the bounded restoration pass.
          assertEquals(
              ReminderRestoration.COMPLETE,
              RestoreReminders()(),
          )
          assertEquals(1, registeredAlarmCount(key))
        } finally {
          db.enableNetwork().await()
        }
      }
      ui.open(C.Tag.bottom_navigation_tab_overview, hasTestTag(C.Tag.overview_greeting))
      ui.open(C.Tag.overview_shortcut_profile, hasTestTag(C.Tag.profile_screen))
      signOut()
      assertEquals(0, registeredAlarmCount(key))
      assertTrue(EventReminderPlansProvider.repository.read(owner).isEmpty())
      // No restore helper or manual refresh: returning through sign-in must restart live
      // collection.
      ui.open(
          C.Tag.google_sign_in_button,
          hasTestTag(C.Tag.overview_greeting) and hasText("Sam", substring = true),
      )
      compose.waitUntil(15_000) { registeredAlarmCount(key) == 1 }
      assertEquals(
          setOf(ligueEvent),
          EventReminderPlansProvider.repository.read(owner).keys,
      )
      assertEquals(1, registeredAlarmCount(key))
    } finally {
      ReminderSchedulerProvider.scheduler.cancel(key)
    }
  }

  @Test
  fun newPatient_invitesSomeoneToTheirCareCircle() {
    ui.startApp(signIn)

    signInAndOnboard(firstName = "Sam")
    inviteToCareCircle(firstName = "Julie")
  }

  /**
   * The patient dictates a symptom from the journal's Add symptom, then from the Overview's "Speak
   * how you feel", checks each draft and saves it; both are in the journal.
   */
  @Test
  fun newPatient_logsSymptomsByVoice() {
    // The phrases are English: the app parses what it hears in the phone's language, so a French
    // emulator would draft nothing from them
    Locale.setDefault(Locale.US)
    // The emulator can't hear anyone: the fake recognizer "hears" one phrase per dictation
    SpeechRecognizerProvider.recognizer =
        ScriptedSpeechRecognizer("I feel nauseous", "I'm really tired, about 7 out of 10")
    // Allowed beforehand: Android's own microphone dialog is outside the app
    InstrumentationRegistry.getInstrumentation()
        .uiAutomation
        .grantRuntimePermission(compose.activity.packageName, Manifest.permission.RECORD_AUDIO)
    ui.startApp(signIn)
    signInAndOnboard(firstName = "Sam")

    dictateSymptomFromJournal()
    speakHowYouFeelFromOverview()

    // Both dictated symptoms are in the journal
    ui.open(C.Tag.overview_journal_link, hasTestTag(C.Tag.symptom_journal_list))
    for (type in listOf(R.string.symptom_type_nausea, R.string.symptom_type_fatigue)) {
      ui.waitFor(hasText(string(type), substring = true) and hasClickAction())
    }
  }

  /** Every editable Profile field stays saved after visiting Settings and returning. */
  @Test
  fun editedProfile_survivesSettingsRoundTrip() {
    ui.startApp(signIn)
    signInAndOnboard(firstName = "Sam")
    ui.open(C.Tag.overview_shortcut_profile, hasTestTag(C.Tag.profile_edit))
    ui.open(C.Tag.profile_edit, hasTestTag(C.Tag.edit_profile_first_name))
    val fields =
        listOf(
            C.Tag.edit_profile_first_name to "Jamie",
            C.Tag.edit_profile_family_name to "Taylor",
            C.Tag.cancer_type_field to "Example type",
            C.Tag.hospital_field to "Example hospital",
        )
    for ((tag, value) in fields) ui.tag(tag).reveal().replaceText(value)
    ui.open(C.Tag.edit_profile_save, hasTestTag(C.Tag.profile_screen))
    ui.waitFor(hasTestTag(C.Tag.profile_name) and hasText("Jamie Taylor"))
    ui.open(C.Tag.profile_settings, hasTestTag(C.Tag.settings_screen))
    ui.open(C.Tag.settings_back, hasTestTag(C.Tag.profile_screen))

    // Check both the displayed profile and a fresh edit destination's persisted values.
    for ((tag, value) in
        listOf(
            C.Tag.profile_first_name to "Jamie",
            C.Tag.profile_family_name to "Taylor",
            C.Tag.profile_cancer_type to "Example type",
            C.Tag.profile_hospital to "Example hospital",
        )) {
      ui.waitFor(hasTestTag(tag) and hasAnyDescendant(hasText(value))).reveal().assertIsDisplayed()
    }
    ui.open(C.Tag.profile_edit, hasTestTag(C.Tag.edit_profile_first_name))
    for ((tag, value) in fields) ui.tag(tag).reveal().assertTextContains(value)
  }

  /** Settings survives a real rotation; toolbar and Android Back retain the same Profile. */
  @Test
  fun settingsRotation_backReturnsToTheSameProfile() {
    ui.startApp(signIn)
    signInAndOnboard(firstName = "Sam")
    ui.open(C.Tag.overview_shortcut_profile, hasTestTag(C.Tag.profile_edit))
    ui.tag(C.Tag.profile_settings).reveal().fullyVisible()
    try {
      for (systemBack in listOf(false, true)) {
        rotate(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, Configuration.ORIENTATION_PORTRAIT)
        ui.open(C.Tag.profile_settings, hasTestTag(C.Tag.settings_screen))
        ui.tag(C.Tag.settings_appearance).reveal().assertIsDisplayed()
        rotate(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
        ui.tag(C.Tag.settings_screen).assertIsDisplayed()
        ui.tag(C.Tag.settings_appearance).reveal().fullyVisible()
        ui.tag(C.Tag.settings_back).reveal().fullyVisible()
        if (systemBack) {
          compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
          ui.waitFor(hasTestTag(C.Tag.profile_screen))
        } else {
          ui.open(C.Tag.settings_back, hasTestTag(C.Tag.profile_screen))
        }
        ui.waitFor(hasTestTag(C.Tag.profile_name) and hasText("Sam")).reveal().assertIsDisplayed()
        ui.waitFor(
                hasTestTag(C.Tag.profile_email) and hasAnyDescendant(hasText("m1-$run@example.com"))
            )
            .reveal()
            .assertIsDisplayed()
        ui.tag(C.Tag.profile_settings).reveal().fullyVisible()
      }
    } finally {
      rotate(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, Configuration.ORIENTATION_PORTRAIT)
    }
  }

  // ---- steps ----

  /** Medication details and their source prescription return to the same selected Planning day. */
  private fun openMedicationAndItsPrescription(name: String) {
    val selectedDay =
        ui.tag(C.Tag.planning_heading).fetchSemanticsNode().config[SemanticsProperties.Text]
    ui.open(hasText(name), hasTestTag(C.Tag.medication_detail_prescription))
    ui.waitFor(hasText("20 mg")).assertIsDisplayed()
    ui.open(C.Tag.medication_detail_prescription, hasTestTag(C.Tag.prescription_detail_screen))
    // The prescription heading may repeat its only medication's name; target the medication card.
    ui.waitFor(
            hasText(name) and
                hasAnyAncestor(
                    SemanticsMatcher("is a prescription medication card") {
                      it.config
                          .getOrNull(SemanticsProperties.TestTag)
                          ?.startsWith(C.Tag.prescriptionDetailMedication("")) == true
                    }
                )
        )
        .reveal()
        .assertIsDisplayed()
    ui.open(C.Tag.prescription_detail_back_button, hasTestTag(C.Tag.medication_detail_screen))
    ui.open(C.Tag.medication_detail_back, hasTestTag(C.Tag.planning_screen))
    org.junit.Assert.assertEquals(
        selectedDay,
        ui.tag(C.Tag.planning_heading).fetchSemanticsNode().config[SemanticsProperties.Text],
    )
  }

  /** Rotation gives the agenda a full viewport without losing the selected appointment day. */
  private fun checkPlanningLandscape(title: String) {
    rotate(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
    try {
      ui.tag(C.Tag.planning_list).performScrollToNode(hasText(title))
      ui.waitFor(hasText(title)).fullyVisible()
      compose.onNodeWithTag(C.Tag.planning_week).assertIsNotDisplayed()
      ui.tag(C.Tag.bottom_navigation_tab_overview).fullyVisible()
    } finally {
      rotate(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, Configuration.ORIENTATION_PORTRAIT)
    }
  }

  /** Profile actions remain reachable after rotating the same signed-in patient's screen. */
  private fun checkProfileLandscape() {
    rotate(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, Configuration.ORIENTATION_LANDSCAPE)
    try {
      ui.tag(C.Tag.profile_sign_out).reveal().fullyVisible()
      compose.onNodeWithTag(C.Tag.profile_back).assertIsNotDisplayed()
      ui.tag(C.Tag.profile_edit).reveal().fullyVisible()
    } finally {
      rotate(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, Configuration.ORIENTATION_PORTRAIT)
    }
  }

  private fun rotate(requested: Int, expected: Int) {
    compose.runOnUiThread { compose.activity.requestedOrientation = requested }
    compose.waitUntil(10_000) { compose.activity.resources.configuration.orientation == expected }
    compose.waitForIdle()
  }

  private fun SemanticsNodeInteraction.fullyVisible() {
    val node = fetchSemanticsNode()
    val size = node.size
    assertTrue("The control must have drawable area", size.width > 0 && size.height > 0)
    assertTrue(
        "The whole control must fit in the viewport",
        node.boundsInRoot.width >= size.width && node.boundsInRoot.height >= size.height,
    )
  }

  /** Google sign-in, then onboarding as a patient: the Overview greets them by first name. */
  private fun signInAndOnboard(firstName: String) {
    ui.signInAndOnboard(
        firstName,
        C.Tag.onboarding_role_patient,
        hasTestTag(C.Tag.overview_greeting) and hasText(firstName, substring = true),
    )
  }

  /** From the Prescriptions tab: a prescription entered manually appears in its list. */
  private fun addPrescription(doctor: String, medication: String) {
    ui.open(Tab.PRESCRIPTIONS.testTag, hasTestTag(C.Tag.prescriptions_enter_manually_button))
    ui.open(
            C.Tag.prescriptions_enter_manually_button,
            hasTestTag(C.Tag.prescription_form_prescribed_by_field),
        )
        .typeText(doctor)
    ui.tag(C.Tag.prescription_form_medication_name_field).reveal().typeText(medication)
    ui.tag(C.Tag.prescription_form_dosage_field).reveal().typeText("20 mg")
    ui.tag(C.Tag.prescription_form_frequency_field).reveal().typeText("Once a day")
    // Saving returns to the list, which shows the new prescription
    ui.open(
        C.Tag.prescription_form_save_button,
        hasTestTag(C.Tag.prescriptions_list) and hasAnyDescendant(hasText(medication)),
    )
    ui.open(Tab.OVERVIEW.testTag, hasTestTag(C.Tag.overview_greeting))
  }

  /** From the Planning tab: an appointment added for tomorrow appears on that day. */
  private fun addAppointmentTomorrow(title: String) {
    ui.open(C.Tag.bottom_navigation_tab_planning, hasTestTag(C.Tag.planning_screen))

    selectTomorrowInPlanning()

    ui.open(C.Tag.planning_add, hasTestTag(C.Tag.appointment_title)).typeText(title)
    ui.tag(C.Tag.appointment_time).performClick()
    ui.tag(C.Tag.appointment_confirm).performClick()
    ui.tag(C.Tag.appointment_location).reveal().typeText("HUG, oncology")
    ui.open(C.Tag.appointment_reminder, hasTestTag(C.Tag.appointment_reminder_dialog))
    ui.tag(C.Tag.appointmentReminder("ONE_DAY")).performScrollTo().performClick()
    ui.tag(C.Tag.appointment_reminder).assertTextContains("1 day before")
    // Saving returns to the calendar, on the appointment's day
    ui.open(C.Tag.appointment_save, hasTestTag(C.Tag.planning_screen))
    scrollPlanningTo(title)
    ui.waitFor(hasText(title)).assertIsDisplayed()
  }

  /**
   * Scrolls Planning's list to [text] once it is there: the day's medications and the notification
   * notice can fill a small phone's list, whatever the weekday.
   */
  private fun scrollPlanningTo(text: String) =
      compose.awaitScrolledTo(C.Tag.planning_list, hasText(text), timeoutMillis = 15_000)

  /** The link between Planning and the Overview: the new appointment is the next one there. */
  private fun seeNextAppointmentOnOverview(title: String) {
    ui.open(
        C.Tag.bottom_navigation_tab_overview,
        hasTestTag(C.Tag.overview_next_up) and
            (hasText(title, substring = true) or hasAnyDescendant(hasText(title))),
    )
  }

  /**
   * The Events tab lists the Ligue's event, whose detail says where it takes place; the patient
   * confirms there that they registered with the organizer.
   */
  private fun confirmRegistrationForLigueEvent(title: String, place: String) {
    // The list only composes the cards on screen: scroll to ours first, in case earlier events
    // (e.g. left by a crashed run) push it down
    ui.open(C.Tag.bottom_navigation_tab_events, hasTestTag(C.Tag.events_list))
        .performScrollToKey(ligueEvent)
    ui.open(
        hasTestTag(C.Tag.eventCard(ligueEvent)),
        hasTestTag(C.Tag.event_detail_event_title) and hasText(title, substring = true),
    )
    ui.waitFor(hasTestTag(C.Tag.event_detail_location) and hasText(place, substring = true))
    ui.waitFor(hasTestTag(C.Tag.event_detail_confirm)).reveal().performClick()
    ui.waitFor(hasTestTag(C.Tag.event_detail_registration_confirmed))
    ui.open(C.Tag.event_detail_back, hasTestTag(C.Tag.events_list))
  }

  /**
   * The link between Events and Planning: the confirmed event shows on its day, next to the
   * patient's appointment.
   */
  private fun seeConfirmedEventInPlanning(title: String, appointment: String) {
    ui.open(C.Tag.bottom_navigation_tab_planning, hasTestTag(C.Tag.planning_screen))
    selectTomorrowInPlanning()

    for (text in listOf(appointment, title)) {
      scrollPlanningTo(text)
      ui.waitFor(hasText(text)).assertIsDisplayed()
    }
    openConfirmedEventFromMonth(title)
    ui.open(C.Tag.bottom_navigation_tab_overview, hasTestTag(C.Tag.overview_greeting))
  }

  /** From the Overview: a symptom logged in a few taps appears in the journal. */
  private fun logSymptom() {
    ui.open(C.Tag.overview_journal_link, hasTestTag(C.Tag.symptom_journal_add))
    ui.open(C.Tag.symptom_journal_add, hasTestTag(C.Tag.symptomAddType("FATIGUE"))).performClick()

    // Saving returns to the journal, with the new entry
    ui.open(
        C.Tag.symptom_add_save,
        hasTestTag(C.Tag.symptom_journal_list) and
            hasAnyDescendant(hasText(string(R.string.symptom_type_fatigue))),
    )
    ui.open(C.Tag.symptom_back_button, hasTestTag(C.Tag.overview_greeting))
  }

  /** From the journal: the symptom just logged is deleted after confirming, and is gone. */
  private fun deleteSymptom() {
    // The entry's row: the "This week" card above it also says "Most often: Fatigue", but can't be
    // tapped
    val entry =
        hasText(string(R.string.symptom_type_fatigue), substring = true) and hasClickAction()
    ui.open(C.Tag.overview_journal_link, entry)
    ui.open(entry, hasTestTag(C.Tag.symptom_detail_delete)).reveal().performClick()
    // Back in the journal, which is empty again
    ui.open(C.Tag.symptom_delete_confirm, hasTestTag(C.Tag.symptom_journal_empty))
    ui.open(C.Tag.symptom_back_button, hasTestTag(C.Tag.overview_greeting))
  }

  /**
   * From the journal's Add symptom: the patient speaks, sees what was heard, and the form comes
   * back drafted with the symptom picked; saving returns to the journal with the entry.
   */
  private fun dictateSymptomFromJournal() {
    ui.open(C.Tag.overview_journal_link, hasTestTag(C.Tag.symptom_journal_add))
    ui.open(C.Tag.symptom_journal_add, hasTestTag(C.Tag.symptom_add_speak))
    ui.open(C.Tag.symptom_add_speak, hasTestTag(C.Tag.symptom_voice_screen))
    reviewWhatWasHeard("I feel nauseous", type = "NAUSEA", pickedUp = R.string.symptom_type_nausea)
    ui.open(
        C.Tag.symptom_add_save,
        hasTestTag(C.Tag.symptom_journal_list) and
            hasAnyDescendant(hasText(string(R.string.symptom_type_nausea))),
    )
    ui.open(C.Tag.symptom_back_button, hasTestTag(C.Tag.overview_greeting))
  }

  /**
   * From the Overview's "Speak how you feel": the form opens already listening; once the drafted
   * symptom is saved, the patient is back on the Overview.
   */
  private fun speakHowYouFeelFromOverview() {
    ui.open(C.Tag.overview_speak, hasTestTag(C.Tag.symptom_voice_screen))
    val tired = "I'm really tired, about 7 out of 10"
    // The strength said is picked up with its symptom
    val fatigue = string(R.string.symptom_type_fatigue)
    ui.waitFor(
        hasTestTag(C.Tag.symptom_voice_picked_up) and
            hasAnyDescendant(hasText(string(R.string.symptom_strength_chip, fatigue, 7)))
    )
    reviewWhatWasHeard(tired, type = "FATIGUE", pickedUp = R.string.symptom_type_fatigue)
    // The strength reached the form, not only the preview
    ui.tag(C.Tag.symptom_add_intensity_value).reveal().assertTextContains("7/10", substring = true)
    ui.open(C.Tag.symptom_add_save, hasTestTag(C.Tag.overview_greeting))
  }

  /**
   * On the voice screen, once the patient stopped speaking: the [transcript] is shown with the
   * symptom picked up from it ([pickedUp], with its strength if one was said); Done fills the form,
   * which says it was drafted and has [type] picked, for the patient to check before saving.
   */
  private fun reviewWhatWasHeard(transcript: String, type: String, pickedUp: Int) {
    // Heard, not still listening: the phone sent the whole text
    ui.waitFor(
        hasTestTag(C.Tag.symptom_voice_headline) and hasText(string(R.string.symptom_voice_heard))
    )
    // The card's tag is on its Surface, the text in a child
    ui.waitFor(
        hasTestTag(C.Tag.symptom_voice_transcript) and
            hasAnyDescendant(hasText(transcript, substring = true))
    )
    ui.waitFor(
        hasTestTag(C.Tag.symptom_voice_picked_up) and
            hasAnyDescendant(hasText(string(pickedUp), substring = true))
    )
    ui.open(C.Tag.symptom_voice_done, hasTestTag(C.Tag.symptom_add_drafted))
    ui.tag(C.Tag.symptomAddType(type)).reveal().assertIsSelected()
  }

  /** The profile shows the onboarding first name; a hospital entered there is saved. */
  private fun seeProfileAndAddHospital(firstName: String, hospital: String) {
    ui.open(
        C.Tag.overview_shortcut_profile,
        hasTestTag(C.Tag.profile_name) and hasText(firstName, substring = true),
    )

    ui.open(C.Tag.profile_edit, hasTestTag(C.Tag.hospital_field)).reveal().typeText(hospital)
    // Typing remains manual: only an explicit Search may start a lookup, and Save stays usable.
    compose.onNodeWithTag(C.Tag.hospital_loading).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.hospital_results).assertDoesNotExist()
    ui.tag(C.Tag.edit_profile_save).reveal().performClick()

    ui.waitFor(
        hasTestTag(C.Tag.profile_hospital) and
            (hasText(hospital, substring = true) or hasAnyDescendant(hasText(hospital)))
    )
  }

  /** Settings is reachable from the real patient Profile and Back retains that profile. */
  private fun openSettingsAndReturnToProfile() {
    ui.open(C.Tag.profile_settings, hasTestTag(C.Tag.settings_screen))
    ui.open(C.Tag.settings_appearance, hasTestTag(C.Tag.appearance_dark))
    ui.tag(C.Tag.appearance_light).reveal().performClick()
    ui.waitFor(hasTestTag(C.Tag.appearance_light) and isSelected())
    ui.open(C.Tag.settings_back, hasTestTag(C.Tag.settings_appearance))
    ui.open(C.Tag.settings_appearance, hasTestTag(C.Tag.appearance_dark))
    ui.tag(C.Tag.appearance_dark).reveal().performClick()
    ui.waitFor(hasTestTag(C.Tag.appearance_dark) and isSelected())
    ui.open(C.Tag.settings_back, hasTestTag(C.Tag.settings_appearance))
    ui.waitFor(
        hasTestTag(C.Tag.settings_appearance) and
            (hasText(string(R.string.appearance_dark), substring = true) or
                hasAnyDescendant(hasText(string(R.string.appearance_dark))))
    )
    saveDateAndTimeFormatsAndReopen()
    ui.open(C.Tag.settings_back, hasTestTag(C.Tag.profile_screen))
  }

  /** Exercises both format destinations through the Activity and the real device settings store. */
  private fun saveDateAndTimeFormatsAndReopen() {
    val twelveHour = C.Tag.settingsTimeChoice(TimeFormatPreference.TWELVE_HOUR.name)
    val isoDate = C.Tag.settingsDateChoice(DateFormatPreference.YEAR_MONTH_DAY.name)

    ui.open(C.Tag.settings_date_time, hasTestTag(C.Tag.settings_date_time_screen))
    ui.open(C.Tag.settings_time_format, hasTestTag(C.Tag.settings_time_format_screen))
    ui.tag(twelveHour).reveal().performClick()
    ui.waitFor(hasTestTag(twelveHour) and isSelected())
    ui.open(C.Tag.settings_back, hasTestTag(C.Tag.settings_date_time_screen))
    ui.open(C.Tag.settings_date_format, hasTestTag(C.Tag.settings_date_format_screen))
    ui.tag(isoDate).reveal().performClick()
    ui.waitFor(hasTestTag(isoDate) and isSelected())
    ui.open(C.Tag.settings_back, hasTestTag(C.Tag.settings_date_time_screen))
    ui.open(C.Tag.settings_back, hasTestTag(C.Tag.settings_screen))

    ui.open(C.Tag.settings_date_time, hasTestTag(C.Tag.settings_date_time_screen))
    ui.open(C.Tag.settings_time_format, hasTestTag(C.Tag.settings_time_format_screen))
    ui.tag(twelveHour).reveal().assertIsSelected()
    ui.open(C.Tag.settings_back, hasTestTag(C.Tag.settings_date_time_screen))
    ui.open(C.Tag.settings_date_format, hasTestTag(C.Tag.settings_date_format_screen))
    ui.tag(isoDate).reveal().assertIsSelected()
    ui.open(C.Tag.settings_back, hasTestTag(C.Tag.settings_date_time_screen))
    ui.tag(C.Tag.settings_format_preview)
        .reveal()
        .assertTextContains("2026-11-18", substring = true)
    ui.open(C.Tag.settings_back, hasTestTag(C.Tag.settings_screen))
  }

  /**
   * From the Overview: the patient invites someone to their care circle, who then appears in it as
   * waiting to join. The caregiver joining with the invite code is in [M2EndToEndTest], on a second
   * account.
   */
  private fun inviteToCareCircle(firstName: String) {
    // A new patient's circle is empty: the care circle button's sheet offers to add someone
    ui.open(C.Tag.circle_button, hasTestTag(C.Tag.circle_sheet_add_someone))
    ui.open(C.Tag.circle_sheet_add_someone, hasTestTag(C.Tag.care_circle_form_first_name))
        .typeText(firstName)
    ui.tag(C.Tag.care_circle_form_relationship).reveal().performClick()
    // On a short screen the menu scrolls, and an option below its visible part can't be tapped
    ui.waitFor(hasTestTag(C.Tag.careCircleFormRelationshipOption("DAUGHTER")))
        .reveal()
        .performClick()
    // Without a relationship Save does nothing, so a missed pick fails here, not at the invite code
    ui.waitFor(
        hasTestTag(C.Tag.care_circle_form_relationship) and
            hasText(string(R.string.relationship_daughter))
    )
    // Saving shows the invite code to share, in place of the form
    ui.open(C.Tag.care_circle_form_save_button, hasTestTag(C.Tag.care_circle_invite_code))

    // Back returns to the circle, where the invitation is pending
    ui.open(
        C.Tag.care_circle_invite_back_button,
        hasTestTag(C.Tag.care_circle_member_list) and
            hasAnyDescendant(hasTestTag(C.Tag.care_circle_pending_section)) and
            hasAnyDescendant(hasText(firstName, substring = true)),
    )
  }

  /** Signing out, after confirming, goes back to the sign-in screen. */
  private fun signOut() {
    ui.open(C.Tag.profile_sign_out, hasTestTag(C.Tag.profile_sign_out_confirm))
    ui.open(C.Tag.profile_sign_out_confirm, hasTestTag(C.Tag.sign_in_screen))
  }

  /**
   * A returning user: signing in again with the same account goes straight to the Overview, without
   * onboarding, and their data is still there.
   */
  private fun signInAgain(firstName: String, nextAppointment: String) {
    ui.open(
        C.Tag.google_sign_in_button,
        hasTestTag(C.Tag.overview_greeting) and hasText(firstName, substring = true),
    )
    ui.waitFor(
        hasTestTag(C.Tag.overview_next_up) and
            (hasText(nextAppointment, substring = true) or
                hasAnyDescendant(hasText(nextAppointment)))
    )
    // The waitFor above is the check: nothing clicks through onboarding, so reaching the greeting
    // means it was skipped
  }

  /**
   * In Planning's Month, tomorrow lists the confirmed event, and its row opens it; back on
   * Planning, the List is shown again. Tomorrow is in this month's grid unless the month ends on a
   * Sunday.
   */
  private fun openConfirmedEventFromMonth(title: String) {
    ui.tag(C.Tag.planning_view_month).performClick()
    ui.tag(C.Tag.planning_month_grid)
    val tomorrow = C.Tag.planningMonthDay(LocalDate.now().plusDays(1).toString())
    if (!ui.exists(hasTestTag(tomorrow))) ui.tag(C.Tag.planning_next).performClick()
    ui.waitFor(hasTestTag(tomorrow)).performClick()
    scrollPlanningTo(title)
    ui.open(hasText(title), hasTestTag(C.Tag.event_detail_back))
    // Back on Month: the grid scrolled away with the rows, the switcher stays
    ui.open(C.Tag.event_detail_back, hasTestTag(C.Tag.planning_view_month) and isSelected())
    ui.tag(C.Tag.planning_view_list).performClick()
  }

  // ---- helpers ----

  /** In Planning, selects tomorrow, which can be in next week's calendar. */
  private fun selectTomorrowInPlanning() {
    val tomorrow = C.Tag.planningDay(LocalDate.now().plusDays(1).toString())
    if (!ui.exists(hasTestTag(tomorrow))) ui.tag(C.Tag.planning_next).performClick()
    ui.waitFor(hasTestTag(tomorrow)).performClick()
  }

  /** Writes a Ligue event for tomorrow at 15:00, as the Firebase console would. */
  private fun addLigueEventTomorrow(title: String) = runBlocking {
    val startAt =
        LocalDate.now().plusDays(1).atTime(15, 0).atZone(ZoneId.systemDefault()).toInstant()
    EmulatorTestData.createRawDocument(
        "events",
        ligueEvent,
        """{"title": {"stringValue": "$title"}, "place": {"stringValue": "Ligue, Geneva"},
           "summary": {"stringValue": "A gentle class"},
           "description": {"stringValue": "Gentle yoga for patients."},
           "startAt": {"timestampValue": "$startAt"}}""",
    )
  }

  // Keep fluent journey steps while sharing all interaction behavior with [M2EndToEndTest].
  private fun SemanticsNodeInteraction.typeText(value: String) = ui.typeText(this, value)

  private fun SemanticsNodeInteraction.replaceText(value: String) = ui.replaceText(this, value)

  private fun SemanticsNodeInteraction.reveal() = ui.reveal(this)

  private fun string(id: Int, vararg args: Any) = compose.activity.getString(id, *args)
}
