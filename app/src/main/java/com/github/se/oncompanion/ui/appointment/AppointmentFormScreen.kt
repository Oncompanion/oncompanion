// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.appointment

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.appointment.Appointment
import com.github.se.oncompanion.model.appointment.AppointmentReminder
import com.github.se.oncompanion.model.appointment.AppointmentType
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.*
import com.github.se.oncompanion.ui.common.SavePhase
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

/**
 * Collects the appointment draft and forwards confirmed input to its ViewModel.
 *
 * @param caregiverOf the first name of the patient a caregiver adds or edits the appointment for,
 *   `null` for the user's own
 */
@Composable
fun AppointmentFormScreen(
    viewModel: AppointmentFormViewModel,
    onBack: () -> Unit,
    onSaved: (Instant) -> Unit,
    modifier: Modifier = Modifier,
    onSignedOut: () -> Unit = {},
    caregiverOf: String? = null,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val currentOnSaved by rememberUpdatedState(onSaved)
  val currentOnSignedOut by rememberUpdatedState(onSignedOut)
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  // A backgrounded form retains its completion until its own destination is resumed.
  LaunchedEffect(viewModel, lifecycle) {
    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
      viewModel.uiState.collect { saved ->
        // Authentication loss leaves private navigation only when this form is foregrounded.
        if (saved.load == AppointmentFormLoad.NOT_SIGNED_IN) currentOnSignedOut()
        else saved.savedAt?.let { if (viewModel.onCompletionHandled()) currentOnSaved(it) }
      }
    }
  }
  AppointmentFormContent(
      state,
      viewModel::onTitleChange,
      viewModel::onDateChange,
      viewModel::onTimeChange,
      viewModel::onLocationChange,
      viewModel::onTypeChange,
      viewModel::onNotesChange,
      viewModel::onOffsetChange,
      viewModel::save,
      viewModel::clearError,
      onBack,
      modifier,
      onRetry = viewModel::load,
      caregiverOf = caregiverOf,
      onReminderChange = viewModel::onReminderChange,
  )
}

/**
 * Stateless add/edit form with optional manual location until hospital search is released.
 *
 * @param caregiverOf the patient's first name when a caregiver adds or edits for them: the title
 *   says whose planning it is
 */
@Composable
fun AppointmentFormContent(
    state: AppointmentFormUiState,
    onTitleChange: (String) -> Unit,
    onDateChange: (LocalDate) -> Unit,
    onTimeChange: (LocalTime) -> Unit,
    onLocationChange: (String) -> Unit,
    onTypeChange: (AppointmentType) -> Unit,
    onNotesChange: (String) -> Unit,
    onOffsetChange: (ZoneOffset) -> Unit,
    onSave: () -> Unit,
    onErrorShown: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    caregiverOf: String? = null,
    onReminderChange: (AppointmentReminder) -> Unit = {},
) {
  var dateOpen by remember { mutableStateOf(false) }
  var timeOpen by remember { mutableStateOf(false) }
  val formats = displayDateTimeFormats()
  LaunchedEffect(state.editable) {
    if (!state.editable) {
      dateOpen = false
      timeOpen = false
    }
  }
  val snackbar = remember { SnackbarHostState() }
  val message =
      state.error?.let {
        stringResource(
            if (it == AppointmentFormError.NOT_SIGNED_IN) R.string.appointment_signed_out
            else R.string.appointment_save_failed
        )
      }
  LaunchedEffect(message) {
    if (message != null) {
      snackbar.showSnackbar(message)
      onErrorShown()
    }
  }
  val compact = isCompactHeight()
  val addingUnavailable = state.isAddingForPatient && state.load == AppointmentFormLoad.UNAVAILABLE
  val topBar: @Composable () -> Unit = { AppointmentFormTopBar(state, caregiverOf, onBack) }
  // Short windows let the header scroll too, leaving room for the focused field.
  Scaffold(
      modifier = modifier.imePadding().testTag(C.Tag.appointment_screen),
      snackbarHost = { LakeSnackbarHost(snackbar) },
      topBar = { if (!compact || addingUnavailable) topBar() },
  ) { padding ->
    if (state.load != AppointmentFormLoad.READY) {
      AppointmentFormFeedback(state, onRetry, Modifier.padding(padding)) { if (compact) topBar() }
      return@Scaffold
    }
    Column(
        Modifier.fillMaxSize()
            .padding(padding)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if (compact) topBar()
      AppointmentTitleField(state, onTitleChange)
      AppointmentDateTimeFields(
          state,
          { if (state.editable) dateOpen = true },
          { if (state.editable) timeOpen = true },
          onOffsetChange,
      )
      AppointmentReminderField(state.reminder, state.editable, onReminderChange)
      AppointmentLocationField(state, onLocationChange)
      AppointmentTypeChoices(state, onTypeChange)
      AppointmentNotesField(state, onNotesChange)
      SaveButton(
          stringResource(
              if (state.isEditing) R.string.appointment_save_changes else R.string.appointment_save
          ),
          state.canSave,
          state.save == SavePhase.SAVING,
          onSave,
          C.Tag.appointment_save,
          C.Tag.appointment_saving,
      )
    }
  }
  if (dateOpen)
      DayPickerDialog(
          state.date,
          {
            onDateChange(it)
            dateOpen = false
          },
          { dateOpen = false },
          stringResource(R.string.appointment_confirm),
          stringResource(R.string.appointment_cancel),
          PickerTestTags(
              C.Tag.appointment_picker,
              C.Tag.appointment_confirm,
              C.Tag.appointment_cancel,
          ),
      )
  if (timeOpen) {
    AppointmentTimeDialog(state.time, formats.is24Hour, onTimeChange) { timeOpen = false }
  }
}

