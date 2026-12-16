// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.symptom.SummaryPeriod
import com.github.se.oncompanion.domain.symptom.summaryOf
import com.github.se.oncompanion.model.appointment.Appointment
import com.github.se.oncompanion.model.appointment.AppointmentType
import com.github.se.oncompanion.model.appointment.FakeAppointmentRepository
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.FakeCareCircleRepository
import com.github.se.oncompanion.model.symptom.FakeSymptomRepository
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.model.user.FakeUserProfileRepository
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.model.user.UserProfile
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.PHONE
import com.github.se.oncompanion.ui.SMALL_LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertIsWholeOnOneLine
import com.github.se.oncompanion.ui.assertNoTextIsClipped
import com.github.se.oncompanion.ui.assertNoWordIsCut
import com.github.se.oncompanion.ui.assertTextIsNotClipped
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.symptom.pdf.AndroidSummaryPdfMaker
import com.github.se.oncompanion.ui.symptom.pdf.FakeSummaryPdfMaker
import com.github.se.oncompanion.ui.symptom.pdf.SummaryPdfMakerProvider
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of [SymptomSummaryScreen] and its content. */
@RunWith(AndroidJUnit4::class)
class SymptomSummaryScreenTest {

  // An activity, so the rotation test can recreate it
  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  private val zurich = ZoneId.of("Europe/Zurich")

  // The screen makes its PDF with the provider's maker: a fake, so no file is written
  private val maker = FakeSummaryPdfMaker()
  private val originalMaker = runCatching { SummaryPdfMakerProvider.maker }.getOrNull()

  @Before
  fun useAFakeMaker() {
    SummaryPdfMakerProvider.maker = maker
  }

  @After
  fun putTheOriginalMakerBack() {
    SummaryPdfMakerProvider.maker =
        originalMaker ?: AndroidSummaryPdfMaker(composeTestRule.activity.applicationContext)
  }

  /** Saturday 7 November 2026, 09:00 in Zurich. */
  private val now = Instant.parse("2026-11-07T08:00:00Z")
  private val today = LocalDate.of(2026, 11, 7)

  private val blood =
      Appointment(
          id = "blood",
          title = "Blood test",
          scheduledAt = Instant.parse("2026-10-12T08:00:00Z"),
          type = AppointmentType.OTHER,
      )
  private val checkUp =
      Appointment(
          id = "check-up",
          title = "Oncology check-up",
          scheduledAt = Instant.parse("2026-11-07T08:30:00Z"),
          type = AppointmentType.CONSULTATION,
          location = "HUG",
      )

  private val tired =
      SymptomEntry(
          id = "tired",
          types = listOf(SymptomType.FATIGUE),
          strengths = mapOf(SymptomType.FATIGUE to 8),
          notes = "Tired after the infusion",
          occurredAt = Instant.parse("2026-11-03T08:00:00Z"),
      )
  private val nausea =
      SymptomEntry(
          id = "nausea",
          types = listOf(SymptomType.NAUSEA),
          strengths = mapOf(SymptomType.NAUSEA to 2),
          occurredAt = Instant.parse("2026-11-05T08:00:00Z"),
          addedBy = "sam",
          addedByName = "Sam",
      )
  private val evening =
      SymptomEntry(
          id = "evening",
          types = listOf(SymptomType.FATIGUE),
          occurredAt = Instant.parse("2026-11-05T18:00:00Z"),
      )
  private val pain =
      SymptomEntry(
          id = "pain",
          types = listOf(SymptomType.PAIN),
          occurredAt = Instant.parse("2026-11-04T08:00:00Z"),
      )
  /** Moderate nausea the day before [nausea]'s mild one. */
  private val moderate =
      SymptomEntry(
          id = "moderate",
          types = listOf(SymptomType.NAUSEA),
          strengths = mapOf(SymptomType.NAUSEA to 5),
          occurredAt = Instant.parse("2026-11-04T09:00:00Z"),
      )

  /** What the ViewModel shows for [symptoms] over [period], seen on Saturday 7 November. */
  private fun shown(
      symptoms: List<SymptomEntry> = listOf(tired, nausea, evening),
      appointments: List<Appointment> = listOf(blood, checkUp),
      appointmentId: String? = "check-up",
      period: SummaryPeriod = SummaryPeriod.SinceLastAppointment,
      loggedBy: List<String> = listOf("Alex", "Sam"),
  ): SymptomSummaryUiState.Shown {
    val summary = summaryOf(symptoms, appointments, appointmentId, period, now, zurich)
    return SymptomSummaryUiState.Shown(
        summary = summary,
        days =
            summary.entries
                .groupBy { it.occurredAt.atZone(zurich).toLocalDate() }
                .map { (date, entries) ->
                  JournalDay(
                      date,
                      entries.map { JournalEntry(it, it.occurredAt.atZone(zurich).toLocalTime()) },
                  )
                },
        today = today,
        appointment =
            summary.appointment?.let {
              SummaryAppointment(
                  it.title,
                  LocalDateTime.ofInstant(it.scheduledAt, zurich),
                  it.location,
              )
            },
        loggedBy = loggedBy,
    )
  }

  private val chosen = mutableListOf<SummaryPeriod>()
  private val chosenDates = mutableListOf<Pair<LocalDate, LocalDate>>()

  private fun setContent(
      state: SymptomSummaryUiState,
      onBack: () -> Unit = {},
      onRetry: () -> Unit = {},
  ) {
    composeTestRule.setContent {
      SymptomSummaryContent(
          uiState = state,
          onBack = onBack,
          onRetry = onRetry,
          onChoose = { chosen += it },
          onChooseDates = { start, end -> chosenDates += start to end },
      )
    }
  }

  /**
   * Shows [state] by setting the activity's content, which a test can do again: after a rotation,
   * or for each of its cases.
   */
  private fun showOnActivity(state: SymptomSummaryUiState) = composeTestRule.runOnUiThread {
    composeTestRule.activity.setContent {
      SymptomSummaryContent(
          uiState = state,
          onBack = {},
          onRetry = {},
          onChoose = { chosen += it },
          onChooseDates = { start, end -> chosenDates += start to end },
      )
    }
  }

  /** Scrolls the summary to the node tagged [tag], then returns it. */
  private fun scrollTo(tag: String) =
      composeTestRule
          .onNodeWithTag(C.Tag.symptom_summary_list)
          .performScrollToNode(hasTestTag(tag))
          .let { composeTestRule.onNodeWithTag(tag) }

  /** Checks that this node, or one inside it, shows [text]. */
  private fun SemanticsNodeInteraction.assertContains(text: String) =
      assert(hasText(text) or hasAnyDescendant(hasText(text)))

