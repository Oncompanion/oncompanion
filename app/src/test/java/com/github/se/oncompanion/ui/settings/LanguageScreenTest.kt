// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>

package com.github.se.oncompanion.ui.settings

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertNoWordIsCut
import com.github.se.oncompanion.ui.assertTextIsNotClipped
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Exercises the locale choice, selection feedback, and French resource rendering. */
@RunWith(AndroidJUnit4::class)
class LanguageScreenTest {
  @get:Rule val compose = createComposeRule()

  @Test
  fun modelExposesTheSavedChoiceBeforeTheFirstResume() {
    val model = LanguageViewModel(FakeAppLocaleAdapter())

    assertEquals(AppLanguage.ENGLISH, model.uiState.value)
  }

  @Test
  fun pickerAppliesFrenchAndClearsTheOverrideWhenFollowingDevice() {
    val adapter = FakeAppLocaleAdapter()
    val model = LanguageViewModel(adapter)
    compose.setContent { OncompanionTheme { LanguageScreen({}, model) } }

    compose.onNodeWithTag(C.Tag.language_english).assertIsSelected()
    compose.onNodeWithTag(C.Tag.language_french).performClick().assertIsSelected()
    compose.runOnIdle { assertEquals(listOf(AppLanguage.FRENCH), adapter.applied) }
    compose.onNodeWithTag(C.Tag.language_device).performClick().assertIsSelected()
    compose.runOnIdle {
      assertEquals(listOf(AppLanguage.FRENCH, AppLanguage.FOLLOW_DEVICE), adapter.applied)
    }
  }

  @Test
  @Config(qualifiers = "en")
  fun choicesUseTheirOwnNamesAndReportTheSelectedOption() {
    val selected = mutableStateOf(AppLanguage.FOLLOW_DEVICE)
    var backs = 0
    compose.setContent {
      OncompanionTheme { LanguageContent(selected.value, { backs++ }) { selected.value = it } }
    }
    compose.onNodeWithTag(C.Tag.language_device).assertIsSelected()
    compose.onNodeWithText("English").assertIsDisplayed()
    compose.onNodeWithText("Français").performClick().assertIsSelected()
    compose.onNodeWithTag(C.Tag.language_english).performClick().assertIsSelected()
    compose.onNodeWithTag(C.Tag.language_device).performClick().assertIsSelected()
    compose.onNodeWithText("Preview").assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.settings_back).performClick()
    assertEquals(1, backs)
  }

  @Test
  @Config(qualifiers = "fr")
  fun frenchResourcesShowThePreviewAndKeepEndonyms() {
    compose.setContent { OncompanionTheme { LanguageContent(AppLanguage.FRENCH, {}) {} } }
    compose.onNodeWithText("Langue").assertIsDisplayed()
    compose.onNodeWithText("Suivre l’appareil").assertIsDisplayed()
    compose.onNodeWithText("English").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.language_french).assertIsSelected()
    compose.onNodeWithText("18 nov. 2026 · 14:30").performScrollTo().assertIsDisplayed()
  }

  @Test
  @Config(qualifiers = "fr-rCH")
  fun followingAFrenchDeviceStillShowsTheLocalizedPreview() {
    compose.setContent { OncompanionTheme { LanguageContent(AppLanguage.FOLLOW_DEVICE, {}) {} } }

    compose.onNodeWithTag(C.Tag.language_device).assertIsSelected()
    compose.onNodeWithText("18 nov. 2026 · 14:30").performScrollTo().assertIsDisplayed()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscapeAt200PercentKeepsChoicesAndBackReachable() = checkLargeTextChoices()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "fr-rCH-" + LANDSCAPE_PHONE)
  fun frenchLandscapeAt200PercentKeepsChoicesAndPreviewReadable() = checkLargeTextChoices()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun portraitAt200PercentKeepsChoicesReachable() = checkLargeTextChoices()

  private fun checkLargeTextChoices() {
    val selected = mutableStateOf(AppLanguage.FOLLOW_DEVICE)
    var backs = 0
    compose.setContent {
      OncompanionTheme {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
          LanguageContent(selected.value, { backs++ }) { selected.value = it }
        }
      }
    }
    for (tag in listOf(C.Tag.language_device, C.Tag.language_english, C.Tag.language_french)) {
      compose.onNodeWithTag(tag).performScrollTo().assertIsFullyVisible()
      compose.onNodeWithTag(tag).performClick().assertIsSelected()
    }
    for (label in listOf("English", "Français")) {
      val text = compose.onNodeWithText(label, useUnmergedTree = true)
      text.performScrollTo().assertIsFullyVisible()
      text.assertNoWordIsCut()
      text.assertTextIsNotClipped()
    }
    if (
        androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
            .resources
            .configuration
            .locales[0]
            .language == "fr"
    ) {
      compose.onNodeWithText("18 nov. 2026 · 14:30").performScrollTo().assertIsFullyVisible()
    }
    val texts =
        compose.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult),
            useUnmergedTree = true,
        )
    for (index in 0 until texts.fetchSemanticsNodes().size) {
      texts[index].assertTextIsNotClipped()
    }
    compose.onNodeWithTag(C.Tag.settings_back).assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.settings_back).performClick()
    assertEquals(1, backs)
  }
}

private class FakeAppLocaleAdapter : AppLocaleAdapter {
  val applied = mutableListOf<AppLanguage>()

  override fun current() = AppLanguage.ENGLISH

  override fun apply(language: AppLanguage) {
    applied.add(language)
  }
}
