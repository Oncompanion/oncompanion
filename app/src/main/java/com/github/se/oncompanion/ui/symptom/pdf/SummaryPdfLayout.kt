// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom.pdf

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.symptom.Severity
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.ui.theme.OnSurfaceLight
import com.github.se.oncompanion.ui.theme.OnSurfaceVariantLight
import com.github.se.oncompanion.ui.theme.OutlineVariantLight
import com.github.se.oncompanion.ui.theme.PrimaryLight

/**
 * The typefaces the PDF is written in: the app's Figtree.
 *
 * @property regular for the text
 * @property medium for the names of the symptoms
 * @property semibold for the headings
 */
internal data class SummaryPdfFonts(
    val regular: Typeface,
    val medium: Typeface,
    val semibold: Typeface,
) {
  companion object {
    /** The app's fonts, read from [context]. */
    fun of(context: Context) =
        SummaryPdfFonts(
            regular = font(context, R.font.figtree_regular),
            medium = font(context, R.font.figtree_medium),
            semibold = font(context, R.font.figtree_semibold),
        )

    private fun font(context: Context, id: Int) =
        ResourcesCompat.getFont(context, id) ?: Typeface.DEFAULT
  }
}

/**
 * The pages of [pdf] on A4 paper, measured and ready to draw (design: M3, "Symptoms · Share as PDF
 * · Share as PDF"): the title, the chart and the table, then the entries by day. A page break never
 * cuts a block, repeats the table's header or the day's heading above what continues, and every
 * page ends with [SummaryPdf.footer] and its number. It is drawn on any [Canvas], so it can be
 * checked on a bitmap as well as written to a PDF.
 */
internal class SummaryPdfLayout(private val pdf: SummaryPdf, fonts: SummaryPdfFonts) {

  private val paints = PdfPaints(fonts)
  private val footer = wrap(pdf.footer, paints.footer, CONTENT_WIDTH - PAGE_NUMBER_WIDTH)

  /** Where the footer starts on each page, from the top of the page. */
  val footerTop: Float = PAGE_HEIGHT - MARGIN - footer.height

  /** The height left for the blocks on a page, above its footer. */
  val contentHeight: Float = footerTop - MARGIN - FOOTER_GAP

  /** What each page draws, from the top. */
  val pages: List<List<PdfPiece>> = paginate(blocks(), contentHeight)

  /** Draws page [index] (from 0) on [canvas], a page wide and tall. */
  fun draw(index: Int, canvas: Canvas) {
    var top = MARGIN
    pages[index].forEach {
      it.draw(canvas, top)
      top += it.height
    }
    canvas.drawLayout(footer, MARGIN, footerTop)
    val number = pageNumber(index)
    val x = MARGIN + CONTENT_WIDTH - paints.footer.measureText(number)
    canvas.drawText(number, x, footerTop - paints.footer.ascent(), paints.footer)
  }

  /** The number written at the bottom of page [index] (from 0): "1 / 3". */
  fun pageNumber(index: Int): String = pdf.pageNumber(index + 1, pages.size)

