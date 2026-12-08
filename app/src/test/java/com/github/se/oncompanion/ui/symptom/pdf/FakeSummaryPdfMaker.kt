// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom.pdf

import android.graphics.Bitmap
import java.io.File
import kotlinx.coroutines.CompletableDeferred

/** A [SummaryPdfMaker] that writes no file, for the tests of what makes and shares the PDF. */
class FakeSummaryPdfMaker : SummaryPdfMaker {

  /** What [make] gives: a 3-page PDF unless a test sets another, or a failure. */
  var result: Result<SummaryPdfFile> = Result.success(file(pages = 3))

  /** When set, [make] waits for it, so a test sees the PDF being made. */
  var gate: CompletableDeferred<Unit>? = null

  /** The PDFs [make] was asked for, in order. */
  val made = mutableListOf<SummaryPdf>()

  /** How many times [clear] was called. */
  var clears = 0
    private set

  override suspend fun make(pdf: SummaryPdf): Result<SummaryPdfFile> {
    made += pdf
    gate?.await()
    return result
  }

  override suspend fun clear(): Boolean {
    clears++
    return true
  }

  companion object {
    /** A PDF of [pages] pages, with a small first page in A4's proportions. */
    fun file(pages: Int, file: File = File("Symptoms summary.pdf")) =
        SummaryPdfFile(file, pages, Bitmap.createBitmap(119, 168, Bitmap.Config.ARGB_8888))
  }
}
