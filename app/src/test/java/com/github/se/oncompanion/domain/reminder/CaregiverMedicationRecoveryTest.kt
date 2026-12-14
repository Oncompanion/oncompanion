// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.reminder

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.github.se.oncompanion.model.appointment.AppointmentRepositoryProvider
import com.github.se.oncompanion.model.appointment.FakeAppointmentRepository
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CareCircleInviteRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CareCircleMember
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.FakeCareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.FakeCareCircleRepository
import com.github.se.oncompanion.model.carecircle.JoinedCareCircle
import com.github.se.oncompanion.model.event.EventRegistrationRepositoryProvider
import com.github.se.oncompanion.model.event.EventRepositoryProvider
import com.github.se.oncompanion.model.event.FakeEventRegistrationRepository
import com.github.se.oncompanion.model.event.FakeEventRepository
import com.github.se.oncompanion.model.medication.FakeMedicationRepository
import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.MedicationRepository
import com.github.se.oncompanion.model.medication.MedicationRepositoryProvider
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.medication.PrescriptionConfirmation
import com.github.se.oncompanion.model.reminder.AndroidCaregiverAppointmentReminderText
import com.github.se.oncompanion.model.reminder.AndroidCaregiverEventReminderText
import com.github.se.oncompanion.model.reminder.AndroidCaregiverMedicationReminderText
import com.github.se.oncompanion.model.reminder.FakeAppointmentReminderPlans
import com.github.se.oncompanion.model.reminder.FakeMedicationReminderPlans
import com.github.se.oncompanion.model.reminder.FakeNotificationPreferencesRepository
import com.github.se.oncompanion.model.reminder.FakeReminderScheduler
import com.github.se.oncompanion.model.reminder.NotificationCategory
import com.github.se.oncompanion.model.reminder.NotificationPreferencesRepositoryProvider
import com.github.se.oncompanion.model.reminder.ReminderKey
import com.github.se.oncompanion.model.reminder.ReminderScheduleResult
import com.github.se.oncompanion.model.reminder.ReminderText
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.model.user.FakeUserProfileRepository
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.model.user.UserProfile
import com.github.se.oncompanion.model.user.UserProfileRepository
import com.github.se.oncompanion.model.user.UserProfileRepositoryProvider
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests of [RestoreCaregiverMedicationReminders] and
 * [ReconcileCaregiverMedicationReminders.restore], on their own and through [RestoreReminders].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CaregiverMedicationRecoveryTest {
  private val today = LocalDate.of(2030, 1, 1)
  private val noon = Instant.parse("2030-01-01T12:00:00Z")
  private val auth = FakeAuthRepository { AuthUser(it) }
  private val profiles = FakeUserProfileRepository()
  // The restore reads the profile from the cache, which the fake answers like a read
  private val cachedProfiles =
      object : UserProfileRepository by profiles {
        override suspend fun getCachedProfile(uid: String) = profiles.getProfile(uid)
      }
  private val circles = FakeCareCircleInviteRepository()
  private val members = FakeCareCircleRepository()
  private val medications = FakeMedicationRepository()
  private val preferences = FakeNotificationPreferencesRepository()
  private val scheduler = FakeReminderScheduler()
  private val plans = FakeMedicationReminderPlans()
  // The daily renewal runs on later days, so the tests can move the clock forward
  private val clock =
      object : Clock() {
        var now = noon

        override fun instant() = now

        override fun getZone(): ZoneId = ZoneOffset.UTC

        override fun withZone(zone: ZoneId) = this
      }

  private fun coordinator(account: AuthRepository = auth) =
      ReconcileCaregiverMedicationReminders(
          AndroidCaregiverMedicationReminderText(
              ApplicationProvider.getApplicationContext<Context>()
          ),
          scheduler,
          plans,
          account,
          profiles,
          circles,
          medications,
          preferences,
          members,
          clock,
          ZoneOffset.UTC,
      )

  private fun recovery(
      medicines: MedicationRepository = medications,
      account: AuthRepository = auth,
  ) =
      RestoreCaregiverMedicationReminders(
          account,
          cachedProfiles,
          circles,
          members,
          preferences,
          medicines,
          coordinator(account),
      )

  private fun medication(times: List<String> = listOf("09:00", "18:00"), days: Int = 2) =
      Medication(
          id = "med",
          prescriptionId = "rx",
          name = "Ondansetron",
          dosage = "1 tablet",
          frequency = "Twice a day",
          startDate = today,
          durationDays = days,
          reminderTimes = times.map(LocalTime::parse),
      )

  private fun save(patient: String, vararg medication: Medication) {
    medications.seed(
        patient,
        Prescription(
            "rx",
            prescribedOn = today,
            medications = medication.toList(),
            confirmation = PrescriptionConfirmation.CONFIRMED,
        ),
    )
  }

  private fun follow(patient: String = "patient") {
    preferences.join("caregiver", patient)
    circles.setJoinedCircles(
        "caregiver",
        circles.joinedCircles("caregiver") + JoinedCareCircle(patient, "Alex"),
    )
    share(patient, true)
    save(patient, medication())
  }

  private fun share(patient: String, shared: Boolean) {
    val permissions = if (shared) setOf(CarePermission.PRESCRIPTIONS) else emptySet()
    members.setMembers(
        patient,
        listOf(CareCircleMember("caregiver", "Sam", permissions = permissions)),
    )
  }

  private fun key(id: String, patient: String = "patient") =
      ReminderKey("caregiver", "caregiver-medication", "$patient/rx/med@$id")

  private fun pending(patient: String = "patient") =
      scheduler.reminders.keys.filter { it.itemId.startsWith("$patient/") }.toSet()

  // Today's 09:00 has passed at noon; the medication ends tomorrow
  private fun upcoming(patient: String = "patient") =
      setOf(key("2030-01-01T18:00", patient), key("2030-01-02T09:00", patient)) +
          key("2030-01-02T18:00", patient)

  @Before
  fun setUp() = runTest {
    SessionAccess.reopen()
    profiles.seed(UserProfile("caregiver", Role.CAREGIVER, "Sam"))
    auth.signInWithGoogle("caregiver")
    follow()
  }

  private val originalAuth = AuthRepositoryProvider.repository
  private val originalProfiles = UserProfileRepositoryProvider.repository
  private val originalCircles = CareCircleInviteRepositoryProvider.repository
  private val originalMembers = CareCircleRepositoryProvider.repository
  private val originalPreferences = NotificationPreferencesRepositoryProvider.repository
  private val originalMedications = MedicationRepositoryProvider.repository
  private val originalAppointments = AppointmentRepositoryProvider.repository
  private val originalEvents = EventRepositoryProvider.repository
  private val originalRegistrations = EventRegistrationRepositoryProvider.repository

  @After
  fun tearDown() {
    SessionAccess.reopen()
    AuthRepositoryProvider.repository = originalAuth
    UserProfileRepositoryProvider.repository = originalProfiles
    CareCircleInviteRepositoryProvider.repository = originalCircles
    CareCircleRepositoryProvider.repository = originalMembers
    NotificationPreferencesRepositoryProvider.repository = originalPreferences
    MedicationRepositoryProvider.repository = originalMedications
    AppointmentRepositoryProvider.repository = originalAppointments
    EventRepositoryProvider.repository = originalEvents
    EventRegistrationRepositoryProvider.repository = originalRegistrations
    CaregiverAppointmentRemindersProvider.reset()
    CaregiverEventRemindersProvider.reset()
    CaregiverMedicationRemindersProvider.reset()
  }

  @Test
  fun afterARestart_theRemindersStillToComeAreScheduledAgain_fromTheCache_withoutCatchingUp() =
      runTest {
        assertEquals(ReminderRestoration.COMPLETE, recovery().restore())
        assertEquals(upcoming(), scheduler.reminders.keys)
        val reminder = scheduler.reminders.getValue(key("2030-01-01T18:00"))
        assertEquals("Alex · Ondansetron", reminder.title)

        // Android forgets every alarm when the phone restarts
        scheduler.reminders.clear()
        assertEquals(ReminderRestoration.COMPLETE, recovery().restore())
        assertEquals(upcoming(), scheduler.reminders.keys)
      }

  @Test
  fun theRestartRecovery_restoresThemThroughTheProductionCaregiverRestorers() = runTest {
    val context = ApplicationProvider.getApplicationContext<Context>()
    // The caregiver restorers the recovery builds read these providers
    AuthRepositoryProvider.repository = auth
    UserProfileRepositoryProvider.repository = cachedProfiles
    CareCircleInviteRepositoryProvider.repository = circles
    CareCircleRepositoryProvider.repository = members
    NotificationPreferencesRepositoryProvider.repository = preferences
    MedicationRepositoryProvider.repository = medications
    AppointmentRepositoryProvider.repository = FakeAppointmentRepository()
    EventRepositoryProvider.repository = FakeEventRepository(emptyList())
    EventRegistrationRepositoryProvider.repository = FakeEventRegistrationRepository()
    CaregiverAppointmentRemindersProvider.coordinator =
        ReconcileCaregiverAppointmentReminders(
            AndroidCaregiverAppointmentReminderText(context),
            scheduler,
            FakeAppointmentReminderPlans(),
        )
    CaregiverEventRemindersProvider.coordinator =
        ReconcileCaregiverEventReminders(
            AndroidCaregiverEventReminderText(context),
            scheduler,
            FakeAppointmentReminderPlans(),
        )
    CaregiverMedicationRemindersProvider.coordinator = coordinator()
    // Only the patient's own reminders are given: the caregiver's come from the defaults
    val recovery =
        RestoreReminders(
            profiles = cachedProfiles,
            auth = auth,
            appointmentReminders =
                ReconcileAppointmentReminders(
                    { appointment, _ -> ReminderText(appointment.title, "") },
                    FakeAppointmentRepository(),
                    auth,
                    profiles,
                    scheduler,
                    FakeAppointmentReminderPlans(),
                    clock,
                    preferences = preferences,
                ),
            medicationReminders =
                ReconcileMedicationReminders(
                    medications,
                    auth,
                    scheduler,
                    FakeMedicationReminderPlans(),
                    clock,
                    ZoneOffset.UTC,
                    preferences,
                ),
            eventReminders =
                ReconcileEventReminders(
                    { ReminderText(it.title, it.place) },
                    auth,
                    scheduler,
                    FakeAppointmentReminderPlans(),
                    clock,
                ),
        )
    assertEquals(ReminderRestoration.COMPLETE, recovery.restore())
    assertEquals(upcoming(), scheduler.reminders.keys)
  }

  @Test
  fun turnedOffOrNoLongerShared_cancelsOnlyThatPatientsReminders() = runTest {
    follow("another")
    recovery().restore()
    assertEquals(upcoming() + upcoming("another"), scheduler.reminders.keys)

    preferences.setFollowed("caregiver", "patient", NotificationCategory.MEDICATIONS, false)
    // Off holds even when the cache doesn't know the membership
    members.unconfirmedMembers = setOf("patient" to "caregiver")
    assertEquals(ReminderRestoration.COMPLETE, recovery().restore())
    assertEquals(upcoming("another"), scheduler.reminders.keys)

    share("another", false)
    assertEquals(ReminderRestoration.COMPLETE, recovery().restore())
    assertTrue(scheduler.reminders.isEmpty())
    assertTrue(plans.read("caregiver").isEmpty())

    // Removed from the circle
    share("another", true)
    recovery().restore()
    members.setMembers("another", emptyList())
    assertEquals(ReminderRestoration.COMPLETE, recovery().restore())
    assertTrue(scheduler.reminders.isEmpty())
  }

  @Test
  fun aMedicationMissingFromTheCache_keepsItsReminders_butAChangedTimeIsCancelled() = runTest {
    recovery().restore()
    val saved = plans.read("caregiver")

    // The cache lost the prescription: it may still exist, so nothing is cancelled
    save("patient")
    assertEquals(ReminderRestoration.COMPLETE, recovery().restore())
    assertEquals(saved, plans.read("caregiver"))
    assertEquals(upcoming(), pending())

    // The patient moved the evening time: the old one is cancelled
    save("patient", medication(listOf("09:00", "20:00")))
    recovery().restore()
    assertEquals(
        setOf(key("2030-01-01T20:00"), key("2030-01-02T09:00"), key("2030-01-02T20:00")),
        pending(),
    )
  }

  @Test
  fun afterARestart_aMedicationMissingFromTheCache_keepsItsRecords_butGetsNoAlarmUntilItIsBack() =
      runTest {
        recovery().restore()
        val saved = plans.read("caregiver")

        // Android forgot the alarms, and the cache lost the prescription
        scheduler.reminders.clear()
        save("patient")
        assertEquals(ReminderRestoration.COMPLETE, recovery().restore())
        // The records stay, so nothing is cancelled, but they alone ring nothing
        assertEquals(saved, plans.read("caregiver"))
        assertTrue(scheduler.reminders.isEmpty())

        // Back in the cache: its alarms are scheduled again
        save("patient", medication())
        assertEquals(ReminderRestoration.COMPLETE, recovery().restore())
        assertEquals(upcoming(), scheduler.reminders.keys)
      }

  @Test
  fun theDailyRenewal_addsTheNextDay_withoutCatchingUpOrDuplicating() = runTest {
    save("patient", medication(days = 5))
    recovery().restore()
    assertEquals(
        setOf("2030-01-01T18:00", "2030-01-02T09:00", "2030-01-02T18:00")
            .plus(setOf("2030-01-03T09:00", "2030-01-03T18:00"))
            .map { key(it) }
            .toSet(),
        scheduler.reminders.keys,
    )

    // A day later, the app still closed: the alarms whose time passed have rung
    clock.now = noon.plus(Duration.ofDays(1))
    for (id in listOf("2030-01-01T18:00", "2030-01-02T09:00")) {
      scheduler.reminders.remove(key(id))
      scheduler.delivered += key(id)
    }
    scheduler.scheduled.clear()
    assertEquals(ReminderRestoration.COMPLETE, recovery().restore())
    val next =
        setOf("2030-01-02T18:00", "2030-01-03T09:00", "2030-01-03T18:00")
            .plus(setOf("2030-01-04T09:00", "2030-01-04T18:00"))
            .map { key(it) }
            .toSet()
    assertEquals(next, scheduler.reminders.keys)
    // Each one is set once: the ones already waiting are replaced, not doubled
    assertEquals(next.toList(), scheduler.scheduled.map { it.key }.sortedBy { it.itemId })
  }

  @Test
  fun anUnknownAccessOrChoice_isTriedAgain_withoutStoppingAnotherPatient() = runTest {
    follow("another")
    members.unconfirmedMembers = setOf("patient" to "caregiver")
    assertEquals(ReminderRestoration.RETRY, recovery().restore())
    assertEquals(upcoming("another"), scheduler.reminders.keys)

    members.unconfirmedMembers = emptySet()
    preferences.followed.value =
        mapOf("caregiver" to preferences.followed.value.getValue("caregiver") - "patient")
    assertEquals(ReminderRestoration.RETRY, recovery().restore())
    assertEquals(upcoming("another"), scheduler.reminders.keys)
  }

  @Test
  fun aFailedRead_isTriedAgain_andKeepsTheReminders_butACancellationStops() = runTest {
    recovery().restore()
    val saved = plans.read("caregiver")
    for ((error, expected) in
        listOf(
            IllegalStateException("Cache unavailable") to ReminderRestoration.RETRY,
            CancellationException("Cancelled") to null,
        )) {
      val broken =
          object : MedicationRepository by medications {
            override suspend fun getCachedMedications(uid: String): List<Medication> = throw error
          }
      try {
        assertEquals(expected, recovery(broken).restore())
        if (expected == null) fail("A cancellation must go through")
      } catch (_: CancellationException) {}
      assertEquals(saved, plans.read("caregiver"))
    }
    preferences.readFailure = IllegalStateException("Choices unavailable")
    assertEquals(ReminderRestoration.RETRY, recovery().restore())
  }

  @Test
  fun blockedAlarms_areScheduledOnceAndroidAllowsThemAgain() = runTest {
    scheduler.result = ReminderScheduleResult.EXACT_ALARMS_BLOCKED
    assertEquals(ReminderRestoration.BLOCKED, recovery().restore())
    assertTrue(scheduler.reminders.isEmpty())
    scheduler.result = ReminderScheduleResult.SCHEDULED
    assertEquals(ReminderRestoration.COMPLETE, recovery().restore())
    assertEquals(upcoming(), scheduler.reminders.keys)
  }

  @Test
  fun signedOut_aPatientsAccount_orAnAccountThatChanged_schedulesNothing() = runTest {
    auth.signOut()
    assertEquals(ReminderRestoration.IDLE, recovery().restore())
    // An account whose profile isn't in the cache
    auth.signInWithGoogle("stranger")
    assertEquals(ReminderRestoration.IDLE, recovery().restore())
    profiles.seed(UserProfile("caregiver", Role.PATIENT, "Sam"))
    auth.signInWithGoogle("caregiver")
    assertEquals(ReminderRestoration.IDLE, recovery().restore())

    profiles.seed(UserProfile("caregiver", Role.CAREGIVER, "Sam"))
    val switching =
        object : MedicationRepository by medications {
          override suspend fun getCachedMedications(uid: String): List<Medication> {
            auth.signInWithGoogle("other")
            return medications.getCachedMedications(uid)
          }
        }
    assertEquals(ReminderRestoration.IDLE, recovery(switching).restore())
    assertTrue(scheduler.reminders.isEmpty())
    assertTrue(plans.read("caregiver").isEmpty())
  }

  @Test
  fun aRestoreForAnAccountThatLeft_changesNothing() = runTest {
    recovery().restore()
    scheduler.reminders.clear()
    val saved = plans.read("caregiver")
    auth.signOut()
    for (enabled in listOf(true, false)) {
      assertEquals(
          MedicationReminderSync.IDLE,
          coordinator()
              .restore(
                  "caregiver",
                  JoinedCareCircle("patient", "Alex"),
                  listOf(medication()),
                  enabled,
              ),
      )
      assertEquals(saved, plans.read("caregiver"))
      assertTrue(scheduler.reminders.isEmpty())
    }
  }
}
