// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.carecircle

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipDescription
import android.content.Intent
import android.content.res.Resources
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.carecircle.CareCircleInvite
import com.github.se.oncompanion.model.carecircle.CareCircleMemberDetails
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.Relationship
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.DateTimeFormats
import com.github.se.oncompanion.ui.common.DialogTags
import com.github.se.oncompanion.ui.common.LakeBanner
import com.github.se.oncompanion.ui.common.LakeBannerTone
import com.github.se.oncompanion.ui.common.LakeButton
import com.github.se.oncompanion.ui.common.LakeButtonStyle
import com.github.se.oncompanion.ui.common.LakeDialog
import com.github.se.oncompanion.ui.common.LakeSnackbarHost
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import com.github.se.oncompanion.ui.theme.Spacing
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.launch

/**
 * One invitation to the care circle (design: M2, "Invite code"): its invite code to send by email,
 * share or copy, what the person will see, and "Cancel invitation". An expired invitation offers a
 * new invite code instead. When the person joins while the screen is open, it says so.
 *
 * @param onBack leaves the screen (back arrow, "Back to circle", or after cancelling)
 * @param onRenewed opens the invitation [inviteCode] that replaced this expired one
 */
@Composable
fun CareCircleInviteScreen(
    onBack: () -> Unit,
    onRenewed: (inviteCode: String) -> Unit,
    // Inside the nav graph, the SavedStateHandle holds the route's invite code
    viewModel: CareCircleInviteViewModel = viewModel {
      CareCircleInviteViewModel(createSavedStateHandle())
    },
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  // Strings are read from it, so they follow a change of language or configuration
  val resources = LocalResources.current
  val formats = displayDateTimeFormats()
  val clipboard = LocalClipboard.current
  val scope = rememberCoroutineScope()
  val snackbarHostState = remember { SnackbarHostState() }
  // Back from another app (e.g. the email app): the invite code may have expired in the meantime
  CheckExpiryOnResume(viewModel::refreshExpiry)
  // Leaves once the invitation is cancelled or replaced
  LaunchedEffect(uiState) {
    when (val state = uiState) {
      CareCircleInviteUiState.Cancelled -> onBack()
      is CareCircleInviteUiState.Renewed -> onRenewed(state.inviteCode)
      else -> {}
    }
  }

  // Another app sends the invitation; if none can, the patient is told to copy the code instead
  fun start(intent: Intent) {
    try {
      context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
      val message = resources.getString(R.string.care_circle_invite_no_app)
      scope.launch { snackbarHostState.showSnackbar(message) }
    }
  }

  CareCircleInviteContent(
      uiState = uiState,
      onBack = onBack,
      onSendEmail = { invite -> start(emailIntent(resources, invite, formats)) },
      onShare = { invite -> start(shareIntent(resources, invite, formats)) },
      onCopy = { invite ->
        scope.launch {
          clipboard.setClipEntry(ClipEntry(inviteCodeClip(resources, invite)))
          // Android 13+ confirms the copy itself; showing both is discouraged
          if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            snackbarHostState.showSnackbar(resources.getString(R.string.care_circle_invite_copied))
          }
        }
      },
      onRenew = viewModel::renew,
      onCancel = viewModel::askCancel,
      onConfirmCancel = viewModel::confirmCancel,
      onDismissCancel = viewModel::dismissCancel,
      onRetry = viewModel::retry,
      snackbarHostState = snackbarHostState,
  )
}

/**
 * The invite code for the clipboard, labeled "Invite code". The code gives access to the patient's
 * care, so the clip is marked sensitive: Android 13+ then hides it in the clipboard preview.
 */
private fun inviteCodeClip(
    resources: Resources,
    invite: CareCircleInvite,
): ClipData =
    ClipData.newPlainText(
            resources.getString(R.string.care_circle_invite_code_label),
            invite.displayInviteCode,
        )
        .apply {
          description.extras =
              PersistableBundle().apply {
                // Below Android 13 the constant doesn't exist; its value is the same key
                val key =
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                      ClipDescription.EXTRA_IS_SENSITIVE
                    } else {
                      IS_SENSITIVE_KEY
                    }
                putBoolean(key, true)
              }
        }

/** [ClipDescription.EXTRA_IS_SENSITIVE]'s value, usable below Android 13. */
private const val IS_SENSITIVE_KEY = "android.content.extra.IS_SENSITIVE"

