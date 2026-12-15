// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.SMALL_LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.prescription.scan.ScanNoticeContent
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests About, read-only scan information and accessible scrolling without scan state. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AboutScreenTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun aboutExplainsTheApp_andOpensTheNoticeOrReturns() {
    var backs = 0
    var notices = 0
    compose.setContent { OncompanionTheme { AboutScreen({ backs++ }, { notices++ }) } }
    compose.onNodeWithText("oncompanion").assertIsDisplayed()
    compose
        .onNodeWithTag(C.Tag.settings_scan_notice)
        .assertTextContains(compose.activity.getString(R.string.settings_scan_notice_summary))
        .performClick()
    compose.onNodeWithTag(C.Tag.settings_back).performClick()
    assertEquals(1, backs)
    assertEquals(1, notices)
  }

  @Test
  fun rereadingUsesTheSharedBody_andOffersOnlyBack() {
    var backs = 0
    compose.setContent { OncompanionTheme { ScanNoticeScreen({ backs++ }) } }
    compose
        .onNodeWithTag(C.Tag.prescription_scan_notice_body)
        .assertTextEquals(compose.activity.getString(R.string.prescription_scan_notice_body))
    compose.onNodeWithText(compose.activity.getString(R.string.settings_scan_notice)).assertExists()
    compose.onNodeWithTag(C.Tag.prescription_scan_notice_accept).assertDoesNotExist()
    compose
        .onNodeWithContentDescription(
            compose.activity.getString(R.string.prescription_scan_notice_back)
        )
        .performClick()
    compose.onNodeWithTag(C.Tag.prescription_scan_notice_back).performScrollTo().performClick()
    assertEquals(2, backs)
  }

  @Test
  fun rereadingNeverShowsAnAcknowledgmentSaveError() {
    compose.setContent {
      OncompanionTheme { ScanNoticeContent(null, {}, saveFailed = true, title = "Scan notice") }
    }
    compose
        .onNodeWithText(compose.activity.getString(R.string.prescription_scan_notice_save_failed))
        .assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.prescription_scan_notice_accept).assertDoesNotExist()
  }

  private fun assertAboutActionsFit() {
    compose.setContent { OncompanionTheme { AboutScreen({}, {}) } }
    compose.onNodeWithTag(C.Tag.settings_scan_notice).performScrollTo().assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.settings_back).assertIsFullyVisible()
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscapeAboutKeepsBothActionsReachable() = assertAboutActionsFit()

  @Test
  @Config(qualifiers = "fr-w640dp-h360dp-xhdpi", fontScale = 2f)
  fun smallFrenchLandscapeAboutKeepsBothActionsReachable() = assertAboutActionsFit()

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscapeNoticeKeepsBackReachable() {
    compose.setContent { OncompanionTheme { ScanNoticeScreen({}) } }
    compose
        .onNodeWithTag(C.Tag.prescription_scan_notice_back)
        .performScrollTo()
        .assertIsFullyVisible()
    compose
        .onNodeWithContentDescription(
            compose.activity.getString(R.string.prescription_scan_notice_back)
        )
        .performScrollTo()
        .assertIsFullyVisible()
  }

  @Test
  @Config(qualifiers = "fr-w390dp-h844dp-xxhdpi", fontScale = 2f)
  fun frenchLargeTextNoticeRestoresItsScrollWithoutAccepting() {
    val restoration = StateRestorationTester(compose)
    restoration.setContent { OncompanionTheme { ScanNoticeScreen({}) } }
    compose
        .onNodeWithTag(C.Tag.prescription_scan_notice_body)
        .assertTextEquals(compose.activity.getString(R.string.prescription_scan_notice_body))
    compose
        .onNodeWithTag(C.Tag.prescription_scan_notice_back)
        .performScrollTo()
        .assertIsFullyVisible()
    fun scroll() =
        compose
            .onNodeWithTag(C.Tag.prescription_scan_notice)
            .fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange]
            .value()
    val before = scroll()
    assertTrue(before > 0f)
    restoration.emulateSavedInstanceStateRestore()
    assertEquals(before, scroll(), 1f)
    compose.onNodeWithTag(C.Tag.prescription_scan_notice_back).assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.prescription_scan_notice_accept).assertDoesNotExist()
  }

  @Test
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE, fontScale = 2f)
  fun smallLandscapeNoticeKeepsBackWholeAtLargeText() {
    compose.setContent { OncompanionTheme { ScanNoticeScreen({}) } }
    compose
        .onNodeWithTag(C.Tag.prescription_scan_notice_back)
        .performScrollTo()
        .assertIsFullyVisible()
  }
}
