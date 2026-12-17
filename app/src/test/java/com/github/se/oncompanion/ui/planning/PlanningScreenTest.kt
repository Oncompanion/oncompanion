// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.planning

import android.content.Context
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.planning.PlanningItem
import com.github.se.oncompanion.model.planning.PlanningSource
import com.github.se.oncompanion.model.planning.PlanningTiming
import com.github.se.oncompanion.model.settings.DateFormatPreference
import com.github.se.oncompanion.model.settings.DeviceSettings
import com.github.se.oncompanion.model.settings.FakeSettingsRepository
import com.github.se.oncompanion.model.settings.TimeFormatPreference
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertIsWholeOnOneLine
import com.github.se.oncompanion.ui.theme.AppAppearanceRoot
import com.github.se.oncompanion.ui.theme.AppAppearanceViewModel
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of [PlanningScreen]. */
@RunWith(RobolectricTestRunner::class)
class PlanningScreenTest {
  @get:Rule val compose = createComposeRule()
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val date = LocalDate.of(2026, 10, 2)
  private val zone = ZoneId.of("Europe/Zurich")
  private val item =
      PlanningItem(
          PlanningSource.Appointment("test"),
          PlanningTiming.Timed(date.atTime(9, 0).atZone(zone).toInstant()),
          "Doctor consultation",
          "Room 3",
      )

  private fun render(
      state: PlanningUiState,
      onDate: (LocalDate) -> Unit = {},
      onAdd: (LocalDate) -> Unit = {},
      onItem: (PlanningItem) -> Unit = {},
      onRetry: () -> Unit = {},
      previous: () -> Unit = {},
      next: () -> Unit = {},
      today: () -> Unit = {},
      fontScale: Float = 1f,
      canOpen: (PlanningItem) -> Boolean = { true },
  ) {
    compose.setContent {
      CompositionLocalProvider(
          LocalDensity provides Density(LocalDensity.current.density, fontScale)
      ) {
        OncompanionTheme {
          PlanningContent(
              state,
              date,
              zone,
              PlanningActions(onDate, previous, next, today, onRetry, onAdd, onItem, canOpen),
              now = date.atTime(12, 0).atZone(zone).toInstant(),
          )
        }
      }
    }
  }

  private fun state(
      items: List<PlanningItem> = emptyList(),
      loading: Boolean = false,
      error: Boolean = false,
  ) =
      PlanningUiState(
          date,
          untimedItems = items.filter { it.timing is PlanningTiming.DateOnly },
          scheduledItems = items.filter { it.timing is PlanningTiming.Timed },
          isLoading = loading,
          hasError = error,
      )

  @Test
  @Config(qualifiers = "fr-rCH")
  fun planningShowsFrenchLabelsWithoutChangingTheAppointmentTitle() {
    render(state(items = listOf(item)))
    compose.onNodeWithText("Octobre 2026").assertIsDisplayed()
    compose.onNodeWithText("Planifié").assertIsDisplayed()
    compose.onNodeWithText(item.title).assertIsDisplayed()
  }

