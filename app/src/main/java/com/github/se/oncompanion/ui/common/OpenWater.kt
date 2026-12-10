// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.common

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import com.github.se.oncompanion.R

/**
 * The Paper lake header when it is taller than its drawing (design: M3, "Overview · Patient · Home
 * · Nothing planned today"): the mountains, the sun and the Jet d'eau keep their size and place
 * under the title, and the room left goes to open water down to the shore. The water lightens
 * toward the mountains, which are mirrored in it, with the sun's glitter, ripples and fish where
 * they fit above the shore. Decorative, like [PaperLakeHeader].
 *
 * @param lake the far water's color at this time of day (Horizon.bottom)
 * @param drawing the height the drawing has at this width, at least the header's 210 dp, in px
 */
@Composable
internal fun OpenWater(lake: Color, drawing: Float, modifier: Modifier = Modifier) {
  val behind = painterResource(R.drawable.paper_lake_header)
  val mountains = painterResource(R.drawable.paper_lake_header_mountains)
  val light = colorResource(R.color.paper_lake_light)
  val fishColor = colorResource(R.color.paper_lake_fish)
  val front = painterResource(R.drawable.paper_lake_header_front)
  val fishRight = remember { PathParser().parsePathString(FISH_RIGHT).toPath() }
  val fishLeft = remember { PathParser().parsePathString(FISH_LEFT).toPath() }
  Canvas(modifier) {
    // One unit of the 390 × 210 drawing; it covers the width and is cut evenly on the sides
    val unit = drawing / ART_HEIGHT
    val art = Size(ART_WIDTH * unit, drawing)
    val left = (size.width - art.width) / 2
    val waterline = WATERLINE * unit
    translate(left, 0f) { draw(behind, art) }
    drawRect(
        Brush.verticalGradient(
            0f to lerp(lake, Color.White, LIGHTER_AT_MOUNTAINS),
            MIDDLE to lake,
            1f to lerp(lake, Color.Black, DARKER_AT_SHORE),
            startY = waterline,
            endY = size.height,
        ),
        topLeft = Offset(0f, waterline),
    )
    // The mountains, mirrored on it
    clipRect(top = waterline) {
      scale(1f, -1f, pivot = Offset(size.width / 2, waterline)) {
        translate(left, 0f) { draw(mountains, art, REFLECTION_ALPHA) }
      }
    }
    // Spots are in the design's units from the water's left edge and waterline; only those clear
    // of the shore are drawn
    val shore = size.height - waterline - SHORE_MARGIN * unit
    fun fits(top: Float, height: Float) = (top + height) * unit <= shore
    LIGHT.forEach { (top, width) ->
      stroke(
          left + (SUN_X - width / 2) * unit,
          waterline + top * unit,
          width * unit,
          LIGHT_HEIGHT,
          unit,
          light.copy(alpha = LIGHT_ALPHA),
      )
    }
    RIPPLES.filter { (_, top, _) -> fits(top, RIPPLE_HEIGHT) }
        .forEach { (x, top, width) ->
          stroke(
              left + x * unit,
              waterline + top * unit,
              width * unit,
              RIPPLE_HEIGHT,
              unit,
              light.copy(alpha = RIPPLE_LIGHT_ALPHA),
          )
        }
    FISH.filter { fits(it.top, FISH_HEIGHT * it.scale) }
        .forEach { fish ->
          translate(left + fish.x * unit, waterline + fish.top * unit) {
            scale(fish.scale * unit, pivot = Offset.Zero) {
              drawPath(if (fish.facesLeft) fishLeft else fishRight, fishColor)
            }
          }
        }
    // The shore stays on the bottom edge, where the first card sits; only its bands, not its light
    clipRect(top = size.height - SHORE * unit) {
      translate(left, size.height - drawing) { draw(front, art) }
    }
  }
}

/** Draws [painter] at [size], faded to [alpha]. */
private fun DrawScope.draw(painter: Painter, size: Size, alpha: Float = 1f) =
    with(painter) { draw(size, alpha) }

/** A short rounded stroke of light on the water, [height] design units thick. */
private fun DrawScope.stroke(
    x: Float,
    y: Float,
    width: Float,
    height: Float,
    unit: Float,
    color: Color,
) =
    drawRoundRect(
        color,
        Offset(x, y),
        Size(width, height * unit),
        CornerRadius(height * unit / 2),
    )

/** A fish [x] and [top] design units into the water, [scale] times its 20 × 12 size. */
private data class Fish(val x: Float, val top: Float, val scale: Float, val facesLeft: Boolean)

private const val ART_WIDTH = 390f
private const val ART_HEIGHT = 210f
/** Where the far water starts in the drawing (paper_lake_header_water). */
private const val WATERLINE = 156f
/** Where the sun stands in the drawing, for its glitter. */
private const val SUN_X = 262f
/** The shore's bands at the bottom of the drawing: the middle and near water. */
private const val SHORE = 34f
/** Room kept clear above the shore's bottom edge, under the first card. */
private const val SHORE_MARGIN = 26f

private const val LIGHTER_AT_MOUNTAINS = 0.35f
private const val DARKER_AT_SHORE = 0.07f
private const val MIDDLE = 0.55f
private const val REFLECTION_ALPHA = 0.22f

private const val LIGHT_HEIGHT = 3f
private const val LIGHT_ALPHA = 0.85f
/** The light under the sun: as in the drawing, then the glitter, shorter as it goes down. */
private val LIGHT = listOf(4f to 36f, 10f to 40f, 22f to 30f, 34f to 22f, 46f to 14f)

private const val RIPPLE_HEIGHT = 2f
private const val RIPPLE_LIGHT_ALPHA = 0.55f
/** x, top and width, longer nearer the shore. */
private val RIPPLES =
    listOf(
        Triple(36f, 46f, 18f),
        Triple(300f, 58f, 22f),
        Triple(90f, 88f, 28f),
        Triple(190f, 104f, 24f),
        Triple(24f, 120f, 34f),
        Triple(320f, 128f, 30f),
    )

/** The caregiver's lake's fish (paper_lake_lifted_front), facing right and left. */
private const val FISH_RIGHT = "M1,6L6,2.5V9.5L1,6ZM5,6C8,1.5 15,1.5 19,6C15,10.5 8,10.5 5,6Z"
private const val FISH_LEFT = "M19,6L14,2.5V9.5L19,6ZM15,6C12,1.5 5,1.5 1,6C5,10.5 12,10.5 15,6Z"
private const val FISH_HEIGHT = 12f
private val FISH =
    listOf(
        Fish(60f, 30f, 0.8f, facesLeft = false),
        Fish(150f, 62f, 1f, facesLeft = true),
        Fish(300f, 40f, 0.7f, facesLeft = true),
        Fish(96f, 80f, 1.15f, facesLeft = false),
        Fish(215f, 92f, 0.9f, facesLeft = false),
    )
