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
import com.github.se.oncompanion.domain.reminder.CaregiverAppointmentReminderAccess
import com.github.se.oncompanion.domain.reminder.CaregiverAppointmentRemindersProvider
import com.github.se.oncompanion.domain.reminder.CaregiverEventReminderAccess
import com.github.se.oncompanion.domain.reminder.CaregiverEventRemindersProvider
import com.github.se.oncompanion.domain.reminder.CaregiverMedicationReminderAccess
import com.github.se.oncompanion.domain.reminder.CaregiverMedicationRemindersProvider
import com.github.se.oncompanion.domain.reminder.EventReminderSync
import com.github.se.oncompanion.domain.reminder.EventRemindersProvider
import com.github.se.oncompanion.domain.reminder.MedicationReminderSync
import com.github.se.oncompanion.domain.reminder.ReconcileAppointmentReminders
import com.github.se.oncompanion.domain.reminder.ReconcileCaregiverAppointmentReminders
import com.github.se.oncompanion.domain.reminder.ReconcileCaregiverEventReminders
import com.github.se.oncompanion.domain.reminder.ReconcileCaregiverMedicationReminders
import com.github.se.oncompanion.domain.reminder.ReconcileEventReminders
import com.github.se.oncompanion.domain.reminder.ReconcileMedicationReminders
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.reminder.ReminderRecovery
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.model.user.UserProfileRepository
import com.github.se.oncompanion.model.user.UserProfileRepositoryProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Scheduling status and an account-checked navigation request, never display content.
 *
 * @property appointmentSync where scheduling the appointment reminders is
 * @property medicationSync where scheduling the medication reminders is
 * @property eventSync where scheduling the registered event reminders is
 * @property caregiverMedicationSync where scheduling the medication reminders of the patients a
 *   caregiver follows is
 * @property caregiverAppointmentSync the followed patients' appointment scheduling outcome
 * @property caregiverEventSync the followed patients' confirmed event scheduling outcome
 * @property target what a tapped reminder asks to open, once checked against the signed-in account;
 *   `null` when there is none
 */
data class RemindersUiState(
    val appointmentSync: AppointmentReminderSync = AppointmentReminderSync.IDLE,
    val medicationSync: MedicationReminderSync = MedicationReminderSync.IDLE,
    val target: ReminderTarget? = null,
    val eventSync: EventReminderSync = EventReminderSync.IDLE,
    val caregiverMedicationSync: MedicationReminderSync = MedicationReminderSync.IDLE,
    val caregiverAppointmentSync: AppointmentReminderSync = AppointmentReminderSync.IDLE,
    val caregiverEventSync: EventReminderSync = EventReminderSync.IDLE,
)

