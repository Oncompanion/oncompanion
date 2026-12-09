// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.onboarding

import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.cancer.CancerType
import com.github.se.oncompanion.model.cancer.CancerTypes
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.assertSameColor
import com.github.se.oncompanion.ui.colorAt
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import com.github.se.oncompanion.ui.theme.SurfaceContainerLowestDark
import com.github.se.oncompanion.ui.theme.SurfaceContainerLowestLight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of [CancerTypeField]. */
@RunWith(AndroidJUnit4::class)
class CancerTypeFieldTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

  // The names the field shows on an English phone
  private val english = CancerType.entries.map { it.englishName }

  private val values = mutableListOf<String>()
  private var current by mutableStateOf("")

  private fun setField(initial: String = "", suggestions: ((String) -> List<String>)? = null) {
    current = initial
    composeTestRule.setContent {
      if (suggestions == null) {
        CancerTypeField(
            value = current,
            onValueChange = {
              values.add(it)
              current = it
            },
        )
      } else {
        CancerTypeField(
            value = current,
            onValueChange = {
              values.add(it)
              current = it
            },
            suggestions = suggestions(current),
        )
      }
    }
  }

  private fun suggestionNodes() =
      composeTestRule.onAllNodesWithTag(C.Tag.cancer_type_suggestion, useUnmergedTree = true)

  private fun suggestionTexts(): List<String> =
      composeTestRule.onAllNodesWithTag(C.Tag.cancer_type_suggestion).fetchSemanticsNodes().map {
          node ->
        node.config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text } ?: ""
      }

  private fun fieldText(): String =
      composeTestRule
          .onNodeWithTag(C.Tag.cancer_type_field)
          .fetchSemanticsNode()
          .config
          .getOrNull(SemanticsProperties.EditableText)
          ?.text ?: ""

  /** Types [text] one character at a time, checking the field shows exactly what was typed. */
  private fun typeCharByChar(text: String) {
    text.forEachIndexed { i, char ->
      composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).performTextInput(char.toString())
      composeTestRule.waitForIdle()
      assertEquals(text.substring(0, i + 1), fieldText())
    }
  }

  private fun assertListClosed() {
    composeTestRule.waitForIdle()
    composeTestRule
        .onAllNodesWithTag(C.Tag.cancer_type_suggestions, useUnmergedTree = true)
        .assertCountEquals(0)
    suggestionNodes().assertCountEquals(0)
  }

  @Test
  fun field_isDisplayedWithLabelAndHint() {
    setField()
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).assertIsDisplayed()
    composeTestRule
        .onNodeWithText(context.getString(R.string.cancer_type_label), useUnmergedTree = true)
        .assertIsDisplayed()
    composeTestRule
        .onNodeWithText(context.getString(R.string.cancer_type_hint), useUnmergedTree = true)
        .assertIsDisplayed()
    assertEquals("Cancer type", context.getString(R.string.cancer_type_label))
    assertEquals("Start typing to see suggestions", context.getString(R.string.cancer_type_hint))
  }

  @Test
  fun initially_listIsClosed() {
    setField()
    assertListClosed()
  }

  @Test
  fun typing_callsOnValueChange() {
    setField()
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).performTextInput("leuk")
    composeTestRule.waitForIdle()
    assertEquals("leuk", values.last())
    assertEquals("leuk", current)
  }

  @Test
  fun typing_showsSuggestionsInOrder() {
    setField()
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).performTextInput("leuk")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_suggestions).assertExists()
    val expected = CancerTypes.suggest("leuk", english)
    assertTrue(expected.isNotEmpty())
    suggestionNodes().assertCountEquals(expected.size)
    assertEquals(expected, suggestionTexts())
  }

  @Test
  fun typing_wordStartQuery_showsAllMatches() {
    setField()
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).performTextInput("myel")
    composeTestRule.waitForIdle()
    assertEquals(CancerTypes.suggest("myel", english), suggestionTexts())
  }

  @Test
  fun suggestion_matchingPartIsBold() {
    setField()
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).performTextInput("myel")
    composeTestRule.waitForIdle()
    val texts: List<AnnotatedString> =
        composeTestRule
            .onAllNodesWithTag(C.Tag.cancer_type_suggestion)
            .fetchSemanticsNodes()
            .mapNotNull { it.config.getOrNull(SemanticsProperties.Text)?.firstOrNull() }
    assertTrue(texts.isNotEmpty())
    texts.forEach { text ->
      val range = CancerTypes.matchRange(text.text, "myel")!!
      val boldSpans = text.spanStyles.filter { it.item.fontWeight == FontWeight.Bold }
      for (i in range) {
        assertTrue(
            "char $i of '${text.text}' should be bold",
            boldSpans.any { i >= it.start && i < it.end },
        )
      }
      for (i in text.text.indices.filterNot { it in range }) {
        assertTrue(
            "char $i of '${text.text}' should not be bold",
            boldSpans.none { i >= it.start && i < it.end },
        )
      }
    }
  }

  @Test
  fun noMatch_listNotShown() {
    setField()
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).performTextInput("qqqq")
    composeTestRule.waitForIdle()
    assertEquals("qqqq", current)
    assertListClosed()
  }

  @Test
  fun shortQuery_listNotShown() {
    setField()
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).performTextInput("x")
    assertListClosed()
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).performTextReplacement("l")
    assertListClosed()
  }

  @Test
  fun emptyCustomSuggestions_listNotShown() {
    setField(suggestions = { emptyList() })
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).performTextInput("leuk")
    assertListClosed()
  }

  @Test
  fun clickingSuggestion_savesItsKey_showsItsNameAndClosesList() {
    setField()
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).performTextInput("hodg")
    composeTestRule.waitForIdle()
    assertEquals("Lymphoma – Hodgkin", CancerTypes.suggest("hodg", english).first())
    composeTestRule.onAllNodesWithTag(C.Tag.cancer_type_suggestion)[0].performClick()
    composeTestRule.waitForIdle()
    assertEquals("HODGKIN_LYMPHOMA", values.last())
    assertEquals("HODGKIN_LYMPHOMA", current)
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).assertTextContains("Lymphoma – Hodgkin")
    assertListClosed()
  }

  @Test
  @Config(qualifiers = "fr")
  fun french_typingAFrenchName_suggestsTheFrenchTypes() {
    setField()
    val cases =
        listOf(
            "sein" to listOf("Cancer du sein"),
            "poumon" to listOf("Cancer du poumon"),
            // Accents ignored; "Leucémie" itself is typed in full, so it isn't suggested
            "leucemie" to
                listOf(
                    "Leucémie aiguë lymphoblastique (LAL)",
                    "Leucémie aiguë myéloïde (LAM)",
                    "Leucémie lymphoïde chronique (LLC)",
                    "Leucémie myéloïde chronique (LMC)",
                ),
            "breast" to emptyList(),
        )
    for ((typed, expected) in cases) {
      composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).performTextReplacement(typed)
      composeTestRule.waitForIdle()
      assertEquals(typed, expected, suggestionTexts())
    }
  }

  @Test
  @Config(qualifiers = "fr")
  fun french_clickingSuggestion_savesItsKey_andShowsItsFrenchName() {
    setField()
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).performTextInput("sein")
    composeTestRule.waitForIdle()
    composeTestRule.onAllNodesWithTag(C.Tag.cancer_type_suggestion)[0].performClick()
    composeTestRule.waitForIdle()
    assertEquals("BREAST", current)
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).assertTextContains("Cancer du sein")
  }

  @Test
  @Config(qualifiers = "fr")
  fun french_typingANameInFull_savesItsKey() {
    setField()
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).performTextInput("cancer du sein")
    composeTestRule.waitForIdle()
    assertEquals("BREAST", current)
    // The field keeps the text as typed
    assertEquals("cancer du sein", fieldText())
    // Typing on makes it the user's own text again
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).performTextInput(" gauche")
    composeTestRule.waitForIdle()
    assertEquals("cancer du sein gauche", current)
  }

  @Test
  fun typingThroughAKey_keepsTheTypedText() {
    setField()
    // "BONE" is a type's key, but typed by hand it stays the user's own text
    typeCharByChar("BONE MARROW")
    assertEquals("BONE MARROW", current)
  }

  @Test
  @Config(qualifiers = "fr")
  fun french_typingAnEnglishName_keepsTheTypedText() {
    setField()
    // An English name reads as its type once saved, but the field doesn't turn it into French
    typeCharByChar("Bladder cancer")
    assertEquals("Bladder cancer", current)
  }

  @Test
  @Config(qualifiers = "fr")
  fun french_savedValue_isShownInFrench_orAsTyped() {
    setField()
    val cases =
        listOf(
            "BREAST" to "Cancer du sein",
            // Saved before types were saved by key
            "Breast cancer" to "Cancer du sein",
            "Cancer rare XYZ" to "Cancer rare XYZ",
        )
    for ((saved, shown) in cases) {
      current = saved
      composeTestRule.waitForIdle()
      composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).assertTextContains(shown)
    }
  }

  @Test
  fun clickingSecondSuggestion_selectsThatOne() {
    setField(suggestions = { if (it.isBlank()) emptyList() else listOf("Alpha", "Beta") })
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).performTextInput("zz")
    composeTestRule.waitForIdle()
    composeTestRule.onAllNodesWithTag(C.Tag.cancer_type_suggestion)[1].performClick()
    composeTestRule.waitForIdle()
    assertEquals("Beta", current)
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).assertTextContains("Beta")
    assertListClosed()
  }

  @Test
  fun freeText_isKeptAsTyped() {
    setField()
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).performTextInput("Rare cancer XYZ")
    composeTestRule.waitForIdle()
    assertEquals("Rare cancer XYZ", current)
    assertEquals("Rare cancer XYZ", values.last())
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).assertTextContains("Rare cancer XYZ")
  }

  @Test
  fun freeText_withSuggestionsShownButNotClicked_isKept() {
    setField()
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).performTextInput("leuk")
    composeTestRule.waitForIdle()
    assertEquals("leuk", current)
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).assertTextContains("leuk")
  }

  @Test
  fun customSuggestions_areDisplayedInGivenOrder() {
    val custom = listOf("Zeta tumor", "Alpha tumor", "Mid tumor")
    setField(suggestions = { if (it.isEmpty()) emptyList() else custom })
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).performTextInput("tu")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_suggestions).assertExists()
    suggestionNodes().assertCountEquals(3)
    assertEquals(custom, suggestionTexts())
  }

  @Test
  fun initialValue_isShownInField() {
    setField(initial = "Melanoma")
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).assertTextContains("Melanoma")
    assertListClosed()
  }

  @Test
  fun suggestionsTag_isPresentOnlyWhenOpen() {
    setField()
    composeTestRule.onAllNodes(hasTestTag(C.Tag.cancer_type_suggestions)).assertCountEquals(0)
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).performTextInput("breast")
    composeTestRule.waitForIdle()
    composeTestRule
        .onAllNodes(hasTestTag(C.Tag.cancer_type_suggestions), useUnmergedTree = true)
        .fetchSemanticsNodes()
        .let { assertTrue(it.isNotEmpty()) }
  }

  @Test
  fun disabledField_doesNotOfferSuggestions() {
    composeTestRule.setContent {
      CancerTypeField(
          value = "bre",
          onValueChange = { throw AssertionError("disabled") },
          enabled = false,
      )
    }
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).assertIsNotEnabled()
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_suggestions).assertDoesNotExist()
  }

  @Test
  fun field_isAsWideAsTheSpaceItIsGiven() {
    composeTestRule.setContent {
      CancerTypeField(value = "", onValueChange = {}, modifier = Modifier.width(300.dp))
    }

    // As wide as the other onboarding fields, not the text field's own minimum
    composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).assertWidthIsEqualTo(300.dp)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun suggestions_areAWhiteCard_inBothThemes() {
    var dark by mutableStateOf(false)
    composeTestRule.setContent {
      OncompanionTheme(darkTheme = dark) {
        CancerTypeField(value = current, onValueChange = { current = it })
      }
    }

    listOf(false to SurfaceContainerLowestLight, true to SurfaceContainerLowestDark).forEach {
        (isDark, white) ->
      dark = isDark
      current = ""
      composeTestRule.onNodeWithTag(C.Tag.cancer_type_field).performTextInput("Br")
      val menu = composeTestRule.onNodeWithTag(C.Tag.cancer_type_suggestions)
      val size = menu.getUnclippedBoundsInRoot()
      // The card's right edge, beside the items' text (design: M2, "Cancer type suggestions")
      assertSameColor(
          "menu, dark=$isDark",
          white,
          menu.colorAt(size.width - 4.dp, size.height / 2),
      )
    }
  }
}
