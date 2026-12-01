// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.prescription

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FabPosition
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.medication.PrescriptionConfirmation
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.AddedBy
import com.github.se.oncompanion.ui.common.LakeMessageState
import com.github.se.oncompanion.ui.common.MessageArea
import com.github.se.oncompanion.ui.common.NotSharedMessage
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import com.github.se.oncompanion.ui.theme.Spacing

/**
 * The prescriptions list (design: M3, "List and detail · List · Added by a caregiver"): the user's
 * prescriptions, most recently prescribed first, each with the names of its medications, who
 * prescribed it and its date. It is the patient's Prescriptions tab; a caregiver opens it from the
 * Overview.
 *
 * @param onBack returns to the previous screen; `null` on the patient's tab, which has no back
 *   arrow
 * @param onAdd opens the prescription form
 * @param onScan starts scanning a prescription
 * @param onOpen opens the detail of the prescription with the given ID
 * @param caregiverOf the first name of the patient a caregiver follows, `null` for a patient
 * @param onReview opens the review of a prescription a caregiver added, for the patient to confirm
 *   or reject it
 * @param bottomBar the bottom navigation bar on the patient's tab, empty otherwise
 */
@Composable
fun PrescriptionsScreen(
    viewModel: PrescriptionsViewModel,
    onBack: (() -> Unit)?,
    onAdd: () -> Unit,
    onScan: () -> Unit,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
    caregiverOf: String? = null,
    onReview: (String) -> Unit = onOpen,
    bottomBar: @Composable () -> Unit = {},
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  // While the list is on screen: keeps "This month" right (refreshed when it comes back, then at
  // each midnight), and marks the patient's notifications about what it lists seen
  LifecycleResumeEffect(viewModel) {
    val following = viewModel.followToday()
    val marking = viewModel.markSeenWhileShown()
    onPauseOrDispose {
      following.cancel()
      marking.cancel()
    }
  }
  PrescriptionsContent(
      uiState = uiState,
      onBack = onBack,
      onAdd = onAdd,
      onScan = onScan,
      onRetry = viewModel::load,
      onOpen = onOpen,
      modifier = modifier,
      caregiverOf = caregiverOf,
      onReview = onReview,
      onDismiss = viewModel::dismiss,
      bottomBar = bottomBar,
  )
}

/**
 * Stateless content of the prescriptions list, so each state can be tested without a ViewModel.
 *
 * @param onBack returns to the previous screen; `null` on the patient's tab, which has no back
 *   arrow
 * @param onAdd opens the prescription form
 * @param onScan starts scanning a prescription
 * @param onRetry reloads the prescriptions after an error
 * @param onOpen opens the detail of the prescription with the given ID
 * @param caregiverOf the first name of the patient a caregiver follows, `null` for a patient
 * @param onReview opens the review of a prescription a caregiver added, for the patient
 * @param onDismiss closes the state of a prescription the caregiver added, once decided
 * @param bottomBar the bottom navigation bar on the patient's tab, empty by default
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrescriptionsContent(
    uiState: PrescriptionsUiState,
    onBack: (() -> Unit)?,
    onAdd: () -> Unit,
    onScan: () -> Unit,
    onRetry: () -> Unit,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
    caregiverOf: String? = null,
    onReview: (String) -> Unit = onOpen,
    onDismiss: (String) -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
) {
  Scaffold(
      modifier = modifier.testTag(C.Tag.prescriptions_screen),
      topBar = {
        TopAppBar(
            title = {
              Text(
                  caregiverOf?.let { stringResource(R.string.prescriptions_list_title_for, it) }
                      ?: stringResource(R.string.prescriptions_list_title)
              )
            },
            navigationIcon = {
              if (onBack != null) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag(C.Tag.prescriptions_back_button),
                ) {
                  Icon(
                      painter = painterResource(R.drawable.ic_arrow_back),
                      contentDescription = stringResource(R.string.prescriptions_back),
                  )
                }
              }
            },
        )
      },
      bottomBar = bottomBar,
      // In every state: saving a prescription works whatever the list could load. Only the patient
      // adds their prescriptions
      floatingActionButton = { if (uiState.canAdd) AddButtons(onAdd = onAdd, onScan = onScan) },
      floatingActionButtonPosition = FabPosition.Center,
  ) { innerPadding ->
    // Room is kept at the bottom only for buttons that are shown
    val buttonRoom = if (uiState.canAdd) BUTTON_ROOM else 0.dp
    Box(Modifier.fillMaxSize().padding(innerPadding)) {
      when (uiState.load) {
        PrescriptionsLoad.LOADING ->
            CircularProgressIndicator(
                Modifier.align(Alignment.Center).testTag(C.Tag.prescriptions_loading)
            )
        PrescriptionsLoad.FAILED -> ErrorState(caregiverOf, buttonRoom, onRetry)
        PrescriptionsLoad.NOT_SIGNED_IN ->
            MessageArea(Modifier.testTag(C.Tag.prescriptions_no_access)) { SignedOutMessage() }
        PrescriptionsLoad.NO_ACCESS ->
            MessageArea(Modifier.testTag(C.Tag.prescriptions_no_access)) {
              NoAccessMessage(caregiverOf)
            }
        // The patient a caregiver follows doesn't share their prescriptions
        PrescriptionsLoad.NOT_SHARED ->
            // Without the name, the caregiver was just removed and leaves for Whose care?
            if (caregiverOf == null)
                MessageArea(Modifier.testTag(C.Tag.prescriptions_no_access)) {
                  NoAccessMessage(caregiverOf = null)
                }
            else
                NotSharedMessage(
                    caregiverOf,
                    CarePermission.PRESCRIPTIONS,
                    Modifier.align(Alignment.Center),
                )
        PrescriptionsLoad.SHOWN ->
            if (uiState.prescriptions.isEmpty()) EmptyState(caregiverOf, buttonRoom)
            else
                PrescriptionList(
                    uiState,
                    caregiverOf = caregiverOf,
                    buttonRoom = buttonRoom,
                    onOpen = onOpen,
                    onReview = onReview,
                    onDismiss = onDismiss,
                )
      }
    }
  }
}

/** The two ways to add a prescription, side by side and sharing the width. */
@Composable
private fun AddButtons(onAdd: () -> Unit, onScan: () -> Unit) {
  Row(
      // With the Scaffold's own spacing, the buttons sit 24dp above the bottom
      modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    AddButton(
        label = stringResource(R.string.prescriptions_enter_manually),
        icon = rememberVectorPainter(Icons.Filled.Edit),
        onClick = onAdd,
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.weight(1f).testTag(C.Tag.prescriptions_enter_manually_button),
    )
    AddButton(
        label = stringResource(R.string.prescriptions_scan),
        icon = painterResource(R.drawable.ic_document_scanner),
        onClick = onScan,
        containerColor = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.weight(1f).testTag(C.Tag.prescriptions_scan_button),
    )
  }
}

