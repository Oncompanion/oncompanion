// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.planning

import androidx.activity.ComponentActivity
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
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
import com.github.se.oncompanion.model.planning.PlanningSource
import com.github.se.oncompanion.model.planning.PlanningTiming
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.common.DateTimeFormats
import com.github.se.oncompanion.ui.common.LocalDateTimeFormats
import com.github.se.oncompanion.ui.navigation.NavigationActions
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import java.time.Clock
import java.time.Instant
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

/**
 * Tests of the current moment on [PlanningGrid]: the now line and its pill, the shading of the
 * past, and the look and reading of entries that are over or happening now.
 */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class PlanningGridNowTest {
  @get:Rule val compose = createComposeRule()
  private val zone = ZoneId.of("Europe/Zurich")
  private val monday = LocalDate.parse("2026-11-30")
  private val wednesday = monday.plusDays(2)
  private val week = (0L..6L).map { monday.plusDays(it) }

  private fun at(day: LocalDate, hour: Int, minute: Int = 0): Instant =
      day.atTime(hour, minute).atZone(zone).toInstant()

  private fun event(id: String, title: String, day: LocalDate, from: Int, to: Int) =
      PlanningItem(
          PlanningSource.Event(id),
          PlanningTiming.Timed(at(day, from), at(day, to)),
          title,
      )

  // Wednesday at 14:20: the yoga is under way, the blood test is over, the walk is to come
  private val now = at(wednesday, 14, 20)
  private val yoga = event("y", "Yoga", wednesday, 14, 16)
  private val bloodTest = event("b", "Blood test", wednesday, 9, 10)
  private val walk = event("w", "Walk", wednesday, 17, 18)

  /** The theme's colors, recorded when the grid is shown. */
  private lateinit var colors: ColorScheme

  /** What the grid shows, set by [show]: a test can set its content only once. */
  private data class Shown(
      val items: List<PlanningItem>,
      val days: List<LocalDate>,
      val view: PlanningView,
      val fontScale: Float,
      val darkTheme: Boolean,
      val is24Hour: Boolean,
  )

  private val shown = mutableStateOf<Shown?>(null)
  private val shownNow = mutableStateOf(now)

  private fun show(
      items: List<PlanningItem>,
      days: List<LocalDate> = week,
      view: PlanningView = PlanningView.WEEK,
      fontScale: Float = 1f,
      darkTheme: Boolean = false,
      is24Hour: Boolean = true,
  ) {
    val first = shown.value == null
    shown.value = Shown(items, days, view, fontScale, darkTheme, is24Hour)
    if (!first) return compose.waitForIdle()
    compose.setContent {
      val it = shown.value ?: return@setContent
      OncompanionTheme(darkTheme = it.darkTheme) {
        colors = MaterialTheme.colorScheme
        CompositionLocalProvider(
            LocalDensity provides Density(LocalDensity.current.density, it.fontScale),
            LocalDateTimeFormats provides
                DateTimeFormats(Locale.ENGLISH, "dd/MM/uuuu", it.is24Hour),
        ) {
          PlanningGrid(
              view = it.view,
              days = it.days,
              itemsByDay = it.items.groupBy { item -> item.timing.dateIn(zone) },
              sizes = HourGridSizes,
              today = wednesday,
              zoneId = zone,
              locale = Locale.ENGLISH,
              now = shownNow.value,
              onOpenInList = { _, _ -> },
          )
        }
      }
    }
  }

  private val pill
    get() = compose.onNodeWithTag(C.Tag.planning_grid_now)

  private fun block(item: PlanningItem) =
      compose.onNodeWithTag(C.Tag.planningGridBlock(item.key, wednesday.toString()))

  private fun SemanticsNodeInteraction.centerY() =
      getBoundsInRoot().let { (it.top + it.bottom) / 2 }

  /** The color drawn at ([x], [y]) of the screen, in dp from its top left corner. */
  private fun ImageBitmap.at(x: Float, y: Float): Color {
    val density = compose.density.density
    return toPixelMap()[(x * density).toInt(), (y * density).toInt()]
  }

  /** Whether [color] is drawn somewhere in the node. */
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

  @Test
  fun todayShowsThePillAtTheCurrentTimeOnTheLine() {
    show(listOf(yoga))
    pill.assertIsFullyVisible()
    // The yoga started at 14:00: 20 minutes of a 33 dp hour above the line
    val expected = block(yoga).getBoundsInRoot().top.value - 1f + 33f * 20 / 60
    assertEquals(expected, pill.centerY().value, 1.5f)
  }

  @Test
  fun theLineMovesOnWithTheTime() {
    show(emptyList())
    val before = pill.centerY()
    shownNow.value = at(wednesday, 15, 20)
    compose.waitForIdle()
    assertEquals(33f, (pill.centerY() - before).value, 1f)
  }

  @Test
  fun thePillStaysWithinTheDayAtMidnightAndJustBefore() {
    show(emptyList())
    val day = compose.onNodeWithTag(C.Tag.planningGridDay(wednesday.toString()))
    for (time in listOf(at(wednesday, 0), at(wednesday, 23, 59))) {
      shownNow.value = time
      compose.waitForIdle()
      // Unclipped: the scroll would hide the part of the pill outside the day
      val pillNode = pill.fetchSemanticsNode()
      val dayNode = day.fetchSemanticsNode()
      val top = pillNode.positionInRoot.y
      val dayTop = dayNode.positionInRoot.y
      assertTrue("$time", top >= dayTop - 0.5f)
      assertTrue("$time", top + pillNode.size.height <= dayTop + dayNode.size.height + 0.5f)
    }
  }

  @Test
  fun withoutTodayThereIsNoLine() {
    for (days in listOf(week.map { it.plusWeeks(1) }, week.map { it.minusWeeks(1) })) {
      show(emptyList(), days)
      pill.assertDoesNotExist()
      compose.onNodeWithTag(C.Tag.planning_grid).assertIsDisplayed()
    }
  }

  /** The middle of [day]'s column, in dp from the left of the screen. */
  private fun column(day: LocalDate): Float =
      compose.onNodeWithTag(C.Tag.planningGridDay(day.toString())).getBoundsInRoot().let {
        (it.left + it.right).value / 2
      }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun pastDaysAndTodaysPastHoursAreShaded() {
    show(emptyList())
    val image = compose.onRoot().captureToImage()
    val line = pill.centerY().value
    val above = line - 10f
    val below = line + 10f
    val tuesday = image.at(column(monday.plusDays(1)), below)
    val todayBefore = image.at(column(wednesday), above)
    val todayAfter = image.at(column(wednesday), below)
    val thursday = image.at(column(wednesday.plusDays(1)), below)
    // A past day is shaded at every hour, today only before now, and the days to come not at all
    assertNotEquals(thursday, tuesday)
    assertEquals(tuesday, image.at(column(monday.plusDays(1)), above))
    assertNotEquals(todayAfter, todayBefore)
    // Today keeps its tint after now
    assertNotEquals(thursday, todayAfter)
    assertEquals(thursday, image.at(column(wednesday.plusDays(1)), above))
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun theDotMarksTodaysColumnUnlessThePillIsBesideIt() {
    // Today is the third column of the week, and the first of 3 days starting today
    for ((days, hasDot) in listOf(week to true, (0L..2L).map { wednesday.plusDays(it) } to false)) {
      show(emptyList(), days, if (hasDot) PlanningView.WEEK else PlanningView.THREE_DAYS)
      val start =
          compose
              .onNodeWithTag(C.Tag.planningGridDay(wednesday.toString()))
              .getBoundsInRoot()
              .left
              .value
      // Inside the dot, past the end of the pill and below the line
      val pixel = compose.onRoot().captureToImage().at(start + 3f, pill.centerY().value + 3.5f)
      val primary = colors.primary
      val isPrimary =
          abs(pixel.red - primary.red) +
              abs(pixel.green - primary.green) +
              abs(pixel.blue - primary.blue) < 0.1f
      assertEquals("$days", hasDot, isPrimary)
    }
  }

  private fun assertEntriesSayWhereTheyStand(darkTheme: Boolean) {
    show(
        listOf(yoga, bloodTest, walk),
        view = PlanningView.THREE_DAYS,
        days = week.drop(2).take(3),
        darkTheme = darkTheme,
    )
    block(yoga)
        .assertContentDescriptionEquals(
            "02/12/2026, Support event, Yoga, 14:00 to 16:00, Happening now"
        )
    block(bloodTest)
        .performScrollTo()
        .assertContentDescriptionEquals(
            "02/12/2026, Support event, Blood test, 09:00 to 10:00, Past"
        )
    block(walk)
        .performScrollTo()
        .assertContentDescriptionEquals("02/12/2026, Support event, Walk, 17:00 to 18:00")
    assertTrue(block(walk).draws(colors.onSecondaryContainer))
    assertTrue(block(bloodTest).performScrollTo().draws(colors.outline))
    assertFalse(block(bloodTest).draws(colors.secondary))
    assertTrue(block(yoga).performScrollTo().draws(colors.primary))
    assertFalse(block(yoga).draws(colors.secondary))
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun entriesThatAreOverOrUnderWaySayIt() = assertEntriesSayWhereTheyStand(darkTheme = false)

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun entriesThatAreOverOrUnderWaySayItInDarkTheme() =
      assertEntriesSayWhereTheyStand(darkTheme = true)

  @Test
  fun aMoreBlockOfPastEntriesKeepsItsOwnLook() {
    val others = listOf(event("c", "Call", wednesday, 9, 10), event("d", "Lunch", wednesday, 9, 10))
    show(listOf(bloodTest) + others)
    // In Week, two of three entries at once go to "+n", which isn't read as past
    val more =
        compose.onNode(
            SemanticsMatcher("is a +n") {
              it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("planning_grid_more_") ==
                  true
            }
        )
    more.performScrollTo().assertContentDescriptionContains("2 more entries", substring = true)
    assertFalse(
        more
            .fetchSemanticsNode()
            .config[SemanticsProperties.ContentDescription]
            .single()
            .endsWith("Past")
    )
  }

  private fun assertThePillFits(view: PlanningView, fontScale: Float, is24Hour: Boolean) {
    shownNow.value = at(wednesday, 22, 58)
    val days = if (view == PlanningView.WEEK) week else week.drop(2).take(3)
    show(emptyList(), days, view, fontScale, is24Hour = is24Hour)
    pill.assertIsFullyVisible()
    // The pill ends where the days begin: it never covers the first one
    assertTrue(
        pill.getBoundsInRoot().right <=
            compose
                .onNodeWithTag(C.Tag.planningGridDay(days.first().toString()))
                .getBoundsInRoot()
                .left + 0.5.dp
    )
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun landscapeKeepsThePillWhole() {
    for (view in listOf(PlanningView.WEEK, PlanningView.THREE_DAYS)) {
      assertThePillFits(view, 1f, is24Hour = true)
    }
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun landscapeAtDoubleFontKeepsATwelveHourPillWhole() {
    for (view in listOf(PlanningView.WEEK, PlanningView.THREE_DAYS)) {
      assertThePillFits(view, 2f, is24Hour = false)
    }
  }
}

/** Tests of the current moment on the 3 days grid of [PlanningScreen], with its ViewModel. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = PHONE)
class PlanningScreenNowTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val zone = ZoneId.of("Europe/Zurich")
  private val date = LocalDate.of(2026, 10, 2)
  private val checkUp =
      PlanningItem(
          PlanningSource.Appointment("a"),
          PlanningTiming.Timed(
              date.atTime(9, 0).atZone(zone).toInstant(),
              date.atTime(11, 0).atZone(zone).toInstant(),
          ),
          "Oncology check-up",
      )

  @Test
  fun theEntryUnderWayReadsAsHappeningNowBesideTheLine() {
    val vm =
        PlanningViewModel(
            ownPlanning(FakePlanningRepository().apply { items.value = listOf(checkUp) }),
            Clock.fixed(date.atTime(10, 0).atZone(zone).toInstant(), zone),
            zone,
            SavedStateHandle(),
        )
    compose.setContent {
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
    compose.onNodeWithTag(C.Tag.planning_view_three_days).performClick()
    compose.onNodeWithTag(C.Tag.planning_grid_now).assertIsDisplayed()
    compose
        .onNodeWithTag(C.Tag.planningGridBlock(checkUp.key, date.toString()))
        .assertContentDescriptionContains("Happening now", substring = true)
  }
}
