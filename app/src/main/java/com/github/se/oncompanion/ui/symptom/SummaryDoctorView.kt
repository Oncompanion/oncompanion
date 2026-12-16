// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import android.content.res.Resources
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.symptom.SummarySymptom
import com.github.se.oncompanion.model.symptom.Severity
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.LakeTopAppBar
import com.github.se.oncompanion.ui.common.isCompactHeight
import com.github.se.oncompanion.ui.common.rememberAppDateFormatter
import com.github.se.oncompanion.ui.theme.Spacing

/**
 * The summary as the patient hands the phone to their doctor (design: M3, "Symptoms · Summary ·
 * Show to my doctor"): larger, read-only, and closed with ✕ rather than a back arrow, since someone
 * else holds the phone. It shows who logged the entries, the chart, a table of the symptoms and the
 * entries by day, for the period chosen on the summary. On a phone held sideways (design: M3,
 * "Symptoms · Summary · Show to my doctor · Landscape") the chart sits beside the heading and the
 * table.
 *
 * @param onClose goes back to the summary, with the same period
 */
@Composable
internal fun SummaryDoctorView(
    state: SymptomSummaryUiState.Shown,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
  Scaffold(
      modifier = modifier.testTag(C.Tag.symptom_summary_doctor),
      topBar = {
        LakeTopAppBar(
            title = stringResource(R.string.symptom_summary_doctor_title),
            navigationIcon = { CloseButton(onClose) },
        )
      },
  ) { innerPadding ->
    val summary = state.summary
    val sideways = isCompactHeight()
    val timeColumnWidth = rememberSummaryTimeColumnWidth(state.days)
    LazyColumn(
        modifier =
            Modifier.fillMaxSize().padding(innerPadding).testTag(C.Tag.symptom_summary_doctor_list),
        // No spacing between items: the rows of a day touch, to form its card. Each other item
        // spaces itself
        contentPadding = PaddingValues(Spacing.lg),
    ) {
      when {
        summary.entries.isEmpty() ->
            item(key = "heading") {
              Column(verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
                DoctorHeading(state)
                Text(
                    text = stringResource(R.string.symptom_summary_empty_title),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.testTag(C.Tag.symptom_summary_doctor_empty),
                )
              }
            }
        sideways ->
            item(key = "overview") {
              Row(horizontalArrangement = Arrangement.spacedBy(Spacing.lg)) {
                DoctorChart(state, Modifier.weight(1f))
                Column(
                    Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(Spacing.lg),
                ) {
                  DoctorHeading(state)
                  SymptomTable(summary.symptoms)
                }
              }
            }
        else -> {
          item(key = "heading") { DoctorHeading(state) }
          item(key = "chart") { DoctorChart(state, Modifier.padding(top = Spacing.lg)) }
          item(key = "table") { SymptomTable(summary.symptoms, Modifier.padding(top = Spacing.lg)) }
        }
      }
      if (summary.entries.isNotEmpty()) {
        item(key = "entries") {
          Text(
              text = stringResource(R.string.symptom_summary_doctor_entries_title),
              style = MaterialTheme.typography.titleMedium,
              modifier = Modifier.padding(top = Spacing.xl).semantics { heading() },
          )
        }
        state.days.forEach { day ->
          item(key = "day-${day.date}") { SummaryDayHeader(day.date, state.today) }
          itemsIndexed(day.entries, key = { _, it -> it.entry.id }) { index, entry ->
            SummaryEntryRow(
                entry,
                isFirst = index == 0,
                isLast = index == day.entries.lastIndex,
                timeColumnWidth = timeColumnWidth,
            )
          }
        }
      }
    }
  }
}

/** The top bar's ✕: the doctor hands the phone back, so it closes the view. */
@Composable
private fun CloseButton(onClose: () -> Unit) {
  IconButton(onClick = onClose, modifier = Modifier.testTag(C.Tag.symptom_summary_doctor_close)) {
    Icon(
        painter = painterResource(R.drawable.ic_close),
        contentDescription = stringResource(R.string.symptom_summary_doctor_close),
    )
  }
}

