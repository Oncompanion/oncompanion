// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.tour

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.PHONE
import com.github.se.oncompanion.ui.SMALL_LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of [TourScreen]: its card, its ring and what it leaves out of reach. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = PHONE)
// Real text measuring, so large text makes the card and its buttons larger
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TourScreenTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val steps =
      listOf(
          TourStep("top", "Next up", "What's coming up today."),
          TourStep("middle", "Medications", "Tick a dose when you take it."),
          TourStep("bottom", "Planning", "Your appointments."),
      )

  private var skipped = 0
  private var finished = 0
  private var tapsUnder = 0
  private var tapsAround = 0

  /** Where the middle part is drawn, from the top, on which side, and its size. */
  private var middleAt by mutableStateOf(300.dp)
  private var middleSide by mutableStateOf(Alignment.TopStart)
  private var middleSize by mutableStateOf(DpSize(200.dp, 80.dp))

  /** Three parts to point at, near the top, in the middle and at the bottom, all tappable. */
  @Composable
  private fun Parts() {
    Box(Modifier.fillMaxSize().background(Color.White).clickable { tapsUnder++ }) {
      Box(Modifier.fillMaxWidth().height(80.dp).offset(y = 60.dp).tourTarget("top"))
      Box(Modifier.align(middleSide).size(middleSize).offset(y = middleAt).tourTarget("middle"))
      Box(Modifier.fillMaxWidth().height(80.dp).align(Alignment.BottomCenter).tourTarget("bottom"))
    }
  }

  /** The tour shown: swapped by each case of a test, shown once. */
  private var shown by mutableStateOf<Pair<TourViewModel, List<TourStep>>?>(null)

  private fun showTour(
      viewModel: TourViewModel = TourViewModel(steps.size, SavedStateHandle()),
      tour: List<TourStep> = steps,
  ): TourViewModel {
    val first = shown == null
    shown = viewModel to tour
    if (first) {
      compose.setContent { shown?.let { (vm, list) -> key(vm) { Tour(vm, list) } } }
    }
    compose.waitForIdle()
    return viewModel
  }

  @Composable
  private fun Tour(viewModel: TourViewModel, tour: List<TourStep>) {
    OncompanionTheme {
      // A tappable screen around the tour: the tour keeps its taps from it too
      Box(Modifier.pointerInput(Unit) { detectTapGestures { tapsAround++ } }) {
        TourScreen(tour, { skipped++ }, { finished++ }, viewModel = viewModel) { Parts() }
      }
    }
  }

  private fun bounds(tag: String) = compose.onNodeWithTag(tag).getUnclippedBoundsInRoot()

  private fun DpRect.overlaps(other: DpRect) =
      left < other.right && other.left < right && top < other.bottom && other.top < bottom

  private fun DpRect.contains(other: DpRect) =
      left <= other.left && top <= other.top && right >= other.right && bottom >= other.bottom

  @Test
  fun eachStep_saysWhereItIs_withItsOwnActions() {
    showTour()
    // Step → the next action's label, and whether Skip and Back show
    val expected =
        listOf(
            Triple("Start", true, false),
            Triple("Next", true, true),
            Triple("Finish", false, true),
        )
    for ((index, step) in steps.withIndex()) {
      val (next, skip, back) = expected[index]
      compose.onNodeWithTag(C.Tag.tour_progress).assertTextEquals("${index + 1} of 3")
      compose
          .onNodeWithTag(C.Tag.tour_card)
          .assert(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, step.title))
      compose.onNodeWithTag(C.Tag.tour_next).assertTextEquals(next)
      assertEquals(
          skip,
          compose.onAllNodes(hasTestTag(C.Tag.tour_skip)).fetchSemanticsNodes().isNotEmpty(),
      )
      assertEquals(
          back,
          compose.onAllNodes(hasTestTag(C.Tag.tour_back)).fetchSemanticsNodes().isNotEmpty(),
      )
      compose.onNodeWithTag(C.Tag.tour_next).performClick()
    }
    // A second tap on Finish ends it only once
    compose.onNodeWithTag(C.Tag.tour_next).performClick()
    compose.waitForIdle()
    assertEquals(1, finished)
    compose.onNodeWithTag(C.Tag.tour_back).performClick()
    assertEquals(0, skipped)
  }

  @Test
  fun leavingFromTheFirstStep_bySkipOrSystemBack_skipsOnce() {
    val ways =
        listOf<() -> Unit>(
            { compose.onNodeWithTag(C.Tag.tour_skip).performClick() },
            { compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() } },
        )
    for (leave in ways) {
      skipped = 0
      showTour()
      leave()
      leave()
      compose.waitForIdle()
      assertEquals(1, skipped)
    }
  }

  @Test
  fun systemBack_onALaterStep_goesBackOneStep() {
    val viewModel = showTour(TourViewModel(steps.size, SavedStateHandle(mapOf("tour_step" to 2))))
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    compose.waitForIdle()
    assertEquals(1, viewModel.uiState.value.step)
    assertEquals(0, skipped)
  }

  @Test
  fun theRing_surroundsTheTarget_andTheCardStandsOnTheSideWithRoom() {
    // Top target: the card below it. Bottom target: above it
    for ((step, cardBelow) in listOf(0 to true, 2 to false)) {
      showTour(TourViewModel(steps.size, SavedStateHandle(mapOf("tour_step" to step))))
      val ring = bounds(C.Tag.tour_ring)
      val card = bounds(C.Tag.tour_card)
      assertFalse("card over the ring at step $step", card.overlaps(ring))
      assertEquals("card below at step $step", cardBelow, card.top >= ring.bottom)
    }
    // The target shows through the ring, the rest of the screen is dimmed
    val screen = compose.onRoot().captureToImage().asAndroidBitmap()
    val ring = bounds(C.Tag.tour_ring)
    fun brightness(x: Dp, y: Dp) =
        with(compose.density) { Color(screen.getPixel(x.roundToPx(), y.roundToPx())).red }
    assertEquals(1f, brightness((ring.left + ring.right) / 2, (ring.top + ring.bottom) / 2))
    assertTrue(brightness(8.dp, 400.dp) < 0.6f)
  }

  @Test
  fun theRing_followsItsTargetWhenItMoves() {
    showTour(TourViewModel(steps.size, SavedStateHandle(mapOf("tour_step" to 1))))
    val before = bounds(C.Tag.tour_ring)
    middleAt = 420.dp
    compose.waitForIdle()
    val after = bounds(C.Tag.tour_ring)
    assertEquals(120.dp, after.top - before.top)
    assertTrue(after.contains(DpRect(0.dp, 420.dp, 200.dp, 500.dp)))
  }

  @Test
  fun aTargetNotOnScreen_getsNoRing_andTheCardStandsInTheMiddle() {
    showTour(
        TourViewModel(1, SavedStateHandle()),
        listOf(TourStep("nowhere", "Lost", "Not drawn.")),
    )
    assertTrue(compose.onAllNodes(hasTestTag(C.Tag.tour_ring)).fetchSemanticsNodes().isEmpty())
    // Its only step is the last: Finish, nothing to skip or go back to
    compose.onNodeWithTag(C.Tag.tour_next).assertTextEquals("Finish")
    for (tag in listOf(C.Tag.tour_skip, C.Tag.tour_back)) {
      assertTrue(compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isEmpty())
    }
    val card = bounds(C.Tag.tour_card)
    val screen = compose.onRoot().getUnclippedBoundsInRoot()
    val middle = (screen.top + screen.bottom) / 2
    assertTrue("card from ${card.top} to ${card.bottom}", card.top < middle && card.bottom > middle)
  }

  @Test
  fun whatIsUnderTheTour_canNeitherBeTappedNorRead() {
    showTour()
    compose.onRoot().performTouchInput { click(center) }
    compose.onRoot().performTouchInput { click(centerLeft) }
    assertEquals(0 to 0, tapsUnder to tapsAround)
    // Screen readers only find the card: the parts under it have no click action
    assertTrue(
        compose
            .onAllNodes(
                SemanticsMatcher.keyIsDefined(SemanticsActions.OnClick)
                    .and(!hasAnyAncestor(hasTestTag(C.Tag.tour_card)))
            )
            .fetchSemanticsNodes()
            .isEmpty()
    )
  }

  @Test
  fun theStep_survivesARotation_andTheEndIsReportedOnce() {
    // The tour's own ViewModel, as a screen gets it
    var ends = 0
    val tour =
        @Composable { OncompanionTheme { TourScreen(steps, { ends++ }, { ends++ }) { Parts() } } }
    fun rotate() {
      compose.activityRule.scenario.recreate()
      compose.activityRule.scenario.onActivity { it.setContent(content = tour) }
      compose.waitForIdle()
    }
    compose.setContent(tour)
    compose.onNodeWithTag(C.Tag.tour_next).performClick()
    compose.onNodeWithTag(C.Tag.tour_next).performClick()
    rotate()
    compose.onNodeWithTag(C.Tag.tour_progress).assertTextEquals("3 of 3")
    // Finished, then turned before the screen is left
    compose.onNodeWithTag(C.Tag.tour_next).performClick()
    compose.waitForIdle()
    rotate()
    assertEquals(1, ends)
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun sideways_theCardAndItsActionsShowWhole_clearOfTheRing() {
    middleAt = 150.dp
    for (step in steps.indices) assertWholeAndClearOfTheRing(step)
    // A target too tall to leave room above or below: the card stands beside it
    middleAt = 60.dp
    middleSize = DpSize(400.dp, 280.dp)
    assertWholeAndClearOfTheRing(1)
    assertTrue(bounds(C.Tag.tour_card).left >= bounds(C.Tag.tour_ring).right)
    // The same on the screen's other side: the card stands before it
    middleSide = Alignment.TopEnd
    assertWholeAndClearOfTheRing(1)
    assertTrue(bounds(C.Tag.tour_card).right <= bounds(C.Tag.tour_ring).left)
    middleSide = Alignment.TopStart
    // Too wide to stand beside too: the card covers it, from the side with more room
    middleAt = 100.dp
    middleSize = DpSize(880.dp, 140.dp)
    showTour(TourViewModel(steps.size, SavedStateHandle(mapOf("tour_step" to 1))))
    var ring = bounds(C.Tag.tour_ring)
    assertTrue(bounds(C.Tag.tour_card).top >= (ring.top + ring.bottom) / 2)
    middleAt = 190.dp
    showTour(TourViewModel(steps.size, SavedStateHandle(mapOf("tour_step" to 1))))
    ring = bounds(C.Tag.tour_ring)
    assertTrue(bounds(C.Tag.tour_card).bottom <= (ring.top + ring.bottom) / 2)
  }

  private fun assertWholeAndClearOfTheRing(step: Int) {
    showTour(TourViewModel(steps.size, SavedStateHandle(mapOf("tour_step" to step))))
    compose.onNodeWithTag(C.Tag.tour_card).assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.tour_next).assertIsFullyVisible()
    assertFalse("step $step", bounds(C.Tag.tour_card).overlaps(bounds(C.Tag.tour_ring)))
  }

  @Test
  @Config(qualifiers = PHONE, fontScale = 2f)
  fun withTwiceTheTextSize_nextComesFirst_andEveryActionCanBeReached() {
    showTour(TourViewModel(steps.size, SavedStateHandle(mapOf("tour_step" to 1))))
    val next = bounds(C.Tag.tour_next)
    for (tag in listOf(C.Tag.tour_skip, C.Tag.tour_back)) {
      assertTrue("$tag below Next", bounds(tag).top >= next.bottom)
      compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed()
    }
  }

  @Test
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE, fontScale = 2f)
  fun sidewaysOnASmallPhone_withTwiceTheTextSize_everyActionCanBeReached_clearOfTheRing() {
    val long = steps.map { it.copy(text = it.text.repeat(4)) }
    for (step in long.indices) {
      showTour(TourViewModel(long.size, SavedStateHandle(mapOf("tour_step" to step))), long)
      assertFalse("step $step", bounds(C.Tag.tour_card).overlaps(bounds(C.Tag.tour_ring)))
      for (tag in listOf(C.Tag.tour_next, C.Tag.tour_skip, C.Tag.tour_back)) {
        if (compose.onAllNodes(hasTestTag(tag)).fetchSemanticsNodes().isEmpty()) continue
        compose.onNodeWithTag(tag).performScrollTo().assertIsFullyVisible()
      }
    }
  }

  @Test
  fun aPartScrolledIntoView_staysClearOfTheBarsTheScreenIsDrawnBehind() {
    val bars = WindowInsets(top = 24.dp, bottom = 48.dp)
    val tour = listOf(TourStep("bottom", "Planning", "b"), TourStep("top", "Next up", "t"))
    var bottomPart = Rect.Zero
    var topPart = Rect.Zero
    val viewModel = TourViewModel(tour.size, SavedStateHandle())
    compose.setContent {
      OncompanionTheme {
        TourScreen(tour, {}, {}, viewModel = viewModel, bars = bars) {
          Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(100.dp))
            Box(
                Modifier.size(40.dp).tourTarget("top").onGloballyPositioned {
                  topPart = it.boundsInRoot()
                }
            )
            Spacer(Modifier.height(2000.dp))
            Box(
                Modifier.size(40.dp).tourTarget("bottom").onGloballyPositioned {
                  bottomPart = it.boundsInRoot()
                }
            )
            Spacer(Modifier.height(200.dp))
          }
        }
      }
    }
    compose.waitForIdle()
    val screen = compose.onRoot().getUnclippedBoundsInRoot().bottom
    // Scrolled down to the part: above the navigation bar and a margin
    with(compose.density) { assertEquals((screen - 48.dp - 8.dp).toPx(), bottomPart.bottom, 1f) }
    // Back up to the part: below the status bar and a margin
    compose.onNodeWithTag(C.Tag.tour_next).performClick()
    compose.waitForIdle()
    with(compose.density) { assertEquals((24.dp + 8.dp).toPx(), topPart.top, 1f) }
  }
}
