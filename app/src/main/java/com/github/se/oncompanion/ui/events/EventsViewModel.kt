// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.events

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.se.oncompanion.model.event.Event
import com.github.se.oncompanion.model.event.EventRepository
import com.github.se.oncompanion.model.event.EventRepositoryProvider
import com.github.se.oncompanion.ui.common.currentDay
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * What the Events tab shows.
 *
 * @property events the upcoming events, soonest first
 * @property isLoading true until the first list arrives
 * @property hasError true if the events couldn't be loaded; [events] then keeps the last list
 * @property today the current date, which decides which events are in the next 7 days
 */
data class EventsUiState(
    val events: List<Event> = emptyList(),
    val isLoading: Boolean = true,
    val hasError: Boolean = false,
    val today: LocalDate = LocalDate.now(),
) {
  /** The [events] under the headers the list shows them under. */
  val groups: EventGroups = groupEvents(events, today)
}

/**
 * The upcoming events as the list shows them.
 *
 * @property nextDays the events of the next 7 days, today included
 * @property later the events after that
 */
data class EventGroups(val nextDays: List<Event>, val later: List<Event>)

/**
 * Splits [events] into those of the next 7 days from [today] and those after, each in its given
 * order.
 */
internal fun groupEvents(events: List<Event>, today: LocalDate): EventGroups {
  val (nextDays, later) =
      events.partition { it.startDateTime.toLocalDate() < today.plusDays(NEXT_DAYS) }
  return EventGroups(nextDays, later)
}

/** How many days "Next 7 days" covers, today included. */
private const val NEXT_DAYS = 7L

/**
 * Observes the Ligue's upcoming events for the Events tab.
 *
 * @param clock the current time, in the time zone the events' times are given in
 */
class EventsViewModel(
    private val repository: EventRepository = EventRepositoryProvider.repository,
    private val clock: Clock = Clock.systemDefaultZone(),
) : ViewModel() {

  private val _uiState = MutableStateFlow(EventsUiState(today = LocalDate.now(clock)))
  val uiState: StateFlow<EventsUiState> = _uiState.asStateFlow()

  private var observation: Job? = null

  init {
    loadEvents()
  }

  /** Starts (or, after an error, restarts) observing the upcoming events. */
  fun loadEvents() {
    observation?.cancel()
    _uiState.value = _uiState.value.copy(isLoading = true, hasError = false)
    observation = viewModelScope.launch {
      repository
          .getUpcomingEvents()
          .catch { e ->
            Log.e(TAG, "Failed to load events", e)
            // Keep the events already shown: a temporary failure shouldn't empty the list
            _uiState.update { it.copy(isLoading = false, hasError = true) }
          }
          .collect { events ->
            _uiState.update { it.copy(events = events, isLoading = false, hasError = false) }
          }
    }
  }

  /**
   * Keeps the current date right, so an event moves to "Next 7 days" while the list is open:
   * updates it now, then at each midnight, until the returned job is cancelled. The screen runs it
   * while it is shown.
   */
  fun followToday(): Job = viewModelScope.launch {
    currentDay(clock).collect { today -> _uiState.update { it.copy(today = today) } }
  }

  private companion object {
    const val TAG = "EventsViewModel"
  }
}
