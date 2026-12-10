// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.prescription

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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.ui.common.StoneCard
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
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

/**
 * One medication on its card: its name with its [chip] (where it is, for example), then each field
 * entered, with its label, and [moreFields] after them. A medication that [ended] is flat and
 * dimmed, as on the list.
 */
@Composable
internal fun MedicationCard(
    medication: Medication,
    ended: Boolean,
    dayFormat: DateTimeFormatter,
    chip: (@Composable (Modifier) -> Unit)?,
    modifier: Modifier = Modifier,
    moreFields: List<Pair<String, List<String>>> = emptyList(),
) {
  val formats = displayDateTimeFormats()
  val separator = stringResource(R.string.prescription_detail_separator)
  val times = medication.reminderTimes.joinToString(separator) { formats.time(it) }
  val fields =
      listOfNotNull(
          medication.dosage
              ?.takeIf { it.isNotBlank() }
              ?.let { stringResource(R.string.prescription_form_dosage) to listOf(it) },
          listOfNotNull(
                  medication.frequency?.takeIf { it.isNotBlank() },
                  times.takeIf { it.isNotEmpty() },
              )
              .takeIf { it.isNotEmpty() }
              ?.let { stringResource(R.string.prescription_form_frequency) to it },
          stringResource(R.string.prescription_form_start_date) to
              listOf(formats.date(medication.startDate)),
          medication.durationDays?.let { days ->
            // One piece, so a large font doesn't leave the day alone on the next line
            val until =
                dayFormat.format(medication.startDate.plusDays(days - 1L)).replace(' ', '\u00A0')
            stringResource(R.string.prescription_form_duration) to
                listOf(
                    pluralStringResource(
                        R.plurals.prescription_detail_duration_until,
                        days,
                        days,
                        until,
                    )
                )
          },
      ) + moreFields
  StoneCard(
      modifier,
      shape = MaterialTheme.shapes.medium,
      outlined = ended,
  ) {
    Column(Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs)) {
      // The chip goes under the name when both don't fit on one line
      FlowRow(
          modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.md),
          horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
          verticalArrangement = Arrangement.spacedBy(Spacing.xs),
      ) {
        Text(
            medication.name,
            style = MaterialTheme.typography.titleMedium,
            color = if (ended) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
            modifier = Modifier.weight(1f).align(Alignment.CenterVertically),
        )
        chip?.invoke(Modifier.align(Alignment.CenterVertically))
      }
      fields.forEach { (label, lines) ->
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Field(label, lines)
      }
    }
  }
}

/**
 * A [label] beside its value's [lines], the first in bold; above them when the label doesn't fit
 * its column (at a large font), so no word is cut.
 */
@Composable
private fun Field(label: String, lines: List<String>) {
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
      Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(vertical = Spacing.md),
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
