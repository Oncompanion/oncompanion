// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.carecircle

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CareCircleInvite
import com.github.se.oncompanion.model.carecircle.CareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.CareCircleInviteRepositoryProvider
import com.github.se.oncompanion.model.carecircle.RedeemResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Why joining a care circle failed, so the screen can show the right message. */
enum class JoinCareCircleError {
  /** Unknown, mistyped, already used or expired invite code: they aren't told apart. */
  INVALID_CODE,
  /** Joining needs a connection, as only the server knows if the code is still valid. */
  OFFLINE,
  /** Nobody is signed in (e.g. the session expired): the user has to sign in again. */
  NOT_SIGNED_IN,
  /** Anything else. */
  FAILED,
}

/** Where the caregiver is in joining a patient's care circle. */
sealed interface JoinPhase {
  /** Typing the invite code, or fixing it after a failed try. */
  data object Typing : JoinPhase

  /** The invite code is being checked on the server. */
  data object Joining : JoinPhase

  /**
   * The caregiver is in the patient's circle: the screen shows the confirmation.
   *
   * @property patientFirstName the first name of the patient whose circle it is
   * @property wasAlreadyMember the caregiver was already in that circle before this code
   */
  data class Joined(val patientFirstName: String, val wasAlreadyMember: Boolean) : JoinPhase
}

/**
 * What the "Join a care circle" screen shows.
 *
 * @property code the normalized invite code, with at most ten letters and digits
 * @property phase where the caregiver is in joining
 * @property error why the last try failed, until the user changes the code
 */
data class JoinCareCircleUiState(
    val code: String = "",
    val phase: JoinPhase = JoinPhase.Typing,
    val error: JoinCareCircleError? = null,
) {
  /** The invite code is being checked on the server. */
  val isJoining: Boolean
    get() = phase == JoinPhase.Joining

  /** The caregiver is in the patient's circle: the screen shows the confirmation. */
  val hasJoined: Boolean
    get() = phase is JoinPhase.Joined

  /** The code has as many letters and digits as an invite code, and nothing is in progress. */
  val canJoin: Boolean
    get() =
        CareCircleInvite.normalizeInviteCode(code).length == CareCircleInvite.INVITE_CODE_LENGTH &&
            phase == JoinPhase.Typing
}

/**
 * Lets a caregiver join a patient's care circle with the invite code the patient shared. A wrong
 * invite code keeps the caregiver on the screen to fix it.
 *
 * @property savedState keeps the typed code, so it survives Android stopping the app in the
 *   background (e.g. while the caregiver reads the code in their messages)
 */
class JoinCareCircleViewModel(
    private val savedState: SavedStateHandle,
    private val authRepository: AuthRepository = AuthRepositoryProvider.repository,
    private val inviteRepository: CareCircleInviteRepository =
        CareCircleInviteRepositoryProvider.repository,
) : ViewModel() {

  private val _uiState =
      MutableStateFlow(
          JoinCareCircleUiState(
              code =
                  savedState.get<String>(CODE)
                      ?: com.github.se.oncompanion.demo.DemoBuild.INVITE_CODE
          )
      )
  val uiState: StateFlow<JoinCareCircleUiState> = _uiState.asStateFlow()

  /**
   * Stores at most ten normalized code characters, preserving formatted clipboard codes. Ignored
   * while joining and once joined. Editing clears the error about the previous code.
   */
  fun onCodeChange(value: String) {
    _uiState.update {
      if (it.phase != JoinPhase.Typing) it
      else
          it.copy(
              code =
                  CareCircleInvite.normalizeInviteCode(value)
                      .take(CareCircleInvite.INVITE_CODE_LENGTH),
              error = null,
          )
    }
    savedState[CODE] = _uiState.value.code
  }

  /**
   * Redeems the invite code for the signed-in caregiver, if [JoinCareCircleUiState.canJoin]. Being
   * in the circle already counts as joined, so the caregiver isn't stuck on the screen.
   */
  fun join() {
    val state = _uiState.value
    if (!state.canJoin) return
    val user = authRepository.currentUser
    if (user == null) {
      _uiState.update { it.copy(error = JoinCareCircleError.NOT_SIGNED_IN) }
      return
    }
    _uiState.update { it.copy(phase = JoinPhase.Joining, error = null) }
    viewModelScope.launch {
      val result =
          try {
            inviteRepository.redeem(state.code, user.uid, user.email)
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            Log.e(TAG, "Joining a care circle failed", e)
            null
          }
      _uiState.update {
        when (result) {
          is RedeemResult.Joined ->
              it.copy(phase = JoinPhase.Joined(result.patientFirstName, wasAlreadyMember = false))
          is RedeemResult.AlreadyMember ->
              it.copy(phase = JoinPhase.Joined(result.patientFirstName, wasAlreadyMember = true))
          RedeemResult.InvalidOrUsed ->
              it.copy(phase = JoinPhase.Typing, error = JoinCareCircleError.INVALID_CODE)
          RedeemResult.Offline ->
              it.copy(phase = JoinPhase.Typing, error = JoinCareCircleError.OFFLINE)
          null -> it.copy(phase = JoinPhase.Typing, error = JoinCareCircleError.FAILED)
        }
      }
    }
  }

  private companion object {
    const val TAG = "JoinCareCircleViewModel"
    const val CODE = "code"
  }
}
