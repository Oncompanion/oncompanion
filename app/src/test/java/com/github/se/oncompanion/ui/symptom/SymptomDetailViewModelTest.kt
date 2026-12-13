// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import android.os.Looper
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.domain.carecircle.FollowedPatient
import com.github.se.oncompanion.domain.carecircle.followedPatientAccess
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CareCircleMember
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.FakeCareCircleRepository
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.model.symptom.FakeSymptomRepository
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomRepository
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.auth.signedIn
import com.github.se.oncompanion.ui.common.DeletePhase
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

// Robolectric provides the main dispatcher used by viewModelScope
/** Tests of [SymptomDetailViewModel]. */
@RunWith(AndroidJUnit4::class)
class SymptomDetailViewModelTest {

  private val repository = FakeSymptomRepository()

  private val fatigue =
      SymptomEntry(
          id = "s1",
          types = listOf(SymptomType.FATIGUE),
          intensity = 7,
          occurredAt = Instant.parse("2026-10-05T08:00:00Z"),
          notes = "After the walk",
      )

  private fun viewModel(
      id: String = "s1",
      auth: AuthRepository = signedIn(),
      symptoms: SymptomRepository = repository,
  ) = SymptomDetailViewModel(id, auth, symptoms, careCircleRepository = circle)

  /** The signed-in patient's care circle. */
  private val circle = FakeCareCircleRepository()

  /** A ViewModel showing [fatigue], with the deletion confirmation open. */
  private fun confirmingDelete(
      auth: AuthRepository = signedIn(),
      symptoms: SymptomRepository = repository,
  ): SymptomDetailViewModel {
    repository.seed("alice", fatigue)
    return viewModel(auth = auth, symptoms = symptoms).apply { requestDelete() }
  }

  @Test
  fun existingEntry_isLoaded() {
    repository.seed("alice", fatigue)

    val state = viewModel().uiState.value

    assertEquals(fatigue, state.entry)
    assertFalse(state.isLoading)
    assertFalse(state.hasError)
    assertFalse(state.isNotFound)
  }

  @Test
  fun missingEntry_isNotFound() {
    val state = viewModel("missing").uiState.value

    assertNull(state.entry)
    assertTrue(state.isNotFound)
  }

  @Test
  fun anotherUsersEntry_isNotFound() {
    repository.seed("bob", fatigue)

    assertTrue(viewModel().uiState.value.isNotFound)
  }

  @Test
  fun loading_isNeitherNotFoundNorError() {
    val loading = SymptomDetailUiState()

    assertTrue(loading.isLoading)
    assertFalse(loading.isNotFound)
    assertFalse(loading.copy(isLoading = false, hasError = true).isNotFound)
  }

  @Test
  fun canDelete_onlyAShownEntry() {
    val shown = SymptomDetailUiState(entry = fatigue, isLoading = false)

    assertTrue(shown.canDelete)
    assertFalse(SymptomDetailUiState().canDelete)
    assertFalse(shown.copy(entry = null).canDelete)
    assertFalse(shown.copy(hasError = true).canDelete)
    assertFalse(shown.copy(delete = DeletePhase.DELETING).canDelete)
    assertFalse(shown.copy(delete = DeletePhase.DELETED).canDelete)
  }

  @Test
  fun loadError_showsTheError_andRetryLoads() {
    repository.seed("alice", fatigue)
    repository.observeError = IllegalStateException("no cache")
    val vm = viewModel()
    assertTrue(vm.uiState.value.hasError)
    assertFalse(vm.uiState.value.isNotFound)

    repository.observeError = null
    vm.load()

    assertFalse(vm.uiState.value.hasError)
    assertEquals(fatigue, vm.uiState.value.entry)
  }

  @Test
  fun signedOut_showsAnError() {
    repository.seed("alice", fatigue)

    val state = viewModel(auth = FakeAuthRepository()).uiState.value

    assertTrue(state.hasError)
    assertFalse(state.isLoading)
  }

  @Test
  fun unreadableUser_showsAnError() {
    val throwing =
        object : AuthRepository by FakeAuthRepository() {
          override val currentUser: AuthUser?
            get() = throw IllegalStateException("Firebase not initialized")

          override fun observeCurrentUser(): Flow<AuthUser?> = throw UnsupportedOperationException()
        }

    assertTrue(viewModel(auth = throwing).uiState.value.hasError)
  }