  /** Where the node showing exactly [text] is drawn, inside the chart's cleared semantics too. */
  private fun boundsOfText(text: String) =
      composeTestRule.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot()

  /** Where the bar (or dot) of [date] is drawn. */
  private fun boundsOfBar(date: String) =
      composeTestRule
          .onNodeWithTag(C.Tag.symptomSummaryBar(date), useUnmergedTree = true)
          .getUnclippedBoundsInRoot()

  private fun openSheet() {
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_period).performClick()
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_sheet).assertIsDisplayed()
  }

  // ----- States -----

  @Test
  fun loading_showsOnlyTheProgress() {
    setContent(SymptomSummaryUiState.Loading)

    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_loading).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_list).assertDoesNotExist()
  }

  @Test
  fun error_offersARetry_whichCallsBack() {
    var retries = 0
    setContent(SymptomSummaryUiState.Error, onRetry = { retries++ })

    composeTestRule.onNodeWithText("Couldn't load your symptoms summary").assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_retry).performClick()

    assertEquals(1, retries)
  }

  @Test
  fun emptyPeriod_namesItsDays_andOffersToChangeThePeriod() {
    val cases =
        listOf(
            SummaryPeriod.Dates(LocalDate.of(2026, 10, 29), LocalDate.of(2026, 10, 30)) to
                "from 29 to 30 Oct",
            SummaryPeriod.Dates(LocalDate.of(2026, 10, 29), LocalDate.of(2026, 10, 29)) to
                "on 29 Oct",
            // Across New Year, each day says its year
            SummaryPeriod.Dates(LocalDate.of(2025, 12, 20), LocalDate.of(2026, 1, 5)) to
                "from 20 Dec 2025 to 5 Jan 2026",
        )
    var state by mutableStateOf(shown(period = cases.first().first))
    composeTestRule.setContent {
      SymptomSummaryContent(
          uiState = state,
          onBack = {},
          onRetry = {},
          onChoose = {},
          onChooseDates = { _, _ -> },
      )
    }

    for ((period, days) in cases) {
      composeTestRule.runOnIdle { state = shown(period = period) }

      composeTestRule.onNodeWithText("No symptoms logged in this period").assertIsDisplayed()
      composeTestRule
          .onNodeWithText(
              "You didn't log anything $days. Choose another period to see your symptoms."
          )
          .assertIsDisplayed()
      composeTestRule.onNodeWithTag(C.Tag.symptom_summary_headline).assertDoesNotExist()
      composeTestRule.onNodeWithTag(C.Tag.symptom_summary_chart).assertDoesNotExist()
    }
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_change_period).performClick()
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_sheet).assertIsDisplayed()
  }

  @Test
  fun filled_showsTheAppointmentThePeriodAndTheHeadline() {
    setContent(shown())

    composeTestRule.onNodeWithText("Oncology check-up").assertIsDisplayed()
    composeTestRule.onNodeWithText("Today · 9:30 AM · HUG").assertIsDisplayed()
    composeTestRule.onNodeWithText("Period · since your last appointment").assertIsDisplayed()
    composeTestRule.onNodeWithText("12 Oct – 7 Nov").assertIsDisplayed()
    composeTestRule
        .onNodeWithTag(C.Tag.symptom_summary_headline)
        .assertContains("3 entries · 2 symptoms")
  }

  @Test
  fun fromTheJournal_noAppointmentIsShown() {
    setContent(shown(appointmentId = null))
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_appointment).assertDoesNotExist()
  }

  @Test
  fun anAppointmentWithoutAPlace_showsItsDayAndTime() {
    setContent(shown(appointments = listOf(blood, checkUp.copy(location = null))))

    composeTestRule.onNodeWithText("Today · 9:30 AM").assertIsDisplayed()
  }

  @Test
  fun entries_showTheirTimeStrengthNotesAndWhoAddedThem_andOpenNothing() {
    setContent(shown())

    scrollTo(C.Tag.symptomSummaryEntry("tired"))
        .assertContains("9:00 AM")
        .assertContains("Severe fatigue · Tired after the infusion")
        .assertHasNoClickAction()
    scrollTo(C.Tag.symptomSummaryEntry("nausea"))
        .assertContains("Mild nausea")
        .assertContains("Added by Sam")
    scrollTo(C.Tag.symptomSummaryEntry("evening")).assertContains("7:00 PM")
    scrollTo(C.Tag.symptomSummaryDay("2026-11-03")).assertIsDisplayed()
  }

  @Test
  fun eachDay_isCalledTodayYesterdayOrByItsDate() {
    // Before the appointment at 09:30 this morning, so in the period
    val thisMorning = tired.copy(id = "morning", occurredAt = Instant.parse("2026-11-07T07:00:00Z"))
    val lastNight = evening.copy(id = "night", occurredAt = Instant.parse("2026-11-06T20:00:00Z"))
    setContent(shown(symptoms = listOf(thisMorning, lastNight, tired)))

    val cases =
        listOf("2026-11-07" to "Today", "2026-11-06" to "Yesterday", "2026-11-03" to "Nov 3, 2026")
    for ((date, label) in cases) {
      scrollTo(C.Tag.symptomSummaryDay(date)).assertTextEquals(label)
    }
  }

  @Test
  fun theEntriesOfADay_touch_toFormOneCard() {
    setContent(shown())

    val first = scrollTo(C.Tag.symptomSummaryEntry("nausea")).fetchSemanticsNode().boundsInRoot
    val second = scrollTo(C.Tag.symptomSummaryEntry("evening")).fetchSemanticsNode().boundsInRoot

    assertEquals(first.bottom, second.top, 0.5f)
  }

  /** Entries with the time and the title each shows; 12:30 PM is the widest time. */
  private val entriesTimesAndTitles =
      listOf(
          Triple(tired, "9:00 AM", "Fatigue"),
          Triple(
              pain.copy(id = "lunch", occurredAt = Instant.parse("2026-11-04T11:30:00Z")),
              "12:30 PM",
              "Pain",
          ),
          Triple(nausea, "9:00 AM", "Nausea"),
          Triple(evening, "7:00 PM", "Fatigue"),
      )

  /**
   * Where each title of [entriesTimesAndTitles] starts, once [scroll] has brought its entry on
   * screen. Checks on the way that the entry's time is whole on one line.
   */
  private fun titleStarts(scroll: (String) -> SemanticsNodeInteraction) =
      entriesTimesAndTitles.map { (entry, time, title) ->
        val tag = C.Tag.symptomSummaryEntry(entry.id)
        fun textIn(text: String) =
            composeTestRule.onNode(
                hasText(text) and hasAnyAncestor(hasTestTag(tag)),
                useUnmergedTree = true,
            )
        scroll(tag)
        textIn(time).assertIsWholeOnOneLine()
        textIn(title).getUnclippedBoundsInRoot().left
      }

  /**
   * At each font size, the titles of the summary's entries, then of the doctor's view, start in the
   * same place whatever the time before them, and each time is whole on one line. [sideways]: the
   * button to the doctor's view scrolls with the summary, rather than staying pinned below it.
   */
  private fun assertEntryTitlesLineUp(fontScales: List<Float>, sideways: Boolean = false) {
    for (fontScale in fontScales) {
      showThemed(shown(symptoms = entriesTimesAndTitles.map { it.first }), fontScale)
      val summary = titleStarts(::scrollTo)
      assertEquals(List(summary.size) { summary.first() }, summary)
      if (sideways) scrollTo(C.Tag.symptom_summary_show_doctor)
      openDoctorView()
      val doctor = titleStarts(::scrollDoctorTo)
      assertEquals(List(doctor.size) { doctor.first() }, doctor)
      composeTestRule.onNodeWithTag(C.Tag.symptom_summary_doctor_close).performClick()
    }
  }

  // Native graphics measure the times as a phone does; Robolectric's default doesn't
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun entries_lineUpTheirTitles_whateverTheirTime() = assertEntryTitlesLineUp(listOf(1f, 2f))

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun entries_lineUpTheirTitles_inLandscape() = assertEntryTitlesLineUp(listOf(1f), sideways = true)

  @Test
  fun anOlderEntry_showsItsSingleSeverity() {
    setContent(shown(symptoms = listOf(evening.copy(intensity = 5, notes = "  "))))

    scrollTo(C.Tag.symptomSummaryEntry("evening")).assertContains("Moderate")
  }

  // ----- The period -----

  @Test
  fun eachSymptom_showsItsDaysStrengthsAndCount() {
    setContent(shown())

    scrollTo(C.Tag.symptomSummarySymptom("FATIGUE"))
        .assertContains("Fatigue")
        .assertContains("3 and 5 Nov")
        .assertContains("Highest: Severe · Latest: Severe")
    composeTestRule.onNodeWithContentDescription("Logged 2 times").assertIsDisplayed()
    scrollTo(C.Tag.symptomSummarySymptom("NAUSEA"))
        .assertContains("5 Nov")
        .assertContains("Highest: Mild · Latest: Mild")
  }

  @Test
  fun anOtherSymptom_isShownByItsName() {
    val hiccups = evening.copy(types = listOf(SymptomType.OTHER), otherName = "Hiccups")
    val cramps = hiccups.copy(id = "cramps", otherName = "Cramps")
    setContent(shown(symptoms = listOf(hiccups, cramps)))

    // Each named on its own row, not counted together
    scrollTo(C.Tag.symptomSummarySymptom("OTHER_Hiccups"))
        .assertContains("Hiccups")
        .assertContains("1×")
    scrollTo(C.Tag.symptomSummarySymptom("OTHER_Cramps")).assertContains("Cramps")
  }

  @Test
  fun aSymptomLoggedOverSeveralDays_withoutAStrength_saysSo() {
    val noStrength =
        (0L..2L).map {
          evening.copy(id = "e$it", occurredAt = evening.occurredAt.minusSeconds(86_400L * 3 * it))
        }
    setContent(shown(symptoms = noStrength))

    scrollTo(C.Tag.symptomSummarySymptom("FATIGUE"))
        .assertContains("30 Oct to 5 Nov")
        .assertContains("No intensity given")
  }

  @Test
  fun chart_drawsTheDaysWithEntries_andSaysThemToScreenReaders() {
    val withoutStrength =
        evening.copy(id = "late", occurredAt = Instant.parse("2026-11-06T18:00:00Z"))
    setContent(shown(symptoms = listOf(tired, nausea, withoutStrength)))

    scrollTo(C.Tag.symptom_summary_chart)
    for (day in listOf("2026-11-03", "2026-11-05", "2026-11-06")) {
      composeTestRule
          .onNodeWithTag(C.Tag.symptomSummaryBar(day), useUnmergedTree = true)
          .assertExists()
    }
    composeTestRule
        .onNodeWithTag(C.Tag.symptomSummaryBar("2026-11-04"), useUnmergedTree = true)
        .assertDoesNotExist()
    composeTestRule
        .onNode(
            hasContentDescription(
                "3 November: Severe. 5 November: Mild. " +
                    "6 November: logged without an intensity. Nothing logged on the other days."
            )
        )
        .assertExists()
    composeTestRule.onNodeWithText("Today", useUnmergedTree = true).assertExists()
  }

  @Test
  fun symptoms_mostLoggedFirst_showTheirHighestAndLatestStrengthAndCount() {
    val milder =
        tired.copy(
            id = "milder",
            strengths = mapOf(SymptomType.FATIGUE to 2),
            occurredAt = Instant.parse("2026-11-06T08:00:00Z"),
        )
    setContent(shown(symptoms = listOf(tired, milder, nausea)))

    val fatigue =
        scrollTo(C.Tag.symptomSummarySymptom("FATIGUE"))
            .assertContains("Highest: Severe · Latest: Mild")
            .assertContains("2×")
    val nausea = scrollTo(C.Tag.symptomSummarySymptom("NAUSEA")).assertContains("1×")
    assertTrue(fatigue.getUnclippedBoundsInRoot().top < nausea.getUnclippedBoundsInRoot().top)
  }

  @Test
  fun chart_whenEveryDayHasEntries_doesNotSayTheOtherDays() {
    val friday = tired.copy(id = "friday", occurredAt = Instant.parse("2026-11-06T08:00:00Z"))
    val saturday = tired.copy(id = "saturday", occurredAt = Instant.parse("2026-11-07T07:00:00Z"))
    setContent(
        shown(
            symptoms = listOf(friday, saturday),
            period = SummaryPeriod.Dates(LocalDate.of(2026, 11, 6), today),
        )
    )

    scrollTo(C.Tag.symptom_summary_chart)
    composeTestRule
        .onNode(hasContentDescription("6 November: Severe. 7 November: Severe"))
        .assertExists()
  }

  @Test
  fun bars_areAsHighAsTheStrongestStrengthOfTheirDay() {
    // 3 November: 8. 5 November: 2, and an entry without a strength
    setContent(shown())

    scrollTo(C.Tag.symptom_summary_chart)
    assertEquals(4f, boundsOfBar("2026-11-03").height / boundsOfBar("2026-11-05").height, 0.1f)
  }

  @Test
  fun bars_thinOutOverALongPeriod_withAGapBetweenDays() {
    val nextDay = tired.copy(id = "next", occurredAt = Instant.parse("2026-11-04T08:00:00Z"))
    val symptoms = listOf(tired, nextDay)
    var state by mutableStateOf(shown(symptoms, period = SummaryPeriod.LastSevenDays))
    composeTestRule.setContent {
      SymptomSummaryContent(
          uiState = state,
          onBack = {},
          onRetry = {},
          onChoose = {},
          onChooseDates = { _, _ -> },
      )
    }
    scrollTo(C.Tag.symptom_summary_chart)
    val week = boundsOfBar("2026-11-03").width

    // Cut to its last 90 days
    composeTestRule.runOnIdle {
      state =
          shown(
              symptoms,
              period = SummaryPeriod.Dates(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 11, 6)),
          )
    }
    scrollTo(C.Tag.symptom_summary_chart)
    assertTrue(boundsOfBar("2026-11-03").width < week)
    // Even a day's narrow slot leaves room between two days' bars
    assertTrue(boundsOfBar("2026-11-03").right < boundsOfBar("2026-11-04").left)
  }

  @Test
  fun dayLabels_markTheFirstDayAndEachWeek_andTheLastOnce() {
    // 12 October to today; then 31 October to 7 November, whose last day is also a week after
    // the first
    val cases =
        listOf(
            shown() to listOf("12 Oct", "19 Oct", "Today"),
            shown(period = SummaryPeriod.Dates(LocalDate.of(2026, 10, 31), today)) to
                listOf("31 Oct", "Today"),
        )
    var state by mutableStateOf(cases.first().first)
    composeTestRule.setContent {
      SymptomSummaryContent(
          uiState = state,
          onBack = {},
          onRetry = {},
          onChoose = {},
          onChooseDates = { _, _ -> },
      )
    }

    for ((shown, labels) in cases) {
      composeTestRule.runOnIdle { state = shown }
      scrollTo(C.Tag.symptom_summary_chart)
      for (label in labels) {
        composeTestRule.onNodeWithText(label, useUnmergedTree = true).assertExists()
      }
    }
    composeTestRule.onNodeWithText("7 Nov", useUnmergedTree = true).assertDoesNotExist()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun largeText_spreadsTheChartsBands_ratherThanOverlapTheirLabels() {
    val days = shown().summary.days
    composeTestRule.setContent {
      val density = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
        SummaryChart(days, today)
      }
    }

    // From the top: the hint, then each band's label
    val labels = listOf("Highest intensity you logged each day", "Severe", "Moderate", "Mild")
    labels.map(::boundsOfText).zipWithNext().forEachIndexed { index, (above, below) ->
      assertTrue(labels[index + 1], above.bottom <= below.top + 0.5.dp)
    }
  }

  @Test
  fun aLongPeriodOnANarrowChart_keepsConsecutiveDotsApart() {
    // 3 and 4 November, both logged without an intensity, among the last 90 days
    val noIntensity =
        listOf("2026-11-03", "2026-11-04").map {
          evening.copy(id = it, occurredAt = Instant.parse("${it}T08:00:00Z"))
        }
    val days =
        shown(
                noIntensity,
                period = SummaryPeriod.Dates(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 11, 6)),
            )
            .summary
            .days
    composeTestRule.setContent { SummaryChart(days, today, Modifier.width(280.dp)) }

    assertTrue(boundsOfBar("2026-11-03").right < boundsOfBar("2026-11-04").left)
  }

  // Real text sizes: without them, Robolectric measures every label about 0 dp wide
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun aNarrowChartWithLargeText_stillShowsItsFirstAndLastDays() {
    val days = shown().summary.days
    composeTestRule.setContent {
      val density = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
        SummaryChart(days, today, Modifier.width(240.dp))
      }
    }

    for (label in listOf("12 Oct", "Today")) {
      composeTestRule.onNodeWithText(label, useUnmergedTree = true).assertIsDisplayed()
    }
    // Side by side, or the last day on a line below
    val first = boundsOfText("12 Oct")
    val last = boundsOfText("Today")
    assertTrue(first.right <= last.left || first.bottom <= last.top)
  }

  @Test
  fun rightToLeft_theDayLabelsFollowTheBars() {
    val days = shown().summary.days
    composeTestRule.setContent {
      CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        SummaryChart(days, today)
      }
    }

    // The bars run right to left, from 12 October to today
    assertTrue(boundsOfBar("2026-11-05").right < boundsOfBar("2026-11-03").left)
    assertTrue(boundsOfText("Today").right < boundsOfText("12 Oct").left)
  }

  @Test
  fun aPeriodCutTo90Days_saysSo_andItsChartStillFits() {
    val longAgo = tired.copy(id = "long ago", occurredAt = Instant.parse("2026-08-20T08:00:00Z"))
    setContent(
        shown(
            symptoms = listOf(longAgo, tired),
            period = SummaryPeriod.Dates(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 11, 6)),
        )
    )

    composeTestRule.onNodeWithText("Only the last 90 days are shown").assertIsDisplayed()
    composeTestRule.onNodeWithText("9 Aug – 6 Nov").assertIsDisplayed()
    scrollTo(C.Tag.symptom_summary_chart).assertIsDisplayed()
    composeTestRule
        .onNodeWithTag(C.Tag.symptomSummaryBar("2026-08-20"), useUnmergedTree = true)
        .assertExists()
    // The last day isn't today: its date ends the chart
    composeTestRule.onNodeWithText("6 Nov", useUnmergedTree = true).assertExists()
  }

  @Test
  fun thePeriodField_namesEachPeriod() {
    val cases =
        listOf(
            shown(period = SummaryPeriod.LastSevenDays) to "Period · last 7 days",
            shown(period = SummaryPeriod.LastThirtyDays) to "Period · last 30 days",
            shown(period = SummaryPeriod.Dates(LocalDate.of(2026, 11, 1), today)) to
                "Period · your dates",
            // Without a previous appointment, the last 30 days
            shown(appointments = listOf(checkUp)) to "Period · last 30 days",
        )
    var state by mutableStateOf(cases.first().first)
    composeTestRule.setContent {
      SymptomSummaryContent(
          uiState = state,
          onBack = {},
          onRetry = {},
          onChoose = {},
          onChooseDates = { _, _ -> },
      )
    }

    for ((shown, label) in cases) {
      composeTestRule.runOnIdle { state = shown }

      composeTestRule.onNodeWithText(label).assertIsDisplayed()
    }
  }

  // ----- The period sheet -----

  @Test
  fun periodSheet_offersEachPeriodWithItsDays_andMarksTheCurrentOne() {
    setContent(shown())
    openSheet()

    composeTestRule
        .onNodeWithTag(C.Tag.symptom_summary_sheet)
        .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.SelectableGroup))

    composeTestRule
        .onNodeWithTag(C.Tag.symptomSummaryChoice("SinceLastAppointment"))
        .assertContains("12 Oct – 7 Nov · Blood test")
        .assertIsSelected()
    composeTestRule
        .onNodeWithTag(C.Tag.symptomSummaryChoice("LastSevenDays"))
        .assertContains("1 – 7 Nov")
        .assertIsNotSelected()
    composeTestRule
        .onNodeWithTag(C.Tag.symptomSummaryChoice("LastThirtyDays"))
        .assertContains("9 Oct – 7 Nov")
    composeTestRule
        .onNodeWithTag(C.Tag.symptomSummaryChoice("Dates"))
        .assertContains("Pick a start day and an end day")
        .assertIsNotSelected()
  }

  @Test
  fun choosingAPeriod_closesTheSheet_andCallsBack() {
    setContent(shown())
    openSheet()

    composeTestRule.onNodeWithTag(C.Tag.symptomSummaryChoice("LastSevenDays")).performClick()

    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_sheet).assertDoesNotExist()
    composeTestRule.runOnIdle { assertEquals(listOf(SummaryPeriod.LastSevenDays), chosen) }
  }

  @Test
  fun withoutAPreviousAppointment_theSheetHidesSinceLastAppointment_andMarksLast30Days() {
    setContent(shown(appointments = listOf(checkUp)))
    openSheet()

    composeTestRule
        .onNodeWithTag(C.Tag.symptomSummaryChoice("SinceLastAppointment"))
        .assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.symptomSummaryChoice("LastThirtyDays")).assertIsSelected()
  }

  @Test
  fun chosenDates_areMarked_withTheirDays() {
    setContent(
        shown(period = SummaryPeriod.Dates(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 3)))
    )
    openSheet()

    composeTestRule
        .onNodeWithTag(C.Tag.symptomSummaryChoice("Dates"))
        .assertContains("1 – 3 Nov")
        .assertIsSelected()
  }

  @Test
  fun chooseDates_picksTheStartDayThenTheEndDay() {
    setContent(shown())
    openSheet()

    composeTestRule.onNodeWithTag(C.Tag.symptomSummaryChoice("Dates")).performClick()
    composeTestRule.onNodeWithText("Start day").assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_picker_confirm).performClick()
    composeTestRule.onNodeWithText("End day").assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_picker_confirm).performClick()

    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_picker).assertDoesNotExist()
    composeTestRule.runOnIdle {
      assertEquals(listOf(LocalDate.of(2026, 10, 12) to today), chosenDates)
    }
  }

  @Test
  fun chooseDates_refusesDaysOutsideThePeriodsLimits() {
    val nov3to5 = SummaryPeriod.Dates(LocalDate.of(2026, 11, 3), LocalDate.of(2026, 11, 5))
    val jul1toSep28 = SummaryPeriod.Dates(LocalDate.of(2026, 7, 1), LocalDate.of(2026, 9, 28))
    // The period shown, the day tapped in the start picker then in the end picker (null: none),
    // and the days chosen: a refused day leaves the one the picker opened on
    val cases =
        listOf(
            Triple(nov3to5, null to "November 2, 2026", nov3to5), // before the start
            Triple(nov3to5, null to "November 8, 2026", nov3to5), // after today
            Triple(nov3to5, "November 8, 2026" to null, nov3to5), // a start after today
            Triple(jul1toSep28, null to "September 29, 2026", jul1toSep28), // a 91st day
        )
    for ((period, taps, expected) in cases) {
      chosenDates.clear()
      showOnActivity(shown(period = period))
      openSheet()
      composeTestRule.onNodeWithTag(C.Tag.symptomSummaryChoice("Dates")).performClick()

      for (day in listOf(taps.first, taps.second)) {
        day?.let { composeTestRule.onNode(hasText(it, substring = true)).performClick() }
        composeTestRule.onNodeWithTag(C.Tag.symptom_summary_picker_confirm).performClick()
      }

      val (start, end) = expected as SummaryPeriod.Dates
      composeTestRule.runOnIdle { assertEquals(listOf(start to end), chosenDates) }
    }
  }

  @Test
  fun chooseDates_acceptsTheEndDaysAtItsLimits() {
    // The period shown, the end day tapped (in the month the end picker opens on), and the end day
    // chosen: the start day itself, and the 90th day from it
    val cases =
        listOf(
            Triple(
                SummaryPeriod.Dates(LocalDate.of(2026, 11, 3), LocalDate.of(2026, 11, 5)),
                "November 3, 2026",
                LocalDate.of(2026, 11, 3),
            ),
            Triple(
                SummaryPeriod.Dates(LocalDate.of(2026, 7, 1), LocalDate.of(2026, 9, 15)),
                "September 28, 2026",
                LocalDate.of(2026, 9, 28),
            ),
        )
    for ((period, tapped, end) in cases) {
      chosenDates.clear()
      showOnActivity(shown(period = period))
      openSheet()
      composeTestRule.onNodeWithTag(C.Tag.symptomSummaryChoice("Dates")).performClick()
      composeTestRule.onNodeWithTag(C.Tag.symptom_summary_picker_confirm).performClick()

      composeTestRule.onNode(hasText(tapped, substring = true)).performClick()
      composeTestRule.onNodeWithTag(C.Tag.symptom_summary_picker_confirm).performClick()

      composeTestRule.runOnIdle { assertEquals(listOf(period.start to end), chosenDates) }
    }
  }

  @Test
  fun cancellingEitherPicker_choosesNothing() {
    // How many days are picked before cancelling: none (the start picker), or the start day (the
    // end picker)
    for (picked in 0..1) {
      showOnActivity(shown())
      openSheet()
      composeTestRule.onNodeWithTag(C.Tag.symptomSummaryChoice("Dates")).performClick()
      repeat(picked) {
        composeTestRule.onNodeWithTag(C.Tag.symptom_summary_picker_confirm).performClick()
      }

      composeTestRule.onNodeWithTag(C.Tag.symptom_summary_picker_cancel).performClick()

      composeTestRule.onNodeWithTag(C.Tag.symptom_summary_picker).assertDoesNotExist()
      composeTestRule.onNodeWithTag(C.Tag.symptom_summary_sheet).assertDoesNotExist()
      composeTestRule.runOnIdle { assertTrue(chosenDates.isEmpty()) }
    }
  }

  @Test
  fun rotatingWithTheSheetOpen_keepsItOpen() {
    showOnActivity(shown())
    openSheet()

    composeTestRule.activityRule.scenario.recreate()
    showOnActivity(shown())

    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_sheet).assertIsDisplayed()
  }

  @Test
  fun rotatingBetweenThePickers_keepsTheStartDay() {
    val state =
        shown(period = SummaryPeriod.Dates(LocalDate.of(2026, 11, 3), LocalDate.of(2026, 11, 5)))
    showOnActivity(state)
    openSheet()
    composeTestRule.onNodeWithTag(C.Tag.symptomSummaryChoice("Dates")).performClick()
    composeTestRule.onNode(hasText("November 2, 2026", substring = true)).performClick()
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_picker_confirm).performClick()

    composeTestRule.activityRule.scenario.recreate()
    showOnActivity(state)

    composeTestRule.onNodeWithText("End day").assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_picker_confirm).performClick()
    composeTestRule.runOnIdle {
      assertEquals(listOf(LocalDate.of(2026, 11, 2) to LocalDate.of(2026, 11, 5)), chosenDates)
    }
  }

  @Test
  fun theShareIcon_isOfferedOnlyWhenThePeriodHasEntries() {
    val cases =
        listOf(
            shown() to true,
            shown(symptoms = emptyList()) to false,
            SymptomSummaryUiState.Loading to false,
            SymptomSummaryUiState.Error to false,
        )
    for ((state, offered) in cases) {
      showOnActivity(state)
      val icon = composeTestRule.onNodeWithTag(C.Tag.symptom_summary_share)
      if (offered) icon.assertIsDisplayed().assertContentDescriptionEquals("Share as PDF")
      else icon.assertDoesNotExist()
    }
  }

  @Test
  fun backButton_callsBack() {
    var backs = 0
    setContent(shown(), onBack = { backs++ })

    composeTestRule.onNodeWithTag(C.Tag.symptom_back_button).performClick()

    assertEquals(1, backs)
  }

  // ----- Show to my doctor -----

  private fun openDoctorView() {
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_show_doctor).performClick()
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_doctor).assertIsDisplayed()
  }

  /** Scrolls the doctor's view to the node tagged [tag], then returns it. */
  private fun scrollDoctorTo(tag: String) =
      composeTestRule
          .onNodeWithTag(C.Tag.symptom_summary_doctor_list)
          .performScrollToNode(hasTestTag(tag))
          .let { composeTestRule.onNodeWithTag(tag) }

  /** The table's row that shows each of [cells]. */
  private fun tableRow(vararg cells: String) =
      composeTestRule.onNode(
          cells.map { hasText(it) }.reduce { all, cell -> all and cell } and
              hasAnyAncestor(hasTestTag(C.Tag.symptom_summary_doctor_table))
      )

  /**
   * Shows [state] in the app's theme, with text [fontScale] times its size, by setting the
   * activity's content.
   */
  private fun showThemed(state: SymptomSummaryUiState, fontScale: Float = 1f) =
      composeTestRule.runOnUiThread {
        composeTestRule.activity.setContent {
          val density = LocalDensity.current
          CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
            OncompanionTheme(darkTheme = false) {
              SymptomSummaryContent(
                  uiState = state,
                  onBack = {},
                  onRetry = {},
                  onChoose = {},
                  onChooseDates = { _, _ -> },
              )
            }
          }
        }
      }

  /** Each text drawn in the doctor's table, header included, as the unmerged tree has them. */
  private fun tableTexts() =
      composeTestRule.onAllNodes(
          SemanticsMatcher.keyIsDefined(SemanticsProperties.Text) and
              hasAnyAncestor(hasTestTag(C.Tag.symptom_summary_doctor_table)),
          useUnmergedTree = true,
      )

  @Test
  fun doctorView_showsWhoLoggedTheChartTheTableAndTheEntries_readOnly() {
    setContent(shown())
    openDoctorView()

    composeTestRule.onNodeWithText("For your doctor").assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_doctor_heading).run {
      assertContains("Symptoms since 12 Oct")
      assertContains("Logged by Alex and Sam · 12 Oct – 7 Nov")
    }
    scrollDoctorTo(C.Tag.symptom_summary_chart)
        .assertContains("Highest intensity the patient logged each day")
    scrollDoctorTo(C.Tag.symptom_summary_doctor_table)
    for (column in listOf("Symptom", "Times", "Highest", "Latest")) {
      composeTestRule.onNodeWithText(column).assertIsDisplayed()
    }
    tableRow("Fatigue", "2", "Severe").assertIsDisplayed()
    tableRow("Nausea", "1", "Mild").assertIsDisplayed()
    // Read-only: the entries open nothing
    scrollDoctorTo(C.Tag.symptomSummaryEntry("evening")).assertHasNoClickAction()
    composeTestRule.onNodeWithText("Entries by day").assertIsDisplayed()
  }

  @Test
  fun doctorView_namesEveryoneWhoLogged() {
    val cases =
        listOf(
            listOf("Alex") to "Logged by Alex · 12 Oct – 7 Nov",
            listOf("Alex", "Marc", "Sam") to "Logged by Alex, Marc and Sam · 12 Oct – 7 Nov",
            emptyList<String>() to "12 Oct – 7 Nov",
        )
    for ((names, expected) in cases) {
      showOnActivity(shown(loggedBy = names))
      openDoctorView()

      composeTestRule.onNodeWithTag(C.Tag.symptom_summary_doctor_heading).assertContains(expected)
      // Setting the content again keeps the view open, so the next case closes it first
      composeTestRule.onNodeWithTag(C.Tag.symptom_summary_doctor_close).performClick()
    }
  }

  @Test
  fun doctorView_screenReadersReadEachRowAsASentence_andSkipTheHeader() {
    setContent(shown(symptoms = listOf(tired, nausea, evening, pain)))
    openDoctorView()

    scrollDoctorTo(C.Tag.symptom_summary_doctor_table)
    tableRow("Fatigue", "2", "Severe")
        .assertContentDescriptionEquals("Fatigue: Logged 2 times, highest Severe, latest Severe")
    tableRow("Pain", "1", "–")
        .assertContentDescriptionEquals("Pain: Logged 1 time, no intensity given")
    composeTestRule
        .onNode(
            hasText("Times") and
                hasAnyAncestor(
                    SemanticsMatcher.keyIsDefined(SemanticsProperties.HideFromAccessibility)
                ),
            useUnmergedTree = true,
        )
        .assertExists()
  }

  @Test
  // Native graphics measure the text as a phone does; Robolectric's default doesn't
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun doctorView_theTablesWords_areNeverCutInTwo() {
    // In the app's font, wider than the default theme's, as the patient sees it
    showThemed(shown())
    openDoctorView()

    scrollDoctorTo(C.Tag.symptom_summary_doctor_table)
    // The header and two rows of four cells
    tableTexts().assertCountEquals(12)
    for (index in 0 until 12) tableTexts()[index].assertNoWordIsCut()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun doctorView_withLargeText_listsTheSymptoms_ratherThanCutTheirWords() {
    for (fontScale in listOf(1.3f, 2f)) {
      showThemed(shown(symptoms = listOf(tired, nausea, evening, moderate)), fontScale)
      openDoctorView()

      scrollDoctorTo(C.Tag.symptom_summary_doctor_table)
      // The summary's list of symptoms, without the table's header
      composeTestRule
          .onNodeWithText(composeTestRule.activity.getString(R.string.symptom_summary_doctor_times))
          .assertDoesNotExist()
      composeTestRule
          .onNode(
              hasTestTag(C.Tag.symptomSummarySymptom("NAUSEA")) and
                  hasAnyAncestor(hasTestTag(C.Tag.symptom_summary_doctor_table))
          )
          .assertContains("Highest: Moderate · Latest: Mild")
      val texts = tableTexts().fetchSemanticsNodes().size
      for (index in 0 until texts) tableTexts()[index].assertNoWordIsCut()
      composeTestRule.onNodeWithTag(C.Tag.symptom_summary_doctor_close).performClick()
    }
  }

  @Test
  fun doctorView_ofAnEmptyPeriod_saysNothingWasLogged() {
    setContent(shown(symptoms = emptyList(), loggedBy = emptyList()))
    openDoctorView()

    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_doctor_heading).run {
      assertContains("Symptoms since 12 Oct")
      assertContains("12 Oct – 7 Nov")
    }
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_doctor_empty).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_doctor_table).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_chart).assertDoesNotExist()
  }

  @Test
  fun closingTheDoctorView_withXOrBack_returnsToTheSummary_ratherThanLeavingIt() {
    var backs = 0
    setContent(shown(), onBack = { backs++ })

    openDoctorView()
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_doctor_close).performClick()
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_screen).assertIsDisplayed()

    openDoctorView()
    composeTestRule.runOnUiThread {
      composeTestRule.activity.onBackPressedDispatcher.onBackPressed()
    }
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_doctor).assertDoesNotExist()
    assertEquals(0, backs)
  }

  @Test
  fun rotatingWithTheDoctorViewOpen_keepsItOpen() {
    showOnActivity(shown())
    openDoctorView()

    composeTestRule.activityRule.scenario.recreate()
    showOnActivity(shown())

    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_doctor).assertIsDisplayed()
  }

  @Test
  fun aSummaryThatFailsWhileTheDoctorViewIsOpen_closesIt_andDoesNotReopenItOnceShownAgain() {
    var state: SymptomSummaryUiState by mutableStateOf(shown())
    composeTestRule.setContent {
      SymptomSummaryContent(
          uiState = state,
          onBack = {},
          onRetry = {},
          onChoose = {},
          onChooseDates = { _, _ -> },
      )
    }
    openDoctorView()

    state = SymptomSummaryUiState.Error
    composeTestRule.waitForIdle()
    state = shown()

    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_screen).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_doctor).assertDoesNotExist()
  }

  @Test
  fun closingTheDoctorView_returnsToWhereTheSummaryWasScrolled() {
    setContent(shown())
    scrollTo(C.Tag.symptomSummaryEntry("evening")).assertIsDisplayed()

    openDoctorView()
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_doctor_close).performClick()

    composeTestRule.onNodeWithTag(C.Tag.symptomSummaryEntry("evening")).assertIsDisplayed()
  }

  @Test
  fun loadingOrError_offerNoDoctorView() {
    for (state in listOf(SymptomSummaryUiState.Loading, SymptomSummaryUiState.Error)) {
      showOnActivity(state)

      composeTestRule.onNodeWithTag(C.Tag.symptom_summary_show_doctor).assertDoesNotExist()
    }
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscape_theDoctorViewPutsTheChartBesideTheTable_andEveryEntryCanBeReached() {
    setContent(shown())
    // Sideways, the button scrolls with the summary, after the last entry
    scrollTo(C.Tag.symptom_summary_show_doctor).assertIsFullyVisible()
    openDoctorView()

    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_doctor_close).assertIsFullyVisible()
    val chart =
        composeTestRule.onNodeWithTag(C.Tag.symptom_summary_chart).getUnclippedBoundsInRoot()
    val table =
        composeTestRule.onNodeWithTag(C.Tag.symptom_summary_doctor_table).getUnclippedBoundsInRoot()
    assertTrue("the chart is left of the table", chart.right <= table.left)
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_doctor_heading).assertIsFullyVisible()
    scrollDoctorTo(C.Tag.symptomSummaryEntry("evening")).assertIsFullyVisible()
  }

  // ----- Landscape -----

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscape_theChartAndEachSymptomAreFullyVisible() {
    setContent(shown())

    scrollTo(C.Tag.symptom_summary_chart).assertIsFullyVisible()
    scrollTo(C.Tag.symptomSummarySymptom("NAUSEA")).assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscape_thePeriodAndEveryEntryCanBeReached() {
    setContent(shown())

    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_period).assertIsFullyVisible()
    scrollTo(C.Tag.symptomSummaryEntry("evening")).assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscape_theSheetsLastChoiceCanBeReached() {
    setContent(shown())
    openSheet()

    composeTestRule
        .onNodeWithTag(C.Tag.symptomSummaryChoice("Dates"))
        .performScrollTo()
        .assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun smallLandscape_theSheetsLastChoiceCanBeReached() {
    setContent(shown())
    openSheet()

    composeTestRule
        .onNodeWithTag(C.Tag.symptomSummaryChoice("Dates"))
        .performScrollTo()
        .assertIsFullyVisible()
  }

  // ----- With its ViewModel -----

  private fun viewModel(): SymptomSummaryViewModel {
    val symptoms = FakeSymptomRepository(clock = { now }).apply { seed("alice", tired, nausea) }
    val appointments = FakeAppointmentRepository().apply { seed("alice", blood, checkUp) }
    val auth =
        FakeAuthRepository(onSignIn = { AuthUser(uid = "alice") }).also {
          runBlocking { it.signInWithGoogle("token") }
        }
    return SymptomSummaryViewModel(
        appointmentId = "check-up",
        authRepository = auth,
        symptomRepository = symptoms,
        appointmentRepository = appointments,
        clock = Clock.fixed(now, zurich),
        careCircleRepository = FakeCareCircleRepository(),
        profileRepository =
            FakeUserProfileRepository().apply {
              seed(UserProfile(uid = "alice", role = Role.PATIENT, firstName = "Alex"))
            },
    )
  }

  @Test
  fun screen_theDoctorViewShowsTheChosenPeriod_andClosesBackToIt() {
    val viewModel = viewModel()
    composeTestRule.setContent { SymptomSummaryScreen(onBack = {}, viewModel = viewModel) }
    openSheet()
    composeTestRule.onNodeWithTag(C.Tag.symptomSummaryChoice("LastSevenDays")).performClick()

    openDoctorView()
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_doctor_heading).run {
      assertContains("Symptoms since 1 Nov")
      assertContains("Logged by Alex and Sam · 1 – 7 Nov")
    }
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_doctor_close).performClick()

    composeTestRule.onNodeWithText("Period · last 7 days").assertIsDisplayed()
  }

  @Test
  fun screen_showsTheSummary_andChoosingAPeriodUpdatesIt() {
    val viewModel = viewModel()
    composeTestRule.setContent { SymptomSummaryScreen(onBack = {}, viewModel = viewModel) }

    composeTestRule
        .onNodeWithTag(C.Tag.symptom_summary_headline)
        .assertContains("2 entries · 2 symptoms")
    openSheet()
    composeTestRule.onNodeWithTag(C.Tag.symptomSummaryChoice("LastSevenDays")).performClick()

    composeTestRule.onNodeWithText("Period · last 7 days").assertIsDisplayed()
    composeTestRule.onNodeWithText("1 – 7 Nov").assertIsDisplayed()
  }

  @Test
  fun screen_keepsTheChosenPeriod_acrossARotation() {
    val viewModel = viewModel()
    val showScreen = {
      composeTestRule.activity.setContent {
        SymptomSummaryScreen(onBack = {}, viewModel = viewModel)
      }
    }
    composeTestRule.runOnUiThread(showScreen)
    openSheet()
    composeTestRule.onNodeWithTag(C.Tag.symptomSummaryChoice("LastThirtyDays")).performClick()
    composeTestRule.onNodeWithText("Period · last 30 days").assertIsDisplayed()

    // Rotating recreates the activity, but the screen's ViewModel survives it
    composeTestRule.activityRule.scenario.recreate()
    composeTestRule.runOnUiThread(showScreen)

    composeTestRule.onNodeWithText("Period · last 30 days").assertIsDisplayed()
    composeTestRule.onNodeWithText("9 Oct – 7 Nov").assertIsDisplayed()
  }

  @Test
  fun screen_sharesThePeriodShown_andBackReturnsToIt() {
    val viewModel = viewModel()
    composeTestRule.setContent { SymptomSummaryScreen(onBack = {}, viewModel = viewModel) }
    openSheet()
    composeTestRule.onNodeWithTag(C.Tag.symptomSummaryChoice("LastSevenDays")).performClick()

    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_share).performClick()
    composeTestRule.onNodeWithTag(C.Tag.symptom_share_preview).assertIsDisplayed()
    assertEquals("Symptoms summary 1 – 7 Nov 2026", maker.made.single().fileName)
    composeTestRule.onNodeWithTag(C.Tag.symptom_back_button).performClick()

    composeTestRule.onNodeWithText("Period · last 7 days").assertIsDisplayed()
  }

  @Test
  fun screen_keepsSharing_acrossARotation_withoutMakingThePdfAgain() {
    val viewModel = viewModel()
    val showScreen = {
      composeTestRule.activity.setContent {
        SymptomSummaryScreen(onBack = {}, viewModel = viewModel)
      }
    }
    composeTestRule.runOnUiThread(showScreen)
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_share).performClick()
    composeTestRule.onNodeWithTag(C.Tag.symptom_share_preview).assertIsDisplayed()

    composeTestRule.activityRule.scenario.recreate()
    composeTestRule.runOnUiThread(showScreen)

    composeTestRule.onNodeWithTag(C.Tag.symptom_share_preview).assertIsDisplayed()
    assertEquals(1, maker.made.size)
  }

  private fun largeTextSummaryActions(landscape: Boolean = false) {
    showThemed(shown(), 2f)
    scrollTo(C.Tag.symptom_summary_period).assertIsFullyVisible()
    scrollTo(C.Tag.symptomSummarySymptom("NAUSEA")).assertIsFullyVisible()
    // Beside the share icon, the top bar's title is cut rather than wrapped, like every top bar's
    composeTestRule.assertNoTextIsClipped(except = setOf("Symptoms summary"))
    scrollTo(C.Tag.symptomSummaryEntry("evening")).assertIsFullyVisible()
    if (landscape) scrollTo(C.Tag.symptom_summary_show_doctor)
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_show_doctor).assertIsFullyVisible()
    composeTestRule.assertNoTextIsClipped(except = setOf("Symptoms summary"))
    openDoctorView()
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_doctor_close).assertIsFullyVisible()
    scrollDoctorTo(C.Tag.symptomSummarySymptom("NAUSEA")).assertIsFullyVisible()
    composeTestRule.assertNoTextIsClipped()
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_doctor_close).performClick()
    scrollTo(C.Tag.symptom_summary_period).performClick()
    composeTestRule
        .onNodeWithTag(C.Tag.symptomSummaryChoice("LastSevenDays"))
        .performScrollTo()
        .assertIsFullyVisible()
    composeTestRule.onNodeWithTag(C.Tag.symptomSummaryChoice("LastSevenDays")).performClick()
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_sheet).assertDoesNotExist()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = PHONE)
  fun portraitAt200Percent_keepsPeriodSymptomsAndDoctorViewReachable() = largeTextSummaryActions()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscapeAt200Percent_keepsPeriodSymptomsAndDoctorViewReachable() =
      largeTextSummaryActions(landscape = true)

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun smallLandscapeAt200Percent_keepsPeriodChoicesAndBothDatePickersReachable() {
    showThemed(shown(), 2f)
    scrollTo(C.Tag.symptom_summary_period).performClick()
    for (choice in listOf("SinceLastAppointment", "LastSevenDays", "LastThirtyDays", "Dates")) {
      composeTestRule
          .onNodeWithTag(C.Tag.symptomSummaryChoice(choice))
          .performScrollTo()
          .assertIsFullyVisible()
    }
    composeTestRule.assertNoTextIsClipped()
    composeTestRule.onNodeWithTag(C.Tag.symptomSummaryChoice("Dates")).performClick()
    repeat(2) {
      composeTestRule.onNodeWithTag(C.Tag.symptom_summary_picker_cancel).assertIsFullyVisible()
      composeTestRule.onNodeWithText("Cancel", useUnmergedTree = true).assertTextIsNotClipped()
      composeTestRule.onNodeWithTag(C.Tag.symptom_summary_picker_confirm).assertIsFullyVisible()
      composeTestRule
          .onNodeWithText(if (it == 0) "Next" else "Show", useUnmergedTree = true)
          .assertTextIsNotClipped()
      composeTestRule.onNodeWithTag(C.Tag.symptom_summary_picker_confirm).performClick()
    }
    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_picker).assertDoesNotExist()
  }
}
