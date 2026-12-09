// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.prescription

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.medication.FakeMedicationRepository
import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.medication.PrescriptionConfirmation
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertNoWordIsCut
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.common.DeletePhase
import com.github.se.oncompanion.ui.textLayout
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Every state of [PrescriptionDetailContent], for the patient and for a caregiver, held sideways
 * and at the largest font: each action can be reached whole, and no text is cut. Then the
 * prescription after the phone is rotated.
 */
@RunWith(AndroidJUnit4::class)
// Real text widths: the default graphics mode measures text as almost 0 wide
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrescriptionDetailScreenLayoutTest {

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  /** Wednesday 30 September 2026. */
  private val today = LocalDate.of(2026, 9, 30)

  /** Taken today for four more days, reminded twice a day. */
  private val ondansetron =
      Medication(
          id = "m1",
          prescriptionId = "chemo",
          name = "Ondansetron 8 mg",
          dosage = "1 tablet",
          frequency = "Twice a day",
          startDate = today.minusDays(1),
          durationDays = 5,
          reminderTimes = listOf(LocalTime.of(8, 0), LocalTime.of(20, 0)),
      )

  /** Finished yesterday. */
  private val dexamethasone =
      Medication(
          id = "m2",
          prescriptionId = "chemo",
          name = "Dexamethasone 4 mg",
          dosage = "1 tablet",
          frequency = "Once a day",
          startDate = today.minusDays(2),
          durationDays = 2,
      )

  /** No end recorded; its name and dosage are long enough to wrap, even held sideways. */
  private val paracetamol =
      Medication(
          id = "m3",
          prescriptionId = "chemo",
          name =
              "Paracetamol 1 g effervescent tablets, dissolved in a glass of water and taken " +
                  "after meals",
          dosage = "1 tablet dissolved in a large glass of water",
          startDate = today.minusDays(1),
      )

  private val chemo =
      Prescription(
          id = "chemo",
          prescribedBy = "Dr. Martin · Oncology",
          prescribedOn = today.minusDays(1),
          medications = listOf(ondansetron, dexamethasone, paracetamol),
          note = "Take with food. Ask about the side effects at the next check-up.",
      )

  private val shown =
      PrescriptionDetailUiState(prescription = chemo, load = PrescriptionsLoad.SHOWN, today = today)

  /**
   * One way [PrescriptionDetailContent] is shown, to the patient or to [caregiverOf]'s caregiver.
   */
  private data class Case(
      val name: String,
      val state: PrescriptionDetailUiState,
      val caregiverOf: String? = null,
  )

  private val cases: List<Case> =
      listOf(
          Case("patient's prescription", shown),
          Case("without a prescriber", shown.copy(prescription = chemo.copy(prescribedBy = null))),
          Case(
              "caregiver's, added by them and edited",
              shown.copy(
                  prescription =
                      chemo.copy(
                          addedBy = "sam",
                          addedByName = "Sam",
                          editedByName = "Sam",
                          confirmation = PrescriptionConfirmation.PENDING,
                      )
              ),
              "Anne",
          ),
          Case("caregiver's, read only", shown.copy(canChange = false), "Anne"),
          Case("deleting", shown.copy(delete = DeletePhase.CONFIRMING)),
          Case("loading", PrescriptionDetailUiState()),
          Case("failed", PrescriptionDetailUiState(load = PrescriptionsLoad.FAILED)),
          Case("no longer exists", PrescriptionDetailUiState(load = PrescriptionsLoad.SHOWN)),
          Case("signed out", PrescriptionDetailUiState(load = PrescriptionsLoad.NOT_SIGNED_IN)),
          Case("no access", PrescriptionDetailUiState(load = PrescriptionsLoad.NO_ACCESS), "Anne"),
          Case(
              "not shared",
              PrescriptionDetailUiState(load = PrescriptionsLoad.NOT_SHARED),
              "Anne",
          ),
      )

  private val textNodes = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)

  /** Shows each case in turn, and checks it with [assertWhole]. */
  private fun forEveryCase() {
    var shownCase by mutableStateOf(cases.first())
    compose.setContent {
      val case = shownCase
      // The app's fonts and sizes, so nothing is cut at the sizes the patient sees
      OncompanionTheme {
        PrescriptionDetailContent(
            uiState = case.state,
            onBack = {},
            onRetry = {},
            onEdit = {},
            onDelete = {},
            onConfirmDelete = {},
            onCancelDelete = {},
            caregiverOf = case.caregiverOf,
        )
      }
    }
    for (case in cases) {
      shownCase = case
      compose.waitForIdle()
      assertWhole(case)
    }
  }

  /**
   * Every medication in turn, then the end of the page: each action can be scrolled to and is fully
   * visible, and every text shown is whole.
   */
  private fun assertWhole(case: Case) {
    val prescription = case.state.prescription.takeIf { case.state.load == PrescriptionsLoad.SHOWN }
    for (medication in prescription?.medications.orEmpty()) {
      compose
          .onNodeWithTag(C.Tag.prescription_detail_content)
          .performScrollToNode(hasTestTag(C.Tag.prescriptionDetailMedication(medication.id)))
      assertTextsWhole("${case.name}, ${medication.id}")
    }
    assertTextsWhole(case.name)
    assertActionsWhole(case.name)
  }

  /** The titles of the shared top app bar, kept on one line like Material's. */
  private val titles by lazy {
    setOf(compose.activity.getString(R.string.prescription_detail_title))
  }

  /**
   * Wrapped, never cut: no line ends in an ellipsis, no text is taller than its room, and lines
   * break only between words.
   */
  private fun assertTextsWhole(where: String) {
    val texts = compose.onAllNodes(textNodes, useUnmergedTree = true)
    for (index in texts.fetchSemanticsNodes().indices) {
      val layout = texts[index].textLayout()
      val text = layout.layoutInput.text.text
      if (text in titles) continue
      val cut = layout.didOverflowHeight || (0 until layout.lineCount).any(layout::isLineEllipsized)
      assertFalse("$where: \"$text\" is cut", cut)
      texts[index].assertNoWordIsCut()
    }
  }

  /** Each action is fully visible once scrolled to. */
  private fun assertActionsWhole(where: String) {
    val actions = compose.onAllNodes(hasClickAction())
    for (index in actions.fetchSemanticsNodes().indices) {
      val action = actions[index]
      if (hasAnyAncestor(hasScrollAction()).matches(action.fetchSemanticsNode())) {
        action.performScrollTo()
      }
      val label = action.fetchSemanticsNode().config.getOrNull(SemanticsProperties.TestTag)
      try {
        action.assertIsFullyVisible()
      } catch (e: AssertionError) {
        throw AssertionError("$where: ${label ?: "action $index"}: ${e.message}", e)
      }
    }
  }

  @Test @Config(qualifiers = LANDSCAPE_PHONE) fun everyState_inLandscape_isWhole() = forEveryCase()

  @Test @Config(fontScale = 2f) fun everyState_atTheLargestFont_isWhole() = forEveryCase()

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE, fontScale = 2f)
  fun everyState_inLandscapeAtTheLargestFont_isWhole() = forEveryCase()

  @Test
  fun rotated_keepsWhereThePageWasScrolled() {
    val auth = FakeAuthRepository(onSignIn = { AuthUser(uid = "anne") })
    runTest { auth.signInWithGoogle("token") }
    val many =
        chemo.copy(medications = (1..12).map { ondansetron.copy(id = "m$it", name = "Med $it") })
    val repository = FakeMedicationRepository().apply { seed("anne", many) }
    val clock = Clock.fixed(today.atTime(9, 30).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
    val viewModel = PrescriptionDetailViewModel("chemo", auth, repository, clock = clock)
    val show = {
      compose.activity.setContent {
        PrescriptionDetailScreen(viewModel = viewModel, onBack = {}, onEdit = {}, onDeleted = {})
      }
    }
    compose.runOnUiThread(show)
    val last = hasTestTag(C.Tag.prescriptionDetailMedication("m12"))
    compose.onNodeWithTag(C.Tag.prescription_detail_content).performScrollToNode(last)

    // Rotating recreates the activity; the ViewModel and where the page was scrolled survive it
    compose.activityRule.scenario.recreate()
    compose.runOnUiThread(show)

    compose.onNodeWithTag(C.Tag.prescriptionDetailMedication("m12")).assertIsFullyVisible()
  }
}
