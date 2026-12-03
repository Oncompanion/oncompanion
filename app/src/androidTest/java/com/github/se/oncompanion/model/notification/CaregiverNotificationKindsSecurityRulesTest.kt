// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.notification

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.appointment.AppointmentRepositoryFirestore
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryFirestore
import com.github.se.oncompanion.model.event.EventRegistrationRepositoryFirestore
import com.github.se.oncompanion.model.symptom.SymptomRepositoryFirestore
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.allowed
import com.github.se.oncompanion.utils.denied
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests that firestore.rules let a caregiver notify the patient of a symptom they logged, an
 * appointment they added or an event registration they confirmed for them, as for a prescription:
 * about their own item, in the collection of the notification's kind, while they may add to its
 * section, once; a registration again when it is confirmed again. alice is the patient, carol her
 * caregiver, dave another member.
 */
@RunWith(AndroidJUnit4::class)
class CaregiverNotificationKindsSecurityRulesTest {

  private val db
    get() = FirebaseEmulator.firestore

  private lateinit var aliceUid: String
  private lateinit var carolUid: String
  private lateinit var daveUid: String

  /** A kind of notification, the collection of its item and the section it belongs to. */
  private data class Kind(val name: String, val collection: String, val section: String)

  private val symptom = Kind("SYMPTOM_LOGGED", SymptomRepositoryFirestore.COLLECTION, "SYMPTOMS")
  private val appointment =
      Kind("APPOINTMENT_ADDED", AppointmentRepositoryFirestore.COLLECTION, "PLANNING")
  private val registration =
      Kind("EVENT_CONFIRMED", EventRegistrationRepositoryFirestore.COLLECTION, "EVENTS")
  private val kinds = listOf(symptom, appointment, registration)

  @Before
  fun setUp(): Unit = runBlocking {
    EmulatorTestData.signOut()
    db.enableNetwork().await()
    daveUid = EmulatorTestData.createUser("kinds-dave")
    aliceUid = EmulatorTestData.createUser("kinds-alice")
    carolUid = EmulatorTestData.createUser("kinds-carol") // carol stays signed in
    letCarolAdd(kinds.map { it.section })
    // One item of each kind that carol added for alice, and one that dave added (bypassing rules)
    for (kind in kinds) {
      item(kind, "carols", addedBy = carolUid)
      item(kind, "daves", addedBy = daveUid)
    }
  }

  @After fun tearDown(): Unit = runBlocking { EmulatorTestData.signOut() }

  /** Alice lets carol see and add to every section of [add] (bypassing the rules). */
  private suspend fun letCarolAdd(add: List<String>) {
    val sections = kinds.map { it.section }.joinToString(", ") { """{"stringValue": "$it"}""" }
    val canAdd = add.joinToString(", ", "[", "]") { """{"stringValue": "$it"}""" }
    EmulatorTestData.replaceRawDocument(
        "users/$aliceUid/${CareCircleRepositoryFirestore.COLLECTION}",
        carolUid,
        """{"firstName": {"stringValue": "Carol"},
            "relationship": {"stringValue": "SISTER"},
            "permissions": {"arrayValue": {"values": [$sections]}},
            "canAdd": {"arrayValue": {"values": $canAdd}},
            "inviteCode": {"stringValue": "ABCDEFGHJK"}}""",
    )
  }

  /**
   * Item [id] of [kind] in alice's data, added by [addedBy] (null: by alice herself). Only who
   * added it matters to the notification rules.
   */
  private suspend fun item(kind: Kind, id: String, addedBy: String?) {
    val by =
        if (addedBy == null) ""
        else
            """, "addedBy": {"stringValue": "$addedBy"},
                "addedByName": {"stringValue": "Someone"}"""
    EmulatorTestData.createRawDocument(
        "users/$aliceUid/${kind.collection}",
        id,
        """{"createdAt": {"timestampValue": "${Instant.now()}"}$by}""",
    )
  }

  private fun idOf(kind: Kind, itemId: String) = "${kind.name}_$itemId"

  private fun notification(id: String): DocumentReference =
      db.collection("users").document(aliceUid).collection("notifications").document(id)

  private fun marker(id: String): DocumentReference =
      db.collection("users").document(aliceUid).collection("notificationsSent").document(id)

  /**
   * Carol's notification of [kind] about item [itemId], with its marker, as the app sends it: a
   * registration's marker keeps when it was sent ([sentAt], the server's time unless given), the
   * others are empty.
   */
  private fun send(
      kind: Kind,
      itemId: String = "carols",
      id: String = idOf(kind, itemId),
      sentAt: Any = FieldValue.serverTimestamp(),
      emptyMarker: Boolean = kind != registration,
  ) =
      db.batch()
          .set(
              notification(id),
              mapOf(
                  "kind" to kind.name,
                  "itemId" to itemId,
                  "actorUid" to carolUid,
                  "actorFirstName" to "Carol",
                  "createdAt" to FieldValue.serverTimestamp(),
                  "expiresAt" to Timestamp(Instant.now().plus(Duration.ofDays(7))),
                  "seen" to false,
              ),
          )
          .set(marker(id), if (emptyMarker) emptyMap() else mapOf("sentAt" to sentAt))
          .commit()

