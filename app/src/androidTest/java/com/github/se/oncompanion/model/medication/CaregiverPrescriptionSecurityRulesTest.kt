// Co-authored-by: Claude Code <noreply@anthropic.com>
// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.model.medication

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryFirestore
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.allowed
import com.github.se.oncompanion.utils.denied
import com.github.se.oncompanion.utils.forgedTime
import com.google.firebase.Timestamp
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests that firestore.rules let a caregiver add a prescription for a patient only when the patient
 * shares their prescriptions and lets them add: waiting for the patient, signed with their own uid.
 * Editing and deleting also require the patient's switch; a caregiver never confirms or rejects it.
 * Only the patient decides its confirmation state. alice is the patient, carol her caregiver, dave
 * a stranger.
 */
@RunWith(AndroidJUnit4::class)
class CaregiverPrescriptionSecurityRulesTest {

  private val db
    get() = FirebaseEmulator.firestore

  private lateinit var aliceUid: String
  private lateinit var carolUid: String
  private lateinit var daveUid: String

  @Before
  fun setUp(): Unit = runBlocking {
    EmulatorTestData.signOut()
    db.enableNetwork().await()
    daveUid = EmulatorTestData.createUser("presc-dave")
    aliceUid = EmulatorTestData.createUser("presc-alice")
    carolUid = EmulatorTestData.createUser("presc-carol") // carol stays signed in
    shareWithCarol(see = listOf("PRESCRIPTIONS"), add = listOf("PRESCRIPTIONS"))
  }

  @After fun tearDown(): Unit = runBlocking { EmulatorTestData.signOut() }

  /** Alice changes what carol sees and may add to (from another device, bypassing the rules). */
  private suspend fun shareWithCarol(
      see: List<String>,
      add: List<String>,
      edit: List<String> = emptyList(),
  ) = shareWith(carolUid, see, add, edit)

  /** Alice changes what the member [uid] sees and may add to, bypassing the rules. */
  private suspend fun shareWith(
      uid: String,
      see: List<String>,
      add: List<String>,
      edit: List<String> = emptyList(),
  ) {
    fun list(names: List<String>) =
        names.joinToString(", ", "[", "]") { """{"stringValue": "$it"}""" }
    EmulatorTestData.replaceRawDocument(
        "users/$aliceUid/${CareCircleRepositoryFirestore.COLLECTION}",
        uid,
        """{"firstName": {"stringValue": "Carol"},
            "relationship": {"stringValue": "SISTER"},
            "permissions": {"arrayValue": {"values": ${list(see)}}},
            "canAdd": {"arrayValue": {"values": ${list(add)}}},
            "canEditAndDelete": {"arrayValue": {"values": ${list(edit)}}},
            "inviteCode": {"stringValue": "ABCDEFGHJK"}}""",
    )
  }

  private fun prescriptions(uid: String): CollectionReference =
      db.collection("users").document(uid).collection(MedicationRepositoryFirestore.PRESCRIPTIONS)

  /** A valid new prescription of the patient's own, with [extra] fields (null removes one). */
  private fun prescription(vararg extra: Pair<String, Any?>): Map<String, Any?> =
      (mapOf(
              "prescribedOn" to Timestamp.now(),
              "createdAt" to FieldValue.serverTimestamp(),
              "medications" to listOf(mapOf("id" to "m1", "name" to "Ondansetron 8 mg")),
          ) + extra)
          .filterValues { it != null }

  /** A prescription carol adds for alice, waiting for her, with [extra] fields. */
  private fun carolsPrescription(vararg extra: Pair<String, Any?>) =
      prescription(
          "addedBy" to carolUid,
          "addedByName" to "Carol",
          "confirmation" to "PENDING",
          *extra,
      )

  /** The patient's confirmation: confirmed, at the server's time of the answer. */
  private fun confirmation(answeredAt: Any? = FieldValue.serverTimestamp()): Map<String, Any?> =
      mapOf("confirmation" to "CONFIRMED", "answeredAt" to answeredAt).filterValues { it != null }

