// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.reminder

import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.CareCircleInviteRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CareCircleMembership
import com.github.se.oncompanion.model.carecircle.CareCircleRepository
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.JoinedCareCircle
import com.github.se.oncompanion.model.medication.MedicationRepository
import com.github.se.oncompanion.model.medication.MedicationRepositoryProvider
import com.github.se.oncompanion.model.reminder.NotificationPreferences
import com.github.se.oncompanion.model.reminder.NotificationPreferencesRepository
import com.github.se.oncompanion.model.reminder.NotificationPreferencesRepositoryProvider
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.model.user.UserProfileRepository
import com.github.se.oncompanion.model.user.UserProfileRepositoryProvider
import kotlinx.coroutines.CancellationException

/**
 * Schedules again the caregiver's medication reminders after the phone restarts, and each day while
 * the app stays closed, from what the phone's cache knows: the patients they follow, whether each
 * one shares Prescriptions, the caregiver's choice for them and their medications. A patient whose
 * access or choice isn't in the cache keeps their reminders as they are, and is tried again later.
 *
 * @property auth identifies the signed-in caregiver
 * @property profiles tells whether the signed-in account is a caregiver
 * @property circles the patients whose circles the caregiver joined
 * @property members whether each patient still shares Prescriptions with the caregiver
 * @property preferences the caregiver's choices for each patient
 * @property medications the patients' medications
 * @property coordinator schedules and cancels the reminders
 */
class RestoreCaregiverMedicationReminders(
    private val auth: AuthRepository = AuthRepositoryProvider.repository,
    private val profiles: UserProfileRepository = UserProfileRepositoryProvider.repository,
    private val circles: CareCircleInviteRepository = CareCircleInviteRepositoryProvider.repository,
    private val members: CareCircleRepository = CareCircleRepositoryProvider.repository,
    private val preferences: NotificationPreferencesRepository =
        NotificationPreferencesRepositoryProvider.repository,
    private val medications: MedicationRepository = MedicationRepositoryProvider.repository,
    private val coordinator: ReconcileCaregiverMedicationReminders =
        CaregiverMedicationRemindersProvider.coordinator,
) : ReminderRestorer {
  override suspend fun restore(): ReminderRestoration =
      try {
        val owner = auth.currentUser?.uid
        if (owner == null || profiles.getCachedProfile(owner)?.role != Role.CAREGIVER) {
          ReminderRestoration.IDLE
        } else {
          val patients = circles.getCachedJoinedCircles(owner).distinctBy { it.patientUid }
          val choices = preferences.getCachedFollowed(owner)
          val results = patients.map { restorePatient(owner, it, choices[it.patientUid]) }
          listOf(ReminderRestoration.RETRY, ReminderRestoration.BLOCKED, ReminderRestoration.IDLE)
              .firstOrNull { it in results } ?: ReminderRestoration.COMPLETE
        }
      } catch (error: Exception) {
        if (error is CancellationException) throw error
        ReminderRestoration.RETRY
      }

  /** Restores one [patient]'s reminders; a failure leaves the other patients' to be restored. */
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
        // The caregiver's Off holds even when the cache doesn't know the membership
        val enabled =
            if (choice?.medications == false) false
            else {
              val membership = members.getCachedMembership(patient.patientUid, owner)
              check(membership != CareCircleMembership.Unconfirmed) {
                "Cached membership unavailable"
              }
              val shared =
                  membership is CareCircleMembership.Member &&
                      CarePermission.PRESCRIPTIONS in membership.member.permissions
              shared && checkNotNull(choice) { "Cached choices unavailable" }.medications
            }
        // Turned off or not shared: cancelled without reading the patient's medications
        val entries =
            if (enabled) medications.getCachedMedications(patient.patientUid) else listOf()
        when (coordinator.restore(owner, patient, entries, enabled)) {
          MedicationReminderSync.SYNCHRONIZED -> ReminderRestoration.COMPLETE
          MedicationReminderSync.BLOCKED -> ReminderRestoration.BLOCKED
          MedicationReminderSync.IDLE -> ReminderRestoration.IDLE
          MedicationReminderSync.FAILED -> ReminderRestoration.RETRY
        }
      } catch (error: Exception) {
        if (error is CancellationException) throw error
        ReminderRestoration.RETRY
      }
}
