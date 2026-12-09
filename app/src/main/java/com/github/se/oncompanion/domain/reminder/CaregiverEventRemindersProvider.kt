// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.domain.reminder

import android.content.Context
import androidx.annotation.VisibleForTesting
import com.github.se.oncompanion.model.reminder.*

/** Installs caregiver event scheduling with a separate account-fenced receipt store. */
object CaregiverEventRemindersProvider {
  /** Preference namespace also cleared by durable sign-out cleanup. */
  const val PREFERENCES_NAME = "caregiver_event_reminder_plans"
  @Volatile private var current: ReconcileCaregiverEventReminders? = null
  /** The installed coordinator; tests may inject a coordinator with shared fakes. */
  var coordinator: ReconcileCaregiverEventReminders
    get() = checkNotNull(current) { "Caregiver event reminders were not installed" }
    set(value) {
      current = value
    }

  /** Installs once from [context], preserving injected coordinators and existing receipts. */
  @Synchronized
  fun install(context: Context) {
    if (current == null)
        current =
            ReconcileCaregiverEventReminders(
                AndroidCaregiverEventReminderText(context),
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