  @Test
  fun caregiverAllowedToAdd_addsOneWaitingForThePatient_signedWithTheirUid(): Unit = runBlocking {
    allowed(prescriptions(aliceUid).document().set(carolsPrescription()))
  }

  @Test
  fun caregiverWithoutCanAdd_orNotSeeingPrescriptions_cantAdd(): Unit = runBlocking {
    shareWithCarol(see = listOf("PRESCRIPTIONS"), add = emptyList())
    denied(prescriptions(aliceUid).document().set(carolsPrescription()))

    // canAdd alone isn't enough: the member must also see the section
    shareWithCarol(see = listOf("PLANNING"), add = listOf("PRESCRIPTIONS"))
    denied(prescriptions(aliceUid).document().set(carolsPrescription()))
  }

  @Test
  fun caregiver_cantAddOneAlreadyConfirmed_orRejected(): Unit = runBlocking {
    for (state in listOf("CONFIRMED", "REJECTED", null, "MAYBE")) {
      denied(prescriptions(aliceUid).document().set(carolsPrescription("confirmation" to state)))
    }
  }

  @Test
  fun caregiver_cantSignInSomeoneElsesName_orLeaveTheNameOut(): Unit = runBlocking {
    val doc = prescriptions(aliceUid)
    denied(doc.document().set(carolsPrescription("addedBy" to aliceUid)))
    denied(doc.document().set(carolsPrescription("addedBy" to null)))
    denied(doc.document().set(carolsPrescription("addedByName" to null)))
    denied(doc.document().set(carolsPrescription("addedByName" to "  ")))
    denied(doc.document().set(carolsPrescription("addedByName" to "a".repeat(51))))
  }

  @Test
  fun caregiver_followsThePrescriptionValidation(): Unit = runBlocking {
    denied(
        prescriptions(aliceUid)
            .document()
            .set(carolsPrescription("medications" to emptyList<Any>()))
    )
    denied(
        prescriptions(aliceUid)
            .document()
            .set(carolsPrescription("prescribedBy" to "a".repeat(101)))
    )
  }

  @Test
  fun removedCaregiver_orStranger_cantAdd(): Unit = runBlocking {
    EmulatorTestData.deleteRawDocument(
        "users/$aliceUid/${CareCircleRepositoryFirestore.COLLECTION}/$carolUid"
    )
    denied(prescriptions(aliceUid).document().set(carolsPrescription()))

    EmulatorTestData.signIn("presc-dave")
    denied(
        prescriptions(aliceUid)
            .document()
            .set(carolsPrescription("addedBy" to daveUid, "addedByName" to "Dave"))
    )
  }

  @Test
  fun caregiverWithoutTheSwitch_cantConfirmEditOrDelete_evenTheirOwnPrescription(): Unit =
      runBlocking {
        val doc = prescriptions(aliceUid).document()
        allowed(doc.set(carolsPrescription()))

        denied(doc.update("confirmation", "CONFIRMED"))
        denied(doc.update("prescribedBy", "Dr. Martin"))
        denied(doc.delete())
      }

  @Test
  fun patient_confirmsOnlyOnce_andCantEditWithoutConfirming(): Unit = runBlocking {
    val confirmed = prescriptions(aliceUid).document()
    allowed(confirmed.set(carolsPrescription()))
    EmulatorTestData.signIn("presc-alice")

    // Editing while it waits for her isn't possible: saving confirms it. Rejecting moves it apart
    denied(confirmed.update("prescribedBy", "Dr. Martin"))
    denied(confirmed.update("confirmation", "REJECTED"))
    allowed(confirmed.update(mapOf("prescribedBy" to "Dr. Martin") + confirmation()))

    // A confirmed prescription stays confirmed, and who added it never changes
    denied(confirmed.update("confirmation", "PENDING"))
    denied(confirmed.update("confirmation", "REJECTED"))
    allowed(confirmed.update("prescribedBy", "Dr. Rossi"))
    denied(confirmed.update("addedByName", "Bob"))
    denied(confirmed.update("addedBy", FieldValue.delete()))
  }

