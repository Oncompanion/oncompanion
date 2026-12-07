// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.reminder

import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.MedicationRepository
import com.github.se.oncompanion.model.medication.MedicationRepositoryProvider
import com.github.se.oncompanion.model.reminder.MedicationReminderPlan
import com.github.se.oncompanion.model.reminder.MedicationReminderPlans
import com.github.se.oncompanion.model.reminder.MedicationReminderPlansProvider
import com.github.se.oncompanion.model.reminder.NotificationPreferences
import com.github.se.oncompanion.model.reminder.NotificationPreferencesRepository
import com.github.se.oncompanion.model.reminder.NotificationPreferencesRepositoryProvider
import com.github.se.oncompanion.model.reminder.Reminder
import com.github.se.oncompanion.model.reminder.ReminderKey
import com.github.se.oncompanion.model.reminder.ReminderScheduleResult
import com.github.se.oncompanion.model.reminder.ReminderScheduler
import com.github.se.oncompanion.model.reminder.ReminderSchedulerProvider
import com.github.se.oncompanion.model.session.SessionAccess
import java.security.MessageDigest
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** What the last check of the medication reminders did, for the caller to show or retry. */
enum class MedicationReminderSync {
  /** No one is signed in. */
  IDLE,
  /** Every reminder is scheduled. */
  SYNCHRONIZED,
  /** Android blocks notifications or exact alarms: the blocked ones are tried again next time. */
  BLOCKED,
  /**
   * The medications couldn't be read: nothing was cancelled, and turning medication reminders off
   * still cancels them. The caller collects again to read the medications.
   */
  FAILED,
}

/**
 * Keeps the phone's alarms in step with the signed-in patient's medication reminders: one per
 * reminder time, every day from the start date to the end of the duration. Only the next
 * [WINDOW_DAYS] days are scheduled, as each alarm rings once: collecting [observe] again, when the
 * app opens, or the daily background renewal (through [restore]) schedules the following days. A
 * time already passed is never caught up. While the patient turns medication reminders off in their
 * [NotificationPreferences], none is scheduled.
 *
 * The reminder says the medication's name, dosage and frequency as recorded: it only helps the
 * patient remember, never says whether to take it. Live observation and finite cached restoration
 * use the same scheduling policy.
 */
