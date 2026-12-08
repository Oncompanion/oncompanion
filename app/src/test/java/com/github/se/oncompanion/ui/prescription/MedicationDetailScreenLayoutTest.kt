// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.prescription

import androidx.activity.ComponentActivity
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
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.medication.PrescriptionConfirmation
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertNoWordIsCut
import com.github.se.oncompanion.ui.textLayout
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Every state of [MedicationDetailContent], for the patient and for a caregiver, held sideways and
 * at the largest font: each action can be reached whole, and no text is cut.
 */
@RunWith(AndroidJUnit4::class)
// Real text widths: the default graphics mode measures text as almost 0 wide
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MedicationDetailScreenLayoutTest {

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

  private val chemo =
      Prescription(
          id = "chemo",
          prescribedBy = "Dr. Martin · Oncology",
          prescribedOn = today.minusDays(1),
          medications = listOf(ondansetron),
      )

  private val shown = MedicationDetailUiState.Loaded(ondansetron, chemo, today)

  /** One way [MedicationDetailContent] is shown, to the patient or to [caregiverOf]'s caregiver. */
  private data class Case(
      val name: String,
      val state: MedicationDetailUiState,
      val caregiverOf: String? = null,
  )

  private val cases: List<Case> =
      listOf(
          Case("running", shown),
          Case("ended", shown.copy(today = today.plusDays(10))),
          Case(
              "long texts, added by a caregiver and not confirmed",
              shown.copy(
                  medication =
                      ondansetron.copy(
                          name =
                              "Paracetamol 1 g effervescent tablets, dissolved in a glass of " +
                                  "water and taken after meals",
                          dosage = "1 tablet dissolved in a large glass of water",
                      ),
                  prescription =
                      chemo.copy(
                          prescribedBy = "Dr. Marie-Christine Vandenberghe · Medical Oncology",
                          addedBy = "sam",
                          addedByName = "Samantha",
                          confirmation = PrescriptionConfirmation.PENDING,
                      ),
              ),
              "Anne",
          ),
          Case("without a prescriber", shown.copy(prescription = chemo.copy(prescribedBy = null))),
          Case("loading", MedicationDetailUiState.Loading),
          Case("failed", MedicationDetailUiState.Error),
          Case("unavailable", MedicationDetailUiState.Unavailable),
          Case("not shared", MedicationDetailUiState.NotShared, "Anne"),
      )

  private val textNodes = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)

  /** Shows each case in turn, and checks every text and action of it. */
  private fun forEveryCase() {
    var shownCase by mutableStateOf(cases.first())
    compose.setContent {
      val case = shownCase
      OncompanionTheme { MedicationDetailContent(case.state, {}, {}, {}, case.caregiverOf) }
    }
    for (case in cases) {
      shownCase = case
      compose.waitForIdle()
      assertTextsWhole(case.name)
      assertActionsWhole(case.name)
    }
  }

  /** The title of the shared top app bar, kept on one line like Material's. */
  private val titles by lazy { setOf(compose.activity.getString(R.string.medication_detail_title)) }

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
}
