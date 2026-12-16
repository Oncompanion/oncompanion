// Co-authored-by: Codex <noreply@openai.com>

package com.github.se.oncompanion.ui.common

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager

/**
 * Dismisses text input on unused space without taking taps from fields or controls. Apply to the
 * form root, outside its content padding, so empty margins also dismiss input.
 */
@Composable
fun Modifier.clearFocusOnTapOutside(): Modifier {
  val focusManager = LocalFocusManager.current
  return pointerInput(focusManager) {
    awaitEachGesture {
      if (awaitUnusedTap()) {
        focusManager.clearFocus()
      }
    }
  }
}

private suspend fun AwaitPointerEventScope.awaitUnusedTap(): Boolean {
  // Final observes consumption after descendants, without consuming their events ourselves.
  val down = awaitFirstDown(pass = PointerEventPass.Final)
  do {
    val event = awaitPointerEvent(PointerEventPass.Final)
    val change = event.changes.singleOrNull() ?: return false
    if (
        change.isConsumed ||
            (change.position - down.position).getDistance() > viewConfiguration.touchSlop ||
            change.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis
    ) {
      return false
    }
  } while (change.pressed)
  return true
}
