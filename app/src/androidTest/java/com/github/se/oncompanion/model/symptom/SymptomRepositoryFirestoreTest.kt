// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.symptom

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.assertReturnsOffline
import com.github.se.oncompanion.utils.assertReturnsWithoutServer
import com.github.se.oncompanion.utils.assertSameContent
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Tests of [SymptomRepositoryFirestore]. */
@RunWith(AndroidJUnit4::class)
class SymptomRepositoryFirestoreTest {

  private lateinit var repository: SymptomRepositoryFirestore
  private lateinit var rejectedWrites: RejectedWrites
  private lateinit var aliceUid: String

  private val db
    get() = FirebaseEmulator.firestore

  @Before
  fun setUp(): Unit = runBlocking {
    EmulatorTestData.signOut()
    db.enableNetwork().await()
    aliceUid = EmulatorTestData.createUser("alice")
    rejectedWrites = RejectedWrites()
    repository = SymptomRepositoryFirestore(db, rejectedWrites)
  }

  @After
  fun tearDown(): Unit = runBlocking {
    db.enableNetwork().await()
    FirebaseEmulator.auth.signOut()
  }

  private fun fatigue(occurredAt: String = "2026-10-05T08:00:00Z") =
      SymptomEntry(
          types = listOf(SymptomType.FATIGUE),
          intensity = 7,
          occurredAt = Instant.parse(occurredAt),
          notes = "After the walk",
      )

  /** "Other", named, and no intensity. */
  private fun hiccups() =
      SymptomEntry(
          types = listOf(SymptomType.HEADACHE, SymptomType.OTHER),
          occurredAt = Instant.parse("2026-10-04T18:30:00Z"),
          otherName = "Hiccups",
          notes = "Hiccups",
      )

  private fun assertSameContent(expected: SymptomEntry, actual: SymptomEntry?) =
      assertSameContent(expected, actual) { it.copy(id = "", createdAt = null) }

  private suspend fun awaitServerAck() {
    withTimeout(10_000) { db.waitForPendingWrites().await() }
  }

  /** Waits until the server's rejection of one write was reported, so the user is told. */
  private suspend fun awaitRejectionReported() {
    withTimeout(10_000) { rejectedWrites.unseen.first { it == 1 } }
  }

  private fun symptomsPath(uid: String) = "users/$uid/symptoms"

  private suspend fun observeOnce(id: String) =
      withTimeout(10_000) { repository.observeSymptom(aliceUid, id).first() }

  private suspend fun observeListOnce() =
      withTimeout(10_000) { repository.observeSymptoms(aliceUid).first() }

  // ---- add / observe ----

  @Test
  fun defaultConstructorUsesSharedInstance(): Unit = runBlocking {
    val id = SymptomRepositoryFirestore().addSymptom(aliceUid, fatigue())
    assertSameContent(fatigue(), observeOnce(id))
  }

  @Test
  fun addThenObserveRoundTrips(): Unit = runBlocking {
    val id = repository.addSymptom(aliceUid, fatigue().copy(id = "ignored"))
    assertTrue(id.isNotBlank())
    assertTrue(id != "ignored")

    awaitServerAck()
    val stored = observeOnce(id)
    assertSameContent(fatigue(), stored)
    assertEquals(id, stored!!.id)
    assertNotNull("createdAt is set once the server confirms", stored.createdAt)
    assertEquals("an accepted write is not reported", 0, rejectedWrites.unseen.value)
  }

  @Test
  fun severalTypesWithOtherAndNoIntensityRoundTrip(): Unit = runBlocking {
    val id = repository.addSymptom(aliceUid, hiccups())
    awaitServerAck()

    val stored = observeOnce(id)
    assertSameContent(hiccups(), stored)
    assertEquals(listOf(SymptomType.HEADACHE, SymptomType.OTHER), stored!!.types)
    assertNull(stored.intensity)
  }

  /** Fatigue and nausea, each with its own strength, as the form saves them. */
  private fun withStrengths() =
      SymptomEntry(
          types = listOf(SymptomType.FATIGUE, SymptomType.NAUSEA),
          strengths = mapOf(SymptomType.FATIGUE to 5, SymptomType.NAUSEA to 3),
          occurredAt = Instant.parse("2026-10-05T09:30:00Z"),
      )

