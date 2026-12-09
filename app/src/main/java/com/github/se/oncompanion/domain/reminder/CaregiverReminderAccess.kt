// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.domain.reminder

import com.github.se.oncompanion.domain.carecircle.*
import com.github.se.oncompanion.model.auth.*
import com.github.se.oncompanion.model.carecircle.*
import com.github.se.oncompanion.model.reminder.*
import com.github.se.oncompanion.model.user.*
import kotlinx.coroutines.flow.*

/** Shares the account, followed-patient and permission checks used by caregiver reminders. */
internal class CaregiverReminderAccess(
    private val auth: AuthRepository,
    profiles: UserProfileRepository,
    circle: CareCircleRepository,
    private val circles: CareCircleInviteRepository,
    private val preferences: NotificationPreferencesRepository,
) {
  private val access = ResolveSectionAccess(ResolveCareCircleAccess(auth, circle, profiles), auth)

  /**
   * Emits a patient only with confirmed [permission]; delivery also requires [category] enabled.
   */
  fun observe(
      owner: String,
      item: String,
      permission: CarePermission,
      category: NotificationCategory,
      delivery: Boolean,
  ): Flow<JoinedCareCircle?> {
    val patient = patientOf(item) ?: return flowOf(null)
    if (patient == owner) return flowOf(null)
    return combine(
            access(permission, patient),
            circles.observeJoinedCircles(owner),
            if (delivery) preferences.observeFollowed(owner) else flowOf(emptyMap()),
        ) { grant, followed, choices ->
          followed.circles
              .find { it.patientUid == patient }
              ?.takeIf {
                auth.currentUser?.uid == owner &&
                    grant is SectionAccess.Readable &&
                    (!delivery || choices[patient]?.isOn(category) == true)
              }
        }
        .distinctUntilChanged()
  }

  companion object {
    /** Extracts the patient from an unambiguous patient/item identity. */
    fun patientOf(item: String): String? =
        item.split('/').takeIf { it.size == 2 && it.none(String::isBlank) }?.first()
  }
}
