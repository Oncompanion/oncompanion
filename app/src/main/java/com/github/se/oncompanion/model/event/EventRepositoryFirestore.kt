// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>
package com.github.se.oncompanion.model.event

import android.util.Log
import com.github.se.oncompanion.model.session.SessionAccess
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.tasks.await

/**
 * [EventRepository] backed by Cloud Firestore, documents at `/events/{id}`. Events are the same for
 * every user and are added from the Firebase console, so this repository only reads them.
 *
 * Reads go through Firestore's local cache, so events loaded once stay available offline. Times are
 * stored as instants and shown in the phone's time zone.
 *
 * @param clock the current time, to leave out past events
 * @param zone the time zone events are shown in
 */
class EventRepositoryFirestore(
    private val dbProvider: () -> FirebaseFirestore = SessionAccess::firestore,
    private val clock: Clock = Clock.systemUTC(),
    private val zone: () -> ZoneId = ZoneId::systemDefault,
) : EventRepository {

  /** Uses the given [FirebaseFirestore] instance, e.g. one connected to the emulator. */
  constructor(
      db: FirebaseFirestore,
      clock: Clock = Clock.systemUTC(),
      zone: () -> ZoneId = ZoneId::systemDefault,
  ) : this({ db }, clock, zone)

  // Firestore is only accessed when first used, so screens can create this repository (e.g. as a
  // ViewModel default) where Firebase isn't initialized, like unit tests
  private val db: FirebaseFirestore
    get() = dbProvider()

  override fun getUpcomingEvents(): Flow<List<Event>> = observe {
    eventsByStart().whereGreaterThanOrEqualTo(FIELD_START_AT, Timestamp(clock.instant()))
  }

  override fun observeEvents(from: Instant, until: Instant): Flow<List<Event>> = observe {
    eventsByStart()
        .whereGreaterThanOrEqualTo(FIELD_START_AT, Timestamp(from))
        .whereLessThan(FIELD_START_AT, Timestamp(until))
  }

  /** The events, soonest first. Filtering on the same field only needs the automatic index. */
  private fun eventsByStart(): Query =
      db.collection(COLLECTION).orderBy(FIELD_START_AT, Query.Direction.ASCENDING)

  /**
   * Emits the events [query] finds, and again when they change. The query is built when the flow is
   * collected, so Firestore is reached (and "now" read) only then.
   */
  private fun observe(query: () -> Query): Flow<List<Event>> = SessionAccess.snapshots {
    val registration =
        query().addSnapshotListener { snapshot, error ->
          // Firestore gives either a snapshot or an error
          if (snapshot != null) trySend(snapshot.documents.mapNotNull(::fromDocument))
          else close(error)
        }
    awaitClose { registration.remove() }
  }

  /**
   * Reads cached [ids] without inferring deletion from unreadable content.
   *
   * @throws IllegalStateException if an existing document cannot be decoded.
   */
  override suspend fun getCachedEvents(ids: Set<String>): List<Event> = SessionAccess.operation {
    // Unknown cache entries fail the whole pass: absence must not silently cancel a known alarm.
    ids.mapNotNull { id ->
      require(id.isNotBlank() && '/' !in id) { "Invalid event id" }
      val doc = db.collection(COLLECTION).document(id).get(Source.CACHE).await()
      if (doc.exists()) checkNotNull(fromDocument(doc)) { "Cached event data is unreadable" }
      else null
    }
  }

  override suspend fun getEvent(id: String): Event? = SessionAccess.operation {
    val doc = db.collection(COLLECTION).document(id).get().await()
    return@operation if (doc.exists()) fromDocument(doc) else null
  }

  override fun observeEvent(id: String): Flow<EventLookup> =
      SessionAccess.snapshots {
            // INCLUDE: the server confirming a missing document changes no document, only the
            // metadata, and would otherwise never be delivered
            val registration =
                db.collection(COLLECTION).document(id).addSnapshotListener(
                    MetadataChanges.INCLUDE
                ) { snapshot, error ->
                  // Firestore gives either a snapshot or an error
                  if (snapshot != null) trySend(lookupOf(snapshot)) else close(error)
                }
            awaitClose { registration.remove() }
          }
          // INCLUDE also fires on metadata-only changes that don't change the answer
          .distinctUntilChanged()

  /** What [snapshot] says of its event: only the server can say it is gone. */
  private fun lookupOf(snapshot: DocumentSnapshot): EventLookup =
      when {
        snapshot.exists() -> fromDocument(snapshot)?.let(EventLookup::Found) ?: EventLookup.Gone
        // Missing from the cache alone isn't missing: offline, the event may well exist
        snapshot.metadata.isFromCache -> EventLookup.NotOnPhone
        else -> EventLookup.Gone
      }

  /** The event in [doc], or null (logged) if a required field is missing or has the wrong type. */
  private fun fromDocument(doc: DocumentSnapshot): Event? =
      try {
        Event(
            id = doc.id,
            title = doc.getString(FIELD_TITLE)!!,
            place = doc.getString(FIELD_PLACE)!!,
            startDateTime = doc.getTimestamp(FIELD_START_AT)!!.toLocalDateTime(),
            endDateTime = doc.getTimestamp(FIELD_END_AT)?.toLocalDateTime(),
            category = doc.getString(FIELD_CATEGORY),
            summary = doc.getString(FIELD_SUMMARY)!!,
            description = doc.getString(FIELD_DESCRIPTION)!!,
            // Optional: a link of the wrong type is left out instead of hiding the event
            websiteUrl = webLinkOrNull(doc.get(FIELD_WEBSITE_URL) as? String),
        )
      } catch (e: RuntimeException) {
        // One bad document from the console shouldn't hide the other events
        Log.e(TAG, "Malformed event document ${doc.id}, skipped", e)
        null
      }

  private fun Timestamp.toLocalDateTime(): LocalDateTime =
      LocalDateTime.ofInstant(toInstant(), zone())

  companion object {
    const val COLLECTION = "events"
    const val FIELD_TITLE = "title"
    const val FIELD_PLACE = "place"
    const val FIELD_START_AT = "startAt"
    const val FIELD_END_AT = "endAt"
    const val FIELD_CATEGORY = "category"
    const val FIELD_SUMMARY = "summary"
    const val FIELD_DESCRIPTION = "description"
    const val FIELD_WEBSITE_URL = "websiteUrl"
    private const val TAG = "EventRepository"
  }
}
