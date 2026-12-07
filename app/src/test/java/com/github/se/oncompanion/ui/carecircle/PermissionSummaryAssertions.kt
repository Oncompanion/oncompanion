// Co-authored-by: Codex <noreply@openai.com>

package com.github.se.oncompanion.ui.carecircle

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.ComposeTestRule

/**
 * Checks that read-only permission summaries expose no switches, including unmerged child nodes.
 */
internal fun ComposeTestRule.assertNoSwitchSemantics() {
  onAllNodes(
          SemanticsMatcher.keyIsDefined(SemanticsProperties.ToggleableState) or
              SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch),
          useUnmergedTree = true,
      )
      .assertCountEquals(0)
}
