// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.symptom.SymptomDraft
import com.github.se.oncompanion.model.speech.SpeechError
import com.github.se.oncompanion.model.speech.SpeechLanguage
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.SMALL_LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.SMALL_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.textLayout
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of [VoiceSymptomContent]. */
@RunWith(AndroidJUnit4::class)
class VoiceSymptomContentTest {

  @get:Rule val compose = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val today = LocalDate.of(2026, 10, 5)
  private val said = "Tired and a bit nauseous since yesterday at 9, maybe 5 out of 10"
  private val draft =
      SymptomDraft(
          types = listOf(SymptomType.FATIGUE, SymptomType.NAUSEA),
          date = today.minusDays(1),
          time = LocalTime.of(9, 0),
          notes = said,
      )

  /** What the screen reported, in order: `close`, `allow`, `settings`, `done`, `startOver`. */
  private val events = mutableListOf<String>()
  private var voice by mutableStateOf<VoiceUiState>(VoiceUiState.Listening())
  /** The patient a caregiver logs for; `null` for the user's own journal. */
  private var caregiverOf by mutableStateOf<String?>(null)

  private fun show(state: VoiceUiState) {
    voice = state
    compose.setContent {
      VoiceSymptomContent(
          voice = voice,
          today = today,
          onClose = { events += "close" },
          onAllowMicrophone = { events += "allow" },
          onOpenSettings = { events += "settings" },
          onDone = { events += "done" },
          onStartOver = { events += "startOver" },
          onDownloadForOffline = { events += "download" },
          onNotNow = { events += "notNow" },
          caregiverOf = caregiverOf,
      )
    }
  }

  private fun string(id: Int, vararg args: Any) = context.getString(id, *args)

  private fun node(tag: String) = compose.onNodeWithTag(tag)

  /** What a state shows: its headline, its text, and its buttons (tag → what tapping reports). */
  private data class Case(
      val state: VoiceUiState,
      val headline: Int,
      val text: Int?,
      val buttons: Map<String, String>,
  )

  private val typeInstead = C.Tag.symptom_voice_type_instead to "close"
  private val cases =
      listOf(
          Case(
              VoiceUiState.ExplainingMicrophone,
              R.string.symptom_voice_why_title,
              R.string.symptom_voice_why_message,
              mapOf(C.Tag.symptom_voice_allow to "allow", typeInstead),
          ),
          Case(
              VoiceUiState.MicrophoneRefused,
              R.string.symptom_voice_refused_title,
              R.string.symptom_voice_refused_message,
              mapOf(C.Tag.symptom_voice_open_settings to "settings", typeInstead),
          ),
          // Declining still listens, so it replaces Type instead; close stays the way back
          Case(
              VoiceUiState.OfferingOffline(SpeechLanguage.ENGLISH),
              R.string.symptom_voice_offline_offer_title,
              null,
              mapOf(
                  C.Tag.symptom_voice_download to "download",
                  C.Tag.symptom_voice_not_now to "notNow",
              ),
          ),
          Case(
              VoiceUiState.Listening(),
              R.string.symptom_voice_listening,
              R.string.symptom_voice_hint,
              mapOf(C.Tag.symptom_voice_done to "done", typeInstead),
          ),
          Case(
              VoiceUiState.Heard(said, draft),
              R.string.symptom_voice_heard,
              null,
              mapOf(
                  C.Tag.symptom_voice_done to "done",
                  C.Tag.symptom_voice_start_over to "startOver",
                  typeInstead,
              ),
          ),
          // Nothing heard: try again
          Case(
              VoiceUiState.Failed(SpeechError.NO_SPEECH),
              R.string.symptom_voice_no_speech_title,
              R.string.symptom_voice_no_speech_message,
              mapOf(C.Tag.symptom_voice_try_again to "startOver", typeInstead),
          ),
          // A busy or failing recognizer, though the patient may have spoken: try again
          Case(
              VoiceUiState.Failed(SpeechError.BUSY),
              R.string.symptom_voice_failed_title,
              R.string.symptom_voice_failed_message,
              mapOf(C.Tag.symptom_voice_try_again to "startOver", typeInstead),
          ),
          Case(
              VoiceUiState.Failed(SpeechError.FAILED),
              R.string.symptom_voice_failed_title,
              R.string.symptom_voice_failed_message,
              mapOf(C.Tag.symptom_voice_try_again to "startOver", typeInstead),
          ),
          Case(
              VoiceUiState.Failed(SpeechError.NEEDS_CONNECTION),
              R.string.symptom_voice_offline_title,
              R.string.symptom_voice_offline_message,
              mapOf(C.Tag.symptom_voice_try_again to "startOver", typeInstead),
          ),
          // The phone can't listen here: typing is all that's left
          Case(
              VoiceUiState.Failed(SpeechError.LANGUAGE_UNAVAILABLE),
              R.string.symptom_voice_unavailable_title,
              R.string.symptom_voice_unavailable_message,
              mapOf(typeInstead),
          ),
          Case(
              VoiceUiState.Failed(SpeechError.UNAVAILABLE),
              R.string.symptom_voice_unavailable_title,
              R.string.symptom_voice_unavailable_message,
              mapOf(typeInstead),
          ),
      )

