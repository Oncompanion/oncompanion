// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom.pdf

/**
 * The symptoms summary as its PDF says it, for the patient to send their care team (design: M3,
 * "Symptoms · Share as PDF · Share as PDF"). Every text is already written in the app's language
 * and the patient's date and time formats, so laying it out and drawing it need no resources.
 *
 * @property fileName the name of the file, without ".pdf": "Symptoms summary 12 Oct – 7 Nov 2026"
 * @property title the title at the top of the first page
 * @property subtitle the patient, who logged the entries and the period, under the title
 * @property chart the chart "How hard each day felt"
 * @property table one row per symptom: how many times, the highest and the latest strength
 * @property entriesTitle the heading above the entries by day
 * @property days the days with entries, oldest first
 * @property footer what every page ends with: made with oncompanion, not a medical assessment
 * @property pageFormat the page number, with the page and the number of pages: "%1$d / %2$d"
 */
data class SummaryPdf(
    val fileName: String,
    val title: String,
    val subtitle: String,
    val chart: SummaryPdfChart,
    val table: SummaryPdfTable,
    val entriesTitle: String,
    val days: List<SummaryPdfDay>,
    val footer: String,
    val pageFormat: String,
) {
  /** The number of [page] out of [pages], as it is written at the bottom of the page: "1 / 3". */
  fun pageNumber(page: Int, pages: Int): String = pageFormat.format(page, pages)
}

/**
 * The chart of the PDF: a bar for each day as high as the strongest strength logged that day, an
 * open dot for a day logged without one, nothing for a day without entries.
 *
 * @property title the chart's heading
 * @property hint whose strengths the bars are
 * @property levels the names of the Mild, Moderate and Severe bands, in that order
 * @property days every day of the period, oldest first
 * @property dayLabels the dates written under the bars, by the index of their day in [days]
 * @property legend what the open dot means
 */
data class SummaryPdfChart(
    val title: String,
    val hint: String,
    val levels: List<String>,
    val days: List<SummaryPdfChartDay>,
    val dayLabels: Map<Int, String>,
    val legend: String,
)

/**
 * One day of the chart.
 *
 * @property strongest the strongest strength logged that day, `null` if none was given
 * @property hasEntries whether something was logged that day, so a day without a strength shows a
 *   dot rather than nothing
 */
data class SummaryPdfChartDay(val strongest: Int?, val hasEntries: Boolean)

/**
 * The table of the symptoms, as "Show to my doctor" shows it.
 *
 * @property header the names of the columns: symptom, times, highest, latest
 * @property rows each symptom's cells, in the summary's order
 */
data class SummaryPdfTable(val header: List<String>, val rows: List<List<String>>)

/**
 * A day of the entries.
 *
 * @property heading the date
 * @property continuedHeading the heading repeated at the top of the next page when its entries
 *   continue there: "7 Nov 2026 (continued)"
 * @property entries the day's entries, in the order they were logged
 */
data class SummaryPdfDay(
    val heading: String,
    val continuedHeading: String,
    val entries: List<SummaryPdfEntry>,
)

/**
 * An entry of the PDF, with what the summary shows of it.
 *
 * @property time when it happened, in the phone's time zone
 * @property title the names of its symptoms
 * @property details its strengths in words and its notes; `null` when it has neither
 * @property addedBy "Added by Sam" when a caregiver added it, `null` otherwise
 */
data class SummaryPdfEntry(
    val time: String,
    val title: String,
    val details: String?,
    val addedBy: String?,
)
