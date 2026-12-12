// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.reminder

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.github.se.oncompanion.model.auth.*
import com.github.se.oncompanion.model.carecircle.*
import com.github.se.oncompanion.model.event.*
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
class CaregiverEventRecoveryTest {
  private val auth = FakeAuthRepository { AuthUser(it) }
  private val profiles = FakeUserProfileRepository()
  private val cachedProfiles =
      object : UserProfileRepository by profiles {
        override suspend fun getCachedProfile(uid: String) = profiles.getProfile(uid)
      }
  private val circles = FakeCareCircleInviteRepository()
  private val members = FakeCareCircleRepository()
  private val choices = FakeNotificationPreferencesRepository()
  private val events = FakeEventRepository()
  private val registrations = FakeEventRegistrationRepository()
  private val scheduler = FakeReminderScheduler()
  private val plans = FakeAppointmentReminderPlans()
  private var now = Instant.parse("2030-01-01T12:00:00Z")
  private val coordinator = eventCoordinator()

  private fun eventCoordinator(account: AuthRepository = auth) =
      ReconcileCaregiverEventReminders(
          AndroidCaregiverEventReminderText(ApplicationProvider.getApplicationContext<Context>()),
          scheduler,
          plans,
          account,
          profiles,
          circles,
          events,
          registrations,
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
      source: EventRepository = events,
      links: CareCircleInviteRepository = circles,
      account: AuthRepository = auth,
      confirmations: EventRegistrationRepository = registrations,
  ) =
      RestoreCaregiverEventReminders(
          account,
          cachedProfiles,
          links,
          members,
          choices,
          source,
          confirmations,
          coordinator,
      )

  private fun visit(at: Instant = now.plusSeconds(7200)) =
      Event(
          "visit",
          "Fictional group",
          "Fictional hall",
          LocalDateTime.ofInstant(at, ZoneOffset.UTC),
          summary = "",
          description = "",
      )

  private fun key(patient: String = "patient") =
      ReminderKey("caregiver", "caregiver-event", "$patient/visit")

  private fun follow(patient: String = "patient", sharing: Boolean = true) {
    circles.setJoinedCircles(
        "caregiver",
        circles.joinedCircles("caregiver") + JoinedCareCircle(patient, "Alex"),
    )
    choices.join("caregiver", patient)
    setSharing(patient, sharing)
    events.seed(visit())
    registrations.confirm(patient, "visit")
  }

