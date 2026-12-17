// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.ui.prescription.scan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.github.se.oncompanion.R
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.LakeButton
import com.github.se.oncompanion.ui.common.LakeButtonStyle
import com.github.se.oncompanion.ui.common.LakeMessageState
import com.github.se.oncompanion.ui.common.LakeTopAppBar
import com.github.se.oncompanion.ui.theme.Spacing

/**
 * Explains the scan's limits before any camera access (design: M3, "Notice · English · Portrait").
 * [onAccept] saves acknowledgment, or is absent when rereading from Settings. [onBack] leaves
 * without accepting. [saveFailed] keeps retry available; [title] names the rereading destination.
 */
@Composable
fun ScanNoticeContent(
    onAccept: (() -> Unit)?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    saveFailed: Boolean = false,
    title: String? = null,
) {
  // The header and both actions scroll too, so large text never traps a short window.
  Column(
      modifier
          .fillMaxSize()
          .background(MaterialTheme.colorScheme.surface)
          .testTag(C.Tag.prescription_scan_notice)
          .safeDrawingPadding()
          .verticalScroll(rememberScrollState()),
  ) {
    LakeTopAppBar(
        title ?: stringResource(R.string.prescription_scan_notice_screen_title),
        windowInsets = WindowInsets(0),
        navigationIcon = {
          IconButton(onClick = onBack) {
            Icon(
                Icons.AutoMirrored.Filled.ArrowBack,
                stringResource(R.string.prescription_scan_notice_back),
            )
          }
        },
    )
    Column(
        Modifier.fillMaxWidth().padding(Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
      LakeMessageState(title = stringResource(R.string.prescription_scan_notice_title)) {
        Text(
            stringResource(R.string.prescription_scan_notice_body),
            Modifier.fillMaxWidth().testTag(C.Tag.prescription_scan_notice_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (saveFailed && onAccept != null)
          Text(
              stringResource(R.string.prescription_scan_notice_save_failed),
              color = MaterialTheme.colorScheme.error,
              style = MaterialTheme.typography.bodyMedium,
          )
      if (onAccept != null) {
        LakeButton(
            stringResource(R.string.prescription_scan_notice_accept),
            onAccept,
            Modifier.fillMaxWidth()
                .padding(top = Spacing.lg)
                .testTag(C.Tag.prescription_scan_notice_accept),
        )
      }
      LakeButton(
          stringResource(R.string.prescription_scan_notice_back),
          onBack,
          Modifier.fillMaxWidth().testTag(C.Tag.prescription_scan_notice_back),
          style = LakeButtonStyle.Text,
      )
    }
  }
}
