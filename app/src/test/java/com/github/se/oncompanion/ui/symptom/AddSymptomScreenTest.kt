// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.SemanticsProperties.StateDescription
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.settings.DateFormatPreference
import com.github.se.oncompanion.model.settings.DeviceSettings
import com.github.se.oncompanion.model.settings.FakeSettingsRepository
import com.github.se.oncompanion.model.settings.TimeFormatPreference
import com.github.se.oncompanion.model.speech.FakeSpeechRecognizer
import com.github.se.oncompanion.model.symptom.FakeSymptomRepository
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.SMALL_LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.SMALL_PHONE
import com.github.se.oncompanion.ui.assertIsAboveKeyboard
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertOutsideTapDismisses
import com.github.se.oncompanion.ui.assertReadAsList
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.common.DateTimeFormats
import com.github.se.oncompanion.ui.common.LocalDateTimeFormats
import com.github.se.oncompanion.ui.common.SavePhase
import com.github.se.oncompanion.ui.showKeyboard
import com.github.se.oncompanion.ui.tapField
import com.github.se.oncompanion.ui.theme.AppAppearanceRoot
import com.github.se.oncompanion.ui.theme.AppAppearanceViewModel
import com.github.se.oncompanion.ui.waitForNoText
import com.github.se.oncompanion.ui.waitForText
import com.github.se.oncompanion.ui.yOf
import com.github.se.oncompanion.ui.yOfText
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of [AddSymptomScreen]. */
@RunWith(AndroidJUnit4::class)
class AddSymptomScreenTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()

  /** Monday 5 October 2026 at 14:00. */
  private val today = LocalDate.of(2026, 10, 5)
  private val now = today.atTime(14, 0)

  private val empty = AddSymptomUiState(now = now)
  private val filled =
      empty.copy(types = listOf(SymptomType.FATIGUE), strengthOf = SymptomType.FATIGUE)

  /** What the content reported, in order, e.g. `type=FATIGUE` or `save`. */
  private val events = mutableListOf<String>()

  private var uiState by mutableStateOf(empty)

  /** The patient a caregiver logs for, `null` for the patient's own form. */
  private var caregiverOf by mutableStateOf<String?>(null)

  private lateinit var backDispatcher: OnBackPressedDispatcher

  /** Shows AddSymptomContent like the real screen does: typing updates the state. */
  private fun setContent(state: AddSymptomUiState) {
    uiState = state
    composeTestRule.setContent {
      backDispatcher = LocalOnBackPressedDispatcherOwner.current!!.onBackPressedDispatcher
      // Stands for going back: only reached when the screen lets the system Back through
      BackHandler { events += "systemBack" }
      AddSymptomContent(
          uiState = uiState,
          onBack = { events += "back" },
          onToggleType = { events += "type=$it" },
          onSelectStrengthOf = {
            events += "strengthOf=$it"
            uiState = uiState.copy(strengthOf = it)
          },
          onStrengthChange = { strength ->
            events += "strength=$strength"
            uiState =
                uiState.copy(
                    strengths = uiState.strengths + (uiState.strengthOf!! to strength),
                    intensity = null,
                )
          },
          onClearStrength = { events += "clearStrength" },
          onDateChange = { events += "date=$it" },
          onTimeChange = { events += "time=$it" },
          onNotesChange = {
            events += "notes=$it"
            uiState = uiState.copy(notes = it)
          },
          onSave = { events += "save" },
          onErrorShown = {
            events += "errorShown"
            uiState = uiState.copy(error = null)
          },
          onRetry = { events += "retry" },
          onSpeak = { events += "speak" },
          onOtherNameChange = {
            events += "otherName=$it"
            uiState = uiState.copy(otherName = it)
          },
          caregiverOf = caregiverOf,
      )
    }
  }

  /** Shows [state] instead of what the content shows, and lets it recompose. */
  private fun show(state: AddSymptomUiState) {
    composeTestRule.runOnIdle { uiState = state }
  }

  private fun string(id: Int, vararg args: Any) = context.getString(id, *args)

  private fun node(tag: String) = composeTestRule.onNodeWithTag(tag)

  private fun scrolledTo(tag: String) = node(tag).performScrollTo()

  /** The text shown in the "When" field. */
  private fun assertWhen(text: String) {
    scrolledTo(C.Tag.symptom_add_when).assert(hasText(text))
  }

  /** A node TalkBack skips, as the text under the question repeats what the slider says. */
  private val hiddenFromTalkBack =
      SemanticsMatcher.keyIsDefined(SemanticsProperties.HideFromAccessibility)

  /** Taps the strength track [x] pixels from its left edge, as computed from its size. */
  private fun tapTrack(x: androidx.compose.ui.test.TouchInjectionScope.() -> Float) {
    scrolledTo(C.Tag.symptom_add_intensity_track).performTouchInput { click(Offset(x(), centerY)) }
  }

  // ----- States -----

  @Test
  fun outsideTapWorksWhileEditingAndChipsStillReceiveTaps() {
    setContent(editingForm)
    composeTestRule.assertOutsideTapDismisses(C.Tag.symptom_add_screen, C.Tag.symptom_add_notes)
    composeTestRule.onNodeWithTag(C.Tag.symptomAddType(SymptomType.NAUSEA.name)).tapField()
    composeTestRule.runOnIdle { assertTrue(events.contains("type=NAUSEA")) }
  }

  @Test
  fun outsideTapDismissesFocusAndKeepsDraft() {
    setContent(empty.copy(types = listOf(SymptomType.OTHER)))
    composeTestRule.assertOutsideTapDismisses(
        C.Tag.symptom_add_screen,
        C.Tag.symptom_add_other_name,
        C.Tag.symptom_add_notes,
    )
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscapeOutsideTapDismissesFocusAndKeepsDraft() {
    setContent(empty.copy(types = listOf(SymptomType.OTHER)))
    composeTestRule.showKeyboard(180)
    composeTestRule.assertOutsideTapDismisses(
        C.Tag.symptom_add_screen,
        C.Tag.symptom_add_other_name,
        C.Tag.symptom_add_notes,
    )
  }

  @Test
  fun emptyForm_showsEveryField_andSaveIsDisabled_untilASymptomIsPicked() {
    setContent(empty)

    SymptomType.entries.forEach { type ->
      scrolledTo(C.Tag.symptomAddType(type.name)).assertIsNotSelected()
    }
    // How strong a symptom is can only be said once one is picked
    node(C.Tag.symptom_add_strengths).assertDoesNotExist()
    assertWhen("${string(R.string.symptom_journal_today)} · 2:00 PM")
    composeTestRule.onNodeWithText(string(R.string.symptom_add_date_time_hint)).assertExists()
    composeTestRule.onNodeWithText(string(R.string.symptom_add_in_future)).assertDoesNotExist()
    node(C.Tag.symptom_add_other_name).assertDoesNotExist()
    node(C.Tag.symptom_add_save).assertIsNotEnabled()
    node(C.Tag.symptom_add_back).assertContentDescriptionEquals("Back").assertIsEnabled()

    // Picked symptoms are selected, and enable Save
    show(empty.copy(types = listOf(SymptomType.PAIN, SymptomType.FEVER)))
    scrolledTo(C.Tag.symptomAddType(SymptomType.PAIN.name)).assertIsSelected()
    scrolledTo(C.Tag.symptomAddType(SymptomType.FEVER.name)).assertIsSelected()
    scrolledTo(C.Tag.symptomAddType(SymptomType.NAUSEA.name)).assertIsNotSelected()
    node(C.Tag.symptom_add_save).assertIsEnabled()
  }

  @Test
  fun oneSymptom_asksHowStrongItIs_withoutChips_andShowsItsSeverity() {
    setContent(filled)

    // Before it's set, the slider says how to rate it and, to TalkBack, that rating is optional
    scrolledTo(C.Tag.symptom_add_intensity_value)
        .assertTextEquals(string(R.string.symptom_add_intensity_prompt))
        .assert(hiddenFromTalkBack)
    node(C.Tag.symptom_add_intensity)
        .assert(
            SemanticsMatcher.expectValue(StateDescription, "Optional rating from 1 to 10, not set")
        )
    node(C.Tag.symptom_add_intensity_clear).assertDoesNotExist()
    // Clear keeps its room unseen, and TalkBack doesn't offer it either
    composeTestRule
        .onNodeWithText(string(R.string.symptom_add_intensity_clear), useUnmergedTree = true)
        .assertDoesNotExist()
    composeTestRule.onNodeWithText("How strong is your fatigue? (optional)").assertExists()
    node(C.Tag.symptomAddStrengthChip(SymptomType.FATIGUE.name)).assertDoesNotExist()
    node(C.Tag.symptom_add_overall).assertDoesNotExist()

    // Once set, it says how severe it is, and offers to clear it
    show(filled.copy(strengths = mapOf(SymptomType.FATIGUE to 6)))
    scrolledTo(C.Tag.symptom_add_intensity_value)
        .assertTextEquals("6/10 · Moderate")
        .assert(hiddenFromTalkBack)
    node(C.Tag.symptom_add_intensity)
        .assert(SemanticsMatcher.expectValue(StateDescription, "6/10 · Moderate"))
    scrolledTo(C.Tag.symptom_add_intensity_clear).assertIsDisplayed()
  }

  @Test
  fun severalSymptoms_showAChipEach_withItsStrength_andTheQuestionOfTheSelectedOne() {
    setContent(
        empty.copy(
            types = listOf(SymptomType.NAUSEA, SymptomType.FATIGUE),
            strengths = mapOf(SymptomType.NAUSEA to 4),
            strengthOf = SymptomType.FATIGUE,
        )
    )

    scrolledTo(C.Tag.symptomAddStrengthChip(SymptomType.NAUSEA.name))
        .assert(hasText("Nausea · 4/10"))
        .assertIsNotSelected()
        // TalkBack reads the name, the strength and whether it is the one being set
        .assert(hasContentDescription("Nausea, intensity 4 out of 10"))
    scrolledTo(C.Tag.symptomAddStrengthChip(SymptomType.FATIGUE.name))
        .assert(hasText("Fatigue"))
        .assertIsSelected()
    composeTestRule.onNodeWithText("How strong is your fatigue? (optional)").assertExists()
    node(C.Tag.symptom_add_intensity_value)
        .assertTextEquals(string(R.string.symptom_add_intensity_prompt))

    node(C.Tag.symptomAddStrengthChip(SymptomType.NAUSEA.name)).performClick()

    assertEquals(listOf("strengthOf=NAUSEA"), events)
    composeTestRule.onNodeWithText("How strong is your nausea? (optional)").assertExists()
    node(C.Tag.symptom_add_intensity_value).assertTextEquals("4/10 · Moderate")
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_PHONE)
  fun settingStrengths_movesNeitherTheChipsNorTheSlider() {
    val types =
        listOf(
            SymptomType.FATIGUE,
            SymptomType.BREATHLESSNESS,
            SymptomType.SLEEP_PROBLEMS,
            SymptomType.HEADACHE,
        )
    setContent(empty.copy(types = types, strengthOf = SymptomType.FATIGUE))
    val chips = types.map { C.Tag.symptomAddStrengthChip(it.name) }
    scrolledTo(chips.first())
    fun bounds() = (chips + C.Tag.symptom_add_intensity).map { node(it).getBoundsInRoot() }
    val before = bounds()

    // The strongest strength makes the longest labels, e.g. "Fatigue · 10/10"
    types.forEach { type ->
      node(C.Tag.symptomAddStrengthChip(type.name)).performClick()
      node(C.Tag.symptom_add_intensity).performSemanticsAction(SemanticsActions.SetProgress) {
        it(10f)
      }
    }

    node(chips.first()).assert(hasText("Fatigue · 10/10"))
    assertEquals(before, bounds())
  }

  @Test
  fun aRenamedOther_isCalledByItsName_inTheChipAndTheQuestion() {
    setContent(
        empty.copy(
            types = listOf(SymptomType.PAIN, SymptomType.OTHER),
            otherName = "Hiccups",
            strengths = mapOf(SymptomType.OTHER to 2),
            strengthOf = SymptomType.OTHER,
        )
    )

    scrolledTo(C.Tag.symptomAddStrengthChip(SymptomType.OTHER.name))
        .assert(hasText("Hiccups · 2/10"))
    composeTestRule.onNodeWithText("How strong is your Hiccups? (optional)").assertExists()
  }

  @Test
  fun otherNotNamedYet_asksWhichSymptom_andHowStrongItIs_andCanBeSavedOnceNamed() {
    setContent(empty.copy(types = listOf(SymptomType.OTHER), strengthOf = SymptomType.OTHER))

    // Not "your other": it has no name yet (design: M3, "Check-in · Other, not named yet")
    composeTestRule.onNodeWithText("How strong is it? (optional)").assertExists()

    // One field: the placeholder asks, without a label or a helper text
    scrolledTo(C.Tag.symptom_add_other_name)
        .assert(hasText(string(R.string.symptom_add_other_name_placeholder)))
    node(C.Tag.symptom_add_save).assertIsNotEnabled()

    // Typing the name reports it, and a named Other can be saved
    scrolledTo(C.Tag.symptom_add_other_name).performTextInput("Hiccups")
    assertEquals(listOf("otherName=Hiccups"), events)
    node(C.Tag.symptom_add_save).assertIsEnabled()
  }

  @Test
  fun otherNamedAfterASymptomOfTheList_saysToPickIt_andSaveIsDisabled() {
    setContent(
        empty.copy(
            types = listOf(SymptomType.OTHER),
            otherName = "nausea",
            otherNameListedAs = SymptomType.NAUSEA,
        )
    )

    scrolledTo(C.Tag.symptom_add_other_name)
        .assert(
            hasText(
                string(R.string.symptom_add_other_name_listed, string(R.string.symptom_type_nausea))
            )
        )
    node(C.Tag.symptom_add_save).assertIsNotEnabled()
  }

  @Test
  fun aTimeInTheFuture_isFlagged_andSaveIsDisabled() {
    setContent(filled.copy(date = today, time = LocalTime.of(23, 0), isInFuture = true))

    scrolledTo(C.Tag.symptom_add_when).assert(hasText(string(R.string.symptom_add_in_future)))
    composeTestRule.onNodeWithText(string(R.string.symptom_add_date_time_hint)).assertDoesNotExist()
    node(C.Tag.symptom_add_save).assertIsNotEnabled()
  }

  @Test
  fun when_showsTheChosenDayAndTime_orNow_withTheNowHintOnlyForNow() {
    val yesterday = string(R.string.symptom_journal_yesterday)
    // The state → what "When" shows
    val cases =
        listOf(
            filled.copy(date = LocalDate.of(2026, 10, 3), time = LocalTime.of(8, 5)) to
                "Oct 3, 2026 · 8:05 AM",
            filled.copy(date = today.minusDays(1)) to "$yesterday · 2:00 PM",
            // A day of another year shows the year
            filled.copy(date = LocalDate.of(2025, 10, 4)) to "Oct 4, 2025 · 2:00 PM",
            // The time shown is when the form opened, however late it is now
            empty.copy(startedAt = today.atTime(9, 41).atZone(zone)) to
                "${string(R.string.symptom_journal_today)} · 9:41 AM",
            empty.copy(now = today.atTime(14, 3)) to
                "${string(R.string.symptom_journal_today)} · 2:00 PM",
        )
    setContent(empty)
    for ((state, shown) in cases) {
      show(state)
      assertWhen(shown)
      val hint = composeTestRule.onNodeWithText(string(R.string.symptom_add_date_time_hint))
      if (state.isNow) hint.assertExists() else hint.assertDoesNotExist()
    }
  }

  @Test
  fun savingOrSaved_disablesBack_andSaving_showsTheSpinner_andDisablesSave() {
    setContent(filled.copy(save = SavePhase.SAVING))

    node(C.Tag.symptom_add_saving).assertIsDisplayed()
    node(C.Tag.symptom_add_save).assertIsNotEnabled()
    node(C.Tag.symptom_add_back).assertIsNotEnabled()

    show(filled.copy(save = SavePhase.SAVED))
    node(C.Tag.symptom_add_back).assertIsNotEnabled()
  }

  @Test
  fun savingErrors_areShownOnce_eachWithItsMessage_namingThePatientForTheirCaregiver() {
    // Whose form, and the error → its message
    val cases =
        listOf(
            Triple(
                null,
                AddSymptomError.SAVE_FAILED,
                string(R.string.symptom_add_error_save_failed),
            ),
            Triple(
                null,
                AddSymptomError.NOT_SIGNED_IN,
                string(R.string.symptom_add_error_not_signed_in),
            ),
            Triple(
                "Alex",
                AddSymptomError.SAVE_FAILED,
                string(R.string.symptom_add_error_save_failed_for, "Alex"),
            ),
            Triple(
                "Alex",
                AddSymptomError.NOT_SIGNED_IN,
                string(R.string.symptom_add_error_not_signed_in_for, "Alex"),
            ),
        )
    setContent(filled)

    for ((patient, error, message) in cases) {
      composeTestRule.runOnIdle {
        caregiverOf = patient
        uiState = filled.copy(error = error)
      }
      composeTestRule.waitForText(message)
      composeTestRule.waitForNoText(message)
    }
    assertEquals(List(cases.size) { "errorShown" }, events)
  }

  @Test
  fun everyQuestion_namesThePatient_forTheirCaregiver_andSaysYouToThePatient() {
    setContent(filled)
    val patient =
        listOf(
            string(R.string.symptom_add_types),
            string(R.string.symptom_add_strength_question, "fatigue"),
            string(R.string.symptom_add_when),
            string(R.string.symptom_add_date_time_hint),
            string(R.string.symptom_add_notes_title),
        )
    val caregiver =
        listOf(
            string(R.string.symptom_add_types_for, "Alex"),
            string(R.string.symptom_add_strength_question_for, "Alex", "fatigue"),
            string(R.string.symptom_add_when_for, "Alex"),
            string(R.string.symptom_add_date_time_hint_for, "Alex"),
            string(R.string.symptom_add_notes_title_for, "Alex"),
        )
    val cases = listOf(null to (patient to caregiver), "Alex" to (caregiver to patient))

    for ((patientName, texts) in cases) {
      composeTestRule.runOnIdle { caregiverOf = patientName }
      val (shown, hidden) = texts
      shown.forEach { composeTestRule.onNodeWithText(it).assertExists() }
      hidden.forEach { composeTestRule.onNodeWithText(it).assertDoesNotExist() }
    }
  }

  @Test
  fun theSymptoms_sayAllThatApply_underTheQuestion_andAreReadAsOneList_forPatientAndCaregiver() {
    setContent(empty)
    val chips = SymptomType.entries.map { C.Tag.symptomAddType(it.name) }
    val hint = "Pick all that apply"

    for ((patientName, question) in
        listOf(null to "What are you feeling?", "Alex" to "What is Alex feeling?")) {
      composeTestRule.runOnIdle { caregiverOf = patientName }
      assertTrue(composeTestRule.yOfText(question) < composeTestRule.yOfText(hint))
      assertTrue(composeTestRule.yOfText(hint) < composeTestRule.yOf(C.Tag.symptom_add_types))
      composeTestRule.assertReadAsList(C.Tag.symptom_add_types, chips)
    }
  }

  @Test
  @Config(qualifiers = "fr")
  fun inFrench_theCaregiversQuestionsAndError_nameThePatient_andThePatientsDont() {
    setContent(filled.copy(error = AddSymptomError.SAVE_FAILED))
    // French puts a narrow no-break space before "?"
    val patient =
        listOf(
            "Que ressentez-vous ?",
            "Quelle est l’intensité de ce symptôme (fatigue) ? (facultatif)",
            "Décrivez comment vous vous sentez",
        )
    val caregiver =
        listOf(
            "Que ressent Alex ?",
            "Quelle est l’intensité de ce symptôme chez Alex (fatigue) ? (facultatif)",
            "Quand ces symptômes sont-ils apparus chez Alex ?",
            "Décrivez comment se sent Alex",
        )
    patient.forEach { composeTestRule.onNodeWithText(it).assertExists() }
    composeTestRule.onNodeWithText("Plusieurs choix possibles").assertExists()
    val patientError = "Impossible d’enregistrer vos symptômes. Veuillez réessayer."
    composeTestRule.waitForText(patientError)
    composeTestRule.waitForNoText(string(R.string.symptom_add_error_save_failed))

    composeTestRule.runOnIdle {
      caregiverOf = "Alex"
      uiState = filled.copy(error = AddSymptomError.SAVE_FAILED)
    }

    caregiver.forEach { composeTestRule.onNodeWithText(it).assertExists() }
    for (gone in
        listOf(
            string(R.string.symptom_add_types),
            string(R.string.symptom_add_strength_question, "fatigue"),
            string(R.string.symptom_add_notes_title),
        )) {
      composeTestRule.onNodeWithText(gone).assertDoesNotExist()
    }
    // The hint names no one: the same for the caregiver
    composeTestRule.onNodeWithText("Plusieurs choix possibles").assertExists()
    composeTestRule.waitForText(
        "Impossible d’enregistrer les symptômes de Alex. Veuillez réessayer."
    )
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "fr-" + SMALL_PHONE, fontScale = 2f)
  fun inFrenchAt200Percent_aLongNamesQuestions_sliderAndSave_canBeReachedOnASmallPhone() {
    val name = "Marie-Christine"
    caregiverOf = name
    setContent(filled)
    val width = composeTestRule.onRoot().getBoundsInRoot().right
    val questions =
        listOf(
            "Que ressent $name ?",
            "Quelle est l’intensité de ce symptôme chez $name (fatigue) ? (facultatif)",
            "Quand ces symptômes sont-ils apparus chez $name ?",
            "Décrivez comment se sent $name",
        )

    // Each question wraps inside the screen rather than running off its edge
    for (question in questions) {
      val shown = composeTestRule.onNodeWithText(question).performScrollTo().assertIsDisplayed()
      assertTrue(question, shown.getBoundsInRoot().right <= width)
    }
    scrolledTo(C.Tag.symptom_add_intensity).assertIsDisplayed()
    // Save stays pinned under the form
    node(C.Tag.symptom_add_save).assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "fr-" + SMALL_PHONE, fontScale = 2f)
  fun inFrenchAt200Percent_settingTheFirstStrength_doesntMoveTheSlider() {
    // The prompt takes more lines than a value here: its room is kept once a value is set
    setContent(filled)
    val slider = scrolledTo(C.Tag.symptom_add_intensity)
    val before = slider.getBoundsInRoot()

    slider.performSemanticsAction(SemanticsActions.SetProgress) { it(7f) }

    node(C.Tag.symptom_add_intensity_value).assertTextEquals("7/10 · Forte")
    assertEquals(before, node(C.Tag.symptom_add_intensity).getBoundsInRoot())
  }

  // ----- System Back -----

  @Test
  fun systemBack_leaves_whileFillingTheForm_butIsIgnored_whileSavingAndOnceSaved() {
    setContent(filled)

    for (save in SavePhase.entries) {
      show(filled.copy(save = save))
      composeTestRule.runOnIdle { backDispatcher.onBackPressed() }
    }

    assertEquals(listOf("systemBack"), events)
  }

  // ----- Events -----

  @Test
  fun eachControl_reportsWhatWasDone() {
    setContent(filled.copy(strengths = mapOf(SymptomType.FATIGUE to 4)))

    scrolledTo(C.Tag.symptomAddType(SymptomType.NAUSEA.name)).performClick()
    scrolledTo(C.Tag.symptom_add_intensity_clear).performClick()
    scrolledTo(C.Tag.symptom_add_notes).performTextInput("Hiccups")
    node(C.Tag.symptom_add_save).performClick()
    node(C.Tag.symptom_add_back).performClick()

    assertEquals(listOf("type=NAUSEA", "clearStrength", "notes=Hiccups", "save", "back"), events)
  }

  @Test
  fun movingTheSlider_reportsTheIntensity_evenFromNotSet() {
    // A screen reader sets 1 while it isn't set yet, then moves it
    setContent(filled)

    for ((strength, shown) in listOf(1 to "1/10 · Mild", 8 to "8/10 · Severe")) {
      scrolledTo(C.Tag.symptom_add_intensity).performSemanticsAction(SemanticsActions.SetProgress) {
        it(strength.toFloat())
      }
      node(C.Tag.symptom_add_intensity_value).assertTextEquals(shown)
    }

    assertEquals(listOf("strength=1", "strength=8"), events)
  }

  /**
   * Where the slider draws the stop of [intensity], on a track [width] pixels wide, or a point
   * between two stops for a fractional one.
   */
  private fun androidx.compose.ui.test.TouchInjectionScope.stopX(intensity: Float): Float {
    // Half the 24 dp round handle, stated here rather than read from the slider, so a change there
    // shows up as a tap on the wrong stop
    val inset = 12.dp.toPx()
    return inset + (intensity - 1) / 9f * (width - 2 * inset)
  }

  @Test
  fun tappingAStopWhileNotSet_setsThatStop() {
    setContent(filled)

    // The first, one in between, and the last
    for (stop in listOf(1, 4, 10)) {
      show(filled)
      tapTrack { stopX(stop.toFloat()) }
    }

    assertEquals(listOf("strength=1", "strength=4", "strength=10"), events)
  }

  @Test
  fun tappingBetweenTwoStopsWhileNotSet_setsTheCloserOne() {
    setContent(filled)

    // Just before and just after halfway, at both ends of the track, where a wrong inset moves
    // the stops the most
    val taps = listOf(1.45f to 1, 1.55f to 2, 9.45f to 9, 9.55f to 10)
    for ((between, _) in taps) {
      show(filled)
      tapTrack { stopX(between) }
    }

    assertEquals(taps.map { (_, closer) -> "strength=$closer" }, events)
  }

  @Test
  fun draggingFromNotSet_isFollowedByTheSlider() {
    setContent(filled)

    scrolledTo(C.Tag.symptom_add_intensity_track).performTouchInput {
      down(Offset(stopX(1f), centerY))
      moveTo(Offset(width / 2f, centerY))
      moveTo(Offset(width.toFloat(), centerY))
      up()
    }

    // The first touch sets 1, then the slider follows the finger to the end of the track (minus
    // the distance a drag needs to start)
    assertEquals("strength=1", events.first())
    val last = events.last().removePrefix("strength=").toInt()
    assertTrue("ended on $last", last >= 9)
  }

  @Test
  fun tappingWhen_picksTheDay_thenTheTime_startingOnTheChosenOnes() {
    // Opened at 2 PM and still open after midnight: the pickers start when the form opened
    setContent(filled.copy(now = today.plusDays(1).atTime(0, 3)))

    scrolledTo(C.Tag.symptom_add_when).performClick()
    node(C.Tag.symptom_add_date_picker).assertExists()
    node(C.Tag.symptom_add_picker_confirm).performClick()
    node(C.Tag.symptom_add_date_picker).assertDoesNotExist()
    node(C.Tag.symptom_add_time_picker).assertExists()
    node(C.Tag.symptom_add_picker_confirm).performClick()
    node(C.Tag.symptom_add_time_picker).assertDoesNotExist()

    // With a day and time chosen, the pickers start on them
    show(filled.copy(date = LocalDate.of(2026, 10, 3), time = LocalTime.of(8, 5)))
    scrolledTo(C.Tag.symptom_add_when).performClick()
    node(C.Tag.symptom_add_picker_confirm).performClick()
    node(C.Tag.symptom_add_picker_confirm).performClick()

    assertEquals(
        listOf("date=2026-10-05", "time=14:00", "date=2026-10-03", "time=08:05"),
        events,
    )
  }

  @Test
  fun savedFormatsChangeTheWhenLabelAndKeepPickerValues() {
    val date = LocalDate.of(2026, 10, 3)
    val time = LocalTime.of(14, 30)
    var clock by mutableStateOf(TimeFormatPreference.TWELVE_HOUR)
    composeTestRule.setContent {
      val formats =
          DateTimeFormats(Locale.US, "MMM d, y", true, DateFormatPreference.YEAR_MONTH_DAY, clock)
      CompositionLocalProvider(LocalDateTimeFormats provides formats) {
        WhenField(
            filled.copy(date = date, time = time),
            onDateChange = { events += "date=$it" },
            onTimeChange = { events += "time=$it" },
        )
      }
    }

    node(C.Tag.symptom_add_when).assert(hasText("2026-10-03 · 2:30 PM"))
    for (choice in
        TimeFormatPreference.entries.filter { it != TimeFormatPreference.FOLLOW_DEVICE }) {
      composeTestRule.runOnIdle { clock = choice }
      node(C.Tag.symptom_add_when).performClick()
      node(C.Tag.symptom_add_picker_confirm).performClick()
      node(C.Tag.symptom_add_picker_confirm).performClick()
    }
    node(C.Tag.symptom_add_when).assert(hasText("2026-10-03 · 14:30"))
    assertEquals(listOf("date=2026-10-03", "time=14:30", "date=2026-10-03", "time=14:30"), events)
  }

  @Test
  fun cancellingTheDay_reportsNothing_andCancellingTheTime_keepsTheConfirmedDay() {
    setContent(filled)

    scrolledTo(C.Tag.symptom_add_when).performClick()
    node(C.Tag.symptom_add_picker_cancel).performClick()
    assertTrue(events.isEmpty())
    node(C.Tag.symptom_add_date_picker).assertDoesNotExist()
    node(C.Tag.symptom_add_time_picker).assertDoesNotExist()

    scrolledTo(C.Tag.symptom_add_when).performClick()
    node(C.Tag.symptom_add_picker_confirm).performClick()
    node(C.Tag.symptom_add_picker_cancel).performClick()
    assertEquals(listOf("date=2026-10-05"), events)
    node(C.Tag.symptom_add_time_picker).assertDoesNotExist()
  }

  // ----- Time picker on short windows -----

  /** Opens the time step of the "When" pickers, past the day. */
  private fun openTimePicker() {
    scrolledTo(C.Tag.symptom_add_when).performClick()
    node(C.Tag.symptom_add_picker_confirm).performClick()
  }

  /** A number of the clock, which Material only labels for screen readers. */
  private fun clockNumber() = composeTestRule.onNodeWithContentDescription("1 o'clock")

  @Test
  fun portrait_timePicker_showsTheClock() {
    setContent(filled)

    openTimePicker()

    clockNumber().assertExists()
  }

  /** The time is typed instead of picked on a clock, entirely above the buttons. */
  private fun assertTimeIsTypedAboveTheButtons() {
    setContent(filled)

    openTimePicker()

    clockNumber().assertDoesNotExist()
    val picker = node(C.Tag.symptom_add_time_picker).assertIsDisplayed()
    picker.assertIsFullyVisible()
    val confirm = node(C.Tag.symptom_add_picker_confirm).assertIsDisplayed()
    assertTrue(
        picker.fetchSemanticsNode().boundsInRoot.bottom <=
            confirm.fetchSemanticsNode().boundsInRoot.top
    )
    composeTestRule
        .onNode(hasSetTextAction() and hasContentDescription("for minutes"), useUnmergedTree = true)
        .performTextReplacement("30")
    confirm.performClick()

    assertEquals(listOf("date=2026-10-05", "time=14:30"), events)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscape_timePicker_typesTheTime() = assertTimeIsTypedAboveTheButtons()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun smallLandscape_timePicker_typesTheTime() = assertTimeIsTypedAboveTheButtons()

  // ----- Editing a symptom -----

  /** Logged yesterday at 09:12. */
  private val logged =
      SymptomEntry(
          id = "s1",
          types = listOf(SymptomType.FATIGUE),
          intensity = 4,
          occurredAt =
              today.minusDays(1).atTime(9, 12).atZone(ZoneId.of("Europe/Zurich")).toInstant(),
          notes = "After lunch",
      )

  /** The form editing [logged], before any change. */
  private val editingForm =
      empty.copy(
          isEditing = true,
          edited = EditedSymptom(logged, today.minusDays(1), LocalTime.of(9, 12)),
          types = logged.types,
          intensity = logged.intensity,
          strengthOf = SymptomType.FATIGUE,
          date = today.minusDays(1),
          time = LocalTime.of(9, 12),
          notes = "After lunch",
      )

  @Test
  fun editing_whileLoading_showsTheSpinner_withoutTheFieldsOrSave() {
    setContent(empty.copy(isEditing = true, isLoading = true))

    composeTestRule.onNodeWithText(string(R.string.symptom_edit_title)).assertIsDisplayed()
    node(C.Tag.symptom_edit_loading).assertIsDisplayed()
    node(C.Tag.symptom_add_notes).assertDoesNotExist()
    node(C.Tag.symptom_add_save).assertDoesNotExist()
  }

  @Test
  fun editing_whenLoadingFailed_offersRetry() {
    setContent(empty.copy(isEditing = true, hasLoadError = true))

    node(C.Tag.symptom_edit_error).assertIsDisplayed()
    composeTestRule.onNodeWithText(string(R.string.symptom_edit_error_title)).assertIsDisplayed()
    // A Firestore error isn't a connection problem: offline, the cache is served instead
    composeTestRule.onNodeWithText(string(R.string.symptom_edit_error_hint)).assertIsDisplayed()
    composeTestRule.onNodeWithText(string(R.string.symptom_error_hint)).assertDoesNotExist()
    node(C.Tag.symptom_add_save).assertDoesNotExist()
    node(C.Tag.symptom_edit_retry).performClick()

    assertEquals(listOf("retry"), events)
  }

  @Test
  fun editing_aSymptomThatNoLongerExists_saysSo_withoutRetryOrSave() {
    setContent(empty.copy(isEditing = true, isNotFound = true))

    node(C.Tag.symptom_edit_not_found).assertIsDisplayed()
    composeTestRule
        .onNodeWithText(string(R.string.symptom_detail_not_found_title))
        .assertIsDisplayed()
    node(C.Tag.symptom_edit_retry).assertDoesNotExist()
    node(C.Tag.symptom_add_save).assertDoesNotExist()
  }

  @Test
  fun losingEditAccessWithKeyboardOpen_showsPermissionMessageInPortrait() {
    assertEditAccessFeedbackAfterTyping()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun losingEditAccessWithKeyboardOpen_showsPermissionMessageInLandscape() {
    assertEditAccessFeedbackAfterTyping()
  }

  private fun assertEditAccessFeedbackAfterTyping() {
    setContent(editingForm)
    typeNotesWithKeyboard(300)
    scrolledTo(C.Tag.symptom_add_notes).performTextInput("Unsaved notes")

    composeTestRule.runOnIdle { uiState = empty.copy(isEditing = true, isEditUnavailable = true) }

    node(C.Tag.symptom_edit_unavailable).assertIsDisplayed()
    composeTestRule
        .onNodeWithText(string(R.string.symptom_edit_unavailable_hint))
        .assertIsDisplayed()
    node(C.Tag.symptom_edit_not_found).assertDoesNotExist()
    node(C.Tag.symptom_add_notes).assertDoesNotExist()
    node(C.Tag.symptom_add_save).assertDoesNotExist()
    node(C.Tag.symptom_add_back).performClick()
    assertEquals("back", events.last())
  }

  @Test
  fun editing_showsWhatWasLogged_andSaveChangesIsDisabled_untilSomethingChanges() {
    setContent(editingForm)

    composeTestRule.onNodeWithText(string(R.string.symptom_edit_title)).assertIsDisplayed()
    scrolledTo(C.Tag.symptomAddType(SymptomType.FATIGUE.name)).assertIsSelected()
    // Logged before each symptom had its strength: its overall intensity is shown as it was
    scrolledTo(C.Tag.symptom_add_overall)
        .assertTextEquals(string(R.string.symptom_add_overall_from_before, 4))
    node(C.Tag.symptom_add_intensity_value)
        .assertTextEquals(string(R.string.symptom_add_intensity_prompt))
    assertWhen("${string(R.string.symptom_journal_yesterday)} · 9:12 AM")
    composeTestRule.onNodeWithText(string(R.string.symptom_add_date_time_hint)).assertDoesNotExist()
    scrolledTo(C.Tag.symptom_add_notes).assert(hasText("After lunch"))
    node(C.Tag.symptom_add_save)
        .assert(hasText(string(R.string.symptom_edit_save)))
        .assertIsNotEnabled()

    // The first strength replaces the overall intensity, which says so where it was
    assertTheFirstStrengthReplacesTheOverall_withoutMovingTheSlider()

    node(C.Tag.symptom_add_save).assertIsEnabled().performClick()
    assertEquals(listOf("strength=7", "save"), events)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_PHONE, fontScale = 2f)
  fun editing_largeText_replacingTheOverallKeepsTheSliderInPlace() {
    setContent(editingForm)
    assertTheFirstStrengthReplacesTheOverall_withoutMovingTheSlider()
  }

  /** Sets a first strength on [editingForm]: its overall says it is replaced, on as many lines. */
  private fun assertTheFirstStrengthReplacesTheOverall_withoutMovingTheSlider() {
    val slider = scrolledTo(C.Tag.symptom_add_intensity)
    val before = slider.getBoundsInRoot()
    slider.performSemanticsAction(SemanticsActions.SetProgress) { it(7f) }
    node(C.Tag.symptom_add_overall)
        .assertTextEquals(string(R.string.symptom_add_overall_replaced, 4))
    // The slider stays under the finger
    assertEquals(before, node(C.Tag.symptom_add_intensity).getBoundsInRoot())
  }

  // ----- Keyboard -----

  /** Puts the focus on the notes and opens a keyboard of [keyboardHeight] pixels. */
  private fun typeNotesWithKeyboard(keyboardHeight: Int) {
    // Focus without a tap: a tap can open the text handle, a window of its own
    scrolledTo(C.Tag.symptom_add_notes).requestFocus()
    composeTestRule.showKeyboard(keyboardHeight)
  }

  /** Save sits above the keyboard, and the notes being typed are in what is left above Save. */
  private fun assertNotesAndSaveAboveKeyboard(keyboardHeight: Int) {
    val save = node(C.Tag.symptom_add_save)
    save.assertIsDisplayed().assertIsAboveKeyboard(keyboardHeight)
    val saveTop = save.fetchSemanticsNode().boundsInRoot.top
    val notes = node(C.Tag.symptom_add_notes).assertIsDisplayed()
    assertTrue(notes.fetchSemanticsNode().boundsInRoot.bottom <= saveTop)
  }

  /** The whole notes field can be read above the keyboard, once scrolled to. */
  private fun assertWholeNotesAboveKeyboard(keyboardHeight: Int) {
    val notes = scrolledTo(C.Tag.symptom_add_notes)
    notes.assertIsDisplayed().assertIsFullyVisible()
    notes.assertIsAboveKeyboard(keyboardHeight)
  }

  /** The form when logging a symptom and when editing one. */
  private val loggingAndEditing = listOf(filled, editingForm)

  /** Shows each of [states] in turn, on one content: a test can only set its content once. */
  private fun forEachState(states: List<AddSymptomUiState>, check: (AddSymptomUiState) -> Unit) {
    setContent(states.first())
    states.forEach { state ->
      composeTestRule.runOnIdle { uiState = state }
      check(state)
    }
  }

  @Test
  fun keyboardOpenOnNotes_keepsNotesAndSaveAboveIt_whenLoggingAndEditing() {
    forEachState(loggingAndEditing) { state ->
      typeNotesWithKeyboard(600)

      assertNotesAndSaveAboveKeyboard(600)
      val save = if (state.isEditing) R.string.symptom_edit_save else R.string.symptom_add_save
      node(C.Tag.symptom_add_save).assert(hasText(string(save)))
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscape_keyboardOpenOnNotes_keepsTheWholeFieldVisible_whenLoggingAndEditing() {
    forEachState(loggingAndEditing) {
      typeNotesWithKeyboard(500)

      assertWholeNotesAboveKeyboard(500)
    }
  }

  /** Shows an unnamed Other, with the focus on its name and a [keyboardHeight] pixel keyboard. */
  private fun typeTheNameWithKeyboard(keyboardHeight: Int) {
    setContent(empty.copy(types = listOf(SymptomType.OTHER)))
    scrolledTo(C.Tag.symptom_add_other_name).requestFocus()
    composeTestRule.showKeyboard(keyboardHeight)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun keyboardOpenOnTheName_keepsItAndSaveAboveIt_inPortraitAndLandscape() {
    // Portrait here; landscape in the test below
    typeTheNameWithKeyboard(600)

    node(C.Tag.symptom_add_save).assertIsDisplayed().assertIsAboveKeyboard(600)
    node(C.Tag.symptom_add_other_name).assertIsDisplayed().assertIsAboveKeyboard(600)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscape_keyboardOpenOnTheName_keepsTheWholeFieldVisible() {
    typeTheNameWithKeyboard(500)

    val name = scrolledTo(C.Tag.symptom_add_other_name)
    name.assertIsDisplayed().assertIsFullyVisible()
    name.assertIsAboveKeyboard(500)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscape_keyboardOpen_saveAndBackCanBeScrolledTo() {
    setContent(filled)
    composeTestRule.showKeyboard(500)

    val save = scrolledTo(C.Tag.symptom_add_save)
    save.assertIsDisplayed().assertIsFullyVisible()
    save.assertIsAboveKeyboard(500)
    scrolledTo(C.Tag.symptom_add_back).assertIsDisplayed().assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscape_loadingErrorAndNotFound_keepTitleAndBackOnScreen_withoutSave() {
    val editing = empty.copy(isEditing = true)
    val withoutForm =
        listOf(
            editing.copy(isLoading = true),
            editing.copy(hasLoadError = true),
            editing.copy(isNotFound = true),
        )
    forEachState(withoutForm) {
      composeTestRule.onNodeWithText(string(R.string.symptom_edit_title)).assertIsFullyVisible()
      node(C.Tag.symptom_add_back).assertIsFullyVisible()
      node(C.Tag.symptom_add_save).assertDoesNotExist()
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun smallLandscape_loadError_retryCanBeScrolledTo_andTapped() {
    setContent(empty.copy(isEditing = true, hasLoadError = true))

    val retry = scrolledTo(C.Tag.symptom_edit_retry)
    retry.assertIsDisplayed().assertIsFullyVisible()
    retry.performClick()

    assertEquals(listOf("retry"), events)
  }

  // ----- Logging by voice -----

  @Test
  fun speakInstead_isOffered_onlyWhenThePhoneCanListen() {
    setContent(empty)
    for (canDictate in listOf(true, false)) {
      uiState = empty.copy(canDictate = canDictate)
      composeTestRule.waitForIdle()
      if (canDictate) {
        node(C.Tag.symptom_add_speak).performClick()
        assertEquals(listOf("speak"), events)
      } else {
        node(C.Tag.symptom_add_speak).assertDoesNotExist()
      }
    }
  }

  @Test
  fun aFormFilledByVoice_asksToCheckIt() {
    setContent(filled.copy(canDictate = true))
    node(C.Tag.symptom_add_drafted).assertDoesNotExist()

    uiState = filled.copy(canDictate = true, isDrafted = true)

    node(C.Tag.symptom_add_drafted).assertIsDisplayed()
    composeTestRule.onNodeWithText(string(R.string.symptom_voice_drafted)).assertIsDisplayed()
  }

  // ----- Screen with its ViewModel -----

  private val zone = ZoneId.of("Europe/Zurich")
  private val clock = Clock.fixed(now.atZone(zone).toInstant(), zone)

  /** Alice's symptoms, stamped with the test's [clock]. */
  private val repository = FakeSymptomRepository(clock = clock::instant)

  /** The form of the signed-in Alice, editing [symptomId] if given. */
  private fun viewModel(symptomId: String? = null) =
      AddSymptomViewModel(
          FakeAuthRepository(onSignIn = { AuthUser(uid = "alice") }).also {
            runBlocking { it.signInWithGoogle("token") }
          },
          repository,
          clock,
          symptomId = symptomId,
          speechRecognizer = FakeSpeechRecognizer(),
          symptomName = { context.getString(it.label) },
      )

  @Test
  fun screen_showsTheViewModelsTime_savesThePickedSymptoms_andLeaves() {
    val viewModel = viewModel()
    var savedCount = 0
    composeTestRule.setContent {
      AddSymptomScreen(viewModel = viewModel, onBack = {}, onSaved = { savedCount++ })
    }

    assertWhen("${string(R.string.symptom_journal_today)} · 2:00 PM")
    scrolledTo(C.Tag.symptomAddType(SymptomType.FATIGUE.name)).performClick()
    scrolledTo(C.Tag.symptom_add_intensity).performSemanticsAction(SemanticsActions.SetProgress) {
      it(7f)
    }
    node(C.Tag.symptom_add_save).performClick()
    composeTestRule.waitForIdle()

    assertEquals(1, savedCount)
    val entry = repository.symptoms("alice").single()
    assertEquals(listOf(SymptomType.FATIGUE), entry.types)
    assertEquals(mapOf(SymptomType.FATIGUE to 7), entry.strengths)
    assertEquals(clock.instant(), entry.occurredAt)
  }

  @Test
  fun screen_editing_loadsTheSymptom_savesTheChange_andLeaves() {
    repository.seed("alice", logged)
    val viewModel = viewModel(logged.id)
    val settings =
        FakeSettingsRepository(
            DeviceSettings(timeFormat = TimeFormatPreference.TWELVE_HOUR),
        )
    val app = AppAppearanceViewModel(settings)
    var savedCount = 0
    try {
      composeTestRule.setContent {
        AppAppearanceRoot(LocalActivity.current as ComponentActivity, app) {
          AddSymptomScreen(viewModel = viewModel, onBack = {}, onSaved = { savedCount++ })
        }
      }

      assertWhen("${string(R.string.symptom_journal_yesterday)} · 9:12 AM")
      node(C.Tag.symptom_add_save).assertIsNotEnabled()
      runBlocking { settings.setTimeFormat(TimeFormatPreference.TWENTY_FOUR_HOUR) }
      assertWhen("${string(R.string.symptom_journal_yesterday)} · 09:12")
      node(C.Tag.symptom_add_save).assertIsNotEnabled()

      scrolledTo(C.Tag.symptomAddType(SymptomType.PAIN.name)).performClick()
      node(C.Tag.symptom_add_save).performClick()
      composeTestRule.waitForIdle()

      assertEquals(1, savedCount)
      assertEquals(
          logged.copy(types = listOf(SymptomType.FATIGUE, SymptomType.PAIN)),
          repository.symptoms("alice").single(),
      )
    } finally {
      app.viewModelScope.cancel()
    }
  }

  @Test
  fun caregiver_titleSaysWhoseJournalGetsTheSymptom_orWhoseEntryIsEdited() {
    var shown by mutableStateOf(empty)
    // Without the callbacks a form can leave out
    composeTestRule.setContent {
      AddSymptomContent(
          uiState = shown,
          onBack = {},
          onToggleType = {},
          onSelectStrengthOf = {},
          onStrengthChange = {},
          onClearStrength = {},
          onDateChange = {},
          onTimeChange = {},
          onNotesChange = {},
          onSave = {},
          onErrorShown = {},
          caregiverOf = "Anne",
      )
    }

    composeTestRule.onNodeWithText("Log symptoms for Anne").assertIsDisplayed()
    shown = editingForm
    composeTestRule.onNodeWithText("Edit Anne's entry").assertIsDisplayed()
  }

  // ----- Large text -----

  /** At 200% text, each strength chip and the slider can be scrolled to and used. */
  private fun assertStrengthsReachableAtLargeText() {
    val types = listOf(SymptomType.SLEEP_PROBLEMS, SymptomType.BREATHLESSNESS, SymptomType.NAUSEA)
    setContent(empty.copy(types = types, strengthOf = SymptomType.NAUSEA))

    types.forEach { type ->
      scrolledTo(C.Tag.symptomAddStrengthChip(type.name)).assertIsDisplayed().performClick()
    }
    scrolledTo(C.Tag.symptom_add_intensity).assertIsDisplayed()
    scrolledTo(C.Tag.symptom_add_intensity_track).performTouchInput { click(center) }

    assertEquals(types.map { "strengthOf=$it" }, events.dropLast(1))
    assertTrue(events.last().startsWith("strength="))
    scrolledTo(C.Tag.symptomAddStrengthChip(SymptomType.NAUSEA.name))
        .assertIsSelected()
        .assert(hasText("Nausea · ", substring = true))
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_PHONE, fontScale = 2f)
  fun portrait_largeText_strengthsCanBeReachedAndSet() = assertStrengthsReachableAtLargeText()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE, fontScale = 2f)
  fun landscape_largeText_strengthsCanBeReachedAndSet() = assertStrengthsReachableAtLargeText()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscape_thePromptAndTheScale_areFullyVisible() {
    setContent(filled)

    scrolledTo(C.Tag.symptom_add_intensity_scale).assertIsFullyVisible()
    scrolledTo(C.Tag.symptom_add_intensity_value)
        .assertTextEquals(string(R.string.symptom_add_intensity_prompt))
        .assertIsFullyVisible()
  }

  // ----- Look (design: M2, "Log symptoms") -----
  // Native graphics, so texts have their real width (the default mode measures them almost 0 wide)

  /** The bounds of the first node showing [text], even in the unmerged tree. */
  private fun boundsOf(text: String) =
      composeTestRule.onNodeWithText(text, useUnmergedTree = true).getBoundsInRoot()

  /** The bounds of "1 · Mild", "Moderate" and "Severe ·\u00A010", then of the track over them. */
  private fun scaleBounds() =
      listOf("1 · Mild", "Moderate", "Severe ·\u00A010").map { boundsOf(it) } +
          node(C.Tag.symptom_add_intensity_track).getBoundsInRoot()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun pickingSymptoms_doesntMoveTheChips() {
    setContent(empty)
    fun chipBounds() =
        SymptomType.entries.map { node(C.Tag.symptomAddType(it.name)).getBoundsInRoot() }
    val unpicked = chipBounds()

    composeTestRule.runOnIdle { uiState = uiState.copy(types = SymptomType.entries.toList()) }

    assertEquals(unpicked, chipBounds())
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_PHONE)
  fun scrolledDown_unpickingTheLastSymptom_doesntMoveTheChips() {
    val other = SymptomType.OTHER
    setContent(empty.copy(types = listOf(other), strengthOf = other))
    // As far down as the last chip can still be tapped
    scrolledTo(C.Tag.symptom_add_notes)
    val chip = scrolledTo(C.Tag.symptomAddType(other.name))
    val before = chip.getBoundsInRoot()

    show(empty)

    assertEquals(before, chip.getBoundsInRoot())
    scrolledTo(C.Tag.symptom_add_notes).assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun intensityScale_isMildModerateSevere_acrossTheTrack_withOnlyItsEndsNumbered() {
    // The same set or not, so the scale reads the same before and after rating
    setContent(filled)
    for (state in listOf(filled, filled.copy(strengths = mapOf(SymptomType.FATIGUE to 6)))) {
      show(state)
      assertScaleAcrossTheTrack_withOnlyItsEndsNumbered()
    }
  }

  private fun assertScaleAcrossTheTrack_withOnlyItsEndsNumbered() {
    val (mild, moderate, severe, track) = scaleBounds()

    // Start, middle and end of the track, in this order
    assertEquals(track.left.value, mild.left.value, 0.5f)
    assertEquals(track.right.value, severe.right.value, 0.5f)
    val middle = track.left + track.width / 2
    assertEquals(middle.value, (moderate.left + moderate.width / 2).value, 0.5f)
    assertTrue(mild.right <= moderate.left && moderate.right <= severe.left)
    // The value above says what is picked: no number under the stops between the ends
    for (number in 2..9) {
      composeTestRule
          .onNode(hasText(number.toString()), useUnmergedTree = true)
          .assertDoesNotExist()
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w320dp-h640dp", fontScale = 2f)
  fun intensityScale_wordsDontOverlap_onANarrowPhoneAt200PercentFont() {
    setContent(filled)
    val (mild, moderate, severe, track) = scaleBounds()

    // In this order, and all within the track's width
    assertTrue(mild.right <= moderate.left && moderate.right <= severe.left)
    assertTrue(track.left <= mild.left && severe.right <= track.right)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun form_keeps16dpMargins_24dpBetweenGroups_andTheQuestionOverItsControl() {
    setContent(filled)
    val feeling = boundsOf(string(R.string.symptom_add_types))
    val hint = boundsOf(string(R.string.symptom_add_types_hint))
    val chip = node(C.Tag.symptomAddType("FATIGUE")).getBoundsInRoot()
    val severe = boundsOf("Severe ·\u00A010")
    val whenQuestion = boundsOf(string(R.string.symptom_add_when))

    assertEquals(16f, feeling.left.value, 0.5f)
    assertEquals(16f, chip.left.value, 0.5f)
    // A question is 8 dp over its control, its hint 2 dp under it, and a group is 24 dp under the
    // one before
    assertEquals(2f, (hint.top - feeling.bottom).value, 0.5f)
    assertEquals(8f, (chip.top - hint.bottom).value, 0.5f)
    assertEquals(24f, (whenQuestion.top - severe.bottom).value, 0.5f)
  }
}
