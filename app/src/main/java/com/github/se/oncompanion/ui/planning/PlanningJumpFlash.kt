// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.planning

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.platform.testTag
import com.github.se.oncompanion.model.planning.PlanningItem
import com.github.se.oncompanion.resources.C
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive

/**
 * The entries of the List that flash, and how strongly at this frame: [alpha] goes from 1 to 0.
 *
 * @property keys the keys of the flashing entries; empty when none flashes
 * @property alpha how much of the flash color covers them
 */
internal class JumpFlash {
  var keys: Set<String> by mutableStateOf(emptySet())
    private set

  private val animatable = Animatable(0f)
  val alpha: Float
    get() = animatable.value

  /**
   * Lights [flashing] for [FLASH_HOLD_MS], fades them out over [FLASH_FADE_MS], then clears them.
   */
  suspend fun play(flashing: Set<String>) {
    keys = flashing
    animatable.snapTo(1f)
    delay(FLASH_HOLD_MS)
    animatable.animateTo(0f, tween(FLASH_FADE_MS))
    keys = emptySet()
  }
}

/**
 * Plays [state]'s pending jump, the entries a grid opened in the List: once its day is read, it
 * scrolls [listState] to the first of them, they flash for [FLASH_HOLD_MS] then fade out over
 * [FLASH_FADE_MS]. [onJumpShown] clears the jump once the scroll reaches them, so a List rebuilt
 * before then (a rotation mid-scroll) plays it again, and one rebuilt later doesn't. The user's own
 * scroll during it ends the jump without a flash. Entries no longer listed (deleted meanwhile) are
 * left out: the day just shows, and the jump is cleared.
 *
 * @param hasHeader whether the list starts with the screen's header, which shifts its rows by one
 */
@Composable
internal fun rememberJumpFlash(
    state: PlanningUiState,
    listState: LazyListState,
    hasHeader: Boolean,
    onJumpShown: (PlanningListJump) -> Unit,
): JumpFlash {
  val flash = remember { JumpFlash() }
  // The flash plays with the list as it is then: its entries, its scroll and its header
  val currentOnJumpShown by rememberUpdatedState(onJumpShown)
  val currentState by rememberUpdatedState(state)
  val currentList by rememberUpdatedState(listState)
  val currentHasHeader by rememberUpdatedState(hasHeader)
  // Clearing the jump changes [PlanningUiState.pendingJump]: the scroll and the flash play on
  // their own key, so clearing it doesn't cancel them
  var playing by remember { mutableStateOf<PlanningListJump?>(null) }
  val jump = state.pendingJump.takeIf { !state.isLoading }
  LaunchedEffect(jump) { if (jump != null) playing = jump }
  // Its own key, not [playing], which the effect above may already have changed
  val toPlay = playing
  LaunchedEffect(toPlay) {
    val shown = toPlay ?: return@LaunchedEffect
    val keys = shown.keys.intersect(currentState.items.map { it.key }.toSet())
    val index = agendaIndex(currentState, currentHasHeader) { it.key in keys }
    if (index >= 0) {
      try {
        currentList.animateScrollToItem(index)
      } catch (stopped: CancellationException) {
        // Leaving the screen (a rotation) keeps the jump for the List rebuilt next; the user's
        // own scroll stopped it instead: it ends there, without a flash
        if (!isActive) throw stopped
        currentOnJumpShown(shown)
        return@LaunchedEffect
      }
    }
    // Reached (or nothing to reach): a rotation from here on doesn't play it again
    currentOnJumpShown(shown)
    if (index >= 0) flash.play(keys)
  }
  return flash
}

/**
 * The index in the agenda's list of the first entry that matches [predicate], counting the header,
 * the error card and the two section headings as the list lays them out; -1 when none does.
 */
private fun agendaIndex(
    state: PlanningUiState,
    hasHeader: Boolean,
    predicate: (PlanningItem) -> Boolean,
): Int {
  var index = (if (hasHeader) 1 else 0) + (if (state.hasError) 1 else 0)
  for (section in listOf(state.untimedItems, state.scheduledItems)) {
    if (section.isEmpty()) continue
    index++
    val found = section.indexOfFirst(predicate)
    if (found >= 0) return index + found
    index += section.size
  }
  return -1
}

/**
 * The [row] of [item], covered while it flashes by the primary color at [FLASH_OPACITY] times
 * [alpha], in the row's rounded shape.
 */
@Composable
internal fun FlashedRow(item: PlanningItem, alpha: Float, row: @Composable () -> Unit) {
  val color = MaterialTheme.colorScheme.primary.copy(alpha = FLASH_OPACITY * alpha)
  val radius = MaterialTheme.shapes.large.topStart
  Box(
      Modifier.testTag(C.Tag.planningListFlash(item.key)).drawWithContent {
        drawContent()
        val corner = radius.toPx(size, this)
        drawRoundRect(color, cornerRadius = CornerRadius(corner, corner))
      }
  ) {
    row()
  }
}

// How long the entries a grid opened stay lit, how long they fade, and how strong the light is
internal const val FLASH_HOLD_MS = 1_000L
internal const val FLASH_FADE_MS = 600
private const val FLASH_OPACITY = 0.24f
