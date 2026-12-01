// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.settings

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.reminder.NotificationCategory
import com.github.se.oncompanion.model.reminder.NotificationPreferences
import com.github.se.oncompanion.model.reminder.ReminderPermissionHistory
import com.github.se.oncompanion.model.reminder.ReminderPermissionHistoryProvider
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.LakeBanner
import com.github.se.oncompanion.ui.reminder.ReminderAccess
import com.github.se.oncompanion.ui.reminder.openReminderSettings
import com.github.se.oncompanion.ui.reminder.reminderAccess

/**
 * The patient's Notifications settings: one switch per kind of reminder (design: M3, "13 · #134 All
 * enabled"). Turning one on asks Android for the notification permission the first time; once
 * refused, the screen says so and opens Android's settings instead.
 *
 * @param history optional storage override; otherwise uses the shared device history provider
 */
@Composable
fun NotificationSettingsScreen(
    viewModel: NotificationSettingsViewModel,
    onBack: () -> Unit,
    history: ReminderPermissionHistory? = null,
) {
  val context = LocalContext.current
  val requestHistory =
      history ?: remember(context) { ReminderPermissionHistoryProvider.of(context) }
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val launcher =
      rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        viewModel.refresh(reminderAccess(context, requestHistory))
      }
  // Android's settings or the permission dialog may have changed the access meanwhile
  LifecycleResumeEffect(viewModel, requestHistory) {
    viewModel.refresh(reminderAccess(context, requestHistory))
    onPauseOrDispose {}
  }
  // Only an explicit tap opens Android's dialog or settings
  val askAndroid = {
    val access = reminderAccess(context, requestHistory)
    if (access == ReminderAccess.OFFER && Build.VERSION.SDK_INT >= 33) {
      requestHistory.markRequested()
      launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    } else if (access != ReminderAccess.READY) openReminderSettings(context, access)
    viewModel.refresh(access)
  }
  NotificationSettingsContent(
      state,
      onBack,
      onSwitch = { category, enabled ->
        viewModel.set(category, enabled)
        if (enabled && reminderAccess(context, requestHistory) == ReminderAccess.OFFER) askAndroid()
      },
      onRetry = viewModel::retry,
      onAllow = askAndroid,
  )
}

/** Stateless Notifications settings, for every state of [NotificationSettingsUiState]. */
@Composable
internal fun NotificationSettingsContent(
    state: NotificationSettingsUiState,
    onBack: () -> Unit,
    onSwitch: (NotificationCategory, Boolean) -> Unit,
    onRetry: () -> Unit,
    onAllow: () -> Unit,
) {
  SettingsLayout(
      stringResource(R.string.notification_settings_title),
      onBack,
      Modifier.testTag(C.Tag.notification_settings_screen),
  ) {
    val preferences = state.preferences
    if (state.readFailed) {
      Text(stringResource(R.string.settings_read_error), color = MaterialTheme.colorScheme.error)
      TextButton(onRetry, Modifier.testTag(C.Tag.settings_retry)) {
        Text(stringResource(R.string.settings_retry))
      }
    } else if (preferences == null) {
      CircularProgressIndicator(Modifier.testTag(C.Tag.settings_loading))
    } else {
      Text(
          stringResource(R.string.notification_settings_intro),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      AndroidAccessBanner(state, onAllow)
      Surface(
          shape = MaterialTheme.shapes.large,
          color = MaterialTheme.colorScheme.surfaceContainerLowest,
      ) {
        Column {
          NotificationCategory.entries.forEach { category ->
            CategorySwitch(category, preferences.isOn(category), onSwitch)
          }
        }
      }
    }
  }
}

/** Says when Android keeps the reminders that are on from ringing, with the way to allow them. */
@Composable
private fun AndroidAccessBanner(state: NotificationSettingsUiState, onAllow: () -> Unit) {
  val access = state.access
  if (!state.anyOn || access == null || access == ReminderAccess.READY) return
  val offer = access == ReminderAccess.OFFER
  Column(Modifier.testTag(C.Tag.notification_settings_access)) {
    LakeBanner(
        stringResource(
            // Each case names the switch to turn on in Android's settings
            when (access) {
              ReminderAccess.OFFER -> R.string.notification_settings_offer
              ReminderAccess.CHANNEL_BLOCKED -> R.string.notification_settings_channel
              ReminderAccess.EXACT_BLOCKED -> R.string.notification_settings_exact
              else -> R.string.notification_settings_blocked
            }
        ),
        actionLabel =
            stringResource(
                if (offer) R.string.reminder_permission_enable
                else R.string.reminder_permission_settings
            ),
        onAction = onAllow,
        actionTestTag = C.Tag.notification_settings_access_action,
    )
  }
}

/** One kind of reminder; the whole row toggles it. */
@Composable
private fun CategorySwitch(
    category: NotificationCategory,
    on: Boolean,
    onSwitch: (NotificationCategory, Boolean) -> Unit,
) {
  val (label, description) =
      when (category) {
        NotificationCategory.APPOINTMENTS ->
            R.string.notification_settings_appointments to
                R.string.notification_settings_appointments_hint
        NotificationCategory.EVENTS ->
            R.string.notification_settings_events to R.string.notification_settings_events_hint
        NotificationCategory.MEDICATIONS ->
            R.string.notification_settings_medications to
                R.string.notification_settings_medications_hint
      }
  ListItem(
      headlineContent = { Text(stringResource(label)) },
      supportingContent = { Text(stringResource(description)) },
      // The row handles the tap, so the switch only shows the state
      trailingContent = { Switch(checked = on, onCheckedChange = null) },
      colors =
          ListItemDefaults.colors(
              containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
          ),
      modifier =
          Modifier.toggleable(value = on, role = Role.Switch) { onSwitch(category, it) }
              .testTag(C.Tag.notificationSettingsSwitch(category.name)),
  )
}

private fun NotificationPreferences.isOn(category: NotificationCategory) =
    when (category) {
      NotificationCategory.APPOINTMENTS -> appointments
      NotificationCategory.EVENTS -> events
      NotificationCategory.MEDICATIONS -> medications
    }
