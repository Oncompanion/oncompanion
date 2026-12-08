// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.tour

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.InspectableValue
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Tests of [tourTarget] and [TourTargets]. */
@RunWith(AndroidJUnit4::class)
class TourTargetsTest {
  @get:Rule val compose = createComposeRule()

  @Test
  fun aMarkedPart_isFoundInATour_untilItLeaves_andOutsideATourChangesNothing() {
    val targets = TourTargets()
    var taps = 0
    var drawnAt: Rect? = null
    var shown by mutableStateOf(true)
    compose.setContent {
      Box(Modifier.fillMaxSize()) {
        Box(Modifier.size(50.dp).tourTarget("outside").clickable { taps++ })
        CompositionLocalProvider(LocalTourTargets provides targets) {
          if (shown) {
            Box(
                Modifier.align(Alignment.Center)
                    .size(60.dp)
                    .onGloballyPositioned { drawnAt = it.boundsInWindow() }
                    .tourTarget("inside")
            )
          }
        }
      }
    }
    compose.onRoot().performTouchInput { click(Offset(10f, 10f)) }
    assertEquals("a marked part outside a tour still works", 1, taps)
    assertNull(targets.boundsOf("outside"))
    assertEquals(drawnAt, targets.boundsOf("inside"))

    shown = false
    compose.waitForIdle()
    assertNull(targets.boundsOf("inside"))
  }

  @Test
  fun aPartWhoseTourEnds_isNoLongerFound_andLeavesQuietlyOutsideATour() {
    val targets = TourTargets()
    var inTour by mutableStateOf(true)
    var shown by mutableStateOf(true)
    compose.setContent {
      CompositionLocalProvider(LocalTourTargets provides targets.takeIf { inTour }) {
        if (shown) Box(Modifier.size(50.dp).tourTarget("part"))
      }
    }
    assertNotNull(targets.boundsOf("part"))
    inTour = false
    compose.waitForIdle()
    assertNull(targets.boundsOf("part"))
    // Then removed from the screen, outside any tour
    shown = false
    compose.waitForIdle()
    assertNull(targets.boundsOf("part"))
  }

  @Test
  fun aPartWhoseKeyChanges_isFoundUnderItsNewKeyOnly() {
    val targets = TourTargets()
    var key by mutableStateOf("before")
    compose.setContent {
      CompositionLocalProvider(LocalTourTargets provides targets) {
        Box(Modifier.size(50.dp).tourTarget(key))
      }
    }
    assertNotNull(targets.boundsOf("before"))
    key = "after"
    compose.waitForIdle()
    assertNull(targets.boundsOf("before"))
    assertNotNull(targets.boundsOf("after"))
  }

  @Test
  fun theLayoutInspector_showsAMarkerByItsKey() {
    val marker = Modifier.tourTarget("next up") as InspectableValue
    assertEquals("tourTarget" to "next up", marker.nameFallback to marker.valueOverride)
  }

  @Test
  fun thePartTheStepShows_scrollsIntoView_eachTimeItIsShown() {
    val targets = TourTargets()
    compose.setContent {
      CompositionLocalProvider(LocalTourTargets provides targets) {
        Column(Modifier.height(200.dp).verticalScroll(rememberScrollState())) {
          Box(Modifier.size(50.dp).tourTarget("top"))
          Spacer(Modifier.height(1000.dp))
          Box(Modifier.size(50.dp).tourTarget("bottom"))
        }
      }
    }
    val viewport = with(compose.density) { 200.dp.toPx() }
    // A part scrolled out of view isn't drawn, so it has no bounds
    fun inView(key: String) =
        targets.boundsOf(key)?.let { it.top >= 0f && it.bottom <= viewport } == true
    assertTrue(inView("top") && !inView("bottom"))
    for (key in listOf("bottom", "top")) {
      targets.shown = key
      compose.waitForIdle()
      assertTrue(key, inView(key))
    }
  }
}
