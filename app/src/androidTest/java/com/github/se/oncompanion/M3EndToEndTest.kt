// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.os.Build
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescriptionExactly
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.github.se.oncompanion.domain.reminder.MedicationReminderSync
import com.github.se.oncompanion.domain.reminder.ReconcileCaregiverMedicationReminders
import com.github.se.oncompanion.domain.reminder.ReconcileMedicationReminders
import com.github.se.oncompanion.domain.reminder.installReminderRuntime
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.reminder.AndroidCaregiverMedicationReminderText
import com.github.se.oncompanion.model.reminder.MedicationReminderPlansProvider
import com.github.se.oncompanion.model.reminder.ReminderKey
import com.github.se.oncompanion.model.reminder.ReminderSchedulerProvider
import com.github.se.oncompanion.model.reminder.uri
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.navigation.Tab
import com.github.se.oncompanion.ui.reminder.RemindersViewModel
import com.github.se.oncompanion.utils.CareCircleJourney
import com.github.se.oncompanion.utils.EndToEndTestDriver
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.registeredAlarmCount
import com.google.firebase.firestore.Source
import java.io.FileInputStream
import java.time.Clock
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The journeys of a patient and a caregiver, on two accounts, through real screens, Android's
 * alarms and notifications, and the Firebase emulators. Only Google's account picker is replaced,
 * and the clock of the medication reminders runs behind (see [startReminders]).
 */
@RunWith(AndroidJUnit4::class)
class M3EndToEndTest {
  @get:Rule val compose = createAndroidComposeRule<AppHostActivity>()

  private val ui = EndToEndTestDriver(compose)
  private val journey = CareCircleJourney(compose, ui, "m3")
  private val patient = journey.patient
  private val caregiver = journey.caregiver
  private val medication = "Fictional tablet ${journey.run.take(8)}"
  private val zone = ZoneId.systemDefault()

  // The reminders the app runs while it is open, collected here as MainActivity collects them
  private val reminderStore = ViewModelStore()
  private lateinit var reminders: RemindersViewModel
  // Every alarm the journey expects, cancelled at the end even when a step fails
  private val keys = mutableListOf<ReminderKey>()

  /** Starts signed out and tracks only this run's newly created identities. */
  @Before fun setUp() = journey.start()

  /** Stops the reminders and cancels their alarms, then removes both accounts. */
  @After
  fun tearDown() =
      journey.cleanUp(
          { compose.runOnUiThread { reminderStore.clear() } },
          // A lambda, not `scheduler::cancel`: the scheduler is read only when there is an alarm to
          // cancel, since a journey without reminders never installs it
          { keys.forEach { ReminderSchedulerProvider.scheduler.cancel(it) } },
      )

