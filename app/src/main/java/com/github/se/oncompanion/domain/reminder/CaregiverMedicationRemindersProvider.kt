// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.reminder

import android.content.Context
import androidx.annotation.VisibleForTesting
import com.github.se.oncompanion.model.reminder.AndroidCaregiverMedicationReminderText
import com.github.se.oncompanion.model.reminder.MedicationReminderPlansProvider

/**
 * Builds the caregiver's medication reminders once the phone's services are installed, so they can
 * format their words; keeps one a test injected.
 */
object CaregiverMedicationRemindersProvider {
  @Volatile private var current: ReconcileCaregiverMedicationReminders? = null

  /** The coordinator the Activity's reminder ViewModel collects. */
  var coordinator: ReconcileCaregiverMedicationReminders
    get() = checkNotNull(current) { "Caregiver medication reminders were not installed" }
    set(value) {
      current = value
    }

  /** Installs the caregiver's reminder store and the words of the reminders, once per process. */
  @Synchronized
  fun install(context: Context) {
    MedicationReminderPlansProvider.install(context)
    if (current == null)
        current =
            ReconcileCaregiverMedicationReminders(AndroidCaregiverMedicationReminderText(context))
  }

  /** Puts the provider back as before [install], between tests. */
  @VisibleForTesting
  internal fun reset() {
    current = null
  }
}
