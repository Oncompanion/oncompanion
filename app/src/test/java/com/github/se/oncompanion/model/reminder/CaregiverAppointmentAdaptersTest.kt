// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.model.reminder

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.github.se.oncompanion.domain.reminder.CaregiverAppointmentRemindersProvider
import com.github.se.oncompanion.domain.reminder.CaregiverEventRemindersProvider
import com.github.se.oncompanion.model.session.SessionAccess
import java.time.Instant
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Installation is idempotent, keeps injected coordinators and isolates caregiver receipts. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CaregiverAppointmentAdaptersTest {
  @After
  fun after() {
    CaregiverAppointmentRemindersProvider.reset()
    CaregiverEventRemindersProvider.reset()
    ReminderSchedulerProvider.reset()
    SessionAccess.reopen()
  }

  @Test
  fun installPreservesCoordinatorAndSeparatesReceiptNamespaces() {
    SessionAccess.reopen()
    val context = ApplicationProvider.getApplicationContext<Context>()
    CaregiverAppointmentRemindersProvider.reset()
    assertThrows(IllegalStateException::class.java) {
      CaregiverAppointmentRemindersProvider.coordinator
    }
    val scheduler = FakeReminderScheduler()
    ReminderSchedulerProvider.scheduler = scheduler
    CaregiverAppointmentRemindersProvider.install(context)
    val coordinator = CaregiverAppointmentRemindersProvider.coordinator
    CaregiverAppointmentRemindersProvider.coordinator = coordinator
    CaregiverAppointmentRemindersProvider.install(context)
    assertSame(coordinator, CaregiverAppointmentRemindersProvider.coordinator)
    assertTrue(scheduler.scheduled.isEmpty())
    val patient = AppointmentReminderPlansPreferences(context)
    val caregiver =
        AppointmentReminderPlansPreferences(
            context,
            CaregiverAppointmentRemindersProvider.PREFERENCES_NAME,
        )
    val plan = AppointmentReminderPlan(Instant.EPOCH, "timing", "content")
    patient.write("owner", mapOf("visit" to plan))
    caregiver.write("owner", mapOf("patient/visit" to plan))
    caregiver.write("owner", emptyMap())
    assertEquals(mapOf("visit" to plan), patient.read("owner"))
    assertTrue(caregiver.read("owner").isEmpty())
  }

  @Test
  fun eventInstallationPreservesCoordinatorAndSeparatesReceiptNamespaces() {
    SessionAccess.reopen()
    val context = ApplicationProvider.getApplicationContext<Context>()
    CaregiverEventRemindersProvider.reset()
    assertThrows(IllegalStateException::class.java) { CaregiverEventRemindersProvider.coordinator }
    val scheduler = FakeReminderScheduler()
    ReminderSchedulerProvider.scheduler = scheduler
    CaregiverEventRemindersProvider.install(context)
    val coordinator = CaregiverEventRemindersProvider.coordinator
    CaregiverEventRemindersProvider.coordinator = coordinator
    CaregiverEventRemindersProvider.install(context)
    assertSame(coordinator, CaregiverEventRemindersProvider.coordinator)
    assertTrue(scheduler.scheduled.isEmpty())
    val patient = AppointmentReminderPlansPreferences(context)
    val caregiver =
        AppointmentReminderPlansPreferences(
            context,
            CaregiverEventRemindersProvider.PREFERENCES_NAME,
        )
    val plan = AppointmentReminderPlan(Instant.EPOCH, "timing", "content")
    patient.write("owner", mapOf("visit" to plan))
    caregiver.write("owner", mapOf("patient/visit" to plan))
    caregiver.write("owner", emptyMap())
    assertEquals(mapOf("visit" to plan), patient.read("owner"))
    assertTrue(caregiver.read("owner").isEmpty())
  }
}
