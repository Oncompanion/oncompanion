// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.notification

import android.util.Log
import com.github.se.oncompanion.demo.DemoBuild
import com.github.se.oncompanion.model.session.SessionAccess
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.WriteBatch
import java.time.Instant
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow

/**
 * [NotificationRepository] backed by Cloud Firestore: a notification is one document at
 * `/users/{uid}/notifications/{kind}_{itemId}`, written by the caregiver's phone.
 *
 * The user reads only their own, by the path, and may only mark them seen; a caregiver may only
 * create one about their own item still waiting for the patient (firestore.rules). Firestore
 * deletes each one through a TTL policy on `expiresAt`.
 *
 * @param clock the current time: the 7-day window of the reads and the expiry of a new notification
 */
class NotificationRepositoryFirestore(
    private val dbProvider: () -> FirebaseFirestore = SessionAccess::firestore,
    private val clock: () -> Instant = Instant::now,
) : NotificationRepository {

  /** Uses the given [FirebaseFirestore] instance, e.g. one connected to the emulator. */
  constructor(
      db: FirebaseFirestore,
      clock: () -> Instant = Instant::now,
  ) : this({ db }, clock)

  // Firestore is only accessed when first used, so screens can create this repository (e.g. as a
  // ViewModel default) where Firebase isn't initialized, like unit tests
  private val db: FirebaseFirestore
    get() = dbProvider()

  override fun observeRecent(uid: String): Flow<List<CircleNotification>> =
      SessionAccess.snapshots {
            // Firestore's TTL can take a day to delete them: don't even read the older ones
            // Demo build: nor those from before the demo's last reset on this phone
            val since =
                Timestamp(
                    listOfNotNull(
                            clock().minus(CircleNotification.KEPT_FOR),
                            DemoBuild.historyStart(),
                        )
                        .max()
                )
            val registration =
                notifications(uid)
                    .whereGreaterThan(FIELD_CREATED_AT, since)
                    .orderBy(FIELD_CREATED_AT, Query.Direction.DESCENDING)
                    .addSnapshotListener { snapshot, error ->
                      if (error != null) {
                        close(error)
                      } else if (snapshot != null) {
                        trySend(snapshot.documents.mapNotNull(::toNotification))
                      }
                    }
            awaitClose { registration.remove() }
          }
          // The cutoff above is only read once: those that turn 7 days old while shown leave too
          .keepRecent(clock)
          // Demo build: and those from before a reset made while shown
          .let { DemoBuild.sinceLastReset(it) { notification -> notification.createdAt } }

  override suspend fun notify(recipientUid: String, notification: CircleNotification): Unit =
      SessionAccess.operation {
        require(notification.isValid()) { "Invalid notification" }
        db.batch()
            .addNotification(db, recipientUid, notification, clock())
            .commit()
            .addOnFailureListener { e ->
              // Expected when it was already sent. Not the message: it holds the document path
              Log.w(
                  TAG,
                  "The server refused notification ${notification.id}: ${e.javaClass.simpleName}",
              )
            }
      }

  override suspend fun markSeen(uid: String, ids: Collection<String>): Unit =
      SessionAccess.operation {
        // One write each, not a batch: one that no longer exists would make a batch fail whole
        for (id in ids) {
          notifications(uid).document(id).update(FIELD_SEEN, true).addOnFailureListener { e ->
            // Not the message: it holds the document path. Nothing to tell the user, who only
            // sees the notification as unseen again
            Log.w(
                TAG,
                "The server refused marking notification $id seen: ${e.javaClass.simpleName}",
            )
          }
        }
      }

  private fun notifications(uid: String) =
      db.collection(USERS).document(uid).collection(NOTIFICATIONS)

  /**
   * The notification in [doc], or `null` if it can't be read (e.g. a kind this app doesn't know).
   */
  private fun toNotification(doc: DocumentSnapshot): CircleNotification? {
    val kind =
        NotificationKind.entries.firstOrNull { it.name == doc.getString(FIELD_KIND) } ?: return null
    return CircleNotification(
        kind = kind,
        itemId = doc.getString(FIELD_ITEM_ID) ?: return null,
        actorUid = doc.getString(FIELD_ACTOR_UID) ?: return null,
        actorFirstName = doc.getString(FIELD_ACTOR_FIRST_NAME) ?: return null,
        createdAt = doc.getTimestamp(FIELD_CREATED_AT)?.toInstant() ?: return null,
        seen = doc.getBoolean(FIELD_SEEN) ?: false,
        title = (doc.get(FIELD_TITLE) as? List<*>)?.filterIsInstance<String>().orEmpty(),
        date = doc.getTimestamp(FIELD_DATE)?.toInstant(),
    )
  }

  internal companion object {
    /**
     * Adds [notification] for [recipientUid] to this write, with its marker: the rules accept a
     * notification only once, ever, or for a kind that can be sent again, when its item is newer
     * than the marker's time of sending. A deletion's notification goes in the same write as the
     * deletion, which the rules require. [now] is the phone's time, from which it expires.
     */
    fun WriteBatch.addNotification(
        db: FirebaseFirestore,
        recipientUid: String,
        notification: CircleNotification,
        now: Instant,
    ): WriteBatch {
      val user = db.collection(USERS).document(recipientUid)
      return set(
              user.collection(NOTIFICATIONS).document(notification.id),
              mapOf(
                  FIELD_KIND to notification.kind.name,
                  FIELD_ITEM_ID to notification.itemId,
                  FIELD_ACTOR_UID to notification.actorUid,
                  FIELD_ACTOR_FIRST_NAME to notification.actorFirstName,
                  FIELD_CREATED_AT to FieldValue.serverTimestamp(),
                  // From the phone's clock: synced late, it expires sooner, never later (rules)
                  FIELD_EXPIRES_AT to Timestamp(now.plus(CircleNotification.KEPT_FOR)),
                  FIELD_SEEN to false,
              ) +
                  // A deletion keeps what the patient will no longer find (rules: only it)
                  if (notification.kind.action == NotificationAction.DELETED) {
                    mapOf(
                        FIELD_TITLE to notification.title,
                        FIELD_DATE to notification.date?.let(::Timestamp),
                    )
                  } else emptyMap(),
          )
          .set(
              user.collection(NOTIFICATIONS_SENT).document(notification.id),
              if (notification.kind.canBeSentAgain) {
                mapOf(FIELD_SENT_AT to FieldValue.serverTimestamp())
              } else emptyMap(),
          )
    }

    private const val TAG = "NotificationRepository"
    private const val USERS = "users"
    private const val NOTIFICATIONS = "notifications"
    private const val NOTIFICATIONS_SENT = "notificationsSent"
    private const val FIELD_KIND = "kind"
    private const val FIELD_ITEM_ID = "itemId"
    private const val FIELD_ACTOR_UID = "actorUid"
    private const val FIELD_ACTOR_FIRST_NAME = "actorFirstName"
    private const val FIELD_CREATED_AT = "createdAt"
    private const val FIELD_EXPIRES_AT = "expiresAt"
    private const val FIELD_SENT_AT = "sentAt"
    private const val FIELD_SEEN = "seen"
    private const val FIELD_TITLE = "title"
    private const val FIELD_DATE = "date"
  }
}
