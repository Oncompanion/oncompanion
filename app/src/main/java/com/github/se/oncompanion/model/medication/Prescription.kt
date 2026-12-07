// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.medication

import java.time.Instant
import java.time.LocalDate

/**
 * A prescription and the medications it lists, stored as one document at
 * `/users/{uid}/prescriptions/{id}`.
 *
 * @property id the document ID
 * @property prescribedBy optional free text
 * @property prescribedOn the date written on the prescription
 * @property medications at least one, see [isValid]
 * @property createdAt set by the server when the prescription is saved; `null` before that
 * @property addedBy the uid of the caregiver who added it for the patient, or `null` when the
 *   patient did
 * @property addedByName that caregiver's first name, shown as "Added by Sam"
 * @property editedBy the caregiver who last edited it, null when the patient edited it last
 * @property editedByName that caregiver's first name, shown as "Edited by Sam"
 * @property confirmation whether the patient confirmed it; only a caregiver's can wait for it
 * @property answeredAt when the patient confirmed or rejected a caregiver's prescription, by the
 *   server's clock; `null` before they answer, before the server has it, and for prescriptions
 *   answered before this was recorded
 * @property note the patient's own free text about it, like "take with food"; `null` when there is
 *   none. The app never reads it, sorts by it or reminds from it, and never logs it, as it can hold
 *   health details
 */
data class Prescription(
    val id: String,
    val prescribedBy: String? = null,
    val prescribedOn: LocalDate,
    val medications: List<Medication>,
    val createdAt: Instant? = null,
    val addedBy: String? = null,
    val addedByName: String? = null,
    val confirmation: PrescriptionConfirmation = PrescriptionConfirmation.CONFIRMED,
    val editedBy: String? = null,
    val editedByName: String? = null,
    val answeredAt: Instant? = null,
    val note: String? = null,
) {
  /** Whether the patient confirmed it: theirs always are, a caregiver's once they confirm it. */
  val isConfirmed: Boolean
    get() = confirmation == PrescriptionConfirmation.CONFIRMED

  /** Whether the patient rejected it: it then shows nowhere, see [visible]. */
  val isRejected: Boolean
    get() = confirmation == PrescriptionConfirmation.REJECTED

  /** Whether the prescription satisfies the same constraints as the Firestore security rules. */
  fun isValid(): Boolean =
      id.isNotBlank() &&
          (prescribedBy == null || prescribedBy.length <= MAX_PRESCRIBED_BY_LENGTH) &&
          (note == null || note.length <= MAX_NOTE_LENGTH) &&
          medications.size in 1..MAX_MEDICATIONS &&
          medications.all { it.isValid() && it.prescriptionId == id } &&
          medications.distinctBy { it.id }.size == medications.size &&
          // A caregiver's prescription says who added it; the patient's is confirmed
          (if (addedBy == null) isConfirmed
          else !addedByName.isNullOrBlank() && addedByName.length <= MAX_ADDED_BY_NAME_LENGTH) &&
          // Reminders only once the patient confirmed it
          (isConfirmed || medications.all { it.reminderTimes.isEmpty() }) &&
          // An edit is signed with both parts, or neither when the patient edited last.
          (if (editedBy == null) editedByName == null
          else
              editedBy.isNotBlank() &&
                  !editedByName.isNullOrBlank() &&
                  editedByName.length <= MAX_ADDED_BY_NAME_LENGTH)

  companion object {
    /** Keep in sync with `firestore.rules`. */
    const val MAX_PRESCRIBED_BY_LENGTH = 100
    const val MAX_MEDICATIONS = 20
    /** Keep in sync with `firestore.rules` (isValidAttribution). */
    const val MAX_ADDED_BY_NAME_LENGTH = 50
    /** Keep in sync with `firestore.rules`. */
    const val MAX_NOTE_LENGTH = 500
  }
}

/**
 * Where a prescription stands with the patient. A caregiver's prescription waits for the patient,
 * who confirms it after checking each field, or rejects it. Prescriptions saved before this
 * existed, and the patient's own, are confirmed.
 */
enum class PrescriptionConfirmation {
  /** The patient's own, or one they confirmed: it counts like any other. */
  CONFIRMED,
  /** Added by a caregiver, not checked by the patient yet. */
  PENDING,
  /** The patient rejected it. */
  REJECTED,
}

/**
 * The prescriptions that show anywhere: all but those the patient rejected. Every screen, Planning
 * and the duplicate check read them through it, so they always agree.
 */
fun List<Prescription>.visible(): List<Prescription> = filterNot { it.isRejected }

/**
 * The medications of the prescriptions the patient confirmed, earliest start date first, then by
 * name: what may be scheduled or reminded. A prescription a caregiver added counts only once the
 * patient confirmed it.
 */
fun List<Prescription>.confirmedMedications(): List<Medication> {
  val confirmed = filter { it.isConfirmed }
  return confirmed.flatMap { it.medications }.sortedWith(compareBy({ it.startDate }, { it.name }))
}
