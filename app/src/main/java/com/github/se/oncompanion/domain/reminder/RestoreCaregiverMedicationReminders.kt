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
import com.github.se.oncompanion.model.medication.MedicationRepository
import com.github.se.oncompanion.model.medication.MedicationRepositoryProvider
import com.github.se.oncompanion.model.reminder.NotificationCategory
import com.github.se.oncompanion.model.reminder.NotificationPreferencesRepository
import com.github.se.oncompanion.model.reminder.NotificationPreferencesRepositoryProvider
import com.github.se.oncompanion.model.user.UserProfileRepository
import com.github.se.oncompanion.model.user.UserProfileRepositoryProvider

/**
 * Schedules again the caregiver's medication reminders after the phone restarts, and each day while
 * the app stays closed, from what the phone's cache knows: the patients they follow, whether each
 * one shares Prescriptions, the caregiver's choice for them and their medications. A patient whose
 * access or choice isn't in the cache keeps their reminders as they are, and is tried again later.
 *
 * @param auth identifies the signed-in caregiver
 * @param profiles tells whether the signed-in account is a caregiver
 * @param circles the patients whose circles the caregiver joined
 * @param members whether each patient still shares Prescriptions with the caregiver
 * @param preferences the caregiver's choices for each patient
 * @property medications the patients' medications
 * @property coordinator schedules and cancels the reminders
 */
class RestoreCaregiverMedicationReminders(
    auth: AuthRepository = AuthRepositoryProvider.repository,
    profiles: UserProfileRepository = UserProfileRepositoryProvider.repository,
    circles: CareCircleInviteRepository = CareCircleInviteRepositoryProvider.repository,
    members: CareCircleRepository = CareCircleRepositoryProvider.repository,
    preferences: NotificationPreferencesRepository =
        NotificationPreferencesRepositoryProvider.repository,
    private val medications: MedicationRepository = MedicationRepositoryProvider.repository,
    private val coordinator: ReconcileCaregiverMedicationReminders =
        CaregiverMedicationRemindersProvider.coordinator,
) :
    CachedCaregiverReminderRestorer(
        auth,
        profiles,
        circles,
        members,
        preferences,
        CarePermission.PRESCRIPTIONS,
        NotificationCategory.MEDICATIONS,
    ) {
  override suspend fun restorePatient(
      owner: String,
      patient: JoinedCareCircle,
      enabled: Boolean,
  ): ReminderRestoration {
    // Turned off or not shared: cancelled without reading the patient's medications
    val entries = if (enabled) medications.getCachedMedications(patient.patientUid) else listOf()
    return when (coordinator.restore(owner, patient, entries, enabled)) {
      MedicationReminderSync.SYNCHRONIZED -> ReminderRestoration.COMPLETE
      MedicationReminderSync.BLOCKED -> ReminderRestoration.BLOCKED
      MedicationReminderSync.IDLE -> ReminderRestoration.IDLE
      MedicationReminderSync.FAILED -> ReminderRestoration.RETRY
    }
  }
}
