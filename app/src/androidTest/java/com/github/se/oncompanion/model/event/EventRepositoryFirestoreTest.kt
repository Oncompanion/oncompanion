// Co-authored-by: Claude Code <noreply@anthropic.com>
package com.github.se.oncompanion.model.event

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.event.EventRepositoryFirestore.Companion.COLLECTION
import com.github.se.oncompanion.model.event.EventRepositoryFirestore.Companion.FIELD_CATEGORY
import com.github.se.oncompanion.model.event.EventRepositoryFirestore.Companion.FIELD_DESCRIPTION
import com.github.se.oncompanion.model.event.EventRepositoryFirestore.Companion.FIELD_END_AT
import com.github.se.oncompanion.model.event.EventRepositoryFirestore.Companion.FIELD_PLACE
import com.github.se.oncompanion.model.event.EventRepositoryFirestore.Companion.FIELD_START_AT
import com.github.se.oncompanion.model.event.EventRepositoryFirestore.Companion.FIELD_SUMMARY
import com.github.se.oncompanion.model.event.EventRepositoryFirestore.Companion.FIELD_TITLE
import com.github.se.oncompanion.model.event.EventRepositoryFirestore.Companion.FIELD_WEBSITE_URL
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.google.firebase.firestore.FirebaseFirestoreException
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests [EventRepositoryFirestore] against the Firestore emulator. Who can read events is tested in
 * [EventSecurityRulesTest].
 *
 * `/events` is shared by every test run and emulator data is never wiped, so each test only looks
 * at the events it created (unique ids) and deletes them afterwards.
 */
@RunWith(AndroidJUnit4::class)
class EventRepositoryFirestoreTest {

  private val db
    get() = FirebaseEmulator.firestore

  // Whole seconds, so times read back from Firestore compare equal
  private val now = Instant.now().truncatedTo(ChronoUnit.SECONDS)
  private val repository = EventRepositoryFirestore(db, Clock.fixed(now, ZoneOffset.UTC), ::utc)
  private val runId = UUID.randomUUID().toString()
  private val created = mutableListOf<String>()

  @Before
  fun setUp(): Unit = runBlocking {
    EmulatorTestData.signOut()
    db.enableNetwork().await()
    EmulatorTestData.createUser("sam") // events can only be read when signed in
  }

  @After
  fun tearDown(): Unit = runBlocking {
    db.enableNetwork().await()
    created.forEach { EmulatorTestData.deleteRawDocument("$COLLECTION/$it") }
    FirebaseEmulator.auth.signOut()
  }

  /** A unique id for [name], so this run never sees another run's events. */
  private fun id(name: String) = "$name-$runId"

  /**
   * Writes an event bypassing the rules, like an event added from the Firebase console. A null
   * field is left out of the document. With [replace], it overwrites the event, like an edit in the
   * console.
   */
  private suspend fun addEvent(
      name: String,
      startAt: Any? = now.plus(Duration.ofDays(1)),
      endAt: Any? = null,
      title: Any? = "Gentle yoga",
      place: Any? = "Wellness center",
      category: Any? = null,
      summary: Any? = "Short summary",
      description: Any? = "Full description",
      websiteUrl: Any? = null,
      replace: Boolean = false,
  ) {
    val fields =
        mapOf(
                FIELD_TITLE to title,
                FIELD_PLACE to place,
                FIELD_START_AT to startAt,
                FIELD_END_AT to endAt,
                FIELD_CATEGORY to category,
                FIELD_SUMMARY to summary,
                FIELD_DESCRIPTION to description,
                FIELD_WEBSITE_URL to websiteUrl,
            )
            .filterValues { it != null }
    val json = JSONObject()
    fields.forEach { (key, value) -> json.put(key, restValue(value!!)) }
    withTimeout(10_000) {
      if (replace) EmulatorTestData.replaceRawDocument(COLLECTION, id(name), json.toString())
      else EmulatorTestData.createRawDocument(COLLECTION, id(name), json.toString())
    }
    created += id(name)
  }

