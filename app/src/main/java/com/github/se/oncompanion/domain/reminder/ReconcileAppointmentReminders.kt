// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.reminder

import com.github.se.oncompanion.model.appointment.Appointment
import com.github.se.oncompanion.model.appointment.AppointmentRepository
import com.github.se.oncompanion.model.appointment.AppointmentRepositoryProvider
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.reminder.*
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.model.user.UserProfileRepository
import com.github.se.oncompanion.model.user.UserProfileRepositoryProvider
import java.time.Clock
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*

/** Reconciliation outcome; activation will decide where to expose/retry blocked or failed work. */
enum class AppointmentReminderSync {
  IDLE,
  SYNCHRONIZED,
  BLOCKED,
  FAILED,
}

/**
 * Reconciles the signed-in patient's appointment snapshots with device alarms. Nothing starts until
 * [observe] is collected by the Activity-owned integration. Receipts suppress repeated immediate
 * scheduling across normal process recreation, not a device reboot or an atomic transaction between
 * preferences and AlarmManager. Reboot recovery invokes the same repair rules from cached data.
 * While appointment reminders are disabled in [NotificationPreferences], none is scheduled;
 * re-enabling them never rings a reminder whose time passed while disabled.
 */
class ReconcileAppointmentReminders(
    private val text: AppointmentReminderText,
    private val appointments: AppointmentRepository = AppointmentRepositoryProvider.repository,
    private val auth: AuthRepository = AuthRepositoryProvider.repository,
    private val profiles: UserProfileRepository = UserProfileRepositoryProvider.repository,
    private val scheduler: ReminderScheduler = ReminderSchedulerProvider.scheduler,
    private val plans: AppointmentReminderPlans = AppointmentReminderPlansProvider.repository,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val zoneId: ZoneId? = null,
    private val preferences: NotificationPreferencesRepository =
        NotificationPreferencesRepositoryProvider.repository,
) {
  private val reconciliation = AppointmentReminderReconciliation(scheduler, plans, clock, zoneId)

  /**
   * Follows this patient's cached appointments, including caregiver edits; failures are not
   * deletion. A failure ends the affected observation: recollect to resume appointment updates and
   * retry blocked work (an account change also starts a new patient observation). Account changes
   * stop the previous observation. Recheck undelivered receipts on resume to repair alarms removed
   * by Android; consumed deliveries never replay solely because settings or the app were reopened.
   */
  @OptIn(ExperimentalCoroutinesApi::class)
  fun observe(repairUndelivered: Boolean = false): Flow<AppointmentReminderSync> =
      auth
          .observeCurrentUser()
          .flatMapLatest { user ->
            if (user == null) flowOf(AppointmentReminderSync.IDLE)
            else observePatient(user.uid, repairUndelivered)
          }
          .failuresAsState()

  @OptIn(ExperimentalCoroutinesApi::class)
  private fun observePatient(
      owner: String,
      repairUndelivered: Boolean,
  ): Flow<AppointmentReminderSync> =
      profiles
          .observeProfile(owner)
          .flatMapLatest { profile ->
            if (profile?.role != Role.PATIENT) flowOf(AppointmentReminderSync.IDLE)
            else {
              var first = repairUndelivered
              preferences
                  .observe(owner)
                  .map { it.appointments }
                  .distinctUntilChanged()
                  .flatMapLatest { enabled ->
                    val updates =
                        appointments.observeAppointments(owner).map { entries ->
                          reconcile(owner, entries, enabled, first).also { first = false }
                        }
                    // Off doesn't wait for the appointments: one that loads late or fails to load
                    // must not leave an alarm
                    (if (enabled) updates else updates.onStart { emit(pauseSaved(owner)) })
                        // A failed read stops only these updates: turning reminders off is still
                        // followed
                        .failuresAsState()
                  }
            }
          }
          .failuresAsState()

  // Keep failures local to their observation, while cancellation must still stop the old account.
  private fun Flow<AppointmentReminderSync>.failuresAsState(): Flow<AppointmentReminderSync> =
      catch { error ->
        if (error is CancellationException) throw error
        emit(AppointmentReminderSync.FAILED)
      }

  /**
   * Rebuilds [owner]'s cached reminders using the same timing and deduplication rules as live
   * updates.
   */
  internal fun restore(
      owner: String,
      entries: List<Appointment>,
      enabled: Boolean = true,
  ): AppointmentReminderSync = SessionAccess.immediate {
    if (auth.currentUser?.uid != owner) AppointmentReminderSync.IDLE
    else reconciliation.restore(owner, entries, enabled, text)
  }

  private fun reconcile(
      owner: String,
      entries: List<Appointment>,
      enabled: Boolean,
      repairUndelivered: Boolean,
  ): AppointmentReminderSync = SessionAccess.immediate {
    if (auth.currentUser?.uid != owner) AppointmentReminderSync.IDLE
    else
        reconciliation.reconcile(
            owner,
            AppointmentReminderReconciliation.Snapshot(entries, complete = true),
            enabled,
            repairUndelivered,
            text,
        )
  }

  // Turning a category off must cancel saved alarms even when appointment data cannot load.
  private fun pauseSaved(owner: String): AppointmentReminderSync = SessionAccess.immediate {
    if (auth.currentUser?.uid != owner) AppointmentReminderSync.IDLE
    else reconciliation.pauseSaved(owner)
  }
}
