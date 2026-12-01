// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.notification

import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.FakeNotificationRepository
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.notification.NotificationRepository
import com.github.se.oncompanion.model.notification.NotificationRepositoryProvider
import java.io.IOException
import java.time.Instant
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Tests of [NotifyThePatient]. */
class NotifyThePatientTest {
  private val sentAt = Instant.parse("2026-10-05T12:00:00Z")
  private val notifications = FakeNotificationRepository(clock = { sentAt })
  private val notifyThePatient = NotifyThePatient(notifications)

  @Test
  fun eachKind_isSentToThePatient_signedByTheCaregiver() = runTest {
    for (kind in NotificationKind.entries) {
      notifyThePatient("patient", kind, "item-${kind.name}", "sam-uid", "Sam")

      val sent = notifications.notificationsOf("patient").single { it.kind == kind }
      assertEquals("item-${kind.name}", sent.itemId)
      assertEquals("sam-uid", sent.actorUid)
      assertEquals("Sam", sent.actorFirstName)
      assertFalse(sent.seen)
    }
    assertTrue(notifications.notificationsOf("sam-uid").isEmpty())
  }

  @Test
  fun aNotificationThatCantBeWritten_isOnlyLogged() = runTest {
    notifications.notifyError = IOException("disk full")

    notifyThePatient("patient", NotificationKind.SYMPTOM_LOGGED, "entry-1", "sam-uid", "Sam")

    assertEquals(1, notifications.notifyCalls)
    assertTrue(notifications.notificationsOf("patient").isEmpty())
  }

  @Test
  fun aCancellation_isNotSwallowed() = runTest {
    // e.g. the form is closed while it saves
    val cancelled = CancellationException("closed")
    notifications.notifyError = cancelled

    try {
      notifyThePatient("patient", NotificationKind.SYMPTOM_LOGGED, "entry-1", "sam-uid", "Sam")
      fail("The cancellation was swallowed")
    } catch (e: CancellationException) {
      assertSame(cancelled, e)
    }
  }

  @Test
  fun closingTheScreenWhileItIsWritten_stillSendsIt_thenStops() = runTest {
    // The write takes a moment: the caregiver closes the form meanwhile
    val writing = CompletableDeferred<Unit>()
    val slow =
        object : NotificationRepository by notifications {
          override suspend fun notify(recipientUid: String, notification: CircleNotification) {
            writing.await()
            notifications.notify(recipientUid, notification)
          }
        }
    val form = launch {
      NotifyThePatient(slow)(
          "patient",
          NotificationKind.SYMPTOM_LOGGED,
          "entry-1",
          "sam-uid",
          "Sam",
      )
    }
    runCurrent()

    form.cancel()
    writing.complete(Unit)
    form.join()

    assertEquals("entry-1", notifications.notificationsOf("patient").single().itemId)
    assertTrue(form.isCancelled)
  }

  @Test
  fun byDefault_writesThroughTheAppsNotifications() = runTest {
    val original = NotificationRepositoryProvider.repository
    try {
      NotificationRepositoryProvider.repository = notifications

      NotifyThePatient()("patient", NotificationKind.APPOINTMENT_ADDED, "appt-1", "sam-uid", "Sam")

      assertEquals(1, notifications.notificationsOf("patient").size)
    } finally {
      NotificationRepositoryProvider.repository = original
    }
  }
}
