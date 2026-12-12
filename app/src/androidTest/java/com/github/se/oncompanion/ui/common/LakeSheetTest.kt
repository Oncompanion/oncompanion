// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.common

import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * A sheet about as tall as the screen, in its own window with a real status bar, as on a phone: a
 * swipe down closes it and a short pull springs back. Robolectric can't show this: it has no status
 * bar, so the sheet's height never depends on where it is there.
 */
@OptIn(ExperimentalMaterial3Api::class)
@RunWith(AndroidJUnit4::class)
class LakeSheetTest {

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private var open by mutableStateOf(true)
  private var statusBarHeight = 0.dp

  /**
   * Shows a sheet whose content, with the handle and the navigation bar, is a little shorter than
   * the screen: Material's own sheet that tall pads it by the status bar while it rises, and then
   * never settles.
   */
  private fun showAlmostFullSheet() {
    compose.runOnUiThread { compose.activity.enableEdgeToEdge() }
    compose.setContent {
      OncompanionTheme {
        if (open) {
          val density = LocalDensity.current
          val window = LocalWindowInfo.current.containerSize.height
          val statusBar = WindowInsets.statusBars.getTop(density)
          statusBarHeight = with(density) { statusBar.toDp() }
          LakeSheet(
              onDismissRequest = { open = false },
              sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
              containerColor = MaterialTheme.colorScheme.surface,
              modifier = Modifier.testTag(SHEET),
          ) {
            Spacer(
                Modifier.fillMaxWidth()
                    .height(with(density) { (window - 2 * statusBar).toDp() })
                    .testTag(CONTENT)
            )
          }
        }
      }
    }
    compose.waitForIdle()
  }

  @Test
  fun aSheetAsTallAsTheScreen_settles_andASwipeDownClosesIt() {
    showAlmostFullSheet()

    compose.onNodeWithTag(CONTENT).performTouchInput { swipeDown() }
    compose.waitForIdle()

    assertFalse(open)
  }

  @Test
  fun aShortPull_keepsTheSheetsHeight_andSpringsBackToWhereItRests() {
    showAlmostFullSheet()
    val resting = compose.onNodeWithTag(SHEET).getBoundsInRoot()
    // It rests below the status bar, so its top inset never depends on where it is
    assertTrue(statusBarHeight > 0.dp && resting.top >= statusBarHeight)

    compose.onNodeWithTag(CONTENT).performTouchInput {
      down(center)
      repeat(4) { moveBy(Offset(0f, 4.dp.toPx()), delayMillis = 200) }
    }
    compose.waitForIdle()
    // Pulled down, the sheet keeps its height: the place it rests at doesn't follow the finger
    assertEquals(resting.height, compose.onNodeWithTag(SHEET).getBoundsInRoot().height)
    compose.onNodeWithTag(CONTENT).performTouchInput { up() }
    compose.waitForIdle()

    assertTrue(open)
    assertEquals(resting.top, compose.onNodeWithTag(SHEET).getBoundsInRoot().top)
  }

  private companion object {
    const val SHEET = "lake_sheet_test_sheet"
    const val CONTENT = "lake_sheet_test_content"
  }
}
