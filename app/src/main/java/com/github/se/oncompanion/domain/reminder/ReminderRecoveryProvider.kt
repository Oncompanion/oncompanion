// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.domain.reminder

import android.content.Context
import androidx.annotation.VisibleForTesting
import com.github.se.oncompanion.domain.auth.SignOutProvider
import com.github.se.oncompanion.model.reminder.MedicationReminderPlansProvider
import com.github.se.oncompanion.model.reminder.ReminderCleanupProvider
import com.github.se.oncompanion.model.reminder.ReminderSchedulerProvider
import com.github.se.oncompanion.model.session.PreferencesCleanupJournal

/** Installs the session fence and device adapters before foreground or background reminder work. */
internal fun installReminderRuntime(context: Context): PreferencesCleanupJournal {
  val journal = PreferencesCleanupJournal.from(context)
  // Capture legacy cleanup owners before initialization can close or reopen the session.
  ReminderCleanupProvider.install(context)
  SignOutProvider.signOut.initialize(journal)
  ReminderSchedulerProvider.install(context)
  AppointmentRemindersProvider.install(context)
  EventRemindersProvider.install(context)
  MedicationReminderPlansProvider.install(context)
  CaregiverMedicationRemindersProvider.install(context)
  CaregiverAppointmentRemindersProvider.install(context)
  CaregiverEventRemindersProvider.install(context)
  return journal
}

/** Supplies the shared bounded restoration use case after installing its device adapters. */
object ReminderRecoveryProvider {
  @Volatile private var current: ReminderRestorer? = null

  /** Cache restoration boundary shared by the Android job and its tests. */
  var restorer: ReminderRestorer
    get() = checkNotNull(current) { "Reminder recovery is not installed" }
    set(value) {
      current = value
    }

  /** Installs once without replacing an injected restorer or starting any observations. */
  @Synchronized
  fun install(context: Context) {
    if (current != null) return
    installReminderRuntime(context)
    current = RestoreReminders()
  }

  /** Restores the uninstalled boundary between tests. */
  @VisibleForTesting
  internal fun reset() {
    current = null
  }
}
