// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>
// Co-authored-by: GitHub Copilot <copilot@github.com>

package com.github.se.oncompanion.ui.prescription

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.FakeCareCircleRepository
import com.github.se.oncompanion.model.medication.*
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertSameColor
import com.github.se.oncompanion.ui.assertTextStyle
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.colorAt
import com.github.se.oncompanion.ui.showNavigationBar
import com.github.se.oncompanion.ui.textLayout
import com.github.se.oncompanion.ui.theme.LakeColors
import com.github.se.oncompanion.ui.theme.OnSurfaceDark
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import com.github.se.oncompanion.ui.theme.StonePageDark
import com.github.se.oncompanion.ui.theme.lakeColors
import java.io.File
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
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
    for (gone in
        listOf(R.string.medication_reminders_section, R.string.prescription_form_prescribed_by)) {
      // The form draws its section headings in capitals
      compose
          .onNodeWithText(compose.activity.getString(gone), ignoreCase = true)
          .assertDoesNotExist()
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
          .onNode(
              hasText(compose.activity.getString(R.string.medication_detail_prescription)) and
                  hasText(
                      compose.activity.getString(R.string.prescription_detail_separator),
                      substring = true,
                  )
          )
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
      for (label in
          listOf(
              R.string.prescription_form_dosage,
              R.string.prescription_form_frequency,
              R.string.prescription_form_duration,
          )) {
        compose
            .onNodeWithText(compose.activity.getString(label), useUnmergedTree = true)
            .assertDoesNotExist()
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
    val name = compose.onNodeWithText("Medication A", useUnmergedTree = true).assertIsDisplayed()
    assertSameColor("name", OnSurfaceDark, name.textLayout().layoutInput.style.color)
    // In the page's gutter, level with the name
    val top = name.getUnclippedBoundsInRoot().top
    assertSameColor(
        "page",
        StonePageDark,
        compose.onNodeWithTag(C.Tag.medication_detail_screen).colorAt(4.dp, top + 8.dp),
    )
    screenshot("medication-detail-dark")
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscapeAtLargeFont_keepsViewPrescriptionFullyVisible() {
    compose.setContent {
      CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
        OncompanionTheme {
          MedicationDetailContent(
              loaded.copy(
                  medication =
                      medication.copy(
                          name = "A long recorded medication name that wraps across lines"
                      )
              ),
              {},
              {},
              {},
          )
        }
      }
    }
    compose
        .onNodeWithTag(C.Tag.medication_detail_prescription)
        .performScrollTo()
        .assertIsFullyVisible()
    screenshot("medication-detail-landscape")
  }

  // ----- Above the system's navigation -----

  private fun boundsOf(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

  private fun navigationBar() =
      with(compose.density) { 48.dp.roundToPx() }
          .also { compose.showNavigationBar(Insets.of(0, 0, 0, it)) }

  @Test
  fun viewPrescription_staysAboveTheNavigation_andTheDockReachesTheBottom() {
    show(loaded)
    val bar = navigationBar()

    val screen = boundsOf(C.Tag.medication_detail_screen)
    assertEquals(screen.bottom, boundsOf(C.Tag.medication_detail_dock).bottom, 1f)
    assertTrue(boundsOf(C.Tag.medication_detail_prescription).bottom <= screen.bottom - bar)
  }

  @Test
  fun aMessage_withoutTheDock_endsAboveTheNavigation() {
    show(MedicationDetailUiState.Error)
    val bar = navigationBar()

    val navigationTop = boundsOf(C.Tag.medication_detail_screen).bottom - bar
    assertTrue(boundsOf(C.Tag.medication_detail_feedback).bottom <= navigationTop)
  }

  // ----- Following the day -----

  @Test
  fun screen_backAfterTheMedicationEnded_showsItCompleted() {
    val clock = MovingClock(day.atTime(9, 0).toInstant(ZoneOffset.UTC))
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
            clock = clock,
        )
    compose.setContent { OncompanionTheme { MedicationDetailScreen(vm, {}, {}) } }
    statusChip().assertTextEquals("Active · until Nov 14")

    // The page stays open in the background, and the patient comes back after the end
    compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
    clock.now = clock.now.plus(Duration.ofDays(10))
    compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)

    statusChip().assertTextEquals("Completed · Nov 14")
  }

  /** A clock the test moves by hand. */
  private class MovingClock(var now: Instant) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId?) = this

    override fun instant() = now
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
