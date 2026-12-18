// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.carecircle

import android.util.Log
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryFirestore.Companion.FIELD_ADDED_AT
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryFirestore.Companion.FIELD_CAN_ADD
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryFirestore.Companion.FIELD_FAMILY_NAME
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryFirestore.Companion.FIELD_FIRST_NAME
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryFirestore.Companion.FIELD_INVITE_CODE
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryFirestore.Companion.FIELD_PERMISSIONS
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryFirestore.Companion.FIELD_RELATIONSHIP
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryFirestore.Companion.detailFields
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.model.session.RejectedWritesProvider
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.model.user.UserProfileRepositoryFirestore
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.Transaction
import java.time.Instant
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.tasks.await

/**
 * [CareCircleInviteRepository] backed by Cloud Firestore, documents at `/invites/{inviteCode}`.
 * Redeeming an invite deletes it and writes the member at
 * `/users/{patientUid}/circle/{caregiverUid}` and the caregiver's [JoinedCareCircle] at
 * `/users/{caregiverUid}/patients/{patientUid}`.
 *
 * Writes don't await Firestore's tasks on purpose: those only complete once the server confirms,
 * which would block offline. Each write is queued on the device, where reads and listeners see it
 * at once, and the function returns. If the server later rejects it (security rules, revoked
 * access), it is rolled back on the device and reported through [RejectedWrites], which tells the
 * user; [CareCircleMemberDetails.isValid] mirrors the rules so this shouldn't happen. [redeem] is
 * the exception: it is a transaction, which needs the server, so its failure is returned to the
 * join screen and never reported. A refused [updateOwnerFirstName] is only logged: the user's own
 * profile is saved, and there is nothing for them to redo. The detail fields have the same names as
 * on a [CareCircleMember], so the rules can check a member copies its invite.
 */