/**
 * "Symptoms since 12 Oct", then who logged the entries and the period: "Logged by Alex and Marc ·
 * 12 Oct – 7 Nov", or the period alone when nobody logged anything.
 */
@Composable
private fun DoctorHeading(state: SymptomSummaryUiState.Shown) {
  val range = state.summary.range
  val days = daysBetween(range.firstDay, range.lastDay)
  Column(
      modifier = Modifier.testTag(C.Tag.symptom_summary_doctor_heading),
      verticalArrangement = Arrangement.spacedBy(Spacing.xs),
  ) {
    Text(
        text =
            stringResource(
                R.string.symptom_summary_doctor_heading,
                rememberAppDateFormatter("d MMM").format(range.firstDay),
            ),
        style = MaterialTheme.typography.headlineMedium,
        modifier = Modifier.semantics { heading() },
    )
    Text(
        text =
            if (state.loggedBy.isEmpty()) days
            else
                stringResource(
                    R.string.symptom_summary_doctor_logged_by,
                    namesInWords(state.loggedBy),
                    days,
                ),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

/** "Alex", "Alex and Marc", or "Alex, Marc and Sophie". */
@Composable
private fun namesInWords(names: List<String>): String = namesInWords(names, LocalResources.current)

/** "Alex", "Alex and Marc", or "Alex, Marc and Sophie", read from [resources]. */
internal fun namesInWords(names: List<String>, resources: Resources): String {
  if (names.size == 1) return names.single()
  val separator = resources.getString(R.string.symptom_summary_doctor_names_separator)
  return resources.getString(
      R.string.symptom_summary_doctor_names_and,
      names.dropLast(1).joinToString(separator),
      names.last(),
  )
}

/** The summary's chart, saying the strengths are the patient's. */
@Composable
private fun DoctorChart(state: SymptomSummaryUiState.Shown, modifier: Modifier = Modifier) {
  SummaryChart(
      days = state.summary.days,
      today = state.today,
      modifier = modifier,
      hint = R.string.symptom_summary_doctor_chart_hint,
  )
}

/**
 * Each of [symptoms] as a row of one white card, under the names of its columns: the symptom, how
 * many entries name it, and its highest and latest strength in words. When a word wouldn't fit its
 * column (large text, a narrow phone, a long name), it shows the summary's own list of symptoms
 * instead, which gives each symptom the whole width rather than cut a word in two.
 */
@Composable
private fun SymptomTable(symptoms: List<SummarySymptom>, modifier: Modifier = Modifier) {
  val header = tableHeader(LocalResources.current)
  val rows = symptoms.map { tableRow(it) }
  BoxWithConstraints(modifier.fillMaxWidth().testTag(C.Tag.symptom_summary_doctor_table)) {
    if (!fitsColumns(listOf(header) + rows.map { it.cells }, maxWidth)) {
      SummarySymptoms(symptoms)
      return@BoxWithConstraints
    }
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
      Column(Modifier.padding(vertical = Spacing.sm)) {
        // The header is for the eyes: each row says its columns' names to screen readers
        TableRow(header, isHeader = true, Modifier.semantics { hideFromAccessibility() })
        rows.forEach { row ->
          HorizontalDivider(
              modifier = Modifier.padding(horizontal = Spacing.lg),
              color = MaterialTheme.colorScheme.outlineVariant,
          )
          TableRow(
              row.cells,
              isHeader = false,
              // One item, read as the sentence rather than its cells
              Modifier.semantics(mergeDescendants = true) { contentDescription = row.description },
          )
        }
      }
    }
  }
}

/**
 * A symptom as a row of the table.
 *
 * @property cells what its columns show
 * @property description what screen readers say for the whole row, with the columns' names
 */
private data class SymptomTableRow(val cells: List<String>, val description: String)

/** The names of the table's columns, read from [resources]: symptom, times, highest, latest. */
internal fun tableHeader(resources: Resources): List<String> =
    listOf(
            R.string.symptom_summary_doctor_symptom,
            R.string.symptom_summary_doctor_times,
            R.string.symptom_summary_doctor_highest,
            R.string.symptom_summary_doctor_latest,
        )
        .map { resources.getString(it) }

/**
 * What the table shows for this symptom, read from [resources]: its name, its count, then its
 * highest and latest strength in words, or "–" without one.
 */
internal fun SummarySymptom.tableCells(resources: Resources): List<String> {
  val words =
      strengths
          ?.let { listOf(it.highest, it.latest) }
          ?.map { resources.getString(Severity.of(it).label) }
  return listOf(symptomName(type, otherName, resources), count.toString()) +
      (words ?: List(2) { resources.getString(R.string.symptom_summary_doctor_no_strength) })
}

/** [symptom]'s row: its cells, and the sentence screen readers say for them. */
@Composable
private fun tableRow(symptom: SummarySymptom): SymptomTableRow {
  val name = symptomName(symptom.type, symptom.otherName)
  val count =
      pluralStringResource(
          R.plurals.symptom_summary_symptom_count_description,
          symptom.count,
          symptom.count,
      )
  val cells = symptom.tableCells(LocalResources.current)
  return SymptomTableRow(
      cells = cells,
      description =
          if (symptom.strengths == null)
              stringResource(R.string.symptom_summary_doctor_row_no_strength, name, count)
          else stringResource(R.string.symptom_summary_doctor_row, name, count, cells[2], cells[3]),
  )
}

/**
 * Whether every word of [rows] (the header first) fits its column in a table [width] wide, in the
 * style each cell is drawn in: a longer word would be cut in two.
 */
@Composable
private fun fitsColumns(rows: List<List<String>>, width: Dp): Boolean {
  val measurer = rememberTextMeasurer()
  val styles = COLUMN_WEIGHTS.indices.map { cellStyle(isHeader = false, it) }
  val headerStyle = cellStyle(isHeader = true, index = 0)
  val gaps = Spacing.lg * 2 + Spacing.xs * (COLUMN_WEIGHTS.size - 1)
  val columns = with(LocalDensity.current) { (width - gaps).toPx() }
  return rows.withIndex().all { (rowIndex, cells) ->
    cells.withIndex().all { (index, text) ->
      val room = columns * COLUMN_WEIGHTS[index] / COLUMN_WEIGHTS.sum()
      val style = if (rowIndex == 0) headerStyle else styles[index]
      text.split(" ").all { word -> measurer.measure(word, style).size.width <= room }
    }
  }
}

/** The style of the cell in column [index]: the header's labels, or a row's text. */
@Composable
private fun cellStyle(isHeader: Boolean, index: Int): TextStyle {
  val typography = MaterialTheme.typography
  return when {
    isHeader -> typography.labelLarge
    index < 2 -> typography.titleMedium
    else -> typography.bodyLarge
  }
}

/** A row of the table: the symptom, the count in teal, then the two strengths. */
@Composable
private fun TableRow(cells: List<String>, isHeader: Boolean, modifier: Modifier = Modifier) {
  Row(
      modifier =
          modifier
              .fillMaxWidth()
              .padding(
                  horizontal = Spacing.lg,
                  vertical = if (isHeader) Spacing.sm else Spacing.md,
              ),
      horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    cells.forEachIndexed { index, text ->
      Text(
          text = text,
          style = cellStyle(isHeader, index),
          color =
              if (!isHeader && index == 1) MaterialTheme.colorScheme.primary else Color.Unspecified,
          modifier = Modifier.weight(COLUMN_WEIGHTS[index]),
      )
    }
  }
}

// The share of the width each column takes: the symptom's name, the count, then the two strengths.
// The count's column stays wide enough for its header ("Times") on one line on a phone held upright
private val COLUMN_WEIGHTS = listOf(1.2f, 0.75f, 1f, 1f)