  @Test
  fun patient_addsTheirOwnAsBefore_confirmed_andUnsigned(): Unit = runBlocking {
    EmulatorTestData.signIn("presc-alice")
    val doc = prescriptions(aliceUid)

    // Saved before prescriptions recorded who added them, without the field, or with it
    allowed(doc.document().set(prescription()))
    allowed(doc.document().set(prescription("confirmation" to "CONFIRMED")))
    denied(doc.document().set(prescription("confirmation" to "PENDING")))
    denied(doc.document().set(prescription("addedBy" to aliceUid, "addedByName" to "Alice")))
  }

  @Test
  fun theAnswer_isTimedByTheServer_onlyWhenThePatientConfirms_andNeverChanges(): Unit =
      runBlocking {
        allowCarolToEdit()
        // Nobody adds a prescription already answered
        denied(
            prescriptions(aliceUid)
                .document()
                .set(carolsPrescription("answeredAt" to FieldValue.serverTimestamp()))
        )
        val doc = prescriptions(aliceUid).document()
        allowed(doc.set(carolsPrescription()))
        // Carol, even allowed to edit, can't answer for alice
        denied(doc.update(carolsEdit("answeredAt" to FieldValue.serverTimestamp())))
        EmulatorTestData.signIn("presc-alice")
        denied(
            prescriptions(aliceUid)
                .document()
                .set(prescription("answeredAt" to FieldValue.serverTimestamp()))
        )

        // Confirming says when, by the server's clock
        denied(doc.update(confirmation(answeredAt = null)))
        denied(doc.update(confirmation(answeredAt = forgedTime)))
        allowed(doc.update(confirmation()))

        // Once answered, the time stays: later edits keep it, nobody moves or removes it
        allowed(doc.update("prescribedBy", "Dr. Rossi"))
        denied(doc.update("answeredAt", FieldValue.serverTimestamp()))
        denied(doc.update("answeredAt", FieldValue.delete()))
        EmulatorTestData.signIn("presc-carol")
        allowed(doc.update(carolsEdit()))
        denied(doc.update(carolsEdit("answeredAt" to FieldValue.serverTimestamp())))
        denied(doc.update(carolsEdit("answeredAt" to null)))

        // A prescription confirmed before answers were timed never gets one
        val legacy = alicesPrescription()
        EmulatorTestData.signIn("presc-alice")
        denied(legacy.update("answeredAt", FieldValue.serverTimestamp()))
      }

  // ---- A rejected prescription, kept apart for the caregiver who added it ----

  private fun rejected(uid: String): CollectionReference =
      db.collection("users")
          .document(uid)
          .collection(MedicationRepositoryFirestore.REJECTED_PRESCRIPTIONS)

  /**
   * Alice rejects [doc] in one write: it leaves her prescriptions and [data] is kept apart, with
   * [answeredAt] (left out when `null`).
   */
  private fun reject(
      doc: DocumentReference,
      data: Map<String, Any?>,
      answeredAt: Any? = FieldValue.serverTimestamp(),
  ) =
      db.batch()
          .delete(doc)
          .set(
              rejected(aliceUid).document(doc.id),
              data + listOfNotNull(answeredAt?.let { "answeredAt" to it }),
          )
          .commit()

  /** Carol adds a prescription for alice, who then signs in. */
  private suspend fun carolAddsOne(): DocumentReference {
    val doc = prescriptions(aliceUid).document()
    allowed(doc.set(carolsPrescription()))
    EmulatorTestData.signIn("presc-alice")
    return doc
  }

