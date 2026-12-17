// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.appointment

import android.content.Context
import android.content.res.Configuration
import android.provider.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.appointment.*
import com.github.se.oncompanion.model.settings.DateFormatPreference
import com.github.se.oncompanion.model.settings.TimeFormatPreference
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.PHONE
import com.github.se.oncompanion.ui.SMALL_LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertKeepsOnOneLine
import com.github.se.oncompanion.ui.assertTextStyle
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.common.DateTimeFormats
import com.github.se.oncompanion.ui.common.DeletePhase
import com.github.se.oncompanion.ui.common.LocalDateTimeFormats
import com.github.se.oncompanion.ui.textLayout
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import java.time.*
import java.util.Locale
import kotlinx.coroutines.test.runTest
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Checks every detail state and the live Screen boundary without Firebase. */
@RunWith(AndroidJUnit4::class)
class AppointmentDetailScreenTest {
  /** The saved choice is shown even when it explicitly disables this appointment's reminder. */
  @Test
  fun displaysEverySavedReminderChoice() {
    var choice by mutableStateOf(AppointmentReminder.ONE_HOUR)
    compose.setContent {
      AppointmentDetailContent(
          AppointmentDetailUiState.Loaded(appointment.copy(reminder = choice)),
          {},
          {},
      )
    }
    for ((value, label) in
        listOf(
            AppointmentReminder.NONE to "No reminder",
            AppointmentReminder.FIFTEEN_MINUTES to "15 minutes before",
            AppointmentReminder.ONE_HOUR to "1 hour before",
            AppointmentReminder.THREE_HOURS to "3 hours before",
            AppointmentReminder.ONE_DAY to "1 day before",
        )) {
      compose.runOnIdle { choice = value }
      compose
          .onNodeWithTag(C.Tag.appointment_reminder_detail)
          .performScrollTo()
          .assertTextContains(label)
    }
  }

  /** Reminder and location inherit the same standard headline/supporting text hierarchy. */
  @Test
  fun reminderTypographyMatchesTheOtherDetailRows() {
    var dark by mutableStateOf(false)
    compose.setContent {
      OncompanionTheme(darkTheme = dark) {
        AppointmentDetailContent(
            AppointmentDetailUiState.Loaded(appointment.copy(reminder = AppointmentReminder.NONE)),
            {},
            {},
        )
      }
    }
    for (theme in listOf(false, true)) {
      compose.runOnIdle { dark = theme }
      for ((reminder, reference) in listOf("No reminder" to "Room 3", "Remind me" to "Location")) {
        val actual =
            compose.onNodeWithText(reminder, useUnmergedTree = true).textLayout().layoutInput.style
        val expected =
            compose.onNodeWithText(reference, useUnmergedTree = true).textLayout().layoutInput.style
        assertEquals(expected.fontSize, actual.fontSize)
        assertEquals(expected.fontWeight, actual.fontWeight)
      }
    }
  }

