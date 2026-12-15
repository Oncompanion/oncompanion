// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.symptom.SummaryPeriod
import com.github.se.oncompanion.domain.symptom.SummaryRange
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.ClickableReadOnlyField
import com.github.se.oncompanion.ui.common.LakeButton
import com.github.se.oncompanion.ui.common.LakeButtonStyle
import com.github.se.oncompanion.ui.common.LakeMessageState
import com.github.se.oncompanion.ui.common.LakeTopAppBar
import com.github.se.oncompanion.ui.common.MessageArea
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import com.github.se.oncompanion.ui.common.isCompactHeight
import com.github.se.oncompanion.ui.symptom.pdf.SummaryShareScreen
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
  // "Share as PDF" is a mode of this screen too, so Back returns to the period shown
  var isSharing by rememberSaveable { mutableStateOf(false) }
  val shown = uiState as? SymptomSummaryUiState.Shown
  if (isSharing && shown != null) {
    SummaryShareScreen(shown, onBack = { isSharing = false }, modifier = modifier)
    return
  }
  SymptomSummaryContent(
      uiState = uiState,
      onBack = onBack,
      onRetry = viewModel::load,
      onChoose = viewModel::choose,
      onChooseDates = viewModel::chooseDates,
      onShare = { isSharing = true },
      modifier = modifier,
  )
}

/**
 * Stateless content of the summary, so each state can be tested without a ViewModel. It keeps only
 * whether the period sheet, the day pickers or the doctor's view ("Show to my doctor") are open,
 * across a rotation too.
 *
 * @param onRetry reloads the summary after an error
 * @param onChoose shows the summary over the period chosen in the sheet
 * @param onChooseDates shows it over the days picked with "Choose dates…"
 * @param onShare opens "Share as PDF", offered only when the period has entries
 */
@Composable
fun SymptomSummaryContent(
    uiState: SymptomSummaryUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onChoose: (SummaryPeriod) -> Unit,
    onChooseDates: (LocalDate, LocalDate) -> Unit,
    modifier: Modifier = Modifier,
    onShare: () -> Unit = {},
) {
  var isChoosing by rememberSaveable { mutableStateOf(false) }
  var isPickingDates by rememberSaveable { mutableStateOf(false) }
  // The doctor's view is a mode of this screen, so it shows the period chosen here
  var isShowingDoctor by rememberSaveable { mutableStateOf(false) }
  // A summary that fails or reloads closes it, rather than reopen it by itself once shown again
  val isShown = uiState is SymptomSummaryUiState.Shown
  LaunchedEffect(isShown) { if (!isShown) isShowingDoctor = false }
  // Here rather than in the list, so closing the doctor's view returns to where the patient was
  val listState = rememberLazyListState()
  val compact = isCompactHeight()
  if (isShowingDoctor && uiState is SymptomSummaryUiState.Shown) {
    // Back closes it like ✕, back to the summary rather than out of it
    BackHandler { isShowingDoctor = false }
    SummaryDoctorView(uiState, onClose = { isShowingDoctor = false }, modifier = modifier)
    return
  }
  Scaffold(
      modifier = modifier.testTag(C.Tag.symptom_summary_screen),
      topBar = {
        LakeTopAppBar(
            title = stringResource(R.string.symptom_summary_title),
            navigationIcon = { BackButton(onBack) },
            actions = {
              // An empty period has nothing to share
              if (uiState is SymptomSummaryUiState.Shown && uiState.summary.entries.isNotEmpty()) {
                IconButton(
                    onClick = onShare,
                    modifier = Modifier.testTag(C.Tag.symptom_summary_share),
                ) {
                  Icon(
                      Icons.Filled.Share,
                      contentDescription = stringResource(R.string.symptom_share_title),
                  )
                }
              }
            },
        )
      },
      bottomBar = {
        // On a short window (a phone held sideways) the button scrolls with the summary instead,
        // so it doesn't take the room the chart needs
        if (uiState is SymptomSummaryUiState.Shown && !compact) {
          ShowDoctorButton(
              onClick = { isShowingDoctor = true },
              modifier = Modifier.navigationBarsPadding().padding(Spacing.lg),
          )
        }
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
        is SymptomSummaryUiState.Shown ->
            SummaryList(
                uiState,
                listState = listState,
                onChangePeriod = { isChoosing = true },
                onShowDoctor = { isShowingDoctor = true }.takeIf { compact },
            )
      }
    }
  }
  if (uiState is SymptomSummaryUiState.Shown) {
    val range = uiState.summary.range
    if (isChoosing) {
      SummaryPeriodSheet(
          current = range,
          choices = uiState.summary.choices,
          onChoose = {
            isChoosing = false
            onChoose(it)
          },
          onChooseDates = {
            isChoosing = false
            isPickingDates = true
          },
          onDismiss = { isChoosing = false },
      )
    }
    if (isPickingDates) {
      SummaryDatesPicker(
          current = range,
          today = uiState.today,
          onChosen = { start, end ->
            isPickingDates = false
            onChooseDates(start, end)
          },
          onDismiss = { isPickingDates = false },
      )
    }
  }
}

