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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.reminder.NotificationCategory
import com.github.se.oncompanion.model.reminder.ReminderPermissionHistory
import com.github.se.oncompanion.model.reminder.ReminderPermissionHistoryProvider
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.LakeBanner
import com.github.se.oncompanion.ui.common.LakeButtonDefaults
import com.github.se.oncompanion.ui.reminder.ReminderAccess
import com.github.se.oncompanion.ui.reminder.openReminderSettings
import com.github.se.oncompanion.ui.reminder.reminderAccess

/**
 * The patient's Notifications settings: one switch per kind of reminder (design: M3, "13 · #134 All
 * enabled"), then one for the symptoms summary card of the Overview. Turning a reminder on asks
 * Android for the notification permission the first time; once refused, the screen says so and
 * opens Android's settings instead.
 *
 * @param history optional storage override; otherwise uses the shared device history provider
 */
@Composable
fun NotificationSettingsScreen(
    viewModel: NotificationSettingsViewModel,
    onBack: () -> Unit,
    history: ReminderPermissionHistory? = null,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val android = rememberReminderAccessRequest(history, viewModel::refresh)
  NotificationSettingsContent(
      state,
      onBack,
      onSwitch = { category, enabled ->
        viewModel.setEnabled(category, enabled)
        if (enabled) android.offerIfNeeded()
      },
      onRetry = viewModel::retry,
      onAllow = android.ask,
      // Not a notification: Android's permission isn't needed for it
      onSummaryCard = viewModel::setSummaryCard,
  )
}

/**
 * Stateless Notifications settings, for every state of [NotificationSettingsUiState]: the
 * reminders, then the symptoms summary card of the Overview, turned on or off with [onSummaryCard].
 */
@Composable
internal fun NotificationSettingsContent(
    state: NotificationSettingsUiState,
    onBack: () -> Unit,
    onSwitch: (NotificationCategory, Boolean) -> Unit,
    onRetry: () -> Unit,
    onAllow: () -> Unit,
    onSummaryCard: (Boolean) -> Unit,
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
      AndroidAccessBanner(state.anyOn, state.access, onAllow)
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
      // Apart from the reminders: it is shown in the app, not sent as a notification
      Surface(
          shape = MaterialTheme.shapes.large,
          color = MaterialTheme.colorScheme.surfaceContainerLowest,
      ) {
        SettingSwitch(
            label = stringResource(R.string.notification_settings_summary_card),
            description = stringResource(R.string.notification_settings_summary_card_hint),
            on = preferences.summaryCard,
            onSwitch = onSummaryCard,
            tag = C.Tag.notification_settings_summary_card,
        )
      }
    }
  }
}

/**
 * While [anyOn], says when Android's [access] keeps the reminders from ringing, and how to allow
 * it.
 */
@Composable
internal fun AndroidAccessBanner(anyOn: Boolean, access: ReminderAccess?, onAllow: () -> Unit) {
  if (!anyOn || access == null || access == ReminderAccess.READY) return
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

/**
 * One kind of reminder that the whole row toggles, described by [hint] when given; with
 * [notShared], it is disabled and says why.
 */
@Composable
internal fun CategorySwitch(
    category: NotificationCategory,
    on: Boolean,
    onSwitch: (NotificationCategory, Boolean) -> Unit,
    tag: String = C.Tag.notificationSettingsSwitch(category.name),
    notShared: String? = null,
    hint: Int? = null,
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
  SettingSwitch(
      label = stringResource(label),
      description = notShared ?: stringResource(hint ?: description),
      on = on,
      onSwitch = { onSwitch(category, it) },
      tag = tag,
      enabled = notShared == null,
  )
}

/**
 * A choice that the whole row toggles, with its [label] and [description]; when not [enabled], it
 * is faded and can't be changed.
 */
@Composable
internal fun SettingSwitch(
    label: String,
    description: String,
    on: Boolean,
    onSwitch: (Boolean) -> Unit,
    tag: String,
    enabled: Boolean = true,
) {
  ListItem(
      headlineContent = { Text(label) },
      supportingContent = { Text(description) },
      // The row handles the tap, so the switch only shows the state
      trailingContent = { Switch(checked = on, onCheckedChange = null, enabled = enabled) },
      colors =
          ListItemDefaults.colors(
              containerColor = MaterialTheme.colorScheme.surfaceContainerLowest
          ),
      modifier =
          // Disabled: faded as a whole, like a disabled button
          Modifier.alpha(if (enabled) 1f else LakeButtonDefaults.DISABLED_ALPHA)
              .toggleable(
                  value = on,
                  enabled = enabled,
                  role = Role.Switch,
                  onValueChange = onSwitch,
              )
              .testTag(tag),
  )
}

/**
 * Opens Android's dialog or settings on a tap ([ask]), or only while never asked ([offerIfNeeded]).
 */
internal class ReminderAccessRequest(val ask: () -> Unit, val offerIfNeeded: () -> Unit)

/** Gives [onAccess] Android's access on resume and after its dialog; [history] is for tests. */
@Composable
internal fun rememberReminderAccessRequest(
    history: ReminderPermissionHistory?,
    onAccess: (ReminderAccess) -> Unit,
): ReminderAccessRequest {
  val context = LocalContext.current
  val requestHistory =
      history ?: remember(context) { ReminderPermissionHistoryProvider.of(context) }
  val launcher =
      rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        onAccess(reminderAccess(context, requestHistory))
      }
  // Android's settings or the permission dialog may have changed the access meanwhile
  LifecycleResumeEffect(requestHistory) {
    onAccess(reminderAccess(context, requestHistory))
    onPauseOrDispose {}
  }
  val ask = {
    val access = reminderAccess(context, requestHistory)
    if (access == ReminderAccess.OFFER && Build.VERSION.SDK_INT >= 33) {
      requestHistory.markRequested()
      launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
    } else if (access != ReminderAccess.READY) openReminderSettings(context, access)
    onAccess(access)
  }
  return ReminderAccessRequest(ask) {
    if (reminderAccess(context, requestHistory) == ReminderAccess.OFFER) ask()
  }
}
