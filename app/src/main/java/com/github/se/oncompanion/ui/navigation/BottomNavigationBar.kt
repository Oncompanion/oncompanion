// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Badge
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.se.oncompanion.R
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.isCompactHeight
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.full
import com.github.se.oncompanion.ui.tour.tourTarget

/**
 * The top-level destinations reachable from the bottom navigation bar, in display order.
 *
 * As recommended by Material 3, [icon] is outlined and [selectedIcon] is its filled version, so the
 * selected tab also stands out by its icon.
 *
 * @property route where the tab leads
 * @property label the tab's text
 * @property icon the tab's icon when it isn't selected
 * @property selectedIcon the tab's icon when it is selected
 * @property testTag the tab's test tag
 */
enum class Tab(
    val route: String,
    @StringRes val label: Int,
    @DrawableRes val icon: Int,
    @DrawableRes val selectedIcon: Int,
    val testTag: String,
) {
  OVERVIEW(
      Route.OVERVIEW,
      R.string.tab_overview,
      R.drawable.ic_tab_overview,
      R.drawable.ic_tab_overview_selected,
      C.Tag.bottom_navigation_tab_overview,
  ),
  PLANNING(
      Route.PLANNING,
      R.string.planning_title,
      R.drawable.ic_tab_planning,
      R.drawable.ic_tab_planning_selected,
      C.Tag.bottom_navigation_tab_planning,
  ),
  /** The patient's only, as Planning: a caregiver opens them from the patient's day. */
  PRESCRIPTIONS(
      Route.PRESCRIPTIONS,
      R.string.prescriptions_title,
      R.drawable.ic_tab_prescriptions,
      R.drawable.ic_tab_prescriptions_selected,
      C.Tag.bottom_navigation_tab_prescriptions,
  ),
  EVENTS(
      Route.EVENTS,
      R.string.events_title,
      R.drawable.ic_tab_events,
      R.drawable.ic_tab_events_selected,
      C.Tag.bottom_navigation_tab_events,
  ),
}

/**
 * What the bar shows besides the selected tab, the same on every tab.
 *
 * @property caregiverMode a caregiver follows a patient: only Overview and Events, as the patient's
 *   planning, journal and prescriptions open from their day (design: M3, "Alex's pages")
 * @property prescriptionsToReview how many prescriptions a caregiver added wait for the patient,
 *   shown as a badge on the Prescriptions tab
 */
data class BottomBarUiState(
    val caregiverMode: Boolean = false,
    val prescriptionsToReview: Int = 0,
) {
  /** The tabs shown, in display order. */
  val tabs: List<Tab>
    get() = if (caregiverMode) listOf(Tab.OVERVIEW, Tab.EVENTS) else Tab.entries

  /** The count on [tab]'s badge, or `null` for no badge. */
  fun badge(tab: Tab): Int? = prescriptionsToReview.takeIf {
    tab == Tab.PRESCRIPTIONS && !caregiverMode && it > 0
  }
}

/**
 * The bottom navigation bar shown on the top-level screens (design: M3, "Navigation bar (4 tabs,
 * Speak slot)"): 80 dp on Surface Container, equal tabs, the selected one with a dawn indicator and
 * an ink label.
 *
 * Each screen passes its own [selectedTab], so the highlighted tab always matches the screen.
 */
@Composable
fun BottomNavigationBar(
    selectedTab: Tab,
    onTabSelected: (Tab) -> Unit,
    modifier: Modifier = Modifier,
    state: BottomBarUiState = BottomBarUiState(),
) {
  Surface(
      color = MaterialTheme.colorScheme.surfaceContainer,
      modifier = modifier.testTag(C.Tag.bottom_navigation_bar),
  ) {
    BoxWithConstraints(
        Modifier.fillMaxWidth().windowInsetsPadding(NavigationBarDefaults.windowInsets)
    ) {
      val labelStyle = labelStyleFitting(state.tabs, maxWidth / state.tabs.size)
      Row(Modifier.fillMaxWidth().selectableGroup()) {
        state.tabs.forEach { tab ->
          TabItem(
              tab = tab,
              selected = tab == selectedTab,
              onClick = { onTabSelected(tab) },
              badge = state.badge(tab),
              labelStyle = labelStyle,
              indicatorSize = BAR_INDICATOR_SIZE,
              padding = PaddingValues(top = Spacing.md, bottom = Spacing.lg),
              modifier = Modifier.weight(1f).testTag(tab.testTag).tourTarget(tab.testTag),
          )
        }
      }
    }
  }
}