/** Opens the patient's email app with the invitation to [invite]'s email, ready to send. */
private fun emailIntent(
    resources: Resources,
    invite: CareCircleInvite,
    formats: DateTimeFormats,
): Intent =
    Intent(Intent.ACTION_SENDTO, "mailto:".toUri())
        .putExtra(Intent.EXTRA_EMAIL, listOfNotNull(invite.email).toTypedArray())
        .putExtra(
            Intent.EXTRA_SUBJECT,
            resources.getString(R.string.care_circle_invite_email_subject),
        )
        .putExtra(Intent.EXTRA_TEXT, invitationMessage(resources, invite, formats))

/** Opens the share sheet (messages, WhatsApp...) with the invitation. */
private fun shareIntent(
    resources: Resources,
    invite: CareCircleInvite,
    formats: DateTimeFormats,
): Intent =
    Intent.createChooser(
        Intent(Intent.ACTION_SEND)
            .setType("text/plain")
            .putExtra(
                Intent.EXTRA_SUBJECT,
                resources.getString(R.string.care_circle_invite_email_subject),
            )
            .putExtra(Intent.EXTRA_TEXT, invitationMessage(resources, invite, formats)),
        null,
    )

/**
 * The invitation text: the invite code, how to use it and until when it works, signed with the
 * patient's name. A code shared days after it was created works for less than 7 days, so the date
 * comes from [CareCircleInvite.expiresAt]; until the server has the invite, its 7 days haven't
 * started.
 */
private fun invitationMessage(
    resources: Resources,
    invite: CareCircleInvite,
    formats: DateTimeFormats,
): String =
    resources.getString(
        R.string.care_circle_invite_message,
        invite.details.firstName,
        invite.displayInviteCode,
        invite.ownerFirstName,
        invite.expiresAt?.let {
          resources.getString(
              R.string.care_circle_invite_message_valid_until,
              formatDay(it, formats),
          )
        } ?: resources.getString(R.string.care_circle_invite_message_valid_once_sent),
    )

/** Stateless content of the invite code screen, so each state can be tested on its own. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CareCircleInviteContent(
    uiState: CareCircleInviteUiState,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onSendEmail: (CareCircleInvite) -> Unit = {},
    onShare: (CareCircleInvite) -> Unit = {},
    onCopy: (CareCircleInvite) -> Unit = {},
    onRenew: () -> Unit = {},
    onCancel: () -> Unit = {},
    onConfirmCancel: () -> Unit = {},
    onDismissCancel: () -> Unit = {},
    onRetry: () -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
) {
  // No text field on this screen, so no imePadding()
  Scaffold(
      modifier = modifier.testTag(C.Tag.care_circle_invite_screen),
      topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.care_circle_invite_title)) },
            navigationIcon = {
              IconButton(
                  onClick = onBack,
                  modifier = Modifier.testTag(C.Tag.care_circle_invite_back_button),
              ) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_back),
                    contentDescription = stringResource(R.string.care_circle_invite_back),
                )
              }
            },
        )
      },
      snackbarHost = { LakeSnackbarHost(snackbarHostState) },
  ) { innerPadding ->
    val contentModifier = Modifier.fillMaxSize().padding(innerPadding)
    when (uiState) {
      // Cancelled and renewed only show while the screen is leaving
      CareCircleInviteUiState.Loading,
      CareCircleInviteUiState.Cancelled,
      is CareCircleInviteUiState.Renewed ->
          Box(contentModifier, contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.testTag(C.Tag.care_circle_invite_loading))
          }
      CareCircleInviteUiState.NotFound ->
          // Neutral wording: a used invitation can vanish just before its new member arrives
          CenteredMessage(
              title = stringResource(R.string.care_circle_invite_not_found),
              body = stringResource(R.string.care_circle_invite_not_found_body),
              modifier = contentModifier.testTag(C.Tag.care_circle_invite_not_found),
              action = { BackToCircleButton(onBack) },
          )
      CareCircleInviteUiState.Error ->
          CenteredMessage(
              title = stringResource(R.string.care_circle_invite_error),
              modifier = contentModifier.testTag(C.Tag.care_circle_invite_error),
          ) {
            LakeButton(
                text = stringResource(R.string.care_circle_retry),
                onClick = onRetry,
                modifier = Modifier.testTag(C.Tag.care_circle_invite_retry_button),
            )
          }
      is CareCircleInviteUiState.Joined -> {
        val member = uiState.member
        CenteredMessage(
            title = stringResource(R.string.care_circle_invite_joined_title, member.firstName),
            body =
                stringResource(
                    R.string.care_circle_invite_joined_body,
                    member.fullName,
                    accessSummary(member.permissions),
                ),
            icon = {
              Icon(
                  painterResource(R.drawable.ic_check_circle),
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(48.dp),
              )
            },
            modifier = contentModifier.testTag(C.Tag.care_circle_invite_joined),
            action = { BackToCircleButton(onBack) },
        )
      }
      is CareCircleInviteUiState.Invite -> {
        InviteDetails(
            state = uiState,
            onSendEmail = { onSendEmail(uiState.invite) },
            onShare = { onShare(uiState.invite) },
            onCopy = { onCopy(uiState.invite) },
            onRenew = onRenew,
            onCancel = onCancel,
            modifier = contentModifier,
        )
        if (uiState.confirmingCancel) {
          CancelDialog(uiState.invite.details.firstName, onConfirmCancel, onDismissCancel)
        }
      }
    }
  }
}

/**
 * A centered message, e.g. "Julie has joined your circle", with an optional icon and action. It
 * scrolls when it doesn't fit (a phone held sideways, large text, a long name), so the action stays
 * reachable.
 */
