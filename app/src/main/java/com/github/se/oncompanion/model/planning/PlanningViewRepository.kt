// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.planning

import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import com.github.se.oncompanion.model.session.SessionAccess

/**
 * The Planning view each account used last (List, three days, week, month), so Planning opens on it
 * at the next launch. Kept on the phone only: it works offline and changes nothing in the patient's
 * records. A view is stored by its name, so a name the app doesn't know (a view removed, or one
 * from a newer version) is left to the screen to replace.
 */
interface PlanningViewRepository {

  /** The name of the view [uid] used last, or `null` when there is none or it can't be read. */
  fun lastView(uid: String): String?

  /** [uid] now uses the view named [view]. */
  fun save(uid: String, view: String)

  /**
   * Forgets every account's view, at sign-out, so the next session opens on the List. A view it
   * can't forget (the phone refused the write) only opens again at that account's next launch: it
   * holds no personal data, so it never stops the sign-out.
   */
  fun clear()
}

/**
 * [PlanningViewRepository] in the phone's [preferences], one entry per account. Reads and writes go
 * through [SessionAccess], so nothing is read or saved while signing out; sign-out then clears it.
 */
class PlanningViewRepositoryPreferences(private val preferences: SharedPreferences) :
    PlanningViewRepository {

  override fun lastView(uid: String): String? =
      try {
        SessionAccess.immediate { preferences.getString(uid, null) }
      } catch (e: IllegalStateException) {
        // Signing out, or a sign-out to finish: Planning opens on the List
        Log.w(TAG, "View not read while signing out: ${e.javaClass.simpleName}")
        null
      }

  override fun save(uid: String, view: String) {
    try {
      SessionAccess.immediate { preferences.edit { putString(uid, view) } }
    } catch (e: IllegalStateException) {
      // Signing out: the account's view is about to be cleared anyway
      Log.w(TAG, "View not saved while signing out: ${e.javaClass.simpleName}")
    }
  }

  // Not through SessionAccess: sign-out calls it once its gate is already closed. Written to disk
  // before it returns, so the app killed right after sign-out can't keep it
  override fun clear() {
    preferences.edit(commit = true) { clear() }
  }

  private companion object {
    const val TAG = "PlanningViewRepository"
  }
}

/**
 * [PlanningViewRepository] that keeps nothing, until
 * [MainActivity][com.github.se.oncompanion.MainActivity] installs the phone's preferences. Tests
 * keep it, so the view one test picks never opens another test's Planning.
 */
object PlanningViewNotKept : PlanningViewRepository {
  override fun lastView(uid: String): String? = null

  override fun save(uid: String, view: String) = Unit

  override fun clear() = Unit
}

/** Holds the app's [PlanningViewRepository]; MainActivity installs the phone's. */
object PlanningViewRepositoryProvider {
  /** The repository the app uses; tests replace it with their own. */
  @Volatile var repository: PlanningViewRepository = PlanningViewNotKept
}
