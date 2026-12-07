// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.symptom

import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import com.github.se.oncompanion.model.session.SessionAccess
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * The appointments whose symptoms summary card the patient dismissed on the Overview, so it doesn't
 * come back for them. Kept on the phone only: dismissing works offline and changes nothing in the
 * patient's records.
 */
interface DismissedSummaryCards {

  /** Emits the IDs of the appointments [uid] dismissed the card of, now and at each change. */
  fun observe(uid: String): Flow<Set<String>>

  /** [uid] dismissed the card of their appointment [appointmentId]. */
  fun dismiss(uid: String, appointmentId: String)
}

/**
 * [DismissedSummaryCards] in the phone's [preferences]. Each account has its own entry, so the next
 * account to sign in sees none of it; it only holds appointment IDs, which identify nothing outside
 * the app. Reads and writes go through [SessionAccess], so sign-out stops them; the entries stay,
 * for when the account signs in again.
 */
class DismissedSummaryCardsPreferences(private val preferences: SharedPreferences) :
    DismissedSummaryCards {

  // Changes since the app started, so every screen reading it sees a new one at once
  private val changes = MutableStateFlow(0)

  override fun observe(uid: String): Flow<Set<String>> = SessionAccess.snapshots {
    // Never completes: sign-out cancels it with the session's other listeners
    changes.collect { send(preferences.getStringSet(uid, null).orEmpty().toSet()) }
  }

  override fun dismiss(uid: String, appointmentId: String) {
    try {
      SessionAccess.immediate {
        val dismissed = preferences.getStringSet(uid, null).orEmpty()
        preferences.edit { putStringSet(uid, dismissed + appointmentId) }
        changes.update { it + 1 }
      }
    } catch (e: IllegalStateException) {
      // Signing out: the account's choices are no longer changed
      Log.w(TAG, "Not dismissed while signing out: ${e.javaClass.simpleName}")
    }
  }

  private companion object {
    const val TAG = "DismissedSummaryCards"
  }
}

/**
 * [DismissedSummaryCards] in memory, until [MainActivity][com.github.se.oncompanion.MainActivity]
 * installs the phone's preferences. Tests use it as it is.
 */
class DismissedSummaryCardsInMemory : DismissedSummaryCards {
  private val dismissed = MutableStateFlow<Map<String, Set<String>>>(emptyMap())

  override fun observe(uid: String): Flow<Set<String>> = dismissed.map { it[uid].orEmpty() }

  override fun dismiss(uid: String, appointmentId: String) {
    dismissed.update { it + (uid to it[uid].orEmpty() + appointmentId) }
  }
}

/** Holds the app's [DismissedSummaryCards]; MainActivity installs the phone's. */
object DismissedSummaryCardsProvider {
  /** The store the app uses; tests replace it with their own. */
  @Volatile var store: DismissedSummaryCards = DismissedSummaryCardsInMemory()
}