  private val allButtons =
      listOf(
          C.Tag.symptom_voice_allow,
          C.Tag.symptom_voice_open_settings,
          C.Tag.symptom_voice_done,
          C.Tag.symptom_voice_start_over,
          C.Tag.symptom_voice_try_again,
          C.Tag.symptom_voice_type_instead,
          C.Tag.symptom_voice_download,
          C.Tag.symptom_voice_not_now,
      )

  @Test
  fun eachState_saysWhatIsHappening_andOffersItsButtons() {
    show(VoiceUiState.Listening())
    for (case in cases) {
      voice = case.state
      compose.waitForIdle()
      val name = case.state.toString()
      node(C.Tag.symptom_voice_headline).assertTextEquals(string(case.headline))
      case.text?.let { compose.onNodeWithText(string(it)).assertIsDisplayed() }
      for (tag in allButtons) {
        assertEquals(
            "$name: $tag",
            tag in case.buttons,
            compose.onAllNodesWithTagCount(tag) == 1,
        )
      }
      for ((tag, event) in case.buttons) {
        events.clear()
        node(tag).performClick()
        assertEquals(name, listOf(event), events)
      }
      // The way back to the form is always there
      events.clear()
      node(C.Tag.symptom_voice_close).performClick()
      assertEquals(name, listOf("close"), events)
    }
  }

  @Test
  fun forACaregiver_theTextsAboutTheSymptomsNameThePatient_andTheTextsAboutThePhoneStay() {
    caregiverOf = "Alex"
    // What the patient reads, then what their caregiver reads instead
    val cases =
        listOf(
            VoiceUiState.Listening() to
                (R.string.symptom_voice_hint to R.string.symptom_voice_hint_for),
            VoiceUiState.MicrophoneRefused to
                (R.string.symptom_voice_refused_message to
                    R.string.symptom_voice_refused_message_for),
            VoiceUiState.Failed(SpeechError.UNAVAILABLE) to
                (R.string.symptom_voice_unavailable_message to
                    R.string.symptom_voice_unavailable_message_for),
            VoiceUiState.Listening(connection = ConnectionNote.OnlineOnly) to
                (R.string.symptom_voice_online_only to R.string.symptom_voice_online_only_for),
        )
    show(cases.first().first)
    for ((state, texts) in cases) {
      compose.runOnIdle { voice = state }
      compose.onNodeWithText(string(R.string.symptom_voice_title_for, "Alex")).assertIsDisplayed()
      compose.onNodeWithText(string(texts.second, "Alex")).assertIsDisplayed()
      compose.onNodeWithText(string(texts.first)).assertDoesNotExist()
    }
    // A text about the caregiver's own phone is the same as the patient's
    compose.runOnIdle { voice = VoiceUiState.Failed(SpeechError.NEEDS_CONNECTION) }
    compose.onNodeWithText(string(R.string.symptom_voice_offline_message)).assertIsDisplayed()

    // The patient's own screen doesn't name anyone
    compose.runOnIdle {
      caregiverOf = null
      voice = VoiceUiState.Listening()
    }
    compose.onNodeWithText(string(R.string.symptom_voice_title)).assertIsDisplayed()
    compose.onNodeWithText(string(R.string.symptom_voice_hint)).assertIsDisplayed()
  }

