// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.carecircle

import androidx.lifecycle.SavedStateHandle
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CareCircleMember
import com.github.se.oncompanion.model.carecircle.CareCircleRepository
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.FakeCareCircleRepository
import com.github.se.oncompanion.model.carecircle.Relationship
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.navigation.Screen
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Tests of [CareCircleMemberViewModel]. */
@OptIn(ExperimentalCoroutinesApi::class)
class CareCircleMemberViewModelTest {

  private val dispatcher = StandardTestDispatcher()
  private val ownerUid = "uid-owner"

  private val marc =
      CareCircleMember(
          uid = "marc",
          firstName = "Marc",
          familyName = "Dubois",
          relationship = Relationship.SON,
          permissions = setOf(CarePermission.PLANNING, CarePermission.EVENTS),
          email = "marc.dubois@email.com",
      )
  private val sophie = CareCircleMember(uid = "sophie", firstName = "Sophie")

  private lateinit var repository: FakeCareCircleRepository
  private lateinit var auth: FakeAuthRepository

  @Before
  fun setUp() = runTest {
    Dispatchers.setMain(dispatcher)
    repository = FakeCareCircleRepository()
    auth = FakeAuthRepository(onSignIn = { AuthUser(uid = ownerUid) })
    auth.signInWithGoogle("token")
  }

  @After
  fun tearDown() {
    SessionAccess.reopen()
    Dispatchers.resetMain()
  }

  /** The ViewModel as navigation creates it, with the member's uid as route argument. */
  private fun createViewModel(
      memberUid: String? = marc.uid,
      authRepository: AuthRepository = auth,
  ): CareCircleMemberViewModel {
    val args =
        if (memberUid == null) emptyMap() else mapOf(Screen.CARE_CIRCLE_MEMBER_ARG to memberUid)
    return CareCircleMemberViewModel(SavedStateHandle(args), repository, authRepository)
  }

  @Test
  fun memberEditedDuringTheVisit_saysItWasJustUpdated() = runTest {
    repository.setMembers(ownerUid, listOf(marc))
    val viewModel = createViewModel()
    advanceUntilIdle()
    assertEquals(CareCircleMemberUiState.Member(marc), viewModel.uiState.value)

    // The edit form saved Marc's new access, then navigation came back here
    val updated = marc.copy(permissions = CarePermission.entries.toSet())
    repository.setMembers(ownerUid, listOf(updated))
    viewModel.onMemberUpdated()
    advanceUntilIdle()

    assertEquals(
        CareCircleMemberUiState.Member(updated, updatedJustNow = true),
        viewModel.uiState.value,
    )
  }

  // ---- removing ----

  /** Marc, shown and loaded. */
  private fun TestScope.shownMarc(): CareCircleMemberViewModel {
    repository.setMembers(ownerUid, listOf(marc, sophie))
    return createViewModel().also { advanceUntilIdle() }
  }

  private fun CareCircleMemberViewModel.memberState() =
      uiState.value as CareCircleMemberUiState.Member

  @Test
  fun removeDialog_opensAndCloses_andCancellingRemovesNobody() = runTest {
    val viewModel = shownMarc()
    viewModel.askRemove()
    assertTrue(viewModel.memberState().confirmingRemoval)

    viewModel.dismissRemove()
    advanceUntilIdle()
    assertEquals(CareCircleMemberUiState.Member(marc), viewModel.uiState.value)
    assertTrue(repository.removed.isEmpty())
  }

  @Test
  fun confirmRemove_removesTheMember_thenIsRemoved() = runTest {
    val viewModel = shownMarc()
    viewModel.askRemove()
    viewModel.confirmRemove()
    advanceUntilIdle()

    assertEquals(listOf("marc"), repository.removed)
    assertEquals(listOf(sophie), repository.members(ownerUid))
    // Not "no longer in your circle", although the listener saw Marc go
    assertEquals(CareCircleMemberUiState.Removed, viewModel.uiState.value)
  }

  @Test
  fun confirmRemove_rejectedLaterByTheServer_bringsTheMemberBackAndTellsTheUser() = runTest {
    val rejectedWrites = RejectedWrites()
    repository = FakeCareCircleRepository(rejectedWrites)
    val viewModel = shownMarc()
    repository.serverRejectsWrites = true
    viewModel.askRemove()
    viewModel.confirmRemove()
    advanceUntilIdle()

    // Done without waiting for the server
    assertEquals(CareCircleMemberUiState.Removed, viewModel.uiState.value)
    assertEquals(listOf(sophie), repository.members(ownerUid))
    assertEquals(0, rejectedWrites.unseen.value)

    repository.rejectPendingWrites()

    assertEquals(listOf(marc, sophie), repository.members(ownerUid))
    assertEquals(1, rejectedWrites.unseen.value)
  }

