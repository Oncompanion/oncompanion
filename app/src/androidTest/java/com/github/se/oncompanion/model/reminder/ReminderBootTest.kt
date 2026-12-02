// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.model.reminder

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.github.se.oncompanion.domain.reminder.AppointmentRemindersProvider
import com.github.se.oncompanion.domain.reminder.EventRemindersProvider
import com.github.se.oncompanion.domain.reminder.ReminderRestoration
import com.github.se.oncompanion.domain.reminder.RestoreReminders
import com.github.se.oncompanion.model.appointment.Appointment
import com.github.se.oncompanion.model.appointment.AppointmentRepositoryProvider
import com.github.se.oncompanion.model.appointment.AppointmentType
import com.github.se.oncompanion.model.event.EventRegistrationRepositoryProvider
import com.github.se.oncompanion.model.event.EventRepositoryProvider
import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.MedicationRepositoryProvider
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.FirebaseEmulator
import java.io.FileInputStream
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Exercises Android's real recovery job without an Activity, with an optional two-process reboot
 * fixture. Run this class normally to check manifest registration and the Android job on CI. For a
 * real reboot, install the app and test APKs once, then run:
 * ```
 * adb shell am instrument -w -e class com.github.se.oncompanion.model.reminder.ReminderBootTest -e reminderBootPhase prepare com.github.se.oncompanion.test/com.github.se.oncompanion.utils.OncompanionTestRunner
 * adb reboot
 * adb wait-for-device
 * adb shell am instrument -w -e class com.github.se.oncompanion.model.reminder.ReminderBootTest -e reminderBootPhase verify com.github.se.oncompanion.test/com.github.se.oncompanion.utils.OncompanionTestRunner
 * ```
 *
 * Wait for Android to finish booting, unlock it, and allow BOOT_COMPLETED to arrive before verify
 * (this can take about 40 seconds after boot). Do not reinstall or clear app data between phases:
 * verify reads the persisted fixture and waits for the job to finish without opening an Activity.
 */
@RunWith(AndroidJUnit4::class)
class ReminderBootTest {
  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val instrumentation = InstrumentationRegistry.getInstrumentation()
  private val fixture = context.getSharedPreferences("reminder_boot_fixture", Context.MODE_PRIVATE)
  private val versions = context.getSharedPreferences("reminder_deliveries", Context.MODE_PRIVATE)

  @Test
  fun manifestReceivesBootAndRequestsItsPermission() {
    val manager = context.packageManager
    val receivers =
        manager.queryBroadcastReceivers(
            Intent(Intent.ACTION_BOOT_COMPLETED).setPackage(context.packageName),
            0,
        )
    val receiver =
        receivers
            .single { it.activityInfo.name == ReminderBootReceiver::class.java.name }
            .activityInfo
    assertTrue(receiver.enabled)
    assertFalse(receiver.exported)
    val app = manager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
    assertTrue(
        app.requestedPermissions.orEmpty().contains(Manifest.permission.RECEIVE_BOOT_COMPLETED)
    )
  }

