// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.carecircle

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.model.user.UserProfile
import com.github.se.oncompanion.model.user.UserProfileRepositoryFirestore
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.allowed
import com.github.se.oncompanion.utils.assertReturnsOffline
import com.github.se.oncompanion.utils.denied
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Source
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests that a patient's new first name reaches their caregivers and invitations, offline included,
 * and that firestore.rules let the patient change nothing else in a caregiver's data. alice is the
 * patient, carol her caregiver, dave another patient.
 */
@RunWith(AndroidJUnit4::class)
class PatientFirstNameTest {

  private val db
    get() = FirebaseEmulator.firestore

  private lateinit var aliceUid: String
  private lateinit var carolUid: String

  /** carol's link to alice, the document under test. */
  private val link: DocumentReference
    get() = db.joined(carolUid, aliceUid)

  @Before
  fun setUp(): Unit = runBlocking {
    EmulatorTestData.signOut()
    db.enableNetwork().await()
    EmulatorTestData.createUser(DAVE)
    EmulatorTestData.createProfile("PATIENT", "Dave")
    carolUid = EmulatorTestData.createUser(CAROL)
    aliceUid = EmulatorTestData.createUser(ALICE) // alice stays signed in
    EmulatorTestData.createProfile("PATIENT", "Alice")
    // As redeeming alice's invite left it, when her profile said "Alix"
    EmulatorTestData.createRawDocument(
        "users/$carolUid/patients",
        aliceUid,
        """{"patientFirstName": {"stringValue": "Alix"},
            "inviteCode": {"stringValue": "ABCDEFGHJK"},
            "joinedAt": {"timestampValue": "2030-01-01T12:00:00Z"},
            "remindEvents": {"booleanValue": false}}""",
    )
  }

  @After
  fun tearDown(): Unit = runBlocking {
    db.enableNetwork().await()
    EmulatorTestData.signOut()
  }

  /** The fields of [link] on the server, read as carol, who stays signed in. */
  private suspend fun linkOnServer(): Map<String, Any?>? {
    EmulatorTestData.signIn(CAROL)
    return allowed(link.get(Source.SERVER)).data
  }

  // ---- rules ----

  @Test
  fun thePatientGivesTheirProfilesFirstName_againToo_andNothingElseChanges(): Unit = runBlocking {
    EmulatorTestData.signIn(CAROL)
    val before = allowed(link.get(Source.SERVER)).data!!
    EmulatorTestData.signIn(ALICE)

    allowed(link.update(NAME, "Alice"))
    allowed(link.update(NAME, "Alice"))

    assertEquals(before + (NAME to "Alice"), linkOnServer())
  }

  @Test
  fun anotherName_orAnotherField_isDenied(): Unit = runBlocking {
    val cases =
        listOf<Map<String, Any?>>(
            mapOf(NAME to "Alicia"),
            mapOf(NAME to ""),
            mapOf(NAME to null),
            mapOf(NAME to 1),
            mapOf(NAME to FieldValue.delete()),
            mapOf("remindEvents" to true),
            mapOf("inviteCode" to "ZZZZZZZZZZ"),
            mapOf("joinedAt" to FieldValue.serverTimestamp()),
            // The right name doesn't let another field through
            mapOf(NAME to "Alice", "remindEvents" to true),
            mapOf(NAME to "Alice", "note" to "new field"),
        )
    for (data in cases) denied(link.update(data), "$data")
  }

  @Test
  fun aNameOfTheWrongTypeOrTooLong_isDenied_evenWhenItIsTheProfiles(): Unit = runBlocking {
    for ((stored, sent) in listOf("""{"integerValue": "1"}""" to 1, longName() to "a".repeat(51))) {
      // The rules refuse such a profile, so it is written bypassing them
      EmulatorTestData.updateRawFields("users/$aliceUid", """{"firstName": $stored}""", "firstName")
      denied(link.update(NAME, sent), "$sent")
    }
  }

  private fun longName() = """{"stringValue": "${"a".repeat(51)}"}"""

  @Test
  fun anotherPatient_theCaregiver_orSignedOut_cantChangeTheName(): Unit = runBlocking {
    EmulatorTestData.signIn(DAVE)
    for (name in listOf("Alice", "Dave")) denied(link.update(NAME, name), "dave sending $name")
    EmulatorTestData.signIn(CAROL)
    for (name in listOf("Alice", "Carol")) denied(link.update(NAME, name), "carol sending $name")
    EmulatorTestData.signOutAndWaitForFirestore(carolUid)
    denied(link.update(NAME, "Alice"), "a signed-out update")
  }

