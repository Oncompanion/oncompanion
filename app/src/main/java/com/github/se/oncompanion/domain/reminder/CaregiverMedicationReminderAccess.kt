// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.reminder

import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.CareCircleInviteRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CareCircleRepository
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.JoinedCareCircle
import com.github.se.oncompanion.model.reminder.NotificationCategory
import com.github.se.oncompanion.model.reminder.NotificationPreferencesRepository
import com.github.se.oncompanion.model.reminder.NotificationPreferencesRepositoryProvider
import com.github.se.oncompanion.model.user.UserProfileRepository
import com.github.se.oncompanion.model.user.UserProfileRepositoryProvider
import kotlinx.coroutines.flow.Flow

/**
 * Tells whether the signed-in caregiver may see a medication reminder about the patient's
 * prescription: they are still in the patient's circle and the patient still shares Prescriptions
 * with them. Before the reminder shows, their medication reminders for this patient must also be
 * on. Access not known yet counts as none, so no patient data shows.
 *
 * @param auth identifies the signed-in caregiver
 * @param profiles tells whether the signed-in account is a caregiver
 * @param circle checks the membership and what the patient shares
 * @param circles gives the patient's first name, as the caregiver recorded it
 * @param preferences the caregiver's choices for each patient
 */
class CaregiverMedicationReminderAccess(
    auth: AuthRepository = AuthRepositoryProvider.repository,
    profiles: UserProfileRepository = UserProfileRepositoryProvider.repository,
    circle: CareCircleRepository = CareCircleRepositoryProvider.repository,
    circles: CareCircleInviteRepository = CareCircleInviteRepositoryProvider.repository,
    preferences: NotificationPreferencesRepository =
        NotificationPreferencesRepositoryProvider.repository,
) {
  private val access = CaregiverReminderAccess(auth, profiles, circle, circles, preferences)

  /**
   * The patient of [prescription], written `patient/prescription`, while [owner] may open it, or
   * `null` while they may not. With [delivery], the reminder is about to show, so it also needs
   * [owner]'s medication reminders for this patient on.
   */
  fun observe(
      owner: String,
      prescription: String,
      delivery: Boolean = false,
  ): Flow<JoinedCareCircle?> =
      access.observe(
          owner,
          prescription,
          CarePermission.PRESCRIPTIONS,
          NotificationCategory.MEDICATIONS,
          delivery,
      )
}