  /** [value] in the Firestore REST format, e.g. {"stringValue": "Gentle yoga"}. */
  private fun restValue(value: Any): JSONObject =
      when (value) {
        is String -> JSONObject().put("stringValue", value)
        is Int -> JSONObject().put("integerValue", value.toString())
        is Instant -> JSONObject().put("timestampValue", value.toString())
        else -> error("Unsupported test value: $value")
      }

  /**
   * Waits until the upcoming events of this test are [expected], in this order. The first result of
   * a query can come from the local cache, which doesn't know yet the events written on the server
   * by [addEvent]: the server's answer follows right after.
   */
  private suspend fun assertUpcomingIds(
      expected: List<String>,
      repo: EventRepository = repository,
  ) {
    var last: List<String>? = null
    try {
      withTimeout(10_000) {
        repo
            .getUpcomingEvents()
            .map { events -> events.map { it.id }.filter { it in created } }
            .first { ids -> ids.also { last = it } == expected }
      }
    } catch (e: TimeoutCancellationException) {
      assertEquals("Upcoming events never matched", expected, last)
    }
  }

  /** Waits until the upcoming events include this test's event [name], and returns it. */
  private suspend fun awaitUpcomingEvent(name: String): Event =
      withTimeout(10_000) {
        repository
            .getUpcomingEvents()
            .map { events -> events.find { it.id == id(name) } }
            .first { it != null }!!
      }

  private fun at(instant: Instant): LocalDateTime = LocalDateTime.ofInstant(instant, utc())

  private fun utc(): ZoneId = ZoneOffset.UTC

  @Test
  fun constantsMatchTheFirestoreLayout() {
    assertEquals("events", COLLECTION)
    assertEquals("title", FIELD_TITLE)
    assertEquals("place", FIELD_PLACE)
    assertEquals("startAt", FIELD_START_AT)
    assertEquals("endAt", FIELD_END_AT)
    assertEquals("category", FIELD_CATEGORY)
    assertEquals("summary", FIELD_SUMMARY)
    assertEquals("description", FIELD_DESCRIPTION)
    assertEquals("websiteUrl", FIELD_WEBSITE_URL)
  }

  // ---- getUpcomingEvents ----

  @Test
  fun upcomingEvents_areSortedByDate_andPastOnesAreLeftOut(): Unit = runBlocking {
    addEvent("later", startAt = now.plus(Duration.ofDays(10)))
    addEvent("yesterday", startAt = now.minus(Duration.ofDays(1)))
    addEvent("tomorrow", startAt = now.plus(Duration.ofDays(1)))
    addEvent("right-now", startAt = now)

    assertUpcomingIds(listOf(id("right-now"), id("tomorrow"), id("later")))
  }

  @Test
  fun upcomingEvents_readAllFields_inTheGivenTimeZone(): Unit = runBlocking {
    val start = now.plus(Duration.ofDays(2))
    val end = start.plus(Duration.ofMinutes(90))
    addEvent(
        "yoga",
        startAt = start,
        endAt = end,
        title = "Gentle yoga for patients",
        place = "Wellness center, Building B",
        category = "Wellbeing",
        summary = "A relaxing session.",
        description = "A relaxing session adapted to people in treatment.",
        websiteUrl = "https://example.org/yoga",
    )

    val event = awaitUpcomingEvent("yoga")
    assertEquals(
        Event(
            id = id("yoga"),
            title = "Gentle yoga for patients",
            place = "Wellness center, Building B",
            startDateTime = at(start),
            endDateTime = at(end),
            category = "Wellbeing",
            summary = "A relaxing session.",
            description = "A relaxing session adapted to people in treatment.",
            websiteUrl = "https://example.org/yoga",
        ),
        event,
    )
  }

  @Test
  fun eventsWithoutOptionalFields_areRead(): Unit = runBlocking {
    addEvent("walk")

    val event = repository.getEvent(id("walk"))!!
    assertNull(event.endDateTime)
    assertNull(event.category)
    assertNull(event.websiteUrl)
  }

