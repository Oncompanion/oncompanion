// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.planning

import com.github.se.oncompanion.domain.planning.endOrDefault
import com.github.se.oncompanion.model.planning.PlanningTiming
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** What an appointment or event's row says about where it stands now. */
sealed interface PlanningRowStatus {
  /** On a later day: the row shows its detail only. */
  data object Later : PlanningRowStatus

  /** Later today, in less than an hour: "In 25 min". */
  data class InMinutes(val minutes: Long) : PlanningRowStatus

  /** Later today, in an hour or more, whole hours rounded down: "In 2 h". */
  data class InHours(val hours: Long) : PlanningRowStatus

  /**
   * Under way: "Happening now · until 15:00". An event over several days says which day it ends:
   * "until Wed 10:00" within the week, "until Nov 25 10:00" from a week on, so a weekday never
   * reads as this week's when it is next week's.
   */
  data class HappeningNow(val until: Instant, val endDay: EndDay = EndDay.TODAY) : PlanningRowStatus

  /** Over: the row is muted. */
  data object Past : PlanningRowStatus
}

/** When an entry under way ends, seen from today: it decides how its row names that day. */
enum class EndDay {
  /** Today: its time is enough. */
  TODAY,
  /** In the next 6 days: its weekday is enough. */
  THIS_WEEK,
  /** A week or more away: its date. */
  LATER,
}

/**
 * The row's status at [now], from [statusAt] (so "today", the end and the 1 h default are the same
 * as everywhere else). A start less than a minute away still says "In 1 min".
 */
fun PlanningTiming.Timed.rowStatus(now: Instant, zoneId: ZoneId): PlanningRowStatus =
    when (statusAt(now, zoneId)) {
      PlanningStatus.UPCOMING -> PlanningRowStatus.Later
      PlanningStatus.TODAY -> {
        val untilStart = Duration.between(now, instant)
        if (untilStart < Duration.ofHours(1))
            PlanningRowStatus.InMinutes(untilStart.toMinutes().coerceAtLeast(1))
        else PlanningRowStatus.InHours(untilStart.toHours())
      }
      PlanningStatus.HAPPENING_NOW -> {
        val end = endOrDefault()
        val days =
            ChronoUnit.DAYS.between(
                now.atZone(zoneId).toLocalDate(),
                end.atZone(zoneId).toLocalDate(),
            )
        val endDay =
            when {
              days < 1 -> EndDay.TODAY
              days < DAYS_IN_A_WEEK -> EndDay.THIS_WEEK
              else -> EndDay.LATER
            }
        PlanningRowStatus.HappeningNow(end, endDay)
      }
      PlanningStatus.PAST -> PlanningRowStatus.Past
    }

private const val DAYS_IN_A_WEEK = 7L
