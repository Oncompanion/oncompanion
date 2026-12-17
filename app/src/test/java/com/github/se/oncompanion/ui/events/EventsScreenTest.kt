// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.events

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import androidx.navigation.testing.TestNavHostController
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.event.Event
import com.github.se.oncompanion.model.event.FakeEventRepository
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.PHONE
import com.github.se.oncompanion.ui.VirtualClock
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertNoTextIsClipped
import com.github.se.oncompanion.ui.assertSameColor
import com.github.se.oncompanion.ui.colorAt
import com.github.se.oncompanion.ui.common.LakeButtonDefaults
import com.github.se.oncompanion.ui.navigation.NavigationActions
import com.github.se.oncompanion.ui.navigation.Route
import com.github.se.oncompanion.ui.navigation.Screen
import com.github.se.oncompanion.ui.navigation.Tab
import com.github.se.oncompanion.ui.navigation.TopLevelNavigation
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import com.github.se.oncompanion.ui.theme.lakeColors
import com.github.se.oncompanion.ui.yOf
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of [EventsScreen]. */
@RunWith(AndroidJUnit4::class)
class EventsScreenTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()

  private val yoga =
      Event(
          id = "yoga",
          title = "Gentle yoga for patients",
          place = "Wellness center, Building B",
          startDateTime = LocalDateTime.of(2026, 10, 3, 10, 0),
          summary = "A relaxing session adapted to people in treatment.",
          description = "The full description, only shown in the event's detail.",
      )

  /** Records the tabs it is asked to open instead of navigating. */
  private class RecordingNavigationActions(navController: NavHostController) :
      NavigationActions(navController) {
    val openedTabs = mutableListOf<String>()
    val openedScreens = mutableListOf<String>()

    override fun navigateToTab(route: String) {
      openedTabs += route
    }

    override fun navigateTo(screen: String) {
      openedScreens += screen
    }
  }

  private fun setEventsScreen(
      viewModel: EventsViewModel = EventsViewModel(FakeEventRepository())
  ): RecordingNavigationActions {
    lateinit var navigationActions: RecordingNavigationActions
    composeTestRule.setContent {
      navigationActions = RecordingNavigationActions(TestNavHostController(LocalContext.current))
      EventsScreen(navigationActions = navigationActions, viewModel = viewModel)
    }
    return navigationActions
  }

  private fun setContent(uiState: EventsUiState, onRetry: () -> Unit = {}) {
    composeTestRule.setContent { EventsContent(uiState = uiState, onRetry = onRetry) }
  }

  // Clickable cards merge their texts, so look for the text in the unmerged tree
  private fun assertTextInside(text: String, parentTag: String) {
    composeTestRule
        .onNode(hasText(text) and hasAnyAncestor(hasTestTag(parentTag)), useUnmergedTree = true)
        .assertIsDisplayed()
  }

  // ----- Screen wired to the ViewModel -----

  @Test
  fun eventsScreen_showsItsTitle() {
    setEventsScreen()
    composeTestRule.onNodeWithTag(C.Tag.events_screen).assertIsDisplayed()
    composeTestRule
        .onNodeWithTag(C.Tag.events_title)
        .assertIsDisplayed()
        .assertTextEquals(context.getString(R.string.events_screen_title))
  }

  @Test
  fun eventsScreen_byDefault_listsTheSampleEvents() {
    setEventsScreen()
    composeTestRule.onNodeWithTag(C.Tag.events_list).assertIsDisplayed()
    FakeEventRepository.sampleEvents(LocalDate.now()).forEach { event ->
      composeTestRule
          .onNodeWithTag(C.Tag.events_list)
          .performScrollToNode(hasTestTag(C.Tag.eventCard(event.id)))
      assertTextInside(event.title, C.Tag.eventCard(event.id))
    }
  }

  @Test
  fun eventsScreen_withEmptyRepository_showsTheEmptyState() {
    setEventsScreen(EventsViewModel(FakeEventRepository(emptyList())))
    composeTestRule.onNodeWithTag(C.Tag.events_empty_state).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.events_list).assertDoesNotExist()
  }

  @Test
  fun eventsScreen_showsBottomBarWithEventsSelected() {
    setEventsScreen()
    composeTestRule.onNodeWithTag(C.Tag.bottom_navigation_bar).assertIsDisplayed()
    composeTestRule.onNodeWithTag(Tab.EVENTS.testTag).assertIsSelected()
  }

  @Test
  fun clickingATab_opensItWithTabNavigation() {
    val navigationActions = setEventsScreen()

    composeTestRule.onNodeWithTag(Tab.OVERVIEW.testTag).performClick()
    composeTestRule.onNodeWithTag(Tab.PLANNING.testTag).performClick()

    composeTestRule.runOnIdle {
      assertEquals(listOf(Route.OVERVIEW, Route.PLANNING), navigationActions.openedTabs)
    }
  }

  // ----- Each state of the content -----

  @Test
  fun loadingState_showsOnlyTheProgressIndicator() {
    setContent(EventsUiState(isLoading = true))
    composeTestRule.onNodeWithTag(C.Tag.events_loading).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.events_list).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.events_empty_state).assertDoesNotExist()
  }

  @Test
  fun emptyState_showsTitleAndSupportingText() {
    setContent(EventsUiState(isLoading = false))
    composeTestRule.onNodeWithTag(C.Tag.events_empty_state).assertIsDisplayed()
    assertTextInside(context.getString(R.string.events_empty_title), C.Tag.events_empty_state)
    assertTextInside(
        context.getString(R.string.events_empty_supporting),
        C.Tag.events_empty_state,
    )
  }

  @Test
  fun errorState_showsMessage_andRetryCallsBack() {
    var retries = 0
    setContent(EventsUiState(isLoading = false, hasError = true), onRetry = { retries++ })

    composeTestRule.onNodeWithTag(C.Tag.events_error).assertIsDisplayed()
    assertTextInside(context.getString(R.string.events_error_title), C.Tag.events_error)
    composeTestRule.onNodeWithTag(C.Tag.events_retry).performClick()

    composeTestRule.runOnIdle { assertEquals(1, retries) }
  }

  // The message state is tall: in landscape the rail leaves it the window's whole height
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun errorState_inLandscape_showsTheRail_andRetryIsWhole() {
    composeTestRule.setContent {
      OncompanionTheme {
        TopLevelNavigation(Tab.EVENTS, {}) { navigationBar ->
          EventsContent(
              uiState = EventsUiState(isLoading = false, hasError = true),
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
        .onNodeWithTag(C.Tag.events_retry)
        .performScrollTo()
        .assertHeightIsAtLeast(LakeButtonDefaults.MinHeight)
        .assertIsFullyVisible()
  }

  @Test
  fun filledState_showsDateTitleAndPlaceOfEachEvent() {
    setContent(EventsUiState(events = listOf(yoga), isLoading = false))

    val card = C.Tag.eventCard(yoga.id)
    composeTestRule.onNodeWithTag(card).assertIsDisplayed()
    assertTextInside("Oct 3, 2026 · 10:00\u00A0AM", card)
    assertTextInside(yoga.place, card)
    assertTextInside(yoga.title, card)
    // The card stays short: what the event is about is for its detail
    composeTestRule.onNodeWithText(yoga.summary).assertDoesNotExist()
    composeTestRule.onNodeWithText(yoga.description).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.events_empty_state).assertDoesNotExist()
  }

  @Test
  fun eventsContent_hasNoBottomBarByDefault() {
    setContent(EventsUiState(isLoading = false))
    composeTestRule.onNodeWithTag(C.Tag.bottom_navigation_bar).assertDoesNotExist()
  }

  @Test
  fun clickingAnEventCard_reportsTheEvent() {
    val clicked = mutableListOf<Event>()
    composeTestRule.setContent {
      EventsContent(
          uiState = EventsUiState(events = listOf(yoga), isLoading = false),
          onRetry = {},
          onEventClick = { clicked += it },
      )
    }

    composeTestRule.onNodeWithTag(C.Tag.eventCard(yoga.id)).performClick()

    composeTestRule.runOnIdle { assertEquals(listOf(yoga), clicked) }
  }

  @Test
  fun clickingAnEventCard_opensItsDetail() {
    val navigationActions = setEventsScreen()
    val first = FakeEventRepository.sampleEvents(LocalDate.now()).first()

    composeTestRule.onNodeWithTag(C.Tag.eventCard(first.id)).performClick()

    composeTestRule.runOnIdle {
      assertEquals(listOf(Screen.eventDetail(first.id)), navigationActions.openedScreens)
    }
  }

  @Test
  fun failedRefresh_keepsTheList_andShowsARetryBanner() {
    var retries = 0
    setContent(
        EventsUiState(events = listOf(yoga), isLoading = false, hasError = true),
        onRetry = { retries++ },
    )

    composeTestRule.onNodeWithTag(C.Tag.eventCard(yoga.id)).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.events_refresh_error).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.events_error).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.events_refresh_retry).performClick()

    composeTestRule.runOnIdle { assertEquals(1, retries) }
  }

  @Test
  fun reloadingWithEvents_keepsTheListInsteadOfTheSpinner() {
    setContent(EventsUiState(events = listOf(yoga), isLoading = true))

    composeTestRule.onNodeWithTag(C.Tag.eventCard(yoga.id)).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.events_loading).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.events_refresh_error).assertDoesNotExist()
  }

  // ----- "Next 7 days" and "Later" -----

  private val today = LocalDate.of(2026, 12, 6)

  private fun eventOn(day: LocalDate, hour: Int = 10) =
      yoga.copy(id = "$day", startDateTime = day.atTime(hour, 0))

  private fun assertHeader(tag: String, title: String, count: String) {
    assertTextInside(title, tag)
    assertTextInside(count, tag)
  }

  @Test
  fun eachGroup_hasAHeaderWithItsCount_aboveItsEvents() {
    val soon = eventOn(today)
    val late = eventOn(today.plusDays(9))
    composeTestRule.setContent {
      EventsContent(
          EventsUiState(
              listOf(soon, soon.copy(id = "second"), late),
              isLoading = false,
              today = today,
          ),
          {},
      )
    }

    assertHeader(C.Tag.events_next_days, "Next 7 days", "2 events")
    composeTestRule
        .onNodeWithTag(C.Tag.events_list)
        .performScrollToNode(hasTestTag(C.Tag.eventCard(late.id)))
    assertHeader(C.Tag.events_later, "Later", "1 event")
    val order = listOf(C.Tag.eventCard("second"), C.Tag.events_later, C.Tag.eventCard(late.id))
    assertEquals(order, order.sortedBy { composeTestRule.yOf(it) })
  }

  @Test
  fun aGroupWithoutEvents_hasNoHeader() {
    var events by mutableStateOf(listOf(eventOn(today)))
    composeTestRule.setContent {
      EventsContent(EventsUiState(events, isLoading = false, today = today), {})
    }

    composeTestRule.onNodeWithTag(C.Tag.events_next_days).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.events_later).assertDoesNotExist()
    events = listOf(eventOn(today.plusDays(7)))
    composeTestRule.onNodeWithTag(C.Tag.events_next_days).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.events_later).assertIsDisplayed()
  }

  @Test
  fun anAppReopenedTheNextDay_movesItsEventsToTheNextDays() {
    val zone = ZoneId.of("Europe/Zurich")
    // The real day: the fake repository only lists what is still to come
    val realToday = LocalDate.now()
    val beforeMidnight = realToday.atTime(23, 59).atZone(zone).toInstant()
    val viewModel =
        EventsViewModel(
            FakeEventRepository(listOf(eventOn(realToday.plusDays(7)))),
            VirtualClock(composeTestRule.mainClock.scheduler, beforeMidnight, zone),
        )
    assertEquals(1, viewModel.uiState.value.groups.later.size)
    composeTestRule.mainClock.advanceTimeBy(61_000)

    setEventsScreen(viewModel)

    composeTestRule.onNodeWithTag(C.Tag.events_next_days).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.events_later).assertDoesNotExist()
  }

  // ----- Layout -----

  @Test
  fun rotating_keepsTheScrolledPlaceInTheList() {
    val events = (0L..20L).map { eventOn(today.plusDays(it)) }
    val restoration = StateRestorationTester(composeTestRule)
    restoration.setContent {
      EventsContent(EventsUiState(events, isLoading = false, today = today), {})
    }
    val last = C.Tag.eventCard(events.last().id)
    composeTestRule.onNodeWithTag(C.Tag.events_list).performScrollToNode(hasTestTag(last))

    restoration.emulateSavedInstanceStateRestore()

    composeTestRule.onNodeWithTag(last).assertIsDisplayed()
  }

  /** Every state, whole: no text is cut, and the event, Retry and the headers can be reached. */
  private fun assertEveryStateFits() {
    var uiState by mutableStateOf(EventsUiState(isLoading = false, today = today))
    composeTestRule.setContent { OncompanionTheme { EventsContent(uiState, {}) } }
    composeTestRule.assertNoTextIsClipped()

    uiState = uiState.copy(hasError = true)
    composeTestRule.assertNoTextIsClipped()
    composeTestRule.onNodeWithTag(C.Tag.events_retry).performScrollTo().assertIsFullyVisible()

    val place = "Ligue genevoise contre le cancer, boulevard de la Cluse"
    val late = eventOn(today.plusDays(9)).copy(place = place)
    uiState = uiState.copy(events = listOf(eventOn(today), late))
    composeTestRule.onNodeWithTag(C.Tag.events_refresh_retry).assertIsFullyVisible()
    for (tag in listOf(C.Tag.events_next_days, C.Tag.events_later, C.Tag.eventCard(late.id))) {
      composeTestRule.onNodeWithTag(C.Tag.events_list).performScrollToNode(hasTestTag(tag))
      composeTestRule.onNodeWithTag(tag).assertIsDisplayed()
      composeTestRule.assertNoTextIsClipped()
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = PHONE, fontScale = 2f)
  fun aCardsTime_isNeverSplitOverTwoLines_withLargeText() {
    setContent(EventsUiState(events = listOf(yoga), isLoading = false))

    val layouts = mutableListOf<TextLayoutResult>()
    composeTestRule
        .onNode(
            hasText("10:00", substring = true) and
                hasAnyAncestor(hasTestTag(C.Tag.eventCard(yoga.id))),
            useUnmergedTree = true,
        )
        .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
    val layout = layouts.single()
    val text = layout.layoutInput.text.text
    val lines =
        (0 until layout.lineCount).map {
          text.substring(layout.getLineStart(it), layout.getLineEnd(it)).trim()
        }
    // The line wraps at this size: the break goes before the time, never inside it
    assertEquals(listOf("Oct 3, 2026 ·", "10:00\u00A0AM"), lines)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun everyState_fitsInLandscape() = assertEveryStateFits()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "fr-$PHONE", fontScale = 2f)
  fun everyState_fitsWithLargeFrenchText() = assertEveryStateFits()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = PHONE)
  fun thePageAndItsCards_followTheTheme() {
    var isDark by mutableStateOf(false)
    var page = Color.Unspecified
    var card = Color.Unspecified
    var tile = Color.Unspecified
    composeTestRule.setContent {
      OncompanionTheme(darkTheme = isDark) {
        page = MaterialTheme.lakeColors.stone.page
        card = MaterialTheme.colorScheme.surfaceContainerLowest
        tile = MaterialTheme.colorScheme.secondaryContainer
        EventsContent(EventsUiState(listOf(eventOn(today)), isLoading = false, today = today), {})
      }
    }
    for (dark in listOf(false, true)) {
      isDark = dark
      composeTestRule.waitForIdle()
      val list = composeTestRule.onNodeWithTag(C.Tag.events_list)
      val event = composeTestRule.onNodeWithTag(C.Tag.eventCard("$today"))
      assertSameColor("page, dark: $dark", page, list.colorAt(4.dp, 4.dp))
      assertSameColor("card, dark: $dark", card, event.colorAt(100.dp, 4.dp))
      assertSameColor("tile, dark: $dark", tile, event.colorAt(30.dp, 44.dp))
    }
  }
}
