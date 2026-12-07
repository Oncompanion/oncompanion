// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.reminder

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.github.se.oncompanion.domain.auth.SignOut
import com.github.se.oncompanion.domain.auth.SignOutProvider
import com.github.se.oncompanion.domain.reminder.AppointmentRemindersProvider
import com.github.se.oncompanion.domain.reminder.ReminderRecoveryProvider
import com.github.se.oncompanion.domain.reminder.ReminderRestoration
import com.github.se.oncompanion.domain.reminder.ReminderRestorer
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.session.FakeLocalSessionRepository
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** Boot dispatch, bounded work, interruption and cleanup fences without a running Activity. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(ExperimentalCoroutinesApi::class)
class ReminderRecoveryTest {
  private val dispatcher = StandardTestDispatcher()
  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val jobs = context.getSystemService(JobScheduler::class.java)
  private val params = ReflectionHelpers.newInstance(JobParameters::class.java)

  @Before
  fun before() {
    Dispatchers.setMain(dispatcher)
    SessionAccess.reopen()
    jobs.cancelAll()
    while (ReminderRecovery.appOpen) ReminderRecovery.closed()
    context.getSharedPreferences("session_cleanup", Context.MODE_PRIVATE).edit().clear().commit()
    ReminderRecoveryProvider.restorer = ReminderRestorer { ReminderRestoration.COMPLETE }
  }

  @After
  fun after() {
    ReminderRecoveryProvider.reset()
    jobs.cancelAll()
    Dispatchers.resetMain()
    SessionAccess.reopen()
  }

