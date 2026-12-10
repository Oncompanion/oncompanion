// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.notification

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.appointment.AppointmentRepositoryFirestore
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryFirestore
import com.github.se.oncompanion.model.event.EventRegistrationRepositoryFirestore
import com.github.se.oncompanion.model.medication.MedicationRepositoryFirestore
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
 * Tests that firestore.rules let a caregiver allowed to edit and delete in a section tell the
 * patient they changed or deleted one of her symptoms, appointments or prescriptions, or removed
 * one of her event registrations:
 * - an edit only when they made the item's last edit, again for each newer edit;
 * - a deletion with the item's title and date, in the same write as the deletion;
 * - a removal again for each newer confirmation, in the same write as the removal. alice is the
 *   patient, carol her caregiver, dave another member.
 */
@RunWith(AndroidJUnit4::class)
class CaregiverEditDeleteNotificationSecurityRulesTest {

  private val db
    get() = FirebaseEmulator.firestore

  private lateinit var aliceUid: String
  private lateinit var carolUid: String
  private lateinit var daveUid: String

  /** A kind of notification, the collection of its item and the section it belongs to. */
  private data class Kind(val name: String, val collection: String, val section: String)

  private val symptoms = SymptomRepositoryFirestore.COLLECTION
  private val appointments = AppointmentRepositoryFirestore.COLLECTION
  private val prescriptions = MedicationRepositoryFirestore.PRESCRIPTIONS
  private val registrations = EventRegistrationRepositoryFirestore.COLLECTION

  private val symptomEdited = Kind("SYMPTOM_EDITED", symptoms, "SYMPTOMS")
  private val appointmentEdited = Kind("APPOINTMENT_EDITED", appointments, "PLANNING")
  private val prescriptionEdited = Kind("PRESCRIPTION_EDITED", prescriptions, "PRESCRIPTIONS")
  private val edits = listOf(symptomEdited, appointmentEdited, prescriptionEdited)

  private val symptomDeleted = Kind("SYMPTOM_DELETED", symptoms, "SYMPTOMS")
  private val appointmentDeleted = Kind("APPOINTMENT_DELETED", appointments, "PLANNING")
  private val prescriptionDeleted = Kind("PRESCRIPTION_DELETED", prescriptions, "PRESCRIPTIONS")
  private val deletions = listOf(symptomDeleted, appointmentDeleted, prescriptionDeleted)

  private val registrationRemoved = Kind("REGISTRATION_REMOVED", registrations, "EVENTS")

  private val sections = listOf("SYMPTOMS", "PLANNING", "PRESCRIPTIONS", "EVENTS")

  // Whole seconds: a copied date must be exactly the item's
  private val occurredAt = Instant.parse("2026-10-06T18:30:00Z")
  private val scheduledAt = Instant.parse("2026-10-08T08:00:00Z")
  private val prescribedOn = Instant.parse("2026-09-29T00:00:00Z")

  /** What each deletion copies from the item [setUp] gives it: its title and its date. */
  private val copies =
      mapOf(
          symptomDeleted to (listOf("NAUSEA", "OTHER", "Dizziness") to occurredAt),
          appointmentDeleted to (listOf("Blood test") to scheduledAt),
          prescriptionDeleted to
              (listOf("Ondansetron", "Dexamethasone", "Paracetamol") to prescribedOn),
      )

  @Before
  fun setUp(): Unit = runBlocking {
    EmulatorTestData.signOut()
    db.enableNetwork().await()
    daveUid = EmulatorTestData.createUser("editdel-dave")
    aliceUid = EmulatorTestData.createUser("editdel-alice")
    carolUid = EmulatorTestData.createUser("editdel-carol") // carol stays signed in
    letCarolEdit(sections)
    for (collection in listOf(symptoms, appointments, prescriptions, registrations)) {
      createItem(collection)
    }
  }

  @After fun tearDown(): Unit = runBlocking { EmulatorTestData.signOut() }

  /** When alice's registration was confirmed: before any removal carol sends. */
  private val confirmedAt = Instant.now()

