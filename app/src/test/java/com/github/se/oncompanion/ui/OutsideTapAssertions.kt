// Co-authored-by: Codex <noreply@openai.com>

package com.github.se.oncompanion.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeTestRule

/** Taps a visible field using pointer input, including descendant gesture handling. */
fun SemanticsNodeInteraction.tapField() =
    performScrollTo().performTouchInput {
      advanceEventTime(600)
      click()
    }

/**
 * Verifies dismissal on the empty side margin of [screenTag] beside [fieldTag], retaining [text].
 * Also verifies pointer focus transfer to [nextFieldTag], or back to the sole field when absent.
 */
fun ComposeTestRule.assertOutsideTapDismisses(
    screenTag: String,
    fieldTag: String,
    nextFieldTag: String? = null,
    text: String = "Draft",
) {
  val field = onNodeWithTag(fieldTag)
  field.tapField().performTextInput(text)
  field.assertIsFocused().assertTextContains(text, substring = true)
  val entered = field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text
  val screen = onNodeWithTag(screenTag)
  val screenBounds = screen.fetchSemanticsNode().boundsInRoot
  val fieldBounds = field.fetchSemanticsNode().boundsInRoot
  // The form's side margin contains no field, label, or action.
  screen.performTouchInput {
    advanceEventTime(600)
    click(Offset(1f, fieldBounds.center.y - screenBounds.top))
  }
  field.assertIsNotFocused().assertTextContains(entered)
  field.tapField().assertIsFocused()
  onNodeWithTag(nextFieldTag ?: fieldTag).tapField().assertIsFocused()
  field.assertTextContains(entered)
}
