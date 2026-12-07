// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom.pdf

import android.content.res.Resources
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.symptom.Severity
import com.github.se.oncompanion.ui.common.DateTimeFormats
import com.github.se.oncompanion.ui.symptom.JournalDay
import com.github.se.oncompanion.ui.symptom.SymptomSummaryUiState
import com.github.se.oncompanion.ui.symptom.daysBetween
import com.github.se.oncompanion.ui.symptom.details
import com.github.se.oncompanion.ui.symptom.label
import com.github.se.oncompanion.ui.symptom.namesInWords
import com.github.se.oncompanion.ui.symptom.tableCells
import com.github.se.oncompanion.ui.symptom.tableHeader
import com.github.se.oncompanion.ui.symptom.title
import java.time.format.DateTimeFormatter

/**
 * The summary as its PDF says it: what "Show to my doctor" shows, written with [resources] in the
 * app's language and with [formats], the patient's date and time formats. The PDF is read on
 * another day, so it writes dates rather than "Today", and the period says its year.
 *
 * [resources] are the screen's, not the app's: below Android 13 only an activity follows the
 * language chosen in the app's settings.
 */
internal fun SymptomSummaryUiState.Shown.toPdf(
    resources: Resources,
    formats: DateTimeFormats,
): SummaryPdf {
  val range = summary.range
  val period = daysBetween(range.firstDay, range.lastDay, resources, withYear = true)
  val loggedAndPeriod =
      if (loggedBy.isEmpty()) period
      else
          resources.getString(
              R.string.symptom_summary_doctor_logged_by,
              namesInWords(loggedBy, resources),
              period,
          )
  return SummaryPdf(
      fileName = resources.getString(R.string.symptom_summary_pdf_file_name, period),
      title = resources.getString(R.string.symptom_summary_title),
      subtitle =
          patientName?.let {
            resources.getString(R.string.symptom_summary_pdf_subtitle, it, loggedAndPeriod)
          } ?: loggedAndPeriod,
      chart = chart(resources),
      table =
          SummaryPdfTable(
              header = tableHeader(resources),
              rows = summary.symptoms.map { it.tableCells(resources) },
          ),
      entriesTitle = resources.getString(R.string.symptom_summary_doctor_entries_title),
      days = days.map { it.toPdf(resources, formats) },
      footer =
          patientName?.let { resources.getString(R.string.symptom_summary_pdf_footer, it) }
              ?: resources.getString(R.string.symptom_summary_pdf_footer_no_name),
      pageFormat = resources.getString(R.string.symptom_summary_pdf_page),
  )
}

/** The chart, with the first day and every seventh after it dated under its bar, and the last. */
private fun SymptomSummaryUiState.Shown.chart(resources: Resources): SummaryPdfChart {
  val day = DateTimeFormatter.ofPattern("d MMM", resources.configuration.locales[0])
  val days = summary.days
  val dated = days.indices.filter { it % DAYS_PER_LABEL == 0 } + days.lastIndex
  return SummaryPdfChart(
      title = resources.getString(R.string.symptom_summary_chart_title),
      hint = resources.getString(R.string.symptom_summary_doctor_chart_hint),
      levels = Severity.entries.map { resources.getString(it.label) },
      days = days.map { SummaryPdfChartDay(it.strongest, it.hasEntries) },
      dayLabels = dated.filter { it >= 0 }.associateWith { day.format(days[it].date) },
      legend = resources.getString(R.string.symptom_summary_chart_no_intensity),
  )
}

/** The day with its date, and each entry with its time, strengths, notes and who added it. */
private fun JournalDay.toPdf(resources: Resources, formats: DateTimeFormats): SummaryPdfDay {
  val heading = formats.date(date)
  return SummaryPdfDay(
      heading = heading,
      continuedHeading = resources.getString(R.string.symptom_summary_pdf_continued, heading),
      entries =
          entries.map {
            SummaryPdfEntry(
                time = formats.time(it.time),
                title = it.entry.title(resources),
                details = it.entry.details(resources),
                addedBy =
                    it.addedByName?.let { name ->
                      resources.getString(R.string.symptom_added_by, name)
                    },
            )
          },
  )
}

// The chart dates a day a week, as on the screen
private const val DAYS_PER_LABEL = 7
