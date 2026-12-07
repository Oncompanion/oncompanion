// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom.pdf

import android.content.Context
import android.content.res.Resources
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.domain.symptom.SummaryPeriod
import com.github.se.oncompanion.domain.symptom.summaryOf
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.ui.common.DateTimeFormats
import com.github.se.oncompanion.ui.symptom.JournalDay
import com.github.se.oncompanion.ui.symptom.JournalEntry
import com.github.se.oncompanion.ui.symptom.SymptomSummaryUiState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment

/** Tests of [toPdf]: what the symptoms summary PDF says, from the summary on the screen. */
@RunWith(AndroidJUnit4::class)
class SummaryPdfTextTest {

  private val zurich = ZoneId.of("Europe/Zurich")

  /** Saturday 7 November 2026, 09:00 in Zurich. */
  private val now = Instant.parse("2026-11-07T08:00:00Z")

  private val formats = DateTimeFormats(Locale.ENGLISH, "d MMM yyyy", deviceUses24Hours = true)

  private val tired =
      SymptomEntry(
          id = "tired",
          types = listOf(SymptomType.FATIGUE),
          strengths = mapOf(SymptomType.FATIGUE to 8),
          notes = "Tired after the infusion",
          occurredAt = Instant.parse("2026-11-03T08:00:00Z"),
      )
  private val pain =
      SymptomEntry(
          id = "pain",
          types = listOf(SymptomType.PAIN),
          occurredAt = Instant.parse("2026-11-04T08:00:00Z"),
      )
  private val nausea =
      SymptomEntry(
          id = "nausea",
          types = listOf(SymptomType.NAUSEA),
          strengths = mapOf(SymptomType.NAUSEA to 2),
          occurredAt = Instant.parse("2026-11-05T08:00:00Z"),
          addedBy = "sam",
          addedByName = "Sam",
      )
  /** Fatigue without a strength, at 00:30 on 6 November in Zurich: still 5 November in UTC. */
  private val night =
      SymptomEntry(
          id = "night",
          types = listOf(SymptomType.FATIGUE),
          occurredAt = Instant.parse("2026-11-05T23:30:00Z"),
      )

  private fun resources(language: String = "en"): Resources {
    RuntimeEnvironment.setQualifiers(language)
    return ApplicationProvider.getApplicationContext<Context>().resources
  }

  /** The summary from 12 October to 7 November, with its entries by day in Zurich. */
  private fun shown(
      symptoms: List<SymptomEntry> = listOf(night, nausea, tired, pain),
      loggedBy: List<String> = listOf("Alex", "Sam"),
      patientName: String? = "Alex",
  ): SymptomSummaryUiState.Shown {
    val period = SummaryPeriod.Dates(LocalDate.of(2026, 10, 12), LocalDate.of(2026, 11, 7))
    val summary = summaryOf(symptoms, emptyList(), null, period, now, zurich)
    return SymptomSummaryUiState.Shown(
        summary = summary,
        days =
            summary.entries
                .groupBy { it.occurredAt.atZone(zurich).toLocalDate() }
                .map { (date, entries) ->
                  JournalDay(
                      date,
                      entries.map { JournalEntry(it, it.occurredAt.atZone(zurich).toLocalTime()) },
                  )
                },
        today = LocalDate.of(2026, 11, 7),
        loggedBy = loggedBy,
        patientName = patientName,
    )
  }

  @Test
  fun theTitleAndFileName_sayThePeriodWithItsYear() {
    val pdf = shown().toPdf(resources(), formats)

    assertEquals("Symptoms summary", pdf.title)
    assertEquals("Symptoms summary 12 Oct – 7 Nov 2026", pdf.fileName)
  }

