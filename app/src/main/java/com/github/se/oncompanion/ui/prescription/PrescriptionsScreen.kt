// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.prescription

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.medication.PrescriptionConfirmation
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.AddedBy
import com.github.se.oncompanion.ui.common.LakeButton
import com.github.se.oncompanion.ui.common.LakeButtonStyle
import com.github.se.oncompanion.ui.common.LakeMessageState
import com.github.se.oncompanion.ui.common.LakeTopAppBar
import com.github.se.oncompanion.ui.common.MessageArea
import com.github.se.oncompanion.ui.common.NotSharedMessage
import com.github.se.oncompanion.ui.common.StoneCard
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import com.github.se.oncompanion.ui.common.isCompactHeight
import com.github.se.oncompanion.ui.common.rememberDayFormatter
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.elevation1
import com.github.se.oncompanion.ui.theme.full
import com.github.se.oncompanion.ui.theme.lakeColors
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/**
 * The prescriptions list (design: M3, "List and detail · List · Added by a caregiver"): the user's
 * prescriptions, those still active then those completed, most recently prescribed first, each with
 * its date, who prescribed it and where each of its medications is today. It is the patient's
 * Prescriptions tab; a caregiver opens it from the Overview.
 *
 * @param onBack returns to the previous screen; `null` on the patient's tab, which has no back
 *   arrow
 * @param onAdd opens the prescription form
 * @param onScan starts scanning a prescription
 * @param onOpen opens the detail of the prescription with the given ID
 * @param caregiverOf the first name of the patient a caregiver follows, `null` for a patient
 * @param onReview opens the review of a prescription a caregiver added, for the patient to confirm
 *   or reject it
 * @param bottomBar the tab bar under the list: the patient's tabs, or a caregiver's under their
 *   Overview tab; `null` without one
 */
@Composable
fun PrescriptionsScreen(
    viewModel: PrescriptionsViewModel,
    onBack: (() -> Unit)?,
    onAdd: () -> Unit,
    onScan: () -> Unit,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
    caregiverOf: String? = null,
    onReview: (String) -> Unit = onOpen,
    bottomBar: (@Composable () -> Unit)? = null,
) {
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  // While the list is on screen: keeps what is active right (refreshed when it comes back, then at
  // each midnight), and marks the patient's notifications about what it lists seen
  LifecycleResumeEffect(viewModel) {
    val following = viewModel.followToday()
    val marking = viewModel.markSeenWhileShown()
    onPauseOrDispose {
      following.cancel()
      marking.cancel()
    }
  }
  PrescriptionsContent(
      uiState = uiState,
      onBack = onBack,
      onAdd = onAdd,
      onScan = onScan,
      onRetry = viewModel::load,
      onOpen = onOpen,
      modifier = modifier,
      caregiverOf = caregiverOf,
      onReview = onReview,
      onDismiss = viewModel::dismiss,
      bottomBar = bottomBar,
  )
}

/**
 * Stateless content of the prescriptions list, so each state can be tested without a ViewModel.
 *
 * @param onBack returns to the previous screen; `null` on the patient's tab, which has no back
 *   arrow
 * @param onAdd opens the prescription form
 * @param onScan starts scanning a prescription
 * @param onRetry reloads the prescriptions after an error
 * @param onOpen opens the detail of the prescription with the given ID
 * @param caregiverOf the first name of the patient a caregiver follows, `null` for a patient
 * @param onReview opens the review of a prescription a caregiver added, for the patient
 * @param onDismiss closes the state of a prescription the caregiver added, once decided
 * @param bottomBar the tab bar under the list; `null` without one
 */
