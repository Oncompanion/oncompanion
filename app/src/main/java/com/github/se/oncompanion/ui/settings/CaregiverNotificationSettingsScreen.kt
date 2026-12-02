// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.reminder.NotificationCategory
import com.github.se.oncompanion.model.reminder.ReminderPermissionHistory
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.carecircle.label

/**
 * A caregiver's Notifications settings: one group of switches for each patient they follow (design:
 * M3, "21 · #746 Caregiver · Notifications"). Turning one on asks Android for the notification
 * permission the first time, as on the patient's screen.
 *
 * @param history optional storage override; otherwise uses the shared device history provider
 */
@Composable
fun CaregiverNotificationSettingsScreen(
    viewModel: CaregiverNotificationSettingsViewModel,
    onBack: () -> Unit,
    history: ReminderPermissionHistory? = null,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val android = rememberReminderAccessRequest(history, viewModel::refresh)
  CaregiverNotificationSettingsContent(
      state,
      onBack,
      onSwitch = { patientUid, category, enabled ->
        viewModel.setEnabled(patientUid, category, enabled)
        if (enabled) android.offerIfNeeded()
      },
      onRetry = viewModel::retry,
      onAllow = android.ask,
  )
}

/** Stateless caregiver Notifications settings, for every state of its UI state. */
@Composable
internal fun CaregiverNotificationSettingsContent(
    state: CaregiverNotificationSettingsUiState,
    onBack: () -> Unit,
    onSwitch: (patientUid: String, NotificationCategory, Boolean) -> Unit,
    onRetry: () -> Unit,
    onAllow: () -> Unit,
) {
  SettingsLayout(
      stringResource(R.string.notification_settings_title),
      onBack,
      Modifier.testTag(C.Tag.notification_settings_screen),
  ) {
    val patients = state.patients
    when {
      state.readFailed -> {
        Text(stringResource(R.string.settings_read_error), color = MaterialTheme.colorScheme.error)
        TextButton(onRetry, Modifier.testTag(C.Tag.settings_retry)) {
          Text(stringResource(R.string.settings_retry))
        }
      }
      patients == null -> CircularProgressIndicator(Modifier.testTag(C.Tag.settings_loading))
      patients.isEmpty() -> Note(R.string.caregiver_notification_settings_nobody)
      else -> {
        Note(R.string.caregiver_notification_settings_intro)
        AndroidAccessBanner(state.anyOn, state.access, onAllow)
        patients.forEach { patient -> PatientGroup(patient, onSwitch) }
        Note(R.string.caregiver_notification_settings_own)
      }
    }
  }
}

@Composable
private fun Note(text: Int) {
  Text(
      stringResource(text),
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      style = MaterialTheme.typography.bodyMedium,
  )
}

/** One followed patient: their first name, then a switch per kind of reminder. */
@Composable
private fun PatientGroup(
    patient: FollowedReminders,
    onSwitch: (patientUid: String, NotificationCategory, Boolean) -> Unit,
) {
  Text(
      patient.firstName,
      style = MaterialTheme.typography.titleMedium,
      modifier = Modifier.semantics { heading() },
  )
  Surface(
      shape = MaterialTheme.shapes.large,
      color = MaterialTheme.colorScheme.surfaceContainerLowest,
  ) {
    Column {
      NotificationCategory.entries.forEach { category ->
        CategorySwitch(
            category,
            patient.isOn(category),
            { _, on -> onSwitch(patient.patientUid, category, on) },
            C.Tag.notificationSettingsSwitch("${patient.patientUid}_${category.name}"),
            notShared =
                if (patient.isShared(category)) null
                else
                    stringResource(
                        R.string.caregiver_notification_settings_not_shared,
                        patient.firstName,
                        stringResource(FollowedReminders.sectionOf(category).label),
                    ),
            // About the patient's reminders, not the caregiver's own
            hint =
                when (category) {
                  NotificationCategory.APPOINTMENTS ->
                      R.string.caregiver_notification_settings_appointments_hint
                  NotificationCategory.EVENTS ->
                      R.string.caregiver_notification_settings_events_hint
                  NotificationCategory.MEDICATIONS ->
                      R.string.caregiver_notification_settings_medications_hint
                },
        )
      }
    }
  }
}