  @Test
  fun patient_rejectsByMovingItApart_inOneWrite_keepingWhoAddedIt(): Unit = runBlocking {
    val doc = carolAddsOne()
    val asRejected = carolsPrescription("confirmation" to "REJECTED")

    // Kept apart while it stays in her prescriptions, renamed, still waiting, or without the
    // server's time of the answer: refused
    denied(rejected(aliceUid).document(doc.id).set(asRejected))
    denied(reject(doc, asRejected, answeredAt = null))
    denied(reject(doc, asRejected, answeredAt = forgedTime))
    denied(reject(doc, carolsPrescription("confirmation" to "REJECTED", "addedByName" to "Bob")))
    denied(reject(doc, carolsPrescription()))
    allowed(reject(doc, asRejected))

    // A confirmed one can't be rejected any more
    val confirmed = prescriptions(aliceUid).document()
    EmulatorTestData.signIn("presc-carol")
    allowed(confirmed.set(carolsPrescription()))
    EmulatorTestData.signIn("presc-alice")
    allowed(confirmed.update(confirmation()))
    denied(reject(confirmed, asRejected))
  }

  @Test
  fun onlyTheCaregiverWhoAddedIt_readsAndDeletesTheRejectedOne(): Unit = runBlocking {
    val doc = carolAddsOne()
    allowed(reject(doc, carolsPrescription("confirmation" to "REJECTED")))
    val kept = rejected(aliceUid).document(doc.id)
    // Dave is another member who sees alice's prescriptions
    shareWith(daveUid, see = listOf("PRESCRIPTIONS"), add = listOf("PRESCRIPTIONS"))

    // The patient reads it, but only the caregiver deletes it
    allowed(kept.get())
    denied(kept.delete())

    EmulatorTestData.signIn("presc-dave")
    denied(kept.get())
    denied(rejected(aliceUid).get())
    denied(kept.delete())

    // Carol reads her own, even without seeing alice's prescriptions any more, and deletes it
    // without the right to edit them; she can't change it
    EmulatorTestData.signIn("presc-carol")
    shareWithCarol(see = emptyList(), add = emptyList())
    allowed(rejected(aliceUid).whereEqualTo("addedBy", carolUid).get())
    denied(rejected(aliceUid).get())
    denied(kept.update("prescribedBy", "Dr. Martin"))
    allowed(kept.delete())
  }

  // ---- A caregiver editing and deleting with the patient's permission ----

  /** Carol's signed edit; null removes a field to exercise malformed writes. */
  private fun carolsEdit(vararg extra: Pair<String, Any?>): Map<String, Any?> =
      mapOf("prescribedBy" to "Dr. Martin", "editedBy" to carolUid, "editedByName" to "Carol") +
          extra.map { (key, value) -> key to (value ?: FieldValue.delete()) }

  /** The patient allows editing and deleting prescriptions, in addition to adding and sharing. */
  private suspend fun allowCarolToEdit() =
      shareWithCarol(
          see = listOf("PRESCRIPTIONS"),
          add = listOf("PRESCRIPTIONS"),
          edit = listOf("PRESCRIPTIONS"),
      )

  /** Alice's own legacy prescription, which has no explicit confirmation field. */
  private suspend fun alicesPrescription(): DocumentReference {
    val doc = prescriptions(aliceUid).document()
    EmulatorTestData.signIn("presc-alice")
    allowed(doc.set(prescription()))
    EmulatorTestData.signIn("presc-carol")
    return doc
  }

  @Test
  fun authorizedCaregiver_editsAndDeletesPatientAndOtherCaregiverPrescriptions(): Unit =
      runBlocking {
        allowCarolToEdit()
        val alices = alicesPrescription()
        val carols = prescriptions(aliceUid).document()
        allowed(carols.set(carolsPrescription()))
        // Dave's authorship is also immutable when another authorized caregiver corrects the
        // record.
        shareWith(daveUid, see = listOf("PRESCRIPTIONS"), add = listOf("PRESCRIPTIONS"))
        EmulatorTestData.signIn("presc-dave")
        val daves = prescriptions(aliceUid).document()
        allowed(daves.set(carolsPrescription("addedBy" to daveUid, "addedByName" to "Dave")))
        EmulatorTestData.signIn("presc-carol")

        for (doc in listOf(alices, carols, daves)) {
          allowed(doc.update(carolsEdit()))
          allowed(doc.delete())
        }
      }

