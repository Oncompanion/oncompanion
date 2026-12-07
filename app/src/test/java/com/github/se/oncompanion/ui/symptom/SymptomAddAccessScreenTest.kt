// Co-authored-by: Codex <noreply@openai.com>

package com.github.se.oncompanion.ui.symptom

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.carecircle.FollowedPatient
import com.github.se.oncompanion.model.carecircle.CarePermission.SYMPTOMS
import com.github.se.oncompanion.model.notification.FakeNotificationRepository
import com.github.se.oncompanion.model.speech.FakeSpeechRecognizer
import com.github.se.oncompanion.model.symptom.FakeSymptomRepository
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.showKeyboard
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of caregiver permission feedback in [AddSymptomScreen]. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SymptomAddAccessScreenTest {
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
        AddSymptomContent(
            AddSymptomUiState(
                now = java.time.LocalDateTime.of(2026, 12, 6, 11, 0),
                isAddingForPatient = true,
                hasLoadError = true,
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
    compose.onNodeWithTag(C.Tag.symptom_edit_retry).performClick()
    compose.runOnIdle { assertEquals(1, retries) }
  }

  @Test
  @Config(qualifiers = "fr-w915dp-h412dp-xhdpi")
  fun frenchPermissionFeedbackWithLargeTextKeepsAnExit() = lostAccess(largeText = true)

  private fun lostAccess(largeText: Boolean = false) {
    val patient = FollowedPatient(SYMPTOMS, canAdd = setOf(SYMPTOMS))
    val form =
        AddSymptomViewModel(
            patient.auth,
            FakeSymptomRepository(),
            patientUid = "patient",
            profileRepository = patient.profiles,
            notificationRepository = FakeNotificationRepository(),
            speechRecognizer = FakeSpeechRecognizer(),
            symptomName = { it.name },
            resolveSection = patient.sectionAccess,
        )
    var backs = 0
    val show = {
      compose.activity.setContent {
        OncompanionTheme {
          val density = androidx.compose.ui.platform.LocalDensity.current
          androidx.compose.runtime.CompositionLocalProvider(
              androidx.compose.ui.platform.LocalDensity provides
                  androidx.compose.ui.unit.Density(density.density, if (largeText) 2f else 1f)
          ) {
            AddSymptomScreen(form, onBack = { backs++ }, onSaved = {}, caregiverOf = "Alex")
          }
        }
      }
    }
    compose.runOnUiThread(show)
    compose.onNodeWithTag(C.Tag.symptom_add_notes).performScrollTo().performTextInput("Draft")
    compose.showKeyboard(180)
    compose.runOnIdle { patient.shares(SYMPTOMS) }
    if (largeText) assertEquals("fr", compose.activity.resources.configuration.locales[0].language)
    val message =
        compose.activity.getString(R.string.symptom_add_unavailable_hint) +
            "\n" +
            compose.activity.getString(R.string.caregiver_add_discarded_draft)
    compose.onNodeWithText(message).performScrollTo().assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.symptom_add_save).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.symptom_add_notes).assertDoesNotExist()
    // Returning from the background must not restore the discarded input.
    compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
    compose.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
    compose.onNodeWithText(message).performScrollTo().assertIsFullyVisible()
    compose.activityRule.scenario.recreate()
    compose.runOnUiThread(show)
    compose.onNodeWithText(message).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.symptom_add_close).assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.symptom_add_close).performClick()
    compose.runOnIdle { assertEquals(1, backs) }
    compose.runOnIdle { patient.shares(SYMPTOMS, canAdd = setOf(SYMPTOMS)) }
    compose
        .onNodeWithTag(C.Tag.symptom_add_notes)
        .performScrollTo()
        .assert(
            SemanticsMatcher.expectValue(
                androidx.compose.ui.semantics.SemanticsProperties.EditableText,
                androidx.compose.ui.text.AnnotatedString(""),
            )
        )
  }
}