@Composable
fun PrescriptionsContent(
    uiState: PrescriptionsUiState,
    onBack: (() -> Unit)?,
    onAdd: () -> Unit,
    onScan: () -> Unit,
    onRetry: () -> Unit,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
    caregiverOf: String? = null,
    onReview: (String) -> Unit = onOpen,
    onDismiss: (String) -> Unit = {},
    bottomBar: (@Composable () -> Unit)? = null,
) {
  // On a short window, the add buttons scroll at the end of the list instead of being pinned, so
  // the prescriptions keep the room. The messages are short and scroll already: they keep the bar
  val addAtListEnd =
      uiState.canAdd &&
          isCompactHeight() &&
          uiState.load == PrescriptionsLoad.SHOWN &&
          uiState.prescriptions.isNotEmpty()
  Scaffold(
      modifier = modifier.testTag(C.Tag.prescriptions_screen),
      // The cards sit on the stone page, as on the Overview
      containerColor = MaterialTheme.lakeColors.stone.page,
      contentColor = MaterialTheme.colorScheme.onSurface,
      topBar = {
        LakeTopAppBar(
            title =
                caregiverOf?.let { stringResource(R.string.prescriptions_list_title_for, it) }
                    ?: stringResource(R.string.prescriptions_list_title),
            navigationIcon = {
              if (onBack != null) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag(C.Tag.prescriptions_back_button),
                ) {
                  Icon(
                      painter = painterResource(R.drawable.ic_arrow_back),
                      contentDescription = stringResource(R.string.prescriptions_back),
                  )
                }
              }
            },
        )
      },
      bottomBar = {
        Column {
          // In every state: saving a prescription works whatever the list could load
          if (uiState.canAdd && !addAtListEnd) {
            AddDock(onAdd, onScan, aboveTabBar = bottomBar != null)
          }
          bottomBar?.invoke()
        }
      },
  ) { innerPadding ->
    Box(Modifier.fillMaxSize().padding(innerPadding)) {
      when (uiState.load) {
        PrescriptionsLoad.LOADING ->
            CircularProgressIndicator(
                Modifier.align(Alignment.Center).testTag(C.Tag.prescriptions_loading)
            )
        PrescriptionsLoad.FAILED -> ErrorState(caregiverOf, onRetry)
        PrescriptionsLoad.NOT_SIGNED_IN ->
            MessageArea(Modifier.testTag(C.Tag.prescriptions_no_access)) { SignedOutMessage() }
        PrescriptionsLoad.NO_ACCESS ->
            MessageArea(Modifier.testTag(C.Tag.prescriptions_no_access)) {
              NoAccessMessage(caregiverOf)
            }
        // The patient a caregiver follows doesn't share their prescriptions
        PrescriptionsLoad.NOT_SHARED ->
            // Without the name, the caregiver was just removed and leaves for Whose care?
            if (caregiverOf == null)
                MessageArea(Modifier.testTag(C.Tag.prescriptions_no_access)) {
                  NoAccessMessage(caregiverOf = null)
                }
            else
                NotSharedMessage(
                    caregiverOf,
                    CarePermission.PRESCRIPTIONS,
                    Modifier.align(Alignment.Center),
                )
        PrescriptionsLoad.SHOWN ->
            if (uiState.prescriptions.isEmpty()) EmptyState(caregiverOf)
            else
                PrescriptionList(
                    uiState,
                    caregiverOf = caregiverOf,
                    onOpen = onOpen,
                    onReview = onReview,
                    onDismiss = onDismiss,
                    // The list's padding and spacing already set them apart
                    addButtons =
                        if (addAtListEnd) {
                          {
                            AddButtons(
                                onAdd,
                                onScan,
                                Modifier.testTag(C.Tag.prescriptions_add_dock),
                            )
                          }
                        } else null,
                )
      }
    }
  }
}

/**
 * The add buttons on a card whose top corners are rounded, raised over the stone page (design: M3,
 * "List and detail · List · Added by a caregiver"). They keep clear of the system's navigation on
 * the sides, where 3-button navigation is when the phone is held sideways, and at the bottom unless
 * they are [aboveTabBar]: the tab bar keeps clear of it there.
 */
@Composable
private fun AddDock(onAdd: () -> Unit, onScan: () -> Unit, aboveTabBar: Boolean) {
  val shape =
      MaterialTheme.shapes.extraLarge.copy(bottomStart = CornerSize(0), bottomEnd = CornerSize(0))
  val sides =
      if (aboveTabBar) WindowInsetsSides.Horizontal
      else WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
  Surface(
      color = MaterialTheme.lakeColors.stone.card,
      shape = shape,
      modifier = Modifier.fillMaxWidth().elevation1(shape).testTag(C.Tag.prescriptions_add_dock),
  ) {
    AddButtons(
        onAdd,
        onScan,
        Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(sides))
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
    )
  }
}

