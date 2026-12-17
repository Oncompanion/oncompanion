// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.annotation.DrawableRes
import androidx.appcompat.content.res.AppCompatResources
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.test.core.app.ApplicationProvider
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

/**
 * Fails unless this text was laid out in the size and weight of [expected], in [color]. Find the
 * text with `useUnmergedTree = true`: a button merges its label into itself.
 */
fun SemanticsNodeInteraction.assertTextStyle(expected: TextStyle, color: Color) {
  val layouts = mutableListOf<TextLayoutResult>()
  val node = fetchSemanticsNode()
  checkNotNull(node.config[SemanticsActions.GetTextLayoutResult].action).invoke(layouts)
  val style = layouts.single().layoutInput.style
  val text = layouts.single().layoutInput.text
  assertEquals("$text size", expected.fontSize, style.fontSize)
  assertEquals("$text weight", expected.fontWeight, style.fontWeight)
  assertSameColor("$text color", color, style.color)
}

/** How this text is laid out. Find the text with `useUnmergedTree = true`. */
fun SemanticsNodeInteraction.textLayout(): TextLayoutResult {
  val layouts = mutableListOf<TextLayoutResult>()
  checkNotNull(fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action)
      .invoke(layouts)
  return layouts.single()
}

/**
 * Fails unless this text breaks its lines only between words: a word cut in two means its row left
 * it too little room to read. Find the text with `useUnmergedTree = true`.
 */
fun SemanticsNodeInteraction.assertNoWordIsCut() {
  val layout = textLayout()
  val text = layout.layoutInput.text.text
  for (line in 0 until layout.lineCount - 1) {
    val end = layout.getLineEnd(line)
    assertTrue("\"$text\" is cut after \"${text.take(end)}\"", text[end - 1].isWhitespace())
  }
}

/**
 * Fails unless [part] of this text sits whole on one of its lines: the text may wrap, but never
 * inside [part] ("2:30 / PM"). Find the text with `useUnmergedTree = true`.
 */
fun SemanticsNodeInteraction.assertKeepsOnOneLine(part: String) {
  val layout = textLayout()
  val text = layout.layoutInput.text.text
  // A no-break space reads as a space, so a text without one fails on where it breaks
  val start = text.replace('\u00A0', ' ').indexOf(part.replace('\u00A0', ' '))
  assertTrue("\"$part\" isn't in \"$text\"", start >= 0)
  val first = layout.getLineForOffset(start)
  val last = layout.getLineForOffset(start + part.length - 1)
  assertEquals("\"$part\" is split over lines in \"$text\"", first, last)
}

/**
 * The color drawn at ([x], [y]) from this node's top left corner. The test needs
 * `@GraphicsMode(GraphicsMode.Mode.NATIVE)` to draw real pixels.
 */
fun SemanticsNodeInteraction.colorAt(x: Dp, y: Dp): Color {
  val density = fetchSemanticsNode().layoutInfo.density
  val pixels = captureToImage().toPixelMap()
  return with(density) { pixels[x.roundToPx(), y.roundToPx()] }
}

/**
 * Fails unless this node draws the vector drawable [expected], and none of [among] is more alike:
 * each is drawn at the node's size, and compared by how much of its shape overlaps the node's.
 * Comparing with the others, not with a fixed score, keeps the check clear of anti-aliasing and of
 * a badge over the icon's corner. Colors don't count: the node's shape is whatever stands out from
 * its most common color, its background. The test needs `@GraphicsMode(GraphicsMode.Mode.NATIVE)`.
 */
