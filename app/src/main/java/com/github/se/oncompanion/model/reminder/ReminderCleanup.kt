// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.reminder

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.core.content.edit
import androidx.core.net.toUri
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider

/** Cancels an account's device reminders and forgets receipts only after cancellation succeeds. */
fun interface ReminderCleanup {
  /**
   * Cleans [ownerUid] behind the closed session gate; null recovers every tracked account only when
   * authentication is empty and the interrupted cleanup has no recoverable owner.
   */
  fun clear(ownerUid: String?)
}

/**
 * Durable cancellation queue: retries survive lost authentication and partial Android failures.
 *
 * @param context supplies the application's local reminder stores
 * @property scheduler cancels alarms and displayed notifications before receipts are removed
 * @property auth guards ownerless recovery against clearing a newly authenticated session
 */
class ReminderCleanupPreferences(
    context: Context,
    private val scheduler: ReminderScheduler,
    private val auth: AuthRepository = AuthRepositoryProvider.repository,
) : ReminderCleanup {
  private val context = context.applicationContext
  private val queue = this.context.getSharedPreferences("reminder_cleanup", Context.MODE_PRIVATE)
  private val deliveries =
      this.context.getSharedPreferences("reminder_deliveries", Context.MODE_PRIVATE)

  override fun clear(ownerUid: String?) {
    synchronized(ReminderDeliveries.lock) {
      if (ownerUid != null) clearOwner(ownerUid)
      else {
        check(auth.currentUser == null) { "Ownerless cleanup requires signed-out authentication" }
        // A legacy cleanup has no owner; reconstruct only IDs, never notification content.
        val owners =
            queue.all.keys +
                deliveries.all.keys.mapNotNull { keyOf(it)?.ownerUid } +
                receiptStores.flatMap {
                  context.getSharedPreferences(it, Context.MODE_PRIVATE).all.keys
                }
        check(owners.none { it.isBlank() }) { "Invalid reminder cleanup owner" }
        for (owner in owners) {
          check(auth.currentUser == null) { "Authentication changed during ownerless cleanup" }
          clearOwner(owner)
        }
      }
    }
  }

  private fun clearOwner(ownerUid: String) {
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
    for (name in receiptStores) {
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

  private val receiptStores =
      listOf(
          "appointment_reminder_plans",
          MedicationReminderPlansPreferences.PATIENT_STORE,
          MedicationReminderPlansPreferences.CAREGIVER_STORE,
          EventReminderPlansProvider.PREFERENCES_NAME,
          com.github.se.oncompanion.domain.reminder.CaregiverAppointmentRemindersProvider
              .PREFERENCES_NAME,
          com.github.se.oncompanion.domain.reminder.CaregiverEventRemindersProvider
              .PREFERENCES_NAME,
      )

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
  @Volatile private var current: ReminderCleanup? = null
  /**
   * Resolves at cleanup time so installation may follow construction of the sign-out coordinator.
   */
  val cleanup: ReminderCleanup = ReminderCleanup {
    checkNotNull(current) { "Reminder cleanup was not installed" }.clear(it)
  }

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
