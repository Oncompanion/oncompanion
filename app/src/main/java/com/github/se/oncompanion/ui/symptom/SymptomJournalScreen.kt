// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.severity
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.AddedBy
import com.github.se.oncompanion.ui.common.EmptyLake
import com.github.se.oncompanion.ui.common.LARGE_FONT_SCALE
import com.github.se.oncompanion.ui.common.LakeButton
import com.github.se.oncompanion.ui.common.LakeButtonDefaults
import com.github.se.oncompanion.ui.common.LakeButtonStyle
import com.github.se.oncompanion.ui.common.LakeMessageState
import com.github.se.oncompanion.ui.common.LakeTopAppBar
import com.github.se.oncompanion.ui.common.MessageArea
import com.github.se.oncompanion.ui.common.NotSharedMessage
import com.github.se.oncompanion.ui.common.RowChevron
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import com.github.se.oncompanion.ui.navigation.NavigationActions
import com.github.se.oncompanion.ui.navigation.Screen
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.elevation1
import com.github.se.oncompanion.ui.theme.full
import java.time.LocalDate
import kotlin.math.min

/**
 * The symptom journal: the user's symptoms grouped by day, newest first (design: M3, "Journal · My
 * symptoms"). Tapping one opens its detail, the add button opens the add symptom screen, and
 * "Symptoms summary" opens the summary to show their doctor.
 */
@Composable
fun SymptomJournalScreen(
    navigationActions: NavigationActions,
    modifier: Modifier = Modifier,
    viewModel: SymptomJournalViewModel = viewModel { SymptomJournalViewModel() },
    caregiverOf: String? = null,
    bottomBar: @Composable () -> Unit = {},
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  // Keeps "Today" and "Yesterday" right while the journal is on screen: refreshes when it comes
  // back, then at each midnight
  LifecycleResumeEffect(viewModel) {
    val following = viewModel.followToday()
    onPauseOrDispose { following.cancel() }
  }
  SymptomJournalContent(
      uiState = uiState,
      onBack = navigationActions::goBack,
      onEntryClick = { id -> navigationActions.navigateTo(Screen.symptomDetail(id)) },
      onAddClick = { navigationActions.navigateTo(Screen.symptomAdd()) },
      onRetry = viewModel::load,
      onSummaryClick = { navigationActions.navigateTo(Screen.symptomSummary()) },
      modifier = modifier,
      caregiverOf = caregiverOf,
      bottomBar = bottomBar,
  )
}

/**
 * Stateless content of the journal, so each state can be tested without a ViewModel.
 *
 * @param onEntryClick opens the entry with the given ID
 * @param onAddClick opens the add symptom screen
 * @param onRetry reloads the journal after an error
 * @param onSummaryClick opens the symptoms summary, when [SymptomJournalUiState.canOpenSummary]
 * @param caregiverOf the first name of the patient a caregiver follows, `null` for a patient
 * @param bottomBar the caregiver's bar, as the journal is a page of the patient's day; none for the
 *   patient
 */
