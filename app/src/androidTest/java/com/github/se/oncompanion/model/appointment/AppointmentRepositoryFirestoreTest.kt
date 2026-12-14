// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.appointment

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.domain.notification.NotifyThePatient
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.notification.NotificationRepositoryFirestore
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.assertReturnsWithoutServer
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import java.time.Instant
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Verifies appointment storage and offline behavior through the emulator-connected client SDK. */
@RunWith(AndroidJUnit4::class)
class AppointmentRepositoryFirestoreTest {
  /** Choices round-trip through storage; an offline update preserves the explicit opt-out. */
  @Test
  fun reminderChoicesPersistAndOfflineOptOutSynchronizes(): Unit = runBlocking {
    for (reminder in AppointmentReminder.entries) {
      val id = repository.addAppointment(uid, appointment().copy(reminder = reminder))
      acknowledgeWrites()
      assertEquals(reminder.name, serverDocument(id).getString("reminder"))
      assertEquals(reminder, storedAppointment(id)?.reminder)
    }
    val id = repository.addAppointment(uid, appointment())
    acknowledgeWrites()
    val changed = requireNotNull(storedAppointment(id)).copy(reminder = AppointmentReminder.NONE)
    db.disableNetwork().await()
    try {
      assertReturnsWithoutServer("updateAppointment") { repository.updateAppointment(uid, changed) }
      assertEquals(AppointmentReminder.NONE, storedAppointment(id)?.reminder)
    } finally {
      db.enableNetwork().await()
    }
    acknowledgeWrites()
    assertEquals("NONE", serverDocument(id).getString("reminder"))
  }

  /** Legacy records default; unfamiliar or malformed choices keep the appointment visible. */
  @Test
  fun legacyDefaultsAndUnrecognizedRemindersKeepAppointmentsVisible(): Unit = runBlocking {
    rawAppointment("legacy-reminder", rawFields())
    assertEquals(AppointmentReminder.ONE_HOUR, storedAppointment("legacy-reminder")?.reminder)
    val invalidValues =
        listOf(
            JSONObject().put("stringValue", "TWO_HOURS"),
            JSONObject().put("nullValue", JSONObject.NULL),
            JSONObject().put("integerValue", "60"),
            JSONObject().put("stringValue", ""),
            JSONObject().put("stringValue", "TWO_DAYS"),
            JSONObject().put("booleanValue", true),
            JSONObject().put("arrayValue", JSONObject()),
            JSONObject().put("mapValue", JSONObject()),
        )
    for ((index, invalid) in invalidValues.withIndex()) {
      val id = "invalid-reminder-$index"
      rawAppointment(id, rawFields().put("reminder", invalid))
      val appointment = requireNotNull(storedAppointment(id))
      assertEquals(id, appointment.id)
      assertEquals("Consultation", appointment.title)
      assertEquals(Instant.parse("2026-10-15T08:00:00Z"), appointment.scheduledAt)
      assertEquals(AppointmentReminder.NONE, appointment.reminder)
      val listed =
          withTimeout(10_000) {
            repository.observeAppointments(uid).first { entries -> entries.any { it.id == id } }
          }
      assertEquals(appointment, listed.single { it.id == id })
    }
    val listed = withTimeout(10_000) { repository.observeAppointments(uid).first() }
    assertEquals(invalidValues.size + 1, listed.size)
    assertEquals(
        AppointmentReminder.ONE_HOUR,
        listed.single { it.id == "legacy-reminder" }.reminder,
    )
  }

  @Test
  fun cachedAppointmentsReturnWithoutServer() = runBlocking {
    val id = repository.addAppointment(uid, appointment())
    acknowledgeWrites()
    db.disableNetwork().await()
    try {
      assertReturnsWithoutServer("cached appointments") {
        assertTrue(repository.getCachedAppointments(uid).any { it.id == id })
      }
    } finally {
      db.enableNetwork().await()
    }
  }

  private lateinit var repository: AppointmentRepositoryFirestore
  private lateinit var rejectedWrites: RejectedWrites
  private lateinit var uid: String

  private val db
    get() = FirebaseEmulator.firestore

  /** Starts each test with a fresh owner account and the existing emulator-connected instance. */
  @Before
  fun setUp(): Unit = runBlocking {
    db.enableNetwork().await()
    uid = EmulatorTestData.createUser("appointment-owner")
    rejectedWrites = RejectedWrites()
    repository = AppointmentRepositoryFirestore(db, rejectedWrites)
  }

