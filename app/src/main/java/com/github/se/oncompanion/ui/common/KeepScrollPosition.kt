// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.common

import androidx.compose.foundation.ScrollState
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.node.LayoutModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.unit.Constraints

/**
 * Keeps content where it is scrolled when it gets shorter, so what the user just tapped doesn't
 * move under their finger: without it, a form scrolled to its end slides down when one of its parts
 * goes away. Apply it right after `verticalScroll([scroll])`, on content that fills the window.
 *
 * The content keeps at most the height it had just before, and gives it back as the user scrolls
 * up. When the window grows instead, e.g. as the keyboard closes, it scrolls back to fill it.
 */
fun Modifier.keepScrollPosition(scroll: ScrollState): Modifier =
    this then KeepScrollPositionElement(scroll)

/**
 * Creates the [KeepScrollPositionNode] of [scroll], and points it to another scroll if it changes.
 */
private data class KeepScrollPositionElement(val scroll: ScrollState) :
    ModifierNodeElement<KeepScrollPositionNode>() {
  override fun create() = KeepScrollPositionNode(scroll)

  override fun update(node: KeepScrollPositionNode) {
    node.scroll = scroll
  }
}

/**
 * Measures the content at least as tall as what is scrolled to, up to its height at the last
 * measure.
 *
 * @property scroll where the content is scrolled to
 */
private class KeepScrollPositionNode(var scroll: ScrollState) :
    Modifier.Node(), LayoutModifierNode {
  /** The content's height at its last measure, in px. */
  private var lastHeight = 0

  override fun MeasureScope.measure(
      measurable: Measurable,
      constraints: Constraints,
  ): MeasureResult {
    val visible = constraints.minHeight
    val kept = (visible + scroll.value).coerceAtMost(lastHeight).coerceAtLeast(visible)
    val placeable = measurable.measure(constraints.copy(minHeight = kept))
    lastHeight = placeable.height
    return layout(placeable.width, placeable.height) { placeable.place(0, 0) }
  }
}
