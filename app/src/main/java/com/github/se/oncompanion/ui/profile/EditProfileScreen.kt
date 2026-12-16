// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.profile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.hospital.HospitalRepositoryProvider
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.HospitalField
import com.github.se.oncompanion.ui.common.HospitalFieldContent
import com.github.se.oncompanion.ui.common.HospitalFieldUiState
import com.github.se.oncompanion.ui.common.HospitalFieldViewModel
import com.github.se.oncompanion.ui.common.LakeButton
import com.github.se.oncompanion.ui.common.LakeButtonStyle
import com.github.se.oncompanion.ui.common.LakeTextField
import com.github.se.oncompanion.ui.common.LakeTopAppBar
import com.github.se.oncompanion.ui.common.PaperLakeStatusBar
import com.github.se.oncompanion.ui.common.SavePhase
import com.github.se.oncompanion.ui.common.clearFocusOnTapOutside
import com.github.se.oncompanion.ui.common.isCompactHeight
import com.github.se.oncompanion.ui.onboarding.CancerTypeField
import com.github.se.oncompanion.ui.theme.Spacing
import java.time.LocalDate
import java.time.LocalTime

/** Owns no navigation controller: save and cancellation return through the host's callbacks. */
@Composable
fun EditProfileScreen(
    onBack: () -> Unit,
    onSaved: () -> Unit,
    viewModel: EditProfileViewModel = viewModel { EditProfileViewModel() },
    hospitalViewModel: HospitalFieldViewModel = viewModel { HospitalFieldViewModel() },
    hospitalSearchEnabled: Boolean = HospitalRepositoryProvider.isConfigured,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  LaunchedEffect(state.save) {
    if (state.save == SavePhase.SAVED) {
      viewModel.consumeSaved()
      onSaved()
    }
  }
  EditProfileContent(
      state = state,
      onBack = onBack,
      onRetry = viewModel::retry,
      onFirstNameChange = viewModel::onFirstNameChange,
      onFamilyNameChange = viewModel::onFamilyNameChange,
      onDateOfBirthChange = viewModel::onDateOfBirthChange,
      onDateOfBirthTyped = viewModel::onDateOfBirthTyped,
      onCancerTypeChange = viewModel::onCancerTypeChange,
      onHospitalChange = viewModel::onHospitalChange,
      hospitalField = {
        HospitalField(
            value = state.hospital,
            onValueChange = viewModel::onHospitalChange,
            viewModel = hospitalViewModel,
            onHospitalSelected = {},
            enabled = state.canEdit,
            searchEnabled = hospitalSearchEnabled,
        )
      },
      onSave = viewModel::saveProfile,
  )
}

