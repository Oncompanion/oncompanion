// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.model.reminder

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.annotation.VisibleForTesting
import com.github.se.oncompanion.domain.auth.SignOutProvider
import com.github.se.oncompanion.domain.reminder.AppointmentRemindersProvider
import com.github.se.oncompanion.domain.reminder.EventRemindersProvider
import com.github.se.oncompanion.domain.reminder.ReminderRestoration
import com.github.se.oncompanion.domain.reminder.ReminderRestorer
import com.github.se.oncompanion.domain.reminder.RestoreReminders
import com.github.se.oncompanion.model.session.PreferencesCleanupJournal
import kotlinx.coroutines.*

/** Android's reboot notification queues bounded cache recovery without opening an Activity. */
class ReminderBootReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action == Intent.ACTION_BOOT_COMPLETED) ReminderRecovery.request(context)
  }
}

/** One job identity replaces duplicate requests; no network or extra library is required. */
object ReminderRecovery {
  private const val JOB_ID = 0x524D

  /** Requests cache restoration after boot; Android runs the work outside the receiver lifetime. */
  fun request(context: Context): Boolean =
      context
          .getSystemService(JobScheduler::class.java)
          .schedule(
              JobInfo.Builder(JOB_ID, ComponentName(context, ReminderRecoveryJob::class.java))
                  .setMinimumLatency(0)
                  .setBackoffCriteria(30_000, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
                  .build()
          ) == JobScheduler.RESULT_SUCCESS

  /** The foreground's live collectors take ownership instead of racing a stale cached pass. */
  fun foreground(context: Context) {
    context.getSystemService(JobScheduler::class.java).cancel(JOB_ID)
  }
}

/** Runs a finite cache pass; Android interruption cancels reads and requests a later retry. */
class ReminderRecoveryJob : JobService() {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private var work: Job? = null

  override fun onStartJob(params: JobParameters): Boolean {
    work?.cancel()
    work = scope.launch {
      val result =
          try {
            withTimeout(20_000) { recover() }
          } catch (_: TimeoutCancellationException) {
            ReminderRestoration.RETRY
          } catch (error: CancellationException) {
            throw error
          } catch (_: Exception) {
            ReminderRestoration.RETRY
          }
      // A permission block needs user action, not repeated background attempts.
      val retry =
          when (result) {
            ReminderRestoration.RETRY -> true
            ReminderRestoration.BLOCKED,
            ReminderRestoration.IDLE,
            ReminderRestoration.COMPLETE -> false
          }
      jobFinished(params, retry)
    }
    return true
  }

  private suspend fun recover(): ReminderRestoration {
    // Never reopen a session or recover alarms through an interrupted sign-out boundary.
    val journal = PreferencesCleanupJournal(getSharedPreferences("session_cleanup", MODE_PRIVATE))
    if (journal.pending) return ReminderRestoration.IDLE
    ReminderRecoveryProvider.install(applicationContext)
    return ReminderRecoveryProvider.restorer.restore()
  }

  override fun onStopJob(params: JobParameters): Boolean {
    work?.cancel()
    return true
  }

  override fun onDestroy() {
    scope.cancel()
    super.onDestroy()
  }
}

/**
 * Installs the same adapters as Activity startup, before any cache read; tests may supply a fake.
 */
object ReminderRecoveryProvider {
  @Volatile private var current: ReminderRestorer? = null

  /** Cache restoration boundary shared by the Android job and its tests. */
  var restorer: ReminderRestorer
    get() = checkNotNull(current) { "Reminder recovery is not installed" }
    set(value) {
      current = value
    }

  /** Installs once without replacing an injected restorer or starting any observations. */
  @Synchronized
  fun install(context: Context) {
    if (current != null) return
    ReminderCleanupProvider.install(context)
    SignOutProvider.signOut.initialize(
        PreferencesCleanupJournal(
            context.getSharedPreferences("session_cleanup", Context.MODE_PRIVATE)
        )
    )
    ReminderSchedulerProvider.install(context)
    AppointmentRemindersProvider.install(context)
    EventRemindersProvider.install(context)
    MedicationReminderPlansProvider.install(context)
    current = RestoreReminders()
  }

  /** Restores the uninstalled boundary between tests. */
  @VisibleForTesting
  internal fun reset() {
    current = null
  }
}
