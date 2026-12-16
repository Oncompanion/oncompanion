// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.appointment

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.TextStyle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.appointment.*
import com.github.se.oncompanion.model.settings.DateFormatPreference
import com.github.se.oncompanion.model.settings.TimeFormatPreference
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.*
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.common.DateTimeFormats
import com.github.se.oncompanion.ui.common.LocalDateTimeFormats
import com.github.se.oncompanion.ui.common.SavePhase
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import java.time.*
import java.util.Locale
import kotlinx.coroutines.test.runTest
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Form states and confirmed manual appointment creation. */
@RunWith(AndroidJUnit4::class)
class AppointmentFormScreenTest {
  @get:Rule val compose = createComposeRule()
  private val context: Context = ApplicationProvider.getApplicationContext()

  /** The error of a text longer than [limit] characters. */
  private fun limitMessage(limit: Int) =
      context.resources.getQuantityString(R.plurals.appointment_text_limit, limit, limit)

  private val day = LocalDate.of(2026, 10, 15)
  private val zone = ZoneId.of("Europe/Zurich")

  private fun state() = AppointmentFormUiState(day, zone)

  private fun show(
      initial: AppointmentFormUiState,
      saved: () -> Unit = {},
      back: () -> Unit = {},
      dateChanged: (LocalDate) -> Unit = {},
      timeChanged: (LocalTime) -> Unit = {},
      typeChanged: (AppointmentType) -> Unit = {},
      caregiverOf: String? = null,
      offsetChanged: (ZoneOffset) -> Unit = {},
  ) {
    compose.setContent {
      AppointmentFormContent(
          initial,
          {},
          dateChanged,
          timeChanged,
          {},
          typeChanged,
          {},
          offsetChanged,
          saved,
          {},
          back,
          caregiverOf = caregiverOf,
      )
    }
  }

  private fun checkOutsideTap(keyboardHeight: Int? = null) {
    val model =
        AppointmentFormViewModel(
            initialDate = day,
            repository = FakeAppointmentRepository(),
            authRepository =
                FakeAuthRepository().apply {
                  kotlinx.coroutines.runBlocking { signInWithGoogle("patient") }
                },
        )
    compose.setContent { AppointmentFormScreen(model, {}, {}) }
    keyboardHeight?.let { compose.showKeyboard(it) }
    compose.assertOutsideTapDismisses(
        C.Tag.appointment_screen,
        C.Tag.appointment_title,
        C.Tag.appointment_location,
    )
  }

  @Test fun outsideTapDismissesFocusAndKeepsDraft() = checkOutsideTap()

