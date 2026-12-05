// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.reminder

import android.content.Context
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.medication.Medication

/**
 * The words of a caregiver's medication reminder: the patient's name, then what the patient
 * recorded. It never says whether a dose was taken.
 */
fun interface CaregiverMedicationReminderText {
  /** The reminder of [medication] for the caregiver of the patient [patientFirstName]. */
  fun format(patientFirstName: String, medication: Medication): ReminderText
}

/** Localizes the title ("Alex · Ondansetron"); the text is the dosage as recorded, if any. */
class AndroidCaregiverMedicationReminderText(context: Context) : CaregiverMedicationReminderText {
  private val context = context.applicationContext

  override fun format(patientFirstName: String, medication: Medication): ReminderText =
      ReminderText(
          context.getString(
              R.string.caregiver_medication_reminder_title,
              patientFirstName,
              medication.name,
          ),
          medication.dosage?.trim().orEmpty(),
      )
}
