// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.note

import kotlinx.coroutines.flow.Flow

/**
 * Stores the gentle notes the care circle sends a patient.
 *
 * Writes return as soon as they are saved on the device (also offline); they reach the server when
 * there is a connection.
 */
interface NoteRepository {

  /** A new note ID for [patientUid], made on the phone without a connection: one per note. */
  fun newId(patientUid: String): String

  /**
   * Sends [note] to [patientUid], under [Note.id]. The server sets when it was sent, and Firestore
   * deletes it after [Note.KEPT_FOR].
   *
   * Call it once per note. Only a member of the patient's circle may send one, signed with their
   * own uid, and nobody changes it afterwards, so the server refuses a second send of the same note
   * too. A write the server refuses (e.g. the patient removed the sender from their circle while
   * they were offline) is undone on the phone and reported to the user.
   *
   * @throws IllegalArgumentException if the note is not [Note.isValid]
   */
  suspend fun send(patientUid: String, note: Note)

  /**
   * The notes [patientUid] was sent that Firestore hasn't deleted yet, then each change, also from
   * the phone's cache offline. Only the patient reads their notes (firestore.rules), so the flow
   * fails for anyone else, and whenever the read fails.
   */
  fun observeNotes(patientUid: String): Flow<List<Note>>
}
