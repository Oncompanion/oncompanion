// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>

package com.github.se.oncompanion.ui.prescription.scan

import android.Manifest
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Density
import androidx.core.graphics.Insets
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.medication.scan.DraftPrescriptionFromScan
import com.github.se.oncompanion.model.medication.scan.FakeTextRecognizer
import com.github.se.oncompanion.model.medication.scan.ScanPhotoStore
import com.github.se.oncompanion.model.medication.scan.ScannedSheets
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.PHONE
import com.github.se.oncompanion.ui.SMALL_LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.showNavigationBar
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Capture failures leave physical retry taps available, including on short and large-text screens.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ScanCaptureRetryTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  @get:Rule val folder = TemporaryFolder()
  private val camera = FakeScanCamera()
  private val recognizer = FakeTextRecognizer(ScannedSheets.sheet(1))
  private lateinit var viewModel: ScanViewModel
  private val message
    get() = compose.activity.getString(R.string.prescription_scan_capture_failed)

  private fun show(fontScale: Float = 1f) {
    shadowOf(compose.activity.application).grantPermissions(Manifest.permission.CAMERA)
    viewModel =
        ScanViewModel(
            ScanPhotoStore(folder.newFolder()),
            FakeScanTipSettings(),
            draftFromScan = DraftPrescriptionFromScan(recognizer),
            noticeSettings = FakeScanNoticeSettings(),
        )
    compose.setContent {
      CompositionLocalProvider(
          LocalDensity provides Density(LocalDensity.current.density, fontScale)
      ) {
        ScanScreen(
            onEnterManually = {},
            onBack = {},
            onRead = {},
            viewModel = viewModel,
            camera = camera,
        )
      }
    }
    compose.waitForIdle()
    if (fontScale > 1f) compose.showNavigationBar(Insets.of(0, 0, 0, 24))
  }

  private fun tapAtCenter(tag: String = C.Tag.prescription_scan_capture_button) {
    val bounds = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
    val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
    compose.onRoot().performTouchInput { click(bounds.center - root.topLeft) }
    compose.mainClock.advanceTimeByFrame()
    compose.waitForIdle()
  }

  private fun retryAfterFailure(fontScale: Float = 1f) {
    camera.photoError = IOException("capture failed")
    show(fontScale)
    compose.mainClock.autoAdvance = false
    tapAtCenter()
    compose.mainClock.advanceTimeBy(300)
    compose.waitForIdle()
    compose.onNodeWithText(message).assertIsDisplayed()
    assertTrue(viewModel.uiState.value.captureFailed)

    // Physical root taps go through hit testing, so a snackbar overlay intercepts this retry.
    tapAtCenter()
    assertEquals("Retry must start while capture feedback is visible", 2, camera.captureAttempts)
    assertTrue(viewModel.uiState.value.captureFailed)
    compose.onNodeWithText(message).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.prescription_scan_capture_button).assertIsFullyVisible()

    val error = compose.onNodeWithTag(C.Tag.prescription_scan_capture_error)
    error.assertIsFullyVisible()
    val shutter =
        compose
            .onNodeWithTag(C.Tag.prescription_scan_capture_button)
            .fetchSemanticsNode()
            .boundsInRoot
    assertTrue(error.fetchSemanticsNode().boundsInRoot.bottom <= shutter.top)

    camera.photoError = null
    val completion = CompletableDeferred<Unit>()
    camera.capturing = completion
    tapAtCenter()
    assertEquals(3, camera.captureAttempts)
    assertFalse(viewModel.uiState.value.captureFailed)
    compose.onNodeWithText(message).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.prescription_scan_capture_button).assertIsNotEnabled()
    completion.complete(Unit)
    compose.mainClock.autoAdvance = true
    compose.waitForIdle()
    assertEquals(1, camera.photos.size)
    compose.onNodeWithTag(C.Tag.prescription_scan_photo_preview).assertIsDisplayed()
  }

  @Test
  @Config(qualifiers = PHONE)
  fun failedCapture_canRetryImmediately_inPortrait() = retryAfterFailure()

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun failedCapture_canRetryImmediately_inLandscape() = retryAfterFailure()

  @Test
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun failedCapture_canRetryImmediately_onSmallLandscapeWithLargeText() = retryAfterFailure(2f)

  @Test
  @Config(qualifiers = PHONE)
  fun failedCapture_canRetryImmediately_inPortraitWithLargeText() = retryAfterFailure(2f)

  private fun unreadablePhoto_canRetake() {
    recognizer.result = FakeTextRecognizer.NO_TEXT
    show()
    tapAtCenter()
    tapAtCenter(C.Tag.prescription_scan_use_photo_button)
    compose.onNodeWithTag(C.Tag.prescription_scan_nothing_read).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.prescription_scan_nothing_read_retake_button).assertIsFullyVisible()
    tapAtCenter(C.Tag.prescription_scan_nothing_read_retake_button)
    assertTrue(viewModel.uiState.value.photo == null)
    compose.onNodeWithTag(C.Tag.prescription_scan_capture_button).assertIsFullyVisible()
  }

  @Test
  @Config(qualifiers = PHONE)
  fun unreadablePhoto_canRetake_inPortrait() = unreadablePhoto_canRetake()

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun unreadablePhoto_canRetake_inLandscape() = unreadablePhoto_canRetake()
}
