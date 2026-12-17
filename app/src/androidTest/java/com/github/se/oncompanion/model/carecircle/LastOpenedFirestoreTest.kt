// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.carecircle

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.google.firebase.firestore.Source
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Tests [LastOpenedFirestore] on the Firestore emulator, as the caregiver's phones use it. */
@RunWith(AndroidJUnit4::class)
class LastOpenedFirestoreTest {

  private val db
    get() = FirebaseEmulator.firestore

  private lateinit var samUid: String

  // Times the server has reached, at the precision Firestore keeps
  private val now = Instant.now().truncatedTo(ChronoUnit.MILLIS)

  private fun minutesAgo(minutes: Long) = now.minus(Duration.ofMinutes(minutes))

  @Before
  fun setUp(): Unit = runBlocking {
    EmulatorTestData.signOut()
    db.enableNetwork().await()
    EmulatorTestData.createUser("lea")
    samUid = EmulatorTestData.createUser("sam") // sam stays signed in
  }

  @After
  fun tearDown(): Unit = runBlocking {
    db.enableNetwork().await()
    FirebaseEmulator.auth.signOut()
  }

  /** What [store] says for [caregiverUid] once it says [expected], or fails after 10 s. */
  private suspend fun LastOpened.awaitDays(
      caregiverUid: String,
      expected: Map<String, Instant>,
  ): Map<String, Instant> =
      withTimeout(10.seconds) { observe(caregiverUid).first { it == expected } }

  /** The time the server holds for Sam and [patientUid], or null. */
  private suspend fun onTheServer(patientUid: String): Instant? =
      db.collection("users")
          .document(samUid)
          .collection("lastOpened")
          .document(patientUid)
          .get(Source.SERVER)
          .await()
          .getTimestamp("at")
          ?.toInstant()

  @Test
  fun aMarkReachesEveryPhone_ofThatCaregiverOnly(): Unit = runBlocking {
    LastOpenedFirestore(db).apply {
      markOpened(samUid, "anne", minutesAgo(20))
      markOpened(samUid, "paul", minutesAgo(10))
    }
    assertEquals(minutesAgo(10), withTimeout(10.seconds) { awaitServer("paul") })

    // A store that never marked anything, as on another phone, reads both
    LastOpenedFirestore(db)
        .awaitDays(samUid, mapOf("anne" to minutesAgo(20), "paul" to minutesAgo(10)))

    // The next account on the same phone has none of them
    EmulatorTestData.signIn("lea")
    val leaUid = FirebaseEmulator.auth.currentUser!!.uid
    LastOpenedFirestore(db).awaitDays(leaUid, emptyMap())
  }

  @Test
  fun offline_aMarkShowsAtOnce_andSyncsWhenTheConnectionReturns(): Unit = runBlocking {
    db.disableNetwork().await()
    val store = LastOpenedFirestore(db)
    store.markOpened(samUid, "anne", minutesAgo(5))
    // With no server to refuse it, the phone itself never moves a time back
    store.markOpened(samUid, "anne", minutesAgo(15))
    store.awaitDays(samUid, mapOf("anne" to minutesAgo(5)))

    db.enableNetwork().await()
    assertEquals(minutesAgo(5), withTimeout(10.seconds) { awaitServer("anne") })
  }

  @Test
  fun anEarlierTime_neverReplacesALaterOne_evenFromAPhoneThatDidntKnowIt(): Unit = runBlocking {
    val store = LastOpenedFirestore(db)
    store.markOpened(samUid, "anne", minutesAgo(10))
    store.markOpened(samUid, "anne", minutesAgo(20))
    store.awaitDays(samUid, mapOf("anne" to minutesAgo(10)))
    assertEquals(minutesAgo(10), withTimeout(10.seconds) { awaitServer("anne") })

    // A phone that never read Anne's time sends an earlier one: the server refuses it, and the
    // phone comes back to the server's time
    val otherPhone = LastOpenedFirestore(db)
    otherPhone.markOpened(samUid, "anne", minutesAgo(30))
    otherPhone.awaitDays(samUid, mapOf("anne" to minutesAgo(10)))
    assertEquals(minutesAgo(10), onTheServer("anne"))

    store.markOpened(samUid, "anne", minutesAgo(1))
    assertEquals(minutesAgo(1), withTimeout(10.seconds) { awaitServer("anne", minutesAgo(1)) })
  }

  @Test
  fun whileSigningOut_aMarkIsDropped_withoutFailing(): Unit = runBlocking {
    val store = LastOpenedFirestore(db)
    SessionAccess.block()
    try {
      store.markOpened(samUid, "anne", minutesAgo(5))
    } finally {
      SessionAccess.reopen()
    }
    // Nothing was sent, and the store didn't keep it as known: the next mark is still sent
    assertEquals(null, onTheServer("anne"))
    store.markOpened(samUid, "anne", minutesAgo(5))
    assertEquals(minutesAgo(5), withTimeout(10.seconds) { awaitServer("anne") })
  }

  @Test
  fun forgettingProcessMemoryNeverDeletesTheServerRecord(): Unit = runBlocking {
    for (owner in listOf(samUid, null)) {
      val store = LastOpenedFirestore(db)
      store.markOpened(samUid, "anne", minutesAgo(5))
      assertEquals(minutesAgo(5), withTimeout(10.seconds) { awaitServer("anne", minutesAgo(5)) })
      store.clear(owner)
      assertEquals(minutesAgo(5), onTheServer("anne"))
      db.disableNetwork().await()
      // An older local mark would be suppressed if the process cache still remembered the patient.
      store.markOpened(samUid, "anne", minutesAgo(10))
      store.awaitDays(samUid, mapOf("anne" to minutesAgo(10)))
      db.enableNetwork().await()
      // Rules restore the newer server value, proving cleanup changed only process memory.
      store.awaitDays(samUid, mapOf("anne" to minutesAgo(5)))
      assertEquals(minutesAgo(5), onTheServer("anne"))
    }
  }

  /** Waits for the server to hold a time for [patientUid] (or [expected] when given). */
  private suspend fun awaitServer(patientUid: String, expected: Instant? = null): Instant {
    while (true) {
      val at = onTheServer(patientUid)
      if (at != null && (expected == null || at == expected)) return at
    }
  }
}
