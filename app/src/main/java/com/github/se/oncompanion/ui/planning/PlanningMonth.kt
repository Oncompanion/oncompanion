// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.planning

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.github.se.oncompanion.R
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.full
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale

/**
 * Planning's Month: the grid of [state]'s month, then the selected day's line and its rows, as in
 * the List. The rows also stand in for the states the List has: placeholders while nothing is read,
 * the error and its Retry, or a caregiver's not-shared message. Their day line opens the day in the
 * List, its appointments and events flashing.
 *
 * Held upright, everything scrolls as one, under [top] when [pinsTop]. With [sideBySide] (a short
 * window), the grid and the day sit side by side, each scrolling on its own, [top] above the grid.
 *
 * @param top the view switcher, the month with its controls, and a notice, as the screen places
 *   them
 * @param listEnd room below the last row
 */
@Composable
internal fun PlanningMonth(
    state: PlanningUiState,
    zoneId: ZoneId,
    locale: Locale,
    now: Instant,
    actions: PlanningActions,
    caregiverOf: String?,
    sideBySide: Boolean,
    pinsTop: Boolean,
    listEnd: Dp,
    modifier: Modifier,
    top: @Composable () -> Unit,
) {
  val notShared = state.isNotShared && caregiverOf != null
  val dayLine =
      @Composable {
        // A day the caregiver can't see has nothing to open
        if (!notShared) {
          val date = state.selectedDate
          val keys = state.scheduledItems.map { it.key }.toSet()
          DayLine(
              PlanningListLine.Day(date, null, date == state.today, date < state.today),
              onClick = { actions.onOpenInList(date, keys) },
          )
        }
      }
  val day =
      @Composable { header: @Composable () -> Unit, dayModifier: Modifier ->
        PlanningAgenda(
            state,
            zoneId,
            actions.onRetry,
            actions.onItemClick,
            now,
            dayModifier,
            listEnd = listEnd,
            canOpenItem = actions.canOpenItem,
            doseActions = actions.doseActions,
            header = header,
            caregiverOf = caregiverOf,
        )
      }
  if (sideBySide) {
    Row(modifier.fillMaxWidth()) {
      Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
        top()
        MonthGrid(state, locale, actions)
      }
      day({ dayLine() }, Modifier.weight(1f))
    }
  } else {
    Column(modifier.fillMaxWidth()) {
      if (pinsTop) top()
      day(
          {
            if (!pinsTop) top()
            MonthGrid(state, locale, actions)
            dayLine()
          },
          Modifier.weight(1f),
      )
    }
  }
}

/**
 * The weeks of [state]'s month, Monday first, under the initials of the days. Tapping a day selects
 * it; swiping sideways moves to the month before or after, within years 1 to 9999.
 */
