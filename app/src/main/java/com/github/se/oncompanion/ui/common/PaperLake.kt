// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.common

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.max
import com.github.se.oncompanion.R
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.theme.Horizon
import com.github.se.oncompanion.ui.theme.LakeColors
import com.github.se.oncompanion.ui.theme.lakeColors
import java.time.LocalTime
import kotlin.math.roundToInt

/** The three lights of the Paper lake: its sky follows the time of day (DESIGN.md, Horizon). */
enum class TimeOfDay {
  DAWN,
  DAY,
  DUSK,
}

/** Dawn from 05:00 to 11:00, day from 11:00 to 18:00, dusk from 18:00 to 05:00. */
fun timeOfDayAt(time: LocalTime): TimeOfDay =
    when {
      time < DAWN_START -> TimeOfDay.DUSK
      time < DAY_START -> TimeOfDay.DAWN
      time < DUSK_START -> TimeOfDay.DAY
      else -> TimeOfDay.DUSK
    }

/**
 * The Paper lake behind the title of a main screen (design: M3, "Paper lake header"): the Salève,
 * the Jet d'eau, the sun and three bands of water, with the sky and the far water in the colors of
 * [time]. At least 210 dp tall and growing with [content] or the [modifier]'s minimum height:
 * taller than its drawing, the lake opens up below the mountains ([OpenWater]) rather than the
 * drawing growing. In landscape or at a large font scale it becomes the 100 dp [PaperLakeBand], as
 * DESIGN.md asks, so the screen keeps room for its content.
 *
 * The illustration is decorative: TalkBack only reads [content].
 *
 * @param time the time whose light the sky shows, e.g. `remember { LocalTime.now() }` on a screen
 * @param lifted the 315 dp header with more water, for boats to sail on (design: M3, "Paper lake
 *   header (lifted)"); the band stays the same
 */
@Composable
fun PaperLakeHeader(
    time: LocalTime,
    modifier: Modifier = Modifier,
    lifted: Boolean = false,
    content: @Composable BoxScope.() -> Unit = {},
) {
  if (isPaperLakeHeaderBand()) {
    PaperLakeBand(time, modifier, content)
    return
  }
  val horizon = MaterialTheme.lakeColors.horizonAt(time)
  val height = if (lifted) LIFTED_HEADER_HEIGHT else HEADER_HEIGHT
  Box(modifier.fillMaxWidth().heightIn(min = height).background(horizon.top)) {
    if (lifted) {
      // Scaled to cover the width, and kept on the bottom edge so the water meets the content
      LakeLayers(
          R.drawable.paper_lake_lifted,
          R.drawable.paper_lake_lifted_water,
          R.drawable.paper_lake_lifted_front,
          horizon.bottom,
          ContentScale.Crop,
          Alignment.BottomCenter,
      )
    } else {
      HeaderLake(horizon.bottom)
    }
    content()
  }
}

/**
 * The header's lake: its drawing covering the width, or open water when the header is taller than
 * the drawing at this width.
 */
@Composable
private fun BoxScope.HeaderLake(lake: Color) {
  BoxWithConstraints(Modifier.matchParentSize()) {
    val drawing =
        maxOf(with(LocalDensity.current) { HEADER_HEIGHT.toPx() }, constraints.maxWidth * ART_RATIO)
    if (constraints.maxHeight > drawing + 1) {
      OpenWater(lake, drawing, Modifier.matchParentSize().testTag(C.Tag.paper_lake_open_water))
    } else {
      LakeLayers(
          R.drawable.paper_lake_header,
          R.drawable.paper_lake_header_water,
          R.drawable.paper_lake_header_front,
          lake,
          ContentScale.Crop,
          Alignment.BottomCenter,
      )
    }
  }
}

/**
 * The height of the header lake's darkest band, at the bottom of [PaperLakeHeader] when it is
 * [width] wide (not the band). Content laid over the header's lower edge stays within it, so it
 * never covers the lighter water above.
 */
fun paperLakeDeepWater(width: Dp): Dp = headerArtUnit(width) * LAKE_DEEP_WATER

/**
 * The height of the header lake's shore, its darkest and middle bands, at the bottom of
 * [PaperLakeHeader] when it is [width] wide (not the band). Above it starts the open water, where a
 * boat sails.
 */
fun paperLakeShore(width: Dp): Dp = headerArtUnit(width) * LAKE_SHORE

/** One unit of the 390 × 210 header drawing, which covers [width] and is at least 210 dp tall. */
private fun headerArtUnit(width: Dp): Dp = max(HEADER_HEIGHT, width * ART_RATIO) / LAKE_ART_HEIGHT

/**
 * Whether [PaperLakeHeader] is drawn as the 100 dp band: in landscape or at a large font scale. A
 * screen reads it to lay out what goes on the header, e.g. a card overlapping its lower edge.
 */
@Composable
fun isPaperLakeHeaderBand(): Boolean =
    isCompactHeight() || LocalDensity.current.fontScale >= LARGE_FONT_SCALE

/**
 * The 100 dp Paper lake band behind a top app bar (design: M3, "Paper lake band"): the sky in the
 * color of [time], the Salève at the end and a waterline in its lake color across the whole width.
 * Decorative, like [PaperLakeHeader].
 *
 * @param time the time whose light the sky shows, e.g. `remember { LocalTime.now() }` on a screen
 */
