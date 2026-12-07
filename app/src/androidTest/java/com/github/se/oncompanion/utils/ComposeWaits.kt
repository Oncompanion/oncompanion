// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.utils

import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.performScrollToNode

/** Waits for exactly one matching node to be displayed before interacting with loaded content. */
fun ComposeTestRule.awaitDisplayed(matcher: SemanticsMatcher) {
  // A screen container can exist before its asynchronous content has been laid out.
  waitUntil("one visible expected content node", 10_000) {
    onAllNodes(matcher).fetchSemanticsNodes().size == 1 && onNode(matcher).isDisplayed()
  }
}

/**
 * Scrolls the lazy list tagged [listTag] to the node matching [matcher], and tells whether it
 * could. A lazy list only composes the rows on screen, so a row below the fold can't be found
 * otherwise; `false` while the list or the row isn't there yet.
 */
fun ComposeTestRule.scrolledTo(listTag: String, matcher: SemanticsMatcher): Boolean =
    try {
      onNode(hasTestTag(listTag)).performScrollToNode(matcher)
      true
    } catch (_: AssertionError) {
      false
    }

/**
 * Waits, up to [timeoutMillis], until the lazy list tagged [listTag] has scrolled to the node
 * matching [matcher].
 */
fun ComposeTestRule.awaitScrolledTo(
    listTag: String,
    matcher: SemanticsMatcher,
    timeoutMillis: Long = 10_000,
) {
  waitUntil("the list scrolled to the expected node", timeoutMillis) {
    scrolledTo(listTag, matcher)
  }
}
