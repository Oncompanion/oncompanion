// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.user

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.allowed
import com.github.se.oncompanion.utils.denied
import com.github.se.oncompanion.utils.forgedTime
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import java.util.Date
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Tests firestore.rules for /users/{uid} through the client SDK against the emulator. */
@RunWith(AndroidJUnit4::class)
class UserProfileSecurityRulesTest {

  private val db
    get() = FirebaseEmulator.firestore

  private lateinit var aliceUid: String
  private lateinit var bobUid: String

  @Before
  fun setUp(): Unit = runBlocking {
    EmulatorTestData.signOut()
    db.enableNetwork().await()
    bobUid = EmulatorTestData.createUser("bob")
    aliceUid = EmulatorTestData.createUser("alice") // alice stays signed in
  }

  @After
  fun tearDown() {
    FirebaseEmulator.auth.signOut()
  }

  private fun userDoc(uid: String): DocumentReference = db.collection("users").document(uid)

  private fun validProfile(): MutableMap<String, Any?> =
      mutableMapOf(
          "role" to "PATIENT",
          "firstName" to "Alice",
          "familyName" to "Martin",
          "cancerType" to "Breast cancer",
          "createdAt" to FieldValue.serverTimestamp(),
      )

  private suspend fun createAliceProfile() {
    allowed(userDoc(aliceUid).set(validProfile()))
  }

  // ---- read / delete ----

  @Test
  fun ownerCanCreateReadAndDelete(): Unit = runBlocking {
    createAliceProfile()
    val snapshot = allowed(userDoc(aliceUid).get())
    assertTrue(snapshot.exists())
    allowed(userDoc(aliceUid).delete())
  }