@Composable
fun PaperLakeBand(
    time: LocalTime,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit = {},
) {
  val horizon = MaterialTheme.lakeColors.horizonAt(time)
  Box(modifier.fillMaxWidth().heightIn(min = BAND_HEIGHT).background(horizon.top)) {
    // Drawn at its own height and kept at the end, whatever the width
    Image(
        painterResource(R.drawable.paper_lake_band),
        contentDescription = null,
        contentScale = ContentScale.FillHeight,
        alignment = Alignment.BottomEnd,
        modifier = Modifier.matchParentSize(),
    )
    Box(
        Modifier.align(Alignment.BottomCenter)
            .fillMaxWidth()
            .height(WATERLINE_HEIGHT)
            .background(horizon.bottom)
    )
    content()
  }
}

/**
 * An opaque strip behind the status bar, in the sky's color at [time], for a screen whose Paper
 * lake header scrolls away: drawn above the content, it keeps the content from passing under the
 * clock and icons. At rest it blends into the header. Decorative.
 *
 * @param insets the bar it covers; the status bar by default
 */
@Composable
fun PaperLakeStatusBar(
    time: LocalTime,
    modifier: Modifier = Modifier,
    insets: WindowInsets = WindowInsets.statusBars,
) {
  Box(
      modifier
          .fillMaxWidth()
          .windowInsetsTopHeight(insets)
          .background(MaterialTheme.lakeColors.horizonAt(time).top)
  )
}

/**
 * The tall Paper lake of Sign in (design: Brand & Theme, "Paper lake scene"): the same lake as
 * [PaperLakeHeader], with a boat, its sky and far water in the colors of [time]. Decorative.
 *
 * At its own proportions by default. Given another size (Sign in's free space, or half of the
 * screen in landscape), it covers it with the water kept on the bottom edge: a flatter space cuts
 * the top of the sky, a narrower one the sides.
 *
 * @param time the time whose light the sky shows, e.g. `remember { LocalTime.now() }` on a screen
 */
@Composable
fun PaperLakeScene(
    time: LocalTime,
    modifier: Modifier = Modifier,
) {
  val horizon = MaterialTheme.lakeColors.horizonAt(time)
  Box(modifier.fillMaxWidth().sceneHeight().background(horizon.top)) {
    LakeLayers(
        R.drawable.paper_lake_scene,
        R.drawable.paper_lake_scene_water,
        R.drawable.paper_lake_scene_front,
        horizon.bottom,
        ContentScale.Crop,
        Alignment.BottomCenter,
    )
  }
}

/**
 * A Paper lake drawn in three layers with the same scaling: the shapes behind the far water, the
 * far water in [lake] (the time's lake color, DESIGN.md's Horizon), then the nearer water, the
 * light and any boat in front. The drawables are split so only the far water changes color.
 */
@Composable
private fun BoxScope.LakeLayers(
    @DrawableRes behind: Int,
    @DrawableRes water: Int,
    @DrawableRes front: Int,
    lake: Color,
    scale: ContentScale,
    alignment: Alignment,
) {
  val layer = Modifier.matchParentSize()
  Image(painterResource(behind), null, layer, alignment, scale)
  Image(painterResource(water), null, layer, alignment, scale, colorFilter = ColorFilter.tint(lake))
  Image(painterResource(front), null, layer, alignment, scale)
}

/**
 * The scene's height: the one the caller sets (e.g. a weight or `fillMaxHeight`), otherwise the
 * scene's own proportions for the width. Unlike `aspectRatio`, a set height is kept rather than
 * overflowed.
 */
private fun Modifier.sceneHeight(): Modifier = layout { measurable, constraints ->
  val height =
      if (constraints.hasFixedHeight) constraints.maxHeight
      else constraints.constrainHeight((constraints.maxWidth / SCENE_RATIO).roundToInt())
  val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth, height))
  layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/** The theme's sky and lake colors at [time]. */
internal fun LakeColors.horizonAt(time: LocalTime): Horizon =
    when (timeOfDayAt(time)) {
      TimeOfDay.DAWN -> dawn
      TimeOfDay.DAY -> day
      TimeOfDay.DUSK -> dusk
    }

private val DAWN_START = LocalTime.of(5, 0)
private val DAY_START = LocalTime.of(11, 0)
private val DUSK_START = LocalTime.of(18, 0)

// The heights of the header and the band, and of the band's waterline
private val HEADER_HEIGHT = 210.dp
/** The header drawing's height for its width (390 × 210). */
private const val ART_RATIO = 210f / 390f
/** The header drawing's height in its own units, which [OpenWater] draws in too. */
internal const val LAKE_ART_HEIGHT = 210f
// The bands at the bottom of the header drawing (paper_lake_header_front), in its units: the
// darkest one, and the whole shore with the middle band above it, which [OpenWater] draws too
internal const val LAKE_DEEP_WATER = 16f
internal const val LAKE_SHORE = 34f
private val LIFTED_HEADER_HEIGHT = 315.dp
private val BAND_HEIGHT = 100.dp
private val WATERLINE_HEIGHT = 4.dp

/**
 * DESIGN.md's "large font scale": from it on, the header shrinks to the band. Screens that change
 * their layout at a large font use it too, so everything switches at the same scale.
 */
const val LARGE_FONT_SCALE = 1.3f

// The Sign in scene's frame
private const val SCENE_RATIO = 390f / 470f
