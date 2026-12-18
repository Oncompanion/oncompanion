// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.reminder

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CareCircleMember
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.FakeCareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.FakeCareCircleRepository
import com.github.se.oncompanion.model.carecircle.JoinedCareCircle
import com.github.se.oncompanion.model.medication.FakeMedicationRepository
import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.MedicationRepository
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.medication.PrescriptionConfirmation
import com.github.se.oncompanion.model.reminder.AndroidCaregiverMedicationReminderText
import com.github.se.oncompanion.model.reminder.FakeMedicationReminderPlans
import com.github.se.oncompanion.model.reminder.FakeNotificationPreferencesRepository
import com.github.se.oncompanion.model.reminder.FakeReminderScheduler
import com.github.se.oncompanion.model.reminder.MedicationReminderPlansProvider
import com.github.se.oncompanion.model.reminder.NotificationCategory
import com.github.se.oncompanion.model.reminder.Reminder
import com.github.se.oncompanion.model.reminder.ReminderKey
import com.github.se.oncompanion.model.reminder.ReminderScheduleResult
import com.github.se.oncompanion.model.reminder.ReminderSchedulerProvider
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.model.user.FakeUserProfileRepository
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.model.user.UserProfile
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Tests of [ReconcileCaregiverMedicationReminders] and its provider. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ReconcileCaregiverMedicationRemindersTest {
  private val today = LocalDate.of(2030, 1, 1)
  private val noon = Instant.parse("2030-01-01T12:00:00Z")
  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val auth = FakeAuthRepository { AuthUser(it) }
  private val profiles = FakeUserProfileRepository()
  private val circles = FakeCareCircleInviteRepository()
  private val members = FakeCareCircleRepository()
  private val medications = FakeMedicationRepository()
  private val preferences = FakeNotificationPreferencesRepository()
  private val scheduler = FakeReminderScheduler()
  private val plans = FakeMedicationReminderPlans()
  private val states = mutableListOf<MedicationReminderSync>()

  @Before fun setUp() = SessionAccess.reopen()

  @After
  fun tearDown() {
    SessionAccess.reopen()
    CaregiverMedicationRemindersProvider.reset()
    MedicationReminderPlansProvider.reset()
    ReminderSchedulerProvider.reset()
  }

  private fun coordinator(
      account: AuthRepository = auth,
      medicines: MedicationRepository = medications,
  ) =
      ReconcileCaregiverMedicationReminders(
          AndroidCaregiverMedicationReminderText(context),
          scheduler,
          plans,
          account,
          profiles,
          circles,
          medicines,
          preferences,
          members,
          Clock.fixed(noon, ZoneOffset.UTC),
          ZoneOffset.UTC,
      )

  private fun medication(
      id: String = "med",
      times: List<String> = listOf("09:00", "18:00"),
      start: LocalDate = today,
      days: Int? = 2,
      dosage: String? = "1 tablet",
  ) =
      Medication(
          id = id,
          prescriptionId = "rx",
          name = "Ondansetron",
          dosage = dosage,
          frequency = "Twice a day",
          startDate = start,
          durationDays = days,
          reminderTimes = times.map(LocalTime::parse),
      )

  private fun TestScope.save(
      vararg medication: Medication,
      patient: String = "patient",
      confirmation: PrescriptionConfirmation = PrescriptionConfirmation.CONFIRMED,
  ) {
    medications.seed(
        patient,
        Prescription(
            "rx",
            prescribedOn = today,
            medications = medication.toList(),
            confirmation = confirmation,
        ),
    )
    runCurrent()
  }

  private fun follow(
      patient: String = "patient",
      name: String = "Alex",
      permissions: Set<CarePermission> = setOf(CarePermission.PRESCRIPTIONS),
  ) {
    preferences.join("caregiver", patient)
    circles.setJoinedCircles(
        "caregiver",
        circles.joinedCircles("caregiver") + JoinedCareCircle(patient, name),
    )
    members.setMembers(
        patient,
        listOf(CareCircleMember("caregiver", "Sam", permissions = permissions)),
    )
  }

  private suspend fun signIn(uid: String = "caregiver", role: Role = Role.CAREGIVER) {
    profiles.seed(UserProfile(uid, role, "Sam"))
    auth.signInWithGoogle(uid)
  }

  private fun TestScope.watch(repair: Boolean = false) {
    backgroundScope.launch { coordinator().observe(repair).collect { states += it } }
    runCurrent()
  }

  private fun key(id: String, patient: String = "patient") =
      ReminderKey("caregiver", "caregiver-medication", "$patient/rx/$id")

  /** When the pending alarms ring, earliest first. */
  private fun pending(): List<Instant> = scheduler.reminders.values.map(Reminder::at).sorted()

  private fun at(text: String) = Instant.parse(text)

  @Test
  fun eachTimeThePatientChose_ringsFromTheStartDate_toTheEndOfTheDuration_withoutCatchingUp() =
      runTest {
        signIn()
        follow()
        save(medication())
        watch()

        // 09:00 today has passed; the duration ends tomorrow
        assertEquals(
            listOf(
                at("2030-01-01T18:00:00Z"),
                at("2030-01-02T09:00:00Z"),
                at("2030-01-02T18:00:00Z"),
            ),
            pending(),
        )
        assertEquals(MedicationReminderSync.SYNCHRONIZED, states.last())
        val reminder = scheduler.reminders.getValue(key("med@2030-01-01T18:00"))
        assertEquals("Alex · Ondansetron", reminder.title)
        assertEquals("1 tablet", reminder.text)
      }

  @Test
  fun thePatientsNewFirstName_replacesTheOldOneInThePlannedReminders() = runTest {
    signIn()
    follow()
    save(medication())
    watch()
    circles.updateOwnerFirstName("patient", "Alexa")
    runCurrent()
    val titles = scheduler.reminders.values.map { it.title }
    assertEquals(List(3) { "Alexa · Ondansetron" }, titles)
  }

  @Test
  fun noTimeChosen_aStartLater_aWaitingPrescription_orAnotherSection_remindsOfNothing() = runTest {
    signIn()
    val cases =
        listOf(
            // The frequency says twice a day, but no time was chosen: nothing is guessed
            Triple(medication(times = emptyList()), PrescriptionConfirmation.CONFIRMED, null),
            Triple(medication(start = today.plusDays(5)), PrescriptionConfirmation.CONFIRMED, null),
            Triple(medication(), PrescriptionConfirmation.PENDING, null),
            Triple(medication(), PrescriptionConfirmation.CONFIRMED, CarePermission.PLANNING),
        )
    for ((entry, confirmation, shared) in cases) {
      follow(permissions = setOfNotNull(shared ?: CarePermission.PRESCRIPTIONS))
      save(entry, confirmation = confirmation)
      val job = backgroundScope.launch { coordinator().observe().collect { states += it } }
      runCurrent()
      assertTrue("$entry $confirmation $shared", scheduler.scheduled.isEmpty())
      job.cancel()
      runCurrent()
    }
  }

  @Test
  fun theNotification_namesThePatient_thenTheMedication_andItsDosageWhenRecorded() = runTest {
    signIn()
    follow(name = "Anne")
    save(medication(dosage = null, times = listOf("18:00"), days = 1))
    watch()

    val reminder = scheduler.reminders.values.single()
    assertEquals("Anne · Ondansetron", reminder.title)
    assertEquals("", reminder.text)
    assertFalse(plans.read("caregiver").toString().contains("Ondansetron"))
  }

  @Test
  fun changes_updateTheReminders_andDeletingThePrescription_cancelsThem() = runTest {
    signIn()
    follow()
    save(medication(times = listOf("18:00")))
    watch()
    assertEquals(listOf(at("2030-01-01T18:00:00Z"), at("2030-01-02T18:00:00Z")), pending())

    save(medication(times = listOf("20:00"), days = 1))
    assertEquals(listOf(at("2030-01-01T20:00:00Z")), pending())

    // The same snapshot again schedules nothing twice
    val scheduled = scheduler.scheduled.size
    save(medication(times = listOf("20:00"), days = 1))
    assertEquals(scheduled, scheduler.scheduled.size)

    medications.deletePrescription("patient", "rx")
    runCurrent()
    assertTrue(scheduler.reminders.isEmpty())
    assertTrue(plans.read("caregiver").isEmpty())
  }

  @Test
  fun turningOffOnePatient_cancelsTheirs_andOnAgain_schedulesOnlyTheTimesToCome() = runTest {
    signIn()
    for (patient in listOf("first", "second")) {
      follow(patient)
      save(medication(times = listOf("18:00"), days = 1), patient = patient)
    }
    watch()
    assertEquals(2, scheduler.reminders.size)

    preferences.setFollowed("caregiver", "first", NotificationCategory.MEDICATIONS, false)
    runCurrent()
    assertEquals(setOf(key("med@2030-01-01T18:00", "second")), scheduler.reminders.keys)

    preferences.setFollowed("caregiver", "first", NotificationCategory.MEDICATIONS, true)
    runCurrent()
    assertEquals(2, scheduler.reminders.size)
  }

  @Test
  fun turningOff_cancelsOneAndroidHasntRungYet_butKeepsTheNotificationOfOneThatRang() = runTest {
    signIn()
    follow()
    save(medication(times = listOf("18:00")))
    watch()
    val rang = key("med@2030-01-01T18:00")
    scheduler.delivered += rang

    preferences.setFollowed("caregiver", "patient", NotificationCategory.MEDICATIONS, false)
    runCurrent()

    assertFalse(rang in scheduler.cancelled)
    assertEquals(listOf(key("med@2030-01-02T18:00")), scheduler.cancelled)
    assertTrue(plans.read("caregiver").isEmpty())
  }

  @Test
  fun theSameMedicationOfTwoPatients_neverCollides() = runTest {
    signIn()
    for (patient in listOf("first", "second")) {
      follow(patient)
      save(medication(times = listOf("18:00"), days = 1), patient = patient)
    }
    watch()

    assertEquals(
        setOf(key("med@2030-01-01T18:00", "first"), key("med@2030-01-01T18:00", "second")),
        scheduler.reminders.keys,
    )
  }

  @Test
  fun prescriptionsThatCantBeReadNow_keepTheirReminders_andTheFailureIsReported() = runTest {
    signIn()
    follow()
    save(medication(times = listOf("18:00"), days = 1))
    watch()
    assertEquals(1, scheduler.reminders.size)

    medications.failRunningReads(IllegalStateException("Fictional read failure"))
    runCurrent()

    assertEquals(MedicationReminderSync.FAILED, states.last())
    assertEquals(1, scheduler.reminders.size)
    assertTrue(scheduler.cancelled.isEmpty())
  }

  @Test
  fun removingTheCaregiver_orNoLongerSharingPrescriptions_cancelsOnlyThatPatientsReminders() =
      runTest {
        signIn()
        val cases =
            listOf<Pair<String, () -> Unit>>(
                "removed from the circle" to { members.setMembers("first", emptyList()) },
                "Prescriptions no longer shared" to
                    {
                      members.setMembers(
                          "first",
                          listOf(
                              CareCircleMember(
                                  "caregiver",
                                  "Sam",
                                  permissions = setOf(CarePermission.PLANNING),
                              )
                          ),
                      )
                    },
                "no longer in the joined circles" to
                    {
                      circles.setJoinedCircles(
                          "caregiver",
                          circles.joinedCircles("caregiver").filter { it.patientUid != "first" },
                      )
                    },
            )
        for ((change, apply) in cases) {
          circles.setJoinedCircles("caregiver", emptyList())
          for (patient in listOf("first", "second")) {
            follow(patient)
            save(medication(times = listOf("18:00"), days = 1), patient = patient)
          }
          val job = backgroundScope.launch { coordinator().observe().collect { states += it } }
          runCurrent()
          assertEquals(change, 2, scheduler.reminders.size)

          apply()
          runCurrent()

          assertEquals(
              change,
              setOf(key("med@2030-01-01T18:00", "second")),
              scheduler.reminders.keys,
          )
          assertTrue(change, plans.read("caregiver").keys.none { it.startsWith("first/") })
          job.cancel()
          runCurrent()
          plans.write("caregiver", emptyMap())
          scheduler.reminders.clear()
        }
      }

  @Test
  fun sharingAgain_schedulesTheRemindersOnce() = runTest {
    signIn()
    follow(permissions = setOf(CarePermission.PLANNING))
    save(medication(times = listOf("18:00"), days = 1))
    watch()
    assertTrue(scheduler.scheduled.isEmpty())

    follow()
    runCurrent()
    follow()
    runCurrent()

    assertEquals(1, scheduler.scheduled.size)
    assertEquals(1, scheduler.reminders.size)
  }

  @Test
  fun accessNotKnownYet_orACircleListFromTheCache_keepsTheReminders() = runTest {
    signIn()
    follow()
    save(medication(times = listOf("18:00"), days = 1))
    watch()
    assertEquals(1, scheduler.reminders.size)

    // The server hasn't confirmed the membership yet
    members.unconfirmedMembers = setOf("patient" to "caregiver")
    runCurrent()
    assertEquals(1, scheduler.reminders.size)
    members.unconfirmedMembers = emptySet()
    runCurrent()

    // Offline, the cache may not list a circle joined on another phone
    circles.joinedCirclesFromCache = true
    circles.setJoinedCircles("caregiver", emptyList())
    runCurrent()
    assertEquals(1, scheduler.reminders.size)
    assertTrue(scheduler.cancelled.isEmpty())

    // Once the server says the patient is gone, their reminders are
    circles.joinedCirclesFromCache = false
    runCurrent()
    assertTrue(scheduler.reminders.isEmpty())
  }

  @Test
  fun theSameListFromTheServer_afterTheCache_readsEachPatientOnce() = runTest {
    var reads = 0
    val counted =
        object : MedicationRepository by medications {
          override fun observeMedications(uid: String) =
              medications.observeMedications(uid).onStart { reads++ }
        }
    signIn()
    follow()
    save(medication(times = listOf("18:00"), days = 1))
    circles.joinedCirclesFromCache = true
    backgroundScope.launch { coordinator(medicines = counted).observe().collect { states += it } }
    runCurrent()
    assertEquals(1, reads)

    circles.joinedCirclesFromCache = false
    runCurrent()
    assertEquals(1, reads)
    assertEquals(1, scheduler.reminders.size)
    assertTrue(scheduler.cancelled.isEmpty())
  }

  @Test
  fun blockedAlarms_areReported_andTriedAgainNextTime() = runTest {
    signIn()
    follow()
    scheduler.result = ReminderScheduleResult.EXACT_ALARMS_BLOCKED
    save(medication(times = listOf("18:00"), days = 1))
    watch()
    assertEquals(MedicationReminderSync.BLOCKED, states.last())
    assertTrue(plans.read("caregiver").isEmpty())

    scheduler.result = ReminderScheduleResult.SCHEDULED
    save(medication(times = listOf("18:00"), days = 1, dosage = "2 tablets"))
    assertEquals(MedicationReminderSync.SYNCHRONIZED, states.last())
    assertEquals(1, scheduler.reminders.size)
  }

  @Test
  fun repairing_schedulesAgainTheSavedReminders_onlyOnTheFirstSnapshot() = runTest {
    signIn()
    follow()
    save(medication(times = listOf("18:00"), days = 1))
    watch()
    assertEquals(1, scheduler.scheduled.size)

    watch(repair = true)
    assertEquals(2, scheduler.scheduled.size)
    save(medication(times = listOf("18:00"), days = 1))
    assertEquals(2, scheduler.scheduled.size)
  }

  @Test
  fun aPatientAccount_orNoAccount_schedulesNothing() = runTest {
    follow()
    save(medication())
    watch()
    assertEquals(MedicationReminderSync.IDLE, states.last())

    signIn("caregiver", Role.PATIENT)
    runCurrent()
    assertEquals(MedicationReminderSync.IDLE, states.last())
    assertTrue(scheduler.scheduled.isEmpty())
  }

  @Test
  fun aLateSnapshot_forAnotherAccountThanTheSignedInOne_schedulesNothing() = runTest {
    signIn()
    follow()
    save(medication())
    val stale =
        object : AuthRepository by auth {
          override val currentUser = AuthUser("someone-else")

          override fun observeCurrentUser() = flowOf(AuthUser("caregiver"))
        }
    backgroundScope.launch { coordinator(stale).observe().collect { states += it } }
    runCurrent()

    assertEquals(MedicationReminderSync.IDLE, states.last())
    assertTrue(scheduler.scheduled.isEmpty())
  }

  @Test
  fun aFailedReadOfTheChoices_reportsAFailure_andSchedulesNothing() = runTest {
    signIn()
    follow()
    save(medication())
    preferences.readFailure = IllegalStateException("Fictional read failure")
    watch()

    assertEquals(MedicationReminderSync.FAILED, states.last())
    assertTrue(scheduler.scheduled.isEmpty())
  }

  @Test
  fun theProvider_buildsTheCoordinatorOnce_andKeepsOneATestInjected() {
    try {
      CaregiverMedicationRemindersProvider.coordinator
      fail("not installed")
    } catch (_: IllegalStateException) {}
    ReminderSchedulerProvider.install(context)
    CaregiverMedicationRemindersProvider.install(context)
    val installed = CaregiverMedicationRemindersProvider.coordinator
    CaregiverMedicationRemindersProvider.install(context)
    assertSame(installed, CaregiverMedicationRemindersProvider.coordinator)

    val injected = coordinator()
    CaregiverMedicationRemindersProvider.coordinator = injected
    CaregiverMedicationRemindersProvider.install(context)
    assertSame(injected, CaregiverMedicationRemindersProvider.coordinator)
  }
}
