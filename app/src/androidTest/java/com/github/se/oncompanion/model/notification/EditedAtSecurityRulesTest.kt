// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.notification

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.domain.medication.ManageMedicationSchedule
import com.github.se.oncompanion.model.appointment.AppointmentRepositoryFirestore
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryFirestore
import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.MedicationRepositoryFirestore
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.medication.PrescriptionConfirmation
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.model.symptom.SymptomRepositoryFirestore
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.allowed
import com.github.se.oncompanion.utils.denied
import com.github.se.oncompanion.utils.forgedTime
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Source
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests that firestore.rules let a caregiver's edit of a symptom, an appointment or a prescription
 * say when it was made, by the server's clock (`editedAt`), so a newer edit can notify the patient
 * again; and that nobody else can set it. alice is the patient, carol her caregiver, allowed to
 * add, edit and delete in every section.
 */
@RunWith(AndroidJUnit4::class)
class EditedAtSecurityRulesTest {

  private val db
    get() = FirebaseEmulator.firestore

  private lateinit var aliceUid: String
  private lateinit var carolUid: String

  /**
   * A collection of alice's items: its section, a valid item in the REST format, the fields of a
   * new item carol may add, and a change an edit makes.
   */
  private class Items(
      val collection: String,
      val section: String,
      val rawItem: String,
      val newItem: () -> Map<String, Any>,
      val change: Pair<String, Any>,
  )

  private val now = Instant.now()

  private val symptoms =
      Items(
          SymptomRepositoryFirestore.COLLECTION,
          "SYMPTOMS",
          """{"types": {"arrayValue": {"values": [{"stringValue": "NAUSEA"}]}},
              "occurredAt": {"timestampValue": "$now"},
              "createdAt": {"timestampValue": "$now"}}""",
          {
            mapOf(
                "types" to listOf("NAUSEA"),
                "occurredAt" to Timestamp.now(),
                "createdAt" to FieldValue.serverTimestamp(),
            )
          },
          "notes" to "Worse after lunch",
      )
  private val appointments =
      Items(
          AppointmentRepositoryFirestore.COLLECTION,
          "PLANNING",
          """{"title": {"stringValue": "Blood test"},
              "scheduledAt": {"timestampValue": "$now"},
              "type": {"stringValue": "CONSULTATION"},
              "createdAt": {"timestampValue": "$now"}}""",
          {
            mapOf(
                "title" to "Blood test",
                "scheduledAt" to Timestamp.now(),
                "type" to "CONSULTATION",
                "createdAt" to FieldValue.serverTimestamp(),
            )
          },
          "notes" to "Bring the results",
      )
  private val prescriptions =
      Items(
          MedicationRepositoryFirestore.PRESCRIPTIONS,
          "PRESCRIPTIONS",
          """{"prescribedOn": {"timestampValue": "$now"},
              "createdAt": {"timestampValue": "$now"},
              "medications": {"arrayValue": {"values": [
                  {"mapValue": {"fields": {"name": {"stringValue": "Ondansetron"}}}}]}}}""",
          {
            mapOf(
                "prescribedOn" to Timestamp.now(),
                "createdAt" to FieldValue.serverTimestamp(),
                "medications" to listOf(mapOf("name" to "Ondansetron")),
                "confirmation" to "PENDING",
            )
          },
          "prescribedBy" to "Dr. Martin",
      )
  private val all = listOf(symptoms, appointments, prescriptions)

  @Before
  fun setUp(): Unit = runBlocking {
    EmulatorTestData.signOut()
    db.enableNetwork().await()
    aliceUid = EmulatorTestData.createUser("edited-alice")
    carolUid = EmulatorTestData.createUser("edited-carol") // carol stays signed in
    val sections = all.joinToString(", ") { """{"stringValue": "${it.section}"}""" }
    EmulatorTestData.replaceRawDocument(
        "users/$aliceUid/${CareCircleRepositoryFirestore.COLLECTION}",
        carolUid,
        """{"firstName": {"stringValue": "Carol"},
            "relationship": {"stringValue": "SISTER"},
            "permissions": {"arrayValue": {"values": [$sections]}},
            "canAdd": {"arrayValue": {"values": [$sections]}},
            "canEditAndDelete": {"arrayValue": {"values": [$sections]}},
            "inviteCode": {"stringValue": "ABCDEFGHJK"}}""",
    )
    // One item alice logged herself in each collection (bypassing the rules)
    for (items in all) {
      EmulatorTestData.createRawDocument(
          "users/$aliceUid/${items.collection}",
          "item",
          items.rawItem,
      )
    }
  }

  @After fun tearDown(): Unit = runBlocking { EmulatorTestData.signOut() }

  private fun item(items: Items, id: String = "item"): DocumentReference =
      db.collection("users").document(aliceUid).collection(items.collection).document(id)

  /** Carol's edit of [items]' item, signed with her name, and [editedAt] when given. */
  private fun carolsEdit(items: Items, editedAt: Any? = FieldValue.serverTimestamp()) =
      item(items)
          .update(
              mapOf(items.change, "editedBy" to carolUid, "editedByName" to "Carol") +
                  if (editedAt != null) mapOf("editedAt" to editedAt) else emptyMap()
          )

  @Test
  fun caregiversEdit_saysWhenItWasMade_byTheServersClock(): Unit = runBlocking {
    for (items in all) {
      allowed(carolsEdit(items))
      // A newer edit moves it forward
      allowed(carolsEdit(items))
    }
  }

  @Test
  fun caregiversEdit_withoutIt_isStillAccepted_asFromAnOlderApp(): Unit = runBlocking {
    for (items in all) {
      allowed(carolsEdit(items, editedAt = null))
      // An edit merges its fields: an older app keeps the time of the previous edit
      allowed(carolsEdit(items))
      allowed(carolsEdit(items, editedAt = null))
    }
  }