/** The two ways to add a prescription: Scan, the main action, then Enter manually. */
@Composable
private fun AddButtons(onAdd: () -> Unit, onScan: () -> Unit, modifier: Modifier) {
  SideBySideOrStacked(modifier) {
    LakeButton(
        text = stringResource(R.string.prescriptions_scan),
        onClick = onScan,
        icon = painterResource(R.drawable.ic_document_scanner),
        modifier = Modifier.testTag(C.Tag.prescriptions_scan_button),
    )
    LakeButton(
        text = stringResource(R.string.prescriptions_enter_manually),
        onClick = onAdd,
        style = LakeButtonStyle.Tonal,
        icon = rememberVectorPainter(Icons.Filled.Edit),
        modifier = Modifier.testTag(C.Tag.prescriptions_enter_manually_button),
    )
  }
}

/**
 * Two buttons side by side when both labels fit on one line, the [content]'s first taking the room
 * the second leaves, both as tall as the taller; one above the other, each the full width, when
 * they don't (at a large font), so no word is cut.
 */
@Composable
internal fun SideBySideOrStacked(modifier: Modifier, content: @Composable () -> Unit) {
  Layout(content, modifier.fillMaxWidth()) { measurables, constraints ->
    val (main, other) = measurables
    val gap = Spacing.md.roundToPx()
    val width = constraints.maxWidth
    val otherWidth = other.maxIntrinsicWidth(Constraints.Infinity)
    if (main.maxIntrinsicWidth(Constraints.Infinity) + gap + otherWidth <= width) {
      val mainWidth = width - gap - otherWidth
      val height = maxOf(main.maxIntrinsicHeight(mainWidth), other.maxIntrinsicHeight(otherWidth))
      val first = main.measure(Constraints.fixed(mainWidth, height))
      val second = other.measure(Constraints.fixed(otherWidth, height))
      layout(width, height) {
        first.place(0, 0)
        second.place(width - otherWidth, 0)
      }
    } else {
      val first = main.measure(Constraints.fixedWidth(width))
      val second = other.measure(Constraints.fixedWidth(width))
      layout(width, first.height + gap + second.height) {
        first.place(0, 0)
        second.place(0, first.height + gap)
      }
    }
  }
}

/**
 * The groups, each under its header with how many it holds; a group with nothing in it shows no
 * header. Those waiting for the patient come first: "Added by a caregiver" for the patient, "Added
 * by you" for the caregiver who added them ([caregiverOf] set). [addButtons] end the list, when
 * given.
 */
@Composable
private fun PrescriptionList(
    uiState: PrescriptionsUiState,
    caregiverOf: String?,
    onOpen: (String) -> Unit,
    onReview: (String) -> Unit,
    onDismiss: (String) -> Unit,
    addButtons: (@Composable () -> Unit)?,
) {
  val today = uiState.today
  LazyColumn(
      modifier = Modifier.fillMaxSize().testTag(C.Tag.prescriptions_list),
      contentPadding =
          PaddingValues(
              start = Spacing.lg,
              end = Spacing.lg,
              top = Spacing.md,
              bottom = Spacing.lg,
          ),
      verticalArrangement = Arrangement.spacedBy(Spacing.lg),
  ) {
    group(
        uiState.waiting,
        if (caregiverOf != null) R.string.prescriptions_added_by_you
        else R.string.prescriptions_added_by_a_caregiver,
        C.Tag.prescriptions_waiting_header,
    ) {
      // The patient reviews each on a Dawn card: tapping it opens the review
      if (caregiverOf != null) AddedByYouCard(it, caregiverOf, onOpen, onDismiss)
      else ToReviewCard(it, onReview)
    }
    group(uiState.active, R.string.prescriptions_active, C.Tag.prescriptions_active_header) {
      PrescriptionCard(it, today, onOpen)
    }
    group(
        uiState.completed,
        R.string.prescriptions_completed,
        C.Tag.prescriptions_completed_header,
    ) {
      PrescriptionCard(it, today, onOpen, isCompleted = true)
    }
    addButtons?.let { item(key = C.Tag.prescriptions_add_dock) { it() } }
  }
}

