// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.carecircle

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CareCircleMember
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.FakeCareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.FakeCareCircleRepository
import com.github.se.oncompanion.model.carecircle.FakeLastOpened
import com.github.se.oncompanion.model.carecircle.JoinedCareCircle
import com.github.se.oncompanion.model.carecircle.LastOpenedProvider
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.SMALL_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of [WhoseCareScreen]. */
@RunWith(AndroidJUnit4::class)
class WhoseCareScreenTest {

  @get:Rule val composeTestRule = createComposeRule()

  // The screen's ViewModels read when each day was last open from the app's store, Firestore's
  private val appLastOpened = LastOpenedProvider.store

  @Before
  fun useAFakeLastOpened() {
    LastOpenedProvider.store = FakeLastOpened()
  }

  @After
  fun restoreLastOpened() {
    LastOpenedProvider.store = appLastOpened
  }

  private val context: Context = ApplicationProvider.getApplicationContext()

  private fun string(id: Int, vararg args: Any) = context.getString(id, *args)

  private fun node(tag: String) = composeTestRule.onNodeWithTag(tag)

  private val anne = FollowedPatient("p-anne", "Anne", setOf(CarePermission.PLANNING))
  private val paul =
      FollowedPatient("p-paul", "Paul", setOf(CarePermission.PLANNING, CarePermission.SYMPTOMS))

  private val events = mutableListOf<String>()

  // --- WhoseCareContent ---

  private fun setContent(uiState: WhoseCareUiState, withBack: Boolean = true) {
    composeTestRule.setContent {
      WhoseCareContent(
          uiState = uiState,
          onBack = if (withBack) ({ events += "back" }) else null,
          onPatientClick = { events += "chose ${it.uid}" },
          onJoinAnother = { events += "join" },
          onRetry = { events += "retry" },
      )
    }
  }

  @Test
  fun content_removedFromACircle_saysWho_thenGoesAway() {
    // A patient with no first name stored is still named in the message, without "''s"
    var removedFrom by mutableStateOf<String?>("Anne")
    composeTestRule.setContent {
      WhoseCareContent(
          uiState = WhoseCareUiState(patients = listOf(paul), isLoading = false),
          onBack = null,
          onPatientClick = {},
          onJoinAnother = { events += "join" },
          onRetry = {},
          removedFrom = removedFrom,
          onRemovalShown = {
            events += "shown $removedFrom"
            removedFrom = null
          },
      )
    }
    val cases =
        listOf(
            "Anne" to string(R.string.removed_from_circle, "Anne"),
            "" to string(R.string.removed_from_circle_unnamed),
        )
    for ((name, message) in cases) {
      composeTestRule.runOnIdle { removedFrom = name }
      composeTestRule.onNodeWithText(message).assertIsDisplayed()
      // Joining another circle stays reachable
      node(C.Tag.whose_care_join_another).assertIsDisplayed()

      composeTestRule.mainClock.advanceTimeBy(10_000)
      composeTestRule.onNodeWithText(message).assertDoesNotExist()
    }
    assertEquals(listOf("shown Anne", "shown "), events)
  }

  @Test
  fun content_loading_showsOnlyTheSpinner() {
    setContent(WhoseCareUiState())
    node(C.Tag.whose_care_loading).assertIsDisplayed()
    node(C.Tag.whose_care_join_another).assertDoesNotExist()
  }

  @Test
  fun content_patients_showTheirNameAndWhatTheyShare() {
    setContent(WhoseCareUiState(patients = listOf(anne, paul), isLoading = false))
    composeTestRule.onNodeWithText(string(R.string.whose_care_title)).assertIsDisplayed()
    composeTestRule.onNodeWithText(string(R.string.whose_care_count, 2)).assertIsDisplayed()
    node(C.Tag.whoseCarePatient("p-anne")).assertIsDisplayed()
    composeTestRule.onNodeWithText("Planning", useUnmergedTree = true).assertExists()
    composeTestRule.onNodeWithText("Planning & symptoms", useUnmergedTree = true).assertExists()
  }