  @Test
  fun websiteLinksThatAreNotWebAddresses_areLeftOut(): Unit = runBlocking {
    addEvent("app-link", websiteUrl = "intent://scan/#Intent;end")
    addEvent("typo", websiteUrl = "example.org/yoga")

    val appLink = repository.getEvent(id("app-link"))!!
    val typo = repository.getEvent(id("typo"))!!
    assertNull(appLink.websiteUrl)
    assertNull(typo.websiteUrl)
  }

  @Test
  fun websiteLinkOfTheWrongType_isLeftOut_andTheEventKept(): Unit = runBlocking {
    addEvent("number-link", websiteUrl = 42)

    val event = repository.getEvent(id("number-link"))
    assertNotNull(event)
    assertNull(event!!.websiteUrl)
  }

  @Test
  fun malformedEvents_areSkipped(): Unit = runBlocking {
    addEvent("ok")
    addEvent("no-title", title = null)
    addEvent("number-title", title = 3)
    addEvent("no-summary", summary = null)
    addEvent("wrong-end", endAt = "tomorrow")

    assertUpcomingIds(listOf(id("ok")))
  }

  @Test
  fun upcomingEvents_emitsChanges(): Unit = runBlocking {
    val emissions = Channel<List<String>>(Channel.UNLIMITED)
    val job =
        launch(Dispatchers.IO) {
          repository.getUpcomingEvents().collect { events ->
            emissions.send(events.map { it.id }.filter { it.endsWith(runId) })
          }
        }
    try {
      withTimeout(10_000) {
        assertEquals(emptyList<String>(), emissions.receive())

        addEvent("support-group")
        var current = emissions.receive()
        while (current.isEmpty()) current = emissions.receive()
        assertEquals(listOf(id("support-group")), current)
      }
    } finally {
      job.cancel()
    }
  }

  @Test
  fun offline_readsTheCachedEvents(): Unit = runBlocking {
    addEvent("workshop")
    assertUpcomingIds(listOf(id("workshop"))) // loads it into the cache

    db.disableNetwork().await()
    assertEquals(
        listOf(id("workshop")),
        withTimeout(10_000) { repository.getUpcomingEvents().first() }
            .map { it.id }
            .filter { it in created },
    )
    assertEquals(id("workshop"), withTimeout(10_000) { repository.getEvent(id("workshop")) }?.id)
  }

  @Test
  fun observeEvent_emitsTheEvent_thenFollowsItsDeletion(): Unit = runBlocking {
    addEvent("yoga")
    val seen = Channel<EventLookup>(Channel.UNLIMITED)
    val job =
        launch(Dispatchers.IO) { repository.observeEvent(id("yoga")).collect { seen.send(it) } }
    try {
      withTimeout(10_000) {
        var answer = seen.receive()
        // Not read on this phone yet: the server's answer follows
        while (answer == EventLookup.NotOnPhone) answer = seen.receive()
        assertEquals(id("yoga"), (answer as EventLookup.Found).event.id)
        EmulatorTestData.deleteRawDocument("$COLLECTION/${id("yoga")}")
        assertEquals(EventLookup.Gone, seen.receive())
      }
    } finally {
      job.cancel()
    }
  }

  @Test
  fun observeEvent_anEventTheServerDoesntHave_isGone(): Unit = runBlocking {
    val answer =
        withTimeout(10_000) {
          repository.observeEvent(id("none")).first { it != EventLookup.NotOnPhone }
        }

    assertEquals(EventLookup.Gone, answer)
  }

  @Test
  fun observeEvent_offline_aMissingEvent_isGone_onceTheServerConfirmsIt(): Unit = runBlocking {
    db.disableNetwork().await()
    val seen = Channel<EventLookup>(Channel.UNLIMITED)
    val job =
        launch(Dispatchers.IO) { repository.observeEvent(id("none")).collect { seen.send(it) } }
    try {
      assertEquals(EventLookup.NotOnPhone, withTimeout(10_000) { seen.receive() })
      // Back online, the server confirms it is missing: no document changes, only the metadata
      db.enableNetwork().await()
      assertEquals(EventLookup.Gone, withTimeout(10_000) { seen.receive() })
    } finally {
      job.cancel()
      db.enableNetwork().await()
    }
  }

