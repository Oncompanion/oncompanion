// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.note

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryFirestore
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.allowed
import com.github.se.oncompanion.utils.denied
import com.github.se.oncompanion.utils.forgedTime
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
 * Tests that firestore.rules let any member of a patient's circle send them a gentle note, signed
 * and timed by the server, that only the patient reads and nobody changes; and that its
 * notification needs no section, only to be about the member's own note, once. alice is the
 * patient, carol a member who sees nothing and may add nothing, dave someone outside the circle.
 */
@RunWith(AndroidJUnit4::class)
class NoteSecurityRulesTest {

  private val db
    get() = FirebaseEmulator.firestore

  private lateinit var aliceUid: String
  private lateinit var carolUid: String
  private lateinit var daveUid: String

  @Before
  fun setUp(): Unit = runBlocking {
    EmulatorTestData.signOut()
    db.enableNetwork().await()
    daveUid = EmulatorTestData.createUser("note-dave")
    aliceUid = EmulatorTestData.createUser("note-alice")
    carolUid = EmulatorTestData.createUser("note-carol") // carol stays signed in
    // In alice's circle, without any permission: a note needs none (bypassing the rules)
    EmulatorTestData.replaceRawDocument(
        "users/$aliceUid/${CareCircleRepositoryFirestore.COLLECTION}",
        carolUid,
        """{"firstName": {"stringValue": "Carol"},
            "relationship": {"stringValue": "SISTER"},
            "permissions": {"arrayValue": {}},
            "canAdd": {"arrayValue": {}},
            "inviteCode": {"stringValue": "ABCDEFGHJK"}}""",
    )
  }

  @After fun tearDown(): Unit = runBlocking { EmulatorTestData.signOut() }

  private fun note(id: String): DocumentReference =
      db.collection("users")
          .document(aliceUid)
          .collection(NoteRepositoryFirestore.COLLECTION)
          .document(id)

  /** A note as the app writes it, signed by [by] (carol unless given), with [changes] applied. */
  private fun fields(by: String = carolUid, changes: Map<String, Any?> = emptyMap()) =
      (mapOf(
              "text" to "Thinking of you today",
              "addedBy" to by,
              "sentAt" to FieldValue.serverTimestamp(),
              "expiresAt" to Timestamp(Instant.now().plus(Duration.ofDays(7))),
          ) + changes)
          .filterValues { it != null }

  /** A note [id] already in alice's data, sent by [by] (bypassing the rules). */
  private suspend fun existing(id: String, by: String) {
    EmulatorTestData.createRawDocument(
        "users/$aliceUid/${NoteRepositoryFirestore.COLLECTION}",
        id,
        """{"text": {"stringValue": "Proud of you"},
            "addedBy": {"stringValue": "$by"},
            "sentAt": {"timestampValue": "${Instant.now()}"},
            "expiresAt": {"timestampValue": "${Instant.now().plus(Duration.ofDays(7))}"}}""",
    )
  }

  /** The notification of note [noteId], from [by], with its marker, as the app sends it. */
  private fun notify(noteId: String, by: String = carolUid) =
      db.batch()
          .set(
              db.collection("users")
                  .document(aliceUid)
                  .collection("notifications")
                  .document("NOTE_SENT_$noteId"),
              mapOf(
                  "kind" to "NOTE_SENT",
                  "itemId" to noteId,
                  "actorUid" to by,
                  "actorFirstName" to "Carol",
                  "createdAt" to FieldValue.serverTimestamp(),
                  "expiresAt" to Timestamp(Instant.now().plus(Duration.ofDays(7))),
                  "seen" to false,
              ),
          )
          .set(
              db.collection("users")
                  .document(aliceUid)
                  .collection("notificationsSent")
                  .document("NOTE_SENT_$noteId"),
              emptyMap<String, Any>(),
          )
          .commit()

  @Test
  fun aMemberWhoSeesNothing_sendsANoteAndItsNotification_onceEach(): Unit = runBlocking {
    allowed(note("n1").set(fields()))
    allowed(notify("n1"))

    // Sending the same note again is an update: refused, as is a second notification
    denied(note("n1").set(fields(changes = mapOf("text" to "Proud of you"))), "the note again")
    denied(notify("n1"), "its notification again")
  }

  @Test
  fun aNoteTheRulesWouldntKeep_isRefused(): Unit = runBlocking {
    val cases =
        listOf(
            "only spaces" to mapOf("text" to "   "),
            "301 characters" to mapOf("text" to "a".repeat(301)),
            "not text" to mapOf("text" to 42),
            "someone else's name" to mapOf("addedBy" to daveUid),
            "its own time" to mapOf("sentAt" to forgedTime),
            "kept 9 days" to
                mapOf("expiresAt" to Timestamp(Instant.now().plus(Duration.ofDays(9)))),
            "no expiry" to mapOf("expiresAt" to null),
            "another field" to mapOf("seen" to false),
        )
    for ((what, changes) in cases) {
      denied(note("bad-${what.hashCode()}").set(fields(changes = changes)), what)
    }
    // The longest note is fine
    allowed(note("longest").set(fields(changes = mapOf("text" to "a".repeat(Note.MAX_LENGTH)))))
  }

  @Test
  fun onlyAMember_sendsANote(): Unit = runBlocking {
    EmulatorTestData.signIn("note-dave")
    denied(note("from-dave").set(fields(by = daveUid)), "someone outside the circle")

    EmulatorTestData.signIn("note-alice")
    denied(note("from-alice").set(fields(by = aliceUid)), "the patient herself")

    EmulatorTestData.signOutAndWaitForFirestore(aliceUid)
    denied(note("signed-out").set(fields(by = "")), "nobody signed in")
  }

  @Test
  fun onlyThePatient_readsANote_andNobodyChangesIt(): Unit = runBlocking {
    existing("sent", by = carolUid)

    denied(note("sent").get(), "the sender reading it")
    EmulatorTestData.signIn("note-dave")
    denied(note("sent").get(), "someone else reading it")

    EmulatorTestData.signIn("note-alice")
    allowed(note("sent").get())
    denied(note("sent").update("text", "Changed"), "the patient changing it")
    denied(note("sent").delete(), "the patient deleting it")
  }

  @Test
  fun aNotesNotification_isOnlyFromAMember_aboutTheirOwnNote(): Unit = runBlocking {
    existing("daves", by = daveUid)

    denied(notify("daves"), "a member, about someone else's note")
    denied(notify("missing"), "a member, about a note that doesn't exist")

    // dave sent a note while in the circle, and was removed since
    EmulatorTestData.signIn("note-dave")
    denied(notify("daves", by = daveUid), "someone outside the circle")
  }
}