  /** Restores networking after offline tests and releases the authenticated session. */
  @After
  fun tearDown(): Unit = runBlocking {
    db.enableNetwork().await()
    EmulatorTestData.signOut()
  }

  private fun appointment(time: String = "2026-10-15T08:00:00Z") =
      Appointment(
          title = "Oncology consultation",
          scheduledAt = Instant.parse(time),
          type = AppointmentType.CONSULTATION,
          location = "HUG",
          notes = "Bring documents",
      )

  private fun collection() = db.collection("users").document(uid).collection("appointments")

  private suspend fun acknowledgeWrites() {
    withTimeout(10_000) { db.waitForPendingWrites().await() }
  }

  private suspend fun serverDocument(id: String): DocumentSnapshot =
      withTimeout(10_000) { collection().document(id).get(Source.SERVER).await() }

  private suspend fun storedAppointment(id: String): Appointment? =
      withTimeout(10_000) { repository.observeAppointment(uid, id).first() }

  private fun assertContent(expected: Appointment, actual: Appointment?) {
    assertNotNull(actual)
    assertEquals(expected.copy(id = "", createdAt = null), actual!!.copy(id = "", createdAt = null))
  }

  private suspend fun rawAppointment(id: String, fields: JSONObject) {
    EmulatorTestData.createRawDocument("users/$uid/appointments", id, fields.toString())
  }

  private fun rawFields(): JSONObject =
      JSONObject(
          """{"title":{"stringValue":"Consultation"},
            "scheduledAt":{"timestampValue":"2026-10-15T08:00:00Z"},
            "type":{"stringValue":"CONSULTATION"},
            "createdAt":{"timestampValue":"2026-10-10T12:00:00Z"}}"""
      )

  /** Editable fields change in place while server-assigned creation metadata stays intact. */
  @Test
  fun updateChangesFieldsAndPreservesCreationMetadata(): Unit = runBlocking {
    val id = repository.addAppointment(uid, appointment())
    acknowledgeWrites()
    val original = requireNotNull(storedAppointment(id))
    val changed =
        original.copy(
            title = "Treatment",
            scheduledAt = Instant.parse("2026-10-18T14:00:00Z"),
            type = AppointmentType.TREATMENT,
            location = null,
            notes = null,
            createdAt = Instant.EPOCH,
        )
    repository.updateAppointment(uid, changed)
    acknowledgeWrites()
    assertEquals(changed.copy(createdAt = original.createdAt), storedAppointment(id))
    assertEquals(1, withTimeout(10_000) { collection().get(Source.SERVER).await() }.size())
    assertEquals("accepted writes are not reported", 0, rejectedWrites.unseen.value)
  }

  /** Local updates are visible offline and reach the server after reconnection. */
  @Test
  fun offlineUpdateIsVisibleAndThenSynchronizes(): Unit = runBlocking {
    val id = repository.addAppointment(uid, appointment())
    acknowledgeWrites()
    val original = requireNotNull(storedAppointment(id))
    val changed = original.copy(title = "Rescheduled", location = null, notes = null)
    db.disableNetwork().await()
    try {
      assertReturnsWithoutServer("updateAppointment") { repository.updateAppointment(uid, changed) }
      val visible =
          withTimeout(10_000) {
            repository.observeAppointment(uid, id).first { it?.title == changed.title }
          }
      assertEquals(changed, visible)
      assertTrue(collection().document(id).get(Source.CACHE).await().metadata.hasPendingWrites())
    } finally {
      db.enableNetwork().await()
    }
    acknowledgeWrites()
    assertEquals(changed.title, serverDocument(id).getString("title"))
    assertEquals(original.createdAt, serverDocument(id).getTimestamp("createdAt")!!.toInstant())
  }

  /** Updating a missing document never silently creates a replacement appointment. */
  @Test
  fun updateMissingDocumentDoesNotCreateIt(): Unit = runBlocking {
    repository.updateAppointment(uid, appointment().copy(id = "missing"))
    acknowledgeWrites()
    assertFalse(serverDocument("missing").exists())
  }

  /** Invalid document paths and patient fields fail before any mutation is enqueued. */
  @Test
  fun invalidUpdatesLeaveStoredAppointmentUnchanged(): Unit = runBlocking {
    val id = repository.addAppointment(uid, appointment())
    acknowledgeWrites()
    val original = requireNotNull(storedAppointment(id))
    for (value in listOf("", " ", "nested/path")) {
      assertTrue(
          runCatching { repository.updateAppointment(value, original) }.exceptionOrNull()
              is IllegalArgumentException
      )
      assertTrue(
          runCatching { repository.updateAppointment(uid, original.copy(id = value)) }
              .exceptionOrNull() is IllegalArgumentException
      )
    }
    for (invalid in
        listOf(
            original.copy(title = " "),
            original.copy(location = "x".repeat(201)),
            original.copy(notes = "x".repeat(1001)),
            original.copy(scheduledAt = Instant.MAX),
        )) {
      assertTrue(
          runCatching { repository.updateAppointment(uid, invalid) }.exceptionOrNull()
              is IllegalArgumentException
      )
    }
    assertEquals(original, storedAppointment(id))
  }

