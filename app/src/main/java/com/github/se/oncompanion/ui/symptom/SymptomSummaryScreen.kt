// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.symptom.SummaryRange
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.LakeMessageState
import com.github.se.oncompanion.ui.common.LakeTopAppBar
import com.github.se.oncompanion.ui.common.MessageArea
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import com.github.se.oncompanion.ui.theme.Spacing
import java.time.LocalDate

/**
 * The symptoms summary the patient shows their doctor (design: M3, "Symptoms · Summary · Filled"):
 * what they logged over a period, by default since their last appointment. It is read-only.
 */
@Composable
fun SymptomSummaryScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SymptomSummaryViewModel = viewModel { SymptomSummaryViewModel() },
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  SymptomSummaryContent(
      uiState = uiState,
      onBack = onBack,
      onRetry = viewModel::load,
      modifier = modifier,
  )
}

/**
 * Stateless content of the summary, so each state can be tested without a ViewModel.
 *
 * @param onRetry reloads the summary after an error
 */
@Composable
fun SymptomSummaryContent(
    uiState: SymptomSummaryUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
  Scaffold(
      modifier = modifier.testTag(C.Tag.symptom_summary_screen),
      topBar = {
        LakeTopAppBar(
            title = stringResource(R.string.symptom_summary_title),
            navigationIcon = { BackButton(onBack) },
        )
      },
  ) { innerPadding ->
    Box(Modifier.fillMaxSize().padding(innerPadding)) {
      when (uiState) {
        SymptomSummaryUiState.Loading ->
            CircularProgressIndicator(
                Modifier.align(Alignment.Center).testTag(C.Tag.symptom_summary_loading)
            )
        SymptomSummaryUiState.Error ->
            MessageArea(Modifier.testTag(C.Tag.symptom_summary_error)) {
              LakeMessageState(
                  title = stringResource(R.string.symptom_summary_error_title),
                  message = stringResource(R.string.symptom_error_hint),
                  actionLabel = stringResource(R.string.symptom_retry),
                  onAction = onRetry,
                  actionTestTag = C.Tag.symptom_summary_retry,
              )
            }
        is SymptomSummaryUiState.Shown -> SummaryList(uiState)
      }
    }
  }
}

/**
 * The summary, top to bottom: the appointment it is for, the period, then what was logged in it (or
 * that nothing was). Each entry is its own lazy item, so a long period loads only what is on
 * screen.
 */
@Composable
private fun SummaryList(state: SymptomSummaryUiState.Shown) {
  val summary = state.summary
  LazyColumn(
      modifier = Modifier.fillMaxSize().testTag(C.Tag.symptom_summary_list),
      // No spacing between items: the rows of a day touch, to form its card. Each other item
      // spaces itself
      contentPadding = PaddingValues(Spacing.lg),
  ) {
    state.appointment?.let { item(key = "appointment") { AppointmentHeader(it, state.today) } }
    item(key = "period") { PeriodLine(summary.range) }
    if (summary.entries.isEmpty()) {
      item(key = "empty") { EmptyPeriod(summary.range) }
    } else {
      item(key = "headline") {
        Text(
            text =
                stringResource(
                    R.string.symptom_summary_headline,
                    pluralStringResource(
                        R.plurals.symptom_summary_entries,
                        summary.entries.size,
                        summary.entries.size,
                    ),
                    pluralStringResource(
                        R.plurals.symptom_summary_symptoms,
                        summary.symptoms.size,
                        summary.symptoms.size,
                    ),
                ),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = Spacing.md).testTag(C.Tag.symptom_summary_headline),
        )
      }
      item(key = "entries") {
        Text(
            text = stringResource(R.string.symptom_summary_entries_title),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = Spacing.lg).semantics { heading() },
        )
      }
      state.days.forEach { day ->
        item(key = "day-${day.date}") { SummaryDayHeader(day.date, state.today) }
        itemsIndexed(day.entries, key = { _, it -> it.entry.id }) { index, entry ->
          SummaryEntryRow(entry, isFirst = index == 0, isLast = index == day.entries.lastIndex)
        }
      }
    }
  }
}

/** The appointment the summary is for: "Oncology check-up", then "Today · 09:30 · HUG". */
@Composable
private fun AppointmentHeader(appointment: SummaryAppointment, today: LocalDate) {
  val day = dayLabel(appointment.at.toLocalDate(), today)
  val time = displayDateTimeFormats().time(appointment.at.toLocalTime())
  Column(Modifier.padding(bottom = Spacing.md).testTag(C.Tag.symptom_summary_appointment)) {
    Text(
        text = appointment.title,
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.semantics { heading() },
    )
    Text(
        text =
            appointment.location?.let {
              stringResource(R.string.symptom_summary_appointment_place, day, time, it)
            } ?: stringResource(R.string.symptom_add_date_time_value, day, time),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

/**
 * The period shown, "Period · since your last appointment" over "12 Oct – 7 Nov". It says so when
 * the period was cut to its last days.
 */
@Composable
private fun PeriodLine(range: SummaryRange) {
  Column(Modifier.testTag(C.Tag.symptom_summary_period)) {
    Text(
        text =
            stringResource(
                R.string.symptom_summary_period_label,
                stringResource(range.period.fieldName),
            ),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
        text = daysBetween(range.firstDay, range.lastDay),
        style = MaterialTheme.typography.titleMedium,
    )
    if (range.isLimited) {
      Text(
          text = stringResource(R.string.symptom_summary_period_limited),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

/** Nothing logged in the period (design: M3, "Symptoms · Summary · Nothing in this period"). */
@Composable
private fun EmptyPeriod(range: SummaryRange) {
  val days =
      if (range.firstDay == range.lastDay) {
        stringResource(
            R.string.symptom_summary_empty_on,
            daysBetween(range.firstDay, range.lastDay),
        )
      } else {
        daysBetween(range.firstDay, range.lastDay, R.string.symptom_summary_empty_from)
      }
  Column(
      modifier =
          Modifier.fillMaxWidth().padding(top = Spacing.lg).testTag(C.Tag.symptom_summary_empty),
      verticalArrangement = Arrangement.spacedBy(Spacing.sm),
  ) {
    Text(
        text = stringResource(R.string.symptom_summary_empty_title),
        style = MaterialTheme.typography.titleLarge,
    )
    Text(
        text = stringResource(R.string.symptom_summary_empty_message, days),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}
