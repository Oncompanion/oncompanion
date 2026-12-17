// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.overview

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.navigation.NavHostController
import androidx.navigation.testing.TestNavHostController
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.planning.ownPlanning
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.planning.FakePlanningRepository
import com.github.se.oncompanion.model.speech.FakeSpeechRecognizer
import com.github.se.oncompanion.model.speech.SpeechRecognizerProvider
import com.github.se.oncompanion.model.symptom.FakeSymptomRepository
import com.github.se.oncompanion.model.symptom.SymptomRepositoryProvider
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.model.user.FakeUserProfileRepository
import com.github.se.oncompanion.model.user.UserProfileRepositoryProvider
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.PHONE
import com.github.se.oncompanion.ui.SMALL_LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.SMALL_PHONE
import com.github.se.oncompanion.ui.assertIsAboveKeyboard
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertReadAsList
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.common.SavePhase
import com.github.se.oncompanion.ui.navigation.NavigationActions
import com.github.se.oncompanion.ui.navigation.Screen
import com.github.se.oncompanion.ui.showKeyboard
import com.github.se.oncompanion.ui.symptom.AddSymptomError
import com.github.se.oncompanion.ui.symptom.AddSymptomUiState
import com.github.se.oncompanion.ui.symptom.AddSymptomViewModel
import com.github.se.oncompanion.ui.symptom.PickedSymptoms
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import com.github.se.oncompanion.ui.yOf
import com.github.se.oncompanion.ui.yOfText
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of [CheckInSheet]. */
@RunWith(AndroidJUnit4::class)
class CheckInSheetTest {

  // An activity rule, so the phone can be rotated (the activity recreated)
  @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

  private val context
    get() = composeTestRule.activity

  private val morning = LocalDateTime.of(2026, 10, 3, 9, 30)

  private fun node(tag: String) = composeTestRule.onNodeWithTag(tag)

  private fun tile(type: SymptomType) = node(C.Tag.overviewCheckInSheet(type.name))

  // ----- The sheet, for each state -----

  /** What each action of the sheet was called with, in order. */
  private val calls = mutableListOf<String>()

  private val actions =
      CheckInActions(
          onToggleType = { calls += "toggle $it" },
          onDateChange = { calls += "date $it" },
          onTimeChange = { calls += "time $it" },
          onNotesChange = { calls += "notes $it" },
          onSave = { calls += "save" },
          onClose = { calls += "close" },
          onSpeak = { calls += "speak" },
      )

  private val nausea =
      AddSymptomUiState(
          now = morning,
          types = listOf(SymptomType.NAUSEA),
          strengths = mapOf(SymptomType.NAUSEA to 4),
          strengthOf = SymptomType.NAUSEA,
      )

  /** Shows the sheet in [state], replacing what was shown, so a test can show another state. */
  private fun showSheet(state: AddSymptomUiState) {
    composeTestRule.runOnUiThread {
      context.setContent { OncompanionTheme { CheckInSheet(state, actions) } }
    }
  }

  @Test
  fun everySymptomHasATile_sayingWhetherItIsPicked_andThePickedOneIsAskedHowStrong() {
    showSheet(nausea)

    SymptomType.entries.forEach {
      val tile = tile(it).performScrollTo()
      if (it == SymptomType.NAUSEA) tile.assertIsOn() else tile.assertIsOff()
    }
    composeTestRule
        .onNodeWithText("How strong is your nausea? (optional)")
        .performScrollTo()
        .assertIsDisplayed()
    node(C.Tag.overview_check_in_sheet_when).assertTextContains("Now, 9:30 AM · Change")
    node(C.Tag.overview_check_in_sheet_save).performScrollTo().assertIsEnabled()
    node(C.Tag.overview_check_in_sheet_saving).assertDoesNotExist()
  }

  @Test
  fun theTiles_sayAllThatApply_underTheTitle_andAreReadAsOneList() {
    showSheet(nausea)
    val hint = "Pick all that apply"

    assertTrue(composeTestRule.yOfText("What do you feel?") < composeTestRule.yOfText(hint))
    assertTrue(
        composeTestRule.yOfText(hint) < composeTestRule.yOf(C.Tag.overview_check_in_sheet_symptoms)
    )
    composeTestRule.assertReadAsList(
        C.Tag.overview_check_in_sheet_symptoms,
        SymptomType.entries.map { C.Tag.overviewCheckInSheet(it.name) },
    )
  }

