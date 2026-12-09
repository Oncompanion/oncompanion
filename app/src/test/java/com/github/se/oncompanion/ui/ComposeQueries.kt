// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui

import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Assert.assertTrue

/**
 * Fails unless [text] is in the semantics tree under the node tagged [parentTag], exactly once, or
 * once or more when [allowMultiple]. It doesn't check that the text is visible: use
 * `assertIsDisplayed` for that. Searches the unmerged tree, so a text merged into its card or
 * button is found too.
 */
fun SemanticsNodeInteractionsProvider.assertTextInside(
    text: String,
    parentTag: String,
    allowMultiple: Boolean = false,
) {
  val found =
      onAllNodes(hasText(text) and hasAnyAncestor(hasTestTag(parentTag)), useUnmergedTree = true)
          .fetchSemanticsNodes()
  assertTrue("\"$text\" inside $parentTag", found.isNotEmpty())
  assertTrue(
      "Expected one \"$text\" inside $parentTag, found ${found.size}",
      allowMultiple || found.size == 1,
  )
}

/**
 * Waits until a node with [text] is in the semantics tree, for at most [timeoutMillis]; it may be
 * off screen or clipped.
 */
fun ComposeTestRule.waitForText(text: String, timeoutMillis: Long = 5_000) {
  waitUntil(timeoutMillis) { onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }
}

/** Waits until no node with [text] is left in the semantics tree, for at most [timeoutMillis]. */
fun ComposeTestRule.waitForNoText(text: String, timeoutMillis: Long = 10_000) {
  waitUntil(timeoutMillis) { onAllNodes(hasText(text)).fetchSemanticsNodes().isEmpty() }
}

/** The top of the node tagged [tag] on screen, to compare where two nodes are. */
fun SemanticsNodeInteractionsProvider.yOf(tag: String): Float =
    onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().positionInRoot.y
