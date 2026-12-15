// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.overview.caregiver

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.assertTouchWidthIsEqualTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.navigation.testing.TestNavHostController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.carecircle.CaregiverName
import com.github.se.oncompanion.domain.carecircle.FollowedPatient
import com.github.se.oncompanion.domain.carecircle.ObserveCareSection
import com.github.se.oncompanion.domain.medication.DoseCount
import com.github.se.oncompanion.domain.notification.NotifyThePatient
import com.github.se.oncompanion.domain.planning.ObserveCarePlanning
import com.github.se.oncompanion.model.carecircle.CareCircleMember
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.CarePermission.PLANNING
import com.github.se.oncompanion.model.carecircle.CarePermission.PRESCRIPTIONS
import com.github.se.oncompanion.model.carecircle.CarePermission.SYMPTOMS
import com.github.se.oncompanion.model.carecircle.FakeCareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.FakeLastOpened
import com.github.se.oncompanion.model.carecircle.JoinedCareCircle
import com.github.se.oncompanion.model.medication.FakeMedicationRepository
import com.github.se.oncompanion.model.medication.FakeTakenDosesRepository
import com.github.se.oncompanion.model.note.FakeNoteRepository
import com.github.se.oncompanion.model.notification.FakeNotificationRepository
import com.github.se.oncompanion.model.planning.FakePlanningRepository
import com.github.se.oncompanion.model.planning.PlanningItem
import com.github.se.oncompanion.model.planning.PlanningSource
import com.github.se.oncompanion.model.planning.PlanningTiming
import com.github.se.oncompanion.model.symptom.FakeSymptomRepository
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.model.symptom.SymptomType.FATIGUE
import com.github.se.oncompanion.model.symptom.SymptomType.NAUSEA
import com.github.se.oncompanion.model.symptom.SymptomType.OTHER
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.SMALL_LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertSameColor
import com.github.se.oncompanion.ui.assertTextInside
import com.github.se.oncompanion.ui.carecircle.ChosenPatient
import com.github.se.oncompanion.ui.carecircle.WhoseCareSwitch
import com.github.se.oncompanion.ui.carecircle.WhoseCareViewModel
import com.github.se.oncompanion.ui.colorAt
import com.github.se.oncompanion.ui.common.TodayMedication
import com.github.se.oncompanion.ui.navigation.NavigationActions
import com.github.se.oncompanion.ui.navigation.Tab
import com.github.se.oncompanion.ui.navigation.TopLevelNavigation
import com.github.se.oncompanion.ui.overview.LatestEntry
import com.github.se.oncompanion.ui.overview.NextUp
import com.github.se.oncompanion.ui.overview.OverviewShortcut
import com.github.se.oncompanion.ui.overview.TodayItemKind
import com.github.se.oncompanion.ui.overview.caregiver.SectionVisibility.PRIVATE
import com.github.se.oncompanion.ui.overview.caregiver.SectionVisibility.SHOWN
import com.github.se.oncompanion.ui.symptom.label
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import com.github.se.oncompanion.ui.theme.StoneCardDark
import com.github.se.oncompanion.ui.theme.StoneCardLight
import com.github.se.oncompanion.ui.theme.StonePageDark
import com.github.se.oncompanion.ui.theme.StonePageLight
import java.time.Clock
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** Tests of [CaregiverOverviewScreen]. */
@RunWith(AndroidJUnit4::class)
class CaregiverOverviewScreenTest {

  // An activity rule, so the phone can be rotated (the activity recreated)
  @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

  /** Saturday 3 October 2026, 9:00. */
  private val morning = LocalDateTime.of(2026, 10, 3, 9, 0)

  private val yoga =
      NextUp(
          TodayItemKind.EVENT,
          "yoga",
          "Gentle yoga for patients",
          morning.withHour(10),
          "Wellness center",
      )

  private fun sections(vararg private: CarePermission) =
      listOf(PLANNING, PRESCRIPTIONS, SYMPTOMS).associateWith {
        if (it in private) PRIVATE else SHOWN
      }

  private val shared =
      CaregiverOverviewUiState(
          now = morning,
          firstName = "Marc",
          nextUp = yoga,
          sections = sections(),
          isLoading = false,
      )

  /** An entry the patient logged at [at], as the ViewModel gives it to the card. */
  private fun latest(
      at: LocalDateTime = morning.minusDays(1).withHour(18).withMinute(10),
      symptoms: List<Pair<SymptomType, Int?>> = listOf(NAUSEA to 7, FATIGUE to 6),
      overall: Int? = null,
      otherName: String? = null,
  ) =
      LatestEntry(
          SymptomEntry(
              types = symptoms.map { it.first },
              occurredAt = at.toInstant(ZoneOffset.UTC),
              otherName = otherName,
          ),
          at,
          symptoms,
          overall,
      )

  /** A medication of today's, as the ViewModel gives it to the card. */
  private fun todays(name: String, frequency: String, taken: Int = 0) =
      TodayMedication(
          key = "medication:$name",
          medicationId = name,
          name = "$name 8 mg",
          frequency = frequency,
          dailyDoses = DoseCount.describe(frequency),
          dosesPerDay = DoseCount.of(frequency),
          taken = taken,
      )

  /** One taken several times a day and partly taken, one once a day, one only if needed. */
  private val medications =
      listOf(
          todays("Ondansetron", "1-1-1", taken = 1),
          todays("Dexamethasone", "1-0-0"),
          todays("Paracetamol", "si besoin"),
      )

  /** What the journal card says of the nausea of [latest]. */
  private val nauseaAt7
    get() =
        compose.activity.run {
          getString(R.string.overview_entry_strength, getString(NAUSEA.label), 7)
        }

  private fun setContent(
      state: CaregiverOverviewUiState,
      actions: CaregiverOverviewActions = CaregiverOverviewActions(),
  ) {
    compose.setContent { CaregiverOverviewContent(state, "Alex", actions) }
  }

  // ----- States -----

  @Test
  fun header_greetsTheCaregiver_andTheDayIsThePatients() {
    setContent(shared)

    compose.onNodeWithTag(C.Tag.overview_greeting).assertIsDisplayed()
    compose.onNodeWithText("Good morning, Marc").assertIsDisplayed()
    compose.onNodeWithText("Alex's day").assertIsDisplayed()
  }

  @Test
  fun eachState_showsOnlyItsOwnContent() {
    var state by mutableStateOf(shared)
    compose.setContent { CaregiverOverviewContent(state, "Alex", CaregiverOverviewActions()) }
    val day =
        listOf(
            C.Tag.caregiver_overview_loading,
            C.Tag.caregiver_overview_error,
            C.Tag.overview_next_up,
            C.Tag.overview_nothing_planned,
        )
    val cases =
        listOf(
            shared.copy(isLoading = true) to C.Tag.caregiver_overview_loading,
            // An error wins over a loading left from before
            shared.copy(isLoading = true, hasError = true) to C.Tag.caregiver_overview_error,
            shared to C.Tag.overview_next_up,
            shared.copy(nextUp = null) to C.Tag.overview_nothing_planned,
        )
    for ((shown, expected) in cases) {
      state = shown
      compose.waitForIdle()
      day.forEach { tag ->
        val node = compose.onNodeWithTag(tag)
        if (tag == expected) node.assertExists() else node.assertDoesNotExist()
      }
      // Everything is shared: no banner, no locked card
      compose.onNodeWithTag(C.Tag.caregiver_overview_shared_only).assertDoesNotExist()
    }
  }

  @Test
  fun helpPill_showsOnlyWithSomethingToDo_onceTheDayIsLoaded() {
    val canHelp = shared.copy(helpActions = listOf(HelpAction.LOG_SYMPTOM))
    var state by mutableStateOf(canHelp)
    var opened = 0
    compose.setContent {
      CaregiverOverviewContent(state, "Alex", CaregiverOverviewActions(onOpenHelp = { opened++ }))
    }
    compose.onNodeWithTag(C.Tag.caregiver_overview_help).assertTextEquals("Help Alex")
    compose.onNodeWithTag(C.Tag.caregiver_overview_help).performClick()
    assertEquals(1, opened)

    for (hidden in
        listOf(
            canHelp.copy(helpActions = emptyList()),
            canHelp.copy(isLoading = true),
            canHelp.copy(hasError = true),
        )) {
      state = hidden
      compose.waitForIdle()
      compose.onNodeWithTag(C.Tag.caregiver_overview_help).assertDoesNotExist()
    }
  }

