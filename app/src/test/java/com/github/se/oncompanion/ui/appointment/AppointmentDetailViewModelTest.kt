// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.appointment

import com.github.se.oncompanion.domain.carecircle.FollowedPatient
import com.github.se.oncompanion.domain.carecircle.followedPatientAccess
import com.github.se.oncompanion.model.appointment.*
import com.github.se.oncompanion.model.appointment.AppointmentRepository
import com.github.se.oncompanion.model.carecircle.CareCircleMember
import com.github.se.oncompanion.model.carecircle.CareCircleRepository
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.FakeCareCircleRepository
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.symptom.FakeSymptomRepository
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.model.user.UserProfile
import com.github.se.oncompanion.model.user.UserProfileRepository
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.common.DeletePhase
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.*
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*

/** Details follow cached observations and never retain another patient's appointment. */
@OptIn(ExperimentalCoroutinesApi::class)
class AppointmentDetailViewModelTest {
  private val dispatcher = StandardTestDispatcher()
  private val repository = FakeAppointmentRepository()
  private val symptoms = FakeSymptomRepository()
  private val auth = FakeAuthRepository()
  // Three days after the appointment below, so it is past
  private val clock = Clock.fixed(Instant.parse("2026-10-25T09:00:00Z"), ZoneId.of("Europe/Zurich"))
  // "visit" has no appointment before it: its summary covers the 30 days up to it
  private val nothingIn30Days = SummaryCount(0, SummaryCountPeriod.LAST_30_DAYS)
  private val appointment =
      Appointment(
          "visit",
          "Consultation",
          Instant.parse("2026-10-22T10:00:00Z"),
          AppointmentType.CONSULTATION,
      )

  /** Supplies a deterministic main dispatcher. */
  @Before
  fun setup() {
    Dispatchers.setMain(dispatcher)
  }

  /** Restores the main dispatcher. */
  @After
  fun teardown() {
    Dispatchers.resetMain()
  }

  /** Missing cache entries can later become available and continue updating live. */
  @Test
  fun unavailableThenLoadedAndUpdated() =
      runTest(dispatcher) {
        auth.signInWithGoogle("patient")
        val vm = ownViewModel()
        assertEquals(AppointmentDetailUiState.Loading, vm.uiState.value)
        advanceUntilIdle()
        assertEquals(AppointmentDetailUiState.Unavailable, vm.uiState.value)
        repository.seed("uid-patient", appointment)
        advanceUntilIdle()
        assertEquals(
            AppointmentDetailUiState.Loaded(appointment, summaryCount = nothingIn30Days),
            vm.uiState.value,
        )
        repository.seed("uid-patient", appointment.copy(title = "Changed"))
        advanceUntilIdle()
        assertEquals(
            "Changed",
            (vm.uiState.value as AppointmentDetailUiState.Loaded).appointment.title,
        )
      }

  /** Failures show retry without classifying a repository failure as a connection problem. */
  @Test
  fun readFailureRetriesWithoutDuplicateObservation() =
      runTest(dispatcher) {
        auth.signInWithGoogle("patient")
        repository.observeError = IllegalStateException("denied")
        val vm = ownViewModel()
        advanceUntilIdle()
        assertEquals(AppointmentDetailUiState.Error, vm.uiState.value)
        repository.observeError = null
        repository.seed("uid-patient", appointment)
        vm.retry()
        vm.retry()
        advanceUntilIdle()
        assertEquals(
            AppointmentDetailUiState.Loaded(appointment, summaryCount = nothingIn30Days),
            vm.uiState.value,
        )
      }

  /** Switching owners and signing out clears the first patient's details. */
  @Test
  fun accountChangesClearPrivateState() =
      runTest(dispatcher) {
        repository.seed("uid-first", appointment)
        auth.signInWithGoogle("first")
        val vm = ownViewModel()
        advanceUntilIdle()
        assertTrue(vm.uiState.value is AppointmentDetailUiState.Loaded)
        auth.signInWithGoogle("second")
        advanceUntilIdle()
        assertEquals(AppointmentDetailUiState.Unavailable, vm.uiState.value)
        repository.seed("uid-first", appointment.copy(title = "Private"))
        advanceUntilIdle()
        assertEquals(AppointmentDetailUiState.Unavailable, vm.uiState.value)
        repository.seed("uid-second", appointment.copy(title = "Second"))
        advanceUntilIdle()
        assertEquals(
            "Second",
            (vm.uiState.value as AppointmentDetailUiState.Loaded).appointment.title,
        )
        auth.signOut()
        advanceUntilIdle()
        assertEquals(AppointmentDetailUiState.Unavailable, vm.uiState.value)
        vm.retry()
        assertEquals(AppointmentDetailUiState.Unavailable, vm.uiState.value)
      }

