// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.navigation

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.domain.planning.PlanningRepositoryProvider
import com.github.se.oncompanion.model.appointment.AppointmentRepositoryProvider
import com.github.se.oncompanion.model.appointment.FakeAppointmentRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CareCircleInviteRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryProvider
import com.github.se.oncompanion.model.carecircle.FakeCareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.FakeCareCircleRepository
import com.github.se.oncompanion.model.carecircle.FakeLastOpened
import com.github.se.oncompanion.model.carecircle.LastOpenedProvider
import com.github.se.oncompanion.model.event.EventRepositoryProvider
import com.github.se.oncompanion.model.event.FakeEventRepository
import com.github.se.oncompanion.model.medication.FakeMedicationRepository
import com.github.se.oncompanion.model.medication.MedicationRepositoryProvider
import com.github.se.oncompanion.model.note.FakeNoteRepository
import com.github.se.oncompanion.model.note.NoteRepositoryProvider
import com.github.se.oncompanion.model.notification.FakeNotificationRepository
import com.github.se.oncompanion.model.notification.NotificationRepositoryProvider
import com.github.se.oncompanion.model.planning.EmptyPlanningRepository
import com.github.se.oncompanion.model.speech.FakeSpeechRecognizer
import com.github.se.oncompanion.model.speech.SpeechRecognizerProvider
import com.github.se.oncompanion.model.symptom.FakeSymptomRepository
import com.github.se.oncompanion.model.symptom.SymptomRepositoryProvider
import com.github.se.oncompanion.model.user.FakeUserProfileRepository
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.model.user.UserProfile
import com.github.se.oncompanion.model.user.UserProfileRepositoryProvider
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.auth.FakeGoogleCredentialProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.android.controller.ActivityController

/**
 * Tests that the app brings the user's screens back after Android stops it in the background: the
 * activity and its ViewModels are destroyed, and a new activity starts from the Bundle Android
 * kept, as on a phone.
 */
@RunWith(AndroidJUnit4::class)
class AppNavHostProcessDeathTest {

  @get:Rule val compose = createEmptyComposeRule()

  private val auth = FakeAuthRepository(onSignIn = { token -> AuthUser(uid = token) })

  // The app's repositories, put back after each test
  private val appPlanning = PlanningRepositoryProvider.repository
  private val appCareCircle = CareCircleRepositoryProvider.repository
  private val appInvites = CareCircleInviteRepositoryProvider.repository
  private val appEvents = EventRepositoryProvider.repository
  private val appAuth = AuthRepositoryProvider.repository
  private val appAppointments = AppointmentRepositoryProvider.repository
  private val appMedications = MedicationRepositoryProvider.repository
  private val appSymptoms = SymptomRepositoryProvider.repository
  private val appProfiles = UserProfileRepositoryProvider.repository
  private val appNotifications = NotificationRepositoryProvider.repository
  private val appNotes = NoteRepositoryProvider.repository
  private val appLastOpened = LastOpenedProvider.store

  @Before
  fun setProviders() {
    PlanningRepositoryProvider.repository = EmptyPlanningRepository
    CareCircleRepositoryProvider.repository = FakeCareCircleRepository()
    CareCircleInviteRepositoryProvider.repository = FakeCareCircleInviteRepository()
    EventRepositoryProvider.repository = FakeEventRepository()
    AuthRepositoryProvider.repository = auth
    AppointmentRepositoryProvider.repository = FakeAppointmentRepository()
    MedicationRepositoryProvider.repository = FakeMedicationRepository()
    SymptomRepositoryProvider.repository = FakeSymptomRepository()
    // Both accounts are caregivers without a circle, who start on Join
    UserProfileRepositoryProvider.repository =
        FakeUserProfileRepository().apply {
          for (uid in listOf(CAREGIVER, SOMEONE_ELSE)) {
            seed(UserProfile(uid, Role.CAREGIVER, firstName = "Sam"))
          }
        }
    NotificationRepositoryProvider.repository = FakeNotificationRepository()
    NoteRepositoryProvider.repository = FakeNoteRepository()
    LastOpenedProvider.store = FakeLastOpened()
    SpeechRecognizerProvider.recognizer = FakeSpeechRecognizer()
  }

  @After
  fun restoreProviders() {
    PlanningRepositoryProvider.repository = appPlanning
    CareCircleRepositoryProvider.repository = appCareCircle
    CareCircleInviteRepositoryProvider.repository = appInvites
    EventRepositoryProvider.repository = appEvents
    AuthRepositoryProvider.repository = appAuth
    AppointmentRepositoryProvider.repository = appAppointments
    MedicationRepositoryProvider.repository = appMedications
    SymptomRepositoryProvider.repository = appSymptoms
    UserProfileRepositoryProvider.repository = appProfiles
    NotificationRepositoryProvider.repository = appNotifications
    NoteRepositoryProvider.repository = appNotes
    LastOpenedProvider.store = appLastOpened
    SpeechRecognizerProvider.reset()
  }

  /** Opens the app on Join, from the Bundle Android kept when it stopped the app, if [saved]. */
  private fun open(saved: Bundle? = null): ActivityController<ComponentActivity> =
      Robolectric.buildActivity(ComponentActivity::class.java)
          .let { if (saved == null) it.setup() else it.setup(saved) }
          .also {
            it.get().setContent {
              AppNavHost(
                  startRoute = Route.JOIN_CIRCLE,
                  credentialProvider = FakeGoogleCredentialProvider(),
              )
            }
          }

  /** Android stops the app: it keeps the activity's Bundle, and the ViewModels are gone. */
  private fun stop(app: ActivityController<ComponentActivity>): Bundle =
      Bundle().also { app.saveInstanceState(it).pause().stop().destroy() }

  @Test
  fun typedCode_comesBackAfterAndroidStopsTheApp() {
    runBlocking { auth.signInWithGoogle(CAREGIVER) }
    val app = open()
    compose.onNodeWithTag(C.Tag.join_circle_code_field).performTextInput("abcde-fghjk")
    compose.waitForIdle()

    open(stop(app))

    compose.onNodeWithTag(C.Tag.join_circle_code_field).assertTextContains("ABCDEFGHJK")
    compose.onNodeWithTag(C.Tag.join_circle_join_button).assertIsEnabled()
  }

  @Test
  fun typedCode_doesNotComeBackForAnotherAccount() {
    runBlocking { auth.signInWithGoogle(CAREGIVER) }
    val app = open()
    compose.onNodeWithTag(C.Tag.join_circle_code_field).performTextInput("abcde-fghjk")
    compose.waitForIdle()
    val saved = stop(app)
    runBlocking {
      auth.signOut()
      auth.signInWithGoogle(SOMEONE_ELSE)
    }

    open(saved)

    compose.onNodeWithText("ABCDEFGHJK").assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.join_circle_join_button).assertIsNotEnabled()
  }

  private companion object {
    const val CAREGIVER = "caregiver"
    const val SOMEONE_ELSE = "someone-else"
  }
}
