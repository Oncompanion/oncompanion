// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.medication

import com.github.se.oncompanion.model.common.toCalendarDay
import com.github.se.oncompanion.model.medication.FakeMedicationRepository
import com.github.se.oncompanion.model.medication.MedicationRepository
import com.github.se.oncompanion.model.medication.MedicationRepositoryProvider
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.medication.PrescriptionConfirmation
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.FakeNotificationRepository
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.notification.NotificationRepository
import com.github.se.oncompanion.model.notification.NotificationRepositoryProvider
import java.io.IOException
import java.time.LocalDate
import java.time.LocalTime
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tests of [ManageMedicationSchedule]. */
class ManageMedicationScheduleTest {

  private val uid = "patient-1"
  private val date = LocalDate.of(2026, 9, 29)
  private val draft =
      PrescriptionDraft(
          prescribedBy = " Dr. Martin ",
          prescribedOn = date,
          medications =
              listOf(
                  MedicationDraft(
                      name = "Ondansetron 8 mg",
                      dosage = "1 tablet",
                      frequency = "Twice a day",
                      startDate = date,
                      durationDays = 5,
                  ),
                  MedicationDraft(name = "Dexamethasone 4 mg", startDate = date.plusDays(1)),
              ),
      )

  private val repository = FakeMedicationRepository()
  private val notifications = FakeNotificationRepository()
  private val manageMedicationSchedule = ManageMedicationSchedule(repository, notifications)

  @Test
  fun savesTheDraftAsAPrescriptionOfTheUser() = runTest {
    manageMedicationSchedule.add(uid, draft)

    val saved = repository.prescriptionsOf(uid).single()
    assertEquals("Dr. Martin", saved.prescribedBy)
    assertEquals(date, saved.prescribedOn)
    assertEquals(
        listOf("Ondansetron 8 mg", "Dexamethasone 4 mg"),
        saved.medications.map { it.name },
    )
    assertEquals("1 tablet", saved.medications[0].dosage)
    assertEquals("Twice a day", saved.medications[0].frequency)
    assertEquals(5, saved.medications[0].durationDays)
    assertEquals(date.plusDays(1), saved.medications[1].startDate)
    assertNull(saved.medications[1].durationDays)
  }

  @Test
  fun caregiversPrescription_isSigned_andWaitsForThePatient() = runTest {
    manageMedicationSchedule.add(uid, draft, addedBy = "caregiver", addedByName = "Sam")
    manageMedicationSchedule.add(uid, draft.copy(prescribedOn = date.plusDays(7)))

    val (theirs, own) = repository.prescriptionsOf(uid).partition { it.addedBy != null }
    assertEquals("Sam", theirs.single().addedByName)
    assertEquals(PrescriptionConfirmation.PENDING, theirs.single().confirmation)
    // The patient's own is confirmed and unsigned
    assertNull(own.single().addedByName)
    assertEquals(PrescriptionConfirmation.CONFIRMED, own.single().confirmation)
  }

  @Test
  fun caregiversPrescription_withoutBothParts_ofTheSignature_isRefused() = runTest {
    for ((addedBy, addedByName) in listOf("caregiver" to null, null to "Sam")) {
      assertThrows(IllegalArgumentException::class.java) {
        runBlocking { manageMedicationSchedule.add(uid, draft, addedBy, addedByName) }
      }
    }
    assertTrue(repository.prescriptionsOf(uid).isEmpty())
  }

  @Test
  fun savedPrescriptionIsValid() = runTest {
    manageMedicationSchedule.add(uid, draft)

    assertTrue(repository.prescriptionsOf(uid).single().isValid())
  }

  @Test
  fun prescriptionAndMedicationsEachGetTheirOwnId() = runTest {
    manageMedicationSchedule.add(uid, draft)

    val saved = repository.prescriptionsOf(uid).single()
    val ids = saved.medications.map { it.id } + saved.id
    assertTrue(ids.all { it.isNotBlank() })
    assertEquals(ids.size, ids.distinct().size)
    assertTrue(saved.medications.all { it.prescriptionId == saved.id })
  }

  @Test
  fun savingTwiceKeepsBothPrescriptions() = runTest {
    manageMedicationSchedule.add(uid, draft)
    manageMedicationSchedule.add(uid, draft.copy(prescribedOn = date.plusDays(7)))

    val saved = repository.prescriptionsOf(uid)
    assertEquals(2, saved.size)
    val medicationIds = saved.flatMap { it.medications }.map { it.id }
    assertEquals(4, medicationIds.distinct().size)
  }

