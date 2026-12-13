// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.session

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.gms.tasks.TaskCompletionSource
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests of [SyncStatusFirestore], with each wait for the server's answer completed by hand: which
 * answers end the [SyncState.PENDING] state, and which come too late to count.
 */
@RunWith(AndroidJUnit4::class)
class SyncStatusFirestoreTest {
  private val waits = mutableListOf<TaskCompletionSource<Void>>()
  private val status = SyncStatusFirestore {
    TaskCompletionSource<Void>().also { waits += it }.task
  }

  private fun answer(wait: TaskCompletionSource<Void>, failed: Boolean = false) {
    if (failed) wait.setException(IllegalStateException("Firestore was shut down"))
    else wait.setResult(null)
  }

  @Test
  fun aWaitingChangeIsPendingUntilTheServerAnswers_evenWhenTheWaitFails() {
    for (failed in listOf(false, true)) {
      status.refresh()
      assertEquals(SyncState.PENDING, status.state.value)
      answer(waits.last(), failed)
      assertEquals("failed=$failed", SyncState.SYNCED, status.state.value)
    }
  }

  @Test
  fun anEarlierAnswerDoesntEndALaterWait() {
    status.refresh()
    status.refresh()
    answer(waits[0])
    assertEquals(SyncState.PENDING, status.state.value)
    answer(waits[1])
    assertEquals(SyncState.SYNCED, status.state.value)
  }

  @Test
  fun resetForgetsTheEndedSession_whoseLateAnswerIsIgnored() {
    status.refresh()
    status.reset()
    assertEquals(SyncState.SYNCED, status.state.value)
    // The next account's change is still waiting when the old session's wait fails
    status.refresh()
    answer(waits[0], failed = true)
    assertEquals(SyncState.PENDING, status.state.value)
  }

  @Test
  fun anAnswerAlreadyThereLeavesItSynced() {
    val answered = SyncStatusFirestore {
      TaskCompletionSource<Void>().apply { setResult(null) }.task
    }
    answered.refresh()
    assertEquals(SyncState.SYNCED, answered.state.value)
  }

  @Test
  fun withoutFirestoreTheStatusStaysAsItIs() {
    val closed = SyncStatusFirestore { throw IllegalStateException("Sign-out is in progress") }
    closed.refresh()
    assertEquals(SyncState.SYNCED, closed.state.value)
  }

  @Test
  fun theAppsStatusDoesntFailWhereFirebaseIsntStarted() {
    // Robolectric doesn't start Firebase, as in every unit test that reaches SessionAccess
    val appStatus = SyncStatusFirestore()
    appStatus.refresh()
    assertEquals(SyncState.SYNCED, appStatus.state.value)
  }
}