  /**
   * A prescription the caregiver adds reminds nobody until the patient confirms it with a time;
   * then it reminds the patient, whose reminder opens it, and the caregiver; once the patient stops
   * sharing Prescriptions, it reminds only the patient.
   */
  @Test
  fun caregiversPrescription_remindsOnceConfirmed_andTheCaregiverWhileShared() {
    startReminders()
    journey.inviteAndJoin(addPrescriptions = true)
    val patientUid = checkNotNull(patient.uid)
    val caregiverUid = checkNotNull(caregiver.uid)

    // The caregiver adds the prescription: the patient chooses its reminders, so it has none yet
    addPrescriptionAsTheCaregiver()
    val (prescriptionId, medicationId) = savedPrescription(patientUid)
    assertNoMedicationReminder(caregiverUid, caregiver = true)
    journey.signOutThroughProfile()

    journey.signIn(patient, journey.patientGreeting())
    ui.open(Tab.PRESCRIPTIONS.testTag, hasTestTag(C.Tag.prescriptions_list))
    ui.waitFor(hasTestTag(C.Tag.prescriptionsItem(prescriptionId)))
    assertNoMedicationReminder(patientUid, caregiver = false)

    // The patient confirms it, reminded at the start of this hour: already passed, so it rings now
    ui.open(
        C.Tag.prescriptionsItem(prescriptionId),
        hasTestTag(C.Tag.prescription_confirm_notice),
    )
    val now = ZonedDateTime.now(zone)
    val time = LocalTime.of(now.hour, 0)
    val today = now.toLocalDate()
    chooseReminderTime(time)
    ui.open(C.Tag.prescription_form_save_button, hasTestTag(C.Tag.prescriptions_list))
    val item = "$prescriptionId/$medicationId"
    val patientToday = key(patientUid, ReconcileMedicationReminders.FEATURE, item, today, time)
    val patientTomorrow =
        key(patientUid, ReconcileMedicationReminders.FEATURE, item, today.plusDays(1), time)
    openTheRingingReminder(patientToday)
    compose.waitUntil(TIMEOUT_MS) { registeredAlarmCount(patientTomorrow) == 1 }
    ui.open(Tab.OVERVIEW.testTag, journey.patientGreeting())
    journey.signOutThroughProfile()

    // The caregiver's own reminder, named after the patient
    journey.signIn(caregiver, journey.caregiverTitle())
    val shared = "$patientUid/$item"
    val feature = ReconcileCaregiverMedicationReminders.FEATURE
    val caregiverToday = key(caregiverUid, feature, shared, today, time)
    val caregiverTomorrow = key(caregiverUid, feature, shared, today.plusDays(1), time)
    val title =
        compose.activity.getString(
            R.string.caregiver_medication_reminder_title,
            patient.firstName,
            medication,
        )
    assertEquals(title, ringingTitle(caregiverToday))
    compose.waitUntil(TIMEOUT_MS) { registeredAlarmCount(caregiverTomorrow) == 1 }
    journey.signOutThroughProfile()

    // The patient stops sharing Prescriptions: their own reminder stays
    journey.signIn(patient, journey.patientGreeting())
    journey.assertAcceptedMember()
    stopSharingPrescriptions()
    compose.waitUntil(TIMEOUT_MS) { registeredAlarmCount(patientTomorrow) == 1 }
    ui.open(C.Tag.care_circle_member_back_button, hasTestTag(C.Tag.care_circle_member_list))
    ui.open(C.Tag.care_circle_back_button, journey.patientGreeting())
    journey.signOutThroughProfile()

    // The caregiver's Overview says Prescriptions are private; their reminders follow
    journey.signIn(caregiver, journey.caregiverTitle())
    ui.waitFor(hasTestTag(C.Tag.caregiverOverviewPrivate("PRESCRIPTIONS")))
    assertNoMedicationReminder(caregiverUid, caregiver = true)
    assertEquals(0, registeredAlarmCount(caregiverToday))
    assertEquals(0, registeredAlarmCount(caregiverTomorrow))
  }

  /**
   * A symptom the caregiver logs offline is saved on their phone at once; back online, both of its
   * queued writes (the entry, then its notification) reach the server, and the patient finds it
   * credited to the caregiver and as news in "Your circle", which clears once seen.
   */
  @Test
  fun caregiversOfflineSymptom_reachesThePatient_creditedAndAsNews() {
    journey.inviteAndJoin()
    val notes = "Offline nausea ${journey.run.take(8)}"

    // Offline on the caregiver's phone: the form closes as saved and the entry is listed at once
    ui.open(C.Tag.caregiver_overview_full_journal, hasTestTag(C.Tag.symptom_journal_add))
    ui.open(C.Tag.symptom_journal_add, hasTestTag(C.Tag.symptomAddType("NAUSEA"))).performClick()
    ui.reveal(ui.tag(C.Tag.symptom_add_notes)).let { ui.replaceText(it, notes) }
    runBlocking { FirebaseEmulator.firestore.disableNetwork().await() }
    try {
      ui.open(C.Tag.symptom_add_save, hasTestTag(C.Tag.symptom_journal_list))
      assertListed(notes)
    } finally {
      runBlocking { FirebaseEmulator.firestore.enableNetwork().await() }
    }

    // Back online: signing out clears the phone, so the queued writes must be on the server first
    runBlocking {
      withTimeout(TIMEOUT_MS) { FirebaseEmulator.firestore.waitForPendingWrites().await() }
    }
    ui.open(C.Tag.symptom_back_button, journey.caregiverTitle())
    journey.signOutThroughProfile()

    // The patient: news on the circle button, the caregiver's symptom in "Your circle"
    journey.signIn(patient, journey.patientGreeting())
    ui.waitFor(hasTestTag(C.Tag.circle_button_dot), unmerged = true)
    ui.open(C.Tag.circle_button, hasText("logged for you", substring = true))
    val nausea = compose.activity.getString(R.string.symptom_type_nausea)
    val opensTheEntry = symptomNews(C.Tag::circleSheetOpen)
    ui.waitFor(opensTheEntry and hasText(nausea, substring = true))

    // Its card opens the entry, credited to the caregiver under the patient's name for them
    ui.open(opensTheEntry, hasTestTag(C.Tag.symptom_detail_content))
    ui.reveal(ui.waitFor(hasTestTag(C.Tag.symptom_detail_notes) and journey.text(notes)))
    val addedBy = compose.activity.getString(R.string.symptom_added_by, journey.circleName)
    ui.waitFor(hasTestTag(C.Tag.added_by) and hasText(addedBy), unmerged = true)

    // Seen: back on the Overview the news is gone
    ui.open(C.Tag.symptom_back_button, journey.patientGreeting())
    ui.waitFor(hasTestTag(C.Tag.circle_button_dot), unmerged = true, gone = true)
  }

