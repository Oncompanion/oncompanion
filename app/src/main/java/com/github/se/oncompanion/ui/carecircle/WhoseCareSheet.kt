// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.carecircle

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.se.oncompanion.R
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.LakeMessageState
import com.github.se.oncompanion.ui.common.isPaperLakeHeaderBand
import com.github.se.oncompanion.ui.overview.entrySummary
import com.github.se.oncompanion.ui.symptom.dayLabel
import com.github.se.oncompanion.ui.symptom.symptomTimeFormatter
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.lakeColors
import java.time.LocalDate
import kotlinx.coroutines.launch

/**
 * What the caregiver's Overview needs to open "Whose care?" over itself.
 *
 * @property viewModel the people the caregiver follows
 * @property onChoose shows another person's day
 * @property onFollowSomeoneNew opens the screen to enter an invite code
 * @property onSignedOut called when nobody is signed in anymore, to sign in again
 */
class WhoseCareSwitch(
    val viewModel: WhoseCareViewModel,
    val onChoose: (FollowedPatient) -> Unit,
    val onFollowSomeoneNew: () -> Unit,
    val onSignedOut: () -> Unit,
)

/**
 * "Whose care?" as a sheet over the caregiver's Overview, opened from the three-people button in
 * its header (design: M3, "Overview · Caregiver · Whose care? · Whose care? sheet"): the people the
 * caregiver follows, each with what they logged last ("New ·" and a dot when the caregiver hasn't
 * seen it), the one shown now ticked, then "Follow someone new".
 *
 * @param viewModel the people the caregiver follows
 * @param currentUid the patient whose day the Overview shows
 * @param onDismiss closes the sheet
 * @param onChoose shows another person's day
 * @param onFollowSomeoneNew opens the screen to enter an invite code
 * @param onSignedOut called when nobody is signed in anymore: the list can't be read until they
 *   sign in again
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhoseCareSheet(
    viewModel: WhoseCareViewModel,
    currentUid: String,
    onDismiss: () -> Unit,
    onChoose: (FollowedPatient) -> Unit,
    onFollowSomeoneNew: () -> Unit,
    onSignedOut: () -> Unit,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  // As on the full screen: Retry can't work, so the caregiver goes to sign in
  LaunchedEffect(uiState.isSignedOut) { if (uiState.isSignedOut) onSignedOut() }
  // Opens whole: half of a phone held sideways shows only the first person
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val scope = rememberCoroutineScope()
  // What to do once the sheet has slid down: a tap there hides it like a swipe, then acts
  var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
  // Once only: the sheet's own dismissal and the end of the slide can both end it
  val finish = {
    val action = pending ?: onDismiss
    pending = null
    action()
  }
  val leaveThen: (() -> Unit) -> Unit = { action ->
    pending = action
    // Turned mid-slide, the sheet is open again with nothing done
    scope
        .launch { sheetState.hide() }
        .invokeOnCompletion { if (it == null && pending != null) finish() }
  }
  ModalBottomSheet(
      onDismissRequest = finish,
      sheetState = sheetState,
      containerColor = MaterialTheme.lakeColors.stone.page,
  ) {
    WhoseCareSheetContent(
        uiState = uiState,
        currentUid = currentUid,
        onChoose = { patient -> leaveThen { onChoose(patient) } },
        onDismiss = { leaveThen(onDismiss) },
        onFollowSomeoneNew = { leaveThen(onFollowSomeoneNew) },
        onRetry = viewModel::load,
        // The lake's boats are only on the tall header
        showsLakeHint = !isPaperLakeHeaderBand(),
    )
  }
}

/**
 * What the sheet shows in [uiState], without a ViewModel, so tests can check every state. The
 * person shown now only closes the sheet. "Follow someone new" stays under every state, so a list
 * that can't load never stops the caregiver from joining another circle.
 *
 * @param showsLakeHint whether the Overview's lake has boats, so the sheet can say they switch too
 */
@Composable
internal fun WhoseCareSheetContent(
    uiState: WhoseCareUiState,
    currentUid: String,
    onChoose: (FollowedPatient) -> Unit,
    onDismiss: () -> Unit,
    onFollowSomeoneNew: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    showsLakeHint: Boolean = false,
) {
  // Scrolls whole, so four people at a large font, or a phone held sideways, reach every row
  Column(
      modifier =
          modifier
              .fillMaxWidth()
              .verticalScroll(rememberScrollState())
              .padding(start = Spacing.lg, end = Spacing.lg, bottom = Spacing.xl)
              .testTag(C.Tag.whose_care_sheet),
      verticalArrangement = Arrangement.spacedBy(Spacing.sm),
  ) {
    Text(
        stringResource(R.string.whose_care_title),
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.padding(bottom = Spacing.xs).semantics { heading() },
    )
    when {
      uiState.isLoading ->
          Box(Modifier.fillMaxWidth().padding(Spacing.lg), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.size(PROGRESS).testTag(C.Tag.whose_care_loading))
          }
      uiState.hasError ->
          LakeMessageState(
              title = stringResource(R.string.whose_care_error),
              actionLabel = stringResource(R.string.whose_care_retry),
              onAction = onRetry,
              actionTestTag = C.Tag.whose_care_action,
              modifier = Modifier.testTag(C.Tag.whose_care_error),
          )
      // As on the full screen; without its Join button, since "Follow someone new" is below
      uiState.patients.isEmpty() && !uiState.isConfirmed ->
          LakeMessageState(
              title = stringResource(R.string.whose_care_unconfirmed_title),
              actionLabel = stringResource(R.string.whose_care_retry),
              onAction = onRetry,
              actionTestTag = C.Tag.whose_care_action,
              modifier = Modifier.testTag(C.Tag.whose_care_unconfirmed),
          )
      uiState.patients.isEmpty() ->
          LakeMessageState(
              title = stringResource(R.string.whose_care_empty_title),
              message = stringResource(R.string.whose_care_empty_body),
              modifier = Modifier.testTag(C.Tag.whose_care_empty),
          )
      else ->
          uiState.patients.forEach { patient ->
            val isCurrent = patient.uid == currentUid
            PersonRow(
                patient,
                isCurrent,
                news = uiState.news[patient.uid],
                today = uiState.today,
                onClick = { if (isCurrent) onDismiss() else onChoose(patient) },
            )
          }
    }
    FollowSomeoneNew(onFollowSomeoneNew)
    // Only where the lake has another boat to tap
    if (showsLakeHint && uiState.patients.size > 1 && !uiState.isLoading && !uiState.hasError) {
      Text(
          stringResource(R.string.whose_care_lake_hint),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(top = Spacing.xs).testTag(C.Tag.whose_care_lake_hint),
      )
    }
  }
}

