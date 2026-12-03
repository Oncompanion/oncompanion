// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.domain.reminder

import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.event.Event
import com.github.se.oncompanion.model.reminder.*
import com.github.se.oncompanion.model.session.SessionAccess
import java.security.MessageDigest
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

/** Outcome of reconciling one patient's confirmed events with device reminders. */
enum class EventReminderSync {
  IDLE,
  SYNCHRONIZED,
  BLOCKED,
}

/**
 * Schedules one reminder an elapsed hour before each confirmed event from supplied snapshots.
 *
 * @property text formats the recorded event content for Android notifications
 * @property auth identifies the account allowed to schedule
 * @property scheduler registers alarms and checks delivered reminders
 * @property plans persists account-scoped scheduling receipts
 * @property clock supplies the instant used for timing decisions
 * @property zone interprets event local times; null uses the device zone
 */
class ReconcileEventReminders(
    private val text: EventReminderText,
    private val auth: AuthRepository = AuthRepositoryProvider.repository,
    private val scheduler: ReminderScheduler = ReminderSchedulerProvider.scheduler,
    private val plans: AppointmentReminderPlans = EventReminderPlansProvider.repository,
    private val clock: Clock = Clock.systemUTC(),
    private val zone: ZoneId? = null,
) {
  /**
   * Reconciles a complete successful snapshot [entries] for [owner]. Read errors must never call
   * this with an empty list. A disabled category preserves pause receipts so re-enabling cannot
   * ring late. [enabled] controls the Events category: disabling cancels pending alarms and
   * preserves pause receipts. [repair] reschedules an unchanged plan if its alarm has not been
   * delivered, for example after Android loses an alarm. Returns IDLE for another account,
   * SYNCHRONIZED when all eligible plans are accepted or deliberately paused/skipped, and BLOCKED
   * when Android refuses at least one schedule. Storage and scheduling exceptions propagate to the
   * caller.
   */
  fun reconcile(
      owner: String,
      entries: List<Event>,
      enabled: Boolean,
      repair: Boolean = false,
  ): EventReminderSync = SessionAccess.immediate {
    if (auth.currentUser?.uid != owner) return@immediate EventReminderSync.IDLE
    val now = clock.instant()
    val eligible =
        entries
            .filter { it.id.isNotBlank() && it.title.isNotBlank() && start(it) > now }
            .associateBy { it.id }
    val ended =
        entries
            .filter { it.id.isNotBlank() && it.title.isNotBlank() && start(it) <= now }
            .map { it.id }
            .toSet()
    val saved = plans.read(owner).toMutableMap()
    // Only a successful source read may remove obsolete confirmations or deleted events.
    for (id in saved.keys.toList() - eligible.keys) {
      // Starting an event must not dismiss its notification; removal still cancels it.
      if (id !in ended || !scheduler.wasDelivered(key(owner, id))) scheduler.cancel(key(owner, id))
      saved.remove(id)
      plans.write(owner, saved)
    }
    var blocked = false
    for ((id, event) in eligible) {
      if (reconcileEntry(owner, id, event, enabled, repair, now, saved)) blocked = true
    }
    if (blocked) EventReminderSync.BLOCKED else EventReminderSync.SYNCHRONIZED
  }

  // An event keeps its own pause/delivery receipt even if another alarm is blocked.
  private fun reconcileEntry(
      owner: String,
      id: String,
      event: Event,
      enabled: Boolean,
      repair: Boolean,
      now: Instant,
      saved: MutableMap<String, AppointmentReminderPlan>,
  ): Boolean {
    val content = text.format(event)
    val next = plan(event, content)
    val previous = saved[id]
    var blocked = false
    when {
      !enabled -> {
        // Disabling reminders must keep notifications that were already displayed.
        if (!scheduler.wasDelivered(key(owner, id))) scheduler.cancel(key(owner, id))
        saved[id] = next.copy(timing = "paused:${next.timing}")
      }
      previous?.timing?.startsWith("paused:") == true && next.due <= now ->
          saved[id] = next.copy(timing = "skipped:${next.timing}")
      previous?.timing == "skipped:${next.timing}" -> return false
      needsUpdate(previous, next, now, repair, key(owner, id)) ->
          blocked = !schedule(owner, id, content, next, now, saved)
      else -> return false
    }
    // Only accepted schedules or explicit pauses suppress subsequent attempts.
    plans.write(owner, saved)
    return blocked
  }

  private fun schedule(
      owner: String,
      id: String,
      content: ReminderText,
      next: AppointmentReminderPlan,
      now: Instant,
      saved: MutableMap<String, AppointmentReminderPlan>,
  ): Boolean {
    val result =
        scheduler.schedule(
            Reminder(key(owner, id), maxOf(next.due, now), content.title, content.text)
        )
    if (result == ReminderScheduleResult.SCHEDULED) saved[id] = next else saved.remove(id)
    return result == ReminderScheduleResult.SCHEDULED
  }

  private fun start(event: Event): Instant =
      event.startDateTime.atZone(zone ?: ZoneId.systemDefault()).toInstant()

  private fun plan(event: Event, content: ReminderText): AppointmentReminderPlan {
    return AppointmentReminderPlan(
        start(event).minusSeconds(3600),
        hash(start(event).toString()),
        hash(content.title + "\u0000" + content.text),
    )
  }

  // Once due, title/location edits must not deliver the same immediate reminder again.
  private fun needsUpdate(
      previous: AppointmentReminderPlan?,
      next: AppointmentReminderPlan,
      now: Instant,
      repair: Boolean,
      key: ReminderKey,
  ): Boolean =
      previous == null ||
          previous.timing != next.timing ||
          (repair && !scheduler.wasDelivered(key)) ||
          (previous.due > now && previous.content != next.content)

  private fun key(owner: String, id: String) = ReminderKey(owner, FEATURE, id)

  private fun hash(value: String): String =
      MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).joinToString(
          ""
      ) {
        "%02x".format(it)
      }

  companion object {
    /** Namespace keeps an event distinct from an appointment with the same document ID. */
    const val FEATURE = "event"
  }
}