@Composable
private fun AddButton(
    label: String,
    icon: Painter,
    onClick: () -> Unit,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
) {
  ExtendedFloatingActionButton(
      text = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
      // Material hides the text from screen readers, so the icon carries the label
      icon = { Icon(icon, contentDescription = label) },
      onClick = onClick,
      containerColor = containerColor,
      contentColor = contentColor,
      modifier = modifier,
  )
}

/**
 * The groups, each under its subheader; a group with nothing in it shows no subheader. Those
 * waiting for the patient come first: "Added by a caregiver" for the patient, "Added by you" for
 * the caregiver who added them ([isCaregiver]).
 */
@Composable
private fun PrescriptionList(
    uiState: PrescriptionsUiState,
    caregiverOf: String?,
    buttonRoom: Dp,
    onOpen: (String) -> Unit,
    onReview: (String) -> Unit,
    onDismiss: (String) -> Unit,
) {
  val waiting = uiState.waiting
  val thisMonth = uiState.thisMonth
  val earlier = uiState.earlier
  LazyColumn(
      modifier = Modifier.fillMaxSize().testTag(C.Tag.prescriptions_list),
      // Room for the buttons, so they never hide the last prescription
      contentPadding = PaddingValues(bottom = buttonRoom),
  ) {
    if (waiting.isNotEmpty()) {
      item(key = C.Tag.prescriptions_waiting_header) {
        Subheader(
            stringResource(
                if (caregiverOf != null) R.string.prescriptions_added_by_you
                else R.string.prescriptions_added_by_a_caregiver
            ),
            C.Tag.prescriptions_waiting_header,
        )
      }
      // The patient reviews each on a Dawn card: tapping it opens the review
      items(waiting, key = { it.id }) {
        if (caregiverOf != null) AddedByYouItem(it, caregiverOf, onOpen, onDismiss)
        else PrescriptionItem(it, onReview, toReview = true)
      }
    }
    if (thisMonth.isNotEmpty()) {
      item(key = C.Tag.prescriptions_this_month_header) {
        Subheader(
            stringResource(R.string.prescriptions_this_month),
            C.Tag.prescriptions_this_month_header,
        )
      }
      items(thisMonth, key = { it.id }) { PrescriptionItem(it, onOpen) }
    }
    if (earlier.isNotEmpty()) {
      item(key = C.Tag.prescriptions_earlier_header) {
        Subheader(
            stringResource(R.string.prescriptions_earlier),
            C.Tag.prescriptions_earlier_header,
        )
      }
      items(earlier, key = { it.id }) { PrescriptionItem(it, onOpen) }
    }
  }
}

@Composable
private fun Subheader(text: String, testTag: String) {
  Text(
      text = text,
      style = MaterialTheme.typography.titleSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier =
          Modifier.fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 8.dp)
              .semantics { heading() }
              .testTag(testTag),
  )
}

