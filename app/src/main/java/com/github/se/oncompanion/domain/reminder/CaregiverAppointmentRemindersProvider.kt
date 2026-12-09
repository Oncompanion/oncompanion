// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.domain.reminder

import android.content.Context
import androidx.annotation.VisibleForTesting
import com.github.se.oncompanion.model.reminder.*

/** Installs caregiver appointment scheduling with a separate account-fenced receipt store. */
object CaregiverAppointmentRemindersProvider {
  /** Preference namespace also cleared by durable sign-out cleanup. */
  const val PREFERENCES_NAME = "caregiver_appointment_reminder_plans"
  @Volatile private var current: ReconcileCaregiverAppointmentReminders? = null
  /** The installed coordinator; tests may inject a coordinator with shared fakes. */
  var coordinator: ReconcileCaregiverAppointmentReminders
    get() = checkNotNull(current) { "Caregiver appointment reminders were not installed" }
    set(value) {
      current = value
    }

  /** Installs once, preserving an injected coordinator and existing scheduling receipts. */
  @Synchronized
  fun install(context: Context) {
    if (current == null)
        current =
            ReconcileCaregiverAppointmentReminders(
                AndroidCaregiverAppointmentReminderText(context),
                ReminderSchedulerProvider.scheduler,
                AppointmentReminderPlansPreferences(context, PREFERENCES_NAME),
            )
  }

  /** Resets installation between provider tests. */
  @VisibleForTesting
  internal fun reset() {
    current = null
  }
}
