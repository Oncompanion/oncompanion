// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.profile

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.auth.GoogleCredentialProvider
import com.github.se.oncompanion.ui.auth.SignOutDialog
import com.github.se.oncompanion.ui.auth.rememberGoogleCredentialProvider
import com.github.se.oncompanion.ui.common.BoatTone
import com.github.se.oncompanion.ui.common.LakeButton
import com.github.se.oncompanion.ui.common.LakeButtonStyle
import com.github.se.oncompanion.ui.common.LakeMessageState
import com.github.se.oncompanion.ui.common.LakeTopAppBar
import com.github.se.oncompanion.ui.common.MemberBoat
import com.github.se.oncompanion.ui.common.MessageArea
import com.github.se.oncompanion.ui.common.PaperLakeStatusBar
import com.github.se.oncompanion.ui.common.isCompactHeight
import com.github.se.oncompanion.ui.common.rememberAppDateFormatter
import com.github.se.oncompanion.ui.onboarding.cancerTypeText
import com.github.se.oncompanion.ui.theme.Spacing
import java.time.LocalTime
import java.time.ZoneId

private val memberSinceFormatter
  @Composable get() = rememberAppDateFormatter("MMM yyyy")

/** Profile screen backed by the currently signed-in user's profile. */
@Composable
fun ProfileScreen(
    onBack: () -> Unit,
    onSignedOut: () -> Unit,
    onEdit: () -> Unit,
    onSettings: (Role) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ProfileViewModel = viewModel { ProfileViewModel() },
    credentialProvider: GoogleCredentialProvider = rememberGoogleCredentialProvider(),
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  LaunchedEffect(uiState == ProfileUiState.SignOutComplete) {
    if (uiState == ProfileUiState.SignOutComplete) onSignedOut()
  }
  ProfileContent(
      uiState = uiState,
      onBack = onBack,
      onRetry = viewModel::retry,
      onSignOut = viewModel::requestSignOut,
      onCancelSignOut = viewModel::cancelSignOut,
      onConfirmSignOut = {
        viewModel.confirmSignOut { credentialProvider.clearCredentialState(context) }
      },
      onEdit = onEdit,
      onSettings = onSettings,
      modifier = modifier,
  )
}

