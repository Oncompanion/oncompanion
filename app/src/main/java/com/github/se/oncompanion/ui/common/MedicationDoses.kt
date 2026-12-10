// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.medication.DoseCondition
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.cardChip
import com.github.se.oncompanion.ui.theme.cardItem
import com.github.se.oncompanion.ui.theme.full
import com.github.se.oncompanion.ui.theme.lakeColors

/**
 * What the patient can do with the doses on their medications (the Overview's card, today's entries
 * in Planning); a caregiver's rows have none.
 *
 * @property onTickDose ticks the next dose of a medication, by its ID, or unticks one taken once a
 *   day
 * @property onOpenDoses opens the sheet to correct the doses of one taken several times a day
 */
data class DoseActions(
    val onTickDose: (String) -> Unit,
    val onOpenDoses: (String) -> Unit,
)

/**
 * A medication's name, then its frequency as a chip and, when its doses can be ticked, a bar with
 * one segment per dose and the round button at the end of the row. Taken once a day, the row and
 * the button toggle the dose. Several times a day, the button ticks the next one and "1 of 3" says
 * where the patient is; the row, and the button once all are taken, open the sheet to correct them.
 *
 * Without [actions] (a caregiver's card), the row only shows where the patient is: no button, not
 * clickable, and "0 of 1" also for a medication taken once a day, since no button says it.
 */
@Composable
internal fun MedicationRow(medication: TodayMedication, actions: DoseActions?) {
  val doses = medication.dosesPerDay
  val tick: () -> Unit = { actions?.onTickDose?.invoke(medication.medicationId) }
  val open: () -> Unit = { actions?.onOpenDoses?.invoke(medication.medicationId) }
  val label = doseButtonLabel(medication)
  Row(
      Modifier.testTag(C.Tag.overviewMedication(medication.key))
          .then(
              when {
                // Read-only: one stop for TalkBack, with nothing that sounds tappable
                actions == null -> Modifier.semantics(mergeDescendants = true) {}
                doses == null -> Modifier
                doses == 1 ->
                    Modifier.clickable(onClickLabel = label, role = Role.Button) { tick() }
                else ->
                    Modifier.clickable(
                        onClickLabel =
                            stringResource(R.string.overview_doses_correct, medication.name),
                        role = Role.Button,
                    ) {
                      open()
                    }
              }
          ),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
  ) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
      Text(
          medication.name,
          style = MaterialTheme.typography.cardItem,
          color = MaterialTheme.colorScheme.onSurface,
      )
      DosesLine(medication, readOnly = actions == null)
    }
    if (doses != null && actions != null) {
      DoseButton(medication, label, if (doses > 1 && medication.taken >= doses) open else tick)
    }
  }
}

/**
 * The frequency chip, then the bar and "1 of 3" under it (the count only when there are several
 * doses a day, or on a [readOnly] row), so a long frequency never squeezes the bar. With large text
 * the count goes under the bar too.
 */
@Composable
internal fun DosesLine(medication: TodayMedication, readOnly: Boolean) {
  val largeText = LocalDensity.current.fontScale >= LARGE_TEXT_SCALE
  val bar = Modifier.testTag(C.Tag.overviewDoseBar(medication.key))
  Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
    frequencyLabel(medication)?.let { FrequencyChip(it) }
    medication.dosesPerDay?.let { doses ->
      if (largeText) {
        DoseBar(doses, medication.taken, bar.fillMaxWidth(), SEGMENT_HEIGHT)
        DosesTaken(medication, readOnly)
      } else {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
          DoseBar(doses, medication.taken, bar.weight(1f), SEGMENT_HEIGHT)
          DosesTaken(medication, readOnly)
        }
      }
    }
  }
}

/**
 * "1 of 3", then "All taken", for a medication taken several times a day, or any with doses on a
 * [readOnly] row; nothing otherwise. Read-only, TalkBack hears "1 of 3 doses taken today": the bar
 * says nothing to it, and no button says it instead.
 */
