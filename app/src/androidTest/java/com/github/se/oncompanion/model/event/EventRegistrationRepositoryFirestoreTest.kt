// Co-authored-by: Claude Code <noreply@anthropic.com>
package com.github.se.oncompanion.model.event

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.event.EventRegistrationRepositoryFirestore.Companion.COLLECTION
import com.github.se.oncompanion.model.event.EventRegistrationRepositoryFirestore.Companion.FIELD_CONFIRMED_AT
import com.github.se.oncompanion.model.event.EventRegistrationRepositoryFirestore.Companion.USERS_COLLECTION
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.assertEachRejectionIsReported
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import java.time.Duration
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests [EventRegistrationRepositoryFirestore] against the Firestore emulator. Who can read and
 * write confirmations is tested in [EventRegistrationSecurityRulesTest].
 */
@RunWith(AndroidJUnit4::class)
class EventRegistrationRepositoryFirestoreTest {

  private val db
    get() = FirebaseEmulator.firestore

  private val rejectedWrites = RejectedWrites()
  private val repository = EventRegistrationRepositoryFirestore(db, rejectedWrites)
  private lateinit var uid: String

  // Emulator data is shared between runs: each test uses its own events
  private val runId = UUID.randomUUID().toString()
  private val upcomingId = "upcoming-$runId"
  private val otherUpcomingId = "other-upcoming-$runId"
  private val startedId = "started-$runId"

  @Before
  fun setUp(): Unit = runBlocking {
    EmulatorTestData.signOut()
    db.enableNetwork().await()
    addEvent(upcomingId, Instant.now().plus(Duration.ofDays(1)))
    addEvent(otherUpcomingId, Instant.now().plus(Duration.ofDays(2)))
    addEvent(startedId, Instant.now().minus(Duration.ofHours(1)))
    uid = EmulatorTestData.createUser("registration-repo") // stays signed in
  }

  @After
  fun tearDown(): Unit = runBlocking {
    db.enableNetwork().await()
    listOf(upcomingId, otherUpcomingId, startedId).forEach {
      EmulatorTestData.deleteRawDocument("events/$it")
    }
    EmulatorTestData.signOut()
  }

  /** Writes an event bypassing the rules, like an event added from the Firebase console. */
  private suspend fun addEvent(id: String, startAt: Instant) {
    EmulatorTestData.createRawDocument(
        "events",
        id,
        """{"title": {"stringValue": "Gentle yoga"}, "startAt": {"timestampValue": "$startAt"}}""",
    )
  }

  private fun registrations() = db.collection(USERS_COLLECTION).document(uid).collection(COLLECTION)

  /** Waits until [eventId]'s confirmation is observed as [expected]. */
  private suspend fun awaitRegistered(
      eventId: String,
      expected: Boolean,
      repo: EventRegistrationRepository = repository,
  ) {
    withTimeout(10_000) {
      repo.observeRegistration(uid, eventId).first { (it != null) == expected }
    }
  }

  /** Waits until the server has acknowledged (or rejected) every write made on this phone. */
  private suspend fun awaitSynced() {
    withTimeout(10_000) { db.waitForPendingWrites().await() }
  }

  @Test
  fun constantsMatchTheFirestoreLayout() {
    assertEquals("users", USERS_COLLECTION)
    assertEquals("eventRegistrations", COLLECTION)
    assertEquals("confirmedAt", FIELD_CONFIRMED_AT)
  }

  @Test
  fun nothingIsConfirmed_atFirst(): Unit = runBlocking {
    assertFalse(
        withTimeout(10_000) { repository.observeRegistration(uid, upcomingId).first() != null }
    )
  }

  @Test
  fun confirm_isObserved_andSavedOnTheServer_withItsTime(): Unit = runBlocking {
    repository.confirm(uid, upcomingId)

    awaitRegistered(upcomingId, true)
    awaitSynced()
    val saved = registrations().document(upcomingId).get(Source.SERVER).await()
    assertEquals(setOf(FIELD_CONFIRMED_AT), saved.data?.keys)
    assertNotNull(saved.getTimestamp(FIELD_CONFIRMED_AT))
    assertEquals("an accepted write is not reported", 0, rejectedWrites.unseen.value)
  }

