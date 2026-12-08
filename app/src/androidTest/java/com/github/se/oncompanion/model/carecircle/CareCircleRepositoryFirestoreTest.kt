// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.carecircle

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryFirestore.Companion.COLLECTION
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryFirestore.Companion.FIELD_ADDED_AT
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryFirestore.Companion.FIELD_CAN_ADD
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryFirestore.Companion.FIELD_CAN_EDIT_AND_DELETE
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryFirestore.Companion.FIELD_EMAIL
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryFirestore.Companion.FIELD_FAMILY_NAME
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryFirestore.Companion.FIELD_FIRST_NAME
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryFirestore.Companion.FIELD_INVITE_CODE
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryFirestore.Companion.FIELD_PERMISSIONS
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryFirestore.Companion.FIELD_RELATIONSHIP
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.assertEachRejectionIsReported
import com.google.firebase.firestore.Source
import java.time.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests [CareCircleRepositoryFirestore] against the Firestore emulator. Who can read and write the
 * circle is tested in [CareCircleSecurityRulesTest].
 */
@RunWith(AndroidJUnit4::class)
class CareCircleRepositoryFirestoreTest {

  private lateinit var repository: CareCircleRepositoryFirestore
  private lateinit var rejectedWrites: RejectedWrites
  private lateinit var aliceUid: String
  private lateinit var bobUid: String

  private val db
    get() = FirebaseEmulator.firestore

  @Before
  fun setUp(): Unit = runBlocking {
    EmulatorTestData.signOut()
    db.enableNetwork().await()
    bobUid = EmulatorTestData.createUser("bob")
    aliceUid = EmulatorTestData.createUser("alice") // alice, the patient, stays signed in
    rejectedWrites = RejectedWrites()
    repository = CareCircleRepositoryFirestore(db, rejectedWrites)
  }

  @After
  fun tearDown(): Unit = runBlocking {
    db.enableNetwork().await()
    FirebaseEmulator.auth.signOut()
  }

  /**
   * Writes a member to alice's circle, bypassing the rules: clients only create members by
   * redeeming an invite.
   */
  private suspend fun addMember(
      uid: String,
      firstName: String?,
      familyName: String? = null,
      relationship: String? = null,
      permissions: Any? = null,
      email: Any? = null,
      addedAt: Any? = null,
      inviteCode: String? = null,
      canAdd: Any? = null,
  ) {
    val fields =
        mapOf(
                FIELD_FIRST_NAME to firstName,
                FIELD_FAMILY_NAME to familyName,
                FIELD_RELATIONSHIP to relationship,
                FIELD_PERMISSIONS to permissions,
                FIELD_EMAIL to email,
                FIELD_ADDED_AT to addedAt,
                FIELD_INVITE_CODE to inviteCode,
                FIELD_CAN_ADD to canAdd,
            )
            .filterValues { it != null }
    val json = JSONObject()
    fields.forEach { (key, value) -> json.put(key, restValue(value!!)) }
    withTimeout(10_000) {
      EmulatorTestData.createRawDocument("users/$aliceUid/$COLLECTION", uid, json.toString())
    }
  }

  /** [value] in the Firestore REST format, e.g. {"stringValue": "Sophie"}. */
  private fun restValue(value: Any): JSONObject =
      when (value) {
        is String -> JSONObject().put("stringValue", value)
        is Int -> JSONObject().put("integerValue", value.toString())
        is Instant -> JSONObject().put("timestampValue", value.toString())
        is List<*> ->
            JSONObject()
                .put(
                    "arrayValue",
                    JSONObject().put("values", JSONArray(value.map { restValue(it!!) })),
                )
        else -> error("Unsupported test value: $value")
      }

  /** Writes bob's link to alice's circle, bypassing the rules like [addMember]. */
  private suspend fun addBobsLinkToAlice() {
    withTimeout(10_000) {
      EmulatorTestData.createRawDocument(
          "users/$bobUid/${CareCircleInviteRepositoryFirestore.PATIENTS_COLLECTION}",
          aliceUid,
          """{"patientFirstName": {"stringValue": "Alice"}}""",
      )
    }
  }