  private fun blocks(): List<PdfBlock<PdfPiece>> = buildList {
    add(block(TextPiece(pdf.title, paints.title), keepWithNext = true))
    add(block(TextPiece(pdf.subtitle, paints.subtitle, spaceBefore = 4f)))
    add(block(TextPiece(pdf.chart.title, paints.section, SECTION_SPACE), keepWithNext = true))
    add(block(TextPiece(pdf.chart.hint, paints.hint, spaceBefore = 2f), keepWithNext = true))
    add(block(ChartPiece(pdf.chart, paints)))
    if (pdf.table.rows.isNotEmpty()) {
      val header = block(TableRowPiece(pdf.table.header, paints, isHeader = true), true)
      add(header)
      pdf.table.rows.forEach { add(block(TableRowPiece(it, paints), repeat = header)) }
    }
    if (pdf.days.isEmpty()) return@buildList
    add(block(TextPiece(pdf.entriesTitle, paints.section, SECTION_SPACE), keepWithNext = true))
    val entriesTitle = last()
    pdf.days.forEachIndexed { dayIndex, day ->
      val heading = block(TextPiece(day.heading, paints.day, DAY_SPACE), keepWithNext = true)
      add(heading)
      val continued = block(TextPiece(day.continuedHeading, paints.day))
      // Under the headings it moves with, the first slice of an entry fits on an empty page
      val above = heading.height + if (dayIndex == 0) entriesTitle.height else 0f
      day.entries.forEachIndexed { index, entry ->
        val slices =
            entrySlices(
                entry,
                paints,
                isFirst = index == 0,
                firstRoom = contentHeight - if (index == 0) above else continued.height,
                room = contentHeight - continued.height,
            )
        slices.forEachIndexed { slice, piece ->
          add(block(piece, repeat = continued.takeIf { index > 0 || slice > 0 }))
        }
      }
    }
  }

  /** [piece] as a block as tall as it is. */
  private fun block(
      piece: PdfPiece,
      keepWithNext: Boolean = false,
      repeat: PdfBlock<PdfPiece>? = null,
  ) = PdfBlock(piece, piece.height, keepWithNext, repeat)

  companion object {
    /** The width of an A4 page, in points. */
    const val PAGE_WIDTH = 595

    /** The height of an A4 page, in points. */
    const val PAGE_HEIGHT = 842
  }
}

/** Something drawn across a page of the PDF, between its margins. */
internal sealed interface PdfPiece {
  /** How much of the page it takes, with the space above it. */
  val height: Float

  /** Draws it on [canvas], from [top] down. */
  fun draw(canvas: Canvas, top: Float)
}

/**
 * A text across the page, wrapped onto as many lines as it needs.
 *
 * @property text what it says
 */
internal class TextPiece(val text: String, paint: TextPaint, private val spaceBefore: Float = 0f) :
    PdfPiece {
  private val layout = wrap(text, paint, CONTENT_WIDTH)
  override val height = spaceBefore + layout.height

  override fun draw(canvas: Canvas, top: Float) =
      canvas.drawLayout(layout, MARGIN, top + spaceBefore)
}

/**
 * A row of the symptoms table, a line above it: the symptom, the count in teal, then the highest
 * and latest strength. A long name wraps in its column.
 *
 * @property cells what its columns say
 */
internal class TableRowPiece(
    val cells: List<String>,
    private val paints: PdfPaints,
    private val isHeader: Boolean = false,
) : PdfPiece {
  private val columns = COLUMN_WEIGHTS.map { CONTENT_WIDTH * it / COLUMN_WEIGHTS.sum() }
  private val layouts = cells.mapIndexed { index, cell ->
    val paint =
        when {
          isHeader -> paints.header
          index == 0 -> paints.name
          index == 1 -> paints.count
          else -> paints.body
        }
    wrap(cell, paint, columns[index] - CELL_GAP)
  }
  // The header leaves room under the chart
  private val spaceBefore = if (isHeader) SECTION_SPACE / 2 else 0f
  override val height = spaceBefore + layouts.maxOf { it.height } + 2 * ROW_PADDING

  override fun draw(canvas: Canvas, top: Float) {
    if (!isHeader) canvas.drawLine(MARGIN, top, MARGIN + CONTENT_WIDTH, top, paints.line)
    var x = MARGIN
    layouts.forEachIndexed { index, layout ->
      canvas.drawLayout(layout, x, top + spaceBefore + ROW_PADDING)
      x += columns[index]
    }
  }
}

/**
 * An entry of a day, or a slice of one too tall for a page, a line above it unless it is the day's
 * first: its time, then what was logged, its strengths and notes in full, and who added it. Only an
 * entry's first slice shows its time.
 *
 * @property entry the entry it is from
 */