  @Test
  fun emptyStateAndDates() {
    render(state())
    compose.onNodeWithText("Planning").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_heading).assertTextEquals("Today — Oct 2, 2026")
    compose.onNodeWithTag(C.Tag.planning_empty).assertIsDisplayed()
    compose
        .onNodeWithTag(C.Tag.planningDay(date.toString()))
        .assertIsSelected()
        .assertContentDescriptionEquals("Oct 2, 2026, Today")
    compose
        .onNodeWithTag(C.Tag.planningDay(date.minusDays(1).toString()))
        .assertContentDescriptionEquals("Oct 1, 2026")
    compose.onNodeWithText("02", useUnmergedTree = true).assertExists()
  }

  @Test
  @Config(qualifiers = "en-rUS")
  fun savedFormatsUpdatePlanningWithoutChangingTheSelectedDay() {
    val settings =
        FakeSettingsRepository(
            DeviceSettings(
                dateFormat = DateFormatPreference.DAY_MONTH_YEAR,
                timeFormat = TimeFormatPreference.TWELVE_HOUR,
            ),
        )
    val root = AppAppearanceViewModel(settings)
    try {
      compose.setContent {
        AppAppearanceRoot(LocalActivity.current as ComponentActivity, root) {
          PlanningContent(
              state(items = listOf(item)),
              date,
              zone,
              PlanningActions({}, {}, {}, {}, {}),
              now = date.atTime(12, 0).atZone(zone).toInstant(),
          )
        }
      }

      val heading = compose.onNodeWithTag(C.Tag.planning_heading)
      val selected = compose.onNodeWithTag(C.Tag.planningDay(date.toString()))
      heading.assertTextEquals("Today — 02/10/2026")
      compose.onNodeWithText("9:00 AM", useUnmergedTree = true).assertIsDisplayed()
      compose.runOnIdle {
        settings.settings.value =
            DeviceSettings(
                dateFormat = DateFormatPreference.YEAR_MONTH_DAY,
                timeFormat = TimeFormatPreference.TWENTY_FOUR_HOUR,
            )
      }
      heading.assertTextEquals("Today — 2026-10-02")
      selected.assertIsSelected().assertContentDescriptionEquals("2026-10-02, Today")
      compose.onNodeWithText("09:00", useUnmergedTree = true).assertIsDisplayed()
    } finally {
      root.viewModelScope.cancel()
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w360dp-h800dp")
  fun narrowScreenShowsEveryDayAndSundayCanBeSelected() {
    var selected: LocalDate? = null
    render(state(), onDate = { selected = it }, fontScale = 1.5f)
    val weekBounds = compose.onNodeWithTag(C.Tag.planning_week).fetchSemanticsNode().boundsInRoot
    repeat(7) { offset ->
      val day = state().weekStart.plusDays(offset.toLong())
      val node = compose.onNodeWithTag(C.Tag.planningDay(day.toString()))
      node.assertIsDisplayed()
      val bounds = node.fetchSemanticsNode().boundsInRoot
      assertTrue(
          "$day must fit inside the week strip",
          bounds.left >= weekBounds.left && bounds.right <= weekBounds.right,
      )
    }
    val sunday = state().weekStart.plusDays(6)
    compose.onNodeWithTag(C.Tag.planningDay(sunday.toString())).performClick()
    assertEquals(sunday, selected)
  }

  /** At the largest font, each day's name and number stay whole, never broken inside a word. */
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w360dp-h800dp")
  fun largeFont_keepsEveryDayOfTheStripWhole() {
    render(state(), fontScale = 2f)
    repeat(7) { offset ->
      val day = state().weekStart.plusDays(offset.toLong())
      val texts =
          compose.onAllNodes(
              hasAnyAncestor(hasTestTag(C.Tag.planningDay(day.toString()))) and
                  SemanticsMatcher.keyIsDefined(SemanticsProperties.Text),
              useUnmergedTree = true,
          )
      val count = texts.fetchSemanticsNodes().size
      assertEquals("$day shows its name and number", 2, count)
      repeat(count) { texts[it].assertIsWholeOnOneLine() }
    }
  }

  /** The add button must leave the end of the week reachable at large text sizes. */
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "fr-rCH-" + LANDSCAPE_PHONE)
  fun compactFrenchCalendarKeepsSundayClearOfAddButton() {
    var selected: LocalDate? = null
    var added: LocalDate? = null
    render(state(listOf(item)), onDate = { selected = it }, onAdd = { added = it }, fontScale = 2f)

    val sunday = state().weekStart.plusDays(6)
    val sundayButton = compose.onNodeWithTag(C.Tag.planningDay(sunday.toString()))
    val addButton = compose.onNodeWithTag(C.Tag.planning_add)
    sundayButton.performScrollTo().assertIsFullyVisible()
    assertTrue(sundayButton.getBoundsInRoot().right <= addButton.getBoundsInRoot().left)
    sundayButton.performClick()
    addButton.performClick()
    assertEquals(sunday, selected)
    assertEquals(date, added)
  }

  @Test
  fun populatedRowsAndCallbacks() {
    var selected: LocalDate? = null
    var added: LocalDate? = null
    var opened: PlanningItem? = null
    render(
        state(listOf(item)),
        onDate = { selected = it },
        onAdd = { added = it },
        onItem = { opened = it },
    )
    compose.onNodeWithText("Doctor consultation").assertIsDisplayed()
    compose.onNodeWithText("Room 3").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planningItem(item.key)).performClick()
    compose.onNodeWithTag(C.Tag.planning_add).performClick()
    compose.onNodeWithTag(C.Tag.planningDay(date.minusDays(1).toString())).performClick()
    assertEquals(item, opened)
    assertEquals(date, added)
    assertEquals(date.minusDays(1), selected)
  }

  @Test
  fun loadingDoesNotShowEmpty() {
    render(state(loading = true))
    compose.onNodeWithTag(C.Tag.planning_loading).assertIsDisplayed()
    // Gray rows in the shape of the cards, not an empty day
    compose.onAllNodesWithTag(C.Tag.planning_skeleton).assertCountEquals(3)
    compose.onNodeWithTag(C.Tag.planning_empty).assertDoesNotExist()
  }

  @Test
  fun errorAndRetry() {
    var retries = 0
    render(state(error = true), onRetry = { retries++ })
    compose.onNodeWithTag(C.Tag.planning_error).assertIsDisplayed()
    compose.onNodeWithText("Couldn't load your planning.").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_error_hint).assertTextEquals("Please try again.")
    compose.onNodeWithTag(C.Tag.planning_retry).performClick()
    compose.onNodeWithTag(C.Tag.planning_empty).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.planning_skeleton).assertDoesNotExist()
    assertEquals(1, retries)
  }

  @Test
  fun cachedItemsRemainVisibleDuringRefreshAndError() {
    render(state(listOf(item.copy(subtitle = null)), loading = true, error = true))
    compose.onNodeWithText("Doctor consultation").assertIsDisplayed()
    compose.onNodeWithText("Room 3").assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.planning_loading).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_error).assertIsDisplayed()
  }

  @Test
  fun aFailedRefreshShowsItsErrorOverTheRowsOnScreen() {
    val items = (0 until 30).map { item.copy(source = PlanningSource.Appointment("item-$it")) }
    var current by mutableStateOf(state(items))
    compose.setContent {
      OncompanionTheme {
        PlanningContent(
            current,
            date,
            zone,
            PlanningActions({}, {}, {}, {}, {}),
            now = date.atTime(12, 0).atZone(zone).toInstant(),
        )
      }
    }
    val last = C.Tag.planningItem(items.last().key)
    // The rows were on screen, at the top or further down, when the refresh failed
    for (scrolled in listOf(false, true)) {
      compose.runOnIdle { current = state(items) }
      compose.onNodeWithTag(C.Tag.planning_list).performScrollToIndex(0)
      if (scrolled) compose.onNodeWithTag(C.Tag.planning_list).performScrollToNode(hasTestTag(last))
      compose.runOnIdle { current = state(items, error = true) }
      compose.onNodeWithTag(C.Tag.planning_error).assertIsFullyVisible()
    }
  }

  @Test
  fun dateNavigationCallbacks() {
    var previous = 0
    var next = 0
    var today = 0
    render(state(), previous = { previous++ }, next = { next++ }, today = { today++ })
    compose.onNodeWithTag(C.Tag.planning_previous).performClick()
    compose.onNodeWithTag(C.Tag.planning_next).performClick()
    compose.onNodeWithTag(C.Tag.planning_today).performClick()
    assertEquals(1, previous)
    assertEquals(1, next)
    assertEquals(1, today)
  }

  @Test
  fun longListCanReachLastItemWithoutMovingHeader() {
    val items = (0 until 30).map { item.copy(source = PlanningSource.Appointment("item-$it")) }
    render(state(items))
    compose
        .onNodeWithTag(C.Tag.planning_list)
        .performScrollToNode(hasTestTag(C.Tag.planningItem(items.last().key)))
    compose.onNodeWithTag(C.Tag.planningItem(items.last().key)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_heading).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_add).assertIsDisplayed()
  }

  @Test
  fun upperBoundaryDisablesNextWeekAndUnsupportedDays() {
    val last = java.time.LocalDate.of(9999, 12, 31)
    render(PlanningUiState(last, isLoading = false))
    compose.onNodeWithTag(C.Tag.planning_next).assertIsNotEnabled()
    compose
        .onNodeWithTag(C.Tag.planningDay("+10000-01-01"))
        .assertIsNotEnabled()
        .assertContentDescriptionEquals("Date outside supported range")
    compose.onNodeWithTag(C.Tag.planning_heading).assertTextEquals("Dec 31, 9999")
  }

  @Test
  fun lowerBoundaryDisablesPreviousWeek() {
    val first = java.time.LocalDate.of(1, 1, 1)
    render(PlanningUiState(first, isLoading = false))
    compose.onNodeWithTag(C.Tag.planning_previous).assertIsNotEnabled()
  }

  @Test
  fun agendaRestoresScrollAndResetsForAnotherDate() {
    val entries = (0 until 30).map { item.copy(source = PlanningSource.Appointment("item-$it")) }
    var current by mutableStateOf(state(entries))
    val restoration = StateRestorationTester(compose)
    restoration.setContent {
      OncompanionTheme {
        PlanningContent(
            current,
            date,
            zone,
            PlanningActions({}, {}, {}, {}, {}),
            now = date.atTime(12, 0).atZone(zone).toInstant(),
        )
      }
    }
    compose
        .onNodeWithTag(C.Tag.planning_list)
        .performScrollToNode(hasTestTag(C.Tag.planningItem(entries.last().key)))
    restoration.emulateSavedInstanceStateRestore()
    compose.onNodeWithTag(C.Tag.planningItem(entries.last().key)).assertIsDisplayed()
    // The switcher (fixed in portrait) still shows List, the only view there is yet
    compose.onNodeWithTag(C.Tag.planning_view_list).assertIsSelected()
    compose.runOnIdle { current = current.copy(selectedDate = date.plusDays(1)) }
    compose.onNodeWithTag(C.Tag.planningItem(entries.first().key)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planningItem(entries.last().key)).assertDoesNotExist()
  }

  @Test
  fun readOnlyAgendaDoesNotOfferAnItemAction() {
    compose.setContent {
      OncompanionTheme {
        PlanningContent(
            state(listOf(item)),
            date,
            zone,
            PlanningActions({}, {}, {}, {}, {}),
            now = date.atTime(12, 0).atZone(zone).toInstant(),
        )
      }
    }
    compose.onNodeWithTag(C.Tag.planningItem(item.key)).assertHasNoClickAction()
  }

  private fun medication(id: String = "med", frequency: String? = "Twice a day") =
      PlanningItem(
          PlanningSource.Medication("prescription", id),
          PlanningTiming.DateOnly(date),
          "Medication $id",
          frequency = frequency,
      )

  @Test
  fun mixedAgendaShowsFrequencyAndDifferentEntryTypesInOneList() {
    val med = medication()
    val event = item.copy(source = PlanningSource.Event("workshop"), title = "Support workshop")
    render(state(listOf(med, item, event)))
    compose.onNodeWithTag(C.Tag.planning_no_set_time).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_scheduled).assertIsDisplayed()
    val medRow = compose.onNodeWithTag(C.Tag.planningItem(med.key))
    medRow.assertIsDisplayed()
    // The row is read with its time: "Today" for a medication on today
    medRow.assertTextEquals("Today", "Medication med", "Frequency: Twice a day")
    compose.onNodeWithContentDescription("Medication", useUnmergedTree = true).assertExists()
    compose.onNodeWithContentDescription("Appointment", useUnmergedTree = true).assertExists()
    compose.onNodeWithContentDescription("Support event", useUnmergedTree = true).assertExists()
    val medBounds = medRow.fetchSemanticsNode().boundsInRoot
    val appointmentBounds =
        compose.onNodeWithTag(C.Tag.planningItem(item.key)).fetchSemanticsNode().boundsInRoot
    assertTrue(medBounds.bottom <= appointmentBounds.top)
  }

  @Test
  fun medicationOnlyAgendaOmitsScheduledHeadingAndHandlesMissingFrequency() {
    val entries = listOf(medication("absent", null), medication("blank", " "))
    render(state(entries))
    compose.onNodeWithTag(C.Tag.planning_no_set_time).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_scheduled).assertDoesNotExist()
    compose.onAllNodesWithText("Frequency not specified").assertCountEquals(2)
    compose.onNodeWithTag(C.Tag.planning_empty).assertDoesNotExist()
  }

  @Test
  fun eventOnlyAgendaShowsLocationAndOnlyScheduledHeading() {
    val event = item.copy(source = PlanningSource.Event("event"), title = "Workshop")
    render(state(listOf(event)))
    compose.onNodeWithTag(C.Tag.planning_no_set_time).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.planning_scheduled).assertIsDisplayed()
    compose.onNodeWithText("Workshop").assertIsDisplayed()
    compose.onNodeWithText("Room 3").assertIsDisplayed()
  }

  @Test
  fun emptyAgendaHasNeitherGroupHeading() {
    render(state())
    compose.onNodeWithText("Nothing planned for this day").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_no_set_time).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.planning_scheduled).assertDoesNotExist()
  }

  @Test
  fun medicationFrequencyIsNotParsedOrReplacedByDosage() {
    val med =
        medication(frequency = "On Mondays and Thursdays, as recorded").copy(subtitle = "1 tablet")
    render(state(listOf(med)))
    compose.onNodeWithText("Frequency: On Mondays and Thursdays, as recorded").assertIsDisplayed()
    compose.onNodeWithText("1 tablet").assertDoesNotExist()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w360dp-h800dp")
  fun mixedLongTextAgendaRemainsScrollableWithLargeText() {
    val med =
        medication(frequency = "A long frequency recorded by the user without an exact intake time")
            .copy(title = "A medication with a long recorded name")
    val event =
        item.copy(
            source = PlanningSource.Event("event"),
            title = "Support workshop with a long title",
        )
    render(state(listOf(med, item, event)), fontScale = 1.5f)
    compose
        .onNodeWithTag(C.Tag.planning_list)
        .performScrollToNode(hasTestTag(C.Tag.planningItem(event.key)))
    compose.onNodeWithTag(C.Tag.planningItem(event.key)).assertIsDisplayed()
    // At a large font the day's heading scrolls with the rows
    compose
        .onNodeWithTag(C.Tag.planning_list)
        .performScrollToNode(hasTestTag(C.Tag.planning_heading))
    compose.onNodeWithTag(C.Tag.planning_heading).assertIsDisplayed()
    compose
        .onNodeWithTag(C.Tag.planning_list)
        .performScrollToNode(hasTestTag(C.Tag.planningItem(med.key)))
    compose
        .onNodeWithText(
            "Frequency: A long frequency recorded by the user without an exact intake time"
        )
        .assertIsDisplayed()
  }

  private fun checkTimeFormat(setting: String, expected: String) {
    val original = Settings.System.getString(context.contentResolver, Settings.System.TIME_12_24)
    try {
      Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, setting)
      render(state(listOf(item)))
      compose.onNodeWithText(expected).assertIsDisplayed()
    } finally {
      Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, original)
    }
  }

  @Test fun displays24HourTime() = checkTimeFormat("24", "09:00")

  @Test fun displays12HourTime() = checkTimeFormat("12", "9:00 AM")

  /** Unsupported source types have no misleading clickable accessibility action. */
  @Test
  fun onlySupportedItemsAreClickable() {
    val med = medication()
    val event = item.copy(source = PlanningSource.Event("event"), title = "Event")
    var opened: PlanningItem? = null
    render(
        state(listOf(item, med, event)),
        onItem = { opened = it },
        canOpen = { it.source is PlanningSource.Appointment },
    )
    compose.onNodeWithTag(C.Tag.planningItem(med.key)).assertHasNoClickAction()
    compose.onNodeWithTag(C.Tag.planningItem(event.key)).assertHasNoClickAction()
    compose.onNodeWithTag(C.Tag.planningItem(item.key)).assertHasClickAction().performClick()
    assertEquals(item, opened)
  }

  /** Each source opens its own detail with the original identifiers. */
  @Test
  fun openingAnItemRoutesItToItsOwner() {
    val opened = mutableListOf<String>()
    val open = { planned: PlanningItem ->
      openPlanningItem(
          planned,
          { opened += "appointment:$it" },
          { opened += "event:$it" },
          { p, m -> opened += "medication:$p:$m" },
      )
    }

    open(item.copy(source = PlanningSource.Appointment("a")))
    open(item.copy(source = PlanningSource.Event("e")))
    open(medication())

    assertEquals(listOf("appointment:a", "event:e", "medication:prescription:med"), opened)
  }

  // ----- Caregiver mode -----

  private fun renderCaregiver(
      state: PlanningUiState,
      fontScale: Float = 1f,
      bottomBar: @Composable () -> Unit = {},
      onBack: (() -> Unit)? = null,
  ) {
    compose.setContent {
      CompositionLocalProvider(
          LocalDensity provides Density(LocalDensity.current.density, fontScale)
      ) {
        OncompanionTheme {
          PlanningContent(
              state,
              date,
              zone,
              PlanningActions({}, {}, {}, {}, {}),
              bottomBar = bottomBar,
              caregiverOf = "Anne",
              onBack = onBack,
              now = date.atTime(12, 0).atZone(zone).toInstant(),
          )
        }
      }
    }
  }

  @Test
  fun caregiver_planningNotShared_saysSo_insteadOfAnEmptyDay() {
    renderCaregiver(state().copy(isNotShared = true))

    // Under the patient's title, without the note about what is shared
    compose.onNodeWithText("Anne's planning").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_shared_only).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.not_shared).assertIsDisplayed()
    compose.onNodeWithText("Anne doesn't share Planning with you").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_empty).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.planning_list).assertDoesNotExist()
  }

  @Test
  fun caregiver_planningError_namesThePatient() {
    renderCaregiver(state(error = true))

    compose.onNodeWithText("Couldn't load Anne's planning.").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_retry).assertIsDisplayed()
  }

  @Test
  fun caregiver_planningPage_isTitledForThePatient_andItsArrowGoesBack() {
    var backs = 0
    renderCaregiver(state(), onBack = { backs++ })

    compose.onNodeWithText("Anne's planning").assertIsDisplayed()
    // The top bar says whose planning it is, so the day's "Planning" headline is left out
    compose.onNodeWithText(context.getString(R.string.planning_title)).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.planning_back).performClick()
    compose.runOnIdle { assertEquals(1, backs) }
  }

  @Test
  fun planningTab_hasItsHeadline_andNoBackArrow() {
    render(state())

    compose.onNodeWithText("Planning").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_back).assertDoesNotExist()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun caregiver_planningPage_titleAndArrowFitInLandscape_atDoubleFontSize() {
    renderCaregiver(state(), fontScale = 2f, onBack = {})

    compose.onNodeWithText("Anne's planning").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_back).assertIsFullyVisible()
  }

  @Test
  fun caregiver_planningShared_showsTheDayAsUsual() {
    renderCaregiver(state())

    compose.onNodeWithTag(C.Tag.planning_empty).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.not_shared).assertDoesNotExist()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun caregiver_planningNotShared_isFullyVisibleInLandscape() {
    renderCaregiver(state().copy(isNotShared = true))

    compose.onNodeWithTag(C.Tag.not_shared).performScrollTo().assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w320dp-h500dp-port-xhdpi")
  fun caregiver_planningNotShared_scrollsWithCalendarAtLargeFont() {
    renderCaregiver(
        state().copy(isNotShared = true),
        fontScale = 2f,
        bottomBar = { Spacer(Modifier.height(200.dp)) },
    )

    val calendar = compose.onNodeWithTag(C.Tag.planning_week)
    val message = compose.onNodeWithTag(C.Tag.not_shared).fetchSemanticsNode()
    assertTrue(
        "Message should start clipped below the calendar: ${message.boundsInRoot} vs ${message.size}",
        message.boundsInRoot.height < message.size.height,
    )

    // The whole message is taller than the agenda, so scroll its last text into view.
    compose
        .onNodeWithText("Only they can choose what you see.")
        .performScrollTo()
        .assertIsFullyVisible()
    calendar.performScrollTo().assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w320dp-h500dp-port-xhdpi")
  fun caregiver_planningNotShared_scrollsWithCalendarAt180Percent() {
    renderCaregiver(
        state().copy(isNotShared = true),
        fontScale = 1.8f,
        bottomBar = { Spacer(Modifier.height(200.dp)) },
    )

    val calendar = compose.onNodeWithTag(C.Tag.planning_week)
    val message = compose.onNodeWithTag(C.Tag.not_shared).fetchSemanticsNode()
    assertTrue(
        "Message should start clipped below the calendar: ${message.boundsInRoot} vs ${message.size}",
        message.boundsInRoot.height < message.size.height,
    )

    // The whole message is taller than the agenda, so scroll its last text into view.
    compose
        .onNodeWithText("Only they can choose what you see.")
        .performScrollTo()
        .assertIsFullyVisible()
    calendar.performScrollTo().assertIsFullyVisible()
  }

  @Test
  fun emptyDay_saysNothingShared_onlyToACaregiverWhoDoesntSeeEverySection() {
    val nothingPlanned = context.getString(R.string.planning_empty)
    val nothingShared = context.getString(R.string.planning_empty_shared)
    val noEvents = context.getString(R.string.not_shared_events, "Anne")
    val noMedications = context.getString(R.string.not_shared_medications, "Anne")
    val neither = context.getString(R.string.not_shared_medications_events, "Anne")
    // Who looks, what the patient hides, then the title and the line under it
    val cases =
        listOf(
            Triple(null, setOf(CarePermission.EVENTS), nothingPlanned to null),
            Triple("Anne", emptySet(), nothingPlanned to null),
            // Symptoms aren't part of the planning: the day is still known to be free
            Triple("Anne", setOf(CarePermission.SYMPTOMS), nothingPlanned to null),
            Triple(
                "Anne",
                setOf(CarePermission.EVENTS),
                nothingShared to noEvents,
            ),
            Triple(
                "Anne",
                setOf(CarePermission.PRESCRIPTIONS),
                nothingShared to noMedications,
            ),
            Triple(
                "Anne",
                setOf(CarePermission.PRESCRIPTIONS, CarePermission.EVENTS),
                nothingShared to neither,
            ),
        )
    var case by mutableStateOf(cases.first())
    compose.setContent {
      OncompanionTheme {
        PlanningContent(
            state().copy(hiddenSections = case.second),
            date,
            zone,
            PlanningActions({}, {}, {}, {}, {}),
            caregiverOf = case.first,
            now = date.atTime(12, 0).atZone(zone).toInstant(),
        )
      }
    }
    for (next in cases) {
      case = next
      val (title, line) = next.third
      compose.onNodeWithTag(C.Tag.planning_empty).assertIsDisplayed()
      compose.onNodeWithText(title).assertIsDisplayed()
      compose
          .onNodeWithText(if (title == nothingPlanned) nothingShared else nothingPlanned)
          .assertDoesNotExist()
      for (hidden in listOf(noEvents, noMedications, neither)) {
        val node = compose.onNodeWithText(hidden)
        if (hidden == line) node.assertIsDisplayed() else node.assertDoesNotExist()
      }
    }
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun caregiver_nothingShared_isFullyVisibleInLandscape_atDoubleFontSize() {
    renderCaregiver(
        state().copy(hiddenSections = setOf(CarePermission.PRESCRIPTIONS, CarePermission.EVENTS)),
        fontScale = 2f,
    )

    compose.onNodeWithText("Nothing shared for this day").performScrollTo().assertIsFullyVisible()
    compose
        .onNodeWithText("Anne doesn't share their medications or events.")
        .performScrollTo()
        .assertIsFullyVisible()
  }

  // ----- A caregiver adding appointments -----

  @Test
  fun add_isHidden_whenTheCaregiverMayNotAdd() {
    // An add action is given, but the state says it can't be used
    render(state().copy(canAdd = false))
    compose.onNodeWithTag(C.Tag.planning_add).assertDoesNotExist()
  }

  @Test
  fun appointmentAddedByACaregiver_saysWhoAddedIt() {
    render(state(listOf(item.copy(addedBy = "sam", addedByName = "Sam"))))

    compose
        .onNodeWithTag(C.Tag.planningItem(item.key))
        .assertTextContains("Room 3", substring = true)
        .assertTextContains("Added by Sam", substring = true)
  }

  // ----- A prescription a caregiver added, not confirmed yet -----

  @Test
  fun medicationOfAnUnconfirmedPrescription_saysItIsNotConfirmed() {
    val pending =
        medication("pending").copy(addedBy = "sam", addedByName = "Sam", isConfirmed = false)
    val confirmed = medication("confirmed").copy(addedBy = "sam", addedByName = "Sam")
    render(state(listOf(pending, confirmed)))

    compose
        .onNodeWithTag(C.Tag.planningItem(pending.key))
        .assertTextContains("Added by Sam · Not confirmed", substring = true)
    compose
        .onNodeWithTag(C.Tag.planningItem(confirmed.key))
        .assertTextContains("Added by Sam", substring = true)
        .assert(
            !hasText(context.getString(R.string.added_by_not_confirmed, "Sam"), substring = true)
        )
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun medicationOfAnUnconfirmedPrescription_isFullyVisibleInLandscape() {
    val pending =
        medication("pending").copy(addedBy = "sam", addedByName = "Sam", isConfirmed = false)
    render(state(listOf(pending)))
    compose.onNodeWithTag(C.Tag.planningItem(pending.key)).performScrollTo().assertIsFullyVisible()
  }

  /** Optional location and attribution independently control the row's supporting content. */
  @Test
  fun appointmentSupportingContent_handlesEveryNullableCombination() {
    val cases = listOf(null to null, "Room 3" to null, null to "Sam", "Room 3" to "Sam")
    val rows = cases.mapIndexed { index, (location, author) ->
      item.copy(
          source = PlanningSource.Appointment("optional-$index"),
          subtitle = location,
          addedByName = author,
      )
    }
    render(state(rows))
    for ((index, values) in cases.withIndex()) {
      val row = compose.onNodeWithTag(C.Tag.planningItem(rows[index].key))
      compose
          .onNodeWithTag(C.Tag.planning_list)
          .performScrollToNode(hasTestTag(C.Tag.planningItem(rows[index].key)))
      row.assert(
          if (values.first == null) hasText("Room 3", substring = true).not()
          else hasText("Room 3", substring = true)
      )
      row.assert(
          if (values.second == null)
              hasText(context.getString(R.string.symptom_added_by, "Sam"), substring = true).not()
          else hasText("Added by Sam", substring = true)
      )
    }
  }
}