// Private sections keep the shared form readable without taking ownership of its draft.

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppointmentFormTopBar(
    state: AppointmentFormUiState,
    caregiverOf: String?,
    onBack: () -> Unit,
) {
  TopAppBar(
      title = {
        Text(
            when {
              // A caregiver edits the patient's appointment
              state.isEditing && caregiverOf != null ->
                  stringResource(R.string.appointment_edit_for, caregiverOf)
              state.isEditing -> stringResource(R.string.appointment_edit)
              caregiverOf != null -> stringResource(R.string.appointment_add_for, caregiverOf)
              else -> stringResource(R.string.appointment_add)
            }
        )
      },
      navigationIcon = {
        IconButton(onBack, Modifier.testTag(C.Tag.appointment_back)) {
          Icon(
              painterResource(R.drawable.ic_arrow_back),
              stringResource(R.string.appointment_back),
          )
        }
      },
  )
}

/** Replacement feedback keeps permission loss distinct from a read failure. */
@Composable
private fun AppointmentFormFeedback(
    state: AppointmentFormUiState,
    onRetry: (() -> Unit)?,
    modifier: Modifier,
    topBar: @Composable () -> Unit,
) {
  if (state.isAddingForPatient && state.load == AppointmentFormLoad.UNAVAILABLE) {
    MessageArea(modifier.testTag(C.Tag.appointment_form_feedback)) {
      LakeMessageState(
          title = stringResource(R.string.caregiver_add_unavailable_title),
          message =
              stringResource(R.string.appointment_add_unavailable_hint) +
                  if (state.discardedDraft)
                      "\n" + stringResource(R.string.caregiver_add_discarded_draft)
                  else "",
      )
    }
    return
  }
  Column(
      modifier
          .verticalScroll(rememberScrollState())
          .padding(24.dp)
          .testTag(C.Tag.appointment_form_feedback)
  ) {
    topBar()
    if (state.load == AppointmentFormLoad.LOADING)
        CircularProgressIndicator(Modifier.testTag(C.Tag.appointment_form_loading))
    else {
      Text(
          stringResource(
              when (state.load) {
                AppointmentFormLoad.NOT_SIGNED_IN -> R.string.appointment_edit_signed_out
                AppointmentFormLoad.FAILED ->
                    if (state.isAddingForPatient) R.string.caregiver_add_error_title
                    else R.string.appointment_detail_failed
                else -> R.string.appointment_unavailable
              }
          )
      )
      if (state.load == AppointmentFormLoad.FAILED)
          onRetry?.let { retry ->
            LakeButton(
                text = stringResource(R.string.appointment_detail_retry),
                onClick = retry,
                style = LakeButtonStyle.Text,
                modifier = Modifier.testTag(C.Tag.appointment_form_retry),
            )
          }
    }
  }
}

@Composable
private fun AppointmentTitleField(
    state: AppointmentFormUiState,
    onTitleChange: (String) -> Unit,
) {
  LakeTextField(
      state.title,
      onTitleChange,
      enabled = state.editable,
      label = { Text(stringResource(R.string.appointment_title)) },
      singleLine = true,
      isError =
          (state.titleTouched && state.title.isBlank()) ||
              state.title.trim().length > Appointment.MAX_TITLE_LENGTH,
      supportingText = {
        Text(
            when {
              state.title.trim().length > Appointment.MAX_TITLE_LENGTH ->
                  pluralStringResource(
                      R.plurals.appointment_text_limit,
                      Appointment.MAX_TITLE_LENGTH,
                      Appointment.MAX_TITLE_LENGTH,
                  )
              state.titleTouched && state.title.isBlank() ->
                  stringResource(R.string.appointment_title_missing)
              else -> stringResource(R.string.appointment_required)
            }
        )
      },
      modifier = Modifier.fillMaxWidth().testTag(C.Tag.appointment_title),
  )
}

