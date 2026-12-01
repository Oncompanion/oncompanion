// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.overview.caregiver

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.se.oncompanion.R
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.carecircle.ChosenPatient
import com.github.se.oncompanion.ui.carecircle.FollowedPatient
import com.github.se.oncompanion.ui.carecircle.LakeBoats
import com.github.se.oncompanion.ui.common.BoatTone
import com.github.se.oncompanion.ui.common.MemberBoat
import com.github.se.oncompanion.ui.common.animationsEnabled
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.full
import com.github.se.oncompanion.ui.theme.lakeColors

/**
 * The people a caregiver follows, sailing on the lifted lake of their Overview's header (design:
 * M3, "Overview · Caregiver · Whose care? · Anne's day" and "… · Three people"): the person shown
 * now on the big boat in the middle, over the notch that points to their day; the next person on a
 * boat behind on the right, which shows their day when tapped; with more people, a small boat far
 * back on the left with the next one's initial and "N more", which opens "Whose care?".
 *
 * Each person keeps their boat, which sails to its new place when the person shown changes: the one
 * tapped floats to the front and the one shown before moves back. A boat can't be tapped while it
 * sails, so a second quick tap doesn't switch back. With [animate] off (Remove animations), the
 * boats are drawn in place.
 *
 * Drawn over the whole header, scaled like its lake (to cover, on the bottom edge), so the boats
 * stay on the same water whatever the phone's width.
 *
 * @param shown the person whose day the Overview shows
 * @param boats who sails behind them
 * @param onChoose shows another person's day
 * @param onOpenWhoseCare opens "Whose care?", for the people without a boat
 */
@Composable
internal fun CaregiverLake(
    shown: ChosenPatient,
    boats: LakeBoats,
    onChoose: (FollowedPatient) -> Unit,
    onOpenWhoseCare: () -> Unit,
    modifier: Modifier = Modifier,
    animate: Boolean = animationsEnabled(),
) {
  val sailing = buildList {
    add(
        Sailing(
            shown.uid,
            shown.firstName,
            boats.lettersOf(shown.uid, shown.firstName),
            Slot.FRONT,
            description = stringResource(R.string.caregiver_lake_shown, shown.firstName),
            tag = C.Tag.caregiver_lake_shown,
        )
    )
    boats.back?.let { back ->
      add(
          Sailing(
              back.uid,
              back.firstName,
              boats.lettersOf(back.uid, back.firstName),
              Slot.BACK,
              description = stringResource(R.string.caregiver_lake_show_day, back.firstName),
              tag = C.Tag.caregiverLakeSwitch(back.uid),
              onClick = { onChoose(back) },
          )
      )
    }
    boats.far?.let { far ->
      add(
          Sailing(
              far.uid,
              far.firstName,
              boats.lettersOf(far.uid, far.firstName),
              Slot.FAR,
              description =
                  pluralStringResource(
                      R.plurals.caregiver_lake_more_people,
                      boats.more,
                      boats.more,
                  ),
              tag = C.Tag.caregiver_lake_more,
              label = pluralStringResource(R.plurals.caregiver_lake_more, boats.more, boats.more),
              onClick = onOpenWhoseCare,
          )
      )
    }
  }
  BoxWithConstraints(modifier) {
    val scale = maxOf(maxWidth / LAKE_WIDTH, maxHeight / LAKE_HEIGHT)
    val lake =
        LakeFrame(
            scale,
            left = (maxWidth - LAKE_WIDTH * scale) / 2,
            top = maxHeight - LAKE_HEIGHT * scale,
        )
    // One loop keyed by person, so a boat keeps its state, and sails, when its place changes
    sailing.forEach { boat -> key(boat.uid) { SailingBoat(boat, lake, animate) } }
    Notch(lake)
  }
}

/** Someone on the lake: where they sail, what their label says, and what tapping them does. */
private class Sailing(
    val uid: String,
    val firstName: String,
    val letters: String,
    val slot: Slot,
    val description: String,
    val tag: String,
    val label: String = firstName,
    val onClick: (() -> Unit)? = null,
)

/**
 * One person's boat and label, sailing to their slot, and what tapping them does: nothing in front,
 * where only the label speaks, and nothing while the boat sails.
 */
@Composable
private fun SailingBoat(boat: Sailing, lake: LakeFrame, animate: Boolean) {
  val sailing = updateTransition(boat.slot, label = "boat")
  val spec: @Composable Transition.Segment<Slot>.() -> FiniteAnimationSpec<Float> = {
    if (animate) tween(SAIL_MILLIS) else snap()
  }
  val boatX by sailing.animateFloat(spec, label = "x") { it.boatX }
  val boatY by sailing.animateFloat(spec, label = "y") { it.boatY }
  val size by sailing.animateFloat(spec, label = "size") { it.boatSize }
  val ripples by sailing.animateFloat(spec, label = "ripples") { it.rippleAlpha }
  val rippleColor = MaterialTheme.lakeColors.ripple
  // Under the boat, and scaled with it, so they sail along
  Box(
      Modifier.placedAt(lake.x(boatX), lake.y(boatY)).size(lake.size(size)).drawBehind {
        if (ripples > 0f) {
          RIPPLES.forEach { (x, y, width, height) ->
            drawOval(
                rippleColor.copy(alpha = ripples),
                topLeft = Offset(x * this.size.width, y * this.size.height),
                size = Size(width * this.size.width, height * this.size.height),
                style = Stroke(RIPPLE_STROKE.toPx() * lake.scale),
            )
          }
        }
      }
  )
  // Decorative: the label or the target says whose boat it is
  MemberBoat(
      name = boat.firstName,
      letters = boat.letters,
      // As in the Figma: the boat shown now pale, the others in the warm sails
      tone = if (boat.slot == Slot.FRONT) BoatTone.DUSK else BoatTone.DAWN,
      height = lake.size(size),
      modifier =
          Modifier.placedAt(lake.x(boatX + size / 2), lake.y(boatY), centered = true)
              .testTag(C.Tag.caregiverLakeBoat(boat.uid))
              .clearAndSetSemantics {},
  )
  val isFront = boat.slot == Slot.FRONT
  // Hidden while the boats sail, so a label never crosses a boat, then back at the new place
  AnimatedVisibility(
      visible = !sailing.isRunning,
      enter = if (animate) fadeIn(tween(LABEL_FADE_MILLIS)) else EnterTransition.None,
      exit = ExitTransition.None,
  ) {
    BoatLabel(boat, isFront, lake)
  }
  val target = boat.slot.target
  if (target != null && boat.onClick != null) {
    Box(
        Modifier.placedAt(lake.x(target.x), lake.y(target.y))
            .size(
                maxOf(lake.size(target.width), MIN_TARGET),
                maxOf(lake.size(target.height), MIN_TARGET),
            )
            .clickable(enabled = !sailing.isRunning, role = Role.Button, onClick = boat.onClick)
            .semantics { contentDescription = boat.description }
            .testTag(boat.tag)
    )
  }
}