  @Test
  fun content_tappingAPatient_choosesThem() {
    setContent(WhoseCareUiState(patients = listOf(anne, paul), isLoading = false))
    node(C.Tag.whoseCarePatient("p-paul")).performClick()
    composeTestRule.runOnIdle { assertEquals(listOf("chose p-paul"), events) }
  }

  @Test
  fun content_joinAnother_opensTheJoinScreen() {
    setContent(WhoseCareUiState(patients = listOf(anne), isLoading = false))
    node(C.Tag.whose_care_join_another).performClick()
    composeTestRule.runOnIdle { assertEquals(listOf("join"), events) }
  }

  @Test
  fun content_backArrow_onlyWhenThereIsSomewhereToGoBack() {
    setContent(WhoseCareUiState(patients = listOf(anne), isLoading = false), withBack = true)
    node(C.Tag.whose_care_back).performClick()
    composeTestRule.runOnIdle { assertEquals(listOf("back"), events) }
  }

  @Test
  fun content_firstScreen_hasNoBackArrow() {
    setContent(WhoseCareUiState(patients = listOf(anne), isLoading = false), withBack = false)
    node(C.Tag.whose_care_back).assertDoesNotExist()
  }

  @Test
  fun content_error_retries() {
    setContent(WhoseCareUiState(isLoading = false, hasError = true))
    node(C.Tag.whose_care_error).assertIsDisplayed()
    node(C.Tag.whose_care_action).performClick()
    composeTestRule.runOnIdle { assertEquals(listOf("retry"), events) }
  }

  @Test
  fun content_noPatient_offersToJoin() {
    setContent(WhoseCareUiState(isLoading = false, isConfirmed = true))
    node(C.Tag.whose_care_empty).assertIsDisplayed()
    node(C.Tag.whose_care_unconfirmed).assertDoesNotExist()
    node(C.Tag.whose_care_join_another).assertDoesNotExist()
    node(C.Tag.whose_care_action).performClick()
    composeTestRule.runOnIdle { assertEquals(listOf("join"), events) }
  }