  @Test
  @Config(qualifiers = "fr")
  fun inFrench_theCaregiversTextsNameThePatient() {
    caregiverOf = "Alex"
    show(VoiceUiState.Listening())
    compose.onNodeWithText("Dicter les symptômes de Alex").assertIsDisplayed()
    compose
        .onNodeWithText("Dites ce que ressent Alex, à quel point et depuis quand.")
        .assertIsDisplayed()
    compose.runOnIdle { voice = VoiceUiState.MicrophoneRefused }
    compose
        .onNodeWithText(
            "Autorisez-le dans les paramètres du téléphone pour dicter les symptômes de Alex. " +
                "Vous pouvez toujours les saisir au clavier."
        )
        .assertIsDisplayed()
    compose.runOnIdle { voice = VoiceUiState.Failed(SpeechError.UNAVAILABLE) }
    compose
        .onNodeWithText("Vous pouvez saisir les symptômes de Alex au clavier.")
        .assertIsDisplayed()
    compose.runOnIdle { voice = VoiceUiState.Listening(connection = ConnectionNote.OnlineOnly) }
    compose
        .onNodeWithText(
            "Votre téléphone a besoin d’une connexion pour vous comprendre. " +
                "Sans connexion, saisissez le symptôme de Alex au clavier."
        )
        .assertIsDisplayed()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "fr-" + SMALL_PHONE, fontScale = 2f)
  fun inFrenchAt200Percent_aLongNamesTitleAndHint_fitOnASmallPhone() {
    val name = "Marie-Christine"
    caregiverOf = name
    show(VoiceUiState.Listening())
    val title = compose.onNodeWithText("Dicter les symptômes de $name")
    title.assertIsFullyVisible()
    // The whole name is read: the title wraps rather than ending in "…"
    val layout = title.textLayout()
    assertTrue((0 until layout.lineCount).none { layout.isLineEllipsized(it) })
    assertFalse(layout.hasVisualOverflow)
    compose
        .onNodeWithText("Dites ce que ressent $name, à quel point et depuis quand.")
        .performScrollTo()
        .assertIsFullyVisible()
  }

  @Test
  fun whatWasSaid_andWhatWasPickedUp_areShown() {
    show(VoiceUiState.Listening(said, draft))

    compose.onNodeWithText(string(R.string.symptom_voice_transcript, said)).assertIsDisplayed()
    node(C.Tag.symptom_voice_picked_up).assertIsDisplayed()
    // The symptoms and when, as the form will show them: a strength said for two symptoms isn't
    // given to either, so it isn't shown
    val picked =
        listOf(
            string(SymptomType.FATIGUE.label),
            string(SymptomType.NAUSEA.label),
            "Yesterday · 9:00 AM",
        )
    for (label in picked) compose.onNodeWithText(label).assertIsDisplayed()
    // The end of a chip with a strength ("/10"), whatever the symptom and its strength
    val anyStrength = string(R.string.symptom_strength_chip, "", 0).substringAfter("0")
    compose.onNodeWithText(anyStrength, substring = true).assertDoesNotExist()
  }

  @Test
  fun eachSymptom_isShownWithTheStrengthSaidForIt() {
    val strengths = mapOf(SymptomType.FATIGUE to 5, SymptomType.NAUSEA to 3)
    show(VoiceUiState.Listening(said, draft.copy(strengths = strengths)))

    // As on the form's strength chips, so the patient sees which strength is for which symptom
    for ((type, strength) in strengths) {
      compose
          .onNodeWithText(string(R.string.symptom_strength_chip, string(type.label), strength))
          .assertIsDisplayed()
    }
  }

  @Test
  fun nothingUnderstood_showsTheWordsWithoutPickedUp() {
    show(VoiceUiState.Heard("Hello there", SymptomDraft(notes = "Hello there")))

    node(C.Tag.symptom_voice_transcript).assertIsDisplayed()
    node(C.Tag.symptom_voice_picked_up).assertDoesNotExist()
  }

