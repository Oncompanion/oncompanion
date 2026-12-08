// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.domain.reminder

import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.*
import com.github.se.oncompanion.model.event.*
import com.github.se.oncompanion.model.reminder.*
import com.github.se.oncompanion.model.user.*
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import java.time.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

/**
 * Checks private registration reads, account/access guards and future-event delivery eligibility.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CaregiverEventReminderAccessTest {
  @Test
  fun malformedIdentitiesNeverSelectAPatient() {
    for (id in listOf("", "patient", "/event", "patient/", "patient/event/extra")) assertNull(
        CaregiverEventReminderAccess.patientOf(id)
    )
    assertEquals("patient", CaregiverEventReminderAccess.patientOf("patient/event"))
  }

  @Test
  fun deliveryRequiresConfirmedSharedUpcomingEventButHistoricalTapIgnoresPreference() = runTest {
    val auth = FakeAuthRepository { AuthUser(it) }
    val profiles = FakeUserProfileRepository()
    val members = FakeCareCircleRepository()
    val circles = FakeCareCircleInviteRepository()
    val preferences = FakeNotificationPreferencesRepository()
    val registrations = FakeEventRegistrationRepository()
    val now = Instant.parse("2030-01-01T12:00:00Z")
    val event =
        Event(
            "yoga",
            "Yoga",
            "Hall",
            LocalDateTime.of(2030, 1, 1, 14, 0),
            summary = "",
            description = "",
        )
    val events = FakeEventRepository(listOf(event))
    val access =
        CaregiverEventReminderAccess(
            auth,
            profiles,
            members,
            circles,
            preferences,
            registrations,
            events,
            Clock.fixed(now, ZoneOffset.UTC),
        )
    profiles.seed(UserProfile("caregiver", Role.CAREGIVER, "Sam"))
    auth.signInWithGoogle("caregiver")
    circles.setJoinedCircles("caregiver", listOf(JoinedCareCircle("patient", "Alex")))
    preferences.join("caregiver", "patient")
    registrations.observeError = IllegalStateException("Must not read private confirmations")
    assertNull(access.observe("caregiver", "patient/yoga", true).first())
    registrations.observeError = null
    members.setMembers(
        "patient",
        listOf(CareCircleMember("caregiver", "Sam", permissions = setOf(CarePermission.EVENTS))),
    )
    assertNull(access.observe("caregiver", "patient/yoga", true).first())
    registrations.confirm("patient", "yoga")
    assertEquals(
        "Alex",
        access.observe("caregiver", "patient/yoga", true).first()?.patientFirstName,
    )
    preferences.setFollowed("caregiver", "patient", NotificationCategory.EVENTS, false)
    assertNull(access.observe("caregiver", "patient/yoga", true).first())
    assertNotNull(access.observe("caregiver", "patient/yoga").first())
    preferences.setFollowed("caregiver", "patient", NotificationCategory.EVENTS, true)
    for (seconds in listOf(0L, -60L)) {
      events.seed(
          event.copy(
              startDateTime = LocalDateTime.ofInstant(now.plusSeconds(seconds), ZoneOffset.UTC)
          )
      )
      assertNull(access.observe("caregiver", "patient/yoga", true).first())
      assertNotNull(access.observe("caregiver", "patient/yoga").first())
    }
    events.seed()
    assertNull(access.observe("caregiver", "patient/yoga", true).first())
    registrations.remove("patient", "yoga")
    assertNull(access.observe("caregiver", "patient/yoga").first())
    assertNull(access.observe("caregiver", "caregiver/yoga").first())
    assertNull(access.observe("caregiver", "bad").first())
    assertNull(access.observe("other", "patient/yoga").first())
    registrations.confirm("patient", "yoga")
    profiles.seed(UserProfile("caregiver", Role.PATIENT, "Sam"))
    assertNull(access.observe("caregiver", "patient/yoga").first())
    auth.signOut()
    assertNull(access.observe("caregiver", "patient/yoga").first())
  }
}
