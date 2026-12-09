// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.reminder

import com.github.se.oncompanion.model.appointment.*
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.event.*
import com.github.se.oncompanion.model.medication.*
import com.github.se.oncompanion.model.reminder.*
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.model.user.*
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import java.time.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Cached restoration uses the live timing rules without replaying delivered reminders. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RestoreRemindersTest {
  private val auth = FakeAuthRepository { AuthUser(it) }
  private val profiles = FakeUserProfileRepository()
  private val appointments = FakeAppointmentRepository()
  private val medications = FakeMedicationRepository()
  private val scheduler = FakeReminderScheduler()
  private val preferences = FakeNotificationPreferencesRepository()
  private val visits = FakeAppointmentReminderPlans()
  private val tablets = FakeMedicationReminderPlans()
  private val noon = Instant.parse("2030-01-01T12:00:00Z")
  // The daily renewal runs on later days, so the tests can move the clock forward
  private val clock =
      object : Clock() {
        var now = noon

        override fun instant() = now

        override fun getZone(): ZoneId = ZoneOffset.UTC

        override fun withZone(zone: ZoneId) = this
      }
  private val appointmentCoordinator =
      ReconcileAppointmentReminders(
          AppointmentReminderText { appointment, _ ->
            ReminderText(appointment.title, "Fictional date")
          },
          appointments,
          auth,
          profiles,
          scheduler,
          visits,
          clock,
          preferences = preferences,
      )
  private val medicationCoordinator =
      ReconcileMedicationReminders(
          medications,
          auth,
          scheduler,
          tablets,
          clock,
          ZoneOffset.UTC,
          preferences,
      )

  private fun restore(
      repo: AppointmentRepository = appointments,
      meds: MedicationRepository = medications,
      settings: NotificationPreferencesRepository = preferences,
      caregiver: ReminderRestorer? = null,
  ) =
      RestoreReminders(
          repo,
          meds,
          object : UserProfileRepository by profiles {
            override suspend fun getCachedProfile(uid: String) = profiles.getProfile(uid)
          },
          auth,
          appointmentCoordinator,
          medicationCoordinator,
          FakeEventRepository(emptyList()),
          FakeEventRegistrationRepository(),
          settings,
          ReconcileEventReminders(
              EventReminderText { ReminderText(it.title, it.place) },
              auth,
              scheduler,
              FakeAppointmentReminderPlans(),
              clock,
          ),
          caregiverReminders = caregiver,
      )

  @Before
  fun before() = runTest {
    SessionAccess.reopen()
    auth.signInWithGoogle("patient")
    profiles.seed(UserProfile("patient", Role.PATIENT, "Alex"))
    appointments.seed(
        "patient",
        Appointment("visit", "Fictional visit", noon.plusSeconds(7200), AppointmentType.OTHER),
    )
    medications.seed(
        "patient",
        Prescription(
            "rx",
            prescribedOn = LocalDate.of(2030, 1, 1),
            medications =
                listOf(
                    Medication(
                        "med",
                        "rx",
                        "Fictional tablet",
                        startDate = LocalDate.of(2030, 1, 1),
                        durationDays = 1,
                        reminderTimes = listOf(LocalTime.of(9, 0), LocalTime.of(18, 0)),
                    )
                ),
        ),
    )
  }

  @After
  fun after() {
    SessionAccess.reopen()
  }

  @Test
  fun caregiverProfileUsesCaregiverRecoveryWithoutPatientScheduling() = runTest {
    profiles.seed(UserProfile("patient", Role.CAREGIVER, "Sam"))
    var calls = 0
    val caregiver =
        object : ReminderRestorer {
          override suspend fun restore(): ReminderRestoration {
            calls++
            return ReminderRestoration.BLOCKED
          }
        }
    assertEquals(ReminderRestoration.BLOCKED, restore(caregiver = caregiver)())
    assertEquals(1, calls)
    assertTrue(scheduler.scheduled.isEmpty())
  }

  @Test
  fun rebootRebuildsBothKinds_despiteOldReceipts_andKeepsStableIdentities() = runTest {
    val boundary: ReminderRestorer = restore()
    assertEquals(ReminderRestoration.COMPLETE, boundary.restore())
    val expected = scheduler.reminders.toMap()
    assertEquals(2, expected.size)
    scheduler.reminders.clear()
    assertEquals(ReminderRestoration.COMPLETE, restore()())
    assertEquals(expected, scheduler.reminders)
    assertTrue(scheduler.reminders.values.all { it.at > noon })
    restore()()
    assertEquals(2, scheduler.reminders.size)
  }

  @Test
  fun dailyRenewal_ringsForTheWholePrescription_withoutOpeningTheApp_catchingUpOrDuplicating() =
      runTest {
        val start = LocalDate.of(2030, 1, 1)
        val times = listOf(LocalTime.of(9, 0), LocalTime.of(18, 0))
        medications.seed(
            "patient",
            Prescription(
                "rx",
                prescribedOn = start,
                medications =
                    listOf(
                        Medication(
                            "med",
                            "rx",
                            "Fictional tablet",
                            startDate = start,
                            durationDays = 7,
                            reminderTimes = times,
                        )
                    ),
            ),
        )
        val firstTimes = mutableMapOf<ReminderKey, Instant>()
        // One renewal a day, from the day the prescription starts to past its end
        for (day in 0L..8L) {
          clock.now = noon.plus(Duration.ofDays(day))
          val before = scheduler.scheduled.size
          assertEquals(ReminderRestoration.COMPLETE, restore()())
          val renewed =
              scheduler.scheduled.drop(before).filter {
                it.key.feature == ReconcileMedicationReminders.FEATURE
              }
          assertTrue(renewed.all { it.at > clock.now })
          // A reminder scheduled again keeps its time, so the phone keeps one alarm for it
          renewed.forEach { assertEquals(firstTimes.getOrPut(it.key) { it.at }, it.at) }
        }
        val expected =
            (0L until 7L)
                .flatMap { day ->
                  times.map { start.plusDays(day).atTime(it).toInstant(ZoneOffset.UTC) }
                }
                .filter { it > noon }
        assertEquals(expected, firstTimes.values.sorted())
      }

  @Test
  fun cancelledAlarmsAndClearedReceipts_areRebuiltAfterSameAccountSignsInAgain() = runTest {
    restore()()
    val expected = scheduler.reminders.toMap()
    expected.keys.forEach(scheduler::cancel)
    visits.write("patient", emptyMap())
    tablets.write("patient", emptyMap())
    auth.signOut()
    assertEquals(ReminderRestoration.IDLE, restore()())
    auth.signInWithGoogle("patient")
    restore()()
    assertEquals(expected, scheduler.reminders)
  }

  @Test
  fun noProfileCaregiverOrOtherAccount_cannotRestorePatientsAlarms() = runTest {
    for (uid in listOf("unknown", "caregiver", "other")) {
      profiles.seed(UserProfile("caregiver", Role.CAREGIVER, "Sam"))
      profiles.seed(UserProfile("other", Role.PATIENT, "Other"))
      auth.signInWithGoogle(uid)
      restore()()
      assertTrue(scheduler.scheduled.isEmpty())
    }
  }

  @Test
  fun failedCachedRead_isNotDeletion_andDoesNotPreventTheOtherKind() = runTest {
    restore()()
    val broken =
        object : AppointmentRepository by appointments {
          override suspend fun getCachedAppointments(uid: String): List<Appointment> =
              error("Cache failed")
        }
    val count = scheduler.scheduled.size
    assertEquals(ReminderRestoration.RETRY, restore(broken)())
    assertTrue(scheduler.cancelled.isEmpty())
    assertEquals(count + 1, scheduler.scheduled.size)
    val brokenMeds =
        object : MedicationRepository by medications {
          override suspend fun getCachedMedications(uid: String): List<Medication> =
              error("Cache failed")
        }
    assertEquals(ReminderRestoration.RETRY, restore(meds = brokenMeds)())
  }

  @Test
  fun closedSessionAndProfileFailure_leaveTheExistingAlarmsUntouched() = runTest {
    restore()()
    val previous = scheduler.reminders.toMap()
    profiles.getProfileError = IllegalStateException("Profile unavailable")
    assertEquals(ReminderRestoration.RETRY, restore()())
    profiles.getProfileError = null
    SessionAccess.block()
    assertEquals(ReminderRestoration.RETRY, restore()())
    assertEquals(previous, scheduler.reminders)
  }

  @Test
  fun staleAccountAfterCacheRead_andBlockedPermissions_cannotProduceAnAlarm() = runTest {
    val changing =
        object : AppointmentRepository by appointments {
          override suspend fun getCachedAppointments(uid: String): List<Appointment> {
            val entries = appointments.getCachedAppointments(uid)
            auth.signInWithGoogle("other")
            return entries
          }
        }
    assertEquals(ReminderRestoration.IDLE, restore(changing)())
    assertTrue(scheduler.scheduled.isEmpty())
    auth.signInWithGoogle("patient")
    for (result in
        listOf(
            ReminderScheduleResult.EXACT_ALARMS_BLOCKED,
            ReminderScheduleResult.NOTIFICATIONS_BLOCKED,
        )) {
      scheduler.result = result
      assertEquals(ReminderRestoration.BLOCKED, restore()())
      assertTrue(scheduler.reminders.isEmpty())
    }
    scheduler.result = ReminderScheduleResult.SCHEDULED
    assertEquals(ReminderRestoration.COMPLETE, restore()())
    assertEquals(2, scheduler.reminders.size)
  }

  @Test
  fun incompleteCachePreservesBothKinds_andDeliveredAppointmentDoesNotReplay() = runTest {
    appointments.seed(
        "patient",
        Appointment("visit", "Fictional visit", noon.plusSeconds(120), AppointmentType.OTHER),
    )
    assertEquals(ReminderRestoration.COMPLETE, restore()())
    val key = ReminderKey("patient", "appointment", "visit")
    scheduler.delivered += key
    scheduler.reminders.remove(key)
    val previousVisits = visits.read("patient")
    val previousTablets = tablets.read("patient")
    val count = scheduler.scheduled.count { it.key == key }
    val emptyAppointments =
        object : AppointmentRepository by appointments {
          override suspend fun getCachedAppointments(uid: String) = emptyList<Appointment>()
        }
    val emptyMedications =
        object : MedicationRepository by medications {
          override suspend fun getCachedMedications(uid: String) = emptyList<Medication>()
        }
    assertEquals(ReminderRestoration.COMPLETE, restore(emptyAppointments, emptyMedications)())
    assertEquals(previousVisits, visits.read("patient"))
    assertEquals(previousTablets, tablets.read("patient"))
    assertTrue(scheduler.cancelled.isEmpty())
    assertTrue(scheduler.wasDelivered(key))
    assertEquals(ReminderRestoration.COMPLETE, restore()())
    assertEquals(count, scheduler.scheduled.count { it.key == key })
  }

  @Test
  fun cachedExplicitlyDisabledChoicesStillCancel_andLiveRemovalStillCleansMissingEntries() =
      runTest {
        restore()()
        val appointment = appointments.appointments("patient").single()
        val medication = medications.getCachedMedications("patient").single()
        appointmentCoordinator.restore(
            "patient",
            listOf(appointment.copy(reminder = AppointmentReminder.NONE)),
        )
        medicationCoordinator.restore(
            "patient",
            listOf(medication.copy(reminderTimes = emptyList())),
        )
        assertTrue(scheduler.reminders.isEmpty())
        assertTrue(visits.read("patient").isEmpty())
        assertTrue(tablets.read("patient").isEmpty())
        restore()()
        appointments.deleteAppointment("patient", "visit")
        medications.deletePrescription("patient", "rx")
        assertEquals(AppointmentReminderSync.SYNCHRONIZED, appointmentCoordinator.observe().first())
        assertEquals(MedicationReminderSync.SYNCHRONIZED, medicationCoordinator.observe().first())
        assertTrue(scheduler.reminders.isEmpty())
      }

  @Test
  fun transientFailureTakesPriorityOverBlocked_andNeitherKindPreventsTheOtherAttempt() = runTest {
    scheduler.result = ReminderScheduleResult.EXACT_ALARMS_BLOCKED
    val broken =
        object : AppointmentRepository by appointments {
          override suspend fun getCachedAppointments(uid: String): List<Appointment> =
              error("Cache unavailable")
        }
    assertEquals(ReminderRestoration.RETRY, restore(broken)())
    assertTrue(scheduler.scheduled.any { it.key.feature == "medication" })
    scheduler.scheduled.clear()
    val brokenMeds =
        object : MedicationRepository by medications {
          override suspend fun getCachedMedications(uid: String): List<Medication> =
              error("Cache unavailable")
        }
    assertEquals(ReminderRestoration.RETRY, restore(meds = brokenMeds)())
    assertTrue(scheduler.scheduled.any { it.key.feature == "appointment" })
  }

  @Test
  fun disabledCachedCategoriesCancelWithoutReadingTheirData_andCanBeEnabledAgain() = runTest {
    val unreadableAppointments =
        object : AppointmentRepository by appointments {
          override suspend fun getCachedAppointments(uid: String): List<Appointment> =
              error("Disabled data must not be read")
        }
    val unreadableMedications =
        object : MedicationRepository by medications {
          override suspend fun getCachedMedications(uid: String): List<Medication> =
              error("Disabled data must not be read")
        }
    for ((category, feature) in
        listOf(
            NotificationCategory.APPOINTMENTS to "appointment",
            NotificationCategory.MEDICATIONS to "medication",
        )) {
      assertEquals(ReminderRestoration.COMPLETE, restore()())
      preferences.set("patient", category, false)
      val result =
          if (feature == "appointment") restore(repo = unreadableAppointments)()
          else restore(meds = unreadableMedications)()
      assertEquals(ReminderRestoration.COMPLETE, result)
      assertFalse(scheduler.reminders.keys.any { it.feature == feature })
      assertTrue(scheduler.reminders.keys.any { it.feature != feature })
      preferences.set("patient", category, true)
      assertEquals(ReminderRestoration.COMPLETE, restore()())
      assertEquals(2, scheduler.reminders.size)
    }
  }

  @Test
  fun unavailableCachedPreferencesDoNotEnableReminders_andPausedAppointmentNeverCatchesUp() =
      runTest {
        val unavailable =
            object : NotificationPreferencesRepository by preferences {
              override suspend fun getCached(uid: String): NotificationPreferences =
                  error("Cache unavailable")
            }
        assertEquals(ReminderRestoration.RETRY, restore(settings = unavailable)())
        assertTrue(scheduler.scheduled.isEmpty())
        appointments.seed(
            "patient",
            Appointment("visit", "Fictional visit", noon.plusSeconds(120), AppointmentType.OTHER),
        )
        restore()()
        val count = scheduler.scheduled.count { it.key.feature == "appointment" }
        preferences.set("patient", NotificationCategory.APPOINTMENTS, false)
        restore()()
        preferences.set("patient", NotificationCategory.APPOINTMENTS, true)
        assertEquals(ReminderRestoration.COMPLETE, restore()())
        assertEquals(count, scheduler.scheduled.count { it.key.feature == "appointment" })
      }

  @Test
  fun cancellationAlwaysPropagates_andAlreadyDeliveredAppointmentIsNotReplayed() = runTest {
    val cancelledAppointments =
        object : AppointmentRepository by appointments {
          override suspend fun getCachedAppointments(uid: String): List<Appointment> =
              throw CancellationException()
        }
    val cancelledMedications =
        object : MedicationRepository by medications {
          override suspend fun getCachedMedications(uid: String): List<Medication> =
              throw CancellationException()
        }
    for (boundary in
        listOf(restore(repo = cancelledAppointments), restore(meds = cancelledMedications))) {
      try {
        boundary.restore()
        fail("Cancellation must propagate rather than report completion or retry")
      } catch (_: CancellationException) {}
    }
    appointments.seed(
        "patient",
        Appointment("visit", "Fictional visit", noon.plusSeconds(120), AppointmentType.OTHER),
    )
    restore()()
    val key = ReminderKey("patient", "appointment", "visit")
    scheduler.delivered += key
    scheduler.reminders.clear()
    val count = scheduler.scheduled.count { it.key == key }
    restore()()
    assertEquals(count, scheduler.scheduled.count { it.key == key })
  }
}