  @Test
  fun draftMadeFromASavedPrescriptionIsRefused() = runTest {
    // A first prescription, then a draft with its medication IDs sent to be added again
    manageMedicationSchedule.add(uid, draft)
    val first = repository.prescriptionsOf(uid).single()
    val fromSaved =
        draft.copy(
            medications =
                draft.medications.mapIndexed { position, medication ->
                  medication.copy(id = first.medications[position].id)
                }
        )

    val result = runCatching { manageMedicationSchedule.add(uid, fromSaved) }

    assertTrue(result.exceptionOrNull() is IllegalArgumentException)
    assertEquals(listOf(first), repository.prescriptionsOf(uid))
  }

  @Test
  fun refusedDrafts_keepTheirHealthDataOutOfTheErrorMessage() = runTest {
    // These messages reach the log through the form's ViewModel
    val invalid =
        draft.copy(medications = listOf(draft.medications[0].copy(dosage = "x".repeat(9999))))
    val alreadySaved = draft.copy(medications = listOf(draft.medications[0].copy(id = "med-7")))
    val refusals: List<suspend () -> Unit> =
        listOf(
            { manageMedicationSchedule.add(uid, invalid) },
            { manageMedicationSchedule.add(uid, alreadySaved) },
            { manageMedicationSchedule.update(uid, "prescription-1", invalid) },
        )

    for (refusal in refusals) {
      val message =
          (runCatching { refusal() }.exceptionOrNull() as IllegalArgumentException).message
      assertFalse(message, message!!.contains("Ondansetron"))
      assertFalse(message, message.contains("Dr. Martin"))
    }
  }

  @Test
  fun draftWithOneMedicationThatAlreadyHasAnIdIsRefused() = runTest {
    val mixed =
        draft.copy(
            medications = listOf(draft.medications[0], draft.medications[1].copy(id = "med-7"))
        )

    val result = runCatching { manageMedicationSchedule.add(uid, mixed) }

    assertTrue(result.exceptionOrNull() is IllegalArgumentException)
    assertTrue(repository.prescriptionsOf(uid).isEmpty())
    // The fake numbers its IDs: none was used
    assertEquals("id-1", repository.newId())
  }

  @Test
  fun savesOnlyForTheGivenUser() = runTest {
    manageMedicationSchedule.add(uid, draft)

    assertTrue(repository.prescriptionsOf("patient-2").isEmpty())
  }

  @Test
  fun draftWithoutAMedicationNameIsRefusedAndNothingIsSaved() = runTest {
    val withoutName =
        draft.copy(medications = listOf(MedicationDraft(name = " ", startDate = date)))

    val result = runCatching { manageMedicationSchedule.add(uid, withoutName) }

    assertTrue(result.exceptionOrNull() is IllegalArgumentException)
    assertTrue(repository.prescriptionsOf(uid).isEmpty())
  }

  @Test
  fun draftWithoutMedicationsIsRefusedAndNothingIsSaved() = runTest {
    val result = runCatching {
      manageMedicationSchedule.add(uid, draft.copy(medications = emptyList()))
    }

    assertTrue(result.exceptionOrNull() is IllegalArgumentException)
    assertTrue(repository.prescriptionsOf(uid).isEmpty())
  }

  @Test
  fun refusedDraftIsNotGivenAnyId() = runTest {
    val withoutName =
        draft.copy(medications = listOf(MedicationDraft(name = " ", startDate = date)))

    runCatching { manageMedicationSchedule.add(uid, withoutName) }

    // The fake numbers its IDs: the next one is still the first
    assertEquals("id-1", repository.newId())
  }

  @Test
  fun failureToSaveIsReported() = runTest {
    val failure = IOException("disk full")
    repository.writeError = failure

    val result = runCatching { manageMedicationSchedule.add(uid, draft) }

    assertEquals(failure, result.exceptionOrNull())
    assertTrue(repository.prescriptionsOf(uid).isEmpty())
  }

  // ---------- Updating ----------

  /** Saves [draft] and returns it as stored. */
  private suspend fun savedPrescription(): Prescription {
    manageMedicationSchedule.add(uid, draft)
    return repository.prescriptionsOf(uid).single()
  }

