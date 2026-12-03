// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.symptom.GenerateAppointmentSummary
import com.github.se.oncompanion.domain.symptom.SummaryPeriod
import com.github.se.oncompanion.domain.symptom.SummaryRange
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.ActionSheet
import com.github.se.oncompanion.ui.common.DayPickerDialog
import com.github.se.oncompanion.ui.common.PickerTestTags
import com.github.se.oncompanion.ui.theme.Spacing
import java.time.LocalDate

/**
 * The sheet to choose the summary's period (design: M3, "Symptoms · Summary · Choose period"): each
 * of the [choices] with its days, the [current] one marked, then "Choose dates…". Picking one
 * slides the sheet down, then calls [onChoose], or [onChooseDates] to pick the days.
 */
@Composable
internal fun SummaryPeriodSheet(
    current: SummaryRange,
    choices: List<SummaryRange>,
    onChoose: (SummaryPeriod) -> Unit,
    onChooseDates: () -> Unit,
    onDismiss: () -> Unit,
) {
  ActionSheet(onDismiss = onDismiss) { leaveThen ->
    // Scrolls on a phone held sideways, where the sheet is taller than the window. One group, so
    // screen readers count the choices ("1 of 4")
    Column(
        Modifier.verticalScroll(rememberScrollState())
            .selectableGroup()
            .padding(bottom = Spacing.lg)
            .testTag(C.Tag.symptom_summary_sheet)
    ) {
      Text(
          text = stringResource(R.string.symptom_summary_sheet_title),
          style = MaterialTheme.typography.titleLarge,
          modifier =
              Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.sm).semantics {
                heading()
              },
      )
      choices.forEach { choice ->
        ChoiceRow(
            title = stringResource(choice.period.choiceName),
            hint = choice.hint(),
            isSelected = choice.period == current.period,
            onClick = { leaveThen { onChoose(choice.period) } },
            tag = choice.period.tagName,
        )
      }
      val datesChosen = current.period is SummaryPeriod.Dates
      ChoiceRow(
          title = stringResource(R.string.symptom_summary_choice_dates),
          // The chosen days, once there are some
          hint =
              if (datesChosen) daysBetween(current.firstDay, current.lastDay)
              else stringResource(R.string.symptom_summary_choice_dates_hint),
          isSelected = datesChosen,
          onClick = { leaveThen(onChooseDates) },
          tag = DATES_TAG,
          isCalendar = true,
      )
    }
  }
}

/** The days of this choice, and since which appointment: "12 Oct – 7 Nov · Blood test". */
@Composable
private fun SummaryRange.hint(): String {
  val days = daysBetween(firstDay, lastDay)
  return previousAppointment?.let {
    stringResource(R.string.symptom_summary_choice_since_last_hint, days, it.title)
  } ?: days
}

/** What the sheet calls each period it offers. */
private val SummaryPeriod.choiceName: Int
  get() =
      when (this) {
        SummaryPeriod.SinceLastAppointment -> R.string.symptom_summary_choice_since_last
        SummaryPeriod.LastSevenDays -> R.string.symptom_summary_choice_last_7
        else -> R.string.symptom_summary_choice_last_30
      }

/** The name in test tags of each period the sheet offers; "Choose dates…" is [DATES_TAG]. */
private val SummaryPeriod.tagName: String
  get() =
      when (this) {
        SummaryPeriod.SinceLastAppointment -> "SinceLastAppointment"
        SummaryPeriod.LastSevenDays -> "LastSevenDays"
        else -> "LastThirtyDays"
      }

private const val DATES_TAG = "Dates"

/**
 * A choice of the sheet: a radio button (or the calendar of "Choose dates…"), its [title] and
 * [hint], on a highlight when [isSelected]. The whole row is the radio button for screen readers.
 */
@Composable
private fun ChoiceRow(
    title: String,
    hint: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    tag: String,
    isCalendar: Boolean = false,
) {
  Row(
      modifier =
          Modifier.fillMaxWidth()
              .heightIn(min = ROW_HEIGHT)
              // The selected choice on the dawn container, as a selected chip
              .then(
                  if (isSelected) Modifier.background(MaterialTheme.colorScheme.secondaryContainer)
                  else Modifier
              )
              .selectable(selected = isSelected, onClick = onClick, role = Role.RadioButton)
              .padding(horizontal = Spacing.lg, vertical = Spacing.sm)
              .testTag(C.Tag.symptomSummaryChoice(tag)),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(Spacing.md),
  ) {
    Box(Modifier.size(MARKER_SIZE), contentAlignment = Alignment.Center) {
      if (isCalendar) {
        // Decorative: the title says what the row does
        Icon(painterResource(R.drawable.ic_calendar_month), contentDescription = null)
      } else {
        // The row handles the tap and says whether it is selected
        RadioButton(selected = isSelected, onClick = null)
      }
    }
    Column(Modifier.weight(1f)) {
      Text(title, style = MaterialTheme.typography.bodyLarge)
      Text(
          hint,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

/**
 * "Choose dates…": a day picker for the start day, then one for the end day, up to [today]. The end
 * day is never before the start day, and the two cover at most
 * [GenerateAppointmentSummary.MAX_DAYS] days. Each starts on the [current] period's days.
 * [onChosen] gets the start then the end day; cancelling either calls [onDismiss].
 */
@Composable
internal fun SummaryDatesPicker(
    current: SummaryRange,
    today: LocalDate,
    onChosen: (LocalDate, LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
  // The start day once picked; kept across a rotation between the two pickers
  var start by rememberSaveable { mutableStateOf<LocalDate?>(null) }
  val tags =
      PickerTestTags(
          picker = C.Tag.symptom_summary_picker,
          confirm = C.Tag.symptom_summary_picker_confirm,
          cancel = C.Tag.symptom_summary_picker_cancel,
      )
  val cancel = stringResource(R.string.symptom_summary_pick_cancel)
  val picked = start
  if (picked == null) {
    DayPickerDialog(
        date = current.firstDay,
        onConfirm = { start = it },
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.symptom_summary_pick_next),
        cancelLabel = cancel,
        testTags = tags,
        latestDate = today,
        title = stringResource(R.string.symptom_summary_pick_start),
    )
  } else {
    val latest = minOf(today, picked.plusDays(GenerateAppointmentSummary.MAX_DAYS - 1))
    DayPickerDialog(
        date = current.lastDay.coerceIn(picked, latest),
        onConfirm = { onChosen(picked, it) },
        onDismiss = onDismiss,
        confirmLabel = stringResource(R.string.symptom_summary_pick_done),
        cancelLabel = cancel,
        testTags = tags,
        earliestDate = picked,
        latestDate = latest,
        title = stringResource(R.string.symptom_summary_pick_end),
    )
  }
}

// A row of the sheet, and the room for its radio button or calendar
private val ROW_HEIGHT = 64.dp
private val MARKER_SIZE = 24.dp
