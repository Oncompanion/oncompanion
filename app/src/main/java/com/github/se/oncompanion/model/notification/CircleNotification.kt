// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.notification

import com.github.se.oncompanion.model.carecircle.CarePermission
import java.time.Duration
import java.time.Instant

/**
 * What someone in the care circle did that a notification tells the user about.
 *
 * @property section the section of the patient's data the item belongs to, which also names the tab
 *   it shows under; `null` for a note, which belongs to no section and shows only in the sheet
 * @property canBeSentAgain whether the same item can be news again: a registration can be removed
 *   and confirmed again, and its ID stays the event's. Every other kind is sent once, ever
 */
enum class NotificationKind(
    val section: CarePermission?,
    val canBeSentAgain: Boolean = false,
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
}

/**
 * Something a member of the user's care circle did for them, shown in the "Your circle" sheet. The
 * caregiver's phone creates it right after saving the item; the recipient reads it and marks it
 * [seen].
 *
 * It never holds the item's content (no medication names): the screen reads the item [itemId] live,
 * so it always shows its current state and no health detail is copied.
 *
 * @property kind what happened
 * @property itemId the ID of the item it happened to, e.g. the prescription
 * @property actorUid who did it
 * @property actorFirstName their first name when they did it, kept if they later leave the circle
 * @property createdAt when the server received it
 * @property seen whether the user has seen it: the care circle button shows a dot while one is
 *   unseen
 */
data class CircleNotification(
    val kind: NotificationKind,
    val itemId: String,
    val actorUid: String,
    val actorFirstName: String,
    val createdAt: Instant,
    val seen: Boolean = false,
) {
  /** Whether firestore.rules accept it: an item, an actor, and a first name like a profile's. */
  fun isValid(): Boolean =
      itemId.isNotBlank() &&
          actorUid.isNotBlank() &&
          actorFirstName.isNotBlank() &&
          actorFirstName.length <= MAX_ACTOR_NAME_LENGTH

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
