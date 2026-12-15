// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.events

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import com.github.se.oncompanion.ui.common.Chip
import com.github.se.oncompanion.ui.common.DialogTags
import com.github.se.oncompanion.ui.common.Dock
import com.github.se.oncompanion.ui.common.LARGE_FONT_SCALE
import com.github.se.oncompanion.ui.common.LabeledValue
import com.github.se.oncompanion.ui.common.LakeButton
import com.github.se.oncompanion.ui.common.LakeButtonStyle
import com.github.se.oncompanion.ui.common.LakeDialog
import com.github.se.oncompanion.ui.common.LakeSnackbarHost
import com.github.se.oncompanion.ui.common.LakeTopAppBar
import com.github.se.oncompanion.ui.common.NotSharedMessage
import com.github.se.oncompanion.ui.common.StoneCard
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import com.github.se.oncompanion.ui.common.formatDateHeading
import com.github.se.oncompanion.ui.common.isCompactHeight
import com.github.se.oncompanion.ui.common.rememberDayFormatter
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.lakeColors
import kotlinx.coroutines.launch

/**
 * The detail of one of the Ligue's events (design: M3, "Events · Detail · Not registered yet"),
 * opened from the Events list or from Planning. The patient can open the organizer's website and
 * confirm here that they registered there.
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
  val event = uiState.event.takeUnless { uiState.isLoading || uiState.hasError }
  // Held sideways or at a large font, the pinned actions would leave the event a thin strip: they
  // come after it and scroll with it
  val isPinned = !isCompactHeight() && LocalDensity.current.fontScale < LARGE_FONT_SCALE
  val actions: (@Composable () -> Unit)? =
      if (event != null && uiState.hasActions(event, caregiverOf)) {
        {
          RegistrationDock(
              uiState = uiState,
              caregiverOf = caregiverOf,
              link = webLinkOrNull(event.websiteUrl),
              snackbarHostState = snackbarHostState,
              // In the page, its sides are already kept clear
              sides =
                  if (isPinned) WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
                  else WindowInsetsSides.Bottom,
              onConfirm = onConfirmRegistration,
              onRequestRemoval = onRequestRemoval,
              onRetry = onRetry,
          )
        }
      } else null
  Scaffold(
      modifier = modifier.testTag(C.Tag.event_detail_screen),
      // The card sits on the stone page, as on the prescription detail
      containerColor = MaterialTheme.lakeColors.stone.page,
      contentColor = MaterialTheme.colorScheme.onSurface,
      // The dock keeps clear of the system's navigation at the bottom itself; without it, the page
      // does
      contentWindowInsets =
          if (actions != null)
              WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Top)
          else WindowInsets.safeDrawing,
      topBar = {
        LakeTopAppBar(
            title = stringResource(R.string.event_detail_title),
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
      // Pinned outside the page, so a message shows above the actions and never over them
      bottomBar = { if (isPinned) actions?.invoke() },
      snackbarHost = {
        LakeSnackbarHost(
            snackbarHostState,
            if (isPinned) Modifier
            else
                Modifier.windowInsetsPadding(
                    WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)
                ),
        )
      },
  ) { innerPadding ->
    val contentModifier = Modifier.padding(innerPadding)
    when {
      uiState.isLoading ->
          Box(contentModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.testTag(C.Tag.event_detail_loading))
          }
      uiState.hasError ->
          EventStateCard(
              title = stringResource(R.string.event_detail_error),
              testTag = C.Tag.event_detail_error,
              modifier = contentModifier,
              actionLabel = stringResource(R.string.events_retry),
              onAction = onRetry,
              actionTestTag = C.Tag.event_detail_retry,
          )
      event == null -> MissingEvent(onBack, contentModifier)
      else ->
          Column(contentModifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            EventDetails(event, uiState, caregiverOf)
            if (!isPinned) actions?.invoke()
          }
    }
  }
  if (event != null && uiState.isConfirmingRemoval) {
    RemoveDialog(caregiverOf, onConfirm = onRemoveRegistration, onCancel = onCancelRemoval)
  }
}

/** A caregiver the patient doesn't let confirm events only looks. */
private fun EventDetailUiState.isReadOnly(caregiverOf: String?) =
    caregiverOf != null && !caregiverCanConfirm

/** Whether a patient, or a caregiver they allow, can remove the confirmation. */
private fun EventDetailUiState.canRemove(caregiverOf: String?) =
    !isReadOnly(caregiverOf) && (caregiverOf == null || caregiverCanRemove)

/** Whether the dock has a button for this user: without one, the page has no dock. */
private fun EventDetailUiState.hasActions(event: Event, caregiverOf: String?) =
    webLinkOrNull(event.websiteUrl) != null ||
        when (registration) {
          RegistrationStatus.CAN_CONFIRM,
          RegistrationStatus.CLOSED,
          RegistrationStatus.ERROR -> !isReadOnly(caregiverOf)
          RegistrationStatus.CONFIRMED -> canRemove(caregiverOf)
          RegistrationStatus.LOADING,
          RegistrationStatus.NOT_SHARED,
          RegistrationStatus.HIDDEN -> false
        }

