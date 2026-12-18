// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.notification

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.notification.CircleItem
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.common.toCalendarDay
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.medication.PrescriptionConfirmation
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.NotificationAction
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.common.CHEVRON_SIZE
import com.github.se.oncompanion.ui.common.CardLink
import com.github.se.oncompanion.ui.common.LINK_HEIGHT
import com.github.se.oncompanion.ui.common.displayDateTimeFormats
import com.github.se.oncompanion.ui.navigation.route
import com.github.se.oncompanion.ui.overview.entrySummary
import com.github.se.oncompanion.ui.overview.toLatestEntry
import com.github.se.oncompanion.ui.symptom.symptomName
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.cardDetail
import com.github.se.oncompanion.ui.theme.cardEyebrow
import com.github.se.oncompanion.ui.theme.cardTitle
import com.github.se.oncompanion.ui.theme.full
import com.github.se.oncompanion.ui.theme.lakeColors
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * One thing a member of the care circle did for the patient, in the "Your circle" sheet: who and
 * when, the item as it is now, and the way to open it (design: M3, "Overview · Patient · Care
 * circle · Note and prescription"), (design: M3, "Overview · Patient · Care circle · Prescription
 * states"), (design: M3, "Overview · Patient · Care circle · Event states"), (design: M3, "Overview
 * · Patient · Care circle · Note only"), (design: M3, "Overview · Patient · Care circle ·
 * Changed"). A note shows all its text and opens nothing, and so does a deleted item, which shows
 * its title and date instead. A prescription still waiting for the patient is outlined in dawn,
 * like the app's other "look at this" content (DESIGN.md: check).
 *
 * @param onOpen opens this route, picked when the card is tapped by
 *   [com.github.se.oncompanion.ui.navigation.route]: for a prescription, the review form while it
 *   waits, its page otherwise; the item's page for any other kind
 * @param onClear clears the card from the sheet, from its ✕ on the line of who and when (design:
 *   M3, "Overview · Patient · Care circle · Many · Clear")
 */
@Composable
fun CircleNotificationCard(
    card: CircleCard,
    onOpen: (String) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
  val colors = MaterialTheme.colorScheme
  val stone = MaterialTheme.lakeColors.stone
  val notification = card.notification
  val deleted = notification.kind.action == NotificationAction.DELETED
  // A deleted item is gone: the sheet shows its card only once the phone no longer has it
  val item = if (deleted) null else card.item
  val waiting =
      (item as? CircleItem.OfPrescription)?.prescription?.confirmation ==
          PrescriptionConfirmation.PENDING
  val open: () -> Unit = { notification.route(item)?.let(onOpen) }
  // A note's badge sits on a Dawn disc, as Figma draws it (DESIGN.md, the patient's Overview)
  val note = notification.section == null
  val openTag = C.Tag.circleSheetOpen(notification.id)
  val who =
      stringResource(
          notification.kind.who,
          notification.actorFirstName,
          displayDateTimeFormats().time(card.time),
      )
  Surface(
      shape = MaterialTheme.shapes.large,
      color = stone.card,
      contentColor = colors.onSurface,
      border =
          if (waiting) BorderStroke(WAITING_BORDER, colors.secondary)
          else BorderStroke(CARD_BORDER, stone.cardBorder),
      modifier = modifier.fillMaxWidth().testTag(C.Tag.circleSheetCard(notification.id)),
  ) {
    Box {
      Row(
          Modifier.padding(
              start = Spacing.lg,
              top = Spacing.lg,
              end = CLEAR_ROOM,
              bottom = Spacing.lg,
          ),
          horizontalArrangement = Arrangement.spacedBy(Spacing.md),
      ) {
        Box(
            Modifier.size(BADGE)
                .background(
                    if (note) colors.secondaryContainer else stone.badge,
                    MaterialTheme.shapes.full,
                ),
            contentAlignment = Alignment.Center,
        ) {
          Icon(
              painterResource(notification.section.icon),
              contentDescription = null,
              tint = if (note) colors.onSecondaryContainer else stone.onBadge,
          )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
          Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
          ) {
            Initial(notification.actorFirstName)
            Text(
                text = who,
                style = MaterialTheme.typography.cardEyebrow,
                color = colors.onSurfaceVariant,
            )
          }
          when {
            deleted -> DeletedLines(notification)
            else -> CurrentItemLines(notification, item, open, openTag)
          }
        }
      }
      ClearButton(who, onClear, notification.id, Modifier.align(Alignment.TopEnd))
    }
  }
}

