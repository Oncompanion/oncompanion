// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.tour

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** How a tour ended: the person left it early, or went through every step. */
enum class TourEnd {
  SKIPPED,
  FINISHED,
}

/**
 * Where the person is in a guided tour.
 *
 * @property step the step shown, from 0
 * @property stepCount how many steps the tour has
 * @property end how the tour ended, `null` while it runs
 */
data class TourUiState(val step: Int, val stepCount: Int, val end: TourEnd? = null) {
  /** The first step offers Start instead of Next, and no Back. */
  val isFirst: Boolean
    get() = step == 0

  /** The last step offers Finish instead of Next, and no Skip. */
  val isLast: Boolean
    get() = step == stepCount - 1
}

/**
 * Moves through a guided tour one step at a time, so the screen only shows the step it is given.
 * The step is kept in [savedStateHandle], so it survives a rotation and the app being stopped in
 * the background. Once the tour ended, nothing moves it any more: a second tap on Finish or Skip
 * ends it only once.
 *
 * @param stepCount how many steps the tour has, at least one
 * @param savedStateHandle where the step is kept
 */
class TourViewModel(
    stepCount: Int,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {

  init {
    require(stepCount > 0) { "A tour has at least one step" }
  }

  private val _uiState =
      MutableStateFlow(
          TourUiState(
              step = (savedStateHandle.get<Int>(STEP) ?: 0).coerceIn(0, stepCount - 1),
              stepCount = stepCount,
          )
      )

  /** The step shown, and how the tour ended once it did. */
  val uiState: StateFlow<TourUiState> = _uiState.asStateFlow()

  /** Next, or Start on the first step: the following step, and on the last one, Finish. */
  fun next() = move {
    if (it.isLast) it.copy(end = TourEnd.FINISHED) else it.copy(step = it.step + 1)
  }

  /**
   * Back, from the card or the system: the step before. On the first step, where the card has no
   * Back, it leaves the tour like Skip.
   */
  fun back() = move {
    if (it.isFirst) it.copy(end = TourEnd.SKIPPED) else it.copy(step = it.step - 1)
  }

  /** Skip: leaves the tour from any step. */
  fun skip() = move { it.copy(end = TourEnd.SKIPPED) }

  private var endTaken = false

  /**
   * How the tour ended, the first time it is asked once it did; `null` before, and after. The
   * screen reports the end with it, so a rotation before the screen is left doesn't report it
   * again.
   */
  fun takeEnd(): TourEnd? = _uiState.value.end?.takeUnless { endTaken }?.also { endTaken = true }

  private fun move(change: (TourUiState) -> TourUiState) {
    _uiState.update { if (it.end != null) it else change(it) }
    savedStateHandle[STEP] = _uiState.value.step
  }

  private companion object {
    const val STEP = "tour_step"
  }
}
