// Co-authored-by: Claude Code <noreply@anthropic.com>

// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.carecircle

import androidx.compose.foundation.background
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.github.se.oncompanion.ui.common.ActionSheet
import com.github.se.oncompanion.ui.common.ActionSheetRow
import com.github.se.oncompanion.ui.common.LakeMessageState
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import com.github.se.oncompanion.ui.common.isPaperLakeHeaderBand
import com.github.se.oncompanion.ui.overview.entrySummary
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.lakeColors
import com.github.se.oncompanion.ui.tour.tourTarget
import java.time.LocalDate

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
 * caregiver follows, each with what they did last, an entry or a prescription answer ("New ·" and a
 * dot when the caregiver hasn't seen it), the one shown now ticked, then "Follow someone new".
 *
 * @param viewModel the people the caregiver follows
 * @param currentUid the patient whose day the Overview shows
 * @param onDismiss closes the sheet
 * @param onChoose shows another person's day
 * @param onFollowSomeoneNew opens the screen to enter an invite code
 * @param onSignedOut called when nobody is signed in anymore: the list can't be read until they
 *   sign in again
 */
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
  ActionSheet(onDismiss = onDismiss) { leaveThen ->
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
    // The people and how to follow another, as the guided tour rings them
    Column(
        Modifier.testTag(C.Tag.whose_care_people).tourTarget(C.Tag.whose_care_people),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
      WhoseCarePeople(uiState, currentUid, onChoose, onDismiss, onRetry)
      FollowSomeoneNew(onFollowSomeoneNew)
    }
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

/** The people, each a row, or what stands in their place while they load or can't. */
@Composable
private fun WhoseCarePeople(
    uiState: WhoseCareUiState,
    currentUid: String,
    onChoose: (FollowedPatient) -> Unit,
    onDismiss: () -> Unit,
    onRetry: () -> Unit,
) {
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
}

/**
 * One person: their initial, first name and what they did last, then a tick if shown now, a chevron
 * otherwise. Someone who shares nothing, or has no news yet, has only their name.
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
 * "Nausea 3/10 · 09:15" or "Accepted your prescription · 10:05", with "Yesterday at" or the day
 * before the time when it wasn't today, and "New ·" in bold when the caregiver hasn't seen it.
 */
@Composable
private fun NewsLine(news: PatientNews, today: LocalDate, uid: String) {
  val at = news.latest.at
  val formats = displayDateTimeFormats()
  val date = at.toLocalDate()
  val time = formats.time(at.toLocalTime())
  val whenLogged =
      if (date == today) time
      else
          stringResource(
              R.string.caregiver_overview_journal_at,
              if (date == today.minusDays(1)) stringResource(R.string.symptom_journal_yesterday)
              else formats.date(date),
              time,
          )
  val summary =
      when (val latest = news.latest) {
        is LatestNews.Logged -> entrySummary(latest.entry)
        is LatestNews.Answered ->
            stringResource(
                if (latest.accepted) R.string.whose_care_news_accepted
                else R.string.whose_care_news_rejected
            )
      }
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
  ActionSheetRow(
      icon = R.drawable.ic_add,
      title = stringResource(R.string.whose_care_follow_new),
      hint = stringResource(R.string.whose_care_follow_new_hint),
      onClick = onClick,
      modifier = Modifier.testTag(C.Tag.whose_care_follow_new),
  )
}

// 64 dp rows (design: M3, "Overview · Caregiver · Whose care? · Whose care? sheet")
private val ROW_HEIGHT = 64.dp
private val ROW_DOT = 10.dp
private val PROGRESS = 32.dp
