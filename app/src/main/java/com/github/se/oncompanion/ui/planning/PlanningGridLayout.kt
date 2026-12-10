// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.planning

import com.github.se.oncompanion.domain.planning.endOrDefault
import com.github.se.oncompanion.model.planning.PlanningItem
import com.github.se.oncompanion.model.planning.PlanningTiming
import com.github.se.oncompanion.ui.common.LARGE_FONT_SCALE
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.math.abs

/** Minutes in a day on the hour grid: the grid always draws 24 hours, clock changes included. */
internal const val MINUTES_PER_DAY = 24 * 60

/** Where the grid opens when no entry and no today tell it where to look: 08:00. */
private const val DEFAULT_OPENING_MINUTE = 8 * 60

/**
 * The part of an entry that falls on one day of the hour grid, in local minutes from 0 to
 * [MINUTES_PER_DAY].
 *
 * @property item the entry
 * @property date the day this part is drawn on
 * @property startMinute when it starts that day: 0 for the days after its first
 * @property endMinute when it ends that day: [MINUTES_PER_DAY] for the days before its last; never
 *   before [startMinute]
 */
internal data class PlanningDaySegment(
    val item: PlanningItem,
    val date: LocalDate,
    val startMinute: Int,
    val endMinute: Int,
)

/**
 * The parts of [item] on each day from [from] (included) to [until] (excluded), so an entry that
 * crosses midnight shows on both days. An entry without an end lasts [endOrDefault]. Entries with a
 * date only (medications) have no place on an hour grid and give none.
 *
 * Minutes are the local time in [zoneId]: on the night the clocks go back, the repeated hour shares
 * its minutes, and an end that reads earlier than the start ends with it.
 */
internal fun daySegments(
    item: PlanningItem,
    zoneId: ZoneId,
    from: LocalDate,
    until: LocalDate,
): List<PlanningDaySegment> {
  val timing = item.timing as? PlanningTiming.Timed ?: return emptyList()
  val start = timing.instant.atZone(zoneId)
  val end = timing.endOrDefault().atZone(zoneId)
  val endMinute = end.minuteOfDay()
  // An entry that ends at midnight has nothing on the next day. It always ends after it starts, so
  // that midnight is never the day it starts on
  val lastDay = if (endMinute == 0) end.toLocalDate().minusDays(1) else end.toLocalDate()
  val firstShown = maxOf(start.toLocalDate(), from)
  val lastShown = minOf(lastDay, until.minusDays(1))
  return generateSequence(firstShown) { it.plusDays(1) }
      .takeWhile { it <= lastShown }
      .map { day ->
        val dayStart = if (day == start.toLocalDate()) start.minuteOfDay() else 0
        val dayEnd = if (day == end.toLocalDate()) endMinute else MINUTES_PER_DAY
        PlanningDaySegment(item, day, dayStart, maxOf(dayStart, dayEnd))
      }
      .toList()
}

/**
 * One block of the hour grid: an entry's part of a day, or the "+n" block that stands for the
 * entries that don't fit beside the others.
 *
 * @property date the day it is drawn on
 * @property items the entry it shows, or the entries "+n" stands for, earliest first
 * @property startMinute top of the block, in local minutes of [date]
 * @property endMinute bottom of the block, in local minutes of [date]
 * @property lane its column among the overlapping blocks, from 0 at the left
 * @property lanes how many columns the overlapping blocks share the day's width in
 * @property isMore whether it is the "+n" block
 */
internal data class PlanningGridBlock(
    val date: LocalDate,
    val items: List<PlanningItem>,
    val startMinute: Int,
    val endMinute: Int,
    val lane: Int,
    val lanes: Int,
    val isMore: Boolean = false,
)

