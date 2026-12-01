// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.carecircle

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.allowed
import com.github.se.oncompanion.utils.denied
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.Source
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests firestore.rules for /users/{uid}/lastOpened/{patientUid} through the client SDK: only the
 * caregiver reads and writes theirs, a time only moves forward, and never past the server's.
 */
@RunWith(AndroidJUnit4::class)
class LastOpenedSecurityRulesTest {

  private val db
    get() = FirebaseEmulator.firestore

  private lateinit var samUid: String

  private val earlier = Timestamp(Instant.now().minus(Duration.ofHours(2)).epochSecond, 0)
  private val later = Timestamp(Instant.now().minus(Duration.ofHours(1)).epochSecond, 0)

  @Before
  fun setUp(): Unit = runBlocking {
    EmulatorTestData.signOut()
    db.enableNetwork().await()
    EmulatorTestData.createUser("mallory")
    samUid = EmulatorTestData.createUser("sam") // sam stays signed in
  }

  @After
  fun tearDown() {
    FirebaseEmulator.auth.signOut()
  }

  private fun annesDay(uid: String = samUid): DocumentReference =
      db.collection("users").document(uid).collection("lastOpened").document("anne-uid")

  @Test
  fun theCaregiverMarksADay_movesItForward_andReadsIt(): Unit = runBlocking {
    allowed(annesDay().set(mapOf("at" to earlier)))
    allowed(annesDay().set(mapOf("at" to later)))
    assertEquals(later, allowed(annesDay().get(Source.SERVER)).getTimestamp("at"))
    assertEquals(1, allowed(annesDay().parent.get(Source.SERVER)).size())
  }

  @Test
  fun aTimeNeverMovesBack_norStaysTheSame(): Unit = runBlocking {
    allowed(annesDay().set(mapOf("at" to later)))
    denied(annesDay().set(mapOf("at" to earlier)), "moving it back")
    denied(annesDay().set(mapOf("at" to later)), "writing the same time")
  }

  @Test
  fun onlyATimeTheServerHasReached_isAccepted(): Unit = runBlocking {
    val future = Timestamp(Instant.now().plus(Duration.ofHours(1)).epochSecond, 0)
    val invalid =
        listOf(
            mapOf("at" to future),
            mapOf("at" to "yesterday"),
            mapOf("at" to earlier, "patientFirstName" to "Anne"),
            emptyMap(),
        )
    for (data in invalid) denied(annesDay().set(data), "writing $data")
  }

  @Test
  fun nobodyElseReadsOrWritesThem(): Unit = runBlocking {
    allowed(annesDay().set(mapOf("at" to earlier)))
    EmulatorTestData.signIn("mallory")
    denied(annesDay().get(Source.SERVER), "reading sam's day")
    denied(annesDay().parent.get(Source.SERVER), "listing sam's days")
    denied(annesDay().set(mapOf("at" to later)), "writing sam's day")
    EmulatorTestData.signOut()
    denied(annesDay().get(Source.SERVER), "reading it signed out")
    denied(annesDay().set(mapOf("at" to later)), "writing it signed out")
  }

  @Test
  fun theAppDeletesNoMark(): Unit = runBlocking {
    allowed(annesDay().set(mapOf("at" to earlier)))
    denied(annesDay().delete(), "deleting it")
  }
}
