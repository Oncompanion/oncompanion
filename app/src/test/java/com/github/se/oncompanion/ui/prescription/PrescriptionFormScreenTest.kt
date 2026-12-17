// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>
// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: GitHub Copilot <copilot@github.com>

package com.github.se.oncompanion.ui.prescription

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.core.graphics.Insets
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.medication.MedicationDraft
import com.github.se.oncompanion.domain.medication.PrescriptionDraft
import com.github.se.oncompanion.domain.medication.ReminderTimes
import com.github.se.oncompanion.domain.medication.scan.MedicationDetail
import com.github.se.oncompanion.domain.medication.scan.ScannedField
import com.github.se.oncompanion.domain.medication.toDraft
import com.github.se.oncompanion.model.medication.FakeMedicationRepository
import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.settings.TimeFormatPreference
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.PHONE
import com.github.se.oncompanion.ui.SMALL_LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.SMALL_PHONE
import com.github.se.oncompanion.ui.assertIsAboveKeyboard
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertNoWordIsCut
import com.github.se.oncompanion.ui.assertOutsideTapDismisses
import com.github.se.oncompanion.ui.assertSameColor
import com.github.se.oncompanion.ui.auth.signedIn
import com.github.se.oncompanion.ui.colorAt
import com.github.se.oncompanion.ui.common.DateTimeFormats
import com.github.se.oncompanion.ui.common.LocalDateTimeFormats
import com.github.se.oncompanion.ui.common.SavePhase
import com.github.se.oncompanion.ui.showKeyboard
import com.github.se.oncompanion.ui.showNavigationBar
import com.github.se.oncompanion.ui.theme.DarkLakeColors
import com.github.se.oncompanion.ui.theme.LightLakeColors
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import com.github.se.oncompanion.ui.theme.Spacing
import com.github.se.oncompanion.ui.theme.StoneColors
import com.github.se.oncompanion.ui.waitForNoText
import com.github.se.oncompanion.ui.waitForText
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of [PrescriptionFormScreen]. */
@RunWith(AndroidJUnit4::class)
class PrescriptionFormScreenTest {

  // An activity rule, so the phone can be rotated (the activity recreated)
  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  private val context: Context = ApplicationProvider.getApplicationContext()

  private fun string(id: Int) = context.getString(id)

  private val date = LocalDate.of(2026, 9, 29)
  private val ondansetron =
      MedicationDraft(
          name = "Ondansetron 8 mg",
          dosage = "1 tablet",
          frequency = "Twice a day",
          startDate = date.plusDays(1),
          durationDays = 5,
      )
  private val dexamethasone = MedicationDraft(name = "Dexamethasone 4 mg", startDate = date)

  private val empty =
      PrescriptionFormUiState(
          PrescriptionDraft(
              prescribedOn = date,
              medications = listOf(MedicationDraft(startDate = date)),
          ),
          nameTouched = listOf(false),
      )

  private val filled =
      PrescriptionFormUiState(
          PrescriptionDraft(
              prescribedBy = "Dr. Martin",
              prescribedOn = date,
              medications = listOf(ondansetron),
          )
      )
  private val twoMedications = filledWith(ondansetron, dexamethasone, open = 1)

  /** [filled] with [medications], the one at [open] open. */
  private fun filledWith(vararg medications: MedicationDraft, open: Int = 0) =
      filled.copy(
          draft = filled.draft.copy(medications = medications.toList()),
          openMedication = open,
      )

  private var uiState by mutableStateOf(empty)
  private val events = mutableListOf<String>()

  /** Changes the open medication of the state, as the view model would. */
  private fun editOpenMedication(transform: (MedicationDraft) -> MedicationDraft) {
    val medications =
        uiState.draft.medications.mapIndexed { position, medication ->
          if (position == uiState.openMedication) transform(medication) else medication
        }
    uiState = uiState.copy(draft = uiState.draft.copy(medications = medications))
  }

  /**
   * Shows PrescriptionFormContent like the real screen does: typing updates the state. A caregiver
   * adds for [caregiverOf].
   */
  private fun setContent(
      state: PrescriptionFormUiState,
      caregiverOf: String? = null,
      themed: Boolean = false,
  ) {
    uiState = state
    composeTestRule.setContent {
      val content: @Composable () -> Unit = {
        PrescriptionFormContent(
            uiState = uiState,
            onBack = { events += "back" },
            onPrescribedByChange = {
              events += "prescribedBy=$it"
              uiState = uiState.copy(draft = uiState.draft.copy(prescribedBy = it))
            },
            onPrescribedOnChange = { events += "prescribedOn=$it" },
            onMedicationNameChange = { name ->
              events += "name=$name"
              editOpenMedication { it.copy(name = name) }
              uiState =
                  uiState.copy(
                      nameTouched =
                          uiState.nameTouched.mapIndexed { position, touched ->
                            touched || position == uiState.openMedication
                          }
                  )
            },
            onDosageChange = { dosage ->
              events += "dosage=$dosage"
              editOpenMedication { it.copy(dosage = dosage) }
            },
            onFrequencyChange = { frequency ->
              events += "frequency=$frequency"
              editOpenMedication { it.copy(frequency = frequency) }
            },
            onStartDateChange = { events += "startDate=$it" },
            onDurationChange = { duration ->
              events += "duration=$duration"
              editOpenMedication { it.copy(durationDays = duration.toIntOrNull()) }
            },
            onAddMedication = { events += "add" },
            onOpenMedication = { events += "open=$it" },
            onRemoveMedication = { events += "remove=$it" },
            onSave = { events += "save" },
            onErrorShown = {
              events += "errorShown"
              uiState = uiState.copy(error = null)
            },
            onRetry = { events += "retry" },
            onKeepEditing = { events += "keepEditing" },
            onSaveAnyway = { events += "saveAnyway" },
            onReject = {
              events += "reject"
              uiState = uiState.copy(review = PrescriptionReview.CONFIRMING_REJECTION)
            },
            onConfirmRejection = { events += "confirmRejection" },
            onCancelRejection = {
              events += "cancelRejection"
              uiState = uiState.copy(review = PrescriptionReview.TO_CONFIRM)
            },
            caregiverOf = caregiverOf,
            reminderActions =
                ReminderActions(
                    onRemindChange = { on ->
                      events += "remind=$on"
                      editOpenMedication {
                        it.copy(
                            reminderTimes =
                                if (on) ReminderTimes.suggested(it.frequency) else emptyList()
                        )
                      }
                    },
                    onTimeChange = { index, time ->
                      events += "time=$index,$time"
                      editOpenMedication { medication ->
                        medication.copy(
                            reminderTimes =
                                if (medication.reminderTimes.isEmpty()) listOf(time)
                                else
                                    medication.reminderTimes.mapIndexed { i, old ->
                                      if (i == index) time else old
                                    }
                        )
                      }
                    },
                    onAddTime = { events += "addTime" },
                    onRemoveTime = { events += "removeTime=$it" },
                ),
        )
      }
      if (themed) OncompanionTheme { content() } else content()
    }
  }

  private fun node(tag: String) = composeTestRule.onNodeWithTag(tag)

  private fun field(tag: String) = node(tag).performScrollTo()

  // ---------- Empty form ----------

  @Test
  fun outsideTapWorksInEditAndBothReviewModes() {
    setContent(empty)
    listOf(
            empty.copy(isEditing = true),
            empty.copy(isScanned = true),
            empty.copy(review = PrescriptionReview.TO_CONFIRM),
        )
        .forEach { state ->
          composeTestRule.runOnIdle { uiState = state }
          composeTestRule.assertOutsideTapDismisses(
              C.Tag.prescription_form_screen,
              C.Tag.prescription_form_prescribed_by_field,
              C.Tag.prescription_form_medication_name_field,
          )
        }
  }

