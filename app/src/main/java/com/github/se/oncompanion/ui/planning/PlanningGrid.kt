// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.planning

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.planning.endOrDefault
import com.github.se.oncompanion.model.planning.PlanningItem
import com.github.se.oncompanion.model.planning.PlanningSource
import com.github.se.oncompanion.model.planning.PlanningTiming
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.LARGE_FONT_SCALE
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.lakeColors
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The measurements of an hour grid, which differ with the number of days it shows.
 *
 * @property timeColumn width of the column of hours at the left, at least: it widens to its widest
 *   label at a large font
 * @property hourHeight height of one hour
 * @property largeHourHeight height of one hour with text at [LARGE_FONT_SCALE] or more, so a block
 *   still holds a line of its title
 * @property labelEveryHours how many hours apart the hour labels are
 */
internal data class PlanningGridSizes(
    val timeColumn: Dp,
    val hourHeight: Dp,
    val largeHourHeight: Dp,
    val labelEveryHours: Int,
)

/** The measurements of the hour grids, Week and 3 days: their columns share the width. */
internal val HourGridSizes = PlanningGridSizes(46.dp, 33.dp, 33.dp * 1.45f, 2)

/**
 * An hour grid of [days] side by side, showing the appointments and events of [itemsByDay] at their
 * time, so the user sees how busy each day is. Medications have no hour and stay in the List.
 *
 * It opens at [nowMinute] when today is among the [days], else just before the first entry. Tapping
 * a block calls [onOpenInList] with the day the List shows and the keys of the entries it stands
 * for (see [listJump]). The day ends [gridEnd] above the bottom, so its last hours can scroll clear
 * of a floating button.
 *
 * @throws IllegalArgumentException if [days] is empty
 */