  @Test
  fun aSymptomNotRatedYet_saysHowToRateIt_overTheScaleAndItsEnds() {
    showSheet(nausea.copy(strengths = emptyMap()))

    composeTestRule.onNodeWithText("Tap the scale to rate it").performScrollTo().assertIsDisplayed()
    for (end in listOf("1 · Mild", "Severe ·\u00A010")) {
      composeTestRule.onNodeWithText(end, useUnmergedTree = true).assertIsDisplayed()
    }
  }

  @Test
  @Config(qualifiers = "fr-rCH")
  fun checkInSheetShowsFrenchLabelsAndFormattedTime() {
    showSheet(nausea)

    composeTestRule.onNodeWithText("Comment vous sentez-vous ?").assertIsDisplayed()
    composeTestRule.onNodeWithText("Plusieurs choix possibles").assertIsDisplayed()
    composeTestRule.onNodeWithContentDescription("Fermer sans enregistrer").assertIsDisplayed()
    node(C.Tag.overview_check_in_sheet_when)
        .performScrollTo()
        .assertTextContains("Maintenant, 09:30 · Modifier")
    composeTestRule
        .onNodeWithText("Ajouter une note (facultatif)")
        .performScrollTo()
        .assertIsDisplayed()
    node(C.Tag.overview_check_in_sheet_save)
        .performScrollTo()
        .assertTextContains("Enregistrer dans mon journal")

    showSheet(nausea.copy(date = morning.toLocalDate().minusDays(1), time = LocalTime.of(8, 15)))
    node(C.Tag.overview_check_in_sheet_when)
        .performScrollTo()
        .assertTextContains("Hier, 08:15 · Modifier")
  }

  @Test
  fun eachControl_callsItsAction() {
    showSheet(nausea)
    tile(SymptomType.FEVER).performScrollTo().performClick()
    tile(SymptomType.NAUSEA).performScrollTo().performClick()
    node(C.Tag.overview_check_in_sheet_note).performScrollTo().performTextInput("After lunch")
    node(C.Tag.overview_check_in_sheet_save).performScrollTo().performClick()
    node(C.Tag.overview_check_in_sheet_close).performClick()

    composeTestRule.runOnIdle {
      assertEquals(
          listOf(
              "toggle FEVER",
              "toggle NAUSEA",
              "notes After lunch",
              "save",
              "close",
          ),
          calls,
      )
    }
  }

  @Test
  fun whenRow_picksADayThenATime() {
    showSheet(nausea)

    node(C.Tag.overview_check_in_sheet_when).performScrollTo().performClick()
    node(C.Tag.symptom_add_picker_confirm).performClick()
    node(C.Tag.symptom_add_picker_confirm).performClick()

    composeTestRule.runOnIdle {
      assertEquals(listOf("date ${morning.toLocalDate()}", "time 09:30"), calls)
    }
  }

  @Test
  fun aChosenDayAndTime_areShown_andAFutureOneIsFlagged_andCantBeSaved() {
    // (state) to (the row's text, flagged)
    listOf(
            nausea.copy(date = LocalDate.of(2026, 10, 2), time = LocalTime.of(21, 0)) to
                ("Yesterday, 9:00 PM · Change" to false),
            nausea.copy(
                date = morning.toLocalDate(),
                time = LocalTime.of(23, 0),
                isInFuture = true,
            ) to ("Today, 11:00 PM · Change" to true),
        )
        .forEach { (state, expected) ->
          showSheet(state)
          val (text, flagged) = expected
          node(C.Tag.overview_check_in_sheet_when).assertTextContains(text)
          val error =
              composeTestRule.onNodeWithText(context.getString(R.string.symptom_add_in_future))
          val save = node(C.Tag.overview_check_in_sheet_save).performScrollTo()
          if (flagged) {
            error.assertIsDisplayed()
            save.assertIsNotEnabled()
          } else {
            error.assertDoesNotExist()
            save.assertIsEnabled()
          }
        }
  }

