// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.planning

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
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
import com.github.se.oncompanion.ui.theme.full
import com.github.se.oncompanion.ui.theme.lakeColors
import java.time.Instant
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
 * With [today] among the [days], a line marks [now] across the days, with its time in a pill, and
 * the grid opens around it; else it opens just before the first entry. The days before [today] and
 * today's hours before [now] are shaded, entries that are over are muted and the one happening now
 * is outlined in the primary color, as the List's rows say ([statusAt]). Tapping a block calls
 * [onOpenInList] with the day the List shows and the keys of the entries it stands for (see
 * [listJump]). The day ends [gridEnd] above the bottom, so its last hours can scroll clear of a
 * floating button. The [overlay] lies over the day columns on screen, beside the hours, so it never
 * covers the pill of the time.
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
    now: Instant,
    onOpenInList: (LocalDate, Set<String>) -> Unit,
    modifier: Modifier = Modifier,
    gridEnd: Dp = 0.dp,
    overlay: @Composable BoxScope.() -> Unit = {},
) {
  require(days.isNotEmpty()) { "The grid needs at least one day" }
  val density = LocalDensity.current
  val fontScale = density.fontScale
  val hourHeight = if (fontScale >= LARGE_FONT_SCALE) sizes.largeHourHeight else sizes.hourHeight
  // A block is at least one line of its title tall
  val lineHeight = with(density) { MaterialTheme.typography.labelSmall.lineHeight.toDp() }
  val minMinutes = ((lineHeight + Spacing.xxs * 2) / hourHeight * 60).roundToInt()
  val lanes = maxLanes(view, fontScale)
  val nameStyle = if (view == PlanningView.WEEK) weekDayNameStyle(fontScale) else TextStyle.SHORT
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
  // The time pill is as wide as the widest time of day, so the column doesn't change each minute
  val pillTimes =
      remember(entryTime) { NOW_PILL_SAMPLES.map { LocalTime.of(it, 58).format(entryTime) } }
  val timeColumn =
      remember(hourLabels, pillTimes, labelStyle, density, sizes) {
        val widest = hourLabels.maxOf { measurer.measure(it, labelStyle).size.width }
        val widestPill = pillTimes.maxOf { measurer.measure(it, labelStyle).size.width }
        with(density) {
          maxOf(
              sizes.timeColumn,
              widest.toDp() + Spacing.xxs * 2,
              widestPill.toDp() + NowPillPadding * 2 + Spacing.xxs,
          )
        }
      }
  val local = now.atZone(zoneId)
  val nowMinute = local.hour * 60 + local.minute
  val todayIndex = days.indexOf(today)
  val showsNow = todayIndex >= 0
  // The pill, one line of text tall like the shortest block, hides the hour label it would cover
  val coveredHour = if (showsNow) coveredHour(hours, nowMinute, minMinutes) else null

  Column(modifier.testTag(C.Tag.planning_grid)) {
    Row(Modifier.fillMaxWidth().padding(vertical = Spacing.xs)) {
      Spacer(Modifier.width(timeColumn))
      days.forEach { day ->
        GridDayHeader(day, day == today, locale, nameStyle, Modifier.weight(1f))
      }
    }
    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
      val visibleMinutes =
          if (constraints.hasBoundedHeight) (maxHeight / hourHeight * 60).toInt()
          else MINUTES_PER_DAY
      val opening = openingMinute(blocks, nowMinute.takeIf { showsNow }, visibleMinutes)
      val openingPx = with(density) { (hourHeight * opening / 60f).roundToPx() }
      val scroll =
          rememberSaveable(days.first(), saver = ScrollState.Saver) { ScrollState(openingPx) }
      val lineColor = MaterialTheme.lakeColors.stone.cardBorder
      val colors = MaterialTheme.colorScheme
      val shade = colors.onSurface.copy(alpha = SHADE_ALPHA)
      val todayTint = colors.primary.copy(alpha = TODAY_TINT_ALPHA)
      Box(
          Modifier.fillMaxWidth()
              .verticalScroll(scroll)
              .padding(bottom = gridEnd)
              .height(hourHeight * 24)
      ) {
        Row(Modifier.fillMaxSize()) {
          // The blocks say their times: the hours are only for the eye
          Box(Modifier.width(timeColumn).fillMaxHeight().clearAndSetSemantics {}) {
            hours.forEachIndexed { i, hour ->
              if (hour != coveredHour) HourLabel(hourLabels[i], hourHeight * hour)
            }
          }
          days.forEach { day ->
            BoxWithConstraints(
                Modifier.weight(1f)
                    .fillMaxHeight()
                    .testTag(C.Tag.planningGridDay(day.toString()))
                    .drawBehind {
                      val step = hourHeight.toPx()
                      // Past days are shaded; today is tinted, and shaded up to now
                      when {
                        day < today -> drawRect(shade)
                        day == today -> {
                          drawRect(todayTint)
                          drawRect(shade, size = Size(size.width, step * nowMinute / 60f))
                        }
                      }
                      drawLine(lineColor, Offset.Zero, Offset(0f, size.height))
                      for (hour in 1 until 24) {
                        drawLine(
                            lineColor,
                            Offset(0f, step * hour),
                            Offset(size.width, step * hour),
                        )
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
                        now,
                        onOpenInList,
                        Modifier.offset(
                                x = laneWidth * block.lane,
                                y = hourHeight * block.startMinute / 60f,
                            )
                            .size(
                                laneWidth,
                                hourHeight * (block.endMinute - block.startMinute) / 60f,
                            )
                            .padding(Spacing.xxs / 2),
                    )
                  }
            }
          }
        }
        if (showsNow) {
          NowMarker(
              time = now.atZone(zoneId).format(entryTime),
              top = hourHeight * nowMinute / 60f,
              timeColumn = timeColumn,
              todayIndex = todayIndex,
              dayCount = days.size,
          )
        }
      }
      Box(Modifier.matchParentSize().padding(start = timeColumn), content = overlay)
    }
  }
}

