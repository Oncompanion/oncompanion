// Co-authored-by: Codex <noreply@openai.com>

package com.github.se.oncompanion.ui.common

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Tests empty-space taps without taking focus or gestures from descendants. */
@RunWith(AndroidJUnit4::class)
class ClearFocusOnTapOutsideTest {
  @get:Rule val compose = createComposeRule()
  private var clicks = 0
  private lateinit var scroll: androidx.compose.foundation.ScrollState

  private fun content(scrollable: Boolean = true) {
    compose.setContent {
      val state = rememberScrollState()
      SideEffect { scroll = state }
      Scaffold(Modifier.fillMaxSize().clearFocusOnTapOutside()) { padding ->
        Column(
            Modifier.fillMaxSize()
                .padding(padding)
                .then(if (scrollable) Modifier.verticalScroll(state) else Modifier)
        ) {
          Column(Modifier.padding(64.dp)) {
            TextButton({}) { Text("Back") }
            var first by remember { mutableStateOf("") }
            var second by remember { mutableStateOf("") }
            LakeTextField(first, { first = it }, label = { Text("First") })
            LakeTextField(second, { second = it }, label = { Text("Second") })
            Box(Modifier.clickable { clicks++ }) { Button({ clicks++ }) { Text("Action") } }
          }
          Spacer(Modifier.height(1600.dp))
        }
      }
    }
  }

  private fun first() = compose.onNode(hasSetTextAction() and hasText("First"))

  private fun second() = compose.onNode(hasSetTextAction() and hasText("Second"))

  private fun empty() = Offset(1f, 150f)

  private fun focus(scrollable: Boolean = true) {
    content(scrollable)
    first()
        .performTouchInput {
          advanceEventTime(600)
          click()
        }
        .performTextInput("kept")
    first().assertIsFocused()
  }

  @Test
  fun emptyTapClearsFocusWithoutErasingText() {
    focus()
    compose.onRoot().performTouchInput {
      advanceEventTime(600)
      click(empty())
    }
    first().assertIsNotFocused().assertTextContains("kept")
  }

  @Test
  fun anotherFieldReceivesFocusOnItsFirstTap() {
    focus()
    second()
        .performTouchInput {
          advanceEventTime(600)
          click()
        }
        .assertIsFocused()
    first().assertIsNotFocused().assertTextContains("kept")
  }

  @Test
  fun tappingTheFocusedFieldKeepsFocus() {
    focus()
    first()
        .performTouchInput {
          advanceEventTime(600)
          click()
        }
        .assertIsFocused()
  }

  @Test
  fun nestedButtonRunsOnceWithoutClearingFocus() {
    focus()
    compose.onNodeWithText("Action").performTouchInput {
      advanceEventTime(600)
      click()
    }
    first().assertIsFocused()
    compose.runOnIdle { assertEquals(1, clicks) }
  }

  @Test
  fun scrollingDoesNotDismissInput() {
    focus()
    compose.onRoot().performTouchInput {
      advanceEventTime(600)
      swipe(Offset(1f, 400f), Offset(1f, 100f))
    }
    first().assertIsFocused()
    compose.runOnIdle { org.junit.Assert.assertTrue(scroll.value > 0) }
  }

  @Test
  fun draggingEmptySpaceWithoutAScrollHandlerDoesNotDismissInput() {
    focus(scrollable = false)
    compose.onRoot().performTouchInput {
      advanceEventTime(600)
      down(empty())
      moveTo(empty() + Offset(0f, 100f))
      moveTo(empty())
      up()
    }
    first().assertIsFocused()
  }

  @Test
  fun longPressDoesNotDismissInput() {
    focus()
    compose.onRoot().performTouchInput {
      advanceEventTime(600)
      longClick(empty())
    }
    first().assertIsFocused()
  }

  @Test
  fun cancelledGestureDoesNotDismissInput() {
    focus()
    compose.onRoot().performTouchInput {
      advanceEventTime(600)
      down(empty())
      cancel()
    }
    first().assertIsFocused()
  }

  @Test
  fun multiplePointersDoNotDismissInput() {
    focus()
    compose.onRoot().performTouchInput {
      down(0, empty())
      down(1, empty() + Offset(0f, 30f))
      up(1)
      up(0)
    }
    first().assertIsFocused()
  }

  @Test
  fun backgroundDoesNotBecomeAnAccessibilityAction() {
    content()
    compose.onRoot().assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
  }
}
