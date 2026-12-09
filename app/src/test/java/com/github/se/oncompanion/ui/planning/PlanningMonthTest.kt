// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.planning

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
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
import com.github.se.oncompanion.ui.SMALL_LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertNoTextIsClipped
import com.github.se.oncompanion.ui.navigation.NavigationActions
import com.github.se.oncompanion.ui.textLayout
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Tests of Planning's Month view: the grid and its marks, the selected day's rows and the states
 * that stand in for them in [PlanningContent], its layouts, and the Month with its real ViewModel.
 */
@RunWith(RobolectricTestRunner::class)
class PlanningMonthTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  // Tuesday 17 November 2026: its month's grid runs from Monday 26 October to Sunday 6 December
  private val date = LocalDate.of(2026, 11, 17)
  private val zone = ZoneId.of("Europe/Zurich")

  private fun at(day: LocalDate, hour: Int) = day.atTime(hour, 0).atZone(zone).toInstant()

  private val appointment =
      PlanningItem(
          PlanningSource.Appointment("onco"),
          PlanningTiming.Timed(at(date, 12)),
          "Oncology check-up",
      )
  private val medication =
      PlanningItem(PlanningSource.Medication("p", "m"), PlanningTiming.DateOnly(date), "Vitamin D")
  private val yoga =
      PlanningItem(
          PlanningSource.Event("yoga"),
          PlanningTiming.Timed(at(date.plusDays(1), 10)),
          "Gentle yoga",
      )
  // From Friday 20 at 23:00 to Saturday 21 at 01:00: marked on the day it starts only
  private val nightWalk =
      PlanningItem(
          PlanningSource.Event("walk"),
          PlanningTiming.Timed(at(date.plusDays(3), 23), at(date.plusDays(4), 1)),
          "Night walk",
      )
  // A day with medications only has no mark
  private val nextDayMedication =
      medication.copy(timing = PlanningTiming.DateOnly(date.plusDays(2)))
  private val all = listOf(appointment, medication, yoga, nightWalk, nextDayMedication)

  private fun month(
      items: List<PlanningItem> = all,
      selected: LocalDate = date,
      loading: Boolean = false,
      error: Boolean = false,
      notShared: Boolean = false,
      today: LocalDate = date,
  ): PlanningUiState {
    val byDay = items.groupedByDay(zone)
    val (untimed, scheduled) =
        byDay[selected].orEmpty().partition { it.timing is PlanningTiming.DateOnly }
    return PlanningUiState(
        selected,
        period = PlanningPeriod.of(PlanningView.MONTH, selected),
        itemsByDay = byDay,
        untimedItems = untimed,
        scheduledItems = scheduled,
        isLoading = loading,
        hasError = error,
        today = today,
        isNotShared = notShared,
    )
  }

  private fun render(
      state: PlanningUiState,
      fontScale: Float = 1f,
      darkTheme: Boolean = false,
      caregiverOf: String? = null,
      actions: PlanningActions = PlanningActions({}, {}, {}, {}, {}, onAddAppointment = {}),
  ) {
    compose.setContent {
      CompositionLocalProvider(
          LocalDensity provides Density(LocalDensity.current.density, fontScale)
      ) {
        OncompanionTheme(darkTheme = darkTheme) {
          PlanningContent(
              state,
              state.today,
              zone,
              actions,
              now = date.atTime(9, 0).atZone(zone).toInstant(),
              caregiverOf = caregiverOf,
          )
        }
      }
    }
  }

  private fun day(day: LocalDate) = compose.onNodeWithTag(C.Tag.planningMonthDay(day.toString()))

  /** The row of [item] in the day's list, scrolled into view: the grid above can hide it. */
  private fun row(item: PlanningItem): SemanticsNodeInteraction {
    val tag = C.Tag.planningItem(item.key)
    compose.onNodeWithTag(C.Tag.planning_list).performScrollToNode(hasTestTag(tag))
    return compose.onNodeWithTag(tag)
  }

  private fun bars(tag: (String) -> String, day: LocalDate) =
      compose.onAllNodesWithTag(tag(day.toString()), useUnmergedTree = true)

  private fun assertShowsTheMonth(darkTheme: Boolean) {
    render(month(), darkTheme = darkTheme)
    compose.onNodeWithTag(C.Tag.planning_month_grid).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_view_month).assertIsSelected()
    // The whole weeks, the days of October and December included
    for (shown in listOf(LocalDate.of(2026, 10, 26), date, LocalDate.of(2026, 12, 6))) {
      day(shown).assertExists()
    }
    day(LocalDate.of(2026, 10, 25)).assertDoesNotExist()
    // One bar per kind of entry starting that day; medications have none
    val marked =
        listOf(
            C.Tag::planningMonthAppointments to date,
            C.Tag::planningMonthEvents to date.plusDays(1),
            C.Tag::planningMonthEvents to date.plusDays(3),
        )
    for ((tag, markedDay) in marked) bars(tag, markedDay).assertCountEquals(1)
    bars(C.Tag::planningMonthEvents, date).assertCountEquals(0)
    bars(C.Tag::planningMonthEvents, date.plusDays(4)).assertCountEquals(0)
    bars(C.Tag::planningMonthAppointments, date.plusDays(2)).assertCountEquals(0)
    bars(C.Tag::planningMonthEvents, date.plusDays(2)).assertCountEquals(0)
    // The selected day's rows as in the List, under its line; the grid shows the days instead of
    // the week strip
    compose.onNodeWithTag(C.Tag.planningDayLine(date.toString())).assertExists()
    row(medication).assertExists()
    row(appointment).assertExists()
    compose.onNodeWithTag(C.Tag.planningItem(yoga.key)).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.planning_week).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.planning_heading).assertDoesNotExist()
  }

  @Test fun monthShowsItsWeeksTheirMarksAndTheSelectedDay() = assertShowsTheMonth(false)

  @Test fun monthShowsItsWeeksTheirMarksAndTheSelectedDayInDarkTheme() = assertShowsTheMonth(true)

  @Test
  fun eachDayReadsItsDateTodayAndWhatItHolds() {
    render(month(selected = date.plusDays(3)))
    fun description(day: LocalDate) =
        day(day).fetchSemanticsNode().config[SemanticsProperties.ContentDescription].single()
    val cases =
        listOf(
            date to listOf("Today", "1 appointment"),
            date.plusDays(1) to listOf("1 event"),
            date.plusDays(3) to listOf("1 event"),
        )
    for ((shown, parts) in cases) {
      val text = description(shown)
      for (part in parts) assertTrue("$shown: $text", part in text)
    }
    assertTrue("Today" !in description(date.plusDays(1)))
    assertTrue("appointment" !in description(date.plusDays(1)))
    day(date.plusDays(3)).assertIsSelected()
    day(date).assertIsNotSelected()
    // A day isn't read as a tab
    assertTrue(SemanticsProperties.Role !in day(date).fetchSemanticsNode().config)
  }

  @Test
  fun pastDaysAndTheDaysOfTheMonthsAroundAreMuted() {
    render(month())
    fun numberColor(day: LocalDate) =
        compose
            .onNode(
                hasText(day.dayOfMonth.toString()) and
                    hasAnyAncestor(hasTestTag(C.Tag.planningMonthDay(day.toString()))),
                useUnmergedTree = true,
            )
            .textLayout()
            .layoutInput
            .style
            .color
    val past = numberColor(date.minusDays(7))
    assertNotEquals(past, numberColor(date.plusDays(7)))
    // After today, but outside November: muted like a past day
    assertEquals(past, numberColor(LocalDate.of(2026, 12, 3)))
  }

  @Test
  fun tappingADaySelectsItAndItsLineOpensItInTheList() {
    var selected: LocalDate? = null
    var opened: Pair<LocalDate, Set<String>>? = null
    render(
        month(),
        actions =
            PlanningActions(
                { selected = it },
                {},
                {},
                {},
                {},
                onOpenInList = { day, keys -> opened = day to keys },
            ),
    )
    day(date.plusDays(1)).performClick()
    compose.onNodeWithTag(C.Tag.planningDayLine(date.toString())).performClick()
    compose.runOnIdle {
      assertEquals(date.plusDays(1), selected)
      // The appointments and events flash; medications don't
      assertEquals(date to setOf(appointment.key), opened)
    }
  }

  @Test
  fun arrowsAndSwipesMoveByAMonth() {
    var moves = 0
    render(month(), actions = PlanningActions({}, { moves -= 1 }, { moves += 10 }, {}, {}))
    compose.onNodeWithTag(C.Tag.planning_next).performClick()
    compose.onNodeWithTag(C.Tag.planning_previous).performClick()
    compose.onNodeWithTag(C.Tag.planning_month_grid).performTouchInput { swipeLeft() }
    compose.onNodeWithTag(C.Tag.planning_month_grid).performTouchInput { swipeRight() }
    compose.runOnIdle { assertEquals(18, moves) }
    compose.onNodeWithContentDescription("Next month").assertExists()
    compose.onNodeWithContentDescription("Previous month").assertExists()
  }

  @Test
  fun theLastMonthStopsAtItsLastDayAndSwipesNoFurther() {
    var next = 0
    val last = PlanningDates.MAX_DAY
    render(
        month(items = emptyList(), selected = last),
        actions = PlanningActions({}, {}, { next++ }, {}, {}),
    )
    day(last).assertExists()
    day(last.plusDays(1)).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.planning_month_grid).performTouchInput { swipeLeft() }
    compose.runOnIdle { assertEquals(0, next) }
  }

  @Test
  fun addSitsBesideTheArrowsAndFillsInTheSelectedDay() {
    var added: LocalDate? = null
    render(
        month(selected = date.plusDays(3)),
        actions = PlanningActions({}, {}, {}, {}, {}, onAddAppointment = { added = it }),
    )
    // No floating button in Month
    compose.onAllNodesWithTag(C.Tag.planning_add).assertCountEquals(1)
    compose.onNodeWithTag(C.Tag.planning_add).performClick()
    compose.runOnIdle { assertEquals(date.plusDays(3), added) }
  }

  @Test
  fun aDayWithNothingPlannedSaysSo() {
    render(month(selected = date.plusDays(5)))
    compose.onNodeWithTag(C.Tag.planning_month_grid).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_empty).assertExists()
  }

  @Test
  fun aMonthNotReadYetShowsPlaceholdersUnderTheGrid() {
    render(month(items = emptyList(), loading = true))
    compose.onNodeWithTag(C.Tag.planning_month_grid).assertExists()
    compose.onAllNodesWithTag(C.Tag.planning_skeleton).assertCountEquals(3)
  }

  @Test
  fun aMonthThatCouldNotBeReadOffersRetry() {
    var retried = false
    render(
        month(items = emptyList(), error = true),
        actions = PlanningActions({}, {}, {}, {}, { retried = true }),
    )
    compose.onNodeWithTag(C.Tag.planning_month_grid).assertExists()
    compose.onNodeWithTag(C.Tag.planning_retry).performScrollTo().performClick()
    compose.runOnIdle { assertEquals(true, retried) }
  }

  @Test
  fun cachedEntriesStayWhileTheyRefreshOrFail() {
    render(month(loading = true, error = true))
    compose.onNodeWithTag(C.Tag.planning_loading).assertExists()
    compose.onNodeWithTag(C.Tag.planning_error).assertExists()
    bars(C.Tag::planningMonthAppointments, date).assertCountEquals(1)
    row(appointment).assertExists()
  }

  @Test
  fun aCaregiverKeepsTheMonthButSeesNothingNotShared() {
    render(month(items = emptyList(), notShared = true), caregiverOf = "Anne")
    compose.onNodeWithTag(C.Tag.not_shared).assertExists()
    compose.onNodeWithTag(C.Tag.planning_month_grid).assertExists()
    compose.onNodeWithTag(C.Tag.planning_next).assertExists()
    compose.onNodeWithTag(C.Tag.planningDayLine(date.toString())).assertDoesNotExist()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun atDoubleFontEachDayStaysATouchTargetAndNoTextIsCut() {
    render(month(), fontScale = 2f)
    for (offset in 0L..6L) day(date.plusDays(offset)).assertHeightIsAtLeast(48.dp)
    compose.assertNoTextIsClipped()
  }

  private fun assertSideBySide(fontScale: Float) {
    render(month(), fontScale = fontScale)
    for (tag in listOf(C.Tag.planning_previous, C.Tag.planning_next, C.Tag.planning_add)) {
      compose.onNodeWithTag(tag).performScrollTo().assertIsFullyVisible()
    }
    day(date).performScrollTo().assertIsFullyVisible()
    // The day sits beside the grid, not under it
    val grid = compose.onNodeWithTag(C.Tag.planning_month_grid).fetchSemanticsNode().boundsInRoot
    val line =
        compose
            .onNodeWithTag(C.Tag.planningDayLine(date.toString()))
            .fetchSemanticsNode()
            .boundsInRoot
    assertTrue("the day must be beside the grid", line.left >= grid.right)
    row(appointment).assertIsFullyVisible()
    // At a large font the switcher leaves the bar for the top of the grid's side
    val switcher = compose.onNodeWithTag(C.Tag.planning_view_month)
    if (fontScale > 1f) switcher.performScrollTo()
    // The scroll settles before the switcher is measured
    compose.waitForIdle()
    switcher.assertIsFullyVisible()
    compose.assertNoTextIsClipped()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscapePutsTheDayBesideTheGrid() = assertSideBySide(1f)

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscapeAtDoubleFontPutsTheDayBesideTheGrid() = assertSideBySide(2f)

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun smallLandscapePutsTheDayBesideTheGrid() = assertSideBySide(1f)

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun smallLandscapeAtDoubleFontPutsTheDayBesideTheGrid() = assertSideBySide(2f)

  private fun viewModel() =
      PlanningViewModel(
          ownPlanning(FakePlanningRepository().apply { items.value = all }),
          Clock.fixed(at(date, 9), zone),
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
  fun monthMovesByAMonthAndItsDayLineOpensTheList() {
    val vm = viewModel()
    show(vm)
    compose.onNodeWithTag(C.Tag.planning_view_month).performClick()
    compose.onNodeWithText("This view is coming soon.").assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.planning_month_grid).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_next).performClick()
    compose.runOnIdle {
      assertEquals(LocalDate.of(2026, 12, 1), vm.uiState.value.period.start)
      assertEquals(LocalDate.of(2026, 12, 17), vm.uiState.value.selectedDate)
    }
    compose.onNodeWithTag(C.Tag.planning_today).performClick()
    day(date.plusDays(1)).performClick()
    compose.onNodeWithTag(C.Tag.planningDayLine(date.plusDays(1).toString())).performClick()
    compose.runOnIdle {
      val state = vm.uiState.value
      assertEquals(PlanningView.LIST, state.view)
      assertEquals(date.plusDays(1), state.selectedDate)
      assertEquals(PlanningListJump(date.plusDays(1), setOf(yoga.key)), state.pendingJump)
    }
  }

  @Test
  fun theMonthAndTheSelectedDaySurviveRecreation() {
    val vm = viewModel()
    show(vm)
    compose.onNodeWithTag(C.Tag.planning_view_month).performClick()
    compose.onNodeWithTag(C.Tag.planning_month_grid).performTouchInput { swipeLeft() }
    val picked = LocalDate.of(2026, 12, 9)
    day(picked).performClick()
    compose.activityRule.scenario.recreate()
    show(vm)
    compose.onNodeWithTag(C.Tag.planning_view_month).assertIsSelected()
    day(picked).assertIsSelected()
    compose.onNodeWithTag(C.Tag.planningDayLine(picked.toString())).assertExists()
  }
}