/**
 * The summary, top to bottom: the appointment it is for, the period, then what was logged in it (or
 * that nothing was). Each entry is its own lazy item, so a long period loads only what is on
 * screen.
 */
@Composable
private fun SummaryList(
    state: SymptomSummaryUiState.Shown,
    listState: LazyListState,
    onChangePeriod: () -> Unit,
    onShowDoctor: (() -> Unit)?,
) {
  val summary = state.summary
  val timeColumnWidth = rememberSummaryTimeColumnWidth(state.days)
  LazyColumn(
      state = listState,
      modifier = Modifier.fillMaxSize().testTag(C.Tag.symptom_summary_list),
      // No spacing between items: the rows of a day touch, to form its card. Each other item
      // spaces itself
      contentPadding = PaddingValues(Spacing.lg),
  ) {
    state.appointment?.let { item(key = "appointment") { AppointmentHeader(it, state.today) } }
    item(key = "period") { PeriodField(summary.range, onChangePeriod) }
    if (summary.entries.isEmpty()) {
      item(key = "empty") { EmptyPeriod(summary.range, onChangePeriod) }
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
      item(key = "chart") {
        SummaryChart(summary.days, state.today, Modifier.padding(top = Spacing.md))
      }
      item(key = "symptoms") {
        SummarySymptoms(summary.symptoms, Modifier.padding(top = Spacing.md))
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
          SummaryEntryRow(
              entry,
              isFirst = index == 0,
              isLast = index == day.entries.lastIndex,
              timeColumnWidth = timeColumnWidth,
          )
        }
      }
    }
    onShowDoctor?.let {
      item(key = "show-doctor") { ShowDoctorButton(it, Modifier.padding(top = Spacing.xl)) }
    }
  }
}

/** "Show to my doctor": opens the larger view the patient hands over. */
@Composable
private fun ShowDoctorButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
  LakeButton(
      text = stringResource(R.string.symptom_summary_show_doctor),
      onClick = onClick,
      modifier = modifier.fillMaxWidth().testTag(C.Tag.symptom_summary_show_doctor),
  )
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
 * The period shown, "Period · since your last appointment" over "12 Oct – 7 Nov": tapping it opens
 * the period sheet. It says so when the period was cut to its last days.
 */
@Composable
private fun PeriodField(range: SummaryRange, onClick: () -> Unit) {
  ClickableReadOnlyField(
      value = daysBetween(range.firstDay, range.lastDay),
      label =
          stringResource(
              R.string.symptom_summary_period_label,
              stringResource(range.period.fieldName),
          ),
      onClick = onClick,
      onClickLabel = stringResource(R.string.symptom_summary_period_click_label),
      trailingIcon = {
        // A chevron pointing down: the field opens a sheet below. Decorative, as the field is a
        // button for screen readers
        Icon(
            painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            modifier = Modifier.rotate(DOWN),
        )
      },
      supportingText =
          if (range.isLimited) {
            { Text(stringResource(R.string.symptom_summary_period_limited)) }
          } else null,
      modifier = Modifier.testTag(C.Tag.symptom_summary_period),
  )
}

/**
 * Nothing logged in the period (design: M3, "Symptoms · Summary · Nothing in this period"): which
 * days, and a button to choose another period.
 */
@Composable
private fun EmptyPeriod(range: SummaryRange, onChangePeriod: () -> Unit) {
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
    LakeButton(
        text = stringResource(R.string.symptom_summary_change_period),
        onClick = onChangePeriod,
        style = LakeButtonStyle.Outlined,
        modifier =
            Modifier.fillMaxWidth()
                .padding(top = Spacing.lg)
                .testTag(C.Tag.symptom_summary_change_period),
    )
  }
}

// The period field's chevron, turned to point down
private const val DOWN = 90f
