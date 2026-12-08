// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.notification

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.domain.medication.ManageMedicationSchedule
import com.github.se.oncompanion.domain.medication.MedicationDraft
import com.github.se.oncompanion.domain.medication.PrescriptionDraft
import com.github.se.oncompanion.domain.notification.NotifyThePatient
import com.github.se.oncompanion.model.appointment.Appointment
import com.github.se.oncompanion.model.appointment.AppointmentRepositoryFirestore
import com.github.se.oncompanion.model.appointment.AppointmentType
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryFirestore
import com.github.se.oncompanion.model.event.EventRegistration
import com.github.se.oncompanion.model.event.EventRegistrationRepositoryFirestore
import com.github.se.oncompanion.model.medication.MedicationRepositoryFirestore
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomRepositoryFirestore
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.assertReturnsWithoutServer
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests [NotificationRepositoryFirestore] on the Firestore emulator. The reading tests create
 * notifications with the security rules bypassed, to control every field; the notify tests write
 * them as a caregiver's phone does.
 */
@RunWith(AndroidJUnit4::class)
class NotificationRepositoryFirestoreTest {

  private lateinit var repository: NotificationRepositoryFirestore
  private lateinit var aliceUid: String

  private val db
    get() = FirebaseEmulator.firestore

  // Firestore keeps microseconds, the phone's clock may give nanoseconds: round so both agree
  private val now = Instant.now().truncatedTo(ChronoUnit.MILLIS)

  @Before
  fun setUp(): Unit = runBlocking {
    EmulatorTestData.signOut()
    db.enableNetwork().await()
    aliceUid = EmulatorTestData.createUser("alice")
    repository = NotificationRepositoryFirestore(db, clock = { now })
  }

  @After
  fun tearDown(): Unit = runBlocking {
    db.enableNetwork().await()
    FirebaseEmulator.auth.signOut()
  }

  /**
   * Bob added prescription [itemId] for alice [age] ago, as the server would write it. [without]
   * leaves one field out, to write a document the app can't read.
   */
  private suspend fun serverWrites(
      itemId: String,
      age: Duration = Duration.ofMinutes(5),
      seen: Boolean = false,
      kind: String = "PRESCRIPTION_ADDED",
      without: String? = null,
  ) {
    val createdAt = now.minus(age)
    val fields =
        mapOf(
                "kind" to """{"stringValue": "$kind"}""",
                "itemId" to """{"stringValue": "$itemId"}""",
                "actorUid" to """{"stringValue": "bob-uid"}""",
                "actorFirstName" to """{"stringValue": "Bob"}""",
                "createdAt" to """{"timestampValue": "$createdAt"}""",
                "expiresAt" to """{"timestampValue": "${createdAt.plus(Duration.ofDays(7))}"}""",
                "seen" to """{"booleanValue": $seen}""",
            )
            .filterKeys { it != without }
    EmulatorTestData.createRawDocument(
        "users/$aliceUid/notifications",
        "${kind}_$itemId",
        fields.entries.joinToString(", ", "{", "}") { (name, value) -> "\"$name\": $value" },
    )
  }

  private fun added(itemId: String, age: Duration = Duration.ofMinutes(5), seen: Boolean = false) =
      CircleNotification(
          kind = NotificationKind.PRESCRIPTION_ADDED,
          itemId = itemId,
          actorUid = "bob-uid",
          actorFirstName = "Bob",
          createdAt = now.minus(age),
          seen = seen,
      )

  private suspend fun <T> Flow<T>.awaitFirst(predicate: (T) -> Boolean = { true }): T =
      withTimeout(10.seconds) { first(predicate) }

  private suspend fun serverSeen(itemId: String): Boolean? =
      db.collection("users")
          .document(aliceUid)
          .collection("notifications")
          .document("PRESCRIPTION_ADDED_$itemId")
          .get(Source.SERVER)
          .await()
          .getBoolean("seen")

  @Test
  fun observeRecent_emitsAnEmptyListWhenThereAreNone(): Unit = runBlocking {
    assertEquals(emptyList<CircleNotification>(), repository.observeRecent(aliceUid).awaitFirst())
  }

  @Test
  fun observeRecent_readsEveryField_newestFirst(): Unit = runBlocking {
    serverWrites("older", age = Duration.ofDays(1), seen = true)
    serverWrites("newer", age = Duration.ofMinutes(5))

    val recent = repository.observeRecent(aliceUid).awaitFirst { it.size == 2 }

    assertEquals(
        listOf(added("newer"), added("older", age = Duration.ofDays(1), seen = true)),
        recent,
    )
    assertEquals("PRESCRIPTION_ADDED_newer", recent.first().id)
  }

