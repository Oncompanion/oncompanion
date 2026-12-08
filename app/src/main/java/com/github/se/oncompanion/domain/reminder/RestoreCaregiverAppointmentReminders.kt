// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.domain.reminder

import com.github.se.oncompanion.model.appointment.*
import com.github.se.oncompanion.model.auth.*
import com.github.se.oncompanion.model.carecircle.*
import com.github.se.oncompanion.model.reminder.*
import com.github.se.oncompanion.model.user.*
import kotlinx.coroutines.CancellationException

/** Rebuilds caregiver appointment alarms from cached access, choices and appointments only. */
class RestoreCaregiverAppointmentReminders(
    private val auth: AuthRepository = AuthRepositoryProvider.repository,
    private val profiles: UserProfileRepository = UserProfileRepositoryProvider.repository,
    private val circles: CareCircleInviteRepository = CareCircleInviteRepositoryProvider.repository,
    private val members: CareCircleRepository = CareCircleRepositoryProvider.repository,
    private val preferences: NotificationPreferencesRepository =
        NotificationPreferencesRepositoryProvider.repository,
    private val appointments: AppointmentRepository = AppointmentRepositoryProvider.repository,
    private val coordinator: ReconcileCaregiverAppointmentReminders =
        CaregiverAppointmentRemindersProvider.coordinator,
) : ReminderRestorer {
  override suspend fun restore(): ReminderRestoration {
    val owner = auth.currentUser?.uid ?: return ReminderRestoration.IDLE
    return try {
      if (profiles.getCachedProfile(owner)?.role != Role.CAREGIVER) return ReminderRestoration.IDLE
      val patients = circles.getCachedJoinedCircles(owner).distinctBy { it.patientUid }
      val choices = preferences.getCachedFollowed(owner)
      // Each patient's failure is independent; cached absence never removes another's receipts.
      val results = patients.map { patient ->
        restorePatient(owner, patient, choices[patient.patientUid])
      }
      listOf(ReminderRestoration.RETRY, ReminderRestoration.BLOCKED, ReminderRestoration.IDLE)
          .firstOrNull { it in results } ?: ReminderRestoration.COMPLETE
    } catch (error: Exception) {
      if (error is CancellationException) throw error
      ReminderRestoration.RETRY
    }
  }

  private suspend fun restorePatient(
      owner: String,
      patient: JoinedCareCircle,
      choice: NotificationPreferences?,
  ): ReminderRestoration =
      try {
        require(
            patient.patientUid != owner &&
                patient.patientUid.isNotBlank() &&
                patient.patientFirstName.isNotBlank()
        )
        val enabled =
            if (choice?.appointments == false) false
            else {
              val membership = members.getCachedMembership(patient.patientUid, owner)
              check(membership != CareCircleMembership.Unconfirmed) {
                "Cached membership unavailable"
              }
              val shared =
                  membership is CareCircleMembership.Member &&
                      CarePermission.PLANNING in membership.member.permissions
              shared && checkNotNull(choice) { "Cached choices unavailable" }.appointments
            }
        // Revocation and an explicit Off pause saved alarms even when appointment data is
        // unavailable.
        val entries =
            if (enabled) appointments.getCachedAppointments(patient.patientUid) else emptyList()
        when (coordinator.restore(owner, patient, entries, enabled)) {
          AppointmentReminderSync.SYNCHRONIZED -> ReminderRestoration.COMPLETE
          AppointmentReminderSync.BLOCKED -> ReminderRestoration.BLOCKED
          AppointmentReminderSync.IDLE -> ReminderRestoration.IDLE
          AppointmentReminderSync.FAILED -> ReminderRestoration.RETRY
        }
      } catch (error: Exception) {
        if (error is CancellationException) throw error
        ReminderRestoration.RETRY
      }
}
