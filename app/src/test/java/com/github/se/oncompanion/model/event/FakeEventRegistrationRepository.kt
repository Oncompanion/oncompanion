// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.event

import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.model.session.RejectingServer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * In-memory [EventRegistrationRepository] shared by unit tests, separated by uid. Like Firestore,
 * confirming twice keeps one confirmation. It doesn't check whether the event has started: that is
 * the rules' job, tested on the emulator. [serverRejectsWrites] and [rejectPendingWrites] simulate
 * a server that rejects writes after they returned.
 *
 * @param rejectedWrites where [rejectPendingWrites] reports the writes it undoes
 */
class FakeEventRegistrationRepository(rejectedWrites: RejectedWrites = RejectedWrites()) :
    EventRegistrationRepository {
  /** Each uid's confirmations, by event id. */
  private val store = MutableStateFlow<Map<String, Map<String, EventRegistration>>>(emptyMap())

  /** When set, observing fails with this exception when collection starts. */
  var observeError: Exception? = null

  /** When set, confirming and removing fail with this exception without changing anything. */
  var writeError: Exception? = null

  private val server = RejectingServer<Map<String, Map<String, EventRegistration>>>(rejectedWrites)

  /** When true, writes still return as usual, until [rejectPendingWrites] undoes them. */
  var serverRejectsWrites by server::rejectsWrites

  /**
   * The server rejects the writes saved since [serverRejectsWrites]: they are undone and reported.
   */
  fun rejectPendingWrites() = server.reject { store.value = it }

  /** The events [uid] confirmed, for assertions. */
  fun registeredEventIds(uid: String): Set<String> = store.value[uid].orEmpty().keys

  /** [uid]'s confirmation for [eventId], with who added it, for assertions. */
  fun registration(uid: String, eventId: String): EventRegistration? =
      store.value[uid]?.get(eventId)

  override fun observeRegistration(uid: String, eventId: String): Flow<EventRegistration?> {
    requirePathSegment(uid)
    requirePathSegment(eventId)
    return flow {
      observeError?.let { throw it }
      emitAll(store.map { it[uid]?.get(eventId) }.distinctUntilChanged())
    }
  }

  override fun observeRegisteredEventIds(uid: String): Flow<Set<String>> {
    requirePathSegment(uid)
    return flow {
      observeError?.let { throw it }
      emitAll(store.map { it[uid].orEmpty().keys }.distinctUntilChanged())
    }
  }

  override fun confirm(uid: String, eventId: String, by: EventRegistration) {
    requirePathSegment(uid)
    requirePathSegment(eventId)
    writeError?.let { throw it }
    server.saving(store.value)
    store.update { it + (uid to (it[uid].orEmpty() + (eventId to by))) }
  }

  /** The notices sent with each removal, in order: the patient's uid and the notice. */
  val removalNotices = mutableListOf<Pair<String, CircleNotification>>()

  override fun remove(uid: String, eventId: String, notice: CircleNotification?) {
    requirePathSegment(uid)
    requirePathSegment(eventId)
    require(
        notice == null ||
            (notice.isValid() &&
                notice.kind == NotificationKind.REGISTRATION_REMOVED &&
                notice.itemId == eventId)
    ) {
      "Invalid removal notice"
    }
    writeError?.let { throw it }
    notice?.let { removalNotices += uid to it }
    server.saving(store.value)
    store.update { it + (uid to (it[uid].orEmpty() - eventId)) }
  }

  private fun requirePathSegment(value: String) {
    require(value.isNotBlank() && '/' !in value) { "Invalid document path segment" }
  }
}
