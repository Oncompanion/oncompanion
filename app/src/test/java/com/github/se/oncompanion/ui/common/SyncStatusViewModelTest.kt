// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.common

import com.github.se.oncompanion.model.session.FakeSyncStatus
import com.github.se.oncompanion.model.session.SyncState
import com.github.se.oncompanion.ui.common.SyncStatusViewModel.Companion.SHOWN_AT_LEAST
import com.github.se.oncompanion.ui.common.SyncStatusViewModel.Companion.SHOW_AFTER
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** Tests of [SyncStatusViewModel], on virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
class SyncStatusViewModelTest {
  // Main stays set until the ViewModels' coroutines, which outlive each test, are done with it
  private val dispatcher = StandardTestDispatcher()
  private val status = FakeSyncStatus()

  @Before
  fun setUp() {
    Dispatchers.setMain(dispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private fun TestScope.shownAfter(viewModel: SyncStatusViewModel, waited: Duration) =
      advanceTimeBy(waited).let { viewModel.uiState.value }

  @Test
  fun asksWhetherChangesAreLeftFromTheLastRun() =
      runTest(dispatcher) {
        SyncStatusViewModel(status)
        assertEquals(1, status.refreshes)
      }

  @Test
  fun aChangeThatSyncsWithinTheWaitShowsNothing() =
      runTest(dispatcher) {
        val viewModel = SyncStatusViewModel(status)
        status.state.value = SyncState.PENDING
        assertEquals(SyncState.SYNCED, shownAfter(viewModel, SHOW_AFTER - 1.milliseconds))
        status.state.value = SyncState.SYNCED
        assertEquals(SyncState.SYNCED, shownAfter(viewModel, SHOW_AFTER * 10))
      }

  @Test
  fun aChangeStillWaitingShows_untilItSyncs() =
      runTest(dispatcher) {
        val viewModel = SyncStatusViewModel(status)
        status.state.value = SyncState.PENDING
        assertEquals(SyncState.PENDING, shownAfter(viewModel, SHOW_AFTER + 1.milliseconds))
        // However long it waits
        assertEquals(SyncState.PENDING, shownAfter(viewModel, SHOW_AFTER * 100))
        status.state.value = SyncState.SYNCED
        runCurrent()
        assertEquals(SyncState.SYNCED, viewModel.uiState.value)
      }

  @Test
  fun onceShownItStaysLongEnoughToRead_evenWhenTheChangeSyncsAtOnce() =
      runTest(dispatcher) {
        val viewModel = SyncStatusViewModel(status)
        status.state.value = SyncState.PENDING
        advanceTimeBy(SHOW_AFTER + 1.milliseconds)
        // Synced, or the session ended, right after the line appeared
        status.reset()
        assertEquals(SyncState.PENDING, shownAfter(viewModel, SHOWN_AT_LEAST - 2.milliseconds))
        assertEquals(SyncState.SYNCED, shownAfter(viewModel, 2.milliseconds))
      }

  @Test
  fun theNextChangeWaitsAgainBeforeShowing() =
      runTest(dispatcher) {
        val viewModel = SyncStatusViewModel(status)
        status.state.value = SyncState.PENDING
        advanceTimeBy(SHOW_AFTER + SHOWN_AT_LEAST)
        status.state.value = SyncState.SYNCED
        runCurrent()

        status.state.value = SyncState.PENDING
        assertEquals(SyncState.SYNCED, shownAfter(viewModel, SHOW_AFTER - 1.milliseconds))
        assertEquals(SyncState.PENDING, shownAfter(viewModel, 2.milliseconds))
      }
}
