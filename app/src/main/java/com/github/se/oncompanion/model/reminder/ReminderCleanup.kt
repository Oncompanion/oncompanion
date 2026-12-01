// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.model.reminder

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.core.content.edit
import androidx.core.net.toUri

/** Cancels an account's device reminders and forgets receipts only after cancellation succeeds. */
fun interface ReminderCleanup {
  /** Cleans [ownerUid] without the session gate, which is already closed during sign-out. */
  fun clear(ownerUid: String?)
}

/** Durable cancellation queue: retries survive lost authentication and partial Android failures. */
class ReminderCleanupPreferences(
    context: Context,
    private val scheduler: ReminderScheduler,
) : ReminderCleanup {
  private val context = context.applicationContext
  private val queue = this.context.getSharedPreferences("reminder_cleanup", Context.MODE_PRIVATE)
  private val deliveries =
      this.context.getSharedPreferences("reminder_deliveries", Context.MODE_PRIVATE)

  override fun clear(ownerUid: String?) {
    if (ownerUid == null) return
    synchronized(ReminderDeliveries.lock) {
      val pending =
          queue.getStringSet(ownerUid, emptySet()).orEmpty() +
              deliveries.all.keys.filter { keyOf(it)?.ownerUid == ownerUid }
      // Cancellation invalidates delivery versions first; this queue must outlive that step.
      queue.edit {
        putStringSet(ownerUid, pending)
        check(commit()) { "Could not save reminder cleanup" }
      }
      for (tag in pending) {
        val key = checkNotNull(keyOf(tag)) { "Invalid cleanup identity" }
        check(key.ownerUid == ownerUid) { "Cleanup owner mismatch" }
        scheduler.cancel(key)
      }
      for (name in
          listOf(
              "appointment_reminder_plans",
              "medication_reminder_plans",
              EventReminderPlansProvider.PREFERENCES_NAME,
          )) {
        context.getSharedPreferences(name, Context.MODE_PRIVATE).edit {
          remove(ownerUid)
          check(commit()) { "Could not clear reminder receipts" }
        }
      }
      queue.edit {
        remove(ownerUid)
        check(commit()) { "Could not finish reminder cleanup" }
      }
    }
  }

  private fun keyOf(tag: String): ReminderKey? {
    val uri = tag.toUri()
    val parts = uri.pathSegments.toList()
    if (
        uri.scheme != "oncompanion-reminder" ||
            uri.authority != "local" ||
            parts.size != 3 ||
            parts.any { it.isBlank() }
    )
        return null
    return ReminderKey(parts[0], parts[1], parts[2])
  }
}

/** Installs device cleanup before the sign-out coordinator can start. */
object ReminderCleanupProvider {
  private var current: ReminderCleanup? = null
  /**
   * Resolves at cleanup time so installation may follow construction of the sign-out coordinator.
   */
  val cleanup: ReminderCleanup = ReminderCleanup { current?.clear(it) }

  /** Keeps an existing installation across Activity recreation. */
  @Synchronized
  fun install(context: Context) {
    if (current == null)
        current = ReminderCleanupPreferences(context, AlarmReminderScheduler(context))
  }

  /** Restores the uninstalled boundary between tests. */
  @VisibleForTesting
  internal fun reset() {
    current = null
  }
}
