// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.domain.reminder

import com.github.se.oncompanion.domain.carecircle.*
import com.github.se.oncompanion.model.auth.*
import com.github.se.oncompanion.model.carecircle.*
import com.github.se.oncompanion.model.reminder.*
import com.github.se.oncompanion.model.user.*
import kotlinx.coroutines.flow.*

/** Resolves a reminder's patient using live membership, role and followed-circle information. */
class CaregiverAppointmentReminderAccess(
    private val auth: AuthRepository = AuthRepositoryProvider.repository,
    profiles: UserProfileRepository = UserProfileRepositoryProvider.repository,
    circle: CareCircleRepository = CareCircleRepositoryProvider.repository,
    private val circles: CareCircleInviteRepository = CareCircleInviteRepositoryProvider.repository,
    private val preferences: NotificationPreferencesRepository =
        NotificationPreferencesRepositoryProvider.repository,
) {
  private val access = ResolveSectionAccess(ResolveCareCircleAccess(auth, circle, profiles), auth)

  /** Unknown access fails closed; delivery also requires the caregiver's appointment choice. */
  fun observe(owner: String, item: String, delivery: Boolean = false): Flow<JoinedCareCircle?> {
    val patient = patientOf(item) ?: return flowOf(null)
    if (patient == owner) return flowOf(null)
    return combine(
            access(CarePermission.PLANNING, patient),
            circles.observeJoinedCircles(owner),
            if (delivery) preferences.observeFollowed(owner) else flowOf(emptyMap()),
        ) { grant, followed, choices ->
          followed.circles
              .find { it.patientUid == patient }
              ?.takeIf {
                auth.currentUser?.uid == owner &&
                    grant is SectionAccess.Readable &&
                    (!delivery || choices[patient]?.appointments == true)
              }
        }
        .distinctUntilChanged()
  }

  companion object {
    /** The feature namespace shared by scheduling, parsing and delivery checks. */
    const val FEATURE = "caregiver-appointment"

    /** The patient ID of a well-formed slash-separated patient/appointment identity. */
    fun patientOf(item: String): String? =
        item.split('/').takeIf { it.size == 2 && it.none(String::isBlank) }?.first()
  }
}
