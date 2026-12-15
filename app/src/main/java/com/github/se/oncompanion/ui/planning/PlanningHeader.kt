// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.planning

import android.icu.text.DateIntervalFormat
import android.icu.util.Calendar
import android.icu.util.GregorianCalendar
import android.icu.util.TimeZone
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.session.SyncState
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.LARGE_FONT_SCALE
import com.github.se.oncompanion.ui.common.LakeTopAppBar
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import com.github.se.oncompanion.ui.common.formatDateHeading
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.full
import java.text.FieldPosition
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

/**
 * The List / 3 days / Week / Month pill that picks how Planning lays out its days. At a large font
 * it becomes two rows of two, so no label is cut. Stateless: the caller owns which view is shown,
 * so a later view can plug in without changing the switcher.
 *
 * @param selected the view shown now
 * @param onSelect called with the view the user taps
 */
@Composable
fun PlanningViewSwitcher(
    selected: PlanningView,
    onSelect: (PlanningView) -> Unit,
    modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  // At a large font a quarter of the width would break "Semaine" mid-word: two rows of two give
  // each label half the width, and a label that still doesn't fit wraps rather than being cut
  val twoRows = LocalDensity.current.fontScale >= LARGE_FONT_SCALE
  val perRow = if (twoRows) 2 else PlanningView.entries.size
  // Sized to the widest label when the caller doesn't set a width, so every segment is as wide
  Column(
      modifier
          .width(IntrinsicSize.Max)
          .clip(if (twoRows) MaterialTheme.shapes.extraLarge else MaterialTheme.shapes.full)
          .background(colors.surfaceVariant)
          .padding(Spacing.xxs)
          .selectableGroup()
          .testTag(C.Tag.planning_view_switcher)
  ) {
    PlanningView.entries.chunked(perRow).forEach { views ->
      // Every segment of a row grows to its tallest label
      Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
        views.forEach { view ->
          ViewSegment(view, view == selected, onSelect, Modifier.weight(1f).fillMaxHeight())
        }
      }
    }
  }
}

/** One view of [PlanningViewSwitcher]: its label, filled when [isSelected]. */
@Composable
private fun ViewSegment(
    view: PlanningView,
    isSelected: Boolean,
    onSelect: (PlanningView) -> Unit,
    modifier: Modifier,
) {
  val colors = MaterialTheme.colorScheme
  Box(
      modifier
          .clip(MaterialTheme.shapes.full)
          .background(if (isSelected) colors.primaryContainer else colors.surfaceVariant)
          .selectable(isSelected, role = Role.Tab, onClick = { onSelect(view) })
          .minimumInteractiveComponentSize()
          .padding(horizontal = Spacing.md)
          .testTag(view.tag()),
      contentAlignment = Alignment.Center,
  ) {
    Text(
        stringResource(view.label()),
        style = MaterialTheme.typography.labelLarge,
        color = if (isSelected) colors.onPrimaryContainer else colors.onSurfaceVariant,
        textAlign = TextAlign.Center,
    )
  }
}

/**
 * Planning's Paper lake band, like the other main tabs: the patient's or the caregiver's title. On
 * a short window the view switcher joins the bar, unless the font is large; the Add button does at
 * a large font in portrait, and in 3 days and Week on a short window, so it never floats over the
 * rows or the blocks.
 *
 * @param caregiverOf the first name of the patient a caregiver follows, `null` for a patient
 * @param view the view the switcher shows as selected
 * @param onSelectView called with the view the user taps in the switcher
 * @param switcherInBar whether the switcher goes in the bar, on a short window at a normal font:
 *   the bar's fixed height has no room for its labels at a large font
 * @param onAdd adds an appointment from the bar, `null` to keep the Add button floating
 * @param onBack goes back when Planning opens as a page of the patient's day, `null` on the tab
 * @param syncStatus the app's sync status, for the line under the title while a change waits
 */
