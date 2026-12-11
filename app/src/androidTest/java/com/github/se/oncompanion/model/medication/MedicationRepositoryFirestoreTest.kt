// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.medication

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.domain.medication.ManageMedicationSchedule
import com.github.se.oncompanion.domain.medication.toDraft
import com.github.se.oncompanion.model.common.toCalendarDay
import com.github.se.oncompanion.model.common.toCalendarDayInstant
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.notification.NotificationRepositoryFirestore
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.assertReturnsOffline
import com.github.se.oncompanion.utils.assertReturnsWithoutServer
import com.github.se.oncompanion.utils.assertSameContent
import com.github.se.oncompanion.utils.retryAuthEmulator
import com.google.firebase.FirebaseApp
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.util.UUID
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.produceIn
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Tests of [MedicationRepositoryFirestore]. */
@RunWith(AndroidJUnit4::class)
class MedicationRepositoryFirestoreTest {

  private lateinit var repository: MedicationRepositoryFirestore
  private lateinit var rejectedWrites: RejectedWrites
  private lateinit var aliceUid: String

  private val db
    get() = FirebaseEmulator.firestore

  private val september29 = LocalDate.of(2026, 9, 29)

  /** 29 September at midnight in Switzerland, as a Firestore REST value. */
  private val rawDay = """{"timestampValue": "2026-09-28T22:00:00Z"}"""

  @Before
  fun setUp(): Unit = runBlocking {
    EmulatorTestData.signOut()
    db.enableNetwork().await()
    aliceUid = EmulatorTestData.createUser("alice")
    rejectedWrites = RejectedWrites()
    repository = MedicationRepositoryFirestore(db, rejectedWrites)
  }

  @After
  fun tearDown(): Unit = runBlocking {
    db.enableNetwork().await()
    FirebaseEmulator.auth.signOut()
  }

  /** A prescription of two medications, with every field filled in the first one. */
  private fun prescription(id: String = "presc-1") =
      Prescription(
          id = id,
          prescribedBy = "Dr. Martin · Oncology",
          prescribedOn = september29,
          medications =
              listOf(
                  Medication(
                      id = "$id-ondansetron",
                      prescriptionId = id,
                      name = "Ondansetron 8 mg",
                      dosage = "1 tablet",
                      frequency = "Twice a day",
                      startDate = LocalDate.of(2026, 10, 1),
                      durationDays = 5,
                  ),
                  Medication(
                      id = "$id-dexamethasone",
                      prescriptionId = id,
                      name = "Dexamethasone 4 mg",
                      startDate = september29,
                  ),
              ),
      )

  /** [id] edited: new doctor and date, Dexamethasone changed and now first, Ondansetron gone. */
  private fun edited(id: String = "presc-1") =
      prescription(id)
          .copy(
              prescribedBy = "Dr. Leroy",
              prescribedOn = LocalDate.of(2026, 9, 30),
              medications =
                  listOf(
                      Medication(
                          id = "$id-dexamethasone",
                          prescriptionId = id,
                          name = "Dexamethasone 8 mg",
                          dosage = "2 tablets",
                          startDate = LocalDate.of(2026, 10, 2),
                          durationDays = 3,
                      ),
                      Medication(
                          id = "$id-new",
                          prescriptionId = id,
                          name = "Metoclopramide 10 mg",
                          startDate = september29,
                      ),
                  ),
          )

  private fun singleMedication(
      id: String,
      prescribedOn: LocalDate,
      name: String = "Paracetamol 1 g",
      startDate: LocalDate = prescribedOn,
  ) =
      Prescription(
          id = id,
          prescribedOn = prescribedOn,
          medications =
              listOf(
                  Medication(
                      id = "$id-med",
                      prescriptionId = id,
                      name = name,
                      startDate = startDate,
                  )
              ),
      )

  private fun assertSameContent(expected: Prescription, actual: Prescription?) =
      assertSameContent(expected, actual) { it.copy(createdAt = null) }

  /** Adds [prescriptions] for alice, then waits until the server accepted them. */
  private suspend fun addAndAck(vararg prescriptions: Prescription) {
    prescriptions.forEach { repository.addPrescription(aliceUid, it) }
    awaitServerAck()
  }

  /** The first value of alice's prescription [id] that satisfies [predicate]. */
  private suspend fun observed(
      id: String,
      predicate: (Prescription?) -> Boolean = { true },
  ): Prescription? = repository.observePrescription(aliceUid, id).awaitFirst(predicate)

  /** Runs [block] with this device offline, and brings it back online even if it fails. */
  private suspend fun <T> offline(block: suspend () -> T): T {
    db.disableNetwork().await()
    try {
      return block()
    } finally {
      db.enableNetwork().await()
    }
  }

  /** Waits until every pending write was acknowledged or rejected by the server. */
  private suspend fun awaitServerAck() {
    withTimeout(10.seconds) { db.waitForPendingWrites().await() }
  }

  /** Waits until the server's rejection of one write was reported, so the user is told. */
  private suspend fun awaitRejectionReported() {
    withTimeout(10.seconds) { rejectedWrites.unseen.first { it == 1 } }
  }

  /** Checks that [write] is refused on the device, before anything is written. */
  private suspend fun assertRefused(what: String, write: suspend () -> Unit) {
    val error = runCatching { write() }.exceptionOrNull()
    assertTrue("$what: $error", error is IllegalArgumentException)
  }

