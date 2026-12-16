// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.planning

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PixelMap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.TestNavHostController
import androidx.test.core.app.ApplicationProvider
import com.github.se.oncompanion.domain.planning.ownPlanning
import com.github.se.oncompanion.model.planning.FakePlanningRepository
import com.github.se.oncompanion.model.planning.PlanningItem
import com.github.se.oncompanion.model.planning.PlanningSource
import com.github.se.oncompanion.model.planning.PlanningTiming
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertTextIsNotClipped
import com.github.se.oncompanion.ui.navigation.NavigationActions
import com.github.se.oncompanion.ui.theme.OnPrimaryDark
import com.github.se.oncompanion.ui.theme.OnPrimaryLight
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import com.github.se.oncompanion.ui.theme.PrimaryDark
import com.github.se.oncompanion.ui.theme.PrimaryLight
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Tests of Planning's 3-day view: its days and lanes on [PlanningContent], held sideways and in
 * dark theme, and the view with its real ViewModel, from the switcher to the List.
 */
@RunWith(RobolectricTestRunner::class)
class PlanningThreeDaysTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  // A Friday: its 3 days run to Sunday 4 October
  private val date = LocalDate.of(2026, 10, 2)
  private val zone = ZoneId.of("Europe/Zurich")

  private fun appointment(id: String, title: String) =
      PlanningItem(
          PlanningSource.Appointment(id),
          PlanningTiming.Timed(
              date.atTime(9, 0).atZone(zone).toInstant(),
              date.atTime(11, 0).atZone(zone).toInstant(),
          ),
          title,
      )

  private val overlapping =
      listOf(
          appointment("a", "Oncology check-up"),
          appointment("b", "Blood test"),
          appointment("c", "Physiotherapy"),
          appointment("d", "Nutritionist"),
      )

  private fun threeDays(items: List<PlanningItem> = overlapping.take(1)) =
      PlanningUiState(
          date,
          period = PlanningPeriod.of(PlanningView.THREE_DAYS, date),
          itemsByDay = items.groupBy { date },
          isLoading = false,
          today = date,
      )

  // Set once: later renders change what it shows, since a test can set its content only once
  private val shown = mutableStateOf<PlanningUiState?>(null)
  private val scale = mutableFloatStateOf(1f)

  private fun render(state: PlanningUiState, fontScale: Float = 1f, darkTheme: Boolean = false) {
    val first = shown.value == null
    shown.value = state
    scale.floatValue = fontScale
    if (!first) return
    compose.setContent {
      CompositionLocalProvider(
          LocalDensity provides Density(LocalDensity.current.density, scale.floatValue)
      ) {
        OncompanionTheme(darkTheme = darkTheme) {
          val current = shown.value ?: return@OncompanionTheme
          PlanningContent(
              current,
              current.today,
              zone,
              PlanningActions({}, {}, {}, {}, {}, onAddAppointment = {}),
              now = date.atTime(12, 0).atZone(zone).toInstant(),
          )
        }
      }
    }
  }

  private fun block(item: PlanningItem) =
      compose.onNodeWithTag(C.Tag.planningGridBlock(item.key, date.toString()))

  private fun more(item: PlanningItem) =
      compose.onNodeWithTag(C.Tag.planningGridMore(item.key, date.toString()))

  @Test
  fun threeDaysShowTheSelectedDayAndTheTwoAfterInAGrid() {
    render(threeDays())
    compose.onNodeWithTag(C.Tag.planning_grid).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_view_three_days).assertIsSelected()
    for (offset in 0L until 3L) {
      compose.onNodeWithTag(C.Tag.planningGridDay(date.plusDays(offset).toString())).assertExists()
    }
    compose.onNodeWithTag(C.Tag.planningGridDay(date.plusDays(3).toString())).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.planningGridDay(date.minusDays(1).toString())).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.planning_list).assertDoesNotExist()
  }

  @Test
  fun threeDaysHoldThreeEntriesSideBySideAndTwoAtALargeFont() {
    // (font scale, entries, shown side by side, in "+n")
    val cases =
        listOf(
            Triple(1f, 3, 3 to 0),
            Triple(1f, 4, 2 to 2),
            Triple(2f, 2, 2 to 0),
            Triple(2f, 3, 1 to 2),
        )
    for ((fontScale, count, expected) in cases) {
      val items = overlapping.take(count)
      render(threeDays(items), fontScale)
      val (shown, hidden) = expected
      items.take(shown).forEach { block(it).assertExists() }
      items.drop(shown).forEach { block(it).assertDoesNotExist() }
      if (hidden > 0) {
        more(items[shown]).assertExists()
      } else {
        items.forEach { more(it).assertDoesNotExist() }
      }
    }
  }

  private fun assertLandscapeFits(fontScale: Float, darkTheme: Boolean = false) {
    render(threeDays(overlapping.take(3)), fontScale, darkTheme)
    compose.onNodeWithTag(C.Tag.planning_previous).assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.planning_next).assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.planning_add).assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.planning_view_three_days).assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.planning_grid).assertIsDisplayed()
    // Every text whole, except block titles, which end in an ellipsis when their lane is narrow
    val texts =
        compose.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult) and
                !hasAnyAncestor(blockTitle),
            useUnmergedTree = true,
        )
    for (index in 0 until texts.fetchSemanticsNodes().size) texts[index].assertTextIsNotClipped()
  }

  private val blockTitle =
      SemanticsMatcher("is a block") {
        it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("planning_grid_block_") == true
      }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun landscapeKeepsTheControlsFullyVisible() = assertLandscapeFits(1f)

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun landscapeAtDoubleFontKeepsTheControlsFullyVisible() = assertLandscapeFits(2f)

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun landscapeInDarkThemeKeepsTheControlsFullyVisible() = assertLandscapeFits(1f, darkTheme = true)

  private fun viewModel() =
      PlanningViewModel(
          ownPlanning(FakePlanningRepository().apply { items.value = overlapping.take(1) }),
          Clock.fixed(date.atTime(10, 0).atZone(zone).toInstant(), zone),
          zone,
          SavedStateHandle(),
      )

  private fun show(vm: PlanningViewModel) = compose.runOnUiThread {
    compose.activity.setContent {
      OncompanionTheme {
        PlanningScreen(
            NavigationActions(TestNavHostController(ApplicationProvider.getApplicationContext())),
            vm,
            onOpenAppointment = {},
            onOpenEvent = {},
            onOpenMedication = { _, _ -> },
        )
      }
    }
  }

  @Test
  fun threeDaysMoveByThreeDaysAndATappedEntryOpensInTheList() {
    val vm = viewModel()
    show(vm)
    compose.onNodeWithTag(C.Tag.planning_view_three_days).performClick()
    compose.onNodeWithTag(C.Tag.planning_next).performClick()
    compose.runOnIdle { assertEquals(date.plusDays(3), vm.uiState.value.period.start) }
    block(overlapping[0]).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.planning_previous).performClick()
    block(overlapping[0]).performClick()
    compose.runOnIdle {
      val state = vm.uiState.value
      assertEquals(PlanningView.LIST, state.view)
      assertEquals(date, state.selectedDate)
      // The List played the jump to the entry, which is then cleared
      assertEquals(null, state.pendingJump)
    }
  }

  @Test
  fun theThreeDaysShownSurviveRecreation() {
    val vm = viewModel()
    show(vm)
    compose.onNodeWithTag(C.Tag.planning_view_three_days).performClick()
    compose.onNodeWithTag(C.Tag.planning_next).performClick()
    compose.activityRule.scenario.recreate()
    show(vm)
    compose.onNodeWithTag(C.Tag.planning_view_three_days).assertIsSelected()
    compose.onNodeWithTag(C.Tag.planningGridDay(date.plusDays(3).toString())).assertExists()
  }

  // Today's date disc

  /** Each day's header in a week around [date], as drawn. */
  private fun weekHeaders(darkTheme: Boolean, fontScale: Float): Map<LocalDate, PixelMap> {
    val week = PlanningPeriod.of(PlanningView.WEEK, date)
    render(threeDays().copy(period = week), fontScale, darkTheme)
    return generateSequence(week.start) { it.plusDays(1) }
        .takeWhile { it < week.end }
        .associateWith { day ->
          compose
              .onNodeWithTag(C.Tag.planningGridDayHeader(day.toString()))
              .captureToImage()
              .toPixelMap()
        }
  }

  /** How many pixels are drawn in [color]. */
  private fun PixelMap.count(color: Color): Int =
      (0 until width).sumOf { x -> (0 until height).count { y -> this[x, y].isNear(color) } }

  private fun Color.isNear(other: Color) =
      abs(red - other.red) + abs(green - other.green) + abs(blue - other.blue) < 0.05f

  // A disc wider than its column would spill over its neighbors' headers, which would count it
  private fun assertOnlyTodayHasADisc(
      primary: Color,
      onPrimary: Color,
      darkTheme: Boolean = false,
      fontScale: Float = 1f,
  ) {
    val headers = weekHeaders(darkTheme, fontScale)
    val discs = headers.mapValues { (_, header) -> header.count(primary) }
    // Most of a 28 dp disc, less its number: far more than the name's teal letters alone
    val disc = with(compose.density) { (DISC_AREA_AT_LEAST.toPx() * DISC_AREA_AT_LEAST.toPx()) }
    assertTrue("$discs", discs.getValue(date) > disc)
    for ((day, count) in discs - date) assertEquals("$day", 0, count)
    // In the disc's own color, the number would disappear
    val number = headers.getValue(date).count(onPrimary)
    assertTrue("The number has $number on-primary pixels", number > 0)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun onlyTodaysNumberSitsInAPrimaryDisc() = assertOnlyTodayHasADisc(PrimaryLight, OnPrimaryLight)

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun onlyTodaysNumberSitsInAPrimaryDiscInDarkTheme() =
      assertOnlyTodayHasADisc(PrimaryDark, OnPrimaryDark, darkTheme = true)

  @Test
  @Config(qualifiers = PHONE)
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun atDoubleFontTodaysDiscStaysInItsColumn() =
      assertOnlyTodayHasADisc(PrimaryLight, OnPrimaryLight, fontScale = 2f)

  // Where Add goes

  /** Whether Add sits above the grid (in the bar) for each view and font scale of [cases]. */
  private fun assertAddInBar(cases: List<Triple<PlanningView, Float, Boolean>>) {
    for ((view, fontScale, inBar) in cases) {
      render(threeDays().copy(period = PlanningPeriod.of(view, date)), fontScale)
      val add = compose.onNodeWithTag(C.Tag.planning_add).also { it.assertIsFullyVisible() }
      val addBounds = add.fetchSemanticsNode().boundsInRoot
      val grid = compose.onNodeWithTag(C.Tag.planning_grid).fetchSemanticsNode().boundsInRoot
      val where = "$view at $fontScale: $addBounds vs $grid"
      if (inBar) assertTrue(where, addBounds.bottom <= grid.top)
      else assertTrue(where, addBounds.top >= grid.top)
    }
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun heldSidewaysTheGridsPutAddInTheBar() =
      assertAddInBar(
          listOf(PlanningView.THREE_DAYS, PlanningView.WEEK).flatMap { view ->
            listOf(1f, 2f).map { Triple(view, it, true) }
          }
      )

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun inPortraitTheGridsKeepAddFloating() =
      assertAddInBar(
          listOf(
              Triple(PlanningView.THREE_DAYS, 1f, false),
              Triple(PlanningView.WEEK, 1f, false),
          )
      )
}

/** The side of a square smaller than today's disc less its number. */
private val DISC_AREA_AT_LEAST = 18.dp