  @Test
  fun confirmRemove_withoutTheDialog_orTwice_removesOnce() = runTest {
    val viewModel = shownMarc()
    viewModel.confirmRemove()
    advanceUntilIdle()
    assertTrue(repository.removed.isEmpty())

    viewModel.askRemove()
    viewModel.confirmRemove()
    assertTrue(viewModel.memberState().isRemoving)
    assertFalse(viewModel.memberState().confirmingRemoval)
    // A second tap, and reopening the dialog, do nothing while removing
    viewModel.confirmRemove()
    viewModel.askRemove()
    assertFalse(viewModel.memberState().confirmingRemoval)
    advanceUntilIdle()
    assertEquals(listOf("marc"), repository.removed)
  }

  @Test
  fun memberGoneWhileRemoving_isRemoved_notNotFound() = runTest {
    repository.setMembers(ownerUid, listOf(marc, sophie))
    // Deletes Marc on the device, then waits, like a removal the listener sees before it returns
    val neverReturns = CompletableDeferred<Unit>()
    val slowRemoval =
        object : CareCircleRepository by repository {
          override suspend fun removeMember(ownerUid: String, memberUid: String) {
            repository.setMembers(ownerUid, listOf(sophie))
            neverReturns.await()
          }
        }
    val viewModel =
        CareCircleMemberViewModel(
            SavedStateHandle(mapOf(Screen.CARE_CIRCLE_MEMBER_ARG to marc.uid)),
            slowRemoval,
            auth,
        )
    advanceUntilIdle()
    viewModel.askRemove()
    viewModel.confirmRemove()
    runCurrent()
    assertEquals(CareCircleMemberUiState.Removed, viewModel.uiState.value)
    neverReturns.cancel()
  }

  @Test
  fun removeError_keepsTheMember_andCanBeTriedAgain() = runTest {
    repository.removeError = IllegalStateException("boom")
    val viewModel = shownMarc()
    viewModel.askRemove()
    viewModel.confirmRemove()
    advanceUntilIdle()

    val state = viewModel.memberState()
    assertTrue(state.removeFailed)
    assertFalse(state.isRemoving)
    assertEquals(marc, state.member)

    repository.removeError = null
    viewModel.askRemove()
    viewModel.confirmRemove()
    advanceUntilIdle()
    assertEquals(CareCircleMemberUiState.Removed, viewModel.uiState.value)
  }

  @Test
  fun aRemovalSignOutStops_keepsTheMember_andCanBeConfirmedAgain() = runTest {
    repository.setMembers(ownerUid, listOf(marc))
    var stop = true
    val stoppable =
        object : CareCircleRepository by repository {
          override suspend fun removeMember(ownerUid: String, memberUid: String) =
              SessionAccess.operation {
                if (stop) awaitCancellation() else repository.removeMember(ownerUid, memberUid)
              }
        }
    val viewModel =
        CareCircleMemberViewModel(
            SavedStateHandle(mapOf(Screen.CARE_CIRCLE_MEMBER_ARG to marc.uid)),
            stoppable,
            auth,
        )
    advanceUntilIdle()
    viewModel.askRemove()
    viewModel.confirmRemove()
    runCurrent()

    SessionAccess.freeze()
    runCurrent()

    val stopped = viewModel.memberState()
    assertTrue(stopped.removeFailed)
    assertFalse(stopped.isRemoving)
    assertEquals(marc, stopped.member)

    SessionAccess.resume()
    stop = false
    viewModel.askRemove()
    viewModel.confirmRemove()
    advanceUntilIdle()
    assertEquals(CareCircleMemberUiState.Removed, viewModel.uiState.value)
  }

  @Test
  fun signedOutBeforeConfirming_isARemoveError() = runTest {
    val viewModel = shownMarc()
    viewModel.askRemove()
    auth.signOut()
    viewModel.confirmRemove()
    advanceUntilIdle()
    assertTrue(viewModel.memberState().removeFailed)
    assertTrue(repository.removed.isEmpty())
  }

  @Test
  fun changesWhileTheDialogIsOpen_keepItOpen() = runTest {
    val viewModel = shownMarc()
    viewModel.askRemove()
    val renamed = marc.copy(firstName = "Marco")
    repository.setMembers(ownerUid, listOf(renamed))
    advanceUntilIdle()
    assertEquals(
        CareCircleMemberUiState.Member(renamed, confirmingRemoval = true),
        viewModel.uiState.value,
    )
  }

  @Test
  fun removeActions_doNothingWithoutAMember() = runTest {
    repository.setMembers(ownerUid, emptyList())
    val viewModel = createViewModel()
    advanceUntilIdle()
    viewModel.askRemove()
    viewModel.dismissRemove()
    viewModel.confirmRemove()
    advanceUntilIdle()
    assertEquals(CareCircleMemberUiState.NotFound, viewModel.uiState.value)
  }

  @Test
  fun initialState_isLoading() {
    val viewModel = createViewModel()
    assertEquals(CareCircleMemberUiState.Loading, viewModel.uiState.value)
  }

