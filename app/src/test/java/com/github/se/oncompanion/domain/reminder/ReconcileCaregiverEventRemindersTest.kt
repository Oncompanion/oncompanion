// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.domain.reminder

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.*
import com.github.se.oncompanion.model.event.*
import com.github.se.oncompanion.model.reminder.*
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.model.user.*
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import java.time.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Tests caregiver event scheduling, patient isolation, access changes and shared timing rules. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReconcileCaregiverEventRemindersTest {
  private var now = Instant.parse("2030-01-01T12:00:00Z")
  private val auth = FakeAuthRepository { AuthUser(it) }
  private val profiles = FakeUserProfileRepository()
  private val circles = FakeCareCircleInviteRepository()
  private val members = FakeCareCircleRepository()
  private val events =
      FakeEventRepository(emptyList(), { LocalDateTime.ofInstant(now, ZoneOffset.UTC) })
  private val registrations = FakeEventRegistrationRepository()
  private val preferences = FakeNotificationPreferencesRepository()
  private val scheduler = FakeReminderScheduler()
  private val plans = FakeAppointmentReminderPlans()
  private val states = mutableListOf<EventReminderSync>()
  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val clock =
      object : Clock() {
        override fun getZone(): ZoneId = ZoneOffset.UTC

        override fun withZone(zone: ZoneId): Clock = this

        override fun instant(): Instant = now
      }

  @Before fun setUp() = SessionAccess.reopen()

  @After fun tearDown() = SessionAccess.reopen()

  private fun event(id: String = "yoga", seconds: Long = 7200, place: String = "Fictional hall") =
      Event(
          id,
          "Gentle yoga",
          place,
          LocalDateTime.ofInstant(now.plusSeconds(seconds), ZoneOffset.UTC),
          summary = "",
          description = "",
      )

  private fun coordinator(
      source: EventRepository = events,
      settings: NotificationPreferencesRepository = preferences,
      account: AuthRepository = auth,
  ) =
      ReconcileCaregiverEventReminders(
          AndroidCaregiverEventReminderText(context),
          scheduler,
          plans,
          account,
          profiles,
          circles,
          source,
          registrations,
          settings,
          members,
          clock,
          ZoneOffset.UTC,
      )

  private suspend fun signIn(uid: String = "caregiver", role: Role = Role.CAREGIVER) {
    profiles.seed(UserProfile(uid, role, "Sam"))
    auth.signInWithGoogle(uid)
  }

  private fun share(
      patient: String,
      permissions: Set<CarePermission> = setOf(CarePermission.EVENTS),
  ) {
    members.setMembers(
        patient,
        listOf(CareCircleMember("caregiver", "Sam", permissions = permissions)),
    )
  }

  private fun follow(patient: String = "patient") {
    preferences.join("caregiver", patient)
    circles.setJoinedCircles(
        "caregiver",
        circles.joinedCircles("caregiver") + JoinedCareCircle(patient, "Alex"),
    )
    share(patient)
  }

  private fun key(patient: String = "patient", event: String = "yoga") =
      ReminderKey("caregiver", "caregiver-event", "$patient/$event")

  private fun TestScope.watch(
      repair: Boolean = false,
      source: EventRepository = events,
      settings: NotificationPreferencesRepository = preferences,
  ) {
    backgroundScope.launch {
      coordinator(source, settings).observe(repair).collect { states += it }
    }
    runCurrent()
  }

  @Test
  fun onlySharedConfirmedFutureEventsScheduleWithPatientNameAndRecordedDetails() = runTest {
    signIn()
    follow()
    val entries =
        listOf(
            event(),
            event("soon", 60),
            event("started", 0),
            event("past", -60),
            event("unconfirmed"),
        )
    events.seed(*entries.toTypedArray())
    entries.filter { it.id != "unconfirmed" }.forEach { registrations.confirm("patient", it.id) }
    watch()
    assertEquals(setOf(key(), key(event = "soon")), scheduler.reminders.keys)
    assertEquals(now.plusSeconds(3600), scheduler.reminders.getValue(key()).at)
    assertEquals(now, scheduler.reminders.getValue(key(event = "soon")).at)
    val content = scheduler.reminders.getValue(key())
    assertEquals("Alex · Gentle yoga", content.title)
    assertTrue(content.text.contains("Fictional hall"))
    assertTrue(content.text.contains("14:00") || content.text.contains("2:00"))
    assertEquals(EventReminderSync.SYNCHRONIZED, states.last())
    assertFalse(plans.read("caregiver").toString().contains("Alex"))
  }

  @Test
  fun thePatientsNewFirstName_replacesTheOldOneInAPlannedReminder() = runTest {
    signIn()
    follow()
    events.seed(event())
    registrations.confirm("patient", "yoga")
    watch()
    circles.updateOwnerFirstName("patient", "Alexa")
    runCurrent()
    assertEquals("Alexa · Gentle yoga", scheduler.reminders.getValue(key()).title)
  }

  @Test
  fun sameCatalogueEventForTwoPatientsIsIndependentAndSnapshotsDoNotDuplicate() = runTest {
    signIn()
    follow("ann")
    follow("anna")
    events.seed(event())
    for (patient in listOf("ann", "anna")) registrations.confirm(patient, "yoga")
    watch()
    assertEquals(setOf(key("ann"), key("anna")), scheduler.reminders.keys)
    val count = scheduler.scheduled.size
    events.seed(event().copy(description = "Unrelated edit"))
    runCurrent()
    assertEquals(count, scheduler.scheduled.size)
    registrations.remove("ann", "yoga")
    runCurrent()
    assertEquals(setOf(key("anna")), scheduler.reminders.keys)
    circles.setJoinedCircles("caregiver", emptyList())
    runCurrent()
    assertTrue(scheduler.reminders.isEmpty())
    assertTrue(plans.read("caregiver").isEmpty())
  }

  @Test
  fun offCancelsAndOnDoesNotCatchUpButStillSchedulesFutureReminderTimes() = runTest {
    signIn()
    follow()
    val later = event("later", 14400)
    events.seed(event(), later)
    registrations.confirm("patient", "yoga")
    registrations.confirm("patient", "later")
    watch()
    preferences.setFollowed("caregiver", "patient", NotificationCategory.EVENTS, false)
    runCurrent()
    assertTrue(scheduler.reminders.isEmpty())
    now = now.plusSeconds(4000)
    preferences.setFollowed("caregiver", "patient", NotificationCategory.EVENTS, true)
    runCurrent()
    assertEquals(setOf(key(event = "later")), scheduler.reminders.keys)
    assertTrue(plans.read("caregiver").getValue("patient/yoga").timing.startsWith("skipped:"))
  }

  @Test
  fun accessRevocationCancelsAndRestorationReschedulesWithoutTouchingOtherPatient() = runTest {
    signIn()
    follow()
    follow("other")
    events.seed(event())
    registrations.confirm("patient", "yoga")
    registrations.confirm("other", "yoga")
    watch()
    share("patient", emptySet())
    runCurrent()
    assertEquals(setOf(key("other")), scheduler.reminders.keys)
    share("patient")
    runCurrent()
    assertEquals(setOf(key(), key("other")), scheduler.reminders.keys)
    members.setMembers("patient", emptyList())
    runCurrent()
    assertEquals(setOf(key("other")), scheduler.reminders.keys)
  }

  @Test
  fun loadingAccessSuspendsThenRepairsWhileOffDuringDataLoadingIsApplied() = runTest {
    signIn()
    follow()
    events.seed(event())
    registrations.confirm("patient", "yoga")
    val available = MutableStateFlow(true)
    val source =
        object : EventRepository by events {
          override fun getUpcomingEvents() = available.flatMapLatest {
            if (it) events.getUpcomingEvents() else emptyFlow()
          }
        }
    watch(source = source)
    available.value = false
    runCurrent()
    preferences.setFollowed("caregiver", "patient", NotificationCategory.EVENTS, false)
    runCurrent()
    assertTrue(scheduler.reminders.isEmpty())
    assertTrue(plans.read("caregiver").getValue("patient/yoga").timing.startsWith("paused:"))
    available.value = true
    preferences.setFollowed("caregiver", "patient", NotificationCategory.EVENTS, true)
    runCurrent()
    assertNotNull(scheduler.reminders[key()])
    members.unconfirmedMembers = setOf("patient" to "caregiver")
    members.setMembers(
        "patient",
        listOf(CareCircleMember("caregiver", "Sam", permissions = setOf(CarePermission.EVENTS))),
    )
    runCurrent()
    assertTrue(scheduler.reminders.isEmpty())
    members.unconfirmedMembers = emptySet()
    runCurrent()
    assertNotNull(scheduler.reminders[key()])
  }

  @Test
  fun changedEventsRescheduleAndBlockedSchedulesRemainRetryable() = runTest {
    signIn()
    follow()
    events.seed(event())
    registrations.confirm("patient", "yoga")
    scheduler.result = ReminderScheduleResult.NOTIFICATIONS_BLOCKED
    watch()
    assertEquals(EventReminderSync.BLOCKED, states.last())
    assertTrue(plans.read("caregiver").isEmpty())
    scheduler.result = ReminderScheduleResult.SCHEDULED
    events.seed(event(place = "Other hall"))
    runCurrent()
    assertNotNull(scheduler.reminders[key()])
    events.seed(event(seconds = 10800))
    runCurrent()
    assertEquals(now.plusSeconds(7200), scheduler.reminders.getValue(key()).at)
    events.seed()
    runCurrent()
    assertTrue(scheduler.reminders.isEmpty())
  }

  @Test
  fun failuresSuspendInsteadOfDeletingReceiptsAndRecollectionRepairs() = runTest {
    signIn()
    follow()
    events.seed(event())
    registrations.confirm("patient", "yoga")
    val failing = MutableStateFlow(false)
    val source =
        object : EventRepository by events {
          override fun getUpcomingEvents() = failing.flatMapLatest {
            if (it) flow { throw IllegalStateException() } else events.getUpcomingEvents()
          }
        }
    watch(source = source)
    scheduler.delivered += key()
    failing.value = true
    runCurrent()
    assertEquals(EventReminderSync.FAILED, states.last())
    assertTrue(scheduler.reminders.isEmpty())
    assertTrue(plans.read("caregiver").isNotEmpty())
    watch(repair = true)
    assertNotNull(scheduler.reminders[key()])
  }

  @Test
  fun uncollectedPatientAndSignedOutFlowsNeverScheduleAndAccountSwitchIsFenced() = runTest {
    follow()
    events.seed(event())
    registrations.confirm("patient", "yoga")
    coordinator().observe()
    assertTrue(scheduler.scheduled.isEmpty())
    watch()
    assertEquals(EventReminderSync.IDLE, states.last())
    signIn(role = Role.PATIENT)
    runCurrent()
    assertTrue(scheduler.scheduled.isEmpty())
    signIn()
    runCurrent()
    val count = scheduler.scheduled.size
    signIn("other")
    runCurrent()
    events.seed(event(place = "Changed after switching"))
    runCurrent()
    assertEquals(count, scheduler.scheduled.size)
    assertTrue(scheduler.reminders.keys.all { it.ownerUid == "caregiver" })
  }

  @Test
  fun preferenceFailureReportsFailureAndRepairOnlyRunsOncePerPatient() = runTest {
    signIn()
    follow()
    events.seed(event())
    registrations.confirm("patient", "yoga")
    watch(repair = true)
    val count = scheduler.scheduled.size
    follow("other")
    runCurrent()
    assertEquals(count, scheduler.scheduled.size)
    preferences.readFailure = IllegalStateException()
    watch()
    assertEquals(EventReminderSync.FAILED, states.last())
    assertTrue(scheduler.reminders.isEmpty())
  }

  @Test
  fun defaultRepositoriesScheduleFromTheConfiguredProviders() = runTest {
    signIn()
    follow()
    events.seed(event())
    registrations.confirm("patient", "yoga")
    val oldAuth = AuthRepositoryProvider.repository
    val oldProfiles = UserProfileRepositoryProvider.repository
    val oldCircles = CareCircleInviteRepositoryProvider.repository
    val oldMembers = CareCircleRepositoryProvider.repository
    val oldEvents = EventRepositoryProvider.repository
    val oldRegistrations = EventRegistrationRepositoryProvider.repository
    val oldPreferences = NotificationPreferencesRepositoryProvider.repository
    var collection: kotlinx.coroutines.Job? = null
    try {
      AuthRepositoryProvider.repository = auth
      UserProfileRepositoryProvider.repository = profiles
      CareCircleInviteRepositoryProvider.repository = circles
      CareCircleRepositoryProvider.repository = members
      EventRepositoryProvider.repository = events
      EventRegistrationRepositoryProvider.repository = registrations
      NotificationPreferencesRepositoryProvider.repository = preferences
      collection = backgroundScope.launch {
        ReconcileCaregiverEventReminders(
                AndroidCaregiverEventReminderText(context),
                scheduler,
                plans,
            )
            .observe()
            .collect { states += it }
      }
      runCurrent()
      assertEquals(EventReminderSync.SYNCHRONIZED, states.last())
      assertEquals(setOf(key()), scheduler.reminders.keys)
      assertTrue(scheduler.reminders.getValue(key()).title.startsWith("Alex"))
    } finally {
      collection?.cancel()
      runCurrent()
      AuthRepositoryProvider.repository = oldAuth
      UserProfileRepositoryProvider.repository = oldProfiles
      CareCircleInviteRepositoryProvider.repository = oldCircles
      CareCircleRepositoryProvider.repository = oldMembers
      EventRepositoryProvider.repository = oldEvents
      EventRegistrationRepositoryProvider.repository = oldRegistrations
      NotificationPreferencesRepositoryProvider.repository = oldPreferences
    }
  }

  @Test
  fun cancellationPropagatesWithoutReportingFailureOrSuspendingAlarms() = runTest {
    signIn()
    follow()
    events.seed(event())
    registrations.confirm("patient", "yoga")
    watch()
    val pending = scheduler.reminders.toMap()
    val receipts = plans.read("caregiver")
    auth.observeError = CancellationException("Observation cancelled")
    val results = mutableListOf<EventReminderSync>()
    val collection = backgroundScope.launch { coordinator().observe().collect { results += it } }
    runCurrent()
    assertTrue(collection.isCancelled)
    assertTrue(results.isEmpty())
    assertEquals(pending, scheduler.reminders)
    assertEquals(receipts, plans.read("caregiver"))
  }

  @Test
  fun failureAfterSignOutDoesNotSuspendThePreviousAccountsAlarms() = runTest {
    signIn()
    follow()
    events.seed(event())
    registrations.confirm("patient", "yoga")
    watch()
    val pending = scheduler.reminders.toMap()
    val receipts = plans.read("caregiver")
    val signedOut =
        object : AuthRepository by auth {
          override val currentUser: AuthUser?
            get() = null
        }
    auth.observeError = IllegalStateException()
    val results = mutableListOf<EventReminderSync>()
    backgroundScope.launch { coordinator(account = signedOut).observe().collect { results += it } }
    runCurrent()
    assertEquals(listOf(EventReminderSync.FAILED), results)
    assertEquals(pending, scheduler.reminders)
    assertEquals(receipts, plans.read("caregiver"))
  }

  @Test
  fun staleSnapshotsCannotWriteAfterTheCurrentAccountChanges() = runTest {
    signIn()
    follow()
    events.seed(event())
    registrations.confirm("patient", "yoga")
    var current: AuthUser? = auth.currentUser
    // Keep the original observation alive to exercise a late callback before cancellation.
    val account =
        object : AuthRepository by auth {
          override val currentUser: AuthUser?
            get() = current
        }
    backgroundScope.launch { coordinator(account = account).observe().collect { states += it } }
    runCurrent()
    val pending = scheduler.reminders.toMap()
    val receipts = plans.read("caregiver")
    for (next in listOf(null, AuthUser("other"))) {
      current = next
      preferences.followed.value =
          mapOf("caregiver" to mapOf("patient" to NotificationPreferences(events = next != null)))
      runCurrent()
      assertEquals(EventReminderSync.IDLE, states.last())
      assertEquals(pending, scheduler.reminders)
      assertEquals(receipts, plans.read("caregiver"))
    }
  }

  @Test
  fun missingPatientPreferencesUseTheEnabledDefault() = runTest {
    signIn()
    follow()
    preferences.followed.value = emptyMap()
    events.seed(event())
    registrations.confirm("patient", "yoga")
    watch()
    assertEquals(EventReminderSync.SYNCHRONIZED, states.last())
    assertEquals(setOf(key()), scheduler.reminders.keys)
  }

  @Test
  fun blankLocationUsesPatientFormattingWithoutAdditionalContent() {
    val entry = event(place = "")
    val patient = AndroidEventReminderText(context).format(entry)
    val caregiver = AndroidCaregiverEventReminderText(context).format("Alex", entry)
    assertEquals(patient.text, caregiver.text)
    assertEquals("Alex · ${patient.title}", caregiver.title)
  }
}