  /** Alice's item in [collection], as she logged it herself (bypassing the rules). */
  private suspend fun createItem(collection: String) =
      when (collection) {
        symptoms ->
            raw(
                symptoms,
                "item",
                """"types": {"arrayValue": {"values": [
                      {"stringValue": "NAUSEA"}, {"stringValue": "OTHER"}]}},
                   "otherName": {"stringValue": "Dizziness"},
                   "occurredAt": {"timestampValue": "$occurredAt"}""",
            )
        appointments ->
            raw(
                appointments,
                "item",
                """"title": {"stringValue": "Blood test"},
                   "scheduledAt": {"timestampValue": "$scheduledAt"},
                   "type": {"stringValue": "CONSULTATION"}""",
            )
        prescriptions ->
            raw(prescriptions, "item", prescription("Ondansetron", "Dexamethasone", "Paracetamol"))
        else -> raw(registrations, "item", """"confirmedAt": {"timestampValue": "$confirmedAt"}""")
      }

  /**
   * Alice lets carol see, add to and edit and delete in [edit], and see and add to the other
   * sections (bypassing the rules).
   */
  private suspend fun letCarolEdit(edit: List<String>) {
    fun list(names: List<String>) = names.joinToString(", ") { """{"stringValue": "$it"}""" }
    EmulatorTestData.replaceRawDocument(
        "users/$aliceUid/${CareCircleRepositoryFirestore.COLLECTION}",
        carolUid,
        """{"firstName": {"stringValue": "Carol"},
            "relationship": {"stringValue": "SISTER"},
            "permissions": {"arrayValue": {"values": [${list(sections)}]}},
            "canAdd": {"arrayValue": {"values": [${list(sections)}]}},
            "canEditAndDelete": {"arrayValue": {"values": [${list(edit)}]}},
            "inviteCode": {"stringValue": "ABCDEFGHJK"}}""",
    )
  }

  /** Alice's item [id] in [collection] with [fields], created now (bypassing the rules). */
  private suspend fun raw(collection: String, id: String, fields: String) =
      EmulatorTestData.createRawDocument(
          "users/$aliceUid/$collection",
          id,
          """{$fields, "createdAt": {"timestampValue": "${Instant.now()}"}}""",
      )

  /** The REST fields of a prescription of [names], prescribed on [prescribedOn]. */
  private fun prescription(vararg names: String) =
      """"prescribedOn": {"timestampValue": "$prescribedOn"},
         "medications": {"arrayValue": {"values": [${
           names.joinToString(", ") { """{"mapValue": {"fields": {"name": {"stringValue": "$it"}}}}""" }
         }]}}"""

  private fun item(collection: String, id: String = "item"): DocumentReference =
      db.collection("users").document(aliceUid).collection(collection).document(id)

  /** Carol edits alice's item of [kind], signed and timed by the server, as the app does. */
  private suspend fun carolEdits(kind: Kind, id: String = "item") =
      allowed(
          item(kind.collection, id)
              .update(
                  mapOf(
                      // A prescription has no notes: its prescriber is corrected instead
                      (if (kind.collection == prescriptions) "prescribedBy" else "notes") to
                          "Changed at ${Instant.now()}",
                      "editedBy" to carolUid,
                      "editedByName" to "Carol",
                      "editedAt" to FieldValue.serverTimestamp(),
                  )
              )
      )

  private fun idOf(kind: Kind, itemId: String) = "${kind.name}_$itemId"

  private fun notification(id: String): DocumentReference =
      db.collection("users").document(aliceUid).collection("notifications").document(id)

  private fun marker(id: String): DocumentReference =
      db.collection("users").document(aliceUid).collection("notificationsSent").document(id)

  /**
   * Carol's notification of [kind] about item [itemId], with its marker, as the app sends it: a
   * deletion copies [title] and [date] (by default, what [copies] says) and has an empty marker; an
   * edit's and a removal's marker keeps when it was sent ([sentAt], the server's time unless
   * given). A deletion and a removal also delete the item, unless [deletes] is false.
   */
  private fun send(
      kind: Kind,
      itemId: String = "item",
      title: List<String>? = copies[kind]?.first,
      date: Instant? = copies[kind]?.second,
      sentAt: Any = FieldValue.serverTimestamp(),
      emptyMarker: Boolean = kind in deletions,
      deletes: Boolean = kind in deletions || kind == registrationRemoved,
  ) =
      db.batch()
          .set(
              notification(idOf(kind, itemId)),
              mapOf(
                  "kind" to kind.name,
                  "itemId" to itemId,
                  "actorUid" to carolUid,
                  "actorFirstName" to "Carol",
                  "createdAt" to FieldValue.serverTimestamp(),
                  "expiresAt" to Timestamp(Instant.now().plus(Duration.ofDays(7))),
                  "seen" to false,
              ) +
                  (if (title != null) mapOf("title" to title) else emptyMap()) +
                  (if (date != null) mapOf("date" to Timestamp(date)) else emptyMap()),
          )
          .set(
              marker(idOf(kind, itemId)),
              if (emptyMarker) emptyMap() else mapOf("sentAt" to sentAt),
          )
          .apply { if (deletes) delete(item(kind.collection, itemId)) }
          .commit()

