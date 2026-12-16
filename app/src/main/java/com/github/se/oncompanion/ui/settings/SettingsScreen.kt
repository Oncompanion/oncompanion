// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.settings.DateFormatPreference
import com.github.se.oncompanion.model.settings.TimeFormatPreference
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.LakeTopAppBar
import com.github.se.oncompanion.ui.theme.Spacing
import kotlin.math.roundToInt

/**
 * Opens the device preferences; unfinished categories remain hidden. The Notifications row shows
 * only when [onNotifications] is given, the Care circle row only when [onCareCircle] is (a
 * patient), Help's "Take the tour" only when [onTour] is, and its "Help and contacts" only when
 * [onHelpContacts] is.
 */
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onAppearance: () -> Unit,
    onDateTime: () -> Unit,
    modifier: Modifier = Modifier,
    onLanguage: () -> Unit = {},
    onNotifications: (() -> Unit)? = null,
    onCareCircle: (() -> Unit)? = null,
    onTour: (() -> Unit)? = null,
    onHelpContacts: (() -> Unit)? = null,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val textSizePercent = (LocalConfiguration.current.fontScale * 100).roundToInt()
  val languageModel: LanguageViewModel = viewModel()
  val language by languageModel.uiState.collectAsStateWithLifecycle()
  LifecycleResumeEffect(languageModel) {
    languageModel.refresh()
    onPauseOrDispose {}
  }
  SettingsContent(
      state,
      onBack,
      onAppearance,
      viewModel::retry,
      onDateTime,
      modifier,
      language,
      onLanguage,
      textSizePercent = textSizePercent,
      onTextSize = { openTextSizeSettings(context) },
      onNotifications = onNotifications,
      onCareCircle = onCareCircle,
      onTour = onTour,
      onHelpContacts = onHelpContacts,
      onDemoReset = {
        val uid = runCatching {
          com.github.se.oncompanion.model.auth.AuthRepositoryProvider.repository.currentUser?.uid
        }
            .getOrNull()
        val done = com.github.se.oncompanion.demo.DemoBuild.resetScanNotices(context, uid)
        Toast.makeText(
                context,
                if (done)
                    "Demo reset: the scan notices show again. Vlad removes you from his circle before the next run."
                else "Demo reset failed: sign in first",
                Toast.LENGTH_LONG,
            )
            .show()
      },
  )
}

