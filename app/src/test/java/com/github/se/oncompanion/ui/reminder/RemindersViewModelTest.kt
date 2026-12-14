// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.reminder

import android.content.Intent
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import com.github.se.oncompanion.domain.auth.SignOut
import com.github.se.oncompanion.domain.reminder.AppointmentReminderSync
import com.github.se.oncompanion.domain.reminder.CaregiverAppointmentReminderAccess
import com.github.se.oncompanion.domain.reminder.CaregiverEventReminderAccess
import com.github.se.oncompanion.domain.reminder.CaregiverMedicationReminderAccess
import com.github.se.oncompanion.domain.reminder.EventReminderSync
import com.github.se.oncompanion.domain.reminder.MedicationReminderSync
import com.github.se.oncompanion.domain.reminder.ReconcileAppointmentReminders
import com.github.se.oncompanion.domain.reminder.ReconcileCaregiverAppointmentReminders
import com.github.se.oncompanion.domain.reminder.ReconcileCaregiverEventReminders
import com.github.se.oncompanion.domain.reminder.ReconcileCaregiverMedicationReminders
import com.github.se.oncompanion.domain.reminder.ReconcileEventReminders
import com.github.se.oncompanion.domain.reminder.ReconcileMedicationReminders
import com.github.se.oncompanion.model.appointment.*
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CareCircleMember
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.FakeCareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.FakeCareCircleRepository
import com.github.se.oncompanion.model.carecircle.JoinedCareCircle
import com.github.se.oncompanion.model.event.FakeEventRegistrationRepository
import com.github.se.oncompanion.model.event.FakeEventRepository
import com.github.se.oncompanion.model.medication.FakeMedicationRepository
import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.reminder.*
import com.github.se.oncompanion.model.reminder.FakeReminderCleanup
import com.github.se.oncompanion.model.session.*
import com.github.se.oncompanion.model.user.*
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import java.time.*
import java.time.Duration
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Integration policy: cached appointments, settings retry and account-bound one-shot taps. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class RemindersViewModelTest {
  private val dispatcher = StandardTestDispatcher()
  private val auth = FakeAuthRepository { AuthUser(it) }
  private val profiles = FakeUserProfileRepository()
  private val appointments = FakeAppointmentRepository()
  private val alarms = FakeReminderScheduler()
  private val receipts = FakeAppointmentReminderPlans()
  private val medications = FakeMedicationRepository()
  private val medicationPlans = FakeMedicationReminderPlans()
  private val events = FakeEventRepository(emptyList())
  private val registrations = FakeEventRegistrationRepository()
  private val eventPreferences = FakeNotificationPreferencesRepository()
  private val preferences = FakeNotificationPreferencesRepository()
  private val circles = FakeCareCircleInviteRepository()
  private val members = FakeCareCircleRepository()
  private val store = ViewModelStore()
  private val now = Instant.parse("2030-01-01T12:00:00Z")
  private val key = ReminderKey("patient", "appointment", "visit")
  private var tick = now
  private val clock =
      object : Clock() {
        override fun getZone() = ZoneOffset.UTC

        override fun withZone(zone: ZoneId) = this

        override fun instant() = tick
      }
  private val signOutScope = CoroutineScope(SupervisorJob() + dispatcher)
  // Stands for ReminderRecovery.renewals: a daily job started while the app is open
  private val renewals = MutableStateFlow(0L)
  private val local = FakeLocalSessionRepository()
  private lateinit var signOut: SignOut

  @Before
  fun before() =
      runTest(dispatcher) {
        Dispatchers.setMain(dispatcher)
        SessionAccess.reopen()
        profiles.seed(UserProfile("patient", Role.PATIENT, "Alex"))
        auth.signInWithGoogle("patient")
        signOut = SignOut(auth, local, signOutScope, reminders = FakeReminderCleanup())
        signOut.initialize(FakeCleanupJournal())
      }

  @After
  fun after() {
    store.clear()
    signOutScope.cancel()
    Dispatchers.resetMain()
    SessionAccess.reopen()
  }

  private fun model(
      saved: SavedStateHandle = SavedStateHandle(),
      account: AuthRepository = auth,
  ): RemindersViewModel {
    val text = AppointmentReminderText { appointment, _ ->
      ReminderText(appointment.title, "Fictional date")
    }
    val coordinator =
        ReconcileAppointmentReminders(
            text,
            appointments,
            account,
            profiles,
            alarms,
            receipts,
            clock,
            preferences = preferences,
        )
    val medicationReminders =
        ReconcileMedicationReminders(
            medications,
            account,
            alarms,
            medicationPlans,
            clock,
            ZoneOffset.UTC,
            preferences,
        )
    val eventReminders =
        ReconcileEventReminders(
            EventReminderText { ReminderText(it.title, "Date") },
            account,
            alarms,
            FakeAppointmentReminderPlans(),
            clock,
            events = events,
            registrations = registrations,
            preferences = eventPreferences,
            profiles = profiles,
        )
    val caregiverMedicationReminders =
        ReconcileCaregiverMedicationReminders(
            CaregiverMedicationReminderText { name, medication ->
              ReminderText("$name · ${medication.name}", "")
            },
            alarms,
            FakeMedicationReminderPlans(),
            account,
            profiles,
            circles,
            medications,
            preferences,
            members,
            clock,
            ZoneOffset.UTC,
        )
    return RemindersViewModel(
            saved,
            coordinator,
            account,
            profiles,
            signOut,
            medicationReminders,
            eventReminders,
            caregiverMedicationReminders,
            ReconcileCaregiverAppointmentReminders(
                AndroidCaregiverAppointmentReminderText(
                    androidx.test.core.app.ApplicationProvider.getApplicationContext()
                ),
                alarms,
                FakeAppointmentReminderPlans(),
                account,
                profiles,
                circles,
                appointments,
                preferences,
                members,
                clock,
                ZoneOffset.UTC,
            ),
            CaregiverAppointmentReminderAccess(account, profiles, members, circles, preferences),
            renewals,
            ReconcileCaregiverEventReminders(
                CaregiverEventReminderText { name, event ->
                  ReminderText("$name · ${event.title}", "Date")
                },
                alarms,
                FakeAppointmentReminderPlans(),
                account,
                profiles,
                circles,
                events,
                registrations,
                preferences,
                members,
                clock,
                ZoneOffset.UTC,
            ),
            CaregiverEventReminderAccess(
                account,
                profiles,
                members,
                circles,
                preferences,
                registrations,
                events,
                clock,
            ),
            CaregiverMedicationReminderAccess(account, profiles, members, circles, preferences),
        )
        .also { store.put("reminders", it) }
  }

  @Test
  fun caregiverEventsActivateRepairAndStopAtSignOut() =
      runTest(dispatcher) {
        profiles.seed(UserProfile("caregiver", Role.CAREGIVER, "Sam"))
        circles.setJoinedCircles("caregiver", listOf(JoinedCareCircle("patient", "Alex")))
        preferences.join("caregiver", "patient")
        members.setMembers(
            "patient",
            listOf(
                CareCircleMember("caregiver", "Sam", permissions = setOf(CarePermission.EVENTS))
            ),
        )
        auth.signInWithGoogle("caregiver")
        events.seed(
            com.github.se.oncompanion.model.event.Event(
                "yoga",
                "Yoga",
                "Hall",
                LocalDateTime.ofInstant(now.plusSeconds(7200), ZoneOffset.UTC),
                summary = "",
                description = "",
            )
        )
        registrations.confirm("patient", "yoga")
        val vm = model()
        runCurrent()
        val key = ReminderKey("caregiver", "caregiver-event", "patient/yoga")
        assertEquals(now.plusSeconds(3600), alarms.reminders.getValue(key).at)
        assertEquals(EventReminderSync.SYNCHRONIZED, vm.uiState.value.caregiverEventSync)
        alarms.reminders.clear()
        vm.refresh()
        runCurrent()
        assertNotNull(alarms.reminders[key])
        local.synchronizeAction = { awaitCancellation() }
        val count = alarms.scheduled.size
        signOut.begin {}
        runCurrent()
        events.seed(
            com.github.se.oncompanion.model.event.Event(
                "yoga",
                "Changed",
                "Hall",
                LocalDateTime.ofInstant(now.plusSeconds(8000), ZoneOffset.UTC),
                summary = "",
                description = "",
            )
        )
        runCurrent()
        assertEquals(count, alarms.scheduled.size)
      }

  @Test
  fun caregiverEventTapSurvivesSignInAndRestorationButTracksRegistrationAndAccount() =
      runTest(dispatcher) {
        auth.signOut()
        val saved = SavedStateHandle()
        var vm = model(saved)
        val wanted = ReminderTarget(ReminderTarget.Kind.CAREGIVER_EVENT, "patient/yoga")
        vm.open("caregiver", wanted)
        runCurrent()
        assertNull(vm.uiState.value.target)
        val restored =
            SavedStateHandle(
                mapOf("reminder_request" to saved.get<List<String>>("reminder_request"))
            )
        store.clear()
        vm = model(restored)
        profiles.seed(UserProfile("caregiver", Role.CAREGIVER, "Sam"))
        circles.setJoinedCircles("caregiver", listOf(JoinedCareCircle("patient", "Alex")))
        members.setMembers(
            "patient",
            listOf(
                CareCircleMember("caregiver", "Sam", permissions = setOf(CarePermission.EVENTS))
            ),
        )
        registrations.confirm("patient", "yoga")
        auth.signInWithGoogle("caregiver")
        runCurrent()
        assertEquals(wanted.copy(patientFirstName = "Alex"), vm.uiState.value.target)
        registrations.remove("patient", "yoga")
        runCurrent()
        assertNull(vm.uiState.value.target)
        registrations.confirm("patient", "yoga")
        runCurrent()
        assertTrue(vm.consume())
        assertFalse(vm.consume())
        vm.open("caregiver", wanted)
        runCurrent()
        auth.signInWithGoogle("other")
        runCurrent()
        assertNull(vm.uiState.value.target)
        assertNull(restored.get<List<String>>("reminder_request"))
      }

  @Test
  fun caregiverPrescriptionTap_survivesRecreationWhileSignedOut_andOpensOnlyWhileShared() =
      runTest(dispatcher) {
        auth.signOut()
        val wanted = ReminderTarget(ReminderTarget.Kind.CAREGIVER_PRESCRIPTION, "patient/rx")
        val first = SavedStateHandle()
        model(first).open("caregiver", wanted)
        runCurrent()
        val request = first.get<List<String>>("reminder_request")
        fun recreated() = SavedStateHandle(mapOf("reminder_request" to request))

        // Recreated, then another account signs in: the request is dropped
        val dropped = recreated()
        val other = model(dropped)
        auth.signInWithGoogle("other")
        runCurrent()
        assertNull(other.uiState.value.target)
        assertNull(dropped.get<List<String>>("reminder_request"))
        auth.signOut()

        // Recreated, then the caregiver signs in: it opens once
        val saved = recreated()
        val vm = model(saved)
        runCurrent()
        assertNull(vm.uiState.value.target)
        profiles.seed(UserProfile("caregiver", Role.CAREGIVER, "Sam"))
        circles.setJoinedCircles("caregiver", listOf(JoinedCareCircle("patient", "Alex")))
        val sharing = { permissions: Set<CarePermission> ->
          members.setMembers(
              "patient",
              listOf(CareCircleMember("caregiver", "Sam", permissions = permissions)),
          )
        }
        sharing(setOf(CarePermission.PRESCRIPTIONS))
        auth.signInWithGoogle("caregiver")
        runCurrent()
        assertEquals(wanted.copy(patientFirstName = "Alex"), vm.uiState.value.target)

        // No longer shared, or removed from the circle: no patient data
        for (permissions in listOf(setOf(CarePermission.PLANNING), null)) {
          if (permissions == null) members.setMembers("patient", emptyList())
          else sharing(permissions)
          runCurrent()
          assertNull(vm.uiState.value.target)
        }
        sharing(setOf(CarePermission.PRESCRIPTIONS))
        runCurrent()
        assertTrue(vm.consume())
        assertFalse(vm.consume())

        // Another account drops the request
        vm.open("caregiver", wanted)
        auth.signInWithGoogle("other")
        runCurrent()
        assertNull(vm.uiState.value.target)
        assertNull(saved.get<List<String>>("reminder_request"))
      }

  @Test
  fun caregiverEventIntentRejectsAmbiguousIdentitiesAndSummaryActions() {
    for (id in listOf("", "patient", "patient/", "/event", "patient/event/extra")) {
      val uri =
          "oncompanion-reminder://local/caregiver/caregiver-event/" + android.net.Uri.encode(id)
      assertNull(Intent(Intent.ACTION_VIEW, uri.toUri()).reminderTarget())
    }
    val key = ReminderKey("caregiver", "caregiver-event", "patient/yoga")
    assertEquals(
        "caregiver" to ReminderTarget(ReminderTarget.Kind.CAREGIVER_EVENT, "patient/yoga"),
        Intent(Intent.ACTION_VIEW, key.uri()).reminderTarget(),
    )
    assertNull(
        Intent(
                Intent.ACTION_VIEW,
                key.uri().buildUpon().appendQueryParameter("open", "symptoms-summary").build(),
            )
            .reminderTarget()
    )
  }

  @Test
  fun eventRequest_waitsForSignIn_survivesRestoration_andRejectsAnotherAccount() =
      runTest(dispatcher) {
        auth.signOut()
        val saved = SavedStateHandle()
        val target = ReminderTarget(ReminderTarget.Kind.EVENT, "yoga")
        var vm = model(saved)
        vm.open("patient", target)
        runCurrent()
        assertNull(vm.uiState.value.target)
        val restored =
            SavedStateHandle(
                mapOf("reminder_request" to saved.get<List<String>>("reminder_request"))
            )
        store.clear()
        vm = model(restored)
        auth.signInWithGoogle("patient")
        runCurrent()
        assertEquals(target, vm.uiState.value.target)
        assertTrue(vm.consume())
        assertFalse(vm.consume())
        vm.open("patient", target)
        auth.signInWithGoogle("other")
        runCurrent()
        assertNull(vm.uiState.value.target)
        assertNull(restored.get<List<String>>("reminder_request"))
      }

  @Test
  fun failedEventsDoNotStopAppointmentAndMedicationCollectors() =
      runTest(dispatcher) {
        seed()
        eventPreferences.readFailure = IllegalStateException()
        val vm = model()
        runCurrent()
        assertEquals(
            EventReminderSync.FAILED,
            vm.uiState.value.eventSync,
        )
        assertEquals(
            AppointmentReminderSync.SYNCHRONIZED,
            vm.uiState.value.appointmentSync,
        )
        assertEquals(MedicationReminderSync.SYNCHRONIZED, vm.uiState.value.medicationSync)
        assertTrue(alarms.reminders.containsKey(key))
        eventPreferences.readFailure = null
        vm.refresh()
        runCurrent()
        assertEquals(
            EventReminderSync.SYNCHRONIZED,
            vm.uiState.value.eventSync,
        )
      }

  private fun appointment(id: String) = ReminderTarget(ReminderTarget.Kind.APPOINTMENT, id)

  private fun prescription(id: String) = ReminderTarget(ReminderTarget.Kind.PRESCRIPTION, id)

  private fun summary(id: String) = ReminderTarget(ReminderTarget.Kind.SYMPTOM_SUMMARY, id)

  private suspend fun seed() {
    appointments.seed(
        "patient",
        Appointment("visit", "Fictional visit", now.plusSeconds(7200), AppointmentType.OTHER),
    )
  }

  @Test
  fun settingsRetry_restoresLostAlarm_butNeverReplaysAConsumedImmediateReminder() =
      runTest(dispatcher) {
        seed()
        alarms.result = ReminderScheduleResult.EXACT_ALARMS_BLOCKED
        val vm = model()
        runCurrent()
        assertTrue(receipts.read("patient").isEmpty())
        alarms.result = ReminderScheduleResult.SCHEDULED
        vm.refresh()
        runCurrent()
        assertEquals(1, alarms.reminders.size)
        // Android removed an accepted exact alarm while access was off; its due time passes.
        alarms.reminders.clear()
        tick = now.plusSeconds(4000)
        vm.refresh()
        runCurrent()
        assertEquals(tick, alarms.reminders[key]?.at)
        alarms.delivered += key
        val count = alarms.scheduled.size
        repeat(3) {
          vm.refresh()
          runCurrent()
        }
        assertEquals(count, alarms.scheduled.size)
      }

  /** A fictional medication taken at 18:00 today, the only reminder still to come. */
  private fun seedMedication() {
    val today = LocalDate.of(2030, 1, 1)
    medications.seed(
        "patient",
        Prescription(
            "rx",
            prescribedOn = today,
            medications =
                listOf(
                    Medication(
                        "med",
                        "rx",
                        "Fictional tablet",
                        startDate = today,
                        durationDays = 1,
                        reminderTimes = listOf(LocalTime.of(18, 0)),
                    )
                ),
        ),
    )
  }

  private val medicationKey = ReminderKey("patient", "medication", "rx/med@2030-01-01T18:00")

  @Test
  fun medicationReminders_ring_andResumeRestoresTheAlarmsAndroidRemoved() =
      runTest(dispatcher) {
        seedMedication()
        val vm = model()
        runCurrent()
        assertEquals(MedicationReminderSync.SYNCHRONIZED, vm.uiState.value.medicationSync)
        assertEquals("Fictional tablet", alarms.reminders[medicationKey]?.title)
        // Android removed the alarm while the exact alarm access was off
        alarms.reminders.clear()
        vm.refresh()
        runCurrent()
        assertEquals(now.plusSeconds(6 * 3600), alarms.reminders[medicationKey]?.at)
      }

  @Test
  fun dailyRenewal_whileTheAppStaysInTheBackgroundForDays_schedulesTheNextDaysFromTheLiveData() =
      runTest(dispatcher) {
        val today = LocalDate.of(2030, 1, 1)
        medications.seed(
            "patient",
            Prescription(
                "rx",
                prescribedOn = today,
                medications =
                    listOf(
                        Medication(
                            "med",
                            "rx",
                            "Fictional tablet",
                            startDate = today,
                            durationDays = 10,
                            reminderTimes = listOf(LocalTime.of(18, 0)),
                        )
                    ),
            ),
        )
        model()
        runCurrent()
        fun at(day: Int) = ReminderKey("patient", "medication", "rx/med@2030-01-0${day}T18:00")
        assertTrue(at(3) in alarms.reminders)
        assertFalse(at(4) in alarms.reminders)

        // Four days later, the Activity was never destroyed nor resumed, and nothing changed
        tick = now.plus(Duration.ofDays(4))
        runCurrent()
        assertFalse(at(5) in alarms.reminders)
        renewals.value++
        runCurrent()

        assertEquals(tick.plusSeconds(6 * 3600), alarms.reminders[at(5)]?.at)
        assertTrue(at(7) in alarms.reminders)
      }

  @Test
  fun aCaregiver_isRemindedOfTheMedicationsOfThePatientTheyFollow() =
      runTest(dispatcher) {
        seedMedication()
        profiles.seed(UserProfile("caregiver", Role.CAREGIVER, "Sam"))
        circles.setJoinedCircles("caregiver", listOf(JoinedCareCircle("patient", "Alex")))
        members.setMembers(
            "patient",
            listOf(
                CareCircleMember(
                    "caregiver",
                    "Sam",
                    permissions = setOf(CarePermission.PRESCRIPTIONS),
                )
            ),
        )
        auth.signInWithGoogle("caregiver")
        val vm = model()
        runCurrent()

        assertEquals(MedicationReminderSync.SYNCHRONIZED, vm.uiState.value.caregiverMedicationSync)
        val key =
            ReminderKey("caregiver", "caregiver-medication", "patient/rx/med@2030-01-01T18:00")
        assertEquals("Alex · Fictional tablet", alarms.reminders[key]?.title)
      }

  @Test
  fun caregiverIntentRequiresBothPatientAndAppointmentIds() {
    for (item in listOf("visit", "/visit", "patient/", "patient/visit/extra")) {
      val intent =
          Intent(Intent.ACTION_VIEW, ReminderKey("caregiver", "caregiver-appointment", item).uri())
      assertNull(intent.reminderTarget())
    }
    val intent =
        Intent(
            Intent.ACTION_VIEW,
            ReminderKey("caregiver", "caregiver-appointment", "patient/visit").uri(),
        )
    assertEquals(
        "caregiver" to ReminderTarget(ReminderTarget.Kind.CAREGIVER_APPOINTMENT, "patient/visit"),
        intent.reminderTarget(),
    )
  }

  @Test
  fun caregiverAppointments_activateRepairAndStopDuringSignOut() =
      runTest(dispatcher) {
        profiles.seed(UserProfile("caregiver", Role.CAREGIVER, "Sam"))
        circles.setJoinedCircles("caregiver", listOf(JoinedCareCircle("patient", "Alex")))
        preferences.join("caregiver", "patient")
        members.setMembers(
            "patient",
            listOf(
                CareCircleMember("caregiver", "Sam", permissions = setOf(CarePermission.PLANNING))
            ),
        )
        auth.signInWithGoogle("caregiver")
        appointments.seed(
            "patient",
            Appointment("visit", "Consultation", now.plusSeconds(7200), AppointmentType.OTHER),
        )
        val vm = model()
        runCurrent()
        val key = ReminderKey("caregiver", "caregiver-appointment", "patient/visit")
        assertNotNull(alarms.reminders[key])
        assertEquals(
            AppointmentReminderSync.SYNCHRONIZED,
            vm.uiState.value.caregiverAppointmentSync,
        )
        alarms.reminders.clear()
        vm.refresh()
        runCurrent()
        assertNotNull(alarms.reminders[key])
        val count = alarms.scheduled.size
        appointments.seed(
            "patient",
            Appointment("visit", "Consultation", now.plusSeconds(7200), AppointmentType.OTHER),
        )
        runCurrent()
        assertEquals(count, alarms.scheduled.size)
        local.synchronizeAction = { awaitCancellation() }
        signOut.begin {}
        runCurrent()
        appointments.seed(
            "patient",
            Appointment("later", "Other", now.plusSeconds(9000), AppointmentType.OTHER),
        )
        runCurrent()
        assertEquals(count, alarms.scheduled.size)
      }

  @Test
  fun caregiverTap_waitsForSignInRestoresNameAndTracksRevocation() =
      runTest(dispatcher) {
        auth.signOut()
        val saved = SavedStateHandle()
        val vm = model(saved)
        vm.open(
            "caregiver",
            ReminderTarget(ReminderTarget.Kind.CAREGIVER_APPOINTMENT, "patient/visit"),
        )
        runCurrent()
        assertNull(vm.uiState.value.target)
        profiles.seed(UserProfile("caregiver", Role.CAREGIVER, "Sam"))
        circles.setJoinedCircles("caregiver", listOf(JoinedCareCircle("patient", "Alex")))
        members.setMembers(
            "patient",
            listOf(
                CareCircleMember("caregiver", "Sam", permissions = setOf(CarePermission.PLANNING))
            ),
        )
        auth.signInWithGoogle("caregiver")
        runCurrent()
        assertEquals("Alex", vm.uiState.value.target?.patientFirstName)
        members.setMembers("patient", emptyList())
        runCurrent()
        assertNull(vm.uiState.value.target)
        members.setMembers(
            "patient",
            listOf(
                CareCircleMember("caregiver", "Sam", permissions = setOf(CarePermission.PLANNING))
            ),
        )
        runCurrent()
        val recreated = model(saved)
        runCurrent()
        assertEquals("patient/visit", recreated.uiState.value.target?.id)
        assertTrue(recreated.consume())
        assertFalse(recreated.consume())
      }

  @Test
  fun aMedicationChangeDuringSignOut_schedulesNothing() =
      runTest(dispatcher) {
        seedMedication()
        model()
        runCurrent()
        assertNotNull(alarms.reminders[medicationKey])
        // Sign-out waits for the server, still signed in: only the ViewModel can stop scheduling
        local.synchronizeAction = { awaitCancellation() }
        signOut.begin {}
        runCurrent()
        val count = alarms.scheduled.size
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
                            reminderTimes = listOf(LocalTime.of(18, 0), LocalTime.of(20, 0)),
                        )
                    ),
            ),
        )
        runCurrent()
        assertEquals(count, alarms.scheduled.size)
      }

  @Test
  fun aMedicationReadFailure_neverStopsTheAppointmentReminders_andResumeRetriesIt() =
      runTest(dispatcher) {
        seed()
        seedMedication()
        val vm = model()
        runCurrent()
        medications.failRunningReads(IllegalStateException("fictional failure"))
        runCurrent()
        assertEquals(MedicationReminderSync.FAILED, vm.uiState.value.medicationSync)
        // The appointments are still followed: a new one is scheduled
        appointments.seed(
            "patient",
            Appointment(
                "later",
                "Fictional check-up",
                now.plusSeconds(9000),
                AppointmentType.OTHER,
            ),
        )
        runCurrent()
        assertNotNull(alarms.reminders[ReminderKey("patient", "appointment", "later")])
        vm.refresh()
        runCurrent()
        assertEquals(MedicationReminderSync.SYNCHRONIZED, vm.uiState.value.medicationSync)
      }

  @Test
  fun tap_waitsForSignInAndProfile_thenConsumesOnce_andRejectsOtherAccountsAndCaregivers() =
      runTest(dispatcher) {
        auth.signOut()
        val vm = model()
        vm.open("patient", appointment("visit"))
        runCurrent()
        assertNull(vm.uiState.value.target)
        auth.signInWithGoogle("patient")
        runCurrent()
        assertEquals(appointment("visit"), vm.uiState.value.target)
        assertTrue(vm.consume())
        assertFalse(vm.consume())
        for (uid in listOf("other", "caregiver")) {
          profiles.seed(UserProfile(uid, Role.CAREGIVER, "Sam"))
          auth.signInWithGoogle(uid)
          vm.open("patient", appointment("visit"))
          runCurrent()
          assertNull(vm.uiState.value.target)
          assertFalse(vm.consume())
        }
        vm.open("caregiver", appointment("visit"))
        runCurrent()
        assertNull(vm.uiState.value.target)
      }

  @Test
  fun staleTap_isRejectedAtConsumption_andCleanupClearsSavedNavigation() =
      runTest(dispatcher) {
        val saved = SavedStateHandle()
        val vm = model(saved)
        vm.open("patient", appointment("visit"))
        runCurrent()
        auth.signInWithGoogle("other") // Don't dispatch the observation yet.
        assertFalse(vm.consume())
        auth.signInWithGoogle("patient")
        vm.open("patient", appointment("visit"))
        runCurrent()
        SessionAccess.block()
        assertFalse(vm.consume())
        SessionAccess.reopen()
        vm.open("patient", appointment("visit"))
        runCurrent()
        signOut.begin {}
        runCurrent()
        assertNull(vm.uiState.value.target)
        assertNull(saved.get<List<String>>("reminder_request"))
      }

  @Test
  fun accountLostBeforeItsCallback_cannotResolveOrConsumeTheOldTap() =
      runTest(dispatcher) {
        var current: AuthUser? = AuthUser("patient")
        val account =
            object : AuthRepository by auth {
              override val currentUser
                get() = current
            }
        val vm = model(account = account)
        for (next in listOf(null, AuthUser("other"))) {
          current = next
          vm.open("patient", appointment("visit"))
          vm.refresh()
          runCurrent()
          assertNull(vm.uiState.value.target)
          assertFalse(vm.consume())
          runCurrent()
        }
        current = AuthUser("patient")
        vm.open("patient", appointment("visit"))
        runCurrent()
        assertEquals(appointment("visit"), vm.uiState.value.target)
        current = null // No observable callback before navigation consumes the request.
        assertFalse(vm.consume())
      }

  @Test
  fun savedRequest_survivesRecreation_butHandledRequestDoesNot() =
      runTest(dispatcher) {
        val saved = SavedStateHandle()
        model(saved).open("patient", appointment("visit"))
        runCurrent()
        val restored =
            SavedStateHandle(
                mapOf("reminder_request" to saved.get<List<String>>("reminder_request"))
            )
        store.clear()
        val vm = model(restored)
        runCurrent()
        assertEquals(appointment("visit"), vm.uiState.value.target)
        assertTrue(vm.consume())
        vm.refresh()
        runCurrent()
        assertNull(vm.uiState.value.target)
        vm.open("", appointment("visit"))
        vm.open("patient", appointment(""))
        runCurrent()
        assertNull(vm.uiState.value.target)
      }

  @Test
  fun resume_retriesFailedReads_withoutInventingADeletionOrNavigationTarget() =
      runTest(dispatcher) {
        profiles.getProfileError = java.io.IOException()
        val vm = model()
        vm.open("patient", appointment("visit"))
        runCurrent()
        assertEquals(
            AppointmentReminderSync.FAILED,
            vm.uiState.value.appointmentSync,
        )
        assertNull(vm.uiState.value.target)
        profiles.getProfileError = null
        vm.refresh()
        runCurrent()
        assertEquals(appointment("visit"), vm.uiState.value.target)
        assertTrue(vm.consume())
        assertEquals(
            AppointmentReminderSync.SYNCHRONIZED,
            vm.uiState.value.appointmentSync,
        )
      }

  @Test
  fun tap_waitsForAnUnknownProfile_toBecomeAPatient() =
      runTest(dispatcher) {
        auth.signInWithGoogle("new-patient")
        val vm = model()
        vm.open("new-patient", appointment("visit"))
        runCurrent()
        assertNull(vm.uiState.value.target)
        assertFalse(vm.consume())
        vm.open("new-patient", appointment("visit"))
        runCurrent()
        profiles.seed(UserProfile("new-patient", Role.PATIENT, "Alex"))
        runCurrent()
        assertEquals(appointment("visit"), vm.uiState.value.target)
        assertTrue(vm.consume())
      }

  @Test
  fun intent_acceptsOnlyReminderKeys_andPreservesEncodedIdentifiers() {
    val cases =
        listOf(
            "oncompanion-reminder://local/patient/appointment/visit%2Fone" to
                ("patient" to appointment("visit/one")),
            // A medication reminder opens the prescription its ID starts with
            "oncompanion-reminder://local/patient/medication/rx%2Fmed%402030-01-01T18%3A00" to
                ("patient" to prescription("rx")),
            "oncompanion-reminder://local/patient/medication/med%402030-01-01T18%3A00" to null,
            "oncompanion-reminder://local/patient/medication/%2Fmed" to null,
            "oncompanion-reminder://local/patient/event/visit" to
                ("patient" to ReminderTarget(ReminderTarget.Kind.EVENT, "visit")),
            "https://local/patient/appointment/visit" to null,
            "oncompanion-reminder://other/patient/appointment/visit" to null,
            "oncompanion-reminder://local/patient/appointment" to null,
            "oncompanion-reminder://local/%20/appointment/visit" to null,
            // The appointment reminder's action opens that appointment's symptoms summary
            "oncompanion-reminder://local/patient/appointment/visit%2Fone?open=symptoms-summary" to
                ("patient" to summary("visit/one")),
            "oncompanion-reminder://local/patient/appointment/visit?open=other" to null,
            "oncompanion-reminder://local/patient/appointment/visit?other=symptoms-summary" to null,
            "oncompanion-reminder://local/patient/event/visit?open=symptoms-summary" to null,
            "oncompanion-reminder://local/patient/caregiver-appointment/visit?open=symptoms-summary" to
                null,
            // A caregiver's medication reminder opens the patient's prescription
            "oncompanion-reminder://local/caregiver/caregiver-medication/" +
                "patient%2Frx%2Fmed%402030-01-01T18%3A00" to
                ("caregiver" to
                    ReminderTarget(ReminderTarget.Kind.CAREGIVER_PRESCRIPTION, "patient/rx")),
            "oncompanion-reminder://local/caregiver/caregiver-medication/rx%2Fmed%40T18" to null,
            "oncompanion-reminder://local/caregiver/caregiver-medication/%2Frx%2Fmed%40T18" to null,
            "oncompanion-reminder://local/caregiver/caregiver-medication/patient%2Frx%2F%40T18" to
                null,
            "oncompanion-reminder://local/caregiver/caregiver-medication/p%2Frx%2Fmed%2Fx%40T18" to
                null,
        )
    for ((uri, expected) in cases) assertEquals(
        uri,
        expected,
        Intent(Intent.ACTION_VIEW, uri.toUri()).reminderTarget(),
    )
    assertNull(Intent().reminderTarget())
    assertNull(Intent(Intent.ACTION_MAIN, cases.first().first.toUri()).reminderTarget())
  }

  @Test
  fun aPrescriptionTap_isCheckedLikeAnAppointmentOne_thenConsumedOnce() =
      runTest(dispatcher) {
        val vm = model()
        vm.open("patient", prescription("rx"))
        runCurrent()
        assertEquals(prescription("rx"), vm.uiState.value.target)
        assertTrue(vm.consume())
        assertNull(vm.uiState.value.target)
        assertFalse(vm.consume())
      }

  @Test
  fun summaryAction_signedOut_waitsForSignIn_acrossRestoration_thenConsumesOnce() =
      runTest(dispatcher) {
        auth.signOut()
        val saved = SavedStateHandle()
        model(saved).open("patient", summary("visit"))
        runCurrent()
        store.clear()
        val vm =
            model(
                SavedStateHandle(
                    mapOf("reminder_request" to saved.get<List<String>>("reminder_request"))
                )
            )
        runCurrent()
        assertNull(vm.uiState.value.target)
        auth.signInWithGoogle("patient")
        runCurrent()
        assertEquals(summary("visit"), vm.uiState.value.target)
        assertTrue(vm.consume())
        assertFalse(vm.consume())
      }

  @Test
  fun aSavedRequestFromAnOlderVersion_isDropped() =
      runTest(dispatcher) {
        val saved = SavedStateHandle(mapOf("reminder_request" to listOf("patient", "visit")))
        val vm = model(saved)
        runCurrent()
        assertNull(vm.uiState.value.target)
        assertNull(saved.get<List<String>>("reminder_request"))
      }
}