  /** The journal lists the entry with [notes], as a Nausea entry. */
  private fun assertListed(notes: String) {
    val row =
        SemanticsMatcher("a symptom row") {
          it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("symptom_journal_item_") ==
              true
        } and journey.text(notes)
    ui.tag(C.Tag.symptom_journal_list).performScrollToNode(row)
    val nausea = compose.activity.getString(R.string.symptom_type_nausea)
    ui.waitFor(row and journey.text(nausea)).assertIsDisplayed()
  }

  /**
   * A "Your circle" control about a logged symptom, tagged by [tag]. Its notification's ID holds
   * the entry's, which the test doesn't know: it is found by its kind.
   */
  private fun symptomNews(tag: (String) -> String) =
      SemanticsMatcher("symptom news") {
        it.config
            .getOrNull(SemanticsProperties.TestTag)
            ?.startsWith(tag("${NotificationKind.SYMPTOM_LOGGED}_")) == true
      }

  /**
   * Runs the app's reminders, their clock [CLOCK_BEHIND] behind the phone's: a time that just
   * passed is still to come for them, so they schedule it and Android rings it at once.
   */
  private fun startReminders() {
    val context = compose.activity.applicationContext
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    // Both are granted by default before Android asks for them
    if (Build.VERSION.SDK_INT >= 33)
        instrumentation.uiAutomation.grantRuntimePermission(
            context.packageName,
            Manifest.permission.POST_NOTIFICATIONS,
        )
    if (Build.VERSION.SDK_INT >= 31)
        instrumentation.uiAutomation
            .executeShellCommand("appops set ${context.packageName} SCHEDULE_EXACT_ALARM allow")
            .use { FileInputStream(it.fileDescriptor).readBytes() }
    installReminderRuntime(context)
    val clock = Clock.offset(Clock.system(zone), CLOCK_BEHIND.negated())
    val factory = viewModelFactory {
      initializer {
        RemindersViewModel(
            SavedStateHandle(),
            medicationReminders = ReconcileMedicationReminders(clock = clock, zoneId = zone),
            caregiverMedicationReminders =
                ReconcileCaregiverMedicationReminders(
                    AndroidCaregiverMedicationReminderText(context),
                    clock = clock,
                    zoneId = zone,
                ),
        )
      }
    }
    compose.runOnUiThread {
      reminders = ViewModelProvider(reminderStore, factory)[RemindersViewModel::class.java]
    }
  }

  /** From the caregiver's Overview, enters the prescription by hand, back to the Overview. */
  private fun addPrescriptionAsTheCaregiver() {
    // The patient takes no medication yet: the shortcut, not the medications card, opens the list
    ui.open(
        C.Tag.overview_shortcut_prescriptions,
        hasTestTag(C.Tag.prescriptions_enter_manually_button),
    )
    ui.typeText(
        ui.open(
            C.Tag.prescriptions_enter_manually_button,
            hasTestTag(C.Tag.prescription_form_prescribed_by_field),
        ),
        "Dr Martin",
    )
    ui.typeText(ui.reveal(ui.tag(C.Tag.prescription_form_medication_name_field)), medication)
    ui.typeText(ui.reveal(ui.tag(C.Tag.prescription_form_dosage_field)), "1 tablet")
    ui.typeText(ui.reveal(ui.tag(C.Tag.prescription_form_frequency_field)), "Once a day")
    ui.open(
        C.Tag.prescription_form_save_button,
        hasTestTag(C.Tag.prescriptions_list) and hasAnyDescendant(hasText(medication)),
    )
    ui.open(C.Tag.prescriptions_back_button, journey.caregiverTitle())
  }

  /** The IDs of the patient's only prescription and of its medication, waiting for them. */
  private fun savedPrescription(patientUid: String): Pair<String, String> = runBlocking {
    withTimeout(TIMEOUT_MS) { FirebaseEmulator.firestore.waitForPendingWrites().await() }
    val saved =
        FirebaseEmulator.firestore
            .collection("users")
            .document(patientUid)
            .collection("prescriptions")
            .get(Source.SERVER)
            .await()
            .documents
            .single()
    assertEquals("PENDING", saved.getString("confirmation"))
    val medications = saved.get("medications") as List<*>
    saved.id to ((medications.single() as Map<*, *>)["id"] as String)
  }

