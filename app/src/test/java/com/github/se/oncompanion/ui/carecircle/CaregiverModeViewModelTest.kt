// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.carecircle

import androidx.lifecycle.SavedStateHandle
import com.github.se.oncompanion.domain.carecircle.FollowedPatient as Following
import com.github.se.oncompanion.model.carecircle.CareCircleMember
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.FakeCareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.JoinedCareCircle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

/** Tests of [CaregiverModeViewModel]. */
@OptIn(ExperimentalCoroutinesApi::class)
class CaregiverModeViewModelTest {

  private val anne = FollowedPatient("p-anne", "Anne", setOf(CarePermission.PLANNING))
  private val paul = FollowedPatient("p-paul", "Paul", setOf(CarePermission.EVENTS))

  /** "caregiver" signed in and following "patient", who shares Planning with them. */
  private val following = Following(CarePermission.PLANNING)
  private val patient = FollowedPatient("patient", "Anne", setOf(CarePermission.PLANNING))
  private val circles = FakeCareCircleInviteRepository()

  @Before
  fun setMain() {
    Dispatchers.setMain(UnconfinedTestDispatcher())
    // Anne and Paul also have the caregiver in their circle
    for (uid in listOf(anne.uid, paul.uid)) {
      following.circle.setMembers(
          uid,
          listOf(CareCircleMember(uid = "caregiver", firstName = "Sam")),
      )
    }
  }

  @After
  fun resetMain() {
    Dispatchers.resetMain()
  }

  private fun viewModel(savedState: SavedStateHandle = SavedStateHandle()) =
      CaregiverModeViewModel(savedState, following.auth, following.careAccess, circles)

  @Test
  fun startsInPatientMode() {
    assertNull(viewModel().patient.value)
  }

  @Test
  fun choosingAPatient_showsTheirCare_andAnotherChoiceReplacesIt() {
    val vm = viewModel()
    vm.choose(anne)
    assertEquals(ChosenPatient("p-anne", "Anne"), vm.patient.value)

    vm.choose(paul)
    assertEquals(ChosenPatient("p-paul", "Paul"), vm.patient.value)
  }

  @Test
  fun theChoice_survivesAndroidStoppingTheApp() {
    val savedState = SavedStateHandle()
    viewModel(savedState).choose(anne)

    // A new instance from the same saved state, as when Android restores the app
    assertEquals(ChosenPatient("p-anne", "Anne"), viewModel(savedState).patient.value)
  }

  @Test
  fun leaving_returnsToPatientMode_alsoAfterARestore() {
    val savedState = SavedStateHandle()
    val vm = viewModel(savedState)
    vm.choose(anne)

    vm.leave()

    assertNull(vm.patient.value)
    assertNull(viewModel(savedState).patient.value)
  }

  @Test
  fun removedByTheChosenPatient_leavesCaregiverMode_withTheirName_untilHandled() {
    val savedState = SavedStateHandle()
    val vm = viewModel(savedState)
    vm.choose(patient)
    assertNull(vm.lostAccess.value)

    following.removesTheCaregiver()

    // With who removed them, so the app can say so
    assertEquals("Anne", vm.lostAccess.value)
    assertNull(vm.patient.value)
    assertNull(viewModel(savedState).patient.value)
    vm.accessLossHandled()
    assertNull(vm.lostAccess.value)
  }

  @Test
  fun sharingLessOrSigningOut_isNotALostAccess() {
    val vm = viewModel()
    vm.choose(patient)

    // The screens show what isn't shared; sign-out takes the caregiver to sign in
    // Offline, a membership the server hasn't confirmed isn't a removal either
    val changes =
        listOf(
            { following.shares() },
            { following.isUnconfirmed() },
            { following.auth.signOut() },
        )
    for (change in changes) {
      change()
      assertNull(vm.lostAccess.value)
    }
  }

  @Test
  fun accessThatCantBeRead_keepsCaregiverMode() {
    // E.g. the circle can't be read: the screens show their own error, nobody is sent away
    following.circle.observeError = IllegalStateException("offline")
    val vm = viewModel()
    vm.choose(patient)

    assertNull(vm.lostAccess.value)
    assertEquals(ChosenPatient("patient", "Anne"), vm.patient.value)
  }

  @Test
  fun anAccessThatFailedOnce_stillLetsTheNextPatientsRemovalBeNoticed() {
    following.circle.observeError = IllegalStateException("offline")
    val vm = viewModel()
    vm.choose(anne)
    following.circle.observeError = null

    vm.choose(paul)
    following.circle.setMembers(paul.uid, emptyList())

    assertEquals("Paul", vm.lostAccess.value)
  }

  @Test
  fun thePatientsNewFirstName_replacesTheOldOne_whileTheirCareIsOpen_andAfterARestore() = runTest {
    val savedState = SavedStateHandle()
    circles.setJoinedCircles(
        "caregiver",
        listOf(JoinedCareCircle(paul.uid, "Paul"), JoinedCareCircle("patient", "Anne")),
    )
    val vm = viewModel(savedState)
    vm.choose(patient)

    circles.updateOwnerFirstName("patient", "Anna")

    assertEquals(ChosenPatient("patient", "Anna"), vm.patient.value)
    // Another patient's new name changes nothing here, and a damaged copy without one is ignored
    circles.updateOwnerFirstName(paul.uid, "Paolo")
    circles.updateOwnerFirstName("patient", "")
    assertEquals(ChosenPatient("patient", "Anna"), vm.patient.value)
    // Android stopped the app: the saved name is the new one, before the circles are read again
    circles.observeError = IllegalStateException("not read yet")
    assertEquals(ChosenPatient("patient", "Anna"), viewModel(savedState).patient.value)

    following.removesTheCaregiver()
    assertEquals("Anna", vm.lostAccess.value)
  }

  @Test
  fun namesThatCantBeRead_keepTheChosenPatient_andStillLetTheirRemovalBeNoticed() {
    circles.observeError = IllegalStateException("offline")
    val vm = viewModel()
    vm.choose(patient)
    assertEquals(ChosenPatient("patient", "Anne"), vm.patient.value)

    following.removesTheCaregiver()

    assertEquals("Anne", vm.lostAccess.value)
  }

  @Test
  fun signedOut_choosingAPatient_followsNoName() {
    following.auth.signOut()
    circles.setJoinedCircles("caregiver", listOf(JoinedCareCircle("patient", "Anna")))
    val vm = viewModel()

    vm.choose(patient)

    assertEquals(ChosenPatient("patient", "Anne"), vm.patient.value)
  }

  @Test
  fun theNewNameOfAPatientNoLongerChosen_leavesTheChosenOne() = runTest {
    circles.setJoinedCircles(
        "caregiver",
        listOf(JoinedCareCircle(paul.uid, "Paul"), JoinedCareCircle("patient", "Anne")),
    )
    val vm = viewModel()
    vm.choose(patient)
    vm.choose(paul)

    circles.updateOwnerFirstName("patient", "Anna")

    assertEquals(ChosenPatient(paul.uid, "Paul"), vm.patient.value)
  }
}
