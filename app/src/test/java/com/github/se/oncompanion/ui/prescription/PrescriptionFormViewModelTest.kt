// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.prescription

import com.github.se.oncompanion.domain.carecircle.FollowedPatient
import com.github.se.oncompanion.domain.medication.ManageMedicationSchedule
import com.github.se.oncompanion.domain.medication.MedicationDraft
import com.github.se.oncompanion.domain.medication.PrescriptionDraft
import com.github.se.oncompanion.domain.medication.ReminderTimes
import com.github.se.oncompanion.domain.medication.scan.MedicationDetail
import com.github.se.oncompanion.domain.medication.scan.ScannedField
import com.github.se.oncompanion.domain.medication.scan.ScannedPrescription
import com.github.se.oncompanion.domain.medication.toDraft
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.medication.FakeMedicationRepository
import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.MedicationRepository
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.medication.PrescriptionConfirmation
import com.github.se.oncompanion.model.notification.FakeNotificationRepository
import com.github.se.oncompanion.model.user.FakeUserProfileRepository
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.model.user.UserProfile
import com.github.se.oncompanion.model.user.UserProfileRepository
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.common.SavePhase
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Waits for [gate] (if set) before adding or updating, to observe the form while it is saving. An
 * update waits after [ManageMedicationSchedule.update] has checked that the prescription exists.
 */
private class GatedMedicationRepository(private val delegate: FakeMedicationRepository) :
    MedicationRepository by delegate {
  var gate: CompletableDeferred<Unit>? = null

  override suspend fun addPrescription(uid: String, prescription: Prescription) {
    gate?.await()
    delegate.addPrescription(uid, prescription)
  }

  override suspend fun updatePrescription(uid: String, prescription: Prescription) {
    gate?.await()
    delegate.updatePrescription(uid, prescription)
  }

  override suspend fun confirmPrescription(uid: String, prescription: Prescription) {
    gate?.await()
    delegate.confirmPrescription(uid, prescription)
  }
}

/** Tests of [PrescriptionFormViewModel]. */
@OptIn(ExperimentalCoroutinesApi::class)
class PrescriptionFormViewModelTest {

  private val dispatcher = StandardTestDispatcher()
  private val uid = "patient-1"
  private val zone = ZoneId.of("Europe/Zurich")
  private val today = LocalDate.of(2026, 10, 8)
  private val clock = Clock.fixed(today.atTime(9, 30).atZone(zone).toInstant(), zone)

  private lateinit var auth: FakeAuthRepository
  private lateinit var fakeMedications: FakeMedicationRepository
  private lateinit var medications: GatedMedicationRepository

