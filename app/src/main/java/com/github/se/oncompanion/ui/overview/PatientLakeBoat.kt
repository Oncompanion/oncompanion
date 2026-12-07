// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.overview

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.BoatTone
import com.github.se.oncompanion.ui.common.MemberBoat
import com.github.se.oncompanion.ui.common.RIPPLE_ALPHA
import com.github.se.oncompanion.ui.common.boatRipples
import com.github.se.oncompanion.ui.theme.lakeColors

/**
 * The patient's own boat on the water of their Overview header, a hint of their care circle
 * (design: M3, "Care circle boat"): [BoatTone.DAWN] once someone joined it, [BoatTone.PENDING],
 * grey with a dashed sail, while nobody has. With no letter on the sail and no label. Decorative:
 * screen readers skip it, and tapping it does nothing; the care circle button opens the circle.
 */
@Composable
internal fun PatientLakeBoat(tone: BoatTone, modifier: Modifier = Modifier) {
  val ripple = MaterialTheme.lakeColors.ripple.copy(alpha = RIPPLE_ALPHA)
  Box(
      modifier
          .size(BOAT)
          // The same line as on the caregiver's lake, whatever the boat's size
          .boatRipples(ripple)
          .testTag(C.Tag.overview_lake_boat)
          .clearAndSetSemantics {},
      contentAlignment = Alignment.TopCenter,
  ) {
    MemberBoat(name = "", tone = tone, height = BOAT, letters = "")
  }
}

// The boat's height, as in the Figma
private val BOAT = 42.dp