  @Test
  fun observeRecent_leavesOutThoseOlderThanSevenDays(): Unit = runBlocking {
    serverWrites("six-days", age = Duration.ofDays(6))
    serverWrites("eight-days", age = Duration.ofDays(8))

    val recent = repository.observeRecent(aliceUid).awaitFirst { it.isNotEmpty() }

    assertEquals(listOf("six-days"), recent.map { it.itemId })
  }

  @Test
  fun observeRecent_emitsAgainWhenOneArrives(): Unit = runBlocking {
    val updates = repository.observeRecent(aliceUid)
    updates.awaitFirst()
    serverWrites("presc-1")
    assertEquals(listOf("presc-1"), updates.awaitFirst { it.isNotEmpty() }.map { it.itemId })
  }

  @Test
  fun observeRecent_skipsWhatItCantRead_andReadsAMissingSeenAsUnseen(): Unit = runBlocking {
    serverWrites("unknown-kind", kind = "SOMETHING_NEW")
    for (field in listOf("kind", "itemId", "actorUid", "actorFirstName")) {
      serverWrites("no-$field", without = field)
    }
    serverWrites("no-seen", without = "seen")

    val recent = repository.observeRecent(aliceUid).awaitFirst { it.isNotEmpty() }

    assertEquals(listOf(added("no-seen")), recent)
  }

  @Test
  fun observeRecent_ofSomeoneElse_failsInsteadOfEmitting(): Unit = runBlocking {
    val bobUid = EmulatorTestData.createUser("bob")
    EmulatorTestData.signIn("alice")

    val error = runCatching { repository.observeRecent(bobUid).awaitFirst() }.exceptionOrNull()

    assertEquals(
        FirebaseFirestoreException.Code.PERMISSION_DENIED,
        (error as FirebaseFirestoreException).code,
    )
  }

  @Test
  fun observeRecent_offline_readsWhatTheDeviceAlreadyHas(): Unit = runBlocking {
    serverWrites("presc-1")
    repository.observeRecent(aliceUid).awaitFirst { it.isNotEmpty() }
    db.disableNetwork().await()

    val offline = repository.observeRecent(aliceUid).awaitFirst { it.isNotEmpty() }

    assertEquals(listOf("presc-1"), offline.map { it.itemId })
  }

  @Test
  fun markSeen_marksOnlyThoseGiven(): Unit = runBlocking {
    serverWrites("presc-1")
    serverWrites("presc-2")
    repository.observeRecent(aliceUid).awaitFirst { it.size == 2 }

    repository.markSeen(aliceUid, listOf("PRESCRIPTION_ADDED_presc-1"))

    val recent = repository.observeRecent(aliceUid).awaitFirst { list -> list.any { it.seen } }
    assertEquals(
        mapOf("presc-1" to true, "presc-2" to false),
        recent.associate { it.itemId to it.seen },
    )
    db.waitForPendingWrites().await()
    assertEquals(true, serverSeen("presc-1"))
    assertEquals(false, serverSeen("presc-2"))
  }

  @Test
  fun markSeen_offline_returnsAtOnce_andSyncsLater(): Unit = runBlocking {
    serverWrites("presc-1")
    repository.observeRecent(aliceUid).awaitFirst { it.isNotEmpty() }
    db.disableNetwork().await()

    withTimeout(2.seconds) { repository.markSeen(aliceUid, listOf("PRESCRIPTION_ADDED_presc-1")) }

    assertTrue(repository.observeRecent(aliceUid).awaitFirst { it.single().seen }.single().seen)
    db.enableNetwork().await()
    db.waitForPendingWrites().await()
    assertEquals(true, serverSeen("presc-1"))
  }

  @Test
  fun markSeen_oneThatNoLongerExists_doesntStopTheOthers(): Unit = runBlocking {
    serverWrites("presc-1")
    repository.observeRecent(aliceUid).awaitFirst { it.isNotEmpty() }

    repository.markSeen(
        aliceUid,
        listOf("PRESCRIPTION_ADDED_deleted", "PRESCRIPTION_ADDED_presc-1"),
    )

    // The server refuses the first update (no such document) and still applies the second
    withTimeout(10.seconds) { db.waitForPendingWrites().await() }
    assertEquals(true, serverSeen("presc-1"))
    assertFalse(
        db.collection("users")
            .document(aliceUid)
            .collection("notifications")
            .document("PRESCRIPTION_ADDED_deleted")
            .get(Source.SERVER)
            .await()
            .exists()
    )
  }