/**
 * The navigation rail that takes the bar's place on a short window, e.g. a phone held sideways: the
 * same tabs, selection and badge as [BottomNavigationBar], in a 96 dp column on the start side, so
 * the screen keeps its height for its content.
 *
 * It shows [state]'s tabs with [selectedTab] selected, and reports a tap with [onTabSelected]. It
 * sits on Surface, as Material's rail does, where the bar is on Surface Container, and scrolls when
 * its tabs are taller than the window, e.g. at a large font size: then it scrolls to the selected
 * tab, so the user always sees where they are.
 */
@Composable
fun NavigationRail(
    selectedTab: Tab,
    onTabSelected: (Tab) -> Unit,
    modifier: Modifier = Modifier,
    state: BottomBarUiState = BottomBarUiState(),
) {
  Surface(
      color = MaterialTheme.colorScheme.surface,
      modifier = modifier.fillMaxHeight().testTag(C.Tag.navigation_rail),
  ) {
    val labelStyle = labelStyleFitting(state.tabs, RAIL_WIDTH)
    Column(
        Modifier.windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Start + WindowInsetsSides.Vertical)
            )
            .width(RAIL_WIDTH)
            .verticalScroll(rememberScrollState())
            .selectableGroup()
            .padding(vertical = Spacing.lgPlus),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
      state.tabs.forEach { tab ->
        val selected = tab == selectedTab
        val reveal = remember { BringIntoViewRequester() }
        // When the rail appears or the selection changes
        LaunchedEffect(selected) { if (selected) reveal.bringIntoView() }
        TabItem(
            tab = tab,
            selected = selected,
            onClick = { onTabSelected(tab) },
            badge = state.badge(tab),
            labelStyle = labelStyle,
            indicatorSize = RAIL_INDICATOR_SIZE,
            padding = PaddingValues(),
            modifier =
                Modifier.fillMaxWidth()
                    .bringIntoViewRequester(reveal)
                    .testTag(tab.testTag)
                    .tourTarget(tab.testTag),
        )
      }
    }
  }
}

/**
 * Puts a top-level screen beside its navigation: the [NavigationRail] on a short window
 * ([isCompactHeight]), or else the [BottomNavigationBar] that [content] passes to its Scaffold.
 * Both show [selectedTab] and [state], and call [onTabSelected].
 *
 * @param content the screen, given the bottom bar to show, or `null` beside the rail: like a screen
 *   without a tab bar, it then keeps clear of the system's navigation at the bottom itself
 */
@Composable
fun TopLevelNavigation(
    selectedTab: Tab,
    onTabSelected: (Tab) -> Unit,
    state: BottomBarUiState = BottomBarUiState(),
    content: @Composable (bottomBar: (@Composable () -> Unit)?) -> Unit,
) {
  val isRail = isCompactHeight()
  // The screen stays at the same place whichever is shown, so it keeps its state when the window
  // is resized across the limit
  Row(Modifier.fillMaxSize()) {
    if (isRail) NavigationRail(selectedTab, onTabSelected, state = state)
    Box(
        Modifier.weight(1f)
            .then(
                // The rail already keeps clear of the cutout and system bars on its side
                if (isRail)
                    Modifier.consumeWindowInsets(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Start)
                    )
                else Modifier
            )
    ) {
      content(
          if (isRail) null
          else {
            { BottomNavigationBar(selectedTab, onTabSelected, state = state) }
          }
      )
    }
  }
}

/**
 * labelMedium at the user's font size, made smaller when the widest of [tabs]' labels wouldn't fit
 * in [tabWidth]: four tabs leave a phone about 90 dp each, and the rail 96 dp, and a label cut in
 * the middle of a word can't be read. Every label keeps the same size, so none looks more
 * important.
 */
