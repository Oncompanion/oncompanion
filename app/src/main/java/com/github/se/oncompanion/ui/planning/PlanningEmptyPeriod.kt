// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.planning

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.planning.PlanningItem
import com.github.se.oncompanion.model.planning.PlanningTiming
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import com.github.se.oncompanion.ui.common.rememberDayFormatter
import com.github.se.oncompanion.ui.theme.Spacing
import java.time.ZoneId

/**
 * The dashed card over an hour grid with nothing planned on its days, "Nothing planned this week",
 * then what comes [next]: "Next: Oncology check-up, Wed 25 Nov at 10:00.", or nothing when no
 * appointment or event comes in the weeks after (see [PlanningUiState.nextEntry]).
 *
 * @param view the grid's view, which names the period: 3 days or a week
 */
@Composable
internal fun NothingPlannedCard(
    view: PlanningView,
    next: PlanningItem?,
    zoneId: ZoneId,
    modifier: Modifier,
) {
  val shape = MaterialTheme.shapes.large
  val border = MaterialTheme.colorScheme.outline
  val nextDay = rememberDayFormatter(NEXT_DAY_SKELETON)
  val clock = displayDateTimeFormats().clockFormatter()
  Column(
      modifier
          .widthIn(max = CARD_MAX_WIDTH)
          .fillMaxWidth()
          // The whole card, border included, is one element for TalkBack
          .semantics(mergeDescendants = true) {}
          .testTag(C.Tag.planning_grid_empty)
          .background(MaterialTheme.colorScheme.surfaceContainerHigh, shape)
          .drawBehind {
            drawOutline(
                shape.createOutline(size, layoutDirection, this),
                border,
                style =
                    Stroke(
                        BORDER_WIDTH.toPx(),
                        pathEffect =
                            PathEffect.dashPathEffect(floatArrayOf(DASH.toPx(), DASH.toPx())),
                    ),
            )
          }
          .padding(Spacing.lg),
      verticalArrangement = Arrangement.spacedBy(Spacing.xs),
  ) {
    Text(
        stringResource(
            if (view == PlanningView.THREE_DAYS) R.string.planning_grid_nothing_three_days
            else R.string.planning_grid_nothing_week
        ),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
    )
    // The next entry is an appointment or event: always timed
    if (next?.timing is PlanningTiming.Timed) {
      val start = next.timing.instant.atZone(zoneId)
      Text(
          stringResource(
              R.string.planning_grid_next,
              next.title,
              start.format(nextDay),
              start.format(clock),
          ),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

/** The next entry's day in the phone's language: "Wed 25 Nov", or "Wed, Nov 25" in American. */
private const val NEXT_DAY_SKELETON = "EEEdMMM"

// The card's widest size, and the width and dashes of its border
private val CARD_MAX_WIDTH = 400.dp
private val BORDER_WIDTH = 1.5.dp
private val DASH = 4.dp
