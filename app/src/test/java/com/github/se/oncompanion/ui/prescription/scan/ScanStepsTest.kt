// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.prescription.scan

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.saveScreenshot
import com.github.se.oncompanion.ui.theme.OnSurfaceDark
import com.github.se.oncompanion.ui.theme.PrimaryDark
import com.github.se.oncompanion.ui.theme.SurfaceDark
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of the scan's steps, [ScanSteps], on each scan screen. */
@RunWith(AndroidJUnit4::class)
class ScanStepsTest {

  @get:Rule val compose = createComposeRule()

  @get:Rule val temporaryFolder = TemporaryFolder()

  private val photo: File by lazy {
    temporaryFolder.newFile().apply {
      outputStream().use {
        Bitmap.createBitmap(30, 42, Bitmap.Config.ARGB_8888)
            .compress(Bitmap.CompressFormat.JPEG, 90, it)
      }
    }
  }

  private fun string(id: Int) = ApplicationProvider.getApplicationContext<Context>().getString(id)

  private val granted =
      ScanUiState(permission = CameraPermission.GRANTED, camera = CameraStatus.READY)

  /** Each screen of the scan and the step it shows, or null for the screens without steps. */
  private val screens: List<Pair<ScanUiState, ScanStep?>> by lazy {
    listOf(
        // Behind the tip, the camera that is about to open
        ScanUiState(showUprightTip = true) to ScanStep.PHOTO,
        granted.copy(camera = CameraStatus.STARTING) to ScanStep.PHOTO,
        granted to ScanStep.PHOTO,
        granted.copy(photo = photo) to ScanStep.CHECK,
        granted.copy(photo = photo, isReading = true) to ScanStep.REVIEW,
        granted.copy(photo = photo, nothingRead = NothingRead.NO_TEXT) to ScanStep.CHECK,
        granted.copy(photo = photo, nothingRead = NothingRead.NOT_A_PRESCRIPTION) to ScanStep.CHECK,
        ScanUiState() to null,
        ScanUiState(permission = CameraPermission.REFUSED) to null,
        granted.copy(camera = CameraStatus.UNAVAILABLE) to null,
    )
  }

  private fun showing(first: ScanUiState): (ScanUiState) -> Unit {
    var state by mutableStateOf(first)
    compose.setContent {
      ScanContent(uiState = state, onBack = {}, onEnterManually = {}, onOpenSettings = {})
    }
    return {
      state = it
      compose.waitForIdle()
    }
  }

  private fun stepNode(step: Int) = compose.onNodeWithTag(C.Tag.prescriptionScanStep(step), true)

  /** Whether [step] shows a tick instead of its number. */
  private fun isTicked(step: Int) =
      compose
          .onAllNodes(
              hasTestTag(C.Tag.prescription_scan_step_done) and
                  hasAnyAncestor(hasTestTag(C.Tag.prescriptionScanStep(step))),
              useUnmergedTree = true,
          )
          .fetchSemanticsNodes()
          .isNotEmpty()

  @Test fun eachScreen_showsItsStep_toScreenReadersToo() = eachScreen_showsItsStep()

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun onAShortScreen_eachScreen_showsItsStep_toScreenReadersToo() = eachScreen_showsItsStep()

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun onAShortScreen_theStepsStandBesideThePhoto_oneUnderTheOther() {
    showing(screens.first { it.second == ScanStep.CHECK }.first)
    fun bounds(node: SemanticsNodeInteraction) = node.fetchSemanticsNode().boundsInRoot
    val steps = bounds(compose.onNodeWithTag(C.Tag.prescription_scan_steps))
    val photo = bounds(compose.onNodeWithTag(C.Tag.prescription_scan_photo))
    val each = (1..3).map { bounds(stepNode(it)) }

    // Beside the photo, at the same height, not above it
    assertTrue(steps.right <= photo.left)
    assertTrue(photo.top < steps.bottom)
    // One under the other, lined up on the left
    each.zipWithNext { above, below ->
      assertEquals(above.left, below.left, 1f)
      assertTrue(above.bottom < below.top)
    }
  }

  private fun eachScreen_showsItsStep() {
    val show = showing(screens.first().first)
    screens.forEach { (state, step) ->
      show(state)
      val steps = compose.onNodeWithTag(C.Tag.prescription_scan_steps)
      if (step == null) {
        steps.assertDoesNotExist()
        return@forEach
      }
      val number = step.ordinal + 1
      steps.assertContentDescriptionEquals(
          string(R.string.prescription_scan_step_of)
              .replace("%1\$d", "$number")
              .replace("%2\$d", "3")
              .replace("%3\$s", string(step.label))
      )
      // The steps before the current one are ticked; the current one and those after show their
      // number
      (1..3).forEach { assertEquals("step $it on $state", it < number, isTicked(it)) }
    }
  }

  @Test
  fun stepOf_eachState_matchesTheScreenShown() {
    screens.forEach { (state, step) -> assertEquals("$state", step, state.step()) }
  }

