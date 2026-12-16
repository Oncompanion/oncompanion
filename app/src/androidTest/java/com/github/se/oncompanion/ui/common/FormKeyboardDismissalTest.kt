// Co-authored-by: Codex <noreply@openai.com>

package com.github.se.oncompanion.ui.common

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.appointment.AppointmentFormContent
import com.github.se.oncompanion.ui.appointment.AppointmentFormUiState
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import java.io.FileInputStream
import java.time.LocalDate
import java.time.ZoneId
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Real IME dismissal, draft retention and reopening on the appointment form. */
@RunWith(AndroidJUnit4::class)
class FormKeyboardDismissalTest {
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()
  private var hardwareIme: String? = null

  private fun shell(command: String) =
      InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand(command).use {
        FileInputStream(it.fileDescriptor).bufferedReader().readText().trim()
      }

  @Before
  fun enableSoftwareKeyboard() {
    hardwareIme = shell("settings get secure show_ime_with_hard_keyboard")
    shell("settings put secure show_ime_with_hard_keyboard 1")
  }

  @After
  fun restoreSoftwareKeyboardSetting() {
    val previous = hardwareIme?.takeUnless { it == "null" || it.isEmpty() }
    if (previous == null) shell("settings delete secure show_ime_with_hard_keyboard")
    else shell("settings put secure show_ime_with_hard_keyboard $previous")
  }

  private fun waitForKeyboard(visible: Boolean) {
    compose.waitUntil(15_000) {
      var shown = false
      compose.runOnUiThread {
        shown =
            ViewCompat.getRootWindowInsets(compose.activity.window.decorView)
                ?.isVisible(WindowInsetsCompat.Type.ime()) == true
      }
      shown == visible
    }
  }

  private fun checkDismissal() {
    compose.runOnUiThread {
      compose.activity.enableEdgeToEdge()
      compose.activity.window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }
    var state by
        mutableStateOf(
            AppointmentFormUiState(LocalDate.of(2026, 12, 15), ZoneId.of("Europe/Zurich"))
        )
    compose.setContent {
      OncompanionTheme {
        AppointmentFormContent(
            state,
            { state = state.copy(title = it) },
            {},
            {},
            { state = state.copy(location = it) },
            {},
            {},
            {},
            {},
            {},
            {},
        )
      }
    }
    val title = compose.onNodeWithTag(C.Tag.appointment_title)
    title.performScrollTo().performTouchInput { click() }
    waitForKeyboard(true)
    title.performTextInput("Follow-up")
    title.assertTextContains("Follow-up")
    val screen = compose.onNodeWithTag(C.Tag.appointment_screen)
    val y =
        title.fetchSemanticsNode().boundsInRoot.center.y -
            screen.fetchSemanticsNode().boundsInRoot.top
    screen.performTouchInput {
      advanceEventTime(600)
      click(Offset(1f, y))
    }
    waitForKeyboard(false)
    title.assertIsNotFocused().assertTextContains("Follow-up")
    compose.onNodeWithTag(C.Tag.appointment_location).performScrollTo().performTouchInput {
      advanceEventTime(600)
      click()
    }
    waitForKeyboard(true)
    compose.onNodeWithTag(C.Tag.appointment_location).assertIsFocused()
    title.assertTextContains("Follow-up")
  }

  @Test fun outsideTapHidesKeyboardAndAnotherFieldReopensIt() = checkDismissal()

  @Test
  fun landscapeOutsideTapHidesKeyboardAndAnotherFieldReopensIt() {
    compose.runOnUiThread {
      compose.activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
    }
    compose.waitUntil(15_000) {
      compose.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    }
    checkDismissal()
  }
}
