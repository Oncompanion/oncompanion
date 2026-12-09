// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.reminder

import android.util.Log
import com.github.se.oncompanion.model.carecircle.CareCircleInviteRepositoryFirestore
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
 * `/users/{uid}/preferences/notifications`, `{appointments, events, medications, summaryCard,
 * updatedAt}`.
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
    ownPreferencesIn(document(uid).get(Source.CACHE).await())
  }

  override fun observe(uid: String): Flow<NotificationPreferences> =
      SessionAccess.snapshots {
            val registration =
                // Firestore gives either the snapshot (an empty one while nothing is saved) or
                // the error that ends the listener
                document(uid).addSnapshotListener { snapshot, error ->
                  if (snapshot != null) trySend(ownPreferencesIn(snapshot)) else close(error)
                }
            awaitClose { registration.remove() }
          }
          .distinctUntilChanged()

  override suspend fun set(uid: String, category: NotificationCategory, enabled: Boolean) =
      saveChoice(uid, fieldOf(category), enabled)

  override suspend fun setSummaryCard(uid: String, enabled: Boolean) =
      saveChoice(uid, FIELD_SUMMARY_CARD, enabled)

  /** Saves [uid]'s choice in [field] alone, as [enabled] says. */
  private suspend fun saveChoice(uid: String, field: String, enabled: Boolean) =
      SessionAccess.operation {
        // Merged, with only this choice: writing them all would put back, from this phone's older
        // copy, a choice another phone changed meanwhile.
        // Not awaited: the task only completes once the server confirms, which never happens
        // offline
        document(uid)
            .set(
                mapOf(field to enabled, FIELD_UPDATED_AT to FieldValue.serverTimestamp()),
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

  override suspend fun getCachedFollowed(
      caregiverUid: String
  ): Map<String, NotificationPreferences> = SessionAccess.operation {
    followed(caregiverUid).get(Source.CACHE).await().documents.associate {
      it.id to preferencesIn(it, ::followedFieldOf)
    }
  }

  override fun observeFollowed(caregiverUid: String): Flow<Map<String, NotificationPreferences>> =
      SessionAccess.snapshots {
            val registration =
                followed(caregiverUid).addSnapshotListener { snapshot, error ->
                  if (snapshot != null)
                      trySend(
                          snapshot.documents.associate {
                            it.id to preferencesIn(it, ::followedFieldOf)
                          }
                      )
                  else close(error)
                }
            awaitClose { registration.remove() }
          }
          .distinctUntilChanged()

  override suspend fun setFollowed(
      caregiverUid: String,
      patientUid: String,
      category: NotificationCategory,
      enabled: Boolean,
  ) = SessionAccess.operation {
    // An update, not a set: it never brings back the document of a patient who removed the
    // caregiver, and the server rejects it then. Not awaited, as offline it never completes
    followed(caregiverUid)
        .document(patientUid)
        .update(followedFieldOf(category), enabled)
        .addOnFailureListener { e ->
          // The path names the patient: the exception's type only
          Log.e(
              TAG,
              "A followed patient's notification choice was rejected: ${e.javaClass.simpleName}",
          )
          rejectedWrites.report()
        }
    Unit
  }

  // The circles the caregiver joined: their choices live in each one's document, so they go when
  // the patient removes the caregiver
  private fun followed(caregiverUid: String) =
      db.collection(USERS_COLLECTION)
          .document(caregiverUid)
          .collection(CareCircleInviteRepositoryFirestore.PATIENTS_COLLECTION)

  private fun document(uid: String) =
      db.collection(USERS_COLLECTION).document(uid).collection(COLLECTION).document(DOCUMENT)

  private fun fieldOf(category: NotificationCategory) =
      when (category) {
        NotificationCategory.APPOINTMENTS -> FIELD_APPOINTMENTS
        NotificationCategory.EVENTS -> FIELD_EVENTS
        NotificationCategory.MEDICATIONS -> FIELD_MEDICATIONS
      }

  private fun followedFieldOf(category: NotificationCategory) =
      when (category) {
        NotificationCategory.APPOINTMENTS -> FIELD_FOLLOWED_APPOINTMENTS
        NotificationCategory.EVENTS -> FIELD_FOLLOWED_EVENTS
        NotificationCategory.MEDICATIONS -> FIELD_FOLLOWED_MEDICATIONS
      }

  /**
   * The choices in [doc], each in the [field] of its category; a missing or malformed field keeps
   * its default, so it stays on.
   */
  private fun preferencesIn(
      doc: DocumentSnapshot,
      field: (NotificationCategory) -> String = ::fieldOf,
  ): NotificationPreferences {
    val defaults = NotificationPreferences()
    fun choice(category: NotificationCategory, default: Boolean) =
        (doc.get(field(category)) as? Boolean) ?: default
    return NotificationPreferences(
        appointments = choice(NotificationCategory.APPOINTMENTS, defaults.appointments),
        events = choice(NotificationCategory.EVENTS, defaults.events),
        medications = choice(NotificationCategory.MEDICATIONS, defaults.medications),
    )
  }

  /** The patient's own choices in [doc]: the reminders, and the summary card. */
  private fun ownPreferencesIn(doc: DocumentSnapshot): NotificationPreferences =
      preferencesIn(doc)
          .copy(
              summaryCard =
                  (doc.get(FIELD_SUMMARY_CARD) as? Boolean) ?: NotificationPreferences().summaryCard
          )

  companion object {
    const val USERS_COLLECTION = "users"
    const val COLLECTION = "preferences"
    const val DOCUMENT = "notifications"
    const val FIELD_APPOINTMENTS = "appointments"
    const val FIELD_EVENTS = "events"
    const val FIELD_MEDICATIONS = "medications"
    const val FIELD_SUMMARY_CARD = "summaryCard"
    const val FIELD_UPDATED_AT = "updatedAt"
    // A caregiver's choices for one patient, in the document of the circle they joined
    const val FIELD_FOLLOWED_APPOINTMENTS = "remindAppointments"
    const val FIELD_FOLLOWED_EVENTS = "remindEvents"
    const val FIELD_FOLLOWED_MEDICATIONS = "remindMedications"
    private const val TAG = "NotificationPreferences"
  }
}
