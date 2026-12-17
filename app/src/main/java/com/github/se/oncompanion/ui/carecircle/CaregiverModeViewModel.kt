// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.carecircle

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.se.oncompanion.domain.carecircle.CareAccess
import com.github.se.oncompanion.domain.carecircle.ResolveCareCircleAccess
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.CareCircleInviteRepositoryProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch

/** The patient a caregiver chose in "Whose care?", whose care the app then shows. */
data class ChosenPatient(val uid: String, val firstName: String)

/**
 * Caregiver mode: the patient chosen in "Whose care?", or `null` in patient mode. One instance for
 * the whole app, so every screen knows whose care it shows. Kept in [savedState], so the choice
 * survives Android stopping the app in the background.
 *
 * It also follows the caregiver's access to the chosen patient: once the patient removes them from
 * their circle, it leaves caregiver mode and raises [lostAccess] with their first name, so the app
 * stops showing a screen that can no longer read anything and tells the caregiver why. And it
 * follows the patient's first name, so a new one shows while their care is open.
 *
 * @param circles the circles the caregiver joined, with each patient's current first name
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CaregiverModeViewModel(
    private val savedState: SavedStateHandle,
    private val auth: AuthRepository = AuthRepositoryProvider.repository,
    private val resolveAccess: ResolveCareCircleAccess = ResolveCareCircleAccess(auth),
    private val circles: CareCircleInviteRepository = CareCircleInviteRepositoryProvider.repository,
) : ViewModel() {

  private val _patient =
      MutableStateFlow(
          savedState.get<String>(UID)?.let { uid ->
            savedState.get<String>(FIRST_NAME)?.let { ChosenPatient(uid, it) }
          }
      )

  /** The chosen patient, or `null` in patient mode. */
  val patient: StateFlow<ChosenPatient?> = _patient.asStateFlow()

  private val _lostAccess = MutableStateFlow<String?>(null)

  /**
   * The first name of the chosen patient once they removed the caregiver from their circle, until
   * the app has taken them back to choosing whose care to follow ([accessLossHandled]); else null.
   */
  val lostAccess: StateFlow<String?> = _lostAccess.asStateFlow()

  init {
    viewModelScope.launch {
      followChosen("access to") { uid ->
            resolveAccess(uid)
                // Signing out also denies the access, but that is not a removal: sign-out handles
                // it
                .filter { it == CareAccess.Denied && auth.currentUser != null }
                .map { uid }
          }
          .collect { uid ->
            val removedBy = _patient.value?.takeIf { it.uid == uid } ?: return@collect
            leave()
            _lostAccess.value = removedBy.firstName
          }
    }
    viewModelScope.launch {
      followChosen("name of") { uid ->
            val caregiver = auth.currentUser?.uid ?: return@followChosen emptyFlow()
            circles.observeJoinedCircles(caregiver).mapNotNull { joined ->
              joined.circles.firstOrNull { it.patientUid == uid }
            }
          }
          .collect { circle ->
            // A damaged copy without a name keeps the one already shown
            if (_patient.value?.uid == circle.patientUid && circle.patientFirstName.isNotBlank()) {
              show(ChosenPatient(circle.patientUid, circle.patientFirstName))
            }
          }
    }
  }

  /**
   * Follows [source] for the chosen patient's uid, so a new name doesn't start it again. When it
   * fails, only this patient's follow ends: the next patient chosen is still followed. [what] names
   * it in the log.
   */
  private fun <T> followChosen(what: String, source: (String) -> Flow<T>): Flow<T> =
      _patient
          .map { it?.uid }
          .distinctUntilChanged()
          .flatMapLatest { uid ->
            if (uid == null) emptyFlow()
            else
                source(uid).catch { e ->
                  if (e is CancellationException) throw e
                  // The screens show their own error; nothing more here
                  Log.w(TAG, "Couldn't follow the $what the patient: ${e.javaClass.simpleName}")
                }
          }

  /** The app took the caregiver back to choosing whose care to follow after [lostAccess]. */
  fun accessLossHandled() {
    _lostAccess.value = null
  }

  /** Shows [patient]'s care from now on, until another patient is chosen or [leave]. */
  fun choose(patient: FollowedPatient) = show(ChosenPatient(patient.uid, patient.firstName))

  private fun show(patient: ChosenPatient) {
    savedState[UID] = patient.uid
    savedState[FIRST_NAME] = patient.firstName
    _patient.value = patient
  }

  /** Back to patient mode, on signing out, so the next person to sign in starts afresh. */
  fun leave() {
    savedState.remove<String>(UID)
    savedState.remove<String>(FIRST_NAME)
    _patient.value = null
  }

  private companion object {
    const val TAG = "CaregiverModeViewModel"
    const val UID = "caregiverModePatientUid"
    const val FIRST_NAME = "caregiverModePatientFirstName"
  }
}