  private fun setSharing(patient: String, sharing: Boolean) {
    members.setMembers(
        patient,
        listOf(
            CareCircleMember(
                "caregiver",
                "Sam",
                permissions = if (sharing) setOf(CarePermission.EVENTS) else emptySet(),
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
  fun timingAndStartedEventsMatchLivePolicy() = runTest {
    for ((at, expected) in
        listOf(
            now.plusSeconds(1800) to now,
            now.plusSeconds(7200) to now.plusSeconds(3600),
            now to null,
        )) {
      events.seed(visit(at))
      assertEquals(ReminderRestoration.COMPLETE, recovery().restore())
      assertEquals(expected, scheduler.reminders[key()]?.at)
    }
  }

  @Test
  fun pausedMissedTimeDoesNotCatchUpAfterReenabling() = runTest {
    recovery().restore()
    choices.setFollowed("caregiver", "patient", NotificationCategory.EVENTS, false)
    members.observeError = IllegalStateException("Unreadable membership")
    assertEquals(ReminderRestoration.COMPLETE, recovery().restore())
    assertFalse(scheduler.reminders.containsKey(key()))
    members.observeError = null
    choices.setFollowed("caregiver", "patient", NotificationCategory.EVENTS, true)
    events.seed(visit(now.plusSeconds(1800)))
    recovery().restore()
    assertFalse(scheduler.reminders.containsKey(key()))
  }

  @Test
  fun revokedSharingPausesOnlyItsAlarm_andRestoringAfterDueDoesNotCatchUp() = runTest {
    follow("another")

    assertEquals(ReminderRestoration.COMPLETE, recovery().restore())
    assertEquals(setOf(key(), key("another")), scheduler.reminders.keys)
    val otherReminder = scheduler.reminders.getValue(key("another"))

    setSharing("patient", false)
    assertEquals(ReminderRestoration.COMPLETE, recovery().restore())
    assertEquals(setOf(key("another")), scheduler.reminders.keys)
    assertEquals(otherReminder, scheduler.reminders[key("another")])

    assertTrue(plans.read("caregiver").getValue("patient/visit").timing.startsWith("paused:"))
    // The same event stays upcoming, but its reminder time passes while access is revoked.
    now = now.plusSeconds(5400)
    setSharing("patient", true)
    repeat(2) {
      assertEquals(ReminderRestoration.COMPLETE, recovery().restore())
      assertFalse(scheduler.reminders.containsKey(key()))
      assertTrue(scheduler.reminders.containsKey(key("another")))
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
    val broken =
        object : EventRepository by events {
          override suspend fun getCachedEvents(ids: Set<String>): List<Event> = error("Read failed")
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
        object : EventRepository by events {
          override suspend fun getCachedEvents(ids: Set<String>): List<Event> =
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
        object : EventRepository by events {
          override suspend fun getCachedEvents(ids: Set<String>): List<Event> {
            auth.signInWithGoogle("other")
            return events.getCachedEvents(ids)
          }
        }
    assertEquals(ReminderRestoration.IDLE, recovery(changed).restore())
    assertTrue(scheduler.reminders.isEmpty())
  }

  @Test
  fun directRestoreAfterSwitchingAccountsCannotChangeThePreviousOwnersReceipts() = runTest {
    recovery().restore()
    scheduler.reminders.clear()
    scheduler.scheduled.clear()
    val saved = plans.read("caregiver")
    for (other in listOf<String?>(null, "other")) {
      if (other == null) auth.signOut() else auth.signInWithGoogle(other)
      for (enabled in listOf(true, false)) {
        assertEquals(
            "account=$other, enabled=$enabled",
            EventReminderSync.IDLE,
            coordinator.restore(
                "caregiver",
                JoinedCareCircle("patient", "Alex"),
                listOf(visit()),
                setOf("visit"),
                enabled,
            ),
        )
        assertEquals(saved, plans.read("caregiver"))
        assertTrue(scheduler.reminders.isEmpty())
        assertTrue(scheduler.scheduled.isEmpty())
      }
    }
  }

  @Test
  fun rejectedEntryCannotResumeIfThePreviousAccountReturnsDuringOffRecovery() = runTest {
    recovery().restore()
    scheduler.reminders.clear()
    scheduler.scheduled.clear()
    val saved = plans.read("caregiver")
    for (rejectedIdentity in listOf(null, AuthUser("other"))) {
      var snapshot = rejectedIdentity
      val changingAccount =
          object : AuthRepository by auth {
            // Auth may switch again just after a read; an entry already rejected must stay
            // rejected.
            override val currentUser: AuthUser?
              get() = snapshot.also { snapshot = auth.currentUser }
          }
      assertEquals(
          EventReminderSync.IDLE,
          eventCoordinator(changingAccount)
              .restore(
                  "caregiver",
                  JoinedCareCircle("patient", "Alex"),
                  listOf(visit()),
                  setOf("visit"),
                  false,
              ),
      )
      assertEquals(saved, plans.read("caregiver"))
      assertTrue(scheduler.reminders.isEmpty())
      assertTrue(scheduler.scheduled.isEmpty())
    }
  }

  @Test
  fun patientRecoveryRetriesTakePriorityOverBlockedAlarmsInEitherPatientOrder() = runTest {
    follow("another")
    members.unconfirmedMembers = setOf("patient" to "caregiver")
    scheduler.result = ReminderScheduleResult.EXACT_ALARMS_BLOCKED
    val patients = circles.joinedCircles("caregiver")
    for (order in listOf(patients, patients.reversed())) {
      circles.setJoinedCircles("caregiver", order)
      scheduler.scheduled.clear()
      assertEquals(ReminderRestoration.RETRY, recovery().restore())
      assertEquals(listOf(key("another")), scheduler.scheduled.map { it.key })
      assertTrue(scheduler.reminders.isEmpty())
    }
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

  @Test
  fun absentConfirmationCacheDoesNotEraseReceipts_butKnownDeletedEventDoes() = runTest {
    recovery().restore()
    val saved = plans.read("caregiver")
    scheduler.reminders.clear()
    registrations.remove("patient", "visit")
    assertEquals(ReminderRestoration.COMPLETE, recovery().restore())
    assertEquals(saved, plans.read("caregiver"))
    registrations.confirm("patient", "visit")
    events.seed()
    assertEquals(ReminderRestoration.COMPLETE, recovery().restore())
    assertTrue(plans.read("caregiver").isEmpty())
  }

  @Test
  fun onePatientsUnreadableConfirmationsDoNotStopAnother() = runTest {
    follow("another")
    val source =
        object : EventRegistrationRepository by registrations {
          override suspend fun getCachedRegisteredEventIds(uid: String): Set<String> {
            if (uid == "patient") error("Cached confirmations unavailable")
            return registrations.registeredEventIds(uid)
          }
        }
    assertEquals(ReminderRestoration.RETRY, recovery(confirmations = source).restore())
    assertEquals(setOf(key("another")), scheduler.reminders.keys)
  }

  @Test
  fun combinedRecoveryAttemptsEveryKind_andPreservesOutcomePriority() = runTest {
    for ((first, second, expected) in
        listOf(
            Triple(
                ReminderRestoration.COMPLETE,
                ReminderRestoration.COMPLETE,
                ReminderRestoration.COMPLETE,
            ),
            Triple(
                ReminderRestoration.IDLE,
                ReminderRestoration.COMPLETE,
                ReminderRestoration.IDLE,
            ),
            Triple(
                ReminderRestoration.COMPLETE,
                ReminderRestoration.BLOCKED,
                ReminderRestoration.BLOCKED,
            ),
            Triple(
                ReminderRestoration.BLOCKED,
                ReminderRestoration.RETRY,
                ReminderRestoration.RETRY,
            ),
        )) {
      var calls = 0
      val both =
          RestoreCaregiverReminders(
              ReminderRestorer {
                calls++
                first
              },
              ReminderRestorer {
                calls++
                second
              },
              ReminderRestorer {
                calls++
                ReminderRestoration.COMPLETE
              },
          )
      assertEquals(expected, both.restore())
      assertEquals(3, calls)
    }
    var eventAttempted = false
    var medicationAttempted = false
    assertEquals(
        ReminderRestoration.RETRY,
        RestoreCaregiverReminders(
                ReminderRestorer { error("Appointment cache unavailable") },
                ReminderRestorer {
                  eventAttempted = true
                  ReminderRestoration.COMPLETE
                },
                ReminderRestorer {
                  medicationAttempted = true
                  ReminderRestoration.COMPLETE
                },
            )
            .restore(),
    )
    assertTrue(eventAttempted)
    assertTrue(medicationAttempted)
    try {
      RestoreCaregiverReminders(
              ReminderRestorer { throw CancellationException() },
              ReminderRestorer {
                fail("Cancelled work must stop")
                ReminderRestoration.COMPLETE
              },
              ReminderRestorer {
                fail("Cancelled work must stop")
                ReminderRestoration.COMPLETE
              },
          )
          .restore()
      fail("Cancellation must propagate")
    } catch (_: CancellationException) {}
  }
}