/**
 * The current moment over the grid, [top] from the start of the day: a thin line across the days,
 * thicker over today's column (the [todayIndex]th of [dayCount], after the [timeColumn]), a dot
 * where today's column starts, and the [time] in a pill at the end of the hours column. When today
 * is the first column, the pill meets the start of its line and there is no dot. Only for the eye:
 * the blocks say whether they are past or happening now.
 */
@Composable
private fun BoxScope.NowMarker(
    time: String,
    top: Dp,
    timeColumn: Dp,
    todayIndex: Int,
    dayCount: Int,
) {
  val primary = MaterialTheme.colorScheme.primary
  BoxWithConstraints(Modifier.matchParentSize()) {
    val column = (maxWidth - timeColumn) / dayCount
    val todayStart = timeColumn + column * todayIndex
    Canvas(Modifier.fillMaxSize()) {
      val y = top.toPx()
      drawLine(
          primary.copy(alpha = NOW_LINE_ALPHA),
          Offset(timeColumn.toPx(), y),
          Offset(size.width, y),
          strokeWidth = NowLine.toPx(),
      )
      drawLine(
          primary,
          Offset(todayStart.toPx(), y),
          Offset((todayStart + column).toPx(), y),
          strokeWidth = NowTodayLine.toPx(),
      )
      // Beside the pill, the dot would hide under it
      if (todayIndex > 0) {
        val center = Offset(todayStart.toPx(), y)
        drawCircle(primary.copy(alpha = NOW_HALO_ALPHA), NowHalo.toPx() / 2, center)
        drawCircle(primary, NowDot.toPx() / 2, center)
      }
    }
    Text(
        time,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onPrimary,
        maxLines = 1,
        softWrap = false,
        modifier =
            Modifier.layout { measurable, constraints ->
                  val placeable = measurable.measure(constraints.copy(minWidth = 0))
                  layout(placeable.width, placeable.height) {
                    // Its end meets the end of the hours column, centered on the line, but never
                    // past the start or the end of the day, where the scroll would cut it
                    val y = top.roundToPx() - placeable.height / 2
                    placeable.place(
                        timeColumn.roundToPx() - placeable.width,
                        y.coerceIn(0, maxOf(0, constraints.maxHeight - placeable.height)),
                    )
                  }
                }
                .testTag(C.Tag.planning_grid_now)
                .clearAndSetSemantics {}
                .background(primary, MaterialTheme.shapes.full)
                .padding(horizontal = NowPillPadding, vertical = Spacing.xxs),
    )
  }
}

/**
 * The name and number of [date] above its column. Today's name is in the primary color and its
 * number in a primary disc, so today stands out in the row (design: M3, "Planning · Week ·
 * Overlapping entries"). The name is written in [nameStyle].
 */
@Composable
private fun GridDayHeader(
    date: LocalDate,
    isToday: Boolean,
    locale: Locale,
    nameStyle: TextStyle,
    modifier: Modifier,
) {
  val todayText = stringResource(R.string.planning_today)
  val formatted = displayDateTimeFormats().date(date)
  val description = if (isToday) "$formatted, $todayText" else formatted
  val colors = MaterialTheme.colorScheme
  val color = if (isToday) colors.primary else colors.onSurface
  Column(
      modifier.clearAndSetSemantics {
        contentDescription = description
        heading()
        testTag = C.Tag.planningGridDayHeader(date.toString())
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
        // The disc stays round and grows with the font, keeping a margin around the number
        if (isToday)
            Modifier.background(colors.primary, MaterialTheme.shapes.full)
                .roundAtLeast(TodayDisc)
                .padding(Spacing.xxs)
        else Modifier,
        style = MaterialTheme.typography.titleMedium,
        color = if (isToday) colors.onPrimary else color,
        maxLines = 1,
    )
  }
}

