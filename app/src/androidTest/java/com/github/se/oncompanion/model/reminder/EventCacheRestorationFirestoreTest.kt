// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.model.reminder

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.github.se.oncompanion.domain.reminder.ReminderRestoration
import com.github.se.oncompanion.domain.reminder.RestoreReminders
import com.github.se.oncompanion.domain.reminder.installReminderRuntime
import com.github.se.oncompanion.model.event.*
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.assertReturnsWithoutServer
import com.github.se.oncompanion.utils.hasRegisteredAlarm
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import java.io.FileInputStream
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
  fun malformedExistingCachedEventsRequestRetry_withoutCancellingKnownReminders() = runBlocking {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val instrumentation = InstrumentationRegistry.getInstrumentation()
    if (Build.VERSION.SDK_INT >= 33)
        instrumentation.uiAutomation.grantRuntimePermission(
            context.packageName,
            Manifest.permission.POST_NOTIFICATIONS,
        )
    if (Build.VERSION.SDK_INT >= 31)
        instrumentation.uiAutomation
            .executeShellCommand("appops set ${context.packageName} SCHEDULE_EXACT_ALARM allow")
            .use { FileInputStream(it.fileDescriptor).readBytes() }
    val db = FirebaseEmulator.firestore
    val owner = EmulatorTestData.createUser("malformed-event-cache")
    EmulatorTestData.createProfile("PATIENT")
    installReminderRuntime(context)
    val id = "malformed-cache-${UUID.randomUUID()}"
    val key = ReminderKey(owner, "event", id)
    val starts = Instant.now().plusSeconds(10800)
    fun fields(description: String) =
        """{"title":{"stringValue":"Fictional workshop"},"place":{"stringValue":"Community room"},
        "summary":{"stringValue":"Summary"},"startAt":{"timestampValue":"$starts"}$description}"""
    val events = EventRepositoryProvider.repository
    val restorer = RestoreReminders()
    try {
      EmulatorTestData.createRawDocument(
          "events",
          id,
          fields(",\"description\":{\"stringValue\":\"Description\"}"),
      )
      events.getEvent(id)
      EventRegistrationRepositoryProvider.repository.confirm(owner, id)
      NotificationPreferencesRepositoryProvider.repository.set(
          owner,
          NotificationCategory.EVENTS,
          true,
      )
      db.waitForPendingWrites().await()
      assertEquals(
          ReminderRestoration.COMPLETE,
          restorer(),
      )
      val receipt = EventReminderPlansProvider.repository.read(owner)
      assertTrue(hasRegisteredAlarm(key))
      for (invalid in listOf("", ",\"description\":{\"integerValue\":\"17\"}")) {
        EmulatorTestData.deleteRawDocument("events/$id")
        EmulatorTestData.createRawDocument("events", id, fields(invalid))
        assertTrue(db.collection("events").document(id).get(Source.SERVER).await().exists())
        db.disableNetwork().await()
        try {
          assertReturnsWithoutServer("Malformed cached event recovery") {
            try {
              events.getCachedEvents(setOf(id))
              fail("Existing malformed data is not deletion")
            } catch (_: IllegalStateException) {}
            assertEquals(
                ReminderRestoration.RETRY,
                restorer(),
            )
            assertEquals(receipt, EventReminderPlansProvider.repository.read(owner))
            assertTrue(hasRegisteredAlarm(key))
          }
        } finally {
          db.enableNetwork().await()
        }
      }
    } finally {
      ReminderSchedulerProvider.scheduler.cancel(key)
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