  @Test
  fun caregiverEdit_preservesPendingAndConfirmed_andCannotDecideTheirState(): Unit = runBlocking {
    allowCarolToEdit()
    val pending = prescriptions(aliceUid).document()
    allowed(pending.set(carolsPrescription()))
    val confirmed = prescriptions(aliceUid).document()
    allowed(confirmed.set(carolsPrescription()))
    EmulatorTestData.signIn("presc-alice")
    allowed(confirmed.update(confirmation()))
    EmulatorTestData.signIn("presc-carol")

    allowed(pending.update(carolsEdit()))
    allowed(confirmed.update(carolsEdit()))
    denied(pending.update(carolsEdit("confirmation" to "CONFIRMED")))
    denied(pending.update(carolsEdit("confirmation" to "REJECTED")))
    denied(pending.update(carolsEdit("confirmation" to null)))
    denied(confirmed.update(carolsEdit("confirmation" to "PENDING")))
    denied(confirmed.update(carolsEdit("confirmation" to "REJECTED")))
    // Missing on a legacy document means confirmed, not an opportunity to downgrade it.
    val legacy = alicesPrescription()
    allowed(legacy.update(carolsEdit("confirmation" to "CONFIRMED")))
    denied(legacy.update(carolsEdit("confirmation" to "PENDING")))
  }

  @Test
  fun caregiverWithoutSwitchAddingOrSharing_cannotEditOrDelete(): Unit = runBlocking {
    val doc = alicesPrescription()
    val cases =
        listOf(
            Triple(listOf("PRESCRIPTIONS"), listOf("PRESCRIPTIONS"), emptyList()),
            Triple(
                listOf("PRESCRIPTIONS", "SYMPTOMS"),
                listOf("PRESCRIPTIONS", "SYMPTOMS"),
                listOf("SYMPTOMS"),
            ),
            Triple(listOf("PRESCRIPTIONS"), emptyList(), listOf("PRESCRIPTIONS")),
            Triple(emptyList(), listOf("PRESCRIPTIONS"), listOf("PRESCRIPTIONS")),
        )
    for ((see, add, edit) in cases) {
      shareWithCarol(see, add, edit)
      denied(doc.update(carolsEdit()))
      denied(doc.delete())
    }
  }

  @Test
  fun caregiverAllowedToAddOrEdit_writesANote_signedLikeTheRestOfTheirChange(): Unit = runBlocking {
    allowed(prescriptions(aliceUid).document().set(carolsPrescription("note" to "With food")))
    denied(prescriptions(aliceUid).document().set(carolsPrescription("note" to "a".repeat(501))))
    allowCarolToEdit()
    val doc = alicesPrescription()
    // Before her first edit signs it, a note without her signature is refused
    denied(doc.update(mapOf("note" to "Unsigned")))
    allowed(doc.update(carolsEdit("note" to "Ask about the side effects")))
  }

  @Test
  fun removedOrUnrelatedCaregiver_cannotEditOrDelete(): Unit = runBlocking {
    allowCarolToEdit()
    val doc = alicesPrescription()
    EmulatorTestData.deleteRawDocument(
        "users/$aliceUid/${CareCircleRepositoryFirestore.COLLECTION}/$carolUid"
    )
    denied(doc.update(carolsEdit()))
    denied(doc.delete())
    EmulatorTestData.signIn("presc-dave")
    denied(doc.update(carolsEdit("editedBy" to daveUid, "editedByName" to "Dave")))
    denied(doc.delete())
  }

