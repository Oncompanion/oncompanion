// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.carecircle

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.carecircle.CareCircleMember
import com.github.se.oncompanion.model.carecircle.CareCircleMemberDetails
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.Relationship
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.DialogTags
import com.github.se.oncompanion.ui.common.LakeButton
import com.github.se.oncompanion.ui.common.LakeButtonStyle
import com.github.se.oncompanion.ui.common.LakeDialog
import com.github.se.oncompanion.ui.common.rememberAppDateFormatter
import com.github.se.oncompanion.ui.navigation.NavigationActions
import com.github.se.oncompanion.ui.navigation.Screen
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import com.github.se.oncompanion.ui.theme.Spacing
import java.time.Instant
import java.time.ZoneId

/** "Aug 2026", like the profile's "Member since". */
private val addedAtFormatter
  @Composable get() = rememberAppDateFormatter("MMM yyyy")

/**
 * One member of the signed-in user's care circle (design: M2, "Member detail"): who they are, how
 * to reach them and what they can see. "Edit member" opens the member form; "Remove from circle"
 * asks for confirmation (design: M2, "Remove member – confirmation dialog"), then removes them and
 * goes back to the circle.
 */
@Composable
fun CareCircleMemberScreen(
    navigationActions: NavigationActions,
    modifier: Modifier = Modifier,
    // Inside the nav graph, the SavedStateHandle holds the route's member uid
    viewModel: CareCircleMemberViewModel = viewModel {
      CareCircleMemberViewModel(createSavedStateHandle())
    },
) {
  val uiState by viewModel.uiState.collectAsState()
  // Back to the circle once removed, where the member is no longer listed
  val removed = uiState == CareCircleMemberUiState.Removed
  LaunchedEffect(removed) { if (removed) navigationActions.complete { goBack() } }

  CareCircleMemberContent(
      uiState = uiState,
      onBack = navigationActions::goBack,
      onEdit = { member -> navigationActions.navigateTo(Screen.careCircleEditMember(member.uid)) },
      onRemove = { viewModel.askRemove() },
      onConfirmRemove = viewModel::confirmRemove,
      onDismissRemove = viewModel::dismissRemove,
      onRetry = viewModel::retry,
      modifier = modifier,
  )
}

/** Stateless content of the care circle member screen, so each state can be tested on its own. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CareCircleMemberContent(
    uiState: CareCircleMemberUiState,
    onBack: () -> Unit,
    onEdit: (CareCircleMember) -> Unit,
    onRemove: (CareCircleMember) -> Unit,
    onConfirmRemove: () -> Unit,
    onDismissRemove: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
  Scaffold(
      modifier = modifier.testTag(C.Tag.care_circle_member_screen),
      topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.care_circle_member_title)) },
            navigationIcon = {
              IconButton(
                  onClick = onBack,
                  modifier = Modifier.testTag(C.Tag.care_circle_member_back_button),
              ) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_back),
                    contentDescription = stringResource(R.string.care_circle_back),
                )
              }
            },
        )
      },
  ) { innerPadding ->
    val contentModifier = Modifier.fillMaxSize().padding(innerPadding)
    when (uiState) {
      // Removed: the screen is leaving
      CareCircleMemberUiState.Loading,
      CareCircleMemberUiState.Removed -> LoadingState(contentModifier)
      CareCircleMemberUiState.NotFound ->
          MessageState(
              message = stringResource(R.string.care_circle_member_not_found),
              modifier = contentModifier.testTag(C.Tag.care_circle_member_not_found),
          )
      CareCircleMemberUiState.Error ->
          MessageState(
              message = stringResource(R.string.care_circle_member_error),
              modifier = contentModifier.testTag(C.Tag.care_circle_member_error),
          ) {
            LakeButton(
                text = stringResource(R.string.care_circle_retry),
                onClick = onRetry,
                modifier = Modifier.testTag(C.Tag.care_circle_member_retry_button),
            )
          }
      is CareCircleMemberUiState.Member -> {
        MemberDetails(
            state = uiState,
            onEdit = { onEdit(uiState.member) },
            onRemove = { onRemove(uiState.member) },
            modifier = contentModifier,
        )
        if (uiState.confirmingRemoval) {
          RemoveDialog(uiState.member.firstName, onConfirmRemove, onDismissRemove)
        }
      }
    }
  }
}

/** "Remove Marc from your circle?": Cancel changes nothing. */
@Composable
private fun RemoveDialog(firstName: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
  LakeDialog(
      title = stringResource(R.string.care_circle_member_remove_title, firstName),
      message = stringResource(R.string.care_circle_member_remove_body),
      confirmLabel = stringResource(R.string.care_circle_member_remove_confirm),
      cancelLabel = stringResource(R.string.care_circle_member_remove_dismiss),
      onConfirm = onConfirm,
      onCancel = onDismiss,
      tags =
          DialogTags(
              dialog = C.Tag.care_circle_member_remove_dialog,
              confirm = C.Tag.care_circle_member_remove_confirm,
              cancel = C.Tag.care_circle_member_remove_dismiss,
          ),
      isDestructive = true,
  )
}

