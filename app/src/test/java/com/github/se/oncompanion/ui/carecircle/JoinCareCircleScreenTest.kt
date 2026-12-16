// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>
// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.ui.carecircle

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextInputSelection
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.TextRange
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CareCircleInvite
import com.github.se.oncompanion.model.carecircle.CareCircleMemberDetails
import com.github.se.oncompanion.model.carecircle.FakeCareCircleInviteRepository
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.SMALL_PHONE
import com.github.se.oncompanion.ui.assertIsAboveKeyboard
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertOutsideTapDismisses
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.showKeyboard
import com.github.se.oncompanion.ui.tapField
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of [JoinCareCircleScreen]. */
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@RunWith(AndroidJUnit4::class)
class JoinCareCircleScreenTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  private val context: Context = ApplicationProvider.getApplicationContext()

  private fun string(id: Int, vararg args: Any) = context.getString(id, *args)

  private val hasError = SemanticsMatcher.keyIsDefined(SemanticsProperties.Error)
  private val hasNoError = SemanticsMatcher.keyNotDefined(SemanticsProperties.Error)

  private fun node(tag: String) = composeTestRule.onNodeWithTag(tag)

  private fun assertText(text: String) {
    composeTestRule.onNodeWithText(text, useUnmergedTree = true).assertExists()
  }

  // --- JoinCareCircleContent ---

  private var uiState by mutableStateOf(JoinCareCircleUiState())
  private val events = mutableListOf<String>()

  /** Shows the content like the real screen does: typing updates the state. */
  private fun setContent(
      initial: JoinCareCircleUiState,
      removedFrom: String? = null,
      onBack: (() -> Unit)? = null,
  ) {
    uiState = initial
    composeTestRule.setContent {
      JoinCareCircleContent(
          uiState = uiState,
          onCodeChange = { uiState = uiState.copy(code = it, error = null) },
          onJoin = { events += "join" },
          onDone = { events += "done" },
          onOpenProfile = { events += "profile" },
          onBack = onBack,
          removedFrom = removedFrom,
          onRemovalShown = { events += "removal shown" },
      )
    }
  }

  @Test
  fun outsideTapWorksWhenJoiningAnotherCircleAndJoinStillRuns() {
    setContent(JoinCareCircleUiState(), onBack = {})
    composeTestRule.assertOutsideTapDismisses(
        C.Tag.join_circle_screen,
        C.Tag.join_circle_code_field,
        text = "ABCDEFGHJK",
    )
    node(C.Tag.join_circle_join_button).tapField()
    composeTestRule.runOnIdle { assertEquals(listOf("join"), events) }
  }

  @Test
  @Config(sdk = [34])
  fun outsideTapDismissesFocusAndKeepsDraft() {
    setContent(JoinCareCircleUiState())
    composeTestRule.assertOutsideTapDismisses(
        C.Tag.join_circle_screen,
        C.Tag.join_circle_code_field,
        text = "ABCDE",
    )
  }

  @Test
  @Config(sdk = [34], qualifiers = LANDSCAPE_PHONE)
  fun landscapeOutsideTapDismissesFocusAndKeepsDraft() {
    setContent(JoinCareCircleUiState())
    composeTestRule.showKeyboard(180)
    composeTestRule.assertOutsideTapDismisses(
        C.Tag.join_circle_screen,
        C.Tag.join_circle_code_field,
        text = "ABCDE",
    )
  }

  @Test
  fun content_header_showsTheSharedBandAndProfile() {
    setContent(JoinCareCircleUiState())
    node(C.Tag.join_circle_header).assertIsDisplayed()
    node(C.Tag.join_circle_profile).performClick()
    composeTestRule.runOnIdle { assertEquals(listOf("profile"), events) }
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE, fontScale = 2f)
  fun content_largeTextKeyboard_keepsJoinReachable() {
    setContent(JoinCareCircleUiState(code = "ABCDEFGHJK"))
    node(C.Tag.join_circle_code_field).performScrollTo().requestFocus()
    composeTestRule.showKeyboard(500)
    node(C.Tag.join_circle_join_button).performScrollTo().assertIsAboveKeyboard(500)
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE, fontScale = 2f)
  fun content_joinedWithLargeText_keepsContinueAndProfileReachable() {
    setContent(JoinCareCircleUiState(phase = JoinPhase.Joined("Marie", wasAlreadyMember = false)))
    node(C.Tag.join_circle_continue).performScrollTo().assertIsFullyVisible()
    node(C.Tag.join_circle_profile).performScrollTo().assertIsFullyVisible()
    node(C.Tag.join_circle_header).assertExists()
  }

  @Test
  fun content_empty_showsTheForm_withJoinDisabled() {
    setContent(JoinCareCircleUiState())
    node(C.Tag.join_circle_screen).assertIsDisplayed()
    assertText(string(R.string.join_circle_title))
    assertText(string(R.string.join_circle_subtitle))
    assertText(string(R.string.join_circle_code_hint))
    node(C.Tag.join_circle_code_field).assert(hasNoError)
    node(C.Tag.join_circle_join_button).assertIsNotEnabled()
    // The waiting state: what to do without a code, and the profile
    assertText(string(R.string.join_circle_no_code_hint))
    node(C.Tag.join_circle_profile).assertIsEnabled()
    node(C.Tag.join_circle_back).assertDoesNotExist()
    node(C.Tag.join_circle_joined).assertDoesNotExist()
  }

  @Test
  fun content_typingAFullCode_enablesJoin_andJoinCallsOnJoin() {
    setContent(JoinCareCircleUiState())
    node(C.Tag.join_circle_code_field).performTextInput("abcde-fghjk")
    node(C.Tag.join_circle_code_field).assertTextContains("ABCDEFGHJK")
    node(C.Tag.join_circle_join_button).assertIsEnabled().performScrollTo().performClick()
    composeTestRule.runOnIdle { assertEquals(listOf("join"), events) }
  }

  @Test
  fun content_pastingFormattedCode_limitsToTenCharacters_withoutSubmitting() {
    setContent(JoinCareCircleUiState())
    node(C.Tag.join_circle_code_field).performTextInput(" abcde-fghjk EXTRA ")
    node(C.Tag.join_circle_code_field).assertTextContains("ABCDEFGHJK")
    composeTestRule.runOnIdle {
      assertEquals("ABCDEFGHJK", uiState.code)
      assertTrue(events.isEmpty())
    }
    node(C.Tag.join_circle_join_button).assertIsEnabled()
  }

  @Test
  @Config(fontScale = 2f, qualifiers = LANDSCAPE_PHONE)
  fun content_largeText_keepsEditorAndJoinReachable() {
    setContent(JoinCareCircleUiState(code = "ABCDEFGHJK"))
    node(C.Tag.join_circle_code_field).performScrollTo().assertIsFullyVisible()
    node(C.Tag.join_circle_join_button).performScrollTo().assertIsFullyVisible()
  }

  @Test
  fun content_codeCanBeCorrectedAndCleared() {
    setContent(JoinCareCircleUiState(code = "ABCDEFGHJK"))
    node(C.Tag.join_circle_code_field).performTextReplacement("abcde-fghjm")
    node(C.Tag.join_circle_code_field).assertTextContains("ABCDEFGHJM")
    node(C.Tag.join_circle_code_field).performTextInputSelection(TextRange(3, 5))
    node(C.Tag.join_circle_code_field).performTextInput("xy")
    node(C.Tag.join_circle_code_field).assertTextContains("ABCXYFGHJM")
    node(C.Tag.join_circle_code_field).performTextInputSelection(TextRange(4))
    node(C.Tag.join_circle_code_field).performKeyInput {
      keyDown(Key.Backspace)
      keyUp(Key.Backspace)
    }
    node(C.Tag.join_circle_code_field).assertTextContains("ABCYFGHJM")
    node(C.Tag.join_circle_join_button).assertIsNotEnabled()
    composeTestRule.runOnIdle { assertTrue(events.isEmpty()) }
    node(C.Tag.join_circle_code_field).performTextClearance()
    composeTestRule.runOnIdle { assertEquals("", uiState.code) }
    node(C.Tag.join_circle_join_button).assertIsNotEnabled()
  }

  @Test
  @Config(fontScale = 2f)
  fun content_largeText_canCorrectTheLastCharacter() {
    setContent(JoinCareCircleUiState(code = "ABCDEFGHJK"))
    node(C.Tag.join_circle_code_field).performScrollTo().requestFocus()
    node(C.Tag.join_circle_code_field).performTextInputSelection(TextRange(9, 10))
    node(C.Tag.join_circle_code_field).performTextInput("m")
    node(C.Tag.join_circle_code_field).assertTextContains("ABCDEFGHJM")
    node(C.Tag.join_circle_join_button).performScrollTo().assertIsFullyVisible()
  }

  @Test
  fun content_keyboardDone_doesNotSubmitAnIncompleteCode() {
    setContent(JoinCareCircleUiState(code = "ABC"))
    node(C.Tag.join_circle_code_field).performImeAction()
    composeTestRule.runOnIdle { assertTrue(events.isEmpty()) }
  }

  @Test
  fun content_keyboardDone_joins() {
    setContent(JoinCareCircleUiState(code = "ABCDEFGHJK"))
    node(C.Tag.join_circle_code_field).performImeAction()
    composeTestRule.runOnIdle { assertEquals(listOf("join"), events) }
  }

  @Test
  fun content_profile_callsOnOpenProfile() {
    setContent(JoinCareCircleUiState())
    node(C.Tag.join_circle_profile).performClick()
    composeTestRule.runOnIdle { assertEquals(listOf("profile"), events) }
  }

  @Test
  fun content_joiningAnotherCircle_backAndProfileRemainAvailableInEveryState() {
    setContent(JoinCareCircleUiState(), onBack = { events += "back" })
    val states =
        listOf(
            JoinCareCircleUiState(code = "ABCDE"),
            JoinCareCircleUiState(error = JoinCareCircleError.INVALID_CODE),
            JoinCareCircleUiState(phase = JoinPhase.Joining),
            JoinCareCircleUiState(phase = JoinPhase.Joined("Anne", wasAlreadyMember = false)),
        )
    for (state in states) {
      uiState = state
      node(C.Tag.join_circle_back).assertIsEnabled().performScrollTo().performClick()
      node(C.Tag.join_circle_profile).assertIsEnabled()
    }
    composeTestRule.runOnIdle { assertEquals(List(states.size) { "back" }, events) }
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun content_joiningAnotherCircle_landscapeKeyboardKeepsBackAndProfileReachable() {
    setContent(JoinCareCircleUiState(code = "ABCDE"), onBack = { events += "back" })
    node(C.Tag.join_circle_code_field).performScrollTo().requestFocus()
    composeTestRule.showKeyboard(500)
    for (tag in listOf(C.Tag.join_circle_back, C.Tag.join_circle_profile)) {
      node(tag).performScrollTo().assertIsFullyVisible()
      node(tag).assertIsAboveKeyboard(500)
    }
    node(C.Tag.join_circle_back).performClick()
    composeTestRule.runOnIdle { assertEquals(listOf("back"), events) }
  }

  @Test
  fun content_joined_stillOffersTheProfile_butNotTheNoCodeHint() {
    setContent(JoinCareCircleUiState(phase = JoinPhase.Joined("Marie", wasAlreadyMember = false)))
    node(C.Tag.join_circle_profile).assertIsEnabled()
    node(C.Tag.join_circle_no_code_hint).assertDoesNotExist()
  }

  @Test
  fun content_eachError_showsItsMessageUnderTheField() {
    val messages =
        mapOf(
            JoinCareCircleError.INVALID_CODE to R.string.join_circle_error_invalid,
            JoinCareCircleError.OFFLINE to R.string.join_circle_error_offline,
            JoinCareCircleError.NOT_SIGNED_IN to R.string.join_circle_error_not_signed_in,
            JoinCareCircleError.FAILED to R.string.join_circle_error_failed,
        )
    setContent(JoinCareCircleUiState(code = "ABCDEFGHJK"))
    messages.forEach { (error, message) ->
      uiState = JoinCareCircleUiState(code = "ABCDEFGHJK", error = error)
      composeTestRule.waitForIdle()
      node(C.Tag.join_circle_code_field).assert(hasError)
      assertText(string(message))
    }
  }

  @Test
  fun content_joining_showsASpinner_andDisablesEverything() {
    setContent(JoinCareCircleUiState(code = "ABCDEFGHJK", phase = JoinPhase.Joining))
    node(C.Tag.join_circle_joining).assertExists()
    node(C.Tag.join_circle_join_button).assertIsNotEnabled()
    node(C.Tag.join_circle_code_field).assertIsNotEnabled()
  }

  @Test
  fun content_joined_showsWhoseCircle_andContinueCallsOnDone() {
    setContent(
        JoinCareCircleUiState(
            code = "ABCDEFGHJK",
            phase = JoinPhase.Joined("Marie", wasAlreadyMember = false),
        )
    )
    node(C.Tag.join_circle_joined).assertIsDisplayed()
    assertText(string(R.string.join_circle_joined, "Marie"))
    assertText(string(R.string.join_circle_joined_hint))
    node(C.Tag.join_circle_code_field).assertDoesNotExist()

    node(C.Tag.join_circle_continue).performScrollTo().performClick()
    composeTestRule.runOnIdle { assertEquals(listOf("done"), events) }
  }

  @Test
  fun content_alreadyMember_saysSo() {
    setContent(JoinCareCircleUiState(phase = JoinPhase.Joined("Marie", wasAlreadyMember = true)))
    assertText(string(R.string.join_circle_already_member, "Marie"))
  }

  @Test
  fun content_joined_withoutTheirName_namesNobody() {
    setContent(JoinCareCircleUiState(phase = JoinPhase.Joined("", wasAlreadyMember = false)))
    assertText(string(R.string.join_circle_joined_unnamed))
    composeTestRule.onNodeWithText(string(R.string.join_circle_joined, "")).assertDoesNotExist()
  }

  @Test
  fun content_alreadyMember_withoutTheirName_namesNobody() {
    setContent(JoinCareCircleUiState(phase = JoinPhase.Joined(" ", wasAlreadyMember = true)))
    assertText(string(R.string.join_circle_already_member_unnamed))
  }

  @Test
  fun content_keyboardOpen_joinCanBeScrolledAboveIt() {
    setContent(JoinCareCircleUiState(code = "ABCDEFGHJK"))
    val keyboardHeight = 600

    node(C.Tag.join_circle_code_field).requestFocus()
    composeTestRule.showKeyboard(keyboardHeight)

    node(C.Tag.join_circle_join_button).performScrollTo().assertIsAboveKeyboard(keyboardHeight)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun content_landscapeKeyboardOpen_keepsTheCodeFieldVisible() {
    setContent(JoinCareCircleUiState())
    val keyboardHeight = 500

    // Focus without a tap: a tap can open the text handle, a window of its own
    node(C.Tag.join_circle_code_field).performScrollTo().requestFocus()
    composeTestRule.showKeyboard(keyboardHeight)

    node(C.Tag.join_circle_code_field).performScrollTo().assertIsFullyVisible()
    node(C.Tag.join_circle_code_field).assertIsAboveKeyboard(keyboardHeight)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun content_removedFromACircle_saysSo_withoutCoveringJoin_thenGoesAway() {
    setContent(JoinCareCircleUiState(code = "ABCDEFGHJK"), removedFrom = "Anne")
    val message = context.getString(R.string.removed_from_circle, "Anne")
    composeTestRule.onNodeWithText(message).assertIsDisplayed()

    // The message is the screen's bottom bar: Join can be reached above it
    node(C.Tag.join_circle_join_button).performScrollTo().assertIsFullyVisible()
    val join = node(C.Tag.join_circle_join_button).fetchSemanticsNode().boundsInRoot
    val bar = node(C.Tag.removed_from_circle_snackbar).fetchSemanticsNode().boundsInRoot
    assertTrue(
        "Join ends at ${join.bottom}, the message starts at ${bar.top}",
        join.bottom <= bar.top,
    )

    // It goes away on its own, once
    composeTestRule.mainClock.advanceTimeBy(10_000)
    composeTestRule.onNodeWithText(message).assertDoesNotExist()
    assertEquals(listOf("removal shown"), events)
  }

  // --- JoinCareCircleScreen with a view model ---

  @Test
  fun screen_typingAValidCodeAndJoining_showsTheConfirmation() {
    val auth = FakeAuthRepository(onSignIn = { AuthUser(uid = "caregiver") })
    runBlocking { auth.signInWithGoogle("token") }
    val invites = FakeCareCircleInviteRepository()
    invites.setInvites(
        listOf(
            CareCircleInvite(
                inviteCode = "ABCDEFGHJK",
                ownerUid = "patient",
                ownerFirstName = "Marie",
                details = CareCircleMemberDetails(firstName = "Sam"),
            )
        )
    )
    var doneCalls = 0
    val viewModel = JoinCareCircleViewModel(SavedStateHandle(), auth, invites)
    composeTestRule.setContent {
      JoinCareCircleScreen(
          viewModel = viewModel,
          onDone = { doneCalls++ },
          onOpenProfile = {},
          onSignedOut = {},
      )
    }

    node(C.Tag.join_circle_code_field).performTextInput("abcde-fghjk")
    node(C.Tag.join_circle_join_button).performScrollTo().performClick()

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag(C.Tag.join_circle_joined).fetchSemanticsNodes().isNotEmpty()
    }
    assertText(string(R.string.join_circle_joined, "Marie"))
    node(C.Tag.join_circle_continue).performScrollTo().performClick()
    composeTestRule.runOnIdle { assertEquals(1, doneCalls) }
  }

  @Test
  fun screen_rotationKeepsTheDraftAndBackAction() {
    val vm =
        JoinCareCircleViewModel(
            SavedStateHandle(),
            FakeAuthRepository(),
            FakeCareCircleInviteRepository(),
        )
    val screen =
        @androidx.compose.runtime.Composable {
          JoinCareCircleScreen(
              viewModel = vm,
              onDone = {},
              onOpenProfile = {},
              onSignedOut = {},
              onBack = { events += "back" },
          )
        }
    composeTestRule.setContent(screen)
    node(C.Tag.join_circle_code_field).performTextInput(" ab-cde ")
    node(C.Tag.join_circle_code_field).assertTextContains("ABCDE")
    node(C.Tag.join_circle_join_button).assertIsNotEnabled()
    composeTestRule.activityRule.scenario.recreate()
    composeTestRule.activity.setContent(content = screen)
    node(C.Tag.join_circle_code_field).assertTextContains("ABCDE")
    node(C.Tag.join_circle_join_button).assertIsNotEnabled()
    node(C.Tag.join_circle_code_field).performTextInputSelection(TextRange(5))
    node(C.Tag.join_circle_code_field).performTextInput("fghjk")
    node(C.Tag.join_circle_code_field).assertTextContains("ABCDEFGHJK")
    node(C.Tag.join_circle_join_button).assertIsEnabled()
    composeTestRule.runOnIdle {
      assertEquals("ABCDEFGHJK", vm.uiState.value.code)
      assertEquals(null, vm.uiState.value.error)
      assertEquals(JoinPhase.Typing, vm.uiState.value.phase)
      assertTrue(events.isEmpty())
    }
    node(C.Tag.join_circle_back).performScrollTo().performClick()
    composeTestRule.runOnIdle { assertEquals(listOf("back"), events) }
  }

  @Test
  fun screen_signedOut_joiningSendsToSignIn() {
    var signedOutCalls = 0
    val viewModel =
        JoinCareCircleViewModel(
            SavedStateHandle(),
            FakeAuthRepository(),
            FakeCareCircleInviteRepository(),
        )
    composeTestRule.setContent {
      JoinCareCircleScreen(
          viewModel = viewModel,
          onDone = {},
          onOpenProfile = {},
          onSignedOut = { signedOutCalls++ },
      )
    }

    node(C.Tag.join_circle_code_field).performTextInput("abcde-fghjk")
    node(C.Tag.join_circle_join_button).performScrollTo().performClick()

    composeTestRule.waitUntil(timeoutMillis = 5_000) { signedOutCalls > 0 }
    composeTestRule.runOnIdle { assertEquals(1, signedOutCalls) }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "fr-rFR-" + SMALL_PHONE, fontScale = 2f)
  fun largestTextFrenchPortrait_keepsJoinAndSuccessActionsReadable() = largeTextJoin()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE, fontScale = 2f)
  fun largestTextLandscape_keepsJoinAndSuccessActionsReadable() = largeTextJoin()

  private fun largeTextJoin() {
    var state by
        mutableStateOf(
            JoinCareCircleUiState(code = "K7M2PQ9XRT", error = JoinCareCircleError.INVALID_CODE)
        )
    var clicks = 0
    composeTestRule.setContent {
      OncompanionTheme {
        JoinCareCircleContent(
            state,
            { state = state.copy(code = it) },
            { clicks++ },
            { clicks++ },
            { clicks++ },
        )
      }
    }
    node(C.Tag.join_circle_code_field).revealForLargeText().requestFocus()
    composeTestRule.showKeyboard(180)
    for (tag in
        listOf(
            C.Tag.join_circle_code_field,
            C.Tag.join_circle_join_button,
            C.Tag.join_circle_profile,
        )) {
      node(tag).revealForLargeText()
      // The ten-cell editor intentionally scrolls horizontally instead of shrinking its letters.
      if (tag == C.Tag.join_circle_code_field)
          node(tag).assertIsDisplayed().assertTextContains("K7M2PQ9XRT")
      else composeTestRule.assertReadable(tag)
      node(tag).assertIsAboveKeyboard(180)
    }
    node(C.Tag.join_circle_join_button).revealForLargeText().performClick()
    composeTestRule.showKeyboard(0)
    composeTestRule.runOnIdle {
      state =
          JoinCareCircleUiState(phase = JoinPhase.Joined("Anne-Marie", wasAlreadyMember = false))
    }
    node(C.Tag.join_circle_continue).revealForLargeText()
    composeTestRule.assertReadable(C.Tag.join_circle_continue)
    node(C.Tag.join_circle_continue).performClick()
    composeTestRule.runOnIdle { assertEquals(2, clicks) }
  }
}
