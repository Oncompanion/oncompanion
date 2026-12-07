// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.model.reminder

import android.content.Context
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.appointment.Appointment
import java.time.ZoneId

/** Names the patient before the appointment, without reading their private profile. */
fun interface CaregiverAppointmentReminderText {
  /** Formats recorded appointment details in the phone's zone and locale. */
  fun format(patientFirstName: String, appointment: Appointment, zoneId: ZoneId): ReminderText
}

/** Reuses patient date/time/location formatting and localizes the caregiver's title. */
class AndroidCaregiverAppointmentReminderText(context: Context) : CaregiverAppointmentReminderText {
  private val context = context.applicationContext
  private val appointmentText = AndroidAppointmentReminderText(context)

  override fun format(
      patientFirstName: String,
      appointment: Appointment,
      zoneId: ZoneId,
  ): ReminderText {
    val content = appointmentText.format(appointment, zoneId)
    return content.copy(
        title =
            context.getString(
                R.string.caregiver_appointment_reminder_title,
                patientFirstName,
                content.title,
            )
    )
  }
}
