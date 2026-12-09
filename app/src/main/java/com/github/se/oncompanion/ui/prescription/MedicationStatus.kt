// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.prescription

import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.Prescription
import java.time.LocalDate

/**
 * Where a medication is on a given day, from its start date and duration as entered (design: M3,
 * "List and detail · List · Added by a caregiver": "Active · until 3 Oct", "Completed · 1 Oct",
 * "Ongoing"). Says nothing about whether the doses were taken.
 */
sealed interface MedicationStatus {
  /** Its start date is still to come. */
  data class Upcoming(val starts: LocalDate) : MedicationStatus

  /** Today is within its recorded treatment period, whose last day is [until]. */
  data class Active(val until: LocalDate) : MedicationStatus

  /** Its recorded start date has arrived, with no end date recorded. */
  data object Ongoing : MedicationStatus

  /** Its last day, [on], is past. */
  data class Completed(val on: LocalDate) : MedicationStatus
}

/**
 * Where this medication is on [today]. Its last day counts its start date: 5 days from 29 September
 * end on 3 October.
 */
fun Medication.statusOn(today: LocalDate): MedicationStatus {
  if (today.isBefore(startDate)) return MedicationStatus.Upcoming(startDate)
  val lastDay = durationDays?.let { startDate.plusDays(it - 1L) } ?: return MedicationStatus.Ongoing
  return if (today.isAfter(lastDay)) MedicationStatus.Completed(lastDay)
  else MedicationStatus.Active(lastDay)
}

/** Whether the medication is in its recorded period: active, or ongoing without an end. */
val MedicationStatus.isRunning: Boolean
  get() = this is MedicationStatus.Active || this == MedicationStatus.Ongoing

/** Whether every medication of this prescription is [MedicationStatus.Completed] on [today]. */
fun Prescription.isCompletedOn(today: LocalDate): Boolean = medications.all {
  it.statusOn(today) is MedicationStatus.Completed
}