/** The event: its title and day with the registration, when and where it is, its description. */
@Composable
private fun EventDetails(event: Event, uiState: EventDetailUiState, caregiverOf: String?) {
  Column(
      Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.md),
      verticalArrangement = Arrangement.spacedBy(Spacing.md),
  ) {
    EventHeader(event, uiState, caregiverOf)
    StoneCard(shape = MaterialTheme.shapes.medium) {
      Column(Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs)) {
        LabeledValue(
            stringResource(R.string.event_detail_date_time),
            listOf(event.dateAndTime()),
            Modifier.testTag(C.Tag.event_detail_date_time),
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        LabeledValue(
            stringResource(R.string.event_detail_location),
            listOf(event.place),
            Modifier.testTag(C.Tag.event_detail_location),
        )
      }
    }
    Text(
        text = event.description,
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.testTag(C.Tag.event_detail_description),
    )
    // Where the patient's registration would be: why it isn't, rather than an empty spot
    if (uiState.registration == RegistrationStatus.NOT_SHARED && caregiverOf != null) {
      NotSharedMessage(caregiverOf, CarePermission.EVENTS)
    }
  }
}

/** "WORKSHOP", the event's title and its day, then whether it is confirmed or has started. */
@Composable
private fun EventHeader(event: Event, uiState: EventDetailUiState, caregiverOf: String?) {
  val dimmed = MaterialTheme.colorScheme.onSurfaceVariant
  Column(verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
    event.category?.let {
      Text(
          text = it.uppercase(),
          style = MaterialTheme.typography.labelSmall,
          color = dimmed,
          modifier = Modifier.testTag(C.Tag.event_detail_category),
      )
    }
    Text(
        text = event.title,
        style = MaterialTheme.typography.headlineMedium,
        modifier = Modifier.semantics { heading() }.testTag(C.Tag.event_detail_event_title),
    )
    Text(
        text =
            rememberDayFormatter(DAY_SKELETON).formatDateHeading(event.startDateTime.toLocalDate()),
        style = MaterialTheme.typography.bodyMedium,
        color = dimmed,
        modifier = Modifier.testTag(C.Tag.event_detail_date),
    )
    when (uiState.registration) {
      RegistrationStatus.CONFIRMED -> Confirmed(caregiverOf, uiState.addedByName)
      RegistrationStatus.CLOSED ->
          Chip(
              stringResource(R.string.event_detail_started),
              // Lighter than the page it sits on, day and night, where the stone chip disappears by
              // day
              container = MaterialTheme.lakeColors.stone.dock,
              content = dimmed,
              modifier = Modifier.padding(top = Spacing.xs),
              testTag = C.Tag.event_detail_started,
          )
      else -> {}
    }
  }
}

/** The event's full day in the phone's language: "Saturday, October 3, 2026". */
private const val DAY_SKELETON = "EEEEdMMMMyyyy"

/**
 * "Registration confirmed", once it is. When a caregiver confirmed it for the patient, it says who
 * ([addedByName]); otherwise it says whose Planning shows the event: the patient's own, or
 * [caregiverOf]'s for a caregiver.
 */
@Composable
private fun Confirmed(caregiverOf: String?, addedByName: String?) {
  val colors = MaterialTheme.colorScheme
  Column(
      Modifier.padding(top = Spacing.xs).testTag(C.Tag.event_detail_registration_confirmed),
      verticalArrangement = Arrangement.spacedBy(Spacing.xs),
  ) {
    Chip(
        stringResource(R.string.event_detail_registration_confirmed),
        container = colors.primaryContainer,
        content = colors.onPrimaryContainer,
        dot = colors.primary,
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
          color = colors.onSurfaceVariant,
      )
    }
  }
}

/**
 * The dock of the event's page: the organizer's website, if any ([link]), then confirming or
 * removing the registration, depending on where it is and the viewer's permissions. It keeps clear
 * of the system's navigation on its [sides].
 */
@Composable
private fun RegistrationDock(
    uiState: EventDetailUiState,
    caregiverOf: String?,
    link: String?,
    snackbarHostState: SnackbarHostState,
    sides: WindowInsetsSides,
    onConfirm: () -> Unit,
    onRequestRemoval: () -> Unit,
    onRetry: () -> Unit,
) {
  val registration = uiState.registration
  val isReadOnly = uiState.isReadOnly(caregiverOf)
  Dock(C.Tag.event_detail_dock, sides) {
    Column(
        modifier = it.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      if (link != null) {
        val offersConfirming = !isReadOnly && registration == RegistrationStatus.CAN_CONFIRM
        WebsiteButton(link, registration, offersConfirming, caregiverOf, snackbarHostState)
      }
      when {
        // Keeps the place of what confirming needs, so the website button above it doesn't move
        // under a finger once the registration is known
        registration == RegistrationStatus.LOADING ->
            Box(Modifier.alpha(0f).clearAndSetSemantics {}) {
              ConfirmRegistration(canConfirm = true, hasWebsite = true, caregiverOf, onConfirm = {})
            }
        // The website stays open to a caregiver; the rest is theirs only when the patient allows it
        isReadOnly -> {}
        registration == RegistrationStatus.CAN_CONFIRM ||
            registration == RegistrationStatus.CLOSED ->
            ConfirmRegistration(
                canConfirm = registration == RegistrationStatus.CAN_CONFIRM,
                hasWebsite = link != null,
                caregiverOf,
                onConfirm,
            )
        registration == RegistrationStatus.CONFIRMED && uiState.canRemove(caregiverOf) ->
            LakeButton(
                text = stringResource(R.string.event_detail_remove),
                onClick = onRequestRemoval,
                style = LakeButtonStyle.Text,
                modifier = Modifier.fillMaxWidth().testTag(C.Tag.event_detail_remove),
            )
        registration == RegistrationStatus.ERROR -> RegistrationError(onRetry)
      }
    }
  }
}

