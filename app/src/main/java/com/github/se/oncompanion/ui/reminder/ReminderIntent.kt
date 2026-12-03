// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.reminder

import android.content.Intent
import com.github.se.oncompanion.domain.reminder.ReconcileEventReminders
import com.github.se.oncompanion.domain.reminder.ReconcileMedicationReminders

/**
 * What a tapped reminder opens: an appointment, event, or the prescription of a medication
 * reminder.
 *
 * @property kind which detail screen opens
 * @property id the appointment's, event's, or prescription's ID
 */
data class ReminderTarget(val kind: Kind, val id: String) {
  /** The detail screens a reminder can open. */
  enum class Kind {
    APPOINTMENT,
    PRESCRIPTION,
    EVENT,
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
  val target =
      when (parts[1]) {
        ReconcileEventReminders.FEATURE -> ReminderTarget(ReminderTarget.Kind.EVENT, parts[2])
        "appointment" -> ReminderTarget(ReminderTarget.Kind.APPOINTMENT, parts[2])
        ReconcileMedicationReminders.FEATURE ->
            ReconcileMedicationReminders.prescriptionOf(parts[2])?.let {
              ReminderTarget(ReminderTarget.Kind.PRESCRIPTION, it)
            }
        else -> null
      }
  return target?.let { parts[0] to it }
}
