// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.prescription

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.medication.FakeMedicationRepository
import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.medication.PrescriptionConfirmation
import com.github.se.oncompanion.model.session.SyncState
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.SMALL_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertNoWordIsCut
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.navigation.BottomBarUiState
import com.github.se.oncompanion.ui.navigation.BottomNavigationBar
import com.github.se.oncompanion.ui.navigation.Tab
import com.github.se.oncompanion.ui.textLayout
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Every state of [PrescriptionsContent], for the patient and for a caregiver, held sideways and at
 * the largest font: each action can be reached whole, and no text is cut. Then the groups' headers
 * in French, and the list after the phone is rotated.
 */
@RunWith(AndroidJUnit4::class)
// Real text widths: the default graphics mode measures text as almost 0 wide
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PrescriptionsScreenLayoutTest {

  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  /** Wednesday 30 September 2026. */
  private val today = LocalDate.of(2026, 9, 30)

  private fun medication(id: String, name: String, start: LocalDate, days: Int?) =
      Medication(
          id = id,
          prescriptionId = id.substringBefore('-'),
          name = name,
          dosage = "1 tablet",
          startDate = start,
          durationDays = days,
      )

  /** Taken today for two more days, and one finished yesterday. */
  private val chemo =
      Prescription(
          id = "chemo",
          prescribedBy = "Dr. Martin · Oncology",
          prescribedOn = today.minusDays(1),
          medications =
              listOf(
                  medication("chemo-0", "Ondansetron 8 mg", today.minusDays(1), 5),
                  medication("chemo-1", "Dexamethasone 4 mg", today.minusDays(1), 1),
              ),
      )

  /** Starts in five days, without a prescriber. */
  private val injection =
      Prescription(
          id = "injection",
          prescribedBy = null,
          prescribedOn = today,
          medications =
              listOf(medication("injection-0", "Filgrastim injection", today.plusDays(5), 3)),
      )

  /** No end date recorded; its name is long enough to wrap, even on a phone held sideways. */
  private val pain =
      Prescription(
          id = "pain",
          prescribedBy = "Dr. Dubois",
          prescribedOn = today.minusDays(20),
          medications =
              listOf(
                  medication(
                      "pain-0",
                      "Paracetamol 1 g effervescent tablets, dissolved in a glass of water " +
                          "and taken after meals, up to three times a day",
                      today.minusDays(20),
                      null,
                  )
              ),
      )

  /** Finished last month. */
  private val nausea =
      Prescription(
          id = "nausea",
          prescribedBy = "Dr. Dubois",
          prescribedOn = today.minusDays(40),
          medications =
              listOf(medication("nausea-0", "Metoclopramide 10 mg", today.minusDays(40), 7)),
      )

  private fun addedBySam(p: Prescription, confirmation: PrescriptionConfirmation) =
      p.copy(addedBy = "sam", addedByName = "Sam", confirmation = confirmation)

  /** The patient's list: one to review, then every kind of medication. */
  private val patientList =
      PrescriptionsUiState(
          today = today,
          prescriptions =
              listOf(
                  addedBySam(injection, PrescriptionConfirmation.PENDING),
                  chemo,
                  pain,
                  nausea,
              ),
          load = PrescriptionsLoad.SHOWN,
          canAdd = true,
      )

  /** Sam's list of Anne's prescriptions: the three they added, waiting, accepted and rejected. */
  private val caregiverList =
      patientList.copy(
          prescriptions =
              listOf(
                  addedBySam(injection, PrescriptionConfirmation.PENDING),
                  addedBySam(chemo, PrescriptionConfirmation.CONFIRMED),
                  addedBySam(pain, PrescriptionConfirmation.REJECTED),
                  nausea,
              ),
          caregiverUid = "sam",
      )

  /**
   * One way [PrescriptionsContent] is shown: with a back arrow unless it is the patient's tab, and
   * above the tab bar of [tab] when there is one, with [syncStatus] under the title.
   */
  private data class Case(
      val name: String,
      val state: PrescriptionsUiState,
      val caregiverOf: String? = null,
      val tab: Tab? = if (caregiverOf != null) Tab.OVERVIEW else null,
      val syncStatus: SyncState = SyncState.SYNCED,
  )

  private val cases: List<Case> =
      listOf(
          Case("patient's tab", patientList, tab = Tab.PRESCRIPTIONS),
          // The line under the title takes height from the list and the add and scan buttons
          Case(
              "patient's tab, a change waiting to sync",
              patientList,
              tab = Tab.PRESCRIPTIONS,
              syncStatus = SyncState.PENDING,
          ),
          Case(
              "caregiver's list, a change waiting to sync",
              caregiverList,
              caregiverOf = "Anne",
              syncStatus = SyncState.PENDING,
          ),
          Case("patient's list with a back arrow", patientList),
          Case("caregiver's list", caregiverList, caregiverOf = "Anne"),
          Case("loading", patientList.copy(load = PrescriptionsLoad.LOADING)),
          Case("empty", patientList.copy(prescriptions = emptyList())),
          Case(
              "caregiver's empty",
              caregiverList.copy(prescriptions = emptyList(), canAdd = false),
              "Anne",
          ),
          Case("failed", patientList.copy(load = PrescriptionsLoad.FAILED)),
          Case("caregiver's failed", caregiverList.copy(load = PrescriptionsLoad.FAILED), "Anne"),
          Case(
              "signed out",
              patientList.copy(load = PrescriptionsLoad.NOT_SIGNED_IN, canAdd = false),
          ),
          Case(
              "no access",
              caregiverList.copy(load = PrescriptionsLoad.NO_ACCESS, canAdd = false),
              "Anne",
          ),
          Case(
              "not shared",
              caregiverList.copy(load = PrescriptionsLoad.NOT_SHARED, canAdd = false),
              "Anne",
          ),
      )

  private val textNodes = SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult)
  private val inTheList = hasAnyAncestor(hasTestTag(C.Tag.prescriptions_list))

  /** Shows each of [shownCases] in turn, and checks it with [assertWhole]. */
  private fun forEveryCase(shownCases: List<Case> = cases) {
    var shown by mutableStateOf(shownCases.first())
    compose.setContent {
      val case = shown
      PrescriptionsContent(
          uiState = case.state,
          onBack = if (case.tab == Tab.PRESCRIPTIONS) null else ({}),
          onAdd = {},
          onScan = {},
          onRetry = {},
          onOpen = {},
          caregiverOf = case.caregiverOf,
          syncStatus = case.syncStatus,
          bottomBar =
              case.tab?.let { tab ->
                {
                  BottomNavigationBar(
                      tab,
                      {},
                      state =
                          BottomBarUiState(
                              caregiverMode = case.caregiverOf != null,
                              prescriptionsToReview = 1,
                          ),
                  )
                }
              },
      )
    }
    for (case in shownCases) {
      shown = case
      compose.waitForIdle()
      assertWhole(case)
    }
  }

  /**
   * Every action outside the list, then every prescription of the list in turn: each action can be
   * scrolled to and is fully visible, and every text shown is whole.
   */
  private fun assertWhole(case: Case) {
    assertTextsWhole(case.name)
    assertActionsWhole(case.name, hasClickAction() and !inTheList)
    for (prescription in
        case.state.prescriptions.takeIf { case.state.load == PrescriptionsLoad.SHOWN }.orEmpty()) {
      val item = C.Tag.prescriptionsItem(prescription.id)
      compose.onNodeWithTag(C.Tag.prescriptions_list).performScrollToNode(hasTestTag(item))
      assertTextsWhole("${case.name}, ${prescription.id}")
      assertActionsWhole(
          "${case.name}, ${prescription.id}",
          hasClickAction() and (hasTestTag(item) or hasAnyAncestor(hasTestTag(item))),
          card = item,
      )
    }
    // On a short window, the add buttons end the list: both whole
    val shortWindow = compose.activity.resources.configuration.screenHeightDp < 480
    val listShown =
        compose.onAllNodes(hasTestTag(C.Tag.prescriptions_list)).fetchSemanticsNodes().isNotEmpty()
    if (shortWindow && listShown && case.state.canAdd) {
      compose
          .onNodeWithTag(C.Tag.prescriptions_list)
          .performScrollToNode(hasTestTag(C.Tag.prescriptions_add_dock))
      val listEnd =
          hasClickAction() and
              inTheList and
              hasAnyAncestor(hasTestTag(C.Tag.prescriptions_add_dock))
      compose.onAllNodes(listEnd).assertCountEquals(2)
      assertActionsWhole("${case.name}, end of the list", listEnd)
    }
  }

  /**
   * The titles of the shared top app bar, which keeps its title on one line like Material's: the
   * whole title stays in the semantics, for screen readers.
   */
  private val titles by lazy {
    setOf(
        compose.activity.getString(R.string.prescriptions_list_title),
        compose.activity.getString(R.string.prescriptions_list_title_for, "Anne"),
    )
  }

  /**
   * Wrapped, never cut: no line ends in an ellipsis, no text is taller than its room, and lines
   * break only between words.
   */
  private fun assertTextsWhole(where: String) {
    val texts = compose.onAllNodes(textNodes, useUnmergedTree = true)
    for (index in texts.fetchSemanticsNodes().indices) {
      val layout = texts[index].textLayout()
      val text = layout.layoutInput.text.text
      if (text in titles) continue
      val cut = layout.didOverflowHeight || (0 until layout.lineCount).any(layout::isLineEllipsized)
      assertFalse("$where: \"$text\" is cut", cut)
      texts[index].assertNoWordIsCut()
    }
  }

  /**
   * Each action is fully visible once scrolled to. Only the [card] itself, which opens wherever it
   * is tapped, may be taller than the list (two medications at the largest font, held sideways): it
   * then fills the list. The buttons on it are always whole.
   */
  private fun assertActionsWhole(where: String, matcher: SemanticsMatcher, card: String? = null) {
    val actions = compose.onAllNodes(matcher)
    for (index in actions.fetchSemanticsNodes().indices) {
      val action = actions[index]
      if (hasAnyAncestor(hasScrollAction()).matches(action.fetchSemanticsNode())) {
        action.performScrollTo()
      }
      val node = action.fetchSemanticsNode()
      val label = node.config.getOrNull(SemanticsProperties.TestTag)
      try {
        val list = compose.onNodeWithTag(C.Tag.prescriptions_list).takeIf { card != null }
        val listHeight = list?.fetchSemanticsNode()?.boundsInRoot?.height ?: Float.MAX_VALUE
        if (label == card && node.size.height > listHeight) {
          assertEquals("fills the list", listHeight, node.boundsInRoot.height, 1f)
        } else action.assertIsFullyVisible()
      } catch (e: AssertionError) {
        throw AssertionError("$where: ${label ?: "action $index"}: ${e.message}", e)
      }
    }
  }

  @Test @Config(qualifiers = LANDSCAPE_PHONE) fun everyState_inLandscape_isWhole() = forEveryCase()

  @Test @Config(fontScale = 2f) fun everyState_atTheLargestFont_isWhole() = forEveryCase()

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE, fontScale = 2f)
  fun everyState_inLandscapeAtTheLargestFont_isWhole() = forEveryCase()

  @Test
  @Config(qualifiers = "fr-$LANDSCAPE_PHONE", fontScale = 2f)
  fun inFrench_inLandscapeAtTheLargestFont_theLongerSyncLineLeavesEveryActionWhole() =
      forEveryCase(cases.filter { it.syncStatus == SyncState.PENDING })

  @Test
  @Config(qualifiers = "fr-$SMALL_PHONE", fontScale = 2f)
  fun inFrench_onTheNarrowestPhoneAtTheLargestFont_eachGroupIsNamedAndCountedWhole() {
    // Two active prescriptions, one completed
    compose.setContent {
      PrescriptionsContent(
          uiState = patientList,
          onBack = {},
          onAdd = {},
          onScan = {},
          onRetry = {},
          onOpen = {},
      )
    }

    for ((header, texts) in
        listOf(
            C.Tag.prescriptions_active_header to listOf("En cours", "2 ordonnances"),
            C.Tag.prescriptions_completed_header to listOf("Terminées", "1 ordonnance"),
        )) {
      compose.onNodeWithTag(C.Tag.prescriptions_list).performScrollToNode(hasTestTag(header))
      compose.onNodeWithTag(header).assertTextEquals(*texts.toTypedArray())
      // The count goes under the name when both don't fit, never cut
      assertTextsWhole(header)
    }
  }

  @Test
  fun rotated_keepsWhereTheListWasScrolled_andShowsWhatChangesAfter() {
    val auth = FakeAuthRepository(onSignIn = { AuthUser(uid = "anne") })
    runTest { auth.signInWithGoogle("token") }
    val many =
        (1..20).map { day ->
          nausea.copy(
              id = "p$day",
              prescribedOn = today.minusDays(day.toLong()),
              medications =
                  listOf(nausea.medications.single().copy(id = "p$day-0", name = "Med $day")),
          )
        }
    val repository = FakeMedicationRepository().apply { many.forEach { seed("anne", it) } }
    val clock = Clock.fixed(today.atTime(9, 30).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
    val viewModel = PrescriptionsViewModel(auth, repository, clock)
    val show = {
      compose.activity.setContent {
        PrescriptionsScreen(
            viewModel = viewModel,
            onBack = {},
            onAdd = {},
            onScan = {},
            onOpen = {},
        )
      }
    }
    compose.runOnUiThread(show)
    compose
        .onNodeWithTag(C.Tag.prescriptions_list)
        .performScrollToNode(hasTestTag(C.Tag.prescriptionsItem("p20")))

    // Rotating recreates the activity; the list's ViewModel and where it was scrolled survive it
    compose.activityRule.scenario.recreate()
    compose.runOnUiThread(show)

    compose.onNodeWithTag(C.Tag.prescriptionsItem("p20")).assertExists()
    compose.onAllNodesWithTag(C.Tag.prescriptionsItem("p1")).assertCountEquals(0)
    compose.runOnIdle { repository.seed("anne", pain) }
    compose
        .onNodeWithTag(C.Tag.prescriptions_list)
        .performScrollToNode(hasTestTag(C.Tag.prescriptionsItem("pain")))
    compose.onNodeWithText("Paracetamol 1 g", substring = true).assertExists()
  }
}