  @Test
  fun updateReplacesTheContentAndKeepsTheIds() = runTest {
    val saved = savedPrescription()
    val edited =
        saved.toDraft().copy(prescribedBy = "Dr. House", prescribedOn = date.minusDays(2)).let {
          it.copy(medications = it.medications.map { m -> m.copy(dosage = "2 tablets") })
        }

    manageMedicationSchedule.update(uid, saved.id, edited)

    val updated = repository.prescriptionsOf(uid).single()
    assertEquals(saved.id, updated.id)
    assertEquals("Dr. House", updated.prescribedBy)
    assertEquals(date.minusDays(2), updated.prescribedOn)
    assertEquals(saved.medications.map { it.id }, updated.medications.map { it.id })
    assertEquals(listOf("2 tablets", "2 tablets"), updated.medications.map { it.dosage })
    assertTrue(updated.isValid())
  }

  @Test
  fun update_keepsWhoAddedIt_andConfirmsACaregiversPending() = runTest {
    // What the saved prescription says, and what it says once the patient saved the form
    val cases =
        listOf(
            PrescriptionConfirmation.PENDING to PrescriptionConfirmation.CONFIRMED,
            PrescriptionConfirmation.CONFIRMED to PrescriptionConfirmation.CONFIRMED,
            // A decided prescription keeps its state, or the rules would refuse the write
            PrescriptionConfirmation.REJECTED to PrescriptionConfirmation.REJECTED,
        )
    for ((before, after) in cases) {
      val saved =
          draft
              .toPrescription(repository.newId(), repository::newId)
              .copy(addedBy = "sam", addedByName = "Sam", confirmation = before)
      repository.addPrescription(uid, saved)

      val edited = saved.toDraft().copy(prescribedBy = "Dr. House")
      manageMedicationSchedule.update(uid, saved.id, edited)

      val updated = repository.prescriptionsOf(uid).single { it.id == saved.id }
      assertEquals("Dr. House", updated.prescribedBy)
      assertEquals(listOf("sam", "Sam"), listOf(updated.addedBy, updated.addedByName))
      assertEquals(after, updated.confirmation)
      // Only confirming it answers it, so the caregiver learns when
      assertEquals(
          "$before",
          before == PrescriptionConfirmation.PENDING,
          updated.answeredAt != null,
      )
    }
  }

  @Test
  fun caregiverEditPreservesConfirmationOriginalAuthorAndMedicationIds() = runTest {
    for (confirmation in
        listOf(PrescriptionConfirmation.PENDING, PrescriptionConfirmation.CONFIRMED)) {
      val saved =
          draft
              .toPrescription(repository.newId(), repository::newId)
              .copy(
                  addedBy = "original",
                  addedByName = "Original",
                  confirmation = confirmation,
                  editedBy = "previous",
                  editedByName = "Previous",
              )
      repository.seed(uid, saved)
      val changed = saved.toDraft().copy(prescribedBy = "Dr. Rossi")

      assertTrue(manageMedicationSchedule.update(uid, saved.id, changed, "sam", "Sam"))

      val updated = repository.prescriptionsOf(uid).single { it.id == saved.id }
      assertEquals(confirmation, updated.confirmation)
      assertEquals(saved.addedBy, updated.addedBy)
      assertEquals(saved.addedByName, updated.addedByName)
      assertEquals(saved.medications, updated.medications)
      assertEquals("sam", updated.editedBy)
      assertEquals("Sam", updated.editedByName)
      assertEquals("Dr. Rossi", updated.prescribedBy)
      // A caregiver's edit never answers for the patient
      assertNull(updated.answeredAt)
    }
    // Editing the pending entry never exposes its medications to reminders.
    val reminded = repository.observeMedications(uid).first()
    assertEquals(draft.medications.size, reminded.size)
  }

  @Test
  fun patientEditClearsEarlierEditorAndStillConfirmsPending() = runTest {
    val saved =
        draft
            .toPrescription(repository.newId(), repository::newId)
            .copy(
                addedBy = "author",
                addedByName = "Author",
                confirmation = PrescriptionConfirmation.PENDING,
                editedBy = "sam",
                editedByName = "Sam",
            )
    repository.seed(uid, saved)

    manageMedicationSchedule.update(uid, saved.id, saved.toDraft())

    val updated = repository.prescriptionsOf(uid).single()
    assertNull(updated.editedBy)
    assertNull(updated.editedByName)
    assertEquals(PrescriptionConfirmation.CONFIRMED, updated.confirmation)
    assertEquals("author", updated.addedBy)
  }

