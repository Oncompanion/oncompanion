// Co-authored-by: Claude Code <noreply@anthropic.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.ui.navigation

import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.testing.TestNavHostController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryProvider
import com.github.se.oncompanion.model.carecircle.FakeCareCircleRepository
import com.github.se.oncompanion.model.medication.scan.ScanNoticeSettingsProvider
import com.github.se.oncompanion.model.reminder.FakeNotificationPreferencesRepository
import com.github.se.oncompanion.model.reminder.NotificationCategory
import com.github.se.oncompanion.model.reminder.NotificationPreferences
import com.github.se.oncompanion.model.reminder.NotificationPreferencesRepositoryProvider
import com.github.se.oncompanion.model.settings.DateFormatPreference
import com.github.se.oncompanion.model.settings.FakeSettingsRepository
import com.github.se.oncompanion.model.settings.SettingsRepositoryProvider
import com.github.se.oncompanion.model.settings.TimeFormatPreference
import com.github.se.oncompanion.model.user.*
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.auth.FakeGoogleCredentialProvider
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Verifies that Settings is reached from Profile and preserves its back stack. */
@RunWith(AndroidJUnit4::class)
class SettingsNavigationTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val originalSettings = SettingsRepositoryProvider.repository
  private val originalAuth = AuthRepositoryProvider.repository
  private val originalProfiles = UserProfileRepositoryProvider.repository
  private val originalPreferences = NotificationPreferencesRepositoryProvider.repository
  private val originalCareCircle = CareCircleRepositoryProvider.repository

  @After
  fun restoreProviders() {
    SettingsRepositoryProvider.repository = originalSettings
    AuthRepositoryProvider.repository = originalAuth
    UserProfileRepositoryProvider.repository = originalProfiles
    NotificationPreferencesRepositoryProvider.repository = originalPreferences
    CareCircleRepositoryProvider.repository = originalCareCircle
  }

  @Test
  fun aboutRereadsTheNoticeWithoutAccepting_andBackReturnsThroughSettings() {
    SettingsRepositoryProvider.repository = FakeSettingsRepository()
    val auth = FakeAuthRepository()
    val user = runBlocking { auth.signInWithGoogle("notice-settings") }
    AuthRepositoryProvider.repository = auth
    UserProfileRepositoryProvider.repository =
        FakeUserProfileRepository().apply { seed(UserProfile(user.uid, Role.PATIENT, "Alex")) }
    val context = compose.activity.applicationContext
    ScanNoticeSettingsProvider.install(context)
    val preferences =
        context.getSharedPreferences("scan_notice", android.content.Context.MODE_PRIVATE)
    val hadValue = preferences.contains(user.uid)
    val oldValue = preferences.getBoolean(user.uid, false)
    lateinit var nav: TestNavHostController
    compose.setContent {
      val currentContext = LocalContext.current
      nav = remember {
        TestNavHostController(currentContext).apply {
          navigatorProvider.addNavigator(ComposeNavigator())
        }
      }
      OncompanionTheme {
        AppNavHost(
            navController = nav,
            startRoute = Route.SETTINGS,
            credentialProvider = FakeGoogleCredentialProvider(),
        )
      }
    }
    try {
      for (accepted in listOf(false, true)) {
        check(preferences.edit().putBoolean(user.uid, accepted).commit())
        compose.onNodeWithTag(C.Tag.settings_about).performScrollTo().performClick()
        compose.onNodeWithTag(C.Tag.settings_about_screen).assertIsDisplayed()
        compose.onNodeWithTag(C.Tag.settings_scan_notice).performClick()
        compose
            .onNodeWithTag(C.Tag.prescription_scan_notice_body)
            .assertTextEquals(context.getString(R.string.prescription_scan_notice_body))
        compose.onNodeWithTag(C.Tag.prescription_scan_notice_accept).assertDoesNotExist()
        compose.onNodeWithTag(C.Tag.prescription_scan_screen).assertDoesNotExist()
        compose.runOnIdle { assertEquals(Screen.SCAN_NOTICE, nav.currentDestination?.route) }
        org.junit.Assert.assertEquals(
            accepted,
            ScanNoticeSettingsProvider.forAccount(user.uid).accepted,
        )
        org.junit.Assert.assertNull(shadowOf(compose.activity).lastRequestedPermission)
        if (accepted) compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        else
            compose
                .onNodeWithTag(C.Tag.prescription_scan_notice_back)
                .performScrollTo()
                .performClick()
        compose.onNodeWithTag(C.Tag.settings_about_screen).assertIsDisplayed()
        compose.runOnIdle { assertEquals(Screen.ABOUT, nav.currentDestination?.route) }
        compose.onNodeWithTag(C.Tag.settings_back).performClick()
        compose.onNodeWithTag(C.Tag.settings_screen).assertIsDisplayed()
        compose.runOnIdle { assertEquals(Screen.SETTINGS, nav.currentDestination?.route) }
      }
    } finally {
      val edit = preferences.edit()
      if (hadValue) edit.putBoolean(user.uid, oldValue) else edit.remove(user.uid)
      check(edit.commit())
    }
  }

  @Test
  fun aPatientsSettings_openNotifications_andTheirSwitchesSaveForTheAccount() {
    SettingsRepositoryProvider.repository = FakeSettingsRepository()
    val preferences = FakeNotificationPreferencesRepository()
    NotificationPreferencesRepositoryProvider.repository = preferences
    val auth = FakeAuthRepository()
    val user = runBlocking { auth.signInWithGoogle("settings") }
    AuthRepositoryProvider.repository = auth
    UserProfileRepositoryProvider.repository =
        FakeUserProfileRepository().apply { seed(UserProfile(user.uid, Role.PATIENT, "Alex")) }
    lateinit var nav: TestNavHostController
    compose.setContent {
      val context = LocalContext.current
      nav = remember {
        TestNavHostController(context).apply { navigatorProvider.addNavigator(ComposeNavigator()) }
      }
      OncompanionTheme {
        AppNavHost(
            navController = nav,
            startRoute = Route.SETTINGS,
            credentialProvider = FakeGoogleCredentialProvider(),
        )
      }
    }
    compose.onNodeWithTag(C.Tag.settings_notifications).performScrollTo().performClick()
    compose.onNodeWithTag(C.Tag.notification_settings_screen).assertIsDisplayed()
    compose.runOnIdle { assertEquals(Screen.NOTIFICATION_SETTINGS, nav.currentDestination?.route) }
    compose
        .onNodeWithTag(C.Tag.notificationSettingsSwitch(NotificationCategory.EVENTS.name))
        .performScrollTo()
        .performClick()
    compose.runOnIdle {
      assertEquals(NotificationPreferences(events = false), preferences.saved.value[user.uid])
    }
    compose.onNodeWithTag(C.Tag.settings_back).performClick()
    compose.onNodeWithTag(C.Tag.settings_screen).assertIsDisplayed()
  }

  @Test
  fun profileSettings_backReturnsToProfile() {
    SettingsRepositoryProvider.repository = FakeSettingsRepository()
    val auth = FakeAuthRepository()
    val user = runBlocking { auth.signInWithGoogle("settings") }
    AuthRepositoryProvider.repository = auth
    UserProfileRepositoryProvider.repository =
        FakeUserProfileRepository().apply { seed(UserProfile(user.uid, Role.PATIENT, "Alex")) }
    lateinit var nav: TestNavHostController
    compose.setContent {
      val context = LocalContext.current
      nav = remember {
        TestNavHostController(context).apply { navigatorProvider.addNavigator(ComposeNavigator()) }
      }
      OncompanionTheme {
        AppNavHost(
            navController = nav,
            startRoute = Route.PROFILE,
            credentialProvider = FakeGoogleCredentialProvider(),
        )
      }
    }
    compose.onNodeWithTag(C.Tag.profile_settings).performScrollTo().performClick()
    compose.onNodeWithTag(C.Tag.settings_screen).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.settings_language).performScrollTo().performClick()
    compose.onNodeWithTag(C.Tag.language_screen).assertIsDisplayed()
    compose.runOnIdle { assertEquals(Screen.LANGUAGE, nav.currentDestination?.route) }
    compose.onNodeWithTag(C.Tag.settings_back).performClick()
    compose.onNodeWithTag(C.Tag.settings_screen).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.settings_appearance).performClick()
    compose.onNodeWithTag(C.Tag.appearance_screen).assertIsDisplayed()
    compose.runOnIdle { assertEquals(Screen.APPEARANCE, nav.currentDestination?.route) }
    compose.onNodeWithTag(C.Tag.settings_back).performClick()
    compose.onNodeWithTag(C.Tag.settings_screen).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.settings_appearance).performClick()
    compose.onNodeWithTag(C.Tag.appearance_screen).assertIsDisplayed()
    compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
    compose.onNodeWithTag(C.Tag.settings_screen).assertIsDisplayed()
    compose.runOnIdle { assertEquals(Screen.SETTINGS, nav.currentDestination?.route) }
    compose.onNodeWithTag(C.Tag.settings_back).performClick()
    compose.onNodeWithTag(C.Tag.profile_screen).assertIsDisplayed()
    compose.runOnIdle { assertEquals(Screen.PROFILE, nav.currentDestination?.route) }
    compose.onNodeWithTag(C.Tag.profile_settings).performScrollTo().performClick()
    compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
    compose.onNodeWithTag(C.Tag.profile_screen).assertIsDisplayed()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE, fontScale = 2f)
  fun dateAndTimeNavigation_updatesPreviewAndReopensWithSavedChoices() {
    val repo = FakeSettingsRepository()
    SettingsRepositoryProvider.repository = repo
    val auth = FakeAuthRepository()
    val user = runBlocking { auth.signInWithGoogle("settings") }
    AuthRepositoryProvider.repository = auth
    UserProfileRepositoryProvider.repository =
        FakeUserProfileRepository().apply { seed(UserProfile(user.uid, Role.PATIENT, "Alex")) }
    compose.setContent {
      val context = LocalContext.current
      val nav = remember {
        TestNavHostController(context).apply { navigatorProvider.addNavigator(ComposeNavigator()) }
      }
      OncompanionTheme {
        AppNavHost(
            navController = nav,
            startRoute = Route.SETTINGS,
            credentialProvider = FakeGoogleCredentialProvider(),
        )
      }
    }

    compose
        .onNodeWithTag(C.Tag.settings_date_time)
        .performScrollTo()
        .apply { assertIsFullyVisible() }
        .performClick()
    compose
        .onNodeWithTag(C.Tag.settings_time_format)
        .performScrollTo()
        .apply { assertIsFullyVisible() }
        .performClick()
    compose
        .onNodeWithTag(C.Tag.settingsTimeChoice("TWENTY_FOUR_HOUR"))
        .performScrollTo()
        .assertIsFullyVisible()
    compose
        .onNodeWithTag(C.Tag.settingsTimeChoice("FOLLOW_DEVICE"))
        .performScrollTo()
        .assertIsSelected()
    compose
        .onNodeWithTag(C.Tag.settingsTimeChoice("TWELVE_HOUR"))
        .performScrollTo()
        .apply { assertIsFullyVisible() }
        .performClick()
    compose.onNodeWithTag(C.Tag.settingsTimeChoice("TWELVE_HOUR")).assertIsSelected()
    compose.onNodeWithTag(C.Tag.settings_back).performClick()
    compose
        .onNodeWithTag(C.Tag.settings_date_format)
        .performScrollTo()
        .apply { assertIsFullyVisible() }
        .performClick()
    compose
        .onNodeWithTag(C.Tag.settingsDateChoice("YEAR_MONTH_DAY"))
        .performScrollTo()
        .apply { assertIsFullyVisible() }
        .performClick()
    compose.onNodeWithTag(C.Tag.settingsDateChoice("YEAR_MONTH_DAY")).assertIsSelected()
    compose.onNodeWithTag(C.Tag.settings_back).performClick()
    compose
        .onNodeWithTag(C.Tag.settings_format_preview)
        .performScrollTo()
        .assertTextContains("2026-11-18", substring = true)
    compose.runOnIdle {
      assertEquals(DateFormatPreference.YEAR_MONTH_DAY, repo.settings.value.dateFormat)
      assertEquals(TimeFormatPreference.TWELVE_HOUR, repo.settings.value.timeFormat)
    }
    compose.onNodeWithTag(C.Tag.settings_back).performClick()
    compose
        .onNodeWithTag(C.Tag.settings_date_time)
        .performScrollTo()
        .apply { assertIsFullyVisible() }
        .performClick()
    compose
        .onNodeWithTag(C.Tag.settings_date_format)
        .performScrollTo()
        .apply { assertIsFullyVisible() }
        .performClick()
    compose.onNodeWithTag(C.Tag.settingsDateChoice("YEAR_MONTH_DAY")).assertIsSelected()
  }

  @Test
  fun aPatientTakesTheTourFromSettings_andFinishingReturnsToSettings() {
    val nav = openSettingsFromProfile(Role.PATIENT)
    compose.onNodeWithTag(C.Tag.settings_tour).performScrollTo().performClick()
    assertTourStep(1, 10)
    repeat(9) { compose.onNodeWithTag(C.Tag.tour_next).performClick() }
    assertTourStep(10, 10)
    compose.onNodeWithTag(C.Tag.tour_next).performClick()
    compose.onNodeWithTag(C.Tag.settings_screen).assertIsDisplayed()
    compose.runOnIdle { assertEquals(Screen.SETTINGS, nav.currentDestination?.route) }
    compose.onNodeWithTag(C.Tag.settings_back).performClick()
    compose.onNodeWithTag(C.Tag.profile_screen).assertIsDisplayed()
  }

  @Test
  fun aCaregiverTakesTheirTourFromSettings_andSkipOrBackReturnsToSettings() {
    val nav = openSettingsFromProfile(Role.CAREGIVER)
    compose.onNodeWithTag(C.Tag.settings_tour).performScrollTo().performClick()
    assertTourStep(1, 8)
    compose.onNodeWithTag(C.Tag.tour_skip).performClick()
    compose.onNodeWithTag(C.Tag.settings_screen).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.settings_tour).performScrollTo().performClick()
    assertTourStep(1, 8)
    compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
    compose.onNodeWithTag(C.Tag.settings_screen).assertIsDisplayed()
    compose.runOnIdle { assertEquals(Screen.SETTINGS, nav.currentDestination?.route) }
    compose.onNodeWithTag(C.Tag.settings_back).performClick()
    compose.onNodeWithTag(C.Tag.profile_screen).assertIsDisplayed()
  }

  @Test
  fun aPatientOpensTheirCareCircleFromSettings_andBackReturnsToSettings() {
    CareCircleRepositoryProvider.repository = FakeCareCircleRepository()
    val nav = openSettingsFromProfile(Role.PATIENT)
    compose.onNodeWithTag(C.Tag.settings_care_circle).performScrollTo().performClick()
    compose.onNodeWithTag(C.Tag.care_circle_screen).assertIsDisplayed()
    compose.runOnIdle { assertEquals(Screen.CARE_CIRCLE, nav.currentDestination?.route) }
    compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
    compose.onNodeWithTag(C.Tag.settings_screen).assertIsDisplayed()
    compose.runOnIdle { assertEquals(Screen.SETTINGS, nav.currentDestination?.route) }
    compose.onNodeWithTag(C.Tag.settings_back).performClick()
    compose.onNodeWithTag(C.Tag.profile_screen).assertIsDisplayed()
  }

  @Test
  fun aPatientOpensHelpAndContacts_andBackReturnsToSettings() = openHelpAndContacts(Role.PATIENT)

  // Relatives have their own support in the list
  @Test
  fun aCaregiverOpensHelpAndContacts_andBackReturnsToSettings() =
      openHelpAndContacts(Role.CAREGIVER)

  private fun openHelpAndContacts(role: Role) {
    val nav = openSettingsFromProfile(role)
    compose.onNodeWithTag(C.Tag.settings_help_contacts).performScrollTo().performClick()
    compose.onNodeWithTag(C.Tag.help_contacts_screen).assertIsDisplayed()
    compose.runOnIdle { assertEquals(Screen.HELP_CONTACTS, nav.currentDestination?.route) }
    compose.onNodeWithTag(C.Tag.settings_back).performClick()
    compose.onNodeWithTag(C.Tag.settings_screen).assertIsDisplayed()
    compose.runOnIdle { assertEquals(Screen.SETTINGS, nav.currentDestination?.route) }
  }

  @Test
  fun aCaregiversSettings_haveNoCareCircleRow() {
    openSettingsFromProfile(Role.CAREGIVER)
    compose.onNodeWithTag(C.Tag.settings_tour).performScrollTo().assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.settings_care_circle).assertDoesNotExist()
  }

  @Test
  fun settingsOpenedWithoutARole_offersNoTourAndNoCareCircle() {
    signIn(Role.PATIENT)
    setHost(Route.SETTINGS)
    compose.onNodeWithTag(C.Tag.settings_screen).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.settings_tour).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.settings_care_circle).assertDoesNotExist()
  }

  /** Signs in someone with [role] and opens Settings from their Profile. */
  private fun openSettingsFromProfile(role: Role): TestNavHostController {
    signIn(role)
    val nav = setHost(Route.PROFILE)
    compose.onNodeWithTag(C.Tag.profile_settings).performScrollTo().performClick()
    compose.onNodeWithTag(C.Tag.settings_screen).assertIsDisplayed()
    return nav
  }

  private fun signIn(role: Role) {
    SettingsRepositoryProvider.repository = FakeSettingsRepository()
    val auth = FakeAuthRepository()
    val user = runBlocking { auth.signInWithGoogle("settings") }
    AuthRepositoryProvider.repository = auth
    UserProfileRepositoryProvider.repository =
        FakeUserProfileRepository().apply { seed(UserProfile(user.uid, role, "Alex")) }
  }

  private fun setHost(startRoute: String): TestNavHostController {
    lateinit var nav: TestNavHostController
    compose.setContent {
      val context = LocalContext.current
      nav = remember {
        TestNavHostController(context).apply { navigatorProvider.addNavigator(ComposeNavigator()) }
      }
      OncompanionTheme {
        AppNavHost(
            navController = nav,
            startRoute = startRoute,
            credentialProvider = FakeGoogleCredentialProvider(),
        )
      }
    }
    return nav
  }

  private fun assertTourStep(step: Int, count: Int) =
      compose
          .onNodeWithTag(C.Tag.tour_progress)
          .assertTextEquals(compose.activity.getString(R.string.tour_progress, step, count))
}
