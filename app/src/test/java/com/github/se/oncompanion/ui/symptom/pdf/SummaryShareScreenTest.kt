// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom.pdf

import android.content.Intent
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.symptom.SummaryPeriod
import com.github.se.oncompanion.domain.symptom.summaryOf
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.symptom.JournalDay
import com.github.se.oncompanion.ui.symptom.JournalEntry
import com.github.se.oncompanion.ui.symptom.SymptomSummaryUiState
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.xmlpull.v1.XmlPullParser

/** Tests of "Share as PDF": [SummaryShareContent] in each state, and [SummaryShareScreen]. */
@RunWith(AndroidJUnit4::class)
class SummaryShareScreenTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  private val ready = SummaryShareUiState.Ready(FakeSummaryPdfMaker.file(pages = 3))

  private fun setContent(
      state: SummaryShareUiState,
      onBack: () -> Unit = {},
      onRetry: () -> Unit = {},
      onShare: (SummaryPdfFile) -> Unit = {},
  ) {
    composeTestRule.setContent {
      SummaryShareContent(state, onBack = onBack, onRetry = onRetry, onShare = onShare)
    }
  }

  @Test
  fun whileThePdfIsMade_itShowsTheProgress_andShareWaits() {
    setContent(SummaryShareUiState.Making)

    composeTestRule.onNodeWithTag(C.Tag.symptom_share_making).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptom_share_button).assertIsNotEnabled()
    composeTestRule.onNodeWithTag(C.Tag.symptom_share_note).assertIsDisplayed()
  }

  @Test
  fun aPdfMade_showsItsFirstPage_itsPageCount_andTheNote_thenSharesIt() {
    val shared = mutableListOf<SummaryPdfFile>()
    setContent(ready, onShare = { shared += it })

    val page =
        composeTestRule
            .onNodeWithTag(C.Tag.symptom_share_preview)
            .assertIsDisplayed()
            .fetchSemanticsNode()
            .boundsInRoot
    val pages =
        composeTestRule
            .onNodeWithTag(C.Tag.symptom_share_pages)
            .assertTextEquals("3 pages: the chart, the table and every entry with its notes")
            .fetchSemanticsNode()
            .boundsInRoot
    // Under the page, not over it
    assertTrue(page.bottom <= pages.top)
    composeTestRule
        .onNodeWithText(
            "This PDF holds your health details. Send it only to people you trust, like your " +
                "care team."
        )
        .assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptom_share_button).assertIsEnabled().performClick()

    assertEquals(listOf(ready.pdf), shared)
  }

  @Test
  fun aNewPdf_isTheOneShared() {
    val first = FakeSummaryPdfMaker.file(pages = 3, File("first.pdf"))
    val second = FakeSummaryPdfMaker.file(pages = 2, File("second.pdf"))
    var state: SummaryShareUiState by mutableStateOf(SummaryShareUiState.Ready(first))
    val shared = mutableListOf<File>()
    composeTestRule.setContent {
      SummaryShareContent(state, onBack = {}, onRetry = {}, onShare = { shared += it.file })
    }

    composeTestRule.onNodeWithTag(C.Tag.symptom_share_button).performClick()
    state = SummaryShareUiState.Ready(second)
    composeTestRule.onNodeWithTag(C.Tag.symptom_share_button).performClick()

    assertEquals(listOf(File("first.pdf"), File("second.pdf")), shared)
  }

  @Test
  fun aOnePagePdf_saysOnePage() {
    setContent(SummaryShareUiState.Ready(FakeSummaryPdfMaker.file(pages = 1)))

    composeTestRule
        .onNodeWithTag(C.Tag.symptom_share_pages)
        .assertTextEquals("1 page: the chart, the table and every entry with its notes")
  }

  @Test
  fun aPdfThatCantBeMade_saysSo_andRetryMakesItAgain() {
    var retries = 0
    setContent(SummaryShareUiState.Failed, onRetry = { retries++ })

    composeTestRule.onNodeWithText("Couldn't make the PDF").assertIsDisplayed()
    composeTestRule
        .onNodeWithText("Your symptoms are still on your phone. Please try again.")
        .assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptom_share_note).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptom_share_button).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.symptom_share_retry).performClick()

    assertEquals(1, retries)
  }

  @Test
  fun theBackArrow_callsBack() {
    var backs = 0
    setContent(ready, onBack = { backs++ })

    composeTestRule.onNodeWithTag(C.Tag.symptom_back_button).performClick()

    assertEquals(1, backs)
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun inLandscape_thePreviewIsBesideTheNote_andTheActionIsFullyVisible() {
    val cases =
        listOf(
            ready to C.Tag.symptom_share_button,
            SummaryShareUiState.Failed to C.Tag.symptom_share_retry,
        )
    for ((state, action) in cases) {
      composeTestRule.runOnUiThread {
        composeTestRule.activity.setContent {
          SummaryShareContent(state, onBack = {}, onRetry = {}, onShare = {})
        }
      }
      composeTestRule.onNodeWithTag(action).assertIsFullyVisible()
      composeTestRule.onNodeWithTag(C.Tag.symptom_share_note).assertIsFullyVisible()
      val card =
          composeTestRule
              .onNodeWithTag(
                  if (state == ready) C.Tag.symptom_share_preview else C.Tag.symptom_share_error
              )
              .assertIsDisplayed()
              .fetchSemanticsNode()
              .boundsInRoot
      val note =
          composeTestRule.onNodeWithTag(C.Tag.symptom_share_note).fetchSemanticsNode().boundsInRoot
      assertTrue(card.right <= note.left)
      // Beside the page rather than under it
      if (state == ready) {
        val pages =
            composeTestRule
                .onNodeWithTag(C.Tag.symptom_share_pages)
                .assertIsDisplayed()
                .fetchSemanticsNode()
                .boundsInRoot
        assertTrue(card.right <= pages.left)
      }
    }
  }

  // ----- With its ViewModel -----

  private val zurich = ZoneId.of("Europe/Zurich")

  /** Two entries from 3 to 5 November, seen on 7 November. */
  private fun summary(): SymptomSummaryUiState.Shown {
    val entries =
        listOf(
            SymptomEntry(
                id = "tired",
                types = listOf(SymptomType.FATIGUE),
                strengths = mapOf(SymptomType.FATIGUE to 8),
                occurredAt = Instant.parse("2026-11-03T08:00:00Z"),
            ),
            SymptomEntry(
                id = "nausea",
                types = listOf(SymptomType.NAUSEA),
                occurredAt = Instant.parse("2026-11-05T08:00:00Z"),
            ),
        )
    val period = SummaryPeriod.Dates(LocalDate.of(2026, 11, 3), LocalDate.of(2026, 11, 5))
    val now = Instant.parse("2026-11-07T08:00:00Z")
    val summary = summaryOf(entries, emptyList(), null, period, now, zurich)
    return SymptomSummaryUiState.Shown(
        summary = summary,
        days =
            summary.entries
                .groupBy { it.occurredAt.atZone(zurich).toLocalDate() }
                .map { (date, dayEntries) ->
                  JournalDay(
                      date,
                      dayEntries.map {
                        JournalEntry(it, it.occurredAt.atZone(zurich).toLocalTime())
                      },
                  )
                },
        today = LocalDate.of(2026, 11, 7),
        patientName = "Alex",
    )
  }

  @Test
  fun screen_makesThePdfOfTheSummary_andSharesItThroughTheShareSheet() {
    val activity = composeTestRule.activity
    // In the PDFs' folder of the cache, the only one the file provider shares
    val file =
        File(
            activity.cacheDir,
            "${AndroidSummaryPdfMaker.DIRECTORY}/Symptoms summary 3 – 5 Nov 2026.pdf",
        )
    val maker =
        FakeSummaryPdfMaker().apply { result = Result.success(FakeSummaryPdfMaker.file(2, file)) }
    val viewModel = SummaryShareViewModel(maker)
    composeTestRule.setContent { SummaryShareScreen(summary(), onBack = {}, viewModel = viewModel) }

    composeTestRule.onNodeWithTag(C.Tag.symptom_share_button).performClick()

    assertEquals("Symptoms summary 3 – 5 Nov 2026", maker.made.single().fileName)
    val chooser = shadowOf(activity).nextStartedActivity
    assertEquals(Intent.ACTION_CHOOSER, chooser.action)
    @Suppress("DEPRECATION") val send = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
    assertEquals(Intent.ACTION_SEND, send.action)
    assertEquals("application/pdf", send.type)
    assertEquals("Symptoms summary 3 – 5 Nov 2026", send.getStringExtra(Intent.EXTRA_TITLE))
    @Suppress("DEPRECATION") val uri = send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
    assertEquals("content", uri.scheme)
    assertEquals("${activity.packageName}$PROVIDER", uri.authority)
    assertEquals("Symptoms summary 3 – 5 Nov 2026.pdf", uri.lastPathSegment)
    assertEquals(uri, send.clipData!!.getItemAt(0).uri)
    // The app picked may read the PDF, and only read it
    assertEquals(Intent.FLAG_GRANT_READ_URI_PERMISSION, send.flags and GRANTS)
  }

  @Test
  fun theFileProvider_sharesOnlyThePdfFolder() {
    // Read from the configuration: FileProvider caches its folders across tests, under each test's
    // own cache folder, so asking it for a file's address can pass whatever the file says
    val parser = composeTestRule.activity.resources.getXml(R.xml.shared_files)
    val shared = mutableListOf<String>()
    while (parser.next() != XmlPullParser.END_DOCUMENT) {
      if (parser.eventType == XmlPullParser.START_TAG && parser.name != "paths") {
        shared += "${parser.name} ${parser.getAttributeValue(null, "path")}"
      }
    }

    assertEquals(listOf("cache-path ${AndroidSummaryPdfMaker.DIRECTORY}/"), shared)
  }

  @Test
  fun screen_backByTheArrowOrTheSystem_closesIt_andCallsBack() {
    for (back in listOf("arrow", "system")) {
      val maker = FakeSummaryPdfMaker()
      val viewModel = SummaryShareViewModel(maker)
      var backs = 0
      composeTestRule.runOnUiThread {
        composeTestRule.activity.setContent {
          SummaryShareScreen(
              summary(),
              onBack = { backs++ },
              viewModel = viewModel,
          )
        }
      }
      composeTestRule.onNodeWithTag(C.Tag.symptom_share_preview).assertIsDisplayed()

      if (back == "arrow") {
        composeTestRule.onNodeWithTag(C.Tag.symptom_back_button).performClick()
      } else {
        Espresso.pressBack()
      }

      composeTestRule.runOnIdle {
        assertEquals(back, 1, backs)
        assertEquals(back, SummaryShareUiState.Closed, viewModel.uiState.value)
      }
    }
  }

  private companion object {
    // Every grant an intent can pass on with its files
    const val GRANTS =
        Intent.FLAG_GRANT_READ_URI_PERMISSION or
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
            Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
            Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
  }
}
