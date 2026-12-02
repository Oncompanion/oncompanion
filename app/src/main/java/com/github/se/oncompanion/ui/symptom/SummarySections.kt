// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.severity
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.AddedBy
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import com.github.se.oncompanion.ui.theme.Spacing
import java.time.LocalDate

/** "Today", "Yesterday" or the date, above the entries of that day. */
@Composable
internal fun SummaryDayHeader(date: LocalDate, today: LocalDate) {
  Text(
      text = dayLabel(date, today),
      style = MaterialTheme.typography.titleSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier =
          Modifier.padding(top = Spacing.md, bottom = Spacing.sm)
              .semantics { heading() }
              .testTag(C.Tag.symptomSummaryDay(date.toString())),
  )
}

/**
 * One entry, as a row of its day's card (design: M3, "Symptoms · Summary · Scrolled to the
 * entries"): its time, what was logged, how strong and the whole notes, so the doctor sees the
 * details, and who added it. Read-only: it opens nothing. Only the day's first and last rows round
 * their corners.
 */
@Composable
internal fun SummaryEntryRow(journalEntry: JournalEntry, isFirst: Boolean, isLast: Boolean) {
  val entry = journalEntry.entry
  val corners = MaterialTheme.shapes.large
  val square = CornerSize(0)
  Surface(
      modifier = Modifier.fillMaxWidth().testTag(C.Tag.symptomSummaryEntry(entry.id)),
      shape =
          corners.copy(
              topStart = if (isFirst) corners.topStart else square,
              topEnd = if (isFirst) corners.topEnd else square,
              bottomStart = if (isLast) corners.bottomStart else square,
              bottomEnd = if (isLast) corners.bottomEnd else square,
          ),
      color = MaterialTheme.colorScheme.surfaceContainerLowest,
  ) {
    Column {
      if (!isFirst) {
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = Spacing.lg),
            color = MaterialTheme.colorScheme.outlineVariant,
        )
      }
      Row(
          modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md),
          horizontalArrangement = Arrangement.spacedBy(Spacing.md),
      ) {
        Text(
            text = displayDateTimeFormats().time(journalEntry.time),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.widthIn(min = TIME_WIDTH),
        )
        Column(Modifier.weight(1f)) {
          Text(entry.title(), style = MaterialTheme.typography.titleMedium)
          entry.details()?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          journalEntry.addedByName?.let { AddedBy(it) }
        }
      }
    }
  }
}

/**
 * How strong it was in words, as entered ("Moderate fatigue · mild nausea", or the single severity
 * of an entry saved before strengths), then its notes in full. `null` when it has neither.
 */
@Composable
private fun SymptomEntry.details(): String? {
  val strength = strengthsInWords() ?: severity?.let { stringResource(it.label) }
  val notes = notes?.trim()?.takeIf { it.isNotEmpty() }
  return listOfNotNull(strength, notes).reduceOrNull { all, part ->
    stringResource(R.string.symptom_journal_summary, all, part)
  }
}

// The column of the entries' times, so their titles line up
private val TIME_WIDTH = 56.dp
