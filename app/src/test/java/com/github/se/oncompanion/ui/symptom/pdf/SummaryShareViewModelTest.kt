// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom.pdf

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Tests of [SummaryShareViewModel]. */
@OptIn(ExperimentalCoroutinesApi::class)
// Robolectric, for the bitmap of the PDF's first page
@RunWith(AndroidJUnit4::class)
class SummaryShareViewModelTest {

  private val dispatcher = StandardTestDispatcher()
  private val maker = FakeSummaryPdfMaker()

  private fun pdf(fileName: String) =
      SummaryPdf(
          fileName = fileName,
          title = "Symptoms summary",
          subtitle = "Alex · 12 Oct – 7 Nov 2026",
          chart = SummaryPdfChart("Chart", "Hint", emptyList(), emptyList(), emptyMap(), "Legend"),
          table = SummaryPdfTable(emptyList(), emptyList()),
          entriesTitle = "Entries by day",
          days = emptyList(),
          footer = "Footer",
          pageFormat = "%1\$d / %2\$d",
      )

  private val october = pdf("Symptoms summary 12 Oct – 7 Nov 2026")

  @Before
  fun useTheTestDispatcher() {
    Dispatchers.setMain(dispatcher)
  }

  @After
  fun putTheMainDispatcherBack() {
    Dispatchers.resetMain()
  }

  @Test
  fun opening_makesThePdf_thenShowsIt() =
      runTest(dispatcher) {
        maker.gate = CompletableDeferred()
        val viewModel = SummaryShareViewModel(maker)
        assertEquals(SummaryShareUiState.Closed, viewModel.uiState.value)

        viewModel.open(october)
        advanceUntilIdle()
        assertEquals(SummaryShareUiState.Making, viewModel.uiState.value)

        maker.gate!!.complete(Unit)
        advanceUntilIdle()
        assertEquals(SummaryShareUiState.Ready(maker.result.getOrThrow()), viewModel.uiState.value)
        assertEquals(listOf(october), maker.made)
      }

  @Test
  fun openingAgain_asARotationDoes_keepsThePdfMade() =
      runTest(dispatcher) {
        val viewModel = SummaryShareViewModel(maker)
        viewModel.open(october)
        advanceUntilIdle()

        viewModel.open(pdf("Another"))
        advanceUntilIdle()

        assertEquals(listOf(october), maker.made)
        assertEquals(SummaryShareUiState.Ready(maker.result.getOrThrow()), viewModel.uiState.value)
      }

  @Test
  fun aPdfThatCantBeMade_isAFailure_andRetryMakesItAgain() =
      runTest(dispatcher) {
        val ready = maker.result
        maker.result = Result.failure(IllegalStateException("Disk full"))
        val viewModel = SummaryShareViewModel(maker)
        viewModel.open(october)
        advanceUntilIdle()
        assertEquals(SummaryShareUiState.Failed, viewModel.uiState.value)

        maker.result = ready
        viewModel.retry()
        advanceUntilIdle()

        assertEquals(SummaryShareUiState.Ready(ready.getOrThrow()), viewModel.uiState.value)
        assertEquals(listOf(october, october), maker.made)
      }

  @Test
  fun retry_beforeOpening_makesNothing() =
      runTest(dispatcher) {
        val viewModel = SummaryShareViewModel(maker)

        viewModel.retry()
        advanceUntilIdle()

        assertEquals(SummaryShareUiState.Closed, viewModel.uiState.value)
        assertEquals(emptyList<SummaryPdf>(), maker.made)
      }

  @Test
  fun closing_deletesThePdf_andOpeningAgainMakesANewOne() =
      runTest(dispatcher) {
        val viewModel = SummaryShareViewModel(maker)
        viewModel.open(october)
        advanceUntilIdle()

        viewModel.close()
        advanceUntilIdle()
        assertEquals(SummaryShareUiState.Closed, viewModel.uiState.value)
        assertEquals(1, maker.clears)

        val november = pdf("Symptoms summary 1 – 7 Nov 2026")
        viewModel.open(november)
        advanceUntilIdle()
        assertEquals(listOf(october, november), maker.made)
      }

  @Test
  fun closing_whileThePdfIsMade_stopsWaitingForIt_andDeletesIt() =
      runTest(dispatcher) {
        maker.gate = CompletableDeferred()
        val viewModel = SummaryShareViewModel(maker)
        viewModel.open(october)
        advanceUntilIdle()

        viewModel.close()
        maker.gate!!.complete(Unit)
        advanceUntilIdle()

        // The PDF finished after closing isn't shown
        assertEquals(SummaryShareUiState.Closed, viewModel.uiState.value)
        assertEquals(1, maker.clears)
      }

  @Test
  fun leavingTheSummary_withoutClosing_stillDeletesThePdf() =
      runTest(dispatcher) {
        val store = ViewModelStore()
        val factory = viewModelFactory { initializer { SummaryShareViewModel(maker) } }
        val viewModel = ViewModelProvider.create(store, factory)[SummaryShareViewModel::class]
        viewModel.open(october)
        advanceUntilIdle()

        store.clear()
        advanceUntilIdle()

        assertEquals(1, maker.clears)
      }
}