  private fun bobsLinkToAlice() =
      db.collection("users")
          .document(bobUid)
          .collection(CareCircleInviteRepositoryFirestore.PATIENTS_COLLECTION)
          .document(aliceUid)

  private fun memberDoc(uid: String) =
      db.collection("users").document(aliceUid).collection(COLLECTION).document(uid)

  /** Waits until the server has every write made on this device, accepted or rolled back. */
  private suspend fun synced() {
    withTimeout(10_000) { db.waitForPendingWrites().await() }
  }

  private suspend fun firstMembers(): List<CareCircleMember> =
      withTimeout(10_000) { repository.observeMembers(aliceUid).first() }

  private suspend fun firstMember(uid: String): CareCircleMember? =
      withTimeout(10_000) { repository.observeMember(aliceUid, uid).first() }

  @Test
  fun cachedMembershipNeedsNoServerAndMissingDocumentStaysUnknown(): Unit = runBlocking {
    addMember(bobUid, "Bob", permissions = listOf("PLANNING"))
    db.collection("users")
        .document(aliceUid)
        .collection(COLLECTION)
        .document(bobUid)
        .get(Source.SERVER)
        .await()
    db.disableNetwork().await()
    val cached = repository.getCachedMembership(aliceUid, bobUid)
    assertTrue(cached is CareCircleMembership.Member)
    assertTrue(
        CarePermission.PLANNING in (cached as CareCircleMembership.Member).member.permissions
    )
    // A cache miss may throw or be unconfirmed; it must never grant membership.
    val missing = runCatching { repository.getCachedMembership(aliceUid, "never-fetched") }
    assertFalse(missing.getOrNull() is CareCircleMembership.Member)
  }

  @Test
  fun constantsMatchTheFirestoreLayout() {
    assertEquals("circle", COLLECTION)
    assertEquals("firstName", FIELD_FIRST_NAME)
    assertEquals("familyName", FIELD_FAMILY_NAME)
    assertEquals("relationship", FIELD_RELATIONSHIP)
    assertEquals("permissions", FIELD_PERMISSIONS)
    assertEquals("canAdd", FIELD_CAN_ADD)
    assertEquals("canEditAndDelete", FIELD_CAN_EDIT_AND_DELETE)
    assertEquals("email", FIELD_EMAIL)
    assertEquals("addedAt", FIELD_ADDED_AT)
  }

  @Test
  fun emptyCircle_emitsEmptyList(): Unit = runBlocking {
    assertEquals(emptyList<CareCircleMember>(), firstMembers())
  }

  @Test
  fun defaultConstructorUsesSharedInstance(): Unit = runBlocking {
    addMember("sophie", "Sophie")
    val members =
        withTimeout(10_000) { CareCircleRepositoryFirestore().observeMembers(aliceUid).first() }
    assertEquals(listOf("sophie"), members.map { it.uid })
  }

  @Test
  fun membersAreReadWithAllFields_andSortedByName(): Unit = runBlocking {
    addMember(
        "sophie",
        "Sophie",
        "Dubois",
        "WIFE",
        CarePermission.entries.map { it.name },
        email = SOPHIE_EMAIL,
        addedAt = ADDED_AT,
    )
    addMember("marc", "Marc", "Dubois", "SON", listOf("PLANNING", "EVENTS"))
    addMember("laura", "laura", null, "HOME_NURSE", listOf("SYMPTOMS"))

    assertEquals(
        listOf(
            CareCircleMember(
                "laura",
                "laura",
                null,
                Relationship.HOME_NURSE,
                setOf(CarePermission.SYMPTOMS),
            ),
            CareCircleMember(
                "marc",
                "Marc",
                "Dubois",
                Relationship.SON,
                setOf(CarePermission.PLANNING, CarePermission.EVENTS),
            ),
            CareCircleMember(
                "sophie",
                "Sophie",
                "Dubois",
                Relationship.WIFE,
                CarePermission.entries.toSet(),
                SOPHIE_EMAIL,
                ADDED_AT,
            ),
        ),
        firstMembers(),
    )
  }