  @Test
  fun strengths_roundTrip_andAreStoredBySymptomName(): Unit = runBlocking {
    val id = repository.addSymptom(aliceUid, withStrengths())
    awaitServerAck()

    assertSameContent(withStrengths(), observeOnce(id))
    val snapshot =
        withTimeout(10_000) {
          db.collection(symptomsPath(aliceUid)).document(id).get(Source.SERVER).await()
        }
    assertEquals(
        mapOf("FATIGUE" to 5L, "NAUSEA" to 3L),
        snapshot.get(SymptomRepositoryFirestore.FIELD_STRENGTHS),
    )
  }

  @Test
  fun anEdit_canChangeOrRemoveTheStrengths(): Unit = runBlocking {
    val id = repository.addSymptom(aliceUid, withStrengths())
    awaitServerAck()

    listOf(mapOf(SymptomType.NAUSEA to 8), emptyMap()).forEach { strengths ->
      val edited = withStrengths().copy(id = id, strengths = strengths)
      repository.updateSymptom(aliceUid, edited)
      awaitServerAck()
      assertSameContent(edited, observeOnce(id))
    }
  }

  @Test
  fun anOfflineEdit_replacesTheStrengths_atOnceAndOnTheServer(): Unit = runBlocking {
    val id = repository.addSymptom(aliceUid, withStrengths())
    awaitServerAck()
    val edited = withStrengths().copy(id = id, strengths = mapOf(SymptomType.NAUSEA to 7))
    db.disableNetwork().await()
    try {
      withTimeout(5_000) { repository.updateSymptom(aliceUid, edited) }
      assertSameContent(edited, observeOnce(id))
    } finally {
      db.enableNetwork().await()
    }
    awaitServerAck()
    val server =
        withTimeout(10_000) {
          db.collection(symptomsPath(aliceUid)).document(id).get(Source.SERVER).await()
        }
    // Fatigue's strength is removed as 0, which a deletion inside a map wouldn't show offline
    val saved = server.get(SymptomRepositoryFirestore.FIELD_STRENGTHS) as Map<*, *>
    assertEquals(7L, saved["NAUSEA"])
    assertEquals(0L, saved["FATIGUE"])
  }

  @Test
  fun aStrengthThatDoesntFit_isLeftOut_andTheEntryStillShows(): Unit = runBlocking {
    EmulatorTestData.createRawDocument(
        symptomsPath(aliceUid),
        "mixed",
        """{"types": {"arrayValue": {"values": [{"stringValue": "FATIGUE"}]}},
           "strengths": {"mapValue": {"fields": {
              "FATIGUE": {"integerValue": "4"},
              "NAUSEA": {"integerValue": "6"},
              "COUGH": {"integerValue": "2"}}}},
           "occurredAt": {"timestampValue": "2026-10-01T00:00:00Z"},
           "createdAt": {"timestampValue": "2026-10-01T00:00:00Z"}}""",
    )
    EmulatorTestData.createRawDocument(
        symptomsPath(aliceUid),
        "outOfRange",
        """{"types": {"arrayValue": {"values": [{"stringValue": "PAIN"}]}},
           "strengths": {"mapValue": {"fields": {
              "PAIN": {"integerValue": "12"}}}},
           "intensity": {"integerValue": "5"},
           "occurredAt": {"timestampValue": "2026-10-01T00:00:00Z"},
           "createdAt": {"timestampValue": "2026-10-01T00:00:00Z"}}""",
    )

    // Nausea was removed by an older app version, and cough is unknown: only fatigue's is kept
    assertEquals(mapOf(SymptomType.FATIGUE to 4), observeOnce("mixed")!!.strengths)
    val outOfRange = observeOnce("outOfRange")!!
    assertEquals(emptyMap<SymptomType, Int>(), outOfRange.strengths)
    assertEquals(5, outOfRange.intensity)
  }