  @Test
  fun confirmingTwice_keepsOneConfirmation(): Unit = runBlocking {
    repository.confirm(uid, upcomingId)
    repository.confirm(uid, upcomingId)
    awaitSynced()

    val saved = registrations().get(Source.SERVER).await()
    assertEquals(listOf(upcomingId), saved.documents.map { it.id })
  }

  @Test
  fun remove_isObserved_andLeavesOtherConfirmations(): Unit = runBlocking {
    repository.confirm(uid, upcomingId)
    repository.confirm(uid, otherUpcomingId)
    awaitSynced()

    repository.remove(uid, upcomingId)

    awaitRegistered(upcomingId, false)
    awaitSynced()
    val saved = registrations().get(Source.SERVER).await()
    assertEquals(listOf(otherUpcomingId), saved.documents.map { it.id })
    assertEquals("an accepted write is not reported", 0, rejectedWrites.unseen.value)
  }

  @Test
  fun startedEvent_isRolledBack_whenTheServerRejectsIt(): Unit = runBlocking {
    // Offline, so the confirmation is observed on the phone before the server can reject it
    db.disableNetwork().await()
    repository.confirm(uid, startedId)
    awaitRegistered(startedId, true)

    db.enableNetwork().await()
    awaitRegistered(startedId, false)
  }

  @Test
  fun everyWriteTheServerRejects_isReported(): Unit = runBlocking {
    assertEachRejectionIsReported(
        db,
        rejectedWrites,
        listOf(
            "the confirmation of an event that has started" to
                {
                  repository.confirm(uid, startedId)
                },
            "the removal of someone else's confirmation" to
                {
                  repository.remove("someone-else-$runId", upcomingId)
                },
        ),
    )
  }

  @Test
  fun offline_confirmAndRemoveWork_andSyncLater(): Unit = runBlocking {
    db.disableNetwork().await()

    // confirm and remove don't suspend: they return without waiting for the server
    repository.confirm(uid, upcomingId)
    awaitRegistered(upcomingId, true)
    repository.confirm(uid, otherUpcomingId)
    repository.remove(uid, otherUpcomingId)
    awaitRegistered(otherUpcomingId, false)

    db.enableNetwork().await()
    awaitSynced()
    val saved = registrations().get(Source.SERVER).await()
    assertEquals(listOf(upcomingId), saved.documents.map { it.id })
  }

  @Test
  fun offline_removingASyncedConfirmation_deletesItOnTheServerLater(): Unit = runBlocking {
    repository.confirm(uid, upcomingId)
    awaitSynced()
    db.disableNetwork().await()

    repository.remove(uid, upcomingId)
    awaitRegistered(upcomingId, false)

    db.enableNetwork().await()
    awaitSynced()
    assertTrue(registrations().get(Source.SERVER).await().isEmpty)
  }

  @Test
  fun offline_confirmation_isRolledBack_whenTheEventStartsBeforeItSyncs(): Unit = runBlocking {
    db.disableNetwork().await()
    repository.confirm(uid, upcomingId)
    awaitRegistered(upcomingId, true)

    // The event starts while the phone is still offline
    EmulatorTestData.replaceRawDocument(
        "events",
        upcomingId,
        """{"title": {"stringValue": "Gentle yoga"}, """ +
            """"startAt": {"timestampValue": "${Instant.now().minus(Duration.ofMinutes(5))}"}}""",
    )

    db.enableNetwork().await()
    awaitRegistered(upcomingId, false)
    assertTrue(registrations().get(Source.SERVER).await().isEmpty)
  }

  /** Waits until the ids of [uid]'s confirmed events are observed as [expected]. */
  private suspend fun awaitRegisteredIds(expected: Set<String>) {
    withTimeout(10_000) { repository.observeRegisteredEventIds(uid).first { it == expected } }
  }

