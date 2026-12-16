// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.events

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.event.Event
import com.github.se.oncompanion.model.event.webLinkOrNull
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.AddedBy
import com.github.se.oncompanion.ui.common.DialogTags
import com.github.se.oncompanion.ui.common.LakeButton
import com.github.se.oncompanion.ui.common.LakeButtonStyle
import com.github.se.oncompanion.ui.common.LakeDialog
import com.github.se.oncompanion.ui.common.LakeSnackbarHost
import com.github.se.oncompanion.ui.common.NotSharedMessage
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import kotlinx.coroutines.launch

/**
 * The detail of one of the Ligue's events (design: M2, "Event detail"), opened from the Events list
 * or from Planning. The patient can open the organizer's website and confirm here that they
 * registered there.
 *
 * @param caregiverOf the followed patient's first name in caregiver mode, null for the patient
 */
@Composable
fun EventDetailScreen(
    eventId: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: EventDetailViewModel = viewModel(key = eventId) { EventDetailViewModel(eventId) },
    caregiverOf: String? = null,
) {
  val uiState by viewModel.uiState.collectAsState()
  // The event may have started while the patient was away: recompute what can be confirmed. While
  // shown, the patient's confirmed registration marks its news from their circle seen
  LifecycleResumeEffect(viewModel) {
    viewModel.refreshStatus()
    val marking = viewModel.markSeenWhileShown()
    onPauseOrDispose { marking.cancel() }
  }
  EventDetailContent(
      uiState = uiState,
      onBack = onBack,
      onRetry = viewModel::loadEvent,
      onConfirmRegistration = viewModel::confirmRegistration,
      onRequestRemoval = viewModel::requestRemoval,
      onCancelRemoval = viewModel::cancelRemoval,
      onRemoveRegistration = viewModel::removeRegistration,
      modifier = modifier,
      caregiverOf = caregiverOf,
  )
}

/**
 * Stateless content of the event detail screen, so each state can be tested without a ViewModel.
 *
 * @param caregiverOf the followed patient's first name in caregiver mode, null for the patient
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EventDetailContent(
    uiState: EventDetailUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onConfirmRegistration: () -> Unit,
    onRequestRemoval: () -> Unit,
    onCancelRemoval: () -> Unit,
    onRemoveRegistration: () -> Unit,
    modifier: Modifier = Modifier,
    caregiverOf: String? = null,
) {
  val snackbarHostState = remember { SnackbarHostState() }
  Scaffold(
      modifier = modifier.testTag(C.Tag.event_detail_screen),
      topBar = {
        TopAppBar(
            title = { Text(stringResource(R.string.event_detail_title)) },
            navigationIcon = {
              IconButton(onClick = onBack, modifier = Modifier.testTag(C.Tag.event_detail_back)) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_back),
                    contentDescription = stringResource(R.string.event_detail_back),
                )
              }
            },
        )
      },
      snackbarHost = { LakeSnackbarHost(snackbarHostState) },
  ) { innerPadding ->
    val contentModifier = Modifier.padding(innerPadding)
    val event = uiState.event
    when {
      uiState.isLoading ->
          Box(contentModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.testTag(C.Tag.event_detail_loading))
          }
      uiState.hasError ->
          DetailMessage(
              text = stringResource(R.string.event_detail_error),
              modifier = contentModifier.testTag(C.Tag.event_detail_error),
          ) {
            LakeButton(
                text = stringResource(R.string.events_retry),
                onClick = onRetry,
                modifier = Modifier.testTag(C.Tag.event_detail_retry),
            )
          }
      event == null -> MissingEvent(onBack, contentModifier)
      else -> {
        EventDetails(event, uiState, caregiverOf, contentModifier) {
          RegistrationActions(
              readOnly = caregiverOf != null && !uiState.caregiverCanConfirm,
              canRemove = caregiverOf == null || uiState.caregiverCanRemove,
              caregiverOf = caregiverOf,
              link = webLinkOrNull(event.websiteUrl),
              registration = uiState.registration,
              snackbarHostState = snackbarHostState,
              onConfirm = onConfirmRegistration,
              onRequestRemoval = onRequestRemoval,
              onRetry = onRetry,
          )
        }
        if (uiState.isConfirmingRemoval) {
          RemoveDialog(caregiverOf, onConfirm = onRemoveRegistration, onCancel = onCancelRemoval)
        }
      }
    }
  }
}

@Composable
private fun EventDetails(
    event: Event,
    uiState: EventDetailUiState,
    caregiverOf: String?,
    modifier: Modifier = Modifier,
    actions: @Composable () -> Unit,
) {
  val registration = uiState.registration
  Column(modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
    if (registration == RegistrationStatus.CONFIRMED) {
      ConfirmedBanner(caregiverOf, uiState.addedByName)
    }
    // Events have no picture yet: a placeholder image
    Image(
        painter = painterResource(R.drawable.event_image_placeholder),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier =
            Modifier.fillMaxWidth()
                .height(200.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    )
    Column(
        modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      event.category?.let {
        Text(
            text = it,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.testTag(C.Tag.event_detail_category),
        )
      }
      Text(
          text = event.title,
          style = MaterialTheme.typography.headlineMedium,
          modifier = Modifier.testTag(C.Tag.event_detail_event_title),
      )
    }
    InfoRow(
        icon = R.drawable.ic_schedule,
        text = event.dateAndTime(),
        label = stringResource(R.string.event_detail_date_time),
        testTag = C.Tag.event_detail_date_time,
    )
    InfoRow(
        icon = R.drawable.ic_location,
        text = event.place,
        label = stringResource(R.string.event_detail_location),
        testTag = C.Tag.event_detail_location,
    )
    Text(
        text = event.description,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier =
            Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp)
                .testTag(C.Tag.event_detail_description),
    )
    // Where the patient's registration would be: why it isn't, rather than an empty spot
    if (registration == RegistrationStatus.NOT_SHARED && caregiverOf != null) {
      NotSharedMessage(caregiverOf, CarePermission.EVENTS)
    }
    actions()
  }
}

/**
 * "Registration confirmed", above the event once it is confirmed. When a caregiver confirmed it for
 * the patient, it says who ([addedByName]); otherwise it says whose Planning shows the event: the
 * patient's own, or [caregiverOf]'s for a caregiver.
 */
