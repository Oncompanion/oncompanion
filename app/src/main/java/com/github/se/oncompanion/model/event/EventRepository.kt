// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.event

import java.time.Instant
import kotlinx.coroutines.flow.Flow

/** Reads the Ligue's support events. Events are the same for every user and read-only. */
interface EventRepository {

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
   * Emits what the phone knows of the event with [id] now and every time it changes. It is only
   * [EventLookup.Gone] once the server says so: offline, an event never read on this phone is
   * [EventLookup.NotOnPhone], since it may well exist.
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

  /** The server says it doesn't exist (or it can't be read). */
  data object Gone : EventLookup

  /** Not on this phone, and the server not reached yet: offline, it may well exist. */
  data object NotOnPhone : EventLookup
}
