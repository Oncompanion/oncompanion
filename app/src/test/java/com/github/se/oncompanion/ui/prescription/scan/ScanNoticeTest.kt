// Co-authored-by: ChatGPT <noreply@openai.com>
package com.github.se.oncompanion.ui.prescription.scan

import android.Manifest
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.graphics.Insets
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.medication.scan.ScanPhotoStore
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.SMALL_LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.showNavigationBar
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests the notice before camera access, acknowledgment, Back and large-text layouts. */
@RunWith(AndroidJUnit4::class)
class ScanNoticeTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  @get:Rule val folder = TemporaryFolder()
  private val camera = FakeScanCamera()
  private val settings = FakeScanNoticeSettings(accepted = false)
  private var backs = 0

  private fun model() =
      ScanViewModel(
          ScanPhotoStore(folder.newFolder()),
          FakeScanTipSettings(true),
          noticeSettings = settings,
      )

  private fun show(model: ScanViewModel) {
    compose.activity.setContent {
      OncompanionTheme { ScanScreen({}, { backs++ }, {}, viewModel = model, camera = camera) }
    }
    compose.waitForIdle()
  }

  @Test
  fun firstScan_waitsForAcknowledgment_thenShowsTheIndependentTip_andOpensCamera() {
    shadowOf(compose.activity.application).grantPermissions(Manifest.permission.CAMERA)
    val model = model()
    show(model)
    compose.onNodeWithTag(C.Tag.prescription_scan_notice).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.prescription_scan_tip).assertDoesNotExist()
    assertEquals(0, camera.starts)
    assertNull(shadowOf(compose.activity).lastRequestedPermission)
    compose.activityRule.scenario.recreate()
    show(model)
    compose.onNodeWithTag(C.Tag.prescription_scan_notice).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.prescription_scan_notice_accept).performScrollTo().performClick()
    compose.onNodeWithTag(C.Tag.prescription_scan_tip).assertIsDisplayed()
    assertEquals(0, camera.starts)
    compose.onNodeWithTag(C.Tag.prescription_scan_tip_got_it).performClick()
    compose.waitForIdle()
    assertEquals(1, camera.starts)
    compose.activityRule.scenario.recreate()
    show(model)
    compose.onNodeWithTag(C.Tag.prescription_scan_notice).assertDoesNotExist()
    assertFalse(model().uiState.value.showNotice)
  }

  @Test
  fun cameraCaptureStaysBlockedUntilBothNoticeAndTipAreClosed() {
    val model = model()
    model.onPermissionGranted()
    model.onCameraReady()
    assertFalse(model.uiState.value.canCapture)
    model.capture { fail("An acknowledged notice is required before capture") }
    model.onNoticeAccepted()
    assertFalse(model.uiState.value.canCapture)
    model.onUprightTipDismissed(false)
    assertTrue(model.uiState.value.canCapture)
    settings.canSave = false
    model.onNoticeAccepted()
    assertFalse(model.uiState.value.noticeSaveFailed)
  }

  @Test
  fun failedSave_staysOnNotice_andRetryCanAccept() {
    settings.canSave = false
    val model = model()
    show(model)
    compose.onNodeWithTag(C.Tag.prescription_scan_notice_accept).performScrollTo().performClick()
    compose
        .onNodeWithText(compose.activity.getString(R.string.prescription_scan_notice_save_failed))
        .assertExists()
    assertEquals(0, camera.starts)
    settings.canSave = true
    compose.onNodeWithTag(C.Tag.prescription_scan_notice_accept).performScrollTo().performClick()
    assertFalse(model.uiState.value.showNotice)
  }

  @Test
  fun backLeavesWithoutAccepting_orAskingForCamera_andLateAcceptDoesNothing() {
    val model = model()
    show(model)
    compose.onNodeWithTag(C.Tag.prescription_scan_notice_back).performScrollTo().performClick()
    assertEquals(1, backs)
    assertFalse(settings.accepted)
    model.onNoticeAccepted()
    assertFalse(settings.accepted)
    assertEquals(0, camera.starts)
    assertNull(shadowOf(compose.activity).lastRequestedPermission)
  }

  @Test
  fun systemBackLeavesWithoutAccepting() {
    show(model())
    compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
    assertEquals(1, backs)
    assertFalse(settings.accepted)
    assertEquals(0, camera.starts)
  }

  private fun contentActionsAreReachable() {
    var accepted = 0
    compose.setContent {
      OncompanionTheme {
        ScanContent(
            ScanUiState(showNotice = true),
            { backs++ },
            {},
            {},
            onNoticeAccepted = { accepted++ },
        )
      }
    }
    val bottomInset = 24
    compose.showNavigationBar(Insets.of(0, 0, 0, bottomInset))
    compose
        .onNodeWithTag(C.Tag.prescription_scan_notice_body)
        .assertTextEquals(compose.activity.getString(R.string.prescription_scan_notice_body))
    compose
        .onNodeWithTag(C.Tag.prescription_scan_notice_accept)
        .performScrollTo()
        .assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.prescription_scan_notice_accept).performClick()
    assertEquals(1, accepted)
    compose
        .onNodeWithTag(C.Tag.prescription_scan_notice_back)
        .performScrollTo()
        .assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.prescription_scan_notice_back).performClick()
    assertEquals(1, backs)
    val back = compose.onNodeWithTag(C.Tag.prescription_scan_notice_back).fetchSemanticsNode()
    val height = compose.onRoot().fetchSemanticsNode().size.height
    assertTrue(
        "Back must stay above the gesture bar",
        back.boundsInRoot.bottom <= height - bottomInset,
    )
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscapeActionsAreReachable() = contentActionsAreReachable()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "fr-" + SMALL_LANDSCAPE_PHONE, fontScale = 2f)
  fun frenchAt200PercentOnSmallLandscape_keepsBothActionsReachable() = contentActionsAreReachable()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "fr-w390dp-h844dp-port", fontScale = 2f)
  fun frenchAt200PercentInPortrait_keepsBothActionsReachable() = contentActionsAreReachable()
}
