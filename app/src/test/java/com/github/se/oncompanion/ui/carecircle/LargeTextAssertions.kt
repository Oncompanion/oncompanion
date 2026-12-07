// Co-authored-by: Codex <noreply@openai.com>

package com.github.se.oncompanion.ui.carecircle

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertTextIsNotClipped

/**
 * Checks [tag] and its text for clipping. With [wholeContainer] false, a long description may
 * scroll across viewports, but its control label must be fully visible.
 */
internal fun ComposeContentTestRule.assertReadable(tag: String, wholeContainer: Boolean = true) {
  try {
    if (wholeContainer) onNodeWithTag(tag).assertIsFullyVisible()
    else onNodeWithTag(tag).assertIsDisplayed()
  } catch (failure: AssertionError) {
    throw AssertionError("$tag: ${failure.message}", failure)
  }
  val text = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
  val nodes =
      onAllNodes(
          text and (hasTestTag(tag) or hasAnyAncestor(hasTestTag(tag))),
          useUnmergedTree = true,
      )
  // A long description may scroll across several viewports; its control label must fit at once.
  if (!wholeContainer) nodes[0].revealForLargeText().assertIsFullyVisible()
  val count = nodes.fetchSemanticsNodes().size
  for (index in 0 until count) nodes[index].assertTextIsNotClipped()
}

/** Reveals this node when it belongs to scrollable content; fixed actions need no scrolling. */
internal fun SemanticsNodeInteraction.revealForLargeText(): SemanticsNodeInteraction {
  var ancestor = fetchSemanticsNode().parent
  while (ancestor != null) {
    if (
        ancestor.config.contains(SemanticsActions.ScrollBy) &&
            !ancestor.config.contains(SemanticsActions.ScrollToIndex)
    )
        return performScrollTo()
    ancestor = ancestor.parent
  }
  return this
}
