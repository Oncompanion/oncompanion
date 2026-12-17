// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.common

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout

/**
 * Keeps content where it is scrolled when it gets shorter, so what the user just tapped doesn't
 * move under their finger: without it, a form scrolled to its end slides down when one of its parts
 * goes away. Apply it right after `verticalScroll([scroll])`, on content that fills the window.
 *
 * The content keeps at most the height it had just before, and gives it back as the user scrolls
 * up. When the window grows instead, e.g. as the keyboard closes, it scrolls back to fill it.
 */
@Composable
fun Modifier.keepScrollPosition(scroll: ScrollState): Modifier {
  // Only read by the next measure, so a plain array rather than a state
  val lastHeight = remember { intArrayOf(0) }
  return layout { measurable, constraints ->
    val visible = constraints.minHeight
    val kept = (visible + scroll.value).coerceAtMost(lastHeight[0]).coerceAtLeast(visible)
    val placeable = measurable.measure(constraints.copy(minHeight = kept))
    lastHeight[0] = placeable.height
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
  }
}
