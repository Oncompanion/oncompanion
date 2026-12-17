// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>
// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.ui.prescription

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.medication.MedicationDraft
import com.github.se.oncompanion.domain.medication.PrescriptionDraft
import com.github.se.oncompanion.domain.medication.scan.MedicationDetail
import com.github.se.oncompanion.domain.medication.scan.ScannedField
import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.AddedBy
import com.github.se.oncompanion.ui.common.ClickableReadOnlyField
import com.github.se.oncompanion.ui.common.DayPickerDialog
import com.github.se.oncompanion.ui.common.DeleteConfirmationDialog
import com.github.se.oncompanion.ui.common.DeleteDialogTags
import com.github.se.oncompanion.ui.common.LakeBanner
import com.github.se.oncompanion.ui.common.LakeButton
import com.github.se.oncompanion.ui.common.LakeButtonStyle
import com.github.se.oncompanion.ui.common.LakeMessageState
import com.github.se.oncompanion.ui.common.LakeSnackbarHost
import com.github.se.oncompanion.ui.common.LakeTextField
import com.github.se.oncompanion.ui.common.MessageArea
import com.github.se.oncompanion.ui.common.PaperLakeBand
import com.github.se.oncompanion.ui.common.PickerTestTags
import com.github.se.oncompanion.ui.common.SaveButton
import com.github.se.oncompanion.ui.common.SavePhase
import com.github.se.oncompanion.ui.common.StoneCard
import com.github.se.oncompanion.ui.common.clearFocusOnTapOutside
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import com.github.se.oncompanion.ui.common.isCompactHeight
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.elevation1
import com.github.se.oncompanion.ui.theme.lakeColors
import java.time.LocalDate
import java.time.LocalTime

/**
 * The prescription form: the user types a prescription and its medications, then saves it. Given a
 * view model that corrects a saved prescription, it shows that prescription once read, or why it
 * can't.
 *
 * @param onBack called when the user leaves the form without saving
 * @param onSaved called once the prescription is saved
 * @param caregiverOf the first name of the patient a caregiver adds or edits the prescription for,
 *   `null` for a patient
 * @param onRejected called once the patient rejected the prescription a caregiver added: it no
 *   longer exists, so the form doesn't return to its detail
 */
@Composable
fun PrescriptionFormScreen(
    viewModel: PrescriptionFormViewModel,
    onBack: () -> Unit,
    onSaved: () -> Unit,
    modifier: Modifier = Modifier,
    caregiverOf: String? = null,
    onRejected: () -> Unit = onSaved,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()

  // Leaves the form once the prescription is saved, or rejected
  val currentOnSaved by rememberUpdatedState(onSaved)
  val currentOnRejected by rememberUpdatedState(onRejected)
  LaunchedEffect(uiState.save) {
    if (uiState.save == SavePhase.SAVED) {
      if (uiState.review == PrescriptionReview.REJECTED) currentOnRejected() else currentOnSaved()
    }
  }

  PrescriptionFormContent(
      uiState = uiState,
      onBack = onBack,
      onPrescribedByChange = viewModel::onPrescribedByChange,
      onPrescribedOnChange = viewModel::onPrescribedOnChange,
      onNoteChange = viewModel::onNoteChange,
      onMedicationNameChange = viewModel::onMedicationNameChange,
      onDosageChange = viewModel::onDosageChange,
      onFrequencyChange = viewModel::onFrequencyChange,
      onStartDateChange = viewModel::onStartDateChange,
      onDurationChange = viewModel::onDurationChange,
      onAddMedication = viewModel::addMedication,
      onOpenMedication = viewModel::openMedication,
      onRemoveMedication = viewModel::removeMedication,
      onSave = viewModel::save,
      onErrorShown = viewModel::clearError,
      onRetry = viewModel::load,
      modifier = modifier,
      onKeepEditing = viewModel::keepEditing,
      onSaveAnyway = viewModel::saveAnyway,
      onReject = viewModel::requestRejection,
      onConfirmRejection = viewModel::reject,
      onCancelRejection = viewModel::cancelRejection,
      caregiverOf = caregiverOf,
      reminderActions =
          ReminderActions(
              onRemindChange = viewModel::onRemindChange,
              onTimeChange = viewModel::onReminderTimeChange,
              onAddTime = viewModel::addReminderTime,
              onRemoveTime = viewModel::removeReminderTime,
          ),
  )
}