/**
 * Opens the organizer's site in the browser; it confirms nothing by itself. It invites to sign up
 * only beside the confirm button ([offersConfirming]): not once confirmed or started.
 */
@Composable
private fun WebsiteButton(
    link: String,
    registration: RegistrationStatus,
    offersConfirming: Boolean,
    caregiverOf: String?,
    snackbarHostState: SnackbarHostState,
) {
  val uriHandler = LocalUriHandler.current
  val scope = rememberCoroutineScope()
  // Points to the confirm button only when this user has one
  val error =
      when {
        !offersConfirming -> stringResource(R.string.event_detail_website_error)
        caregiverOf != null ->
            stringResource(R.string.event_detail_website_error_can_confirm_caregiver, caregiverOf)
        else -> stringResource(R.string.event_detail_website_error_can_confirm)
      }
  val isDone =
      registration == RegistrationStatus.CONFIRMED || registration == RegistrationStatus.CLOSED
  LakeButton(
      text =
          if (offersConfirming) stringResource(R.string.event_detail_sign_up_on_website)
          else stringResource(R.string.event_detail_visit_website),
      onClick = {
        try {
          uriHandler.openUri(link)
        } catch (e: IllegalArgumentException) {
          // No app can open web pages (Compose wraps ActivityNotFoundException in this)
          scope.launch { snackbarHostState.showSnackbar(error) }
        }
      },
      style = if (isDone) LakeButtonStyle.Outlined else LakeButtonStyle.Filled,
      modifier = Modifier.fillMaxWidth().testTag(C.Tag.event_detail_visit_website),
  )
}

/**
 * The confirm button, disabled unless [canConfirm], under what confirming does or why it's closed:
 * read before the button, as confirming signs nobody up with the organizer. A caregiver says the
 * patient signed up, not themselves.
 */
@Composable
private fun ConfirmRegistration(
    canConfirm: Boolean,
    hasWebsite: Boolean,
    caregiverOf: String?,
    onConfirm: () -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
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
    LakeButton(
        text =
            if (caregiverOf == null) stringResource(R.string.event_detail_registered)
            else stringResource(R.string.event_detail_registered_caregiver, caregiverOf),
        onClick = onConfirm,
        // The main action when there is no website to visit first
        style = if (hasWebsite) LakeButtonStyle.Outlined else LakeButtonStyle.Filled,
        enabled = canConfirm,
        modifier = Modifier.fillMaxWidth().testTag(C.Tag.event_detail_confirm),
    )
  }
}

/** The registration couldn't be read or saved, with Retry. */
@Composable
private fun RegistrationError(onRetry: () -> Unit) {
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

/** [text] beside the info icon, in body text so it isn't missed above the button. */
@Composable
private fun Note(text: String, testTag: String) {
  Row(
      Modifier.fillMaxWidth().padding(Spacing.xs),
      horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
  ) {
    val dimmed = MaterialTheme.colorScheme.onSurfaceVariant
    // Decorative: the text says it all
    Icon(
        painterResource(R.drawable.ic_info),
        contentDescription = null,
        tint = dimmed,
        modifier = Modifier.size(NOTE_ICON_SIZE),
    )
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = dimmed,
        modifier = Modifier.weight(1f).testTag(testTag),
    )
  }
}

/** The info icon of the note, about one line of its text. */
private val NOTE_ICON_SIZE = 20.dp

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
 * The event was deleted, e.g. cancelled by the organizer (design: M3, "Events · Detail · No longer
 * exists").
 */
@Composable
private fun MissingEvent(onBack: () -> Unit, modifier: Modifier = Modifier) {
  EventStateCard(
      title = stringResource(R.string.event_detail_not_found),
      testTag = C.Tag.event_detail_not_found,
      modifier = modifier,
      message = stringResource(R.string.event_detail_not_found_hint),
      actionLabel = stringResource(R.string.event_detail_go_back),
      onAction = onBack,
      actionTestTag = C.Tag.event_detail_go_back,
  )
}

/** "Oct 3, 2026 · 10:00 AM – 11:30 AM", or the start alone when the end isn't known. */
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
