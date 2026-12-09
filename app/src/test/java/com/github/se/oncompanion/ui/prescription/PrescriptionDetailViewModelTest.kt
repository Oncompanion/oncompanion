// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.prescription

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.domain.carecircle.FollowedPatient
import com.github.se.oncompanion.domain.carecircle.followedPatientAccess
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CareCircleMember
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.FakeCareCircleRepository
import com.github.se.oncompanion.model.medication.FakeMedicationRepository
import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.MedicationRepository
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.medication.PrescriptionConfirmation
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.ui.VirtualClock
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.common.DeletePhase
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

// Robolectric provides android.util.Log, used when a read fails
/** Tests of [PrescriptionDetailViewModel]. */
@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalCoroutinesApi::class)
class PrescriptionDetailViewModelTest {

  private val dispatcher = StandardTestDispatcher()
  private val repository = FakeMedicationRepository()

  private val chemo =
      Prescription(
          id = "chemo",
          prescribedBy = "Dr. Martin",
          prescribedOn = LocalDate.of(2026, 9, 29),
          medications =
              listOf(
                  Medication(
                      id = "m1",
                      prescriptionId = "chemo",
                      name = "Ondansetron 8 mg",
                      dosage = "1 tablet",
                      frequency = "Twice a day",
                      startDate = LocalDate.of(2026, 9, 29),
                      durationDays = 5,
                  )
              ),
      )