  @Test
  @Config(qualifiers = "w390dp-h844dp-xhdpi")
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun steps_lookAsInTheFigma_doneAndCurrentFilled_toComeOutlined() {
    val show = showing(granted)
    val density = compose.density.density
    /** The color of [step]'s circle, just inside its left edge, away from its number or tick. */
    fun circleColor(step: Int): Color {
      val image = stepNode(step).captureToImage().toPixelMap()
      val radius = image.height / 2
      return image[(4 * density).toInt(), radius]
    }
    fun near(expected: Color, actual: Color) =
        listOf(
                expected.red to actual.red,
                expected.green to actual.green,
                expected.blue to actual.blue,
            )
            .all { (e, a) -> kotlin.math.abs(e - a) < 0.03f }

    // Checking the photo: the photo done, the check current, the review to come
    show(granted.copy(photo = photo))
    assertTrue("done is filled", near(PrimaryDark, circleColor(1)))
    assertTrue("current is filled", near(PrimaryDark, circleColor(2)))
    assertTrue("to come is outlined, the screen inside", near(SurfaceDark, circleColor(3)))

    // Under the top bar, centered, with 20 dp circles
    val bar = compose.onNodeWithTag(C.Tag.prescription_scan_steps).fetchSemanticsNode().boundsInRoot
    val screen =
        compose.onNodeWithTag(C.Tag.prescription_scan_screen).fetchSemanticsNode().boundsInRoot
    assertEquals(screen.center.x, bar.center.x, density)
    assertEquals(20f, stepNode(1).fetchSemanticsNode().boundsInRoot.height / density, 1f)

    // The camera: 8 dp above the viewfinder, and only the photo step filled
    show(granted)
    val steps =
        compose.onNodeWithTag(C.Tag.prescription_scan_steps).fetchSemanticsNode().boundsInRoot
    val viewfinder =
        compose.onNodeWithTag(C.Tag.prescription_scan_viewfinder).fetchSemanticsNode().boundsInRoot
    assertEquals(steps.bottom + 8 * density, viewfinder.top, density)
    assertTrue("current is filled", near(PrimaryDark, circleColor(1)))
    assertTrue("to come is outlined", near(SurfaceDark, circleColor(2)))
    // The outline itself is the light text color, dimmed
    val outline = stepNode(3).captureToImage().toPixelMap().let { it[0, it.height / 2] }
    assertTrue(
        "outline $outline",
        outline.red > SurfaceDark.red && outline.red <= OnSurfaceDark.red,
    )
  }

  @Test
  @Config(qualifiers = "fr-w320dp-h640dp-xhdpi")
  // Text is measured as on a phone only with the native graphics
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun inFrench_onANarrowPhoneAtTwiceTheFontSize_theStepsWrap_andStayOnScreen() {
    compose.setContent {
      val density = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
        ScanContent(uiState = granted, onBack = {}, onEnterManually = {}, onOpenSettings = {})
      }
    }
    val screen = compose.onNodeWithTag(C.Tag.prescription_scan_screen).fetchSemanticsNode().size
    val steps =
        compose.onNodeWithTag(C.Tag.prescription_scan_steps).fetchSemanticsNode().boundsInRoot
    val step = stepNode(1).fetchSemanticsNode().boundsInRoot
    assertTrue("steps at $steps off the screen", steps.left >= 0f && steps.right <= screen.width)
    assertTrue("steps at $steps on one line", steps.height > 1.5f * step.height)
    (1..3).forEach {
      val bounds = stepNode(it).fetchSemanticsNode().boundsInRoot
      assertTrue(
          "step $it at $bounds off the screen",
          bounds.left >= 0f && bounds.right <= screen.width,
      )
    }
  }

  /** A light page with dark lines of text, so the screenshots show a photo of a prescription. */
  private fun page(): File =
      temporaryFolder.newFile().apply {
        val bitmap = Bitmap.createBitmap(300, 424, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(android.graphics.Color.rgb(240, 238, 232))
        val ink = android.graphics.Paint().apply { color = android.graphics.Color.rgb(60, 60, 70) }
        val canvas = android.graphics.Canvas(bitmap)
        for (line in 0 until 14) {
          val y = 50f + line * 24f
          canvas.drawRect(30f, y, if (line % 3 == 2) 180f else 270f, y + 6f, ink)
        }
        outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
      }

  @Test
  @Config(qualifiers = "w390dp-h844dp-xhdpi")
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun eachScreen_withItsSteps_isRenderedForTheDocs() {
    val page = page()
    val show = showing(granted)
    listOf(
            "camera" to granted,
            "check" to granted.copy(photo = page),
            "reading" to granted.copy(photo = page, isReading = true),
            "couldnt-read" to granted.copy(photo = page, nothingRead = NothingRead.NO_TEXT),
        )
        .forEach { (name, state) ->
          show(state)
          compose.waitUntil(5_000) {
            state.photo == null ||
                compose
                    .onAllNodes(hasTestTag(C.Tag.prescription_scan_photo))
                    .fetchSemanticsNodes()
                    .isNotEmpty()
          }
          compose.onNodeWithTag(C.Tag.prescription_scan_steps).assertIsDisplayed()
          compose.saveScreenshot("scan-steps-$name")
        }
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun checkThePhoto_inLandscapeAtTwiceTheFontSize_isRenderedForTheDocs() {
    val state = granted.copy(photo = page())
    compose.setContent {
      val density = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
        ScanContent(uiState = state, onBack = {}, onEnterManually = {}, onOpenSettings = {})
      }
    }
    compose.waitUntil(5_000) {
      compose
          .onAllNodes(hasTestTag(C.Tag.prescription_scan_photo))
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
    compose.onNodeWithTag(C.Tag.prescription_scan_steps).assertIsDisplayed()
    compose.saveScreenshot("scan-steps-landscape")
  }
}
