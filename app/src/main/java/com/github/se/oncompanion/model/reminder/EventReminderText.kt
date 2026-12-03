// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.model.reminder

import android.content.Context
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.event.Event
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** Formats only the event's recorded title, local date/time and optional location. */
fun interface EventReminderText {
  /** No registration attribution, personal notes or advice is included. */
  fun format(event: Event): ReminderText
}

/**
 * Formats an event in the device locale using the repository's display-zone local times.
 *
 * @param context supplies localized Android resources; only its application context is retained
 */
class AndroidEventReminderText(context: Context) : EventReminderText {
  private val context = context.applicationContext

  override fun format(event: Event): ReminderText {
    val dateTime =
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(context.resources.configuration.locales[0])
            .format(event.startDateTime)
    val body =
        if (event.place.isBlank()) dateTime
        else context.getString(R.string.event_reminder_with_location, dateTime, event.place)
    return ReminderText(event.title, body)
  }
}
