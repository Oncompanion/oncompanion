// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.symptom.SummaryPeriod
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * The days from [first] to [last] joined by [joined], with the month and year said once when they
 * are shared: "12 Oct – 7 Nov", "29 – 30 Oct", or the one day "7 Nov" when they are the same.
 */
@Composable
fun daysBetween(
    first: LocalDate,
    last: LocalDate,
    @StringRes joined: Int = R.string.symptom_summary_days,
): String = daysBetween(first, last, LocalResources.current, joined = joined)

/**
 * The days from [first] to [last] read from [resources], in their language: for text made outside a
 * composable. With [withYear], the year is said once at the end even when it is this year ("12 Oct
 * – 7 Nov 2026"), for a document read later.
 */
fun daysBetween(
    first: LocalDate,
    last: LocalDate,
    resources: Resources,
    withYear: Boolean = false,
    @StringRes joined: Int = R.string.symptom_summary_days,
): String {
  val locale = resources.configuration.locales[0]
  val day = DateTimeFormatter.ofPattern("d MMM", locale)
  val dayOfMonth = DateTimeFormatter.ofPattern("d", locale)
  val dayWithYear = DateTimeFormatter.ofPattern("d MMM yyyy", locale)
  val lastDay = if (withYear) dayWithYear else day
  return when {
    first == last -> lastDay.format(first)
    first.year != last.year ->
        resources.getString(joined, dayWithYear.format(first), dayWithYear.format(last))
    first.month == last.month ->
        resources.getString(joined, dayOfMonth.format(first), lastDay.format(last))
    else -> resources.getString(joined, day.format(first), lastDay.format(last))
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