  @Test
  fun other_isAskedItsName_andCantBeSavedWithoutIt() {
    val other =
        AddSymptomUiState(
            now = morning,
            types = listOf(SymptomType.OTHER),
            strengthOf = SymptomType.OTHER,
        )
    showSheet(other)
    node(C.Tag.symptom_add_other_name).performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("How strong is it? (optional)").assertExists()
    node(C.Tag.overview_check_in_sheet_save).performScrollTo().assertIsNotEnabled()

    // Once named, it is called by its name
    showSheet(other.copy(otherName = "Hiccups"))
    composeTestRule.onNodeWithText("How strong is your Hiccups? (optional)").assertExists()
    node(C.Tag.overview_check_in_sheet_save).performScrollTo().assertIsEnabled()
  }

  @Test
  fun speakInstead_isOfferedOnlyWhenThePhoneCanListen_andNotWhileSaving() {
    showSheet(nausea)
    node(C.Tag.overview_check_in_sheet_speak).assertDoesNotExist()

    showSheet(nausea.copy(canDictate = true))
    node(C.Tag.overview_check_in_sheet_speak)
        .performScrollTo()
        .assertTextContains(context.getString(R.string.symptom_voice_speak_instead))
        .assertIsEnabled()
        .performClick()
    composeTestRule.runOnIdle { assertEquals(listOf("speak"), calls) }

    showSheet(nausea.copy(canDictate = true, save = SavePhase.SAVING))
    node(C.Tag.overview_check_in_sheet_speak).performScrollTo().assertIsNotEnabled()
  }

  @Test
  fun whileSaving_nothingClosesTheSheet_andItSaysItIsSaving() {
    showSheet(nausea.copy(save = SavePhase.SAVING))

    node(C.Tag.overview_check_in_sheet_saving).performScrollTo().assertIsDisplayed()
    node(C.Tag.overview_check_in_sheet_close).assertIsNotEnabled()
    Espresso.pressBack()
    composeTestRule.runOnIdle { assertEquals(emptyList<String>(), calls) }
    node(C.Tag.overview_check_in_sheet).assertExists()
  }

  @Test
  @Config(qualifiers = PHONE)
  fun aSwipeDown_closesTheSheet_exceptWhileSaving() {
    val swipeDown = {
      node(C.Tag.overview_check_in_sheet_symptoms).performTouchInput {
        swipeDown(endY = bottom + 1_000f)
      }
      composeTestRule.waitForIdle()
    }
    showSheet(nausea.copy(save = SavePhase.SAVING))
    swipeDown()
    assertEquals(emptyList<String>(), calls)
    node(C.Tag.overview_check_in_sheet_save).assertIsDisplayed()

    showSheet(nausea)
    swipeDown()
    assertEquals(listOf("close"), calls)
  }

  @Test
  fun back_closesTheSheetWithoutSaving() {
    showSheet(nausea)
    Espresso.pressBack()
    composeTestRule.runOnIdle { assertEquals(listOf("close"), calls) }
  }

  @Test
  fun aSaveError_isShownInTheSheet() {
    AddSymptomError.entries.forEach { error ->
      showSheet(nausea.copy(error = error))
      val message =
          when (error) {
            AddSymptomError.NOT_SIGNED_IN -> R.string.symptom_add_error_not_signed_in
            AddSymptomError.SAVE_FAILED -> R.string.symptom_add_error_save_failed
          }
      node(C.Tag.overview_check_in_sheet_error)
          .performScrollTo()
          .assertTextContains(context.getString(message))
    }
  }

  // ----- On the Overview -----

  /** Records the routes it is asked to open instead of navigating. */
  private class RecordingNavigationActions(navController: NavHostController) :
      NavigationActions(navController) {
    val openedRoutes = mutableListOf<String>()

    override fun navigateTo(screen: String) {
      openedRoutes += screen
    }
  }

  /** The Overview and its check-in, over ViewModels that survive a rotation. */
  private class Overview(
      val symptoms: FakeSymptomRepository,
      val checkIn: AddSymptomViewModel,
      val show: () -> Unit,
  ) {
    lateinit var navigationActions: RecordingNavigationActions
  }

