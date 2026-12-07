// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.carecircle

import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.github.se.oncompanion.R
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.animationsEnabled
import com.github.se.oncompanion.ui.theme.full
import com.github.se.oncompanion.ui.theme.lakeColors
import com.github.se.oncompanion.ui.tour.tourTarget

/** Whose Overview header the care circle button is in: what it says and how it is tagged. */
enum class CareCircleButtonSide(
    internal val tag: String,
    internal val dotTag: String,
    internal val glowTag: String,
    @param:StringRes internal val description: Int,
    @param:StringRes internal val newDescription: Int,
) {
  /** The patient's, which opens "Your circle". */
  PATIENT(
      C.Tag.circle_button,
      C.Tag.circle_button_dot,
      C.Tag.circle_button_glow,
      R.string.circle_button,
      R.string.circle_button_new,
  ),
  /** The caregiver's, which opens "Whose care?". */
  CAREGIVER(
      C.Tag.overview_whose_care,
      C.Tag.overview_whose_care_dot,
      C.Tag.overview_whose_care_glow,
      R.string.overview_switch_patient,
      R.string.overview_switch_patient_new,
  ),
}

/**
 * What the care circle button points out.
 *
 * @property newsKey which entries are new, e.g. their IDs separated by spaces; `null` when none is.
 *   The button has a dot while it isn't `null`, and glows when an entry arrives that wasn't in it
 *   before
 * @property nobodyYet nobody is in the patient's circle yet: a "+" instead of the ring
 */
data class CareCircleButtonState(val newsKey: String? = null, val nobodyYet: Boolean = false)

/**
 * The three-people button in the Overview header that opens the care circle: "Your circle" for the
 * patient, "Whose care?" for a caregiver (design: M3, "Header care circle button"). It sits in a
 * faint ring, with a dot while something is new; when a new entry arrives, a glow behind it pulses
 * [PULSES] times first, to draw the eye once without moving all the time. While nobody is in the
 * patient's circle, a "+" invites them to add someone, without the ring. Screen readers say which.
 *
 * @param animate whether the glow may pulse; off with the system's Remove animations, leaving only
 *   the dot
 */
@Composable
fun CareCircleButton(
    side: CareCircleButtonSide,
    state: CareCircleButtonState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    animate: Boolean = animationsEnabled(),
) {
  val colors = MaterialTheme.colorScheme
  val description =
      stringResource(
          when {
            state.nobodyYet -> R.string.circle_button_add
            state.newsKey != null -> side.newDescription
            else -> side.description
          }
      )
  val ringed = !state.nobodyYet
  val halo = colors.primary.copy(alpha = HALO_ALPHA)
  // Not clipped, so the badges and the glow can go past the disc's edge; the ripple stays round
  Box(
      contentAlignment = Alignment.Center,
      modifier =
          modifier
              .size(TOUCH_TARGET)
              .clickable(
                  interactionSource = null,
                  indication = ripple(bounded = false, radius = TOUCH_TARGET / 2),
                  role = Role.Button,
                  onClick = onClick,
              )
              .semantics { contentDescription = description }
              .testTag(side.tag)
              .tourTarget(side.tag)
              // The faint halo around the disc while there is a circle
              .drawBehind {
                if (ringed) {
                  drawCircle(halo, radius = DISC.toPx() / 2, style = Stroke(HALO_WIDTH.toPx()))
                }
              },
  ) {
    NewsGlow(state.newsKey, animate, side.glowTag)
    Surface(
        shape = MaterialTheme.shapes.full,
        color = colors.primaryContainer,
        border = if (ringed) BorderStroke(EDGE_WIDTH, colors.primary) else null,
        modifier = Modifier.size(DISC),
    ) {
      Box(contentAlignment = Alignment.Center) {
        // Decorative: the button's description says what it is
        Icon(
            painterResource(R.drawable.ic_care_circle),
            contentDescription = null,
            tint = MaterialTheme.lakeColors.onHorizon,
        )
      }
    }
    when {
      state.nobodyYet -> AddBadge(Modifier.align(Alignment.BottomEnd))
      state.newsKey != null ->
          // Decorative too: the description says there is something new
          NewsDot(
              DOT,
              Modifier.align(Alignment.BottomEnd)
                  .border(BADGE_BORDER, colors.surface, MaterialTheme.shapes.full)
                  .testTag(side.dotTag),
          )
    }
  }
}

/**
 * The glow that pulses [PULSES] times behind the button when an entry arrives in [newsKey] that
 * wasn't in it before; nothing the rest of the time.
 */
@Composable
private fun NewsGlow(newsKey: String?, animate: Boolean, tag: String) {
  // Saved, so turning the phone or coming back from another screen doesn't pulse again
  var pulsedFor by rememberSaveable { mutableStateOf<String?>(null) }
  var isPulsing by remember { mutableStateOf(false) }
  val glow = remember { Animatable(0f) }
  LaunchedEffect(newsKey, animate) {
    // Only an entry that wasn't new before: one being seen also changes the key
    val before = pulsedFor?.split(" ").orEmpty()
    val arrived = newsKey?.split(" ")?.any { it !in before } == true
    // Before the pulse, so a rotation in the middle doesn't start it over
    pulsedFor = newsKey
    if (!arrived || !animate) return@LaunchedEffect
    glow.snapTo(0f)
    isPulsing = true
    try {
      repeat(PULSES) {
        glow.animateTo(1f, tween(PULSE_MILLIS))
        glow.animateTo(0f, tween(PULSE_MILLIS))
      }
    } finally {
      // Also when cancelled by newer news or by leaving: never a glow stuck on
      isPulsing = false
    }
  }
  if (isPulsing) {
    val color = MaterialTheme.colorScheme.primary
    Box(
        // Wider than the button, so it shows around the disc
        Modifier.requiredSize(GLOW)
            .drawBehind { drawCircle(color.copy(alpha = GLOW_ALPHA * glow.value)) }
            .testTag(tag)
    )
  }
}

/** The "+" on the button's corner while nobody is in the patient's circle. */
@Composable
private fun AddBadge(modifier: Modifier) {
  val colors = MaterialTheme.colorScheme
  Box(
      contentAlignment = Alignment.Center,
      modifier =
          modifier
              // It sits 2 dp past the touch target's corner
              .offset(x = ADD_OVERHANG, y = ADD_OVERHANG)
              .size(ADD)
              .border(BADGE_BORDER, colors.surface, MaterialTheme.shapes.full)
              .background(colors.primary, MaterialTheme.shapes.full)
              .testTag(C.Tag.circle_button_add),
  ) {
    Icon(
        painterResource(R.drawable.ic_add),
        contentDescription = null,
        tint = colors.onPrimary,
        modifier = Modifier.size(ADD_ICON),
    )
  }
}

/** How many times the glow pulses when something new arrives: enough to be seen, then it stops. */
internal const val PULSES = 3

/** One way of a pulse, so a whole pulse (up and down) takes twice this. */
internal const val PULSE_MILLIS = 600

// A 48 dp touch target around a 44 dp disc, a 14 dp dot, a 20 dp "+" and a 60 dp glow
private val TOUCH_TARGET = 48.dp
private val DISC = 44.dp
private val HALO_WIDTH = 5.dp
private const val HALO_ALPHA = 0.18f
private val EDGE_WIDTH = 1.5.dp
private val DOT = 14.dp
private val ADD = 20.dp
private val ADD_ICON = 14.dp
private val ADD_OVERHANG = 2.dp
private val BADGE_BORDER = 2.dp
private val GLOW = 60.dp
private const val GLOW_ALPHA = 0.35f
