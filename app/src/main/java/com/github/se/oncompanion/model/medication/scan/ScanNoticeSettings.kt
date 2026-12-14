// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.model.medication.scan

import android.content.Context
import android.content.SharedPreferences
import com.github.se.oncompanion.domain.auth.SessionMemory
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.session.SessionAccess

/** The signed-in account's acknowledgment of the scan's limits, kept on this phone. */
interface ScanNoticeSettings {
  /** Whether this account already acknowledged the notice. Uncertain access shows it again. */
  val accepted: Boolean

  /** Saves acknowledgment, returning false if the account changed or storage refused it. */
  fun accept(): Boolean
}

/**
 * Acknowledgment in [preferences], bound to [uid] so an old screen can't accept for another
 * account. [auth] is checked inside the session gate; no network is needed.
 *
 * @property preferences the phone's private acknowledgment entries
 * @property uid the account that opened the scan, or null when authentication is unknown
 * @property auth current authentication, rechecked before local access
 */
class PreferencesScanNoticeSettings(
    private val preferences: SharedPreferences,
    private val uid: String?,
    private val auth: AuthRepository,
) : ScanNoticeSettings {
  override val accepted: Boolean
    get() = runCatching {
      SessionAccess.immediate {
        uid != null && auth.currentUser?.uid == uid && preferences.getBoolean(uid, false)
      }
    }
        .getOrDefault(false)

  override fun accept(): Boolean = runCatching {
    SessionAccess.immediate {
      uid != null &&
          auth.currentUser?.uid == uid &&
          preferences.edit().putBoolean(uid, true).commit()
    }
  }
      .getOrDefault(false)
}

/** Installs account-scoped scan notices and clears them synchronously during sign-out. */
object ScanNoticeSettingsProvider : SessionMemory {
  private lateinit var preferences: SharedPreferences

  /** Uses the app's private preferences from [context], without retaining an activity. */
  fun install(context: Context) {
    preferences = context.getSharedPreferences("scan_notice", Context.MODE_PRIVATE)
  }

  /** Binds the notice to [uid]; a missing account can never acknowledge it. */
  fun forAccount(uid: String?): ScanNoticeSettings =
      PreferencesScanNoticeSettings(preferences, uid, AuthRepositoryProvider.repository)

  // Cleanup runs with the session gate closed and must reach disk before it can reopen.
  override fun clear() {
    check(preferences.edit().clear().commit()) { "Scan notice cleanup failed" }
  }
}
