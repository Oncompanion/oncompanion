// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.navigation.NavHostController
import androidx.navigation.testing.TestNavHostController
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.symptom.FakeSymptomRepository
import com.github.se.oncompanion.model.symptom.Severity
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.SMALL_LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertDrawsIcon
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertIsWholeOnOneLine
import com.github.se.oncompanion.ui.assertNoWordIsCut
import com.github.se.oncompanion.ui.assertTextInside
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.navigation.NavigationActions
import com.github.se.oncompanion.ui.navigation.Screen
import com.github.se.oncompanion.ui.theme.Spacing
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of [SymptomJournalScreen]. */
@RunWith(AndroidJUnit4::class)
class SymptomJournalScreenTest {

  // An activity, so the rotation test can recreate it
  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  private val context: Context = ApplicationProvider.getApplicationContext()

  private val fatigue =
      SymptomEntry(
          id = "fatigue",
          types = listOf(SymptomType.FATIGUE),
          intensity = 7,
          occurredAt = Instant.parse("2026-10-05T14:30:00Z"),
      )
  private val fever =
      SymptomEntry(
          id = "fever",
          types = listOf(SymptomType.FEVER, SymptomType.HEADACHE),
          intensity = 2,
          occurredAt = Instant.parse("2026-10-03T08:05:00Z"),
      )

  /** Monday 5 October 2026. */
  private val today = LocalDate.of(2026, 10, 5)

  private val loaded =
      SymptomJournalUiState(today = today, isLoading = false, canAdd = true, canOpenSummary = true)

  private fun day(date: LocalDate, vararg entries: Pair<SymptomEntry, String>) =
      JournalDay(date, entries.map { (entry, time) -> JournalEntry(entry, LocalTime.parse(time)) })

  /** Fatigue today at 14:30, fever and headache on Saturday at 08:05. */
  private val filled =
      loaded.copy(
          days =
              listOf(
                  day(today, fatigue to "14:30"),
                  day(LocalDate.of(2026, 10, 3), fever to "08:05"),
              )
      )

  /** Records navigation instead of navigating. */
  private class RecordingNavigationActions(navController: NavHostController) :
      NavigationActions(navController) {
    val opened = mutableListOf<String>()
    var backCount = 0

    override fun navigateTo(screen: String) {
      opened += screen
    }

    override fun goBack() {
      backCount++
    }
  }

  private fun setContent(
      state: SymptomJournalUiState,
      onBack: () -> Unit = {},
      onEntryClick: (String) -> Unit = {},
      onAddClick: () -> Unit = {},
      onRetry: () -> Unit = {},
  ) {
    composeTestRule.setContent {
      SymptomJournalContent(
          uiState = state,
          onBack = onBack,
          onEntryClick = onEntryClick,
          onAddClick = onAddClick,
          onRetry = onRetry,
      )
    }
  }

  // ----- States -----

