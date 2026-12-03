// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.planning

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.planning.PlanningItem
import com.github.se.oncompanion.model.planning.PlanningSource
import com.github.se.oncompanion.model.planning.PlanningTiming
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.AddedBy
import com.github.se.oncompanion.ui.common.DoseActions
import com.github.se.oncompanion.ui.common.DoseTickButton
import com.github.se.oncompanion.ui.common.DosesLine
import com.github.se.oncompanion.ui.common.LARGE_FONT_SCALE
import com.github.se.oncompanion.ui.common.StoneCard
import com.github.se.oncompanion.ui.common.TodayMedication
import com.github.se.oncompanion.ui.common.rememberDayFormatter
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.cardItem
import com.github.se.oncompanion.ui.theme.lakeColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * One entry of the Planning list: its time on the left, then a card with the kind's disc, the title
 * and a line saying where it stands. An appointment or event says "In 2 h", "Happening now · until
 * 15:00" or nothing, and is muted once over; a medication says its recorded frequency. Today, a
 * medication whose doses the patient ticks has the Overview's line instead (its frequency in words,
 * the bar and "1 of 3") and ends with its round dose button.
 *
 * At a large font the time goes above the card, as on the Overview, so the title keeps its width.
 * The time is part of the row: a screen reader reads it with the card, and a tap on it opens the
 * entry too.
 *
 * @param now the time the status is worked out at; the screen moves it on each minute
 * @param isToday the agenda shows today: a medication's time says "Today"
 * @param timeColumnWidth the list's column of times, from [rememberTimeColumnWidth]
 * @param onClick opens the entry's page, or `null` when it has none
 * @param medication this entry's doses today, or `null` on another day or for another kind
 * @param doseActions ticks and the doses sheet; `null` shows no dose button. A caregiver's rows
 *   never have a [medication] to tick
 */
@Composable
internal fun PlanningRow(
    item: PlanningItem,
    now: Instant,
    zoneId: ZoneId,
    timeFormatter: DateTimeFormatter,
    isToday: Boolean,
    timeColumnWidth: Dp,
    onClick: (() -> Unit)?,
    medication: TodayMedication? = null,
    doseActions: DoseActions? = null,
) {
  val timed = item.timing as? PlanningTiming.Timed
  val status = timed?.rowStatus(now, zoneId)
  val time = timed?.instant?.atZone(zoneId)?.format(timeFormatter)
  val timeText = time ?: stringResource(R.string.planning_today).takeIf { isToday }
  val timeColor =
      if (status.isSoon() || (timed == null && isToday)) MaterialTheme.lakeColors.primaryText
      else MaterialTheme.colorScheme.onSurfaceVariant
  val timeLabel =
      @Composable { modifier: Modifier ->
        timeText?.let {
          Text(it, modifier, color = timeColor, style = MaterialTheme.typography.labelLarge)
        }
      }
  // One node for the time and the card; the card shows the ripple, inside its rounded corners
  val interaction = remember { MutableInteractionSource() }
  val rowModifier =
      Modifier.testTag(C.Tag.planningItem(item.key))
          .then(
              if (onClick == null) Modifier.semantics(mergeDescendants = true) {}
              else Modifier.clickable(interaction, indication = null, onClick = onClick)
          )
  val card =
      @Composable { modifier: Modifier ->
        RowCard(
            item,
            status,
            timeFormatter,
            zoneId,
            onClick != null,
            interaction,
            modifier,
            medication,
            doseActions,
        )
      }
  // At a large font the time goes above the card, so a long title isn't squeezed
  if (LocalDensity.current.fontScale >= LARGE_FONT_SCALE) {
    Column(rowModifier, verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
      timeLabel(Modifier)
      card(Modifier)
    }
  } else {
    Row(
        rowModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
      Box(Modifier.width(timeColumnWidth)) { timeLabel(Modifier) }
      card(Modifier.weight(1f))
    }
  }
}

/**
 * The card: disc, title, status line, who added it, then the dose button, or a chevron when it
 * opens a page. [interaction] is the row's: a tap anywhere on the row ripples here.
 */
