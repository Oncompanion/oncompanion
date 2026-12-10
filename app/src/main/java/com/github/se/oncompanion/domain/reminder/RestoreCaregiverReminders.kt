// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.domain.reminder

import kotlinx.coroutines.CancellationException

/** Attempts each supported caregiver category independently in one bounded recovery pass. */
class RestoreCaregiverReminders(
    private val appointments: ReminderRestorer = RestoreCaregiverAppointmentReminders(),
    private val events: ReminderRestorer = RestoreCaregiverEventReminders(),
) : ReminderRestorer {
  override suspend fun restore(): ReminderRestoration {
    val results = listOf(attempt(appointments), attempt(events))
    return listOf(ReminderRestoration.RETRY, ReminderRestoration.BLOCKED, ReminderRestoration.IDLE)
        .firstOrNull { it in results } ?: ReminderRestoration.COMPLETE
  }

  private suspend fun attempt(restorer: ReminderRestorer) =
      try {
        restorer.restore()
      } catch (error: Exception) {
        if (error is CancellationException) throw error
        ReminderRestoration.RETRY
      }
}