  @Test
  fun invalidEditorIsRejectedBeforeWriting() = runTest {
    val saved = savedPrescription()
    val cases =
        listOf(
            "sam" to null,
            null to "Sam",
            "" to "Sam",
            " " to "Sam",
            "sam" to "",
            "sam" to " ",
            "sam" to "a".repeat(51),
        )
    for ((editor, name) in cases) {
      val result = runCatching {
        manageMedicationSchedule.update(uid, saved.id, draft, editor, name)
      }
      assertTrue(result.exceptionOrNull() is IllegalArgumentException)
      assertEquals(listOf(saved), repository.prescriptionsOf(uid))
    }
  }

  @Test
  fun caregiverEditOfMissingPrescriptionWritesNothing() = runTest {
    assertFalse(manageMedicationSchedule.update(uid, "missing", draft, "sam", "Sam"))
    assertTrue(repository.prescriptionsOf(uid).isEmpty())
  }

  @Test
  fun rejectKeepsHistoricalEditorWhenMovingPendingPrescription() = runTest {
    val saved =
        draft
            .toPrescription(repository.newId(), repository::newId)
            .copy(
                addedBy = "author",
                addedByName = "Author",
                confirmation = PrescriptionConfirmation.PENDING,
                editedBy = "sam",
                editedByName = "Sam",
            )
    repository.seed(uid, saved)

    assertTrue(manageMedicationSchedule.reject(uid, saved.id))

    val rejected = repository.rejectedOf(uid).single()
    assertEquals("sam", rejected.editedBy)
    assertEquals("Sam", rejected.editedByName)
  }

  @Test
  fun reject_onlyRejectsAPrescriptionWaitingForThePatient() = runTest {
    // Its state before, whether it is rejected, and its state after
    val cases =
        listOf(
            PrescriptionConfirmation.PENDING to PrescriptionConfirmation.REJECTED,
            PrescriptionConfirmation.CONFIRMED to PrescriptionConfirmation.CONFIRMED,
            PrescriptionConfirmation.REJECTED to PrescriptionConfirmation.REJECTED,
        )
    for ((before, after) in cases) {
      val saved =
          draft
              .toPrescription(repository.newId(), repository::newId)
              .copy(addedBy = "sam", addedByName = "Sam", confirmation = before)
      repository.addPrescription(uid, saved)

      val rejected = manageMedicationSchedule.reject(uid, saved.id)

      val isPending = before == PrescriptionConfirmation.PENDING
      // A rejected one leaves the prescriptions and is kept apart
      val now =
          (repository.prescriptionsOf(uid) + repository.rejectedOf(uid)).single {
            it.id == saved.id
          }
      assertEquals("$before", isPending, rejected)
      assertEquals("$before", isPending, repository.rejectedOf(uid).any { it.id == saved.id })
      assertEquals(after, now.confirmation)
      assertEquals("$before", isPending, now.answeredAt != null)
      // It keeps who added it, so the caregiver can see it was rejected
      assertEquals("Sam", now.addedByName)
    }
    assertFalse(manageMedicationSchedule.reject(uid, "missing"))
  }

  @Test
  fun dismissRejected_deletesTheRejectedOne_once_theCaregiverSawIt() = runTest {
    val saved =
        draft
            .toPrescription(repository.newId(), repository::newId)
            .copy(
                addedBy = "sam",
                addedByName = "Sam",
                confirmation = PrescriptionConfirmation.PENDING,
            )
    repository.addPrescription(uid, saved)
    manageMedicationSchedule.reject(uid, saved.id)

    manageMedicationSchedule.dismissRejected(uid, saved.id)

    assertTrue(repository.rejectedOf(uid).isEmpty())
    assertTrue(repository.prescriptionsOf(uid).isEmpty())
  }

  @Test
  fun updateGivesAnAddedMedicationItsOwnId() = runTest {
    val saved = savedPrescription()
    val added = MedicationDraft(name = "Paracetamol", startDate = date)
    val edited = saved.toDraft().let { it.copy(medications = it.medications + added) }

    manageMedicationSchedule.update(uid, saved.id, edited)

    val updated = repository.prescriptionsOf(uid).single()
    assertEquals(saved.medications.map { it.id }, updated.medications.take(2).map { it.id })
    val new = updated.medications[2]
    assertEquals("Paracetamol", new.name)
    assertTrue(new.id.isNotBlank())
    assertFalse(new.id in saved.medications.map { it.id } + saved.id)
    assertEquals(saved.id, new.prescriptionId)
  }