/** [prescriptions] under the header [title] and their number, unless there are none. */
private fun LazyListScope.group(
    prescriptions: List<Prescription>,
    title: Int,
    headerTag: String,
    card: @Composable (Prescription) -> Unit,
) {
  if (prescriptions.isEmpty()) return
  item(key = headerTag) { GroupHeader(stringResource(title), prescriptions.size, headerTag) }
  items(prescriptions, key = { it.id }) { card(it) }
}

/** The name of a group ("Active"), then how many prescriptions it holds ("2 prescriptions"). */
@Composable
private fun GroupHeader(title: String, count: Int, testTag: String) {
  // The count goes under the name when both don't fit on one line
  FlowRow(
      modifier =
          Modifier.padding(top = Spacing.xs)
              .semantics(mergeDescendants = true) { heading() }
              .testTag(testTag),
      horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
  ) {
    Text(title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.alignByBaseline())
    Text(
        pluralStringResource(R.plurals.prescriptions_count, count, count),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.alignByBaseline(),
    )
  }
}

/**
 * One prescription: its date and who prescribed it (the date alone when the prescriber wasn't
 * entered), then each of its medications with where it is [today], or its name alone without
 * [today]. A [isCompleted] one is flat and dimmed, as are the medications that ended. [label] goes
 * under the prescriber, by default "Added by Sam", and "· Not confirmed" until the patient confirms
 * it; [action] goes before the chevron. Without [onOpen], the card can't be opened.
 */
@Composable
private fun PrescriptionCard(
    prescription: Prescription,
    today: LocalDate?,
    onOpen: ((String) -> Unit)?,
    isCompleted: Boolean = false,
    label: @Composable () -> Unit = {
      prescription.addedByName?.let { AddedBy(it, isConfirmed = prescription.isConfirmed) }
    },
    action: @Composable () -> Unit = {},
) {
  val modifier =
      Modifier.semantics(mergeDescendants = true) {}
          .then(if (onOpen != null) Modifier.clickable { onOpen(prescription.id) } else Modifier)
          .testTag(C.Tag.prescriptionsItem(prescription.id))
  val content: @Composable () -> Unit = {
    Column(
        Modifier.padding(
            start = Spacing.lgPlus,
            end = Spacing.md,
            top = Spacing.lg,
            bottom = Spacing.sm,
        )
    ) {
      CardHeader(prescription, isCompleted, chevron = onOpen != null, label, action)
      val dayFormat = rememberDayFormatter("MMMd")
      prescription.medications.forEach { medication ->
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        MedicationRow(medication, today?.let { medication.statusOn(it) }, dayFormat)
      }
    }
  }
  // A completed prescription only keeps its outline, so the active ones lead
  if (isCompleted)
      Surface(
          shape = MaterialTheme.shapes.medium,
          color = Color.Transparent,
          border = BorderStroke(HAIRLINE, MaterialTheme.lakeColors.stone.cardBorder),
          modifier = modifier.fillMaxWidth(),
          content = content,
      )
  else StoneCard(modifier, shape = MaterialTheme.shapes.medium, content = content)
}

/** The date, the prescriber and [label], then [action] and the chevron. */
@Composable
private fun CardHeader(
    prescription: Prescription,
    isCompleted: Boolean,
    chevron: Boolean,
    label: @Composable () -> Unit,
    action: @Composable () -> Unit,
) {
  val dimmed = MaterialTheme.colorScheme.onSurfaceVariant
  Row(
      modifier = Modifier.padding(bottom = Spacing.sm),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
  ) {
    Column(Modifier.weight(1f)) {
      Text(
          displayDateTimeFormats().date(prescription.prescribedOn),
          style = MaterialTheme.typography.labelSmall,
          color = dimmed,
      )
      prescription.prescriber?.let {
        Text(
            it,
            style = MaterialTheme.typography.titleMedium,
            color = if (isCompleted) dimmed else Color.Unspecified,
        )
      }
      label()
    }
    action()
    if (chevron) Chevron()
  }
}

