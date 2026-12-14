// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.navigation

import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hierarchy
import com.github.se.oncompanion.ui.reminder.ReminderTarget

/**
 * A notification waits for a graph and cannot skip account resolution, sign-in, onboarding or the
 * guided tour: it opens once the tour is left.
 */
internal fun canOpenReminder(destination: NavDestination?): Boolean =
    destination != null &&
        destination.hierarchy.none {
          it.route in setOf(Route.AUTH, Route.ONBOARDING, Route.ACCOUNT_CHECK, Screen.TOUR)
        }

/** The screen a tapped reminder opens. */
internal fun ReminderTarget.route(): String =
    when (kind) {
      ReminderTarget.Kind.APPOINTMENT -> Screen.appointmentDetail(id)
      ReminderTarget.Kind.CAREGIVER_APPOINTMENT -> Screen.appointmentDetail(id.substringAfter('/'))
      ReminderTarget.Kind.CAREGIVER_EVENT -> Screen.eventDetail(id.substringAfter('/'))
      ReminderTarget.Kind.EVENT -> Screen.eventDetail(id)
      ReminderTarget.Kind.PRESCRIPTION -> Screen.prescriptionDetail(id)
      ReminderTarget.Kind.CAREGIVER_PRESCRIPTION ->
          Screen.prescriptionDetail(id.substringAfter('/'))
      // A deleted appointment gives the default summary: the summary doesn't need it to exist
      ReminderTarget.Kind.SYMPTOM_SUMMARY -> Screen.symptomSummary(id)
    }
