// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.profile

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.testing.TestNavHostController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.user.FakeUserProfileRepository
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.model.user.UserProfile
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.SMALL_PHONE
import com.github.se.oncompanion.ui.assertIsAboveKeyboard
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertNoTextIsClipped
import com.github.se.oncompanion.ui.assertOutsideTapDismisses
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.common.SavePhase
import com.github.se.oncompanion.ui.navigation.NavigationActions
import com.github.se.oncompanion.ui.navigation.Screen
import com.github.se.oncompanion.ui.showKeyboard
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of [EditProfileScreen]. */
@RunWith(AndroidJUnit4::class)
class EditProfileScreenTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private var state by
      mutableStateOf(EditProfileUiState(EditProfileStatus.READY, "Alex", "Doe", "Lymphoma"))
  private var backs = 0
  private var retries = 0
  private var saves = 0

  private fun content(initial: EditProfileUiState = state) {
    state = initial
    compose.setContent {
      OncompanionTheme {
        EditProfileContent(
            state,
            onBack = { backs++ },
            onRetry = { retries++ },
            onFirstNameChange = { state = state.copy(firstName = it) },
            onFamilyNameChange = { state = state.copy(familyName = it) },
            onDateOfBirthChange = { state = state.copy(dateOfBirth = it) },
            onDateOfBirthTyped = { _, _ -> },
            onCancerTypeChange = { state = state.copy(cancerType = it) },
            onHospitalChange = { state = state.copy(hospital = it) },
            onSave = { saves++ },
        )
      }
    }
  }

  private fun node(tag: String) = compose.onNodeWithTag(tag)

  @Test
  fun outsideTapDismissesFocusAndKeepsDraft() {
    content()
    compose.assertOutsideTapDismisses(
        C.Tag.edit_profile_screen,
        C.Tag.edit_profile_first_name,
        C.Tag.edit_profile_family_name,
    )
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscapeOutsideTapDismissesFocusAndKeepsDraft() {
    content()
    compose.showKeyboard(180)
    compose.assertOutsideTapDismisses(
        C.Tag.edit_profile_screen,
        C.Tag.edit_profile_first_name,
        C.Tag.edit_profile_family_name,
    )
  }

  @Test
  fun readyPrefillsFieldsAndDispatchesAllEdits() {
    content()
    node(C.Tag.edit_profile_first_name).assertTextContains("Alex").performTextReplacement("Sam")
    node(C.Tag.edit_profile_family_name).assertTextContains("Doe").performTextReplacement("Moreau")
    node(C.Tag.cancer_type_field).assertTextContains("Lymphoma").performTextReplacement("Free text")
    node(C.Tag.edit_profile_save).performClick()
    compose.runOnIdle {
      assertEquals("Sam", state.firstName)
      assertEquals("Moreau", state.familyName)
      assertEquals("Free text", state.cancerType)
      assertEquals(1, saves)
    }
  }

  @Test
  fun emptyOptionalFieldsAreEditableAndBlankFirstNameShowsValidation() {
    content(EditProfileUiState(EditProfileStatus.READY, "Alex"))
    node(C.Tag.edit_profile_family_name).assertTextContains("")
    node(C.Tag.cancer_type_field).assertTextContains("")
    node(C.Tag.edit_profile_first_name).performTextReplacement("  ")
    compose.onNodeWithText("Please enter your first name").assertExists()
    node(C.Tag.edit_profile_save).assertIsNotEnabled()
  }

  @Test
  fun suggestionsCanBeSelectedAndOptionalFieldsCleared() {
    content()
    node(C.Tag.cancer_type_field).performTextReplacement("bre")
    compose.onAllNodesWithTag(C.Tag.cancer_type_suggestion)[0].performClick()
    compose.runOnIdle { assertEquals("BREAST", state.cancerType) }
    node(C.Tag.cancer_type_field).performTextClearance()
    node(C.Tag.edit_profile_family_name).performTextClearance()
    compose.runOnIdle {
      assertEquals("", state.cancerType)
      assertEquals("", state.familyName)
    }
  }

  @Test
  fun loadingAndUnavailableStatesDoNotShowForm() {
    content(EditProfileUiState())
    node(C.Tag.edit_profile_loading).assertIsDisplayed()
    node(C.Tag.edit_profile_first_name).assertDoesNotExist()
    compose.runOnIdle { state = EditProfileUiState(EditProfileStatus.SIGNED_OUT) }
    node(C.Tag.edit_profile_unavailable).assertIsDisplayed()
    compose.onNodeWithText("Sign in to view your profile.").assertIsDisplayed()
    compose.runOnIdle { state = EditProfileUiState(EditProfileStatus.MISSING_PROFILE) }
    compose.onNodeWithText("Your profile is not available yet.").assertIsDisplayed()
  }

  @Test
  fun loadErrorOffersRetry() {
    content(EditProfileUiState(EditProfileStatus.ERROR))
    node(C.Tag.edit_profile_load_error)
        .assertIsDisplayed()
        .assertTextEquals(compose.activity.getString(R.string.profile_error))
    // A load error isn't a connection problem: offline, Firestore serves its cache
    compose.onNode(hasText("connection", substring = true, ignoreCase = true)).assertDoesNotExist()
    node(C.Tag.edit_profile_retry).performClick()
    compose.runOnIdle { assertEquals(1, retries) }
  }

  @Test
  fun savingDisablesInputsSaveAndAllWaysBack() {
    content(state.copy(save = SavePhase.SAVING))
    node(C.Tag.edit_profile_first_name).assertIsNotEnabled()
    node(C.Tag.edit_profile_family_name).assertIsNotEnabled()
    node(C.Tag.cancer_type_field).assertIsNotEnabled()
    node(C.Tag.edit_profile_back).assertIsNotEnabled()
    node(C.Tag.edit_profile_save).assertIsNotEnabled()
    node(C.Tag.edit_profile_saving).assertIsDisplayed()
    node(C.Tag.edit_profile_cancel).assertIsNotEnabled()
    compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
    compose.runOnIdle { assertEquals(0, backs) }
  }

  @Test
  fun savedLocksInputsButKeepsTheWaysBack() {
    content(state.copy(save = SavePhase.SAVED))
    node(C.Tag.edit_profile_first_name).assertIsNotEnabled()
    node(C.Tag.edit_profile_save).assertIsNotEnabled()
    node(C.Tag.edit_profile_saving).assertDoesNotExist()
    node(C.Tag.edit_profile_back).assertIsEnabled()
    node(C.Tag.edit_profile_cancel).assertIsEnabled()
  }

  @Test
  fun saveErrorRetainsFormAndAllowsRetry() {
    content(state.copy(saveFailed = true))
    node(C.Tag.edit_profile_save_error).performScrollTo().assertIsDisplayed()
    node(C.Tag.edit_profile_save).assertIsEnabled().performClick()
    compose.runOnIdle { assertEquals(1, saves) }
  }

  @Test
  fun cancelToolbarAndSystemBackCallSameCallback() {
    content()
    node(C.Tag.edit_profile_back).performClick()
    node(C.Tag.edit_profile_cancel).performClick()
    compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
    compose.runOnIdle { assertEquals(3, backs) }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun keyboardOpenSaveAndCancelRemainReachable() {
    content()
    val keyboardHeight = 600
    compose.showKeyboard(keyboardHeight)
    for (tag in listOf(C.Tag.edit_profile_save, C.Tag.edit_profile_cancel)) {
      node(tag).performScrollTo().assertIsFullyVisible()
      node(tag).assertIsAboveKeyboard(keyboardHeight)
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscapeKeyboardOpenKeepsTheTypedFieldAndTheWayBackReachable() {
    content()
    val keyboardHeight = 500

    // Focus without a tap: a tap can open the text handle, a window of its own
    node(C.Tag.edit_profile_family_name).performScrollTo().requestFocus()
    compose.showKeyboard(keyboardHeight)

    node(C.Tag.edit_profile_family_name).performScrollTo().assertIsFullyVisible()
    node(C.Tag.edit_profile_family_name).assertIsAboveKeyboard(keyboardHeight)
    node(C.Tag.edit_profile_back).performScrollTo().assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscapeKeepsTheBackArrowWhenTheFormIsNotShown() {
    content(EditProfileUiState(EditProfileStatus.ERROR))

    node(C.Tag.edit_profile_back).assertIsDisplayed().performClick()
    assertEquals(1, backs)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE, fontScale = 2f)
  fun largeTextFormKeepsFieldsAndActionsReachable() {
    content()
    for (patient in listOf(true, false)) {
      compose.runOnIdle { state = state.copy(isPatient = patient, saveFailed = true) }
      val fields =
          listOf(
              C.Tag.edit_profile_first_name,
              C.Tag.edit_profile_family_name,
              C.Tag.edit_profile_date_of_birth,
              C.Tag.edit_profile_save_error,
              C.Tag.edit_profile_save,
              C.Tag.edit_profile_cancel,
              C.Tag.edit_profile_back,
          ) + if (patient) listOf(C.Tag.cancer_type_field, C.Tag.hospital_field) else emptyList()
      for (tag in fields) node(tag).performScrollTo().assertIsFullyVisible()
      compose.assertNoTextIsClipped()
      if (!patient) {
        node(C.Tag.cancer_type_field).assertDoesNotExist()
        node(C.Tag.hospital_field).assertDoesNotExist()
      }
      node(C.Tag.edit_profile_save).performScrollTo().performClick()
      node(C.Tag.edit_profile_cancel).performScrollTo().performClick()
    }
    assertEquals(2, saves)
    assertEquals(2, backs)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE, fontScale = 2f)
  fun largeTextLandscapeKeyboardKeepsActionsReachable() = checkLargeTextKeyboard(500)

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(fontScale = 2f)
  fun largeTextPortraitKeyboardKeepsActionsReachable() = checkLargeTextKeyboard(600)

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_PHONE, fontScale = 2f)
  fun smallPortraitLargeTextKeyboardKeepsFieldsAndActionsFullyVisible() {
    checkLargeTextKeyboard(640)
    compose.runOnIdle { state = state.copy(isPatient = false) }
    for (tag in
        listOf(
            C.Tag.edit_profile_family_name,
            C.Tag.edit_profile_save,
            C.Tag.edit_profile_cancel,
        )) {
      node(tag).performScrollTo().assertIsFullyVisible()
      node(tag).assertIsAboveKeyboard(640)
    }
    // Closing the keyboard restores the portrait layout and its pinned actions.
    compose.showKeyboard(0)
    node(C.Tag.edit_profile_save).assertIsFullyVisible()
    node(C.Tag.edit_profile_cancel).assertIsFullyVisible()
  }

  private fun checkLargeTextKeyboard(keyboardHeight: Int) {
    content()
    node(C.Tag.edit_profile_family_name).performScrollTo().requestFocus()
    compose.showKeyboard(keyboardHeight)
    for (tag in
        listOf(
            C.Tag.edit_profile_family_name,
            C.Tag.edit_profile_save,
            C.Tag.edit_profile_cancel,
        )) {
      node(tag).performScrollTo()
      node(tag).assertIsFullyVisible()
      node(tag).assertIsAboveKeyboard(keyboardHeight)
    }
    node(C.Tag.edit_profile_back).performScrollTo()
    node(C.Tag.edit_profile_back).assertIsFullyVisible()
    node(C.Tag.edit_profile_back).assertIsAboveKeyboard(keyboardHeight)
    compose.assertNoTextIsClipped()
  }

  private fun model(): Pair<EditProfileViewModel, FakeUserProfileRepository> {
    val auth = FakeAuthRepository { AuthUser("uid-1") }
    runBlocking { auth.signInWithGoogle("token") }
    val profiles =
        FakeUserProfileRepository().apply {
          seed(UserProfile("uid-1", Role.PATIENT, "Alex", "Doe", "Lymphoma"))
        }
    return EditProfileViewModel(auth, profiles) to profiles
  }

  @Test
  fun screenSaveUpdatesProfileAndCompletesOnce() {
    val (vm, profiles) = model()
    var completions = 0
    compose.setContent {
      EditProfileScreen(onBack = {}, onSaved = { completions++ }, viewModel = vm)
    }
    compose.waitUntil(5000) { vm.uiState.value.status == EditProfileStatus.READY }
    node(C.Tag.edit_profile_first_name).performTextReplacement("  Sam  ")
    node(C.Tag.edit_profile_family_name).performTextClearance()
    node(C.Tag.cancer_type_field).performTextClearance()
    node(C.Tag.edit_profile_save).performClick()
    compose.waitUntil(5000) { completions == 1 }
    compose.runOnIdle {
      assertEquals("Sam", profiles.profiles["uid-1"]!!.firstName)
      assertNull(profiles.profiles["uid-1"]!!.familyName)
      assertNull(profiles.profiles["uid-1"]!!.cancerType)
      assertNotEquals(SavePhase.SAVED, vm.uiState.value.save)
    }
    compose.waitForIdle()
    compose.runOnIdle { assertEquals(1, completions) }
  }

  @Test
  fun screenCancelDoesNotWriteDraft() {
    val (vm, profiles) = model()
    compose.setContent {
      EditProfileScreen(onBack = { backs++ }, onSaved = { fail("Must not save") }, viewModel = vm)
    }
    compose.waitUntil(5000) { vm.uiState.value.status == EditProfileStatus.READY }
    node(C.Tag.edit_profile_first_name).performTextReplacement("Unsaved")
    node(C.Tag.edit_profile_cancel).performClick()
    compose.runOnIdle {
      assertEquals(1, backs)
      assertEquals("Alex", profiles.profiles["uid-1"]!!.firstName)
    }
  }

  @Test
  fun screenSaveFailureCanRetryWithoutLosingDraft() {
    val (vm, profiles) = model()
    profiles.writeError = IllegalStateException("failure")
    var completions = 0
    compose.setContent {
      EditProfileScreen(onBack = {}, onSaved = { completions++ }, viewModel = vm)
    }
    compose.waitUntil(5000) { vm.uiState.value.status == EditProfileStatus.READY }
    node(C.Tag.edit_profile_first_name).performTextReplacement("Draft")
    node(C.Tag.edit_profile_save).performClick()
    compose.waitUntil(5000) { vm.uiState.value.saveFailed }
    node(C.Tag.edit_profile_save_error).performScrollTo().assertIsDisplayed()
    node(C.Tag.edit_profile_first_name).performScrollTo().assertTextContains("Draft")
    compose.runOnIdle {
      profiles.writeError = null
      assertEquals(0, completions)
    }
    node(C.Tag.edit_profile_save).performClick()
    compose.waitUntil(5000) { completions == 1 }
  }

  @Test
  fun profileEditSaveReturnsToUpdatedProfile_andCancelReopensWithStoredValues() {
    val auth = FakeAuthRepository { AuthUser("uid-1") }
    runBlocking { auth.signInWithGoogle("token") }
    val profiles =
        FakeUserProfileRepository().apply { seed(UserProfile("uid-1", Role.PATIENT, "Alex")) }
    lateinit var nav: TestNavHostController
    compose.setContent {
      val context = LocalContext.current
      nav = remember {
        TestNavHostController(context).apply { navigatorProvider.addNavigator(ComposeNavigator()) }
      }
      val actions = remember(nav) { NavigationActions(nav) }
      NavHost(navController = nav, startDestination = Screen.PROFILE) {
        composable(Screen.PROFILE) {
          ProfileScreen(
              onBack = actions::goBack,
              onEdit = { actions.navigateTo(Screen.EDIT_PROFILE) },
              onSignedOut = {},
              viewModel = viewModel { ProfileViewModel(auth, profiles) },
              onSettings = {},
          )
        }
        composable(Screen.EDIT_PROFILE) {
          EditProfileScreen(
              onBack = actions::goBack,
              onSaved = actions::goBack,
              viewModel = viewModel { EditProfileViewModel(auth, profiles) },
          )
        }
      }
    }
    node(C.Tag.profile_edit).performClick()
    node(C.Tag.edit_profile_first_name).performTextReplacement("Sam")
    node(C.Tag.edit_profile_save).performClick()
    node(C.Tag.profile_name).assertTextEquals("Sam")
    compose.runOnIdle { assertEquals(Screen.PROFILE, nav.currentDestination?.route) }
    node(C.Tag.profile_edit).performClick()
    node(C.Tag.edit_profile_first_name).performTextReplacement("Discard")
    node(C.Tag.edit_profile_cancel).performClick()
    node(C.Tag.profile_name).assertTextEquals("Sam")
    node(C.Tag.profile_edit).performClick()
    node(C.Tag.edit_profile_first_name).assertTextContains("Sam")
    node(C.Tag.edit_profile_back).performClick()
    compose.runOnIdle { assertEquals(Screen.PROFILE, nav.currentDestination?.route) }
  }

  /** The saved text is editable even though the search is visible and disabled. */
  @Test
  fun hospitalPrefillsCanBeEditedAndClearedWithSearchDisabled() {
    content(state.copy(hospital = "Saved hospital"))
    node(C.Tag.hospital_field)
        .performScrollTo()
        .assertTextContains("Saved hospital")
        .assertIsEnabled()
        .performTextReplacement("Any manual hospital")
    node(C.Tag.hospital_search)
        .performScrollTo()
        .assertIsDisplayed()
        .assertIsNotEnabled()
        .performTouchInput { click() }
    compose.runOnIdle { assertEquals("Any manual hospital", state.hospital) }
    node(C.Tag.hospital_results).assertDoesNotExist()
    node(C.Tag.hospital_loading).assertDoesNotExist()
    node(C.Tag.hospital_field).performScrollTo().performTextClearance()
    node(C.Tag.edit_profile_save).assertIsEnabled().performClick()
    compose.runOnIdle {
      assertEquals("", state.hospital)
      assertEquals(1, saves)
    }
  }

  /** Saving with the real Edit Profile ViewModel stores only optional manual hospital text. */
  @Test
  fun screenManualHospitalSaveAndClearWorkWithoutSearchInfrastructure() {
    val (model, profiles) = model()
    profiles.seed(profiles.profiles["uid-1"]!!.copy(hospital = "Saved"))
    var completed = 0
    compose.setContent {
      EditProfileScreen(
          onBack = {},
          onSaved = { completed++ },
          viewModel = model,
          hospitalSearchEnabled = false,
      )
    }
    node(C.Tag.hospital_field)
        .performScrollTo()
        .assertTextContains("Saved")
        .performTextReplacement("  My hospital  ")
    node(C.Tag.hospital_search).performScrollTo().assertIsNotEnabled().performTouchInput { click() }
    node(C.Tag.edit_profile_save).performClick()
    compose.runOnIdle {
      assertEquals("My hospital", profiles.profiles["uid-1"]!!.hospital)
      assertEquals(1, completed)
    }
    node(C.Tag.hospital_field).performScrollTo().performTextClearance()
    node(C.Tag.edit_profile_save).performClick()
    compose.runOnIdle {
      assertNull(profiles.profiles["uid-1"]!!.hospital)
      assertEquals(2, completed)
    }
  }

  /** Cancel leaves the persisted hospital untouched. */
  @Test
  fun cancellingHospitalDraftDoesNotSaveIt() {
    val (model, profiles) = model()
    compose.setContent { EditProfileScreen({}, { fail("Must not save") }, model) }
    node(C.Tag.hospital_field).performScrollTo().performTextInput("Unsaved hospital")
    node(C.Tag.edit_profile_cancel).performClick()
    compose.runOnIdle { assertNull(profiles.profiles["uid-1"]!!.hospital) }
  }

  /** Hospital follows the existing saving state and does not appear for caregivers. */
  @Test
  fun hospitalIsDisabledWhileSavingAndNotShownForCaregivers() {
    content(state.copy(save = SavePhase.SAVING))
    node(C.Tag.hospital_field).performScrollTo().assertIsNotEnabled()
    node(C.Tag.hospital_search).performScrollTo().assertIsNotEnabled()
    compose.runOnIdle { state = state.copy(save = SavePhase.EDITING, isPatient = false) }
    node(C.Tag.hospital_field).assertDoesNotExist()
    node(C.Tag.hospital_search).assertDoesNotExist()
  }

  @Test
  fun cancerTypeIsAskedToPatientsOnly() {
    content()
    node(C.Tag.cancer_type_field).performScrollTo().assertTextContains("Lymphoma")
    compose.runOnIdle { state = state.copy(isPatient = false) }
    node(C.Tag.cancer_type_field).assertDoesNotExist()
    node(C.Tag.edit_profile_save).assertIsEnabled()
  }

  /** Hospital manual entry and Save remain reachable with the keyboard open in portrait. */
  @Test
  fun hospitalKeyboardEntryRemainsReachable() {
    content()
    node(C.Tag.hospital_field).performScrollTo().requestFocus()
    compose.showKeyboard(600)
    node(C.Tag.hospital_field).performScrollTo().assertIsAboveKeyboard(600)
    node(C.Tag.edit_profile_save).performScrollTo().assertIsAboveKeyboard(600)
  }

  /** The patient can edit a hospital and return even in landscape with the keyboard open. */
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun hospitalLandscapeKeyboardEntryRemainsReachable() {
    content()
    node(C.Tag.hospital_field).performScrollTo().requestFocus()
    compose.showKeyboard(500)
    node(C.Tag.hospital_field).performScrollTo().assertIsFullyVisible()
    node(C.Tag.hospital_field).assertIsAboveKeyboard(500)
    node(C.Tag.edit_profile_back).performScrollTo().assertIsFullyVisible()
  }
}
