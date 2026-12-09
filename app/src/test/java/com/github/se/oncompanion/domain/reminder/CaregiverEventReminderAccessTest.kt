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
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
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
  fun namedCasesCheckDeliveryAndHistoricalTapsIndependently() = runTest {
    val cases =
        listOf(
            Triple("allowed delivery", true, true),
            Triple("events off", true, false),
            Triple("tap with events off", false, true),
            Triple("started", true, false),
            Triple("past", true, false),
            Triple("historical tap", false, true),
            Triple("missing event", true, false),
            Triple("no confirmation", true, false),
            Triple("not shared", true, false),
            Triple("wrong permission", true, false),
            Triple("appointment choice off", true, true),
            Triple("unknown membership", true, false),
            Triple("not followed", true, false),
            Triple("other account", true, false),
            Triple("patient role", true, false),
            Triple("signed out", true, false),
            Triple("own identity", true, false),
            Triple("malformed identity", true, false),
        )
    for ((name, delivery, expected) in cases) {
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
      members.setMembers(
          "patient",
          listOf(CareCircleMember("caregiver", "Sam", permissions = setOf(CarePermission.EVENTS))),
      )
      preferences.join("caregiver", "patient")
      registrations.confirm("patient", "yoga")
      when (name) {
        "events off",
        "tap with events off" ->
            preferences.setFollowed("caregiver", "patient", NotificationCategory.EVENTS, false)
        "started" ->
            events.seed(event.copy(startDateTime = LocalDateTime.ofInstant(now, ZoneOffset.UTC)))
        "past",
        "historical tap" ->
            events.seed(
                event.copy(
                    startDateTime = LocalDateTime.ofInstant(now.minusSeconds(60), ZoneOffset.UTC)
                )
            )
        "missing event" -> events.seed()
        "no confirmation" -> registrations.remove("patient", "yoga")
        "not shared",
        "wrong permission" -> {
          members.setMembers(
              "patient",
              listOf(
                  CareCircleMember(
                      "caregiver",
                      "Sam",
                      permissions =
                          if (name == "wrong permission") setOf(CarePermission.PLANNING)
                          else emptySet(),
                  )
              ),
          )
          registrations.observeError = IllegalStateException("Must not read private confirmations")
        }
        "appointment choice off" ->
            preferences.setFollowed(
                "caregiver",
                "patient",
                NotificationCategory.APPOINTMENTS,
                false,
            )
        "unknown membership" -> members.unconfirmedMembers = setOf("patient" to "caregiver")
        "not followed" -> circles.setJoinedCircles("caregiver", emptyList())
        "other account" -> auth.signInWithGoogle("other")
        "patient role" -> profiles.seed(UserProfile("caregiver", Role.PATIENT, "Sam"))
        "signed out" -> auth.signOut()
      }
      val item =
          when (name) {
            "own identity" -> "caregiver/yoga"
            "malformed identity" -> "bad"
            else -> "patient/yoga"
          }
      assertEquals(
          name,
          if (expected) "Alex" else null,
          access.observe("caregiver", item, delivery).first()?.patientFirstName,
      )
    }
  }

  @Test
  fun registrationArrivingAfterTheEventStartsCannotAuthorizeDelivery() = runTest {
    val auth = FakeAuthRepository { AuthUser(it) }
    val profiles = FakeUserProfileRepository()
    val members = FakeCareCircleRepository()
    val circles = FakeCareCircleInviteRepository()
    val preferences = FakeNotificationPreferencesRepository()
    val registrations = FakeEventRegistrationRepository()
    var now = Instant.parse("2030-01-01T12:00:00Z")
    val events =
        FakeEventRepository(
            listOf(
                Event(
                    "yoga",
                    "Yoga",
                    "Hall",
                    LocalDateTime.ofInstant(now.plusSeconds(1), ZoneOffset.UTC),
                    summary = "",
                    description = "",
                )
            )
        )
    val clock =
        object : Clock() {
          override fun instant() = now

          override fun getZone(): ZoneId = ZoneOffset.UTC

          override fun withZone(zone: ZoneId): Clock = this
        }
    profiles.seed(UserProfile("caregiver", Role.CAREGIVER, "Sam"))
    auth.signInWithGoogle("caregiver")
    circles.setJoinedCircles("caregiver", listOf(JoinedCareCircle("patient", "Alex")))
    members.setMembers(
        "patient",
        listOf(CareCircleMember("caregiver", "Sam", permissions = setOf(CarePermission.EVENTS))),
    )
    preferences.join("caregiver", "patient")
    val answers = mutableListOf<JoinedCareCircle?>()
    val access =
        CaregiverEventReminderAccess(
            auth,
            profiles,
            members,
            circles,
            preferences,
            registrations,
            events,
            clock,
        )
    backgroundScope.launch {
      access.observe("caregiver", "patient/yoga", true).collect { answers += it }
    }
    runCurrent()
    now = now.plusSeconds(2)
    registrations.confirm("patient", "yoga")
    runCurrent()
    assertTrue("The waiting check must have emitted", answers.isNotEmpty())
    assertTrue(
        "A late confirmation cannot authorize an already-started event",
        answers.all { it == null },
    )
  }
}