@Composable
private fun DosesTaken(medication: TodayMedication, readOnly: Boolean) {
  val doses = medication.dosesPerDay ?: return
  if (doses == 1 && !readOnly) return
  val allTaken = medication.taken >= doses
  val spoken =
      pluralStringResource(R.plurals.overview_doses_taken_read_only, doses, medication.taken, doses)
  Text(
      if (allTaken) stringResource(R.string.overview_doses_all_taken)
      else stringResource(R.string.overview_doses_taken, medication.taken, doses),
      modifier = if (readOnly) Modifier.semantics { contentDescription = spoken } else Modifier,
      style = MaterialTheme.typography.bodyMedium,
      color =
          if (allTaken) MaterialTheme.lakeColors.primaryText
          else MaterialTheme.colorScheme.onSurfaceVariant,
  )
}

/**
 * One segment per dose of the day, the first [taken] filled, each [segmentHeight] high; the button,
 * or the count on a read-only row, says it to TalkBack.
 */
@Composable
internal fun DoseBar(doses: Int, taken: Int, modifier: Modifier, segmentHeight: Dp) {
  Row(modifier.clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
    repeat(doses) { index ->
      Box(
          Modifier.weight(1f)
              .height(segmentHeight)
              .background(
                  if (index < taken) MaterialTheme.colorScheme.primary
                  else MaterialTheme.lakeColors.stone.chip,
                  MaterialTheme.shapes.full,
              )
      )
    }
  }
}

/**
 * The round dose button alone, for a row that opens something else when tapped (a Planning entry
 * opens the medication's page). It ticks, or opens the sheet once every dose is taken, exactly like
 * the button of a [MedicationRow], and always says what it does to TalkBack. Since the row can't
 * open the sheet as on the Overview, a long press does, at any count, so a mistaken tick can be
 * undone; taken once a day, a tap already unticks it. Nothing without doses to tick.
 */
@Composable
internal fun DoseTickButton(medication: TodayMedication, actions: DoseActions) {
  val doses = medication.dosesPerDay ?: return
  val openSheet = { actions.onOpenDoses(medication.medicationId) }
  val onClick =
      if (doses > 1 && medication.taken >= doses) openSheet
      else {
        { actions.onTickDose(medication.medicationId) }
      }
  DoseButton(
      medication,
      doseButtonLabel(medication),
      onClick,
      alone = true,
      onLongClick = openSheet.takeIf { doses > 1 },
      longClickLabel = stringResource(R.string.overview_doses_correct, medication.name),
  )
}

/**
 * The round button at the end of a row: "+" until every dose is taken, then a filled check. Taken
 * once a day, the check unticks the dose; several times a day, it opens the sheet to correct them.
 *
 * @param alone the row around it does something else, so TalkBack hears the button itself
 * @param onLongClick what a long press does, named [longClickLabel] for TalkBack; none if `null`
 */
@Composable
private fun DoseButton(
    medication: TodayMedication,
    label: String,
    onClick: () -> Unit,
    alone: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    longClickLabel: String? = null,
) {
  val doses = medication.dosesPerDay ?: return
  val allTaken = medication.taken >= doses
  val disc =
      if (allTaken) Modifier.background(MaterialTheme.colorScheme.primary, CircleShape)
      else Modifier.border(DOSE_DISC_BORDER, MaterialTheme.lakeColors.primaryText, CircleShape)
  Box(
      Modifier.size(DOSE_BUTTON_SIZE)
          .clip(CircleShape)
          .testTag(C.Tag.overviewDoseButton(medication.key))
          .then(
              // Taken once a day, the row does the same: TalkBack stops on the row only, not twice
              if (doses == 1 && !alone) Modifier.clearAndSetSemantics {}
              else Modifier.semantics { contentDescription = label }
          )
          .combinedClickable(
              role = Role.Button,
              onLongClickLabel = longClickLabel.takeIf { onLongClick != null },
              onLongClick = onLongClick,
              onClick = onClick,
          ),
      contentAlignment = Alignment.Center,
  ) {
    Box(Modifier.size(DOSE_DISC_SIZE).then(disc), contentAlignment = Alignment.Center) {
      Icon(
          painterResource(if (allTaken) R.drawable.ic_check else R.drawable.ic_add),
          contentDescription = null,
          tint =
              if (allTaken) MaterialTheme.colorScheme.onPrimary
              else MaterialTheme.lakeColors.primaryText,
          modifier = Modifier.size(DOSE_ICON_SIZE),
      )
    }
  }
}

