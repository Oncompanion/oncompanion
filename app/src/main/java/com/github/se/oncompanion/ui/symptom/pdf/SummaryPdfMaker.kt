// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.core.graphics.createBitmap
import com.github.se.oncompanion.domain.auth.SessionMemory
import com.github.se.oncompanion.domain.auth.SignOut
import com.github.se.oncompanion.domain.auth.SignOutProvider
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Makes the PDF of a symptoms summary on the phone, so it works offline, for the patient to share
 * it. ViewModels take it in their constructor, so their tests pass a fake rather than write files.
 */
interface SummaryPdfMaker {

  /** Writes [pdf] to a file, or says why it couldn't, so the screen can offer to retry. */
  suspend fun make(pdf: SummaryPdf): Result<SummaryPdfFile>

  /**
   * Deletes the PDFs made, once shared: the app keeps no copy of the patient's health details.
   * Returns whether none is left.
   */
  suspend fun clear(): Boolean
}

/**
 * A PDF made by [SummaryPdfMaker].
 *
 * @property file where it is, named after [SummaryPdf.fileName]
 * @property pages how many pages it has
 * @property firstPage its first page, read back from [file], for the patient to see what they send
 */
data class SummaryPdfFile(val file: File, val pages: Int, val firstPage: Bitmap)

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

  // A cancelled make still finishes writing: a clear asked meanwhile waits, so it deletes the file
  private val files = Mutex()

  override suspend fun make(pdf: SummaryPdf): Result<SummaryPdfFile> = files.withLock {
    withContext(dispatcher) { written(pdf) }
  }

  override suspend fun clear(): Boolean = files.withLock {
    withContext(dispatcher) { directory.deleteRecursively() }
  }

  /**
   * [pdf] written in the folder, or why it couldn't be. It never suspends, so catching everything
   * can't swallow a cancellation.
   */
  private fun written(pdf: SummaryPdf): Result<SummaryPdfFile> =
      try {
        val layout = SummaryPdfLayout(pdf, SummaryPdfFonts.of(context))
        directory.deleteRecursively()
        // A folder that can't be made fails as the file is opened, below
        directory.mkdirs()
        val file = File(directory, "${pdf.fileName.replace(UNSAFE, "-")}.pdf")
        write(layout, file)
        Result.success(SummaryPdfFile(file, layout.pages.size, firstPage(file)))
      } catch (e: Exception) {
        // A full disk, a missing font or a folder that can't be written: the screen says so
        directory.deleteRecursively()
        Result.failure(e)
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

  /** The first page of [file], drawn on white: the preview shows the file as it will be sent. */
  private fun firstPage(file: File): Bitmap =
      ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { descriptor ->
        PdfRenderer(descriptor).use { renderer ->
          renderer.openPage(0).use { page ->
            val width = (page.width * PREVIEW_SCALE).toInt()
            val height = (page.height * PREVIEW_SCALE).toInt()
            createBitmap(width, height).apply {
              // A PDF page has no background of its own
              eraseColor(Color.WHITE)
              page.render(this, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
            }
          }
        }
      }

  companion object {
    /** The folder of the app's cache the PDF is written in. */
    const val DIRECTORY = "summary_pdf"

    // Characters a file name can't hold on some of the apps it is shared to
    private val UNSAFE = Regex("""[\\/:*?"<>|]""")

    // Pixels per point of the preview: sharp on a phone's screen, without a large bitmap
    private const val PREVIEW_SCALE = 1.5f
  }
}

/** Gives the app its [SummaryPdfMaker], so ViewModels never handle a context. */
object SummaryPdfMakerProvider {
  /** The maker screens use; [install] must have been called, or a fake set. */
  @Volatile lateinit var maker: SummaryPdfMaker

  private val registered = mutableSetOf<SignOut>()

  /**
   * Uses [AndroidSummaryPdfMaker] with [context]'s app context, unless a test set a fake, and has
   * [signOut] delete the PDF: it holds the patient's health details, which the next account mustn't
   * find on the phone, even when they signed out before it was shared.
   */
  @Synchronized
  fun install(context: Context, signOut: SignOut = SignOutProvider.signOut) {
    if (!::maker.isInitialized) maker = AndroidSummaryPdfMaker(context)
    val directory = File(context.applicationContext.cacheDir, AndroidSummaryPdfMaker.DIRECTORY)
    // Once per sign-out coordinator, though each new activity installs it again
    if (registered.add(signOut)) signOut.register(SessionMemory { directory.deleteRecursively() })
  }
}
