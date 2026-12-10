// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.medication

import com.github.se.oncompanion.model.notification.CircleNotification
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/**
 * Reads and writes the prescriptions of a user and their medications. A prescription and its
 * medications are always written and deleted together.
 *
 * Every function takes the [uid] of the patient the data belongs to. Reads work offline from the
 * local cache, and writes return as soon as they are saved on the device (also offline); they reach
 * the server when there is a connection. If the server later rejects one, the change is undone on
 * the device and reported through [com.github.se.oncompanion.model.session.RejectedWrites], which
 * tells the user.
 */
interface MedicationRepository {

  /** Reads only device-cached medications, without waiting for the network. */
  suspend fun getCachedMedications(uid: String): List<Medication> = observeMedications(uid).first()

  /** A new unique ID for a [Prescription] or a [Medication]. Works offline. */
  fun newId(): String

  /**
   * Emits the prescriptions of [uid] now and every time they change, most recently prescribed
   * first. Each one has its medications in the order they were saved.
   */
  fun observePrescriptions(uid: String): Flow<List<Prescription>>

  /**
   * Emits the prescription [id] of [uid] with its medications (or `null` if it doesn't exist) now
   * and every time it changes. Offline, also `null` if this device has never loaded it.
   */
  fun observePrescription(uid: String, id: String): Flow<Prescription?>

  /**
   * Emits the medications of [uid]'s confirmed prescriptions ([confirmedMedications]) now and every
   * time they change, for features that don't need the prescriptions, such as reminders: one a
   * caregiver added never schedules anything before the patient confirms it.
   */
  fun observeMedications(uid: String): Flow<List<Medication>>

  /**
   * Saves a new prescription with its medications. [Prescription.createdAt] is ignored and set by
   * the server. A new prescription has no editor attribution.
   *
   * @throws IllegalArgumentException if the prescription is not [Prescription.isValid]
   */
  suspend fun addPrescription(uid: String, prescription: Prescription)

  /**
   * Replaces the content of an existing prescription: its medications become exactly
   * [Prescription.medications], so the ones left out are deleted. [Prescription.createdAt] never
   * changes; original author attribution also stays. Editor attribution describes the last
   * caregiver edit, or is cleared after a patient edit. Does nothing if the prescription doesn't
   * exist. Offline, a device that has never loaded the prescription can't tell: the update is kept
   * and sent when the connection comes back, and nothing is saved if the prescription doesn't
   * exist.
   *
   * @throws IllegalArgumentException if the prescription is not [Prescription.isValid]
   */
  suspend fun updatePrescription(uid: String, prescription: Prescription)

  /**
   * Saves [prescription], one a caregiver added that waited for [uid], as [uid] confirmed it: like
   * [updatePrescription], and records the server's time of the answer as [Prescription.answeredAt],
   * so the caregiver who added it learns it was accepted.
   *
   * @throws IllegalArgumentException if the prescription is not [Prescription.isValid] or not
   *   confirmed
   */
  suspend fun confirmPrescription(uid: String, prescription: Prescription)

  /**
   * Deletes the prescription [id] of [uid] and its medications. Does nothing if it doesn't exist. A
   * caregiver's deletion carries its [notice] to the patient, in the same write: the server then
   * refuses both or neither.
   *
   * @throws IllegalArgumentException if [notice] is not a valid deletion of this prescription
   */
  suspend fun deletePrescription(uid: String, id: String, notice: CircleNotification? = null)

  /**
   * Rejects [prescription], one a caregiver added that waits for [uid]: in one write, it leaves
   * [uid]'s prescriptions and is kept apart as [PrescriptionConfirmation.REJECTED], where only
   * [uid] and the caregiver who added it can read it, with the server's time of the answer as
   * [Prescription.answeredAt].
   */
  suspend fun rejectPrescription(uid: String, prescription: Prescription)

  /**
   * Emits the prescriptions [addedBy] added that [uid] rejected, now and every time they change, so
   * the caregiver can see it was rejected.
   */
  fun observeRejectedPrescriptions(uid: String, addedBy: String): Flow<List<Prescription>>

  /**
   * Emits the prescriptions of [uid] followed by the ones [uid] rejected, now and every time either
   * changes, always in step: a prescription being rejected moves from one to the other in a single
   * write, and is never emitted as in neither. Only [uid] may read them.
   */
  fun observePrescriptionsWithRejected(uid: String): Flow<List<Prescription>>

  /**
   * Deletes the rejected prescription [id] of [uid], once the caregiver who added it saw it. Does
   * nothing if it doesn't exist.
   */
  suspend fun deleteRejectedPrescription(uid: String, id: String)
}