  @Test
  fun theNameOfOther_roundTrips_andAnOfflineEditRemovingOther_clearsIt(): Unit = runBlocking {
    val id = repository.addSymptom(aliceUid, hiccups())
    awaitServerAck()
    assertEquals("Hiccups", observeOnce(id)!!.otherName)

    // The form keeps the name it had; removing "Other" is enough to clear it
    val edited = hiccups().copy(id = id, types = listOf(SymptomType.HEADACHE))
    db.disableNetwork().await()
    try {
      withTimeout(5_000) { repository.updateSymptom(aliceUid, edited) }
      assertNull("cleared at once on the device", observeOnce(id)!!.otherName)
    } finally {
      db.enableNetwork().await()
    }
    awaitServerAck()
    val server =
        withTimeout(10_000) {
          db.collection(symptomsPath(aliceUid)).document(id).get(Source.SERVER).await()
        }
    assertNull(server.get(SymptomRepositoryFirestore.FIELD_OTHER_NAME))
  }

  @Test
  fun aNameWithoutOther_orAnOtherFromBefore_showsNoName(): Unit = runBlocking {
    // An older app version removed "Other" and left its name
    EmulatorTestData.createRawDocument(
        symptomsPath(aliceUid),
        "leftBehind",
        """{"types": {"arrayValue": {"values": [{"stringValue": "FATIGUE"}]}},
           "otherName": {"stringValue": "Hiccups"},
           "occurredAt": {"timestampValue": "2026-10-01T00:00:00Z"},
           "createdAt": {"timestampValue": "2026-10-01T00:00:00Z"}}""",
    )
    // Saved before the name existed: the notes said which symptom it was
    EmulatorTestData.createRawDocument(
        symptomsPath(aliceUid),
        "before",
        """{"types": {"arrayValue": {"values": [{"stringValue": "OTHER"}]}},
           "notes": {"stringValue": "Hiccups"},
           "occurredAt": {"timestampValue": "2026-10-01T00:00:00Z"},
           "createdAt": {"timestampValue": "2026-10-01T00:00:00Z"}}""",
    )

    assertNull(observeOnce("leftBehind")!!.otherName)
    val before = observeOnce("before")!!
    assertNull(before.otherName)
    assertEquals("Hiccups", before.notes)
  }

  @Test
  fun anEntryFromBefore_keepsItsOneIntensity_andNoStrengths(): Unit = runBlocking {
    val id = repository.addSymptom(aliceUid, fatigue())
    awaitServerAck()

    val stored = observeOnce(id)!!
    assertEquals(7, stored.intensity)
    assertEquals(emptyMap<SymptomType, Int>(), stored.strengths)
  }

  @Test
  fun fieldsAreWrittenWithTheExpectedTypes(): Unit = runBlocking {
    val id = repository.addSymptom(aliceUid, fatigue())
    awaitServerAck()

    val snapshot =
        withTimeout(10_000) {
          db.collection(symptomsPath(aliceUid)).document(id).get(Source.SERVER).await()
        }
    assertEquals(listOf("FATIGUE"), snapshot.get(SymptomRepositoryFirestore.FIELD_TYPES))
    assertEquals(7L, snapshot.getLong(SymptomRepositoryFirestore.FIELD_INTENSITY))
    assertEquals(
        Instant.parse("2026-10-05T08:00:00Z"),
        snapshot.getTimestamp(SymptomRepositoryFirestore.FIELD_OCCURRED_AT)!!.toInstant(),
    )
    assertEquals("After the walk", snapshot.getString(SymptomRepositoryFirestore.FIELD_NOTES))
    assertNotNull(snapshot.getTimestamp(SymptomRepositoryFirestore.FIELD_CREATED_AT))
  }

  @Test
  fun collectionAndFieldConstantsMatchSpec() {
    assertEquals("users", SymptomRepositoryFirestore.USERS_COLLECTION)
    assertEquals("strengths", SymptomRepositoryFirestore.FIELD_STRENGTHS)
    assertEquals("symptoms", SymptomRepositoryFirestore.COLLECTION)
    assertEquals("types", SymptomRepositoryFirestore.FIELD_TYPES)
    assertEquals("intensity", SymptomRepositoryFirestore.FIELD_INTENSITY)
    assertEquals("occurredAt", SymptomRepositoryFirestore.FIELD_OCCURRED_AT)
    assertEquals("notes", SymptomRepositoryFirestore.FIELD_NOTES)
    assertEquals("otherName", SymptomRepositoryFirestore.FIELD_OTHER_NAME)
    assertEquals("createdAt", SymptomRepositoryFirestore.FIELD_CREATED_AT)
    assertEquals("editedBy", SymptomRepositoryFirestore.FIELD_EDITED_BY)
    assertEquals("editedByName", SymptomRepositoryFirestore.FIELD_EDITED_BY_NAME)
  }