/**
 * Centers the content in a square as wide as its longer side, at least [size] wide, and never wider
 * than the room it has: in a week's narrow column at a large font, the disc stops at the column's
 * edges rather than covering the next day's number.
 */
private fun Modifier.roundAtLeast(size: Dp): Modifier = layout { measurable, constraints ->
  val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
  val side =
      maxOf(placeable.width, placeable.height, size.roundToPx()).coerceAtMost(constraints.maxWidth)
  layout(side, side) {
    placeable.place((side - placeable.width) / 2, (side - placeable.height) / 2)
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
    now: Instant,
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
  // A "+n" has no state of its own: it keeps its outlined style
  val status =
      if (block.isMore) null else (first.timing as PlanningTiming.Timed).statusAt(now, zoneId)
  val style =
      when {
        block.isMore -> BlockStyle(colors.surface, colors.onSurface, colors.outline)
        status == PlanningStatus.PAST ->
            BlockStyle(colors.surfaceContainerHigh, colors.onSurfaceVariant, colors.outline)
        status == PlanningStatus.HAPPENING_NOW ->
            BlockStyle(colors.primaryContainer, colors.onPrimaryContainer, colors.primary)
        isAppointment ->
            BlockStyle(colors.tertiaryContainer, colors.onTertiaryContainer, colors.tertiary)
        else -> BlockStyle(colors.secondaryContainer, colors.onSecondaryContainer, colors.secondary)
      }
  val stateText =
      when (status) {
        PlanningStatus.PAST -> stringResource(R.string.planning_grid_past)
        PlanningStatus.HAPPENING_NOW -> stringResource(R.string.planning_happening_now)
        else -> null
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
  val read =
      stateText?.let { stringResource(R.string.planning_grid_entry_state, description, it) }
          ?: description
  Surface(
      onClick = { listJump(block, zoneId).let { onOpenInList(it.date, it.keys) } },
      modifier =
          modifier
              .testTag(
                  if (block.isMore) C.Tag.planningGridMore(first.key, date)
                  else C.Tag.planningGridBlock(first.key, date)
              )
              .semantics { contentDescription = read },
      shape = MaterialTheme.shapes.extraSmall,
      color = style.container,
      contentColor = style.content,
      border =
          when {
            block.isMore -> BorderStroke(Dp.Hairline, style.bar)
            status == PlanningStatus.HAPPENING_NOW -> BorderStroke(NowBorder, style.bar)
            else -> null
          },
  ) {
    Row(Modifier.clearAndSetSemantics {}) {
      if (!block.isMore) Box(Modifier.width(Spacing.xxs).fillMaxHeight().background(style.bar))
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

/**
 * The colors of a grid block: its [container], its title's [content] color and its kind [bar] (also
 * the border of a "+n" or of an entry happening now).
 */
private data class BlockStyle(val container: Color, val content: Color, val bar: Color)

/**
 * How the current moment and the past are drawn: the opacity of the shade (on-surface) over past
 * days and today's past hours, of today's tint (primary), of the now line over the days other than
 * today and of the halo around its dot; then their sizes.
 */
private const val SHADE_ALPHA = 0.05f
private const val TODAY_TINT_ALPHA = 0.06f
private const val NOW_LINE_ALPHA = 0.45f
private const val NOW_HALO_ALPHA = 0.2f
// Sizes of the now line, its dot, the border of the entry happening now and the pill's padding
private val NowLine = 1.dp
private val NowTodayLine = 2.5.dp
private val NowDot = 10.dp
private val NowHalo = 18.dp
private val NowBorder = 2.dp
private val NowPillPadding = Spacing.xs + Spacing.xxs

/** The smallest the disc behind today's number gets, at the normal font. */
private val TodayDisc = 28.dp

/** Hours whose times are the widest in 24 h and in 12 h clocks (22:58 and 10:58 PM). */
private val NOW_PILL_SAMPLES = listOf(22, 10)

/**
 * How a day's name is written when a week's seven days sit side by side, in the week's columns and
 * in the List's day strip: short ("Mon"), or only its first letter ("M") at a large font, where the
 * short name no longer fits and would break inside the word.
 */
internal fun weekDayNameStyle(fontScale: Float): TextStyle =
    if (fontScale >= LARGE_FONT_SCALE) TextStyle.NARROW_STANDALONE else TextStyle.SHORT
