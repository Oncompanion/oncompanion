// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.tour

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.ObserverModifierNode
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.observeReads
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.relocation.bringIntoView
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.launch

/**
 * Where the parts a guided tour points at are drawn on screen, by key. Each part marks itself with
 * [tourTarget]; the tour then rings the real component, so it can't drift from the screen it
 * explains.
 */
class TourTargets {
  private val bounds = mutableStateMapOf<String, Rect>()

  /**
   * The key of the part the step shown points at: that part scrolls into view, so a step never
   * points below the fold (the check-in on a phone held sideways, say).
   */
  var shown: String? by mutableStateOf(null)
    internal set

  /**
   * The room, in pixels, kept free above the part [shown] when it scrolls into view: the status bar
   * and a margin, which a screen drawn behind the bars would otherwise leave over it.
   */
  internal var clearAbove = 0f

  /** The room, in pixels, kept free below the part [shown]: the navigation bar and a margin. */
  internal var clearBelow = 0f

  /**
   * Where the part marked [key] is drawn, in window coordinates, or `null` while it isn't drawn
   * (not composed yet, or scrolled fully out of view).
   */
  fun boundsOf(key: String): Rect? = bounds[key]?.takeUnless { it.isEmpty }

  internal fun place(key: String, rect: Rect) {
    if (bounds[key] != rect) bounds[key] = rect
  }

  internal fun remove(key: String) {
    bounds.remove(key)
  }
}

/** The targets of the tour shown over this content; `null` outside a tour, the usual case. */
val LocalTourTargets = staticCompositionLocalOf<TourTargets?> { null }

/**
 * Marks this component as the part a guided tour step with [key] points at. Outside a tour it does
 * nothing.
 */
fun Modifier.tourTarget(key: String): Modifier = this then TourTargetElement(key)

private data class TourTargetElement(val key: String) : ModifierNodeElement<TourTargetNode>() {
  override fun create() = TourTargetNode(key)

  override fun update(node: TourTargetNode) {
    if (node.key != key) node.targets?.remove(node.key)
    node.key = key
  }

  // The layout inspector shows the marker by its key
  override fun InspectorInfo.inspectableProperties() {
    name = "tourTarget"
    value = key
  }
}

private class TourTargetNode(var key: String) :
    Modifier.Node(),
    GlobalPositionAwareModifierNode,
    CompositionLocalConsumerModifierNode,
    ObserverModifierNode {
  /** The tour this part was last placed in, so it leaves it when detached or moved to another. */
  var targets: TourTargets? = null

  /** This part's size when last placed, in pixels. */
  private var size = IntSize.Zero

  override fun onObservedReadsChanged() = followShown()

  /**
   * Scrolls this part into view while the tour's step points at it, and again each time it does,
   * with the tour's room around it so a bar drawn over the screen never hides it.
   */
  private fun followShown() {
    var pointedAt: TourTargets? = null
    observeReads { pointedAt = targets?.takeIf { it.shown == key } }
    val tour = pointedAt ?: return
    coroutineScope.launch {
      bringIntoView {
        Rect(0f, -tour.clearAbove, size.width.toFloat(), size.height + tour.clearBelow)
      }
    }
  }

  override fun onDetach() {
    targets?.remove(key)
    targets = null
  }

  override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
    size = coordinates.size
    val current = currentValueOf(LocalTourTargets)
    if (current !== targets) {
      targets?.remove(key)
      targets = current
      followShown()
    }
    current?.place(key, coordinates.boundsInWindow())
  }
}