internal class EntryPiece(
    val entry: SummaryPdfEntry,
    private val paints: PdfPaints,
    private val isFirst: Boolean,
    private val time: StaticLayout?,
    private val lines: List<LayoutLines>,
) : PdfPiece {
  /** The text of each line it draws, from the top. */
  val lineTexts: List<String>
    get() = lines.flatMap { it.texts }

  override val height =
      maxOf(time?.height?.toFloat() ?: 0f, lines.sumOf { it.height.toDouble() }.toFloat()) +
          2 * ROW_PADDING

  override fun draw(canvas: Canvas, top: Float) {
    if (!isFirst) canvas.drawLine(MARGIN, top, MARGIN + CONTENT_WIDTH, top, paints.line)
    time?.let { canvas.drawLayout(it, MARGIN, top + ROW_PADDING) }
    var y = top + ROW_PADDING
    lines.forEach {
      it.draw(canvas, MARGIN + TIME_WIDTH, y)
      y += it.height
    }
  }
}

/**
 * [entry] as pieces of a page: one, or slices cut between its lines when it is taller than a page,
 * since notes can hold many lines. The first slice is at most [firstRoom] tall and the others
 * [room], so each fits on a page under the headings it comes with. A slice after the first has no
 * line above it: it starts its page.
 */
internal fun entrySlices(
    entry: SummaryPdfEntry,
    paints: PdfPaints,
    isFirst: Boolean,
    firstRoom: Float,
    room: Float,
): List<EntryPiece> {
  val width = CONTENT_WIDTH - TIME_WIDTH
  val parts =
      listOfNotNull(
          wrap(entry.title, paints.name, width),
          entry.details?.let { wrap(it, paints.body, width) },
          entry.addedBy?.let { wrap(it, paints.hint, width) },
      )
  // Each line, then the lines shared out greedily on slices that fit their room
  val slices = mutableListOf(mutableListOf<LayoutLines>())
  var used = 0f
  parts.forEach { layout ->
    (0 until layout.lineCount).forEach { line ->
      val height = (layout.getLineBottom(line) - layout.getLineTop(line)).toFloat()
      val limit = (if (slices.size == 1) firstRoom else room) - 2 * ROW_PADDING
      if (used > 0 && used + height > limit) {
        slices += mutableListOf<LayoutLines>()
        used = 0f
      }
      val current = slices.last()
      val previous = current.lastOrNull()
      if (previous?.layout === layout) current[current.lastIndex] = previous.extended()
      else current += LayoutLines(layout, line, line + 1)
      used += height
    }
  }
  val time = wrap(entry.time, paints.name, TIME_WIDTH)
  return slices.mapIndexed { index, lines ->
    EntryPiece(
        entry,
        paints,
        isFirst = isFirst || index > 0,
        time = time.takeIf { index == 0 },
        lines = lines,
    )
  }
}

/**
 * Lines [from] to [to] (excluded) of [layout], drawn alone: the slice of a text a page shows.
 *
 * @property layout the text they are from
 * @property from the first line
 * @property to the line after the last
 */
internal class LayoutLines(val layout: StaticLayout, val from: Int, val to: Int) {
  private val top = layout.getLineTop(from)

  /** How tall the lines are. */
  val height = (layout.getLineTop(to) - top).toFloat()

  /** The text of each line, without its line break. */
  val texts: List<String>
    get() =
        (from until to).map {
          layout.text
              .subSequence(layout.getLineStart(it), layout.getLineEnd(it))
              .toString()
              .trimEnd('\n')
        }

  /** These lines and the next one. */
  fun extended() = LayoutLines(layout, from, to + 1)

  /** Draws the lines on [canvas] from [x], [y], and nothing of the lines around them. */
  fun draw(canvas: Canvas, x: Float, y: Float) {
    canvas.withClip(x, y, x + layout.width, y + height) {
      withTranslation(x, y - top) { layout.draw(this) }
    }
  }
}

