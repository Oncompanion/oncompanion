// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.overview.caregiver

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.note.Note
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.SMALL_LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsAboveKeyboard
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.common.SavePhase
import com.github.se.oncompanion.ui.showKeyboard
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of the "A note for Alex" sheet and the "Note sent" line ([GentleNoteSheet]). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GentleNoteSheetTest {

  @get:Rule val compose = createComposeRule()
  private val context: Context = ApplicationProvider.getApplicationContext()

  /** What the sheet asked for, in order. */
  private val calls = mutableListOf<String>()

  /** What the sheet shows; a test can change it after [content]. */
  private var state by mutableStateOf(GentleNoteUiState(isWriting = true))

  /** The sheet's content at the bottom of the screen, as the sheet shows it. */
  private fun content(shown: GentleNoteUiState = GentleNoteUiState(isWriting = true)) {
    state = shown
    compose.setContent {
      OncompanionTheme {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
          GentleNoteContent(
              uiState = state,
              patientName = "Alex",
              onClose = { calls += "close" },
              onPick = { calls += "pick ${it.name}" },
              onEdit = { calls += "edit $it" },
              onSend = { textOf -> calls += "send ${textOf(NotePhrase.REST_WELL)}" },
          )
        }
      }
    }
  }

  private fun node(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true)

  /** [text], shown inside [tag]. */
  private fun textInside(text: String, tag: String) =
      compose.onNode(
          hasText(text, substring = true) and hasAnyAncestor(hasTestTag(tag)),
          useUnmergedTree = true,
      )

  @Test
  fun everyReadyMadeNote_isOffered_theTickedOneSelected_andTappingOnePicksIt() {
    content(GentleNoteUiState(isWriting = true, phrase = NotePhrase.PROUD_OF_YOU))
    textInside("A note for Alex", C.Tag.gentle_note_sheet).assertIsDisplayed()

    val labels =
        listOf(
            "Thinking of you today",
            "Proud of you",
            "Here if you need me",
            "Rest well tonight",
            "Call me anytime",
        )
    NotePhrase.entries.zip(labels).forEach { (phrase, label) ->
      val chip = compose.onNodeWithTag(C.Tag.gentleNotePhrase(phrase.name)).performScrollTo()
      chip.assertTextContains(label)
      if (phrase == NotePhrase.PROUD_OF_YOU) chip.assertIsSelected() else chip.assertIsNotSelected()
    }
    node(C.Tag.gentleNotePhrase(NotePhrase.REST_WELL.name)).performClick()
    assertEquals(listOf("pick REST_WELL"), calls)
  }

  @Test
  fun send_givesTheWordsOfEachNote_inTheCaregiversLanguage_andCloseCloses() {
    content()
    compose
        .onNodeWithTag(C.Tag.gentle_note_send)
        .performScrollTo()
        .assertTextContains("Send to Alex")
        .performClick()
    node(C.Tag.gentle_note_close).performClick()
    assertEquals(listOf("send Rest well tonight", "close"), calls)
  }

  @Test
  fun typing_isPassedOn() {
    content()
    node(C.Tag.gentle_note_own).performTextInput("Soup?")
    assertEquals(listOf("edit Soup?"), calls)
  }

  @Test
  fun theCount_showsOnlyNearTheEnd() {
    content()
    for ((length, shown) in listOf(249 to false, 250 to true, Note.MAX_LENGTH to true)) {
      state = GentleNoteUiState(isWriting = true, phrase = null, ownText = "a".repeat(length))
      val text = context.getString(R.string.gentle_note_count, length, Note.MAX_LENGTH)
      val count = compose.onNode(hasText(text), useUnmergedTree = true)
      if (shown) count.assertExists() else count.assertDoesNotExist()
    }
  }

  @Test
  fun sendIsOff_withNothingToSend_andWhileSending_andAFailureSaysSo() {
    val cases =
        listOf(
            GentleNoteUiState(isWriting = true, phrase = null) to false,
            GentleNoteUiState(isWriting = true, save = SavePhase.SAVING) to false,
            GentleNoteUiState(isWriting = true, save = SavePhase.SAVED) to false,
            GentleNoteUiState(isWriting = true, failed = true) to true,
        )
    content()
    for ((shown, canSend) in cases) {
      calls.clear()
      state = shown
      val send = node(C.Tag.gentle_note_send).performScrollTo()
      if (canSend) send.assertIsEnabled() else send.assertIsNotEnabled()
      send.performClick()
      assertEquals("$shown", canSend, calls.isNotEmpty())
      if (shown.failed) {
        node(C.Tag.gentle_note_failed)
            .performScrollTo()
            .assertTextContains("Couldn't send the note. Try again.")
      } else node(C.Tag.gentle_note_failed).assertDoesNotExist()
    }
  }

  // ----- Every screen -----

  /** Every part of the sheet can be scrolled to and shows whole. */
  private fun assertReachableWhole() {
    listOf(C.Tag.gentle_note_close, C.Tag.gentle_note_own, C.Tag.gentle_note_send)
        .plus(NotePhrase.entries.map { C.Tag.gentleNotePhrase(it.name) })
        .forEach { node(it).performScrollTo().assertIsFullyVisible() }
  }

  @Test
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun smallPhoneHeldSideways_everythingCanBeReached() {
    content(GentleNoteUiState(isWriting = true, failed = true))
    assertReachableWhole()
  }

  @Test
  @Config(qualifiers = "w320dp-h640dp", fontScale = 2f)
  fun largestFont_everythingCanBeReached() {
    content(GentleNoteUiState(isWriting = true, failed = true))
    assertReachableWhole()
  }

  @Test
  fun keyboardOpen_theNoteAndSendStayAboveIt() {
    content()
    val keyboard = 900
    node(C.Tag.gentle_note_own).performScrollTo().requestFocus()
    compose.showKeyboard(keyboard)
    node(C.Tag.gentle_note_own).performScrollTo().assertIsAboveKeyboard(keyboard)
    node(C.Tag.gentle_note_send).performScrollTo().assertIsAboveKeyboard(keyboard)
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscapeKeyboardOpen_theNoteAndSendCanBeReachedAboveIt() {
    content()
    val keyboard = 500
    node(C.Tag.gentle_note_own).performScrollTo().requestFocus()
    compose.showKeyboard(keyboard)
    node(C.Tag.gentle_note_own).performScrollTo().assertIsFullyVisible()
    node(C.Tag.gentle_note_own).assertIsAboveKeyboard(keyboard)
    node(C.Tag.gentle_note_send).performScrollTo().assertIsAboveKeyboard(keyboard)
  }

  // ----- Note sent -----

  @Test
  fun noteSent_saysToWhomAndWhen_andSendAnotherOpensANewOne() {
    compose.setContent {
      OncompanionTheme { NoteSent("Alex", LocalTime.of(9, 12), { calls += "another" }) }
    }
    // In the phone's time format: en-US here
    textInside("Note sent to Alex at 9:12", C.Tag.gentle_note_sent).assertIsDisplayed()
    node(C.Tag.gentle_note_send_another).assertIsDisplayed().assertHasClickAction().performClick()
    assertEquals(listOf("another"), calls)
  }

  @Test
  @Config(qualifiers = "w320dp-h640dp", fontScale = 2f)
  fun noteSent_largestFont_showsWhole() {
    compose.setContent { OncompanionTheme { NoteSent("Alexandra", LocalTime.of(21, 45), {}) } }
    node(C.Tag.gentle_note_sent).assertIsFullyVisible()
    node(C.Tag.gentle_note_send_another).assertIsFullyVisible()
  }
}