  @Test
  fun observeEvent_anEventAlreadyOnThePhone_isEmittedOnce(): Unit = runBlocking {
    addEvent("choir")
    // Read once, so the phone has a copy and the listener answers first from it
    assertNotNull(withTimeout(10_000) { repository.getEvent(id("choir")) })
    val seen = Channel<EventLookup>(Channel.UNLIMITED)
    val job =
        launch(Dispatchers.IO) { repository.observeEvent(id("choir")).collect { seen.send(it) } }
    try {
      val answer = withTimeout(10_000) { seen.receive() }
      assertEquals(id("choir"), (answer as EventLookup.Found).event.id)
      // The server confirming the copy changes nothing: the next answer is the next edit
      addEvent("choir", title = "Evening choir", replace = true)
      val next = withTimeout(10_000) { seen.receive() }
      assertEquals("Evening choir", (next as EventLookup.Found).event.title)
    } finally {
      job.cancel()
    }
  }

  @Test
  fun observeEvent_aMalformedEvent_isGone(): Unit = runBlocking {
    addEvent("no-title", title = null)

    val answer =
        withTimeout(10_000) {
          repository.observeEvent(id("no-title")).first { it != EventLookup.NotOnPhone }
        }

    assertEquals(EventLookup.Gone, answer)
  }

  @Test
  fun observeEvent_signedOut_fails(): Unit = runBlocking {
    EmulatorTestData.signOut()

    val error = runCatching {
      withTimeout(10_000) { repository.observeEvent(id("yoga")).collect {} }
    }
        .exceptionOrNull()

    assertEquals(
        FirebaseFirestoreException.Code.PERMISSION_DENIED,
        (error as? FirebaseFirestoreException)?.code,
    )
  }

  @Test
  fun observeEvent_offline_neverRead_isNotOnPhone_untilTheConnectionReturns(): Unit = runBlocking {
    addEvent("concert")
    db.disableNetwork().await()
    val seen = Channel<EventLookup>(Channel.UNLIMITED)
    val job =
        launch(Dispatchers.IO) { repository.observeEvent(id("concert")).collect { seen.send(it) } }
    try {
      // Not on the phone: neither the event nor "it doesn't exist"
      assertEquals(EventLookup.NotOnPhone, withTimeout(10_000) { seen.receive() })
      db.enableNetwork().await()
      val answer = withTimeout(10_000) { seen.receive() }
      assertEquals(id("concert"), (answer as EventLookup.Found).event.id)
    } finally {
      job.cancel()
      db.enableNetwork().await()
    }
  }

  @Test
  fun defaultConstructor_usesTheSharedInstance(): Unit = runBlocking {
    addEvent("walk")
    assertUpcomingIds(listOf(id("walk")), EventRepositoryFirestore())
  }

  // ---- observeEvents ----

  // A week around now, as Planning asks for: it holds past and upcoming events
  private val weekStart = now.minus(Duration.ofDays(3))
  private val weekEnd = now.plus(Duration.ofDays(4))

  /** This test's events in the week, as their first emission matching [condition] gives them. */
  private suspend fun awaitWeek(condition: (List<Event>) -> Boolean): List<Event> =
      withTimeout(10_000) {
        repository
            .observeEvents(weekStart, weekEnd)
            .map { events -> events.filter { it.id in created } }
            .first(condition)
      }

  @Test
  fun eventsInARange_startInIt_pastOnesIncluded_soonestFirst(): Unit = runBlocking {
    // (event, when it starts, whether it is in the week)
    val cases =
        listOf(
            Triple("after-the-week", weekEnd.plus(Duration.ofDays(1)), false),
            Triple("tomorrow", now.plus(Duration.ofDays(1)), true),
            Triple("at-the-end", weekEnd, false),
            Triple("yesterday", now.minus(Duration.ofDays(1)), true),
            Triple("before-the-start", weekStart.minusSeconds(1), false),
            Triple("at-the-start", weekStart, true),
        )
    cases.forEach { (name, startAt, _) -> addEvent(name, startAt = startAt) }

    val inTheWeek = cases.filter { it.third }.sortedBy { it.second }.map { id(it.first) }
    val events = awaitWeek { events -> events.map { it.id } == inTheWeek }
    assertEquals(inTheWeek, events.map { it.id })
  }