@Composable
private fun CenteredMessage(
    title: String,
    modifier: Modifier,
    body: String? = null,
    icon: @Composable () -> Unit = {},
    action: @Composable () -> Unit = {},
) {
  BoxWithConstraints(modifier) {
    // At least as tall as the screen, so a short message stays vertically centered
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = maxHeight)
                .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
      icon()
      Text(text = title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
      body?.let {
        Text(
            text = it,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
      }
      action()
    }
  }
}

@Composable
private fun BackToCircleButton(onBack: () -> Unit) {
  LakeButton(
      text = stringResource(R.string.care_circle_invite_back_to_circle),
      onClick = onBack,
      modifier = Modifier.testTag(C.Tag.care_circle_invite_back_to_circle_button),
  )
}

/** The person, the invite code and its actions, what they will see, and "Cancel invitation". */
@Composable
private fun InviteDetails(
    state: CareCircleInviteUiState.Invite,
    onSendEmail: () -> Unit,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onRenew: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier,
) {
  val invite = state.invite
  Column(modifier = modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
    // "Sister · Invitation pending", or why the invite code doesn't work (yet)
    val relationship = stringResource(invite.details.relationship.label)
    val status =
        when {
          state.expired -> R.string.care_circle_invite_expired
          !invite.isSynced -> R.string.care_circle_invite_not_synced
          else -> R.string.care_circle_invite_pending
        }
    MemberHeader(
        details = invite.details,
        subtitle =
            stringResource(
                R.string.care_circle_member_summary,
                relationship,
                stringResource(status),
            ),
        subtitleColor =
            if (state.expired) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.primary,
    )

    InviteCodeCard(invite, state.expired)
    if (!invite.isSynced && !state.expired) SyncWarning()

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (state.expired) {
        RenewButton(isWorking = state.isWorking, onRenew = onRenew)
      } else {
        InviteActions(invite, enabled = !state.isWorking, onSendEmail, onShare, onCopy)
      }
      if (state.actionFailed) {
        Text(
            text = stringResource(R.string.care_circle_invite_action_error),
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag(C.Tag.care_circle_invite_action_error),
        )
      }
    }

    // What the person will see once they join
    Subheader(stringResource(R.string.care_circle_member_can_see))
    CarePermission.entries.forEach { permission ->
      PermissionItem(permission = permission, granted = permission in invite.details.permissions)
      if (permission in CareCircleMemberDetails.ADDABLE_SECTIONS) {
        CanAddItem(section = permission, allowed = permission in invite.details.canAdd)
      }
    }

    LakeButton(
        text = stringResource(R.string.care_circle_invite_cancel),
        onClick = onCancel,
        style = LakeButtonStyle.Text,
        enabled = !state.isWorking,
        isDestructive = true,
        modifier =
            Modifier.align(Alignment.CenterHorizontally)
                .testTag(C.Tag.care_circle_invite_cancel_button),
    )
  }
}

/**
 * The invite code, large and monospaced so it can be read aloud, and until when it works. An
 * expired invite code is hidden: it can no longer be used.
 */
@Composable
private fun InviteCodeCard(invite: CareCircleInvite, expired: Boolean) {
  Card(
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
      modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
  ) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      val formats = displayDateTimeFormats()
      val expiresAt = invite.expiresAt?.let { formatDay(it, formats) }
      if (expired) {
        Text(
            text = stringResource(R.string.care_circle_invite_expired),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag(C.Tag.care_circle_invite_expired),
        )
        expiresAt?.let {
          Text(
              text = stringResource(R.string.care_circle_invite_expired_on, it),
              style = MaterialTheme.typography.bodySmall,
          )
        }
      } else {
        Text(
            text = stringResource(R.string.care_circle_invite_code_label),
            style = MaterialTheme.typography.labelMedium,
        )
        Text(
            text = invite.displayInviteCode,
            style = MaterialTheme.typography.headlineLarge,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.testTag(C.Tag.care_circle_invite_code),
        )
        Text(
            text =
                expiresAt?.let { stringResource(R.string.care_circle_invite_valid_until, it) }
                    ?: stringResource(R.string.care_circle_invite_valid_once_sent),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.testTag(C.Tag.care_circle_invite_valid),
        )
      }
    }
  }
}