  /**
   * Once the signed-in account's medication reminders are up to date, none is planned for [owner],
   * the [caregiver]'s or the patient's.
   */
  private fun assertNoMedicationReminder(owner: String, caregiver: Boolean) {
    compose.waitUntil(TIMEOUT_MS) {
      val state = reminders.uiState.value
      val sync = if (caregiver) state.caregiverMedicationSync else state.medicationSync
      sync == MedicationReminderSync.SYNCHRONIZED
    }
    val plans =
        if (caregiver) MedicationReminderPlansProvider.caregiver
        else MedicationReminderPlansProvider.repository
    assertEquals(emptyMap<String, Any>(), plans.read(owner))
  }

  /** Turns the open medication's reminder on and sets it to [time] on the picker's clock. */
  private fun chooseReminderTime(time: LocalTime) {
    ui.reveal(ui.tag(C.Tag.medication_reminders_switch)).assertIsOff().performClick()
    ui.open(C.Tag.medicationReminderTime(0), hasTestTag(C.Tag.medication_reminders_picker))
    // The clock shows 24 hours or 12 and a period, as the phone is set
    val hour = time.hour
    val inTwelve = if (hour % 12 == 0) 12 else hour % 12
    val twentyFour = clockNumber("$hour hours")
    if (ui.exists(twentyFour)) ui.waitFor(twentyFour).performClick()
    else {
      ui.waitFor(clockNumber("$inTwelve o'clock")).performClick()
      ui.waitFor(hasText(if (hour < 12) "AM" else "PM") and hasClickAction()).performClick()
    }
    ui.open(
        C.Tag.medication_reminders_picker_confirm,
        hasTestTag(C.Tag.medicationReminderTime(0)),
    )
  }

  // Exactly: the selected hour's chip above the clock says it too, after "Select hour"
  private fun clockNumber(description: String): SemanticsMatcher =
      hasContentDescriptionExactly(description) and hasClickAction()

  /** Waits for the notification of [key] and opens it: it shows the prescription it reminds of. */
  private fun openTheRingingReminder(key: ReminderKey) {
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    val monitor = instrumentation.addMonitor(MainActivity::class.java.name, null, false)
    var opened: Activity? = null
    try {
      assertEquals(medication, ringingTitle(key))
      ringing(key).notification.contentIntent.send()
      opened = instrumentation.waitForMonitorWithTimeout(monitor, TIMEOUT_MS)
      assertTrue("The reminder opens the app", opened != null)
      ui.waitFor(
              hasTestTag(C.Tag.prescription_detail_content) and
                  hasAnyDescendant(hasText(medication)),
              failure = "The reminder must open its prescription.",
          )
          .assertIsDisplayed()
    } finally {
      opened?.let { activity -> instrumentation.runOnMainSync { activity.finish() } }
      instrumentation.removeMonitor(monitor)
    }
  }

  /** The title of the notification of [key], once Android shows it. */
  private fun ringingTitle(key: ReminderKey): String? =
      ringing(key).notification.extras.getString(android.app.Notification.EXTRA_TITLE)

  private fun ringing(key: ReminderKey): android.service.notification.StatusBarNotification {
    val manager = compose.activity.getSystemService(NotificationManager::class.java)
    val tag = key.uri().toString()
    compose.waitUntil(TIMEOUT_MS) { manager.activeNotifications.any { it.tag == tag } }
    return manager.activeNotifications.single { it.tag == tag }
  }

  /** From the member list, turns Prescriptions off for the caregiver and waits until saved. */
  private fun stopSharingPrescriptions() {
    ui.open(
        C.Tag.careCircleMember(checkNotNull(caregiver.uid)),
        hasTestTag(C.Tag.care_circle_member_details),
    )
    val permission = C.Tag.careCircleFormPermission("PRESCRIPTIONS")
    ui.reveal(ui.open(C.Tag.care_circle_member_edit_button, hasTestTag(permission)))
        .assertIsOn()
        .performClick()
    ui.tag(permission).assertIsOff()
    ui.open(C.Tag.care_circle_form_save_button, hasTestTag(C.Tag.care_circle_member_details))
    ui.waitFor(hasTestTag(C.Tag.careCircleMemberPermission("PRESCRIPTIONS")), gone = true)
  }

  /** The reminder of [item] on [day] at [time] for [owner], cancelled at the end. */
  private fun key(owner: String, feature: String, item: String, day: LocalDate, time: LocalTime) =
      ReminderKey(owner, feature, "$item@${day}T$time").also(keys::add)

  private companion object {
    const val TIMEOUT_MS = 15_000L
    // More than the journey takes from choosing the time to the caregiver's reminder, plus the
    // hour already started
    val CLOCK_BEHIND: Duration = Duration.ofMinutes(75)
  }
}