/** A medication's name and its [status], if any: dimmed once it ended. */
@Composable
private fun MedicationRow(
    medication: Medication,
    status: MedicationStatus?,
    dayFormat: DateTimeFormatter,
) {
  val ended = status is MedicationStatus.Completed
  // The chip goes under the name when both don't fit on one line
  FlowRow(
      modifier =
          Modifier.fillMaxWidth().padding(end = Spacing.sm, top = Spacing.md, bottom = Spacing.md),
      horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
      verticalArrangement = Arrangement.spacedBy(Spacing.xs),
  ) {
    Text(
        medication.name,
        style = MaterialTheme.typography.titleMedium,
        color = if (ended) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified,
        modifier = Modifier.weight(1f).align(Alignment.CenterVertically),
    )
    if (status != null) {
      StatusChip(
          status,
          dayFormat,
          C.Tag.prescriptionsMedicationStatus(medication.id),
          Modifier.align(Alignment.CenterVertically),
      )
    }
  }
}

/**
 * Where a medication is: a teal chip with a dot while it is taken, a stone one before it starts and
 * once it ended. The words say it, not only the color.
 */
@Composable
private fun StatusChip(
    status: MedicationStatus,
    dayFormat: DateTimeFormatter,
    testTag: String,
    modifier: Modifier = Modifier,
) {
  val text =
      when (status) {
        is MedicationStatus.Active ->
            stringResource(R.string.prescriptions_status_active, dayFormat.format(status.until))
        MedicationStatus.Ongoing -> stringResource(R.string.prescriptions_status_ongoing)
        is MedicationStatus.Completed ->
            stringResource(R.string.prescriptions_status_completed, dayFormat.format(status.on))
        is MedicationStatus.Upcoming ->
            stringResource(R.string.prescriptions_status_upcoming, dayFormat.format(status.starts))
      }
  val taken = status is MedicationStatus.Active || status == MedicationStatus.Ongoing
  Chip(
      text,
      modifier = modifier,
      testTag = testTag,
      container =
          if (taken) MaterialTheme.colorScheme.primaryContainer
          else MaterialTheme.lakeColors.stone.chip,
      content =
          if (taken) MaterialTheme.colorScheme.onPrimaryContainer
          else MaterialTheme.colorScheme.onSurfaceVariant,
      dot = if (taken) MaterialTheme.colorScheme.primary else null,
  )
}

/** A small pill with [text], after an optional [dot] of that color. */
@Composable
private fun Chip(
    text: String,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
    testTag: String? = null,
    dot: Color? = null,
) {
  Surface(
      shape = MaterialTheme.shapes.full,
      color = container,
      contentColor = content,
      modifier = modifier,
  ) {
    Row(
        modifier = Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
      if (dot != null)
          Surface(
              shape = MaterialTheme.shapes.full,
              color = dot,
              modifier = Modifier.size(DOT_SIZE),
          ) {}
      Text(
          text,
          style = MaterialTheme.typography.labelMedium,
          modifier = testTag?.let { Modifier.testTag(it) } ?: Modifier,
      )
    }
  }
}

@Composable
private fun Chevron() {
  Icon(
      painterResource(R.drawable.ic_chevron_right),
      contentDescription = null,
      tint = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.size(CHEVRON_SIZE),
  )
}

/**
 * A prescription a caregiver added, waiting for the patient: on a Dawn card, the color of what the
 * app wants checked, with its date, who prescribed it, its medications and who added it. Tapping it
 * opens the review.
 */
@Composable
private fun ToReviewCard(prescription: Prescription, onReview: (String) -> Unit) {
  val onDawn = MaterialTheme.colorScheme.onSecondaryContainer
  Surface(
      shape = MaterialTheme.shapes.medium,
      color = MaterialTheme.colorScheme.secondaryContainer,
      contentColor = onDawn,
      border = BorderStroke(DAWN_BORDER, MaterialTheme.colorScheme.secondary),
      modifier =
          Modifier.fillMaxWidth()
              .semantics(mergeDescendants = true) {}
              .clickable { onReview(prescription.id) }
              .testTag(C.Tag.prescriptionsItem(prescription.id)),
  ) {
    Row(
        modifier =
            Modifier.padding(
                start = Spacing.lg,
                end = Spacing.sm,
                top = Spacing.md,
                bottom = Spacing.md,
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
      Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
        // The date first, as on the other cards: two from the same prescriber stay apart
        Text(
            displayDateTimeFormats().date(prescription.prescribedOn),
            style = MaterialTheme.typography.labelSmall,
        )
        prescription.prescriber?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
        Text(
            prescription.medications.joinToString(", ") { it.name },
            style = MaterialTheme.typography.bodyMedium,
        )
        prescription.addedByName?.let { AddedBy(it, isConfirmed = false) }
      }
      Chevron()
    }
  }
}

