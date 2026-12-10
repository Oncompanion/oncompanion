// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.domain.reminder

import com.github.se.oncompanion.model.auth.*
import com.github.se.oncompanion.model.carecircle.*
import com.github.se.oncompanion.model.reminder.*
import com.github.se.oncompanion.model.user.*
import kotlinx.coroutines.flow.*

/** Resolves a reminder's patient using live membership, role and followed-circle information. */
class CaregiverAppointmentReminderAccess(
    auth: AuthRepository = AuthRepositoryProvider.repository,
    profiles: UserProfileRepository = UserProfileRepositoryProvider.repository,
    circle: CareCircleRepository = CareCircleRepositoryProvider.repository,
    circles: CareCircleInviteRepository = CareCircleInviteRepositoryProvider.repository,
    preferences: NotificationPreferencesRepository =
        NotificationPreferencesRepositoryProvider.repository,
) {
  private val access = CaregiverReminderAccess(auth, profiles, circle, circles, preferences)

  /** Unknown access fails closed; delivery also requires the caregiver's appointment choice. */
  fun observe(owner: String, item: String, delivery: Boolean = false): Flow<JoinedCareCircle?> =
      access.observe(
          owner,
          item,
          CarePermission.PLANNING,
          NotificationCategory.APPOINTMENTS,
          delivery,
      )

  companion object {
    /** The feature namespace shared by scheduling, parsing and delivery checks. */
    const val FEATURE = "caregiver-appointment"

    /** The patient ID of a well-formed slash-separated patient/appointment identity. */
    fun patientOf(item: String): String? = CaregiverReminderAccess.patientOf(item)
  }
}
