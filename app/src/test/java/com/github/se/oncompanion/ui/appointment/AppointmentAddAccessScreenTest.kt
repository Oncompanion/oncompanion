// Co-authored-by: Codex <noreply@openai.com>

package com.github.se.oncompanion.ui.appointment

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.carecircle.FollowedPatient
import com.github.se.oncompanion.model.appointment.FakeAppointmentRepository
import com.github.se.oncompanion.model.carecircle.CarePermission.PLANNING
import com.github.se.oncompanion.model.notification.FakeNotificationRepository
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.showKeyboard
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of caregiver permission feedback in [AppointmentFormScreen]. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppointmentAddAccessScreenTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  @Test fun permissionLossReplacesTheFormAndSurvivesRotation() = lostAccess()

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun permissionLossWithTheKeyboardOpenKeepsAnExitInLandscape() = lostAccess()

  @Test
  fun failedAddAccessCheckExplainsPermissionsAndOffersRetry() {
    var retries = 0
    compose.setContent {
      OncompanionTheme {
        AppointmentFormContent(
            AppointmentFormUiState(
                LocalDate.of(2026, 12, 6),
                java.time.ZoneId.systemDefault(),
                isAddingForPatient = true,
                load = AppointmentFormLoad.FAILED,
            ),
            {},
            {},
            {},
            {},
            {},
            {},
            {},
            {},
            {},
            {},
            onRetry = { retries++ },
        )
      }
    }
    compose
        .onNodeWithText(compose.activity.getString(R.string.caregiver_add_error_title))
        .assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.appointment_form_retry).performClick()
    compose.runOnIdle { assertEquals(1, retries) }
  }

  @Test
  fun oversizedTitleExplainsTheLimitAndCannotSave() {
    showState(
        AppointmentFormUiState(
            LocalDate.of(2026, 12, 6),
            java.time.ZoneId.systemDefault(),
            title =
                "x"
                    .repeat(
                        com.github.se.oncompanion.model.appointment.Appointment.MAX_TITLE_LENGTH + 1
                    ),
            titleTouched = true,
            time = java.time.LocalTime.NOON,
            isAddingForPatient = true,
        )
    )
    val limit = com.github.se.oncompanion.model.appointment.Appointment.MAX_TITLE_LENGTH
    val message =
        compose.activity.resources.getQuantityString(R.plurals.appointment_text_limit, limit, limit)
    compose.onNodeWithText(message).performScrollTo().assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.appointment_save).performScrollTo().assertIsNotEnabled()
  }

  @Test
  fun savingCannotOpenEitherTimePicker() {
    showState(
        AppointmentFormUiState(
            LocalDate.of(2026, 12, 6),
            java.time.ZoneId.systemDefault(),
            title = "Blood test",
            time = java.time.LocalTime.NOON,
            isAddingForPatient = true,
            save = com.github.se.oncompanion.ui.common.SavePhase.SAVING,
        )
    )
    for (tag in listOf(C.Tag.appointment_date, C.Tag.appointment_time)) {
      compose.onNodeWithTag(tag).performScrollTo().performClick()
      compose.onNodeWithTag(C.Tag.appointment_confirm).assertDoesNotExist()
    }
  }

  private fun showState(state: AppointmentFormUiState) {
    compose.setContent {
      OncompanionTheme { AppointmentFormContent(state, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}) }
    }
  }

  private fun lostAccess() {
    val patient = FollowedPatient(PLANNING, canAdd = setOf(PLANNING))
    val form =
        AppointmentFormViewModel(
            LocalDate.of(2026, 12, 6),
            repository = FakeAppointmentRepository(),
            authRepository = patient.auth,
            patientUid = "patient",
            profileRepository = patient.profiles,
            notificationRepository = FakeNotificationRepository(),
            resolveSection = patient.sectionAccess,
        )
    var backs = 0
    val show = {
      compose.activity.setContent {
        OncompanionTheme {
          AppointmentFormScreen(form, onBack = { backs++ }, onSaved = {}, caregiverOf = "Alex")
        }
      }
    }
    compose.runOnUiThread(show)
    compose.onNodeWithTag(C.Tag.appointment_title).performScrollTo().performTextInput("Draft")
    compose.showKeyboard(180)
    compose.runOnIdle { patient.shares(PLANNING) }
    val message = compose.activity.getString(R.string.appointment_add_unavailable_hint)
    compose.onNodeWithText(message).performScrollTo().assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.appointment_save).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.appointment_title).assertDoesNotExist()
    compose.activityRule.scenario.recreate()
    compose.runOnUiThread(show)
    compose.onNodeWithText(message).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.appointment_back).assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.appointment_back).performClick()
    compose.runOnIdle { assertEquals(1, backs) }
  }
}
