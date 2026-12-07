// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.settings

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CareCircleMember
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.FakeCareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.FakeCareCircleRepository
import com.github.se.oncompanion.model.carecircle.JoinedCareCircle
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

/** Tests of [CaregiverNotificationSettingsScreen] and [CaregiverNotificationSettingsContent]. */
@RunWith(RobolectricTestRunner::class)
class CaregiverNotificationSettingsScreenTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private val context: Application = ApplicationProvider.getApplicationContext()
  private val history = FakeReminderPermissionHistory()
  private val preferences = FakeNotificationPreferencesRepository()

  private val switches = mutableListOf<Triple<String, NotificationCategory, Boolean>>()
  private var retries = 0
  private var allows = 0

  private val anne =
      FollowedReminders(
          "p-anne",
          "Anne",
          CarePermission.entries.toSet(),
          NotificationPreferences(events = false),
      )
  private val marc =
      FollowedReminders(
          "p-marc",
          "Marc",
          setOf(CarePermission.PLANNING, CarePermission.EVENTS),
          NotificationPreferences(),
      )

  private fun showContent(state: CaregiverNotificationSettingsUiState) {
    compose.activity.setContent {
      OncompanionTheme {
        CaregiverNotificationSettingsContent(
            state,
            onBack = {},
            onSwitch = { patient, category, enabled ->
              switches += Triple(patient, category, enabled)
            },
            onRetry = { retries++ },
            onAllow = { allows++ },
        )
      }
    }
  }

  private fun switch(patient: String, category: NotificationCategory) =
      compose
          .onNodeWithTag(C.Tag.notificationSettingsSwitch("${patient}_${category.name}"))
          .performScrollTo()

  @Test
  fun loading_aReadFailureOffersRetry_andFollowingNobodySaysSo() {
    showContent(CaregiverNotificationSettingsUiState())
    compose.onNodeWithTag(C.Tag.settings_loading).assertIsDisplayed()
    showContent(CaregiverNotificationSettingsUiState(readFailed = true))
    compose.onNodeWithTag(C.Tag.settings_retry).performClick()
    assertEquals(1, retries)
    showContent(CaregiverNotificationSettingsUiState(emptyList()))
    compose.onNodeWithText("You don't follow anyone", substring = true).assertIsDisplayed()
  }

  @Test
  fun eachPatient_hasTheirOwnSwitches_andOneTheyDontShareIsDisabled() {
    showContent(
        CaregiverNotificationSettingsUiState(listOf(anne, marc), access = ReminderAccess.READY)
    )
    compose.onNodeWithText("Anne").assertIsDisplayed()
    compose.onNodeWithText("Marc").performScrollTo().assertIsDisplayed()
    switch("p-anne", NotificationCategory.APPOINTMENTS).assertIsOn()
    switch("p-anne", NotificationCategory.EVENTS).assertIsOff()
    switch("p-marc", NotificationCategory.APPOINTMENTS).assertIsOn().assertIsEnabled()
    switch("p-marc", NotificationCategory.MEDICATIONS)
        .assertIsOff()
        .assertIsNotEnabled()
        .assertTextContains("Marc doesn't share Prescriptions with you")
    // About the patient's reminders, not the caregiver's own
    val hints =
        mapOf(
            NotificationCategory.APPOINTMENTS to "Before their appointments that have a reminder",
            NotificationCategory.EVENTS to "Before the events they registered for",
            NotificationCategory.MEDICATIONS to "At the times chosen for their medications",
        )
    for ((category, hint) in hints) switch("p-anne", category).assertTextContains(hint)

    switch("p-anne", NotificationCategory.EVENTS).performClick()
    switch("p-marc", NotificationCategory.APPOINTMENTS).performClick()
    switch("p-marc", NotificationCategory.MEDICATIONS).performClick()
    assertEquals(
        listOf(
            Triple("p-anne", NotificationCategory.EVENTS, true),
            Triple("p-marc", NotificationCategory.APPOINTMENTS, false),
        ),
        switches,
    )
  }

  @Test
  fun aLongList_scrollsToTheLastPatient_andItsSwitchChangesOnlyThatPatient() {
    val five = (1..5).map { anne.copy(patientUid = "p-$it", firstName = "Person $it") }
    showContent(CaregiverNotificationSettingsUiState(five, access = ReminderAccess.READY))
    switch("p-5", NotificationCategory.MEDICATIONS).performClick()
    assertEquals(listOf(Triple("p-5", NotificationCategory.MEDICATIONS, false)), switches)
  }

  @Test
  fun androidsAccess_isShownOnlyWhileAReminderReachesTheCaregiver() {
    val offOrUnshared =
        marc.copy(preferences = NotificationPreferences(appointments = false, events = false))
    val cases =
        listOf(
            CaregiverNotificationSettingsUiState(listOf(anne), access = ReminderAccess.OFFER) to
                "Enable",
            CaregiverNotificationSettingsUiState(listOf(anne), access = ReminderAccess.READY) to
                null,
            CaregiverNotificationSettingsUiState(
                listOf(offOrUnshared),
                access = ReminderAccess.APP_BLOCKED,
            ) to null,
        )
    for ((state, action) in cases) {
      showContent(state)
      val banner = compose.onNodeWithTag(C.Tag.notification_settings_access_action)
      if (action == null) banner.assertDoesNotExist()
      else banner.performScrollTo().assertTextContains(action).performClick()
    }
    assertEquals(1, allows)
  }

  private fun model(): CaregiverNotificationSettingsViewModel {
    val auth = FakeAuthRepository { AuthUser(it) }
    runBlocking { auth.signInWithGoogle("carol") }
    val circles = FakeCareCircleRepository()
    circles.setMembers(
        "p-anne",
        listOf(CareCircleMember("carol", "Carol", permissions = CarePermission.entries.toSet())),
    )
    val invites = FakeCareCircleInviteRepository()
    invites.setJoinedCircles("carol", listOf(JoinedCareCircle("p-anne", "Anne")))
    return CaregiverNotificationSettingsViewModel(preferences, auth, invites, circles)
  }

  private fun show(vm: CaregiverNotificationSettingsViewModel) {
    compose.activity.setContent {
      OncompanionTheme { CaregiverNotificationSettingsScreen(vm, onBack = {}, history = history) }
    }
  }

  @Test
  @Config(sdk = [33])
  fun turningOneOn_savesItForThatPatient_andAsksForThePermission_andSurvivesRotation() {
    ShadowAlarmManager.setCanScheduleExactAlarms(true)
    shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
    preferences.join("carol", "p-anne")
    runBlocking {
      preferences.setFollowed("carol", "p-anne", NotificationCategory.MEDICATIONS, false)
    }
    val vm = model()
    show(vm)
    switch("p-anne", NotificationCategory.MEDICATIONS).performClick().assertIsOn()
    assertEquals(NotificationPreferences(), preferences.followed.value["carol"]?.get("p-anne"))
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

    switch("p-anne", NotificationCategory.EVENTS).performClick()
    compose.activityRule.scenario.recreate()
    show(vm)
    switch("p-anne", NotificationCategory.EVENTS).assertIsOff()
    switch("p-anne", NotificationCategory.MEDICATIONS).assertIsOn()
    assertNull(shadowOf(compose.activity).lastRequestedPermission)
  }

  @Test
  @Config(sdk = [33])
  fun aPermissionGrantedMeanwhile_onlyRefreshes() {
    ShadowAlarmManager.setCanScheduleExactAlarms(true)
    shadowOf(context).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
    history.markRequested()
    show(model())
    compose.onNodeWithTag(C.Tag.notification_settings_access_action).performScrollTo()
    // Allowed in Android's settings after the banner showed, before the tap
    shadowOf(context).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    compose.onNodeWithTag(C.Tag.notification_settings_access_action).performClick()
    compose.onNodeWithTag(C.Tag.notification_settings_access).assertDoesNotExist()
    assertNull(shadowOf(context).nextStartedActivity)
    assertNull(shadowOf(compose.activity).lastRequestedPermission)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE, fontScale = 2f)
  fun landscape_keepsEverySwitchAndTheAccessActionReachable() {
    showContent(
        CaregiverNotificationSettingsUiState(listOf(anne, marc), access = ReminderAccess.OFFER)
    )
    compose
        .onNodeWithTag(C.Tag.notification_settings_access_action)
        .performScrollTo()
        .assertIsFullyVisible()
    for (patient in listOf("p-anne", "p-marc")) {
      for (category in NotificationCategory.entries) switch(patient, category)
          .assertIsFullyVisible()
    }
    compose.onNodeWithTag(C.Tag.settings_back).assertIsFullyVisible()
  }
}
