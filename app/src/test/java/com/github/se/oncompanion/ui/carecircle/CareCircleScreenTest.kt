// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.carecircle

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.navigation.NavHostController
import androidx.navigation.testing.TestNavHostController
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CareCircleInvite
import com.github.se.oncompanion.model.carecircle.CareCircleMember
import com.github.se.oncompanion.model.carecircle.CareCircleMemberDetails
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.FakeCareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.FakeCareCircleRepository
import com.github.se.oncompanion.model.carecircle.Relationship
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.LANDSCAPE_PHONE
import com.github.se.oncompanion.ui.SMALL_PHONE
import com.github.se.oncompanion.ui.assertIsFullyVisible
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.common.LakeButtonDefaults
import com.github.se.oncompanion.ui.navigation.NavigationActions
import com.github.se.oncompanion.ui.navigation.Screen
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Tests of [CareCircleScreen]. */
@RunWith(AndroidJUnit4::class)
class CareCircleScreenTest {

  @get:Rule val composeTestRule = createComposeRule()

  private val context: Context = ApplicationProvider.getApplicationContext()

  private val sophie =
      CareCircleMember(
          uid = "sophie",
          firstName = "Sophie",
          familyName = "Dubois",
          relationship = Relationship.WIFE,
          permissions = CarePermission.entries.toSet(),
      )
  private val marc =
      CareCircleMember(
          uid = "marc",
          firstName = "Marc",
          familyName = "Dubois",
          relationship = Relationship.SON,
          permissions = setOf(CarePermission.PLANNING, CarePermission.EVENTS),
      )
  private val laura =
      CareCircleMember(
          uid = "laura",
          firstName = "Laura",
          familyName = "Petit",
          relationship = Relationship.HOME_NURSE,
          permissions = setOf(CarePermission.SYMPTOMS, CarePermission.PLANNING),
      )

  private val julie =
      CareCircleInvite(
          inviteCode = "JJJJJ23456",
          ownerUid = "owner",
          ownerFirstName = "Anne",
          details =
              CareCircleMemberDetails(
                  firstName = "Julie",
                  familyName = "Martin",
                  relationship = Relationship.DAUGHTER,
                  permissions = setOf(CarePermission.PLANNING, CarePermission.SYMPTOMS),
              ),
      )
  private val bruno =
      CareCircleInvite(
          inviteCode = "BBBBB23456",
          ownerUid = "owner",
          ownerFirstName = "Anne",
          details =
              CareCircleMemberDetails(firstName = "Bruno", relationship = Relationship.FRIEND),
      )

  /** The circle with [joined] members and [pending] invitations that haven't expired. */
  private fun circle(
      joined: List<CareCircleMember> = emptyList(),
      pending: List<CareCircleInvite> = emptyList(),
  ) =
      CareCircleUiState.CareCircleMembers(
          joined = joined.map { CareCircleEntry.Joined(it) },
          pending = pending.map { CareCircleEntry.Pending(it, expired = false) },
      )

  /** Records the clicks of [CareCircleContent]. */
  private class Events {
    var backClicks = 0
    var addClicks = 0
    var retryClicks = 0
    val memberClicks = mutableListOf<CareCircleMember>()
    val inviteClicks = mutableListOf<CareCircleInvite>()
  }

  private fun setContent(uiState: CareCircleUiState): Events {
    val events = Events()
    composeTestRule.setContent {
      CareCircleContent(
          uiState = uiState,
          onBack = { events.backClicks++ },
          onMemberClick = { events.memberClicks += it },
          onInviteClick = { events.inviteClicks += it },
          onAddMember = { events.addClicks++ },
          onRetry = { events.retryClicks++ },
      )
    }
    return events
  }

  private fun string(id: Int, vararg args: Any) = context.getString(id, *args)

  // ---- every state ----

  @Test
  fun everyState_showsTheTitleAndABackButton() {
    val events = setContent(CareCircleUiState.Loading)
    composeTestRule.onNodeWithTag(C.Tag.care_circle_screen).assertIsDisplayed()
    composeTestRule.onNodeWithText(string(R.string.care_circle_title)).assertIsDisplayed()
    composeTestRule
        .onNode(
            hasTestTag(C.Tag.care_circle_back_button) and
                hasContentDescription(string(R.string.care_circle_back))
        )
        .assertIsDisplayed()
        .performClick()
    composeTestRule.runOnIdle { assertEquals(1, events.backClicks) }
  }

  // ---- loading ----

