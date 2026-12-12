// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.carecircle

import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CareCircleInvite
import com.github.se.oncompanion.model.carecircle.CareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.CareCircleMember
import com.github.se.oncompanion.model.carecircle.CareCircleMemberDetails
import com.github.se.oncompanion.model.carecircle.CareCircleRepository
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.EmailAlreadyInCircle
import com.github.se.oncompanion.model.carecircle.FakeCareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.FakeCareCircleRepository
import com.github.se.oncompanion.model.carecircle.Relationship
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.model.user.FakeUserProfileRepository
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.model.user.UserProfile
import com.github.se.oncompanion.model.user.UserProfileRepository
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.common.SavePhase
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Tests of [CareCircleMemberFormViewModel]. */
@OptIn(ExperimentalCoroutinesApi::class)
class CareCircleMemberFormViewModelTest {

  private val dispatcher = StandardTestDispatcher()
  private val ownerUid = "uid-owner"
  private val now = Instant.parse("2026-11-04T10:00:00Z")

  /** How far the phone's clock jumped ahead, e.g. while it slept and no timer ran. */
  private var clockJump = Duration.ZERO

  /** [now] when each test starts, then moving with the test's virtual time and [clockJump]. */
  private val clock =
      object : Clock() {
        override fun instant(): Instant =
            now.plusMillis(dispatcher.scheduler.currentTime).plus(clockJump)

        override fun getZone(): ZoneId = ZoneOffset.UTC

        override fun withZone(zone: ZoneId?): Clock = this
      }

  private val marc =
      CareCircleMember(
          uid = "marc",
          firstName = "Marc",
          familyName = "Dubois",
          relationship = Relationship.SON,
          permissions = setOf(CarePermission.PLANNING, CarePermission.EVENTS),
          email = "marc.dubois@email.com",
      )

  private val invites = FakeCareCircleInviteRepository().apply { nextInviteCode = { "K7M2PQ9XRT" } }
  private val profiles =
      FakeUserProfileRepository().apply {
        seed(UserProfile(uid = ownerUid, role = Role.PATIENT, firstName = "Anne"))
      }
  private val auth = FakeAuthRepository(onSignIn = { AuthUser(uid = ownerUid) })
  private val circle = FakeCareCircleRepository().apply { setMembers(ownerUid, listOf(marc)) }

  /** The warnings for Paul's invitation, from [inviteFor]. */
  private val paulPending = EmailAlreadyInCircle.PendingInvite("Paul", "INVITEPAUL")
  private val paulExpired = EmailAlreadyInCircle.ExpiredInvite("Paul", "INVITEPAUL")

  @Before
  fun setUp() {
    Dispatchers.setMain(dispatcher)
    runBlocking { auth.signInWithGoogle("token") }
  }

  @After
  fun tearDown() {
    SessionAccess.reopen()
    Dispatchers.resetMain()
  }

  /** The add form, wired to the fakes and the test's clock. */
  private fun viewModel(
      authRepository: AuthRepository = auth,
      inviteRepository: CareCircleInviteRepository = invites,
      profileRepository: UserProfileRepository = profiles,
      careCircleRepository: CareCircleRepository = circle,
  ) =
      CareCircleMemberFormViewModel(
          inviteRepository,
          profileRepository,
          authRepository,
          careCircleRepository,
          clock = clock,
      )

  /** The edit form of [memberUid], on the phone's own clock: editing never compares emails. */
  private fun editViewModel(memberUid: String = marc.uid, authRepository: AuthRepository = auth) =
      CareCircleMemberFormViewModel(invites, profiles, authRepository, circle, memberUid)

  /** Marc, seeing, adding to, and editing and deleting in [sections]. */
  private fun marcIn(sections: Set<CarePermission>) =
      marc.copy(permissions = sections, canAdd = sections, canEditAndDelete = sections)

  /** Fills in a complete form: Julie Martin, daughter, julie@example.com. */
  private fun CareCircleMemberFormViewModel.fill() {
    onFirstNameChange("Julie")
    onFamilyNameChange("Martin")
    onRelationshipChange(Relationship.DAUGHTER)
    onEmailChange("julie@example.com")
  }

  private fun TestScope.saved(viewModel: CareCircleMemberFormViewModel) {
    viewModel.save()
    advanceUntilIdle()
  }

  private fun inviteFor(
      email: String?,
      firstName: String = "Paul",
      inviteCode: String = "INVITEPAUL",
      createdAt: Instant? = now,
  ) =
      CareCircleInvite(
          inviteCode = inviteCode,
          ownerUid = ownerUid,
          ownerFirstName = "Anne",
          details = CareCircleMemberDetails(firstName = firstName),
          email = email,
          createdAt = createdAt,
      )

  /**
   * The add form once it has read the circle. Not [advanceUntilIdle]: that would also run the
   * expiry timer, days ahead.
   */
  private fun TestScope.loadedViewModel() = viewModel().also { runCurrent() }

