// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.overview

import com.github.se.oncompanion.model.planning.PlanningItem
import com.github.se.oncompanion.model.planning.PlanningSource
import com.github.se.oncompanion.model.planning.PlanningTiming
import java.time.Duration
import java.time.Instant

/** How long before an appointment starts its symptoms summary card shows. */
internal val SUMMARY_CARD_BEFORE: Duration = Duration.ofHours(1)

/** How long after an appointment starts its symptoms summary card still shows. */
internal val SUMMARY_CARD_AFTER: Duration = Duration.ofHours(2)

/**
 * The appointment whose symptoms summary the Overview offers to open, so the patient has it at hand
 * in the waiting room or in front of their doctor.
 *
 * @property appointmentId the appointment the summary is for, to open it or dismiss the card
 * @property title what the appointment is, as the patient entered it
 */
data class SummaryCard(val appointmentId: String, val title: String)

/**
 * The card for the appointment of [planned] whose window holds [now]: from [SUMMARY_CARD_BEFORE]
 * its start until [SUMMARY_CARD_AFTER] it. With several, the next one to start, or else the one
 * that started last. One the patient dismissed, in [dismissed], never shows again. `null` when
 * there is none. In instants, so the clocks changing never moves the window.
 */
internal fun summaryCardOf(
    planned: List<PlanningItem>,
    now: Instant,
    dismissed: Set<String>,
): SummaryCard? {
  val inWindow =
      appointmentsOf(planned).filter { (id, _, start) ->
        !now.isBefore(start - SUMMARY_CARD_BEFORE) &&
            now.isBefore(start + SUMMARY_CARD_AFTER) &&
            id !in dismissed
      }
  val (upcoming, started) = inWindow.partition { (_, _, start) -> start.isAfter(now) }
  val chosen = upcoming.minByOrNull { it.third } ?: started.maxByOrNull { it.third }
  return chosen?.let { (id, title) -> SummaryCard(id, title) }
}

/** The moments [planned]'s summary cards appear and disappear, so the Overview refreshes then. */
internal fun summaryCardChanges(planned: List<PlanningItem>): List<Instant> =
    appointmentsOf(planned).flatMap { (_, _, start) ->
      listOf(start - SUMMARY_CARD_BEFORE, start + SUMMARY_CARD_AFTER)
    }

/** The appointments of [planned], with their ID, title and start: the only entries with a card. */
private fun appointmentsOf(planned: List<PlanningItem>): List<Triple<String, String, Instant>> =
    planned.mapNotNull { item ->
      val timing = item.timing as? PlanningTiming.Timed ?: return@mapNotNull null
      val source = item.source as? PlanningSource.Appointment ?: return@mapNotNull null
      Triple(source.appointmentId, item.title, timing.instant)
    }