  /**
   * Carol confirms alice's registration again, as the app does: removed, then confirmed with the
   * server's time, which the rules compare with the marker's.
   */
  private suspend fun confirmAgain() {
    // The rules only accept a confirmation for an event that hasn't started
    EmulatorTestData.replaceRawDocument(
        "events",
        "item",
        """{"startAt": {"timestampValue": "${Instant.now().plus(Duration.ofDays(7))}"}}""",
    )
    EmulatorTestData.deleteRawDocument("users/$aliceUid/$registrations/item")
    allowed(
        item(registrations)
            .set(
                mapOf(
                    "confirmedAt" to FieldValue.serverTimestamp(),
                    "addedBy" to carolUid,
                    "addedByName" to "Carol",
                )
            )
    )
    EmulatorTestData.deleteRawDocument("events/item")
  }

  // ---------- Edits ----------

  @Test
  fun caregiversEdit_ofAnyItem_notifiesThePatient(): Unit = runBlocking {
    // Alice logged these herself: carol may edit them all the same
    for (kind in edits) {
      carolEdits(kind)
      allowed(send(kind))
    }
  }

  @Test
  fun anEdit_onlyByWhoMadeTheItemsLastEdit_withItsTime(): Unit = runBlocking {
    val now = Instant.now()
    for (kind in edits) {
      // Never edited
      denied(send(kind), "${kind.name} of an item nobody edited")
      // Last edited by dave (only who edited it and when matter to these rules)
      raw(
          kind.collection,
          "daves",
          """"editedBy": {"stringValue": "$daveUid"},
             "editedByName": {"stringValue": "Dave"},
             "editedAt": {"timestampValue": "$now"}""",
      )
      denied(send(kind, itemId = "daves"), "${kind.name} of dave's edit")
      // Carol's edit from an older app, which doesn't say when
      raw(
          kind.collection,
          "old-app",
          """"editedBy": {"stringValue": "$carolUid"},
             "editedByName": {"stringValue": "Carol"}""",
      )
      denied(send(kind, itemId = "old-app"), "${kind.name} of an edit without its time")
      // No such item
      denied(send(kind, itemId = "none"), "${kind.name} of no item")
    }
  }

  @Test
  fun aNewerEdit_notifiesAgain_butARetryDoesnt(): Unit = runBlocking {
    for (kind in edits) {
      carolEdits(kind)
      allowed(send(kind))
      denied(send(kind), "${kind.name} retried")

      // Carol edits it again: its card is replaced, unseen again
      carolEdits(kind)
      allowed(send(kind))
      denied(send(kind), "${kind.name} retried after a newer edit")
    }
  }

  @Test
  fun aNewerEdit_notifiesAgain_afterTheFirstCardExpired(): Unit = runBlocking {
    carolEdits(appointmentEdited)
    allowed(send(appointmentEdited))
    // Firestore's TTL deleted the first notification; its marker stays
    EmulatorTestData.deleteRawDocument(
        "users/$aliceUid/notifications/${idOf(appointmentEdited, "item")}"
    )
    denied(send(appointmentEdited))

    carolEdits(appointmentEdited)
    allowed(send(appointmentEdited))
  }

  @Test
  fun anEditsMarker_keepsTheServersTimeOfSending(): Unit = runBlocking {
    for (kind in edits) {
      carolEdits(kind)
      // A later time would let a retry pass for a newer edit
      denied(send(kind, sentAt = Timestamp(Instant.now().plus(Duration.ofDays(1)))))
      denied(send(kind, emptyMarker = true))
      allowed(send(kind))
    }
  }

  // ---------- Deletions ----------

