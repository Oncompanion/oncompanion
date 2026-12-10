// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.planning

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.TestNavHostController
import androidx.test.core.app.ApplicationProvider
import com.github.se.oncompanion.domain.planning.ownPlanning
import com.github.se.oncompanion.model.planning.FakePlanningRepository
import com.github.se.oncompanion.model.planning.PlanningItem
import com.github.se.oncompanion.model.planning.PlanningRange
import com.github.se.oncompanion.model.planning.PlanningSource
import com.github.se.oncompanion.model.planning.PlanningTiming
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertTextIsNotClipped
import com.github.se.oncompanion.ui.common.DateTimeFormats
import com.github.se.oncompanion.ui.common.LocalDateTimeFormats
import com.github.se.oncompanion.ui.navigation.NavigationActions
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import com.github.se.oncompanion.ui.theme.PrimaryLight
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Tests of moving between the periods of the hour grids: the range in the header, swiping, the card
 * of a period with nothing planned, and the List's flash on the entries a grid opened.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class PlanningPeriodNavTest {
  @get:Rule val compose = createComposeRule()
  private val zone = ZoneId.of("Europe/Zurich")
  // A Wednesday: its week runs from Monday 7 to Sunday 13 December
  private val today = LocalDate.of(2026, 12, 9)
  private val monday = LocalDate.of(2026, 12, 7)

  private fun entry(id: String, title: String, day: LocalDate, hour: Int, endHour: Int = hour + 1) =
      PlanningItem(
          PlanningSource.Appointment(id),
          PlanningTiming.Timed(
              day.atTime(hour, 0).atZone(zone).toInstant(),
              day.atTime(endHour, 0).atZone(zone).toInstant(),
          ),
          title,
      )

  private fun state(
      view: PlanningView,
      items: List<PlanningItem> = emptyList(),
      selected: LocalDate = today,
      isLoading: Boolean = false,
      hasError: Boolean = false,
  ): PlanningUiState {
    val byDay = items.groupedByDay(zone)
    // The List shows the selected day's entries, as the ViewModel publishes them
    val (untimed, scheduled) =
        byDay[selected].orEmpty().partition { it.timing is PlanningTiming.DateOnly }
    return PlanningUiState(
        selected,
        period = PlanningPeriod.of(view, selected),
        itemsByDay = byDay,
        untimedItems = untimed,
        scheduledItems = scheduled,
        isLoading = isLoading,
        hasError = hasError,
        today = today,
    )
  }

  private val calls = mutableListOf<String>()
  private val actions =
      PlanningActions(
          onDateSelected = { calls += "select $it" },
          onPreviousPeriod = { calls += "previous" },
          onNextPeriod = { calls += "next" },
          onToday = {},
          onRetry = {},
          onAddAppointment = {},
          onJumpShown = { calls += "shown ${it.keys}" },
      )

  // Set once: later renders change what it shows, since a test can set its content only once
  private val shown = mutableStateOf<PlanningUiState?>(null)
  private val scale = mutableStateOf(1f)
  private val dark = mutableStateOf(false)

  private fun render(state: PlanningUiState, fontScale: Float = 1f, darkTheme: Boolean = false) {
    val first = shown.value == null
    shown.value = state
    scale.value = fontScale
    dark.value = darkTheme
    if (!first) return compose.waitForIdle()
    compose.setContent {
      CompositionLocalProvider(
          LocalDensity provides Density(LocalDensity.current.density, scale.value),
          LocalDateTimeFormats provides DateTimeFormats(Locale.UK, "dd/MM/uuuu", true),
      ) {
        OncompanionTheme(darkTheme = dark.value) {
          val current = shown.value ?: return@OncompanionTheme
          PlanningContent(
              current,
              current.today,
              zone,
              actions,
              now = today.atTime(12, 0).atZone(zone).toInstant(),
          )
        }
      }
    }
  }

  // The range of days in the header

  @Test
  fun theRangeOfDaysReadsAsTheLanguageWritesIt() {
    val cases =
        listOf(
            PlanningPeriod(PlanningView.THREE_DAYS, LocalDate.of(2026, 12, 7)) to "7–9 December",
            PlanningPeriod(PlanningView.THREE_DAYS, LocalDate.of(2026, 11, 30)) to
                "30 November – 2 December",
            PlanningPeriod(PlanningView.WEEK, LocalDate.of(2026, 12, 28)) to
                "28 December 2026 – 3 January 2027",
            PlanningPeriod(PlanningView.THREE_DAYS, LocalDate.of(1, 1, 1)) to "1–3 January 1",
            PlanningPeriod(PlanningView.THREE_DAYS, LocalDate.of(9999, 12, 30)) to
                "30–31 December 9999",
        )
    compose.setContent {
      Column {
        cases.forEachIndexed { i, (period, _) ->
          Text(periodRangeTitle(period, today, Locale.UK), Modifier.testTag("range $i"))
        }
      }
    }
    cases.forEachIndexed { i, (period, expected) ->
      compose.onNodeWithTag("range $i").assertTextEquals(expected.replace(" – ", " – "))
    }
  }

  @Test
  fun theRangeGainsItsYearAtNewYearAndFollowsTheLanguage() {
    val period = PlanningPeriod(PlanningView.THREE_DAYS, LocalDate.of(2026, 12, 29))
    // The screen stays open past midnight on New Year's Eve, then the language changes
    val cases =
        listOf(
            Pair(LocalDate.of(2026, 12, 31), Locale.UK) to "29–31 December",
            Pair(LocalDate.of(2027, 1, 1), Locale.UK) to "29–31 December 2026",
            Pair(LocalDate.of(2027, 1, 1), Locale.FRANCE) to "29–31 décembre 2026",
        )
    for ((input, expected) in cases) {
      val (day, language) = input
      assertEquals("$input", expected, periodRangeTitle(period, day, language))
    }
  }

  @Test
  fun theGridsShowTheirRangeAndMonthShowsItsMonth() {
    val cases =
        listOf(
            // The screen's language, American English in these tests
            PlanningView.THREE_DAYS to "December 9\u2009–\u200911",
            PlanningView.WEEK to "December 7\u2009–\u200913",
            PlanningView.MONTH to "December 2026",
        )
    for ((view, title) in cases) {
      render(state(view))
      compose.onNodeWithTag(C.Tag.planning_period_title).assertTextEquals(title)
    }
  }

  @Test
  fun theArrowsOfThreeDaysSayTheyMoveByThreeDays() {
    render(state(PlanningView.THREE_DAYS))
    compose.onNodeWithContentDescription("Previous 3 days").assertIsDisplayed()
    compose.onNodeWithContentDescription("Next 3 days").assertIsDisplayed()
  }

  // Swiping between periods

  @Test
  fun swipingTheGridMovesToThePeriodBeforeOrAfter() {
    render(state(PlanningView.WEEK, listOf(entry("a", "Check-up", today, 13))))
    val grid = compose.onNodeWithTag(C.Tag.planning_grid)
    grid.performTouchInput { swipeLeft() }
    grid.performTouchInput { swipeRight() }
    // A short sideways move or a vertical scroll isn't a swipe
    grid.performTouchInput { swipeLeft(startX = centerX, endX = centerX - 10f) }
    grid.performTouchInput { swipeUp() }
    assertEquals(listOf("next", "previous"), calls)
  }

  @Test
  fun swipingStopsAtTheLastSupportedDays() {
    render(state(PlanningView.WEEK, selected = LocalDate.of(9999, 12, 31)))
    compose.onNodeWithTag(C.Tag.planning_grid).performTouchInput { swipeLeft() }
    render(state(PlanningView.THREE_DAYS, selected = LocalDate.of(1, 1, 1)))
    compose.onNodeWithTag(C.Tag.planning_grid).performTouchInput { swipeRight() }
    assertEquals(emptyList<String>(), calls)
  }

  // A period with nothing planned

  private val card
    get() = compose.onNodeWithTag(C.Tag.planning_grid_empty)

  @Test
  fun anEmptyPeriodSaysSoWithTheNextEntryWhenThereIsOne() {
    val nextWeek = entry("n", "Oncology check-up", LocalDate.of(2026, 12, 16), 10)
    val tooFar = entry("f", "Scan", monday.plusWeeks(1 + NEXT_ENTRY_WEEKS), 10)
    val cases =
        listOf(
            state(PlanningView.WEEK, listOf(nextWeek, tooFar)) to
                "Nothing planned this week, Next: Oncology check-up, Wed, Dec 16 at 10:00.",
            state(PlanningView.THREE_DAYS, listOf(tooFar)) to "Nothing planned these 3 days",
            state(PlanningView.WEEK) to "Nothing planned this week",
        )
    for ((state, read) in cases) {
      render(state)
      card.assertIsDisplayed()
      assertEquals(
          read,
          card.fetchSemanticsNode().config[SemanticsProperties.Text].joinToString(),
      )
    }
  }

  @Test
  fun theCardLeavesTheTimeAndItsLineInSight() {
    for (view in listOf(PlanningView.THREE_DAYS, PlanningView.WEEK)) {
      render(state(view))
      val pill = compose.onNodeWithTag(C.Tag.planning_grid_now).getBoundsInRoot()
      val box = card.getBoundsInRoot()
      // Beside the hours, and below the time's line
      assertTrue("$view: $box covers $pill", box.left >= pill.right && box.top > pill.bottom)
    }
  }

  @Test
  fun aPeriodWithAnEntryOrNotReadYetHasNoCard() {
    val night =
        PlanningItem(
            PlanningSource.Event("night"),
            PlanningTiming.Timed(
                monday.minusDays(1).atTime(22, 0).atZone(zone).toInstant(),
                monday.atTime(2, 0).atZone(zone).toInstant(),
            ),
            "Night shift",
        )
    val cases =
        listOf(
            state(PlanningView.WEEK, listOf(entry("a", "Check-up", today, 10))),
            // Starting on the Sunday before, it runs into Monday
            state(PlanningView.WEEK, listOf(night)),
            state(PlanningView.WEEK, isLoading = true),
            state(PlanningView.WEEK, hasError = true),
        )
    for (state in cases) {
      render(state)
      card.assertDoesNotExist()
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun theCardIsOutlinedWithDashes() {
    var outline = Color.Unspecified
    var background = Color.Unspecified
    compose.setContent {
      OncompanionTheme {
        outline = MaterialTheme.colorScheme.outline
        background = MaterialTheme.colorScheme.surfaceContainerHigh
        NothingPlannedCard(PlanningView.WEEK, null, zone, Modifier)
      }
    }
    // Along the top edge, past the rounded corners: dashes of the outline color, and gaps
    val image = compose.onNodeWithTag(C.Tag.planning_grid_empty).captureToImage().toPixelMap()
    val corner = with(compose.density) { CORNER_ROOM.roundToPx() }
    val edge = (corner until image.width - corner).map { image[it, 0] }
    val dashes = edge.count { it.isNear(outline) }
    val gaps = edge.count { it.isNear(background) }
    assertTrue("$dashes dashes, $gaps gaps", dashes > edge.size / 4 && gaps > edge.size / 4)
  }

  private fun Color.isNear(other: Color) =
      abs(red - other.red) + abs(green - other.green) + abs(blue - other.blue) < COLOR_TOLERANCE

  @Test
  fun medicationsAloneLeaveTheGridEmpty() {
    val medication =
        PlanningItem(
            PlanningSource.Medication("p", "m"),
            PlanningTiming.DateOnly(today),
            "Ondansetron",
        )
    render(state(PlanningView.WEEK, listOf(medication)))
    card.assertIsDisplayed()
  }

  private fun assertLandscapeFits(fontScale: Float, darkTheme: Boolean = false) {
    val next = entry("n", "Oncology check-up", LocalDate.of(2026, 12, 16), 10)
    render(state(PlanningView.WEEK, listOf(next)), fontScale, darkTheme)
    compose.onNodeWithTag(C.Tag.planning_period_title).assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.planning_next).assertIsFullyVisible()
    card.performScrollTo().assertIsFullyVisible()
    val texts =
        compose.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult) and
                (hasAnyAncestor(hasTestTag(C.Tag.planning_grid_empty)) or
                    hasTestTag(C.Tag.planning_period_title)),
            useUnmergedTree = true,
        )
    for (index in 0 until texts.fetchSemanticsNodes().size) texts[index].assertTextIsNotClipped()
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun landscapeKeepsTheRangeAndTheCardWhole() = assertLandscapeFits(1f)

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun landscapeAtDoubleFontKeepsTheRangeAndTheCardWhole() = assertLandscapeFits(2f)

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun landscapeInDarkThemeKeepsTheRangeAndTheCardWhole() = assertLandscapeFits(1f, darkTheme = true)

  @Test
  fun theGridsLoadTheWeeksAfterThemForTheNextEntry() {
    val weeks = NEXT_ENTRY_WEEKS
    val cases =
        listOf(
            state(PlanningView.WEEK) to
                PlanningRange(monday, monday.plusDays(7).plusWeeks(weeks), zone),
            state(PlanningView.THREE_DAYS) to
                PlanningRange(today, today.plusDays(3).plusWeeks(weeks), zone),
            // Month loads its weeks only
            state(PlanningView.MONTH) to
                PlanningRange(LocalDate.of(2026, 11, 30), LocalDate.of(2027, 1, 4), zone),
            // Never past 31 December 9999
            state(PlanningView.WEEK, selected = LocalDate.of(9999, 12, 31)) to
                PlanningRange(LocalDate.of(9999, 12, 27), LocalDate.of(10000, 1, 1), zone),
        )
    for ((state, range) in cases) assertEquals("${state.view}", range, state.loadedRange(zone))
  }

  // The List's flash on the entries a grid opened

  @Test
  fun theListFlashesTheEntriesAGridOpenedThenStops() {
    val opened = entry("o", "Oncology check-up", today, 16)
    val other = entry("x", "Blood test", today, 9)
    val jump = PlanningListJump(today, setOf(opened.key))
    compose.mainClock.autoAdvance = false
    render(state(PlanningView.LIST, listOf(other, opened)).copy(pendingJump = jump))
    compose.mainClock.advanceTimeBy(FLASH_HOLD_MS / 2)
    compose.onNodeWithTag(C.Tag.planningListFlash(opened.key)).assertExists()
    compose.onNodeWithTag(C.Tag.planningListFlash(other.key)).assertDoesNotExist()
    assertEquals(listOf("shown ${setOf(opened.key)}"), calls)
    compose.mainClock.advanceTimeBy(FLASH_HOLD_MS + FLASH_FADE_MS + 100)
    compose.onNodeWithTag(C.Tag.planningListFlash(opened.key)).assertDoesNotExist()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun theOpenedEntryIsTintedWhileItFlashes() {
    val opened = entry("o", "Oncology check-up", today, 16)
    compose.mainClock.autoAdvance = false
    render(
        state(PlanningView.LIST, listOf(opened))
            .copy(pendingJump = PlanningListJump(today, setOf(opened.key)))
    )
    val row = compose.onNodeWithTag(C.Tag.planningItem(opened.key))
    compose.mainClock.advanceTimeBy(FLASH_HOLD_MS / 2)
    val lit = row.captureToImage().averageColor()
    compose.mainClock.advanceTimeBy(FLASH_HOLD_MS + FLASH_FADE_MS + 100)
    val after = row.captureToImage().averageColor()
    // The primary color lies over the row, then fades away
    assertTrue("$lit vs $after", lit.distanceTo(PrimaryLight) < after.distanceTo(PrimaryLight))
    assertTrue("$lit vs $after", lit.distanceTo(after) > FLASH_TINT)
  }

  private fun ImageBitmap.averageColor(): Color {
    val pixels = toPixelMap()
    var red = 0f
    var green = 0f
    var blue = 0f
    for (x in 0 until width) for (y in 0 until height) {
      val pixel = pixels[x, y]
      red += pixel.red
      green += pixel.green
      blue += pixel.blue
    }
    val count = (width * height).toFloat()
    return Color(red / count, green / count, blue / count)
  }

  private fun Color.distanceTo(other: Color) =
      abs(red - other.red) + abs(green - other.green) + abs(blue - other.blue)

  @Test
  fun theFlashBringsTheOpenedEntryToTheTopOfTheList() {
    // Every kind of row before it: the header (at 200 %), the error card, both sections
    val note =
        PlanningItem(PlanningSource.Medication("p", "m"), PlanningTiming.DateOnly(today), "Med")
    val rows = (1..20).map { entry("e$it", "Entry $it", today, it, it + 1) }
    compose.mainClock.autoAdvance = false
    for ((fontScale, opened) in listOf(1f to rows[7], 2f to rows[9])) {
      render(
          state(PlanningView.LIST, rows + note, hasError = true)
              .copy(pendingJump = PlanningListJump(today, setOf(opened.key))),
          fontScale,
      )
      repeat(FLASH_STEPS) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(FLASH_HOLD_MS / 2 / FLASH_STEPS)
      }
      val listTop = compose.onNodeWithTag(C.Tag.planning_list).fetchSemanticsNode().positionInRoot.y
      val rowTop =
          compose
              .onNodeWithTag(C.Tag.planningListFlash(opened.key))
              .fetchSemanticsNode()
              .positionInRoot
              .y
      // A row off by one would leave the row before it on top, a whole row higher
      val tolerance = with(compose.density) { ROW_SPACING_TOLERANCE.toPx() }
      assertTrue("at $fontScale: $rowTop vs $listTop", rowTop - listTop in 0f..tolerance)
    }
  }

  @Test
  fun aListLeftWhileScrollingKeepsTheJumpForTheNextOne() {
    val rows = (1..20).map { entry("e$it", "Entry $it", today, it) }
    val jump = PlanningListJump(today, setOf(rows.last().key))
    compose.mainClock.autoAdvance = false
    render(state(PlanningView.LIST, rows).copy(pendingJump = jump))
    compose.mainClock.advanceTimeByFrame()
    // The List goes away mid-scroll: the jump isn't done
    render(state(PlanningView.LIST, isLoading = true).copy(pendingJump = jump))
    compose.mainClock.advanceTimeByFrame()
    assertEquals(emptyList<String>(), calls)
    // The next List plays it
    render(state(PlanningView.LIST, rows).copy(pendingJump = jump))
    repeat(FLASH_STEPS) {
      compose.waitForIdle()
      compose.mainClock.advanceTimeBy(FLASH_HOLD_MS / 2 / FLASH_STEPS)
    }
    assertEquals(listOf("shown ${jump.keys}"), calls)
    compose.onNodeWithTag(C.Tag.planningListFlash(rows.last().key)).assertIsDisplayed()
  }

  @Test
  fun aJumpWaitsForTheDayToBeReadAndSkipsEntriesNoLongerListed() {
    val gone = PlanningListJump(today, setOf("deleted"))
    render(state(PlanningView.LIST, isLoading = true).copy(pendingJump = gone))
    assertEquals(emptyList<String>(), calls)
    render(
        state(PlanningView.LIST, listOf(entry("x", "Blood test", today, 9)))
            .copy(pendingJump = gone)
    )
    assertEquals(listOf("shown [deleted]"), calls)
    compose.onAllNodes(hasTestTagStartingWith("planning_list_flash_")).assertCountEquals(0)
  }

  private fun hasTestTagStartingWith(prefix: String) =
      SemanticsMatcher("test tag starts with $prefix") {
        it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(prefix) == true
      }
}

