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
import androidx.compose.ui.test.performSemanticsAction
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
import com.github.se.oncompanion.ui.assertNoWordIsCut
import com.github.se.oncompanion.ui.assertOpensAsAButton
import com.github.se.oncompanion.ui.assertSameColor
import com.github.se.oncompanion.ui.assertTextInside
import com.github.se.oncompanion.ui.assertTextIsNotClipped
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

  /** 9:30 on [today]. */
  private val clock = Clock.fixed(today.atTime(9, 30).toInstant(ZoneOffset.UTC), ZoneOffset.UTC)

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

  /** This prescription, added by the caregiver [uid] named Sam. */
  private fun Prescription.addedBy(
      uid: String,
      confirmation: PrescriptionConfirmation = PrescriptionConfirmation.PENDING,
  ) = copy(addedBy = uid, addedByName = "Sam", confirmation = confirmation)

  /** [count] prescriptions "p1" to "p<count>", one a day before [today], each with "Med <n>". */
  private fun many(count: Int) =
      (1..count).map { prescription("p$it", today.minusDays(it.toLong()).toString(), "Med $it") }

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
  private val failed = loaded.copy(load = PrescriptionsLoad.FAILED)

  /** Two active prescriptions, then a completed one. */
  private val filled = loaded.copy(prescriptions = listOf(chemo, fever, nausea))

  /** What the caregiver "caregiver" added for Anne: one waiting, one accepted, one rejected. */
  private val addedByYou =
      filled.copy(
          prescriptions =
              listOf(
                  chemo.addedBy("caregiver"),
                  fever.addedBy("caregiver", PrescriptionConfirmation.CONFIRMED),
                  nausea.addedBy("caregiver", PrescriptionConfirmation.REJECTED),
              ),
          caregiverUid = "caregiver",
      )

  /** The state and patient on screen: [show] changes them without composing again. */
  private var shown by mutableStateOf(loaded)
  private var patient: String? by mutableStateOf(null)

  private fun show(state: PrescriptionsUiState, caregiverOf: String? = patient) =
      composeTestRule.runOnIdle {
        shown = state
        patient = caregiverOf
      }

  /** [PrescriptionsContent] showing [state], as the caregiver of [caregiverOf] if given. */
  private fun setContent(
      state: PrescriptionsUiState,
      caregiverOf: String? = null,
      onBack: (() -> Unit)? = {},
      onAdd: () -> Unit = {},
      onScan: () -> Unit = {},
      onRetry: () -> Unit = {},
      onOpen: (String) -> Unit = {},
      onReview: ((String) -> Unit)? = null,
      onDismiss: (String) -> Unit = {},
      bottomBar: (@Composable () -> Unit)? = null,
      inTheme: Boolean = false,
  ) {
    shown = state
    patient = caregiverOf
    composeTestRule.setContent {
      val content =
          @Composable {
            PrescriptionsContent(
                uiState = shown,
                onBack = onBack,
                onAdd = onAdd,
                onScan = onScan,
                onRetry = onRetry,
                onOpen = onOpen,
                caregiverOf = patient,
                onReview = onReview ?: onOpen,
                onDismiss = onDismiss,
                bottomBar = bottomBar,
            )
          }
      if (inTheme) OncompanionTheme { content() } else content()
    }
  }

  /**
   * The patient's list, as their Prescriptions tab: no back arrow, the navigation beside or below.
   */
  private fun setPatientTab(
      state: PrescriptionsUiState,
      bar: BottomBarUiState = BottomBarUiState(prescriptionsToReview = 1),
  ) {
    shown = state
    composeTestRule.setContent {
      TopLevelNavigation(Tab.PRESCRIPTIONS, {}, bar) { navigationBar ->
        PrescriptionsContent(
            uiState = shown,
            onBack = null,
            onAdd = {},
            onScan = {},
            onRetry = {},
            onOpen = {},
            bottomBar = navigationBar,
        )
      }
    }
  }

  /** [PrescriptionsScreen] on [viewModel]. */
  private fun setScreen(
      viewModel: PrescriptionsViewModel,
      onBack: (() -> Unit)? = {},
      onAdd: () -> Unit = {},
      onScan: () -> Unit = {},
      onOpen: (String) -> Unit = {},
  ) = composeTestRule.setContent { PrescriptionsScreen(viewModel, onBack, onAdd, onScan, onOpen) }

  private fun boundsOf(tag: String) =
      composeTestRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

  private fun yOfText(text: String) =
      composeTestRule
          .onNodeWithText(text, useUnmergedTree = true)
          .fetchSemanticsNode()
          .positionInRoot
          .y

  /** The node showing [text] inside the card of the prescription [id]. */
  private fun textInCard(text: String, id: String) =
      composeTestRule.onNode(
          hasText(text) and hasAnyAncestor(hasTestTag(C.Tag.prescriptionsItem(id))),
          useUnmergedTree = true,
      )

  private val addButtons =
      listOf(C.Tag.prescriptions_scan_button, C.Tag.prescriptions_enter_manually_button)

  // ----- States -----

  @Test
  fun everyState_showsTheScreenItsTitleAndBothButtons() {
    var adds = 0
    var scans = 0
    val states = listOf(loading, failed, loaded, filled)
    setContent(states.first(), onAdd = { adds++ }, onScan = { scans++ })

    states.forEachIndexed { index, next ->
      show(next)

      composeTestRule.onNodeWithTag(C.Tag.prescriptions_screen).assertIsDisplayed()
      composeTestRule.onNodeWithText("My prescriptions").assertIsDisplayed()
      // Saving works whatever the list could load
      composeTestRule
          .onNodeWithTag(C.Tag.prescriptions_enter_manually_button)
          .assertIsDisplayed()
          .assertTextEquals("Enter manually")
          .performClick()
      composeTestRule.runOnIdle { assertEquals(index + 1 to index, adds to scans) }
      composeTestRule
          .onNodeWithTag(C.Tag.prescriptions_scan_button)
          .assertIsDisplayed()
          .assertTextEquals("Scan")
          .performClick()
      composeTestRule.runOnIdle { assertEquals(index + 1 to index + 1, adds to scans) }
    }
  }

  @Test
  fun eachLoad_showsOnlyItsOwnBlock_andRetryOnlyAfterAnError() {
    var retries = 0
    setContent(loading, onRetry = { retries++ })
    val blocks =
        listOf(
            loading to C.Tag.prescriptions_loading,
            loaded to C.Tag.prescriptions_empty,
            failed to C.Tag.prescriptions_error,
            filled to C.Tag.prescriptions_list,
        )
    for ((state, block) in blocks) {
      show(state)
      for (other in blocks.map { it.second } - block) {
        composeTestRule.onNodeWithTag(other).assertDoesNotExist()
      }
      composeTestRule.onNodeWithTag(block).assertIsDisplayed()
      if (state != failed) {
        composeTestRule.onNodeWithTag(C.Tag.prescriptions_retry_button).assertDoesNotExist()
      }
    }

    show(loaded)
    composeTestRule.assertTextInside("No prescriptions yet", C.Tag.prescriptions_empty)
    composeTestRule.assertTextInside(
        "Scan a prescription or enter it manually to keep it here.",
        C.Tag.prescriptions_empty,
    )
    show(failed)
    composeTestRule.assertTextInside(
        context.getString(R.string.prescriptions_error_title),
        C.Tag.prescriptions_error,
    )
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_retry_button).performClick()
    assertEquals(1, retries)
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
  fun longList_scrollsToItsLastPrescription_whichIsNotHiddenBehindTheButtons() {
    setContent(loaded.copy(prescriptions = many(30)))

    composeTestRule
        .onNodeWithTag(C.Tag.prescriptions_list)
        .performScrollToNode(hasTestTag(C.Tag.prescriptionsItem("p30")))
    composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem("p30")).assertIsDisplayed()
    composeTestRule.assertTextInside("Med 30", C.Tag.prescriptionsItem("p30"))
    // The button stays above the list
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_enter_manually_button).assertIsDisplayed()

    composeTestRule.onNodeWithTag(C.Tag.prescriptions_list).performTouchInput { swipeUp() }
    assertTrue(
        "The last prescription ends above the buttons",
        boundsOf(C.Tag.prescriptionsItem("p30")).bottom <=
            boundsOf(C.Tag.prescriptions_scan_button).top,
    )
  }

  @Test
  fun emptyAndErrorBlocks_stayAboveTheButtons() {
    setContent(loaded)

    listOf(loaded to C.Tag.prescriptions_empty, failed to C.Tag.prescriptions_error).forEach {
        (next, block) ->
      show(next)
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
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun error_retryCanBeReachedAndTappedInLandscape() {
    var retries = 0
    setContent(failed, onRetry = { retries++ }, inTheme = true)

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
    setContent(failed)
    composeTestRule
        .onNodeWithTag(C.Tag.prescriptions_retry_button)
        .performScrollTo()
        .assertIsFullyVisible()
  }

  @Test
  fun error_spansTheWholeWidth_andNeverBlamesTheConnection() {
    // The message state brings its own side padding: nothing is added around it, so it wraps like
    // on the other prescription screens
    setContent(failed)
    val screen = composeTestRule.onRoot().fetchSemanticsNode().boundsInRoot
    val message = boundsOf(C.Tag.prescriptions_error)
    assertEquals(screen.left, message.left)
    assertEquals(screen.right, message.right)

    // Offline, Firestore serves its cache: an error is not a connection problem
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
    val signedOutState = loaded.copy(load = PrescriptionsLoad.NOT_SIGNED_IN, canAdd = false)
    val noAccess = loaded.copy(load = PrescriptionsLoad.NO_ACCESS, canAdd = false)
    setContent(noAccess)
    // Signed out, patient or caregiver: "You're signed out", even while the patient's name is
    // still known. Signed in but no longer in the circle (a caregiver): "no longer in the care
    // circle", named or not, since leave() clears the name before Whose care?
    val cases =
        listOf(
            Triple(signedOutState, null, signedOut),
            Triple(signedOutState, "Anne", signedOut),
            Triple(noAccess, "Anne", removedFrom("Anne")),
            Triple(noAccess, null, removedUnnamed),
            Triple(
                loaded.copy(load = PrescriptionsLoad.NOT_SHARED, canAdd = false),
                null,
                removedUnnamed,
            ),
        )
    // The title of a section that isn't shared, without the patient's name
    val untitled =
        context.getString(
            R.string.not_shared_title,
            "",
            context.getString(R.string.permission_prescriptions),
        )
    for ((state, caregiverOf, texts) in cases) {
      show(state, caregiverOf)
      composeTestRule.assertTextInside(texts.first, C.Tag.prescriptions_no_access)
      composeTestRule.assertTextInside(texts.second, C.Tag.prescriptions_no_access)
      // Never a title with no name, never a Retry that can't work
      composeTestRule.onNodeWithTag(C.Tag.not_shared).assertDoesNotExist()
      composeTestRule.onNodeWithTag(C.Tag.prescriptions_retry_button).assertDoesNotExist()
      composeTestRule
          .onNode(hasText(untitled, substring = true), useUnmergedTree = true)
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
  fun withoutPrescriber_orABlankOne_onlyTheDateIsShown() {
    setContent(loaded)

    for (prescriber in listOf(null, "  ")) {
      show(loaded.copy(prescriptions = listOf(fever.copy(prescribedBy = prescriber))))
      composeTestRule.assertTextInside("Paracetamol 1 g", C.Tag.prescriptionsItem("fever"))
      composeTestRule.assertTextInside("Sep 1, 2026", C.Tag.prescriptionsItem("fever"))
      composeTestRule
          .onNode(
              (hasText("Dr.", substring = true) or hasText("  ")) and
                  hasAnyAncestor(hasTestTag(C.Tag.prescriptionsItem("fever"))),
              useUnmergedTree = true,
          )
          .assertDoesNotExist()
    }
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

    // A group with nothing in it has no header
    show(loaded.copy(prescriptions = listOf(chemo, fever)))
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_active_header).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_completed_header).assertDoesNotExist()
    show(loaded.copy(prescriptions = listOf(nausea)))
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_completed_header).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_active_header).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem("nausea")).assertIsDisplayed()
  }

  @Test
  @Config(fontScale = 2f)
  // Measures text as a device does, so the name takes its real width
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun longMedicationName_atTheLargestFont_wraps_andPutsItsStatusUnderIt() {
    val name = "Medication with a very long name to read"
    setContent(
        loaded.copy(prescriptions = listOf(prescription("long", "2026-09-29", name).lasting(5)))
    )

    val layout = mutableListOf<TextLayoutResult>()
    val nameNode = textInCard(name, "long")
    nameNode
        .fetchSemanticsNode()
        .config
        .getOrNull(SemanticsActions.GetTextLayoutResult)
        ?.action
        ?.invoke(layout)
    // Nothing limits its lines or cuts it
    assertEquals(Int.MAX_VALUE, layout.single().layoutInput.maxLines)
    assertEquals(TextOverflow.Clip, layout.single().layoutInput.overflow)
    val status =
        composeTestRule
            .onNodeWithTag(C.Tag.prescriptionsMedicationStatus("long-0"), useUnmergedTree = true)
            .assertIsDisplayed()
            .getBoundsInRoot()
    assertTrue("status under the name", status.top >= nameNode.getBoundsInRoot().bottom)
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
    addButtons.forEach { composeTestRule.onNodeWithTag(it).assertIsFullyVisible() }
    Tab.entries.forEach {
      composeTestRule.onNodeWithTag(it.testTag).performScrollTo().assertIsFullyVisible()
    }
  }

  // ----- The add bar and the system's navigation -----

  /** [dp] in pixels on the screen under test. */
  private fun px(dp: Int) = with(composeTestRule.density) { dp.dp.roundToPx() }

  /** Asserts both add buttons end above a 48 dp navigation bar at the bottom of the screen. */
  private fun assertButtonsAboveTheNavigation(where: String) {
    val navigationTop = boundsOf(C.Tag.prescriptions_screen).bottom - px(48)
    for (tag in addButtons) {
      assertTrue("$where: $tag is under the navigation", boundsOf(tag).bottom <= navigationTop)
    }
  }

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

    assertButtonsAboveTheNavigation("no tab bar")
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun dock_inLandscape_keepsClearOfThreeButtonNavigationOnEitherSide() {
    // Without a list to end, the add bar stays pinned, also on a short window: an empty list, or
    // one still loading
    setContent(loaded, onBack = null, bottomBar = { BottomNavigationBar(Tab.PRESCRIPTIONS, {}) })
    for (state in listOf(loaded, filled.copy(load = PrescriptionsLoad.LOADING))) {
      show(state)
      for (side in listOf("left", "right")) {
        val left = if (side == "left") px(48) else 0
        val right = if (side == "right") px(48) else 0
        composeTestRule.showNavigationBar(Insets.of(left, 0, right, 0))

        val screen = boundsOf(C.Tag.prescriptions_screen)
        val where = "${state.load}, navigation on the $side"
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
    setPatientTab(loaded, BottomBarUiState())
    composeTestRule.onNodeWithTag(C.Tag.navigation_rail).assertIsDisplayed()
    for (state in listOf(loaded, filled.copy(load = PrescriptionsLoad.LOADING))) {
      show(state)
      composeTestRule.showNavigationBar(Insets.of(0, 0, 0, px(48)))

      assertButtonsAboveTheNavigation("${state.load}")
    }
  }

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun shortWindow_listEndsWithTheAddButtons_soThePrescriptionsKeepTheRoom() {
    setPatientTab(loaded.copy(prescriptions = many(10)))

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
    addButtons.forEach { composeTestRule.onNodeWithTag(it).assertIsFullyVisible() }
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

  // ----- With the ViewModel -----

  @Test
  fun screen_showsTheSignedInUsersPrescriptions_andPassesItsEvents() {
    val repository =
        FakeMedicationRepository().apply {
          seed("alice", chemo)
          seed("alice", nausea)
          seed("bob", fever)
        }
    val events = mutableListOf<String>()
    setScreen(
        PrescriptionsViewModel(signedIn("alice"), repository, clock),
        onBack = { events += "back" },
        onAdd = { events += "add" },
        onScan = { events += "scan" },
        onOpen = { events += "open $it" },
    )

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
    composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem("chemo")).performClick()

    composeTestRule.runOnIdle {
      assertEquals(listOf("add", "scan", "back", "open nausea", "open chemo"), events)
    }
  }

  @Test
  fun screen_onScreen_marksThePatientsNotificationsAboutItsPrescriptionsSeen() {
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
    val repository = FakeMedicationRepository().apply { seed("alice", chemo) }
    setScreen(
        PrescriptionsViewModel(
            signedIn("alice"),
            repository,
            clock,
            notificationRepository = notifications,
        ),
        onBack = null,
    )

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
    setScreen(PrescriptionsViewModel(signedIn("alice"), repository))
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_error).assertIsDisplayed()

    repository.readError = null
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_retry_button).performClick()

    composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem("chemo")).assertIsDisplayed()
  }

  @Test
  fun screen_signedOut_saysSo_insteadOfAnError() {
    val repository = FakeMedicationRepository().apply { seed("alice", chemo) }
    setScreen(PrescriptionsViewModel(FakeAuthRepository(), repository))

    composeTestRule.onNodeWithTag(C.Tag.prescriptions_no_access).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_retry_button).assertDoesNotExist()
  }

  // ----- Waiting for the patient -----

  @Test
  fun waitingForThePatient_showsFirst_underWhoAddedIt_andOpensTheReviewForThePatientOnly() {
    val opened = mutableListOf<String>()
    setContent(
        filled.copy(
            prescriptions = listOf(chemo.addedBy("caregiver"), fever, nausea),
            caregiverUid = "caregiver",
        ),
        onOpen = { opened += "open $it" },
        onReview = { opened += "review $it" },
    )
    // The patient sees "Added by a caregiver", the caregiver who added it "Added by you"
    val cases =
        listOf(
            null to R.string.prescriptions_added_by_a_caregiver,
            "Anne" to R.string.prescriptions_added_by_you,
        )
    for ((caregiverOf, title) in cases) {
      show(shown, caregiverOf)
      composeTestRule
          .onNodeWithTag(C.Tag.prescriptions_waiting_header)
          .assertTextEquals(context.getString(title), "1 prescription")
      assertTrue(
          composeTestRule.yOf(C.Tag.prescriptions_waiting_header) <
              composeTestRule.yOf(C.Tag.prescriptionsItem("chemo")) &&
              composeTestRule.yOf(C.Tag.prescriptionsItem("chemo")) <
                  composeTestRule.yOf(C.Tag.prescriptions_active_header)
      )
      composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem("chemo")).performClick()
      composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem("fever")).performClick()
    }

    // The caregiver who added it only opens its detail: only the patient confirms it
    assertEquals(listOf("review chemo", "open fever", "open chemo", "open fever"), opened)
  }

  @Test
  fun eachCardThatOpens_isAButtonThatSaysOpen_andARejectedOneIsNot() {
    val opened = mutableListOf<String>()
    setContent(
        filled.copy(
            prescriptions = listOf(chemo.addedBy("caregiver"), fever, nausea),
            caregiverUid = "caregiver",
        ),
        onOpen = { opened += "open $it" },
        onReview = { opened += "review $it" },
    )
    // To review, active and completed
    for (id in listOf("chemo", "fever", "nausea")) {
      composeTestRule
          .onNodeWithTag(C.Tag.prescriptionsItem(id))
          .performScrollTo()
          .assertOpensAsAButton()
          .performSemanticsAction(SemanticsActions.OnClick)
    }
    assertEquals(listOf("review chemo", "open fever", "open nausea"), opened)

    // The caregiver's rejected prescription has no detail to open
    show(addedByYou, caregiverOf = "Anne")
    composeTestRule
        .onNodeWithTag(C.Tag.prescriptionsItem("nausea"))
        .performScrollTo()
        .assert(SemanticsMatcher.keyNotDefined(SemanticsActions.OnClick))
        .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Role))
  }

  @Test
  fun addedByYou_showsWhereEachIs_andClosesOnlyTheDecidedOnes() {
    val events = mutableListOf<String>()
    setContent(
        addedByYou,
        caregiverOf = "Anne",
        onOpen = { events += "open $it" },
        onDismiss = { events += "dismiss $it" },
    )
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
    assertEquals(listOf("open chemo", "dismiss fever", "open fever", "dismiss nausea"), events)
  }

  @Test
  fun addedByYou_whileItWaits_saysWhyUnderItsState_readWithIt() {
    setContent(addedByYou, caregiverOf = "Anne")
    val waiting = context.getString(R.string.prescriptions_waiting_for, "Anne")
    val why = context.getString(R.string.prescriptions_waiting_why, "Anne")
    assertEquals("Waiting for Anne to check it", waiting)
    assertEquals(
        "Anne checks it before it counts. Until then, Anne gets no reminders for it, and its " +
            "medications show as not confirmed.",
        why,
    )

    // TalkBack reads the card as one: its state, then why
    composeTestRule
        .onNodeWithTag(C.Tag.prescriptionsItem("chemo"))
        .performScrollTo()
        .assertTextContains(waiting, substring = true)
        .assertTextContains(why, substring = true)
    val state = composeTestRule.onNodeWithText(waiting, useUnmergedTree = true).getBoundsInRoot()
    val line =
        composeTestRule
            .onNodeWithTag(C.Tag.prescriptionsWaitingWhy("chemo"), useUnmergedTree = true)
            .assertTextEquals(why)
            .getBoundsInRoot()
    assertTrue("why under the state", line.top >= state.bottom)
    // Once decided, the state says it all
    for (id in listOf("fever", "nausea")) {
      composeTestRule
          .onNodeWithTag(C.Tag.prescriptionsWaitingWhy(id), useUnmergedTree = true)
          .assertDoesNotExist()
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE, fontScale = 2f)
  fun addedByYou_whileItWaits_inLandscapeAt200Percent_showsWhyWhole() {
    setContent(addedByYou, caregiverOf = "Anne")

    composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem("chemo")).performScrollTo()
    for (node in
        listOf(
            composeTestRule.onNodeWithText(
                context.getString(R.string.prescriptions_waiting_for, "Anne"),
                useUnmergedTree = true,
            ),
            composeTestRule.onNodeWithTag(
                C.Tag.prescriptionsWaitingWhy("chemo"),
                useUnmergedTree = true,
            ),
        )) {
      node.assertTextIsNotClipped()
      node.assertNoWordIsCut()
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(fontScale = 2f)
  fun addedByYou_whileItWaits_inPortraitAt200Percent_showsWhyWhole() {
    setContent(addedByYou, caregiverOf = "Anne")

    composeTestRule.onNodeWithTag(C.Tag.prescriptionsItem("chemo")).performScrollTo()
    val why =
        composeTestRule.onNodeWithTag(
            C.Tag.prescriptionsWaitingWhy("chemo"),
            useUnmergedTree = true,
        )
    why.assertTextIsNotClipped()
    why.assertNoWordIsCut()
  }

  @Test
  fun addedByYou_saysWhereItIsUnderThePrescriber_soALongNameKeepsTheCardsWidth() {
    val accepted = nausea.addedBy("caregiver", PrescriptionConfirmation.CONFIRMED)
    setContent(
        filled.copy(prescriptions = listOf(accepted), caregiverUid = "caregiver"),
        caregiverOf = "Anne",
    )

    val prescriber = textInCard("Dr. Dubois", "nausea").getBoundsInRoot()
    val state =
        composeTestRule
            .onNodeWithText(
                context.getString(R.string.prescriptions_accepted_by, "Anne"),
                useUnmergedTree = true,
            )
            .getBoundsInRoot()
    assertTrue("state under the prescriber", state.top >= prescriber.bottom)
  }

  @Test
  fun aCaregiversPrescription_saysWhoAddedIt_andWhetherItIsConfirmed_toThePatientAndOthers() {
    // The patient, then Marc seeing what Sam added: not grouped as his, but must not look confirmed
    val pending = chemo.addedBy("sam")
    val confirmed = nausea.addedBy("sam", PrescriptionConfirmation.CONFIRMED)
    val notConfirmed = context.getString(R.string.added_by_not_confirmed, "Sam")
    setContent(loaded.copy(prescriptions = listOf(pending, fever, confirmed)))
    composeTestRule.assertTextInside(notConfirmed, C.Tag.prescriptionsItem(pending.id))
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

    show(filled.copy(prescriptions = listOf(pending), caregiverUid = "marc"), "Anne")
    composeTestRule.assertTextInside(notConfirmed, C.Tag.prescriptionsItem(pending.id))
  }

  @Test
  fun toReview_showsItsDatePrescriberEveryMedicationAndWhoAddedIt() {
    val pending = chemo.addedBy("sam")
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
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun prescriptionNotConfirmed_isFullyVisibleInLandscape() {
    val pending = chemo.addedBy("sam")
    setContent(loaded.copy(prescriptions = listOf(pending)))
    composeTestRule
        .onNodeWithTag(C.Tag.prescriptionsItem(pending.id))
        .performScrollTo()
        .assertIsFullyVisible()
  }

  @Test
  // Draws real pixels, so the colors can be read
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  fun cardsAndChips_showWhatRunsEndedOrIsToReview_inTheirColors_inBothThemes() {
    lateinit var scheme: ColorScheme
    lateinit var lake: LakeColors
    lateinit var type: Typography
    var dark by mutableStateOf(false)
    val toReview = prescription("review", "2026-09-28", "Aprepitant").addedBy("sam")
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
    fun cardColor(id: String) = card(id).colorAt(6.dp, middleOf(id))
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
      assertSameColor("$where: active card", lake.stone.card, cardColor("chemo"))
      assertSameColor("$where: completed card", lake.stone.page, cardColor("nausea"))
      composeTestRule
          .onNodeWithText("Dr. Dubois", useUnmergedTree = true)
          .assertTextStyle(type.titleMedium, scheme.onSurfaceVariant)
      // The one to review stands out: dawn container inside a secondary border
      assertSameColor("$where: to review", scheme.secondaryContainer, cardColor("review"))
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
    composeTestRule.setContent {
      OncompanionTheme(darkTheme = false) {
        scheme = MaterialTheme.colorScheme
        lake = MaterialTheme.lakeColors
        PrescriptionsContent(
            uiState = addedByYou,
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

  // ----- Caregiver mode -----

  @Test
  fun caregiver_isShownThePatientsList_neverTheirOwn_withoutScanOrAdd() {
    // "Anne's prescriptions", and nothing tells the caregiver to add one
    val cases =
        listOf(
            filled.copy(canAdd = false) to null,
            loaded.copy(canAdd = false) to "When Anne saves a prescription, it will appear here.",
            failed.copy(canAdd = false) to "Couldn't load Anne's prescriptions",
        )
    setContent(cases.first().first, caregiverOf = "Anne")

    for ((state, message) in cases) {
      show(state)
      composeTestRule.onNodeWithText("Anne's prescriptions").assertIsDisplayed()
      message?.let { composeTestRule.onNodeWithText(it).assertIsDisplayed() }
      for (patientText in
          listOf(
              R.string.prescriptions_list_title,
              R.string.prescriptions_empty_hint,
              R.string.prescriptions_error_title,
          )) {
        composeTestRule.onNodeWithText(context.getString(patientText)).assertDoesNotExist()
      }
      addButtons.forEach { composeTestRule.onNodeWithTag(it).assertDoesNotExist() }
    }
    show(filled.copy(canAdd = false))
    composeTestRule.onNodeWithTag(C.Tag.prescriptions_list).assertIsDisplayed()
  }

  @Test
  fun caregiver_prescriptionsNotShared_saysSo_insteadOfAnEmptyList() {
    setContent(loaded.copy(load = PrescriptionsLoad.NOT_SHARED, canAdd = false), "Anne")

    composeTestRule.onNodeWithText("Anne doesn't share Prescriptions with you").assertIsDisplayed()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun caregiver_prescriptionsNotShared_isFullyVisibleInLandscape() {
    setContent(loaded.copy(load = PrescriptionsLoad.NOT_SHARED, canAdd = false), "Anne")

    composeTestRule.onNodeWithTag(C.Tag.not_shared).assertIsFullyVisible()
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun caregiver_longList_endsWithoutTheButtonsSpace() {
    setContent(loaded.copy(prescriptions = many(30), canAdd = false), "Anne")

    composeTestRule
        .onNodeWithTag(C.Tag.prescriptions_list)
        .performScrollToNode(hasTestTag(C.Tag.prescriptionsItem("p30")))

    // Without the buttons, no room is kept for them under the last prescription
    val gap =
        boundsOf(C.Tag.prescriptions_list).bottom - boundsOf(C.Tag.prescriptionsItem("p30")).bottom
    assertTrue("gap $gap", gap < px(24))
  }
}
