// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.prescription.scan

import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.se.oncompanion.R
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.theme.Spacing

/** The three steps of a scan, in order, named as the person sees them. */
enum class ScanStep(@StringRes val label: Int) {
  PHOTO(R.string.prescription_scan_step_photo),
  CHECK(R.string.prescription_scan_step_check),
  REVIEW(R.string.prescription_scan_step_review),
}

/**
 * The step the person is on, as the M3 scan frames show it: taking the photo while the camera is
 * shown, checking it once taken (and when nothing could be read on it, since a new photo is checked
 * again), and the review once it is being read, which leads to the form. Null while the camera
 * can't be used or is still being allowed: those screens are not part of the steps.
 */
fun ScanUiState.step(): ScanStep? =
    when {
      permission == CameraPermission.REFUSED -> null
      permission == CameraPermission.UNKNOWN && !showUprightTip -> null
      camera == CameraStatus.UNAVAILABLE -> null
      photo == null -> ScanStep.PHOTO
      isReading -> ScanStep.REVIEW
      else -> ScanStep.CHECK
    }

/**
 * "Photo · Check · Review" under the top bar (design: M3, "Prescriptions · Scan · …"): the steps
 * done ticked, [current] filled, the ones to come outlined. Screen readers hear it as one sentence,
 * "Step 2 of 3: Check". The steps wrap onto more lines when large text doesn't fit on one; when
 * [vertical], they are one under the other, for a column beside the photo on a short screen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScanSteps(current: ScanStep, modifier: Modifier = Modifier, vertical: Boolean = false) {
  val steps = ScanStep.entries
  val announced =
      stringResource(
          R.string.prescription_scan_step_of,
          current.ordinal + 1,
          steps.size,
          stringResource(current.label),
      )
  val described =
      modifier.testTag(C.Tag.prescription_scan_steps).clearAndSetSemantics {
        contentDescription = announced
      }
  if (vertical) {
    // One under the other, each connector under the middle of the circle above it
    val connectorStart = (stepSize() - 1.dp) / 2
    Column(described, verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
      steps.forEach { step ->
        if (step != steps.first()) {
          Connector(
              width = 1.dp,
              height = CONNECTOR_SHORT,
              modifier = Modifier.padding(start = connectorStart),
          )
        }
        Step(step, step.ordinal.compareTo(current.ordinal))
      }
    }
  } else {
    FlowRow(
        modifier = described,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
      steps.forEach { step ->
        // Each connector stays with the step after it, so a wrapped line never ends with one
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
          if (step != steps.first()) Connector(width = CONNECTOR_LENGTH, height = 1.dp)
          Step(step, step.ordinal.compareTo(current.ordinal))
        }
      }
    }
  }
}

/** A step's circle: 20 dp at the usual font size, growing with the number inside it. */
@Composable
private fun stepSize(): Dp {
  val style = MaterialTheme.typography.labelMedium
  return with(LocalDensity.current) { maxOf(STEP_SIZE, style.lineHeight.toDp() + 4.dp) }
}

/**
 * One step: its number in a circle, then its name. [order] is below 0 for a step done, 0 for the
 * current one and above 0 for one to come.
 */
@Composable
private fun Step(step: ScanStep, order: Int) {
  val colors = MaterialTheme.colorScheme
  val style = MaterialTheme.typography.labelMedium
  val size = stepSize()
  Row(
      modifier = Modifier.testTag(C.Tag.prescriptionScanStep(step.ordinal + 1)),
      horizontalArrangement = Arrangement.spacedBy(STEP_LABEL_GAP),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    val circle = Modifier.size(size)
    Box(
        modifier =
            if (order <= 0) circle.background(colors.primary, CircleShape)
            else
                circle
                    .alpha(UPCOMING_CIRCLE_ALPHA)
                    .border(BorderStroke(1.dp, colors.onSurface), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
      if (order < 0) {
        Icon(
            Icons.Filled.Check,
            contentDescription = null,
            tint = colors.onPrimary,
            modifier = Modifier.size(size * CHECK_SCALE).testTag(C.Tag.prescription_scan_step_done),
        )
      } else {
        Text(
            text = "${step.ordinal + 1}",
            style = style,
            color = if (order == 0) colors.onPrimary else colors.onSurface,
        )
      }
    }
    Text(
        text = stringResource(step.label),
        style = style,
        color = colors.onSurface,
        modifier = Modifier.alpha(if (order == 0) 1f else OTHER_LABEL_ALPHA),
    )
  }
}

/** The thin line between two steps, [width] by [height]. */
@Composable
private fun Connector(width: Dp, height: Dp, modifier: Modifier = Modifier) {
  Box(
      modifier
          .size(width = width, height = height)
          .alpha(CONNECTOR_ALPHA)
          .background(MaterialTheme.colorScheme.onSurface)
  )
}

// The steps as in the Figma: 20 dp circles, 6 dp from their names, 24 dp connectors (12 dp one
// under the other); the steps done and to come dimmed so the current one stands out
private val STEP_SIZE = 20.dp
private val STEP_LABEL_GAP = 6.dp
private val CONNECTOR_LENGTH = 24.dp
private val CONNECTOR_SHORT = 12.dp
private const val CHECK_SCALE = 0.7f
private const val UPCOMING_CIRCLE_ALPHA = 0.6f
private const val OTHER_LABEL_ALPHA = 0.7f
private const val CONNECTOR_ALPHA = 0.4f