/**
 * One prescription: the names of its medications, then who prescribed it and when ("Dr. Martin · 29
 * Sep 2026"), or the date alone when the prescriber wasn't entered. One the patient has [toReview]
 * is on a Dawn card (`secondaryContainer`), the color of what the app wants checked.
 */
@Composable
private fun PrescriptionItem(
    prescription: Prescription,
    onOpen: ((String) -> Unit)?,
    toReview: Boolean = false,
    state: String? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
  val date = displayDateTimeFormats().date(prescription.prescribedOn)
  val prescribedBy = prescription.prescribedBy?.trim().orEmpty()
  ListItem(
      headlineContent = {
        Text(
            text = prescription.medications.joinToString(", ") { it.name },
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
      },
      supportingContent = {
        Column {
          Text(
              if (prescribedBy.isEmpty()) date
              else stringResource(R.string.prescriptions_item_supporting, prescribedBy, date)
          )
          // The caregiver who added it sees where it is; others see who added it, and whether the
          // patient confirmed it
          if (state != null) Text(state, color = MaterialTheme.colorScheme.secondary)
          else prescription.addedByName?.let { AddedBy(it, isConfirmed = prescription.isConfirmed) }
        }
      },
      colors =
          if (toReview)
              ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
          else ListItemDefaults.colors(),
      modifier =
          (if (toReview)
                  Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs)
                      .clip(MaterialTheme.shapes.medium)
              else Modifier)
              .then(
                  if (onOpen != null) Modifier.clickable { onOpen(prescription.id) } else Modifier
              )
              .testTag(C.Tag.prescriptionsItem(prescription.id)),
      trailingContent = trailing,
  )
}

/**
 * A prescription the caregiver added, under "Added by you": where it is for [patient] ("Waiting for
 * Anne", "Accepted by Anne", "Rejected by Anne"), and once decided a close button ([onDismiss]). A
 * rejected one has no detail to open.
 */
@Composable
private fun AddedByYouItem(
    prescription: Prescription,
    patient: String,
    onOpen: (String) -> Unit,
    onDismiss: (String) -> Unit,
) {
  val confirmation = prescription.confirmation
  val state =
      stringResource(
          when (confirmation) {
            PrescriptionConfirmation.PENDING -> R.string.prescriptions_waiting_for
            PrescriptionConfirmation.CONFIRMED -> R.string.prescriptions_accepted_by
            PrescriptionConfirmation.REJECTED -> R.string.prescriptions_rejected_by
          },
          patient,
      )
  PrescriptionItem(
      prescription,
      onOpen.takeIf { confirmation != PrescriptionConfirmation.REJECTED },
      state = state,
      trailing =
          if (confirmation == PrescriptionConfirmation.PENDING) null
          else {
            {
              IconButton(
                  onClick = { onDismiss(prescription.id) },
                  modifier = Modifier.testTag(C.Tag.prescriptionsDismiss(prescription.id)),
              ) {
                Icon(
                    Icons.Default.Close,
                    contentDescription = stringResource(R.string.prescriptions_dismiss),
                )
              }
            }
          },
  )
}

/**
 * Design: M3, "List and detail · Empty". For a caregiver, the hint uses the patient's first name
 * ([caregiverOf]) instead of saying how to add one: if the patient lets them add, the add buttons
 * still show.
 */
@Composable
private fun EmptyState(caregiverOf: String?, buttonRoom: Dp) {
  MessageArea(Modifier.padding(bottom = buttonRoom).testTag(C.Tag.prescriptions_empty)) {
    Column(
        Modifier.padding(Spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
      Icon(
          painter = painterResource(R.drawable.ic_prescriptions),
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(48.dp),
      )
      Text(
          text = stringResource(R.string.prescriptions_empty_title),
          style = MaterialTheme.typography.titleLarge,
          textAlign = TextAlign.Center,
      )
      Text(
          text =
              caregiverOf?.let { stringResource(R.string.prescriptions_empty_hint_for, it) }
                  ?: stringResource(R.string.prescriptions_empty_hint),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
      )
    }
  }
}

/** The list couldn't be loaded: whose it is, and a way to retry. */
@Composable
private fun ErrorState(caregiverOf: String?, buttonRoom: Dp, onRetry: () -> Unit) {
  MessageArea(Modifier.padding(bottom = buttonRoom).testTag(C.Tag.prescriptions_error)) {
    LakeMessageState(
        title =
            caregiverOf?.let { stringResource(R.string.prescriptions_error_title_for, it) }
                ?: stringResource(R.string.prescriptions_error_title),
        message = stringResource(R.string.prescriptions_error_hint),
        actionLabel = stringResource(R.string.prescriptions_retry),
        onAction = onRetry,
        actionTestTag = C.Tag.prescriptions_retry_button,
    )
  }
}

/** Height kept free at the bottom for the floating buttons (56dp high, 24dp above the bottom). */
private val BUTTON_ROOM = 88.dp