/** Steps of virtual time the screen test takes into the flash, so each read in between answers. */
private const val FLASH_STEPS = 5

/** At most the space above a row in the List, less than one row. */
private val ROW_SPACING_TOLERANCE = 24.dp

/** Tests of moving between periods on [PlanningScreen], with its ViewModel. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class PlanningPeriodNavScreenTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val zone = ZoneId.of("Europe/Zurich")
  private val today = LocalDate.of(2026, 12, 9)
  // In two weeks: the next entry after this week
  private val checkUp =
      PlanningItem(
          PlanningSource.Appointment("a"),
          PlanningTiming.Timed(
              today.plusWeeks(2).atTime(10, 0).atZone(zone).toInstant(),
              today.plusWeeks(2).atTime(11, 0).atZone(zone).toInstant(),
          ),
          "Oncology check-up",
      )

  private fun viewModel() =
      PlanningViewModel(
          ownPlanning(FakePlanningRepository().apply { items.value = listOf(checkUp) }),
          Clock.fixed(today.atTime(9, 0).atZone(zone).toInstant(), zone),
          zone,
          SavedStateHandle(),
      )

  private fun show(vm: PlanningViewModel) = compose.setContent { Screen(vm) }

  @Composable
  private fun Screen(vm: PlanningViewModel) {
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

  @Test
  fun anEmptyWeekNamesTheNextEntryAndASwipeReachesIt() {
    val vm = viewModel()
    show(vm)
    compose.onNodeWithTag(C.Tag.planning_view_week).performClick()
    compose
        .onNodeWithTag(C.Tag.planning_grid_empty)
        .assertIsDisplayed()
        .assertTextContains("Oncology check-up", substring = true)
    repeat(2) { compose.onNodeWithTag(C.Tag.planning_grid).performTouchInput { swipeLeft() } }
    compose.runOnIdle { assertEquals(today.plusWeeks(2), vm.uiState.value.selectedDate) }
    compose.onNodeWithTag(C.Tag.planning_grid_empty).assertDoesNotExist()
    // The block opens the List on it, which flashes it once
    val block =
        compose.onNodeWithTag(C.Tag.planningGridBlock(checkUp.key, today.plusWeeks(2).toString()))
    block.performScrollTo()
    compose.mainClock.autoAdvance = false
    block.performClick()
    // The List reads its days, then plays the jump: half way through the flash, it is lit
    repeat(FLASH_STEPS) {
      compose.waitForIdle()
      compose.mainClock.advanceTimeBy(FLASH_HOLD_MS / 2 / FLASH_STEPS)
    }
    compose.onNodeWithTag(C.Tag.planningListFlash(checkUp.key)).assertExists()
    compose.mainClock.autoAdvance = true
    compose.runOnIdle { assertEquals(null, vm.uiState.value.pendingJump) }
  }

  /**
   * Shows a List of 20 entries today that opens on the last one, and lets it scroll for a few
   * frames: the day is read, the entry still below. Returns the ViewModel and the entry.
   */
  private fun scrollingToTheLastOfManyEntries(): Pair<PlanningViewModel, PlanningItem> {
    val rows =
        (1..20).map {
          PlanningItem(
              PlanningSource.Appointment("e$it"),
              PlanningTiming.Timed(
                  today.atTime(it, 0).atZone(zone).toInstant(),
                  today.atTime(it, 30).atZone(zone).toInstant(),
              ),
              "Entry $it",
          )
        }
    val opened = rows.last()
    val vm =
        PlanningViewModel(
            ownPlanning(FakePlanningRepository().apply { items.value = rows }),
            Clock.fixed(today.atTime(0, 30).atZone(zone).toInstant(), zone),
            zone,
            SavedStateHandle(),
        )
    vm.openInList(today, setOf(opened.key))
    compose.mainClock.autoAdvance = false
    show(vm)
    repeat(SCROLL_FRAMES) {
      compose.waitForIdle()
      compose.mainClock.advanceTimeByFrame()
    }
    assertFalse(vm.uiState.value.isLoading)
    compose.onNodeWithTag(C.Tag.planningItem(opened.key)).assertIsNotDisplayed()
    return vm to opened
  }

  private fun playTheFlashHalfWay() =
      repeat(FLASH_STEPS) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(FLASH_HOLD_MS / 2 / FLASH_STEPS)
      }

  @Test
  fun aRotationWhileScrollingToTheOpenedEntryStillReachesAndFlashesIt() {
    val (vm, opened) = scrollingToTheLastOfManyEntries()
    compose.activityRule.scenario.recreate()
    compose.activity.setContent { Screen(vm) }
    playTheFlashHalfWay()
    compose.onNodeWithTag(C.Tag.planningListFlash(opened.key)).assertIsDisplayed()
    compose.mainClock.autoAdvance = true
    compose.runOnIdle { assertEquals(null, vm.uiState.value.pendingJump) }
  }

  @Test
  fun theUsersOwnScrollWhileScrollingToTheOpenedEntryEndsTheJump() {
    val (vm, opened) = scrollingToTheLastOfManyEntries()
    compose.onNodeWithTag(C.Tag.planning_list).performTouchInput { swipeDown() }
    playTheFlashHalfWay()
    compose.onNodeWithTag(C.Tag.planningListFlash(opened.key)).assertDoesNotExist()
    compose.mainClock.autoAdvance = true
    compose.runOnIdle { assertEquals(null, vm.uiState.value.pendingJump) }
  }
}

/** Frames the List scrolls toward the opened entry before a test interrupts it. */
private const val SCROLL_FRAMES = 3

/** How much the flash changes a row's average color, summed over red, green and blue, at least. */
private const val FLASH_TINT = 0.05f

/** Room left at each end of the card's edge for its rounded corners. */
private val CORNER_ROOM = 24.dp

/**
 * How far apart, summed over red, green and blue, two pixels can be and still read as one color.
 */
private const val COLOR_TOLERANCE = 0.15f
