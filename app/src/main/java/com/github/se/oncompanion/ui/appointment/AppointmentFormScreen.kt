// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.appointment

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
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
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.elevation1
import com.github.se.oncompanion.ui.theme.lakeColors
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
 * Stateless add/edit form for an appointment, whose optional location is typed by hand.
 *
 * @param caregiverOf the patient's first name when a caregiver adds or edits for them: the title
 *   says whose planning it is
 */
@OptIn(ExperimentalMaterial3Api::class)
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
  val isReady = state.load == AppointmentFormLoad.READY
  // Short windows let the header and Save scroll too, leaving room for the focused field.
  Scaffold(
      modifier = modifier.testTag(C.Tag.appointment_screen).imePadding(),
      containerColor = MaterialTheme.lakeColors.stone.page,
      // The default content color is dark: text on the page would vanish in the dark theme
      contentColor = MaterialTheme.colorScheme.onSurface,
      snackbarHost = { LakeSnackbarHost(snackbar) },
      topBar = { if (!compact || !isReady) FormTopBar(state, caregiverOf, onBack) },
      bottomBar = { if (!compact && isReady) SaveBar(state, onSave) },
  ) { padding ->
    if (!isReady) {
      FormFeedback(state, onRetry, Modifier.padding(padding))
      return@Scaffold
    }
    Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())) {
      // The Scaffold already keeps the content clear of the status bar
      if (compact) FormTopBar(state, caregiverOf, onBack, WindowInsets(0))
      Column(
          Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md),
          verticalArrangement = Arrangement.spacedBy(Spacing.md),
      ) {
        TitleCard(state, onTitleChange)
        TimingCard(
            state,
            { dateOpen = true },
            { timeOpen = true },
            onOffsetChange,
            onReminderChange,
        )
        LocationCard(state, onLocationChange)
        TypeCard(state, onTypeChange)
        NotesCard(state, onNotesChange)
      }
      if (compact) FormSaveButton(state, onSave)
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
  if (timeOpen)
      TimePickerDialog(
          state.time ?: LocalTime.NOON,
          {
            onTimeChange(it)
            timeOpen = false
          },
          { timeOpen = false },
          stringResource(R.string.appointment_confirm),
          stringResource(R.string.appointment_cancel),
          PickerTestTags(
              C.Tag.appointment_picker,
              C.Tag.appointment_confirm,
              C.Tag.appointment_cancel,
          ),
          formats.is24Hour,
      )
}

/**
 * The form's title on the lake band, with a close icon, since the form is a flow the user leaves
 * without saving.
 */
@Composable
private fun FormTopBar(
    state: AppointmentFormUiState,
    caregiverOf: String?,
    onBack: () -> Unit,
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
) {
  LakeTopAppBar(
      title =
          when {
            // A caregiver edits the patient's appointment
            state.isEditing && caregiverOf != null ->
                stringResource(R.string.appointment_edit_for, caregiverOf)
            state.isEditing -> stringResource(R.string.appointment_edit)
            caregiverOf != null -> stringResource(R.string.appointment_add_for, caregiverOf)
            else -> stringResource(R.string.appointment_add)
          },
      navigationIcon = {
        IconButton(onBack, Modifier.testTag(C.Tag.appointment_back)) {
          Icon(Icons.Default.Close, stringResource(R.string.appointment_back))
        }
      },
      windowInsets = windowInsets,
  )
}

/**
 * The loading spinner, or why the appointment can't be edited, with a retry after a failure. A
 * caregiver who lost the right to add for the patient is told so apart from a read failure.
 */
