// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.reminder

import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.carecircle.CareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.CareCircleMembership
import com.github.se.oncompanion.model.carecircle.CareCircleRepository
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.JoinedCareCircle
import com.github.se.oncompanion.model.reminder.NotificationCategory
import com.github.se.oncompanion.model.reminder.NotificationPreferences
import com.github.se.oncompanion.model.reminder.NotificationPreferencesRepository
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.model.user.UserProfileRepository
import kotlinx.coroutines.CancellationException

/**
 * Restores one kind of caregiver reminder from the phone's cache, after a restart or while the app
 * stays closed: the checks every kind shares, so each one only reads and schedules its own items.
 * Only a caregiver's account restores anything. Each patient the caregiver joined is restored on
 * their own, so one whose membership or choice isn't in the cache, or whose read fails, is tried
 * again later without stopping the others.
 *
 * @param auth identifies the signed-in caregiver
 * @param profiles tells whether the signed-in account is a caregiver
 * @param circles the patients whose circles the caregiver joined
 * @param members whether each patient still shares [permission] with the caregiver
 * @param preferences the caregiver's choices for each patient
 * @param permission the section the patient shares for this kind of reminder
 * @param category the caregiver's choice that turns this kind of reminder on or off
 */
abstract class CachedCaregiverReminderRestorer(
    private val auth: AuthRepository,
    private val profiles: UserProfileRepository,
    private val circles: CareCircleInviteRepository,
    private val members: CareCircleRepository,
    private val preferences: NotificationPreferencesRepository,
    private val permission: CarePermission,
    private val category: NotificationCategory,
) : ReminderRestorer {
  final override suspend fun restore(): ReminderRestoration =
      try {
        val owner = auth.currentUser?.uid
        if (owner == null || profiles.getCachedProfile(owner)?.role != Role.CAREGIVER) {
          ReminderRestoration.IDLE
        } else {
          val patients = circles.getCachedJoinedCircles(owner).distinctBy { it.patientUid }
          val choices = preferences.getCachedFollowed(owner)
          val results = patients.map { checkPatient(owner, it, choices[it.patientUid]) }
          listOf(ReminderRestoration.RETRY, ReminderRestoration.BLOCKED, ReminderRestoration.IDLE)
              .firstOrNull { it in results } ?: ReminderRestoration.COMPLETE
        }
      } catch (error: Exception) {
        if (error is CancellationException) throw error
        ReminderRestoration.RETRY
      }

  /**
   * Schedules again [patient]'s reminders for the caregiver [owner], or cancels them all unless
   * [enabled]: the patient shares the section and the caregiver turned the reminders on. Called
   * with [enabled] off, it reads none of the patient's items.
   */
  protected abstract suspend fun restorePatient(
      owner: String,
      patient: JoinedCareCircle,
      enabled: Boolean,
  ): ReminderRestoration

  private suspend fun checkPatient(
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
            if (choice?.isOn(category) == false) false
            else {
              val membership = members.getCachedMembership(patient.patientUid, owner)
              check(membership != CareCircleMembership.Unconfirmed) {
                "Cached membership unavailable"
              }
              val shared =
                  membership is CareCircleMembership.Member &&
                      permission in membership.member.permissions
              // Off is ruled out above: a shared section only needs the choice to be known
              check(!shared || choice != null) { "Cached choices unavailable" }
              shared
            }
        restorePatient(owner, patient, enabled)
      } catch (error: Exception) {
        if (error is CancellationException) throw error
        ReminderRestoration.RETRY
      }
}
