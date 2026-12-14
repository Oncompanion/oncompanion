// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.notification

import android.util.Log
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.NotificationAction
import com.github.se.oncompanion.model.notification.NotificationRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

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

/**
 * The unseen notifications of [section] about an item a tab lists, for the account signed in to
 * [auth]: what the tab passes to [markSeenWhileShown]. [listed] gives the IDs of the items listed
 * now, empty while the list loads or can't be read. Only [section]'s notifications count: another
 * kind's item could have the same ID as one listed. A deletion or a removal never counts: a tab
 * doesn't show what is gone, and its news can reach the phone while the item is still listed.
 * `null` while nobody is signed in.
 */
fun NotificationRepository.unseenListedIn(
    section: CarePermission,
    auth: AuthRepository,
    listed: Flow<Set<String>>,
): Flow<UnseenOnScreen?> =
    unseenWhere(auth, listed) { notification, ids ->
      notification.section == section &&
          notification.kind.action != NotificationAction.REMOVED &&
          notification.kind.action != NotificationAction.DELETED &&
          notification.itemId in ids
    }

/**
 * The unseen notifications among those [shown] names by their IDs ([CircleNotification.id]), for
 * the account signed in to [auth]: what a page that shows one item passes to [markSeenWhileShown],
 * when what it shows says which news about the item it tells. `null` while nobody is signed in.
 */
fun NotificationRepository.unseenAmong(
    auth: AuthRepository,
    shown: Flow<Set<String>>,
): Flow<UnseenOnScreen?> = unseenWhere(auth, shown) { notification, ids -> notification.id in ids }

/**
 * The unseen notifications of the account signed in to [auth] that [matches] the IDs [on] gives,
 * now and on every change of either.
 */
@OptIn(ExperimentalCoroutinesApi::class)
private fun NotificationRepository.unseenWhere(
    auth: AuthRepository,
    on: Flow<Set<String>>,
    matches: (CircleNotification, Set<String>) -> Boolean,
): Flow<UnseenOnScreen?> =
    auth
        .observeCurrentUser()
        .map { it?.uid }
        .distinctUntilChanged()
        .flatMapLatest { uid ->
          if (uid == null) flowOf(null)
          else
              observeRecent(uid).combine(on) { notifications, ids ->
                UnseenOnScreen(
                    uid,
                    notifications.filter { !it.seen && matches(it, ids) }.map { it.id }.toSet(),
                )
              }
        }

private const val TAG = "MarkSeenWhileShown"