/**
 * The blocks to draw on each of [days], from the entries in [itemsByDay], placed so none covers
 * another.
 *
 * Overlapping entries sit side by side, in as few lanes as they need; back-to-back entries (one
 * ends as the next starts) share a lane. When a group of overlapping entries needs more than
 * [maxLanes], the last lane holds a "+n" block for the entries that don't fit, from the earliest
 * start to the latest end among them; the earliest entry always shows. With [maxLanes] at 1, any
 * overlap shows as one entry beside a "+n".
 *
 * A block is at least [minMinutes] tall (one line of text), and overlaps count with that height so
 * two short entries never draw over each other.
 */
internal fun gridBlocks(
    itemsByDay: Map<LocalDate, List<PlanningItem>>,
    days: List<LocalDate>,
    zoneId: ZoneId,
    maxLanes: Int,
    minMinutes: Int = 0,
): List<PlanningGridBlock> {
  if (days.isEmpty()) return emptyList()
  val from = days.first()
  val until = days.last().plusDays(1)
  return itemsByDay.values
      .flatten()
      .flatMap { daySegments(it, zoneId, from, until) }
      .map { it.withMinimum(minMinutes) }
      .groupBy { it.date }
      .flatMap { (_, segments) -> laneBlocks(segments, maxLanes) }
}

/**
 * How many entries the grid of [view] places side by side before it shows "+n", so each keeps room
 * for its title: 3 days hold 3 and a week's narrow columns 2, one fewer with [fontScale] at
 * [LARGE_FONT_SCALE] or more. Views without an hour grid get 1.
 */
internal fun maxLanes(view: PlanningView, fontScale: Float): Int {
  val large = fontScale >= LARGE_FONT_SCALE
  return when (view) {
    PlanningView.THREE_DAYS -> if (large) 2 else 3
    PlanningView.WEEK -> if (large) 1 else 2
    else -> 1
  }
}

/**
 * The minute the grid scrolls to when it opens: with today shown ([nowMinute] not null), the
 * current time a third of the way down the [visibleMinutes] on screen; else an hour before the
 * first entry of the [blocks]; else 08:00. It never scrolls past the end of the day.
 */
internal fun openingMinute(
    blocks: List<PlanningGridBlock>,
    nowMinute: Int?,
    visibleMinutes: Int,
): Int {
  val target =
      when {
        nowMinute != null -> nowMinute - visibleMinutes / 3
        blocks.isNotEmpty() -> blocks.minOf { it.startMinute } - 60
        else -> DEFAULT_OPENING_MINUTE
      }
  return target.coerceIn(0, maxOf(0, MINUTES_PER_DAY - visibleMinutes))
}

/**
 * What tapping [block] shows in the List: a day and the keys of the entries listed under it, their
 * start day. An entry that crosses midnight is listed under the day it starts, so its part on the
 * next day opens that day; a "+n" opens its own day when one of its entries starts on it.
 */
internal fun listJump(block: PlanningGridBlock, zoneId: ZoneId): PlanningListJump {
  val byStart = block.items.groupBy { it.timing.dateIn(zoneId) }
  val day = block.date.takeIf { it in byStart } ?: byStart.keys.min()
  return PlanningListJump(day, byStart.getValue(day).map { it.key }.toSet())
}

/**
 * Whether an appointment or event of [itemsByDay] shows on one of [days], counting an entry that
 * starts before them and runs into them, as the grid draws it. [days] holds at least one day, as a
 * grid does.
 */
internal fun hasGridEntries(
    itemsByDay: Map<LocalDate, List<PlanningItem>>,
    days: List<LocalDate>,
    zoneId: ZoneId,
): Boolean {
  val until = days.last().plusDays(1)
  return itemsByDay.values.any { items ->
    items.any { daySegments(it, zoneId, days.first(), until).isNotEmpty() }
  }
}

/**
 * The hour among [hours] whose label the time pill at [nowMinute] covers, the pill being
 * [coveredMinutes] tall, or null when it covers none: that label is left out rather than drawn
 * under the pill.
 */
internal fun coveredHour(hours: List<Int>, nowMinute: Int, coveredMinutes: Int): Int? =
    hours.firstOrNull {
      abs(it * 60 - nowMinute) < coveredMinutes
    }