  /** Types [email], then lets the form compare it with the circle. */
  private fun TestScope.typeEmail(viewModel: CareCircleMemberFormViewModel, email: String) {
    viewModel.onEmailChange(email)
    runCurrent()
  }

  @Test
  fun newForm_isEmpty_withEveryAccessOff_andCantBeSaved() {
    val state = viewModel().uiState.value
    assertEquals(CareCircleMemberFormUiState(), state)
    assertTrue(state.permissions.isEmpty())
    assertTrue(state.canAdd.isEmpty())
    assertNull(state.relationship)
    assertFalse(state.firstNameTouched)
    assertFalse(state.canSave)
  }

  @Test
  fun canSave_needsBothAFirstNameAndARelationship_andAFirstNameIsTouchedOnceChanged() {
    val viewModel = viewModel()
    viewModel.onFirstNameChange("Julie")
    assertTrue(viewModel.uiState.value.missingRelationship)
    assertFalse(viewModel.uiState.value.canSave)

    // Erased, it still counts as touched, so the field shows its error
    viewModel.onFirstNameChange("")
    assertTrue(viewModel.uiState.value.firstNameTouched)
    viewModel.onFirstNameChange("  ")
    viewModel.onRelationshipChange(Relationship.OTHER)
    assertTrue(viewModel.uiState.value.firstNameTouched)
    assertTrue(viewModel.uiState.value.missingFirstName)
    assertFalse(viewModel.uiState.value.canSave)

    viewModel.onFirstNameChange("Julie")
    assertTrue(viewModel.uiState.value.canSave)
  }

  @Test
  fun invalidEmail_blocksSaving_andAnEmptyEmailDoesNot() {
    val viewModel = viewModel()
    viewModel.fill()
    viewModel.onEmailChange("julie@")
    assertTrue(viewModel.uiState.value.invalidEmail)
    assertFalse(viewModel.uiState.value.canSave)

    viewModel.onEmailChange("")
    assertFalse(viewModel.uiState.value.invalidEmail)
    assertTrue(viewModel.uiState.value.canSave)
  }

  @Test
  fun namesAndEmail_areCutToWhatTheServerAccepts() {
    val viewModel = viewModel()
    viewModel.onFirstNameChange("a".repeat(60))
    viewModel.onFamilyNameChange("b".repeat(60))
    viewModel.onEmailChange("c".repeat(300))
    val state = viewModel.uiState.value
    assertEquals(CareCircleMemberDetails.MAX_NAME_LENGTH, state.firstName.length)
    assertEquals(CareCircleMemberDetails.MAX_NAME_LENGTH, state.familyName.length)
    assertEquals(CareCircleInvite.MAX_EMAIL_LENGTH, state.email.length)
  }

  @Test
  fun permissions_turnOnAndOff() {
    val viewModel = viewModel()
    viewModel.onPermissionChange(CarePermission.PLANNING, true)
    viewModel.onPermissionChange(CarePermission.SYMPTOMS, true)
    viewModel.onPermissionChange(CarePermission.PLANNING, false)
    assertEquals(setOf(CarePermission.SYMPTOMS), viewModel.uiState.value.permissions)
  }

  @Test
  fun addingToASection_needsSeeingIt() {
    val viewModel = viewModel()
    viewModel.onCanAddChange(CarePermission.SYMPTOMS, true)
    assertTrue(viewModel.uiState.value.canAdd.isEmpty())

    viewModel.onPermissionChange(CarePermission.SYMPTOMS, true)
    viewModel.onCanAddChange(CarePermission.SYMPTOMS, true)
    assertEquals(setOf(CarePermission.SYMPTOMS), viewModel.uiState.value.canAdd)

    viewModel.onCanAddChange(CarePermission.SYMPTOMS, false)
    assertTrue(viewModel.uiState.value.canAdd.isEmpty())
  }

  @Test
  fun hidingASection_alsoStopsAddingToIt_andOnlyToIt() {
    val viewModel = viewModel()
    viewModel.onPermissionChange(CarePermission.SYMPTOMS, true)
    viewModel.onPermissionChange(CarePermission.PLANNING, true)
    viewModel.onCanAddChange(CarePermission.SYMPTOMS, true)
    viewModel.onCanAddChange(CarePermission.PLANNING, true)

    viewModel.onPermissionChange(CarePermission.PLANNING, false)
    assertEquals(setOf(CarePermission.SYMPTOMS), viewModel.uiState.value.canAdd)

    viewModel.onPermissionChange(CarePermission.SYMPTOMS, false)
    assertTrue(viewModel.uiState.value.canAdd.isEmpty())
    // Seeing it again doesn't bring adding back
    viewModel.onPermissionChange(CarePermission.SYMPTOMS, true)
    assertTrue(viewModel.uiState.value.canAdd.isEmpty())
  }

