// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.domain.auth

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.FakeLastOpened
import com.github.se.oncompanion.model.carecircle.LastOpenedProvider
import com.github.se.oncompanion.model.medication.*
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.ClearedNotifications
import com.github.se.oncompanion.model.notification.ClearedNotificationsInMemory
import com.github.se.oncompanion.model.notification.ClearedNotificationsProvider
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.reminder.FakeReminderCleanup
import com.github.se.oncompanion.model.session.FakeCleanupJournal
import com.github.se.oncompanion.model.session.FakeLocalSessionRepository
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Checks account-scoped caregiver cache cleanup, consent, durable failure and owner recovery. */
@RunWith(RobolectricTestRunner::class)
@OptIn(ExperimentalCoroutinesApi::class)
class SignOutCaregiverCacheTest {
  private val originalOpened = LastOpenedProvider.store
  private val originalSeen = SeenPrescriptionsProvider.store
  private val originalCleared = ClearedNotificationsProvider.store
  private val cleared = ClearedNotificationsInMemory()
  // The "Your circle" notification each account cleared
  private val news =
      CircleNotification(
          kind = NotificationKind.PRESCRIPTION_ADDED,
          itemId = "rx",
          actorUid = "marc",
          actorFirstName = "Marc",
          createdAt = Instant.parse("2026-01-01T09:00:00Z"),
      )
  private val opened = FakeLastOpened()
  private val preferences =
      ApplicationProvider.getApplicationContext<Context>()
          .getSharedPreferences("sign-out-caregiver-caches", Context.MODE_PRIVATE)
  private val at = Instant.parse("2026-01-01T10:00:00Z")

  @Before
  fun seed() {
    SessionAccess.reopen()
    preferences.edit().clear().commit()
    LastOpenedProvider.store = opened
    SeenPrescriptionsProvider.store = SeenPrescriptionsPreferences(preferences)
    ClearedNotificationsProvider.store = cleared
    cleared.forget(null)
    for (owner in listOf("sam", "sam-other")) {
      opened.markOpened(owner, "patient", at)
      SeenPrescriptionsProvider.store.markSeen(owner, "patient", "rx")
      cleared.clear(owner, listOf(news))
    }
  }

  @After
  fun restore() {
    LastOpenedProvider.store = originalOpened
    SeenPrescriptionsProvider.store = originalSeen
    ClearedNotificationsProvider.store = originalCleared
    SessionAccess.reopen()
  }

  @Test
  fun normalAndDiscardSignOutForgetOnlyTheEndingAccount() = runTest {
    for (discard in listOf(false, true)) {
      seed()
      val auth = FakeAuthRepository { AuthUser(it) }
      auth.signInWithGoogle("sam")
      val local =
          FakeLocalSessionRepository().apply {
            if (discard) synchronizeAction = { error("Synchronization failed") }
          }
      val signOut = SignOut(auth, local, backgroundScope, reminders = FakeReminderCleanup())
      signOut.initialize(FakeCleanupJournal())
      signOut.begin {}
      runCurrent()
      if (discard) {
        assertEquals(SignOutState.NEEDS_DISCARD_CONFIRMATION, signOut.state.value)
        assertTrue(preferences.contains("sam"))
        signOut.discard {}
        runCurrent()
      }
      assertEquals(SignOutState.COMPLETE, signOut.state.value)
      assertFalse(preferences.contains("sam"))
      assertTrue(opened.observe("sam").first().isEmpty())
      assertEquals(mapOf("patient" to at), opened.observe("sam-other").first())
      // Recreating the preference adapter cannot recover the signed-out account's patient IDs.
      val restarted = SeenPrescriptionsPreferences(preferences)
      assertTrue(restarted.observe("sam").first().isEmpty())
      assertEquals(setOf("patient/rx"), restarted.observe("sam-other").first())
      assertTrue(cleared.observe("sam").first().isEmpty())
      assertEquals(setOf(ClearedNotifications.key(news)), cleared.observe("sam-other").first())
    }
  }

