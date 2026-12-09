// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.planning

import com.github.se.oncompanion.model.planning.PlanningItem
import com.github.se.oncompanion.model.planning.PlanningSource
import java.time.LocalDate

/**
 * What a day of the Month grid marks under its number: how many appointments and events start that
 * day. Medications get no mark: the day's rows under the grid list them.
 *
 * @property appointments the appointments starting that day
 * @property events the confirmed events starting that day
 */
internal data class MonthDayMarks(val appointments: Int, val events: Int)

/** The [MonthDayMarks] of a day whose entries are [items]. */
internal fun monthDayMarks(items: List<PlanningItem>): MonthDayMarks =
    MonthDayMarks(
        appointments = items.count { it.source is PlanningSource.Appointment },
        events = items.count { it.source is PlanningSource.Event },
    )

/**
 * The rows of a month's grid: the whole weeks, Monday to Sunday, that hold a day of [period]'s
 * month, so the first and last rows show days of the months around it. A day after 31 December 9999
 * is `null`: the grid leaves its cell empty.
 *
 * @throws IllegalArgumentException if [period] isn't a [PlanningView.MONTH]
 */
internal fun monthWeeks(period: PlanningPeriod): List<List<LocalDate?>> {
  require(period.view == PlanningView.MONTH) { "Only a month has a month grid" }
  return generateSequence(period.loadStart) { it.plusDays(1) }
      .takeWhile { it < period.loadEnd }
      .map { day -> day.takeIf(PlanningDates::isSupported) }
      .chunked(DAYS_PER_WEEK)
      .toList()
}

private const val DAYS_PER_WEEK = 7