/**
 * The chart "How hard each day felt": the Mild, Moderate and Severe lines with their names, one bar
 * or open dot per day, a few dates under them, and what the dot means.
 *
 * @property chart what it shows
 */
internal class ChartPiece(val chart: SummaryPdfChart, private val paints: PdfPaints) : PdfPiece {
  private val labelHeight = paints.label.fontSpacing
  private val labelsWidth = chart.levels.maxOfOrNull { paints.label.measureText(it) } ?: 0f
  private val plotLeft = MARGIN + labelsWidth + CELL_GAP
  private val plotWidth = MARGIN + CONTENT_WIDTH - plotLeft
  override val height = CHART_SPACE + PLOT_HEIGHT + 2 * (CHART_SPACE + labelHeight)

  override fun draw(canvas: Canvas, top: Float) {
    val bottom = top + CHART_SPACE + PLOT_HEIGHT
    val label = paints.label
    // The top of each band, its name centered on it
    LEVELS.zip(chart.levels).forEach { (level, name) ->
      val y = bottom - heightOf(level)
      canvas.drawLine(plotLeft, y, plotLeft + plotWidth, y, paints.line)
      canvas.drawText(name, MARGIN, y - (label.ascent() + label.descent()) / 2, label)
    }
    canvas.drawLine(plotLeft, bottom, plotLeft + plotWidth, bottom, paints.line)
    // Bars and dots thin out as the period grows, so two days in a row never touch
    val slot = plotWidth / chart.days.size.coerceAtLeast(1)
    val barWidth = minOf(slot * BAR_FRACTION, MAX_BAR_WIDTH)
    val radius = minOf(slot * DOT_FRACTION, MAX_BAR_WIDTH) / 2
    chart.days.forEachIndexed { index, day ->
      val center = plotLeft + slot * (index + 0.5f)
      when {
        day.strongest != null ->
            canvas.drawRoundRect(
                center - barWidth / 2,
                bottom - heightOf(day.strongest),
                center + barWidth / 2,
                bottom,
                BAR_CORNER,
                BAR_CORNER,
                paints.bar,
            )
        day.hasEntries -> canvas.drawCircle(center, bottom - radius - 1f, radius, paints.dot)
      }
    }
    drawDayLabels(canvas, bottom + CHART_SPACE - label.ascent())
    // What the dot means
    val legendTop = bottom + 2 * CHART_SPACE + labelHeight
    canvas.drawCircle(plotLeft + LEGEND_DOT, legendTop + labelHeight / 2, LEGEND_DOT, paints.dot)
    val legendX = plotLeft + 2 * LEGEND_DOT + CELL_GAP
    canvas.drawText(chart.legend, legendX, legendTop - label.ascent(), label)
  }

  /** The dates under their bars, where [dayLabelPositions] puts them. */
  private fun drawDayLabels(canvas: Canvas, baseline: Float) {
    val widths = chart.dayLabels.mapValues { (_, label) -> paints.label.measureText(label) }
    dayLabelPositions(widths, chart.days.size, plotWidth).forEach { (index, x) ->
      canvas.drawText(chart.dayLabels.getValue(index), plotLeft + x, baseline, paints.label)
    }
  }

  private fun heightOf(intensity: Int) = PLOT_HEIGHT * intensity / SymptomEntry.MAX_INTENSITY
}

/**
 * Where the chart's dates start, from the left of a plot [plotWidth] wide with [days] days, given
 * the [widths] of the dates by the index of their day: each under its day, the last one ending with
 * the plot. A date without room before the next one is left out rather than overlap it.
 */
internal fun dayLabelPositions(
    widths: Map<Int, Float>,
    days: Int,
    plotWidth: Float,
): Map<Int, Float> {
  val last = days - 1
  val slot = plotWidth / days.coerceAtLeast(1)
  val lastX = plotWidth - (widths[last] ?: 0f)
  val placed = sortedMapOf<Int, Float>()
  var free = 0f
  widths.toSortedMap().forEach { (index, width) ->
    val x = slot * index
    if (index != last && x >= free && x + width + CELL_GAP <= lastX) {
      placed[index] = x
      free = x + width + CELL_GAP
    }
  }
  if (last in widths) placed[last] = lastX
  return placed
}

