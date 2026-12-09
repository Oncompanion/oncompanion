// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.domain.reminder

import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.*
import com.github.se.oncompanion.model.reminder.*
import com.github.se.oncompanion.model.user.*
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

/** Delivery requires shared access and an enabled choice; historical taps require access only. */
@OptIn(ExperimentalCoroutinesApi::class)
class CaregiverAppointmentReminderAccessTest {
  @Test
  fun malformedIdentitiesNeverSelectAPatient() {
    for (id in listOf("", "patient", "/visit", "patient/", "patient/visit/extra")) {
      assertNull(CaregiverAppointmentReminderAccess.patientOf(id))
    }
    assertEquals("patient", CaregiverAppointmentReminderAccess.patientOf("patient/visit"))
  }

  @Test
  fun accountRoleMembershipAndPreferenceAreIndependentGuards() = runTest {
    val auth = FakeAuthRepository { AuthUser(it) }
    val profiles = FakeUserProfileRepository()
    val members = FakeCareCircleRepository()
    val circles = FakeCareCircleInviteRepository()
    val preferences = FakeNotificationPreferencesRepository()
    val access = CaregiverAppointmentReminderAccess(auth, profiles, members, circles, preferences)
    profiles.seed(UserProfile("caregiver", Role.CAREGIVER, "Sam"))
    auth.signInWithGoogle("caregiver")
    circles.setJoinedCircles("caregiver", listOf(JoinedCareCircle("patient", "Alex")))
    preferences.join("caregiver", "patient")
    assertNull(access.observe("caregiver", "patient/visit", true).first())
    members.setMembers(
        "patient",
        listOf(CareCircleMember("caregiver", "Sam", permissions = setOf(CarePermission.PLANNING))),
    )
    assertEquals(
        "Alex",
        access.observe("caregiver", "patient/visit", true).first()?.patientFirstName,
    )
    preferences.setFollowed("caregiver", "patient", NotificationCategory.APPOINTMENTS, false)
    assertNull(access.observe("caregiver", "patient/visit", true).first())
    assertNotNull(access.observe("caregiver", "patient/visit").first())
    assertNull(access.observe("caregiver", "caregiver/visit").first())
    assertNull(access.observe("caregiver", "bad").first())
    assertNull(access.observe("another", "patient/visit").first())
    profiles.seed(UserProfile("caregiver", Role.PATIENT, "Sam"))
    assertNull(access.observe("caregiver", "patient/visit").first())
    auth.signOut()
    assertNull(access.observe("caregiver", "patient/visit").first())
  }
}
