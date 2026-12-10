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

  @Test
  fun cachedConfirmedMedicationsReturnWithoutServer() = runBlocking {
    repository.addPrescription(aliceUid, prescription())
    db.waitForPendingWrites().await()
    db.disableNetwork().await()
    try {
      assertReturnsWithoutServer("cached medications") {
        assertEquals(2, repository.getCachedMedications(aliceUid).size)
      }
    } finally {
      db.enableNetwork().await()
    }
  }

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

  private fun assertSameContent(expected: Prescription, actual: Prescription?) =
      assertSameContent(expected, actual) { it.copy(createdAt = null) }

  /** Waits until every pending write was acknowledged or rejected by the server. */
  private suspend fun awaitServerAck() {
    withTimeout(10.seconds) { db.waitForPendingWrites().await() }
  }

  /** Waits until the server's rejection of one write was reported, so the user is told. */
  private suspend fun awaitRejectionReported() {
    withTimeout(10.seconds) { rejectedWrites.unseen.first { it == 1 } }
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

  // ---- new IDs ----

  @Test
  fun newIdsAreUniqueAndNotBlank() {
    val first = repository.newId()
    val second = repository.newId()

    assertTrue(first.isNotBlank())
    assertNotEquals(first, second)
  }

  // ---- add / observe one ----

  @Test
  fun observeUnknownPrescriptionEmitsNull(): Unit = runBlocking {
    assertNull(repository.observePrescription(aliceUid, "nothing").awaitFirst())
  }

  @Test
  fun addThenObserveRoundTrip(): Unit = runBlocking {
    repository.addPrescription(aliceUid, prescription())

    assertSameContent(
        prescription(),
        repository.observePrescription(aliceUid, "presc-1").awaitFirst(),
    )

    awaitServerAck()
    val stored = repository.observePrescription(aliceUid, "presc-1").awaitFirst()
    assertSameContent(prescription(), stored)
    assertNotNull("createdAt is set once the server confirms", stored!!.createdAt)
    assertEquals("an accepted write is not reported", 0, rejectedWrites.unseen.value)
  }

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
      val current =
          repository.observePrescription(aliceUid, saved.id).awaitFirst {
            it?.confirmation == confirmation
          }!!
      db.disableNetwork().await()
      try {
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
        val local =
            repository.observePrescription(aliceUid, saved.id).awaitFirst {
              it?.editedBy == carolUid
            }!!
        assertEquals(confirmation, local.confirmation)
        assertEquals(saved.addedBy, local.addedBy)
        assertEquals(saved.medications, local.medications)
      } finally {
        db.enableNetwork().await()
      }
      awaitServerAck()
      val stored = serverPrescription(saved.id)
      assertEquals(carolUid, stored.getString("editedBy"))
      assertEquals("Carol", stored.getString("editedByName"))
      assertEquals(confirmation.name, stored.getString("confirmation"))
      assertNotNull("edited at the server's time", stored.getTimestamp("editedAt"))
      assertEquals(before.getTimestamp("createdAt"), stored.getTimestamp("createdAt"))
      assertEquals(0, rejectedWrites.unseen.value)
      db.disableNetwork().await()
      try {
        assertReturnsWithoutServer("delete") { schedule.delete(aliceUid, saved.id) }
        assertNull(repository.observePrescription(aliceUid, saved.id).awaitFirst { it == null })
      } finally {
        db.enableNetwork().await()
      }
      awaitServerAck()
      assertFalse(serverPrescription(saved.id).exists())
      assertEquals(0, rejectedWrites.unseen.value)
      EmulatorTestData.signIn("alice")
    }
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
  fun eachCaregiverEdit_stampsTheServersTime_andTellsAlice_whoseOwnEditKeepsTheTime(): Unit =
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
        assertEquals(edited, stored.getTimestamp("editedAt"))
        assertEquals(sent[1], alicesNotification(news).getTimestamp("createdAt"))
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
    repository.addPrescription(aliceUid, prescription("presc-2"))
    awaitServerAck()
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

  @Test
  fun aNoticeThatIsntThisPrescriptionsDeletion_isRefusedLocally_andNothingIsDeleted(): Unit =
      runBlocking {
        repository.addPrescription(aliceUid, prescription())
        awaitServerAck()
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
          val result = runCatching { repository.deletePrescription(aliceUid, "presc-1", wrong) }
          assertTrue(result.exceptionOrNull() is IllegalArgumentException)
        }
        assertTrue(serverPrescription("presc-1").exists())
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
      val cached = repository.observePrescription(aliceUid, saved.id).awaitFirst { it != null }!!
      assertEquals(PrescriptionConfirmation.PENDING, cached.confirmation)
      db.disableNetwork().await()
      try {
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
      } finally {
        db.enableNetwork().await()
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
  fun patientEditRemovesCaregiverEditorFields(): Unit = runBlocking {
    val saved = carolAddsAPrescriptionForAlice(allowEditing = true)
    val carolUid = EmulatorTestData.signIn("presc-repo-carol")
    val schedule = ManageMedicationSchedule(repository)
    assertTrue(schedule.update(aliceUid, saved.id, saved.toDraft(), carolUid, "Carol"))
    awaitServerAck()
    assertEquals(carolUid, serverPrescription(saved.id).getString("editedBy"))

    EmulatorTestData.signIn("alice")
    assertTrue(schedule.update(aliceUid, saved.id, saved.toDraft()))
    awaitServerAck()

    val stored = serverPrescription(saved.id)
    assertFalse(stored.contains("editedBy"))
    assertFalse(stored.contains("editedByName"))
    val reread =
        repository.observePrescription(aliceUid, saved.id).awaitFirst { it?.isConfirmed == true }!!
    assertNull(reread.editedBy)
    assertNull(reread.editedByName)
    assertEquals(saved.addedBy, reread.addedBy)
    assertEquals(0, rejectedWrites.unseen.value)
  }

  @Test
  fun creationWithEditorAttributionIsRejectedLocally(): Unit = runBlocking {
    val result = runCatching {
      repository.addPrescription(
          aliceUid,
          prescription().copy(editedBy = "carol", editedByName = "Carol"),
      )
    }
    assertTrue(result.exceptionOrNull() is IllegalArgumentException)
    assertFalse(serverPrescription("presc-1").exists())
  }

  @Test
  fun aCaregiversPrescription_roundTripsWaiting_thenThePatientConfirmsIt(): Unit = runBlocking {
    val carols = carolAddsAPrescriptionForAlice()
    val carolUid = carols.addedBy
    assertSameContent(carols, repository.observePrescription(aliceUid, "presc-1").awaitFirst())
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
    val confirmed =
        repository.observePrescription(aliceUid, "presc-1").awaitFirst {
          it?.isConfirmed == true && it.answeredAt != null
        }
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
    val edited =
        repository.observePrescription(aliceUid, "presc-1").awaitFirst {
          it?.prescribedBy == "Dr. Martin"
        }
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
        assertNull(repository.observePrescription(aliceUid, "presc-1").awaitFirst { it == null })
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
        try {
          withTimeout(10.seconds) {
            repository.observePrescriptionsWithRejected(aliceUid).collect {}
          }
          fail("Expected FirebaseFirestoreException")
        } catch (e: FirebaseFirestoreException) {
          assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, e.code)
        }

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
  fun aPrescriptionSavedBeforeUs43_readsAsThePatientsOwn_confirmed(): Unit = runBlocking {
    EmulatorTestData.replaceRawDocument(
        "users/$aliceUid/prescriptions",
        "presc-old",
        rawPrescription("old-1" to "Paracetamol"),
    )
    val old = repository.observePrescription(aliceUid, "presc-old").awaitFirst { it != null }!!
    assertTrue(old.isConfirmed)
    assertEquals(null, old.addedBy)
    assertNull("answered before it was recorded", old.answeredAt)
    assertNull("saved before prescriptions had a note", old.note)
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

  @Test
  fun addWithOnlyRequiredFieldsRoundTrips(): Unit = runBlocking {
    val minimal =
        Prescription(
            id = "minimal",
            prescribedOn = september29,
            medications =
                listOf(
                    Medication(
                        id = "minimal-med",
                        prescriptionId = "minimal",
                        name = "Paracetamol 1 g",
                        startDate = september29,
                    )
                ),
        )
    repository.addPrescription(aliceUid, minimal)
    awaitServerAck()

    val stored = repository.observePrescription(aliceUid, "minimal").awaitFirst()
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
    repository.addPrescription(aliceUid, ordered)
    awaitServerAck()

    assertEquals(
        names,
        repository.observePrescription(aliceUid, "presc-1").awaitFirst()!!.medications.map {
          it.name
        },
    )
  }

  @Test
  fun addIgnoresClientCreatedAt(): Unit = runBlocking {
    repository.addPrescription(aliceUid, prescription().copy(createdAt = Instant.EPOCH))
    awaitServerAck()

    val stored = repository.observePrescription(aliceUid, "presc-1").awaitFirst()
    assertNotNull(stored!!.createdAt)
    assertTrue(stored.createdAt!!.isAfter(Instant.parse("2020-01-01T00:00:00Z")))
  }

  @Test
  fun addInvalidPrescriptionThrowsAndStoresNothing(): Unit = runBlocking {
    try {
      repository.addPrescription(aliceUid, prescription().copy(medications = emptyList()))
      fail("Expected IllegalArgumentException")
    } catch (e: IllegalArgumentException) {
      // expected
    }
    awaitServerAck()

    assertFalse(serverPrescription("presc-1").exists())
  }

  @Test
  fun addWritesOneDocumentHoldingTheMedications(): Unit = runBlocking {
    repository.addPrescription(aliceUid, prescription())
    awaitServerAck()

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
    repository.addPrescription(aliceUid, summerAndWinter)
    awaitServerAck()

    assertEquals(
        Instant.parse("2026-09-28T22:00:00Z"),
        serverPrescription("presc-1").getTimestamp("prescribedOn")!!.toInstant(),
    )
    assertEquals(
        Timestamp(Instant.parse("2026-01-14T23:00:00Z")),
        serverMedications("presc-1").singleOrNull()?.get("startDate"),
    )
    assertSameContent(
        summerAndWinter,
        repository.observePrescription(aliceUid, "presc-1").awaitFirst(),
    )
  }

  @Test
  fun prescriptionsOfAnotherUserAreNotReturned(): Unit = runBlocking {
    repository.addPrescription(aliceUid, prescription())
    awaitServerAck()

    val bobUid = EmulatorTestData.createUser("bob")

    assertNull(repository.observePrescription(bobUid, "presc-1").awaitFirst())
  }

  // ---- observe prescriptions ----

  @Test
  fun observePrescriptionsEmitsAnEmptyListWhenThereAreNone(): Unit = runBlocking {
    assertEquals(emptyList<Prescription>(), repository.observePrescriptions(aliceUid).awaitFirst())
  }

  @Test
  fun observePrescriptionsEmitsPrescriptionsWithTheirMedications(): Unit = runBlocking {
    repository.addPrescription(aliceUid, prescription())
    awaitServerAck()

    val observed = repository.observePrescriptions(aliceUid).awaitFirst { it.isNotEmpty() }

    assertSameContent(prescription(), observed.single())
    assertNotNull(observed.single().createdAt)
  }

  @Test
  fun observePrescriptionsEmitsAgainWhenOneIsAdded(): Unit = runBlocking {
    val stream = repository.observePrescriptions(aliceUid)
    assertTrue(stream.awaitFirst().isEmpty())

    repository.addPrescription(aliceUid, prescription())

    assertEquals(listOf("presc-1"), stream.awaitFirst { it.isNotEmpty() }.map { it.id })
  }

  @Test
  fun observePrescriptionsNeverEmitsAPrescriptionWithoutItsMedications(): Unit = runBlocking {
    repository.addPrescription(aliceUid, prescription())

    val observed = repository.observePrescriptions(aliceUid).awaitFirst { it.isNotEmpty() }

    assertEquals(2, observed.single().medications.size)
  }

  @Test
  fun observePrescriptionsOrdersMostRecentlyPrescribedFirst(): Unit = runBlocking {
    repository.addPrescription(aliceUid, singleMedication("august", LocalDate.of(2026, 8, 20)))
    repository.addPrescription(aliceUid, singleMedication("september", september29))
    repository.addPrescription(aliceUid, singleMedication("mid", LocalDate.of(2026, 9, 12)))
    awaitServerAck()

    val observed = repository.observePrescriptions(aliceUid).awaitFirst { it.size == 3 }

    assertEquals(listOf("september", "mid", "august"), observed.map { it.id })
  }

  @Test
  fun observePrescriptionsOrdersSameDayByMostRecentlySaved(): Unit = runBlocking {
    repository.addPrescription(aliceUid, singleMedication("saved-first", september29))
    awaitServerAck()
    repository.addPrescription(aliceUid, singleMedication("saved-second", september29))
    awaitServerAck()
    // Saved offline: not confirmed by the server yet, so it counts as the most recent
    db.disableNetwork().await()
    repository.addPrescription(aliceUid, singleMedication("pending", september29))

    val observed = repository.observePrescriptions(aliceUid).awaitFirst { it.size == 3 }

    assertEquals(listOf("pending", "saved-second", "saved-first"), observed.map { it.id })
  }

  @Test
  fun observePrescriptionsSkipsMalformedDocuments(): Unit = runBlocking {
    repository.addPrescription(aliceUid, prescription())
    awaitServerAck()
    // A prescription without a date, one without medications, and one whose first medication has
    // no name
    EmulatorTestData.createRawDocument(
        "users/$aliceUid/prescriptions",
        "no-date",
        """{"prescribedBy": {"stringValue": "Dr. Nobody"}}""",
    )
    EmulatorTestData.createRawDocument(
        "users/$aliceUid/prescriptions",
        "no-medications",
        rawPrescription(),
    )
    EmulatorTestData.createRawDocument(
        "users/$aliceUid/prescriptions",
        "no-name",
        rawPrescription("no-name-med" to null, "named-med" to "Paracetamol 1 g"),
    )
    // A valid one written afterwards tells us the stream has seen the malformed documents too
    repository.addPrescription(aliceUid, singleMedication("after", LocalDate.of(2026, 9, 30)))
    awaitServerAck()

    val observed = repository.observePrescriptions(aliceUid).awaitFirst { it.size >= 3 }

    // Same day: presc-1 was saved after the creation time written in the raw document
    assertEquals(listOf("after", "presc-1", "no-name"), observed.map { it.id })
    assertEquals(listOf("named-med"), observed.last().medications.map { it.id })
  }

  @Test
  fun observePrescriptionsOfAnotherUserEndsWithPermissionDenied(): Unit = runBlocking {
    repository.addPrescription(aliceUid, prescription())
    awaitServerAck()
    EmulatorTestData.createUser("bob")

    try {
      // Collected until it fails: the stream may first emit what this device has cached
      withTimeout(10.seconds) { repository.observePrescriptions(aliceUid).collect {} }
      fail("Expected FirebaseFirestoreException")
    } catch (e: FirebaseFirestoreException) {
      assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, e.code)
    }
  }

  // ---- observe one prescription ----

  @Test
  fun observePrescriptionEmitsTheUpdateThenTheDeletion(): Unit = runBlocking {
    repository.addPrescription(aliceUid, prescription())
    awaitServerAck()
    val values = repository.observePrescription(aliceUid, "presc-1").produceIn(this)
    assertSameContent(prescription(), values.awaitNext())

    repository.updatePrescription(aliceUid, edited())
    assertSameContent(edited(), values.awaitNext { it?.prescribedBy == "Dr. Leroy" })

    repository.deletePrescription(aliceUid, "presc-1")
    assertNull(values.awaitNext { it == null })
    values.cancel()
  }

  @Test
  fun observePrescriptionEmitsNullForAMalformedDocument(): Unit = runBlocking {
    EmulatorTestData.createRawDocument(
        "users/$aliceUid/prescriptions",
        "malformed",
        """{"prescribedBy": {"stringValue": "Dr. Nobody"}}""",
    )

    assertNull(repository.observePrescription(aliceUid, "malformed").awaitFirst())
  }

  @Test
  fun observePrescriptionOfAnotherUserEndsWithPermissionDenied(): Unit = runBlocking {
    repository.addPrescription(aliceUid, prescription())
    awaitServerAck()
    EmulatorTestData.createUser("bob")

    try {
      // Collected until it fails: the stream may first emit what this device has cached
      withTimeout(10.seconds) { repository.observePrescription(aliceUid, "presc-1").collect {} }
      fail("Expected FirebaseFirestoreException")
    } catch (e: FirebaseFirestoreException) {
      assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, e.code)
    }
  }

  // ---- stored values the security rules don't check ----

  @Test
  fun medicationsWithAnInvalidIdOrNameAreLeftOut(): Unit = runBlocking {
    EmulatorTestData.createRawDocument(
        "users/$aliceUid/prescriptions",
        "mixed",
        rawPrescriptionOf(
            rawMedication("valid-1", "Paracetamol 1 g"),
            rawMedication("blank-name", "   "),
            rawMedication("long-name", "a".repeat(Medication.MAX_TEXT_LENGTH + 1)),
            rawMedication(" ", "Blank ID"),
            rawMedication("valid-2", "a".repeat(Medication.MAX_TEXT_LENGTH)),
        ),
    )

    val stored = repository.observePrescription(aliceUid, "mixed").awaitFirst()

    assertEquals(listOf("valid-1", "valid-2"), stored?.medications?.map { it.id })
  }

  @Test
  fun medicationsWithAnInvalidDurationAreLeftOut(): Unit = runBlocking {
    EmulatorTestData.createRawDocument(
        "users/$aliceUid/prescriptions",
        "mixed",
        rawPrescriptionOf(
            rawMedication("one-day", "Paracetamol 1 g", """{"integerValue": "1"}"""),
            rawMedication("zero", "Paracetamol 1 g", """{"integerValue": "0"}"""),
            rawMedication("negative", "Paracetamol 1 g", """{"integerValue": "-3"}"""),
            rawMedication("too-long", "Paracetamol 1 g", """{"integerValue": "3651"}"""),
            rawMedication("decimal", "Paracetamol 1 g", """{"doubleValue": 1.5}"""),
            // 2^32 + 5: would read as 5 days if it were cut down to an Int
            rawMedication("too-big", "Paracetamol 1 g", """{"integerValue": "4294967301"}"""),
            rawMedication("text", "Paracetamol 1 g", """{"stringValue": "5"}"""),
            rawMedication("max", "Paracetamol 1 g", """{"integerValue": "3650"}"""),
            rawMedication("no-end", "Paracetamol 1 g"),
        ),
    )

    val stored = repository.observePrescription(aliceUid, "mixed").awaitFirst()

    assertEquals(listOf("one-day", "max", "no-end"), stored?.medications?.map { it.id })
    assertEquals(listOf(1, 3650, null), stored?.medications?.map { it.durationDays })
  }

  @Test
  fun aMedicationIdRepeatedInAPrescriptionIsReadOnce(): Unit = runBlocking {
    EmulatorTestData.createRawDocument(
        "users/$aliceUid/prescriptions",
        "repeated",
        rawPrescription(
            "twice" to "Ondansetron 8 mg",
            "once" to "Dexamethasone 4 mg",
            "twice" to "Zolpidem",
        ),
    )

    val stored = repository.observePrescription(aliceUid, "repeated").awaitFirst()

    // The first one is kept
    assertEquals(listOf("twice", "once"), stored?.medications?.map { it.id })
    assertEquals("Ondansetron 8 mg", stored?.medications?.first()?.name)
  }

  @Test
  fun aPrescriptionWithOnlyInvalidMedicationsIsLeftOut(): Unit = runBlocking {
    EmulatorTestData.createRawDocument(
        "users/$aliceUid/prescriptions",
        "all-invalid",
        rawPrescriptionOf(
            rawMedication("blank-name", " "),
            rawMedication("zero", "Paracetamol 1 g", """{"integerValue": "0"}"""),
        ),
    )
    repository.addPrescription(aliceUid, prescription())
    awaitServerAck()

    assertNull(repository.observePrescription(aliceUid, "all-invalid").awaitFirst())
    val observed = repository.observeMedications(aliceUid).awaitFirst { it.isNotEmpty() }
    assertEquals(
        prescription().medications.map { it.id }.sorted(),
        observed.map { it.id }.sorted(),
    )
  }

  // ---- observe medications ----

  @Test
  fun observeMedicationsEmitsAnEmptyListWhenThereAreNone(): Unit = runBlocking {
    assertEquals(emptyList<Medication>(), repository.observeMedications(aliceUid).awaitFirst())
  }

  @Test
  fun observeMedicationsEmitsEveryMedicationEarliestStartFirstThenByName(): Unit = runBlocking {
    // presc-1: Ondansetron starts on 1 Oct, Dexamethasone on 29 Sep
    repository.addPrescription(aliceUid, prescription())
    repository.addPrescription(
        aliceUid,
        singleMedication("other", september29, name = "Amoxicillin", startDate = september29),
    )
    repository.addPrescription(
        aliceUid,
        singleMedication("old", LocalDate.of(2026, 9, 12), name = "Zolpidem"),
    )
    awaitServerAck()

    val observed = repository.observeMedications(aliceUid).awaitFirst { it.size == 4 }

    assertEquals(
        listOf("Zolpidem", "Amoxicillin", "Dexamethasone 4 mg", "Ondansetron 8 mg"),
        observed.map { it.name },
    )
    assertEquals(prescription().medications.first(), observed.last())
  }

  @Test
  fun observeMedicationsEmitsAgainWhenAPrescriptionIsAdded(): Unit = runBlocking {
    val stream = repository.observeMedications(aliceUid)
    assertTrue(stream.awaitFirst().isEmpty())

    repository.addPrescription(aliceUid, prescription())

    assertEquals(2, stream.awaitFirst { it.isNotEmpty() }.size)
  }

  // ---- update ----

  /** presc-1 edited: new doctor and date, Dexamethasone changed and now first, Ondansetron gone. */
  private fun edited() =
      prescription()
          .copy(
              prescribedBy = "Dr. Leroy",
              prescribedOn = LocalDate.of(2026, 9, 30),
              medications =
                  listOf(
                      Medication(
                          id = "presc-1-dexamethasone",
                          prescriptionId = "presc-1",
                          name = "Dexamethasone 8 mg",
                          dosage = "2 tablets",
                          startDate = LocalDate.of(2026, 10, 2),
                          durationDays = 3,
                      ),
                      Medication(
                          id = "presc-1-new",
                          prescriptionId = "presc-1",
                          name = "Metoclopramide 10 mg",
                          startDate = september29,
                      ),
                  ),
          )

  @Test
  fun updateReplacesTheFieldsAndTheMedications(): Unit = runBlocking {
    repository.addPrescription(aliceUid, prescription())
    awaitServerAck()

    repository.updatePrescription(aliceUid, edited())

    assertSameContent(edited(), repository.observePrescription(aliceUid, "presc-1").awaitFirst())
    awaitServerAck()
    assertSameContent(edited(), repository.observePrescription(aliceUid, "presc-1").awaitFirst())
  }

  @Test
  fun updateDeletesTheMedicationsLeftOut(): Unit = runBlocking {
    repository.addPrescription(aliceUid, prescription())
    awaitServerAck()

    repository.updatePrescription(aliceUid, edited())
    awaitServerAck()

    assertEquals(listOf("presc-1-dexamethasone", "presc-1-new"), serverMedicationIds("presc-1"))
  }

  @Test
  fun updateKeepsCreatedAt(): Unit = runBlocking {
    repository.addPrescription(aliceUid, prescription())
    awaitServerAck()
    val createdAt = repository.observePrescription(aliceUid, "presc-1").awaitFirst()!!.createdAt
    assertNotNull(createdAt)

    repository.updatePrescription(aliceUid, edited().copy(createdAt = Instant.EPOCH))
    awaitServerAck()

    assertEquals(
        createdAt,
        repository.observePrescription(aliceUid, "presc-1").awaitFirst()!!.createdAt,
    )
  }

  @Test
  fun updateLeavesOtherPrescriptionsUntouched(): Unit = runBlocking {
    val other = singleMedication("other", LocalDate.of(2026, 9, 12))
    repository.addPrescription(aliceUid, prescription())
    repository.addPrescription(aliceUid, other)
    awaitServerAck()

    repository.updatePrescription(aliceUid, edited())
    awaitServerAck()

    assertSameContent(other, repository.observePrescription(aliceUid, "other").awaitFirst())
  }

  @Test
  fun updateUnknownPrescriptionDoesNothing(): Unit = runBlocking {
    repository.updatePrescription(aliceUid, edited())
    awaitServerAck()

    assertNull(repository.observePrescription(aliceUid, "presc-1").awaitFirst())
    assertFalse(serverPrescription("presc-1").exists())
  }

  @Test
  fun updateInvalidPrescriptionThrowsAndKeepsTheStoredOne(): Unit = runBlocking {
    repository.addPrescription(aliceUid, prescription())
    awaitServerAck()

    try {
      repository.updatePrescription(aliceUid, edited().copy(medications = emptyList()))
      fail("Expected IllegalArgumentException")
    } catch (e: IllegalArgumentException) {
      // expected
    }
    awaitServerAck()

    assertSameContent(
        prescription(),
        repository.observePrescription(aliceUid, "presc-1").awaitFirst(),
    )
  }

  @Test
  fun observePrescriptionsEmitsTheUpdate(): Unit = runBlocking {
    repository.addPrescription(aliceUid, prescription())
    awaitServerAck()
    val stream = repository.observePrescriptions(aliceUid)
    stream.awaitFirst { it.isNotEmpty() }

    repository.updatePrescription(aliceUid, edited())

    val updated = stream.awaitFirst { list ->
      list.singleOrNull()?.let {
        it.prescribedBy == "Dr. Leroy" && it.medications.map { m -> m.id }.last() == "presc-1-new"
      } == true
    }
    assertSameContent(edited(), updated.single())
  }

  // ---- delete ----

  @Test
  fun deleteRemovesThePrescriptionAndItsMedications(): Unit = runBlocking {
    val other = singleMedication("other", LocalDate.of(2026, 9, 12))
    repository.addPrescription(aliceUid, prescription())
    repository.addPrescription(aliceUid, other)
    awaitServerAck()

    repository.deletePrescription(aliceUid, "presc-1")

    assertNull(repository.observePrescription(aliceUid, "presc-1").awaitFirst())
    awaitServerAck()
    assertFalse(serverPrescription("presc-1").exists())
    // The other prescription is untouched
    assertSameContent(other, repository.observePrescription(aliceUid, "other").awaitFirst())
    assertEquals(
        listOf("other-med"),
        repository.observeMedications(aliceUid).awaitFirst { it.size == 1 }.map { it.id },
    )
  }

  @Test
  fun deleteUnknownPrescriptionDoesNothing(): Unit = runBlocking {
    repository.addPrescription(aliceUid, prescription())
    awaitServerAck()

    repository.deletePrescription(aliceUid, "nothing")
    awaitServerAck()

    assertSameContent(
        prescription(),
        repository.observePrescription(aliceUid, "presc-1").awaitFirst(),
    )
  }

  @Test
  fun streamsEmitTheDeletion(): Unit = runBlocking {
    repository.addPrescription(aliceUid, prescription())
    awaitServerAck()
    val prescriptions = repository.observePrescriptions(aliceUid)
    val medications = repository.observeMedications(aliceUid)
    prescriptions.awaitFirst { it.isNotEmpty() }

    repository.deletePrescription(aliceUid, "presc-1")

    assertTrue(prescriptions.awaitFirst { it.isEmpty() }.isEmpty())
    assertTrue(medications.awaitFirst { it.isEmpty() }.isEmpty())
  }

  // ---- offline ----

  @Test
  fun addAndObserveWorkOffline(): Unit = runBlocking {
    db.disableNetwork().await()

    assertReturnsWithoutServer("addPrescription") {
      repository.addPrescription(aliceUid, prescription())
    }

    val cached =
        withTimeout(5.seconds) { repository.observePrescription(aliceUid, "presc-1").awaitFirst() }
    assertSameContent(prescription(), cached)
    assertNull("Not confirmed by the server yet", cached!!.createdAt)
  }

  @Test
  fun aNoteIsSavedOffline_thenAnEditChangesOrErasesIt(): Unit = runBlocking {
    db.disableNetwork().await()
    val withNote = prescription().copy(note = "Take with food")
    assertReturnsWithoutServer("addPrescription") { repository.addPrescription(aliceUid, withNote) }
    assertSameContent(withNote, repository.observePrescription(aliceUid, "presc-1").awaitFirst())
    db.enableNetwork().await()
    awaitServerAck()
    assertEquals("Take with food", serverPrescription("presc-1").getString("note"))

    for (note in listOf("Ask about the side effects", null)) {
      repository.updatePrescription(aliceUid, withNote.copy(note = note))
      awaitServerAck()
      assertEquals(note, serverPrescription("presc-1").getString("note"))
      assertEquals(
          note,
          repository
              .observePrescription(aliceUid, "presc-1")
              .awaitFirst { it?.note == note }!!
              .note,
      )
    }
  }

  @Test
  fun observeUnknownPrescriptionOfflineEmitsNull(): Unit = runBlocking {
    db.disableNetwork().await()

    assertNull(
        withTimeout(5.seconds) { repository.observePrescription(aliceUid, "nothing").awaitFirst() }
    )
  }

  @Test
  fun observePrescriptionEmitsAPrescriptionThisDeviceNeverLoadedOnceBackOnline(): Unit =
      runBlocking {
        db.disableNetwork().await()
        // Saved from another device: this one, offline, has never seen it
        EmulatorTestData.createRawDocument(
            "users/$aliceUid/prescriptions",
            "elsewhere",
            rawPrescription("elsewhere-med" to "Zolpidem"),
        )
        val values = repository.observePrescription(aliceUid, "elsewhere").produceIn(this)
        assertNull(values.awaitNext())

        db.enableNetwork().await()

        val found = values.awaitNext { it != null }
        assertEquals(listOf("elsewhere-med"), found!!.medications.map { it.id })
        values.cancel()
      }

  @Test
  fun observePrescriptionEmitsNullOnceBackOnlineWhenItWasDeletedElsewhere(): Unit = runBlocking {
    repository.addPrescription(aliceUid, prescription())
    awaitServerAck()
    db.disableNetwork().await()
    // Deleted from another device while this one is offline: it still shows its cached copy
    EmulatorTestData.deleteRawDocument("users/$aliceUid/prescriptions/presc-1")
    val values = repository.observePrescription(aliceUid, "presc-1").produceIn(this)
    assertSameContent(prescription(), values.awaitNext())

    db.enableNetwork().await()

    assertNull(values.awaitNext { it == null })
    values.cancel()
  }

  @Test
  fun observePrescriptionEmitsAChangeMadeElsewhereOnceBackOnline(): Unit = runBlocking {
    repository.addPrescription(aliceUid, prescription())
    awaitServerAck()
    db.disableNetwork().await()
    EmulatorTestData.replaceRawDocument(
        "users/$aliceUid/prescriptions",
        "presc-1",
        rawPrescription("changed-elsewhere" to "Zolpidem"),
    )
    val values = repository.observePrescription(aliceUid, "presc-1").produceIn(this)
    assertSameContent(prescription(), values.awaitNext())

    db.enableNetwork().await()

    val changed = values.awaitNext { it?.medications?.size == 1 }
    assertEquals(listOf("changed-elsewhere"), changed!!.medications.map { it.id })
    values.cancel()
  }

  @Test
  fun updateAndDeleteWorkOffline(): Unit = runBlocking {
    repository.addPrescription(aliceUid, prescription())
    awaitServerAck()
    db.disableNetwork().await()

    assertReturnsWithoutServer("updatePrescription") {
      repository.updatePrescription(aliceUid, edited())
    }
    assertSameContent(
        edited(),
        withTimeout(5.seconds) { repository.observePrescription(aliceUid, "presc-1").awaitFirst() },
    )

    assertReturnsWithoutServer("deletePrescription") {
      repository.deletePrescription(aliceUid, "presc-1")
    }
    assertNull(
        withTimeout(5.seconds) { repository.observePrescription(aliceUid, "presc-1").awaitFirst() }
    )
  }

  @Test
  fun deleteOfUnknownPrescriptionDoesNothingOffline(): Unit = runBlocking {
    db.disableNetwork().await()

    assertReturnsWithoutServer("deletePrescription") {
      repository.deletePrescription(aliceUid, "presc-1")
    }

    assertTrue(repository.observePrescriptions(aliceUid).awaitFirst().isEmpty())
  }

  @Test
  fun offlineUpdateOfAPrescriptionThisDeviceNeverLoadedReplacesAllItsMedications(): Unit =
      runBlocking {
        // presc-1 exists on the server with two medications, but this device has never loaded it
        EmulatorTestData.createRawDocument(
            "users/$aliceUid/prescriptions",
            "presc-1",
            rawPrescription(
                "presc-1-dexamethasone" to "Dexamethasone 4 mg",
                "presc-1-never-seen" to "Zolpidem",
            ),
        )
        db.disableNetwork().await()

        assertReturnsWithoutServer("updatePrescription") {
          repository.updatePrescription(aliceUid, edited())
        }
        db.enableNetwork().await()
        awaitServerAck()

        assertSameContent(
            edited(),
            repository.observePrescription(aliceUid, "presc-1").awaitFirst(),
        )
        assertEquals(listOf("presc-1-dexamethasone", "presc-1-new"), serverMedicationIds("presc-1"))
      }

  @Test
  fun offlineDeleteOfAPrescriptionThisDeviceNeverLoadedRemovesAllItsMedications(): Unit =
      runBlocking {
        EmulatorTestData.createRawDocument(
            "users/$aliceUid/prescriptions",
            "presc-1",
            rawPrescription(
                "presc-1-dexamethasone" to "Dexamethasone 4 mg",
                "presc-1-never-seen" to "Zolpidem",
            ),
        )
        db.disableNetwork().await()

        assertReturnsWithoutServer("deletePrescription") {
          repository.deletePrescription(aliceUid, "presc-1")
        }
        db.enableNetwork().await()
        awaitServerAck()

        assertFalse(serverPrescription("presc-1").exists())
        assertTrue(repository.observeMedications(aliceUid).awaitFirst().isEmpty())
      }

  @Test
  fun offlineUpdateFromAnOutdatedCopyLeavesNoMedicationAddedElsewhere(): Unit = runBlocking {
    repository.addPrescription(aliceUid, prescription())
    awaitServerAck()
    db.disableNetwork().await()
    // Another device adds a medication that this one, offline, never sees
    EmulatorTestData.replaceRawDocument(
        "users/$aliceUid/prescriptions",
        "presc-1",
        rawPrescription(
            "presc-1-ondansetron" to "Ondansetron 8 mg",
            "presc-1-dexamethasone" to "Dexamethasone 4 mg",
            "presc-1-added-elsewhere" to "Zolpidem",
        ),
    )

    assertReturnsWithoutServer("updatePrescription") {
      repository.updatePrescription(aliceUid, edited())
    }
    db.enableNetwork().await()
    awaitServerAck()

    assertEquals(listOf("presc-1-dexamethasone", "presc-1-new"), serverMedicationIds("presc-1"))
  }

  @Test
  fun twoDevicesReplacingTheMedicationsEndWithTheLastListOnly(): Unit = runBlocking {
    repository.addPrescription(aliceUid, prescription())
    awaitServerAck()
    db.disableNetwork().await()
    // Both devices replace the medications of presc-1 before seeing each other's change
    assertReturnsWithoutServer("updatePrescription") {
      repository.updatePrescription(aliceUid, edited())
    }
    EmulatorTestData.replaceRawDocument(
        "users/$aliceUid/prescriptions",
        "presc-1",
        rawPrescription("other-device-1" to "Zolpidem", "other-device-2" to "Amoxicillin"),
    )

    // This device's change reaches the server last
    db.enableNetwork().await()
    awaitServerAck()

    assertEquals(listOf("presc-1-dexamethasone", "presc-1-new"), serverMedicationIds("presc-1"))
    assertEquals(
        listOf("presc-1-dexamethasone", "presc-1-new"),
        repository.observeMedications(aliceUid).awaitFirst { it.size == 2 }.map { it.id }.sorted(),
    )
  }

  @Test
  fun offlineUpdateOfAPrescriptionThatNeverExistedIsRejectedByTheServer(): Unit = runBlocking {
    db.disableNetwork().await()

    // The device can't tell whether presc-1 exists: the update is kept for the server to decide
    assertReturnsWithoutServer("updatePrescription") {
      repository.updatePrescription(aliceUid, edited())
    }
    assertTrue(repository.observePrescriptions(aliceUid).awaitFirst().isEmpty())

    db.enableNetwork().await()
    awaitServerAck()
    awaitRejectionReported()
    assertFalse(serverPrescription("presc-1").exists())
    assertTrue(repository.observeMedications(aliceUid).awaitFirst { it.isEmpty() }.isEmpty())
  }

  @Test
  fun offlineUpdateOfAPrescriptionKnownAsDeletedWritesNothing(): Unit = runBlocking {
    repository.addPrescription(aliceUid, prescription())
    awaitServerAck()
    repository.deletePrescription(aliceUid, "presc-1")
    awaitServerAck()
    db.disableNetwork().await()

    assertReturnsWithoutServer("updatePrescription") {
      repository.updatePrescription(aliceUid, edited())
    }

    // Nothing was written, not even on the device while waiting for the server
    assertTrue(repository.observeMedications(aliceUid).awaitFirst().isEmpty())
  }

  @Test
  fun streamsEmitOfflineWrites(): Unit = runBlocking {
    db.disableNetwork().await()

    repository.addPrescription(aliceUid, prescription())

    val prescriptions = repository.observePrescriptions(aliceUid).awaitFirst { it.isNotEmpty() }
    assertSameContent(prescription(), prescriptions.single())
    assertEquals(2, repository.observeMedications(aliceUid).awaitFirst { it.isNotEmpty() }.size)
  }

  // ---------- Reminders ----------

  /** [prescription] with the patient's reminder [times] on its first medication. */
  private fun Prescription.remindedAt(vararg times: LocalTime) =
      copy(
          medications =
              listOf(medications[0].copy(reminderTimes = times.toList())) + medications.drop(1)
      )

  @Test
  fun reminders_roundTripOffline_storedAsHoursAndMinutesByMedication(): Unit = runBlocking {
    val reminded = prescription().remindedAt(LocalTime.of(9, 0), LocalTime.of(18, 30))
    db.disableNetwork().await()
    try {
      assertReturnsWithoutServer("add") { repository.addPrescription(aliceUid, reminded) }
      assertSameContent(
          reminded,
          repository.observePrescription(aliceUid, reminded.id).awaitFirst { it != null },
      )
    } finally {
      db.enableNetwork().await()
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

      val read = repository.observePrescription(aliceUid, id).awaitFirst { it != null }!!
      assertEquals("$stored", emptyList<LocalTime>(), read.medications.single().reminderTimes)
    }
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
    val current =
        repository.observePrescription(aliceUid, saved.id).awaitFirst { it?.isConfirmed == true }!!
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
