// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.session.SyncState
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.lakeColors

/**
 * "Saved on this phone. It will sync when you're online.", under a main tab's title while
 * [syncStatus] is [SyncState.PENDING] (design: M3, "Sync status / Waiting"); nothing otherwise. A
 * calm note, not an error: the change is safe on the phone. TalkBack reads it when it appears.
 *
 * @param color the text's and the icon's; On Horizon by default, for the sky of the Paper lake
 */
@Composable
fun SyncStatusLine(
    syncStatus: SyncState,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.lakeColors.onHorizon,
) {
  if (syncStatus != SyncState.PENDING) return
  // Sized in sp, so it grows with the text beside it
  val iconSize = with(LocalDensity.current) { ICON_SIZE.toDp() }
  Row(
      modifier.testTag(C.Tag.sync_status_line).semantics(mergeDescendants = true) {
        liveRegion = LiveRegionMode.Polite
      },
      horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Icon(
        painterResource(R.drawable.ic_cloud_upload),
        contentDescription = null,
        tint = color,
        modifier = Modifier.size(iconSize).testTag(C.Tag.sync_status_icon),
    )
    Text(
        stringResource(R.string.sync_status_pending),
        color = color,
        style = MaterialTheme.typography.bodySmall,
    )
  }
}

private val ICON_SIZE = 18.sp
