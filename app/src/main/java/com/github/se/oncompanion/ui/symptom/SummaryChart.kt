// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.symptom.SummaryDay
import com.github.se.oncompanion.model.symptom.Severity
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.rememberAppDateFormatter
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.full
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * The summary's chart "How hard each day felt" (design: M3, "Symptoms · Summary · Filled"): a bar
 * for each of [days] as high as the strongest strength logged that day, on the Mild, Moderate and
 * Severe bands of the "This week" card, an open dot for a day logged without a strength, and
 * nothing for a day without entries; the last day reads "Today" when it is [today]. Nothing is
 * judged: the bars share one color. Screen readers hear the days that have entries instead of the
 * drawing. [hint] says whose strengths they are: "you" for the patient, "the patient" for their
 * doctor.
 */
@Composable
internal fun SummaryChart(
    days: List<SummaryDay>,
    today: LocalDate,
    modifier: Modifier = Modifier,
    @StringRes hint: Int = R.string.symptom_summary_chart_hint,
) {
  val title = stringResource(R.string.symptom_summary_chart_title)
  val description = chartDescription(days)
  // A band's label as drawn, at the phone's text size
  val labelHeight =
      with(LocalDensity.current) {
        rememberTextMeasurer()
            .measure(
                stringResource(Severity.SEVERE.label),
                MaterialTheme.typography.labelSmall,
            )
            .size
            .height
            .toDp()
      }
  // Each band is at least as tall as its label, so larger text spreads the bands instead of
  // stacking their labels
  val plotHeight = maxOf(PLOT_HEIGHT, labelHeight * SymptomEntry.MAX_INTENSITY / SMALLEST_BAND)
  Surface(
      modifier = modifier.fillMaxWidth().testTag(C.Tag.symptom_summary_chart),
      shape = MaterialTheme.shapes.large,
      color = MaterialTheme.colorScheme.surfaceContainerLowest,
  ) {
    Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
      Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          modifier = Modifier.semantics { heading() },
      )
      Text(
          text = stringResource(hint),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      // Room above the top line for its label, however large the text
      Row(
          modifier =
              Modifier.padding(top = maxOf(Spacing.lg, labelHeight)).clearAndSetSemantics {
                contentDescription = description
              },
          horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
      ) {
        LevelLabels(plotHeight)
        Column(Modifier.weight(1f)) {
          Bars(days, plotHeight)
          DayLabels(days, today)
        }
      }
      Legend(Modifier.padding(top = Spacing.sm))
    }
  }
}

/**
 * The chart for screen readers, after its heading: the days of [days] with entries, in words, and
 * that nothing was logged on the others when some have nothing ("12 October: Moderate. 26 October:
 * logged without an intensity. Nothing logged on the other days").
 */
@Composable
private fun chartDescription(days: List<SummaryDay>): String {
  val format = rememberAppDateFormatter("d MMMM")
  val otherDays =
      if (days.all { it.hasEntries }) emptyList()
      else listOf(stringResource(R.string.symptom_summary_chart_other_days))
  return days
      .filter { it.hasEntries }
      .map { day ->
        val date = format.format(day.date)
        day.strongest?.let {
          stringResource(
              R.string.symptom_summary_chart_day,
              date,
              stringResource(Severity.of(it).label),
          )
        } ?: stringResource(R.string.symptom_summary_chart_day_no_intensity, date)
      }
      .plus(otherDays)
      .joinToString(". ")
}

/** The names of the bands, each just above the line that tops it, on a plot [plotHeight] tall. */
@Composable
private fun LevelLabels(plotHeight: Dp) {
  Box(Modifier.height(plotHeight)) {
    LEVELS.forEach { (level, severity) ->
      Text(
          text = stringResource(severity.label),
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          modifier = Modifier.align(Alignment.BottomStart).offset(y = -heightOf(level, plotHeight)),
      )
    }
  }
}

/** The lines that top each band, behind one bar or dot per day, on a plot [plotHeight] tall. */
@Composable
private fun Bars(days: List<SummaryDay>, plotHeight: Dp) {
  BoxWithConstraints(Modifier.fillMaxWidth().height(plotHeight)) {
    // Bars and dots thin out as the period grows, so two days in a row never touch
    val slot = maxWidth / days.size
    val barWidth = minOf(slot * BAR_FRACTION, MAX_BAR_WIDTH)
    val dotSize = minOf(slot * DOT_FRACTION, DOT_SIZE)
    val lineColor = MaterialTheme.colorScheme.outlineVariant
    LEVELS.forEach { (level, _) ->
      Box(
          Modifier.align(Alignment.BottomStart)
              .offset(y = -heightOf(level, plotHeight))
              .fillMaxWidth()
              .height(LINE_WIDTH)
              .background(lineColor)
      )
    }
    Box(
        Modifier.align(Alignment.BottomStart)
            .fillMaxWidth()
            .height(LINE_WIDTH)
            .background(lineColor)
    )
    Row(Modifier.fillMaxWidth().fillMaxHeight()) {
      days.forEach { day -> DayMark(day, barWidth, dotSize, plotHeight, Modifier.weight(1f)) }
    }
  }
}

