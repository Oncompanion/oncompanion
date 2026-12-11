// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.overview

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.navigation.NavHostController
import androidx.navigation.testing.TestNavHostController
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.medication.DailyDoses
import com.github.se.oncompanion.domain.medication.DoseCondition
import com.github.se.oncompanion.domain.planning.ownPlanning
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CareCircleMember
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.medication.FakeTakenDosesRepository
import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.medication.PrescriptionConfirmation
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.planning.FakePlanningRepository
import com.github.se.oncompanion.model.planning.PlanningItem
import com.github.se.oncompanion.model.planning.PlanningSource
import com.github.se.oncompanion.model.planning.PlanningTiming
import com.github.se.oncompanion.model.settings.DateFormatPreference
import com.github.se.oncompanion.model.speech.FakeSpeechRecognizer
import com.github.se.oncompanion.model.speech.SpeechRecognizer
import com.github.se.oncompanion.model.symptom.FakeSymptomRepository
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.model.user.FakeUserProfileRepository
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertSameColor
import com.github.se.oncompanion.ui.assertTextInside
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.carecircle.CareCircleButtonState
import com.github.se.oncompanion.ui.colorAt
import com.github.se.oncompanion.ui.common.BoatTone
import com.github.se.oncompanion.ui.common.DateTimeFormats
import com.github.se.oncompanion.ui.common.LakeButtonDefaults
import com.github.se.oncompanion.ui.common.LocalDateTimeFormats
import com.github.se.oncompanion.ui.common.TodayMedication
import com.github.se.oncompanion.ui.navigation.NavigationActions
import com.github.se.oncompanion.ui.navigation.Route
import com.github.se.oncompanion.ui.navigation.Screen
import com.github.se.oncompanion.ui.navigation.Tab
import com.github.se.oncompanion.ui.navigation.TopLevelNavigation
import com.github.se.oncompanion.ui.notification.CircleSheetViewModel
import com.github.se.oncompanion.ui.notification.circleSheetViewModel
import com.github.se.oncompanion.ui.symptom.AddSymptomViewModel
import com.github.se.oncompanion.ui.symptom.label
import com.github.se.oncompanion.ui.textLayout
import com.github.se.oncompanion.ui.theme.DarkLakeColors
import com.github.se.oncompanion.ui.theme.LightLakeColors
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import com.github.se.oncompanion.ui.theme.PrimaryContainerDark
import com.github.se.oncompanion.ui.theme.PrimaryContainerLight
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.StoneCardDark
import com.github.se.oncompanion.ui.theme.StoneCardLight
import com.github.se.oncompanion.ui.theme.StoneDockDark
import com.github.se.oncompanion.ui.theme.StoneDockLight
import com.github.se.oncompanion.ui.theme.StonePageDark
import com.github.se.oncompanion.ui.theme.StonePageLight
import com.github.se.oncompanion.ui.theme.SurfaceContainerLowestDark
import com.github.se.oncompanion.ui.theme.SurfaceContainerLowestLight
import com.github.se.oncompanion.ui.theme.SurfaceDark
import com.github.se.oncompanion.ui.theme.SurfaceLight
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of [OverviewScreen]. */
@RunWith(AndroidJUnit4::class)
class OverviewScreenTest {

  // An activity rule, so the phone can be rotated (the activity recreated)
  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  private val context: Context = ApplicationProvider.getApplicationContext()

  /** Oct 3, 2026 2026, 9:00. */
  private val morning = LocalDateTime.of(2026, 10, 3, 9, 0)

  private val appointment =
      NextAppointment(
          id = "check-up",
          title = "Oncology check-up",
          dateTime = LocalDateTime.of(2026, 10, 4, 9, 30),
          place = "HUG, Oncology day unit",
      )

  private val nextUp =
      NextUp(
          TodayItemKind.APPOINTMENT,
          appointment.id,
          appointment.title,
          appointment.dateTime,
          appointment.place,
      )

  private fun entry(id: String, hour: Int?, status: TodayItemStatus?, kind: TodayItemKind) =
      TodayEntry(
          key = id,
          kind = kind,
          time = hour?.let { LocalTime.of(it, 0) },
          title = "Title $id",
          subtitle = "Subtitle $id",
          status = status,
      )

  /** A clock stopped at [time], in UTC like the ViewModel's zone in these tests. */
  private fun clockAt(time: LocalDateTime) =
      Clock.fixed(time.toInstant(ZoneOffset.UTC), ZoneOffset.UTC)

  private val loaded = OverviewUiState(now = morning, isLoading = false)

  /** Records the routes it is asked to open instead of navigating. */
  private class RecordingNavigationActions(navController: NavHostController) :
      NavigationActions(navController) {
    val openedRoutes = mutableListOf<String>()
    val openedTabs = mutableListOf<String>()

    override fun navigateTo(screen: String) {
      openedRoutes += screen
    }

    override fun navigateToTab(route: String) {
      openedTabs += route
    }

    val openedPlanningDays = mutableListOf<LocalDate>()

    override fun navigateToPlanningOn(date: LocalDate) {
      openedPlanningDays += date
    }
  }

  private fun setContent(
      state: OverviewUiState,
      onRetry: () -> Unit = {},
      caregiverOf: String? = null,
  ) {
    composeTestRule.setContent {
      OverviewContent(
          uiState = state,
          onShortcutClick = {},
          onOpenPlanning = {},
          onOpenAppointment = {},
          onRetry = onRetry,
          caregiverOf = caregiverOf,
      )
    }
  }

  /** The caregiver's day, which keeps the appointment card and the "Today" list. */
  private fun setCaregiverDay(state: OverviewUiState) = setContent(state, caregiverOf = "Anne")

  /** The patient's circle at [morning]: Marc in it, and the prescriptions he [added]. */
  private fun circle(
      added: List<Prescription> = emptyList(),
      members: List<CareCircleMember>? = null,
  ) =
      circleSheetViewModel(
          now = morning.toInstant(ZoneOffset.UTC),
          added = added,
          members = members ?: listOf(CareCircleMember("marc", "Marc")),
      )

  private fun setOverviewScreen(
      planning: FakePlanningRepository = FakePlanningRepository(),
      caregiverOf: String? = null,
      onSwitchPatient: () -> Unit = {},
      speech: SpeechRecognizer? = null,
      checkIn: AddSymptomViewModel =
          AddSymptomViewModel(
              FakeAuthRepository(),
              FakeSymptomRepository(),
              speechRecognizer = FakeSpeechRecognizer(),
              symptomName = { it.name },
          ),
      circle: CircleSheetViewModel = circle(),
  ): RecordingNavigationActions {
    val viewModel =
        OverviewViewModel(
            authRepository = FakeAuthRepository(),
            profileRepository = FakeUserProfileRepository(),
            observePlanning = ownPlanning(planning),
            clock = clockAt(morning),
            zoneId = ZoneOffset.UTC,
            speechRecognizer = speech,
        )
    lateinit var navigationActions: RecordingNavigationActions
    composeTestRule.setContent {
      navigationActions = RecordingNavigationActions(TestNavHostController(LocalContext.current))
      OverviewScreen(
          navigationActions = navigationActions,
          viewModel = viewModel,
          caregiverOf = caregiverOf,
          onSwitchPatient = onSwitchPatient,
          checkIn = { checkIn },
          circle = circle,
      )
    }
    return navigationActions
  }

  // ----- Greeting -----

  @Test
  fun greeting_usesTheTimeOfDay_andTheFirstName() {
    var state by mutableStateOf(loaded.copy(firstName = "Alex"))
    composeTestRule.setContent {
      OverviewContent(
          uiState = state,
          onShortcutClick = {},
          onOpenPlanning = {},
          onOpenAppointment = {},
          onRetry = {},
      )
    }
    listOf(
            9 to R.string.overview_greeting_morning_name,
            15 to R.string.overview_greeting_afternoon_name,
            20 to R.string.overview_greeting_evening_name,
        )
        .forEach { (hour, greeting) ->
          composeTestRule.runOnIdle { state = state.copy(now = morning.withHour(hour)) }
          composeTestRule
              .onNodeWithTag(C.Tag.overview_greeting)
              .assertTextEquals(context.getString(greeting, "Alex"))
        }
  }

  @Test
  fun greetingWithoutName_andTodaysDate() {
    setContent(loaded.copy(now = morning.withHour(20)))
    composeTestRule
        .onNodeWithTag(C.Tag.overview_greeting)
        .assertTextEquals(context.getString(R.string.overview_greeting_evening))
    composeTestRule.onNodeWithTag(C.Tag.overview_date).assertTextEquals("Saturday, Oct 3, 2026")
  }

  @Test
  @Config(qualifiers = "fr-rCH")
  fun dateHeadingUsesFrenchWeekdayAndMonthNames() {
    setContent(loaded.copy(now = morning))
    composeTestRule.onNodeWithTag(C.Tag.overview_date).assertTextEquals("samedi 3 oct. 2026")
  }

  @Test
  @Config(qualifiers = "en-rUS")
  fun dateHeadingKeepsTheWeekdayWhenTheSelectedFormatChanges() {
    var choice by mutableStateOf(DateFormatPreference.DAY_MONTH_YEAR)
    composeTestRule.setContent {
      val formats = DateTimeFormats(Locale.US, "MMM d, y", true, dateChoice = choice)
      CompositionLocalProvider(LocalDateTimeFormats provides formats) {
        OverviewContent(
            uiState = loaded,
            onShortcutClick = {},
            onOpenPlanning = {},
            onOpenAppointment = {},
            onRetry = {},
        )
      }
    }

    val heading = composeTestRule.onNodeWithTag(C.Tag.overview_date)
    heading.assertTextEquals("Saturday, 03/10/2026")
    composeTestRule.runOnIdle { choice = DateFormatPreference.YEAR_MONTH_DAY }
    heading.assertTextEquals("Saturday, 2026-10-03")
  }

  // ----- Each state -----

