// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.notification

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.ClearedNotifications
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.CardLink
import com.github.se.oncompanion.ui.common.DialogTags
import com.github.se.oncompanion.ui.common.LINK_HEIGHT
import com.github.se.oncompanion.ui.common.LakeButton
import com.github.se.oncompanion.ui.common.LakeDialog
import com.github.se.oncompanion.ui.common.LakeMessageState
import com.github.se.oncompanion.ui.common.LakeSheet
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import com.github.se.oncompanion.ui.common.isCompactHeight
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.lakeColors
import com.github.se.oncompanion.ui.tour.tourTarget

/**
 * The "Your circle" sheet over the Overview, opened from the care circle button in its header.
 *
 * @param onManage opens the Care circle page
 * @param onAddSomeone invites someone, when nobody is in the circle yet
 * @param onOpen opens a card's route, picked by [CircleNotificationCard]
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CircleSheet(
    viewModel: CircleSheetViewModel,
    onDismiss: () -> Unit,
    onManage: () -> Unit,
    onAddSomeone: () -> Unit,
    onOpen: (String) -> Unit,
) {
  // Stops below the top, so the Overview still shows above a long week; where a limit would leave
  // the cards too little room, the sheet may rise to the top. The limit is on the content: on the
  // sheet itself, Material would take it for the screen's height and open the sheet at its top
  val limit =
      if (titleScrollsWithCards()) Modifier
      else {
        val window = LocalWindowInfo.current.containerSize.height
        Modifier.heightIn(
            max = with(LocalDensity.current) { (window * MAX_SHARE).toDp() } - DRAG_HANDLE
        )
      }
  LakeSheet(
      onDismissRequest = onDismiss,
      // Opens as tall as its content, so all of it shows without scrolling when it fits
      sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
      containerColor = MaterialTheme.lakeColors.stone.page,
  ) {
    Box(limit) { CircleSheetScreen(viewModel, onManage, onAddSomeone, onOpen) }
  }
}

/** The sheet's content, read from [viewModel]; [CircleSheet] puts it in the sheet. */
@Composable
internal fun CircleSheetScreen(
    viewModel: CircleSheetViewModel,
    onManage: () -> Unit,
    onAddSomeone: () -> Unit,
    onOpen: (String) -> Unit,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  // While the sheet is on screen: keeps "Today" and "Yesterday" right (refreshed when it comes
  // back, then at each midnight, as on the journal), and marks what it shows seen, so the dot goes
  LifecycleResumeEffect(viewModel) {
    val following = viewModel.followToday()
    val marking = viewModel.markSeenWhileShown()
    onPauseOrDispose {
      following.cancel()
      marking.cancel()
    }
  }
  CircleSheetContent(uiState, onManage, onAddSomeone, onOpen, viewModel::retry, viewModel::clear)
}

/**
 * What the sheet shows in [uiState], without a ViewModel, so tests can check every state: its title
 * row, then the rest under it, which scrolls on its own so the title and "Manage" stay in view. In
 * a window too short for that ([titleScrollsWithCards]), all of it scrolls together.
 */
@Composable
internal fun CircleSheetContent(
    uiState: CircleSheetUiState,
    onManage: () -> Unit,
    onAddSomeone: () -> Unit,
    onOpen: (String) -> Unit,
    onRetry: () -> Unit,
    onClear: (List<CircleNotification>) -> Unit,
    modifier: Modifier = Modifier,
) {
  val scroll = rememberScrollState()
  val titleScrolls = titleScrollsWithCards()
  // A long week or a large font still reaches every action, also sideways
  Column(
      modifier =
          modifier
              .fillMaxWidth()
              .then(if (titleScrolls) Modifier.verticalScroll(scroll) else Modifier)
              .padding(horizontal = Spacing.lg)
              .testTag(C.Tag.circle_sheet),
      verticalArrangement = Arrangement.spacedBy(Spacing.md),
  ) {
    // The title stays while loading or after an error (DESIGN.md: the screen keeps its header)
    if (uiState is CircleSheetUiState.Circle) TitleAndManage(onManage) else Title()
    Column(
        modifier =
            Modifier.then(if (titleScrolls) Modifier else Modifier.verticalScroll(scroll))
                .padding(bottom = Spacing.xl),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
      when (uiState) {
        CircleSheetUiState.Loading ->
            Box(Modifier.fillMaxWidth().padding(Spacing.xl), contentAlignment = Alignment.Center) {
              CircularProgressIndicator(Modifier.size(PROGRESS).testTag(C.Tag.circle_sheet_loading))
            }
        CircleSheetUiState.Error ->
            LakeMessageState(
                title = stringResource(R.string.care_circle_error),
                actionLabel = stringResource(R.string.care_circle_retry),
                onAction = onRetry,
                actionTestTag = C.Tag.circle_sheet_retry,
                modifier = Modifier.testTag(C.Tag.circle_sheet_error),
            )
        CircleSheetUiState.NobodyYet -> NobodyYet(onAddSomeone)
        is CircleSheetUiState.Circle -> Circle(uiState, onOpen, onClear)
      }
    }
  }
}