@Composable
internal fun PlanningGrid(
    view: PlanningView,
    days: List<LocalDate>,
    itemsByDay: Map<LocalDate, List<PlanningItem>>,
    sizes: PlanningGridSizes,
    today: LocalDate,
    zoneId: ZoneId,
    locale: Locale,
    nowMinute: Int,
    onOpenInList: (LocalDate, Set<String>) -> Unit,
    modifier: Modifier = Modifier,
    gridEnd: Dp = 0.dp,
) {
  require(days.isNotEmpty()) { "The grid needs at least one day" }
  val density = LocalDensity.current
  val fontScale = density.fontScale
  val hourHeight = if (fontScale >= LARGE_FONT_SCALE) sizes.largeHourHeight else sizes.hourHeight
  // A block is at least one line of its title tall
  val lineHeight = with(density) { MaterialTheme.typography.labelSmall.lineHeight.toDp() }
  val minMinutes = ((lineHeight + Spacing.xxs * 2) / hourHeight * 60).roundToInt()
  val lanes = maxLanes(view, fontScale)
  // A week's seven columns only fit the first letter of each day's name at a large font
  val narrowNames = view == PlanningView.WEEK && fontScale >= LARGE_FONT_SCALE
  val blocks =
      remember(itemsByDay, days, zoneId, lanes, minMinutes) {
        gridBlocks(itemsByDay, days, zoneId, lanes, minMinutes)
      }
  val formats = displayDateTimeFormats()
  val entryTime = formats.clockFormatter()
  val hours = (sizes.labelEveryHours until 24 step sizes.labelEveryHours).toList()
  val hourLabels =
      remember(formats.is24Hour, locale, hours) {
        val pattern = DateTimeFormatter.ofPattern(if (formats.is24Hour) "HH:mm" else "h a", locale)
        hours.map { LocalTime.of(it, 0).format(pattern) }
      }
  // The hours stay whole at a large font: the column is as wide as its widest label
  val labelStyle = MaterialTheme.typography.labelSmall
  val measurer = rememberTextMeasurer()
  val timeColumn =
      remember(hourLabels, labelStyle, density, sizes) {
        val widest = hourLabels.maxOf { measurer.measure(it, labelStyle).size.width }
        maxOf(sizes.timeColumn, with(density) { widest.toDp() } + Spacing.xxs * 2)
      }

  Column(modifier.testTag(C.Tag.planning_grid)) {
    Row(Modifier.fillMaxWidth().padding(vertical = Spacing.xs)) {
      Spacer(Modifier.width(timeColumn))
      days.forEach { day ->
        GridDayHeader(day, day == today, locale, narrowNames, Modifier.weight(1f))
      }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
      val visibleMinutes =
          if (constraints.hasBoundedHeight) (maxHeight / hourHeight * 60).toInt()
          else MINUTES_PER_DAY
      val opening = openingMinute(blocks, nowMinute.takeIf { today in days }, visibleMinutes)
      val openingPx = with(density) { (hourHeight * opening / 60f).roundToPx() }
      val scroll =
          rememberSaveable(days.first(), saver = ScrollState.Saver) { ScrollState(openingPx) }
      val lineColor = MaterialTheme.lakeColors.stone.cardBorder
      Row(
          Modifier.fillMaxWidth()
              .verticalScroll(scroll)
              .padding(bottom = gridEnd)
              .height(hourHeight * 24)
      ) {
        // The blocks say their times: the hours are only for the eye
        Box(Modifier.width(timeColumn).fillMaxHeight().clearAndSetSemantics {}) {
          hours.forEachIndexed { i, hour -> HourLabel(hourLabels[i], hourHeight * hour) }
        }
        days.forEach { day ->
          BoxWithConstraints(
              Modifier.weight(1f)
                  .fillMaxHeight()
                  .testTag(C.Tag.planningGridDay(day.toString()))
                  .drawBehind {
                    val step = hourHeight.toPx()
                    drawLine(lineColor, Offset.Zero, Offset(0f, size.height))
                    for (hour in 1 until 24) {
                      drawLine(lineColor, Offset(0f, step * hour), Offset(size.width, step * hour))
                    }
                  }
          ) {
            blocks
                .filter { it.date == day }
                .forEach { block ->
                  val laneWidth = maxWidth / block.lanes
                  GridBlock(
                      block,
                      entryTime,
                      zoneId,
                      onOpenInList,
                      Modifier.offset(
                              x = laneWidth * block.lane,
                              y = hourHeight * block.startMinute / 60f,
                          )
                          .size(laneWidth, hourHeight * (block.endMinute - block.startMinute) / 60f)
                          .padding(Spacing.xxs / 2),
                  )
                }
          }
        }
      }
    }
  }
}

/**
 * The name and number of [date] above its column, in the primary color when it is today. With
 * [narrowName], the name shrinks to its first letter, so it fits a week's narrow column.
 */
@Composable
private fun GridDayHeader(
    date: LocalDate,
    isToday: Boolean,
    locale: Locale,
    narrowName: Boolean,
    modifier: Modifier,
) {
  val todayText = stringResource(R.string.planning_today)
  val formatted = displayDateTimeFormats().date(date)
  val description = if (isToday) "$formatted, $todayText" else formatted
  val nameStyle = if (narrowName) TextStyle.NARROW_STANDALONE else TextStyle.SHORT
  val color =
      if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
  Column(
      modifier.clearAndSetSemantics {
        contentDescription = description
        heading()
      },
      horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Text(
        date.dayOfWeek.getDisplayName(nameStyle, locale),
        style = MaterialTheme.typography.bodySmall,
        color = color,
        maxLines = 1,
    )
    Text(
        String.format(Locale.ROOT, "%02d", date.dayOfMonth),
        style = MaterialTheme.typography.titleMedium,
        color = color,
    )
  }
}