/** Stateless Profile screen content, so every state can be tested without Firebase. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileContent(
    uiState: ProfileUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onSignOut: () -> Unit,
    onCancelSignOut: () -> Unit,
    onConfirmSignOut: () -> Unit,
    onEdit: () -> Unit,
    onSettings: (Role) -> Unit,
    modifier: Modifier = Modifier,
) {
  val confirmation = uiState as? ProfileUiState.ConfirmingSignOut
  val profile =
      if (confirmation?.isSigningOut == true) ProfileUiState.Loading
      else confirmation?.profile ?: uiState
  val signingOut = confirmation?.isSigningOut == true
  // Credential cleanup may suspend after Firebase sign-out; Back must not reveal the old session.
  BackHandler(enabled = signingOut) {}
  // All dialog dismissals keep the session; completion is owned by the ViewModel.
  if (confirmation != null) {
    SignOutDialog(
        pendingChanges = confirmation.pendingChanges,
        failed = confirmation.failed,
        signingOut = signingOut,
        onConfirm = onConfirmSignOut,
        onCancel = onCancelSignOut,
    )
  }
  val compact = isCompactHeight()
  val bodyModifier = if (compact) Modifier.fillMaxWidth() else Modifier.fillMaxSize()
  val openedAt = remember { LocalTime.now() }
  Scaffold(
      modifier = modifier.testTag(C.Tag.profile_screen),
      topBar = {
        if (compact) PaperLakeStatusBar(openedAt) else ProfileTopBar(onBack, signingOut, openedAt)
      },
  ) { innerPadding ->
    // On short windows the toolbar, details and actions share one scroll, as in Edit Profile.
    Column(
        Modifier.fillMaxSize()
            .padding(innerPadding)
            .then(if (compact) Modifier.verticalScroll(rememberScrollState()) else Modifier)
    ) {
      if (compact) ProfileTopBar(onBack, signingOut, openedAt, WindowInsets(0))
      Box(if (compact) Modifier.fillMaxWidth() else Modifier.weight(1f)) {
        when (profile) {
          ProfileUiState.Loading -> ProfileLoading(modifier = bodyModifier)
          ProfileUiState.SignedOut ->
              ProfileMessage(
                  message = stringResource(R.string.profile_signed_out),
                  testTag = C.Tag.profile_signed_out,
                  modifier = bodyModifier,
              )
          ProfileUiState.MissingProfile ->
              ProfileMessage(
                  message = stringResource(R.string.profile_missing),
                  testTag = C.Tag.profile_missing,
                  modifier = bodyModifier,
              )
          // The compact screen already scrolls, so a nested MessageArea would have unbounded
          // height.
          ProfileUiState.Error ->
              if (compact) ProfileError(onRetry) else MessageArea { ProfileError(onRetry) }
          is ProfileUiState.Loaded ->
              ProfileDetailsContent(
                  details = profile.details,
                  onSettings = onSettings,
                  scrollable = !compact,
                  modifier = bodyModifier,
              )
          is ProfileUiState.ConfirmingSignOut,
          ProfileUiState.SignOutComplete -> Unit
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
        if (profile is ProfileUiState.Loaded) {
          LakeButton(
              text = stringResource(R.string.edit_profile_title),
              onClick = onEdit,
              enabled = !signingOut,
              modifier = Modifier.fillMaxWidth().testTag(C.Tag.profile_edit),
          )
        }
        if (profile != ProfileUiState.SignedOut && profile != ProfileUiState.SignOutComplete) {
          LakeButton(
              text = stringResource(R.string.profile_sign_out),
              onClick = onSignOut,
              style = LakeButtonStyle.Text,
              enabled = !signingOut,
              modifier = Modifier.fillMaxWidth().testTag(C.Tag.profile_sign_out),
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProfileTopBar(
    onBack: () -> Unit,
    signingOut: Boolean,
    time: LocalTime,
    insets: WindowInsets = TopAppBarDefaults.windowInsets,
) {
  LakeTopAppBar(
      time = time,
      modifier = Modifier.testTag(C.Tag.profile_top_bar),
      windowInsets = insets,
      title = stringResource(R.string.profile_screen_title),
      navigationIcon = {
        IconButton(
            onClick = onBack,
            enabled = !signingOut,
            modifier = Modifier.testTag(C.Tag.profile_back),
        ) {
          Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = stringResource(R.string.profile_back),
          )
        }
      },
  )
}

@Composable
private fun ProfileDetailsContent(
    details: ProfileDetails,
    onSettings: (Role) -> Unit,
    modifier: Modifier = Modifier,
    scrollable: Boolean = true,
) {
  Column(
      modifier =
          modifier
              .then(if (scrollable) Modifier.verticalScroll(rememberScrollState()) else Modifier)
              .padding(horizontal = Spacing.lg, vertical = Spacing.md),
      verticalArrangement = Arrangement.spacedBy(Spacing.md),
  ) {
    Row(
        modifier = Modifier.fillMaxWidth().testTag(C.Tag.profile_header),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      MemberBoat(details.firstName, BoatTone.DAWN, Modifier.testTag(C.Tag.profile_initial))
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
        val memberLabel =
            details.memberSince?.let {
              stringResource(
                  R.string.profile_member_since,
                  memberSinceFormatter.format(it.atZone(ZoneId.systemDefault())),
              )
            } ?: stringResource(R.string.profile_member)
        Text(
            text =
                listOfNotNull(details.firstName, details.familyName?.takeIf(String::isNotBlank))
                    .joinToString(" "),
            style = MaterialTheme.typography.headlineSmall,
            modifier = Modifier.testTag(C.Tag.profile_name),
        )
        Text(
            text = memberLabel,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag(C.Tag.profile_member_since),
        )
      }
    }

    Column(
        modifier = Modifier.fillMaxWidth().testTag(C.Tag.profile_information),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
      Text(
          text = stringResource(R.string.profile_personal_information),
          style = MaterialTheme.typography.titleMedium,
      )
      Surface(
          modifier = Modifier.testTag(C.Tag.profile_information_card),
          shape = MaterialTheme.shapes.large,
          color = MaterialTheme.colorScheme.surfaceContainerLowest,
      ) {
        Column(Modifier.padding(vertical = Spacing.xxs)) {
          ProfileField(
              label = stringResource(R.string.profile_first_name),
              value = details.firstName,
              testTag = C.Tag.profile_first_name,
              divider = false,
          )
          details.familyName?.takeIf(String::isNotBlank)?.let { familyName ->
            ProfileField(
                label = stringResource(R.string.profile_family_name),
                value = familyName,
                testTag = C.Tag.profile_family_name,
            )
          }
          details.dateOfBirth?.let { dateOfBirth ->
            ProfileField(
                label = stringResource(R.string.profile_date_of_birth),
                value = dateOfBirthText(dateOfBirth),
                testTag = C.Tag.profile_date_of_birth,
            )
          }
          details.email?.takeIf(String::isNotBlank)?.let { email ->
            ProfileField(
                label = stringResource(R.string.profile_email),
                value = email,
                testTag = C.Tag.profile_email,
            )
          }
          details.hospital?.takeIf(String::isNotBlank)?.let { hospital ->
            ProfileField(
                label = stringResource(R.string.profile_hospital),
                value = hospital,
                testTag = C.Tag.profile_hospital,
            )
          }
          details.cancerType?.takeIf(String::isNotBlank)?.let { cancerType ->
            ProfileField(
                label = stringResource(R.string.cancer_type_label),
                value = cancerTypeText(cancerType),
                testTag = C.Tag.profile_cancer_type,
            )
          }
        }
      }
    }

    Surface(
        onClick = { onSettings(details.role) },
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
        modifier =
            Modifier.fillMaxWidth().padding(top = Spacing.md).testTag(C.Tag.profile_settings),
    ) {
      Row(Modifier.padding(Spacing.lg), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
          Text(
              stringResource(R.string.settings_title),
              style = MaterialTheme.typography.titleMedium,
          )
          Text(
              stringResource(R.string.settings_profile_summary),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
      }
    }
  }
}

@Composable
private fun ProfileField(label: String, value: String, testTag: String, divider: Boolean = true) {
  if (divider) HorizontalDivider(Modifier.padding(horizontal = Spacing.lg))
  Column(
      modifier =
          Modifier.fillMaxWidth()
              .testTag(testTag)
              .padding(horizontal = Spacing.lg, vertical = Spacing.sm + Spacing.xxs),
  ) {
    Text(text = value, style = MaterialTheme.typography.titleMedium)
    Text(
        text = label,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
private fun ProfileMessage(
    message: String,
    testTag: String,
    modifier: Modifier = Modifier,
) {
  Box(modifier = modifier.padding(Spacing.xl), contentAlignment = Alignment.Center) {
    Text(
        text = message,
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
        modifier = Modifier.testTag(testTag),
    )
  }
}

@Composable
private fun ProfileLoading(modifier: Modifier = Modifier) {
  Box(modifier = modifier.padding(Spacing.xl), contentAlignment = Alignment.Center) {
    CircularProgressIndicator(Modifier.testTag(C.Tag.profile_loading))
  }
}

@Composable
private fun ProfileError(onRetry: () -> Unit) {
  LakeMessageState(
      modifier = Modifier.testTag(C.Tag.profile_error),
      title = stringResource(R.string.profile_error),
      actionLabel = stringResource(R.string.profile_retry),
      onAction = onRetry,
      actionTestTag = C.Tag.profile_retry,
  )
}
