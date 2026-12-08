// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.reminder

import com.github.se.oncompanion.model.appointment.Appointment
import com.github.se.oncompanion.model.appointment.AppointmentReminder
import com.github.se.oncompanion.model.reminder.*
import com.github.se.oncompanion.model.session.SessionAccess
import java.security.MessageDigest
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** Shared appointment timing, deduplication and pause policy, with feature-isolated receipts. */
internal class AppointmentReminderReconciliation(
    private val scheduler: ReminderScheduler,
    private val plans: AppointmentReminderPlans,
    private val clock: Clock,
    private val zoneId: ZoneId?,
    private val feature: String = "appointment",
) {
  /**
   * Cancels delivery during an observation failure, retaining suppression if the due time passes.
   */
  fun suspendDelivery(owner: String) = SessionAccess.immediate {
    val saved = plans.read(owner).toMutableMap()
    for (id in saved.keys.toList()) {
      scheduler.cancel(key(owner, id))
      saved[id] = saved.getValue(id).copy(timing = PAUSED)
      plans.write(owner, saved)
    }
  }

  /**
   * Pauses [owner]'s saved alarms without a fresh snapshot, limited to [ids] when supplied.
   * Delivered notifications remain visible.
   */
  fun pauseSaved(owner: String, ids: Set<String>? = null): AppointmentReminderSync =
      SessionAccess.immediate {
        val saved = plans.read(owner).toMutableMap()
        for ((id, plan) in saved.toMap()) {
          if ((ids != null && id !in ids) || plan.timing == PAUSED) continue
          // Android may ring late; only a consumed delivery is safe to leave displayed.
          if (!scheduler.wasDelivered(key(owner, id))) scheduler.cancel(key(owner, id))
          saved[id] = plan.copy(timing = PAUSED, content = "")
        }
        plans.write(owner, saved)
        AppointmentReminderSync.SYNCHRONIZED
      }

  /** Repairs cached entries without treating absent records as deletions. */
  fun restore(
      owner: String,
      entries: List<Appointment>,
      enabled: Boolean,
      text: AppointmentReminderText,
  ): AppointmentReminderSync = SessionAccess.immediate {
    if (!enabled) pauseSaved(owner)
    reconcile(
        owner,
        Snapshot(entries, complete = false),
        enabled,
        true,
        text,
        emptySet(),
        emptySet(),
    )
  }

  /**
   * An appointment read whose unresolved identities must not be mistaken for deletions.
   *
   * @property entries appointments supplied by the current successful reads
   * @property complete whether absent identities may be treated as deleted
   * @property retained identities whose access is confirmed but whose data is still loading
   * @property repairIds identities eligible for undelivered-alarm repair; null permits all, while
   *   an empty set permits none. Only used when repair is requested.
   */
  data class Snapshot(
      val entries: List<Appointment>,
      val complete: Boolean,
      val retained: Set<String> = emptySet(),
      val repairIds: Set<String>? = null,
  )

  /**
   * Reconciles [snapshot] for [owner] using [text]. [enabled] controls the feature; [disabled]
   * pauses individual choices and [suspended] preserves suppression after uncertain access.
   * [repairUndelivered] rebuilds unchanged alarms that Android may have lost. Returns BLOCKED when
   * any eligible alarm is refused, otherwise SYNCHRONIZED.
   */
  fun reconcile(
      owner: String,
      snapshot: Snapshot,
      enabled: Boolean,
      repairUndelivered: Boolean,
      text: AppointmentReminderText,
      disabled: Set<String> = emptySet(),
      suspended: Set<String> = emptySet(),
  ): AppointmentReminderSync = SessionAccess.immediate {
    val entries = snapshot.entries
    val now = clock.instant()
    val saved = plans.read(owner).toMutableMap()
    val eligible = eligibleAppointments(entries, now)
    removeObsolete(owner, snapshot, eligible.keys, saved, suspended, now)
    if (!enabled) {
      pause(owner, eligible, saved)
      return@immediate AppointmentReminderSync.SYNCHRONIZED
    }
    val repairIds = if (repairUndelivered) snapshot.repairIds ?: eligible.keys else emptySet()
    val blocked = scheduleEligible(owner, eligible, saved, now, text, disabled, repairIds)
    if (blocked) AppointmentReminderSync.BLOCKED else AppointmentReminderSync.SYNCHRONIZED
  }

  // A successful access check followed by data loading must not remove an existing alarm.
  private fun removeObsolete(
      owner: String,
      snapshot: Snapshot,
      eligible: Set<String>,
      saved: MutableMap<String, AppointmentReminderPlan>,
      suspended: Set<String>,
      now: Instant,
  ) {
    val entries = snapshot.entries
    val known = entries.map { it.id }.toSet()
    val ended = entries.filter { it.scheduledAt <= now }.map { it.id }.toSet()
    for (id in saved.keys.toList() - eligible) {
      // Missing cached entries are unknown; explicit cached edits still update their alarms.
      if (id in snapshot.retained || (!snapshot.complete && id !in known)) continue
      // Keep a shown notification when its appointment ends, but still cancel revoked access.
      if (id !in ended || !scheduler.wasDelivered(key(owner, id))) scheduler.cancel(key(owner, id))
      // Unknown access cancels delivery but keeps missed-time suppression for a later answer.
      if (id in suspended) saved[id] = saved.getValue(id).copy(timing = PAUSED)
      else saved.remove(id)
      plans.write(owner, saved)
    }
  }

  /**
   * Schedules the [eligible] appointments whose plan in [saved] changed, recording the accepted
   * ones; whether Android blocked any of them. Undelivered identities in [repairIds] are scheduled
   * again even when their receipts are unchanged.
   */
  private fun scheduleEligible(
      owner: String,
      eligible: Map<String, Candidate>,
      saved: MutableMap<String, AppointmentReminderPlan>,
      now: Instant,
      text: AppointmentReminderText,
      disabled: Set<String>,
      repairIds: Set<String>,
  ): Boolean {
    var blocked = false
    for ((id, candidate) in eligible) {
      if (id in disabled) {
        pause(owner, mapOf(id to candidate), saved)
        continue
      }
      val content = text.format(candidate.appointment, zoneId ?: ZoneId.systemDefault())
      val next = planOf(candidate, content)
      // Keep the pause marker so a later repair cannot replay a time missed while disabled.
      if (saved[id]?.timing == PAUSED && candidate.due <= now) continue
      if (
          !needsUpdate(
              saved[id],
              next,
              now,
              id in repairIds,
              key(owner, id),
          )
      )
          continue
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
   * Cancels the alarms of the [eligible] appointments, and records each one as paused in [saved]:
   * the paused plan tells, once the reminders are on again, that a time already passed was missed
   * on purpose. One that already rang keeps its notification.
   */
  private fun pause(
      owner: String,
      eligible: Map<String, Candidate>,
      saved: MutableMap<String, AppointmentReminderPlan>,
  ) {
    for ((id, candidate) in eligible) {
      val previous = saved[id]
      if (
          previous != null && previous.timing != PAUSED && !scheduler.wasDelivered(key(owner, id))
      ) {
        scheduler.cancel(key(owner, id))
      }
      saved[id] = AppointmentReminderPlan(candidate.due, PAUSED, "")
    }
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

  private fun key(owner: String, id: String) = ReminderKey(owner, feature, id)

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
