// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.note

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryFirestore
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.assertReturnsOffline
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests of [NoteRepositoryFirestore] against the emulator: a member's note is stored as the rules
 * expect, with the server's time and a 7-day expiry, a note the server refuses is reported, and
 * only the patient reads their notes, also offline. alice is the patient, carol a member, dave
 * someone outside the circle.
 */
@RunWith(AndroidJUnit4::class)
class NoteRepositoryFirestoreTest {

  private val db
    get() = FirebaseEmulator.firestore

  private lateinit var rejectedWrites: RejectedWrites
  private lateinit var repository: NoteRepositoryFirestore
  private lateinit var aliceUid: String
  private lateinit var carolUid: String
  private lateinit var daveUid: String

  /** The phone's clock: the note expires 7 days after it. */
  private val now = Instant.now()

  @Before
  fun setUp(): Unit = runBlocking {
    EmulatorTestData.signOut()
    db.enableNetwork().await()
    rejectedWrites = RejectedWrites()
    repository = NoteRepositoryFirestore(db, rejectedWrites) { now }
    daveUid = EmulatorTestData.createUser("note-repo-dave")
    aliceUid = EmulatorTestData.createUser("note-repo-alice")
    carolUid = EmulatorTestData.createUser("note-repo-carol") // carol stays signed in
    EmulatorTestData.replaceRawDocument(
        "users/$aliceUid/${CareCircleRepositoryFirestore.COLLECTION}",
        carolUid,
        """{"firstName": {"stringValue": "Carol"},
            "relationship": {"stringValue": "SISTER"},
            "permissions": {"arrayValue": {}},
            "inviteCode": {"stringValue": "ABCDEFGHJK"}}""",
    )
  }

  @After fun tearDown(): Unit = runBlocking { EmulatorTestData.signOut() }

  private fun note(id: String, by: String = carolUid, text: String = "Thinking of you today") =
      Note(id = id, text = text, senderUid = by)

  @Test
  fun aMembersNote_isStoredUnderItsId_withTheServersTime(): Unit = runBlocking {
    val id = repository.newId(aliceUid)
    repository.send(aliceUid, note(id))
    db.waitForPendingWrites().await()

    EmulatorTestData.signIn("note-repo-alice")
    val stored =
        db.collection("users")
            .document(aliceUid)
            .collection(NoteRepositoryFirestore.COLLECTION)
            .document(id)
            .get(Source.SERVER)
            .await()
    assertEquals("Thinking of you today", stored.getString("text"))
    assertEquals(carolUid, stored.getString("addedBy"))
    // The server's time, as the note gives none
    val sentAt = checkNotNull(stored.getTimestamp("sentAt")).toInstant()
    assertTrue(Duration.between(now, sentAt).abs() < Duration.ofMinutes(1))
    assertEquals(now.plus(Duration.ofDays(7)), stored.getTimestamp("expiresAt")?.toInstant())
    assertEquals(setOf("text", "addedBy", "sentAt", "expiresAt"), stored.data?.keys)
    assertEquals(0, rejectedWrites.unseen.value)
  }

  @Test
  fun aNoteSentOffline_returnsAtOnce_andArrivesOnceOnline(): Unit = runBlocking {
    val id = repository.newId(aliceUid)
    assertReturnsOffline(db, "send") { repository.send(aliceUid, note(id)) }
    withTimeout(10_000) { db.waitForPendingWrites().await() }

    EmulatorTestData.signIn("note-repo-alice")
    val stored =
        db.collection("users")
            .document(aliceUid)
            .collection(NoteRepositoryFirestore.COLLECTION)
            .get(Source.SERVER)
            .await()
    assertEquals(listOf(id), stored.documents.map { it.id })
    assertEquals(0, rejectedWrites.unseen.value)
  }

  @Test
  fun aSecondSendOfTheSameNote_isRefused_andReported(): Unit = runBlocking {
    val note = note(repository.newId(aliceUid))
    repository.send(aliceUid, note)
    db.waitForPendingWrites().await()

    // The screen sends a note once: a second send is an update, which the rules refuse
    repository.send(aliceUid, note.copy(text = "Proud of you"))
    withTimeout(10_000) { rejectedWrites.unseen.first { it == 1 } }

    EmulatorTestData.signIn("note-repo-alice")
    val stored =
        db.collection("users")
            .document(aliceUid)
            .collection(NoteRepositoryFirestore.COLLECTION)
            .document(note.id)
            .get(Source.SERVER)
            .await()
    assertEquals("Thinking of you today", stored.getString("text"))
  }

