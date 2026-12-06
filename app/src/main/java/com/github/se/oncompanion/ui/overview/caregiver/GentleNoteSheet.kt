// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.overview.caregiver

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.note.Note
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.ActionSheet
import com.github.se.oncompanion.ui.common.LakeButton
import com.github.se.oncompanion.ui.common.LakeFilterChip
import com.github.se.oncompanion.ui.common.LakeTextField
import com.github.se.oncompanion.ui.common.LinkAction
import com.github.se.oncompanion.ui.common.SavePhase
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.lakeColors
import java.time.LocalTime

/**
 * "A note for Alex" as a sheet over the caregiver's Overview (design: M3, "Overview · Caregiver ·
 * Help Alex · Writing a note"): ready-made notes, or the caregiver's own words, then "Send to
 * Alex". Once the note is sent, the sheet slides down; the Overview then says it was sent.
 *
 * @param onSend sends the note, with the words of each ready-made note in the caregiver's language
 */
@Composable
internal fun GentleNoteSheet(
    uiState: GentleNoteUiState,
    patientName: String,
    onClose: () -> Unit,
    onPick: (NotePhrase) -> Unit,
    onEdit: (String) -> Unit,
    onSend: ((NotePhrase) -> String) -> Unit,
) {
  ActionSheet(onDismiss = onClose) { leaveThen ->
    val sent = uiState.save == SavePhase.SAVED
    LaunchedEffect(sent) { if (sent) leaveThen(onClose) }
    GentleNoteContent(uiState, patientName, { leaveThen(onClose) }, onPick, onEdit, onSend)
  }
}

/** What the sheet shows, without its sliding, so tests can check every state. */
@Composable
internal fun GentleNoteContent(
    uiState: GentleNoteUiState,
    patientName: String,
    onClose: () -> Unit,
    onPick: (NotePhrase) -> Unit,
    onEdit: (String) -> Unit,
    onSend: ((NotePhrase) -> String) -> Unit,
) {
  val resources = LocalResources.current
  // Scrolls whole and stays above the keyboard, so Send is reachable sideways and at large fonts
  Column(
      Modifier.fillMaxWidth()
          .imePadding()
          .verticalScroll(rememberScrollState())
          .padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.xl)
          .testTag(C.Tag.gentle_note_sheet),
      verticalArrangement = Arrangement.spacedBy(Spacing.md),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(
          stringResource(R.string.gentle_note_title, patientName),
          style = MaterialTheme.typography.titleLarge,
          modifier = Modifier.weight(1f).semantics { heading() },
      )
      IconButton(onClick = onClose, modifier = Modifier.testTag(C.Tag.gentle_note_close)) {
        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.gentle_note_close))
      }
    }
    Text(
        stringResource(R.string.gentle_note_pick),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
      NotePhrase.entries.forEach { phrase ->
        LakeFilterChip(
            selected = uiState.phrase == phrase,
            onClick = { onPick(phrase) },
            label = stringResource(phrase.text),
            role = Role.RadioButton,
            modifier = Modifier.testTag(C.Tag.gentleNotePhrase(phrase.name)),
        )
      }
    }
    LakeTextField(
        value = uiState.ownText,
        onValueChange = onEdit,
        label = { Text(stringResource(R.string.gentle_note_own)) },
        // Only near the end, where it helps
        supportingText =
            if (uiState.ownText.length >= COUNT_FROM) {
              {
                Text(
                    stringResource(
                        R.string.gentle_note_count,
                        uiState.ownText.length,
                        Note.MAX_LENGTH,
                    )
                )
              }
            } else null,
        modifier = Modifier.fillMaxWidth().testTag(C.Tag.gentle_note_own),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
      Icon(
          painterResource(R.drawable.ic_info),
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(INFO_SIZE),
      )
      Text(
          stringResource(R.string.gentle_note_hint, patientName),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    if (uiState.failed) {
      Text(
          stringResource(R.string.gentle_note_failed),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.error,
          modifier = Modifier.testTag(C.Tag.gentle_note_failed),
      )
    }
    LakeButton(
        text = stringResource(R.string.gentle_note_send, patientName),
        onClick = { onSend { resources.getString(it.text) } },
        enabled = uiState.canSend,
        isWorking = uiState.save == SavePhase.SAVING,
        icon = painterResource(R.drawable.ic_heart),
        modifier = Modifier.fillMaxWidth().testTag(C.Tag.gentle_note_send),
    )
  }
}

/**
 * "✓ Note sent to Alex at 09:12 · Send another" (design: M3, "Overview · Caregiver · Help Alex ·
 * Note sent"), at the bottom of the caregiver's Overview once a note is sent.
 *
 * @param onSendAnother opens the sheet on a new note
 */
@Composable
internal fun NoteSent(
    patientName: String,
    sentAt: LocalTime,
    onSendAnother: () -> Unit,
    modifier: Modifier = Modifier,
) {
  val muted = MaterialTheme.colorScheme.onSurfaceVariant
  val page = MaterialTheme.lakeColors.stone.page
  // Fades in over the end of the day, so the cards scroll under it
  Row(
      modifier
          .fillMaxWidth()
          .background(Brush.verticalGradient(listOf(page.copy(alpha = 0f), page, page)))
          .padding(start = Spacing.lg, end = Spacing.xs, top = Spacing.lg)
          .testTag(C.Tag.gentle_note_sent),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
  ) {
    Icon(painterResource(R.drawable.ic_check), null, Modifier.size(INFO_SIZE), muted)
    Text(
        stringResource(
            R.string.gentle_note_sent,
            patientName,
            displayDateTimeFormats().time(sentAt),
        ),
        style = MaterialTheme.typography.bodyMedium,
        color = muted,
        modifier = Modifier.weight(1f).padding(vertical = Spacing.sm),
    )
    LinkAction(
        stringResource(R.string.gentle_note_send_another),
        muted,
        onSendAnother,
        Modifier.testTag(C.Tag.gentle_note_send_another),
    )
  }
}

// The counter shows from this many characters, of Note.MAX_LENGTH
private const val COUNT_FROM = 250
private val INFO_SIZE = 16.dp
