// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.tour

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertTextIsNotClipped
import org.junit.Assert.assertTrue

/**
 * Fails unless the tour's step on screen reads [text], whole, and its Next can be reached, with its
 * card clear of the ring.
 */
internal fun ComposeTestRule.assertTourStepFits(text: String) {
  val body = onNodeWithText(text, useUnmergedTree = true)
  body.performScrollTo().assertIsFullyVisible()
  body.assertTextIsNotClipped()
  onNodeWithTag(C.Tag.tour_next).performScrollTo().assertIsFullyVisible()
  val card = onNodeWithTag(C.Tag.tour_card).getUnclippedBoundsInRoot()
  val ring = onNodeWithTag(C.Tag.tour_ring).getUnclippedBoundsInRoot()
  assertTrue(
      "card $card, ring $ring",
      card.right <= ring.left ||
          card.left >= ring.right ||
          card.bottom <= ring.top ||
          card.top >= ring.bottom,
  )
}