@Composable
internal fun PlanningTopBar(
    caregiverOf: String?,
    view: PlanningView,
    onSelectView: (PlanningView) -> Unit,
    switcherInBar: Boolean,
    onAdd: (() -> Unit)?,
    onBack: (() -> Unit)? = null,
    syncStatus: SyncState = SyncState.SYNCED,
) {
  LakeTopAppBar(
      title =
          caregiverOf?.let { stringResource(R.string.planning_title_for, it) }
              ?: stringResource(R.string.planning_title),
      navigationIcon = {
        if (onBack != null) {
          IconButton(onBack, Modifier.testTag(C.Tag.planning_back)) {
            Icon(
                painterResource(R.drawable.ic_arrow_back),
                contentDescription = stringResource(R.string.planning_back),
            )
          }
        }
      },
      actions = {
        if (switcherInBar) PlanningViewSwitcher(view, onSelectView)
        if (onAdd != null) {
          val addLabel = stringResource(R.string.planning_add)
          IconButton(
              onAdd,
              Modifier.testTag(C.Tag.planning_add).semantics { contentDescription = addLabel },
          ) {
            Icon(painterResource(R.drawable.ic_add), contentDescription = null)
          }
        }
      },
      syncStatus = syncStatus,
  )
}

/**
 * Under the band: the view switcher when it isn't in the bar, the caregiver's sharing note, the
 * date controls, then the day's heading. Fixed in portrait; it scrolls with the agenda on short
 * windows.
 *
 * @param showSwitcher whether the switcher goes here rather than in the bar
 * @param withCalendar whether the date controls go here, `false` when the screen pins them on their
 *   own (at a large font)
 * @param withDays whether the week's days and the day's heading show, `false` in a grid, which
 *   shows its days itself
 */
