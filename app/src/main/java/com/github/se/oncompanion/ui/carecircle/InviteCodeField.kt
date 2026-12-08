// Co-authored-by: Codex <noreply@openai.com>

package com.github.se.oncompanion.ui.carecircle

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.carecircle.CareCircleInvite
import com.github.se.oncompanion.ui.theme.Spacing

/**
 * A single editable invite code with one outlined cell per character and ordinary paste support.
 */
@Composable
internal fun InviteCodeField(
    value: String,
    onValueChange: (String) -> Unit,
    supportingText: String,
    isError: Boolean,
    enabled: Boolean,
    keyboardOptions: KeyboardOptions,
    keyboardActions: KeyboardActions,
    modifier: Modifier = Modifier,
) {
  val label = stringResource(R.string.join_circle_code)
  val interactions = remember { MutableInteractionSource() }
  val focused by interactions.collectIsFocusedAsState()
  val colors = MaterialTheme.colorScheme
  val border = if (isError) colors.error else if (focused) colors.primary else colors.outline
  val cellShape = MaterialTheme.shapes.small
  val density = LocalDensity.current
  val textStyle =
      MaterialTheme.typography.bodyLarge.copy(
          fontFamily = FontFamily.Monospace,
          letterSpacing = 0.sp,
      )
  val measurer = rememberTextMeasurer()
  val glyphWidth =
      with(density) {
        (measurer.measure("MM", textStyle).getHorizontalPosition(1, true) / density.density).dp
      }
  val lineHeight = with(density) { measurer.measure("M", textStyle).size.height.toDp() }
  Column(Modifier.alpha(if (enabled) 1f else 0.38f)) {
    Text(label, style = MaterialTheme.typography.labelLarge, color = border)
    BoxWithConstraints(Modifier.fillMaxWidth().padding(top = Spacing.sm)) {
      // Keep readable cells at large text sizes; the single editor scrolls horizontally if needed.
      val cellWidth = maxOf(maxWidth / CareCircleInvite.INVITE_CODE_LENGTH, glyphWidth + Spacing.md)
      val spacing = with(density) { (cellWidth - glyphWidth).toSp() }
      val height = maxOf(56.dp, lineHeight + Spacing.xl)
      Box(Modifier.horizontalScroll(rememberScrollState())) {
        BasicTextField(
            value = value,
            onValueChange = {
              onValueChange(
                  CareCircleInvite.normalizeInviteCode(it).take(CareCircleInvite.INVITE_CODE_LENGTH)
              )
            },
            modifier =
                modifier
                    .width(cellWidth * CareCircleInvite.INVITE_CODE_LENGTH)
                    .height(height)
                    .semantics {
                      contentDescription = label
                      if (isError) error(supportingText)
                    },
            enabled = enabled,
            singleLine = true,
            interactionSource = interactions,
            keyboardOptions = keyboardOptions,
            keyboardActions = keyboardActions,
            textStyle = textStyle.copy(color = colors.onSurface, letterSpacing = spacing),
            cursorBrush = SolidColor(border),
            decorationBox = { innerTextField ->
              Box {
                // Cells are decorative: accessibility and selection belong to the one real editor.
                Canvas(
                    Modifier.width(cellWidth * CareCircleInvite.INVITE_CODE_LENGTH).height(height)
                ) {
                  val step = cellWidth.toPx()
                  repeat(CareCircleInvite.INVITE_CODE_LENGTH) { index ->
                    // Resolve the theme shape for each cell; strokes keep their drawing dimensions.
                    val outline =
                        cellShape.createOutline(
                            Size(step - Spacing.xs.toPx(), size.height - 2.dp.toPx()),
                            layoutDirection,
                            this,
                        )
                    translate(index * step + Spacing.xxs.toPx(), 1.dp.toPx()) {
                      drawOutline(
                          outline,
                          color = border,
                          style = Stroke(if (focused) 2.dp.toPx() else 1.dp.toPx()),
                      )
                    }
                  }
                }
                Box(Modifier.padding(top = (height - lineHeight) / 2)) { innerTextField() }
              }
            },
        )
      }
    }
    Text(
        supportingText,
        style = MaterialTheme.typography.bodySmall,
        color = if (isError) colors.error else colors.onSurfaceVariant,
        modifier = Modifier.padding(top = Spacing.xs),
    )
  }
}
