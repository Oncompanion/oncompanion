// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.domain.reminder

import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.event.*
import com.github.se.oncompanion.model.reminder.*
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.model.user.*
import java.security.MessageDigest
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*

/** Outcome of reconciling one patient's confirmed events with device reminders. */
enum class EventReminderSync {
  IDLE,
  SYNCHRONIZED,
  BLOCKED,
  FAILED,
}

/**
 * Schedules one-hour reminders from supplied snapshots or live patient observations.
 *
 * @property text formats the recorded event content for Android notifications
 * @property auth identifies the account allowed to schedule
 * @property scheduler registers alarms and checks delivered reminders
 * @property plans persists account-scoped scheduling receipts
 * @property clock supplies the instant used for timing decisions
 * @property zone interprets event local times; null uses the device zone
 * @property events supplies upcoming event snapshots
 * @property registrations supplies the patient's confirmed event IDs
 * @property preferences supplies independent notification category choices
 * @property feature separates patient and caregiver alarm identities
 * @property itemPrefix qualifies event identities within the supplied receipt store
 * @property profiles limits observation to patient accounts
 */
class ReconcileEventReminders(
    private val text: EventReminderText,
    private val auth: AuthRepository = AuthRepositoryProvider.repository,
    private val scheduler: ReminderScheduler = ReminderSchedulerProvider.scheduler,
    private val plans: AppointmentReminderPlans = EventReminderPlansProvider.repository,
    private val clock: Clock = Clock.systemUTC(),
    private val zone: ZoneId? = null,
    private val events: EventRepository = EventRepositoryProvider.repository,
    private val registrations: EventRegistrationRepository =
        EventRegistrationRepositoryProvider.repository,
    private val preferences: NotificationPreferencesRepository =
        NotificationPreferencesRepositoryProvider.repository,
    private val profiles: UserProfileRepository = UserProfileRepositoryProvider.repository,
    private val feature: String = FEATURE,
    private val itemPrefix: String = "",
) {
  /** Follows confirmed events and category preferences; a failed read never means deletion. */
  @OptIn(ExperimentalCoroutinesApi::class)
  fun observe(repairUndelivered: Boolean = false): Flow<EventReminderSync> =
      auth
          .observeCurrentUser()
          .flatMapLatest { user ->
            if (user == null) flowOf(EventReminderSync.IDLE)
            else
                profiles
                    .observeProfile(user.uid)
                    .flatMapLatest { profile ->
                      if (profile?.role != Role.PATIENT) flowOf(EventReminderSync.IDLE)
                      else {
                        var repair = repairUndelivered
                        preferences
                            .observe(user.uid)
                            .map { it.events }
                            .distinctUntilChanged()
                            .flatMapLatest { enabled ->
                              val updates =
                                  combine(
                                      events.getUpcomingEvents(),
                                      registrations.observeRegisteredEventIds(user.uid),
                                  ) { entries, confirmed ->
                                    reconcile(
                                            user.uid,
                                            entries.filter { it.id in confirmed },
                                            enabled,
                                            repair,
                                            confirmed,
                                        )
                                        .also { repair = false }
                                  }
                              // Off must cancel saved alarms even when event data cannot be read.
                              (if (enabled) updates
                                  else updates.onStart { emit(pauseSaved(user.uid)) })
                                  .failuresAsState()
                            }
                      }
                    }
                    .failuresAsState()
          }
          .failuresAsState()

  private fun Flow<EventReminderSync>.failuresAsState(): Flow<EventReminderSync> = catch { error ->
    if (error is CancellationException) throw error
    emit(EventReminderSync.FAILED)
  }

  /**
   * Reconciles a complete successful snapshot [entries] for [owner]. Read errors must never call
   * this with an empty list. A disabled category preserves pause receipts so re-enabling cannot
   * ring late. [enabled] controls the Events category: disabling cancels pending alarms and
   * preserves pause receipts. [repair] reschedules an unchanged plan if its alarm has not been
   * delivered, for example after Android loses an alarm. Returns IDLE for another account,
   * SYNCHRONIZED when all eligible plans are accepted or deliberately paused/skipped, and BLOCKED
   * when Android refuses at least one schedule. Storage and scheduling exceptions propagate to the
   * caller. [confirmedIds] can include IDs omitted by an upcoming-only query: a delivered
   * notification is preserved once its saved start has passed, without creating a new alarm.
   * [knownIds] restricts cache-only removal to confirmed cached identities; null denotes a complete
   * live snapshot.
   */
  fun reconcile(
      owner: String,
      entries: List<Event>,
      enabled: Boolean,
      repair: Boolean = false,
      confirmedIds: Set<String> = entries.map { it.id }.toSet(),
      knownIds: Set<String>? = null,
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
    removeObsolete(owner, saved, eligible.keys, knownIds, now, ended, confirmedIds)
    var blocked = false
    for ((id, event) in eligible) {
      if (reconcileEntry(owner, id, event, enabled, repair, now, saved)) blocked = true
    }
    if (blocked) EventReminderSync.BLOCKED else EventReminderSync.SYNCHRONIZED
  }

  // An incomplete cache may invalidate only event identities it actually confirmed.
  private fun removeObsolete(
      owner: String,
      saved: MutableMap<String, AppointmentReminderPlan>,
      eligible: Set<String>,
      knownIds: Set<String>?,
      now: Instant,
      ended: Set<String>,
      confirmedIds: Set<String>,
  ) {
    for (id in saved.keys.toList() - eligible) {
      if (knownIds != null && id !in knownIds) continue
      val started =
          id in ended || (id in confirmedIds && saved.getValue(id).due.plusSeconds(3600) <= now)
      if (!started || !scheduler.wasDelivered(key(owner, id))) scheduler.cancel(key(owner, id))
      saved.remove(id)
      plans.write(owner, saved)
    }
  }

  /**
   * Stops alarms and displayed notifications while access is uncertain, retaining pause receipts.
   */
  internal fun suspendSaved(owner: String) = SessionAccess.immediate {
    if (auth.currentUser?.uid == owner) {
      val saved = plans.read(owner).toMutableMap()
      for ((id, plan) in saved.toMap()) {
        scheduler.cancel(key(owner, id))
        saved[id] =
            plan.copy(timing = PAUSED + plan.timing.removePrefix(PAUSED).removePrefix(SKIPPED))
        plans.write(owner, saved)
      }
    }
  }

  // A preference change cannot depend on a successful events/confirmations read.
  internal fun pauseSaved(owner: String): EventReminderSync = SessionAccess.immediate {
    if (auth.currentUser?.uid != owner) return@immediate EventReminderSync.IDLE
    val saved = plans.read(owner).toMutableMap()
    for ((id, plan) in saved.toMap()) {
      if (plan.timing.startsWith(PAUSED)) continue
      if (!scheduler.wasDelivered(key(owner, id))) scheduler.cancel(key(owner, id))
      saved[id] = plan.copy(timing = PAUSED + plan.timing.removePrefix(SKIPPED))
      plans.write(owner, saved)
    }
    EventReminderSync.SYNCHRONIZED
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
        saved[id] = next.copy(timing = PAUSED + next.timing)
      }
      previous?.timing?.startsWith(PAUSED) == true && next.due <= now ->
          saved[id] = next.copy(timing = SKIPPED + next.timing)
      previous?.timing == SKIPPED + next.timing -> return false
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

  private fun key(owner: String, id: String) = ReminderKey(owner, feature, itemPrefix + id)

  private fun hash(value: String): String =
      MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8)).joinToString(
          ""
      ) {
        "%02x".format(it)
      }

  companion object {
    private const val PAUSED = "paused:"
    private const val SKIPPED = "skipped:"

    /** Namespace keeps an event distinct from an appointment with the same document ID. */
    const val FEATURE = "event"
  }
}
