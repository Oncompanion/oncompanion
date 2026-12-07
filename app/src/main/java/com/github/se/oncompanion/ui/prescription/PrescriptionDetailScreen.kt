// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>
// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.ui.prescription

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.AddedBy
import com.github.se.oncompanion.ui.common.DeleteConfirmationDialog
import com.github.se.oncompanion.ui.common.DeleteDialogTags
import com.github.se.oncompanion.ui.common.DeletePhase
import com.github.se.oncompanion.ui.common.DetailActionTags
import com.github.se.oncompanion.ui.common.DetailActions
import com.github.se.oncompanion.ui.common.DetailWithActions
import com.github.se.oncompanion.ui.common.EditedBy
import com.github.se.oncompanion.ui.common.LakeMessageState
import com.github.se.oncompanion.ui.common.MessageArea
import com.github.se.oncompanion.ui.common.NotSharedMessage
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import com.github.se.oncompanion.ui.theme.Spacing

private val actionTags =
    DetailActionTags(
        edit = C.Tag.prescription_detail_edit_button,
        delete = C.Tag.prescription_detail_delete_button,
    )

private val deleteDialogTags =
    DeleteDialogTags(
        dialog = C.Tag.prescription_delete_dialog,
        confirm = C.Tag.prescription_delete_confirm,
        cancel = C.Tag.prescription_delete_cancel,
        error = C.Tag.prescription_delete_error,
    )

/**
 * The detail of one saved prescription (design: M3, "List and detail · Detail · Two medications"),
 * opened from the prescriptions list: every saved field, so the patient can check a dosage at any
 * time, also offline.
 *
 * @param onEdit opens the prescription in the form, to correct it
 * @param onDeleted called once the prescription is deleted, to leave the screen
 * @param caregiverOf the first name of the patient a caregiver follows, `null` for a patient
 */
@Composable
fun PrescriptionDetailScreen(
    viewModel: PrescriptionDetailViewModel,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDeleted: () -> Unit,
    modifier: Modifier = Modifier,
    caregiverOf: String? = null,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()

  // Back to the list, which no longer shows the prescription, once it is deleted
  val leave by rememberUpdatedState(onDeleted)
  LaunchedEffect(uiState.delete) { if (uiState.delete == DeletePhase.DELETED) leave() }

  PrescriptionDetailContent(
      uiState = uiState,
      onBack = onBack,
      onRetry = viewModel::load,
      onEdit = onEdit,
      onDelete = viewModel::requestDelete,
      onConfirmDelete = viewModel::confirmDelete,
      onCancelDelete = viewModel::cancelDelete,
      modifier = modifier,
      caregiverOf = caregiverOf,
  )
}

