// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.events

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.event.Event
import com.github.se.oncompanion.model.session.SyncState
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.Chevron
import com.github.se.oncompanion.ui.common.GroupHeader
import com.github.se.oncompanion.ui.common.LakeBanner
import com.github.se.oncompanion.ui.common.LakeButton
import com.github.se.oncompanion.ui.common.LakeButtonStyle
import com.github.se.oncompanion.ui.common.LakeTopAppBar
import com.github.se.oncompanion.ui.common.StoneCard
import com.github.se.oncompanion.ui.common.currentDay
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import com.github.se.oncompanion.ui.navigation.BottomBarUiState
import com.github.se.oncompanion.ui.navigation.NavigationActions
import com.github.se.oncompanion.ui.navigation.Screen
import com.github.se.oncompanion.ui.navigation.Tab
import com.github.se.oncompanion.ui.navigation.TopLevelNavigation
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.lakeColors
import java.time.Clock
import java.time.LocalDate

/**
 * The Events tab (design: M3, "Events · List · Upcoming events"): the Ligue's upcoming events,
 * those of the next 7 days first.
 *
 * @param bottomBar what the navigation shows on every tab: its tabs and the Prescriptions badge
 * @param syncStatus the app's sync status, for the line under the title while a change waits
 * @param clock the current time, in the time zone the events' times are given in
 */
@Composable
fun EventsScreen(
    navigationActions: NavigationActions,
    modifier: Modifier = Modifier,
    viewModel: EventsViewModel = viewModel(),
    bottomBar: BottomBarUiState = BottomBarUiState(),
    syncStatus: SyncState = SyncState.SYNCED,
    clock: Clock = Clock.systemDefaultZone(),
) {
  val uiState by viewModel.uiState.collectAsState()
  // A list left open overnight moves its events to the right group at midnight
  val today by
      remember(clock) { currentDay(clock) }
          .collectAsStateWithLifecycle(initialValue = LocalDate.now(clock))
  TopLevelNavigation(
      selectedTab = Tab.EVENTS,
      onTabSelected = { tab -> navigationActions.navigateToTab(tab.route) },
      state = bottomBar,
  ) { navigationBar ->
    EventsContent(
        uiState = uiState,
        onRetry = viewModel::loadEvents,
        onEventClick = { event -> navigationActions.navigateTo(Screen.eventDetail(event.id)) },
        modifier = modifier,
        bottomBar = navigationBar ?: {},
        syncStatus = syncStatus,
        today = today,
    )
  }
}

/**
 * Stateless content of the Events tab, so each state can be tested without a ViewModel.
 *
 * @param onRetry called when the user asks to reload after an error
 * @param onEventClick called with the event whose card the user tapped
 * @param bottomBar the bottom navigation bar, empty by default
 * @param syncStatus the app's sync status, for the line under the title while a change waits
 * @param today the current day, which decides what is in "Next 7 days"
 */
@Composable
fun EventsContent(
    uiState: EventsUiState,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    onEventClick: (Event) -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    syncStatus: SyncState = SyncState.SYNCED,
    today: LocalDate = remember { LocalDate.now() },
) {
  Scaffold(
      modifier = modifier.testTag(C.Tag.events_screen),
      // The cards sit on the stone page, as on the Overview
      containerColor = MaterialTheme.lakeColors.stone.page,
      contentColor = MaterialTheme.colorScheme.onSurface,
      topBar = {
        LakeTopAppBar(
            title = stringResource(R.string.events_screen_title),
            navigationIcon = {},
            titleModifier = Modifier.testTag(C.Tag.events_title),
            syncStatus = syncStatus,
        )
      },
      bottomBar = bottomBar,
  ) { innerPadding ->
    val contentModifier = Modifier.padding(innerPadding)
    when {
      // Events already shown stay on screen while reloading or after a failed refresh
      uiState.events.isNotEmpty() ->
          Column(contentModifier) {
            if (uiState.hasError) RefreshErrorBanner(onRetry)
            EventList(uiState.events, today, onEventClick)
          }
      uiState.isLoading -> LoadingEvents(contentModifier)
      uiState.hasError -> EventsError(onRetry, contentModifier)
      else -> EmptyEvents(contentModifier)
    }
  }
}

/** The events under "Next 7 days", then the others under "Later". */
@Composable
private fun EventList(
    events: List<Event>,
    today: LocalDate,
    onEventClick: (Event) -> Unit,
    modifier: Modifier = Modifier,
) {
  val groups = remember(events, today) { groupEvents(events, today) }
  LazyColumn(
      modifier = modifier.fillMaxSize().testTag(C.Tag.events_list),
      contentPadding =
          PaddingValues(
              start = Spacing.lg,
              top = Spacing.md,
              end = Spacing.lg,
              bottom = Spacing.xl,
          ),
      verticalArrangement = Arrangement.spacedBy(Spacing.lg),
  ) {
    group(groups.nextDays, R.string.events_next_days, C.Tag.events_next_days, onEventClick)
    group(groups.later, R.string.events_later, C.Tag.events_later, onEventClick)
  }
}

