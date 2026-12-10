// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.overview.caregiver

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.carecircle.label
import com.github.se.oncompanion.ui.common.LakeMessageState
import com.github.se.oncompanion.ui.common.hiddenPlanningText
import com.github.se.oncompanion.ui.overview.MedicationsCard
import com.github.se.oncompanion.ui.overview.NextUpCard
import com.github.se.oncompanion.ui.overview.NothingPlannedCard
import com.github.se.oncompanion.ui.overview.OverviewShortcut
import com.github.se.oncompanion.ui.overview.Shortcuts
import com.github.se.oncompanion.ui.overview.TodayItemKind
import com.github.se.oncompanion.ui.overview.cardBorder
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.cardDetail
import com.github.se.oncompanion.ui.theme.cardEyebrow
import com.github.se.oncompanion.ui.theme.lakeColors
import com.github.se.oncompanion.ui.tour.tourTarget

/**
 * "Alex's day" and what Alex shares of it: Next up while they share their planning, today's
 * medications (read-only) while they share their prescriptions, their newest journal entry while
 * they share their symptoms, a locked card for each section they keep private, under a line saying
 * only they can change it.
 */
@Composable
internal fun CaregiverDay(
    uiState: CaregiverOverviewUiState,
    patientName: String,
    actions: CaregiverOverviewActions,
    modifier: Modifier = Modifier,
) {
  Column(
      modifier
          .fillMaxWidth()
          .padding(horizontal = Spacing.lg)
          .padding(top = Spacing.lg, bottom = Spacing.lg),
      verticalArrangement = Arrangement.spacedBy(Spacing.md),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(
          stringResource(R.string.caregiver_overview_day, patientName),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
          modifier = Modifier.weight(1f).testTag(C.Tag.caregiver_overview_day_title),
      )
      // Only with something to do, never a pill that opens an empty sheet
      if (uiState.showsHelp) HelpPill(patientName, actions.onWriteNote, actions.onOpenHelp)
    }
    when {
      uiState.hasError ->
          LakeMessageState(
              title = stringResource(R.string.caregiver_overview_error_title, patientName),
              message = stringResource(R.string.overview_error_hint_caregiver),
              actionLabel = stringResource(R.string.overview_retry),
              onAction = actions.onRetry,
              actionTestTag = C.Tag.caregiver_overview_retry,
              modifier = Modifier.testTag(C.Tag.caregiver_overview_error),
          )
      uiState.isLoading ->
          Box(Modifier.fillMaxWidth().heightIn(min = 160.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(Modifier.testTag(C.Tag.caregiver_overview_loading))
          }
      else -> SharedDay(uiState, patientName, actions)
    }
    // Until the day has a card for each, the shared sections keep their tiles, as before; the
    // journal card already opens the symptoms, and the medications card, while it shows, the
    // prescriptions
    val tiles =
        OverviewShortcut.entries.filter {
          it.section != null &&
              it != OverviewShortcut.SYMPTOMS &&
              !(it == OverviewShortcut.PRESCRIPTIONS && uiState.showsMedications) &&
              uiState.sections[it.section] == SectionVisibility.SHOWN
        }
    if (tiles.isNotEmpty()) Shortcuts(actions.onOpenShortcut, tiles, withQuestion = false)
  }
}

/**
 * The sections of the day in their order: what is shared, or a locked card in its place. Together,
 * so the guided tour rings them as one.
 */
@Composable
private fun SharedDay(
    uiState: CaregiverOverviewUiState,
    patientName: String,
    actions: CaregiverOverviewActions,
) =
    Column(
        Modifier.testTag(C.Tag.caregiver_overview_shared_day)
            .tourTarget(C.Tag.caregiver_overview_shared_day),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
      SharedSections(uiState, patientName, actions)
    }

@Composable
private fun SharedSections(
    uiState: CaregiverOverviewUiState,
    patientName: String,
    actions: CaregiverOverviewActions,
) {
  if (uiState.privateSections.isNotEmpty()) {
    Text(
        stringResource(R.string.caregiver_overview_shared_only, patientName),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag(C.Tag.caregiver_overview_shared_only),
    )
  }
  uiState.sections.forEach { (section, visibility) ->
    when {
      visibility == SectionVisibility.PRIVATE -> PrivateCard(section, patientName)
      // The other shared sections get their cards in the next steps of the redesign
      section == CarePermission.PLANNING -> PlanningCard(uiState, patientName, actions)
      // Also on a day without medications, saying so
      section == CarePermission.PRESCRIPTIONS && uiState.showsMedications ->
          MedicationsCard(
              uiState.todayMedications,
              onOpenLink = { actions.onOpenShortcut(OverviewShortcut.PRESCRIPTIONS) },
              doseActions = null,
              modifier = Modifier,
          )
      section == CarePermission.SYMPTOMS ->
          JournalCard(uiState.latestEntry, uiState.now.toLocalDate(), actions.onOpenJournal)
    }
  }
}

/**
 * Next up, or when the patient has nothing coming "Nothing planned today", or "Nothing else today"
 * once something planned today has started; "Nothing shared today" when the patient keeps their
 * events private, as Next up can't know their day is free.
 */
@Composable
private fun PlanningCard(
    uiState: CaregiverOverviewUiState,
    patientName: String,
    actions: CaregiverOverviewActions,
) {
  val nextUp = uiState.nextUp
  if (nextUp == null) {
    NothingPlannedCard(
        uiState.dayStarted,
        actions.onOpenPlanning,
        Modifier,
        hidden =
            if (uiState.hidesEvents) hiddenPlanningText(patientName, setOf(CarePermission.EVENTS))
            else null,
    )
    return
  }
  NextUpCard(
      nextUp,
      uiState.now.toLocalDate(),
      onOpenPlanning = actions.onOpenPlanning,
      onOpen = {
        if (nextUp.kind == TodayItemKind.EVENT) actions.onOpenEvent(nextUp.id)
        else actions.onOpenAppointment(nextUp.id)
      },
      modifier = Modifier,
  )
}

/** "Planning · Alex keeps this private", in place of a section the patient doesn't share. */
@Composable
private fun PrivateCard(section: CarePermission, patientName: String) {
  Surface(
      modifier = Modifier.fillMaxWidth().testTag(C.Tag.caregiverOverviewPrivate(section.name)),
      shape = MaterialTheme.shapes.large,
      color = MaterialTheme.lakeColors.stone.card,
      border = cardBorder(),
  ) {
    Row(
        Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
      // The text says it is private: the lock is decorative
      Icon(
          painterResource(R.drawable.ic_lock),
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(LOCK_SIZE),
      )
      Column {
        Text(
            stringResource(section.label),
            style = MaterialTheme.typography.cardEyebrow,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            stringResource(R.string.caregiver_overview_private, patientName),
            style = MaterialTheme.typography.cardDetail,
            color = MaterialTheme.colorScheme.onSurface,
        )
      }
    }
  }
}

/** The lock, 20 dp. */
private val LOCK_SIZE = 20.dp
