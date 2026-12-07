// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.tour

import androidx.lifecycle.SavedStateHandle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

/** Tests of [TourViewModel]. */
class TourViewModelTest {

  @Test
  fun eachMove_goesOneStep_andTheEndsAreFinishAndSkip() {
    // What a move does from each step of a three-step tour
    val cases =
        listOf(
            Triple(0, TourViewModel::next, TourUiState(1, 3)),
            Triple(1, TourViewModel::next, TourUiState(2, 3)),
            Triple(2, TourViewModel::next, TourUiState(2, 3, TourEnd.FINISHED)),
            Triple(2, TourViewModel::back, TourUiState(1, 3)),
            Triple(1, TourViewModel::back, TourUiState(0, 3)),
            Triple(0, TourViewModel::back, TourUiState(0, 3, TourEnd.SKIPPED)),
            Triple(1, TourViewModel::skip, TourUiState(1, 3, TourEnd.SKIPPED)),
        )
    for ((from, move, expected) in cases) {
      val viewModel = TourViewModel(3, SavedStateHandle(mapOf("tour_step" to from)))
      move(viewModel)
      assertEquals("$move from $from", expected, viewModel.uiState.value)
    }
  }

  @Test
  fun firstAndLast_areTheEndsOfTheTour_bothForASingleStep() {
    assertEquals(listOf(true, false, false), (0..2).map { TourUiState(it, 3).isFirst })
    assertEquals(listOf(false, false, true), (0..2).map { TourUiState(it, 3).isLast })
    assertEquals(true to true, TourUiState(0, 1).let { it.isFirst to it.isLast })
  }

  @Test
  fun theEnd_isTakenOnce() {
    val viewModel = TourViewModel(1, SavedStateHandle())
    assertNull(viewModel.takeEnd())
    viewModel.next()
    assertEquals(listOf(TourEnd.FINISHED, null), listOf(viewModel.takeEnd(), viewModel.takeEnd()))
  }

  @Test
  fun anEndedTour_movesNoMore() {
    for (end in listOf(TourViewModel::next, TourViewModel::skip)) {
      val viewModel = TourViewModel(1, SavedStateHandle())
      end(viewModel)
      val ended = viewModel.uiState.value
      viewModel.next()
      viewModel.back()
      viewModel.skip()
      assertEquals(ended, viewModel.uiState.value)
    }
  }

  @Test
  fun theStep_isKept_soANewViewModelResumesThere() {
    val saved = SavedStateHandle()
    TourViewModel(4, saved).apply {
      next()
      next()
    }
    assertEquals(2, TourViewModel(4, saved).uiState.value.step)
    // A step kept for a longer tour starts this one on its last step
    assertEquals(1, TourViewModel(2, saved).uiState.value.step)
  }

  @Test
  fun aTourWithoutSteps_isRefused() {
    assertThrows(IllegalArgumentException::class.java) { TourViewModel(0, SavedStateHandle()) }
  }
}