/** [events] under the header [title] and their number, unless there are none. */
private fun LazyListScope.group(
    events: List<Event>,
    title: Int,
    headerTag: String,
    onEventClick: (Event) -> Unit,
) {
  if (events.isEmpty()) return
  item(key = headerTag) {
    GroupHeader(
        stringResource(title),
        pluralStringResource(R.plurals.events_count, events.size, events.size),
        Modifier.testTag(headerTag),
    )
  }
  items(events, key = { it.id }) { event -> EventCard(event, onClick = { onEventClick(event) }) }
}

/**
 * The upcoming events as the list shows them.
 *
 * @property nextDays the events of the next 7 days, today included
 * @property later the events after that
 */
internal data class EventGroups(val nextDays: List<Event>, val later: List<Event>)

/**
 * Splits [events] into those of the next 7 days from [today] and those after, each in its given
 * order.
 */
internal fun groupEvents(events: List<Event>, today: LocalDate): EventGroups {
  val (nextDays, later) =
      events.partition { it.startDateTime.toLocalDate() < today.plusDays(NEXT_DAYS) }
  return EventGroups(nextDays, later)
}

/** How many days "Next 7 days" covers, today included. */
private const val NEXT_DAYS = 7L

/** An event in the list: when it is, its title and its place, beside a ticket on a Dawn tile. */
@Composable
private fun EventCard(event: Event, onClick: () -> Unit) {
  Surface(
      onClick = onClick,
      modifier = Modifier.fillMaxWidth().testTag(C.Tag.eventCard(event.id)),
      shape = MaterialTheme.shapes.large,
      color = MaterialTheme.colorScheme.surfaceContainerLowest,
  ) {
    Row(
        modifier =
            Modifier.padding(
                start = Spacing.md,
                top = Spacing.md,
                end = Spacing.sm,
                bottom = Spacing.md,
            ),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      Box(
          Modifier.size(TILE_SIZE)
              .background(
                  MaterialTheme.colorScheme.secondaryContainer,
                  MaterialTheme.shapes.medium,
              ),
          contentAlignment = Alignment.Center,
      ) {
        // Decorative: the card's texts say what it is
        Icon(
            painterResource(R.drawable.ic_ticket),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
        )
      }
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
        Text(
            text = displayDateTimeFormats().dateTime(event.startDateTime),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.lakeColors.primaryText,
        )
        Text(text = event.title, style = MaterialTheme.typography.titleMedium)
        Text(
            text = event.place,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Chevron()
    }
  }
}

/** The tile of an event's icon. */
private val TILE_SIZE = 64.dp

/** Shown above the list when refreshing the events failed, so the list stays visible. */
@Composable
private fun RefreshErrorBanner(onRetry: () -> Unit) {
  LakeBanner(
      message = stringResource(R.string.events_refresh_error),
      actionLabel = stringResource(R.string.events_retry),
      onAction = onRetry,
      actionTestTag = C.Tag.events_refresh_retry,
      modifier =
          Modifier.padding(start = Spacing.lg, top = Spacing.sm, end = Spacing.lg)
              .testTag(C.Tag.events_refresh_error),
  )
}

@Composable
private fun LoadingEvents(modifier: Modifier = Modifier) {
  Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
    CircularProgressIndicator(Modifier.testTag(C.Tag.events_loading))
  }
}

/** Shown when there are no upcoming events (design: M3, "Events · List · No events yet"). */
@Composable
private fun EmptyEvents(modifier: Modifier = Modifier) {
  EventStateCard(
      title = stringResource(R.string.events_empty_title),
      testTag = C.Tag.events_empty_state,
      modifier = modifier,
      message = stringResource(R.string.events_empty_supporting),
  )
}

/** The events couldn't be loaded (design: M3, "Events · List · Couldn't load"), with Retry. */
@Composable
private fun EventsError(onRetry: () -> Unit, modifier: Modifier = Modifier) {
  EventStateCard(
      title = stringResource(R.string.events_error_title),
      testTag = C.Tag.events_error,
      modifier = modifier,
      message = stringResource(R.string.events_error_supporting),
      actionLabel = stringResource(R.string.events_retry),
      onAction = onRetry,
      actionTestTag = C.Tag.events_retry,
  )
}

/**
 * Takes the place of the events, or of one event's page, when there is nothing to show: a card
 * tagged [testTag] with a [title], an optional [message] and an optional [actionLabel] that calls
 * [onAction]. It scrolls when the window is too short for it, so the action is never squeezed.
 */
@Composable
internal fun EventStateCard(
    title: String,
    testTag: String,
    modifier: Modifier = Modifier,
    message: String? = null,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
    actionTestTag: String = "",
) {
  Box(
      modifier
          .fillMaxSize()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = Spacing.lg, vertical = Spacing.md)
  ) {
    StoneCard(Modifier.testTag(testTag), shape = MaterialTheme.shapes.medium) {
      Column(
          Modifier.padding(horizontal = Spacing.lgPlus, vertical = Spacing.xl),
          verticalArrangement = Arrangement.spacedBy(Spacing.sm),
      ) {
        Text(title, style = MaterialTheme.typography.titleMedium)
        if (message != null) {
          Text(
              message,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        if (actionLabel != null) {
          LakeButton(
              text = actionLabel,
              onClick = onAction,
              style = LakeButtonStyle.Outlined,
              modifier = Modifier.padding(top = Spacing.sm).testTag(actionTestTag),
          )
        }
      }
    }
  }
}
