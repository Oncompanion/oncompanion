// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.overview

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.github.se.oncompanion.R
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.CardLink
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.cardTitle

/**
 * "Your symptoms summary for <title>", shown around the start of [card]'s appointment so the
 * patient has the summary at hand (design: M3, "Overview · Patient · Home · Symptoms summary
 * ready"). Tapping it, or "Open summary ›", calls [onOpen]; the close button calls [onDismiss].
 *
 * @param modifier e.g. to overlap the header's lower edge, as the first card
 */
@Composable
internal fun SummaryCardView(
    card: SummaryCard,
    onOpen: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
  DayCard(modifier.testTag(C.Tag.overview_summary_card), onClick = onOpen) {
    Row(
        Modifier.padding(
            start = Spacing.lg,
            end = Spacing.xs,
            top = Spacing.md,
            bottom = Spacing.md,
        ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
      CardBadge(R.drawable.ic_heart)
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
        Text(
            stringResource(R.string.overview_summary_card_title, card.title),
            style = MaterialTheme.typography.cardTitle,
            color = MaterialTheme.colorScheme.onSurface,
        )
        CardLink(stringResource(R.string.overview_summary_card_open), onOpen, Modifier)
      }
      IconButton(onClick = onDismiss, Modifier.testTag(C.Tag.overview_summary_card_dismiss)) {
        Icon(
            painterResource(R.drawable.ic_close),
            contentDescription = stringResource(R.string.overview_summary_card_dismiss),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}
