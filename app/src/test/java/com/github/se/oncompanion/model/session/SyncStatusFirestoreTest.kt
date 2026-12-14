// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.session

import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.gms.tasks.TaskCompletionSource
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/**
 * Tests of [SyncStatusFirestore], with each wait for the server's answer completed by hand: which
 * answers end the [SyncState.PENDING] state, and which come too late to count.
 */
@RunWith(AndroidJUnit4::class)
class SyncStatusFirestoreTest {
  /** How a wait for the server ends. */
  private enum class Answer {
    ACKNOWLEDGED,
    FAILED,
    CANCELLED,
  }

  private class Wait {
    val cancellation = CancellationTokenSource()
    val source = TaskCompletionSource<Void>(cancellation.token)
  }

  private val waits = mutableListOf<Wait>()
  private val status = SyncStatusFirestore { Wait().also { waits += it }.source.task }

  private fun answer(wait: Wait, answer: Answer = Answer.ACKNOWLEDGED) {
    when (answer) {
      Answer.ACKNOWLEDGED -> wait.source.setResult(null)
      Answer.FAILED -> wait.source.setException(IllegalStateException("Firestore was shut down"))
      Answer.CANCELLED -> {
        wait.cancellation.cancel()
        // The task learns of its cancellation on the main thread
        shadowOf(Looper.getMainLooper()).idle()
      }
    }
  }

  @Test
  fun aWaitingChangeIsPendingUntilTheServerAcknowledgesIt() {
    status.refresh()
    assertEquals(SyncState.PENDING, status.state.value)
    answer(waits.last())
    assertEquals(SyncState.SYNCED, status.state.value)
  }

  @Test
  fun aFailedOrCancelledWaitStaysPending_andChecksAgain() {
    for (failure in listOf(Answer.FAILED, Answer.CANCELLED)) {
      status.refresh()
      val waitsBefore = waits.size
      answer(waits.last(), failure)
      assertEquals("$failure", SyncState.PENDING, status.state.value)
      assertEquals("$failure starts a new wait", waitsBefore + 1, waits.size)
      answer(waits.last())
      assertEquals("$failure", SyncState.SYNCED, status.state.value)
    }
  }

  @Test
  fun aSecondFailureStaysPendingUntilTheNextChange_withoutRetryingInALoop() {
    status.refresh()
    answer(waits[0], Answer.FAILED)
    answer(waits[1], Answer.FAILED)
    assertEquals(SyncState.PENDING, status.state.value)
    assertEquals(2, waits.size)
    status.refresh()
    answer(waits[2])
    assertEquals(SyncState.SYNCED, status.state.value)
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
    for (late in Answer.entries) {
      val first = waits.size
      status.refresh()
      status.reset()
      assertEquals("$late", SyncState.SYNCED, status.state.value)
      // The next account's change is still waiting when the old session's wait ends
      status.refresh()
      answer(waits[first], late)
      assertEquals("$late", SyncState.PENDING, status.state.value)
      assertEquals("$late starts no wait for the ended session", first + 2, waits.size)
      answer(waits.last())
      assertEquals("$late", SyncState.SYNCED, status.state.value)
    }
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