  @Test
  fun content_noPatientNotConfirmed_waitsForTheSync_withRetryAndJoin() {
    // The app doesn't know yet: never "not in a care circle anymore", and no spinner that would
    // never end offline
    setContent(WhoseCareUiState(isLoading = false, isConfirmed = false))
    node(C.Tag.whose_care_unconfirmed).assertIsDisplayed()
    composeTestRule
        .onNodeWithText(string(R.string.whose_care_unconfirmed_title))
        .assertIsDisplayed()
    node(C.Tag.whose_care_empty).assertDoesNotExist()
    composeTestRule.onNodeWithText(string(R.string.whose_care_empty_title)).assertDoesNotExist()
    node(C.Tag.whose_care_loading).assertDoesNotExist()

    node(C.Tag.whose_care_action).performClick()
    node(C.Tag.whose_care_secondary_action).performClick()
    composeTestRule.runOnIdle { assertEquals(listOf("retry", "join"), events) }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun content_noPatientNotConfirmed_bothActionsFitInLandscape() {
    setContent(WhoseCareUiState(isLoading = false, isConfirmed = false))
    node(C.Tag.whose_care_action).assertIsFullyVisible()
    node(C.Tag.whose_care_secondary_action).assertIsFullyVisible()
  }

  // --- WhoseCareScreen with a view model ---

  private fun viewModelFollowing(
      vararg patients: Pair<String, String>,
      circles: FakeCareCircleRepository = FakeCareCircleRepository(),
  ): WhoseCareViewModel {
    val auth = FakeAuthRepository(onSignIn = { AuthUser(uid = "caregiver") })
    runBlocking { auth.signInWithGoogle("token") }
    val invites = FakeCareCircleInviteRepository()
    for ((uid, _) in patients) {
      circles.setMembers(uid, listOf(CareCircleMember(uid = "caregiver", firstName = "Sam")))
    }
    invites.setJoinedCircles(
        "caregiver",
        patients.map { (uid, name) -> JoinedCareCircle(uid, name) },
    )
    return WhoseCareViewModel(auth, invites, circles)
  }

  private fun setScreen(viewModel: WhoseCareViewModel, autoSelectSingle: Boolean) {
    composeTestRule.setContent {
      WhoseCareScreen(
          viewModel = viewModel,
          onBack = null,
          onPatientChosen = { events += "chose ${it.uid}" },
          onJoinAnother = {},
          autoSelectSingle = autoSelectSingle,
          onSignedOut = { events += "signed out" },
          onNoPatient = { events += "no patient" },
      )
    }
  }

  @Test
  fun screen_followingNobody_goesToJoinACircle() {
    setScreen(viewModelFollowing(), autoSelectSingle = true)
    composeTestRule.waitUntil(timeoutMillis = 5_000) { events.isNotEmpty() }
    composeTestRule.runOnIdle { assertEquals("no patient", events.first()) }
  }

  @Test
  fun screen_removedFromTheLastCircle_goesToJoinACircle_evenWhenSwitching() {
    // After a removal, the app opens the list without choosing for the caregiver
    setScreen(viewModelFollowing(), autoSelectSingle = false)
    composeTestRule.waitUntil(timeoutMillis = 5_000) { events.isNotEmpty() }
    composeTestRule.runOnIdle { assertEquals("no patient", events.first()) }
  }

  @Test
  fun screen_aListNotConfirmedYet_staysHere_insteadOfGoingToJoin() {
    // Joined again while the device still remembers the removal, or a patient that can't be read
    val cases =
        listOf<Pair<String, FakeCareCircleRepository.() -> Unit>>(
            "unconfirmed" to { unconfirmedMembers = setOf("p-anne" to "caregiver") },
            "unreadable" to { observeError = IllegalStateException("denied") },
        )
    var current by mutableStateOf<WhoseCareViewModel?>(null)
    composeTestRule.setContent {
      current?.let { viewModel ->
        key(viewModel) {
          WhoseCareScreen(
              viewModel = viewModel,
              onBack = null,
              onPatientChosen = { events += "chose ${it.uid}" },
              onJoinAnother = {},
              autoSelectSingle = true,
              onSignedOut = { events += "signed out" },
              onNoPatient = { events += "no patient" },
          )
        }
      }
    }
    for ((name, setUp) in cases) {
      val viewModel =
          viewModelFollowing("p-anne" to "Anne", circles = FakeCareCircleRepository().apply(setUp))
      composeTestRule.runOnIdle {
        events.clear()
        current = viewModel
      }
      composeTestRule.waitUntil(timeoutMillis = 5_000) { !viewModel.uiState.value.isLoading }
      composeTestRule.runOnIdle { assertEquals(name, emptyList<String>(), events) }
    }
  }

  @Test
  fun screen_onePatientConfirmed_anotherNot_isNotChosenByItself() {
    // Right after joining Anne again while following Paul: only Paul is known so far
    val circles = FakeCareCircleRepository()
    val viewModel = viewModelFollowing("p-anne" to "Anne", "p-paul" to "Paul", circles = circles)
    circles.unconfirmedMembers = setOf("p-anne" to "caregiver")
    setScreen(viewModel, autoSelectSingle = true)
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule
          .onAllNodes(hasTestTag(C.Tag.whoseCarePatient("p-paul")))
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
    composeTestRule.runOnIdle {
      assertEquals(false, viewModel.uiState.value.isConfirmed)
      assertEquals(emptyList<String>(), events)
    }
  }

  @Test
  fun screen_anEmptyListFromTheCache_staysUsable_insteadOfGoingToJoin() {
    // Offline or before the server answered: maybe a circle this phone doesn't know about yet
    val auth = FakeAuthRepository(onSignIn = { AuthUser(uid = "caregiver") })
    runBlocking { auth.signInWithGoogle("token") }
    val invites = FakeCareCircleInviteRepository().apply { joinedCirclesFromCache = true }
    setScreen(
        WhoseCareViewModel(auth, invites, FakeCareCircleRepository()),
        autoSelectSingle = true,
    )

    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule
          .onAllNodes(hasTestTag(C.Tag.whose_care_unconfirmed))
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
    node(C.Tag.whose_care_secondary_action).assertIsDisplayed()
    composeTestRule.runOnIdle { assertEquals(emptyList<String>(), events) }
  }

  @Test
  fun screen_singlePatient_isChosenByItself_once() {
    setScreen(viewModelFollowing("p-anne" to "Anne"), autoSelectSingle = true)
    composeTestRule.waitUntil(timeoutMillis = 5_000) { events.isNotEmpty() }
    composeTestRule.waitForIdle()
    composeTestRule.runOnIdle { assertEquals(listOf("chose p-anne"), events) }
  }

  @Test
  fun screen_switchingOnPurpose_showsTheListEvenWithOnePatient() {
    setScreen(viewModelFollowing("p-anne" to "Anne"), autoSelectSingle = false)
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule
          .onAllNodes(hasTestTag(C.Tag.whoseCarePatient("p-anne")))
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
    composeTestRule.runOnIdle { assertEquals(emptyList<String>(), events) }
  }

  @Test
  fun screen_severalPatients_showsTheList() {
    setScreen(viewModelFollowing("p-anne" to "Anne", "p-paul" to "Paul"), autoSelectSingle = true)
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule
          .onAllNodes(hasTestTag(C.Tag.whoseCarePatient("p-paul")))
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
    composeTestRule.runOnIdle { assertEquals(emptyList<String>(), events) }
  }

  @Test
  fun screen_nobodySignedIn_goesToSignIn() {
    val auth = FakeAuthRepository()
    val viewModel =
        WhoseCareViewModel(auth, FakeCareCircleInviteRepository(), FakeCareCircleRepository())
    setScreen(viewModel, autoSelectSingle = true)
    composeTestRule.waitUntil(timeoutMillis = 5_000) { events.isNotEmpty() }
    composeTestRule.runOnIdle { assertEquals(listOf("signed out"), events) }
    node(C.Tag.whose_care_error).assertDoesNotExist()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "fr-rFR-" + SMALL_PHONE, fontScale = 2f)
  fun largestTextFrenchPortrait_keepsPatientChoicesAndRecoveryReadable() = largeTextChoices()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE, fontScale = 2f)
  fun largestTextLandscape_keepsPatientChoicesAndRecoveryReadable() = largeTextChoices()