/**
 * A prescription the caregiver added, under "Added by you": where it is for [patient] ("Waiting for
 * Anne", "Accepted by Anne", "Rejected by Anne"), and once decided a close button ([onDismiss]). A
 * rejected one has no detail to open.
 */
@Composable
private fun AddedByYouCard(
    prescription: Prescription,
    patient: String,
    onOpen: (String) -> Unit,
    onDismiss: (String) -> Unit,
) {
  val confirmation = prescription.confirmation
  val colors = MaterialTheme.colorScheme
  val (text, container, content) =
      when (confirmation) {
        PrescriptionConfirmation.PENDING ->
            Triple(
                R.string.prescriptions_waiting_for,
                MaterialTheme.lakeColors.stone.chip,
                colors.onSurfaceVariant,
            )
        PrescriptionConfirmation.CONFIRMED ->
            Triple(
                R.string.prescriptions_accepted_by,
                colors.primaryContainer,
                colors.onPrimaryContainer,
            )
        PrescriptionConfirmation.REJECTED ->
            Triple(
                R.string.prescriptions_rejected_by,
                colors.errorContainer,
                colors.onErrorContainer,
            )
      }
  val state = stringResource(text, patient)
  PrescriptionCard(
      prescription,
      // Where it is for the patient matters here, not where its medications are
      today = null,
      onOpen = onOpen.takeIf { confirmation != PrescriptionConfirmation.REJECTED },
      // On its own line, so a long prescriber's name isn't cut
      label = { Chip(state, container, content, modifier = Modifier.padding(top = Spacing.xs)) },
      action = {
        if (confirmation != PrescriptionConfirmation.PENDING) {
          IconButton(
              onClick = { onDismiss(prescription.id) },
              modifier = Modifier.testTag(C.Tag.prescriptionsDismiss(prescription.id)),
          ) {
            Icon(
                Icons.Default.Close,
                contentDescription = stringResource(R.string.prescriptions_dismiss),
            )
          }
        }
      },
  )
}

/**
 * Design: M3, "List and detail · Empty". For a caregiver, the hint uses the patient's first name
 * ([caregiverOf]) instead of saying how to add one: if the patient lets them add, the add buttons
 * still show.
 */
@Composable
private fun EmptyState(caregiverOf: String?) {
  MessageArea(Modifier.testTag(C.Tag.prescriptions_empty)) {
    Column(
        Modifier.padding(Spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
      Icon(
          painter = painterResource(R.drawable.ic_prescriptions),
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.size(48.dp),
      )
      Text(
          text = stringResource(R.string.prescriptions_empty_title),
          style = MaterialTheme.typography.titleLarge,
          textAlign = TextAlign.Center,
      )
      Text(
          text =
              caregiverOf?.let { stringResource(R.string.prescriptions_empty_hint_for, it) }
                  ?: stringResource(R.string.prescriptions_empty_hint),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
      )
    }
  }
}

/** The list couldn't be loaded: whose it is, and a way to retry. */
@Composable
private fun ErrorState(caregiverOf: String?, onRetry: () -> Unit) {
  MessageArea(Modifier.testTag(C.Tag.prescriptions_error)) {
    LakeMessageState(
        title =
            caregiverOf?.let { stringResource(R.string.prescriptions_error_title_for, it) }
                ?: stringResource(R.string.prescriptions_error_title),
        message = stringResource(R.string.prescriptions_error_hint),
        actionLabel = stringResource(R.string.prescriptions_retry),
        onAction = onRetry,
        actionTestTag = C.Tag.prescriptions_retry_button,
    )
  }
}

/** Who prescribed it, unless it wasn't entered. */
private val Prescription.prescriber: String?
  get() = prescribedBy?.trim()?.takeIf { it.isNotEmpty() }

/** The hairline around a completed prescription, as around the stone cards. */
private val HAIRLINE = 1.dp

/** The border of a prescription waiting for the patient, as around a field to check. */
private val DAWN_BORDER = 1.5.dp

/** The dot of a medication's chip while it is taken. */
private val DOT_SIZE = 6.dp

/** The chevron of a card that opens its prescription. */
private val CHEVRON_SIZE = 20.dp