  @Test
  fun aLinkThatDoesNotExist_isNotCreated(): Unit = runBlocking {
    EmulatorTestData.deleteRawDocument("users/$carolUid/patients/$aliceUid")
    denied(link.update(NAME, "Alice"), "the update")
    denied(link.set(mapOf(NAME to "Alice")), "the creation")
    assertEquals(null, linkOnServer())
  }

  // ---- repository ----

  @Test
  fun renamingOffline_reachesTheCaregiversAndInvitations_whateverOneMissingLink(): Unit =
      runBlocking {
        val rejectedWrites = RejectedWrites()
        val profiles = UserProfileRepositoryFirestore(db, rejectedWrites)
        val invites = CareCircleInviteRepositoryFirestore(db, rejectedWrites)
        // "0-gone" comes first and has no link anymore, so alice's update of it is refused
        for (member in listOf("0-gone", carolUid)) {
          EmulatorTestData.createRawDocument(
              "users/$aliceUid/circle",
              member,
              """{"firstName": {"stringValue": "Caro"},
                  "relationship": {"stringValue": "FRIEND"},
                  "permissions": {"arrayValue": {"values": []}}}""",
          )
        }
        val invite =
            invites.createInvite(aliceUid, "Alix", CareCircleMemberDetails("Julie"), email = null)
        db.waitForPendingWrites().await()
        // What the phone knows, as after opening the Overview
        assertEquals(2, allowed(db.circle(aliceUid).get(Source.SERVER)).size())

        // Twice, so the rules must compare each name with the profile as it was saved just before
        assertReturnsOffline(db, "renaming") {
          for (name in listOf("Alicia", "Aline")) {
            profiles.updateProfile(UserProfile(aliceUid, Role.PATIENT, name))
            invites.updateOwnerFirstName(aliceUid, name)
          }
        }
        withTimeout(10_000) { db.waitForPendingWrites().await() }

        val profile = allowed(db.collection("users").document(aliceUid).get(Source.SERVER))
        assertEquals("Aline", profile.getString("firstName"))
        val pending =
            withTimeout(10_000) {
              invites.observePendingInvites(aliceUid).first { list -> list.all { it.isSynced } }
            }
        assertEquals("Aline", pending.single().ownerFirstName)
        // The name alice gave carol stays, and nothing tells alice that her rename failed
        val member = allowed(db.member(aliceUid, carolUid).get(Source.SERVER))
        assertEquals("Caro", member.getString("firstName"))
        assertEquals(0, rejectedWrites.unseen.value)
        assertEquals("Aline", linkOnServer()?.get(NAME))

        // Renewed later, from what alice's phone shows
        EmulatorTestData.signIn(ALICE)
        val renewed = invites.renewInvite(pending.single())
        assertFalse(renewed.inviteCode == invite.inviteCode)
        db.waitForPendingWrites().await()
        val doc = db.collection(CareCircleInviteRepositoryFirestore.COLLECTION)
        assertEquals(
            "Aline",
            allowed(doc.document(renewed.inviteCode).get(Source.SERVER))
                .getString("ownerFirstName"),
        )
      }

  @Test
  fun anExpiredInvitation_getsTheNewNameToo(): Unit = runBlocking {
    val code = CareCircleInvite.generateInviteCode()
    EmulatorTestData.createRawDocument(
        CareCircleInviteRepositoryFirestore.COLLECTION,
        code,
        """{"ownerUid": {"stringValue": "$aliceUid"}, "ownerFirstName": {"stringValue": "Alix"},
            "firstName": {"stringValue": "Julie"}, "relationship": {"stringValue": "DAUGHTER"},
            "permissions": {"arrayValue": {"values": []}}, "redeemerUid": {"nullValue": null},
            "createdAt": {"timestampValue": "2020-01-01T12:00:00Z"}}""",
    )
    val invites = CareCircleInviteRepositoryFirestore(db, RejectedWrites())
    withTimeout(10_000) { invites.observePendingInvites(aliceUid).first { it.isNotEmpty() } }

    invites.updateOwnerFirstName(aliceUid, "Alice")
    withTimeout(10_000) { db.waitForPendingWrites().await() }

    val invite = db.collection(CareCircleInviteRepositoryFirestore.COLLECTION).document(code)
    assertEquals("Alice", allowed(invite.get(Source.SERVER)).getString("ownerFirstName"))
  }

  private companion object {
    const val ALICE = "first-name-alice"
    const val CAROL = "first-name-carol"
    const val DAVE = "first-name-dave"
    const val NAME = CareCircleInviteRepositoryFirestore.FIELD_PATIENT_FIRST_NAME
  }
}
