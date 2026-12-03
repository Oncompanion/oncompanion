// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.appointment

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.appointment.Appointment
import com.github.se.oncompanion.model.appointment.AppointmentType
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.AddedBy
import com.github.se.oncompanion.ui.common.DeleteConfirmationDialog
import com.github.se.oncompanion.ui.common.DeleteDialogTags
import com.github.se.oncompanion.ui.common.DeletePhase
import com.github.se.oncompanion.ui.common.DetailActionTags
import com.github.se.oncompanion.ui.common.DetailActions
import com.github.se.oncompanion.ui.common.DetailWithActions
import com.github.se.oncompanion.ui.common.EditedBy
import com.github.se.oncompanion.ui.common.LakeButton
import com.github.se.oncompanion.ui.common.LakeButtonStyle
import com.github.se.oncompanion.ui.common.MessageArea
import com.github.se.oncompanion.ui.common.NotSharedMessage
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import java.time.ZoneId

/** Connects appointment observation and confirmed deletion to the detail content. */
@Composable
fun AppointmentDetailScreen(
    viewModel: AppointmentDetailViewModel,
    onBack: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onDeleted: () -> Unit = onBack,
    caregiverOf: String? = null,
    onOpenSummary: (() -> Unit)? = null,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val lifecycle = LocalLifecycleOwner.current.lifecycle
  val leave by rememberUpdatedState(onDeleted)
  // Recollect the completed state on resume instead of losing completion while backgrounded.
  LaunchedEffect(viewModel, lifecycle) {
    lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
      viewModel.uiState.collect {
        if (it.delete == DeletePhase.DELETED && viewModel.canLeaveAfterDeletion()) leave()
      }
    }
  }
  AppointmentDetailContent(
      state,
      onBack,
      viewModel::retry,
      onEdit = onEdit,
      onDelete = viewModel::requestDelete,
      onConfirmDelete = viewModel::confirmDelete,
      onCancelDelete = viewModel::cancelDelete,
      caregiverOf = caregiverOf,
      onOpenSummary = onOpenSummary,
  )
}

