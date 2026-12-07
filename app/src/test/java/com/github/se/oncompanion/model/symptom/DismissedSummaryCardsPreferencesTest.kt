// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.symptom

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.session.SessionAccess
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Tests of [DismissedSummaryCardsPreferences]. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class DismissedSummaryCardsPreferencesTest {

  private val preferences =
      ApplicationProvider.getApplicationContext<Context>()
          .getSharedPreferences("dismissed_summary_cards_test", Context.MODE_PRIVATE)
          .also { it.edit().clear().commit() }

  @After
  fun reopenSession() {
    SessionAccess.reopen()
  }

  @Test
  fun dismissedCards_areKeptPerAccount_andStayAfterTheAppRestarts() = runTest {
    val cards = DismissedSummaryCardsPreferences(preferences)
    // A screen already following the cards sees each dismissal at once
    val seen = mutableListOf<Set<String>>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
      cards.observe("anne").collect { seen += it }
    }
    cards.dismiss("anne", "a1")
    cards.dismiss("anne", "a2")
    cards.dismiss("paul", "a3")

    assertEquals(setOf("a1", "a2"), seen.last())
    // Another account sees only its own, also once the app is restarted
    val restarted = DismissedSummaryCardsPreferences(preferences)
    assertEquals(setOf("a3"), restarted.observe("paul").first())
    assertEquals(emptySet<String>(), restarted.observe("bob").first())
  }

  @Test
  fun signingOut_stopsTheObservation_andSavesNoDismissal_butKeepsTheAccountsEntries() = runTest {
    val cards = DismissedSummaryCardsPreferences(preferences)
    cards.dismiss("anne", "a1")
    val following =
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
          cards.observe("anne").collect {}
        }

    SessionAccess.stopListeners()
    cards.dismiss("anne", "a2")

    assertTrue("sign-out stopped it", following.isCompleted)
    SessionAccess.reopen()
    assertEquals(setOf("a1"), cards.observe("anne").first())
  }
}