  @Test
  fun aTimeSaidWithoutADay_isToday() {
    show(VoiceUiState.Listening("at 9", SymptomDraft(time = LocalTime.of(9, 0), notes = "at 9")))

    compose.onNodeWithText("Today · 9:00 AM").assertIsDisplayed()
  }

  @Test
  fun aDictatedDayWithoutATimeShowsOnlyTheDate() {
    show(VoiceUiState.Listening("October 3", SymptomDraft(date = today.minusDays(2))))

    compose.onNodeWithText("Oct 3, 2026").assertIsDisplayed()
  }

  @Test
  fun afterDone_itSaysTheFormIsBeingFilled_andDoneWaits() {
    show(VoiceUiState.Listening(said, draft, isFinishing = true))

    node(C.Tag.symptom_voice_headline).assertTextEquals(string(R.string.symptom_voice_finishing))
    node(C.Tag.symptom_voice_done).assertIsNotEnabled()
  }

  /** Several sentences, longer than the screen: the chips end up below it unless it follows. */
  private val longSaid =
      List(12) { "I'm very tired since this morning and my head hurts a bit." }.joinToString(" ")

  /** While the patient speaks, the screen follows the words to the chips, then lets them reread. */
  private fun assertFollowsTheWords() {
    show(VoiceUiState.Listening())
    voice = VoiceUiState.Listening(longSaid, draft.copy(notes = longSaid))
    compose.waitForIdle()
    node(C.Tag.symptom_voice_picked_up).assertIsFullyVisible()
    node(C.Tag.symptom_voice_done).assertIsFullyVisible()
    // Scrolled up to reread, it stays there while the patient's voice changes without new words
    node(C.Tag.symptom_voice_headline).performScrollTo()
    voice = VoiceUiState.Listening(longSaid, draft.copy(notes = longSaid), level = 0.7f)
    compose.waitForIdle()
    node(C.Tag.symptom_voice_headline).assertIsFullyVisible()
    voice = VoiceUiState.Listening("$longSaid Nauseous too.", draft)
    compose.waitForIdle()
    node(C.Tag.symptom_voice_picked_up).assertIsFullyVisible()
  }

  // Native graphics wrap the words into lines, as on a phone; the default keeps them on one line
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun aLongDictation_keepsThePickedUpChipsInView() = assertFollowsTheWords()

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun landscape_aLongDictation_keepsThePickedUpChipsInView() = assertFollowsTheWords()

