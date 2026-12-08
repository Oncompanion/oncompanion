// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.model.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import com.github.se.oncompanion.model.auth.*
import com.github.se.oncompanion.model.carecircle.*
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
      )

  @Before
  fun before() =
      runTest(dispatcher) {
        Dispatchers.setMain(dispatcher)
        SessionAccess.reopen()
        shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)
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
    Dispatchers.resetMain()
    SessionAccess.reopen()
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
            // The first unknown answer ends delivery; a later grant cannot revive this attempt.
            members.unconfirmedMembers = emptySet()
            runCurrent()
          }
          assertTrue(reason, manager.activeNotifications.isEmpty())
          assertFalse(reason, scheduler.wasDelivered(key))
          SessionAccess.reopen()
          scheduler.cancel(key)
        }
      }
}