  @Test
  fun nothingUpcoming_saysNothingElseToday_onceTheDayHasStarted() {
    var state by mutableStateOf(shared.copy(nextUp = null))
    compose.setContent { CaregiverOverviewContent(state, "Alex", CaregiverOverviewActions()) }
    val nothingPlanned = compose.activity.getString(R.string.overview_nothing_today)
    val nothingElse = compose.activity.getString(R.string.overview_nothing_else_today)

    compose.onNodeWithText(nothingPlanned).assertIsDisplayed()
    compose.onNodeWithText(nothingElse).assertDoesNotExist()

    state = state.copy(dayStarted = true)
    compose.waitForIdle()
    compose.onNodeWithText(nothingElse).assertIsDisplayed()
    compose.onNodeWithText(nothingPlanned).assertDoesNotExist()
  }

  @Test
  fun nothingUpcoming_whileEventsArePrivate_saysNothingShared_andWhatIsntShared() {
    var state by mutableStateOf(shared.copy(nextUp = null, hidesEvents = true))
    compose.setContent { CaregiverOverviewContent(state, "Alex", CaregiverOverviewActions()) }
    val hidden = "Alex doesn't share their events."
    // The day may not be free, so it never says nothing is planned
    val cases =
        listOf(
            false to compose.activity.getString(R.string.caregiver_overview_nothing_shared_today),
            true to
                compose.activity.getString(R.string.caregiver_overview_nothing_else_shared_today),
        )
    for ((started, title) in cases) {
      state = state.copy(dayStarted = started)
      compose.waitForIdle()
      compose.assertTextInside(title, C.Tag.overview_nothing_planned)
      compose.assertTextInside(hidden, C.Tag.overview_nothing_planned)
      compose
          .onNodeWithText(compose.activity.getString(R.string.overview_nothing_today))
          .assertDoesNotExist()
      compose
          .onNodeWithText(compose.activity.getString(R.string.overview_nothing_else_today))
          .assertDoesNotExist()
    }
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE, fontScale = 2f)
  fun nothingShared_isWhole_inLandscape_atDoubleFontSize() {
    setContent(shared.copy(nextUp = null, hidesEvents = true))

    compose.onNodeWithTag(C.Tag.overview_nothing_planned).performScrollTo().assertIsFullyVisible()
  }

  @Test
  fun error_saysWhoseDay_andRetryReloads() {
    var retried = 0
    setContent(shared.copy(hasError = true), CaregiverOverviewActions(onRetry = { retried++ }))

    compose.onNodeWithText("Couldn't load Alex's day").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.caregiver_overview_retry).performClick()

