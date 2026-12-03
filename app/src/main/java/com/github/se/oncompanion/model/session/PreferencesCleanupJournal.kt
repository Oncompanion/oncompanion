// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.model.session

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.github.se.oncompanion.domain.auth.CleanupJournal

/** Synchronous durable recovery flag, written before authentication or cache destruction. */
class PreferencesCleanupJournal(private val preferences: SharedPreferences) : CleanupJournal {
  override val pending: Boolean
    get() = preferences.getBoolean("cleanup_pending", false)

  override val ownerUid: String?
    get() = preferences.getString("cleanup_owner", null)

  override fun markPending(ownerUid: String?) {
    preferences.edit {
      putString("cleanup_owner", ownerUid)
      putBoolean("cleanup_pending", true)
      check(commit()) { "Could not persist cleanup owner" }
    }
  }

  override fun setPending(pending: Boolean) {
    preferences.edit {
      putBoolean("cleanup_pending", pending)
      if (!pending) remove("cleanup_owner")
      // KTX returns Unit: check the synchronous commit here before its final no-op apply.
      check(commit()) { "Could not persist the local cleanup state" }
    }
  }

  companion object {
    private const val PREFERENCES_NAME = "session_cleanup"

    /** Opens the same durable sign-out journal for Activities, receivers and background jobs. */
    fun from(context: Context): PreferencesCleanupJournal =
        PreferencesCleanupJournal(
            context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
        )
  }
}
