// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.carecircle

import kotlinx.coroutines.flow.Flow

/**
 * Pending care circle members (invitations), created by the patient. Use
 * [CareCircleInviteRepositoryFirestore] in the app.
 *
 * Writes return right away, without waiting for the server, so they never block the UI: the write
 * is queued on this device and shown at once by reads and listeners, also offline. It reaches the
 * server later; if the server rejects it, the change is undone on the device and reported through
 * [com.github.se.oncompanion.model.session.RejectedWrites], which tells the user. [redeem] is the
 * exception: it needs the server and returns its answer, so it reports nothing.
 */
interface CareCircleInviteRepository {

  /** Reads followed patients from the device cache only; missing entries are not removals. */
  suspend fun getCachedJoinedCircles(caregiverUid: String): List<JoinedCareCircle>

  /**
   * Creates an invitation to [ownerUid]'s circle for [details], to be sent to [email], and returns
   * it with its new invite code. Returns right away (see the class documentation); the invite code
   * only works on another phone once the server has it, which [CareCircleInvite.isSynced] tells.
   *
   * @param ownerFirstName the patient's first name, shown to the person before they join
   * @throws IllegalArgumentException if [details] is not valid or [email] is not a valid email
   */
  suspend fun createInvite(
      ownerUid: String,
      ownerFirstName: String,
      details: CareCircleMemberDetails,
      email: String?,
  ): CareCircleInvite

  /**
   * Emits [ownerUid]'s unused invitations, sorted by name, now and on every change (including when
   * one reaches the server). Works offline from the local cache. The flow fails if the invitations
   * can't be read.
   */
  fun observePendingInvites(ownerUid: String): Flow<List<CareCircleInvite>>

  /**
   * Emits [ownerUid]'s invitation [inviteCode] now and on every change, or null once it is used,
   * cancelled or missing. Works offline from the local cache. The flow fails if it can't be read.
   */
  fun observeInvite(ownerUid: String, inviteCode: String): Flow<CareCircleInvite?>

  /**
   * Replaces the details and email of an unused invitation. Returns right away (see the class
   * documentation).
   *
   * @throws IllegalArgumentException if [details] is not valid or [email] is not a valid email
   */
  suspend fun updateInvite(inviteCode: String, details: CareCircleMemberDetails, email: String?)

  /**
   * Gives [ownerUid]'s current first name, [firstName], to the people who only see a copy of it:
   * the caregivers in their circle (their [JoinedCareCircle]) and the holders of their unused
   * invitations, expired ones included, so a renewed one has it too. Call it after saving the
   * profile: the server only accepts the name the profile has by then. Returns right away (see the
   * class documentation). Reaches the members and invitations this phone knows about.
   *
   * Each copy is its own write, so one the server refuses (e.g. an invitation used meanwhile)
   * leaves the others alone. A refusal isn't reported to the user: their own profile is saved.
   */
  suspend fun updateOwnerFirstName(ownerUid: String, firstName: String)

  /**
   * Deletes the invitation; its invite code stops working. Returns right away (see the class
   * documentation). If the person redeems it before the deletion reaches the server, they still
   * join and the patient can remove them.
   */
  suspend fun cancelInvite(inviteCode: String)

  /**
   * Replaces an expired invitation with a new invite code for the same person, in one write.
   * Returns the new invitation right away (see the class documentation).
   */
  suspend fun renewInvite(expired: CareCircleInvite): CareCircleInvite

  /**
   * Joins the circle of the invitation [inviteCode] (as typed, e.g. "abcde-fghjk") as
   * [caregiverUid], sharing [caregiverEmail] (their account email) with the patient, and deletes
   * the invitation so its invite code can't be used again. Unlike the other writes, it needs a
   * connection and is never saved on the device first: only the server knows whether the invite
   * code is still valid (see docs/architecture-agent-reference.md#care-circle-invitations). Only a
   * caregiver account can join.
   */
  suspend fun redeem(
      inviteCode: String,
      caregiverUid: String,
      caregiverEmail: String?,
  ): RedeemResult

  /**
   * Emits the circles [caregiverUid] joined with [redeem], now and on every change (e.g. when a
   * patient removes them), and whether they come from the local cache only. Works offline from the
   * cache. The flow fails if they can't be read.
   */
  fun observeJoinedCircles(caregiverUid: String): Flow<JoinedCircles>

  /**
   * Whether [caregiverUid] joined at least one care circle, so the app can open the join screen for
   * a caregiver who hasn't yet. Asks the server, which knows about a circle joined a moment ago,
   * and answers from the phone when offline. `false` only once the server says there is none:
   * offline, an empty copy on the phone may miss a circle joined on another phone.
   */
  suspend fun hasJoinedCircle(caregiverUid: String): Boolean
}

/** What happened when a caregiver entered an invite code. */
sealed interface RedeemResult {
  /** The caregiver is now a member of [patientUid]'s circle. */
  data class Joined(val patientUid: String, val patientFirstName: String) : RedeemResult

  /** Already in this patient's circle (e.g. a second invitation from the same patient). */
  data class AlreadyMember(val patientFirstName: String) : RedeemResult

  /**
   * Unknown, malformed, already used, expired, or the caregiver's own invite code. These aren't
   * told apart, so nobody can learn which invite codes exist.
   */
  data object InvalidOrUsed : RedeemResult

  /**
   * The server couldn't be reached. Nothing was saved, not even on the device: try again online.
   */
  data object Offline : RedeemResult
}