  /** Collects [stream] until it fails: it may first emit what this device has cached. */
  private suspend fun assertPermissionDenied(stream: Flow<*>) {
    try {
      withTimeout(10.seconds) { stream.collect {} }
      fail("Expected FirebaseFirestoreException")
    } catch (e: FirebaseFirestoreException) {
      assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, e.code)
    }
  }

  private fun prescriptionDocument(id: String) =
      db.collection("users").document(aliceUid).collection("prescriptions").document(id)

  /** Reads the document of alice's prescription [id] from the server. */
  private suspend fun serverPrescription(id: String): DocumentSnapshot =
      withTimeout(10.seconds) { prescriptionDocument(id).get(Source.SERVER).await() }

  /** The medications stored in the document of prescription [id] on the server, in order. */
  @Suppress("UNCHECKED_CAST")
  private suspend fun serverMedications(id: String): List<Map<String, Any?>> =
      (serverPrescription(id).get("medications") as List<Map<String, Any?>>?).orEmpty()

  private suspend fun serverMedicationIds(id: String) = serverMedications(id).map { it["id"] }

  /** Writes alice's prescription [id] with the REST [fields], as another device would. */
  private suspend fun storeElsewhere(id: String, fields: String) =
      EmulatorTestData.replaceRawDocument("users/$aliceUid/prescriptions", id, fields)

  /**
   * The REST fields of a prescription document dated 29 September, holding one medication per (ID,
   * name) pair. A `null` name gives a medication without a name, which is malformed.
   */
  private fun rawPrescription(vararg medications: Pair<String, String?>): String =
      rawPrescriptionOf(*medications.map { (id, name) -> rawMedication(id, name) }.toTypedArray())

  /** Like [rawPrescription], from entries built with [rawMedication]. */
  private fun rawPrescriptionOf(vararg medications: String): String =
      """{"prescribedOn": $rawDay, "createdAt": $rawDay,
        "medications": {"arrayValue": {"values": [${medications.joinToString()}]}}}"""

  /**
   * The REST value of one medication of a prescription document, starting on 29 September.
   * [durationDays] is the REST value of its duration, e.g. `{"integerValue": "5"}`.
   */
  private fun rawMedication(id: String, name: String?, durationDays: String? = null): String {
    val nameField = name?.let { """"name": {"stringValue": "$it"},""" }.orEmpty()
    val durationField = durationDays?.let { """"durationDays": $it,""" }.orEmpty()
    return """{"mapValue": {"fields": {"id": {"stringValue": "$id"}, $nameField $durationField
        "startDate": $rawDay}}}"""
  }

  /** The REST value of a duration of [days], as stored. */
  private fun days(days: String) = """{"integerValue": "$days"}"""

  /**
   * Waits for the next value of one running collection that satisfies [predicate]. Unlike
   * [awaitFirst], which starts a new listener each time, it follows a single listener through
   * several changes.
   */
  private suspend fun <T> ReceiveChannel<T>.awaitNext(predicate: (T) -> Boolean = { true }): T =
      withTimeout(10.seconds) {
        var value = receive()
        while (!predicate(value)) value = receive()
        value
      }

  /** Waits for the first value of the stream that satisfies [predicate]. */
  private suspend fun <T> Flow<T>.awaitFirst(predicate: (T) -> Boolean = { true }): T =
      withTimeout(10.seconds) { first { predicate(it) } }

  // ---- new IDs ----

  @Test
  fun newIdsAreUniqueAndNotBlank() {
    val first = repository.newId()
    val second = repository.newId()

    assertTrue(first.isNotBlank())
    assertNotEquals(first, second)
  }

  // ---- add and read ----

  @Test
  fun withNothingStored_theStreamsAreEmpty(): Unit = runBlocking {
    assertNull(observed("nothing"))
    assertEquals(emptyList<Prescription>(), repository.observePrescriptions(aliceUid).awaitFirst())
    assertEquals(emptyList<Medication>(), repository.observeMedications(aliceUid).awaitFirst())
  }

  @Test
  fun add_readsBackTheSameContent_withTheServersCreationTime_inBothStreams(): Unit = runBlocking {
    repository.addPrescription(aliceUid, prescription().copy(createdAt = Instant.EPOCH))
    assertSameContent(prescription(), observed("presc-1"))

    awaitServerAck()
    val stored = observed("presc-1")
    assertSameContent(prescription(), stored)
    // Set once the server confirms, at its time, not the one the device sent
    assertTrue(
        "${stored!!.createdAt}",
        stored.createdAt!!.isAfter(Instant.parse("2020-01-01T00:00:00Z")),
    )
    val listed = repository.observePrescriptions(aliceUid).awaitFirst { it.isNotEmpty() }.single()
    assertSameContent(prescription(), listed)
    assertNotNull(listed.createdAt)
    assertEquals("an accepted write is not reported", 0, rejectedWrites.unseen.value)
  }

  @Test
  fun bothStreams_emitAgainWhenAPrescriptionIsAdded_alwaysWithItsMedications(): Unit = runBlocking {
    val prescriptions = repository.observePrescriptions(aliceUid)
    val medications = repository.observeMedications(aliceUid)
    assertTrue(prescriptions.awaitFirst().isEmpty())
    assertTrue(medications.awaitFirst().isEmpty())

    repository.addPrescription(aliceUid, prescription())

    val added = prescriptions.awaitFirst { it.isNotEmpty() }
    assertEquals(listOf("presc-1"), added.map { it.id })
    assertEquals(2, added.single().medications.size)
    assertEquals(2, medications.awaitFirst { it.isNotEmpty() }.size)
  }

  @Test
  fun addWithOnlyRequiredFieldsRoundTrips(): Unit = runBlocking {
    val minimal = singleMedication("minimal", september29)
    addAndAck(minimal)

    val stored = observed("minimal")
    assertSameContent(minimal, stored)
    assertNull(stored!!.prescribedBy)
    assertNull(stored.medications.single().durationDays)
  }

  @Test
  fun medicationsAreReadBackInTheOrderTheyWereSaved(): Unit = runBlocking {
    // IDs chosen so that neither the ID nor the name gives the saved order
    val names = listOf("Zolpidem", "Amoxicillin", "Metoclopramide", "Bisoprolol")
    val ordered =
        prescription()
            .copy(
                medications =
                    names.mapIndexed { index, name ->
                      Medication(
                          id = "med-${names.size - index}",
                          prescriptionId = "presc-1",
                          name = name,
                          startDate = september29,
                      )
                    }
            )
    addAndAck(ordered)

    assertEquals(names, observed("presc-1")!!.medications.map { it.name })
  }

  @Test
  fun addWritesOneDocumentHoldingTheMedications(): Unit = runBlocking {
    addAndAck(prescription())

    val prescriptionDoc = serverPrescription("presc-1")
    assertEquals("Dr. Martin · Oncology", prescriptionDoc.getString("prescribedBy"))
    assertNotNull(prescriptionDoc.getTimestamp("prescribedOn"))
    assertNotNull(prescriptionDoc.getTimestamp("createdAt"))

    // The medications are a list inside the document, in the order they were saved
    assertEquals(
        listOf("presc-1-ondansetron", "presc-1-dexamethasone"),
        serverMedicationIds("presc-1"),
    )
    assertEquals(
        mapOf(
            "id" to "presc-1-ondansetron",
            "name" to "Ondansetron 8 mg",
            "dosage" to "1 tablet",
            "frequency" to "Twice a day",
            "startDate" to Timestamp(Instant.parse("2026-09-30T22:00:00Z")),
            "durationDays" to 5L,
        ),
        serverMedications("presc-1").first(),
    )
  }

  @Test
  fun datesAreStoredAsMidnightInSwitzerland(): Unit = runBlocking {
    // 29 September is in summer time (UTC+2), 15 January in winter time (UTC+1)
    val winter = LocalDate.of(2026, 1, 15)
    val summerAndWinter =
        prescription()
            .copy(
                medications =
                    listOf(
                        Medication(
                            id = "winter-med",
                            prescriptionId = "presc-1",
                            name = "Paracetamol 1 g",
                            startDate = winter,
                        )
                    )
            )
    addAndAck(summerAndWinter)

    assertEquals(
        Instant.parse("2026-09-28T22:00:00Z"),
        serverPrescription("presc-1").getTimestamp("prescribedOn")!!.toInstant(),
    )
    assertEquals(
        Timestamp(Instant.parse("2026-01-14T23:00:00Z")),
        serverMedications("presc-1").singleOrNull()?.get("startDate"),
    )
    assertSameContent(summerAndWinter, observed("presc-1"))
  }

  @Test
  fun invalidWrites_areRefusedOnTheDevice_andChangeNothing(): Unit = runBlocking {
    // A new prescription without medications, or already carrying an editor
    for (invalid in
        listOf(
            prescription().copy(medications = emptyList()),
            prescription().copy(editedBy = "carol", editedByName = "Carol"),
        )) {
      assertRefused("add $invalid") { repository.addPrescription(aliceUid, invalid) }
    }
    awaitServerAck()
    assertFalse(serverPrescription("presc-1").exists())

    addAndAck(prescription())
    assertRefused("update without medications") {
      repository.updatePrescription(aliceUid, edited().copy(medications = emptyList()))
    }
    // A notice that isn't this prescription's deletion
    val notice =
        CircleNotification(
            kind = NotificationKind.PRESCRIPTION_DELETED,
            itemId = "presc-1",
            actorUid = "carol",
            actorFirstName = "Carol",
            createdAt = Instant.now(),
            title = listOf("Ondansetron 8 mg", "Dexamethasone 4 mg"),
            date = september29.toCalendarDayInstant(),
        )
    for (wrong in
        listOf(
            notice.copy(itemId = "presc-2"),
            notice.copy(kind = NotificationKind.SYMPTOM_DELETED),
            notice.copy(actorFirstName = " "),
        )) {
      assertRefused("delete with $wrong") {
        repository.deletePrescription(aliceUid, "presc-1", wrong)
      }
    }
    awaitServerAck()
    assertSameContent(prescription(), observed("presc-1"))
    assertTrue(serverPrescription("presc-1").exists())
  }

  @Test
  fun anotherUsersPrescriptions_arentReturned_andReadingAlicesIsDenied(): Unit = runBlocking {
    addAndAck(prescription())
    val bobUid = EmulatorTestData.createUser("bob")

    assertNull(repository.observePrescription(bobUid, "presc-1").awaitFirst())
    assertPermissionDenied(repository.observePrescriptions(aliceUid))
    assertPermissionDenied(repository.observePrescription(aliceUid, "presc-1"))
  }

  @Test
  fun deleteOfAnotherUsersPrescriptionReturnsButIsRejectedAndReported(): Unit = runBlocking {
    val bobUid = EmulatorTestData.createUser("bob")
    repository.addPrescription(bobUid, prescription())
    awaitServerAck()
    EmulatorTestData.signIn("alice")

    // Returns once deleted on the device, before the server answers
    assertReturnsOffline(db, "deletePrescription") {
      repository.deletePrescription(bobUid, "presc-1")
    }
    awaitServerAck()
    awaitRejectionReported()

    EmulatorTestData.signIn("bob")
    val server =
        withTimeout(10.seconds) {
          db.collection("users")
              .document(bobUid)
              .collection("prescriptions")
              .document("presc-1")
              .get(Source.SERVER)
              .await()
        }
    assertTrue("the rejected deletion keeps the prescription on the server", server.exists())
  }

  // ---- order ----

  @Test
  fun prescriptions_newestPrescribedFirst_thenOnTheSameDayNewestSaved_unconfirmedFirst(): Unit =
      runBlocking {
        // Saved in an order that neither the date nor the time saved gives alone
        addAndAck(singleMedication("august", LocalDate.of(2026, 8, 20)))
        addAndAck(singleMedication("saved-first", september29))
        addAndAck(singleMedication("saved-second", september29))
        addAndAck(singleMedication("mid", LocalDate.of(2026, 9, 12)))
        // Saved offline: not confirmed by the server yet, so it counts as the most recent
        db.disableNetwork().await()
        repository.addPrescription(aliceUid, singleMedication("pending", september29))

        val observed = repository.observePrescriptions(aliceUid).awaitFirst { it.size == 5 }

        assertEquals(
            listOf("pending", "saved-second", "saved-first", "mid", "august"),
            observed.map { it.id },
        )
      }

  @Test
  fun medications_earliestStartFirst_thenByName(): Unit = runBlocking {
    // presc-1: Ondansetron starts on 1 Oct, Dexamethasone on 29 Sep
    addAndAck(
        prescription(),
        singleMedication("other", september29, name = "Amoxicillin"),
        singleMedication("old", LocalDate.of(2026, 9, 12), name = "Zolpidem"),
    )

    val observed = repository.observeMedications(aliceUid).awaitFirst { it.size == 4 }

    assertEquals(
        listOf("Zolpidem", "Amoxicillin", "Dexamethasone 4 mg", "Ondansetron 8 mg"),
        observed.map { it.name },
    )
    assertEquals(prescription().medications.first(), observed.last())
  }

  // ---- stored values the security rules don't check ----

  @Test
  fun observePrescriptionsSkipsMalformedDocuments(): Unit = runBlocking {
    addAndAck(prescription())
    // A prescription without a date, one without medications, and one whose first medication has
    // no name
    storeElsewhere("no-date", """{"prescribedBy": {"stringValue": "Dr. Nobody"}}""")
    storeElsewhere("no-medications", rawPrescription())
    storeElsewhere(
        "no-name",
        rawPrescription("no-name-med" to null, "named-med" to "Paracetamol 1 g"),
    )
    // A valid one written afterwards tells us the stream has seen the malformed documents too
    addAndAck(singleMedication("after", LocalDate.of(2026, 9, 30)))

    val observed = repository.observePrescriptions(aliceUid).awaitFirst { it.size >= 3 }

    // Same day: presc-1 was saved after the creation time written in the raw document
    assertEquals(listOf("after", "presc-1", "no-name"), observed.map { it.id })
    assertEquals(listOf("named-med"), observed.last().medications.map { it.id })
  }

  @Test
  fun aStoredPrescriptionWithoutADate_orWithOnlyInvalidMedications_readsAsNone(): Unit =
      runBlocking {
        storeElsewhere("no-date", """{"prescribedBy": {"stringValue": "Dr. Nobody"}}""")
        storeElsewhere(
            "all-invalid",
            rawPrescriptionOf(
                rawMedication("blank-name", " "),
                rawMedication("zero", "Paracetamol 1 g", days("0")),
            ),
        )
        addAndAck(prescription())

        assertNull(observed("no-date"))
        assertNull(observed("all-invalid"))
        val observed = repository.observeMedications(aliceUid).awaitFirst { it.isNotEmpty() }
        assertEquals(
            prescription().medications.map { it.id }.sorted(),
            observed.map { it.id }.sorted(),
        )
      }

  @Test
  fun storedMedicationsWithAnInvalidIdNameOrDuration_orARepeatedId_areLeftOut(): Unit =
      runBlocking {
        storeElsewhere(
            "mixed",
            rawPrescriptionOf(
                rawMedication("valid-1", "Paracetamol 1 g"),
                rawMedication("blank-name", "   "),
                rawMedication("long-name", "a".repeat(Medication.MAX_TEXT_LENGTH + 1)),
                rawMedication(" ", "Blank ID"),
                rawMedication("valid-2", "a".repeat(Medication.MAX_TEXT_LENGTH)),
                rawMedication("one-day", "Paracetamol 1 g", days("1")),
                rawMedication("zero", "Paracetamol 1 g", days("0")),
                rawMedication("negative", "Paracetamol 1 g", days("-3")),
                rawMedication("too-long", "Paracetamol 1 g", days("3651")),
                rawMedication("decimal", "Paracetamol 1 g", """{"doubleValue": 1.5}"""),
                // 2^32 + 5: would read as 5 days if it were cut down to an Int
                rawMedication("too-big", "Paracetamol 1 g", days("4294967301")),
                rawMedication("text", "Paracetamol 1 g", """{"stringValue": "5"}"""),
                rawMedication("max", "Paracetamol 1 g", days("3650")),
                // Repeated: the first one is kept
                rawMedication("valid-1", "Zolpidem"),
            ),
        )

        val stored = observed("mixed")!!.medications

        assertEquals(listOf("valid-1", "valid-2", "one-day", "max"), stored.map { it.id })
        assertEquals(listOf(null, null, 1, 3650), stored.map { it.durationDays })
        assertEquals("Paracetamol 1 g", stored.first().name)
      }

  @Test
  fun aPrescriptionSavedBeforeUs43_readsAsThePatientsOwn_confirmed(): Unit = runBlocking {
    storeElsewhere("presc-old", rawPrescription("old-1" to "Paracetamol"))
    val old = observed("presc-old") { it != null }!!
    assertTrue(old.isConfirmed)
    assertEquals(null, old.addedBy)
    assertNull("answered before it was recorded", old.answeredAt)
    assertNull("saved before prescriptions had a note", old.note)
  }

  // ---- update and delete ----

  @Test
  fun update_replacesTheFieldsAndMedications_keepsCreatedAt_andLeavesTheOthers(): Unit =
      runBlocking {
        val other = singleMedication("other", LocalDate.of(2026, 9, 12))
        addAndAck(prescription(), other)
        val createdAt = observed("presc-1")!!.createdAt
        assertNotNull(createdAt)
        val stream = repository.observePrescriptions(aliceUid)
        stream.awaitFirst { it.size == 2 }

        repository.updatePrescription(aliceUid, edited().copy(createdAt = Instant.EPOCH))

        assertSameContent(edited(), observed("presc-1"))
        val updated = stream.awaitFirst { list ->
          list
              .find { it.id == "presc-1" }
              ?.let {
                it.prescribedBy == "Dr. Leroy" && it.medications.last().id == "presc-1-new"
              } == true
        }
        assertSameContent(edited(), updated.single { it.id == "presc-1" })
        awaitServerAck()
        assertSameContent(edited(), observed("presc-1"))
        // The medications left out are gone from the document
        assertEquals(listOf("presc-1-dexamethasone", "presc-1-new"), serverMedicationIds("presc-1"))
        assertEquals(createdAt, observed("presc-1")!!.createdAt)
        assertSameContent(other, observed("other"))
      }

  @Test
  fun delete_removesThePrescriptionAndItsMedications_fromEveryStream_leavingTheOthers(): Unit =
      runBlocking {
        val other = singleMedication("other", LocalDate.of(2026, 9, 12))
        addAndAck(prescription(), other)
        val prescriptions = repository.observePrescriptions(aliceUid)
        val medications = repository.observeMedications(aliceUid)
        prescriptions.awaitFirst { it.size == 2 }

        repository.deletePrescription(aliceUid, "presc-1")

        assertNull(observed("presc-1"))
        assertEquals(listOf("other"), prescriptions.awaitFirst { it.size == 1 }.map { it.id })
        assertEquals(listOf("other-med"), medications.awaitFirst { it.size == 1 }.map { it.id })
        awaitServerAck()
        assertFalse(serverPrescription("presc-1").exists())
        assertSameContent(other, observed("other"))
      }

  @Test
  fun updateOrDeleteOfAnUnknownPrescription_changesNothing(): Unit = runBlocking {
    repository.updatePrescription(aliceUid, edited())
    awaitServerAck()
    assertNull(observed("presc-1"))
    assertFalse(serverPrescription("presc-1").exists())

    addAndAck(prescription())
    repository.deletePrescription(aliceUid, "nothing")
    awaitServerAck()
    assertSameContent(prescription(), observed("presc-1"))
  }

  @Test
  fun observePrescriptionEmitsTheUpdateThenTheDeletion(): Unit = runBlocking {
    addAndAck(prescription())
    val values = repository.observePrescription(aliceUid, "presc-1").produceIn(this)
    assertSameContent(prescription(), values.awaitNext())

    repository.updatePrescription(aliceUid, edited())
    assertSameContent(edited(), values.awaitNext { it?.prescribedBy == "Dr. Leroy" })

    repository.deletePrescription(aliceUid, "presc-1")
    assertNull(values.awaitNext { it == null })
    values.cancel()
  }

  // ---- offline ----

  @Test
  fun cachedConfirmedMedicationsReturnWithoutServer() = runBlocking {
    addAndAck(prescription())
    offline {
      assertReturnsWithoutServer("cached medications") {
        assertEquals(2, repository.getCachedMedications(aliceUid).size)
      }
    }
  }

  @Test
  fun offline_addReturnsAtOnce_andEveryStreamShowsIt_beforeTheServerConfirms(): Unit = runBlocking {
    db.disableNetwork().await()
    assertNull(withTimeout(5.seconds) { observed("nothing") })

    assertReturnsWithoutServer("addPrescription") {
      repository.addPrescription(aliceUid, prescription())
    }

    val cached = withTimeout(5.seconds) { observed("presc-1") }
    assertSameContent(prescription(), cached)
    assertNull("Not confirmed by the server yet", cached!!.createdAt)
    assertSameContent(
        prescription(),
        repository.observePrescriptions(aliceUid).awaitFirst { it.isNotEmpty() }.single(),
    )
    assertEquals(2, repository.observeMedications(aliceUid).awaitFirst { it.isNotEmpty() }.size)
  }

  @Test
  fun offline_updateAndDeleteReturnAtOnce_andDeletingAnUnknownOneChangesNothing(): Unit =
      runBlocking {
        addAndAck(prescription())
        db.disableNetwork().await()

        assertReturnsWithoutServer("deletePrescription of an unknown one") {
          repository.deletePrescription(aliceUid, "presc-2")
        }
        assertEquals(
            listOf("presc-1"),
            repository.observePrescriptions(aliceUid).awaitFirst().map { it.id },
        )
        assertReturnsWithoutServer("updatePrescription") {
          repository.updatePrescription(aliceUid, edited())
        }
        assertSameContent(edited(), withTimeout(5.seconds) { observed("presc-1") })
        assertReturnsWithoutServer("deletePrescription") {
          repository.deletePrescription(aliceUid, "presc-1")
        }
        assertNull(withTimeout(5.seconds) { observed("presc-1") })
      }

  @Test
  fun aNoteIsSavedOffline_thenAnEditChangesOrErasesIt(): Unit = runBlocking {
    val withNote = prescription().copy(note = "Take with food")
    offline {
      assertReturnsWithoutServer("addPrescription") {
        repository.addPrescription(aliceUid, withNote)
      }
      assertSameContent(withNote, observed("presc-1"))
    }
    awaitServerAck()
    assertEquals("Take with food", serverPrescription("presc-1").getString("note"))

    for (note in listOf("Ask about the side effects", null)) {
      repository.updatePrescription(aliceUid, withNote.copy(note = note))
      awaitServerAck()
      assertEquals(note, serverPrescription("presc-1").getString("note"))
      assertEquals(note, observed("presc-1") { it?.note == note }!!.note)
    }
  }

  @Test
  fun observePrescriptionEmitsAPrescriptionThisDeviceNeverLoadedOnceBackOnline(): Unit =
      runBlocking {
        db.disableNetwork().await()
        // Saved from another device: this one, offline, has never seen it
        storeElsewhere("elsewhere", rawPrescription("elsewhere-med" to "Zolpidem"))
        val values = repository.observePrescription(aliceUid, "elsewhere").produceIn(this)
        assertNull(values.awaitNext())

        db.enableNetwork().await()

        val found = values.awaitNext { it != null }
        assertEquals(listOf("elsewhere-med"), found!!.medications.map { it.id })
        values.cancel()
      }

  @Test
  fun aPrescriptionDeletedOrChangedElsewhere_showsTheCachedCopyOffline_thenTheChange(): Unit =
      runBlocking {
        for (deleted in listOf(true, false)) {
          val id = if (deleted) "deleted" else "changed"
          addAndAck(prescription(id))
          db.disableNetwork().await()
          // Changed from another device while this one is offline: it still shows its cached copy
          if (deleted) EmulatorTestData.deleteRawDocument("users/$aliceUid/prescriptions/$id")
          else storeElsewhere(id, rawPrescription("changed-elsewhere" to "Zolpidem"))
          val values = repository.observePrescription(aliceUid, id).produceIn(this)
          assertSameContent(prescription(id), values.awaitNext())

          db.enableNetwork().await()

          if (deleted) assertNull(values.awaitNext { it == null })
          else
              assertEquals(
                  listOf("changed-elsewhere"),
                  values.awaitNext { it?.medications?.size == 1 }!!.medications.map { it.id },
              )
          values.cancel()
        }
      }

  @Test
  fun anOfflineUpdateOrDelete_ofAPrescriptionThisDeviceNeverLoaded_coversAllItsMedications(): Unit =
      runBlocking {
        for (delete in listOf(false, true)) {
          val id = if (delete) "deleted" else "updated"
          // On the server with two medications, but this device has never loaded it
          EmulatorTestData.createRawDocument(
              "users/$aliceUid/prescriptions",
              id,
              rawPrescription(
                  "$id-dexamethasone" to "Dexamethasone 4 mg",
                  "$id-never-seen" to "Zolpidem",
              ),
          )
          offline {
            if (delete)
                assertReturnsWithoutServer("delete") { repository.deletePrescription(aliceUid, id) }
            else
                assertReturnsWithoutServer("update") {
                  repository.updatePrescription(aliceUid, edited(id))
                }
          }
          awaitServerAck()

          if (delete) assertFalse(serverPrescription(id).exists())
          else {
            assertSameContent(edited(id), observed(id))
            assertEquals(listOf("$id-dexamethasone", "$id-new"), serverMedicationIds(id))
          }
        }
        // Nothing is left of the deleted one's medications
        assertEquals(
            listOf("updated-dexamethasone", "updated-new"),
            repository
                .observeMedications(aliceUid)
                .awaitFirst { it.size == 2 }
                .map { it.id }
                .sorted(),
        )
      }

  @Test
  fun anOfflineUpdate_replacesTheWholeList_overOneChangedElsewhere_beforeOrAfterIt(): Unit =
      runBlocking {
        for (updatedFirst in listOf(false, true)) {
          val id = if (updatedFirst) "updated-first" else "updated-last"
          addAndAck(prescription(id))
          offline {
            if (updatedFirst)
                assertReturnsWithoutServer("update") {
                  repository.updatePrescription(aliceUid, edited(id))
                }
            // Another device adds a medication that this one, offline, never sees
            storeElsewhere(
                id,
                rawPrescription(
                    "$id-ondansetron" to "Ondansetron 8 mg",
                    "$id-dexamethasone" to "Dexamethasone 4 mg",
                    "$id-added-elsewhere" to "Zolpidem",
                ),
            )
            if (!updatedFirst)
                assertReturnsWithoutServer("update") {
                  repository.updatePrescription(aliceUid, edited(id))
                }
          }
          // This device's change reaches the server last, so its list is the one kept
          awaitServerAck()

          val expected = listOf("$id-dexamethasone", "$id-new")
          assertEquals(id, expected, serverMedicationIds(id))
          val medications =
              repository.observeMedications(aliceUid).awaitFirst { all ->
                all.count { it.prescriptionId == id } == 2
              }
          assertEquals(
              id,
              expected,
              medications.filter { it.prescriptionId == id }.map { it.id }.sorted(),
          )
        }
      }

  @Test
  fun offlineUpdateOfAPrescriptionThatNeverExistedIsRejectedByTheServer(): Unit = runBlocking {
    offline {
      // The device can't tell whether presc-1 exists: the update is kept for the server to decide
      assertReturnsWithoutServer("updatePrescription") {
        repository.updatePrescription(aliceUid, edited())
      }
      assertTrue(repository.observePrescriptions(aliceUid).awaitFirst().isEmpty())
    }
    awaitServerAck()
    awaitRejectionReported()
    assertFalse(serverPrescription("presc-1").exists())
    assertTrue(repository.observeMedications(aliceUid).awaitFirst { it.isEmpty() }.isEmpty())
  }

  @Test
  fun offlineUpdateOfAPrescriptionKnownAsDeletedWritesNothing(): Unit = runBlocking {
    addAndAck(prescription())
    repository.deletePrescription(aliceUid, "presc-1")
    awaitServerAck()
    db.disableNetwork().await()

    assertReturnsWithoutServer("updatePrescription") {
      repository.updatePrescription(aliceUid, edited())
    }

    // Nothing was written, not even on the device while waiting for the server
    assertTrue(repository.observeMedications(aliceUid).awaitFirst().isEmpty())
  }

  // ---- reminders ----

  /** [prescription] with the patient's reminder [times] on its first medication. */
  private fun Prescription.remindedAt(vararg times: LocalTime) =
      copy(
          medications =
              listOf(medications[0].copy(reminderTimes = times.toList())) + medications.drop(1)
      )

  @Test
  fun reminders_roundTripOffline_storedAsHoursAndMinutesByMedication(): Unit = runBlocking {
    val reminded = prescription().remindedAt(LocalTime.of(9, 0), LocalTime.of(18, 30))
    offline {
      assertReturnsWithoutServer("add") { repository.addPrescription(aliceUid, reminded) }
      assertSameContent(reminded, observed(reminded.id) { it != null })
    }
    awaitServerAck()
    assertEquals(
        mapOf("presc-1-ondansetron" to listOf("09:00", "18:30")),
        serverPrescription(reminded.id).get("reminders"),
    )

    // Changed, then turned off: the field goes away with the last time
    repository.updatePrescription(aliceUid, reminded.remindedAt(LocalTime.of(8, 0)))
    awaitServerAck()
    assertEquals(
        mapOf("presc-1-ondansetron" to listOf("08:00")),
        serverPrescription(reminded.id).get("reminders"),
    )
    repository.updatePrescription(aliceUid, reminded.remindedAt())
    awaitServerAck()
    assertFalse(serverPrescription(reminded.id).contains("reminders"))
    assertEquals(0, rejectedWrites.unseen.value)
  }

  @Test
  fun unreadableReminders_areLeftOut_keepingTheMedication(): Unit = runBlocking {
    val cases =
        listOf(
            listOf("9h"),
            listOf("09:00", "09:00"),
            // More than Medication.MAX_REMINDER_TIMES
            listOf("08:00", "12:00", "16:00", "20:00", "22:00"),
            "09:00",
            listOf(9),
        )
    for ((i, stored) in cases.withIndex()) {
      val id = "bad-reminders-$i"
      prescriptionDocument(id)
          .set(
              mapOf(
                  "prescribedOn" to Timestamp(Instant.parse("2026-09-28T22:00:00Z")),
                  "createdAt" to FieldValue.serverTimestamp(),
                  "medications" to
                      listOf(
                          mapOf(
                              "id" to "m1",
                              "name" to "Ondansetron 8 mg",
                              "startDate" to Timestamp.now(),
                          )
                      ),
                  "reminders" to mapOf("m1" to stored),
              )
          )
          .await()

      val read = observed(id) { it != null }!!
      assertEquals("$stored", emptyList<LocalTime>(), read.medications.single().reminderTimes)
    }
  }

  // ---- a caregiver's prescriptions ----

  /**
   * Carol, whom Alice lets see and add prescriptions, adds one for her: it is accepted, waiting for
   * Alice, who is then signed in.
   */
  private suspend fun carolAddsAPrescriptionForAlice(allowEditing: Boolean = false): Prescription {
    val carolUid = EmulatorTestData.createUser("presc-repo-carol")
    val editing =
        if (allowEditing)
            "\"canEditAndDelete\": {\"arrayValue\": {\"values\": [{\"stringValue\": \"PRESCRIPTIONS\"}]}},"
        else ""
    // Alice lets carol see and add prescriptions (from another device, bypassing the rules)
    EmulatorTestData.replaceRawDocument(
        "users/$aliceUid/circle",
        carolUid,
        """{"firstName": {"stringValue": "Carol"},
            "relationship": {"stringValue": "SISTER"},
            "permissions": {"arrayValue": {"values": [{"stringValue": "PRESCRIPTIONS"}]}},
            "canAdd": {"arrayValue": {"values": [{"stringValue": "PRESCRIPTIONS"}]}},
            $editing "inviteCode": {"stringValue": "ABCDEFGHJK"}}""",
    )
    val carols =
        prescription()
            .copy(
                addedBy = carolUid,
                addedByName = "Carol",
                confirmation = PrescriptionConfirmation.PENDING,
            )
    repository.addPrescription(aliceUid, carols)
    awaitServerAck()
    assertEquals("the server accepted it", 0, rejectedWrites.unseen.value)

    EmulatorTestData.signIn("alice")
    return carols
  }

  /** Alice's notification [id] as the server has it, read as Alice. */
  private suspend fun alicesNotification(id: String): DocumentSnapshot =
      withTimeout(10.seconds) {
        db.collection("users")
            .document(aliceUid)
            .collection("notifications")
            .document(id)
            .get(Source.SERVER)
            .await()
      }

  @Test
  fun caregiverEditsAndDeletesOffline_preservingConfirmationAndAuthor(): Unit = runBlocking {
    val schedule = ManageMedicationSchedule(repository, NotificationRepositoryFirestore(db))
    for (confirmation in
        listOf(PrescriptionConfirmation.PENDING, PrescriptionConfirmation.CONFIRMED)) {
      val saved = carolAddsAPrescriptionForAlice(allowEditing = true)
      if (confirmation == PrescriptionConfirmation.CONFIRMED) {
        assertTrue(schedule.update(aliceUid, saved.id, saved.toDraft()))
        awaitServerAck()
      }
      val before = serverPrescription(saved.id)
      val carolUid = EmulatorTestData.signIn("presc-repo-carol")
      val current = observed(saved.id) { it?.confirmation == confirmation }!!
      offline {
        assertReturnsWithoutServer("update") {
          assertTrue(
              schedule.update(
                  aliceUid,
                  saved.id,
                  current.toDraft().copy(prescribedBy = "Dr. Rossi"),
                  carolUid,
                  "Carol",
              )
          )
        }
        val local = observed(saved.id) { it?.editedBy == carolUid }!!
        assertEquals(confirmation, local.confirmation)
        assertEquals(saved.addedBy, local.addedBy)
        assertEquals(saved.medications, local.medications)
      }
      awaitServerAck()
      val stored = serverPrescription(saved.id)
      assertEquals(carolUid, stored.getString("editedBy"))
      assertEquals("Carol", stored.getString("editedByName"))
      assertEquals(confirmation.name, stored.getString("confirmation"))
      assertNotNull("edited at the server's time", stored.getTimestamp("editedAt"))
      assertEquals(before.getTimestamp("createdAt"), stored.getTimestamp("createdAt"))
      assertEquals(0, rejectedWrites.unseen.value)
      offline {
        assertReturnsWithoutServer("delete") { schedule.delete(aliceUid, saved.id) }
        assertNull(observed(saved.id) { it == null })
      }
      awaitServerAck()
      assertFalse(serverPrescription(saved.id).exists())
      assertEquals(0, rejectedWrites.unseen.value)
      EmulatorTestData.signIn("alice")
    }
  }

  @Test
  fun eachCaregiverEdit_stampsTheServersTime_andTellsAlice_whoseOwnEditClearsTheEditor(): Unit =
      runBlocking {
        val saved = carolAddsAPrescriptionForAlice(allowEditing = true)
        val schedule = ManageMedicationSchedule(repository, NotificationRepositoryFirestore(db))
        val news = "PRESCRIPTION_EDITED_${saved.id}"
        val sent = mutableListOf<Timestamp?>()
        for (doctor in listOf("Dr. Rossi", "Dr. Weber")) {
          val carolUid = EmulatorTestData.signIn("presc-repo-carol")
          assertTrue(
              schedule.update(
                  aliceUid,
                  saved.id,
                  saved.toDraft().copy(prescribedBy = doctor),
                  carolUid,
                  "Carol",
              )
          )
          awaitServerAck()
          assertEquals(carolUid, serverPrescription(saved.id).getString("editedBy"))
          EmulatorTestData.signIn("alice")
          val notification = alicesNotification(news)
          assertEquals("Carol", notification.getString("actorFirstName"))
          sent += notification.getTimestamp("createdAt")
        }
        // The second edit, newer, came again
        assertTrue(sent[1]!! > sent[0]!!)
        val edited = serverPrescription(saved.id).getTimestamp("editedAt")
        assertNotNull(edited)

        // Alice confirms it by saving the form: the editor goes, the time of the edit stays
        assertTrue(schedule.update(aliceUid, saved.id, saved.toDraft()))
        awaitServerAck()
        val stored = serverPrescription(saved.id)
        assertFalse(stored.contains("editedBy"))
        assertFalse(stored.contains("editedByName"))
        assertEquals(edited, stored.getTimestamp("editedAt"))
        assertEquals(sent[1], alicesNotification(news).getTimestamp("createdAt"))
        val reread = observed(saved.id) { it?.isConfirmed == true }!!
        assertNull(reread.editedBy)
        assertNull(reread.editedByName)
        assertEquals(saved.addedBy, reread.addedBy)
        assertEquals(0, rejectedWrites.unseen.value)
      }

  @Test
  fun aRejectedPrescription_leavesTheTimeOfItsLastEditOut(): Unit = runBlocking {
    val saved = carolAddsAPrescriptionForAlice(allowEditing = true)
    val carolUid = EmulatorTestData.signIn("presc-repo-carol")
    val schedule = ManageMedicationSchedule(repository, NotificationRepositoryFirestore(db))
    assertTrue(schedule.update(aliceUid, saved.id, saved.toDraft(), carolUid, "Carol"))
    awaitServerAck()
    EmulatorTestData.signIn("alice")

    assertTrue(schedule.reject(aliceUid, saved.id))
    awaitServerAck()

    assertEquals("the server accepted the rejection", 0, rejectedWrites.unseen.value)
    val rejected =
        db.collection("users")
            .document(aliceUid)
            .collection("rejectedPrescriptions")
            .document(saved.id)
            .get(Source.SERVER)
            .await()
    assertEquals(carolUid, rejected.getString("editedBy"))
    assertFalse(rejected.contains("editedAt"))
  }

  @Test
  fun aCaregiversDeletion_andItsNotice_areOneWrite_acceptedOrRefusedTogether(): Unit = runBlocking {
    val saved = carolAddsAPrescriptionForAlice(allowEditing = true)
    addAndAck(prescription("presc-2"))
    val carolUid = EmulatorTestData.signIn("presc-repo-carol")

    // A notice that doesn't copy the prescription: the server refuses the deletion too
    repository.deletePrescription(
        aliceUid,
        "presc-2",
        CircleNotification(
            kind = NotificationKind.PRESCRIPTION_DELETED,
            itemId = "presc-2",
            actorUid = carolUid,
            actorFirstName = "Carol",
            createdAt = Instant.now(),
            title = listOf("Something else"),
            date = september29.toCalendarDayInstant(),
        ),
    )
    awaitRejectionReported()
    assertTrue(serverPrescription("presc-2").exists())

    ManageMedicationSchedule(repository, NotificationRepositoryFirestore(db))
        .delete(aliceUid, saved.id, deletedBy = carolUid, deletedByName = "Carol")
    awaitServerAck()
    assertFalse(serverPrescription(saved.id).exists())

    EmulatorTestData.signIn("alice")
    val notice = alicesNotification("PRESCRIPTION_DELETED_${saved.id}")
    assertEquals("Carol", notice.getString("actorFirstName"))
    assertEquals(listOf("Ondansetron 8 mg", "Dexamethasone 4 mg"), notice.get("title"))
    assertEquals(
        september29,
        notice.getTimestamp("date")!!.toInstant().toCalendarDay(),
    )
    assertFalse(alicesNotification("PRESCRIPTION_DELETED_presc-2").exists())
    // Only the refused one was reported
    assertEquals(1, rejectedWrites.unseen.value)
  }

  /** A queued caregiver correction survives a patient confirmation on another device. */
  @Test
  fun offlineCaregiverEditPreservesPatientConfirmationMadeOnAnotherDevice(): Unit = runBlocking {
    val saved = carolAddsAPrescriptionForAlice(allowEditing = true)
    val patientEmail = FirebaseEmulator.auth.currentUser!!.email!!
    val app =
        FirebaseApp.initializeApp(
            FirebaseApp.getInstance().applicationContext,
            FirebaseApp.getInstance().options,
            "patient-confirmation-${UUID.randomUUID()}",
        )
    val patientDb = FirebaseFirestore.getInstance(app)
    val patientAuth = FirebaseAuth.getInstance(app)
    patientAuth.useEmulator(FirebaseEmulator.HOST, FirebaseEmulator.AUTH_PORT)
    patientDb.useEmulator(FirebaseEmulator.HOST, FirebaseEmulator.FIRESTORE_PORT)
    try {
      retryAuthEmulator("Sign in") {
        patientAuth.signInWithEmailAndPassword(patientEmail, "password123").await()
      }
      val carolUid = EmulatorTestData.signIn("presc-repo-carol")
      val cached = observed(saved.id) { it != null }!!
      assertEquals(PrescriptionConfirmation.PENDING, cached.confirmation)
      offline {
        assertReturnsWithoutServer("update") {
          assertTrue(
              ManageMedicationSchedule(repository)
                  .update(
                      aliceUid,
                      saved.id,
                      cached.toDraft().copy(prescribedBy = "Dr. Rossi"),
                      carolUid,
                      "Carol",
                  )
          )
        }
        // The patient's independent client confirms while the caregiver's write is queued.
        patientDb
            .collection("users")
            .document(aliceUid)
            .collection("prescriptions")
            .document(saved.id)
            .update(
                mapOf("confirmation" to "CONFIRMED", "answeredAt" to FieldValue.serverTimestamp())
            )
            .await()
      }
      awaitServerAck()
      val stored = serverPrescription(saved.id)
      assertEquals("Dr. Rossi", stored.getString("prescribedBy"))
      assertEquals("CONFIRMED", stored.getString("confirmation"))
      assertEquals(carolUid, stored.getString("editedBy"))
      assertEquals(saved.addedBy, stored.getString("addedBy"))
      assertEquals(0, rejectedWrites.unseen.value)
    } finally {
      patientAuth.signOut()
      patientDb.terminate().await()
      patientDb.clearPersistence().await()
      // Auth retains named apps in its emulator registry; deleting one breaks later emulator tests.
    }
  }

  @Test
  fun aCaregiversPrescription_roundTripsWaiting_thenThePatientConfirmsIt(): Unit = runBlocking {
    val carols = carolAddsAPrescriptionForAlice()
    val carolUid = carols.addedBy
    assertSameContent(carols, observed("presc-1"))
    // Not confirmed yet: none of its medications may be reminded
    assertEquals(emptyList<Medication>(), repository.observeMedications(aliceUid).awaitFirst())

    assertNull(carols.answeredAt)

    // Alice checks it and confirms it: who added it stays, and when she answered is the server's
    val before = Instant.now().minusSeconds(60)
    repository.confirmPrescription(
        aliceUid,
        carols.copy(prescribedBy = "Dr. Rossi", confirmation = PrescriptionConfirmation.CONFIRMED),
    )
    awaitServerAck()
    assertEquals(0, rejectedWrites.unseen.value)
    val confirmed = observed("presc-1") { it?.isConfirmed == true && it.answeredAt != null }
    val answeredAt = confirmed!!.answeredAt!!
    assertTrue("$answeredAt is the server's time of the answer", answeredAt.isAfter(before))
    assertEquals("Carol", confirmed.addedByName)
    assertEquals(carolUid, confirmed.addedBy)
    assertEquals("Dr. Rossi", confirmed.prescribedBy)
    assertEquals(
        carols.medications.map { it.id }.toSet(),
        repository
            .observeMedications(aliceUid)
            .awaitFirst { it.isNotEmpty() }
            .map { it.id }
            .toSet(),
    )

    // Her later edits keep when she answered
    repository.updatePrescription(aliceUid, confirmed.copy(prescribedBy = "Dr. Martin"))
    awaitServerAck()
    assertEquals(0, rejectedWrites.unseen.value)
    val edited = observed("presc-1") { it?.prescribedBy == "Dr. Martin" }
    assertEquals(answeredAt, edited!!.answeredAt)
  }

  @Test
  fun aCaregiversPrescription_thePatientRejectsIt_onlyTheCaregiverSeesIt_untilTheyDeleteIt(): Unit =
      runBlocking {
        val carols = carolAddsAPrescriptionForAlice()

        assertTrue(ManageMedicationSchedule(repository).reject(aliceUid, "presc-1"))
        awaitServerAck()

        // Gone from her prescriptions, and never reminded
        assertEquals("the server accepted the rejection", 0, rejectedWrites.unseen.value)
        assertNull(observed("presc-1") { it == null })
        assertEquals(emptyList<Medication>(), repository.observeMedications(aliceUid).awaitFirst())

        // Carol sees it was rejected, then deletes it once seen
        EmulatorTestData.signIn("presc-repo-carol")
        val seen =
            repository.observeRejectedPrescriptions(aliceUid, carols.addedBy!!).awaitFirst {
              it.isNotEmpty()
            }
        assertEquals(PrescriptionConfirmation.REJECTED, seen.single().confirmation)
        assertEquals("Carol", seen.single().addedByName)
        assertNotNull("rejected at the server's time", seen.single().answeredAt)
        repository.deleteRejectedPrescription(aliceUid, "presc-1")
        awaitServerAck()
        assertEquals(0, rejectedWrites.unseen.value)
        assertTrue(
            repository
                .observeRejectedPrescriptions(aliceUid, carols.addedBy)
                .awaitFirst { it.isEmpty() }
                .isEmpty()
        )
      }

  @Test
  fun thePatientSeesEveryPrescriptionTheyRejected_neverAsGone_untilItIsDeleted(): Unit =
      runBlocking {
        val carols = carolAddsAPrescriptionForAlice()
        val values = repository.observePrescriptionsWithRejected(aliceUid).produceIn(this)
        values.awaitNext { all -> all.any { it.id == "presc-1" } }

        assertTrue(ManageMedicationSchedule(repository).reject(aliceUid, "presc-1"))

        // Every value until it shows as rejected still has it: never in neither collection
        val seen = mutableListOf<List<Prescription>>()
        values.awaitNext { all ->
          seen += all
          all.any { it.id == "presc-1" && it.confirmation == PrescriptionConfirmation.REJECTED }
        }
        assertTrue(
            "a value had the prescription in neither collection: $seen",
            seen.all { all -> all.any { it.id == "presc-1" } },
        )
        values.cancel()
        awaitServerAck()

        // One Dave added and Alice rejected earlier (from another device, bypassing the rules)
        EmulatorTestData.replaceRawDocument(
            "users/$aliceUid/rejectedPrescriptions",
            "presc-dave",
            """{"addedBy": {"stringValue": "presc-repo-dave"}, "addedByName": {"stringValue": "Dave"},
            "confirmation": {"stringValue": "REJECTED"}, "prescribedOn": $rawDay,
            "createdAt": $rawDay,
            "medications": {"arrayValue": {"values": [${rawMedication("dave-1", "Ibuprofen")}]}}}""",
        )

        // Alice reads all her rejected prescriptions, whoever added them, with their medications
        val all = repository.observePrescriptionsWithRejected(aliceUid).awaitFirst { it.size == 2 }
        assertEquals(setOf("presc-1", "presc-dave"), all.map { it.id }.toSet())
        assertTrue(all.all { it.confirmation == PrescriptionConfirmation.REJECTED })
        assertEquals(
            carols.medications.map { it.name },
            all.single { it.id == "presc-1" }.medications.map { it.name },
        )

        // Carol may only read her own rejected ones: reading all of Alice's is refused
        EmulatorTestData.signIn("presc-repo-carol")
        assertPermissionDenied(repository.observePrescriptionsWithRejected(aliceUid))

        // Once Carol deleted hers, Alice only has Dave's left
        repository.deleteRejectedPrescription(aliceUid, "presc-1")
        awaitServerAck()
        EmulatorTestData.signIn("alice")
        assertEquals(
            listOf("presc-dave"),
            repository
                .observePrescriptionsWithRejected(aliceUid)
                .awaitFirst { it.size == 1 }
                .map { it.id },
        )
      }

  @Test
  fun caregiverEdit_keepsThePatientsReminders(): Unit = runBlocking {
    val schedule = ManageMedicationSchedule(repository)
    val saved = carolAddsAPrescriptionForAlice(allowEditing = true)
    // Alice confirms it and chooses a reminder in the same save
    val nine = LocalTime.of(9, 0)
    assertTrue(schedule.update(aliceUid, saved.id, saved.remindedAt(nine).toDraft()))
    awaitServerAck()

    val carolUid = EmulatorTestData.signIn("presc-repo-carol")
    val current = observed(saved.id) { it?.isConfirmed == true }!!
    // Carol's form doesn't hold alice's times
    val carolsDraft = current.remindedAt().toDraft().copy(prescribedBy = "Dr. Rossi")
    assertTrue(schedule.update(aliceUid, saved.id, carolsDraft, carolUid, "Carol"))
    awaitServerAck()

    val stored = serverPrescription(saved.id)
    assertEquals("Dr. Rossi", stored.getString("prescribedBy"))
    assertEquals(mapOf(saved.medications[0].id to listOf("09:00")), stored.get("reminders"))
    assertEquals(0, rejectedWrites.unseen.value)
    EmulatorTestData.signIn("alice")
  }
}
