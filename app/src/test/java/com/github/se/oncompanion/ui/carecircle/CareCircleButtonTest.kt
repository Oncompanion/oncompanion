// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.carecircle

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.assertSameColor
import com.github.se.oncompanion.ui.colorAt
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/** Tests of [CareCircleButton], on the patient's side and the caregiver's. */
@RunWith(AndroidJUnit4::class)
class CareCircleButtonTest {

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val context: Context = ApplicationProvider.getApplicationContext()

  private var side by mutableStateOf(CareCircleButtonSide.PATIENT)
  private var state by mutableStateOf(CareCircleButtonState())
  private var taps = 0

  /** A whole pulse, up and down. */
  private val pulse = 2L * PULSE_MILLIS

  private fun show(animate: Boolean = true) {
    compose.setContent {
      OncompanionTheme { CareCircleButton(side, state, onClick = { taps++ }, animate = animate) }
    }
  }

  private fun button() = compose.onNodeWithTag(side.tag)

  private fun dot() = compose.onNodeWithTag(side.dotTag, useUnmergedTree = true)

  private fun glow() = compose.onNodeWithTag(side.glowTag, useUnmergedTree = true)

  private fun add() = compose.onNodeWithTag(C.Tag.circle_button_add, useUnmergedTree = true)

  @Test
  fun eachState_saysWhatItShows_onBothSides_andATapOpens() {
    show(animate = false)
    val said =
        mapOf(
            CareCircleButtonSide.PATIENT to
                listOf(R.string.circle_button, R.string.circle_button_new),
            CareCircleButtonSide.CAREGIVER to
                listOf(R.string.overview_switch_patient, R.string.overview_switch_patient_new),
        )
    for ((shown, descriptions) in said) {
      side = shown
      state = CareCircleButtonState()
      button().assertContentDescriptionEquals(context.getString(descriptions[0]))
      dot().assertDoesNotExist()
      add().assertDoesNotExist()

      state = CareCircleButtonState(newsKey = "n1")
      button().assertContentDescriptionEquals(context.getString(descriptions[1]))
      dot().assertIsDisplayed()
      add().assertDoesNotExist()

      button()
          .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
          .assertWidthIsAtLeast(48.dp)
          .assertHeightIsAtLeast(48.dp)
          .performClick()
    }
    assertEquals(2, taps)

    side = CareCircleButtonSide.PATIENT
    state = CareCircleButtonState(nobodyYet = true)
    button().assertContentDescriptionEquals(context.getString(R.string.circle_button_add))
    add().assertIsDisplayed()
    dot().assertDoesNotExist()
  }

