// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.prescription

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.medication.MedicationDraft
import com.github.se.oncompanion.domain.medication.PrescriptionDraft
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.medication.FakeMedicationRepository
import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsAboveKeyboard
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.showKeyboard
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Tests of the patient's note on a prescription: its field in [PrescriptionFormContent] and
 * [PrescriptionFormScreen], and its row in [PrescriptionDetailContent].
 */
@RunWith(AndroidJUnit4::class)
class PrescriptionNoteTest {

  // An activity rule, so the phone can be rotated (the activity recreated)
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  private val context = ApplicationProvider.getApplicationContext<android.content.Context>()
  private val date = LocalDate.of(2026, 9, 29)
  private val uid = "patient-1"
  private val note = "Take with food. Ask about the side effects at the next check-up."

  private val filled =
      PrescriptionFormUiState(
          PrescriptionDraft(
              prescribedOn = date,
              medications = listOf(MedicationDraft(name = "Ondansetron 8 mg", startDate = date)),
          )
      )
  private val saved =
      Prescription(
          id = "presc-1",
          prescribedOn = date,
          medications =
              listOf(
                  Medication(
                      id = "med-1",
                      prescriptionId = "presc-1",
                      name = "Ondansetron 8 mg",
                      startDate = date,
                  )
              ),
          note = note,
      )

  private var uiState by mutableStateOf(filled)

  private fun node(tag: String) = compose.onNodeWithTag(tag)

  private fun noteField() = node(C.Tag.prescription_form_note_field).performScrollTo()

  // Read with the field it is part of, so screen readers say it with the note
  private fun counter() = compose.onNodeWithTag(C.Tag.prescription_form_note_counter, true)

  /** Shows the form's content; typing in the note updates the state, as the view model would. */
  private fun setContent(state: PrescriptionFormUiState, caregiverOf: String? = null) {
    uiState = state
    compose.setContent {
      PrescriptionFormContent(
          uiState = uiState,
          onBack = {},
          onPrescribedByChange = {},
          onPrescribedOnChange = {},
          onMedicationNameChange = {},
          onDosageChange = {},
          onFrequencyChange = {},
          onStartDateChange = {},
          onDurationChange = {},
          onAddMedication = {},
          onOpenMedication = {},
          onRemoveMedication = {},
          onSave = {},
          onErrorShown = {},
          onRetry = {},
          caregiverOf = caregiverOf,
          onNoteChange = { uiState = uiState.copy(draft = uiState.draft.copy(note = it)) },
      )
    }
  }

  /** A signed-in patient's form, adding a prescription or correcting [prescriptionId]. */
  private fun viewModel(
      medications: FakeMedicationRepository,
      prescriptionId: String? = null,
  ): PrescriptionFormViewModel {
    val auth = FakeAuthRepository(onSignIn = { AuthUser(uid = uid) })
    runBlocking { auth.signInWithGoogle("token") }
    return PrescriptionFormViewModel(auth, medications, prescriptionId = prescriptionId)
  }

  // ---------- The form ----------

  @Test
  fun emptyNote_saysWhoCanReadIt_countsNothing_andDoesntBlockSaving() {
    setContent(filled)

    noteField().assertTextContains(context.getString(R.string.prescription_form_note))
    compose.onNodeWithText(context.getString(R.string.prescription_form_note_helper)).assertExists()
    counter().assertTextEquals("0 / 500")
    node(C.Tag.prescription_form_save_button).assertIsEnabled()
  }

  @Test
  fun aNoteUpToTheLimitSaves_aLongerOneSaysWhyItCant() {
    setContent(filled)
    val tooLong =
        context.resources.getQuantityString(R.plurals.prescription_form_note_too_long, 500, 500)
    val longest = "a".repeat(Prescription.MAX_NOTE_LENGTH)

    for ((typed, saves) in listOf(longest to true, "$longest " to true, longest + "a" to false)) {
      uiState = uiState.copy(draft = uiState.draft.copy(note = typed))

      val length = typed.trim().length
      counter().assertTextEquals("$length / 500")
      val save = node(C.Tag.prescription_form_save_button)
      if (saves) save.assertIsEnabled() else save.assertIsNotEnabled()
      val reason = compose.onNodeWithText(tooLong)
      if (saves) reason.assertDoesNotExist() else reason.assertExists()
    }
  }

  @Test
  fun aCaregiversHelperText_namesThePatientWhoseCircleCanReadIt() {
    setContent(filled, caregiverOf = "Anne")

    compose
        .onNodeWithText(context.getString(R.string.prescription_form_note_helper_for, "Anne"))
        .assertExists()
    compose
        .onNodeWithText(context.getString(R.string.prescription_form_note_helper))
        .assertDoesNotExist()
  }

