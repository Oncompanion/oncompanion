// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.reminder

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.se.oncompanion.domain.auth.SessionMemory
import com.github.se.oncompanion.domain.auth.SignOut
import com.github.se.oncompanion.domain.auth.SignOutProvider
import com.github.se.oncompanion.domain.auth.SignOutState
import com.github.se.oncompanion.domain.reminder.AppointmentReminderSync
import com.github.se.oncompanion.domain.reminder.AppointmentRemindersProvider
import com.github.se.oncompanion.domain.reminder.MedicationReminderSync
import com.github.se.oncompanion.domain.reminder.ReconcileAppointmentReminders
import com.github.se.oncompanion.domain.reminder.ReconcileMedicationReminders
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.model.user.UserProfileRepository
import com.github.se.oncompanion.model.user.UserProfileRepositoryProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Scheduling status and an account-checked appointment navigation request, never display content.
 *
 * @property appointmentSync where scheduling the appointment reminders is
 * @property medicationSync where scheduling the medication reminders is
 * @property appointmentId the appointment a tapped reminder asks to open, once checked against the
 *   signed-in account; `null` when there is none
 */
data class RemindersUiState(
    val appointmentSync: AppointmentReminderSync = AppointmentReminderSync.IDLE,
    val medicationSync: MedicationReminderSync = MedicationReminderSync.IDLE,
    val appointmentId: String? = null,
)

/**
 * Keeps the phone's alarms in step with the patient's appointments and medications while the app
 * runs, and checks a tapped appointment reminder against the signed-in account. Owns one collector
 * of each across rotation; no permission dialogs or dependency on a screen's lifetime.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RemindersViewModel
@JvmOverloads
constructor(
    private val saved: SavedStateHandle,
    private val appointmentReminders: ReconcileAppointmentReminders =
        AppointmentRemindersProvider.coordinator,
    private val auth: AuthRepository = AuthRepositoryProvider.repository,
    private val profiles: UserProfileRepository = UserProfileRepositoryProvider.repository,
    private val signOut: SignOut = SignOutProvider.signOut,
    private val medicationReminders: ReconcileMedicationReminders = ReconcileMedicationReminders(),
) : ViewModel(), SessionMemory {
  private val mutable = MutableStateFlow(RemindersUiState())
  /** Current scheduling outcome and a one-shot navigation target. */
  val uiState = mutable.asStateFlow()
  private val refreshes = MutableStateFlow(0L)

  init {
    signOut.register(this)
    viewModelScope.launch {
      combine(refreshes, signOut.state) { _, phase -> phase }
          .collectLatest { phase ->
            if (phase == SignOutState.IDLE || phase == SignOutState.COMPLETE) {
              // Both run side by side: a failure of one never stops the other
              coroutineScope {
                launch {
                  appointmentReminders.observe(repairUndelivered = true).collect { result ->
                    mutable.update { it.copy(appointmentSync = result) }
                  }
                }
                launch {
                  medicationReminders.observe(repairUndelivered = true).collect { result ->
                    mutable.update { it.copy(medicationSync = result) }
                  }
                }
              }
            }
          }
    }
    viewModelScope.launch {
      combine(
              saved.getStateFlow<List<String>?>(PENDING, null),
              auth.observeCurrentUser(),
              refreshes,
          ) { request, user, _ ->
            request to user
          }
          .collectLatest { (request, user) ->
            mutable.update { it.copy(appointmentId = null) }
            if (request == null || user == null) return@collectLatest
            if (user.uid != request[0]) {
              handled()
              return@collectLatest
            }
            try {
              profiles.observeProfile(user.uid).collect { profile ->
                val target = SessionAccess.immediate {
                  request[1].takeIf {
                    auth.currentUser?.uid == request[0] && profile?.role == Role.PATIENT
                  }
                }
                mutable.update { it.copy(appointmentId = target) }
              }
            } catch (error: CancellationException) {
              throw error
            } catch (_: Exception) {
              mutable.update { it.copy(appointmentId = null) }
            }
          }
    }
  }

  /**
   * Recollects on every resume to retry failed reads and blocked notifications as well as repair
   * lost exact alarms. This intentionally also replaces undelivered alarms when access is
   * unchanged. Permission checks alone cannot tell whether an accepted alarm still exists; never
   * prompts.
   */
  fun refresh() {
    refreshes.value++
  }

  /**
   * Keeps only identifiers across sign-in and rotation; a different account discards the request.
   */
  fun open(owner: String, appointment: String) {
    if (owner.isBlank() || appointment.isBlank()) return
    saved[PENDING] = listOf(owner, appointment)
  }

  /** Consumes before navigating, so recreation cannot open the same request again. */
  fun handled() {
    saved[PENDING] = null
    mutable.update { it.copy(appointmentId = null) }
  }

  /** Checks the live account once more immediately before navigation. */
  fun consume(): Boolean =
      try {
        SessionAccess.immediate {
          val request = saved.get<List<String>>(PENDING)
          val allowed =
              request != null &&
                  auth.currentUser?.uid == request[0] &&
                  mutable.value.appointmentId == request[1]
          handled()
          allowed
        }
      } catch (_: IllegalStateException) {
        handled()
        false
      }

  override fun clear() {
    handled()
  }

  override fun onCleared() {
    signOut.unregister(this)
  }

  private companion object {
    const val PENDING = "appointment_reminder_request"
  }
}