/** The hour [text], centered on the grid line [top] from the top of the day. */
@Composable
private fun HourLabel(text: String, top: Dp) {
  Text(
      text,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
      maxLines = 1,
      modifier =
          Modifier.fillMaxWidth().layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            layout(placeable.width, placeable.height) {
              placeable.place(0, top.roundToPx() - placeable.height / 2)
            }
          },
  )
}

/** One entry, or the "+n" block for those that don't fit, which opens them in the List. */
@Composable
private fun GridBlock(
    block: PlanningGridBlock,
    entryTime: DateTimeFormatter,
    zoneId: ZoneId,
    onOpenInList: (LocalDate, Set<String>) -> Unit,
    modifier: Modifier,
) {
  val first = block.items.first()
  val date = block.date.toString()
  // An entry is read with the day it starts, which its times go with, even on the next day's column
  val day =
      displayDateTimeFormats().date(if (block.isMore) block.date else first.timing.dateIn(zoneId))
  val colors = MaterialTheme.colorScheme
  val isAppointment = first.source is PlanningSource.Appointment
  val (container, bar) =
      when {
        block.isMore -> colors.surface to colors.outline
        isAppointment -> colors.tertiaryContainer to colors.tertiary
        else -> colors.secondaryContainer to colors.secondary
      }
  val description =
      if (block.isMore) {
        pluralStringResource(
            R.plurals.planning_grid_more_description,
            block.items.size,
            block.items.size,
            day,
            block.items.joinToString { it.title },
        )
      } else {
        val timing = first.timing as PlanningTiming.Timed
        stringResource(
            R.string.planning_grid_entry,
            day,
            stringResource(
                if (isAppointment) R.string.planning_type_appointment
                else R.string.planning_type_event
            ),
            first.title,
            timing.instant.atZone(zoneId).format(entryTime),
            timing.endOrDefault().atZone(zoneId).format(entryTime),
        )
      }
  Surface(
      onClick = { listJump(block, zoneId).let { onOpenInList(it.date, it.keys) } },
      modifier =
          modifier
              .testTag(
                  if (block.isMore) C.Tag.planningGridMore(first.key, date)
                  else C.Tag.planningGridBlock(first.key, date)
              )
              .semantics { contentDescription = description },
      shape = MaterialTheme.shapes.extraSmall,
      color = container,
      border = if (block.isMore) BorderStroke(Dp.Hairline, bar) else null,
  ) {
    Row(Modifier.clearAndSetSemantics {}) {
      if (!block.isMore) Box(Modifier.width(Spacing.xxs).fillMaxHeight().background(bar))
      if (block.isMore) {
        BlockLabel(stringResource(R.string.planning_grid_more, block.items.size), whole = true)
      } else {
        BlockLabel(first.title, whole = false)
      }
    }
  }
}

/**
 * A block's one line of [text], or nothing when its lane is too narrow, so the block keeps only its
 * color: a "+n" needs its [whole] count, a title its first [MIN_TITLE_CHARACTERS] characters before
 * the ellipsis. TalkBack reads the block in full either way.
 */
@Composable
internal fun RowScope.BlockLabel(text: String, whole: Boolean) {
  val style = MaterialTheme.typography.labelSmall
  val measurer = rememberTextMeasurer()
  BoxWithConstraints(Modifier.weight(1f).padding(horizontal = Spacing.xxs)) {
    val needed =
        if (whole || text.length <= MIN_TITLE_CHARACTERS) text
        else text.take(MIN_TITLE_CHARACTERS) + "…"
    val fits =
        remember(needed, style, maxWidth, measurer) {
          measurer.measure(needed, style, maxLines = 1, softWrap = false).size.width <=
              constraints.maxWidth
        }
    if (fits) {
      Text(
          text,
          style = style,
          textAlign = if (whole) TextAlign.Center else TextAlign.Start,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.fillMaxWidth(),
      )
    }
  }
}

/** A title shows when this many of its first characters fit before the ellipsis. */
private const val MIN_TITLE_CHARACTERS = 3
