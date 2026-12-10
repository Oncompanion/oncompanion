// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.planning

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import com.github.se.oncompanion.model.planning.*
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.PHONE
import com.github.se.oncompanion.ui.SMALL_LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.common.DateTimeFormats
import com.github.se.oncompanion.ui.common.LocalDateTimeFormats
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import com.github.se.oncompanion.ui.theme.Spacing
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of [PlanningGrid] showing a week of appointments and events, held sideways. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = LANDSCAPE_PHONE)
class PlanningGridTest {
  @get:Rule val compose = createComposeRule()
  private val zone = ZoneId.of("Europe/Zurich")
  private val monday = LocalDate.parse("2026-11-30")
  private val week = (0L..6L).map { monday.plusDays(it) }

  private fun timed(source: PlanningSource, title: String, hour: Int, endHour: Int) =
      PlanningItem(
          source,
          PlanningTiming.Timed(
              monday.atTime(hour, 0).atZone(zone).toInstant(),
              monday.atTime(endHour, 0).atZone(zone).toInstant(),
          ),
          title,
      )

  private val appointment = timed(PlanningSource.Appointment("a"), "Oncology", 10, 11)
  private val event = timed(PlanningSource.Event("e"), "Walk", 10, 12)
  private val third = timed(PlanningSource.Event("f"), "Lunch", 10, 11)
  private val medication =
      PlanningItem(
          PlanningSource.Medication("p", "m"),
          PlanningTiming.DateOnly(monday),
          "Ondansetron",
      )

  private val opened = mutableListOf<Pair<LocalDate, Set<String>>>()

  /** The theme's colors, recorded when the grid is shown. */
  private lateinit var colors: ColorScheme

  /** Whether [color], the color of a block's text, is drawn somewhere in the node. */
  private fun SemanticsNodeInteraction.draws(color: Color): Boolean {
    val pixels = captureToImage().toPixelMap()
    return (0 until pixels.width).any { x ->
      (0 until pixels.height).any { y ->
        val pixel = pixels[x, y]
        abs(pixel.red - color.red) + abs(pixel.green - color.green) + abs(pixel.blue - color.blue) <
            0.1f
      }
    }
  }

  private fun show(
      items: List<PlanningItem>,
      fontScale: Float = 1f,
      darkTheme: Boolean = false,
      view: PlanningView = PlanningView.WEEK,
  ) {
    compose.setContent { Grid(items, fontScale, darkTheme, view) }
  }

  @Composable
  private fun Grid(
      items: List<PlanningItem>,
      fontScale: Float = 1f,
      darkTheme: Boolean = false,
      view: PlanningView = PlanningView.WEEK,
  ) {
    OncompanionTheme(darkTheme = darkTheme) {
      colors = MaterialTheme.colorScheme
      val density = LocalDensity.current
      // Fixed formats, so the descriptions read the same on every machine
      CompositionLocalProvider(
          LocalDensity provides Density(density.density, fontScale),
          LocalDateTimeFormats provides DateTimeFormats(Locale.ENGLISH, "dd/MM/uuuu", true),
      ) {
        PlanningGrid(
            view = view,
            days = if (view == PlanningView.WEEK) week else week.take(3),
            itemsByDay = items.groupBy { it.timing.dateIn(zone) },
            sizes = HourGridSizes,
            today = monday,
            zoneId = zone,
            locale = Locale.ENGLISH,
            now = monday.atTime(9, 0).atZone(zone).toInstant(),
            onOpenInList = { date, keys -> opened += date to keys },
        )
      }
    }
  }

  private fun block(item: PlanningItem) =
      compose.onNodeWithTag(C.Tag.planningGridBlock(item.key, monday.toString()))

  private fun more(item: PlanningItem) =
      compose.onNodeWithTag(C.Tag.planningGridMore(item.key, monday.toString()))

  @Test
  fun anEmptyWeekShowsItsDaysWithoutBlocks() {
    show(emptyList())
    compose.onNodeWithTag(C.Tag.planning_grid).assertIsDisplayed()
    week.forEach { compose.onNodeWithTag(C.Tag.planningGridDay(it.toString())).assertExists() }
    compose.onNodeWithContentDescription("Today", substring = true).assertIsDisplayed()
    compose.onAllNodes(hasClickAction()).assertCountEquals(0)
  }

  private fun assertTappingOpensInTheList(darkTheme: Boolean) {
    show(listOf(appointment, event, medication), darkTheme = darkTheme)
    block(appointment).assertIsFullyVisible()
    block(appointment)
        .assertContentDescriptionEquals("30/11/2026, Appointment, Oncology, 10:00 to 11:00")
        .performClick()
    block(event).assertIsFullyVisible()
    block(event).performClick()
    // Medications have no hour: they stay in the List
    compose.onNodeWithText("Ondansetron").assertDoesNotExist()
    assertEquals(listOf(monday to setOf(appointment.key), monday to setOf(event.key)), opened)
  }

  @Test fun tappingAnEntryOpensItInTheList() = assertTappingOpensInTheList(darkTheme = false)

  @Test
  fun tappingAnEntryOpensItInTheListInDarkTheme() = assertTappingOpensInTheList(darkTheme = true)

