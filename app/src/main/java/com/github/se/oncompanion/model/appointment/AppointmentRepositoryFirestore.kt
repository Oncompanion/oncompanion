// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.appointment

import android.util.Log
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.notification.NotificationRepositoryFirestore.Companion.addNotification
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.model.session.RejectedWritesProvider
import com.github.se.oncompanion.model.session.SessionAccess
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import java.time.Instant
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.tasks.await

/**
 * Appointment storage at `/users/{uid}/appointments/{id}`, using Firestore's offline cache. Writes
 * return once saved on the device, without awaiting server acknowledgement. A later server
 * rejection makes Firestore roll back the local write, and is reported to [rejectedWrites] so the
 * user is told; returned IDs do not confirm server acceptance.
 */
class AppointmentRepositoryFirestore(
    private val dbProvider: () -> FirebaseFirestore = SessionAccess::firestore,
    private val rejectedWrites: RejectedWrites = RejectedWritesProvider.rejectedWrites,
) : AppointmentRepository {
  /** Uses the supplied Firestore instance, allowing tests to connect to the emulator. */
  constructor(
      db: FirebaseFirestore,
      rejectedWrites: RejectedWrites = RejectedWritesProvider.rejectedWrites,
  ) : this({ db }, rejectedWrites)

  // Default ViewModel construction must also work before Firebase is initialized in unit tests.
  private val db: FirebaseFirestore
    get() = dbProvider()

  override suspend fun getCachedAppointments(uid: String): List<Appointment> =
      SessionAccess.operation {
        requirePathSegment(uid)
        collection(uid).get(Source.CACHE).await().documents.mapNotNull(::fromDocument)
      }

  override fun observeAppointments(uid: String): Flow<List<Appointment>> {
    requirePathSegment(uid)
    return SessionAccess.snapshots {
      val registration =
          collection(uid)
              .orderBy(FIELD_SCHEDULED_AT, Query.Direction.ASCENDING)
              .addSnapshotListener { snapshot, error ->
                if (error != null) {
                  close(error)
                } else {
                  val appointments = snapshot?.documents?.mapNotNull(::fromDocument).orEmpty()
                  trySend(appointments)
                }
              }
      awaitClose { registration.remove() }
    }
  }

  override fun observeAppointment(uid: String, id: String): Flow<Appointment?> {
    requirePathSegment(uid)
    requirePathSegment(id)
    return SessionAccess.snapshots {
      val registration =
          collection(uid).document(id).addSnapshotListener { snapshot, error ->
            if (error != null) {
              close(error)
            } else {
              trySend(snapshot?.let(::fromDocument))
            }
          }
      awaitClose { registration.remove() }
    }
  }

  override suspend fun addAppointment(uid: String, appointment: Appointment): String =
      SessionAccess.operation {
        requirePathSegment(uid)
        require(appointment.isValid()) { "Invalid appointment" }
        // Generate a fresh ID locally, ignoring any identity or creation time supplied by the
        // caller.
        val document = collection(uid).document()
        document
            .set(
                fieldsOf(appointment) +
                    attributionOf(appointment) +
                    (FIELD_CREATED_AT to FieldValue.serverTimestamp())
            )
            .addOnFailureListener { error ->
              Log.e(
                  TAG,
                  "Appointment write ${document.id} was rejected; the local write was rolled back",
                  error,
              )
              rejectedWrites.report()
            }
        return@operation document.id
      }

  override suspend fun updateAppointment(uid: String, appointment: Appointment): Unit =
      SessionAccess.operation {
        requirePathSegment(uid)
        requirePathSegment(appointment.id)
        require(appointment.isValid()) { "Invalid appointment" }
        // Update only editable fields so missing documents and creation metadata stay protected.
        collection(uid)
            .document(appointment.id)
            .update(fieldsOf(appointment) + editorOf(appointment))
            .addOnFailureListener { error ->
              Log.e(
                  TAG,
                  "Appointment update ${appointment.id} was rejected; local changes rolled back",
                  error,
              )
              rejectedWrites.report()
            }
      }

  override suspend fun deleteAppointment(
      uid: String,
      id: String,
      notice: CircleNotification?,
  ): Unit = SessionAccess.operation {
    requirePathSegment(uid)
    requirePathSegment(id)
    require(
        notice == null ||
            (notice.isValid() &&
                notice.kind == NotificationKind.APPOINTMENT_DELETED &&
                notice.itemId == id)
    ) {
      "Invalid deletion notice"
    }
    val deletion = db.batch().delete(collection(uid).document(id))
    notice?.let { deletion.addNotification(db, uid, it, Instant.now()) }
    deletion.commit().addOnFailureListener { error ->
      Log.e(TAG, "Appointment deletion $id was rejected; the local removal was rolled back", error)
      rejectedWrites.report()
    }
  }

  /** Editable appointment fields, shared by creation and updates to keep storage consistent. */
  private fun fieldsOf(appointment: Appointment): Map<String, Any?> =
      mapOf(
          FIELD_TITLE to appointment.title,
          FIELD_SCHEDULED_AT to Timestamp(appointment.scheduledAt),
          FIELD_TYPE to appointment.type.name,
          FIELD_LOCATION to appointment.location,
          FIELD_NOTES to appointment.notes,
          FIELD_REMINDER to appointment.reminder.name,
      )

  /**
   * Who added [appointment], only for a caregiver's: the rules refuse these fields on the patient's
   * own appointments, and an update never changes them.
   */
  private fun attributionOf(appointment: Appointment): Map<String, Any?> =
      if (appointment.addedBy == null) emptyMap()
      else
          mapOf(
              FIELD_ADDED_BY to appointment.addedBy,
              FIELD_ADDED_BY_NAME to appointment.addedByName,
          )

  /**
   * Who edited [appointment]: the caregiver who signed it, and when, or nobody when the patient
   * did, which removes an earlier caregiver's name since the patient's edit is now the last one.
   */
  private fun editorOf(appointment: Appointment): Map<String, Any?> =
      mapOf(
          FIELD_EDITED_BY to (appointment.editedBy ?: FieldValue.delete()),
          FIELD_EDITED_BY_NAME to
              (appointment.editedByName.takeIf { appointment.editedBy != null }
                  ?: FieldValue.delete()),
      ) +
          // When a caregiver edited it, by the server's clock: a newer edit notifies the patient
          // again. The patient's edit leaves the time of the last one
          if (appointment.editedBy == null) emptyMap()
          else mapOf(FIELD_EDITED_AT to FieldValue.serverTimestamp())

  private fun collection(uid: String) =
      db.collection(USERS_COLLECTION).document(uid).collection(COLLECTION)

  private fun requirePathSegment(value: String) {
    require(value.isNotBlank() && '/' !in value) { "Invalid document path segment" }
  }

  // Unknown future choices must not hide an otherwise valid appointment or enable a reminder.
  private fun reminderFrom(document: DocumentSnapshot): AppointmentReminder {
    if (!document.contains(FIELD_REMINDER)) return AppointmentReminder.ONE_HOUR
    val stored = document.get(FIELD_REMINDER)
    return AppointmentReminder.entries.firstOrNull { it.name == stored } ?: AppointmentReminder.NONE
  }

  private fun fromDocument(document: DocumentSnapshot): Appointment? {
    if (!document.exists()) return null
    return try {
      val createdAt = document.getTimestamp(FIELD_CREATED_AT)?.toInstant()
      // Only an unresolved local server timestamp may be null in a stored appointment.
      require(document.contains(FIELD_CREATED_AT))
      require(createdAt != null || document.metadata.hasPendingWrites())
      Appointment(
              id = document.id,
              title = requireNotNull(document.getString(FIELD_TITLE)),
              scheduledAt = requireNotNull(document.getTimestamp(FIELD_SCHEDULED_AT)).toInstant(),
              type = AppointmentType.valueOf(requireNotNull(document.getString(FIELD_TYPE))),
              location = document.getString(FIELD_LOCATION),
              notes = document.getString(FIELD_NOTES),
              createdAt = createdAt,
              addedBy = document.getString(FIELD_ADDED_BY),
              addedByName = document.getString(FIELD_ADDED_BY_NAME),
              editedBy = document.getString(FIELD_EDITED_BY),
              editedByName = document.getString(FIELD_EDITED_BY_NAME),
              reminder = reminderFrom(document),
          )
          .also { require(it.isValid()) }
    } catch (_: RuntimeException) {
      // Keep malformed records out of the agenda without logging their personal field values.
      Log.e(TAG, "Malformed appointment document ${document.id}")
      null
    }
  }

  companion object {
    /** Parent collection for all patient-owned data. */
    const val USERS_COLLECTION = "users"
    /** Appointment collection below each patient. */
    const val COLLECTION = "appointments"
    /** Patient-entered appointment title. */
    const val FIELD_TITLE = "title"
    /** Actual appointment instant, stored as a timestamp. */
    const val FIELD_SCHEDULED_AT = "scheduledAt"
    /** Recorded category, stored as the enum name. */
    const val FIELD_TYPE = "type"
    /** Optional location text. */
    const val FIELD_LOCATION = "location"
    /** Optional patient notes. */
    const val FIELD_NOTES = "notes"
    /** Server-assigned creation timestamp. */
    const val FIELD_CREATED_AT = "createdAt"
    /** The uid of the caregiver who added it; absent when the patient did. */
    const val FIELD_ADDED_BY = "addedBy"
    /** That caregiver's first name, as shown in "Added by". */
    const val FIELD_ADDED_BY_NAME = "addedByName"
    /** The uid of the caregiver who last edited it; absent when the patient did. */
    const val FIELD_EDITED_BY = "editedBy"
    /** That caregiver's first name, as shown in "Edited by". */
    const val FIELD_EDITED_BY_NAME = "editedByName"
    /** When a caregiver last edited it, by the server's clock; kept when the patient edits it. */
    const val FIELD_EDITED_AT = "editedAt"
    /** Single reminder choice; missing on appointments saved before reminder configuration. */
    const val FIELD_REMINDER = "reminder"
    private const val TAG = "AppointmentRepository"
  }
}
