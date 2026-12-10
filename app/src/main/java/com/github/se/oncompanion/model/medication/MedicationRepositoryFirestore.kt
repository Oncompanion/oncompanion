// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.medication

import android.util.Log
import com.github.se.oncompanion.model.common.toCalendarDay
import com.github.se.oncompanion.model.common.toCalendarDayTimestamp
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.notification.NotificationRepositoryFirestore.Companion.addNotification
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.model.session.RejectedWritesProvider
import com.github.se.oncompanion.model.session.SessionAccess
import com.google.android.gms.tasks.Task
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import java.time.Instant
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

/**
 * [MedicationRepository] backed by Cloud Firestore: a prescription is one document at
 * `/users/{uid}/prescriptions/{id}` that holds the list of its medications.
 *
 * Saving, replacing or deleting a prescription is therefore a single write: its medications can't
 * be half saved, and when two devices replace them, the last save to reach the server replaces the
 * whole list. Writes return as soon as they are applied to the local cache, without waiting for the
 * server, so they never block the UI (offline, Firestore syncs them when the connection comes
 * back). Whether a prescription was deleted, which an update needs to know first, is also taken
 * from the local cache. If the server later rejects a write (security rules, revoked access, or an
 * update of a prescription that doesn't exist), Firestore undoes it on the device and it is
 * reported to [rejectedWrites], so the user is told; [Prescription.isValid] mirrors the rules so
 * the first shouldn't happen.
 *
 * The reminder times the patient chose are kept beside the list, in one map from a medication's ID
 * to its times, so the rules can stop a caregiver from changing them: a caregiver's edit leaves the
 * map as it is. So a medication a caregiver removes keeps its entry until the patient's next save
 * rewrites the map: read the times from the medications returned, never from the map directly.
 */
