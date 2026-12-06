// Co-authored-by: Codex <noreply@openai.com>

package com.github.se.oncompanion.ui.carecircle

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.text.TextLayoutResult
import com.github.se.oncompanion.ui.assertIsFullyVisible
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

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
  for (index in 0 until count) {
    val layouts = mutableListOf<TextLayoutResult>()
    nodes[index].performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
    assertTrue("$tag has no measured text", layouts.isNotEmpty())
    for (layout in layouts) {
      // Intrinsic text widths may round down by a fraction of a pixel; whole glyphs must fit.
      val clipsWidth =
          (0 until layout.lineCount).any {
            layout.getLineRight(it) - layout.getLineLeft(it) > layout.size.width + 1f
          }
      assertFalse("$tag clips ${layout.layoutInput.text}", layout.didOverflowHeight || clipsWidth)
      assertTrue(
          "$tag omits text",
          layout.getLineEnd(layout.lineCount - 1, true) >=
              layout.layoutInput.text.text.trimEnd().length,
      )
      for (line in 0 until layout.lineCount) assertFalse(
          "$tag ellipsizes text",
          layout.isLineEllipsized(line),
      )
    }
  }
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