  /** Public mutations update both observers, and repeated deletion is harmless. */
  @Test
  fun publicMutationsReachActiveListAndDetailObservers(): Unit = runBlocking {
    val id = repository.addAppointment(uid, appointment())
    acknowledgeWrites()
    val original = requireNotNull(storedAppointment(id))
    val lists = Channel<List<Appointment>>(Channel.UNLIMITED)
    val details = Channel<Appointment?>(Channel.UNLIMITED)
    val listJob = launch { repository.observeAppointments(uid).collect { lists.send(it) } }
    val detailJob = launch { repository.observeAppointment(uid, id).collect { details.send(it) } }
    suspend fun expect(title: String?) =
        withTimeout(10_000) {
          while (lists.receive().firstOrNull()?.title != title) {
            /* Wait for the matching snapshot. */
          }
          while (details.receive()?.title != title) {
            /* Wait for the matching snapshot. */
          }
        }
    try {
      expect(original.title)
      repository.updateAppointment(uid, original.copy(title = "Changed"))
      expect("Changed")
      repository.deleteAppointment(uid, id)
      expect(null)
      acknowledgeWrites()
      assertFalse(serverDocument(id).exists())
      repository.deleteAppointment(uid, id)
      repository.deleteAppointment(uid, "missing")
      acknowledgeWrites()
      assertFalse(serverDocument(id).exists())
    } finally {
      listJob.cancel()
      detailJob.cancel()
    }
  }

  /** Offline deletion is applied locally before reconnecting, then synchronized to the server. */
  @Test
  fun offlineDeletionIsVisibleAndThenSynchronizes(): Unit = runBlocking {
    val id = repository.addAppointment(uid, appointment())
    acknowledgeWrites()
    requireNotNull(storedAppointment(id))
    db.disableNetwork().await()
    try {
      assertReturnsWithoutServer("deleteAppointment") { repository.deleteAppointment(uid, id) }
      withTimeout(10_000) { repository.observeAppointment(uid, id).first { it == null } }
      assertFalse(collection().document(id).get(Source.CACHE).await().exists())
      assertTrue(
          withTimeout(10_000) { repository.observeAppointments(uid).first { it.isEmpty() } }
              .isEmpty()
      )
    } finally {
      db.enableNetwork().await()
    }
    acknowledgeWrites()
    assertFalse(serverDocument(id).exists())
  }

  /** Invalid owner/document paths cannot enqueue a deletion. */
  @Test
  fun invalidDeletionPathsLeaveStoredAppointmentUnchanged(): Unit = runBlocking {
    val id = repository.addAppointment(uid, appointment())
    acknowledgeWrites()
    for (value in listOf("", " ", "nested/path")) {
      assertTrue(
          runCatching { repository.deleteAppointment(value, id) }.exceptionOrNull()
              is IllegalArgumentException
      )
      assertTrue(
          runCatching { repository.deleteAppointment(uid, value) }.exceptionOrNull()
              is IllegalArgumentException
      )
    }
    assertTrue(serverDocument(id).exists())
  }

  /** Keeps the default instance constructor compatible with the emulator-connected SDK. */
  @Test
  fun defaultConstructorUsesTheSharedInstance(): Unit = runBlocking {
    val id = AppointmentRepositoryFirestore().addAppointment(uid, appointment())
    acknowledgeWrites()
    assertContent(appointment(), storedAppointment(id))
  }

  /** Preserves patient information while assigning fresh identity and server creation time. */
  @Test
  fun addAndObserveRoundTripWithServerAssignedMetadata(): Unit = runBlocking {
    val input = appointment().copy(id = "ignored", createdAt = Instant.EPOCH)
    val id = repository.addAppointment(uid, input)
    assertTrue(id.isNotBlank())
    assertFalse(id == input.id)
    acknowledgeWrites()

    val saved = storedAppointment(id)
    assertContent(input, saved)
    assertEquals(id, saved!!.id)
    assertNotNull(saved.createdAt)
    assertNull(storedAppointment("ignored"))
  }

