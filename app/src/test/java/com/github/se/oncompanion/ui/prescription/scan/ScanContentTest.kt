// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.prescription.scan

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.filterToOne
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.SMALL_LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import com.github.se.oncompanion.ui.theme.PrimaryContainerDark
import com.github.se.oncompanion.ui.theme.PrimaryDark
import com.github.se.oncompanion.ui.theme.SurfaceContainerLowestDark
import com.github.se.oncompanion.ui.theme.SurfaceDark
import java.io.File
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of [ScanContent]. */
@RunWith(AndroidJUnit4::class)
class ScanContentTest {

  @get:Rule val compose = createComposeRule()

  private var backs = 0
  private var manualEntries = 0
  private var settingsOpened = 0
  private var captures = 0
  private var retakes = 0
  private var usedPhotos = 0

  @get:Rule val temporaryFolder = TemporaryFolder()

  /** A real JPEG, as the camera would write it. */
  private fun photoFile(width: Int = 40, height: Int = 60): File =
      temporaryFolder.newFile().apply {
        outputStream().use {
          Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
              .compress(Bitmap.CompressFormat.JPEG, 90, it)
        }
      }

  private val camera = FakeScanCamera()

  private fun string(id: Int) = ApplicationProvider.getApplicationContext<Context>().getString(id)

  private fun show(state: ScanUiState) {
    compose.setContent {
      ScanContent(
          uiState = state,
          onBack = { backs++ },
          onEnterManually = { manualEntries++ },
          onOpenSettings = { settingsOpened++ },
          onCapture = { captures++ },
          onRetake = { retakes++ },
          onUsePhoto = { usedPhotos++ },
          viewfinder = { camera.Viewfinder(it) },
      )
    }
  }

  private fun granted(camera: CameraStatus = CameraStatus.READY) =
      ScanUiState(permission = CameraPermission.GRANTED, camera = camera)

  // ---- permission ----