  /**
   * Shows [items] at [fontScale]: [event], the longest, keeps its lane and the others go to "+n".
   */
  private fun assertMoreHolds(
      items: List<PlanningItem>,
      fontScale: Float,
      hidden: List<PlanningItem>,
  ) {
    show(items, fontScale = fontScale)
    block(event).assertIsFullyVisible()
    more(hidden.first()).assertIsFullyVisible()
    val entries = if (hidden.size == 1) "entry" else "entries"
    more(hidden.first())
        .assertContentDescriptionEquals(
            "30/11/2026, ${hidden.size} more $entries: ${hidden.joinToString { it.title }}"
        )
        .performClick()
    assertEquals(listOf(monday to hidden.map { it.key }.toSet()), opened)
  }

  @Test
  fun aThirdOverlappingEntryShowsAsMore() =
      assertMoreHolds(listOf(appointment, event, third), 1f, listOf(appointment, third))

  @Test
  fun withLargeTextASecondOverlappingEntryShowsAsMore() =
      assertMoreHolds(listOf(appointment, event), 2f, listOf(appointment))

  @Test
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun aSmallPhoneHeldSidewaysStillShowsTheEntries() {
    show(listOf(appointment, event))
    block(appointment).assertIsFullyVisible()
    block(event).assertIsFullyVisible()
  }

  @Test
  fun theNextDayOfAnEntryCrossingMidnightOpensTheDayItStarts() {
    val night =
        PlanningItem(
            PlanningSource.Event("n"),
            PlanningTiming.Timed(
                monday.atTime(22, 0).atZone(zone).toInstant(),
                monday.plusDays(1).atTime(2, 0).atZone(zone).toInstant(),
            ),
            "Night shift",
        )
    show(listOf(night))
    val tuesday = monday.plusDays(1)
    compose
        .onNodeWithTag(C.Tag.planningGridBlock(night.key, tuesday.toString()))
        .assertContentDescriptionEquals("30/11/2026, Support event, Night shift, 22:00 to 02:00")
        .performScrollTo()
        .performClick()
    // The List lists an entry under the day it starts
    assertEquals(listOf(monday to setOf(night.key)), opened)
  }

  @Test
  fun theHoursAreLeftOutOfWhatScreenReadersRead() {
    show(emptyList())
    compose.onNodeWithText("10:00").assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.planning_grid).assertIsDisplayed()
  }

  @Test
  fun theGridKeepsItsScrollWhenTheActivityIsRecreated() {
    val restoration = StateRestorationTester(compose)
    restoration.setContent { Grid(listOf(appointment)) }
    val hours =
        compose.onNode(hasScrollAction() and hasAnyAncestor(hasTestTag(C.Tag.planning_grid)))
    fun offset() =
        hours.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
    val opening = offset()
    hours.performTouchInput { swipeUp() }
    compose.waitForIdle()
    val scrolled = offset()
    assertNotEquals(opening, scrolled)
    restoration.emulateSavedInstanceStateRestore()
    assertEquals(scrolled, offset())
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun aWideEnoughLaneShowsItsTitleEvenWhenItIsCut() {
    // Too long for its lane: it ends in an ellipsis but still shows
    val long =
        timed(PlanningSource.Event("l"), "Support group for patients and their families", 10, 12)
    show(listOf(long))
    assertTrue(block(long).draws(colors.onSecondaryContainer))
  }

  @Test
  @Config(qualifiers = PHONE)
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun aLaneTooNarrowForItsTextShowsOnlyItsColor() {
    show(listOf(appointment, event), fontScale = 2f)
    assertFalse(block(event).draws(colors.onSecondaryContainer))
    assertFalse(more(appointment).draws(colors.onSurface))
    // TalkBack still reads both in full
    block(event).assertContentDescriptionEquals("30/11/2026, Support event, Walk, 10:00 to 12:00")
    more(appointment).assertContentDescriptionEquals("30/11/2026, 1 more entry: Oncology")
  }

  @Test
  fun onlyAWeekAtALargeFontShrinksTheDayNamesToALetter() {
    // Monday 30 November's name, as each grid writes it, and the one it must not write
    data class Case(
        val view: PlanningView,
        val fontScale: Float,
        val name: String,
        val absent: String?,
    )
    val cases =
        listOf(
            Case(PlanningView.THREE_DAYS, 2f, "Mon", absent = "M"),
            Case(PlanningView.WEEK, 2f, "M", absent = "Mon"),
            Case(PlanningView.WEEK, 1f, "Mon", absent = "M"),
        )
    var shown by mutableStateOf(cases.first())
    compose.setContent { Grid(emptyList(), shown.fontScale, view = shown.view) }
    for (case in cases) {
      shown = case
      compose.onNodeWithText(case.name, useUnmergedTree = true).assertExists()
      case.absent?.let { compose.onNodeWithText(it, useUnmergedTree = true).assertDoesNotExist() }
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun aTitleShowsOnlyOnceItsFirstThreeCharactersFit() {
    // 1 px narrower than "Onc…" hides the title; as wide shows it: the width alone triggers a new
    // measure
    var short by mutableIntStateOf(1)
    compose.setContent {
      OncompanionTheme {
        val density = LocalDensity.current
        val needed =
            rememberTextMeasurer().measure("Onc…", MaterialTheme.typography.labelSmall).size.width +
                with(density) { Spacing.xxs.roundToPx() } * 2
        Row(Modifier.width(with(density) { (needed - short).toDp() })) {
          BlockLabel("Oncology check-up", whole = false)
        }
      }
    }
    val title = compose.onNodeWithText("Oncology check-up", useUnmergedTree = true)
    title.assertDoesNotExist()
    short = 0
    title.assertExists()
  }
}
