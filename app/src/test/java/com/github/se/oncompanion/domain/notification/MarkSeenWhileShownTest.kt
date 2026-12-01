// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.notification

import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.FakeNotificationRepository
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.notification.NotificationRepository
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/** Tests of [markSeenWhileShown]. */
@OptIn(ExperimentalCoroutinesApi::class)
class MarkSeenWhileShownTest {

  private val now = Instant.parse("2026-10-03T07:30:00Z")
  private val fake = FakeNotificationRepository { now }

  private fun added(itemId: String) =
      CircleNotification(
          kind = NotificationKind.PRESCRIPTION_ADDED,
          itemId = itemId,
          actorUid = "marc",
          actorFirstName = "Marc",
          createdAt = now.minusSeconds(60),
      )

  private fun idOf(itemId: String) = added(itemId).id

  /** Which of [uid]'s notifications are seen, by item. */
  private fun seenOf(uid: String) = fake.notificationsOf(uid).associate { it.itemId to it.seen }

  @Test
  fun marksTheShownOnesSeen_andLeavesTheOthersUnseen() = runTest {
    fake.deliver("alex", added("p1"))
    fake.deliver("alex", added("p2"))
    val shown = MutableStateFlow<UnseenOnScreen?>(UnseenOnScreen("alex", setOf(idOf("p1"))))

    val job = backgroundScope.launch { fake.markSeenWhileShown(shown) }
    runCurrent()

    // p2 isn't on the screen: the person hasn't seen it
    assertEquals(mapOf("p1" to true, "p2" to false), seenOf("alex"))
    job.cancel()
  }

  @Test
  fun oneShownLater_isMarkedToo_untilItStops() = runTest {
    fake.deliver("alex", added("p1"))
    fake.deliver("alex", added("p2"))
    fake.deliver("alex", added("p3"))
    val shown = MutableStateFlow<UnseenOnScreen?>(UnseenOnScreen("alex", setOf(idOf("p1"))))
    val job = backgroundScope.launch { fake.markSeenWhileShown(shown) }
    runCurrent()

    // p2 arrives while the screen is open
    shown.value = UnseenOnScreen("alex", setOf(idOf("p2")))
    runCurrent()
    assertEquals(true, seenOf("alex")["p2"])

    // The screen is gone: what shows next isn't seen
    job.cancel()
    shown.value = UnseenOnScreen("alex", setOf(idOf("p3")))
    runCurrent()
    assertEquals(false, seenOf("alex")["p3"])
  }

  @Test
  fun nothingOnScreen_marksNothing() = runTest {
    fake.deliver("alex", added("p1"))
    var calls = 0
    val counting =
        object : NotificationRepository by fake {
          override suspend fun markSeen(uid: String, ids: Collection<String>) {
            calls++
            fake.markSeen(uid, ids)
          }
        }
    val shown = MutableStateFlow<UnseenOnScreen?>(null)
    val job = backgroundScope.launch { counting.markSeenWhileShown(shown) }
    runCurrent()

    // Loading or an error shows nothing; a screen with nothing unseen has nothing to mark
    shown.value = UnseenOnScreen("alex", emptySet())
    runCurrent()

    assertEquals(0, calls)
    assertEquals(false, seenOf("alex")["p1"])
    job.cancel()
  }

  @Test
  fun eachAccountsOnes_areMarkedForThatAccount() = runTest {
    fake.deliver("alex", added("p1"))
    fake.deliver("sam", added("p1"))
    val shown = MutableStateFlow<UnseenOnScreen?>(UnseenOnScreen("sam", setOf(idOf("p1"))))

    val job = backgroundScope.launch { fake.markSeenWhileShown(shown) }
    runCurrent()

    // The same ID in another account stays unseen
    assertEquals(true, seenOf("sam")["p1"])
    assertEquals(false, seenOf("alex")["p1"])
    job.cancel()
  }

  @Test
  fun aRefusedWrite_isIgnored_andTheNextOnesAreStillMarked() = runTest {
    fake.deliver("alex", added("p1"))
    fake.deliver("alex", added("p2"))
    val failing =
        object : NotificationRepository by fake {
          override suspend fun markSeen(uid: String, ids: Collection<String>) {
            if (idOf("p1") in ids) throw IOException("refused")
            fake.markSeen(uid, ids)
          }
        }
    val shown = MutableStateFlow<UnseenOnScreen?>(UnseenOnScreen("alex", setOf(idOf("p1"))))
    val job = backgroundScope.launch { failing.markSeenWhileShown(shown) }
    runCurrent()

    shown.value = UnseenOnScreen("alex", setOf(idOf("p2")))
    runCurrent()

    // p1 stays unseen: the dot shows a little longer, never something unseen as seen
    assertEquals(mapOf("p1" to false, "p2" to true), seenOf("alex"))
    job.cancel()
  }

  @Test
  fun whatIsOnScreenFailing_endsQuietly() = runTest {
    // e.g. the notifications can't be read
    val shown = flow<UnseenOnScreen?> { throw IOException("refused") }

    // Returns instead of throwing, so the screen's scope carries on
    fake.markSeenWhileShown(shown)
  }
}