class CareCircleInviteRepositoryFirestore(
    private val dbProvider: () -> FirebaseFirestore = SessionAccess::firestore,
    private val rejectedWrites: RejectedWrites = RejectedWritesProvider.rejectedWrites,
) : CareCircleInviteRepository {

  /** Uses the given [FirebaseFirestore] instance, e.g. one connected to the emulator. */
  constructor(
      db: FirebaseFirestore,
      rejectedWrites: RejectedWrites = RejectedWritesProvider.rejectedWrites,
  ) : this({ db }, rejectedWrites)

  // Firestore is only accessed when first used, so screens can create this repository (e.g. as a
  // ViewModel default) where Firebase isn't initialized, like unit tests
  private val db: FirebaseFirestore
    get() = dbProvider()

  override suspend fun createInvite(
      ownerUid: String,
      ownerFirstName: String,
      details: CareCircleMemberDetails,
      email: String?,
  ): CareCircleInvite = SessionAccess.operation {
    requireValid(details, email)
    val invite =
        CareCircleInvite(
            inviteCode = CareCircleInvite.generateInviteCode(),
            ownerUid = ownerUid,
            ownerFirstName = ownerFirstName,
            details = details,
            email = email,
            isSynced = false,
        )
    // A set on an existing invite code counts as an update for the rules, so a (very unlikely)
    // collision is rejected and reported instead of overwriting another invite
    invites().document(invite.inviteCode).set(newInviteFields(invite)).addOnFailureListener { e ->
      reportRejected(RejectedWrite.CREATION, e)
    }
    return@operation invite
  }

  override fun observePendingInvites(ownerUid: String): Flow<List<CareCircleInvite>> =
      SessionAccess.snapshots {
            // Two equality filters need no composite index; sorted here, so no orderBy index either
            val registration =
                invites()
                    .whereEqualTo(FIELD_OWNER_UID, ownerUid)
                    .whereEqualTo(FIELD_REDEEMER_UID, null)
                    // Metadata changes too, so isSynced turns true once the server has the invite
                    .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                      if (error != null) {
                        close(error)
                      } else if (snapshot != null) {
                        trySend(
                            snapshot.documents
                                .mapNotNull(::fromDocument)
                                .sortedWith(CareCircleInvite.BY_NAME)
                        )
                      }
                    }
            awaitClose { registration.remove() }
          }
          .distinctUntilChanged()

  override fun observeInvite(ownerUid: String, inviteCode: String): Flow<CareCircleInvite?> =
      SessionAccess.snapshots {
            // All the owner's invites (a handful), not a document listener: the rules refuse to
            // read a
            // missing invite, so nobody learns which invite codes existed. Filtering on the
            // document ID
            // in the query would be checked against that missing document too.
            val registration =
                invites().whereEqualTo(FIELD_OWNER_UID, ownerUid).addSnapshotListener(
                    MetadataChanges.INCLUDE
                ) { snapshot, error ->
                  if (error != null) {
                    close(error)
                  } else if (snapshot != null) {
                    // Used invites are deleted, so a used invite reads like a cancelled one
                    trySend(
                        snapshot.documents.firstOrNull { it.id == inviteCode }?.let(::fromDocument)
                    )
                  }
                }
            awaitClose { registration.remove() }
          }
          .distinctUntilChanged()

  override suspend fun updateInvite(
      inviteCode: String,
      details: CareCircleMemberDetails,
      email: String?,
  ): Unit = SessionAccess.operation {
    requireValid(details, email)
    // update, never set: a cancelled invite must not come back
    invites()
        .document(inviteCode)
        .update(detailFields(details) + (FIELD_EMAIL to email))
        .addOnFailureListener { e -> reportRejected(RejectedWrite.UPDATE, e) }
  }

  override suspend fun updateOwnerFirstName(ownerUid: String, firstName: String): Unit =
      SessionAccess.operation {
        // From the phone's copy, so a slow connection never holds back the save that calls this
        val members =
            users()
                .document(ownerUid)
                .collection(CareCircleRepositoryFirestore.COLLECTION)
                .get(Source.CACHE)
                .await()
        val pending =
            invites()
                .whereEqualTo(FIELD_OWNER_UID, ownerUid)
                .whereEqualTo(FIELD_REDEEMER_UID, null)
                .get(Source.CACHE)
                .await()
        // Firestore sends writes in the order they were queued, so the server already has the
        // profile's new name when the rules compare these with it. update, never set: a link the
        // patient deleted or an invite used meanwhile must not come back
        val copies =
            members.documents.map {
              patients(it.id).document(ownerUid) to FIELD_PATIENT_FIRST_NAME
            } + pending.documents.map { it.reference to FIELD_OWNER_FIRST_NAME }
        for ((copy, field) in copies) {
          copy.update(field, firstName).addOnFailureListener { e ->
            logRejected(RejectedWrite.OWNER_NAME, e)
          }
        }
      }

  override suspend fun cancelInvite(inviteCode: String): Unit = SessionAccess.operation {
    invites().document(inviteCode).delete().addOnFailureListener { e ->
      reportRejected(RejectedWrite.CANCELLATION, e)
    }
  }

  override suspend fun renewInvite(expired: CareCircleInvite): CareCircleInvite =
      SessionAccess.operation {
        requireValid(expired.details, expired.email)
        val renewed =
            expired.copy(
                inviteCode = CareCircleInvite.generateInviteCode(),
                createdAt = null,
                redeemerUid = null,
                isSynced = false,
            )
        // One batch, so the patient never ends up with both invite codes or neither
        db.batch()
            .set(invites().document(renewed.inviteCode), newInviteFields(renewed))
            .delete(invites().document(expired.inviteCode))
            .commit()
            .addOnFailureListener { e -> reportRejected(RejectedWrite.RENEWAL, e) }
        return@operation renewed
      }

  override suspend fun redeem(
      inviteCode: String,
      caregiverUid: String,
      caregiverEmail: String?,
  ): RedeemResult = SessionAccess.operation {
    val code = CareCircleInvite.normalizeInviteCode(inviteCode)
    // A mistyped invite code is answered at once, without the network
    if (!CareCircleInvite.isWellFormedInviteCode(code)) return@operation RedeemResult.InvalidOrUsed
    return@operation try {
      val result =
          SessionAccess.transaction {
                db.runTransaction { transaction ->
                  redeemIn(transaction, code, caregiverUid, caregiverEmail)
                }
              }
              .await()
      if (result is RedeemResult.Joined) refreshJoinedCircles(caregiverUid)
      result
    } catch (e: FirebaseFirestoreException) {
      // Only a confirmed connection problem is reported as offline. Any rejection, such as reading
      // an unknown, used or expired invite, means the invite code can't be used. Only the error's
      // code is logged, for the same reason as logRejected.
      Log.w(TAG, "Redeeming an invite failed with ${e.code}")
      if (e.code == FirebaseFirestoreException.Code.UNAVAILABLE) RedeemResult.Offline
      else RedeemResult.InvalidOrUsed
    }
  }

  override suspend fun hasJoinedCircle(caregiverUid: String): Boolean = SessionAccess.operation {
    // The phone's copy may not know a circle joined a moment ago: a transaction doesn't update it
    val snapshot =
        try {
          patients(caregiverUid).get(Source.SERVER).await()
        } catch (e: FirebaseFirestoreException) {
          if (e.code != FirebaseFirestoreException.Code.UNAVAILABLE) throw e
          patients(caregiverUid).get(Source.CACHE).await()
        }
    // Offline, an empty copy may only miss a circle joined on another phone: not known yet, so not
    // a "no". "Whose care?" then waits for the server, with Join offered meanwhile
    return@operation !snapshot.isEmpty || snapshot.metadata.isFromCache
  }

  /**
   * Reads [caregiverUid]'s circles from the server once, so the phone's copy knows the circle just
   * joined, also at a later start offline. Only a convenience: a failure is logged and ignored.
   */
  private suspend fun refreshJoinedCircles(caregiverUid: String) {
    try {
      patients(caregiverUid).get(Source.SERVER).await()
    } catch (e: FirebaseFirestoreException) {
      Log.w(TAG, "Couldn't refresh the joined circles after joining", e)
    }
  }

  override suspend fun getCachedJoinedCircles(caregiverUid: String): List<JoinedCareCircle> =
      SessionAccess.operation {
        patients(caregiverUid).get(Source.CACHE).await().documents.map(::joinedFromDocument)
      }

  override fun observeJoinedCircles(caregiverUid: String): Flow<JoinedCircles> =
      SessionAccess.snapshots {
            // INCLUDE: the server confirming the list without changing it changes only the
            // metadata, and would otherwise never be delivered
            val registration =
                patients(caregiverUid).addSnapshotListener(MetadataChanges.INCLUDE) {
                    snapshot,
                    error ->
                  if (error != null) close(error)
                  else if (snapshot != null)
                      trySend(
                          JoinedCircles(
                              snapshot.documents.map(::joinedFromDocument),
                              snapshot.metadata.isFromCache,
                          )
                      )
                }
            awaitClose { registration.remove() }
          }
          // INCLUDE also fires on metadata-only changes that don't change the answer
          .distinctUntilChanged()

  /**
   * Checks the invite [inviteCode] and the caregiver's membership on the server, then writes the
   * member and the caregiver's [JoinedCareCircle] and deletes the invite in [transaction]. A
   * transaction is never applied locally first nor queued offline, so the caregiver never sees a
   * join that the server later undoes. The checks give an answer the caregiver understands; the
   * rules are the real guard.
   */
  private fun redeemIn(
      transaction: Transaction,
      inviteCode: String,
      caregiverUid: String,
      caregiverEmail: String?,
  ): RedeemResult {
    val doc = transaction.get(invites().document(inviteCode))
    val invite = if (doc.exists()) fromDocument(doc) else null
    if (invite == null || invite.ownerUid == caregiverUid || invite.isExpired(Instant.now())) {
      return RedeemResult.InvalidOrUsed
    }
    val member = memberDoc(invite.ownerUid, caregiverUid)
    if (transaction.get(member).exists()) {
      return RedeemResult.AlreadyMember(invite.ownerFirstName)
    }
    transaction
        .set(
            member,
            detailFields(invite.details) +
                mapOf(
                    FIELD_EMAIL to caregiverEmail,
                    FIELD_INVITE_CODE to inviteCode,
                    FIELD_ADDED_AT to FieldValue.serverTimestamp(),
                ),
        )
        .set(
            users()
                .document(caregiverUid)
                .collection(PATIENTS_COLLECTION)
                .document(invite.ownerUid),
            mapOf(
                FIELD_PATIENT_FIRST_NAME to invite.ownerFirstName,
                FIELD_INVITE_CODE to inviteCode,
                FIELD_JOINED_AT to FieldValue.serverTimestamp(),
            ),
        )
        // Used up: the invite code can't be used again, even after the member is removed
        .delete(invites().document(inviteCode))
    return RedeemResult.Joined(invite.ownerUid, invite.ownerFirstName)
  }

  private fun invites() = db.collection(COLLECTION)

  private fun users() = db.collection(UserProfileRepositoryFirestore.COLLECTION)

  private fun patients(caregiverUid: String) =
      users().document(caregiverUid).collection(PATIENTS_COLLECTION)

  private fun memberDoc(ownerUid: String, memberUid: String) =
      users()
          .document(ownerUid)
          .collection(CareCircleRepositoryFirestore.COLLECTION)
          .document(memberUid)

  /**
   * Logs the server rejecting [write] without naming the invite ([logRejected]), and reports it to
   * [rejectedWrites] so the user is told the change was undone.
   */
  private fun reportRejected(write: RejectedWrite, e: Exception) {
    logRejected(write, e)
    rejectedWrites.report()
  }

  private fun requireValid(details: CareCircleMemberDetails, email: String?) {
    require(details.isValid()) { "Invalid care circle member details" }
    // Editing and deleting is only given to a member, never through an invite
    require(details.canEditAndDelete.isEmpty()) { "An invite can't let edit and delete" }
    require(email == null || CareCircleInvite.isValidEmail(email)) { "Invalid email" }
  }

  /** All the fields of a new, unused invite; the server sets the creation time. */
  private fun newInviteFields(invite: CareCircleInvite): Map<String, Any?> =
      detailFields(invite.details) +
          mapOf(
              FIELD_OWNER_UID to invite.ownerUid,
              FIELD_OWNER_FIRST_NAME to invite.ownerFirstName,
              FIELD_EMAIL to invite.email,
              FIELD_CREATED_AT to FieldValue.serverTimestamp(),
              FIELD_REDEEMER_UID to null,
          )

  /** The patient's first name may be missing in a damaged document: shown empty, not dropped. */
  private fun joinedFromDocument(doc: DocumentSnapshot) =
      JoinedCareCircle(
          patientUid = doc.id,
          patientFirstName = doc.get(FIELD_PATIENT_FIRST_NAME) as? String ?: "",
          joinedAt = (doc.get(FIELD_JOINED_AT) as? Timestamp)?.toInstant(),
      )

  /** Reads leniently like the member mapping: only a missing name or owner skips the invite. */
  private fun fromDocument(doc: DocumentSnapshot): CareCircleInvite? {
    val firstName = doc.getString(FIELD_FIRST_NAME)
    val ownerUid = doc.getString(FIELD_OWNER_UID)
    if (firstName.isNullOrBlank() || ownerUid.isNullOrBlank()) {
      logSkippedInvite()
      return null
    }
    val permissions = (doc.get(FIELD_PERMISSIONS) as? List<*>).orEmpty().filterIsInstance<String>()
    val canAdd = (doc.get(FIELD_CAN_ADD) as? List<*>).orEmpty().filterIsInstance<String>()
    return CareCircleInvite(
        inviteCode = doc.id,
        ownerUid = ownerUid,
        ownerFirstName = doc.get(FIELD_OWNER_FIRST_NAME) as? String ?: "",
        details =
            CareCircleMemberDetails(
                firstName = firstName,
                familyName = doc.get(FIELD_FAMILY_NAME) as? String,
                relationship = Relationship.fromName(doc.get(FIELD_RELATIONSHIP) as? String),
                permissions = CarePermission.fromNames(permissions),
                canAdd = CarePermission.fromNames(canAdd),
            ),
        email = doc.get(FIELD_EMAIL) as? String,
        // Pending server timestamps read as null until the write reaches the server
        createdAt = (doc.get(FIELD_CREATED_AT) as? Timestamp)?.toInstant(),
        redeemerUid = doc.get(FIELD_REDEEMER_UID) as? String,
        isSynced = !doc.metadata.hasPendingWrites(),
    )
  }

  companion object {
    /** Top-level collection: the invite code is the secret, not the path. */
    const val COLLECTION = "invites"
    const val FIELD_OWNER_UID = "ownerUid"
    const val FIELD_OWNER_FIRST_NAME = "ownerFirstName"
    const val FIELD_EMAIL = "email"
    const val FIELD_CREATED_AT = "createdAt"
    const val FIELD_REDEEMER_UID = "redeemerUid"
    /** Subcollection of `/users/{caregiverUid}`: the caregiver's [JoinedCareCircle]s. */
    const val PATIENTS_COLLECTION = "patients"
    const val FIELD_PATIENT_FIRST_NAME = "patientFirstName"
    const val FIELD_JOINED_AT = "joinedAt"
    private const val TAG = "CareCircleInviteRepo"

    /**
     * Logs that the server rejected [write]. An invite code works like a password and is the
     * document's ID, so the log says which kind of write failed but never which invite. [e] itself
     * isn't logged because Firestore's error messages may contain the document's path.
     */
    internal fun logRejected(write: RejectedWrite, e: Exception) {
      val reason = (e as? FirebaseFirestoreException)?.code ?: e.javaClass.simpleName
      Log.e(TAG, "The server rejected the ${write.label}; rolled back ($reason)")
    }

    /** Logs a damaged invite without its ID, which is its invite code (see [logRejected]). */
    internal fun logSkippedInvite() {
      Log.e(TAG, "A care circle invite has no first name or owner, skipped")
    }
  }

  /** The writes [logRejected] can log: an enum, so an invite code can't be passed by mistake. */
  internal enum class RejectedWrite(val label: String) {
    CREATION("creation of an invite"),
    UPDATE("update of an invite"),
    CANCELLATION("cancellation of an invite"),
    RENEWAL("renewal of an invite"),
    OWNER_NAME("patient's name for a caregiver or an invite"),
  }
}