/** Stateless form, including loading and failure states, testable without Firebase. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditProfileContent(
    state: EditProfileUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onFirstNameChange: (String) -> Unit,
    onFamilyNameChange: (String) -> Unit,
    onDateOfBirthChange: (LocalDate?) -> Unit,
    onDateOfBirthTyped: (String, LocalDate?) -> Unit,
    onCancerTypeChange: (String) -> Unit,
    onSave: () -> Unit,
    onHospitalChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    hospitalField: @Composable () -> Unit = {
      HospitalFieldContent(
          value = state.hospital,
          onValueChange = onHospitalChange,
          uiState = HospitalFieldUiState.Idle,
          onSearch = {},
          onHospitalSelected = {},
          enabled = state.canEdit,
          searchEnabled = false,
      )
    },
) {
  // Local writes finish immediately; keep toolbar, Cancel and system Back consistent in flight.
  BackHandler { if (state.save != SavePhase.SAVING) onBack() }
  // Use the space above the keyboard: fixed controls can crowd out a large-text field
  // even when the full portrait window is tall.
  val topBarScrolls = isCompactHeight(excludeIme = true) && state.status == EditProfileStatus.READY
  val openedAt = remember { LocalTime.now() }
  val scrollState = rememberScrollState()
  Scaffold(
      // Keeps the form and its actions above the keyboard (the activity is adjustResize).
      modifier = modifier.clearFocusOnTapOutside().testTag(C.Tag.edit_profile_screen).imePadding(),
      topBar = {
        if (topBarScrolls) PaperLakeStatusBar(openedAt)
        else EditProfileTopBar(state, onBack, openedAt)
      },
  ) { padding ->
    if (state.status == EditProfileStatus.READY) {
      Column(
          modifier =
              Modifier.fillMaxSize()
                  .padding(padding)
                  .then(if (topBarScrolls) Modifier.verticalScroll(scrollState) else Modifier)
      ) {
        // The Scaffold already keeps the content clear of the status bar
        if (topBarScrolls) EditProfileTopBar(state, onBack, openedAt, WindowInsets(0))
        Column(
            modifier =
                (if (topBarScrolls) Modifier else Modifier.weight(1f).verticalScroll(scrollState))
                    .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
          val missing = state.firstName.isBlank()
          LakeTextField(
              value = state.firstName,
              onValueChange = onFirstNameChange,
              enabled = state.canEdit,
              label = { Text(stringResource(R.string.onboarding_first_name)) },
              supportingText = {
                Text(
                    stringResource(
                        if (missing) R.string.onboarding_first_name_missing
                        else R.string.onboarding_required
                    )
                )
              },
              isError = missing,
              singleLine = true,
              keyboardOptions =
                  KeyboardOptions(
                      capitalization = KeyboardCapitalization.Words,
                      imeAction = ImeAction.Next,
                  ),
              modifier = Modifier.fillMaxWidth().testTag(C.Tag.edit_profile_first_name),
          )
          LakeTextField(
              value = state.familyName,
              onValueChange = onFamilyNameChange,
              enabled = state.canEdit,
              label = { Text(stringResource(R.string.profile_family_name)) },
              singleLine = true,
              keyboardOptions =
                  KeyboardOptions(
                      capitalization = KeyboardCapitalization.Words,
                      imeAction = ImeAction.Next,
                  ),
              modifier = Modifier.fillMaxWidth().testTag(C.Tag.edit_profile_family_name),
          )
          DateOfBirthField(
              date = state.dateOfBirth,
              typed = state.dateOfBirthTyped,
              enabled = state.canEdit,
              today = state.today,
              onDateChange = onDateOfBirthChange,
              onTyped = onDateOfBirthTyped,
          )
          // A caregiver is asked neither the cancer type nor the hospital, as in onboarding
          if (state.isPatient) {
            CancerTypeField(
                value = state.cancerType,
                onValueChange = onCancerTypeChange,
                enabled = state.canEdit,
                modifier = Modifier.fillMaxWidth(),
            )
            // The provider enables explicit search only after a trusted proxy endpoint is
            // configured.
            hospitalField()
          }
          if (state.saveFailed) {
            Text(
                stringResource(R.string.edit_profile_save_failed),
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag(C.Tag.edit_profile_save_error),
            )
          }
        }
        Column(
            Modifier.fillMaxWidth()
                .padding(
                    start = Spacing.lg,
                    end = Spacing.lg,
                    top = Spacing.md,
                    bottom = Spacing.xl,
                ),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
          LakeButton(
              text = stringResource(R.string.edit_profile_save),
              onClick = onSave,
              enabled = state.canSave,
              isWorking = state.save == SavePhase.SAVING,
              workingTestTag = C.Tag.edit_profile_saving,
              modifier = Modifier.fillMaxWidth().testTag(C.Tag.edit_profile_save),
          )
          LakeButton(
              text = stringResource(R.string.edit_profile_cancel),
              onClick = onBack,
              style = LakeButtonStyle.Text,
              enabled = state.save != SavePhase.SAVING,
              modifier = Modifier.fillMaxWidth().testTag(C.Tag.edit_profile_cancel),
          )
        }
      }
    } else {
      Box(
          Modifier.fillMaxSize().padding(padding).padding(Spacing.xl),
          contentAlignment = Alignment.Center,
      ) {
        when (state.status) {
          EditProfileStatus.LOADING ->
              CircularProgressIndicator(Modifier.testTag(C.Tag.edit_profile_loading))
          EditProfileStatus.SIGNED_OUT ->
              Text(
                  stringResource(R.string.profile_signed_out),
                  Modifier.testTag(C.Tag.edit_profile_unavailable),
              )
          EditProfileStatus.MISSING_PROFILE ->
              Text(
                  stringResource(R.string.profile_missing),
                  Modifier.testTag(C.Tag.edit_profile_unavailable),
              )
          EditProfileStatus.ERROR ->
              Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    stringResource(R.string.profile_error),
                    Modifier.testTag(C.Tag.edit_profile_load_error),
                )
                LakeButton(
                    text = stringResource(R.string.profile_retry),
                    onClick = onRetry,
                    modifier = Modifier.testTag(C.Tag.edit_profile_retry),
                )
              }
          EditProfileStatus.READY -> Unit
        }
      }
    }
  }
}

/** The title and the back arrow, which is disabled while the profile is being saved. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditProfileTopBar(
    state: EditProfileUiState,
    onBack: () -> Unit,
    time: LocalTime,
    windowInsets: WindowInsets = TopAppBarDefaults.windowInsets,
) {
  LakeTopAppBar(
      time = time,
      modifier = Modifier.testTag(C.Tag.edit_profile_top_bar),
      title = stringResource(R.string.edit_profile_title),
      navigationIcon = {
        IconButton(
            onClick = onBack,
            enabled = state.save != SavePhase.SAVING,
            modifier = Modifier.testTag(C.Tag.edit_profile_back),
        ) {
          Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.profile_back))
        }
      },
      windowInsets = windowInsets,
  )
}
