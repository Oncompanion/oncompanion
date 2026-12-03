// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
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
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.SMALL_LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Tests of [SymptomSummaryScreen] and its content. */
@RunWith(AndroidJUnit4::class)
class SymptomSummaryScreenTest {

  // An activity, so the rotation test can recreate it
  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  private val zurich = ZoneId.of("Europe/Zurich")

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

  /** What the ViewModel shows for [symptoms] over [period], seen on Saturday 7 November. */
  private fun shown(
      symptoms: List<SymptomEntry> = listOf(tired, nausea, evening),
      appointments: List<Appointment> = listOf(blood, checkUp),
      appointmentId: String? = "check-up",
      period: SummaryPeriod = SummaryPeriod.SinceLastAppointment,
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

  @Test
  fun anOlderEntry_showsItsSingleSeverity() {
    setContent(shown(symptoms = listOf(evening.copy(intensity = 5, notes = "  "))))

    scrollTo(C.Tag.symptomSummaryEntry("evening")).assertContains("Moderate")
  }

  // ----- The period -----

  @Test
  fun aPeriodCutTo90Days_saysSo() {
    val longAgo = tired.copy(id = "long ago", occurredAt = Instant.parse("2026-08-20T08:00:00Z"))
    setContent(
        shown(
            symptoms = listOf(longAgo, tired),
            period = SummaryPeriod.Dates(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 11, 6)),
        )
    )

    composeTestRule.onNodeWithText("Only the last 90 days are shown").assertIsDisplayed()
    composeTestRule.onNodeWithText("9 Aug – 6 Nov").assertIsDisplayed()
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
  fun backButton_callsBack() {
    var backs = 0
    setContent(shown(), onBack = { backs++ })

    composeTestRule.onNodeWithTag(C.Tag.symptom_back_button).performClick()

    assertEquals(1, backs)
  }

  // ----- Landscape -----

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscape_thePeriodAndEveryEntryCanBeReached() {
    setContent(shown())

    composeTestRule.onNodeWithTag(C.Tag.symptom_summary_period).assertIsFullyVisible()
    scrollTo(C.Tag.symptomSummaryEntry("evening")).assertIsFullyVisible()
  }

  @Test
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
    )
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
}