  @Test
  fun loading_showsOnlyTheProgress() {
    setContent(SymptomJournalUiState(today = today))

    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_loading).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_list).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_empty).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_error).assertDoesNotExist()
  }

  @Test
  fun empty_showsTheEmptyState() {
    setContent(loaded)

    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_empty).assertIsDisplayed()
    composeTestRule.assertTextInside(
        context.getString(R.string.symptom_journal_empty_title),
        C.Tag.symptom_journal_empty,
    )
    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_retry).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_list).assertDoesNotExist()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE, fontScale = 2f)
  fun error_at200PercentInShortLandscape_canScrollToRetry() {
    var retries = 0
    setContent(loaded.copy(hasError = true), onRetry = { retries++ })

    val retry = composeTestRule.onNodeWithTag(C.Tag.symptom_journal_retry)
    retry.performScrollTo().assertIsFullyVisible()
    retry.performClick()
    assertEquals(1, retries)
  }

  @Test
  fun error_showsRetry_whichCallsBack() {
    var retries = 0
    setContent(loaded.copy(hasError = true), onRetry = { retries++ })

    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_error).assertIsDisplayed()
    composeTestRule.assertTextInside(
        context.getString(R.string.symptom_journal_error_title),
        C.Tag.symptom_journal_error,
    )
    composeTestRule.assertTextInside(
        context.getString(R.string.symptom_error_hint),
        C.Tag.symptom_journal_error,
    )
    // A load error isn't a connection problem: offline, Firestore serves its cache
    composeTestRule
        .onNode(hasText("connection", substring = true, ignoreCase = true), useUnmergedTree = true)
        .assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_retry).performClick()
    assertEquals(1, retries)
  }

  @Test
  fun filled_showsEachEntry_withTypeSeverityAndTime() {
    setContent(filled)

    val fatigueTag = C.Tag.symptomJournalItem("fatigue")
    composeTestRule.onNodeWithTag(fatigueTag).assertIsDisplayed()
    composeTestRule.assertTextInside("Fatigue", fatigueTag)
    composeTestRule.assertTextInside("2:30 PM", fatigueTag)
    composeTestRule.assertTextInside("Severe", fatigueTag)
    composeTestRule
        .onNode(
            hasText(context.getString(R.string.symptom_intensity_value, 7)) and
                hasAnyAncestor(hasTestTag(fatigueTag)),
            useUnmergedTree = true,
        )
        .assertDoesNotExist()

    val feverTag = C.Tag.symptomJournalItem("fever")
    composeTestRule.assertTextInside("Fever, Headache", feverTag)
    composeTestRule.assertTextInside("8:05 AM", feverTag)
    composeTestRule.assertTextInside("Mild", feverTag)

    composeTestRule.onAllNodesWithTag(fatigueTag).assertCountEquals(1)
    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_empty).assertDoesNotExist()
  }

  @Test
  fun entryWithoutIntensity_showsNoSeverity() {
    setContent(loaded.copy(days = listOf(day(today, fatigue.copy(intensity = null) to "14:30"))))

    val fatigueTag = C.Tag.symptomJournalItem("fatigue")
    composeTestRule.assertTextInside("Fatigue", fatigueTag)
    composeTestRule.assertTextInside("2:30 PM", fatigueTag)
    Severity.entries.forEach { severity ->
      composeTestRule
          .onNode(
              hasText(context.getString(severity.label)) and hasAnyAncestor(hasTestTag(fatigueTag)),
              useUnmergedTree = true,
          )
          .assertDoesNotExist()
    }
  }

  /** Shows only [entry], today at 14:30. */
  private fun setSingleEntry(entry: SymptomEntry) =
      setContent(loaded.copy(days = listOf(day(today, entry to "14:30"))))

  @Test
  fun entryWithSeverityAndNotes_showsBoth() {
    setSingleEntry(fatigue.copy(notes = "After the walk"))

    composeTestRule.assertTextInside("Severe · After the walk", C.Tag.symptomJournalItem("fatigue"))
  }

  /** French strength adjectives agree with the intensity label and keep custom spelling. */
  @Test
  @Config(qualifiers = "fr-rCH")
  fun frenchStrengthsAgreeWithIntensityAndKeepCustomSpelling() {
    setSingleEntry(
        fatigue.copy(
            types = listOf(SymptomType.OTHER, SymptomType.NAUSEA, SymptomType.PAIN),
            otherName = "mes crampes",
            intensity = null,
            strengths =
                mapOf(SymptomType.OTHER to 1, SymptomType.NAUSEA to 8, SymptomType.PAIN to 5),
            notes = null,
        )
    )
    // Below the week's card and the summary button
    composeTestRule
        .onNodeWithTag(C.Tag.symptom_journal_list)
        .performScrollToNode(hasTestTag(C.Tag.symptomJournalItem("fatigue")))

    composeTestRule.assertTextInside(
        "mes crampes · intensité légère · Nausées · intensité forte · Douleur · intensité modérée",
        C.Tag.symptomJournalItem("fatigue"),
    )
  }

  @Test
  fun eachStrength_isSaidInWords_inTheOrderPicked_beforeTheNotes() {
    val two = listOf(SymptomType.FATIGUE, SymptomType.NAUSEA)
    val cases =
        listOf(
            fatigue.copy(
                id = "both",
                types = two,
                intensity = null,
                strengths = mapOf(SymptomType.NAUSEA to 2, SymptomType.FATIGUE to 5),
                notes = "Tired all afternoon",
            ) to "Moderate fatigue · mild nausea · Tired all afternoon",
            // A symptom without a strength is only in the title
            fatigue.copy(
                id = "one",
                types = two,
                intensity = null,
                strengths = mapOf(SymptomType.NAUSEA to 8),
                notes = null,
            ) to "Severe nausea",
            // "Other" keeps its name as typed
            fatigue.copy(
                id = "other",
                types = listOf(SymptomType.OTHER),
                otherName = "Hiccups",
                intensity = null,
                strengths = mapOf(SymptomType.OTHER to 1),
                notes = null,
            ) to "Mild Hiccups",
            // An intensity an older app version left beside the strengths isn't said
            fatigue.copy(
                id = "leftover",
                types = listOf(SymptomType.PAIN),
                intensity = 9,
                strengths = mapOf(SymptomType.PAIN to 4),
                notes = null,
            ) to "Moderate pain",
        )
    setContent(
        loaded.copy(days = listOf(day(today, *cases.map { it.first to "14:30" }.toTypedArray())))
    )

    for ((entry, summary) in cases) {
      composeTestRule.assertTextInside(summary, C.Tag.symptomJournalItem(entry.id))
    }
    composeTestRule
        .onNode(
            // In lower case after the first symptom
            hasText(
                context.getString(Severity.SEVERE.label),
                substring = true,
                ignoreCase = true,
            ) and hasAnyAncestor(hasTestTag(C.Tag.symptomJournalItem("leftover"))),
            useUnmergedTree = true,
        )
        .assertDoesNotExist()
  }

  @Test
  fun entryWithNotesButNoIntensity_showsOnlyTheNotes() {
    setSingleEntry(fatigue.copy(intensity = null, notes = "After the walk"))

    composeTestRule.assertTextInside("After the walk", C.Tag.symptomJournalItem("fatigue"))
  }

  @Test
  fun otherEntry_showsItsName() {
    setSingleEntry(
        fatigue.copy(types = listOf(SymptomType.FATIGUE, SymptomType.OTHER), otherName = "Hiccups")
    )

    composeTestRule.assertTextInside("Fatigue, Hiccups", C.Tag.symptomJournalItem("fatigue"))
  }

  @Test
  fun otherEntry_fromBeforeItCouldBeNamed_staysOther_withItsNotes() {
    setSingleEntry(
        fatigue.copy(types = listOf(SymptomType.FATIGUE, SymptomType.OTHER), notes = "Hiccups")
    )

    val fatigueTag = C.Tag.symptomJournalItem("fatigue")
    composeTestRule.assertTextInside("Fatigue, Other", fatigueTag)
    composeTestRule.assertTextInside("Severe · Hiccups", fatigueTag)
  }

  @Test
  fun notes_showOnlyTheirFirstNonBlankLine() {
    setSingleEntry(fatigue.copy(notes = "\n  Hiccups since lunch  \nThey stopped at 3 pm"))

    composeTestRule.assertTextInside(
        "Severe · Hiccups since lunch",
        C.Tag.symptomJournalItem("fatigue"),
    )
  }

  @Test
  fun blankNotes_areNotShown() {
    setSingleEntry(fatigue.copy(notes = "   "))

    composeTestRule.assertTextInside("Severe", C.Tag.symptomJournalItem("fatigue"))
  }

  @Test
  @Config(qualifiers = "fr-rCH")
  fun olderDayHeadingUsesTheFrenchDate() {
    val saturday = LocalDate.of(2026, 10, 3)
    setContent(loaded.copy(days = listOf(day(saturday, fatigue to "14:30"))))

    composeTestRule
        .onNodeWithTag(C.Tag.symptomJournalDay(saturday.toString()))
        .performScrollTo()
        .assertTextEquals("3 oct. 2026")
        .assert(isHeading())
  }

  @Test
  fun days_areTodayYesterdayOrTheirDate_inTheGivenOrder() {
    val entries = (1..5).map { fatigue.copy(id = "s$it") }
    setContent(
        loaded.copy(
            days =
                listOf(
                    day(today, entries[0] to "14:30"),
                    day(today.minusDays(1), entries[1] to "19:10", entries[2] to "13:45"),
                    day(LocalDate.of(2026, 9, 28), entries[3] to "21:30"),
                    day(LocalDate.of(2025, 12, 31), entries[4] to "02:15"),
                )
        )
    )

    val headers =
        listOf(
            "2026-10-05" to "Today",
            "2026-10-04" to "Yesterday",
            "2026-09-28" to "Sep 28, 2026",
            "2025-12-31" to "Dec 31, 2025",
        )
    headers.forEach { (date, text) ->
      // Older days are below the screen, not composed until the list scrolls to them
      composeTestRule
          .onNodeWithTag(C.Tag.symptom_journal_list)
          .performScrollToNode(hasTestTag(C.Tag.symptomJournalDay(date)))
      composeTestRule
          .onNodeWithTag(C.Tag.symptomJournalDay(date))
          .assertTextEquals(text)
          .assert(isHeading())
    }
    // Headers come before their entries, newest day first (all fit on the screen: no scrolling)
    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_list).performScrollToIndex(0)
    val positions =
        listOf(
                C.Tag.symptomJournalDay("2026-10-05"),
                C.Tag.symptomJournalItem("s1"),
                C.Tag.symptomJournalDay("2026-10-04"),
                C.Tag.symptomJournalItem("s2"),
                C.Tag.symptomJournalItem("s3"),
            )
            .map { composeTestRule.onNodeWithTag(it).fetchSemanticsNode().positionInRoot.y }
    assertEquals(positions.sorted(), positions)
  }

  @Test
  fun tappingAnEntry_opensIt() {
    val clicked = mutableListOf<String>()
    setContent(filled, onEntryClick = { clicked += it })

    composeTestRule.onNodeWithTag(C.Tag.symptomJournalItem("fever")).performClick()

    assertEquals(listOf("fever"), clicked)
  }

  @Test
  fun eachEntry_endsWithAChevron_andScreenReadersHearAButtonThatOpensIt() {
    val clicked = mutableListOf<String>()
    setContent(filled, onEntryClick = { clicked += it })

    for (id in listOf("fatigue", "fever")) {
      composeTestRule
          .onNode(
              hasTestTag(C.Tag.symptomJournalChevron(id)) and
                  hasAnyAncestor(hasTestTag(C.Tag.symptomJournalItem(id))),
              useUnmergedTree = true,
          )
          .assertIsDisplayed()
      composeTestRule
          .onNodeWithTag(C.Tag.symptomJournalItem(id))
          .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
          .assert(
              SemanticsMatcher("click label is 'Open'") {
                it.config.getOrNull(SemanticsActions.OnClick)?.label == "Open"
              }
          )
          .performSemanticsAction(SemanticsActions.OnClick)
    }

    assertEquals(listOf("fatigue", "fever"), clicked)
  }

  // Native graphics, so the texts have their real size
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w411dp-h891dp", fontScale = 2f)
  fun at200PercentFont_theTimeStaysWholeBesideTheChevron() = assertTimeBesideChevron()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun inLandscape_theTimeStaysWholeBesideTheChevron() = assertTimeBesideChevron()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w411dp-h891dp", fontScale = 2f)
  fun at200PercentFont_theTimeGoesAboveTheTitle_whoseWordsStayWhole() = assertTimeAboveTheTitle()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE, fontScale = 2f)
  fun inLandscapeAt200PercentFont_theTimeGoesAboveTheTitle_whoseWordsStayWhole() =
      assertTimeAboveTheTitle()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun atTheDefaultFont_theTimeStaysBesideTheTitle() {
    setSingleEntry(breathless)
    val (title, time) = titleAndTime()

    assertTrue("The time is after the title", time.left >= title.right)
    assertTrue("The time is on the title's line", time.top < title.bottom)
  }

  /** Fatigue and breathlessness, whose long name a narrow title would cut. */
  private val breathless =
      fatigue.copy(types = listOf(SymptomType.FATIGUE, SymptomType.BREATHLESSNESS))

  /** A text of [breathless]'s row. */
  private fun inBreathlessRow(text: String) =
      composeTestRule.onNode(
          hasText(text) and hasAnyAncestor(hasTestTag(C.Tag.symptomJournalItem("fatigue"))),
          useUnmergedTree = true,
      )

  /** Where the title and the time of [breathless] are drawn. */
  private fun titleAndTime(): Pair<DpRect, DpRect> =
      inBreathlessRow("Fatigue, Breathlessness").getBoundsInRoot() to
          inBreathlessRow("2:30 PM").getBoundsInRoot()

  /** The time and the chevron are above the title, the chevron still at the row's end. */
  private fun assertTimeAboveTheTitle() {
    setSingleEntry(breathless)
    scrollTo("fatigue")
    val (title, time) = titleAndTime()

    inBreathlessRow("Fatigue, Breathlessness").assertNoWordIsCut()
    assertTrue("The time is above the title", time.bottom <= title.top)
    val chevron =
        composeTestRule
            .onNodeWithTag(C.Tag.symptomJournalChevron("fatigue"), useUnmergedTree = true)
            .getBoundsInRoot()
    val row = composeTestRule.onNodeWithTag(C.Tag.symptomJournalItem("fatigue")).getBoundsInRoot()
    assertTrue("The chevron is above the title", chevron.bottom <= title.top)
    assertEquals(
        "The chevron ends the row",
        (row.right - Spacing.lg).value,
        chevron.right.value,
        1f,
    )
  }

  /** A long title and notes squeeze the row: the time stays on one line, before the chevron. */
  private fun assertTimeBesideChevron() {
    setSingleEntry(threeSymptoms.copy(notes = "Woke up twice in the night and felt sick at dawn"))
    scrollTo("fatigue")
    val row = C.Tag.symptomJournalItem("fatigue")

    val time =
        composeTestRule.onNode(
            hasText("2:30 PM") and hasAnyAncestor(hasTestTag(row)),
            useUnmergedTree = true,
        )
    time.assertIsFullyVisible()
    time.assertIsWholeOnOneLine()
    val chevron =
        composeTestRule.onNodeWithTag(
            C.Tag.symptomJournalChevron("fatigue"),
            useUnmergedTree = true,
        )
    chevron.assertIsFullyVisible()
    val rowBounds = composeTestRule.onNodeWithTag(row).getBoundsInRoot()
    assertTrue(
        "The chevron follows the time",
        time.getBoundsInRoot().right <= chevron.getBoundsInRoot().left,
    )
    assertTrue("The chevron is inside the row", chevron.getBoundsInRoot().right <= rowBounds.right)
  }

  @Test
  fun backButton_callsBack() {
    var backs = 0
    setContent(loaded, onBack = { backs++ })

    composeTestRule.onNodeWithTag(C.Tag.symptom_back_button).performClick()

    assertEquals(1, backs)
  }

  @Test
  fun addButton_isShownWhenEmpty_andOpensTheAddScreen() {
    var adds = 0
    setContent(loaded, onAddClick = { adds++ })

    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_add).assertIsDisplayed().performClick()

    assertEquals(1, adds)
  }

  @Test
  fun addButton_isShownWithEntries() {
    setContent(filled)

    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_add).assertIsDisplayed()
  }

  @Test
  fun summaryButton_isShownToThePatient_andOpensTheSummary() {
    var summaries = 0
    composeTestRule.setContent {
      SymptomJournalContent(
          uiState = filled,
          onBack = {},
          onEntryClick = {},
          onAddClick = {},
          onRetry = {},
          onSummaryClick = { summaries++ },
      )
    }

    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_summary).assertIsDisplayed().performClick()

    assertEquals(1, summaries)
  }

  @Test
  fun addButton_isShownAfterAnError() {
    setContent(loaded.copy(hasError = true))

    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_add).assertIsDisplayed()
  }

  // ----- With the ViewModel -----

  @Test
  fun screen_showsTheJournal_andNavigates() {
    val repository = FakeSymptomRepository().apply { seed("alice", fatigue) }
    val auth =
        FakeAuthRepository(onSignIn = { AuthUser(uid = "alice") }).also {
          runBlocking { it.signInWithGoogle("token") }
        }
    val viewModel = SymptomJournalViewModel(auth, repository)
    lateinit var navigationActions: RecordingNavigationActions
    composeTestRule.setContent {
      navigationActions = RecordingNavigationActions(TestNavHostController(LocalContext.current))
      SymptomJournalScreen(navigationActions = navigationActions, viewModel = viewModel)
    }

    composeTestRule.onNodeWithTag(C.Tag.symptomJournalItem("fatigue")).performClick()
    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_add).performClick()
    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_summary).performClick()
    composeTestRule.onNodeWithTag(C.Tag.symptom_back_button).performClick()

    composeTestRule.runOnIdle {
      assertEquals(
          listOf(Screen.symptomDetail("fatigue"), Screen.symptomAdd(), Screen.symptomSummary()),
          navigationActions.opened,
      )
      assertEquals(1, navigationActions.backCount)
    }
  }

  @Test
  fun screen_retryAfterError_showsTheJournal() {
    val repository =
        FakeSymptomRepository().apply {
          seed("alice", fatigue)
          observeError = IllegalStateException("no cache")
        }
    val auth =
        FakeAuthRepository(onSignIn = { AuthUser(uid = "alice") }).also {
          runBlocking { it.signInWithGoogle("token") }
        }
    val viewModel = SymptomJournalViewModel(auth, repository)
    composeTestRule.setContent {
      SymptomJournalScreen(
          navigationActions = NavigationActions(TestNavHostController(LocalContext.current)),
          viewModel = viewModel,
      )
    }
    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_error).assertIsDisplayed()

    repository.observeError = null
    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_retry).performClick()

    composeTestRule.onNodeWithTag(C.Tag.symptomJournalItem("fatigue")).assertIsDisplayed()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun screen_keepsTheEntriesAndTheScrollPosition_acrossARotation() {
    // Enough entries to scroll in landscape, the newest (e0) first
    val entries =
        (0 until 12).map { i ->
          fatigue.copy(id = "e$i", occurredAt = fatigue.occurredAt.minusSeconds(3600L * i))
        }
    val repository = FakeSymptomRepository().apply { seed("alice", *entries.toTypedArray()) }
    val auth =
        FakeAuthRepository(onSignIn = { AuthUser(uid = "alice") }).also {
          runBlocking { it.signInWithGoogle("token") }
        }
    val viewModel = SymptomJournalViewModel(auth, repository)
    val showScreen = {
      composeTestRule.activity.setContent {
        SymptomJournalScreen(
            navigationActions = NavigationActions(TestNavHostController(LocalContext.current)),
            viewModel = viewModel,
        )
      }
    }
    composeTestRule.runOnUiThread(showScreen)
    composeTestRule
        .onNodeWithTag(C.Tag.symptom_journal_list)
        .performScrollToNode(hasTestTag(C.Tag.symptomJournalItem("e11")))

    // Rotating recreates the activity, but the screen's ViewModel survives it
    composeTestRule.activityRule.scenario.recreate()
    composeTestRule.runOnUiThread(showScreen)
    composeTestRule.waitForIdle()

    // Still scrolled to the oldest entry, not back at the top
    composeTestRule.onNodeWithTag(C.Tag.symptomJournalItem("e11")).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptomJournalItem("e0")).assertIsNotDisplayed()
  }

  // ----- Caregiver mode -----

  private fun setCaregiverContent(state: SymptomJournalUiState) {
    composeTestRule.setContent {
      SymptomJournalContent(
          uiState = state,
          onBack = {},
          onEntryClick = {},
          onAddClick = {},
          onRetry = {},
          caregiverOf = "Anne",
      )
    }
  }

  @Test
  fun caregiver_seesThePatientsJournal_withoutTheAddOrSummaryButtons() {
    setCaregiverContent(filled.copy(canAdd = false, canOpenSummary = false))

    composeTestRule.onNodeWithTag(C.Tag.symptomJournalItem("fatigue")).assertIsDisplayed()
    composeTestRule.onNodeWithText("Anne's journal").assertIsDisplayed()
    composeTestRule.onNodeWithText(context.getString(R.string.symptoms_title)).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_add).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_summary).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.not_shared).assertDoesNotExist()
  }

  @Test
  fun caregiver_symptomsNotShared_saysSo_insteadOfAnEmptyJournal() {
    setCaregiverContent(loaded.copy(isNotShared = true, canAdd = false))

    composeTestRule.onNodeWithText("Anne doesn't share Symptoms with you").assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_empty).assertDoesNotExist()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun caregiver_symptomsNotShared_isFullyVisibleInLandscape() {
    setCaregiverContent(loaded.copy(isNotShared = true, canAdd = false))

    composeTestRule.onNodeWithTag(C.Tag.not_shared).assertIsFullyVisible()
  }

  @Test
  fun caregiver_emptyOrFailingJournal_namesThePatient() {
    val cases =
        listOf(
            loaded.copy(canAdd = false) to
                "The symptoms logged for Anne will appear here, newest first.",
            loaded.copy(hasError = true, canAdd = false) to "Couldn't load Anne's symptoms",
        )
    var state by mutableStateOf(cases.first().first)
    composeTestRule.setContent {
      SymptomJournalContent(
          uiState = state,
          onBack = {},
          onEntryClick = {},
          onAddClick = {},
          onRetry = {},
          caregiverOf = "Anne",
      )
    }

    for ((next, message) in cases) {
      composeTestRule.runOnIdle { state = next }
      composeTestRule.onNodeWithText(message).assertIsDisplayed()
      for (patientText in
          listOf(R.string.symptom_journal_error_title, R.string.symptom_journal_empty_hint)) {
        composeTestRule.onNodeWithText(context.getString(patientText)).assertDoesNotExist()
      }
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun caregiver_longJournal_endsWithoutTheAddButtonsSpace() {
    // Enough entries to scroll in landscape, the newest first
    val entries =
        (0 until 12).map { i -> JournalEntry(fatigue.copy(id = "e$i"), LocalTime.of(20 - i, 0)) }
    setCaregiverContent(loaded.copy(days = listOf(JournalDay(today, entries)), canAdd = false))

    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_list).performScrollToIndex(entries.size)

    val list = composeTestRule.onNodeWithTag(C.Tag.symptom_journal_list).getBoundsInRoot()
    val last = composeTestRule.onNodeWithTag(C.Tag.symptomJournalItem("e11")).getBoundsInRoot()
    // Without the add button, no room is kept for it under the last entry
    assertTrue("gap ${list.bottom - last.bottom}", list.bottom - last.bottom < 24.dp)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun longJournal_lastEntryEndsAboveTheAddButton() {
    val entries =
        (0 until 12).map { i -> JournalEntry(fatigue.copy(id = "e$i"), LocalTime.of(20 - i, 0)) }
    setContent(loaded.copy(days = listOf(JournalDay(today, entries))))

    // The week card and the day's header come before the entries
    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_list).performScrollToIndex(entries.size + 1)

    val last = composeTestRule.onNodeWithTag(C.Tag.symptomJournalItem("e11")).getBoundsInRoot()
    val add = composeTestRule.onNodeWithTag(C.Tag.symptom_journal_add).getBoundsInRoot()
    assertTrue("last ends at ${last.bottom}, button starts at ${add.top}", last.bottom <= add.top)
  }

  @Test
  fun caregiver_allowedToAdd_seesTheAddButton_andWhoAddedEachEntry() {
    val signed = fatigue.copy(addedBy = "caregiver", addedByName = "Sam")
    setCaregiverContent(
        loaded.copy(
            days =
                listOf(
                    JournalDay(
                        today,
                        // The name shown differs from the stored one: the screen must show it
                        listOf(JournalEntry(signed, java.time.LocalTime.of(14, 30), "Robert")),
                    )
                ),
            canAdd = true,
        )
    )

    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_add).assertIsDisplayed()
    composeTestRule.onNodeWithText("Added by Robert", useUnmergedTree = true).assertExists()
  }

  @Test
  fun weekCard_hint_namesThePatient_forTheirCaregiver_andSaysYourOwnWordsToThePatient() {
    val state = filled.copy(days = listOf(day(today, fatigue to "14:30")))
    val patientHint = context.getString(R.string.symptom_week_hint)
    val caregiverHint = context.getString(R.string.symptom_week_hint_for, "Anne")
    val cases =
        listOf(null to (patientHint to caregiverHint), "Anne" to (caregiverHint to patientHint))
    var caregiverOf by mutableStateOf<String?>(null)
    composeTestRule.setContent {
      SymptomJournalContent(
          uiState = state,
          onBack = {},
          onEntryClick = {},
          onAddClick = {},
          onRetry = {},
          caregiverOf = caregiverOf,
      )
    }

    for ((patient, hints) in cases) {
      composeTestRule.runOnIdle { caregiverOf = patient }
      val (shown, hidden) = hints
      composeTestRule.assertTextInside(shown, C.Tag.symptom_journal_week)
      composeTestRule.onNodeWithText(hidden).assertDoesNotExist()
    }
  }

  @Test
  fun weekCard_summarisesTheWeek_withABarPerDay() {
    // Monday 5 October: fatigue 7/10 today; the fever on Saturday 3 is last week's
    val state =
        filled.copy(
            days =
                listOf(
                    day(
                        today,
                        fatigue to "14:30",
                        fatigue.copy(id = "f2", intensity = null) to "09:00",
                    ),
                    day(LocalDate.of(2026, 10, 3), fever to "08:05"),
                )
        )
    setContent(state)

    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_week).assertIsDisplayed()
    composeTestRule.assertTextInside("This week", C.Tag.symptom_journal_week)
    composeTestRule.assertTextInside("2 entries · Most often: Fatigue", C.Tag.symptom_journal_week)
    val descriptions =
        listOf(
            "2026-10-05" to "Monday, Severe",
            "2026-10-06" to "Tuesday, nothing logged",
            "2026-10-11" to "Sunday, nothing logged",
        )
    for ((date, description) in descriptions) {
      composeTestRule
          .onNodeWithTag(C.Tag.symptomJournalWeekDay(date), useUnmergedTree = true)
          .assert(hasContentDescription(description))
    }
  }

  @Test
  fun weekCard_symptomsLoggedEquallyOften_givesOnlyTheCount() {
    // Fatigue and pain, once each this week: neither is singled out
    setContent(
        loaded.copy(
            days =
                listOf(
                    day(
                        today,
                        fatigue to "14:30",
                        fatigue.copy(id = "pain", types = listOf(SymptomType.PAIN)) to "09:00",
                    )
                )
        )
    )

    composeTestRule.assertTextInside("2 entries", C.Tag.symptom_journal_week)
    // Without a symptom's name, so whichever it would single out
    val mostOften = context.resources.getQuantityString(R.plurals.symptom_week_summary, 2, 2, "")
    composeTestRule
        .onNode(
            hasText(mostOften, substring = true) and
                hasAnyAncestor(hasTestTag(C.Tag.symptom_journal_week)),
            useUnmergedTree = true,
        )
        .assertDoesNotExist()
  }

  @Test
  fun weekCard_barsGrowWithTheIntensity_andADayWithoutOneIsMarkedApart() {
    // Sunday 11: Mon 1/10, Tue 4/10, Wed 10/10, Thu without an intensity, Fri nothing
    val days =
        listOf(1, 4, 10, null)
            .mapIndexed { i, intensity ->
              day(
                  today.plusDays(i.toLong()),
                  fatigue.copy(id = "e$i", intensity = intensity) to "12:00",
              )
            }
            .reversed()
    setContent(loaded.copy(today = today.plusDays(6), days = days))

    fun bar(day: Long) =
        composeTestRule
            .onNodeWithTag(
                C.Tag.symptomJournalWeekBar(today.plusDays(day).toString()),
                useUnmergedTree = true,
            )
            .getBoundsInRoot()
    val (mild, moderate, severe) = (0L..2L).map { bar(it).height }
    assertTrue("$mild < $moderate < $severe", mild < moderate && moderate < severe)
    // A day logged without an intensity doesn't look like a day with nothing logged
    assertTrue("${bar(3)} vs ${bar(4)}", bar(3).height > bar(4).height)
  }

  @Test
  fun weekCard_nothingLoggedThisWeek_summarizesLastWeek() {
    // Monday 5 October, nothing yet: last week ran from Monday 28 September to Sunday 4 October
    setContent(
        filled.copy(
            days =
                listOf(
                    day(LocalDate.of(2026, 10, 4), fever to "08:05"),
                    day(LocalDate.of(2026, 9, 28), fatigue to "14:30"),
                )
        )
    )

    composeTestRule.assertTextInside("Last week", C.Tag.symptom_journal_week)
    composeTestRule.assertTextInside("2 entries", C.Tag.symptom_journal_week)
    composeTestRule
        .onNode(
            hasText(context.getString(R.string.symptom_week_title)) and
                hasAnyAncestor(hasTestTag(C.Tag.symptom_journal_week)),
            useUnmergedTree = true,
        )
        .assertDoesNotExist()
    composeTestRule
        .onNodeWithTag(C.Tag.symptomJournalWeekDay("2026-09-28"), useUnmergedTree = true)
        .assert(hasContentDescription("Monday, Severe"))
  }

  @Test
  fun weekCard_isHiddenWhenNothingWasLoggedThisWeekOrLastWeek() {
    setContent(filled.copy(days = listOf(day(LocalDate.of(2026, 9, 27), fatigue to "14:30"))))

    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_week).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_list).assertIsDisplayed()
  }

  @Test
  fun weekCard_aDayLoggedWithoutAnIntensity_isNotADayWithoutSymptoms() {
    setContent(filled.copy(days = listOf(day(today, fatigue.copy(intensity = null) to "14:30"))))

    composeTestRule
        .onNodeWithTag(C.Tag.symptomJournalWeekDay("2026-10-05"), useUnmergedTree = true)
        .assert(hasContentDescription("Monday, logged without an intensity"))
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun weekCard_isFullyVisibleInLandscape() {
    setContent(filled)

    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_week).assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w411dp-h891dp", fontScale = 2f)
  fun weekCard_isFullyVisibleAt200PercentFont() {
    setContent(filled)

    composeTestRule.onNodeWithTag(C.Tag.symptom_journal_week).assertIsFullyVisible()
  }

  // ----- Icons -----

  private fun scrollTo(entryId: String) {
    composeTestRule
        .onNodeWithTag(C.Tag.symptom_journal_list)
        .performScrollToNode(hasTestTag(C.Tag.symptomJournalItem(entryId)))
  }

  private fun icon(entryId: String, type: SymptomType) =
      composeTestRule.onNode(
          hasTestTag(C.Tag.symptomIcon(type.name)) and
              hasAnyAncestor(hasTestTag(C.Tag.symptomJournalItem(entryId))),
          useUnmergedTree = true,
      )

  private fun more(entryId: String) =
      composeTestRule.onNodeWithTag(C.Tag.symptomJournalMore(entryId), useUnmergedTree = true)

  private data class Case(
      val entry: SymptomEntry,
      val first: SymptomType,
      val drawn: Int,
      val count: String?,
  )

  private val threeSymptoms =
      fatigue.copy(types = listOf(SymptomType.NAUSEA, SymptomType.FATIGUE, SymptomType.PAIN))

  @Test
  // Native graphics, so the icons are drawn
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun eachRow_showsItsFirstSymptomsIcon_andHowManyMoreItHas() {
    val one = fatigue.copy(id = "one")
    val three = threeSymptoms.copy(id = "three")
    val other = fatigue.copy(id = "other", types = listOf(SymptomType.OTHER), otherName = "Hiccups")
    setContent(
        loaded.copy(days = listOf(day(today, one to "14:30", three to "12:00", other to "09:00")))
    )

    val cases =
        listOf(
            Case(one, SymptomType.FATIGUE, R.drawable.ic_symptom_fatigue, null),
            Case(three, SymptomType.NAUSEA, R.drawable.ic_symptom_nausea, "+2"),
            // "Other" draws the heart: the check-in's dots would read as more symptoms
            Case(other, SymptomType.OTHER, R.drawable.ic_symptoms, null),
        )
    for ((entry, first, drawn, count) in cases) {
      scrollTo(entry.id)
      icon(entry.id, first).assertDrawsIcon(drawn, among = everySymptomIcon)
      if (count == null) {
        more(entry.id).assertDoesNotExist()
      } else {
        composeTestRule.assertTextInside(count, C.Tag.symptomJournalMore(entry.id))
      }
    }
    // The others are named in the title, not drawn
    icon("three", SymptomType.FATIGUE).assertDoesNotExist()
  }

  @Test
  fun theCount_isNotReadOut_sinceTheTitleNamesEverySymptom() {
    setSingleEntry(threeSymptoms)
    scrollTo("fatigue")

    more("fatigue").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.HideFromAccessibility))
    composeTestRule.assertTextInside("Nausea, Fatigue, Pain", C.Tag.symptomJournalItem("fatigue"))
  }

  // Native graphics, so the badge's text has its real size
  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w411dp-h891dp", fontScale = 2f)
  fun atTheLargestFont_theCountLeavesTheIconAndTheTitleInSight() {
    setSingleEntry(threeSymptoms)
    scrollTo("fatigue")

    val badge = more("fatigue").getBoundsInRoot()
    val icon = icon("fatigue", SymptomType.NAUSEA).getBoundsInRoot()
    val title =
        composeTestRule
            .onNode(
                hasText("Nausea, Fatigue, Pain") and
                    hasAnyAncestor(hasTestTag(C.Tag.symptomJournalItem("fatigue"))),
                useUnmergedTree = true,
            )
            .getBoundsInRoot()
    // In dp²
    val covered =
        (minOf(badge.right, icon.right) - maxOf(badge.left, icon.left)).value.coerceAtLeast(0f) *
            (minOf(badge.bottom, icon.bottom) - maxOf(badge.top, icon.top)).value.coerceAtLeast(0f)
    val iconArea = (icon.right - icon.left).value * (icon.bottom - icon.top).value
    assertTrue("The badge covers $covered of the icon's $iconArea", covered < iconArea / 2)
    assertTrue("The badge reaches the title", badge.right <= title.left)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun inLandscape_theCountIsWhole_notCutByTheRow() {
    setSingleEntry(threeSymptoms)
    scrollTo("fatigue")

    more("fatigue").assertIsFullyVisible()
  }
}