  @Test
  fun save_createsTheInvite_withThePatientsFirstName_trimmedDetailsAndEmail() =
      runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.onFirstNameChange("  Julie ")
        viewModel.onFamilyNameChange(" Martin  ")
        viewModel.onRelationshipChange(Relationship.DAUGHTER)
        viewModel.onEmailChange(" julie@example.com ")
        viewModel.onPermissionChange(CarePermission.PLANNING, true)
        viewModel.onPermissionChange(CarePermission.SYMPTOMS, true)
        viewModel.onCanAddChange(CarePermission.SYMPTOMS, true)

        saved(viewModel)

        val invite = invites.created.single()
        assertEquals(ownerUid, invite.ownerUid)
        assertEquals("Anne", invite.ownerFirstName)
        assertEquals(
            CareCircleMemberDetails(
                firstName = "Julie",
                familyName = "Martin",
                relationship = Relationship.DAUGHTER,
                permissions = setOf(CarePermission.PLANNING, CarePermission.SYMPTOMS),
                canAdd = setOf(CarePermission.SYMPTOMS),
            ),
            invite.details,
        )
        assertEquals("julie@example.com", invite.email)
        val state = viewModel.uiState.value
        assertEquals(SavePhase.SAVED, state.save)
        assertEquals("K7M2PQ9XRT", state.savedInviteCode)
        assertFalse(state.saveFailed)
        assertFalse(state.canSave)

        viewModel.consumeSaved()