  @get:Rule val compose = createComposeRule()
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val appointment =
      Appointment(
          "visit",
          "Follow-up",
          Instant.parse("2026-10-22T23:00:00Z"),
          AppointmentType.CONSULTATION,
          "Room 3",
          "Bring documents",
      )

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = PHONE, fontScale = 2f)
  fun theTime_isNeverSplitOverTwoLines_withLargeText() {
    // 2:30 PM in Geneva
    val afternoon = appointment.copy(scheduledAt = Instant.parse("2026-10-24T12:30:00Z"))
    compose.setContent {
      AppointmentDetailContent(
          AppointmentDetailUiState.Loaded(afternoon),
          {},
          {},
          ZoneId.of("Europe/Zurich"),
      )
    }
    compose
        .onNodeWithText("2:30", substring = true, useUnmergedTree = true)
        .assertKeepsOnOneLine("2:30 PM")
  }

  /** Only supplied optional fields appear, while long notes remain scrollable. */
  @Test
  fun recordedFieldsAndOptionalFields() {
    var state by
        mutableStateOf<AppointmentDetailUiState>(AppointmentDetailUiState.Loaded(appointment))
    compose.setContent { AppointmentDetailContent(state, {}, {}, ZoneId.of("Europe/Zurich")) }
    compose.onNodeWithText("Follow-up").assertIsDisplayed()
    compose.onNodeWithText("Consultation").assertIsDisplayed()
    compose.onNodeWithText("Room 3").assertIsDisplayed()
    compose.onNodeWithText("Bring documents").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.appointment_reminder_detail).assertTextContains("1 hour before")
    compose.runOnIdle {
      state =
          AppointmentDetailUiState.Loaded(
              appointment.copy(type = AppointmentType.TREATMENT, location = null, notes = null)
          )
    }
    compose.onNodeWithText("Treatment").assertIsDisplayed()
    compose.onNodeWithText("Room 3").assertDoesNotExist()
    compose
        .onNodeWithText(context.getString(R.string.appointment_detail_notes))
        .assertDoesNotExist()
    compose.runOnIdle {
      state =
          AppointmentDetailUiState.Loaded(
              appointment.copy(type = AppointmentType.OTHER, notes = "Long note ".repeat(100))
          )
    }
    compose.onNodeWithText("Other").assertIsDisplayed()
    compose.onNodeWithText("Long note ".repeat(100)).performScrollTo().assertIsDisplayed()
  }

  /** An appointment a caregiver added says who did; the patient's own says nothing. */
  @Test
  fun addedByACaregiver_saysWhoAddedIt() {
    var state by
        mutableStateOf<AppointmentDetailUiState>(
            AppointmentDetailUiState.Loaded(appointment, addedByName = "Sam")
        )
    compose.setContent { AppointmentDetailContent(state, {}, {}, ZoneId.of("Europe/Zurich")) }
    compose.onNodeWithTag(C.Tag.added_by).assertTextEquals("Added by Sam")

    compose.runOnIdle { state = AppointmentDetailUiState.Loaded(appointment) }
    compose.onNodeWithTag(C.Tag.added_by).assertDoesNotExist()
  }

  /** Loading, unavailable, error and retry remain distinct and Back always works. */
  @Test
  fun feedbackAndCallbacks() {
    var state by mutableStateOf<AppointmentDetailUiState>(AppointmentDetailUiState.Loading)
    var back = 0
    var retry = 0
    compose.setContent { AppointmentDetailContent(state, { back++ }, { retry++ }) }
    compose.onNodeWithTag(C.Tag.appointment_detail_loading).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.appointment_back).performClick()
    assertEquals(1, back)
    compose.runOnIdle { state = AppointmentDetailUiState.Unavailable }
    compose.onNodeWithText("This appointment is unavailable.").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.appointment_detail_retry).performClick()
    compose.runOnIdle { state = AppointmentDetailUiState.Error }
    compose.onNodeWithText("Couldn't load your appointment. Please try again.").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.appointment_detail_retry).performClick()
    assertEquals(2, retry)
  }

  /** Screen collection delivers repository changes through the actual ViewModel. */
  @Test
  fun screenObservesLiveAppointment() {
    val repository = FakeAppointmentRepository()
    val auth = FakeAuthRepository()
    runTest { auth.signInWithGoogle("patient") }
    repository.seed("uid-patient", appointment)
    compose.setContent {
      val vm = remember { AppointmentDetailViewModel("visit", repository, auth) }
      AppointmentDetailScreen(vm, {})
    }
    compose.onNodeWithText("Follow-up").assertIsDisplayed()
    compose.runOnIdle { repository.seed("uid-patient", appointment.copy(title = "Updated")) }
    compose.onNodeWithText("Updated").assertIsDisplayed()
  }

  /** Calendar date includes the year and time follows the device clock preference and zone. */
  @Test
  fun dateAndTimeUseDisplayZoneAndClockPreference() {
    val previous = Settings.System.getString(context.contentResolver, Settings.System.TIME_12_24)
    try {
      Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "24")
      compose.setContent {
        AppointmentDetailContent(
            AppointmentDetailUiState.Loaded(appointment),
            {},
            {},
            ZoneId.of("Europe/Zurich"),
        )
      }
      compose.onNodeWithText("Oct 23, 2026 · 01:00").assertIsDisplayed()
    } finally {
      Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, previous)
    }
  }

  /** French date names follow the app locale with the device set to a 12-hour clock. */
  @Test
  fun twelveHourClockAndFrenchLocale() {
    val previous = Settings.System.getString(context.contentResolver, Settings.System.TIME_12_24)
    try {
      Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "12")
      compose.setContent {
        val configuration =
            Configuration(LocalConfiguration.current).apply { setLocale(Locale.FRENCH) }
        CompositionLocalProvider(LocalConfiguration provides configuration) {
          AppointmentDetailContent(
              AppointmentDetailUiState.Loaded(appointment),
              {},
              {},
              ZoneId.of("Europe/Zurich"),
          )
        }
      }
      compose.onNodeWithText("oct. 23, 2026 · 1:00\u00A0AM").assertIsDisplayed()
    } finally {
      Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, previous)
    }
  }

  @Test
  fun savedFormatsDisplayTheStartInThePhoneTimeZone() {
    val formats =
        DateTimeFormats(
            Locale.US,
            "MMM d, y",
            true,
            DateFormatPreference.YEAR_MONTH_DAY,
            TimeFormatPreference.TWELVE_HOUR,
        )
    compose.setContent {
      CompositionLocalProvider(LocalDateTimeFormats provides formats) {
        AppointmentDetailContent(
            AppointmentDetailUiState.Loaded(appointment),
            {},
            {},
            ZoneId.of("Europe/Zurich"),
        )
      }
    }

    compose.onNodeWithText("2026-10-23 · 1:00\u00A0AM").assertIsDisplayed()
  }

  /** Optional fields vary independently and long text remains reachable at large font sizes. */
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun optionalFieldsAndLargeText() {
    var current by mutableStateOf(appointment.copy(location = null))
    compose.setContent {
      val density = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
        AppointmentDetailContent(AppointmentDetailUiState.Loaded(current), {}, {})
      }
    }
    compose
        .onNodeWithText(context.getString(R.string.appointment_detail_location))
        .assertDoesNotExist()
    compose.onNodeWithText("Bring documents").performScrollTo().assertIsDisplayed()
    compose.runOnIdle { current = appointment.copy(notes = null) }
    compose
        .onNodeWithText(context.getString(R.string.appointment_detail_notes))
        .assertDoesNotExist()
    compose.onNodeWithText("Room 3").performScrollTo().assertIsDisplayed()
  }

  /** Appointment actions use the shared confirmation and preserve error/submission states. */
  @Test
  fun sharedDeleteDialogStatesAndCallbacks() {
    var deletion by mutableStateOf(DeletePhase.IDLE)
    var requests = 0
    var confirms = 0
    var cancels = 0
    compose.setContent {
      AppointmentDetailContent(
          AppointmentDetailUiState.Loaded(appointment, deletion),
          {},
          {},
          onDelete = {
            requests++
            deletion = DeletePhase.CONFIRMING
          },
          onConfirmDelete = { confirms++ },
          onCancelDelete = {
            cancels++
            deletion = DeletePhase.IDLE
          },
      )
    }
    compose.onNodeWithTag(C.Tag.appointment_detail_delete_button).performClick()
    compose.onNodeWithTag(C.Tag.appointment_delete_dialog).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.appointment_delete_confirm).performClick()
    assertEquals(1, confirms)
    compose.onNodeWithTag(C.Tag.appointment_delete_cancel).performClick()
    assertEquals(1, cancels)
    compose.onNodeWithTag(C.Tag.appointment_delete_dialog).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.appointment_detail_delete_button).performClick()
    compose.runOnIdle { deletion = DeletePhase.FAILED }
    compose.onNodeWithTag(C.Tag.appointment_delete_error).assertIsDisplayed()
    compose.runOnIdle { deletion = DeletePhase.DELETING }
    compose.onNodeWithTag(C.Tag.appointment_delete_confirm).assertIsNotEnabled()
    compose.onNodeWithTag(C.Tag.appointment_delete_cancel).assertIsNotEnabled()
    assertEquals(2, requests)
  }

  /** Failed reads and unavailable records never expose a destructive action. */
  @Test
  fun noDeleteActionWithoutLoadedAppointment() {
    var state by mutableStateOf<AppointmentDetailUiState>(AppointmentDetailUiState.Loading)
    compose.setContent { AppointmentDetailContent(state, {}, {}, onDelete = {}) }
    compose.onNodeWithTag(C.Tag.appointment_detail_delete_button).assertDoesNotExist()
    compose.runOnIdle { state = AppointmentDetailUiState.Unavailable }
    compose.onNodeWithTag(C.Tag.appointment_detail_delete_button).assertDoesNotExist()
    compose.runOnIdle { state = AppointmentDetailUiState.Error }
    compose.onNodeWithTag(C.Tag.appointment_detail_delete_button).assertDoesNotExist()
  }

  /** The shared compact layout keeps deletion reachable after long notes. */
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun deletionRemainsReachableInLandscape() {
    compose.setContent {
      AppointmentDetailContent(
          AppointmentDetailUiState.Loaded(appointment.copy(notes = "Note ".repeat(100))),
          {},
          {},
          onDelete = {},
      )
    }
    compose
        .onNodeWithTag(C.Tag.appointment_detail_content)
        .performScrollToNode(hasTestTag(C.Tag.appointment_detail_delete_button))
    compose.onNodeWithTag(C.Tag.appointment_detail_delete_button).assertIsDisplayed()
  }

  /** A deletion finishing while paused is delivered when the same screen resumes. */
  @Test
  fun screenDeliversDeletionOnResume() {
    val repository = FakeAppointmentRepository()
    val auth = FakeAuthRepository()
    runTest { auth.signInWithGoogle("patient") }
    repository.seed("uid-patient", appointment)
    val owner =
        object : LifecycleOwner {
          override val lifecycle = LifecycleRegistry(this)
        }
    lateinit var vm: AppointmentDetailViewModel
    var leaves = 0
    compose.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
    compose.setContent {
      CompositionLocalProvider(LocalLifecycleOwner provides owner) {
        vm = remember { AppointmentDetailViewModel("visit", repository, auth) }
        AppointmentDetailScreen(vm, {}, onDeleted = { leaves++ })
      }
    }
    compose.onNodeWithText("Follow-up").assertIsDisplayed()
    compose.runOnIdle {
      owner.lifecycle.currentState = Lifecycle.State.STARTED
      vm.requestDelete()
      vm.confirmDelete()
    }
    compose.waitForIdle()
    assertEquals(0, leaves)
    assertTrue(repository.appointments("uid-patient").isEmpty())
    compose.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.RESUMED }
    compose.waitForIdle()
    assertEquals(1, leaves)
    compose.runOnIdle { owner.lifecycle.currentState = Lifecycle.State.DESTROYED }
  }

  // ----- Caregiver mode -----

  @Test
  fun caregiver_seesThePatientsAppointment_withoutEditOrDelete() {
    compose.setContent {
      AppointmentDetailContent(
          AppointmentDetailUiState.Loaded(appointment, isOwn = false),
          {},
          {},
          onEdit = {},
          onDelete = {},
          caregiverOf = "Anne",
      )
    }

    compose.onNodeWithTag(C.Tag.appointment_detail_content).assertExists()
    compose.onNodeWithTag(C.Tag.appointment_detail_edit_button).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.appointment_detail_delete_button).assertDoesNotExist()
  }

  @Test
  fun caregiver_planningNotShared_saysSo() {
    compose.setContent {
      AppointmentDetailContent(AppointmentDetailUiState.NotShared, {}, {}, caregiverOf = "Anne")
    }

    compose.onNodeWithText("Anne doesn't share Planning with you").assertIsDisplayed()
  }

  // ----- A caregiver the patient lets edit and delete -----

  /** Anne's appointment, as her caregiver allowed to edit and delete it, with [deletion]. */
  private fun showAllowedCaregiver(
      deletion: DeletePhase = DeletePhase.IDLE,
      onEdit: () -> Unit = {},
  ) {
    compose.setContent {
      AppointmentDetailContent(
          AppointmentDetailUiState.Loaded(appointment, deletion, isOwn = false, canChange = true),
          {},
          {},
          onEdit = onEdit,
          onDelete = {},
          caregiverOf = "Anne",
      )
    }
  }

  @Test
  fun allowedCaregiver_seesEditAndDelete_andTheDialogSaysWhoseAppointmentItIs() {
    var edits = 0
    showAllowedCaregiver(DeletePhase.CONFIRMING) { edits++ }

    compose.onNodeWithText("Delete Anne's appointment?").assertIsDisplayed()
    compose
        .onNodeWithText("It will be removed from Anne's planning. You can't undo this.")
        .assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.appointment_delete_cancel).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.appointment_detail_delete_button).assertExists()
    compose.onNodeWithTag(C.Tag.appointment_detail_edit_button).performClick()
    assertEquals(1, edits)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun allowedCaregiver_actionsAndDialog_fitInLandscape() {
    showAllowedCaregiver()
    compose
        .onNodeWithTag(C.Tag.appointment_detail_content)
        .performScrollToNode(hasTestTag(C.Tag.appointment_detail_delete_button))
    compose.onNodeWithTag(C.Tag.appointment_detail_edit_button).assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.appointment_detail_delete_button).assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun caregiverDeleteDialog_fitsASmallLandscapePhone() {
    showAllowedCaregiver(DeletePhase.CONFIRMING)
    compose.onNodeWithTag(C.Tag.appointment_delete_confirm).assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.appointment_delete_cancel).assertIsFullyVisible()
  }

  /** An appointment a caregiver edited says who did, under who added it, which stays. */
  @Test
  fun editedByACaregiver_saysWhoEditedIt_underWhoAddedIt() {
    var state by
        mutableStateOf<AppointmentDetailUiState>(
            AppointmentDetailUiState.Loaded(
                appointment,
                addedByName = "Sam",
                editedByName = "Carol",
            )
        )
    compose.setContent { AppointmentDetailContent(state, {}, {}, ZoneId.of("Europe/Zurich")) }
    compose.onNodeWithTag(C.Tag.added_by).assertTextEquals("Added by Sam")
    compose.onNodeWithTag(C.Tag.edited_by).assertTextEquals("Edited by Carol")

    compose.runOnIdle { state = AppointmentDetailUiState.Loaded(appointment) }
    compose.onNodeWithTag(C.Tag.edited_by).assertDoesNotExist()
  }

  // ----- The symptoms summary card -----

  @Test
  fun summaryCard_saysHowManyEntries_overItsPeriod() {
    var count by mutableStateOf<SummaryCount?>(null)
    compose.setContent {
      AppointmentDetailContent(
          AppointmentDetailUiState.Loaded(appointment, summaryCount = count),
          {},
          {},
          onOpenSummary = {},
      )
    }
    for ((shown, text) in
        listOf(
            SummaryCount(1, SummaryCountPeriod.SINCE_LAST_APPOINTMENT) to
                "1 entry since your last appointment",
            SummaryCount(14, SummaryCountPeriod.SINCE_LAST_APPOINTMENT) to
                "14 entries since your last appointment",
            SummaryCount(0, SummaryCountPeriod.SINCE_LAST_APPOINTMENT) to
                "Nothing logged since your last appointment",
            SummaryCount(3, SummaryCountPeriod.LAST_30_DAYS) to "3 entries in the last 30 days",
            SummaryCount(0, SummaryCountPeriod.LAST_30_DAYS) to
                "Nothing logged in the last 30 days",
            SummaryCount(1, SummaryCountPeriod.LAST_90_DAYS) to "1 entry in the last 90 days",
            SummaryCount(0, SummaryCountPeriod.LAST_90_DAYS) to
                "Nothing logged in the last 90 days",
        )) {
      compose.runOnIdle { count = shown }
      compose
          .onNodeWithTag(C.Tag.appointment_summary_card)
          .performScrollTo()
          .assertTextEquals("Symptoms summary", text)
    }
  }

  @Test
  fun summaryCard_withoutACount_stillOpensTheSummary() {
    var opened = 0
    compose.setContent {
      AppointmentDetailContent(
          AppointmentDetailUiState.Loaded(appointment),
          {},
          {},
          onOpenSummary = { opened++ },
      )
    }
    compose
        .onNodeWithTag(C.Tag.appointment_summary_card)
        .performScrollTo()
        .assertTextEquals("Symptoms summary")
        // Screen readers announce a button that opens the summary
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        .assert(
            SemanticsMatcher("opens the symptoms summary") {
              it.config.getOrNull(SemanticsActions.OnClick)?.label == "Open the symptoms summary"
            }
        )
        .performClick()
    compose.runOnIdle { assertEquals(1, opened) }
  }

  @Test
  fun summaryCard_onlyOnThePatientsOwnAppointment() {
    var state by
        mutableStateOf(
            AppointmentDetailUiState.Loaded(
                appointment,
                isOwn = false,
                summaryCount = SummaryCount(2, SummaryCountPeriod.SINCE_LAST_APPOINTMENT),
            )
        )
    var onOpenSummary by mutableStateOf<(() -> Unit)?>({})
    compose.setContent { AppointmentDetailContent(state, {}, {}, onOpenSummary = onOpenSummary) }
    // A caregiver's view of the patient's appointment
    compose.onNodeWithTag(C.Tag.appointment_summary_card).assertDoesNotExist()

    // The patient's own, on a screen that can't open the summary
    compose.runOnIdle {
      state = state.copy(isOwn = true)
      onOpenSummary = null
    }
    compose.onNodeWithTag(C.Tag.appointment_summary_card).assertDoesNotExist()

    compose.runOnIdle { onOpenSummary = {} }
    compose.onNodeWithTag(C.Tag.appointment_summary_card).assertExists()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun summaryCard_andActions_fullyVisibleInLandscape() {
    compose.setContent {
      AppointmentDetailContent(
          AppointmentDetailUiState.Loaded(
              appointment,
              summaryCount = SummaryCount(14, SummaryCountPeriod.SINCE_LAST_APPOINTMENT),
          ),
          {},
          {},
          onEdit = {},
          onDelete = {},
          onOpenSummary = {},
      )
    }
    for (tag in
        listOf(
            C.Tag.appointment_summary_card,
            C.Tag.appointment_detail_edit_button,
            C.Tag.appointment_detail_delete_button,
        )) {
      compose.onNodeWithTag(C.Tag.appointment_detail_content).performScrollToNode(hasTestTag(tag))
      compose.onNodeWithTag(tag).assertIsFullyVisible()
    }
  }

  @Test
  fun titleOnThePageIsReadableInBothThemes() {
    var dark by mutableStateOf(false)
    var onSurface = Color.Unspecified
    var headline = TextStyle.Default
    compose.setContent {
      OncompanionTheme(darkTheme = dark) {
        onSurface = MaterialTheme.colorScheme.onSurface
        headline = MaterialTheme.typography.headlineMedium
        AppointmentDetailContent(AppointmentDetailUiState.Loaded(appointment), {}, {})
      }
    }
    for (theme in listOf(false, true)) {
      compose.runOnIdle { dark = theme }
      // The expected colors are read from the recomposed theme
      compose.waitForIdle()
      compose
          .onNodeWithText("Follow-up", useUnmergedTree = true)
          .assertTextStyle(headline, onSurface)
    }
  }
}
