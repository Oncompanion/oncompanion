// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.domain.reminder

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.event.Event
import com.github.se.oncompanion.model.reminder.*
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import java.time.*
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Tests the timing, persistence and cancellation boundaries of [ReconcileEventReminders]. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReconcileEventRemindersTest {
  private val now = Instant.parse("2030-01-01T12:00:00Z")
  private val auth = FakeAuthRepository { AuthUser(it) }
  private val scheduler = FakeReminderScheduler()
  private val plans = FakeAppointmentReminderPlans()
  private val text = EventReminderText { ReminderText(it.title, "${it.startDateTime} ${it.place}") }

  private fun coordinator(
      store: AppointmentReminderPlans = plans,
      zone: ZoneId? = ZoneOffset.UTC,
      clock: Clock = Clock.fixed(now, ZoneOffset.UTC),
      formatter: EventReminderText = text,
  ) = ReconcileEventReminders(formatter, auth, scheduler, store, clock, zone)

  private fun event(id: String = "yoga", seconds: Long = 7200) =
      Event(
          id,
          "Fictional workshop",
          "Community room",
          LocalDateTime.ofInstant(now.plusSeconds(seconds), ZoneOffset.UTC),
          summary = "Summary",
          description = "Description",
      )

  private fun key(id: String = "yoga") = ReminderKey("patient", "event", id)

  @Before
  fun before() {
    SessionAccess.reopen()
  }

  @After
  fun after() {
    SessionAccess.reopen()
  }

  @Test
  fun suspendingAnotherAccountsReceiptsDoesNothingWhenSignedOutOrSwitched() = runTest {
    auth.signInWithGoogle("patient")
    val engine = coordinator()
    engine.reconcile("patient", listOf(event()), true)
    val pending = scheduler.reminders.toMap()
    val receipts = plans.read("patient")
    for (account in listOf(null, "other")) {
      if (account == null) auth.signOut() else auth.signInWithGoogle(account)
      engine.suspendSaved("patient")
      assertEquals(pending, scheduler.reminders)
      assertEquals(receipts, plans.read("patient"))
    }
  }

  @Test
  fun startingAnEventKeepsItsShownNotification_butRemovalStillCancels() = runTest {
    auth.signInWithGoogle("patient")
    for ((delivered, stillConfirmed) in listOf(true to true, false to true, true to false)) {
      val e = event(seconds = 1800)
      coordinator().reconcile("patient", listOf(e), true)
      if (delivered) scheduler.delivered += key()
      val cancellations = scheduler.cancelled.size
      val started = coordinator(clock = Clock.fixed(now.plusSeconds(1800), ZoneOffset.UTC))
      val entries = if (stillConfirmed) listOf(e) else emptyList()
      started.reconcile("patient", entries, true)
      val expected = cancellations + if (delivered && stillConfirmed) 0 else 1
      assertEquals(
          "delivered=$delivered, confirmed=$stillConfirmed",
          expected,
          scheduler.cancelled.size,
      )
      assertTrue(plans.read("patient").isEmpty())
      started.reconcile("patient", entries, true)
      assertEquals(expected, scheduler.cancelled.size)
      scheduler.cancel(key())
    }
  }

  @Test
  fun blockedFirstEventIsNotOverwrittenByAnUnchangedOrSkippedSecondEvent() = runTest {
    auth.signInWithGoogle("patient")
    for (skipped in listOf(false, true)) {
      val c = coordinator()
      val second = event("second", if (skipped) 1800 else 7200)
      c.reconcile("patient", listOf(second), true)
      if (skipped) {
        c.reconcile("patient", listOf(second), false)
        c.reconcile("patient", listOf(second), true)
      }
      scheduler.result = ReminderScheduleResult.EXACT_ALARMS_BLOCKED
      assertEquals(
          EventReminderSync.BLOCKED,
          c.reconcile("patient", listOf(event("first"), second), true),
      )
      assertFalse(plans.read("patient").containsKey("first"))
      assertTrue(plans.read("patient").containsKey("second"))
      scheduler.result = ReminderScheduleResult.SCHEDULED
      c.reconcile("patient", emptyList(), true)
    }
  }

  @Test
  fun unchangedEntriesDoNotWriteReceipts_andEachPassFormatsOnce() = runTest {
    auth.signInWithGoogle("patient")
    var formatted = 0
    val c =
        coordinator(
            formatter =
                EventReminderText {
                  formatted++
                  text.format(it)
                }
        )
    c.reconcile("patient", listOf(event()), true)
    assertEquals(1, formatted)
    val writes = plans.writeCount
    c.reconcile("patient", listOf(event()), true)
    assertEquals(2, formatted)
    assertEquals(writes, plans.writeCount)
    c.reconcile("patient", listOf(event().copy(place = "New room")), true)
    assertEquals(3, formatted)
    assertEquals(writes + 1, plans.writeCount)
  }

  @Test
  fun startedEventsKeepShownNotifications_butPendingAndRemovedEventsAreCancelled() = runTest {
    auth.signInWithGoogle("patient")
    for ((secondsLater, delivered, shouldCancel) in
        listOf(
            Triple(2100L, true, false),
            Triple(2100L, false, true),
            Triple(900L, true, true),
        )) {
      coordinator().reconcile("patient", listOf(event(seconds = 1800)), true)
      if (delivered) scheduler.delivered += key()
      val cancellations = scheduler.cancelled.size
      val resumed = coordinator(clock = Clock.fixed(now.plusSeconds(secondsLater), ZoneOffset.UTC))
      resumed.reconcile("patient", emptyList(), true, confirmedIds = setOf("yoga"))
      assertEquals(
          "elapsed=$secondsLater, delivered=$delivered",
          cancellations + if (shouldCancel) 1 else 0,
          scheduler.cancelled.size,
      )
      assertTrue(plans.read("patient").isEmpty())
      resumed.reconcile("patient", emptyList(), true, confirmedIds = setOf("yoga"))
      assertEquals(cancellations + if (shouldCancel) 1 else 0, scheduler.cancelled.size)
    }
  }

  @Test
  fun timingBoundaries_andDuplicateSnapshots() = runTest {
    auth.signInWithGoogle("patient")
    val cases =
        listOf(
            -1L to null,
            0L to null,
            1L to now,
            3599L to now,
            3600L to now,
            3601L to now.plusSeconds(1),
        )
    for ((seconds, expected) in cases) {
      val id = seconds.toString()
      val event = event(id, seconds)
      coordinator().reconcile("patient", listOf(event, event), true)
      assertEquals(expected, scheduler.reminders[key(id)]?.at)
      val count = scheduler.scheduled.size
      coordinator().reconcile("patient", listOf(event), true)
      assertEquals("same immediate plan must not replay", count, scheduler.scheduled.size)
    }
    assertEquals(
        EventReminderSync.SYNCHRONIZED,
        coordinator().reconcile("patient", emptyList(), true),
    )
    assertTrue(scheduler.reminders.isEmpty())
  }

  @Test
  fun partialCacheRemovesOnlyKnownExpiredEvents_untilACompleteSnapshotArrives() = runTest {
    auth.signInWithGoogle("patient")
    val c = coordinator()
    c.reconcile("patient", listOf(event("known"), event("missing")), true)
    val missingReceipt = plans.read("patient").getValue("missing")
    c.reconcile("patient", listOf(event("known", -1)), true, knownIds = setOf("known"))
    assertEquals(setOf(key("missing")), scheduler.reminders.keys)
    assertEquals(mapOf("missing" to missingReceipt), plans.read("patient"))
    // A successful live snapshot is complete and can remove the remaining obsolete record.
    c.reconcile("patient", emptyList(), true)
    assertTrue(scheduler.reminders.isEmpty())
    assertTrue(plans.read("patient").isEmpty())
  }

  @Test
  fun editsReplacePendingContent_andRemovalCancelsOnlyTheEvent() = runTest {
    auth.signInWithGoogle("patient")
    val other = Reminder(ReminderKey("patient", "appointment", "yoga"), now, "Visit", "Visit")
    scheduler.schedule(other)
    val c = coordinator()
    val original = event()
    c.reconcile("patient", listOf(original), true)
    for (edited in
        listOf(
            original.copy(place = "Different room"),
            original.copy(title = "Updated workshop"),
        )) {
      val before = scheduler.scheduled.size
      c.reconcile("patient", listOf(edited), true)
      assertEquals(before + 1, scheduler.scheduled.size)
      assertEquals(edited.title, scheduler.reminders.getValue(key()).title)
      assertEquals(
          "${edited.startDateTime} ${edited.place}",
          scheduler.reminders.getValue(key()).text,
      )
    }
    val edited = original.copy(title = "Updated workshop", place = "Different room")
    c.reconcile("patient", listOf(edited), true)
    assertEquals("Updated workshop", scheduler.reminders.getValue(key()).title)
    assertTrue(scheduler.reminders.getValue(key()).text.contains("Different room"))
    val count = scheduler.scheduled.size
    c.reconcile("patient", listOf(edited.copy(description = "Unrelated description")), true)
    assertEquals(count, scheduler.scheduled.size)
    c.reconcile("patient", emptyList(), true)
    assertEquals(setOf(other.key), scheduler.reminders.keys)
    assertTrue(plans.read("patient").isEmpty())
  }

  @Test
  fun consumedImmediateReminderOnlyReplaysForANewTime() = runTest {
    auth.signInWithGoogle("patient")
    val c = coordinator()
    val near = event(seconds = 60)
    c.reconcile("patient", listOf(near), true)
    scheduler.delivered += key()
    c.reconcile(
        "patient",
        listOf(near.copy(title = "New title", place = "New place")),
        true,
        repair = true,
    )
    assertEquals(1, scheduler.scheduled.size)
    c.reconcile("patient", listOf(event(seconds = 120)), true)
    assertEquals(2, scheduler.scheduled.size)
    assertEquals(now, scheduler.scheduled.last().at)
  }

  @Test
  fun blockedAlarmsAreRetryable_andUndeliveredPlansCanBeRepaired() = runTest {
    auth.signInWithGoogle("patient")
    for (result in
        listOf(
            ReminderScheduleResult.NOTIFICATIONS_BLOCKED,
            ReminderScheduleResult.EXACT_ALARMS_BLOCKED,
        )) {
      val c = coordinator()
      scheduler.result = result
      assertEquals(EventReminderSync.BLOCKED, c.reconcile("patient", listOf(event()), true))
      assertTrue(plans.read("patient").isEmpty())
      scheduler.result = ReminderScheduleResult.SCHEDULED
      assertEquals(EventReminderSync.SYNCHRONIZED, c.reconcile("patient", listOf(event()), true))
      scheduler.reminders.clear()
      c.reconcile("patient", listOf(event()), true, repair = true)
      assertTrue(scheduler.reminders.containsKey(key()))
      c.reconcile("patient", emptyList(), true)
    }
  }

  @Test
  fun preferencesPauseWithoutChangingRegistration_andNeverCatchUpOnReenable() = runTest {
    auth.signInWithGoogle("patient")
    for (seconds in listOf(60L, 7200L)) {
      val c = coordinator()
      val e = event(seconds = seconds)
      c.reconcile("patient", listOf(e), true)
      c.reconcile("patient", listOf(e), false)
      assertFalse(scheduler.reminders.containsKey(key()))
      val count = scheduler.scheduled.size
      c.reconcile("patient", listOf(e), true, repair = true)
      assertEquals(count + if (seconds > 3600) 1 else 0, scheduler.scheduled.size)
      val afterEnable = scheduler.scheduled.size
      c.reconcile("patient", listOf(e.copy(title = "Changed")), true, repair = true)
      if (seconds < 3600) assertEquals(afterEnable, scheduler.scheduled.size)
      c.reconcile("patient", emptyList(), true)
    }
    val e = event(seconds = 60)
    coordinator().reconcile("patient", listOf(e), true)
    scheduler.delivered += key()
    val cancelled = scheduler.cancelled.count { it == key() }
    coordinator().reconcile("patient", listOf(e), false)
    assertEquals(
        "Disabling reminders must keep an already shown notification",
        cancelled,
        scheduler.cancelled.count { it == key() },
    )
  }

  @Test
  fun reenablingInTheLastHourSkipsWhetherOrNotTheMoveWasSeenWhileOff() = runTest {
    auth.signInWithGoogle("patient")
    for (seenWhileOff in listOf(true, false)) {
      plans.write("patient", emptyMap())
      val c = coordinator()
      c.reconcile("patient", listOf(event(seconds = 7200)), true)
      c.reconcile("patient", listOf(event(seconds = 7200)), false)
      if (seenWhileOff) c.reconcile("patient", listOf(event(seconds = 1800)), false)
      val before = scheduler.scheduled.size
      c.reconcile("patient", listOf(event(seconds = 1800)), true)
      assertEquals("seen while off: $seenWhileOff", before, scheduler.scheduled.size)
      assertFalse(scheduler.reminders.containsKey(key()))
    }
  }

  @Test
  fun blockedMoveThenMoveBackStillSchedules() = runTest {
    auth.signInWithGoogle("patient")
    for (result in
        listOf(
            ReminderScheduleResult.EXACT_ALARMS_BLOCKED,
            ReminderScheduleResult.NOTIFICATIONS_BLOCKED,
        )) {
      val c = coordinator()
      c.reconcile("patient", listOf(event(seconds = 7200)), true)
      scheduler.result = result
      assertEquals(
          EventReminderSync.BLOCKED,
          c.reconcile("patient", listOf(event(seconds = 10800)), true),
      )
      assertFalse(scheduler.reminders.containsKey(key()))
      assertTrue(plans.read("patient").isEmpty())
      scheduler.result = ReminderScheduleResult.SCHEDULED
      c.reconcile("patient", listOf(event(seconds = 7200)), true)
      assertEquals(now.plusSeconds(3600), scheduler.reminders[key()]?.at)
      c.reconcile("patient", emptyList(), true)
    }
  }

  @Test
  fun wrongAccountClosedSessionAndMalformedEntriesCannotSchedule() = runTest {
    auth.signInWithGoogle("patient")
    assertEquals(EventReminderSync.IDLE, coordinator().reconcile("other", listOf(event()), true))
    coordinator()
        .reconcile("patient", listOf(event().copy(id = ""), event().copy(title = "")), true)
    assertTrue(scheduler.scheduled.isEmpty())
    SessionAccess.block()
    try {
      coordinator().reconcile("patient", listOf(event()), true)
      fail("closed boundary")
    } catch (_: IllegalStateException) {
      assertTrue(scheduler.scheduled.isEmpty())
    }
    SessionAccess.reopen()
    auth.signOut()
    assertEquals(EventReminderSync.IDLE, coordinator().reconcile("patient", listOf(event()), true))
  }

  @Test
  fun receiptsAreDurablePrivateAndSeparateFromAppointments() = runTest {
    auth.signInWithGoogle("patient")
    val context = ApplicationProvider.getApplicationContext<Application>()
    val appt = AppointmentReminderPlansPreferences(context)
    appt.write("patient", mapOf("yoga" to AppointmentReminderPlan(now, "t", "c")))
    val eventStore =
        AppointmentReminderPlansPreferences(context, EventReminderPlansProvider.PREFERENCES_NAME)
    coordinator(eventStore).reconcile("patient", listOf(event(seconds = 60)), true)
    val count = scheduler.scheduled.size
    coordinator(
            AppointmentReminderPlansPreferences(
                context,
                EventReminderPlansProvider.PREFERENCES_NAME,
            )
        )
        .reconcile("patient", listOf(event(seconds = 60)), true)
    assertEquals(count, scheduler.scheduled.size)
    val raw =
        context
            .getSharedPreferences(EventReminderPlansProvider.PREFERENCES_NAME, 0)
            .getString("patient", "")!!
    assertFalse(raw.contains("Fictional workshop"))
    assertFalse(raw.contains("Community room"))
    coordinator(eventStore).reconcile("patient", emptyList(), true)
    assertEquals(1, appt.read("patient").size)
  }

  @Test
  fun eventTimesUsePhoneZoneIncludingElapsedHourAcrossDst() = runTest {
    auth.signInWithGoogle("patient")
    val original = java.util.TimeZone.getDefault()
    try {
      java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone("Europe/Zurich"))
      val e = event().copy(startDateTime = LocalDateTime.of(2030, 3, 31, 3, 30))
      coordinator(zone = null).reconcile("patient", listOf(e), true)
      assertEquals(
          e.startDateTime.atZone(ZoneId.of("Europe/Zurich")).toInstant().minusSeconds(3600),
          scheduler.reminders.getValue(key()).at,
      )
    } finally {
      java.util.TimeZone.setDefault(original)
    }
  }
}
