// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.auth

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.SMALL_LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertSameColor
import com.github.se.oncompanion.ui.colorAt
import com.github.se.oncompanion.ui.textLayout
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import com.github.se.oncompanion.ui.theme.TertiaryDark
import com.github.se.oncompanion.ui.theme.TertiaryLight
import com.github.se.oncompanion.ui.theme.Typography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of [SignInContent]. */
@RunWith(AndroidJUnit4::class)
class SignInContentTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()

  /** Everything the content reported, in order: "signIn" or "errorShown". */
  private val events = mutableListOf<String>()

  private var uiState by mutableStateOf(SignInUiState())

  /** Shows SignInContent like the real screen does: onErrorShown clears the error. */
  private fun setContent(initial: SignInUiState) {
    uiState = initial
    composeTestRule.setContent {
      SignInContent(
          uiState = uiState,
          onSignInClick = { events += "signIn" },
          onErrorShown = {
            events += "errorShown"
            uiState = uiState.copy(error = null)
          },
      )
    }
  }

  private fun string(id: Int) = context.getString(id)

  private fun waitForText(text: String) {
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()
    }
  }

  private fun waitForNoText(text: String) {
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodes(hasText(text)).fetchSemanticsNodes().isEmpty()
    }
  }

  @Test
  fun idle_showsWelcomeSubtitleAndEnabledButton() {
    setContent(SignInUiState())
    composeTestRule.onNodeWithTag(C.Tag.sign_in_screen).assertIsDisplayed()
    composeTestRule.onNodeWithText(string(R.string.sign_in_welcome)).assertIsDisplayed()
    composeTestRule.onNodeWithText(string(R.string.sign_in_subtitle)).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.google_sign_in_button).assertIsDisplayed().assertIsEnabled()
    composeTestRule
        .onNodeWithText(string(R.string.sign_in_with_google), useUnmergedTree = true)
        .assertIsDisplayed()
  }

  @Test
  fun idle_showsNoLoadingIndicatorAndNoSnackbar() {
    setContent(SignInUiState())
    composeTestRule.onNodeWithTag(C.Tag.sign_in_loading).assertDoesNotExist()
    composeTestRule.onNodeWithText(string(R.string.sign_in_retry)).assertDoesNotExist()
    composeTestRule.runOnIdle { assertTrue(events.isEmpty()) }
  }

  @Test
  fun clickingTheButton_callsOnSignInClick() {
    setContent(SignInUiState())
    composeTestRule.onNodeWithTag(C.Tag.google_sign_in_button).performClick()
    composeTestRule.runOnIdle { assertEquals(listOf("signIn"), events) }
  }

  @Test
  fun loading_disablesTheButtonAndShowsTheIndicator() {
    setContent(SignInUiState(isLoading = true))
    composeTestRule.onNodeWithTag(C.Tag.sign_in_loading).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.google_sign_in_button).assertIsNotEnabled().performClick()
    composeTestRule.runOnIdle { assertTrue(events.isEmpty()) }
  }

  @Test
  fun loadingFinished_hidesTheIndicatorAndReenablesTheButton() {
    setContent(SignInUiState(isLoading = true))
    composeTestRule.onNodeWithTag(C.Tag.sign_in_loading).assertIsDisplayed()

    uiState = SignInUiState(isLoading = false)

    composeTestRule.onNodeWithTag(C.Tag.sign_in_loading).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.google_sign_in_button).assertIsEnabled()
  }

  @Test
  fun noConnectionError_showsItsMessageWithRetry() {
    assertSnackbarFor(SignInError.NO_CONNECTION, R.string.sign_in_error_no_connection)
  }

  @Test
  fun noGoogleAccountError_showsItsMessageWithRetry() {
    assertSnackbarFor(SignInError.NO_GOOGLE_ACCOUNT, R.string.sign_in_error_no_google_account)
  }

  @Test
  fun failedError_showsItsMessageWithRetry() {
    assertSnackbarFor(SignInError.FAILED, R.string.sign_in_error_failed)
  }

  private fun assertSnackbarFor(error: SignInError, messageRes: Int) {
    setContent(SignInUiState(error = error))
    waitForText(string(messageRes))
    composeTestRule.onNodeWithText(string(messageRes)).assertIsDisplayed()
    composeTestRule.onNodeWithText(string(R.string.sign_in_retry)).assertIsDisplayed()
    // Only the message for this error is shown
    val otherMessages =
        listOf(
                R.string.sign_in_error_no_connection,
                R.string.sign_in_error_no_google_account,
                R.string.sign_in_error_failed,
            )
            .filter { it != messageRes }
    otherMessages.forEach { composeTestRule.onNodeWithText(string(it)).assertDoesNotExist() }
  }

  @Test
  fun errorAppearingLater_showsTheSnackbar() {
    setContent(SignInUiState(isLoading = true))
    composeTestRule.onNodeWithText(string(R.string.sign_in_retry)).assertDoesNotExist()

    uiState = SignInUiState(error = SignInError.NO_CONNECTION)

    waitForText(string(R.string.sign_in_error_no_connection))
    composeTestRule.onNodeWithText(string(R.string.sign_in_retry)).assertIsDisplayed()
  }

  @Test
  fun clickingRetry_dismissesSnackbar_thenReportsErrorShownAndSignsInAgain() {
    setContent(SignInUiState(error = SignInError.FAILED))
    waitForText(string(R.string.sign_in_retry))

    composeTestRule.onNodeWithText(string(R.string.sign_in_retry)).performClick()

    waitForNoText(string(R.string.sign_in_error_failed))
    composeTestRule.runOnIdle { assertEquals(listOf("errorShown", "signIn"), events) }
  }

  @Test
  fun dismissingSnackbar_reportsErrorShownWithoutSigningIn() {
    setContent(SignInUiState(error = SignInError.NO_GOOGLE_ACCOUNT))
    waitForText(string(R.string.sign_in_error_no_google_account))

    composeTestRule
        .onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.Dismiss))
        .performSemanticsAction(SemanticsActions.Dismiss)

    waitForNoText(string(R.string.sign_in_error_no_google_account))
    composeTestRule.runOnIdle { assertEquals(listOf("errorShown"), events) }
  }

  @Test
  fun sameErrorAgainAfterRetry_showsTheSnackbarAgain() {
    setContent(SignInUiState(error = SignInError.NO_CONNECTION))
    waitForText(string(R.string.sign_in_retry))
    composeTestRule.onNodeWithText(string(R.string.sign_in_retry)).performClick()
    waitForNoText(string(R.string.sign_in_error_no_connection))

    // The retry fails the same way
    uiState = SignInUiState(error = SignInError.NO_CONNECTION)

    waitForText(string(R.string.sign_in_error_no_connection))
    composeTestRule.onNodeWithText(string(R.string.sign_in_retry)).assertIsDisplayed()
  }

  /** The color at the top of the ribbon's loop: (10, 2.1) of its 20-unit drawing, at 64 dp. */
  private fun ribbonColor() =
      composeTestRule.onNodeWithTag(C.Tag.sign_in_logo).colorAt(x = 32.dp, y = 6.72.dp)

  @Test
  fun logo_isTheRibbonReadAsTheAppName() {
    setContent(SignInUiState())

    composeTestRule
        .onNodeWithTag(C.Tag.sign_in_logo)
        .assertIsDisplayed()
        .assertContentDescriptionEquals(string(R.string.app_name))
    // The "O" placeholder is gone
    composeTestRule.onNodeWithText("O").assertDoesNotExist()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun logo_isTheVioletRibbon_inLightTheme() {
    setContent(SignInUiState())

    assertSameColor("light ribbon", TertiaryLight, ribbonColor())
  }

  @Test
  @Config(qualifiers = "night")
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun logo_isTheLavenderRibbon_inDarkTheme() {
    setContent(SignInUiState())

    assertSameColor("dark ribbon", TertiaryDark, ribbonColor())
  }

  // ----- A snackbar never covers an action (AGENTS.md) -----

  /** After an error, the snackbar's message and Retry stay above "Continue with Google". */
  private fun assertTheSnackbarIsAboveTheButton() {
    setContent(SignInUiState(error = SignInError.FAILED))
    waitForText(string(R.string.sign_in_retry))

    val button = bounds(C.Tag.google_sign_in_button)
    listOf(R.string.sign_in_error_failed, R.string.sign_in_retry).forEach { text ->
      val bottom = composeTestRule.onNodeWithText(string(text)).getUnclippedBoundsInRoot().bottom
      assertTrue(
          "${string(text)} ends at $bottom, the button starts at ${button.top}",
          bottom <= button.top,
      )
    }
    composeTestRule.onNodeWithTag(C.Tag.google_sign_in_button).assertIsFullyVisible()
  }

  @Test fun errorSnackbar_staysAboveTheButton_inPortrait() = assertTheSnackbarIsAboveTheButton()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun errorSnackbar_staysAboveTheButton_inLandscape() = assertTheSnackbarIsAboveTheButton()

  // ----- Layout (design: M2, "Login") -----

  private fun bounds(tag: String) =
      composeTestRule.onNodeWithTag(tag, useUnmergedTree = true).getUnclippedBoundsInRoot()

  @Test
  fun portrait_putsTheLakeAcrossTheTop_andTheButtonAtTheBottom() {
    setContent(SignInUiState())

    val root = composeTestRule.onRoot().getUnclippedBoundsInRoot()
    val scene = bounds(C.Tag.sign_in_scene)
    assertEquals(0.dp, scene.top)
    assertEquals(root.width, scene.width)
    assertTrue("The ribbon is under the lake", bounds(C.Tag.sign_in_logo).top >= scene.bottom)
    val button = bounds(C.Tag.google_sign_in_button)
    assertTrue("The button is below the welcome", button.top > bounds(C.Tag.sign_in_logo).bottom)
    assertTrue("The button is in the lower part", button.top > root.height / 2)
    composeTestRule.onNodeWithTag(C.Tag.google_sign_in_button).assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscape_putsTheLakeOnTheLeftHalf_andTheWelcomeNextToIt() {
    setContent(SignInUiState())

    val root = composeTestRule.onRoot().getUnclippedBoundsInRoot()
    val scene = bounds(C.Tag.sign_in_scene)
    assertEquals(0.dp, scene.left)
    assertEquals(root.height, scene.height)
    assertEquals(root.width.value / 2, scene.width.value, 1f)
    assertTrue("The ribbon is right of the lake", bounds(C.Tag.sign_in_logo).left >= scene.right)
    assertTrue(
        "The button is right of the lake",
        bounds(C.Tag.google_sign_in_button).left >= scene.right,
    )
    composeTestRule.onNodeWithTag(C.Tag.google_sign_in_button).assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w360dp-h640dp", fontScale = 2f)
  fun smallPhoneAt200Percent_keepsTheLake_andScrollsTheWelcome() {
    setContent(SignInUiState())

    assertBothEndsOfWelcomeAreReachable()
    composeTestRule.onNodeWithTag(C.Tag.google_sign_in_button).assertIsFullyVisible()
    // The welcome uses at most three quarters of the area above the fixed sign-in action.
    val availableHeight =
        composeTestRule.onNode(hasScrollAction()).getUnclippedBoundsInRoot().bottom
    assertTrue(bounds(C.Tag.sign_in_scene).height >= availableHeight * 0.25f)
  }

  @Test
  @Config(qualifiers = "w800dp-h360dp")
  // Real text measurement: without it, Robolectric lays the text out far smaller
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun landscape_showsTheWholeWelcome_withASmallerTitle() {
    // In the app's theme: Figtree's line heights decide whether the welcome fits
    composeTestRule.setContent {
      OncompanionTheme(darkTheme = false) { SignInContent(SignInUiState(), {}, {}) }
    }

    composeTestRule.onNodeWithText(string(R.string.sign_in_subtitle)).assertIsFullyVisible()
    val title = composeTestRule.onNodeWithText(string(R.string.sign_in_welcome)).textLayout()
    assertEquals(Typography.headlineMedium.fontSize, title.layoutInput.style.fontSize)
    composeTestRule.onNodeWithTag(C.Tag.google_sign_in_button).assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE, fontScale = 2f)
  fun smallLandscapeAt200Percent_keepsTheButtonOnScreen_andScrollsTheWelcome() {
    setContent(SignInUiState())

    composeTestRule.onNodeWithTag(C.Tag.google_sign_in_button).assertIsFullyVisible()
    assertBothEndsOfWelcomeAreReachable()
    composeTestRule.onNodeWithTag(C.Tag.google_sign_in_button).assertIsFullyVisible()
  }

  /** Each end of a tall paragraph must be fully readable within the scrolling viewport. */
  private fun assertBothEndsOfWelcomeAreReachable() {
    val subtitle = composeTestRule.onNodeWithText(string(R.string.sign_in_subtitle))
    val scroll = composeTestRule.onNode(hasScrollAction())
    val layout = subtitle.textLayout()
    assertTrue("The paragraph must lay out all its text", !layout.hasVisualOverflow)

    for (line in listOf(0, layout.lineCount - 1)) {
      val viewport = scroll.fetchSemanticsNode().boundsInRoot
      val origin = subtitle.fetchSemanticsNode().positionInRoot.y
      val lineTop = origin + layout.getLineTop(line)
      val lineBottom = origin + layout.getLineBottom(line)
      val distance = if (line == 0) lineTop - viewport.top else lineBottom - viewport.bottom
      scroll.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, distance) }
      composeTestRule.waitForIdle()

      val node = subtitle.fetchSemanticsNode()
      val visible = node.boundsInRoot
      val top = node.positionInRoot.y + layout.getLineTop(line)
      val bottom = node.positionInRoot.y + layout.getLineBottom(line)
      assertTrue("Line $line starts above the visible text", top >= visible.top - 1f)
      assertTrue("Line $line ends below the visible text", bottom <= visible.bottom + 1f)
      composeTestRule.onNodeWithTag(C.Tag.google_sign_in_button).assertIsFullyVisible()
    }
  }
}