  // ---- notify: the caregiver's phone tells the patient, right after saving the prescription ----

  /** carol joins alice's circle, allowed to add prescriptions, and stays signed in. */
  private suspend fun carolMayAddAlicesPrescriptions(): String = carolMayAddTo("PRESCRIPTIONS")

  /** carol joins alice's circle, allowed to see and add to [section], and stays signed in. */
  private suspend fun carolMayAddTo(section: String): String {
    val carolUid = EmulatorTestData.createUser("carol")
    EmulatorTestData.replaceRawDocument(
        "users/$aliceUid/${CareCircleRepositoryFirestore.COLLECTION}",
        carolUid,
        """{"firstName": {"stringValue": "Carol"},
            "relationship": {"stringValue": "SISTER"},
            "permissions": {"arrayValue": {"values": [{"stringValue": "$section"}]}},
            "canAdd": {"arrayValue": {"values": [{"stringValue": "$section"}]}},
            "inviteCode": {"stringValue": "ABCDEFGHJK"}}""",
    )
    return carolUid
  }

  /** carol saves prescription presc-1 for alice, waiting for her review (queued if offline). */
  private fun carolSavesAPrescription(carolUid: String) {
    db.collection("users")
        .document(aliceUid)
        .collection(MedicationRepositoryFirestore.PRESCRIPTIONS)
        .document("presc-1")
        .set(
            mapOf(
                "prescribedOn" to Timestamp.now(),
                "createdAt" to FieldValue.serverTimestamp(),
                "medications" to listOf(mapOf("id" to "m1", "name" to "Ondansetron 8 mg")),
                "addedBy" to carolUid,
                "addedByName" to "Carol",
                "confirmation" to "PENDING",
            )
        )
  }

  /** What carol's phone sends; its createdAt is ignored, the server sets it. */
  private fun fromCarol(carolUid: String, name: String = "Carol") =
      CircleNotification(
          kind = NotificationKind.PRESCRIPTION_ADDED,
          itemId = "presc-1",
          actorUid = carolUid,
          actorFirstName = name,
          createdAt = Instant.EPOCH,
      )

  private suspend fun awaitServerAck() =
      withTimeout(10.seconds) { db.waitForPendingWrites().await() }

  @Test
  fun notify_reachesThePatient_withTheServersTime_andExpiresSevenDaysLater(): Unit = runBlocking {
    val carolUid = carolMayAddAlicesPrescriptions()
    carolSavesAPrescription(carolUid)
    repository.notify(aliceUid, fromCarol(carolUid))
    awaitServerAck()

    EmulatorTestData.signIn("alice")
    val received = repository.observeRecent(aliceUid).awaitFirst { it.isNotEmpty() }.single()

    assertTrue(received.createdAt > Instant.EPOCH)
    assertEquals(fromCarol(carolUid).copy(createdAt = received.createdAt), received)
    val stored =
        db.collection("users")
            .document(aliceUid)
            .collection("notifications")
            .document(received.id)
            .get(Source.SERVER)
            .await()
    assertEquals(Timestamp(now.plus(Duration.ofDays(7))), stored.getTimestamp("expiresAt"))
  }

  @Test
  fun notify_offline_returnsAtOnce_andArrivesAfterThePrescription(): Unit = runBlocking {
    val carolUid = carolMayAddAlicesPrescriptions()
    db.disableNetwork().await()
    carolSavesAPrescription(carolUid)

    withTimeout(2.seconds) { repository.notify(aliceUid, fromCarol(carolUid)) }

    db.enableNetwork().await()
    awaitServerAck()
    EmulatorTestData.signIn("alice")
    assertEquals(false, serverSeen("presc-1"))
  }

  @Test
  fun caregiversPrescriptionSavedOffline_reachesThePatient_withItsNotification(): Unit =
      runBlocking {
        val carolUid = carolMayAddAlicesPrescriptions()
        val medications = MedicationRepositoryFirestore(db)
        // What carol's form does when she saves
        val schedule = ManageMedicationSchedule(medications, repository)
        val today = LocalDate.now()
        val draft =
            PrescriptionDraft(
                prescribedOn = today,
                medications = listOf(MedicationDraft(name = "Ondansetron 8 mg", startDate = today)),
            )
        db.disableNetwork().await()

        withTimeout(2.seconds) {
          schedule.add(aliceUid, draft, addedBy = carolUid, addedByName = "Carol")
        }

        // Back online, the server applies the prescription, then accepts its notification
        db.enableNetwork().await()
        awaitServerAck()
        EmulatorTestData.signIn("alice")
        val received = repository.observeRecent(aliceUid).awaitFirst { it.isNotEmpty() }.single()
        val prescription = medications.observePrescriptions(aliceUid).first().single()
        assertEquals(prescription.id, received.itemId)
        assertEquals(carolUid to "Carol", received.actorUid to received.actorFirstName)
        assertFalse(received.seen)
      }