  /**
   * Waits for the next value of one running collection that satisfies [predicate]. Unlike
   * [awaitWeek], which starts a new listener each time, it follows a single listener through
   * several changes.
   */
  private suspend fun <T> ReceiveChannel<T>.awaitNext(predicate: (T) -> Boolean): T =
      withTimeout(10_000) {
        var value = receive()
        while (!predicate(value)) value = receive()
        value
      }

  @Test
  fun eventsInARange_followEditsAndDeletions(): Unit = runBlocking {
    val tomorrow = now.plus(Duration.ofDays(1))
    // One collection follows every change, as Planning does while it stays open
    val titles =
        repository
            .observeEvents(weekStart, weekEnd)
            .map { events -> events.filter { it.id == id("yoga") }.map { it.title } }
            .produceIn(this)
    titles.awaitNext { it.isEmpty() }

    // Added in the console
    addEvent("yoga", startAt = tomorrow, title = "Gentle yoga")
    titles.awaitNext { it == listOf("Gentle yoga") }

    // Renamed in the console
    addEvent("yoga", startAt = tomorrow, title = "Chair yoga", replace = true)
    titles.awaitNext { it == listOf("Chair yoga") }

    // Moved to another week, then back
    addEvent(
        "yoga",
        startAt = weekEnd.plus(Duration.ofDays(2)),
        title = "Chair yoga",
        replace = true,
    )
    titles.awaitNext { it.isEmpty() }
    addEvent("yoga", startAt = tomorrow, title = "Chair yoga", replace = true)
    titles.awaitNext { it == listOf("Chair yoga") }

    // Deleted by the Ligue
    EmulatorTestData.deleteRawDocument("$COLLECTION/${id("yoga")}")
    titles.awaitNext { it.isEmpty() }
    titles.cancel()
  }

  @Test
  fun eventsInARange_signedOut_fail(): Unit = runBlocking {
    // Events can only be read when signed in: the rules deny the read, and the flow reports it
    EmulatorTestData.signOut()

    val error = runCatching {
      withTimeout(10_000) { repository.observeEvents(weekStart, weekEnd).collect {} }
    }
        .exceptionOrNull()

    assertEquals(
        FirebaseFirestoreException.Code.PERMISSION_DENIED,
        (error as? FirebaseFirestoreException)?.code,
    )
  }

  @Test
  fun eventsInARange_offline_readTheCache(): Unit = runBlocking {
    addEvent("yesterday", startAt = now.minus(Duration.ofDays(1)))
    awaitWeek { it.isNotEmpty() } // loads it into the cache

    db.disableNetwork().await()

    assertEquals(
        listOf(id("yesterday")),
        withTimeout(10_000) { repository.observeEvents(weekStart, weekEnd).first() }
            .map { it.id }
            .filter { it in created },
    )
  }

  // ---- getEvent ----

  @Test
  fun getEvent_returnsThePastEventsToo(): Unit = runBlocking {
    // A past event can still be opened, e.g. from a link or a list loaded before it started
    addEvent("yesterday", startAt = now.minus(Duration.ofDays(1)))
    assertEquals(id("yesterday"), withTimeout(10_000) { repository.getEvent(id("yesterday")) }?.id)
  }

  @Test
  fun getEvent_returnsNull_forAMissingEvent(): Unit = runBlocking {
    assertNull(withTimeout(10_000) { repository.getEvent(id("missing")) })
  }

  @Test
  fun getEvent_returnsNull_forAMalformedEvent(): Unit = runBlocking {
    addEvent("no-start", startAt = null)
    assertNull(withTimeout(10_000) { repository.getEvent(id("no-start")) })
  }
}