  @Test
  fun aDeletion_copiesTheItemsTitleAndDate_inTheSameWrite(): Unit = runBlocking {
    for (kind in deletions) {
      denied(send(kind, deletes = false), "${kind.name} while the item stays")
      allowed(send(kind))
    }
  }

  @Test
  fun aDeletion_ofAnItemAlreadyGone_isRefused(): Unit = runBlocking {
    for (kind in deletions) {
      allowed(item(kind.collection).delete())
      denied(send(kind), "${kind.name} after the deletion")
    }
  }

  @Test
  fun aDeletion_cantFakeTheTitle(): Unit = runBlocking {
    val fakes =
        mapOf(
            symptomDeleted to
                listOf(
                    listOf("NAUSEA", "OTHER"),
                    listOf("OTHER", "NAUSEA", "Dizziness"),
                    listOf("NAUSEA", "OTHER", "Fainting"),
                    listOf("FATIGUE"),
                ),
            appointmentDeleted to listOf(listOf("Chemotherapy"), listOf("Blood test", "Scan")),
            prescriptionDeleted to
                listOf(
                    listOf("Ondansetron", "Dexamethasone"),
                    listOf("Ondansetron", "Dexamethasone", "Paracetamol", "Tamoxifen"),
                    listOf("Ondansetron", "Dexamethasone", "Ibuprofen"),
                    listOf("Paracetamol", "Dexamethasone", "Ondansetron"),
                ),
        )
    for ((kind, titles) in fakes) {
      for (title in titles) denied(send(kind, title = title), "${kind.name} titled $title")
      denied(send(kind, title = emptyList()), "${kind.name} with an empty title")
      denied(send(kind, title = null), "${kind.name} without a title")
    }
  }

  @Test
  fun aDeletion_cantFakeTheDate(): Unit = runBlocking {
    for (kind in deletions) {
      val date = copies.getValue(kind).second
      denied(send(kind, date = date.plusSeconds(60)), "${kind.name} a minute off")
      denied(send(kind, date = null), "${kind.name} without a date")
    }
  }

  @Test
  fun aSymptomsTitle_isItsTypes_thenItsOtherName_alwaysLastForOther(): Unit = runBlocking {
    // No "Other": its name, kept by an older app version, isn't part of the title
    raw(
        symptoms,
        "no-other",
        """"types": {"arrayValue": {"values": [{"stringValue": "FATIGUE"}]}},
           "otherName": {"stringValue": "Dizziness"},
           "occurredAt": {"timestampValue": "$occurredAt"}""",
    )
    denied(send(symptomDeleted, itemId = "no-other", title = listOf("FATIGUE", "Dizziness")))
    allowed(send(symptomDeleted, itemId = "no-other", title = listOf("FATIGUE")))
    // "Other" described in the notes by an older app version, without its name
    raw(
        symptoms,
        "other-in-notes",
        """"types": {"arrayValue": {"values": [{"stringValue": "OTHER"}]}},
           "notes": {"stringValue": "Dizzy all morning"},
           "occurredAt": {"timestampValue": "$occurredAt"}""",
    )
    denied(send(symptomDeleted, itemId = "other-in-notes", title = listOf("OTHER")))
    allowed(send(symptomDeleted, itemId = "other-in-notes", title = listOf("OTHER", "")))
    // An unnamed "Other" tapped first: the empty name tells it from "Other" named "NAUSEA"
    raw(
        symptoms,
        "other-first",
        """"types": {"arrayValue": {"values": [{"stringValue": "OTHER"}, {"stringValue": "NAUSEA"}]}},
           "occurredAt": {"timestampValue": "$occurredAt"}""",
    )
    denied(send(symptomDeleted, itemId = "other-first", title = listOf("OTHER", "NAUSEA")))
    allowed(send(symptomDeleted, itemId = "other-first", title = listOf("OTHER", "NAUSEA", "")))
  }

  @Test
  fun aPrescriptionsTitle_isCheckedNameByName_upToItsTwentyMedications(): Unit = runBlocking {
    val names = (1..20).map { "Medication $it" }
    raw(prescriptions, "twenty", prescription(*names.toTypedArray()))
    denied(
        send(prescriptionDeleted, itemId = "twenty", title = names.dropLast(1)),
        "one name short",
    )
    // Each name is checked, wherever it is in the list
    for (i in names.indices) {
      val faked = names.toMutableList().apply { set(i, "Placebo") }
      denied(send(prescriptionDeleted, itemId = "twenty", title = faked), "name ${i + 1} faked")
    }
    allowed(send(prescriptionDeleted, itemId = "twenty", title = names))
  }