/** Displays only implemented categories and their persisted values. */
@Composable
internal fun SettingsContent(
    state: SettingsUiState,
    onBack: () -> Unit,
    onAppearance: () -> Unit,
    onRetry: () -> Unit,
    onDateTime: () -> Unit,
    modifier: Modifier = Modifier,
    language: AppLanguage = AppLanguage.FOLLOW_DEVICE,
    onLanguage: () -> Unit = {},
    textSizePercent: Int = 100,
    onTextSize: () -> Unit = {},
    onNotifications: (() -> Unit)? = null,
    onCareCircle: (() -> Unit)? = null,
    onTour: (() -> Unit)? = null,
    onHelpContacts: (() -> Unit)? = null,
    onDemoReset: () -> Unit = {},
) {
  SettingsLayout(
      stringResource(R.string.settings_title),
      onBack,
      modifier.testTag(C.Tag.settings_screen),
  ) {
    SettingsFeedback(state, onRetry)
    state.settings?.let { settings ->
      // Demo build: a long press on the intro resets the demo, with nothing on screen to show it
      Text(
          stringResource(R.string.settings_intro),
          modifier =
              Modifier.pointerInput(onDemoReset) {
                detectTapGestures(onLongPress = { onDemoReset() })
              },
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Surface(
          shape = MaterialTheme.shapes.large,
          color = MaterialTheme.colorScheme.surfaceContainerLowest,
      ) {
        Column {
          SettingsLinkRow(
              stringResource(R.string.settings_appearance),
              appearanceLabel(settings.appearance),
              onAppearance,
              Modifier.testTag(C.Tag.settings_appearance),
          )
          Text(
              stringResource(R.string.appearance_phone_scope),
              modifier = Modifier.padding(horizontal = Spacing.lg),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          SettingsLinkRow(
              stringResource(R.string.settings_date_time),
              if (
                  settings.timeFormat == TimeFormatPreference.FOLLOW_DEVICE &&
                      settings.dateFormat == DateFormatPreference.FOLLOW_DEVICE
              )
                  stringResource(R.string.appearance_device)
              else
                  stringResource(
                      R.string.settings_format_summary,
                      timeFormatLabel(settings.timeFormat),
                      dateFormatLabel(settings.dateFormat),
                  ),
              onDateTime,
              Modifier.testTag(C.Tag.settings_date_time),
          )
        }
      }
    }
    if (onNotifications != null) {
      Surface(
          shape = MaterialTheme.shapes.large,
          color = MaterialTheme.colorScheme.surfaceContainerLowest,
      ) {
        SettingsLinkRow(
            stringResource(R.string.notification_settings_title),
            stringResource(R.string.notification_settings_summary),
            onNotifications,
            Modifier.testTag(C.Tag.settings_notifications),
        )
      }
    }
    if (onCareCircle != null) {
      Surface(
          shape = MaterialTheme.shapes.large,
          color = MaterialTheme.colorScheme.surfaceContainerLowest,
      ) {
        SettingsLinkRow(
            stringResource(R.string.care_circle_title),
            stringResource(R.string.settings_care_circle_summary),
            onCareCircle,
            Modifier.testTag(C.Tag.settings_care_circle),
        )
      }
    }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
      SettingsLinkRow(
          stringResource(R.string.settings_language),
          languageLabel(language),
          onLanguage,
          Modifier.testTag(C.Tag.settings_language),
      )
    }
    Text(
        stringResource(R.string.settings_accessibility),
        modifier = Modifier.semantics { heading() },
        style = MaterialTheme.typography.titleMedium,
    )
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
      SettingsLinkRow(
          stringResource(R.string.settings_text_size),
          stringResource(R.string.settings_text_size_percent, textSizePercent),
          onTextSize,
          Modifier.testTag(C.Tag.settings_text_size),
      )
    }
    if (onTour != null || onHelpContacts != null) {
      Text(
          stringResource(R.string.settings_help),
          modifier = Modifier.semantics { heading() },
          style = MaterialTheme.typography.titleMedium,
      )
      Surface(
          shape = MaterialTheme.shapes.large,
          color = MaterialTheme.colorScheme.surfaceContainerLowest,
      ) {
        Column {
          if (onTour != null) {
            SettingsLinkRow(
                stringResource(R.string.settings_tour),
                stringResource(R.string.settings_tour_summary),
                onTour,
                Modifier.testTag(C.Tag.settings_tour),
            )
          }
          if (onHelpContacts != null) {
            SettingsLinkRow(
                stringResource(R.string.settings_help_contacts),
                stringResource(R.string.settings_help_contacts_summary),
                onHelpContacts,
                Modifier.testTag(C.Tag.settings_help_contacts),
            )
          }
        }
      }
    }
  }
}

/** Opens a preference and shows its currently confirmed value. */
@Composable
internal fun SettingsLinkRow(
    title: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
  Row(
      modifier.fillMaxWidth().clickable(onClick = onClick).padding(Spacing.lg),
      horizontalArrangement = Arrangement.spacedBy(Spacing.md),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Column(Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.titleMedium)
      Text(
          value,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
  }
}

private const val TEXT_READING_SETTINGS = "android.settings.TEXT_READING_SETTINGS"

private fun openTextSizeSettings(context: Context) {
  // Older Android versions and some manufacturers expose font size under Accessibility.
  for (action in listOf(TEXT_READING_SETTINGS, Settings.ACTION_ACCESSIBILITY_SETTINGS)) {
    try {
      context.startActivity(Intent(action))
      return
    } catch (_: ActivityNotFoundException) {
      // Try the next Settings destination.
    }
  }
  Toast.makeText(context, R.string.settings_text_size_unavailable, Toast.LENGTH_SHORT).show()
}

/** Shares the lake header and scrollable body between settings destinations. */
@Composable
internal fun SettingsLayout(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
  Scaffold(
      modifier = modifier,
      topBar = {
        LakeTopAppBar(
            title,
            navigationIcon = {
              IconButton(onClick = onBack, modifier = Modifier.testTag(C.Tag.settings_back)) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.settings_back))
              }
            },
        )
      },
  ) { padding ->
    Column(
        Modifier.fillMaxSize()
            .padding(padding)
            .verticalScroll(rememberScrollState())
            .padding(Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.lg),
        content = content,
    )
  }
}
