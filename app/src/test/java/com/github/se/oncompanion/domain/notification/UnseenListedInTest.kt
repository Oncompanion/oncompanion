// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.notification

import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.FakeNotificationRepository
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Tests of [unseenListedIn]. */
class UnseenListedInTest {
  private val now = Instant.parse("2026-10-03T07:30:00Z")
  private val notifications = FakeNotificationRepository { now }
  private val auth = FakeAuthRepository(onSignIn = { AuthUser(uid = "alex") })

  private fun news(kind: NotificationKind, itemId: String, seen: Boolean = false) =
      CircleNotification(
          kind = kind,
          itemId = itemId,
          actorUid = "sophie",
          actorFirstName = "Sophie",
          createdAt = now.minusSeconds(60),
          seen = seen,
      )

  @Test
  fun onlyTheSectionsUnseenNews_aboutAnItemListed() = runTest {
    auth.signInWithGoogle("token")
    val listedNew = news(NotificationKind.APPOINTMENT_ADDED, "blood-test")
    for (other in
        listOf(
            listedNew,
            // Not listed (not on the phone yet)
            news(NotificationKind.APPOINTMENT_ADDED, "scan"),
            // Already seen
            news(NotificationKind.APPOINTMENT_ADDED, "check-up", seen = true),
            // Another section's item with the same ID as a listed appointment
            news(NotificationKind.SYMPTOM_LOGGED, "blood-test"),
        )) {
      notifications.deliver("alex", other)
    }

    val unseen =
        notifications
            .unseenListedIn(
                CarePermission.PLANNING,
                auth,
                MutableStateFlow(setOf("blood-test", "check-up")),
            )
            .first()

    assertEquals(UnseenOnScreen("alex", setOf(listedNew.id)), unseen)
  }

  @Test
  fun signedOut_showsNone() = runTest {
    assertNull(
        notifications
            .unseenListedIn(CarePermission.PLANNING, auth, MutableStateFlow(setOf("blood-test")))
            .first()
    )
  }

  @Test
  fun followsTheListAndTheAccount() = runTest {
    auth.signInWithGoogle("token")
    notifications.deliver("alex", news(NotificationKind.APPOINTMENT_ADDED, "blood-test"))
    notifications.deliver("sam", news(NotificationKind.APPOINTMENT_ADDED, "scan"))
    val listed = MutableStateFlow(emptySet<String>())
    val unseen = notifications.unseenListedIn(CarePermission.PLANNING, auth, listed)

    assertEquals(UnseenOnScreen("alex", emptySet()), unseen.first())
    listed.value = setOf("blood-test", "scan")
    assertEquals(setOf("APPOINTMENT_ADDED_blood-test"), unseen.first()?.ids)

    auth.signOut()
    auth.onSignIn = { AuthUser(uid = "sam") }
    auth.signInWithGoogle("token")
    assertEquals(UnseenOnScreen("sam", setOf("APPOINTMENT_ADDED_scan")), unseen.first())
  }
}