  @Test
  fun onlyBootQueuesOneNetworkIndependentJob_andForegroundCancelsIt() {
    val receiver = ReminderBootReceiver()
    receiver.onReceive(context, Intent(Intent.ACTION_TIME_CHANGED))
    assertTrue(jobs.allPendingJobs.isEmpty())
    repeat(2) { receiver.onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED)) }
    val job = jobs.allPendingJobs.single()
    assertEquals(ReminderRecoveryJob::class.java.name, job.service.className)
    assertEquals(JobInfo.NETWORK_TYPE_NONE, job.networkType)
    ReminderRecovery.foreground(context)
    assertTrue(jobs.allPendingJobs.isEmpty())
  }

  @Test
  fun dailyRenewal_isOnePersistedDailyJob_thatOpeningTheAppNeitherCancelsNorPushesBack() {
    assertTrue(ReminderRecovery.renewDaily(context))
    val job = jobs.allPendingJobs.single()
    assertEquals(ReminderRecoveryJob::class.java.name, job.service.className)
    assertTrue(job.isPeriodic)
    assertEquals(TimeUnit.DAYS.toMillis(1), job.intervalMillis)
    assertTrue(job.isPersisted)
    assertEquals(JobInfo.NETWORK_TYPE_NONE, job.networkType)
    ReminderRecovery.foreground(context)
    assertTrue(ReminderRecovery.renewDaily(context))
    assertSame(job, jobs.allPendingJobs.single())
    ReminderRecovery.request(context)
    assertEquals(2, jobs.allPendingJobs.size)
  }

  @Test
  fun refusedRenewalReturnsFalse() {
    assertTrue(ReminderRecovery.renewDaily(context))
    val job = jobs.allPendingJobs.single()
    jobs.cancelAll()
    shadowOf(jobs).failOnJob(job.id)
    assertFalse(ReminderRecovery.renewDaily(context))
  }

  @Test
  fun refusedJobRequestReturnsFalse() {
    assertTrue(ReminderRecovery.request(context))
    val job = jobs.allPendingJobs.single()
    shadowOf(jobs).failOnJob(job.id)
    assertFalse(ReminderRecovery.request(context))
  }

  @Test
  fun outcomeControlsRetry_withoutOpeningAnyScreen() =
      runTest(dispatcher) {
        for (outcome in ReminderRestoration.entries) {
          ReminderRecoveryProvider.restorer = ReminderRestorer { outcome }
          val controller = Robolectric.buildService(ReminderRecoveryJob::class.java).create()
          val service = controller.get()
          assertTrue(service.onStartJob(params))
          runCurrent()
          assertTrue(shadowOf(service).isJobFinished)
          assertEquals(outcome == ReminderRestoration.RETRY, shadowOf(service).isRescheduleNeeded)
          controller.destroy()
        }
      }

  @Test
  fun pendingCleanupNeverStartsRestoration() =
      runTest(dispatcher) {
        context
            .getSharedPreferences("session_cleanup", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("cleanup_pending", true)
            .commit()
        ReminderRecoveryProvider.restorer = ReminderRestorer { error("Must not restore") }
        val controller = Robolectric.buildService(ReminderRecoveryJob::class.java).create()
        controller.get().onStartJob(params)
        runCurrent()
        assertTrue(shadowOf(controller.get()).isJobFinished)
        assertFalse(shadowOf(controller.get()).isRescheduleNeeded)
        controller.destroy()
      }

  @Test
  fun errorsAndTimeoutsAskAndroidToRetry() =
      runTest(dispatcher) {
        for (slow in listOf(false, true)) {
          ReminderRecoveryProvider.restorer = ReminderRestorer {
            if (slow) awaitCancellation() else error("Cache unavailable")
          }
          val controller = Robolectric.buildService(ReminderRecoveryJob::class.java).create()
          controller.get().onStartJob(params)
          runCurrent()
          advanceTimeBy(20_000)
          runCurrent()
          assertTrue(shadowOf(controller.get()).isJobFinished)
          assertTrue(shadowOf(controller.get()).isRescheduleNeeded)
          controller.destroy()
        }
      }

  @Test
  fun stoppingAndroidWorkCancelsRestoration_withoutReportingCompletion() =
      runTest(dispatcher) {
        var cancelled = false
        ReminderRecoveryProvider.restorer = ReminderRestorer {
          try {
            awaitCancellation()
          } finally {
            cancelled = true
          }
        }
        val controller = Robolectric.buildService(ReminderRecoveryJob::class.java).create()
        val service = controller.get()
        service.onStartJob(params)
        runCurrent()
        assertTrue(service.onStopJob(params))
        runCurrent()
        assertTrue(cancelled)
        assertFalse(shadowOf(service).isJobFinished)
        controller.destroy()
      }

  @Test
  fun rebootRecoveryAndDailyRenewal_runSideBySide_andStoppingOneLeavesTheOther() =
      runTest(dispatcher) {
        val gates = mutableListOf<CompletableDeferred<ReminderRestoration>>()
        val cancelled = mutableListOf<Int>()
        ReminderRecoveryProvider.restorer = ReminderRestorer {
          val gate = CompletableDeferred<ReminderRestoration>().also { gates += it }
          val index = gates.lastIndex
          try {
            gate.await()
          } finally {
            if (!gate.isCompleted) cancelled += index
          }
        }
        val controller = Robolectric.buildService(ReminderRecoveryJob::class.java).create()
        val service = controller.get()
        val reboot = paramsFor(1)
        val renewal = paramsFor(2)
        assertTrue(service.onStartJob(reboot))
        runCurrent()
        assertTrue(service.onStartJob(renewal))
        runCurrent()
        assertEquals(2, gates.size)
        assertTrue(cancelled.isEmpty())
        assertTrue(service.onStopJob(renewal))
        runCurrent()
        assertEquals(listOf(1), cancelled)
        assertFalse(shadowOf(service).isJobFinished)
        gates[0].complete(ReminderRestoration.COMPLETE)
        runCurrent()
        assertTrue(shadowOf(service).isJobFinished)
        assertFalse(shadowOf(service).isRescheduleNeeded)
        controller.destroy()
      }

  @Test
  fun openingTheAppStopsARunningPass_beforeItSchedules_andNoPassStartsWhileItIsOpen() =
      runTest(dispatcher) {
        // The pass has read the cache; opening the app's live collectors then cancel the alarms
        val read = CompletableDeferred<Unit>()
        var scheduled = 0
        ReminderRecoveryProvider.restorer = ReminderRestorer {
          read.await()
          scheduled++
          ReminderRestoration.COMPLETE
        }
        val controller = Robolectric.buildService(ReminderRecoveryJob::class.java).create()
        val service = controller.get()
        assertTrue(service.onStartJob(paramsFor(2)))
        runCurrent()
        ReminderRecovery.opened()
        ReminderRecovery.foreground(context)
        read.complete(Unit)
        runCurrent()
        assertEquals(0, scheduled)
        assertTrue(shadowOf(service).isJobFinished)
        assertFalse(shadowOf(service).isRescheduleNeeded)
        // A job while the app is open reads no cache: it has the live collectors renew instead
        val renewals = ReminderRecovery.renewals.value
        assertFalse(service.onStartJob(paramsFor(2)))
        runCurrent()
        assertEquals(0, scheduled)
        assertEquals(renewals + 1, ReminderRecovery.renewals.value)
        ReminderRecovery.closed()
        assertTrue(service.onStartJob(paramsFor(2)))
        runCurrent()
        assertEquals(1, scheduled)
        controller.destroy()
      }

  @Test
  fun installationPreservesFake_andUninstalledAccessFails() {
    val fake = ReminderRecoveryProvider.restorer
    ReminderRecoveryProvider.install(context)
    assertSame(fake, ReminderRecoveryProvider.restorer)
    ReminderRecoveryProvider.reset()
    assertThrows(IllegalStateException::class.java) { ReminderRecoveryProvider.restorer }
  }

  @Test
  fun realInstallationBuildsAdaptersWithoutFirebaseReads_andKeepsTheInstalledBoundary() =
      runTest(dispatcher) {
        val oldAuth = AuthRepositoryProvider.repository
        val oldSignOut = SignOutProvider.signOut
        val auth = FakeAuthRepository()
        try {
          AuthRepositoryProvider.repository = auth
          SignOutProvider.signOut =
              SignOut(
                  auth,
                  FakeLocalSessionRepository(),
                  backgroundScope,
              )
          ReminderRecoveryProvider.reset()
          ReminderRecoveryProvider.install(context)
          val installed = ReminderRecoveryProvider.restorer
          assertEquals(ReminderRestoration.IDLE, installed.restore())
          ReminderRecoveryProvider.install(context)
          assertSame(installed, ReminderRecoveryProvider.restorer)
        } finally {
          AuthRepositoryProvider.repository = oldAuth
          SignOutProvider.signOut = oldSignOut
          AppointmentRemindersProvider.reset()
          AppointmentReminderPlansProvider.reset()
          MedicationReminderPlansProvider.reset()
          ReminderSchedulerProvider.reset()
          ReminderCleanupProvider.reset()
        }
      }

  private fun paramsFor(id: Int): JobParameters =
      ReflectionHelpers.newInstance(JobParameters::class.java).also {
        ReflectionHelpers.setField(it, "jobId", id)
      }
}
