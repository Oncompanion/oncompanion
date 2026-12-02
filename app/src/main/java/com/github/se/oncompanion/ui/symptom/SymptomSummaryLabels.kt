// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.symptom.SummaryPeriod
import com.github.se.oncompanion.ui.common.rememberAppDateFormatter
import java.time.LocalDate

/**
 * The days from [first] to [last] joined by [joined], with the month and year said once when they
 * are shared: "12 Oct – 7 Nov", "29 – 30 Oct", or the one day "7 Nov" when they are the same.
 */
@Composable
fun daysBetween(
    first: LocalDate,
    last: LocalDate,
    @StringRes joined: Int = R.string.symptom_summary_days,
): String {
  val day = rememberAppDateFormatter("d MMM")
  val dayOfMonth = rememberAppDateFormatter("d")
  val withYear = rememberAppDateFormatter("d MMM yyyy")
  return when {
    first == last -> day.format(first)
    first.year != last.year -> stringResource(joined, withYear.format(first), withYear.format(last))
    first.month == last.month -> stringResource(joined, dayOfMonth.format(first), day.format(last))
    else -> stringResource(joined, day.format(first), day.format(last))
  }
}

/** What the period field calls [period]: "since your last appointment", "last 7 days"… */
@get:StringRes
internal val SummaryPeriod.fieldName: Int
  get() =
      when (this) {
        SummaryPeriod.SinceLastAppointment -> R.string.symptom_summary_period_since_last
        SummaryPeriod.LastSevenDays -> R.string.symptom_summary_period_last_7
        SummaryPeriod.LastThirtyDays -> R.string.symptom_summary_period_last_30
        is SummaryPeriod.Dates -> R.string.symptom_summary_period_dates
      }
