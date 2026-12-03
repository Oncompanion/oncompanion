// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.domain.reminder

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.event.*
import com.github.se.oncompanion.model.reminder.*
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.model.user.*
import com.github.se.oncompanion.ui.VirtualClock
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

/** Live registration, event and preference streams obey the same patient/session boundary. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ObserveEventRemindersTest {
  private val now = Instant.parse("2030-01-01T12:00:00Z")
  private val auth = FakeAuthRepository { AuthUser(it) }
  private val profiles = FakeUserProfileRepository()
  private val event =
      Event(
          "yoga",
          "Fictional workshop",
          "Room",
          LocalDateTime.of(2030, 1, 1, 14, 0),
          summary = "S",
          description = "D",
      )
  private val events =
      FakeEventRepository(listOf(event), now = { LocalDateTime.ofInstant(now, ZoneOffset.UTC) })
  private val registrations = FakeEventRegistrationRepository()
  private val preferences = FakeNotificationPreferencesRepository()
  private val alarms = FakeReminderScheduler()
  private val plans = FakeAppointmentReminderPlans()
  private val states = mutableListOf<EventReminderSync>()
  private val key = ReminderKey("patient", "event", "yoga")

  private fun coordinator(
      source: EventRepository = events,
      account: AuthRepository = auth,
      confirmed: EventRegistrationRepository = registrations,
      clock: Clock = Clock.fixed(now, ZoneOffset.UTC),
  ) =
      ReconcileEventReminders(
          EventReminderText { ReminderText(it.title, it.place) },
          account,
          alarms,
          plans,
          clock,
          ZoneOffset.UTC,
          source,
          confirmed,
          preferences,
          profiles,
      )

  @Before
  fun before() {
    SessionAccess.reopen()
  }

  @After
  fun after() {
    EventRemindersProvider.reset()
    ReminderSchedulerProvider.reset()
    SessionAccess.reopen()
  }

  private suspend fun signIn(uid: String = "patient", role: Role = Role.PATIENT) {
    profiles.seed(UserProfile(uid, role, "Alex"))
    auth.signInWithGoogle(uid)
  }

  private fun TestScope.watch(c: ReconcileEventReminders = coordinator()) =
      backgroundScope.launch { c.observe(true).collect { states += it } }.also { runCurrent() }

  @Test
  fun resumingAfterStartDistinguishesQueryOmissionFromAnUnconfirmedEvent() = runTest {
    signIn()
    val clock = VirtualClock(testScheduler, now, ZoneOffset.UTC)
    for (stillConfirmed in listOf(true, false)) {
      val near =
          event.copy(
              startDateTime =
                  LocalDateTime.ofInstant(
                      clock.instant().plusSeconds(1800),
                      ZoneOffset.UTC,
                  )
          )
      val source =
          FakeEventRepository(
              listOf(near),
              now = { LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC) },
          )
      registrations.confirm("patient", "yoga")
      var job = watch(coordinator(source = source, clock = clock))
      val scheduled = alarms.scheduled.size
      alarms.delivered += key
      val cancellations = alarms.cancelled.size
      job.cancel()
      runCurrent()
      advanceTimeBy(1800_001)
      assertTrue(source.getUpcomingEvents().first().isEmpty())
      if (!stillConfirmed) registrations.remove("patient", "yoga")
      // Resume rebuilds the query at the new time, just like the foreground model.
      job = watch(coordinator(source = source, clock = clock))
      val expected = cancellations + if (stillConfirmed) 0 else 1
      assertEquals(expected, alarms.cancelled.size)
      assertEquals(stillConfirmed, alarms.wasDelivered(key))
      assertTrue(plans.read("patient").isEmpty())
      assertEquals(scheduled, alarms.scheduled.size)
      job.cancel()
      runCurrent()
      job = watch(coordinator(source = source, clock = clock))
      assertEquals(expected, alarms.cancelled.size)
      assertEquals(scheduled, alarms.scheduled.size)
      job.cancel()
      runCurrent()
      alarms.cancel(key)
    }
  }

  @Test
  fun onlyConfirmedEventsSchedule_andLiveEditsRemovalAndReconfirmationStayInStep() = runTest {
    signIn()
    watch()
    assertTrue(alarms.scheduled.isEmpty())
    registrations.confirm("patient", "yoga")
    runCurrent()
    assertEquals(now.plusSeconds(3600), alarms.reminders.getValue(key).at)
    registrations.confirm("patient", "yoga")
    runCurrent()
    assertEquals(1, alarms.scheduled.size)
    events.seed(
        event.copy(
            title = "New title",
            place = "New room",
            startDateTime = event.startDateTime.plusHours(1),
        )
    )
    runCurrent()
    assertEquals("New title", alarms.reminders.getValue(key).title)
    assertEquals(now.plusSeconds(7200), alarms.reminders.getValue(key).at)
    registrations.remove("patient", "yoga")
    runCurrent()
    assertFalse(alarms.reminders.containsKey(key))
    registrations.confirm("patient", "yoga")
    runCurrent()
    assertTrue(alarms.reminders.containsKey(key))
    events.seed()
    runCurrent()
    assertFalse(alarms.reminders.containsKey(key))
  }

  @Test
  fun categoryChoicesAreIndependent_andRejectedConfirmationsRollBack() = runTest {
    signIn()
    registrations.confirm("patient", "yoga")
    watch()
    preferences.set("patient", NotificationCategory.APPOINTMENTS, false)
    runCurrent()
    assertTrue(alarms.reminders.containsKey(key))
    preferences.set("patient", NotificationCategory.EVENTS, false)
    runCurrent()
    assertFalse(alarms.reminders.containsKey(key))
    assertTrue(registrations.registeredEventIds("patient").contains("yoga"))
    preferences.set("patient", NotificationCategory.EVENTS, true)
    runCurrent()
    assertTrue(alarms.reminders.containsKey(key))
    registrations.remove("patient", "yoga")
    runCurrent()
    registrations.serverRejectsWrites = true
    registrations.confirm("patient", "yoga")
    runCurrent()
    assertTrue(alarms.reminders.containsKey(key))
    registrations.rejectPendingWrites()
    runCurrent()
    assertFalse(alarms.reminders.containsKey(key))
  }

  @Test
  fun missingProfilesCaregiversAndAccountChangesCannotShareObservations() = runTest {
    watch()
    assertEquals(EventReminderSync.IDLE, states.last())
    auth.signInWithGoogle("missing")
    runCurrent()
    assertEquals(EventReminderSync.IDLE, states.last())
    signIn("carer", Role.CAREGIVER)
    registrations.confirm("carer", "yoga")
    runCurrent()
    assertTrue(alarms.scheduled.isEmpty())
    signIn()
    registrations.confirm("patient", "yoga")
    runCurrent()
    assertEquals("patient", alarms.scheduled.single().key.ownerUid)
    auth.signOut()
    runCurrent()
    events.seed(event.copy(title = "Later"))
    runCurrent()
    assertEquals(1, alarms.scheduled.size)
    signIn("other")
    runCurrent()
    assertEquals(1, alarms.scheduled.size)
    registrations.confirm("other", "yoga")
    runCurrent()
    assertEquals("other", alarms.scheduled.last().key.ownerUid)
  }

  @Test
  fun disablingAfterEitherDataListenerFailsPausesSavedAlarms_andReenablingRetries() = runTest {
    signIn()
    registrations.confirm("patient", "yoga")
    for (kind in listOf("events", "registrations")) {
      val failed = MutableStateFlow(false)
      val source =
          object : EventRepository by events {
            override fun getUpcomingEvents() = failed.flatMapLatest {
              if (it && kind == "events") flow { throw IllegalStateException("Read failed") }
              else events.getUpcomingEvents()
            }
          }
      val confirmed =
          object : EventRegistrationRepository by registrations {
            override fun observeRegisteredEventIds(uid: String) = failed.flatMapLatest {
              if (it && kind == "registrations") flow { throw IllegalStateException("Read failed") }
              else registrations.observeRegisteredEventIds(uid)
            }
          }
      val job = watch(coordinator(source = source, confirmed = confirmed))
      assertTrue(kind, alarms.reminders.containsKey(key))
      failed.value = true
      runCurrent()
      assertEquals(kind, EventReminderSync.FAILED, states.last())
      preferences.set("patient", NotificationCategory.EVENTS, false)
      runCurrent()
      assertFalse("Disabled after $kind failure", alarms.reminders.containsKey(key))
      assertTrue(plans.read("patient").getValue("yoga").timing.startsWith("paused:"))
      failed.value = false
      preferences.set("patient", NotificationCategory.EVENTS, true)
      runCurrent()
      assertEquals(EventReminderSync.SYNCHRONIZED, states.last())
      assertTrue(alarms.reminders.containsKey(key))
      job.cancel()
      runCurrent()
    }
  }

  @Test
  fun disablingWithoutDataKeepsDeliveredNotifications_andRejectsAStaleAccount() = runTest {
    signIn()
    val never =
        object : EventRepository by events {
          override fun getUpcomingEvents() = emptyFlow<List<Event>>()
        }
    for (delivered in listOf(false, true)) {
      preferences.set("patient", NotificationCategory.EVENTS, true)
      coordinator().reconcile("patient", listOf(event), true)
      if (delivered) alarms.delivered += key
      preferences.set("patient", NotificationCategory.EVENTS, false)
      val cancellations = alarms.cancelled.size
      val receipt = plans.read("patient")
      val replaced =
          object : AuthRepository by auth {
            override val currentUser = AuthUser("other")
          }
      val stale = watch(coordinator(never, replaced))
      assertEquals(EventReminderSync.IDLE, states.last())
      assertEquals(cancellations, alarms.cancelled.size)
      assertEquals(receipt, plans.read("patient"))
      stale.cancel()
      runCurrent()
      var job = watch(coordinator(never))
      assertEquals(cancellations + if (delivered) 0 else 1, alarms.cancelled.size)
      assertTrue(plans.read("patient").getValue("yoga").timing.startsWith("paused:"))
      job.cancel()
      runCurrent()
      val after = alarms.cancelled.size
      job = watch(coordinator(never))
      assertEquals("Already paused plans must not cancel again", after, alarms.cancelled.size)
      job.cancel()
      runCurrent()
    }
  }

  @Test
  fun failedReadsNeverCancelExistingAlarms_andRecollectionRetries() = runTest {
    signIn()
    registrations.confirm("patient", "yoga")
    var job = watch()
    job.cancel()
    runCurrent()
    for (kind in listOf("events", "registrations", "preferences", "profile", "auth")) {
      registrations.observeError = if (kind == "registrations") IllegalStateException() else null
      preferences.readFailure = if (kind == "preferences") IllegalStateException() else null
      profiles.getProfileError = if (kind == "profile") IllegalStateException() else null
      auth.observeError = if (kind == "auth") IllegalStateException() else null
      val source =
          if (kind == "events")
              object : EventRepository by events {
                override fun getUpcomingEvents() =
                    flow<List<Event>> { throw IllegalStateException() }
              }
          else events
      job = watch(coordinator(source))
      assertEquals(kind, EventReminderSync.FAILED, states.last())
      assertTrue(alarms.reminders.containsKey(key))
      job.cancel()
      runCurrent()
    }
    registrations.observeError = null
    preferences.readFailure = null
    profiles.getProfileError = null
    auth.observeError = null
    watch()
    assertEquals(EventReminderSync.SYNCHRONIZED, states.last())
  }

  @Test
  fun upstreamCancellationIsNotAnError_andProviderKeepsInjection() = runTest {
    val cancelled =
        object : AuthRepository by auth {
          override fun observeCurrentUser() = flow<AuthUser?> { throw CancellationException() }
        }
    val job = watch(coordinator(account = cancelled))
    assertTrue(job.isCancelled)
    assertTrue(states.isEmpty())
    val context = ApplicationProvider.getApplicationContext<Application>()
    EventRemindersProvider.reset()
    try {
      EventRemindersProvider.coordinator
      fail("not installed")
    } catch (_: IllegalStateException) {}
    ReminderSchedulerProvider.install(context)
    EventRemindersProvider.install(context)
    val installed = EventRemindersProvider.coordinator
    EventRemindersProvider.install(context)
    assertSame(installed, EventRemindersProvider.coordinator)
    val injected = coordinator()
    EventRemindersProvider.coordinator = injected
    EventRemindersProvider.install(context)
    assertSame(injected, EventRemindersProvider.coordinator)
  }
}
