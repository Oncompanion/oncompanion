// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The width of a list's column of times: its widest time in [style], at least [minWidth]
 * (DESIGN.md: the column grows with the text so titles align). Every row of the list gets it, so a
 * wide time ("12:30 PM", "No set time") moves every row's icon and title, not just its own.
 *
 * @param times every text the column shows, including the one of an entry without a time
 */
@Composable
internal fun rememberTimeColumnWidth(
    times: List<String>,
    style: TextStyle = MaterialTheme.typography.labelLarge,
    minWidth: Dp = MIN_TIME_COLUMN_WIDTH,
): Dp {
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  return remember(times, style, minWidth, density) {
    val widest = times.distinct().maxOfOrNull { measurer.measure(it, style).size.width } ?: 0
    maxOf(minWidth, with(density) { widest.toDp() })
  }
}

/** The narrowest column of times (DESIGN.md: at least 52 dp). */
private val MIN_TIME_COLUMN_WIDTH = 52.dp
