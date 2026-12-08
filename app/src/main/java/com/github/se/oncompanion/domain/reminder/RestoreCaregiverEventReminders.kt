// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.domain.reminder

import com.github.se.oncompanion.model.auth.*
import com.github.se.oncompanion.model.carecircle.*
import com.github.se.oncompanion.model.event.*
import com.github.se.oncompanion.model.reminder.*
import com.github.se.oncompanion.model.user.*
import kotlinx.coroutines.CancellationException

/** Repairs caregiver event alarms using only cached sharing, confirmations and choices. */
class RestoreCaregiverEventReminders(
    private val auth: AuthRepository = AuthRepositoryProvider.repository,
    private val profiles: UserProfileRepository = UserProfileRepositoryProvider.repository,
    private val circles: CareCircleInviteRepository = CareCircleInviteRepositoryProvider.repository,
    private val members: CareCircleRepository = CareCircleRepositoryProvider.repository,
    private val preferences: NotificationPreferencesRepository =
        NotificationPreferencesRepositoryProvider.repository,
    private val events: EventRepository = EventRepositoryProvider.repository,
    private val registrations: EventRegistrationRepository =
        EventRegistrationRepositoryProvider.repository,
    private val coordinator: ReconcileCaregiverEventReminders =
        CaregiverEventRemindersProvider.coordinator,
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
        // Explicit Off applies without reading private data, even when cached membership is
        // missing.
        val enabled =
            if (choice?.events == false) false
            else {
              val membership = members.getCachedMembership(patient.patientUid, owner)
              check(membership != CareCircleMembership.Unconfirmed) {
                "Cached membership unavailable"
              }
              val shared =
                  membership is CareCircleMembership.Member &&
                      CarePermission.EVENTS in membership.member.permissions
              shared && checkNotNull(choice) { "Cached choices unavailable" }.events
            }
        // Pausing precedes registration/catalogue reads; missing access never reads private
        // confirmations.
        if (!enabled) coordinator.restore(owner, patient, emptyList(), emptySet(), false).outcome()
        else {
          val ids = registrations.getCachedRegisteredEventIds(patient.patientUid)
          val entries = events.getCachedEvents(ids).filter { it.id in ids }
          coordinator.restore(owner, patient, entries, ids, true).outcome()
        }
      } catch (error: Exception) {
        if (error is CancellationException) throw error
        ReminderRestoration.RETRY
      }

  private fun EventReminderSync.outcome() =
      when (this) {
        EventReminderSync.SYNCHRONIZED -> ReminderRestoration.COMPLETE
        EventReminderSync.BLOCKED -> ReminderRestoration.BLOCKED
        EventReminderSync.IDLE -> ReminderRestoration.IDLE
        EventReminderSync.FAILED -> ReminderRestoration.RETRY
      }
}