  /**
   * Carol confirms alice's registration [id] again, as the app does: removed, then confirmed with
   * the server's time, which the rules compare with the marker's.
   */
  private suspend fun confirmAgain(id: String = "carols") {
    // The rules only accept a confirmation for an event that hasn't started
    EmulatorTestData.replaceRawDocument(
        "events",
        id,
        """{"startAt": {"timestampValue": "${Instant.now().plus(Duration.ofDays(7))}"}}""",
    )
    EmulatorTestData.deleteRawDocument("users/$aliceUid/${registration.collection}/$id")
    allowed(
        db.collection("users")
            .document(aliceUid)
            .collection(registration.collection)
            .document(id)
            .set(
                mapOf(
                    "confirmedAt" to FieldValue.serverTimestamp(),
                    "addedBy" to carolUid,
                    "addedByName" to "Carol",
                )
            )
    )
    EmulatorTestData.deleteRawDocument("events/$id")
  }

  @Test
  fun caregiverNotifiesThePatient_ofEachKindOfTheirOwnItem(): Unit = runBlocking {
    for (kind in kinds) allowed(send(kind))
  }

  @Test
  fun anotherMembersItem_orNoItem_isRefused(): Unit = runBlocking {
    for (kind in kinds) {
      denied(send(kind, itemId = "daves"))
      denied(send(kind, itemId = "none"))
    }
  }

  @Test
  fun anItemThePatientAddedHerself_isRefused(): Unit = runBlocking {
    for (kind in kinds) {
      item(kind, "alices", addedBy = null)
      denied(send(kind, itemId = "alices"))
    }
  }

  @Test
  fun theItemMustBeInTheCollectionOfItsKind(): Unit = runBlocking {
    // Carol's symptom exists, but not as an appointment or a registration, and the reverse
    item(symptom, "only-a-symptom", addedBy = carolUid)
    denied(send(appointment, itemId = "only-a-symptom"))
    denied(send(registration, itemId = "only-a-symptom"))
    item(appointment, "only-an-appointment", addedBy = carolUid)
    denied(send(symptom, itemId = "only-an-appointment"))
  }

  @Test
  fun onlyWhileTheCaregiverMayAddToThatSection(): Unit = runBlocking {
    // Alice lets carol add appointments only
    letCarolAdd(listOf(appointment.section))
    allowed(send(appointment))
    denied(send(symptom))
    denied(send(registration))
  }

  @Test
  fun eachKindIsSentOnce(): Unit = runBlocking {
    for (kind in kinds) {
      allowed(send(kind))
      denied(send(kind))
    }
  }

  @Test
  fun theIdMustBeTheKindAndTheItem(): Unit = runBlocking {
    denied(send(symptom, id = "carols"))
    denied(send(symptom, id = idOf(appointment, "carols")))
  }

  @Test
  fun aNewerConfirmation_notifiesAgain_butARetryDoesnt(): Unit = runBlocking {
    allowed(send(registration))

    // The registration is confirmed again: its card is replaced, unseen again
    confirmAgain()
    allowed(send(registration))
    // The same confirmation, retried
    denied(send(registration))
  }

  @Test
  fun aNewerConfirmation_notifiesAgain_afterTheFirstCardExpired(): Unit = runBlocking {
    allowed(send(registration))
    // Firestore's TTL deleted the first notification; its marker stays
    EmulatorTestData.deleteRawDocument(
        "users/$aliceUid/notifications/${idOf(registration, "carols")}"
    )
    denied(send(registration))

    confirmAgain()
    allowed(send(registration))
  }

  @Test
  fun aRegistrationsMarker_keepsTheServersTimeOfSending(): Unit = runBlocking {
    // A later time would let a retry pass for a newer confirmation
    denied(send(registration, sentAt = Timestamp(Instant.now().plus(Duration.ofDays(1)))))
    denied(send(registration, emptyMarker = true))
    allowed(send(registration))
  }

  @Test
  fun theOtherKinds_staySentOnce_withAnEmptyMarker(): Unit = runBlocking {
    for (kind in listOf(symptom, appointment)) {
      denied(send(kind, emptyMarker = false))
      allowed(send(kind))
      // Sent again with a time of sending, as a registration is
      denied(send(kind, emptyMarker = false))
    }
  }

  @Test
  fun anEmptyMarkerFromBefore_letsANewerConfirmationThrough(): Unit = runBlocking {
    // A registration's marker written before markers kept their time of sending
    EmulatorTestData.createRawDocument(
        "users/$aliceUid/notificationsSent",
        idOf(registration, "carols"),
        "{}",
    )
    denied(send(registration))

    confirmAgain()
    allowed(send(registration))
  }
}
