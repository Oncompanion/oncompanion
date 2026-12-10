// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp

/**
 * [header] above [content], in a column that is at least [fillHeight] tall when [fillHeight] is
 * given: the content is measured first and the header grows to take the room it leaves, so short
 * content ends on the bottom edge instead of leaving an empty band under it (design: M3, the
 * patient's Overview, "Lake header (flexes)"). Longer content leaves the header at its own height,
 * and the column is then as tall as both, to scroll.
 *
 * @param fillHeight the height to fill, usually the visible height; `null` to stack them as they
 *   are
 */
@Composable
fun HeaderAboveContent(
    fillHeight: Dp?,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
  Layout(contents = listOf(header, content), modifier = modifier) { (headers, contents), constraints
    ->
    val free = constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity)
    val below = contents.map { it.measure(free) }
    val belowHeight = below.sumOf { it.height }
    val room = fillHeight?.let { (it.roundToPx() - belowHeight).coerceAtLeast(0) } ?: 0
    val above = headers.map { it.measure(free.copy(minHeight = room)) }
    val aboveHeight = above.sumOf { it.height }
    layout(constraints.maxWidth, aboveHeight + belowHeight) {
      var y = 0
      (above + below).forEach { placeable ->
        placeable.place(0, y)
        y += placeable.height
      }
    }
  }
}
