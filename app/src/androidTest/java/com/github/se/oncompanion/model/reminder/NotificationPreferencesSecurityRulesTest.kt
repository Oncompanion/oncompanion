// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.reminder

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryFirestore
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.allowed
import com.github.se.oncompanion.utils.denied
import com.github.se.oncompanion.utils.forgedTime
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests that firestore.rules let only the patient read and write their notification preferences, as
 * up to four Booleans (three kinds of reminders and the summary card) and the server's time. alice
 * is the patient, carol her caregiver, dave a stranger.
 */
@RunWith(AndroidJUnit4::class)
class NotificationPreferencesSecurityRulesTest {

  private val db
    get() = FirebaseEmulator.firestore

  private lateinit var aliceUid: String
  private lateinit var carolUid: String

  @Before
  fun setUp(): Unit = runBlocking {
    EmulatorTestData.signOut()
    db.enableNetwork().await()
    EmulatorTestData.createUser("prefs-dave")
    carolUid = EmulatorTestData.createUser("prefs-carol")
    aliceUid = EmulatorTestData.createUser("prefs-alice") // alice stays signed in
  }

  @After fun tearDown(): Unit = runBlocking { EmulatorTestData.signOut() }

  private fun preferences(uid: String = aliceUid): DocumentReference =
      db.collection("users")
          .document(uid)
          .collection(NotificationPreferencesRepositoryFirestore.COLLECTION)
          .document(NotificationPreferencesRepositoryFirestore.DOCUMENT)

  /** Valid preferences, with [extra] fields replacing or adding some. */
  private fun valid(extra: Map<String, Any?> = emptyMap()): Map<String, Any?> =
      mapOf(
          "appointments" to true,
          "events" to false,
          "medications" to true,
          "summaryCard" to false,
          "updatedAt" to FieldValue.serverTimestamp(),
      ) + extra

  @Test
  fun patient_savesChangesReadsAndDeletesTheirPreferences(): Unit = runBlocking {
    allowed(preferences().set(valid()))
    allowed(preferences().set(valid(mapOf("events" to true, "medications" to false))))
    // As the app saves a choice: only that one, merged
    for (choice in listOf("events", "summaryCard")) {
      allowed(
          preferences()
              .set(
                  mapOf(choice to true, "updatedAt" to FieldValue.serverTimestamp()),
                  SetOptions.merge(),
              )
      )
    }
    allowed(preferences().get())
    allowed(preferences().delete())
  }

  @Test
  fun aCategory_isMissingUntilFirstChanged(): Unit = runBlocking {
    allowed(preferences().set(valid() - "appointments" - "events" - "summaryCard"))
  }

  @Test
  fun preferences_areBooleans_andTheServersTime(): Unit = runBlocking {
    val cases =
        listOf(
            valid(mapOf("appointments" to "yes")),
            valid(mapOf("events" to 1)),
            valid(mapOf("medications" to null)),
            valid(mapOf("summaryCard" to "off")),
            valid(mapOf("symptoms" to true)),
            valid(mapOf("updatedAt" to forgedTime)),
            valid() - "updatedAt",
        )
    for (data in cases) {
      try {
        denied(preferences().set(data))
      } catch (e: Throwable) {
        throw AssertionError("Not denied: $data", e)
      }
    }
  }

  @Test
  fun onlyThisDocument_isAllowed(): Unit = runBlocking {
    denied(
        db.collection("users")
            .document(aliceUid)
            .collection(NotificationPreferencesRepositoryFirestore.COLLECTION)
            .document("other")
            .set(valid())
    )
  }

  @Test
  fun caregiver_stranger_orSignedOut_cantReadOrWrite(): Unit = runBlocking {
    allowed(preferences().set(valid()))
    // Even a caregiver who sees everything the patient shares
    EmulatorTestData.replaceRawDocument(
        "users/$aliceUid/${CareCircleRepositoryFirestore.COLLECTION}",
        carolUid,
        """{"firstName": {"stringValue": "Carol"},
            "relationship": {"stringValue": "SISTER"},
            "permissions": {"arrayValue": {"values": [{"stringValue": "PLANNING"},
                {"stringValue": "PRESCRIPTIONS"}]}},
            "inviteCode": {"stringValue": "ABCDEFGHJK"}}""",
    )
    for (user in listOf("prefs-carol", "prefs-dave", null)) {
      if (user == null) EmulatorTestData.signOutAndWaitForFirestore(aliceUid)
      else EmulatorTestData.signIn(user)
      denied(preferences().get())
      denied(preferences().set(valid()))
      denied(preferences().delete())
    }
  }
}
