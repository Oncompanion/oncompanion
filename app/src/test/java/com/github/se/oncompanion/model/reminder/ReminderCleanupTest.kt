// Co-authored-by: Claude Code <noreply@anthropic.com>
// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.model.reminder

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.session.PreferencesCleanupJournal
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Cancellation survives partial failures without touching another account's reminders. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReminderCleanupTest {
  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val scheduler = FakeReminderScheduler()
  private val one = ReminderKey("one", "appointment", "visit/one")
  private val tablet = ReminderKey("one", "medication", "pill@18:00")
  private val other = ReminderKey("two", "appointment", "visit")

  private fun prefs(name: String) = context.getSharedPreferences(name, Context.MODE_PRIVATE)

  @Before
  fun before() {
    for (name in
        listOf(
            "reminder_cleanup",
            "reminder_deliveries",
            "appointment_reminder_plans",
            "medication_reminder_plans",
            "caregiver_medication_reminder_plans",
            "event_reminder_plans",
            "caregiver_appointment_reminder_plans",
            "caregiver_event_reminder_plans",
            "cleanup-test",
        )) prefs(name).edit().clear().commit()
    for (key in listOf(one, tablet, other)) prefs("reminder_deliveries")
        .edit()
        .putString(key.uri().toString(), "version")
        .commit()
    for (name in
        listOf(
            "appointment_reminder_plans",
            "medication_reminder_plans",
            "caregiver_medication_reminder_plans",
            "event_reminder_plans",
            "caregiver_appointment_reminder_plans",
            "caregiver_event_reminder_plans",
        )) prefs(name)
        .edit()
        .putString("one", "receipts")
        .putString("two", "other receipts")
        .commit()
    scheduler.cancelled.clear()
    SessionAccess.reopen()
  }

  @After
  fun after() {
    SessionAccess.reopen()
    ReminderCleanupProvider.reset()
  }

  @Test
  fun cleanupWorksBehindClosedGate_cancelsBothKinds_andPreservesOtherAccount() {
    SessionAccess.block()
    val cleanup = ReminderCleanupPreferences(context, scheduler)
    cleanup.clear("one")
    assertEquals(setOf(one, tablet), scheduler.cancelled.toSet())
    for (name in
        listOf(
            "appointment_reminder_plans",
            "medication_reminder_plans",
            "caregiver_medication_reminder_plans",
            "event_reminder_plans",
            "caregiver_appointment_reminder_plans",
            "caregiver_event_reminder_plans",
        )) {
      assertFalse(prefs(name).contains("one"))
      assertEquals("other receipts", prefs(name).getString("two", null))
    }
    assertFalse(prefs("reminder_cleanup").contains("one"))
    assertFalse(scheduler.cancelled.contains(other))
  }

  @Test
  fun signOutCancelsEventAlarmAndClearsItsReceipts_withoutTouchingAnotherAccount() {
    val event = ReminderKey("one", "event", "workshop")
    val otherEvent = ReminderKey("two", "event", "workshop")
    for (key in listOf(event, otherEvent)) {
      prefs("reminder_deliveries").edit().putString(key.uri().toString(), "version").commit()
      scheduler.schedule(Reminder(key, java.time.Instant.EPOCH, "Event", "Room"))
    }
    ReminderCleanupPreferences(context, scheduler).clear("one")
    assertTrue(scheduler.cancelled.contains(event))
    assertFalse(scheduler.reminders.containsKey(event))
    assertTrue(scheduler.reminders.containsKey(otherEvent))
    assertFalse(prefs("event_reminder_plans").contains("one"))
    assertEquals("other receipts", prefs("event_reminder_plans").getString("two", null))
  }

  @Test
  fun signOutCancelsCaregiverAlarmsAndClearsTheirReceipts_withoutTouchingAnotherAccount() {
    for ((feature, store) in
        listOf(
            "caregiver-event" to "caregiver_event_reminder_plans",
            "caregiver-medication" to "caregiver_medication_reminder_plans",
        )) {
      val alarm = ReminderKey("one", feature, "patient/item")
      val otherAlarm = ReminderKey("two", feature, "patient/item")
      for (key in listOf(alarm, otherAlarm)) {
        prefs("reminder_deliveries").edit().putString(key.uri().toString(), "version").commit()
        scheduler.schedule(Reminder(key, java.time.Instant.EPOCH, "Title", "Text"))
      }
      prefs(store).edit().putString("one", "receipts").commit()
      ReminderCleanupPreferences(context, scheduler).clear("one")
      assertTrue(feature, scheduler.cancelled.contains(alarm))
      assertFalse(feature, scheduler.reminders.containsKey(alarm))
      assertTrue(feature, scheduler.reminders.containsKey(otherAlarm))
      assertFalse(feature, prefs(store).contains("one"))
      assertEquals(feature, "other receipts", prefs(store).getString("two", null))
    }
  }

  @Test
  fun failureAfterInvalidation_keepsReceiptsAndDurableQueue_forReconstructedRetry() {
    var fail = true
    val faulty =
        object : ReminderScheduler by scheduler {
          override fun cancel(key: ReminderKey) {
            // Like the real scheduler, invalidation happens before Android cancellation.
            prefs("reminder_deliveries").edit().remove(key.uri().toString()).commit()
            if (fail) error("Android cancellation failed")
            scheduler.cancel(key)
          }
        }
    assertThrows(IllegalStateException::class.java) {
      ReminderCleanupPreferences(context, faulty).clear("one")
    }
    assertTrue(prefs("appointment_reminder_plans").contains("one"))
    assertTrue(prefs("event_reminder_plans").contains("one"))
    assertEquals(2, prefs("reminder_cleanup").getStringSet("one", emptySet())!!.size)
    fail = false
    ReminderCleanupPreferences(context, faulty).clear("one")
    assertEquals(setOf(one, tablet), scheduler.cancelled.toSet())
    assertFalse(prefs("medication_reminder_plans").contains("one"))
    assertFalse(prefs("event_reminder_plans").contains("one"))
    assertTrue(prefs("reminder_deliveries").contains(other.uri().toString()))
  }

  @Test
  fun aQueueCannotCancelAnotherOwnersAlarm() {
    prefs("reminder_cleanup").edit().putStringSet("one", setOf(other.uri().toString())).commit()
    assertThrows(IllegalStateException::class.java) {
      ReminderCleanupPreferences(context, scheduler).clear("one")
    }
    assertFalse(scheduler.cancelled.contains(other))
    assertTrue(prefs("appointment_reminder_plans").contains("one"))
  }

  @Test
  fun journalPreservesOwnerAfterCredentialsDisappear_andClearsItOnlyOnSuccess() {
    val first = PreferencesCleanupJournal(prefs("cleanup-test"))
    first.markPending("one")
    val restarted = PreferencesCleanupJournal(prefs("cleanup-test"))
    assertTrue(restarted.pending)
    assertEquals("one", restarted.ownerUid)
    restarted.setPending(false)
    assertNull(PreferencesCleanupJournal(prefs("cleanup-test")).ownerUid)
  }

  @Test
  fun providerInstalledAfterConstruction_resolvesCleanupAtCallTime_andPreservesInstance() {
    val deferred = ReminderCleanupProvider.cleanup
    ReminderCleanupProvider.install(context)
    ReminderCleanupProvider.install(context)
    deferred.clear("one")
    assertFalse(prefs("appointment_reminder_plans").contains("one"))
  }

  @Test
  fun malformedIdentitiesAreIgnoredInRegistry_butRefusedInDurableQueue() {
    val invalid =
        listOf(
            "https://local/one/appointment/id",
            "oncompanion-reminder://other/one/appointment/id",
            "oncompanion-reminder://local/one/id",
            "oncompanion-reminder://local/one/appointment/%20",
        )
    for (tag in invalid) prefs("reminder_deliveries").edit().putString(tag, "version").commit()
    ReminderCleanupPreferences(context, scheduler).clear("one")
    assertEquals(setOf(one, tablet), scheduler.cancelled.toSet())
    prefs("reminder_cleanup").edit().putStringSet("one", setOf(invalid.first())).commit()
    assertThrows(IllegalStateException::class.java) {
      ReminderCleanupPreferences(context, scheduler).clear("one")
    }
  }

  @Test
  fun failedQueueAndReceiptCommitsRemainRetryable_withoutDroppingCancellationIdentities() {
    for ((name, failAt) in
        listOf(
            "reminder_cleanup" to 1,
            "appointment_reminder_plans" to 1,
            "medication_reminder_plans" to 1,
            "event_reminder_plans" to 1,
            "reminder_cleanup" to 2,
        )) {
      before()
      var commits = 0
      val wrapped =
          object : android.content.ContextWrapper(context) {
            override fun getApplicationContext(): Context = this

            override fun getSharedPreferences(
                key: String,
                mode: Int,
            ): android.content.SharedPreferences {
              val actual = context.getSharedPreferences(key, mode)
              if (key != name) return actual
              return object : android.content.SharedPreferences by actual {
                override fun edit(): android.content.SharedPreferences.Editor {
                  val editor = actual.edit()
                  return object : android.content.SharedPreferences.Editor by editor {
                    override fun commit(): Boolean =
                        if (++commits == failAt) false else editor.commit()
                  }
                }
              }
            }
          }
      assertThrows(IllegalStateException::class.java) {
        ReminderCleanupPreferences(wrapped, scheduler).clear("one")
      }
      if (name == "reminder_cleanup" && failAt == 1) assertTrue(scheduler.cancelled.isEmpty())
      ReminderCleanupPreferences(context, scheduler).clear("one")
      assertFalse(prefs("reminder_cleanup").contains("one"))
      assertFalse(prefs("medication_reminder_plans").contains("one"))
      assertFalse(prefs("event_reminder_plans").contains("one"))
    }
  }

  @Test
  fun ownerlessRecoveryFindsDeliveryQueueAndReceiptOnlyOwners_andRetriesAfterInvalidation() {
    val queued = ReminderKey("three", "appointment", "queued")
    prefs("reminder_cleanup").edit().putStringSet("three", setOf(queued.uri().toString())).commit()
    prefs("event_reminder_plans").edit().putString("four", "receipt only").commit()
    var fail = true
    val device =
        object : ReminderScheduler by scheduler {
          override fun cancel(key: ReminderKey) {
            prefs("reminder_deliveries").edit().remove(key.uri().toString()).commit()
            if (key == one && fail) error("Interrupted cancellation")
            scheduler.cancel(key)
          }
        }
    val account = FakeAuthRepository()
    assertThrows(IllegalStateException::class.java) {
      ReminderCleanupPreferences(context, device, account).clear(null)
    }
    assertTrue(prefs("reminder_cleanup").contains("one"))
    assertTrue(prefs("appointment_reminder_plans").contains("one"))
    fail = false
    ReminderCleanupPreferences(context, device, account).clear(null)
    assertEquals(setOf(one, tablet, other, queued), scheduler.cancelled.toSet())
    for (name in
        listOf(
            "reminder_cleanup",
            "reminder_deliveries",
            "appointment_reminder_plans",
            "medication_reminder_plans",
            "event_reminder_plans",
            "caregiver_appointment_reminder_plans",
            "caregiver_event_reminder_plans",
        )) {
      assertTrue(name, prefs(name).all.isEmpty())
    }
  }

  @Test
  fun ownerlessRecoveryRefusesActiveAuthenticationAndInvalidOwners() {
    val active =
        object : AuthRepository by FakeAuthRepository() {
          override val currentUser = AuthUser("active")
        }
    assertThrows(IllegalStateException::class.java) {
      ReminderCleanupPreferences(context, scheduler, active).clear(null)
    }
    assertTrue(scheduler.cancelled.isEmpty())
    prefs("appointment_reminder_plans").edit().putString(" ", "invalid owner").commit()
    assertThrows(IllegalStateException::class.java) {
      ReminderCleanupPreferences(context, scheduler, FakeAuthRepository()).clear(null)
    }
    assertTrue(scheduler.cancelled.isEmpty())
  }

  @Test
  fun authenticationAppearingDuringOwnerlessRecoveryBlocksCancellation() {
    var reads = 0
    val account =
        object : AuthRepository by FakeAuthRepository() {
          override val currentUser: AuthUser?
            get() = if (++reads == 1) null else AuthUser("active")
        }
    assertThrows(IllegalStateException::class.java) {
      ReminderCleanupPreferences(context, scheduler, account).clear(null)
    }
    assertTrue(scheduler.cancelled.isEmpty())
    assertTrue(prefs("appointment_reminder_plans").contains("one"))
  }

  @Test
  fun anUninstalledProviderThrowsInsteadOfPretendingToClean() {
    ReminderCleanupProvider.reset()
    assertThrows(IllegalStateException::class.java) { ReminderCleanupProvider.cleanup.clear("one") }
    assertTrue(prefs("appointment_reminder_plans").contains("one"))
  }
}
