// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.github.se.oncompanion.R
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.elevation1
import com.github.se.oncompanion.ui.theme.full
import com.github.se.oncompanion.ui.theme.lakeColors

// The pieces shared by the screens laid out on the stone page: prescriptions and events.

/** A small pill with [text], after an optional [dot] of that color. */
@Composable
internal fun Chip(
    text: String,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
    testTag: String? = null,
    dot: Color? = null,
) {
  Surface(
      shape = MaterialTheme.shapes.full,
      color = container,
      contentColor = content,
      modifier = modifier,
  ) {
    Row(
        modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
      if (dot != null)
          Surface(
              shape = MaterialTheme.shapes.full,
              color = dot,
              modifier = Modifier.size(DOT_SIZE),
          ) {}
      Text(
          text,
          style = MaterialTheme.typography.labelMedium,
          modifier = testTag?.let { Modifier.testTag(it) } ?: Modifier,
      )
    }
  }
}

/**
 * The actions at the bottom of a screen, on a card whose top corners are rounded, raised over the
 * stone page. They keep clear of the system's navigation on the [sides] nothing else keeps clear
 * of, e.g. not at the bottom above a tab bar. [content] gets the padding to apply.
 */
@Composable
internal fun Dock(
    testTag: String,
    sides: WindowInsetsSides,
    content: @Composable (Modifier) -> Unit,
) {
  val shape =
      MaterialTheme.shapes.extraLarge.copy(bottomStart = CornerSize(0), bottomEnd = CornerSize(0))
  Surface(
      color = MaterialTheme.lakeColors.stone.card,
      shape = shape,
      modifier = Modifier.fillMaxWidth().elevation1(shape).testTag(testTag),
  ) {
    content(
        Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(sides))
            .padding(horizontal = Spacing.lg, vertical = Spacing.md)
    )
  }
}

/** The name of a group in a list ("Active"), then how many entries it holds ("2 prescriptions"). */
@Composable
internal fun GroupHeader(title: String, count: String, modifier: Modifier = Modifier) {
  // The count goes under the name when both don't fit on one line
  FlowRow(
      modifier =
          modifier.padding(top = Spacing.xs).semantics(mergeDescendants = true) { heading() },
      horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
  ) {
    Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.alignByBaseline())
    Text(
        count,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.alignByBaseline(),
    )
  }
}

/** The arrow at the end of a card that opens its detail; decorative, the card says what it is. */
@Composable
internal fun Chevron() {
  Icon(
      painterResource(R.drawable.ic_chevron_right),
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.size(CARD_CHEVRON_SIZE),
  )
}

/**
 * A [label] beside its value's [lines], the first in bold; above them when the label doesn't fit
 * its column (at a large font), so no word is cut.
 */
@Composable
internal fun LabeledValue(label: String, lines: List<String>, modifier: Modifier = Modifier) {
  val content: @Composable () -> Unit = {
    Text(
        label,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Column {
      lines.forEachIndexed { index, line ->
        Text(
            line,
            style =
                if (index == 0) MaterialTheme.typography.titleSmall
                else MaterialTheme.typography.bodyMedium,
            color =
                if (index == 0) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
  // TalkBack reads the label with its value, in one stop
  Layout(
      content,
      modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(vertical = Spacing.md),
  ) { measurables, constraints ->
    val (labelPart, valuePart) = measurables
    val width = constraints.maxWidth
    val labelWidth = LABEL_WIDTH.roundToPx()
    val gap = Spacing.md.roundToPx()
    if (labelPart.maxIntrinsicWidth(Constraints.Infinity) <= labelWidth) {
      val labelPlaced = labelPart.measure(Constraints.fixedWidth(labelWidth))
      val valuePlaced = valuePart.measure(Constraints.fixedWidth(width - labelWidth - gap))
      layout(width, maxOf(labelPlaced.height, valuePlaced.height)) {
        labelPlaced.place(0, 0)
        valuePlaced.place(labelWidth + gap, 0)
      }
    } else {
      val labelPlaced = labelPart.measure(Constraints.fixedWidth(width))
      val valuePlaced = valuePart.measure(Constraints.fixedWidth(width))
      layout(width, labelPlaced.height + valuePlaced.height) {
        labelPlaced.place(0, 0)
        valuePlaced.place(0, labelPlaced.height)
      }
    }
  }
}

/** The column of the fields' labels, as in Figma. */
private val LABEL_WIDTH = 108.dp

/** The dot of a [Chip] (DESIGN.md, Chips). */
private val DOT_SIZE = 6.dp

/** The arrow of a card that opens its detail. */
private val CARD_CHEVRON_SIZE = 20.dp