  @Test
  fun caregiverCannotForgeEditorChangeAuthorOrCorruptPrescription(): Unit = runBlocking {
    allowCarolToEdit()
    val doc = prescriptions(aliceUid).document()
    allowed(doc.set(carolsPrescription()))
    val invalid =
        listOf(
            carolsEdit("editedBy" to aliceUid),
            carolsEdit("editedBy" to null),
            carolsEdit("editedByName" to null),
            carolsEdit("editedByName" to "  "),
            carolsEdit("editedByName" to "a".repeat(51)),
            carolsEdit("editedByName" to 7),
            carolsEdit("addedBy" to daveUid),
            carolsEdit("addedByName" to "Dave"),
            carolsEdit("createdAt" to forgedTime),
            carolsEdit("prescribedOn" to null),
            carolsEdit("prescribedOn" to "tomorrow"),
            carolsEdit("prescribedBy" to "a".repeat(101)),
            carolsEdit("medications" to emptyList<Any>()),
            carolsEdit("medications" to List(21) { mapOf("id" to "m$it") }),
            carolsEdit("extraField" to "unexpected"),
        )
    for (fields in invalid) denied(doc.update(fields), "the edit $fields")
  }

  @Test
  fun newPrescriptionCannotClaimAnEditor_patientOrCaregiver(): Unit = runBlocking {
    allowCarolToEdit()
    denied(
        prescriptions(aliceUid)
            .document()
            .set(carolsPrescription("editedBy" to carolUid, "editedByName" to "Carol"))
    )
    EmulatorTestData.signIn("presc-alice")
    denied(
        prescriptions(aliceUid)
            .document()
            .set(prescription("editedBy" to carolUid, "editedByName" to "Carol"))
    )
  }

  @Test
  fun patientCanClearOrKeepPreviousEditor_butCannotForgeOne(): Unit = runBlocking {
    allowCarolToEdit()
    val doc = alicesPrescription()
    allowed(doc.update(carolsEdit()))
    EmulatorTestData.signIn("presc-alice")
    denied(doc.update(mapOf("editedBy" to aliceUid, "editedByName" to "Alice")))
    denied(doc.update("editedByName", "Dave"))
    denied(doc.update("editedByName", FieldValue.delete()))
    // Compatibility with older clients which do not know about editor fields.
    allowed(doc.update("prescribedBy", "Dr. Rossi"))
    allowed(
        doc.update(mapOf("editedBy" to FieldValue.delete(), "editedByName" to FieldValue.delete()))
    )
  }

  @Test
  fun patientRejectsEditedPendingPrescription_preservingHistoricalEditor(): Unit = runBlocking {
    allowCarolToEdit()
    val doc = prescriptions(aliceUid).document()
    allowed(doc.set(carolsPrescription()))
    allowed(doc.update(carolsEdit()))
    EmulatorTestData.signIn("presc-alice")
    val asRejected =
        carolsPrescription(
            "confirmation" to "REJECTED",
            "editedBy" to carolUid,
            "editedByName" to "Carol",
        )
    denied(reject(doc, asRejected + ("editedByName" to "Dave")))
    allowed(reject(doc, asRejected))
  }

  // ---- Reminders: only the patient chooses them ----

  @Test
  fun onlyThePatientChoosesReminders_aCaregiversEditKeepsThem(): Unit = runBlocking {
    allowCarolToEdit()
    val nine = mapOf("m1" to listOf("09:00"))
    // Carol can't add a prescription with reminders, even for it to wait for alice
    denied(prescriptions(aliceUid).document().set(carolsPrescription("reminders" to nine)))
    val waiting = prescriptions(aliceUid).document()
    allowed(waiting.set(carolsPrescription()))

    // Alice confirms carol's and chooses its reminders in the same save; her own has some too
    EmulatorTestData.signIn("presc-alice")
    allowed(waiting.update(confirmation() + ("reminders" to nine)))
    val alices = prescriptions(aliceUid).document()
    allowed(alices.set(prescription("reminders" to nine)))
    EmulatorTestData.signIn("presc-carol")

    for (doc in listOf(waiting, alices)) {
      // Carol corrects the record without touching the reminders, but can't change or remove them
      allowed(doc.update(carolsEdit()))
      denied(doc.update(carolsEdit("reminders" to mapOf("m1" to listOf("20:00")))))
      denied(doc.update(carolsEdit("reminders" to null)))
    }
  }
}
