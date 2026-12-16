// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.prescription

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.Chip
import com.github.se.oncompanion.ui.common.DetailWithActions
import com.github.se.oncompanion.ui.common.Dock
import com.github.se.oncompanion.ui.common.LakeButton
import com.github.se.oncompanion.ui.common.LakeButtonStyle
import com.github.se.oncompanion.ui.common.LakeMessageState
import com.github.se.oncompanion.ui.common.LakeTopAppBar
import com.github.se.oncompanion.ui.common.MessageArea
import com.github.se.oncompanion.ui.common.NotSharedMessage
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import com.github.se.oncompanion.ui.common.rememberDayFormatter
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.lakeColors

/** Collects the live medication detail and exposes navigation through callbacks only. */
@Composable
fun MedicationDetailScreen(
    viewModel: MedicationDetailViewModel,
    onBack: () -> Unit,
    onViewPrescription: (String) -> Unit,
    caregiverOf: String? = null,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  // While the page is on screen, keeps where the medication is right, also across midnight
  LifecycleResumeEffect(viewModel) {
    val following = viewModel.followToday()
    onPauseOrDispose { following.cancel() }
  }
  MedicationDetailContent(state, onBack, viewModel::retry, onViewPrescription, caregiverOf)
}

/**
 * One recorded medication (design: M3, "List and detail · Medication" and "· Medication · Not
 * confirmed"): its card as on the prescription detail, with the prescription it is on, and View
 * prescription in the dock.
 *
 * @param onRetry reads the medication again after an error
 * @param onViewPrescription opens the prescription, given its id
 * @param caregiverOf the first name of the patient a caregiver follows, `null` for a patient
 */
@Composable
fun MedicationDetailContent(
    state: MedicationDetailUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onViewPrescription: (String) -> Unit,
    caregiverOf: String? = null,
) {
  Scaffold(
      modifier = Modifier.testTag(C.Tag.medication_detail_screen),
      // The card sits on the stone page, as on the prescription detail
      containerColor = MaterialTheme.lakeColors.stone.page,
      contentColor = MaterialTheme.colorScheme.onSurface,
      // The dock keeps clear of the system's navigation at the bottom itself; without it, the
      // page does
      contentWindowInsets =
          if (state is MedicationDetailUiState.Loaded)
              WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
          else WindowInsets.safeDrawing,
      topBar = {
        LakeTopAppBar(
            title = stringResource(R.string.medication_detail_title),
            navigationIcon = {
              IconButton(onBack, Modifier.testTag(C.Tag.medication_detail_back)) {
                Icon(
                    painterResource(R.drawable.ic_arrow_back),
                    stringResource(R.string.prescription_detail_back),
                )
              }
            },
        )
      },
  ) { padding ->
    Box(Modifier.fillMaxSize().padding(padding)) {
      when (state) {
        is MedicationDetailUiState.Loaded ->
            DetailWithActions(
                showActions = true,
                contentTestTag = C.Tag.medication_detail_content,
                actions = { ViewPrescriptionDock { onViewPrescription(state.prescription.id) } },
            ) {
              MedicationDetail(state)
            }
        MedicationDetailUiState.Loading ->
            CircularProgressIndicator(
                Modifier.align(Alignment.Center).testTag(C.Tag.medication_detail_loading)
            )
        MedicationDetailUiState.NotShared ->
            MessageArea { NotSharedMessage(caregiverOf.orEmpty(), CarePermission.PRESCRIPTIONS) }
        else -> {
          val error = state == MedicationDetailUiState.Error
          MessageArea(Modifier.testTag(C.Tag.medication_detail_feedback)) {
            LakeMessageState(
                title =
                    stringResource(
                        if (error) R.string.medication_detail_error
                        else R.string.medication_detail_unavailable
                    ),
                message =
                    stringResource(
                        if (error) R.string.medication_detail_error_hint
                        else R.string.medication_detail_unavailable_hint
                    ),
                actionLabel =
                    if (error) stringResource(R.string.prescription_detail_retry) else null,
                onAction = onRetry,
                actionTestTag = C.Tag.medication_detail_retry,
            )
          }
        }
      }
    }
  }
}

/** View prescription, alone in the dock. */
@Composable
private fun ViewPrescriptionDock(onView: () -> Unit) {
  Dock(C.Tag.medication_detail_dock, WindowInsetsSides.Bottom) {
    LakeButton(
        text = stringResource(R.string.medication_detail_view_prescription),
        onClick = onView,
        style = LakeButtonStyle.Tonal,
        modifier = it.fillMaxWidth().testTag(C.Tag.medication_detail_prescription),
    )
  }
}

/**
 * The medication's card: where it is today, or that its prescription isn't confirmed, its fields,
 * then the prescription it is on and who added it.
 */
@Composable
private fun MedicationDetail(state: MedicationDetailUiState.Loaded) {
  val dayFormat = rememberDayFormatter("MMMd")
  val formats = displayDateTimeFormats()
  val prescription = state.prescription
  val status = state.medication.statusOn(state.today)
  val separator = stringResource(R.string.prescription_detail_separator)
  val prescribed =
      listOfNotNull(
              prescription.prescriber,
              formats.date(prescription.prescribedOn),
          )
          .joinToString(separator)
  val addedBy = prescription.addedByName?.let { stringResource(R.string.symptom_added_by, it) }
  MedicationCard(
      state.medication,
      ended = status is MedicationStatus.Completed,
      dayFormat = dayFormat,
      modifier =
          Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md)
              .testTag(C.Tag.medication_detail_card),
      moreFields =
          listOf(
              stringResource(R.string.medication_detail_prescription) to
                  listOfNotNull(prescribed, addedBy)
          ),
      chip = { modifier ->
        // While the patient hasn't confirmed it, that matters more than where it is
        if (!prescription.isConfirmed)
            Chip(
                stringResource(R.string.medication_detail_pending),
                container = MaterialTheme.lakeColors.stone.chip,
                content = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = modifier,
                testTag = C.Tag.medication_detail_status,
            )
        else StatusChip(status, dayFormat, C.Tag.medication_detail_status, modifier)
      },
  )
}
