// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>
// Co-authored-by: Codex <noreply@openai.com>

package com.github.se.oncompanion.ui.profile

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.se.oncompanion.domain.auth.SignOut
import com.github.se.oncompanion.domain.auth.SignOutProvider
import com.github.se.oncompanion.domain.auth.SignOutState
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.model.user.UserProfile
import com.github.se.oncompanion.model.user.UserProfileRepository
import com.github.se.oncompanion.model.user.UserProfileRepositoryProvider
import java.time.Instant
import java.time.LocalDate
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * The profile details needed by the read-only Profile screen.
 *
 * @property firstName the user's first name
 * @property familyName the user's family name, if they gave it
 * @property cancerType the patient's cancer type, if they gave it
 * @property email the account's email, if it has one
 * @property memberSince when the profile was created, if known
 * @property hospital the patient's hospital, if they gave it
 * @property dateOfBirth a calendar day, shown as is (no time zone conversion); null when not set
 * @property role the user's role, which Settings needs to reopen the right tour
 */
data class ProfileDetails(
    val firstName: String,
    val familyName: String?,
    val cancerType: String?,
    val email: String?,
    val memberSince: Instant?,
    val hospital: String?,
    val dateOfBirth: LocalDate? = null,
    val role: Role = Role.PATIENT,
)

/** What the Profile screen displays while resolving the signed-in user's profile. */
sealed interface ProfileUiState {
  /** The profile is being read. */
  data object Loading : ProfileUiState

  /** Nobody is signed in. */
  data object SignedOut : ProfileUiState

  /** The signed-in account has no profile. */
  data object MissingProfile : ProfileUiState

  /**
   * The profile is read.
   *
   * @property details what the screen shows
   */
  data class Loaded(val details: ProfileDetails) : ProfileUiState

  /** The profile couldn't be read. */
  data object Error : ProfileUiState

  /**
   * Confirmation retains the current screen until sign-out starts; failures allow retry.
   *
   * @property profile the state shown behind the dialog
   * @property isSigningOut the user confirmed and signing out is under way
   * @property failed signing out failed; the user can try again
   * @property pendingChanges some changes aren't saved online yet, so signing out would lose them
   */
  data class ConfirmingSignOut(
      val profile: ProfileUiState,
      val isSigningOut: Boolean = false,
      val failed: Boolean = false,
      val pendingChanges: Boolean = false,
  ) : ProfileUiState

  /** Firebase is signed out and credential cleanup has finished; the host opens Login. */
  data object SignOutComplete : ProfileUiState
}

/** Observes the authenticated profile and handles confirmed sign-out. */
@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModel(
    private val authRepository: AuthRepository = AuthRepositoryProvider.repository,
    private val profileRepository: UserProfileRepository = UserProfileRepositoryProvider.repository,
    private val signOut: SignOut = SignOutProvider.signOut,
) : ViewModel() {

  private val _uiState = MutableStateFlow<ProfileUiState>(ProfileUiState.Loading)
  val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

  private var observation: Job? = null

  init {
    observeProfile()
    viewModelScope.launch {
      signOut.state.collect { phase ->
        val current = _uiState.value as? ProfileUiState.ConfirmingSignOut
        when (phase) {
          SignOutState.NEEDS_DISCARD_CONFIRMATION ->
              if (current != null) {
                _uiState.value = current.copy(isSigningOut = false, pendingChanges = true)
              }
          SignOutState.CLEANING,
          SignOutState.FAILED -> {
            observation?.cancel()
            _uiState.value = ProfileUiState.ConfirmingSignOut(ProfileUiState.SignedOut, true)
          }
          SignOutState.COMPLETE ->
              if (current != null) {
                observation?.cancel()
                _uiState.value = ProfileUiState.SignOutComplete
              }
          else -> Unit
        }
      }
    }
  }

  /** Restarts observing after a profile or authentication error. */
  fun retry() {
    if (
        _uiState.value is ProfileUiState.ConfirmingSignOut ||
            _uiState.value == ProfileUiState.SignOutComplete
    )
        return
    observeProfile()
  }

  /** Opens confirmation without changing the authenticated session. */
  fun requestSignOut() {
    val state = _uiState.value
    if (
        state !is ProfileUiState.ConfirmingSignOut &&
            state != ProfileUiState.SignedOut &&
            state != ProfileUiState.SignOutComplete
    ) {
      _uiState.value = ProfileUiState.ConfirmingSignOut(state)
    }
  }

  /** Dismisses confirmation while keeping the current session and profile. */
  fun cancelSignOut() {
    val state = _uiState.value as? ProfileUiState.ConfirmingSignOut ?: return
    if (!state.isSigningOut) {
      if (state.pendingChanges) signOut.staySignedIn()
      _uiState.value = state.profile
    }
  }

  /** Synchronizes first; only an explicit second confirmation may discard offline changes. */
  fun confirmSignOut(clearCredentialState: suspend () -> Unit) {
    val state = _uiState.value as? ProfileUiState.ConfirmingSignOut ?: return
    if (state.isSigningOut) return
    _uiState.value = state.copy(isSigningOut = true, failed = false)
    if (state.pendingChanges) signOut.discard(clearCredentialState)
    else signOut.begin(clearCredentialState)
  }

  private fun observeProfile() {
    observation?.cancel()
    _uiState.value = ProfileUiState.Loading
    observation = viewModelScope.launch {
      authRepository
          .observeCurrentUser()
          .flatMapLatest { user ->
            if (user == null) {
              flowOf(ProfileUiState.SignedOut)
            } else {
              profileRepository.observeProfile(user.uid).map { profile ->
                profileState(profile, user.email)
              }
            }
          }
          .catch { error ->
            if (error is CancellationException) throw error
            Log.e(TAG, "Couldn't observe the signed-in user's profile", error)
            emit(ProfileUiState.Error)
          }
          .collect { profile -> applyProfileState(profile) }
    }
  }

  private fun profileState(profile: UserProfile?, email: String?): ProfileUiState {
    if (profile == null) return ProfileUiState.MissingProfile
    return ProfileUiState.Loaded(
        ProfileDetails(
            firstName = profile.firstName,
            familyName = profile.familyName,
            // Only a patient has a cancer type: one stored on a caregiver's profile isn't shown
            cancerType = profile.cancerType.takeIf { profile.role == Role.PATIENT },
            hospital = profile.hospital,
            email = email,
            memberSince = profile.createdAt,
            dateOfBirth = profile.dateOfBirth,
            role = profile.role,
        )
    )
  }

  // Sign-out owns the screen once it starts. Before confirmation, refresh behind the dialog.
  private fun applyProfileState(profile: ProfileUiState) {
    val confirmation = _uiState.value as? ProfileUiState.ConfirmingSignOut
    if (confirmation == null) {
      _uiState.value = profile
    } else if (!confirmation.isSigningOut && profile != ProfileUiState.SignedOut) {
      _uiState.value = confirmation.copy(profile = profile)
    }
  }

  private companion object {
    const val TAG = "ProfileViewModel"
  }
}
