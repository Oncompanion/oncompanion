// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavHostController
import androidx.navigation.testing.TestNavHostController
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.symptom.FakeSymptomRepository
import com.github.se.oncompanion.model.symptom.Severity
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.SMALL_LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertDrawsIcon
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertTextInside
import com.github.se.oncompanion.ui.auth.signedIn
import com.github.se.oncompanion.ui.common.DeletePhase
import com.github.se.oncompanion.ui.navigation.NavigationActions
import com.github.se.oncompanion.ui.navigation.Screen
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import java.time.Instant
import java.time.ZoneOffset
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of [SymptomDetailScreen]. */
@RunWith(AndroidJUnit4::class)
class SymptomDetailScreenTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  private val context: Context = ApplicationProvider.getApplicationContext()

  private val fatigue =
      SymptomEntry(
          id = "s1",
          types = listOf(SymptomType.FATIGUE),
          intensity = 7,
          occurredAt = Instant.parse("2026-10-05T14:30:00Z"),
          notes = "After the walk",
      )

  private val loaded = SymptomDetailUiState(isLoading = false)

  private class RecordingNavigationActions(navController: NavHostController) :
      NavigationActions(navController) {
    var backCount = 0
    val opened = mutableListOf<String>()

    override fun goBack() {
      backCount++
    }

    override fun navigateTo(screen: String) {
      opened += screen
    }
  }

  private fun setContent(
      state: SymptomDetailUiState,
      onBack: () -> Unit = {},
      onRetry: () -> Unit = {},
      onDelete: () -> Unit = {},
      onConfirmDelete: () -> Unit = {},
      onCancelDelete: () -> Unit = {},
      onEdit: () -> Unit = {},
  ) {
    composeTestRule.setContent {
      SymptomDetailContent(
          uiState = state,
          onBack = onBack,
          onRetry = onRetry,
          onDelete = onDelete,
          onConfirmDelete = onConfirmDelete,
          onCancelDelete = onCancelDelete,
          zone = ZoneOffset.UTC,
          onEdit = onEdit,
      )
    }
  }

  // ----- States -----

  @Test
  fun loading_showsOnlyTheProgress() {
    setContent(SymptomDetailUiState())

    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_loading).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_content).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_error).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_not_found).assertDoesNotExist()
    composeTestRule.assertTextInside(
        context.getString(R.string.symptom_detail_title),
        C.Tag.symptom_detail_screen,
    )
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE, fontScale = 2f)
  fun error_at200PercentInShortLandscape_canScrollToRetry() {
    var retries = 0
    setContent(loaded.copy(hasError = true), onRetry = { retries++ })

    val retry = composeTestRule.onNodeWithTag(C.Tag.symptom_detail_retry)
    retry.performScrollTo().assertIsFullyVisible()
    retry.performClick()
    assertEquals(1, retries)
  }

  @Test
  fun error_showsRetry_whichCallsBack() {
    var retries = 0
    setContent(loaded.copy(hasError = true), onRetry = { retries++ })

    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_error).assertIsDisplayed()
    composeTestRule.assertTextInside(
        context.getString(R.string.symptom_detail_error_title),
        C.Tag.symptom_detail_error,
    )
    composeTestRule.assertTextInside(
        context.getString(R.string.symptom_error_hint),
        C.Tag.symptom_detail_error,
    )
    // A load error isn't a connection problem: offline, Firestore serves its cache
    composeTestRule
        .onNode(hasText("connection", substring = true, ignoreCase = true), useUnmergedTree = true)
        .assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_retry).performClick()
    assertEquals(1, retries)
  }

  @Test
  fun notFound_explainsIt_withoutRetry() {
    setContent(loaded)

    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_not_found).assertIsDisplayed()
    composeTestRule.assertTextInside(
        context.getString(R.string.symptom_detail_not_found_title),
        C.Tag.symptom_detail_not_found,
    )
    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_retry).assertDoesNotExist()
  }

  @Test
  fun entry_showsTitleDateIntensityAndNotes() {
    setContent(loaded.copy(entry = fatigue))

    // The title and the symptoms card both name it
    composeTestRule.assertTextInside("Fatigue", C.Tag.symptom_detail_screen, allowMultiple = true)
    composeTestRule.assertTextInside("Oct 5, 2026 · 2:30 PM", C.Tag.symptom_detail_when)
    composeTestRule.assertTextInside("7/10", C.Tag.symptom_detail_intensity)
    composeTestRule
        .onNode(
            hasContentDescription("Intensity 7 out of 10") and
                hasAnyAncestor(hasTestTag(C.Tag.symptom_detail_intensity))
        )
        .assertExists()
    composeTestRule.assertTextInside("After the walk", C.Tag.symptom_detail_notes)
    for (heading in listOf(R.string.symptom_detail_symptoms, R.string.symptom_detail_notes)) {
      composeTestRule.onNode(hasText(context.getString(heading)) and isHeading()).assertExists()
    }
  }

  @Test
  @Config(qualifiers = "fr-rCH")
  fun detailDateUsesTheFrenchMonthName() {
    setContent(loaded.copy(entry = fatigue))
    composeTestRule.assertTextInside("5 oct. 2026 · 14:30", C.Tag.symptom_detail_when)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun intensity_showsItsSeverityInWords_onTheSameBadgeWhateverTheValue() {
    var intensity by mutableStateOf(1)
    var container = Color.Unspecified
    composeTestRule.setContent {
      OncompanionTheme {
        container = MaterialTheme.colorScheme.primaryContainer
        SymptomDetailContent(
            uiState = loaded.copy(entry = fatigue.copy(intensity = intensity)),
            onBack = {},
            onRetry = {},
            onDelete = {},
            onConfirmDelete = {},
            onCancelDelete = {},
            zone = ZoneOffset.UTC,
        )
      }
    }

    val cases = listOf(2 to Severity.MILD, 5 to Severity.MODERATE, 9 to Severity.SEVERE)
    for ((value, severity) in cases) {
      intensity = value

      composeTestRule.assertTextInside(
          context.getString(severity.label),
          C.Tag.symptom_detail_intensity,
      )
      val badge =
          composeTestRule
              .onNode(hasContentDescription("Intensity $value out of 10"))
              .captureToImage()
              .toPixelMap()
      // The badge's fill, on its left edge, away from the rounded corners and the text
      val fill = badge[2, badge.height / 2]
      val same =
          abs(container.red - fill.red) < 0.02f &&
              abs(container.green - fill.green) < 0.02f &&
              abs(container.blue - fill.blue) < 0.02f
      assertTrue("$value: expected $container, was $fill", same)
    }
  }

  // The title shows one line: the card is where every symptom can be read, whatever the font.
  // Native graphics so the text has its real width, on the narrowest phone at the largest font
  @Test
  @Config(qualifiers = "w360dp-h740dp", fontScale = 2f)
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun everySymptom_isShownInFull_withWholeWords_atALargeFont() {
    // Each beside the widest strength
    val strengths = SymptomType.entries.associateWith { SymptomEntry.MAX_INTENSITY }
    setContent(
        loaded.copy(entry = fatigue.copy(types = SymptomType.entries, strengths = strengths))
    )

    for (type in SymptomType.entries) {
      val label = context.getString(type.label)
      val chip = hasText(label) and hasAnyAncestor(hasTestTag(C.Tag.symptom_detail_symptoms))
      composeTestRule.onNodeWithTag(C.Tag.symptom_detail_content).performScrollToNode(chip)
      val node = composeTestRule.onNode(chip, useUnmergedTree = true).assertIsDisplayed()
      val layouts = mutableListOf<TextLayoutResult>()
      node.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
      // Every character is laid out on a visible line, none cut off below or behind an ellipsis
      val layout = layouts.single()
      assertFalse("$label is cut at the bottom", layout.didOverflowHeight)
      assertEquals(label, label.length, layout.getLineEnd(layout.lineCount - 1, visibleEnd = true))
      // and no word is cut in two: every line but the last ends at a space
      for (line in 0 until layout.lineCount - 1) {
        assertEquals("$label, line $line", ' ', label[layout.getLineEnd(line) - 1])
      }
      // The icon beside it stays whole too
      composeTestRule
          .onNodeWithTag(C.Tag.symptomIcon(type.name), useUnmergedTree = true)
          .assertIsFullyVisible()
    }
  }

  // The same order as the log form: what, how strong, when, then the notes
  @Test
  fun fields_followTheOrderOfTheLogForm() {
    setContent(loaded.copy(entry = fatigue))

    val tops =
        listOf(
                C.Tag.symptom_detail_symptoms,
                C.Tag.symptom_detail_intensity,
                C.Tag.symptom_detail_when,
                C.Tag.symptom_detail_notes,
            )
            .map { composeTestRule.onNodeWithTag(it).getUnclippedBoundsInRoot().top }
    assertEquals(tops.sorted(), tops)
  }

  @Test
  fun severalSymptoms_showAllTheirLabelsInTheTitle() {
    setContent(
        loaded.copy(entry = fatigue.copy(types = listOf(SymptomType.FATIGUE, SymptomType.HEADACHE)))
    )

    composeTestRule.assertTextInside("Fatigue, Headache", C.Tag.symptom_detail_screen)
  }

  @Test
  // Native graphics, so the icons are drawn
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun eachSymptom_hasItsIcon_beforeItsName() {
    val types = listOf(SymptomType.PAIN, SymptomType.OTHER, SymptomType.NAUSEA)
    setContent(loaded.copy(entry = fatigue.copy(types = types, otherName = "Hiccups")))

    val cases =
        listOf(
            Triple(SymptomType.PAIN, "Pain", R.drawable.ic_symptom_pain),
            // "Other" draws the heart, as in the journal
            Triple(SymptomType.OTHER, "Hiccups", R.drawable.ic_symptoms),
            Triple(SymptomType.NAUSEA, "Nausea", R.drawable.ic_symptom_nausea),
        )
    for ((type, name, drawn) in cases) {
      val node =
          composeTestRule
              .onNodeWithTag(C.Tag.symptomIcon(type.name), useUnmergedTree = true)
              .assertIsDisplayed()
      node.assertDrawsIcon(drawn, among = everySymptomIcon)
      val icon = node.getBoundsInRoot()
      val label =
          composeTestRule
              .onNode(
                  hasText(name) and hasAnyAncestor(hasTestTag(C.Tag.symptom_detail_symptoms)),
                  useUnmergedTree = true,
              )
              .getBoundsInRoot()
      assertTrue("$name's icon comes first", icon.right <= label.left)
      assertTrue("$name's icon is on its line", icon.top < label.bottom && label.top < icon.bottom)
    }
  }

  @Test
  fun otherEntry_showsItsName_notOther() {
    setContent(
        loaded.copy(entry = fatigue.copy(types = listOf(SymptomType.OTHER), otherName = "Hiccups"))
    )

    // The title and the symptoms card both name it
    composeTestRule.assertTextInside("Hiccups", C.Tag.symptom_detail_screen, allowMultiple = true)
    composeTestRule
        .onNodeWithText(context.getString(SymptomType.OTHER.label), substring = true)
        .assertDoesNotExist()
  }

  @Test
  @Config(qualifiers = "w360dp-h740dp", fontScale = 1.3f)
  // Real text measuring, so the name is as wide as on a phone
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun aLongName_wraps_soTheDetailShowsItWhole() {
    val name = "Tingling and burning in both of my hands"
    setContent(
        loaded.copy(entry = fatigue.copy(types = listOf(SymptomType.OTHER), otherName = name))
    )

    val layouts = mutableListOf<TextLayoutResult>()
    composeTestRule
        .onNode(hasText(name) and hasAnyAncestor(hasTestTag(C.Tag.symptom_detail_symptoms)))
        .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
    val layout = layouts.single()
    // It doesn't fit on one line at this size: wrapped rather than cut
    assertTrue(layout.lineCount > 1)
    assertFalse(layout.hasVisualOverflow)
  }

  private fun strengthBar(type: SymptomType) =
      composeTestRule.onNodeWithTag(
          C.Tag.symptomDetailStrengthBar(type.name),
          useUnmergedTree = true,
      )

  @Test
  fun eachSymptom_showsItsOwnStrengthAndBar_andNoOverallIntensity() {
    val entry =
        fatigue.copy(
            types = listOf(SymptomType.FATIGUE, SymptomType.NAUSEA, SymptomType.HEADACHE),
            strengths = mapOf(SymptomType.FATIGUE to 5, SymptomType.NAUSEA to 3),
            // An intensity an older app version left beside the strengths isn't shown
            intensity = 9,
        )
    setContent(loaded.copy(entry = entry))

    composeTestRule.assertTextInside("5/10 · Moderate", C.Tag.symptom_detail_symptoms)
    composeTestRule.assertTextInside("3/10 · Mild", C.Tag.symptom_detail_symptoms)
    strengthBar(SymptomType.FATIGUE).assertExists()
    strengthBar(SymptomType.NAUSEA).assertExists()
    // Headache was given no strength: its name alone
    strengthBar(SymptomType.HEADACHE).assertDoesNotExist()
    composeTestRule.assertTextInside("Headache", C.Tag.symptom_detail_symptoms)
    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_intensity).assertDoesNotExist()
    // TalkBack says the value in words, not "5 slash 10"
    composeTestRule
        .onNode(hasContentDescription("Intensity 5 out of 10, Moderate"), useUnmergedTree = true)
        .assertExists()
  }

  @Test
  fun entryFromBeforeStrengths_listsTheNamesOnly_andKeepsItsIntensity() {
    setContent(loaded.copy(entry = fatigue))

    composeTestRule.assertTextInside("Fatigue", C.Tag.symptom_detail_symptoms)
    strengthBar(SymptomType.FATIGUE).assertDoesNotExist()
    // "0/10" without its number, so whatever the strength
    val anyStrength = context.getString(R.string.symptom_intensity_value, 0).removePrefix("0")
    composeTestRule
        .onNode(
            hasText(anyStrength, substring = true) and
                hasAnyAncestor(hasTestTag(C.Tag.symptom_detail_symptoms)),
            useUnmergedTree = true,
        )
        .assertDoesNotExist()
    composeTestRule.assertTextInside("7/10", C.Tag.symptom_detail_intensity)
  }

  @Test
  fun otherEntry_fromBeforeItCouldBeNamed_staysOther_withItsNotes() {
    setContent(
        loaded.copy(entry = fatigue.copy(types = listOf(SymptomType.OTHER), notes = "Hiccups"))
    )

    // The title and the symptoms card both name it
    composeTestRule.assertTextInside("Other", C.Tag.symptom_detail_screen, allowMultiple = true)
    composeTestRule.assertTextInside("Hiccups", C.Tag.symptom_detail_notes)
  }

  @Test
  fun entryWithoutIntensityOrNotes_showsOnlyTheDate() {
    setContent(loaded.copy(entry = fatigue.copy(intensity = null, notes = null)))

    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_content).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_when).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_intensity).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_notes).assertDoesNotExist()
  }

  @Test
  fun blankNotes_areNotShown() {
    setContent(loaded.copy(entry = fatigue.copy(notes = "  ")))

    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_notes).assertDoesNotExist()
  }

  @Test
  fun backButton_callsBack() {
    var backs = 0
    setContent(loaded.copy(entry = fatigue), onBack = { backs++ })

    composeTestRule.onNodeWithTag(C.Tag.symptom_back_button).performClick()

    assertEquals(1, backs)
  }

  // ----- Delete -----

  @Test
  fun entry_hasTheDeleteButton_whichAsksToConfirm() {
    var deletes = 0
    setContent(loaded.copy(entry = fatigue), onDelete = { deletes++ })

    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_delete).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptom_delete_dialog).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_delete).performClick()

    assertEquals(1, deletes)
  }

  @Test
  fun notFound_hasNoDeleteButton() {
    setContent(loaded)

    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_delete).assertDoesNotExist()
  }

  @Test
  fun entry_hasTheEditButton_aboveDelete_whichCallsBack() {
    var edits = 0
    setContent(loaded.copy(entry = fatigue), onEdit = { edits++ })

    val edit = composeTestRule.onNodeWithTag(C.Tag.symptom_detail_edit)
    edit.assertIsDisplayed().assert(hasText(context.getString(R.string.symptom_detail_edit)))
    val editBottom = edit.getUnclippedBoundsInRoot().bottom
    val deleteTop =
        composeTestRule.onNodeWithTag(C.Tag.symptom_detail_delete).getUnclippedBoundsInRoot().top
    assertTrue("Edit is above Delete", editBottom <= deleteTop)
    edit.performClick()

    assertEquals(1, edits)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun shortWindow_actionsComeAfterLongNotes_soTheEntryKeepsTheWholeHeight() {
    val longNotes = (1..40).joinToString("\n") { "Line $it" }
    setContent(loaded.copy(entry = fatigue.copy(notes = longNotes)))

    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_edit).assertIsNotDisplayed()

    composeTestRule
        .onNodeWithTag(C.Tag.symptom_detail_content)
        .performScrollToNode(hasTestTag(C.Tag.symptom_detail_delete))

    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_delete).assertIsDisplayed()
  }

  @Test
  fun noEditButton_whileLoading_afterAnError_whenNotFound_orWhileDeleting() {
    var state by mutableStateOf(SymptomDetailUiState())
    composeTestRule.setContent {
      SymptomDetailContent(
          uiState = state,
          onBack = {},
          onRetry = {},
          onDelete = {},
          onConfirmDelete = {},
          onCancelDelete = {},
      )
    }

    for (hidden in
        listOf(
            SymptomDetailUiState(),
            loaded.copy(hasError = true),
            loaded,
            loaded.copy(
                entry = fatigue,
                delete = DeletePhase.DELETING,
            ),
        )) {
      state = hidden
      composeTestRule.onNodeWithTag(C.Tag.symptom_detail_edit).assertDoesNotExist()
    }
  }

  @Test
  fun confirmation_explainsIt_andConfirmOrCancelCallBack() {
    var confirms = 0
    var cancels = 0
    setContent(
        loaded.copy(entry = fatigue, delete = DeletePhase.CONFIRMING),
        onConfirmDelete = { confirms++ },
        onCancelDelete = { cancels++ },
    )

    composeTestRule.onNodeWithTag(C.Tag.symptom_delete_dialog).assertIsDisplayed()
    composeTestRule.assertTextInside(
        context.getString(R.string.symptom_delete_title),
        C.Tag.symptom_delete_dialog,
    )
    composeTestRule.assertTextInside(
        context.getString(R.string.symptom_delete_message),
        C.Tag.symptom_delete_dialog,
    )
    composeTestRule.onNodeWithTag(C.Tag.symptom_delete_error).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.symptom_delete_confirm).assertIsEnabled().performClick()
    composeTestRule.onNodeWithTag(C.Tag.symptom_delete_cancel).assertIsEnabled().performClick()

    assertEquals(1, confirms)
    assertEquals(1, cancels)
  }

  @Test
  fun confirmingWithoutAnEntry_showsNoDialog() {
    setContent(loaded.copy(delete = DeletePhase.CONFIRMING))

    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_not_found).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptom_delete_dialog).assertDoesNotExist()
  }

  @Test
  fun backInTheDialog_cancelsTheDeletion() {
    var cancels = 0
    setContent(
        loaded.copy(entry = fatigue, delete = DeletePhase.CONFIRMING),
        onCancelDelete = { cancels++ },
    )
    composeTestRule.onNodeWithTag(C.Tag.symptom_delete_dialog).assertIsDisplayed()

    Espresso.pressBack()

    composeTestRule.runOnIdle { assertEquals(1, cancels) }
  }

  @Test
  fun backWhileDeleting_doesNotCancel() {
    var cancels = 0
    setContent(
        loaded.copy(entry = fatigue, delete = DeletePhase.DELETING),
        onCancelDelete = { cancels++ },
    )
    composeTestRule.onNodeWithTag(C.Tag.symptom_delete_dialog).assertIsDisplayed()

    Espresso.pressBack()

    composeTestRule.runOnIdle { assertEquals(0, cancels) }
  }

  @Test
  fun whileDeleting_theDialogButtonsAreDisabled() {
    setContent(loaded.copy(entry = fatigue, delete = DeletePhase.DELETING))

    composeTestRule.onNodeWithTag(C.Tag.symptom_delete_confirm).assertIsNotEnabled()
    composeTestRule.onNodeWithTag(C.Tag.symptom_delete_cancel).assertIsNotEnabled()
    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_delete).assertDoesNotExist()
  }

  @Test
  fun deleteError_isShownInTheDialog() {
    setContent(loaded.copy(entry = fatigue, delete = DeletePhase.FAILED))

    composeTestRule
        .onNode(
            hasTestTag(C.Tag.symptom_delete_error) and
                hasText(context.getString(R.string.symptom_delete_error))
        )
        .assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptom_delete_confirm).assertIsEnabled()
  }

  // ----- With the ViewModel -----

  @Test
  fun screen_showsTheEntry_andGoesBack() {
    val repository = FakeSymptomRepository().apply { seed("alice", fatigue) }
    val viewModel = SymptomDetailViewModel("s1", signedIn("alice"), repository)
    lateinit var navigationActions: RecordingNavigationActions
    composeTestRule.setContent {
      navigationActions = RecordingNavigationActions(TestNavHostController(LocalContext.current))
      SymptomDetailScreen(navigationActions = navigationActions, viewModel = viewModel)
    }

    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_content).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptom_back_button).performClick()

    composeTestRule.runOnIdle { assertEquals(1, navigationActions.backCount) }
  }

  @Test
  fun screen_edit_opensTheEditScreenOfThatSymptom() {
    val repository = FakeSymptomRepository().apply { seed("alice", fatigue) }
    val viewModel = SymptomDetailViewModel("s1", signedIn("alice"), repository)
    lateinit var navigationActions: RecordingNavigationActions
    composeTestRule.setContent {
      navigationActions = RecordingNavigationActions(TestNavHostController(LocalContext.current))
      SymptomDetailScreen(navigationActions = navigationActions, viewModel = viewModel)
    }

    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_edit).performClick()

    composeTestRule.runOnIdle {
      assertEquals(listOf(Screen.symptomEdit("s1")), navigationActions.opened)
    }
  }

  @Test
  fun screen_retryAfterError_showsTheEntry() {
    val repository =
        FakeSymptomRepository().apply {
          seed("alice", fatigue)
          observeError = IllegalStateException("no cache")
        }
    val viewModel = SymptomDetailViewModel("s1", signedIn("alice"), repository)
    composeTestRule.setContent {
      SymptomDetailScreen(
          navigationActions = NavigationActions(TestNavHostController(LocalContext.current)),
          viewModel = viewModel,
      )
    }
    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_error).assertIsDisplayed()

    repository.observeError = null
    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_retry).performClick()

    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_content).assertIsDisplayed()
  }

  @Test
  fun screen_confirmedDelete_deletesTheEntry_andGoesBackToTheJournal() {
    val repository = FakeSymptomRepository().apply { seed("alice", fatigue) }
    val viewModel = SymptomDetailViewModel("s1", signedIn("alice"), repository)
    lateinit var navigationActions: RecordingNavigationActions
    composeTestRule.setContent {
      navigationActions = RecordingNavigationActions(TestNavHostController(LocalContext.current))
      SymptomDetailScreen(navigationActions = navigationActions, viewModel = viewModel)
    }

    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_delete).performClick()
    composeTestRule.onNodeWithTag(C.Tag.symptom_delete_confirm).performClick()

    composeTestRule.runOnIdle {
      assertTrue(repository.symptoms("alice").isEmpty())
      assertEquals(1, navigationActions.backCount)
    }
    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_not_found).assertDoesNotExist()
  }

  @Test
  fun screen_cancelledDelete_keepsTheEntry_andStays() {
    val repository = FakeSymptomRepository().apply { seed("alice", fatigue) }
    val viewModel = SymptomDetailViewModel("s1", signedIn("alice"), repository)
    lateinit var navigationActions: RecordingNavigationActions
    composeTestRule.setContent {
      navigationActions = RecordingNavigationActions(TestNavHostController(LocalContext.current))
      SymptomDetailScreen(navigationActions = navigationActions, viewModel = viewModel)
    }

    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_delete).performClick()
    composeTestRule.onNodeWithTag(C.Tag.symptom_delete_cancel).performClick()

    composeTestRule.onNodeWithTag(C.Tag.symptom_delete_dialog).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_content).assertIsDisplayed()
    composeTestRule.runOnIdle {
      assertEquals(listOf(fatigue), repository.symptoms("alice"))
      assertEquals(0, navigationActions.backCount)
    }
  }

  @Test
  fun screen_leavingTheAppWhileTheDialogIsOpen_keepsItOpenOnReturn() {
    val repository = FakeSymptomRepository().apply { seed("alice", fatigue) }
    val viewModel = SymptomDetailViewModel("s1", signedIn("alice"), repository)
    val screen: @Composable () -> Unit = {
      SymptomDetailScreen(
          navigationActions =
              RecordingNavigationActions(TestNavHostController(LocalContext.current)),
          viewModel = viewModel,
      )
    }
    composeTestRule.setContent(screen)
    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_delete).performClick()

    // Another app comes to the front, then the user switches back
    composeTestRule.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
    composeTestRule.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
    composeTestRule.onNodeWithTag(C.Tag.symptom_delete_dialog).assertIsDisplayed()

    // Android recreated the activity meanwhile: the screen is shown again with the same ViewModel
    composeTestRule.activityRule.scenario.recreate()
    composeTestRule.activity.setContent(content = screen)
    composeTestRule.onNodeWithTag(C.Tag.symptom_delete_dialog).assertIsDisplayed()

    composeTestRule.onNodeWithTag(C.Tag.symptom_delete_confirm).performClick()
    composeTestRule.runOnIdle { assertTrue(repository.symptoms("alice").isEmpty()) }
  }

  // ----- Caregiver mode -----

  private fun setCaregiverContent(state: SymptomDetailUiState) {
    composeTestRule.setContent {
      SymptomDetailContent(
          uiState = state,
          onBack = {},
          onRetry = {},
          onDelete = {},
          onConfirmDelete = {},
          onCancelDelete = {},
          zone = ZoneOffset.UTC,
          caregiverOf = "Anne",
      )
    }
  }

  @Test
  fun caregiver_seesThePatientsSymptom_withoutEditOrDelete() {
    setCaregiverContent(loaded.copy(entry = fatigue, canEdit = false))

    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_content).assertExists()
    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_edit).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_delete).assertDoesNotExist()
  }

  @Test
  fun caregiver_symptomsNotShared_saysSo_insteadOfNotFound() {
    setCaregiverContent(loaded.copy(isNotShared = true, canEdit = false))

    composeTestRule.onNodeWithText("Anne doesn't share Symptoms with you").assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_not_found).assertDoesNotExist()
  }

  @Test
  fun symptomAddedByACaregiver_saysWho() {
    setContent(
        loaded.copy(
            entry = fatigue.copy(addedBy = "caregiver", addedByName = "Sam"),
            // The name the patient gave that member, not the one stored on the entry
            addedByName = "Robert",
        )
    )

    composeTestRule.onNodeWithTag(C.Tag.added_by).assertTextEquals("Added by Robert")
  }

  // ----- A caregiver the patient lets edit and delete -----

  /** Anne's symptom, as her caregiver allowed to edit and delete it, with [delete]. */
  private val allowed = loaded.copy(entry = fatigue, canEdit = true)

  @Test
  fun allowedCaregiver_seesEditAndDelete_andTheDialogSaysWhoseEntryItIs() {
    setCaregiverContent(allowed.copy(delete = DeletePhase.CONFIRMING))

    composeTestRule.onNodeWithText("Delete Anne's entry?").assertIsDisplayed()
    composeTestRule
        .onNodeWithText("It will be removed from Anne's symptom journal. You can't undo this.")
        .assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_edit).assertExists()
    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_delete).assertExists()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun allowedCaregiver_actionsFitInLandscape() {
    setCaregiverContent(allowed)
    composeTestRule
        .onNodeWithTag(C.Tag.symptom_detail_content)
        .performScrollToNode(hasTestTag(C.Tag.symptom_detail_delete))
    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_edit).assertIsFullyVisible()
    composeTestRule.onNodeWithTag(C.Tag.symptom_detail_delete).assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun caregiverDeleteDialog_fitsASmallLandscapePhone() {
    setCaregiverContent(allowed.copy(delete = DeletePhase.CONFIRMING))
    composeTestRule.onNodeWithTag(C.Tag.symptom_delete_confirm).assertIsFullyVisible()
    composeTestRule.onNodeWithTag(C.Tag.symptom_delete_cancel).assertIsFullyVisible()
  }

  @Test
  fun symptomEditedByACaregiver_saysWho_underWhoAddedIt() {
    setContent(loaded.copy(entry = fatigue, addedByName = "Sam", editedByName = "Carol"))

    composeTestRule.onNodeWithTag(C.Tag.added_by).performScrollTo().assertTextEquals("Added by Sam")
    composeTestRule
        .onNodeWithTag(C.Tag.edited_by)
        .performScrollTo()
        .assertTextEquals("Edited by Carol")
  }
}