  @Test
  fun registeredEventIds_areEmpty_atFirst(): Unit = runBlocking {
    assertEquals(
        emptySet<String>(),
        withTimeout(10_000) { repository.observeRegisteredEventIds(uid).first() },
    )
  }

  /**
   * Waits for the next value of one running collection that satisfies [predicate]. Unlike
   * [awaitRegisteredIds], which starts a new listener each time, it follows a single listener
   * through several changes.
   */
  private suspend fun <T> ReceiveChannel<T>.awaitNext(predicate: (T) -> Boolean): T =
      withTimeout(10_000) {
        var value = receive()
        while (!predicate(value)) value = receive()
        value
      }

  @Test
  fun registeredEventIds_followConfirmAndRemove(): Unit = runBlocking {
    // One collection follows every change, as Planning does while it stays open
    val ids = repository.observeRegisteredEventIds(uid).produceIn(this)
    ids.awaitNext { it.isEmpty() }

    repository.confirm(uid, upcomingId)
    repository.confirm(uid, otherUpcomingId)
    ids.awaitNext { it == setOf(upcomingId, otherUpcomingId) }

    repository.remove(uid, upcomingId)
    ids.awaitNext { it == setOf(otherUpcomingId) }
    ids.cancel()
  }

  @Test
  fun registeredEventIds_offline_includeAConfirmationNotSyncedYet(): Unit = runBlocking {
    db.disableNetwork().await()

    repository.confirm(uid, upcomingId)

    awaitRegisteredIds(setOf(upcomingId))
  }

  @Test
  fun registeredEventIds_keepAConfirmation_afterItsEventIsOver(): Unit = runBlocking {
    repository.confirm(uid, upcomingId)
    awaitSynced()

    // The event took place two days ago: the event page hides its confirmation, Planning doesn't
    EmulatorTestData.replaceRawDocument(
        "events",
        upcomingId,
        """{"title": {"stringValue": "Gentle yoga"}, """ +
            """"startAt": {"timestampValue": "${Instant.now().minus(Duration.ofDays(2))}"}}""",
    )

    awaitRegisteredIds(setOf(upcomingId))
  }

  @Test
  fun registeredEventIds_ofSomeoneWhoDoesNotShareThem_fail(): Unit = runBlocking {
    // Not in that user's care circle: the rules deny the read, and the flow reports it
    val error = runCatching {
      withTimeout(10_000) { repository.observeRegisteredEventIds("not-shared-$runId").collect {} }
    }
        .exceptionOrNull()

    assertEquals(
        FirebaseFirestoreException.Code.PERMISSION_DENIED,
        (error as? FirebaseFirestoreException)?.code,
    )
  }

  @Test
  fun defaultConstructor_usesTheSharedInstance(): Unit = runBlocking {
    val shared = EventRegistrationRepositoryFirestore()
    shared.confirm(uid, upcomingId)
    awaitRegistered(upcomingId, true, shared)
    // Accepted before tearDown deletes the event: a rejection here would reach the app-wide count
    // and show its snackbar over the buttons of a later AppNavHost test
    awaitSynced()
  }

  @Test
  fun invalidIds_areRejected() {
    assertThrows(IllegalArgumentException::class.java) {
      repository.observeRegistration(uid, "a/b")
    }
    assertThrows(IllegalArgumentException::class.java) { repository.confirm("", upcomingId) }
    assertThrows(IllegalArgumentException::class.java) { repository.remove(uid, " ") }
    assertThrows(IllegalArgumentException::class.java) { repository.observeRegisteredEventIds("") }
  }

  // ---- a caregiver the patient lets remove confirmations ----

  /** Carol, in the patient's circle, may confirm and remove their registrations. Her uid. */
  private suspend fun carolMayRemoveRegistrations(): String {
    val carolUid = EmulatorTestData.createUser("registration-carol")
    EmulatorTestData.replaceRawDocument(
        "users/$uid/circle",
        carolUid,
        """{"firstName": {"stringValue": "Carol"},
            "relationship": {"stringValue": "SISTER"},
            "permissions": {"arrayValue": {"values": [{"stringValue": "EVENTS"}]}},
            "canAdd": {"arrayValue": {"values": [{"stringValue": "EVENTS"}]}},
            "canEditAndDelete": {"arrayValue": {"values": [{"stringValue": "EVENTS"}]}},
            "inviteCode": {"stringValue": "ABCDEFGHJK"}}""",
    )
    return carolUid
  }