/**
 * Stateless content of the prescription form (design: M3, "Add and review · Add prescription"), so
 * each state can be tested without a ViewModel.
 *
 * @param onErrorShown called once the error snackbar is gone
 * @param onRetry reads the saved prescription again after it couldn't be loaded
 * @param onKeepEditing closes the "already saved" question without saving
 * @param onSaveAnyway saves although the prescription is already saved
 * @param onReject asks to reject the prescription a caregiver added
 * @param onConfirmRejection rejects it, once asked
 * @param onCancelRejection keeps reviewing it
 * @param caregiverOf the patient's first name when a caregiver adds for them: the title says whose
 *   prescriptions it goes to
 * @param reminderActions what the patient does with the open medication's reminders
 * @param onNoteChange called with the note as the user types it
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrescriptionFormContent(
    uiState: PrescriptionFormUiState,
    onBack: () -> Unit,
    onPrescribedByChange: (String) -> Unit,
    onPrescribedOnChange: (LocalDate) -> Unit,
    onMedicationNameChange: (String) -> Unit,
    onDosageChange: (String) -> Unit,
    onFrequencyChange: (String) -> Unit,
    onStartDateChange: (LocalDate) -> Unit,
    onDurationChange: (String) -> Unit,
    onAddMedication: () -> Unit,
    onOpenMedication: (Int) -> Unit,
    onRemoveMedication: (Int) -> Unit,
    onSave: () -> Unit,
    onErrorShown: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onKeepEditing: () -> Unit = {},
    onSaveAnyway: () -> Unit = {},
    onReject: () -> Unit = {},
    onConfirmRejection: () -> Unit = {},
    onCancelRejection: () -> Unit = {},
    caregiverOf: String? = null,
    reminderActions: ReminderActions = ReminderActions(),
    onNoteChange: (String) -> Unit = {},
) {
  // Asks before saving a prescription already saved
  uiState.alreadySaved?.let { AlreadySavedDialog(it, onKeepEditing, onSaveAnyway, caregiverOf) }
  // Asks before rejecting a prescription a caregiver added
  if (uiState.isConfirmingRejection) {
    DeleteConfirmationDialog(
        title = stringResource(R.string.prescription_reject_title),
        message = stringResource(R.string.prescription_reject_message),
        error = "",
        confirmLabel = stringResource(R.string.prescription_reject),
        cancelLabel = stringResource(R.string.prescription_reject_cancel),
        isDeleting = uiState.save == SavePhase.SAVING,
        hasError = false,
        onConfirm = onConfirmRejection,
        onCancel = onCancelRejection,
        tags = rejectDialogTags,
    )
  }

  // Shows each saving error once in a snackbar, then tells the view model it was shown
  val snackbarHostState = remember { SnackbarHostState() }
  val errorMessage = uiState.error?.let { stringResource(it.messageRes()) }
  val currentOnErrorShown by rememberUpdatedState(onErrorShown)
  LaunchedEffect(uiState.error) {
    if (errorMessage != null) {
      snackbarHostState.showSnackbar(errorMessage)
      currentOnErrorShown()
    }
  }

  // A short screen (a phone held sideways) keeps nothing fixed: with the keyboard open, a fixed
  // top bar and Save would leave no room for the field being typed
  val scrollsEverything = isCompactHeight()
  // When correcting a saved prescription, its fields only show once it is read
  val isReady = uiState.load == PrescriptionFormLoad.READY

  Scaffold(
      // Ends the screen at the keyboard (the activity is adjustResize): Save sits just above it
      modifier =
          modifier.clearFocusOnTapOutside().testTag(C.Tag.prescription_form_screen).imePadding(),
      // The cards of the form sit on the stone page (design: M3, "Add and review")
      containerColor = MaterialTheme.lakeColors.stone.page,
      // Without fields there is no keyboard, so the top bar can stay fixed
      topBar = { if (!scrollsEverything || !isReady) FormTopBar(uiState, onBack, caregiverOf) },
      snackbarHost = { LakeSnackbarHost(snackbarHostState) },
      // Save stays at the bottom of the screen while the fields scroll
      bottomBar = { if (!scrollsEverything && isReady) SaveBar(uiState, onSave, onReject) },
  ) { innerPadding ->
    if (!isReady) {
      LoadState(uiState.load, onRetry, Modifier.padding(innerPadding))
      return@Scaffold
    }
    Column(
        modifier =
            Modifier.fillMaxSize().padding(innerPadding).verticalScroll(rememberScrollState())
    ) {
      // The Scaffold already keeps the content clear of the status bar
      if (scrollsEverything) FormTopBar(uiState, onBack, caregiverOf, WindowInsets(0))
      Column(
          modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md),
          verticalArrangement = Arrangement.spacedBy(Spacing.md),
      ) {
        // Same medications as a saved prescription: most likely its renewal
        uiState.renewalOf?.let { RenewalNotice(it, caregiverOf) }
        // A scanned prescription says what was read and what the patient should check
        if (uiState.isScanned) ReviewNotice(uiState)
        // A prescription a caregiver added asks the patient to check it before confirming
        if (uiState.isToConfirm) ConfirmNotice()
        // A caregiver can correct a pending prescription, but saving never confirms it.
        uiState.pendingAddedByName?.let { AddedBy(it, isConfirmed = false) }

        PrescriptionCard(uiState, onPrescribedByChange, onPrescribedOnChange)
        Text(
            text =
                stringResource(
                    R.string.prescription_form_medications_heading,
                    uiState.draft.medications.size,
                ),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier =
                Modifier.semantics { heading() }
                    .testTag(C.Tag.prescription_form_medications_heading),
        )

        // The medications in order, one card each: the open one with its fields, the others as a
        // row
        val invalidMedications = uiState.invalidMedications
        uiState.draft.medications.forEachIndexed { position, medication ->
          if (position == uiState.openMedication) {
            OpenMedication(
                number = position + 1,
                medication = medication,
                // A state without a flag for this medication counts its name as touched
                nameTouched = uiState.nameTouched.getOrElse(position) { true },
                canRemove = uiState.canRemoveMedication,
                checks = uiState.checksOf(position),
                onNameChange = onMedicationNameChange,
                onDosageChange = onDosageChange,
                onFrequencyChange = onFrequencyChange,
                onStartDateChange = onStartDateChange,
                onDurationChange = onDurationChange,
                onRemove = { onRemoveMedication(position) },
                reminders = { MedicationReminders(medication, reminderActions, caregiverOf) },
            )
          } else {
            ClosedMedication(
                position = position,
                medication = medication,
                blocksSave = position in invalidMedications,
                toCheck =
                    MedicationDetail.entries.filter {
                      ScannedField.OfMedication(position, it) in uiState.toCheck
                    },
                onEdit = { onOpenMedication(position) },
            )
          }
        }

        LakeButton(
            text = stringResource(R.string.prescription_form_add_medication),
            onClick = onAddMedication,
            style = LakeButtonStyle.Outlined,
            enabled = uiState.canAddMedication,
            icon = rememberVectorPainter(Icons.Default.Add),
            modifier = Modifier.testTag(C.Tag.prescription_form_add_medication_button),
        )
        NoteCard(uiState.draft, onNoteChange, caregiverOf)
      }
      if (scrollsEverything) FormSaveButton(uiState, onSave, onReject)
    }
  }
}

/** The card of what the medications share: the doctor (optional) and the prescription's date. */
@Composable
private fun PrescriptionCard(
    uiState: PrescriptionFormUiState,
    onPrescribedByChange: (String) -> Unit,
    onPrescribedOnChange: (LocalDate) -> Unit,
) {
  FormCard(Modifier.testTag(C.Tag.prescription_form_prescription_card)) {
    Text(
        text = stringResource(R.string.prescription_form_prescription_section).uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val prescribedByCheck = uiState.checkOf(ScannedField.PrescribedBy, "prescribed_by")
    LakeTextField(
        value = uiState.draft.prescribedBy,
        onValueChange = onPrescribedByChange,
        label = { Text(stringResource(R.string.prescription_form_prescribed_by)) },
        supportingText = prescribedByCheck?.let { { CheckReason(it) } },
        trailingIcon = prescribedByCheck?.let { { CheckIcon() } },
        isCheck = prescribedByCheck != null,
        singleLine = true,
        keyboardOptions = textKeyboard(KeyboardCapitalization.Words),
        modifier = Modifier.fillMaxWidth().testTag(C.Tag.prescription_form_prescribed_by_field),
    )
    DateField(
        label = stringResource(R.string.prescription_form_date),
        date = uiState.draft.prescribedOn,
        onDateChange = onPrescribedOnChange,
        testTag = C.Tag.prescription_form_date_field,
        check = uiState.checkOf(ScannedField.PrescribedOn, "prescribed_on"),
    )
  }
}

/**
 * The card of the patient's optional note, after the medications, with who can read it and how many
 * characters it has of the most it can have (design: M3, "Edit · With a note"). A note too long
 * stays as typed, and the field says why it can't be saved.
 */
@Composable
private fun NoteCard(
    draft: PrescriptionDraft,
    onNoteChange: (String) -> Unit,
    caregiverOf: String?,
) {
  val tooLong = draft.isNoteTooLong
  FormCard(Modifier.testTag(C.Tag.prescription_form_note_card)) {
    Text(
        text = stringResource(R.string.prescription_note_section).uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    LakeTextField(
        value = draft.note,
        onValueChange = onNoteChange,
        label = { Text(stringResource(R.string.prescription_form_note)) },
        isError = tooLong,
        supportingText = {
          Row(horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
            Text(
                if (tooLong)
                    pluralStringResource(
                        R.plurals.prescription_form_note_too_long,
                        Prescription.MAX_NOTE_LENGTH,
                        Prescription.MAX_NOTE_LENGTH,
                    )
                else if (caregiverOf != null)
                    stringResource(R.string.prescription_form_note_helper_for, caregiverOf)
                else stringResource(R.string.prescription_form_note_helper),
                modifier = Modifier.weight(1f),
            )
            Text(
                stringResource(
                    R.string.prescription_form_note_counter,
                    draft.noteLength,
                    Prescription.MAX_NOTE_LENGTH,
                ),
                modifier = Modifier.testTag(C.Tag.prescription_form_note_counter),
            )
          }
        },
        minLines = 3,
        // Several lines: Enter starts a new line rather than moving on
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth().testTag(C.Tag.prescription_form_note_field),
    )
  }
}

/**
 * A section of the form: a stone card with its fields 12 dp apart (design: M3, "Add and review").
 */
@Composable
private fun FormCard(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
  StoneCard(modifier, shape = MaterialTheme.shapes.medium) {
    Column(
        modifier = Modifier.padding(Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
        content = content,
    )
  }
}

/**
 * The title and the button that leaves the form without saving, on the Paper lake band (design: M3,
 * "Add and review").
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FormTopBar(
    uiState: PrescriptionFormUiState,
    onBack: () -> Unit,
    caregiverOf: String?,
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
) {
  // The light of when the form opened: the sky doesn't change while the patient types
  val openedAt = remember { LocalTime.now() }
  PaperLakeBand(openedAt, Modifier.testTag(C.Tag.prescription_form_band)) {
    FormTopAppBar(uiState, onBack, caregiverOf, windowInsets)
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FormTopAppBar(
    uiState: PrescriptionFormUiState,
    onBack: () -> Unit,
    caregiverOf: String?,
    windowInsets: WindowInsets,
) {
  val onHorizon = MaterialTheme.lakeColors.onHorizon
  TopAppBar(
      // The band shows through, and its text color reads on it at any time of day
      colors =
          TopAppBarDefaults.topAppBarColors(
              containerColor = Color.Transparent,
              titleContentColor = onHorizon,
              navigationIconContentColor = onHorizon,
          ),
      title = {
        Text(
            when {
              uiState.isToConfirm -> stringResource(R.string.prescription_confirm_title)
              uiState.isEditing && caregiverOf != null ->
                  stringResource(R.string.prescription_form_edit_title_for, caregiverOf)
              uiState.isEditing -> stringResource(R.string.prescription_form_edit_title)
              // A caregiver's title says whose prescriptions it goes to
              caregiverOf != null && uiState.isScanned ->
                  stringResource(R.string.prescription_review_title_for, caregiverOf)
              caregiverOf != null ->
                  stringResource(R.string.prescription_form_add_title_for, caregiverOf)
              uiState.isScanned -> stringResource(R.string.prescription_review_title)
              else -> stringResource(R.string.prescription_form_add_title)
            }
        )
      },
      navigationIcon = {
        // Not while saving or once saved: the form then leaves by itself, and a second way
        // out would go back twice
        IconButton(
            onClick = onBack,
            enabled = uiState.save == SavePhase.EDITING,
            modifier = Modifier.testTag(C.Tag.prescription_form_back_button),
        ) {
          Icon(
              painter = painterResource(R.drawable.ic_arrow_back),
              contentDescription = stringResource(R.string.prescription_form_back),
          )
        }
      },
      windowInsets = windowInsets,
  )
}

/**
 * What the form shows instead of its fields while the saved prescription to correct isn't there: a
 * spinner while it is read, or why it can't be corrected.
 */
@Composable
private fun LoadState(load: PrescriptionFormLoad, onRetry: () -> Unit, modifier: Modifier) {
  when (load) {
    PrescriptionFormLoad.LOADING ->
        Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
          CircularProgressIndicator(Modifier.testTag(C.Tag.prescription_form_loading))
        }
    // No retry: the form keeps listening and fills in if the prescription arrives later
    PrescriptionFormLoad.NOT_FOUND ->
        MessageArea(modifier.testTag(C.Tag.prescription_form_not_found)) {
          LakeMessageState(
              title = stringResource(R.string.prescription_form_not_found_title),
              message = stringResource(R.string.prescription_form_not_found_hint),
          )
        }
    PrescriptionFormLoad.NOT_SIGNED_IN ->
        MessageArea(modifier.testTag(C.Tag.prescription_form_not_signed_in)) {
          LakeMessageState(
              title = stringResource(R.string.prescriptions_signed_out_title),
              message = stringResource(R.string.prescription_form_not_signed_in_hint),
          )
        }
    // No retry either: the form keeps listening and fills in if the permission is given back
    PrescriptionFormLoad.NOT_ALLOWED ->
        MessageArea(modifier.testTag(C.Tag.prescription_form_not_allowed)) {
          LakeMessageState(
              title = stringResource(R.string.prescription_form_not_allowed_title),
              message = stringResource(R.string.prescription_form_not_allowed_hint),
          )
        }
    PrescriptionFormLoad.FAILED ->
        MessageArea(modifier.testTag(C.Tag.prescription_form_load_error)) {
          LakeMessageState(
              title = stringResource(R.string.prescription_form_load_error_title),
              message = stringResource(R.string.prescription_form_load_error_hint),
              actionLabel = stringResource(R.string.prescription_form_retry),
              onAction = onRetry,
              actionTestTag = C.Tag.prescription_form_retry_button,
          )
        }
    // The fields are shown instead
    PrescriptionFormLoad.READY -> Unit
  }
}

/** The fields of the medication being edited, under its title ("Medication 2"). */
@Composable
private fun OpenMedication(
    number: Int,
    medication: MedicationDraft,
    nameTouched: Boolean,
    canRemove: Boolean,
    checks: Map<MedicationDetail, FieldCheck>,
    onNameChange: (String) -> Unit,
    onDosageChange: (String) -> Unit,
    onFrequencyChange: (String) -> Unit,
    onStartDateChange: (LocalDate) -> Unit,
    onDurationChange: (String) -> Unit,
    onRemove: () -> Unit,
    reminders: @Composable () -> Unit,
) {
  FormCard(Modifier.testTag(C.Tag.prescription_form_medication_card)) {
    // Title, with Remove at the end of the line when there is another medication
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
          text = stringResource(R.string.prescription_form_medication_title, number),
          style = MaterialTheme.typography.titleMedium,
          modifier = Modifier.weight(1f).testTag(C.Tag.prescription_form_medication_title),
      )
      if (canRemove) {
        LakeButton(
            text = stringResource(R.string.prescription_form_remove_medication),
            onClick = onRemove,
            style = LakeButtonStyle.Text,
            modifier = Modifier.testTag(C.Tag.prescription_form_remove_medication_button),
        )
      }
    }

    // The name is required: "*Required" below it, or a warning once it was edited or left empty
    val nameMissing = nameTouched && medication.name.isBlank()
    // A missing name blocks Save: its red warning comes before a detail to check
    val nameCheck = checks[MedicationDetail.NAME]?.takeUnless { nameMissing }
    LakeTextField(
        value = medication.name,
        onValueChange = onNameChange,
        label = { Text(stringResource(R.string.prescription_form_medication_name)) },
        supportingText = {
          if (nameCheck != null) CheckReason(nameCheck)
          else {
            Text(
                stringResource(
                    if (nameMissing) R.string.prescription_form_name_missing
                    else R.string.prescription_form_required
                )
            )
          }
        },
        trailingIcon = nameCheck?.let { { CheckIcon() } },
        isError = nameMissing,
        isCheck = nameCheck != null,
        singleLine = true,
        keyboardOptions = textKeyboard(KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth().testTag(C.Tag.prescription_form_medication_name_field),
    )
    val dosageCheck = checks[MedicationDetail.DOSAGE]
    LakeTextField(
        value = medication.dosage,
        onValueChange = onDosageChange,
        label = { Text(stringResource(R.string.prescription_form_dosage)) },
        supportingText = dosageCheck?.let { { CheckReason(it) } },
        trailingIcon = dosageCheck?.let { { CheckIcon() } },
        isCheck = dosageCheck != null,
        singleLine = true,
        keyboardOptions = textKeyboard(KeyboardCapitalization.None),
        modifier = Modifier.fillMaxWidth().testTag(C.Tag.prescription_form_dosage_field),
    )
    val frequencyCheck = checks[MedicationDetail.FREQUENCY]
    LakeTextField(
        value = medication.frequency,
        onValueChange = onFrequencyChange,
        label = { Text(stringResource(R.string.prescription_form_frequency)) },
        supportingText = frequencyCheck?.let { { CheckReason(it) } },
        trailingIcon = frequencyCheck?.let { { CheckIcon() } },
        isCheck = frequencyCheck != null,
        singleLine = true,
        keyboardOptions = textKeyboard(KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth().testTag(C.Tag.prescription_form_frequency_field),
    )
    // A duration that can't be saved gets a red warning, which comes before a detail to check
    val durationInvalid = !Medication.isValidDuration(medication.durationDays)
    val durationCheck = checks[MedicationDetail.DURATION]?.takeUnless { durationInvalid }
    // Side by side; stacked where both wouldn't fit whole (a small phone, a large
    // font), or when the duration shows one of those messages, so it has the whole width
    StartAndDuration(
        stacked = durationInvalid || durationCheck != null,
        startDate = {
          DateField(
              label = stringResource(R.string.prescription_form_start_date),
              date = medication.startDate,
              onDateChange = onStartDateChange,
              testTag = C.Tag.prescription_form_start_date_field,
              modifier = it,
          )
        },
        duration = {
          DurationField(medication, durationInvalid, durationCheck, onDurationChange, it)
        },
    )
    // When the patient is reminded of it, after what was prescribed
    reminders()
  }
}

/**
 * One row for a medication that isn't open: its name and a summary, or what stops it from being
 * saved. Tapping the row opens it for editing.
 */
@Composable
private fun ClosedMedication(
    position: Int,
    medication: MedicationDraft,
    blocksSave: Boolean,
    toCheck: List<MedicationDetail>,
    onEdit: () -> Unit,
) {
  // A medication the user hasn't named yet is shown by its number
  val name =
      medication.name.ifBlank {
        stringResource(R.string.prescription_form_medication_title, position + 1)
      }
  val editLabel = stringResource(R.string.prescription_form_edit_medication, name)
  // Save is disabled while a closed medication can't be saved: say which one and why
  val problem =
      when {
        !blocksSave -> null
        medication.name.isBlank() -> R.string.prescription_form_name_missing
        !Medication.isValidDuration(medication.durationDays) ->
            R.string.prescription_form_duration_check
        // Anything else the model refuses: don't point at a field that is fine
        else -> R.string.prescription_form_medication_check
      }
  val summary = medication.summary()
  // A card of its own, like the open medication; the card clips the row's ripple to its corners
  StoneCard(shape = MaterialTheme.shapes.medium) {
    ListItem(
        // What a scan left to check, above the name; a problem blocking Save comes first
        overlineContent =
            if (problem == null && toCheck.isNotEmpty()) {
              { RowCheck(position, medication, toCheck) }
            } else null,
        headlineContent = { Text(name) },
        supportingContent =
            when {
              problem != null -> {
                { Text(stringResource(problem), color = MaterialTheme.colorScheme.error) }
              }
              summary.isNotEmpty() -> {
                { Text(summary) }
              }
              else -> null
            },
        // The pencil only shows that the row can be edited: the row is the button
        trailingContent = { Icon(imageVector = Icons.Default.Edit, contentDescription = null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier =
            Modifier.testTag(C.Tag.prescriptionFormMedicationRow(position))
                .clickable(onClickLabel = editLabel, onClick = onEdit),
    )
  }
}

/**
 * "1 tablet · Twice a day · from Sep 29, 2026 · 5 days · Reminders 9:00 AM, 6:00 PM", without the
 * fields left empty.
 */
@Composable
private fun MedicationDraft.summary(): String {
  val formats = displayDateTimeFormats()
  val duration = durationDays?.let {
    pluralStringResource(R.plurals.prescription_form_duration_days, it, it)
  }
  val start = stringResource(R.string.prescription_form_from_date, formats.date(startDate))
  val reminders =
      reminderTimes
          .takeIf { it.isNotEmpty() }
          ?.let { times ->
            stringResource(
                R.string.medication_reminders_summary,
                times.joinToString(", ") { formats.time(it) },
            )
          }
  return listOfNotNull(dosage.trim(), frequency.trim(), start, duration, reminders)
      .filter { it.isNotEmpty() }
      .joinToString(" · ")
}

/**
 * A field showing [date] that opens a date picker when tapped. [onDateChange] is called when the
 * user confirms a date.
 */
@Composable
private fun DateField(
    label: String,
    date: LocalDate,
    onDateChange: (LocalDate) -> Unit,
    testTag: String,
    modifier: Modifier = Modifier,
    check: FieldCheck? = null,
) {
  var pickerOpen by rememberSaveable { mutableStateOf(false) }

  ClickableReadOnlyField(
      value = displayDateTimeFormats().date(date),
      label = label,
      onClick = { pickerOpen = true },
      onClickLabel = stringResource(R.string.prescription_form_pick_date),
      trailingIcon = {
        if (check != null) CheckIcon() else Icon(Icons.Default.DateRange, contentDescription = null)
      },
      modifier = modifier.testTag(testTag),
      supportingText =
          check?.let {
            {
              CheckReason(
                  it,
                  whenRead = R.string.prescription_review_date_hard_to_read,
                  whenNotFound = R.string.prescription_review_date_not_found,
              )
            }
          },
      isCheck = check != null,
  )

  if (pickerOpen) {
    DayPickerDialog(
        date = date,
        onConfirm = {
          onDateChange(it)
          pickerOpen = false
        },
        onDismiss = { pickerOpen = false },
        confirmLabel = stringResource(R.string.prescription_form_date_confirm),
        cancelLabel = stringResource(R.string.prescription_form_date_cancel),
        testTags =
            PickerTestTags(
                picker = C.Tag.prescription_form_date_picker,
                confirm = C.Tag.prescription_form_date_picker_confirm,
                cancel = C.Tag.prescription_form_date_picker_cancel,
            ),
    )
  }
}

/**
 * The bottom of the screen while the fields scroll: Save on a card whose top corners are rounded,
 * raised over the stone page (design: M3, "Save (thumb zone)").
 */
@Composable
private fun SaveBar(uiState: PrescriptionFormUiState, onSave: () -> Unit, onReject: () -> Unit) {
  val corners = MaterialTheme.shapes.extraLarge
  val shape = corners.copy(bottomStart = CornerSize(0), bottomEnd = CornerSize(0))
  Surface(
      color = MaterialTheme.lakeColors.stone.card,
      shape = shape,
      modifier =
          Modifier.fillMaxWidth().elevation1(shape).testTag(C.Tag.prescription_form_save_bar),
  ) {
    FormSaveButton(uiState, onSave, onReject)
  }
}

/**
 * Save, enabled when the form is valid; in the bottom bar, or after the fields on a short screen.
 */
@Composable
private fun FormSaveButton(
    uiState: PrescriptionFormUiState,
    onSave: () -> Unit,
    onReject: () -> Unit,
) {
  val check = rememberVectorPainter(Icons.Default.Check)
  if (!uiState.isToConfirm) {
    SaveButton(
        text = stringResource(R.string.prescription_form_save),
        enabled = uiState.canSave,
        isSaving = uiState.save == SavePhase.SAVING,
        onClick = onSave,
        testTag = C.Tag.prescription_form_save_button,
        savingTestTag = C.Tag.prescription_form_saving,
        icon = check,
    )
    return
  }
  val confirm =
      @Composable { modifier: Modifier ->
        SaveButton(
            text = stringResource(R.string.prescription_confirm_save),
            enabled = uiState.canSave,
            isSaving = uiState.save == SavePhase.SAVING && !uiState.isConfirmingRejection,
            onClick = onSave,
            testTag = C.Tag.prescription_form_save_button,
            savingTestTag = C.Tag.prescription_form_saving,
            modifier = modifier,
            icon = check,
        )
      }
  // A prescription a caregiver added: Reject next to Confirm, which saves and confirms it
  BoxWithConstraints {
    // The room counted at the normal font size: a small phone or a large font needs a wider bar.
    // Too narrow, Reject goes above Confirm, which keeps the bottom
    if (maxWidth / LocalDensity.current.fontScale < REJECT_BESIDE_CONFIRM_MIN_WIDTH) {
      Column {
        // The same side insets as Save, so the two edges line up when the bar is on the side
        RejectButton(
            uiState,
            onReject,
            Modifier.fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal))
                .padding(start = Spacing.lg, end = Spacing.lg, top = Spacing.md),
        )
        confirm(Modifier)
      }
    } else {
      Row(verticalAlignment = Alignment.CenterVertically) {
        // The same bottom insets as Save, so both sit on one line above the navigation bar. Only
        // the bottom: held sideways, the bar's side is already cleared by the screen
        RejectButton(
            uiState,
            onReject,
            Modifier.windowInsetsPadding(WindowInsets.navigationBars.only(WindowInsetsSides.Bottom))
                .padding(start = Spacing.lg, top = Spacing.md, bottom = Spacing.xl),
        )
        confirm(Modifier.weight(1f))
      }
    }
  }
}

/**
 * The narrowest bar, at the normal font size, that holds Reject beside "Confirm prescription"
 * without breaking a word: a 360 dp phone does, a 320 dp one doesn't.
 */
private val REJECT_BESIDE_CONFIRM_MIN_WIDTH = 340.dp

/** Reject, beside or above Confirm on a prescription a caregiver added. */
@Composable
private fun RejectButton(
    uiState: PrescriptionFormUiState,
    onReject: () -> Unit,
    modifier: Modifier,
) {
  LakeButton(
      text = stringResource(R.string.prescription_reject),
      onClick = onReject,
      style = LakeButtonStyle.Outlined,
      enabled = uiState.save == SavePhase.EDITING,
      modifier = modifier.testTag(C.Tag.prescription_form_reject_button),
  )
}

/**
 * Asks the patient to check a prescription a caregiver added before confirming it: the neutral
 * banner with the info icon, (design: M3, "Review Marc's prescription").
 */
@Composable
private fun ConfirmNotice() {
  LakeBanner(
      message = stringResource(R.string.prescription_confirm_notice),
      modifier = Modifier.testTag(C.Tag.prescription_confirm_notice),
  )
}

private val rejectDialogTags =
    DeleteDialogTags(
        dialog = C.Tag.prescription_reject_dialog,
        confirm = C.Tag.prescription_reject_confirm,
        cancel = C.Tag.prescription_reject_cancel,
    )

private fun textKeyboard(capitalization: KeyboardCapitalization) =
    KeyboardOptions(capitalization = capitalization, imeAction = ImeAction.Next)

/** The message shown in the snackbar for each saving error. */
private fun PrescriptionFormError.messageRes(): Int =
    when (this) {
      PrescriptionFormError.NOT_SIGNED_IN -> R.string.prescription_form_error_not_signed_in
      PrescriptionFormError.SAVE_FAILED -> R.string.prescription_form_error_save_failed
      PrescriptionFormError.REJECT_FAILED -> R.string.prescription_form_error_reject_failed
      PrescriptionFormError.ALREADY_CONFIRMED -> R.string.prescription_form_already_confirmed
    }