  @Test
  fun membersWithTheSameName_areSortedByUid(): Unit = runBlocking {
    addMember("b", "Sophie", "Dubois")
    addMember("c", "SOPHIE", "dubois")
    addMember("a", "Sophie", "Dubois")

    assertEquals(listOf("a", "b", "c"), firstMembers().map { it.uid })
  }

  @Test
  fun malformedFields_fallBackToSafeDefaults(): Unit = runBlocking {
    addMember("a", "Ann", relationship = "COUSIN", permissions = listOf("EDIT", "EVENTS", 3))
    addMember("b", "Bob", permissions = "PLANNING", email = 3, addedAt = "yesterday")

    val members = firstMembers()
    assertEquals(Relationship.OTHER, members[0].relationship)
    assertEquals(setOf(CarePermission.EVENTS), members[0].permissions)
    assertEquals(Relationship.OTHER, members[1].relationship)
    assertTrue(members[1].permissions.isEmpty())
    assertNull(members[1].email)
    assertNull(members[1].addedAt)
  }

  @Test
  fun canAdd_isRead_andEmptyWhenMissingOrMalformed(): Unit = runBlocking {
    addMember("a", "Ann", permissions = listOf("SYMPTOMS"), canAdd = listOf("SYMPTOMS", "EDIT"))
    addMember("b", "Bob", permissions = listOf("SYMPTOMS"))
    addMember("c", "Cleo", permissions = listOf("SYMPTOMS"), canAdd = "SYMPTOMS")

    assertEquals(
        listOf(setOf(CarePermission.SYMPTOMS), emptySet(), emptySet()),
        firstMembers().map { it.canAdd },
    )
  }

  @Test
  fun membersWithoutFirstName_areSkipped(): Unit = runBlocking {
    addMember("ok", "Sophie")
    addMember("missing", null, familyName = "Dubois")
    addMember("blank", "  ")

    assertEquals(listOf("ok"), firstMembers().map { it.uid })
  }

  @Test
  fun observeMembers_emitsChanges(): Unit = runBlocking {
    val emissions = Channel<List<CareCircleMember>>(Channel.UNLIMITED)
    val job =
        launch(Dispatchers.IO) { repository.observeMembers(aliceUid).collect(emissions::send) }
    try {
      withTimeout(10_000) {
        assertEquals(emptyList<CareCircleMember>(), emissions.receive())

        addMember("sophie", "Sophie")
        var current = emissions.receive()
        while (current.isEmpty()) current = emissions.receive()
        assertEquals(listOf("sophie"), current.map { it.uid })

        addMember("marc", "Marc")
        while (current.size < 2) current = emissions.receive()
        assertEquals(listOf("marc", "sophie"), current.map { it.uid })
      }
    } finally {
      job.cancel()
    }
  }

  @Test
  fun offline_readsTheCachedCircle(): Unit = runBlocking {
    addMember("sophie", "Sophie")
    assertEquals(listOf("sophie"), firstMembers().map { it.uid }) // loads it into the cache

    db.disableNetwork().await()
    try {
      assertEquals(listOf("sophie"), firstMembers().map { it.uid })
    } finally {
      db.enableNetwork().await()
    }
  }

  // ---- observeMember ----

  @Test
  fun observeMember_readsAllFields(): Unit = runBlocking {
    addMember("marc", "Marc", "Dubois", "SON", listOf("PLANNING", "EVENTS"), "marc@x.ch", ADDED_AT)

    assertEquals(
        CareCircleMember(
            "marc",
            "Marc",
            "Dubois",
            Relationship.SON,
            setOf(CarePermission.PLANNING, CarePermission.EVENTS),
            "marc@x.ch",
            ADDED_AT,
        ),
        firstMember("marc"),
    )
  }

  @Test
  fun observeMember_missingMember_emitsNull(): Unit = runBlocking {
    addMember("sophie", "Sophie")
    assertNull(firstMember("marc"))
  }

  @Test
  fun observeMember_withoutFirstName_emitsNull(): Unit = runBlocking {
    addMember("blank", "  ", familyName = "Dubois")
    assertNull(firstMember("blank"))
  }