  @Test
  fun caregiversSymptomSavedOffline_reachesThePatient_withItsNotification(): Unit = runBlocking {
    val carolUid = carolMayAddTo("SYMPTOMS")
    val symptoms = SymptomRepositoryFirestore(dbProvider = { db })
    val entry =
        SymptomEntry(
            types = listOf(SymptomType.NAUSEA),
            strengths = mapOf(SymptomType.NAUSEA to 3),
            occurredAt = Instant.now().minusSeconds(60),
            addedBy = carolUid,
            addedByName = "Carol",
        )
    db.disableNetwork().await()

    // What carol's symptom form does when she saves
    var entryId = ""
    assertReturnsWithoutServer("Saving the symptom and its notification") {
      entryId =
          NotifyThePatient(repository).saveThenNotify(
              aliceUid,
              NotificationKind.SYMPTOM_LOGGED,
              carolUid,
              "Carol",
          ) {
            symptoms.addSymptom(aliceUid, entry)
          }
    }

    // Back online, the server applies the entry, then accepts its notification
    db.enableNetwork().await()
    awaitServerAck()
    EmulatorTestData.signIn("alice")
    val received = repository.observeRecent(aliceUid).awaitFirst { it.isNotEmpty() }.single()
    assertEquals(NotificationKind.SYMPTOM_LOGGED, received.kind)
    assertEquals(entryId, received.itemId)
    assertEquals(carolUid to "Carol", received.actorUid to received.actorFirstName)
    assertFalse(received.seen)
  }

  @Test
  fun caregiversAppointmentSavedOffline_reachesThePatient_withItsNotification(): Unit =
      runBlocking {
        val carolUid = carolMayAddTo("PLANNING")
        val appointments = AppointmentRepositoryFirestore(dbProvider = { db })
        val appointment =
            Appointment(
                title = "Blood test",
                scheduledAt = Instant.now().plusSeconds(86_400),
                type = AppointmentType.CONSULTATION,
                addedBy = carolUid,
                addedByName = "Carol",
            )
        db.disableNetwork().await()

        // What carol's appointment form does when she saves
        var appointmentId = ""
        assertReturnsWithoutServer("Saving the appointment and its notification") {
          appointmentId =
              NotifyThePatient(repository).saveThenNotify(
                  aliceUid,
                  NotificationKind.APPOINTMENT_ADDED,
                  carolUid,
                  "Carol",
              ) {
                appointments.addAppointment(aliceUid, appointment)
              }
        }

        // Back online, the server applies the appointment, then accepts its notification
        db.enableNetwork().await()
        awaitServerAck()
        EmulatorTestData.signIn("alice")
        val received = repository.observeRecent(aliceUid).awaitFirst { it.isNotEmpty() }.single()
        assertEquals(NotificationKind.APPOINTMENT_ADDED, received.kind)
        assertEquals(appointmentId, received.itemId)
        assertEquals(carolUid to "Carol", received.actorUid to received.actorFirstName)
      }