  @Test
  fun loadingState_showsTheIndicator_andTheCheckIn() {
    setContent(OverviewUiState(now = morning))
    composeTestRule.onNodeWithTag(C.Tag.overview_loading).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.overview_next_appointment).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.overview_check_in).assertExists()
  }

  @Test
  fun errorState_showsRetry_andKeepsTheCheckIn() {
    var retries = 0
    setContent(loaded.copy(hasError = true), onRetry = { retries++ })

    composeTestRule.onNodeWithTag(C.Tag.overview_error).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.overview_retry).performClick()
    composeTestRule.onNodeWithTag(C.Tag.overview_check_in).assertExists()

    composeTestRule.runOnIdle { assertEquals(1, retries) }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun errorState_inLandscape_showsTheRail_andRetryIsWhole() {
    composeTestRule.setContent {
      OncompanionTheme {
        TopLevelNavigation(Tab.OVERVIEW, {}) { navigationBar ->
          OverviewContent(
              uiState = loaded.copy(hasError = true),
              onShortcutClick = {},
              onOpenPlanning = {},
              onOpenAppointment = {},
              onRetry = {},
              bottomBar = navigationBar ?: {},
          )
        }
      }
    }

    composeTestRule.onNodeWithTag(C.Tag.navigation_rail).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.bottom_navigation_bar).assertDoesNotExist()
    // Not squeezed by a space too short for it either
    composeTestRule
        .onNodeWithTag(C.Tag.overview_retry)
        .performScrollTo()
        .assertHeightIsAtLeast(LakeButtonDefaults.MinHeight)
        .assertIsFullyVisible()
  }

  @Test
  fun caregiverEmptyDay_showsNoAppointment_andNothingToday() {
    setCaregiverDay(loaded)
    composeTestRule.onNodeWithTag(C.Tag.overview_no_appointment).assertIsDisplayed()
    composeTestRule.assertTextInside(
        context.getString(R.string.overview_no_appointment),
        C.Tag.overview_no_appointment,
    )
    composeTestRule.onNodeWithTag(C.Tag.overview_today_empty).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.overview_today_list).assertDoesNotExist()
  }

  @Test
  fun caregiverNextAppointment_showsTitleDateAndPlace() {
    setCaregiverDay(loaded.copy(nextAppointment = appointment))

    val card = C.Tag.overview_next_appointment
    composeTestRule.onNodeWithTag(card).assertIsDisplayed()
    composeTestRule.assertTextInside("Oncology check-up", card)
    composeTestRule.assertTextInside("Tomorrow, Oct 4, 2026 · 9:30 AM", card)
    composeTestRule.assertTextInside("HUG, Oncology day unit", card)
  }

  @Test
  fun caregiverAppointment_saysTodayOrOnlyItsDate() {
    var state by mutableStateOf(loaded)
    composeTestRule.setContent { OverviewContent(state, {}, {}, {}, {}, caregiverOf = "Anne") }
    listOf(
            morning.withHour(15) to "Today, Oct 3, 2026 · 3:00 PM",
            morning.plusDays(5) to "Oct 8, 2026 · 9:00 AM",
        )
        .forEach { (time, shown) ->
          state = loaded.copy(nextAppointment = appointment.copy(dateTime = time, place = null))
          composeTestRule.waitForIdle()
          composeTestRule.assertTextInside(shown, C.Tag.overview_next_appointment)
        }
  }

  @Test
  fun caregiverTodayItems_showTimeTitleSubtitleAndStatus() {
    val entries =
        listOf(
            entry("med", 8, TodayItemStatus.DONE, TodayItemKind.MEDICATION),
            entry("yoga", 10, TodayItemStatus.NEXT, TodayItemKind.EVENT),
            entry("visit", 15, TodayItemStatus.LATER, TodayItemKind.APPOINTMENT),
        )
    setCaregiverDay(loaded.copy(todayEntries = entries))

    composeTestRule.onNodeWithTag(C.Tag.overview_today_list).assertIsDisplayed()
    entries.forEach { entry ->
      val row = C.Tag.overviewTodayItem(entry.key)
      composeTestRule.onNodeWithTag(row).performScrollTo().assertIsDisplayed()
      composeTestRule.assertTextInside(entry.title, row)
      composeTestRule.assertTextInside(entry.subtitle!!, row)
    }
    composeTestRule.assertTextInside("8:00 AM", C.Tag.overviewTodayItem("med"))
    composeTestRule
        .onNode(
            hasContentDescription(context.getString(R.string.overview_done)) and
                hasAnyAncestor(hasTestTag(C.Tag.overviewTodayItem("med"))),
            useUnmergedTree = true,
        )
        .assertExists()
    composeTestRule.assertTextInside(
        context.getString(R.string.overview_next),
        C.Tag.overviewTodayItem("yoga"),
    )
  }

  // ----- Screen wired to the ViewModel and navigation -----

  @Test
  fun screen_showsTodaysNextEvent_beforeALaterAppointment_andTodaysMedications() {
    val yoga =
        PlanningItem(
            PlanningSource.Event("gentle-yoga"),
            PlanningTiming.Timed(morning.withHour(10).toInstant(ZoneOffset.UTC)),
            "Gentle yoga for patients",
            subtitle = "Wellness center",
        )
    val checkUp =
        PlanningItem(
            PlanningSource.Appointment("check-up"),
            PlanningTiming.Timed(appointment.dateTime.toInstant(ZoneOffset.UTC)),
            appointment.title,
            subtitle = appointment.place,
        )
    val ondansetron =
        PlanningItem(
            PlanningSource.Medication("rx", "ondansetron"),
            PlanningTiming.DateOnly(morning.toLocalDate()),
            "Ondansetron",
            frequency = "Twice a day",
            dosage = "8 mg",
        )
    val navigationActions =
        setOverviewScreen(
            FakePlanningRepository().apply { items.value = listOf(yoga, checkUp, ondansetron) }
        )

    composeTestRule.assertTextInside("Gentle yoga for patients", C.Tag.overview_next_up)
    composeTestRule.assertTextInside("10:00 AM · Wellness center", C.Tag.overview_next_up)
    val medication = C.Tag.overviewMedication(ondansetron.key)
    composeTestRule.assertTextInside("Ondansetron 8 mg", medication)
    composeTestRule.assertTextInside("Twice a day", medication)
    composeTestRule.onNodeWithTag(C.Tag.overview_next_appointment).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.overview_today_list).assertDoesNotExist()

    composeTestRule.onNodeWithTag(C.Tag.overview_next_up).performClick()
    // Each card's link keeps a 20 dp row but a 48 dp touch target, and only opens
    // Planning: the Next up link doesn't also open the event
    listOf(C.Tag.overview_next_up_planning_link, C.Tag.overview_planning_link).forEach {
      composeTestRule.onNodeWithTag(it).assertTouchHeightIsEqualTo(48.dp).performClick()
    }
    composeTestRule.runOnIdle {
      // Both links open Planning on today, whatever day it showed last
      val today = morning.toLocalDate()
      assertEquals(listOf(today, today), navigationActions.openedPlanningDays)
      assertEquals(listOf(Screen.eventDetail("gentle-yoga")), navigationActions.openedRoutes)
    }
  }

  @Test
  fun nextUp_saysWhenAndWhere_andOpensTheAppointmentOrTheEvent() {
    var state by mutableStateOf(loaded)
    val opened = mutableListOf<String>()
    composeTestRule.setContent {
      OverviewContent(
          uiState = state,
          onShortcutClick = {},
          onOpenPlanning = {},
          onOpenAppointment = { opened += "appointment $it" },
          onRetry = {},
          onOpenEvent = { opened += "event $it" },
      )
    }
    val checkUp = NextUp(TodayItemKind.APPOINTMENT, "check-up", "Check-up", morning.withHour(15))
    listOf(
            checkUp.copy(place = "HUG") to "3:00 PM · HUG",
            checkUp.copy(dateTime = appointment.dateTime) to "Tomorrow, Oct 4, 2026 · 9:30 AM",
            checkUp.copy(dateTime = morning.plusDays(5), place = "HUG") to
                "Oct 8, 2026 · 9:00 AM · HUG",
            checkUp.copy(kind = TodayItemKind.EVENT, id = "yoga", place = " ") to "3:00 PM",
        )
        .forEach { (nextUp, shown) ->
          state = loaded.copy(nextUp = nextUp)
          composeTestRule.waitForIdle()
          composeTestRule.onNodeWithTag(C.Tag.overview_next_up).assertTextContains(shown)
          composeTestRule.onNodeWithTag(C.Tag.overview_next_up).performClick()
        }
    composeTestRule.runOnIdle {
      assertEquals(
          List(3) { "appointment check-up" } + "event yoga",
          opened,
      )
    }
  }

  private fun medication(
      id: String,
      frequency: String? = "Once a day",
      dosesPerDay: Int? = null,
      taken: Int = 0,
  ) =
      TodayMedication(
          key = id,
          medicationId = "id-$id",
          name = "Medication $id",
          frequency = frequency,
          dosesPerDay = dosesPerDay,
          taken = taken,
      )

  /**
   * A long frequency: the dose bar and "0 of 3" go under the chip, never beside it, and the bar
   * keeps at least half the row's width while "0 of 3" stays on one line. At normal text the count
   * follows the bar on its line; at [largeText] it goes under the bar.
   */
  private fun assertTheDosesSitUnderTheChip(largeText: Boolean) {
    val frequency = "Three times a day, after meals"
    setContent(loaded.copy(todayMedications = listOf(medication("a", frequency, dosesPerDay = 3))))
    fun bounds(node: SemanticsNodeInteraction) = node.getUnclippedBoundsInRoot()
    val chip = bounds(composeTestRule.onNodeWithText(frequency, useUnmergedTree = true))
    val bar = bounds(composeTestRule.onNodeWithTag(C.Tag.overviewDoseBar("a"), true))
    val row = bounds(composeTestRule.onNodeWithTag(C.Tag.overviewMedication("a")))
    val countNode =
        composeTestRule.onNodeWithText(
            context.getString(R.string.overview_doses_taken, 0, 3),
            useUnmergedTree = true,
        )
    val count = bounds(countNode)
    // Never squeezed by the bar: "0 of 3" stays on one line
    assertEquals(1, countNode.textLayout().lineCount)
    assertTrue("the bar (${bar.top}) under the chip (${chip.bottom})", bar.top >= chip.bottom)
    assertTrue("the bar (${bar.width}) half the row (${row.width})", bar.width >= row.width / 2)
    if (largeText) {
      assertTrue("the count (${count.top}) under the bar (${bar.bottom})", count.top >= bar.bottom)
    } else {
      assertTrue("the count (${count.left}) after the bar (${bar.right})", count.left >= bar.right)
      assertTrue(
          "the count (${count.top}) under the chip (${chip.bottom})",
          count.top >= chip.bottom,
      )
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun medications_longFrequency_putsTheDosesUnderTheChip() =
      assertTheDosesSitUnderTheChip(largeText = false)

  @Test
  @Config(fontScale = 2f)
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun medications_longFrequency_atLargeText_putsTheDosesUnderTheChip() =
      assertTheDosesSitUnderTheChip(largeText = true)

  @Test
  fun medications_showTheFirstTwo_andMoreOpensPlanning_onlyWhenThereAreMore() {
    var state by mutableStateOf(loaded)
    var openedPlanning = 0
    composeTestRule.setContent {
      OverviewContent(state, {}, onOpenPlanning = { openedPlanning++ }, {}, {})
    }
    listOf(2, 5).forEach { count ->
      state = loaded.copy(todayMedications = List(count) { medication("m$it") })
      composeTestRule.waitForIdle()
      listOf("m0", "m1").forEach {
        composeTestRule.onNodeWithTag(C.Tag.overviewMedication(it)).assertIsDisplayed()
      }
      composeTestRule.onNodeWithTag(C.Tag.overviewMedication("m2")).assertDoesNotExist()
      val title =
          if (count > 2) context.getString(R.string.overview_today_medications_count, count)
          else context.getString(R.string.overview_today_medications)
      composeTestRule.assertTextInside(title, C.Tag.overview_medications)
      val more = composeTestRule.onNodeWithTag(C.Tag.overview_more_medications)
      if (count > 2) more.assertTextContains("3 more").assertHeightIsAtLeast(48.dp).performClick()
      else more.assertDoesNotExist()
    }
    composeTestRule.runOnIdle { assertEquals(1, openedPlanning) }
  }

  @Test
  fun medication_withoutFrequency_orDosesToTick_showsNoChipAndNoButton() {
    setContent(loaded.copy(todayMedications = listOf(medication("a", frequency = null))))
    val row = C.Tag.overviewMedication("a")
    composeTestRule
        .onNode(hasText("Once a day") and hasAnyAncestor(hasTestTag(row)), useUnmergedTree = true)
        .assertDoesNotExist()
    composeTestRule
        .onNodeWithTag(C.Tag.overviewDoseButton("a"), useUnmergedTree = true)
        .assertDoesNotExist()
  }

  @Test
  fun doseRows_showTheCountAndButton_thatSayWhereThePatientIs() {
    var state by mutableStateOf(loaded)
    composeTestRule.setContent { OverviewContent(state, {}, {}, {}, {}) }
    // (doses a day, taken) to (count shown, what TalkBack says a tap does)
    listOf(
            (3 to 0) to ("0 of 3" to "Tick a dose of Medication m, 0 of 3 taken"),
            (3 to 1) to ("1 of 3" to "Tick a dose of Medication m, 1 of 3 taken"),
            // Several a day, all taken: the check opens the sheet to correct them
            (3 to 3) to ("All taken" to "All doses of Medication m taken today, correct them"),
            // Once a day: no count, the button toggles; TalkBack stops on the row only
            (1 to 0) to (null to "Tick Medication m as taken"),
            (1 to 1) to (null to "Medication m taken today, untick it"),
        )
        .forEach { (input, expected) ->
          val (doses, taken) = input
          val (count, description) = expected
          state =
              loaded.copy(
                  todayMedications = listOf(medication("m", dosesPerDay = doses, taken = taken))
              )
          composeTestRule.waitForIdle()
          val row = C.Tag.overviewMedication("m")
          listOf("0 of 3", "1 of 3", "All taken").forEach { text ->
            val node =
                composeTestRule.onNode(
                    hasText(text) and hasAnyAncestor(hasTestTag(row)),
                    useUnmergedTree = true,
                )
            if (text == count) node.assertIsDisplayed() else node.assertDoesNotExist()
          }
          val button =
              composeTestRule.onNodeWithTag(C.Tag.overviewDoseButton("m"), useUnmergedTree = true)
          button.assertHeightIsAtLeast(48.dp)
          if (doses == 1) {
            // The row says it, so the button isn't a second stop saying the same thing
            button.assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
            button.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
            composeTestRule
                .onNodeWithTag(row)
                .assert(
                    SemanticsMatcher("its tap says \"$description\"") {
                      it.config.getOrNull(SemanticsActions.OnClick)?.label == description
                    }
                )
          } else {
            button.assertContentDescriptionEquals(description).assertIsEnabled()
          }
        }
  }

  @Test
  fun theFrequencyChip_saysItInWords_orAsWritten() {
    var state by mutableStateOf(loaded)
    composeTestRule.setContent { OverviewContent(state, {}, {}, {}, {}) }
    // (as written, in words) to the chip
    listOf(
            ("1-0-0" to DailyDoses(1, null)) to "Once a day",
            ("1-0-1" to DailyDoses(2, null)) to "Twice a day",
            ("1-1-1" to DailyDoses(3, null)) to "3 times a day",
            ("1-1-1 si nausées" to DailyDoses(3, DoseCondition.IF_NAUSEOUS)) to
                "3 times a day if nauseous",
            ("si besoin" to DailyDoses(null, DoseCondition.IF_NEEDED)) to "If needed",
            ("2x täglich bei Fieber" to DailyDoses(2, DoseCondition.IF_FEVERISH)) to
                "Twice a day if feverish",
            ("si douleurs" to DailyDoses(null, DoseCondition.IF_IN_PAIN)) to "If in pain",
            ("si anxiété" to DailyDoses(null, DoseCondition.IF_ANXIOUS)) to "If anxious",
            ("si vomissements" to DailyDoses(null, DoseCondition.IF_VOMITING)) to "If vomiting",
            ("once a day for sleep" to DailyDoses(1, DoseCondition.FOR_SLEEP)) to
                "Once a day for sleep",
            // Nothing it can say in words: as written
            ("max 3x/j" to null) to "max 3x/j",
        )
        .forEach { (input, chip) ->
          val (frequency, inWords) = input
          state =
              loaded.copy(
                  todayMedications =
                      listOf(medication("m", frequency = frequency).copy(dailyDoses = inWords))
              )
          composeTestRule.waitForIdle()
          composeTestRule
              .onNode(
                  hasText(chip) and hasAnyAncestor(hasTestTag(C.Tag.overviewMedication("m"))),
                  useUnmergedTree = true,
              )
              .assertIsDisplayed()
        }
  }

  @Test
  fun theDoseButton_ticks_andSeveralADay_theRowOrTheCheckOpensTheSheet() {
    val ticked = mutableListOf<String>()
    val opened = mutableListOf<String>()
    var medications by
        mutableStateOf(
            listOf(
                medication("once", dosesPerDay = 1),
                medication("several", frequency = "3 times a day", dosesPerDay = 3),
            )
        )
    composeTestRule.setContent {
      OverviewContent(
          loaded.copy(todayMedications = medications),
          {},
          {},
          {},
          {},
          onTickDose = { ticked += it },
          onOpenDoses = { opened += it },
      )
    }

    composeTestRule
        .onNodeWithTag(C.Tag.overviewDoseButton("once"), useUnmergedTree = true)
        .performClick()
    composeTestRule.onNodeWithTag(C.Tag.overviewMedication("once")).performClick()
    composeTestRule
        .onNodeWithTag(C.Tag.overviewDoseButton("several"), useUnmergedTree = true)
        .performClick()
    composeTestRule.onNodeWithTag(C.Tag.overviewMedication("several")).performClick()
    medications = listOf(medication("allTaken", dosesPerDay = 2, taken = 2))
    composeTestRule
        .onNodeWithTag(C.Tag.overviewDoseButton("allTaken"), useUnmergedTree = true)
        .performClick()

    composeTestRule.runOnIdle {
      assertEquals(listOf("id-once", "id-once", "id-several"), ticked)
      assertEquals(listOf("id-several", "id-allTaken"), opened)
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun inLandscape_theDoseButtonIsFullyVisible() {
    setContent(
        loaded.copy(
            todayMedications =
                listOf(medication("a", frequency = "3 times a day", dosesPerDay = 3, taken = 1))
        )
    )
    composeTestRule
        .onNodeWithTag(C.Tag.overviewDoseButton("a"), useUnmergedTree = true)
        .performScrollTo()
        .assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w360dp-h640dp", fontScale = 2f)
  fun at200PercentText_eachDoseButtonAndCount_stayOnScreen() {
    setContent(
        loaded.copy(
            todayMedications =
                listOf(
                    medication("a", frequency = "3 times a day", dosesPerDay = 3, taken = 1),
                    medication("b", dosesPerDay = 1),
                )
        )
    )
    listOf("a", "b").forEach {
      composeTestRule
          .onNodeWithTag(C.Tag.overviewDoseButton(it), useUnmergedTree = true)
          .performScrollTo()
          .assertIsDisplayed()
    }
    composeTestRule
        .onNode(
            hasText("1 of 3") and hasAnyAncestor(hasTestTag(C.Tag.overviewMedication("a"))),
            useUnmergedTree = true,
        )
        .performScrollTo()
        .assertIsDisplayed()
  }

  @Test
  fun nothingPlanned_replacesBothCards_andOpensPlanning_butMedicationsAloneShowWithoutNextUp() {
    var state by mutableStateOf(loaded)
    var openedPlanning = 0
    composeTestRule.setContent {
      OverviewContent(state, {}, onOpenPlanning = { openedPlanning++ }, {}, {})
    }

    composeTestRule.assertTextInside(
        context.getString(R.string.overview_nothing_today),
        C.Tag.overview_nothing_planned,
    )
    composeTestRule.onNodeWithTag(C.Tag.overview_next_up).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.overview_medications).assertDoesNotExist()
    // It opens Planning, where the day is filled in
    composeTestRule.onNodeWithTag(C.Tag.overview_nothing_planned).performClick()
    composeTestRule.runOnIdle { assertEquals(1, openedPlanning) }

    // Once today's only appointment has started, the day wasn't empty: nothing *else* is planned
    state =
        loaded.copy(
            todayEntries = listOf(entry("a", 8, TodayItemStatus.DONE, TodayItemKind.APPOINTMENT))
        )
    composeTestRule.waitForIdle()
    composeTestRule.assertTextInside(
        context.getString(R.string.overview_nothing_else_today),
        C.Tag.overview_nothing_planned,
    )
    composeTestRule.assertTextInside(
        context.getString(R.string.overview_nothing_else_today_hint),
        C.Tag.overview_nothing_planned,
    )
    composeTestRule
        .onNodeWithText(context.getString(R.string.overview_nothing_today))
        .assertDoesNotExist()

    state = loaded.copy(todayMedications = listOf(medication("a")))
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag(C.Tag.overview_medications).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.overview_nothing_planned).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.overview_next_up).assertDoesNotExist()
  }

  @Test
  fun journalLink_andProfileButton_openTheirSection_andThereIsNoCareCircleTile() {
    val navigationActions = setOverviewScreen()

    // The check-in replaces the patient's Symptoms tile, and asks the question itself
    composeTestRule.onNodeWithTag(OverviewShortcut.SYMPTOMS.testTag).assertDoesNotExist()
    composeTestRule
        .onNodeWithText(context.getString(R.string.overview_subtitle))
        .assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.overview_journal_link).performScrollTo().performClick()
    // Prescriptions is a tab of the patient's bottom bar instead
    composeTestRule.onNodeWithTag(OverviewShortcut.PRESCRIPTIONS.testTag).assertDoesNotExist()
    // The care circle button in the header opens the care circle: the patient has no tiles left
    composeTestRule.onNodeWithTag(C.Tag.overview_shortcuts).assertDoesNotExist()
    composeTestRule
        .onNodeWithText(context.getString(R.string.care_circle_title))
        .assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.circle_button).assertExists()
    composeTestRule
        .onNode(
            hasTestTag(OverviewShortcut.PROFILE.testTag) and
                hasContentDescription(context.getString(R.string.profile_title))
        )
        // The header scrolls with the day, which the check-in made longer
        .performScrollTo()
        .performClick()

    composeTestRule.runOnIdle {
      assertEquals(
          listOf(Route.SYMPTOMS, Route.PROFILE),
          navigationActions.openedRoutes,
      )
    }
  }

  @Test
  fun overviewContent_showsTheGivenBottomBar() {
    composeTestRule.setContent {
      OverviewContent(
          uiState = loaded,
          onShortcutClick = {},
          onOpenPlanning = {},
          onOpenAppointment = {},
          onRetry = {},
          bottomBar = { Text("bar", Modifier.testTag("bar")) },
      )
    }
    composeTestRule.onNodeWithTag("bar").assertIsDisplayed()
  }

  // ----- Review fixes -----

  @Test
  fun caregiverHappeningNow_showsANowChip() {
    setCaregiverDay(
        loaded.copy(
            todayEntries = listOf(entry("chemo", 9, TodayItemStatus.NOW, TodayItemKind.APPOINTMENT))
        )
    )
    composeTestRule.assertTextInside(
        context.getString(R.string.overview_now),
        C.Tag.overviewTodayItem("chemo"),
    )
  }

  @Test
  fun caregiverMedicationWithoutTime_showsNoSetTime_andNoStatus() {
    setCaregiverDay(
        loaded.copy(todayEntries = listOf(entry("med", null, null, TodayItemKind.MEDICATION)))
    )
    val row = C.Tag.overviewTodayItem("med")
    composeTestRule.assertTextInside(context.getString(R.string.overview_no_set_time), row)
    listOf(R.string.overview_next, R.string.overview_now).forEach {
      composeTestRule
          .onNode(
              hasText(context.getString(it)) and hasAnyAncestor(hasTestTag(row)),
              useUnmergedTree = true,
          )
          .assertDoesNotExist()
    }
  }

  /**
   * Shows an appointment with a time, then a medication with "No set time" and an event with a
   * time, and checks every row's icon and title start in the same place, each title whole.
   */
  private fun assertTodayRowsLineUp() {
    val entries =
        listOf(
            entry("visit", 15, TodayItemStatus.LATER, TodayItemKind.APPOINTMENT),
            entry("med", null, null, TodayItemKind.MEDICATION),
            entry("yoga", 10, TodayItemStatus.NEXT, TodayItemKind.EVENT),
        )
    setCaregiverDay(loaded.copy(todayEntries = entries))
    val starts = entries.map { entry ->
      composeTestRule.onNodeWithTag(C.Tag.overviewTodayItem(entry.key)).performScrollTo()
      val title =
          composeTestRule.onNode(
              hasText(entry.title) and
                  hasAnyAncestor(hasTestTag(C.Tag.overviewTodayItem(entry.key))),
              useUnmergedTree = true,
          )
      title.assertIsFullyVisible()
      title.getUnclippedBoundsInRoot().left
    }
    assertEquals(List(starts.size) { starts.first() }, starts)
  }

  // Native graphics, so the times are measured at their real width
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun todayRows_lineUpTheirIcons_withOrWithoutATime() = assertTodayRowsLineUp()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun todayRows_lineUpTheirIcons_inLandscape() = assertTodayRowsLineUp()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w360dp-h640dp", fontScale = 2f)
  fun todayRows_lineUpTheirIcons_at200PercentText() = assertTodayRowsLineUp()

  @Test
  fun caregiverMedicationOfAnUnconfirmedPrescription_saysItIsNotConfirmed() {
    setCaregiverDay(
        loaded.copy(
            todayEntries =
                listOf(
                    entry("med", null, null, TodayItemKind.MEDICATION)
                        .copy(notConfirmedAddedBy = "Sam")
                )
        )
    )
    composeTestRule.assertTextInside(
        context.getString(R.string.added_by_not_confirmed, "Sam"),
        C.Tag.overviewTodayItem("med"),
    )
  }

  @Test
  fun screen_refreshesTheTime_whenItComesBack() {
    var time = morning
    val clock =
        object : Clock() {
          override fun getZone(): ZoneId = ZoneOffset.UTC

          override fun withZone(zone: ZoneId?): Clock = this

          override fun instant(): Instant = time.toInstant(ZoneOffset.UTC)
        }
    val viewModel =
        OverviewViewModel(
            authRepository = FakeAuthRepository(),
            profileRepository = FakeUserProfileRepository(),
            observePlanning = ownPlanning(FakePlanningRepository()),
            clock = clock,
            zoneId = ZoneOffset.UTC,
        )
    // Hours later, the user comes back to the Overview
    time = morning.withHour(20)
    composeTestRule.setContent {
      OverviewScreen(
          navigationActions = NavigationActions(TestNavHostController(LocalContext.current)),
          viewModel = viewModel,
          circle = circle(),
      )
    }

    composeTestRule
        .onNodeWithTag(C.Tag.overview_greeting)
        .assertTextEquals(context.getString(R.string.overview_greeting_evening))
  }

  /** A caregiver's tiles, when the patient shares both sections. */
  private val sharingBoth =
      loaded.copy(sharedSections = setOf(CarePermission.SYMPTOMS, CarePermission.PRESCRIPTIONS))

  private fun tileTops(): List<Float> =
      listOf(OverviewShortcut.SYMPTOMS, OverviewShortcut.PRESCRIPTIONS).map {
        composeTestRule.onNodeWithTag(it.testTag).fetchSemanticsNode().positionInRoot.y
      }

  // Text needs real measurements, and a real phone width (Pixel 8a), to decide the tiles' layout
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w412dp-h916dp")
  fun tiles_areInOneRow_withTheDefaultFontSize() {
    setCaregiverContent(sharingBoth)
    assertEquals(1, tileTops().distinct().size)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w412dp-h916dp")
  fun tiles_stack_withTheLargestFontSize() {
    composeTestRule.setContent {
      val density = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
        OverviewContent(
            uiState = sharingBoth,
            onShortcutClick = {},
            onOpenPlanning = {},
            onOpenAppointment = {},
            onRetry = {},
            caregiverOf = "Anne",
        )
      }
    }
    val tops = tileTops()
    assertTrue("tiles should be one per row: $tops", tops[0] < tops[1])
  }

  @Test
  fun overviewScreen_showsBottomBarWithOverviewSelected() {
    setOverviewScreen()
    composeTestRule.onNodeWithTag(C.Tag.bottom_navigation_bar).assertIsDisplayed()
    composeTestRule.onNodeWithTag(Tab.OVERVIEW.testTag).assertIsSelected()
  }

  @Test
  fun clickingATab_opensItWithTabNavigation() {
    val navigationActions = setOverviewScreen()

    composeTestRule.onNodeWithTag(Tab.PLANNING.testTag).performClick()
    composeTestRule.onNodeWithTag(Tab.EVENTS.testTag).performClick()

    composeTestRule.runOnIdle {
      assertEquals(listOf(Route.PLANNING, Route.EVENTS), navigationActions.openedTabs)
      assertEquals(emptyList<String>(), navigationActions.openedRoutes)
    }
  }

  @Test
  fun overviewContent_hasNoBottomBarByDefault() {
    composeTestRule.setContent {
      OverviewContent(
          uiState = loaded,
          onShortcutClick = {},
          onOpenPlanning = {},
          onOpenAppointment = {},
          onRetry = {},
      )
    }
    composeTestRule.onNodeWithTag(C.Tag.bottom_navigation_bar).assertDoesNotExist()
  }

  // --- Caregiver mode ---

  @Test
  fun caregiverMode_titleNamesThePatient_andOpensWhoseCare() {
    var switches = 0
    setOverviewScreen(caregiverOf = "Anne", onSwitchPatient = { switches++ })

    composeTestRule.onNodeWithTag(C.Tag.overview_greeting).assertDoesNotExist()
    composeTestRule
        .onNodeWithTag(C.Tag.overview_whose_care)
        .assertTextContains(context.getString(R.string.overview_care_of, "Anne"))
        .assertTextContains("Saturday, Oct 3, 2026")
        .performClick()
    composeTestRule.runOnIdle { assertEquals(1, switches) }
  }

  @Test
  fun caregiverMode_hidesTheShortcutsAndThePatientCards_butKeepsTheProfile() {
    composeTestRule.setContent {
      OverviewContent(
          uiState = loaded,
          onShortcutClick = {},
          onOpenPlanning = {},
          onOpenAppointment = {},
          onRetry = {},
          caregiverOf = "Anne",
      )
    }
    composeTestRule.onNodeWithTag(C.Tag.overview_shortcuts).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.overview_no_appointment).assertIsDisplayed()
    // The patient's cards aren't shown to a caregiver
    listOf(
            C.Tag.overview_next_up,
            C.Tag.overview_medications,
            C.Tag.overview_nothing_planned,
            C.Tag.overview_check_in,
        )
        .forEach { composeTestRule.onNodeWithTag(it).assertDoesNotExist() }
    composeTestRule.onNodeWithTag(OverviewShortcut.PROFILE.testTag).assertIsDisplayed()
  }

  @Test
  fun caregiverMode_errorDoesntMentionTheShortcuts() {
    composeTestRule.setContent {
      OverviewContent(
          uiState = loaded.copy(hasError = true),
          onShortcutClick = {},
          onOpenPlanning = {},
          onOpenAppointment = {},
          onRetry = {},
          caregiverOf = "Anne",
      )
    }
    composeTestRule.onNodeWithTag(C.Tag.overview_error).assertIsDisplayed()
    composeTestRule
        .onNodeWithText(context.getString(R.string.overview_error_hint_caregiver))
        .assertExists()
    composeTestRule
        .onNodeWithText(context.getString(R.string.overview_error_hint))
        .assertDoesNotExist()
  }

  // ----- Caregiver mode -----

  private fun setCaregiverContent(
      state: OverviewUiState,
      onOpenAppointment: (String) -> Unit = {},
  ) {
    composeTestRule.setContent {
      OverviewContent(
          uiState = state,
          onShortcutClick = {},
          onOpenPlanning = {},
          onOpenAppointment = onOpenAppointment,
          onRetry = {},
          caregiverOf = "Anne",
      )
    }
  }

  @Test
  fun caregiver_planningNotShared_saysSo_insteadOfTheDay() {
    setCaregiverContent(loaded.copy(isNotShared = true))

    composeTestRule.onNodeWithText("Anne doesn't share Planning with you").assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.overview_next_appointment).assertDoesNotExist()
  }

  @Test
  fun caregiver_tappingTheNextAppointment_opensItsReadOnlyPage() {
    var opened: String? = null
    setCaregiverContent(
        loaded.copy(
            nextAppointment = NextAppointment("chemo", "Chemotherapy", morning.plusDays(1))
        ),
        onOpenAppointment = { opened = it },
    )

    composeTestRule.onNodeWithTag(C.Tag.overview_next_appointment).performClick()

    assertEquals("chemo", opened)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun caregiver_planningNotShared_isFullyVisibleInLandscape() {
    setCaregiverContent(loaded.copy(isNotShared = true))

    composeTestRule.onNodeWithTag(C.Tag.not_shared).assertIsFullyVisible()
  }

  @Test
  fun caregiver_getsTheSymptomsTile_onlyWhenShared() {
    setCaregiverContent(loaded.copy(sharedSections = setOf(CarePermission.SYMPTOMS)))

    composeTestRule.onNodeWithTag(OverviewShortcut.SYMPTOMS.testTag).assertIsDisplayed()
    composeTestRule.onNodeWithTag(OverviewShortcut.PRESCRIPTIONS.testTag).assertDoesNotExist()
  }

  @Test
  fun caregiver_getsThePrescriptionsTile_onlyWhenShared() {
    setCaregiverContent(loaded.copy(sharedSections = setOf(CarePermission.PRESCRIPTIONS)))

    composeTestRule.onNodeWithTag(OverviewShortcut.PRESCRIPTIONS.testTag).assertIsDisplayed()
    composeTestRule.onNodeWithTag(OverviewShortcut.SYMPTOMS.testTag).assertDoesNotExist()
  }

  @Test
  fun caregiver_withEverythingShared_neverGetsTheCareCircleTile() {
    setCaregiverContent(loaded.copy(sharedSections = CarePermission.entries.toSet()))

    composeTestRule.onNodeWithTag(OverviewShortcut.SYMPTOMS.testTag).assertIsDisplayed()
    composeTestRule.onNodeWithTag(OverviewShortcut.PRESCRIPTIONS.testTag).assertIsDisplayed()
    composeTestRule
        .onNodeWithText(context.getString(R.string.care_circle_title))
        .assertDoesNotExist()
  }

  @Test
  fun caregiver_withNothingShared_hasNoShortcuts() {
    setCaregiverContent(loaded)

    composeTestRule.onNodeWithTag(C.Tag.overview_shortcuts).assertDoesNotExist()
  }

  // ----- Check-in -----

  /** The check-in's symptoms, in their order on the Overview; "More…" comes after them. */
  private val checkInTypes =
      listOf(
          SymptomType.FATIGUE,
          SymptomType.NAUSEA,
          SymptomType.PAIN,
          SymptomType.HEADACHE,
          SymptomType.FEVER,
      )

  private val checkInTileTags =
      checkInTypes.map { C.Tag.overviewCheckIn(it.name) } + C.Tag.overview_check_in_more

  @Test
  fun checkIn_eachTileOpensTheSheetWithItsSymptomPicked_andMoreOpensItEmpty() {
    val navigationActions = setOverviewScreen()

    composeTestRule.assertTextInside(
        context.getString(R.string.overview_check_in_title),
        C.Tag.overview_check_in,
    )
    val labels = listOf("Fatigue", "Nausea", "Pain", "Headache", "Fever", "More…")
    labels.zip(checkInTileTags).zip(checkInTypes + null).forEach { (tile, picked) ->
      val (label, tag) = tile
      composeTestRule
          .onNode(hasTestTag(tag) and hasText(label))
          .performScrollTo()
          .assertHasClickAction()
          .performClick()
      SymptomType.entries.forEach {
        val sheetTile =
            composeTestRule.onNodeWithTag(C.Tag.overviewCheckInSheet(it.name)).performScrollTo()
        if (it == picked) sheetTile.assertIsOn() else sheetTile.assertIsOff()
      }
      composeTestRule.onNodeWithTag(C.Tag.overview_check_in_sheet_close).performClick()
      composeTestRule.onNodeWithTag(C.Tag.overview_check_in_sheet).assertDoesNotExist()
    }

    // The sheet replaces the form: no tile leaves the Overview
    composeTestRule.runOnIdle { assertTrue(navigationActions.openedRoutes.isEmpty()) }
  }

  /** Where each tile's top is, all measured at the same scroll position. */
  private fun checkInTileTops(): List<Float> {
    composeTestRule.onNodeWithTag(C.Tag.overview_check_in).performScrollTo()
    return checkInTileTags.map {
      composeTestRule.onNodeWithTag(it).fetchSemanticsNode().positionInRoot.y
    }
  }

  // The tiles' layout depends on the measured labels and the width
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w390dp-h874dp")
  fun checkIn_hasTwoRowsOfThreeEqualTiles_andA48dpJournalLink_asInTheFigma() {
    setContent(loaded)
    val tops = checkInTileTops()
    assertEquals(listOf(tops[0], tops[0], tops[0], tops[3], tops[3], tops[3]), tops)
    assertTrue(tops[0] < tops[3])
    val tiles = checkInTileTags.map { bounds(it) }
    tiles.forEach {
      assertTrue("tile at least 80 dp tall: $it", it.bottom - it.top >= 80.dp)
      assertEquals((tiles[0].right - tiles[0].left).value, (it.right - it.left).value, 1f)
    }
    composeTestRule
        .onNodeWithTag(C.Tag.overview_journal_link)
        .assertHeightIsAtLeast(48.dp)
        .assertWidthIsAtLeast(48.dp)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun checkIn_fitsInOneRow_inLandscape() {
    setContent(loaded)
    assertEquals(1, checkInTileTops().distinct().size)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w360dp-h640dp", fontScale = 2f)
  fun checkIn_atTheLargestFont_hasAtMostTwoTilesPerRow_eachWhole() {
    setContent(loaded)
    val tops = checkInTileTops()
    assertTrue("at most two tiles per row: $tops", tops.groupBy { it }.values.all { it.size <= 2 })
    checkInTileTags.forEach {
      composeTestRule.onNodeWithTag(it).performScrollTo().assertIsFullyVisible()
    }
  }

  // The check-in's sheet shows every symptom, as tiles that say whether they are picked
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  // The sheet's width on a 390 dp phone, inside its 16 dp margins
  @Config(qualifiers = "w358dp-h874dp")
  fun sheetTiles_areThreePerRow_wrappingLossOfAppetite_andSayWhichArePicked() {
    val tapped = mutableListOf<SymptomType?>()
    val picked = listOf(SymptomType.NAUSEA, SymptomType.OTHER)
    composeTestRule.setContent {
      OncompanionTheme {
        SymptomTiles(SymptomType.entries, { tapped += it }, picked, tagOf = { "tile_${it?.name}" })
      }
    }

    val tiles = SymptomType.entries.map { composeTestRule.onNodeWithTag("tile_${it.name}") }
    val tops = tiles.map { it.fetchSemanticsNode().positionInRoot.y }
    // "Loss of appetite" wraps between its words instead of leaving two tiles per row
    val rows = tops.chunked(3)
    rows.forEach { assertEquals(listOf(it[0], it[0], it[0]), it) }
    assertTrue(rows.map { it[0] }.zipWithNext().all { (above, below) -> above < below })
    // Checked or not, read as a checkbox so it doesn't rely on color alone
    SymptomType.entries.zip(tiles).forEach { (type, tile) ->
      if (type in picked) tile.assertIsOn() else tile.assertIsOff()
    }
    tiles[SymptomType.FEVER.ordinal].performClick()
    composeTestRule.runOnIdle { assertEquals(listOf(SymptomType.FEVER), tapped) }
  }

  /** The sheet's nine tiles, two picked, in a column that scrolls as the sheet does. */
  private fun setSheetTiles(tapped: MutableList<SymptomType?>) {
    composeTestRule.setContent {
      OncompanionTheme {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
          SymptomTiles(
              SymptomType.entries,
              { tapped += it },
              listOf(SymptomType.NAUSEA, SymptomType.OTHER),
              tagOf = { "tile_${it?.name}" },
          )
        }
      }
    }
  }

  /**
   * Each of the nine tiles can be scrolled to and tapped; its label only wraps between words and
   * stays inside the tile, clear of the tile's check or ring.
   */
  private fun assertEachSheetTileIsWholeAndReachable() {
    val tapped = mutableListOf<SymptomType?>()
    setSheetTiles(tapped)
    SymptomType.entries.forEach { type ->
      val tag = "tile_${type.name}"
      val tile = composeTestRule.onNodeWithTag(tag).performScrollTo().assertIsDisplayed()
      val tileBounds = tile.getUnclippedBoundsInRoot()
      val label = context.getString(type.label)
      val text =
          composeTestRule.onNode(
              hasText(label) and hasAnyAncestor(hasTestTag(tag)),
              useUnmergedTree = true,
          )
      val layouts = mutableListOf<TextLayoutResult>()
      text.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action?.invoke(layouts)
      val layout = layouts.single()
      (0 until layout.lineCount - 1).forEach { line ->
        val end = layout.getLineEnd(line)
        assertTrue("$label breaks inside a word", label[end - 1] == ' ' || label[end] == ' ')
      }
      val textBounds = text.getUnclippedBoundsInRoot()
      val mark =
          composeTestRule
              .onNode(
                  hasTestTag(C.Tag.overview_tile_mark) and hasAnyAncestor(hasTestTag(tag)),
                  useUnmergedTree = true,
              )
              .getUnclippedBoundsInRoot()
      for (inner in listOf(textBounds, mark)) {
        assertTrue(
            "$label: $inner in $tileBounds",
            inner.left >= tileBounds.left &&
                inner.right <= tileBounds.right &&
                inner.top >= tileBounds.top &&
                inner.bottom <= tileBounds.bottom,
        )
      }
      val overlaps =
          mark.left < textBounds.right &&
              textBounds.left < mark.right &&
              mark.top < textBounds.bottom &&
              textBounds.top < mark.bottom
      assertFalse("$label is under its mark", overlaps)
      tile.performClick()
    }
    composeTestRule.runOnIdle { assertEquals(SymptomType.entries, tapped) }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun sheetTilesInLandscape_areWholeAndReachable() = assertEachSheetTileIsWholeAndReachable()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w360dp-h640dp", fontScale = 2f)
  fun sheetTilesAt200Percent_areWholeAndReachable() = assertEachSheetTileIsWholeAndReachable()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE, fontScale = 2f)
  fun sheetTilesInLandscapeAt200Percent_areWholeAndReachable() =
      assertEachSheetTileIsWholeAndReachable()

  // ----- Speaking from the check-in -----

  @Test
  fun checkIn_offersSpeakHowYouFeel_onlyWhenThePhoneCanListen() {
    var state by mutableStateOf(loaded.copy(canSpeak = true))
    var spoken = 0
    composeTestRule.setContent { OverviewContent(state, {}, {}, {}, {}, onSpeak = { spoken++ }) }

    composeTestRule
        .onNodeWithTag(C.Tag.overview_speak)
        .performScrollTo()
        .assertTextEquals(context.getString(R.string.overview_speak))
        .assertHeightIsAtLeast(48.dp)
        .performClick()
    composeTestRule.runOnIdle { assertEquals(1, spoken) }

    // A phone that can't listen keeps the card as it was
    state = loaded
    composeTestRule.onNodeWithTag(C.Tag.overview_speak).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.overview_journal_link).assertExists()
  }

  @Test
  fun speak_opensTheSymptomFormAlreadyListening() {
    val navigationActions = setOverviewScreen(speech = FakeSpeechRecognizer())

    composeTestRule.onNodeWithTag(C.Tag.overview_speak).performScrollTo().performClick()

    composeTestRule.runOnIdle {
      assertEquals(listOf(Screen.symptomSpeak()), navigationActions.openedRoutes)
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun speak_isFullyVisible_inLandscape() {
    setContent(loaded.copy(canSpeak = true))
    composeTestRule.onNodeWithTag(C.Tag.overview_speak).performScrollTo().assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w360dp-h640dp", fontScale = 2f)
  fun atTheLargestFont_journalGoesUnderTheTitle_andSpeakStaysWhole() {
    setContent(loaded.copy(canSpeak = true))
    val title = composeTestRule.onNodeWithText(context.getString(R.string.overview_check_in_title))
    title.performScrollTo().assertIsFullyVisible()
    composeTestRule.onNodeWithTag(C.Tag.overview_journal_link).performScrollTo()
    assertTrue(
        "Journal under the title, so no word is broken",
        bounds(C.Tag.overview_journal_link).top >= title.getUnclippedBoundsInRoot().bottom,
    )
    composeTestRule.onNodeWithTag(C.Tag.overview_speak).performScrollTo().assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w390dp-h874dp")
  fun speak_atTheFigmasWidth_isUnderTheTiles_asWideAsThem() {
    setContent(loaded.copy(canSpeak = true))
    composeTestRule.onNodeWithTag(C.Tag.overview_speak).performScrollTo()
    val tiles = checkInTileTags.map { bounds(it) }
    val speak = bounds(C.Tag.overview_speak)
    assertTrue("under the tiles", speak.top >= tiles.maxOf { it.bottom })
    assertEquals(tiles.minOf { it.left }.value, speak.left.value, 1f)
    assertEquals(tiles.maxOf { it.right }.value, speak.right.value, 1f)
    // The title row keeps the heart, the title and Journal, with no mic
    val title =
        composeTestRule
            .onNodeWithText(context.getString(R.string.overview_check_in_title))
            .getUnclippedBoundsInRoot()
    assertTrue("Journal beside the title", bounds(C.Tag.overview_journal_link).top < title.bottom)
  }

  // ----- Look (design: M3, "Overview · Patient · Home") -----

  private fun bounds(tag: String) =
      composeTestRule.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()

  @Test
  fun header_isOnTop_andTheFirstCardOverlapsItsLowerEdge_whateverTheDay() {
    var state by mutableStateOf(loaded)
    composeTestRule.setContent { OverviewContent(state, {}, {}, {}, {}) }

    listOf(
            loaded.copy(nextUp = nextUp) to C.Tag.overview_next_up,
            loaded.copy(todayMedications = listOf(medication("a"))) to C.Tag.overview_medications,
            loaded to C.Tag.overview_nothing_planned,
        )
        .forEach { (shown, cardTag) ->
          state = shown
          composeTestRule.waitForIdle()
          val header = bounds(C.Tag.overview_header)
          val card = bounds(cardTag)
          assertEquals(0.dp, header.top)
          // The strip behind the status bar, so scrolled cards never pass under its icons (its
          // look is checked in PaperLakeTest: Robolectric's status bar has no height)
          composeTestRule
              .onNodeWithTag(C.Tag.overview_status_bar, useUnmergedTree = true)
              .assertExists()
          assertTrue("the full header, $cardTag", header.height >= 210.dp)
          assertTrue(
              "the card starts on the header, $cardTag",
              card.top > header.top && card.top < header.bottom,
          )
          assertTrue(
              "the greeting stays above the card",
              bounds(C.Tag.overview_greeting).bottom <= card.top,
          )
        }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscape_headerIsTheBand_andTheCardIsBelowIt() {
    setContent(loaded.copy(nextUp = nextUp))

    val header = bounds(C.Tag.overview_header)
    assertTrue("the band, not the 210 dp header: ${header.height}", header.height < 210.dp)
    assertTrue(bounds(C.Tag.overview_next_up).top >= header.bottom)
  }

  @Test
  fun withoutADay_nothingOverlapsTheHeader() {
    var state by mutableStateOf(OverviewUiState(now = morning))
    composeTestRule.setContent { OverviewContent(state, {}, {}, {}, {}) }

    listOf(
            OverviewUiState(now = morning) to C.Tag.overview_loading,
            loaded.copy(hasError = true) to C.Tag.overview_error,
        )
        .forEach { (shown, tag) ->
          state = shown
          composeTestRule.waitForIdle()
          assertTrue(tag, bounds(tag).top >= bounds(C.Tag.overview_header).bottom)
        }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w360dp-h640dp", fontScale = 2f)
  fun caregiverAt200Percent_aRowsTimeGoesAboveItsTitle_andEverythingCanBeScrolledToWhole() {
    val med = entry("med", 8, TodayItemStatus.DONE, TodayItemKind.MEDICATION)
    setCaregiverDay(
        loaded.copy(
            nextAppointment = appointment,
            todayEntries = listOf(med),
            sharedSections = setOf(CarePermission.SYMPTOMS),
        )
    )

    val row = C.Tag.overviewTodayItem("med")
    composeTestRule.onNodeWithTag(row).performScrollTo()
    fun textIn(text: String) =
        composeTestRule
            .onNode(hasText(text) and hasAnyAncestor(hasTestTag(row)), useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
    assertTrue("08:00 above its title", textIn("8:00 AM").bottom <= textIn(med.title).top)
    listOf(
            C.Tag.overview_whose_care,
            C.Tag.overview_next_appointment,
            row,
            C.Tag.overview_see_planning,
            C.Tag.overview_shortcut_symptoms,
        )
        .forEach { composeTestRule.onNodeWithTag(it).performScrollTo().assertIsFullyVisible() }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w360dp-h640dp", fontScale = 2f)
  fun patientAt200Percent_everyCardAndLinkCanBeScrolledToWhole() {
    setContent(
        loaded.copy(
            nextUp = nextUp,
            todayMedications =
                List(3) { medication("m$it").copy(name = "Dexamethasone 4 mg, long name $it") },
        )
    )
    listOf(
            C.Tag.overview_next_up,
            C.Tag.overview_next_up_planning_link,
            C.Tag.overview_planning_link,
            C.Tag.overviewMedication("m1"),
            C.Tag.overview_more_medications,
            C.Tag.overview_journal_link,
            *checkInTileTags.toTypedArray(),
        )
        .forEach { composeTestRule.onNodeWithTag(it).performScrollTo().assertIsFullyVisible() }
  }

  @Test
  fun caregiverDefaultFont_aRowsTimeIsBesideItsTitle() {
    setCaregiverDay(
        loaded.copy(todayEntries = listOf(entry("med", 8, null, TodayItemKind.MEDICATION)))
    )

    val row = C.Tag.overviewTodayItem("med")
    fun textIn(text: String) =
        composeTestRule
            .onNode(hasText(text) and hasAnyAncestor(hasTestTag(row)), useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
    val time = textIn("8:00 AM")
    val title = textIn("Title med")
    assertTrue("same line", time.top < title.bottom && title.top < time.bottom)
    assertTrue("the time first", time.right <= title.left)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun caregiverCardsAreWhite_withATonalDatePill_tilesTonal_andTheSkyFollowsTheTime_inBothThemes() {
    var dark by mutableStateOf(false)
    var now by mutableStateOf(morning)
    var empty by mutableStateOf(false)
    composeTestRule.setContent {
      OncompanionTheme(darkTheme = dark) {
        OverviewContent(
            loaded.copy(
                now = now,
                nextAppointment = appointment.takeIf { !empty },
                todayEntries =
                    if (empty) emptyList()
                    else listOf(entry("med", 8, null, TodayItemKind.MEDICATION)),
                sharedSections = setOf(CarePermission.SYMPTOMS),
            ),
            {},
            {},
            {},
            {},
            caregiverOf = "Anne",
        )
      }
    }

    listOf(
            Triple(false, SurfaceContainerLowestLight, PrimaryContainerLight) to LightLakeColors,
            Triple(true, SurfaceContainerLowestDark, PrimaryContainerDark) to DarkLakeColors,
        )
        .forEach { (colors, lake) ->
          val (isDark, card, tile) = colors
          dark = isDark
          listOf(morning to lake.dawn.top, morning.withHour(20) to lake.dusk.top).forEach {
              (time, sky) ->
            now = time
            composeTestRule.waitForIdle()
            val header = composeTestRule.onNodeWithTag(C.Tag.overview_header)
            assertSameColor("sky at ${time.hour}h, dark=$isDark", sky, header.colorAt(4.dp, 4.dp))
          }
          // In the cards' side padding, away from the text and the rounded corners
          val next = composeTestRule.onNodeWithTag(C.Tag.overview_next_appointment)
          assertSameColor("appointment card, dark=$isDark", card, next.colorAt(8.dp, 60.dp))
          // In the pill, in the gap between its clock and "Tomorrow, ..."
          val cardBounds = bounds(C.Tag.overview_next_appointment)
          val date =
              composeTestRule
                  .onNode(
                      hasText("Tomorrow, Oct 4, 2026 · 9:30 AM") and
                          hasAnyAncestor(hasTestTag(C.Tag.overview_next_appointment)),
                      useUnmergedTree = true,
                  )
                  .getUnclippedBoundsInRoot()
          assertSameColor(
              "date pill, dark=$isDark",
              tile,
              next.colorAt(
                  date.left - cardBounds.left - 2.dp,
                  (date.top + date.bottom) / 2 - cardBounds.top,
              ),
          )
          val list = composeTestRule.onNodeWithTag(C.Tag.overview_today_list)
          assertSameColor("today list, dark=$isDark", card, list.colorAt(8.dp, 30.dp))
          val symptoms =
              composeTestRule.onNodeWithTag(C.Tag.overview_shortcut_symptoms).performScrollTo()
          assertSameColor("tile, dark=$isDark", tile, symptoms.colorAt(8.dp, 36.dp))

          // The empty cards are the same white cards
          empty = true
          composeTestRule.waitForIdle()
          val noAppointment = composeTestRule.onNodeWithTag(C.Tag.overview_no_appointment)
          assertSameColor("empty card, dark=$isDark", card, noAppointment.colorAt(8.dp, 60.dp))
          val nothingToday =
              composeTestRule.onNodeWithTag(C.Tag.overview_today_empty).performScrollTo()
          assertSameColor("nothing today, dark=$isDark", card, nothingToday.colorAt(4.dp, 4.dp))
          empty = false
        }
  }

  @Test
  fun phoneRotated_theDayIsStillShown() {
    val checkUp =
        PlanningItem(
            PlanningSource.Appointment("check-up"),
            PlanningTiming.Timed(appointment.dateTime.toInstant(ZoneOffset.UTC)),
            appointment.title,
            subtitle = appointment.place,
        )
    val viewModel =
        OverviewViewModel(
            authRepository = FakeAuthRepository(),
            profileRepository = FakeUserProfileRepository(),
            observePlanning =
                ownPlanning(FakePlanningRepository().apply { items.value = listOf(checkUp) }),
            clock = clockAt(morning),
            zoneId = ZoneOffset.UTC,
        )
    val show = {
      composeTestRule.activity.setContent {
        OverviewScreen(
            navigationActions =
                RecordingNavigationActions(TestNavHostController(LocalContext.current)),
            viewModel = viewModel,
        )
      }
    }
    composeTestRule.runOnUiThread(show)
    composeTestRule.onNodeWithTag(C.Tag.overview_next_up).assertIsDisplayed()

    // Rotating recreates the activity; the Overview's ViewModel survives it
    composeTestRule.activityRule.scenario.recreate()
    composeTestRule.runOnUiThread(show)

    composeTestRule.onNodeWithTag(C.Tag.overview_header).assertIsDisplayed()
    composeTestRule.assertTextInside(appointment.title, C.Tag.overview_next_up)
  }

  @Test
  fun phoneRotated_theDosesTickedAreStillShown() {
    val auth =
        FakeAuthRepository(onSignIn = { AuthUser(uid = "patient", displayName = "Alex") }).also {
          runBlocking { it.signInWithGoogle("token") }
        }
    val viewModel =
        OverviewViewModel(
            authRepository = auth,
            profileRepository = FakeUserProfileRepository(),
            observePlanning =
                ownPlanning(
                    FakePlanningRepository().apply {
                      items.value =
                          listOf(
                              PlanningItem(
                                  PlanningSource.Medication("prescription", "ondansetron"),
                                  PlanningTiming.DateOnly(morning.toLocalDate()),
                                  "Ondansetron",
                                  frequency = "3 times a day",
                              )
                          )
                    }
                ),
            clock = clockAt(morning),
            zoneId = ZoneOffset.UTC,
            takenDosesRepository = FakeTakenDosesRepository(),
            symptomRepository = FakeSymptomRepository(),
        )
    val show = {
      composeTestRule.activity.setContent {
        OverviewScreen(
            navigationActions =
                RecordingNavigationActions(TestNavHostController(LocalContext.current)),
            viewModel = viewModel,
        )
      }
    }
    composeTestRule.runOnUiThread(show)
    val key = viewModel.uiState.value.todayMedications.single().key
    composeTestRule
        .onNodeWithTag(C.Tag.overviewDoseButton(key), useUnmergedTree = true)
        .performScrollTo()
        .performClick()

    composeTestRule.activityRule.scenario.recreate()
    composeTestRule.runOnUiThread(show)

    composeTestRule
        .onNode(
            hasText("1 of 3") and hasAnyAncestor(hasTestTag(C.Tag.overviewMedication(key))),
            useUnmergedTree = true,
        )
        .performScrollTo()
        .assertIsDisplayed()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun thePatientsPageIsStone_andACaregiversKeepsTheBackground() {
    var dark by mutableStateOf(false)
    var caregiverOf by mutableStateOf<String?>(null)
    composeTestRule.setContent {
      OncompanionTheme(darkTheme = dark) {
        OverviewContent(loaded, {}, {}, {}, {}, caregiverOf = caregiverOf)
      }
    }
    // (dark, caregiver of) to the page's color, in the side margin at the bottom of the screen
    listOf(
            Triple(false, null, StonePageLight),
            Triple(true, null, StonePageDark),
            Triple(false, "Anne", SurfaceLight),
            Triple(true, "Anne", SurfaceDark),
        )
        .forEach { (isDark, caregiver, page) ->
          dark = isDark
          caregiverOf = caregiver
          composeTestRule.waitForIdle()
          val screen = composeTestRule.onNodeWithTag(C.Tag.overview_screen)
          val height =
              with(composeTestRule.density) { screen.fetchSemanticsNode().size.height.toDp() }
          assertSameColor(
              "dark=$isDark, caregiver of $caregiver",
              page,
              screen.colorAt(4.dp, height - 4.dp),
          )
        }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun patientCardsUseTheStonePalette_inBothThemes() {
    var dark by mutableStateOf(false)
    var state by mutableStateOf(loaded)
    composeTestRule.setContent {
      OncompanionTheme(darkTheme = dark) { OverviewContent(state, {}, {}, {}, {}) }
    }
    // At night the check-in dock is lighter than the other cards (design: M3, "Home · Dusk")
    listOf(
            Triple(false, StoneCardLight, StoneDockLight),
            Triple(true, StoneCardDark, StoneDockDark),
        )
        .forEach { (isDark, card, dock) ->
          dark = isDark
          listOf(
                  loaded.copy(nextUp = nextUp, todayMedications = listOf(medication("a"))) to
                      listOf(
                          C.Tag.overview_next_up to card,
                          C.Tag.overview_medications to card,
                          C.Tag.overview_check_in to dock,
                      ),
                  loaded to listOf(C.Tag.overview_nothing_planned to card),
              )
              .forEach { (shown, cards) ->
                state = shown
                composeTestRule.waitForIdle()
                cards.forEach { (tag, color) ->
                  // In the card's bottom-left corner padding, away from the badge and the text
                  val node = composeTestRule.onNodeWithTag(tag).performScrollTo()
                  val height = node.fetchSemanticsNode().size.height
                  val y = with(composeTestRule.density) { height.toDp() } - 6.dp
                  assertSameColor("$tag, dark=$isDark", color, node.colorAt(24.dp, y))
                }
              }
        }
  }

  // ----- "Your circle" button -----

  private val waitingPrescription =
      Prescription(
          id = "p1",
          prescribedBy = "Dr. Martin",
          prescribedOn = morning.toLocalDate(),
          medications =
              listOf(
                  Medication(
                      id = "p1-0",
                      prescriptionId = "p1",
                      name = "Ondansetron",
                      startDate = morning.toLocalDate(),
                  )
              ),
          confirmation = PrescriptionConfirmation.PENDING,
      )

  @Test
  fun theCircleButton_showsTheCirclesBadge_andAsksToOpenTheSheet_forThePatientOnly() {
    var opened = 0
    var caregiverOf by mutableStateOf<String?>(null)
    composeTestRule.setContent {
      OverviewContent(
          uiState = loaded,
          onShortcutClick = {},
          onOpenPlanning = {},
          onOpenAppointment = {},
          onRetry = {},
          caregiverOf = caregiverOf,
          circleButton = CareCircleButtonState(newsKey = "n1"),
          onOpenCircle = { opened++ },
      )
    }
    composeTestRule
        .onNodeWithTag(C.Tag.circle_button)
        .assertContentDescriptionEquals(context.getString(R.string.circle_button_new))
        .performClick()
    assertEquals(1, opened)

    // A caregiver's Overview has no "Your circle" button (it would open something else for them)
    caregiverOf = "Anne"
    composeTestRule.onNodeWithTag(C.Tag.circle_button).assertDoesNotExist()
  }

  @Test
  fun tappingTheCircleButton_opensTheSheet_whoseLinksOpenTheirScreens_andCloseIt() {
    val navigation = setOverviewScreen(circle = circle(added = listOf(waitingPrescription)))
    // Marc's prescription isn't seen yet: the dot
    composeTestRule
        .onNodeWithTag(C.Tag.circle_button)
        .assertContentDescriptionEquals(context.getString(R.string.circle_button_new))
        .performClick()

    val card = CircleNotification.idOf(NotificationKind.PRESCRIPTION_ADDED, "p1")
    composeTestRule.onNodeWithTag(C.Tag.circleSheetOpen(card)).performScrollTo().performClick()
    assertEquals(listOf(Screen.prescriptionEdit("p1")), navigation.openedRoutes)
    composeTestRule.onNodeWithTag(C.Tag.circle_sheet).assertDoesNotExist()

    composeTestRule.onNodeWithTag(C.Tag.circle_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.circle_sheet_manage).performClick()
    assertEquals(Screen.CARE_CIRCLE, navigation.openedRoutes.last())
    composeTestRule.onNodeWithTag(C.Tag.circle_sheet).assertDoesNotExist()
  }

  @Test
  @Config(qualifiers = "w360dp-h640dp")
  fun circleSheet_opensAsTallAsItsContent_soAllOfItShows() {
    // More than half the screen, less than all of it: half open would cut the last cards
    val added = listOf("p1", "p2").map { id -> waitingPrescription.copy(id = id) }
    val members = listOf("Marc", "Léa", "Paul").map { CareCircleMember(it.lowercase(), it) }
    setOverviewScreen(circle = circle(added = added, members = members))
    composeTestRule.onNodeWithTag(C.Tag.circle_button).performClick()

    added.forEach {
      val card = CircleNotification.idOf(NotificationKind.PRESCRIPTION_ADDED, it.id)
      composeTestRule.onNodeWithTag(C.Tag.circleSheetOpen(card)).assertIsDisplayed()
    }
  }

  @Test
  @Config(qualifiers = "w320dp-h640dp")
  fun aLongCircleSheet_opensToTheTop_andScrollsToItsEnd_withoutMoving() {
    // More cards than the screen holds, on a small phone
    val added = (1..6).map { waitingPrescription.copy(id = "p$it") }
    setOverviewScreen(circle = circle(added = added))
    composeTestRule.onNodeWithTag(C.Tag.circle_button).performClick()
    val sheet = composeTestRule.onNodeWithTag(C.Tag.circle_sheet)
    val top = sheet.getUnclippedBoundsInRoot().top

    val last = CircleNotification.idOf(NotificationKind.PRESCRIPTION_ADDED, "p6")
    composeTestRule.onNodeWithTag(C.Tag.circleSheetOpen(last)).assertIsNotDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.circleSheetOpen(last)).performScrollTo().assertIsDisplayed()
    // At its end, a swipe up moves neither the sheet nor its content
    sheet.performTouchInput { swipeUp() }
    composeTestRule.waitForIdle()
    assertEquals(top, sheet.getUnclippedBoundsInRoot().top)
    composeTestRule.onNodeWithTag(C.Tag.circleSheetOpen(last)).assertIsDisplayed()
  }

  @Test
  fun nobodyInTheCircle_theButtonOffersToAdd_andAddSomeoneOpensTheFormOverTheCircle() {
    val navigation = setOverviewScreen(circle = circle(members = emptyList()))
    composeTestRule
        .onNodeWithTag(C.Tag.circle_button)
        .assertContentDescriptionEquals(context.getString(R.string.circle_button_add))
        .performClick()

    composeTestRule.onNodeWithTag(C.Tag.circle_sheet_add_someone).performScrollTo().performClick()
    // Over the Care circle page, so Back from the invite code shows them waiting to join
    assertEquals(listOf(Screen.CARE_CIRCLE, Screen.CARE_CIRCLE_ADD), navigation.openedRoutes)
    composeTestRule.onNodeWithTag(C.Tag.circle_sheet).assertDoesNotExist()
  }

  // ----- The patient's boat on the lake -----

  private fun lakeBoat() =
      composeTestRule.onNodeWithTag(C.Tag.overview_lake_boat, useUnmergedTree = true)

  /** A point well inside the boat's sail. These tests use the default color scheme. */
  private fun sailColor() = lakeBoat().colorAt(15.dp, 24.dp)

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w390dp-h874dp")
  fun theLakeBoat_isGreyWhileNobodyJoined_onTheWaterClearOfTheButtons_andIsOnlyDecoration() {
    setOverviewScreen(circle = circle(members = emptyList()))

    assertSameColor(
        "grey while nobody joined",
        lightColorScheme().surfaceContainerLowest,
        sailColor(),
    )
    lakeBoat()
        .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
        .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
    val boat = lakeBoat().getBoundsInRoot()
    val button = composeTestRule.onNodeWithTag(C.Tag.circle_button).getBoundsInRoot()
    val header = composeTestRule.onNodeWithTag(C.Tag.overview_header).getBoundsInRoot()
    assertTrue("below the buttons", boat.top >= button.bottom)
    assertTrue("on the right", boat.left > button.left)
    // The first card reaches 42 dp up over the header
    assertTrue("above the card", boat.bottom <= header.bottom - 42.dp)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w390dp-h874dp")
  fun theLakeBoat_isWarmOnceSomeoneJoined() {
    setOverviewScreen(circle = circle(members = listOf(CareCircleMember("marc", "Marc"))))

    assertSameColor(
        "warm once Marc joined",
        lightColorScheme().secondaryContainer,
        sailColor(),
    )
  }

  @Test
  fun theLakeBoat_isThePatientsOnly_andNoneWhileTheCircleIsUnknown() {
    var caregiverOf by mutableStateOf<String?>(null)
    var boat by mutableStateOf<BoatTone?>(BoatTone.DAWN)
    composeTestRule.setContent {
      OverviewContent(
          uiState = loaded,
          onShortcutClick = {},
          onOpenPlanning = {},
          onOpenAppointment = {},
          onRetry = {},
          caregiverOf = caregiverOf,
          lakeBoat = boat,
      )
    }
    lakeBoat().assertExists()

    caregiverOf = "Anne"
    lakeBoat().assertDoesNotExist()

    caregiverOf = null
    boat = null
    lakeBoat().assertDoesNotExist()
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun theLakeBoat_isNotOnTheBand() {
    setOverviewScreen()

    composeTestRule.onNodeWithTag(C.Tag.circle_button).assertExists()
    lakeBoat().assertDoesNotExist()
  }

  @Test
  @Config(qualifiers = "w360dp-h640dp", fontScale = 2f)
  fun theLakeBoat_isNotOnTheBand_withLargeFont() = theLakeBoat_isNotOnTheBand()

  @Test
  fun anOpenSheet_staysOpen_whenTheScreenIsRecreated() {
    val viewModel =
        OverviewViewModel(
            authRepository = FakeAuthRepository(),
            profileRepository = FakeUserProfileRepository(),
            observePlanning = ownPlanning(FakePlanningRepository()),
            clock = clockAt(morning),
            zoneId = ZoneOffset.UTC,
        )
    val circle = circle()
    val restoration = StateRestorationTester(composeTestRule)
    restoration.setContent {
      OverviewScreen(
          navigationActions = NavigationActions(TestNavHostController(LocalContext.current)),
          viewModel = viewModel,
          circle = circle,
      )
    }
    composeTestRule.onNodeWithTag(C.Tag.circle_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.circle_sheet).assertIsDisplayed()

    restoration.emulateSavedInstanceStateRestore()
    composeTestRule.onNodeWithTag(C.Tag.circle_sheet).assertIsDisplayed()
  }

  // ----- Fitting the screen -----

  /** The patient's Overview over an 80 dp bar, as the app's bottom navigation. */
  private fun setFitted(state: OverviewUiState, caregiverOf: String? = null) =
      setFitted(mutableStateOf(state), caregiverOf)

  /** The same, showing what [state] holds, which the test can change. */
  private fun setFitted(state: MutableState<OverviewUiState>, caregiverOf: String? = null) {
    composeTestRule.setContent {
      OverviewContent(
          uiState = state.value,
          onShortcutClick = {},
          onOpenPlanning = {},
          onOpenAppointment = {},
          onRetry = {},
          caregiverOf = caregiverOf,
          bottomBar = { Box(Modifier.fillMaxWidth().height(80.dp).testTag("bar")) },
      )
    }
  }

  @Test
  @Config(qualifiers = "w390dp-h844dp")
  fun aShortDay_endsOnTheNavBar_withOpenWaterAbove() {
    // Whatever the day shows, the check-in is the last card: it ends one margin above the bar
    val days =
        mapOf(
            "nothing planned" to loaded,
            "loading" to loaded.copy(isLoading = true),
            "error" to loaded.copy(hasError = true),
        )
    val shown = mutableStateOf(loaded)
    setFitted(shown)
    days.forEach { (name, state) ->
      shown.value = state
      composeTestRule.waitForIdle()
      val gap = bounds("bar").top - bounds(C.Tag.overview_check_in).bottom
      assertEquals("$name: gap above the bar", Spacing.lg.value, gap.value, 1f)
      composeTestRule
          .onNodeWithTag(C.Tag.paper_lake_open_water, useUnmergedTree = true)
          .assertExists("$name: the lake opens up")
    }
  }

  @Test
  @Config(qualifiers = "w390dp-h640dp")
  fun aLongDay_keepsTheHeadersHeight_andScrolls() {
    setFitted(
        loaded.copy(
            nextUp = nextUp,
            todayMedications = listOf(medication("a"), medication("b")),
            canSpeak = true,
        )
    )

    assertEquals(210f, bounds(C.Tag.overview_header).height.value, 1f)
    composeTestRule
        .onNodeWithTag(C.Tag.paper_lake_open_water, useUnmergedTree = true)
        .assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.overview_speak).assertIsNotDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.overview_speak).performScrollTo().assertIsDisplayed()
  }

  @Test
  @Config(qualifiers = "w390dp-h2000dp", fontScale = 2f)
  fun theBand_doesNotGrow_evenWithRoomLeft() {
    // A large font gives the band; this tall screen leaves room it must not take
    setFitted(loaded)

    composeTestRule
        .onNodeWithTag(C.Tag.paper_lake_open_water, useUnmergedTree = true)
        .assertDoesNotExist()
    // As tall as its text, far from the room left on this screen
    val height = bounds(C.Tag.overview_header).height.value
    assertTrue("band $height dp", height < 200f)
  }

  @Test
  @Config(qualifiers = "w390dp-h844dp")
  fun aCaregiversDay_keepsTheHeadersHeight() {
    setFitted(loaded, caregiverOf = "Anne")

    assertEquals(210f, bounds(C.Tag.overview_header).height.value, 1f)
  }
}
