// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.ui.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.github.se.oncompanion.R
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.prescription.scan.ScanNoticeContent

/**
 * App information (design: M3, "Settings · About · Scan notice entry"). [onScanNotice] opens the
 * scan explanation; [onBack] returns to Settings. [modifier] identifies the page to its host.
 */
@Composable
fun AboutScreen(onBack: () -> Unit, onScanNotice: () -> Unit, modifier: Modifier = Modifier) {
  SettingsLayout(
      stringResource(R.string.settings_about),
      onBack,
      modifier.testTag(C.Tag.settings_about_screen),
  ) {
    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleLarge)
    Text(
        stringResource(R.string.settings_about_summary),
        style = MaterialTheme.typography.bodyMedium,
    )
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
      SettingsLinkRow(
          stringResource(R.string.settings_scan_notice),
          stringResource(R.string.settings_scan_notice_summary),
          onScanNotice,
          Modifier.testTag(C.Tag.settings_scan_notice),
      )
    }
  }
}

/**
 * Rereads the scan explanation without accepting it or opening a camera (design: M3, "About · Scan
 * notice · Read again"). [onBack] returns to About; [modifier] belongs to the host.
 */
@Composable
fun ScanNoticeScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
  ScanNoticeContent(
      onAccept = null,
      onBack = onBack,
      modifier = modifier,
      title = stringResource(R.string.settings_scan_notice),
  )
}
