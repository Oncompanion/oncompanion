// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.prescription.scan

import android.Manifest
import android.app.Application
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.medication.FakeMedicationRepository
import com.github.se.oncompanion.model.medication.MedicationRepositoryProvider
import com.github.se.oncompanion.model.medication.scan.FakeTextRecognizer
import com.github.se.oncompanion.model.medication.scan.RecognizedText
import com.github.se.oncompanion.model.medication.scan.ScannedSheets.sheet
import com.github.se.oncompanion.model.medication.scan.TextRecognizerProvider
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.navigation.AppNavHost
import com.github.se.oncompanion.ui.navigation.NavigationActions
import com.github.se.oncompanion.ui.navigation.Route
import com.github.se.oncompanion.ui.navigation.Screen
import com.github.se.oncompanion.ui.navigation.Tab
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/**
 * Scanning a prescription through the app's navigation, from the prescriptions list or Overview to
 * its review, with a fake camera and a fake text recognizer that reads the fictional test sheets as
 * ML Kit read them on a phone. Refusing the camera is in AppNavHostTest.
 */
@RunWith(AndroidJUnit4::class)
class ScanFlowTest {

  @get:Rule val compose = createComposeRule()

  private val application: Application = ApplicationProvider.getApplicationContext()
  private val uid = "patient"
  private val recognizer = FakeTextRecognizer()
  private val camera = FakeScanCamera()
  private val medications = FakeMedicationRepository()

  private val appAuth = AuthRepositoryProvider.repository
  private val appMedications = MedicationRepositoryProvider.repository
  private val appRecognizer = TextRecognizerProvider.recognizer
  private val appCamera = ScanCameraProvider.newCamera

  @Before
  fun setUp() {
    val auth = FakeAuthRepository(onSignIn = { AuthUser(uid = uid) })
    runBlocking { auth.signInWithGoogle("token") }
    AuthRepositoryProvider.repository = auth
    MedicationRepositoryProvider.repository = medications
    TextRecognizerProvider.recognizer = recognizer
    ScanCameraProvider.newCamera = { camera }
    shadowOf(application).grantPermissions(Manifest.permission.CAMERA)
  }

  @After
  fun tearDown() {
    AuthRepositoryProvider.repository = appAuth
    MedicationRepositoryProvider.repository = appMedications
    TextRecognizerProvider.recognizer = appRecognizer
    ScanCameraProvider.newCamera = appCamera
  }

  private fun string(id: Int) = application.getString(id)

  private fun waitFor(matcher: SemanticsMatcher) =
      compose.waitUntil(TIMEOUT_MS) {
        compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
      }

  private fun reason(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)

  /**
   * Reads [text] after opening Scan from its list or [directlyFromOverview] without a list below
   * it, then accepts the photo.
   */
  private fun scan(text: RecognizedText, directlyFromOverview: Boolean = false) {
    recognizer.result = text
    lateinit var controller: NavHostController
    compose.setContent {
      controller = rememberNavController()
      AppNavHost(startRoute = Route.OVERVIEW, navController = controller)
    }
    if (directlyFromOverview) {
      // Help can open Scan without a prescription list underneath it.
      compose.runOnIdle { NavigationActions(controller).navigateTo(Screen.PRESCRIPTION_SCAN) }
    } else {
      compose.onNodeWithTag(Tab.PRESCRIPTIONS.testTag).performClick()
      compose.onNodeWithTag(C.Tag.prescriptions_scan_button).performClick()
    }
    compose.onNodeWithTag(C.Tag.prescription_scan_notice_accept).performScrollTo().performClick()
    // The independent tip follows acknowledgment, as on a first scan
    waitFor(hasTestTag(C.Tag.prescription_scan_tip_got_it))
    compose.onNodeWithTag(C.Tag.prescription_scan_tip_got_it).performClick()
    waitFor(hasTestTag(C.Tag.prescription_scan_capture_button) and isEnabled())
    compose.onNodeWithTag(C.Tag.prescription_scan_capture_button).performClick()
    waitFor(hasTestTag(C.Tag.prescription_scan_use_photo_button))
    compose.onNodeWithTag(C.Tag.prescription_scan_use_photo_button).performClick()
  }