  /** Stores each recorded category and leaves optional patient text absent when not supplied. */
  @Test
  fun everyTypeRoundTripsWithNullOptionalFields(): Unit = runBlocking {
    for (type in AppointmentType.entries) {
      val input = appointment().copy(type = type, location = null, notes = null)
      val id = repository.addAppointment(uid, input)
      acknowledgeWrites()
      assertContent(input, storedAppointment(id))
    }
  }

  /** Confirms the persisted field names and types match the schema used by the rules. */
  @Test
  fun storedFieldsMatchTheDeclaredSchema(): Unit = runBlocking {
    val id = repository.addAppointment(uid, appointment())
    acknowledgeWrites()
    val document = serverDocument(id)
    assertEquals(
        setOf("title", "scheduledAt", "type", "location", "notes", "createdAt", "reminder"),
        document.data!!.keys,
    )
    assertEquals("Oncology consultation", document.getString("title"))
    assertEquals(appointment().scheduledAt, document.getTimestamp("scheduledAt")!!.toInstant())
    assertEquals("CONSULTATION", document.getString("type"))
    assertEquals("ONE_HOUR", document.getString("reminder"))
    assertEquals("HUG", document.getString("location"))
    assertEquals("Bring documents", document.getString("notes"))
    assertNotNull(document.getTimestamp("createdAt"))
  }

  /** Treats a server-confirmed absent document and an empty collection as ordinary empty states. */
  @Test
  fun missingAppointmentAndEmptyCollectionAreReported(): Unit = runBlocking {
    assertNull(storedAppointment("missing"))
    assertEquals(
        emptyList<Appointment>(),
        withTimeout(10_000) { repository.observeAppointments(uid).first() },
    )
  }

  /** Reads minimal valid stored data even when optional keys are omitted entirely. */
  @Test
  fun omittedOptionalFieldsLoadAsNull(): Unit = runBlocking {
    rawAppointment("minimal", rawFields())
    serverDocument("minimal")
    val saved = storedAppointment("minimal")
    assertNotNull(saved)
    assertNull(saved!!.location)
    assertNull(saved.notes)
  }

  /** Preserves recorded instants through daylight-saving transitions and subsecond precision. */
  @Test
  fun recordedTimesRoundTripWithoutTimeZoneConversion(): Unit = runBlocking {
    for (time in
        listOf("2026-03-29T00:30:00Z", "2026-10-25T01:30:00Z", "2026-10-15T08:00:00.123456Z")) {
      val input = appointment(time)
      val id = repository.addAppointment(uid, input)
      acknowledgeWrites()
      assertContent(input, storedAppointment(id))
    }
  }

  /** Orders equal-time records by their owning IDs, independently of editable titles. */
  @Test
  fun observationOrdersByScheduledTimeThenId(): Unit = runBlocking {
    rawAppointment(
        "later",
        rawFields().put("scheduledAt", JSONObject().put("timestampValue", "2026-10-16T08:00:00Z")),
    )
    rawAppointment("b", rawFields())
    rawAppointment("a", rawFields())
    // Populate the complete query cache before testing the observable ordering contract.
    withTimeout(10_000) { collection().orderBy("scheduledAt").get(Source.SERVER).await() }
    val entries = withTimeout(10_000) { repository.observeAppointments(uid).first { it.size == 3 } }
    assertEquals(listOf("a", "b", "later"), entries.map { it.id })
  }

  /** Makes new writes visible to an already collecting appointment screen. */
  @Test
  fun activeObservationReceivesAnAddedAppointment(): Unit = runBlocking {
    val emissions = Channel<List<Appointment>>(Channel.UNLIMITED)
    val observation = launch { repository.observeAppointments(uid).collect { emissions.send(it) } }
    try {
      withTimeout(10_000) {
        assertTrue(emissions.receive().isEmpty())
        val id = repository.addAppointment(uid, appointment())
        var entries = emissions.receive()
        while (entries.none { it.id == id }) entries = emissions.receive()
        assertContent(appointment(), entries.single())
      }
    } finally {
      observation.cancel()
    }
  }

  /** Rejects invalid appointments before a local or server document can be created. */
  @Test
  fun invalidInputWritesNothing(): Unit = runBlocking {
    val invalid =
        listOf(
            appointment().copy(title = " "),
            appointment().copy(title = "t".repeat(101)),
            appointment().copy(location = "l".repeat(201)),
            appointment().copy(notes = "n".repeat(1001)),
            appointment().copy(scheduledAt = Instant.MIN),
        )
    for (entry in invalid) {
      assertTrue(
          runCatching { repository.addAppointment(uid, entry) }.exceptionOrNull()
              is IllegalArgumentException
      )
    }
    assertTrue(withTimeout(10_000) { collection().get(Source.SERVER).await() }.isEmpty)
  }