@Composable
private fun labelStyleFitting(tabs: List<Tab>, tabWidth: Dp): TextStyle {
  val style = MaterialTheme.typography.labelMedium
  val labels = tabs.map { stringResource(it.label) }
  val measurer = rememberTextMeasurer()
  val density = LocalDensity.current
  // Measured again only when the labels, their style, the font size or the width change
  return remember(labels, style, density, tabWidth) {
    val widest = labels.maxOf { measurer.measure(it, style).size.width }
    val room = with(density) { (tabWidth - Spacing.xs * 2).toPx() }
    if (widest <= room) style
    else {
      // The smallest size is in dp, so a larger font setting never makes a label smaller
      val smallest = with(density) { MIN_LABEL_SIZE.toSp() }.value
      val size = (style.fontSize.value * room / widest).coerceAtLeast(smallest)
      style.copy(fontSize = size.sp, lineHeight = style.lineHeight * (size / style.fontSize.value))
    }
  }
}

/**
 * One tab of the bar or the rail: its icon in an indicator of [indicatorSize], then its label.
 * Material's own bar item has a 56 dp indicator where the bar's is 64 dp, so both are drawn here. A
 * [badge] shows on the icon, also read by screen readers.
 */
@Composable
private fun TabItem(
    tab: Tab,
    selected: Boolean,
    onClick: () -> Unit,
    badge: Int?,
    labelStyle: TextStyle,
    indicatorSize: DpSize,
    padding: PaddingValues,
    modifier: Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val interactions = remember { MutableInteractionSource() }
  Column(
      modifier
          .selectable(selected, interactions, indication = null, role = Role.Tab, onClick = onClick)
          .padding(padding),
      verticalArrangement = Arrangement.spacedBy(Spacing.xs),
      horizontalAlignment = Alignment.CenterHorizontally,
  ) {
    Box(Modifier.size(indicatorSize), contentAlignment = Alignment.Center) {
      // The ripple stays inside the indicator, as on Material's bar; the badge may rise above it
      Box(
          Modifier.matchParentSize()
              .clip(MaterialTheme.shapes.full)
              .background(if (selected) colors.secondaryContainer else Color.Transparent)
              .indication(interactions, ripple())
      )
      // The label below already names the tab, so the icon is decorative
      Icon(
          painter = painterResource(if (selected) tab.selectedIcon else tab.icon),
          contentDescription = null,
          tint = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
      )
      if (badge != null) {
        CountBadge(
            badge,
            Modifier.align(Alignment.TopStart)
                .offset(indicatorSize.width / 2 + BADGE_OFFSET.x, BADGE_OFFSET.y),
        )
      }
    }
    Text(
        stringResource(tab.label),
        style = labelStyle,
        color = if (selected) colors.onSurface else colors.onSurfaceVariant,
        maxLines = 1,
    )
  }
}

/**
 * The teal count badge (design: M3, "Count badge"), 20 dp across the indicator's top edge: read as
 * "2 prescriptions to confirm" rather than "2".
 */
@Composable
private fun CountBadge(count: Int, modifier: Modifier) {
  val description = pluralStringResource(R.plurals.tab_prescriptions_to_confirm, count, count)
  Badge(
      containerColor = MaterialTheme.colorScheme.primary,
      contentColor = MaterialTheme.colorScheme.onPrimary,
      modifier =
          modifier
              .defaultMinSize(BADGE_SIZE, BADGE_SIZE)
              .testTag(C.Tag.bottom_navigation_prescriptions_badge)
              .clearAndSetSemantics { contentDescription = description },
  ) {
    Text("$count")
  }
}

// The pill behind the selected tab's icon: wider on the bar, Material's size on the rail
private val BAR_INDICATOR_SIZE = DpSize(64.dp, 32.dp)
private val RAIL_INDICATOR_SIZE = DpSize(56.dp, 32.dp)

private val RAIL_WIDTH = 96.dp

// The tab badge (design: M3, "Tab badge"): its top left corner just right of the icon's center,
// half above the indicator's top edge
private val BADGE_OFFSET = DpOffset(6.dp, (-6).dp)
private val BADGE_SIZE = 20.dp

// labelMedium is 12 sp: labels only shrink below it when a tab is too narrow, never below this
private val MIN_LABEL_SIZE = 11.dp