  @Test
  fun cancellingSignOutPreservesBothCaches() = runTest {
    val auth = FakeAuthRepository { AuthUser(it) }
    auth.signInWithGoogle("sam")
    val local = FakeLocalSessionRepository().apply { synchronizeAction = { error("Offline") } }
    val signOut = SignOut(auth, local, backgroundScope, reminders = FakeReminderCleanup())
    signOut.initialize(FakeCleanupJournal())
    signOut.begin {}
    runCurrent()
    signOut.staySignedIn()
    assertEquals(SignOutState.IDLE, signOut.state.value)
    assertEquals(mapOf("patient" to at), opened.observe("sam").first())
    assertEquals(setOf("patient/rx"), SeenPrescriptionsProvider.store.observe("sam").first())
    assertEquals(setOf(ClearedNotifications.key(news)), cleared.observe("sam").first())
  }

  @Test
  fun failedDiskRemovalBlocksCompletion_andRetryUsesTheDurableOwnerAfterAuthIsGone() = runTest {
    var refuseCommit = true
    val refusing =
        object : SharedPreferences by preferences {
          override fun edit(): SharedPreferences.Editor {
            val editor = preferences.edit()
            return object : SharedPreferences.Editor by editor {
              override fun commit(): Boolean = if (refuseCommit) false else editor.commit()
            }
          }
        }
    SeenPrescriptionsProvider.store = SeenPrescriptionsPreferences(refusing)
    val auth = FakeAuthRepository { AuthUser(it) }
    auth.signInWithGoogle("sam")
    val local = FakeLocalSessionRepository()
    val journal = FakeCleanupJournal()
    val first = SignOut(auth, local, backgroundScope, reminders = FakeReminderCleanup())
    first.initialize(journal)
    first.begin {}
    runCurrent()
    assertEquals(SignOutState.FAILED, first.state.value)
    assertNull(auth.currentUser)
    assertTrue(journal.pending)
    assertEquals("sam", journal.ownerUid)
    assertFalse(local.calls.contains("reopen"))
    assertTrue(preferences.contains("sam"))
    refuseCommit = false
    val restarted = SignOut(auth, local, backgroundScope, reminders = FakeReminderCleanup())
    restarted.initialize(journal)
    restarted.retry {}
    runCurrent()
    assertEquals(SignOutState.COMPLETE, restarted.state.value)
    assertFalse(journal.pending)
    assertFalse(preferences.contains("sam"))
    assertTrue(preferences.contains("sam-other"))
  }

  @Test
  fun ownerlessInterruptedCleanupForgetsEveryLocalOwner() = runTest {
    val signOut =
        SignOut(
            FakeAuthRepository(),
            FakeLocalSessionRepository(),
            backgroundScope,
            reminders = FakeReminderCleanup(),
        )
    signOut.initialize(FakeCleanupJournal(pending = true))
    signOut.retry {}
    runCurrent()
    assertEquals(SignOutState.COMPLETE, signOut.state.value)
    assertTrue(preferences.all.isEmpty())
    assertTrue(opened.observe("sam").first().isEmpty())
    assertTrue(opened.observe("sam-other").first().isEmpty())
    assertTrue(cleared.observe("sam").first().isEmpty())
    assertTrue(cleared.observe("sam-other").first().isEmpty())
  }

  @Test
  fun fallbackMemoryStoreAlsoForgetsTheOwnerDuringSignOut() = runTest {
    val seen = SeenPrescriptionsInMemory()
    SeenPrescriptionsProvider.store = seen
    for (owner in listOf("sam", "sam-other")) seen.markSeen(owner, "patient", "rx")
    val auth = FakeAuthRepository { AuthUser(it) }
    auth.signInWithGoogle("sam")
    val signOut =
        SignOut(
            auth,
            FakeLocalSessionRepository(),
            backgroundScope,
            reminders = FakeReminderCleanup(),
        )
    signOut.initialize(FakeCleanupJournal())
    signOut.begin {}
    runCurrent()
    assertEquals(SignOutState.COMPLETE, signOut.state.value)
    assertTrue(seen.observe("sam").first().isEmpty())
    assertEquals(setOf("patient/rx"), seen.observe("sam-other").first())
  }
}
