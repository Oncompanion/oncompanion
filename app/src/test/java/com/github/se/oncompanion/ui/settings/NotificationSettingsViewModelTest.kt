// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.settings

import androidx.lifecycle.viewModelScope
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.reminder.FakeNotificationPreferencesRepository
import com.github.se.oncompanion.model.reminder.NotificationCategory
import com.github.se.oncompanion.model.reminder.NotificationPreferences
import com.github.se.oncompanion.model.reminder.NotificationPreferencesRepository
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.reminder.ReminderAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Tests of [NotificationSettingsViewModel]. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class NotificationSettingsViewModelTest {
  private val dispatcher = StandardTestDispatcher()
  private val auth = FakeAuthRepository { AuthUser(it) }
  private val preferences = FakeNotificationPreferencesRepository()
  private val models = mutableListOf<NotificationSettingsViewModel>()

  @Before
  fun setUp() {
    Dispatchers.setMain(dispatcher)
  }

  @After
  fun tearDown() {
    models.forEach { it.viewModelScope.cancel() }
    Dispatchers.resetMain()
  }

  private fun model(repository: NotificationPreferencesRepository = preferences) =
      NotificationSettingsViewModel(repository, auth).also { models += it }

  @Test
  fun everyKindIsOnByDefault_andEachSwitchChangesOnlyItsOwn() = runTest {
    auth.signInWithGoogle("patient")
    val vm = model()
    assertNull(vm.uiState.value.preferences)
    runCurrent()
    assertEquals(NotificationPreferences(), vm.uiState.value.preferences)

    val cases =
        listOf(
            Triple(NotificationCategory.EVENTS, false, NotificationPreferences(events = false)),
            Triple(
                NotificationCategory.MEDICATIONS,
                false,
                NotificationPreferences(events = false, medications = false),
            ),
            Triple(
                NotificationCategory.EVENTS,
                true,
                NotificationPreferences(medications = false),
            ),
            Triple(
                NotificationCategory.APPOINTMENTS,
                false,
                NotificationPreferences(appointments = false, medications = false),
            ),
        )
    for ((category, enabled, expected) in cases) {
      vm.setEnabled(category, enabled)
      runCurrent()
      assertEquals(expected, vm.uiState.value.preferences)
      assertEquals(expected, preferences.saved.value["patient"])
    }
  }

  @Test
  fun theSummaryCard_isOnByDefault_andItsSwitchLeavesTheReminders() = runTest {
    auth.signInWithGoogle("patient")
    val vm = model()
    runCurrent()
    vm.setEnabled(NotificationCategory.EVENTS, false)
    val cases =
        listOf(
            false to NotificationPreferences(events = false, summaryCard = false),
            true to NotificationPreferences(events = false),
        )
    for ((enabled, expected) in cases) {
      vm.setSummaryCard(enabled)
      runCurrent()
      assertEquals(expected, vm.uiState.value.preferences)
      assertEquals(expected, preferences.saved.value["patient"])
    }
  }

  @Test
  fun theSavedChoicesFollowTheAccount_andSignedOutSavesNothing() = runTest {
    preferences.set("alice", NotificationCategory.MEDICATIONS, false)
    auth.signInWithGoogle("alice")
    val vm = model()
    runCurrent()
    assertEquals(NotificationPreferences(medications = false), vm.uiState.value.preferences)

    auth.signOut()
    runCurrent()
    assertNull(vm.uiState.value.preferences)
    vm.setEnabled(NotificationCategory.APPOINTMENTS, false)
    vm.setSummaryCard(false)
    runCurrent()
    assertEquals(setOf("alice"), preferences.saved.value.keys)
  }

  @Test
  fun aReadFailure_isShown_andRetryReadsAgain() = runTest {
    auth.signInWithGoogle("patient")
    preferences.readFailure = IllegalStateException("fictional failure")
    val vm = model()
    runCurrent()
    assertTrue(vm.uiState.value.readFailed)

    preferences.readFailure = null
    vm.retry()
    runCurrent()
    assertFalse(vm.uiState.value.readFailed)
    assertEquals(NotificationPreferences(), vm.uiState.value.preferences)
  }

  @Test
  fun aRefusedSave_keepsTheSavedChoice() = runTest {
    auth.signInWithGoogle("patient")
    val refusing =
        object : NotificationPreferencesRepository by preferences {
          override suspend fun set(uid: String, category: NotificationCategory, enabled: Boolean) =
              throw IllegalStateException("fictional closed session")
        }
    val vm = model(refusing)
    runCurrent()
    vm.setEnabled(NotificationCategory.APPOINTMENTS, false)
    runCurrent()
    assertEquals(NotificationPreferences(), vm.uiState.value.preferences)
  }

  @Test
  fun androidsAccess_isWhatTheScreenLastChecked() = runTest {
    auth.signInWithGoogle("patient")
    val vm = model()
    runCurrent()
    assertNull(vm.uiState.value.access)
    for (access in ReminderAccess.entries) {
      vm.refresh(access)
      assertEquals(access, vm.uiState.value.access)
    }
  }

  @Test
  fun anyOn_isFalseOnlyWhenEveryKindIsOff() {
    val cases =
        listOf(
            null to false,
            NotificationPreferences() to true,
            NotificationPreferences(appointments = false, events = false) to true,
            NotificationPreferences(events = false, medications = false) to true,
            NotificationPreferences(appointments = false, medications = false) to true,
            // The summary card isn't a reminder: Android's access doesn't matter for it
            NotificationPreferences(false, false, false, summaryCard = true) to false,
        )
    for ((saved, expected) in cases) {
      assertEquals("$saved", expected, NotificationSettingsUiState(saved).anyOn)
    }
  }
}
