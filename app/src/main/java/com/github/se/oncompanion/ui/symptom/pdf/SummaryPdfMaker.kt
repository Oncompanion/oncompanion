// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom.pdf

import android.content.Context
import android.graphics.pdf.PdfDocument
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Makes the PDF of a symptoms summary on the phone, so it works offline, for the patient to share
 * it. ViewModels take it in their constructor, so their tests pass a fake rather than write files.
 */
interface SummaryPdfMaker {

  /** Writes [pdf] to a file, or says why it couldn't, so the screen can offer to retry. */
  suspend fun make(pdf: SummaryPdf): Result<SummaryPdfFile>

  /** Deletes the PDFs made, once shared: the app keeps no copy of the patient's health details. */
  suspend fun clear()
}

/**
 * A PDF made by [SummaryPdfMaker].
 *
 * @property file where it is, named after [SummaryPdf.fileName]
 * @property pages how many pages it has
 */
data class SummaryPdfFile(val file: File, val pages: Int)

/**
 * Writes the PDF with Android's [PdfDocument] in a folder of the app's cache, the only PDF there:
 * making one deletes the one before.
 *
 * @param context any context: only its app context is kept, for the cache and the fonts
 * @param dispatcher where the PDF is drawn and written, away from the main thread
 */
class AndroidSummaryPdfMaker(
    context: Context,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : SummaryPdfMaker {
  private val context = context.applicationContext
  private val directory = File(this.context.cacheDir, DIRECTORY)

  override suspend fun make(pdf: SummaryPdf): Result<SummaryPdfFile> =
      withContext(dispatcher) {
        try {
          val layout = SummaryPdfLayout(pdf, SummaryPdfFonts.of(context))
          directory.deleteRecursively()
          check(directory.mkdirs()) { "The PDF folder couldn't be made" }
          val file = File(directory, "${pdf.fileName.replace(UNSAFE, "-")}.pdf")
          write(layout, file)
          Result.success(SummaryPdfFile(file, layout.pages.size))
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          // A full disk, a missing font or a folder that can't be written: the screen says so
          directory.deleteRecursively()
          Result.failure(e)
        }
      }

  override suspend fun clear() {
    withContext(dispatcher) { directory.deleteRecursively() }
  }

  private fun write(layout: SummaryPdfLayout, file: File) {
    val document = PdfDocument()
    try {
      layout.pages.indices.forEach { index ->
        val info =
            PdfDocument.PageInfo.Builder(
                    SummaryPdfLayout.PAGE_WIDTH,
                    SummaryPdfLayout.PAGE_HEIGHT,
                    index + 1,
                )
                .create()
        val page = document.startPage(info)
        layout.draw(index, page.canvas)
        document.finishPage(page)
      }
      file.outputStream().use { document.writeTo(it) }
    } finally {
      document.close()
    }
  }

  companion object {
    /** The folder of the app's cache the PDF is written in. */
    const val DIRECTORY = "summary_pdf"

    // Characters a file name can't hold on some of the apps it is shared to
    private val UNSAFE = Regex("""[\\/:*?"<>|]""")
  }
}

/** Gives the app its [SummaryPdfMaker], so ViewModels never handle a context. */
object SummaryPdfMakerProvider {
  @Volatile private var current: SummaryPdfMaker? = null

  /** The maker screens use; [install] must have been called, or a fake set. */
  var maker: SummaryPdfMaker
    get() = checkNotNull(current) { "SummaryPdfMakerProvider.install() wasn't called" }
    set(value) {
      current = value
    }

  /** Uses [AndroidSummaryPdfMaker] with [context]'s app context, unless a test set a fake. */
  @Synchronized
  fun install(context: Context) {
    if (current == null) current = AndroidSummaryPdfMaker(context)
  }
}