/**
 * Whether the window is too short to keep the title fixed above the cards and still show a whole
 * card under it: a phone held sideways, or a large font in a short window (e.g. split screen). The
 * sheet then has no limit and its title scrolls with the cards.
 */
@Composable
private fun titleScrollsWithCards(): Boolean {
  val density = LocalDensity.current
  val window = with(density) { LocalWindowInfo.current.containerSize.height.toDp() }
  return isCompactHeight() || window < HEIGHT_PER_FONT_SCALE * density.fontScale
}

/** "Your circle", and "Manage" at its end, which opens the Care circle page. */
@Composable
private fun TitleAndManage(onManage: () -> Unit) {
  val manageDescription = stringResource(R.string.circle_sheet_manage_description)
  Row(
      Modifier.testTag(C.Tag.circle_sheet_header).tourTarget(C.Tag.circle_sheet_header),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Title(Modifier.weight(1f))
    CardLink(
        stringResource(R.string.circle_sheet_manage),
        onManage,
        // "Manage your circle" for TalkBack, as "Manage" alone could be anything
        Modifier.heightIn(min = LINK_HEIGHT)
            .semantics { contentDescription = manageDescription }
            .testTag(C.Tag.circle_sheet_manage),
    )
  }
}

/**
 * The circle's members, then its notifications by day (design: M3, "Care circle · Note and
 * prescription"). Each card clears with its ✕, and all the cards shown with "Clear all", after the
 * patient confirms (design: M3, "Overview · Patient · Care circle · Many · Clear all?").
 */
@Composable
private fun Circle(
    circle: CircleSheetUiState.Circle,
    onOpen: (String) -> Unit,
    onClear: (List<CircleNotification>) -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  // "Marc, Sophie · Julie invited": who can follow the patient's care
  val invited =
      circle.invited
          .takeIf { it.isNotEmpty() }
          ?.let { stringResource(R.string.circle_sheet_invited, it.joinToString(", ")) }
  val names = listOfNotNull(circle.joined.takeIf { it.isNotEmpty() }?.joinToString(", "), invited)
  if (names.isNotEmpty()) {
    Text(
        text =
            names.singleOrNull()
                ?: stringResource(R.string.circle_sheet_members_and_invited, names[0], names[1]),
        style = MaterialTheme.typography.bodyMedium,
        color = colors.onSurfaceVariant,
        modifier = Modifier.testTag(C.Tag.circle_sheet_members),
    )
  }
  if (circle.nothingToday) {
    Text(
        text = stringResource(R.string.circle_sheet_nothing_today),
        style = MaterialTheme.typography.bodyMedium,
        color = colors.onSurfaceVariant,
        modifier = Modifier.testTag(C.Tag.circle_sheet_nothing_today),
    )
  }
  val formats = displayDateTimeFormats()
  val shown = circle.days.flatMap { day -> day.cards.map { it.notification } }
  // The cards on screen when "Clear all" was tapped, while its dialog asks: a card arriving
  // meanwhile wasn't seen, so it stays
  var clearing by rememberSaveable { mutableStateOf<List<String>?>(null) }
  circle.days.forEachIndexed { index, day ->
    Row(verticalAlignment = Alignment.CenterVertically) {
      Text(
          text =
              when (day.date) {
                circle.today -> stringResource(R.string.circle_sheet_today)
                circle.today.minusDays(1) -> stringResource(R.string.circle_sheet_yesterday)
                else -> formats.date(day.date)
              },
          // A group header in a list (DESIGN.md)
          style = MaterialTheme.typography.titleSmall,
          color = colors.onSurface,
          modifier = Modifier.weight(1f).semantics { heading() },
      )
      if (index == 0) {
        // An action, not a link to another screen: its text alone, without a chevron
        Text(
            text = stringResource(R.string.circle_sheet_clear_all),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.lakeColors.primaryText,
            modifier =
                Modifier.clip(MaterialTheme.shapes.medium)
                    .clickable(role = Role.Button) {
                      clearing = shown.map(ClearedNotifications::key)
                    }
                    .heightIn(min = LINK_HEIGHT)
                    .wrapContentHeight()
                    .padding(horizontal = Spacing.xs)
                    .testTag(C.Tag.circle_sheet_clear_all),
        )
      }
    }
    day.cards.forEach { card ->
      CircleNotificationCard(card, onOpen, { onClear(listOf(card.notification)) })
    }
  }
  clearing?.let { keys ->
    LakeDialog(
        title = stringResource(R.string.circle_sheet_clear_all_title),
        message = stringResource(R.string.circle_sheet_clear_all_message),
        confirmLabel = stringResource(R.string.circle_sheet_clear_all),
        cancelLabel = stringResource(R.string.circle_sheet_clear_all_cancel),
        onConfirm = {
          // Only cards shown: a deletion not shown yet still shows once it reaches the phone
          onClear(shown.filter { ClearedNotifications.key(it) in keys })
          clearing = null
        },
        onCancel = { clearing = null },
        tags =
            DialogTags(
                dialog = C.Tag.circle_sheet_clear_all_dialog,
                confirm = C.Tag.circle_sheet_clear_all_confirm,
                cancel = C.Tag.circle_sheet_clear_all_cancel,
            ),
    )
  }
}