/** One day: a bar as high as its strongest strength, an open dot, or nothing. */
@Composable
private fun DayMark(
    day: SummaryDay,
    barWidth: Dp,
    dotSize: Dp,
    plotHeight: Dp,
    modifier: Modifier = Modifier,
) {
  Box(modifier.fillMaxHeight(), contentAlignment = Alignment.BottomCenter) {
    val color = MaterialTheme.colorScheme.primary
    val tag = Modifier.testTag(C.Tag.symptomSummaryBar(day.date.toString()))
    when {
      day.strongest != null ->
          Box(
              tag.width(barWidth)
                  .height(heightOf(day.strongest, plotHeight))
                  .clip(MaterialTheme.shapes.small)
                  .background(color)
          )
      day.hasEntries ->
          Box(
              tag.padding(bottom = Spacing.xxs)
                  .size(dotSize)
                  .border(DOT_BORDER, color, MaterialTheme.shapes.full)
          )
    }
  }
}

/**
 * The first day and every seventh after it, and the last day ("Today" when it is), under their
 * bars. The first and last are always shown, the last on a line of its own when the two don't fit
 * side by side; a weekly label without room before the last one is left out rather than overlap.
 */
@Composable
private fun DayLabels(days: List<SummaryDay>, today: LocalDate) {
  val format = rememberAppDateFormatter("d MMM")
  val last = days.last()
  val marks = days.indices.filter { it % DAYS_PER_LABEL == 0 && it != days.lastIndex }
  val lastLabel =
      if (last.date == today) stringResource(R.string.symptom_summary_chart_today)
      else format.format(last.date)
  Layout(
      content = {
        marks.forEach { DayLabel(format.format(days[it].date)) }
        DayLabel(lastLabel)
      },
      modifier = Modifier.fillMaxWidth().padding(top = Spacing.xs),
  ) { measurables, constraints ->
    val placeables = measurables.map { it.measure(Constraints()) }
    val width = constraints.maxWidth
    val slot = width.toFloat() / days.size
    val gap = Spacing.sm.roundToPx()
    val lastLabelPlaceable = placeables.last()
    val dated = marks.zip(placeables)
    // The last label ends with the chart; the others start under their bar
    val lastX = (width - lastLabelPlaceable.width).coerceAtLeast(0)
    val lineHeight = placeables.maxOf { it.height }
    val firstFits = dated.isEmpty() || dated.first().second.width + gap <= lastX
    layout(width, if (firstFits) lineHeight else lineHeight * 2) {
      // Placed relative to the layout direction, as the bars are: right to left, the last day is
      // on the left
      lastLabelPlaceable.placeRelative(lastX, if (firstFits) 0 else lineHeight)
      var free = 0
      dated.forEach { (index, label) ->
        val x = (index * slot).roundToInt()
        if (index == 0 || (x >= free && x + label.width + gap <= lastX)) {
          label.placeRelative(x, 0)
          free = x + label.width + gap
        }
      }
    }
  }
}

@Composable
private fun DayLabel(text: String) {
  Text(
      text = text,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      maxLines = 1,
      softWrap = false,
  )
}

/** What the dot means, under the chart. */
@Composable
private fun Legend(modifier: Modifier = Modifier) {
  Row(
      modifier = modifier,
      horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Box(
        Modifier.size(DOT_SIZE)
            .border(DOT_BORDER, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.full)
    )
    Text(
        text = stringResource(R.string.symptom_summary_chart_no_intensity),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

/** The height of a bar of [intensity], from 0 to [plotHeight] at the maximum intensity. */
private fun heightOf(intensity: Int, plotHeight: Dp): Dp =
    plotHeight * (intensity.toFloat() / SymptomEntry.MAX_INTENSITY)

/** The top of each band, with its name. */
private val LEVELS =
    listOf(
        Severity.MAX_MILD to Severity.MILD,
        Severity.MAX_MODERATE to Severity.MODERATE,
        SymptomEntry.MAX_INTENSITY to Severity.SEVERE,
    )

/** The intensities the narrowest band spans, for the plot to fit its label at any text size. */
private val SMALLEST_BAND = LEVELS.map { it.first }.zipWithNext { low, high -> high - low }.min()

// The chart's drawing (the plot is taller when larger text needs it)
private val PLOT_HEIGHT = 96.dp
private const val BAR_FRACTION = 0.55f
private val MAX_BAR_WIDTH = 10.dp
private val LINE_WIDTH = 1.dp
private val DOT_SIZE = 8.dp
private const val DOT_FRACTION = 0.8f
private val DOT_BORDER = 1.5.dp
private const val DAYS_PER_LABEL = 7