  @Before
  fun setUp() {
    Dispatchers.setMain(dispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private fun signedIn(uid: String = "alice") =
      FakeAuthRepository(onSignIn = { AuthUser(uid = uid) }).also {
        runBlocking { it.signInWithGoogle("token") }
      }

  private fun viewModel(
      id: String = "chemo",
      auth: AuthRepository = signedIn(),
      medications: MedicationRepository = repository,
  ) = PrescriptionDetailViewModel(id, auth, medications)

  /** A ViewModel showing [chemo], with the deletion confirmation open. */
  private fun TestScope.confirmingDelete(
      auth: AuthRepository = signedIn(),
      medications: MedicationRepository = repository,
  ): PrescriptionDetailViewModel {
    repository.seed("alice", chemo)
    return viewModel(auth = auth, medications = medications).also {
      advanceUntilIdle()
      it.requestDelete()
    }
  }

  @Test
  fun today_isTheClocksDate_inItsTimeZone() {
    // Still 30 September in UTC, already 1 October in Zurich
    val clock = Clock.fixed(Instant.parse("2026-09-30T23:30:00Z"), ZoneId.of("Europe/Zurich"))

    val viewModel = PrescriptionDetailViewModel("chemo", signedIn(), repository, clock = clock)

    assertEquals(LocalDate.of(2026, 10, 1), viewModel.uiState.value.today)
  }

  @Test
  fun followToday_movesToTheNextDayAtMidnight() =
      runTest(dispatcher) {
        val clock =
            VirtualClock(testScheduler, Instant.parse("2026-10-31T23:59:00Z"), ZoneOffset.UTC)
        val viewModel = PrescriptionDetailViewModel("chemo", signedIn(), repository, clock = clock)
        val following = viewModel.followToday()
        // Stopped even when a check fails, so the test fails instead of waiting for midnight
        // forever
        try {
          runCurrent()
          assertEquals(LocalDate.of(2026, 10, 31), viewModel.uiState.value.today)

          advanceTimeBy(1.minutes)
          runCurrent()

          assertEquals(LocalDate.of(2026, 11, 1), viewModel.uiState.value.today)
        } finally {
          following.cancel()
        }
      }

  @Test
  fun beforeTheFirstRead_isLoading_andNeitherNotFoundNorError() {
    repository.seed("alice", chemo)

    val state = viewModel().uiState.value

    assertEquals(PrescriptionsLoad.LOADING, state.load)
  }

  @Test
  fun existingPrescription_isShown() = runTest {
    repository.seed("alice", chemo)
    val vm = viewModel()

    advanceUntilIdle()

    val state = vm.uiState.value
    assertEquals(chemo, state.prescription)
    assertEquals(PrescriptionsLoad.SHOWN, state.load)
  }

  @Test
  fun missingPrescription_isNotFound() = runTest {
    val vm = viewModel("missing")

    advanceUntilIdle()

    assertNull(vm.uiState.value.prescription)
    assertEquals(PrescriptionsLoad.SHOWN, vm.uiState.value.load)
    assertNull(vm.uiState.value.prescription)
  }

  @Test
  fun rejectedPrescription_isNotFound() = runTest {
    repository.seed(
        "alice",
        chemo.copy(
            addedBy = "sam",
            addedByName = "Sam",
            confirmation = PrescriptionConfirmation.REJECTED,
        ),
    )
    val vm = viewModel()

    advanceUntilIdle()

    assertEquals(PrescriptionsLoad.SHOWN, vm.uiState.value.load)
    assertNull(vm.uiState.value.prescription)
  }

  @Test
  fun anotherUsersPrescription_isNotFound() = runTest {
    repository.seed("bob", chemo)
    val vm = viewModel()

    advanceUntilIdle()

    assertEquals(PrescriptionsLoad.SHOWN, vm.uiState.value.load)
    assertNull(vm.uiState.value.prescription)
  }

  @Test
  fun changeSavedLater_isShownWithoutReloading() = runTest {
    repository.seed("alice", chemo)
    val vm = viewModel()
    advanceUntilIdle()

    // E.g. corrected in the edit form, which returns to this screen
    val corrected = chemo.copy(prescribedBy = "Dr. Dubois")
    repository.updatePrescription("alice", corrected)
    advanceUntilIdle()

    assertEquals("Dr. Dubois", vm.uiState.value.prescription?.prescribedBy)
  }

  @Test
  fun deletedElsewhere_becomesNotFound() = runTest {
    repository.seed("alice", chemo)
    val vm = viewModel()
    advanceUntilIdle()

    repository.deletePrescription("alice", "chemo")
    advanceUntilIdle()

    assertEquals(PrescriptionsLoad.SHOWN, vm.uiState.value.load)
    assertNull(vm.uiState.value.prescription)
  }

  @Test
  fun readError_showsTheError_andRetryShowsThePrescription() = runTest {
    repository.seed("alice", chemo)
    repository.readError = IllegalStateException("no cache")
    val vm = viewModel()
    advanceUntilIdle()
    assertEquals(PrescriptionsLoad.FAILED, vm.uiState.value.load)

    repository.readError = null
    vm.load()
    assertEquals(PrescriptionsLoad.LOADING, vm.uiState.value.load)
    advanceUntilIdle()

    assertEquals(PrescriptionsLoad.SHOWN, vm.uiState.value.load)
    assertEquals(chemo, vm.uiState.value.prescription)
  }

  @Test
  fun readStoppedWhileShown_showsTheError() = runTest {
    repository.seed("alice", chemo)
    val vm = viewModel()
    advanceUntilIdle()

    repository.failRunningReads(IllegalStateException("access lost"))
    advanceUntilIdle()

    assertEquals(PrescriptionsLoad.FAILED, vm.uiState.value.load)
  }

  @Test
  fun retry_readsOnlyOnce() = runTest {
    repository.seed("alice", chemo)
    val vm = viewModel()
    advanceUntilIdle()

    vm.load()
    vm.load()
    advanceUntilIdle()

    assertEquals(1, repository.prescriptionObservers)
  }

  @Test
  fun signedOut_isNotSignedIn_notAnErrorNorNotFound() = runTest {
    repository.seed("alice", chemo)
    val vm = viewModel(auth = FakeAuthRepository())

    advanceUntilIdle()

    // Retrying can't sign the patient back in: no access, not an error to retry
    assertEquals(PrescriptionsLoad.NOT_SIGNED_IN, vm.uiState.value.load)
  }

  @Test
  fun unreadableUser_showsAnError() = runTest {
    val throwing =
        object : AuthRepository by FakeAuthRepository() {
          override val currentUser: AuthUser?
            get() = throw IllegalStateException("Firebase not initialized")

          override fun observeCurrentUser(): Flow<AuthUser?> = throw UnsupportedOperationException()
        }

    val vm = viewModel(auth = throwing)
    advanceUntilIdle()

    assertEquals(PrescriptionsLoad.FAILED, vm.uiState.value.load)
  }

  @Test
  fun defaultRepositories_canBeCreatedWithoutFirebase() {
    val viewModel = PrescriptionDetailViewModel("chemo")
    dispatcher.scheduler.advanceUntilIdle()
    assertEquals(PrescriptionsLoad.FAILED, viewModel.uiState.value.load)
  }

  @Test
  fun whileReadingAgain_keepsWhatWasShown_butNeverAfterAccessWasLost() {
    // Only a shown or loading prescription may stay while it is read again: losing the access
    // never turns back into the prescription, even if one were still held
    val cases =
        listOf(
            PrescriptionsLoad.SHOWN to chemo to PrescriptionsLoad.SHOWN,
            PrescriptionsLoad.SHOWN to null to PrescriptionsLoad.LOADING,
            PrescriptionsLoad.LOADING to chemo to PrescriptionsLoad.SHOWN,
            PrescriptionsLoad.LOADING to null to PrescriptionsLoad.LOADING,
            PrescriptionsLoad.FAILED to chemo to PrescriptionsLoad.FAILED,
            // The first read failed: a new read is under way, as on main (a spinner, not the error)
            PrescriptionsLoad.FAILED to null to PrescriptionsLoad.LOADING,
            PrescriptionsLoad.NOT_SHARED to chemo to PrescriptionsLoad.LOADING,
            PrescriptionsLoad.NO_ACCESS to chemo to PrescriptionsLoad.LOADING,
            PrescriptionsLoad.NOT_SIGNED_IN to chemo to PrescriptionsLoad.LOADING,
        )
    for ((before, expected) in cases) {
      val (load, prescription) = before
      val state = PrescriptionDetailUiState(prescription = prescription, load = load)
      assertEquals("$load with ${prescription?.id}", expected, state.loadWhileReading())
    }
  }

  // ----- Delete -----

  @Test
  fun canEditAndDelete_onlyAShownPrescription() {
    val shown = PrescriptionDetailUiState(prescription = chemo, load = PrescriptionsLoad.SHOWN)

    assertTrue(shown.canDelete)
    assertTrue(shown.canEdit)
    listOf(
            PrescriptionDetailUiState(),
            shown.copy(prescription = null),
            shown.copy(load = PrescriptionsLoad.FAILED),
            shown.copy(delete = DeletePhase.DELETING),
            shown.copy(delete = DeletePhase.DELETED),
        )
        .forEach {
          assertFalse("Delete in $it", it.canDelete)
          assertFalse("Edit in $it", it.canEdit)
        }
  }

  @Test
  fun requestDelete_asksForConfirmation_andDeletesNothing() = runTest {
    val vm = confirmingDelete()
    advanceUntilIdle()

    assertTrue(vm.uiState.value.isDeleteDialogShown)
    assertEquals(listOf(chemo), repository.prescriptionsOf("alice"))
  }

  @Test
  fun cancelDelete_closesTheConfirmation_andKeepsThePrescription() = runTest {
    val vm = confirmingDelete()

    vm.cancelDelete()
    advanceUntilIdle()

    assertFalse(vm.uiState.value.isDeleteDialogShown)
    assertEquals(chemo, vm.uiState.value.prescription)
    assertEquals(listOf(chemo), repository.prescriptionsOf("alice"))
  }

  @Test
  fun confirmDelete_deletesThePrescription_andTheScreenIsDone() = runTest {
    val vm = confirmingDelete()

    vm.confirmDelete()
    advanceUntilIdle()

    assertEquals(DeletePhase.DELETED, vm.uiState.value.delete)
    // Still shown, not "no longer exists", while the screen closes
    assertEquals(chemo, vm.uiState.value.prescription)
    assertEquals(emptyList<Prescription>(), repository.prescriptionsOf("alice"))
  }

  @Test
  fun confirmDelete_rejectedLaterByTheServer_bringsThePrescriptionBackAndTellsTheUser() = runTest {
    val rejectedWrites = RejectedWrites()
    val medications = FakeMedicationRepository(rejectedWrites = rejectedWrites)
    medications.seed("alice", chemo)
    medications.serverRejectsWrites = true
    val vm = viewModel(medications = medications)
    advanceUntilIdle()
    vm.requestDelete()

    vm.confirmDelete()
    advanceUntilIdle()

    // Done without waiting for the server
    assertEquals(DeletePhase.DELETED, vm.uiState.value.delete)
    assertEquals(emptyList<Prescription>(), medications.prescriptionsOf("alice"))
    assertEquals(0, rejectedWrites.unseen.value)

    medications.rejectPendingWrites()

    assertEquals(listOf(chemo), medications.prescriptionsOf("alice"))
    assertEquals(1, rejectedWrites.unseen.value)
  }

  @Test
  fun confirmDelete_withoutConfirmation_deletesNothing() = runTest {
    repository.seed("alice", chemo)
    val vm = viewModel()
    advanceUntilIdle()

    vm.confirmDelete()
    advanceUntilIdle()

    assertEquals(DeletePhase.IDLE, vm.uiState.value.delete)
    assertEquals(listOf(chemo), repository.prescriptionsOf("alice"))
  }

  @Test
  fun accessLostWhileConfirming_closesTheConfirmation_forGood() = runTest {
    val auth = signedIn()
    val vm = confirmingDelete(auth = auth)

    // The access briefly goes away, then comes back with the prescription
    auth.signOut()
    advanceUntilIdle()
    auth.signInWithGoogle("token")
    advanceUntilIdle()

    assertEquals(chemo, vm.uiState.value.prescription)
    assertEquals(DeletePhase.IDLE, vm.uiState.value.delete)
  }

  @Test
  fun requestDelete_isIgnoredWithoutAPrescription() = runTest {
    val vm = viewModel("missing")
    advanceUntilIdle()

    vm.requestDelete()

    assertEquals(DeletePhase.IDLE, vm.uiState.value.delete)
  }

  @Test
  fun deleteError_keepsThePrescriptionAndTheDialog_andRetryDeletes() = runTest {
    val vm = confirmingDelete()
    repository.writeError = IllegalStateException("refused")

    vm.confirmDelete()
    advanceUntilIdle()

    assertEquals(DeletePhase.FAILED, vm.uiState.value.delete)
    assertTrue(vm.uiState.value.isDeleteDialogShown)
    assertEquals(chemo, vm.uiState.value.prescription)

    repository.writeError = null
    vm.confirmDelete()
    advanceUntilIdle()

    assertEquals(DeletePhase.DELETED, vm.uiState.value.delete)
  }

  @Test
  fun deleteError_isClearedWhenTheDialogIsClosed() = runTest {
    val vm = confirmingDelete()
    repository.writeError = IllegalStateException("refused")
    vm.confirmDelete()
    advanceUntilIdle()

    vm.cancelDelete()
    vm.requestDelete()

    assertEquals(DeletePhase.CONFIRMING, vm.uiState.value.delete)
  }

  @Test
  fun signedOutBeforeConfirming_saysSoAndDeletesNothing() = runTest {
    val auth = signedIn()
    val vm = confirmingDelete(auth = auth)
    auth.signOut()

    vm.confirmDelete()
    advanceUntilIdle()

    // Signing out says so, closes the confirmation and deletes nothing
    assertEquals(PrescriptionsLoad.NOT_SIGNED_IN, vm.uiState.value.load)
    assertEquals(DeletePhase.IDLE, vm.uiState.value.delete)
    assertEquals(listOf(chemo), repository.prescriptionsOf("alice"))
  }

  @Test
  fun whileDeleting_theDialogCantBeClosedOrConfirmedAgain() = runTest {
    val deleted = CompletableDeferred<Unit>()
    var deletes = 0
    val slow =
        object : MedicationRepository by repository {
          override suspend fun deletePrescription(
              uid: String,
              id: String,
              notice: CircleNotification?,
          ) {
            deletes++
            deleted.await()
            repository.deletePrescription(uid, id, notice)
          }
        }
    val vm = confirmingDelete(medications = slow)

    vm.confirmDelete()
    advanceUntilIdle()
    assertEquals(DeletePhase.DELETING, vm.uiState.value.delete)
    assertTrue(vm.uiState.value.isDeleteDialogShown)
    vm.cancelDelete()
    vm.confirmDelete()
    advanceUntilIdle()
    assertEquals(DeletePhase.DELETING, vm.uiState.value.delete)
    assertEquals(1, deletes)

    deleted.complete(Unit)
    advanceUntilIdle()

    assertEquals(DeletePhase.DELETED, vm.uiState.value.delete)
  }

  @Test
  fun deletedElsewhereWhileConfirming_closesTheConfirmation() = runTest {
    val vm = confirmingDelete()

    repository.deletePrescription("alice", "chemo")
    advanceUntilIdle()

    assertFalse(vm.uiState.value.isDeleteDialogShown)
    assertEquals(PrescriptionsLoad.SHOWN, vm.uiState.value.load)
    assertNull(vm.uiState.value.prescription)
  }

  @Test
  fun readErrorWhileConfirming_closesTheConfirmation() = runTest {
    val vm = confirmingDelete()

    repository.failRunningReads(IllegalStateException("access lost"))
    advanceUntilIdle()

    assertEquals(PrescriptionsLoad.FAILED, vm.uiState.value.load)
    assertFalse(vm.uiState.value.isDeleteDialogShown)
  }

  // ----- Caregiver mode -----

  private fun caregiverViewModel(vararg shared: CarePermission) =
      PrescriptionDetailViewModel(
          "chemo",
          signedIn("caregiver"),
          repository,
          patientUid = "patient",
          resolveSection = followedPatientAccess(*shared),
      )

  @Test
  fun caregiver_prescriptionsShared_showsThePatients_readOnly() {
    repository.seed("patient", chemo)

    val viewModel = caregiverViewModel(CarePermission.PRESCRIPTIONS)
    dispatcher.scheduler.advanceUntilIdle()

    assertEquals(chemo, viewModel.uiState.value.prescription)
    assertFalse(viewModel.uiState.value.canEdit)
    assertFalse(viewModel.uiState.value.canDelete)
  }

  @Test
  fun caregiver_prescriptionsNotShared_isNotShared_notNotFound() {
    repository.seed("patient", chemo)

    val viewModel = caregiverViewModel(CarePermission.SYMPTOMS)
    dispatcher.scheduler.advanceUntilIdle()

    assertEquals(PrescriptionsLoad.NOT_SHARED, viewModel.uiState.value.load)
  }

  /** A caregiver's view of "patient"'s prescription, while [patient] changes the access. */
  private fun followedViewModel(patient: FollowedPatient) =
      PrescriptionDetailViewModel(
          "chemo",
          patient.auth,
          repository,
          patientUid = "patient",
          resolveSection = patient.sectionAccess,
      )

  @Test
  fun caregiver_accessUnknownAgain_hidesThePrescription() {
    val patient = FollowedPatient(CarePermission.PRESCRIPTIONS)
    repository.seed("patient", chemo)
    val viewModel = followedViewModel(patient)
    dispatcher.scheduler.advanceUntilIdle()
    assertEquals(chemo, viewModel.uiState.value.prescription)

    // e.g. the membership now only comes from the cache, and the server hasn't confirmed it
    patient.isUnconfirmed()
    dispatcher.scheduler.advanceUntilIdle()

    assertNull(viewModel.uiState.value.prescription)
    assertEquals(PrescriptionsLoad.LOADING, viewModel.uiState.value.load)
  }

  @Test
  fun caregiver_removedFromTheCircle_hasNoAccess_notAnError() {
    val patient = FollowedPatient(CarePermission.PRESCRIPTIONS)
    repository.seed("patient", chemo)
    val viewModel = followedViewModel(patient)
    dispatcher.scheduler.advanceUntilIdle()

    patient.removesTheCaregiver()
    dispatcher.scheduler.advanceUntilIdle()

    assertEquals(PrescriptionsLoad.NO_ACCESS, viewModel.uiState.value.load)
    assertNull(viewModel.uiState.value.prescription)
  }

  @Test
  fun caregiver_signingOut_isNotSignedIn_notRemovedFromTheCircle() {
    val patient = FollowedPatient(CarePermission.PRESCRIPTIONS)
    repository.seed("patient", chemo)
    val viewModel = followedViewModel(patient)
    dispatcher.scheduler.advanceUntilIdle()

    // Still in the circle: they signed out, nobody removed them
    patient.auth.signOut()
    dispatcher.scheduler.advanceUntilIdle()

    assertEquals(PrescriptionsLoad.NOT_SIGNED_IN, viewModel.uiState.value.load)
    assertNull(viewModel.uiState.value.prescription)
  }

  @Test
  fun caregiver_readRefusedOnceShared_isAnErrorOnly_notNotShared() {
    val patient = FollowedPatient(CarePermission.SYMPTOMS)
    repository.seed("patient", chemo)
    val viewModel = followedViewModel(patient)
    dispatcher.scheduler.advanceUntilIdle()
    assertEquals(PrescriptionsLoad.NOT_SHARED, viewModel.uiState.value.load)

    repository.readError = IllegalStateException("Permission denied")
    patient.shares(CarePermission.PRESCRIPTIONS)
    dispatcher.scheduler.advanceUntilIdle()

    assertEquals(PrescriptionsLoad.FAILED, viewModel.uiState.value.load)
  }

  @Test
  fun addedByACaregiver_followsARename_andKeepsTheStoredNameOnceTheyLeave() = runTest {
    repository.seed(
        "alice",
        chemo.copy(
            addedBy = "caregiver",
            addedByName = "Sam",
            confirmation = PrescriptionConfirmation.PENDING,
        ),
    )
    val circle = FakeCareCircleRepository()
    fun named(firstName: String) =
        circle.setMembers(
            "alice",
            listOf(CareCircleMember(uid = "caregiver", firstName = firstName)),
        )
    named("Samuel")
    val viewModel =
        PrescriptionDetailViewModel("chemo", signedIn(), repository, careCircleRepository = circle)
    advanceUntilIdle()

    // Renamed while the detail is open, then removed from the circle
    val steps =
        listOf({ named("Sammy") } to "Sammy", { circle.setMembers("alice", emptyList()) } to "Sam")
    assertEquals("Samuel", viewModel.uiState.value.prescription?.addedByName)
    for ((change, name) in steps) {
      change()
      advanceUntilIdle()
      assertEquals(name, viewModel.uiState.value.prescription?.addedByName)
    }
    assertEquals(
        PrescriptionConfirmation.PENDING,
        viewModel.uiState.value.prescription?.confirmation,
    )
  }

  /** A patient who permits changes to prescriptions, using the shared caregiver fixture. */
  private fun editablePatient() =
      FollowedPatient(
          CarePermission.PRESCRIPTIONS,
          canAdd = setOf(CarePermission.PRESCRIPTIONS),
          canEditAndDelete = setOf(CarePermission.PRESCRIPTIONS),
      )

  @Test
  fun caregiverAllowedToChange_deletesOnlyThePatientsPrescriptionAfterConfirmation() = runTest {
    val patient = editablePatient()
    repository.seed("patient", chemo)
    repository.seed("caregiver", chemo)
    val vm = followedViewModel(patient)
    advanceUntilIdle()
    assertTrue(vm.uiState.value.canEdit)
    vm.requestDelete()
    vm.cancelDelete()
    assertEquals(listOf(chemo), repository.prescriptionsOf("patient"))
    vm.requestDelete()
    vm.confirmDelete()
    advanceUntilIdle()
    assertEquals(DeletePhase.DELETED, vm.uiState.value.delete)
    assertTrue(repository.prescriptionsOf("patient").isEmpty())
    assertEquals(listOf(chemo), repository.prescriptionsOf("caregiver"))
  }

  @Test
  fun caregiversDeletion_tellsThePatient_signedWithTheirProfileName_andThePatientsTellsNobody() =
      runTest {
        val patient = editablePatient()
        repository.seed("patient", chemo)
        val vm =
            PrescriptionDetailViewModel(
                "chemo",
                patient.auth,
                repository,
                patientUid = "patient",
                resolveSection = patient.sectionAccess,
                profileRepository = patient.profiles,
            )
        advanceUntilIdle()
        vm.requestDelete()
        vm.confirmDelete()
        advanceUntilIdle()

        val (patientUid, notice) = repository.deletionNotices.single()
        assertEquals("patient", patientUid)
        assertEquals("chemo", notice.itemId)
        assertEquals("caregiver", notice.actorUid)
        assertEquals("Sam", notice.actorFirstName)

        // The patient deleting their own tells nobody
        confirmingDelete().confirmDelete()
        advanceUntilIdle()
        assertTrue(repository.prescriptionsOf("alice").isEmpty())
        assertEquals(1, repository.deletionNotices.size)
      }

  @Test
  fun permissionRevokedWhileConfirming_closesDialogAndCannotReopenAfterRegrant() = runTest {
    val patient = editablePatient()
    repository.seed("patient", chemo)
    val vm = followedViewModel(patient)
    advanceUntilIdle()
    vm.requestDelete()
    patient.shares(CarePermission.PRESCRIPTIONS)
    advanceUntilIdle()
    assertFalse(vm.uiState.value.canEdit)
    assertFalse(vm.uiState.value.isDeleteDialogShown)
    vm.confirmDelete()
    advanceUntilIdle()
    assertEquals(listOf(chemo), repository.prescriptionsOf("patient"))
    patient.shares(
        CarePermission.PRESCRIPTIONS,
        canAdd = setOf(CarePermission.PRESCRIPTIONS),
        canEditAndDelete = setOf(CarePermission.PRESCRIPTIONS),
    )
    advanceUntilIdle()
    assertTrue(vm.uiState.value.canEdit)
    assertEquals(DeletePhase.IDLE, vm.uiState.value.delete)
  }

  @Test
  fun caregiverDeleteFailureAllowsRetry_andLaterServerRejectionRestoresPrescription() = runTest {
    val patient = editablePatient()
    repository.seed("patient", chemo)
    val vm = followedViewModel(patient)
    advanceUntilIdle()
    vm.requestDelete()
    repository.writeError = IllegalStateException("local failure")
    vm.confirmDelete()
    advanceUntilIdle()
    assertEquals(DeletePhase.FAILED, vm.uiState.value.delete)
    assertTrue(vm.uiState.value.isDeleteDialogShown)
    repository.writeError = null
    repository.serverRejectsWrites = true
    vm.confirmDelete()
    advanceUntilIdle()
    assertEquals(DeletePhase.DELETED, vm.uiState.value.delete)
    repository.rejectPendingWrites()
    assertEquals(listOf(chemo), repository.prescriptionsOf("patient"))
  }

  @Test
  fun editorNameFollowsCircleRename_andFallsBackToStoredNameAfterRemoval() = runTest {
    val circles = FakeCareCircleRepository()
    repository.seed("alice", chemo.copy(editedBy = "sam", editedByName = "Stored"))
    circles.setMembers("alice", listOf(CareCircleMember(uid = "sam", firstName = "Sophie")))
    val vm =
        PrescriptionDetailViewModel(
            "chemo",
            signedIn(),
            repository,
            careCircleRepository = circles,
        )
    advanceUntilIdle()
    assertEquals("Sophie", vm.uiState.value.prescription?.editedByName)
    circles.setMembers("alice", emptyList())
    advanceUntilIdle()
    assertEquals("Stored", vm.uiState.value.prescription?.editedByName)
  }

  @Test
  fun permissionReloadDisablesActionsBeforeTheReplacementReadArrives() = runTest {
    val patient = editablePatient()
    repository.seed("patient", chemo)
    val gate = CompletableDeferred<Unit>()
    var reads = 0
    val delayed =
        object : MedicationRepository by repository {
          override fun observePrescription(uid: String, id: String): Flow<Prescription?> = flow {
            if (++reads > 1) gate.await()
            emitAll(repository.observePrescription(uid, id))
          }
        }
    val vm =
        PrescriptionDetailViewModel(
            "chemo",
            patient.auth,
            delayed,
            patientUid = "patient",
            resolveSection = patient.sectionAccess,
        )
    advanceUntilIdle()
    vm.requestDelete()
    patient.shares(CarePermission.PRESCRIPTIONS)
    advanceUntilIdle()
    assertFalse(vm.uiState.value.canEdit)
    assertFalse(vm.uiState.value.isDeleteDialogShown)
    vm.confirmDelete()
    assertEquals(listOf(chemo), repository.prescriptionsOf("patient"))
    gate.complete(Unit)
    advanceUntilIdle()
    assertFalse(vm.uiState.value.canEdit)
  }

  @Test
  fun accountChangedAfterDeletion_doesNotLeaveTheDialogDeleting() = runTest {
    val patient = editablePatient()
    repository.seed("patient", chemo)
    // Hold completion after the write to reproduce an account change during deletion.
    val completed = CompletableDeferred<Unit>()
    val delayed =
        object : MedicationRepository by repository {
          override suspend fun deletePrescription(
              uid: String,
              id: String,
              notice: CircleNotification?,
          ) {
            repository.deletePrescription(uid, id, notice)
            completed.await()
          }
        }
    val vm =
        PrescriptionDetailViewModel(
            "chemo",
            patient.auth,
            delayed,
            patientUid = "patient",
            resolveSection = patient.sectionAccess,
        )
    advanceUntilIdle()
    vm.requestDelete()
    vm.confirmDelete()
    advanceUntilIdle()
    assertTrue(repository.prescriptionsOf("patient").isEmpty())
    assertEquals(DeletePhase.DELETING, vm.uiState.value.delete)
    patient.auth.signOut()
    completed.complete(Unit)
    advanceUntilIdle()
    assertEquals(DeletePhase.DELETED, vm.uiState.value.delete)
  }
}