  @Test
  fun caregiversEdit_cantChooseItsTime(): Unit = runBlocking {
    val later = Timestamp(Instant.now().plus(Duration.ofDays(1)))
    for (items in all) {
      denied(carolsEdit(items, editedAt = forgedTime), "${items.collection} edited in the past")
      denied(carolsEdit(items, editedAt = later), "${items.collection} edited in the future")
      denied(carolsEdit(items, editedAt = "now"), "${items.collection} edited at a text")
    }
  }

  @Test
  fun newItem_cantSayItWasEdited(): Unit = runBlocking {
    for (items in all) {
      val signed = items.newItem() + mapOf("addedBy" to carolUid, "addedByName" to "Carol")
      allowed(item(items, "new").set(signed))
      denied(
          item(items, "edited").set(signed + ("editedAt" to FieldValue.serverTimestamp())),
          "a new ${items.collection} with editedAt",
      )
    }
  }

  @Test
  fun patientsEdit_keepsOrRemovesIt_butCantSetIt(): Unit = runBlocking {
    for (items in all) allowed(carolsEdit(items))
    EmulatorTestData.signIn("edited-alice")
    for (items in all) {
      // Correcting the entry keeps carol's edit time, or removes it with her name
      allowed(item(items).update(mapOf(items.change)))
      denied(
          item(items).update("editedAt", FieldValue.serverTimestamp()),
          "alice setting a new edit time on ${items.collection}",
      )
      denied(
          item(items).update("editedAt", forgedTime),
          "alice forging the edit time of ${items.collection}",
      )
      allowed(
          item(items)
              .update(
                  mapOf(
                      "editedBy" to FieldValue.delete(),
                      "editedByName" to FieldValue.delete(),
                      "editedAt" to FieldValue.delete(),
                  )
              )
      )
    }
  }

  @Test
  fun rejectingAPrescription_movesItsEditTime_unchanged(): Unit = runBlocking {
    // Carol added a prescription for alice and edited it; alice rejects it
    allowed(
        item(prescriptions, "pending")
            .set(prescriptions.newItem() + mapOf("addedBy" to carolUid, "addedByName" to "Carol"))
    )
    allowed(
        item(prescriptions, "pending")
            .update(
                mapOf(
                    "prescribedBy" to "Dr. Martin",
                    "editedBy" to carolUid,
                    "editedByName" to "Carol",
                    "editedAt" to FieldValue.serverTimestamp(),
                )
            )
    )
    EmulatorTestData.signIn("edited-alice")
    val pending = allowed(item(prescriptions, "pending").get()).data!!
    fun reject(editedAt: Any?) =
        db.batch()
            .set(
                db.collection("users")
                    .document(aliceUid)
                    .collection("rejectedPrescriptions")
                    .document("pending"),
                pending +
                    mapOf(
                        "confirmation" to "REJECTED",
                        "createdAt" to FieldValue.serverTimestamp(),
                        "answeredAt" to FieldValue.serverTimestamp(),
                        "editedAt" to editedAt,
                    ),
            )
            .delete(item(prescriptions, "pending"))
            .commit()

    denied(reject(forgedTime), "a rejection that changes the edit time")
    allowed(reject(pending["editedAt"]))
  }

  @Test
  fun patientsApp_confirmsOrRejects_aPrescriptionACaregiverEdited(): Unit = runBlocking {
    val rejectedWrites = RejectedWrites()
    val repository = MedicationRepositoryFirestore(db, rejectedWrites)
    val september29 = LocalDate.of(2026, 9, 29)
    // Carol adds two prescriptions for alice with the app, then edits each with its time
    for (id in listOf("to-confirm", "to-reject")) {
      val medication =
          Medication(
              id = "$id-med",
              prescriptionId = id,
              name = "Ondansetron",
              startDate = september29,
          )
      repository.addPrescription(
          aliceUid,
          Prescription(
              id = id,
              prescribedOn = september29,
              medications = listOf(medication),
              addedBy = carolUid,
              addedByName = "Carol",
              confirmation = PrescriptionConfirmation.PENDING,
          ),
      )
      allowed(
          item(prescriptions, id)
              .update(
                  mapOf(
                      "prescribedBy" to "Dr. Martin",
                      "editedBy" to carolUid,
                      "editedByName" to "Carol",
                      "editedAt" to FieldValue.serverTimestamp(),
                  )
              )
      )
    }
    EmulatorTestData.signIn("edited-alice")
    val pending =
        withTimeout(10.seconds) {
          repository.observePrescription(aliceUid, "to-confirm").first { it?.editedBy != null }!!
        }

    // The app's own writes: a confirmation removes carol's name and leaves her edit time
    repository.confirmPrescription(
        aliceUid,
        pending.copy(
            confirmation = PrescriptionConfirmation.CONFIRMED,
            editedBy = null,
            editedByName = null,
        ),
    )
    assertTrue(ManageMedicationSchedule(repository).reject(aliceUid, "to-reject"))
    withTimeout(10.seconds) { db.waitForPendingWrites().await() }

    assertEquals("the server accepted both", 0, rejectedWrites.unseen.value)
    val confirmed = item(prescriptions, "to-confirm").get(Source.SERVER).await()
    assertEquals("CONFIRMED", confirmed.getString("confirmation"))
    assertTrue("carol's edit time stays", confirmed.contains("editedAt"))
    val rejected =
        db.collection("users")
            .document(aliceUid)
            .collection("rejectedPrescriptions")
            .document("to-reject")
            .get(Source.SERVER)
            .await()
    assertEquals("REJECTED", rejected.getString("confirmation"))
  }
}
