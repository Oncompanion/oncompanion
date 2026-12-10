// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ComposeQueriesTest {
  @get:Rule val compose = createComposeRule()

  private fun show(vararg texts: String) {
    compose.setContent { Column(Modifier.testTag("card")) { texts.forEach { Text(it) } } }
  }

  @Test
  fun assertTextInside_passesForTheTextOnce() {
    show("Nausea", "7/10")

    compose.assertTextInside("Nausea", "card")
  }

  @Test
  fun assertTextInside_failsForAMissingText() {
    show("7/10")

    assertThrows(AssertionError::class.java) { compose.assertTextInside("Nausea", "card") }
    assertThrows(AssertionError::class.java) {
      compose.assertTextInside("Nausea", "card", allowMultiple = true)
    }
  }

  @Test
  fun assertTextInside_failsForATextTwice_unlessThatIsAllowed() {
    show("Nausea", "Nausea")

    assertThrows(AssertionError::class.java) { compose.assertTextInside("Nausea", "card") }
    compose.assertTextInside("Nausea", "card", allowMultiple = true)
  }
}
