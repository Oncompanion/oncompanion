// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.session

import kotlinx.coroutines.flow.StateFlow

/** Whether every change made on this phone has reached the server. */
enum class SyncState {
  /** Nothing is waiting: the server has every change. */
  SYNCED,
  /** Some changes are saved only on this phone, waiting to be sent. */
  PENDING,
}

/**
 * The app-wide sync status, so the user can tell when changes are saved only on this phone.
 *
 * Writes return once saved on the device, and Firestore sends them when the connection allows.
 * [SessionAccess] calls [refresh] after each repository call and [reset] when the session ends.
 */
interface SyncStatus {
  /** [SyncState.PENDING] while a change is waiting to reach the server. */
  val state: StateFlow<SyncState>

  /** Looks again for changes waiting to be sent, e.g. after a write or when the app starts. */
  fun refresh()

  /** Forgets what the ending session was waiting for, so the next account never sees it. */
  fun reset()
}

/** Holds the app's [SyncStatus]. Tests replace [syncStatus] with their own instance. */
object SyncStatusProvider {
  /** Shared by [SessionAccess] and the screens that show the status. */
  @Volatile var syncStatus: SyncStatus = SyncStatusFirestore()
}
