// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import android.content.res.Resources
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.symptom.SummarySymptom
import com.github.se.oncompanion.model.symptom.Severity
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.severity
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.AddedBy
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import com.github.se.oncompanion.ui.common.rememberTimeColumnWidth
import com.github.se.oncompanion.ui.theme.Spacing
import java.time.LocalDate

/**
 * Each of [symptoms] in one white card (design: M3, "Symptoms · Summary · Filled"): its name, the
 * days of its first and last entry, its highest and latest strength, and how many times it was
 * logged.
 */
@Composable
internal fun SummarySymptoms(symptoms: List<SummarySymptom>, modifier: Modifier = Modifier) {
  Surface(
      modifier = modifier.fillMaxWidth(),
      shape = MaterialTheme.shapes.large,
      color = MaterialTheme.colorScheme.surfaceContainerLowest,
  ) {
    Column {
      symptoms.forEachIndexed { index, symptom ->
        if (index > 0) {
          HorizontalDivider(
              modifier = Modifier.padding(horizontal = Spacing.lg),
              color = MaterialTheme.colorScheme.outlineVariant,
          )
        }
        SymptomRow(symptom)
      }
    }
  }
}

@Composable
private fun SymptomRow(symptom: SummarySymptom) {
  val tag = listOfNotNull(symptom.type.name, symptom.otherName).joinToString("_")
  Row(
      modifier =
          Modifier.fillMaxWidth()
              .padding(horizontal = Spacing.lg, vertical = Spacing.md)
              .testTag(C.Tag.symptomSummarySymptom(tag)),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(Spacing.md),
  ) {
    Column(Modifier.weight(1f)) {
      Text(
          symptomName(symptom.type, symptom.otherName),
          style = MaterialTheme.typography.titleMedium,
      )
      Text(
          text = symptom.days(),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
          text = symptom.strengthLine(),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    val count =
        pluralStringResource(
            R.plurals.symptom_summary_symptom_count_description,
            symptom.count,
            symptom.count,
        )
    Text(
        text = stringResource(R.string.symptom_summary_symptom_count, symptom.count),
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.primary,
        // "Logged 9 times" rather than "9 multiplication sign"
        modifier = Modifier.semantics { contentDescription = count },
    )
  }
}

/** "29 Oct", "3 and 5 Nov" for two entries, or "12 Oct to 5 Nov". */
@Composable
private fun SummarySymptom.days(): String =
    daysBetween(
        firstDay,
        lastDay,
        if (count == 2) R.string.symptom_summary_symptom_two_days
        else R.string.symptom_summary_symptom_days,
    )

/** "Highest: Severe · Latest: Moderate", or that no strength was given. */
@Composable
private fun SummarySymptom.strengthLine(): String {
  val given = strengths ?: return stringResource(R.string.symptom_summary_symptom_no_strength)
  return stringResource(
      R.string.symptom_summary_symptom_strengths,
      stringResource(Severity.of(given.highest).label),
      stringResource(Severity.of(given.latest).label),
  )
}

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
 * their corners. [timeColumnWidth] is the list's, from [rememberSummaryTimeColumnWidth], so every
 * entry's title starts in the same place, whatever its time.
 */
@Composable
internal fun SummaryEntryRow(
    journalEntry: JournalEntry,
    isFirst: Boolean,
    isLast: Boolean,
    timeColumnWidth: Dp,
) {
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
            modifier = Modifier.width(timeColumnWidth),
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
@Composable private fun SymptomEntry.details(): String? = details(LocalResources.current)

/** How strong it was in words, then its notes in full, read from [resources]; `null` without. */
internal fun SymptomEntry.details(resources: Resources): String? {
  val strength = strengthsInWords(resources) ?: severity?.let { resources.getString(it.label) }
  val notes = notes?.trim()?.takeIf { it.isNotEmpty() }
  return listOfNotNull(strength, notes).reduceOrNull { all, part ->
    resources.getString(R.string.symptom_journal_summary, all, part)
  }
}

/**
 * The column of the times of every entry in [days], as wide as the widest ("12:30 PM"), so the
 * titles of the whole list line up.
 */
@Composable
internal fun rememberSummaryTimeColumnWidth(days: List<JournalDay>): Dp {
  val formats = displayDateTimeFormats()
  return rememberTimeColumnWidth(
      days.flatMap { day -> day.entries.map { formats.time(it.time) } },
      MaterialTheme.typography.titleSmall,
      minWidth = MIN_TIME_WIDTH,
  )
}

// The narrowest column of the entries' times
private val MIN_TIME_WIDTH = 56.dp
