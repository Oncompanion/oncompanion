// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.symptom

import com.github.se.oncompanion.model.appointment.Appointment
import com.github.se.oncompanion.model.appointment.AppointmentRepository
import com.github.se.oncompanion.model.appointment.AppointmentRepositoryProvider
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomRepository
import com.github.se.oncompanion.model.symptom.SymptomRepositoryProvider
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.model.symptom.sameName
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * Gathers the symptoms a patient logged over a period into a [SymptomSummary], so they can show
 * their doctor how they have been. It combines their symptoms and appointments, both read from the
 * phone's cache when offline: by default the period starts at the previous appointment.
 *
 * @param clock the current time and the phone's time zone, in which the days are counted
 */
class GenerateAppointmentSummary(
    private val symptomRepository: SymptomRepository = SymptomRepositoryProvider.repository,
    private val appointmentRepository: AppointmentRepository =
        AppointmentRepositoryProvider.repository,
    private val clock: Clock = Clock.systemDefaultZone(),
) {

  /**
   * Emits the summary of [ownerUid]'s symptoms for the appointment [appointmentId] (`null` when
   * opened from the journal) over the latest of [period], then again whenever the symptoms, the
   * appointments or the period change. Read failures propagate through the flow.
   */
  operator fun invoke(
      ownerUid: String,
      appointmentId: String?,
      period: Flow<SummaryPeriod>,
  ): Flow<SymptomSummary> =
      combine(
          symptomRepository.observeSymptoms(ownerUid),
          appointmentRepository.observeAppointments(ownerUid),
          period,
      ) { symptoms, appointments, chosen ->
        summaryOf(symptoms, appointments, appointmentId, chosen, clock.instant(), clock.zone)
      }

  companion object {
    /** The most days a summary covers, so its chart keeps one readable bar per day. */
    const val MAX_DAYS = 90L
  }
}

/**
 * The summary of [symptoms] over [period], seen at [now] in [zone], for the appointment
 * [appointmentId] among [appointments].
 */
internal fun summaryOf(
    symptoms: List<SymptomEntry>,
    appointments: List<Appointment>,
    appointmentId: String?,
    period: SummaryPeriod,
    now: Instant,
    zone: ZoneId,
): SymptomSummary {
  val appointment = appointmentId?.let { id -> appointments.firstOrNull { it.id == id } }
  val rangeOf = { chosen: SummaryPeriod -> rangeOf(chosen, appointments, appointment, now, zone) }
  val range = rangeOf(period)
  // Oldest first; the ID orders two entries logged at the same time the same way every time
  val entries =
      symptoms
          .filter { it.occurredAt in range }
          .sortedWith(compareBy<SymptomEntry> { it.occurredAt }.thenBy { it.id })
  return SymptomSummary(
      appointment = appointment,
      range = range,
      choices =
          listOfNotNull(
              sinceLastAppointment(appointments, appointment, now, zone),
              rangeOf(SummaryPeriod.LastSevenDays),
              rangeOf(SummaryPeriod.LastThirtyDays),
          ),
      symptoms = symptomsOf(entries, zone),
      days = daysOf(entries, range, zone),
      entries = entries,
  )
}

/** The days and times [period] covers, at [now] in [zone], for [appointment] if any. */
private fun rangeOf(
    period: SummaryPeriod,
    appointments: List<Appointment>,
    appointment: Appointment?,
    now: Instant,
    zone: ZoneId,
): SummaryRange {
  val today = now.atZone(zone).toLocalDate()
  return when (period) {
    // Without a previous appointment, the 30 days up to the end of today, or up to the appointment
    // if past
    SummaryPeriod.SinceLastAppointment ->
        sinceLastAppointment(appointments, appointment, now, zone)
            ?: pastStart(appointment, now).let { until ->
              val lastDay = until?.atZone(zone)?.toLocalDate() ?: today
              lastDays(SummaryPeriod.LastThirtyDays, THIRTY_DAYS, lastDay, zone, until)
            }
    SummaryPeriod.LastSevenDays -> lastDays(period, SEVEN_DAYS, today, zone)
    SummaryPeriod.LastThirtyDays -> lastDays(period, THIRTY_DAYS, today, zone)
    is SummaryPeriod.Dates -> datesOf(period, today, zone)
  }
}

/**
 * Since the appointment before [appointment] (or before now, without one): up to the end of today,
 * or up to [appointment] once it has started. `null` when there is no previous appointment. Any
 * appointment counts, whatever its type.
 */
private fun sinceLastAppointment(
    appointments: List<Appointment>,
    appointment: Appointment?,
    now: Instant,
    zone: ZoneId,
): SummaryRange? {
  val until = pastStart(appointment, now)
  val end = until ?: now
  val previous =
      appointments
          .filter { it.id != appointment?.id && it.scheduledAt.isBefore(end) }
          .maxByOrNull { it.scheduledAt } ?: return null
  val lastDay = end.atZone(zone).toLocalDate()
  // A previous appointment long ago would squeeze the chart: the period keeps its last days
  val earliest = lastDay.minusDays(GenerateAppointmentSummary.MAX_DAYS - 1)
  val isLimited = previous.scheduledAt.isBefore(earliest.atStartOfDay(zone).toInstant())
  return SummaryRange(
      period = SummaryPeriod.SinceLastAppointment,
      firstDay = if (isLimited) earliest else previous.scheduledAt.atZone(zone).toLocalDate(),
      lastDay = lastDay,
      from = if (isLimited) earliest.atStartOfDay(zone).toInstant() else previous.scheduledAt,
      until = until ?: midnightAfter(lastDay, zone),
      previousAppointment = previous,
      isLimited = isLimited,
  )
}