  @Test
  fun ownerCanCreateWithOnlyRequiredFields(): Unit = runBlocking {
    allowed(
        userDoc(aliceUid)
            .set(
                mapOf(
                    "role" to "CAREGIVER",
                    "firstName" to "Al",
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            )
    )
  }

  @Test
  fun ownerCanCreateWithNullOptionals(): Unit = runBlocking {
    allowed(
        userDoc(aliceUid)
            .set(
                validProfile().apply {
                  put("familyName", null)
                  put("cancerType", null)
                }
            )
    )
  }

  @Test
  fun ownerCanCreateWithMaxLengths(): Unit = runBlocking {
    allowed(
        userDoc(aliceUid)
            .set(
                validProfile().apply {
                  put("firstName", "a".repeat(50))
                  put("familyName", "b".repeat(50))
                  put("cancerType", "c".repeat(100))
                }
            )
    )
  }

  @Test
  fun otherUserCannotReadProfile(): Unit = runBlocking {
    createAliceProfile()
    EmulatorTestData.signIn("bob")
    denied(userDoc(aliceUid).get(Source.SERVER))
  }

  @Test
  fun signedOutCannotReadProfile(): Unit = runBlocking {
    createAliceProfile()
    EmulatorTestData.signOutAndWaitForFirestore(aliceUid)
    denied(userDoc(aliceUid).get(Source.SERVER))
  }

  @Test
  fun otherUserCannotDeleteProfile(): Unit = runBlocking {
    createAliceProfile()
    EmulatorTestData.signIn("bob")
    denied(userDoc(aliceUid).delete())
  }

  // ---- create ----

  @Test
  fun otherUserCannotCreateProfile(): Unit = runBlocking {
    denied(userDoc(bobUid).set(validProfile()))
  }

  @Test
  fun signedOutCannotCreateProfile(): Unit = runBlocking {
    EmulatorTestData.signOutAndWaitForFirestore(aliceUid)
    denied(userDoc(aliceUid).set(validProfile()))
  }

  @Test
  fun createWithExtraFieldIsDenied(): Unit = runBlocking {
    denied(userDoc(aliceUid).set(validProfile().apply { put("isAdmin", true) }))
  }

  @Test
  fun createWithoutFirstNameIsDenied(): Unit = runBlocking {
    denied(userDoc(aliceUid).set(validProfile().apply { remove("firstName") }))
  }

  @Test
  fun createWithoutRoleIsDenied(): Unit = runBlocking {
    denied(userDoc(aliceUid).set(validProfile().apply { remove("role") }))
  }

  @Test
  fun createWithoutCreatedAtIsDenied(): Unit = runBlocking {
    denied(userDoc(aliceUid).set(validProfile().apply { remove("createdAt") }))
  }

  @Test
  fun createWithBlankFirstNameIsDenied(): Unit = runBlocking {
    denied(userDoc(aliceUid).set(validProfile().apply { put("firstName", "   ") }))
  }

  @Test
  fun createWithNonStringFirstNameIsDenied(): Unit = runBlocking {
    denied(userDoc(aliceUid).set(validProfile().apply { put("firstName", 42) }))
  }

  @Test
  fun createWithTooLongFirstNameIsDenied(): Unit = runBlocking {
    denied(userDoc(aliceUid).set(validProfile().apply { put("firstName", "a".repeat(51)) }))
  }

  @Test
  fun createWithTooLongFamilyNameIsDenied(): Unit = runBlocking {
    denied(userDoc(aliceUid).set(validProfile().apply { put("familyName", "b".repeat(51)) }))
  }

  @Test
  fun createWithTooLongCancerTypeIsDenied(): Unit = runBlocking {
    denied(userDoc(aliceUid).set(validProfile().apply { put("cancerType", "c".repeat(101)) }))
  }

  @Test
  fun createWithInvalidRoleIsDenied(): Unit = runBlocking {
    denied(userDoc(aliceUid).set(validProfile().apply { put("role", "ADMIN") }))
  }

  @Test
  fun createWithClientChosenCreatedAtIsDenied(): Unit = runBlocking {
    denied(userDoc(aliceUid).set(validProfile().apply { put("createdAt", forgedTime) }))
  }

  // ---- update ----

  @Test
  fun ownerCanUpdateFields(): Unit = runBlocking {
    createAliceProfile()
    allowed(
        userDoc(aliceUid)
            .update(
                mapOf(
                    "firstName" to "Alicia",
                    "familyName" to null,
                    "cancerType" to "Lymphoma",
                )
            )
    )
    val stored = allowed(userDoc(aliceUid).get(Source.SERVER))
    assertEquals("Alicia", stored.getString("firstName"))
    assertEquals("PATIENT", stored.getString("role"))
  }

  @Test
  fun ownerUpdateKeepingSameRoleIsAllowed(): Unit = runBlocking {
    createAliceProfile()
    allowed(userDoc(aliceUid).update(mapOf("role" to "PATIENT", "firstName" to "Alicia")))
  }

  @Test
  fun ownerUpdateChangingRoleFromPatientToCaregiverIsDenied(): Unit = runBlocking {
    createAliceProfile()
    denied(userDoc(aliceUid).update("role", "CAREGIVER"))
    denied(userDoc(aliceUid).update(mapOf("role" to "CAREGIVER", "firstName" to "Alicia")))
    assertEquals("PATIENT", allowed(userDoc(aliceUid).get(Source.SERVER)).getString("role"))
  }

  @Test
  fun ownerUpdateChangingRoleFromCaregiverToPatientIsDenied(): Unit = runBlocking {
    allowed(
        userDoc(aliceUid)
            .set(
                validProfile().apply {
                  put("role", "CAREGIVER")
                  remove("cancerType")
                }
            )
    )
    denied(userDoc(aliceUid).update("role", "PATIENT"))
    assertEquals("CAREGIVER", allowed(userDoc(aliceUid).get(Source.SERVER)).getString("role"))
  }

  @Test
  fun ownerUpdateRemovingRoleIsDenied(): Unit = runBlocking {
    createAliceProfile()
    denied(userDoc(aliceUid).update("role", FieldValue.delete()))
  }

  @Test
  fun ownerOverwriteWithDifferentRoleIsDenied(): Unit = runBlocking {
    createAliceProfile()
    val createdAt = allowed(userDoc(aliceUid).get(Source.SERVER)).getTimestamp("createdAt")
    denied(
        userDoc(aliceUid)
            .set(
                validProfile().apply {
                  put("role", "CAREGIVER")
                  put("createdAt", createdAt)
                }
            )
    )
  }

  // ---- a caregiver's cancer type ----

  @Test
  fun caregiverCannotSetACancerType(): Unit = runBlocking {
    val caregiver = validProfile().apply { put("role", "CAREGIVER") }
    denied(userDoc(aliceUid).set(caregiver))
    allowed(userDoc(aliceUid).set(caregiver.apply { put("cancerType", null) }))
    for (cancerType in listOf("Lymphoma", "")) {
      denied(userDoc(aliceUid).update("cancerType", cancerType))
    }
    allowed(userDoc(aliceUid).update(mapOf("firstName" to "Alicia", "cancerType" to null)))
    assertEquals(null, allowed(userDoc(aliceUid).get(Source.SERVER)).getString("cancerType"))
  }

  @Test
  fun caregiverKeepsACancerTypeAlreadyStoredButCannotChangeIt(): Unit = runBlocking {
    EmulatorTestData.createRawDocument(
        "users",
        aliceUid,
        """{"role":{"stringValue":"CAREGIVER"},"firstName":{"stringValue":"Alice"},
        "cancerType":{"stringValue":"Stored"},"createdAt":{"timestampValue":"2026-01-01T00:00:00Z"}}""",
    )
    allowed(userDoc(aliceUid).update(mapOf("firstName" to "Alicia", "cancerType" to "Stored")))
    for (cancerType in listOf("Lymphoma", null)) {
      denied(userDoc(aliceUid).update("cancerType", cancerType))
    }
    val stored = allowed(userDoc(aliceUid).get(Source.SERVER))
    assertEquals("Alicia", stored.getString("firstName"))
    assertEquals("Stored", stored.getString("cancerType"))
  }

  @Test
  fun updateChangingCreatedAtIsDenied(): Unit = runBlocking {
    createAliceProfile()
    denied(userDoc(aliceUid).update("createdAt", Timestamp(0, 0)))
  }

  @Test
  fun updateResettingCreatedAtToServerTimeIsDenied(): Unit = runBlocking {
    createAliceProfile()
    denied(userDoc(aliceUid).update("createdAt", FieldValue.serverTimestamp()))
  }

  @Test
  fun updateWithInvalidDataIsDenied(): Unit = runBlocking {
    createAliceProfile()
    denied(userDoc(aliceUid).update("role", "ADMIN"))
    denied(userDoc(aliceUid).update("firstName", ""))
    denied(userDoc(aliceUid).update("firstName", "a".repeat(51)))
    denied(userDoc(aliceUid).update("cancerType", "c".repeat(101)))
    denied(userDoc(aliceUid).set(mapOf("isAdmin" to true), SetOptions.merge()))
    denied(userDoc(aliceUid).update("firstName", FieldValue.delete()))
  }

  @Test
  fun otherUserCannotUpdateProfile(): Unit = runBlocking {
    createAliceProfile()
    EmulatorTestData.signIn("bob")
    denied(userDoc(aliceUid).update("firstName", "Hacked"))
  }

  // ---- subcollections and other paths ----

  @Test
  fun ownerCannotWriteOrReadAnUnmatchedSubcollection(): Unit = runBlocking {
    // No catch-all rule: a collection under the user without its own `match` is denied
    val doc = userDoc(aliceUid).collection("drafts").document("s1")
    denied(doc.set(mapOf("text" to "Ask about fatigue")))
    denied(doc.get(Source.SERVER))
    denied(userDoc(aliceUid).collection("drafts").get(Source.SERVER))
  }

  @Test
  fun randomTopLevelCollectionIsDenied(): Unit = runBlocking {
    denied(db.collection("random").document("doc").set(mapOf("a" to 1)))
    denied(db.collection("random").document("doc").get(Source.SERVER))
  }

  /** Optional hospital supports missing, null, empty and bounded names on creation. */
  @Test
  fun optionalHospitalCreateRepresentationsAreAllowed(): Unit = runBlocking {
    for (value in
        listOf(null, "", "Manual hospital", "h".repeat(UserProfile.MAX_HOSPITAL_LENGTH))) {
      allowed(userDoc(aliceUid).set(validProfile().apply { put("hospital", value) }))
      assertEquals(value, allowed(userDoc(aliceUid).get(Source.SERVER)).get("hospital"))
      allowed(userDoc(aliceUid).delete())
    }
    // Missing hospital is still allowed, including on a new profile.
    createAliceProfile()
    allowed(userDoc(aliceUid).update("firstName", "Legacy saved"))
  }

  /** Hospital names can be added, edited, cleared to null or removed from a legacy profile. */
  @Test
  fun optionalHospitalUpdatesAreAllowed(): Unit = runBlocking {
    createAliceProfile()
    val createdAt = allowed(userDoc(aliceUid).get(Source.SERVER)).getTimestamp("createdAt")
    for (value in listOf("Hospital", "Changed hospital", "h".repeat(100), "", null)) {
      allowed(userDoc(aliceUid).update(mapOf("hospital" to value)))
      val stored = allowed(userDoc(aliceUid).get(Source.SERVER))
      assertEquals(value, stored.get("hospital"))
      assertEquals("PATIENT", stored.getString("role"))
      assertEquals(createdAt, stored.getTimestamp("createdAt"))
    }
    allowed(userDoc(aliceUid).update("hospital", FieldValue.delete()))
    allowed(userDoc(aliceUid).update("firstName", "Legacy saved again"))
  }

  /** Extra-long hospital names and incorrect types are denied on creates and updates. */
  @Test
  fun hospitalLengthAndTypeValidationAreEnforced(): Unit = runBlocking {
    val invalids =
        listOf<Any>(
            "h".repeat(UserProfile.MAX_HOSPITAL_LENGTH + 1),
            42,
            true,
            listOf("Hospital"),
            mapOf("name" to "Hospital"),
        )
    for (invalid in invalids) {
      denied(userDoc(aliceUid).set(validProfile().apply { put("hospital", invalid) }))
    }
    createAliceProfile()
    for (invalid in invalids) denied(userDoc(aliceUid).update("hospital", invalid))
  }

  /**
   * Accepting optional hospital never grants access to another user or changes protected fields.
   */
  @Test
  fun hospitalCannotBypassOwnershipOrImmutableFields(): Unit = runBlocking {
    createAliceProfile()
    denied(userDoc(aliceUid).update(mapOf("hospital" to "Hospital", "role" to "CAREGIVER")))
    denied(
        userDoc(aliceUid).update(mapOf("hospital" to "Hospital", "createdAt" to Timestamp(0, 0)))
    )
    EmulatorTestData.signIn("bob")
    denied(userDoc(aliceUid).update("hospital", "Other user's hospital"))
    denied(userDoc(aliceUid).get(Source.SERVER))
    EmulatorTestData.signOutAndWaitForFirestore(aliceUid)
    denied(userDoc(aliceUid).update("hospital", "Signed out hospital"))
  }

  // ---- date of birth ----

  /**
   * A day in the past, today in the zone furthest ahead (its Zurich midnight up to 13 hours from
   * now), null or no date of birth at all are accepted.
   */
  @Test
  fun optionalDateOfBirthInThePastIsAllowedOnCreateAndUpdate(): Unit = runBlocking {
    val valids =
        listOf(
            Timestamp(Date(0)),
            Timestamp(Date(System.currentTimeMillis() - 60_000)),
            Timestamp(Date(System.currentTimeMillis() + 13 * HOUR)),
            null,
        )
    for (value in valids) {
      allowed(userDoc(aliceUid).set(validProfile().apply { put("dateOfBirth", value) }))
      allowed(userDoc(aliceUid).delete())
    }
    // Absent on create, then set, changed, cleared and removed on update
    createAliceProfile()
    for (value in valids) allowed(userDoc(aliceUid).update("dateOfBirth", value))
    allowed(userDoc(aliceUid).update("dateOfBirth", FieldValue.delete()))
    allowed(userDoc(aliceUid).update("firstName", "No date of birth"))
  }

  /**
   * A date of birth later than 14 hours from now (a day not started anywhere yet) or of another
   * type is refused on create and update.
   */
  @Test
  fun futureOrWronglyTypedDateOfBirthIsDenied(): Unit = runBlocking {
    val invalids =
        listOf<Any>(
            Timestamp(Date(System.currentTimeMillis() + 15 * HOUR)),
            Timestamp(Date(System.currentTimeMillis() + 365 * 24 * HOUR)),
            "1980-03-31",
            19800331,
            true,
            mapOf("year" to 1980),
        )
    for (invalid in invalids) {
      denied(userDoc(aliceUid).set(validProfile().apply { put("dateOfBirth", invalid) }))
    }
    createAliceProfile()
    for (invalid in invalids) denied(userDoc(aliceUid).update("dateOfBirth", invalid))
  }

  private companion object {
    const val HOUR = 60 * 60_000L
  }
}
