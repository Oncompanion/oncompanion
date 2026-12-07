// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.medication

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests of [Prescription]. */
class PrescriptionTest {

  private val date = LocalDate.of(2026, 9, 29)

  private fun medication(id: String, prescriptionId: String = "presc-1") =
      Medication(
          id = id,
          prescriptionId = prescriptionId,
          name = "Ondansetron 8 mg",
          startDate = date,
      )

  private val valid =
      Prescription(id = "presc-1", prescribedOn = date, medications = listOf(medication("med-1")))

  @Test
  fun constantsHaveSpecifiedValues() {
    assertEquals(100, Prescription.MAX_PRESCRIBED_BY_LENGTH)
    assertEquals(20, Prescription.MAX_MEDICATIONS)
    assertEquals(50, Prescription.MAX_ADDED_BY_NAME_LENGTH)
    assertEquals(500, Prescription.MAX_NOTE_LENGTH)
  }

  @Test
  fun thePatientsOwn_isConfirmed_andACaregiversSaysWhoAddedIt() {
    val pending = PrescriptionConfirmation.PENDING
    val cases =
        listOf(
            // The patient's own: confirmed, never waiting nor rejected
            valid to true,
            valid.copy(confirmation = pending) to false,
            valid.copy(confirmation = PrescriptionConfirmation.REJECTED) to false,
            // A caregiver's, in each state, signed with a name of at most 50 characters
            valid.copy(addedBy = "sam", addedByName = "Sam", confirmation = pending) to true,
            valid.copy(addedBy = "sam", addedByName = "Sam") to true,
            valid.copy(
                addedBy = "sam",
                addedByName = "Sam",
                confirmation = PrescriptionConfirmation.REJECTED,
            ) to true,
            valid.copy(addedBy = "sam", addedByName = "a".repeat(50), confirmation = pending) to
                true,
            valid.copy(addedBy = "sam", addedByName = "a".repeat(51), confirmation = pending) to
                false,
            valid.copy(addedBy = "sam", addedByName = " ", confirmation = pending) to false,
            valid.copy(addedBy = "sam", addedByName = null, confirmation = pending) to false,
        )
    for ((prescription, expected) in cases) {
      assertEquals(prescription.toString(), expected, prescription.isValid())
    }
  }

  @Test
  fun editorRequiresBothIdentityAndABoundedNonBlankName() {
    val cases =
        listOf(
            valid to true,
            valid.copy(editedByName = "Sam") to false,
            valid.copy(editedBy = "sam") to false,
            valid.copy(editedBy = "", editedByName = "Sam") to false,
            valid.copy(editedBy = " ", editedByName = "Sam") to false,
            valid.copy(editedBy = "sam", editedByName = " ") to false,
            valid.copy(editedBy = "sam", editedByName = "a".repeat(50)) to true,
            valid.copy(editedBy = "sam", editedByName = "a".repeat(51)) to false,
        )
    for ((prescription, expected) in cases) {
      assertEquals(expected, prescription.isValid())
    }
  }

  @Test
  fun isConfirmed_onlyOnceThePatientConfirmed() {
    assertTrue(valid.isConfirmed)
    assertFalse(valid.copy(confirmation = PrescriptionConfirmation.PENDING).isConfirmed)
    assertFalse(valid.copy(confirmation = PrescriptionConfirmation.REJECTED).isConfirmed)
  }

  @Test
  fun reminders_onlyOnAPrescriptionThePatientConfirmed() {
    val reminded =
        valid.copy(
            addedBy = "caregiver",
            addedByName = "Sam",
            medications = listOf(medication("med-1").copy(reminderTimes = listOf(LocalTime.NOON))),
        )
    for ((confirmation, expected) in
        listOf(
            PrescriptionConfirmation.CONFIRMED to true,
            PrescriptionConfirmation.PENDING to false,
            PrescriptionConfirmation.REJECTED to false,
        )) {
      assertEquals("$confirmation", expected, reminded.copy(confirmation = confirmation).isValid())
    }
    // Waiting for the patient without reminders is fine
    assertTrue(
        reminded
            .copy(
                confirmation = PrescriptionConfirmation.PENDING,
                medications = listOf(medication("med-1")),
            )
            .isValid()
    )
  }