@Composable
private fun ConfirmedBanner(caregiverOf: String?, addedByName: String?) {
  Surface(
      color = MaterialTheme.colorScheme.secondaryContainer,
      shape = RoundedCornerShape(12.dp),
      modifier =
          Modifier.fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 8.dp)
              .testTag(C.Tag.event_detail_registration_confirmed),
  ) {
    Row(
        modifier = Modifier.padding(12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      // The title next to it says what it means
      Icon(painterResource(R.drawable.ic_check_circle), contentDescription = null)
      Column {
        Text(
            text = stringResource(R.string.event_detail_registration_confirmed),
            style = MaterialTheme.typography.titleSmall,
        )
        if (addedByName != null) {
          AddedBy(addedByName)
        } else {
          Text(
              text =
                  if (caregiverOf == null)
                      stringResource(R.string.event_detail_registration_confirmed_supporting)
                  else
                      stringResource(
                          R.string.event_detail_registration_confirmed_supporting_caregiver,
                          caregiverOf,
                      ),
              style = MaterialTheme.typography.bodySmall,
          )
        }
      }
    }
  }
}

/**
 * The buttons below the event: the organizer's website, if any, and confirming or removing the
 * registration, depending on [registration] and the viewer’s permissions.
 */
@Composable
private fun RegistrationActions(
    readOnly: Boolean,
    canRemove: Boolean,
    caregiverOf: String?,
    link: String?,
    registration: RegistrationStatus,
    snackbarHostState: SnackbarHostState,
    onConfirm: () -> Unit,
    onRequestRemoval: () -> Unit,
    onRetry: () -> Unit,
) {
  val uriHandler = LocalUriHandler.current
  val scope = rememberCoroutineScope()
  val offersConfirming = !readOnly && registration == RegistrationStatus.CAN_CONFIRM
  // Points to the confirm button only when this user has one
  val websiteError =
      when {
        !offersConfirming -> stringResource(R.string.event_detail_website_error)
        caregiverOf != null ->
            stringResource(R.string.event_detail_website_error_can_confirm_caregiver, caregiverOf)
        else -> stringResource(R.string.event_detail_website_error_can_confirm)
      }
  Column(
      modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    // Opens the organizer's site in the browser; it confirms nothing by itself
    if (link != null) {
      val openWebsite = {
        try {
          uriHandler.openUri(link)
        } catch (e: IllegalArgumentException) {
          // No app can open web pages (Compose wraps ActivityNotFoundException in this)
          scope.launch { snackbarHostState.showSnackbar(websiteError) }
        }
        Unit
      }
      LakeButton(
          // Invites to sign up only beside the confirm button: not once confirmed or started
          text =
              if (offersConfirming) stringResource(R.string.event_detail_sign_up_on_website)
              else stringResource(R.string.event_detail_visit_website),
          onClick = openWebsite,
          style =
              if (registration == RegistrationStatus.CONFIRMED) LakeButtonStyle.Outlined
              else LakeButtonStyle.Filled,
          modifier = Modifier.fillMaxWidth().testTag(C.Tag.event_detail_visit_website),
      )
    }
    // The website stays open to a caregiver; confirming is theirs only when the patient allows it
    if (readOnly) return@Column
    when (registration) {
      RegistrationStatus.LOADING,
      RegistrationStatus.NOT_SHARED,
      RegistrationStatus.HIDDEN -> {
        // Nothing to offer until the registration status is known, or for a caregiver
      }
      RegistrationStatus.CAN_CONFIRM,
      RegistrationStatus.CLOSED -> {
        val canConfirm = registration == RegistrationStatus.CAN_CONFIRM
        // Read before the button: confirming signs nobody up with the organizer
        Note(
            text =
                when {
                  !canConfirm -> stringResource(R.string.event_detail_registration_closed)
                  caregiverOf != null ->
                      stringResource(R.string.event_detail_registration_note_caregiver, caregiverOf)
                  else -> stringResource(R.string.event_detail_registration_note)
                },
            testTag =
                if (canConfirm) C.Tag.event_detail_registration_note
                else C.Tag.event_detail_registration_closed,
        )
        // The main action when there is no website to visit first (design: M2, "No website link")
        // A caregiver says the patient signed up, not themselves
        LakeButton(
            text =
                if (caregiverOf == null) stringResource(R.string.event_detail_registered)
                else stringResource(R.string.event_detail_registered_caregiver, caregiverOf),
            onClick = onConfirm,
            style = if (link == null) LakeButtonStyle.Filled else LakeButtonStyle.Outlined,
            enabled = canConfirm,
            modifier = Modifier.fillMaxWidth().testTag(C.Tag.event_detail_confirm),
        )
      }
      RegistrationStatus.CONFIRMED ->
          if (canRemove) {
            LakeButton(
                text = stringResource(R.string.event_detail_remove),
                onClick = onRequestRemoval,
                style = LakeButtonStyle.Text,
                modifier = Modifier.testTag(C.Tag.event_detail_remove),
            )
          }
      RegistrationStatus.ERROR -> {
        Text(
            text = stringResource(R.string.event_detail_registration_error),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag(C.Tag.event_detail_registration_error),
        )
        LakeButton(
            text = stringResource(R.string.events_retry),
            onClick = onRetry,
            style = LakeButtonStyle.Text,
            modifier = Modifier.testTag(C.Tag.event_detail_registration_retry),
        )
      }
    }
  }
}

