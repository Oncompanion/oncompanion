// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.common

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color

/**
 * The app's bottom sheet: a [ModalBottomSheet] that a swipe down closes, whatever its height.
 *
 * Material pads a sheet's content by the status bar only while the sheet is under it, so a sheet
 * about as tall as the screen grows as it rises and shrinks as it is pulled down, and the place it
 * rests at moves with it: a swipe springs back, or the sheet never settles. Here the sheet stays
 * below the status bar and its content keeps only the bottom inset, so its height never depends on
 * where it is.
 *
 * @param onDismissRequest called once the sheet is closed by a swipe, a tap outside it, or Back.
 * @param sheetState the sheet's state, e.g. to hide it before acting.
 * @param modifier the sheet's modifier, e.g. its test tag.
 * @param containerColor the sheet's background.
 * @param dragHandle the handle above the content, or `null` for none.
 * @param content what the sheet shows.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LakeSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState,
    containerColor: Color,
    modifier: Modifier = Modifier,
    dragHandle: @Composable (() -> Unit)? = { BottomSheetDefaults.DragHandle() },
    content: @Composable ColumnScope.() -> Unit,
) {
  ModalBottomSheet(
      onDismissRequest = onDismissRequest,
      modifier = Modifier.windowInsetsPadding(SheetTopInsets).then(modifier),
      sheetState = sheetState,
      containerColor = containerColor,
      dragHandle = dragHandle,
      contentWindowInsets = { WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom) },
      content = content,
  )
}

/** What a sheet stays below: the status bar and any camera cutout at the top. */
private val SheetTopInsets: WindowInsets
  @Composable get() = WindowInsets.safeDrawing.only(WindowInsetsSides.Top)
