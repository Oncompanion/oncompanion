// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.prescription.scan

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.github.se.oncompanion.R
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.DialogTags
import com.github.se.oncompanion.ui.common.LakeBanner
import com.github.se.oncompanion.ui.common.LakeButton
import com.github.se.oncompanion.ui.common.LakeButtonDefaults
import com.github.se.oncompanion.ui.common.LakeButtonStyle
import com.github.se.oncompanion.ui.common.LakeDialog
import com.github.se.oncompanion.ui.common.LakeMessageState
import com.github.se.oncompanion.ui.common.MessageArea
import com.github.se.oncompanion.ui.theme.Spacing

/**
 * Before the camera opens (design: M2, "Scan – Hold the phone upright"): a prescription
 * photographed sideways is read less well, so the user is asked to hold the phone upright, with a
 * way to not be told again. Only "Got it" keeps that choice: Back and a tap outside close the tip
 * without it, so a box ticked by mistake can still be left behind.
 */
@Composable
internal fun UprightTip(onDismiss: (dontShowAgain: Boolean) -> Unit) {
  // Kept when the phone is rotated, like the dialog itself (the view model keeps it shown)
  var dontShowAgain by rememberSaveable { mutableStateOf(false) }
  LakeDialog(
      title = stringResource(R.string.prescription_scan_tip_title),
      message = stringResource(R.string.prescription_scan_tip_message),
      confirmLabel = stringResource(R.string.prescription_scan_tip_got_it),
      cancelLabel = null,
      onConfirm = { onDismiss(dontShowAgain) },
      onCancel = { onDismiss(false) },
      tags =
          DialogTags(
              dialog = C.Tag.prescription_scan_tip,
              confirm = C.Tag.prescription_scan_tip_got_it,
              cancel = "",
          ),
  ) {
    // The whole line toggles the box, and is read as one checkbox
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .minimumInteractiveComponentSize()
                .toggleable(
                    value = dontShowAgain,
                    role = Role.Checkbox,
                    onValueChange = { dontShowAgain = it },
                )
                .testTag(C.Tag.prescription_scan_tip_dont_show_again),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
      Checkbox(checked = dontShowAgain, onCheckedChange = null)
      Text(
          text = stringResource(R.string.prescription_scan_tip_dont_show_again),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface,
      )
    }
  }
}

/**
 * The camera (design: M3, "Scan · Camera"): its preview on a darker panel, with the framing guide
 * over it and a spinner in the guide while the camera starts, then the framing hint and the
 * shutter. Capture failures replace the hint with inline feedback until retry starts (design: M3,
 * "Scan · Capture failed · Portrait", "Scan · Capture failed · Landscape").
 */
@Composable
internal fun CameraView(
    uiState: ScanUiState,
    onCapture: () -> Unit,
    viewfinder: @Composable (Modifier) -> Unit,
    modifier: Modifier,
) {
  Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
    Box(
        modifier =
            Modifier.weight(1f)
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .testTag(C.Tag.prescription_scan_viewfinder),
        contentAlignment = Alignment.Center,
    ) {
      // Shown while the camera starts too: CameraX only reports it open once the preview has
      // somewhere to draw
      viewfinder(Modifier.fillMaxSize())
      // The guide shows where the page goes even before the camera is ready
      FramingGuide(
          Modifier.fillMaxSize().padding(Spacing.xl).testTag(C.Tag.prescription_scan_framing_guide)
      )
      if (uiState.camera != CameraStatus.READY) {
        CircularProgressIndicator(Modifier.testTag(C.Tag.prescription_scan_camera_starting))
      }
    }
    // Feedback takes the hint's place in the layout, so it never overlays the retry control.
    if (uiState.captureFailed) {
      LakeBanner(
          message = stringResource(R.string.prescription_scan_capture_failed),
          modifier =
              Modifier.padding(Spacing.lg)
                  .testTag(C.Tag.prescription_scan_capture_error)
                  .semantics { liveRegion = LiveRegionMode.Polite },
      )
    } else {
      Text(
          text = stringResource(R.string.prescription_scan_frame_hint),
          style = MaterialTheme.typography.bodyMedium,
          modifier = Modifier.padding(Spacing.lg),
      )
    }
    Shutter(enabled = uiState.canCapture, isCapturing = uiState.isCapturing, onClick = onCapture)
    Spacer(Modifier.navigationBarsPadding().height(Spacing.xl))
  }
}

