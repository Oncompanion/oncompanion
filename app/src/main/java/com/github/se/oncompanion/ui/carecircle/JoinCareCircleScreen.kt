// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>
// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.ui.carecircle

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.se.oncompanion.R
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.LakeButton
import com.github.se.oncompanion.ui.common.LakeTopAppBar
import com.github.se.oncompanion.ui.common.PaperLakeStatusBar
import com.github.se.oncompanion.ui.common.clearFocusOnTapOutside
import com.github.se.oncompanion.ui.theme.Spacing
import java.time.LocalTime

/**
 * "Join a care circle": a caregiver enters the invite code the patient shared, then sees whose
 * circle they joined. It is also where a caregiver without a circle waits for a code: opened at the
 * end of their onboarding, and each time they open the app until they join one.
 *
 * @param onBack returns to the previous screen, or `null` when joining is the first screen
 * @param onDone called with Continue, once joined
 * @param onOpenProfile opens the profile, from which the caregiver can also sign out
 * @param onSignedOut called when nobody is signed in anymore (e.g. the session expired), to sign in
 *   again: joining can't work until then
 * @param removedFrom the first name of the patient who just removed the caregiver, to say so
 * @param onRemovalShown called once that message went away
 */
@Composable
fun JoinCareCircleScreen(
    viewModel: JoinCareCircleViewModel,
    onDone: () -> Unit,
    onOpenProfile: () -> Unit,
    onSignedOut: () -> Unit,
    removedFrom: String? = null,
    onRemovalShown: () -> Unit = {},
    onBack: (() -> Unit)? = null,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  // Signed out: Join can't work, so the caregiver goes to sign in instead of tapping it again
  LaunchedEffect(uiState.error) {
    if (uiState.error == JoinCareCircleError.NOT_SIGNED_IN) onSignedOut()
  }
  JoinCareCircleContent(
      uiState = uiState,
      onCodeChange = viewModel::onCodeChange,
      onJoin = viewModel::join,
      onDone = onDone,
      onOpenProfile = onOpenProfile,
      removedFrom = removedFrom,
      onRemovalShown = onRemovalShown,
      onBack = onBack,
  )
}

/** Stateless join form; [onBack] is absent when there is no previous screen. */
@Composable
fun JoinCareCircleContent(
    uiState: JoinCareCircleUiState,
    onCodeChange: (String) -> Unit,
    onJoin: () -> Unit,
    onDone: () -> Unit,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
    removedFrom: String? = null,
    onRemovalShown: () -> Unit = {},
    onBack: (() -> Unit)? = null,
) {
  val openedAt = remember { LocalTime.now() }
  val direction = LocalLayoutDirection.current
  Scaffold(
      // Ends the screen at the keyboard (the activity is adjustResize): Join can be scrolled to
      modifier = modifier.clearFocusOnTapOutside().testTag(C.Tag.join_circle_screen).imePadding(),
      // Why the caregiver is here after a removal; as the bottom bar, it never covers Join
      bottomBar = { RemovedFromCircleSnackbar(removedFrom, onRemovalShown) },
  ) { innerPadding ->
    Box(Modifier.fillMaxSize()) {
      Column(
          modifier =
              Modifier.fillMaxSize()
                  .padding(
                      start = innerPadding.calculateStartPadding(direction),
                      end = innerPadding.calculateEndPadding(direction),
                      bottom = innerPadding.calculateBottomPadding(),
                      top = innerPadding.calculateTopPadding(),
                  )
                  // The margins scroll with the content, so a phone held sideways keeps the field
                  // visible above the keyboard
                  .verticalScroll(rememberScrollState())
      ) {
        // The shared band scrolls away with the form when the keyboard leaves little height.
        LakeTopAppBar(
            title = stringResource(R.string.join_circle_title),
            navigationIcon = {
              onBack?.let { back ->
                IconButton(onClick = back, modifier = Modifier.testTag(C.Tag.join_circle_back)) {
                  Icon(
                      painterResource(R.drawable.ic_arrow_back),
                      contentDescription = stringResource(R.string.care_circle_back),
                  )
                }
              }
            },
            modifier = Modifier.testTag(C.Tag.join_circle_header),
            time = openedAt,
            windowInsets = WindowInsets(0, 0, 0, 0),
            actions = {
              IconButton(
                  onClick = onOpenProfile,
                  modifier = Modifier.testTag(C.Tag.join_circle_profile),
              ) {
                Icon(
                    painter = painterResource(R.drawable.ic_profile),
                    contentDescription = stringResource(R.string.profile_title),
                )
              }
            },
        )
        Column(Modifier.padding(Spacing.xl)) {
          val joined = uiState.phase as? JoinPhase.Joined
          if (joined != null) Joined(joined.patientFirstName, joined.wasAlreadyMember, onDone)
          else CodeForm(uiState, onCodeChange, onJoin)
        }
      }
      // Keep scrolling content beneath a sky-colored status bar.
      PaperLakeStatusBar(openedAt)
    }
  }
}