@Composable
private fun RowCard(
    item: PlanningItem,
    status: PlanningRowStatus?,
    timeFormatter: DateTimeFormatter,
    zoneId: ZoneId,
    showChevron: Boolean,
    interaction: MutableInteractionSource,
    modifier: Modifier,
    medication: TodayMedication?,
    doseActions: DoseActions?,
) {
  val past = status == PlanningRowStatus.Past
  // Today's doses, when the patient can tick them here
  val doses = medication?.takeIf { it.dosesPerDay != null && doseActions != null }
  StoneCard(modifier) {
    Row(
        Modifier.indication(interaction, ripple())
            .padding(horizontal = Spacing.md, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
      KindDisc(item.source, past)
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
        Text(
            item.title,
            style = MaterialTheme.typography.cardItem,
            color =
                if (past) MaterialTheme.colorScheme.onSurfaceVariant
                else MaterialTheme.colorScheme.onSurface,
        )
        when {
          doses != null -> DosesLine(doses, readOnly = false)
          item.source is PlanningSource.Medication -> MedicationLine(item.frequency)
          else -> StatusLine(status, item.subtitle, timeFormatter, zoneId)
        }
        // An entry a caregiver added says who did, and a prescription whether the patient
        // confirmed it
        item.addedByName?.let { AddedBy(it, isConfirmed = item.isConfirmed) }
      }
      if (doses != null && doseActions != null) {
        DoseTickButton(doses, doseActions)
      } else if (showChevron) {
        Icon(
            painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(CHEVRON_SIZE),
        )
      }
    }
  }
}

/**
 * The kind's icon in its color (appointment violet, event dawn, medication teal); gray once over.
 */
@Composable
private fun KindDisc(source: PlanningSource, past: Boolean) {
  val colors = MaterialTheme.colorScheme
  val (icon, label, container, content) =
      when (source) {
        is PlanningSource.Appointment ->
            DiscStyle(
                R.drawable.ic_calendar_month,
                R.string.planning_type_appointment,
                colors.tertiaryContainer,
                colors.onTertiaryContainer,
            )
        is PlanningSource.Event ->
            DiscStyle(
                R.drawable.ic_event,
                R.string.planning_type_event,
                colors.secondaryContainer,
                colors.onSecondaryContainer,
            )
        is PlanningSource.Medication ->
            DiscStyle(
                R.drawable.ic_medication,
                R.string.planning_type_medication,
                colors.primaryContainer,
                colors.onPrimaryContainer,
            )
      }
  Box(
      Modifier.size(DISC_SIZE)
          .background(if (past) colors.surfaceContainerHigh else container, CircleShape),
      contentAlignment = Alignment.Center,
  ) {
    Icon(
        painterResource(icon),
        contentDescription = stringResource(label),
        tint = if (past) colors.onSurfaceVariant else content,
        modifier = Modifier.size(DISC_ICON_SIZE),
    )
  }
}

private data class DiscStyle(
    val icon: Int,
    val label: Int,
    val container: Color,
    val content: Color,
)

/**
 * "In 2 h · Cabinet Rive" or "Happening now · until 15:00", the state in teal; just the detail on a
 * later day or once over.
 */
