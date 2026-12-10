// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.utils

import android.content.Context
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.github.se.oncompanion.AppHostActivity
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.auth.SignOutProvider
import com.github.se.oncompanion.domain.auth.SignOutState
import com.github.se.oncompanion.model.carecircle.CareCircleInvite
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.auth.GoogleCredentialProvider
import com.google.firebase.auth.FirebaseAuth
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue

/**
 * The steps every journey of a patient and a caregiver on one phone shares: signing each account in
 * through the emulators, the patient inviting the caregiver, the caregiver joining, signing out,
 * and deleting both accounts afterwards. Only Google's account picker is replaced.
 *
 * @param compose the rule showing the app
 * @property ui the screen interactions the journey uses
 * @param prefix starts the accounts' emails, so a leftover account names its test class
 */
internal class CareCircleJourney(
    private val compose: AndroidComposeTestRule<*, AppHostActivity>,
    val ui: EndToEndTestDriver,
    prefix: String,
) {
  /** Identifies this run, so its accounts and records never meet another run's. */
  val run = UUID.randomUUID().toString()
  /** The patient, who signs up first and invites the caregiver. */
  val patient = Account(prefix, "patient", "Sam")
  /** The caregiver, who joins the patient's circle with the invitation code. */
  val caregiver = Account(prefix, "caregiver", "Julie")
  // The patient's private contact name differs from the caregiver's own account name.
  /** The name the patient gives the caregiver in their circle. */
  val circleName = "Juju"
  /** Signs in whichever account was selected last; the patient at first. */
  val credentials = AccountPicker()
  private lateinit var inviteCode: String

  // Record identities as soon as Auth creates them, even if onboarding or the next UI wait fails.
  private val authListener = FirebaseAuth.AuthStateListener { auth ->
    for (account in listOf(patient, caregiver)) {
      auth.currentUser?.takeIf { it.email == account.email }?.let { account.uid = it.uid }
    }
  }

  /** Starts signed out and tracks only this run's newly created identities. */
  fun start() {
    EmulatorTestData.signOut()
    for (account in listOf(patient, caregiver)) ui.redact(account.email, "<test email>")
    FirebaseEmulator.auth.addAuthStateListener(authListener)
  }

  /**
   * Disposes consumers, clears the local session, removes every account owned by this run, then
   * runs [extra] cleanups. Every step runs even when one fails; the first failure is thrown.
   */
  fun cleanUp(vararg extra: () -> Unit) {
    val failures = mutableListOf<Throwable>()
    fun attempt(block: () -> Unit) {
      try {
        block()
      } catch (error: Throwable) {
        failures += error
      }
    }
    attempt { compose.runOnUiThread { AppHostActivity.content.value = {} } }
    attempt {
      runBlocking {
        val signOut = SignOutProvider.signOut
        withContext(Dispatchers.Main) { signOut.begin {} }
        val state =
            withTimeout(30_000) {
              signOut.state.first {
                it == SignOutState.COMPLETE ||
                    it == SignOutState.FAILED ||
                    it == SignOutState.NEEDS_DISCARD_CONFIRMATION
              }
            }
        // Test-owned drafts may be discarded during teardown, never during the asserted journey.
        if (state == SignOutState.NEEDS_DISCARD_CONFIRMATION) {
          withContext(Dispatchers.Main) { signOut.discard {} }
          withTimeout(30_000) {
            signOut.state.first { it == SignOutState.COMPLETE || it == SignOutState.FAILED }
          }
        }
        check(signOut.state.value == SignOutState.COMPLETE) { "Local session cleanup failed" }
        // Later navigation tests supply their own start route; don't force them back to Auth.
        withContext(Dispatchers.Main) { signOut.sessionStarted() }
      }
    }
    FirebaseEmulator.auth.removeAuthStateListener(authListener)
    for (account in listOf(patient, caregiver)) {
      account.uid?.let { uid -> attempt { runBlocking { EmulatorTestData.deleteUserData(uid) } } }
    }
    for (block in extra) attempt(block)
    attempt { EmulatorTestData.signOut() }
    if (failures.isNotEmpty()) {
      throw AssertionError("Journey cleanup failed", failures.first()).apply {
        failures.drop(1).forEach(::addSuppressed)
      }
    }
  }

  /**
   * Shows the app, signs the patient up and has them invite the caregiver, then signs the caregiver
   * up and joins, up to the caregiver's Overview. The caregiver may add in the sections turned on.
   */
  fun inviteAndJoin(
      addPrescriptions: Boolean = false,
      addPlanning: Boolean = false,
      addEvents: Boolean = false,
  ) {
    ui.startApp(credentials)
    signInAndOnboard(patient, C.Tag.onboarding_role_patient, patientGreeting())
    inviteCaregiver(addPrescriptions, addPlanning, addEvents)
    ui.open(C.Tag.care_circle_back_button, patientGreeting())
    signOutThroughProfile()
    credentials.select(caregiver)
    signInAndOnboard(
        caregiver,
        C.Tag.onboarding_role_caregiver,
        hasTestTag(C.Tag.join_circle_screen),
    )
    assertNotEquals("Each person must have their own account", patient.uid, caregiver.uid)
    joinCareCircle()
  }

  /** Signs a new [account] up through onboarding with the role [roleTag], up to [destination]. */
  fun signInAndOnboard(account: Account, roleTag: String, destination: SemanticsMatcher) {
    ui.signInAndOnboard(account.firstName, roleTag, destination)
    checkNotNull(account.uid) { "The new account wasn't recorded" }
  }

  /** Signs [account] in again from the sign-in screen, up to [destination]. */
  fun signIn(account: Account, destination: SemanticsMatcher) {
    credentials.select(account)
    ui.open(C.Tag.google_sign_in_button, destination)
    assertEquals(account.uid, FirebaseEmulator.auth.currentUser?.uid)
  }

  /** Signs out from the Overview through the profile, up to the sign-in screen. */
  fun signOutThroughProfile() {
    ui.open(C.Tag.overview_shortcut_profile, hasTestTag(C.Tag.profile_sign_out))
    ui.open(C.Tag.profile_sign_out, hasTestTag(C.Tag.profile_sign_out_confirm))
    ui.open(C.Tag.profile_sign_out_confirm, hasTestTag(C.Tag.sign_in_screen))
    assertEquals(null, FirebaseEmulator.auth.currentUser)
  }

  /**
   * From the patient's Overview, invites the caregiver as [circleName], sharing Symptoms (with
   * adding) and Prescriptions, and the add rights turned on; ends on the circle's member list.
   */
  fun inviteCaregiver(
      addPrescriptions: Boolean = false,
      addPlanning: Boolean = false,
      addEvents: Boolean = false,
  ) {
    ui.open(C.Tag.circle_button, hasTestTag(C.Tag.circle_sheet_add_someone))
    ui.replaceText(
        ui.open(C.Tag.circle_sheet_add_someone, hasTestTag(C.Tag.care_circle_form_first_name)),
        circleName,
    )
    ui.reveal(ui.tag(C.Tag.care_circle_form_relationship)).performClick()
    ui.reveal(ui.tag(C.Tag.careCircleFormRelationshipOption("DAUGHTER"))).performClick()
    ui.waitFor(
        hasTestTag(C.Tag.care_circle_form_relationship) and
            text(compose.activity.getString(R.string.relationship_daughter))
    )
    val view = C.Tag.careCircleFormPermission("SYMPTOMS")
    val add = C.Tag.careCircleFormCanAdd("SYMPTOMS")
    ui.reveal(ui.tag(view)).assertIsOff().performClick()
    ui.tag(view).assertIsOn()
    ui.reveal(ui.tag(add)).assertIsEnabled().assertIsOff().performClick()
    ui.tag(add).assertIsOn()
    // Keep one shared shortcut after revocation, proving permissions finished loading at sign-in.
    ui.reveal(ui.tag(C.Tag.careCircleFormPermission("PRESCRIPTIONS"))).assertIsOff().performClick()
    ui.tag(C.Tag.careCircleFormPermission("PRESCRIPTIONS")).assertIsOn()
    if (addPrescriptions) {
      ui.reveal(ui.tag(C.Tag.careCircleFormCanAdd("PRESCRIPTIONS"))).assertIsOff().performClick()
      ui.tag(C.Tag.careCircleFormCanAdd("PRESCRIPTIONS")).assertIsOn()
    }
    for ((section, add) in listOf("PLANNING" to addPlanning, "EVENTS" to addEvents)) {
      if (!add) continue
      for (tag in
          listOf(C.Tag.careCircleFormPermission(section), C.Tag.careCircleFormCanAdd(section))) {
        ui.reveal(ui.tag(tag)).assertIsOff().performClick()
        ui.tag(tag).assertIsOn()
      }
    }
    ui.open(C.Tag.care_circle_form_save_button, hasTestTag(C.Tag.care_circle_invite_code))
    val displayed =
        ui.tag(C.Tag.care_circle_invite_code)
            .fetchSemanticsNode()
            .config[SemanticsProperties.Text]
            .single()
            .text
    inviteCode = CareCircleInvite.normalizeInviteCode(displayed)
    ui.redact(displayed, "<invite code>")
    ui.redact(inviteCode, "<invite code>")
    assertTrue(
        "The displayed invitation must contain a usable code",
        CareCircleInvite.isWellFormedInviteCode(inviteCode),
    )
    ui.open(C.Tag.care_circle_invite_back_button, hasTestTag(C.Tag.careCircleInvite(inviteCode)))
    ui.waitFor(hasTestTag(C.Tag.care_circle_pending_label), unmerged = true).assertIsDisplayed()
  }

  /** Joins with the code of [inviteCaregiver], up to the caregiver's Overview. */
  fun joinCareCircle() {
    ui.replaceText(ui.reveal(ui.tag(C.Tag.join_circle_code_field)), inviteCode)
    ui.open(
        C.Tag.join_circle_join_button,
        hasTestTag(C.Tag.join_circle_joined) and text(patient.firstName),
    )
    ui.open(C.Tag.join_circle_continue, caregiverTitle())
  }

  /**
   * From the patient's Overview, opens the circle's member list and checks the caregiver is an
   * accepted member there, under [circleName], with no invitation left.
   */
  fun assertAcceptedMember() {
    val member = C.Tag.careCircleMember(checkNotNull(caregiver.uid))
    ui.open(C.Tag.circle_button, hasTestTag(C.Tag.circle_sheet_manage))
    ui.open(C.Tag.circle_sheet_manage, hasTestTag(C.Tag.care_circle_member_list))
    ui.tag(C.Tag.care_circle_member_list).performScrollToNode(hasTestTag(member))
    ui.waitFor(hasTestTag(member) and text(circleName)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.careCircleInvite(inviteCode)).assertDoesNotExist()
    compose
        .onNodeWithTag(C.Tag.care_circle_pending_label, useUnmergedTree = true)
        .assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.care_circle_pending_section).assertDoesNotExist()
  }

  /** The patient's Overview, greeting them by name. */
  fun patientGreeting() = hasTestTag(C.Tag.overview_greeting) and text(patient.firstName)

  /** "Anne's day" on the caregiver's own Overview. */
  fun caregiverTitle() =
      hasTestTag(C.Tag.caregiver_overview_day_title) and
          text(compose.activity.getString(R.string.caregiver_overview_day, patient.firstName))

  /** A node showing [value], itself or in one of its children. */
  fun text(value: String) =
      hasText(value, substring = true) or hasAnyDescendant(hasText(value, substring = true))

  /**
   * One of the journey's two people.
   *
   * @property firstName the name they give at onboarding
   */
  inner class Account(prefix: String, role: String, val firstName: String) {
    /** Their Google email, unique to this run. */
    val email = "$prefix-$role-$run@example.com"
    /** Signs them in on the Auth emulator. */
    val provider =
        EmulatorGoogleSignIn(
            FirebaseEmulator.fakeGoogleIdToken(
                sub = "$prefix-$role-$run",
                email = email,
                name = firstName,
                givenName = firstName,
            )
        )
    /** Their uid, once Auth created the account. */
    var uid: String? = null
  }

  /** Google's account picker, answering with the account chosen by [select]. */
  inner class AccountPicker : GoogleCredentialProvider {
    private var selected = patient

    /** Makes the next sign-in use [account]. */
    fun select(account: Account) {
      selected = account
    }

    override suspend fun getGoogleIdToken(context: Context) =
        selected.provider.getGoogleIdToken(context)

    override suspend fun clearCredentialState(context: Context) = Unit
  }
}
