// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.common

import android.content.Context
import android.content.res.Resources
import android.provider.Settings
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.github.se.oncompanion.model.settings.DateFormatPreference
import com.github.se.oncompanion.model.settings.TimeFormatPreference
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Formats display values using the saved choices and the current phone defaults. */
internal class DateTimeFormats(
    private val locale: Locale,
    private val deviceDatePattern: String,
    private val deviceUses24Hours: Boolean,
    val dateChoice: DateFormatPreference = DateFormatPreference.FOLLOW_DEVICE,
    private val timeChoice: TimeFormatPreference = TimeFormatPreference.FOLLOW_DEVICE,
) {
  private val dates =
      DateFormatPreference.entries.associateWith { choice ->
        val pattern =
            when (choice) {
              DateFormatPreference.FOLLOW_DEVICE -> deviceDatePattern
              DateFormatPreference.TEXT_DATE -> "d MMM uuuu"
              DateFormatPreference.DAY_MONTH_YEAR -> "dd/MM/uuuu"
              DateFormatPreference.YEAR_MONTH_DAY -> "uuuu-MM-dd"
            }
        DateTimeFormatter.ofPattern(pattern, locale)
      }
  private val clock12 = DateTimeFormatter.ofPattern("h:mm a", locale)
  private val clock24 = DateTimeFormatter.ofPattern("HH:mm", locale)

  /** The effective clock mode, shared by time labels and pickers. */
  val is24Hour: Boolean
    get() = uses24Hours(timeChoice)

  /** Displays a calendar day using the saved format or an explicit Settings preview choice. */
  fun date(value: LocalDate, choice: DateFormatPreference = dateChoice): String =
      value.format(dates.getValue(choice))

  /** Displays a time of day using the saved format or an explicit Settings preview choice. */
  fun time(value: LocalTime, choice: TimeFormatPreference = timeChoice): String =
      value.format(if (uses24Hours(choice)) clock24 else clock12)

  /** Formats an already-local date and time for an on-screen label. */
  fun dateTime(value: LocalDateTime): String =
      "${date(value.toLocalDate())} · ${time(value.toLocalTime())}"

  /** [time], which no line break splits into "4:30" and "PM". */
  fun timeUnbroken(value: LocalTime): String = time(value).replace(' ', '\u00A0')

  /** [dateTime], where only the time is kept on one line: the date may still wrap. */
  fun dateTimeUnbroken(value: LocalDateTime): String {
    val time = value.toLocalTime()
    return dateTime(value).replace(time(time), timeUnbroken(time))
  }

  /** Uses the same clock pattern for components that format temporal values directly. */
  fun clockFormatter(): DateTimeFormatter = if (is24Hour) clock24 else clock12

  private fun uses24Hours(choice: TimeFormatPreference): Boolean =
      when (choice) {
        TimeFormatPreference.FOLLOW_DEVICE -> deviceUses24Hours
        TimeFormatPreference.TWELVE_HOUR -> false
        TimeFormatPreference.TWENTY_FOUR_HOUR -> true
      }
}

/** Resolves phone defaults, refreshing the phone clock mode when the activity resumes. */
@Composable
internal fun rememberDateTimeFormats(
    dateChoice: DateFormatPreference = DateFormatPreference.FOLLOW_DEVICE,
    timeChoice: TimeFormatPreference = TimeFormatPreference.FOLLOW_DEVICE,
): DateTimeFormats {
  val context = LocalContext.current
  val locale = LocalConfiguration.current.locales[0]
  // Use the system locale even when Oncompanion has its own language override.
  val deviceLocale = Resources.getSystem().configuration.locales[0]
  val pattern = remember(deviceLocale) { DateFormat.getBestDateTimePattern(deviceLocale, "yMMMd") }
  var use24Hours by
      remember(context, deviceLocale) { mutableStateOf(phoneUses24Hours(context, deviceLocale)) }
  LifecycleResumeEffect(context, deviceLocale) {
    use24Hours = phoneUses24Hours(context, deviceLocale)
    onPauseOrDispose {}
  }
  // The clock and saved choices together select the active formats.
  val choices = Triple(use24Hours, dateChoice, timeChoice)
  return remember(locale, pattern, choices) {
    DateTimeFormats(locale, pattern, use24Hours, dateChoice, timeChoice)
  }
}

// The phone's clock override takes precedence over the locale's preferred hour cycle.
private fun phoneUses24Hours(context: Context, deviceLocale: Locale): Boolean {
  val setting = Settings.System.getString(context.contentResolver, Settings.System.TIME_12_24)
  return setting?.let { it == "24" }
      ?: hour24Pattern.containsMatchIn(DateFormat.getBestDateTimePattern(deviceLocale, "j"))
}

private val hour24Pattern = Regex("[Hk]")

/** The resolved date and time preferences supplied by the app root. */
internal val LocalDateTimeFormats = compositionLocalOf<DateTimeFormats?> { null }

/** Reads the active formats, using the device defaults for standalone screen content. */
@Composable
internal fun displayDateTimeFormats(): DateTimeFormats =
    LocalDateTimeFormats.current ?: rememberDateTimeFormats()
