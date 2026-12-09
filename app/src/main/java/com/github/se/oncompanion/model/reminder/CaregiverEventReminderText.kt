// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.model.reminder

import android.content.Context
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.event.Event

/** Formats a shared confirmed event without reading private patient profile data. */
fun interface CaregiverEventReminderText {
  /** Starts the notification with [patientFirstName] and includes the recorded [event] details. */
  fun format(patientFirstName: String, event: Event): ReminderText
}

/**
 * Reuses patient event date/time and location formatting with a localized patient-prefixed title.
 *
 * @param context supplies localized resources; only its application context is retained
 */
class AndroidCaregiverEventReminderText(context: Context) : CaregiverEventReminderText {
  private val context = context.applicationContext
  private val eventText = AndroidEventReminderText(context)

  override fun format(patientFirstName: String, event: Event): ReminderText {
    val content = eventText.format(event)
    return content.copy(
        title =
            context.getString(
                R.string.caregiver_event_reminder_title,
                patientFirstName,
                content.title,
            )
    )
  }
}