  /** Skips malformed records without dropping the valid appointments in the same collection. */
  @Test
  fun malformedDocumentsAreSkipped(): Unit = runBlocking {
    val malformed =
        listOf(
            rawFields().put("type", JSONObject().put("stringValue", "UNKNOWN")),
            rawFields().apply { remove("title") },
            rawFields().put("title", JSONObject().put("stringValue", " ")),
            rawFields().put("title", JSONObject().put("integerValue", "42")),
            rawFields().apply { remove("scheduledAt") },
            rawFields().put("scheduledAt", JSONObject().put("stringValue", "2026-10-15")),
            rawFields().put("location", JSONObject().put("integerValue", "42")),
            rawFields().put("notes", JSONObject().put("stringValue", "n".repeat(1001))),
            rawFields().apply { remove("createdAt") },
            rawFields().put("createdAt", JSONObject().put("nullValue", JSONObject.NULL)),
        )
    for ((index, fields) in malformed.withIndex()) {
      val id = "malformed-$index"
      rawAppointment(id, fields)
      serverDocument(id)
      assertNull(storedAppointment(id))
    }
    val validId = repository.addAppointment(uid, appointment())
    acknowledgeWrites()
    withTimeout(10_000) { collection().orderBy("scheduledAt").get(Source.SERVER).await() }
    val entries =
        withTimeout(10_000) {
          repository.observeAppointments(uid).first { it.any { entry -> entry.id == validId } }
        }
    assertEquals(listOf(validId), entries.map { it.id })
  }

  /** Preserves read errors instead of presenting another patient's collection as empty. */
  @Test
  fun unauthorizedObservationFails(): Unit = runBlocking {
    val otherUid = EmulatorTestData.createUser("other-appointment-owner")
    EmulatorTestData.signIn("appointment-owner")
    val error =
        withTimeout(10_000) {
          runCatching { repository.observeAppointments(otherUid).collect {} }.exceptionOrNull()
        }
    assertTrue(error is FirebaseFirestoreException)
    assertEquals(
        FirebaseFirestoreException.Code.PERMISSION_DENIED,
        (error as FirebaseFirestoreException).code,
    )
  }

  /** Keeps an unauthorized single observation distinguishable from a missing appointment. */
  @Test
  fun unauthorizedSingleObservationFails(): Unit = runBlocking {
    val otherUid = EmulatorTestData.createUser("other-appointment-owner")
    EmulatorTestData.signIn("appointment-owner")
    val error =
        withTimeout(10_000) {
          runCatching { repository.observeAppointment(otherUid, "not-cached").collect {} }
              .exceptionOrNull()
        }
    assertTrue(error is FirebaseFirestoreException)
    assertEquals(
        FirebaseFirestoreException.Code.PERMISSION_DENIED,
        (error as FirebaseFirestoreException).code,
    )
  }

  /** Allows a write and its observation to complete while networking remains disabled. */
  @Test
  fun offlineAdditionIsVisibleBeforeReconnectingAndThenSynchronizes(): Unit = runBlocking {
    lateinit var id: String
    db.disableNetwork().await()
    try {
      assertReturnsWithoutServer("addAppointment") {
        id = repository.addAppointment(uid, appointment())
      }
      val entries =
          withTimeout(10_000) {
            repository.observeAppointments(uid).first { it.any { entry -> entry.id == id } }
          }
      val local = entries.single()
      assertContent(appointment(), local)
      assertNull(local.createdAt)
      assertContent(appointment(), storedAppointment(id))
      assertTrue(collection().document(id).get(Source.CACHE).await().metadata.hasPendingWrites())
    } finally {
      db.enableNetwork().await()
    }
    acknowledgeWrites()
    val saved = storedAppointment(id)
    assertContent(appointment(), saved)
    assertNotNull(saved!!.createdAt)
    assertFalse(serverDocument(id).metadata.hasPendingWrites())
  }

  /** Retains both single-record and collection reads for data cached during an online session. */
  @Test
  fun cachedAppointmentsRemainReadableOffline(): Unit = runBlocking {
    val id = repository.addAppointment(uid, appointment())
    acknowledgeWrites()
    withTimeout(10_000) { collection().orderBy("scheduledAt").get(Source.SERVER).await() }
    val online = storedAppointment(id)
    db.disableNetwork().await()
    try {
      assertEquals(online, storedAppointment(id))
      assertEquals(
          listOf(online),
          withTimeout(10_000) { repository.observeAppointments(uid).first() },
      )
    } finally {
      db.enableNetwork().await()
    }
  }