/**
 * The four corners of an A4 page in portrait, so the user fills the photo with the prescription:
 * the bigger the text, the easier it is to read.
 */
@Composable
private fun FramingGuide(modifier: Modifier) {
  val color = MaterialTheme.colorScheme.primary
  Canvas(modifier) {
    // The largest A4 rectangle (1 : 1.41) that fits, centered
    val pageWidth = minOf(size.width, size.height / A4_RATIO)
    val pageHeight = pageWidth * A4_RATIO
    val left = (size.width - pageWidth) / 2
    val top = (size.height - pageHeight) / 2
    val corner = pageWidth * 0.12f
    val stroke = 4.dp.toPx()
    for ((x, dx) in listOf(left to 1f, left + pageWidth to -1f)) {
      for ((y, dy) in listOf(top to 1f, top + pageHeight to -1f)) {
        drawLine(color, Offset(x, y), Offset(x + dx * corner, y), stroke, StrokeCap.Round)
        drawLine(color, Offset(x, y), Offset(x, y + dy * corner), stroke, StrokeCap.Round)
      }
    }
  }
}

/** Height / width of an A4 page. */
private const val A4_RATIO = 1.414f

/**
 * The shutter: a disc inside a ring, faded as a whole while a photo can't be taken yet (camera
 * starting), but not while one is being taken, when a spinner shows on the disc.
 */
@Composable
private fun Shutter(enabled: Boolean, isCapturing: Boolean, onClick: () -> Unit) {
  val description = stringResource(R.string.prescription_scan_take_photo)
  val color = MaterialTheme.colorScheme.onSurface
  Surface(
      onClick = onClick,
      enabled = enabled,
      shape = CircleShape,
      color = Color.Transparent,
      border = BorderStroke(SHUTTER_RING_WIDTH, color),
      // Screen readers announce the button, which has no visible text
      modifier =
          Modifier.size(SHUTTER_SIZE)
              .alpha(if (enabled || isCapturing) 1f else LakeButtonDefaults.DISABLED_ALPHA)
              .testTag(C.Tag.prescription_scan_capture_button)
              .semantics { contentDescription = description },
  ) {
    Box(contentAlignment = Alignment.Center) {
      Box(Modifier.size(SHUTTER_DISC_SIZE).background(color, CircleShape))
      if (isCapturing) {
        CircularProgressIndicator(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.size(32.dp).testTag(C.Tag.prescription_scan_capturing),
        )
      }
    }
  }
}

// The shutter: a 56 dp disc in a ring 4 dp wide, 72 dp across
private val SHUTTER_SIZE = 72.dp
private val SHUTTER_DISC_SIZE = 56.dp
private val SHUTTER_RING_WIDTH = 4.dp

/**
 * The camera can't be used (refused, or no camera): why, and that the photo stays on the phone, as
 * the shared message state (design: M3, "Scan · Camera access off").
 */
@Composable
internal fun CameraOff(modifier: Modifier, title: Int, explanation: Int) {
  MessageArea(modifier) {
    LakeMessageState(
        title = stringResource(title),
        message = stringResource(explanation),
        modifier = Modifier.testTag(C.Tag.prescription_scan_camera_off),
    )
  }
}

/**
 * The ways forward, stacked at the bottom: after a refusal "Open settings" first, since it brings
 * the camera back, then "Enter manually"; without a camera, "Enter manually" alone, as the main
 * button.
 */
@Composable
internal fun CameraOffActions(onEnterManually: () -> Unit, onOpenSettings: (() -> Unit)?) {
  BottomActions {
    if (onOpenSettings != null) {
      LakeButton(
          text = stringResource(R.string.prescription_scan_open_settings),
          onClick = onOpenSettings,
          modifier = Modifier.fillMaxWidth().testTag(C.Tag.prescription_scan_open_settings_button),
      )
    }
    LakeButton(
        text = stringResource(R.string.prescription_scan_enter_manually),
        onClick = onEnterManually,
        style = if (onOpenSettings != null) LakeButtonStyle.Tonal else LakeButtonStyle.Filled,
        modifier = Modifier.fillMaxWidth().testTag(C.Tag.prescription_scan_enter_manually_button),
    )
  }
}