  @Test
  fun observeUnknownSymptomEmitsNull(): Unit = runBlocking { assertNull(observeOnce("missing")) }

  @Test
  fun observeSymptomsIsEmptyWithoutEntries(): Unit = runBlocking {
    assertEquals(emptyList<SymptomEntry>(), observeListOnce())
  }

  @Test
  fun observeSymptomsListsNewestOccurrenceFirst(): Unit = runBlocking {
    // Added in a different order than they occurred
    val middle = repository.addSymptom(aliceUid, fatigue("2026-10-03T08:00:00Z"))
    val newest = repository.addSymptom(aliceUid, fatigue("2026-10-05T08:00:00Z"))
    val oldest = repository.addSymptom(aliceUid, fatigue("2026-10-01T08:00:00Z"))
    awaitServerAck()

    assertEquals(listOf(newest, middle, oldest), observeListOnce().map { it.id })
  }

  @Test
  fun observeSymptomsEmitsNewEntries(): Unit = runBlocking {
    val emissions = Channel<List<SymptomEntry>>(Channel.UNLIMITED)
    val job =
        launch(Dispatchers.IO) {
          repository.observeSymptoms(aliceUid).collect { emissions.send(it) }
        }
    try {
      withTimeout(10_000) {
        assertEquals(emptyList<SymptomEntry>(), emissions.receive())

        val id = repository.addSymptom(aliceUid, fatigue())
        var current = emissions.receive()
        while (current.isEmpty()) current = emissions.receive()
        assertEquals(listOf(id), current.map { it.id })
      }
    } finally {
      job.cancel()
    }
  }

  @Test
  fun observeSymptomsOfAnotherUserFails(): Unit = runBlocking {
    val bobUid = EmulatorTestData.createUser("bob")
    EmulatorTestData.signIn("alice")
    assertPermissionDenied { repository.observeSymptoms(bobUid).first() }
  }

  @Test
  fun observeSymptomOfAnotherUserFails(): Unit = runBlocking {
    val bobUid = EmulatorTestData.createUser("bob")
    EmulatorTestData.signIn("alice")
    assertPermissionDenied { repository.observeSymptom(bobUid, "any").first() }
  }