  @Test
  fun aRegistrationConfirmedAgain_isNotifiedAgain_unseen_butARetryIsnt(): Unit = runBlocking {
    val carolUid = carolMayAddTo("EVENTS")
    val registrations = EventRegistrationRepositoryFirestore(dbProvider = { db })
    val yoga = "yoga-$aliceUid"
    // The rules accept a confirmation only for an event that hasn't started
    EmulatorTestData.replaceRawDocument(
        "events",
        yoga,
        """{"startAt": {"timestampValue": "${Instant.now().plus(Duration.ofDays(7))}"}}""",
    )
    val notifyThePatient = NotifyThePatient(repository)
    // What carol's event page does when she confirms for alice
    suspend fun carolConfirms() {
      registrations.confirm(aliceUid, yoga, EventRegistration(carolUid, "Carol"))
      notifyThePatient(aliceUid, NotificationKind.EVENT_CONFIRMED, yoga, carolUid, "Carol")
      awaitServerAck()
    }
    try {
      carolConfirms()
      EmulatorTestData.signIn("alice")
      val first = repository.observeRecent(aliceUid).awaitFirst { it.isNotEmpty() }.single()
      repository.markSeen(aliceUid, listOf(first.id))
      awaitServerAck()

      // The registration is removed, then confirmed again: the card is new news
      EmulatorTestData.deleteRawDocument(
          "users/$aliceUid/${EventRegistrationRepositoryFirestore.COLLECTION}/$yoga"
      )
      EmulatorTestData.signIn("carol")
      carolConfirms()
      EmulatorTestData.signIn("alice")
      val again =
          repository.observeRecent(aliceUid).awaitFirst { list -> list.any { !it.seen } }.single()
      assertFalse(again.seen)
      assertTrue(again.createdAt > first.createdAt)

      // The same confirmation, sent again: nothing changes
      repository.markSeen(aliceUid, listOf(again.id))
      awaitServerAck()
      EmulatorTestData.signIn("carol")
      notifyThePatient(aliceUid, NotificationKind.EVENT_CONFIRMED, yoga, carolUid, "Carol")
      awaitServerAck()
      EmulatorTestData.signIn("alice")
      assertTrue(repository.observeRecent(aliceUid).awaitFirst().single().seen)
    } finally {
      EmulatorTestData.deleteRawDocument("events/$yoga")
    }
  }

  @Test
  fun notify_again_isRefusedQuietly_andCantMakeItUnseen(): Unit = runBlocking {
    val carolUid = carolMayAddAlicesPrescriptions()
    carolSavesAPrescription(carolUid)
    repository.notify(aliceUid, fromCarol(carolUid))
    awaitServerAck()
    EmulatorTestData.signIn("alice")
    repository.markSeen(aliceUid, listOf("PRESCRIPTION_ADDED_presc-1"))
    awaitServerAck()

    // carol's phone sends it again, e.g. after a retry: only alice may change it
    EmulatorTestData.signIn("carol")
    repository.notify(aliceUid, fromCarol(carolUid))
    awaitServerAck()

    EmulatorTestData.signIn("alice")
    assertEquals(true, serverSeen("presc-1"))
  }

  /**
   * carol joins alice's circle, allowed to see, add to, edit and delete in [section], and stays
   * signed in.
   */
  private suspend fun carolMayEditIn(section: String): String {
    val carolUid = EmulatorTestData.createUser("carol")
    val sections = """{"arrayValue": {"values": [{"stringValue": "$section"}]}}"""
    EmulatorTestData.replaceRawDocument(
        "users/$aliceUid/${CareCircleRepositoryFirestore.COLLECTION}",
        carolUid,
        """{"firstName": {"stringValue": "Carol"},
            "relationship": {"stringValue": "SISTER"},
            "permissions": $sections,
            "canAdd": $sections,
            "canEditAndDelete": $sections,
            "inviteCode": {"stringValue": "ABCDEFGHJK"}}""",
    )
    return carolUid
  }

  /** Alice's own appointment "Blood test" at [scheduledAt], which carol may delete. */
  private suspend fun alicesAppointment(scheduledAt: Instant) =
      db.collection("users")
          .document(aliceUid)
          .collection(AppointmentRepositoryFirestore.COLLECTION)
          .document("appt-1")
          .also {
            EmulatorTestData.createRawDocument(
                "users/$aliceUid/${AppointmentRepositoryFirestore.COLLECTION}",
                "appt-1",
                """{"title": {"stringValue": "Blood test"},
                    "scheduledAt": {"timestampValue": "$scheduledAt"},
                    "type": {"stringValue": "CONSULTATION"},
                    "createdAt": {"timestampValue": "$now"}}""",
            )
          }