  @Test
  fun observeMember_emitsWhenAddedThenRemoved(): Unit = runBlocking {
    val emissions = Channel<CareCircleMember?>(Channel.UNLIMITED)
    val job =
        launch(Dispatchers.IO) {
          repository.observeMember(aliceUid, "marc").collect(emissions::send)
        }
    try {
      withTimeout(10_000) {
        assertNull(emissions.receive())

        addMember("marc", "Marc")
        var current = emissions.receive()
        while (current == null) current = emissions.receive()
        assertEquals("Marc", current?.firstName)

        EmulatorTestData.deleteRawDocument("users/$aliceUid/$COLLECTION/marc")
        while (current != null) current = emissions.receive()
      }
    } finally {
      job.cancel()
    }
  }

  @Test
  fun observeMember_offline_readsTheCachedMember(): Unit = runBlocking {
    addMember("marc", "Marc")
    assertEquals("marc", firstMember("marc")?.uid) // loads it into the cache

    db.disableNetwork().await()
    try {
      assertEquals("marc", firstMember("marc")?.uid)
    } finally {
      db.enableNetwork().await()
    }
  }

  // ---- observeMembership ----

  /** Collects alice's membership of [uid] into a channel, in the background, until [job] ends. */
  private fun CoroutineScope.membershipsOf(uid: String): Pair<Job, Channel<CareCircleMembership>> {
    val emissions = Channel<CareCircleMembership>(Channel.UNLIMITED)
    val job =
        launch(Dispatchers.IO) {
          repository.observeMembership(aliceUid, uid).collect(emissions::send)
        }
    return job to emissions
  }

  /** The first membership that isn't [CareCircleMembership.Unconfirmed]: the server's answer. */
  private suspend fun Channel<CareCircleMembership>.confirmed(): CareCircleMembership =
      withTimeout(10_000) {
        var current = receive()
        while (current == CareCircleMembership.Unconfirmed) current = receive()
        current
      }

  @Test
  fun observeMembership_existingMember_isMember(): Unit = runBlocking {
    addMember("marc", "Marc", permissions = listOf("SYMPTOMS"))
    val (job, emissions) = membershipsOf("marc")
    try {
      val membership = emissions.confirmed() as CareCircleMembership.Member
      assertEquals("marc", membership.member.uid)
      assertEquals(setOf(CarePermission.SYMPTOMS), membership.member.permissions)
    } finally {
      job.cancel()
    }
  }

  @Test
  fun observeMembership_missingMember_isNotMember(): Unit = runBlocking {
    addMember("sophie", "Sophie")
    val (job, emissions) = membershipsOf("marc")
    try {
      assertEquals(CareCircleMembership.NotMember, emissions.confirmed())
    } finally {
      job.cancel()
    }
  }

  @Test
  fun observeMembership_memberNotOnThisDevice_isUnconfirmedThenMember(): Unit = runBlocking {
    addMember("marc", "Marc") // on the server only: never read on this device
    db.disableNetwork().await()
    val (job, emissions) = membershipsOf("marc")
    try {
      // The device has no record of the document, and the server can't answer yet
      assertEquals(CareCircleMembership.Unconfirmed, withTimeout(10_000) { emissions.receive() })

      db.enableNetwork().await()
      assertEquals("marc", (emissions.confirmed() as CareCircleMembership.Member).member.uid)
    } finally {
      job.cancel()
      db.enableNetwork().await()
    }
  }

  @Test
  fun observeMembership_missingAndNeverCached_isUnconfirmedThenNotMember(): Unit = runBlocking {
    db.disableNetwork().await()
    val (job, emissions) = membershipsOf("marc")
    try {
      assertEquals(CareCircleMembership.Unconfirmed, withTimeout(10_000) { emissions.receive() })

      // The server's "still missing" changes no document: it must still be delivered
      db.enableNetwork().await()
      assertEquals(CareCircleMembership.NotMember, emissions.confirmed())
    } finally {
      job.cancel()
      db.enableNetwork().await()
    }
  }