@Composable
private fun FormFeedback(
    state: AppointmentFormUiState,
    onRetry: (() -> Unit)?,
    modifier: Modifier,
) {
  val load = state.load
  if (state.isAddingForPatient && load == AppointmentFormLoad.UNAVAILABLE) {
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
          .padding(Spacing.xl)
          .testTag(C.Tag.appointment_form_feedback)
  ) {
    if (load == AppointmentFormLoad.LOADING) {
      CircularProgressIndicator(Modifier.testTag(C.Tag.appointment_form_loading))
      return@Column
    }
    Text(
        stringResource(
            when (load) {
              AppointmentFormLoad.NOT_SIGNED_IN -> R.string.appointment_edit_signed_out
              AppointmentFormLoad.FAILED ->
                  if (state.isAddingForPatient) R.string.caregiver_add_error_title
                  else R.string.appointment_detail_failed
              else -> R.string.appointment_unavailable
            }
        )
    )
    if (load == AppointmentFormLoad.FAILED)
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

/** One section of the form: an off-white card holding its fields. */
@Composable
private fun FormCard(content: @Composable ColumnScope.() -> Unit) {
  StoneCard(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium) {
    Column(
        Modifier.padding(Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
        content = content,
    )
  }
}

/** Save pinned at the bottom on a card-colored sheet, with rounded top corners. */
@Composable
private fun SaveBar(state: AppointmentFormUiState, onSave: () -> Unit) {
  val shape =
      MaterialTheme.shapes.extraLarge.copy(
          bottomStart = CornerSize(0),
          bottomEnd = CornerSize(0),
      )
  Surface(
      color = MaterialTheme.lakeColors.stone.card,
      shape = shape,
      modifier = Modifier.fillMaxWidth().elevation1(shape),
  ) {
    FormSaveButton(state, onSave)
  }
}

/** Save, in the bottom bar, or after the fields on a short screen. */
@Composable
private fun FormSaveButton(state: AppointmentFormUiState, onSave: () -> Unit) {
  SaveButton(
      stringResource(
          if (state.isEditing) R.string.appointment_save_changes else R.string.appointment_save
      ),
      state.canSave,
      state.save == SavePhase.SAVING,
      onSave,
      C.Tag.appointment_save,
      C.Tag.appointment_saving,
      icon = rememberVectorPainter(Icons.Default.Check),
  )
}

/** The appointment's title, with why it can't be saved yet. */
@Composable
private fun TitleCard(state: AppointmentFormUiState, onTitleChange: (String) -> Unit) {
  FormCard {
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
}

/**
 * When the appointment takes place and when to be reminded. The pickers open through [onPickDate]
 * and [onPickTime] only while the form can be edited.
 */
@Composable
private fun TimingCard(
    state: AppointmentFormUiState,
    onPickDate: () -> Unit,
    onPickTime: () -> Unit,
    onOffsetChange: (ZoneOffset) -> Unit,
    onReminderChange: (AppointmentReminder) -> Unit,
) {
  val formats = displayDateTimeFormats()
  FormCard {
    ClickableReadOnlyField(
        formats.date(state.date),
        stringResource(R.string.appointment_date),
        { if (state.editable) onPickDate() },
        stringResource(R.string.appointment_pick_date),
        trailingIcon = {
          Icon(painterResource(R.drawable.ic_calendar_month), contentDescription = null)
        },
        modifier = Modifier.testTag(C.Tag.appointment_date),
    )
    ClickableReadOnlyField(
        state.time?.let { formats.time(it) }.orEmpty(),
        stringResource(R.string.appointment_time),
        { if (state.editable) onPickTime() },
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
    AppointmentReminderField(state.reminder, state.editable, onReminderChange)
  }
}

/** Where the appointment takes place, typed by hand: the hospital search isn't offered here. */
@Composable
private fun LocationCard(state: AppointmentFormUiState, onLocationChange: (String) -> Unit) {
  FormCard {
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

/** The kind of appointment, one choice at a time. */
@Composable
private fun TypeCard(state: AppointmentFormUiState, onTypeChange: (AppointmentType) -> Unit) {
  FormCard {
    Text(
        stringResource(R.string.appointment_type),
        style = MaterialTheme.typography.titleMedium,
    )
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
}

/** Free notes about the appointment. */
@Composable
private fun NotesCard(state: AppointmentFormUiState, onNotesChange: (String) -> Unit) {
  FormCard {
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
}