/**
 * One person: their initial, first name and what they logged last, then a tick if shown now, a
 * chevron otherwise. Someone who shares nothing, or hasn't logged anything, has only their name.
 */
@Composable
private fun PersonRow(
    patient: FollowedPatient,
    isCurrent: Boolean,
    news: PatientNews?,
    today: LocalDate?,
    onClick: () -> Unit,
) {
  val highlight = if (isCurrent) MaterialTheme.colorScheme.surfaceContainerHigh else null
  Row(
      modifier =
          Modifier.fillMaxWidth()
              .heightIn(min = ROW_HEIGHT)
              .clip(MaterialTheme.shapes.large)
              .then(if (highlight != null) Modifier.background(highlight) else Modifier)
              // Screen readers say "selected" on the person shown now
              .selectable(selected = isCurrent, onClick = onClick)
              .padding(horizontal = Spacing.sm)
              .testTag(C.Tag.whoseCarePatient(patient.uid)),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(Spacing.md),
  ) {
    Monogram(patient.firstName.take(1).uppercase())
    Column(Modifier.weight(1f).padding(vertical = Spacing.sm)) {
      Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
      ) {
        Text(
            patient.firstName,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f, fill = false),
        )
        // Decorative: "New ·" in the line under the name says it
        if (news?.isNew == true)
            NewsDot(ROW_DOT, Modifier.testTag(C.Tag.whoseCareNewDot(patient.uid)))
      }
      if (news != null && today != null) NewsLine(news, today, patient.uid)
    }
    // Decorative: "selected" already says which one is shown
    Icon(
        painterResource(if (isCurrent) R.drawable.ic_check else R.drawable.ic_chevron_right),
        contentDescription = null,
        tint = MaterialTheme.lakeColors.primaryText,
    )
  }
}

/**
 * "Nausea 3/10 · 09:15", with "Yesterday at" or the day before the time when it wasn't today, and
 * "New ·" in bold when the caregiver hasn't seen it.
 */
@Composable
private fun NewsLine(news: PatientNews, today: LocalDate, uid: String) {
  val at = news.latest.at
  val time = at.format(symptomTimeFormatter)
  val whenLogged =
      if (at.toLocalDate() == today) time
      else
          stringResource(
              R.string.caregiver_overview_journal_at,
              dayLabel(at.toLocalDate(), today),
              time,
          )
  val summary = entrySummary(news.latest)
  Text(
      stringResource(
          if (news.isNew) R.string.whose_care_news_new else R.string.whose_care_news,
          summary,
          whenLogged,
      ),
      style = MaterialTheme.typography.bodyMedium,
      fontWeight = if (news.isNew) FontWeight.SemiBold else null,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.testTag(C.Tag.whoseCareNews(uid)),
  )
}

/** The dot that says someone logged something the caregiver hasn't seen; [size] across. */
@Composable
internal fun NewsDot(size: Dp, modifier: Modifier = Modifier) {
  Box(modifier.size(size).background(MaterialTheme.colorScheme.primary, CircleShape))
}

/** "+", "Follow someone new" and "Enter the invite code they shared". */
@Composable
private fun FollowSomeoneNew(onClick: () -> Unit) {
  Row(
      modifier =
          Modifier.fillMaxWidth()
              .heightIn(min = ROW_HEIGHT)
              .clip(MaterialTheme.shapes.large)
              .clickable(onClick = onClick)
              .padding(horizontal = Spacing.sm)
              .testTag(C.Tag.whose_care_follow_new),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(Spacing.md),
  ) {
    Box(
        Modifier.size(MONOGRAM_SIZE)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
      Icon(
          painterResource(R.drawable.ic_add),
          contentDescription = null,
          tint = MaterialTheme.lakeColors.primaryText,
      )
    }
    Column(Modifier.weight(1f).padding(vertical = Spacing.sm)) {
      Text(
          stringResource(R.string.whose_care_follow_new),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.lakeColors.primaryText,
      )
      Text(
          stringResource(R.string.whose_care_follow_new_hint),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

// 64 dp rows (design: M3, "Overview · Caregiver · Whose care? · Whose care? sheet")
private val ROW_HEIGHT = 64.dp
private val ROW_DOT = 10.dp
private val PROGRESS = 32.dp
