// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.overview

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.navigation.NavHostController
import androidx.navigation.testing.TestNavHostController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.domain.planning.ownPlanning
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.medication.FakeTakenDosesRepository
import com.github.se.oncompanion.model.planning.FakePlanningRepository
import com.github.se.oncompanion.model.planning.PlanningItem
import com.github.se.oncompanion.model.planning.PlanningSource
import com.github.se.oncompanion.model.planning.PlanningTiming
import com.github.se.oncompanion.model.reminder.FakeNotificationPreferencesRepository
import com.github.se.oncompanion.model.symptom.DismissedSummaryCardsInMemory
import com.github.se.oncompanion.model.symptom.FakeSymptomRepository
import com.github.se.oncompanion.model.user.FakeUserProfileRepository
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.navigation.NavigationActions
import com.github.se.oncompanion.ui.navigation.Screen
import java.time.Clock
import java.time.LocalDateTime
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of the symptoms summary card on the patient's Overview. */
@RunWith(AndroidJUnit4::class)
class OverviewSummaryCardTest {

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  /** Saturday 3 October 2026, 9:00. */
  private val morning = LocalDateTime.of(2026, 10, 3, 9, 0)

  private val card = SummaryCard("check-up", "Oncology check-up")

  private val nextUp =
      NextUp(TodayItemKind.EVENT, "walk", "Morning walk", morning.plusHours(2), "Lake shore")

  private val loaded = OverviewUiState(now = morning, isLoading = false, nextUp = nextUp)

  private val title = "Your symptoms summary for Oncology check-up"

  private fun setContent(
      state: OverviewUiState,
      opened: MutableList<String> = mutableListOf(),
      dismissed: MutableList<String> = mutableListOf(),
  ) {
    compose.setContent {
      OverviewContent(
          uiState = state,
          onShortcutClick = {},
          onOpenPlanning = {},
          onOpenAppointment = {},
          onRetry = {},
          onOpenSummary = { opened += it },
          onDismissSummary = { dismissed += it },
      )
    }
  }

  @Test
  fun withoutACard_noneShows() {
    setContent(loaded)

    compose.onNodeWithTag(C.Tag.overview_next_up).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.overview_summary_card).assertDoesNotExist()
  }

  @Test
  fun theCard_namesTheAppointment_aboveNextUp_andOpensItsSummary_orIsDismissed() {
    val opened = mutableListOf<String>()
    val dismissed = mutableListOf<String>()
    setContent(loaded.copy(summaryCard = card), opened, dismissed)

    compose.onNodeWithText(title).assertIsDisplayed()
    val cardBottom = compose.onNodeWithTag(C.Tag.overview_summary_card).getBoundsInRoot().bottom
    val nextUpTop = compose.onNodeWithTag(C.Tag.overview_next_up).getBoundsInRoot().top
    assertTrue("the card comes first", cardBottom <= nextUpTop)

    // The whole card and its link both open the summary
    compose.onNodeWithText(title).performClick()
    compose.onNodeWithText("Open summary").performClick()
    assertEquals(listOf("check-up", "check-up"), opened)

    compose.onNodeWithTag(C.Tag.overview_summary_card_dismiss).performClick()
    assertEquals(listOf("check-up"), dismissed)
    assertEquals(2, opened.size)
  }

  @Test
  fun withNothingElsePlanned_theCardShows_aboveNothingPlanned() {
    setContent(loaded.copy(nextUp = null, summaryCard = card))

    compose.onNodeWithTag(C.Tag.overview_summary_card).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.overview_nothing_planned).assertIsDisplayed()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun inLandscape_theCardsActionsAreFullyVisible() {
    setContent(loaded.copy(summaryCard = card))

    compose
        .onNodeWithTag(C.Tag.overview_summary_card_dismiss)
        .performScrollTo()
        .assertIsFullyVisible()
    compose.onNodeWithText("Open summary").performScrollTo().assertIsFullyVisible()
  }

  /** Records the routes it is asked to open instead of navigating. */
  private class RecordingNavigationActions(navController: NavHostController) :
      NavigationActions(navController) {
    val openedRoutes = mutableListOf<String>()

    override fun navigateTo(screen: String) {
      openedRoutes += screen
    }
  }

  @Test
  fun screen_opensTheAppointmentsSummary_andDismissingHidesTheCard_evenAfterRotating() {
    val auth =
        FakeAuthRepository(onSignIn = { AuthUser(uid = "patient", displayName = "Alex") }).also {
          runBlocking { it.signInWithGoogle("token") }
        }
    val planning =
        FakePlanningRepository().apply {
          items.value =
              listOf(
                  PlanningItem(
                      PlanningSource.Appointment("check-up"),
                      PlanningTiming.Timed(morning.plusMinutes(30).toInstant(ZoneOffset.UTC)),
                      "Oncology check-up",
                  )
              )
        }
    val viewModel =
        OverviewViewModel(
            authRepository = auth,
            profileRepository = FakeUserProfileRepository(),
            observePlanning = ownPlanning(planning),
            clock = Clock.fixed(morning.toInstant(ZoneOffset.UTC), ZoneOffset.UTC),
            zoneId = ZoneOffset.UTC,
            takenDosesRepository = FakeTakenDosesRepository(),
            symptomRepository = FakeSymptomRepository(),
            dismissedSummaryCards = DismissedSummaryCardsInMemory(),
            notificationPreferences = FakeNotificationPreferencesRepository(),
        )
    lateinit var navigationActions: RecordingNavigationActions
    val show = {
      compose.activity.setContent {
        navigationActions = RecordingNavigationActions(TestNavHostController(LocalContext.current))
        OverviewScreen(navigationActions = navigationActions, viewModel = viewModel)
      }
    }
    show()

    compose.onNodeWithText(title).performClick()
    assertEquals(listOf(Screen.symptomSummary("check-up")), navigationActions.openedRoutes)

    compose.onNodeWithTag(C.Tag.overview_summary_card_dismiss).performClick()
    compose.onNodeWithTag(C.Tag.overview_summary_card).assertDoesNotExist()

    // Rotated: the activity is recreated with the same ViewModel, and the card stays dismissed
    compose.activityRule.scenario.recreate()
    show()
    compose.onNodeWithTag(C.Tag.overview_next_up).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.overview_summary_card).assertDoesNotExist()
  }
}
