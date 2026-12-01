// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.domain.reminder

import android.content.Context
import androidx.annotation.VisibleForTesting
import com.github.se.oncompanion.model.reminder.AndroidEventReminderText
import com.github.se.oncompanion.model.reminder.EventReminderPlansProvider

/** Installs the process-wide event coordinator after device services; preserves test injections. */
object EventRemindersProvider {
  @Volatile private var current: ReconcileEventReminders? = null

  /** Event coordinator shared by live observation and bounded reboot recovery. */
  var coordinator: ReconcileEventReminders
    get() = checkNotNull(current) { "Event reminders were not installed" }
    set(value) {
      current = value
    }

  /** Installs formatting and the event-only receipt store once per process. */
  @Synchronized
  fun install(context: Context) {
    EventReminderPlansProvider.install(context)
    if (current == null) current = ReconcileEventReminders(AndroidEventReminderText(context))
  }

  /** Restores the uninstalled state between tests. */
  @VisibleForTesting
  internal fun reset() {
    current = null
  }
}