  @Test
  fun outsideTapWorksWhileEditingAndDatePickerStillOpens() {
    var draft by mutableStateOf(state().copy(isEditing = true))
    compose.setContent {
      AppointmentFormContent(
          draft,
          { draft = draft.copy(title = it) },
          {},
          {},
          { draft = draft.copy(location = it) },
          {},
          {},
          {},
          {},
          {},
          {},
      )
    }
    compose.assertOutsideTapDismisses(
        C.Tag.appointment_screen,
        C.Tag.appointment_title,
        C.Tag.appointment_location,
    )
    compose.onNodeWithTag(C.Tag.appointment_date).tapField()
    compose.onNodeWithTag(C.Tag.appointment_confirm).assertIsDisplayed()
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscapeOutsideTapDismissesFocusAndKeepsDraft() = checkOutsideTap(180)

  @Test
  @Config(qualifiers = "fr-rCH")
  fun dateFieldUsesFrenchEvenWithAnEnglishFormattingDefault() {
    val previous = Locale.getDefault(Locale.Category.FORMAT)
    Locale.setDefault(Locale.Category.FORMAT, Locale.ENGLISH)
    try {
      show(state())
      compose.onNodeWithTag(C.Tag.appointment_date).assertTextContains("15 oct. 2026")
    } finally {
      Locale.setDefault(Locale.Category.FORMAT, previous)
    }
  }

  /** Incomplete forms show their fields and cannot save. */
  @Test
  fun emptyFormShowsRequiredFieldsAndDisabledSave() {
    show(state())
    compose.onNodeWithTag(C.Tag.appointment_title).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.appointment_date).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.appointment_time).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.appointment_notes).performScrollTo().assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.appointment_save).assertIsNotEnabled()
  }

  /** Valid forms dispatch Save and Back to their owners. */
  @Test
  fun filledFormAllowsSaveAndBack() {
    var saves = 0
    var backs = 0
    show(state().copy(title = "Visit", time = LocalTime.NOON), { saves++ }, { backs++ })
    compose.onNodeWithTag(C.Tag.appointment_save).assertIsEnabled().performClick()
    compose.onNodeWithTag(C.Tag.appointment_back).performClick()
    assertEquals(1, saves)
    assertEquals(1, backs)
  }

  /** Saving freezes input and displays progress instead of accepting another write. */
  @Test
  fun savingDisablesInputsAndShowsProgress() {
    show(state().copy(title = "Visit", time = LocalTime.NOON, save = SavePhase.SAVING))
    compose.onNodeWithTag(C.Tag.appointment_title).assertIsNotEnabled()
    compose.onNodeWithTag(C.Tag.appointment_save).assertIsNotEnabled()
    compose.onNodeWithTag(C.Tag.appointment_saving).assertIsDisplayed()
  }

  /** Once saved, the form stays frozen without progress while the screen leaves. */
  @Test
  fun savedKeepsInputsDisabledWithoutProgress() {
    show(state().copy(title = "Visit", time = LocalTime.NOON, save = SavePhase.SAVED))
    compose.onNodeWithTag(C.Tag.appointment_title).assertIsNotEnabled()
    compose.onNodeWithTag(C.Tag.appointment_save).assertIsNotEnabled()
    compose.onNodeWithTag(C.Tag.appointment_saving).assertDoesNotExist()
  }

  /** Storage errors are distinguished from connectivity and leave the entered draft visible. */
  @Test
  fun saveErrorKeepsDraftAndShowsMessage() {
    show(
        state()
            .copy(title = "Visit", time = LocalTime.NOON, error = AppointmentFormError.SAVE_FAILED)
    )
    compose.onNodeWithText("Couldn't save your appointment. Please try again.").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.appointment_title).assertTextContains("Visit")
  }

  /** Overlong manual locations remain visible with an explanation. */
  @Test
  fun invalidLocationShowsItsLimitAndPreventsSave() {
    show(state().copy(title = "Visit", time = LocalTime.NOON, location = "a".repeat(201)))
    compose.onNodeWithText("Use at most 200 characters").performScrollTo().assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.appointment_save).assertIsNotEnabled()
  }

  /** Overlong title/notes explain their limits and keep Save disabled until corrected. */
  @Test
  fun titleAndNotesLengthErrorsClearAfterCorrection() {
    var draft by mutableStateOf(state().copy(title = "Visit", time = LocalTime.NOON))
    compose.setContent {
      AppointmentFormContent(
          state = draft,
          onTitleChange = { draft = draft.copy(title = it) },
          onDateChange = {},
          onTimeChange = {},
          onLocationChange = {},
          onTypeChange = {},
          onNotesChange = { draft = draft.copy(notes = it) },
          onOffsetChange = {},
          onSave = {},
          onErrorShown = {},
          onBack = {},
      )
    }
    for ((tag, limit, corrected) in
        listOf(
            Triple(C.Tag.appointment_title, Appointment.MAX_TITLE_LENGTH, "Follow-up"),
            Triple(C.Tag.appointment_notes, Appointment.MAX_NOTES_LENGTH, "Bring documents"),
        )) {
      val field = compose.onNodeWithTag(tag)
      field.performScrollTo().performTextReplacement("x".repeat(limit + 1))
      compose.onNodeWithText("Use at most $limit characters").performScrollTo().assertIsDisplayed()
      compose.onNodeWithTag(C.Tag.appointment_save).assertIsNotEnabled()
      field.performScrollTo().performTextReplacement(corrected)
      field.assertTextContains(corrected)
      compose.onNodeWithText(limitMessage(limit)).assertDoesNotExist()
      compose.onNodeWithTag(C.Tag.appointment_save).assertIsEnabled()
    }
    compose.runOnIdle {
      assertEquals("Follow-up", draft.title)
      assertEquals("Bring documents", draft.notes)
      assertEquals(LocalTime.NOON, draft.time)
    }
  }

  /** Padding around stored-limit text does not show a contradictory error. */
  @Test
  fun trimmedLimitsKeepSaveEnabledWithoutLengthErrors() {
    show(
        state()
            .copy(
                title = " " + "t".repeat(100) + " ",
                time = LocalTime.NOON,
                location = " " + "l".repeat(200) + " ",
                notes = " " + "n".repeat(1000) + " ",
            )
    )
    compose.onNodeWithTag(C.Tag.appointment_save).assertIsEnabled()
    for (limit in listOf(100, 200, 1000)) compose
        .onNodeWithText(limitMessage(limit))
        .assertDoesNotExist()
  }

  /** Limit messages select the correct English singular and plural forms. */
  @Test
  fun characterLimitMessagesUsePluralResources() {
    compose.setContent {
      androidx.compose.material3.Text(
          androidx.compose.ui.res.pluralStringResource(
              com.github.se.oncompanion.R.plurals.appointment_text_limit,
              1,
              1,
          )
      )
      androidx.compose.material3.Text(
          androidx.compose.ui.res.pluralStringResource(
              com.github.se.oncompanion.R.plurals.appointment_text_limit,
              2,
              2,
          )
      )
    }
    compose.onNodeWithText("Use at most 1 character").assertExists()
    compose.onNodeWithText("Use at most 2 characters").assertExists()
  }

  /** The real Screen records optional location text only after confirmation. */
  @Test
  fun realScreenSavesManualLocationOnce() {
    val auth = FakeAuthRepository()
    runTest { auth.signInWithGoogle("patient") }
    val repo = FakeAppointmentRepository()
    val vm = AppointmentFormViewModel(day, zone, repo, auth)
    var saves = 0
    compose.setContent { AppointmentFormScreen(vm, {}, { saves++ }) }
    compose.onNodeWithTag(C.Tag.appointment_title).performTextInput("Consultation")
    compose.runOnIdle { vm.onTimeChange(LocalTime.of(10, 30)) }
    compose.onNodeWithTag(C.Tag.appointment_location).performScrollTo().performTextInput("Room 12")
    compose.onNodeWithTag(C.Tag.appointment_save).performClick()
    compose.waitForIdle()
    assertEquals("Room 12", repo.appointments("uid-patient").single().location)
    assertEquals(1, saves)
    compose.runOnIdle { vm.save() }
    compose.waitForIdle()
    assertEquals(1, saves)
  }

  @Test
  @Config(qualifiers = "en-rUS")
  fun savedFormatsChangeTheFieldsAndPickerButKeepTheSubmittedInstant() {
    val auth = FakeAuthRepository()
    runTest { auth.signInWithGoogle("patient") }
    val repo = FakeAppointmentRepository()
    val cases =
        listOf(
            TimeFormatPreference.TWELVE_HOUR to "2:30 PM",
            TimeFormatPreference.TWENTY_FOUR_HOUR to "14:30",
        )
    val forms = cases.map {
      AppointmentFormViewModel(day, zone, repo, auth).apply {
        onTitleChange("Consultation")
        onTimeChange(LocalTime.of(14, 30))
      }
    }
    var formIndex by mutableIntStateOf(0)
    var clockMode by mutableIntStateOf(0)
    compose.setContent {
      val formats =
          DateTimeFormats(
              Locale.US,
              "MMM d, y",
              true,
              DateFormatPreference.YEAR_MONTH_DAY,
              cases[clockMode].first,
          )
      key(formIndex) {
        CompositionLocalProvider(LocalDateTimeFormats provides formats) {
          AppointmentFormScreen(forms[formIndex], {}, {})
        }
      }
    }

    for ((index, entry) in cases.withIndex()) {
      compose.runOnIdle {
        formIndex = index
        clockMode = index
      }
      compose.onNodeWithTag(C.Tag.appointment_date).assertTextContains("2026-10-15")
      compose.onNodeWithTag(C.Tag.appointment_time).assertTextContains(entry.second).performClick()
      val period = compose.onNodeWithContentDescription("Select AM or PM", useUnmergedTree = true)
      if (entry.first == TimeFormatPreference.TWELVE_HOUR) period.assertExists()
      else period.assertDoesNotExist()
      // The phone can change its clock mode while the app is in the background.
      compose.runOnIdle { clockMode = 1 - index }
      if (entry.first == TimeFormatPreference.TWELVE_HOUR) period.assertDoesNotExist()
      else period.assertExists()
      val displayedHour = if (index == 0) "14" else "02"
      compose
          .onNode(hasSetTextAction() and hasText(displayedHour), useUnmergedTree = true)
          .assertExists()
      compose.onNodeWithTag(C.Tag.appointment_confirm).performClick()
      compose.onNodeWithTag(C.Tag.appointment_time).assertTextContains(cases[1 - index].second)
      compose.onNodeWithTag(C.Tag.appointment_save).performScrollTo().performClick()
      compose.waitForIdle()
    }
    assertEquals(
        List(2) { Instant.parse("2026-10-15T12:30:00Z") },
        repo.appointments("uid-patient").map { it.scheduledAt },
    )
  }

  /** Picker cancellation does not save and both dialogs expose confirmation. */
  @Test
  fun dateAndTimePickersCanConfirmAndCancel() {
    val dates = mutableListOf<LocalDate>()
    val times = mutableListOf<LocalTime>()
    show(
        state().copy(time = LocalTime.of(9, 15)),
        dateChanged = { dates.add(it) },
        timeChanged = { times.add(it) },
    )
    for (tag in listOf(C.Tag.appointment_date, C.Tag.appointment_time)) {
      compose.onNodeWithTag(tag).performScrollTo().performClick()
      compose.onNodeWithTag(C.Tag.appointment_cancel).performClick()
      assertTrue(dates.isEmpty())
      assertTrue(times.isEmpty())
    }
    for (tag in listOf(C.Tag.appointment_date, C.Tag.appointment_time)) {
      compose.onNodeWithTag(tag).performClick()
      compose.onNodeWithTag(C.Tag.appointment_confirm).performClick()
    }
    assertEquals(listOf(day), dates)
    assertEquals(listOf(LocalTime.of(9, 15)), times)
  }

  /** Categories are all available, without changing appointment instructions. */
  @Test
  fun allCategoryChoicesCanBeSelected() {
    val selected = mutableListOf<AppointmentType>()
    show(state(), typeChanged = { selected.add(it) })
    AppointmentType.entries.forEach {
      compose.onNodeWithTag(C.Tag.appointmentType(it.name)).performScrollTo().performClick()
    }
    assertEquals(AppointmentType.entries, selected)
  }

  /** Only one type can be chosen, so screen readers hear radio buttons, not checkboxes. */
  @Test
  fun typeChips_areRadioButtons() {
    show(state())
    AppointmentType.entries.forEach {
      compose
          .onNodeWithTag(C.Tag.appointmentType(it.name))
          .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton))
    }
  }

  /** Nonexistent and repeated local times show why the form cannot yet save. */
  @Test
  fun clockGapShowsCorrectionMessage() {
    show(
        state().copy(title = "Visit", date = LocalDate.of(2026, 3, 29), time = LocalTime.of(2, 30))
    )
    compose
        .onNodeWithText("This time does not exist on this date. Choose another time.")
        .performScrollTo()
        .assertIsDisplayed()
  }

  /** Each repeated-time occurrence is an explicit choice. */
  @Test
  fun repeatedTimeShowsBothOffsets() {
    val selected = mutableListOf<ZoneOffset>()
    show(
        state()
            .copy(title = "Visit", date = LocalDate.of(2026, 10, 25), time = LocalTime.of(2, 30)),
        offsetChanged = { selected.add(it) },
    )
    compose.onNodeWithText("UTC +02:00").performScrollTo().performClick()
    compose.runOnIdle { assertEquals(listOf(ZoneOffset.ofHours(2)), selected) }
    compose.onNodeWithText("UTC +01:00").performScrollTo().performClick()
    compose.runOnIdle {
      assertEquals(listOf(ZoneOffset.ofHours(2), ZoneOffset.ofHours(1)), selected)
    }
  }

  /** Compact windows keep both header and Save reachable by scrolling. */
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @org.robolectric.annotation.Config(qualifiers = "w640dp-h360dp")
  fun compactWindowAllowsScrollingBetweenBackAndSave() {
    show(state().copy(title = "Visit", time = LocalTime.NOON))
    compose.onNodeWithTag(C.Tag.appointment_save).performScrollTo().assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.appointment_back).performScrollTo().assertIsDisplayed()
  }

  /** A missing title is explained after editing, instead of only coloring its outline. */
  @Test
  fun missingTitleShowsSpecificError() {
    show(state().copy(titleTouched = true))
    compose.onNodeWithText("Please enter a title").assertIsDisplayed()
  }

  /**
   * Default Firebase dependencies fail gracefully before Firebase is initialized in Robolectric.
   */
  @Test
  fun defaultViewModelCanShowFormWithoutFirebaseInitialization() {
    val vm = AppointmentFormViewModel(day)
    compose.setContent { AppointmentFormScreen(vm, {}, {}) }
    compose.onNodeWithTag(C.Tag.appointment_title).performTextInput("Visit")
    compose.runOnIdle {
      vm.onTimeChange(LocalTime.NOON)
      vm.save()
    }
    compose.onNodeWithText("Sign in again to save your appointment.").assertIsDisplayed()
  }

  /** Portrait scrolling keeps the fields above the reported keyboard, with Save pinned above it. */
  @Test
  fun fieldsAndSaveRemainAbovePortraitKeyboard() {
    show(state().copy(title = "Visit", time = LocalTime.NOON))
    compose.showKeyboard(700)
    compose.onNodeWithTag(C.Tag.appointment_reminder).performScrollTo().assertIsAboveKeyboard(700)
    compose.onNodeWithTag(C.Tag.appointment_location).performScrollTo().assertIsAboveKeyboard(700)
    compose.onNodeWithTag(C.Tag.appointment_save).assertIsAboveKeyboard(700)
  }

  /** A small landscape viewport keeps the field and Save fully visible through scrolling. */
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @org.robolectric.annotation.Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun smallLandscapeKeyboardKeepsFieldsAndSaveReachable() {
    // A caregiver's form has the longest title
    show(state().copy(title = "Visit", time = LocalTime.NOON), caregiverOf = "Anne")
    compose.onNodeWithText("Add an appointment for Anne").assertIsDisplayed()
    compose.showKeyboard(280)
    compose.onNodeWithTag(C.Tag.appointment_reminder).performScrollTo().assertIsAboveKeyboard(280)
    compose.onNodeWithTag(C.Tag.appointment_location).performScrollTo().apply {
      assertIsAboveKeyboard(280)
      assertIsFullyVisible()
    }
    compose.onNodeWithTag(C.Tag.appointment_save).performScrollTo().apply {
      assertIsAboveKeyboard(280)
      assertIsFullyVisible()
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscapeKeepsCloseAndSaveFullyVisible() {
    show(state().copy(title = "Visit", time = LocalTime.NOON))
    compose.onNodeWithTag(C.Tag.appointment_back).performScrollTo().assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.appointment_save).performScrollTo().assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun timeDialogActionsFitASmallLandscapePhone() {
    show(state().copy(time = LocalTime.of(9, 15)))
    compose.onNodeWithTag(C.Tag.appointment_time).performScrollTo().performClick()
    compose.onNodeWithTag(C.Tag.appointment_confirm).assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.appointment_cancel).assertIsFullyVisible()
  }

  /** A caregiver's form says whose planning the appointment goes in. */
  @Test
  fun caregiversFormSaysWhosePlanningItIs() {
    show(state(), caregiverOf = "Anne")
    compose.onNodeWithText("Add an appointment for Anne").assertIsDisplayed()
    compose.onNodeWithText(context.getString(R.string.appointment_add)).assertDoesNotExist()
  }

  @Test
  fun loadFailureOnThePageIsReadableInBothThemes() {
    var dark by mutableStateOf(false)
    var onSurface = Color.Unspecified
    var body = TextStyle.Default
    compose.setContent {
      OncompanionTheme(darkTheme = dark) {
        onSurface = MaterialTheme.colorScheme.onSurface
        body = MaterialTheme.typography.bodyLarge
        AppointmentFormContent(
            state().copy(load = AppointmentFormLoad.FAILED),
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
        )
      }
    }
    for (theme in listOf(false, true)) {
      compose.runOnIdle { dark = theme }
      // The expected colors are read from the recomposed theme
      compose.waitForIdle()
      compose
          .onNodeWithText(
              "Couldn't load your appointment. Please try again.",
              useUnmergedTree = true,
          )
          .assertTextStyle(body, onSurface)
    }
  }
}
