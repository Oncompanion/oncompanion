// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.planning

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp

/**
 * Lets a sideways swipe move to the period before (swiping right) or after (swiping left) the one
 * [state] shows, within years 1 to 9999, as ‹ › do: Month's grid and the hour grids share it. A
 * vertical scroll inside keeps working, and so do taps.
 */
@Composable
internal fun Modifier.periodSwipe(state: PlanningUiState, actions: PlanningActions): Modifier {
  // The drag ends after a recomposition: it reads the state and actions of that moment
  val current by rememberUpdatedState(state)
  val currentActions by rememberUpdatedState(actions)
  val swipeDistance = with(LocalDensity.current) { SWIPE_DISTANCE.toPx() }
  var dragged by remember { mutableFloatStateOf(0f) }
  val dragState = rememberDraggableState { dragged += it }
  val swipe =
      remember(dragState, swipeDistance) {
        Modifier.draggable(
            dragState,
            Orientation.Horizontal,
            onDragStopped = {
              when {
                dragged > swipeDistance && current.canGoToPreviousPeriod ->
                    currentActions.onPreviousPeriod()
                dragged < -swipeDistance && current.canGoToNextPeriod ->
                    currentActions.onNextPeriod()
              }
              dragged = 0f
            },
        )
      }
  return then(swipe)
}

/** How far a sideways swipe goes before it changes the period. */
private val SWIPE_DISTANCE = 48.dp
