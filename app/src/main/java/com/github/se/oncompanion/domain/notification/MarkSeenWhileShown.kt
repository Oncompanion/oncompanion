// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.notification

import android.util.Log
import com.github.se.oncompanion.model.notification.NotificationRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull

/**
 * The notifications a screen shows that are still unseen.
 *
 * @property uid the account they belong to: the one signed in when the screen showed them
 * @property ids their IDs ([com.github.se.oncompanion.model.notification.CircleNotification.id])
 */
data class UnseenOnScreen(val uid: String, val ids: Set<String>)

/**
 * Marks as seen the notifications of [unseenOnScreen] for as long as it is collected: those on
 * screen now, then each one that appears there later. `null` means the screen shows none (loading,
 * an error, nobody signed in).
 *
 * Only the IDs given are marked, so a notification the phone hasn't received yet, offline, stays
 * unseen: the person hasn't seen it. A write that fails is only logged and its notification stays
 * unseen, which only shows the dot a little longer; a failure of [unseenOnScreen] itself ends this
 * quietly. Either way, nothing is ever marked seen that wasn't on screen.
 */
suspend fun NotificationRepository.markSeenWhileShown(unseenOnScreen: Flow<UnseenOnScreen?>) {
  unseenOnScreen
      .filterNotNull()
      .filter { it.ids.isNotEmpty() }
      .distinctUntilChanged()
      // The type only: a Firestore error's message can name the document path (AGENTS.md)
      .catch {
        Log.w(TAG, "Couldn't follow the notifications on screen: ${it.javaClass.simpleName}")
      }
      .collect { (uid, ids) ->
        try {
          markSeen(uid, ids)
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          Log.w(TAG, "Couldn't mark the notifications seen: ${e.javaClass.simpleName}")
        }
      }
}

private const val TAG = "MarkSeenWhileShown"
