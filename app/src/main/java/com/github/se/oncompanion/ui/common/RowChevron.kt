// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.common

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.github.se.oncompanion.R

/**
 * The chevron (›) at the end of a list's row or card that opens its item, so it shows it can be
 * tapped: a prescription, a planning entry, a journal entry. Decorative: the row itself says it
 * opens.
 */
@Composable
internal fun RowChevron(modifier: Modifier = Modifier) {
  Icon(
      painterResource(R.drawable.ic_chevron_right),
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = modifier.size(ROW_CHEVRON_SIZE),
  )
}

/** The size of [RowChevron]. */
private val ROW_CHEVRON_SIZE = 20.dp
