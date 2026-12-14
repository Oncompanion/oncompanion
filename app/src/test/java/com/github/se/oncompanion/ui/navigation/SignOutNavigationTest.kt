// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.navigation

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.testing.TestNavHostController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.domain.auth.SignOut
import com.github.se.oncompanion.domain.auth.SignOutProvider
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.reminder.FakeReminderCleanup
import com.github.se.oncompanion.model.session.FakeCleanupJournal
import com.github.se.oncompanion.model.session.FakeLocalSessionRepository
import com.github.se.oncompanion.model.user.FakeUserProfileRepository
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.model.user.UserProfile
import com.github.se.oncompanion.model.user.UserProfileRepositoryProvider
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.auth.FakeGoogleCredentialProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Uses the real app graph to verify Login replaces both active and saved authenticated history. */
@RunWith(AndroidJUnit4::class)
class SignOutNavigationTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val auth = FakeAuthRepository()
  private val profiles = FakeUserProfileRepository()
  private val credentials = FakeGoogleCredentialProvider()
  private lateinit var nav: TestNavHostController
  private lateinit var actions: NavigationActions

  // The app's repositories, put back after each test
  private val originalSignOut = SignOutProvider.signOut
  private val appAuthRepository = AuthRepositoryProvider.repository
  private val appProfileRepository = UserProfileRepositoryProvider.repository

  @After
  fun restoreProviders() {
    SignOutProvider.signOut = originalSignOut
    AuthRepositoryProvider.repository = appAuthRepository
    UserProfileRepositoryProvider.repository = appProfileRepository
  }

  private class CachedTabViewModel : ViewModel() {
    var cleared = false

    override fun onCleared() {
      cleared = true
    }
  }

  /** Starts at [start], signed in; [onboarded] users already have a profile. */
  private fun content(start: String = Route.OVERVIEW, onboarded: Boolean = true) {
    val user = runBlocking { auth.signInWithGoogle("one") }
    if (onboarded) {
      profiles.seed(UserProfile(user.uid, Role.PATIENT, "Alex", cancerType = "Private diagnosis"))
    }
    AuthRepositoryProvider.repository = auth
    UserProfileRepositoryProvider.repository = profiles
    SignOutProvider.signOut =
        SignOut(auth, FakeLocalSessionRepository(), reminders = FakeReminderCleanup()).apply {
          initialize(FakeCleanupJournal())
        }
    compose.setContent {
      val generation by SignOutProvider.signOut.generation.collectAsStateWithLifecycle()
      key(generation) {
        val context = LocalContext.current
        nav = remember {
          TestNavHostController(context).apply {
            navigatorProvider.addNavigator(ComposeNavigator())
          }
        }
        actions = remember(nav) { NavigationActions(nav) }
        AppNavHost(
            nav,
            if (generation > 0) Route.AUTH else start,
            credentialProvider = credentials,
        )
      }
    }
    compose.runOnIdle { actions = NavigationActions(nav) }
  }

  private fun signOut() {
    compose.onNodeWithTag(C.Tag.overview_shortcut_profile).performClick()
    compose.onNodeWithTag(C.Tag.profile_cancer_type).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.profile_sign_out).performClick()
    compose.onNodeWithTag(C.Tag.profile_sign_out_confirm).performClick()
    compose.onNodeWithTag(C.Tag.sign_in_screen).assertIsDisplayed()
  }

  @Test
  fun editProfileAndSignOutRemainAvailableThroughTheCombinedFlow() {
    content()
    compose.onNodeWithTag(C.Tag.overview_shortcut_profile).performClick()
    val edit = compose.onNodeWithTag(C.Tag.profile_edit).assertIsDisplayed()
    val signOut = compose.onNodeWithTag(C.Tag.profile_sign_out).assertIsDisplayed()
    assertTrue(
        edit.fetchSemanticsNode().boundsInRoot.bottom <=
            signOut.fetchSemanticsNode().boundsInRoot.top
    )
    edit.performClick()
    compose.onNodeWithTag(C.Tag.edit_profile_screen).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.edit_profile_family_name).performTextReplacement("Moreau")
    compose.onNodeWithTag(C.Tag.edit_profile_save).performClick()
    compose.onNodeWithText("Moreau").assertExists()
    compose.runOnIdle { assertEquals(Screen.PROFILE, actions.currentRoute()) }
    compose.onNodeWithTag(C.Tag.profile_edit).performClick()
    compose.onNodeWithTag(C.Tag.edit_profile_family_name).performTextReplacement("Discard")
    compose.onNodeWithTag(C.Tag.edit_profile_cancel).performClick()
    compose.onNodeWithText("Moreau").assertExists()
    compose.onNodeWithTag(C.Tag.profile_sign_out).performClick()
    compose.onNodeWithTag(C.Tag.profile_sign_out_dialog).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.profile_sign_out_cancel).performClick()
    compose.runOnIdle { assertEquals(0, auth.signOutCalls) }
    compose.onNodeWithTag(C.Tag.profile_sign_out).performClick()
    compose.onNodeWithTag(C.Tag.profile_sign_out_confirm).performClick()
    compose.onNodeWithTag(C.Tag.sign_in_screen).assertIsDisplayed()
    compose.runOnIdle {
      assertEquals(1, auth.signOutCalls)
      assertNull(nav.previousBackStackEntry)
    }
  }

  @Test
  fun confirmedSignOutOpensLoginAndBackCannotRevealCachedProfileOrOverview() {
    content()
    signOut()
    compose.onNodeWithTag(C.Tag.profile_screen).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.overview_screen).assertDoesNotExist()
    compose.onNodeWithText("Private diagnosis").assertDoesNotExist()
    compose.runOnIdle {
      assertNull(auth.currentUser)
      assertEquals(1, auth.signOutCalls)
      assertEquals(1, credentials.clearRequests.size)
      assertNull(nav.previousBackStackEntry)
      assertFalse(
          nav.backStack.any {
            it.destination.route == Screen.PROFILE || it.destination.route == Screen.OVERVIEW
          }
      )
      actions.goBack()
      assertEquals(Screen.SIGN_IN, actions.currentRoute())
      // NavHost has no previous destination to handle system Back, so Android may exit Login.
      compose.activity.onBackPressedDispatcher.onBackPressed()
      assertFalse(
          nav.backStack.any {
            it.destination.route == Screen.PROFILE || it.destination.route == Screen.OVERVIEW
          }
      )
    }
  }

  @Test
  fun switchingAccountDuringOnboardingSavesNothingAndBackCannotRevealTheOldAccount() {
    auth.onSignIn = { AuthUser(uid = "uid-$it", email = "first@example.com") }
    content(start = Route.ONBOARDING, onboarded = false)
    compose.onNodeWithTag(C.Tag.onboarding_role_patient).performClick()
    compose.onNodeWithTag(C.Tag.onboarding_continue_button).performScrollTo().performClick()
    compose.onNodeWithTag(C.Tag.onboarding_first_name_field).performTextReplacement("Alex")
    compose.onNodeWithText("first@example.com", substring = true).assertExists()

    compose.onNodeWithTag(C.Tag.onboarding_use_another_account).performScrollTo().performClick()

    compose.onNodeWithTag(C.Tag.sign_in_screen).assertIsDisplayed()
    compose.onNodeWithText("first@example.com", substring = true).assertDoesNotExist()
    compose.runOnIdle {
      assertNull(auth.currentUser)
      assertEquals(1, credentials.clearRequests.size)
      // Google sign-in made the Firebase account; onboarding must not add a profile to it
      assertTrue(profiles.profiles.isEmpty())
      assertNull(nav.previousBackStackEntry)
      compose.activity.onBackPressedDispatcher.onBackPressed()
      assertFalse(nav.backStack.any { it.destination.route?.startsWith("onboarding") == true })
    }
  }

  @Test
  fun aSignOutFailingDuringOnboarding_offersRetry_thenSignIn_neverLeavesTheUserStuck() {
    auth.onSignIn = { AuthUser(uid = "uid-$it", email = "first@example.com") }
    content(start = Route.ONBOARDING, onboarded = false)
    compose.runOnIdle { auth.signOutError = IllegalStateException("Immediate failure") }

    compose.onNodeWithTag(C.Tag.onboarding_use_another_account).performScrollTo().performClick()

    // Told it failed, with a way to try again, and the old account's onboarding is gone
    compose.onNodeWithTag(C.Tag.auth_cleanup_retry).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.onboarding_use_another_account).assertDoesNotExist()
    compose.onNodeWithText("first@example.com", substring = true).assertDoesNotExist()
    compose.runOnIdle { auth.signOutError = null }
    compose.onNodeWithTag(C.Tag.auth_cleanup_retry).performClick()
    compose.onNodeWithTag(C.Tag.sign_in_screen).assertIsDisplayed()
    compose.runOnIdle {
      assertNull(auth.currentUser)
      assertTrue(profiles.profiles.isEmpty())
    }
  }

  @Test
  fun theRoleStepsBackArrow_returnsToSignIn_savingNothing() {
    auth.onSignIn = { AuthUser(uid = "uid-$it", email = "first@example.com") }
    content(start = Route.ONBOARDING, onboarded = false)

    compose.onNodeWithTag(C.Tag.onboarding_back).performClick()

    compose.onNodeWithTag(C.Tag.sign_in_screen).assertIsDisplayed()
    compose.runOnIdle {
      assertNull(auth.currentUser)
      assertEquals(1, credentials.clearRequests.size)
      assertTrue(profiles.profiles.isEmpty())
      assertNull(nav.previousBackStackEntry)
    }
  }

  @Test
  fun systemBackOnTheRoleStep_whenSigningOutFails_offersRetry_thenSignIn() {
    auth.onSignIn = { AuthUser(uid = "uid-$it", email = "first@example.com") }
    content(start = Route.ONBOARDING, onboarded = false)
    compose.runOnIdle { auth.signOutError = IllegalStateException("Immediate failure") }

    compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }

    // The user isn't stuck: told it failed, with a way to try again
    compose.onNodeWithTag(C.Tag.auth_cleanup_retry).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.onboarding_role_screen).assertDoesNotExist()
    compose.runOnIdle { auth.signOutError = null }
    compose.onNodeWithTag(C.Tag.auth_cleanup_retry).performClick()
    compose.onNodeWithTag(C.Tag.sign_in_screen).assertIsDisplayed()
    compose.runOnIdle { assertNull(auth.currentUser) }
  }

  @Test
  fun firebaseSignOutFailureBlocksAllPersonalScreensUntilCleanupRetry() {
    content()
    compose.onNodeWithTag(C.Tag.overview_shortcut_profile).performClick()
    compose.runOnIdle { auth.signOutError = IllegalStateException("Immediate failure") }
    compose.onNodeWithTag(C.Tag.profile_sign_out).performClick()
    compose.onNodeWithTag(C.Tag.profile_sign_out_confirm).performClick()
    compose.onNodeWithTag(C.Tag.auth_cleanup_retry).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.sign_in_screen).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.profile_cancer_type).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.overview_screen).assertDoesNotExist()
    compose.runOnIdle { auth.signOutError = null }
    compose.onNodeWithTag(C.Tag.auth_cleanup_retry).performClick()
    compose.onNodeWithTag(C.Tag.sign_in_screen).assertIsDisplayed()
  }

  /** A ViewModel kept by the back stack entry of [screen], as the tab's own would be. */
  private fun cachedIn(screen: String): CachedTabViewModel =
      ViewModelProvider(
          nav.getBackStackEntry(screen),
          object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = CachedTabViewModel() as T
          },
      )[CachedTabViewModel::class.java]

  @Test
  fun signOutDestroysSavedTabViewModelsAndAnotherSessionCannotRestoreThem() {
    content()
    lateinit var cached: CachedTabViewModel
    lateinit var cachedPrescriptions: CachedTabViewModel
    compose.runOnIdle { actions.navigateToTab(Route.PLANNING) }
    compose.runOnIdle {
      cached = cachedIn(Screen.PLANNING)
      actions.navigateToTab(Route.PRESCRIPTIONS)
    }
    compose.runOnIdle {
      cachedPrescriptions = cachedIn(Screen.PRESCRIPTIONS)
      actions.navigateToTab(Route.EVENTS)
    }
    compose.runOnIdle { actions.navigateToTab(Route.OVERVIEW) }
    compose.runOnIdle { assertFalse(cached.cleared || cachedPrescriptions.cleared) }
    signOut()
    compose.runOnIdle {
      assertTrue("Saved Planning ViewModel still retains the old session", cached.cleared)
      assertTrue(
          "Saved Prescriptions ViewModel still retains the old session",
          cachedPrescriptions.cleared,
      )
      runBlocking { auth.signInWithGoogle("two") }
      actions.navigateAndClearBackStack(Route.OVERVIEW)
      actions.navigateToTab(Route.PLANNING)
    }
    compose.runOnIdle {
      val fresh = cachedIn(Screen.PLANNING)
      assertNotSame(cached, fresh)
      assertFalse(fresh.cleared)
    }
    compose.runOnIdle { actions.navigateTo(Screen.PROFILE) }
    compose.onNodeWithTag(C.Tag.profile_missing).assertIsDisplayed()
    compose.onNodeWithText("Private diagnosis").assertDoesNotExist()
  }
}