private fun ZonedDateTime.minuteOfDay(): Int = hour * 60 + minute

private fun PlanningDaySegment.withMinimum(minMinutes: Int): PlanningDaySegment {
  val end = minOf(MINUTES_PER_DAY, maxOf(endMinute, startMinute + minMinutes))
  // A short entry late in the evening grows upward instead of past midnight
  return copy(startMinute = minOf(startMinute, maxOf(0, end - minMinutes)), endMinute = end)
}

/** The blocks of one day's [segments], group by group of overlapping entries. */
private fun laneBlocks(segments: List<PlanningDaySegment>, maxLanes: Int): List<PlanningGridBlock> {
  val sorted =
      segments.sortedWith(
          compareBy<PlanningDaySegment> { it.startMinute }
              .thenByDescending { it.endMinute }
              .thenBy { it.item.key }
      )
  val blocks = mutableListOf<PlanningGridBlock>()
  var group = mutableListOf<PlanningDaySegment>()
  var groupEnd = -1
  for (segment in sorted) {
    if (group.isNotEmpty() && segment.startMinute >= groupEnd) {
      blocks += groupBlocks(group, maxLanes)
      group = mutableListOf()
    }
    group += segment
    groupEnd = maxOf(groupEnd, segment.endMinute)
  }
  if (group.isNotEmpty()) blocks += groupBlocks(group, maxLanes)
  return blocks
}

/** The blocks of one group of overlapping [group] segments, sorted by start. */
private fun groupBlocks(
    group: List<PlanningDaySegment>,
    maxLanes: Int,
): List<PlanningGridBlock> {
  // Each segment goes in the first lane free when it starts
  val laneEnds = mutableListOf<Int>()
  val laneOf = group.map { segment ->
    val free = laneEnds.indexOfFirst { it <= segment.startMinute }
    val lane = if (free >= 0) free else laneEnds.size.also { laneEnds += 0 }
    laneEnds[lane] = segment.endMinute
    lane
  }
  if (laneEnds.size <= maxLanes) {
    return group.mapIndexed { i, segment -> segment.block(laneOf[i], laneEnds.size) }
  }
  val shownLanes = maxOf(maxLanes - 1, 1)
  val lanes = shownLanes + 1
  val beyond = group.indices.filter { laneOf[it] >= maxLanes }
  // The last lane keeps its entries outside the moments that need more lanes than the cap
  val hidden =
      group.indices.filter { i ->
        laneOf[i] >= maxLanes ||
            (laneOf[i] == shownLanes && beyond.any { group[it].overlaps(group[i]) })
      }
  val shown = group.indices - hidden.toSet()
  return (shown.map { group[it].block(laneOf[it], lanes) } +
          moreBlocks(hidden.map { group[it] }, shownLanes, lanes))
      .sortedBy { it.startMinute }
}

/** One "+n" per run of overlapping [hidden] segments, so a "+n" never spans empty hours. */
private fun moreBlocks(
    hidden: List<PlanningDaySegment>,
    lane: Int,
    lanes: Int,
): List<PlanningGridBlock> {
  val runs = mutableListOf<MutableList<PlanningDaySegment>>()
  var runEnd = -1
  for (segment in hidden.sortedBy { it.startMinute }) {
    if (segment.startMinute >= runEnd) runs += mutableListOf<PlanningDaySegment>()
    runs.last() += segment
    runEnd = maxOf(runEnd, segment.endMinute)
  }
  return runs.map { run ->
    PlanningGridBlock(
        date = run.first().date,
        items = run.map { it.item },
        startMinute = run.minOf { it.startMinute },
        endMinute = run.maxOf { it.endMinute },
        lane = lane,
        lanes = lanes,
        isMore = true,
    )
  }
}

private fun PlanningDaySegment.overlaps(other: PlanningDaySegment) =
    startMinute < other.endMinute && other.startMinute < endMinute

private fun PlanningDaySegment.block(lane: Int, lanes: Int) =
    PlanningGridBlock(date, listOf(item), startMinute, endMinute, lane, lanes)
