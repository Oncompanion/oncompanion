// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>
// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.ui.prescription

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.carecircle.FollowedPatient
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.medication.FakeMedicationRepository
import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.medication.PrescriptionConfirmation
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.SMALL_LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.common.DeletePhase
import com.github.se.oncompanion.ui.showNavigationBar
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of [PrescriptionDetailScreen]. */
@RunWith(AndroidJUnit4::class)
class PrescriptionDetailScreenTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()

  private val ondansetron =
      Medication(
          id = "m1",
          prescriptionId = "chemo",
          name = "Ondansetron 8 mg",
          dosage = "1 tablet",
          frequency = "Twice a day",
          startDate = LocalDate.of(2026, 9, 29),
          durationDays = 5,
      )

  /** Only the name: no dosage, no frequency, no end. */
  private val dexamethasone =
      Medication(
          id = "m2",
          prescriptionId = "chemo",
          name = "Dexamethasone 4 mg",
          startDate = LocalDate.of(2026, 10, 1),
      )

  private val chemo =
      Prescription(
          id = "chemo",
          prescribedBy = "Dr. Martin",
          prescribedOn = LocalDate.of(2026, 9, 29),
          medications = listOf(ondansetron, dexamethasone),
      )

  private val loading = PrescriptionDetailUiState()

  /** Wednesday 30 September 2026: Ondansetron is taken, Dexamethasone starts tomorrow. */
  private val today = LocalDate.of(2026, 9, 30)
  private val shown =
      PrescriptionDetailUiState(prescription = chemo, load = PrescriptionsLoad.SHOWN, today = today)

  private fun setContent(
      state: PrescriptionDetailUiState,
      onBack: () -> Unit = {},
      onRetry: () -> Unit = {},
      onEdit: () -> Unit = {},
      onDelete: () -> Unit = {},
      onConfirmDelete: () -> Unit = {},
      onCancelDelete: () -> Unit = {},
  ) {
    composeTestRule.setContent {
      PrescriptionDetailContent(
          uiState = state,
          onBack = onBack,
          onRetry = onRetry,
          onEdit = onEdit,
          onDelete = onDelete,
          onConfirmDelete = onConfirmDelete,
          onCancelDelete = onCancelDelete,
      )
    }
  }

  private fun assertTextInside(text: String, parentTag: String) {
    composeTestRule
        .onNode(hasText(text) and hasAnyAncestor(hasTestTag(parentTag)), useUnmergedTree = true)
        .assertExists()
  }

  private fun signedIn(uid: String) =
      FakeAuthRepository(onSignIn = { AuthUser(uid = uid) }).also {
        runBlocking { it.signInWithGoogle("token") }
      }

  // ----- States -----

  @Test
  fun everyState_showsTheTitleAndABackButtonThatCallsBack() {
    var backs = 0
    setContent(loading, onBack = { backs++ })

    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_screen).assertIsDisplayed()
    composeTestRule
        .onNodeWithText(context.getString(R.string.prescription_detail_title))
        .assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_back_button).performClick()

    assertEquals(1, backs)
  }

  @Test
  fun loading_showsOnlyTheProgress() {
    setContent(loading)

    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_loading).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_content).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_error).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_not_found).assertDoesNotExist()
  }

  @Test
  fun error_showsRetry_whichCallsBack() {
    var retries = 0
    setContent(
        PrescriptionDetailUiState(load = PrescriptionsLoad.FAILED),
        onRetry = { retries++ },
    )

    assertTextInside(
        context.getString(R.string.prescription_detail_error_title),
        C.Tag.prescription_detail_error,
    )
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_content).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_retry_button).performClick()

    assertEquals(1, retries)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun error_retryIsFullyVisibleInLandscape() {
    setContent(PrescriptionDetailUiState(load = PrescriptionsLoad.FAILED))

    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_retry_button).assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE, fontScale = 2f)
  fun error_retryCanBeReached_onASmallPhoneSidewaysWithTheLargestFont() {
    // Taller than the screen there: the message scrolls so Retry can still be tapped
    setContent(PrescriptionDetailUiState(load = PrescriptionsLoad.FAILED))
    composeTestRule
        .onNodeWithTag(C.Tag.prescription_detail_retry_button)
        .performScrollTo()
        .assertIsFullyVisible()
  }

  @Test
  fun error_spansTheWholeWidth_soItWrapsLikeOnTheOtherPrescriptionScreens() {
    // The message state brings its own side padding: nothing is added around it
    setContent(PrescriptionDetailUiState(load = PrescriptionsLoad.FAILED))
    val screen = composeTestRule.onRoot().fetchSemanticsNode().boundsInRoot
    val message =
        composeTestRule
            .onNodeWithTag(C.Tag.prescription_detail_error)
            .fetchSemanticsNode()
            .boundsInRoot
    assertEquals(screen.left, message.left)
    assertEquals(screen.right, message.right)
  }

  @Test
  fun error_neverBlamesTheConnection() {
    setContent(PrescriptionDetailUiState(load = PrescriptionsLoad.FAILED))

    composeTestRule.onNodeWithText("connection", substring = true).assertDoesNotExist()
  }

  @Test
  fun everyMessage_isTheSharedMessageState() {
    // The app's shared message state, as on the list and the form: its tile shows in each
    var state by mutableStateOf(PrescriptionDetailUiState(load = PrescriptionsLoad.FAILED))
    setContentOf { state }
    val cases =
        listOf(
            PrescriptionDetailUiState(load = PrescriptionsLoad.FAILED) to
                C.Tag.prescription_detail_error,
            PrescriptionDetailUiState(load = PrescriptionsLoad.SHOWN) to
                C.Tag.prescription_detail_not_found,
            PrescriptionDetailUiState(load = PrescriptionsLoad.NO_ACCESS) to
                C.Tag.prescription_detail_no_access,
        )
    for ((shown, tag) in cases) {
      composeTestRule.runOnIdle { state = shown }
      composeTestRule
          .onNode(
              hasTestTag(C.Tag.message_state_icon) and hasAnyAncestor(hasTestTag(tag)),
              useUnmergedTree = true,
          )
          .assertExists()
    }
  }

  /** Like [setContent], with a state the test can change. */
  private fun setContentOf(state: () -> PrescriptionDetailUiState) {
    composeTestRule.setContent {
      PrescriptionDetailContent(
          uiState = state(),
          onBack = {},
          onRetry = {},
          onEdit = {},
          onDelete = {},
          onConfirmDelete = {},
          onCancelDelete = {},
      )
    }
  }

  @Test
  fun notFound_saysItNoLongerExists_withoutRetry() {
    setContent(PrescriptionDetailUiState(load = PrescriptionsLoad.SHOWN))

    assertTextInside(
        context.getString(R.string.prescription_detail_not_found_title),
        C.Tag.prescription_detail_not_found,
    )
    assertTextInside(
        context.getString(R.string.prescription_detail_not_found_hint),
        C.Tag.prescription_detail_not_found,
    )
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_retry_button).assertDoesNotExist()
  }

  @Test
  fun noAccess_saysWhy_evenAfterTheCaregiverLeft() {
    var state by
        mutableStateOf(
            PrescriptionDetailUiState(load = PrescriptionsLoad.NO_ACCESS, canChange = false)
        )
    var caregiverOf: String? by mutableStateOf(null)
    composeTestRule.setContent {
      PrescriptionDetailContent(
          uiState = state,
          onBack = {},
          onRetry = {},
          onEdit = {},
          onDelete = {},
          onConfirmDelete = {},
          onCancelDelete = {},
          caregiverOf = caregiverOf,
      )
    }
    // Signed out, patient or caregiver: "You're signed out", even while the patient's name is
    // still known. Signed in but no longer in the circle (a caregiver): "no longer in the care
    // circle", named or not, since leave() clears the name before Whose care?
    val anne = "Anne"
    val cases =
        listOf(
            Triple(
                PrescriptionDetailUiState(
                    load = PrescriptionsLoad.NOT_SIGNED_IN,
                    canChange = false,
                ),
                null as String?,
                signedOut,
            ),
            Triple(
                PrescriptionDetailUiState(
                    load = PrescriptionsLoad.NOT_SIGNED_IN,
                    canChange = false,
                ),
                anne,
                signedOut,
            ),
            Triple(
                PrescriptionDetailUiState(load = PrescriptionsLoad.NO_ACCESS, canChange = false),
                anne,
                removedFrom(anne),
            ),
            Triple(
                PrescriptionDetailUiState(load = PrescriptionsLoad.NO_ACCESS, canChange = false),
                null,
                removedUnnamed,
            ),
            Triple(
                PrescriptionDetailUiState(load = PrescriptionsLoad.NOT_SHARED, canChange = false),
                null,
                removedUnnamed,
            ),
        )
    for ((shown, patient, texts) in cases) {
      composeTestRule.runOnIdle {
        state = shown
        caregiverOf = patient
      }
      assertTextInside(texts.first, C.Tag.prescription_detail_no_access)
      assertTextInside(texts.second, C.Tag.prescription_detail_no_access)
      // Never a title with no name, never a Retry that can't work
      composeTestRule.onNodeWithTag(C.Tag.not_shared).assertDoesNotExist()
      composeTestRule.onNodeWithTag(C.Tag.prescription_detail_retry_button).assertDoesNotExist()
      composeTestRule
          .onNode(hasText(" doesn't", substring = true), useUnmergedTree = true)
          .assertDoesNotExist()
    }
  }

  private val signedOut
    get() =
        context.getString(R.string.prescriptions_signed_out_title) to
            context.getString(R.string.prescriptions_signed_out_hint)

  private val removedUnnamed
    get() =
        context.getString(R.string.prescriptions_no_access_title_unnamed) to
            context.getString(R.string.prescriptions_no_access_hint_unnamed)

  private fun removedFrom(patient: String) =
      context.getString(R.string.prescriptions_no_access_title_for, patient) to
          context.getString(R.string.prescriptions_no_access_hint_for, patient)

  @Test
  fun shown_isTitledByWhoPrescribedIt_thenWhen() {
    setContent(shown)

    composeTestRule
        .onNodeWithTag(C.Tag.prescription_detail_prescribed_by)
        .assertTextEquals("Dr. Martin")
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_date).assertTextEquals("Sep 29, 2026")
    assert(yOf(C.Tag.prescription_detail_prescribed_by) < yOf(C.Tag.prescription_detail_date))
  }

  @Test
  fun withoutPrescriber_theTitleIsTheMedicationNames() {
    setContent(shown.copy(prescription = chemo.copy(prescribedBy = null)))

    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_prescribed_by).assertDoesNotExist()
    assertTextInside("Ondansetron 8 mg, Dexamethasone 4 mg", C.Tag.prescription_detail_content)
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_date).assertIsDisplayed()
  }

  @Test
  fun blankPrescriber_isTreatedAsMissing() {
    setContent(shown.copy(prescription = chemo.copy(prescribedBy = "  ")))

    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_prescribed_by).assertDoesNotExist()
  }

  @Test
  fun medications_haveAHeadingWithTheirCount_thenEachOneInOrder() {
    setContent(shown)

    composeTestRule
        .onNodeWithTag(C.Tag.prescription_detail_medications_header)
        .assertTextEquals("Medications (2)")
    composeTestRule
        .onNode(
            hasTestTag(C.Tag.prescription_detail_medications_header) and isHeading(),
            useUnmergedTree = true,
        )
        .assertExists()
    val header = yOf(C.Tag.prescription_detail_medications_header)
    val first = yOf(C.Tag.prescriptionDetailMedication("m1"))
    val second = yOf(C.Tag.prescriptionDetailMedication("m2"))
    assert(header < first && first < second) { "Expected header, m1, m2: $header, $first, $second" }
  }

  @Test
  fun medication_showsEverySavedField_underItsLabel() {
    setContent(shown)

    val tag = C.Tag.prescriptionDetailMedication("m1")
    for (text in
        listOf(
            "Ondansetron 8 mg",
            "Dosage",
            "1 tablet",
            "Frequency",
            "Twice a day",
            "Start date",
            "Sep 29, 2026",
            "Duration",
            "5 days, until Oct\u00A03",
        )) {
      assertTextInside(text, tag)
    }
  }

  @Test
  fun medicationWithOnlyItsName_showsOnlyItsStartDate() {
    setContent(shown)

    val tag = C.Tag.prescriptionDetailMedication("m2")
    assertTextInside("Dexamethasone 4 mg", tag)
    assertTextInside("Oct 1, 2026", tag)
    for (label in listOf("Dosage", "Frequency", "Duration")) {
      composeTestRule
          .onNode(hasText(label) and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true)
          .assertDoesNotExist()
    }
  }

  @Test
  fun eachField_isReadWithItsLabel() {
    val reminded = ondansetron.copy(reminderTimes = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)))
    setContent(shown.copy(prescription = chemo.copy(medications = listOf(reminded))))

    composeTestRule.onNode(hasText("Dosage") and hasText("1 tablet")).assertExists()
    composeTestRule
        .onNode(hasText("Frequency") and hasText("Twice a day") and hasText("8:00 AM · 8:00 PM"))
        .assertExists()
  }

  @Test
  fun blankDosageAndFrequency_areLeftOut() {
    val blank = ondansetron.copy(dosage = "  ", frequency = " ")
    setContent(shown.copy(prescription = chemo.copy(medications = listOf(blank))))

    val tag = C.Tag.prescriptionDetailMedication("m1")
    for (label in listOf("Dosage", "Frequency")) {
      composeTestRule
          .onNode(hasText(label) and hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true)
          .assertDoesNotExist()
    }
  }

  @Test
  fun oneDayDuration_isSingular() {
    val oneDay = ondansetron.copy(dosage = null, frequency = null, durationDays = 1)
    setContent(shown.copy(prescription = chemo.copy(medications = listOf(oneDay))))

    assertTextInside("1 day, until Sep\u00A029", C.Tag.prescriptionDetailMedication("m1"))
  }

  @Test
  fun reminderTimes_goUnderTheFrequency() {
    val reminded = ondansetron.copy(reminderTimes = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)))
    setContent(shown.copy(prescription = chemo.copy(medications = listOf(reminded))))

    assertTextInside("8:00 AM · 8:00 PM", C.Tag.prescriptionDetailMedication("m1"))
  }

  @Test
  fun eachMedication_saysWhereItIsToday_andTheHeaderHowManyAreActive() {
    setContent(shown)

    composeTestRule
        .onNodeWithTag(C.Tag.prescriptionDetailMedicationStatus("m1"), useUnmergedTree = true)
        .assertTextEquals("Active · until Oct 3")
    composeTestRule
        .onNodeWithTag(C.Tag.prescriptionDetailMedicationStatus("m2"), useUnmergedTree = true)
        .assertTextEquals("Starts Oct 1")
    composeTestRule
        .onNodeWithTag(C.Tag.prescription_detail_status, useUnmergedTree = true)
        .assertTextEquals("1 of 2 medications active")
  }

  @Test
  fun aMedicationWithoutAnEnd_countsAsActive() {
    val ongoing = ondansetron.copy(durationDays = null)
    setContent(shown.copy(prescription = chemo.copy(medications = listOf(ongoing))))

    composeTestRule
        .onNodeWithTag(C.Tag.prescription_detail_status, useUnmergedTree = true)
        .assertTextEquals("1 medication active")
  }

  @Test
  fun withNoMedicationActive_theHeaderSaysNothingOfIt() {
    setContent(shown.copy(today = LocalDate.of(2026, 9, 1)))

    composeTestRule
        .onNodeWithTag(C.Tag.prescription_detail_status, useUnmergedTree = true)
        .assertDoesNotExist()
  }

  @Test
  fun thePlanningNote_isForThePatientOnly() {
    val note = context.getString(R.string.prescription_detail_planning_note)
    setContent(shown)
    composeTestRule
        .onNodeWithTag(C.Tag.prescription_detail_content)
        .performScrollToNode(hasText(note))
    composeTestRule.onNodeWithText(note).assertIsDisplayed()
  }

  @Test
  fun thePlanningNote_isntShownToACaregiver() {
    setCaregiverContent(shown)

    composeTestRule
        .onNodeWithText(context.getString(R.string.prescription_detail_planning_note))
        .assertDoesNotExist()
  }

  @Test
  fun longPrescription_canBeScrolledToItsLastMedication() {
    val many = (1..20).map { ondansetron.copy(id = "m$it", name = "Medication $it") }
    setContent(shown.copy(prescription = chemo.copy(medications = many)))

    composeTestRule
        .onNodeWithTag(C.Tag.prescription_detail_content)
        .performScrollToNode(hasTestTag(C.Tag.prescriptionDetailMedication("m20")))

    composeTestRule.onNodeWithTag(C.Tag.prescriptionDetailMedication("m20")).assertIsDisplayed()
  }

  // ----- Edit -----

  @Test
  fun shown_editButtonOpensTheForm() {
    var edits = 0
    setContent(shown, onEdit = { edits++ })

    composeTestRule
        .onNodeWithTag(C.Tag.prescription_detail_edit_button)
        .assertIsDisplayed()
        .performClick()

    assertEquals(1, edits)
    assertTextInside(
        context.getString(R.string.prescription_detail_edit),
        C.Tag.prescription_detail_edit_button,
    )
  }

  @Test
  fun editButton_onlyWhileThePrescriptionIsShown() {
    listOf(
            loading,
            PrescriptionDetailUiState(load = PrescriptionsLoad.FAILED),
            PrescriptionDetailUiState(load = PrescriptionsLoad.SHOWN),
            // A read error after it was shown: what is on screen may be out of date
            shown.copy(load = PrescriptionsLoad.FAILED),
        )
        .forEach { state -> assertEquals("Edit for $state", false, state.canEdit) }
    setContent(loading)

    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_edit_button).assertDoesNotExist()
  }

  @Test
  fun editButton_staysOnScreenWithALongPrescription() {
    val many = (1..20).map { ondansetron.copy(id = "m$it", name = "Medication $it") }
    setContent(shown.copy(prescription = chemo.copy(medications = many)))

    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_edit_button).assertIsDisplayed()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun shortWindow_actionsComeAfterALongPrescription_soItKeepsTheWholeHeight() {
    val many = (1..20).map { ondansetron.copy(id = "m$it", name = "Medication $it") }
    setContent(shown.copy(prescription = chemo.copy(medications = many)))

    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_edit_button).assertIsNotDisplayed()

    composeTestRule
        .onNodeWithTag(C.Tag.prescription_detail_content)
        .performScrollToNode(hasTestTag(C.Tag.prescription_detail_edit_button))

    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_edit_button).assertIsDisplayed()
  }

  // ----- Delete -----

  private val confirming = shown.copy(delete = DeletePhase.CONFIRMING)

  @Test
  fun shown_deleteIsTheTrashInTheTopBar_andAsksForConfirmation() {
    var deletes = 0
    setContent(shown, onDelete = { deletes++ })

    composeTestRule
        .onNodeWithContentDescription(context.getString(R.string.prescription_detail_delete))
        .assertIsDisplayed()
    // Up with the back arrow, away from Edit at the bottom
    assert(
        yOf(C.Tag.prescription_detail_delete_button) < yOf(C.Tag.prescription_detail_edit_button)
    )
    assert(
        yOf(C.Tag.prescription_detail_delete_button) < yOf(C.Tag.prescription_detail_prescribed_by)
    )
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_delete_button).performClick()

    assertEquals(1, deletes)
    composeTestRule.onNodeWithTag(C.Tag.prescription_delete_dialog).assertDoesNotExist()
  }

  @Test
  fun deleteButton_onlyWhileThePrescriptionIsShown() {
    setContent(loading)

    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_delete_button).assertDoesNotExist()
  }

  @Test
  fun deleteDialog_saysItRemovesTheMedicationsForGood() {
    setContent(confirming)

    composeTestRule.onNodeWithTag(C.Tag.prescription_delete_dialog).assertIsDisplayed()
    composeTestRule
        .onNodeWithText(context.getString(R.string.prescription_delete_title))
        .assertIsDisplayed()
    composeTestRule
        .onNodeWithText(context.getString(R.string.prescription_delete_message))
        .assertIsDisplayed()
  }

  @Test
  fun deleteDialog_confirmDeletes_andCancelKeeps() {
    var confirms = 0
    var cancels = 0
    setContent(
        confirming,
        onConfirmDelete = { confirms++ },
        onCancelDelete = { cancels++ },
    )

    composeTestRule.onNodeWithTag(C.Tag.prescription_delete_cancel).performClick()
    composeTestRule.onNodeWithTag(C.Tag.prescription_delete_confirm).performClick()

    assertEquals(1 to 1, confirms to cancels)
  }

  @Test
  fun whileDeleting_theDialogsButtonsAreDisabled() {
    setContent(confirming.copy(delete = DeletePhase.DELETING))

    composeTestRule.onNodeWithTag(C.Tag.prescription_delete_confirm).assertIsNotEnabled()
    composeTestRule.onNodeWithTag(C.Tag.prescription_delete_cancel).assertIsNotEnabled()
  }

  @Test
  fun deleteError_isShownInTheDialog() {
    setContent(confirming.copy(delete = DeletePhase.FAILED))

    assertTextInside(
        context.getString(R.string.prescription_delete_error),
        C.Tag.prescription_delete_dialog,
    )
    composeTestRule.onNodeWithTag(C.Tag.prescription_delete_confirm).assertIsEnabled()
  }

  // ----- With the ViewModel -----

  @Test
  fun screen_showsTheSignedInUsersPrescription_andPassesBackAndEdit() {
    val repository = FakeMedicationRepository().apply { seed("alice", chemo) }
    var backs = 0
    var edits = 0
    val viewModel = PrescriptionDetailViewModel("chemo", signedIn("alice"), repository)
    composeTestRule.setContent {
      PrescriptionDetailScreen(
          viewModel = viewModel,
          onBack = { backs++ },
          onEdit = { edits++ },
          onDeleted = {},
      )
    }

    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_content).assertIsDisplayed()
    composeTestRule
        .onNodeWithTag(C.Tag.prescription_detail_prescribed_by)
        .assertTextEquals("Dr. Martin")
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_back_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_edit_button).performClick()

    composeTestRule.runOnIdle {
      assertEquals(1, backs)
      assertEquals(1, edits)
    }
  }

  @Test
  fun screen_retryAfterError_showsThePrescription() {
    val repository =
        FakeMedicationRepository().apply {
          seed("alice", chemo)
          readError = IllegalStateException("no cache")
        }
    val viewModel = PrescriptionDetailViewModel("chemo", signedIn("alice"), repository)
    composeTestRule.setContent {
      PrescriptionDetailScreen(viewModel = viewModel, onBack = {}, onEdit = {}, onDeleted = {})
    }
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_error).assertIsDisplayed()

    repository.readError = null
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_retry_button).performClick()

    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_content).assertIsDisplayed()
  }

  @Test
  fun screen_signedOut_saysSo_insteadOfAnError() {
    val repository = FakeMedicationRepository().apply { seed("alice", chemo) }
    val viewModel = PrescriptionDetailViewModel("chemo", FakeAuthRepository(), repository)
    composeTestRule.setContent {
      PrescriptionDetailScreen(viewModel = viewModel, onBack = {}, onEdit = {}, onDeleted = {})
    }

    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_no_access).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_retry_button).assertDoesNotExist()
  }

  @Test
  fun screen_confirmedDeletion_deletesAndLeavesOnce() {
    val repository = FakeMedicationRepository().apply { seed("alice", chemo) }
    val viewModel = PrescriptionDetailViewModel("chemo", signedIn("alice"), repository)
    var leaves = 0
    composeTestRule.setContent {
      PrescriptionDetailScreen(
          viewModel = viewModel,
          onBack = {},
          onEdit = {},
          onDeleted = { leaves++ },
      )
    }

    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_delete_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.prescription_delete_confirm).performClick()

    composeTestRule.runOnIdle {
      assertEquals(1, leaves)
      assertEquals(emptyList<Prescription>(), repository.prescriptionsOf("alice"))
    }
  }

  private fun yOf(tag: String) =
      composeTestRule
          .onNodeWithTag(tag, useUnmergedTree = true)
          .fetchSemanticsNode()
          .positionInRoot
          .y

  // ----- Caregiver mode -----

  private fun setCaregiverContent(state: PrescriptionDetailUiState) {
    composeTestRule.setContent {
      PrescriptionDetailContent(
          uiState = state,
          onBack = {},
          onRetry = {},
          onEdit = {},
          onDelete = {},
          onConfirmDelete = {},
          onCancelDelete = {},
          caregiverOf = "Anne",
      )
    }
  }

  @Test
  fun caregiver_seesThePatientsPrescription_withoutEditOrDelete() {
    setCaregiverContent(shown.copy(canChange = false))

    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_edit_button).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_delete_button).assertDoesNotExist()
  }

  @Test
  fun caregiver_prescriptionsNotShared_saysSo_insteadOfNotFound() {
    setCaregiverContent(
        PrescriptionDetailUiState(load = PrescriptionsLoad.NOT_SHARED, canChange = false)
    )

    composeTestRule.onNodeWithText("Anne doesn't share Prescriptions with you").assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_not_found).assertDoesNotExist()
  }

  // ----- Above the system's navigation -----

  private fun boundsOf(tag: String) =
      composeTestRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

  private fun navigationBar() =
      with(composeTestRule.density) { 48.dp.roundToPx() }
          .also { composeTestRule.showNavigationBar(Insets.of(0, 0, 0, it)) }

  @Test
  fun edit_staysAboveTheNavigation_andTheDockReachesTheBottom() {
    setContent(shown)
    val bar = navigationBar()

    val screen = boundsOf(C.Tag.prescription_detail_screen)
    assertEquals(screen.bottom, boundsOf(C.Tag.prescription_detail_dock).bottom, 1f)
    assertTrue(boundsOf(C.Tag.prescription_detail_edit_button).bottom <= screen.bottom - bar)
  }

  @Test
  fun readOnlyCaregiver_scrolledToTheEnd_seesItAboveTheNavigation() {
    // Enough medications to scroll, and no dock to keep clear of the navigation
    val many = (1..8).map { ondansetron.copy(id = "m$it", name = "Ondansetron $it") }
    setCaregiverContent(
        shown.copy(prescription = chemo.copy(medications = many), canChange = false)
    )
    val bar = navigationBar()
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_content).performTouchInput {
      repeat(5) { swipeUp() }
    }

    val end =
        composeTestRule
            .onAllNodes(
                hasAnyAncestor(hasTestTag(C.Tag.prescription_detail_content)),
                useUnmergedTree = true,
            )
            .fetchSemanticsNodes()
            .maxOf { it.boundsInRoot.bottom }
    val navigationTop = boundsOf(C.Tag.prescription_detail_screen).bottom - bar
    assertTrue("The end at $end px, the navigation from $navigationTop px", end <= navigationTop)
  }

  // ---- a prescription a caregiver added ----

  @Test
  fun prescriptionAddedByACaregiver_saysWho_andWhetherItIsConfirmed() {
    var confirmation by mutableStateOf(PrescriptionConfirmation.PENDING)
    composeTestRule.setContent {
      PrescriptionDetailContent(
          uiState =
              shown.copy(
                  prescription =
                      chemo.copy(addedBy = "sam", addedByName = "Sam", confirmation = confirmation)
              ),
          onBack = {},
          onRetry = {},
          onEdit = {},
          onDelete = {},
          onConfirmDelete = {},
          onCancelDelete = {},
      )
    }

    composeTestRule
        .onNodeWithTag(C.Tag.added_by)
        .assertTextEquals(context.getString(R.string.added_by_not_confirmed, "Sam"))
    confirmation = PrescriptionConfirmation.CONFIRMED
    composeTestRule
        .onNodeWithTag(C.Tag.added_by)
        .assertTextEquals(context.getString(R.string.symptom_added_by, "Sam"))
  }

  @Test
  fun patientsOwnPrescription_saysNothingAboutWhoAddedIt() {
    setContent(shown)
    composeTestRule.onNodeWithTag(C.Tag.added_by).assertDoesNotExist()
  }

  // ----- Authorized caregiver edits and deletion -----

  private val editablePatientPrescription = shown.copy(canChange = true)

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun authorizedCaregiver_usesExistingEditAndDeleteActions() {
    var edits = 0
    var deletes = 0
    composeTestRule.setContent {
      OncompanionTheme {
        PrescriptionDetailContent(
            uiState = editablePatientPrescription,
            onBack = {},
            onRetry = {},
            onEdit = { edits++ },
            onDelete = { deletes++ },
            onConfirmDelete = {},
            onCancelDelete = {},
            caregiverOf = "Anne",
        )
      }
    }
    screenshot("caregiver-prescription-detail")
    composeTestRule
        .onNodeWithTag(C.Tag.prescription_detail_edit_button)
        .assertIsDisplayed()
        .performClick()
    composeTestRule
        .onNodeWithTag(C.Tag.prescription_detail_delete_button)
        .assertIsDisplayed()
        .performClick()
    assertEquals(1, edits)
    assertEquals(1, deletes)
  }

  @Test
  fun caregiverDeletion_namesThePatientAndKeepsTheExistingConfirmation() {
    setCaregiverContent(editablePatientPrescription.copy(delete = DeletePhase.CONFIRMING))
    composeTestRule
        .onNodeWithText(context.getString(R.string.prescription_delete_title_for, "Anne"))
        .assertIsDisplayed()
    composeTestRule
        .onNodeWithText(context.getString(R.string.prescription_delete_message_for, "Anne"))
        .assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.prescription_delete_confirm).assertIsEnabled()
    composeTestRule.onNodeWithTag(C.Tag.prescription_delete_cancel).assertIsEnabled()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun caregiverDeletion_landscape_keepsBothChoicesVisible() {
    setCaregiverContent(editablePatientPrescription.copy(delete = DeletePhase.CONFIRMING))
    composeTestRule.onNodeWithTag(C.Tag.prescription_delete_confirm).assertIsFullyVisible()
    composeTestRule.onNodeWithTag(C.Tag.prescription_delete_cancel).assertIsFullyVisible()
  }

  @Test
  fun caregiverPermissionRevoked_hidesActionsAndOpenConfirmation() {
    var canChange by mutableStateOf(true)
    composeTestRule.setContent {
      PrescriptionDetailContent(
          uiState =
              editablePatientPrescription.copy(
                  canChange = canChange,
                  delete = DeletePhase.CONFIRMING,
              ),
          onBack = {},
          onRetry = {},
          onEdit = {},
          onDelete = {},
          onConfirmDelete = {},
          onCancelDelete = {},
          caregiverOf = "Anne",
      )
    }
    composeTestRule.onNodeWithTag(C.Tag.prescription_delete_dialog).assertIsDisplayed()
    composeTestRule.runOnIdle { canChange = false }
    composeTestRule.onNodeWithTag(C.Tag.prescription_delete_dialog).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_edit_button).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_delete_button).assertDoesNotExist()
  }

  @Test
  fun lastEditor_isSeparateFromOriginalAuthorAndPendingStatus() {
    setCaregiverContent(
        editablePatientPrescription.copy(
            prescription =
                chemo.copy(
                    addedBy = "marc",
                    addedByName = "Marc",
                    confirmation = PrescriptionConfirmation.PENDING,
                    editedBy = "sophie",
                    editedByName = "Sophie",
                )
        )
    )
    composeTestRule
        .onNodeWithTag(C.Tag.added_by)
        .assertTextEquals(context.getString(R.string.added_by_not_confirmed, "Marc"))
    composeTestRule
        .onNodeWithTag(C.Tag.edited_by)
        .assertTextEquals(context.getString(R.string.edited_by, "Sophie"))
  }

  @Test
  fun prescriptionWithoutCaregiverEdit_hasNoEditorLabel() {
    setCaregiverContent(editablePatientPrescription)
    composeTestRule.onNodeWithTag(C.Tag.edited_by).assertDoesNotExist()
  }

  @Test
  fun screen_authorizedCaregiverDeletesOnlyThePatientsPrescription() {
    val permission = CarePermission.PRESCRIPTIONS
    val followed =
        FollowedPatient(
            permission,
            canAdd = setOf(permission),
            canEditAndDelete = setOf(permission),
        )
    val repository =
        FakeMedicationRepository().apply {
          seed("patient", chemo)
          seed("caregiver", chemo)
        }
    val viewModel =
        PrescriptionDetailViewModel(
            prescriptionId = "chemo",
            authRepository = followed.auth,
            medicationRepository = repository,
            patientUid = "patient",
            resolveSection = followed.sectionAccess,
        )
    var leaves = 0
    composeTestRule.setContent {
      PrescriptionDetailScreen(
          viewModel,
          onBack = {},
          onEdit = {},
          onDeleted = { leaves++ },
          caregiverOf = "Anne",
      )
    }
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_delete_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.prescription_delete_cancel).performClick()
    composeTestRule.runOnIdle { assertEquals(listOf(chemo), repository.prescriptionsOf("patient")) }
    composeTestRule.onNodeWithTag(C.Tag.prescription_detail_delete_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.prescription_delete_confirm).performClick()
    composeTestRule.runOnIdle {
      assertEquals(1, leaves)
      assertEquals(emptyList<Prescription>(), repository.prescriptionsOf("patient"))
      assertEquals(listOf(chemo), repository.prescriptionsOf("caregiver"))
    }
  }

  /** Captures the rendered behavior-test state for review, using the application's theme. */
  private fun screenshot(name: String) {
    val file = File("build/outputs/screenshots/$name.png")
    requireNotNull(file.parentFile).mkdirs()
    file.outputStream().use {
      composeTestRule
          .onRoot()
          .captureToImage()
          .asAndroidBitmap()
          .compress(Bitmap.CompressFormat.PNG, 100, it)
    }
  }
}
