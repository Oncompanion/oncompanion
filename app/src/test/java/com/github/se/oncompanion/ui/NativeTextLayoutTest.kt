// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/** Ensures native graphics exposes layout problems caused by real text widths. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NativeTextLayoutTest {
  @get:Rule val compose = createComposeRule()

  @Test
  fun narrowTextWrapsAndReportsEllipsisWhenRestrictedToOneLine() {
    lateinit var wrapped: TextLayoutResult
    lateinit var clipped: TextLayoutResult
    compose.setContent {
      Column(Modifier.width(80.dp)) {
        Text("Repeat this long label", fontSize = 24.sp, onTextLayout = { wrapped = it })
        Text(
            "Uncharacteristically",
            fontSize = 24.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            onTextLayout = { clipped = it },
        )
      }
    }

    compose.runOnIdle {
      assertTrue("The narrow label should wrap", wrapped.lineCount > 1)
      assertTrue("The long word should be truncated", clipped.isLineEllipsized(0))
    }
  }

  @Test
  fun wrappingTextCanPushAnActionOutsideTheVisibleArea() {
    compose.setContent {
      Box(Modifier.width(100.dp).height(76.dp).clipToBounds()) {
        Column {
          Text("Please confirm your changes", fontSize = 24.sp)
          Text("Save", Modifier.testTag("save"), fontSize = 16.sp)
        }
      }
    }

    val action = compose.onNodeWithTag("save")
    action.fetchSemanticsNode()
    assertThrows(AssertionError::class.java) { action.assertIsFullyVisible() }
  }
}