  @Test
  fun aDeletion_inTheSameWriteAsTheDeletion_reachesThePatient_withTheItemsTitleAndDate(): Unit =
      runBlocking {
        val scheduledAt = Instant.parse("2026-10-08T08:00:00Z")
        val appointment = alicesAppointment(scheduledAt)
        val carolUid = carolMayEditIn("PLANNING")
        val id = CircleNotification.idOf(NotificationKind.APPOINTMENT_DELETED, "appt-1")
        val alice = db.collection("users").document(aliceUid)
        // What carol's phone writes when she deletes it: the deletion, its notification and its
        // marker, in one write
        db.batch()
            .delete(appointment)
            .set(
                alice.collection("notifications").document(id),
                mapOf(
                    "kind" to NotificationKind.APPOINTMENT_DELETED.name,
                    "itemId" to "appt-1",
                    "actorUid" to carolUid,
                    "actorFirstName" to "Carol",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "expiresAt" to Timestamp(Instant.now().plus(CircleNotification.KEPT_FOR)),
                    "seen" to false,
                    "title" to listOf("Blood test"),
                    "date" to Timestamp(scheduledAt),
                ),
            )
            .set(alice.collection("notificationsSent").document(id), emptyMap<String, Any>())
            .commit()
            .await()

        EmulatorTestData.signIn("alice")
        val received = repository.observeRecent(aliceUid).awaitFirst { it.isNotEmpty() }.single()
        assertEquals(
            fromCarol(carolUid)
                .copy(
                    kind = NotificationKind.APPOINTMENT_DELETED,
                    itemId = "appt-1",
                    title = listOf("Blood test"),
                    date = scheduledAt,
                    createdAt = received.createdAt,
                ),
            received,
        )
        assertFalse(appointment.get(Source.SERVER).await().exists())
      }

  @Test
  fun aDeletionSentAlone_whileItsItemIsStillThere_neverReachesThePatient(): Unit = runBlocking {
    val scheduledAt = Instant.parse("2026-10-08T08:00:00Z")
    val appointment = alicesAppointment(scheduledAt)
    val carolUid = carolMayEditIn("PLANNING")
    repository.notify(
        aliceUid,
        fromCarol(carolUid)
            .copy(
                kind = NotificationKind.APPOINTMENT_DELETED,
                itemId = "appt-1",
                title = listOf("Blood test"),
                date = scheduledAt,
            ),
    )
    awaitServerAck()

    EmulatorTestData.signIn("alice")
    assertTrue(repository.observeRecent(aliceUid).awaitFirst().isEmpty())
    assertTrue(appointment.get(Source.SERVER).await().exists())
  }

  @Test
  fun aNewerEdit_isNotifiedAgain_unseen_butARetryIsnt(): Unit = runBlocking {
    EmulatorTestData.createRawDocument(
        "users/$aliceUid/${SymptomRepositoryFirestore.COLLECTION}",
        "sym-1",
        """{"types": {"arrayValue": {"values": [{"stringValue": "NAUSEA"}]}},
            "occurredAt": {"timestampValue": "$now"},
            "createdAt": {"timestampValue": "$now"}}""",
    )
    val carolUid = carolMayEditIn("SYMPTOMS")
    val edited = fromCarol(carolUid).copy(kind = NotificationKind.SYMPTOM_EDITED, itemId = "sym-1")
    // What carol's phone does when she edits the symptom: the edit, then its notification
    suspend fun carolEdits(notes: String) {
      db.collection("users")
          .document(aliceUid)
          .collection(SymptomRepositoryFirestore.COLLECTION)
          .document("sym-1")
          .update(
              mapOf(
                  "notes" to notes,
                  "editedBy" to carolUid,
                  "editedByName" to "Carol",
                  "editedAt" to FieldValue.serverTimestamp(),
              )
          )
      repository.notify(aliceUid, edited)
      awaitServerAck()
    }
    carolEdits("Worse after lunch")
    EmulatorTestData.signIn("alice")
    val first = repository.observeRecent(aliceUid).awaitFirst { it.isNotEmpty() }.single()
    repository.markSeen(aliceUid, listOf(first.id))
    awaitServerAck()

    // The same edit, sent again: nothing changes
    EmulatorTestData.signIn("carol")
    repository.notify(aliceUid, edited)
    awaitServerAck()
    EmulatorTestData.signIn("alice")
    assertTrue(repository.observeRecent(aliceUid).awaitFirst().single().seen)

    // A newer edit: the card is new news
    EmulatorTestData.signIn("carol")
    carolEdits("Better in the evening")
    EmulatorTestData.signIn("alice")
    val again =
        repository.observeRecent(aliceUid).awaitFirst { list -> list.any { !it.seen } }.single()
    assertTrue(again.createdAt > first.createdAt)
  }

  @Test
  fun notify_withANameTheRulesWouldRefuse_throws(): Unit = runBlocking {
    val carolUid = carolMayAddAlicesPrescriptions()
    for (name in listOf(" ", "a".repeat(CircleNotification.MAX_ACTOR_NAME_LENGTH + 1))) {
      val error = runCatching { repository.notify(aliceUid, fromCarol(carolUid, name)) }
      assertTrue(error.exceptionOrNull() is IllegalArgumentException)
    }
  }
}
