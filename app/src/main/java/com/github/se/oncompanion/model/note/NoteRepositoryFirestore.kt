// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.note

import android.util.Log
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.model.session.RejectedWritesProvider
import com.github.se.oncompanion.model.session.SessionAccess
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import java.time.Instant
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow

/**
 * [NoteRepository] backed by Cloud Firestore: a note is one document at
 * `/users/{patientUid}/notes/{noteId}`, written by the sender's phone.
 *
 * Only the patient reads their notes; a member of their circle may only create one, signed with
 * their uid, and nobody edits or deletes one (firestore.rules). Firestore deletes each one through
 * a TTL policy on `expiresAt`.
 *
 * @param clock the current time, for the expiry of a new note
 */
class NoteRepositoryFirestore(
    private val dbProvider: () -> FirebaseFirestore = SessionAccess::firestore,
    private val rejectedWrites: RejectedWrites = RejectedWritesProvider.rejectedWrites,
    private val clock: () -> Instant = Instant::now,
) : NoteRepository {

  /** Uses the given [FirebaseFirestore] instance, e.g. one connected to the emulator. */
  constructor(
      db: FirebaseFirestore,
      rejectedWrites: RejectedWrites,
      clock: () -> Instant,
  ) : this({ db }, rejectedWrites, clock)

  // Firestore is only accessed when first used, so screens can create this repository (e.g. as a
  // ViewModel default) where Firebase isn't initialized, like unit tests
  private val db: FirebaseFirestore
    get() = dbProvider()

  override fun newId(patientUid: String): String {
    requirePathSegment(patientUid)
    return notes(patientUid).document().id
  }

  override suspend fun send(patientUid: String, note: Note): Unit = SessionAccess.operation {
    requirePathSegment(patientUid)
    require(note.isValid()) { "Invalid note" }
    notes(patientUid)
        .document(note.id)
        .set(
            mapOf(
                FIELD_TEXT to note.text,
                // Named as on every item a caregiver adds: the notification rules check it
                FIELD_ADDED_BY to note.senderUid,
                FIELD_SENT_AT to FieldValue.serverTimestamp(),
                // From the phone's clock: synced late, it expires sooner, never later (rules)
                FIELD_EXPIRES_AT to Timestamp(clock().plus(Note.KEPT_FOR)),
            )
        )
        .addOnFailureListener { e ->
          // Not the message: it holds the document path
          Log.w(TAG, "The server refused note ${note.id}: ${e.javaClass.simpleName}")
          rejectedWrites.report()
        }
  }

  override fun observeNotes(patientUid: String): Flow<List<Note>> = SessionAccess.snapshots {
    requirePathSegment(patientUid)
    val registration =
        notes(patientUid).addSnapshotListener { snapshot, error ->
          // Firestore gives a snapshot whenever there is no error
          if (error != null || snapshot == null) {
            close(error)
          } else {
            trySend(snapshot.documents.mapNotNull(::fromDocument))
          }
        }
    awaitClose { registration.remove() }
  }

  /** The note in [doc], or `null` if it doesn't match what the rules let a member write. */
  private fun fromDocument(doc: DocumentSnapshot): Note? {
    val note =
        Note(
            id = doc.id,
            text = doc.getString(FIELD_TEXT).orEmpty(),
            senderUid = doc.getString(FIELD_ADDED_BY).orEmpty(),
            sentAt = doc.getTimestamp(FIELD_SENT_AT, ESTIMATE)?.toInstant(),
        )
    if (note.isValid()) return note
    Log.w(TAG, "Malformed note ${doc.id}")
    return null
  }

  private fun notes(uid: String) = db.collection(USERS).document(uid).collection(COLLECTION)

  private fun requirePathSegment(value: String) {
    require(value.isNotBlank() && '/' !in value) { "Invalid document path segment" }
  }

  companion object {
    /** The collection of a patient's notes, under their user document. */
    const val COLLECTION = "notes"
    private const val TAG = "NoteRepository"
    private const val USERS = "users"
    private const val FIELD_TEXT = "text"
    private const val FIELD_ADDED_BY = "addedBy"
    private const val FIELD_SENT_AT = "sentAt"
    private const val FIELD_EXPIRES_AT = "expiresAt"
  }
}
