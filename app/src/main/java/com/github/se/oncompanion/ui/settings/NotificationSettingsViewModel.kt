// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.settings

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.reminder.NotificationCategory
import com.github.se.oncompanion.model.reminder.NotificationPreferences
import com.github.se.oncompanion.model.reminder.NotificationPreferencesRepository
import com.github.se.oncompanion.model.reminder.NotificationPreferencesRepositoryProvider
import com.github.se.oncompanion.ui.reminder.ReminderAccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * What the Notifications settings show: the patient's saved choices and what Android allows.
 *
 * @property preferences the signed-in patient's choices, or `null` until they are read
 * @property readFailed the choices couldn't be read
 * @property access what Android allows the reminders, or `null` until it is checked
 */
data class NotificationSettingsUiState(
    val preferences: NotificationPreferences? = null,
    val readFailed: Boolean = false,
    val access: ReminderAccess? = null,
) {
  /** Whether at least one kind of reminder is on, so Android's access matters. */
  val anyOn: Boolean
    get() = preferences?.let { it.appointments || it.events || it.medications } == true
}

/**
 * Lets the patient turn each kind of reminder, and the symptoms summary card, on or off. The
 * reminders and the Overview follow the saved choice on their own, so this only saves it; it
 * returns at once, also offline.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class NotificationSettingsViewModel(
    private val repository: NotificationPreferencesRepository =
        NotificationPreferencesRepositoryProvider.repository,
    private val auth: AuthRepository = AuthRepositoryProvider.repository,
) : ViewModel() {
  private val state = MutableStateFlow(NotificationSettingsUiState())
  /** The choices as saved on the phone, and Android's access as last checked by the screen. */
  val uiState: StateFlow<NotificationSettingsUiState> = state.asStateFlow()
  private var observation: Job? = null

  init {
    retry()
  }

  /** Reads the choices again, after [NotificationSettingsUiState.readFailed]. */
  fun retry() {
    observation?.cancel()
    state.update { it.copy(readFailed = false) }
    observation = viewModelScope.launch {
      try {
        auth
            .observeCurrentUser()
            .flatMapLatest { user ->
              if (user == null) flowOf(null) else repository.observe(user.uid)
            }
            .collect { preferences -> state.update { it.copy(preferences = preferences) } }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.e(TAG, "Couldn't read the notification preferences", e)
        state.update { it.copy(readFailed = true) }
      }
    }
  }

  /** Turns the reminders of [category] on or off, as [enabled] says, leaving the others alone. */
  fun setEnabled(category: NotificationCategory, enabled: Boolean) = save {
    repository.set(it, category, enabled)
  }

  /**
   * Turns the symptoms summary card of the Overview on or off, as [enabled] says, leaving the
   * reminders alone.
   */
  fun setSummaryCard(enabled: Boolean) = save { repository.setSummaryCard(it, enabled) }

  /** Saves a choice of the signed-in patient with [write], given their uid; nothing signed out. */
  private fun save(write: suspend (String) -> Unit) {
    val uid = auth.currentUser?.uid ?: return
    viewModelScope.launch {
      try {
        write(uid)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        // Only a session closing for sign-out refuses the write; the switch shows the saved choice
        Log.w(TAG, "The notification preference wasn't saved: ${e.javaClass.simpleName}")
      }
    }
  }

  /** Shows what Android allows now, as the screen [access] checked on resume or after a dialog. */
  fun refresh(access: ReminderAccess) {
    state.update { it.copy(access = access) }
  }

  private companion object {
    const val TAG = "NotificationSettings"
  }
}