/** The name (or "N more") on a pill next to the boat; in front it says whose day is shown. */
@Composable
private fun BoatLabel(boat: Sailing, isFront: Boolean, lake: LakeFrame) {
  Text(
      boat.label,
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 1,
      modifier =
          Modifier.placedAt(
                  lake.x(boat.slot.labelCenterX),
                  lake.y(boat.slot.labelTop),
                  centered = true,
              )
              .then(
                  // In front, it says whose day is shown; behind, the target over it speaks
                  if (isFront)
                      Modifier.testTag(boat.tag).semantics { contentDescription = boat.description }
                  else Modifier.semantics { hideFromAccessibility() }
              )
              .background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.full)
              .padding(horizontal = Spacing.md, vertical = Spacing.xs),
  )
}

/** The notch on the lake's lower edge, pointing from the day up to the boat shown now. */
@Composable
private fun Notch(lake: LakeFrame) {
  Box(
      Modifier.placedAt(
              lake.x(LAKE_WIDTH.value / 2),
              lake.y(LAKE_HEIGHT.value - NOTCH_HEIGHT),
              centered = true,
          )
          .size(lake.size(NOTCH_WIDTH), lake.size(NOTCH_HEIGHT))
          .background(
              MaterialTheme.lakeColors.stone.page,
              GenericShape { size, _ ->
                moveTo(0f, size.height)
                lineTo(size.width / 2, 0f)
                lineTo(size.width, size.height)
                close()
              },
          )
  )
}

/**
 * Places the content's left edge (or middle, if [centered]) at [x] and its top at [y] in the lake,
 * whatever its own size.
 */
private fun Modifier.placedAt(x: Dp, y: Dp, centered: Boolean = false): Modifier =
    layout { measurable, constraints ->
      val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
      layout(constraints.maxWidth, constraints.maxHeight) {
        placeable.place(x.roundToPx() - if (centered) placeable.width / 2 else 0, y.roundToPx())
      }
    }

/** The Figma's 390 × 315 lake as drawn on this header: [scale]d, from [left] and [top]. */
private class LakeFrame(val scale: Float, val left: Dp, val top: Dp) {
  fun x(figma: Float): Dp = left + figma.dp * scale

  fun y(figma: Float): Dp = top + figma.dp * scale

  fun size(figma: Float): Dp = figma.dp * scale
}

/** A rectangle of the Figma's lake. */
private data class FigmaRect(val x: Float, val y: Float, val width: Float, val height: Float)

/**
 * Where a boat sails, in the Figma's lake: its square box ([boatX], [boatY], [boatSize]), the
 * middle and top of its label, what can be tapped there (nothing in front) and how much its ripples
 * show.
 */
private enum class Slot(
    val boatX: Float,
    val boatY: Float,
    val boatSize: Float,
    val labelCenterX: Float,
    val labelTop: Float,
    val target: FigmaRect?,
    val rippleAlpha: Float = RIPPLE_ALPHA,
) {
  FRONT(144f, 182f, 103f, 111f, 240f, target = null),
  BACK(319f, 172f, 55f, 346.5f, 233f, FigmaRect(319f, 172f, 55f, 87f)),
  // Without ripples, as in the Figma: far back, the water is calm
  FAR(44f, 164f, 40f, 64.5f, 208f, FigmaRect(32f, 160f, 65f, 74f), rippleAlpha = 0f),
}

/**
 * The two ripples around a boat, as parts of its box: the Figma's around the front boat (103 dp
 * from (144, 182): (125, 281.8) 140 × 16 and (150, 287.8) 90 × 10).
 */
private val RIPPLES =
    listOf(
        FigmaRect(-19f / 103, 99.8f / 103, 140f / 103, 16f / 103),
        FigmaRect(6f / 103, 105.8f / 103, 90f / 103, 10f / 103),
    )
private val RIPPLE_STROKE = 1.5.dp

private val LAKE_WIDTH = 390.dp
private val LAKE_HEIGHT = 315.dp
/** How long a boat sails to its new place. */
internal const val SAIL_MILLIS = 700

/** How long a label takes to come back once its boat is in place. */
private const val LABEL_FADE_MILLIS = 200
// The Figma's ripples, faint on the water
private const val RIPPLE_ALPHA = 0.65f
private val MIN_TARGET = 48.dp
private const val NOTCH_WIDTH = 36f
private const val NOTCH_HEIGHT = 14f