/** The recorded frequency ("Twice a day"), as a neutral chip. */
@Composable
private fun FrequencyChip(text: String) {
  Text(
      text,
      style = MaterialTheme.typography.cardChip,
      color = MaterialTheme.colorScheme.onSurface,
      modifier =
          Modifier.background(MaterialTheme.lakeColors.stone.chip, CHIP_SHAPE)
              .padding(horizontal = Spacing.md, vertical = Spacing.xs),
  )
}

/**
 * The medication's frequency in the card's own words ("Once a day" for "1-0-0", "3 times a day if
 * nauseous" for "1-1-1 si nausées"), or as written when it can't be reworded without losing
 * something (see [com.github.se.oncompanion.domain.medication.DoseCount.describe]).
 */
@Composable
internal fun frequencyLabel(medication: TodayMedication): String? {
  val doses = medication.dailyDoses ?: return medication.frequency
  val count =
      when (val perDay = doses.perDay) {
        null -> null
        1 -> stringResource(R.string.overview_frequency_once)
        2 -> stringResource(R.string.overview_frequency_twice)
        else -> pluralStringResource(R.plurals.overview_frequency_times, perDay, perDay)
      }
  val condition = doses.condition?.let { stringResource(conditionText(it)) }
  return when {
    condition == null -> count
    count == null -> condition.replaceFirstChar { it.uppercase() }
    else -> stringResource(R.string.overview_frequency_with_condition, count, condition)
  }
}

/** How the card says what a medication is taken on, after its doses a day. */
private fun conditionText(condition: DoseCondition): Int =
    when (condition) {
      DoseCondition.IF_NEEDED -> R.string.overview_condition_if_needed
      DoseCondition.IF_NAUSEOUS -> R.string.overview_condition_if_nauseous
      DoseCondition.IF_IN_PAIN -> R.string.overview_condition_if_in_pain
      DoseCondition.IF_FEVERISH -> R.string.overview_condition_if_feverish
      DoseCondition.IF_ANXIOUS -> R.string.overview_condition_if_anxious
      DoseCondition.IF_VOMITING -> R.string.overview_condition_if_vomiting
      DoseCondition.FOR_SLEEP -> R.string.overview_condition_for_sleep
    }

/** What the dose button does and where the patient is, for TalkBack. */
@Composable
private fun doseButtonLabel(medication: TodayMedication): String {
  val doses = medication.dosesPerDay ?: return ""
  val name = medication.name
  return when {
    doses == 1 && medication.taken >= 1 -> stringResource(R.string.overview_dose_untick, name)
    doses == 1 -> stringResource(R.string.overview_dose_tick_once, name)
    medication.taken >= doses -> stringResource(R.string.overview_doses_all_taken_of, name)
    // A plural: "taken" can depend on the number in other languages
    else ->
        pluralStringResource(
            R.plurals.overview_dose_tick,
            medication.taken,
            name,
            medication.taken,
            doses,
        )
  }
}

/** From this font scale, the bar and the count go under the frequency chip. */
private const val LARGE_TEXT_SCALE = 1.5f

/** The dose segments: 6 dp high, fully rounded. */
private val SEGMENT_HEIGHT = 6.dp

/** The dose button's 48 dp touch target, around the 36 dp disc and 20 dp icon. */
private val DOSE_BUTTON_SIZE = 48.dp
private val DOSE_DISC_SIZE = 36.dp
private val DOSE_ICON_SIZE = 20.dp

/** The outline of the "+" disc. */
private val DOSE_DISC_BORDER = 1.5.dp

/** The frequency chip: 14 dp corners. */
private val CHIP_SHAPE = RoundedCornerShape(14.dp)
