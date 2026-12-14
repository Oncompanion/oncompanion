// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Intent
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import com.github.se.oncompanion.domain.reminder.ReconcileCaregiverMedicationReminders
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CareCircleInviteRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CareCircleMember
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.FakeCareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.FakeCareCircleRepository
import com.github.se.oncompanion.model.carecircle.JoinedCareCircle
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.model.user.FakeUserProfileRepository
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.model.user.UserProfile
import com.github.se.oncompanion.model.user.UserProfileRepositoryProvider
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import java.time.Instant
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowAlarmManager
import org.robolectric.shadows.ShadowBroadcastPendingResult
import org.robolectric.shadows.ShadowLooper

/**
 * Tests that [ReminderReceiver] shows a caregiver's medication reminder only while the patient
 * still shares Prescriptions with them and their medication reminders for this patient are on: the
 * alarm can fire before a revocation has cancelled it.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CaregiverMedicationReminderDeliveryTest {
  private val context: Application = ApplicationProvider.getApplicationContext()
  private val alarms = context.getSystemService(AlarmManager::class.java)
  private val notifications = context.getSystemService(NotificationManager::class.java)
  private val scheduler = AlarmReminderScheduler(context)
  private val originalAuth = AuthRepositoryProvider.repository
  private val originalProfiles = UserProfileRepositoryProvider.repository
  private val originalMembers = CareCircleRepositoryProvider.repository
  private val originalCircles = CareCircleInviteRepositoryProvider.repository
  private val originalPreferences = NotificationPreferencesRepositoryProvider.repository

  /** The repositories the receiver reads, set up for a caregiver allowed to see the reminder. */
  private class Access {
    val auth = FakeAuthRepository { AuthUser(it) }
    val members = FakeCareCircleRepository()
    val preferences = FakeNotificationPreferencesRepository()

    init {
      AuthRepositoryProvider.repository = auth
      UserProfileRepositoryProvider.repository =
          FakeUserProfileRepository().apply {
            seed(UserProfile("caregiver", Role.CAREGIVER, "Sam"))
          }
      CareCircleRepositoryProvider.repository = members
      CareCircleInviteRepositoryProvider.repository =
          FakeCareCircleInviteRepository().apply {
            setJoinedCircles("caregiver", listOf(JoinedCareCircle("patient", "Alex")))
          }
      NotificationPreferencesRepositoryProvider.repository = preferences
      preferences.join("caregiver", "patient")
      share(CarePermission.PRESCRIPTIONS)
      runBlocking { auth.signInWithGoogle("caregiver") }
    }

    fun share(vararg permissions: CarePermission) =
        members.setMembers(
            "patient",
            listOf(CareCircleMember("caregiver", "Sam", permissions = permissions.toSet())),
        )
  }

  @Before
  fun setUp() {
    shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    ShadowAlarmManager.setCanScheduleExactAlarms(true)
    SessionAccess.reopen()
  }

  @After
  fun tearDown() {
    AuthRepositoryProvider.repository = originalAuth
    UserProfileRepositoryProvider.repository = originalProfiles
    CareCircleRepositoryProvider.repository = originalMembers
    CareCircleInviteRepositoryProvider.repository = originalCircles
    NotificationPreferencesRepositoryProvider.repository = originalPreferences
    SessionAccess.reopen()
  }

  @Test
  fun showsOnlyWhilePrescriptionsAreShared_andTheCaregiversChoiceIsOn() {
    val medication = "patient/rx/med@2030-01-01T18:00"
    val cases: List<Triple<String, String, Access.() -> Unit>> =
        listOf(
            Triple("allowed", medication) {},
            Triple("Prescriptions no longer shared", medication) { share(CarePermission.PLANNING) },
            Triple("removed from the circle", medication) {
              members.setMembers("patient", emptyList())
            },
            Triple("medication reminders off", medication) {
              runBlocking {
                preferences.setFollowed(
                    "caregiver",
                    "patient",
                    NotificationCategory.MEDICATIONS,
                    false,
                )
              }
            },
            Triple("membership not known yet", medication) {
              members.unconfirmedMembers = setOf("patient" to "caregiver")
            },
            Triple("membership can't be read", medication) {
              members.observeError = IllegalStateException("denied")
            },
            Triple("choices can't be read", medication) {
              preferences.readFailure = IllegalStateException("denied")
            },
            Triple("not a medication's time", "patient/rx") {},
        )
    for ((case, item, setup) in cases) {
      Access().setup()
      val key = ReminderKey("caregiver", ReconcileCaregiverMedicationReminders.FEATURE, item)
      scheduler.schedule(
          Reminder(key, Instant.parse("2030-01-01T17:00:00Z"), "Alex's medication", "Ondansetron")
      )
      receive(shadowOf(shadowOf(alarms).scheduledAlarms.single().operation).savedIntent)
      val shown = notifications.activeNotifications.any { it.tag == key.uri().toString() }
      assertEquals(case, case == "allowed", shown)
      scheduler.cancel(key)
    }
  }

  // Delivers like Android: the receiver answers later, through goAsync(), within its 5 seconds
  private fun receive(intent: Intent) {
    val receiver = ReminderReceiver()
    // What Android gives a receiver; Robolectric only builds it inside its own package
    val pending =
        ShadowBroadcastPendingResult::class
            .java
            .getDeclaredMethod(
                "create",
                Int::class.java,
                String::class.java,
                Bundle::class.java,
                Boolean::class.java,
            )
            .apply { isAccessible = true }
            .invoke(null, 0, null, null, false) as BroadcastReceiver.PendingResult
    BroadcastReceiver::class
        .java
        .getMethod("setPendingResult", BroadcastReceiver.PendingResult::class.java)
        .invoke(receiver, pending)
    receiver.onReceive(context, intent)
    ShadowLooper.idleMainLooper(5, TimeUnit.SECONDS)
    assertTrue(Shadow.extract<ShadowBroadcastPendingResult>(pending).future.isDone)
  }
}