  /** An empty offline cache emits null, then the same listener loads data after reconnecting. */
  @Test
  fun uncachedOfflineObservationEmitsNullAndLoadsAfterReconnecting(): Unit = runBlocking {
    rawAppointment("not-cached", rawFields())
    val emissions = Channel<Appointment?>(Channel.UNLIMITED)
    db.disableNetwork().await()
    val observation = launch {
      repository.observeAppointment(uid, "not-cached").collect { emissions.send(it) }
    }
    try {
      withTimeout(10_000) {
        assertNull(emissions.receive())
        db.enableNetwork().await()
        val loaded = emissions.receive()
        assertNotNull(loaded)
        assertEquals("not-cached", loaded!!.id)
        assertEquals("Consultation", loaded.title)
      }
    } finally {
      observation.cancel()
      db.enableNetwork().await()
    }
  }

  /** A live detail receives edits and deletion without creating another observation. */
  @Test
  fun singleObservationReceivesReplacementAndDeletion(): Unit = runBlocking {
    rawAppointment("live-detail", rawFields())
    // Prime the cache so the initial event is the fixture rather than an empty local snapshot.
    serverDocument("live-detail")
    val emissions = Channel<Appointment?>(Channel.UNLIMITED)
    val observation = launch {
      repository.observeAppointment(uid, "live-detail").collect { emissions.send(it) }
    }
    try {
      withTimeout(10_000) {
        assertEquals("Consultation", emissions.receive()!!.title)
        EmulatorTestData.replaceRawDocument(
            "users/$uid/appointments",
            "live-detail",
            rawFields().put("title", JSONObject().put("stringValue", "Rescheduled")).toString(),
        )
        assertEquals("Rescheduled", emissions.receive()!!.title)
        EmulatorTestData.deleteRawDocument("users/$uid/appointments/live-detail")
        assertNull(emissions.receive())
      }
    } finally {
      observation.cancel()
    }
  }

  /**
   * A caregiver the patient lets add to Planning adds an appointment signed with their uid and
   * first name; the patient reads who added it, and keeps it when correcting the appointment.
   */
  @Test
  fun caregiversAppointmentKeepsWhoAddedIt(): Unit = runBlocking {
    val carolUid = EmulatorTestData.createUser("appointment-carol") // carol is signed in
    EmulatorTestData.replaceRawDocument(
        "users/$uid/circle",
        carolUid,
        """{"firstName": {"stringValue": "Carol"},
            "relationship": {"stringValue": "SISTER"},
            "permissions": {"arrayValue": {"values": [{"stringValue": "PLANNING"}]}},
            "canAdd": {"arrayValue": {"values": [{"stringValue": "PLANNING"}]}},
            "inviteCode": {"stringValue": "ABCDEFGHJK"}}""",
    )
    val added = appointment().copy(addedBy = carolUid, addedByName = "Carol")
    val id = repository.addAppointment(uid, added)
    acknowledgeWrites()

    EmulatorTestData.signIn("appointment-owner")
    assertContent(added, storedAppointment(id))

    repository.updateAppointment(uid, added.copy(id = id, location = "HUG, building B"))
    acknowledgeWrites()
    val corrected = serverDocument(id)
    assertEquals("HUG, building B", corrected.getString("location"))
    assertEquals(carolUid, corrected.getString("addedBy"))
    assertEquals("Carol", corrected.getString("addedByName"))
  }

  /** Exercises deferred server refusal while proving add does not wait for acknowledgement. */
  @Test
  fun rejectedWriteIsAbsentAfterReconnecting(): Unit = runBlocking {
    val otherUid = EmulatorTestData.createUser("other-appointment-owner")
    EmulatorTestData.signIn("appointment-owner")
    lateinit var id: String
    db.disableNetwork().await()
    try {
      assertReturnsWithoutServer("addAppointment") {
        id = repository.addAppointment(otherUid, appointment())
      }
      assertTrue(
          db.collection("users")
              .document(otherUid)
              .collection("appointments")
              .document(id)
              .get(Source.CACHE)
              .await()
              .exists()
      )
    } finally {
      db.enableNetwork().await()
    }
    acknowledgeWrites()
    // The user is told that the change was undone
    withTimeout(10_000) { rejectedWrites.unseen.first { it == 1 } }
    EmulatorTestData.signIn("other-appointment-owner")
    val document = db.collection("users").document(otherUid).collection("appointments").document(id)
    assertFalse(withTimeout(10_000) { document.get(Source.SERVER).await() }.exists())
    assertFalse(document.get(Source.CACHE).await().exists())
  }