  private fun largeTextChoices() {
    var state by mutableStateOf(WhoseCareUiState())
    var clicks = 0
    composeTestRule.setContent {
      OncompanionTheme { WhoseCareContent(state, {}, { clicks++ }, { clicks++ }, { clicks++ }) }
    }
    val cases =
        listOf(
            WhoseCareUiState(isLoading = false, isConfirmed = true) to
                listOf(C.Tag.whose_care_action),
            WhoseCareUiState(isLoading = false, hasError = true) to listOf(C.Tag.whose_care_action),
            WhoseCareUiState(isLoading = false, isConfirmed = false) to
                listOf(C.Tag.whose_care_action, C.Tag.whose_care_secondary_action),
            WhoseCareUiState(
                isLoading = false,
                isConfirmed = true,
                patients = listOf(anne, paul),
            ) to
                listOf(
                    C.Tag.whoseCarePatient(anne.uid),
                    C.Tag.whoseCarePatient(paul.uid),
                    C.Tag.whose_care_join_another,
                ),
        )
    for ((next, actions) in cases) {
      composeTestRule.runOnIdle { state = next }
      for (tag in actions) {
        if (next.patients.isNotEmpty()) {
          if (tag != C.Tag.whose_care_join_another)
              composeTestRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasTestTag(tag))
        }
        composeTestRule.assertReadable(tag)
        composeTestRule.onNodeWithTag(tag).performClick()
      }
    }
    composeTestRule.onNode(hasScrollToIndexAction()).performScrollToIndex(3)
    val last = node(C.Tag.whoseCarePatient(paul.uid)).fetchSemanticsNode().boundsInRoot
    val action = node(C.Tag.whose_care_join_another).fetchSemanticsNode().boundsInRoot
    assertTrue("Join covers the last patient", last.bottom <= action.top)
    composeTestRule.runOnIdle { assertEquals(7, clicks) }
  }
}