  @Test
  fun eachNewId_isAnotherNote() {
    val ids = List(3) { repository.newId(aliceUid) }
    assertEquals(3, ids.toSet().size)
    assertTrue(ids.all { it.isNotBlank() && '/' !in it })
  }

  @Test
  fun aNoteTheRulesWouldRefuse_isNotWritten(): Unit = runBlocking {
    val cases =
        listOf(
            note("n", text = " "),
            note("n", text = "a".repeat(Note.MAX_LENGTH + 1)),
            note("a/b"),
        )
    for (invalid in cases) {
      assertThrows(invalid.toString(), IllegalArgumentException::class.java) {
        runBlocking { repository.send(aliceUid, invalid) }
      }
    }
    for (path in listOf("a/b", " ")) {
      assertThrows(path, IllegalArgumentException::class.java) {
        runBlocking { repository.send(path, note("n")) }
      }
    }
  }

  @Test
  fun aNoteTheServerRefuses_isReported(): Unit = runBlocking {
    // dave is not in alice's circle: the write is saved on the phone, then undone
    EmulatorTestData.signIn("note-repo-dave")
    repository.send(aliceUid, note(repository.newId(aliceUid), by = daveUid))

    withTimeout(10_000) { rejectedWrites.unseen.first { it == 1 } }
  }

  @Test
  fun thePatient_readsTheirNotes_live_andSkipsAMalformedOne(): Unit = runBlocking {
    val first = note(repository.newId(aliceUid))
    repository.send(aliceUid, first)
    db.waitForPendingWrites().await()
    // Not as a member writes it (no text, no sender): the sheet must not show it
    EmulatorTestData.replaceRawDocument(
        "users/$aliceUid/${NoteRepositoryFirestore.COLLECTION}",
        "malformed",
        """{"mood": {"stringValue": "tired"}}""",
    )

    EmulatorTestData.signIn("note-repo-alice")
    // On the phone first, so the first read already has it: else it could end before it came
    val stored =
        db.collection("users/$aliceUid/${NoteRepositoryFirestore.COLLECTION}")
            .get(Source.SERVER)
            .await()
    assertEquals(setOf(first.id, "malformed"), stored.documents.map { it.id }.toSet())
    val read = withTimeout(10_000) { repository.observeNotes(aliceUid).first { it.isNotEmpty() } }
    assertEquals(listOf(first.id to first.text), read.map { it.id to it.text })
    assertEquals(carolUid, read.single().senderUid)
    val sentAt = checkNotNull(read.single().sentAt)
    assertTrue(Duration.between(now, sentAt).abs() < Duration.ofMinutes(1))

    // A note sent while the sheet is open shows up
    EmulatorTestData.signIn("note-repo-carol")
    val second = note(repository.newId(aliceUid), text = "Proud of you")
    repository.send(aliceUid, second)
    db.waitForPendingWrites().await()
    EmulatorTestData.signIn("note-repo-alice")
    val both = withTimeout(10_000) { repository.observeNotes(aliceUid).first { it.size == 2 } }
    assertEquals(setOf(first.id, second.id), both.map { it.id }.toSet())
  }

  @Test
  fun thePatientsNotes_showOffline_fromThePhone(): Unit = runBlocking {
    val sent = note(repository.newId(aliceUid))
    repository.send(aliceUid, sent)
    db.waitForPendingWrites().await()
    EmulatorTestData.signIn("note-repo-alice")
    withTimeout(10_000) { repository.observeNotes(aliceUid).first { it.isNotEmpty() } }

    db.disableNetwork().await()
    try {
      val offline = withTimeout(10_000) { repository.observeNotes(aliceUid).first() }
      assertEquals(listOf(sent.id), offline.map { it.id })
    } finally {
      db.enableNetwork().await()
    }
  }

  @Test
  fun aMember_cannotReadThePatientsNotes(): Unit = runBlocking {
    repository.send(aliceUid, note(repository.newId(aliceUid)))
    db.waitForPendingWrites().await()

    // carol, who sent it, is signed in; the phone may first show its own copy, then the server
    // refuses the read
    val error =
        assertThrows(FirebaseFirestoreException::class.java) {
          runBlocking { withTimeout(10_000) { repository.observeNotes(aliceUid).collect {} } }
        }
    assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, error.code)
  }

  @Test
  fun anInvalidPatientUid_failsTheRead() {
    assertThrows(IllegalArgumentException::class.java) {
      runBlocking { repository.observeNotes("a/b").first() }
    }
  }
}