  @Test
  fun theSubtitle_namesThePatient_whoLogged_andThePeriod() {
    val cases =
        listOf(
            shown() to "Alex · Logged by Alex and Sam · 12 Oct – 7 Nov 2026",
            shown(loggedBy = listOf("Sam"), patientName = null) to
                "Logged by Sam · 12 Oct – 7 Nov 2026",
            shown(symptoms = emptyList(), loggedBy = emptyList()) to "Alex · 12 Oct – 7 Nov 2026",
        )
    for ((state, expected) in cases) {
      assertEquals(expected, state.toPdf(resources(), formats).subtitle)
    }
  }

  @Test
  fun theTable_countsEachSymptom_inTheSummarysOrder_withADash_withoutAnIntensity() {
    val table = shown().toPdf(resources(), formats).table

    assertEquals(listOf("Symptom", "Times", "Highest", "Latest"), table.header)
    assertEquals(
        listOf(
            listOf("Fatigue", "2", "Severe", "Severe"),
            listOf("Nausea", "1", "Mild", "Mild"),
            listOf("Pain", "1", "–", "–"),
        ),
        table.rows,
    )
  }

  @Test
  fun theEntries_areByDayOldestFirst_inThePhonesTimeZone_withTheirDetails() {
    val days = shown().toPdf(resources(), formats).days

    assertEquals(
        listOf(
            SummaryPdfDay(
                "3 Nov 2026",
                "3 Nov 2026 (continued)",
                listOf(
                    SummaryPdfEntry(
                        "09:00",
                        "Fatigue",
                        "Severe fatigue · Tired after the infusion",
                        null,
                    )
                ),
            ),
            SummaryPdfDay(
                "4 Nov 2026",
                "4 Nov 2026 (continued)",
                // Without an intensity or notes, it says only what was logged
                listOf(SummaryPdfEntry("09:00", "Pain", null, null)),
            ),
            SummaryPdfDay(
                "5 Nov 2026",
                "5 Nov 2026 (continued)",
                listOf(SummaryPdfEntry("09:00", "Nausea", "Mild nausea", "Added by Sam")),
            ),
            SummaryPdfDay(
                "6 Nov 2026",
                "6 Nov 2026 (continued)",
                listOf(SummaryPdfEntry("00:30", "Fatigue", null, null)),
            ),
        ),
        days,
    )
  }

  @Test
  fun theChart_hasEveryDay_withADateEachWeek_andTheLastDay() {
    val chart = shown().toPdf(resources(), formats).chart

    assertEquals("How hard each day felt", chart.title)
    assertEquals(listOf("Mild", "Moderate", "Severe"), chart.levels)
    // 12 October to 7 November: 27 days, the fatigue of 3 November the strongest
    assertEquals(27, chart.days.size)
    assertEquals(SummaryPdfChartDay(8, true), chart.days[22])
    assertEquals(SummaryPdfChartDay(null, true), chart.days[23])
    assertEquals(SummaryPdfChartDay(null, false), chart.days[0])
    assertEquals(
        mapOf(0 to "12 Oct", 7 to "19 Oct", 14 to "26 Oct", 21 to "2 Nov", 26 to "7 Nov"),
        chart.dayLabels,
    )
  }

  @Test
  fun everyPage_saysWhoseRecordItIs_andItsNumber() {
    val cases =
        listOf(
            "Alex" to
                "Made with oncompanion. A record of what Alex logged, not a medical assessment.",
            null to "Made with oncompanion. A record of what was logged, not a medical assessment.",
        )
    for ((name, expected) in cases) {
      val pdf = shown(patientName = name).toPdf(resources(), formats)
      assertEquals(expected, pdf.footer)
      assertEquals("2 / 3", pdf.pageNumber(2, 3))
    }
  }

  @Test
  fun inFrench_thePdfIsWrittenInFrench() {
    val pdf = shown().toPdf(resources("fr"), formats)

    assertEquals("Résumé des symptômes", pdf.title)
    assertEquals(listOf("Symptôme", "Fois", "Plus forte", "Dernière"), pdf.table.header)
    assertEquals("Nausées · intensité légère", pdf.days[2].entries.single().details)
    assertEquals("Ajouté par Sam", pdf.days[2].entries.single().addedBy)
  }
}
