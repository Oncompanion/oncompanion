// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.prescription

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.FakeCareCircleRepository
import com.github.se.oncompanion.model.medication.*
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.assertSameColor
import com.github.se.oncompanion.ui.assertTextStyle
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.colorAt
import com.github.se.oncompanion.ui.theme.LakeColors
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import com.github.se.oncompanion.ui.theme.lakeColors
import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.GraphicsMode

/**
 * The medication detail uses shared controls and shows only recorded information, in every state.
 */
@RunWith(AndroidJUnit4::class)
class MedicationDetailScreenTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val day = LocalDate.of(2026, 11, 10)
  private val medication =
      Medication(
          "m",
          "p",
          "Medication A",
          "1 tablet",
          "As recorded",
          day,
          5,
          reminderTimes = listOf(LocalTime.of(9, 0), LocalTime.of(18, 0)),
      )
  private val prescription = Prescription("p", "Dr. Example", day, listOf(medication))
  private val loaded = MedicationDetailUiState.Loaded(medication, prescription, today = day)

  private fun show(state: MedicationDetailUiState) = compose.setContent {
    OncompanionTheme { MedicationDetailContent(state, {}, {}, {}) }
  }

  private fun statusChip() =
      compose.onNodeWithTag(C.Tag.medication_detail_status, useUnmergedTree = true)

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun loaded_showsEachFieldWithItsLabel_andOpensThePrescription() {
    var opened = ""
    var backs = 0
    compose.setContent {
      OncompanionTheme { MedicationDetailContent(loaded, { backs++ }, {}, { opened = it }) }
    }
    screenshot("medication-detail-light")
    compose.onNodeWithText("Medication").assertIsDisplayed()
    compose.onNodeWithText("Medication A").assertIsDisplayed()
    for (field in
        listOf(
            listOf("Dosage", "1 tablet"),
            listOf("Frequency", "As recorded", "9:00 AM · 6:00 PM"),
            listOf("Start date", "Nov 10, 2026"),
            listOf("Duration", "5 days, until Nov\u00A014"),
            listOf("Prescription", "Dr. Example · Nov 10, 2026"),
        )) {
      compose.onNode(field.map { hasText(it) }.reduce { a, b -> a and b }).assertExists()
    }
    for (gone in listOf("Reminders", "Prescription date", "Prescribed by")) {
      compose.onNodeWithText(gone).assertDoesNotExist()
    }
    compose.onNodeWithTag(C.Tag.medication_detail_prescription).performClick()
    assertEquals("p", opened)
    compose.onNodeWithTag(C.Tag.medication_detail_back).performClick()
    assertEquals(1, backs)
  }

  @Test
  fun aRunningMedication_showsItsStatus() {
    show(loaded)

    statusChip().assertTextEquals("Active · until Nov 14")
  }

  @Test
  fun anUnconfirmedPrescription_saysNotConfirmed_insteadOfTheStatus() {
    show(
        loaded.copy(
            prescription = prescription.copy(confirmation = PrescriptionConfirmation.PENDING)
        )
    )

    statusChip().assertTextEquals("Not confirmed")
  }

  @Test
  fun whoAddedIt_goesUnderThePrescription() {
    val current = mutableStateOf(loaded)
    compose.setContent { OncompanionTheme { MedicationDetailContent(current.value, {}, {}, {}) } }
    for (confirmation in
        listOf(PrescriptionConfirmation.PENDING, PrescriptionConfirmation.CONFIRMED)) {
      compose.runOnIdle {
        current.value =
            loaded.copy(
                prescription =
                    prescription.copy(
                        addedBy = "c",
                        addedByName = "Sam",
                        confirmation = confirmation,
                    )
            )
      }
      compose
          .onNode(
              hasText("Prescription") and
                  hasText("Dr. Example · Nov 10, 2026") and
                  hasText("Added by Sam")
          )
          .assertExists()
    }
  }

  @Test
  fun withoutAPrescriber_thePrescriptionIsItsDate() {
    val current = mutableStateOf(loaded)
    compose.setContent { OncompanionTheme { MedicationDetailContent(current.value, {}, {}, {}) } }
    for (missing in listOf<String?>(null, "  ")) {
      compose.runOnIdle {
        current.value = loaded.copy(prescription = prescription.copy(prescribedBy = missing))
      }
      compose.onNode(hasText("Prescription") and hasText("Nov 10, 2026")).assertExists()
      compose
          .onNode(hasText("Prescription") and hasText("·", substring = true))
          .assertDoesNotExist()
    }
  }

  @Test
  fun blankAndMissingOptionalFields_areLeftOut() {
    val current = mutableStateOf(loaded)
    compose.setContent { OncompanionTheme { MedicationDetailContent(current.value, {}, {}, {}) } }
    for (missing in listOf<String?>(null, "", "   ")) {
      compose.runOnIdle {
        current.value =
            loaded.copy(
                medication =
                    medication.copy(
                        dosage = missing,
                        frequency = missing,
                        durationDays = null,
                        reminderTimes = emptyList(),
                    )
            )
      }
      for (label in listOf("Dosage", "Frequency", "Duration")) {
        compose.onNodeWithText(label, useUnmergedTree = true).assertDoesNotExist()
      }
      compose.onNodeWithText("Start date", useUnmergedTree = true).assertExists()
    }
  }

  @Test
  fun reminderTimesAlone_makeTheFrequency() {
    show(loaded.copy(medication = medication.copy(frequency = null)))

    compose.onNode(hasText("Frequency") and hasText("9:00 AM · 6:00 PM")).assertExists()
  }

  /** No failure state can open a stale prescription; only a read error offers Retry. */
  @Test
  fun nonLoadedStates_showFeedbackAndOnlyErrorsRetry() {
    val current = mutableStateOf<MedicationDetailUiState>(MedicationDetailUiState.Loading)
    var retries = 0
    compose.setContent {
      OncompanionTheme {
        MedicationDetailContent(current.value, {}, { retries++ }, {}, caregiverOf = "Anne")
      }
    }
    compose.onNodeWithTag(C.Tag.medication_detail_loading).assertIsDisplayed()
    for (state in
        listOf(
            MedicationDetailUiState.Error,
            MedicationDetailUiState.Unavailable,
            MedicationDetailUiState.NotShared,
        )) {
      compose.runOnIdle { current.value = state }
      compose.onNodeWithTag(C.Tag.medication_detail_prescription).assertDoesNotExist()
      compose.onNodeWithTag(C.Tag.medication_detail_loading).assertDoesNotExist()
      if (state == MedicationDetailUiState.Error)
          compose.onNodeWithTag(C.Tag.medication_detail_retry).performClick()
      else compose.onNodeWithTag(C.Tag.medication_detail_retry).assertDoesNotExist()
    }
    assertEquals(1, retries)
    compose.onNodeWithText("Anne", substring = true).assertExists()
  }

  /** Recreating the activity keeps the same observed medication, including subsequent edits. */
  @Test
  fun screenWithViewModel_survivesRotationAndReflectsUpdates() {
    val auth = FakeAuthRepository { AuthUser(it) }
    runBlocking { auth.signInWithGoogle("patient") }
    val repository = FakeMedicationRepository().apply { seed("patient", prescription) }
    val vm =
        MedicationDetailViewModel(
            "p",
            "m",
            auth,
            repository,
            careCircleRepository = FakeCareCircleRepository(),
        )
    compose.setContent { OncompanionTheme { MedicationDetailScreen(vm, {}, {}) } }
    compose.onNodeWithText("Medication A").assertExists()
    compose.activityRule.scenario.recreate()
    compose.activity.setContent { OncompanionTheme { MedicationDetailScreen(vm, {}, {}) } }
    compose.onNodeWithText("Medication A").assertExists()
    compose.runOnIdle {
      repository.seed(
          "patient",
          prescription.copy(medications = listOf(medication.copy(name = "Corrected"))),
      )
    }
    compose.onNodeWithText("Corrected").assertExists()
  }

  /** Shared tokens apply the same dark palette as appointment details. */
  /**
   * As on the list: a running medication on a stone card, an ended one flat and dimmed, and Not
   * confirmed on a grey chip, in both themes.
   */
  @Test
  // Draws real pixels, so the colors can be read
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun cardAndChip_areColoredByWhereTheMedicationIs() {
    lateinit var scheme: ColorScheme
    lateinit var lake: LakeColors
    lateinit var type: Typography
    var dark by mutableStateOf(false)
    var state by mutableStateOf<MedicationDetailUiState>(loaded)
    compose.setContent {
      OncompanionTheme(darkTheme = dark) {
        scheme = MaterialTheme.colorScheme
        lake = MaterialTheme.lakeColors
        type = MaterialTheme.typography
        MedicationDetailContent(state, {}, {}, {})
      }
    }
    fun cardColor() =
        compose.onNodeWithTag(C.Tag.medication_detail_card).let { card ->
          val middle =
              with(card.fetchSemanticsNode()) {
                (boundsInRoot.height / layoutInfo.density.density / 2).dp
              }
          card.colorAt(6.dp, middle)
        }
    fun name() = compose.onNodeWithText("Medication A", useUnmergedTree = true)

    for (theme in listOf(false, true)) {
      val where = if (theme) "dark" else "light"
      compose.runOnIdle {
        dark = theme
        state = loaded
      }
      // The theme's colors are read once it has recomposed
      compose.waitForIdle()
      assertSameColor("$where: running card", lake.stone.card, cardColor())

      compose.runOnIdle { state = loaded.copy(today = day.plusDays(10)) }
      assertSameColor("$where: ended card", lake.stone.page, cardColor())
      name().assertTextStyle(type.titleMedium, scheme.onSurfaceVariant)

      compose.runOnIdle {
        state =
            loaded.copy(
                prescription =
                    prescription.copy(
                        addedBy = "caregiver",
                        addedByName = "Sam",
                        confirmation = PrescriptionConfirmation.PENDING,
                    )
            )
      }
      statusChip().assertTextStyle(type.labelMedium, scheme.onSurfaceVariant)
      assertSameColor(
          "$where: not confirmed chip",
          lake.stone.chip,
          statusChip().colorAt(0.dp, 0.dp),
      )
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun darkTheme_keepsRecordedContentReadable() {
    compose.setContent {
      OncompanionTheme(darkTheme = true) { MedicationDetailContent(loaded, {}, {}, {}) }
    }
    compose.onNodeWithText("Medication A").assertIsDisplayed()
    screenshot("medication-detail-dark")
  }

  private fun screenshot(name: String) {
    val file = File("build/outputs/screenshots/$name.png")
    file.parentFile.mkdirs()
    file.outputStream().use {
      compose
          .onRoot()
          .captureToImage()
          .asAndroidBitmap()
          .compress(Bitmap.CompressFormat.PNG, 100, it)
    }
  }
}
