// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.domain.auth

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.github.se.oncompanion.model.reminder.*
import com.github.se.oncompanion.model.reminder.ReminderCleanup
import com.github.se.oncompanion.model.session.FakeLocalSessionRepository
import com.github.se.oncompanion.model.session.PreferencesCleanupJournal
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowAlarmManager

/** Sign-out keeps alarm cleanup retryable after authentication and process state are lost. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(ExperimentalCoroutinesApi::class)
class SignOutReminderTest {
  @After
  fun after() {
    SessionAccess.reopen()
    ReminderCleanupProvider.reset()
  }

  @Test
  fun failedReminderCleanup_blocksNewSession_andReconstructedRetryUsesPersistedOwner() = runTest {
    val auth = FakeAuthRepository { com.github.se.oncompanion.model.auth.AuthUser(it) }
    auth.signInWithGoogle("one")
    val local = FakeLocalSessionRepository()
    val prefs =
        ApplicationProvider.getApplicationContext<Context>()
            .getSharedPreferences("reminder-sign-out", Context.MODE_PRIVATE)
    prefs.edit().clear().commit()
    val journal = PreferencesCleanupJournal(prefs)
    val owners = mutableListOf<String?>()
    var fail = true
    val cleanup = ReminderCleanup { owner ->
      owners += owner
      assertTrue(journal.pending)
      if (fail) error("Cancellation failed")
    }
    val first =
        SignOut(auth, local, backgroundScope, reminders = cleanup).apply { initialize(journal) }
    first.begin {}
    runCurrent()
    assertEquals(SignOutState.FAILED, first.state.value)
    assertNull(auth.currentUser)
    assertTrue(journal.pending)
    assertEquals("one", journal.ownerUid)
    assertFalse(local.calls.contains("reopen"))
    fail = false
    val restarted = SignOut(auth, local, backgroundScope, reminders = cleanup)
    restarted.initialize(PreferencesCleanupJournal(prefs))
    restarted.retry {}
    runCurrent()
    assertEquals(listOf("one", "one"), owners)
    assertEquals(SignOutState.COMPLETE, restarted.state.value)
    assertNull(journal.ownerUid)
  }

  @Test
  fun staySignedInPreservesReminders_butExplicitDiscardCancelsThem() = runTest {
    val auth = FakeAuthRepository { com.github.se.oncompanion.model.auth.AuthUser(it) }
    auth.signInWithGoogle("one")
    val local = FakeLocalSessionRepository().apply { synchronizeAction = { error("Offline") } }
    val journal = com.github.se.oncompanion.model.session.FakeCleanupJournal()
    val owners = mutableListOf<String?>()
    val signOut =
        SignOut(auth, local, backgroundScope, reminders = ReminderCleanup { owners += it })
    signOut.initialize(journal)
    signOut.begin {}
    runCurrent()
    signOut.staySignedIn()
    assertTrue(owners.isEmpty())
    signOut.begin {}
    runCurrent()
    signOut.discard {}
    runCurrent()
    assertEquals(listOf("one"), owners)
    assertEquals(SignOutState.COMPLETE, signOut.state.value)
  }

  @Test
  fun legacyPendingJournalCanRecoverTheStillAuthenticatedOwner() = runTest {
    val auth = FakeAuthRepository { com.github.se.oncompanion.model.auth.AuthUser(it) }
    auth.signInWithGoogle("one")
    val journal = com.github.se.oncompanion.model.session.FakeCleanupJournal(true)
    val owners = mutableListOf<String?>()
    val signOut =
        SignOut(
            auth,
            FakeLocalSessionRepository(),
            backgroundScope,
            reminders = ReminderCleanup { owners += it },
        )
    signOut.initialize(journal)
    signOut.retry {}
    runCurrent()
    assertEquals(listOf("one"), owners)
    assertEquals(SignOutState.COMPLETE, signOut.state.value)
  }

  @Test
  fun legacyOwnerlessRetryCancelsRealAlarmsDisplayedNotificationsAndAllReceipts() = runTest {
    val context = ApplicationProvider.getApplicationContext<Application>()
    shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    ShadowAlarmManager.setCanScheduleExactAlarms(true)
    SessionAccess.reopen()
    val auth = FakeAuthRepository()
    val scheduler = AlarmReminderScheduler(context)
    val keys =
        listOf(
            ReminderKey("alex", "appointment", "visit"),
            ReminderKey("other", "medication", "pill"),
            ReminderKey("events-only", "event", "workshop"),
        )
    for (key in keys) {
      assertEquals(
          ReminderScheduleResult.SCHEDULED,
          scheduler.schedule(
              Reminder(key, Instant.parse("2030-01-01T12:00:00Z"), "Fictional visit", "Date")
          ),
      )
      for (name in
          listOf(
              "appointment_reminder_plans",
              "medication_reminder_plans",
              EventReminderPlansProvider.PREFERENCES_NAME,
          )) {
        context
            .getSharedPreferences(name, Context.MODE_PRIVATE)
            .edit()
            .putString(key.ownerUid, "receipt")
            .commit()
      }
    }
    assertTrue(
        ReminderNotifications(context)
            .show(keys.first().uri().toString(), "Fictional visit", "Date")
    )
    val prefs = context.getSharedPreferences("legacy-ownerless", Context.MODE_PRIVATE)
    prefs.edit().clear().putBoolean("cleanup_pending", true).commit()
    val journal = PreferencesCleanupJournal(prefs)
    val signOut =
        SignOut(
                auth,
                FakeLocalSessionRepository(),
                backgroundScope,
                reminders = ReminderCleanupPreferences(context, scheduler, auth),
            )
            .apply { initialize(journal) }
    assertEquals(SignOutState.FAILED, signOut.state.value)
    signOut.retry {}
    runCurrent()
    assertEquals(SignOutState.COMPLETE, signOut.state.value)
    assertFalse(journal.pending)
    assertTrue(
        shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms.isEmpty()
    )
    assertTrue(
        context.getSystemService(NotificationManager::class.java).activeNotifications.isEmpty()
    )
    for (name in
        listOf(
            "reminder_cleanup",
            "reminder_deliveries",
            "appointment_reminder_plans",
            "medication_reminder_plans",
            EventReminderPlansProvider.PREFERENCES_NAME,
        )) {
      assertTrue(name, context.getSharedPreferences(name, Context.MODE_PRIVATE).all.isEmpty())
    }
  }

  @Test
  fun missingInstallationKeepsSignOutFailedUntilInstalledCleanupSucceeds() = runTest {
    ReminderCleanupProvider.reset()
    val context = ApplicationProvider.getApplicationContext<Context>()
    val auth = FakeAuthRepository { com.github.se.oncompanion.model.auth.AuthUser(it) }
    auth.signInWithGoogle("one")
    val local = FakeLocalSessionRepository()
    val journal = com.github.se.oncompanion.model.session.FakeCleanupJournal()
    val signOut = SignOut(auth, local, backgroundScope).apply { initialize(journal) }
    signOut.begin {}
    runCurrent()
    assertEquals(SignOutState.FAILED, signOut.state.value)
    assertTrue(journal.pending)
    assertFalse(local.calls.contains("reopen"))
    ReminderCleanupProvider.install(context)
    signOut.retry {}
    runCurrent()
    assertEquals(SignOutState.COMPLETE, signOut.state.value)
    assertFalse(journal.pending)
  }
}
