// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.model.reminder

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.event.*
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.assertReturnsWithoutServer
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** The finite recovery reads use only cached confirmed events and the account's own preferences. */
@RunWith(AndroidJUnit4::class)
class EventCacheRestorationFirestoreTest {
  @Test
  fun cachedEventsConfirmationsAndPreferencesReturnWithoutNetwork_andRespectSessionGate() =
      runBlocking {
        val db = FirebaseEmulator.firestore
        val owner = EmulatorTestData.createUser("event-cache")
        val id = "event-cache-${UUID.randomUUID()}"
        val starts = Instant.now().plusSeconds(86400)
        val events = EventRepositoryFirestore(db)
        val registrations = EventRegistrationRepositoryFirestore(db)
        val preferences = NotificationPreferencesRepositoryFirestore({ db })
        try {
          EmulatorTestData.createRawDocument(
              "events",
              id,
              """{"title":{"stringValue":"Fictional cache workshop"},"place":{"stringValue":"Community room"},
          "summary":{"stringValue":"Summary"},"description":{"stringValue":"Description"},
          "startAt":{"timestampValue":"$starts"}}""",
          )
          events.getEvent(id)
          registrations.confirm(owner, id)
          preferences.set(owner, NotificationCategory.EVENTS, false)
          db.waitForPendingWrites().await()
          registrations.observeRegisteredEventIds(owner).first { id in it }
          preferences.observe(owner).first { !it.events }
          db.disableNetwork().await()
          assertReturnsWithoutServer("Event recovery cache reads") {
            assertEquals(setOf(id), registrations.getCachedRegisteredEventIds(owner))
            assertEquals(
                "Fictional cache workshop",
                events.getCachedEvents(setOf(id)).single().title,
            )
            assertFalse(preferences.getCached(owner).events)
            assertTrue(events.getCachedEvents(emptySet()).isEmpty())
          }
          SessionAccess.block()
          try {
            registrations.getCachedRegisteredEventIds(owner)
            fail("closed session")
          } catch (_: IllegalStateException) {}
          try {
            events.getCachedEvents(setOf(id))
            fail("closed session")
          } catch (_: IllegalStateException) {}
          try {
            preferences.getCached(owner)
            fail("closed session")
          } catch (_: IllegalStateException) {}
          SessionAccess.reopen()
          for (invalid in listOf("", " ", "bad/id")) {
            try {
              events.getCachedEvents(setOf(invalid))
              fail("invalid event id must be rejected")
            } catch (_: IllegalArgumentException) {}
          }
        } finally {
          SessionAccess.reopen()
          db.enableNetwork().await()
          EmulatorTestData.deleteRawDocument("events/$id")
          FirebaseEmulator.auth.signOut()
        }
      }

  @Test
  fun cachedDeletionIsOmitted_butAnUnknownEventNeverLooksDeleted() = runBlocking {
    val db = FirebaseEmulator.firestore
    EmulatorTestData.createUser("deleted-event-cache")
    val deletedId = "deleted-event-${UUID.randomUUID()}"
    val unknownId = "unknown-event-${UUID.randomUUID()}"
    val events = EventRepositoryFirestore(db)
    try {
      // A server-confirmed absence is cached; an ID never read has no such evidence.
      assertFalse(db.collection("events").document(deletedId).get(Source.SERVER).await().exists())
      db.disableNetwork().await()
      assertReturnsWithoutServer("Confirmed event deletion") {
        assertTrue(events.getCachedEvents(setOf(deletedId)).isEmpty())
      }
      assertReturnsWithoutServer("Unknown event cache read") {
        try {
          events.getCachedEvents(setOf(unknownId))
          fail("Unknown cache data must not silently cancel a reminder")
        } catch (error: FirebaseFirestoreException) {
          assertEquals(FirebaseFirestoreException.Code.UNAVAILABLE, error.code)
        }
      }
    } finally {
      db.enableNetwork().await()
      FirebaseEmulator.auth.signOut()
    }
  }
}