  /** Retry restores account observation after an authentication failure. */
  @Test
  fun authFailureRetryObservesLaterAccountChanges() =
      runTest(dispatcher) {
        auth.signInWithGoogle("first")
        repository.seed("uid-first", appointment)
        auth.observeError = IllegalStateException("auth failed")
        val vm = ownViewModel()
        advanceUntilIdle()
        assertEquals(AppointmentDetailUiState.Error, vm.uiState.value)
        auth.observeError = null
        vm.retry()
        advanceUntilIdle()
        assertEquals(
            AppointmentDetailUiState.Loaded(appointment, summaryCount = nothingIn30Days),
            vm.uiState.value,
        )
        auth.signInWithGoogle("second")
        advanceUntilIdle()
        assertEquals(AppointmentDetailUiState.Unavailable, vm.uiState.value)
        repository.seed("uid-second", appointment.copy(title = "Second"))
        advanceUntilIdle()
        assertEquals(
            "Second",
            (vm.uiState.value as AppointmentDetailUiState.Loaded).appointment.title,
        )
      }

  /** Synchronous repository validation failures also become a recoverable screen error. */
  @Test
  fun invalidIdentifierIsAnError() =
      runTest(dispatcher) {
        auth.signInWithGoogle("patient")
        val vm = ownViewModel(id = "")
        advanceUntilIdle()
        assertEquals(AppointmentDetailUiState.Error, vm.uiState.value)
      }

  /** The signed-in patient's detail of the appointment [id], with the test's fakes and clock. */
  private fun ownViewModel(
      id: String = "visit",
      circle: CareCircleRepository = FakeCareCircleRepository(),
      appointments: FakeAppointmentRepository = repository,
      symptomRepository: FakeSymptomRepository = symptoms,
  ) =
      AppointmentDetailViewModel(
          id,
          appointments,
          auth,
          careCircleRepository = circle,
          symptomRepository = symptomRepository,
          clock = clock,
      )

  // ----- The symptoms summary card -----

  private val older = appointment.copy(id = "older", scheduledAt = at("2026-10-15T08:00:00Z"))
  private val next = appointment.copy(id = "next", scheduledAt = at("2026-10-28T09:00:00Z"))

  private fun at(instant: String) = Instant.parse(instant)

  private fun entry(id: String, at: String, vararg types: SymptomType) =
      SymptomEntry(id, types.toList().ifEmpty { listOf(SymptomType.FATIGUE) }, Instant.parse(at))

  private fun summaryCountOf(vm: AppointmentDetailViewModel) =
      (vm.uiState.value as AppointmentDetailUiState.Loaded).summaryCount

  @Test
  fun futureAppointment_countsEachEntrySinceTheLastOne() =
      runTest(dispatcher) {
        auth.signInWithGoogle("patient")
        repository.seed("uid-patient", appointment, next)
        symptoms.seed(
            "uid-patient",
            entry("before", "2026-10-21T09:00:00Z"),
            // Two symptoms in one entry count once
            entry("both", "2026-10-23T09:00:00Z", SymptomType.FATIGUE, SymptomType.NAUSEA),
            // A third symptom, so counting the symptoms (3) instead of the entries (2) shows
            entry("since", "2026-10-24T09:00:00Z", SymptomType.PAIN),
        )

        val vm = ownViewModel(id = "next")
        advanceUntilIdle()

        assertEquals(
            SummaryCount(2, SummaryCountPeriod.SINCE_LAST_APPOINTMENT),
            summaryCountOf(vm),
        )
      }

  @Test
  fun pastAppointment_countsUntilItStarted() =
      runTest(dispatcher) {
        auth.signInWithGoogle("patient")
        repository.seed("uid-patient", older, appointment)
        symptoms.seed(
            "uid-patient",
            entry("beforeOlder", "2026-10-14T09:00:00Z"),
            entry("between", "2026-10-20T09:00:00Z"),
            entry("afterIt", "2026-10-23T09:00:00Z"),
        )

        val vm = ownViewModel()
        advanceUntilIdle()

        assertEquals(
            SummaryCount(1, SummaryCountPeriod.SINCE_LAST_APPOINTMENT),
            summaryCountOf(vm),
        )
      }