  @Test
  fun outsideTapDismissesFocusAndKeepsDraft() {
    setContent(empty)
    composeTestRule.assertOutsideTapDismisses(
        C.Tag.prescription_form_screen,
        C.Tag.prescription_form_prescribed_by_field,
        C.Tag.prescription_form_medication_name_field,
    )
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscapeOutsideTapDismissesFocusAndKeepsDraft() {
    setContent(empty)
    composeTestRule.showKeyboard(180)
    composeTestRule.assertOutsideTapDismisses(
        C.Tag.prescription_form_screen,
        C.Tag.prescription_form_prescribed_by_field,
        C.Tag.prescription_form_medication_name_field,
    )
  }

  @Test
  fun emptyFormShowsEveryFieldAndCannotBeSaved() {
    setContent(empty)

    node(C.Tag.prescription_form_screen).assertExists()
    composeTestRule.onNodeWithText(string(R.string.prescription_form_add_title)).assertExists()
    field(C.Tag.prescription_form_prescribed_by_field).assertExists()
    field(C.Tag.prescription_form_date_field).assertTextContains("Sep 29, 2026")
    field(C.Tag.prescription_form_medication_title).assertTextContains("Medication 1")
    field(C.Tag.prescription_form_medication_name_field).assertExists()
    field(C.Tag.prescription_form_dosage_field).assertExists()
    field(C.Tag.prescription_form_frequency_field).assertExists()
    field(C.Tag.prescription_form_start_date_field).assertTextContains("Sep 29, 2026")
    field(C.Tag.prescription_form_duration_field).assertExists()
    field(C.Tag.prescription_form_add_medication_button).assertIsEnabled()
    node(C.Tag.prescription_form_save_button).assertIsNotEnabled()
    node(C.Tag.prescription_form_saving).assertDoesNotExist()
  }

  @Test
  fun theOnlyMedicationHasNoRemoveButton() {
    setContent(empty)

    node(C.Tag.prescription_form_remove_medication_button).assertDoesNotExist()
  }

  @Test
  fun backIsEnabledWhileTheFormIsBeingFilled() {
    setContent(empty)

    node(C.Tag.prescription_form_back_button)
        .assertContentDescriptionEquals("Back")
        .assertIsEnabled()
  }

  // ---------- Filled form ----------

  @Test
  fun filledFormShowsWhatWasEnteredAndCanBeSaved() {
    setContent(filled)

    field(C.Tag.prescription_form_prescribed_by_field).assertTextContains("Dr. Martin")
    field(C.Tag.prescription_form_date_field).assertTextContains("Sep 29, 2026")
    field(C.Tag.prescription_form_medication_name_field).assertTextContains("Ondansetron 8 mg")
    field(C.Tag.prescription_form_dosage_field).assertTextContains("1 tablet")
    field(C.Tag.prescription_form_frequency_field).assertTextContains("Twice a day")
    field(C.Tag.prescription_form_start_date_field).assertTextContains("Sep 30, 2026")
    field(C.Tag.prescription_form_duration_field).assertTextContains("5")
    node(C.Tag.prescription_form_save_button).assertIsEnabled()
  }

  @Test
  fun typingInAFieldReportsTheNewText() {
    setContent(empty)

    field(C.Tag.prescription_form_prescribed_by_field).performTextInput("Dr. Martin")
    field(C.Tag.prescription_form_medication_name_field).performTextInput("Ondansetron")
    field(C.Tag.prescription_form_dosage_field).performTextInput("1 tablet")
    field(C.Tag.prescription_form_frequency_field).performTextInput("Daily")
    field(C.Tag.prescription_form_duration_field).performTextInput("5")

    assertEquals(
        listOf(
            "prescribedBy=Dr. Martin",
            "name=Ondansetron",
            "dosage=1 tablet",
            "frequency=Daily",
            "duration=5",
        ),
        events,
    )
  }

  // ---------- Warnings ----------

  @Test
  fun medicationNameShowsRequiredUntilItIsLeftEmpty() {
    setContent(empty)
    val missing = string(R.string.prescription_form_name_missing)

    composeTestRule.onNodeWithText(string(R.string.prescription_form_required)).assertExists()
    composeTestRule.onNodeWithText(missing).assertDoesNotExist()

    field(C.Tag.prescription_form_medication_name_field).performTextInput("Ond")
    field(C.Tag.prescription_form_medication_name_field).performTextClearance()

    composeTestRule.onNodeWithText(missing).assertExists()
  }

  @Test
  fun durationOutOfRangeShowsAWarningOnTheField() {
    setContent(filled)
    val warning =
        context.getString(R.string.prescription_form_duration_invalid, Medication.MAX_DURATION_DAYS)
    composeTestRule.onNodeWithText(warning).assertDoesNotExist()

    field(C.Tag.prescription_form_duration_field).performTextClearance()
    field(C.Tag.prescription_form_duration_field).performTextInput("0")
    composeTestRule.onNodeWithText(warning).assertExists()

    field(C.Tag.prescription_form_duration_field).performTextClearance()
    field(C.Tag.prescription_form_duration_field).performTextInput("9999")
    composeTestRule.onNodeWithText(warning).assertExists()

    field(C.Tag.prescription_form_duration_field).performTextClearance()
    composeTestRule.onNodeWithText(warning).assertDoesNotExist()
  }

  @Test
  fun durationShowsItsUnitInTheValue_asInTheFrame_notBesideTheLabel() {
    setContent(filled)
    // The days saved, and what the field shows ("3 days"). A unit beside the
    // value would take the label's width once the field is focused, and break "Duration" in two
    val cases = listOf(5 to "5 days", 1 to "1 day", null to "")
    for ((days, shown) in cases) {
      editOpenMedication { it.copy(durationDays = days) }
      composeTestRule.waitForIdle()
      assertEquals("$days", shown, editableText(C.Tag.prescription_form_duration_field))
    }

    // Focused and still empty, no unit stands beside the label either
    field(C.Tag.prescription_form_duration_field).performClick()
    composeTestRule
        .onNode(
            hasText(
                context.resources.getQuantityString(R.plurals.prescription_form_duration_unit, 0)
            ) and hasAnyAncestor(hasTestTag(C.Tag.prescription_form_duration_field)),
            useUnmergedTree = true,
        )
        .assertDoesNotExist()
  }

  /** What the field [tag] shows as its value, after any transformation of what was typed. */
  private fun editableText(tag: String): String =
      node(tag).fetchSemanticsNode().config[SemanticsProperties.EditableText].text

  @Test
  fun closedMedicationThatCannotBeSavedSaysWhy() {
    val unnamed = MedicationDraft(startDate = date)
    val wrongDuration = ondansetron.copy(durationDays = 0)
    setContent(filledWith(unnamed, wrongDuration, dexamethasone, open = 2))

    field(C.Tag.prescriptionFormMedicationRow(0))
        .assertTextContains(string(R.string.prescription_form_name_missing))
    field(C.Tag.prescriptionFormMedicationRow(1))
        .assertTextContains(string(R.string.prescription_form_duration_check))
  }

  // ---------- Dates ----------

  @Test
  fun datePickers_reportTheDayConfirmed_andCancelReportsNothing() {
    setContent(filled)

    field(C.Tag.prescription_form_date_field).performClick()
    node(C.Tag.prescription_form_date_picker_cancel).performClick()
    node(C.Tag.prescription_form_date_picker).assertDoesNotExist()
    assertTrue(events.isEmpty())

    // Confirmed as it opens: the field's day
    field(C.Tag.prescription_form_date_field).performClick()
    node(C.Tag.prescription_form_date_picker).assertExists()
    node(C.Tag.prescription_form_date_picker_confirm).performClick()
    node(C.Tag.prescription_form_date_picker).assertDoesNotExist()

    field(C.Tag.prescription_form_date_field).performClick()
    composeTestRule.onNodeWithText("Thursday, September 17, 2026").performClick()
    node(C.Tag.prescription_form_date_picker_confirm).performClick()

    field(C.Tag.prescription_form_start_date_field).performClick()
    node(C.Tag.prescription_form_date_picker_confirm).performClick()

    assertEquals(
        listOf("prescribedOn=2026-09-29", "prescribedOn=2026-09-17", "startDate=2026-09-30"),
        events,
    )
  }

  // ---------- Several medications ----------

  @Test
  fun onlyTheOpenMedicationShowsItsFields() {
    setContent(twoMedications)

    field(C.Tag.prescription_form_medication_title).assertTextContains("Medication 2")
    field(C.Tag.prescription_form_medication_name_field).assertTextContains("Dexamethasone 4 mg")
    node(C.Tag.prescriptionFormMedicationRow(1)).assertDoesNotExist()
  }

  @Test
  fun closedMedication_showsItsNameOrNumber_andASummaryOfWhatIsFilled() {
    setContent(twoMedications)
    // The closed medication → what its row says. The start date is in it, short like the rest
    val cases =
        listOf(
            ondansetron to
                listOf("Ondansetron 8 mg", "1 tablet · Twice a day · from Sep 30, 2026 · 5 days"),
            // Empty fields are left out
            ondansetron.copy(dosage = " ", durationDays = 1) to
                listOf("Twice a day · from Sep 30, 2026 · 1 day"),
            // Without a name, its number
            MedicationDraft(startDate = date) to listOf("Medication 1"),
        )
    for ((closed, said) in cases) {
      composeTestRule.runOnIdle { uiState = filledWith(closed, dexamethasone, open = 1) }
      field(C.Tag.prescriptionFormMedicationRow(0)).assertExists()
      for (text in said) composeTestRule.onNode(hasText(text)).assertExists()
    }
  }

  @Test
  fun closedMedicationBlockedByAnotherFieldDoesNotBlameTheDuration() {
    val longDosage = ondansetron.copy(dosage = "a".repeat(Medication.MAX_TEXT_LENGTH + 1))
    setContent(filledWith(longDosage, dexamethasone, open = 1))

    field(C.Tag.prescriptionFormMedicationRow(0))
        .assertTextContains(string(R.string.prescription_form_medication_check))
    composeTestRule
        .onNodeWithText(string(R.string.prescription_form_duration_check))
        .assertDoesNotExist()
  }

  @Test
  fun closedMedicationIsOneButtonForScreenReaders() {
    setContent(twoMedications)
    val label = context.getString(R.string.prescription_form_edit_medication, "Ondansetron 8 mg")

    // The row itself is the button; the pencil is no longer a second one doing the same
    field(C.Tag.prescriptionFormMedicationRow(0))
        .assert(
            SemanticsMatcher("opens the medication when activated") {
              it.config.getOrNull(SemanticsActions.OnClick)?.label == label
            }
        )
    composeTestRule.onNodeWithContentDescription(label).assertDoesNotExist()
  }

  @Test
  fun eachButton_reportsItsClick() {
    // The last one open, so the middle row is closed and neither first nor last
    setContent(filledWith(ondansetron, dexamethasone, ondansetron, open = 2))

    field(C.Tag.prescriptionFormMedicationRow(1)).performClick()
    field(C.Tag.prescription_form_remove_medication_button).performClick()
    field(C.Tag.prescription_form_add_medication_button).performClick()
    node(C.Tag.prescription_form_save_button).performClick()
    node(C.Tag.prescription_form_back_button).performClick()

    // The row reports its position, Remove the open medication's
    assertEquals(listOf("open=1", "remove=2", "add", "save", "back"), events)
  }

  @Test
  fun addMedicationIsDisabledWhenThePrescriptionIsFull() {
    setContent(filledWith(*Array(Prescription.MAX_MEDICATIONS) { ondansetron }))

    field(C.Tag.prescription_form_add_medication_button).assertIsNotEnabled()
  }

  // ---------- Saving and errors ----------

  @Test
  fun savingShowsASpinnerAndDisablesSaveAndClose() {
    setContent(filled.copy(save = SavePhase.SAVING))

    node(C.Tag.prescription_form_saving).assertExists()
    node(C.Tag.prescription_form_save_button).assertIsNotEnabled()
    node(C.Tag.prescription_form_back_button).assertIsNotEnabled()
  }

  @Test
  fun backIsDisabledOnceSaved() {
    setContent(filled.copy(save = SavePhase.SAVED))

    node(C.Tag.prescription_form_back_button).assertIsNotEnabled()
  }

  @Test
  fun eachSaveError_isShownOnce_withItsOwnMessage() {
    setContent(filled)
    val cases =
        listOf(
            PrescriptionFormError.SAVE_FAILED to R.string.prescription_form_error_save_failed,
            PrescriptionFormError.NOT_SIGNED_IN to R.string.prescription_form_error_not_signed_in,
        )
    for ((error, message) in cases) {
      composeTestRule.runOnIdle { uiState = filled.copy(error = error) }
      composeTestRule.waitForText(string(message))
      composeTestRule.waitForNoText(string(message))
    }

    assertEquals(listOf("errorShown", "errorShown"), events)
  }

  // ---------- Edit mode ----------

  /** The form fields and Save, none of which may show until the saved prescription is read. */
  private fun assertNoForm() {
    node(C.Tag.prescription_form_prescribed_by_field).assertDoesNotExist()
    node(C.Tag.prescription_form_medication_name_field).assertDoesNotExist()
    node(C.Tag.prescription_form_add_medication_button).assertDoesNotExist()
    node(C.Tag.prescription_form_save_button).assertDoesNotExist()
  }

  /** [filled] as a saved prescription being corrected, read as far as [load]. */
  private fun editing(load: PrescriptionFormLoad = PrescriptionFormLoad.READY) =
      filled.copy(isEditing = true, load = load)

  @Test
  fun editingShowsTheEditTitleAndTheSavedPrescription() {
    setContent(editing())

    composeTestRule.onNodeWithText(string(R.string.prescription_form_edit_title)).assertExists()
    composeTestRule
        .onNodeWithText(string(R.string.prescription_form_add_title))
        .assertDoesNotExist()
    field(C.Tag.prescription_form_prescribed_by_field).assertTextContains("Dr. Martin")
    node(C.Tag.prescription_form_save_button).assertIsEnabled()
  }

  @Test
  fun loadingShowsASpinnerInsteadOfTheForm() {
    setContent(editing(PrescriptionFormLoad.LOADING))

    node(C.Tag.prescription_form_loading).assertExists()
    composeTestRule.onNodeWithText(string(R.string.prescription_form_edit_title)).assertExists()
    assertNoForm()
  }

  @Test
  fun backLeavesWhileLoading() {
    setContent(editing(PrescriptionFormLoad.LOADING))

    node(C.Tag.prescription_form_back_button).assertIsEnabled().performClick()

    assertEquals(listOf("back"), events)
  }

  @Test
  fun eachLoadMessage_saysWhyThereIsNoForm_andOnlyAFailureOffersToTryAgain() {
    setContent(editing(PrescriptionFormLoad.NOT_FOUND))
    // What stops the form → the message shown and its title
    val cases =
        listOf(
            Triple(
                PrescriptionFormLoad.NOT_FOUND,
                C.Tag.prescription_form_not_found,
                R.string.prescription_form_not_found_title,
            ),
            Triple(
                PrescriptionFormLoad.NOT_SIGNED_IN,
                C.Tag.prescription_form_not_signed_in,
                R.string.prescriptions_signed_out_title,
            ),
            Triple(
                PrescriptionFormLoad.FAILED,
                C.Tag.prescription_form_load_error,
                R.string.prescription_form_load_error_title,
            ),
        )
    for ((load, tag, title) in cases) {
      composeTestRule.runOnIdle { uiState = editing(load) }
      // The app's shared message state, as on the list and the detail: its tile shows in each
      composeTestRule
          .onNode(
              hasTestTag(C.Tag.message_state_icon) and hasAnyAncestor(hasTestTag(tag)),
              useUnmergedTree = true,
          )
          .assertExists()
      composeTestRule.onNodeWithText(string(title)).assertExists()
      node(C.Tag.prescription_form_loading).assertDoesNotExist()
      assertNoForm()
      // Nothing to retry when it is missing: the form fills in by itself if it arrives later
      val retry = node(C.Tag.prescription_form_retry_button)
      if (load == PrescriptionFormLoad.FAILED) retry.assertExists() else retry.assertDoesNotExist()
    }

    // A Firestore error isn't a connection problem: offline, the cache answers
    composeTestRule.onNodeWithText("connection", substring = true).assertDoesNotExist()
    node(C.Tag.prescription_form_retry_button).performClick()
    assertEquals(listOf("retry"), events)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun loadFailure_retryIsFullyVisibleInLandscape() {
    setContent(editing(PrescriptionFormLoad.FAILED))

    node(C.Tag.prescription_form_retry_button).assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE, fontScale = 2f)
  fun error_retryCanBeReached_onASmallPhoneSidewaysWithTheLargestFont() {
    // Taller than the screen there: the message scrolls so Retry can still be tapped
    setContent(editing(PrescriptionFormLoad.FAILED))
    composeTestRule
        .onNodeWithTag(C.Tag.prescription_form_retry_button)
        .performScrollTo()
        .assertIsFullyVisible()
  }

  @Test
  fun error_spansTheWholeWidth_soItWrapsLikeOnTheOtherPrescriptionScreens() {
    // The message state brings its own side padding: nothing is added around it
    setContent(editing(PrescriptionFormLoad.FAILED))
    val screen = composeTestRule.onRoot().fetchSemanticsNode().boundsInRoot
    val message =
        composeTestRule
            .onNodeWithTag(C.Tag.prescription_form_load_error)
            .fetchSemanticsNode()
            .boundsInRoot
    assertEquals(screen.left, message.left)
    assertEquals(screen.right, message.right)
  }

  // ---------- Reviewing a scan ----------

  private fun of(position: Int, detail: MedicationDetail) =
      ScannedField.OfMedication(position, detail)

  /** [state] read from a scan, with the details [toCheck] left to check. */
  private fun scanned(
      vararg toCheck: ScannedField,
      state: PrescriptionFormUiState = twoMedications,
  ) = state.copy(isScanned = true, toCheck = toCheck.toSet())

  private fun notice() = node(C.Tag.prescription_review_notice)

  // The reasons are merged into their field or row: found in the unmerged tree
  private fun fieldCheck(field: String) =
      composeTestRule.onNodeWithTag(
          C.Tag.prescriptionReviewFieldCheck(field),
          useUnmergedTree = true,
      )

  private fun rowCheck(position: Int) =
      composeTestRule.onNodeWithTag(
          C.Tag.prescriptionReviewRowCheck(position),
          useUnmergedTree = true,
      )

  @Test
  fun theTopBarSitsOnThePaperLakeBand_whenAdding_correctingOrReviewing() = topBarSitsOnTheBand()

  // Sideways, the top bar scrolls with the form: the band goes with it
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun theTopBarSitsOnThePaperLakeBand_inLandscape() = topBarSitsOnTheBand()

  private fun topBarSitsOnTheBand() {
    setContent(empty)
    listOf(
            empty to R.string.prescription_form_add_title,
            filled.copy(isEditing = true) to R.string.prescription_form_edit_title,
            filled.copy(isScanned = true) to R.string.prescription_review_title,
        )
        .forEach { (state, title) ->
          uiState = state
          composeTestRule.waitForIdle()
          val band = node(C.Tag.prescription_form_band).fetchSemanticsNode().boundsInRoot
          val bar = composeTestRule.onNodeWithText(string(title)).fetchSemanticsNode().boundsInRoot
          val close = node(C.Tag.prescription_form_back_button).fetchSemanticsNode().boundsInRoot
          assertEquals(0f, band.top)
          assertTrue("title $bar in the band $band", band.contains(bar.center))
          assertTrue("close $close in the band $band", band.contains(close.center))
        }
  }

  @Test
  fun aScanIsReviewedWithWhatToCheckInTheNotice() {
    // Dexamethasone is open; Ondansetron's frequency, on its closed row, is to check
    setContent(scanned(ScannedField.PrescribedOn, of(0, MedicationDetail.FREQUENCY)))

    composeTestRule.onNodeWithText(string(R.string.prescription_review_title)).assertExists()
    notice().assertTextContains(string(R.string.prescription_review_read), substring = true)
    notice().assertTextContains("2 details need checking", substring = true)
    notice()
        .assertTextContains(
            string(R.string.prescription_review_correct_anything),
            substring = true,
        )
    fieldCheck("prescribed_on")
        .assertTextContains(string(R.string.prescription_review_date_hard_to_read))
    rowCheck(0).assertTextContains(string(R.string.prescription_review_check_frequency))
  }

  @Test
  fun detailsTheScanDidNotFindAreSaidToBeMissing() {
    // No doctor, and Dexamethasone (closed, second) has no dosage
    setContent(
        scanned(
            ScannedField.PrescribedBy,
            of(1, MedicationDetail.DOSAGE),
            state =
                filledWith(ondansetron, dexamethasone).let {
                  it.copy(draft = it.draft.copy(prescribedBy = ""))
                },
        )
    )

    notice().assertTextContains(string(R.string.prescription_review_partly_read), substring = true)
    fieldCheck("prescribed_by").assertTextContains(string(R.string.prescription_review_not_found))
    rowCheck(1).assertTextContains(string(R.string.prescription_review_dosage_not_found))
  }

  @Test
  fun aDateTheScanDidNotFindSaysTodayIsUsed() {
    setContent(scanned(ScannedField.PrescribedOn).copy(dateFound = false))

    // Today's date stands in for the missing one: only part of the prescription was read
    notice().assertTextContains(string(R.string.prescription_review_partly_read), substring = true)
    fieldCheck("prescribed_on")
        .assertTextContains(string(R.string.prescription_review_date_not_found))
  }

  @Test
  fun everyDetailOfTheOpenMedicationCanBeToCheck() {
    setContent(scanned(*MedicationDetail.entries.map { of(0, it) }.toTypedArray(), state = filled))
    val mayDiffer = string(R.string.prescription_review_may_differ)

    for (detail in listOf("name", "dosage", "frequency", "duration")) {
      fieldCheck(detail).assertTextContains(mayDiffer)
    }
    // Not the color alone: each field to check has an icon screen readers name
    composeTestRule
        .onAllNodes(hasContentDescription(string(R.string.prescription_review_needs_checking)))
        .assertCountEquals(4)
    notice().assertTextContains("4 details need checking", substring = true)
  }

  @Test
  fun anEmptyDurationToCheckWasNotFound() {
    setContent(
        scanned(
            of(0, MedicationDetail.DURATION),
            state = filledWith(ondansetron.copy(durationDays = null)),
        )
    )

    fieldCheck("duration").assertTextContains(string(R.string.prescription_review_not_found))
  }

  @Test
  fun theNoticeCountsTheDetailsOfEveryMedication_andTheOpenOneHasNoRowLine() {
    // Dexamethasone is open: its frequency is on its field, Ondansetron's dosage on its row
    setContent(
        scanned(
            ScannedField.PrescribedBy,
            of(0, MedicationDetail.DOSAGE),
            of(1, MedicationDetail.FREQUENCY),
        )
    )

    notice().assertTextContains("3 details need checking", substring = true)
    fieldCheck("frequency").assertExists()
    rowCheck(0).assertExists()
    rowCheck(1).assertDoesNotExist()
  }

  @Test
  fun detailsToCheckDoNotBlockSave() {
    setContent(scanned(ScannedField.PrescribedOn, of(0, MedicationDetail.DOSAGE), state = filled))

    node(C.Tag.prescription_form_save_button).assertIsEnabled().performClick()

    assertEquals(listOf("save"), events)
  }

  @Test
  fun aRowWithSeveralDetailsToCheckSaysHowMany() {
    setContent(scanned(of(0, MedicationDetail.DOSAGE), of(0, MedicationDetail.DURATION)))

    rowCheck(0).assertTextContains("Please check 2 details")
  }

  @Test
  fun aMissingNameOrAnInvalidDurationComesBeforeTheDetailToCheck() {
    setContent(
        scanned(
            of(0, MedicationDetail.NAME),
            of(0, MedicationDetail.DURATION),
            state = filledWith(ondansetron.copy(name = "", durationDays = 0)),
        )
    )

    // Both block Save: their red warning is shown, not the reason to check them
    composeTestRule.onNodeWithText(string(R.string.prescription_form_name_missing)).assertExists()
    composeTestRule
        .onNodeWithText(
            context.getString(
                R.string.prescription_form_duration_invalid,
                Medication.MAX_DURATION_DAYS,
            )
        )
        .assertExists()
    fieldCheck("name").assertDoesNotExist()
    fieldCheck("duration").assertDoesNotExist()
  }

  @Test
  fun aClosedMedicationThatBlocksSaveShowsItsProblemNotWhatToCheck() {
    setContent(
        scanned(
            of(0, MedicationDetail.FREQUENCY),
            state = filledWith(ondansetron.copy(name = ""), dexamethasone, open = 1),
        )
    )

    rowCheck(0).assertDoesNotExist()
  }

  @Test
  fun onceEverythingIsCheckedTheNoticeNoLongerCountsDetails() {
    setContent(filled.copy(isScanned = true))

    notice()
        .assertTextEquals(
            string(R.string.prescription_review_read) +
                " " +
                string(R.string.prescription_review_correct_anything)
        )
    composeTestRule
        .onAllNodes(hasContentDescription(string(R.string.prescription_review_needs_checking)))
        .assertCountEquals(0)
  }

  @Test
  fun theNoticeSaysHowManyMedicationsWereLeftOut() {
    setContent(filled.copy(isScanned = true))
    val cases =
        listOf(
            5 to "5 more medications were read but not added: a prescription holds 20 at most.",
            1 to "1 more medication was read but not added: a prescription holds 20 at most.",
        )
    for ((leftOut, said) in cases) {
      composeTestRule.runOnIdle { uiState = filled.copy(isScanned = true, leftOut = leftOut) }
      notice().assertTextContains(said, substring = true)
    }
  }

  @Test
  fun aFormNotFromAScanIsNotAReview() {
    setContent(filled)

    notice().assertDoesNotExist()
    composeTestRule.onNodeWithText(string(R.string.prescription_form_add_title)).assertExists()
  }

  // ---------- Keyboard ----------

  /** Focuses the duration field, then opens a keyboard [keyboardHeight] pixels tall. */
  private fun focusDurationWithKeyboard(keyboardHeight: Int): SemanticsNodeInteraction {
    val duration = node(C.Tag.prescription_form_duration_field)
    // Focus without a tap: a tap can open the text handle, a window of its own
    duration.performScrollTo().requestFocus()
    composeTestRule.showKeyboard(keyboardHeight)
    return duration
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = PHONE)
  fun keyboardOpenOnDurationKeepsTheFieldAndSaveAboveIt() {
    setContent(filled)
    // PHONE is 844 dp tall at density 3, so 1,000 px is about 333 dp: a tall keyboard.
    for (keyboardHeight in listOf(600, 1000)) {
      try {
        val duration = focusDurationWithKeyboard(keyboardHeight)

        // The toolbar and Save overlap rather than clip the form, so full visibility is not enough.
        duration.assertIsFullyVisible()
        val field = duration.fetchSemanticsNode().boundsInRoot
        val topBar = node(C.Tag.prescription_form_band).fetchSemanticsNode().boundsInRoot
        val save = node(C.Tag.prescription_form_save_button)
        save.assertIsAboveKeyboard(keyboardHeight)
        assertTrue(
            "Field top ${field.top}, top bar ends ${topBar.bottom}",
            field.top >= topBar.bottom,
        )
        val saveTop = save.fetchSemanticsNode().boundsInRoot.top
        assertTrue("Field bottom ${field.bottom}, Save starts $saveTop", field.bottom <= saveTop)
        // A lower field alone can miss missing top padding: also return to the first field.
        val prescriber = node(C.Tag.prescription_form_prescribed_by_field).performScrollTo()
        prescriber.assertIsFullyVisible()
        assertTrue(
            "The first field slips under the toolbar",
            prescriber.fetchSemanticsNode().boundsInRoot.top >= topBar.bottom,
        )
      } catch (failure: AssertionError) {
        throw AssertionError("$keyboardHeight px: ${failure.message}", failure)
      }
      composeTestRule.showKeyboard(0)
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscapeLoadingKeepsTheTitleAndCloseOnScreen() {
    setContent(editing(PrescriptionFormLoad.LOADING))

    composeTestRule
        .onNodeWithText(string(R.string.prescription_form_edit_title))
        .assertIsFullyVisible()
    node(C.Tag.prescription_form_back_button).assertIsFullyVisible()
    node(C.Tag.prescription_form_loading).assertExists()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscapeKeyboardOpenOnDuration_theFieldSaveAndCloseCanBeReachedWhole() {
    setContent(filled)
    val keyboardHeight = 500
    val duration = focusDurationWithKeyboard(keyboardHeight)

    duration.performScrollTo().assertIsFullyVisible()
    duration.assertIsAboveKeyboard(keyboardHeight)
    val save = node(C.Tag.prescription_form_save_button)
    save.performScrollTo().assertIsFullyVisible()
    save.assertIsAboveKeyboard(keyboardHeight)
    node(C.Tag.prescription_form_back_button).performScrollTo().assertIsFullyVisible()
  }

  // ---------- The patient reviews a caregiver's prescription ----------

  private val toConfirm = filled.copy(isEditing = true, review = PrescriptionReview.TO_CONFIRM)

  @Test
  fun toConfirm_asksToCheckIt_thenConfirmOrReject() {
    setContent(toConfirm)

    composeTestRule.onNodeWithText(string(R.string.prescription_confirm_title)).assertExists()
    node(C.Tag.prescription_confirm_notice).assertIsDisplayed()
    node(C.Tag.prescription_form_save_button)
        .assertTextContains(string(R.string.prescription_confirm_save))
        .performClick()
    node(C.Tag.prescription_form_reject_button).performClick()

    // Rejecting asks first: Cancel keeps it, Reject rejects it
    node(C.Tag.prescription_reject_dialog).assertIsDisplayed()
    node(C.Tag.prescription_reject_cancel).performClick()
    node(C.Tag.prescription_reject_dialog).assertDoesNotExist()
    node(C.Tag.prescription_form_reject_button).performClick()
    node(C.Tag.prescription_reject_confirm).performClick()
    assertEquals(
        listOf("save", "reject", "cancelRejection", "reject", "confirmRejection"),
        events,
    )
  }

  @Test
  fun rejectionThatDidntHappen_saysWhy() {
    setContent(toConfirm)
    for ((error, message) in
        listOf(
            PrescriptionFormError.REJECT_FAILED to R.string.prescription_form_error_reject_failed,
            PrescriptionFormError.ALREADY_CONFIRMED to R.string.prescription_form_already_confirmed,
        )) {
      composeTestRule.runOnIdle { uiState = toConfirm.copy(error = error) }
      composeTestRule.waitForText(string(message))
    }
  }

  @Test
  fun aPrescriptionNotToConfirm_hasNoReject() {
    setContent(filled.copy(isEditing = true))

    node(C.Tag.prescription_form_reject_button).assertDoesNotExist()
    node(C.Tag.prescription_confirm_notice).assertDoesNotExist()
    node(C.Tag.prescription_form_save_button)
        .assertTextContains(string(R.string.prescription_form_save))
  }

  // ---------- A caregiver adds for the patient ----------

  @Test
  fun caregiver_titleSaysWhosePrescriptionsItGoesTo() {
    setContent(filled, caregiverOf = "Anne")
    val cases =
        listOf(
            filled to R.string.prescription_form_add_title_for,
            filled.copy(isScanned = true) to R.string.prescription_review_title_for,
        )
    for ((state, title) in cases) {
      uiState = state
      composeTestRule.onNodeWithText(context.getString(title, "Anne")).assertExists()
    }
    composeTestRule
        .onNodeWithText(string(R.string.prescription_form_add_title))
        .assertDoesNotExist()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun toConfirm_landscape_rejectAndConfirmCanBeReached() {
    setContent(toConfirm)

    node(C.Tag.prescription_form_reject_button).performScrollTo().assertIsFullyVisible()
    node(C.Tag.prescription_form_save_button).performScrollTo().assertIsFullyVisible()
  }

  private fun rejectDialog_isFullyVisible() {
    setContent(toConfirm.copy(review = PrescriptionReview.CONFIRMING_REJECTION))

    node(C.Tag.prescription_reject_confirm).assertIsFullyVisible()
    node(C.Tag.prescription_reject_cancel).assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun rejectDialog_landscape_isFullyVisible() = rejectDialog_isFullyVisible()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun rejectDialog_smallLandscape_isFullyVisible() = rejectDialog_isFullyVisible()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun caregiver_landscapeKeyboardOpen_titleCloseAndSaveCanBeScrolledTo() {
    setContent(filled.copy(isScanned = true), caregiverOf = "Anne")
    val keyboardHeight = 500
    composeTestRule.showKeyboard(keyboardHeight)

    composeTestRule
        .onNodeWithText(context.getString(R.string.prescription_review_title_for, "Anne"))
        .performScrollTo()
        .assertIsFullyVisible()
    node(C.Tag.prescription_form_back_button).performScrollTo().assertIsFullyVisible()
    val save = node(C.Tag.prescription_form_save_button)
    save.performScrollTo().assertIsFullyVisible()
    save.assertIsAboveKeyboard(keyboardHeight)
  }

  // ---------- PrescriptionFormScreen ----------

  private val uid = "patient-1"
  private val zone = ZoneId.of("Europe/Zurich")
  private val clock = Clock.fixed(date.atTime(9, 30).atZone(zone).toInstant(), zone)
  private val medications = FakeMedicationRepository()

  /**
   * Shows PrescriptionFormScreen with its view model, for a signed-in user, correcting the saved
   * prescription [prescriptionId] if given.
   */
  private fun setScreen(prescriptionId: String? = null) {
    val viewModel =
        PrescriptionFormViewModel(
            signedIn(uid),
            medications,
            clock = clock,
            prescriptionId = prescriptionId,
        )
    composeTestRule.setContent {
      PrescriptionFormScreen(
          viewModel = viewModel,
          onBack = { events += "back" },
          onSaved = { events += "saved" },
      )
    }
  }

  /**
   * Shows PrescriptionFormScreen with [viewModel] in the activity itself, and returns how to rotate
   * the phone: the activity is recreated, and the screen shown again with the same ViewModel.
   */
  private fun showRotatable(viewModel: PrescriptionFormViewModel): () -> Unit {
    val show = {
      composeTestRule.activity.setContent {
        PrescriptionFormScreen(viewModel = viewModel, onBack = {}, onSaved = {})
      }
    }
    composeTestRule.runOnUiThread(show)
    return {
      composeTestRule.activityRule.scenario.recreate()
      composeTestRule.runOnUiThread(show)
    }
  }

  @Test
  fun screen_savesWhatWasTypedAndLeaves() {
    setScreen()
    node(C.Tag.prescription_form_save_button).assertIsNotEnabled()

    field(C.Tag.prescription_form_prescribed_by_field).performTextInput("Dr. Martin")
    field(C.Tag.prescription_form_medication_name_field).performTextInput("Ondansetron 8 mg")
    field(C.Tag.prescription_form_duration_field).performTextInput("5")
    node(C.Tag.prescription_form_save_button).assertIsEnabled().performClick()

    // Saving runs on the main thread: once Compose is idle, the form has left
    composeTestRule.waitForIdle()
    val saved = medications.prescriptionsOf(uid).single()
    assertEquals("Dr. Martin", saved.prescribedBy)
    assertEquals(date, saved.prescribedOn)
    assertEquals("Ondansetron 8 mg", saved.medications.single().name)
    assertEquals(5, saved.medications.single().durationDays)
    assertEquals(listOf("saved"), events)
  }

  @Test
  fun screen_addingAndRemovingAMedicationUpdatesTheForm() {
    setScreen()
    field(C.Tag.prescription_form_medication_name_field).performTextInput("Ondansetron")

    field(C.Tag.prescription_form_add_medication_button).performClick()

    field(C.Tag.prescription_form_medication_title).assertTextContains("Medication 2")
    field(C.Tag.prescriptionFormMedicationRow(0)).assertTextContains("Ondansetron")
    node(C.Tag.prescription_form_save_button).assertIsNotEnabled()

    field(C.Tag.prescription_form_remove_medication_button).performClick()

    field(C.Tag.prescription_form_medication_name_field).assertTextContains("Ondansetron")
    node(C.Tag.prescription_form_remove_medication_button).assertDoesNotExist()
    node(C.Tag.prescription_form_save_button).assertIsEnabled()
  }

  @Test
  fun screen_blankNameIsStillFlaggedAfterOpeningAnotherMedication() {
    setScreen()
    val missing = string(R.string.prescription_form_name_missing)
    field(C.Tag.prescription_form_medication_name_field).performTextInput("Ond")
    field(C.Tag.prescription_form_medication_name_field).performTextClearance()

    // Leaves the first medication for a new one, then comes back to it
    field(C.Tag.prescription_form_add_medication_button).performClick()
    field(C.Tag.prescriptionFormMedicationRow(0)).performClick()

    // Both the open medication and the closed new one say their name is missing
    composeTestRule.onAllNodesWithText(missing).assertCountEquals(2)
    composeTestRule.onNodeWithText(string(R.string.prescription_form_required)).assertDoesNotExist()
  }

  @Test
  fun screen_backArrowLeavesWithoutSaving() {
    setScreen()
    field(C.Tag.prescription_form_medication_name_field).performTextInput("Ondansetron")

    node(C.Tag.prescription_form_back_button).performClick()

    assertEquals(listOf("back"), events)
    assertTrue(medications.prescriptionsOf(uid).isEmpty())
    assertFalse("saved" in events)
  }

  private val saved =
      Prescription(
          id = "rx-1",
          prescribedBy = "Dr. Martin",
          prescribedOn = date,
          medications =
              listOf(
                  Medication(
                      id = "med-1",
                      prescriptionId = "rx-1",
                      name = "Ondansetron 8 mg",
                      startDate = date,
                  )
              ),
      )

  @Test
  fun screen_editingStartsFromTheSavedPrescriptionAndSavesTheCorrection() {
    medications.seed(uid, saved)
    setScreen(prescriptionId = saved.id)

    composeTestRule.onNodeWithText(string(R.string.prescription_form_edit_title)).assertExists()
    field(C.Tag.prescription_form_prescribed_by_field).assertTextContains("Dr. Martin")
    field(C.Tag.prescription_form_prescribed_by_field).performTextClearance()
    field(C.Tag.prescription_form_prescribed_by_field).performTextInput("Dr. Weber")
    node(C.Tag.prescription_form_save_button).performClick()

    composeTestRule.waitForIdle()
    val corrected = medications.prescriptionsOf(uid).single()
    assertEquals("Dr. Weber", corrected.prescribedBy)
    // The saved medication stays the same medication
    assertEquals("med-1", corrected.medications.single().id)
    assertEquals(listOf("saved"), events)
  }

  @Test
  fun screen_tryAgainReadsThePrescriptionAgainAfterAFailure() {
    medications.seed(uid, saved)
    medications.readError = IllegalStateException("Firestore failed")
    setScreen(prescriptionId = saved.id)
    node(C.Tag.prescription_form_load_error).assertExists()

    medications.readError = null
    node(C.Tag.prescription_form_retry_button).performClick()

    node(C.Tag.prescription_form_load_error).assertDoesNotExist()
    field(C.Tag.prescription_form_prescribed_by_field).assertTextContains("Dr. Martin")
  }

  // ---------- A prescription already saved ----------

  private val savedBefore =
      Prescription(
          id = "presc-1",
          prescribedBy = "Dr. Martin",
          prescribedOn = LocalDate.of(2026, 9, 29),
          medications =
              listOf("Ondansetron 8 mg", "Dexamethasone 4 mg").mapIndexed { i, name ->
                Medication("med-$i", "presc-1", name, startDate = LocalDate.of(2026, 9, 29))
              },
      )

  @Test
  fun alreadySaved_saysWhichPrescription_andOffersBothChoices() {
    val messages =
        mapOf(
            savedBefore to
                "Dr. Martin's prescription from Sep 29, 2026, with the same 2 medications",
            savedBefore.copy(prescribedBy = null, medications = savedBefore.medications.take(1)) to
                "Your prescription from Sep 29, 2026, with the same medication",
        )
    setContent(empty)
    for ((prescription, message) in messages) {
      uiState = empty.copy(alreadySaved = prescription)
      composeTestRule.onNodeWithTag(C.Tag.prescription_already_saved_dialog).assertIsDisplayed()
      composeTestRule
          .onNodeWithText(string(R.string.prescription_already_saved_title))
          .assertIsDisplayed()
      composeTestRule.onNodeWithText(message, substring = true).assertIsDisplayed()
    }
    composeTestRule.onNodeWithTag(C.Tag.prescription_already_saved_keep_editing).performClick()
    composeTestRule.onNodeWithTag(C.Tag.prescription_already_saved_save_anyway).performClick()
    // Back, like tapping outside, goes back to the form
    Espresso.pressBack()
    composeTestRule.runOnIdle {
      assertEquals(listOf("keepEditing", "saveAnyway", "keepEditing"), events)
    }
  }

  /**
   * The longest message (a prescriber and several medications) still leaves both choices visible.
   */
  private fun alreadySaved_showsBothChoicesSideways() {
    setContent(empty.copy(alreadySaved = savedBefore))
    composeTestRule.onNodeWithTag(C.Tag.prescription_already_saved_dialog).assertIsDisplayed()
    composeTestRule
        .onNodeWithTag(C.Tag.prescription_already_saved_keep_editing)
        .assertIsFullyVisible()
    composeTestRule
        .onNodeWithTag(C.Tag.prescription_already_saved_save_anyway)
        .assertIsFullyVisible()
  }

  @Config(qualifiers = LANDSCAPE_PHONE)
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun alreadySaved_onALandscapePhone_showsBothChoices() = alreadySaved_showsBothChoicesSideways()

  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun alreadySaved_onASmallLandscapePhone_showsBothChoices() =
      alreadySaved_showsBothChoicesSideways()

  @Test
  fun aRenewal_isSaidAboveTheForm_withOrWithoutAPrescriber() {
    val notices =
        mapOf(
            savedBefore to
                "Same medications as Dr. Martin's prescription from Sep 29, 2026: this looks like a renewal.",
            savedBefore.copy(prescribedBy = null) to
                "Same medications as your prescription from Sep 29, 2026: this looks like a renewal.",
        )
    setContent(empty)
    composeTestRule.onNodeWithTag(C.Tag.prescription_renewal_notice).assertDoesNotExist()
    for ((prescription, notice) in notices) {
      uiState = empty.copy(renewalOf = prescription)
      composeTestRule.onNodeWithTag(C.Tag.prescription_renewal_notice).assertIsDisplayed()
      composeTestRule.onNodeWithText(notice, substring = true).assertIsDisplayed()
    }
  }

  @Test
  fun caregiver_isWarnedAboutThePatientsPrescription_notTheirOwn() {
    // A prescription without a doctor is named after the patient, in the dialog and the notice
    val withoutDoctor = savedBefore.copy(prescribedBy = null)
    setContent(empty.copy(renewalOf = withoutDoctor), caregiverOf = "Anne")
    composeTestRule
        .onNodeWithText(
            "Same medications as Anne's prescription from Sep 29, 2026",
            substring = true,
        )
        .assertIsDisplayed()

    uiState = empty.copy(alreadySaved = withoutDoctor)
    composeTestRule
        .onNodeWithText(context.getString(R.string.prescription_already_saved_title_for, "Anne"))
        .assertIsDisplayed()
    composeTestRule
        .onNodeWithText("Anne's prescription from Sep 29, 2026", substring = true)
        .assertIsDisplayed()
    val count = withoutDoctor.medications.size
    val yours =
        context.resources.getQuantityString(
            R.plurals.prescription_already_saved,
            count,
            "Sep 29, 2026",
            count,
        )
    for (text in listOf(string(R.string.prescription_already_saved_title), yours)) {
      composeTestRule.onNodeWithText(text).assertDoesNotExist()
    }
  }

  @Test
  fun phoneRotated_whileAskingAboutAPrescriptionAlreadySaved_stillAsks() {
    val medications = FakeMedicationRepository().apply { seed(uid, savedBefore) }
    val draft =
        savedBefore.toDraft().let {
          it.copy(medications = it.medications.map { m -> m.copy(id = null) })
        }
    val viewModel = PrescriptionFormViewModel(signedIn(uid), medications, initialDraft = draft)
    val rotate = showRotatable(viewModel)
    composeTestRule.onNodeWithTag(C.Tag.prescription_form_save_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.prescription_already_saved_dialog).assertIsDisplayed()

    // Rotating recreates the activity; the form's ViewModel survives it
    rotate()

    composeTestRule.onNodeWithTag(C.Tag.prescription_already_saved_dialog).assertIsDisplayed()
    assertEquals(listOf(savedBefore), medications.prescriptionsOf(uid))
  }

  @Test
  fun phoneRotated_whileTyping_keepsWhatWasTyped() {
    val viewModel = PrescriptionFormViewModel(signedIn(uid), FakeMedicationRepository())
    val rotate = showRotatable(viewModel)
    field(C.Tag.prescription_form_prescribed_by_field).performTextInput("Dr. Martin")
    field(C.Tag.prescription_form_medication_name_field).performTextInput("Ondansetron 8 mg")
    field(C.Tag.prescription_form_duration_field).performTextInput("5")

    // Rotating recreates the activity; what was typed is in the ViewModel, which survives it
    rotate()

    field(C.Tag.prescription_form_prescribed_by_field).assertTextContains("Dr. Martin")
    field(C.Tag.prescription_form_medication_name_field).assertTextContains("Ondansetron 8 mg")
    assertEquals("5 days", editableText(C.Tag.prescription_form_duration_field))
  }

  // ---------- A caregiver corrects an existing prescription ----------

  private val caregiverEditing = filled.copy(isEditing = true, pendingAddedByName = "Marc")

  @Test
  fun caregiverEdit_usesPatientTitleAndSave_withoutPatientConfirmationActions() {
    setContent(caregiverEditing, caregiverOf = "Anne", themed = true)
    composeTestRule
        .onNodeWithText(context.getString(R.string.prescription_form_edit_title_for, "Anne"))
        .assertIsDisplayed()
    node(C.Tag.added_by)
        .assertTextEquals(context.getString(R.string.added_by_not_confirmed, "Marc"))
    node(C.Tag.prescription_confirm_notice).assertDoesNotExist()
    node(C.Tag.prescription_form_reject_button).assertDoesNotExist()
    node(C.Tag.prescription_form_save_button)
        .assertTextContains(string(R.string.prescription_form_save))
        .assertIsEnabled()
        .performClick()
    assertTrue("save" in events)
    assertFalse("reject" in events)
  }

  @Test
  fun caregiverEdit_confirmedPrescriptionHasNoPendingNotice() {
    setContent(caregiverEditing.copy(pendingAddedByName = null), caregiverOf = "Anne")
    node(C.Tag.added_by).assertDoesNotExist()
    node(C.Tag.prescription_confirm_notice).assertDoesNotExist()
    node(C.Tag.prescription_form_reject_button).assertDoesNotExist()
  }

  @Test
  fun caregiverEdit_noPermissionShowsFeedback_withoutFieldsOrSave() {
    setContent(
        caregiverEditing.copy(load = PrescriptionFormLoad.NOT_ALLOWED, canChange = false),
        caregiverOf = "Anne",
    )
    node(C.Tag.prescription_form_not_allowed).assertIsDisplayed()
    composeTestRule
        .onNodeWithText(string(R.string.prescription_form_not_allowed_title))
        .assertIsDisplayed()
    composeTestRule
        .onNodeWithText(string(R.string.prescription_form_not_allowed_hint))
        .assertIsDisplayed()
    node(C.Tag.prescription_form_medication_name_field).assertDoesNotExist()
    node(C.Tag.prescription_form_save_button).assertDoesNotExist()
    node(C.Tag.prescription_form_back_button).assertIsDisplayed().performClick()
    assertTrue("back" in events)
  }

  @Test
  fun caregiverEdit_loadingErrorAndMissingStates_doNotOfferSave() {
    setContent(caregiverEditing.copy(load = PrescriptionFormLoad.LOADING), caregiverOf = "Anne")
    node(C.Tag.prescription_form_loading).assertIsDisplayed()
    node(C.Tag.prescription_form_save_button).assertDoesNotExist()
    uiState = caregiverEditing.copy(load = PrescriptionFormLoad.FAILED)
    node(C.Tag.prescription_form_load_error).assertIsDisplayed()
    node(C.Tag.prescription_form_retry_button).performClick()
    assertTrue("retry" in events)
    uiState = caregiverEditing.copy(load = PrescriptionFormLoad.NOT_FOUND)
    node(C.Tag.prescription_form_not_found).assertIsDisplayed()
    node(C.Tag.prescription_form_save_button).assertDoesNotExist()
  }

  @Test
  fun caregiverEdit_keyboardOpen_keepsFieldAndSaveVisible() {
    setContent(caregiverEditing, caregiverOf = "Anne")
    val keyboardHeight = 600
    val duration = focusDurationWithKeyboard(keyboardHeight)
    duration.performScrollTo().assertIsFullyVisible()
    duration.assertIsAboveKeyboard(keyboardHeight)
    node(C.Tag.prescription_form_save_button).assertIsFullyVisible()
    node(C.Tag.prescription_form_save_button).assertIsAboveKeyboard(keyboardHeight)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun caregiverEdit_landscapeKeyboardOpen_fieldTitleCloseAndSaveRemainReachable() {
    setContent(caregiverEditing, caregiverOf = "Anne")
    val keyboardHeight = 500
    val duration = focusDurationWithKeyboard(keyboardHeight)
    duration.performScrollTo().assertIsFullyVisible()
    duration.assertIsAboveKeyboard(keyboardHeight)
    composeTestRule
        .onNodeWithText(context.getString(R.string.prescription_form_edit_title_for, "Anne"))
        .performScrollTo()
        .assertIsFullyVisible()
    node(C.Tag.prescription_form_back_button).performScrollTo().assertIsFullyVisible()
    node(C.Tag.prescription_form_save_button).performScrollTo().assertIsFullyVisible()
    node(C.Tag.prescription_form_save_button).assertIsAboveKeyboard(keyboardHeight)
  }

  // ---------- Look ----------

  /** Where the start date and the duration are, both read after one scroll so they compare. */
  private fun startAndDuration(): Pair<DpRect, DpRect> {
    node(C.Tag.prescription_form_duration_field).performScrollTo()
    return node(C.Tag.prescription_form_start_date_field).getUnclippedBoundsInRoot() to
        node(C.Tag.prescription_form_duration_field).getUnclippedBoundsInRoot()
  }

  @Test
  fun theDoctorAndTheDate_sitInOneCard_namedPrescription() {
    setContent(filled)
    val card = hasAnyAncestor(hasTestTag(C.Tag.prescription_form_prescription_card))
    for (tag in
        listOf(C.Tag.prescription_form_prescribed_by_field, C.Tag.prescription_form_date_field)) {
      composeTestRule.onNode(hasTestTag(tag) and card).assertExists()
    }
    // Its eyebrow is in capitals
    composeTestRule
        .onNode(
            hasText(string(R.string.prescription_form_prescription_section).uppercase()) and card
        )
        .assertExists()
    // The medications are outside it
    composeTestRule
        .onNode(hasTestTag(C.Tag.prescription_form_medication_name_field) and card)
        .assertDoesNotExist()
  }

  @Test
  fun theMedicationsHeading_countsThem_andIsAHeading() {
    setContent(filled)
    for ((state, count) in listOf(filled to 1, twoMedications to 2)) {
      uiState = state
      composeTestRule.waitForIdle()
      node(C.Tag.prescription_form_medications_heading)
          .assertTextEquals(
              context.getString(R.string.prescription_form_medications_heading, count)
          )
          .assert(isHeading())
    }
  }

  @Test
  fun theOpenMedication_andEachClosedOne_areTheirOwnCards() {
    setContent(twoMedications)
    val openCard = hasAnyAncestor(hasTestTag(C.Tag.prescription_form_medication_card))
    for (tag in
        listOf(
            C.Tag.prescription_form_medication_title,
            C.Tag.prescription_form_medication_name_field,
            C.Tag.prescription_form_duration_field,
        )) {
      composeTestRule.onNode(hasTestTag(tag) and openCard).assertExists()
    }
    // The closed medication is a card of its own, not inside the open one
    composeTestRule
        .onNode(hasTestTag(C.Tag.prescriptionFormMedicationRow(0)) and openCard)
        .assertDoesNotExist()
  }

  @Test
  fun startDateAndDuration_shareOneRow_theDateWider() {
    setContent(filled)
    val (start, duration) = startAndDuration()
    assertEquals("same top", start.top.value, duration.top.value, 1f)
    assertTrue("duration after the date", duration.left >= start.right)
    assertTrue("the date wider", start.width > duration.width)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_PHONE)
  fun onASmallPhone_startDateAndDuration_areStacked_soNeitherIsCut() {
    // Side by side on a 320 dp phone, "30 Dec 2026" and "365 days" were cut, with the phone's fonts
    setContent(filled)
    val (start, duration) = startAndDuration()
    assertTrue("duration below the date", duration.top >= start.bottom)
    assertEquals("as wide as the date", start.width.value, duration.width.value, 1f)
    node(C.Tag.prescription_form_save_button).assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(fontScale = 2f)
  fun atTheLargestFont_startDateAndDuration_areStacked_soNeitherIsCut() {
    setContent(filled)
    val (start, duration) = startAndDuration()
    assertTrue("duration below the date", duration.top >= start.bottom)
    assertEquals("as wide as the date", start.width.value, duration.width.value, 1f)
  }

  @Test
  fun aDurationWithAMessage_goesUnderTheDate_soTheMessageHasTheWholeWidth() {
    val invalid = filledWith(ondansetron.copy(durationDays = 0))
    val toCheck = scanned(of(0, MedicationDetail.DURATION), state = filled)
    setContent(invalid)
    for (state in listOf(invalid, toCheck)) {
      uiState = state
      composeTestRule.waitForIdle()
      val (start, duration) = startAndDuration()
      assertTrue("duration below the date", duration.top >= start.bottom)
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun cardsSitOnTheStonePage_inLightTheme() = cardsSitOnTheStonePage(LightLakeColors.stone)

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "night")
  fun cardsSitOnTheStonePage_inDarkTheme() = cardsSitOnTheStonePage(DarkLakeColors.stone)

  private fun cardsSitOnTheStonePage(stone: StoneColors) {
    setContent(filled, themed = true)
    val card = node(C.Tag.prescription_form_prescription_card)
    // Inside the card, in its padding
    assertSameColor("card", stone.card, card.colorAt(8.dp, 8.dp))
    // Left of the card, in the page's gutter
    val top = card.getUnclippedBoundsInRoot().top
    assertSameColor(
        "page",
        stone.page,
        node(C.Tag.prescription_form_screen).colorAt(4.dp, top + 24.dp),
    )
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun theSaveBar_isACardWithRoundedTopCorners_overThePage() {
    setContent(filled, themed = true)
    val bar = node(C.Tag.prescription_form_save_bar)
    val size = bar.getUnclippedBoundsInRoot()
    val stone = LightLakeColors.stone
    // Inside the bar, beside the button
    assertSameColor("bar", stone.card, bar.colorAt(size.width / 2, 4.dp))
    // Its top left corner is rounded: the page shows there
    assertSameColor("corner", stone.page, bar.colorAt(1.dp, 1.dp))
    // Save is in it
    composeTestRule
        .onNode(
            hasTestTag(C.Tag.prescription_form_save_button) and
                hasAnyAncestor(hasTestTag(C.Tag.prescription_form_save_bar))
        )
        .assertExists()
  }

  @Test
  fun reviewing_rejectAndConfirm_shareTheSaveBar() {
    setContent(toConfirm)
    val inBar = hasAnyAncestor(hasTestTag(C.Tag.prescription_form_save_bar))
    for (tag in
        listOf(C.Tag.prescription_form_reject_button, C.Tag.prescription_form_save_button)) {
      composeTestRule.onNode(hasTestTag(tag) and inBar).assertIsDisplayed()
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = PHONE)
  fun reviewing_rejectAndConfirm_sitOnOneLine_aboveTheNavigationBar() {
    setContent(toConfirm)
    val bar = with(composeTestRule.density) { 48.dp.roundToPx() }
    composeTestRule.showNavigationBar(Insets.of(0, 0, 0, bar))
    val reject = node(C.Tag.prescription_form_reject_button).getUnclippedBoundsInRoot()
    val confirm = node(C.Tag.prescription_form_save_button).getUnclippedBoundsInRoot()
    assertEquals("same top", confirm.top.value, reject.top.value, 1f)
    assertEquals("same bottom", confirm.bottom.value, reject.bottom.value, 1f)
    assertRejectAndConfirmKeepTheirWordsWhole()
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun reviewing_sidewaysWithTheBarOnTheRight_rejectKeepsItsGapToConfirm() {
    setContent(toConfirm)
    val bar = with(composeTestRule.density) { 48.dp.roundToPx() }
    composeTestRule.showNavigationBar(Insets.of(0, 0, bar, 0))
    val reject = node(C.Tag.prescription_form_reject_button).getUnclippedBoundsInRoot()
    val confirm = node(C.Tag.prescription_form_save_button).getUnclippedBoundsInRoot()
    assertEquals(Spacing.lg.value, (confirm.left - reject.right).value, 1f)
  }

  /** Fails if a label of Reject or Confirm breaks inside a word ("prescriptio / n"). */
  private fun assertRejectAndConfirmKeepTheirWordsWhole() {
    for (label in listOf(R.string.prescription_reject, R.string.prescription_confirm_save)) {
      composeTestRule
          .onNodeWithText(context.getString(label), useUnmergedTree = true)
          .assertNoWordIsCut()
    }
  }

  /**
   * Fails unless, above a 48 dp navigation bar, Reject sits above Confirm, as wide as it, and both
   * keep their words whole: what a bar too narrow for both side by side shows.
   */
  private fun assertRejectGoesAboveConfirm_aboveTheNavigationBar() {
    setContent(toConfirm)
    val bar = with(composeTestRule.density) { 48.dp.roundToPx() }
    composeTestRule.showNavigationBar(Insets.of(0, 0, 0, bar))
    assertRejectAndConfirmKeepTheirWordsWhole()
    val reject = node(C.Tag.prescription_form_reject_button).getUnclippedBoundsInRoot()
    val confirm = node(C.Tag.prescription_form_save_button).getUnclippedBoundsInRoot()
    val screen = composeTestRule.onRoot().getUnclippedBoundsInRoot()
    assertTrue("Reject above Confirm", reject.bottom <= confirm.top)
    assertEquals("as wide as Confirm", confirm.width.value, reject.width.value, 1f)
    val barTop = screen.bottom - with(composeTestRule.density) { bar.toDp() }
    assertTrue("Confirm above the bar", confirm.bottom <= barTop)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = PHONE, fontScale = 2f)
  fun reviewing_atTheLargestFont_rejectGoesAboveConfirm() =
      assertRejectGoesAboveConfirm_aboveTheNavigationBar()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_PHONE)
  fun reviewing_onASmallPhone_rejectGoesAboveConfirm() =
      assertRejectGoesAboveConfirm_aboveTheNavigationBar()

  @Test
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE, fontScale = 2f)
  fun reviewing_stackedWithTheBarOnTheRight_rejectAndConfirmShareTheirEdges() {
    setContent(toConfirm)
    val bar = with(composeTestRule.density) { 48.dp.roundToPx() }
    composeTestRule.showNavigationBar(Insets.of(0, 0, bar, 0))
    val reject = node(C.Tag.prescription_form_reject_button).getUnclippedBoundsInRoot()
    val confirm = node(C.Tag.prescription_form_save_button).getUnclippedBoundsInRoot()
    assertTrue("stacked", reject.bottom <= confirm.top)
    assertEquals("same left", confirm.left.value, reject.left.value, 1f)
    assertEquals("same right", confirm.right.value, reject.right.value, 1f)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE, fontScale = 2f)
  fun reviewing_inLandscapeAtTheLargestFont_rejectAndConfirmCanBeReachedWhole() {
    setContent(toConfirm)
    node(C.Tag.prescription_form_reject_button).performScrollTo().assertIsFullyVisible()
    node(C.Tag.prescription_form_save_button).performScrollTo().assertIsFullyVisible()
    assertRejectAndConfirmKeepTheirWordsWhole()
  }

  // ---------- Reminders ----------

  private fun hours(vararg hours: Int) = hours.map { LocalTime.of(it, 0) }

  /** [filled] with the open medication taken [frequency], reminded at [times]. */
  private fun reminded(times: List<LocalTime>, frequency: String = "Twice a day") =
      filledWith(ondansetron.copy(frequency = frequency, reminderTimes = times))

  private fun reminderTime(index: Int) = node(C.Tag.medicationReminderTime(index)).performScrollTo()

  @Test
  fun confirmationKeepsTheReminderTimeAcrossDisplayFormats() {
    val time = LocalTime.of(18, 0)
    var clock by mutableStateOf(TimeFormatPreference.TWELVE_HOUR)
    composeTestRule.setContent {
      val formats = DateTimeFormats(Locale.US, "MMM d, y", true, timeChoice = clock)
      CompositionLocalProvider(LocalDateTimeFormats provides formats) {
        MedicationReminders(
            ondansetron.copy(reminderTimes = listOf(time)),
            ReminderActions(onTimeChange = { index, value -> events += "time=$index,$value" }),
            caregiverOf = null,
        )
      }
    }

    node(C.Tag.medicationReminderTime(0)).assertTextContains("6:00 PM").performClick()
    node(C.Tag.medication_reminders_picker_confirm).performClick()
    composeTestRule.runOnIdle { clock = TimeFormatPreference.TWENTY_FOUR_HOUR }
    node(C.Tag.medicationReminderTime(0)).assertTextContains("18:00").performClick()
    node(C.Tag.medication_reminders_picker_confirm).performClick()
    assertEquals(listOf("time=0,18:00", "time=0,18:00"), events)
  }

  @Test
  fun reminders_areOffAtFirst_thenOneTimePerDose() {
    setContent(filled)
    node(C.Tag.medication_reminders_switch).performScrollTo().assertIsOff()
    composeTestRule.onNodeWithText(string(R.string.medication_reminders_off)).assertIsDisplayed()
    node(C.Tag.medicationReminderTime(0)).assertDoesNotExist()
    composeTestRule
        .onNodeWithText(string(R.string.medication_reminders_only_help))
        .assertDoesNotExist()

    node(C.Tag.medication_reminders_switch).performClick()

    assertEquals(listOf("remind=true"), events)
    node(C.Tag.medication_reminders_switch).assertIsOn()
    reminderTime(0).assertTextContains("9:00 AM")
    reminderTime(1).assertTextContains("6:00 PM")
    composeTestRule.onNodeWithText("2 a day").assertIsDisplayed()
    composeTestRule
        .onNodeWithText(string(R.string.medication_reminders_only_help))
        .performScrollTo()
        .assertIsDisplayed()
    // With a count, the frequency decides how many: no adding or removing
    node(C.Tag.medication_reminders_add_time).assertDoesNotExist()
    node(C.Tag.medicationReminderRemove(0)).assertDoesNotExist()
  }

  @Test
  fun withoutAFrequency_timesCanBeAddedAndRemoved() {
    setContent(reminded(hours(9, 20), frequency = ""), themed = true)
    node(C.Tag.medication_reminders_add_time).performScrollTo()
    node(C.Tag.medication_reminders_add_time).performScrollTo().performClick()
    // TalkBack says which one it removes
    node(C.Tag.medicationReminderRemove(1))
        .performScrollTo()
        .assert(hasContentDescription("Remove Reminder 2"))
        .performClick()

    assertEquals(listOf("addTime", "removeTime=1"), events)
  }

  @Test
  fun aTimeIsChangedInThePicker_andTheSameTimeTwiceIsFlagged() {
    setContent(reminded(hours(9, 18)))

    reminderTime(1).performClick()
    node(C.Tag.medication_reminders_picker).assertIsDisplayed()
    node(C.Tag.medication_reminders_picker_cancel).performClick()
    node(C.Tag.medication_reminders_picker).assertDoesNotExist()
    assertEquals(emptyList<String>(), events)

    // The picker starts on the field's time: OK keeps 18:00
    reminderTime(1).performClick()
    node(C.Tag.medication_reminders_picker_confirm).performClick()
    assertEquals(listOf("time=1,18:00"), events)
    node(C.Tag.medication_reminders_picker).assertDoesNotExist()

    uiState = reminded(hours(9, 9))
    composeTestRule
        .onNodeWithText(context.getString(R.string.medication_reminders_repeated, "9:00 AM"))
        .performScrollTo()
        .assertIsDisplayed()
  }

  @Test
  fun aFrequencyTheAppCantRead_asksForTheFirstTime() {
    setContent(reminded(emptyList(), frequency = "Once a week"))

    // Cancelled: reminders stay off
    node(C.Tag.medication_reminders_switch).performScrollTo().performClick()
    node(C.Tag.medication_reminders_picker_cancel).performClick()
    node(C.Tag.medication_reminders_picker).assertDoesNotExist()
    node(C.Tag.medication_reminders_switch).assertIsOff()
    assertEquals(emptyList<String>(), events)

    // Chosen: it is the first reminder, and nothing was suggested before
    node(C.Tag.medication_reminders_switch).performClick()
    node(C.Tag.medication_reminders_picker_confirm).performClick()
    assertEquals(listOf("time=0,09:00"), events)
    node(C.Tag.medication_reminders_switch).assertIsOn()
    reminderTime(0).assertTextContains("9:00 AM")
  }

  @Test
  fun aCaregiver_seesThatThePatientChoosesTheReminders() {
    setContent(filled, caregiverOf = "Anne")

    composeTestRule
        .onNodeWithText(context.getString(R.string.medication_reminders_by_patient, "Anne"))
        .performScrollTo()
        .assertIsDisplayed()
    node(C.Tag.medication_reminders_switch).assertDoesNotExist()
  }

  @Test
  fun aClosedMedication_saysWhenItIsReminded() {
    setContent(filledWith(ondansetron.copy(reminderTimes = hours(9, 18)), dexamethasone, open = 1))

    composeTestRule
        .onNodeWithText("Reminders 9:00 AM, 6:00 PM", substring = true)
        .assertIsDisplayed()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun reminders_landscape_canBeReached() {
    setContent(reminded(hours(9), frequency = ""))

    node(C.Tag.medication_reminders_switch).performScrollTo().assertIsFullyVisible()
    reminderTime(0).assertIsFullyVisible()
    node(C.Tag.medication_reminders_add_time).performScrollTo().assertIsFullyVisible()
  }

  private fun reminderPicker_isFullyVisible() {
    setContent(reminded(hours(9)))
    reminderTime(0).performClick()

    node(C.Tag.medication_reminders_picker_confirm).assertIsFullyVisible()
    node(C.Tag.medication_reminders_picker_cancel).assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun reminderPicker_landscape_isFullyVisible() = reminderPicker_isFullyVisible()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun reminderPicker_smallLandscape_isFullyVisible() = reminderPicker_isFullyVisible()

  @Test
  fun aCaregiver_seesThePatientsReminders_withoutChangingThem() {
    setContent(reminded(hours(9, 18)), caregiverOf = "Anne")

    composeTestRule
        .onNodeWithText("Anne's reminders: 9:00 AM · 6:00 PM. Only Anne can change them.")
        .performScrollTo()
        .assertIsDisplayed()
    node(C.Tag.medication_reminders_switch).assertDoesNotExist()
    node(C.Tag.medicationReminderTime(0)).assertDoesNotExist()
  }

  @Test
  fun anOpenPicker_staysOpenWhenThePhoneRotates() {
    val restoration = StateRestorationTester(composeTestRule)
    restoration.setContent {
      MedicationReminders(
          ondansetron.copy(reminderTimes = hours(9, 18)),
          ReminderActions(),
          caregiverOf = null,
      )
    }
    node(C.Tag.medicationReminderTime(1)).performClick()

    restoration.emulateSavedInstanceStateRestore()

    node(C.Tag.medication_reminders_picker).assertIsDisplayed()
  }

  @Test
  fun eachChange_reachesTheViewModel() {
    val viewModel = PrescriptionFormViewModel(signedIn(uid), FakeMedicationRepository())
    composeTestRule.setContent {
      PrescriptionFormScreen(viewModel = viewModel, onBack = {}, onSaved = {})
    }
    val times = { viewModel.uiState.value.draft.medications.single().reminderTimes }

    // No frequency: one suggested time, then one added and the first removed
    node(C.Tag.medication_reminders_switch).performScrollTo().performClick()
    node(C.Tag.medication_reminders_add_time).performScrollTo().performClick()
    assertEquals(hours(9, 13), times())
    node(C.Tag.medicationReminderRemove(0)).performScrollTo().performClick()
    assertEquals(hours(13), times())

    // A frequency the app can't read: the time chosen in the picker is the first reminder
    node(C.Tag.medication_reminders_switch).performScrollTo().performClick()
    field(C.Tag.prescription_form_frequency_field).performTextInput("Once a week")
    node(C.Tag.medication_reminders_switch).performScrollTo().performClick()
    node(C.Tag.medication_reminders_picker_confirm).performClick()
    assertEquals(hours(9), times())
  }

  @Test
  fun phoneRotated_keepsTheReminders() {
    val viewModel = PrescriptionFormViewModel(signedIn(uid), FakeMedicationRepository())
    val rotate = showRotatable(viewModel)
    field(C.Tag.prescription_form_frequency_field).performTextInput("Twice a day")
    node(C.Tag.medication_reminders_switch).performScrollTo().performClick()

    rotate()

    node(C.Tag.medication_reminders_switch).performScrollTo().assertIsOn()
    reminderTime(1).assertTextContains("6:00 PM")
  }
}
