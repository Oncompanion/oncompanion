// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.session

import kotlinx.coroutines.flow.MutableStateFlow

/** [SyncStatus] whose [state] the test sets, counting the calls it receives. */
class FakeSyncStatus : SyncStatus {
  /** The status shown; set it to [SyncState.PENDING] to act as if a change were waiting. */
  override val state = MutableStateFlow(SyncState.SYNCED)

  /** How many times [refresh] was called. */
  var refreshes = 0
    private set

  /** How many times [reset] was called. */
  var resets = 0
    private set

  override fun refresh() {
    refreshes++
  }

  override fun reset() {
    resets++
    state.value = SyncState.SYNCED
  }
}