@Composable
internal fun PlanningHeader(
    state: PlanningUiState,
    today: LocalDate,
    locale: Locale,
    actions: PlanningActions,
    caregiverOf: String?,
    showSwitcher: Boolean,
    onSelectView: (PlanningView) -> Unit,
    withCalendar: Boolean = true,
    withDays: Boolean = true,
) {
  val fullDate = displayDateTimeFormats().date(state.selectedDate)
  Column {
    if (showSwitcher) {
      PlanningViewSwitcher(
          state.view,
          onSelectView,
          Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.sm),
      )
    }
    // A caregiver only sees what the patient shares
    if (caregiverOf != null && !state.isNotShared) {
      Text(
          stringResource(R.string.caregiver_overview_shared_only, caregiverOf),
          Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.xs)
              .testTag(C.Tag.planning_shared_only),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    if (withCalendar) PlanningCalendar(state, today, locale, actions, withDays)
    if (!withDays) return@Column
    Text(
        if (state.selectedDate == today) stringResource(R.string.planning_today_date, fullDate)
        else fullDate,
        Modifier.padding(Spacing.lg).testTag(C.Tag.planning_heading),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

/**
 * The period's title with ‹ Today › to move between periods, then, with [withDays], the week's days
 * to pick one. The title is the month, or the range of days in 3 days and Week (see
 * [periodRangeTitle]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlanningCalendar(
    state: PlanningUiState,
    today: LocalDate,
    locale: Locale,
    actions: PlanningActions,
    withDays: Boolean = true,
) {
  Column {
    // When the month and ‹ Today › don't fit on one line (a large font on a small phone), the
    // buttons go under the month rather than squeezing it to a letter per line
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.lg),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      val isHourGrid = state.view == PlanningView.THREE_DAYS || state.view == PlanningView.WEEK
      Text(
          if (isHourGrid) periodRangeTitle(state.period, today, locale)
          else
              DateTimeFormatter.ofPattern("MMMM yyyy", locale)
                  .formatDateHeading(state.selectedDate),
          Modifier.align(Alignment.CenterVertically).testTag(C.Tag.planning_period_title),
          style = MaterialTheme.typography.titleMedium,
      )
      PeriodButtons(state, actions)
    }
    if (withDays) {
      WeekStrip(
          state.weekStart,
          state.selectedDate,
          today,
          locale,
          actions.onDateSelected,
      )
    }
  }
}

/**
 * ‹ Today ›: the previous period, today's and the next one. Month puts its + before them, on the
 * selected day, instead of a floating button.
 */
@Composable
private fun PeriodButtons(state: PlanningUiState, actions: PlanningActions) {
  val isMonth = state.view == PlanningView.MONTH
  val isThreeDays = state.view == PlanningView.THREE_DAYS
  Row(verticalAlignment = Alignment.CenterVertically) {
    val onAdd = actions.onAddAppointment?.takeIf { isMonth && state.canAdd }
    if (onAdd != null) {
      val addLabel = stringResource(R.string.planning_add)
      IconButton(
          { onAdd(state.addDate) },
          Modifier.testTag(C.Tag.planning_add).semantics { contentDescription = addLabel },
      ) {
        Icon(painterResource(R.drawable.ic_add), contentDescription = null)
      }
    }
    val previousLabel =
        stringResource(
            when {
              isMonth -> R.string.planning_previous_month
              isThreeDays -> R.string.planning_previous_three_days
              else -> R.string.planning_previous_week
            }
        )
    TextButton(
        actions.onPreviousPeriod,
        Modifier.testTag(C.Tag.planning_previous).semantics { contentDescription = previousLabel },
        enabled = state.canGoToPreviousPeriod,
    ) {
      Text("‹")
    }
    val todayLabel = stringResource(R.string.planning_go_today)
    TextButton(
        actions.onToday,
        Modifier.testTag(C.Tag.planning_today).semantics { contentDescription = todayLabel },
    ) {
      Text(stringResource(R.string.planning_today))
    }
    val nextLabel =
        stringResource(
            when {
              isMonth -> R.string.planning_next_month
              isThreeDays -> R.string.planning_next_three_days
              else -> R.string.planning_next_week
            }
        )
    TextButton(
        actions.onNextPeriod,
        Modifier.testTag(C.Tag.planning_next).semantics { contentDescription = nextLabel },
        enabled = state.canGoToNextPeriod,
    ) {
      Text("›")
    }
  }
}

/**
 * The days of [period] as [locale] writes a range: "7 – 9 December" in British English, "Dec 29,
 * 2026 – Jan 4, 2027" in American English, with the year only when they aren't all in [today]'s
 * year. The last day stops at 31 December 9999.
 */
internal fun periodRangeTitle(period: PlanningPeriod, today: LocalDate, locale: Locale): String {
  val last = minOf(period.end, PlanningDates.END_OF_MAX_DAY).minusDays(1)
  val thisYear = period.start.year == today.year && last.year == today.year
  return DateIntervalFormat.getInstance(if (thisYear) "dMMMM" else "yMMMMd", locale)
      .format(period.start.calendarDay(), last.calendarDay(), StringBuffer(), FieldPosition(0))
      .toString()
}

/**
 * This day in a Gregorian calendar with no switch to Julian dates, as `java.time` counts them, so a
 * day of year 1 reads as itself.
 */
private fun LocalDate.calendarDay(): Calendar =
    GregorianCalendar(TimeZone.GMT_ZONE).apply {
      gregorianChange = Date(Long.MIN_VALUE)
      clear()
      set(year, monthValue - 1, dayOfMonth)
    }

private fun PlanningView.label(): Int =
    when (this) {
      PlanningView.LIST -> R.string.planning_view_list
      PlanningView.THREE_DAYS -> R.string.planning_view_three_days
      PlanningView.WEEK -> R.string.planning_view_week
      PlanningView.MONTH -> R.string.planning_view_month
    }

/** The test tag of the view's segment in [PlanningViewSwitcher]. */
internal fun PlanningView.tag(): String =
    when (this) {
      PlanningView.LIST -> C.Tag.planning_view_list
      PlanningView.THREE_DAYS -> C.Tag.planning_view_three_days
      PlanningView.WEEK -> C.Tag.planning_view_week
      PlanningView.MONTH -> C.Tag.planning_view_month
    }