@Composable
fun SymptomJournalContent(
    uiState: SymptomJournalUiState,
    onBack: () -> Unit,
    onEntryClick: (String) -> Unit,
    onAddClick: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onSummaryClick: () -> Unit = {},
    caregiverOf: String? = null,
    bottomBar: @Composable () -> Unit = {},
) {
  Scaffold(
      modifier = modifier.testTag(C.Tag.symptoms_screen),
      topBar = {
        LakeTopAppBar(
            title =
                caregiverOf?.let { stringResource(R.string.symptom_journal_title_for, it) }
                    ?: stringResource(R.string.symptoms_title),
            navigationIcon = { BackButton(onBack) },
        )
      },
      floatingActionButton = {
        // The patient, or a caregiver they let add symptoms
        if (uiState.canAdd) {
          // The screen's one filled button, floating with the app's only shadow
          LakeButton(
              text = stringResource(R.string.symptom_add_title),
              onClick = onAddClick,
              icon = painterResource(R.drawable.ic_add),
              modifier =
                  Modifier.elevation1(MaterialTheme.shapes.full).testTag(C.Tag.symptom_journal_add),
          )
        }
      },
      bottomBar = bottomBar,
  ) { innerPadding ->
    Box(Modifier.fillMaxSize().padding(innerPadding)) {
      when {
        uiState.isLoading ->
            CircularProgressIndicator(
                Modifier.align(Alignment.Center).testTag(C.Tag.symptom_journal_loading)
            )
        uiState.hasError ->
            MessageArea(Modifier.testTag(C.Tag.symptom_journal_error)) {
              LakeMessageState(
                  title =
                      caregiverOf?.let {
                        stringResource(R.string.symptom_journal_error_title_for, it)
                      } ?: stringResource(R.string.symptom_journal_error_title),
                  message = stringResource(R.string.symptom_error_hint),
                  actionLabel = stringResource(R.string.symptom_retry),
                  onAction = onRetry,
                  actionTestTag = C.Tag.symptom_journal_retry,
              )
            }
        // The patient a caregiver follows doesn't share their symptoms
        uiState.isNotShared && caregiverOf != null ->
            MessageArea { NotSharedMessage(caregiverOf, CarePermission.SYMPTOMS) }
        uiState.days.isEmpty() ->
            EmptyJournal(
                // A caregiver isn't told the symptoms are theirs to show their doctor
                hint =
                    caregiverOf?.let { stringResource(R.string.symptom_journal_empty_hint_for, it) }
                        ?: stringResource(R.string.symptom_journal_empty_hint),
                modifier = Modifier.align(Alignment.Center),
            )
        else ->
            JournalList(
                days = uiState.days,
                today = uiState.today,
                hasAddButton = uiState.canAdd,
                onEntryClick = onEntryClick,
                onSummaryClick = onSummaryClick.takeIf { uiState.canOpenSummary },
                caregiverOf = caregiverOf,
            )
      }
    }
  }
}

