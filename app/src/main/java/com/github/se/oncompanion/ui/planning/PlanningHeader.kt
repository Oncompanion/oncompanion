// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.planning

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import com.github.se.oncompanion.R
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.LakeTopAppBar
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import com.github.se.oncompanion.ui.common.formatDateHeading
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.full
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * The List / 3 days / Week / Month pill that picks how Planning lays out its days. Stateless: the
 * caller owns which view is shown, so a later view can plug in without changing the switcher.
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
  // Sized to the widest label when the caller doesn't set a width, so every segment is as wide
  Row(
      modifier
          .width(IntrinsicSize.Max)
          .clip(MaterialTheme.shapes.full)
          .background(colors.surfaceVariant)
          .padding(Spacing.xxs)
          .selectableGroup()
          .testTag(C.Tag.planning_view_switcher),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    PlanningView.entries.forEach { view ->
      val isSelected = view == selected
      Box(
          Modifier.weight(1f)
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
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

/**
 * Planning's Paper lake band, like the other main tabs: the patient's or the caregiver's title. On
 * a short window the view switcher joins the bar; at a large font the Add button does, so it never
 * floats over the rows.
 *
 * @param caregiverOf the first name of the patient a caregiver follows, `null` for a patient
 * @param view the view the switcher shows as selected
 * @param onSelectView called with the view the user taps in the switcher
 * @param switcherInBar whether the switcher goes in the bar, on a short window
 * @param onAdd adds an appointment from the bar, `null` to keep the Add button floating
 * @param onBack goes back when Planning opens as a page of the patient's day, `null` on the tab
 */
@Composable
internal fun PlanningTopBar(
    caregiverOf: String?,
    view: PlanningView,
    onSelectView: (PlanningView) -> Unit,
    switcherInBar: Boolean,
    onAdd: (() -> Unit)?,
    onBack: (() -> Unit)? = null,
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
 * The month with ‹ Today › to move between periods, then, with [withDays], the week's days to pick
 * one.
 */
@Composable
internal fun PlanningCalendar(
    state: PlanningUiState,
    today: LocalDate,
    locale: Locale,
    actions: PlanningActions,
    withDays: Boolean = true,
) {
  Column {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      Text(
          DateTimeFormatter.ofPattern("MMMM yyyy", locale).formatDateHeading(state.selectedDate),
          Modifier.weight(1f),
          style = MaterialTheme.typography.titleMedium,
      )
      val previousLabel = stringResource(R.string.planning_previous_week)
      TextButton(
          actions.onPreviousPeriod,
          Modifier.testTag(C.Tag.planning_previous).semantics {
            contentDescription = previousLabel
          },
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
      val nextLabel = stringResource(R.string.planning_next_week)
      TextButton(
          actions.onNextPeriod,
          Modifier.testTag(C.Tag.planning_next).semantics { contentDescription = nextLabel },
          enabled = state.canGoToNextPeriod,
      ) {
        Text("›")
      }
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
