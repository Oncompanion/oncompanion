// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom.pdf

import android.content.Context
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests of [AndroidSummaryPdfMaker] on a device: Robolectric can't make a
 * [android.graphics.pdf .PdfDocument], so the file is written and read back here.
 */
@RunWith(AndroidJUnit4::class)
class AndroidSummaryPdfMakerTest {

  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val directory = File(context.cacheDir, AndroidSummaryPdfMaker.DIRECTORY)

  @After
  fun deleteThePdfs() {
    directory.deleteRecursively()
  }

  private fun TestScope.maker() =
      AndroidSummaryPdfMaker(context, StandardTestDispatcher(testScheduler))

  /** A summary of [days] days of three entries with notes. */
  private fun pdf(name: String = "Symptoms summary 12 Oct – 7 Nov 2026", days: Int = 30) =
      SummaryPdf(
          fileName = name,
          title = "Symptoms summary",
          subtitle = "Alex · Logged by Alex and Sam · 12 Oct – 7 Nov 2026",
          chart =
              SummaryPdfChart(
                  title = "How hard each day felt",
                  hint = "Highest intensity the patient logged each day",
                  levels = listOf("Mild", "Moderate", "Severe"),
                  days = List(days) { SummaryPdfChartDay(it % 10 + 1, true) },
                  dayLabels = mapOf(0 to "12 Oct", days - 1 to "7 Nov"),
                  legend = "Logged without an intensity",
              ),
          table =
              SummaryPdfTable(
                  listOf("Symptom", "Times", "Highest", "Latest"),
                  listOf(listOf("Fatigue", "${3 * days}", "Severe", "Mild")),
              ),
          entriesTitle = "Entries by day",
          days =
              List(days) { day ->
                SummaryPdfDay(
                    "Day $day",
                    "Day $day (continued)",
                    List(3) {
                      SummaryPdfEntry("0$it:00", "Fatigue", "Notes of day $day. ".repeat(8), null)
                    },
                )
              },
          footer = "Made with oncompanion. A record of what Alex logged, not a medical assessment.",
          pageFormat = "%1\$d / %2\$d",
      )

  @Test
  fun makesThePdf_withEveryPage_namedAfterThePeriod() = runTest {
    val pdf = pdf()

    val made = maker().make(pdf).getOrThrow()

    assertEquals("Symptoms summary 12 Oct – 7 Nov 2026.pdf", made.file.name)
    assertEquals("%PDF", made.file.readBytes().take(4).toByteArray().decodeToString())
    val pages = SummaryPdfLayout(pdf, SummaryPdfFonts.of(context)).pages.size
    assertTrue(pages > 1)
    assertEquals(pages, made.pages)
    PdfRenderer(ParcelFileDescriptor.open(made.file, ParcelFileDescriptor.MODE_READ_ONLY)).use {
      assertEquals(pages, it.pageCount)
    }
  }

  @Test
  fun thePreview_isTheFirstPageReadBack_onWhite() = runTest {
    val page = maker().make(pdf()).getOrThrow().firstPage

    // A4 at one and a half pixels per point
    assertEquals(892, page.width)
    assertEquals(1263, page.height)
    // The margin is white; the title, at its top left, is drawn
    assertEquals(Color.WHITE, page.getPixel(10, 10))
    val title = (84 until 400).flatMap { x -> (84 until 120).map { y -> page.getPixel(x, y) } }
    assertTrue(title.any { it != Color.WHITE })
  }

  @Test
  fun aNameWithCharactersAFileCantHold_isMadeSafe() = runTest {
    val made = maker().make(pdf(name = "Symptoms summary 12/10/2026 – 7/11/2026")).getOrThrow()

    assertEquals("Symptoms summary 12-10-2026 – 7-11-2026.pdf", made.file.name)
  }

  @Test
  fun aNewPdf_replacesTheOneBefore_andClearDeletesIt() = runTest {
    val maker = maker()
    val first = maker.make(pdf(name = "First")).getOrThrow()
    val second = maker.make(pdf(name = "Second", days = 1)).getOrThrow()

    assertFalse(first.file.exists())
    assertEquals(listOf(second.file), directory.listFiles().orEmpty().toList())
    assertEquals(1, second.pages)

    assertTrue(maker.clear())

    assertFalse(directory.exists())
  }

  @Test
  fun aPdfThatCantBeWritten_isAFailure_thatLeavesNoFile() = runTest {
    // Longer than a file name can be
    val made = maker().make(pdf(name = "x".repeat(300)))

    assertTrue(made.isFailure)
    assertFalse(directory.exists())
  }
}