class ReconcileMedicationReminders(
    private val medications: MedicationRepository = MedicationRepositoryProvider.repository,
    private val auth: AuthRepository = AuthRepositoryProvider.repository,
    private val scheduler: ReminderScheduler = ReminderSchedulerProvider.scheduler,
    private val plans: MedicationReminderPlans = MedicationReminderPlansProvider.repository,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val zoneId: ZoneId? = null,
    private val preferences: NotificationPreferencesRepository =
        NotificationPreferencesRepositoryProvider.repository,
) {

  /**
   * Follows the signed-in account's medications and schedules or cancels their reminders after each
   * change. Only confirmed prescriptions count: one a caregiver added reminds of nothing until the
   * patient confirms it. After [MedicationReminderSync.FAILED] the medications are no longer
   * followed, only the choice to turn their reminders off, and the caller collects again.
   *
   * @param repairUndelivered schedule again, on the first snapshot, every reminder still to come:
   *   Android removes the app's alarms when it loses the exact alarm access, and the saved list
   *   can't tell. One that already rang is in the past, so it never rings again.
   */
  @OptIn(ExperimentalCoroutinesApi::class)
  fun observe(repairUndelivered: Boolean = false): Flow<MedicationReminderSync> =
      auth
          .observeCurrentUser()
          .flatMapLatest { user ->
            if (user == null) flowOf(MedicationReminderSync.IDLE)
            else {
              var repair = repairUndelivered
              preferences
                  .observe(user.uid)
                  .map { it.medications }
                  .distinctUntilChanged()
                  .flatMapLatest { enabled ->
                    // Off, no reminder is wanted: the scheduled ones are cancelled without waiting
                    // for the medications, which may load late or fail to load
                    if (!enabled) flow { emit(cancelAll(user.uid)) }
                    else
                        medications
                            .observeMedications(user.uid)
                            .map { entries ->
                              reconcile(user.uid, entries, repair).also { repair = false }
                            }
                            // A failed read stops only these updates: turning reminders off is
                            // still followed
                            .orFailed()
                  }
                  .orFailed()
            }
          }
          .orFailed()

  // A failure ends this observation, but cancelling it (the account changed) is not one
  private fun Flow<MedicationReminderSync>.orFailed() = catch { error ->
    if (error is CancellationException) throw error
    emit(MedicationReminderSync.FAILED)
  }

  /**
   * Rebuilds [owner]'s cached reminders using the same timing and deduplication rules as live
   * updates.
   */
  internal fun restore(
      owner: String,
      entries: List<Medication>,
      enabled: Boolean = true,
  ): MedicationReminderSync =
      if (enabled) reconcile(owner, entries, true, removeMissing = false) else cancelAll(owner)

  private fun reconcile(
      owner: String,
      entries: List<Medication>,
      repair: Boolean,
      removeMissing: Boolean = true,
  ): MedicationReminderSync = SessionAccess.immediate {
    // A late snapshot can't schedule for an account that signed out in the meantime
    if (auth.currentUser?.uid != owner) return@immediate MedicationReminderSync.IDLE
    val now = clock.instant()
    val zone = zoneId ?: ZoneId.systemDefault()
    val wanted = entries.flatMap { upcoming(owner, it, now, zone) }.associateBy { it.key.itemId }
    val saved = plans.read(owner).toMutableMap()
    // Preserve records for medications absent from a possibly incomplete device cache.
    val known = if (removeMissing) null else entries.map { "${it.prescriptionId}/${it.id}" }.toSet()
    cancelRemoved(owner, wanted.keys, saved, now, known)
    val blocked = scheduler.scheduleWanted(wanted, saved, repair)
    plans.write(owner, saved)
    if (blocked) MedicationReminderSync.BLOCKED else MedicationReminderSync.SYNCHRONIZED
  }

  /**
   * Cancels the [saved] reminders no longer [wanted]; one that already rang keeps its notification.
   */
  private fun cancelRemoved(
      owner: String,
      wanted: Set<String>,
      saved: MutableMap<String, MedicationReminderPlan>,
      now: Instant,
      known: Set<String>?,
  ) {
    for ((id, plan) in saved.toMap()) {
      if (id in wanted || (known != null && id.substringBeforeLast('@') !in known)) continue
      if (plan.due > now) scheduler.cancel(key(owner, id))
      saved.remove(id)
    }
  }

  /**
   * Cancels every saved reminder, without waiting for the medications; one that already rang keeps
   * its notification.
   */
  private fun cancelAll(owner: String): MedicationReminderSync = SessionAccess.immediate {
    if (auth.currentUser?.uid != owner) return@immediate MedicationReminderSync.IDLE
    for (id in plans.read(owner).keys) {
      // Android can ring late, so one whose time passed may still be waiting
      if (!scheduler.wasDelivered(key(owner, id))) scheduler.cancel(key(owner, id))
    }
    plans.write(owner, emptyMap())
    MedicationReminderSync.SYNCHRONIZED
  }

  /** The reminders of [medication] still to ring in the next [WINDOW_DAYS] days. */
  private fun upcoming(
      owner: String,
      medication: Medication,
      now: Instant,
      zone: ZoneId,
  ): List<Reminder> {
    val text =
        listOfNotNull(medication.dosage, medication.frequency)
            .filter { it.isNotBlank() }
            .joinToString(" · ")
    return upcomingTimes(medication, now, zone).map { (id, at) ->
      Reminder(key(owner, id), at, medication.name, text)
    }
  }

  private fun key(owner: String, id: String) = ReminderKey(owner, FEATURE, id)

  companion object {
    /** The days scheduled ahead: at most 12 alarms per medication, far below Android's limit. */
    const val WINDOW_DAYS = 3L

    /** The [ReminderKey.feature] of medication reminders. */
    const val FEATURE = "medication"

    /**
     * The times [medication] rings in the next [WINDOW_DAYS] days that are still to come, in order,
     * by reminder ID: its prescription, then its ID, day and time (`rx/med@2030-01-01T18:00`).
     */
    internal fun upcomingTimes(
        medication: Medication,
        now: Instant,
        zone: ZoneId,
    ): List<Pair<String, Instant>> {
      val today = now.atZone(zone).toLocalDate()
      val lastDay = medication.durationDays?.let { medication.startDate.plusDays(it - 1L) }
      return (0L until WINDOW_DAYS)
          .map { today.plusDays(it) }
          .filter { it >= medication.startDate && (lastDay == null || it <= lastDay) }
          .flatMap { day ->
            medication.reminderTimes.mapNotNull { time ->
              // The patient chose the time on their phone, so it rings at that time where it is
              val at = day.atTime(time).atZone(zone).toInstant()
              // The prescription leads, so a tapped reminder knows which one to open
              val id = "${medication.prescriptionId}/${medication.id}@${day}T$time"
              if (at > now) id to at else null
            }
          }
    }

    /** A hash of a reminder's text, so the phone never keeps a second copy of it. */
    internal fun contentHash(vararg parts: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(parts.joinToString("") { "${it.length}:$it" }.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    /** The prescription a medication reminder's [ReminderKey.itemId] is about, if it says one. */
    fun prescriptionOf(itemId: String): String? =
        itemId.substringBefore('/', "").takeIf { it.isNotBlank() }
  }
}

/**
 * Schedules the [wanted] medication reminders not already in [saved], recording the accepted ones;
 * whether Android blocked any of them. With [repair], the saved ones are scheduled again too.
 */
internal fun ReminderScheduler.scheduleWanted(
    wanted: Map<String, Reminder>,
    saved: MutableMap<String, MedicationReminderPlan>,
    repair: Boolean,
): Boolean {
  var blocked = false
  for ((id, reminder) in wanted) {
    val plan =
        MedicationReminderPlan(
            reminder.at,
            ReconcileMedicationReminders.contentHash(reminder.title, reminder.text),
        )
    if (saved[id] == plan && !repair) continue
    if (schedule(reminder) == ReminderScheduleResult.SCHEDULED) saved[id] = plan
    else {
      // Not recorded, so the next collection tries it again
      saved.remove(id)
      blocked = true
    }
  }
  return blocked
}
