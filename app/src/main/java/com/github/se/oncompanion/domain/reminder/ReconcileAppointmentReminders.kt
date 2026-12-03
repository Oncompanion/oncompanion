// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.reminder

import com.github.se.oncompanion.model.appointment.Appointment
import com.github.se.oncompanion.model.appointment.AppointmentReminder
import com.github.se.oncompanion.model.appointment.AppointmentRepository
import com.github.se.oncompanion.model.appointment.AppointmentRepositoryProvider
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.reminder.*
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.model.user.UserProfileRepository
import com.github.se.oncompanion.model.user.UserProfileRepositoryProvider
import java.security.MessageDigest
import java.time.Clock
import java.time.Duration
import java.time.Instant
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
  ): AppointmentReminderSync {
    if (!enabled) pauseSaved(owner)
    return reconcile(owner, entries, enabled, true, removeMissing = false)
  }

  private fun reconcile(
      owner: String,
      entries: List<Appointment>,
      enabled: Boolean,
      repairUndelivered: Boolean,
      removeMissing: Boolean = true,
  ): AppointmentReminderSync = SessionAccess.immediate {
    // A late snapshot cannot schedule for an account whose auth callback has not arrived yet.
    if (auth.currentUser?.uid != owner) return@immediate AppointmentReminderSync.IDLE
    val now = clock.instant()
    val saved = plans.read(owner).toMutableMap()
    val eligible = eligibleAppointments(entries, now)
    // A cache miss is not proof of deletion; explicit cached changes still apply.
    val known = entries.map { it.id }.toSet()
    val ended = entries.filter { it.scheduledAt <= now }.map { it.id }.toSet()
    for (id in saved.keys.toList() - eligible.keys) {
      if (!removeMissing && id !in known) continue
      // An appointment that ended keeps the notification it already showed.
      if (id !in ended || !scheduler.wasDelivered(key(owner, id))) scheduler.cancel(key(owner, id))
      saved.remove(id)
      plans.write(owner, saved)
    }
    if (!enabled) {
      pause(owner, eligible, saved)
      return@immediate AppointmentReminderSync.SYNCHRONIZED
    }
    val blocked = scheduleEligible(owner, eligible, saved, now, repairUndelivered)
    if (blocked) AppointmentReminderSync.BLOCKED else AppointmentReminderSync.SYNCHRONIZED
  }

  /**
   * Schedules the [eligible] appointments whose plan in [saved] changed, recording the accepted
   * ones; whether Android blocked any of them. With [repair], the undelivered ones are scheduled
   * again.
   */
  private fun scheduleEligible(
      owner: String,
      eligible: Map<String, Candidate>,
      saved: MutableMap<String, AppointmentReminderPlan>,
      now: Instant,
      repair: Boolean,
  ): Boolean {
    var blocked = false
    for ((id, candidate) in eligible) {
      val content = text.format(candidate.appointment, zoneId ?: ZoneId.systemDefault())
      val next = planOf(candidate, content)
      // Its time passed while the reminders were off: the paused plan stays, so it never rings
      // late,
      // even when a later check repairs the undelivered reminders
      if (saved[id]?.timing == PAUSED && candidate.due <= now) continue
      if (!needsUpdate(saved[id], next, now, repair, key(owner, id))) continue
      val reminder =
          Reminder(key(owner, id), maxOf(candidate.due, now), content.title, content.text)
      if (scheduler.schedule(reminder) == ReminderScheduleResult.SCHEDULED) saved[id] = next
      else {
        saved.remove(id)
        blocked = true
      }
      // Only an accepted plan suppresses a retry; blocked permissions never count as delivery.
      plans.write(owner, saved)
    }
    return blocked
  }

  private fun planOf(candidate: Candidate, content: ReminderText): AppointmentReminderPlan {
    val appointment = candidate.appointment
    val timing = hash(listOf(appointment.scheduledAt.toString(), appointment.reminder.name))
    return AppointmentReminderPlan(candidate.due, timing, hash(listOf(content.title, content.text)))
  }

  /**
   * Cancels the alarms of every appointment in the saved plans, without waiting for the
   * appointments, and records each one as paused.
   */
  private fun pauseSaved(owner: String): AppointmentReminderSync = SessionAccess.immediate {
    if (auth.currentUser?.uid != owner) return@immediate AppointmentReminderSync.IDLE
    val saved = plans.read(owner).toMutableMap()
    for ((id, plan) in saved.toMap()) {
      if (plan.timing == PAUSED) continue
      // Android can ring late, so one whose time passed may still be waiting
      if (!scheduler.wasDelivered(key(owner, id))) scheduler.cancel(key(owner, id))
      saved[id] = plan.copy(timing = PAUSED, content = "")
    }
    plans.write(owner, saved)
    AppointmentReminderSync.SYNCHRONIZED
  }

  /**
   * Records each of the [eligible] appointments as paused in [saved], their alarms being already
   * cancelled by [pauseSaved]: the paused plan tells, once the reminders are on again, that a time
   * already passed was missed on purpose.
   */
  private fun pause(
      owner: String,
      eligible: Map<String, Candidate>,
      saved: MutableMap<String, AppointmentReminderPlan>,
  ) {
    for ((id, candidate) in eligible) saved[id] = AppointmentReminderPlan(candidate.due, PAUSED, "")
    plans.write(owner, saved)
  }

  private data class Candidate(val appointment: Appointment, val due: Instant)

  private fun eligibleAppointments(
      entries: List<Appointment>,
      now: Instant,
  ): Map<String, Candidate> =
      entries
          .mapNotNull { appointment ->
            val offset = offset(appointment.reminder) ?: return@mapNotNull null
            if (
                appointment.id.isBlank() || !appointment.isValid() || appointment.scheduledAt <= now
            )
                null
            else appointment.id to Candidate(appointment, appointment.scheduledAt.minus(offset))
          }
          .toMap()

  // Once due, unrelated edits must not replay the immediate reminder. Timing changes may.
  private fun needsUpdate(
      previous: AppointmentReminderPlan?,
      next: AppointmentReminderPlan,
      now: Instant,
      repair: Boolean,
      key: ReminderKey,
  ): Boolean {
    if (previous == null || previous.timing != next.timing) return true
    // A receipt is not proof Android retained an alarm after exact-alarm access was revoked.
    if (repair && !scheduler.wasDelivered(key)) return true
    return previous.content != next.content && previous.due > now
  }

  private fun key(owner: String, id: String) = ReminderKey(owner, "appointment", id)

  private fun hash(parts: List<String>): String =
      MessageDigest.getInstance("SHA-256")
          .digest(parts.joinToString("") { "${it.length}:$it" }.toByteArray(Charsets.UTF_8))
          .joinToString("") { "%02x".format(it) }

  private fun offset(choice: AppointmentReminder): Duration? =
      when (choice) {
        AppointmentReminder.NONE -> null
        AppointmentReminder.FIFTEEN_MINUTES -> Duration.ofMinutes(15)
        AppointmentReminder.ONE_HOUR -> Duration.ofHours(1)
        AppointmentReminder.THREE_HOURS -> Duration.ofHours(3)
        AppointmentReminder.ONE_DAY -> Duration.ofDays(1)
      }

  private companion object {
    // A plan's timing while appointment reminders are off; a real timing is a SHA-256 in hex
    const val PAUSED = "paused"
  }
}