  /** Carol's notice that she removed the patient's registration for [eventId]. */
  private fun removalNotice(eventId: String, carolUid: String) =
      CircleNotification(
          kind = NotificationKind.REGISTRATION_REMOVED,
          itemId = eventId,
          actorUid = carolUid,
          actorFirstName = "Carol",
          createdAt = Instant.now(),
      )

  /** The patient's notification [id] as the server has it, read as the patient. */
  private suspend fun patientsNotification(id: String): DocumentSnapshot =
      withTimeout(10_000) {
        db.collection("users/$uid/notifications").document(id).get(Source.SERVER).await()
      }

  @Test
  fun aCaregiversRemoval_andItsNotice_areOneWrite_sentAgainAfterANewConfirmation(): Unit =
      runBlocking {
        val carolUid = carolMayRemoveRegistrations()
        val news = "REGISTRATION_REMOVED_$upcomingId"
        val sent = mutableListOf<Timestamp?>()
        for (time in 1..2) {
          EmulatorTestData.signIn("registration-repo")
          repository.confirm(uid, upcomingId)
          awaitSynced()
          EmulatorTestData.signIn("registration-carol")
          repository.remove(uid, upcomingId, removalNotice(upcomingId, carolUid))
          awaitSynced()
          assertFalse(registrations().document(upcomingId).get(Source.SERVER).await().exists())
          EmulatorTestData.signIn("registration-repo")
          val notice = patientsNotification(news)
          assertEquals("Carol", notice.getString("actorFirstName"))
          assertFalse(notice.contains("title"))
          sent += notice.getTimestamp("createdAt")
        }
        // Removed again after a newer confirmation: the news came again
        assertTrue(sent[1]!! > sent[0]!!)
        assertEquals(0, rejectedWrites.unseen.value)

        // A retry, once it is removed: the server refuses it and keeps the news as it was
        EmulatorTestData.signIn("registration-carol")
        repository.remove(uid, upcomingId, removalNotice(upcomingId, carolUid))
        withTimeout(10_000) { rejectedWrites.unseen.first { it == 1 } }
        EmulatorTestData.signIn("registration-repo")
        assertEquals(sent[1], patientsNotification(news).getTimestamp("createdAt"))
      }

  @Test
  fun aRefusedNotice_keepsTheRegistration(): Unit = runBlocking {
    repository.confirm(uid, upcomingId)
    awaitSynced()
    val carolUid = carolMayRemoveRegistrations()
    EmulatorTestData.signIn("registration-carol")

    // Signed with someone else's uid: the server refuses the removal with it
    repository.remove(uid, upcomingId, removalNotice(upcomingId, carolUid).copy(actorUid = uid))
    withTimeout(10_000) { rejectedWrites.unseen.first { it == 1 } }

    EmulatorTestData.signIn("registration-repo")
    assertTrue(registrations().document(upcomingId).get(Source.SERVER).await().exists())
  }

  @Test
  fun aNoticeThatIsntThisRemoval_isRefusedLocally_andNothingIsRemoved(): Unit = runBlocking {
    repository.confirm(uid, upcomingId)
    awaitSynced()
    val notice = removalNotice(upcomingId, "carol")

    for (wrong in
        listOf(
            notice.copy(itemId = otherUpcomingId),
            notice.copy(kind = NotificationKind.EVENT_CONFIRMED),
            notice.copy(actorFirstName = " "),
        )) {
      val result = runCatching { repository.remove(uid, upcomingId, wrong) }
      assertTrue(result.exceptionOrNull() is IllegalArgumentException)
    }
    assertTrue(registrations().document(upcomingId).get(Source.SERVER).await().exists())
  }
}