  /** A message-only state opens on its headline, even when large text doesn't fit sideways. */
  @Test
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE, fontScale = 2f)
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun smallLandscape_largeText_aMessage_opensOnItsHeadline() {
    show(VoiceUiState.Listening())
    for (case in cases.filter { it.text != null }) {
      voice = case.state
      compose.waitForIdle()
      node(C.Tag.symptom_voice_headline).assertIsFullyVisible()
    }
  }

  @Test
  fun theOffer_namesTheLanguageTheScreenWillListenIn() {
    show(VoiceUiState.OfferingOffline(SpeechLanguage.FRENCH))
    val french = string(R.string.symptom_voice_language_french)

    compose
        .onNodeWithText(string(R.string.symptom_voice_offline_offer_message, french))
        .assertIsDisplayed()
    node(C.Tag.symptom_voice_download)
        .assertTextEquals(string(R.string.symptom_voice_download, french))
  }

  @Test
  fun whenVoiceMayNeedAConnection_listeningSaysWhy() {
    val notes = listOf(C.Tag.symptom_voice_downloading, C.Tag.symptom_voice_online_only)
    show(VoiceUiState.Listening())
    notes.forEach { node(it).assertDoesNotExist() }
    val english = string(R.string.symptom_voice_language_english)
    // The note while listening → its tag and what it says
    val cases =
        listOf(
            ConnectionNote.Downloading(SpeechLanguage.ENGLISH) to
                (C.Tag.symptom_voice_downloading to
                    string(R.string.symptom_voice_downloading, english)),
            ConnectionNote.OnlineOnly to
                (C.Tag.symptom_voice_online_only to string(R.string.symptom_voice_online_only)),
        )
    for ((note, shown) in cases) {
      val (tag, text) = shown
      voice = VoiceUiState.Listening(said, draft, connection = note)
      compose.waitForIdle()

      node(tag).assertIsDisplayed()
      notes.filter { it != tag }.forEach { node(it).assertDoesNotExist() }
      compose.onNodeWithText(text).assertIsDisplayed()
      node(C.Tag.symptom_voice_headline).assertTextEquals(string(R.string.symptom_voice_listening))
      // Typing stays a way out
      node(C.Tag.symptom_voice_type_instead).assertIsEnabled()
    }
  }

  @Test
  fun whileThePhoneIsAsked_itSaysItIsGettingReady_withoutTheHint_andDoneWaits() {
    show(VoiceUiState.Preparing)

    node(C.Tag.symptom_voice_headline).assertTextEquals(string(R.string.symptom_voice_preparing))
    compose.onNodeWithText(string(R.string.symptom_voice_hint)).assertDoesNotExist()
    node(C.Tag.symptom_voice_done).assertIsNotEnabled()
    node(C.Tag.symptom_voice_type_instead).assertIsEnabled().performClick()
    assertEquals(listOf("close"), events)
  }

  /** Held sideways, each state's main action and way out can be reached and are fully visible. */
  private fun assertActionsReachableSideways() {
    val states =
        mapOf(
            VoiceUiState.Heard(said, draft) to
                listOf(C.Tag.symptom_voice_done, C.Tag.symptom_voice_type_instead),
            VoiceUiState.OfferingOffline(SpeechLanguage.ENGLISH) to
                listOf(C.Tag.symptom_voice_download, C.Tag.symptom_voice_not_now),
            // The connection notes make the column taller
            VoiceUiState.Listening(
                said,
                draft,
                connection = ConnectionNote.Downloading(SpeechLanguage.ENGLISH),
            ) to
                listOf(
                    C.Tag.symptom_voice_downloading,
                    C.Tag.symptom_voice_done,
                    C.Tag.symptom_voice_type_instead,
                ),
            VoiceUiState.Listening(said, draft, connection = ConnectionNote.OnlineOnly) to
                listOf(
                    C.Tag.symptom_voice_online_only,
                    C.Tag.symptom_voice_done,
                    C.Tag.symptom_voice_type_instead,
                ),
            VoiceUiState.Preparing to
                listOf(C.Tag.symptom_voice_done, C.Tag.symptom_voice_type_instead),
        )
    show(VoiceUiState.Listening())
    for ((state, tags) in states) {
      voice = state
      compose.waitForIdle()
      for (tag in tags) node(tag).performScrollTo().assertIsFullyVisible()
      node(C.Tag.symptom_voice_lake).assertIsDisplayed()
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscape_actionsAreReachable() = assertActionsReachableSideways()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun smallLandscape_actionsAreReachable() = assertActionsReachableSideways()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun sideways_theNotesStartBelowTheStatusBar() {
    // A 24 dp status bar on this xhdpi screen: taller than the column's own padding
    val statusBarPx = 48
    show(VoiceUiState.Listening())
    showStatusBar(statusBarPx)
    val notes =
        mapOf(
            ConnectionNote.Downloading(SpeechLanguage.ENGLISH) to C.Tag.symptom_voice_downloading,
            ConnectionNote.OnlineOnly to C.Tag.symptom_voice_online_only,
        )
    for ((note, tag) in notes) {
      voice = VoiceUiState.Listening(said, draft, connection = note)
      compose.waitForIdle()
      // The column follows the words: scroll back up to the note, at its top
      node(tag).performScrollTo()

      val top = node(tag).fetchSemanticsNode().boundsInRoot.top
      assertTrue("$tag starts at $top px, under the status bar", top >= statusBarPx)
    }
  }

  /** Tells the screen a status bar covers [heightPx] at the top, as Android does edge to edge. */
  private fun showStatusBar(heightPx: Int) {
    val view = (compose.onRoot().fetchSemanticsNode().root as ViewRootForTest).view
    val insets =
        WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, heightPx, 0, 0))
            .build()
    compose.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(view, insets) }
    compose.waitForIdle()
  }

  private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTagCount(
      tag: String
  ) = onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().size
}