/** Nothing logged yet: the Empty lake, then what will appear here (DESIGN.md, "Empty"). */
@Composable
private fun EmptyJournal(hint: String, modifier: Modifier = Modifier) {
  Column(
      modifier =
          modifier
              .fillMaxWidth()
              .verticalScroll(rememberScrollState())
              .padding(Spacing.xl)
              .testTag(C.Tag.symptom_journal_empty),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(Spacing.sm),
  ) {
    EmptyLake(Modifier.padding(bottom = Spacing.sm))
    Text(
        text = stringResource(R.string.symptom_journal_empty_title),
        style = MaterialTheme.typography.titleLarge,
        textAlign = TextAlign.Center,
    )
    Text(
        text = hint,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
  }
}

/**
 * The days, newest first, each under its header with its entries in one white card, below the
 * week's card and "Symptoms summary" when [onSummaryClick] is given. Each entry stays its own lazy
 * item, so a long day still loads only what is on screen. The week's card names the patient
 * [caregiverOf] in their caregiver's view.
 */
@Composable
private fun JournalList(
    days: List<JournalDay>,
    today: LocalDate,
    hasAddButton: Boolean,
    onEntryClick: (String) -> Unit,
    onSummaryClick: (() -> Unit)?,
    caregiverOf: String?,
) {
  // The week's summary, if something was logged this week
  val week = remember(days, today) { weekSummaryOf(days, today) }
  LazyColumn(
      modifier = Modifier.fillMaxSize().testTag(C.Tag.symptom_journal_list),
      // The bottom padding keeps the last entry above the add button, when there is one
      contentPadding =
          PaddingValues(
              start = Spacing.lg,
              top = Spacing.sm,
              end = Spacing.lg,
              bottom =
                  if (hasAddButton) LakeButtonDefaults.MinHeight + Spacing.lg * 2 else Spacing.lg,
          ),
  ) {
    week?.let {
      item(key = "week") { WeekCard(it, Modifier.padding(top = Spacing.sm), caregiverOf) }
    }
    onSummaryClick?.let {
      item(key = "summary") {
        LakeButton(
            text = stringResource(R.string.symptom_summary_title),
            onClick = it,
            style = LakeButtonStyle.Outlined,
            modifier =
                Modifier.fillMaxWidth()
                    .padding(top = Spacing.md)
                    .testTag(C.Tag.symptom_journal_summary),
        )
      }
    }
    days.forEach { day ->
      item(key = "day-${day.date}") { DayHeader(day.date, today) }
      itemsIndexed(day.entries, key = { _, it -> it.entry.id }) { index, journalEntry ->
        EntryRow(
            journalEntry = journalEntry,
            isFirst = index == 0,
            isLast = index == day.entries.lastIndex,
            onClick = { onEntryClick(journalEntry.entry.id) },
        )
      }
    }
  }
}

/** "Today", "Yesterday" or the date, above the card of that day. */
@Composable
private fun DayHeader(date: LocalDate, today: LocalDate) {
  Text(
      text = dayLabel(date, today),
      style = MaterialTheme.typography.titleSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier =
          Modifier.padding(top = Spacing.md, bottom = Spacing.sm)
              .semantics { heading() }
              .testTag(C.Tag.symptomJournalDay(date.toString())),
  )
}

/**
 * One entry, as a row of its day's card: what it was, its severity and the start of its notes (if
 * given), who added it, the time, and a chevron to show it opens. Only the day's first and last
 * rows round their corners, and an inset divider splits the rows.
 */
@Composable
private fun EntryRow(
    journalEntry: JournalEntry,
    isFirst: Boolean,
    isLast: Boolean,
    onClick: () -> Unit,
) {
  val entry = journalEntry.entry
  val summary = entry.summary()
  val corners = MaterialTheme.shapes.large
  val square = CornerSize(0)
  val shape =
      corners.copy(
          topStart = if (isFirst) corners.topStart else square,
          topEnd = if (isFirst) corners.topEnd else square,
          bottomStart = if (isLast) corners.bottomStart else square,
          bottomEnd = if (isLast) corners.bottomEnd else square,
      )
  Surface(
      // Not Surface's onClick, which can't tell screen readers what the tap does
      modifier =
          Modifier.fillMaxWidth()
              .clip(shape)
              .clickable(
                  onClickLabel = stringResource(R.string.row_open),
                  role = Role.Button,
                  onClick = onClick,
              )
              .testTag(C.Tag.symptomJournalItem(entry.id)),
      shape = shape,
      color = MaterialTheme.colorScheme.surfaceContainerLowest,
  ) {
    Column {
      if (!isFirst) {
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = Spacing.lg),
            color = MaterialTheme.colorScheme.outlineVariant,
        )
      }
      // At a large font the time and the chevron go above the title, as on Planning, so the title
      // keeps the row's width and no word is cut
      val large = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
      Row(
          modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md),
          horizontalArrangement = Arrangement.spacedBy(Spacing.md),
          verticalAlignment = Alignment.CenterVertically,
      ) {
        SymptomTile(entry)
        Column(Modifier.weight(1f)) {
          if (large) TimeAndChevron(journalEntry, aboveTitle = true)
          Text(entry.title(), style = MaterialTheme.typography.titleMedium)
          summary?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
          }
          // A symptom a caregiver logged for the patient says who did
          journalEntry.addedByName?.let { AddedBy(it) }
        }
        // The time and the chevron keep their room: the title and summary give way
        if (!large) TimeAndChevron(journalEntry, aboveTitle = false)
      }
    }
  }
}

/**
 * The time of [journalEntry], then the chevron that shows its row opens: at the end of the row, or
 * [aboveTitle] spread over its width, the chevron still at the end.
 */
@Composable
private fun TimeAndChevron(journalEntry: JournalEntry, aboveTitle: Boolean) {
  Row(
      if (aboveTitle) Modifier.fillMaxWidth() else Modifier,
      horizontalArrangement =
          if (aboveTitle) Arrangement.SpaceBetween else Arrangement.spacedBy(Spacing.xs),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
        text = displayDateTimeFormats().time(journalEntry.time),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    RowChevron(Modifier.testTag(C.Tag.symptomJournalChevron(journalEntry.entry.id)))
  }
}

