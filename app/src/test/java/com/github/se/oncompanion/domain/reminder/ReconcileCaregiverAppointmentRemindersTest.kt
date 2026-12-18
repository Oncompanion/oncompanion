// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.domain.reminder

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.github.se.oncompanion.model.appointment.*
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.*
import com.github.se.oncompanion.model.reminder.*
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.model.user.*
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import java.time.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Caregiver scheduling follows sharing, account identity and the patient's reminder choices. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReconcileCaregiverAppointmentRemindersTest {
  private val now = Instant.parse("2030-01-01T12:00:00Z")
  private val auth = FakeAuthRepository { AuthUser(it) }
  private val profiles = FakeUserProfileRepository()
  private val circles = FakeCareCircleInviteRepository()
  private val members = FakeCareCircleRepository()
  private val appointments = FakeAppointmentRepository()
  private val preferences = FakeNotificationPreferencesRepository()
  private val scheduler = FakeReminderScheduler()
  private val plans = FakeAppointmentReminderPlans()
  private val states = mutableListOf<AppointmentReminderSync>()
  private val context = ApplicationProvider.getApplicationContext<Context>()

  @Before fun setUp() = SessionAccess.reopen()

  @After fun tearDown() = SessionAccess.reopen()

  private fun coordinator(
      account: AuthRepository = auth,
      settings: NotificationPreferencesRepository = preferences,
      source: AppointmentRepository = appointments,
  ) =
      ReconcileCaregiverAppointmentReminders(
          AndroidCaregiverAppointmentReminderText(context),
          scheduler,
          plans,
          account,
          profiles,
          circles,
          source,
          settings,
          members,
          Clock.fixed(now, ZoneOffset.UTC),
          ZoneOffset.UTC,
      )

  private fun appointment(
      id: String = "visit",
      choice: AppointmentReminder = AppointmentReminder.ONE_HOUR,
      at: Instant = now.plusSeconds(172800),
  ) =
      Appointment(
          id,
          "Consultation",
          at,
          AppointmentType.CONSULTATION,
          location = "Fictional clinic",
          reminder = choice,
      )

  private fun follow(
      patient: String = "patient",
      caregiver: String = "caregiver",
      permissions: Set<CarePermission> = setOf(CarePermission.PLANNING),
  ) {
    preferences.join(caregiver, patient)
    circles.setJoinedCircles(
        caregiver,
        circles.joinedCircles(caregiver) + JoinedCareCircle(patient, "Alex"),
    )
    members.setMembers(
        patient,
        listOf(CareCircleMember(caregiver, "Sam", permissions = permissions)),
    )
  }

  private suspend fun signIn(uid: String = "caregiver", role: Role = Role.CAREGIVER) {
    profiles.seed(UserProfile(uid, role, "Sam"))
    auth.signInWithGoogle(uid)
  }

  private fun TestScope.watch() {
    backgroundScope.launch { coordinator().observe().collect { states += it } }
    runCurrent()
  }

  @Test
  fun repairIsOncePerPatientAcrossFollowedListChanges() = runTest {
    signIn()
    follow()
    appointments.seed("patient", appointment())
    val job = backgroundScope.launch { coordinator().observe(repairUndelivered = true).collect {} }
    runCurrent()
    val count = scheduler.scheduled.size
    val key = ReminderKey("caregiver", "caregiver-appointment", "patient/visit")
    assertNotNull(scheduler.reminders[key])
    follow("another")
    runCurrent()
    assertEquals(count, scheduler.scheduled.size)
    assertFalse(scheduler.cancelled.contains(key))
    job.cancel()
    scheduler.reminders.clear()
    backgroundScope.launch { coordinator().observe(repairUndelivered = true).collect {} }
    runCurrent()
    assertNotNull(scheduler.reminders[key])
  }

  @Test
  fun patientTimingChoicesAndImmediateFutureReminderAreShared() = runTest {
    signIn()
    follow()
    val cases =
        listOf(
            AppointmentReminder.FIFTEEN_MINUTES to 900L,
            AppointmentReminder.ONE_HOUR to 3600L,
            AppointmentReminder.THREE_HOURS to 10800L,
            AppointmentReminder.ONE_DAY to 86400L,
        )
    for ((choice, _) in cases) appointments.seed("patient", appointment(choice.name, choice))
    appointments.seed("patient", appointment("soon", at = now.plusSeconds(60)))
    appointments.seed("patient", appointment("none", AppointmentReminder.NONE))
    appointments.seed("patient", appointment("started", at = now))
    appointments.seed("patient", appointment("past", at = now.minusSeconds(60)))
    watch()
    assertEquals(5, scheduler.reminders.size)
    for ((choice, seconds) in cases) {
      val reminder = scheduler.reminders.values.single { it.key.itemId.endsWith(choice.name) }
      assertEquals(now.plusSeconds(172800 - seconds), reminder.at)
      assertEquals("caregiver", reminder.key.ownerUid)
      assertEquals("caregiver-appointment", reminder.key.feature)
      assertTrue(reminder.title.startsWith("Alex"))
      assertTrue(reminder.text.contains("Fictional clinic"))
    }
    assertEquals(now, scheduler.reminders.values.single { it.key.itemId.endsWith("soon") }.at)
    assertEquals(AppointmentReminderSync.SYNCHRONIZED, states.last())
  }

  @Test
  fun thePatientsNewFirstName_replacesTheOldOneInAPlannedReminder() = runTest {
    signIn()
    follow()
    appointments.seed("patient", appointment())
    watch()
    circles.updateOwnerFirstName("patient", "Alexa")
    runCurrent()
    val title = scheduler.reminders.values.single().title
    assertTrue(title, title.startsWith("Alexa"))
  }

  @Test
  fun sameAppointmentIdAcrossPatientsAndRepeatedSnapshotsDoNotCollideOrDuplicate() = runTest {
    signIn()
    for (patient in listOf("first", "second")) {
      follow(patient)
      appointments.seed(patient, appointment())
    }
    watch()
    assertEquals(2, scheduler.reminders.size)
    assertEquals(2, scheduler.reminders.keys.map { it.itemId }.distinct().size)
    appointments.seed("first", appointment().copy(notes = "Unrelated private note"))
    runCurrent()
    assertEquals(2, scheduler.scheduled.size)
    assertFalse(plans.read("caregiver").toString().contains("Consultation"))
    assertFalse(plans.read("caregiver").toString().contains("Alex"))
  }

  @Test
  fun missingUnconfirmedOrUnsharedMembershipNeverSchedules() = runTest {
    signIn()
    follow(permissions = emptySet())
    appointments.seed("patient", appointment())
    watch()
    assertTrue(scheduler.scheduled.isEmpty())
    members.unconfirmedMembers = setOf("patient" to "caregiver")
    members.setMembers(
        "patient",
        listOf(CareCircleMember("caregiver", "Sam", permissions = setOf(CarePermission.PLANNING))),
    )
    runCurrent()
    assertTrue(scheduler.scheduled.isEmpty())
    members.unconfirmedMembers = emptySet()
    runCurrent()
    assertEquals(1, scheduler.reminders.size)
    members.setMembers("patient", emptyList())
    runCurrent()
    assertTrue(scheduler.reminders.isEmpty())
    assertTrue(plans.read("caregiver").isEmpty())
  }

  @Test
  fun preferencesArePerPatientAndRestoreOnlyFutureReminders() = runTest {
    signIn()
    for (patient in listOf("first", "second")) {
      follow(patient)
      appointments.seed(patient, appointment())
    }
    preferences.setFollowed("caregiver", "first", NotificationCategory.APPOINTMENTS, false)
    appointments.seed("first", appointment("missed", at = now.plusSeconds(60)))
    watch()
    assertEquals(1, scheduler.reminders.size)
    preferences.setFollowed("caregiver", "first", NotificationCategory.APPOINTMENTS, true)
    runCurrent()
    assertEquals(2, scheduler.reminders.size)
    assertTrue(scheduler.reminders.values.none { it.key.itemId.endsWith("missed") })
    preferences.setFollowed("caregiver", "second", NotificationCategory.APPOINTMENTS, false)
    runCurrent()
    assertEquals(1, scheduler.reminders.size)
    assertTrue(scheduler.reminders.keys.single().itemId.contains("first"))
  }

  @Test
  fun synchronizedEditsReplaceTheExistingAlarmWithoutChangingAnotherPatientsAlarm() = runTest {
    signIn()
    for (patient in listOf("first", "second")) {
      follow(patient)
      appointments.seed(patient, appointment())
    }
    watch()
    val first = ReminderKey("caregiver", "caregiver-appointment", "first/visit")
    val second = first.copy(itemId = "second/visit")
    val untouched = scheduler.reminders.getValue(second)
    val moved = appointment(at = now.plusSeconds(259200))
    val earlierReminder = moved.copy(reminder = AppointmentReminder.THREE_HOURS)
    val renamed = earlierReminder.copy(title = "Updated consultation")
    val relocated = renamed.copy(location = "Another fictional clinic")
    val edits =
        listOf(
            moved to now.plusSeconds(255600),
            earlierReminder to now.plusSeconds(248400),
            renamed to now.plusSeconds(248400),
            relocated to now.plusSeconds(248400),
        )
    for ((index, edit) in edits.withIndex()) {
      val (updated, due) = edit
      appointments.updateAppointment("first", updated)
      runCurrent()
      val reminder = scheduler.reminders.getValue(first)
      assertEquals(due, reminder.at)
      assertEquals("Alex · ${updated.title}", reminder.title)
      assertTrue(reminder.text.contains(updated.location!!))
      assertEquals(due, plans.read("caregiver").getValue("first/visit").due)
      assertEquals(setOf(first, second), scheduler.reminders.keys)
      assertEquals(untouched, scheduler.reminders.getValue(second))
      assertEquals(index + 2, scheduler.scheduled.count { it.key == first })
      assertEquals(1, scheduler.scheduled.count { it.key == second })
    }
    // A new snapshot with only private notes changed must not replace either alarm.
    appointments.updateAppointment("first", relocated.copy(notes = "Private note"))
    runCurrent()
    assertEquals(5, scheduler.scheduled.count { it.key == first })
    assertEquals(1, scheduler.scheduled.count { it.key == second })
    assertFalse(scheduler.reminders.getValue(first).text.contains("Private note"))
  }

  @Test
  fun synchronizedDeletionCancelsOnlyTheDeletedAppointmentsReminder() = runTest {
    assertRemovalIsIsolated(wholePatient = false) {
      appointments.deleteAppointment("first", "visit")
    }
  }

  @Test
  fun revokingPlanningCancelsEveryReminderForOnlyThatPatient() = runTest {
    assertRemovalIsIsolated(wholePatient = true) {
      members.setMembers("first", listOf(CareCircleMember("caregiver", "Sam")))
    }
  }

  @Test
  fun removingMembershipCancelsEveryReminderForOnlyThatPatient() = runTest {
    assertRemovalIsIsolated(wholePatient = true) { members.setMembers("first", emptyList()) }
  }

  @Test
  fun removingTheFollowedLinkCancelsEveryReminderForOnlyThatPatient() = runTest {
    assertRemovalIsIsolated(wholePatient = true) {
      circles.setJoinedCircles("caregiver", listOf(JoinedCareCircle("second", "Alex")))
    }
  }

  private suspend fun TestScope.assertRemovalIsIsolated(
      wholePatient: Boolean,
      remove: suspend () -> Unit,
  ) {
    signIn()
    for (patient in listOf("first", "second")) {
      follow(patient)
      appointments.seed(patient, appointment())
    }
    appointments.seed("first", appointment("followup"))
    watch()
    val first = ReminderKey("caregiver", "caregiver-appointment", "first/visit")
    val followup = first.copy(itemId = "first/followup")
    val second = first.copy(itemId = "second/visit")
    assertEquals(setOf(first, followup, second), scheduler.reminders.keys)
    val untouched = scheduler.reminders.getValue(second)
    remove()
    runCurrent()
    val expected = if (wholePatient) setOf(second) else setOf(followup, second)
    assertEquals(expected, scheduler.reminders.keys)
    assertEquals(expected.map { it.itemId }.toSet(), plans.read("caregiver").keys)
    assertTrue(first in scheduler.cancelled)
    assertEquals(wholePatient, followup in scheduler.cancelled)
    assertFalse(second in scheduler.cancelled)
    val cancellations = scheduler.cancelled.toList()
    val schedules = scheduler.scheduled.toList()
    // Re-synchronize after removal: no deleted/revoked reminder may return or be cancelled twice.
    repeat(2) { pass ->
      appointments.updateAppointment("second", appointment().copy(notes = "Private note $pass"))
      runCurrent()
      assertEquals(expected, scheduler.reminders.keys)
      assertEquals(untouched, scheduler.reminders.getValue(second))
      assertEquals(cancellations, scheduler.cancelled)
      assertEquals(schedules, scheduler.scheduled)
    }
  }

  @Test
  fun noCollectionAndPatientAccountsNeverScheduleAndNewCaregiverOwnsNewKeys() = runTest {
    follow()
    appointments.seed("patient", appointment())
    coordinator()
    assertTrue(scheduler.scheduled.isEmpty())
    watch()
    assertEquals(AppointmentReminderSync.IDLE, states.last())
    signIn(role = Role.PATIENT)
    runCurrent()
    assertTrue(scheduler.scheduled.isEmpty())
    signIn()
    runCurrent()
    assertEquals(1, scheduler.scheduled.size)
    auth.signOut()
    runCurrent()
    appointments.seed("patient", appointment("other"))
    runCurrent()
    assertEquals(1, scheduler.scheduled.size)
    follow("patient", "another")
    signIn("another")
    runCurrent()
    assertEquals(setOf("another"), scheduler.scheduled.drop(1).map { it.key.ownerUid }.toSet())
    assertEquals(1, plans.read("caregiver").size)
    assertEquals(2, plans.read("another").size)
  }

  @Test
  fun blockedSchedulingIsRetriedAndReadFailuresAreReported() = runTest {
    signIn()
    follow()
    appointments.seed("patient", appointment())
    scheduler.result = ReminderScheduleResult.NOTIFICATIONS_BLOCKED
    watch()
    assertEquals(AppointmentReminderSync.BLOCKED, states.last())
    assertTrue(plans.read("caregiver").isEmpty())
    scheduler.result = ReminderScheduleResult.SCHEDULED
    appointments.seed("patient", appointment().copy(location = "Other fictional clinic"))
    runCurrent()
    assertEquals(1, scheduler.reminders.size)
    appointments.failActiveObservations(IllegalStateException())
    runCurrent()
    assertEquals(AppointmentReminderSync.FAILED, states.last())
    assertTrue(scheduler.reminders.isEmpty())
  }

  @Test
  fun uncertainAccessSuspendsOnePatientWithoutBlockingTheOther() = runTest {
    signIn()
    for (patient in listOf("first", "second")) {
      follow(patient)
      appointments.seed(patient, appointment())
    }
    watch()
    members.unconfirmedMembers = setOf("first" to "caregiver")
    runCurrent()
    assertEquals(1, scheduler.reminders.size)
    assertEquals(2, plans.read("caregiver").size)
    appointments.seed("second", appointment().copy(scheduledAt = now.plusSeconds(86400)))
    runCurrent()
    assertEquals(now.plusSeconds(82800), scheduler.reminders.values.single().at)
    members.unconfirmedMembers = emptySet()
    runCurrent()
    assertEquals(2, scheduler.reminders.size)
  }

  @Test
  fun reopeningOrJoiningAnotherPatientKeepsShownNotificationsAndFutureAlarms() = runTest {
    signIn()
    follow()
    for (delivered in listOf(true, false)) {
      val source = appointments
      val e = appointment(at = if (delivered) now.plusSeconds(1800) else now.plusSeconds(172800))
      source.seed("patient", e)
      var job = backgroundScope.launch { coordinator().observe().collect {} }
      runCurrent()
      val key = scheduler.reminders.keys.single { it.itemId.endsWith("visit") }
      if (delivered) scheduler.delivered += key
      val scheduled = scheduler.scheduled.size
      val cancelled = scheduler.cancelled.size
      val receipts = plans.read("caregiver")
      job.cancel()
      runCurrent()
      job = backgroundScope.launch { coordinator().observe().collect {} }
      runCurrent()
      assertEquals("Reopen, delivered=$delivered", cancelled, scheduler.cancelled.size)
      assertEquals(scheduled, scheduler.scheduled.size)
      assertEquals(receipts, plans.read("caregiver"))
      follow(patient = "other")
      runCurrent()
      assertEquals("New patient, delivered=$delivered", cancelled, scheduler.cancelled.size)
      assertEquals(scheduled, scheduler.scheduled.size)
      assertEquals(receipts, plans.read("caregiver"))
      assertEquals(delivered, scheduler.wasDelivered(key))
      assertTrue(scheduler.reminders.containsKey(key))
      job.cancel()
      runCurrent()
      circles.setJoinedCircles("caregiver", listOf(JoinedCareCircle("patient", "Alex")))
      scheduler.cancel(key)
      plans.write("caregiver", emptyMap())
    }
  }

  @Test
  fun confirmedAccessWithLoadingDataPreservesAlarms_butOffAndRevocationStillApply() = runTest {
    signIn()
    follow()
    follow("other")
    appointments.seed(
        "patient",
        appointment("shown", at = now.plusSeconds(1800)),
        appointment("future"),
    )
    appointments.seed("other", appointment())
    var job = backgroundScope.launch { coordinator().observe().collect {} }
    runCurrent()
    val shown = scheduler.reminders.keys.single { it.itemId.endsWith("shown") }
    val future = scheduler.reminders.keys.single { it.itemId.endsWith("future") }
    val other = scheduler.reminders.keys.single { it.itemId.contains("other") }
    scheduler.delivered += shown
    val scheduled = scheduler.scheduled.size
    val cancelled = scheduler.cancelled.size
    val receipts = plans.read("caregiver")
    job.cancel()
    runCurrent()
    val ready = MutableStateFlow(false)
    val source =
        object : AppointmentRepository by appointments {
          override fun observeAppointments(uid: String) =
              if (uid == "patient") {
                ready.flatMapLatest {
                  if (it) appointments.observeAppointments(uid) else emptyFlow()
                }
              } else appointments.observeAppointments(uid)
        }
    job = backgroundScope.launch { coordinator(source = source).observe().collect {} }
    runCurrent()
    assertEquals(cancelled, scheduler.cancelled.size)
    assertEquals(scheduled, scheduler.scheduled.size)
    assertEquals(receipts, plans.read("caregiver"))
    appointments.seed("other", appointment().copy(location = "New clinic"))
    runCurrent()
    assertEquals(scheduled + 1, scheduler.scheduled.size)
    assertTrue(scheduler.reminders.getValue(other).text.contains("New clinic"))
    preferences.setFollowed("caregiver", "patient", NotificationCategory.APPOINTMENTS, false)
    runCurrent()
    assertTrue(scheduler.wasDelivered(shown))
    assertFalse(scheduler.reminders.containsKey(future))
    assertTrue(plans.read("caregiver").getValue(future.itemId).timing == "paused")
    ready.value = true
    runCurrent()
    preferences.setFollowed("caregiver", "patient", NotificationCategory.APPOINTMENTS, true)
    runCurrent()
    assertTrue(scheduler.reminders.containsKey(future))
    assertTrue(scheduler.wasDelivered(shown))
    assertEquals(1, scheduler.scheduled.count { it.key == shown })
    members.setMembers("patient", emptyList())
    runCurrent()
    assertEquals(setOf(other), scheduler.reminders.keys)
    assertTrue(plans.read("caregiver").keys.none { it.startsWith("patient/") })
    job.cancel()
  }

  @Test
  fun overlappingPatientIdsCannotCancelEachOthersReminders() = runTest {
    signIn()
    for (patient in listOf("ann", "anna")) {
      follow(patient)
      appointments.seed(patient, appointment(if (patient == "ann") "avisit" else "visit"))
    }
    watch()
    assertEquals(2, scheduler.reminders.size)
    val annaKey = scheduler.reminders.keys.single { it.itemId.contains("anna") }
    val annaReceipt = plans.read("caregiver").getValue(annaKey.itemId)
    val cancelled = scheduler.cancelled.count { it == annaKey }
    members.unconfirmedMembers = setOf("ann" to "caregiver")
    runCurrent()
    assertTrue(scheduler.reminders.containsKey(annaKey))
    assertEquals(cancelled, scheduler.cancelled.count { it == annaKey })
    assertEquals(annaReceipt, plans.read("caregiver").getValue(annaKey.itemId))
    assertEquals(1, scheduler.reminders.size)
    members.unconfirmedMembers = emptySet()
    runCurrent()
    assertEquals(2, scheduler.reminders.size)
    members.setMembers("ann", emptyList())
    runCurrent()
    assertEquals(setOf(annaKey), scheduler.reminders.keys)
    assertEquals(cancelled, scheduler.cancelled.count { it == annaKey })
  }

  @Test
  fun preferenceFailureCancelsExistingAlarmsWithoutErasingReceipts() = runTest {
    signIn()
    follow()
    appointments.seed("patient", appointment())
    val job = backgroundScope.launch { coordinator().observe().collect {} }
    runCurrent()
    job.cancel()
    runCurrent()
    preferences.readFailure = IllegalStateException()
    watch()
    assertTrue(scheduler.reminders.isEmpty())
    assertEquals(1, plans.read("caregiver").size)
    assertEquals(AppointmentReminderSync.FAILED, states.last())
  }

  @Test
  fun localizedTextReusesAppointmentTimeAndOmitsAbsentLocationAndNotes() {
    val format = AndroidCaregiverAppointmentReminderText(context)
    val source = appointment().copy(location = null, notes = "Private note")
    val patientText = AndroidAppointmentReminderText(context).format(source, ZoneOffset.UTC)
    val content = format.format("Camille", source, ZoneOffset.UTC)
    assertEquals("Camille · Consultation", content.title)
    assertEquals(patientText.text, content.text)
    assertFalse(content.text.contains("Private note"))
    assertNotEquals(
        content.text,
        format.format("Camille", source, ZoneId.of("Pacific/Auckland")).text,
    )
  }

  @Test
  fun preferenceReadFailureEndsObservationWithoutScheduling() = runTest {
    signIn()
    follow()
    appointments.seed("patient", appointment())
    preferences.readFailure = IllegalStateException()
    watch()
    assertEquals(AppointmentReminderSync.FAILED, states.last())
    assertTrue(scheduler.scheduled.isEmpty())
  }

  @Test
  fun authAndProfileObservationFailuresReportFailureWithoutScheduling() = runTest {
    signIn()
    follow()
    appointments.seed("patient", appointment())
    for (source in listOf("auth", "profile")) {
      auth.observeError = if (source == "auth") IllegalStateException() else null
      profiles.getProfileError = if (source == "profile") IllegalStateException() else null
      assertEquals(source, AppointmentReminderSync.FAILED, coordinator().observe().first())
      assertTrue(scheduler.scheduled.isEmpty())
      assertTrue(plans.read("caregiver").isEmpty())
    }
  }

  @Test
  fun cancellationIsNeverReportedAsAReadFailure() = runTest {
    signIn()
    follow()
    for (source in listOf("auth", "preferences")) {
      auth.observeError = if (source == "auth") CancellationException() else null
      preferences.readFailure = if (source == "preferences") CancellationException() else null
      val observed = mutableListOf<AppointmentReminderSync>()
      val job = backgroundScope.launch { coordinator().observe().collect { observed += it } }
      runCurrent()
      assertFalse(observed.contains(AppointmentReminderSync.FAILED))
      assertTrue(scheduler.scheduled.isEmpty())
      job.cancel()
      runCurrent()
    }
  }

  @Test
  fun lateSnapshotsAfterAccountChangesCannotScheduleOrCancelAnotherSession() = runTest {
    signIn()
    follow()
    appointments.seed("patient", appointment())
    // Auth's immediate value can change before its callback reaches the running observation.
    var current: AuthUser? = auth.currentUser
    val account =
        object : AuthRepository by auth {
          override val currentUser: AuthUser?
            get() = current
        }
    val job = backgroundScope.launch { coordinator(account).observe().collect { states += it } }
    runCurrent()
    val accepted = scheduler.scheduled.toList()
    val receipts = plans.read("caregiver")
    for (nextAccount in listOf(null, AuthUser("another"))) {
      current = nextAccount
      appointments.seed("patient", appointment("late-${nextAccount?.uid}"))
      runCurrent()
      assertEquals(AppointmentReminderSync.IDLE, states.last())
      assertEquals(accepted, scheduler.scheduled)
      assertEquals(receipts, plans.read("caregiver"))
      val failingSettings =
          object : NotificationPreferencesRepository by preferences {
            override fun observeFollowed(caregiverUid: String) =
                flow<Map<String, NotificationPreferences>> { throw IllegalStateException() }
          }
      assertEquals(
          AppointmentReminderSync.FAILED,
          coordinator(account, failingSettings).observe().first(),
      )
      assertTrue(scheduler.cancelled.isEmpty())
      assertEquals(receipts, plans.read("caregiver"))
    }
    job.cancel()
  }

  @Test
  fun malformedBlankIdsCannotBecomeValidByAddingThePatientPrefix() = runTest {
    signIn()
    follow()
    val source =
        object : AppointmentRepository by appointments {
          override fun observeAppointments(uid: String) =
              flowOf(listOf(appointment(""), appointment(" "), appointment("valid")))
        }
    backgroundScope.launch { coordinator(source = source).observe().collect {} }
    runCurrent()
    assertEquals(1, scheduler.reminders.size)
    assertTrue(scheduler.reminders.keys.single().itemId.endsWith("valid"))
  }

  @Test
  fun turningOffCancelsLateUndeliveredAlarms_butKeepsDeliveredNotifications() = runTest {
    signIn()
    follow()
    appointments.seed(
        "patient",
        appointment("delivered", at = now.plusSeconds(60)),
        appointment("waiting", at = now.plusSeconds(60)),
    )
    watch()
    val delivered = scheduler.reminders.keys.single { it.itemId.endsWith("delivered") }
    val waiting = scheduler.reminders.keys.single { it.itemId.endsWith("waiting") }
    scheduler.delivered += delivered
    preferences.setFollowed("caregiver", "patient", NotificationCategory.APPOINTMENTS, false)
    runCurrent()
    assertEquals(listOf(waiting), scheduler.cancelled)
    assertTrue(delivered in scheduler.delivered)
    val before = scheduler.scheduled.size
    preferences.setFollowed("caregiver", "patient", NotificationCategory.APPOINTMENTS, true)
    runCurrent()
    assertEquals(before, scheduler.scheduled.size)
  }
}
