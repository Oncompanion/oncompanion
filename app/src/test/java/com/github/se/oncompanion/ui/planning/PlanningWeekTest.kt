// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.planning

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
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
import com.github.se.oncompanion.ui.navigation.NavigationActions
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Tests of Planning's Week view: what [PlanningContent] shows in its place while it reads or when
 * it can't, and the Week with its real ViewModel, from the switcher to the List.
 */
@RunWith(RobolectricTestRunner::class)
class PlanningWeekTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  // A Friday: its week runs from Monday 28 September to Sunday 4 October
  private val date = LocalDate.of(2026, 10, 2)
  private val monday = LocalDate.of(2026, 9, 28)
  private val zone = ZoneId.of("Europe/Zurich")
  private val item =
      PlanningItem(
          PlanningSource.Appointment("test"),
          PlanningTiming.Timed(date.atTime(9, 0).atZone(zone).toInstant()),
          "Doctor consultation",
          "Room 3",
      )
  private val block = C.Tag.planningGridBlock(item.key, date.toString())

  private fun week(
      items: List<PlanningItem> = listOf(item),
      loading: Boolean = false,
      error: Boolean = false,
      notShared: Boolean = false,
      today: LocalDate = date,
  ) =
      PlanningUiState(
          date,
          period = PlanningPeriod.of(PlanningView.WEEK, date),
          itemsByDay = items.groupBy { date },
          isLoading = loading,
          hasError = error,
          today = today,
          isNotShared = notShared,
      )

  private fun render(
      state: PlanningUiState,
      fontScale: Float = 1f,
      caregiverOf: String? = null,
      actions: PlanningActions = PlanningActions({}, {}, {}, {}, {}, onAddAppointment = {}),
      reminderNotice: (@Composable () -> Unit)? = null,
  ) {
    compose.setContent {
      CompositionLocalProvider(
          LocalDensity provides Density(LocalDensity.current.density, fontScale)
      ) {
        OncompanionTheme {
          PlanningContent(
              state,
              state.today,
              zone,
              actions,
              now = date.atTime(12, 0).atZone(zone).toInstant(),
              caregiverOf = caregiverOf,
              reminderNotice = reminderNotice,
          )
        }
      }
    }
  }

  @Test
  fun weekShowsItsSevenDaysInAGridInsteadOfTheList() {
    render(week())
    compose.onNodeWithTag(C.Tag.planning_grid).assertIsDisplayed()
    for (offset in 0L until 7L) {
      compose
          .onNodeWithTag(C.Tag.planningGridDay(monday.plusDays(offset).toString()))
          .assertExists()
    }
    compose.onNodeWithTag(block).assertExists()
    compose.onNodeWithTag(C.Tag.planning_view_week).assertIsSelected()
    // The grid shows the days, so neither the week strip nor the day's heading repeat them
    compose.onNodeWithTag(C.Tag.planning_list).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.planning_week).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.planning_heading).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.planning_next).assertIsDisplayed()
  }

  @Test
  fun anEmptyWeekStillShowsItsGrid() {
    render(week(items = emptyList()))
    compose.onNodeWithTag(C.Tag.planning_grid).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_empty).assertDoesNotExist()
  }

  @Test
  fun aWeekNotReadYetShowsPlaceholders() {
    render(week(items = emptyList(), loading = true))
    compose.onNodeWithTag(C.Tag.planning_loading).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_grid).assertDoesNotExist()
  }

  @Test
  fun aWeekThatCouldNotBeReadOffersRetry() {
    var retried = false
    render(
        week(items = emptyList(), error = true),
        actions = PlanningActions({}, {}, {}, {}, { retried = true }),
    )
    compose.onNodeWithTag(C.Tag.planning_grid).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.planning_retry).performClick()
    compose.runOnIdle { assertEquals(true, retried) }
  }

  @Test
  fun cachedEntriesStayInTheGridWhileTheyRefreshOrFail() {
    render(week(loading = true, error = true))
    compose.onNodeWithTag(C.Tag.planning_loading).assertExists()
    compose.onNodeWithTag(C.Tag.planning_error).assertExists()
    compose.onNodeWithTag(block).assertExists()
  }

  @Test
  fun aCaregiverSeesNoGridWhenThePlanningIsNotShared() {
    render(week(notShared = true), caregiverOf = "Anne")
    compose.onNodeWithTag(C.Tag.not_shared).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_grid).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.planning_next).assertIsDisplayed()
  }

  private fun assertAddsOn(today: LocalDate, expected: LocalDate) {
    var added: LocalDate? = null
    render(
        week(today = today),
        actions = PlanningActions({}, {}, {}, {}, {}, onAddAppointment = { added = it }),
    )
    compose.onNodeWithTag(C.Tag.planning_add).performClick()
    compose.runOnIdle { assertEquals(expected, added) }
  }

  @Test
  fun addFillsInTodayWhenTheWeekShowsIt() =
      assertAddsOn(today = date.minusDays(1), date.minusDays(1))

  @Test fun addFillsInTheFirstDayOfAnotherWeek() = assertAddsOn(today = date.plusWeeks(2), monday)

  private fun assertControlsFullyVisible(fontScale: Float) {
    render(week(), fontScale = fontScale)
    compose.onNodeWithTag(C.Tag.planning_previous).assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.planning_next).assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.planning_add).assertIsFullyVisible()
    // The switcher leaves the bar at a large font, so Week keeps a way back to the List
    compose.onNodeWithTag(C.Tag.planning_view_week).assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.planning_grid).assertIsDisplayed()
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscapeKeepsTheWeekControlsFullyVisible() = assertControlsFullyVisible(1f)

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscapeAtDoubleFontKeepsTheWeekControlsFullyVisible() = assertControlsFullyVisible(2f)

  @Test
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun smallLandscapeKeepsTheWeekControlsFullyVisible() = assertControlsFullyVisible(1f)

  @Test
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun smallLandscapeAtDoubleFontKeepsTheWeekControlsFullyVisible() = assertControlsFullyVisible(2f)

  @Test
  fun theLastSupportedWeekStopsAtItsLastDay() {
    val last = PlanningDates.MAX_DAY
    render(
        PlanningUiState(
            last,
            period = PlanningPeriod.of(PlanningView.WEEK, last),
            isLoading = false,
        )
    )
    compose.onNodeWithTag(C.Tag.planningGridDay(last.toString())).assertExists()
    compose.onNodeWithTag(C.Tag.planningGridDay(last.minusDays(4).toString())).assertExists()
    compose.onNodeWithTag(C.Tag.planningGridDay(last.plusDays(1).toString())).assertDoesNotExist()
  }

  // The controls, a notice and an error leave the hours no room unless they scroll away
  @Test
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun aCrowdedSmallLandscapeStillReachesTheEntries() {
    render(
        week(error = true),
        fontScale = 2f,
        reminderNotice = { Spacer(Modifier.height(120.dp)) },
    )
    compose.onNodeWithTag(C.Tag.planning_grid).performScrollTo()
    compose.onNodeWithTag(C.Tag.planning_grid).assertIsFullyVisible()
    compose.onNodeWithTag(block).performScrollTo()
    compose.onNodeWithTag(block).assertIsFullyVisible()
  }

  @Test
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun draggingTheHoursUpFirstScrollsTheControlsAway() {
    render(week())
    fun top(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.top
    val day = C.Tag.planningGridDay(date.toString())
    val controls = top(C.Tag.planning_next)
    val hours = top(day) - top(C.Tag.planning_grid)
    // A short drag, held still before it ends so it doesn't fling
    compose.onNodeWithTag(C.Tag.planning_grid).performTouchInput {
      down(center)
      repeat(6) { moveBy(Offset(0f, -10f)) }
      advanceEventTime(500)
      up()
    }
    assertTrue("the controls must move up", top(C.Tag.planning_next) < controls)
    assertEquals(hours, top(day) - top(C.Tag.planning_grid), 0.5f)
  }

  private fun viewModel() =
      PlanningViewModel(
          ownPlanning(FakePlanningRepository().apply { items.value = listOf(item) }),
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
  fun weekMovesByAWeekAndATappedEntryOpensInTheList() {
    val vm = viewModel()
    show(vm)
    compose.onNodeWithTag(C.Tag.planning_view_week).performClick()
    compose.onNodeWithText("This view is coming soon.").assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.planning_grid).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_next).performClick()
    compose.runOnIdle { assertEquals(monday.plusWeeks(1), vm.uiState.value.period.start) }
    compose.onNodeWithTag(block).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.planning_previous).performClick()
    compose.onNodeWithTag(block).performClick()
    compose.runOnIdle {
      val state = vm.uiState.value
      assertEquals(PlanningView.LIST, state.view)
      assertEquals(date, state.selectedDate)
      assertEquals(PlanningListJump(date, setOf(item.key)), state.pendingJump)
    }
    compose.onNodeWithTag(C.Tag.planning_list).assertIsDisplayed()
  }

  @Test
  fun theWeekShownSurvivesRecreation() {
    val vm = viewModel()
    show(vm)
    compose.onNodeWithTag(C.Tag.planning_view_week).performClick()
    compose.onNodeWithTag(C.Tag.planning_next).performClick()
    compose.activityRule.scenario.recreate()
    show(vm)
    compose.onNodeWithTag(C.Tag.planning_view_week).assertIsSelected()
    compose.onNodeWithTag(C.Tag.planningGridDay(monday.plusWeeks(1).toString())).assertExists()
  }
}
