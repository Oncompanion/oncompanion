// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.settings

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.reminder.FakeNotificationPreferencesRepository
import com.github.se.oncompanion.model.reminder.FakeReminderPermissionHistory
import com.github.se.oncompanion.model.reminder.NotificationCategory
import com.github.se.oncompanion.model.reminder.NotificationPreferences
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.reminder.ReminderAccess
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowAlarmManager

/** Tests of [NotificationSettingsScreen] and [NotificationSettingsContent]. */
@RunWith(RobolectricTestRunner::class)
class NotificationSettingsScreenTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val context: Application = ApplicationProvider.getApplicationContext()
  private val history = FakeReminderPermissionHistory()
  private val preferences = FakeNotificationPreferencesRepository()

  private val switches = mutableListOf<Pair<NotificationCategory, Boolean>>()
  private val summaryCards = mutableListOf<Boolean>()
  private var retries = 0
  private var allows = 0

  private fun showContent(state: NotificationSettingsUiState) {
    compose.activity.setContent {
      OncompanionTheme {
        NotificationSettingsContent(
            state,
            onBack = {},
            onSwitch = { category, enabled -> switches += category to enabled },
            onRetry = { retries++ },
            onAllow = { allows++ },
            onSummaryCard = { summaryCards += it },
        )
      }
    }
  }

  private fun switch(category: NotificationCategory) =
      compose.onNodeWithTag(C.Tag.notificationSettingsSwitch(category.name)).performScrollTo()

  private fun summaryCardSwitch() =
      compose.onNodeWithTag(C.Tag.notification_settings_summary_card).performScrollTo()

  private fun model(): NotificationSettingsViewModel {
    val auth = FakeAuthRepository { AuthUser(it) }
    runBlocking { auth.signInWithGoogle("patient") }
    return NotificationSettingsViewModel(preferences, auth)
  }

  private fun show(vm: NotificationSettingsViewModel) {
    compose.activity.setContent {
      OncompanionTheme { NotificationSettingsScreen(vm, onBack = {}, history = history) }
    }
  }

  @Test
  fun loading_thenAReadFailureOffersRetry() {
    showContent(NotificationSettingsUiState())
    compose.onNodeWithTag(C.Tag.settings_loading).assertIsDisplayed()
    showContent(NotificationSettingsUiState(readFailed = true))
    compose.onNodeWithTag(C.Tag.settings_retry).performClick()
    assertEquals(1, retries)
  }

  @Test
  fun eachSwitch_showsItsOwnChoice_andTurnsOnlyItself() {
    showContent(
        NotificationSettingsUiState(
            NotificationPreferences(events = false),
            access = ReminderAccess.READY,
        )
    )
    switch(NotificationCategory.APPOINTMENTS).assertIsOn()
    switch(NotificationCategory.EVENTS).assertIsOff()
    switch(NotificationCategory.MEDICATIONS).assertIsOn()
    // Addressed to the patient
    switch(NotificationCategory.EVENTS).assertTextContains("Before the events you registered for")
    for (category in NotificationCategory.entries) switch(category).performClick()
    assertEquals(
        listOf(
            NotificationCategory.APPOINTMENTS to false,
            NotificationCategory.EVENTS to true,
            NotificationCategory.MEDICATIONS to false,
        ),
        switches,
    )
    compose.onNodeWithTag(C.Tag.notification_settings_access).assertDoesNotExist()
  }

  @Test
  fun theSummaryCardSwitch_showsItsChoice_andTurnsOnlyItself() {
    val cases = listOf(true to false, false to true)
    for ((on, turnedTo) in cases) {
      summaryCards.clear()
      showContent(
          NotificationSettingsUiState(
              NotificationPreferences(summaryCard = on),
              access = ReminderAccess.READY,
          )
      )
      if (on) summaryCardSwitch().assertIsOn() else summaryCardSwitch().assertIsOff()
      summaryCardSwitch().assertTextContains("On your Overview, from 1 hour before an appointment")
      summaryCardSwitch().performClick()
      assertEquals(listOf(turnedTo), summaryCards)
    }
    assertEquals(emptyList<Pair<NotificationCategory, Boolean>>(), switches)
  }

  @Test
  @Config(sdk = [33])
  fun turningTheSummaryCardOn_isSaved_andNeverAsksForThePermission() {
    ShadowAlarmManager.setCanScheduleExactAlarms(true)
    shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
    runBlocking { preferences.setSummaryCard("patient", false) }
    show(model())

    summaryCardSwitch().performClick().assertIsOn()
    assertEquals(NotificationPreferences(), preferences.saved.value["patient"])
    assertNull(shadowOf(compose.activity).lastRequestedPermission)
  }

  @Test
  fun androidsAccess_isShownOnlyWhileAReminderIsOn() {
    val on = NotificationPreferences()
    val cases =
        listOf(
            NotificationSettingsUiState(on, access = ReminderAccess.OFFER) to
                ("Allow notifications" to "Enable"),
            NotificationSettingsUiState(on, access = ReminderAccess.APP_BLOCKED) to
                ("Notifications are blocked" to "Open Android settings"),
            NotificationSettingsUiState(on, access = ReminderAccess.CHANNEL_BLOCKED) to
                ("Care reminders are blocked" to "Open Android settings"),
            NotificationSettingsUiState(on, access = ReminderAccess.EXACT_BLOCKED) to
                ("Allow alarms and reminders" to "Open Android settings"),
            NotificationSettingsUiState(on, access = ReminderAccess.READY) to null,
            NotificationSettingsUiState(on) to null,
            NotificationSettingsUiState(
                NotificationPreferences(false, false, false),
                access = ReminderAccess.APP_BLOCKED,
            ) to null,
        )
    for ((state, banner) in cases) {
      showContent(state)
      val action = compose.onNodeWithTag(C.Tag.notification_settings_access_action)
      if (banner == null) action.assertDoesNotExist()
      else {
        val (message, label) = banner
        compose.onNodeWithText(message, substring = true).performScrollTo().assertIsDisplayed()
        action.performScrollTo().assertTextContains(label).performClick()
      }
    }
    assertEquals(4, allows)
  }

  @Test
  @Config(sdk = [33])
  fun turningOneOn_asksForThePermission_andARefusalSaysBlocked_andOpensAndroidSettings() {
    ShadowAlarmManager.setCanScheduleExactAlarms(true)
    shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
    runBlocking {
      for (category in NotificationCategory.entries) preferences.set("patient", category, false)
    }
    show(model())
    // Every kind is off: nothing to allow, and turning one off never asks
    compose.onNodeWithTag(C.Tag.notification_settings_access).assertDoesNotExist()
    assertNull(shadowOf(compose.activity).lastRequestedPermission)

    switch(NotificationCategory.MEDICATIONS).performClick()
    switch(NotificationCategory.MEDICATIONS).assertIsOn()
    assertEquals(
        NotificationPreferences(false, false, true),
        preferences.saved.value["patient"],
    )
    val request = shadowOf(compose.activity).lastRequestedPermission
    assertTrue(Manifest.permission.POST_NOTIFICATIONS in request.requestedPermissions)
    compose.runOnUiThread {
      compose.activity.onRequestPermissionsResult(
          request.requestCode,
          request.requestedPermissions,
          intArrayOf(PackageManager.PERMISSION_DENIED),
      )
    }
    compose.onNodeWithText("blocked", substring = true).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.notification_settings_access_action).performClick()
    assertEquals(
        Settings.ACTION_APP_NOTIFICATION_SETTINGS,
        shadowOf(context).nextStartedActivity.action,
    )
    // Refused once, turning another one on doesn't ask again
    switch(NotificationCategory.APPOINTMENTS).performClick()
    assertEquals(request, shadowOf(compose.activity).lastRequestedPermission)
  }

  @Test
  @Config(sdk = [33])
  fun turningOneOff_neverAsksForThePermission() {
    ShadowAlarmManager.setCanScheduleExactAlarms(true)
    shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
    show(model())
    // Every kind is on and Android could still be asked
    switch(NotificationCategory.EVENTS).performClick().assertIsOff()
    assertNull(shadowOf(compose.activity).lastRequestedPermission)
  }

  @Test
  @Config(sdk = [33])
  fun comingBackFromAndroidsSettings_showsWhatTheyAllowNow() {
    ShadowAlarmManager.setCanScheduleExactAlarms(true)
    shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
    history.markRequested()
    show(model())
    compose.onNodeWithText("blocked", substring = true).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.notification_settings_access_action).performClick()

    // Allowed in Android's settings, then back to the app
    shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
    compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    compose.onNodeWithTag(C.Tag.notification_settings_access).assertDoesNotExist()
  }

  @Test
  @Config(sdk = [33])
  fun theChoices_surviveRotation() {
    ShadowAlarmManager.setCanScheduleExactAlarms(true)
    shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    val vm = model()
    show(vm)
    switch(NotificationCategory.EVENTS).performClick()
    summaryCardSwitch().performClick()
    compose.activityRule.scenario.recreate()
    show(vm)
    switch(NotificationCategory.EVENTS).assertIsOff()
    switch(NotificationCategory.APPOINTMENTS).assertIsOn()
    summaryCardSwitch().assertIsOff()
    assertNull(shadowOf(compose.activity).lastRequestedPermission)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE, fontScale = 2f)
  fun landscape_keepsEverySwitchAndTheAccessActionReachable() {
    showContent(
        NotificationSettingsUiState(NotificationPreferences(), access = ReminderAccess.OFFER)
    )
    compose
        .onNodeWithTag(C.Tag.notification_settings_access_action)
        .performScrollTo()
        .assertIsFullyVisible()
    for (category in NotificationCategory.entries) switch(category).assertIsFullyVisible()
    summaryCardSwitch().assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.settings_back).assertIsFullyVisible()
  }
}
