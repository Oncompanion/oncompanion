// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.model.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import com.github.se.oncompanion.model.auth.*
import com.github.se.oncompanion.model.carecircle.*
import com.github.se.oncompanion.model.event.*
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.model.user.*
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Checks actual notification posting against access changes after an alarm was registered. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CaregiverAppointmentDeliveryTest {
  private val context = ApplicationProvider.getApplicationContext<Application>()
  private val auth = FakeAuthRepository { AuthUser(it) }
  private val profiles = FakeUserProfileRepository()
  private val members = FakeCareCircleRepository()
  private val circles = FakeCareCircleInviteRepository()
  private val preferences = FakeNotificationPreferencesRepository()
  private val registrations = FakeEventRegistrationRepository()
  private val event =
      Event(
          "workshop",
          "Yoga",
          "Hall",
          java.time.LocalDateTime.now().plusHours(2),
          summary = "",
          description = "",
      )
  private val events = FakeEventRepository(listOf(event))
  private val dispatcher = StandardTestDispatcher()
  private val scheduler = AlarmReminderScheduler(context)
  private val alarms = context.getSystemService(AlarmManager::class.java)
  private val manager = context.getSystemService(NotificationManager::class.java)
  private val previous =
      listOf(
          AuthRepositoryProvider.repository,
          UserProfileRepositoryProvider.repository,
          CareCircleRepositoryProvider.repository,
          CareCircleInviteRepositoryProvider.repository,
          NotificationPreferencesRepositoryProvider.repository,
          EventRegistrationRepositoryProvider.repository,
          EventRepositoryProvider.repository,
      )

  @Before
  fun before() =
      runTest(dispatcher) {
        Dispatchers.setMain(dispatcher)
        SessionAccess.reopen()
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)
        EventRegistrationRepositoryProvider.repository = registrations
        EventRepositoryProvider.repository = events
        AuthRepositoryProvider.repository = auth
        UserProfileRepositoryProvider.repository = profiles
        CareCircleRepositoryProvider.repository = members
        CareCircleInviteRepositoryProvider.repository = circles
        NotificationPreferencesRepositoryProvider.repository = preferences
        profiles.seed(UserProfile("caregiver", Role.CAREGIVER, "Sam"))
        NotificationPreferencesRepositoryProvider.repository = preferences
        preferences.readFailure = null
        circles.setJoinedCircles("caregiver", listOf(JoinedCareCircle("patient", "Alex")))
        auth.signInWithGoogle("caregiver")
        circles.setJoinedCircles("caregiver", listOf(JoinedCareCircle("patient", "Alex")))
        members.setMembers(
            "patient",
            listOf(
                CareCircleMember("caregiver", "Sam", permissions = setOf(CarePermission.PLANNING))
            ),
        )
        preferences.join("caregiver", "patient")
      }

  @After
  fun after() {
    AuthRepositoryProvider.repository = previous[0] as AuthRepository
    UserProfileRepositoryProvider.repository = previous[1] as UserProfileRepository
    CareCircleRepositoryProvider.repository = previous[2] as CareCircleRepository
    CareCircleInviteRepositoryProvider.repository = previous[3] as CareCircleInviteRepository
    NotificationPreferencesRepositoryProvider.repository =
        previous[4] as NotificationPreferencesRepository
    EventRegistrationRepositoryProvider.repository = previous[5] as EventRegistrationRepository
    EventRepositoryProvider.repository = previous[6] as EventRepository
    Dispatchers.resetMain()
    SessionAccess.reopen()
  }

  @Test
  fun caregiverEventDeliveryChecksCurrentRegistrationEventAccessAndPermission() =
      runTest(dispatcher) {
        val key = ReminderKey("caregiver", "caregiver-event", "patient/workshop")
        members.setMembers(
            "patient",
            listOf(
                CareCircleMember("caregiver", "Sam", permissions = setOf(CarePermission.EVENTS))
            ),
        )
        registrations.confirm("patient", "workshop")
        for (reason in
            listOf(
                "allowed",
                "registration",
                "sharing",
                "off",
                "expired",
                "missing",
                "unknown",
                "error",
                "account",
                "cleanup",
            )) {
          events.seed(event)
          members.unconfirmedMembers = emptySet()
          members.setMembers(
              "patient",
              listOf(
                  CareCircleMember("caregiver", "Sam", permissions = setOf(CarePermission.EVENTS))
              ),
          )
          registrations.confirm("patient", "workshop")
          registrations.observeError = null
          auth.signInWithGoogle("caregiver")
          preferences.setFollowed("caregiver", "patient", NotificationCategory.EVENTS, true)
          scheduler.schedule(Reminder(key, Instant.now(), "Alex · Yoga", "Tomorrow · Hall"))
          when (reason) {
            "registration" -> registrations.remove("patient", "workshop")
            "sharing" -> members.setMembers("patient", emptyList())
            "off" ->
                preferences.setFollowed("caregiver", "patient", NotificationCategory.EVENTS, false)
            "expired" ->
                events.seed(
                    event.copy(startDateTime = java.time.LocalDateTime.now().minusMinutes(1))
                )
            "missing" -> events.seed()
            "unknown" -> members.unconfirmedMembers = setOf("patient" to "caregiver")
            "error" -> registrations.observeError = IllegalStateException()
            "account" -> auth.signInWithGoogle("another")
            "cleanup" -> SessionAccess.block()
          }
          shadowOf(alarms).scheduledAlarms.last().operation!!.send()
          org.robolectric.shadows.ShadowLooper.idleMainLooper()
          runCurrent()
          if (reason != "allowed") {
            advanceTimeBy(5_000)
            runCurrent()
          }
          assertEquals(reason, reason == "allowed", manager.activeNotifications.isNotEmpty())
          assertEquals(reason, reason == "allowed", scheduler.wasDelivered(key))
          if (reason == "allowed") {
            val posted = manager.activeNotifications.single().notification
            assertEquals(key.uri(), shadowOf(posted.contentIntent).savedIntent.data)
            assertTrue(posted.actions.isNullOrEmpty())
          }
          SessionAccess.reopen()
          scheduler.cancel(key)
        }
      }

  @Test
  fun deliveredReminderHasPatientIdentityAndNoPatientSummaryAction() =
      runTest(dispatcher) {
        val key = ReminderKey("caregiver", "caregiver-appointment", "patient/visit")
        scheduler.schedule(Reminder(key, Instant.now(), "Alex · Consultation", "Tomorrow · Clinic"))
        shadowOf(alarms).scheduledAlarms.single().operation!!.send()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        runCurrent()
        val notification = manager.activeNotifications.single().notification
        assertTrue(scheduler.wasDelivered(key))
        assertEquals(key.uri(), shadowOf(notification.contentIntent).savedIntent.data)
        assertTrue(notification.actions.isNullOrEmpty())
      }

  @Test
  fun revocationOffAndAccountChangesSuppressQueuedContent() =
      runTest(dispatcher) {
        for (reason in
            listOf(
                "permission",
                "off",
                "account",
                "cleanup",
                "missing",
                "error",
                "stale",
                "timeout",
                "unknown",
            )) {
          NotificationPreferencesRepositoryProvider.repository = preferences
          preferences.readFailure = null
          members.unconfirmedMembers = emptySet()
          circles.setJoinedCircles("caregiver", listOf(JoinedCareCircle("patient", "Alex")))
          auth.signInWithGoogle("caregiver")
          members.setMembers(
              "patient",
              listOf(
                  CareCircleMember("caregiver", "Sam", permissions = setOf(CarePermission.PLANNING))
              ),
          )
          preferences.setFollowed("caregiver", "patient", NotificationCategory.APPOINTMENTS, true)
          val key = ReminderKey("caregiver", "caregiver-appointment", "patient/$reason")
          scheduler.schedule(Reminder(key, Instant.now(), "Alex", "Private visit"))
          val operation = shadowOf(alarms).scheduledAlarms.last().operation!!
          val release = kotlinx.coroutines.flow.MutableStateFlow(false)
          when (reason) {
            "permission" -> members.setMembers("patient", emptyList())
            "unknown" -> members.unconfirmedMembers = setOf("patient" to "caregiver")
            "off" ->
                preferences.setFollowed(
                    "caregiver",
                    "patient",
                    NotificationCategory.APPOINTMENTS,
                    false,
                )
            "account" -> auth.signInWithGoogle("other")
            "cleanup" -> SessionAccess.block()
            "missing" -> circles.setJoinedCircles("caregiver", emptyList())
            "error" -> preferences.readFailure = IllegalStateException("Unavailable")
            "stale" ->
                NotificationPreferencesRepositoryProvider.repository =
                    object : NotificationPreferencesRepository by preferences {
                      override fun observeFollowed(caregiverUid: String) =
                          release.flatMapLatest { ready ->
                            if (ready) preferences.observeFollowed(caregiverUid)
                            else kotlinx.coroutines.flow.emptyFlow()
                          }
                    }
            "timeout" ->
                NotificationPreferencesRepositoryProvider.repository =
                    object : NotificationPreferencesRepository by preferences {
                      override fun observeFollowed(caregiverUid: String) =
                          kotlinx.coroutines.flow.emptyFlow<Map<String, NotificationPreferences>>()
                    }
          }
          operation.send()
          org.robolectric.shadows.ShadowLooper.idleMainLooper()
          runCurrent()
          assertTrue(reason, manager.activeNotifications.isEmpty())
          if (reason == "timeout") {
            // Checking only the waiting state would miss a notification posted on expiry.
            advanceTimeBy(4_999)
            runCurrent()
            assertTrue(reason, manager.activeNotifications.isEmpty())
            advanceTimeBy(1)
            runCurrent()
          } else if (reason == "unknown") {
            advanceTimeBy(5_000)
            runCurrent()
            // Permission arriving after the deadline cannot revive a finished receiver.
            members.unconfirmedMembers = emptySet()
            runCurrent()
          } else {
            advanceTimeBy(5_000)
            runCurrent()
          }
          assertTrue(reason, manager.activeNotifications.isEmpty())
          assertFalse(reason, scheduler.wasDelivered(key))
          SessionAccess.reopen()
          scheduler.cancel(key)
        }
      }

  @Test
  fun unknownAccessWaitsForConfirmationWithinFiveSeconds_forAppointmentsAndEvents() =
      runTest(dispatcher) {
        for ((feature, permission) in
            listOf(
                "caregiver-appointment" to CarePermission.PLANNING,
                "caregiver-event" to CarePermission.EVENTS,
            )) {
          for (confirm in listOf(true, false)) {
            val case = "$feature / confirmation=$confirm"
            val key = ReminderKey("caregiver", feature, "patient/workshop")
            members.setMembers(
                "patient",
                listOf(CareCircleMember("caregiver", "Sam", permissions = setOf(permission))),
            )
            members.unconfirmedMembers = setOf("patient" to "caregiver")
            registrations.confirm("patient", "workshop")
            scheduler.schedule(Reminder(key, Instant.now(), "Alex", "Fictional reminder"))
            shadowOf(alarms).scheduledAlarms.last().operation!!.send()
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            runCurrent()
            assertTrue(case, manager.activeNotifications.isEmpty())
            advanceTimeBy(1_000)
            if (confirm) members.unconfirmedMembers = emptySet()
            runCurrent()
            assertEquals(case, confirm, manager.activeNotifications.isNotEmpty())
            advanceTimeBy(4_000)
            runCurrent()
            assertEquals(case, confirm, scheduler.wasDelivered(key))
            assertEquals(case, confirm, manager.activeNotifications.isNotEmpty())
            // A grant after the timeout must not restart the completed attempt.
            members.unconfirmedMembers = emptySet()
            runCurrent()
            assertEquals(case, confirm, manager.activeNotifications.isNotEmpty())
            scheduler.cancel(key)
          }
        }
      }
}
