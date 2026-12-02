// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.reminder

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.carecircle.joined
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.allowed
import com.github.se.oncompanion.utils.denied
import com.google.firebase.firestore.Source
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests that firestore.rules let a caregiver change only their own reminder choices in a circle
 * they joined, and that the patient's removal takes them away. alice is the patient, carol her
 * caregiver, dave a stranger.
 */
@RunWith(AndroidJUnit4::class)
class CaregiverNotificationPreferencesSecurityRulesTest {

  private val db
    get() = FirebaseEmulator.firestore

  private lateinit var aliceUid: String
  private lateinit var carolUid: String

  @Before
  fun setUp(): Unit = runBlocking {
    EmulatorTestData.signOut()
    db.enableNetwork().await()
    EmulatorTestData.createUser("caregiver-prefs-dave")
    aliceUid = EmulatorTestData.createUser("caregiver-prefs-alice")
    carolUid = EmulatorTestData.createUser("caregiver-prefs-carol") // carol stays signed in
    // As redeeming alice's invite left it
    EmulatorTestData.replaceRawDocument(
        "users/$carolUid/patients",
        aliceUid,
        """{"patientFirstName": {"stringValue": "Alice"},
            "inviteCode": {"stringValue": "ABCDEFGHJK"},
            "joinedAt": {"timestampValue": "2030-01-01T12:00:00Z"}}""",
    )
  }

  @After fun tearDown(): Unit = runBlocking { EmulatorTestData.signOut() }

  @Test
  fun caregiver_changesTheirOwnReminderChoices_oneByOneOrTogether(): Unit = runBlocking {
    allowed(db.joined(carolUid, aliceUid).update("remindEvents", false))
    allowed(
        db.joined(carolUid, aliceUid)
            .update(mapOf("remindAppointments" to true, "remindMedications" to false))
    )
    val saved = allowed(db.joined(carolUid, aliceUid).get(Source.SERVER))
    assertEquals(false, saved.getBoolean("remindEvents"))
    assertEquals("Alice", saved.getString("patientFirstName"))
  }

  @Test
  fun choices_areBooleans_andNothingElseOfTheCircleChanges(): Unit = runBlocking {
    val cases =
        listOf<Map<String, Any?>>(
            mapOf("remindEvents" to "no"),
            mapOf("remindAppointments" to 1),
            mapOf("remindMedications" to null),
            mapOf("remindSymptoms" to false),
            mapOf("patientFirstName" to "Mallory"),
            mapOf("inviteCode" to "ZZZZZZZZZZ"),
            mapOf("remindEvents" to false, "joinedAt" to null),
        )
    for (data in cases) {
      try {
        denied(db.joined(carolUid, aliceUid).update(data))
      } catch (e: Throwable) {
        throw AssertionError("Not denied: $data", e)
      }
    }
  }

  @Test
  fun thePatient_aStranger_orSignedOut_cantChangeThem(): Unit = runBlocking {
    for (user in listOf("caregiver-prefs-alice", "caregiver-prefs-dave", null)) {
      if (user == null) EmulatorTestData.signOutAndWaitForFirestore(carolUid)
      else EmulatorTestData.signIn(user)
      denied(db.joined(carolUid, aliceUid).update("remindEvents", false))
    }
  }

  @Test
  fun thePatientRemovingTheCaregiver_deletesTheirChoices(): Unit = runBlocking {
    allowed(db.joined(carolUid, aliceUid).update("remindMedications", false))
    EmulatorTestData.signIn("caregiver-prefs-alice")
    allowed(db.joined(carolUid, aliceUid).delete())
    EmulatorTestData.signIn("caregiver-prefs-carol")
    assertFalse(allowed(db.joined(carolUid, aliceUid).get(Source.SERVER)).exists())
    // An update can't bring them back
    denied(db.joined(carolUid, aliceUid).update("remindMedications", true))
  }
}