  @Test
  fun whileThePermissionIsAsked_onlyTheTopBarIsShown() {
    show(ScanUiState(permission = CameraPermission.UNKNOWN))

    compose.onNodeWithText(string(R.string.prescription_scan_title)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.prescription_scan_permission_pending).assertExists()
    compose.onNodeWithTag(C.Tag.prescription_scan_viewfinder).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.prescription_scan_camera_off).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.prescription_scan_capture_button).assertDoesNotExist()
  }

  @Test
  fun cameraRefused_explainsWhy_andOffersBothWaysForward() {
    show(ScanUiState(permission = CameraPermission.REFUSED))

    compose.onNodeWithTag(C.Tag.prescription_scan_camera_off).assertIsDisplayed()
    compose.onNodeWithText(string(R.string.prescription_scan_camera_off_title)).assertIsDisplayed()
    compose
        .onNodeWithText(string(R.string.prescription_scan_camera_off_explanation), substring = true)
        .assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.prescription_scan_enter_manually_button).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.prescription_scan_open_settings_button).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.prescription_scan_viewfinder).assertDoesNotExist()
  }

  @Test
  fun cameraRefused_enterManually_opensManualEntry() {
    show(ScanUiState(permission = CameraPermission.REFUSED))

    compose.onNodeWithTag(C.Tag.prescription_scan_enter_manually_button).performClick()

    assertEquals(1, manualEntries)
    assertEquals(0, settingsOpened)
  }

  @Test
  fun cameraRefused_openSettings_opensTheSettings() {
    show(ScanUiState(permission = CameraPermission.REFUSED))

    compose.onNodeWithTag(C.Tag.prescription_scan_open_settings_button).performClick()

    assertEquals(1, settingsOpened)
    assertEquals(0, manualEntries)
  }

  // ---- camera ----

  @Test
  fun cameraStarting_showsASpinner_andThePhotoCantBeTakenYet() {
    show(granted(CameraStatus.STARTING))

    compose.onNodeWithTag(C.Tag.prescription_scan_camera_starting).assertIsDisplayed()
    compose.onNodeWithText(string(R.string.prescription_scan_frame_hint)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.prescription_scan_capture_button).assertIsNotEnabled()
    // The preview is already there, as the camera only opens once it can draw it
    compose.onNodeWithTag(FakeScanCamera.VIEWFINDER).assertExists()
    // The guide already shows where the page goes, with the spinner inside it
    compose.onNodeWithTag(C.Tag.prescription_scan_framing_guide).assertIsDisplayed()
  }

  @Test
  fun cameraReady_showsWhatTheCameraSees_andThePhotoCanBeTaken() {
    show(granted())

    compose.onNodeWithTag(FakeScanCamera.VIEWFINDER).assertIsDisplayed()
    // The guide the hint talks about ("inside the frame") is drawn over the preview
    compose.onNodeWithTag(C.Tag.prescription_scan_framing_guide).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.prescription_scan_camera_starting).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.prescription_scan_capture_button).assertIsEnabled()
    compose.onNodeWithTag(C.Tag.prescription_scan_camera_off).assertDoesNotExist()
  }

  @Test
  fun shutter_takesAPhoto_andIsAnnouncedToScreenReaders() {
    show(granted())

    compose
        .onNodeWithContentDescription(string(R.string.prescription_scan_take_photo))
        .performClick()

    assertEquals(1, captures)
  }

  @Test
  fun whileThePhotoIsTaken_theShutterShowsProgress_andIsDisabled() {
    show(granted().copy(isCapturing = true))

    compose.onNodeWithTag(C.Tag.prescription_scan_capturing).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.prescription_scan_capture_button).assertIsNotEnabled()
  }

  @Test
  fun cameraUnavailable_explainsIt_andOffersOnlyManualEntry() {
    show(granted(CameraStatus.UNAVAILABLE))

    compose
        .onNodeWithText(string(R.string.prescription_scan_camera_unavailable_title))
        .assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.prescription_scan_enter_manually_button).assertIsDisplayed()
    // The settings can't help when the phone has no camera
    compose.onNodeWithTag(C.Tag.prescription_scan_open_settings_button).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.prescription_scan_capture_button).assertDoesNotExist()
  }

  // ---- messages ----

  @Test
  fun failedCapture_staysVisibleUntilRetry_andReplacesTheHint() {
    show(granted().copy(captureFailed = true))

    compose.onNodeWithText(string(R.string.prescription_scan_capture_failed)).assertIsDisplayed()
    compose.mainClock.advanceTimeBy(10_000)
    compose.waitForIdle()
    compose.onNodeWithTag(C.Tag.prescription_scan_capture_error).assertIsDisplayed()
    compose.onNodeWithText(string(R.string.prescription_scan_frame_hint)).assertDoesNotExist()
    compose.onNodeWithText(string(R.string.prescription_scan_capture_failed)).assertIsDisplayed()
  }

  // ---- photo preview ----

  @Test
  fun photoTaken_isShownToBeChecked_insteadOfTheCamera() {
    show(granted().copy(photo = photoFile()))

    compose.onNodeWithTag(C.Tag.prescription_scan_photo_preview).assertIsDisplayed()
    compose.onNodeWithText(string(R.string.prescription_scan_check_title)).assertIsDisplayed()
    compose.onNodeWithText(string(R.string.prescription_scan_check_hint)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.prescription_scan_retake_button).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.prescription_scan_use_photo_button).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.prescription_scan_capture_button).assertDoesNotExist()
    compose.onNodeWithTag(FakeScanCamera.VIEWFINDER).assertDoesNotExist()
  }

  @Test
  fun retake_isSentToTheViewModel() {
    show(granted().copy(photo = photoFile()))

    compose.onNodeWithTag(C.Tag.prescription_scan_retake_button).performClick()

    assertEquals(1, retakes)
  }

  @Test
  fun usePhoto_isSentToTheViewModel() {
    show(granted().copy(photo = photoFile()))

    compose.onNodeWithTag(C.Tag.prescription_scan_use_photo_button).performClick()

    assertEquals(1, usedPhotos)
    assertEquals(0, retakes)
  }

  // ---- reading the prescription ----

  @Test
  fun whileReading_theUserIsToldItTakesAFewSeconds_andCanOnlyClose() {
    show(granted().copy(photo = photoFile(), isReading = true))

    compose.onNodeWithText(string(R.string.prescription_scan_reading_title)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.prescription_scan_reading).assertIsDisplayed()
    compose.onNodeWithText(string(R.string.prescription_scan_reading)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.prescription_scan_use_photo_button).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.prescription_scan_retake_button).assertDoesNotExist()

    compose.onNodeWithTag(C.Tag.prescription_scan_close_button).performClick()
    assertEquals(1, backs)
  }

  @Test
  fun eachReasonForNothingRead_hasItsTitleAndMessage() {
    val texts =
        mapOf(
            NothingRead.NO_TEXT to
                (R.string.prescription_scan_nothing_read_title to
                    R.string.prescription_scan_nothing_read),
            NothingRead.NOT_A_PRESCRIPTION to
                (R.string.prescription_scan_not_a_prescription_title to
                    R.string.prescription_scan_not_a_prescription),
        )
    var why by mutableStateOf(NothingRead.NO_TEXT)
    val photo = photoFile()
    compose.setContent {
      ScanContent(
          uiState = granted().copy(photo = photo, nothingRead = why),
          onBack = {},
          onEnterManually = {},
          onOpenSettings = {},
          onCapture = {},
          onRetake = {},
          onUsePhoto = {},
          viewfinder = { camera.Viewfinder(it) },
      )
    }
    for ((reason, strings) in texts) {
      why = reason
      compose.onNodeWithText(string(strings.first)).assertIsDisplayed()
      compose
          .onNodeWithTag(C.Tag.prescription_scan_nothing_read)
          .assertTextEquals(string(strings.second))
      compose
          .onNodeWithTag(C.Tag.prescription_scan_nothing_read_enter_manually_button)
          .assertIsDisplayed()
    }
  }

  @Test
  fun nothingRead_offersManualEntryFirst_thenARetake() {
    show(granted().copy(photo = photoFile(), nothingRead = NothingRead.NO_TEXT))

    compose
        .onNodeWithText(string(R.string.prescription_scan_nothing_read_title))
        .assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.prescription_scan_nothing_read).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.prescription_scan_use_photo_button).assertDoesNotExist()

    compose
        .onNodeWithTag(C.Tag.prescription_scan_nothing_read_enter_manually_button)
        .assertTextEquals(string(R.string.prescription_scan_enter_it_manually))
        .performClick()
    compose.onNodeWithTag(C.Tag.prescription_scan_nothing_read_retake_button).performClick()

    assertEquals(1, manualEntries)
    assertEquals(1, retakes)
  }

  @Test
  fun photoThatCantBeRead_asksToRetakeIt() {
    show(granted().copy(photo = temporaryFolder.newFile("broken.jpg").apply { writeText("x") }))

    compose.waitUntil(5_000) {
      compose
          .onAllNodesWithTag(C.Tag.prescription_scan_photo_unreadable)
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
    compose.onNodeWithTag(C.Tag.prescription_scan_photo).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.prescription_scan_retake_button).assertIsDisplayed()
  }

  @Test
  fun photo_isReadOnTheGivenDispatcher() {
    val dispatcher = StandardTestDispatcher()
    val photo = temporaryFolder.newFile("broken.jpg").apply { writeText("x") }
    compose.setContent {
      ScanContent(
          uiState = granted().copy(photo = photo),
          onBack = {},
          onEnterManually = {},
          onOpenSettings = {},
          photoDispatcher = dispatcher,
      )
    }
    compose.waitForIdle()

    // Not read until the dispatcher runs: the preview is still loading
    compose.onNodeWithTag(C.Tag.prescription_scan_photo_unreadable).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.prescription_scan_retake_button).assertIsDisplayed()

    dispatcher.scheduler.advanceUntilIdle()
    compose.waitForIdle()

    compose.onNodeWithTag(C.Tag.prescription_scan_photo_unreadable).assertIsDisplayed()
  }

  @Test
  fun photoThatIsGone_asksToRetakeIt() {
    show(granted().copy(photo = File(temporaryFolder.root, "missing.jpg")))

    compose.waitUntil(5_000) {
      compose
          .onAllNodesWithTag(C.Tag.prescription_scan_photo_unreadable)
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
    compose.onNodeWithTag(C.Tag.prescription_scan_retake_button).assertIsDisplayed()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun photo_isShown_evenAFullSizeOne() {
    var shown by mutableStateOf(photoFile())
    compose.setContent {
      ScanContent(
          uiState = granted().copy(photo = shown),
          onBack = {},
          onEnterManually = {},
          onOpenSettings = {},
      )
    }

    // A small photo, then a 12-megapixel one as a phone camera takes it
    for (photo in listOf(shown, photoFile(width = 4000, height = 3000))) {
      shown = photo

      compose.waitUntil(5_000) {
        compose.onAllNodesWithTag(C.Tag.prescription_scan_photo).fetchSemanticsNodes().isNotEmpty()
      }
      compose
          .onNodeWithContentDescription(string(R.string.prescription_scan_photo_description))
          .assertIsDisplayed()
      compose.onNodeWithTag(C.Tag.prescription_scan_photo_unreadable).assertDoesNotExist()
    }
  }

  // ---- leaving ----

  @Test
  fun closeButton_leavesTheScreen_inEveryState() {
    val states =
        listOf(
            ScanUiState(permission = CameraPermission.UNKNOWN),
            ScanUiState(permission = CameraPermission.REFUSED),
            granted(CameraStatus.STARTING),
            granted(),
            granted(CameraStatus.UNAVAILABLE),
            granted().copy(photo = photoFile()),
        )
    var state by mutableStateOf(states.first())
    compose.setContent {
      ScanContent(
          uiState = state,
          onBack = { backs++ },
          onEnterManually = {},
          onOpenSettings = {},
      )
    }

    for ((index, s) in states.withIndex()) {
      state = s
      compose.onNodeWithTag(C.Tag.prescription_scan_close_button).performClick()
      assertEquals("close in state $s", index + 1, backs)
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun camera_matchesTheFigma_viewfinderPanelAndRingedShutter() {
    compose.setContent {
      OncompanionTheme(darkTheme = false) {
        ScanContent(uiState = granted(), onBack = {}, onEnterManually = {}, onOpenSettings = {})
      }
    }
    val screen = compose.onNodeWithTag(C.Tag.prescription_scan_screen).captureToImage().toPixelMap()
    val viewfinder =
        compose.onNodeWithTag(C.Tag.prescription_scan_viewfinder).fetchSemanticsNode().boundsInRoot
    val shutter =
        compose
            .onNodeWithTag(C.Tag.prescription_scan_capture_button)
            .fetchSemanticsNode()
            .boundsInRoot
    val density = compose.density.density

    // The viewfinder's panel is darker than the screen around it (both dark, whatever the phone)
    val panel = screen[viewfinder.left.toInt() + 4, viewfinder.top.toInt() + 4]
    val around = screen[4, viewfinder.bottom.toInt() + 4]
    assertEquals(SurfaceContainerLowestDark, panel)
    assertTrue("panel $panel should be darker than $around", luminance(panel) < luminance(around))

    // The shutter: a light disc in the middle, the dark screen in the gap, the light ring outside
    val cx = shutter.center.x.toInt()
    val cy = shutter.center.y.toInt()
    fun at(dp: Float) = screen[cx + (dp * density).toInt(), cy]
    assertTrue("disc", luminance(at(0f)) > 0.6)
    assertTrue("gap", luminance(at(30f)) < 0.3)
    assertTrue("ring", luminance(at(34f)) > 0.6)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun reading_dimsThePhotoByHalf_untilItIsRead() {
    // A white page, so dimming shows
    val photo =
        temporaryFolder.newFile().apply {
          outputStream().use {
            Bitmap.createBitmap(40, 60, Bitmap.Config.ARGB_8888)
                .apply { eraseColor(android.graphics.Color.WHITE) }
                .compress(Bitmap.CompressFormat.JPEG, 90, it)
          }
        }
    val state = mutableStateOf(granted().copy(photo = photo))
    val dispatcher = StandardTestDispatcher()
    compose.setContent {
      ScanContent(
          uiState = state.value,
          onBack = {},
          onEnterManually = {},
          onOpenSettings = {},
          photoDispatcher = dispatcher,
      )
    }
    compose.waitForIdle()
    dispatcher.scheduler.advanceUntilIdle()
    compose.waitForIdle()
    fun photoLuminance() =
        compose.onNodeWithTag(C.Tag.prescription_scan_photo).captureToImage().toPixelMap().let {
          luminance(it[it.width / 2, it.height / 2])
        }
    val before = photoLuminance()

    state.value = state.value.copy(isReading = true)
    compose.waitForIdle()
    // Half of the white page, half of the dark screen behind it
    assertEquals((before + luminance(SurfaceDark)) / 2, photoLuminance(), 0.05)

    // Back to full brightness for the patient to check it once nothing could be read
    state.value = state.value.copy(isReading = false, nothingRead = NothingRead.NO_TEXT)
    compose.waitForIdle()
    assertEquals(before, photoLuminance(), 0.01)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun shutter_fadesWhileAPhotoCantBeTaken_butNotWhileOneIsBeingTaken() {
    val state = mutableStateOf(granted())
    compose.setContent {
      ScanContent(uiState = state.value, onBack = {}, onEnterManually = {}, onOpenSettings = {})
    }
    fun disc() =
        compose
            .onNodeWithTag(C.Tag.prescription_scan_capture_button)
            .captureToImage()
            .toPixelMap()
            .let { luminance(it[it.width / 2, it.height / 2]) }
    val ready = disc()

    state.value = granted(CameraStatus.STARTING)
    compose.waitForIdle()
    // 38% of the disc over the dark screen
    assertEquals(0.38 * ready + 0.62 * luminance(SurfaceDark), disc(), 0.05)

    state.value = granted().copy(isCapturing = true)
    compose.waitForIdle()
    assertEquals(ready, disc(), 0.05)
  }

  /** The node's bounds in dp. */
  private fun boundsDp(node: SemanticsNodeInteraction) =
      node.fetchSemanticsNode().boundsInRoot.let {
        val d = compose.density.density
        androidx.compose.ui.geometry.Rect(it.left / d, it.top / d, it.right / d, it.bottom / d)
      }

  @Test
  @Config(qualifiers = "w390dp-h844dp-xhdpi")
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun photoStates_layOutAsInTheFigma() {
    // An A4 page, as the placeholder
    val photo = photoFile(300, 424)
    // Each state: what is under the photo, how far under it, and the two buttons (or none)
    data class Case(
        val state: ScanUiState,
        val under: () -> SemanticsNodeInteraction,
        val gap: Float,
        val buttons: Pair<String, String>?,
    )
    val cases =
        listOf(
            Case(
                granted().copy(photo = photo),
                { compose.onNodeWithText(string(R.string.prescription_scan_check_hint)) },
                16f,
                C.Tag.prescription_scan_use_photo_button to C.Tag.prescription_scan_retake_button,
            ),
            Case(
                granted().copy(photo = photo, nothingRead = NothingRead.NO_TEXT),
                { compose.onNodeWithText(string(R.string.prescription_scan_nothing_read)) },
                16f,
                C.Tag.prescription_scan_nothing_read_enter_manually_button to
                    C.Tag.prescription_scan_nothing_read_retake_button,
            ),
            Case(
                granted().copy(photo = photo, isReading = true),
                { compose.onNodeWithTag(C.Tag.prescription_scan_reading) },
                52f,
                null,
            ),
        )
    var state by mutableStateOf(cases.first().state)
    val dispatcher = StandardTestDispatcher()
    compose.setContent {
      ScanContent(
          uiState = state,
          onBack = {},
          onEnterManually = {},
          onOpenSettings = {},
          photoDispatcher = dispatcher,
      )
    }
    val screen = boundsDp(compose.onNodeWithTag(C.Tag.prescription_scan_screen))
    cases.forEach { case ->
      state = case.state
      compose.waitForIdle()
      dispatcher.scheduler.advanceUntilIdle()
      compose.waitForIdle()
      val content = boundsDp(compose.onNodeWithTag(C.Tag.prescription_scan_photo_preview))
      val image = boundsDp(compose.onNodeWithTag(C.Tag.prescription_scan_photo))
      val steps = boundsDp(compose.onNodeWithTag(C.Tag.prescription_scan_steps))
      // 45 dp from each side, 16 dp under the steps
      assertEquals(45f, image.left, 1f)
      assertEquals(screen.right - 45f, image.right, 1f)
      assertEquals(steps.bottom + 8f, content.top, 1f)
      assertEquals(steps.bottom + 16f, image.top, 1f)
      assertEquals(image.bottom + case.gap, boundsDp(case.under()).top, 1f)
      case.buttons?.let { (primary, secondary) ->
        val first = boundsDp(compose.onNodeWithTag(primary))
        val second = boundsDp(compose.onNodeWithTag(secondary))
        // Stacked at the bottom, 8 dp apart, 16 dp from the edges
        assertEquals(16f, first.left, 1f)
        assertEquals(first.bottom + 8f, second.top, 1f)
        assertEquals(screen.bottom - 16f, second.bottom, 1f)
      }
    }
  }

  @Test
  @Config(qualifiers = "w390dp-h844dp-xhdpi")
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun cameraOff_isTheSharedMessageState_withItsButtonsStackedAtTheBottom() {
    var state by mutableStateOf(ScanUiState(permission = CameraPermission.REFUSED))
    compose.setContent {
      ScanContent(uiState = state, onBack = {}, onEnterManually = {}, onOpenSettings = {})
    }
    val screen = boundsDp(compose.onNodeWithTag(C.Tag.prescription_scan_screen))
    fun button(tag: String) = compose.onNodeWithTag(tag)
    fun colorOf(tag: String) =
        button(tag).captureToImage().toPixelMap().let { it[it.width / 8, it.height / 2] }

    // Refused: "Open settings" first and filled, then "Enter manually" on the tonal container
    compose
        .onNodeWithTag(C.Tag.prescription_scan_camera_off)
        .onChildren()
        .filterToOne(hasTestTag(C.Tag.message_state_icon))
        .assertIsDisplayed()
    val settings = boundsDp(button(C.Tag.prescription_scan_open_settings_button))
    val manual = boundsDp(button(C.Tag.prescription_scan_enter_manually_button))
    assertEquals(16f, settings.left, 1f)
    assertEquals(screen.right - 16f, manual.right, 1f)
    assertEquals(settings.bottom + 8f, manual.top, 1f)
    assertEquals(screen.bottom - 16f, manual.bottom, 1f)
    assertEquals(PrimaryDark, colorOf(C.Tag.prescription_scan_open_settings_button))
    assertEquals(PrimaryContainerDark, colorOf(C.Tag.prescription_scan_enter_manually_button))

    // No camera: "Enter manually" alone, as the main button
    state = granted(CameraStatus.UNAVAILABLE)
    compose.waitForIdle()
    button(C.Tag.prescription_scan_open_settings_button).assertDoesNotExist()
    assertEquals(PrimaryDark, colorOf(C.Tag.prescription_scan_enter_manually_button))
  }

  /**
   * At 200% font scale, what the patient reads and acts on in each state stays whole on screen: the
   * shutter, even when the viewfinder takes the space, the buttons, the message that explains each
   * state, and the scan's steps. With [onlyWithSteps], only the states that show the steps.
   */
  private fun eachState_staysWholeAtTwiceTheFontSize(onlyWithSteps: Boolean = false) {
    val photo = photoFile(300, 424)
    fun tag(tag: String) = hasTestTag(tag)
    fun text(id: Int) = hasText(string(id))
    val cases =
        listOf(
            granted() to listOf(tag(C.Tag.prescription_scan_capture_button)),
            granted().copy(photo = photo) to
                listOf(
                    text(R.string.prescription_scan_check_hint),
                    tag(C.Tag.prescription_scan_use_photo_button),
                    tag(C.Tag.prescription_scan_retake_button),
                ),
            granted().copy(photo = photo, isReading = true) to
                listOf(tag(C.Tag.prescription_scan_reading)),
            granted().copy(photo = photo, nothingRead = NothingRead.NO_TEXT) to
                listOf(
                    text(R.string.prescription_scan_nothing_read),
                    tag(C.Tag.prescription_scan_nothing_read_enter_manually_button),
                    tag(C.Tag.prescription_scan_nothing_read_retake_button),
                ),
            granted().copy(photo = photo, nothingRead = NothingRead.NOT_A_PRESCRIPTION) to
                listOf(
                    text(R.string.prescription_scan_not_a_prescription),
                    tag(C.Tag.prescription_scan_nothing_read_enter_manually_button),
                    tag(C.Tag.prescription_scan_nothing_read_retake_button),
                ),
            ScanUiState(permission = CameraPermission.REFUSED) to
                listOf(
                    text(R.string.prescription_scan_camera_off_title),
                    tag(C.Tag.prescription_scan_open_settings_button),
                    tag(C.Tag.prescription_scan_enter_manually_button),
                ),
        )
    val shownCases = cases.filter { !onlyWithSteps || it.first.step() != null }
    var state by mutableStateOf(shownCases.first().first)
    compose.setContent {
      val density = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
        ScanContent(
            uiState = state,
            onBack = {},
            onEnterManually = {},
            onOpenSettings = {},
            viewfinder = { camera.Viewfinder(it) },
        )
      }
    }
    val screen = compose.onNodeWithTag(C.Tag.prescription_scan_screen).fetchSemanticsNode()
    shownCases.forEach { (case, shown) ->
      state = case
      compose.waitForIdle()
      val matchers = if (case.step() == null) shown else shown + tag(C.Tag.prescription_scan_steps)
      matchers.forEach { matcher ->
        val node = compose.onNode(matcher).fetchSemanticsNode()
        val name = matcher.description
        val bounds = node.boundsInRoot
        // Not squeezed away, not cut by the screen's edges, and its whole height drawn
        assertTrue("$name has no height", node.size.height > 0)
        assertTrue("$name at $bounds is off the screen", bounds.top >= 0f)
        assertTrue("$name at $bounds is off the screen", bounds.bottom <= screen.size.height)
        assertEquals("$name is cut", node.size.height.toFloat(), bounds.height, 1f)
        assertTrue("$name at $bounds is off the screen", bounds.left >= 0f)
        assertTrue("$name at $bounds is off the screen", bounds.right <= screen.size.width)
      }
      if (case.permission == CameraPermission.REFUSED) {
        // The explanation can exceed the viewport while the bottom actions stay pinned.
        compose.onNode(hasScrollAction()).performSemanticsAction(SemanticsActions.ScrollBy) {
          it(0f, screen.size.height.toFloat())
        }
        val explanation = compose.onNode(text(R.string.prescription_scan_camera_off_explanation))
        val node = explanation.fetchSemanticsNode()
        assertTrue("The end of the explanation must be visible", node.boundsInRoot.height > 0f)
        assertEquals(node.positionInRoot.y + node.size.height, node.boundsInRoot.bottom, 1f)
      }
    }
  }

  @Test
  fun atTwiceTheFontSize_eachStateStaysWhole_inPortrait() = eachState_staysWholeAtTwiceTheFontSize()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun atTwiceTheFontSize_eachStateStaysWhole_inLandscape() =
      eachState_staysWholeAtTwiceTheFontSize()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun atTwiceTheFontSize_eachStateWithSteps_staysWhole_onASmallPhoneInLandscape() =
      eachState_staysWholeAtTwiceTheFontSize(onlyWithSteps = true)

  /** The tip's checkbox and button stay whole on screen, and Back closes it. */
  private fun tip_staysWhole(fontScale: Float = 1f) {
    var dismissed: Boolean? = null
    compose.setContent {
      val density = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
        ScanContent(
            uiState = granted().copy(showUprightTip = true),
            onBack = {},
            onEnterManually = {},
            onOpenSettings = {},
            onUprightTipDismissed = { dismissed = it },
        )
      }
    }

    compose.onNodeWithTag(C.Tag.prescription_scan_tip_dont_show_again).assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.prescription_scan_tip_got_it).assertIsFullyVisible()
    Espresso.pressBack()
    compose.waitForIdle()
    assertEquals(false, dismissed)
  }

  @Test
  fun tip_keepsItsTickedBox_whenThePhoneIsRotated() {
    val restoration = StateRestorationTester(compose)
    var dismissed: Boolean? = null
    restoration.setContent {
      ScanContent(
          uiState = granted().copy(showUprightTip = true),
          onBack = {},
          onEnterManually = {},
          onOpenSettings = {},
          onUprightTipDismissed = { dismissed = it },
      )
    }
    compose.onNodeWithTag(C.Tag.prescription_scan_tip_dont_show_again).performClick()

    restoration.emulateSavedInstanceStateRestore()

    compose.onNodeWithTag(C.Tag.prescription_scan_tip_dont_show_again).assertIsOn()
    compose.onNodeWithTag(C.Tag.prescription_scan_tip_got_it).performClick()
    assertEquals(true, dismissed)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun tip_staysWhole_atTwiceTheFontSize() = tip_staysWhole(fontScale = 2f)

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun tip_staysWhole_inLandscape() = tip_staysWhole()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun tip_staysWhole_onASmallPhoneInLandscape() = tip_staysWhole()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun tip_staysWhole_onASmallPhoneInLandscape_atTwiceTheFontSize() = tip_staysWhole(fontScale = 2f)

  private fun luminance(color: androidx.compose.ui.graphics.Color) =
      0.2126 * color.red + 0.7152 * color.green + 0.0722 * color.blue

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun screenIsDark_evenWhenThePhoneUsesTheLightTheme() {
    compose.setContent {
      OncompanionTheme(darkTheme = false) {
        ScanContent(
            uiState = ScanUiState(permission = CameraPermission.REFUSED),
            onBack = {},
            onEnterManually = {},
            onOpenSettings = {},
        )
      }
    }

    // Average luminance of the rendered screen, from 0 (black) to 1 (white)
    val pixels = compose.onNodeWithTag(C.Tag.prescription_scan_screen).captureToImage().toPixelMap()
    var sum = 0.0
    var count = 0
    for (x in 0 until pixels.width step 4) {
      for (y in 0 until pixels.height step 4) {
        val color = pixels[x, y]
        sum += 0.2126 * color.red + 0.7152 * color.green + 0.0722 * color.blue
        count++
      }
    }
    val luminance = sum / count
    assertTrue("luminance was $luminance", luminance < 0.3)
  }
}
