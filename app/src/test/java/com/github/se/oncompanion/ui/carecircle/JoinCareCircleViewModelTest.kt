// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.carecircle

import androidx.lifecycle.SavedStateHandle
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CareCircleInvite
import com.github.se.oncompanion.model.carecircle.CareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.CareCircleMemberDetails
import com.github.se.oncompanion.model.carecircle.FakeCareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.RedeemResult
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Waits for [gate] (if set) or throws [error] (if set) before delegating [redeem]. */
private class ControlledInviteRepository(private val delegate: FakeCareCircleInviteRepository) :
    CareCircleInviteRepository by delegate {
  var gate: CompletableDeferred<Unit>? = null
  var error: Exception? = null
  val redeemed = mutableListOf<Triple<String, String, String?>>()

  override suspend fun redeem(
      inviteCode: String,
      caregiverUid: String,
      caregiverEmail: String?,
  ): RedeemResult {
    redeemed += Triple(inviteCode, caregiverUid, caregiverEmail)
    // Inside the real session fence, so sign-out can stop a join held at the gate
    gate?.let { SessionAccess.operation { it.await() } }
    error?.let { throw it }
    return delegate.redeem(inviteCode, caregiverUid, caregiverEmail)
  }
}

/** Tests of [JoinCareCircleViewModel]. */
@OptIn(ExperimentalCoroutinesApi::class)
class JoinCareCircleViewModelTest {

  private val dispatcher = StandardTestDispatcher()
  private val caregiver = AuthUser(uid = "caregiver", email = "sam@example.com")
  private val code = "ABCDEFGHJK"
  private val invite =
      CareCircleInvite(
          inviteCode = code,
          ownerUid = "patient",
          ownerFirstName = "Marie",
          details = CareCircleMemberDetails(firstName = "Sam"),
      )

  private lateinit var auth: FakeAuthRepository
  private lateinit var fakeInvites: FakeCareCircleInviteRepository
  private lateinit var invites: ControlledInviteRepository

  @Before
  fun setUp() {
    Dispatchers.setMain(dispatcher)
    auth = FakeAuthRepository(onSignIn = { caregiver })
    runBlocking { auth.signInWithGoogle("token") }
    fakeInvites = FakeCareCircleInviteRepository()
    fakeInvites.setInvites(listOf(invite))
    invites = ControlledInviteRepository(fakeInvites)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
    SessionAccess.reopen()
  }

  private fun viewModel(saved: SavedStateHandle = SavedStateHandle()) =
      JoinCareCircleViewModel(saved, auth, invites)

  /** What Android gives a new ViewModel after stopping the app: the values [saved] held. */
  private fun restored(saved: SavedStateHandle) =
      SavedStateHandle(saved.keys().associateWith { saved.get<Any>(it) })

  private val JoinCareCircleViewModel.state
    get() = uiState.value

  // --- JoinCareCircleUiState ---

  @Test
  fun canJoin_needsTenLettersOrDigits_ignoringDashesAndSpaces() {
    assertFalse(JoinCareCircleUiState().canJoin)
    assertFalse(JoinCareCircleUiState(code = "ABCDE-FGHJ").canJoin)
    assertTrue(JoinCareCircleUiState(code = "ABCDEFGHJK").canJoin)
    assertTrue(JoinCareCircleUiState(code = " abcde-fghjk ").canJoin)
    assertFalse(JoinCareCircleUiState(code = "ABCDEFGHJKM").canJoin)
  }

  @Test
  fun canJoin_isFalseWhileJoiningAndOnceJoined() {
    assertFalse(JoinCareCircleUiState(code = code, isJoining = true).canJoin)
    assertFalse(JoinCareCircleUiState(code = code, joinedPatientFirstName = "Marie").canJoin)
    assertTrue(JoinCareCircleUiState(joinedPatientFirstName = "Marie").hasJoined)
    assertFalse(JoinCareCircleUiState().hasJoined)
  }

  // --- onCodeChange ---

  @Test
  fun onCodeChange_normalizesFormattedClipboardCode() {
    val vm = viewModel()
    vm.onCodeChange("abcde-fghjk")
    assertEquals("ABCDEFGHJK", vm.state.code)
    assertTrue(vm.state.canJoin)
  }