  @Test
  fun updateRemovesTheMedicationsLeftOut() = runTest {
    val saved = savedPrescription()
    val edited = saved.toDraft().let { it.copy(medications = it.medications.drop(1)) }

    manageMedicationSchedule.update(uid, saved.id, edited)

    val updated = repository.prescriptionsOf(uid).single()
    assertEquals(listOf(saved.medications[1]), updated.medications)
  }

  @Test
  fun invalidDraftIsNotUpdatedAndNothingChanges() = runTest {
    val saved = savedPrescription()
    val nextId = saved.medications.size + 2
    val withoutName =
        saved.toDraft().let {
          it.copy(medications = it.medications.map { m -> m.copy(name = " ") })
        }

    val result = runCatching { manageMedicationSchedule.update(uid, saved.id, withoutName) }
    val empty = runCatching {
      manageMedicationSchedule.update(uid, saved.id, draft.copy(medications = emptyList()))
    }

    assertTrue(result.exceptionOrNull() is IllegalArgumentException)
    assertTrue(empty.exceptionOrNull() is IllegalArgumentException)
    assertEquals(listOf(saved), repository.prescriptionsOf(uid))
    // The fake numbers its IDs: none was used
    assertEquals("id-$nextId", repository.newId())
  }

  @Test
  fun updatingAPrescriptionThatDoesNotExistSavesNothing() = runTest {
    val saved = savedPrescription()

    val unknown = manageMedicationSchedule.update(uid, "unknown", draft)
    val otherUser = manageMedicationSchedule.update("patient-2", saved.id, saved.toDraft())

    assertFalse(unknown)
    assertFalse(otherUser)
    assertEquals(listOf(saved), repository.prescriptionsOf(uid))
    assertTrue(repository.prescriptionsOf("patient-2").isEmpty())
  }

  @Test
  fun updateSaysThatThePrescriptionStillExisted() = runTest {
    val saved = savedPrescription()

    val existed =
        manageMedicationSchedule.update(uid, saved.id, saved.toDraft().copy(prescribedBy = "Other"))

    assertTrue(existed)
    assertEquals("Other", repository.prescriptionsOf(uid).single().prescribedBy)
  }

  @Test
  fun updatingAPrescriptionDeletedInTheMeantimeWritesNothingAndSaysSo() = runTest {
    val saved = savedPrescription()
    val nextId = saved.medications.size + 2
    // The form was opened on the saved prescription, with a medication added
    val edited =
        saved.toDraft().let {
          it.copy(medications = it.medications + MedicationDraft(name = "New", startDate = date))
        }
    manageMedicationSchedule.delete(uid, saved.id)

    val existed = manageMedicationSchedule.update(uid, saved.id, edited)

    assertFalse(existed)
    assertTrue(repository.prescriptionsOf(uid).isEmpty())
    // The fake numbers its IDs: none was used for the added medication
    assertEquals("id-$nextId", repository.newId())
  }

  @Test
  fun failureToCheckThePrescriptionIsReportedAndNothingChanges() = runTest {
    val saved = savedPrescription()
    val failure = IOException("unavailable")
    repository.readError = failure

    val result = runCatching {
      manageMedicationSchedule.update(uid, saved.id, saved.toDraft().copy(prescribedBy = "Other"))
    }

    assertEquals(failure, result.exceptionOrNull())
    assertEquals(listOf(saved), repository.prescriptionsOf(uid))
  }

  @Test
  fun failureToUpdateIsReportedAndNothingChanges() = runTest {
    val saved = savedPrescription()
    val failure = IOException("disk full")
    repository.writeError = failure

    val result = runCatching {
      manageMedicationSchedule.update(uid, saved.id, saved.toDraft().copy(prescribedBy = "Other"))
    }

    assertEquals(failure, result.exceptionOrNull())
    assertEquals(listOf(saved), repository.prescriptionsOf(uid))
  }

  // ---------- Deleting ----------

