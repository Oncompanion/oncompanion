// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom.pdf

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import org.junit.After
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Tests of [SummaryPdfMakerProvider]. */
@RunWith(AndroidJUnit4::class)
class SummaryPdfMakerProviderTest {

  private val context = ApplicationProvider.getApplicationContext<Context>()
  private val original = runCatching { SummaryPdfMakerProvider.maker }.getOrNull()

  @After
  fun putTheOriginalBack() {
    SummaryPdfMakerProvider.maker = original ?: AndroidSummaryPdfMaker(context)
  }

  @Test
  fun install_makesPdfsWithAndroid_butKeepsAMakerATestSet() {
    SummaryPdfMakerProvider.install(context)
    assertTrue(SummaryPdfMakerProvider.maker is AndroidSummaryPdfMaker)

    val fake =
        object : SummaryPdfMaker {
          override suspend fun make(pdf: SummaryPdf) =
              Result.success(SummaryPdfFile(File("fake.pdf"), 1))

          override suspend fun clear() = Unit
        }
    SummaryPdfMakerProvider.maker = fake
    SummaryPdfMakerProvider.install(context)

    assertSame(fake, SummaryPdfMakerProvider.maker)
  }
}
