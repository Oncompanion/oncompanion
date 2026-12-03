// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.domain.reminder

import com.github.se.oncompanion.model.appointment.*
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.event.*
import com.github.se.oncompanion.model.medication.*
import com.github.se.oncompanion.model.reminder.*
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.model.user.*
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import java.time.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Events participate in the finite cache-only pass without weakening other reminder categories. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class EventReminderRecoveryTest {
  private val now = Instant.parse("2030-01-01T12:00:00Z")
  private val clock = Clock.fixed(now, ZoneOffset.UTC)
  private val auth = FakeAuthRepository { AuthUser(it) }
  private val profiles = FakeUserProfileRepository()
  private val appointments = FakeAppointmentRepository()
  private val medications = FakeMedicationRepository()
  private val event =
      Event(
          "yoga",
          "Fictional workshop",
          "Room",
          LocalDateTime.of(2030, 1, 1, 14, 0),
          summary = "S",
          description = "D",
      )
  private val events = FakeEventRepository(listOf(event))
  private val registrations = FakeEventRegistrationRepository()
  private val preferences = FakeNotificationPreferencesRepository()
  private val alarms = FakeReminderScheduler()
  private val plans = FakeAppointmentReminderPlans()
  private val eventKey = ReminderKey("patient", "event", "yoga")

  private fun restore(
      source: EventRepository = events,
      confirmed: EventRegistrationRepository = registrations,
      settings: NotificationPreferencesRepository = preferences,
  ) =
      RestoreReminders(
          appointments,
          medications,
          object : UserProfileRepository by profiles {
            override suspend fun getCachedProfile(uid: String) = profiles.getProfile(uid)
          },
          auth,
          ReconcileAppointmentReminders(
              AppointmentReminderText { a, _ -> ReminderText(a.title, "Date") },
              appointments,
              auth,
              profiles,
              alarms,
              FakeAppointmentReminderPlans(),
              clock,
          ),
          ReconcileMedicationReminders(
              medications,
              auth,
              alarms,
              FakeMedicationReminderPlans(),
              clock,
          ),
          source,
          confirmed,
          settings,
          ReconcileEventReminders(
              EventReminderText { ReminderText(it.title, it.place) },
              auth,
              alarms,
              plans,
              clock,
              ZoneOffset.UTC,
          ),
      )

  @Before
  fun before() = runTest {
    SessionAccess.reopen()
    auth.signInWithGoogle("patient")
    profiles.seed(UserProfile("patient", Role.PATIENT, "Alex"))
    registrations.confirm("patient", "yoga")
    appointments.seed(
        "patient",
        Appointment("visit", "Fictional visit", now.plusSeconds(7200), AppointmentType.OTHER),
    )
  }

  @After
  fun after() {
    SessionAccess.reopen()
  }

  @Test
  fun restorationWaitsForCachedConfirmationsBeforeSchedulingTheirEvents() = runTest {
    val delayed =
        object : EventRegistrationRepository by registrations {
          override suspend fun getCachedRegisteredEventIds(uid: String) =
              super<EventRegistrationRepository>.getCachedRegisteredEventIds(uid)

          override fun observeRegisteredEventIds(uid: String) =
              kotlinx.coroutines.flow.flow {
                kotlinx.coroutines.yield()
                emit(registrations.registeredEventIds(uid))
              }
        }
    assertEquals(ReminderRestoration.COMPLETE, restore(confirmed = delayed)())
    assertTrue(alarms.reminders.containsKey(eventKey))
  }

  @Test
  fun rebootRepairsEventDespiteOldReceipt_withoutReplayingDeliveredImmediateEvents() = runTest {
    assertEquals(ReminderRestoration.COMPLETE, restore()())
    val before = alarms.reminders.toMap()
    assertEquals(2, before.size)
    alarms.reminders.clear()
    assertEquals(ReminderRestoration.COMPLETE, restore()())
    assertEquals(before, alarms.reminders)
    events.seed(
        event.copy(startDateTime = LocalDateTime.ofInstant(now.plusSeconds(60), ZoneOffset.UTC))
    )
    restore()()
    alarms.delivered += eventKey
    val count = alarms.scheduled.count { it.key == eventKey }
    restore()()
    assertEquals(count, alarms.scheduled.count { it.key == eventKey })
  }

  @Test
  fun incompleteRegistrationCachePreservesDeliveredEvent_andAndroidBlocksAreReported() = runTest {
    events.seed(
        event.copy(startDateTime = LocalDateTime.ofInstant(now.plusSeconds(60), ZoneOffset.UTC))
    )
    restore()()
    alarms.delivered += eventKey
    alarms.reminders.remove(eventKey)
    val receipt = plans.read("patient")
    val count = alarms.scheduled.count { it.key == eventKey }
    val missing =
        object : EventRegistrationRepository by registrations {
          override suspend fun getCachedRegisteredEventIds(uid: String) = emptySet<String>()
        }
    assertEquals(ReminderRestoration.COMPLETE, restore(confirmed = missing)())
    assertEquals(receipt, plans.read("patient"))
    assertTrue(alarms.wasDelivered(eventKey))
    restore()()
    assertEquals(count, alarms.scheduled.count { it.key == eventKey })
    // A changed event needs another alarm, so the Android refusal is observable.
    events.seed(event)
    alarms.result = ReminderScheduleResult.EXACT_ALARMS_BLOCKED
    assertEquals(ReminderRestoration.BLOCKED, restore()())
    alarms.result = ReminderScheduleResult.SCHEDULED
    assertEquals(ReminderRestoration.COMPLETE, restore()())
    assertTrue(alarms.reminders.containsKey(eventKey))
  }

  @Test
  fun signOutAndSameAccountSignInRebuildUnchangedEvents_andOtherAccountSeesNone() = runTest {
    restore()()
    alarms.cancel(eventKey)
    plans.write("patient", emptyMap())
    auth.signOut()
    assertEquals(ReminderRestoration.IDLE, restore()())
    auth.signInWithGoogle("patient")
    restore()()
    assertTrue(alarms.reminders.containsKey(eventKey))
    alarms.cancel(eventKey)
    auth.signInWithGoogle("other")
    profiles.seed(UserProfile("other", Role.PATIENT, "Taylor"))
    restore()()
    assertFalse(alarms.reminders.containsKey(eventKey))
  }

  @Test
  fun unreadableCachesPreserveEventAlarm_andDoNotBlockAppointmentRecovery() = runTest {
    restore()()
    for (kind in listOf("events", "registrations", "preferences")) {
      alarms.reminders.remove(ReminderKey("patient", "appointment", "visit"))
      val source =
          if (kind == "events")
              object : EventRepository by events {
                override suspend fun getCachedEvents(ids: Set<String>): List<Event> =
                    error("cache unavailable")
              }
          else events
      val confirmed =
          if (kind == "registrations")
              object : EventRegistrationRepository by registrations {
                override suspend fun getCachedRegisteredEventIds(uid: String): Set<String> =
                    error("cache unavailable")
              }
          else registrations
      val settings =
          if (kind == "preferences")
              object : NotificationPreferencesRepository by preferences {
                override suspend fun getCached(uid: String): NotificationPreferences =
                    error("cache unavailable")
              }
          else preferences
      assertEquals(kind, ReminderRestoration.RETRY, restore(source, confirmed, settings)())
      assertTrue(alarms.reminders.containsKey(eventKey))
      // Shared category choices must be readable before either kind can be enabled.
      assertEquals(
          kind != "preferences",
          alarms.reminders.containsKey(ReminderKey("patient", "appointment", "visit")),
      )
    }
  }

  @Test
  fun disabledPreferenceCancels_andMissingCachedConfirmationIsPreserved_andCancellationPropagates() =
      runTest {
        restore()()
        preferences.set("patient", NotificationCategory.EVENTS, false)
        restore()()
        assertFalse(alarms.reminders.containsKey(eventKey))
        preferences.set("patient", NotificationCategory.EVENTS, true)
        restore()()
        assertTrue(alarms.reminders.containsKey(eventKey))
        registrations.remove("patient", "yoga")
        assertEquals(ReminderRestoration.COMPLETE, restore()())
        assertTrue(alarms.reminders.containsKey(eventKey))
        val cancelled =
            object : EventRegistrationRepository by registrations {
              override suspend fun getCachedRegisteredEventIds(uid: String): Set<String> =
                  throw CancellationException()
            }
        try {
          restore(confirmed = cancelled)()
          fail("cancelled")
        } catch (_: CancellationException) {}
      }
}