  @Test
  fun bootRecoveryRestoresCachedAlarmsWithoutOpeningAScreen() = runBlocking {
    val phase = InstrumentationRegistry.getArguments().getString("reminderBootPhase")
    if (phase != "verify") prepare()
    if (phase == "prepare") return@runBlocking
    try {
      if (phase != "verify") {
        // Leave receipts intact, but remove device alarms, like Android does on reboot.
        keys().forEach { AlarmReminderScheduler(context).cancel(it) }
        ReminderBootReceiver().onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))
      }
      val complete = CountDownLatch(1)
      fun restored(): Boolean =
          keys().all {
            val next = versions.getString(it.uri().toString(), null)
            next != null && next != fixture.getString(it.uri().toString(), null)
          }
      val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        if (restored()) complete.countDown()
      }
      versions.registerOnSharedPreferenceChangeListener(listener)
      try {
        if (restored()) complete.countDown()
        assertTrue(
            "All cached reminder kinds were rebuilt by the Android job",
            complete.await(20, TimeUnit.SECONDS),
        )
      } finally {
        versions.unregisterOnSharedPreferenceChangeListener(listener)
      }
      assertEquals(fixture.getString("owner", null), FirebaseEmulator.auth.currentUser?.uid)
      assertEquals(3, keys().size)
    } finally {
      ReminderRecovery.foreground(context)
      keys().forEach { AlarmReminderScheduler(context).cancel(it) }
      FirebaseEmulator.auth.signOut()
    }
  }

  private suspend fun prepare() {
    ReminderRecovery.foreground(context)
    val owner = EmulatorTestData.createUser("boot-reminders")
    EmulatorTestData.createProfile("PATIENT", "Fictional Alex")
    if (Build.VERSION.SDK_INT >= 33)
        instrumentation.uiAutomation.grantRuntimePermission(
            context.packageName,
            Manifest.permission.POST_NOTIFICATIONS,
        )
    if (Build.VERSION.SDK_INT >= 31)
        instrumentation.uiAutomation
            .executeShellCommand("appops set ${context.packageName} SCHEDULE_EXACT_ALARM allow")
            .use { FileInputStream(it.fileDescriptor).readBytes() }
    val manager = context.getSystemService(NotificationManager::class.java)
    manager.deleteNotificationChannel(REMINDER_CHANNEL_ID)
    ReminderSchedulerProvider.install(context)
    AppointmentRemindersProvider.install(context)
    EventRemindersProvider.install(context)
    MedicationReminderPlansProvider.install(context)
    val id =
        AppointmentRepositoryProvider.repository.addAppointment(
            owner,
            Appointment(
                "",
                "Fictional reboot visit",
                Instant.now().plusSeconds(86400),
                AppointmentType.OTHER,
            ),
        )
    val day = LocalDate.now()
    val time = LocalTime.now().plusMinutes(30).withSecond(0).withNano(0)
    val medicationDay = if (time < LocalTime.now()) day.plusDays(1) else day
    MedicationRepositoryProvider.repository.addPrescription(
        owner,
        Prescription(
            "boot-rx",
            prescribedOn = day,
            medications =
                listOf(
                    Medication(
                        "boot-med",
                        "boot-rx",
                        "Fictional tablet",
                        startDate = medicationDay,
                        durationDays = 1,
                        reminderTimes = listOf(time),
                    )
                ),
        ),
    )
    val eventId = "boot-event-$owner"
    val starts = Instant.now().plusSeconds(10800)
    EmulatorTestData.createRawDocument(
        "events",
        eventId,
        """{"title":{"stringValue":"Fictional reboot workshop"},"place":{"stringValue":"Community room"},
        "summary":{"stringValue":"Summary"},"description":{"stringValue":"Description"},
        "startAt":{"timestampValue":"$starts"}}""",
    )
    EventRepositoryProvider.repository.getEvent(eventId)
    EventRegistrationRepositoryProvider.repository.confirm(owner, eventId)
    NotificationPreferencesRepositoryProvider.repository.set(
        owner,
        NotificationCategory.EVENTS,
        true,
    )
    NotificationPreferencesRepositoryProvider.repository.set(
        owner,
        NotificationCategory.APPOINTMENTS,
        true,
    )
    NotificationPreferencesRepositoryProvider.repository.set(
        owner,
        NotificationCategory.MEDICATIONS,
        true,
    )
    FirebaseEmulator.firestore.waitForPendingWrites().await()
    assertEquals(ReminderRestoration.COMPLETE, RestoreReminders()())
    val tags =
        setOf(
            ReminderKey(owner, "appointment", id).uri().toString(),
            ReminderKey(owner, "event", eventId).uri().toString(),
            ReminderKey(owner, "medication", "boot-rx/boot-med@${medicationDay}T$time")
                .uri()
                .toString(),
        )
    fixture.edit {
      clear()
      putString("owner", owner)
      putStringSet("tags", tags)
      for (tag in tags) putString(tag, checkNotNull(versions.getString(tag, null)))
      assertTrue(commit())
    }
  }

  private fun keys(): List<ReminderKey> =
      fixture.getStringSet("tags", emptySet()).orEmpty().map { tag ->
        val uri = tag.toUri()
        val parts = uri.pathSegments.toList()
        ReminderKey(parts[0], parts[1], parts[2])
      }
}
