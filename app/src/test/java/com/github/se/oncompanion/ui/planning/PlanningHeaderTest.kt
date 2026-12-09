// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.planning

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import com.github.se.oncompanion.model.planning.PlanningItem
import com.github.se.oncompanion.model.planning.PlanningSource
import com.github.se.oncompanion.model.planning.PlanningTiming
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.SMALL_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Tests of [PlanningHeader] and [PlanningTopBar]: the title, the caregiver's note and the view
 * switcher.
 */
@RunWith(RobolectricTestRunner::class)
class PlanningHeaderTest {
  @get:Rule val compose = createComposeRule()
  private val date = LocalDate.of(2026, 10, 2)
  private val zone = ZoneId.of("Europe/Zurich")

  // One entry, so the agenda is a list rather than the empty message
  private val withItem =
      PlanningUiState(
          date,
          scheduledItems =
              listOf(
                  PlanningItem(
                      PlanningSource.Appointment("test"),
                      PlanningTiming.Timed(date.atTime(9, 0).atZone(zone).toInstant()),
                      "Doctor consultation",
                      "Room 3",
                  )
              ),
      )

  private fun render(
      caregiverOf: String? = null,
      fontScale: Float = 1f,
      darkTheme: Boolean = false,
      state: PlanningUiState = PlanningUiState(date),
      onSelectView: (PlanningView) -> Unit = {},
  ) {
    compose.setContent {
      CompositionLocalProvider(
          LocalDensity provides Density(LocalDensity.current.density, fontScale)
      ) {
        OncompanionTheme(darkTheme = darkTheme) {
          PlanningContent(
              state,
              date,
              zone,
              PlanningActions(
                  {},
                  {},
                  {},
                  {},
                  {},
                  onAddAppointment = {},
                  onSelectView = onSelectView,
              ),
              caregiverOf = caregiverOf,
              now = date.atTime(12, 0).atZone(zone).toInstant(),
          )
        }
      }
    }
  }

  @Test
  fun patientSeesTheTitleWithoutTheCaregiverNote() {
    render()
    compose.onNodeWithText("Planning").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_shared_only).assertDoesNotExist()
  }

  @Test
  fun caregiverSeesThePatientsPlanningAndWhatIsShared() {
    render(caregiverOf = "Anne")
    compose.onNodeWithText("Anne's planning").assertIsDisplayed()
    compose
        .onNodeWithTag(C.Tag.planning_shared_only)
        .assertIsDisplayed()
        .assertTextEquals("You see what Anne chose to share. Only Anne can change it.")
  }

  @Test
  fun weekMonthAndListAreShownWithoutAMessage() {
    val selected = mutableListOf<PlanningView>()
    render(onSelectView = { selected += it })
    compose.onNodeWithTag(C.Tag.planning_view_week).performClick()
    compose.onNodeWithTag(C.Tag.planning_view_month).performClick()
    compose.onNodeWithTag(C.Tag.planning_view_list).performClick()
    compose.onNodeWithText("This view is coming soon.").assertDoesNotExist()
    compose.runOnIdle {
      assertEquals(listOf(PlanningView.WEEK, PlanningView.MONTH, PlanningView.LIST), selected)
    }
  }

  @Test
  fun threeDaysSaysItIsComingAndTheListStays() {
    render()
    compose.onNodeWithTag(C.Tag.planning_view_list).assertIsSelected()
    compose.onNodeWithTag(C.Tag.planning_view_three_days).performClick()
    compose.onNodeWithText("This view is coming soon.").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_view_three_days).assertIsNotSelected()
    compose.onNodeWithTag(C.Tag.planning_view_list).assertIsSelected()
    // The message goes away on its own
    compose.mainClock.advanceTimeBy(10_000)
    compose.onNodeWithText("This view is coming soon.").assertDoesNotExist()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscapePutsTheSwitcherInTheBarWithAddVisible() {
    render(state = withItem)
    compose.onNodeWithTag(C.Tag.planning_view_switcher).assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.planning_add).assertIsFullyVisible()
    val switcher = compose.onNodeWithTag(C.Tag.planning_view_switcher).bounds()
    val list = compose.onNodeWithTag(C.Tag.planning_list).bounds()
    assertTrue("the switcher must sit in the bar, above the agenda", switcher.bottom <= list.top)
  }

  // French has the longest labels ("Semaine"): held sideways at 200% they don't fit in the bar,
  // so the switcher scrolls with the calendar, under it
  @Test
  @Config(qualifiers = "fr-$LANDSCAPE_PHONE")
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun landscapeAtLargeFontShowsEveryViewLabelWholeAndAdd() {
    render(fontScale = 2f, state = withItem)
    compose.onNodeWithTag(C.Tag.planning_add).assertIsFullyVisible()
    assertEveryViewLabelIsWhole()
    val switcher = compose.onNodeWithTag(C.Tag.planning_view_switcher).bounds()
    val list = compose.onNodeWithTag(C.Tag.planning_list).bounds()
    assertTrue(
        "the switcher must scroll in the agenda, not sit in the bar",
        switcher.top >= list.top,
    )
  }

  @Test
  @Config(qualifiers = "fr-$SMALL_PHONE")
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun largeFontOnASmallPhoneShowsEveryViewLabelWhole() {
    render(fontScale = 2f, state = withItem)
    assertEveryViewLabelIsWhole()
  }

  /** Each label is fully on screen, not cut, and no word is split across two lines. */
  private fun assertEveryViewLabelIsWhole() {
    for (view in PlanningView.entries) {
      compose.onNodeWithTag(C.Tag.planning_list).performScrollToNode(hasTestTag(view.tag()))
      compose.onNodeWithTag(view.tag()).assertIsFullyVisible()
      val label = compose.onNode(hasAnyAncestor(hasTestTag(view.tag())), useUnmergedTree = true)
      label.assertIsFullyVisible()
      val layouts = mutableListOf<TextLayoutResult>()
      label.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
      val layout = layouts.single()
      val text = layout.layoutInput.text.text
      // A centered label is laid out across the whole segment, so only its height and ellipsis
      // tell whether it is cut
      assertFalse("\"$text\" is cut", layout.didOverflowHeight)
      assertFalse(
          "\"$text\" is ellipsized",
          (0 until layout.lineCount).any(layout::isLineEllipsized),
      )
      val words = text.split(" ").size
      assertTrue("\"$text\" is split mid-word", layout.lineCount <= words)
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun largeFontPutsAddInTheBarAndKeepsTheSwitcherReachable() {
    render(fontScale = 2f, state = withItem)
    compose.onNodeWithTag(C.Tag.planning_add).assertIsFullyVisible()
    val add = compose.onNodeWithTag(C.Tag.planning_add).bounds()
    val week = compose.onNodeWithTag(C.Tag.planning_week).bounds()
    assertTrue("Add must sit in the bar, above the calendar", add.bottom <= week.top)
    compose
        .onNodeWithTag(C.Tag.planning_list)
        .performScrollToNode(hasTestTag(C.Tag.planning_view_switcher))
    compose.onNodeWithTag(C.Tag.planning_view_list).assertIsDisplayed().assertIsSelected()
  }

  @Test
  fun darkThemeShowsTheHeader() {
    render(caregiverOf = "Anne", darkTheme = true)
    compose.onNodeWithText("Anne's planning").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_view_list).assertIsDisplayed().assertIsSelected()
    compose.onNodeWithTag(C.Tag.planning_heading).assertIsDisplayed()
  }

  private fun androidx.compose.ui.test.SemanticsNodeInteraction.bounds() =
      fetchSemanticsNode().boundsInRoot
}
