// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.carecircle

import android.util.Log
import com.github.se.oncompanion.model.session.SessionAccess
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FirebaseFirestore
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow

/**
 * [LastOpened] backed by Cloud Firestore, one document per followed person at
 * `/users/{caregiverUid}/lastOpened/{patientUid}`, holding `at`. Only the caregiver reads and
 * writes theirs (firestore.rules), so their dots are the same on every phone and nothing of one
 * account stays for the next one on the same phone.
 *
 * A mark is saved on the phone at once, so it shows offline, and syncs when the connection returns.
 * If the server refuses one (e.g. a later time came from another phone first), it is only logged:
 * the caregiver just sees the dot again, and nothing they wrote is lost.
 */
class LastOpenedFirestore(
    private val dbProvider: () -> FirebaseFirestore = SessionAccess::firestore,
) : LastOpened {

  /** Uses the given [FirebaseFirestore] instance, e.g. one connected to the emulator. */
  constructor(db: FirebaseFirestore) : this({ db })

  // Firestore is only accessed when first used, so it can be installed where Firebase isn't
  // initialized, like unit tests
  private val db: FirebaseFirestore
    get() = dbProvider()

  // The latest time known for each caregiver and patient (LastOpened.key), read or written, so an
  // earlier one is never even sent
  private val latest = ConcurrentHashMap<String, Instant>()

  override fun observe(caregiverUid: String): Flow<Map<String, Instant>> = SessionAccess.snapshots {
    val registration =
        days(caregiverUid).addSnapshotListener { snapshot, error ->
          if (snapshot == null) {
            close(error)
            return@addSnapshotListener
          }
          val opened =
              snapshot.documents
                  .mapNotNull { doc ->
                    doc.getTimestamp(FIELD_AT)?.let { doc.id to it.toInstant() }
                  }
                  .toMap()
          opened.forEach { (patientUid, at) -> remember(caregiverUid, patientUid, at) }
          trySend(opened)
        }
    awaitClose { registration.remove() }
  }

  override fun markOpened(caregiverUid: String, patientUid: String, at: Instant) {
    val known = latest[LastOpened.key(caregiverUid, patientUid)]
    if (known != null && !at.isAfter(known)) return
    try {
      SessionAccess.immediate {
        remember(caregiverUid, patientUid, at)
        days(caregiverUid)
            .document(patientUid)
            .set(mapOf(FIELD_AT to Timestamp(at.epochSecond, at.nano)))
            .addOnFailureListener { e ->
              // Not the message: it holds the document path
              Log.w(TAG, "The server refused a last opened time: ${e.javaClass.simpleName}")
            }
      }
    } catch (e: IllegalStateException) {
      // Signing out: there is no one left to mark it for
      Log.w(TAG, "Not marked while signing out: ${e.javaClass.simpleName}")
    }
  }

  // Sign-out has stopped snapshot listeners and writes before removing remembered patient IDs.
  override fun clear(caregiverUid: String?) {
    if (caregiverUid == null) latest.clear()
    else latest.keys.removeAll { it.startsWith("$caregiverUid/") }
  }

  /** Keeps [at] for [caregiverUid] and [patientUid] if it is later than the one known. */
  private fun remember(caregiverUid: String, patientUid: String, at: Instant) {
    latest.merge(LastOpened.key(caregiverUid, patientUid), at) { known, new -> maxOf(known, new) }
  }

  private fun days(caregiverUid: String) =
      db.collection(USERS).document(caregiverUid).collection(LAST_OPENED)

  private companion object {
    const val TAG = "LastOpened"
    const val USERS = "users"
    const val LAST_OPENED = "lastOpened"
    const val FIELD_AT = "at"
  }
}
