// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.reminder

import android.util.Log
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.model.session.RejectedWritesProvider
import com.github.se.oncompanion.model.session.SessionAccess
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.tasks.await

/**
 * [NotificationPreferencesRepository] backed by Cloud Firestore: one document at
 * `/users/{uid}/preferences/notifications`, `{appointments, events, medications, updatedAt}`.
 *
 * Like the other repositories, a write returns once saved on the device; if the server later
 * rejects it, Firestore undoes it and it is reported to [rejectedWrites].
 */
class NotificationPreferencesRepositoryFirestore(
    // A function, so a test can give the emulator's instance
    private val dbProvider: () -> FirebaseFirestore = SessionAccess::firestore,
    private val rejectedWrites: RejectedWrites = RejectedWritesProvider.rejectedWrites,
) : NotificationPreferencesRepository {

  // Firestore is only accessed when first used, so a ViewModel default can create this repository
  // where Firebase isn't initialized, like unit tests
  private val db: FirebaseFirestore
    get() = dbProvider()

  override suspend fun getCached(uid: String): NotificationPreferences = SessionAccess.operation {
    preferencesIn(document(uid).get(Source.CACHE).await())
  }

  override fun observe(uid: String): Flow<NotificationPreferences> =
      SessionAccess.snapshots {
            val registration =
                // Firestore gives either the snapshot (an empty one while nothing is saved) or
                // the error that ends the listener
                document(uid).addSnapshotListener { snapshot, error ->
                  if (snapshot != null) trySend(preferencesIn(snapshot)) else close(error)
                }
            awaitClose { registration.remove() }
          }
          .distinctUntilChanged()

  override suspend fun set(uid: String, category: NotificationCategory, enabled: Boolean) =
      SessionAccess.operation {
        // Merged, with only this category: writing all three would put back, from this phone's
        // older copy, a category another phone changed meanwhile.
        // Not awaited: the task only completes once the server confirms, which never happens
        // offline
        document(uid)
            .set(
                mapOf(
                    fieldOf(category) to enabled,
                    FIELD_UPDATED_AT to FieldValue.serverTimestamp(),
                ),
                SetOptions.merge(),
            )
            .addOnFailureListener { e ->
              Log.e(
                  TAG,
                  "The server rejected the notification preferences; they were rolled back",
                  e,
              )
              rejectedWrites.report()
            }
        Unit
      }

  private fun document(uid: String) =
      db.collection(USERS_COLLECTION).document(uid).collection(COLLECTION).document(DOCUMENT)

  /** The preferences in [doc]; a missing or malformed field keeps its default, so it stays on. */
  private fun fieldOf(category: NotificationCategory) =
      when (category) {
        NotificationCategory.APPOINTMENTS -> FIELD_APPOINTMENTS
        NotificationCategory.EVENTS -> FIELD_EVENTS
        NotificationCategory.MEDICATIONS -> FIELD_MEDICATIONS
      }

  private fun preferencesIn(doc: DocumentSnapshot): NotificationPreferences {
    val defaults = NotificationPreferences()
    return NotificationPreferences(
        appointments = (doc.get(FIELD_APPOINTMENTS) as? Boolean) ?: defaults.appointments,
        events = (doc.get(FIELD_EVENTS) as? Boolean) ?: defaults.events,
        medications = (doc.get(FIELD_MEDICATIONS) as? Boolean) ?: defaults.medications,
    )
  }

  companion object {
    const val USERS_COLLECTION = "users"
    const val COLLECTION = "preferences"
    const val DOCUMENT = "notifications"
    const val FIELD_APPOINTMENTS = "appointments"
    const val FIELD_EVENTS = "events"
    const val FIELD_MEDICATIONS = "medications"
    const val FIELD_UPDATED_AT = "updatedAt"
    private const val TAG = "NotificationPreferences"
  }
}
