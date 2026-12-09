// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom.pdf

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.domain.auth.SignOut
import com.github.se.oncompanion.domain.auth.SignOutState
import com.github.se.oncompanion.model.reminder.FakeReminderCleanup
import com.github.se.oncompanion.model.session.FakeCleanupJournal
import com.github.se.oncompanion.model.session.FakeLocalSessionRepository
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import java.io.File
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    SessionAccess.reopen()
  }

  @Test
  fun install_makesPdfsWithAndroid_butKeepsAMakerATestSet() {
    SummaryPdfMakerProvider.install(context)
    assertTrue(SummaryPdfMakerProvider.maker is AndroidSummaryPdfMaker)

    val fake = FakeSummaryPdfMaker()
    SummaryPdfMakerProvider.maker = fake
    SummaryPdfMakerProvider.install(context)

    assertSame(fake, SummaryPdfMakerProvider.maker)
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun signingOut_deletesThePdf_andNothingElseOfTheCache() = runTest {
    val auth = FakeAuthRepository().apply { signInWithGoogle("alex") }
    val signOut =
        SignOut(
                auth,
                FakeLocalSessionRepository(),
                backgroundScope,
                reminders = FakeReminderCleanup(),
            )
            .apply { initialize(FakeCleanupJournal()) }
    val pdf = File(context.cacheDir, "${AndroidSummaryPdfMaker.DIRECTORY}/Symptoms summary.pdf")
    pdf.parentFile!!.mkdirs()
    pdf.writeText("%PDF")
    // Another feature's file, beside the PDF's folder
    val other = File(context.cacheDir, "other.txt").apply { writeText("kept") }
    // Installed again, as each new activity does
    SummaryPdfMakerProvider.install(context, signOut)
    SummaryPdfMakerProvider.install(context, signOut)

    signOut.begin {}
    runCurrent()

    assertEquals(SignOutState.COMPLETE, signOut.state.value)
    assertFalse(pdf.parentFile!!.exists())
    assertTrue(other.exists())
    other.delete()
  }
}