/** The styles of the PDF, in the app's light colors: it is printed on white paper. */
internal class PdfPaints(fonts: SummaryPdfFonts) {
  private val text = OnSurfaceLight.toArgb()
  private val variant = OnSurfaceVariantLight.toArgb()
  private val teal = PrimaryLight.toArgb()

  /** The title. */
  val title = paint(fonts.semibold, 20f, text)

  /** The line under the title. */
  val subtitle = paint(fonts.regular, 10f, variant)

  /** The headings of the chart and of the entries. */
  val section = paint(fonts.semibold, 13f, text)

  /** A day's heading. */
  val day = paint(fonts.semibold, 10f, variant)

  /** Whose strengths the chart shows, and who added an entry. */
  val hint = paint(fonts.regular, 8.5f, variant)

  /** The names of the table's columns. */
  val header = paint(fonts.medium, 8.5f, variant)

  /** A symptom's name, and an entry's time. */
  val name = paint(fonts.medium, 10f, text)

  /** A symptom's count. */
  val count = paint(fonts.medium, 10f, teal)

  /** The rest of the text. */
  val body = paint(fonts.regular, 10f, text)

  /** The names of the chart's bands and its dates. */
  val label = paint(fonts.regular, 8f, variant)

  /** The footer and page number. */
  val footer = paint(fonts.regular, 7.5f, variant)

  /** The lines of the table, the entries and the chart. */
  val line =
      Paint().apply {
        color = OutlineVariantLight.toArgb()
        strokeWidth = 0.75f
      }

  /** A day's bar. */
  val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = teal }

  /** A day logged without a strength. */
  val dot =
      Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = teal
        style = Paint.Style.STROKE
        strokeWidth = 1.25f
      }

  private fun paint(typeface: Typeface, size: Float, color: Int) =
      TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        this.typeface = typeface
        textSize = size
        this.color = color
      }
}

/** [value] wrapped in [width], in [paint]. */
private fun wrap(value: String, paint: TextPaint, width: Float): StaticLayout =
    StaticLayout.Builder.obtain(value, 0, value.length, paint, width.toInt().coerceAtLeast(1))
        .setIncludePad(false)
        .build()

private fun Canvas.drawLayout(layout: StaticLayout, x: Float, y: Float) {
  withTranslation(x, y) { layout.draw(this) }
}

// The page, in points (a PDF has no dp): 2 cm margins, the footer under the blocks
private const val MARGIN = 56f
private const val CONTENT_WIDTH = SummaryPdfLayout.PAGE_WIDTH - 2 * MARGIN
private const val FOOTER_GAP = 16f
private const val PAGE_NUMBER_WIDTH = 48f

// The space above a section and a day, and around a row's text
private const val SECTION_SPACE = 20f
private const val DAY_SPACE = 12f
private const val ROW_PADDING = 6f
private const val CELL_GAP = 6f
private const val TIME_WIDTH = 52f

// The share of the width each column takes, as in "Show to my doctor"
private val COLUMN_WEIGHTS = listOf(1.2f, 0.75f, 1f, 1f)

// The chart: the top of each band, its height, and its bars and dots
private val LEVELS = listOf(Severity.MAX_MILD, Severity.MAX_MODERATE, SymptomEntry.MAX_INTENSITY)
private const val PLOT_HEIGHT = 110f
private const val CHART_SPACE = 8f
private const val BAR_FRACTION = 0.55f
private const val DOT_FRACTION = 0.8f
private const val MAX_BAR_WIDTH = 8f
private const val BAR_CORNER = 1.5f
private const val LEGEND_DOT = 3f
