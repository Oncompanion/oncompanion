// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>
// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.ui.prescription

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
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
import com.github.se.oncompanion.ui.common.DetailWithActions
import com.github.se.oncompanion.ui.common.EditedBy
import com.github.se.oncompanion.ui.common.LakeButton
import com.github.se.oncompanion.ui.common.LakeButtonStyle
import com.github.se.oncompanion.ui.common.LakeMessageState
import com.github.se.oncompanion.ui.common.LakeTopAppBar
import com.github.se.oncompanion.ui.common.MessageArea
import com.github.se.oncompanion.ui.common.NotSharedMessage
import com.github.se.oncompanion.ui.common.StoneCard
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import com.github.se.oncompanion.ui.common.rememberDayFormatter
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.lakeColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val deleteDialogTags =
    DeleteDialogTags(
        dialog = C.Tag.prescription_delete_dialog,
        confirm = C.Tag.prescription_delete_confirm,
        cancel = C.Tag.prescription_delete_cancel,
        error = C.Tag.prescription_delete_error,
    )

/**
 * The detail of one saved prescription (design: M3, "List and detail · Detail · Two medications",
 * "· One medication" and "Note · Detail · With a note"), opened from the prescriptions list: every
 * saved field, so the patient can check a dosage at any time, also offline.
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
  // While the page is on screen, keeps where each medication is right, also across midnight
  LifecycleResumeEffect(viewModel) {
    val following = viewModel.followToday()
    onPauseOrDispose { following.cancel() }
  }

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
 * Stateless content of the detail, so each state can be tested without a ViewModel. Delete is the
 * trash in the top bar, away from Edit, which waits in the dock at the bottom.
 *
 * @param onRetry reloads the prescription after an error
 * @param onEdit opens the shown prescription in the form
 * @param onDelete asks to confirm the deletion
 * @param onConfirmDelete deletes the prescription, from the confirmation dialog
 * @param onCancelDelete closes the confirmation dialog and keeps the prescription
 * @param caregiverOf the first name of the patient a caregiver follows, `null` for a patient
 */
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
  val showsDock =
      uiState.load == PrescriptionsLoad.SHOWN && uiState.prescription != null && uiState.canEdit
  Scaffold(
      modifier = modifier.testTag(C.Tag.prescription_detail_screen),
      // The cards sit on the stone page, as on the list
      containerColor = MaterialTheme.lakeColors.stone.page,
      contentColor = MaterialTheme.colorScheme.onSurface,
      // The dock keeps clear of the system's navigation at the bottom itself; without it, the
      // page does
      contentWindowInsets =
          if (showsDock)
              WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
          else WindowInsets.safeDrawing,
      topBar = {
        LakeTopAppBar(
            title = stringResource(R.string.prescription_detail_title),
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
            actions = {
              if (uiState.canDelete) {
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag(C.Tag.prescription_detail_delete_button),
                ) {
                  Icon(
                      Icons.Outlined.Delete,
                      contentDescription = stringResource(R.string.prescription_detail_delete),
                  )
                }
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
            else
                DetailWithActions(
                    showActions = uiState.canEdit,
                    contentTestTag = C.Tag.prescription_detail_content,
                    actions = { EditDock(onEdit) },
                ) {
                  PrescriptionDetail(prescription, uiState.today, isPatient = caregiverOf == null)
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

/** Edit, alone in the dock: Delete is up in the top bar. */
@Composable
private fun EditDock(onEdit: () -> Unit) {
  Dock(C.Tag.prescription_detail_dock, WindowInsetsSides.Bottom) {
    LakeButton(
        text = stringResource(R.string.prescription_detail_edit),
        onClick = onEdit,
        style = LakeButtonStyle.Tonal,
        icon = rememberVectorPainter(Icons.Outlined.Edit),
        modifier = it.fillMaxWidth().testTag(C.Tag.prescription_detail_edit_button),
    )
  }
}

/**
 * Every field of [prescription]: who prescribed it and when, how many of its medications are active
 * [today], each medication on its card, then the patient's note. [isPatient] adds where its doses
 * are ticked.
 */
@Composable
private fun PrescriptionDetail(prescription: Prescription, today: LocalDate?, isPatient: Boolean) {
  val dayFormat = rememberDayFormatter("MMMd")
  Column(
      Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md),
      verticalArrangement = Arrangement.spacedBy(Spacing.md),
  ) {
    Header(prescription, today)
    SectionHeading(
        stringResource(
            R.string.prescription_detail_medications_count,
            prescription.medications.size,
        ),
        Modifier.testTag(C.Tag.prescription_detail_medications_header),
    )
    prescription.medications.forEach { MedicationCard(it, today?.let(it::statusOn), dayFormat) }
    // The patient's own note, under the medications; no heading without one
    prescription.note?.trim()?.takeIf { it.isNotEmpty() }?.let { NoteCard(it) }
    if (isPatient) PlanningNote()
  }
}

/**
 * "PRESCRIPTION", who prescribed it (the medications' names when it wasn't entered), its date, who
 * added and last edited it, and how many of its medications are active [today], when any is.
 */
@Composable
private fun Header(prescription: Prescription, today: LocalDate?) {
  val dimmed = MaterialTheme.colorScheme.onSurfaceVariant
  Column(verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
    Text(
        stringResource(R.string.prescription_detail_title).uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = dimmed,
    )
    val prescriber = prescription.prescriber
    Text(
        prescriber ?: prescription.medications.joinToString(", ") { it.name },
        style = MaterialTheme.typography.headlineMedium,
        modifier =
            Modifier.semantics { heading() }
                .then(
                    if (prescriber != null)
                        Modifier.testTag(C.Tag.prescription_detail_prescribed_by)
                    else Modifier
                ),
    )
    Text(
        displayDateTimeFormats().date(prescription.prescribedOn),
        style = MaterialTheme.typography.bodyMedium,
        color = dimmed,
        modifier = Modifier.testTag(C.Tag.prescription_detail_date),
    )
    // A prescription a caregiver added says who did, and whether the patient confirmed it
    prescription.addedByName?.let { AddedBy(it, isConfirmed = prescription.isConfirmed) }
    // The latest editor is independent from who first added the prescription
    prescription.editedByName?.let { EditedBy(it) }
    val total = prescription.medications.size
    val active =
        today?.let { day -> prescription.medications.count { it.statusOn(day).isRunning } } ?: 0
    if (active > 0) {
      Chip(
          pluralStringResource(R.plurals.prescription_detail_active, total, active, total),
          container = MaterialTheme.colorScheme.primaryContainer,
          content = MaterialTheme.colorScheme.onPrimaryContainer,
          dot = MaterialTheme.colorScheme.primary,
          testTag = C.Tag.prescription_detail_status,
          modifier = Modifier.padding(top = Spacing.xs),
      )
    }
  }
}

/**
 * One medication on its card: its name and where it is today ([status]), then each field entered,
 * with its label. A medication that ended is flat and dimmed, as on the list.
 */
@Composable
private fun MedicationCard(
    medication: Medication,
    status: MedicationStatus?,
    dayFormat: DateTimeFormatter,
) {
  val ended = status is MedicationStatus.Completed
  val formats = displayDateTimeFormats()
  val separator = stringResource(R.string.prescription_detail_separator)
  val times = medication.reminderTimes.joinToString(separator) { formats.time(it) }
  val fields =
      listOfNotNull(
          medication.dosage
              ?.takeIf { it.isNotBlank() }
              ?.let { R.string.prescription_form_dosage to listOf(it) },
          listOfNotNull(
                  medication.frequency?.takeIf { it.isNotBlank() },
                  times.takeIf { it.isNotEmpty() },
              )
              .takeIf { it.isNotEmpty() }
              ?.let { R.string.prescription_form_frequency to it },
          R.string.prescription_form_start_date to listOf(formats.date(medication.startDate)),
          medication.durationDays?.let { days ->
            // One piece, so a large font doesn't leave the day alone on the next line
            val until =
                dayFormat.format(medication.startDate.plusDays(days - 1L)).replace(' ', '\u00A0')
            R.string.prescription_form_duration to
                listOf(
                    pluralStringResource(
                        R.plurals.prescription_detail_duration_until,
                        days,
                        days,
                        until,
                    )
                )
          },
      )
  StoneCard(
      Modifier.testTag(C.Tag.prescriptionDetailMedication(medication.id)),
      shape = MaterialTheme.shapes.medium,
      outlined = ended,
  ) {
    Column(Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs)) {
      // The chip goes under the name when both don't fit on one line
      FlowRow(
          modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.md),
          horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
          verticalArrangement = Arrangement.spacedBy(Spacing.xs),
      ) {
        Text(
            medication.name,
            style = MaterialTheme.typography.titleMedium,
            color = if (ended) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
            modifier = Modifier.weight(1f).align(Alignment.CenterVertically),
        )
        if (status != null) {
          StatusChip(
              status,
              dayFormat,
              C.Tag.prescriptionDetailMedicationStatus(medication.id),
              Modifier.align(Alignment.CenterVertically),
          )
        }
      }
      fields.forEach { (label, lines) ->
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Field(stringResource(label), lines)
      }
    }
  }
}

/**
 * A [label] beside its value's [lines], the first in bold; above them when the label doesn't fit
 * its column (at a large font), so no word is cut.
 */
@Composable
private fun Field(label: String, lines: List<String>) {
  val content: @Composable () -> Unit = {
    Text(
        label,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Column {
      lines.forEachIndexed { index, line ->
        Text(
            line,
            style =
                if (index == 0) MaterialTheme.typography.titleSmall
                else MaterialTheme.typography.bodyMedium,
            color =
                if (index == 0) Color.Unspecified else MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
  // TalkBack reads the label with its value, in one stop
  Layout(
      content,
      Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(vertical = Spacing.md),
  ) { measurables, constraints ->
    val (labelPart, valuePart) = measurables
    val width = constraints.maxWidth
    val labelWidth = LABEL_WIDTH.roundToPx()
    val gap = Spacing.md.roundToPx()
    if (labelPart.maxIntrinsicWidth(Constraints.Infinity) <= labelWidth) {
      val labelPlaced = labelPart.measure(Constraints.fixedWidth(labelWidth))
      val valuePlaced = valuePart.measure(Constraints.fixedWidth(width - labelWidth - gap))
      layout(width, maxOf(labelPlaced.height, valuePlaced.height)) {
        labelPlaced.place(0, 0)
        valuePlaced.place(labelWidth + gap, 0)
      }
    } else {
      val labelPlaced = labelPart.measure(Constraints.fixedWidth(width))
      val valuePlaced = valuePart.measure(Constraints.fixedWidth(width))
      layout(width, labelPlaced.height + valuePlaced.height) {
        labelPlaced.place(0, 0)
        valuePlaced.place(0, labelPlaced.height)
      }
    }
  }
}

/** The heading of a part of the page, a little further from what comes before it. */
@Composable
private fun SectionHeading(text: String, modifier: Modifier = Modifier) {
  Text(
      text,
      style = MaterialTheme.typography.titleSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = modifier.padding(top = Spacing.sm).semantics { heading() },
  )
}

/** The patient's note, under its heading, on a card. */
@Composable
private fun NoteCard(note: String) {
  SectionHeading(stringResource(R.string.prescription_note_section))
  StoneCard(shape = MaterialTheme.shapes.medium) {
    Text(
        text = note,
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(Spacing.lg).testTag(C.Tag.prescription_detail_note),
    )
  }
}

/** Where the patient ticks the doses of the medications that are active. */
@Composable
private fun PlanningNote() {
  Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
    Icon(
        painterResource(R.drawable.ic_calendar),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(PLANNING_ICON),
    )
    Text(
        stringResource(R.string.prescription_detail_planning_note),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

/** The column of the fields' labels, as in Figma. */
private val LABEL_WIDTH = 108.dp

/** The calendar before the Planning note, as in Figma. */
private val PLANNING_ICON = 18.dp
