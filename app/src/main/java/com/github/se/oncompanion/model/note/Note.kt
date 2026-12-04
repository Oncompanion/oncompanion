// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.note

import com.github.se.oncompanion.model.notification.CircleNotification
import java.time.Duration
import java.time.Instant

/**
 * A gentle note a member of the care circle sent the patient, e.g. "Thinking of you today". It is
 * one-way: the patient reads it in their "Your circle" sheet and can't reply.
 *
 * @property id its document ID, made on the sender's phone before the first write, so sending it
 *   again writes the same note rather than a second one
 * @property text what the note says
 * @property senderUid who sent it
 * @property sentAt when the server received it; `null` in a note being sent, as the server sets it
 */
data class Note(
    val id: String,
    val text: String,
    val senderUid: String,
    val sentAt: Instant? = null,
) {
  /**
   * Whether firestore.rules accept it: an ID, a sender, and text of 1 to [MAX_LENGTH] characters.
   */
  fun isValid(): Boolean =
      id.isNotBlank() &&
          '/' !in id &&
          senderUid.isNotBlank() &&
          text.isNotBlank() &&
          text.length <= MAX_LENGTH

  companion object {
    /** The longest note, a few sentences. Keep in sync with firestore.rules. */
    const val MAX_LENGTH = 300

    /**
     * How long a note is kept, as long as the notification that shows it. Keep in sync with the
     * TTL.
     */
    val KEPT_FOR: Duration = CircleNotification.KEPT_FOR
  }
}