  @Test
  fun loading_showsOnlyTheProgressIndicator() {
    setContent(CareCircleUiState.Loading)
    composeTestRule.onNodeWithTag(C.Tag.care_circle_loading).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_member_list).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_empty).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_error).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_add_member_fab).assertDoesNotExist()
  }

  // ---- empty ----

  @Test
  fun empty_explainsTheCircleAndOffersToAddAMember() {
    val events = setContent(CareCircleUiState.Empty)
    composeTestRule.onNodeWithText(string(R.string.care_circle_intro)).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_empty).assertIsDisplayed()
    composeTestRule.onNodeWithText(string(R.string.care_circle_empty_title)).assertIsDisplayed()
    composeTestRule.onNodeWithText(string(R.string.care_circle_empty_body)).assertIsDisplayed()
    // A single add button: the FAB is hidden while the circle is empty
    composeTestRule.onNodeWithTag(C.Tag.care_circle_add_member_fab).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_loading).assertDoesNotExist()

    composeTestRule
        .onNode(
            hasTestTag(C.Tag.care_circle_empty_add_button) and
                hasText(string(R.string.care_circle_empty_add_member))
        )
        .assertIsDisplayed()
        .performClick()
    composeTestRule.runOnIdle { assertEquals(1, events.addClicks) }
  }

  // ---- error ----

  @Test
  fun error_showsAMessageAndRetries() {
    val events = setContent(CareCircleUiState.Error)
    composeTestRule.onNodeWithTag(C.Tag.care_circle_error).assertIsDisplayed()
    composeTestRule.onNodeWithText(string(R.string.care_circle_error)).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_member_list).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_add_member_fab).assertDoesNotExist()

    composeTestRule
        .onNode(
            hasTestTag(C.Tag.care_circle_retry_button) and
                hasText(string(R.string.care_circle_retry))
        )
        .performClick()
    composeTestRule.runOnIdle { assertEquals(1, events.retryClicks) }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun error_retryIsFullyVisibleInLandscape() {
    composeTestRule.setContent {
      OncompanionTheme { CareCircleContent(CareCircleUiState.Error, {}, {}, {}, {}, {}) }
    }

    composeTestRule
        .onNodeWithTag(C.Tag.care_circle_retry_button)
        .assertHeightIsAtLeast(LakeButtonDefaults.MinHeight)
        .assertIsFullyVisible()
  }

  // ---- members ----

  @Test
  fun members_showsIntroCountAndEveryMember() {
    setContent(circle(listOf(laura, marc, sophie)))
    composeTestRule.onNodeWithText(string(R.string.care_circle_intro)).assertIsDisplayed()
    composeTestRule
        .onNode(
            hasTestTag(C.Tag.care_circle_members_count) and
                hasText(string(R.string.care_circle_members_count, 3))
        )
        .assertIsDisplayed()
    listOf(laura, marc, sophie).forEach { member ->
      composeTestRule
          .onNodeWithTag(C.Tag.careCircleMember(member.uid))
          .assertIsDisplayed()
          .assertHasClickAction()
      composeTestRule.onNodeWithText(member.fullName).assertIsDisplayed()
    }
    composeTestRule.onNodeWithTag(C.Tag.care_circle_empty).assertDoesNotExist()
    // Nobody is waiting to join, so there is no pending section
    composeTestRule.onNodeWithTag(C.Tag.care_circle_pending_section).assertDoesNotExist()
  }

  @Test
  fun members_showRelationshipAndAccessSummary_likeTheMockup() {
    setContent(circle(listOf(laura, marc, sophie)))
    composeTestRule.onNodeWithText("Wife · Full access").assertIsDisplayed()
    composeTestRule.onNodeWithText("Son · Planning & events").assertIsDisplayed()
    composeTestRule.onNodeWithText("Home nurse · Planning & symptoms").assertIsDisplayed()
  }

  @Test
  fun members_showTheirInitial() {
    setContent(circle(listOf(sophie)))
    composeTestRule.onNodeWithText("S").assertIsDisplayed()
  }

  @Test
  fun clickingAMember_reportsIt() {
    val events = setContent(circle(listOf(marc, sophie)))
    composeTestRule.onNodeWithTag(C.Tag.careCircleMember(sophie.uid)).performClick()
    composeTestRule.runOnIdle { assertEquals(listOf(sophie), events.memberClicks) }
  }

  @Test
  fun members_fabAddsAMember() {
    val events = setContent(circle(listOf(sophie)))
    // The FAB clears its label's semantics, so the label is only in the unmerged tree
    composeTestRule
        .onNode(
            hasText(string(R.string.care_circle_add_member)) and
                hasAnyAncestor(hasTestTag(C.Tag.care_circle_add_member_fab)),
            useUnmergedTree = true,
        )
        .assertExists()
    composeTestRule
        .onNodeWithTag(C.Tag.care_circle_add_member_fab)
        .assertIsDisplayed()
        .performClick()
    composeTestRule.runOnIdle { assertEquals(1, events.addClicks) }
  }

  @Test
  fun longCircle_lastMemberCanBeScrolledTo() {
    val members =
        (1..20).map { CareCircleMember(uid = "m$it", firstName = "Member", familyName = "$it") }
    setContent(circle(members))
    composeTestRule
        .onNodeWithTag(C.Tag.care_circle_member_list)
        .performScrollToNode(hasTestTag(C.Tag.careCircleMember("m20")))
    composeTestRule.onNodeWithTag(C.Tag.careCircleMember("m20")).assertIsDisplayed()
  }

  // ---- pending invitations ----

  @Test
  fun membersAndInvites_areShownInTwoSections_andTheMembersCountExcludesInvites() {
    setContent(circle(joined = listOf(marc, sophie), pending = listOf(bruno, julie)))
    composeTestRule
        .onNode(
            hasTestTag(C.Tag.care_circle_members_count) and
                hasText(string(R.string.care_circle_members_count, 2))
        )
        .assertIsDisplayed()
    composeTestRule
        .onNodeWithTag(C.Tag.care_circle_member_list)
        .performScrollToNode(hasTestTag(C.Tag.careCircleInvite(julie.inviteCode)))
    composeTestRule
        .onNode(
            hasTestTag(C.Tag.care_circle_pending_section) and
                hasText(string(R.string.care_circle_pending_count, 2))
        )
        .assertIsDisplayed()
    listOf(bruno, julie).forEach { invite ->
      composeTestRule.onNodeWithTag(C.Tag.careCircleInvite(invite.inviteCode)).assertIsDisplayed()
      composeTestRule.onNodeWithText(invite.details.fullName).assertIsDisplayed()
    }
  }

  @Test
  fun invitesOnly_showOnlyThePendingSection() {
    setContent(circle(pending = listOf(julie)))
    composeTestRule.onNodeWithTag(C.Tag.care_circle_members_count).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_empty).assertDoesNotExist()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_pending_section).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.careCircleInvite(julie.inviteCode)).assertIsDisplayed()
    // Someone was invited, so the circle isn't empty: adding more goes through the FAB
    composeTestRule.onNodeWithTag(C.Tag.care_circle_add_member_fab).assertIsDisplayed()
  }

  @Test
  fun pendingInvite_saysItIsPending_withWhatThePersonWillSee() {
    setContent(circle(pending = listOf(julie)))
    composeTestRule.onNodeWithText("Invitation pending · Planning & symptoms").assertIsDisplayed()
    composeTestRule
        .onNode(
            hasTestTag(C.Tag.care_circle_pending_label) and
                hasAnyAncestor(hasTestTag(C.Tag.careCircleInvite(julie.inviteCode))),
            // The row merges its children, so the label is only in the unmerged tree
            useUnmergedTree = true,
        )
        .assertIsDisplayed()
    composeTestRule.onNodeWithText(string(R.string.care_circle_pending_label)).assertIsDisplayed()
    composeTestRule.onNodeWithText("J").assertIsDisplayed()
  }

  @Test
  fun expiredInvite_saysItExpired() {
    setContent(
        CareCircleUiState.CareCircleMembers(
            joined = emptyList(),
            pending = listOf(CareCircleEntry.Pending(julie, expired = true)),
        )
    )
    composeTestRule.onNodeWithText(string(R.string.care_circle_invite_expired)).assertIsDisplayed()
    composeTestRule
        .onNodeWithText(string(R.string.care_circle_invite_pending), substring = true)
        .assertDoesNotExist()
  }

  @Test
  fun inviteNotOnTheServerYet_saysWaitingToSync() {
    setContent(circle(pending = listOf(julie.copy(createdAt = null, isSynced = false))))
    composeTestRule
        .onNodeWithText(string(R.string.care_circle_invite_not_synced))
        .assertIsDisplayed()
    composeTestRule
        .onNodeWithText(string(R.string.care_circle_invite_pending), substring = true)
        .assertDoesNotExist()
  }

  @Test
  fun everyInvite_hasAPendingLabel() {
    setContent(circle(pending = listOf(bruno, julie)))
    composeTestRule
        .onAllNodesWithTag(C.Tag.care_circle_pending_label, useUnmergedTree = true)
        .assertCountEquals(2)
  }

  @Test
  fun clickingAnInvite_opensIt_notAMember() {
    val events = setContent(circle(joined = listOf(sophie), pending = listOf(julie)))
    composeTestRule.onNodeWithTag(C.Tag.careCircleMember(sophie.uid)).assertHasClickAction()
    composeTestRule
        .onNodeWithTag(C.Tag.careCircleInvite(julie.inviteCode))
        .assertHasClickAction()
        .performClick()
    composeTestRule.runOnIdle {
      assertEquals(listOf(julie), events.inviteClicks)
      assertEquals(emptyList<CareCircleMember>(), events.memberClicks)
    }
  }

  // ---- access summary and labels ----

  @Test
  fun accessSummary_coversEveryNumberOfPermissions() {
    val cases =
        mapOf(
            emptySet<CarePermission>() to "No access",
            setOf(CarePermission.EVENTS) to "Events",
            setOf(CarePermission.EVENTS, CarePermission.PLANNING) to "Planning & events",
            setOf(CarePermission.PRESCRIPTIONS, CarePermission.EVENTS, CarePermission.PLANNING) to
                "Planning, events & prescriptions",
            CarePermission.entries.toSet() to "Full access",
        )
    val results = mutableMapOf<Set<CarePermission>, String>()
    composeTestRule.setContent {
      cases.keys.forEach { permissions -> results[permissions] = accessSummary(permissions) }
    }
    composeTestRule.runOnIdle { assertEquals(cases, results) }
  }

  @Test
  fun everyRelationshipAndPermission_hasALabel() {
    Relationship.entries.forEach { assert(context.getString(it.label).isNotBlank()) }
    CarePermission.entries.forEach { assert(context.getString(it.label).isNotBlank()) }
    assertEquals("Home nurse", context.getString(Relationship.HOME_NURSE.label))
    assertEquals("Prescriptions", context.getString(CarePermission.PRESCRIPTIONS.label))
  }

  // ---- screen wired to its ViewModel ----

  /** Records navigation instead of navigating. */
  private class RecordingNavigationActions(navController: NavHostController) :
      NavigationActions(navController) {
    var backCalls = 0
    val navigatedTo = mutableListOf<String>()

    override fun goBack() {
      backCalls++
    }

    override fun navigateTo(screen: String) {
      navigatedTo += screen
    }
  }

  private fun setScreen(
      members: List<CareCircleMember>,
      invites: List<CareCircleInvite> = emptyList(),
  ): RecordingNavigationActions {
    val repository = FakeCareCircleRepository()
    val inviteRepository = FakeCareCircleInviteRepository()
    val auth = FakeAuthRepository(onSignIn = { AuthUser(uid = "owner") })
    runBlocking { auth.signInWithGoogle("token") }
    repository.setMembers("owner", members)
    inviteRepository.setInvites(invites)
    val viewModel = CareCircleViewModel(repository, inviteRepository, auth)
    lateinit var navigationActions: RecordingNavigationActions
    composeTestRule.setContent {
      navigationActions = RecordingNavigationActions(TestNavHostController(LocalContext.current))
      CareCircleScreen(navigationActions = navigationActions, viewModel = viewModel)
    }
    return navigationActions
  }

  @Test
  fun screen_showsTheViewModelsMembers_andBackGoesBack() {
    val navigationActions = setScreen(listOf(sophie))
    composeTestRule.onNodeWithTag(C.Tag.careCircleMember(sophie.uid)).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.care_circle_back_button).performClick()
    composeTestRule.runOnIdle { assertEquals(1, navigationActions.backCalls) }
  }

  @Test
  fun screen_showsTheViewModelsInvitesAsPending() {
    setScreen(listOf(sophie), invites = listOf(julie))
    composeTestRule.onNodeWithTag(C.Tag.careCircleMember(sophie.uid)).assertIsDisplayed()
    composeTestRule.onNodeWithTag(C.Tag.careCircleInvite(julie.inviteCode)).assertIsDisplayed()
    composeTestRule
        .onNodeWithText(string(R.string.care_circle_members_count, 1))
        .assertIsDisplayed()
    composeTestRule
        .onNodeWithText(string(R.string.care_circle_pending_count, 1))
        .assertIsDisplayed()
  }

  @Test
  fun screen_clickingAMember_opensTheirDetails() {
    val navigationActions = setScreen(listOf(marc, sophie))
    composeTestRule.onNodeWithTag(C.Tag.careCircleMember(sophie.uid)).performClick()
    composeTestRule.runOnIdle {
      assertEquals(listOf("care_circle_member/sophie"), navigationActions.navigatedTo)
    }
  }

  @Test
  fun screen_clickingAnInvite_opensItsInviteCode() {
    val navigationActions = setScreen(listOf(sophie), invites = listOf(julie))
    composeTestRule.onNodeWithTag(C.Tag.careCircleInvite(julie.inviteCode)).performClick()
    composeTestRule.runOnIdle {
      assertEquals(listOf("care_circle_invite/JJJJJ23456"), navigationActions.navigatedTo)
    }
  }

  @Test
  fun screen_addingAMember_opensTheForm() {
    val navigationActions = setScreen(listOf(sophie))
    composeTestRule.onNodeWithTag(C.Tag.care_circle_add_member_fab).performClick()
    composeTestRule.runOnIdle {
      assertEquals(listOf(Screen.CARE_CIRCLE_ADD), navigationActions.navigatedTo)
    }
  }

  @Test
  fun screen_emptyCircle_addButtonOpensTheForm() {
    val navigationActions = setScreen(emptyList())
    composeTestRule.onNodeWithTag(C.Tag.care_circle_empty_add_button).performClick()
    composeTestRule.runOnIdle {
      assertEquals(listOf(Screen.CARE_CIRCLE_ADD), navigationActions.navigatedTo)
    }
  }

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "fr-rFR-" + SMALL_PHONE, fontScale = 2f)
  fun largestTextFrenchPortrait_keepsCircleActionsReadable() = largeTextCircle()

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = "fr-rFR-" + SMALL_PHONE, fontScale = 2f)
  fun wrappedAddAction_keepsLastInvitationClear() = largeTextCircle(wrappedAction = true)

  @Test
  @GraphicsMode(GraphicsMode.Mode.NATIVE)
  @Config(qualifiers = LANDSCAPE_PHONE, fontScale = 2f)
  fun largestTextLandscape_keepsCircleActionsReadable() = largeTextCircle()

  private fun largeTextCircle(wrappedAction: Boolean = false) {
    var state by mutableStateOf<CareCircleUiState>(CareCircleUiState.Loading)
    var clicks = 0
    composeTestRule.setContent {
      OncompanionTheme {
        CareCircleContent(
            state,
            {},
            { clicks++ },
            { clicks++ },
            { clicks++ },
            { clicks++ },
            addMemberLabel =
                if (wrappedAction)
                    "Add a member to this care circle and share appointments and updates"
                else string(R.string.care_circle_add_member),
        )
      }
    }
    composeTestRule.assertReadable(C.Tag.care_circle_back_button)
    val cases =
        listOf(
            CareCircleUiState.Empty to C.Tag.care_circle_empty_add_button,
            CareCircleUiState.Error to C.Tag.care_circle_retry_button,
            circle(joined = listOf(sophie), pending = listOf(julie)) to
                C.Tag.care_circle_add_member_fab,
        )
    for ((next, action) in cases) {
      composeTestRule.runOnIdle { state = next }
      if (next !is CareCircleUiState.CareCircleMembers)
          composeTestRule.onNodeWithTag(action).revealForLargeText()
      composeTestRule.assertReadable(action)
      composeTestRule.onNodeWithTag(action).performClick()
    }
    for (tag in
        listOf(C.Tag.careCircleMember(sophie.uid), C.Tag.careCircleInvite(julie.inviteCode))) {
      composeTestRule
          .onNodeWithTag(C.Tag.care_circle_member_list)
          .performScrollToNode(hasTestTag(tag))
      composeTestRule.assertReadable(tag)
      composeTestRule.onNodeWithTag(tag).performClick()
    }
    composeTestRule.onNodeWithTag(C.Tag.care_circle_member_list).performScrollToIndex(4)
    composeTestRule.onNodeWithTag(C.Tag.care_circle_member_list).performSemanticsAction(
        SemanticsActions.ScrollBy
    ) {
      it(0f, 10000f)
    }
    val last =
        composeTestRule
            .onNodeWithTag(C.Tag.careCircleInvite(julie.inviteCode))
            .fetchSemanticsNode()
            .boundsInRoot
    val action =
        composeTestRule
            .onNodeWithTag(C.Tag.care_circle_add_member_fab)
            .fetchSemanticsNode()
            .boundsInRoot
    if (wrappedAction) {
      val heightDp = action.height / context.resources.displayMetrics.density
      assertTrue("The action must grow beyond the old 88 dp spacing", heightDp > 88f)
    }
    assertTrue(
        "Add covers the last invitation: last=$last action=$action",
        last.bottom <= action.top,
    )
    composeTestRule.runOnIdle { assertEquals(5, clicks) }
  }
}
