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
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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
  // Screens of the app that hold the live collectors: while one is open, they own the alarms
  private val openScreens = AtomicInteger()
  // Cached passes running in this process, so opening the app can stop them at once
  private val passes = ConcurrentHashMap.newKeySet<Job>()
  private val liveRenewals = MutableStateFlow(0L)

  /**
   * Whether a screen of the app is open, so its live collectors keep the alarms up to date: a
   * cached pass would then race them and could schedule again the alarms of a deleted medication.
   */
  internal val appOpen: Boolean
    get() = openScreens.get() > 0

  /**
   * Counts the renewals asked of the live collectors: a job that starts while the app is open (even
   * in the background, its screen stopped but not destroyed) has them schedule the next days from
   * the live data instead of the cache, so the reminders never run out and no stale read races
   * them.
   */
  val renewals: StateFlow<Long> = liveRenewals.asStateFlow()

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
   * The foreground's live collectors take ownership instead of racing a stale cached pass: the
   * reboot recovery is cancelled and any cached pass still running stops before it schedules
   * anything. The daily renewal stays queued: it schedules the next days, from the cache once the
   * app is closed, through the live collectors while it stays open.
   */
  fun foreground(context: Context) {
    context.getSystemService(JobScheduler::class.java).cancel(JOB_ID)
    passes.toList().forEach { it.cancel() }
  }

  /** Records that a screen holding the live collectors was created, so no cached pass starts. */
  fun opened() {
    openScreens.incrementAndGet()
  }

  /** Records that such a screen was destroyed: with none left, cached passes may run again. */
  fun closed() {
    openScreens.updateAndGet { (it - 1).coerceAtLeast(0) }
  }

  /** Asks the live collectors to schedule the next days again, in place of a cached pass. */
  internal fun renewLive() {
    liveRenewals.value++
  }

  internal fun track(pass: Job) {
    passes += pass
    pass.invokeOnCompletion { passes -= pass }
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
    // While the app is open, its live collectors own the alarms: they schedule the next days
    if (ReminderRecovery.appOpen) {
      ReminderRecovery.renewLive()
      return false
    }
    lateinit var work: Job
    work =
        scope.launch(start = CoroutineStart.LAZY) {
          val retry =
              try {
                // A permission block needs user action, not repeated background attempts.
                withTimeout(20_000) { recover() } == ReminderRestoration.RETRY
              } catch (_: TimeoutCancellationException) {
                true
              } catch (error: CancellationException) {
                // Opening the app stopped this pass (Android's stop removes it first): it ends
                // without a retry, as the live collectors took over
                if (works[id] === work) {
                  works.remove(id)
                  jobFinished(params, false)
                }
                throw error
              } catch (_: Exception) {
                true
              }
          works.remove(id)
          jobFinished(params, retry)
        }
    works[id] = work
    ReminderRecovery.track(work)
    work.start()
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