/**
 * The round tile at the start of a row: the icon of the entry's first symptom, with "+2" on its
 * corner when it has more (design: M3, "Journal · Icon per symptom"). The same color for every
 * entry so it never judges it. Decorative: the title says what was logged.
 */
@Composable
private fun SymptomTile(entry: SymptomEntry) {
  // Every saved entry has a symptom: SymptomEntry.isValid and the Firestore rules require one
  val first = entry.types.first()
  // A Box the tile's size, so the badge hangs over its corner without moving the title
  Box(Modifier.size(TILE_SIZE)) {
    Surface(
        modifier = Modifier.size(TILE_SIZE),
        shape = MaterialTheme.shapes.full,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
            painterResource(first.entryIcon),
            contentDescription = null,
            modifier = Modifier.size(TILE_ICON_SIZE).testTag(C.Tag.symptomIcon(first.name)),
        )
      }
    }
    if (entry.types.size > 1) {
      MoreBadge(
          count = entry.types.size - 1,
          modifier =
              Modifier.align(Alignment.BottomEnd)
                  .offset(BADGE_OVERHANG, BADGE_OVERHANG)
                  .testTag(C.Tag.symptomJournalMore(entry.id)),
      )
    }
  }
}

/**
 * How many more symptoms the entry has, "+2", in a Dusk pill ringed with the card's white so it
 * stands apart from the tile. Its text grows with the font only up to [MAX_BADGE_FONT_SCALE]: any
 * larger, it would hide the icon it sits on. Hidden from TalkBack, like the icon.
 */
@Composable
private fun MoreBadge(count: Int, modifier: Modifier) {
  val fontScale = LocalDensity.current.fontScale
  val shrink = min(fontScale, MAX_BADGE_FONT_SCALE) / fontScale
  val style = MaterialTheme.typography.labelSmall
  Box(
      modifier =
          modifier
              .semantics { hideFromAccessibility() }
              .background(
                  MaterialTheme.colorScheme.surfaceContainerLowest,
                  MaterialTheme.shapes.full,
              )
              .padding(Spacing.xxs)
              .background(MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.shapes.full)
              .defaultMinSize(minWidth = BADGE_MIN_SIZE, minHeight = BADGE_MIN_SIZE)
              .padding(horizontal = Spacing.xs),
      contentAlignment = Alignment.Center,
  ) {
    Text(
        text = stringResource(R.string.symptom_journal_more, count),
        style =
            style.copy(fontSize = style.fontSize * shrink, lineHeight = style.lineHeight * shrink),
        color = MaterialTheme.colorScheme.onTertiaryContainer,
    )
  }
}

/**
 * How strong it was in words, as entered: no color, no advice. Each symptom's strength ("Moderate
 * fatigue · mild nausea"), or for an entry saved before them its single severity ("Mild"). Then the
 * first line of the notes, so an "Other" entry shows which symptom it was without opening it.
 * `null` when the entry has neither.
 */
@Composable
private fun SymptomEntry.summary(): String? {
  val severity = strengthsInWords() ?: severity?.let { stringResource(it.label) }
  val notes = notes?.lineSequence()?.map { it.trim() }?.firstOrNull { it.isNotEmpty() }
  return if (severity != null && notes != null) {
    stringResource(R.string.symptom_journal_summary, severity, notes)
  } else {
    severity ?: notes
  }
}

// The round tile of the journal's rows, and its icon
private val TILE_SIZE = 40.dp
private val TILE_ICON_SIZE = 20.dp

// The "+2" badge: its smallest size, how far it hangs past the tile's corner, ring included, and
// the largest font scale its text follows
private val BADGE_MIN_SIZE = 16.dp
private val BADGE_OVERHANG = 6.dp
private const val MAX_BADGE_FONT_SCALE = 1.3f
