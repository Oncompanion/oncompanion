// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.events

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.event.Event
import com.github.se.oncompanion.model.event.EventLookup
import com.github.se.oncompanion.model.event.EventRepository
import com.github.se.oncompanion.model.event.FakeEventRepository
import com.github.se.oncompanion.ui.VirtualClock
import com.github.se.oncompanion.ui.runTestOnVirtualMain
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowLooper

// Robolectric provides the main dispatcher used by viewModelScope
/** Tests of [EventsViewModel]. */
@RunWith(AndroidJUnit4::class)
class EventsViewModelTest {

  private fun event(id: String) =
      Event(
          id = id,
          title = "Event $id",
          place = "Place $id",
          startDateTime = LocalDateTime.of(2026, 10, 20, 12, 0),
          summary = "Summary $id",
          description = "Description $id",
      )

  /** Emits whatever list is in [events], like a live Firestore query. */
  private class LiveRepository(initial: List<Event>) : EventRepository {
    val events = MutableStateFlow(initial)

    override fun getUpcomingEvents(): Flow<List<Event>> = events

    override fun observeEvents(from: Instant, until: Instant): Flow<List<Event>> =
        flowOf(emptyList())

    override suspend fun getEvent(id: String): Event? = null

    override fun observeEvent(id: String): Flow<EventLookup> = emptyFlow()
  }

  /** Emits its events only once [release] is completed, to observe the loading state. */
  private class SuspendingRepository(private val events: List<Event>) : EventRepository {
    val release = CompletableDeferred<Unit>()

    override fun getUpcomingEvents(): Flow<List<Event>> = flow {
      release.await()
      emit(events)
    }

    override fun observeEvents(from: Instant, until: Instant): Flow<List<Event>> =
        flowOf(emptyList())

    override suspend fun getEvent(id: String): Event? = null

    override fun observeEvent(id: String): Flow<EventLookup> = emptyFlow()
  }

  /** Fails the first time it is observed, then emits [events]. */
  private class FailingOnceRepository(private val events: List<Event>) : EventRepository {
    var observations = 0

    override fun getUpcomingEvents(): Flow<List<Event>> = flow {
      if (observations++ == 0) throw IllegalStateException("no network")
      emit(events)
    }

    override fun observeEvents(from: Instant, until: Instant): Flow<List<Event>> =
        flowOf(emptyList())

    override suspend fun getEvent(id: String): Event? = null

    override fun observeEvent(id: String): Flow<EventLookup> = emptyFlow()
  }

  @Test
  fun defaultRepository_readsFirestore() {
    // Firebase isn't initialized in unit tests: reaching Firestore fails, which a fake wouldn't
    val viewModel = EventsViewModel()
    ShadowLooper.idleMainLooper()

    assertTrue(viewModel.uiState.value.hasError)
  }

  @Test
  fun emptyRepository_givesAnEmptyLoadedState() {
    val state = EventsViewModel(FakeEventRepository(emptyList())).uiState.value

    assertTrue(state.events.isEmpty())
    assertFalse(state.isLoading)
    assertFalse(state.hasError)
  }

  @Test
  fun stateIsLoading_untilTheRepositoryEmits() {
    val repository = SuspendingRepository(listOf(event("a")))
    val viewModel = EventsViewModel(repository)

    assertTrue(viewModel.uiState.value.isLoading)

    repository.release.complete(Unit)
    ShadowLooper.idleMainLooper()

    assertFalse(viewModel.uiState.value.isLoading)
    assertEquals(1, viewModel.uiState.value.events.size)
  }

  @Test
  fun newListFromTheRepository_updatesTheState() {
    val repository = LiveRepository(listOf(event("a")))
    val viewModel = EventsViewModel(repository)

    repository.events.value = listOf(event("a"), event("b"))
    ShadowLooper.idleMainLooper()

    assertEquals(listOf("a", "b"), viewModel.uiState.value.events.map { it.id })
  }

  @Test
  fun failingRepository_givesAnErrorState_andReloadRecovers() {
    val events = listOf(event("a"))
    val viewModel = EventsViewModel(FailingOnceRepository(events))

    assertTrue(viewModel.uiState.value.hasError)
    assertFalse(viewModel.uiState.value.isLoading)

    viewModel.loadEvents()

    assertFalse(viewModel.uiState.value.hasError)
    assertEquals(events, viewModel.uiState.value.events)
  }

  @Test
  fun errorAfterAFirstList_keepsTheEvents() {
    val events = listOf(event("a"))
    val failingLater =
        object : EventRepository {
          override fun getUpcomingEvents(): Flow<List<Event>> = flow {
            emit(events)
            throw IllegalStateException("connection lost")
          }

          override fun observeEvents(from: Instant, until: Instant): Flow<List<Event>> =
              flowOf(emptyList())

          override suspend fun getEvent(id: String): Event? = null

          override fun observeEvent(id: String): Flow<EventLookup> = emptyFlow()
        }

    val state = EventsViewModel(failingLater).uiState.value

    assertTrue(state.hasError)
    assertFalse(state.isLoading)
    assertEquals(events, state.events)
  }

  // ----- "Next 7 days" and "Later" -----

  private val today = LocalDate.of(2026, 12, 6)

  private fun eventOn(day: LocalDate) = event("$day").copy(startDateTime = day.atTime(10, 0))

  @Test
  fun nextDays_areSeven_todayIncluded_inTheGivenOrder() {
    val days = listOf(0L, 1L, 6L, 7L, 30L).map { today.plusDays(it) }
    val lastMinutes =
        eventOn(today.plusDays(6)).copy(id = "late", startDateTime = days[2].atTime(23, 59))

    val groups = groupEvents(days.map { eventOn(it) } + lastMinutes, today)

    assertEquals(days.take(3).map { "$it" } + "late", groups.nextDays.map { it.id })
    assertEquals(days.drop(3).map { "$it" }, groups.later.map { it.id })
    assertEquals(EventGroups(emptyList(), emptyList()), groupEvents(emptyList(), today))
  }

  @Test
  fun nextDays_goOnIntoTheNextYear() {
    val groups = groupEvents(listOf(eventOn(LocalDate.of(2027, 1, 3))), LocalDate.of(2026, 12, 28))
    assertEquals(1, groups.nextDays.size)
  }

  @Test
  @OptIn(ExperimentalCoroutinesApi::class)
  fun followToday_movesAnEventToTheNextDaysAtMidnight_alsoInALaterList() = runTestOnVirtualMain {
    val zone = ZoneId.of("Europe/Zurich")
    val event = eventOn(today.plusDays(7))
    val repository = LiveRepository(listOf(event))
    val beforeMidnight = today.atTime(23, 59).atZone(zone).toInstant()
    val viewModel = EventsViewModel(repository, VirtualClock(testScheduler, beforeMidnight, zone))
    val following = viewModel.followToday()
    runCurrent()
    assertEquals(EventGroups(emptyList(), listOf(event)), viewModel.uiState.value.groups)

    advanceTimeBy(2.minutes)
    assertEquals(EventGroups(listOf(event), emptyList()), viewModel.uiState.value.groups)

    // A list received after midnight is grouped by the new day
    val later = eventOn(today.plusDays(8))
    repository.events.value = listOf(event, later)
    runCurrent()
    assertEquals(EventGroups(listOf(event), listOf(later)), viewModel.uiState.value.groups)
    following.cancel()
  }
}
