// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.appointment

import androidx.compose.foundation.clickable
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import com.github.se.oncompanion.R
import com.github.se.oncompanion.resources.C

/**
 * The card that opens the patient's symptoms summary for their appointment, saying how many entries
 * it holds once [count] is known (design: M3, "Symptoms · Summary · Appointment detail"). Tapping
 * it calls [onClick].
 */
@Composable
internal fun AppointmentSummaryItem(count: SummaryCount?, onClick: () -> Unit) {
  ListItem(
      headlineContent = { Text(stringResource(R.string.symptom_summary_title)) },
      // Without a count yet, or if the symptoms can't be read, the card still opens the summary
      supportingContent = count?.let { { Text(countText(it)) } },
      leadingContent = { Icon(painterResource(R.drawable.ic_heart), null) },
      trailingContent = { Icon(painterResource(R.drawable.ic_chevron_right), null) },
      // The detail screen draws the card around it
      colors = ListItemDefaults.colors(containerColor = Color.Transparent),
      modifier =
          Modifier.clickable(
                  onClickLabel = stringResource(R.string.appointment_summary_open),
                  role = Role.Button,
                  onClick = onClick,
              )
              .testTag(C.Tag.appointment_summary_card),
  )
}

/** How many entries [count] holds and over which period, or that there are none. */
@Composable
private fun countText(count: SummaryCount): String =
    if (count.entries == 0) {
      stringResource(
          when (count.period) {
            SummaryCountPeriod.SINCE_LAST_APPOINTMENT ->
                R.string.appointment_summary_none_since_last
            SummaryCountPeriod.LAST_30_DAYS -> R.string.appointment_summary_none_last_30_days
            SummaryCountPeriod.LAST_90_DAYS -> R.string.appointment_summary_none_last_90_days
          }
      )
    } else {
      pluralStringResource(
          when (count.period) {
            SummaryCountPeriod.SINCE_LAST_APPOINTMENT -> R.plurals.appointment_summary_since_last
            SummaryCountPeriod.LAST_30_DAYS -> R.plurals.appointment_summary_last_30_days
            SummaryCountPeriod.LAST_90_DAYS -> R.plurals.appointment_summary_last_90_days
          },
          count.entries,
          count.entries,
      )
    }