/**
 * "No one in your circle yet", and the way to invite someone (design: M3, "Care circle · Nobody
 * yet").
 */
@Composable
private fun NobodyYet(onAddSomeone: () -> Unit) {
  Surface(
      shape = MaterialTheme.shapes.large,
      color = MaterialTheme.lakeColors.stone.card,
      contentColor = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.fillMaxWidth().testTag(C.Tag.circle_sheet_nobody_yet),
  ) {
    Column(Modifier.padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
      EmptyCircles()
      Text(
          text = stringResource(R.string.care_circle_empty_title),
          style = MaterialTheme.typography.titleMedium,
      )
      Text(
          text = stringResource(R.string.circle_sheet_nobody_message),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
  LakeButton(
      text = stringResource(R.string.circle_sheet_add_someone),
      onClick = onAddSomeone,
      icon = painterResource(R.drawable.ic_add),
      modifier = Modifier.fillMaxWidth().testTag(C.Tag.circle_sheet_add_someone),
  )
}

@Composable
private fun Title(modifier: Modifier = Modifier) {
  Text(
      text = stringResource(R.string.circle_sheet_title),
      style = MaterialTheme.typography.titleLarge,
      color = MaterialTheme.colorScheme.onSurface,
      modifier = modifier.semantics { heading() },
  )
}

/** Three empty dashed seats: the people the patient hasn't added yet. Decorative. */
@Composable
private fun EmptyCircles() {
  val color = MaterialTheme.colorScheme.outline
  // Each seat starts a little past the middle of the one before
  Canvas(
      Modifier.size(width = SEAT * (1 + SEAT_STEP * (SEATS - 1)), height = SEAT)
          .testTag(C.Tag.circle_sheet_seats)
  ) {
    val radius = size.height / 2
    val dashes = PathEffect.dashPathEffect(floatArrayOf(DASH.toPx(), DASH.toPx()))
    repeat(SEATS) { i ->
      drawCircle(
          color = color,
          radius = radius - 1.dp.toPx(),
          center = Offset(radius + i * size.height * SEAT_STEP, radius),
          style = Stroke(width = 1.dp.toPx(), pathEffect = dashes),
      )
    }
  }
}

// The sizes of the sheet's parts
private val PROGRESS = 48.dp
private val SEAT = 36.dp
private const val SEATS = 3
// How far each seat is from the one before, as a share of its width
private const val SEAT_STEP = 0.55f
private val DASH = 3.dp
// The share of the window the sheet's drag handle and content may take, the navigation bar's
// inset below them aside: Figma's sheet is 675 dp of an 844 dp screen (design: M3, "Overview ·
// Patient · Care circle · Many · Clear")
private const val MAX_SHARE = 0.8f
// The height of Material's drag handle above the content: a 4 dp bar with 22 dp above and below
private val DRAG_HANDLE = 48.dp
// The window height the fixed title needs, times the font scale: 580 dp at 200 %, where a card is
// about 310 dp tall, so a whole card shows under the title
private val HEIGHT_PER_FONT_SCALE = 290.dp
