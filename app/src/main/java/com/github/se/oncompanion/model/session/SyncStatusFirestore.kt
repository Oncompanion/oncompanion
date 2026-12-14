// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.session

import com.google.android.gms.tasks.Task
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * [SyncStatus] read from Firestore's queue of writes: [SyncState.PENDING] from a [refresh] until
 * `waitForPendingWrites()` succeeds, which means the server answered every change queued by then.
 *
 * A wait that fails or is cancelled proves nothing (Firestore cancels waits when the signed-in user
 * changes), so the status stays [SyncState.PENDING] and one new wait starts. If that one fails too,
 * the status stays [SyncState.PENDING] until the next [refresh] or [reset], rather than retrying in
 * a loop while Firestore is closing.
 *
 * Each [refresh] and [reset] takes a new ticket, and only the latest ticket's answer counts. A
 * later wait covers every write an earlier one did, so an earlier answer never ends a later wait,
 * and an answer from before [reset] (the session that ended) is never applied to the next one.
 *
 * @param pendingWrites starts a wait for the writes queued so far; throws an
 *   [IllegalStateException] when Firestore can't be used (not started, or the session is closing)
 */
class SyncStatusFirestore internal constructor(private val pendingWrites: () -> Task<Void>) :
    SyncStatus {
  /**
   * Waits on the app's Firestore, resolved at each [refresh] so a closed session's is never kept.
   */
  constructor() : this({ SessionAccess.firestore().waitForPendingWrites() })

  /** Waits on [db], e.g. the emulator's in tests. */
  constructor(db: FirebaseFirestore) : this({ db.waitForPendingWrites() })

  private val lock = Any()
  private var latest = 0L
  private val mutableState = MutableStateFlow(SyncState.SYNCED)

  override val state: StateFlow<SyncState> = mutableState.asStateFlow()

  override fun refresh() = wait(retryOnFailure = true)

  private fun wait(retryOnFailure: Boolean) {
    val ticket = synchronized(lock) { ++latest }
    val answered =
        try {
          pendingWrites()
        } catch (_: IllegalStateException) {
          // No Firestore to ask: Firebase isn't started (unit tests) or sign-out is closing it,
          // which resets the status anyway
          return
        }
    synchronized(lock) { if (ticket == latest) mutableState.value = SyncState.PENDING }
    answered.addOnCompleteListener(Runnable::run) { task ->
      if (task.isSuccessful) settle(ticket)
      // An ended session's failure is ignored: reset already cleared its status
      else if (retryOnFailure && isLatest(ticket)) wait(retryOnFailure = false)
    }
  }

  override fun reset() {
    synchronized(lock) {
      latest++
      mutableState.value = SyncState.SYNCED
    }
  }

  private fun isLatest(ticket: Long) = synchronized(lock) { ticket == latest }

  private fun settle(ticket: Long) {
    synchronized(lock) { if (ticket == latest) mutableState.value = SyncState.SYNCED }
  }
}
