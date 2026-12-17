// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.github.se.oncompanion.R
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.ClickableReadOnlyField
import com.github.se.oncompanion.ui.common.DayPickerDialog
import com.github.se.oncompanion.ui.common.LakeTextField
import com.github.se.oncompanion.ui.common.PickerTestTags
import com.github.se.oncompanion.ui.common.TimePickerDialog
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Which picker of the "When" field is open. */
internal enum class WhenPicker {
  NONE,
  DATE,
  TIME,
}

/**
 * The day and time, "Today" and the current time until the user changes them. Tapping it picks a
 * day, then a time. Its hint names the patient [caregiverOf] when a caregiver logs for them.
 */
@Composable
internal fun WhenField(
    uiState: AddSymptomUiState,
    onDateChange: (LocalDate) -> Unit,
    onTimeChange: (LocalTime) -> Unit,
    caregiverOf: String? = null,
) {
  var picker by rememberSaveable { mutableStateOf(WhenPicker.NONE) }
  val today = uiState.now.toLocalDate()
  val date = uiState.date ?: uiState.startedAt.toLocalDate()
  val time = uiState.time ?: uiState.startedAt.toLocalTime()

  ClickableReadOnlyField(
      value =
          stringResource(
              R.string.symptom_add_date_time_value,
              dayLabel(date, today),
              displayDateTimeFormats().time(time),
          ),
      label = stringResource(R.string.symptom_add_date_time),
      onClick = { picker = WhenPicker.DATE },
      onClickLabel = stringResource(R.string.symptom_add_change_date_time),
      trailingIcon = { Icon(painterResource(R.drawable.ic_schedule), contentDescription = null) },
      // The error if the time is later than now, else the hint while the time is still "now"
      supportingText =
          when {
            uiState.isInFuture -> {
              { Text(stringResource(R.string.symptom_add_in_future)) }
            }
            uiState.isNow -> {
              {
                Text(
                    textFor(
                        caregiverOf,
                        R.string.symptom_add_date_time_hint,
                        R.string.symptom_add_date_time_hint_for,
                    )
                )
              }
            }
            else -> null
          },
      isError = uiState.isInFuture,
      modifier = Modifier.testTag(C.Tag.symptom_add_when),
  )
  WhenPickers(picker, { picker = it }, uiState, onDateChange, onTimeChange)
}

/**
 * The pickers behind a "When" field, shared by the form and the check-in sheet: the day first, then
 * the time; cancelling the time keeps the confirmed day.
 *
 * @param picker the picker open, if any
 * @param onPickerChange opens the next picker, or closes them with [WhenPicker.NONE]
 */
@Composable
internal fun WhenPickers(
    picker: WhenPicker,
    onPickerChange: (WhenPicker) -> Unit,
    uiState: AddSymptomUiState,
    onDateChange: (LocalDate) -> Unit,
    onTimeChange: (LocalTime) -> Unit,
) {
  val today = uiState.now.toLocalDate()
  when (picker) {
    WhenPicker.DATE ->
        DayPickerDialog(
            date = uiState.date ?: uiState.startedAt.toLocalDate(),
            onConfirm = {
              onDateChange(it)
              onPickerChange(WhenPicker.TIME)
            },
            onDismiss = { onPickerChange(WhenPicker.NONE) },
            confirmLabel = stringResource(R.string.symptom_add_picker_confirm),
            cancelLabel = stringResource(R.string.symptom_add_picker_cancel),
            testTags =
                PickerTestTags(
                    picker = C.Tag.symptom_add_date_picker,
                    confirm = C.Tag.symptom_add_picker_confirm,
                    cancel = C.Tag.symptom_add_picker_cancel,
                ),
            // A symptom can't be logged in advance
            latestDate = today,
        )
    WhenPicker.TIME ->
        TimePickerDialog(
            time = uiState.time ?: uiState.startedAt.toLocalTime(),
            onConfirm = {
              onTimeChange(it)
              onPickerChange(WhenPicker.NONE)
            },
            onDismiss = { onPickerChange(WhenPicker.NONE) },
            confirmLabel = stringResource(R.string.symptom_add_picker_confirm),
            cancelLabel = stringResource(R.string.symptom_add_picker_cancel),
            testTags =
                PickerTestTags(
                    picker = C.Tag.symptom_add_time_picker,
                    confirm = C.Tag.symptom_add_picker_confirm,
                    cancel = C.Tag.symptom_add_picker_cancel,
                ),
        )
    WhenPicker.NONE -> {
      // No picker is open: nothing to show
    }
  }
}

