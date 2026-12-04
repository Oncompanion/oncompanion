// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.note

/**
 * Stores the gentle notes the care circle sends a patient.
 *
 * Writes return as soon as they are saved on the device (also offline); they reach the server when
 * there is a connection.
 */
interface NoteRepository {

  /**
   * A new note ID for [patientUid], made on the phone without a connection. The sender keeps it
   * until the note is sent, so a retry writes the same note.
   */
  fun newId(patientUid: String): String

  /**
   * Sends [note] to [patientUid], under [Note.id]. Its `sentAt` is ignored and set by the server,
   * and Firestore deletes it after [Note.KEPT_FOR].
   *
   * Only a member of the patient's circle may send one, signed with their own uid, and nobody
   * changes it afterwards: a write the server refuses (e.g. the patient removed the sender from
   * their circle while they were offline) is undone on the phone and reported to the user.
   *
   * @throws IllegalArgumentException if the note is not [Note.isValid]
   */
  suspend fun send(patientUid: String, note: Note)
}