/** The invite code field, Join, and what to do without a code yet. */
@Composable
private fun CodeForm(
    uiState: JoinCareCircleUiState,
    onCodeChange: (String) -> Unit,
    onJoin: () -> Unit,
) {
  Text(
      text = stringResource(R.string.join_circle_subtitle),
      style = MaterialTheme.typography.bodyLarge,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
  Spacer(Modifier.height(Spacing.xxl))
  // The invite code: an example below it, or why the last try failed
  val error = uiState.error
  InviteCodeField(
      value = uiState.code,
      onValueChange = onCodeChange,
      supportingText = stringResource(error?.messageRes() ?: R.string.join_circle_code_hint),
      isError = error != null,
      enabled = !uiState.isJoining,
      keyboardOptions =
          KeyboardOptions(
              capitalization = KeyboardCapitalization.Characters,
              autoCorrectEnabled = false,
              keyboardType = KeyboardType.Ascii,
              imeAction = ImeAction.Done,
          ),
      keyboardActions = KeyboardActions(onDone = { if (uiState.canJoin) onJoin() }),
      modifier = Modifier.fillMaxWidth().testTag(C.Tag.join_circle_code_field),
  )
  Spacer(Modifier.height(Spacing.xl))
  // Join: a spinner while the server checks the code, same button size
  LakeButton(
      text = stringResource(R.string.join_circle_join),
      onClick = onJoin,
      enabled = uiState.canJoin,
      isWorking = uiState.isJoining,
      workingTestTag = C.Tag.join_circle_joining,
      modifier = Modifier.fillMaxWidth().testTag(C.Tag.join_circle_join_button),
  )
  Spacer(Modifier.height(Spacing.xl))
  // Without a code yet, the caregiver waits here: the app opens this screen until they join
  Text(
      text = stringResource(R.string.join_circle_no_code_hint),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.testTag(C.Tag.join_circle_no_code_hint),
  )
}

/** Whose circle the caregiver is now in, and Continue. */
@Composable
private fun Joined(patientFirstName: String, wasAlreadyMember: Boolean, onContinue: () -> Unit) {
  // A damaged invite can have no name: then the title names nobody rather than "'s care circle"
  val title =
      when {
        patientFirstName.isBlank() && wasAlreadyMember ->
            stringResource(R.string.join_circle_already_member_unnamed)
        patientFirstName.isBlank() -> stringResource(R.string.join_circle_joined_unnamed)
        wasAlreadyMember -> stringResource(R.string.join_circle_already_member, patientFirstName)
        else -> stringResource(R.string.join_circle_joined, patientFirstName)
      }
  Text(
      text = title,
      style = MaterialTheme.typography.headlineMedium,
      modifier = Modifier.testTag(C.Tag.join_circle_joined),
  )
  Spacer(Modifier.height(Spacing.sm))
  Text(
      text = stringResource(R.string.join_circle_joined_hint),
      style = MaterialTheme.typography.bodyLarge,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
  Spacer(Modifier.height(Spacing.xxl))
  LakeButton(
      text = stringResource(R.string.join_circle_continue),
      onClick = onContinue,
      modifier = Modifier.fillMaxWidth().testTag(C.Tag.join_circle_continue),
  )
}

/** The message shown under the field for each error. */
private fun JoinCareCircleError.messageRes(): Int =
    when (this) {
      JoinCareCircleError.INVALID_CODE -> R.string.join_circle_error_invalid
      JoinCareCircleError.OFFLINE -> R.string.join_circle_error_offline
      JoinCareCircleError.NOT_SIGNED_IN -> R.string.join_circle_error_not_signed_in
      JoinCareCircleError.FAILED -> R.string.join_circle_error_failed
    }