  @Test
  fun deleteRemovesThePrescriptionAndItsMedications() = runTest {
    val saved = savedPrescription()
    manageMedicationSchedule.add(uid, draft.copy(prescribedOn = date.plusDays(7)))

    manageMedicationSchedule.delete(uid, saved.id)

    val left = repository.prescriptionsOf(uid).single()
    assertEquals(date.plusDays(7), left.prescribedOn)
    assertTrue(left.medications.none { it.prescriptionId == saved.id })
  }

  @Test
  fun deleteOnlyTouchesTheGivenUserAndPrescription() = runTest {
    val saved = savedPrescription()

    manageMedicationSchedule.delete("patient-2", saved.id)
    manageMedicationSchedule.delete(uid, "unknown")

    assertEquals(listOf(saved), repository.prescriptionsOf(uid))
  }

  @Test
  fun failureToDeleteIsReportedAndNothingIsDeleted() = runTest {
    val saved = savedPrescription()
    val failure = IOException("disk full")
    repository.writeError = failure

    val result = runCatching { manageMedicationSchedule.delete(uid, saved.id) }

    assertEquals(failure, result.exceptionOrNull())
    assertEquals(listOf(saved), repository.prescriptionsOf(uid))
  }

  // ---------- Notifying the patient ----------

  @Test
  fun caregiversPrescription_notifiesThePatient_aboutThatPrescription() = runTest {
    manageMedicationSchedule.add(uid, draft, addedBy = "caregiver", addedByName = "Sam")

    val saved = repository.prescriptionsOf(uid).single()
    val notification = notifications.notificationsOf(uid).single()
    assertEquals(NotificationKind.PRESCRIPTION_ADDED, notification.kind)
    assertEquals(saved.id, notification.itemId)
    assertEquals("caregiver", notification.actorUid)
    assertEquals("Sam", notification.actorFirstName)
    assertFalse(notification.seen)
    // The caregiver who added it isn't told about their own prescription
    assertTrue(notifications.notificationsOf("caregiver").isEmpty())
  }

  @Test
  fun patientsOwnPrescription_notifiesNobody() = runTest {
    manageMedicationSchedule.add(uid, draft)

    assertTrue(notifications.notificationsOf(uid).isEmpty())
  }

  @Test
  fun theReview_andThePatientsOwnEdits_notifyNobody() = runTest {
    manageMedicationSchedule.add(uid, draft, addedBy = "caregiver", addedByName = "Sam")
    val saved = repository.prescriptionsOf(uid).single()
    val edited = saved.toDraft().copy(prescribedBy = "Dr. House")

    // The patient confirms it by saving the form, then corrects it again
    manageMedicationSchedule.update(uid, saved.id, edited)
    manageMedicationSchedule.update(uid, saved.id, edited.copy(note = "After meals"))

    // Only the addition asked
    assertEquals(1, notifications.notifyCalls)
  }

  @Test
  fun aCaregiversEdit_tellsThePatient_onceItIsSaved() = runTest {
    manageMedicationSchedule.add(uid, draft)
    val saved = repository.prescriptionsOf(uid).single()
    var savedWhenNotified = false
    val checking =
        object : NotificationRepository by notifications {
          override suspend fun notify(recipientUid: String, notification: CircleNotification) {
            savedWhenNotified = repository.prescriptionsOf(uid).single().editedByName == "Sam"
            notifications.notify(recipientUid, notification)
          }
        }

    ManageMedicationSchedule(repository, checking)
        .update(uid, saved.id, saved.toDraft().copy(prescribedBy = "Dr. House"), "caregiver", "Sam")

    val notification = notifications.notificationsOf(uid).single()
    assertEquals(NotificationKind.PRESCRIPTION_EDITED, notification.kind)
    assertEquals(saved.id, notification.itemId)
    assertEquals("caregiver", notification.actorUid)
    assertEquals("Sam", notification.actorFirstName)
    assertTrue(savedWhenNotified)
  }

  @Test
  fun eachCaregiverEdit_asksToNotifyAgain() = runTest {
    manageMedicationSchedule.add(uid, draft)
    val saved = repository.prescriptionsOf(uid).single()

    // The server keeps the second only when it is newer than the first (its editedAt)
    manageMedicationSchedule.update(uid, saved.id, saved.toDraft(), "caregiver", "Sam")
    manageMedicationSchedule.update(uid, saved.id, saved.toDraft(), "caregiver", "Sam")

    assertEquals(2, notifications.notifyCalls)
  }