fun SemanticsNodeInteraction.assertDrawsIcon(@DrawableRes expected: Int, among: Collection<Int>) {
  val pixels = captureToImage().toPixelMap()
  val colors = List(pixels.width * pixels.height) { pixels[it % pixels.width, it / pixels.width] }
  val background = colors.groupingBy { it }.eachCount().maxBy { it.value }.key
  fun distance(color: Color) =
      abs(color.red - background.red) +
          abs(color.green - background.green) +
          abs(color.blue - background.blue)
  val farthest = colors.maxOf(::distance)
  val drawn = colors.map { farthest > 0 && distance(it) > farthest / 2 }

  val context = ApplicationProvider.getApplicationContext<Context>()
  fun likeness(@DrawableRes icon: Int): Float {
    val bitmap = Bitmap.createBitmap(pixels.width, pixels.height, Bitmap.Config.ARGB_8888)
    checkNotNull(AppCompatResources.getDrawable(context, icon))
        .apply { setBounds(0, 0, pixels.width, pixels.height) }
        .draw(Canvas(bitmap))
    val shape =
        List(colors.size) {
          android.graphics.Color.alpha(bitmap.getPixel(it % pixels.width, it / pixels.width)) > 127
        }
    val both = drawn.indices.count { drawn[it] && shape[it] }
    val either = drawn.indices.count { drawn[it] || shape[it] }
    return both.toFloat() / either
  }

  val scores = (among + expected).distinct().associateWith(::likeness)
  val name = context.resources::getResourceEntryName
  val report = scores.entries.joinToString { "${name(it.key)} %.2f".format(it.value) }
  assertEquals("Most alike of $report", name(expected), name(scores.maxBy { it.value }.key))
  // A blank or unrelated drawing is least unlike something, so it must also be close
  assertTrue("Unlike ${name(expected)}: $report", scores.getValue(expected) >= 0.5f)
}

/** Fails unless [actual] is [expected], give or take the rounding of an 8-bit pixel. */
fun assertSameColor(message: String, expected: Color, actual: Color) {
  val channels = listOf(expected.red to actual.red, expected.green to actual.green)
  val close = (channels + (expected.blue to actual.blue)).all { (e, a) -> abs(e - a) <= 3 / 255f }
  assertTrue("$message: expected $expected, was $actual", close)
}

/** Checks line bounds and truncation. Find the text with `useUnmergedTree = true`. */
fun SemanticsNodeInteraction.assertTextIsNotClipped() {
  val layout = textLayout()
  assertTrue(
      "Text loses lines: ${layout.layoutInput.text}",
      !layout.multiParagraph.didExceedMaxLines,
  )
  for (line in 0 until layout.lineCount) {
    assertTrue("Text is ellipsized: ${layout.layoutInput.text}", !layout.isLineEllipsized(line))
    // Paragraph width can include unused row space; line bounds describe the drawn glyphs.
    assertTrue(
        "Text exceeds its width: ${layout.layoutInput.text}",
        layout.getLineRight(line) - layout.getLineLeft(line) <= layout.size.width + 1f,
    )
    assertTrue(
        "Text exceeds its height: ${layout.layoutInput.text}",
        layout.getLineBottom(line) <= layout.size.height + 1f,
    )
  }
}

/**
 * Fails unless this text is whole on a single line, e.g. a time in a column of fixed width, which
 * wraps when the column is too narrow. Find the text with `useUnmergedTree = true`.
 */
fun SemanticsNodeInteraction.assertIsWholeOnOneLine() {
  val layout = textLayout()
  assertEquals("Lines of: ${layout.layoutInput.text}", 1, layout.lineCount)
  assertTextIsNotClipped()
}

/**
 * Checks every text node, including dialog content, for lost or clipped lines, but the texts in
 * [except]: the shared top app bar keeps its title on one line, like Material's, so a title beside
 * an action can be cut at the largest font.
 */
fun ComposeTestRule.assertNoTextIsClipped(except: Set<String> = emptySet()) {
  val texts =
      onAllNodes(
          SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),
          useUnmergedTree = true,
      )
  for (index in 0 until texts.fetchSemanticsNodes().size) {
    if (texts[index].textLayout().layoutInput.text.text in except) continue
    texts[index].assertTextIsNotClipped()
  }
}
