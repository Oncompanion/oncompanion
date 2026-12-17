// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.carecircle

import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.model.session.RejectingServer
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge

/**
 * In-memory [CareCircleInviteRepository] for ViewModel and screen tests (no Firebase).
 *
 * Like [CareCircleInviteRepositoryFirestore], [observePendingInvites] emits the owner's unused
 * invites sorted by [CareCircleInvite.BY_NAME], then every change, [observeInvite] emits one unused
 * invite (or null), and writes refuse invalid details or emails. New invites are stored with
 * `isSynced = true` (the server has them); call [setInvites] to test unsynced ones. Test hooks:
 * [setInvites] replaces every invite, [observeError], [createError], [updateError] and
 * [cancelError] make the matching calls fail, [createGate] holds [createInvite] back,
 * [failObservations] makes the running observations fail, [created] records the invites created
 * (including renewed ones), [nextInviteCode] picks the next invite code, and [serverRejectsWrites]
 * and [rejectPendingWrites] simulate a server that rejects the invite writes after they returned
 * ([redeem] needs the server, so it is never rejected that way).
 *
 * [redeem] follows the rules in memory: it deletes the invite and records the caregiver's
 * [joinedCircles], which [observeJoinedCircles] emits; [setJoinedCircles] sets them directly, and
 * [joinedCirclesFromCache] says they come from the cache only. [isOffline] makes [redeem] fail like
 * without a connection. The caregiver's role isn't checked.
 *
 * @param circle when given, a successful [redeem] adds the member to it, so screens can watch a
 *   pending invite turn into a member
 * @param rejectedWrites where [rejectPendingWrites] reports the writes it undoes
 */