  @Before
  fun setUp() {
    Dispatchers.setMain(dispatcher)
    auth = FakeAuthRepository(onSignIn = { AuthUser(uid = uid) })
    runBlocking { auth.signInWithGoogle("token") }
    fakeMedications = FakeMedicationRepository()
    medications = GatedMedicationRepository(fakeMedications)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private fun viewModel(initialDraft: PrescriptionDraft? = null) =
      PrescriptionFormViewModel(auth, medications, clock = clock, initialDraft = initialDraft)

  private val PrescriptionFormViewModel.state
    get() = uiState.value

  private val PrescriptionFormViewModel.medications
    get() = uiState.value.draft.medications

  /** The medication open for editing. */
  private val PrescriptionFormViewModel.medication
    get() = medications[uiState.value.openMedication]

  /** A form with medications named [names], the last one open. */
  private fun viewModelWith(vararg names: String): PrescriptionFormViewModel {
    val viewModel = viewModel()
    names.forEachIndexed { index, name ->
      if (index > 0) viewModel.addMedication()
      viewModel.onMedicationNameChange(name)
    }
    return viewModel
  }

  // ---------- Starting the form ----------

  @Test
  fun emptyFormStartsTodayWithOneEmptyMedication() {
    val viewModel = viewModel()

    assertEquals("", viewModel.state.draft.prescribedBy)
    assertEquals(today, viewModel.state.draft.prescribedOn)
    assertEquals(listOf(MedicationDraft(startDate = today)), viewModel.medications)
    assertEquals(0, viewModel.state.openMedication)
    assertEquals(SavePhase.EDITING, viewModel.state.save)
    assertNull(viewModel.state.error)
  }

  @Test
  fun formCanStartFromADraft() {
    val draft =
        PrescriptionDraft(
            prescribedBy = "Dr. Martin",
            prescribedOn = today.minusDays(3),
            medications =
                listOf(MedicationDraft(name = "Ondansetron 8 mg", startDate = today.minusDays(2))),
        )

    val viewModel = viewModel(draft)

    assertEquals(draft, viewModel.state.draft)
    assertEquals(0, viewModel.state.openMedication)
    assertTrue(viewModel.state.canSave)
  }

  @Test
  fun textOfAGivenDraftIsCutToTheLimits() {
    val tooLong = "a".repeat(200)
    val draft =
        PrescriptionDraft(
            prescribedBy = tooLong,
            prescribedOn = today,
            medications =
                listOf(
                    MedicationDraft(
                        name = tooLong,
                        dosage = tooLong,
                        frequency = tooLong,
                        startDate = today,
                    )
                ),
        )

    val viewModel = viewModel(draft)

    assertEquals(Prescription.MAX_PRESCRIBED_BY_LENGTH, viewModel.state.draft.prescribedBy.length)
    assertEquals(Medication.MAX_TEXT_LENGTH, viewModel.medication.name.length)
    assertEquals(Medication.MAX_TEXT_LENGTH, viewModel.medication.dosage.length)
    assertEquals(Medication.MAX_TEXT_LENGTH, viewModel.medication.frequency.length)
    assertTrue(viewModel.state.canSave)
    assertTrue(viewModel.state.invalidMedications.isEmpty())
  }

  // ---------- Editing ----------

  @Test
  fun editingAFieldUpdatesTheDraft() {
    val viewModel = viewModel()

    viewModel.onPrescribedByChange("Dr. Martin")
    viewModel.onMedicationNameChange("Ondansetron 8 mg")
    viewModel.onDosageChange("1 tablet")
    viewModel.onFrequencyChange("Twice a day")
    viewModel.onStartDateChange(today.plusDays(2))
    viewModel.onDurationChange("5")

    assertEquals("Dr. Martin", viewModel.state.draft.prescribedBy)
    assertEquals(
        MedicationDraft(
            name = "Ondansetron 8 mg",
            dosage = "1 tablet",
            frequency = "Twice a day",
            startDate = today.plusDays(2),
            durationDays = 5,
        ),
        viewModel.medication,
    )
  }

  @Test
  fun textLongerThanTheLimitIsCut() {
    val viewModel = viewModel()
    val tooLong = "a".repeat(200)

    viewModel.onPrescribedByChange(tooLong)
    viewModel.onMedicationNameChange(tooLong)
    viewModel.onDosageChange(tooLong)
    viewModel.onFrequencyChange(tooLong)

    assertEquals(Prescription.MAX_PRESCRIBED_BY_LENGTH, viewModel.state.draft.prescribedBy.length)
    assertEquals(Medication.MAX_TEXT_LENGTH, viewModel.medication.name.length)
    assertEquals(Medication.MAX_TEXT_LENGTH, viewModel.medication.dosage.length)
    assertEquals(Medication.MAX_TEXT_LENGTH, viewModel.medication.frequency.length)
  }

  @Test
  fun durationKeepsOnlyDigits() {
    val viewModel = viewModel()

    viewModel.onDurationChange("5 days")
    assertEquals(5, viewModel.medication.durationDays)

    viewModel.onDurationChange("1x4")
    assertEquals(14, viewModel.medication.durationDays)
  }

  @Test
  fun durationWithoutDigitsMeansNoEnd() {
    val viewModel = viewModel()
    viewModel.onDurationChange("5")

    viewModel.onDurationChange("")
    assertNull(viewModel.medication.durationDays)

    viewModel.onDurationChange("abc")
    assertNull(viewModel.medication.durationDays)
  }

  @Test
  fun durationIsCutToFourDigits() {
    val viewModel = viewModel()

    viewModel.onDurationChange("123456789012")

    assertEquals(1234, viewModel.medication.durationDays)
  }

  @Test
  fun changingThePrescriptionDateMovesAStartDateTheUserNeverChose() {
    val viewModel = viewModel()

    viewModel.onPrescribedOnChange(today.minusDays(4))

    assertEquals(today.minusDays(4), viewModel.state.draft.prescribedOn)
    assertEquals(today.minusDays(4), viewModel.medication.startDate)
  }

  @Test
  fun changingThePrescriptionDateKeepsAStartDateTheUserChose() {
    val viewModel = viewModel()
    viewModel.onStartDateChange(today.plusDays(1))

    viewModel.onPrescribedOnChange(today.minusDays(4))

    assertEquals(today.minusDays(4), viewModel.state.draft.prescribedOn)
    assertEquals(today.plusDays(1), viewModel.medication.startDate)
  }

  @Test
  fun untouchedStartDateKeepsFollowingThePrescriptionDate() {
    val viewModel = viewModel()

    viewModel.onPrescribedOnChange(today.minusDays(4))
    viewModel.onPrescribedOnChange(today.minusDays(9))

    assertEquals(today.minusDays(9), viewModel.medication.startDate)
  }

  @Test
  fun startDateChosenOnTheSameDayAsThePrescriptionDoesNotMove() {
    val viewModel = viewModel()
    // The user picks the same day on purpose
    viewModel.onStartDateChange(today)

    viewModel.onPrescribedOnChange(today.minusDays(4))

    assertEquals(today.minusDays(4), viewModel.state.draft.prescribedOn)
    assertEquals(today, viewModel.medication.startDate)
  }

  @Test
  fun startDateOfAGivenDraftDoesNotMove() {
    val draft =
        PrescriptionDraft(
            prescribedOn = today,
            medications = listOf(MedicationDraft(name = "Ondansetron 8 mg", startDate = today)),
        )
    val viewModel = viewModel(draft)

    viewModel.onPrescribedOnChange(today.minusDays(4))

    assertEquals(today, viewModel.medication.startDate)
  }

  // ---------- Several medications ----------

  @Test
  fun addMedicationAddsAnEmptyOneAtTheEndAndOpensIt() {
    val viewModel = viewModelWith("Ondansetron")
    viewModel.onPrescribedOnChange(today.minusDays(4))

    viewModel.addMedication()

    assertEquals(2, viewModel.medications.size)
    assertEquals("Ondansetron", viewModel.medications[0].name)
    assertEquals(MedicationDraft(startDate = today.minusDays(4)), viewModel.medications[1])
    assertEquals(1, viewModel.state.openMedication)
  }

  @Test
  fun editingOnlyChangesTheOpenMedication() {
    val viewModel = viewModelWith("Ondansetron", "Dexamethasone")

    viewModel.onDosageChange("1 tablet")
    viewModel.onDurationChange("3")

    assertEquals(MedicationDraft(name = "Ondansetron", startDate = today), viewModel.medications[0])
    assertEquals(
        MedicationDraft(
            name = "Dexamethasone",
            dosage = "1 tablet",
            startDate = today,
            durationDays = 3,
        ),
        viewModel.medications[1],
    )
  }

  @Test
  fun openMedicationChoosesTheOneToEdit() {
    val viewModel = viewModelWith("Ondansetron", "Dexamethasone")

    viewModel.openMedication(0)
    viewModel.onFrequencyChange("Twice a day")

    assertEquals(0, viewModel.state.openMedication)
    assertEquals("Twice a day", viewModel.medications[0].frequency)
    assertEquals("", viewModel.medications[1].frequency)
  }

  @Test
  fun openMedicationIgnoresAPositionThatDoesNotExist() {
    val viewModel = viewModelWith("Ondansetron", "Dexamethasone")

    viewModel.openMedication(2)
    viewModel.openMedication(-1)

    assertEquals(1, viewModel.state.openMedication)
  }

  @Test
  fun medicationsCanBeAddedUpToTheMaximum() {
    val viewModel = viewModel()
    assertTrue(viewModel.state.canAddMedication)

    repeat(Prescription.MAX_MEDICATIONS - 1) { viewModel.addMedication() }
    assertEquals(Prescription.MAX_MEDICATIONS, viewModel.medications.size)
    assertFalse(viewModel.state.canAddMedication)

    viewModel.addMedication()
    assertEquals(Prescription.MAX_MEDICATIONS, viewModel.medications.size)
    assertEquals(Prescription.MAX_MEDICATIONS - 1, viewModel.state.openMedication)
  }

  @Test
  fun eachMedicationFollowsThePrescriptionDateUntilItsStartDateIsChosen() {
    val viewModel = viewModelWith("Ondansetron", "Dexamethasone")
    // Chooses the start date of the second one only
    viewModel.onStartDateChange(today.plusDays(2))

    viewModel.onPrescribedOnChange(today.minusDays(4))

    assertEquals(today.minusDays(4), viewModel.medications[0].startDate)
    assertEquals(today.plusDays(2), viewModel.medications[1].startDate)
  }

  @Test
  fun removeMedicationRemovesIt() {
    val viewModel = viewModelWith("Ondansetron", "Dexamethasone", "Paracetamol")

    viewModel.removeMedication(1)

    assertEquals(listOf("Ondansetron", "Paracetamol"), viewModel.medications.map { it.name })
  }

  @Test
  fun theOnlyMedicationCannotBeRemoved() {
    val viewModel = viewModelWith("Ondansetron")
    assertFalse(viewModel.state.canRemoveMedication)

    viewModel.removeMedication(0)

    assertEquals(listOf("Ondansetron"), viewModel.medications.map { it.name })

    viewModel.addMedication()
    assertTrue(viewModel.state.canRemoveMedication)
  }

  @Test
  fun removeMedicationIgnoresAPositionThatDoesNotExist() {
    val viewModel = viewModelWith("Ondansetron", "Dexamethasone")

    viewModel.removeMedication(2)
    viewModel.removeMedication(-1)

    assertEquals(2, viewModel.medications.size)
  }

  @Test
  fun removingAMedicationBeforeTheOpenOneKeepsTheSameOneOpen() {
    val viewModel = viewModelWith("Ondansetron", "Dexamethasone", "Paracetamol")

    viewModel.removeMedication(0)

    assertEquals("Paracetamol", viewModel.medication.name)
  }

  @Test
  fun removingAMedicationAfterTheOpenOneKeepsTheSameOneOpen() {
    val viewModel = viewModelWith("Ondansetron", "Dexamethasone", "Paracetamol")
    viewModel.openMedication(0)

    viewModel.removeMedication(2)

    assertEquals("Ondansetron", viewModel.medication.name)
  }

  @Test
  fun removingTheOpenMedicationOpensTheOneThatTakesItsPlace() {
    val viewModel = viewModelWith("Ondansetron", "Dexamethasone", "Paracetamol")
    viewModel.openMedication(1)

    viewModel.removeMedication(1)

    assertEquals("Paracetamol", viewModel.medication.name)
  }

  @Test
  fun removingTheOpenLastMedicationOpensThePreviousOne() {
    val viewModel = viewModelWith("Ondansetron", "Dexamethasone", "Paracetamol")

    viewModel.removeMedication(2)

    assertEquals("Dexamethasone", viewModel.medication.name)
  }

  @Test
  fun afterARemovalEachMedicationStillKnowsIfItsStartDateWasChosen() {
    val viewModel = viewModelWith("Ondansetron", "Dexamethasone", "Paracetamol")
    viewModel.openMedication(1)
    viewModel.onStartDateChange(today.plusDays(2))

    viewModel.removeMedication(0)
    viewModel.onPrescribedOnChange(today.minusDays(4))

    // Dexamethasone had its start date chosen, Paracetamol hadn't
    assertEquals(
        listOf("Dexamethasone" to today.plusDays(2), "Paracetamol" to today.minusDays(4)),
        viewModel.medications.map { it.name to it.startDate },
    )
  }

  @Test
  fun medicationAddedToAGivenDraftFollowsThePrescriptionDate() {
    val draft =
        PrescriptionDraft(
            prescribedOn = today,
            medications = listOf(MedicationDraft(name = "Ondansetron", startDate = today)),
        )
    val viewModel = viewModel(draft)
    viewModel.addMedication()

    viewModel.onPrescribedOnChange(today.minusDays(4))

    assertEquals(
        listOf(today, today.minusDays(4)),
        viewModel.medications.map { it.startDate },
    )
  }

  @Test
  fun stateSaysWhichStartDatesTheUserChose() {
    val viewModel = viewModelWith("Ondansetron", "Dexamethasone")
    assertEquals(listOf(false, false), viewModel.state.startDateChosen)

    viewModel.onStartDateChange(today.plusDays(2))
    assertEquals(listOf(false, true), viewModel.state.startDateChosen)

    viewModel.removeMedication(0)
    assertEquals(listOf(true), viewModel.state.startDateChosen)
  }

  @Test
  fun everyStartDateOfAGivenDraftCountsAsChosen() {
    val draft =
        PrescriptionDraft(
            prescribedOn = today,
            medications =
                listOf(
                    MedicationDraft(name = "Ondansetron", startDate = today),
                    MedicationDraft(name = "Dexamethasone", startDate = today),
                ),
        )
    val viewModel = viewModel(draft)
    assertEquals(listOf(true, true), viewModel.state.startDateChosen)

    viewModel.addMedication()
    assertEquals(listOf(true, true, false), viewModel.state.startDateChosen)
  }

  @Test
  fun stateBuiltFromADraftAloneCountsEveryStartDateAsChosen() {
    val draft =
        PrescriptionDraft(
            prescribedOn = today,
            medications =
                listOf(MedicationDraft(startDate = today), MedicationDraft(startDate = today)),
        )

    assertEquals(listOf(true, true), PrescriptionFormUiState(draft).startDateChosen)
  }

  @Test
  fun nameCountsAsTouchedOnceItIsEdited() {
    val viewModel = viewModel()
    assertEquals(listOf(false), viewModel.state.nameTouched)

    viewModel.onMedicationNameChange("O")

    assertEquals(listOf(true), viewModel.state.nameTouched)
  }

  @Test
  fun nameCountsAsTouchedOnceItsMedicationIsLeftForAnother() {
    val viewModel = viewModel()

    viewModel.addMedication()
    assertEquals(listOf(true, false), viewModel.state.nameTouched)

    viewModel.openMedication(0)
    assertEquals(listOf(true, true), viewModel.state.nameTouched)
  }

  @Test
  fun touchedNamesFollowTheirMedicationWhenAnotherIsRemoved() {
    val viewModel = viewModel()
    viewModel.addMedication()
    viewModel.addMedication()
    assertEquals(listOf(true, true, false), viewModel.state.nameTouched)

    viewModel.removeMedication(0)

    assertEquals(listOf(true, false), viewModel.state.nameTouched)
  }

  @Test
  fun everyNameOfAGivenDraftCountsAsTouched() {
    val draft =
        PrescriptionDraft(
            prescribedOn = today,
            medications =
                listOf(MedicationDraft(startDate = today), MedicationDraft(startDate = today)),
        )

    assertEquals(listOf(true, true), viewModel(draft).state.nameTouched)
    assertEquals(listOf(true, true), PrescriptionFormUiState(draft).nameTouched)
  }

  // ---------- Save enabled ----------

  @Test
  fun cannotSaveWithoutAMedicationName() {
    val viewModel = viewModel()
    assertFalse(viewModel.state.canSave)

    viewModel.onMedicationNameChange("   ")
    assertFalse(viewModel.state.canSave)

    viewModel.onMedicationNameChange("Ondansetron 8 mg")
    assertTrue(viewModel.state.canSave)

    viewModel.onMedicationNameChange("")
    assertFalse(viewModel.state.canSave)
  }

  @Test
  fun cannotSaveWithADurationOfZeroDaysOrOverTheMaximum() {
    val viewModel = viewModel()
    viewModel.onMedicationNameChange("Ondansetron 8 mg")

    viewModel.onDurationChange("0")
    assertFalse(viewModel.state.canSave)

    viewModel.onDurationChange((Medication.MAX_DURATION_DAYS + 1).toString())
    assertFalse(viewModel.state.canSave)

    viewModel.onDurationChange(Medication.MAX_DURATION_DAYS.toString())
    assertTrue(viewModel.state.canSave)
  }

  @Test
  fun cannotSaveWhileAnAddedMedicationHasNoName() {
    val viewModel = viewModelWith("Ondansetron")

    viewModel.addMedication()
    assertFalse(viewModel.state.canSave)

    viewModel.onMedicationNameChange("Dexamethasone")
    assertTrue(viewModel.state.canSave)
  }

  @Test
  fun stateSaysWhichMedicationsBlockSave() {
    val viewModel = viewModelWith("Ondansetron", "Dexamethasone", "Paracetamol")
    assertTrue(viewModel.state.invalidMedications.isEmpty())

    // No name for the first one, a duration of zero days for the third
    viewModel.openMedication(0)
    viewModel.onMedicationNameChange(" ")
    viewModel.openMedication(2)
    viewModel.onDurationChange("0")

    assertEquals(setOf(0, 2), viewModel.state.invalidMedications)
    assertFalse(viewModel.state.canSave)

    viewModel.onDurationChange("3")
    assertEquals(setOf(0), viewModel.state.invalidMedications)
  }

  @Test
  fun newEmptyMedicationBlocksSave() {
    val viewModel = viewModelWith("Ondansetron")

    viewModel.addMedication()

    assertEquals(setOf(1), viewModel.state.invalidMedications)
  }

  // ---------- Saving ----------

  @Test
  fun saveStoresAllTheMedications() = runTest {
    val viewModel = viewModelWith("Ondansetron", "Dexamethasone")

    viewModel.save()
    advanceUntilIdle()

    val saved = fakeMedications.prescriptionsOf(uid).single()
    assertEquals(listOf("Ondansetron", "Dexamethasone"), saved.medications.map { it.name })
    assertEquals(SavePhase.SAVED, viewModel.state.save)
  }

  @Test
  fun saveStoresThePrescriptionOfTheSignedInUser() = runTest {
    val viewModel = viewModel()
    viewModel.onPrescribedByChange(" Dr. Martin ")
    viewModel.onMedicationNameChange("Ondansetron 8 mg")
    viewModel.onDurationChange("5")

    viewModel.save()
    advanceUntilIdle()

    val saved = fakeMedications.prescriptionsOf(uid).single()
    assertEquals("Dr. Martin", saved.prescribedBy)
    assertEquals(today, saved.prescribedOn)
    assertEquals("Ondansetron 8 mg", saved.medications.single().name)
    assertEquals(today, saved.medications.single().startDate)
    assertEquals(5, saved.medications.single().durationDays)
    assertEquals(SavePhase.SAVED, viewModel.state.save)
    assertNull(viewModel.state.error)
  }

  @Test
  fun saveDoesNothingWhileTheFormIsInvalid() = runTest {
    val viewModel = viewModel()

    viewModel.save()
    advanceUntilIdle()

    assertTrue(fakeMedications.prescriptionsOf(uid).isEmpty())
    assertEquals(SavePhase.EDITING, viewModel.state.save)
    assertNull(viewModel.state.error)
  }

  @Test
  fun formIsSavingUntilThePrescriptionIsStored() = runTest {
    val gate = CompletableDeferred<Unit>()
    medications.gate = gate
    val viewModel = viewModel()
    viewModel.onMedicationNameChange("Ondansetron 8 mg")

    viewModel.save()
    advanceUntilIdle()

    assertEquals(SavePhase.SAVING, viewModel.state.save)
    assertFalse(viewModel.state.canSave)

    gate.complete(Unit)
    advanceUntilIdle()

    assertEquals(SavePhase.SAVED, viewModel.state.save)
  }

  /** Every change the user can make to the form. */
  private fun PrescriptionFormViewModel.editEverything() {
    onPrescribedByChange("Dr. House")
    onPrescribedOnChange(today.minusDays(9))
    onMedicationNameChange("Paracetamol")
    onDosageChange("2 tablets")
    onFrequencyChange("Daily")
    onStartDateChange(today.plusDays(9))
    onDurationChange("9")
    addMedication()
    removeMedication(0)
  }

  @Test
  fun editsAreIgnoredWhileSaving() = runTest {
    val gate = CompletableDeferred<Unit>()
    medications.gate = gate
    val viewModel = viewModelWith("Ondansetron", "Dexamethasone")
    viewModel.save()
    advanceUntilIdle()
    val saving = viewModel.state

    viewModel.editEverything()

    assertEquals(saving, viewModel.state)

    gate.complete(Unit)
    advanceUntilIdle()
    assertEquals(
        listOf("Ondansetron", "Dexamethasone"),
        fakeMedications.prescriptionsOf(uid).single().medications.map { it.name },
    )
  }

  @Test
  fun editsAreIgnoredOnceSaved() = runTest {
    val viewModel = viewModelWith("Ondansetron", "Dexamethasone")
    viewModel.save()
    advanceUntilIdle()
    val saved = viewModel.state
    assertEquals(SavePhase.SAVED, saved.save)

    viewModel.editEverything()

    assertEquals(saved, viewModel.state)
  }

  @Test
  fun editsWorkAgainAfterAFailedSave() = runTest {
    fakeMedications.writeError = IOException("disk full")
    val viewModel = viewModelWith("Ondansetron")
    viewModel.save()
    advanceUntilIdle()

    viewModel.onMedicationNameChange("Dexamethasone")

    assertEquals("Dexamethasone", viewModel.medication.name)
  }

  @Test
  fun savingTwiceStoresOnePrescription() = runTest {
    val gate = CompletableDeferred<Unit>()
    medications.gate = gate
    val viewModel = viewModel()
    viewModel.onMedicationNameChange("Ondansetron 8 mg")

    viewModel.save()
    viewModel.save()
    gate.complete(Unit)
    advanceUntilIdle()
    viewModel.save()
    advanceUntilIdle()

    assertEquals(1, fakeMedications.prescriptionsOf(uid).size)
  }

  @Test
  fun saveWhenNobodyIsSignedInShowsAnError() = runTest {
    auth.signOut()
    val viewModel = viewModel()
    viewModel.onMedicationNameChange("Ondansetron 8 mg")

    viewModel.save()
    advanceUntilIdle()

    assertEquals(PrescriptionFormError.NOT_SIGNED_IN, viewModel.state.error)
    assertEquals(SavePhase.EDITING, viewModel.state.save)
    assertTrue(fakeMedications.prescriptionsOf(uid).isEmpty())
  }

  @Test
  fun failedSaveShowsAnErrorAndCanBeTriedAgain() = runTest {
    fakeMedications.writeError = IOException("disk full")
    val viewModel = viewModel()
    viewModel.onMedicationNameChange("Ondansetron 8 mg")

    viewModel.save()
    advanceUntilIdle()

    assertEquals(PrescriptionFormError.SAVE_FAILED, viewModel.state.error)
    assertEquals(SavePhase.EDITING, viewModel.state.save)
    assertEquals("Ondansetron 8 mg", viewModel.medication.name)

    fakeMedications.writeError = null
    viewModel.save()
    advanceUntilIdle()

    assertEquals(SavePhase.SAVED, viewModel.state.save)
    assertNull(viewModel.state.error)
    assertEquals(1, fakeMedications.prescriptionsOf(uid).size)
  }

  @Test
  fun clearErrorRemovesTheError() = runTest {
    auth.signOut()
    val viewModel = viewModel()
    viewModel.onMedicationNameChange("Ondansetron 8 mg")
    viewModel.save()
    advanceUntilIdle()

    viewModel.clearError()

    assertNull(viewModel.state.error)
  }

  // ---------- Reviewing a scan ----------

  /** Two scanned medications, Ondansetron then Dexaméthasone, with [toCheck] marked. */
  private fun reviewing(vararg toCheck: ScannedField): PrescriptionFormViewModel {
    val draft =
        PrescriptionDraft(
            prescribedBy = "Dr. Martin",
            prescribedOn = today,
            medications =
                listOf(
                    MedicationDraft(name = "Ondansetron 8 mg", dosage = "1 cp", startDate = today),
                    MedicationDraft(name = "Dexaméthasone 4 mg", startDate = today),
                ),
        )
    return PrescriptionFormViewModel(
        auth,
        medications,
        clock = clock,
        scan = ScannedPrescription(draft, toCheck.toSet()),
    )
  }

  private fun of(position: Int, detail: MedicationDetail) =
      ScannedField.OfMedication(position, detail)

  @Test
  fun aScanStartsAReviewWithTheDetailsToCheck() {
    val viewModel = reviewing(ScannedField.PrescribedOn, of(1, MedicationDetail.FREQUENCY))

    assertTrue(viewModel.state.isScanned)
    assertEquals(
        setOf(ScannedField.PrescribedOn, of(1, MedicationDetail.FREQUENCY)),
        viewModel.state.toCheck,
    )
    assertEquals("Dr. Martin", viewModel.state.draft.prescribedBy)
    assertEquals(2, viewModel.medications.size)
    // Details to check don't block saving: the patient may find them right
    assertTrue(viewModel.state.canSave)
  }

  @Test
  fun aFormNotFromAScanHasNothingToCheck() {
    val viewModel = viewModel()

    assertFalse(viewModel.state.isScanned)
    assertTrue(viewModel.state.toCheck.isEmpty())
    assertEquals(0, viewModel.state.leftOut)
    assertTrue(viewModel.state.dateFound)
  }

  @Test
  fun theMedicationsTheScanLeftOutAreKeptForTheNotice() {
    val draft =
        PrescriptionDraft(
            prescribedOn = today,
            medications = listOf(MedicationDraft(name = "Ondansetron 8 mg", startDate = today)),
        )

    val viewModel =
        PrescriptionFormViewModel(
            auth,
            medications,
            clock = clock,
            scan = ScannedPrescription(draft, emptySet(), leftOut = 5),
        )

    assertEquals(5, viewModel.state.leftOut)
  }

  @Test
  fun aScanWithoutDateIsKeptForTheReview() {
    val draft =
        PrescriptionDraft(
            prescribedOn = today,
            medications = listOf(MedicationDraft(name = "Ondansetron 8 mg", startDate = today)),
        )

    val viewModel =
        PrescriptionFormViewModel(
            auth,
            medications,
            clock = clock,
            scan = ScannedPrescription(draft, setOf(ScannedField.PrescribedOn), dateFound = false),
        )

    assertFalse(viewModel.state.dateFound)
  }

  @Test
  fun editingADetailToCheckMeansItIsChecked() {
    val viewModel =
        reviewing(
            ScannedField.PrescribedBy,
            ScannedField.PrescribedOn,
            of(0, MedicationDetail.NAME),
            of(0, MedicationDetail.DOSAGE),
            of(0, MedicationDetail.FREQUENCY),
            of(0, MedicationDetail.DURATION),
        )

    viewModel.onPrescribedByChange("Dr. Martine")
    viewModel.onPrescribedOnChange(today.minusDays(1))
    viewModel.onMedicationNameChange("Ondansétron 8 mg")
    viewModel.onDosageChange("1 comprimé")
    viewModel.onFrequencyChange("2x/jour")
    viewModel.onDurationChange("5")

    assertTrue(viewModel.state.toCheck.isEmpty())
  }

  @Test
  fun editingOneDetailLeavesTheOthersToCheck() {
    val viewModel =
        reviewing(
            ScannedField.PrescribedOn,
            of(0, MedicationDetail.DOSAGE),
            of(0, MedicationDetail.FREQUENCY),
            of(1, MedicationDetail.DOSAGE),
        )

    // The first medication is open: its dosage is checked, not the second medication's
    viewModel.onDosageChange("1 comprimé")

    assertEquals(
        setOf(
            ScannedField.PrescribedOn,
            of(0, MedicationDetail.FREQUENCY),
            of(1, MedicationDetail.DOSAGE),
        ),
        viewModel.state.toCheck,
    )
  }

  @Test
  fun startDateIsNotADetailToCheck() {
    val viewModel = reviewing(of(0, MedicationDetail.DURATION))

    viewModel.onStartDateChange(today.plusDays(1))

    assertEquals(setOf(of(0, MedicationDetail.DURATION)), viewModel.state.toCheck)
  }

  @Test
  fun removingAMedicationDropsItsDetailsToCheckAndMovesTheNextOnesUp() {
    val viewModel =
        reviewing(
            ScannedField.PrescribedBy,
            of(0, MedicationDetail.NAME),
            of(1, MedicationDetail.FREQUENCY),
        )
    viewModel.addMedication()

    viewModel.removeMedication(0)

    // Dexaméthasone is now first: its frequency is still to check, now at position 0
    assertEquals("Dexaméthasone 4 mg", viewModel.medications[0].name)
    assertEquals(
        setOf(ScannedField.PrescribedBy, of(0, MedicationDetail.FREQUENCY)),
        viewModel.state.toCheck,
    )
  }

  @Test
  fun removingALaterMedicationKeepsTheEarlierDetailsToCheck() {
    val viewModel = reviewing(of(0, MedicationDetail.NAME), of(1, MedicationDetail.DOSAGE))

    viewModel.removeMedication(1)

    assertEquals(setOf(of(0, MedicationDetail.NAME)), viewModel.state.toCheck)
  }

  @Test
  fun openingAnotherMedicationKeepsTheDetailsToCheck() {
    val viewModel = reviewing(of(0, MedicationDetail.NAME), of(1, MedicationDetail.DOSAGE))

    viewModel.openMedication(1)

    assertEquals(
        setOf(of(0, MedicationDetail.NAME), of(1, MedicationDetail.DOSAGE)),
        viewModel.state.toCheck,
    )
  }

  @Test
  fun aReviewWithDetailsToCheckIsSavedOnlyOnSave() = runTest {
    val viewModel = reviewing(ScannedField.PrescribedOn, of(1, MedicationDetail.DOSAGE))
    advanceUntilIdle()
    assertTrue(fakeMedications.prescriptionsOf(uid).isEmpty())

    viewModel.save()
    advanceUntilIdle()

    val saved = fakeMedications.prescriptionsOf(uid).single()
    assertEquals(
        listOf("Ondansetron 8 mg", "Dexaméthasone 4 mg"),
        saved.medications.map { it.name },
    )
  }

  @Test
  fun anAddedMedicationHasNothingToCheck() {
    val viewModel = reviewing(of(1, MedicationDetail.NAME))

    viewModel.addMedication()
    viewModel.onMedicationNameChange("Paracétamol 1 g")

    assertEquals(setOf(of(1, MedicationDetail.NAME)), viewModel.state.toCheck)
  }

  // ---------- Editing a saved prescription ----------

  private val saved =
      Prescription(
          id = "presc-1",
          prescribedBy = "Dr. Martin",
          prescribedOn = today.minusDays(3),
          medications =
              listOf(
                  Medication(
                      id = "med-1",
                      prescriptionId = "presc-1",
                      name = "Ondansetron 8 mg",
                      dosage = "1 tablet",
                      frequency = "Twice a day",
                      startDate = today.minusDays(3),
                      durationDays = 5,
                  ),
                  Medication(
                      id = "med-2",
                      prescriptionId = "presc-1",
                      name = "Dexamethasone",
                      startDate = today.minusDays(2),
                  ),
              ),
          createdAt = Instant.parse("2026-10-05T08:00:00Z"),
      )

  /** A form opened to edit the prescription [id], not loaded yet. */
  private fun editViewModel(id: String = saved.id) =
      PrescriptionFormViewModel(auth, medications, clock = clock, prescriptionId = id)

  /** A form opened to edit [saved], loaded. */
  private fun TestScope.loadedEditViewModel(): PrescriptionFormViewModel {
    fakeMedications.seed(uid, saved)
    return editViewModel().also { advanceUntilIdle() }
  }

  @Test
  fun newFormIsReadyAndNotEditing() = runTest {
    // A new prescription only reads the saved ones to compare with: a failing read changes nothing
    fakeMedications.readError = IOException("unavailable")

    val viewModel = viewModel()
    advanceUntilIdle()

    assertEquals(PrescriptionFormLoad.READY, viewModel.state.load)
    assertFalse(viewModel.state.isEditing)
    assertEquals(PrescriptionFormLoad.READY, PrescriptionFormUiState(viewModel.state.draft).load)
  }

  @Test
  fun formGivenOnlyARepositoryReadsAndWritesThroughIt() = runTest {
    fakeMedications.seed(uid, saved)
    // No use case given: it must default to the same repository, never to the production one
    val viewModel =
        PrescriptionFormViewModel(
            auth,
            medicationRepository = fakeMedications,
            clock = clock,
            prescriptionId = saved.id,
        )
    advanceUntilIdle()
    viewModel.onPrescribedByChange("Dr. House")

    viewModel.save()
    advanceUntilIdle()

    assertEquals(SavePhase.SAVED, viewModel.state.save)
    assertEquals("Dr. House", fakeMedications.prescriptionsOf(uid).single().prescribedBy)
  }

  @Test
  fun editFormIsLoadingUntilThePrescriptionIsRead() = runTest {
    fakeMedications.seed(uid, saved)

    val viewModel = editViewModel()

    assertEquals(PrescriptionFormLoad.LOADING, viewModel.state.load)
    assertTrue(viewModel.state.isEditing)
    assertFalse(viewModel.state.canSave)

    advanceUntilIdle()

    assertEquals(PrescriptionFormLoad.READY, viewModel.state.load)
    assertTrue(viewModel.state.isEditing)
  }

  @Test
  fun nothingCanBeEditedOrSavedWhileLoading() = runTest {
    fakeMedications.seed(uid, saved)
    val viewModel = editViewModel()
    val loading = viewModel.state

    viewModel.editEverything()
    viewModel.save()

    assertEquals(loading, viewModel.state)

    advanceUntilIdle()
    assertEquals(saved.toDraft(), viewModel.state.draft)
    assertEquals(listOf(saved), fakeMedications.prescriptionsOf(uid))
  }

  @Test
  fun editFormIsPrefilledWithTheSavedPrescription() = runTest {
    val viewModel = loadedEditViewModel()

    assertEquals(saved.toDraft(), viewModel.state.draft)
    assertEquals(listOf("med-1", "med-2"), viewModel.medications.map { it.id })
    assertEquals(0, viewModel.state.openMedication)
    assertTrue(viewModel.state.canSave)
    assertTrue(viewModel.state.invalidMedications.isEmpty())
    assertNotEquals(SavePhase.SAVED, viewModel.state.save)
    assertNull(viewModel.state.error)
  }

  @Test
  fun savedStartDatesCountAsChosenAndSavedNamesAsTouched() = runTest {
    val viewModel = loadedEditViewModel()
    assertEquals(listOf(true, true), viewModel.state.startDateChosen)
    assertEquals(listOf(true, true), viewModel.state.nameTouched)

    viewModel.onPrescribedOnChange(today.minusDays(9))

    assertEquals(
        listOf(today.minusDays(3), today.minusDays(2)),
        viewModel.medications.map { it.startDate },
    )
  }

  @Test
  fun prescriptionThatDoesNotExistIsNotFound() = runTest {
    fakeMedications.seed(uid, saved)

    val viewModel = editViewModel("unknown")
    advanceUntilIdle()

    assertEquals(PrescriptionFormLoad.NOT_FOUND, viewModel.state.load)
    assertTrue(viewModel.state.isEditing)
    assertFalse(viewModel.state.canSave)
    assertNull(viewModel.state.error)
  }

  @Test
  fun prescriptionOfAnotherUserIsNotFound() = runTest {
    fakeMedications.seed("patient-2", saved)

    val viewModel = editViewModel()
    advanceUntilIdle()

    assertEquals(PrescriptionFormLoad.NOT_FOUND, viewModel.state.load)
  }

  @Test
  fun failureToLoadIsReportedAsALoadFailure() = runTest {
    fakeMedications.seed(uid, saved)
    fakeMedications.readError = IOException("unavailable")

    val viewModel = editViewModel()
    advanceUntilIdle()

    assertEquals(PrescriptionFormLoad.FAILED, viewModel.state.load)
    assertTrue(viewModel.state.isEditing)
    assertFalse(viewModel.state.canSave)
    // Not a failed save
    assertNull(viewModel.state.error)
  }

  @Test
  fun nothingIsLoadedWhenNobodyIsSignedIn() = runTest {
    fakeMedications.seed(uid, saved)
    auth.signOut()

    val viewModel = editViewModel()
    advanceUntilIdle()

    assertEquals(PrescriptionFormLoad.NOT_SIGNED_IN, viewModel.state.load)
    assertFalse(viewModel.state.canSave)
  }

  @Test
  fun nothingCanBeEditedOrSavedWhenThePrescriptionIsNotLoaded() = runTest {
    val viewModel = editViewModel("unknown")
    advanceUntilIdle()
    val notFound = viewModel.state

    viewModel.editEverything()
    viewModel.save()
    advanceUntilIdle()

    assertEquals(notFound, viewModel.state)
    assertTrue(fakeMedications.prescriptionsOf(uid).isEmpty())
  }

  @Test
  fun editFormValidatesLikeANewOne() = runTest {
    val viewModel = loadedEditViewModel()
    val tooLong = "a".repeat(200)

    // Text is cut to the same limits
    viewModel.onPrescribedByChange(tooLong)
    viewModel.onMedicationNameChange(tooLong)
    assertEquals(Prescription.MAX_PRESCRIBED_BY_LENGTH, viewModel.state.draft.prescribedBy.length)
    assertEquals(Medication.MAX_TEXT_LENGTH, viewModel.medication.name.length)
    assertTrue(viewModel.state.canSave)

    // A name is required
    viewModel.onMedicationNameChange("  ")
    assertFalse(viewModel.state.canSave)
    assertEquals(setOf(0), viewModel.state.invalidMedications)
    viewModel.onMedicationNameChange("Ondansetron")

    // Same duration limits
    viewModel.onDurationChange("0")
    assertFalse(viewModel.state.canSave)
    viewModel.onDurationChange((Medication.MAX_DURATION_DAYS + 1).toString())
    assertFalse(viewModel.state.canSave)
    viewModel.onDurationChange(Medication.MAX_DURATION_DAYS.toString())
    assertTrue(viewModel.state.canSave)

    // An added medication needs a name, and at least one medication stays
    viewModel.addMedication()
    assertEquals(setOf(2), viewModel.state.invalidMedications)
    assertFalse(viewModel.state.canSave)
    viewModel.removeMedication(2)
    viewModel.removeMedication(1)
    viewModel.removeMedication(0)
    assertEquals(1, viewModel.medications.size)
    assertFalse(viewModel.state.canRemoveMedication)
  }

  @Test
  fun editFormWithAnInvalidDraftSavesNothing() = runTest {
    val viewModel = loadedEditViewModel()
    viewModel.onMedicationNameChange("")

    viewModel.save()
    advanceUntilIdle()

    assertEquals(listOf(saved), fakeMedications.prescriptionsOf(uid))
    assertNotEquals(SavePhase.SAVED, viewModel.state.save)
  }

  @Test
  fun saveUpdatesThePrescriptionInsteadOfAddingOne() = runTest {
    val viewModel = loadedEditViewModel()
    viewModel.onPrescribedByChange(" Dr. House ")
    viewModel.onPrescribedOnChange(today.minusDays(1))
    viewModel.onDosageChange("2 tablets")

    viewModel.save()
    advanceUntilIdle()

    val expected =
        saved.copy(
            prescribedBy = "Dr. House",
            prescribedOn = today.minusDays(1),
            medications =
                listOf(saved.medications[0].copy(dosage = "2 tablets"), saved.medications[1]),
        )
    assertEquals(listOf(expected), fakeMedications.prescriptionsOf(uid))
    assertEquals(SavePhase.SAVED, viewModel.state.save)
    assertNull(viewModel.state.error)
  }

  @Test
  fun saveKeepsTheSavedMedicationsAddsTheNewOnesAndRemovesTheOthers() = runTest {
    val viewModel = loadedEditViewModel()
    viewModel.removeMedication(0)
    viewModel.addMedication()
    viewModel.onMedicationNameChange("Paracetamol")

    viewModel.save()
    advanceUntilIdle()

    val updated = fakeMedications.prescriptionsOf(uid).single()
    assertEquals(saved.id, updated.id)
    assertEquals(listOf("Dexamethasone", "Paracetamol"), updated.medications.map { it.name })
    assertEquals(saved.medications[1], updated.medications[0])
    assertFalse(updated.medications[1].id in listOf("med-1", "med-2", saved.id))
    assertEquals(saved.id, updated.medications[1].prescriptionId)
  }

  @Test
  fun failedUpdateShowsAnErrorAndCanBeTriedAgain() = runTest {
    val viewModel = loadedEditViewModel()
    viewModel.onPrescribedByChange("Dr. House")
    fakeMedications.writeError = IOException("disk full")

    viewModel.save()
    advanceUntilIdle()

    assertEquals(PrescriptionFormError.SAVE_FAILED, viewModel.state.error)
    assertEquals(PrescriptionFormLoad.READY, viewModel.state.load)
    assertEquals(SavePhase.EDITING, viewModel.state.save)
    assertEquals("Dr. House", viewModel.state.draft.prescribedBy)
    assertEquals(listOf(saved), fakeMedications.prescriptionsOf(uid))

    fakeMedications.writeError = null
    viewModel.save()
    advanceUntilIdle()

    assertEquals(SavePhase.SAVED, viewModel.state.save)
    assertNull(viewModel.state.error)
    assertEquals(
        listOf(saved.copy(prescribedBy = "Dr. House")),
        fakeMedications.prescriptionsOf(uid),
    )
  }

  @Test
  fun updateWhenNobodyIsSignedInAnymoreShowsAnError() = runTest {
    val viewModel = loadedEditViewModel()
    auth.signOut()

    viewModel.save()
    advanceUntilIdle()

    assertEquals(PrescriptionFormError.NOT_SIGNED_IN, viewModel.state.error)
    assertNotEquals(SavePhase.SAVED, viewModel.state.save)
    assertEquals(listOf(saved), fakeMedications.prescriptionsOf(uid))
  }

  @Test
  fun prescriptionDeletedBeforeSavingIsNotSavedAndNoLongerFound() = runTest {
    val viewModel = loadedEditViewModel()
    viewModel.onPrescribedByChange("Dr. House")
    // Deleted from the detail screen of another device while the form is open
    fakeMedications.deletePrescription(uid, saved.id)

    viewModel.save()
    advanceUntilIdle()

    assertEquals(SavePhase.EDITING, viewModel.state.save)
    assertEquals(PrescriptionFormLoad.NOT_FOUND, viewModel.state.load)
    assertFalse(viewModel.state.canSave)
    assertNull(viewModel.state.error)
    assertTrue(fakeMedications.prescriptionsOf(uid).isEmpty())
  }

  @Test
  fun failureToCheckThePrescriptionBeforeSavingIsAFailedSave() = runTest {
    val viewModel = loadedEditViewModel()
    viewModel.onPrescribedByChange("Dr. House")
    fakeMedications.readError = IOException("unavailable")

    viewModel.save()
    advanceUntilIdle()

    assertEquals(PrescriptionFormError.SAVE_FAILED, viewModel.state.error)
    assertEquals(PrescriptionFormLoad.READY, viewModel.state.load)
    assertNotEquals(SavePhase.SAVED, viewModel.state.save)
    assertEquals(listOf(saved), fakeMedications.prescriptionsOf(uid))
  }

  // ---------- Following the saved prescription ----------

  @Test
  fun prescriptionThatArrivesLaterFillsTheFormByItself() = runTest {
    // Offline on a device that has never loaded it: not found until the connection comes back
    val viewModel = editViewModel()
    advanceUntilIdle()
    assertEquals(PrescriptionFormLoad.NOT_FOUND, viewModel.state.load)

    fakeMedications.seed(uid, saved)
    advanceUntilIdle()

    assertEquals(PrescriptionFormLoad.READY, viewModel.state.load)
    assertTrue(viewModel.state.isEditing)
    assertEquals(saved.toDraft(), viewModel.state.draft)
    assertTrue(viewModel.state.canSave)
  }

  @Test
  fun prescriptionDeletedWhileCorrectingIsNoLongerFoundRightAway() = runTest {
    val viewModel = loadedEditViewModel()
    viewModel.onPrescribedByChange("Dr. House")

    // Deleted from another device while the form is open
    fakeMedications.deletePrescription(uid, saved.id)
    advanceUntilIdle()

    assertEquals(PrescriptionFormLoad.NOT_FOUND, viewModel.state.load)
    assertFalse(viewModel.state.canSave)
    assertNotEquals(SavePhase.SAVED, viewModel.state.save)
    assertNull(viewModel.state.error)
  }

  @Test
  fun changeMadeElsewhereRefreshesAFormTheUserHasNotTouched() = runTest {
    val viewModel = loadedEditViewModel()
    val changed = saved.copy(prescribedBy = "Dr. Leroy", medications = saved.medications.take(1))

    fakeMedications.updatePrescription(uid, changed)
    advanceUntilIdle()

    assertEquals(PrescriptionFormLoad.READY, viewModel.state.load)
    assertEquals(changed.toDraft(), viewModel.state.draft)
    assertEquals(listOf(true), viewModel.state.nameTouched)
  }

  @Test
  fun changeMadeElsewhereDoesNotReplaceWhatTheUserIsCorrecting() = runTest {
    val viewModel = loadedEditViewModel()
    viewModel.onPrescribedByChange("Dr. House")
    val corrected = viewModel.state

    fakeMedications.updatePrescription(uid, saved.copy(prescribedBy = "Dr. Leroy"))
    advanceUntilIdle()

    assertEquals(corrected, viewModel.state)
  }

  @Test
  fun lookingAtAnotherMedicationDoesNotCountAsCorrecting() = runTest {
    val viewModel = loadedEditViewModel()
    viewModel.openMedication(1)
    val changed = saved.copy(prescribedBy = "Dr. Leroy")

    fakeMedications.updatePrescription(uid, changed)
    advanceUntilIdle()

    assertEquals(changed.toDraft(), viewModel.state.draft)
  }

  @Test
  fun samePrescriptionEmittedAgainKeepsTheMedicationTheUserOpened() = runTest {
    val viewModel = loadedEditViewModel()
    viewModel.openMedication(1)
    val opened = viewModel.state

    // Only the save time changes, e.g. once the server confirms the prescription
    fakeMedications.seed(uid, saved.copy(createdAt = saved.createdAt!!.plusSeconds(60)))
    advanceUntilIdle()

    assertEquals(opened, viewModel.state)
  }

  @Test
  fun prescriptionThatComesBackAfterADeletionStartsFromWhatIsSaved() = runTest {
    val viewModel = loadedEditViewModel()
    viewModel.onPrescribedByChange("Dr. House")
    fakeMedications.deletePrescription(uid, saved.id)
    advanceUntilIdle()
    val restored = saved.copy(prescribedBy = "Dr. Leroy")

    fakeMedications.seed(uid, restored)
    advanceUntilIdle()

    // What was typed before the deletion is gone
    assertEquals(PrescriptionFormLoad.READY, viewModel.state.load)
    assertEquals(restored.toDraft(), viewModel.state.draft)

    // The user hasn't changed the restored prescription: a change made elsewhere shows again
    val changedAgain = restored.copy(prescribedBy = "Dr. Grey")
    fakeMedications.updatePrescription(uid, changedAgain)
    advanceUntilIdle()
    assertEquals(changedAgain.toDraft(), viewModel.state.draft)
  }

  @Test
  fun savedFormKeepsWhatWasSavedWhenItsOwnSaveIsEmitted() = runTest {
    val viewModel = loadedEditViewModel()
    viewModel.onPrescribedByChange("Dr. House")

    viewModel.save()
    advanceUntilIdle()

    assertEquals(SavePhase.SAVED, viewModel.state.save)
    assertEquals(PrescriptionFormLoad.READY, viewModel.state.load)
    assertEquals("Dr. House", viewModel.state.draft.prescribedBy)
  }

  @Test
  fun savedFormIgnoresWhatHappensToThePrescriptionAfterwards() = runTest {
    // Untouched, so only the guard on a saved form keeps the next values out
    val viewModel = loadedEditViewModel()
    viewModel.save()
    advanceUntilIdle()
    val done = viewModel.state
    assertEquals(SavePhase.SAVED, done.save)

    fakeMedications.updatePrescription(uid, saved.copy(prescribedBy = "Dr. Leroy"))
    advanceUntilIdle()
    fakeMedications.deletePrescription(uid, saved.id)
    advanceUntilIdle()

    assertEquals(done, viewModel.state)
  }

  @Test
  fun prescriptionDeletedWhileSavingIsNotReportedAsSaved() = runTest {
    val viewModel = loadedEditViewModel()
    viewModel.onPrescribedByChange("Dr. House")
    val gate = CompletableDeferred<Unit>()
    medications.gate = gate
    viewModel.save()
    // The use case has checked that the prescription exists and is about to write
    advanceUntilIdle()

    fakeMedications.deletePrescription(uid, saved.id)
    advanceUntilIdle()
    gate.complete(Unit)
    advanceUntilIdle()

    assertEquals(SavePhase.EDITING, viewModel.state.save)
    assertEquals(PrescriptionFormLoad.NOT_FOUND, viewModel.state.load)
    assertTrue(fakeMedications.prescriptionsOf(uid).isEmpty())
  }

  @Test
  fun changeMadeElsewhereWhileSavingKeepsShowingWhatIsSaved() = runTest {
    // Untouched, so without the guard on saving the change would refresh the form
    val viewModel = loadedEditViewModel()
    val gate = CompletableDeferred<Unit>()
    medications.gate = gate
    viewModel.save()
    advanceUntilIdle()
    val saving = viewModel.state
    assertEquals(SavePhase.SAVING, saving.save)

    fakeMedications.updatePrescription(uid, saved.copy(prescribedBy = "Dr. Leroy"))
    advanceUntilIdle()

    assertEquals(saving, viewModel.state)

    gate.complete(Unit)
    advanceUntilIdle()

    // The last save wins: this one reached the repository after the other device's
    assertEquals(SavePhase.SAVED, viewModel.state.save)
    assertEquals("Dr. Martin", fakeMedications.prescriptionsOf(uid).single().prescribedBy)
  }

  @Test
  fun correctionCannotBeChangedWhileItIsSaving() = runTest {
    val viewModel = loadedEditViewModel()
    viewModel.onPrescribedByChange("Dr. House")
    val gate = CompletableDeferred<Unit>()
    medications.gate = gate
    viewModel.save()
    advanceUntilIdle()
    val saving = viewModel.state

    viewModel.editEverything()

    assertEquals(saving, viewModel.state)
    gate.complete(Unit)
    advanceUntilIdle()
    assertEquals("Dr. House", fakeMedications.prescriptionsOf(uid).single().prescribedBy)
  }

  @Test
  fun changeMadeElsewhereKeepsAFailedSaveToShow() = runTest {
    val viewModel = loadedEditViewModel()
    fakeMedications.writeError = IOException("disk full")
    viewModel.save()
    advanceUntilIdle()
    assertEquals(PrescriptionFormError.SAVE_FAILED, viewModel.state.error)
    fakeMedications.writeError = null
    val changed = saved.copy(prescribedBy = "Dr. Leroy")

    fakeMedications.seed(uid, changed)
    advanceUntilIdle()

    assertEquals(changed.toDraft(), viewModel.state.draft)
    assertEquals(PrescriptionFormError.SAVE_FAILED, viewModel.state.error)
  }

  @Test
  fun correctionUndoneByTheUserFollowsChangesMadeElsewhereAgain() = runTest {
    val viewModel = loadedEditViewModel()
    // Typed then erased: the form shows what is saved again, so there is nothing to lose
    viewModel.onPrescribedByChange("Dr. MartinX")
    viewModel.onPrescribedByChange("Dr. Martin")
    val changed = saved.copy(prescribedBy = "Dr. Leroy")

    fakeMedications.updatePrescription(uid, changed)
    advanceUntilIdle()

    assertEquals(changed.toDraft(), viewModel.state.draft)
  }

  @Test
  fun readFailureWhileCorrectingIsReportedAsALoadFailure() = runTest {
    val viewModel = loadedEditViewModel()
    viewModel.onPrescribedByChange("Dr. House")

    fakeMedications.failRunningReads(IOException("permission lost"))
    advanceUntilIdle()

    assertEquals(PrescriptionFormLoad.FAILED, viewModel.state.load)
    assertFalse(viewModel.state.canSave)
  }

  // ---------- Loading again ----------

  @Test
  fun loadAfterAFailureReadsThePrescriptionAgain() = runTest {
    fakeMedications.seed(uid, saved)
    fakeMedications.readError = IOException("unavailable")
    val viewModel = editViewModel()
    advanceUntilIdle()
    fakeMedications.readError = null

    viewModel.load()

    assertEquals(PrescriptionFormLoad.LOADING, viewModel.state.load)

    advanceUntilIdle()

    assertEquals(PrescriptionFormLoad.READY, viewModel.state.load)
    assertTrue(viewModel.state.isEditing)
    assertEquals(saved.toDraft(), viewModel.state.draft)
    assertTrue(viewModel.state.canSave)
  }

  @Test
  fun loadAfterAFailureCanFailAgain() = runTest {
    fakeMedications.readError = IOException("unavailable")
    val viewModel = editViewModel()
    advanceUntilIdle()

    viewModel.load()
    advanceUntilIdle()

    assertEquals(PrescriptionFormLoad.FAILED, viewModel.state.load)
  }

  @Test
  fun loadAfterAFailureWhileCorrectingStartsFromWhatIsSaved() = runTest {
    val viewModel = loadedEditViewModel()
    viewModel.onPrescribedByChange("Dr. House")
    fakeMedications.failRunningReads(IOException("permission lost"))
    advanceUntilIdle()

    viewModel.load()
    advanceUntilIdle()

    assertEquals(PrescriptionFormLoad.READY, viewModel.state.load)
    assertEquals(saved.toDraft(), viewModel.state.draft)
  }

  @Test
  fun loadAfterNotFoundFindsThePrescriptionOnceItExists() = runTest {
    val viewModel = editViewModel()
    advanceUntilIdle()
    assertEquals(PrescriptionFormLoad.NOT_FOUND, viewModel.state.load)
    fakeMedications.seed(uid, saved)

    viewModel.load()
    advanceUntilIdle()

    assertEquals(PrescriptionFormLoad.READY, viewModel.state.load)
    assertEquals(saved.toDraft(), viewModel.state.draft)
  }

  @Test
  fun loadAfterSigningInAgainReadsThePrescription() = runTest {
    fakeMedications.seed(uid, saved)
    auth.signOut()
    val viewModel = editViewModel()
    advanceUntilIdle()
    auth.signInWithGoogle("token")

    viewModel.load()
    advanceUntilIdle()

    assertEquals(PrescriptionFormLoad.READY, viewModel.state.load)
    assertEquals(saved.toDraft(), viewModel.state.draft)
  }

  @Test
  fun loadWhileLoadingReadsThePrescriptionOnce() = runTest {
    fakeMedications.seed(uid, saved)
    val viewModel = editViewModel()

    viewModel.load()
    viewModel.load()
    advanceUntilIdle()

    assertEquals(PrescriptionFormLoad.READY, viewModel.state.load)
    assertEquals(saved.toDraft(), viewModel.state.draft)
    assertEquals(1, fakeMedications.prescriptionObservers)
  }

  @Test
  fun loadKeepsWhatTheUserIsCorrecting() = runTest {
    val viewModel = loadedEditViewModel()
    viewModel.onPrescribedByChange("Dr. House")
    val corrected = viewModel.state

    viewModel.load()
    advanceUntilIdle()

    assertEquals(corrected, viewModel.state)
  }

  @Test
  fun loadDoesNothingForANewPrescription() = runTest {
    fakeMedications.readError = IOException("unavailable")
    val viewModel = viewModelWith("Ondansetron")
    val typed = viewModel.state

    viewModel.load()
    advanceUntilIdle()

    assertEquals(typed, viewModel.state)
    assertFalse(viewModel.state.isEditing)
  }

  // ---------- A prescription already saved ----------

  /** A new draft like [saved] (same prescriber and medications), dated [on]: new, so no IDs. */
  private fun draftLikeSaved(on: LocalDate = saved.prescribedOn) =
      saved.toDraft().let { draft ->
        draft.copy(prescribedOn = on, medications = draft.medications.map { it.copy(id = null) })
      }

  /** A new form filled in like [saved], dated [on]. */
  private fun TestScope.likeSaved(on: LocalDate = saved.prescribedOn): PrescriptionFormViewModel {
    fakeMedications.seed(uid, saved)
    return viewModel(draftLikeSaved(on)).also { advanceUntilIdle() }
  }

  @Test
  fun savingAPrescriptionAlreadySaved_asksFirst_andKeepEditingSavesNothing() = runTest {
    val viewModel = likeSaved()

    viewModel.save()
    advanceUntilIdle()
    assertEquals(saved, viewModel.state.alreadySaved)
    assertNotEquals(SavePhase.SAVING, viewModel.state.save)

    viewModel.keepEditing()
    advanceUntilIdle()
    assertNull(viewModel.state.alreadySaved)
    assertNotEquals(SavePhase.SAVED, viewModel.state.save)
    assertEquals(listOf(saved), fakeMedications.prescriptionsOf(uid))
  }

  @Test
  fun saveAnyway_savesItASecondTime() = runTest {
    val viewModel = likeSaved()
    viewModel.save()
    advanceUntilIdle()

    viewModel.saveAnyway()
    advanceUntilIdle()

    assertEquals(SavePhase.SAVED, viewModel.state.save)
    assertNull(viewModel.state.alreadySaved)
    assertEquals(2, fakeMedications.prescriptionsOf(uid).size)
  }

  @Test
  fun saveAnywayOrKeepEditing_doNothingUnlessAsked() = runTest {
    val viewModel = likeSaved()
    viewModel.saveAnyway()
    viewModel.keepEditing()
    advanceUntilIdle()
    assertNotEquals(SavePhase.SAVED, viewModel.state.save)
    assertEquals(listOf(saved), fakeMedications.prescriptionsOf(uid))
  }

  @Test
  fun theSameMedicationsOnAnotherDate_lookLikeARenewal_andSaveWithoutAsking() = runTest {
    val viewModel = likeSaved(on = today)
    assertEquals(saved, viewModel.state.renewalOf)

    viewModel.save()
    advanceUntilIdle()
    assertNull(viewModel.state.alreadySaved)
    assertEquals(SavePhase.SAVED, viewModel.state.save)
  }

  @Test
  fun theRenewalNoticeFollowsTheForm() = runTest {
    val viewModel = likeSaved(on = today)
    // Another medication: no longer the same ones
    viewModel.openMedication(0)
    viewModel.onMedicationNameChange("Paracétamol 500 mg")
    assertNull(viewModel.state.renewalOf)
    // Back to the saved one
    viewModel.onMedicationNameChange("ondansetron 8mg")
    assertEquals(saved, viewModel.state.renewalOf)
    // Its date: the same prescription, which Save asks about instead
    viewModel.onPrescribedOnChange(saved.prescribedOn)
    assertNull(viewModel.state.renewalOf)
  }

  @Test
  fun aPrescriptionSavedMeanwhile_isComparedToo() = runTest {
    val viewModel = viewModel(draftLikeSaved())
    advanceUntilIdle()
    assertNull(viewModel.state.renewalOf)

    // Saved from another device while the form is open
    fakeMedications.seed(uid, saved.copy(prescribedOn = today.minusDays(30)))
    advanceUntilIdle()

    assertEquals(today.minusDays(30), viewModel.state.renewalOf?.prescribedOn)
  }

  @Test
  fun theSamePrescriptionSavedMeanwhile_isAskedAboutToo() = runTest {
    val viewModel = viewModel(draftLikeSaved())
    advanceUntilIdle()

    // Saved from another device while the form is open
    fakeMedications.seed(uid, saved)
    advanceUntilIdle()
    viewModel.save()
    advanceUntilIdle()

    assertEquals(saved, viewModel.state.alreadySaved)
  }

  @Test
  fun aPrescriptionThePatientRejected_isNeitherTheSameNorARenewal() = runTest {
    // Rejected, it shows nowhere: the patient adding the same one is told nothing about it
    val rejected =
        saved.copy(
            addedBy = "sam",
            addedByName = "Sam",
            confirmation = PrescriptionConfirmation.REJECTED,
        )
    for (on in listOf(saved.prescribedOn, saved.prescribedOn.plusDays(7))) {
      fakeMedications = FakeMedicationRepository()
      medications = GatedMedicationRepository(fakeMedications)
      fakeMedications.seed(uid, rejected)
      val viewModel = viewModel(draftLikeSaved(on)).also { advanceUntilIdle() }
      assertNull(viewModel.state.renewalOf)

      viewModel.save()
      advanceUntilIdle()

      assertNull(viewModel.state.alreadySaved)
      assertEquals(SavePhase.SAVED, viewModel.state.save)
    }
  }

  @Test
  fun correctingASavedPrescription_isNeverComparedWithIt() = runTest {
    // Even with an identical copy saved too: corrections aren't compared
    fakeMedications.seed(uid, saved.copy(id = "presc-2"))
    val viewModel = loadedEditViewModel()
    assertNull(viewModel.state.renewalOf)

    viewModel.save()
    advanceUntilIdle()

    assertNull(viewModel.state.alreadySaved)
    assertEquals(SavePhase.SAVED, viewModel.state.save)
  }

  @Test
  fun savedPrescriptionsThatCantBeRead_saveWithoutAsking() = runTest {
    fakeMedications.seed(uid, saved)
    fakeMedications.readError = IOException("unavailable")
    val viewModel = viewModel(draftLikeSaved())
    advanceUntilIdle()

    viewModel.save()
    advanceUntilIdle()

    assertNull(viewModel.state.alreadySaved)
    assertEquals(SavePhase.SAVED, viewModel.state.save)
  }

  // ---------- The patient confirms or rejects a caregiver's prescription ----------

  private val sams =
      saved.copy(
          addedBy = "sam",
          addedByName = "Sam",
          confirmation = PrescriptionConfirmation.PENDING,
      )

  /** The patient's form reviewing [sams], loaded. */
  private fun TestScope.reviewing(): PrescriptionFormViewModel {
    fakeMedications.seed(uid, sams)
    return editViewModel().also { advanceUntilIdle() }
  }

  /** What is saved of [sams]: in the prescriptions, or kept apart once rejected. */
  private fun savedConfirmation() =
      (fakeMedications.prescriptionsOf(uid) + fakeMedications.rejectedOf(uid)).single().confirmation

  @Test
  fun caregiversPrescription_isToConfirm_andSavingConfirmsIt_keepingWhoAddedIt() = runTest {
    val viewModel = reviewing()
    assertTrue(viewModel.state.isToConfirm)

    viewModel.onPrescribedByChange("Dr. House")
    viewModel.save()
    advanceUntilIdle()

    val confirmed = fakeMedications.prescriptionsOf(uid).single()
    assertEquals(PrescriptionConfirmation.CONFIRMED, confirmed.confirmation)
    assertEquals("Dr. House", confirmed.prescribedBy)
    assertEquals("Sam", confirmed.addedByName)
    assertEquals(SavePhase.SAVED, viewModel.state.save)
  }

  @Test
  fun rejecting_asksFirst_cancelKeepsIt_thenRejectsIt() = runTest {
    val viewModel = reviewing()

    viewModel.reject()
    assertEquals(PrescriptionConfirmation.PENDING, savedConfirmation())
    viewModel.requestRejection()
    assertEquals(PrescriptionReview.CONFIRMING_REJECTION, viewModel.state.review)
    viewModel.cancelRejection()
    viewModel.reject()
    advanceUntilIdle()
    assertEquals(PrescriptionReview.TO_CONFIRM, viewModel.state.review)
    assertEquals(PrescriptionConfirmation.PENDING, savedConfirmation())

    viewModel.requestRejection()
    viewModel.reject()
    advanceUntilIdle()

    assertEquals(PrescriptionConfirmation.REJECTED, savedConfirmation())
    assertEquals(SavePhase.SAVED, viewModel.state.save)
    assertEquals(PrescriptionReview.REJECTED, viewModel.state.review)
  }

  @Test
  fun ownRejection_arrivingBeforeItReturns_isNotTakenForADeletion() = runTest {
    // The rejection moves it apart on the device, and is heard back, before reject() returns
    val returned = CompletableDeferred<Unit>()
    val writesThenWaits =
        object : MedicationRepository by fakeMedications {
          override suspend fun rejectPrescription(uid: String, prescription: Prescription) {
            fakeMedications.rejectPrescription(uid, prescription)
            returned.await()
          }
        }
    fakeMedications.seed(uid, sams)
    val viewModel =
        PrescriptionFormViewModel(auth, writesThenWaits, clock = clock, prescriptionId = saved.id)
    advanceUntilIdle()

    viewModel.requestRejection()
    viewModel.reject()
    advanceUntilIdle()
    // Still the form and its rejection on the way, not "This prescription no longer exists"
    assertEquals(PrescriptionFormLoad.READY, viewModel.state.load)
    assertEquals(SavePhase.SAVING, viewModel.state.save)

    returned.complete(Unit)
    advanceUntilIdle()
    assertEquals(SavePhase.SAVED, viewModel.state.save)
    assertEquals(PrescriptionFormLoad.READY, viewModel.state.load)
  }

  @Test
  fun onlyAPrescriptionWaitingForThePatient_canBeRejected() = runTest {
    val viewModel = loadedEditViewModel()
    assertFalse(viewModel.state.isToConfirm)

    viewModel.requestRejection()
    assertEquals(PrescriptionReview.NONE, viewModel.state.review)

    // Nor can a question that wasn't asked be cancelled into a review
    viewModel.cancelRejection()
    assertEquals(PrescriptionReview.NONE, viewModel.state.review)
  }

  @Test
  fun rejecting_whenItCantBeSaved_orWasDecidedElsewhere_orSignedOut() = runTest {
    // What goes wrong just before rejecting, and what the form then says
    val cases =
        listOf<Triple<String, () -> Unit, (PrescriptionFormUiState) -> Unit>>(
            Triple(
                "write fails",
                { fakeMedications.writeError = IOException("disk full") },
                {
                  assertEquals(PrescriptionFormError.REJECT_FAILED, it.error)
                  assertEquals(SavePhase.EDITING, it.save)
                },
            ),
            Triple(
                "confirmed on another device",
                {
                  fakeMedications.seed(
                      uid,
                      sams.copy(confirmation = PrescriptionConfirmation.CONFIRMED),
                  )
                },
                {
                  // Nothing is rejected, and the form says it was already confirmed
                  assertFalse(it.isToConfirm)
                  assertEquals(SavePhase.EDITING, it.save)
                  assertEquals(PrescriptionFormError.ALREADY_CONFIRMED, it.error)
                },
            ),
            Triple(
                "signed out",
                { runBlocking { auth.signOut() } },
                { assertEquals(PrescriptionFormError.NOT_SIGNED_IN, it.error) },
            ),
        )
    for ((name, change, check) in cases) {
      fakeMedications = FakeMedicationRepository()
      medications = GatedMedicationRepository(fakeMedications)
      auth = FakeAuthRepository(onSignIn = { AuthUser(uid = uid) })
      runBlocking { auth.signInWithGoogle("token") }
      val viewModel = reviewing()
      viewModel.requestRejection()
      val before = viewModel.state

      // The change happens just before the tap on Reject, before the form hears of it
      change()
      viewModel.reject()
      advanceUntilIdle()

      assertNotEquals(name, PrescriptionReview.CONFIRMING_REJECTION, viewModel.state.review)
      check(viewModel.state)
      assertTrue(name, before.isToConfirm)
      assertTrue(name, fakeMedications.rejectedOf(uid).isEmpty())
    }
  }

  @Test
  fun confirmedElsewhere_whileAskedAboutRejecting_closesTheQuestion_andLeavesNothingToReject() =
      runTest {
        val viewModel = reviewing()
        viewModel.requestRejection()

        fakeMedications.seed(uid, sams.copy(confirmation = PrescriptionConfirmation.CONFIRMED))
        advanceUntilIdle()
        assertEquals(PrescriptionReview.NONE, viewModel.state.review)

        viewModel.reject()
        advanceUntilIdle()
        assertEquals(SavePhase.EDITING, viewModel.state.save)
        assertTrue(fakeMedications.rejectedOf(uid).isEmpty())
      }

  @Test
  fun stillWaiting_whenItChangesElsewhere_keepsTheRejectionQuestionAndWhatThePatientTyped() =
      runTest {
        val viewModel = reviewing()
        viewModel.onPrescribedByChange("Dr. House")
        viewModel.requestRejection()

        fakeMedications.seed(uid, sams.copy(prescribedBy = "Dr. Rossi"))
        advanceUntilIdle()

        assertEquals(PrescriptionReview.CONFIRMING_REJECTION, viewModel.state.review)
        assertEquals("Dr. House", viewModel.state.draft.prescribedBy)
      }

  @Test
  fun rejectedPrescription_isNotFound_andOneConfirmedElsewhere_isNoLongerToConfirm() = runTest {
    fakeMedications.seed(uid, sams.copy(confirmation = PrescriptionConfirmation.REJECTED))
    assertEquals(
        PrescriptionFormLoad.NOT_FOUND,
        editViewModel().also { advanceUntilIdle() }.state.load,
    )

    fakeMedications.seed(uid, sams)
    val viewModel = editViewModel()
    advanceUntilIdle()
    fakeMedications.seed(uid, sams.copy(confirmation = PrescriptionConfirmation.CONFIRMED))
    advanceUntilIdle()

    assertFalse(viewModel.state.isToConfirm)
  }

  // ---------- A caregiver adds a prescription for the patient ----------

  private val patient = "patient-2"

  /** The caregiver's profile, whose reads wait for [gate] when it is set. */
  private class CaregiverProfiles : UserProfileRepository by FakeUserProfileRepository() {
    private val profiles =
        FakeUserProfileRepository().apply {
          seed(UserProfile(CAREGIVER, Role.CAREGIVER, firstName = "Sam"))
        }
    var gate: CompletableDeferred<Unit>? = null

    override fun observeProfile(uid: String): Flow<UserProfile?> = flow {
      gate?.await()
      emitAll(profiles.observeProfile(uid))
    }
  }

  private val caregiverProfiles = CaregiverProfiles()

  /** Where the patient is told of a caregiver's prescription. */
  private val notifications = FakeNotificationRepository()

  /** The form of the caregiver following [patient], signed in, filled in with Ondansetron. */
  private fun caregiverForm(initialDraft: PrescriptionDraft? = null): PrescriptionFormViewModel {
    auth = FakeAuthRepository(onSignIn = { AuthUser(uid = CAREGIVER) })
    runBlocking { auth.signInWithGoogle("token") }
    return PrescriptionFormViewModel(
            auth,
            medications,
            manageMedicationSchedule = ManageMedicationSchedule(medications, notifications),
            clock = clock,
            initialDraft = initialDraft,
            patientUid = patient,
            profileRepository = caregiverProfiles,
        )
        .also { if (initialDraft == null) it.onMedicationNameChange("Ondansetron 8 mg") }
  }

  @Test
  fun caregiver_savesInThePatientsPrescriptions_signed_waitingForThePatient_whoIsTold() = runTest {
    val viewModel = caregiverForm()

    viewModel.save()
    advanceUntilIdle()

    val added = fakeMedications.prescriptionsOf(patient).single()
    assertEquals("Ondansetron 8 mg", added.medications.single().name)
    assertEquals(CAREGIVER, added.addedBy)
    assertEquals("Sam", added.addedByName)
    assertEquals(PrescriptionConfirmation.PENDING, added.confirmation)
    assertTrue(fakeMedications.prescriptionsOf(CAREGIVER).isEmpty())
    assertEquals(SavePhase.SAVED, viewModel.state.save)
    // The patient gets one notification about it, signed like the prescription
    val notification = notifications.notificationsOf(patient).single()
    assertEquals(added.id, notification.itemId)
    assertEquals(CAREGIVER to "Sam", notification.actorUid to notification.actorFirstName)
  }

  @Test
  fun caregiver_tappingSaveAgainWhileTheirNameIsRead_savesOnce() = runTest {
    caregiverProfiles.gate = CompletableDeferred()
    val viewModel = caregiverForm()

    viewModel.save()
    advanceUntilIdle()
    viewModel.save()
    caregiverProfiles.gate?.complete(Unit)
    advanceUntilIdle()

    assertEquals(1, fakeMedications.prescriptionsOf(patient).size)
  }

  @Test
  fun caregiver_signingOutWhileTheirNameIsRead_savesNothing() = runTest {
    caregiverProfiles.gate = CompletableDeferred()
    val viewModel = caregiverForm()

    viewModel.save()
    advanceUntilIdle()
    auth.signOut()
    caregiverProfiles.gate?.complete(Unit)
    advanceUntilIdle()

    assertTrue(fakeMedications.prescriptionsOf(patient).isEmpty())
    assertTrue(notifications.notificationsOf(patient).isEmpty())
    assertEquals(PrescriptionFormError.NOT_SIGNED_IN, viewModel.state.error)
    assertEquals(SavePhase.EDITING, viewModel.state.save)
  }

  @Test
  fun caregiver_isWarnedAboutThePatientsPrescriptions_confirmedOrNot_butNotRejectedOnes() =
      runTest {
        // Where the same prescription is saved, and whether the caregiver is asked first
        val cases =
            listOf(
                patient to PrescriptionConfirmation.CONFIRMED to true,
                patient to PrescriptionConfirmation.PENDING to true,
                patient to PrescriptionConfirmation.REJECTED to false,
                CAREGIVER to PrescriptionConfirmation.CONFIRMED to false,
            )
        for ((where, asks) in cases) {
          val (owner, confirmation) = where
          fakeMedications = FakeMedicationRepository()
          medications = GatedMedicationRepository(fakeMedications)
          val same = saved.copy(confirmation = confirmation)
          fakeMedications.seed(owner, same)
          val viewModel = caregiverForm(draftLikeSaved())
          advanceUntilIdle()

          viewModel.save()
          advanceUntilIdle()

          assertEquals("$where", if (asks) same else null, viewModel.state.alreadySaved)
        }
      }

  // ---------- A caregiver edits with the patient's permission ----------

  private fun caregiverEditForm(
      access: FollowedPatient,
      profiles: UserProfileRepository = access.profiles,
  ) =
      PrescriptionFormViewModel(
          access.auth,
          medications,
          clock = clock,
          prescriptionId = saved.id,
          patientUid = "patient",
          profileRepository = profiles,
          resolveSection = access.sectionAccess,
      )

  private fun editablePatient() =
      FollowedPatient(
          CarePermission.PRESCRIPTIONS,
          canAdd = setOf(CarePermission.PRESCRIPTIONS),
          canEditAndDelete = setOf(CarePermission.PRESCRIPTIONS),
      )

  @Test
  fun caregiverEditSavesInPatientCollectionSignedWithoutChangingConfirmation() = runTest {
    for (confirmation in
        listOf(PrescriptionConfirmation.PENDING, PrescriptionConfirmation.CONFIRMED)) {
      val access = editablePatient()
      val original =
          saved.copy(addedBy = "original", addedByName = "Original", confirmation = confirmation)
      fakeMedications.seed("patient", original)
      val viewModel = caregiverEditForm(access)
      advanceUntilIdle()

      assertTrue(viewModel.state.canSave)
      assertFalse(viewModel.state.isToConfirm)
      assertEquals(
          "Original".takeIf { confirmation == PrescriptionConfirmation.PENDING },
          viewModel.state.pendingAddedByName,
      )
      viewModel.requestRejection()
      viewModel.reject()
      assertEquals(PrescriptionReview.NONE, viewModel.state.review)
      viewModel.onPrescribedByChange("Dr. Rossi")
      viewModel.save()
      advanceUntilIdle()

      val changed = fakeMedications.prescriptionsOf("patient").single()
      assertEquals("Dr. Rossi", changed.prescribedBy)
      assertEquals(confirmation, changed.confirmation)
      assertEquals(original.addedBy, changed.addedBy)
      assertEquals(original.medications, changed.medications)
      assertEquals("caregiver", changed.editedBy)
      assertEquals("Sam", changed.editedByName)
      assertTrue(fakeMedications.prescriptionsOf("caregiver").isEmpty())
      assertEquals(SavePhase.SAVED, viewModel.state.save)
    }
  }

  @Test
  fun caregiverCannotEditWithoutSwitchOrAfterAccessIsRemoved() = runTest {
    val access = editablePatient()
    fakeMedications.seed("patient", saved)
    val viewModel = caregiverEditForm(access)
    advanceUntilIdle()
    viewModel.onPrescribedByChange("Private unsaved value")

    access.shares(CarePermission.PRESCRIPTIONS, canAdd = setOf(CarePermission.PRESCRIPTIONS))
    advanceUntilIdle()
    assertEquals(PrescriptionFormLoad.NOT_ALLOWED, viewModel.state.load)
    assertFalse(viewModel.state.canSave)
    assertFalse(viewModel.state.canChange)
    assertEquals("", viewModel.state.draft.prescribedBy)
    viewModel.onPrescribedByChange("Must be ignored")
    viewModel.save()
    advanceUntilIdle()
    assertEquals(saved, fakeMedications.prescriptionsOf("patient").single())
    assertEquals("", viewModel.state.draft.prescribedBy)

    // Restoring permission reloads the saved record, never the discarded draft.
    access.shares(
        CarePermission.PRESCRIPTIONS,
        canAdd = setOf(CarePermission.PRESCRIPTIONS),
        canEditAndDelete = setOf(CarePermission.PRESCRIPTIONS),
    )
    advanceUntilIdle()
    assertEquals(saved.toDraft(), viewModel.state.draft)
    access.removesTheCaregiver()
    advanceUntilIdle()
    assertEquals(PrescriptionFormLoad.NOT_ALLOWED, viewModel.state.load)
    assertFalse(viewModel.state.canSave)
  }

  @Test
  fun caregiverAuthObservationFailureHidesThePatientsDraft() = runTest {
    val access = editablePatient()
    fakeMedications.seed("patient", saved)
    access.auth.observeError = IOException("authentication unavailable")

    val viewModel = caregiverEditForm(access)
    advanceUntilIdle()

    assertEquals(PrescriptionFormLoad.FAILED, viewModel.state.load)
    assertFalse(viewModel.state.canChange)
    assertFalse(viewModel.state.canSave)
    assertEquals("", viewModel.state.draft.prescribedBy)
    viewModel.save()
    advanceUntilIdle()
    assertEquals(saved, fakeMedications.prescriptionsOf("patient").single())
  }

  @Test
  fun caregiverReadFailureClearsDraftAndRetryReloadsSavedPrescription() = runTest {
    val access = editablePatient()
    fakeMedications.seed("patient", saved)
    val viewModel = caregiverEditForm(access)
    advanceUntilIdle()
    viewModel.onPrescribedByChange("Private unsaved value")

    fakeMedications.failRunningReads(IOException("denied"))
    advanceUntilIdle()
    assertEquals(PrescriptionFormLoad.FAILED, viewModel.state.load)
    assertFalse(viewModel.state.canSave)
    assertEquals("", viewModel.state.draft.prescribedBy)
    viewModel.load()
    advanceUntilIdle()
    assertEquals(saved.toDraft(), viewModel.state.draft)
  }

  @Test
  fun caregiverLosingPermissionWhileNameIsReadCannotEnqueueAnEdit() = runTest {
    val access = editablePatient()
    fakeMedications.seed("patient", saved)
    caregiverProfiles.gate = CompletableDeferred()
    val viewModel = caregiverEditForm(access, caregiverProfiles)
    advanceUntilIdle()
    viewModel.onPrescribedByChange("Dr. Rossi")
    viewModel.save()
    advanceUntilIdle()
    assertEquals(SavePhase.SAVING, viewModel.state.save)

    access.shares(CarePermission.PRESCRIPTIONS)
    advanceUntilIdle()
    caregiverProfiles.gate!!.complete(Unit)
    advanceUntilIdle()

    assertEquals(saved, fakeMedications.prescriptionsOf("patient").single())
    assertEquals(PrescriptionFormLoad.NOT_ALLOWED, viewModel.state.load)
    assertFalse(viewModel.state.canSave)
  }

  @Test
  fun caregiverAccountChangeWhileWriteWaitsClearsDraftAndSuppressesCompletion() = runTest {
    for (signOut in listOf(true, false)) {
      val access = editablePatient()
      fakeMedications.seed("patient", saved)
      medications.gate = CompletableDeferred()
      val viewModel = caregiverEditForm(access)
      advanceUntilIdle()
      viewModel.onPrescribedByChange("Dr. Rossi")
      viewModel.save()
      advanceUntilIdle()
      if (signOut) access.auth.signOut() else access.auth.signInWithGoogle("another-caregiver")
      advanceUntilIdle()
      medications.gate!!.complete(Unit)
      advanceUntilIdle()

      assertEquals(saved, fakeMedications.prescriptionsOf("patient").single())
      assertEquals(PrescriptionFormLoad.NOT_SIGNED_IN, viewModel.state.load)
      assertEquals("", viewModel.state.draft.prescribedBy)
      assertEquals(SavePhase.EDITING, viewModel.state.save)
      assertFalse(viewModel.state.canSave)
    }
  }

  @Test
  fun caregiverSaveFailureKeepsDraftAndCanRetry() = runTest {
    val access = editablePatient()
    fakeMedications.seed("patient", saved)
    val viewModel = caregiverEditForm(access)
    advanceUntilIdle()
    viewModel.onPrescribedByChange("Dr. Rossi")
    fakeMedications.writeError = IOException("disk full")
    viewModel.save()
    advanceUntilIdle()
    assertEquals(PrescriptionFormError.SAVE_FAILED, viewModel.state.error)
    assertEquals("Dr. Rossi", viewModel.state.draft.prescribedBy)
    assertTrue(viewModel.state.canSave)
    fakeMedications.writeError = null
    viewModel.save()
    advanceUntilIdle()
    assertEquals(SavePhase.SAVED, viewModel.state.save)
  }

  @Test
  fun caregiverEditingMissingPrescriptionCannotSaveOrConfirm() = runTest {
    val viewModel = caregiverEditForm(editablePatient())
    advanceUntilIdle()
    assertEquals(PrescriptionFormLoad.NOT_FOUND, viewModel.state.load)
    assertFalse(viewModel.state.canSave)
    viewModel.requestRejection()
    viewModel.reject()
    viewModel.save()
    advanceUntilIdle()
    assertTrue(fakeMedications.prescriptionsOf("patient").isEmpty())
  }

  private companion object {
    const val CAREGIVER = "caregiver"
  }

  // ---------- Reminders ----------

  private fun hours(vararg hours: Int) = hours.map { LocalTime.of(it, 0) }

  @Test
  fun remindMe_suggestsOneTimePerDose_andOffRemovesThem() = runTest {
    val viewModel = viewModelWith("Ondansetron")
    viewModel.onFrequencyChange("Twice a day")
    assertEquals(emptyList<LocalTime>(), viewModel.medication.reminderTimes)

    viewModel.onRemindChange(true)
    assertEquals(hours(9, 18), viewModel.medication.reminderTimes)
    viewModel.onRemindChange(false)
    assertEquals(emptyList<LocalTime>(), viewModel.medication.reminderTimes)
  }

  @Test
  fun theTimes_canBeChanged_followTheFrequency_andAreSaved() = runTest {
    val viewModel = viewModelWith("Ondansetron")
    viewModel.onFrequencyChange("Once a day")
    viewModel.onRemindChange(true)
    // Seconds are dropped: the reminders are to the minute
    viewModel.onReminderTimeChange(0, LocalTime.of(8, 30, 15))
    viewModel.onFrequencyChange("Twice a day")
    assertEquals(
        listOf(LocalTime.of(8, 30), LocalTime.of(18, 0)),
        viewModel.medication.reminderTimes,
    )

    viewModel.save()
    advanceUntilIdle()
    assertEquals(
        listOf(LocalTime.of(8, 30), LocalTime.of(18, 0)),
        fakeMedications.prescriptionsOf(uid).single().medications.single().reminderTimes,
    )
  }

  @Test
  fun theFrequencyChangedAndBack_givesBackThePatientsTimes() = runTest {
    val viewModel = viewModelWith("Ondansetron")
    viewModel.onFrequencyChange("Twice a day")
    viewModel.onRemindChange(true)
    viewModel.onReminderTimeChange(1, LocalTime.of(21, 15))

    // Typed letter by letter, the frequency says one dose a day for a moment
    viewModel.onFrequencyChange("Once a day")
    assertEquals(hours(9), viewModel.medication.reminderTimes)
    viewModel.onFrequencyChange("Twice a day")

    assertEquals(
        listOf(LocalTime.of(9, 0), LocalTime.of(21, 15)),
        viewModel.medication.reminderTimes,
    )
  }

  @Test
  fun aFrequencyTheAppCantRead_suggestsNoTime_thePatientChoosesTheFirst() = runTest {
    val viewModel = viewModelWith("Methotrexate")
    viewModel.onFrequencyChange("Once a week")

    viewModel.onRemindChange(true)
    assertEquals(emptyList<LocalTime>(), viewModel.medication.reminderTimes)

    viewModel.onReminderTimeChange(0, LocalTime.of(20, 30, 10))
    assertEquals(listOf(LocalTime.of(20, 30)), viewModel.medication.reminderTimes)
  }

  @Test
  fun withoutAFrequency_thePatientAddsAndRemovesTimes_upToFour_keepingOne() = runTest {
    val viewModel = viewModelWith("Ondansetron")
    viewModel.onRemindChange(true)
    assertEquals(hours(9), viewModel.medication.reminderTimes)

    viewModel.removeReminderTime(0)
    assertEquals(hours(9), viewModel.medication.reminderTimes)
    repeat(4) { viewModel.addReminderTime() }
    assertEquals(hours(9, 13, 18, 21), viewModel.medication.reminderTimes)
    viewModel.removeReminderTime(1)
    assertEquals(hours(9, 18, 21), viewModel.medication.reminderTimes)

    // With a count, the frequency decides how many
    viewModel.onFrequencyChange("Once a day")
    viewModel.addReminderTime()
    assertEquals(hours(9), viewModel.medication.reminderTimes)
  }

  @Test
  fun theSameTimeTwice_blocksSave() = runTest {
    val viewModel = viewModelWith("Ondansetron")
    viewModel.onFrequencyChange("Twice a day")
    viewModel.onRemindChange(true)
    assertTrue(viewModel.state.canSave)

    viewModel.onReminderTimeChange(1, LocalTime.of(9, 0))
    assertFalse(viewModel.state.canSave)
    assertEquals(setOf(0), viewModel.state.invalidMedications)
  }

  @Test
  fun thePatientConfirmingACaregiversPrescription_setsItsReminders() = runTest {
    val viewModel = reviewing()
    viewModel.onRemindChange(true)

    viewModel.save()
    advanceUntilIdle()

    val confirmed = fakeMedications.prescriptionsOf(uid).single()
    assertEquals(PrescriptionConfirmation.CONFIRMED, confirmed.confirmation)
    val medication = confirmed.medications[viewModel.state.openMedication]
    assertEquals(ReminderTimes.suggested(medication.frequency.orEmpty()), medication.reminderTimes)
    assertTrue(medication.reminderTimes.isNotEmpty())
  }

  @Test
  fun aCaregiver_cantChooseReminders() = runTest {
    val viewModel = caregiverForm()
    viewModel.onRemindChange(true)
    viewModel.addReminderTime()

    assertEquals(emptyList<LocalTime>(), viewModel.medication.reminderTimes)
  }

  @Test
  fun aCaregiverChangingTheFrequency_leavesThePatientsReminders() = runTest {
    val reminded = hours(9, 21)
    fakeMedications.seed(
        "patient",
        saved.copy(
            medications =
                saved.medications.map {
                  if (it.id == "med-1") it.copy(reminderTimes = reminded) else it
                }
        ),
    )
    val viewModel = caregiverEditForm(editablePatient())
    advanceUntilIdle()
    viewModel.openMedication(0)

    viewModel.onFrequencyChange("Once a day")

    assertEquals("Once a day", viewModel.medication.frequency)
    assertEquals(reminded, viewModel.medication.reminderTimes)
  }
}
