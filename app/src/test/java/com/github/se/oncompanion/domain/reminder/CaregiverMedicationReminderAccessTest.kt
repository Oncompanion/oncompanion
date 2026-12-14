// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.reminder

import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CareCircleInviteRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CareCircleMember
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.FakeCareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.FakeCareCircleRepository
import com.github.se.oncompanion.model.carecircle.JoinedCareCircle
import com.github.se.oncompanion.model.reminder.FakeNotificationPreferencesRepository
import com.github.se.oncompanion.model.reminder.NotificationPreferencesRepositoryProvider
import com.github.se.oncompanion.model.user.FakeUserProfileRepository
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.model.user.UserProfile
import com.github.se.oncompanion.model.user.UserProfileRepositoryProvider
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Tests of [CaregiverMedicationReminderAccess] built with its providers' repositories. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CaregiverMedicationReminderAccessTest {
  private val auth = FakeAuthRepository { AuthUser(it) }
  private val members = FakeCareCircleRepository()
  private val originalAuth = AuthRepositoryProvider.repository
  private val originalProfiles = UserProfileRepositoryProvider.repository
  private val originalMembers = CareCircleRepositoryProvider.repository
  private val originalCircles = CareCircleInviteRepositoryProvider.repository
  private val originalPreferences = NotificationPreferencesRepositoryProvider.repository

  @Before
  fun setUp() = runTest {
    AuthRepositoryProvider.repository = auth
    UserProfileRepositoryProvider.repository =
        FakeUserProfileRepository().apply { seed(UserProfile("caregiver", Role.CAREGIVER, "Sam")) }
    CareCircleRepositoryProvider.repository = members
    CareCircleInviteRepositoryProvider.repository =
        FakeCareCircleInviteRepository().apply {
          setJoinedCircles("caregiver", listOf(JoinedCareCircle("patient", "Alex")))
        }
    NotificationPreferencesRepositoryProvider.repository = FakeNotificationPreferencesRepository()
    auth.signInWithGoogle("caregiver")
  }

  @After
  fun tearDown() {
    AuthRepositoryProvider.repository = originalAuth
    UserProfileRepositoryProvider.repository = originalProfiles
    CareCircleRepositoryProvider.repository = originalMembers
    CareCircleInviteRepositoryProvider.repository = originalCircles
    NotificationPreferencesRepositoryProvider.repository = originalPreferences
  }

  @Test
  fun theProvidersRepositories_openThePrescriptionOnlyWhilePrescriptionsAreShared() = runTest {
    val access = CaregiverMedicationReminderAccess()
    for ((permissions, expected) in
        listOf(
            setOf(CarePermission.PRESCRIPTIONS) to "Alex",
            setOf(CarePermission.PLANNING) to null,
        )) {
      members.setMembers(
          "patient",
          listOf(CareCircleMember("caregiver", "Sam", permissions = permissions)),
      )
      val patient = access.observe("caregiver", "patient/rx").first()
      if (expected == null) assertNull(patient)
      else assertEquals(expected, patient?.patientFirstName)
    }
  }
}