  @Test
  fun observeMembership_memberRemovedWhileListening_isNotMember(): Unit = runBlocking {
    addMember("marc", "Marc")
    val (job, emissions) = membershipsOf("marc")
    try {
      assertTrue(emissions.confirmed() is CareCircleMembership.Member)

      EmulatorTestData.deleteRawDocument("users/$aliceUid/$COLLECTION/marc")
      assertEquals(CareCircleMembership.NotMember, emissions.confirmed())
    } finally {
      job.cancel()
    }
  }

  @Test
  fun observeMembership_withoutFirstName_isNotMember(): Unit = runBlocking {
    addMember("blank", "  ", familyName = "Dubois")
    val (job, emissions) = membershipsOf("blank")
    try {
      assertEquals(CareCircleMembership.NotMember, emissions.confirmed())
    } finally {
      job.cancel()
    }
  }

  @Test
  fun observeMembership_cachedMember_isMemberWithoutTheServer(): Unit = runBlocking {
    addMember("marc", "Marc")
    // Read once while the server answers, so the member document is in this device's cache
    val (online, onlineEmissions) = membershipsOf("marc")
    try {
      assertTrue(onlineEmissions.confirmed() is CareCircleMembership.Member)
    } finally {
      online.cancel()
    }

    db.disableNetwork().await()
    val (job, emissions) = membershipsOf("marc")
    try {
      // A member document this device has a record of answers at once, not Unconfirmed
      val first = withTimeout(10_000) { emissions.receive() }
      assertTrue("Expected the cached member, got $first", first is CareCircleMembership.Member)
      assertEquals("marc", (first as CareCircleMembership.Member).member.uid)
    } finally {
      job.cancel()
      db.enableNetwork().await()
    }
  }

  // ---- updateMember ----

  @Test
  fun updateMember_isSeenByObserveMember_andKeepsHowTheyJoined(): Unit = runBlocking {
    addMember(
        "marc",
        "Marc",
        "Dubois",
        "SON",
        listOf("PLANNING"),
        "marc@x.ch",
        ADDED_AT,
        "ABCDEFGHJK",
    )

    repository.updateMember(aliceUid, "marc", UPDATED)

    val expected =
        CareCircleMember(
            "marc",
            "Marcus",
            null,
            Relationship.FRIEND,
            setOf(CarePermission.EVENTS, CarePermission.SYMPTOMS),
            "marc@x.ch",
            ADDED_AT,
            "ABCDEFGHJK",
        )
    assertEquals(expected, firstMember("marc"))
    // The server accepted it
    synced()
    val saved = withTimeout(10_000) { memberDoc("marc").get(Source.SERVER).await() }
    assertEquals("Marcus", saved.getString(FIELD_FIRST_NAME))
    assertEquals(listOf("EVENTS", "SYMPTOMS"), saved.get(FIELD_PERMISSIONS))
    assertEquals("an accepted write is not reported", 0, rejectedWrites.unseen.value)
  }

  @Test
  fun updateMember_savesWhatTheyCanAddTo(): Unit = runBlocking {
    addMember("marc", "Marc", permissions = listOf("SYMPTOMS"))

    repository.updateMember(aliceUid, "marc", UPDATED.copy(canAdd = setOf(CarePermission.SYMPTOMS)))

    assertEquals(setOf(CarePermission.SYMPTOMS), firstMember("marc")?.canAdd)
    synced()
    val saved = withTimeout(10_000) { memberDoc("marc").get(Source.SERVER).await() }
    assertEquals(listOf("SYMPTOMS"), saved.get(FIELD_CAN_ADD))
  }

  @Test
  fun updateMember_savesWhereTheyCanEditAndDelete_whichAMemberWithoutItCant(): Unit = runBlocking {
    addMember("marc", "Marc", permissions = listOf("SYMPTOMS"))
    // Saved before a member could be allowed to edit and delete: no canEditAndDelete field
    assertTrue(firstMember("marc")!!.canEditAndDelete.isEmpty())

    val symptoms = setOf(CarePermission.SYMPTOMS)
    repository.updateMember(
        aliceUid,
        "marc",
        UPDATED.copy(canAdd = symptoms, canEditAndDelete = symptoms),
    )

    assertEquals(symptoms, firstMember("marc")?.canEditAndDelete)
    synced()
    val saved = withTimeout(10_000) { memberDoc("marc").get(Source.SERVER).await() }
    assertEquals(listOf("SYMPTOMS"), saved.get(FIELD_CAN_EDIT_AND_DELETE))
  }

