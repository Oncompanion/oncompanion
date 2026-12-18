// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.common

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Tests of [keepScrollPosition]. */
@RunWith(AndroidJUnit4::class)
class KeepScrollPositionTest {

  @get:Rule val compose = createComposeRule()

  @Test
  fun shorterContent_keepsItsHeightWhileScrolled_untilItFollowsAnotherScroll() {
    var scroll by mutableStateOf(ScrollState(0))
    var tall by mutableStateOf(true)
    compose.setContent {
      // A 100 dp window over 300 dp of content, then 150 dp
      Box(Modifier.height(100.dp)) {
        Column(Modifier.fillMaxHeight().verticalScroll(scroll).keepScrollPosition(scroll)) {
          Box(Modifier.height(if (tall) 300.dp else 150.dp))
        }
      }
    }
    val end = compose.runOnIdle { with(compose.density) { 200.dp.roundToPx() } }
    compose.runOnIdle { runBlocking { scroll.scrollTo(end) } }

    // Scrolled to the end, it keeps the height it had, so it stays where it was
    tall = false
    compose.runOnIdle {
      assertEquals(end, scroll.value)
      assertEquals(end, scroll.maxValue)
    }

    // At the top of another scroll, it is as tall as what it holds: 50 dp more than the window
    scroll = ScrollState(0)
    compose.runOnIdle { assertEquals(with(compose.density) { 50.dp.roundToPx() }, scroll.maxValue) }
  }
}
