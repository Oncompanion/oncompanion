// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.event

import java.time.Instant
import kotlinx.coroutines.flow.Flow

/** Reads the Ligue's support events. Events are the same for every user and read-only. */
interface EventRepository {
  /** Reads only previously cached event details for a finite background recovery pass. */
  suspend fun getCachedEvents(ids: Set<String>): List<Event> = ids.mapNotNull { getEvent(it) }

  /** Emits the upcoming events (starting from now), soonest first, and again when they change. */
  fun getUpcomingEvents(): Flow<List<Event>>

  /**
   * Emits the events starting from [from] (included) until [until] (excluded), soonest first, and
   * again when they change. Unlike [getUpcomingEvents], it includes past events, so Planning can
   * show the weeks before today.
   */
  fun observeEvents(from: Instant, until: Instant): Flow<List<Event>>

  /** Returns the event with [id], or `null` if it doesn't exist. */
  suspend fun getEvent(id: String): Event?

  /**
   * Emits what the phone knows of the event with [id] now and every time it changes. A missing
   * event is only [EventLookup.Gone] once the server says so: offline, an event never read on this
   * phone is [EventLookup.NotOnPhone], since it may well exist. Never emits the same value twice in
   * a row. The flow fails if the event can't be read (e.g. the security rules deny it).
   */
  fun observeEvent(id: String): Flow<EventLookup>
}

/** What the phone knows of one event of the catalogue. */
sealed interface EventLookup {
  /**
   * The event, as it is now.
   *
   * @property event the event read
   */
  data class Found(val event: Event) : EventLookup

  /**
   * It doesn't exist on the server, or it is stored without a field an event needs, or with one of
   * the wrong type.
   */
  data object Gone : EventLookup

  /** Not on this phone, and the server not reached yet: offline, it may well exist. */
  data object NotOnPhone : EventLookup
}
