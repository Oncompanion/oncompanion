// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.planning

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.session.SessionAccess
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith

/** Tests of [PlanningViewRepositoryPreferences]. */
@RunWith(AndroidJUnit4::class)
class PlanningViewRepositoryPreferencesTest {

  private val preferences =
      ApplicationProvider.getApplicationContext<Context>()
          .getSharedPreferences("planning_view_test", Context.MODE_PRIVATE)
          .also { it.edit().clear().commit() }

  @After
  fun reopenSession() {
    SessionAccess.reopen()
  }

  @Test
  fun eachAccountsView_isKeptAfterTheAppRestarts_untilCleared() {
    val views = PlanningViewRepositoryPreferences(preferences)
    views.save("anne", "WEEK")
    views.save("anne", "MONTH")
    views.save("paul", "THREE_DAYS")

    // Read again as at the next launch, with no network involved
    val restarted = PlanningViewRepositoryPreferences(preferences)
    assertEquals("MONTH", restarted.lastView("anne"))
    assertEquals("THREE_DAYS", restarted.lastView("paul"))
    assertNull(restarted.lastView("bob"))

    restarted.clear()
    assertNull(restarted.lastView("anne"))
    assertNull(restarted.lastView("paul"))
  }

  @Test
  fun aClearThePhoneCantWrite_keepsTheViews_withoutThrowing() {
    PlanningViewRepositoryPreferences(preferences).save("anne", "WEEK")
    // The same preferences, but the phone refuses to write them
    val failing =
        object : SharedPreferences by preferences {
          override fun edit(): SharedPreferences.Editor {
            val editor = preferences.edit()
            return object : SharedPreferences.Editor by editor {
              override fun clear() = apply { editor.clear() }

              override fun commit() = false
            }
          }
        }

    // Returning at all is the check: sign-out goes on after it
    PlanningViewRepositoryPreferences(failing).clear()
    assertEquals("WEEK", PlanningViewRepositoryPreferences(preferences).lastView("anne"))
  }

  @Test
  fun whileSigningOut_nothingIsReadOrSaved() {
    val views = PlanningViewRepositoryPreferences(preferences)
    views.save("anne", "WEEK")

    SessionAccess.block()
    assertNull(views.lastView("anne"))
    views.save("anne", "MONTH")

    SessionAccess.reopen()
    assertEquals("WEEK", views.lastView("anne"))
  }
}
