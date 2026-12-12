// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.tour

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.se.oncompanion.R
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.LakeButton
import com.github.se.oncompanion.ui.common.LakeButtonStyle
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.elevation1
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * One step of a guided tour.
 *
 * @property target the key the part it rings is marked with ([tourTarget])
 * @property title the card's title, which screen readers announce as the dialog's name
 * @property text what the part does, in a line or two
 */
data class TourStep(val target: String, val title: String, val text: String)

/**
 * A guided tour over [content] (design: M3, "Tour · Patient · 2 of 10 · Next up"): everything is
 * dimmed except the part a step explains, which is ringed, and a card next to it says what it does.
 * [content] is only a picture: taps and screen readers never reach it.
 *
 * [onSkip] runs once the person leaves early (Skip, or Back on the first step), [onFinish] once
 * they finish the last step, even if the screen is recreated before it is left.
 *
 * @param steps the tour's steps, the same for its whole life: [viewModel] counts them once
 * @param bars the bars the screen is drawn behind: a part scrolled into view stays clear of them
 */
@Composable
fun TourScreen(
    steps: List<TourStep>,
    onSkip: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: TourViewModel = viewModel { TourViewModel(steps.size, createSavedStateHandle()) },
    bars: WindowInsets = WindowInsets.systemBars,
    content: @Composable () -> Unit,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val targets = remember { TourTargets() }
  val skipped by rememberUpdatedState(onSkip)
  val finished by rememberUpdatedState(onFinish)
  BackHandler(enabled = uiState.end == null, onBack = viewModel::back)
  val shown = steps[uiState.step].target
  // A part scrolled into view stays clear of the bars the screen is drawn behind
  val density = LocalDensity.current
  val clearAbove = bars.getTop(density) + with(density) { Spacing.sm.toPx() }
  val clearBelow = bars.getBottom(density) + with(density) { Spacing.sm.toPx() }
  SideEffect {
    targets.clearAbove = clearAbove
    targets.clearBelow = clearBelow
    targets.shown = shown
  }
  LaunchedEffect(uiState.end) {
    when (viewModel.takeEnd()) {
      TourEnd.SKIPPED -> skipped()
      TourEnd.FINISHED -> finished()
      null -> Unit
    }
  }
  Box(modifier.fillMaxSize()) {
    CompositionLocalProvider(LocalTourTargets provides targets) {
      Box(Modifier.fillMaxSize().clearAndSetSemantics {}) { content() }
    }
    TourOverlay(
        steps[uiState.step],
        uiState,
        targets,
        onNext = viewModel::next,
        onBack = viewModel::back,
        onSkip = viewModel::skip,
    )
  }
}

/**
 * The dimmed screen, the ring around [step]'s target in [targets] and the card pointing at it, as
 * [uiState] says. A target that isn't drawn gets no ring: the card then stands in the middle.
 */
@Composable
internal fun TourOverlay(
    step: TourStep,
    uiState: TourUiState,
    targets: TourTargets,
    onNext: () -> Unit,
    onBack: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
  val density = LocalDensity.current
  var origin by remember { mutableStateOf<LayoutCoordinates?>(null) }
  val ring =
      targets.boundsOf(step.target)?.let { window ->
        origin
            ?.takeIf { it.isAttached }
            ?.let { Rect(it.windowToLocal(window.topLeft), it.windowToLocal(window.bottomRight)) }
            ?.inflate(with(density) { RING_PADDING.toPx() })
      }
  val scrim = MaterialTheme.colorScheme.scrim.copy(alpha = SCRIM_ALPHA)
  val ringColor = MaterialTheme.colorScheme.primary
  Box(
      modifier
          .fillMaxSize()
          .onGloballyPositioned { origin = it }
          // Nothing under the tour can be tapped
          .pointerInput(Unit) {
            awaitEachGesture {
              do {
                val event = awaitPointerEvent()
                event.changes.forEach { it.consume() }
              } while (event.changes.any { it.pressed })
            }
          }
          .testTag(C.Tag.tour_overlay)
  ) {
    Canvas(
        Modifier.fillMaxSize().graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
    ) {
      drawRect(scrim)
      if (ring != null) {
        val corner = CornerRadius(RING_RADIUS.toPx())
        drawRoundRect(Color.Black, ring.topLeft, ring.size, corner, blendMode = BlendMode.Clear)
        drawRoundRect(ringColor, ring.topLeft, ring.size, corner, style = Stroke(RING_WIDTH.toPx()))
      }
    }
    if (ring != null) {
      // Where the ring is, for tests: the canvas above draws it
      with(density) {
        Spacer(
            Modifier.offset { IntOffset(ring.left.roundToInt(), ring.top.roundToInt()) }
                .size(ring.width.toDp(), ring.height.toDp())
                .testTag(C.Tag.tour_ring)
        )
      }
    }
    CardNextTo(ring) { TourCard(step, uiState, onNext, onBack, onSkip) }
  }
}

/** Where the card stands: beside the ring on one of its sides, or over it when none has room. */
private enum class CardSide {
  BELOW,
  ABOVE,
  START,
  END,
  OVER,
}

