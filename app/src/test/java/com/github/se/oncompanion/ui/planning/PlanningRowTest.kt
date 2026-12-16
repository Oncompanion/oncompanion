// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.planning

import android.content.Context
import android.provider.Settings
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.planning.PlanningItem
import com.github.se.oncompanion.model.planning.PlanningSource
import com.github.se.oncompanion.model.planning.PlanningTiming
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertIsWholeOnOneLine
import com.github.se.oncompanion.ui.assertOpensAsAButton
import com.github.se.oncompanion.ui.assertSameColor
import com.github.se.oncompanion.ui.assertTextStyle
import com.github.se.oncompanion.ui.colorAt
import com.github.se.oncompanion.ui.common.DoseActions
import com.github.se.oncompanion.ui.common.todayMedicationsOf
import com.github.se.oncompanion.ui.textLayout
import com.github.se.oncompanion.ui.theme.LakeColors
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import com.github.se.oncompanion.ui.theme.cardItem
import com.github.se.oncompanion.ui.theme.lakeColors
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of [PlanningRow]: its status, content, layout and colors. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlanningRowTest {
  @get:Rule val compose = createComposeRule()

  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val zone = ZoneId.of("Europe/Zurich")
  private val day = LocalDate.of(2026, 11, 17)

  private fun at(time: String) = day.atTime(LocalTime.parse(time)).atZone(zone).toInstant()

  /** "In 2 h · Cabinet Rive", with the no-break spaces of the app's string. */
  private fun status(state: String, detail: String) =
      context.getString(R.string.planning_status_detail, state, detail)

  private fun until(time: String) = context.getString(R.string.planning_until, time)

  /** "In 2 h" and "In 25 min", with the no-break space that keeps them on one line. */
  private fun inHours(hours: Int) =
      context.resources.getQuantityString(R.plurals.planning_in_hours, hours, hours)

  private fun inMinutes(minutes: Int) =
      context.resources.getQuantityString(R.plurals.planning_in_minutes, minutes, minutes)

  private val physio =
      PlanningItem(
          PlanningSource.Appointment("physio"),
          PlanningTiming.Timed(at("14:00"), at("15:00")),
          "Physiotherapy",
          "Cabinet Rive",
      )
  private val vitaminD =
      PlanningItem(
          PlanningSource.Medication("prescription", "vitamin-d"),
          PlanningTiming.DateOnly(day),
          "Vitamin D",
          frequency = "Once a day",
      )
  /** A frequency no count of doses a day can be read from. */
  private val methotrexate =
      PlanningItem(
          PlanningSource.Medication("prescription", "methotrexate"),
          PlanningTiming.DateOnly(day),
          "Methotrexate",
          frequency = "Mondays and Thursdays",
      )
  private val ondansetron =
      PlanningItem(
          PlanningSource.Medication("prescription", "ondansetron"),
          PlanningTiming.DateOnly(day),
          "Ondansetron",
          frequency = "3 times a day",
      )

  /** A long day: an appointment each hour, so the list scrolls, the last one at 18:00. */
  private val longDay =
      (8..18).map { hour ->
        physio.copy(
            source = PlanningSource.Appointment("a$hour"),
            timing = PlanningTiming.Timed(at("%02d:00".format(hour))),
        )
      }

  private var now by mutableStateOf(at("12:00"))
  private var dark by mutableStateOf(false)
  private var fontScale by mutableStateOf(1f)
  private lateinit var colors: ColorScheme
  private lateinit var typography: Typography
  private lateinit var lake: LakeColors
  private val opened = mutableListOf<PlanningItem>()
  private val ticked = mutableListOf<String>()
  private var canTick by mutableStateOf(true)
  private var today by mutableStateOf(day)
  private val corrected = mutableListOf<String>()

  /** The phone shows 24-hour times, so rows read "14:00"; put back what it was after the test. */
  private val resolver = context.contentResolver
  private val clock12or24 = Settings.System.getString(resolver, Settings.System.TIME_12_24)

  @Before
  fun use24HourTime() {
    Settings.System.putString(resolver, Settings.System.TIME_12_24, "24")
  }

  @After
  fun restoreTimeFormat() {
    Settings.System.putString(resolver, Settings.System.TIME_12_24, clock12or24)
  }

  /**
   * Shows [items] on [day] once; the tests then change the state above and look again. With [taken]
   * (today's ticks, by medication ID), today's medications get their doses, ticked while [canTick]
   * (the patient's own planning) on the day [today] says.
   */
  private fun render(items: List<PlanningItem>, taken: Map<String, Int>? = null) {
    compose.setContent {
      CompositionLocalProvider(
          LocalDensity provides Density(LocalDensity.current.density, fontScale)
      ) {
        OncompanionTheme(darkTheme = dark) {
          colors = MaterialTheme.colorScheme
          typography = MaterialTheme.typography
          lake = MaterialTheme.lakeColors
          PlanningContent(
              PlanningUiState(
                  day,
                  untimedItems = items.filter { it.timing is PlanningTiming.DateOnly },
                  scheduledItems = items.filter { it.timing is PlanningTiming.Timed },
                  isLoading = false,
                  today = today,
                  todayMedications =
                      if (taken == null) emptyList()
                      else todayMedicationsOf(items, today.atStartOfDay(), zone, taken),
              ),
              day,
              zone,
              PlanningActions(
                  {},
                  {},
                  {},
                  {},
                  {},
                  onAddAppointment = {},
                  onItemClick = { opened += it },
                  doseActions =
                      DoseActions({ ticked += it }, { corrected += it }).takeIf { canTick },
              ),
              now = now,
          )
        }
      }
    }
  }

  private fun row(item: PlanningItem) = compose.onNodeWithTag(C.Tag.planningItem(item.key))

  /** Pixels of the screen to dp, and back, for [colorAt]. */
  private fun toDp(px: Float) = (px / compose.density.density).dp

  private fun Dp.inPx() = value * compose.density.density

  /** The kind's icon, in the middle of its disc, so the card can be found inside the row. */
  private fun discIcon() =
      compose
          .onNodeWithContentDescription(
              context.getString(R.string.planning_type_appointment),
              useUnmergedTree = true,
          )
          .fetchSemanticsNode()
          .boundsInRoot

  /** A medication's time on the day shown when it is today. */
  private val todayLabel = context.getString(R.string.planning_today)

  private fun dose(item: PlanningItem) = compose.onNodeWithTag(C.Tag.overviewDoseButton(item.key))

  private val threeTimesADay =
      context.resources.getQuantityString(R.plurals.overview_frequency_times, 3, 3)

  @Test
  fun eachRow_isAButtonThatSaysOpen_andOpensItsEntry() {
    render(listOf(vitaminD, physio))

    for (item in listOf(vitaminD, physio)) {
      row(item).assertOpensAsAButton().performSemanticsAction(SemanticsActions.OnClick)
    }

    assertEquals(listOf(vitaminD, physio), opened)
  }

  @Test
  fun today_aMedicationShowsItsDoses_itsButtonTicks_andTheRowStillOpensIt() {
    // Today, a medication the patient ticks has the Overview's line and dose button
    render(listOf(ondansetron, vitaminD), taken = mapOf("ondansetron" to 1))
    row(ondansetron)
        .assertTextEquals(
            todayLabel,
            "Ondansetron",
            threeTimesADay,
            context.getString(R.string.overview_doses_taken, 1, 3),
        )
    // Once a day: no count; the button says what it does, since the row opens the page
    row(vitaminD)
        .assertTextEquals(
            todayLabel,
            "Vitamin D",
            context.getString(R.string.overview_frequency_once),
        )
    dose(vitaminD)
        .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.ContentDescription))
        .performClick()
    dose(ondansetron).performClick()
    row(ondansetron).performClick()

    assertEquals(listOf("vitamin-d", "ondansetron"), ticked)
    assertEquals(listOf(ondansetron), opened)
    assertTrue(corrected.isEmpty())
  }

  @Test
  fun today_onceEveryDoseIsTaken_theButtonOpensTheSheet() {
    // Every dose taken: "All taken", and the check opens the sheet to correct them
    render(listOf(ondansetron), taken = mapOf("ondansetron" to 3))
    row(ondansetron)
        .assertTextEquals(
            todayLabel,
            "Ondansetron",
            threeTimesADay,
            context.getString(R.string.overview_doses_all_taken),
        )
    dose(ondansetron).performClick()
    assertEquals(listOf("ondansetron"), corrected)
    assertTrue(ticked.isEmpty())
  }

  @Test
  fun today_aLongPressOnTheButton_opensTheSheet_toUndoAMistakenTick() {
    // 1 of 3 ticked by mistake: a long press opens the sheet without ticking another dose
    render(listOf(ondansetron, vitaminD), taken = mapOf("ondansetron" to 1))
    dose(ondansetron)
        .assert(
            SemanticsMatcher("its long press says it corrects the doses") {
              it.config.getOrNull(SemanticsActions.OnLongClick)?.label ==
                  context.getString(R.string.overview_doses_correct, "Ondansetron")
            }
        )
        .performTouchInput { longClick() }
    assertEquals(listOf("ondansetron"), corrected)
    assertTrue(ticked.isEmpty())
    // Once a day, a tap already unticks it: no long press
    dose(vitaminD).assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnLongClick))
  }

  @Test
  fun withoutDosesToTick_aMedicationKeepsItsRecordedFrequency() {
    // Nothing to tick, so the recorded frequency and the chevron as on any other day: a frequency
    // without a count, a caregiver's planning, or a day that isn't today
    render(listOf(ondansetron, methotrexate), taken = mapOf("ondansetron" to 1))
    row(methotrexate)
        .assertTextEquals(
            todayLabel,
            "Methotrexate",
            context.getString(R.string.planning_frequency, "Mondays and Thursdays"),
        )
    dose(methotrexate).assertDoesNotExist()
    for ((patient, shownToday) in listOf(false to day, true to day.plusDays(1))) {
      canTick = patient
      today = shownToday
      compose.waitForIdle()
      row(ondansetron)
          .assertTextEquals(
              *listOfNotNull(
                      todayLabel.takeIf { shownToday == day },
                      "Ondansetron",
                      context.getString(R.string.planning_frequency, "3 times a day"),
                  )
                  .toTypedArray()
          )
      dose(ondansetron).assertDoesNotExist()
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun anAppointmentsRow_saysWhereItStands_andMovesOnWithTheClock() {
    // Held sideways, where "state · detail" fits on one line
    render(listOf(physio))
    // The time, then the state the row shows (none once over) and its detail
    val cases =
        listOf(
            Triple("12:00", inHours(2), "Cabinet Rive"),
            Triple("13:35", inMinutes(25), "Cabinet Rive"),
            Triple("14:20", "Happening now", until("15:00")),
            Triple("15:00", null, "Cabinet Rive"),
        )
    for ((time, state, detail) in cases) {
      now = at(time)
      compose.waitForIdle()
      val expected = state?.let { status(it, detail) } ?: detail
      row(physio).assertTextEquals("14:00", "Physiotherapy", expected)
      val over = state == null
      // Muted once over: the title and the disc gray; the time teal until then
      compose
          .onNodeWithText("Physiotherapy", useUnmergedTree = true)
          .assertTextStyle(
              typography.cardItem,
              if (over) colors.onSurfaceVariant else colors.onSurface,
          )
      compose
          .onNodeWithText("14:00", useUnmergedTree = true)
          .assertTextStyle(
              typography.labelLarge,
              if (over) colors.onSurfaceVariant else lake.primaryText,
          )
      val icon = discIcon()
      assertSameColor(
          "$time disc",
          if (over) colors.surfaceContainerHigh else colors.tertiaryContainer,
          compose.onRoot().colorAt(toDp(icon.center.x - 13.dp.inPx()), toDp(icon.center.y)),
      )
      // Only the state is teal and semibold, wherever it is in the line
      val line = compose.onNodeWithText(expected, useUnmergedTree = true)
      val text = line.textLayout().layoutInput.text
      assertEquals(listOfNotNull(state), text.spanStyles.map { text.substring(it.start, it.end) })
      for (span in text.spanStyles) {
        assertSameColor("$time state", lake.primaryText, span.item.color)
        assertEquals(FontWeight.SemiBold, span.item.fontWeight)
      }
    }
    // The live dot of Happening now, before the state on its first line
    now = at("14:20")
    compose.waitForIdle()
    val line =
        compose.onNodeWithText(status("Happening now", until("15:00")), useUnmergedTree = true)
    val bounds = line.fetchSemanticsNode().boundsInRoot
    val firstLine = line.textLayout().let { (it.getLineTop(0) + it.getLineBottom(0)) / 2 }
    assertSameColor(
        "live dot",
        lake.primaryText,
        compose.onRoot().colorAt(toDp(bounds.left + 4.dp.inPx()), toDp(bounds.top + firstLine)),
    )
    row(physio).assertHasClickAction().performClick()
    assertEquals(listOf(physio), opened)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun anEventOverSeveralDays_saysWhichDayItEnds() {
    // From yesterday to tomorrow: the row says which day it ends, not just the time
    val retreat =
        PlanningItem(
            PlanningSource.Event("retreat"),
            PlanningTiming.Timed(at("09:00").minusSeconds(86_400), at("10:00").plusSeconds(86_400)),
            "Retreat",
            "Leysin",
        )
    // A week or more away, its date: "Wed" alone would read as this week's
    val conference =
        retreat.copy(
            source = PlanningSource.Event("conference"),
            timing = PlanningTiming.Timed(at("08:00"), at("10:00").plusSeconds(8 * 86_400L)),
            title = "Conference",
        )
    render(listOf(retreat, conference))
    val wednesday = context.getString(R.string.planning_day_time, "Wed", "10:00")
    row(retreat).assertTextEquals("09:00", "Retreat", status("Happening now", until(wednesday)))
    val date = context.getString(R.string.planning_day_time, "Nov\u00A025", "10:00")
    row(conference).assertTextEquals("08:00", "Conference", status("Happening now", until(date)))
  }

  @Test
  fun onAnotherDay_anAppointmentShowsItsDetailOnly_andAMedicationItsFrequency() {
    now = at("12:00").minusSeconds(86_400)
    render(listOf(ondansetron, physio))
    // The time is read with the card, as one row: a screen reader says "14:00, Physiotherapy…"
    row(physio).assertTextEquals("14:00", "Physiotherapy", "Cabinet Rive")
    row(ondansetron).assertTextEquals("Today", "Ondansetron", "Frequency: 3 times a day")
    compose
        .onNodeWithText("Physiotherapy", useUnmergedTree = true)
        .assertTextStyle(typography.cardItem, colors.onSurface)
    row(physio).assertHasClickAction().performClick()
    assertEquals(listOf(physio), opened)
  }

  @Test
  @Config(qualifiers = PHONE)
  fun onAPhone_theStateAndItsDetailTakeALineEach_withoutAHangingDot() {
    // At 390 dp, "Happening now · until 15:00" doesn't fit beside the time column
    now = at("14:20")
    // Decided before drawing: the very first frame already has a line each, never the one line
    // with the "·" left hanging then corrected a frame later
    compose.mainClock.autoAdvance = false
    render(listOf(physio))
    compose.onNodeWithText("Happening now", useUnmergedTree = true).assertExists()
    compose.mainClock.autoAdvance = true
    row(physio).assertTextEquals("14:00", "Physiotherapy", "Happening now", until("15:00"))
    // Two lines, no "·": the first leaves room for the live dot, the second starts at the edge
    val first = compose.onNodeWithText("Happening now", useUnmergedTree = true).fetchSemanticsNode()
    val second = compose.onNodeWithText(until("15:00"), useUnmergedTree = true).fetchSemanticsNode()
    val firstText = compose.onNodeWithText("Happening now", useUnmergedTree = true).textLayout()
    assertEquals(1, firstText.lineCount)
    assertTrue(second.boundsInRoot.top >= first.boundsInRoot.bottom)
    assertEquals(first.boundsInRoot.left, second.boundsInRoot.left)
    assertTrue(firstText.getHorizontalPosition(0, true) > 0f)
  }

  @Test
  fun atALargeFont_theTimeGoesAboveTheCard() {
    render(listOf(physio))
    for ((scale, above) in listOf(1f to false, 2f to true)) {
      fontScale = scale
      compose.waitForIdle()
      val time = compose.onNodeWithText("14:00", useUnmergedTree = true).fetchSemanticsNode()
      val icon = discIcon()
      assertEquals("at ${scale}x", above, time.boundsInRoot.bottom <= icon.top)
      if (!above) assertTrue(time.boundsInRoot.right <= icon.left)
    }
  }

  @Test
  fun inLightAndDark_theCardAndTheKindsDiscUseTheThemesColors() {
    render(listOf(physio))
    for (isDark in listOf(false, true)) {
      dark = isDark
      compose.waitForIdle()
      val theme = if (isDark) "dark" else "light"
      // Level with the disc's center: inside the 36 dp disc beside its 18 dp icon, then on the
      // card just before the disc
      val icon = discIcon()
      val density = row(physio).fetchSemanticsNode().layoutInfo.density.density
      val y = (icon.center.y / density).dp
      val x = (icon.center.x / density).dp
      val root = compose.onRoot()
      assertSameColor("$theme disc", colors.tertiaryContainer, root.colorAt(x - 13.dp, y))
      assertSameColor("$theme card", lake.stone.card, root.colorAt(x - 22.dp, y))
    }
  }

  @Test
  fun onA12HourClock_theCardsStillLineUp() {
    // "12:30 PM" is wider than "9:00 AM": both cards start after the widest
    Settings.System.putString(resolver, Settings.System.TIME_12_24, "12")
    val morning =
        physio.copy(
            source = PlanningSource.Appointment("morning"),
            timing = PlanningTiming.Timed(at("09:00")),
        )
    val noon =
        physio.copy(
            source = PlanningSource.Appointment("noon"),
            timing = PlanningTiming.Timed(at("12:30")),
        )
    render(listOf(morning, noon))
    val lefts =
        compose
            .onAllNodesWithContentDescription(
                context.getString(R.string.planning_type_appointment),
                useUnmergedTree = true,
            )
            .fetchSemanticsNodes()
            .map { it.boundsInRoot.left }
    assertEquals(2, lefts.size)
    assertEquals(lefts[0], lefts[1])
    // The wider time still fits its column, on one line
    compose.onNodeWithText("12:30 PM", useUnmergedTree = true).assertIsWholeOnOneLine()
  }

  /** The last row of a long day, scrolled into view, is fully visible and clear of Add. */
  private fun assertTheLastRowScrollsClearOfAdd() {
    fontScale = 2f
    render(longDay)
    val last = longDay.last()
    compose
        .onNodeWithTag(C.Tag.planning_list)
        .performScrollToNode(hasTestTag(C.Tag.planningItem(last.key)))
        // Then to the very end, as far as the list lets the user scroll
        .performTouchInput { repeat(3) { swipeUp() } }
    compose.waitForIdle()
    row(last).assertIsFullyVisible()
    val add = compose.onNodeWithTag(C.Tag.planning_add).fetchSemanticsNode().boundsInRoot
    assertFalse(row(last).fetchSemanticsNode().boundsInRoot.overlaps(add))
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun at200Percent_theLastRowsChevronScrollsClearOfAdd() = assertTheLastRowScrollsClearOfAdd()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun heldSideways_at200Percent_theLastRowsChevronScrollsClearOfAdd() =
      assertTheLastRowScrollsClearOfAdd()

  /** A day of medications only, each taken 3 times a day, so the last row has a dose button. */
  private val medicationsOnly =
      (1..6).map { n ->
        ondansetron.copy(
            source = PlanningSource.Medication("prescription", "medication-$n"),
            title = "Medication $n",
        )
      }

  /**
   * At each font scale in [scales], the last medication's dose button, scrolled to the end of the
   * list, is fully visible, clear of Add, and ticks; its row still says "1 of 3".
   */
  private fun assertTheLastDoseButtonScrollsClearOfAdd(vararg scales: Float) {
    val last = medicationsOnly.last()
    render(medicationsOnly, taken = (1..6).associate { "medication-$it" to 1 })
    for (scale in scales) {
      fontScale = scale
      compose
          .onNodeWithTag(C.Tag.planning_list)
          .performScrollToNode(hasTestTag(C.Tag.planningItem(last.key)))
          // Then to the very end, as far as the list lets the user scroll
          .performTouchInput { repeat(3) { swipeUp() } }
      compose.waitForIdle()
      dose(last).assertIsFullyVisible()
      val add = compose.onNodeWithTag(C.Tag.planning_add).fetchSemanticsNode().boundsInRoot
      assertFalse("At $scale×", dose(last).fetchSemanticsNode().boundsInRoot.overlaps(add))
      row(last).assert(hasText(context.getString(R.string.overview_doses_taken, 1, 3)))
      dose(last).performClick()
    }
    assertEquals(scales.map { "medication-6" }, ticked)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = PHONE)
  fun at200Percent_theLastDoseButtonScrollsClearOfAdd() =
      assertTheLastDoseButtonScrollsClearOfAdd(2f)

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun heldSideways_at100And200Percent_theLastDoseButtonScrollsClearOfAdd() =
      assertTheLastDoseButtonScrollsClearOfAdd(1f, 2f)
}