  @Test
  fun aSheetReadRightIsReviewedThenSavedOnlyOnSave() {
    scan(sheet(1))

    waitFor(hasTestTag(C.Tag.prescription_form_screen))
    compose.onNodeWithText(string(R.string.prescription_review_title)).assertExists()
    // Read right: nothing to check
    compose
        .onNodeWithTag(C.Tag.prescription_review_notice)
        .assertTextContains(string(R.string.prescription_review_read), substring = true)
    compose
        .onNodeWithTag(C.Tag.prescription_form_prescribed_by_field)
        .assertTextContains("Anna Martin", substring = true)
    compose
        .onNodeWithTag(C.Tag.prescription_form_medication_name_field)
        .assertTextContains("Ondansetron 8 mg")
    // Nothing is saved before the patient confirms
    assertEquals(emptyList<Any>(), medications.prescriptionsOf(uid))

    compose.onNodeWithTag(C.Tag.prescription_form_save_button).performClick()

    waitFor(hasTestTag(C.Tag.prescriptions_screen))
    val saved = medications.prescriptionsOf(uid).single()
    assertEquals(
        listOf("Ondansetron 8 mg", "Dexamethasone 4 mg"),
        saved.medications.map { it.name },
    )
  }

  @Test
  fun aScannedSheetShowsWhatToCheckUntilItIsCorrected() {
    // The Swiss sheet: its first medication's dosage is deduced from "1-0-0" and "comprimés"
    scan(sheet(2))

    waitFor(hasTestTag(C.Tag.prescription_form_screen))
    compose
        .onNodeWithTag(C.Tag.prescription_review_notice)
        .assertTextContains(string(R.string.prescription_review_read), substring = true)
        .assertTextContains("6 details need checking", substring = true)
    reason(C.Tag.prescriptionReviewFieldCheck("dosage"))
        .performScrollTo()
        .assertTextContains(string(R.string.prescription_review_may_differ))

    compose
        .onNodeWithTag(C.Tag.prescription_form_dosage_field)
        .performScrollTo()
        .performTextReplacement("2 comprimés")

    waitFor(hasText("5 details need checking", substring = true))
    reason(C.Tag.prescriptionReviewFieldCheck("dosage")).assertDoesNotExist()
    assertEquals(emptyList<Any>(), medications.prescriptionsOf(uid))
  }

  @Test
  fun backFromReviewDeletesPhotoWithoutSaving() {
    scan(sheet(1))
    waitFor(hasTestTag(C.Tag.prescription_form_screen))
    assertEquals(1, camera.photos.size)
    val photo = camera.photos.single()
    assertTrue("The handoff keeps the photo while the review form is open", photo.exists())

    compose.onNodeWithTag(C.Tag.prescription_form_back_button).performClick()

    // Returning to the list keeps the graph alive: its disposal must not mask missing cleanup.
    waitFor(hasTestTag(C.Tag.prescriptions_screen))
    assertFalse("Back from the review deletes its photo", photo.exists())
    assertEquals(emptyList<Any>(), medications.prescriptionsOf(uid))
  }

  @Test
  fun scanOpenedDirectlyFromOverview_keepsTheDraft_andItsFormArrowReturnsToOverview() {
    scan(sheet(1), directlyFromOverview = true)
    waitFor(hasTestTag(C.Tag.prescription_form_screen))
    compose
        .onNodeWithTag(C.Tag.prescription_form_prescribed_by_field)
        .assertTextContains("Anna Martin", substring = true)
    compose
        .onNodeWithTag(C.Tag.prescription_form_medication_name_field)
        .assertTextContains("Ondansetron 8 mg")
    compose.onNodeWithTag(C.Tag.prescription_form_back_button).performClick()
    waitFor(hasTestTag(C.Tag.overview_screen))
    compose.onNodeWithTag(C.Tag.prescription_scan_screen).assertDoesNotExist()
    assertEquals(emptyList<Any>(), medications.prescriptionsOf(uid))
  }

  @Test
  fun nothingReadOffersManualEntryWithAnEmptyForm() {
    scan(FakeTextRecognizer.NO_TEXT)

    waitFor(hasTestTag(C.Tag.prescription_scan_nothing_read))
    compose.onNodeWithTag(C.Tag.prescription_scan_nothing_read_enter_manually_button).performClick()

    waitFor(hasTestTag(C.Tag.prescription_form_screen))
    compose.onNodeWithText(string(R.string.prescription_form_add_title)).assertExists()
    compose.onNodeWithTag(C.Tag.prescription_review_notice).assertDoesNotExist()
  }

  private companion object {
    const val TIMEOUT_MS = 10_000L
  }
}