/**
 * The side of [ring] the card goes on, within [area]: below or above if the card is no taller than
 * the room there ([naturalHeight]), else beside it if that side is wide enough (a phone held
 * sideways) and the card's height there ([heightAt]) fits, else above or below with the card
 * scrolling, and over the ring only when even that leaves too little room to read.
 */
private fun cardSide(
    ring: Rect?,
    area: Rect,
    gap: Float,
    naturalHeight: Int,
    heightAt: (Int) -> Int,
    minWidth: Int,
    minHeight: Int,
): CardSide {
  if (ring == null) return CardSide.OVER
  val below = area.bottom - ring.bottom - gap
  val above = ring.top - gap - area.top
  val start = ring.left - gap - area.left
  val end = area.right - ring.right - gap
  val beside = if (end >= start) CardSide.END else CardSide.START
  val besideWidth = max(start, end)
  return when {
    naturalHeight <= below -> CardSide.BELOW
    naturalHeight <= above -> CardSide.ABOVE
    besideWidth >= minWidth && heightAt(besideWidth.toInt()) <= area.height -> beside
    max(above, below) >= minHeight -> if (below >= above) CardSide.BELOW else CardSide.ABOVE
    else -> CardSide.OVER
  }
}

/**
 * Places [card] next to [ring], as [cardSide] chooses, with the pointer between them; in the middle
 * when there is no ring. A card taller than its side scrolls, and covers the ring rather than
 * leaving the screen.
 */
@Composable
private fun CardNextTo(ring: Rect?, card: @Composable () -> Unit) {
  val insets = WindowInsets.safeDrawing
  val pointerColor = MaterialTheme.colorScheme.surfaceContainerLowest
  Layout(
      content = {
        card()
        Box(Modifier.size(POINTER_SIZE).rotate(45f).background(pointerColor))
      },
      modifier = Modifier.fillMaxSize(),
  ) { (cardMeasurable, pointerMeasurable), constraints ->
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    val edge = Spacing.lg.roundToPx()
    val area =
        Rect(
            (insets.getLeft(this, layoutDirection) + edge).toFloat(),
            (insets.getTop(this) + edge).toFloat(),
            (width - insets.getRight(this, layoutDirection) - edge).toFloat(),
            (height - insets.getBottom(this) - edge).toFloat(),
        )
    val gap = POINTER_GAP.toPx()
    val fullWidth = minOf(CARD_MAX_WIDTH.roundToPx(), width - 2 * Spacing.xxl.roundToPx())
    val side =
        cardSide(
            ring,
            area,
            gap,
            cardMeasurable.maxIntrinsicHeight(fullWidth),
            { cardMeasurable.maxIntrinsicHeight(minOf(it, fullWidth)) },
            MIN_CARD_WIDTH.roundToPx(),
            MIN_CARD_HEIGHT.roundToPx(),
        )
    val box = cardBox(side, ring, area, gap, fullWidth)
    val placed =
        cardMeasurable.measure(
            Constraints.fixedWidth(box.width.toInt()).copy(maxHeight = max(box.height.toInt(), 0))
        )
    val x = box.left.toInt()
    val y =
        when (side) {
          CardSide.ABOVE -> box.bottom.toInt() - placed.height
          CardSide.START,
          CardSide.END -> ((ring ?: area).center.y - placed.height / 2).toInt()
          CardSide.OVER -> overY(ring, area, placed.height)
          CardSide.BELOW -> box.top.toInt()
        }.coerceIn(area.top.toInt(), max(area.top.toInt(), area.bottom.toInt() - placed.height))
    val pointer = pointerMeasurable.measure(Constraints())
    layout(width, height) {
      placed.place(x, y)
      if (ring != null && side != CardSide.OVER) {
        val card =
            Rect(
                x.toFloat(),
                y.toFloat(),
                (x + placed.width).toFloat(),
                (y + placed.height).toFloat(),
            )
        val at = pointerAt(side, ring, card, Spacing.xl.toPx())
        pointer.place((at.x - pointer.width / 2).toInt(), (at.y - pointer.height / 2).toInt())
      }
    }
  }
}

/**
 * Where a card of [height] covering [ring] goes: against the edge of [area] farther from the ring,
 * so it hides as little of it as it can; in the middle when there is no ring.
 */
private fun overY(ring: Rect?, area: Rect, height: Int): Int =
    when {
      ring == null -> (area.center.y - height / 2).toInt()
      ring.center.y < area.center.y -> area.bottom.toInt() - height
      else -> area.top.toInt()
    }

/** The room the card has on [side] of [ring] within [area], at most [fullWidth] wide. */
private fun cardBox(side: CardSide, ring: Rect?, area: Rect, gap: Float, fullWidth: Int): Rect {
  val centered = area.center.x - fullWidth / 2f
  // Only OVER has no ring
  val next = ring ?: area
  return when (side) {
    CardSide.BELOW -> Rect(centered, next.bottom + gap, centered + fullWidth, area.bottom)
    CardSide.ABOVE -> Rect(centered, area.top, centered + fullWidth, next.top - gap)
    CardSide.START -> {
      val right = next.left - gap
      Rect(max(area.left, right - fullWidth), area.top, right, area.bottom)
    }
    CardSide.END -> {
      val left = next.right + gap
      Rect(left, area.top, minOf(area.right, left + fullWidth), area.bottom)
    }
    CardSide.OVER -> Rect(centered, area.top, centered + fullWidth, area.bottom)
  }
}

