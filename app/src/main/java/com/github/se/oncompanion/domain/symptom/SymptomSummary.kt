// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.symptom

import com.github.se.oncompanion.model.appointment.Appointment
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomType
import java.time.Instant
import java.time.LocalDate

/** Which days a symptoms summary covers, as the patient chooses them in its period sheet. */
sealed interface SummaryPeriod {

  /**
   * Since the appointment before the one the summary is for, or before now: the default, so the
   * summary is ready to show at an appointment.
   */
  data object SinceLastAppointment : SummaryPeriod

  /** Today and the 6 days before it. */
  data object LastSevenDays : SummaryPeriod

  /** Today and the 29 days before it. */
  data object LastThirtyDays : SummaryPeriod

  /**
   * The days the patient picked.
   *
   * @property start the first day, included
   * @property end the last day, included
   */
  data class Dates(val start: LocalDate, val end: LocalDate) : SummaryPeriod
}

/**
 * The days and times a [SummaryPeriod] covers, worked out on a given day.
 *
 * @property period what it covers: the period chosen, or [SummaryPeriod.LastThirtyDays] when "since
 *   my last appointment" was chosen but there is no previous appointment
 * @property firstDay the first day covered, in the phone's time zone
 * @property lastDay the last day covered, in the phone's time zone
 * @property from the first moment covered, included: the previous appointment's time, or the
 *   [firstDay]'s midnight
 * @property until the end, excluded: the time of an appointment that has already started, or the
 *   midnight after the chosen days; `null` when the period runs up to now
 * @property previousAppointment the appointment the period starts at, for
 *   [SummaryPeriod.SinceLastAppointment]
 * @property isLimited whether the period was cut to its last [GenerateAppointmentSummary.MAX_DAYS]
 *   days, so the screen can say so
 */
data class SummaryRange(
    val period: SummaryPeriod,
    val firstDay: LocalDate,
    val lastDay: LocalDate,
    val from: Instant,
    val until: Instant?,
    val previousAppointment: Appointment? = null,
    val isLimited: Boolean = false,
) {
  /** Whether something that happened at [instant] belongs to the period. */
  operator fun contains(instant: Instant): Boolean =
      !instant.isBefore(from) && (until == null || instant.isBefore(until))
}

/**
 * One symptom of the summary, with what was logged about it in the period. An entry with several
 * symptoms counts once for each of them.
 *
 * @property type the symptom
 * @property otherName for [SymptomType.OTHER], the name the patient gave it, as first written in
 *   the period; `null` otherwise, or for an "Other" saved before it could be named
 * @property count how many entries of the period name it
 * @property firstDay the day of its first entry
 * @property lastDay the day of its last entry
 * @property strengths the strongest and the last strength it was given, `null` if none was
 * @property lastLoggedAt when it was last logged, to order the symptoms logged equally often
 */
data class SummarySymptom(
    val type: SymptomType,
    val otherName: String?,
    val count: Int,
    val firstDay: LocalDate,
    val lastDay: LocalDate,
    val strengths: SummaryStrengths?,
    val lastLoggedAt: Instant,
)

/**
 * The strengths a symptom was given over the period, as entered.
 *
 * @property highest the strongest
 * @property latest the last one given
 */
data class SummaryStrengths(val highest: Int, val latest: Int)

/**
 * One day of the summary's chart "How hard each day felt".
 *
 * @property date the day, in the phone's time zone
 * @property strongest the strongest strength logged that day, `null` if none was given
 * @property hasEntries whether something was logged that day: without a [strongest] strength the
 *   chart shows a dot, so a day logged without one isn't mistaken for a day without symptoms
 */
data class SummaryDay(val date: LocalDate, val strongest: Int?, val hasEntries: Boolean)

/**
 * What the patient logged over a period, for them to show their doctor. It only counts and lists
 * the entries: it never interprets a symptom or flags a value.
 *
 * @property appointment the appointment the summary is for, `null` when it was opened from the
 *   journal (or the appointment was deleted)
 * @property range the days it covers
 * @property choices the periods the period sheet offers, each with its days: since the last
 *   appointment (only when there is a previous appointment), the last 7 days and the last 30 days
 * @property symptoms each symptom logged in the period, the most often logged first and, among
 *   those logged as often, the most recently logged first
 * @property days every day of the period, oldest first, for the chart
 * @property entries the entries of the period, oldest first
 */
data class SymptomSummary(
    val appointment: Appointment?,
    val range: SummaryRange,
    val choices: List<SummaryRange>,
    val symptoms: List<SummarySymptom>,
    val days: List<SummaryDay>,
    val entries: List<SymptomEntry>,
)