/**
 * Keeps the phone's alarms in step with the patient's appointments, medications and confirmed
 * events, and a caregiver's with shared appointments, medications and events, while the app runs,
 * and checks a tapped reminder against the signed-in account. Owns one collector of each across
 * rotation; no permission dialogs or dependency on a screen's lifetime.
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
    private val eventReminders: ReconcileEventReminders = EventRemindersProvider.coordinator,
    private val caregiverMedicationReminders: ReconcileCaregiverMedicationReminders =
        CaregiverMedicationRemindersProvider.coordinator,
    private val caregiverAppointments: ReconcileCaregiverAppointmentReminders =
        CaregiverAppointmentRemindersProvider.coordinator,
    private val caregiverAccess: CaregiverAppointmentReminderAccess =
        CaregiverAppointmentReminderAccess(auth, profiles),
    private val renewals: Flow<Long> = ReminderRecovery.renewals,
    private val caregiverEvents: ReconcileCaregiverEventReminders =
        CaregiverEventRemindersProvider.coordinator,
    private val caregiverEventAccess: CaregiverEventReminderAccess =
        CaregiverEventReminderAccess(auth, profiles),
    private val caregiverMedicationAccess: CaregiverMedicationReminderAccess =
        CaregiverMedicationReminderAccess(auth, profiles),
) : ViewModel(), SessionMemory {
  private val mutable = MutableStateFlow(RemindersUiState())
  /** Current scheduling outcome and a one-shot navigation target. */
  val uiState = mutable.asStateFlow()
  private val refreshes = MutableStateFlow(0L)

  init {
    signOut.register(this)
    viewModelScope.launch {
      // A daily renewal while the app stays open collects again too, from the live data
      combine(refreshes, renewals, signOut.state) { _, _, phase -> phase }
          .collectLatest { phase ->
            if (phase == SignOutState.IDLE || phase == SignOutState.COMPLETE) {
              // All categories run independently: a failure in one never stops the others
              coroutineScope {
                launch {
                  caregiverEvents.observe(repairUndelivered = true).collect { result ->
                    mutable.update { it.copy(caregiverEventSync = result) }
                  }
                }
                launch {
                  caregiverAppointments.observe(repairUndelivered = true).collect { result ->
                    mutable.update { it.copy(caregiverAppointmentSync = result) }
                  }
                }
                launch {
                  appointmentReminders.observe(repairUndelivered = true).collect { result ->
                    mutable.update { it.copy(appointmentSync = result) }
                  }
                }
                launch {
                  eventReminders.observe(repairUndelivered = true).collect { result ->
                    mutable.update { it.copy(eventSync = result) }
                  }
                }
                launch {
                  medicationReminders.observe(repairUndelivered = true).collect { result ->
                    mutable.update { it.copy(medicationSync = result) }
                  }
                }
                launch {
                  caregiverMedicationReminders.observe(repairUndelivered = true).collect { result ->
                    mutable.update { it.copy(caregiverMedicationSync = result) }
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
            mutable.update { it.copy(target = null) }
            if (request == null || user == null) return@collectLatest
            val wanted = targetOf(request)
            if (user.uid != request[0] || wanted == null) {
              handled()
              return@collectLatest
            }
            try {
              val access =
                  when (wanted.kind) {
                    ReminderTarget.Kind.CAREGIVER_APPOINTMENT ->
                        caregiverAccess.observe(user.uid, wanted.id)
                    ReminderTarget.Kind.CAREGIVER_EVENT ->
                        caregiverEventAccess.observe(user.uid, wanted.id)
                    ReminderTarget.Kind.CAREGIVER_PRESCRIPTION ->
                        caregiverMedicationAccess.observe(user.uid, wanted.id)
                    else -> null
                  }
              if (access != null) {
                access.collect { patient ->
                  mutable.update {
                    it.copy(
                        target =
                            patient?.let { wanted.copy(patientFirstName = it.patientFirstName) }
                    )
                  }
                }
                return@collectLatest
              }
              profiles.observeProfile(user.uid).collect { profile ->
                val target = SessionAccess.immediate {
                  wanted.takeIf {
                    auth.currentUser?.uid == request[0] && profile?.role == Role.PATIENT
                  }
                }
                mutable.update { it.copy(target = target) }
              }
            } catch (error: CancellationException) {
              throw error
            } catch (_: Exception) {
              mutable.update { it.copy(target = null) }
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
  fun open(owner: String, target: ReminderTarget) {
    if (owner.isBlank() || target.id.isBlank()) return
    saved[PENDING] = listOf(owner, target.kind.name, target.id)
  }

  /** Consumes before navigating, so recreation cannot open the same request again. */
  fun handled() {
    saved[PENDING] = null
    mutable.update { it.copy(target = null) }
  }

  /** Checks the live account once more immediately before navigation. */
  fun consume(): Boolean =
      try {
        SessionAccess.immediate {
          val request = saved.get<List<String>>(PENDING)
          val allowed =
              request != null &&
                  auth.currentUser?.uid == request[0] &&
                  mutable.value.target?.let {
                    it.copy(patientFirstName = null) == targetOf(request)
                  } == true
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

  // A saved request is [owner, kind, id]; anything else, e.g. from an older version, is dropped
  private fun targetOf(request: List<String>): ReminderTarget? {
    if (request.size != 3) return null
    val kind = ReminderTarget.Kind.entries.find { it.name == request[1] } ?: return null
    return ReminderTarget(kind, request[2])
  }

  private companion object {
    const val PENDING = "reminder_request"
  }
}