/**
 * The card's ✕, centered on the line of [who] and when, whose height grows with the font: the
 * initial's disc or the text, whichever is taller.
 */
@Composable
private fun ClearButton(who: String, onClear: () -> Unit, id: String, modifier: Modifier) {
  val line =
      with(LocalDensity.current) {
        maxOf(INITIAL.toDp(), MaterialTheme.typography.cardEyebrow.lineHeight.toDp())
      }
  IconButton(
      onClick = onClear,
      modifier =
          modifier
              .padding(
                  top = (Spacing.lg + line / 2 - CLEAR / 2).coerceAtLeast(0.dp),
                  end = Spacing.xs,
              )
              .size(CLEAR)
              .testTag(C.Tag.circleSheetClear(id)),
  ) {
    Icon(
        painterResource(R.drawable.ic_close),
        contentDescription = stringResource(R.string.circle_sheet_clear_one, who),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

/** The item as it is now, with the way to open it, or what the card says once it is gone. */
@Composable
private fun CurrentItemLines(
    notification: CircleNotification,
    item: CircleItem?,
    open: () -> Unit,
    openTag: String,
) {
  when (item) {
    null -> Detail(stringResource(notification.section.gone))
    // Sent just before its notification: still coming, not gone
    CircleItem.NotePending -> Detail(stringResource(R.string.circle_sheet_note_pending))
    // Not on the phone yet (offline): it isn't gone, and its page can still be opened
    CircleItem.EventPending -> {
      Detail(stringResource(R.string.circle_sheet_event_pending))
      CardLink(
          stringResource(R.string.circle_sheet_see_event),
          open,
          Modifier.heightIn(min = LINK_HEIGHT).testTag(openTag),
      )
    }
    is CircleItem.OfPrescription -> PrescriptionLines(item.prescription, open, openTag)
    is CircleItem.OfSymptom -> SymptomLine(item.entry, open, openTag)
    is CircleItem.OfAppointment -> {
      val at = item.appointment.scheduledAt.atZone(ZoneId.systemDefault())
      ItemLines(
          title = item.appointment.title,
          detail = whenAndWhere(at.toLocalDate(), at.toLocalTime(), item.appointment.location),
          link = stringResource(R.string.circle_sheet_see_appointment),
          onOpen = open,
          openTag = openTag,
      )
    }
    // All of it, however long: there is no page with the note
    is CircleItem.OfNote -> Text(text = item.note.text, style = MaterialTheme.typography.bodyLarge)
    is CircleItem.OfEvent ->
        ItemLines(
            title = item.event.title,
            detail =
                whenAndWhere(
                    item.event.startDateTime.toLocalDate(),
                    item.event.startDateTime.toLocalTime(),
                    item.event.place,
                ),
            link = stringResource(R.string.circle_sheet_see_event),
            onOpen = open,
            openTag = openTag,
        )
  }
}

/**
 * A deleted item, which the patient will no longer find (design: M3, "Overview · Patient · Care
 * circle · Deleted and removed"): its title and date as they were when it was deleted, and no link.
 * A symptom says its types as the journal does, an appointment and a symptom their day and time, a
 * prescription the day it was written.
 */
@Composable
private fun DeletedLines(notification: CircleNotification) {
  val formats = displayDateTimeFormats()
  val title =
      if (notification.section == CarePermission.SYMPTOMS) symptomTitle(notification.title)
      else notification.title.joinToString(NAME_SEPARATOR)
  Text(
      text = title,
      style = MaterialTheme.typography.cardTitle,
      modifier = Modifier.testTag(C.Tag.circleSheetDeletedTitle(notification.id)),
  )
  notification.date?.let { date ->
    Detail(
        // A prescription's day is stored as a calendar day, the same wherever the phone is
        if (notification.section == CarePermission.PRESCRIPTIONS) formats.date(date.toCalendarDay())
        else
            date.atZone(ZoneId.systemDefault()).let { at ->
              listOf(formats.date(at.toLocalDate()), formats.time(at.toLocalTime()))
                  .joinToString(SEPARATOR)
            }
    )
  }
}

/**
 * A deleted symptom's names, from its copied title: its types, then, when "Other" is one of them,
 * its name, "" when it has none. A type this version of the app doesn't know is left out.
 */
@Composable
private fun symptomTitle(title: List<String>): String {
  // When "Other" is one of the types, its name always comes last, so a type can't be taken for it
  val named = SymptomType.OTHER.name in title.dropLast(1)
  val types = if (named) title.dropLast(1) else title
  val otherName = if (named) title.last().ifEmpty { null } else null
  return types
      .mapNotNull { name -> SymptomType.entries.find { it.name == name } }
      .map { symptomName(it, otherName) }
      .joinToString(NAME_SEPARATOR)
}

/**
 * The icon on the card's badge: its item's section, whatever was done to it; a heart for a note.
 */
private val CarePermission?.icon: Int
  @DrawableRes
  get() =
      when (this) {
        CarePermission.PRESCRIPTIONS -> R.drawable.ic_pill
        CarePermission.SYMPTOMS -> R.drawable.ic_pen
        CarePermission.PLANNING -> R.drawable.ic_calendar
        CarePermission.EVENTS -> R.drawable.ic_tab_events
        null -> R.drawable.ic_heart
      }

/** Who did it and when: "Marc · 08:05 · added", "Sophie · 07:50 · logged for you"... */
private val NotificationKind.who: Int
  @StringRes
  get() =
      when (this) {
        NotificationKind.PRESCRIPTION_ADDED -> R.string.circle_sheet_added
        NotificationKind.SYMPTOM_LOGGED -> R.string.circle_sheet_logged_for_you
        NotificationKind.APPOINTMENT_ADDED -> R.string.circle_sheet_added_appointment
        NotificationKind.EVENT_CONFIRMED -> R.string.circle_sheet_confirmed_for_you
        NotificationKind.NOTE_SENT -> R.string.circle_sheet_note_from
        NotificationKind.PRESCRIPTION_EDITED -> R.string.circle_sheet_changed_prescription
        NotificationKind.SYMPTOM_EDITED,
        NotificationKind.APPOINTMENT_EDITED -> R.string.circle_sheet_changed
        NotificationKind.PRESCRIPTION_DELETED -> R.string.circle_sheet_deleted_prescription
        NotificationKind.SYMPTOM_DELETED,
        NotificationKind.APPOINTMENT_DELETED -> R.string.circle_sheet_deleted
        NotificationKind.REGISTRATION_REMOVED -> R.string.circle_sheet_registration_removed
      }

/** What the card says once its item is gone, as its page would say. */
private val CarePermission?.gone: Int
  @StringRes
  get() =
      when (this) {
        CarePermission.PRESCRIPTIONS -> R.string.prescription_detail_not_found_title
        CarePermission.SYMPTOMS -> R.string.symptom_detail_not_found_title
        CarePermission.PLANNING -> R.string.circle_sheet_appointment_gone
        CarePermission.EVENTS -> R.string.circle_sheet_event_gone
        null -> R.string.circle_sheet_note_gone
      }

/**
 * "8 Oct 2026 · 10:00 · HUG, ground floor": the day and the time in the formats chosen in Settings,
 * and the place when there is one.
 */
@Composable
private fun whenAndWhere(date: LocalDate, time: LocalTime, place: String?): String {
  val formats = displayDateTimeFormats()
  return listOfNotNull(formats.date(date), formats.time(time), place?.takeIf { it.isNotBlank() })
      .joinToString(SEPARATOR)
}

@Composable
private fun Detail(text: String) {
  Text(
      text = text,
      style = MaterialTheme.typography.cardDetail,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
  )
}

/** An appointment or an event: its title, when and where, and the link to its page. */
@Composable
private fun ItemLines(
    title: String,
    detail: String,
    link: String,
    onOpen: () -> Unit,
    openTag: String,
) {
  Text(text = title, style = MaterialTheme.typography.cardTitle)
  Detail(detail)
  CardLink(link, onOpen, Modifier.heightIn(min = LINK_HEIGHT).testTag(openTag))
}

/**
 * The symptoms logged, as the Overview says them ("Nausea 3/10"), on a row that opens the entry,
 * with a chevron, as the design draws it.
 */
@Composable
private fun SymptomLine(entry: SymptomEntry, onOpen: () -> Unit, openTag: String) {
  Row(
      Modifier.fillMaxWidth()
          .heightIn(min = LINK_HEIGHT)
          .clip(MaterialTheme.shapes.medium)
          .clickable(role = Role.Button, onClick = onOpen)
          .testTag(openTag),
      verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
        text = entrySummary(entry.toLatestEntry(ZoneId.systemDefault())),
        style = MaterialTheme.typography.cardTitle,
        modifier = Modifier.weight(1f),
    )
    Icon(
        painterResource(R.drawable.ic_chevron_right),
        contentDescription = null,
        tint = MaterialTheme.lakeColors.primaryText,
        modifier = Modifier.size(CHEVRON_SIZE),
    )
  }
}

/**
 * The prescription as it is now: its prescriber and state, its medications, and its link while
 * there is something to open. A rejected one keeps its medications but has no link.
 */
@Composable
private fun PrescriptionLines(prescription: Prescription, onOpen: () -> Unit, openTag: String) {
  val colors = MaterialTheme.colorScheme
  // The state at the end of the line, or under the name when both don't fit (large fonts)
  FlowRow(
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalArrangement = Arrangement.spacedBy(Spacing.xs),
      itemVerticalAlignment = Alignment.CenterVertically,
      modifier = Modifier.fillMaxWidth(),
  ) {
    Text(
        text =
            prescription.prescribedBy?.takeIf { it.isNotBlank() }
                ?: stringResource(R.string.circle_sheet_prescription),
        style = MaterialTheme.typography.cardTitle,
        modifier = Modifier.padding(end = Spacing.sm),
    )
    when (prescription.confirmation) {
      PrescriptionConfirmation.PENDING ->
          StatusChip(
              stringResource(R.string.circle_sheet_to_confirm),
              colors.secondaryContainer,
              colors.onSecondaryContainer,
          )
      PrescriptionConfirmation.CONFIRMED ->
          StatusChip(
              stringResource(R.string.circle_sheet_confirmed),
              colors.primaryContainer,
              colors.onPrimaryContainer,
          )
      PrescriptionConfirmation.REJECTED ->
          StatusChip(
              stringResource(R.string.circle_sheet_rejected),
              colors.errorContainer,
              colors.onErrorContainer,
          )
    }
  }
  Text(
      text = prescription.medications.joinToString(", ") { it.name },
      style = MaterialTheme.typography.cardDetail,
      color = colors.onSurfaceVariant,
  )
  // A rejected prescription was removed from the patient's: nothing to open
  if (prescription.confirmation != PrescriptionConfirmation.REJECTED) {
    CardLink(
        stringResource(R.string.circle_sheet_see_prescription),
        onOpen,
        Modifier.heightIn(min = LINK_HEIGHT).testTag(openTag),
    )
  }
}

/**
 * A member's initial on a small disc, as on the cards. Decorative: TalkBack skips it, as the line
 * next to it says the name.
 */
@Composable
private fun Initial(name: String) {
  // Sized in sp, so the disc grows with the letter at large font sizes
  val size = with(LocalDensity.current) { INITIAL.toDp() }
  Box(
      Modifier.size(size)
          .background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.full),
      contentAlignment = Alignment.Center,
  ) {
    Text(
        text = name.take(1).uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.semantics { hideFromAccessibility() },
    )
  }
}

@Composable
private fun StatusChip(text: String, container: Color, content: Color) {
  Text(
      text = text,
      style = MaterialTheme.typography.labelMedium,
      color = content,
      modifier =
          Modifier.background(container, MaterialTheme.shapes.full)
              .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
  )
}

// Between the day, the time and the place
private const val SEPARATOR = " · "

// Between the names of a deleted item: its symptoms or its medications
private const val NAME_SEPARATOR = ", "

// The sizes of the card's parts
private val BADGE = 40.dp
private val INITIAL = 20.sp
private val CARD_BORDER = 1.dp
private val WAITING_BORDER = 1.5.dp
private val CLEAR = 48.dp
// The text's room from the card's end: the ✕ and its 4 dp from the edge
private val CLEAR_ROOM = CLEAR + Spacing.xs