  @Test
  fun typedCode_comesBackAfterAndroidStopsTheApp_withoutAnErrorOrAJoin() {
    val saved = SavedStateHandle()
    val vm = viewModel(saved)
    vm.onCodeChange("abcde-fghj")

    val after = viewModel(restored(saved)).state

    assertEquals("ABCDEFGHJ", after.code)
    assertNull(after.error)
    assertFalse(after.isJoining)
    assertFalse(after.hasJoined)
    assertTrue(invites.redeemed.isEmpty())
  }

  @Test
  fun typedCode_keepsWhatTheFieldShows_notWhatWasIgnoredWhileJoining() = runTest {
    val saved = SavedStateHandle()
    val vm = viewModel(saved)
    invites.gate = CompletableDeferred()
    vm.onCodeChange(code)
    vm.join()
    vm.onCodeChange("ZZZZZ")

    assertEquals(code, viewModel(restored(saved)).state.code)
    invites.gate?.complete(Unit)
    advanceUntilIdle()
  }

  @Test
  fun onCodeChange_cutsVeryLongInput() {
    val vm = viewModel()
    vm.onCodeChange("A".repeat(40))
    assertEquals(10, vm.state.code.length)
  }

  @Test
  fun onCodeChange_normalizesBeforeLimitingAndAllowsCorrection() {
    val vm = viewModel()
    vm.onCodeChange("  abcde-fghjk  EXTRA")
    assertEquals("ABCDEFGHJK", vm.state.code)
    vm.onCodeChange("ABCDEFGHJ")
    assertFalse(vm.state.canJoin)
    vm.onCodeChange("ABCDEFGHJM")
    assertEquals("ABCDEFGHJM", vm.state.code)
    assertTrue(vm.state.canJoin)
    vm.onCodeChange("")
    assertEquals("", vm.state.code)
    assertFalse(vm.state.canJoin)
  }

  @Test
  fun onCodeChange_clearsTheLastError() = runTest {
    val vm = viewModel()
    vm.onCodeChange("ZZZZZZZZZZ")
    vm.join()
    advanceUntilIdle()
    assertEquals(JoinCareCircleError.INVALID_CODE, vm.state.error)

    vm.onCodeChange("ZZZZZZZZZ")
    assertNull(vm.state.error)
  }

  // --- join ---

  @Test
  fun join_validCode_joinsWithTheCaregiversUidAndEmail() = runTest {
    val vm = viewModel()
    vm.onCodeChange("abcde-fghjk")
    vm.join()
    advanceUntilIdle()

    assertEquals(listOf(Triple("ABCDEFGHJK", "caregiver", "sam@example.com")), invites.redeemed)
    assertEquals("Marie", vm.state.joinedPatientFirstName)
    assertFalse(vm.state.wasAlreadyMember)
    assertFalse(vm.state.isJoining)
    assertNull(vm.state.error)
    assertEquals("patient", fakeInvites.joinedCircles("caregiver").single().patientUid)
  }

  @Test
  fun join_alreadyMember_countsAsJoined() = runTest {
    fakeInvites.setInvites(listOf(invite, invite.copy(inviteCode = "MNPQRSTUVW")))
    val first = viewModel()
    first.onCodeChange(code)
    first.join()
    advanceUntilIdle()

    val vm = viewModel()
    vm.onCodeChange("MNPQRSTUVW")
    vm.join()
    advanceUntilIdle()

    assertEquals("Marie", vm.state.joinedPatientFirstName)
    assertTrue(vm.state.wasAlreadyMember)
    assertTrue(vm.state.hasJoined)
  }

  @Test
  fun join_unknownCode_showsInvalidCode_andStaysOnTheForm() = runTest {
    val vm = viewModel()
    vm.onCodeChange("ZZZZZZZZZZ")
    vm.join()
    advanceUntilIdle()

    assertEquals(JoinCareCircleError.INVALID_CODE, vm.state.error)
    assertFalse(vm.state.hasJoined)
    assertFalse(vm.state.isJoining)
    assertTrue(vm.state.canJoin)
  }

  @Test
  fun join_offline_showsOffline_andCanBeRetried() = runTest {
    fakeInvites.isOffline = true
    val vm = viewModel()
    vm.onCodeChange(code)
    vm.join()
    advanceUntilIdle()
    assertEquals(JoinCareCircleError.OFFLINE, vm.state.error)

    fakeInvites.isOffline = false
    vm.join()
    advanceUntilIdle()
    assertNull(vm.state.error)
    assertEquals("Marie", vm.state.joinedPatientFirstName)
  }

