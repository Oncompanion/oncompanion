// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.prescription

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isHeading
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.medication.FakeMedicationRepository
import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.medication.PrescriptionConfirmation
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.FakeNotificationRepository
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.SMALL_LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.assertSameColor
import com.github.se.oncompanion.ui.assertTextInside
import com.github.se.oncompanion.ui.assertTextStyle
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.auth.signedIn
import com.github.se.oncompanion.ui.colorAt
import com.github.se.oncompanion.ui.common.LakeButtonDefaults
import com.github.se.oncompanion.ui.navigation.BottomBarUiState
import com.github.se.oncompanion.ui.navigation.BottomNavigationBar
import com.github.se.oncompanion.ui.navigation.Tab
import com.github.se.oncompanion.ui.navigation.TopLevelNavigation
import com.github.se.oncompanion.ui.showNavigationBar
import com.github.se.oncompanion.ui.theme.LakeColors
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import com.github.se.oncompanion.ui.theme.lakeColors
import com.github.se.oncompanion.ui.yOf
import java.time.Clock
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of [PrescriptionsScreen]. */
@RunWith(AndroidJUnit4::class)
class PrescriptionsScreenTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()

  /** Wednesday 30 September 2026. */
  private val today = LocalDate.of(2026, 9, 30)

  /** A prescription [id] of [prescribedOn] with one medication per name. */
  private fun prescription(
      id: String,
      prescribedOn: String,
      vararg names: String,
      prescribedBy: String? = "Dr. Martin",
  ) =
      LocalDate.parse(prescribedOn).let { date ->
        Prescription(
            id = id,
            prescribedBy = prescribedBy,
            prescribedOn = date,
            medications =
                names.mapIndexed { index, name ->
                  Medication(
                      id = "$id-$index",
                      prescriptionId = id,
                      name = name,
                      dosage = "1 tablet",
                      startDate = date,
                  )
                },
        )
      }

  /** [prescription], each of its medications taken for its number of [days]. */
  private fun Prescription.lasting(vararg days: Int?) =
      copy(medications = medications.zip(days) { it, d -> it.copy(durationDays = d) })

  /** Ondansetron until 3 October; Dexamethasone only on 29 September, so completed. */
  private val chemo =
      prescription("chemo", "2026-09-29", "Ondansetron", "Dexamethasone").lasting(5, 1)
  /** Taken with no end. */
  private val fever = prescription("fever", "2026-09-01", "Paracetamol 1 g", prescribedBy = null)
  /** Taken from 20 to 24 August. */
  private val nausea =
      prescription("nausea", "2026-08-20", "Metoclopramide 10 mg", prescribedBy = "Dr. Dubois")
          .lasting(5)

  /** The patient's own list: they can add to it. */
  private val loading = PrescriptionsUiState(today = today, canAdd = true)
  private val loaded = loading.copy(load = PrescriptionsLoad.SHOWN)

  /** Two active prescriptions, then a completed one. */
  private val filled = loaded.copy(prescriptions = listOf(chemo, fever, nausea))

  private fun setContent(
      state: PrescriptionsUiState,
      onBack: (() -> Unit)? = {},
      onAdd: () -> Unit = {},
      onScan: () -> Unit = {},
      onRetry: () -> Unit = {},
      onOpen: (String) -> Unit = {},
      bottomBar: (@Composable () -> Unit)? = null,
  ) {
    composeTestRule.setContent {
      PrescriptionsContent(
          uiState = state,
          onBack = onBack,
          onAdd = onAdd,
          onScan = onScan,
          onRetry = onRetry,
          onOpen = onOpen,
          bottomBar = bottomBar,
      )
    }
  }

  /**
   * The patient's list, as their Prescriptions tab: no back arrow, the navigation beside or below.
   */
  private fun setPatientTab(state: PrescriptionsUiState) = composeTestRule.setContent {
    TopLevelNavigation(
        Tab.PRESCRIPTIONS,
        {},
        BottomBarUiState(prescriptionsToReview = 1),
    ) { navigationBar ->
      PrescriptionsContent(
          uiState = state,
          onBack = null,
          onAdd = {},
          onScan = {},
          onRetry = {},
          onOpen = {},
          bottomBar = navigationBar,
      )
    }
  }

  private fun boundsOf(tag: String) =
      composeTestRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

  private fun yOfText(text: String) =
      composeTestRule
          .onNodeWithText(text, useUnmergedTree = true)
          .fetchSemanticsNode()
          .positionInRoot
          .y

  // ----- States -----

  @Test
  fun everyState_showsTheScreenItsTitleAndBothButtons() {
    var adds = 0
    var scans = 0
    val states = listOf(loading, loaded.copy(load = PrescriptionsLoad.FAILED), loaded, filled)
    var state by mutableStateOf(states.first())
    composeTestRule.setContent {
      PrescriptionsContent(
          uiState = state,
          onBack = {},
          onAdd = { adds++ },
          onScan = { scans++ },
          onRetry = {},
          onOpen = {},
      )
    }

    states.forEachIndexed { index, next ->
      composeTestRule.runOnIdle { state = next }

      composeTestRule.onNodeWithTag(C.Tag.prescriptions_screen).assertIsDisplayed()
      composeTestRule
          .onNodeWithText(context.getString(R.string.prescriptions_list_title))
          .assertIsDisplayed()
      // Saving works whatever the list could load
      composeTestRule
          .onNodeWithTag(C.Tag.prescriptions_enter_manually_button)
          .assertIsDisplayed()
          .assertTextEquals(context.getString(R.string.prescriptions_enter_manually))
          .performClick()
      composeTestRule.runOnIdle { assertEquals(index + 1 to index, adds to scans) }
      composeTestRule
          .onNodeWithTag(C.Tag.prescriptions_scan_button)
          .assertIsDisplayed()
          .assertTextEquals(context.getString(R.string.prescriptions_scan))
          .performClick()
      composeTestRule.runOnIdle { assertEquals(index + 1 to index + 1, adds to scans) }
    }
  }

  @Test
  fun buttons_areSideBySide_scanFirst_onTheDock() {
    setContent(filled)

    val scan = boundsOf(C.Tag.prescriptions_scan_button)
    val enter = boundsOf(C.Tag.prescriptions_enter_manually_button)
    val dock = boundsOf(C.Tag.prescriptions_add_dock)
    val screen = boundsOf(C.Tag.prescriptions_screen)

    assertEquals(scan.top, enter.top)
    assertEquals(scan.height, enter.height)
    assertTrue("Scan is on the left of Enter manually", scan.right < enter.left)
    // Same margin on both sides; Scan, the main action, takes the room Enter manually leaves
    assertEquals(scan.left - screen.left, screen.right - enter.right, 1f)
    assertTrue(scan.width >= enter.width)
    // Both on the dock, across the screen's width at its bottom
    assertTrue(dock.top < scan.top && enter.bottom < dock.bottom)
    assertEquals(screen.width, dock.width, 1f)
    assertEquals(screen.bottom, dock.bottom, 1f)
  }

  @Test
  @Config(fontScale = 2f)
  // Measures text as a device does, so the labels take their real width
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun buttons_atTheLargestFont_stackScanFirst_eachTheDocksWidth() {
    setContent(filled)

    val scan = boundsOf(C.Tag.prescriptions_scan_button)
    val enter = boundsOf(C.Tag.prescriptions_enter_manually_button)
    assertTrue("Scan above Enter manually", scan.bottom <= enter.top)
    assertEquals(scan.left, enter.left)
    assertEquals(scan.width, enter.width, 1f)
    // Same margin on both sides
    val screen = boundsOf(C.Tag.prescriptions_screen)
    assertEquals(scan.left - screen.left, screen.right - scan.right, 1f)
  }

  @Test
  fun buttons_showTheirLabels() {
    setContent(loaded)

    composeTestRule.assertTextInside("Enter manually", C.Tag.prescriptions_enter_manually_button)
    composeTestRule.assertTextInside("Scan", C.Tag.prescriptions_scan_button)
  }

  @Test
  fun lastPrescription_isNotHiddenBehindTheButtons() {
    val many =
        (1..30).map { prescription("p$it", today.minusDays(it.toLong()).toString(), "Med $it") }
    setContent(loaded.copy(prescriptions = many))

    composeTestRule
        .onNodeWithTag(C.Tag.prescriptions_list)
        .performScrollToNode(hasTestTag(C.Tag.prescriptionsItem("p30")))
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_list).performTouchInput { swipeUp() }

    val last = boundsOf(C.Tag.prescriptionsItem("p30"))
    assertTrue(
        "The last prescription ends above the buttons",
        last.bottom <= boundsOf(C.Tag.prescriptions_scan_button).top,
    )
  }

  @Test
  fun emptyAndErrorBlocks_stayAboveTheButtons() {
    var state by mutableStateOf(loaded)
    composeTestRule.setContent {
      PrescriptionsContent(
          uiState = state,
          onBack = {},
          onAdd = {},
          onScan = {},
          onRetry = {},
          onOpen = {},
      )
    }

    listOf(loaded, loaded.copy(load = PrescriptionsLoad.FAILED)).forEach { next ->
      composeTestRule.runOnIdle { state = next }
      val block =
          if (next.load == PrescriptionsLoad.FAILED) C.Tag.prescriptions_error
          else C.Tag.prescriptions_empty
      // The lowest text or button of the block
      val lowest =
          composeTestRule
              .onAllNodes(hasAnyAncestor(hasTestTag(block)), useUnmergedTree = true)
              .fetchSemanticsNodes()
              .maxOf { it.boundsInRoot.bottom }
      assertTrue(lowest <= boundsOf(C.Tag.prescriptions_scan_button).top)
    }
  }

  @Test
  fun title_isMyPrescriptions() {
    setContent(loaded)

    composeTestRule.onNodeWithText("My prescriptions").assertIsDisplayed()
  }

  @Test
  fun loading_showsOnlyTheProgress() {
    setContent(loading)

    composeTestRule.onNodeWithTag(C.Tag.prescriptions_loading).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_list).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_empty).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_error).assertDoesNotExist()
  }

  @Test
  fun empty_showsTheEmptyState() {
    setContent(loaded)

    composeTestRule.onNodeWithTag(C.Tag.prescriptions_empty).assertIsDisplayed()
    composeTestRule.assertTextInside("No prescriptions yet", C.Tag.prescriptions_empty)
    composeTestRule.assertTextInside(
        context.getString(R.string.prescriptions_empty_hint),
        C.Tag.prescriptions_empty,
    )
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_retry_button).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_list).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_error).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_loading).assertDoesNotExist()
  }

  @Test
  fun empty_saysBothWaysToAddAPrescription() {
    setContent(loaded)

    composeTestRule.assertTextInside(
        "Scan a prescription or enter it manually to keep it here.",
        C.Tag.prescriptions_empty,
    )
  }

  @Test
  fun error_showsRetry_whichCallsBack() {
    var retries = 0
    setContent(loaded.copy(load = PrescriptionsLoad.FAILED), onRetry = { retries++ })

    composeTestRule.onNodeWithTag(C.Tag.prescriptions_error).assertIsDisplayed()
    composeTestRule.assertTextInside(
        context.getString(R.string.prescriptions_error_title),
        C.Tag.prescriptions_error,
    )
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_list).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_empty).assertDoesNotExist()

    composeTestRule.onNodeWithTag(C.Tag.prescriptions_retry_button).performClick()
    assertEquals(1, retries)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun error_retryCanBeReachedAndTappedInLandscape() {
    var retries = 0
    composeTestRule.setContent {
      OncompanionTheme {
        PrescriptionsContent(
            loaded.copy(load = PrescriptionsLoad.FAILED),
            {},
            {},
            {},
            { retries++ },
            {},
        )
      }
    }

    // Native text can overflow the short viewport; the message intentionally scrolls.
    val retry = composeTestRule.onNodeWithTag(C.Tag.prescriptions_retry_button)
    retry.performScrollTo().assertHeightIsAtLeast(LakeButtonDefaults.MinHeight)
    retry.assertIsFullyVisible()
    retry.performClick()
    assertEquals(1, retries)
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE, fontScale = 2f)
  fun error_retryCanBeReached_onASmallPhoneSidewaysWithTheLargestFont() {
    // Taller than the screen there: the message scrolls so Retry can still be tapped
    setContent(loaded.copy(load = PrescriptionsLoad.FAILED))
    composeTestRule
        .onNodeWithTag(C.Tag.prescriptions_retry_button)
        .performScrollTo()
        .assertIsFullyVisible()
  }

  @Test
  fun error_spansTheWholeWidth_soItWrapsLikeOnTheOtherPrescriptionScreens() {
    // The message state brings its own side padding: nothing is added around it
    setContent(loaded.copy(load = PrescriptionsLoad.FAILED))
    val screen = composeTestRule.onRoot().fetchSemanticsNode().boundsInRoot
    val message =
        composeTestRule.onNodeWithTag(C.Tag.prescriptions_error).fetchSemanticsNode().boundsInRoot
    assertEquals(screen.left, message.left)
    assertEquals(screen.right, message.right)
  }

  @Test
  fun error_neverBlamesTheConnection() {
    // Offline, Firestore serves its cache: an error is not a connection problem
    setContent(loaded.copy(load = PrescriptionsLoad.FAILED))

    composeTestRule
        .onNode(
            hasText("connection", substring = true, ignoreCase = true) or
                hasText("internet", substring = true, ignoreCase = true) or
                hasText("offline", substring = true, ignoreCase = true),
            useUnmergedTree = true,
        )
        .assertDoesNotExist()
  }

  @Test
  fun noAccess_saysWhy_evenAfterTheCaregiverLeft() {
    var state by mutableStateOf(loaded.copy(load = PrescriptionsLoad.NO_ACCESS, canAdd = false))
    var caregiverOf: String? by mutableStateOf(null)
    composeTestRule.setContent {
      PrescriptionsContent(
          uiState = state,
          onBack = {},
          onAdd = {},
          onScan = {},
          onRetry = {},
          onOpen = {},
          caregiverOf = caregiverOf,
      )
    }
    // Signed out, patient or caregiver: "You're signed out", even while the patient's name is
    // still known. Signed in but no longer in the circle (a caregiver): "no longer in the care
    // circle", named or not, since leave() clears the name before Whose care?
    val anne = "Anne"
    val cases =
        listOf(
            Triple(
                loaded.copy(load = PrescriptionsLoad.NOT_SIGNED_IN, canAdd = false),
                null as String?,
                signedOut,
            ),
            Triple(
                loaded.copy(load = PrescriptionsLoad.NOT_SIGNED_IN, canAdd = false),
                anne,
                signedOut,
            ),
            Triple(
                loaded.copy(load = PrescriptionsLoad.NO_ACCESS, canAdd = false),
                anne,
                removedFrom(anne),
            ),
            Triple(
                loaded.copy(load = PrescriptionsLoad.NO_ACCESS, canAdd = false),
                null,
                removedUnnamed,
            ),
            Triple(
                loaded.copy(load = PrescriptionsLoad.NOT_SHARED, canAdd = false),
                null,
                removedUnnamed,
            ),
        )
    for ((shown, patient, texts) in cases) {
      composeTestRule.runOnIdle {
        state = shown
        caregiverOf = patient
      }
      composeTestRule.assertTextInside(texts.first, C.Tag.prescriptions_no_access)
      composeTestRule.assertTextInside(texts.second, C.Tag.prescriptions_no_access)
      // Never a title with no name, never a Retry that can't work
      composeTestRule.onNodeWithTag(C.Tag.not_shared).assertDoesNotExist()
      composeTestRule.onNodeWithTag(C.Tag.prescriptions_retry_button).assertDoesNotExist()
      composeTestRule
          .onNode(hasText(" doesn't", substring = true), useUnmergedTree = true)
          .assertDoesNotExist()
    }
  }

  private val signedOut
    get() =
        context.getString(R.string.prescriptions_signed_out_title) to
            context.getString(R.string.prescriptions_signed_out_hint)

  private val removedUnnamed
    get() =
        context.getString(R.string.prescriptions_no_access_title_unnamed) to
            context.getString(R.string.prescriptions_no_access_hint_unnamed)

  private fun removedFrom(patient: String) =
      context.getString(R.string.prescriptions_no_access_title_for, patient) to
          context.getString(R.string.prescriptions_no_access_hint_for, patient)

  @Test
  fun filled_showsEachPrescription_withItsDatePrescriberAndMedications() {
    setContent(filled)

    val chemoTag = C.Tag.prescriptionsItem("chemo")
    composeTestRule.onNodeWithTag(chemoTag).assertIsDisplayed()
    composeTestRule.assertTextInside("Sep 29, 2026", chemoTag)
    composeTestRule.assertTextInside("Dr. Martin", chemoTag)
    // Every medication on its own row, in the order it was saved
    composeTestRule.assertTextInside("Ondansetron", chemoTag)
    composeTestRule.assertTextInside("Dexamethasone", chemoTag)
    assertTrue(yOfText("Ondansetron") < yOfText("Dexamethasone"))

    val nauseaTag = C.Tag.prescriptionsItem("nausea")
    composeTestRule.assertTextInside("Metoclopramide 10 mg", nauseaTag)
    composeTestRule.assertTextInside("Dr. Dubois", nauseaTag)
    composeTestRule.assertTextInside("Aug 20, 2026", nauseaTag)

    composeTestRule.onAllNodesWithTag(chemoTag).assertCountEquals(1)
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_empty).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_error).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_loading).assertDoesNotExist()
  }

  @Test
  fun eachMedication_saysWhereItIsToday() {
    val later = prescription("later", "2026-10-05", "Filgrastim").lasting(3)
    setContent(filled.copy(prescriptions = filled.prescriptions + later))

    // Today is 30 September
    val statuses =
        mapOf(
            "chemo-0" to "Active · until Oct 3",
            "chemo-1" to "Completed · Sep 29",
            "fever-0" to "Ongoing",
            "nausea-0" to "Completed · Aug 24",
            "later-0" to "Starts Oct 5",
        )
    for ((medication, status) in statuses) {
      composeTestRule
          .onNodeWithTag(C.Tag.prescriptionsMedicationStatus(medication), useUnmergedTree = true)
          .assertTextEquals(status)
    }
    // Every chip ends at its card's end, whatever the length of the name before it
    val ends =
        statuses.keys.map {
          composeTestRule
              .onNodeWithTag(C.Tag.prescriptionsMedicationStatus(it), useUnmergedTree = true)
              .performScrollTo()
              .getBoundsInRoot()
              .right
        }
    assertEquals("Ends: $ends", 1, ends.distinct().size)
  }

  @Test
  fun withoutPrescriber_onlyTheDateIsShown() {
    setContent(filled)

    val feverTag = C.Tag.prescriptionsItem("fever")
    composeTestRule.assertTextInside("Paracetamol 1 g", feverTag)
    composeTestRule.assertTextInside("Sep 1, 2026", feverTag)
    composeTestRule
        .onNode(
            hasText("Dr.", substring = true) and hasAnyAncestor(hasTestTag(feverTag)),
            useUnmergedTree = true,
        )
        .assertDoesNotExist()
  }

  @Test
  fun blankPrescriber_isTreatedAsMissing() {
    setContent(loaded.copy(prescriptions = listOf(fever.copy(prescribedBy = "  "))))

    composeTestRule.assertTextInside("Sep 1, 2026", C.Tag.prescriptionsItem("fever"))
    composeTestRule
        .onNode(
            hasText("  ") and hasAnyAncestor(hasTestTag(C.Tag.prescriptionsItem("fever"))),
            useUnmergedTree = true,
        )
        .assertDoesNotExist()
  }

  @Test
  fun filled_groupsActiveThenCompleted_withHowManyEach_inTheGivenOrder() {
    setContent(filled)

    composeTestRule
        .onNodeWithTag(C.Tag.prescriptions_active_header)
        .assert(isHeading())
        .assertTextContains("Active")
        .assertTextContains("2 prescriptions")
    composeTestRule
        .onNodeWithTag(C.Tag.prescriptions_completed_header)
        .assert(isHeading())
        .assertTextContains("Completed")
        .assertTextContains("1 prescription")

    val positions =
        listOf(
                C.Tag.prescriptions_active_header,
                C.Tag.prescriptionsItem("chemo"),
                C.Tag.prescriptionsItem("fever"),
                C.Tag.prescriptions_completed_header,
                C.Tag.prescriptionsItem("nausea"),
            )
            .map { composeTestRule.yOf(it) }
    assertEquals(positions.sorted(), positions)
    assertEquals(positions.size, positions.distinct().size)
  }

  @Test
  fun onlyActive_showsNoCompletedHeader() {
    setContent(loaded.copy(prescriptions = listOf(chemo, fever)))

    composeTestRule.onNodeWithTag(C.Tag.prescriptions_active_header).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_completed_header).assertDoesNotExist()
  }

  @Test
  fun onlyCompleted_showsNoActiveHeader() {
    setContent(loaded.copy(prescriptions = listOf(nausea)))

    composeTestRule.onNodeWithTag(C.Tag.prescriptions_completed_header).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_active_header).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem("nausea")).assertIsDisplayed()
  }

  @Test
  @Config(fontScale = 2f)
  fun longMedicationName_wrapsAtTheLargestFont_insteadOfBeingCut() {
    val long = prescription("long", "2026-09-29", "Medication with a very long name to read")
    setContent(loaded.copy(prescriptions = listOf(long.lasting(5))))

    val layout = mutableListOf<TextLayoutResult>()
    composeTestRule
        .onNode(
            hasText("Medication with a very long name to read") and
                hasAnyAncestor(hasTestTag(C.Tag.prescriptionsItem("long"))),
            useUnmergedTree = true,
        )
        .fetchSemanticsNode()
        .config
        .getOrNull(SemanticsActions.GetTextLayoutResult)
        ?.action
        ?.invoke(layout)
    // Robolectric doesn't measure text like a device: check nothing limits its lines or cuts it
    assertEquals(Int.MAX_VALUE, layout.single().layoutInput.maxLines)
    assertEquals(TextOverflow.Clip, layout.single().layoutInput.overflow)
    composeTestRule
        .onNodeWithTag(C.Tag.prescriptionsMedicationStatus("long-0"), useUnmergedTree = true)
        .assertIsDisplayed()
  }

  @Test
  fun tappingAnItem_opensThatPrescription() {
    val opened = mutableListOf<String>()
    setContent(filled, onOpen = { opened += it })

    composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem("fever")).performClick()
    composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem("chemo")).performClick()

    assertEquals(listOf("fever", "chemo"), opened)
  }

  @Test
  fun longList_canBeScrolledToItsLastPrescription() {
    val many =
        (1..30).map { prescription("p$it", today.minusDays(it.toLong()).toString(), "Med $it") }
    setContent(loaded.copy(prescriptions = many))

    composeTestRule
        .onNodeWithTag(C.Tag.prescriptions_list)
        .performScrollToNode(hasTestTag(C.Tag.prescriptionsItem("p30")))

    composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem("p30")).assertIsDisplayed()
    composeTestRule.assertTextInside("Med 30", C.Tag.prescriptionsItem("p30"))
    // The button stays above the list
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_enter_manually_button).assertIsDisplayed()
  }

  @Test
  fun patientTab_hasNoBackArrow_andTheBottomBarOnPrescriptions() {
    setPatientTab(filled)

    composeTestRule.onNodeWithTag(C.Tag.prescriptions_back_button).assertDoesNotExist()
    composeTestRule.onNodeWithTag(Tab.PRESCRIPTIONS.testTag).assertIsSelected()
    composeTestRule
        .onNodeWithTag(C.Tag.bottom_navigation_prescriptions_badge, useUnmergedTree = true)
        .assertIsDisplayed()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE, fontScale = 2f)
  fun patientTab_inLandscape_showsTheRail_andKeepsTheAddButtonsWhole() {
    setPatientTab(filled)

    composeTestRule.onNodeWithTag(C.Tag.navigation_rail).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.bottom_navigation_bar).assertDoesNotExist()
    // Sideways, they end the list
    composeTestRule
        .onNodeWithTag(C.Tag.prescriptions_list)
        .performScrollToNode(hasTestTag(C.Tag.prescriptions_add_dock))
    for (tag in
        listOf(C.Tag.prescriptions_scan_button, C.Tag.prescriptions_enter_manually_button)) {
      composeTestRule.onNodeWithTag(tag).assertIsFullyVisible()
    }
    Tab.entries.forEach {
      composeTestRule.onNodeWithTag(it.testTag).performScrollTo().assertIsFullyVisible()
    }
  }

  // ----- The add bar and the system's navigation -----

  /** [dp] in pixels on the screen under test. */
  private fun px(dp: Int) = with(composeTestRule.density) { dp.dp.roundToPx() }

  @Test
  fun dock_aboveACaregiversTabBar_leavesNoGapForTheNavigation() {
    // A caregiver who may add, on the page under their Overview tab: back arrow and tab bar
    setContent(
        filled,
        bottomBar = {
          BottomNavigationBar(Tab.OVERVIEW, {}, state = BottomBarUiState(caregiverMode = true))
        },
    )
    composeTestRule.showNavigationBar(Insets.of(0, 0, 0, px(48)))

    // The tab bar keeps clear of the navigation: the add bar sits right on it, with no more room
    // under its buttons than above them
    val dock = boundsOf(C.Tag.prescriptions_add_dock)
    val scan = boundsOf(C.Tag.prescriptions_scan_button)
    assertEquals(boundsOf(C.Tag.bottom_navigation_bar).top, dock.bottom, 1f)
    assertEquals(scan.top - dock.top, dock.bottom - scan.bottom, 1f)
  }

  @Test
  fun dock_withoutATabBar_keepsItsButtonsAboveTheNavigation() {
    setContent(filled, bottomBar = null)
    composeTestRule.showNavigationBar(Insets.of(0, 0, 0, px(48)))

    val navigationTop = boundsOf(C.Tag.prescriptions_screen).bottom - px(48)
    for (tag in
        listOf(C.Tag.prescriptions_scan_button, C.Tag.prescriptions_enter_manually_button)) {
      assertTrue("$tag is under the navigation", boundsOf(tag).bottom <= navigationTop)
    }
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun dock_inLandscape_keepsClearOfThreeButtonNavigationOnEitherSide() {
    // Without a list to end, the add bar stays pinned, also on a short window: an empty list, or
    // one still loading
    var state by mutableStateOf(loaded)
    composeTestRule.setContent {
      PrescriptionsContent(
          uiState = state,
          onBack = null,
          onAdd = {},
          onScan = {},
          onRetry = {},
          onOpen = {},
          bottomBar = { BottomNavigationBar(Tab.PRESCRIPTIONS, {}) },
      )
    }
    for (shown in listOf(loaded, filled.copy(load = PrescriptionsLoad.LOADING))) {
      composeTestRule.runOnIdle { state = shown }
      for (side in listOf("left", "right")) {
        val left = if (side == "left") px(48) else 0
        val right = if (side == "right") px(48) else 0
        composeTestRule.showNavigationBar(Insets.of(left, 0, right, 0))

        val screen = boundsOf(C.Tag.prescriptions_screen)
        val where = "${shown.load}, navigation on the $side"
        assertTrue(
            "$where: Scan is under it",
            boundsOf(C.Tag.prescriptions_scan_button).left >= screen.left + left,
        )
        assertTrue(
            "$where: Enter manually is under it",
            boundsOf(C.Tag.prescriptions_enter_manually_button).right <= screen.right - right,
        )
      }
    }
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun dock_besideTheRail_keepsItsButtonsAboveTheNavigation() {
    // The patient's tab sideways: no tab bar under the pinned add bar to keep clear of it
    var state by mutableStateOf(loaded)
    composeTestRule.setContent {
      TopLevelNavigation(Tab.PRESCRIPTIONS, {}) { navigationBar ->
        PrescriptionsContent(
            uiState = state,
            onBack = null,
            onAdd = {},
            onScan = {},
            onRetry = {},
            onOpen = {},
            bottomBar = navigationBar,
        )
      }
    }
    composeTestRule.onNodeWithTag(C.Tag.navigation_rail).assertIsDisplayed()
    for (shown in listOf(loaded, filled.copy(load = PrescriptionsLoad.LOADING))) {
      composeTestRule.runOnIdle { state = shown }
      composeTestRule.showNavigationBar(Insets.of(0, 0, 0, px(48)))

      val navigationTop = boundsOf(C.Tag.prescriptions_screen).bottom - px(48)
      for (tag in
          listOf(C.Tag.prescriptions_scan_button, C.Tag.prescriptions_enter_manually_button)) {
        assertTrue(
            "${shown.load}: $tag is under the navigation",
            boundsOf(tag).bottom <= navigationTop,
        )
      }
    }
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun shortWindow_listEndsWithTheAddButtons_soThePrescriptionsKeepTheRoom() {
    val many =
        (1..10).map { prescription("p$it", today.minusDays(it.toLong()).toString(), "Med $it") }
    setPatientTab(loaded.copy(prescriptions = many))

    // Beside the rail, nothing is pinned under the lake band but the list, down to the bottom
    composeTestRule.onNodeWithTag(C.Tag.navigation_rail).assertIsDisplayed()
    val list = boundsOf(C.Tag.prescriptions_list)
    assertEquals(boundsOf(C.Tag.prescriptions_screen).bottom, list.bottom, 1f)
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_scan_button).assertIsNotDisplayed()

    // After the last prescription, the buttons scroll into view, both whole
    composeTestRule
        .onNodeWithTag(C.Tag.prescriptions_list)
        .performScrollToNode(hasTestTag(C.Tag.prescriptions_add_dock))
    assertTrue(
        boundsOf(C.Tag.prescriptionsItem("p10")).bottom <=
            boundsOf(C.Tag.prescriptions_add_dock).top
    )
    for (tag in
        listOf(C.Tag.prescriptions_scan_button, C.Tag.prescriptions_enter_manually_button)) {
      composeTestRule.onNodeWithTag(tag).assertIsFullyVisible()
    }
  }

  @Test
  fun sideBySide_givesBothButtonsTheTallerOnesHeight() {
    var heights by mutableStateOf(80 to 56)
    composeTestRule.setContent {
      SideBySideOrStacked(Modifier.width(360.dp)) {
        Box(Modifier.width(100.dp).heightIn(min = heights.first.dp).testTag("first"))
        Box(Modifier.width(100.dp).heightIn(min = heights.second.dp).testTag("second"))
      }
    }
    // Whichever is taller: a label that wraps can make Scan the taller one
    for (next in listOf(80 to 56, 56 to 80)) {
      composeTestRule.runOnIdle { heights = next }
      composeTestRule.onNodeWithTag("first").assertHeightIsEqualTo(80.dp)
      composeTestRule.onNodeWithTag("second").assertHeightIsEqualTo(80.dp)
    }
  }

  @Test
  fun backButton_callsBack() {
    var backs = 0
    setContent(loaded, onBack = { backs++ })

    composeTestRule.onNodeWithTag(C.Tag.prescriptions_back_button).performClick()

    assertEquals(1, backs)
  }

  // ----- With the ViewModel -----

  @Test
  fun screen_showsTheSignedInUsersPrescriptions_andPassesItsEvents() {
    val repository =
        FakeMedicationRepository().apply {
          seed("alice", chemo)
          seed("alice", nausea)
          seed("bob", fever)
        }
    val clock = Clock.fixed(today.atTime(9, 30).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
    val viewModel = PrescriptionsViewModel(signedIn("alice"), repository, clock)
    var backs = 0
    var adds = 0
    var scans = 0
    val opened = mutableListOf<String>()
    composeTestRule.setContent {
      PrescriptionsScreen(
          viewModel = viewModel,
          onBack = { backs++ },
          onAdd = { adds++ },
          onScan = { scans++ },
          onOpen = { opened += it },
      )
    }

    // Grouped with the ViewModel's date
    val positions =
        listOf(
                C.Tag.prescriptions_active_header,
                C.Tag.prescriptionsItem("chemo"),
                C.Tag.prescriptions_completed_header,
                C.Tag.prescriptionsItem("nausea"),
            )
            .map { composeTestRule.yOf(it) }
    assertEquals(positions.sorted(), positions)
    composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem("fever")).assertDoesNotExist()

    composeTestRule.onNodeWithTag(C.Tag.prescriptions_enter_manually_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_scan_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_back_button).performClick()
    composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem("nausea")).performClick()

    composeTestRule.runOnIdle {
      assertEquals(1, adds)
      assertEquals(1, scans)
      assertEquals(1, backs)
      assertEquals(listOf("nausea"), opened)
    }
  }

  @Test
  fun screen_onScreen_marksThePatientsNotificationsAboutItsPrescriptionsSeen() {
    val repository = FakeMedicationRepository().apply { seed("alice", chemo) }
    val clock = Clock.fixed(today.atTime(9, 30).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)
    val notifications = FakeNotificationRepository { clock.instant() }
    notifications.deliver(
        "alice",
        CircleNotification(
            kind = NotificationKind.PRESCRIPTION_ADDED,
            itemId = "chemo",
            actorUid = "marc",
            actorFirstName = "Marc",
            createdAt = clock.instant().minusSeconds(60),
        ),
    )
    val viewModel =
        PrescriptionsViewModel(
            signedIn("alice"),
            repository,
            clock,
            notificationRepository = notifications,
        )

    composeTestRule.setContent {
      PrescriptionsScreen(
          viewModel = viewModel,
          onBack = null,
          onAdd = {},
          onScan = {},
          onOpen = {},
      )
    }

    composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem("chemo")).assertIsDisplayed()
    composeTestRule.waitUntil { notifications.notificationsOf("alice").single().seen }
  }

  @Test
  fun screen_retryAfterError_showsThePrescriptions() {
    val repository =
        FakeMedicationRepository().apply {
          seed("alice", chemo)
          readError = IllegalStateException("no cache")
        }
    val viewModel = PrescriptionsViewModel(signedIn("alice"), repository)
    composeTestRule.setContent {
      PrescriptionsScreen(viewModel = viewModel, onBack = {}, onAdd = {}, onScan = {}, onOpen = {})
    }
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_error).assertIsDisplayed()

    repository.readError = null
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_retry_button).performClick()

    composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem("chemo")).assertIsDisplayed()
  }

  @Test
  fun screen_signedOut_saysSo_insteadOfAnError() {
    val repository = FakeMedicationRepository().apply { seed("alice", chemo) }
    val viewModel = PrescriptionsViewModel(FakeAuthRepository(), repository)
    composeTestRule.setContent {
      PrescriptionsScreen(viewModel = viewModel, onBack = {}, onAdd = {}, onScan = {}, onOpen = {})
    }

    composeTestRule.onNodeWithTag(C.Tag.prescriptions_no_access).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_retry_button).assertDoesNotExist()
  }

  // ----- Waiting for the patient -----

  @Test
  fun waitingForThePatient_showsFirst_underWhoAddedIt() {
    val waiting =
        filled.copy(
            prescriptions =
                listOf(
                    chemo.copy(
                        addedBy = "caregiver",
                        addedByName = "Sam",
                        confirmation = PrescriptionConfirmation.PENDING,
                    ),
                    fever,
                    nausea,
                ),
            caregiverUid = "caregiver",
        )
    // The patient sees "Added by a caregiver", the caregiver who added it "Added by you"
    var caregiverOf: String? by mutableStateOf(null)
    composeTestRule.setContent {
      PrescriptionsContent(
          uiState = waiting,
          onBack = {},
          onAdd = {},
          onScan = {},
          onRetry = {},
          onOpen = {},
          caregiverOf = caregiverOf,
      )
    }
    val cases =
        listOf(
            null to R.string.prescriptions_added_by_a_caregiver,
            "Anne" to R.string.prescriptions_added_by_you,
        )
    for ((patient, title) in cases) {
      composeTestRule.runOnIdle { caregiverOf = patient }
      composeTestRule
          .onNodeWithTag(C.Tag.prescriptions_waiting_header)
          .assertTextEquals(context.getString(title), "1 prescription")
      assertTrue(
          composeTestRule.yOf(C.Tag.prescriptions_waiting_header) <
              composeTestRule.yOf(C.Tag.prescriptionsItem("chemo")) &&
              composeTestRule.yOf(C.Tag.prescriptionsItem("chemo")) <
                  composeTestRule.yOf(C.Tag.prescriptions_active_header)
      )
    }
  }

  @Test
  fun waitingForThePatient_tappingItOpensTheReview_forThePatientOnly() {
    val state =
        filled.copy(
            prescriptions =
                listOf(
                    chemo.copy(
                        addedBy = "caregiver",
                        addedByName = "Sam",
                        confirmation = PrescriptionConfirmation.PENDING,
                    ),
                    fever,
                ),
            caregiverUid = "caregiver",
        )
    val opened = mutableListOf<String>()
    var caregiverOf: String? by mutableStateOf(null)
    composeTestRule.setContent {
      PrescriptionsContent(
          uiState = state,
          onBack = {},
          onAdd = {},
          onScan = {},
          onRetry = {},
          onOpen = { opened += "open $it" },
          caregiverOf = caregiverOf,
          onReview = { opened += "review $it" },
      )
    }

    for (patient in listOf(null, "Anne")) {
      composeTestRule.runOnIdle { caregiverOf = patient }
      composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem("chemo")).performClick()
      composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem("fever")).performClick()
    }

    // The caregiver who added it only opens its detail: only the patient confirms it
    assertEquals(
        listOf("review chemo", "open fever", "open chemo", "open fever"),
        opened,
    )
  }

  @Test
  fun addedByYou_showsWhereEachIs_andClosesOnlyTheDecidedOnes() {
    fun added(p: Prescription, confirmation: PrescriptionConfirmation) =
        p.copy(addedBy = "caregiver", addedByName = "Sam", confirmation = confirmation)
    val state =
        filled.copy(
            prescriptions =
                listOf(
                    added(chemo, PrescriptionConfirmation.PENDING),
                    added(fever, PrescriptionConfirmation.CONFIRMED),
                    added(nausea, PrescriptionConfirmation.REJECTED),
                ),
            caregiverUid = "caregiver",
        )
    val events = mutableListOf<String>()
    composeTestRule.setContent {
      PrescriptionsContent(
          uiState = state,
          onBack = {},
          onAdd = {},
          onScan = {},
          onRetry = {},
          onOpen = { events += "open $it" },
          caregiverOf = "Anne",
          onDismiss = { events += "dismiss $it" },
      )
    }
    // Each says where it is, and only a decided one can be closed
    val cases =
        listOf(
            Triple("chemo", R.string.prescriptions_waiting_for, false),
            Triple("fever", R.string.prescriptions_accepted_by, true),
            Triple("nausea", R.string.prescriptions_rejected_by, true),
        )
    for ((id, stateText, canClose) in cases) {
      composeTestRule
          .onNodeWithTag(C.Tag.prescriptionsItem(id))
          .performScrollTo()
          .assertTextContains(context.getString(stateText, "Anne"), substring = true)
      val close = composeTestRule.onNodeWithTag(C.Tag.prescriptionsDismiss(id))
      if (canClose) {
        // TalkBack says what the button does
        close
            .assertContentDescriptionEquals(context.getString(R.string.prescriptions_dismiss))
            .performClick()
      } else close.assertDoesNotExist()
      // Where it is for the patient, not where its medications are
      composeTestRule
          .onNode(
              hasAnyAncestor(hasTestTag(C.Tag.prescriptionsItem(id))) and
                  SemanticsMatcher("a medication's status") {
                    it.config
                        .getOrNull(SemanticsProperties.TestTag)
                        .orEmpty()
                        .startsWith(C.Tag.prescriptionsMedicationStatus(""))
                  },
              useUnmergedTree = true,
          )
          .assertDoesNotExist()
      composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem(id)).performClick()
    }

    // A rejected one has no detail to open
    assertEquals(
        listOf("open chemo", "dismiss fever", "open fever", "dismiss nausea"),
        events,
    )
  }

  @Test
  fun anotherCaregiversPrescription_notConfirmedYet_saysSo() {
    // Marc sees what Sam added: it is not grouped as his, but must not look confirmed
    val pending =
        chemo.copy(
            addedBy = "sam",
            addedByName = "Sam",
            confirmation = PrescriptionConfirmation.PENDING,
        )
    setCaregiverContent(filled.copy(prescriptions = listOf(pending), caregiverUid = "marc"))

    composeTestRule.assertTextInside(
        context.getString(R.string.added_by_not_confirmed, "Sam"),
        C.Tag.prescriptionsItem(pending.id),
    )
  }

  @Test
  fun toReview_showsItsDatePrescriberEveryMedicationAndWhoAddedIt() {
    val pending =
        chemo.copy(
            addedBy = "sam",
            addedByName = "Sam",
            confirmation = PrescriptionConfirmation.PENDING,
        )
    setContent(loaded.copy(prescriptions = listOf(pending)))

    val card = C.Tag.prescriptionsItem(pending.id)
    // The same fields as the other cards, in the same order
    val texts =
        listOf(
            "Sep 29, 2026",
            "Dr. Martin",
            "Ondansetron, Dexamethasone",
            context.getString(R.string.added_by_not_confirmed, "Sam"),
        )
    texts.forEach { composeTestRule.assertTextInside(it, card) }
    assertEquals(texts.sortedBy { yOfText(it) }, texts)
  }

  @Test
  // Draws real pixels, so the colors can be read
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun cardsAndChips_showWhatRunsEndedOrIsToReview_inTheirColors_inBothThemes() {
    lateinit var scheme: ColorScheme
    lateinit var lake: LakeColors
    lateinit var type: Typography
    var dark by mutableStateOf(false)
    val toReview =
        prescription("review", "2026-09-28", "Aprepitant")
            .copy(
                addedBy = "sam",
                addedByName = "Sam",
                confirmation = PrescriptionConfirmation.PENDING,
            )
    composeTestRule.setContent {
      OncompanionTheme(darkTheme = dark) {
        scheme = MaterialTheme.colorScheme
        lake = MaterialTheme.lakeColors
        type = MaterialTheme.typography
        PrescriptionsContent(
            uiState = loaded.copy(prescriptions = listOf(toReview, chemo, nausea)),
            onBack = {},
            onAdd = {},
            onScan = {},
            onRetry = {},
            onOpen = {},
        )
      }
    }
    fun card(id: String) =
        composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem(id)).performScrollTo()
    fun middleOf(id: String) =
        with(card(id).fetchSemanticsNode()) {
          (boundsInRoot.height / layoutInfo.density.density / 2).dp
        }
    fun status(id: String) =
        composeTestRule.onNodeWithTag(
            C.Tag.prescriptionsMedicationStatus(id),
            useUnmergedTree = true,
        )

    for (theme in listOf(false, true)) {
      composeTestRule.runOnIdle { dark = theme }
      val where = if (theme) "dark" else "light"
      // A medication in its period: a primary chip with its dot; an ended one: a stone chip, no dot
      status("chemo-0")
          .performScrollTo()
          .assertTextStyle(type.labelMedium, scheme.onPrimaryContainer)
      assertSameColor(
          "$where: running chip",
          scheme.primaryContainer,
          status("chemo-0").colorAt(0.dp, 0.dp),
      )
      assertSameColor("$where: running dot", scheme.primary, dotLeftOf(status("chemo-0")))
      status("chemo-1").assertTextStyle(type.labelMedium, scheme.onSurfaceVariant)
      assertSameColor("$where: ended chip", lake.stone.chip, status("chemo-1").colorAt(0.dp, 0.dp))
      assertSameColor("$where: no dot when ended", lake.stone.chip, dotLeftOf(status("chemo-1")))
      composeTestRule
          .onNodeWithText("Dexamethasone", useUnmergedTree = true)
          .assertTextStyle(type.titleMedium, scheme.onSurfaceVariant)
      // An active prescription on a stone card; a completed one keeps only its outline, dimmed
      assertSameColor(
          "$where: active card",
          lake.stone.card,
          card("chemo").colorAt(6.dp, middleOf("chemo")),
      )
      assertSameColor(
          "$where: completed card",
          lake.stone.page,
          card("nausea").colorAt(6.dp, middleOf("nausea")),
      )
      composeTestRule
          .onNodeWithText("Dr. Dubois", useUnmergedTree = true)
          .assertTextStyle(type.titleMedium, scheme.onSurfaceVariant)
      // The one to review stands out: dawn container inside a secondary border
      assertSameColor(
          "$where: to review",
          scheme.secondaryContainer,
          card("review").colorAt(6.dp, middleOf("review")),
      )
      assertSameColor(
          "$where: to review border",
          scheme.secondary,
          card("review").colorAt(0.dp, middleOf("review")),
      )
    }
  }

  @Test
  // Draws real pixels, so the colors can be read
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun addedByYou_chipIsColoredByWhereThePrescriptionIs() {
    lateinit var scheme: ColorScheme
    lateinit var lake: LakeColors
    fun added(p: Prescription, confirmation: PrescriptionConfirmation) =
        p.copy(addedBy = "caregiver", addedByName = "Sam", confirmation = confirmation)
    composeTestRule.setContent {
      OncompanionTheme(darkTheme = false) {
        scheme = MaterialTheme.colorScheme
        lake = MaterialTheme.lakeColors
        PrescriptionsContent(
            uiState =
                filled.copy(
                    prescriptions =
                        listOf(
                            added(chemo, PrescriptionConfirmation.PENDING),
                            added(fever, PrescriptionConfirmation.CONFIRMED),
                            added(nausea, PrescriptionConfirmation.REJECTED),
                        ),
                    caregiverUid = "caregiver",
                ),
            onBack = {},
            onAdd = {},
            onScan = {},
            onRetry = {},
            onOpen = {},
            caregiverOf = "Anne",
        )
      }
    }

    // Waiting is neutral, accepted is primary, rejected is the error color
    val chips =
        listOf(
            R.string.prescriptions_waiting_for to lake.stone.chip,
            R.string.prescriptions_accepted_by to scheme.primaryContainer,
            R.string.prescriptions_rejected_by to scheme.errorContainer,
        )
    for ((text, container) in chips) {
      val chip =
          composeTestRule
              .onNodeWithText(context.getString(text, "Anne"), useUnmergedTree = true)
              .performScrollTo()
      assertSameColor(context.getString(text, "Anne"), container, chip.colorAt(0.dp, 0.dp))
    }
  }

  /** The color just left of this chip's text, where a running medication's dot is drawn. */
  private fun dotLeftOf(text: SemanticsNodeInteraction): Color {
    val node = text.fetchSemanticsNode()
    val x = node.boundsInRoot.left - with(node.layoutInfo.density) { 7.dp.toPx() }
    val pixels = composeTestRule.onRoot().captureToImage().toPixelMap()
    return pixels[x.toInt(), node.boundsInRoot.center.y.toInt()]
  }

  @Test
  fun addedByYou_saysWhereItIsUnderThePrescriber_soALongNameKeepsTheCardsWidth() {
    val accepted =
        nausea.copy(
            addedBy = "caregiver",
            addedByName = "Sam",
            confirmation = PrescriptionConfirmation.CONFIRMED,
        )
    setCaregiverContent(filled.copy(prescriptions = listOf(accepted), caregiverUid = "caregiver"))

    val prescriber =
        composeTestRule
            .onNode(
                hasText("Dr. Dubois") and
                    hasAnyAncestor(hasTestTag(C.Tag.prescriptionsItem("nausea"))),
                useUnmergedTree = true,
            )
            .getBoundsInRoot()
    val state =
        composeTestRule
            .onNodeWithText(
                context.getString(R.string.prescriptions_accepted_by, "Anne"),
                useUnmergedTree = true,
            )
            .getBoundsInRoot()
    assertTrue("state under the prescriber", state.top >= prescriber.bottom)
  }

  // ----- Caregiver mode -----

  private fun setCaregiverContent(state: PrescriptionsUiState) {
    composeTestRule.setContent {
      PrescriptionsContent(
          uiState = state,
          onBack = {},
          onAdd = {},
          onScan = {},
          onRetry = {},
          onOpen = {},
          caregiverOf = "Anne",
      )
    }
  }

  @Test
  fun caregiver_seesThePatientsPrescriptions_withoutScanOrAdd() {
    setCaregiverContent(filled.copy(canAdd = false))

    composeTestRule.onNodeWithTag(C.Tag.prescriptions_list).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_scan_button).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_enter_manually_button).assertDoesNotExist()
  }

  @Test
  fun caregiver_prescriptionsNotShared_saysSo_insteadOfAnEmptyList() {
    setCaregiverContent(loaded.copy(load = PrescriptionsLoad.NOT_SHARED, canAdd = false))

    composeTestRule.onNodeWithText("Anne doesn't share Prescriptions with you").assertIsDisplayed()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun caregiver_prescriptionsNotShared_isFullyVisibleInLandscape() {
    setCaregiverContent(loaded.copy(load = PrescriptionsLoad.NOT_SHARED, canAdd = false))

    composeTestRule.onNodeWithTag(C.Tag.not_shared).assertIsFullyVisible()
  }

  @Test
  fun caregiver_isShownThePatientsList_neverTheirOwn() {
    // "Anne's prescriptions", and nothing tells the caregiver to add one
    val cases =
        listOf(
            filled.copy(canAdd = false) to null,
            loaded.copy(canAdd = false) to "When Anne saves a prescription, it will appear here.",
            loaded.copy(load = PrescriptionsLoad.FAILED, canAdd = false) to
                "Couldn't load Anne's prescriptions",
        )
    var state by mutableStateOf(cases.first().first)
    composeTestRule.setContent {
      PrescriptionsContent(
          uiState = state,
          onBack = {},
          onAdd = {},
          onScan = {},
          onRetry = {},
          onOpen = {},
          caregiverOf = "Anne",
      )
    }

    for ((next, message) in cases) {
      composeTestRule.runOnIdle { state = next }
      composeTestRule.onNodeWithText("Anne's prescriptions").assertIsDisplayed()
      message?.let { composeTestRule.onNodeWithText(it).assertIsDisplayed() }
      for (patientText in
          listOf(
              "My prescriptions",
              "Scan a prescription or enter it manually to keep it here.",
              "Couldn't load your prescriptions",
          )) {
        composeTestRule.onNodeWithText(patientText).assertDoesNotExist()
      }
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun caregiver_longList_endsWithoutTheButtonsSpace() {
    val many =
        (1..30).map { prescription("p$it", today.minusDays(it.toLong()).toString(), "Med $it") }
    setCaregiverContent(loaded.copy(prescriptions = many, canAdd = false))

    composeTestRule
        .onNodeWithTag(C.Tag.prescriptions_list)
        .performScrollToNode(hasTestTag(C.Tag.prescriptionsItem("p30")))

    // Without the buttons, no room is kept for them under the last prescription
    val list = composeTestRule.onNodeWithTag(C.Tag.prescriptions_list).getBoundsInRoot()
    val last = composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem("p30")).getBoundsInRoot()
    val gap = list.bottom - last.bottom
    assertTrue("gap $gap", gap < 24.dp)
  }

  @Test
  @Config(fontScale = 2f)
  // Measures text as a device does, so the name takes its real width
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun longMedicationName_atTheLargestFont_putsItsStatusUnderIt() {
    val long = prescription("long", "2026-09-29", "Medication with a very long name to read")
    setContent(loaded.copy(prescriptions = listOf(long.lasting(5))))

    val name =
        composeTestRule
            .onNode(
                hasText("Medication with a very long name to read") and
                    hasAnyAncestor(hasTestTag(C.Tag.prescriptionsItem("long"))),
                useUnmergedTree = true,
            )
            .getBoundsInRoot()
    val status =
        composeTestRule
            .onNodeWithTag(C.Tag.prescriptionsMedicationStatus("long-0"), useUnmergedTree = true)
            .getBoundsInRoot()
    assertTrue("status under the name", status.top >= name.bottom)
  }

  // ---- a prescription a caregiver added ----

  @Test
  fun prescriptionAddedByACaregiver_saysWho_andWhetherItIsConfirmed() {
    val pending =
        chemo.copy(
            addedBy = "sam",
            addedByName = "Sam",
            confirmation = PrescriptionConfirmation.PENDING,
        )
    val confirmed = nausea.copy(addedBy = "sam", addedByName = "Sam")
    setContent(loaded.copy(prescriptions = listOf(pending, fever, confirmed)))

    composeTestRule.assertTextInside(
        context.getString(R.string.added_by_not_confirmed, "Sam"),
        C.Tag.prescriptionsItem(pending.id),
    )
    composeTestRule.assertTextInside(
        context.getString(R.string.symptom_added_by, "Sam"),
        C.Tag.prescriptionsItem(confirmed.id),
    )
    composeTestRule
        .onNode(
            hasTestTag(C.Tag.added_by) and
                hasAnyAncestor(hasTestTag(C.Tag.prescriptionsItem(fever.id))),
            useUnmergedTree = true,
        )
        .assertDoesNotExist()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun prescriptionNotConfirmed_isFullyVisibleInLandscape() {
    val pending =
        chemo.copy(
            addedBy = "sam",
            addedByName = "Sam",
            confirmation = PrescriptionConfirmation.PENDING,
        )
    setContent(loaded.copy(prescriptions = listOf(pending)))
    composeTestRule
        .onNodeWithTag(C.Tag.prescriptionsItem(pending.id))
        .performScrollTo()
        .assertIsFullyVisible()
  }
}
