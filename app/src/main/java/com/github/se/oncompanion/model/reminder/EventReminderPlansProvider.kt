// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.model.reminder

import android.content.Context
import androidx.annotation.VisibleForTesting

/**
 * Event receipts reuse the single-occurrence receipt format, in a separate account-scoped store.
 */
object EventReminderPlansProvider {
  /** Preference file shared with sign-out cleanup; contains hashes and times, never event text. */
  const val PREFERENCES_NAME = "event_reminder_plans"
  @Volatile private var current: AppointmentReminderPlans? = null

  /** Event-only receipts; tests can inject the existing shared receipt fake. */
  var repository: AppointmentReminderPlans
    get() = checkNotNull(current) { "Event reminder plans were not installed" }
    set(value) {
      current = value
    }

  /**
   * Installs the existing receipt adapter under the event namespace, preserving injected stores.
   */
  @Synchronized
  fun install(context: Context) {
    if (current == null) current = AppointmentReminderPlansPreferences(context, PREFERENCES_NAME)
  }

  /** Resets installation between tests. */
  @VisibleForTesting
  internal fun reset() {
    current = null
  }
}