/** When [appointment] started, if it has by [now]: a summary for it ends there. */
private fun pastStart(appointment: Appointment?, now: Instant): Instant? =
    appointment?.scheduledAt?.takeIf { it.isBefore(now) }

/**
 * [lastDay] and the [count] − 1 days before it, from midnight, as [period]: up to [until] if given,
 * or to the end of [lastDay].
 */
private fun lastDays(
    period: SummaryPeriod,
    count: Long,
    lastDay: LocalDate,
    zone: ZoneId,
    until: Instant? = null,
) =
    lastDay.minusDays(count - 1).let { firstDay ->
      SummaryRange(
          period = period,
          firstDay = firstDay,
          lastDay = lastDay,
          from = firstDay.atStartOfDay(zone).toInstant(),
          until = until ?: midnightAfter(lastDay, zone),
      )
    }

/**
 * The end of [day], where a period that isn't cut by a past appointment ends, rather than at the
 * time the summary is computed. An entry dated later today is kept on purpose: a caregiver's phone
 * may be a few minutes ahead ([SymptomEntry.MAX_CLOCK_DRIFT]), and ending at the viewer's clock
 * would hide the entry they just added while the summary is shown to the doctor. An entry dated
 * tomorrow is left out, so the counts and the entries match the chart's days.
 */
private fun midnightAfter(day: LocalDate, zone: ZoneId): Instant =
    day.plusDays(1).atStartOfDay(zone).toInstant()

/**
 * The days the patient picked, both included. Its last day is at most [today], and it covers at
 * most [GenerateAppointmentSummary.MAX_DAYS] days, its last ones.
 */
private fun datesOf(period: SummaryPeriod.Dates, today: LocalDate, zone: ZoneId): SummaryRange {
  val lastDay = minOf(period.end, today)
  val earliest = lastDay.minusDays(GenerateAppointmentSummary.MAX_DAYS - 1)
  val firstDay = maxOf(minOf(period.start, lastDay), earliest)
  return SummaryRange(
      period = period,
      firstDay = firstDay,
      lastDay = lastDay,
      from = firstDay.atStartOfDay(zone).toInstant(),
      until = midnightAfter(lastDay, zone),
      isLimited = period.start.isBefore(earliest),
  )
}

/**
 * Each symptom of [entries] (oldest first), with its count, days and strengths: the most often
 * logged first, then the most recently logged. Each "Other" name is its own symptom, however it was
 * typed.
 */
private fun symptomsOf(entries: List<SymptomEntry>, zone: ZoneId): List<SummarySymptom> =
    entries
        .flatMap { entry -> entry.types.map { type -> type to entry } }
        .groupBy { (type, entry) ->
          type to entry.otherName?.takeIf { type == SymptomType.OTHER }?.let(::sameName)
        }
        .values
        .map { logged ->
          val (type, first) = logged.first()
          val last = logged.last().second
          val strengths = logged.mapNotNull { (type, entry) -> entry.strengthOf(type) }
          SummarySymptom(
              type = type,
              otherName = first.otherName?.takeIf { type == SymptomType.OTHER },
              count = logged.size,
              firstDay = first.occurredAt.atZone(zone).toLocalDate(),
              lastDay = last.occurredAt.atZone(zone).toLocalDate(),
              strengths =
                  strengths
                      .takeIf { it.isNotEmpty() }
                      ?.let { SummaryStrengths(it.max(), it.last()) },
              lastLoggedAt = last.occurredAt,
          )
        }
        .sortedWith(
            compareByDescending<SummarySymptom> { it.count }.thenByDescending { it.lastLoggedAt }
        )

/**
 * How strong [type] was in this entry: its own strength, or for an entry saved before each symptom
 * had one, the single intensity it gave them all.
 */
private fun SymptomEntry.strengthOf(type: SymptomType): Int? = strengths[type] ?: overallIntensity()

/** Every day of [range], with the strongest strength of [entries] logged that day. */
private fun daysOf(
    entries: List<SymptomEntry>,
    range: SummaryRange,
    zone: ZoneId,
): List<SummaryDay> {
  val byDay = entries.groupBy { it.occurredAt.atZone(zone).toLocalDate() }
  return generateSequence(range.firstDay) { it.plusDays(1) }
      .takeWhile { !it.isAfter(range.lastDay) }
      .map { date ->
        val dayEntries = byDay[date].orEmpty()
        SummaryDay(
            date = date,
            strongest = dayEntries.mapNotNull { it.strongest() }.maxOrNull(),
            hasEntries = dayEntries.isNotEmpty(),
        )
      }
      .toList()
}

private const val SEVEN_DAYS = 7L
private const val THIRTY_DAYS = 30L
