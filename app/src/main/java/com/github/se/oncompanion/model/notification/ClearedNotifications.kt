// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.notification

import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import com.github.se.oncompanion.model.session.SessionAccess
import java.time.Clock
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * The "Your circle" notifications the patient cleared from the sheet. Kept on the phone only:
 * clearing works offline and leaves the notifications in the database, where the patient's other
 * phones still show them.
 *
 * A notification is named by its ID and when it was sent ([key]): sent again for the same item, it
 * keeps its ID with a new time, so news that comes after a clear still shows.
 */
interface ClearedNotifications {

  /** Emits the notifications [uid] cleared, as [key]s, now and every time they change. */
  fun observe(uid: String): Flow<Set<String>>

  /** [uid] cleared [notifications] from the sheet. */
  fun clear(uid: String, notifications: Collection<CircleNotification>)

  /** Forgets [uid]'s cleared notifications, or every account's during sign-out recovery. */
  fun forget(uid: String?)

  companion object {
    /** How a notification is named in [observe]: its ID and when it was sent. */
    fun key(notification: CircleNotification) =
        "${notification.id}$SEPARATOR${notification.createdAt.toEpochMilli()}"

    /** When the notification named [key] was sent, or `null` for a key that isn't one. */
    internal fun sentAt(key: String): Instant? =
        key.substringAfterLast(SEPARATOR, "").toLongOrNull()?.let(Instant::ofEpochMilli)

    private const val SEPARATOR = "@"
  }
}

/**
 * [ClearedNotifications] in the phone's [preferences]. Each account has its own entry, so the next
 * account to sign in sees none of it; it only holds notification IDs and times, which identify
 * nothing outside the app. A notification older than [CircleNotification.KEPT_FOR] no longer shows,
 * so each clear also drops those, and the entry stays small. The session gate stops reads and
 * writes before sign-out removes the account's entry.
 *
 * @property preferences private device storage, cleared synchronously during sign-out
 * @property clock the current time, from which a cleared notification is too old to keep
 */
class ClearedNotificationsPreferences(
    private val preferences: SharedPreferences,
    private val clock: Clock = Clock.systemUTC(),
) : ClearedNotifications {

  // Changes since the app started, so every screen reading it sees a new one at once
  private val changes = MutableStateFlow(0)

  override fun observe(uid: String): Flow<Set<String>> = SessionAccess.snapshots {
    // Never completes: sign-out cancels it with the session's other listeners
    changes.collect { send(preferences.getStringSet(uid, null).orEmpty().toSet()) }
  }

  override fun clear(uid: String, notifications: Collection<CircleNotification>) {
    try {
      SessionAccess.immediate {
        val since = clock.instant().minus(CircleNotification.KEPT_FOR)
        val kept =
            preferences.getStringSet(uid, null).orEmpty().filter {
              ClearedNotifications.sentAt(it)?.isAfter(since) == true
            }
        preferences.edit {
          putStringSet(uid, (kept + notifications.map(ClearedNotifications::key)).toSet())
        }
        changes.update { it + 1 }
      }
    } catch (e: IllegalStateException) {
      // A clear from the closing sheet must not recreate the entry after sign-out removed it
      Log.w(TAG, "Not cleared while signing out: ${e.javaClass.simpleName}")
    }
  }

  // The gate is closed here; the removal must reach disk before another session can open
  override fun forget(uid: String?) {
    val edit = preferences.edit()
    if (uid == null) edit.clear() else edit.remove(uid)
    check(edit.commit()) { "Cleared notifications cleanup failed" }
  }

  private companion object {
    const val TAG = "ClearedNotifications"
  }
}

/**
 * [ClearedNotifications] in memory, until [MainActivity][com.github.se.oncompanion.MainActivity]
 * installs the phone's preferences. Tests use it as it is.
 */
class ClearedNotificationsInMemory : ClearedNotifications {
  private val cleared = MutableStateFlow<Map<String, Set<String>>>(emptyMap())

  override fun observe(uid: String): Flow<Set<String>> = cleared.map { it[uid].orEmpty() }

  override fun clear(uid: String, notifications: Collection<CircleNotification>) {
    cleared.update {
      it + (uid to it[uid].orEmpty() + notifications.map(ClearedNotifications::key))
    }
  }

  override fun forget(uid: String?) {
    cleared.update { if (uid == null) emptyMap() else it - uid }
  }
}

/** Holds the app's [ClearedNotifications]; MainActivity installs the phone's. */
object ClearedNotificationsProvider {
  /** The store the app uses; tests replace it with their own. */
  @Volatile var store: ClearedNotifications = ClearedNotificationsInMemory()
}
