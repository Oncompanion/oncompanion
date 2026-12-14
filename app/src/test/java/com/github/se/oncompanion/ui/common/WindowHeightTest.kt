// Co-authored-by: Codex <noreply@openai.com>

package com.github.se.oncompanion.ui.common

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.WindowInfo
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import com.github.se.oncompanion.ui.showKeyboard
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests the compact-height boundary and the default behavior shared by screens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h720dp-xhdpi")
class WindowHeightTest {
  @get:Rule val compose = createComposeRule()

  @Test
  fun compactHeightUsesAStrictDpBoundaryAndOnlyExcludesImeWhenRequested() {
    // Height and IME are dp; expected values protect both the boundary and the opt-in behavior.
    val cases =
        listOf(
            Case(479, 0, true, true),
            Case(480, 0, false, false),
            Case(481, 0, false, false),
            Case(640, 159, false, false),
            Case(640, 160, false, false),
            Case(640, 161, false, true),
            Case(640, 320, false, true),
            Case(640, 0, false, false),
        )
    var current by mutableStateOf(cases.first())
    var actual = listOf<Boolean>()
    compose.setContent {
      val platformWindow = LocalWindowInfo.current
      val window =
          object : WindowInfo by platformWindow {
            override val containerSize = IntSize(720, current.heightDp * 2)
          }
      CompositionLocalProvider(
          LocalWindowInfo provides window,
          LocalDensity provides Density(2f),
      ) {
        val default = isCompactHeight()
        val explicitDefault = isCompactHeight(excludeIme = false)
        val excludesIme = isCompactHeight(excludeIme = true)
        SideEffect { actual = listOf(default, explicitDefault, excludesIme) }
        // The real root receives the shared helper's simulated keyboard insets.
        Box {}
      }
    }
    for (case in cases) {
      compose.runOnIdle { current = case }
      compose.showKeyboard(case.imeDp * 2)
      compose.runOnIdle {
        assertEquals(case.toString(), listOf(case.default, case.default, case.excludesIme), actual)
      }
    }
  }

  private data class Case(
      val heightDp: Int,
      val imeDp: Int,
      val default: Boolean,
      val excludesIme: Boolean,
  )
}