  @Test
  fun aCaregiversEditThatFails_orOfADeletedPrescription_notifiesNobody() = runTest {
    manageMedicationSchedule.add(uid, draft)
    val saved = repository.prescriptionsOf(uid).single()

    repository.writeError = IOException("disk full")
    runCatching {
      manageMedicationSchedule.update(uid, saved.id, saved.toDraft(), "caregiver", "Sam")
    }
    repository.writeError = null
    manageMedicationSchedule.delete(uid, saved.id)
    val updated =
        manageMedicationSchedule.update(uid, saved.id, saved.toDraft(), "caregiver", "Sam")

    assertFalse(updated)
    assertEquals(0, notifications.notifyCalls)
  }

  @Test
  fun aCaregiversDeletion_carriesItsNotice_withTheMedicationsAndTheDay() = runTest {
    manageMedicationSchedule.add(uid, draft)
    val saved = repository.prescriptionsOf(uid).single()

    manageMedicationSchedule.delete(uid, saved.id, deletedBy = "caregiver", deletedByName = "Sam")

    assertTrue(repository.prescriptionsOf(uid).isEmpty())
    val (patient, notice) = repository.deletionNotices.single()
    assertEquals(uid, patient)
    assertEquals(NotificationKind.PRESCRIPTION_DELETED, notice.kind)
    assertEquals(saved.id, notice.itemId)
    assertEquals("caregiver", notice.actorUid)
    assertEquals("Sam", notice.actorFirstName)
    assertEquals(listOf("Ondansetron 8 mg", "Dexamethasone 4 mg"), notice.title)
    assertEquals(date, notice.date?.toCalendarDay())
    // Not sent on its own: the deletion carries it
    assertEquals(0, notifications.notifyCalls)
  }

  @Test
  fun thePatientsDeletion_carriesNoNotice() = runTest {
    manageMedicationSchedule.add(uid, draft)

    manageMedicationSchedule.delete(uid, repository.prescriptionsOf(uid).single().id)

    assertTrue(repository.prescriptionsOf(uid).isEmpty())
    assertTrue(repository.deletionNotices.isEmpty())
  }

  @Test
  fun aCaregiversDeletion_ofAPrescriptionAlreadyGone_writesNothing() = runTest {
    manageMedicationSchedule.delete(uid, "gone", deletedBy = "caregiver", deletedByName = "Sam")

    assertTrue(repository.deletionNotices.isEmpty())
  }

  @Test
  fun anEditSignedWithOnlyOneOfUidAndName_isRefused() = runTest {
    manageMedicationSchedule.add(uid, draft)
    val saved = repository.prescriptionsOf(uid).single()

    for ((by, name) in listOf("caregiver" to null, null to "Sam")) {
      val result = runCatching {
        manageMedicationSchedule.update(uid, saved.id, saved.toDraft(), by, name)
      }
      assertTrue(result.exceptionOrNull() is IllegalArgumentException)
    }
    assertEquals(saved, repository.prescriptionsOf(uid).single())
    assertEquals(0, notifications.notifyCalls)
  }

  @Test
  fun aDeletionSignedWithOnlyOneOfUidAndName_isRefused() = runTest {
    manageMedicationSchedule.add(uid, draft)
    val id = repository.prescriptionsOf(uid).single().id

    for ((by, name) in listOf("caregiver" to null, null to "Sam")) {
      val result = runCatching { manageMedicationSchedule.delete(uid, id, by, name) }
      assertTrue(result.exceptionOrNull() is IllegalArgumentException)
    }
    assertEquals(1, repository.prescriptionsOf(uid).size)
  }

  @Test
  fun aNotificationThatCantBeSent_leavesThePrescriptionSaved() = runTest {
    notifications.notifyError = IOException("disk full")

    manageMedicationSchedule.add(uid, draft, addedBy = "caregiver", addedByName = "Sam")

    assertEquals("Sam", repository.prescriptionsOf(uid).single().addedByName)
  }

  @Test
  fun aCancelledSave_staysCancelled_evenWhileNotifying() = runTest {
    // e.g. the form is closed while it saves: the notification step must not swallow it
    val cancelled = CancellationException("form closed")
    notifications.notifyError = cancelled

    val result = runCatching {
      manageMedicationSchedule.add(uid, draft, addedBy = "caregiver", addedByName = "Sam")
    }

    assertEquals(cancelled, result.exceptionOrNull())
  }

