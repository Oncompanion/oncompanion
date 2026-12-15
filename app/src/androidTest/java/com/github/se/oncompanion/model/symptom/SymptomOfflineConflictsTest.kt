// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.symptom

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.assertReturnsWithoutServer
import com.google.firebase.firestore.Source
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * What happens to a symptom changed offline on this phone while another phone changed it too, as
 * `docs/architecture.md` ("Offline changes and sync") describes it. The other phone is a write that
 * reaches the server first, through the emulator's REST API.
 */
@RunWith(AndroidJUnit4::class)
class SymptomOfflineConflictsTest {
  private lateinit var repository: SymptomRepositoryFirestore
  private lateinit var rejectedWrites: RejectedWrites
  private lateinit var aliceUid: String

  private val db
    get() = FirebaseEmulator.firestore

  @Before
  fun setUp(): Unit = runBlocking {
    EmulatorTestData.signOut()
    db.enableNetwork().await()
    aliceUid = EmulatorTestData.createUser("conflicts-alice")
    rejectedWrites = RejectedWrites()
    repository = SymptomRepositoryFirestore(db, rejectedWrites)
  }

  @After
  fun tearDown(): Unit = runBlocking {
    db.enableNetwork().await()
    FirebaseEmulator.auth.signOut()
  }

  private fun path(id: String) = "users/$aliceUid/${SymptomRepositoryFirestore.COLLECTION}/$id"

  /** A fatigue at 08:00 noted "Tired", saved and on the server. */
  private suspend fun savedFatigue(): SymptomEntry {
    val id =
        repository.addSymptom(
            aliceUid,
            SymptomEntry(
                types = listOf(SymptomType.FATIGUE),
                occurredAt = Instant.parse("2026-10-05T08:00:00Z"),
                notes = "Tired",
            ),
        )
    withTimeout(10_000) { db.waitForPendingWrites().await() }
    return withTimeout(10_000) { repository.observeSymptom(aliceUid, id).first { it != null } }!!
  }

  /** What this phone shows of [id], read from its cache. */
  private suspend fun cached(id: String) =
      withTimeout(10_000) { repository.observeSymptom(aliceUid, id).first() }

  /**
   * Runs [offline] with this phone's network off, checks with [onThisPhone] that the phone already
   * shows the change, then runs [elsewhere] on the server before the network is back.
   */
  private suspend fun whileOffline(
      offline: suspend () -> Unit,
      onThisPhone: suspend () -> Unit,
      elsewhere: suspend () -> Unit,
  ) {
    db.disableNetwork().await()
    try {
      assertReturnsWithoutServer("the offline change") { offline() }
      onThisPhone()
      elsewhere()
    } finally {
      db.enableNetwork().await()
    }
    withTimeout(10_000) { db.waitForPendingWrites().await() }
  }

  @Test
  fun twoEditsOfDifferentFields_theLastToSyncWinsForBoth(): Unit = runBlocking {
    val fatigue = savedFatigue()

    whileOffline(
        offline = {
          repository.updateSymptom(aliceUid, fatigue.copy(notes = "Tired after a walk"))
        },
        onThisPhone = { assertEquals("Tired after a walk", cached(fatigue.id)?.notes) },
        // The other phone only corrected the time, and synced first
        elsewhere = {
          EmulatorTestData.updateRawFields(
              path(fatigue.id),
              """{"occurredAt": {"timestampValue": "2026-10-05T09:30:00Z"}}""",
              SymptomRepositoryFirestore.FIELD_OCCURRED_AT,
          )
        },
    )

    // An edit sends every editable field: this phone's 08:00 replaced the other phone's 09:30
    val server = withTimeout(10_000) { db.document(path(fatigue.id)).get(Source.SERVER).await() }
    assertEquals("Tired after a walk", server.getString(SymptomRepositoryFirestore.FIELD_NOTES))
    assertEquals(
        fatigue.occurredAt,
        server.getTimestamp(SymptomRepositoryFirestore.FIELD_OCCURRED_AT)!!.toInstant(),
    )
    assertEquals(0, rejectedWrites.unseen.value)
  }

  @Test
  fun anEditOfAnEntryDeletedElsewhere_isUndone_andReportsOneRejection(): Unit = runBlocking {
    val fatigue = savedFatigue()

    whileOffline(
        offline = {
          repository.updateSymptom(aliceUid, fatigue.copy(notes = "Tired after a walk"))
        },
        onThisPhone = { assertEquals("Tired after a walk", cached(fatigue.id)?.notes) },
        elsewhere = { EmulatorTestData.deleteRawDocument(path(fatigue.id)) },
    )

    withTimeout(10_000) { rejectedWrites.unseen.first { it == 1 } }
    withTimeout(10_000) { repository.observeSymptom(aliceUid, fatigue.id).first { it == null } }
    assertFalse(db.document(path(fatigue.id)).get(Source.SERVER).await().exists())
  }

  @Test
  fun aDeleteThatSyncsAfterAnEditElsewhere_removesTheEntry(): Unit = runBlocking {
    val fatigue = savedFatigue()

    whileOffline(
        offline = { repository.deleteSymptom(aliceUid, fatigue.id, null) },
        onThisPhone = { assertNull(cached(fatigue.id)) },
        elsewhere = {
          EmulatorTestData.updateRawFields(
              path(fatigue.id),
              """{"notes": {"stringValue": "Edited on the other phone"}}""",
              SymptomRepositoryFirestore.FIELD_NOTES,
          )
        },
    )

    assertFalse(db.document(path(fatigue.id)).get(Source.SERVER).await().exists())
    assertEquals(0, rejectedWrites.unseen.value)
  }
}