  @Test
  fun countNamesThePeriodTheSummaryCovers() =
      runTest(dispatcher) {
        auth.signInWithGoogle("patient")
        val longAgo = appointment.copy(id = "longAgo", scheduledAt = at("2026-06-01T08:00:00Z"))
        val logged = entry("logged", "2026-10-20T09:00:00Z")
        val cases =
            listOf(
                // No appointment before it: the 30 days up to it
                listOf(appointment) to SummaryCount(1, SummaryCountPeriod.LAST_30_DAYS),
                // The one before it is more than 90 days earlier: the last 90 days
                listOf(longAgo, appointment) to SummaryCount(1, SummaryCountPeriod.LAST_90_DAYS),
                listOf(older, appointment) to
                    SummaryCount(1, SummaryCountPeriod.SINCE_LAST_APPOINTMENT),
            )
        for ((appointments, expected) in cases) {
          val vm =
              ownViewModel(
                  appointments =
                      FakeAppointmentRepository().apply {
                        seed("uid-patient", *appointments.toTypedArray())
                      },
                  symptomRepository = FakeSymptomRepository().apply { seed("uid-patient", logged) },
              )
          advanceUntilIdle()
          assertEquals(appointments.map { it.id }.toString(), expected, summaryCountOf(vm))
        }
      }

  @Test
  fun newEntry_updatesTheCount() =
      runTest(dispatcher) {
        auth.signInWithGoogle("patient")
        repository.seed("uid-patient", older, appointment)
        val vm = ownViewModel()
        advanceUntilIdle()
        assertEquals(
            SummaryCount(0, SummaryCountPeriod.SINCE_LAST_APPOINTMENT),
            summaryCountOf(vm),
        )

        symptoms.seed("uid-patient", entry("new", "2026-10-20T09:00:00Z"))
        advanceUntilIdle()

        assertEquals(
            SummaryCount(1, SummaryCountPeriod.SINCE_LAST_APPOINTMENT),
            summaryCountOf(vm),
        )
      }

  @Test
  fun symptomsNotReadYet_showTheAppointment_withoutWaitingForTheCount() =
      runTest(dispatcher) {
        auth.signInWithGoogle("patient")
        repository.seed("uid-patient", appointment)
        symptoms.symptomsNeverAnswer = true

        val vm = ownViewModel()
        advanceUntilIdle()

        assertEquals(AppointmentDetailUiState.Loaded(appointment), vm.uiState.value)
      }

  @Test
  fun symptomReadError_keepsTheAppointment_withoutACount() =
      runTest(dispatcher) {
        auth.signInWithGoogle("patient")
        repository.seed("uid-patient", appointment)
        symptoms.observeError = IllegalStateException("symptoms unreadable")

        val vm = ownViewModel()
        advanceUntilIdle()

        assertEquals(AppointmentDetailUiState.Loaded(appointment), vm.uiState.value)
      }

  @Test
  fun caregiver_hasNoSummaryCount() =
      runTest(dispatcher) {
        repository.seed("patient", appointment)
        symptoms.seed("patient", entry("logged", "2026-10-20T09:00:00Z"))

        val vm = caregiverViewModel(CarePermission.PLANNING, CarePermission.SYMPTOMS)
        advanceUntilIdle()

        assertNull(summaryCountOf(vm))
      }

  @Test
  fun accountChange_neverShowsThePreviousAccountsCount() =
      runTest(dispatcher) {
        auth.signInWithGoogle("first")
        repository.seed("uid-first", appointment)
        repository.seed("uid-second", appointment)
        symptoms.seed("uid-first", entry("private", "2026-10-20T09:00:00Z"))
        val vm = ownViewModel()
        advanceUntilIdle()
        assertEquals(SummaryCount(1, SummaryCountPeriod.LAST_30_DAYS), summaryCountOf(vm))
        // Every state shown after the switch, not only the last one
        val shown = mutableListOf<AppointmentDetailUiState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
          vm.uiState.drop(1).collect { shown += it }
        }

        auth.signInWithGoogle("second")
        advanceUntilIdle()

