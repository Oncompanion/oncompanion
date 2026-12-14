// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.common

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.se.oncompanion.model.session.SyncState
import com.github.se.oncompanion.model.session.SyncStatus
import com.github.se.oncompanion.model.session.SyncStatusProvider
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * What the main tabs' [SyncStatusLine] shows: the app's [SyncStatus], made calm to read. A change
 * that reaches the server within [SHOW_AFTER], as most do online, shows nothing; once shown, the
 * line stays at least [SHOWN_AT_LEAST], so it never flickers. One for the whole session, so moving
 * between tabs never starts the wait again.
 */
class SyncStatusViewModel(status: SyncStatus = SyncStatusProvider.syncStatus) : ViewModel() {
  private val shown = MutableStateFlow(SyncState.SYNCED)

  /** [SyncState.PENDING] while the line shows. */
  val uiState: StateFlow<SyncState> = shown.asStateFlow()

  init {
    // Changes left waiting when the app last closed, or saved before this ViewModel existed
    status.refresh()
    viewModelScope.launch {
      while (true) {
        status.state.first { it == SyncState.PENDING }
        val synced = withTimeoutOrNull(SHOW_AFTER) { status.state.first { it == SyncState.SYNCED } }
        if (synced == null) {
          shown.value = SyncState.PENDING
          delay(SHOWN_AT_LEAST)
          status.state.first { it == SyncState.SYNCED }
          shown.value = SyncState.SYNCED
        }
      }
    }
  }

  /** How long a change waits before the line shows, and how long the line stays at least. */
  companion object {
    val SHOW_AFTER = 2.seconds
    val SHOWN_AT_LEAST = 1500.milliseconds
  }
}