/** The day [instant] falls on in the phone's time zone, e.g. "19 Oct 2026". */
private fun formatDay(instant: Instant, formats: DateTimeFormats): String =
    formats.date(instant.atZone(ZoneId.systemDefault()).toLocalDate())

/**
 * The invite code only works on another phone once the server has it
 * (docs/architecture-agent-reference.md#care-circle-invitations). Waiting for the server also
 * happens online, so this doesn't say the phone is offline.
 */
@Composable
private fun SyncWarning() {
  LakeBanner(
      message = stringResource(R.string.care_circle_invite_sync_warning),
      tone = LakeBannerTone.Waiting,
      // Lined up with the code card and the actions around it
      modifier =
          Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.xs)
              .testTag(C.Tag.care_circle_invite_sync_warning),
  )
}

/** "Send by email" when the patient gave an email, then "Share" and "Copy". */
@Composable
private fun InviteActions(
    invite: CareCircleInvite,
    enabled: Boolean,
    onSendEmail: () -> Unit,
    onShare: () -> Unit,
    onCopy: () -> Unit,
) {
  if (!invite.email.isNullOrBlank()) {
    LakeButton(
        text = stringResource(R.string.care_circle_invite_send_email),
        onClick = onSendEmail,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth().testTag(C.Tag.care_circle_invite_email_button),
    )
  }
  Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    LakeButton(
        text = stringResource(R.string.care_circle_invite_share),
        onClick = onShare,
        style = LakeButtonStyle.Outlined,
        enabled = enabled,
        modifier = Modifier.weight(1f).testTag(C.Tag.care_circle_invite_share_button),
    )
    LakeButton(
        text = stringResource(R.string.care_circle_invite_copy),
        onClick = onCopy,
        style = LakeButtonStyle.Outlined,
        enabled = enabled,
        modifier = Modifier.weight(1f).testTag(C.Tag.care_circle_invite_copy_button),
    )
  }
}

/** "Get a new code", with a spinner while the new invitation is being created. */
@Composable
private fun RenewButton(isWorking: Boolean, onRenew: () -> Unit) {
  LakeButton(
      text = stringResource(R.string.care_circle_invite_renew),
      onClick = onRenew,
      isWorking = isWorking,
      modifier = Modifier.fillMaxWidth().testTag(C.Tag.care_circle_invite_renew_button),
  )
}

/** "Cancel Julie's invitation? The code will stop working." */
@Composable
private fun CancelDialog(firstName: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
  LakeDialog(
      title = stringResource(R.string.care_circle_invite_cancel_title, firstName),
      message = stringResource(R.string.care_circle_invite_cancel_body),
      confirmLabel = stringResource(R.string.care_circle_invite_cancel),
      cancelLabel = stringResource(R.string.care_circle_invite_cancel_keep),
      onConfirm = onConfirm,
      onCancel = onDismiss,
      tags =
          DialogTags(
              dialog = C.Tag.care_circle_invite_cancel_dialog,
              confirm = C.Tag.care_circle_invite_cancel_confirm,
              cancel = C.Tag.care_circle_invite_cancel_dismiss,
          ),
      isDestructive = true,
  )
}

/** Preview: an invitation waiting for its invite code to be used. */
@Preview(showBackground = true)
@Composable
fun CareCircleInviteScreenPreview() {
  OncompanionTheme {
    CareCircleInviteContent(
        uiState =
            CareCircleInviteUiState.Invite(
                invite =
                    CareCircleInvite(
                        inviteCode = "K7M2PQ9XRT",
                        ownerUid = "anne",
                        ownerFirstName = "Anne",
                        details =
                            CareCircleMemberDetails(
                                firstName = "Julie",
                                familyName = "Martin",
                                relationship = Relationship.SISTER,
                                permissions =
                                    setOf(CarePermission.PLANNING, CarePermission.SYMPTOMS),
                            ),
                        email = "julie@example.com",
                        createdAt = Instant.parse("2026-10-12T09:30:00Z"),
                    ),
                expired = false,
            ),
        onBack = {},
        onSendEmail = {},
        onShare = {},
        onCopy = {},
        onRenew = {},
        onCancel = {},
        onConfirmCancel = {},
        onDismissCancel = {},
        onRetry = {},
    )
  }
}