  /** Carol, in the owner's circle, may add to, edit and delete in Planning. Returns her uid. */
  private suspend fun carolMayEditThePlanning(): String {
    val carolUid = EmulatorTestData.createUser("appointment-editor")
    EmulatorTestData.replaceRawDocument(
        "users/$uid/circle",
        carolUid,
        """{"firstName": {"stringValue": "Carol"},
            "relationship": {"stringValue": "SISTER"},
            "permissions": {"arrayValue": {"values": [{"stringValue": "PLANNING"}]}},
            "canAdd": {"arrayValue": {"values": [{"stringValue": "PLANNING"}]}},
            "canEditAndDelete": {"arrayValue": {"values": [{"stringValue": "PLANNING"}]}},
            "inviteCode": {"stringValue": "ABCDEFGHJK"}}""",
    )
    return carolUid
  }

  /** The owner's notification [id] as the server has it, read as the owner. */
  private suspend fun ownersNotification(id: String): DocumentSnapshot =
      withTimeout(10_000) {
        db.collection("users/$uid/notifications").document(id).get(Source.SERVER).await()
      }

  /**
   * A caregiver the patient lets edit and delete in Planning signs their edit, at the server's
   * time; the patient's next edit removes their name and keeps the time, and who added it never
   * changes.
   */
  @Test
  fun caregiverEdit_isSigned_andThePatientsNextEditRemovesTheName(): Unit = runBlocking {
    val id = repository.addAppointment(uid, appointment())
    acknowledgeWrites()
    val carolUid = carolMayEditThePlanning()
    EmulatorTestData.signIn("appointment-editor")
    val edited =
        appointment().copy(id = id, notes = "Fasting", editedBy = carolUid, editedByName = "Carol")
    repository.updateAppointment(uid, edited)
    acknowledgeWrites()
    assertEquals(0, rejectedWrites.unseen.value)
    assertContent(edited, storedAppointment(id))
    val editedAt = serverDocument(id).getTimestamp(AppointmentRepositoryFirestore.FIELD_EDITED_AT)
    assertNotNull("edited at the server's time", editedAt)

    EmulatorTestData.signIn("appointment-owner")
    repository.updateAppointment(uid, appointment().copy(id = id, notes = "Mine"))
    acknowledgeWrites()
    assertEquals(0, rejectedWrites.unseen.value)
    val document = serverDocument(id)
    assertFalse(document.contains(AppointmentRepositoryFirestore.FIELD_EDITED_BY))
    assertFalse(document.contains(AppointmentRepositoryFirestore.FIELD_EDITED_BY_NAME))
    assertEquals("Mine", document.getString(AppointmentRepositoryFirestore.FIELD_NOTES))
    assertEquals(editedAt, document.getTimestamp("editedAt"))
  }

  @Test
  fun eachCaregiverEdit_tellsThePatient_againButNotOnARetry(): Unit = runBlocking {
    val id = repository.addAppointment(uid, appointment())
    acknowledgeWrites()
    val carolUid = carolMayEditThePlanning()
    val notify = NotifyThePatient(NotificationRepositoryFirestore(db))
    val news = "APPOINTMENT_EDITED_$id"
    val sent = mutableListOf<Timestamp?>()
    for (notes in listOf("Fasting", "Bring the scan")) {
      EmulatorTestData.signIn("appointment-editor")
      val edited =
          appointment().copy(id = id, notes = notes, editedBy = carolUid, editedByName = "Carol")
      notify.saveThenNotify(uid, NotificationKind.APPOINTMENT_EDITED, carolUid, "Carol") {
        repository.updateAppointment(uid, edited)
        id
      }
      acknowledgeWrites()
      EmulatorTestData.signIn("appointment-owner")
      val notification = ownersNotification(news)
      assertEquals("Carol", notification.getString("actorFirstName"))
      sent += notification.getTimestamp("createdAt")
    }
    // The second edit, newer, came again
    assertTrue(sent[1]!! > sent[0]!!)

    // Sending it again without a newer edit is refused, and only logged
    EmulatorTestData.signIn("appointment-editor")
    notify(uid, NotificationKind.APPOINTMENT_EDITED, id, carolUid, "Carol")
    acknowledgeWrites()
    EmulatorTestData.signIn("appointment-owner")
    assertEquals(sent[1], ownersNotification(news).getTimestamp("createdAt"))
    assertEquals(0, rejectedWrites.unseen.value)
  }

