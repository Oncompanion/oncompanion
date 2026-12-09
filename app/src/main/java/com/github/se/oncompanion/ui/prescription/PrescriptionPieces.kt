// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.prescription

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.elevation1
import com.github.se.oncompanion.ui.theme.full
import com.github.se.oncompanion.ui.theme.lakeColors
import java.time.format.DateTimeFormatter

// The pieces of the prescription screens.

/**
 * Where a medication is: a teal chip with a dot while it is in its recorded period, a stone one
 * before it starts and once it ended. The words say it, not only the color.
 */
@Composable
internal fun StatusChip(
    status: MedicationStatus,
    dayFormat: DateTimeFormatter,
    testTag: String,
    modifier: Modifier = Modifier,
) {
  val text =
      when (status) {
        is MedicationStatus.Active ->
            stringResource(R.string.prescriptions_status_active, dayFormat.format(status.until))
        MedicationStatus.Ongoing -> stringResource(R.string.prescriptions_status_ongoing)
        is MedicationStatus.Completed ->
            stringResource(R.string.prescriptions_status_completed, dayFormat.format(status.on))
        is MedicationStatus.Upcoming ->
            stringResource(R.string.prescriptions_status_upcoming, dayFormat.format(status.starts))
      }
  val running = status.isRunning
  Chip(
      text,
      modifier = modifier,
      testTag = testTag,
      container =
          if (running) MaterialTheme.colorScheme.primaryContainer
          else MaterialTheme.lakeColors.stone.chip,
      content =
          if (running) MaterialTheme.colorScheme.onPrimaryContainer
          else MaterialTheme.colorScheme.onSurfaceVariant,
      dot = if (running) MaterialTheme.colorScheme.primary else null,
  )
}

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
 * The actions at the bottom of a prescription screen, on a card whose top corners are rounded,
 * raised over the stone page. They keep clear of the system's navigation on the [sides] nothing
 * else keeps clear of, e.g. not at the bottom above a tab bar. [content] gets the padding to apply.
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

/** Who prescribed it, unless it wasn't entered. */
internal val Prescription.prescriber: String?
  get() = prescribedBy?.trim()?.takeIf { it.isNotEmpty() }

/** The dot of a medication's chip while it is in its recorded period (DESIGN.md, Chips). */
private val DOT_SIZE = 6.dp