/**
 * Stateless content of the detail, so each state can be tested without a ViewModel.
 *
 * @param onRetry reloads the prescription after an error
 * @param onEdit opens the shown prescription in the form
 * @param onDelete asks to confirm the deletion
 * @param onConfirmDelete deletes the prescription, from the confirmation dialog
 * @param onCancelDelete closes the confirmation dialog and keeps the prescription
 * @param caregiverOf the first name of the patient a caregiver follows, `null` for a patient
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrescriptionDetailContent(
    uiState: PrescriptionDetailUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    onCancelDelete: () -> Unit,
    modifier: Modifier = Modifier,
    caregiverOf: String? = null,
) {
  Scaffold(
      modifier = modifier.testTag(C.Tag.prescription_detail_screen),
      topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.prescription_detail_title)) },
            navigationIcon = {
              IconButton(
                  onClick = onBack,
                  modifier = Modifier.testTag(C.Tag.prescription_detail_back_button),
              ) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_back),
                    contentDescription = stringResource(R.string.prescription_detail_back),
                )
              }
            },
        )
      },
  ) { innerPadding ->
    Box(Modifier.fillMaxSize().padding(innerPadding)) {
      val prescription = uiState.prescription
      when (uiState.load) {
        PrescriptionsLoad.LOADING ->
            CircularProgressIndicator(
                Modifier.align(Alignment.Center).testTag(C.Tag.prescription_detail_loading)
            )
        PrescriptionsLoad.FAILED ->
            MessageArea(Modifier.testTag(C.Tag.prescription_detail_error)) {
              LakeMessageState(
                  title = stringResource(R.string.prescription_detail_error_title),
                  message = stringResource(R.string.prescription_detail_error_hint),
                  actionLabel = stringResource(R.string.prescription_detail_retry),
                  onAction = onRetry,
                  actionTestTag = C.Tag.prescription_detail_retry_button,
              )
            }
        PrescriptionsLoad.NOT_SIGNED_IN ->
            MessageArea(Modifier.testTag(C.Tag.prescription_detail_no_access)) {
              SignedOutMessage()
            }
        PrescriptionsLoad.NO_ACCESS ->
            MessageArea(Modifier.testTag(C.Tag.prescription_detail_no_access)) {
              NoAccessMessage(caregiverOf)
            }
        // The patient a caregiver follows doesn't share their prescriptions (anymore)
        PrescriptionsLoad.NOT_SHARED ->
            // Without the name, the caregiver was just removed and leaves for Whose care?
            if (caregiverOf == null)
                MessageArea(Modifier.testTag(C.Tag.prescription_detail_no_access)) {
                  NoAccessMessage(caregiverOf = null)
                }
            else
                NotSharedMessage(
                    caregiverOf,
                    CarePermission.PRESCRIPTIONS,
                    Modifier.align(Alignment.Center),
                )
        PrescriptionsLoad.SHOWN ->
            // No retry: the ViewModel keeps listening, so the prescription shows if it comes back
            if (prescription == null)
                MessageArea(Modifier.testTag(C.Tag.prescription_detail_not_found)) {
                  LakeMessageState(
                      title = stringResource(R.string.prescription_detail_not_found_title),
                      message = stringResource(R.string.prescription_detail_not_found_hint),
                  )
                }
            // Edit and Delete at the bottom, away from the back arrow
            else
                DetailWithActions(
                    showActions = uiState.canEdit,
                    contentTestTag = C.Tag.prescription_detail_content,
                    actions = {
                      DetailActions(
                          editLabel = stringResource(R.string.prescription_detail_edit),
                          deleteLabel = stringResource(R.string.prescription_detail_delete),
                          onEdit = onEdit,
                          onDelete = onDelete,
                          tags = actionTags,
                      )
                    },
                ) {
                  PrescriptionDetail(prescription)
                }
      }
    }
  }

  if (uiState.isDeleteDialogShown) {
    DeleteConfirmationDialog(
        title =
            if (caregiverOf == null) stringResource(R.string.prescription_delete_title)
            else stringResource(R.string.prescription_delete_title_for, caregiverOf),
        message =
            if (caregiverOf == null) stringResource(R.string.prescription_delete_message)
            else stringResource(R.string.prescription_delete_message_for, caregiverOf),
        error = stringResource(R.string.prescription_delete_error),
        confirmLabel = stringResource(R.string.prescription_delete_confirm),
        cancelLabel = stringResource(R.string.prescription_delete_cancel),
        isDeleting = uiState.delete == DeletePhase.DELETING,
        hasError = uiState.delete == DeletePhase.FAILED,
        onConfirm = onConfirmDelete,
        onCancel = onCancelDelete,
        tags = deleteDialogTags,
    )
  }
}

/** Every field of [prescription]. */
@Composable
private fun PrescriptionDetail(prescription: Prescription) {
  Column(Modifier.padding(vertical = 8.dp)) {
    Text(
        text = prescription.medications.joinToString(", ") { it.name },
        style = MaterialTheme.typography.headlineSmall,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
    // A prescription a caregiver added says who did, and whether the patient confirmed it
    prescription.addedByName?.let {
      AddedBy(
          it,
          modifier = Modifier.padding(horizontal = Spacing.lg),
          isConfirmed = prescription.isConfirmed,
      )
    }
    // The latest editor is independent from who first added the prescription.
    prescription.editedByName?.let { EditedBy(it, Modifier.padding(horizontal = Spacing.lg)) }
    // The prescriber is optional: no row when the user didn't give one
    val prescribedBy = prescription.prescribedBy?.trim().orEmpty()
    if (prescribedBy.isNotEmpty()) {
      LabelledRow(
          value = prescribedBy,
          label = stringResource(R.string.prescription_detail_prescribed_by),
          icon = rememberVectorPainter(Icons.Default.Person),
          testTag = C.Tag.prescription_detail_prescribed_by,
      )
    }
    LabelledRow(
        value = displayDateTimeFormats().date(prescription.prescribedOn),
        label = stringResource(R.string.prescription_detail_date),
        icon = painterResource(R.drawable.ic_schedule),
        testTag = C.Tag.prescription_detail_date,
    )
    Text(
        text = stringResource(R.string.prescription_detail_medications),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier =
            Modifier.fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .semantics { heading() }
                .testTag(C.Tag.prescription_detail_medications_header),
    )
    prescription.medications.forEach { MedicationItem(it) }
    // The patient's own note, under the medications; no heading without one
    val note = prescription.note?.trim().orEmpty()
    if (note.isNotEmpty()) {
      Text(
          text = stringResource(R.string.prescription_note_section),
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier =
              Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).semantics {
                heading()
              },
      )
      Text(
          text = note,
          style = MaterialTheme.typography.bodyLarge,
          modifier =
              Modifier.fillMaxWidth()
                  .padding(horizontal = 16.dp, vertical = 8.dp)
                  .testTag(C.Tag.prescription_detail_note),
      )
    }
  }
}

/** A value with its [label] under it ("Dr. Martin" / "Prescribed by"), after an [icon]. */
@Composable
private fun LabelledRow(value: String, label: String, icon: Painter, testTag: String) {
  ListItem(
      headlineContent = { Text(value) },
      supportingContent = { Text(label) },
      leadingContent = { Icon(icon, contentDescription = null) },
      modifier = Modifier.testTag(testTag),
  )
}

/**
 * One medication: its name, then what was entered of its dosage, frequency and duration ("1 tablet
 * · Twice a day · 5 days"), then its start date. Shown as entered, without any judgment.
 */
@Composable
private fun MedicationItem(medication: Medication) {
  val duration =
      medication.durationDays?.let {
        pluralStringResource(R.plurals.prescription_detail_duration_days, it, it)
      }
  // Only what was entered: a medication with none of the three has no such line
  val details =
      listOfNotNull(medication.dosage, medication.frequency, duration)
          .filter { it.isNotBlank() }
          .joinToString(stringResource(R.string.prescription_detail_separator))
  val starts =
      stringResource(
          R.string.prescription_detail_starts,
          displayDateTimeFormats().date(medication.startDate),
      )
  ListItem(
      headlineContent = { Text(medication.name) },
      supportingContent = {
        Column {
          if (details.isNotEmpty()) Text(details)
          Text(starts)
        }
      },
      modifier = Modifier.testTag(C.Tag.prescriptionDetailMedication(medication.id)),
  )
}
