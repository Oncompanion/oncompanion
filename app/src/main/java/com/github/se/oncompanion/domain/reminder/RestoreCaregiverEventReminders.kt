// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.reminder

import com.github.se.oncompanion.model.auth.*
import com.github.se.oncompanion.model.carecircle.*
import com.github.se.oncompanion.model.event.*
import com.github.se.oncompanion.model.reminder.*
import com.github.se.oncompanion.model.user.*

/** Repairs caregiver event alarms using only cached sharing, confirmations and choices. */
class RestoreCaregiverEventReminders(
    auth: AuthRepository = AuthRepositoryProvider.repository,
    profiles: UserProfileRepository = UserProfileRepositoryProvider.repository,
    circles: CareCircleInviteRepository = CareCircleInviteRepositoryProvider.repository,
    members: CareCircleRepository = CareCircleRepositoryProvider.repository,
    preferences: NotificationPreferencesRepository =
        NotificationPreferencesRepositoryProvider.repository,
    private val events: EventRepository = EventRepositoryProvider.repository,
    private val registrations: EventRegistrationRepository =
        EventRegistrationRepositoryProvider.repository,
    private val coordinator: ReconcileCaregiverEventReminders =
        CaregiverEventRemindersProvider.coordinator,
) :
    CachedCaregiverReminderRestorer(
        auth,
        profiles,
        circles,
        members,
        preferences,
        CarePermission.EVENTS,
        NotificationCategory.EVENTS,
    ) {
  override suspend fun restorePatient(
      owner: String,
      patient: JoinedCareCircle,
      enabled: Boolean,
  ): ReminderRestoration =
      // Off pauses receipts without reading private confirmations or event details.
      if (!enabled) coordinator.restore(owner, patient, emptyList(), emptySet(), false).outcome()
      else {
        val ids = registrations.getCachedRegisteredEventIds(patient.patientUid)
        val entries = events.getCachedEvents(ids).filter { it.id in ids }
        coordinator.restore(owner, patient, entries, ids, true).outcome()
      }

  private fun EventReminderSync.outcome() =
      when (this) {
        EventReminderSync.SYNCHRONIZED -> ReminderRestoration.COMPLETE
        EventReminderSync.BLOCKED -> ReminderRestoration.BLOCKED
        EventReminderSync.IDLE -> ReminderRestoration.IDLE
        EventReminderSync.FAILED -> ReminderRestoration.RETRY
      }
}
