// Co-authored-by: ChatGPT <noreply@openai.com>
package com.github.se.oncompanion.model.medication.scan

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.ui.auth.signedIn
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Tests of account isolation, durable acknowledgment and scan-notice cleanup. */
@RunWith(AndroidJUnit4::class)
class ScanNoticeSettingsTest {
  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val preferences = context.getSharedPreferences("scan_notice", Context.MODE_PRIVATE)
  private val originalAuth = AuthRepositoryProvider.repository
  private val auth = signedIn("anne")

  init {
    preferences.edit().clear().commit()
  }

  @After
  fun restoreSession() {
    AuthRepositoryProvider.repository = originalAuth
    SessionAccess.reopen()
  }

  @Test
  fun acknowledgmentIsPerAccount_persistsOffline_andSignOutForgetsIt() {
    AuthRepositoryProvider.repository = auth
    ScanNoticeSettingsProvider.install(context)
    val settings = ScanNoticeSettingsProvider.forAccount("anne")
    assertFalse(settings.accepted)
    assertTrue(settings.accept())
    assertTrue(ScanNoticeSettingsProvider.forAccount("anne").accepted)
    assertFalse(ScanNoticeSettingsProvider.forAccount("bob").accepted)
    assertFalse(ScanNoticeSettingsProvider.forAccount("bob").accept())
    assertFalse(ScanNoticeSettingsProvider.forAccount(null).accepted)
    assertFalse(ScanNoticeSettingsProvider.forAccount(null).accept())
    auth.onSignIn = { AuthUser("bob") }
    runBlocking { auth.signInWithGoogle("token") }
    assertFalse(settings.accepted)
    assertFalse(settings.accept())
    val bob = ScanNoticeSettingsProvider.forAccount("bob")
    assertFalse(bob.accepted)
    assertTrue(bob.accept())
    auth.onSignIn = { AuthUser("anne") }
    runBlocking { auth.signInWithGoogle("token") }
    assertTrue(settings.accepted)
    SessionAccess.block()
    assertFalse(settings.accepted)
    assertFalse(settings.accept())
    ScanNoticeSettingsProvider.clear()
    SessionAccess.reopen()
    assertFalse(ScanNoticeSettingsProvider.forAccount("anne").accepted)
    auth.signOut()
    assertFalse(settings.accept())
  }

  @Test
  fun failedDiskWriteNeverAcceptsTheNotice_orSilentlyCompletesCleanup() {
    val refusing =
        object : SharedPreferences by preferences {
          override fun edit(): SharedPreferences.Editor {
            val editor = preferences.edit()
            return object : SharedPreferences.Editor by editor {
              override fun putBoolean(key: String?, value: Boolean) = apply {
                editor.putBoolean(key, value)
              }

              override fun clear() = apply { editor.clear() }

              override fun commit() = false
            }
          }
        }
    val settings = PreferencesScanNoticeSettings(refusing, "anne", auth)
    assertFalse(settings.accept())
    assertFalse(settings.accepted)
    ScanNoticeSettingsProvider.install(
        object : ContextWrapper(context) {
          override fun getSharedPreferences(name: String?, mode: Int) = refusing
        }
    )
    assertThrows(IllegalStateException::class.java) { ScanNoticeSettingsProvider.clear() }
    ScanNoticeSettingsProvider.install(context)
  }
}