  @Test
  fun aDeletion_isSentOnce_withAnEmptyMarker(): Unit = runBlocking {
    for (kind in deletions) {
      denied(send(kind, emptyMarker = false), "${kind.name} with a time of sending")
      allowed(send(kind))
      // The item back with the same ID: its deletion was already sent
      createItem(kind.collection)
      denied(send(kind), "${kind.name} again")
    }
  }

  // ---------- Removed registrations ----------

  @Test
  fun aRemovedRegistration_notifiesAgainAfterEachNewerConfirmation(): Unit = runBlocking {
    // Alice confirmed it herself: carol may remove it all the same
    allowed(send(registrationRemoved))
    // The same confirmation back: its removal was already sent
    createItem(registrations)
    denied(send(registrationRemoved), "the same removal retried")

    // Alice's circle confirms it again, then carol removes it again
    confirmAgain()
    allowed(send(registrationRemoved))
    createItem(registrations)
    denied(send(registrationRemoved), "the new removal retried")
  }

  @Test
  fun aRemovedRegistration_copiesNothing_andKeepsTheServersTimeOfSending(): Unit = runBlocking {
    denied(send(registrationRemoved, title = listOf("Yoga")), "a removal with a title")
    denied(send(registrationRemoved, date = scheduledAt), "a removal with a date")
    denied(send(registrationRemoved, emptyMarker = true), "a removal with an empty marker")
    denied(send(registrationRemoved, itemId = "none"), "a removal of no registration")
    denied(send(registrationRemoved, deletes = false), "a removal while it stays")
    allowed(send(registrationRemoved))
  }

  // ---------- Every new kind ----------

  @Test
  fun onlyWhileTheCaregiverMayEditAndDeleteInThatSection(): Unit = runBlocking {
    for (kind in edits) carolEdits(kind)
    // Alice still lets carol add everywhere, but edit and delete only in Planning
    letCarolEdit(listOf("PLANNING"))
    allowed(send(appointmentEdited))
    allowed(send(appointmentDeleted))
    for (kind in listOf(symptomEdited, prescriptionEdited, symptomDeleted, prescriptionDeleted)) {
      denied(send(kind), "${kind.name} without the right to edit")
    }
    denied(send(registrationRemoved), "a removal without the right to edit")
  }

  @Test
  fun anAdditionOrAnEdit_copiesNothing(): Unit = runBlocking {
    for (kind in edits) carolEdits(kind)
    denied(send(appointmentEdited, title = listOf("Blood test")), "an edit with a title")
    denied(send(appointmentEdited, date = scheduledAt), "an edit with a date")
    // Carol's own appointment, which she added
    allowed(
        item(appointments, "carols")
            .set(
                mapOf(
                    "title" to "Scan",
                    "scheduledAt" to Timestamp(scheduledAt),
                    "type" to "CONSULTATION",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "addedBy" to carolUid,
                    "addedByName" to "Carol",
                )
            )
    )
    val added = Kind("APPOINTMENT_ADDED", appointments, "PLANNING")
    denied(
        send(added, itemId = "carols", title = listOf("Scan"), emptyMarker = true),
        "an addition with a title",
    )
    // An addition's marker is empty: it is sent once
    allowed(send(added, itemId = "carols", emptyMarker = true))
  }

  @Test
  fun theIdMustBeTheKindAndTheItem(): Unit = runBlocking {
    carolEdits(appointmentEdited)
    val wrong =
        db.batch()
            .set(
                notification("item"),
                mapOf(
                    "kind" to appointmentEdited.name,
                    "itemId" to "item",
                    "actorUid" to carolUid,
                    "actorFirstName" to "Carol",
                    "createdAt" to FieldValue.serverTimestamp(),
                    "expiresAt" to Timestamp(Instant.now().plus(Duration.ofDays(7))),
                    "seen" to false,
                ),
            )
            .set(marker("item"), mapOf("sentAt" to FieldValue.serverTimestamp()))
            .commit()
    denied(wrong)
  }
}
