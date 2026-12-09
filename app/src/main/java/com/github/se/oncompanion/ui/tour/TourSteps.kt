// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.tour

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.res.stringResource
import com.github.se.oncompanion.ui.theme.lakeColors

/**
 * One step of a role's tour, before its words are read: the part it rings and its copy.
 *
 * @property target the key the part marks itself with ([tourTarget]); [NO_TARGET] for none
 * @property title the card's title
 * @property text the card's text
 * @property titleArgs what the title's placeholders say, e.g. the name in "Help Alex"
 */
internal data class TourCopy(
    val target: String,
    @StringRes val title: Int,
    @StringRes val text: Int,
    val titleArgs: List<String> = emptyList(),
)

/** The key of the welcome step: nothing marks itself with it, so the card stands in the middle. */
internal const val NO_TARGET = "tour_welcome"

/** These steps in the person's language. */
@Composable
internal fun List<TourCopy>.inWords(): List<TourStep> = map {
  TourStep(
      it.target,
      stringResource(it.title, *it.titleArgs.toTypedArray()),
      stringResource(it.text),
  )
}

/**
 * A bottom sheet drawn open over the tour's sample screen, as a picture: inside the tour nothing
 * can be tapped, and a real sheet opens in a window of its own, out of the tour's reach.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BoxScope.SheetPicture(content: @Composable () -> Unit) {
  val scrim = BottomSheetDefaults.ScrimColor
  Box(Modifier.fillMaxSize().drawBehind { drawRect(scrim) })
  Surface(
      color = MaterialTheme.lakeColors.stone.page,
      shape = BottomSheetDefaults.ExpandedShape,
      modifier =
          Modifier.align(Alignment.BottomCenter)
              .widthIn(max = BottomSheetDefaults.SheetMaxWidth)
              .fillMaxWidth(),
  ) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
      BottomSheetDefaults.DragHandle()
      content()
    }
  }
}
