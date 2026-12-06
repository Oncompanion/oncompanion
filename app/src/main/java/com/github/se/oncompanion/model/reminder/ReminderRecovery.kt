// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.reminder

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.github.se.oncompanion.domain.reminder.ReminderRecoveryProvider
import com.github.se.oncompanion.domain.reminder.ReminderRestoration
import com.github.se.oncompanion.model.session.PreferencesCleanupJournal
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

/** Android's reboot notification queues bounded cache recovery without opening an Activity. */
class ReminderBootReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action == Intent.ACTION_BOOT_COMPLETED) ReminderRecovery.request(context)
  }
}

/**
 * Queues and cancels the job that restores reminder alarms from the cache after a reboot, and keeps
 * a daily run of the same job so the reminders of the next days are scheduled while the app stays
 * closed.
 */
object ReminderRecovery {
  private const val JOB_ID = 0x524D
  private const val RENEWAL_JOB_ID = 0x524E
  private val RENEWAL_PERIOD = TimeUnit.DAYS.toMillis(1)

  /** Requests cache restoration after boot; Android runs the work outside the receiver lifetime. */
  fun request(context: Context): Boolean =
      context
          .getSystemService(JobScheduler::class.java)
          .schedule(
              JobInfo.Builder(JOB_ID, ComponentName(context, ReminderRecoveryJob::class.java))
                  // JobInfo requires a constraint, even when recovery can run immediately.
                  .setMinimumLatency(0)
                  .build()
          ) == JobScheduler.RESULT_SUCCESS

  /**
   * Makes sure the daily renewal is queued: medication reminders are only scheduled a few days
   * ahead, and this run schedules the following days from the cache without the app being opened.
   * Android keeps the job across reboots. One already queued is left as it is, so opening the app
   * never pushes the next renewal back.
   */
  fun renewDaily(context: Context): Boolean {
    val jobs = context.getSystemService(JobScheduler::class.java)
    if (jobs.getPendingJob(RENEWAL_JOB_ID) != null) return true
    return jobs.schedule(
        JobInfo.Builder(RENEWAL_JOB_ID, ComponentName(context, ReminderRecoveryJob::class.java))
            .setPeriodic(RENEWAL_PERIOD)
            .setPersisted(true)
            .build()
    ) == JobScheduler.RESULT_SUCCESS
  }

  /**
   * The foreground's live collectors take ownership instead of racing a stale cached pass. The
   * daily renewal stays queued: it is what schedules the next days once the app is closed again.
   */
  fun foreground(context: Context) {
    context.getSystemService(JobScheduler::class.java).cancel(JOB_ID)
  }
}

/**
 * Runs a finite cache pass, for the reboot recovery or the daily renewal; Android interruption
 * cancels reads and requests a later retry.
 */
class ReminderRecoveryJob : JobService() {
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  // Android runs both jobs in one instance of this service: each job keeps its own work
  private val works = mutableMapOf<Int, Job>()

  override fun onStartJob(params: JobParameters): Boolean {
    val id = params.jobId
    works.remove(id)?.cancel()
    works[id] = scope.launch {
      val retry =
          try {
            // A permission block needs user action, not repeated background attempts.
            withTimeout(20_000) { recover() } == ReminderRestoration.RETRY
          } catch (_: TimeoutCancellationException) {
            true
          } catch (error: CancellationException) {
            throw error
          } catch (_: Exception) {
            true
          }
      works.remove(id)
      jobFinished(params, retry)
    }
    return true
  }

  private suspend fun recover(): ReminderRestoration {
    // Never reopen a session or recover alarms through an interrupted sign-out boundary.
    val journal = PreferencesCleanupJournal.from(this)
    if (journal.pending) return ReminderRestoration.IDLE
    ReminderRecoveryProvider.install(applicationContext)
    return ReminderRecoveryProvider.restorer.restore()
  }

  override fun onStopJob(params: JobParameters): Boolean {
    works.remove(params.jobId)?.cancel()
    return true
  }

  override fun onDestroy() {
    scope.cancel()
    super.onDestroy()
  }
}
