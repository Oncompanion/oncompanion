// Co-authored-by: ChatGPT <noreply@openai.com>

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
  /** Nothing can be restored without a signed-in patient and cached profile. */
  IDLE,
  /**
   * All reminder kinds have been rebuilt; disabled Android permissions remain a retryable outcome.
   */
  COMPLETE,
  /** A read or scheduling operation failed; the other kind was still attempted. */
  RETRY,
}

/** One bounded restoration pass, replaceable by a fake at the Android job boundary. */
fun interface ReminderRestorer {
  /** Rebuilds eligible alarms or reports whether a retry is needed. */
  suspend fun restore(): ReminderRestoration
}

/**
 * Rebuilds cached appointment, medication and event alarms after Android discards them on reboot.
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
) : ReminderRestorer {
  override suspend fun restore(): ReminderRestoration = invoke()

  /** Restores the current patient's cached choices; a failed read never represents deletion. */
  suspend operator fun invoke(): ReminderRestoration {
    val owner = auth.currentUser?.uid ?: return ReminderRestoration.IDLE
    return try {
      if (profiles.getCachedProfile(owner)?.role != Role.PATIENT) return ReminderRestoration.IDLE
      val appointmentsOk = restoreAppointments(owner)
      val medicationsOk = restoreMedications(owner)
      val eventsOk = restoreEvents(owner)
      if (appointmentsOk && medicationsOk && eventsOk) ReminderRestoration.COMPLETE
      else ReminderRestoration.RETRY
    } catch (error: Exception) {
      if (error is CancellationException) throw error
      ReminderRestoration.RETRY
    }
  }

  private suspend fun restoreEvents(owner: String): Boolean =
      try {
        val ids = registrations.getCachedRegisteredEventIds(owner)
        // No event data or preferences are needed when there are no cached confirmations.
        val entries = events.getCachedEvents(ids)
        val enabled = if (ids.isEmpty()) true else preferences.getCached(owner).events
        eventReminders.reconcile(owner, entries, enabled, repair = true)
        true
      } catch (error: Exception) {
        if (error is CancellationException) throw error
        false
      }

  private suspend fun restoreAppointments(owner: String): Boolean =
      try {
        appointmentReminders.restore(owner, appointments.getCachedAppointments(owner))
        true
      } catch (error: Exception) {
        if (error is CancellationException) throw error
        false
      }

  private suspend fun restoreMedications(owner: String): Boolean =
      try {
        medicationReminders.restore(owner, medications.getCachedMedications(owner))
        true
      } catch (error: Exception) {
        if (error is CancellationException) throw error
        false
      }
}
