// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.common

import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.github.se.oncompanion.R
import com.github.se.oncompanion.ui.theme.Spacing
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** The test tags of a picker dialog: the picker itself and its two buttons. */
data class PickerTestTags(val picker: String, val confirm: String, val cancel: String)

/**
 * A dialog to pick a calendar day, starting on [date] (design: Brand & Theme, "Log symptoms – Date
 * picker"): white, with the weekday and the selected day in the app's date format, and no switch to
 * typing the date. [onConfirm] gets the picked day. Dismissing or cancelling calls [onDismiss]. The
 * caller closes the dialog in both cases.
 *
 * @param earliestDate the first day that can be picked (e.g. the start of a period, when picking
 *   its end), or `null` for no limit
 * @param latestDate the last day that can be picked (e.g. today, for something that already
 *   happened), or `null` for no limit
 * @param title what the day is for, over the selected day, when "Select date" isn't enough (e.g.
 *   "Start day" then "End day" when picking two)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayPickerDialog(
    date: LocalDate,
    onConfirm: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
    confirmLabel: String,
    cancelLabel: String,
    testTags: PickerTestTags,
    earliestDate: LocalDate? = null,
    latestDate: LocalDate? = null,
    title: String = stringResource(R.string.day_picker_title),
) {
  val pickerState =
      rememberDatePickerState(
          initialSelectedDateMillis = date.toPickerMillis(),
          selectableDates =
              if (earliestDate == null && latestDate == null) DatePickerDefaults.AllDates
              else selectableBetween(earliestDate, latestDate),
      )
  val colors =
      DatePickerDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest)
  DatePickerDialog(
      onDismissRequest = onDismiss,
      colors = colors,
      confirmButton = {
        LakeButton(
            style = LakeButtonStyle.Text,
            text = confirmLabel,
            onClick = {
              val millis = pickerState.selectedDateMillis
              if (millis == null) onDismiss() else onConfirm(millis.toPickerDate())
            },
            modifier = Modifier.testTag(testTags.confirm),
        )
      },
      dismissButton = {
        LakeButton(
            style = LakeButtonStyle.Text,
            text = cancelLabel,
            onClick = onDismiss,
            modifier = Modifier.testTag(testTags.cancel),
        )
      },
  ) {
    // Scrolls on a short window (a phone held sideways), where it would otherwise be squeezed and
    // its rows overlap each other and the buttons
    DatePicker(
        state = pickerState,
        colors = colors,
        showModeToggle = false,
        title = {
          Text(
              title,
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(start = Spacing.xl, end = Spacing.md, top = Spacing.lg),
          )
        },
        headline = {
          val selectedDay = (pickerState.selectedDateMillis ?: date.toPickerMillis()).toPickerDate()
          val formats = LocalDateTimeFormats.current
          Text(
              if (formats == null) {
                selectedDay.format(rememberDayFormatter(HEADLINE_SKELETON))
              } else {
                stringResource(
                    R.string.day_picker_headline,
                    rememberAppDateFormatter("EEE").format(selectedDay),
                    formats.date(selectedDay),
                )
              },
              style = MaterialTheme.typography.headlineSmall,
              color = MaterialTheme.colorScheme.onSurface,
              modifier =
                  Modifier.padding(start = Spacing.xl, end = Spacing.md, bottom = Spacing.md),
          )
        },
        modifier = Modifier.verticalScroll(rememberScrollState()).testTag(testTags.picker),
    )
  }
}

// The fields of the headline: the phone's language decides their order and punctuation
private const val HEADLINE_SKELETON = "EEEdMMMyyyy"

/**
 * Only the days from [earliestDate] to [latestDate] (and their years) can be picked; a `null` end
 * has no limit.
 */
@OptIn(ExperimentalMaterial3Api::class)
internal fun selectableBetween(earliestDate: LocalDate?, latestDate: LocalDate?): SelectableDates {
  val earliestMillis = earliestDate?.toPickerMillis() ?: Long.MIN_VALUE
  val latestMillis = latestDate?.toPickerMillis() ?: Long.MAX_VALUE
  return object : SelectableDates {
    override fun isSelectableDate(utcTimeMillis: Long) =
        utcTimeMillis in earliestMillis..latestMillis

    override fun isSelectableYear(year: Int) =
        year in (earliestDate?.year ?: Int.MIN_VALUE)..(latestDate?.year ?: Int.MAX_VALUE)
  }
}

// The Material date picker counts days in UTC, whatever the phone's time zone
private fun LocalDate.toPickerMillis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

private fun Long.toPickerDate() = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()