  @Test
  fun updateMember_invalidDetails_throwsAndSavesNothing(): Unit = runBlocking {
    addMember("marc", "Marc")

    val error = runCatching {
      repository.updateMember(aliceUid, "marc", CareCircleMemberDetails(firstName = " "))
    }
        .exceptionOrNull()

    assertTrue(error is IllegalArgumentException)
    assertEquals("Marc", firstMember("marc")?.firstName)
  }

  @Test
  fun updateMember_removedMember_isNotBroughtBack(): Unit = runBlocking {
    repository.updateMember(aliceUid, "marc", UPDATED)

    assertNull(firstMember("marc"))
    synced()
    assertFalse(withTimeout(10_000) { memberDoc("marc").get(Source.SERVER).await() }.exists())
    // The update the server refused is reported, like a rejected one: the user's change is undone
    withTimeout(10_000) { rejectedWrites.unseen.first { it == 1 } }
  }

  // ---- removeMember ----

  @Test
  fun removeMember_deletesTheMemberAndTheirLinkToTheCircle(): Unit = runBlocking {
    addMember(bobUid, "Bob")
    addMember("marc", "Marc")
    addBobsLinkToAlice()

    repository.removeMember(aliceUid, bobUid)

    assertEquals(listOf("marc"), firstMembers().map { it.uid })
    synced()
    assertFalse(withTimeout(10_000) { memberDoc(bobUid).get(Source.SERVER).await() }.exists())
    assertEquals("an accepted write is not reported", 0, rejectedWrites.unseen.value)
    EmulatorTestData.signIn("bob")
    assertFalse(withTimeout(10_000) { bobsLinkToAlice().get(Source.SERVER).await() }.exists())
  }

  @Test
  fun offline_updateAndRemove_areSavedOnTheDevice_thenSynced(): Unit = runBlocking {
    addMember("marc", "Marc")
    addMember(bobUid, "Bob")
    addBobsLinkToAlice()
    assertEquals(2, firstMembers().size) // loads them into the cache

    db.disableNetwork().await()
    try {
      // Both return without waiting for the server
      withTimeout(10_000) {
        repository.updateMember(aliceUid, "marc", UPDATED)
        repository.removeMember(aliceUid, bobUid)
      }
      assertEquals(listOf("Marcus"), firstMembers().map { it.firstName })
    } finally {
      db.enableNetwork().await()
    }

    synced()
    val members = withTimeout(10_000) { memberDoc("marc").parent.get(Source.SERVER).await() }
    assertEquals(listOf("marc"), members.documents.map { it.id })
    assertEquals("Marcus", members.documents.single().getString(FIELD_FIRST_NAME))
    EmulatorTestData.signIn("bob")
    assertFalse(withTimeout(10_000) { bobsLinkToAlice().get(Source.SERVER).await() }.exists())
  }

  // ---- server rejections ----

  @Test
  fun everyWriteTheServerRejects_isReported(): Unit = runBlocking {
    // Marc is in bob's circle: only bob may change or remove him
    withTimeout(10_000) {
      EmulatorTestData.createRawDocument(
          "users/$bobUid/$COLLECTION",
          "marc",
          """{"firstName": {"stringValue": "Marc"}}""",
      )
    }

    assertEachRejectionIsReported(
        db,
        rejectedWrites,
        listOf(
            "the update of a member of someone else's circle" to
                {
                  repository.updateMember(bobUid, "marc", UPDATED)
                },
            "the removal of a member of someone else's circle" to
                {
                  repository.removeMember(bobUid, "marc")
                },
        ),
    )
  }

  private companion object {
    const val SOPHIE_EMAIL = "sophie.dubois@example.com"
    val ADDED_AT: Instant = Instant.parse("2026-08-14T09:30:00Z")
    val UPDATED =
        CareCircleMemberDetails(
            firstName = "Marcus",
            relationship = Relationship.FRIEND,
            permissions = setOf(CarePermission.SYMPTOMS, CarePermission.EVENTS),
        )
  }
}
