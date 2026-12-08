// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.carecircle

import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CareCircleMember
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.FakeCareCircleRepository
import com.github.se.oncompanion.model.user.FakeUserProfileRepository
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.model.user.UserProfile
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import kotlinx.coroutines.runBlocking

/**
 * For tests of caregiver mode: "caregiver" is signed in and follows "patient", who shares the
 * [shared] sections with them, lets them add to [canAdd], and edit and delete in
 * [canEditAndDelete]. The test can change that while a screen shows the patient's data.
 */
class FollowedPatient(
    vararg shared: CarePermission,
    canAdd: Set<CarePermission> = emptySet(),
    canEditAndDelete: Set<CarePermission> = emptySet(),
) {
  /** The authentication, with "caregiver" signed in. */
  val auth = FakeAuthRepository {
    AuthUser(it)
  }
      .also { runBlocking { it.signInWithGoogle("caregiver") } }
  /** The care circle, with "caregiver" in the patient's. */
  val circle = FakeCareCircleRepository()
  /** The caregiver's profile, so what they add is signed "Sam". */
  val profiles =
      FakeUserProfileRepository().apply {
        seed(UserProfile("caregiver", Role.CAREGIVER, firstName = "Sam"))
      }

  /** Whose care the caregiver may see. */
  val careAccess = ResolveCareCircleAccess(auth, circle, profiles)

  /** What the caregiver may read of each section. */
  val sectionAccess = ResolveSectionAccess(careAccess, auth)

  init {
    shares(*shared, canAdd = canAdd, canEditAndDelete = canEditAndDelete)
  }

  /**
   * The patient now shares exactly [sections] with the caregiver, lets them add to [canAdd], and
   * edit and delete in [canEditAndDelete].
   */
  fun shares(
      vararg sections: CarePermission,
      canAdd: Set<CarePermission> = emptySet(),
      canEditAndDelete: Set<CarePermission> = emptySet(),
  ) =
      circle.setMembers(
          "patient",
          listOf(
              CareCircleMember(
                  uid = "caregiver",
                  firstName = "Sam",
                  permissions = sections.toSet(),
                  canAdd = canAdd,
                  canEditAndDelete = canEditAndDelete,
              )
          ),
      )

  /** The patient removes the caregiver from their circle. */
  fun removesTheCaregiver() = circle.setMembers("patient", emptyList())

  /** The caregiver's membership isn't confirmed by the server yet (offline, nothing cached). */
  fun isUnconfirmed() {
    circle.unconfirmedMembers = setOf("patient" to "caregiver")
  }
}

/**
 * A [ResolveSectionAccess] where "caregiver" follows "patient", who shares [shared], lets them add
 * to [canAdd], and edit and delete in [canEditAndDelete].
 */
fun followedPatientAccess(
    vararg shared: CarePermission,
    canAdd: Set<CarePermission> = emptySet(),
    canEditAndDelete: Set<CarePermission> = emptySet(),
): ResolveSectionAccess =
    FollowedPatient(*shared, canAdd = canAdd, canEditAndDelete = canEditAndDelete).sectionAccess

/** Cached add access for the signed-in [auth] account to [section] of [patientUid]. */
fun caregiverAddAccess(
    auth: AuthRepository,
    patientUid: String,
    section: CarePermission,
): ResolveSectionAccess {
  val actor = checkNotNull(auth.currentUser).uid
  val circle =
      FakeCareCircleRepository().apply {
        setMembers(
            patientUid,
            listOf(
                CareCircleMember(
                    uid = actor,
                    firstName = "Sam",
                    permissions = setOf(section),
                    canAdd = setOf(section),
                )
            ),
        )
      }
  val profiles =
      FakeUserProfileRepository().apply {
        seed(UserProfile(actor, Role.CAREGIVER, firstName = "Sam"))
      }
  return ResolveSectionAccess(ResolveCareCircleAccess(auth, circle, profiles), auth)
}