    assertEquals(1, retried)
  }

  @Test
  fun partlyShared_showsALockedCardPerPrivateSection_andNothingOfItsData() {
    // Even if a Next up were left in the state, a private planning shows none of it
    setContent(shared.copy(sections = sections(PLANNING, SYMPTOMS)))

    compose
        .onNodeWithText("You see what Alex chose to share. Only Alex can change it.")
        .assertIsDisplayed()
    compose.assertTextInside("Planning", C.Tag.caregiverOverviewPrivate(PLANNING.name))
    compose.assertTextInside(
        "Alex keeps this private",
        C.Tag.caregiverOverviewPrivate(PLANNING.name),
    )
    compose.onNodeWithTag(C.Tag.caregiverOverviewPrivate(SYMPTOMS.name)).assertExists()
    compose.onNodeWithTag(C.Tag.caregiverOverviewPrivate(PRESCRIPTIONS.name)).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.overview_next_up).assertDoesNotExist()
    compose.onNodeWithText(yoga.title, substring = true).assertDoesNotExist()
  }

  // ----- The journal -----

  @Test
  fun journal_saysWhenTheNewestEntryWasLogged_andWhat() {
    var state by mutableStateOf(shared)
    compose.setContent { CaregiverOverviewContent(state, "Alex", CaregiverOverviewActions()) }
    val cases =
        listOf(
            latest() to listOf("Yesterday at 6:10 PM", "Nausea\u00A07/10 · Fatigue\u00A06/10"),
            latest(morning.withHour(8).withMinute(30)) to listOf("Today at 8:30 AM"),
            latest(morning.minusDays(17).withHour(18).withMinute(10)) to
                listOf("Sep 16, 2026 at 6:10 PM"),
            latest(morning.minusYears(1)) to listOf("Oct 3, 2025 at 9:00 AM"),
            // Saved before a strength per symptom: the entry's one intensity, once
            latest(symptoms = listOf(NAUSEA to null, FATIGUE to null), overall = 6) to
                listOf("Nausea, Fatigue\u00A0·\u00A06/10"),
            latest(symptoms = listOf(NAUSEA to null, FATIGUE to null)) to listOf("Nausea, Fatigue"),
            // A strength for some symptoms only: the others by their name alone
            latest(symptoms = listOf(NAUSEA to null, FATIGUE to 4)) to
                listOf("Nausea · Fatigue\u00A04/10"),
            // "Other" by the name it was given, or "Other" in older entries
            latest(symptoms = listOf(OTHER to 4), otherName = "Hiccups") to
                listOf("Hiccups\u00A04/10"),
            latest(symptoms = listOf(OTHER to 4)) to listOf("Other\u00A04/10"),
        )
    for ((entry, texts) in cases) {
      state = shared.copy(latestEntry = entry)
      compose.waitForIdle()
      texts.forEach { compose.assertTextInside(it, C.Tag.caregiver_overview_journal) }
    }
  }

  @Test
  fun journalEmptiedWhileOpen_theCardSaysNoEntriesYet_andStillOpensTheJournal() {
    var state by mutableStateOf(shared.copy(latestEntry = latest()))
    var opened = 0
    compose.setContent {
      CaregiverOverviewContent(
          state,
          "Alex",
          CaregiverOverviewActions(onOpenJournal = { opened++ }),
      )
    }
    compose.assertTextInside(
        "Nausea\u00A07/10 · Fatigue\u00A06/10",
        C.Tag.caregiver_overview_journal,
    )

    state = shared
    compose.waitForIdle()

    compose.assertTextInside("Journal", C.Tag.caregiver_overview_journal)
    compose.assertTextInside("No entries yet", C.Tag.caregiver_overview_journal)
    compose.onNodeWithText(nauseaAt7, substring = true).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.caregiver_overview_full_journal).performScrollTo().performClick()
    assertEquals(1, opened)
  }

  @Test
  fun privateSymptoms_showTheLockedCard_andNothingOfTheEntry() {
    // Even if an entry were left in the state
    setContent(shared.copy(sections = sections(SYMPTOMS), latestEntry = latest()))

    compose.onNodeWithTag(C.Tag.caregiverOverviewPrivate(SYMPTOMS.name)).assertExists()
    compose.onNodeWithTag(C.Tag.caregiver_overview_journal).assertDoesNotExist()
    compose
        .onNodeWithText(compose.activity.getString(NAUSEA.label), substring = true)
        .assertDoesNotExist()
  }

  @Test
  fun nextUp_opensItsEventOrAppointment_andPlanningOpensPlanning() {
    val opened = mutableListOf<String>()
    var state by mutableStateOf(shared)
    val actions =
        CaregiverOverviewActions(
            onOpenPlanning = { opened += "planning" },
            onOpenAppointment = { opened += "appointment $it" },
            onOpenEvent = { opened += "event $it" },
        )
    compose.setContent { CaregiverOverviewContent(state, "Alex", actions) }

    compose.onNodeWithTag(C.Tag.overview_next_up).performClick()
    state = shared.copy(nextUp = yoga.copy(kind = TodayItemKind.APPOINTMENT, id = "chemo"))
    compose.onNodeWithTag(C.Tag.overview_next_up).performClick()
    compose.onNodeWithTag(C.Tag.overview_next_up_planning_link).performClick()

    assertEquals(listOf("event yoga", "appointment chemo", "planning"), opened)
  }

  @Test
  fun header_switchesPatient_andOpensTheProfile() {
    val opened = mutableListOf<String>()
    setContent(
        shared,
        CaregiverOverviewActions(
            onSwitchPatient = { opened += "whose care" },
            onOpenProfile = { opened += "profile" },
        ),
    )

    compose.onNodeWithTag(C.Tag.overview_whose_care).performClick()
    compose.onNodeWithTag(C.Tag.overview_shortcut_profile).performClick()

    assertEquals(listOf("whose care", "profile"), opened)
  }

  @Test
  fun sharedSections_keepTheirTiles_privateOnesDont() {
    val opened = mutableListOf<OverviewShortcut>()
    var state by mutableStateOf(shared.copy(sections = sections(SYMPTOMS)))
    compose.setContent {
      CaregiverOverviewContent(
          state,
          "Alex",
          CaregiverOverviewActions(onOpenShortcut = { opened += it }),
      )
    }

    compose.onNodeWithTag(OverviewShortcut.SYMPTOMS.testTag).assertDoesNotExist()
    // Shared prescriptions have the medications card, even on a day without any: no tile for them
    compose.onNodeWithTag(OverviewShortcut.PRESCRIPTIONS.testTag).assertDoesNotExist()
    compose
        .onNodeWithTag(C.Tag.caregiver_overview_prescriptions_link)
        .performScrollTo()
        .performClick()
    // Never the care circle, which only the patient manages
    compose
        .onNodeWithText(compose.activity.getString(R.string.care_circle_title))
        .assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.circle_button).assertDoesNotExist()
    assertEquals(listOf(OverviewShortcut.PRESCRIPTIONS), opened)

    state = shared.copy(sections = sections(PLANNING, PRESCRIPTIONS, SYMPTOMS))
    compose.onNodeWithTag(C.Tag.overview_shortcuts).assertDoesNotExist()

    // Shared symptoms have the journal card, which opens them: no tile for them
    state = shared.copy(sections = sections(PLANNING, PRESCRIPTIONS))
    compose.onNodeWithTag(C.Tag.caregiver_overview_journal).assertExists()
    compose.onNodeWithTag(C.Tag.overview_shortcuts).assertDoesNotExist()
  }

  // ----- Today's medications -----

  @Test
  fun medications_readOnly_sayTheDosesTaken_andOpenThePrescriptions() {
    val opened = mutableListOf<OverviewShortcut>()
    setContent(
        shared.copy(todayMedications = medications.take(2)),
        CaregiverOverviewActions(onOpenShortcut = { opened += it }),
    )

    compose.assertTextInside("Medications today", C.Tag.overview_medications)
    compose.assertTextInside("3 times a day", C.Tag.overviewMedication("medication:Ondansetron"))
    compose.assertTextInside("1 of 3", C.Tag.overviewMedication("medication:Ondansetron"))
    // Once a day too: no button says it on the caregiver's card
    compose.assertTextInside("Once a day", C.Tag.overviewMedication("medication:Dexamethasone"))
    compose.assertTextInside("0 of 1", C.Tag.overviewMedication("medication:Dexamethasone"))
    for (medication in medications.take(2)) {
      compose.onNodeWithTag(C.Tag.overviewDoseButton(medication.key)).assertDoesNotExist()
      // Nothing to tap, nor anything TalkBack would announce as a button
      compose.onNodeWithTag(C.Tag.overviewMedication(medication.key)).assertHasNoClickAction()
    }
    compose
        .onNode(
            hasTestTag(C.Tag.overviewMedication("medication:Ondansetron")) and
                hasContentDescription("1 of 3 doses taken today", substring = true)
        )
        .assertExists()
    // The card opens the prescriptions, so their tile goes
    compose.onNodeWithTag(OverviewShortcut.PRESCRIPTIONS.testTag).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.caregiver_overview_prescriptions_link).performClick()
    assertEquals(listOf(OverviewShortcut.PRESCRIPTIONS), opened)
  }

  @Test
  fun medications_ifNeededOrWithoutTheirDoses_showNoBarNorCount() {
    // "If needed", and doses that couldn't be read (the ViewModel gives none to count)
    val withoutDoses = todays("Ondansetron", "1-1-1").copy(dosesPerDay = null)
    setContent(shared.copy(todayMedications = listOf(medications[2], withoutDoses)))

    // Taken only if needed: its chip, and nothing to count
    compose.assertTextInside("If needed", C.Tag.overviewMedication("medication:Paracetamol"))
    compose.assertTextInside("3 times a day", C.Tag.overviewMedication("medication:Ondansetron"))
    // "0 of 0" without its numbers, so whatever the count
    val anyCount = compose.activity.getString(R.string.overview_doses_taken, 0, 0).trim('0')
    compose.onNodeWithText(anyCount, substring = true).assertDoesNotExist()
  }

  @Test
  fun manyMedications_countThemInTheTitle_andMoreOpensThePrescriptions() {
    val opened = mutableListOf<OverviewShortcut>()
    setContent(
        shared.copy(todayMedications = medications + todays("Lorazepam", "0-0-1")),
        CaregiverOverviewActions(onOpenShortcut = { opened += it }),
    )

    compose.assertTextInside("Medications today · 4", C.Tag.overview_medications)
    compose.onNodeWithText("Paracetamol 8 mg").assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.overview_more_medications).performScrollTo().performClick()
    assertEquals(listOf(OverviewShortcut.PRESCRIPTIONS), opened)
  }

  @Test
  fun medications_showOnlyWhileThePrescriptionsAreShared_andSayWhenThereAreNone() {
    var state by
        mutableStateOf(
            shared.copy(sections = sections(PRESCRIPTIONS), todayMedications = medications)
        )
    compose.setContent { CaregiverOverviewContent(state, "Alex", CaregiverOverviewActions()) }

    // Even if medications were left in the state, private prescriptions show none of them
    compose.onNodeWithTag(C.Tag.caregiverOverviewPrivate(PRESCRIPTIONS.name)).assertExists()
    compose.onNodeWithTag(C.Tag.overview_medications).assertDoesNotExist()
    compose.onNodeWithText("Ondansetron 8 mg").assertDoesNotExist()

    compose.onNodeWithTag(C.Tag.caregiver_overview_no_medications).assertDoesNotExist()

    // Shared, on a day without medications: the card says so, instead of the tile
    state = shared.copy(sections = sections(PLANNING, SYMPTOMS), todayMedications = emptyList())
    compose.waitForIdle()
    compose.onNodeWithTag(C.Tag.overview_medications).assertExists()
    compose
        .onNodeWithTag(C.Tag.caregiver_overview_no_medications)
        .assertTextEquals(compose.activity.getString(R.string.caregiver_overview_no_medications))
    compose.onNodeWithTag(OverviewShortcut.PRESCRIPTIONS.testTag).assertDoesNotExist()

    // With some, the list and no such line
    state = shared.copy(sections = sections(PLANNING, SYMPTOMS), todayMedications = medications)
    compose.waitForIdle()
    compose.onNodeWithText("Ondansetron 8 mg").assertExists()
    compose.onNodeWithTag(C.Tag.caregiver_overview_no_medications).assertDoesNotExist()
  }

  @Test
  fun medicationsLoaded_butTheDayFailedOrIsLoading_thePrescriptionsTileStays() {
    val opened = mutableListOf<OverviewShortcut>()
    var state by mutableStateOf(shared.copy(todayMedications = medications))
    compose.setContent {
      CaregiverOverviewContent(
          state,
          "Alex",
          CaregiverOverviewActions(onOpenShortcut = { opened += it }),
      )
    }
    compose.onNodeWithTag(C.Tag.overview_medications).assertExists()
    compose.onNodeWithTag(OverviewShortcut.PRESCRIPTIONS.testTag).assertDoesNotExist()

    // The journal or the planning failed (or is still loading): no medications card, so the tile
    // is the only way left to the prescriptions
    for (day in listOf(shared.copy(hasError = true), shared.copy(isLoading = true))) {
      state = day.copy(todayMedications = medications)
      compose.waitForIdle()
      compose.onNodeWithTag(C.Tag.overview_medications).assertDoesNotExist()
      compose.onNodeWithTag(OverviewShortcut.PRESCRIPTIONS.testTag).performScrollTo().performClick()
    }
    compose.runOnIdle {
      assertEquals(listOf(OverviewShortcut.PRESCRIPTIONS, OverviewShortcut.PRESCRIPTIONS), opened)
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun noteSent_neverCoversTheEndOfTheDay() {
    compose.setContent {
      CaregiverOverviewContent(
          shared,
          "Alex",
          CaregiverOverviewActions(),
          noteSentAt = LocalTime.of(9, 12),
      )
    }
    // Scrolled to the very end: the day ends above the bar, not under its fade
    compose.onNode(hasScrollAction()).performTouchInput { repeat(4) { swipeUp() } }
    compose.waitForIdle()

    val dayEnd =
        compose.onNodeWithTag(C.Tag.caregiver_overview_shared_day).getUnclippedBoundsInRoot()
    val bar = compose.onNodeWithTag(C.Tag.gentle_note_sent).getUnclippedBoundsInRoot()
    assertTrue("${dayEnd.bottom} over ${bar.top}", dayEnd.bottom <= bar.top)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w360dp-h640dp", fontScale = 2f)
  fun largestFont_theMedicationsAreWhole_onceScrolledTo() {
    assertMedicationsReachable()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE, fontScale = 2f)
  fun largestFontInLandscape_theMedicationsAreWhole_onceScrolledTo() {
    assertMedicationsReachable()
  }

  private fun assertMedicationsReachable() {
    setContent(shared.copy(todayMedications = medications.take(2), latestEntry = latest()))

    (listOf(C.Tag.overview_medications, C.Tag.caregiver_overview_prescriptions_link) +
            medications.take(2).map { C.Tag.overviewMedication(it.key) } +
            C.Tag.caregiver_overview_journal)
        .forEach { compose.onNodeWithTag(it).performScrollTo().assertIsFullyVisible() }
    compose.onNodeWithText("1 of 3").assertExists()
  }

  // ----- Layout -----

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscape_showsTheRail_andTheDayAndItsActionsCanBeReached() {
    var state by
        mutableStateOf(shared.copy(sections = sections(PRESCRIPTIONS), latestEntry = latest()))
    compose.setContent {
      TopLevelNavigation(Tab.OVERVIEW, {}) { navigationBar ->
        CaregiverOverviewContent(
            state,
            "Alex",
            CaregiverOverviewActions(),
            bottomBar = navigationBar ?: {},
        )
      }
    }

    compose.onNodeWithTag(C.Tag.navigation_rail).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.bottom_navigation_bar).assertDoesNotExist()

    listOf(
            C.Tag.overview_next_up,
            C.Tag.caregiverOverviewPrivate(PRESCRIPTIONS.name),
            C.Tag.caregiver_overview_journal,
        )
        .forEach { compose.onNodeWithTag(it).performScrollTo().assertIsFullyVisible() }

    state = shared.copy(hasError = true)
    compose.onNodeWithTag(C.Tag.caregiver_overview_retry).performScrollTo().assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w360dp-h640dp", fontScale = 2f)
  fun largestFont_everyCardIsWhole_onceScrolledTo() {
    setContent(shared.copy(sections = sections(PRESCRIPTIONS), latestEntry = latest()))

    listOf(
            C.Tag.overview_whose_care,
            C.Tag.caregiver_overview_shared_only,
            C.Tag.overview_next_up,
            C.Tag.caregiverOverviewPrivate(PRESCRIPTIONS.name),
            C.Tag.caregiver_overview_journal,
            C.Tag.caregiver_overview_full_journal,
        )
        .forEach { compose.onNodeWithTag(it).performScrollTo().assertIsFullyVisible() }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w360dp-h640dp", fontScale = 2f)
  fun largestFont_helpAlexFitsBesideAlexsDay() {
    setContent(shared.copy(helpActions = HelpAction.entries))

    listOf(C.Tag.caregiver_overview_day_title, C.Tag.caregiver_overview_help).forEach {
      compose.onNodeWithTag(it).performScrollTo().assertIsFullyVisible()
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun lockedCard_isAStoneCard_inBothThemes() {
    var dark by mutableStateOf(false)
    compose.setContent {
      OncompanionTheme(darkTheme = dark) {
        CaregiverOverviewContent(
            shared.copy(sections = sections(PLANNING)),
            "Alex",
            CaregiverOverviewActions(),
        )
      }
    }
    for ((isDark, card) in listOf(false to StoneCardLight, true to StoneCardDark)) {
      dark = isDark
      compose.waitForIdle()
      // In the bottom padding, inside the rounded corner and away from the lock and the text
      val node = compose.onNodeWithTag(C.Tag.caregiverOverviewPrivate(PLANNING.name))
      val height = with(compose.density) { node.fetchSemanticsNode().size.height.toDp() }
      assertSameColor("locked card, dark=$isDark", card, node.colorAt(24.dp, height - 6.dp))
    }
  }

  // ----- With its ViewModel -----

  @Test
  fun phoneRotated_thePatientsDayIsStillShown_andAPrivateSectionStaysHidden() {
    val patient = FollowedPatient(PLANNING, PRESCRIPTIONS, SYMPTOMS)
    val zone = ZoneOffset.UTC
    val medications =
        FakePlanningRepository().apply {
          items.value =
              listOf(
                  PlanningItem(
                      PlanningSource.Medication("prescription", "ondansetron"),
                      PlanningTiming.DateOnly(morning.toLocalDate()),
                      "Ondansetron",
                      frequency = "1-1-1",
                  )
              )
        }
    val doses =
        FakeTakenDosesRepository().apply {
          runBlocking { setTaken("patient", morning.toLocalDate(), "ondansetron", 1) }
        }
    val planning =
        FakePlanningRepository().apply {
          items.value =
              listOf(
                  PlanningItem(
                      PlanningSource.Event("yoga"),
                      PlanningTiming.Timed(morning.withHour(10).toInstant(zone)),
                      yoga.title,
                  )
              )
        }
    val viewModel =
        CaregiverOverviewViewModel(
            patientUid = "patient",
            authRepository = patient.auth,
            profileRepository = patient.profiles,
            observePlanning = ObserveCarePlanning(patient.sectionAccess, planning, patient.circle),
            symptomRepository =
                FakeSymptomRepository().apply {
                  seed(
                      "patient",
                      SymptomEntry(
                          id = "nausea",
                          types = listOf(NAUSEA),
                          occurredAt = morning.withHour(8).toInstant(zone),
                          strengths = mapOf(NAUSEA to 7),
                      ),
                  )
                },
            observeSection = ObserveCareSection(patient.sectionAccess),
            medications = medications,
            takenDoses = doses,
            resolveAccess = patient.careAccess,
            clock = Clock.fixed(morning.toInstant(zone), zone),
            zoneId = zone,
        )
    val show = {
      compose.activity.setContent {
        CaregiverOverviewScreen(
            viewModel = viewModel,
            patient = ChosenPatient("patient", "Alex"),
            navigationActions = NavigationActions(TestNavHostController(LocalContext.current)),
            onOpenAppointment = {},
            onOpenEvent = {},
            whoseCare = WhoseCareSwitch(whoseCareOf(patient), {}, {}, {}),
        )
      }
    }
    compose.runOnUiThread(show)
    compose.assertTextInside(yoga.title, C.Tag.overview_next_up)
    compose.assertTextInside("1 of 3", C.Tag.overview_medications)
    compose.assertTextInside("Nausea\u00A07/10", C.Tag.caregiver_overview_journal)
    compose.onNodeWithText("Good morning, Sam").assertIsDisplayed()
    // A caregiver's bottom bar has no Prescriptions tab: they open the shared list from here
    compose.onNodeWithTag(C.Tag.bottom_navigation_tab_overview).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.bottom_navigation_tab_prescriptions).assertDoesNotExist()

    // Rotating recreates the activity; the ViewModel survives it
    compose.activityRule.scenario.recreate()
    compose.runOnUiThread(show)
    compose.assertTextInside(yoga.title, C.Tag.overview_next_up)
    compose.assertTextInside("1 of 3", C.Tag.overview_medications)
    compose.assertTextInside("Nausea\u00A07/10", C.Tag.caregiver_overview_journal)

    // The patient stops sharing their planning, then their symptoms, while the Overview is open
    patient.shares(PRESCRIPTIONS, SYMPTOMS)
    ShadowLooper.idleMainLooper()
    compose.onNodeWithTag(C.Tag.caregiverOverviewPrivate(PLANNING.name)).assertIsDisplayed()
    compose.onNodeWithText(yoga.title).assertDoesNotExist()
    patient.shares(SYMPTOMS)
    ShadowLooper.idleMainLooper()
    compose.onNodeWithTag(C.Tag.caregiverOverviewPrivate(PRESCRIPTIONS.name)).assertIsDisplayed()
    compose.onNodeWithText("Ondansetron", substring = true).assertDoesNotExist()
    patient.shares()
    ShadowLooper.idleMainLooper()
    compose
        .onNodeWithTag(C.Tag.caregiverOverviewPrivate(SYMPTOMS.name))
        .performScrollTo()
        .assertIsDisplayed()
    compose.onNodeWithText(nauseaAt7).assertDoesNotExist()
  }

  // ----- "Whose care?" over the Overview -----

  /** What the people followed logged, for the news in "Whose care?". */
  private val journals = FakeSymptomRepository()

  /** When the caregiver last had each day open; this test's own, never the app's. */
  private val lastOpened = FakeLastOpened()

  /** The Overview's morning, as an instant. */
  private val morningInstant = morning.toInstant(ZoneOffset.UTC)

  /**
   * "Whose care?" for "caregiver", who follows [patient] ("patient", Alex) and Anne, who shares
   * [annesSections].
   */
  private fun whoseCareOf(
      patient: FollowedPatient,
      annesSections: Set<CarePermission> = setOf(PLANNING),
  ): WhoseCareViewModel {
    patient.circle.setMembers(
        "p-anne",
        listOf(CareCircleMember(uid = "caregiver", firstName = "Sam", permissions = annesSections)),
    )
    val invites =
        FakeCareCircleInviteRepository().apply {
          setJoinedCircles(
              "caregiver",
              listOf(JoinedCareCircle("patient", "Alex"), JoinedCareCircle("p-anne", "Anne")),
          )
        }
    return WhoseCareViewModel(
        patient.auth,
        invites,
        patient.circle,
        journals,
        FakeMedicationRepository(),
        lastOpened,
        Clock.fixed(morningInstant, ZoneOffset.UTC),
        ZoneOffset.UTC,
    )
  }

  /** The "Whose care?" ViewModel of the Overview last shown. */
  private lateinit var whoseCareViewModel: WhoseCareViewModel
  /** The routes the Overview opened, in order. */
  private val navigated = mutableListOf<String>()

  /** Records each route in [navigated] instead of opening it. */
  private fun recordingNavigation(navController: TestNavHostController) =
      object : NavigationActions(navController) {
        override fun navigateTo(screen: String) {
          navigated += screen
        }
      }

  /** The notes the caregiver sent from Alex's Overview. */
  private val sentNotes = FakeNoteRepository()

  /** What the header's "Whose care?" was asked to do, in order. */
  private val whoseCareCalls = mutableListOf<String>()

  /** Alex's Overview with its ViewModels, as the app shows it; returns how to show it again. */
  private fun showAlexsOverview(
      patient: FollowedPatient = FollowedPatient(PLANNING),
      annesSections: Set<CarePermission> = setOf(PLANNING),
  ): () -> Unit {
    val viewModel =
        CaregiverOverviewViewModel(
            patientUid = "patient",
            authRepository = patient.auth,
            profileRepository = patient.profiles,
            observePlanning =
                ObserveCarePlanning(
                    patient.sectionAccess,
                    FakePlanningRepository(),
                    patient.circle,
                ),
            symptomRepository = FakeSymptomRepository(),
            observeSection = ObserveCareSection(patient.sectionAccess),
            medications = FakePlanningRepository(),
            takenDoses = FakeTakenDosesRepository(),
            resolveAccess = patient.careAccess,
            clock = Clock.fixed(morning.toInstant(ZoneOffset.UTC), ZoneOffset.UTC),
            zoneId = ZoneOffset.UTC,
        )
    val note =
        GentleNoteViewModel(
            patientUid = "patient",
            notes = sentNotes,
            notifyThePatient = NotifyThePatient(FakeNotificationRepository()),
            authRepository = patient.auth,
            caregiverName = CaregiverName(patient.profiles, patient.auth),
            clock = Clock.fixed(morning.withMinute(12).toInstant(ZoneOffset.UTC), ZoneOffset.UTC),
        )
    val whoseCare =
        WhoseCareSwitch(
            viewModel = whoseCareOf(patient, annesSections).also { whoseCareViewModel = it },
            onChoose = { whoseCareCalls += "choose ${it.firstName}" },
            onFollowSomeoneNew = { whoseCareCalls += "follow" },
            onSignedOut = { whoseCareCalls += "signed out" },
        )
    val show = {
      compose.activity.setContent {
        CaregiverOverviewScreen(
            viewModel = viewModel,
            patient = ChosenPatient("patient", "Alex"),
            navigationActions = recordingNavigation(TestNavHostController(LocalContext.current)),
            onOpenAppointment = {},
            onOpenEvent = {},
            whoseCare = whoseCare,
            note = note,
        )
      }
    }
    compose.runOnUiThread(show)
    return show
  }

  private fun openWhoseCare() {
    compose.onNodeWithTag(C.Tag.overview_whose_care).performClick()
    compose.waitUntil(5_000) {
      compose.onAllNodesWithTag(C.Tag.whoseCarePatient("p-anne")).fetchSemanticsNodes().isNotEmpty()
    }
  }

  @Test
  fun whoseCare_opensOverTheOverview_andChoosingAnne_closesItOnAnne() {
    showAlexsOverview()
    compose.onNodeWithTag(C.Tag.whose_care_sheet).assertDoesNotExist()

    openWhoseCare()
    // Over the Overview, not instead of it
    compose.onNodeWithTag(C.Tag.whose_care_sheet).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.caregiver_overview_screen).assertExists()
    compose.onNodeWithTag(C.Tag.whoseCarePatient("p-anne")).performClick()

    compose.onNodeWithTag(C.Tag.whose_care_sheet).assertDoesNotExist()
    assertEquals(listOf("choose Anne"), whoseCareCalls)
  }

  @Test
  fun whoseCare_slidesDownBeforeShowingAnne() {
    showAlexsOverview()
    openWhoseCare()
    compose.mainClock.autoAdvance = false

    compose.onNodeWithTag(C.Tag.whoseCarePatient("p-anne")).performClick()
    compose.mainClock.advanceTimeBy(SLIDING_MILLIS)
    // Still sliding: nothing chosen yet
    compose.onNodeWithTag(C.Tag.whose_care_sheet).assertExists()
    assertEquals(emptyList<String>(), whoseCareCalls)
    compose.mainClock.autoAdvance = true
    compose.waitForIdle()

    compose.onNodeWithTag(C.Tag.whose_care_sheet).assertDoesNotExist()
    assertEquals(listOf("choose Anne"), whoseCareCalls)
  }

  @Test
  fun whoseCare_phoneTurnedWhileItSlidesDown_staysOpen_withNothingChosen() {
    val show = showAlexsOverview()
    openWhoseCare()
    compose.mainClock.autoAdvance = false
    compose.onNodeWithTag(C.Tag.whoseCarePatient("p-anne")).performClick()
    compose.mainClock.advanceTimeBy(SLIDING_MILLIS)

    compose.activityRule.scenario.recreate()
    compose.runOnUiThread(show)
    compose.mainClock.autoAdvance = true

    compose.waitUntil(5_000) {
      compose.onAllNodesWithTag(C.Tag.whose_care_sheet).fetchSemanticsNodes().isNotEmpty()
    }
    assertEquals(emptyList<String>(), whoseCareCalls)
  }

  @Test
  fun lake_alexInFront_annesBoatBehind_showsHerDay() {
    showAlexsOverview()
    compose.waitUntil(5_000) {
      compose
          .onAllNodesWithTag(C.Tag.caregiverLakeSwitch("p-anne"))
          .fetchSemanticsNodes()
          .isNotEmpty()
    }

    compose
        .onNodeWithTag(C.Tag.caregiver_lake_shown, useUnmergedTree = true)
        .assertContentDescriptionEquals("Alex, day shown")
    compose.onNodeWithTag(C.Tag.caregiverLakeSwitch("p-anne")).performClick()

    assertEquals(listOf("choose Anne"), whoseCareCalls)
    // The lifted lake, with room for the boats (design: M3, "Paper lake header (lifted)")
    compose.onNodeWithTag(C.Tag.overview_header).assertHeightIsAtLeast(315.dp)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun lake_phoneHeldSideways_hasNoBoats_theButtonStillSwitches() = assertBandWithoutBoats()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w360dp-h640dp", fontScale = 2f)
  fun lake_atLargeFont_hasNoBoats_theButtonStillSwitches() = assertBandWithoutBoats()

  /** The header is the thin band: no boats, and the "Whose care?" button whole, to switch. */
  private fun assertBandWithoutBoats() {
    showAlexsOverview()
    compose.waitUntil(5_000) { !whoseCareViewModel.uiState.value.isLoading }
    compose.waitForIdle()

    compose
        .onNodeWithTag(C.Tag.caregiverLakeBoat("patient"), useUnmergedTree = true)
        .assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.caregiverLakeSwitch("p-anne")).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.overview_whose_care).assertIsFullyVisible()
    openWhoseCare()
    // Nor does the sheet speak of boats
    compose.onNodeWithTag(C.Tag.whose_care_lake_hint).assertDoesNotExist()
  }

  @Test
  fun whoseCare_alexShownNow_orFollowSomeoneNew_closeIt() {
    showAlexsOverview()

    openWhoseCare()
    compose.onNodeWithTag(C.Tag.whoseCarePatient("patient")).performClick()
    compose.onNodeWithTag(C.Tag.whose_care_sheet).assertDoesNotExist()
    openWhoseCare()
    compose.onNodeWithTag(C.Tag.whose_care_follow_new).performClick()

    compose.onNodeWithTag(C.Tag.whose_care_sheet).assertDoesNotExist()
    // Alex was shown already: nothing to choose
    assertEquals(listOf("follow"), whoseCareCalls)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun whoseCare_phoneHeldSideways_opensWhole_notJustTheFirstPerson() {
    assertWhoseCareOpensWhole()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun whoseCare_smallPhoneHeldSideways_opensWhole_notJustTheFirstPerson() {
    assertWhoseCareOpensWhole()
  }

  /** Every row of the sheet can be scrolled to and is shown whole on the screen. */
  private fun assertWhoseCareOpensWhole() {
    showAlexsOverview()

    openWhoseCare()
    compose.waitForIdle()

    // Measured in the window: half open, the sheet's own root still holds Anne's row whole while
    // the screen cuts it
    listOf(C.Tag.whoseCarePatient("p-anne"), C.Tag.whose_care_follow_new).forEach {
      val row = compose.onNodeWithTag(it).performScrollTo().fetchSemanticsNode()
      assertEquals(it, row.size.height.toFloat(), row.boundsInWindow.height)
    }
  }

  @Test
  fun whoseCare_staysOpen_whenThePhoneIsRotated() {
    val show = showAlexsOverview()
    openWhoseCare()

    compose.activityRule.scenario.recreate()
    compose.runOnUiThread(show)

    compose.waitUntil(5_000) {
      compose.onAllNodesWithTag(C.Tag.whose_care_sheet).fetchSemanticsNodes().isNotEmpty()
    }
    compose.onNodeWithTag(C.Tag.whoseCarePatient("p-anne")).assertExists()
  }

  @Test
  fun whoseCare_nobodySignedIn_sendsToSignIn_onceOpened() {
    val signedOut = FollowedPatient(PLANNING).apply { auth.signOut() }
    showAlexsOverview(signedOut)
    compose.waitForIdle()
    // Nothing happens while the sheet is closed: the Overview says it can't load on its own
    assertEquals(emptyList<String>(), whoseCareCalls)

    compose.onNodeWithTag(C.Tag.overview_whose_care).performClick()
    compose.waitForIdle()

    assertEquals(listOf("signed out"), whoseCareCalls)
  }

  /** A journal entry [uid] logged [minutesAgo] before the Overview's morning. */
  private fun logged(uid: String, id: String, minutesAgo: Long) =
      journals.seed(
          uid,
          SymptomEntry(
              id = id,
              types = listOf(NAUSEA),
              strengths = mapOf(NAUSEA to 3),
              occurredAt = morningInstant.minusSeconds(minutesAgo * 60),
              createdAt = morningInstant.minusSeconds(minutesAgo * 60),
          ),
      )

  @Test
  fun whoseCare_annesNewEntry_putsADotOnTheButton_andANewLineInTheSheet() {
    lastOpened.markOpened("caregiver", "p-anne", morningInstant.minusSeconds(2 * 3600))
    logged("p-anne", "anne-1", minutesAgo = 60)
    showAlexsOverview(annesSections = setOf(PLANNING, SYMPTOMS))

    compose.waitUntil(5_000) {
      compose
          .onAllNodesWithTag(C.Tag.overview_whose_care_dot, useUnmergedTree = true)
          .fetchSemanticsNodes()
          .isNotEmpty()
    }
    compose
        .onNodeWithTag(C.Tag.overview_whose_care)
        .assertContentDescriptionEquals("Choose whose care to follow, something new")
    openWhoseCare()
    compose
        .onNodeWithTag(C.Tag.whoseCareNewDot("p-anne"), useUnmergedTree = true)
        .assertIsDisplayed()
    compose
        .onNodeWithTag(C.Tag.whoseCareNews("p-anne"), useUnmergedTree = true)
        .assertTextContains("New · ", substring = true)
  }

  @Test
  fun whoseCare_alexsDayShown_isSeen_andWhatTheyLogAfterItCloses_isNew() {
    val alex = FollowedPatient(PLANNING, SYMPTOMS)
    // Last opened before Alex's entry: only showing their day makes it seen
    lastOpened.markOpened("caregiver", "patient", morningInstant.minusSeconds(2 * 3600))
    logged("patient", "alex-1", minutesAgo = 30)
    showAlexsOverview(alex)
    compose.waitForIdle()

    // Seen while shown: remembered at the entry's time on the server, and nothing new on the button
    assertEquals(
        morningInstant.minusSeconds(30 * 60),
        runBlocking { lastOpened.observe("caregiver").first() }["patient"],
    )
    compose
        .onNodeWithTag(C.Tag.overview_whose_care_dot, useUnmergedTree = true)
        .assertDoesNotExist()

    compose.runOnUiThread { compose.activity.setContent {} }
    compose.waitForIdle()
    logged("patient", "alex-2", minutesAgo = -1)
    compose.waitForIdle()

    assertEquals(true, whoseCareViewModel.uiState.value.news["patient"]?.isNew)
  }

  // ----- Help Alex -----

  /** Alex, who shares everything and lets the caregiver add to [canAdd]. */
  private fun alexWhoLets(vararg canAdd: CarePermission) =
      FollowedPatient(PLANNING, PRESCRIPTIONS, SYMPTOMS, canAdd = canAdd.toSet())

  private fun openHelp() {
    compose.onNodeWithTag(C.Tag.caregiver_overview_help).performScrollTo().performClick()
    compose.waitUntil(5_000) {
      compose.onAllNodesWithTag(C.Tag.caregiver_help_sheet).fetchSemanticsNodes().isNotEmpty()
    }
  }

  private fun helpRow(action: HelpAction) =
      compose.onNodeWithTag(C.Tag.caregiverHelpAction(action.name))

  @Test
  fun help_listsOnlyWhatAlexAllows_withTheNote() {
    showAlexsOverview(alexWhoLets(PRESCRIPTIONS, PLANNING))
    openHelp()

    // Over the Overview, not instead of it
    compose.onNodeWithTag(C.Tag.caregiver_overview_screen).assertExists()
    helpRow(HelpAction.LOG_SYMPTOM).assertDoesNotExist()
    helpRow(HelpAction.ADD_PRESCRIPTION).assertIsDisplayed()
    compose.assertTextInside("Scan it or type it in · Alex confirms", C.Tag.caregiver_help_sheet)
    helpRow(HelpAction.ADD_APPOINTMENT).assertIsDisplayed()
    compose.assertTextInside("Actions show only if Alex allows them.", C.Tag.caregiver_help_sheet)
  }

  @Test
  fun eachHelpAction_slidesTheSheetDown_thenOpensItsForm() {
    val routes =
        mapOf(
            HelpAction.LOG_SYMPTOM to "symptoms_add",
            // Today, at the Overview's time
            HelpAction.ADD_APPOINTMENT to "appointment_add?date=2026-10-03",
        )
    showAlexsOverview(alexWhoLets(PLANNING, PRESCRIPTIONS, SYMPTOMS))
    for ((action, route) in routes) {
      navigated.clear()
      openHelp()
      compose.mainClock.autoAdvance = false

      helpRow(action).performClick()
      compose.mainClock.advanceTimeBy(SLIDING_MILLIS)
      // Still sliding: nothing opened yet, and a second tap doesn't open it twice
      assertEquals(action.name, emptyList<String>(), navigated)
      helpRow(action).performClick()
      compose.mainClock.autoAdvance = true
      compose.waitForIdle()

      // Closed, so Back from the form shows the Overview without it
      compose.onNodeWithTag(C.Tag.caregiver_help_sheet).assertDoesNotExist()
      assertEquals(action.name, listOf(route), navigated)
    }
  }

  @Test
  fun thePrescriptionRow_opensScanOrType_inPlace_andEachSlidesTheSheetDownToItsScreen() {
    val ways =
        mapOf(
            C.Tag.prescriptions_scan_button to "prescriptions_scan",
            C.Tag.prescriptions_enter_manually_button to "prescriptions_add",
        )
    showAlexsOverview(alexWhoLets(PRESCRIPTIONS))
    for ((button, route) in ways) {
      navigated.clear()
      openHelp()
      compose.onNodeWithTag(button).assertDoesNotExist()

      // The row opens the choice under it, the sheet stays, and a second tap folds it again
      helpRow(HelpAction.ADD_PRESCRIPTION).performClick()
      compose.onNodeWithTag(C.Tag.caregiver_help_sheet).assertIsDisplayed()
      compose.onNodeWithTag(button).assertIsDisplayed()
      assertEquals(emptyList<String>(), navigated)
      helpRow(HelpAction.ADD_PRESCRIPTION).performClick()
      compose.onNodeWithTag(button).assertDoesNotExist()

      helpRow(HelpAction.ADD_PRESCRIPTION).performClick()
      compose.onNodeWithTag(button).performScrollTo().performClick()
      compose.waitForIdle()
      compose.onNodeWithTag(C.Tag.caregiver_help_sheet).assertDoesNotExist()
      assertEquals(button, listOf(route), navigated)
    }
  }

  @Test
  fun thePrescriptionChoice_staysOpenAcrossRotation() {
    val restoration = StateRestorationTester(compose)
    restoration.setContent {
      OncompanionTheme {
        HelpSheetContent(
            listOf(HelpAction.ADD_PRESCRIPTION),
            "Alex",
            onHelp = {},
            onScanPrescription = {},
        )
      }
    }
    helpRow(HelpAction.ADD_PRESCRIPTION).performClick()
    restoration.emulateSavedInstanceStateRestore()
    compose.onNodeWithTag(C.Tag.prescriptions_scan_button).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.prescriptions_enter_manually_button).assertIsDisplayed()
  }

  @Test
  fun alexTakesPrescriptionsBack_whileTheChoiceIsOpen_itGoesWithTheRow_andComesBackClosed() {
    val alex = alexWhoLets(PRESCRIPTIONS, PLANNING)
    showAlexsOverview(alex)
    openHelp()
    helpRow(HelpAction.ADD_PRESCRIPTION).performClick()
    compose.onNodeWithTag(C.Tag.prescriptions_scan_button).assertIsDisplayed()

    alex.shares(PLANNING, PRESCRIPTIONS, SYMPTOMS, canAdd = setOf(PLANNING))
    compose.waitForIdle()
    helpRow(HelpAction.ADD_PRESCRIPTION).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.prescriptions_scan_button).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.prescriptions_enter_manually_button).assertDoesNotExist()

    // Given back while the sheet is still open: the row is back, its choice closed
    alex.shares(PLANNING, PRESCRIPTIONS, SYMPTOMS, canAdd = setOf(PLANNING, PRESCRIPTIONS))
    compose.waitForIdle()
    helpRow(HelpAction.ADD_PRESCRIPTION).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.prescriptions_scan_button).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.prescriptions_enter_manually_button).assertDoesNotExist()
    assertEquals(emptyList<String>(), navigated)
  }

  @Test
  fun help_alexTakesARowBackWhileOpen_itGoes_andTheNoteStays() {
    val alex = alexWhoLets(PLANNING, SYMPTOMS)
    showAlexsOverview(alex)
    openHelp()

    alex.shares(PLANNING, PRESCRIPTIONS, SYMPTOMS, canAdd = setOf(SYMPTOMS))
    compose.waitForIdle()
    helpRow(HelpAction.ADD_APPOINTMENT).assertDoesNotExist()
    helpRow(HelpAction.LOG_SYMPTOM).assertIsDisplayed()

    // Nothing left to add: a note can still be sent
    alex.shares(PLANNING, PRESCRIPTIONS, SYMPTOMS)
    compose.waitForIdle()
    helpRow(HelpAction.LOG_SYMPTOM).assertDoesNotExist()
    helpRow(HelpAction.SEND_NOTE).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.caregiver_overview_help).assertExists()
    assertEquals(emptyList<String>(), navigated)
  }

  // ----- A gentle note -----

  /** "Note sent to Alex at…" shows, starting with [text]: the time is in the phone's format. */
  private fun noteSentSays(text: String) =
      compose
          .onNode(
              hasText(text, substring = true) and
                  hasAnyAncestor(hasTestTag(C.Tag.gentle_note_sent)),
              useUnmergedTree = true,
          )
          .assertIsDisplayed()

  private fun noteSheet() = compose.onNodeWithTag(C.Tag.gentle_note_sheet)

  private fun waitForTheNoteSheet() =
      compose.waitUntil(5_000) {
        compose.onAllNodesWithTag(C.Tag.gentle_note_sheet).fetchSemanticsNodes().isNotEmpty()
      }

  @Test
  fun theHeart_opensANote_sendingItClosesTheSheet_andSaysWhen_thenSendAnotherOpensANewOne() {
    showAlexsOverview(alexWhoLets())
    compose
        .onNodeWithTag(C.Tag.caregiver_overview_note)
        .performScrollTo()
        .assertContentDescriptionEquals("Send a gentle note to Alex")
        .performClick()
    waitForTheNoteSheet()
    compose.onNodeWithTag(C.Tag.caregiver_overview_screen).assertExists()

    compose.onNodeWithTag(C.Tag.gentle_note_send).performScrollTo().performClick()
    compose.waitForIdle()

    noteSheet().assertDoesNotExist()
    assertEquals("Thinking of you today", sentNotes.notes["patient"]?.values?.single()?.text)
    noteSentSays("Note sent to Alex at 9:12")
    assertEquals(emptyList<String>(), navigated)

    compose.onNodeWithTag(C.Tag.gentle_note_send_another).performClick()
    waitForTheNoteSheet()
    compose
        .onNodeWithTag(C.Tag.gentleNotePhrase(NotePhrase.THINKING_OF_YOU.name))
        .assertIsSelected()
  }

  @Test
  fun thePill_isDrawn36dpTall_withBothHalves48dpToTouch() {
    showAlexsOverview(alexWhoLets(SYMPTOMS))
    listOf(C.Tag.caregiver_overview_note, C.Tag.caregiver_overview_help).forEach { half ->
      compose
          .onNodeWithTag(half)
          .performScrollTo()
          .assertHeightIsEqualTo(36.dp)
          .assertTouchHeightIsEqualTo(48.dp)
    }
    compose.onNodeWithTag(C.Tag.caregiver_overview_note).assertTouchWidthIsEqualTo(48.dp)
  }

  @Test
  fun aSentNote_slidesTheSheetDown_beforeItGoes() {
    showAlexsOverview(alexWhoLets())
    compose.onNodeWithTag(C.Tag.caregiver_overview_note).performScrollTo().performClick()
    waitForTheNoteSheet()
    compose.mainClock.autoAdvance = false
    compose.onNodeWithTag(C.Tag.gentle_note_send).performScrollTo().performClick()
    compose.mainClock.advanceTimeBy(SLIDING_MILLIS)

    // Sent, and still on screen while it slides down
    noteSentSays("Note sent to Alex")
    noteSheet().assertExists()
    compose.mainClock.autoAdvance = true
    compose.waitForIdle()
    noteSheet().assertDoesNotExist()
  }

  @Test
  fun sendANote_inHelpAlex_slidesTheSheetDown_thenOpensTheNote() {
    showAlexsOverview(alexWhoLets(SYMPTOMS))
    openHelp()
    helpRow(HelpAction.SEND_NOTE).assertTextContains("Send a gentle note").performClick()
    waitForTheNoteSheet()

    compose.onNodeWithTag(C.Tag.caregiver_help_sheet).assertDoesNotExist()
    assertEquals(emptyList<String>(), navigated)
  }

  @Test
  fun aNoteBeingWritten_andNoteSent_stayWhenThePhoneIsRotated() {
    val show = showAlexsOverview(alexWhoLets())
    compose.onNodeWithTag(C.Tag.caregiver_overview_note).performScrollTo().performClick()
    waitForTheNoteSheet()
    compose.onNodeWithTag(C.Tag.gentle_note_own).performTextInput("Soup on Thursday?")

    compose.activityRule.scenario.recreate()
    compose.runOnUiThread(show)
    waitForTheNoteSheet()
    compose.onNodeWithTag(C.Tag.gentle_note_own).assertTextContains("Soup on Thursday?")

    compose.onNodeWithTag(C.Tag.gentle_note_send).performScrollTo().performClick()
    compose.waitForIdle()
    compose.activityRule.scenario.recreate()
    compose.runOnUiThread(show)
    noteSentSays("Note sent to Alex")
  }

  @Test
  fun noteSent_isGone_onceTheCaregiverLeavesTheOverview() {
    val show = showAlexsOverview(alexWhoLets())
    compose.onNodeWithTag(C.Tag.caregiver_overview_note).performScrollTo().performClick()
    waitForTheNoteSheet()
    compose.onNodeWithTag(C.Tag.gentle_note_send).performScrollTo().performClick()
    compose.waitForIdle()
    compose.onNodeWithTag(C.Tag.gentle_note_sent).assertExists()

    // Another tab, then back
    compose.runOnUiThread { compose.activity.setContent {} }
    compose.waitForIdle()
    compose.runOnUiThread(show)
    compose.waitForIdle()
    compose.onNodeWithTag(C.Tag.caregiver_overview_screen).assertExists()
    compose.onNodeWithTag(C.Tag.gentle_note_sent).assertDoesNotExist()
  }

  @Test
  fun help_staysOpen_whenThePhoneIsRotated_evenWhileItSlidesDown() {
    val show = showAlexsOverview(alexWhoLets(SYMPTOMS))
    openHelp()
    compose.mainClock.autoAdvance = false
    helpRow(HelpAction.LOG_SYMPTOM).performClick()
    compose.mainClock.advanceTimeBy(SLIDING_MILLIS)

    compose.activityRule.scenario.recreate()
    compose.runOnUiThread(show)
    compose.mainClock.autoAdvance = true

    compose.waitUntil(5_000) {
      compose.onAllNodesWithTag(C.Tag.caregiver_help_sheet).fetchSemanticsNodes().isNotEmpty()
    }
    helpRow(HelpAction.LOG_SYMPTOM).assertExists()
    assertEquals(emptyList<String>(), navigated)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun help_smallPhoneHeldSideways_everyRowAndTheNoteCanBeReached() {
    assertHelpOpensWhole()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "w360dp-h640dp", fontScale = 2f)
  fun help_largestFont_everyRowAndTheNoteCanBeReached() {
    assertHelpOpensWhole()
  }

  /**
   * Every row of "Help Alex", the prescription's Scan and Enter manually once opened, and the note
   * under them, can be scrolled to and show whole.
   */
  private fun assertHelpOpensWhole() {
    showAlexsOverview(alexWhoLets(PLANNING, PRESCRIPTIONS, SYMPTOMS))
    openHelp()
    compose.waitForIdle()

    HelpAction.entries.forEach {
      val row = helpRow(it).performScrollTo().fetchSemanticsNode()
      assertEquals(it.name, row.size.height.toFloat(), row.boundsInWindow.height)
    }
    helpRow(HelpAction.ADD_PRESCRIPTION).performScrollTo().performClick()
    listOf(C.Tag.prescriptions_scan_button, C.Tag.prescriptions_enter_manually_button).forEach {
      val button = compose.onNodeWithTag(it).performScrollTo().fetchSemanticsNode()
      assertEquals(it, button.size.height.toFloat(), button.boundsInWindow.height)
      assertEquals(it, button.size.width.toFloat(), button.boundsInWindow.width)
    }
    val note =
        compose
            .onNode(hasText("Actions show only if Alex allows them."), useUnmergedTree = true)
            .performScrollTo()
            .fetchSemanticsNode()
    assertEquals(note.size.height.toFloat(), note.boundsInWindow.height)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun theDay_risesOverTheLake_withRoundedCorners_inBothThemes() {
    var dark by mutableStateOf(false)
    compose.setContent {
      OncompanionTheme(darkTheme = dark) {
        CaregiverOverviewContent(shared, "Alex", CaregiverOverviewActions())
      }
    }
    val header = compose.onNodeWithTag(C.Tag.overview_header).getUnclippedBoundsInRoot()
    val day = compose.onNodeWithTag(C.Tag.caregiver_overview_day)
    assertEquals(12f, (header.bottom - day.getUnclippedBoundsInRoot().top).value, 1f)
    for ((isDark, page) in listOf(false to StonePageLight, true to StonePageDark)) {
      dark = isDark
      compose.waitForIdle()
      val width = with(compose.density) { day.fetchSemanticsNode().size.width.toDp() }
      // The page across the top, but the lake in its 28 dp corners (an 8 dp one would cover 6, 6)
      assertSameColor("top of the day, dark=$isDark", page, day.colorAt(width / 2, 2.dp))
      val corner = day.colorAt(6.dp, 6.dp)
      assertTrue("lake in the corner, dark=$isDark: $corner", corner != page)
    }
  }
}

/** Part of the sheet's slide down: long enough to start it, too short to end it. */
private const val SLIDING_MILLIS = 50L