@Composable
private fun MonthGrid(state: PlanningUiState, locale: Locale, actions: PlanningActions) {
  val weeks = remember(state.period) { monthWeeks(state.period) }
  // The drag ends after a recomposition: it reads the state and actions of that moment
  val current by rememberUpdatedState(state)
  val currentActions by rememberUpdatedState(actions)
  val swipeDistance = with(LocalDensity.current) { SWIPE_DISTANCE.toPx() }
  var dragged by remember { mutableFloatStateOf(0f) }
  Column(
      Modifier.fillMaxWidth()
          .padding(horizontal = Spacing.lg)
          .testTag(C.Tag.planning_month_grid)
          .draggable(
              rememberDraggableState { dragged += it },
              Orientation.Horizontal,
              onDragStopped = {
                when {
                  dragged > swipeDistance && current.canGoToPreviousPeriod ->
                      currentActions.onPreviousPeriod()
                  dragged < -swipeDistance && current.canGoToNextPeriod ->
                      currentActions.onNextPeriod()
                }
                dragged = 0f
              },
          )
  ) {
    // Each day reads its own date: the initials are only for the eye
    Row(Modifier.fillMaxWidth().padding(vertical = Spacing.xs).clearAndSetSemantics {}) {
      DayOfWeek.entries.forEach {
        Text(
            it.getDisplayName(TextStyle.NARROW_STANDALONE, locale),
            Modifier.weight(1f),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
      }
    }
    weeks.forEach { week ->
      Row(Modifier.fillMaxWidth()) {
        week.forEach { date ->
          if (date == null) {
            Spacer(Modifier.weight(1f))
          } else {
            MonthDay(
                date,
                monthDayMarks(state.itemsByDay[date].orEmpty()),
                isToday = date == state.today,
                isSelected = date == state.selectedDate,
                isMuted = date < state.today || date !in state.period,
                onSelect = { actions.onDateSelected(date) },
                modifier = Modifier.weight(1f),
            )
          }
        }
      }
    }
  }
}

/**
 * One day of the Month grid: its number, in a filled circle when it is today, and a bar for each
 * kind of entry starting that day. The selected day is outlined; past days and the days of the
 * months around are muted. TalkBack reads its date, "today" and what it holds, so color is never
 * the only cue.
 */
@Composable
private fun MonthDay(
    date: LocalDate,
    marks: MonthDayMarks,
    isToday: Boolean,
    isSelected: Boolean,
    isMuted: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val description =
      listOfNotNull(
              displayDateTimeFormats().date(date),
              stringResource(R.string.planning_today).takeIf { isToday },
              marks.appointments
                  .takeIf { it > 0 }
                  ?.let { pluralStringResource(R.plurals.planning_month_appointments, it, it) },
              marks.events
                  .takeIf { it > 0 }
                  ?.let { pluralStringResource(R.plurals.planning_month_events, it, it) },
          )
          .joinToString(", ")
  val shape = MaterialTheme.shapes.small
  Column(
      modifier
          .heightIn(min = DAY_MIN_HEIGHT)
          .then(
              if (isSelected) Modifier.border(SELECTED_BORDER, colors.primary, shape) else Modifier
          )
          // No role: TalkBack reads the day and whether it is selected, not "tab"
          .selectable(isSelected, onClick = onSelect)
          .testTag(C.Tag.planningMonthDay(date.toString()))
          .semantics(mergeDescendants = true) { contentDescription = description }
          .padding(vertical = Spacing.xs),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(Spacing.xxs),
  ) {
    Box(
        Modifier.defaultMinSize(NUMBER_SIZE, NUMBER_SIZE)
            .background(
                if (isToday) colors.primary else Color.Transparent,
                MaterialTheme.shapes.full,
            )
            .padding(horizontal = Spacing.xxs),
        contentAlignment = Alignment.Center,
    ) {
      Text(
          date.dayOfMonth.toString(),
          style = MaterialTheme.typography.bodyMedium,
          color =
              when {
                isToday -> colors.onPrimary
                isMuted -> colors.outline
                else -> colors.onSurface
              },
      )
    }
    if (marks.appointments > 0) {
      MonthBar(colors.tertiary, isMuted, C.Tag.planningMonthAppointments(date.toString()))
    }
    if (marks.events > 0) {
      MonthBar(colors.secondary, isMuted, C.Tag.planningMonthEvents(date.toString()))
    }
  }
}

/** A day's bar for one kind of entry, in its [color], faded when the day is muted. */
@Composable
private fun MonthBar(color: Color, isMuted: Boolean, tag: String) {
  Box(
      Modifier.fillMaxWidth(BAR_WIDTH)
          .height(BAR_HEIGHT)
          .background(
              if (isMuted) color.copy(alpha = MUTED_ALPHA) else color,
              MaterialTheme.shapes.full,
          )
          .testTag(tag)
  )
}

/** A day is at least a touch target high: the design's 46 dp, raised to 48. */
private val DAY_MIN_HEIGHT = 48.dp

/** The circle around today's number, which grows with a large font. */
private val NUMBER_SIZE = 24.dp

private val SELECTED_BORDER = 1.5.dp

/** A bar is 60 % of its day's width, as the design's 30 dp of a 49 dp day. */
private const val BAR_WIDTH = 0.6f

private val BAR_HEIGHT = 3.5.dp

/** Material's disabled-content opacity, which the muted days' bars take. */
private const val MUTED_ALPHA = 0.38f

/** How far a sideways swipe goes before it changes the month. */
private val SWIPE_DISTANCE = 48.dp