class FakeCareCircleInviteRepository(
    private val circle: FakeCareCircleRepository? = null,
    rejectedWrites: RejectedWrites = RejectedWrites(),
) : CareCircleInviteRepository {

  private val invites = MutableStateFlow<Map<String, CareCircleInvite>>(emptyMap())

  /** When non-null, collecting [observePendingInvites] or [observeInvite] fails with it. */
  var observeError: Exception? = null

  /** Errors sent to the observations running when [failObservations] is called. */
  private val listenerFailures = MutableSharedFlow<Exception>(extraBufferCapacity = 1)

  /**
   * Makes every running [observePendingInvites] and [observeInvite] collection fail with [error],
   * like a snapshot listener that fails after its first results. Later collections aren't affected.
   */
  fun failObservations(error: Exception) {
    listenerFailures.tryEmit(error)
  }

  /** When non-null, [createInvite] and [renewInvite] throw it. */
  var createError: Exception? = null

  /** When non-null, [createInvite] waits for it before saving, like a slow write. */
  var createGate: CompletableDeferred<Unit>? = null

  /** When non-null, [updateInvite] and [updateOwnerFirstName] throw it. */
  var updateError: Exception? = null

  /** When non-null, [cancelInvite] throws it. */
  var cancelError: Exception? = null

  private val server = RejectingServer<Map<String, CareCircleInvite>>(rejectedWrites)

  /** When true, writes still return as usual, until [rejectPendingWrites] undoes them. */
  var serverRejectsWrites by server::rejectsWrites

  /**
   * The server rejects the writes saved since [serverRejectsWrites]: they are undone and reported.
   */
  fun rejectPendingWrites() = server.reject { invites.value = it }

  /** Every invite created by [createInvite] or [renewInvite], in order. */
  val created = mutableListOf<CareCircleInvite>()

  /** Returns the invite code of the next created invite; random ones by default. */
  var nextInviteCode: () -> String = { CareCircleInvite.generateInviteCode() }

  /** When true, [redeem] returns [RedeemResult.Offline] and saves nothing. */
  var isOffline = false

  private val joined = MutableStateFlow<Map<String, List<JoinedCareCircle>>>(emptyMap())

  /** The circles [caregiverUid] joined with [redeem], in order. */
  fun joinedCircles(caregiverUid: String): List<JoinedCareCircle> =
      joined.value[caregiverUid].orEmpty()

  /** Replaces the circles [caregiverUid] joined, e.g. to start a test already in a circle. */
  fun setJoinedCircles(caregiverUid: String, circles: List<JoinedCareCircle>) {
    joined.value += caregiverUid to circles
  }

  /** Returns the seeded cache without starting a listener; read failures remain failures. */
  override suspend fun getCachedJoinedCircles(caregiverUid: String): List<JoinedCareCircle> {
    observeError?.let { throw it }
    return joinedCircles(caregiverUid)
  }

  /**
   * Like [observeJoinedCircles], fails with [observeError] when it is set. From the cache only
   * ([joinedCirclesFromCache]), an empty list isn't a "no".
   */
  override suspend fun hasJoinedCircle(caregiverUid: String): Boolean {
    observeError?.let { throw it }
    return joinedCircles(caregiverUid).isNotEmpty() || joinedCirclesFromCache
  }

  private val joinedFromCache = MutableStateFlow(false)

  /** Whether [observeJoinedCircles] says the circles come from the cache only, as offline. */
  var joinedCirclesFromCache: Boolean
    get() = joinedFromCache.value
    set(value) {
      joinedFromCache.value = value
    }

  override fun observeJoinedCircles(caregiverUid: String): Flow<JoinedCircles> = observed {
    combine(joined, joinedFromCache) { circles, fromCache ->
          JoinedCircles(circles[caregiverUid].orEmpty(), fromCache)
        }
        .distinctUntilChanged()
  }

  /** The invite stored with [inviteCode], whatever its state, or null. */
  fun invite(inviteCode: String): CareCircleInvite? = invites.value[inviteCode]

  /** Replaces every stored invite with [list]. */
  fun setInvites(list: List<CareCircleInvite>) {
    invites.value = list.associateBy { it.inviteCode }
  }

  override suspend fun createInvite(
      ownerUid: String,
      ownerFirstName: String,
      details: CareCircleMemberDetails,
      email: String?,
  ): CareCircleInvite {
    createGate?.await()
    createError?.let { throw it }
    requireValid(details, email)
    server.saving(invites.value)
    return store(
        CareCircleInvite(nextInviteCode(), ownerUid, ownerFirstName, details, email = email)
    )
  }

  override fun observePendingInvites(ownerUid: String): Flow<List<CareCircleInvite>> = observed {
    invites
        .map { all ->
          all.values
              .filter { it.ownerUid == ownerUid && it.redeemerUid == null }
              .sortedWith(CareCircleInvite.BY_NAME)
        }
        .distinctUntilChanged()
  }

  override fun observeInvite(ownerUid: String, inviteCode: String): Flow<CareCircleInvite?> =
      observed {
        invites
            .map { it[inviteCode]?.takeIf { invite -> invite.ownerUid == ownerUid } }
            .distinctUntilChanged()
      }

  override suspend fun updateInvite(
      inviteCode: String,
      details: CareCircleMemberDetails,
      email: String?,
  ) {
    updateError?.let { throw it }
    requireValid(details, email)
    server.saving(invites.value)
    // Like Firestore's update (and the rules), a missing or used invite is left unchanged
    val invite = invites.value[inviteCode]?.takeIf { it.redeemerUid == null } ?: return
    invites.value += inviteCode to invite.copy(details = details, email = email)
  }

  override suspend fun updateOwnerFirstName(ownerUid: String, firstName: String) {
    updateError?.let { throw it }
    invites.value =
        invites.value.mapValues { (_, invite) ->
          if (invite.ownerUid == ownerUid) invite.copy(ownerFirstName = firstName) else invite
        }
    joined.value =
        joined.value.mapValues { (_, circles) ->
          circles.map {
            if (it.patientUid == ownerUid) it.copy(patientFirstName = firstName) else it
          }
        }
  }

  override suspend fun cancelInvite(inviteCode: String) {
    cancelError?.let { throw it }
    server.saving(invites.value)
    invites.value -= inviteCode
  }

  override suspend fun renewInvite(expired: CareCircleInvite): CareCircleInvite {
    createError?.let { throw it }
    requireValid(expired.details, expired.email)
    server.saving(invites.value)
    invites.value -= expired.inviteCode
    return store(expired.copy(inviteCode = nextInviteCode(), createdAt = null, redeemerUid = null))
  }

  override suspend fun redeem(
      inviteCode: String,
      caregiverUid: String,
      caregiverEmail: String?,
  ): RedeemResult {
    if (isOffline) return RedeemResult.Offline
    val invite =
        invites.value[CareCircleInvite.normalizeInviteCode(inviteCode)]?.takeIf {
          it.ownerUid != caregiverUid && !it.isExpired(Instant.now())
        } ?: return RedeemResult.InvalidOrUsed
    val joinedBefore = joinedCircles(caregiverUid)
    if (
        joinedBefore.any { it.patientUid == invite.ownerUid } ||
            circle?.members(invite.ownerUid)?.any { it.uid == caregiverUid } == true
    ) {
      return RedeemResult.AlreadyMember(invite.ownerFirstName)
    }
    // Like the Firestore transaction: the invite is used up, and the caregiver's index and the
    // member are added together
    val now = Instant.now()
    invites.value -= invite.inviteCode
    joined.value +=
        caregiverUid to
            (joinedBefore + JoinedCareCircle(invite.ownerUid, invite.ownerFirstName, now))
    circle?.let {
      val details = invite.details
      val member =
          CareCircleMember(
              uid = caregiverUid,
              firstName = details.firstName,
              familyName = details.familyName,
              relationship = details.relationship,
              permissions = details.permissions,
              canAdd = details.canAdd,
              email = caregiverEmail,
              addedAt = now,
              inviteCode = invite.inviteCode,
          )
      it.setMembers(invite.ownerUid, it.members(invite.ownerUid) + member)
    }
    return RedeemResult.Joined(invite.ownerUid, invite.ownerFirstName)
  }

  private fun store(invite: CareCircleInvite): CareCircleInvite {
    invites.value += invite.inviteCode to invite
    created += invite
    return invite
  }

  private fun requireValid(details: CareCircleMemberDetails, email: String?) {
    require(details.isValid()) { "Invalid care circle member details" }
    // Editing and deleting is only given to a member, never through an invite
    require(details.canEditAndDelete.isEmpty()) { "An invite can't let edit and delete" }
    require(email == null || CareCircleInvite.isValidEmail(email)) { "Invalid email" }
  }

  private fun <T> observed(source: () -> Flow<T>): Flow<T> = flow {
    observeError?.let { throw it }
    emitAll(merge(source(), listenerFailures.map { throw it }))
  }
}
