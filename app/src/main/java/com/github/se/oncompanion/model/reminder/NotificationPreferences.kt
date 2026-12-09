// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.reminder

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/**
 * Which kinds of reminders the patient wants, and whether the Overview offers their symptoms
 * summary before an appointment, saved with their account so they follow them to another phone. All
 * on by default: turning reminders on was already the patient's choice for each appointment or
 * medication.
 *
 * @property appointments reminders before appointments
 * @property events reminders before the events the patient registered for
 * @property medications reminders at the medication times
 * @property summaryCard the symptoms summary card on the Overview around an appointment. Not a
 *   reminder, so not a [NotificationCategory]: it changes neither the reminders nor what Android
 *   must allow, and only the patient has it, never a caregiver for the patients they follow
 */
data class NotificationPreferences(
    val appointments: Boolean = true,
    val events: Boolean = true,
    val medications: Boolean = true,
    val summaryCard: Boolean = true,
) {
  /** Whether the reminders of [category] are on. */
  fun isOn(category: NotificationCategory): Boolean =
      when (category) {
        NotificationCategory.APPOINTMENTS -> appointments
        NotificationCategory.EVENTS -> events
        NotificationCategory.MEDICATIONS -> medications
      }
}

/**
 * The kinds of reminders the patient turns on or off, one switch each in [NotificationPreferences].
 */
enum class NotificationCategory {
  APPOINTMENTS,
  EVENTS,
  MEDICATIONS,
}

/** Saves the signed-in patient's [NotificationPreferences], on the device first. */
interface NotificationPreferencesRepository {
  /** Reads cached category choices for background restoration, without contacting a server. */
  suspend fun getCached(uid: String): NotificationPreferences = observe(uid).first()

  /**
   * [uid]'s preferences now and every time they change, from the device's cache when offline; the
   * defaults while none are saved.
   */
  fun observe(uid: String): Flow<NotificationPreferences>

  /**
   * Turns [uid]'s reminders of [category] on or off, as [enabled] says. Only that category is
   * written, so a choice made for another one on another phone is never overwritten. It returns
   * once saved on the device, also offline.
   */
  suspend fun set(uid: String, category: NotificationCategory, enabled: Boolean)

  /** Reads per-patient choices from cache only; absent patients remain unknown. */
  suspend fun getCachedFollowed(caregiverUid: String): Map<String, NotificationPreferences>

  /**
   * Turns [uid]'s symptoms summary card on or off, as [enabled] says, leaving the reminder choices
   * alone. It returns once saved on the device, also offline.
   */
  suspend fun setSummaryCard(uid: String, enabled: Boolean)

  /**
   * The caregiver [caregiverUid]'s choices for each patient they follow, by the patient's uid, now
   * and every time they change; the defaults for a patient whose choices never changed. They are
   * the caregiver's own, separate from the patient's, and go away when the patient removes them
   * from the circle.
   */
  fun observeFollowed(caregiverUid: String): Flow<Map<String, NotificationPreferences>>

  /**
   * Turns the caregiver [caregiverUid]'s reminders of [category] for the patient [patientUid] on or
   * off, as [enabled] says, leaving the other categories and patients alone. It returns once saved
   * on the device, also offline; the server rejects it once the patient removed them.
   */
  suspend fun setFollowed(
      caregiverUid: String,
      patientUid: String,
      category: NotificationCategory,
      enabled: Boolean,
  )
}

/** Gives ViewModels the app's [NotificationPreferencesRepository]; tests set a fake. */
object NotificationPreferencesRepositoryProvider {
  /** Firestore by default; Firebase is only reached when the repository is first used. */
  @Volatile
  var repository: NotificationPreferencesRepository = NotificationPreferencesRepositoryFirestore()
}
