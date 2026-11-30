// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.reminder

import kotlinx.coroutines.flow.Flow

/**
 * Which kinds of reminders the patient wants, saved with their account so they follow them to
 * another phone. All on by default: turning reminders on was already the patient's choice for each
 * appointment or medication.
 *
 * @property appointments reminders before appointments
 * @property events reminders before the events the patient registered for
 * @property medications reminders at the medication times
 */
data class NotificationPreferences(
    val appointments: Boolean = true,
    val events: Boolean = true,
    val medications: Boolean = true,
)

/** Saves the signed-in patient's [NotificationPreferences], on the device first. */
interface NotificationPreferencesRepository {

  /**
   * [uid]'s preferences now and every time they change, from the device's cache when offline; the
   * defaults while none are saved.
   */
  fun observe(uid: String): Flow<NotificationPreferences>

  /** Replaces [uid]'s preferences. It returns once saved on the device, also offline. */
  suspend fun set(uid: String, preferences: NotificationPreferences)
}

/** Gives ViewModels the app's [NotificationPreferencesRepository]; tests set a fake. */
object NotificationPreferencesRepositoryProvider {
  /** Firestore by default; Firebase is only reached when the repository is first used. */
  @Volatile
  var repository: NotificationPreferencesRepository = NotificationPreferencesRepositoryFirestore()
}
