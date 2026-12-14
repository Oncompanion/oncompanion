// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.reminder

import android.content.Intent
import com.github.se.oncompanion.domain.reminder.CaregiverAppointmentReminderAccess
import com.github.se.oncompanion.domain.reminder.CaregiverEventReminderAccess
import com.github.se.oncompanion.domain.reminder.ReconcileCaregiverEventReminders
import com.github.se.oncompanion.domain.reminder.ReconcileCaregiverMedicationReminders
import com.github.se.oncompanion.domain.reminder.ReconcileEventReminders
import com.github.se.oncompanion.domain.reminder.ReconcileMedicationReminders
import com.github.se.oncompanion.model.reminder.REMINDER_OPEN
import com.github.se.oncompanion.model.reminder.REMINDER_OPEN_SYMPTOM_SUMMARY

/**
 * What a tapped reminder opens: an appointment, event, or the prescription of a medication
 * reminder, or the symptoms summary of an appointment from its reminder's action.
 *
 * @property kind which screen opens
 * @property id the record ID, or patient/item for a caregiver
 * @property patientFirstName the live joined-circle name, never retained in the saved request
 */
data class ReminderTarget(val kind: Kind, val id: String, val patientFirstName: String? = null) {
  /** The screens a reminder can open. */
  enum class Kind {
    APPOINTMENT,
    PRESCRIPTION,
    EVENT,
    SYMPTOM_SUMMARY,
    CAREGIVER_APPOINTMENT,
    CAREGIVER_EVENT,
    CAREGIVER_PRESCRIPTION,
  }
}

/**
 * The account and the target of a tapped reminder, accepting only the app's own reminder URIs; the
 * ViewModel separately checks the account.
 */
internal fun Intent.reminderTarget(): Pair<String, ReminderTarget>? {
  val uri = data ?: return null
  if (
      action != Intent.ACTION_VIEW ||
          uri.scheme != "oncompanion-reminder" ||
          uri.authority != "local"
  )
      return null
  val parts = uri.pathSegments.toList()
  if (parts.size != 3 || parts.any { it.isBlank() }) return null
  // Only the appointment reminder's action asks for another screen than the tapped item's
  if (uri.query != null) {
    val summary =
        parts[1] == "appointment" &&
            uri.getQueryParameter(REMINDER_OPEN) == REMINDER_OPEN_SYMPTOM_SUMMARY
    return if (summary) parts[0] to ReminderTarget(ReminderTarget.Kind.SYMPTOM_SUMMARY, parts[2])
    else null
  }
  val target =
      when (parts[1]) {
        ReconcileCaregiverEventReminders.FEATURE ->
            parts[2]
                .takeIf { CaregiverEventReminderAccess.patientOf(it) != null }
                ?.let { ReminderTarget(ReminderTarget.Kind.CAREGIVER_EVENT, it) }
        ReconcileEventReminders.FEATURE -> ReminderTarget(ReminderTarget.Kind.EVENT, parts[2])
        "appointment" -> ReminderTarget(ReminderTarget.Kind.APPOINTMENT, parts[2])
        CaregiverAppointmentReminderAccess.FEATURE ->
            parts[2]
                .takeIf { CaregiverAppointmentReminderAccess.patientOf(it) != null }
                ?.let { ReminderTarget(ReminderTarget.Kind.CAREGIVER_APPOINTMENT, it) }
        ReconcileMedicationReminders.FEATURE ->
            ReconcileMedicationReminders.prescriptionOf(parts[2])?.let {
              ReminderTarget(ReminderTarget.Kind.PRESCRIPTION, it)
            }
        ReconcileCaregiverMedicationReminders.FEATURE ->
            ReconcileCaregiverMedicationReminders.prescriptionOf(parts[2])?.let {
              ReminderTarget(ReminderTarget.Kind.CAREGIVER_PRESCRIPTION, it)
            }
        else -> null
      }
  return target?.let { parts[0] to it }
}
