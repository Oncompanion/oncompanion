// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.tour

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.lifecycle.SavedStateHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.PHONE
import com.github.se.oncompanion.ui.SMALL_LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of [CaregiverTour]. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = PHONE)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CaregiverTourTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  // The titles of the steps, in order (design: M3, "Tutorial (#838)")
  private val titles =
      listOf(
          "Welcome to oncompanion",
          "The people you follow",
          "Your care circles",
          "Whose care?",
          "Their day",
          "Help Alex",
          "Events",
          "Profile and Settings",
      )

  // The part each step rings, found by its own test tag; nothing for the welcome
  private val parts =
      listOf(
          null,
          C.Tag.caregiver_lake_boats,
          C.Tag.overview_whose_care,
          C.Tag.whose_care_people,
          C.Tag.caregiver_overview_shared_day,
          C.Tag.caregiver_overview_help,
          C.Tag.bottom_navigation_tab_events,
          C.Tag.overview_shortcut_profile,
      )

  private var shown by mutableStateOf<TourViewModel?>(null)

  /** Shows the tour on [step]; set once, then swapped. */
  private fun showStep(step: Int) {
    val first = shown == null
    shown = TourViewModel(titles.size, SavedStateHandle(mapOf("tour_step" to step)))
    if (first) {
      compose.setContent {
        shown?.let { vm -> key(vm) { OncompanionTheme { CaregiverTour({}, {}, viewModel = vm) } } }
      }
    }
    compose.waitForIdle()
  }

  private fun hasRing() =
      compose.onAllNodes(hasTestTag(C.Tag.tour_ring)).fetchSemanticsNodes().isNotEmpty()

  /**
   * Each step in order: [titles] and "n [of] 8", and a ring around its part but on the first, the
   * part on screen, except on [taller] steps whose part is taller than the screen's room, and none
   * on [absent] steps whose part isn't drawn.
   */
  private fun assertEachStepRingsItsPart(
      titles: List<String> = this.titles,
      of: String = "of",
      taller: Set<Int> = emptySet(),
      absent: Set<Int> = emptySet(),
  ) {
    for ((step, part) in parts.withIndex()) {
      showStep(step)
      val where = "step ${step + 1}"
      compose
          .onNodeWithTag(C.Tag.tour_card)
          .assert(SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, titles[step]))
      compose.onNodeWithTag(C.Tag.tour_progress).assertTextEquals("${step + 1} $of 8")
      assertEquals(where, part != null && step !in absent, hasRing())
      if (part == null || step in absent || step in taller) continue
      // The part, though the tour hides it from screen readers, and the ring 6 dp around it (a bit
      // more around a 40 dp icon, whose 48 dp touch area is ringed)
      val drawn = compose.onNodeWithTag(part, useUnmergedTree = true).getUnclippedBoundsInRoot()
      val ring = compose.onNodeWithTag(C.Tag.tour_ring).getUnclippedBoundsInRoot()
      val gaps =
          listOf(
              drawn.left - ring.left,
              drawn.top - ring.top,
              ring.right - drawn.right,
              ring.bottom - drawn.bottom,
          )
      assertTrue("$where: ring $ring, part $drawn", gaps.all { it in 5.dp..12.dp })
      val screen = compose.onRoot().getUnclippedBoundsInRoot()
      assertTrue(
          "$where on screen: $drawn",
          drawn.left >= screen.left &&
              drawn.top >= screen.top &&
              drawn.right <= screen.right &&
              drawn.bottom <= screen.bottom,
      )
    }
  }

  @Test
  fun eachStep_ringsItsPart_onAPhone_withTheCaregiversBar() {
    assertEachStepRingsItsPart()
    // The ring hugs the people's column: "Follow someone new" must be in it, not below it
    showStep(titles.indexOf("Whose care?"))
    val ring = compose.onNodeWithTag(C.Tag.tour_ring).getUnclippedBoundsInRoot()
    val followNew =
        compose
            .onNodeWithTag(C.Tag.whose_care_follow_new, useUnmergedTree = true)
            .getUnclippedBoundsInRoot()
    assertTrue(
        "ring $ring, Follow someone new $followNew",
        followNew.left >= ring.left &&
            followNew.top >= ring.top &&
            followNew.right <= ring.right &&
            followNew.bottom <= ring.bottom,
    )
    // Only Overview and Events: the patient's other tabs aren't the caregiver's
    assertTrue(
        compose
            .onAllNodes(hasTestTag(C.Tag.bottom_navigation_tab_planning), useUnmergedTree = true)
            .fetchSemanticsNodes()
            .isEmpty()
    )
  }

  // At large text the header is a band too: no boats to ring
  @Test
  @Config(fontScale = 2f)
  fun atLargeText_theBoatsStep_ringsNothing() {
    showStep(1)
    assertFalse(hasRing())
  }

  // Sideways the header is a band, without the lake's boats: that step's card stands in the middle;
  // the day's cards are taller than the room
  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun sideways_eachStepRingsItsPart_butTheBoats() =
      assertEachStepRingsItsPart(taller = setOf(4), absent = setOf(1))

  @Test
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun onASmallPhoneSideways_eachStepRingsItsPart_butTheBoats() =
      assertEachStepRingsItsPart(taller = setOf(4), absent = setOf(1))

  @Test
  @Config(qualifiers = "fr-$PHONE")
  fun eachStep_inFrench() =
      assertEachStepRingsItsPart(
          listOf(
              "Bienvenue sur oncompanion",
              "Les personnes que vous suivez",
              "Vos cercles de soins",
              "Qui suivez-vous\u202F?",
              "Sa journée",
              "Aider Alex",
              "Événements",
              "Profil et paramètres",
          ),
          of = "sur",
      )

  /** The Events step reads [text], and fits on the screen. */
  private fun assertEventsStepFits(text: String) {
    showStep(parts.indexOf(C.Tag.bottom_navigation_tab_events))
    compose.assertTourStepFits(text)
  }

  @Test
  @Config(qualifiers = PHONE, fontScale = 2f)
  fun theEventsStep_asksToSignUpFirst_withLargeText() = assertEventsStepFits(EVENTS_TEXT)

  @Test
  @Config(qualifiers = "fr-$PHONE", fontScale = 2f)
  fun theEventsStep_asksToSignUpFirst_withLargeFrenchText() = assertEventsStepFits(EVENTS_TEXT_FR)

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun theEventsStep_asksToSignUpFirst_sideways() = assertEventsStepFits(EVENTS_TEXT)

  @Test
  @Config(qualifiers = "fr-$LANDSCAPE_PHONE")
  fun theEventsStep_asksToSignUpFirst_sidewaysInFrench() = assertEventsStepFits(EVENTS_TEXT_FR)

  @Test
  fun skipAndFinish_endTheTour() {
    var skipped = 0
    var finished = 0
    compose.setContent { OncompanionTheme { CaregiverTour({ skipped++ }, { finished++ }) } }
    compose.onNodeWithTag(C.Tag.tour_skip).performClick()
    compose.waitForIdle()
    assertEquals(1 to 0, skipped to finished)
  }

  @Test
  fun theStep_survivesARotation() {
    compose.setContent { OncompanionTheme { CaregiverTour({}, {}) } }
    repeat(3) { compose.onNodeWithTag(C.Tag.tour_next).performClick() }
    compose.activityRule.scenario.recreate()
    compose.activityRule.scenario.onActivity {
      it.setContent { OncompanionTheme { CaregiverTour({}, {}) } }
    }
    compose.onNodeWithTag(C.Tag.tour_progress).assertTextEquals("4 of 8")
    assertTrue(hasRing())
  }

  private companion object {
    const val EVENTS_TEXT =
        "Support events from the Ligue: once they've signed up with the organizer, " +
            "add the event to their planning."
    const val EVENTS_TEXT_FR =
        "Les événements de soutien de la Ligue\u00A0: une fois l’inscription faite auprès de " +
            "l’organisateur, ajoutez l’événement à son planning."
  }
}
