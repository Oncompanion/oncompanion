// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.reminder

import com.github.se.oncompanion.model.appointment.*
import com.github.se.oncompanion.model.auth.*
import com.github.se.oncompanion.model.carecircle.*
import com.github.se.oncompanion.model.reminder.*
import com.github.se.oncompanion.model.user.*

/** Rebuilds caregiver appointment alarms from cached access, choices and appointments only. */
class RestoreCaregiverAppointmentReminders(
    auth: AuthRepository = AuthRepositoryProvider.repository,
    profiles: UserProfileRepository = UserProfileRepositoryProvider.repository,
    circles: CareCircleInviteRepository = CareCircleInviteRepositoryProvider.repository,
    members: CareCircleRepository = CareCircleRepositoryProvider.repository,
    preferences: NotificationPreferencesRepository =
        NotificationPreferencesRepositoryProvider.repository,
    private val appointments: AppointmentRepository = AppointmentRepositoryProvider.repository,
    private val coordinator: ReconcileCaregiverAppointmentReminders =
        CaregiverAppointmentRemindersProvider.coordinator,
) :
    CachedCaregiverReminderRestorer(
        auth,
        profiles,
        circles,
        members,
        preferences,
        CarePermission.PLANNING,
        NotificationCategory.APPOINTMENTS,
    ) {
  override suspend fun restorePatient(
      owner: String,
      patient: JoinedCareCircle,
      enabled: Boolean,
  ): ReminderRestoration {
    // Revocation and an explicit Off pause saved alarms even when appointment data is unavailable.
    val entries =
        if (enabled) appointments.getCachedAppointments(patient.patientUid) else emptyList()
    return when (coordinator.restore(owner, patient, entries, enabled)) {
      AppointmentReminderSync.SYNCHRONIZED -> ReminderRestoration.COMPLETE
      AppointmentReminderSync.BLOCKED -> ReminderRestoration.BLOCKED
      AppointmentReminderSync.IDLE -> ReminderRestoration.IDLE
      AppointmentReminderSync.FAILED -> ReminderRestoration.RETRY
    }
  }
}