  @Test
  fun defaultRepositories_canBeCreatedWithoutFirebase() {
    assertTrue(SymptomDetailViewModel("s1").uiState.value.hasError)
  }

  // ----- Delete -----

  @Test
  fun requestDelete_asksForConfirmation_andDeletesNothing() {
    val vm = confirmingDelete()

    assertEquals(DeletePhase.CONFIRMING, vm.uiState.value.delete)
    assertEquals(listOf(fatigue), repository.symptoms("alice"))
  }

  @Test
  fun cancelDelete_closesTheConfirmation_andKeepsTheEntry() {
    val vm = confirmingDelete()

    vm.cancelDelete()

    assertEquals(DeletePhase.IDLE, vm.uiState.value.delete)
    assertEquals(fatigue, vm.uiState.value.entry)
    assertEquals(listOf(fatigue), repository.symptoms("alice"))
  }

  @Test
  fun confirmDelete_deletesTheEntry_andTheScreenIsDone() {
    val vm = confirmingDelete()

    vm.confirmDelete()

    val state = vm.uiState.value
    assertTrue(repository.symptoms("alice").isEmpty())
    assertEquals(DeletePhase.DELETED, state.delete)
    // Still shows the entry until the screen closes, not "no longer exists"
    assertEquals(fatigue, state.entry)
    assertFalse(state.isNotFound)
    assertFalse(state.canDelete)
  }

  @Test
  fun confirmDelete_rejectedLaterByTheServer_bringsTheEntryBackAndTellsTheUser() {
    val rejectedWrites = RejectedWrites()
    val symptoms = FakeSymptomRepository(rejectedWrites = rejectedWrites)
    symptoms.seed("alice", fatigue)
    symptoms.serverRejectsWrites = true
    val vm = viewModel(symptoms = symptoms).apply { requestDelete() }

    vm.confirmDelete()

    // Done without waiting for the server
    assertEquals(DeletePhase.DELETED, vm.uiState.value.delete)
    assertTrue(symptoms.symptoms("alice").isEmpty())
    assertEquals(0, rejectedWrites.unseen.value)

    symptoms.rejectPendingWrites()

    assertEquals(listOf(fatigue), symptoms.symptoms("alice"))
    assertEquals(1, rejectedWrites.unseen.value)
  }

  @Test
  fun confirmDelete_withoutConfirmation_deletesNothing() {
    repository.seed("alice", fatigue)
    val vm = viewModel()

    vm.confirmDelete()

    assertEquals(DeletePhase.IDLE, vm.uiState.value.delete)
    assertEquals(listOf(fatigue), repository.symptoms("alice"))
  }

  @Test
  fun requestDelete_isIgnoredWithoutAnEntry() {
    val notFound = viewModel("missing")
    notFound.requestDelete()
    assertEquals(DeletePhase.IDLE, notFound.uiState.value.delete)

    repository.observeError = IllegalStateException("no cache")
    val error = viewModel()
    error.requestDelete()
    assertEquals(DeletePhase.IDLE, error.uiState.value.delete)
  }

  @Test
  fun deleteError_keepsTheEntryAndTheDialog_andRetryDeletes() {
    val vm = confirmingDelete()
    repository.writeError = IllegalStateException("rejected")

    vm.confirmDelete()

    var state = vm.uiState.value
    assertEquals(DeletePhase.FAILED, state.delete)
    // No loading state in between: the dialog stays open with the error
    assertFalse(state.isLoading)
    assertTrue(state.isDeleteDialogShown)
    assertEquals(fatigue, state.entry)
    assertEquals(listOf(fatigue), repository.symptoms("alice"))

    repository.writeError = null
    vm.confirmDelete()

    state = vm.uiState.value
    assertEquals(DeletePhase.DELETED, state.delete)
    assertTrue(repository.symptoms("alice").isEmpty())
  }