        assertEquals(nothingIn30Days, summaryCountOf(vm))
        assertTrue(
            shown.toString(),
            shown.none { (it as? AppointmentDetailUiState.Loaded)?.summaryCount?.entries == 1 },
        )
      }

  private suspend fun TestScope.loaded(): AppointmentDetailViewModel {
    auth.signInWithGoogle("patient")
    repository.seed("uid-patient", appointment)
    val vm = ownViewModel()
    advanceUntilIdle()
    return vm
  }

  /** Asking and cancelling keep storage; confirmation queues one operation and completes. */
  @Test
  fun confirmationCancelAndDuplicateConfirm() =
      runTest(dispatcher) {
        val vm = loaded()
        vm.confirmDelete()
        vm.requestDelete()
        assertTrue(vm.uiState.value.isDeleteDialogShown)
        assertTrue(repository.deleteRequests.isEmpty())
        vm.cancelDelete()
        assertFalse(vm.uiState.value.isDeleteDialogShown)
        assertEquals(listOf(appointment), repository.appointments("uid-patient"))
        repository.writeGate = CompletableDeferred()
        vm.requestDelete()
        vm.confirmDelete()
        vm.confirmDelete()
        runCurrent()
        assertEquals(DeletePhase.DELETING, vm.uiState.value.delete)
        assertTrue(vm.uiState.value.isDeleteDialogShown)
        vm.cancelDelete()
        vm.retry()
        assertEquals(DeletePhase.DELETING, vm.uiState.value.delete)
        assertEquals(listOf("uid-patient" to "visit"), repository.deleteRequests)
        repository.writeGate!!.complete(Unit)
        advanceUntilIdle()
        assertTrue(vm.canLeaveAfterDeletion())
        assertFalse(vm.uiState.value.isDeleteDialogShown)
        // The patient's own deletion tells nobody
        assertTrue(repository.deletionNotices.isEmpty())
        assertTrue(repository.appointments("uid-patient").isEmpty())
        vm.requestDelete()
        vm.confirmDelete()
        vm.retry()
        assertEquals(1, repository.deleteRequests.size)
      }

  /** An enqueue failure keeps the same detail and dialog, with retry available. */
  @Test
  fun immediateFailureRetainsDetailAndRetries() =
      runTest(dispatcher) {
        val vm = loaded()
        repository.writeError = IllegalStateException("enqueue failed")
        vm.requestDelete()
        vm.confirmDelete()
        advanceUntilIdle()
        assertEquals(appointment, (vm.uiState.value as AppointmentDetailUiState.Loaded).appointment)
        assertEquals(DeletePhase.FAILED, vm.uiState.value.delete)
        assertTrue(vm.uiState.value.isDeleteDialogShown)
        assertFalse(vm.canLeaveAfterDeletion())
        repository.writeError = null
        vm.confirmDelete()
        advanceUntilIdle()
        assertTrue(vm.canLeaveAfterDeletion())
      }

  /** Live reads preserve confirmation for the same record and drop it when unavailable. */
  @Test
  fun externalChangesPreserveConfirmationUntilRecordDisappears() =
      runTest(dispatcher) {
        val vm = loaded()
        vm.requestDelete()
        repository.seed("uid-patient", appointment.copy(title = "Updated"))
        advanceUntilIdle()
        assertEquals(
            "Updated",
            (vm.uiState.value as AppointmentDetailUiState.Loaded).appointment.title,
        )
        assertTrue(vm.uiState.value.isDeleteDialogShown)
        repository.deleteAppointment("uid-patient", appointment.id)
        advanceUntilIdle()
        assertEquals(AppointmentDetailUiState.Unavailable, vm.uiState.value)
        vm.requestDelete()
        vm.confirmDelete()
        assertEquals(1, repository.deleteRequests.size)
        assertFalse(vm.canLeaveAfterDeletion())
      }

  /** A stale displayed record is never deleted under a newly authenticated owner. */
  @Test
  fun switchingAccountBeforeConfirmDoesNotRedirectDeletion() =
      runTest(dispatcher) {
        val vm = loaded()
        repository.seed("uid-second", appointment.copy(title = "Second"))
        vm.requestDelete()
        auth.signInWithGoogle("second")
        vm.confirmDelete()
        advanceUntilIdle()
        assertTrue(repository.deleteRequests.isEmpty())
        assertEquals(
            "Second",
            (vm.uiState.value as AppointmentDetailUiState.Loaded).appointment.title,
        )
        assertFalse(vm.uiState.value.isDeleteDialogShown)
        auth.signOut()
        advanceUntilIdle()
        vm.confirmDelete()
        assertEquals(AppointmentDetailUiState.Unavailable, vm.uiState.value)
      }

  private suspend fun TestScope.finishAfterAccountSwitch(failure: Boolean) {
    val vm = loaded()
    repository.writeGate = CompletableDeferred()
    vm.requestDelete()
    vm.confirmDelete()
    runCurrent()
    val second = appointment.copy(title = "Second")
    repository.seed("uid-second", second)
    auth.signInWithGoogle("second")
    runCurrent()
    if (failure) repository.writeError = IllegalStateException("old enqueue failed")
    repository.writeGate!!.complete(Unit)
    advanceUntilIdle()
    assertEquals(
        AppointmentDetailUiState.Loaded(second, summaryCount = nothingIn30Days),
        vm.uiState.value,
    )
    assertEquals(listOf(second), repository.appointments("uid-second"))
    assertEquals(listOf("uid-patient" to "visit"), repository.deleteRequests)
    assertFalse(vm.canLeaveAfterDeletion())
  }

  /** An old successful enqueue cannot close or mutate the new owner's detail. */
  @Test
  fun delayedSuccessDoesNotAffectAnotherOwner() =
      runTest(dispatcher) { finishAfterAccountSwitch(failure = false) }

  /** An old failed enqueue cannot put an error dialog over the new owner's detail. */
  @Test
  fun delayedFailureDoesNotAffectAnotherOwner() =
      runTest(dispatcher) { finishAfterAccountSwitch(failure = true) }

  /** Returning to the same uid is still a new session; old failures must remain cancelled. */
  @Test
  fun delayedFailureAfterReturningToSameOwnerIsIgnored() =
      runTest(dispatcher) {
        val vm = loaded()
        repository.writeGate = CompletableDeferred()
        vm.requestDelete()
        vm.confirmDelete()
        runCurrent()
        auth.signInWithGoogle("second")
        runCurrent()
        auth.signInWithGoogle("patient")
        runCurrent()
        repository.writeError = IllegalStateException("stale failure")
        repository.writeGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(
            AppointmentDetailUiState.Loaded(appointment, summaryCount = nothingIn30Days),
            vm.uiState.value,
        )
      }

  /** A destroyed ViewModel cancels queued work without reporting a deletion error. */
  @Test
  fun leavingBeforeEnqueueCancelsWithoutFailure() =
      runTest(dispatcher) {
        val vm = loaded()
        val store = androidx.lifecycle.ViewModelStore().apply { put("detail", vm) }
        repository.writeGate = CompletableDeferred()
        vm.requestDelete()
        vm.confirmDelete()
        runCurrent()
        store.clear()
        repository.writeGate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(listOf(appointment), repository.appointments("uid-patient"))
        assertEquals(DeletePhase.DELETING, vm.uiState.value.delete)
        assertFalse(vm.canLeaveAfterDeletion())
      }

  // ----- Caregiver mode -----

  private fun caregiverViewModel(vararg shared: CarePermission) =
      AppointmentDetailViewModel(
          "visit",
          repository,
          auth,
          patientUid = "patient",
          resolveSection = followedPatientAccess(*shared),
          symptomRepository = symptoms,
          clock = clock,
      )

  @Test
  fun caregiver_planningShared_showsThePatientsAppointment_readOnly() =
      runTest(dispatcher) {
        repository.seed("patient", appointment)

        val vm = caregiverViewModel(CarePermission.PLANNING)
        advanceUntilIdle()

        val state = vm.uiState.value as AppointmentDetailUiState.Loaded
        assertEquals(appointment, state.appointment)
        assertFalse(state.isOwn)
        assertFalse(state.canDelete)
      }

  @Test
  fun caregiver_planningNotShared_isNotShared() =
      runTest(dispatcher) {
        repository.seed("patient", appointment)

        val vm = caregiverViewModel(CarePermission.SYMPTOMS)
        advanceUntilIdle()

        assertEquals(AppointmentDetailUiState.NotShared, vm.uiState.value)
      }

  // ----- An appointment a caregiver added -----

  @Test
  fun addedByACaregiver_thePatientSeesTheNameTheyGaveThem_theCaregiverTheStoredOne() =
      runTest(dispatcher) {
        val added = appointment.copy(addedBy = "carol", addedByName = "Carol")
        auth.signInWithGoogle("patient")
        repository.seed("uid-patient", added)
        repository.seed("patient", added)
        val circle =
            FakeCareCircleRepository().apply {
              setMembers("uid-patient", listOf(CareCircleMember(uid = "carol", firstName = "Sis")))
            }

        val own = ownViewModel(circle = circle)
        val followed = caregiverViewModel(CarePermission.PLANNING)
        advanceUntilIdle()

        assertEquals(
            "Sis",
            (own.uiState.value as AppointmentDetailUiState.Loaded).addedByName,
        )
        assertEquals(
            "Carol",
            (followed.uiState.value as AppointmentDetailUiState.Loaded).addedByName,
        )
      }

  @Test
  fun circleNeverAnswers_thePatientStillSeesTheAppointment_withTheStoredName() =
      runTest(dispatcher) {
        // Offline, a circle never read on this device may not answer at all
        val added = appointment.copy(addedBy = "carol", addedByName = "Carol")
        auth.signInWithGoogle("patient")
        repository.seed("uid-patient", added)
        val circle = FakeCareCircleRepository().apply { membersNeverAnswer = true }

        val vm = ownViewModel(circle = circle)
        advanceUntilIdle()

        assertEquals(
            "Carol",
            (vm.uiState.value as AppointmentDetailUiState.Loaded).addedByName,
        )
      }

  // ----- A caregiver the patient lets edit and delete -----

  /** "caregiver" follows "patient", who lets them add to, edit and delete in Planning. */
  private fun allowedCaregiver() =
      FollowedPatient(
          CarePermission.PLANNING,
          canAdd = setOf(CarePermission.PLANNING),
          canEditAndDelete = setOf(CarePermission.PLANNING),
      )

  private fun viewModelOf(
      followed: FollowedPatient,
      appointments: AppointmentRepository = repository,
      profiles: UserProfileRepository = followed.profiles,
  ) =
      AppointmentDetailViewModel(
          "visit",
          appointments,
          followed.auth,
          patientUid = "patient",
          resolveSection = followed.sectionAccess,
          profileRepository = profiles,
      )

  /** The caregiver's profile, read only once [nameRead] completes, as a slow first read. */
  private fun slowProfiles(followed: FollowedPatient, nameRead: CompletableDeferred<Unit>) =
      object : UserProfileRepository by followed.profiles {
        override fun observeProfile(uid: String): Flow<UserProfile?> = flow {
          nameRead.await()
          emitAll(followed.profiles.observeProfile(uid))
        }
      }

  @Test
  fun allowedCaregiver_deletesThePatientsAppointment_afterConfirming() =
      runTest(dispatcher) {
        repository.seed("patient", appointment)
        val vm = viewModelOf(allowedCaregiver())
        advanceUntilIdle()
        assertTrue(vm.uiState.value.canDelete)

        vm.requestDelete()
        assertTrue(repository.deleteRequests.isEmpty())
        vm.confirmDelete()
        advanceUntilIdle()

        assertEquals(listOf("patient" to "visit"), repository.deleteRequests)
        assertTrue(repository.appointments("patient").isEmpty())
        assertTrue(vm.canLeaveAfterDeletion())
      }

  @Test
  fun caregiversDeletion_tellsThePatient_itsTitleAndTime_signedWithTheirProfileName() =
      runTest(dispatcher) {
        repository.seed("patient", appointment)
        val vm = viewModelOf(allowedCaregiver())
        advanceUntilIdle()
        vm.requestDelete()
        vm.confirmDelete()
        advanceUntilIdle()

        val (patientUid, notice) = repository.deletionNotices.single()
        assertEquals("patient", patientUid)
        assertEquals(NotificationKind.APPOINTMENT_DELETED, notice.kind)
        assertEquals("visit", notice.itemId)
        assertEquals("caregiver", notice.actorUid)
        assertEquals("Sam", notice.actorFirstName)
        assertEquals(listOf("Consultation"), notice.title)
        assertEquals(appointment.scheduledAt, notice.date)
      }

  @Test
  fun caregiversDeletion_ofAnAppointmentAlreadyGoneFromThePhone_writesNothing() =
      runTest(dispatcher) {
        repository.seed("patient", appointment)
        var gone = false
        // The page still shows it, but the phone no longer has it when the deletion reads it
        val appointments =
            object : AppointmentRepository by repository {
              override fun observeAppointment(uid: String, id: String): Flow<Appointment?> =
                  if (gone) flowOf(null) else repository.observeAppointment(uid, id)
            }
        val vm = viewModelOf(allowedCaregiver(), appointments)
        advanceUntilIdle()
        vm.requestDelete()
        gone = true
        vm.confirmDelete()
        advanceUntilIdle()

        assertEquals(listOf(appointment), repository.appointments("patient"))
        assertTrue(repository.deletionNotices.isEmpty())
      }

  @Test
  fun caregiverLosingDeleteAccess_whileTheirNameIsRead_queuesNoDeletionNorNotice() =
      runTest(dispatcher) {
        repository.seed("patient", appointment)
        val followed = allowedCaregiver()
        val nameRead = CompletableDeferred<Unit>()
        val vm = viewModelOf(followed, profiles = slowProfiles(followed, nameRead))
        advanceUntilIdle()
        vm.requestDelete()
        vm.confirmDelete()
        advanceUntilIdle()

        // The patient turns the switch off while the caregiver's name is read
        followed.shares(CarePermission.PLANNING, canAdd = setOf(CarePermission.PLANNING))
        advanceUntilIdle()
        nameRead.complete(Unit)
        advanceUntilIdle()

        assertTrue(repository.deleteRequests.isEmpty())
        assertTrue(repository.deletionNotices.isEmpty())
        assertEquals(listOf(appointment), repository.appointments("patient"))
        assertFalse(vm.canLeaveAfterDeletion())
        // The page shows the appointment again, without Delete
        assertEquals(appointment, (vm.uiState.value as AppointmentDetailUiState.Loaded).appointment)
        assertFalse(vm.uiState.value.canDelete)
        assertFalse(vm.uiState.value.isDeleteDialogShown)
      }

  @Test
  fun caregiverLosingPlanning_whileTheirNameIsRead_queuesNoDeletionNorNotice() =
      runTest(dispatcher) {
        // Planning no longer shared, or the caregiver removed from the circle
        for (patientChange in
            listOf<FollowedPatient.() -> Unit>({ shares() }, { removesTheCaregiver() })) {
          repository.seed("patient", appointment)
          val followed = allowedCaregiver()
          val nameRead = CompletableDeferred<Unit>()
          val vm = viewModelOf(followed, profiles = slowProfiles(followed, nameRead))
          advanceUntilIdle()
          vm.requestDelete()
          vm.confirmDelete()
          advanceUntilIdle()

          followed.patientChange()
          advanceUntilIdle()
          nameRead.complete(Unit)
          advanceUntilIdle()

          assertTrue(repository.deleteRequests.isEmpty())
          assertTrue(repository.deletionNotices.isEmpty())
          assertFalse(vm.canLeaveAfterDeletion())
        }
      }

  @Test
  fun caregiversAccessUnknownForAMoment_whileTheirNameIsRead_stillDeletes() =
      runTest(dispatcher) {
        // E.g. the circle read again offline: the server decides, as for any offline deletion
        repository.seed("patient", appointment)
        val followed = allowedCaregiver()
        val nameRead = CompletableDeferred<Unit>()
        val vm = viewModelOf(followed, profiles = slowProfiles(followed, nameRead))
        advanceUntilIdle()
        vm.requestDelete()
        vm.confirmDelete()
        advanceUntilIdle()

        followed.isUnconfirmed()
        followed.shares(
            CarePermission.PLANNING,
            canAdd = setOf(CarePermission.PLANNING),
            canEditAndDelete = setOf(CarePermission.PLANNING),
        )
        advanceUntilIdle()
        nameRead.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("patient" to "visit"), repository.deleteRequests)
        assertEquals(1, repository.deletionNotices.size)
        assertTrue(vm.canLeaveAfterDeletion())
      }

  @Test
  fun aDeletionDroppedForLostAccess_doesntBlockTheNextOne_onceTheAccessIsBack() =
      runTest(dispatcher) {
        repository.seed("patient", appointment)
        val followed = allowedCaregiver()
        val nameRead = CompletableDeferred<Unit>()
        val vm = viewModelOf(followed, profiles = slowProfiles(followed, nameRead))
        advanceUntilIdle()
        vm.requestDelete()
        vm.confirmDelete()
        advanceUntilIdle()
        // Revoked during the first attempt, which is dropped
        followed.shares(CarePermission.PLANNING, canAdd = setOf(CarePermission.PLANNING))
        advanceUntilIdle()
        nameRead.complete(Unit)
        advanceUntilIdle()
        assertTrue(repository.deleteRequests.isEmpty())

        // Restored: a new deletion goes through
        followed.shares(
            CarePermission.PLANNING,
            canAdd = setOf(CarePermission.PLANNING),
            canEditAndDelete = setOf(CarePermission.PLANNING),
        )
        advanceUntilIdle()
        assertTrue(vm.uiState.value.canDelete)
        vm.requestDelete()
        vm.confirmDelete()
        advanceUntilIdle()

        assertEquals(listOf("patient" to "visit"), repository.deleteRequests)
        assertEquals(1, repository.deletionNotices.size)
        assertEquals(DeletePhase.DELETED, vm.uiState.value.delete)
        assertTrue(vm.canLeaveAfterDeletion())
      }

  @Test
  fun caregiverSigningOut_whileTheirNameIsRead_queuesNoDeletionNorNotice() =
      runTest(dispatcher) {
        repository.seed("patient", appointment)
        val followed = allowedCaregiver()
        val nameRead = CompletableDeferred<Unit>()
        val vm = viewModelOf(followed, profiles = slowProfiles(followed, nameRead))
        advanceUntilIdle()
        vm.requestDelete()
        vm.confirmDelete()
        advanceUntilIdle()

        followed.auth.signOut()
        advanceUntilIdle()
        nameRead.complete(Unit)
        advanceUntilIdle()

        assertTrue(repository.deleteRequests.isEmpty())
        assertTrue(repository.deletionNotices.isEmpty())
        assertFalse(vm.canLeaveAfterDeletion())
      }

  @Test
  fun anotherCaregiverSigningIn_whileTheNameIsRead_queuesNoDeletionNorNotice() =
      runTest(dispatcher) {
        repository.seed("patient", appointment)
        val followed = allowedCaregiver()
        // A second member of the circle, with the same rights, on the same phone
        val planning = setOf(CarePermission.PLANNING)
        followed.circle.setMembers(
            "patient",
            listOf("caregiver" to "Sam", "dana" to "Dana").map { (uid, name) ->
              CareCircleMember(
                  uid = uid,
                  firstName = name,
                  permissions = planning,
                  canAdd = planning,
                  canEditAndDelete = planning,
              )
            },
        )
        followed.profiles.seed(UserProfile("dana", Role.CAREGIVER, firstName = "Dana"))
        val nameRead = CompletableDeferred<Unit>()
        val vm = viewModelOf(followed, profiles = slowProfiles(followed, nameRead))
        advanceUntilIdle()
        vm.requestDelete()
        vm.confirmDelete()
        advanceUntilIdle()

        followed.auth.signInWithGoogle("dana")
        advanceUntilIdle()
        nameRead.complete(Unit)
        advanceUntilIdle()

        assertTrue(repository.deleteRequests.isEmpty())
        assertTrue(repository.deletionNotices.isEmpty())
      }

  @Test
  fun caregiverDeletionFails_keepsTheDialog_untilThePatientTurnsTheSwitchOff() =
      runTest(dispatcher) {
        repository.seed("patient", appointment)
        val followed = allowedCaregiver()
        val vm = viewModelOf(followed)
        advanceUntilIdle()
        repository.writeError = IllegalStateException("enqueue failed")

        vm.requestDelete()
        vm.confirmDelete()
        advanceUntilIdle()
        assertEquals(DeletePhase.FAILED, vm.uiState.value.delete)
        assertTrue(vm.uiState.value.isDeleteDialogShown)
        assertFalse(vm.canLeaveAfterDeletion())

        // The switch off: no more Delete, and the dialog closes
        followed.shares(CarePermission.PLANNING, canAdd = setOf(CarePermission.PLANNING))
        advanceUntilIdle()
        assertFalse(vm.uiState.value.canDelete)
        assertFalse(vm.uiState.value.isDeleteDialogShown)
        vm.confirmDelete()
        assertEquals(1, repository.deleteRequests.size)
      }

  @Test
  fun switchTurnedOffThenOnAgain_whileTheDialogIsOpen_doesntReopenIt() =
      runTest(dispatcher) {
        // Asking to confirm, or after a failed deletion
        for (fails in listOf(false, true)) {
          repository.seed("patient", appointment)
          val followed = allowedCaregiver()
          val vm = viewModelOf(followed)
          advanceUntilIdle()
          repository.writeError = if (fails) IllegalStateException("enqueue failed") else null
          vm.requestDelete()
          if (fails) vm.confirmDelete()
          advanceUntilIdle()
          assertTrue("fails=$fails", vm.uiState.value.isDeleteDialogShown)

          followed.shares(CarePermission.PLANNING, canAdd = setOf(CarePermission.PLANNING))
          advanceUntilIdle()
          assertEquals("fails=$fails", DeletePhase.IDLE, vm.uiState.value.delete)
          followed.shares(
              CarePermission.PLANNING,
              canAdd = setOf(CarePermission.PLANNING),
              canEditAndDelete = setOf(CarePermission.PLANNING),
          )
          advanceUntilIdle()

          assertTrue("fails=$fails", vm.uiState.value.canDelete)
          assertFalse("fails=$fails", vm.uiState.value.isDeleteDialogShown)
          repository.writeError = null
        }
      }

  @Test
  fun caregiverWithoutTheSwitch_orSignedOut_cantDelete() =
      runTest(dispatcher) {
        repository.seed("patient", appointment)
        val followed =
            FollowedPatient(CarePermission.PLANNING, canAdd = setOf(CarePermission.PLANNING))
        val vm = viewModelOf(followed)
        advanceUntilIdle()
        vm.requestDelete()
        assertFalse(vm.uiState.value.isDeleteDialogShown)

        // Allowed, but signed out before confirming: nothing is deleted
        followed.shares(
            CarePermission.PLANNING,
            canAdd = setOf(CarePermission.PLANNING),
            canEditAndDelete = setOf(CarePermission.PLANNING),
        )
        advanceUntilIdle()
        vm.requestDelete()
        followed.auth.signOut()
        vm.confirmDelete()
        advanceUntilIdle()
        assertTrue(repository.deleteRequests.isEmpty())
      }

  @Test
  fun editedByACaregiver_thePatientSeesTheNameTheyGaveThem_theCaregiverTheStoredOne() =
      runTest(dispatcher) {
        val edited = appointment.copy(editedBy = "carol", editedByName = "Carol")
        auth.signInWithGoogle("patient")
        repository.seed("uid-patient", edited)
        repository.seed("patient", edited)
        val circle =
            FakeCareCircleRepository().apply {
              setMembers("uid-patient", listOf(CareCircleMember(uid = "carol", firstName = "Sis")))
            }

        val own = ownViewModel(circle = circle)
        val followed = viewModelOf(allowedCaregiver())
        advanceUntilIdle()

        val patientSees = own.uiState.value as AppointmentDetailUiState.Loaded
        assertEquals("Sis", patientSees.editedByName)
        assertEquals(null, patientSees.addedByName)
        assertEquals(
            "Carol",
            (followed.uiState.value as AppointmentDetailUiState.Loaded).editedByName,
        )
      }
}
