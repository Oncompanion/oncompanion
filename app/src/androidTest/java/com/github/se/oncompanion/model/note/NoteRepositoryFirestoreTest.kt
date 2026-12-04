// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.note

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryFirestore
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.assertReturnsOffline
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
 * expect, with the server's time and a 7-day expiry, and a note the server refuses is reported.
 * alice is the patient, carol a member, dave someone outside the circle.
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
}