@Composable
private fun StatusLine(
    status: PlanningRowStatus?,
    detail: String?,
    timeFormatter: DateTimeFormatter,
    zoneId: ZoneId,
) {
  val state =
      when (status) {
        is PlanningRowStatus.InMinutes ->
            pluralStringResource(
                R.plurals.planning_in_minutes,
                status.minutes.toInt(),
                status.minutes,
            )
        is PlanningRowStatus.InHours ->
            pluralStringResource(R.plurals.planning_in_hours, status.hours.toInt(), status.hours)
        is PlanningRowStatus.HappeningNow -> stringResource(R.string.planning_happening_now)
        else -> null
      }
  val weekday = rememberDayFormatter("EEE")
  val date = rememberDayFormatter("MMMd")
  val after =
      (status as? PlanningRowStatus.HappeningNow)?.let {
        val end = it.until.atZone(zoneId)
        val time = end.format(timeFormatter)
        // An event over several days says which day it ends: "until Wed 10:00", or its date
        val until =
            when (it.endDay) {
              EndDay.TODAY -> time
              EndDay.THIS_WEEK ->
                  stringResource(R.string.planning_day_time, end.format(weekday), time)
              // Kept on one line, like the rest of "until …"
              EndDay.LATER ->
                  stringResource(
                      R.string.planning_day_time,
                      end.format(date).replace(' ', '\u00A0'),
                      time,
                  )
            }
        stringResource(R.string.planning_until, until)
      } ?: detail?.takeIf { it.isNotBlank() }
  val text =
      when {
        state != null && after != null ->
            stringResource(R.string.planning_status_detail, state, after)
        else -> state ?: after
      } ?: return
  val teal = MaterialTheme.lakeColors.primaryText
  val live = status is PlanningRowStatus.HappeningNow
  val style =
      MaterialTheme.typography.bodyMedium.copy(
          textIndent = if (live) TextIndent(firstLine = LIVE_DOT_INDENT) else TextIndent.None
      )
  val measurer = rememberTextMeasurer()
  BoxWithConstraints {
    // When "state · detail" doesn't fit on one line, the detail goes on the next one, without the
    // "·" left hanging at the end of the first. Measured before drawing, so no frame shows that
    val width = constraints.maxWidth
    val wraps =
        remember(text, state, width, style, measurer) {
          measurer
              .measure(
                  highlighted(text, state, teal),
                  style,
                  constraints = Constraints(maxWidth = width),
              )
              .lineCount > 1
        }
    if (wraps && state != null && after != null) {
      Column {
        StatusText(state, state, style)
        StatusText(after, null, style.copy(textIndent = TextIndent.None))
      }
    } else {
      StatusText(text, state, style)
    }
    // The live dot of Happening now, teal without a halo, centered on the first line
    if (live) {
      val lineHeight = with(LocalDensity.current) { style.lineHeight.toDp() }
      Box(
          Modifier.padding(top = (lineHeight - LIVE_DOT_SIZE) / 2)
              .size(LIVE_DOT_SIZE)
              .background(teal, CircleShape)
      )
    }
  }
}

/** [text] with [state] in teal wherever it is in it, so a reordered translation still works. */
private fun highlighted(text: String, state: String?, teal: Color): AnnotatedString =
    buildAnnotatedString {
      append(text)
      val start = state?.let { text.indexOf(it) } ?: -1
      if (state != null && start >= 0) {
        addStyle(
            SpanStyle(color = teal, fontWeight = FontWeight.SemiBold),
            start,
            start + state.length,
        )
      }
    }

/** One line of a row's status in [style], with [state] in teal (see [highlighted]). */
@Composable
private fun StatusText(text: String, state: String?, style: TextStyle) {
  Text(
      highlighted(text, state, MaterialTheme.lakeColors.primaryText),
      style = style,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
}

/** A medication's frequency as recorded, never read into times or doses. */
@Composable
private fun MedicationLine(frequency: String?) {
  Text(
      frequency?.takeIf { it.isNotBlank() }?.let { stringResource(R.string.planning_frequency, it) }
          ?: stringResource(R.string.planning_frequency_unspecified),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
}

/**
 * The width of the list's column of times: its widest time, at least 52 dp (DESIGN.md: the column
 * grows with the text so titles align). Every row gets it, so a wide time ("12:30 PM",
 * "Aujourd’hui") moves every card, not just its own.
 */
@Composable
internal fun rememberTimeColumnWidth(times: List<String>): Dp {
  val measurer = rememberTextMeasurer()
  val style = MaterialTheme.typography.labelLarge
  val density = LocalDensity.current
  return remember(times, style, density) {
    val widest = times.maxOfOrNull { measurer.measure(it, style).size.width } ?: 0
    maxOf(TIME_COLUMN_WIDTH, with(density) { widest.toDp() })
  }
}

/** Whether the row says it is coming up today or under way, so its time is teal. */
private fun PlanningRowStatus?.isSoon(): Boolean =
    this is PlanningRowStatus.InMinutes ||
        this is PlanningRowStatus.InHours ||
        this is PlanningRowStatus.HappeningNow

/** The narrowest column of times (DESIGN.md: at least 52 dp). */
private val TIME_COLUMN_WIDTH = 52.dp

/** The kind's disc and its icon. */
private val DISC_SIZE = 36.dp
private val DISC_ICON_SIZE = 18.dp

/** The chevron of an entry that opens a page. */
private val CHEVRON_SIZE = 20.dp

/** The live dot before "Happening now", and the room the first line leaves it. */
private val LIVE_DOT_SIZE = 8.dp
private val LIVE_DOT_INDENT = 14.sp