@Composable
private fun LoadingState(modifier: Modifier) {
  Box(modifier = modifier, contentAlignment = Alignment.Center) {
    CircularProgressIndicator(modifier = Modifier.testTag(C.Tag.care_circle_member_loading))
  }
}

/** A centered message, with an optional action below it (e.g. Retry). */
@Composable
private fun MessageState(
    message: String,
    modifier: Modifier,
    action: @Composable () -> Unit = {},
) {
  Column(
      modifier = modifier.padding(32.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
  ) {
    Text(text = message, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
    action()
  }
}

/**
 * The details scroll, while the actions stay at the bottom. The subtitle says "Updated just now"
 * instead of when they joined once the patient saved changes in this visit.
 */
@Composable
private fun MemberDetails(
    state: CareCircleMemberUiState.Member,
    onEdit: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier,
) {
  val member = state.member
  Column(modifier = modifier.padding(bottom = 24.dp)) {
    Column(
        modifier =
            Modifier.weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .testTag(C.Tag.care_circle_member_details)
    ) {
      val relationship = stringResource(member.relationship.label)
      MemberHeader(
          details = member.details,
          subtitle =
              if (state.updatedJustNow)
                  stringResource(R.string.care_circle_member_updated, relationship)
              else
                  member.addedAt?.let { addedAt ->
                    stringResource(
                        R.string.care_circle_member_since,
                        relationship,
                        addedAtFormatter.format(addedAt.atZone(ZoneId.systemDefault())),
                    )
                  } ?: relationship,
      )

      // Contact: the member's account email, hidden if their account has none
      member.email
          ?.takeIf { it.isNotBlank() }
          ?.let { email ->
            Subheader(stringResource(R.string.care_circle_member_contact))
            ListItem(
                headlineContent = { Text(email) },
                supportingContent = { Text(stringResource(R.string.care_circle_member_email)) },
                leadingContent = { Icon(Icons.Outlined.Email, contentDescription = null) },
                modifier = Modifier.testTag(C.Tag.care_circle_member_email),
            )
          }

      PermissionSummary(member.details)
    }

    // The member is still in the circle: say so above the button to try again
    if (state.removeFailed) {
      Text(
          text = stringResource(R.string.care_circle_member_remove_error),
          color = MaterialTheme.colorScheme.error,
          textAlign = TextAlign.Center,
          modifier =
              Modifier.fillMaxWidth()
                  .padding(horizontal = 24.dp, vertical = 8.dp)
                  .testTag(C.Tag.care_circle_member_remove_error),
      )
    }
    MemberActions(enabled = !state.isRemoving, onEdit = onEdit, onRemove = onRemove)
  }
}

/**
 * Avatar, full name and [subtitle] (e.g. "Son · Member since Aug 2026"), shared by the member and
 * invitation screens.
 */
@Composable
internal fun MemberHeader(
    details: CareCircleMemberDetails,
    subtitle: String,
    subtitleColor: Color = MaterialTheme.colorScheme.primary,
) {
  Column(
      modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Box(
        modifier =
            Modifier.size(80.dp)
                .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                .testTag(C.Tag.care_circle_member_initial),
        contentAlignment = Alignment.Center,
    ) {
      Text(
          text = details.initial,
          style = MaterialTheme.typography.headlineLarge,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
      )
    }
    Text(
        text = details.fullName,
        style = MaterialTheme.typography.headlineMedium,
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(horizontal = 16.dp).testTag(C.Tag.care_circle_member_name),
    )
    Text(
        text = subtitle,
        style = MaterialTheme.typography.bodySmall,
        color = subtitleColor,
        modifier = Modifier.testTag(C.Tag.care_circle_member_subtitle),
    )
  }
}

/** A section title, e.g. "Can see". */
@Composable
internal fun Subheader(text: String) {
  Text(
      text = text,
      style = MaterialTheme.typography.titleSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
  )
}

/** Granted access as plain text; changes belong in the separate member form. */
@Composable
internal fun PermissionSummary(details: CareCircleMemberDetails) {
  Subheader(stringResource(R.string.care_circle_member_can_see))
  Surface(
      shape = MaterialTheme.shapes.large,
      color = MaterialTheme.colorScheme.surfaceContainerLowest,
      modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg),
  ) {
    Column {
      if (details.permissions.isEmpty()) {
        Text(
            text = stringResource(R.string.care_circle_member_no_permissions),
            style = MaterialTheme.typography.bodyMedium,
            modifier =
                Modifier.padding(Spacing.lg).testTag(C.Tag.care_circle_member_no_permissions),
        )
      }
      // Keep section order stable and show only rights the person actually has.
      CarePermission.entries
          .filter { it in details.permissions }
          .forEach { section ->
            PermissionItem(section)
            if (section in details.canAdd) CanAddItem(section)
            if (section in details.canEditAndDelete) CanEditAndDeleteItem(section)
          }
    }
  }
}

/** A section the person can see, without a switch or toggle accessibility state. */
@Composable
private fun PermissionItem(permission: CarePermission) {
  ListItem(
      headlineContent = { Text(stringResource(permission.label)) },
      supportingContent = { Text(stringResource(permission.description)) },
      colors = ListItemDefaults.colors(containerColor = Color.Transparent),
      modifier =
          Modifier.semantics(mergeDescendants = true) {}
              .testTag(C.Tag.careCircleMemberPermission(permission.name)),
  )
}

/** Granted permission to add entries, indented under the section it applies to. */
@Composable
private fun CanAddItem(section: CarePermission) {
  val label = section.addLabel ?: return
  val description = section.addDescription ?: return
  ListItem(
      headlineContent = { Text(stringResource(label)) },
      supportingContent = { Text(stringResource(description)) },
      colors = ListItemDefaults.colors(containerColor = Color.Transparent),
      modifier =
          Modifier.padding(start = Spacing.xl)
              .semantics(mergeDescendants = true) {}
              .testTag(C.Tag.careCircleMemberCanAdd(section.name)),
  )
}

/** Granted permission to edit and delete entries, grouped with its section. */
@Composable
private fun CanEditAndDeleteItem(section: CarePermission) {
  ListItem(
      headlineContent = { Text(stringResource(section.editDeleteLabel)) },
      supportingContent = { Text(stringResource(section.editDeleteDescription)) },
      colors = ListItemDefaults.colors(containerColor = Color.Transparent),
      modifier =
          Modifier.padding(start = Spacing.xl)
              .semantics(mergeDescendants = true) {}
              .testTag(C.Tag.careCircleMemberCanEditAndDelete(section.name)),
  )
}

@Composable
private fun MemberActions(enabled: Boolean, onEdit: () -> Unit, onRemove: () -> Unit) {
  Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    LakeButton(
        text = stringResource(R.string.care_circle_member_edit),
        onClick = onEdit,
        style = LakeButtonStyle.Outlined,
        enabled = enabled,
        icon = rememberVectorPainter(Icons.Outlined.Edit),
        modifier = Modifier.fillMaxWidth().testTag(C.Tag.care_circle_member_edit_button),
    )
    LakeButton(
        text = stringResource(R.string.care_circle_member_remove),
        onClick = onRemove,
        style = LakeButtonStyle.Text,
        enabled = enabled,
        modifier = Modifier.testTag(C.Tag.care_circle_member_remove_button),
    )
  }
}