  @Test
  fun theDot_sitsInTheBottomCorner_onBothSides_asThePlusDoes() {
    show(animate = false)
    for (shown in CareCircleButtonSide.entries) {
      side = shown
      state = CareCircleButtonState(newsKey = "n1")
      val button = button().getBoundsInRoot()
      val dot = dot().getBoundsInRoot()
      assertEquals("$shown: on the right edge", button.right, dot.right)
      assertEquals("$shown: on the bottom edge", button.bottom, dot.bottom)
    }
    side = CareCircleButtonSide.PATIENT
    state = CareCircleButtonState(nobodyYet = true)
    val button = button().getBoundsInRoot()
    val plus = add().getBoundsInRoot()
    // 2 dp past the corner, so its centre is well into the bottom right
    assertTrue("the + is right of the centre", plus.left > (button.left + button.right) / 2)
    assertTrue("the + is below the centre", plus.top > (button.top + button.bottom) / 2)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun theRing_showsThereIsACircle_andNotWhileNobodyIsInIt() {
    show(animate = false)
    // On the halo, at the top of the disc, and in the corner the disc doesn't reach
    fun ring() = button().colorAt(24.dp, 1.5.dp)
    fun outside() = button().colorAt(1.dp, 1.dp)

    for (shown in CareCircleButtonSide.entries) {
      side = shown
      for (ringed in listOf(CareCircleButtonState(), CareCircleButtonState(newsKey = "n1"))) {
        state = ringed
        assertNotEquals("$shown, $ringed has its ring", outside(), ring())
      }
    }
    side = CareCircleButtonSide.PATIENT
    state = CareCircleButtonState(nobodyYet = true)
    assertEquals("nobody yet: no ring", outside(), ring())
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun bothSides_drawTheSameButton() {
    show(animate = false)
    fun pixels() = button().captureToImage().toPixelMap()
    val patient = pixels()
    side = CareCircleButtonSide.CAREGIVER
    val caregiver = pixels()

    assertEquals(patient.width, caregiver.width)
    assertEquals(patient.height, caregiver.height)
    for (x in 0 until patient.width) {
      for (y in 0 until patient.height) {
        assertSameColor("pixel ($x, $y)", patient[x, y], caregiver[x, y])
      }
    }
  }

  @Test
  fun somethingNew_glowsAFewTimes_thenOnlyTheDotStays_onBothSides() {
    compose.mainClock.autoAdvance = false
    show()
    compose.mainClock.advanceTimeByFrame()
    glow().assertDoesNotExist()

    for ((index, shown) in CareCircleButtonSide.entries.withIndex()) {
      side = shown
      state = CareCircleButtonState(newsKey = "n$index")
      compose.waitForIdle()
      // Still pulsing just before the last pulse ends, gone after it
      compose.mainClock.advanceTimeBy(PULSES * pulse - PULSE_MILLIS)
      glow().assertExists()
      compose.mainClock.advanceTimeBy(pulse)
      glow().assertDoesNotExist()
      dot().assertExists()
    }
  }

  @Test
  fun withRemoveAnimations_onlyTheDot() {
    compose.mainClock.autoAdvance = false
    state = CareCircleButtonState(newsKey = "n1")
    show(animate = false)
    compose.mainClock.advanceTimeByFrame()

    glow().assertDoesNotExist()
    dot().assertExists()
  }

  @Test
  fun theSameNews_doesntGlowAgainAfterARotation_butNewerNewsDoes() {
    side = CareCircleButtonSide.CAREGIVER
    state = CareCircleButtonState(newsKey = "anne/a1")
    val showOnActivity = {
      compose.activity.setContent { CareCircleButton(side, state, onClick = {}, animate = true) }
    }
    compose.runOnUiThread(showOnActivity)
    compose.mainClock.advanceTimeBy(PULSES * pulse + pulse)
    glow().assertDoesNotExist()

    // The activity is recreated, as when the phone turns
    compose.activityRule.scenario.recreate()
    compose.runOnUiThread(showOnActivity)
    compose.mainClock.autoAdvance = false
    compose.mainClock.advanceTimeBy(PULSE_MILLIS / 2L)
    glow().assertDoesNotExist()
    dot().assertExists()

    state = CareCircleButtonState(newsKey = "anne/a2")
    // A key set from the test reaches the button at the next recomposition
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(PULSE_MILLIS / 2L)
    glow().assertExists()
  }

  @Test
  fun newsSeen_doesntGlowAgain_butANewEntryDoes_andClearingItStopsTheGlow() {
    state = CareCircleButtonState(newsKey = "anne/a1 paul/p1")
    show()
    compose.mainClock.advanceTimeBy(PULSES * pulse + pulse)
    glow().assertDoesNotExist()
    compose.mainClock.autoAdvance = false

    // Anne's entry was seen, Paul's is still new
    state = CareCircleButtonState(newsKey = "paul/p1")
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(PULSE_MILLIS / 2L)
    glow().assertDoesNotExist()
    dot().assertExists()

    // Then Léa logs something: that is new
    state = CareCircleButtonState(newsKey = "lea/l1 paul/p1")
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(PULSE_MILLIS / 2L)
    glow().assertExists()

    // Everything is seen in the middle of the pulse: the glow stops with the dot
    state = CareCircleButtonState()
    compose.waitForIdle()
    compose.mainClock.advanceTimeBy(PULSE_MILLIS / 4L)
    glow().assertDoesNotExist()
    dot().assertDoesNotExist()
  }
}
