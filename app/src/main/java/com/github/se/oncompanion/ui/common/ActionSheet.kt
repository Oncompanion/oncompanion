// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.common

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.github.se.oncompanion.R
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.lakeColors
import kotlinx.coroutines.launch

/**
 * A sheet of actions that slides down before it acts: [content] gets `leaveThen`, which hides the
 * sheet like a swipe, then runs the action once. Without a pending action, the sheet's own
 * dismissal calls [onDismiss].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionSheet(
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.(leaveThen: (() -> Unit) -> Unit) -> Unit,
) {
  // Opens whole: half of a phone held sideways shows only the first row
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val scope = rememberCoroutineScope()
  // What to do once the sheet has slid down
  var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
  // Once only: the sheet's own dismissal and the end of the slide can both end it
  val finish = {
    val action = pending ?: onDismiss
    pending = null
    action()
  }
  val leaveThen: (() -> Unit) -> Unit = { action ->
    pending = action
    // Turned mid-slide, the sheet is open again with nothing done
    scope
        .launch { sheetState.hide() }
        .invokeOnCompletion { if (it == null && pending != null) finish() }
  }
  ModalBottomSheet(
      onDismissRequest = finish,
      sheetState = sheetState,
      containerColor = MaterialTheme.lakeColors.stone.page,
  ) {
    content(leaveThen)
  }
}

/**
 * One action of a sheet: an icon on a disc, [title] and its [hint] if any, then a chevron if it
 * opens a screen. 64 dp high at least (design: M3, "Overview · Caregiver · Whose care? · Whose
 * care? sheet").
 */
@Composable
fun ActionSheetRow(
    @DrawableRes icon: Int,
    title: String,
    hint: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    withChevron: Boolean = false,
) {
  Row(
      modifier =
          modifier
              .fillMaxWidth()
              .heightIn(min = ACTION_ROW_HEIGHT)
              .clip(MaterialTheme.shapes.large)
              .clickable(onClick = onClick)
              .padding(horizontal = Spacing.sm),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(Spacing.md),
  ) {
    // Decorative, as the chevron: the title says what the row does
    Box(
        Modifier.size(ACTION_DISC_SIZE)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
      Icon(painterResource(icon), null, tint = MaterialTheme.lakeColors.primaryText)
    }
    Column(Modifier.weight(1f).padding(vertical = Spacing.sm)) {
      Text(
          title,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.lakeColors.primaryText,
      )
      if (hint != null) {
        Text(
            hint,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
    if (withChevron) {
      Icon(
          painterResource(R.drawable.ic_chevron_right),
          null,
          tint = MaterialTheme.lakeColors.primaryText,
      )
    }
  }
}

/** The height of a sheet's row, at least. */
private val ACTION_ROW_HEIGHT = 64.dp

/** The disc behind a row's icon or initial. */
private val ACTION_DISC_SIZE = 40.dp
