// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.notification

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.session.SessionAccess
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** The phone's record of the "Your circle" notifications the patient cleared. */
@RunWith(AndroidJUnit4::class)
class ClearedNotificationsPreferencesTest {

  private val now = Instant.parse("2026-12-17T09:30:00Z")
  private val preferences =
      ApplicationProvider.getApplicationContext<Context>()
          .getSharedPreferences("cleared_notifications_test", Context.MODE_PRIVATE)
          .also { it.edit().clear().commit() }

  private fun store(at: Instant = now) =
      ClearedNotificationsPreferences(preferences, Clock.fixed(at, ZoneOffset.UTC))

  private fun added(itemId: String, sent: Instant = now.minusSeconds(60)) =
      CircleNotification(
          kind = NotificationKind.PRESCRIPTION_ADDED,
          itemId = itemId,
          actorUid = "marc",
          actorFirstName = "Marc",
          createdAt = sent,
      )

  @After
  fun reopenSession() {
    SessionAccess.reopen()
  }

  @Test
  fun clearedNotifications_areKeptPerAccount_andStayAfterTheAppRestarts(): Unit = runBlocking {
    store().clear("alex", listOf(added("p1"), added("p2")))
    store().clear("sam", listOf(added("p3")))

    val restarted = store()
    assertEquals(
        setOf(added("p1"), added("p2")).map(ClearedNotifications::key).toSet(),
        restarted.observe("alex").first(),
    )
    assertEquals(setOf(ClearedNotifications.key(added("p3"))), restarted.observe("sam").first())
    assertEquals(emptySet<String>(), restarted.observe("lea").first())
  }

  @Test
  fun aClear_reachesTheSheetAlreadyReadingIt(): Unit = runBlocking {
    val store = store()
    val seen = Channel<Set<String>>(Channel.UNLIMITED)
    val reading = launch { store.observe("alex").collect { seen.send(it) } }
    try {
      assertEquals(emptySet<String>(), withTimeout(5_000) { seen.receive() })
      store.clear("alex", listOf(added("p1")))
      assertEquals(
          setOf(ClearedNotifications.key(added("p1"))),
          withTimeout(5_000) { seen.receive() },
      )
    } finally {
      reading.cancel()
    }
  }

  @Test
  fun theSameItemSentAgain_isANewKey_soItsNewsStillShows() {
    val first = added("p1", sent = now.minusSeconds(600))
    val again = first.copy(createdAt = now.minusSeconds(60))

    assertEquals(first.id, again.id)
    assertFalse(ClearedNotifications.key(first) == ClearedNotifications.key(again))
    assertEquals(again.createdAt, ClearedNotifications.sentAt(ClearedNotifications.key(again)))
  }

  @Test
  fun aClear_dropsTheNotificationsTooOldToShow(): Unit = runBlocking {
    val old = added("old", sent = now.minus(CircleNotification.KEPT_FOR).minusSeconds(1))
    val recent = added("recent", sent = now.minus(CircleNotification.KEPT_FOR).plusSeconds(60))
    store().clear("alex", listOf(old, recent))
    // Not even read back: a record that isn't a notification's key is dropped too
    preferences
        .edit()
        .putStringSet("alex", preferences.getStringSet("alex", null)!! + "broken")
        .commit()

    store().clear("alex", listOf(added("p1")))

    assertEquals(
        setOf(recent, added("p1")).map(ClearedNotifications::key).toSet(),
        store().observe("alex").first(),
    )
  }

  @Test
  fun forget_removesOneAccount_orEveryAccountWithoutAnOwner(): Unit = runBlocking {
    store().clear("alex", listOf(added("p1")))
    store().clear("sam", listOf(added("p2")))

    store().forget("alex")
    assertFalse(preferences.contains("alex"))
    assertTrue(preferences.contains("sam"))

    store().forget(null)
    assertTrue(preferences.all.isEmpty())
  }

  @Test
  fun aForgetThatDoesntReachTheDisk_fails_soSignOutStaysBlocked() {
    store().clear("alex", listOf(added("p1")))
    val refusing =
        object : SharedPreferences by preferences {
          override fun edit(): SharedPreferences.Editor {
            val editor = preferences.edit()
            return object : SharedPreferences.Editor by editor {
              override fun commit() = false
            }
          }
        }

    val failure = runCatching { ClearedNotificationsPreferences(refusing).forget("alex") }

    assertTrue(failure.exceptionOrNull() is IllegalStateException)
  }

  @Test
  fun closingTheSession_stopsReads_andAClearArrivingLateRecreatesNothing(): Unit = runBlocking {
    val cleared = store()
    cleared.clear("alex", listOf(added("p1")))
    val old = cleared.observe("alex")
    assertEquals(1, old.first().size)

    SessionAccess.stopListeners()
    cleared.forget("alex")
    cleared.clear("alex", listOf(added("late")))

    assertFalse(preferences.contains("alex"))
    assertTrue(runCatching { old.first() }.exceptionOrNull() is IllegalStateException)
    SessionAccess.reopen()
    assertTrue(cleared.observe("alex").first().isEmpty())
  }

  @Test
  fun inMemory_keepsEachAccountsOwn_andForgetsThem() = runBlocking {
    val cleared = ClearedNotificationsInMemory()
    cleared.clear("alex", listOf(added("p1")))
    cleared.clear("sam", listOf(added("p2")))
    cleared.forget("alex")
    assertEquals(emptySet<String>(), cleared.observe("alex").first())
    assertEquals(setOf(ClearedNotifications.key(added("p2"))), cleared.observe("sam").first())
    cleared.forget(null)
    assertEquals(emptySet<String>(), cleared.observe("sam").first())
  }
}
