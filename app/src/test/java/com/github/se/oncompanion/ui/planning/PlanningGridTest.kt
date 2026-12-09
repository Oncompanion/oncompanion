// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.planning

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import com.github.se.oncompanion.model.planning.*
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.SMALL_LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.common.DateTimeFormats
import com.github.se.oncompanion.ui.common.LocalDateTimeFormats
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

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

  private fun show(items: List<PlanningItem>, fontScale: Float = 1f, darkTheme: Boolean = false) {
    compose.setContent { Grid(items, fontScale, darkTheme) }
  }

  @Composable
  private fun Grid(items: List<PlanningItem>, fontScale: Float = 1f, darkTheme: Boolean = false) {
    OncompanionTheme(darkTheme = darkTheme) {
      val density = LocalDensity.current
      // Fixed formats, so the descriptions read the same on every machine
      CompositionLocalProvider(
          LocalDensity provides Density(density.density, fontScale),
          LocalDateTimeFormats provides DateTimeFormats(Locale.ENGLISH, "dd/MM/uuuu", true),
      ) {
        PlanningGrid(
            view = PlanningView.WEEK,
            days = week,
            itemsByDay = items.groupBy { it.timing.dateIn(zone) },
            sizes = HourGridSizes,
            today = monday,
            zoneId = zone,
            locale = Locale.ENGLISH,
            nowMinute = 9 * 60,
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
}
