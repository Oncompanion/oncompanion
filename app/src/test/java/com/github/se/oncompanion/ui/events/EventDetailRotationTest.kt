// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.events

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.event.FakeEventRegistrationRepository
import com.github.se.oncompanion.model.event.FakeEventRepository
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Tests that rotating the phone on [EventDetailScreen] loses nothing. */
@RunWith(AndroidJUnit4::class)
class EventDetailRotationTest {

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test
  fun rotating_keepsTheRemovalDialogOpen_andItStillRemoves() {
    val event = FakeEventRepository.sampleEvents(LocalDate.now()).first()
    val registrations = FakeEventRegistrationRepository()
    registrations.confirm("alice", event.id)
    val auth = FakeAuthRepository(onSignIn = { AuthUser(uid = "alice") })
    runBlocking { auth.signInWithGoogle("token") }
    val viewModel =
        EventDetailViewModel(event.id, FakeEventRepository(listOf(event)), registrations, auth)
    val show = {
      compose.runOnUiThread {
        compose.activity.setContent { EventDetailScreen(event.id, {}, viewModel = viewModel) }
      }
      compose.waitForIdle()
    }
    show()
    compose.onNodeWithTag(C.Tag.event_detail_remove).performClick()

    // Rotating recreates the activity, but the screen's ViewModel survives it
    compose.activityRule.scenario.recreate()
    show()

    compose.onNodeWithTag(C.Tag.event_detail_remove_dialog).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.event_detail_remove_confirm).performClick()
    compose.runOnIdle { assertTrue(registrations.registeredEventIds("alice").isEmpty()) }
  }
}
