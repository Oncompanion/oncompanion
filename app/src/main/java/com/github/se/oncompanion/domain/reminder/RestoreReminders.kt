// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.reminder

import com.github.se.oncompanion.model.appointment.AppointmentRepository
import com.github.se.oncompanion.model.appointment.AppointmentRepositoryProvider
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.event.*
import com.github.se.oncompanion.model.medication.MedicationRepository
import com.github.se.oncompanion.model.medication.MedicationRepositoryProvider
import com.github.se.oncompanion.model.reminder.NotificationPreferencesRepository
import com.github.se.oncompanion.model.reminder.NotificationPreferencesRepositoryProvider
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.model.user.UserProfileRepository
import com.github.se.oncompanion.model.user.UserProfileRepositoryProvider
import kotlinx.coroutines.CancellationException

/** Outcome of one bounded restoration pass, without starting long-lived repository listeners. */
enum class ReminderRestoration {
  /** Nothing can be restored without a signed-in account and cached profile. */
  IDLE,
  /** All supported reminder kinds for this account have been rebuilt. */
  COMPLETE,
  /** Android access prevents scheduling; returning from settings retries through live observers. */
  BLOCKED,
  /** A read or scheduling operation failed; the other kind was still attempted. */
  RETRY,
}

/** One bounded restoration pass, replaceable by a fake at the Android job boundary. */
fun interface ReminderRestorer {
  /** Rebuilds eligible alarms or reports whether a retry is needed. */
  suspend fun restore(): ReminderRestoration
}

/**
 * Rebuilds supported patient and caregiver alarms from cache after reboot, and renews the next
 * days' medication reminders daily while the app stays closed.
 */
class RestoreReminders(
    private val appointments: AppointmentRepository = AppointmentRepositoryProvider.repository,
    private val medications: MedicationRepository = MedicationRepositoryProvider.repository,
    private val profiles: UserProfileRepository = UserProfileRepositoryProvider.repository,
    private val auth: AuthRepository = AuthRepositoryProvider.repository,
    private val appointmentReminders: ReconcileAppointmentReminders =
        AppointmentRemindersProvider.coordinator,
    private val medicationReminders: ReconcileMedicationReminders = ReconcileMedicationReminders(),
    private val events: EventRepository = EventRepositoryProvider.repository,
    private val registrations: EventRegistrationRepository =
        EventRegistrationRepositoryProvider.repository,
    private val preferences: NotificationPreferencesRepository =
        NotificationPreferencesRepositoryProvider.repository,
    private val eventReminders: ReconcileEventReminders = EventRemindersProvider.coordinator,
    private val caregiverReminders: ReminderRestorer? = null,
) : ReminderRestorer {
  override suspend fun restore(): ReminderRestoration = invoke()

  /** Restores the current account's cached choices; a failed read never represents deletion. */
  suspend operator fun invoke(): ReminderRestoration {
    val owner = auth.currentUser?.uid ?: return ReminderRestoration.IDLE
    return try {
      when (profiles.getCachedProfile(owner)?.role) {
        Role.CAREGIVER ->
            return (caregiverReminders ?: RestoreCaregiverAppointmentReminders()).restore()
        Role.PATIENT -> Unit
        else -> return ReminderRestoration.IDLE
      }
      val appointmentsOk = restoreAppointments(owner)
      val medicationsOk = restoreMedications(owner)
      // Temporary failures need a job retry; permission blocks wait for user action.
      val results = setOf(appointmentsOk, medicationsOk, restoreEvents(owner))
      listOf(ReminderRestoration.RETRY, ReminderRestoration.BLOCKED, ReminderRestoration.IDLE)
          .firstOrNull { it in results } ?: ReminderRestoration.COMPLETE
    } catch (error: Exception) {
      if (error is CancellationException) throw error
      ReminderRestoration.RETRY
    }
  }

  private suspend fun restoreEvents(owner: String): ReminderRestoration =
      try {
        val ids = registrations.getCachedRegisteredEventIds(owner)
        val entries = events.getCachedEvents(ids)
        val enabled = ids.isEmpty() || preferences.getCached(owner).events
        when (eventReminders.reconcile(owner, entries, enabled, repair = true, knownIds = ids)) {
          EventReminderSync.SYNCHRONIZED -> ReminderRestoration.COMPLETE
          EventReminderSync.BLOCKED -> ReminderRestoration.BLOCKED
          EventReminderSync.IDLE -> ReminderRestoration.IDLE
          EventReminderSync.FAILED -> ReminderRestoration.RETRY
        }
      } catch (error: Exception) {
        if (error is CancellationException) throw error
        ReminderRestoration.RETRY
      }

  private suspend fun restoreAppointments(owner: String): ReminderRestoration =
      try {
        val enabled = preferences.getCached(owner).appointments
        val entries = if (enabled) appointments.getCachedAppointments(owner) else emptyList()
        when (appointmentReminders.restore(owner, entries, enabled)) {
          AppointmentReminderSync.SYNCHRONIZED -> ReminderRestoration.COMPLETE
          AppointmentReminderSync.BLOCKED -> ReminderRestoration.BLOCKED
          AppointmentReminderSync.IDLE -> ReminderRestoration.IDLE
          AppointmentReminderSync.FAILED -> ReminderRestoration.RETRY
        }
      } catch (error: Exception) {
        if (error is CancellationException) throw error
        ReminderRestoration.RETRY
      }

  private suspend fun restoreMedications(owner: String): ReminderRestoration =
      try {
        val enabled = preferences.getCached(owner).medications
        val entries = if (enabled) medications.getCachedMedications(owner) else emptyList()
        when (medicationReminders.restore(owner, entries, enabled)) {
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
