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
 * Fails unless [text] is shown inside the node tagged [parentTag], once or more. Searches the
 * unmerged tree, so a text merged into its card or button is found too.
 */
fun SemanticsNodeInteractionsProvider.assertTextInside(text: String, parentTag: String) {
  val found =
      onAllNodes(hasText(text) and hasAnyAncestor(hasTestTag(parentTag)), useUnmergedTree = true)
          .fetchSemanticsNodes()
  assertTrue("\"$text\" inside $parentTag", found.isNotEmpty())
}

/** Waits until [text] is shown, for at most [timeoutMillis]. */
fun ComposeTestRule.waitForText(text: String, timeoutMillis: Long = 5_000) {
  waitUntil(timeoutMillis) { onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }
}

/** Waits until [text] is gone, for at most [timeoutMillis]. */
fun ComposeTestRule.waitForNoText(text: String, timeoutMillis: Long = 10_000) {
  waitUntil(timeoutMillis) { onAllNodes(hasText(text)).fetchSemanticsNodes().isEmpty() }
}

/** The top of the node tagged [tag] on screen, to compare where two nodes are. */
fun SemanticsNodeInteractionsProvider.yOf(tag: String): Float =
    onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().positionInRoot.y
