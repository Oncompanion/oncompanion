// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.notification

import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.symptom.SymptomType
import java.time.Duration
import java.time.Instant

/**
 * What a caregiver did to an item, which says what they must be allowed to do (firestore.rules).
 */
enum class NotificationAction {
  /** Added it for the patient: they may add to its section. */
  ADDED,

  /** Changed it: they may edit and delete in its section, and made its last edit. */
  EDITED,

  /**
   * Deleted it: they may edit and delete in its section. The notification keeps its title and date.
   */
  DELETED,

  /** Removed the patient's registration to an event: they may edit and delete in Events. */
  REMOVED,
}

/**
 * What someone in the care circle did that a notification tells the user about. Keep in sync with
 * firestore.rules' kinds().
 *
 * @property section the section of the patient's data the item belongs to, which also names the tab
 *   it shows under; `null` for a note, which belongs to no section and shows only in the sheet
 * @property action what the caregiver did to the item
 * @property canBeSentAgain whether the same item can be news again: it can be edited again, and a
 *   registration removed and confirmed again, its ID staying the event's. Every other kind is sent
 *   once, ever
 */
enum class NotificationKind(
    val section: CarePermission?,
    val action: NotificationAction = NotificationAction.ADDED,
    val canBeSentAgain: Boolean =
        action == NotificationAction.EDITED || action == NotificationAction.REMOVED,
) {
  /** A caregiver added a prescription that waits for the patient's review. */
  PRESCRIPTION_ADDED(CarePermission.PRESCRIPTIONS),

  /** A caregiver logged a symptom in the patient's journal for them. */
  SYMPTOM_LOGGED(CarePermission.SYMPTOMS),

  /** A caregiver added an appointment to the patient's planning for them. */
  APPOINTMENT_ADDED(CarePermission.PLANNING),

  /** A caregiver confirmed the patient's registration to an event for them. */
  EVENT_CONFIRMED(CarePermission.EVENTS, canBeSentAgain = true),

  /** A member of the circle sent the patient a gentle note: any member may, whatever they see. */
  NOTE_SENT(section = null),

  /** A caregiver changed one of the patient's prescriptions. */
  PRESCRIPTION_EDITED(CarePermission.PRESCRIPTIONS, NotificationAction.EDITED),

  /** A caregiver changed one of the patient's symptoms. */
  SYMPTOM_EDITED(CarePermission.SYMPTOMS, NotificationAction.EDITED),

  /** A caregiver changed one of the patient's appointments. */
  APPOINTMENT_EDITED(CarePermission.PLANNING, NotificationAction.EDITED),

  /** A caregiver deleted one of the patient's prescriptions. */
  PRESCRIPTION_DELETED(CarePermission.PRESCRIPTIONS, NotificationAction.DELETED),

  /** A caregiver deleted one of the patient's symptoms. */
  SYMPTOM_DELETED(CarePermission.SYMPTOMS, NotificationAction.DELETED),

  /** A caregiver deleted one of the patient's appointments. */
  APPOINTMENT_DELETED(CarePermission.PLANNING, NotificationAction.DELETED),

  /** A caregiver removed the patient's registration to an event. */
  REGISTRATION_REMOVED(CarePermission.EVENTS, NotificationAction.REMOVED),
}

/**
 * Something a member of the user's care circle did for them, shown in the "Your circle" sheet. The
 * caregiver's phone creates it right after saving the item, or with the deletion in one write; the
 * recipient reads it and marks it [seen].
 *
 * It holds none of the item's content: the screen reads the item [itemId] live, so it always shows
 * its current state. A deletion is the exception: the patient will no longer find the item, so it
 * keeps the item's [title] and [date] as they were when it was deleted.
 *
 * @property kind what happened
 * @property itemId the ID of the item it happened to, e.g. the prescription
 * @property actorUid who did it
 * @property actorFirstName their first name when they did it, kept if they later leave the circle
 * @property createdAt when the server received it
 * @property seen whether the user has seen it: the care circle button shows a dot while one is
 *   unseen
 * @property title a deleted item's title: an appointment's title; a symptom's types, then, when
 *   "Other" is one of them, its name ("" when it has none), always last; a prescription's
 *   medications' names. Empty for other kinds
 * @property date a deleted item's date: when the appointment was, when the symptom occurred, or the
 *   day the prescription was written. `null` for other kinds
 */
data class CircleNotification(
    val kind: NotificationKind,
    val itemId: String,
    val actorUid: String,
    val actorFirstName: String,
    val createdAt: Instant,
    val seen: Boolean = false,
    val title: List<String> = emptyList(),
    val date: Instant? = null,
) {
  /**
   * Whether firestore.rules accept it: an item, an actor, a first name like a profile's, and a
   * title and a date for a deletion only. No part of the title is blank, except the name of a
   * deleted symptom's "Other", "" when it has none.
   */
  fun isValid(): Boolean =
      itemId.isNotBlank() &&
          actorUid.isNotBlank() &&
          actorFirstName.isNotBlank() &&
          actorFirstName.length <= MAX_ACTOR_NAME_LENGTH &&
          if (kind.action == NotificationAction.DELETED) {
            title.isNotEmpty() &&
                (if (endsWithUnnamedOther()) title.dropLast(1) else title).none { it.isBlank() } &&
                date != null
          } else title.isEmpty() && date == null

  /**
   * Whether it is a valid notice that [eventId]'s registration was removed, sent with the removal.
   */
  fun isRemovalOf(eventId: String): Boolean =
      isValid() && kind == NotificationKind.REGISTRATION_REMOVED && itemId == eventId

  /** Whether [title] is a deleted symptom's whose "Other" has no name: its last part is "". */
  private fun endsWithUnnamedOther(): Boolean =
      kind == NotificationKind.SYMPTOM_DELETED &&
          title.last().isEmpty() &&
          SymptomType.OTHER.name in title.dropLast(1)

  /** Its document ID: one addition or decision has exactly one, so it is never stored twice. */
  val id: String
    get() = idOf(kind, itemId)

  /**
   * The section its item belongs to, `null` for a note: it follows from [kind], so it is never
   * stored.
   */
  val section: CarePermission?
    get() = kind.section

  companion object {
    /** How long a notification is shown, then deleted by Firestore. Keep in sync with the TTL. */
    val KEPT_FOR: Duration = Duration.ofDays(7)

    /** The longest first name, as for every first name in the app (UserProfile.MAX_NAME_LENGTH). */
    const val MAX_ACTOR_NAME_LENGTH = 50

    /** The document ID of the notification of [kind] about item [itemId]. */
    fun idOf(kind: NotificationKind, itemId: String) = "${kind.name}_$itemId"
  }
}