        assertEquals(SavePhase.EDITING, viewModel.uiState.value.save)
        assertNull(viewModel.uiState.value.savedInviteCode)
      }

  @Test
  fun save_withoutLastNameOrEmail_storesThemAsMissing() =
      runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.onFirstNameChange("Julie")
        viewModel.onFamilyNameChange("   ")
        viewModel.onRelationshipChange(Relationship.FRIEND)

        saved(viewModel)

        val invite = invites.created.single()
        assertNull(invite.details.familyName)
        assertNull(invite.email)
      }

  @Test
  fun save_whileIncomplete_doesNothing() =
      runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.onFirstNameChange("Julie")
        saved(viewModel)
        assertTrue(invites.created.isEmpty())
        assertNotEquals(SavePhase.SAVING, viewModel.uiState.value.save)
      }

  @Test
  fun doubleTap_createsOneInvite_andFieldsCantChangeWhileSaving() =
      runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.fill()
        viewModel.save()
        assertEquals(SavePhase.SAVING, viewModel.uiState.value.save)
        viewModel.save()
        viewModel.onFirstNameChange("Bruno")
        viewModel.onPermissionChange(CarePermission.EVENTS, true)
        advanceUntilIdle()
        assertEquals("Julie", invites.created.single().details.firstName)
        assertEquals("Julie", viewModel.uiState.value.firstName)
        assertTrue(viewModel.uiState.value.permissions.isEmpty())
      }

  @Test
  fun saveError_keepsTheDraft_theNextEditClearsIt_andItCanBeRetried() =
      runTest(dispatcher) {
        invites.createError = IllegalStateException("boom")
        val viewModel = viewModel()
        viewModel.fill()

        saved(viewModel)

        val state = viewModel.uiState.value
        assertTrue(state.saveFailed)
        assertEquals(SavePhase.EDITING, state.save)
        assertEquals("Julie", state.firstName)
        assertEquals(Relationship.DAUGHTER, state.relationship)
        assertTrue(state.canSave)

        viewModel.onFamilyNameChange("Dupont")
        assertFalse(viewModel.uiState.value.saveFailed)

        invites.createError = null
        saved(viewModel)
        assertEquals("Dupont", invites.created.single().details.familyName)
        assertEquals(SavePhase.SAVED, viewModel.uiState.value.save)
      }

  // Only runCurrent: no virtual time passes, so a timeout can't be what unlocks the form
  @Test
  fun anInvitationSignOutStops_unlocksTheForm_andSendsOnceStillSignedIn() =
      runTest(dispatcher) {
        var stop = true
        val stoppable =
            object : CareCircleInviteRepository by invites {
              override suspend fun createInvite(
                  ownerUid: String,
                  ownerFirstName: String,
                  details: CareCircleMemberDetails,
                  email: String?,
              ): CareCircleInvite = SessionAccess.operation {
                if (stop) awaitCancellation()
                invites.createInvite(ownerUid, ownerFirstName, details, email)
              }
            }
        val viewModel = viewModel(inviteRepository = stoppable)
        runCurrent()
        viewModel.fill()
        viewModel.save()
        runCurrent()

        SessionAccess.freeze()
        runCurrent()

        val stopped = viewModel.uiState.value
        assertEquals(SavePhase.EDITING, stopped.save)
        assertTrue(stopped.saveFailed)
        assertEquals("Julie", stopped.firstName)
        assertTrue(stopped.canSave)

        SessionAccess.resume()
        stop = false
        viewModel.save()
        runCurrent()
        assertEquals(SavePhase.SAVED, viewModel.uiState.value.save)
        assertEquals("K7M2PQ9XRT", viewModel.uiState.value.savedInviteCode)
      }

  @Test
  fun aProfileOrSignedInUserThatCantBeRead_isASaveError() =
      runTest(dispatcher) {
        val brokenUser =
            object : AuthRepository by auth {
              override val currentUser: AuthUser?
                get() = throw IllegalStateException("boom")
            }
        val cases: List<Pair<String, () -> CareCircleMemberFormViewModel>> =
            listOf(
                "missing profile" to { viewModel(profileRepository = FakeUserProfileRepository()) },
                "nobody signed in" to { viewModel(authRepository = FakeAuthRepository()) },
                "unreadable signed-in user" to { viewModel(authRepository = brokenUser) },
                // Last: it breaks the shared profiles
                "unreadable profile" to
                    {
                      profiles.getProfileError = IllegalStateException("boom")
                      viewModel()
                    },
            )
        for ((case, create) in cases) {
          val viewModel = create()
          viewModel.fill()
          saved(viewModel)
          assertTrue(case, viewModel.uiState.value.saveFailed)
          assertTrue(case, invites.created.isEmpty())
        }
      }

  @Test
  fun cachedProfile_isUsedWithoutAskingTheServer() =
      runTest(dispatcher) {
        val cachedOnly =
            object : UserProfileRepository by profiles {
              override suspend fun getCachedProfile(uid: String) =
                  UserProfile(uid = uid, role = Role.PATIENT, firstName = "Annie")

              override suspend fun getProfile(uid: String) = error("Asked the server")
            }
        val viewModel = viewModel(profileRepository = cachedOnly)
        viewModel.fill()
        saved(viewModel)
        assertEquals("Annie", invites.created.single().ownerFirstName)
      }

  // ---- inviting someone already in the circle ----
  // Who matches is tested on emailAlreadyInCircle; these tests check how the form uses it.

  @Test
  fun anEmailAlreadyInTheCircle_isRefused_andTheFormNeverWritesForIt() =
      runTest(dispatcher) {
        val expired =
            inviteFor("paul@example.com", createdAt = now.minus(CareCircleInvite.VALIDITY))
        val cases: List<Pair<() -> Unit, EmailAlreadyInCircle>> =
            listOf(
                {
                  circle.setMembers(
                      ownerUid,
                      listOf(marc.copy(firstName = "Paul", email = "paul@example.com")),
                  )
                } to EmailAlreadyInCircle.Member("Paul"),
                { invites.setInvites(listOf(inviteFor("paul@example.com"))) } to paulPending,
                // Not renewed from the form: its details may differ from what the form holds
                { invites.setInvites(listOf(expired)) } to paulExpired,
            )
        for ((setUpCircle, expected) in cases) {
          invites.setInvites(emptyList())
          circle.setMembers(ownerUid, emptyList())
          setUpCircle()
          val viewModel = loadedViewModel()
          viewModel.fill()
          typeEmail(viewModel, "paul@example.com")

          assertEquals(expected, viewModel.uiState.value.duplicate)
          assertFalse("$expected", viewModel.uiState.value.canSave)

          viewModel.save()
          runCurrent()

          assertTrue("$expected", invites.created.isEmpty())
          assertEquals("$expected", SavePhase.EDITING, viewModel.uiState.value.save)
        }
        assertEquals(expired, invites.invite(expired.inviteCode))
      }

  @Test
  fun theTypedEmail_matchesWhateverItsCaseOrSpaces() =
      runTest(dispatcher) {
        invites.setInvites(listOf(inviteFor(" Paul@EXAMPLE.com ")))
        val viewModel = loadedViewModel()
        viewModel.fill()
        for (typed in
            listOf(
                "paul@example.com",
                " paul@example.com  ",
                "PAUL@Example.COM",
                "\tPaul@example.com",
            )) {
          typeEmail(viewModel, typed)

          assertEquals(typed, paulPending, viewModel.uiState.value.duplicate)
          assertFalse(typed, viewModel.uiState.value.canSave)
        }
      }

  @Test
  fun sendTappedBeforeTheCircleIsRead_stillRefusesADuplicate() =
      runTest(dispatcher) {
        invites.setInvites(listOf(inviteFor("julie@example.com", firstName = "Julie")))
        // The circle hasn't been read yet: nothing is known to match, so Send is enabled
        val viewModel = viewModel()
        viewModel.fill()
        assertNull(viewModel.uiState.value.duplicate)
        assertTrue(viewModel.uiState.value.canSave)

        viewModel.save()
        runCurrent()

        assertTrue(invites.created.isEmpty())
        val state = viewModel.uiState.value
        assertEquals(SavePhase.EDITING, state.save)
        assertFalse(state.saveFailed)
        assertEquals(EmailAlreadyInCircle.PendingInvite("Julie", "INVITEPAUL"), state.duplicate)
      }

  @Test
  fun aCircleThatIsNeverRead_holdsUpSendForThreeSecondsAtMost() =
      runTest(dispatcher) {
        val neverRead: List<Flow<List<CareCircleMember>>> =
            listOf(flow { awaitCancellation() }, emptyFlow())
        for (members in neverRead) {
          val unread =
              object : CareCircleRepository by circle {
                override fun observeMembers(ownerUid: String) = members
              }
          val viewModel = viewModel(careCircleRepository = unread)
          viewModel.fill()
          val invitesBefore = invites.created.size

          viewModel.save()
          advanceTimeBy(2_999)
          runCurrent()
          assertEquals(SavePhase.SAVING, viewModel.uiState.value.save)
          assertEquals(invitesBefore, invites.created.size)

          advanceTimeBy(1)
          runCurrent()
          assertEquals(SavePhase.SAVED, viewModel.uiState.value.save)
          assertEquals(invitesBefore + 1, invites.created.size)
        }
      }

  @Test
  fun thePatientsOwnEmail_isRefused_onlyWhenAdding() =
      runTest(dispatcher) {
        val withEmail =
            FakeAuthRepository(onSignIn = { AuthUser(ownerUid, email = "anne@example.com") })
        withEmail.signInWithGoogle("token")
        val viewModel = viewModel(withEmail).also { runCurrent() }
        viewModel.fill()
        for (own in listOf("anne@example.com", " ANNE@Example.com ")) {
          viewModel.onEmailChange(own)

          assertTrue(own, viewModel.uiState.value.isOwnEmail)
          assertFalse(own, viewModel.uiState.value.canSave)
        }

        viewModel.save()
        runCurrent()
        assertTrue(invites.created.isEmpty())
        assertEquals(SavePhase.EDITING, viewModel.uiState.value.save)

        viewModel.onEmailChange("julie@example.com")
        assertFalse(viewModel.uiState.value.isOwnEmail)
        assertTrue(viewModel.uiState.value.canSave)

        // A member's email is theirs, even if it happens to be the same
        circle.setMembers(ownerUid, listOf(marc.copy(email = "anne@example.com")))
        val edit = editViewModel(authRepository = withEmail)
        advanceUntilIdle()
        edit.onPermissionChange(CarePermission.SYMPTOMS, true)
        assertFalse(edit.uiState.value.isOwnEmail)
        assertTrue(edit.uiState.value.canSave)
      }

  @Test
  fun someoneNew_isInvitedAsBefore() =
      runTest(dispatcher) {
        invites.setInvites(listOf(inviteFor("paul@example.com")))
        val viewModel = loadedViewModel()
        viewModel.fill()
        runCurrent()

        assertNull(viewModel.uiState.value.duplicate)
        saved(viewModel)

        assertEquals("julie@example.com", invites.created.single().email)
        assertEquals(SavePhase.SAVED, viewModel.uiState.value.save)
      }

  @Test
  fun aNewEmail_dropsTheWarningAtOnce_andLiftsTheRefusal_butTheSameEmailKeepsIt() =
      runTest(dispatcher) {
        invites.setInvites(listOf(inviteFor("paul@example.com")))
        val viewModel = loadedViewModel()
        viewModel.fill()
        typeEmail(viewModel, "paul@example.com")
        assertEquals(paulPending, viewModel.uiState.value.duplicate)
        assertFalse(viewModel.uiState.value.canSave)

        // E.g. typing past the length limit
        typeEmail(viewModel, "paul@example.com")
        assertEquals(paulPending, viewModel.uiState.value.duplicate)

        // Before the form has compared the new email with the circle
        viewModel.onEmailChange("paul@example.co")
        assertNull(viewModel.uiState.value.duplicate)

        typeEmail(viewModel, "paul.other@example.com")
        assertNull(viewModel.uiState.value.duplicate)
        assertTrue(viewModel.uiState.value.canSave)
      }

  @Test
  fun theCircleChanging_updatesTheRefusal_whileTheFormIsOpen() =
      runTest(dispatcher) {
        val viewModel = loadedViewModel()
        viewModel.fill()
        typeEmail(viewModel, "paul@example.com")
        assertTrue(viewModel.uiState.value.canSave)

        invites.setInvites(listOf(inviteFor("paul@example.com")))
        runCurrent()
        assertEquals(paulPending, viewModel.uiState.value.duplicate)
        assertFalse(viewModel.uiState.value.canSave)

        invites.setInvites(emptyList())
        runCurrent()
        assertNull(viewModel.uiState.value.duplicate)
        assertTrue(viewModel.uiState.value.canSave)
      }

  @Test
  fun anInvitationExpiringWhileTheFormIsOpen_isShownExpired_forTheEmailBeingTyped() =
      runTest(dispatcher) {
        val validFor = Duration.ofHours(1)
        val createdAt = now.minus(CareCircleInvite.VALIDITY).plus(validFor)
        invites.setInvites(listOf(inviteFor("paul@example.com", createdAt = createdAt)))
        val viewModel = loadedViewModel()
        typeEmail(viewModel, "someone.else@example.com")
        assertNull(viewModel.uiState.value.duplicate)

        typeEmail(viewModel, "paul@example.com")
        assertEquals(paulPending, viewModel.uiState.value.duplicate)

        // The timer wakes up just after the expiry
        advanceTimeBy(validFor.toMillis() + 1)
        runCurrent()
        assertEquals(paulExpired, viewModel.uiState.value.duplicate)
      }

  @Test
  fun refreshExpiry_showsAnInvitationThatExpiredWhileThePhoneSlept() =
      runTest(dispatcher) {
        invites.setInvites(listOf(inviteFor("paul@example.com")))
        val viewModel = loadedViewModel()
        typeEmail(viewModel, "paul@example.com")

        // The phone slept past the expiry: no timer ran
        clockJump = CareCircleInvite.VALIDITY
        assertEquals(paulPending, viewModel.uiState.value.duplicate)

        viewModel.refreshExpiry()
        runCurrent()

        assertEquals(paulExpired, viewModel.uiState.value.duplicate)
      }

  @Test
  fun anUnreadableList_doesntStopTheInvitation_norTheCheckAgainstTheOtherOne() =
      runTest(dispatcher) {
        // Neither list can be read: the patient can still invite
        circle.observeError = IllegalStateException("denied")
        invites.observeError = IllegalStateException("denied")
        val unreadable = loadedViewModel()
        unreadable.fill()
        saved(unreadable)
        assertEquals(SavePhase.SAVED, unreadable.uiState.value.save)

        // Only the members can't be read: the invitations are still checked
        invites.observeError = null
        invites.setInvites(listOf(inviteFor("paul@example.com")))
        val viewModel = loadedViewModel()
        typeEmail(viewModel, "paul@example.com")
        assertEquals(paulPending, viewModel.uiState.value.duplicate)
      }

  @Test
  fun theInvitationJustSaved_isNotTakenForADuplicate() =
      runTest(dispatcher) {
        val viewModel = loadedViewModel()
        viewModel.fill()

        saved(viewModel)

        assertNull(viewModel.uiState.value.duplicate)
        viewModel.consumeSaved()
        // Back from the repository after the screen left: nothing should change on the way out
        invites.setInvites(invites.created.map { it.copy(createdAt = now) })
        runCurrent()
        assertNull(viewModel.uiState.value.duplicate)
      }

  @Test
  fun aSaveFailing_checksAgainTheCircleThatChangedMeanwhile() =
      runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        invites.createGate = gate
        invites.createError = IllegalStateException("boom")
        val viewModel = loadedViewModel()
        viewModel.fill()
        viewModel.save()
        runCurrent()

        invites.setInvites(
            listOf(inviteFor("julie@example.com", firstName = "Julie", inviteCode = "INVITEJULI"))
        )
        runCurrent()
        assertNull(viewModel.uiState.value.duplicate)

        gate.complete(Unit)
        runCurrent()

        val state = viewModel.uiState.value
        assertTrue(state.saveFailed)
        assertEquals(EmailAlreadyInCircle.PendingInvite("Julie", "INVITEJULI"), state.duplicate)
        assertFalse(state.canSave)
      }

  @Test
  fun nobodySignedIn_readsNoCircle() =
      runTest(dispatcher) {
        viewModel(authRepository = FakeAuthRepository())
        advanceUntilIdle()
        assertTrue(circle.observedOwners.isEmpty())
      }

  // ---- editing a member ----

  @Test
  fun edit_neverComparesTheEmail() =
      runTest(dispatcher) {
        invites.setInvites(listOf(inviteFor(marc.email)))
        val viewModel = editViewModel()
        advanceUntilIdle()
        viewModel.onPermissionChange(CarePermission.SYMPTOMS, true)
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.duplicate)
        assertTrue(viewModel.uiState.value.canSave)
        // Only the member being edited is read, not the whole circle
        assertEquals(listOf(ownerUid), circle.observedOwners)
      }

  @Test
  fun edit_isLoadingAtFirst_thenFilledInWithTheMember() =
      runTest(dispatcher) {
        val viewModel = editViewModel()
        assertTrue(viewModel.uiState.value.isLoading)
        assertTrue(viewModel.uiState.value.isEditing)
        assertFalse(viewModel.uiState.value.canEdit)

        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertFalse(state.isLoading)
        assertEquals("Marc", state.firstName)
        assertEquals("Dubois", state.familyName)
        assertEquals(Relationship.SON, state.relationship)
        assertEquals("marc.dubois@email.com", state.email)
        assertEquals(marc.permissions, state.permissions)
        assertFalse(state.firstNameTouched)
        // Nothing changed yet
        assertTrue(state.unchanged)
        assertFalse(state.canSave)
      }

  @Test
  fun edit_memberWhoAddsAndEdits_keepsBothWhenSavingOtherChanges() =
      runTest(dispatcher) {
        val symptoms = setOf(CarePermission.SYMPTOMS)
        circle.setMembers(ownerUid, listOf(marcIn(symptoms)))
        val viewModel = editViewModel()
        advanceUntilIdle()
        assertEquals(symptoms, viewModel.uiState.value.canAdd)
        assertEquals(symptoms, viewModel.uiState.value.canEditAndDelete)
        assertTrue(viewModel.uiState.value.unchanged)

        viewModel.onFirstNameChange("Marco")
        saved(viewModel)

        val details = circle.updated.single().second
        assertEquals(symptoms, details.canAdd)
        assertEquals(symptoms, details.canEditAndDelete)
      }

  @Test
  fun edit_saveIsEnabledOnlyWhileSomethingDiffersFromTheMember() =
      runTest(dispatcher) {
        val viewModel = editViewModel()
        advanceUntilIdle()
        viewModel.save()
        advanceUntilIdle()
        assertTrue(circle.updated.isEmpty())

        viewModel.onPermissionChange(CarePermission.SYMPTOMS, true)
        assertTrue(viewModel.uiState.value.canSave)
        viewModel.onPermissionChange(CarePermission.SYMPTOMS, false)
        assertFalse(viewModel.uiState.value.canSave)

        viewModel.onFirstNameChange("Marco")
        assertTrue(viewModel.uiState.value.canSave)
        // Back to the same name, spaces aside: saving would store the same details
        viewModel.onFirstNameChange(" Marc ")
        assertFalse(viewModel.uiState.value.canSave)

        viewModel.onRelationshipChange(Relationship.FRIEND)
        assertTrue(viewModel.uiState.value.canSave)
        viewModel.onRelationshipChange(Relationship.SON)
        viewModel.onFamilyNameChange("")
        assertTrue(viewModel.uiState.value.canSave)
      }

  @Test
  fun edit_memberWithBlankOrNoLastName_isFilledInEmpty_andUnchanged() =
      runTest(dispatcher) {
        for (member in
            listOf(marc.copy(familyName = " "), marc.copy(familyName = null, email = null))) {
          circle.setMembers(ownerUid, listOf(member))
          val viewModel = editViewModel()
          advanceUntilIdle()
          val state = viewModel.uiState.value
          assertTrue("$member", state.unchanged)
          assertFalse("$member", state.canSave)
          if (member.email == null) {
            assertEquals("", state.familyName)
            assertEquals("", state.email)
          }
        }
      }

  @Test
  fun edit_laterChangesToTheMember_keepThePatientsEdits() =
      runTest(dispatcher) {
        val viewModel = editViewModel()
        advanceUntilIdle()
        viewModel.onPermissionChange(CarePermission.SYMPTOMS, true)

        circle.setMembers(
            ownerUid,
            listOf(marc.copy(firstName = "Marco", permissions = emptySet())),
        )
        advanceUntilIdle()

        assertEquals("Marc", viewModel.uiState.value.firstName)
        assertEquals(
            setOf(CarePermission.PLANNING, CarePermission.EVENTS, CarePermission.SYMPTOMS),
            viewModel.uiState.value.permissions,
        )
      }

  @Test
  fun edit_save_updatesTheMemberWithTrimmedDetails_withoutAnInvite() =
      runTest(dispatcher) {
        val viewModel = editViewModel()
        advanceUntilIdle()
        viewModel.onFirstNameChange(" Marco  ")
        viewModel.onFamilyNameChange("   ")
        viewModel.onRelationshipChange(Relationship.FRIEND)
        viewModel.onPermissionChange(CarePermission.EVENTS, false)

        saved(viewModel)

        assertEquals(
            "marc" to
                CareCircleMemberDetails(
                    firstName = "Marco",
                    familyName = null,
                    relationship = Relationship.FRIEND,
                    permissions = setOf(CarePermission.PLANNING),
                ),
            circle.updated.single(),
        )
        assertTrue(invites.created.isEmpty())
        val state = viewModel.uiState.value
        assertEquals(SavePhase.SAVED, state.save)
        assertNull(state.savedInviteCode)
        // The saved (trimmed) member coming back doesn't change the form that is leaving
        assertEquals(" Marco  ", state.firstName)
      }

  @Test
  fun edit_theAccountEmail_isNeverInvalid() =
      runTest(dispatcher) {
        circle.setMembers(ownerUid, listOf(marc.copy(email = "not an email")))
        val viewModel = editViewModel()
        advanceUntilIdle()
        assertFalse(viewModel.uiState.value.invalidEmail)
        viewModel.onPermissionChange(CarePermission.SYMPTOMS, true)
        assertTrue(viewModel.uiState.value.canSave)
      }

  @Test
  fun edit_memberNotInTheCircle_orRemovedWhileEditing_isNotFound() =
      runTest(dispatcher) {
        val viewModel = editViewModel(memberUid = "someone")
        advanceUntilIdle()
        val state = viewModel.uiState.value
        assertTrue(state.notFound)
        assertFalse(state.isLoading)
        assertFalse(state.showsForm)
        assertFalse(state.canSave)

        val removed = editViewModel()
        advanceUntilIdle()
        circle.setMembers(ownerUid, emptyList())
        advanceUntilIdle()
        assertTrue(removed.uiState.value.notFound)
      }

  @Test
  fun edit_unreadableMember_nobodySignedIn_orNoMember_isALoadError() =
      runTest(dispatcher) {
        val cases =
            listOf(
                { editViewModel(memberUid = " ") },
                { editViewModel(authRepository = FakeAuthRepository()) },
                {
                  circle.observeError = IllegalStateException("denied")
                  editViewModel()
                },
            )
        cases.forEach { create ->
          val viewModel = create()
          advanceUntilIdle()
          assertTrue(viewModel.uiState.value.loadFailed)
          assertFalse(viewModel.uiState.value.isLoading)
          assertFalse(viewModel.uiState.value.canEdit)
        }
        assertTrue(circle.updated.isEmpty())
      }

  @Test
  fun edit_fieldsCantChangeWhileLoading() =
      runTest(dispatcher) {
        val viewModel = editViewModel()
        viewModel.onFirstNameChange("Bruno")
        viewModel.save()
        advanceUntilIdle()
        assertEquals("Marc", viewModel.uiState.value.firstName)
        assertTrue(circle.updated.isEmpty())
      }

  @Test
  fun edit_saveError_keepsTheDraft() =
      runTest(dispatcher) {
        circle.updateError = IllegalStateException("boom")
        val viewModel = editViewModel()
        advanceUntilIdle()
        viewModel.onPermissionChange(CarePermission.SYMPTOMS, true)

        saved(viewModel)

        val state = viewModel.uiState.value
        assertTrue(state.saveFailed)
        assertNotEquals(SavePhase.SAVED, state.save)
        assertTrue(CarePermission.SYMPTOMS in state.permissions)
        assertTrue(state.canSave)
      }

  // ----- Editing and deleting -----

  @Test
  fun editingAndDeleting_isOnlyOfferedToAMember_whoCanAddToTheSection() =
      runTest(dispatcher) {
        // Adding someone: never, even where they can add, so an invite can't carry it
        val adding = viewModel()
        adding.onPermissionChange(CarePermission.SYMPTOMS, true)
        adding.onCanAddChange(CarePermission.SYMPTOMS, true)
        adding.onCanEditAndDeleteChange(CarePermission.SYMPTOMS, true)
        assertTrue(adding.uiState.value.canEditAndDelete.isEmpty())

        // Editing a member: only where they can add, off by default
        val editing = editViewModel()
        advanceUntilIdle()
        assertTrue(editing.uiState.value.canEditAndDelete.isEmpty())
        editing.onPermissionChange(CarePermission.SYMPTOMS, true)
        editing.onCanEditAndDeleteChange(CarePermission.SYMPTOMS, true)
        assertTrue(editing.uiState.value.canEditAndDelete.isEmpty())

        editing.onCanAddChange(CarePermission.SYMPTOMS, true)
        editing.onCanEditAndDeleteChange(CarePermission.SYMPTOMS, true)
        assertEquals(setOf(CarePermission.SYMPTOMS), editing.uiState.value.canEditAndDelete)
        editing.onCanEditAndDeleteChange(CarePermission.SYMPTOMS, false)
        assertTrue(editing.uiState.value.canEditAndDelete.isEmpty())
      }

  @Test
  fun stoppingAddingOrSharing_alsoStopsEditingAndDeleting_inThatSectionOnly() =
      runTest(dispatcher) {
        val all = CareCircleMemberDetails.ADDABLE_SECTIONS
        circle.setMembers(ownerUid, listOf(marcIn(all)))
        val viewModel = editViewModel()
        advanceUntilIdle()
        assertEquals(all, viewModel.uiState.value.canEditAndDelete)

        viewModel.onCanAddChange(CarePermission.SYMPTOMS, false)
        viewModel.onPermissionChange(CarePermission.PLANNING, false)

        val state = viewModel.uiState.value
        assertEquals(
            setOf(CarePermission.EVENTS, CarePermission.PRESCRIPTIONS),
            state.canEditAndDelete,
        )
        // Allowing adding again doesn't bring editing and deleting back
        viewModel.onCanAddChange(CarePermission.SYMPTOMS, true)
        assertFalse(CarePermission.SYMPTOMS in viewModel.uiState.value.canEditAndDelete)
      }

  @Test
  fun edit_turningEditingAndDeletingOff_isAChangeToSave() =
      runTest(dispatcher) {
        val planning = setOf(CarePermission.PLANNING)
        circle.setMembers(ownerUid, listOf(marcIn(planning)))
        val viewModel = editViewModel()
        advanceUntilIdle()

        viewModel.onCanEditAndDeleteChange(CarePermission.PLANNING, false)
        assertTrue(viewModel.uiState.value.canSave)
        saved(viewModel)

        assertTrue(circle.updated.single().second.canEditAndDelete.isEmpty())
        assertEquals(planning, circle.updated.single().second.canAdd)
      }
}
