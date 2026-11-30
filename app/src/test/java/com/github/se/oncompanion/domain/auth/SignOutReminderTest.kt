// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.domain.auth

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.github.se.oncompanion.model.reminder.ReminderCleanup
import com.github.se.oncompanion.model.session.FakeLocalSessionRepository
import com.github.se.oncompanion.model.session.PreferencesCleanupJournal
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Sign-out keeps alarm cleanup retryable after authentication and process state are lost. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(ExperimentalCoroutinesApi::class)
class SignOutReminderTest {
  @After
  fun after() {
    SessionAccess.reopen()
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
}
