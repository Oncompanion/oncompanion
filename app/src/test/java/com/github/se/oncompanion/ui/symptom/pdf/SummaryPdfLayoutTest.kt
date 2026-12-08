// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/** Tests of [SummaryPdfLayout]: the pages of the symptoms summary PDF, measured and drawn. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SummaryPdfLayoutTest {

  private val fonts = SummaryPdfFonts.of(ApplicationProvider.getApplicationContext<Context>())

  private fun entry(time: String, notes: String? = null) =
      SummaryPdfEntry(time, "Fatigue", notes?.let { "Severe fatigue · $it" }, null)

  private fun day(date: String, entries: List<SummaryPdfEntry>) =
      SummaryPdfDay(date, "$date (continued)", entries)

  private fun pdf(
      rows: List<List<String>> = listOf(listOf("Fatigue", "2", "Severe", "Mild")),
      days: List<SummaryPdfDay> = listOf(day("3 Nov 2026", listOf(entry("09:00", "Tired")))),
  ) =
      SummaryPdf(
          fileName = "Symptoms summary 12 Oct – 7 Nov 2026",
          title = "Symptoms summary",
          subtitle = "Alex · Logged by Alex and Sam · 12 Oct – 7 Nov 2026",
          chart =
              SummaryPdfChart(
                  title = "How hard each day felt",
                  hint = "Highest intensity the patient logged each day",
                  levels = listOf("Mild", "Moderate", "Severe"),
                  days =
                      List(27) {
                        SummaryPdfChartDay(if (it % 3 == 0) it % 10 + 1 else null, it % 2 == 0)
                      },
                  dayLabels =
                      mapOf(
                          0 to "12 Oct",
                          7 to "19 Oct",
                          14 to "26 Oct",
                          21 to "2 Nov",
                          26 to "7 Nov",
                      ),
                  legend = "Logged without an intensity",
              ),
          table = SummaryPdfTable(listOf("Symptom", "Times", "Highest", "Latest"), rows),
          entriesTitle = "Entries by day",
          days = days,
          footer = "Made with oncompanion. A record of what Alex logged, not a medical assessment.",
          pageFormat = "%1\$d / %2\$d",
      )

  /** 90 days of three entries, each with long notes. */
  private val longPdf =
      pdf(
          days =
              (1..90).map { n ->
                day(
                    "Day $n",
                    listOf("08:00", "13:00", "20:00").map {
                      entry(it, "Notes of day $n at $it. ".repeat(12))
                    },
                )
              }
      )

  private fun texts(page: List<PdfPiece>) = page.filterIsInstance<TextPiece>().map { it.text }

  @Test
  fun aShortSummary_isOnePage_withTheChartTheTableAndTheEntries() {
    val layout = SummaryPdfLayout(pdf(), fonts)

    assertEquals(1, layout.pages.size)
    val page = layout.pages.single()
    assertEquals(
        listOf(
            "Symptoms summary",
            "Alex · Logged by Alex and Sam · 12 Oct – 7 Nov 2026",
            "How hard each day felt",
            "Highest intensity the patient logged each day",
            "Entries by day",
            "3 Nov 2026",
        ),
        texts(page),
    )
    assertEquals(1, page.filterIsInstance<ChartPiece>().size)
    assertEquals(
        listOf(
            listOf("Symptom", "Times", "Highest", "Latest"),
            listOf("Fatigue", "2", "Severe", "Mild"),
        ),
        page.filterIsInstance<TableRowPiece>().map { it.cells },
    )
    assertEquals(
        listOf(entry("09:00", "Tired")),
        page.filterIsInstance<EntryPiece>().map { it.entry },
    )
  }

  @Test
  fun aLongSummary_spansPages_withEveryEntryOnce_inOrder_andNothingCut() {
    val layout = SummaryPdfLayout(longPdf, fonts)

    assertTrue(layout.pages.size > 5)
    assertEquals(
        longPdf.days.flatMap { it.entries },
        layout.pages.flatten().filterIsInstance<EntryPiece>().map { it.entry },
    )
    layout.pages.forEach { page ->
      assertTrue(page.sumOf { it.height.toDouble() } <= layout.contentHeight)
    }
  }

  @Test
  fun aDayThatContinues_hasItsHeadingAgain_atTheTopOfTheNextPage() {
    val layout =
        SummaryPdfLayout(
            pdf(
                days =
                    listOf(
                        day("5 Nov 2026", List(40) { entry("09:00", "Long notes. ".repeat(10)) })
                    )
            ),
            fonts,
        )

    assertTrue(layout.pages.size > 1)
    layout.pages.drop(1).forEach { page ->
      assertEquals("5 Nov 2026 (continued)", (page.first() as TextPiece).text)
      assertTrue(page[1] is EntryPiece)
    }
  }

  @Test
  fun anEntryTallerThanAPage_isSlicedOverPages_withEveryLineOnce_underItsDayContinued() {
    // Notes of 60 short lines, and of as many lines as 1,000 characters hold
    val cases = listOf((1..60).map { "- item $it" }, List(500) { "-" })
    for (notes in cases) {
      val entry = SummaryPdfEntry("09:00", "Fatigue", notes.joinToString("\n"), null)
      val layout = SummaryPdfLayout(pdf(days = listOf(day("5 Nov 2026", listOf(entry)))), fonts)

      val slices = layout.pages.flatten().filterIsInstance<EntryPiece>()
      assertTrue(slices.size > 1)
      assertEquals(listOf("Fatigue") + notes, slices.flatMap { it.lineTexts })
      // The day's heading starts the page of the first slice; each other slice starts a page
      // under the heading again
      val first = layout.pages.indexOfFirst { slices.first() in it }
      val page = layout.pages[first]
      assertEquals("5 Nov 2026", (page[page.indexOf(slices.first()) - 1] as TextPiece).text)
      layout.pages.drop(first + 1).forEach {
        assertEquals("5 Nov 2026 (continued)", (it.first() as TextPiece).text)
        assertTrue(it[1] is EntryPiece)
      }
      layout.pages.forEach {
        assertTrue(it.sumOf { piece -> piece.height.toDouble() } <= layout.contentHeight)
      }
    }
  }

  @Test
  fun aTableThatContinues_hasItsHeaderAgain_atTheTopOfTheNextPage() {
    val rows = List(60) { listOf("Symptom named by the patient number $it", "1", "–", "–") }
    val layout = SummaryPdfLayout(pdf(rows = rows, days = emptyList()), fonts)

    assertTrue(layout.pages.size > 1)
    val tableRows = layout.pages.flatten().filterIsInstance<TableRowPiece>().map { it.cells }
    assertEquals(rows, tableRows.filter { it.first() != "Symptom" })
    layout.pages.drop(1).forEach { page ->
      assertEquals(
          listOf("Symptom", "Times", "Highest", "Latest"),
          (page.first() as TableRowPiece).cells,
      )
    }
    // Without entries, there's no heading for them
    assertTrue("Entries by day" !in layout.pages.flatMap { texts(it) })
  }

  @Test
  fun everyPage_isDrawnInsideItsMargins_withItsFooter() {
    val layout = SummaryPdfLayout(longPdf, fonts)

    for (index in listOf(0, layout.pages.lastIndex)) {
      val bitmap =
          Bitmap.createBitmap(
              SummaryPdfLayout.PAGE_WIDTH,
              SummaryPdfLayout.PAGE_HEIGHT,
              Bitmap.Config.ARGB_8888,
          )
      layout.draw(index, Canvas(bitmap))

      // The blocks at the top, the footer at the bottom, nothing in the bottom margin
      assertTrue(inkIn(bitmap, top = 56, bottom = 200) > 0)
      assertTrue(
          inkIn(
              bitmap,
              top = SummaryPdfLayout.PAGE_HEIGHT - 80,
              bottom = SummaryPdfLayout.PAGE_HEIGHT - 56,
          ) > 0
      )
      assertEquals(
          0,
          inkIn(
              bitmap,
              top = SummaryPdfLayout.PAGE_HEIGHT - 55,
              bottom = SummaryPdfLayout.PAGE_HEIGHT,
          ),
      )
    }
  }

  @Test
  fun aFullPage_endsAboveItsFooter_andEachPageHasItsNumber() {
    // A slice of a long entry fills its page to within a line
    val notes = List(500) { "-" }.joinToString("\n")
    val entry = SummaryPdfEntry("09:00", "Fatigue", notes, null)
    val layout = SummaryPdfLayout(pdf(days = listOf(day("5 Nov 2026", listOf(entry)))), fonts)

    // Measured from where the footer is drawn, not from the room the layout thinks it has: the
    // blocks end 16 pt above it
    val bottom = layout.pages.maxOf { page -> 56f + page.sumOf { it.height.toDouble() }.toFloat() }
    assertTrue(bottom <= layout.footerTop - 16)
    assertTrue(bottom > layout.footerTop - 100)
    val pages = layout.pages.size
    assertEquals(
        (1..pages).map { "$it / $pages" },
        layout.pages.indices.map { layout.pageNumber(it) },
    )
  }

  @Test
  fun theChartsDates_neverOverlap_andKeepTheFirstAndLast() {
    // Dates of 40 pt under 90 days of 4.5 pt, and under 7 days of 60 pt, every day dated
    for (days in listOf(90, 7)) {
      val widths = (0 until days).associateWith { 40f }
      val placed = dayLabelPositions(widths, days, plotWidth = 420f)

      assertEquals(0f, placed[0])
      assertEquals(380f, placed[days - 1])
      placed.values.sorted().zipWithNext().forEach { (left, right) ->
        assertTrue(right - left >= 40f)
      }
    }
    assertEquals(7, dayLabelPositions((0 until 7).associateWith { 40f }, 7, 420f).size)
  }

  @Test
  fun aSliceOfAnEntry_showsOnlyItsOwnLines_withTheTimeOnTheFirstOnly() {
    val notes = (1..60).joinToString("\n") { "- item $it" }
    // The day's second entry: a line separates it from the first, not its slices from each other
    val entry = SummaryPdfEntry("09:00", "Fatigue", notes, null)
    val layout =
        SummaryPdfLayout(
            pdf(days = listOf(day("5 Nov 2026", listOf(entry("08:00"), entry)))),
            fonts,
        )
    val slices = layout.pages.flatten().filterIsInstance<EntryPiece>().filter { it.entry == entry }
    assertTrue(slices.size > 1)

    slices.forEachIndexed { index, slice ->
      val bitmap =
          Bitmap.createBitmap(
              SummaryPdfLayout.PAGE_WIDTH,
              SummaryPdfLayout.PAGE_HEIGHT,
              Bitmap.Config.ARGB_8888,
          )
      slice.draw(Canvas(bitmap), 100f)

      // Nothing of the lines before or after it
      assertEquals(0, inkIn(bitmap, top = 0, bottom = 98))
      assertEquals(index == 0, inkIn(bitmap, top = 98, bottom = 103) > 0)
      assertEquals(
          0,
          inkIn(bitmap, top = 101 + slice.height.toInt(), bottom = SummaryPdfLayout.PAGE_HEIGHT),
      )
      // The time, in the column left of the text, on the first slice only
      val time = inkIn(bitmap, top = 0, bottom = bitmap.height, left = 0, right = 56 + 52)
      assertEquals(index == 0, time > 0)
    }
  }

  /** How many pixels of [bitmap] are drawn on between [top] and [bottom], [left] and [right]. */
  private fun inkIn(
      bitmap: Bitmap,
      top: Int,
      bottom: Int,
      left: Int = 0,
      right: Int = bitmap.width,
  ): Int {
    var count = 0
    for (y in top until bottom) for (x in left until right) {
      if (bitmap.getPixel(x, y) != Color.TRANSPARENT) count++
    }
    return count
  }
}
