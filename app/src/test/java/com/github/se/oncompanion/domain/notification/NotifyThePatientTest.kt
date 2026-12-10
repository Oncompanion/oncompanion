// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.notification

import android.util.Log
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.FakeNotificationRepository
import com.github.se.oncompanion.model.notification.NotificationAction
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog

/** Tests of [NotifyThePatient]. */
@RunWith(RobolectricTestRunner::class)
class NotifyThePatientTest {
  private val sentAt = Instant.parse("2026-10-05T12:00:00Z")
  private val notifications = FakeNotificationRepository(clock = { sentAt })
  private val notifyThePatient = NotifyThePatient(notifications)

  @Test
  fun eachKind_isSentToThePatient_signedByTheCaregiver() = runTest {
    // A deletion needs its item's title and date, which this doesn't send
    val kinds = NotificationKind.entries.filter { it.action != NotificationAction.DELETED }
    for (kind in kinds) {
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
  fun aNotificationThatCantBeWritten_logsOnlyTheFailuresType() = runTest {
    ShadowLog.clear()
    // The message can hold the document path, which names the patient
    notifications.notifyError = IllegalStateException("users/alice-uid/notifications denied")

    notifyThePatient("alice-uid", NotificationKind.SYMPTOM_LOGGED, "entry-1", "sam-uid", "Sam")

    val warning = ShadowLog.getLogsForTag("NotifyThePatient").single()
    assertEquals(Log.WARN, warning.type)
    assertTrue(warning.msg.contains("IllegalStateException"))
    assertFalse(warning.msg.contains("alice-uid"))
    assertFalse(warning.msg.contains("Sam"))
    // Logging the exception itself would print its message too
    assertNull(warning.throwable)
  }

  @Test
  fun saveThenNotify_notifiesAboutTheSavedItem_andReturnsItsId() = runTest {
    val saved = mutableListOf<String>()

    val id =
        notifyThePatient.saveThenNotify(
            "patient",
            NotificationKind.SYMPTOM_LOGGED,
            "sam-uid",
            "Sam",
        ) {
          saved += "entry-1"
          "entry-1"
        }

    assertEquals("entry-1", id)
    assertEquals(listOf("entry-1"), saved)
    assertEquals("entry-1", notifications.notificationsOf("patient").single().itemId)
  }

  @Test
  fun saveThenNotify_closingTheScreenWhileItSaves_stillNotifies_thenStops() = runTest {
    // The item is written, but the save takes a moment to return: the form is closed meanwhile
    val returning = CompletableDeferred<Unit>()
    val form = launch {
      notifyThePatient.saveThenNotify(
          "patient",
          NotificationKind.SYMPTOM_LOGGED,
          "sam-uid",
          "Sam",
      ) {
        returning.await()
        "entry-1"
      }
    }
    runCurrent()

    form.cancel()
    returning.complete(Unit)
    form.join()

    assertEquals("entry-1", notifications.notificationsOf("patient").single().itemId)
    assertTrue(form.isCancelled)
  }

  @Test
  fun saveThenNotify_aSaveThatFails_notifiesNobody() = runTest {
    val failure = IOException("disk full")

    val thrown = runCatching {
      notifyThePatient.saveThenNotify(
          "patient",
          NotificationKind.SYMPTOM_LOGGED,
          "sam-uid",
          "Sam",
      ) {
        throw failure
      }
    }

    assertSame(failure, thrown.exceptionOrNull())
    assertEquals(0, notifications.notifyCalls)
  }

  @Test
  fun saveThenNotify_aSaveThatSigningOutStops_notifiesNobody() = runTest {
    // Signing out cancels the save itself, not the form
    val signedOut = CancellationException("signed out")

    val thrown = runCatching {
      notifyThePatient.saveThenNotify(
          "patient",
          NotificationKind.SYMPTOM_LOGGED,
          "sam-uid",
          "Sam",
      ) {
        throw signedOut
      }
    }

    assertSame(signedOut, thrown.exceptionOrNull())
    assertEquals(0, notifications.notifyCalls)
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
