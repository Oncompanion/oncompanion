// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>
// Co-authored-by: Codex <noreply@openai.com>

package com.github.se.oncompanion.ui.profile

import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CareCircleInvite
import com.github.se.oncompanion.model.carecircle.CareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.CareCircleMemberDetails
import com.github.se.oncompanion.model.carecircle.FakeCareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.JoinedCareCircle
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.model.user.FakeUserProfileRepository
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.model.user.UserProfile
import com.github.se.oncompanion.model.user.UserProfileRepository
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.common.SavePhase
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** Tests of [EditProfileViewModel]. */
@OptIn(ExperimentalCoroutinesApi::class)
class EditProfileViewModelTest {
  private val dispatcher = StandardTestDispatcher()
  private val original =
      UserProfile("uid-1", Role.PATIENT, "Alex", "Doe", "Lymphoma", Instant.EPOCH)
  private lateinit var auth: FakeAuthRepository
  private lateinit var profiles: FakeUserProfileRepository
  private val rejectedWrites = RejectedWrites()
  private val invites = FakeCareCircleInviteRepository()
  private val writes = mutableListOf<UserProfile>()
  private var gate: CompletableDeferred<Unit>? = null
  private var ignoreCancellation = false
  private lateinit var repository: UserProfileRepository

  @Before
  fun setUp() {
    Dispatchers.setMain(dispatcher)
    auth = FakeAuthRepository { AuthUser(it) }
    profiles = FakeUserProfileRepository(rejectedWrites = rejectedWrites).apply { seed(original) }
    repository =
        object : UserProfileRepository by profiles {
          override suspend fun updateProfile(profile: UserProfile) {
            writes += profile
            if (ignoreCancellation) withContext(NonCancellable) { gate?.await() } else gate?.await()
            profiles.updateProfile(profile)
          }

          override suspend fun createProfile(profile: UserProfile) =
              error("Editing must not create a profile")
        }
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  // 09:00 on 17 Nov in Sydney, while it is still 16 Nov in Zurich: "today" is the phone's
  private val clock =
      Clock.fixed(Instant.parse("2026-11-16T22:00:00Z"), ZoneId.of("Australia/Sydney"))
  private val today = LocalDate.of(2026, 11, 17)

  private fun vm() = EditProfileViewModel(auth, repository, clock, invites)

  private suspend fun signIn(uid: String = original.uid) {
    auth.signInWithGoogle(uid)
  }

  @Test
  fun loadingThenPrefillsExistingValues() = runTest {
    signIn()
    val vm = vm()
    assertEquals(EditProfileStatus.LOADING, vm.uiState.value.status)
    advanceUntilIdle()
    assertEquals(
        EditProfileUiState(EditProfileStatus.READY, "Alex", "Doe", "Lymphoma", today = today),
        vm.uiState.value,
    )
    assertTrue(vm.uiState.value.canSave)
  }

  @Test
  fun absentOptionalValuesPrefillAsEmpty() = runTest {
    signIn()
    profiles.seed(original.copy(familyName = null, cancerType = null))
    val vm = vm()
    advanceUntilIdle()
    assertEquals("", vm.uiState.value.familyName)
    assertEquals("", vm.uiState.value.cancerType)
  }

  @Test
  fun unavailableProfilesCannotBeEditedOrSaved() = runTest {
    val vm = vm()
    advanceUntilIdle()
    assertEquals(EditProfileStatus.SIGNED_OUT, vm.uiState.value.status)
    vm.onFirstNameChange("Other")
    vm.saveProfile()
    assertEquals("", vm.uiState.value.firstName)
    signIn("missing")
    advanceUntilIdle()
    assertEquals(EditProfileStatus.MISSING_PROFILE, vm.uiState.value.status)
    vm.saveProfile()
    assertFalse(vm.uiState.value.canSave)
    assertTrue(writes.isEmpty())
    profiles.seed(original.copy(uid = "missing"))
    advanceUntilIdle()
    assertEquals(EditProfileStatus.READY, vm.uiState.value.status)
  }

  @Test
  fun limitsAndBlankFirstNameMatchOnboarding() = runTest {
    signIn()
    val vm = vm()
    advanceUntilIdle()
    vm.onFirstNameChange("a".repeat(51))
    vm.onFamilyNameChange("b".repeat(51))
    vm.onCancerTypeChange("c".repeat(101))
    assertEquals(50, vm.uiState.value.firstName.length)
    assertEquals(50, vm.uiState.value.familyName.length)
    assertEquals(100, vm.uiState.value.cancerType.length)
    vm.onFirstNameChange("  ")
    vm.saveProfile()
    advanceUntilIdle()
    assertFalse(vm.uiState.value.canSave)
    assertTrue(writes.isEmpty())
  }

  @Test
  fun saveTrimsUpdatesAndPreservesImmutableFields() = runTest {
    signIn()
    val vm = vm()
    advanceUntilIdle()
    vm.onFirstNameChange("  Sam  ")
    vm.onFamilyNameChange("  Moreau  ")
    vm.onCancerTypeChange("  Free text  ")
    vm.saveProfile()
    advanceUntilIdle()
    assertEquals(
        original.copy(firstName = "Sam", familyName = "Moreau", cancerType = "Free text"),
        profiles.profiles[original.uid],
    )
    assertEquals(SavePhase.SAVED, vm.uiState.value.save)
    assertFalse(vm.uiState.value.canSave)
    vm.saveProfile()
    assertEquals(1, writes.size)
    vm.consumeSaved()
    assertEquals(SavePhase.EDITING, vm.uiState.value.save)
  }

  /** "sam" follows "uid-1", who also has an unused invitation, both with [name] as their name. */
  private fun circleKnows(name: String) {
    invites.setJoinedCircles("sam", listOf(JoinedCareCircle(original.uid, name)))
    invites.setInvites(
        listOf(CareCircleInvite("CODE", original.uid, name, CareCircleMemberDetails("Julie")))
    )
  }

  /** The patient's name as their caregiver sees it, then on the unused invitation. */
  private fun nameInCircle() =
      invites.joinedCircles("sam").single().patientFirstName to
          invites.invite("CODE")?.ownerFirstName

  @Test
  fun savingGivesThePatientsFirstNameToTheirCircle_alsoWhenItDidNotChange() = runTest {
    signIn()
    val vm = vm()
    advanceUntilIdle()
    circleKnows("Alex")
    vm.onFirstNameChange("  Alexa ")
    vm.saveProfile()
    advanceUntilIdle()
    assertEquals("Alexa" to "Alexa", nameInCircle())

    // A name already out of date is repaired by the next save, whatever changed
    vm.consumeSaved()
    circleKnows("Old")
    vm.saveProfile()
    advanceUntilIdle()
    assertEquals("Alexa" to "Alexa", nameInCircle())
  }

  @Test
  fun aCircleThatCantBeUpdated_leavesTheProfileSaved() = runTest {
    signIn()
    val vm = vm()
    advanceUntilIdle()
    invites.updateError = IllegalStateException("failure")
    vm.onFirstNameChange("Alexa")
    vm.saveProfile()
    advanceUntilIdle()
    assertEquals("Alexa", profiles.profiles[original.uid]?.firstName)
    assertEquals(SavePhase.SAVED, vm.uiState.value.save)
    assertFalse(vm.uiState.value.saveFailed)
  }

  @Test
  fun anAccountChangeWhileTheCircleIsUpdated_isNotAFailedSave() = runTest {
    signIn()
    val stuck =
        object : CareCircleInviteRepository by invites {
          override suspend fun updateOwnerFirstName(ownerUid: String, firstName: String) =
              awaitCancellation()
        }
    val vm = EditProfileViewModel(auth, repository, clock, stuck)
    advanceUntilIdle()
    vm.onFirstNameChange("Alexa")
    vm.saveProfile()
    advanceUntilIdle()
    assertEquals(SavePhase.SAVING, vm.uiState.value.save)

    auth.signOut()
    advanceUntilIdle()

    assertEquals("Alexa", profiles.profiles[original.uid]?.firstName)
    assertEquals(EditProfileStatus.SIGNED_OUT, vm.uiState.value.status)
    assertFalse(vm.uiState.value.saveFailed)
  }

  @Test
  fun aNameThatWasNotSaved_isNotGivenToTheCircle() = runTest {
    signIn()
    val vm = vm()
    advanceUntilIdle()
    circleKnows("Alex")
    profiles.writeError = IllegalStateException("failure")
    vm.onFirstNameChange("Alexa")
    vm.saveProfile()
    advanceUntilIdle()
    assertEquals("Alex" to "Alex", nameInCircle())
  }

  @Test
  fun optionalFieldsCanBeCleared() = runTest {
    signIn()
    val vm = vm()
    advanceUntilIdle()
    vm.onFamilyNameChange("  ")
    vm.onCancerTypeChange("")
    vm.saveProfile()
    advanceUntilIdle()
    assertNull(profiles.profiles[original.uid]!!.familyName)
    assertNull(profiles.profiles[original.uid]!!.cancerType)
  }

  @Test
  fun observationDoesNotOverwriteDraft() = runTest {
    signIn()
    val vm = vm()
    advanceUntilIdle()
    vm.onFirstNameChange("Draft")
    profiles.seed(original.copy(firstName = "Remote", createdAt = Instant.ofEpochSecond(42)))
    advanceUntilIdle()
    assertEquals("Draft", vm.uiState.value.firstName)
    vm.saveProfile()
    advanceUntilIdle()
    assertEquals(Instant.ofEpochSecond(42), writes.single().createdAt)
  }

  @Test
  fun familyNameEditSavesLatestRemoteCancerType() = runTest {
    signIn()
    profiles.seed(original.copy(cancerType = "A"))
    val vm = vm()
    advanceUntilIdle()
    vm.onFamilyNameChange("Edited")
    val remote = original.copy(firstName = "Remote", familyName = "Elsewhere", cancerType = "B")
    profiles.seed(remote)
    advanceUntilIdle()
    assertEquals("Remote", vm.uiState.value.firstName)
    assertEquals("Edited", vm.uiState.value.familyName)
    assertEquals("B", vm.uiState.value.cancerType)
    vm.saveProfile()
    advanceUntilIdle()
    assertEquals(remote.copy(familyName = "Edited"), writes.single())
  }

  @Test
  fun editedAndClearedFieldsSurviveMultipleSnapshots() = runTest {
    signIn()
    val vm = vm()
    advanceUntilIdle()
    vm.onFirstNameChange("Draft")
    vm.onCancerTypeChange("")
    profiles.seed(original.copy(firstName = "Remote", familyName = "New", cancerType = "B"))
    advanceUntilIdle()
    profiles.seed(original.copy(firstName = "Other", familyName = null, cancerType = "C"))
    advanceUntilIdle()
    assertEquals("Draft", vm.uiState.value.firstName)
    assertEquals("", vm.uiState.value.familyName)
    assertEquals("", vm.uiState.value.cancerType)
    vm.saveProfile()
    advanceUntilIdle()
    assertEquals(
        original.copy(firstName = "Draft", familyName = null, cancerType = null),
        writes.single(),
    )
  }

  @Test
  fun unchangedInputCallbacksDoNotFreezeFields() = runTest {
    signIn()
    val vm = vm()
    advanceUntilIdle()
    vm.onFirstNameChange(original.firstName)
    vm.onFamilyNameChange(original.familyName!!)
    vm.onCancerTypeChange(original.cancerType!!)
    val remote = original.copy(firstName = "New", familyName = "Remote", cancerType = "B")
    profiles.seed(remote)
    advanceUntilIdle()
    vm.saveProfile()
    advanceUntilIdle()
    assertEquals(remote, writes.single())
  }

  @Test
  fun repeatedRetriesLeaveOneActiveProfileListener() = runTest {
    var activeListeners = 0
    val trackingRepository =
        object : UserProfileRepository by profiles {
          override fun observeProfile(uid: String): Flow<UserProfile?> = flow {
            activeListeners++
            try {
              emitAll(profiles.observeProfile(uid))
            } finally {
              activeListeners--
            }
          }
        }
    signIn()
    val vm = EditProfileViewModel(auth, trackingRepository, clock)
    advanceUntilIdle()
    assertEquals(1, activeListeners)

    repeat(2) {
      vm.retry()
      advanceUntilIdle()
      assertEquals(1, activeListeners)
      assertEquals(EditProfileStatus.READY, vm.uiState.value.status)
    }

    auth.signOut()
    advanceUntilIdle()
    assertEquals(0, activeListeners)
  }

  @Test
  fun retryAndAccountChangeResetEditedFields() = runTest {
    signIn()
    val vm = vm()
    advanceUntilIdle()
    vm.onFirstNameChange("Draft")
    vm.onFamilyNameChange("Draft")
    vm.onCancerTypeChange("Draft")
    vm.retry()
    advanceUntilIdle()
    profiles.seed(original.copy(firstName = "New", familyName = "New", cancerType = "New"))
    advanceUntilIdle()
    assertEquals(
        EditProfileUiState(EditProfileStatus.READY, "New", "New", "New", today = today),
        vm.uiState.value,
    )
    vm.onFirstNameChange("Draft")
    vm.onFamilyNameChange("Draft")
    vm.onCancerTypeChange("Draft")
    signIn("uid-2")
    profiles.seed(original.copy(uid = "uid-2"))
    advanceUntilIdle()
    profiles.seed(
        original.copy(uid = "uid-2", firstName = "Other", familyName = null, cancerType = null)
    )
    advanceUntilIdle()
    assertEquals(
        EditProfileUiState(EditProfileStatus.READY, "Other", today = today),
        vm.uiState.value,
    )
  }

  @Test
  fun saveRejectedLaterByTheServer_bringsTheProfileBackAndTellsTheUser() = runTest {
    signIn()
    val vm = vm()
    advanceUntilIdle()
    profiles.serverRejectsWrites = true
    vm.onFamilyNameChange("Edited")
    vm.saveProfile()
    advanceUntilIdle()
    // Done without waiting for the server
    assertEquals(SavePhase.SAVED, vm.uiState.value.save)
    assertEquals("Edited", profiles.profiles[original.uid]?.familyName)
    assertEquals(0, rejectedWrites.unseen.value)

    profiles.rejectPendingWrites()
    advanceUntilIdle()

    assertEquals(original, profiles.profiles[original.uid])
    // The snackbar tells the user, not this screen: the save isn't shown as failed
    assertFalse(vm.uiState.value.saveFailed)
    assertEquals(SavePhase.SAVED, vm.uiState.value.save)
    assertEquals(1, rejectedWrites.unseen.value)
  }

  @Test
  fun pendingWriteIgnoresEditsAndDuplicateSaves() = runTest {
    signIn()
    val vm = vm()
    advanceUntilIdle()
    gate = CompletableDeferred()
    vm.saveProfile()
    advanceUntilIdle()
    assertEquals(SavePhase.SAVING, vm.uiState.value.save)
    vm.saveProfile()
    vm.onFirstNameChange("Ignored")
    vm.onFamilyNameChange("Ignored")
    vm.onCancerTypeChange("Ignored")
    assertEquals("Alex", vm.uiState.value.firstName)
    assertEquals("Doe", vm.uiState.value.familyName)
    assertEquals("Lymphoma", vm.uiState.value.cancerType)
    assertEquals(1, writes.size)
    gate!!.complete(Unit)
    advanceUntilIdle()
    assertEquals(SavePhase.SAVED, vm.uiState.value.save)
  }

  @Test
  fun saveFailureRetainsDraftAndCanRetry() = runTest {
    signIn()
    val vm = vm()
    advanceUntilIdle()
    vm.onFirstNameChange("Draft")
    profiles.writeError = IllegalStateException("failure")
    vm.saveProfile()
    advanceUntilIdle()
    assertTrue(vm.uiState.value.saveFailed)
    assertNotEquals(SavePhase.SAVING, vm.uiState.value.save)
    assertEquals("Draft", vm.uiState.value.firstName)
    assertEquals(original, profiles.profiles[original.uid])
    vm.onFamilyNameChange("Changed")
    assertFalse(vm.uiState.value.saveFailed)
    vm.saveProfile()
    advanceUntilIdle()
    assertTrue(vm.uiState.value.saveFailed)
    profiles.writeError = null
    vm.saveProfile()
    assertFalse(vm.uiState.value.saveFailed)
    advanceUntilIdle()
    assertEquals(SavePhase.SAVED, vm.uiState.value.save)
  }

  @Test
  fun profileLoadErrorRetriesAndRecovers() = runTest {
    signIn()
    profiles.getProfileError = IllegalStateException("failure")
    val vm = vm()
    advanceUntilIdle()
    assertEquals(EditProfileStatus.ERROR, vm.uiState.value.status)
    profiles.getProfileError = null
    vm.retry()
    advanceUntilIdle()
    assertEquals(EditProfileStatus.READY, vm.uiState.value.status)
  }

  @Test
  fun authenticationObservationErrorIsRecoverable() = runTest {
    var fail = true
    val broken =
        object : AuthRepository by auth {
          override fun observeCurrentUser(): Flow<AuthUser?> =
              if (fail) flow { error("failure") } else auth.observeCurrentUser()
        }
    val vm = EditProfileViewModel(broken, repository)
    advanceUntilIdle()
    assertEquals(EditProfileStatus.ERROR, vm.uiState.value.status)
    fail = false
    signIn()
    vm.retry()
    advanceUntilIdle()
    assertEquals(EditProfileStatus.READY, vm.uiState.value.status)
  }

  @Test
  fun signingOutOrSwitchingAccountsDiscardsDraft() = runTest {
    signIn()
    val vm = vm()
    advanceUntilIdle()
    vm.onFirstNameChange("Draft")
    auth.signOut()
    advanceUntilIdle()
    assertEquals(EditProfileStatus.SIGNED_OUT, vm.uiState.value.status)
    assertEquals("", vm.uiState.value.firstName)
    profiles.seed(original.copy(uid = "uid-2", firstName = "Other"))
    signIn("uid-2")
    advanceUntilIdle()
    assertEquals("Other", vm.uiState.value.firstName)
  }

  @Test
  fun saveChecksCurrentAccountBeforeObservationCatchesUp() = runTest {
    signIn()
    val vm = vm()
    advanceUntilIdle()
    auth.signOut()
    vm.saveProfile()
    advanceUntilIdle()
    assertTrue(writes.isEmpty())
    assertEquals(EditProfileStatus.SIGNED_OUT, vm.uiState.value.status)
  }

  @Test
  fun staleSaveCompletionCannotCompleteAnotherAccountsScreen() = runTest {
    signIn()
    val vm = vm()
    advanceUntilIdle()
    gate = CompletableDeferred()
    ignoreCancellation = true
    vm.saveProfile()
    advanceUntilIdle()
    profiles.seed(original.copy(uid = "uid-2", firstName = "Other"))
    signIn("uid-2")
    advanceUntilIdle()
    assertEquals("Other", vm.uiState.value.firstName)
    gate!!.complete(Unit)
    advanceUntilIdle()
    assertNotEquals(SavePhase.SAVED, vm.uiState.value.save)
    assertFalse(vm.uiState.value.saveFailed)
    assertNotEquals(SavePhase.SAVING, vm.uiState.value.save)
    assertEquals("Other", vm.uiState.value.firstName)
  }

  @Test
  fun cancelledWriteIsNotReportedAsFailure() = runTest {
    signIn()
    val vm = vm()
    advanceUntilIdle()
    profiles.writeError = CancellationException("cancelled")
    vm.saveProfile()
    advanceUntilIdle()
    assertFalse(vm.uiState.value.saveFailed)
    assertEquals(SavePhase.EDITING, vm.uiState.value.save)
  }

  @Test
  fun cancelledProfileObservationIsNotReportedAsLoadError() = runTest {
    signIn()
    val cancelling =
        object : UserProfileRepository by repository {
          override fun observeProfile(uid: String): Flow<UserProfile?> = flow {
            throw CancellationException("cancelled")
          }
        }
    val vm = EditProfileViewModel(auth, cancelling)
    advanceUntilIdle()
    assertEquals(EditProfileStatus.LOADING, vm.uiState.value.status)
  }

  /** A legacy profile without hospital can be saved without supplying one. */
  @Test
  fun legacyProfileCanSaveWithoutHospital() = runTest {
    signIn()
    val model = vm()
    advanceUntilIdle()
    assertEquals("", model.uiState.value.hospital)
    assertTrue(model.uiState.value.canSave)
    model.saveProfile()
    advanceUntilIdle()
    assertEquals(original, writes.single())
  }

  /** Adding, editing and clearing free text preserves every unrelated profile property. */
  @Test
  fun hospitalCanBeAddedEditedAndClearedWithoutASelectedSearchResult() = runTest {
    signIn()
    for (text in listOf("  Local hospital  ", "Updated hospital", "  ")) {
      val model = vm()
      advanceUntilIdle()
      model.onHospitalChange(text)
      model.saveProfile()
      advanceUntilIdle()
      val expected = text.trim().ifEmpty { null }
      assertEquals(original.copy(hospital = expected), profiles.profiles[original.uid])
    }
    assertEquals(listOf("Local hospital", "Updated hospital", null), writes.map { it.hospital })
  }

  /** Hospital drafts follow the same per-field snapshot ownership as the existing fields. */
  @Test
  fun hospitalPrefillsAndDraftSurvivesRemoteUpdatesIncludingClear() = runTest {
    signIn()
    profiles.seed(original.copy(hospital = "Saved"))
    val model = vm()
    advanceUntilIdle()
    assertEquals("Saved", model.uiState.value.hospital)
    profiles.seed(original.copy(hospital = "New saved"))
    advanceUntilIdle()
    assertEquals("New saved", model.uiState.value.hospital)
    model.onHospitalChange("")
    profiles.seed(original.copy(hospital = "Remote", familyName = "Remote family"))
    advanceUntilIdle()
    assertEquals("", model.uiState.value.hospital)
    model.saveProfile()
    advanceUntilIdle()
    assertEquals(original.copy(hospital = null, familyName = "Remote family"), writes.single())
  }

  /** Input is bounded by the model limit and optionality never disables Save. */
  @Test
  fun hospitalLengthLimitAndEmptyDraftMatchModelValidation() = runTest {
    signIn()
    val model = vm()
    advanceUntilIdle()
    model.onHospitalChange("h".repeat(UserProfile.MAX_HOSPITAL_LENGTH + 1))
    assertEquals(UserProfile.MAX_HOSPITAL_LENGTH, model.uiState.value.hospital.length)
    assertTrue(model.uiState.value.canSave)
    assertFalse(model.uiState.value.copy(hospital = "h".repeat(101)).canSave)
    model.onHospitalChange("")
    assertTrue(model.uiState.value.canSave)
  }

  /** A failed local save retains the hospital draft and supports retry. */
  @Test
  fun hospitalDraftSurvivesSaveFailureAndAccountChangeClearsIt() = runTest {
    signIn()
    val model = vm()
    advanceUntilIdle()
    model.onHospitalChange("Draft hospital")
    profiles.writeError = IllegalStateException("Local failure")
    model.saveProfile()
    advanceUntilIdle()
    assertTrue(model.uiState.value.saveFailed)
    assertEquals("Draft hospital", model.uiState.value.hospital)
    profiles.writeError = null
    model.saveProfile()
    advanceUntilIdle()
    assertEquals("Draft hospital", profiles.profiles[original.uid]!!.hospital)
    signIn("uid-2")
    profiles.seed(original.copy(uid = "uid-2"))
    advanceUntilIdle()
    assertEquals("", model.uiState.value.hospital)
  }

  /** This patient feature does not introduce a hospital editor for caregivers. */
  @Test
  fun caregiverHospitalIsNotEditableAndIsPreserved() = runTest {
    signIn()
    val caregiver = original.copy(role = Role.CAREGIVER, hospital = "Existing")
    profiles.seed(caregiver)
    circleKnows("Alex")
    val model = vm()
    advanceUntilIdle()
    assertFalse(model.uiState.value.isPatient)
    model.onHospitalChange("Must be ignored")
    model.onFirstNameChange("Updated")
    model.saveProfile()
    advanceUntilIdle()
    assertEquals(caregiver.copy(firstName = "Updated"), profiles.profiles[original.uid])
    // A caregiver has no circle of their own: their name goes to no copy
    assertEquals("Alex" to "Alex", nameInCircle())
  }

  @Test
  fun caregiverCannotSetACancerTypeAndKeepsOneAlreadyStored() = runTest {
    signIn()
    for (stored in listOf(null, "Stored")) {
      val caregiver = original.copy(role = Role.CAREGIVER, cancerType = stored)
      profiles.seed(caregiver)
      val model = vm()
      advanceUntilIdle()
      model.onCancerTypeChange("Must be ignored")
      model.onFirstNameChange("Updated $stored")
      model.saveProfile()
      advanceUntilIdle()
      assertEquals(
          caregiver.copy(firstName = "Updated $stored"),
          profiles.profiles[original.uid],
      )
    }
  }

  @Test
  fun patientCanStillSetChangeAndClearTheCancerType() = runTest {
    signIn()
    val model = vm()
    advanceUntilIdle()
    for ((typed, saved) in listOf("  Breast cancer  " to "Breast cancer", "   " to null)) {
      model.onCancerTypeChange(typed)
      model.saveProfile()
      advanceUntilIdle()
      assertEquals(saved, profiles.profiles[original.uid]!!.cancerType)
      model.consumeSaved()
    }
  }

  // ---- date of birth ----

  /** The saved date of birth prefills the draft; a profile saved before it existed has none. */
  @Test
  fun dateOfBirthPrefillsFromTheSavedProfile() = runTest {
    signIn()
    for (saved in listOf(LocalDate.of(1985, 6, 15), null)) {
      profiles.seed(original.copy(dateOfBirth = saved))
      val model = vm()
      advanceUntilIdle()
      assertEquals(saved, model.uiState.value.dateOfBirth)
      assertFalse(model.uiState.value.dateOfBirthInFuture)
      assertTrue(model.uiState.value.canSave)
    }
  }

  @Test
  fun dateOfBirthCanBeSetChangedAndCleared() = runTest {
    signIn()
    val model = vm()
    advanceUntilIdle()
    for (date in listOf(LocalDate.of(1985, 6, 15), today, null)) {
      model.onDateOfBirthChange(date)
      model.saveProfile()
      advanceUntilIdle()
      assertEquals(SavePhase.SAVED, model.uiState.value.save)
      assertEquals(date, writes.last().dateOfBirth)
      assertEquals(date, profiles.profiles[original.uid]!!.dateOfBirth)
      model.consumeSaved()
    }
    assertEquals(3, writes.size)
  }

  /** A remote update doesn't overwrite a picked or cleared date, but refreshes an untouched one. */
  @Test
  fun dateOfBirthDraftSurvivesRemoteUpdates() = runTest {
    signIn()
    profiles.seed(original.copy(dateOfBirth = LocalDate.of(1985, 6, 15)))
    val model = vm()
    advanceUntilIdle()
    profiles.seed(original.copy(dateOfBirth = LocalDate.of(1986, 1, 1)))
    advanceUntilIdle()
    assertEquals(LocalDate.of(1986, 1, 1), model.uiState.value.dateOfBirth)

    for (draft in listOf(LocalDate.of(1990, 2, 3), null)) {
      model.onDateOfBirthChange(draft)
      profiles.seed(original.copy(dateOfBirth = LocalDate.of(1970, 1, 1), familyName = "Remote"))
      advanceUntilIdle()
      assertEquals(draft, model.uiState.value.dateOfBirth)
    }
    model.saveProfile()
    advanceUntilIdle()
    assertEquals(original.copy(dateOfBirth = null, familyName = "Remote"), writes.single())
  }

  /** A day after the phone's today shows an error and is not saved; picking another clears it. */
  @Test
  fun futureDateOfBirthIsRefusedWithAnErrorAndNotSaved() = runTest {
    signIn()
    val model = vm()
    advanceUntilIdle()
    assertEquals(today, model.uiState.value.today)

    for (future in listOf(today.plusDays(1), today.plusYears(1))) {
      model.onDateOfBirthChange(future)
      assertTrue(model.uiState.value.dateOfBirthInFuture)
      assertFalse(model.uiState.value.canSave)
      model.saveProfile()
      advanceUntilIdle()
      assertEquals(SavePhase.EDITING, model.uiState.value.save)
      assertTrue(writes.isEmpty())
    }

    model.onDateOfBirthChange(today)
    assertFalse(model.uiState.value.dateOfBirthInFuture)
    assertTrue(model.uiState.value.canSave)
    model.onDateOfBirthChange(today.plusDays(1))
    model.onDateOfBirthChange(null)
    assertFalse(model.uiState.value.dateOfBirthInFuture)
    assertTrue(model.uiState.value.canSave)
  }

  /** Retrying or switching accounts forgets the picked date and its error. */
  @Test
  fun retryResetsTheDateOfBirthDraft() = runTest {
    signIn()
    profiles.seed(original.copy(dateOfBirth = LocalDate.of(1985, 6, 15)))
    val model = vm()
    advanceUntilIdle()
    model.onDateOfBirthChange(today.plusDays(1))
    model.retry()
    advanceUntilIdle()
    assertEquals(LocalDate.of(1985, 6, 15), model.uiState.value.dateOfBirth)
    assertFalse(model.uiState.value.dateOfBirthInFuture)
    // After the retry the date isn't marked as edited: a remote update shows again
    profiles.seed(original.copy(dateOfBirth = LocalDate.of(1986, 1, 1)))
    advanceUntilIdle()
    assertEquals(LocalDate.of(1986, 1, 1), model.uiState.value.dateOfBirth)
  }

  /**
   * A future date saved by another phone (ahead in time zone, or with a wrong clock) shows the
   * error and blocks Save until it is changed or cleared, instead of every save failing.
   */
  @Test
  fun futureDateOfBirthLoadedFromTheProfileShowsTheErrorAndIsNotSaved() = runTest {
    signIn()
    for (fix in listOf<LocalDate?>(null, LocalDate.of(1985, 6, 15), today)) {
      profiles.seed(original.copy(dateOfBirth = today.plusDays(1)))
      val model = vm()
      advanceUntilIdle()
      assertTrue(model.uiState.value.dateOfBirthInFuture)
      assertFalse(model.uiState.value.canSave)
      model.onFirstNameChange("Alexandra")
      model.saveProfile()
      advanceUntilIdle()
      assertTrue(writes.isEmpty())

      model.onDateOfBirthChange(fix)
      assertFalse("$fix", model.uiState.value.dateOfBirthInFuture)
      assertTrue("$fix", model.uiState.value.canSave)
    }
  }

  @Test
  fun defaultClockUsesThePhonesToday() = runTest {
    signIn()
    val model = EditProfileViewModel(auth, repository)
    advanceUntilIdle()
    assertEquals(LocalDate.now(), model.uiState.value.today)
  }

  /**
   * Typed text that isn't a whole, real day blocks Save and isn't written; it survives a remote
   * update, and a real day (or emptying the field) ends it.
   */
  @Test
  fun unreadableTypedDateOfBirthBlocksSaveUntilFixed() = runTest {
    signIn()
    profiles.seed(original.copy(dateOfBirth = LocalDate.of(1985, 6, 15)))
    val model = vm()
    advanceUntilIdle()

    model.onDateOfBirthTyped("3102", null)
    assertTrue(model.uiState.value.dateOfBirthUnreadable)
    assertNull(model.uiState.value.dateOfBirth)
    assertFalse(model.uiState.value.canSave)
    model.saveProfile()
    advanceUntilIdle()
    assertTrue(writes.isEmpty())

    // A remote update doesn't replace what the user is typing
    profiles.seed(original.copy(dateOfBirth = LocalDate.of(1970, 1, 1)))
    advanceUntilIdle()
    assertTrue(model.uiState.value.dateOfBirthUnreadable)
    assertNull(model.uiState.value.dateOfBirth)

    for (fixed in listOf(LocalDate.of(1990, 2, 3), null)) {
      model.onDateOfBirthTyped("3102", null)
      model.onDateOfBirthChange(fixed)
      assertFalse("$fixed", model.uiState.value.dateOfBirthUnreadable)
      assertTrue("$fixed", model.uiState.value.canSave)
    }

    // Retrying forgets it
    model.onDateOfBirthTyped("3102", null)
    model.retry()
    advanceUntilIdle()
    assertFalse(model.uiState.value.dateOfBirthUnreadable)
    assertEquals(LocalDate.of(1970, 1, 1), model.uiState.value.dateOfBirth)
  }
}
