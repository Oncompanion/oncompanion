// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.domain.reminder

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.github.se.oncompanion.model.appointment.*
import com.github.se.oncompanion.model.auth.*
import com.github.se.oncompanion.model.carecircle.*
import com.github.se.oncompanion.model.reminder.*
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.model.user.*
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import java.time.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Reboot repair requires cached authorization and never confuses cache gaps with deletion. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CaregiverAppointmentRecoveryTest {
  private val auth = FakeAuthRepository { AuthUser(it) }
  private val profiles = FakeUserProfileRepository()
  private val cachedProfiles =
      object : UserProfileRepository by profiles {
        override suspend fun getCachedProfile(uid: String) = profiles.getProfile(uid)
      }
  private val circles = FakeCareCircleInviteRepository()
  private val members = FakeCareCircleRepository()
  private val choices = FakeNotificationPreferencesRepository()
  private val appointments = FakeAppointmentRepository()
  private val scheduler = FakeReminderScheduler()
  private val plans = FakeAppointmentReminderPlans()
  private var now = Instant.parse("2030-01-01T12:00:00Z")
  private val coordinator =
      ReconcileCaregiverAppointmentReminders(
          AndroidCaregiverAppointmentReminderText(
              ApplicationProvider.getApplicationContext<Context>()
          ),
          scheduler,
          plans,
          auth,
          profiles,
          circles,
          appointments,
          choices,
          members,
          object : Clock() {
            override fun instant(): Instant = now

            override fun getZone(): ZoneId = ZoneOffset.UTC

            override fun withZone(zone: ZoneId): Clock = this
          },
          ZoneOffset.UTC,
      )

  private fun recovery(
      source: AppointmentRepository = appointments,
      links: CareCircleInviteRepository = circles,
      account: AuthRepository = auth,
  ) =
      RestoreCaregiverAppointmentReminders(
          account,
          cachedProfiles,
          links,
          members,
          choices,
          source,
          coordinator,
      )

  private fun visit(
      at: Instant = now.plusSeconds(7200),
      reminder: AppointmentReminder = AppointmentReminder.ONE_HOUR,
  ) = Appointment("visit", "Consultation", at, AppointmentType.CONSULTATION, reminder = reminder)

  private fun key(patient: String = "patient") =
      ReminderKey("caregiver", "caregiver-appointment", "$patient/visit")

  private fun follow(patient: String = "patient", sharing: Boolean = true) {
    circles.setJoinedCircles(
        "caregiver",
        circles.joinedCircles("caregiver") + JoinedCareCircle(patient, "Alex"),
    )
    choices.join("caregiver", patient)
    setSharing(patient, sharing)
    appointments.seed(patient, visit())
  }

  private fun setSharing(patient: String, sharing: Boolean) {
    members.setMembers(
        patient,
        listOf(
            CareCircleMember(
                "caregiver",
                "Sam",
                permissions = if (sharing) setOf(CarePermission.PLANNING) else emptySet(),
            )
        ),
    )
  }

  @Before
  fun before() = runTest {
    SessionAccess.reopen()
    auth.signInWithGoogle("caregiver")
    profiles.seed(UserProfile("caregiver", Role.CAREGIVER, "Sam"))
    follow()
  }

  @After fun after() = SessionAccess.reopen()

  @Test
  fun emptyCacheAndMalformedPatientNeverRestoreAnything() = runTest {
    for (patient in
        listOf<JoinedCareCircle?>(
            null,
            JoinedCareCircle("caregiver", "Sam"),
            JoinedCareCircle("", "Alex"),
            JoinedCareCircle("patient", ""),
        )) {
      circles.setJoinedCircles("caregiver", listOfNotNull(patient))
      assertEquals(
          if (patient == null) ReminderRestoration.COMPLETE else ReminderRestoration.RETRY,
          recovery().restore(),
      )
      assertTrue(scheduler.reminders.isEmpty())
    }
    profiles.getProfileError = IllegalStateException("Unreadable profile")
    assertEquals(ReminderRestoration.RETRY, recovery().restore())
  }

  @Test
  fun rebootRepairsLostAlarms_withoutDuplicatingConsumedDelivery_orOtherPatientKeys() = runTest {
    follow("another")
    assertEquals(ReminderRestoration.COMPLETE, recovery().restore())
    assertEquals(setOf(key(), key("another")), scheduler.reminders.keys)
    assertEquals(now.plusSeconds(3600), scheduler.reminders.getValue(key()).at)
    scheduler.reminders.clear()
    scheduler.delivered += key()
    assertEquals(ReminderRestoration.COMPLETE, recovery().restore())
    assertEquals(setOf(key("another")), scheduler.reminders.keys)
    assertTrue(scheduler.delivered.contains(key()))
  }

  @Test
  fun timingChoicesEndedAppointmentsAndOffMatchLivePolicy() = runTest {
    for ((at, reminder, expected) in
        listOf(
            Triple(now.plusSeconds(1800), AppointmentReminder.ONE_HOUR, now),
            Triple(
                now.plusSeconds(7200),
                AppointmentReminder.FIFTEEN_MINUTES,
                now.plusSeconds(6300),
            ),
            Triple(now, AppointmentReminder.ONE_HOUR, null),
            Triple(now.plusSeconds(7200), AppointmentReminder.NONE, null),
        )) {
      appointments.seed("patient", visit(at, reminder))
      assertEquals(ReminderRestoration.COMPLETE, recovery().restore())
      assertEquals(expected, scheduler.reminders[key()]?.at)
    }
  }

  @Test
  fun pausedMissedTimeDoesNotCatchUpAfterReenabling() = runTest {
    recovery().restore()
    choices.setFollowed("caregiver", "patient", NotificationCategory.APPOINTMENTS, false)
    members.observeError = IllegalStateException("Unreadable membership")
    assertEquals(ReminderRestoration.COMPLETE, recovery().restore())
    assertFalse(scheduler.reminders.containsKey(key()))
    members.observeError = null
    choices.setFollowed("caregiver", "patient", NotificationCategory.APPOINTMENTS, true)
    appointments.seed("patient", visit(now.plusSeconds(1800)))
    recovery().restore()
    assertFalse(scheduler.reminders.containsKey(key()))
  }

  @Test
  fun revokedSharingCancelsOnlyItsActiveAlarm_andRestoringAfterDueDoesNotCatchUp() = runTest {
    follow("another")
    appointments.seed("another", visit(now.plusSeconds(14400)))
    assertEquals(ReminderRestoration.COMPLETE, recovery().restore())
    assertEquals(setOf(key(), key("another")), scheduler.reminders.keys)
    val otherReminder = scheduler.reminders.getValue(key("another"))

    setSharing("patient", false)
    assertEquals(ReminderRestoration.COMPLETE, recovery().restore())
    assertEquals(setOf(key("another")), scheduler.reminders.keys)
    assertEquals(otherReminder, scheduler.reminders[key("another")])

    // Only time advances: the original appointment is still upcoming, but its reminder is missed.
    now = now.plusSeconds(5400)
    setSharing("patient", true)
    repeat(2) {
      assertEquals(ReminderRestoration.COMPLETE, recovery().restore())
      assertEquals(setOf(key("another")), scheduler.reminders.keys)
      assertEquals(otherReminder, scheduler.reminders[key("another")])
    }
    assertEquals(1, scheduler.scheduled.count { it.key == key() })
  }

  @Test
  fun unknownAccessOrChoiceDoesNotSchedule_andDoesNotStopAnotherPatient() = runTest {
    follow("another")
    members.unconfirmedMembers = setOf("patient" to "caregiver")
    assertEquals(ReminderRestoration.RETRY, recovery().restore())
    assertEquals(setOf(key("another")), scheduler.reminders.keys)
    members.unconfirmedMembers = emptySet()
    choices.followed.value = mapOf("caregiver" to mapOf("another" to NotificationPreferences()))
    assertEquals(ReminderRestoration.RETRY, recovery().restore())
    assertFalse(scheduler.reminders.containsKey(key()))
  }

  @Test
  fun missingCachePreservesReceipts_andReadFailureIsRetryable() = runTest {
    recovery().restore()
    val saved = plans.read("caregiver")
    scheduler.reminders.clear()
    val empty =
        object : AppointmentRepository by appointments {
          override suspend fun getCachedAppointments(uid: String) = emptyList<Appointment>()
        }
    assertEquals(ReminderRestoration.COMPLETE, recovery(empty).restore())
    assertEquals(saved, plans.read("caregiver"))
    assertTrue(scheduler.reminders.isEmpty())
    val broken =
        object : AppointmentRepository by appointments {
          override suspend fun getCachedAppointments(uid: String): List<Appointment> =
              error("Read failed")
        }
    assertEquals(ReminderRestoration.RETRY, recovery(broken).restore())
    assertEquals(saved, plans.read("caregiver"))
    assertEquals(ReminderRestoration.COMPLETE, recovery().restore())
    assertTrue(scheduler.reminders.containsKey(key()))
  }

  @Test
  fun unavailableLinksAndPreferencesRetry_butCancellationPropagates() = runTest {
    circles.observeError = IllegalStateException("Cache unavailable")
    assertEquals(ReminderRestoration.RETRY, recovery().restore())
    circles.observeError = null
    choices.readFailure = IllegalStateException("Choices unavailable")
    assertEquals(ReminderRestoration.RETRY, recovery().restore())
    choices.readFailure = CancellationException("Cancelled")
    try {
      recovery().restore()
      fail("Cancellation must propagate")
    } catch (_: CancellationException) {}
    choices.readFailure = null
    val cancelled =
        object : AppointmentRepository by appointments {
          override suspend fun getCachedAppointments(uid: String): List<Appointment> =
              throw CancellationException()
        }
    try {
      recovery(cancelled).restore()
      fail("Cancellation must propagate")
    } catch (_: CancellationException) {}
  }

  @Test
  fun blockedAlarmsRecoverAfterPermissionReturns() = runTest {
    scheduler.result = ReminderScheduleResult.EXACT_ALARMS_BLOCKED
    assertEquals(ReminderRestoration.BLOCKED, recovery().restore())
    assertTrue(scheduler.reminders.isEmpty())
    scheduler.result = ReminderScheduleResult.SCHEDULED
    assertEquals(ReminderRestoration.COMPLETE, recovery().restore())
    assertTrue(scheduler.reminders.containsKey(key()))
  }

  @Test
  fun signedOutWrongRoleAndAccountChangeScheduleNothing() = runTest {
    auth.signOut()
    assertEquals(ReminderRestoration.IDLE, recovery().restore())
    auth.signInWithGoogle("caregiver")
    profiles.seed(UserProfile("caregiver", Role.PATIENT, "Sam"))
    assertEquals(ReminderRestoration.IDLE, recovery().restore())
    profiles.seed(UserProfile("caregiver", Role.CAREGIVER, "Sam"))
    val changed =
        object : AppointmentRepository by appointments {
          override suspend fun getCachedAppointments(uid: String): List<Appointment> {
            auth.signInWithGoogle("other")
            return appointments.getCachedAppointments(uid)
          }
        }
    assertEquals(ReminderRestoration.IDLE, recovery(changed).restore())
    assertTrue(scheduler.reminders.isEmpty())
  }

  @Test
  fun cleanupFencePreventsRepairWithoutErasingReceipts() = runTest {
    recovery().restore()
    val saved = plans.read("caregiver")
    scheduler.reminders.clear()
    SessionAccess.block()
    assertEquals(ReminderRestoration.RETRY, recovery().restore())
    assertEquals(saved, plans.read("caregiver"))
    assertTrue(scheduler.reminders.isEmpty())
  }
}
