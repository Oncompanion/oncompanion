// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.medication

import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import com.github.se.oncompanion.model.session.SessionAccess
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * The prescriptions a caregiver added whose acceptance by the patient they closed, so "Accepted by
 * Anne" no longer shows. Kept on the phone only: it works offline and the patient's prescriptions
 * stay theirs to write.
 */
interface SeenPrescriptions {

  /** Emits the prescriptions [caregiverUid] closed, as [key]s, now and every time they change. */
  fun observe(caregiverUid: String): Flow<Set<String>>

  /** [caregiverUid] closed the acceptance of prescription [id] of [patientUid]. */
  fun markSeen(caregiverUid: String, patientUid: String, id: String)

  /** Forgets [caregiverUid]'s local records, or all owners during ownerless sign-out recovery. */
  fun clear(caregiverUid: String?)

  companion object {
    /** How a prescription is named in [observe]: its ID with its patient's, as IDs are per user. */
    fun key(patientUid: String, id: String) = "$patientUid/$id"
  }
}

/**
 * [SeenPrescriptions] in the phone's [preferences]. Each account has its own entry, so the next
 * account to sign in sees none of it; it only holds record IDs, which identify nothing outside the
 * app. The session gate stops observations and writes before sign-out removes the account's entry.
 *
 * @property preferences private device storage, cleared synchronously during sign-out
 */
class SeenPrescriptionsPreferences(private val preferences: SharedPreferences) : SeenPrescriptions {

  // Changes since the app started, so every screen reading it sees a new one at once
  private val changes = MutableStateFlow(0)

  override fun observe(caregiverUid: String): Flow<Set<String>> = SessionAccess.snapshots {
    changes.collect { trySend(preferences.getStringSet(caregiverUid, null).orEmpty().toSet()) }
  }

  override fun markSeen(caregiverUid: String, patientUid: String, id: String) {
    try {
      SessionAccess.immediate {
        val seen = preferences.getStringSet(caregiverUid, null).orEmpty()
        preferences.edit {
          putStringSet(caregiverUid, seen + SeenPrescriptions.key(patientUid, id))
        }
        changes.update { it + 1 }
      }
    } catch (e: IllegalStateException) {
      // A dismissal from the closing screen must not recreate records after cleanup.
      Log.w("SeenPrescriptions", "Not marked while signing out: ${e.javaClass.simpleName}")
    }
  }

  // The gate is closed here; successful cleanup must reach disk before another session can open.
  override fun clear(caregiverUid: String?) {
    val edit = preferences.edit()
    if (caregiverUid == null) edit.clear() else edit.remove(caregiverUid)
    check(edit.commit()) { "Seen prescription cleanup failed" }
    changes.update { it + 1 }
  }
}

/**
 * [SeenPrescriptions] in memory, until [MainActivity][com.github.se.oncompanion.MainActivity]
 * installs the phone's preferences. Tests use it as it is.
 */
class SeenPrescriptionsInMemory : SeenPrescriptions {
  private val seen = MutableStateFlow<Map<String, Set<String>>>(emptyMap())

  override fun observe(caregiverUid: String): Flow<Set<String>> = seen.map {
    it[caregiverUid].orEmpty()
  }

  override fun clear(caregiverUid: String?) {
    seen.update { if (caregiverUid == null) emptyMap() else it - caregiverUid }
  }

  override fun markSeen(caregiverUid: String, patientUid: String, id: String) {
    seen.update {
      it + (caregiverUid to it[caregiverUid].orEmpty() + SeenPrescriptions.key(patientUid, id))
    }
  }
}

/** Holds the app's [SeenPrescriptions]; MainActivity installs the phone's. */
object SeenPrescriptionsProvider {
  /** The store the app uses; tests replace it with their own. */
  @Volatile var store: SeenPrescriptions = SeenPrescriptionsInMemory()
}