@Composable
private fun AppointmentDateTimeFields(
    state: AppointmentFormUiState,
    onDateClick: () -> Unit,
    onTimeClick: () -> Unit,
    onOffsetChange: (ZoneOffset) -> Unit,
) {
  val formats = displayDateTimeFormats()
  ClickableReadOnlyField(
      formats.date(state.date),
      stringResource(R.string.appointment_date),
      onDateClick,
      stringResource(R.string.appointment_pick_date),
      trailingIcon = {
        Icon(painterResource(R.drawable.ic_calendar_month), contentDescription = null)
      },
      modifier = Modifier.testTag(C.Tag.appointment_date),
  )
  ClickableReadOnlyField(
      state.time?.let { formats.time(it) }.orEmpty(),
      stringResource(R.string.appointment_time),
      onTimeClick,
      stringResource(R.string.appointment_pick_time),
      trailingIcon = { Icon(painterResource(R.drawable.ic_schedule), contentDescription = null) },
      supportingText = { Text(stringResource(R.string.appointment_required)) },
      modifier = Modifier.testTag(C.Tag.appointment_time),
  )
  if (state.time != null && state.offsets.isEmpty())
      Text(
          stringResource(R.string.appointment_missing_time),
          color = MaterialTheme.colorScheme.error,
      )
  if (state.offsets.size > 1) {
    Text(stringResource(R.string.appointment_repeated_time))
    state.offsets.forEach { offset ->
      LakeFilterChip(
          selected = state.chosenOffset == offset,
          enabled = state.editable,
          onClick = { onOffsetChange(offset) },
          label = stringResource(R.string.appointment_offset, offset.id),
          role = Role.RadioButton,
      )
    }
  }
}

@Composable
private fun AppointmentLocationField(
    state: AppointmentFormUiState,
    onLocationChange: (String) -> Unit,
) {
  // Temporary manual entry: hospital search is deferred until its service is configured.
  Column {
    LakeTextField(
        state.location,
        onLocationChange,
        enabled = state.editable,
        singleLine = true,
        label = { Text(stringResource(R.string.appointment_location)) },
        isError = state.location.trim().length > Appointment.MAX_LOCATION_LENGTH,
        modifier = Modifier.fillMaxWidth().testTag(C.Tag.appointment_location),
    )
    if (state.location.trim().length > Appointment.MAX_LOCATION_LENGTH)
        Text(
            pluralStringResource(
                R.plurals.appointment_text_limit,
                Appointment.MAX_LOCATION_LENGTH,
                Appointment.MAX_LOCATION_LENGTH,
            ),
            color = MaterialTheme.colorScheme.error,
        )
  }
}

@Composable
private fun AppointmentTypeChoices(
    state: AppointmentFormUiState,
    onTypeChange: (AppointmentType) -> Unit,
) {
  Text(stringResource(R.string.appointment_type))
  // Separate choices remain readable with large fonts or a narrow window.
  AppointmentType.entries.forEach { type ->
    LakeFilterChip(
        selected = state.type == type,
        enabled = state.editable,
        onClick = { onTypeChange(type) },
        role = Role.RadioButton,
        modifier = Modifier.testTag(C.Tag.appointmentType(type.name)),
        label =
            stringResource(
                when (type) {
                  AppointmentType.TREATMENT -> R.string.appointment_treatment
                  AppointmentType.CONSULTATION -> R.string.appointment_consultation
                  AppointmentType.OTHER -> R.string.appointment_other
                }
            ),
    )
  }
}

@Composable
private fun AppointmentNotesField(
    state: AppointmentFormUiState,
    onNotesChange: (String) -> Unit,
) {
  LakeTextField(
      state.notes,
      onNotesChange,
      enabled = state.editable,
      minLines = 3,
      label = { Text(stringResource(R.string.appointment_notes)) },
      isError = state.notes.trim().length > Appointment.MAX_NOTES_LENGTH,
      supportingText = {
        if (state.notes.trim().length > Appointment.MAX_NOTES_LENGTH)
            Text(
                pluralStringResource(
                    R.plurals.appointment_text_limit,
                    Appointment.MAX_NOTES_LENGTH,
                    Appointment.MAX_NOTES_LENGTH,
                )
            )
      },
      modifier = Modifier.fillMaxWidth().testTag(C.Tag.appointment_notes),
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppointmentTimeDialog(
    time: LocalTime?,
    is24Hour: Boolean,
    onTimeChange: (LocalTime) -> Unit,
    onDismiss: () -> Unit,
) {
  val picker = rememberDisplayTimePickerState(time ?: LocalTime.NOON, is24Hour)
  AlertDialog(
      onDismissRequest = onDismiss,
      title = { Text(stringResource(R.string.appointment_pick_time)) },
      text = { key(is24Hour) { TimeInput(picker) } },
      confirmButton = {
        LakeButton(
            text = stringResource(R.string.appointment_confirm),
            onClick = {
              onTimeChange(LocalTime.of(picker.hour, picker.minute))
              onDismiss()
            },
            style = LakeButtonStyle.Text,
            modifier = Modifier.testTag(C.Tag.appointment_confirm),
        )
      },
      dismissButton = {
        LakeButton(
            text = stringResource(R.string.appointment_cancel),
            onClick = onDismiss,
            style = LakeButtonStyle.Text,
            modifier = Modifier.testTag(C.Tag.appointment_cancel),
        )
      },
  )
}