/**
 * Where the pointer's center goes: on the [card]'s edge facing [ring], in line with the ring's
 * middle but at least [reach] from the card's corners.
 */
private fun pointerAt(side: CardSide, ring: Rect, card: Rect, reach: Float): Offset =
    when (side) {
      CardSide.START,
      CardSide.END ->
          Offset(
              if (side == CardSide.START) card.right else card.left,
              ring.center.y.coerceIn(card.top + reach, card.bottom - reach),
          )
      else ->
          Offset(
              ring.center.x.coerceIn(card.left + reach, card.right - reach),
              if (side == CardSide.ABOVE) card.bottom else card.top,
          )
    }

/** The card: "n of N", the step's title and text, then its actions. */
@Composable
private fun TourCard(
    step: TourStep,
    uiState: TourUiState,
    onNext: () -> Unit,
    onBack: () -> Unit,
    onSkip: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val shape = MaterialTheme.shapes.large
  Surface(
      shape = shape,
      color = colors.surfaceContainerLowest,
      modifier =
          Modifier.elevation1(shape)
              // Announced as a dialog named after the step, again at each step
              .semantics { paneTitle = step.title }
              .testTag(C.Tag.tour_card),
  ) {
    Column(Modifier.verticalScroll(rememberScrollState()).padding(Spacing.lgPlus)) {
      Text(
          stringResource(R.string.tour_progress, uiState.step + 1, uiState.stepCount),
          style = MaterialTheme.typography.labelSmall,
          color = colors.onSurfaceVariant,
          modifier = Modifier.testTag(C.Tag.tour_progress),
      )
      Spacer(Modifier.height(Spacing.sm))
      Text(step.title, style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
      Spacer(Modifier.height(Spacing.sm))
      Text(step.text, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
      Spacer(Modifier.height(Spacing.sm))
      TourActions(uiState, onNext, onBack, onSkip)
    }
  }
}

/**
 * Skip on the left, Back and Next on the right (Start on the first step, which has no Back; Finish
 * on the last, which has no Skip, also when it is the only one). When they don't fit on one line,
 * as with large text, each takes its own, Next first.
 */
@Composable
private fun TourActions(
    uiState: TourUiState,
    onNext: () -> Unit,
    onBack: () -> Unit,
    onSkip: () -> Unit,
) {
  val nextLabel =
      when {
        uiState.isLast -> R.string.tour_finish
        uiState.isFirst -> R.string.tour_start
        else -> R.string.tour_next
      }
  Layout(
      content = {
        LakeButton(stringResource(nextLabel), onNext, Modifier.testTag(C.Tag.tour_next))
        if (!uiState.isLast) {
          LakeButton(
              stringResource(R.string.tour_skip),
              onSkip,
              Modifier.testTag(C.Tag.tour_skip),
              style = LakeButtonStyle.Text,
          )
        }
        if (!uiState.isFirst) {
          LakeButton(
              stringResource(R.string.tour_back),
              onBack,
              Modifier.testTag(C.Tag.tour_back),
              style = LakeButtonStyle.Text,
          )
        }
      }
  ) { measurables, constraints ->
    val buttons = measurables.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
    val next = buttons.first()
    val skip = buttons.getOrNull(1)?.takeIf { !uiState.isLast }
    val back = buttons.last().takeIf { !uiState.isFirst }
    val gap = Spacing.xs.roundToPx()
    val width = constraints.maxWidth
    val inOneLine = buttons.sumOf { it.width } + gap * (buttons.size + 1) <= width
    if (inOneLine) {
      layout(width, buttons.maxOf { it.height }) {
        skip?.place(0, 0)
        next.place(width - next.width, 0)
        back?.place(width - next.width - gap - back.width, 0)
      }
    } else {
      val column = listOfNotNull(next, skip, back)
      layout(width, column.sumOf { it.height }) {
        var y = 0
        for (button in column) {
          button.place(width - button.width, y)
          y += button.height
        }
      }
    }
  }
}

// The scrim: Material's, dimmed as in the design
private const val SCRIM_ALPHA = 0.6f

// The ring: around the target, with the corners of the design
private val RING_PADDING = 6.dp
private val RING_RADIUS = 24.dp
private val RING_WIDTH = 2.dp

// The card: as wide as the design's, a pointer towards the ring, and the least room below which it
// would show too little of its text
private val CARD_MAX_WIDTH = 400.dp
private val POINTER_SIZE = 16.dp
private val POINTER_GAP = Spacing.lg
private val MIN_CARD_HEIGHT = 160.dp
private val MIN_CARD_WIDTH = 240.dp