/**
 * The appointment's recorded fields, with the saved reminder choice, without inferring an end time.
 *
 * @param caregiverOf the first name of the patient a caregiver follows, `null` for a patient
 * @param onOpenSummary opens the symptoms summary for this appointment, from a card shown only on
 *   the patient's own appointment
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppointmentDetailContent(
    state: AppointmentDetailUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    zoneId: ZoneId = ZoneId.systemDefault(),
    onEdit: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    onConfirmDelete: () -> Unit = {},
    onCancelDelete: () -> Unit = {},
    caregiverOf: String? = null,
    onOpenSummary: (() -> Unit)? = null,
) {
  Scaffold(
      modifier = Modifier.testTag(C.Tag.appointment_detail_screen),
      topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.appointment_detail)) },
            navigationIcon = {
              IconButton(onBack, Modifier.testTag(C.Tag.appointment_back)) {
                Icon(
                    painterResource(R.drawable.ic_arrow_back),
                    stringResource(R.string.appointment_back),
                )
              }
            },
        )
      },
  ) { padding ->
    when (state) {
      is AppointmentDetailUiState.Loaded ->
          DetailWithActions(
              showActions = state.canDelete && (onEdit != null || onDelete != null),
              contentTestTag = C.Tag.appointment_detail_content,
              modifier = Modifier.padding(padding),
              actions = {
                DetailActions(
                    editLabel = stringResource(R.string.appointment_detail_edit),
                    deleteLabel = stringResource(R.string.appointment_detail_delete),
                    onEdit = onEdit,
                    onDelete = onDelete,
                    tags =
                        DetailActionTags(
                            C.Tag.appointment_detail_edit_button,
                            C.Tag.appointment_detail_delete_button,
                        ),
                )
              },
          ) {
            // The summary is the patient's own: a caregiver has none to open here
            val summary =
                onOpenSummary
                    ?.takeIf { state.isOwn }
                    ?.let { open ->
                      @Composable { AppointmentSummaryItem(state.summaryCount, open) }
                    }
            AppointmentFields(
                state.appointment,
                zoneId,
                state.addedByName,
                state.editedByName,
                summary,
            )
          }
      else ->
          Column(Modifier.fillMaxSize().padding(padding)) {
            when (state) {
              AppointmentDetailUiState.Loading ->
                  CircularProgressIndicator(
                      Modifier.padding(16.dp).testTag(C.Tag.appointment_detail_loading)
                  )
              AppointmentDetailUiState.Unavailable ->
                  DetailFeedback(R.string.appointment_unavailable, onRetry)
              // The patient a caregiver follows doesn't share their planning (anymore)
              AppointmentDetailUiState.NotShared ->
                  MessageArea { NotSharedMessage(caregiverOf.orEmpty(), CarePermission.PLANNING) }
              else -> DetailFeedback(R.string.appointment_detail_failed, onRetry)
            }
          }
    }
  }
  if (state.isDeleteDialogShown) {
    // A caregiver deletes the patient's appointment: the dialog says whose it is
    DeleteConfirmationDialog(
        title =
            caregiverOf?.let { stringResource(R.string.appointment_delete_title_for, it) }
                ?: stringResource(R.string.appointment_delete_title),
        message =
            caregiverOf?.let { stringResource(R.string.appointment_delete_message_for, it) }
                ?: stringResource(R.string.appointment_delete_message),
        error = stringResource(R.string.appointment_delete_error),
        confirmLabel = stringResource(R.string.appointment_delete_confirm),
        cancelLabel = stringResource(R.string.appointment_delete_cancel),
        isDeleting = state.delete == DeletePhase.DELETING,
        hasError = state.delete == DeletePhase.FAILED,
        onConfirm = onConfirmDelete,
        onCancel = onCancelDelete,
        tags =
            DeleteDialogTags(
                C.Tag.appointment_delete_dialog,
                C.Tag.appointment_delete_confirm,
                C.Tag.appointment_delete_cancel,
                C.Tag.appointment_delete_error,
            ),
    )
  }
}

@Composable
private fun DetailFeedback(@StringRes message: Int, onRetry: () -> Unit) {
  Column(Modifier.padding(16.dp).testTag(C.Tag.appointment_detail_feedback)) {
    Text(stringResource(message))
    LakeButton(
        text = stringResource(R.string.appointment_detail_retry),
        onClick = onRetry,
        style = LakeButtonStyle.Text,
        modifier = Modifier.testTag(C.Tag.appointment_detail_retry),
    )
  }
}

@Composable
private fun AppointmentFields(
    appointment: Appointment,
    zoneId: ZoneId,
    addedByName: String?,
    editedByName: String?,
    summary: (@Composable () -> Unit)?,
) {
  val type =
      when (appointment.type) {
        AppointmentType.TREATMENT -> R.string.appointment_treatment
        AppointmentType.CONSULTATION -> R.string.appointment_consultation
        AppointmentType.OTHER -> R.string.appointment_other
      }
  Column(
      Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Text(
        stringResource(type),
        color = MaterialTheme.colorScheme.primary,
        style = MaterialTheme.typography.titleSmall,
    )
    Text(appointment.title, style = MaterialTheme.typography.headlineMedium)
    // An appointment a caregiver added for the patient says who did
    addedByName?.let { AddedBy(it) }
    // And who last edited it, if a caregiver did
    editedByName?.let { EditedBy(it) }
  }
  val start = appointment.scheduledAt.atZone(zoneId)
  val formats = displayDateTimeFormats()
  val dateTime = "${formats.date(start.toLocalDate())} · ${formats.time(start.toLocalTime())}"
  ListItem(
      headlineContent = { Text(dateTime) },
      supportingContent = { Text(stringResource(R.string.appointment_date_time)) },
      leadingContent = { Icon(painterResource(R.drawable.ic_schedule), null) },
  )
  ListItem(
      headlineContent = { Text(stringResource(appointment.reminder.labelResource())) },
      supportingContent = { Text(stringResource(R.string.appointment_reminder)) },
      leadingContent = { Icon(painterResource(R.drawable.ic_schedule), null) },
      modifier = Modifier.testTag(C.Tag.appointment_reminder_detail),
  )
  appointment.location
      ?.takeIf { it.isNotBlank() }
      ?.let { location ->
        ListItem(
            headlineContent = { Text(location) },
            supportingContent = { Text(stringResource(R.string.appointment_detail_location)) },
            leadingContent = { Icon(painterResource(R.drawable.ic_location), null) },
        )
      }
  // Between where the appointment is and its notes (design: M3, "Symptoms · Summary · Appointment
  // detail")
  summary?.invoke()
  appointment.notes
      ?.takeIf { it.isNotBlank() }
      ?.let { notes ->
        ListItem(
            headlineContent = { Text(notes) },
            supportingContent = { Text(stringResource(R.string.appointment_detail_notes)) },
        )
      }
}