/**
 * Keeps "now" current while the form or the check-in sheet is on screen, for the day labels and the
 * check that the chosen time isn't later: refreshes when it comes back, then each time a new minute
 * starts. Stops while it's hidden. The time the symptom is logged at doesn't move.
 */
@Composable
internal fun KeepNowCurrent(viewModel: AddSymptomViewModel) {
  val scope = rememberCoroutineScope()
  LifecycleResumeEffect(viewModel) {
    val ticker = scope.launch {
      while (true) {
        delay(viewModel.refreshNow().toMillis())
      }
    }
    onPauseOrDispose { ticker.cancel() }
  }
}

/**
 * "Which symptom?", the name of the "Other" symptom, required to save it (design: M3, "Check-in ·
 * Other, not named yet"). A name of the list says to pick that symptom instead.
 */
@Composable
internal fun OtherNameField(uiState: AddSymptomUiState, onOtherNameChange: (String) -> Unit) {
  val listedAs = uiState.otherNameListedAs
  LakeTextField(
      value = uiState.otherName,
      onValueChange = onOtherNameChange,
      placeholder = { Text(stringResource(R.string.symptom_add_other_name_placeholder)) },
      supportingText =
          listedAs?.let {
            {
              Text(stringResource(R.string.symptom_add_other_name_listed, stringResource(it.label)))
            }
          },
      isError = listedAs != null,
      singleLine = true,
      keyboardOptions =
          KeyboardOptions(
              capitalization = KeyboardCapitalization.Sentences,
              imeAction = ImeAction.Done,
          ),
      modifier = Modifier.fillMaxWidth().testTag(C.Tag.symptom_add_other_name),
  )
}

/**
 * The line under a question, in the helper text style, e.g. "Pick all that apply" under the
 * symptoms, so the user knows before picking that they can pick several.
 */
@Composable
internal fun FormHint(text: String) {
  Text(
      text = text,
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
}

/**
 * Has TalkBack read these [count] items as one list ("List, 9 items") when it reaches them, so the
 * symptoms, each a checkbox, are heard as one group to pick from.
 */
internal fun Modifier.readAsList(count: Int): Modifier = semantics {
  collectionInfo = CollectionInfo(rowCount = count, columnCount = 1)
}

/** Free text. */
@Composable
internal fun NotesField(uiState: AddSymptomUiState, onNotesChange: (String) -> Unit) {
  LakeTextField(
      value = uiState.notes,
      onValueChange = onNotesChange,
      label = { Text(stringResource(R.string.symptom_add_notes)) },
      maxLines = 6,
      modifier = Modifier.fillMaxWidth().testTag(C.Tag.symptom_add_notes),
  )
}

/** The message shown for each saving error. */
internal fun AddSymptomError.messageRes(): Int =
    when (this) {
      AddSymptomError.NOT_SIGNED_IN -> R.string.symptom_add_error_not_signed_in
      AddSymptomError.SAVE_FAILED -> R.string.symptom_add_error_save_failed
    }

/**
 * The message of a saving error, naming the patient [caregiverOf] when a caregiver logs for them.
 */
@Composable
internal fun AddSymptomError.message(caregiverOf: String?): String =
    textFor(
        caregiverOf,
        messageRes(),
        when (this) {
          AddSymptomError.NOT_SIGNED_IN -> R.string.symptom_add_error_not_signed_in_for
          AddSymptomError.SAVE_FAILED -> R.string.symptom_add_error_save_failed_for
        },
    )

/**
 * A text of the symptom screens for whoever reads it: [own] in the user's own journal, or
 * [forPatient] with the first name of the patient [caregiverOf] when a caregiver writes for them
 * ("What is Alex feeling?" rather than "What are you feeling?").
 */
@Composable
internal fun textFor(
    caregiverOf: String?,
    @StringRes own: Int,
    @StringRes forPatient: Int,
): String = caregiverOf?.let { stringResource(forPatient, it) } ?: stringResource(own)