  @Test
  fun closingTheFormWhileThePrescriptionIsSaved_stillNotifiesThePatient() = runTest {
    // The prescription is written, but saving takes a moment to return: the form closes meanwhile
    val returning = CompletableDeferred<Unit>()
    val slow =
        object : MedicationRepository by repository {
          override suspend fun addPrescription(uid: String, prescription: Prescription) {
            repository.addPrescription(uid, prescription)
            returning.await()
          }
        }
    val form = launch {
      ManageMedicationSchedule(slow, notifications)
          .add(uid, draft, addedBy = "caregiver", addedByName = "Sam")
    }
    runCurrent()

    form.cancel()
    returning.complete(Unit)
    form.join()

    val saved = repository.prescriptionsOf(uid).single()
    assertEquals(saved.id, notifications.notificationsOf(uid).single().itemId)
  }

  @Test
  fun byDefault_writesThroughTheAppsRepositories() = runTest {
    val previousMedications = MedicationRepositoryProvider.repository
    val previousNotifications = NotificationRepositoryProvider.repository
    try {
      MedicationRepositoryProvider.repository = repository
      NotificationRepositoryProvider.repository = notifications

      ManageMedicationSchedule().add(uid, draft, addedBy = "caregiver", addedByName = "Sam")

      assertEquals(1, repository.prescriptionsOf(uid).size)
      assertEquals(1, notifications.notificationsOf(uid).size)
    } finally {
      MedicationRepositoryProvider.repository = previousMedications
      NotificationRepositoryProvider.repository = previousNotifications
    }
  }

  @Test
  fun aPrescriptionThatFailsToSave_notifiesNobody() = runTest {
    repository.writeError = IOException("disk full")

    runCatching {
      manageMedicationSchedule.add(uid, draft, addedBy = "caregiver", addedByName = "Sam")
    }

    assertTrue(notifications.notificationsOf(uid).isEmpty())
  }

  // ---------- Reminders ----------

  private val nine = listOf(LocalTime.of(9, 0))

  /** [draft] with the patient's reminder times on its first medication. */
  private fun PrescriptionDraft.remindedAt(times: List<LocalTime>) =
      copy(medications = listOf(medications[0].copy(reminderTimes = times)) + medications.drop(1))

  @Test
  fun patient_savesAndChangesTheirReminders() = runTest {
    manageMedicationSchedule.add(uid, draft.remindedAt(nine))
    val saved = repository.prescriptionsOf(uid).single()
    assertEquals(nine, saved.medications[0].reminderTimes)

    val evening = listOf(LocalTime.of(9, 0), LocalTime.of(18, 0))
    manageMedicationSchedule.update(uid, saved.id, saved.toDraft().remindedAt(evening))
    assertEquals(evening, repository.prescriptionsOf(uid).single().medications[0].reminderTimes)

    // Turned off: no time left
    manageMedicationSchedule.update(uid, saved.id, saved.toDraft().remindedAt(emptyList()))
    assertEquals(
        emptyList<LocalTime>(),
        repository.prescriptionsOf(uid).single().medications[0].reminderTimes,
    )
  }

  @Test
  fun caregiver_cantChooseReminders_andTheirEditKeepsThePatients() = runTest {
    assertThrows(IllegalArgumentException::class.java) {
      runBlocking { manageMedicationSchedule.add(uid, draft.remindedAt(nine), "caregiver", "Sam") }
    }
    assertTrue(repository.prescriptionsOf(uid).isEmpty())

    manageMedicationSchedule.add(uid, draft.remindedAt(nine))
    val saved = repository.prescriptionsOf(uid).single()
    // The caregiver corrects the dosage; their form doesn't hold the patient's times
    val edit =
        saved.toDraft().remindedAt(emptyList()).let {
          it.copy(
              medications =
                  listOf(it.medications[0].copy(dosage = "2 tablets")) + it.medications.drop(1)
          )
        }
    manageMedicationSchedule.update(
        uid,
        saved.id,
        edit,
        editedBy = "caregiver",
        editedByName = "Sam",
    )

    val edited = repository.prescriptionsOf(uid).single().medications[0]
    assertEquals("2 tablets", edited.dosage)
    assertEquals(nine, edited.reminderTimes)
  }
}