  @Test
  fun deleteError_isClearedWhenTheDialogIsClosed() {
    val vm = confirmingDelete()
    repository.writeError = IllegalStateException("rejected")
    vm.confirmDelete()

    vm.cancelDelete()
    vm.requestDelete()

    assertEquals(DeletePhase.CONFIRMING, vm.uiState.value.delete)
  }

  @Test
  fun signedOutBeforeConfirming_showsTheErrorAndDeletesNothing() {
    val auth = signedIn()
    val vm = confirmingDelete(auth = auth)
    auth.signOut()
    shadowOf(Looper.getMainLooper()).idle()

    vm.confirmDelete()

    // Signing out shows the error right away, and the symptom can't be deleted anymore
    assertTrue(vm.uiState.value.hasError)
    assertFalse(vm.uiState.value.canDelete)
    assertEquals(DeletePhase.IDLE, vm.uiState.value.delete)
    assertEquals(listOf(fatigue), repository.symptoms("alice"))
  }

  @Test
  fun whileDeleting_theDialogCantBeClosedOrConfirmedAgain() {
    val deleted = CompletableDeferred<Unit>()
    var deletes = 0
    val slow =
        object : SymptomRepository by repository {
          override suspend fun deleteSymptom(uid: String, id: String, notice: CircleNotification?) {
            deletes++
            deleted.await()
            repository.deleteSymptom(uid, id)
          }
        }
    val vm = confirmingDelete(symptoms = slow)

    vm.confirmDelete()
    assertEquals(DeletePhase.DELETING, vm.uiState.value.delete)
    assertFalse(vm.uiState.value.canDelete)
    vm.cancelDelete()
    vm.confirmDelete()
    assertEquals(DeletePhase.DELETING, vm.uiState.value.delete)
    assertEquals(1, deletes)

    deleted.complete(Unit)
    shadowOf(Looper.getMainLooper()).idle()

    assertEquals(DeletePhase.DELETED, vm.uiState.value.delete)
  }

  @Test
  fun deleteDialog_isShownOnlyWhileDeleteCanDoSomething() {
    val confirming =
        SymptomDetailUiState(
            entry = fatigue,
            isLoading = false,
            delete = DeletePhase.CONFIRMING,
        )

    assertTrue(confirming.isDeleteDialogShown)
    assertTrue(confirming.copy(delete = DeletePhase.DELETING).isDeleteDialogShown)
    assertFalse(confirming.copy(delete = DeletePhase.IDLE).isDeleteDialogShown)
    assertFalse(confirming.copy(entry = null).isDeleteDialogShown)
    assertFalse(confirming.copy(isLoading = true).isDeleteDialogShown)
    assertFalse(confirming.copy(hasError = true).isDeleteDialogShown)
  }

  @Test
  fun entryDeletedElsewhereWhileConfirming_closesTheConfirmation() {
    val vm = confirmingDelete()

    // Deleted on another device
    runBlocking { repository.deleteSymptom("alice", "s1") }
    shadowOf(Looper.getMainLooper()).idle()

    var state = vm.uiState.value
    assertTrue(state.isNotFound)
    assertEquals(DeletePhase.IDLE, state.delete)
    assertFalse(state.isDeleteDialogShown)

    // Coming back (e.g. the deletion was rolled back) doesn't reopen the dialog
    repository.seed("alice", fatigue)
    shadowOf(Looper.getMainLooper()).idle()
    state = vm.uiState.value
    assertEquals(fatigue, state.entry)
    assertFalse(state.isDeleteDialogShown)
  }

  @Test
  fun loadErrorAfterAFailedDelete_closesTheConfirmation() {
    val vm = confirmingDelete()
    repository.writeError = IllegalStateException("rejected")
    repository.observeError = IllegalStateException("no cache")

    vm.confirmDelete()

    val state = vm.uiState.value
    assertTrue(state.hasError)
    assertEquals(DeletePhase.IDLE, state.delete)
    assertFalse(state.isDeleteDialogShown)
  }

  @Test
  fun accessLostWhileConfirming_closesTheConfirmation_forGood() {
    val auth = signedIn()
    val vm = confirmingDelete(auth = auth)

    // The access briefly goes away, then comes back with the symptom
    auth.signOut()
    shadowOf(Looper.getMainLooper()).idle()
    runBlocking { auth.signInWithGoogle("token") }
    shadowOf(Looper.getMainLooper()).idle()

    assertEquals(fatigue, vm.uiState.value.entry)
    assertEquals(DeletePhase.IDLE, vm.uiState.value.delete)
  }