class MedicationRepositoryFirestore(
    private val dbProvider: () -> FirebaseFirestore = SessionAccess::firestore,
    private val rejectedWrites: RejectedWrites = RejectedWritesProvider.rejectedWrites,
) : MedicationRepository {

  /** Uses the given [FirebaseFirestore] instance, e.g. one connected to the emulator. */
  constructor(
      db: FirebaseFirestore,
      rejectedWrites: RejectedWrites = RejectedWritesProvider.rejectedWrites,
  ) : this({ db }, rejectedWrites)

  // Firestore is only accessed when first used, so screens can create this repository (e.g. as a
  // ViewModel default) where Firebase isn't initialized, like unit tests
  private val db: FirebaseFirestore
    get() = dbProvider()

  override fun newId(): String = SessionAccess.immediate { db.collection(USERS).document().id }

  override fun observePrescriptions(uid: String): Flow<List<Prescription>> =
      snapshots(uid).map { documents ->
        documents.mapNotNull(::toPrescription).sortedWith(NEWEST_FIRST)
      }

  override fun observePrescription(uid: String, id: String): Flow<Prescription?> =
      SessionAccess.snapshots {
        val registration =
            prescriptions(uid).document(id).addSnapshotListener { snapshot, error ->
              if (error != null) {
                close(error)
              } else {
                trySend(snapshot?.let(::toPrescription))
              }
            }
        awaitClose { registration.remove() }
      }

  override suspend fun getCachedMedications(uid: String): List<Medication> =
      SessionAccess.operation {
        prescriptions(uid)
            .get(Source.CACHE)
            .await()
            .documents
            .mapNotNull(::toPrescription)
            .confirmedMedications()
      }

  override fun observeMedications(uid: String): Flow<List<Medication>> =
      snapshots(uid).map { documents ->
        documents.mapNotNull(::toPrescription).confirmedMedications()
      }

  override suspend fun addPrescription(uid: String, prescription: Prescription): Unit =
      SessionAccess.operation {
        require(prescription.isValid()) { "Invalid prescription" }
        require(prescription.editedBy == null && prescription.editedByName == null) {
          "A new prescription cannot have an editor"
        }
        prescriptions(uid)
            .document(prescription.id)
            .set(
                prescriptionFields(prescription) +
                    attributionFields(prescription) +
                    reminderFields(prescription).filterValues { it != null } +
                    (FIELD_CREATED_AT to FieldValue.serverTimestamp())
            )
            .reportServerRejection(prescription.id)
      }

  override suspend fun updatePrescription(uid: String, prescription: Prescription): Unit =
      update(uid, prescription, answered = false)

  override suspend fun confirmPrescription(uid: String, prescription: Prescription) {
    require(prescription.isConfirmed) { "A confirmation must confirm the prescription" }
    update(uid, prescription, answered = true)
  }

  /** Saves [prescription] over the stored one; [answered] also records when the patient did. */
  private suspend fun update(uid: String, prescription: Prescription, answered: Boolean): Unit =
      SessionAccess.operation {
        require(prescription.isValid()) { "Invalid prescription" }
        if (isKnownAsDeleted(uid, prescription.id)) return@operation
        // update() and not set(): createdAt stays as it is, and the server rejects the write if the
        // prescription doesn't exist. The list of medications is replaced as a whole.
        prescriptions(uid)
            .document(prescription.id)
            .update(
                // A caregiver must not overwrite a patient decision made since the cached read,
                // nor the patient's reminders
                (if (prescription.editedBy == null)
                    prescriptionFields(prescription) +
                        reminderFields(prescription).mapValues { it.value ?: FieldValue.delete() }
                else prescriptionFields(prescription) - FIELD_CONFIRMATION) +
                    editorFields(prescription) +
                    // When a caregiver edited it, by the server's clock: a newer edit notifies the
                    // patient again. The patient's edit leaves the time of the last one
                    (if (prescription.editedBy == null) emptyMap()
                    else mapOf(FIELD_EDITED_AT to FieldValue.serverTimestamp())) +
                    (if (answered) mapOf(FIELD_ANSWERED_AT to FieldValue.serverTimestamp())
                    else emptyMap())
            )
            .reportServerRejection(prescription.id)
      }

  override suspend fun deletePrescription(
      uid: String,
      id: String,
      notice: CircleNotification?,
  ): Unit = SessionAccess.operation {
    require(
        notice == null ||
            (notice.isValid() &&
                notice.kind == NotificationKind.PRESCRIPTION_DELETED &&
                notice.itemId == id)
    ) {
      "Invalid deletion notice"
    }
    val deletion = db.batch().delete(prescriptions(uid).document(id))
    notice?.let { deletion.addNotification(db, uid, it, Instant.now()) }
    deletion.commit().reportServerRejection(id)
  }

  override suspend fun rejectPrescription(uid: String, prescription: Prescription): Unit =
      SessionAccess.operation {
        val rejected = prescription.copy(confirmation = PrescriptionConfirmation.REJECTED)
        require(rejected.isValid() && rejected.addedBy != null) { "Invalid rejected prescription" }
        // One write: the rules check it leaves the prescriptions as it arrives apart
        db.batch()
            .delete(prescriptions(uid).document(prescription.id))
            .set(
                rejectedPrescriptions(uid).document(prescription.id),
                prescriptionFields(rejected) +
                    attributionFields(rejected) +
                    (if (rejected.editedBy == null) emptyMap() else editorFields(rejected)) +
                    (FIELD_CREATED_AT to FieldValue.serverTimestamp()) +
                    (FIELD_ANSWERED_AT to FieldValue.serverTimestamp()),
            )
            .commit()
            .reportServerRejection(prescription.id)
      }

  override fun observeRejectedPrescriptions(
      uid: String,
      addedBy: String,
  ): Flow<List<Prescription>> = SessionAccess.snapshots {
    // Only the caregiver's own: the rules let them read no other
    val registration =
        rejectedPrescriptions(uid).whereEqualTo(FIELD_ADDED_BY, addedBy).addSnapshotListener {
            snapshot,
            error ->
          if (error != null) {
            close(error)
          } else if (snapshot != null) {
            trySend(snapshot.documents.mapNotNull(::toPrescription))
          }
        }
    awaitClose { registration.remove() }
  }

  override fun observePrescriptionsWithRejected(uid: String): Flow<List<Prescription>> =
      SessionAccess.snapshots {
            // Each list as last received; sent only once Firestore says every listener has
            // caught up, so a rejection (one write to two collections) never shows as in neither
            var kept: List<Prescription>? = null
            var rejected: List<Prescription>? = null
            val keptListener =
                prescriptions(uid).addSnapshotListener { snapshot, error ->
                  if (error != null) close(error)
                  else if (snapshot != null) {
                    kept = snapshot.documents.mapNotNull(::toPrescription).sortedWith(NEWEST_FIRST)
                  }
                }
            val rejectedListener =
                rejectedPrescriptions(uid).addSnapshotListener { snapshot, error ->
                  if (error != null) close(error)
                  else if (snapshot != null) {
                    rejected = snapshot.documents.mapNotNull(::toPrescription)
                  }
                }
            val inSync = db.addSnapshotsInSyncListener {
              val both = kept?.let { k -> rejected?.let { r -> k + r } }
              if (both != null) trySend(both)
            }
            awaitClose {
              keptListener.remove()
              rejectedListener.remove()
              inSync.remove()
            }
          }
          // In sync also follows other screens' listeners: only send what changed
          .distinctUntilChanged()

  override suspend fun deleteRejectedPrescription(uid: String, id: String): Unit =
      SessionAccess.operation {
        rejectedPrescriptions(uid).document(id).delete().reportServerRejection(id)
      }

  private fun prescriptions(uid: String) =
      db.collection(USERS).document(uid).collection(PRESCRIPTIONS)

  private fun rejectedPrescriptions(uid: String) =
      db.collection(USERS).document(uid).collection(REJECTED_PRESCRIPTIONS)

  /**
   * Whether this device knows that prescription [id] doesn't exist (e.g. it was deleted). Only
   * looks at the local cache, so it never waits for the network. `false` if the device has never
   * loaded the prescription: it may exist on the server, which then decides.
   */
  private suspend fun isKnownAsDeleted(uid: String, id: String): Boolean =
      try {
        !prescriptions(uid).document(id).get(Source.CACHE).await().exists()
      } catch (e: FirebaseFirestoreException) {
        if (e.code != FirebaseFirestoreException.Code.UNAVAILABLE) throw e
        // Not in the cache: Firestore can't tell whether it exists
        false
      }

  /** Emits the documents of the collection now and every time they change. */
  private fun snapshots(uid: String): Flow<List<DocumentSnapshot>> = SessionAccess.snapshots {
    val registration =
        prescriptions(uid).addSnapshotListener { snapshot, error ->
          if (error != null) {
            close(error)
          } else if (snapshot != null) {
            trySend(snapshot.documents)
          }
        }
    awaitClose { registration.remove() }
  }

  /** Logs a later rejection of this write by the server and reports it, so the user is told. */
  private fun Task<Void>.reportServerRejection(prescriptionId: String) {
    addOnFailureListener { e ->
      Log.e(TAG, "The server rejected prescription $prescriptionId; the change was rolled back", e)
      rejectedWrites.report()
    }
  }

  /**
   * The fields of the prescription document, except `createdAt` and who added it, which never
   * change once it is created.
   */
  private fun prescriptionFields(prescription: Prescription): Map<String, Any?> =
      mapOf(
          FIELD_PRESCRIBED_BY to prescription.prescribedBy,
          FIELD_PRESCRIBED_ON to prescription.prescribedOn.toCalendarDayTimestamp(),
          FIELD_MEDICATIONS to prescription.medications.map(::medicationFields),
          FIELD_CONFIRMATION to prescription.confirmation.name,
          FIELD_NOTE to prescription.note,
      )

  /** Who added [prescription]: nothing for the patient's own, as the rules require. */
  private fun attributionFields(prescription: Prescription): Map<String, Any?> =
      if (prescription.addedBy == null) emptyMap()
      else
          mapOf(
              FIELD_ADDED_BY to prescription.addedBy,
              FIELD_ADDED_BY_NAME to prescription.addedByName,
          )

  /** The caregiver who edited last, or removal of their signature after a patient edit. */
  private fun editorFields(prescription: Prescription): Map<String, Any?> =
      mapOf(
          FIELD_EDITED_BY to (prescription.editedBy ?: FieldValue.delete()),
          FIELD_EDITED_BY_NAME to (prescription.editedByName ?: FieldValue.delete()),
      )

  /**
   * The reminder times of the medications of [prescription] that have some, as "HH:mm" by
   * medication ID; `null` when none has, so the field is left out (or removed by an update).
   */
  private fun reminderFields(prescription: Prescription): Map<String, Any?> {
    val reminders =
        prescription.medications
            .filter { it.reminderTimes.isNotEmpty() }
            .associate { medication -> medication.id to medication.reminderTimes.map(TIME::format) }
    return mapOf(FIELD_REMINDERS to reminders.ifEmpty { null })
  }

  /** One entry of the list of medications; its prescription is the document it is stored in. */
  private fun medicationFields(medication: Medication): Map<String, Any?> =
      mapOf(
          FIELD_ID to medication.id,
          FIELD_NAME to medication.name,
          FIELD_DOSAGE to medication.dosage,
          FIELD_FREQUENCY to medication.frequency,
          FIELD_START_DATE to medication.startDate.toCalendarDayTimestamp(),
          FIELD_DURATION_DAYS to medication.durationDays,
      )

  /**
   * Builds a prescription from its document. The security rules don't check the fields of each
   * medication, so they are checked here: a medication that can't be read or is not
   * [Medication.isValid] is left out, and so is one that repeats the ID of an earlier one. `null`
   * if the document doesn't exist, can't be read, or none of its medications is kept.
   */
  private fun toPrescription(doc: DocumentSnapshot): Prescription? {
    if (!doc.exists()) return null
    return try {
      val reminders = doc.get(FIELD_REMINDERS) as? Map<*, *> ?: emptyMap<Any, Any>()
      Prescription(
              id = doc.id,
              prescribedBy = doc.getString(FIELD_PRESCRIBED_BY),
              prescribedOn = requireNotNull(doc.getTimestamp(FIELD_PRESCRIBED_ON)).toCalendarDay(),
              medications =
                  (doc.get(FIELD_MEDICATIONS) as List<*>)
                      .mapNotNull { toMedication(doc.id, it) }
                      .map { it.withReminders(doc.id, reminders[it.id]) }
                      .distinctBy { it.id },
              // Pending server timestamps read as null until the write reaches the server
              createdAt = doc.getTimestamp(FIELD_CREATED_AT)?.let(Timestamp::toInstant),
              addedBy = doc.getString(FIELD_ADDED_BY),
              addedByName = doc.getString(FIELD_ADDED_BY_NAME),
              editedBy = doc.getString(FIELD_EDITED_BY),
              editedByName = doc.getString(FIELD_EDITED_BY_NAME),
              answeredAt = doc.getTimestamp(FIELD_ANSWERED_AT)?.let(Timestamp::toInstant),
              // Saved before prescriptions had a note: none
              note = doc.getString(FIELD_NOTE),
              // Saved before prescriptions recorded who added them: the patient's own, so confirmed
              confirmation =
                  doc.getString(FIELD_CONFIRMATION)?.let(PrescriptionConfirmation::valueOf)
                      ?: PrescriptionConfirmation.CONFIRMED,
          )
          .takeIf { it.medications.isNotEmpty() }
    } catch (e: Exception) {
      Log.e(TAG, "Malformed prescription document ${doc.id}", e)
      null
    }
  }

  /**
   * Builds a medication from one entry of the list of medications of [prescriptionId], or `null` if
   * the entry can't be read or its values are not [Medication.isValid].
   */
  private fun toMedication(prescriptionId: String, entry: Any?): Medication? =
      try {
        val fields = entry as Map<*, *>
        Medication(
                id = fields[FIELD_ID] as String,
                prescriptionId = prescriptionId,
                name = fields[FIELD_NAME] as String,
                dosage = fields[FIELD_DOSAGE] as String?,
                frequency = fields[FIELD_FREQUENCY] as String?,
                startDate = (fields[FIELD_START_DATE] as Timestamp).toCalendarDay(),
                // Only a whole number that fits in an Int: converting a decimal or a bigger number
                // would turn it into a duration that looks valid
                durationDays = (fields[FIELD_DURATION_DAYS] as Long?)?.let(Math::toIntExact),
            )
            .also { require(it.isValid()) { "Invalid values" } }
      } catch (e: Exception) {
        Log.e(TAG, "Malformed medication in prescription document $prescriptionId", e)
        null
      }

  /**
   * This medication with the reminder times [stored] for it in prescription [prescriptionId].
   * Reminders are optional: times that can't be read or are not valid are left out, with the
   * medication kept.
   */
  private fun Medication.withReminders(prescriptionId: String, stored: Any?): Medication {
    if (stored == null) return this
    return try {
      copy(reminderTimes = (stored as List<*>).map { LocalTime.parse(it as String, TIME) }).also {
        require(it.isValid()) { "Invalid reminder times" }
      }
    } catch (e: Exception) {
      Log.e(TAG, "Malformed reminder times in prescription document $prescriptionId", e)
      this
    }
  }

  companion object {
    const val USERS = "users"
    const val PRESCRIPTIONS = "prescriptions"
    const val REJECTED_PRESCRIPTIONS = "rejectedPrescriptions"

    // Prescription fields
    const val FIELD_PRESCRIBED_BY = "prescribedBy"
    const val FIELD_PRESCRIBED_ON = "prescribedOn"
    const val FIELD_CREATED_AT = "createdAt"
    const val FIELD_ADDED_BY = "addedBy"
    const val FIELD_ADDED_BY_NAME = "addedByName"
    const val FIELD_CONFIRMATION = "confirmation"
    const val FIELD_EDITED_BY = "editedBy"
    const val FIELD_EDITED_BY_NAME = "editedByName"
    const val FIELD_EDITED_AT = "editedAt"
    /** When the patient confirmed or rejected a caregiver's prescription, by the server's clock. */
    const val FIELD_ANSWERED_AT = "answeredAt"
    /** The patient's own free text about the prescription, optional. */
    const val FIELD_NOTE = "note"
    /** The medications of the prescription, in the order they were saved. */
    const val FIELD_MEDICATIONS = "medications"
    /** The reminder times the patient chose, as a list of "HH:mm" by medication ID. */
    const val FIELD_REMINDERS = "reminders"

    // Fields of each medication of the list
    const val FIELD_ID = "id"
    const val FIELD_NAME = "name"
    const val FIELD_DOSAGE = "dosage"
    const val FIELD_FREQUENCY = "frequency"
    const val FIELD_START_DATE = "startDate"
    const val FIELD_DURATION_DAYS = "durationDays"

    private const val TAG = "MedicationRepository"

    /** Most recently prescribed first; one not confirmed by the server yet counts as the newest. */
    private val NEWEST_FIRST =
        compareByDescending<Prescription> { it.prescribedOn }
            .thenByDescending { it.createdAt ?: Instant.MAX }

    /** How a reminder time is stored: always two digits, so "09:00" and not "9:00". */
    private val TIME = DateTimeFormatter.ofPattern("HH:mm")
  }
}