  /** Checks that [block] fails with PERMISSION_DENIED, not with a timeout or another error. */
  private suspend fun assertPermissionDenied(block: suspend () -> Unit) {
    try {
      withTimeout(10_000) { block() }
      fail("Expected PERMISSION_DENIED")
    } catch (e: FirebaseFirestoreException) {
      assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, e.code)
    }
  }

  // ---- update ----

  /** A different symptom than [fatigue], with no intensity: every field the user can edit. */
  private fun editedToHiccups(id: String) = hiccups().copy(id = id)

  @Test
  fun updateReplacesTheFieldsAndKeepsCreatedAt(): Unit = runBlocking {
    val id = repository.addSymptom(aliceUid, fatigue())
    awaitServerAck()
    val createdAt = observeOnce(id)!!.createdAt

    repository.updateSymptom(aliceUid, editedToHiccups(id).copy(createdAt = Instant.EPOCH))
    awaitServerAck()

    val stored = observeOnce(id)
    assertSameContent(hiccups(), stored)
    assertNull("the cleared intensity is cleared", stored!!.intensity)
    assertEquals(createdAt, stored.createdAt)
  }

  @Test
  fun updateMissingEntryDoesNotCreateIt(): Unit = runBlocking {
    repository.updateSymptom(aliceUid, editedToHiccups("missing"))
    // The server refuses to update a document that doesn't exist: waits until it answered
    awaitServerAck()

    assertNull(observeOnce("missing"))
    val server =
        withTimeout(10_000) {
          db.collection(symptomsPath(aliceUid)).document("missing").get(Source.SERVER).await()
        }
    assertFalse(server.exists())
  }

  @Test
  fun updateWithoutIdOrInvalidThrowsAndChangesNothing(): Unit = runBlocking {
    val id = repository.addSymptom(aliceUid, fatigue())
    awaitServerAck()

    for (invalid in listOf(fatigue(), fatigue().copy(id = id, types = emptyList()))) {
      try {
        repository.updateSymptom(aliceUid, invalid)
        fail("Expected IllegalArgumentException for $invalid")
      } catch (e: IllegalArgumentException) {
        // expected
      }
    }
    assertSameContent(fatigue(), observeOnce(id))
  }

  @Test
  fun updateOfAnotherUsersEntryReturnsButIsRejectedByServer(): Unit = runBlocking {
    val bobUid = EmulatorTestData.createUser("bob")
    val id = repository.addSymptom(bobUid, fatigue())
    awaitServerAck()
    EmulatorTestData.signIn("alice")

    assertReturnsOffline(db, "updateSymptom") {
      repository.updateSymptom(bobUid, editedToHiccups(id))
    }
    awaitServerAck()
    awaitRejectionReported()

    EmulatorTestData.signIn("bob")
    val server =
        withTimeout(10_000) {
          db.collection(symptomsPath(bobUid)).document(id).get(Source.SERVER).await()
        }
    assertEquals("the rejected edit isn't saved", listOf("FATIGUE"), server.get("types"))
  }

  @Test
  fun offlineUpdateReturnsImmediately_showsTheChange_andSyncsWhenBackOnline(): Unit = runBlocking {
    val id = repository.addSymptom(aliceUid, fatigue())
    awaitServerAck()
    db.disableNetwork().await()
    try {
      assertReturnsWithoutServer("updateSymptom") {
        repository.updateSymptom(aliceUid, editedToHiccups(id))
      }

      // Shown in the detail and the journal while still offline
      assertSameContent(hiccups(), observeOnce(id))
      assertEquals(
          listOf(SymptomType.HEADACHE, SymptomType.OTHER),
          observeListOnce().single().types,
      )
    } finally {
      db.enableNetwork().await()
    }

    awaitServerAck()
    val server =
        withTimeout(10_000) {
          db.collection(symptomsPath(aliceUid)).document(id).get(Source.SERVER).await()
        }
    assertEquals("the edit reaches the server once online", "Hiccups", server.getString("notes"))
  }

  @Test
  fun symptomLoggedThenEditedOfflineSyncsBoth(): Unit = runBlocking {
    // createdAt is still a pending server timestamp when the edit is made
    lateinit var id: String
    db.disableNetwork().await()
    try {
      id = repository.addSymptom(aliceUid, fatigue())
      repository.updateSymptom(aliceUid, editedToHiccups(id))
      assertSameContent(hiccups(), observeOnce(id))
    } finally {
      db.enableNetwork().await()
    }

    awaitServerAck()
    val server =
        withTimeout(10_000) {
          db.collection(symptomsPath(aliceUid)).document(id).get(Source.SERVER).await()
        }
    assertEquals(listOf("HEADACHE", "OTHER"), server.get("types"))
    assertEquals("Hiccups", server.getString("notes"))
    assertNotNull(server.getTimestamp("createdAt"))
  }

  // ---- delete ----

  @Test
  fun deleteRemovesOnlyThatEntry(): Unit = runBlocking {
    val deleted = repository.addSymptom(aliceUid, fatigue("2026-10-05T08:00:00Z"))
    val kept = repository.addSymptom(aliceUid, fatigue("2026-10-04T08:00:00Z"))
    awaitServerAck()

    repository.deleteSymptom(aliceUid, deleted)
    awaitServerAck()

    assertEquals(listOf(kept), observeListOnce().map { it.id })
    assertNull(observeOnce(deleted))
    val server =
        withTimeout(10_000) {
          db.collection(symptomsPath(aliceUid)).document(deleted).get(Source.SERVER).await()
        }
    assertFalse(server.exists())
  }

  @Test
  fun deleteMissingEntryDoesNothing(): Unit = runBlocking {
    val kept = repository.addSymptom(aliceUid, fatigue())
    awaitServerAck()

    repository.deleteSymptom(aliceUid, "missing")
    awaitServerAck()

    assertEquals(listOf(kept), observeListOnce().map { it.id })
  }

  // ---- server rejections: no exception, the entry is rolled back ----

  @Test
  fun addForAnotherUserReturnsButIsRejectedByServer(): Unit = runBlocking {
    val bobUid = EmulatorTestData.createUser("bob")
    EmulatorTestData.signIn("alice")

    lateinit var id: String
    assertReturnsOffline(db, "addSymptom") { id = repository.addSymptom(bobUid, fatigue()) }

    awaitServerAck()
    awaitRejectionReported()
    // The local write is rolled back
    val doc = db.collection(symptomsPath(bobUid)).document(id)
    withTimeout(10_000) { while (cachedExists(doc)) delay(100) }

    EmulatorTestData.signIn("bob")
    val server = withTimeout(10_000) { doc.get(Source.SERVER).await() }
    assertFalse("rejected symptom must not be on the server", server.exists())
  }

  @Test
  fun deleteOfAnotherUsersEntryReturnsButIsRejectedByServer(): Unit = runBlocking {
    val bobUid = EmulatorTestData.createUser("bob")
    val id = repository.addSymptom(bobUid, fatigue())
    awaitServerAck()
    EmulatorTestData.signIn("alice")

    assertReturnsOffline(db, "deleteSymptom") { repository.deleteSymptom(bobUid, id) }
    awaitServerAck()
    awaitRejectionReported()

    EmulatorTestData.signIn("bob")
    val server =
        withTimeout(10_000) {
          db.collection(symptomsPath(bobUid)).document(id).get(Source.SERVER).await()
        }
    assertTrue("rejected deletion must keep the symptom on the server", server.exists())
  }

  /** Whether the local cache holds an existing document for [doc]. */
  private suspend fun cachedExists(doc: DocumentReference): Boolean =
      try {
        doc.get(Source.CACHE).await().exists()
      } catch (e: FirebaseFirestoreException) {
        false // UNAVAILABLE: nothing cached for this document
      }

  // ---- validation ----

  @Test
  fun addInvalidEntryThrowsAndWritesNothing(): Unit = runBlocking {
    val invalids =
        listOf(
            fatigue().copy(intensity = 0),
            fatigue().copy(intensity = 11),
            fatigue().copy(types = emptyList()),
            fatigue().copy(types = listOf(SymptomType.PAIN, SymptomType.PAIN)),
            hiccups().copy(otherName = " "),
            hiccups().copy(otherName = "h".repeat(41)),
            fatigue().copy(notes = "n".repeat(1001)),
            fatigue().copy(occurredAt = Instant.now().plusSeconds(3600)),
        )
    for (invalid in invalids) {
      try {
        repository.addSymptom(aliceUid, invalid)
        fail("Expected IllegalArgumentException for $invalid")
      } catch (e: IllegalArgumentException) {
        // expected
      }
    }
    assertEquals(emptyList<SymptomEntry>(), observeListOnce())
  }

  // ---- malformed documents ----

  @Test
  fun malformedDocumentsAreSkipped(): Unit = runBlocking {
    EmulatorTestData.createRawDocument(
        symptomsPath(aliceUid),
        "unknownType",
        """{"types": {"arrayValue": {"values": [{"stringValue": "COUGH"}]}},
           "intensity": {"integerValue": "3"},
           "occurredAt": {"timestampValue": "2026-10-01T00:00:00Z"},
           "createdAt": {"timestampValue": "2026-10-01T00:00:00Z"}}""",
    )
    // Saved before several symptoms could be logged: one "type" and no "types"
    EmulatorTestData.createRawDocument(
        symptomsPath(aliceUid),
        "singleType",
        """{"type": {"stringValue": "PAIN"}, "intensity": {"integerValue": "3"},
           "occurredAt": {"timestampValue": "2026-10-02T00:00:00Z"},
           "createdAt": {"timestampValue": "2026-10-02T00:00:00Z"}}""",
    )
    val valid = repository.addSymptom(aliceUid, fatigue())
    awaitServerAck()

    assertEquals(listOf(valid), observeListOnce().map { it.id })
    assertNull(observeOnce("unknownType"))
    assertNull(observeOnce("singleType"))
  }

  // ---- offline ----

  @Test
  fun offlineAddReturnsImmediatelyAndSyncsWhenBackOnline(): Unit = runBlocking {
    lateinit var id: String
    db.disableNetwork().await()
    try {
      val observed =
          async(Dispatchers.IO) {
            withTimeout(10_000) { repository.observeSymptoms(aliceUid).first { it.isNotEmpty() } }
          }
      assertReturnsWithoutServer("addSymptom") { id = repository.addSymptom(aliceUid, fatigue()) }

      val offline = observed.await().single()
      assertSameContent(fatigue(), offline)
      assertEquals(id, offline.id)
      assertNotNull("the device's time until the server confirms", offline.createdAt)
    } finally {
      db.enableNetwork().await()
    }

    awaitServerAck()
    val synced = observeOnce(id)
    assertSameContent(fatigue(), synced)
    assertNotNull(synced!!.createdAt)
  }

  @Test
  fun entriesSavedOffline_keepTheOrderTheyWereSavedIn(): Unit = runBlocking {
    db.disableNetwork().await()
    try {
      // Saved last but felt earlier: the order comes from when each was saved
      val first = repository.addSymptom(aliceUid, fatigue("2026-10-05T10:00:00Z"))
      delay(20)
      val second = repository.addSymptom(aliceUid, fatigue("2026-10-05T09:00:00Z"))
      val entries =
          withTimeout(10_000) { repository.observeSymptoms(aliceUid).first { it.size == 2 } }
              .associateBy { it.id }
      val firstSaved = checkNotNull(entries.getValue(first).createdAt)
      val secondSaved = checkNotNull(entries.getValue(second).createdAt)
      assertTrue("$firstSaved, then $secondSaved", secondSaved > firstSaved)
    } finally {
      db.enableNetwork().await()
    }
  }

  @Test
  fun offlineDeleteReturnsImmediately_hidesTheEntry_andSyncsWhenBackOnline(): Unit = runBlocking {
    val id = repository.addSymptom(aliceUid, fatigue())
    awaitServerAck()
    db.disableNetwork().await()
    try {
      assertReturnsWithoutServer("deleteSymptom") { repository.deleteSymptom(aliceUid, id) }

      // Gone from the journal while still offline
      assertEquals(emptyList<SymptomEntry>(), observeListOnce())
      assertNull(observeOnce(id))
    } finally {
      db.enableNetwork().await()
    }

    awaitServerAck()
    val server =
        withTimeout(10_000) {
          db.collection(symptomsPath(aliceUid)).document(id).get(Source.SERVER).await()
        }
    assertFalse("the deletion reaches the server once online", server.exists())
  }

  // ---- a caregiver the patient lets edit and delete ----

  /**
   * A caregiver the patient lets edit and delete symptoms signs their edit; the patient's next edit
   * removes their name.
   */
  @Test
  fun caregiverEdit_isSigned_andThePatientsNextEditRemovesTheName(): Unit = runBlocking {
    val id = repository.addSymptom(aliceUid, fatigue())
    awaitServerAck()
    val carolUid = EmulatorTestData.createUser("symptom-editor")
    EmulatorTestData.replaceRawDocument(
        "users/$aliceUid/circle",
        carolUid,
        """{"firstName": {"stringValue": "Carol"},
            "relationship": {"stringValue": "SISTER"},
            "permissions": {"arrayValue": {"values": [{"stringValue": "SYMPTOMS"}]}},
            "canAdd": {"arrayValue": {"values": [{"stringValue": "SYMPTOMS"}]}},
            "canEditAndDelete": {"arrayValue": {"values": [{"stringValue": "SYMPTOMS"}]}},
            "inviteCode": {"stringValue": "ABCDEFGHJK"}}""",
    )
    EmulatorTestData.signIn("symptom-editor")
    val edited = fatigue().copy(id = id, intensity = 4, editedBy = carolUid, editedByName = "Carol")
    repository.updateSymptom(aliceUid, edited)
    awaitServerAck()
    assertEquals(0, rejectedWrites.unseen.value)
    assertSameContent(edited, observeOnce(id))

    EmulatorTestData.signIn("alice")
    repository.updateSymptom(aliceUid, fatigue().copy(id = id, intensity = 2))
    awaitServerAck()
    assertEquals(0, rejectedWrites.unseen.value)
    val stored = observeOnce(id)!!
    assertNull(stored.editedBy)
    assertNull(stored.editedByName)
    assertEquals(2, stored.intensity)
  }
}