/** What confirming does, or why it's closed, in body text so it isn't missed above the button. */
@Composable
private fun Note(text: String, testTag: String) {
  Text(
      text = text,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      textAlign = TextAlign.Center,
      modifier = Modifier.testTag(testTag),
  )
}

/** Asks to confirm the removal, saying it doesn't cancel anything with the organizer. */
@Composable
private fun RemoveDialog(caregiverOf: String?, onConfirm: () -> Unit, onCancel: () -> Unit) {
  LakeDialog(
      title =
          if (caregiverOf == null) stringResource(R.string.event_detail_remove_title)
          else stringResource(R.string.event_detail_remove_title_caregiver, caregiverOf),
      message =
          if (caregiverOf == null) stringResource(R.string.event_detail_remove_message)
          else stringResource(R.string.event_detail_remove_message_caregiver),
      confirmLabel = stringResource(R.string.event_detail_remove_confirm),
      cancelLabel = stringResource(R.string.event_detail_remove_cancel),
      onConfirm = onConfirm,
      onCancel = onCancel,
      tags =
          DialogTags(
              dialog = C.Tag.event_detail_remove_dialog,
              confirm = C.Tag.event_detail_remove_confirm,
              cancel = C.Tag.event_detail_remove_cancel,
          ),
      isDestructive = true,
  )
}

/**
 * The event was deleted, e.g. cancelled by the organizer (design: M2, "Event no longer exists").
 */
@Composable
private fun MissingEvent(onBack: () -> Unit, modifier: Modifier = Modifier) {
  DetailMessage(
      text = stringResource(R.string.event_detail_not_found),
      modifier = modifier.testTag(C.Tag.event_detail_not_found),
      icon = R.drawable.ic_event,
      supportingText = stringResource(R.string.event_detail_not_found_hint),
  ) {
    LakeButton(
        text = stringResource(R.string.event_detail_go_back),
        onClick = onBack,
        modifier = Modifier.testTag(C.Tag.event_detail_go_back),
    )
  }
}

/** A two-line list item with an icon (design: M2, "Date & time"). */
@Composable
private fun InfoRow(icon: Int, text: String, label: String, testTag: String) {
  ListItem(
      headlineContent = { Text(text) },
      supportingContent = { Text(label) },
      // The label below the text already says what it is, so the icon is decorative
      leadingContent = { Icon(painterResource(icon), contentDescription = null) },
      modifier = Modifier.testTag(testTag),
  )
}

@Composable
private fun DetailMessage(
    text: String,
    modifier: Modifier = Modifier,
    icon: Int? = null,
    supportingText: String? = null,
    action: @Composable () -> Unit = {},
) {
  Column(
      modifier = modifier.fillMaxSize().padding(32.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
  ) {
    // Decorative: the text below says what happened
    icon?.let { Icon(painterResource(it), contentDescription = null, Modifier.size(40.dp)) }
    Text(text = text, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    supportingText?.let {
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

/** "Sat 3 Oct · 10:00 – 11:30", or the start alone when the end isn't known. */
@Composable
private fun Event.dateAndTime(): String {
  val formats = displayDateTimeFormats()
  val start = formats.dateTime(startDateTime)
  val end = endDateTime ?: return start
  val endText =
      if (end.toLocalDate() == startDateTime.toLocalDate()) formats.time(end.toLocalTime())
      else formats.dateTime(end)
  return "$start – $endText"
}
