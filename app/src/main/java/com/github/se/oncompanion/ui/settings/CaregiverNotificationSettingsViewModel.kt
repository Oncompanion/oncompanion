// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.settings

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.CareCircleInviteRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CareCircleMembership
import com.github.se.oncompanion.model.carecircle.CareCircleRepository
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.reminder.NotificationCategory
import com.github.se.oncompanion.model.reminder.NotificationPreferences
import com.github.se.oncompanion.model.reminder.NotificationPreferencesRepository
import com.github.se.oncompanion.model.reminder.NotificationPreferencesRepositoryProvider
import com.github.se.oncompanion.ui.reminder.ReminderAccess
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onEmpty
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The caregiver's reminder choices for one patient they follow.
 *
 * @property patientUid the patient's uid
 * @property firstName the patient's first name, as copied when the caregiver joined
 * @property shared what the patient lets this caregiver see
 * @property preferences the caregiver's own choices for this patient
 */
data class FollowedReminders(
    val patientUid: String,
    val firstName: String,
    val shared: Set<CarePermission>,
    val preferences: NotificationPreferences = NotificationPreferences(),
) {
  /** Whether the patient shares the section that [category]'s reminders come from. */
  fun isShared(category: NotificationCategory): Boolean = sectionOf(category) in shared

  /** Whether the caregiver gets [category]'s reminders: on, and shared. */
  fun isOn(category: NotificationCategory): Boolean =
      isShared(category) && preferences.isOn(category)

  companion object {
    /** The section a patient shares for the reminders of [category] to reach the caregiver. */
    fun sectionOf(category: NotificationCategory): CarePermission =
        when (category) {
          NotificationCategory.APPOINTMENTS -> CarePermission.PLANNING
          NotificationCategory.EVENTS -> CarePermission.EVENTS
          NotificationCategory.MEDICATIONS -> CarePermission.PRESCRIPTIONS
        }
  }
}

/**
 * What the caregiver's Notifications settings show.
 *
 * @property patients the patients they follow, sorted by first name, or `null` until read
 * @property readFailed the patients or the choices couldn't be read
 * @property access what Android allows the reminders, or `null` until it is checked
 */
data class CaregiverNotificationSettingsUiState(
    val patients: List<FollowedReminders>? = null,
    val readFailed: Boolean = false,
    val access: ReminderAccess? = null,
) {
  /** Whether at least one reminder reaches the caregiver, so Android's access matters. */
  val anyOn: Boolean
    get() = patients.orEmpty().any { p -> NotificationCategory.entries.any(p::isOn) }
}

/**
 * Lets a caregiver turn each kind of reminder on or off for each patient they follow. Their choices
 * are their own: the patient's never change them. Saving returns at once, also offline.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CaregiverNotificationSettingsViewModel(
    private val preferences: NotificationPreferencesRepository =
        NotificationPreferencesRepositoryProvider.repository,
    private val auth: AuthRepository = AuthRepositoryProvider.repository,
    private val invites: CareCircleInviteRepository = CareCircleInviteRepositoryProvider.repository,
    private val circles: CareCircleRepository = CareCircleRepositoryProvider.repository,
) : ViewModel() {
  private val state = MutableStateFlow(CaregiverNotificationSettingsUiState())
  /** The followed patients with the caregiver's choices, and Android's access. */
  val uiState: StateFlow<CaregiverNotificationSettingsUiState> = state.asStateFlow()
  private var observation: Job? = null

  init {
    retry()
  }

  /** Reads the patients and choices again, after a failed read. */
  fun retry() {
    observation?.cancel()
    state.update { it.copy(readFailed = false) }
    observation =
        auth
            .observeCurrentUser()
            .flatMapLatest { user ->
              if (user == null) flowOf(null)
              else {
                val patients: Flow<List<FollowedReminders>?> = followed(user.uid)
                // Loading until read: neither another account's patients nor those read before a
                // failure show meanwhile
                patients.onStart { emit(null) }
              }
            }
            .onEach { patients -> state.update { it.copy(patients = patients) } }
            .catch { e ->
              Log.e(TAG, "Couldn't read the followed patients' notification choices", e)
              state.update { it.copy(readFailed = true) }
            }
            .launchIn(viewModelScope)
  }

  /** Turns the reminders of [category] for [patientUid] on or off, as [enabled] says. */
  fun setEnabled(patientUid: String, category: NotificationCategory, enabled: Boolean) {
    val uid = auth.currentUser?.uid ?: return
    viewModelScope.launch {
      // Only a session closing for sign-out refuses the write; the switch shows the saved choice
      runCatching { preferences.setFollowed(uid, patientUid, category, enabled) }
          .onFailure { Log.w(TAG, "A choice wasn't saved: ${it.javaClass.simpleName}") }
    }
  }

  /** Shows what Android allows now, as the screen [access] checked on resume or after a dialog. */
  fun refresh(access: ReminderAccess) {
    state.update { it.copy(access = access) }
  }

  // The patients who still have the caregiver in their circle, with what they share and the
  // caregiver's choices; one whose answer isn't confirmed yet is left out until it is
  private fun followed(caregiverUid: String): Flow<List<FollowedReminders>> =
      combine(
          invites.observeJoinedCircles(caregiverUid).flatMapLatest { joined ->
            combine(
                    joined.circles.map { circle ->
                      circles.observeMembership(circle.patientUid, caregiverUid).map {
                        (it as? CareCircleMembership.Member)?.let { m ->
                          FollowedReminders(
                              circle.patientUid,
                              circle.patientFirstName,
                              m.member.permissions,
                          )
                        }
                      }
                    }
                ) {
                  it.filterNotNull()
                }
                // Following nobody: combining no circle gives nothing
                .onEmpty { emit(emptyList()) }
          },
          preferences.observeFollowed(caregiverUid),
      ) { patients, choices ->
        patients
            .map { p -> choices[p.patientUid]?.let { p.copy(preferences = it) } ?: p }
            .sortedBy { it.firstName.lowercase() }
      }

  private companion object {
    const val TAG = "CaregiverNotifications"
  }
}