  @Test
  fun join_signOutStopsIt_showsFailed_andCanBeRetriedOnceStillSignedIn() = runTest {
    invites.gate = CompletableDeferred()
    val vm = viewModel()
    vm.onCodeChange(code)
    vm.join()
    advanceUntilIdle()
    assertTrue(vm.state.isJoining)

    SessionAccess.freeze()
    advanceUntilIdle()

    assertFalse(vm.state.isJoining)
    assertEquals(JoinCareCircleError.FAILED, vm.state.error)
    // "Stay signed in"
    SessionAccess.resume()
    invites.gate = null
    vm.join()
    advanceUntilIdle()
    assertEquals("Marie", vm.state.joinedPatientFirstName)
  }

  @Test
  fun join_signOutStopsTheWaitAfterTheServerJoined_retryCountsAsAlreadyJoined() = runTest {
    var stop = true
    val joinsThenWaits =
        object : CareCircleInviteRepository by fakeInvites {
          override suspend fun redeem(
              inviteCode: String,
              caregiverUid: String,
              caregiverEmail: String?,
          ): RedeemResult = SessionAccess.operation {
            val result = fakeInvites.redeem(inviteCode, caregiverUid, caregiverEmail)
            if (stop) awaitCancellation()
            result
          }
        }
    val vm = JoinCareCircleViewModel(SavedStateHandle(), auth, joinsThenWaits)
    vm.onCodeChange(code)
    vm.join()
    advanceUntilIdle()

    SessionAccess.freeze()
    advanceUntilIdle()
    assertEquals(JoinCareCircleError.FAILED, vm.state.error)

    SessionAccess.resume()
    stop = false
    // Like the real transaction, the invite was used up: put it back so the retry gets the
    // "already a member" answer rather than "invalid code"
    fakeInvites.setInvites(listOf(invite))
    vm.join()
    advanceUntilIdle()
    assertTrue(vm.state.hasJoined)
    assertTrue(vm.state.wasAlreadyMember)
    assertNull(vm.state.error)
  }

  @Test
  fun join_unexpectedFailure_showsFailed() = runTest {
    invites.error = IllegalStateException("boom")
    val vm = viewModel()
    vm.onCodeChange(code)
    vm.join()
    advanceUntilIdle()

    assertEquals(JoinCareCircleError.FAILED, vm.state.error)
    assertFalse(vm.state.isJoining)
    assertFalse(vm.state.hasJoined)
  }

  @Test
  fun join_notSignedIn_showsNotSignedIn_andRedeemsNothing() = runTest {
    auth.signOut()
    val vm = viewModel()
    vm.onCodeChange(code)
    vm.join()
    advanceUntilIdle()

    assertEquals(JoinCareCircleError.NOT_SIGNED_IN, vm.state.error)
    assertTrue(invites.redeemed.isEmpty())
  }

  @Test
  fun join_incompleteCode_doesNothing() = runTest {
    val vm = viewModel()
    vm.onCodeChange("ABC")
    val before = vm.state
    vm.join()
    advanceUntilIdle()

    assertEquals(before, vm.state)
    assertTrue(invites.redeemed.isEmpty())
  }

  @Test
  fun join_whileJoining_ignoresASecondJoinAndCodeChanges() = runTest {
    val gate = CompletableDeferred<Unit>()
    invites.gate = gate
    val vm = viewModel()
    vm.onCodeChange(code)
    vm.join()
    advanceUntilIdle()
    assertTrue(vm.state.isJoining)
    assertFalse(vm.state.canJoin)

    vm.join()
    vm.onCodeChange("OTHER")
    advanceUntilIdle()
    assertEquals(1, invites.redeemed.size)
    assertEquals(code, vm.state.code)

    gate.complete(Unit)
    advanceUntilIdle()
    assertFalse(vm.state.isJoining)
    assertTrue(vm.state.hasJoined)
  }

  @Test
  fun join_onceJoined_codeChangesAreIgnored() = runTest {
    val vm = viewModel()
    vm.onCodeChange(code)
    vm.join()
    advanceUntilIdle()

    vm.onCodeChange("")
    assertEquals(code, vm.state.code)
    assertTrue(vm.state.hasJoined)
  }
}