  // ----- Caregiver mode -----

  private fun caregiverViewModel(vararg shared: CarePermission) =
      SymptomDetailViewModel(
          "s1",
          signedIn("caregiver"),
          repository,
          patientUid = "patient",
          resolveSection = followedPatientAccess(*shared),
      )

  @Test
  fun caregiver_symptomsShared_showsThePatientsSymptom_readOnly() {
    repository.seed("patient", fatigue)

    val state = caregiverViewModel(CarePermission.SYMPTOMS).uiState.value

    assertEquals(fatigue, state.entry)
    assertFalse(state.canEdit)
    assertFalse(state.canDelete)
  }

  @Test
  fun caregiver_symptomsNotShared_isNotShared_notNotFound() {
    repository.seed("patient", fatigue)

    val state = caregiverViewModel(CarePermission.PLANNING).uiState.value

    assertTrue(state.isNotShared)
    assertNull(state.entry)
    assertFalse(state.isNotFound)
    assertFalse(state.hasError)
  }

  /** A caregiver's view of "patient"'s symptom, while [patient] changes the access. */
  private fun followedViewModel(
      patient: FollowedPatient,
      symptoms: SymptomRepository = repository,
  ) =
      SymptomDetailViewModel(
          "s1",
          patient.auth,
          symptoms,
          patientUid = "patient",
          resolveSection = patient.sectionAccess,
          careCircleRepository = patient.circle,
          profileRepository = patient.profiles,
      )

  @Test
  fun caregiver_accessUnknownAgain_hidesTheSymptom() {
    val patient = FollowedPatient(CarePermission.SYMPTOMS)
    repository.seed("patient", fatigue)
    val vm = followedViewModel(patient)
    assertEquals(fatigue, vm.uiState.value.entry)

    // e.g. the membership now only comes from the cache, and the server hasn't confirmed it
    patient.isUnconfirmed()
    shadowOf(Looper.getMainLooper()).idle()

    val state = vm.uiState.value
    assertNull(state.entry)
    assertNull(state.addedByName)
    assertTrue(state.isLoading)
    assertFalse(state.canEdit)
  }

  @Test
  fun caregiver_readRefusedOnceShared_isAnErrorOnly_notNotShared() {
    val patient = FollowedPatient(CarePermission.PLANNING)
    repository.seed("patient", fatigue)
    val vm = followedViewModel(patient)
    assertTrue(vm.uiState.value.isNotShared)

    repository.observeError = IllegalStateException("Permission denied")
    patient.shares(CarePermission.SYMPTOMS)
    shadowOf(Looper.getMainLooper()).idle()

    assertTrue(vm.uiState.value.hasError)
    assertFalse(vm.uiState.value.isNotShared)
  }

  // ----- Who added the symptom -----

  /** Added by "bob", whose own profile says "Bob". */
  private val addedByBob = fatigue.copy(addedBy = "bob", addedByName = "Bob")

  @Test
  fun patient_seesTheNameTheyGaveTheMember_untilTheyAreRemoved() {
    repository.seed("alice", addedByBob)
    circle.setMembers("alice", listOf(CareCircleMember(uid = "bob", firstName = "Robert")))
    val vm = viewModel()
    // The stored name shows first, then the circle's once it is read
    shadowOf(Looper.getMainLooper()).idle()

    assertEquals("Robert", vm.uiState.value.addedByName)
    circle.setMembers("alice", emptyList())
    shadowOf(Looper.getMainLooper()).idle()
    assertEquals("Bob", vm.uiState.value.addedByName)
  }

  @Test
  fun patient_circleNeverAnswers_stillSeesTheSymptom_withTheStoredName() {
    // Offline, a circle never read on this device may not answer at all
    repository.seed("alice", addedByBob)
    circle.membersNeverAnswer = true

    val vm = viewModel()

    assertEquals(addedByBob, vm.uiState.value.entry)
    assertEquals("Bob", vm.uiState.value.addedByName)
  }