  @Test
  fun optionalFieldsDefaultToNull() {
    assertNull(valid.prescribedBy)
    assertNull(valid.createdAt)
    assertNull(valid.editedBy)
    assertNull(valid.editedByName)
    assertNull(valid.note)
  }

  @Test
  fun minimalPrescriptionIsValid() {
    assertTrue(valid.isValid())
  }

  @Test
  fun fullPrescriptionIsValid() {
    assertTrue(
        valid
            .copy(
                prescribedBy = "Dr. Martin · Oncology",
                medications = listOf(medication("med-1"), medication("med-2")),
                createdAt = Instant.now(),
            )
            .isValid()
    )
  }

  @Test
  fun blankIdIsInvalid() {
    assertFalse(valid.copy(id = "").isValid())
    assertFalse(valid.copy(id = "  ").isValid())
  }

  @Test
  fun prescribedByIsLimitedInLength() {
    val max = "a".repeat(Prescription.MAX_PRESCRIBED_BY_LENGTH)
    assertTrue(valid.copy(prescribedBy = max).isValid())
    assertFalse(valid.copy(prescribedBy = max + "a").isValid())
  }

  @Test
  fun noteIsOptionalAndLimitedInLength() {
    val max = "a".repeat(Prescription.MAX_NOTE_LENGTH)
    for ((note, expected) in listOf(null to true, "" to true, max to true, max + "a" to false)) {
      assertEquals(note, expected, valid.copy(note = note).isValid())
    }
  }

  @Test
  fun needsAtLeastOneMedication() {
    assertFalse(valid.copy(medications = emptyList()).isValid())
  }

  @Test
  fun numberOfMedicationsIsLimited() {
    val max = (1..Prescription.MAX_MEDICATIONS).map { medication("med-$it") }
    assertTrue(valid.copy(medications = max).isValid())
    assertFalse(valid.copy(medications = max + medication("one-too-many")).isValid())
  }

  @Test
  fun invalidMedicationMakesThePrescriptionInvalid() {
    val unnamed = medication("med-2").copy(name = "")
    assertFalse(valid.copy(medications = listOf(medication("med-1"), unnamed)).isValid())
  }

  @Test
  fun medicationsMustBelongToThePrescription() {
    val other = medication("med-2", prescriptionId = "presc-2")
    assertFalse(valid.copy(medications = listOf(medication("med-1"), other)).isValid())
  }

  @Test
  fun medicationIdsMustBeUnique() {
    assertFalse(
        valid.copy(medications = listOf(medication("med-1"), medication("med-1"))).isValid()
    )
  }

  /** What reminders may schedule: only the medications the patient confirmed. */
  @Test
  fun confirmedMedications_leaveOutWhatThePatientHasntConfirmed_sortedByStartThenName() {
    fun medication(id: String, prescriptionId: String, name: String, start: LocalDate) =
        Medication(id, prescriptionId, name, startDate = start)
    fun prescription(id: String, confirmation: PrescriptionConfirmation, vararg m: Medication) =
        Prescription(
            id,
            prescribedOn = LocalDate.of(2026, 10, 1),
            medications = m.toList(),
            addedBy = "sam".takeIf { confirmation != PrescriptionConfirmation.CONFIRMED },
            addedByName = "Sam",
            confirmation = confirmation,
        )
    val day = LocalDate.of(2026, 10, 2)
    val prescriptions =
        listOf(
            prescription(
                "own",
                PrescriptionConfirmation.CONFIRMED,
                medication("b", "own", "Ondansetron", day),
                medication("a", "own", "Dexamethasone", day.plusDays(1)),
            ),
            prescription(
                "pending",
                PrescriptionConfirmation.PENDING,
                medication("p", "pending", "Aspirin", day),
            ),
            prescription(
                "rejected",
                PrescriptionConfirmation.REJECTED,
                medication("r", "rejected", "Aspirin", day),
            ),
            prescription(
                "confirmed",
                PrescriptionConfirmation.CONFIRMED,
                medication("c", "confirmed", "Cisplatin", day),
            ),
        )

    assertEquals(listOf("c", "b", "a"), prescriptions.confirmedMedications().map { it.id })
  }
}