  /** Carol's notice of deleting the appointment [id], with its [title] and [date]. */
  private fun deletionNotice(id: String, carolUid: String, title: String, date: Instant) =
      CircleNotification(
          kind = NotificationKind.APPOINTMENT_DELETED,
          itemId = id,
          actorUid = carolUid,
          actorFirstName = "Carol",
          createdAt = Instant.now(),
          title = listOf(title),
          date = date,
      )

  @Test
  fun aCaregiversDeletion_andItsNotice_areOneWrite_acceptedOrRefusedTogether(): Unit = runBlocking {
    val kept = repository.addAppointment(uid, appointment())
    val deleted = repository.addAppointment(uid, appointment("2026-10-16T13:30:00Z"))
    acknowledgeWrites()
    val carolUid = carolMayEditThePlanning()
    EmulatorTestData.signIn("appointment-editor")

    // A notice that doesn't copy the appointment: the server refuses the deletion too
    repository.deleteAppointment(
        uid,
        kept,
        deletionNotice(kept, carolUid, "Something else", appointment().scheduledAt),
    )
    withTimeout(10_000) { rejectedWrites.unseen.first { it == 1 } }
    assertTrue(serverDocument(kept).exists())

    val time = Instant.parse("2026-10-16T13:30:00Z")
    repository.deleteAppointment(
        uid,
        deleted,
        deletionNotice(deleted, carolUid, "Oncology consultation", time),
    )
    acknowledgeWrites()
    assertFalse(serverDocument(deleted).exists())

    EmulatorTestData.signIn("appointment-owner")
    val notice = ownersNotification("APPOINTMENT_DELETED_$deleted")
    assertEquals("Carol", notice.getString("actorFirstName"))
    assertEquals(listOf("Oncology consultation"), notice.get("title"))
    assertEquals(time, notice.getTimestamp("date")!!.toInstant())
    assertFalse(ownersNotification("APPOINTMENT_DELETED_$kept").exists())
    // Only the refused one was reported
    assertEquals(1, rejectedWrites.unseen.value)
  }

  /**
   * A caregiver's deletion with its notice, made offline: it returns and the appointment is gone
   * from the phone at once; once back online, both reach the server.
   */
  @Test
  fun aCaregiversOfflineDeletion_andItsNotice_reachTheServerOnceBackOnline(): Unit = runBlocking {
    val time = Instant.parse("2026-10-16T13:30:00Z")
    val id = repository.addAppointment(uid, appointment("2026-10-16T13:30:00Z"))
    acknowledgeWrites()
    val carolUid = carolMayEditThePlanning()
    EmulatorTestData.signIn("appointment-editor")
    requireNotNull(storedAppointment(id))

    db.disableNetwork().await()
    try {
      assertReturnsWithoutServer("deleteAppointment") {
        repository.deleteAppointment(
            uid,
            id,
            deletionNotice(id, carolUid, "Oncology consultation", time),
        )
      }
      withTimeout(10_000) { repository.observeAppointment(uid, id).first { it == null } }
      assertFalse(collection().document(id).get(Source.CACHE).await().exists())
    } finally {
      db.enableNetwork().await()
    }
    acknowledgeWrites()
    assertFalse(serverDocument(id).exists())
    assertEquals(0, rejectedWrites.unseen.value)

    EmulatorTestData.signIn("appointment-owner")
    val notice = ownersNotification("APPOINTMENT_DELETED_$id")
    assertEquals("Carol", notice.getString("actorFirstName"))
    assertEquals(listOf("Oncology consultation"), notice.get("title"))
    assertEquals(time, notice.getTimestamp("date")!!.toInstant())
  }

  @Test
  fun aNoticeThatIsntThisAppointmentsDeletion_isRefusedLocally_andNothingIsDeleted(): Unit =
      runBlocking {
        val id = repository.addAppointment(uid, appointment())
        acknowledgeWrites()
        val notice = deletionNotice(id, "carol", "Oncology consultation", appointment().scheduledAt)

        for (wrong in
            listOf(
                notice.copy(itemId = "another"),
                notice.copy(kind = NotificationKind.SYMPTOM_DELETED),
                notice.copy(title = emptyList()),
            )) {
          val result = runCatching { repository.deleteAppointment(uid, id, wrong) }
          assertTrue(result.exceptionOrNull() is IllegalArgumentException)
        }
        assertTrue(serverDocument(id).exists())
      }
}