  @Test
  fun caregiver_seesTheStoredName_neverWhatThePatientCallsThem() {
    val patient = FollowedPatient(CarePermission.SYMPTOMS)
    // The patient calls the caregiver "Sam" in their circle; the symptom stored "Bob"
    repository.seed("patient", addedByBob.copy(addedBy = "caregiver"))

    val vm =
        SymptomDetailViewModel(
            "s1",
            patient.auth,
            repository,
            patientUid = "patient",
            resolveSection = patient.sectionAccess,
            careCircleRepository = patient.circle,
        )

    assertEquals("Bob", vm.uiState.value.addedByName)
  }

  // ----- A caregiver the patient lets edit and delete -----

  /** "caregiver" follows "patient", who lets them add to, edit and delete in Symptoms. */
  private fun allowedCaregiver() =
      FollowedPatient(
          CarePermission.SYMPTOMS,
          canAdd = setOf(CarePermission.SYMPTOMS),
          canEditAndDelete = setOf(CarePermission.SYMPTOMS),
      )

  private fun idle() = shadowOf(Looper.getMainLooper()).idle()

  @Test
  fun allowedCaregiver_deletesThePatientsSymptom_afterConfirming() {
    repository.seed("patient", fatigue)
    val vm = followedViewModel(allowedCaregiver())
    assertTrue(vm.uiState.value.canDelete)

    vm.requestDelete()
    assertEquals(listOf(fatigue), repository.symptoms("patient"))
    vm.confirmDelete()
    idle()

    assertEquals(DeletePhase.DELETED, vm.uiState.value.delete)
    assertTrue(repository.symptoms("patient").isEmpty())
  }

  @Test
  fun caregiversDeletion_tellsThePatient_whatAndWhen_signedWithTheirProfileName() {
    val named = fatigue.copy(types = listOf(SymptomType.OTHER, SymptomType.NAUSEA))
    val entries =
        listOf(
            // Its types in the order stored, then the name of "Other", always last
            named.copy(otherName = "Hiccups") to listOf("OTHER", "NAUSEA", "Hiccups"),
            named.copy(otherName = null) to listOf("OTHER", "NAUSEA", ""),
            fatigue to listOf("FATIGUE"),
        )
    for ((entry, title) in entries) {
      repository.deletionNotices.clear()
      repository.seed("patient", entry)
      val vm = followedViewModel(allowedCaregiver())
      vm.requestDelete()
      vm.confirmDelete()
      idle()

      assertEquals(DeletePhase.DELETED, vm.uiState.value.delete)
      val (patientUid, notice) = repository.deletionNotices.single()
      assertEquals("patient", patientUid)
      assertEquals(NotificationKind.SYMPTOM_DELETED, notice.kind)
      assertEquals("s1", notice.itemId)
      assertEquals("caregiver", notice.actorUid)
      assertEquals("Sam", notice.actorFirstName)
      assertEquals(title, notice.title)
      assertEquals(entry.occurredAt, notice.date)
    }
  }

  @Test
  fun caregiversDeletion_ofASymptomAlreadyGoneFromThePhone_writesNothing() {
    repository.seed("patient", fatigue)
    var gone = false
    // The page still shows it, but the phone no longer has it when the deletion reads it
    val symptoms =
        object : SymptomRepository by repository {
          override fun observeSymptom(uid: String, id: String): Flow<SymptomEntry?> =
              if (gone) flowOf(null) else repository.observeSymptom(uid, id)
        }
    val vm = followedViewModel(allowedCaregiver(), symptoms)
    vm.requestDelete()
    gone = true
    vm.confirmDelete()
    idle()

    assertEquals(listOf(fatigue), repository.symptoms("patient"))
    assertTrue(repository.deletionNotices.isEmpty())
  }

  @Test
  fun patientsOwnDeletion_tellsNobody() {
    confirmingDelete().confirmDelete()
    idle()

    assertTrue(repository.symptoms("alice").isEmpty())
    assertTrue(repository.deletionNotices.isEmpty())
  }