  @Test
  fun memberInTheCircle_isShown() = runTest {
    repository.setMembers(ownerUid, listOf(sophie, marc))
    val viewModel = createViewModel()
    advanceUntilIdle()
    assertEquals(CareCircleMemberUiState.Member(marc), viewModel.uiState.value)
    assertEquals(listOf(ownerUid), repository.observedOwners)
  }

  @Test
  fun memberNotInTheCircle_isNotFound() = runTest {
    repository.setMembers(ownerUid, listOf(sophie))
    val viewModel = createViewModel()
    advanceUntilIdle()
    assertEquals(CareCircleMemberUiState.NotFound, viewModel.uiState.value)
  }

  @Test
  fun memberOfAnotherUsersCircle_isNotFound() = runTest {
    repository.setMembers("someone-else", listOf(marc))
    val viewModel = createViewModel()
    advanceUntilIdle()
    assertEquals(CareCircleMemberUiState.NotFound, viewModel.uiState.value)
  }

  @Test
  fun changesToTheMember_updateTheState() = runTest {
    repository.setMembers(ownerUid, listOf(marc))
    val viewModel = createViewModel()
    advanceUntilIdle()

    val updated = marc.copy(permissions = CarePermission.entries.toSet())
    repository.setMembers(ownerUid, listOf(updated))
    advanceUntilIdle()
    assertEquals(CareCircleMemberUiState.Member(updated), viewModel.uiState.value)
  }

  @Test
  fun memberRemovedWhileOpen_isNotFound() = runTest {
    repository.setMembers(ownerUid, listOf(marc))
    val viewModel = createViewModel()
    advanceUntilIdle()
    assertEquals(CareCircleMemberUiState.Member(marc), viewModel.uiState.value)

    repository.setMembers(ownerUid, emptyList())
    advanceUntilIdle()
    assertEquals(CareCircleMemberUiState.NotFound, viewModel.uiState.value)
  }

  @Test
  fun readFailure_isError() = runTest {
    repository.observeError =
        FirebaseFirestoreException("denied", FirebaseFirestoreException.Code.PERMISSION_DENIED)
    val viewModel = createViewModel()
    advanceUntilIdle()
    assertEquals(CareCircleMemberUiState.Error, viewModel.uiState.value)
  }

  @Test
  fun nobodySignedIn_isError_withoutReadingAnyCircle() = runTest {
    auth.signOut()
    val viewModel = createViewModel()
    advanceUntilIdle()
    assertEquals(CareCircleMemberUiState.Error, viewModel.uiState.value)
    assertEquals(emptyList<String>(), repository.observedOwners)
  }

  @Test
  fun missingOrBlankMemberArgument_isError_withoutReadingAnyCircle() = runTest {
    listOf(null, " ").forEach { memberUid ->
      val viewModel = createViewModel(memberUid = memberUid)
      advanceUntilIdle()
      assertEquals(CareCircleMemberUiState.Error, viewModel.uiState.value)
    }
    assertEquals(emptyList<String>(), repository.observedOwners)
  }

  @Test
  fun authFailure_isError() = runTest {
    val failingAuth =
        object : AuthRepository {
          override val currentUser: AuthUser?
            get() = throw IllegalStateException("Firebase not initialized")

          override fun observeCurrentUser(): Flow<AuthUser?> = throw UnsupportedOperationException()

          override suspend fun signInWithGoogle(idToken: String): AuthUser =
              throw UnsupportedOperationException()

          override fun signOut() = Unit
        }
    val viewModel = createViewModel(authRepository = failingAuth)
    advanceUntilIdle()
    assertEquals(CareCircleMemberUiState.Error, viewModel.uiState.value)
  }

  @Test
  fun retry_afterError_showsLoadingThenTheMember() = runTest {
    repository.observeError = IllegalStateException("boom")
    repository.setMembers(ownerUid, listOf(marc))
    val viewModel = createViewModel()
    advanceUntilIdle()
    assertEquals(CareCircleMemberUiState.Error, viewModel.uiState.value)

    repository.observeError = null
    viewModel.retry()
    assertEquals(CareCircleMemberUiState.Loading, viewModel.uiState.value)
    advanceUntilIdle()
    assertEquals(CareCircleMemberUiState.Member(marc), viewModel.uiState.value)
    assertEquals(listOf(ownerUid, ownerUid), repository.observedOwners)
  }

  @Test
  fun retry_stopsThePreviousObservation() = runTest {
    val viewModel = createViewModel()
    advanceUntilIdle()
    assertEquals(1, repository.activeObservations)
    viewModel.retry()
    advanceUntilIdle()
    // The first listener is gone, not just outrun by the new one
    assertEquals(1, repository.activeObservations)

    // Only the new observation updates the state: no stale "NotFound" from the first one
    repository.setMembers(ownerUid, listOf(marc))
    advanceUntilIdle()
    assertEquals(CareCircleMemberUiState.Member(marc), viewModel.uiState.value)
  }
}