  @Test
  fun theNoteComesAfterTheMedications_whenAdding_editing_reviewingAScan_orConfirming() {
    for (state in
        listOf(
            filled,
            filled.copy(isEditing = true),
            filled.copy(isScanned = true),
            filled.copy(isEditing = true, review = PrescriptionReview.TO_CONFIRM),
        )) {
      uiState = state
      if (state == filled) setContent(state)
      val add = node(C.Tag.prescription_form_add_medication_button).fetchSemanticsNode()
      val card = node(C.Tag.prescription_form_note_card).fetchSemanticsNode()
      assertTrue("$state", card.positionInRoot.y >= add.boundsInRoot.bottom)
    }
  }

  // ---------- With its view model ----------

  @Test
  fun typedNote_isSavedWithoutTheSpacesAroundIt() {
    val medications = FakeMedicationRepository()
    val viewModel = viewModel(medications)
    compose.setContent { PrescriptionFormScreen(viewModel, onBack = {}, onSaved = {}) }

    node(C.Tag.prescription_form_medication_name_field)
        .performScrollTo()
        .performTextInput("Tamoxifen")
    noteField().performTextInput("  With food ")
    node(C.Tag.prescription_form_save_button).performClick()

    compose.waitForIdle()
    assertEquals("With food", medications.prescriptionsOf(uid).single().note)
  }

  @Test
  fun editing_showsTheSavedNote_andErasingItSavesNone() {
    val medications = FakeMedicationRepository().apply { seed(uid, saved) }
    val viewModel = viewModel(medications, prescriptionId = saved.id)
    compose.setContent { PrescriptionFormScreen(viewModel, onBack = {}, onSaved = {}) }

    noteField().assertTextContains(note)
    noteField().performTextClearance()
    node(C.Tag.prescription_form_save_button).performClick()

    compose.waitForIdle()
    assertEquals(null, medications.prescriptionsOf(uid).single().note)
  }

  @Test
  fun phoneRotated_keepsTheTypedNote() {
    val viewModel = viewModel(FakeMedicationRepository())
    val show = {
      compose.activity.setContent { PrescriptionFormScreen(viewModel, onBack = {}, onSaved = {}) }
    }
    compose.runOnUiThread(show)
    noteField().performTextInput("With food")

    compose.activityRule.scenario.recreate()
    compose.runOnUiThread(show)

    noteField().assertTextContains("With food")
  }

  // ---------- Keyboard ----------

  @Test
  fun keyboardOpenOnTheNote_keepsItAndSaveAboveIt() {
    setContent(filled.copy(draft = filled.draft.copy(note = note)))
    val keyboardHeight = 600

    // Focus without a tap: a tap can open the text handle, a window of its own
    noteField().requestFocus()
    compose.showKeyboard(keyboardHeight)

    val save = node(C.Tag.prescription_form_save_button)
    save.assertIsAboveKeyboard(keyboardHeight)
    val saveTop = save.fetchSemanticsNode().boundsInRoot.top
    assertTrue(
        node(C.Tag.prescription_form_note_field).fetchSemanticsNode().boundsInRoot.bottom <= saveTop
    )
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscapeKeyboardOpenOnTheNote_keepsTheWholeFieldVisible() {
    setContent(filled.copy(draft = filled.draft.copy(note = note)))
    val keyboardHeight = 500

    noteField().requestFocus()
    compose.showKeyboard(keyboardHeight)

    noteField().assertIsFullyVisible()
    node(C.Tag.prescription_form_note_field).assertIsAboveKeyboard(keyboardHeight)
    node(C.Tag.prescription_form_save_button).performScrollTo().assertIsFullyVisible()
  }

  // ---------- The detail ----------

  @Test
  fun detail_showsTheNoteUnderTheMedications_andNothingWithoutOne() {
    var detail by
        mutableStateOf(
            PrescriptionDetailUiState(prescription = saved, load = PrescriptionsLoad.SHOWN)
        )
    compose.setContent {
      PrescriptionDetailContent(
          uiState = detail,
          onBack = {},
          onRetry = {},
          onEdit = {},
          onDelete = {},
          onConfirmDelete = {},
          onCancelDelete = {},
      )
    }
    val heading = context.getString(R.string.prescription_note_section)

    for (shown in listOf(note, null, "   ")) {
      detail = detail.copy(prescription = saved.copy(note = shown))
      compose.waitForIdle()
      if (shown.isNullOrBlank()) {
        compose.onNodeWithText(heading).assertDoesNotExist()
        node(C.Tag.prescription_detail_note).assertDoesNotExist()
      } else {
        compose.onNodeWithText(heading).performScrollTo()
        val medication =
            node(C.Tag.prescriptionDetailMedication("med-1")).fetchSemanticsNode().boundsInRoot
        val row = node(C.Tag.prescription_detail_note).performScrollTo()
        row.assertTextEquals(note)
        assertTrue(row.fetchSemanticsNode().boundsInRoot.top >= medication.bottom)
      }
    }
  }
}