  /** A delete result from lost access cannot reopen a dialog or navigate away. */
  @Test
  fun caregiverDeleteResultAfterRevocationIsIgnored() {
    for (fail in listOf(false, true)) {
      repository.seed("patient", fatigue)
      val patient = allowedCaregiver()
      val release = CompletableDeferred<Unit>()
      val slow =
          object : SymptomRepository by repository {
            override suspend fun deleteSymptom(
                uid: String,
                id: String,
                notice: CircleNotification?,
            ) {
              release.await()
              if (fail) error("Write failed")
            }
          }
      val vm = followedViewModel(patient, slow)
      vm.requestDelete()
      vm.confirmDelete()
      assertEquals(DeletePhase.DELETING, vm.uiState.value.delete)

      patient.removesTheCaregiver()
      idle()
      release.complete(Unit)
      idle()
      assertEquals(DeletePhase.IDLE, vm.uiState.value.delete)
      assertNull(vm.uiState.value.entry)
    }
  }

  @Test
  fun caregiverDeletionFails_keepsTheDialog_untilThePatientTurnsTheSwitchOff() {
    repository.seed("patient", fatigue)
    val patient = allowedCaregiver()
    val vm = followedViewModel(patient)
    repository.writeError = IllegalStateException("rejected")

    vm.requestDelete()
    vm.confirmDelete()
    idle()
    assertEquals(DeletePhase.FAILED, vm.uiState.value.delete)
    assertTrue(vm.uiState.value.isDeleteDialogShown)

    // The switch off: no more Delete, and the dialog closes
    patient.shares(CarePermission.SYMPTOMS, canAdd = setOf(CarePermission.SYMPTOMS))
    idle()
    assertFalse(vm.uiState.value.canDelete)
    assertFalse(vm.uiState.value.isDeleteDialogShown)
    repository.writeError = null
    vm.confirmDelete()
    idle()
    assertEquals(listOf(fatigue), repository.symptoms("patient"))
  }

  @Test
  fun switchTurnedOffThenOnAgain_whileTheDialogIsOpen_doesntReopenIt() {
    // Asking to confirm, or after a failed deletion
    for (fails in listOf(false, true)) {
      repository.seed("patient", fatigue)
      val patient = allowedCaregiver()
      val vm = followedViewModel(patient)
      repository.writeError = if (fails) IllegalStateException("rejected") else null
      vm.requestDelete()
      if (fails) vm.confirmDelete()
      idle()
      assertTrue("fails=$fails", vm.uiState.value.isDeleteDialogShown)

      patient.shares(CarePermission.SYMPTOMS, canAdd = setOf(CarePermission.SYMPTOMS))
      idle()
      assertEquals("fails=$fails", DeletePhase.IDLE, vm.uiState.value.delete)
      patient.shares(
          CarePermission.SYMPTOMS,
          canAdd = setOf(CarePermission.SYMPTOMS),
          canEditAndDelete = setOf(CarePermission.SYMPTOMS),
      )
      idle()

      assertTrue("fails=$fails", vm.uiState.value.canDelete)
      assertFalse("fails=$fails", vm.uiState.value.isDeleteDialogShown)
      repository.writeError = null
    }
  }

  @Test
  fun caregiverWithoutTheSwitch_cantDelete() {
    repository.seed("patient", fatigue)
    val vm =
        followedViewModel(
            FollowedPatient(CarePermission.SYMPTOMS, canAdd = setOf(CarePermission.SYMPTOMS))
        )

    vm.requestDelete()
    vm.confirmDelete()
    idle()

    assertFalse(vm.uiState.value.canEdit)
    assertEquals(listOf(fatigue), repository.symptoms("patient"))
  }

  @Test
  fun editedByACaregiver_thePatientSeesTheNameTheyGaveThem_theCaregiverTheStoredOne() {
    val edited = fatigue.copy(editedBy = "bob", editedByName = "Bob")
    repository.seed("alice", edited)
    repository.seed("patient", edited)
    circle.setMembers("alice", listOf(CareCircleMember(uid = "bob", firstName = "Robert")))

    val own = viewModel()
    val followed = followedViewModel(allowedCaregiver())
    idle()

    assertEquals("Robert", own.uiState.value.editedByName)
    assertNull(own.uiState.value.addedByName)
    assertEquals("Bob", followed.uiState.value.editedByName)
  }
}