/** What the section shows a member, e.g. "Treatments & appointments" for Planning. */
@get:StringRes
internal val CarePermission.description: Int
  get() =
      when (this) {
        CarePermission.PLANNING -> R.string.permission_planning_description
        CarePermission.EVENTS -> R.string.permission_events_description
        CarePermission.SYMPTOMS -> R.string.permission_symptoms_description
        CarePermission.PRESCRIPTIONS -> R.string.permission_prescriptions_description
      }

/** Preview: a member's details. */
@Preview(showBackground = true)
@Composable
fun CareCircleMemberScreenPreview() {
  OncompanionTheme {
    CareCircleMemberContent(
        uiState =
            CareCircleMemberUiState.Member(
                CareCircleMember(
                    uid = "marc",
                    firstName = "Marc",
                    familyName = "Dubois",
                    relationship = Relationship.SON,
                    permissions = setOf(CarePermission.PLANNING, CarePermission.EVENTS),
                    email = "marc.dubois@email.com",
                    addedAt = Instant.parse("2026-08-14T09:30:00Z"),
                )
            ),
        onBack = {},
        onEdit = {},
        onRemove = {},
        onConfirmRemove = {},
        onDismissRemove = {},
        onRetry = {},
    )
  }
}

/** Preview: a member who isn't in the circle anymore. */
@Preview(showBackground = true)
@Composable
fun CareCircleMemberScreenNotFoundPreview() {
  OncompanionTheme {
    CareCircleMemberContent(
        uiState = CareCircleMemberUiState.NotFound,
        onBack = {},
        onEdit = {},
        onRemove = {},
        onConfirmRemove = {},
        onDismissRemove = {},
        onRetry = {},
    )
  }
}

/** Preview: asking to remove a member. */
@Preview(showBackground = true)
@Composable
fun CareCircleMemberScreenRemovePreview() {
  OncompanionTheme {
    CareCircleMemberContent(
        uiState =
            CareCircleMemberUiState.Member(
                CareCircleMember(uid = "marc", firstName = "Marc", relationship = Relationship.SON),
                confirmingRemoval = true,
            ),
        onBack = {},
        onEdit = {},
        onRemove = {},
        onConfirmRemove = {},
        onDismissRemove = {},
        onRetry = {},
    )
  }
}
