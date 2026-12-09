// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.planning

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import com.github.se.oncompanion.model.planning.PlanningItem
import com.github.se.oncompanion.model.planning.PlanningSource
import com.github.se.oncompanion.model.planning.PlanningTiming
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertTextIsNotClipped
import com.github.se.oncompanion.ui.common.DateTimeFormats
import com.github.se.oncompanion.ui.common.LocalDateTimeFormats
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of moving between the periods of the hour grids: the range in the header, and swiping. */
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

  private fun assertLandscapeFits(fontScale: Float, darkTheme: Boolean = false) {
    render(state(PlanningView.WEEK), fontScale, darkTheme)
    compose.onNodeWithTag(C.Tag.planning_period_title).assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.planning_next).assertIsFullyVisible()
    compose
        .onNodeWithTag(C.Tag.planning_period_title, useUnmergedTree = true)
        .assertTextIsNotClipped()
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun landscapeKeepsTheRangeWhole() = assertLandscapeFits(1f)

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun landscapeAtDoubleFontKeepsTheRangeWhole() = assertLandscapeFits(2f)

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun landscapeInDarkThemeKeepsTheRangeWhole() = assertLandscapeFits(1f, darkTheme = true)
}