  /** A clock a test moves forward by hand. */
  private class MovingClock(var now: Instant) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId): Clock = this

    override fun instant(): Instant = now
  }

  private fun overview(
      clock: Clock = Clock.fixed(morning.toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
  ): Overview {
    val auth =
        FakeAuthRepository(onSignIn = { AuthUser(uid = "patient", displayName = "Alex") }).also {
          runBlocking { it.signInWithGoogle("token") }
        }
    val symptoms = FakeSymptomRepository(clock = { clock.instant() })
    val viewModel =
        OverviewViewModel(
            authRepository = auth,
            profileRepository = FakeUserProfileRepository(),
            observePlanning = ownPlanning(FakePlanningRepository()),
            clock = clock,
            zoneId = ZoneOffset.UTC,
            symptomRepository = symptoms,
        )
    val checkIn =
        AddSymptomViewModel(
            auth,
            symptoms,
            clock,
            speechRecognizer = FakeSpeechRecognizer(),
            symptomName = { it.name },
        )
    lateinit var overview: Overview
    overview =
        Overview(symptoms, checkIn) {
          context.setContent {
            val navigationActions =
                RecordingNavigationActions(TestNavHostController(LocalContext.current))
            overview.navigationActions = navigationActions
            OverviewScreen(navigationActions, viewModel = viewModel, checkIn = { checkIn })
          }
        }
    composeTestRule.runOnUiThread(overview.show)
    return overview
  }

  private fun tapCheckInTile(type: SymptomType) =
      node(C.Tag.overviewCheckIn(type.name)).performScrollTo().performClick()

  @Test
  fun theCheckIn_whereATileOpensTheSheet_doesntSayAllThatApply_butItsSheetDoes() {
    overview()
    node(C.Tag.overview_check_in).performScrollTo().assertIsDisplayed()
    composeTestRule.onNodeWithText("Pick all that apply").assertDoesNotExist()

    tapCheckInTile(SymptomType.NAUSEA)
    composeTestRule.onNodeWithText("Pick all that apply").assertIsDisplayed()
  }

  @Test
  fun aTile_opensTheSheet_eachSymptomGetsItsStrength_andSavingStoresOneEntryAndClosesIt() {
    val overview = overview()
    tapCheckInTile(SymptomType.NAUSEA)
    tile(SymptomType.NAUSEA).assertIsOn()
    composeTestRule.runOnIdle { overview.checkIn.onStrengthChange(4) }
    tile(SymptomType.FATIGUE).performScrollTo().performClick()
    composeTestRule.runOnIdle { overview.checkIn.onStrengthChange(6) }

    node(C.Tag.overview_check_in_sheet_save).performScrollTo().performClick()
    composeTestRule.waitForIdle()

    node(C.Tag.overview_check_in_sheet).assertDoesNotExist()
    val entry = overview.symptoms.symptoms("patient").single()
    assertEquals(listOf(SymptomType.NAUSEA, SymptomType.FATIGUE), entry.types)
    assertEquals(mapOf(SymptomType.NAUSEA to 4, SymptomType.FATIGUE to 6), entry.strengths)
    assertTrue(overview.navigationActions.openedRoutes.isEmpty())
    // The check-in now says what was saved, instead of its tiles
    composeTestRule
        .onNodeWithText("Nausea\u00A04/10 · Fatigue\u00A06/10")
        .performScrollTo()
        .assertIsDisplayed()
    node(C.Tag.overview_check_in).assertDoesNotExist()
  }

  @Test
  fun speakInstead_closesTheSheet_andDictatesFromWhatWasPicked_withoutSaving() {
    val overview = overview()
    tapCheckInTile(SymptomType.NAUSEA)
    composeTestRule.runOnIdle { overview.checkIn.onStrengthChange(4) }
    tile(SymptomType.FATIGUE).performScrollTo().performClick()

    node(C.Tag.overview_check_in_sheet_speak).performScrollTo().performClick()
    composeTestRule.waitForIdle()

    node(C.Tag.overview_check_in_sheet).assertDoesNotExist()
    assertEquals(
        listOf(
            Screen.symptomSpeak(
                PickedSymptoms(
                    listOf(SymptomType.NAUSEA, SymptomType.FATIGUE),
                    mapOf(SymptomType.NAUSEA to 4),
                )
            )
        ),
        overview.navigationActions.openedRoutes,
    )
    assertTrue(overview.symptoms.symptoms("patient").isEmpty())
  }

  @Test
  fun speakInstead_keepsTheTimeTheNoteAndTheNameOfOther() {
    val overview = overview()
    val yesterday = morning.toLocalDate().minusDays(1)
    tapCheckInTile(SymptomType.NAUSEA)
    tile(SymptomType.OTHER).performScrollTo().performClick()
    node(C.Tag.symptom_add_other_name).performScrollTo().performTextInput("Hiccups")
    composeTestRule.runOnIdle {
      overview.checkIn.onDateChange(yesterday)
      overview.checkIn.onTimeChange(LocalTime.of(21, 0))
    }
    node(C.Tag.overview_check_in_sheet_note).performScrollTo().performTextInput("After lunch")

    node(C.Tag.overview_check_in_sheet_speak).performScrollTo().performClick()
    composeTestRule.waitForIdle()

    assertEquals(
        listOf(
            Screen.symptomSpeak(
                PickedSymptoms(
                    listOf(SymptomType.NAUSEA, SymptomType.OTHER),
                    date = yesterday,
                    time = LocalTime.of(21, 0),
                    notes = "After lunch",
                    otherName = "Hiccups",
                )
            )
        ),
        overview.navigationActions.openedRoutes,
    )
  }

  @Test
  fun aFailedSave_keepsTheSheetOpenWithWhatWasPicked_andNothingLeftSaving() {
    val overview = overview()
    overview.symptoms.writeError = IOException("disk full")
    tapCheckInTile(SymptomType.PAIN)
    tile(SymptomType.HEADACHE).performScrollTo().performClick()

    node(C.Tag.overview_check_in_sheet_save).performScrollTo().performClick()
    composeTestRule.waitForIdle()

    node(C.Tag.overview_check_in_sheet_error)
        .performScrollTo()
        .assertTextContains(context.getString(R.string.symptom_add_error_save_failed))
    node(C.Tag.overview_check_in_sheet_saving).assertDoesNotExist()
    tile(SymptomType.PAIN).performScrollTo().assertIsOn()
    tile(SymptomType.HEADACHE).performScrollTo().assertIsOn()

    // Saving again once it works stores the entry
    overview.symptoms.writeError = null
    node(C.Tag.overview_check_in_sheet_save).performScrollTo().performClick()
    composeTestRule.waitForIdle()
    node(C.Tag.overview_check_in_sheet).assertDoesNotExist()
    assertEquals(
        listOf(SymptomType.PAIN, SymptomType.HEADACHE),
        overview.symptoms.symptoms("patient").single().types,
    )
  }

  @Test
  fun closedMidEdit_savesNothing_andTheNextTileStartsAfresh() {
    val overview = overview()
    tapCheckInTile(SymptomType.NAUSEA)
    tile(SymptomType.FEVER).performScrollTo().performClick()
    node(C.Tag.overview_check_in_sheet_close).performClick()
    composeTestRule.waitForIdle()
    node(C.Tag.overview_check_in_sheet).assertDoesNotExist()

    // "More…" opens it empty
    node(C.Tag.overview_check_in_more).performScrollTo().performClick()
    SymptomType.entries.forEach { tile(it).performScrollTo().assertIsOff() }
    node(C.Tag.overview_check_in_sheet_save).performScrollTo().assertIsNotEnabled()
    assertTrue(overview.symptoms.symptoms("patient").isEmpty())
  }

  @Test
  fun whileOpen_theTimeStaysWhenTheSheetOpened_andATimeTheClockPassesCanBeSaved() {
    val clock = MovingClock(morning.toInstant(ZoneOffset.UTC))
    val overview = overview(clock)
    tapCheckInTile(SymptomType.NAUSEA)
    val whenRow = node(C.Tag.overview_check_in_sheet_when).performScrollTo()
    whenRow.assertTextContains(context.getString(R.string.overview_check_in_sheet_now, "9:30 AM"))

    // Ten minutes later, at the next tick: the time logged doesn't move under the patient
    clock.now = morning.plusMinutes(10).toInstant(ZoneOffset.UTC)
    composeTestRule.mainClock.advanceTimeBy(60_000)
    whenRow.assertTextContains(context.getString(R.string.overview_check_in_sheet_now, "9:30 AM"))

    // A time still to come can't be saved, until the clock passes it
    composeTestRule.runOnIdle { overview.checkIn.onTimeChange(LocalTime.of(9, 45)) }
    node(C.Tag.overview_check_in_sheet_save).performScrollTo().assertIsNotEnabled()
    clock.now = morning.plusMinutes(20).toInstant(ZoneOffset.UTC)
    composeTestRule.mainClock.advanceTimeBy(60_000)
    node(C.Tag.overview_check_in_sheet_save).performScrollTo().assertIsEnabled()
  }

  @Test
  fun phoneRotated_theSheetStaysOpen_withWhatWasPicked() {
    val auth =
        FakeAuthRepository(onSignIn = { AuthUser(uid = "patient", displayName = "Alex") }).also {
          runBlocking { it.signInWithGoogle("token") }
        }
    val originalAuth = AuthRepositoryProvider.repository
    val originalSymptoms = SymptomRepositoryProvider.repository
    val originalProfiles = UserProfileRepositoryProvider.repository
    AuthRepositoryProvider.repository = auth
    SymptomRepositoryProvider.repository = FakeSymptomRepository()
    UserProfileRepositoryProvider.repository = FakeUserProfileRepository()
    SpeechRecognizerProvider.recognizer = FakeSpeechRecognizer()
    try {
      val clock = Clock.fixed(morning.toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
      val viewModel =
          OverviewViewModel(
              authRepository = auth,
              profileRepository = FakeUserProfileRepository(),
              observePlanning = ownPlanning(FakePlanningRepository()),
              clock = clock,
              zoneId = ZoneOffset.UTC,
          )
      // The check-in's ViewModel as the app makes it, kept by the activity across a rotation
      val show = {
        context.setContent {
          OverviewScreen(
              RecordingNavigationActions(TestNavHostController(LocalContext.current)),
              viewModel = viewModel,
          )
        }
      }
      composeTestRule.runOnUiThread(show)
      tapCheckInTile(SymptomType.NAUSEA)
      tile(SymptomType.OTHER).performScrollTo().performClick()
      node(C.Tag.symptom_add_other_name).performScrollTo().performTextInput("Hiccups")

      composeTestRule.activityRule.scenario.recreate()
      composeTestRule.runOnUiThread(show)

      tile(SymptomType.NAUSEA).performScrollTo().assertIsOn()
      tile(SymptomType.OTHER).performScrollTo().assertIsOn()
      node(C.Tag.symptom_add_other_name).performScrollTo().assertTextContains("Hiccups")
    } finally {
      AuthRepositoryProvider.repository = originalAuth
      SymptomRepositoryProvider.repository = originalSymptoms
      UserProfileRepositoryProvider.repository = originalProfiles
      SpeechRecognizerProvider.reset()
    }
  }

  // ----- Picking symptoms -----

  /**
   * Where each tile is on the screen, and how tall the sheet is, in px: it stands on the bottom of
   * the screen, so its top moves only with its height.
   */
  private fun places(): Map<String, Any> =
      SymptomType.entries.associate { it.name to tile(it).fetchSemanticsNode().positionOnScreen } +
          ("sheet" to node(C.Tag.overview_check_in_sheet).fetchSemanticsNode().size.height)

  /** Taps [type] in the open sheet and checks that neither the sheet nor a tile moved. */
  private fun assertStillAfterTapping(type: SymptomType) {
    tile(type).performScrollTo()
    val before = places()
    tile(type).performClick()
    composeTestRule.waitForIdle()
    assertEquals("after tapping $type", before, places())
  }

  private fun openEmptySheet() {
    overview()
    node(C.Tag.overview_check_in_more).performScrollTo().performClick()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = PHONE)
  fun pickingThenUnpickingSymptoms_movesNeitherTheSheetNorTheTiles() {
    openEmptySheet()
    val picks = listOf(SymptomType.NAUSEA, SymptomType.PAIN, SymptomType.OTHER)

    val saveTop = composeTestRule.yOf(C.Tag.overview_check_in_sheet_save)
    assertStillAfterTapping(SymptomType.NAUSEA)
    // Save stands at the bottom of the sheet, not right under the note
    assertEquals(saveTop, composeTestRule.yOf(C.Tag.overview_check_in_sheet_save))
    picks.drop(1).forEach(::assertStillAfterTapping)
    picks.forEach { tile(it).assertIsOn() }
    picks.forEach(::assertStillAfterTapping)
    picks.forEach { tile(it).assertIsOff() }
  }

  /**
   * Where the sheet has to scroll: unpicks the only symptom from as far down as the last row of
   * tiles can still be tapped, where there is the least left to scroll once its strength is gone.
   */
  private fun assertStillWhenUnpickingScrolledDown() {
    openEmptySheet()
    assertStillAfterTapping(SymptomType.OTHER)
    node(C.Tag.overview_check_in_sheet_save).performScrollTo().assertIsFullyVisible()

    assertStillAfterTapping(SymptomType.OTHER)
    node(C.Tag.overview_check_in_sheet_save).performScrollTo().assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_PHONE)
  fun onASmallPhone_scrolledDown_unpickingLeavesTheTilesInPlace() =
      assertStillWhenUnpickingScrolledDown()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun sideways_scrolledDown_unpickingLeavesTheTilesInPlace() =
      assertStillWhenUnpickingScrolledDown()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = PHONE, fontScale = 2f)
  fun at200PercentText_scrolledDown_unpickingLeavesTheTilesInPlace() =
      assertStillWhenUnpickingScrolledDown()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = PHONE)
  fun closingTheKeyboard_afterUnpicking_scrollsBackToTheTitle() {
    val keyboard = 900
    openEmptySheet()
    tile(SymptomType.NAUSEA).performClick()
    val before = places()
    val extra = listOf(SymptomType.PAIN, SymptomType.OTHER)
    (extra + extra).forEach { tile(it).performScrollTo().performClick() }

    composeTestRule.showKeyboard(keyboard, tile(SymptomType.NAUSEA))
    val save = node(C.Tag.overview_check_in_sheet_save).performScrollTo()
    save.assertIsAboveKeyboard(keyboard)
    assertNotEquals(before, places())
    composeTestRule.showKeyboard(0, tile(SymptomType.NAUSEA))

    assertEquals(before, places())
    node(C.Tag.overview_check_in_sheet_close).assertIsFullyVisible()
  }

  // ----- Large text and landscape -----

  /** Material's description of the sheet's drag handle. */
  private fun dragHandle() =
      composeTestRule.onNodeWithContentDescription("Drag handle", useUnmergedTree = true)

  @Test
  fun upright_theSheetHasItsHandle() {
    showSheet(nausea)
    dragHandle().assertExists()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun sideways_theHandleGivesItsRoomToTheKeyboard() {
    showSheet(nausea)
    node(C.Tag.overview_check_in_sheet_close).assertExists()
    dragHandle().assertDoesNotExist()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun sideways_speakInsteadAndSave_canBeReachedWhole() {
    showSheet(nausea.copy(canDictate = true))
    node(C.Tag.overview_check_in_sheet_speak).performScrollTo().assertIsFullyVisible()
    node(C.Tag.overview_check_in_sheet_save).performScrollTo().assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w360dp-h640dp", fontScale = 2f)
  fun at200PercentText_everyTileAndSave_canBeReachedWhole() {
    showSheet(nausea)

    SymptomType.entries.forEach { tile(it).performScrollTo().assertIsFullyVisible() }
    node(C.Tag.overview_check_in_sheet_note).performScrollTo().assertIsFullyVisible()
    node(C.Tag.overview_check_in_sheet_save).performScrollTo().assertIsFullyVisible()
  }
}
