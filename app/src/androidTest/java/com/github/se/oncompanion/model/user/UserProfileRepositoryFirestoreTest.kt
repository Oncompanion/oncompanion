// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.user

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.assertEachRejectionIsReported
import com.github.se.oncompanion.utils.assertReturnsOffline
import com.github.se.oncompanion.utils.assertReturnsWithoutServer
import com.github.se.oncompanion.utils.assertSameContent
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Tests of [UserProfileRepositoryFirestore]. */
@RunWith(AndroidJUnit4::class)
class UserProfileRepositoryFirestoreTest {

  private lateinit var repository: UserProfileRepositoryFirestore
  private lateinit var rejectedWrites: RejectedWrites
  private lateinit var aliceUid: String

  private val db
    get() = FirebaseEmulator.firestore

  @Before
  fun setUp(): Unit = runBlocking {
    EmulatorTestData.signOut()
    db.enableNetwork().await()
    aliceUid = EmulatorTestData.createUser("alice")
    rejectedWrites = RejectedWrites()
    repository = UserProfileRepositoryFirestore(db, rejectedWrites)
  }

  @After
  fun tearDown(): Unit = runBlocking {
    db.enableNetwork().await()
    FirebaseEmulator.auth.signOut()
  }

  private fun alice() =
      UserProfile(
          uid = aliceUid,
          role = Role.PATIENT,
          firstName = "Alice",
          familyName = "Martin",
          cancerType = "Breast cancer",
      )

  private fun userDoc(uid: String): DocumentReference =
      db.collection(UserProfileRepositoryFirestore.COLLECTION).document(uid)

  private fun assertSameContent(expected: UserProfile, actual: UserProfile?) =
      assertSameContent(expected, actual) { it.copy(createdAt = null) }

  /** Waits until every pending write was acknowledged or rejected by the server. */
  private suspend fun awaitServerAck() {
    withTimeout(10_000) { db.waitForPendingWrites().await() }
  }

  /** Reads [uid]'s document from the server as the currently signed-in user. */
  private suspend fun serverSnapshot(uid: String): DocumentSnapshot =
      withTimeout(10_000) { userDoc(uid).get(Source.SERVER).await() }

  /** The cached document, or null if the local cache has no existing document for [uid]. */
  private suspend fun cachedSnapshot(uid: String): DocumentSnapshot? =
      try {
        userDoc(uid).get(Source.CACHE).await().takeIf { it.exists() }
      } catch (e: FirebaseFirestoreException) {
        null // UNAVAILABLE: nothing cached for this document
      }

  /** Polls the local cache until [predicate] holds for the cached document (null if absent). */
  private suspend fun awaitCache(uid: String, predicate: (DocumentSnapshot?) -> Boolean) {
    withTimeout(10_000) { while (!predicate(cachedSnapshot(uid))) delay(100) }
  }

  // ---- create / get ----

  @Test
  fun defaultConstructorUsesSharedInstance(): Unit = runBlocking {
    val defaultRepository = UserProfileRepositoryFirestore()
    defaultRepository.createProfile(alice())
    assertSameContent(alice(), defaultRepository.getProfile(aliceUid))
  }

  @Test
  fun createThenGetRoundTrip(): Unit = runBlocking {
    repository.createProfile(alice())

    assertSameContent(alice(), repository.getProfile(aliceUid))

    awaitServerAck()
    val stored = repository.getProfile(aliceUid)
    assertSameContent(alice(), stored)
    assertNotNull("createdAt is set once the server confirms", stored!!.createdAt)
    assertEquals("an accepted write is not reported", 0, rejectedWrites.unseen.value)
  }

  @Test
  fun createWithOnlyRequiredFieldsRoundTrips(): Unit = runBlocking {
    val minimal = UserProfile(uid = aliceUid, role = Role.CAREGIVER, firstName = "Al")
    repository.createProfile(minimal)
    awaitServerAck()

    val stored = repository.getProfile(aliceUid)
    assertSameContent(minimal, stored)
    assertNull(stored!!.familyName)
    assertNull(stored.cancerType)
  }

  @Test
  fun createIgnoresClientCreatedAt(): Unit = runBlocking {
    repository.createProfile(alice().copy(createdAt = Instant.EPOCH))
    awaitServerAck()

    val stored = repository.getProfile(aliceUid)
    assertNotNull(stored!!.createdAt)
    assertNotEquals(Instant.EPOCH, stored.createdAt)
    assertTrue(stored.createdAt!!.isAfter(Instant.parse("2020-01-01T00:00:00Z")))
  }

  @Test
  fun createdAtIsWrittenAsTimestampField(): Unit = runBlocking {
    repository.createProfile(alice())
    awaitServerAck()

    val snapshot = serverSnapshot(aliceUid)
    assertEquals("PATIENT", snapshot.getString(UserProfileRepositoryFirestore.FIELD_ROLE))
    assertEquals("Alice", snapshot.getString(UserProfileRepositoryFirestore.FIELD_FIRST_NAME))
    assertEquals("Martin", snapshot.getString(UserProfileRepositoryFirestore.FIELD_FAMILY_NAME))
    assertEquals(
        "Breast cancer",
        snapshot.getString(UserProfileRepositoryFirestore.FIELD_CANCER_TYPE),
    )
    assertNotNull(snapshot.getTimestamp(UserProfileRepositoryFirestore.FIELD_CREATED_AT))
  }

  @Test
  fun collectionAndFieldConstantsMatchSpec() {
    assertEquals("users", UserProfileRepositoryFirestore.COLLECTION)
    assertEquals("role", UserProfileRepositoryFirestore.FIELD_ROLE)
    assertEquals("firstName", UserProfileRepositoryFirestore.FIELD_FIRST_NAME)
    assertEquals("familyName", UserProfileRepositoryFirestore.FIELD_FAMILY_NAME)
    assertEquals("cancerType", UserProfileRepositoryFirestore.FIELD_CANCER_TYPE)
    assertEquals("createdAt", UserProfileRepositoryFirestore.FIELD_CREATED_AT)
    assertEquals("dateOfBirth", UserProfileRepositoryFirestore.FIELD_DATE_OF_BIRTH)
  }

  @Test
  fun getUnknownProfileReturnsNull(): Unit = runBlocking {
    assertNull(repository.getProfile(aliceUid))
  }

  // ---- cached read ----

  @Test
  fun getCachedProfileReturnsProfileSavedOnThisDevice_evenWithNetworkDisabled(): Unit =
      runBlocking {
        repository.createProfile(alice())
        awaitServerAck()
        val online = repository.getProfile(aliceUid)

        db.disableNetwork().await()
        try {
          assertReturnsWithoutServer("getCachedProfile") {
            assertEquals(online, repository.getCachedProfile(aliceUid))
          }
        } finally {
          db.enableNetwork().await()
        }
      }

  @Test
  fun getCachedProfileReturnsNullWhenNothingIsCached(): Unit = runBlocking {
    assertNull(repository.getCachedProfile(aliceUid))
  }

  @Test
  fun getCachedProfileReturnsNullWhenTheCacheOnlyKnowsItIsMissing(): Unit = runBlocking {
    // The server's "doesn't exist" is cached, but it may be outdated: the cache must not decide
    assertNull(repository.getProfile(aliceUid))

    assertNull(repository.getCachedProfile(aliceUid))
  }

  @Test
  fun getCachedProfileReturnsNullForMalformedCachedDocument(): Unit = runBlocking {
    EmulatorTestData.createRawDocument(
        "users",
        aliceUid,
        """{"role": {"stringValue": "PATIENT"},
           "createdAt": {"timestampValue": "2024-01-01T00:00:00Z"}}""",
    )
    // Reading it from the server puts the malformed document in the cache
    assertNull(repository.getProfile(aliceUid))
    assertNotNull(cachedSnapshot(aliceUid))

    assertNull(repository.getCachedProfile(aliceUid))
  }

  // ---- update ----

  @Test
  fun updateChangesEditableFieldsAndKeepsRoleAndCreatedAt(): Unit = runBlocking {
    repository.createProfile(alice())
    awaitServerAck()
    val createdAt = repository.getProfile(aliceUid)!!.createdAt
    assertNotNull(createdAt)

    repository.updateProfile(
        alice()
            .copy(
                role = Role.CAREGIVER,
                firstName = "Alicia",
                familyName = "Dupont",
                cancerType = "Lymphoma",
                createdAt = Instant.EPOCH,
            )
    )
    val expected =
        alice().copy(firstName = "Alicia", familyName = "Dupont", cancerType = "Lymphoma")

    // Applied locally right away...
    assertSameContent(expected, repository.getProfile(aliceUid))

    // ...and accepted by the server: the role passed to update is ignored.
    awaitServerAck()
    val stored = repository.getProfile(aliceUid)
    assertSameContent(expected, stored)
    assertEquals(Role.PATIENT, stored!!.role)
    assertEquals(createdAt, stored.createdAt)
    assertEquals("an accepted write is not reported", 0, rejectedWrites.unseen.value)

    val server = serverSnapshot(aliceUid)
    assertEquals("PATIENT", server.getString(UserProfileRepositoryFirestore.FIELD_ROLE))
    assertEquals("Alicia", server.getString(UserProfileRepositoryFirestore.FIELD_FIRST_NAME))
    assertEquals(
        createdAt,
        server.getTimestamp(UserProfileRepositoryFirestore.FIELD_CREATED_AT)!!.toDate().toInstant(),
    )
  }

  @Test
  fun updateIgnoresRoleForCaregiverToo(): Unit = runBlocking {
    // A caregiver has no cancer type (firestore.rules)
    repository.createProfile(alice().copy(role = Role.CAREGIVER, cancerType = null))

    repository.updateProfile(
        alice().copy(role = Role.PATIENT, firstName = "Alicia", cancerType = null)
    )
    awaitServerAck()

    val server = serverSnapshot(aliceUid)
    assertEquals("CAREGIVER", server.getString(UserProfileRepositoryFirestore.FIELD_ROLE))
    assertEquals("Alicia", server.getString(UserProfileRepositoryFirestore.FIELD_FIRST_NAME))
    assertEquals(Role.CAREGIVER, repository.getProfile(aliceUid)!!.role)
  }

  @Test
  fun updateCanClearOptionalFields(): Unit = runBlocking {
    repository.createProfile(alice())

    repository.updateProfile(alice().copy(familyName = null, cancerType = null))
    awaitServerAck()

    val stored = repository.getProfile(aliceUid)
    assertNotNull(stored)
    assertNull(stored!!.familyName)
    assertNull(stored.cancerType)
    assertEquals("Alice", stored.firstName)
    val server = serverSnapshot(aliceUid)
    assertNull(server.getString(UserProfileRepositoryFirestore.FIELD_FAMILY_NAME))
    assertNull(server.getString(UserProfileRepositoryFirestore.FIELD_CANCER_TYPE))
  }

  @Test
  fun updateWithoutExistingProfileCreatesNothing(): Unit = runBlocking {
    repository.updateProfile(alice())

    awaitServerAck()
    delay(500)
    assertFalse("no document on the server", serverSnapshot(aliceUid).exists())
    assertNull("no document in the local cache", cachedSnapshot(aliceUid))
    assertNull(repository.getProfile(aliceUid))
    // The update the server refused is reported, like a rejected one: the user's change is undone
    withTimeout(10_000) { rejectedWrites.unseen.first { it == 1 } }
  }

  // ---- observe ----

  @Test
  fun observeProfileEmitsNullThenCreatedThenUpdated(): Unit = runBlocking {
    val emissions = Channel<UserProfile?>(Channel.UNLIMITED)
    val job =
        launch(Dispatchers.IO) {
          repository.observeProfile(aliceUid).collect { emissions.send(it) }
        }
    try {
      withTimeout(10_000) {
        assertNull("first emission is the current (missing) value", emissions.receive())

        repository.createProfile(alice())
        var current = emissions.receive()
        while (current == null) current = emissions.receive()
        assertSameContent(alice(), current)

        repository.updateProfile(alice().copy(firstName = "Alicia", role = Role.CAREGIVER))
        while (current?.firstName != "Alicia") current = emissions.receive()
        assertSameContent(alice().copy(firstName = "Alicia"), current)
      }
    } finally {
      job.cancel()
    }
  }

  @Test
  fun observeProfileEmitsExistingProfileFirst(): Unit = runBlocking {
    repository.createProfile(alice())

    val first = withTimeout(10_000) { repository.observeProfile(aliceUid).first() }

    assertSameContent(alice(), first)
  }

  // ---- validation ----

  @Test
  fun createInvalidProfileThrowsAndWritesNothing(): Unit = runBlocking {
    val invalid = alice().copy(firstName = "  ")
    try {
      repository.createProfile(invalid)
      fail("Expected IllegalArgumentException")
    } catch (e: IllegalArgumentException) {
      // expected
    }
    assertNull(repository.getProfile(aliceUid))
    assertFalse(serverSnapshot(aliceUid).exists())
  }

  @Test
  fun createWithTooLongFieldsThrows(): Unit = runBlocking {
    val invalids =
        listOf(
            alice().copy(firstName = "a".repeat(51)),
            alice().copy(familyName = "b".repeat(51)),
            alice().copy(cancerType = "c".repeat(101)),
            alice().copy(uid = ""),
        )
    for (invalid in invalids) {
      try {
        repository.createProfile(invalid)
        fail("Expected IllegalArgumentException for $invalid")
      } catch (e: IllegalArgumentException) {
        // expected
      }
    }
    assertNull(repository.getProfile(aliceUid))
  }

  @Test
  fun updateInvalidProfileThrowsAndKeepsStoredProfile(): Unit = runBlocking {
    repository.createProfile(alice())

    try {
      repository.updateProfile(alice().copy(firstName = "a".repeat(51)))
      fail("Expected IllegalArgumentException")
    } catch (e: IllegalArgumentException) {
      // expected
    }

    assertSameContent(alice(), repository.getProfile(aliceUid))
    awaitServerAck()
    assertEquals(
        "Alice",
        serverSnapshot(aliceUid).getString(UserProfileRepositoryFirestore.FIELD_FIRST_NAME),
    )
  }

  // ---- date of birth ----

  /** The day is stored as its midnight in Switzerland and read back as the same day. */
  @Test
  fun dateOfBirthRoundTripsAsMidnightInZurichAndCanBeCleared(): Unit = runBlocking {
    val born = LocalDate.of(1985, 6, 15)
    repository.createProfile(alice().copy(dateOfBirth = born))
    awaitServerAck()

    assertEquals(born, repository.getProfile(aliceUid)!!.dateOfBirth)
    // Midnight in Zurich on 15 June 1985 (summer time, UTC+2)
    assertEquals(
        Instant.parse("1985-06-14T22:00:00Z"),
        serverSnapshot(aliceUid)
            .getTimestamp(UserProfileRepositoryFirestore.FIELD_DATE_OF_BIRTH)!!
            .toInstant(),
    )
    assertEquals("an accepted write is not reported", 0, rejectedWrites.unseen.value)

    // Changed, then cleared
    val changed = LocalDate.of(1981, 1, 1)
    repository.updateProfile(alice().copy(dateOfBirth = changed))
    awaitServerAck()
    assertEquals(changed, repository.getProfile(aliceUid)!!.dateOfBirth)
    repository.updateProfile(alice().copy(dateOfBirth = null))
    awaitServerAck()
    assertNull(repository.getProfile(aliceUid)!!.dateOfBirth)
    assertNull(
        serverSnapshot(aliceUid).getTimestamp(UserProfileRepositoryFirestore.FIELD_DATE_OF_BIRTH)
    )
    assertEquals(0, rejectedWrites.unseen.value)
  }

  /** A profile saved before the date of birth existed still loads, without one. */
  @Test
  fun profileWithoutDateOfBirthFieldStillLoads(): Unit = runBlocking {
    EmulatorTestData.createRawDocument(
        "users",
        aliceUid,
        """{"role": {"stringValue": "PATIENT"},
           "firstName": {"stringValue": "Alice"},
           "createdAt": {"timestampValue": "2024-01-01T00:00:00Z"}}""",
    )

    val stored = repository.getProfile(aliceUid)

    assertNotNull(stored)
    assertEquals("Alice", stored!!.firstName)
    assertNull(stored.dateOfBirth)
  }

  @Test
  fun createWithFutureDateOfBirthThrowsAndWritesNothing(): Unit = runBlocking {
    val tomorrow = LocalDate.now().plusDays(1)
    try {
      repository.createProfile(alice().copy(dateOfBirth = tomorrow))
      fail("Expected IllegalArgumentException")
    } catch (e: IllegalArgumentException) {
      // expected
    }
    assertFalse(serverSnapshot(aliceUid).exists())
  }

  // ---- server rejections: no exception, the change is rolled back ----

  @Test
  fun createForAnotherUserReturnsButIsRejectedByServer(): Unit = runBlocking {
    val bobUid = EmulatorTestData.createUser("bob")
    EmulatorTestData.signIn("alice")

    assertReturnsOffline(db, "createProfile") {
      repository.createProfile(alice().copy(uid = bobUid))
    }

    awaitServerAck()
    awaitCache(bobUid) { it == null } // local write rolled back

    EmulatorTestData.signIn("bob")
    assertFalse("rejected profile must not be on the server", serverSnapshot(bobUid).exists())
  }

  @Test
  fun updateOfAnotherUsersProfileReturnsButIsRejectedByServer(): Unit = runBlocking {
    repository.createProfile(alice())
    awaitServerAck()
    EmulatorTestData.createUser("bob") // bob stays signed in

    assertReturnsOffline(db, "updateProfile") {
      repository.updateProfile(alice().copy(firstName = "Hacked"))
    }
    awaitServerAck()

    EmulatorTestData.signIn("alice")
    assertEquals(
        "Alice",
        serverSnapshot(aliceUid).getString(UserProfileRepositoryFirestore.FIELD_FIRST_NAME),
    )
  }

  @Test
  fun rejectedOwnUpdateReturnsAndIsRolledBackLocally(): Unit = runBlocking {
    // A stored document the rules no longer accept (unknown key): any update of it is denied.
    EmulatorTestData.createRawDocument(
        "users",
        aliceUid,
        """{"role": {"stringValue": "PATIENT"}, "firstName": {"stringValue": "Alice"},
           "isAdmin": {"booleanValue": true},
           "createdAt": {"timestampValue": "2024-01-01T00:00:00Z"}}""",
    )
    serverSnapshot(aliceUid) // load it into the local cache

    assertReturnsOffline(db, "updateProfile") {
      repository.updateProfile(alice().copy(firstName = "Alicia"))
    }

    awaitServerAck()
    awaitCache(aliceUid) {
      it?.getString(UserProfileRepositoryFirestore.FIELD_FIRST_NAME) == "Alice"
    }
    assertEquals(
        "Alice",
        serverSnapshot(aliceUid).getString(UserProfileRepositoryFirestore.FIELD_FIRST_NAME),
    )
  }

  @Test
  fun everyWriteTheServerRejects_isReported(): Unit = runBlocking {
    val bob = UserProfile(EmulatorTestData.createUser("bob"), Role.PATIENT, firstName = "Bob")
    repository.createProfile(bob)
    awaitServerAck()
    EmulatorTestData.signIn("alice")

    // Alice can only write her own profile
    assertEachRejectionIsReported(
        db,
        rejectedWrites,
        listOf(
            "the creation of someone else's profile" to
                {
                  repository.createProfile(alice().copy(uid = "someone-else"))
                },
            "the update of someone else's profile" to
                {
                  repository.updateProfile(bob.copy(firstName = "Hacked"))
                },
        ),
    )
  }

  // ---- malformed documents ----

  @Test
  fun documentWithUnknownRoleIsReadAsNull(): Unit = runBlocking {
    EmulatorTestData.createRawDocument(
        "users",
        aliceUid,
        """{"role": {"stringValue": "ADMIN"}, "firstName": {"stringValue": "Alice"},
           "createdAt": {"timestampValue": "2024-01-01T00:00:00Z"}}""",
    )

    assertNull(repository.getProfile(aliceUid))
    assertNull(withTimeout(10_000) { repository.observeProfile(aliceUid).first() })
  }

  @Test
  fun documentWithMissingFirstNameIsReadAsNull(): Unit = runBlocking {
    EmulatorTestData.createRawDocument(
        "users",
        aliceUid,
        """{"role": {"stringValue": "PATIENT"},
           "createdAt": {"timestampValue": "2024-01-01T00:00:00Z"}}""",
    )

    assertNull(repository.getProfile(aliceUid))
  }

  @Test
  fun documentWithMissingRoleIsReadAsNull(): Unit = runBlocking {
    EmulatorTestData.createRawDocument(
        "users",
        aliceUid,
        """{"firstName": {"stringValue": "Alice"},
           "createdAt": {"timestampValue": "2024-01-01T00:00:00Z"}}""",
    )

    assertNull(repository.getProfile(aliceUid))
  }

  // ---- offline ----

  @Test
  fun offlineWritesReturnImmediatelyAndSyncWhenBackOnline(): Unit = runBlocking {
    db.disableNetwork().await()
    try {
      assertReturnsWithoutServer("createProfile") { repository.createProfile(alice()) }

      val cached = repository.getProfile(aliceUid)
      assertSameContent(alice(), cached)
      assertNull("createdAt is null until the server confirms", cached!!.createdAt)

      assertReturnsWithoutServer("updateProfile") {
        repository.updateProfile(alice().copy(firstName = "Ali", role = Role.CAREGIVER))
      }
      val updated = repository.getProfile(aliceUid)
      assertEquals("Ali", updated?.firstName)
      assertEquals(Role.PATIENT, updated?.role)
    } finally {
      db.enableNetwork().await()
    }

    // Once back online the pending writes sync and the server sets createdAt.
    awaitServerAck()
    val synced = repository.getProfile(aliceUid)
    assertEquals("Ali", synced?.firstName)
    assertEquals(Role.PATIENT, synced?.role)
    assertNotNull(synced!!.createdAt)
    val server = serverSnapshot(aliceUid)
    assertEquals("Ali", server.getString(UserProfileRepositoryFirestore.FIELD_FIRST_NAME))
    assertEquals("PATIENT", server.getString(UserProfileRepositoryFirestore.FIELD_ROLE))
  }

  @Test
  fun offlineGetReadsSyncedProfileFromCache(): Unit = runBlocking {
    repository.createProfile(alice())
    awaitServerAck()
    val online = repository.getProfile(aliceUid)

    db.disableNetwork().await()
    try {
      val offline = withTimeout(5_000) { repository.getProfile(aliceUid) }
      assertEquals(online, offline)
      assertNotNull(offline!!.createdAt)
    } finally {
      db.enableNetwork().await()
    }
  }

  @Test
  fun offlineUpdateWithoutExistingProfileCreatesNothing(): Unit = runBlocking {
    db.disableNetwork().await()
    try {
      assertReturnsWithoutServer("updateProfile") { repository.updateProfile(alice()) }
      assertNull("nothing written to the local cache", cachedSnapshot(aliceUid))
    } finally {
      db.enableNetwork().await()
    }

    awaitServerAck()
    delay(500)
    assertFalse(serverSnapshot(aliceUid).exists())
    assertNull(cachedSnapshot(aliceUid))
    // The update the server refused is reported, like a rejected one: the user's change is undone
    withTimeout(10_000) { rejectedWrites.unseen.first { it == 1 } }
  }

  @Test
  fun offlineObserveEmitsLocalWrite(): Unit = runBlocking {
    db.disableNetwork().await()
    try {
      val observed =
          async(Dispatchers.IO) {
            withTimeout(10_000) { repository.observeProfile(aliceUid).first { it != null } }
          }
      repository.createProfile(alice())
      assertSameContent(alice(), observed.await())
    } finally {
      db.enableNetwork().await()
    }
  }

  /** Firestore profiles written before hospital existed still deserialize and can be saved. */
  @Test
  fun legacyProfileWithoutHospitalLoadsAndSaves(): Unit = runBlocking {
    EmulatorTestData.createRawDocument(
        "users",
        aliceUid,
        """{"role":{"stringValue":"PATIENT"},"firstName":{"stringValue":"Alice"},
           "familyName":{"stringValue":"Martin"},"cancerType":{"stringValue":"Breast cancer"},
           "createdAt":{"timestampValue":"2024-01-01T00:00:00Z"}}""",
    )
    val before = serverSnapshot(aliceUid)
    assertFalse(before.contains(UserProfileRepositoryFirestore.FIELD_HOSPITAL))
    val loaded = repository.getProfile(aliceUid)!!
    assertNull(loaded.hospital)
    repository.updateProfile(loaded.copy(firstName = "Alicia"))
    awaitServerAck()
    assertSameContent(loaded.copy(firstName = "Alicia"), repository.getProfile(aliceUid))
    assertNull(serverSnapshot(aliceUid).get(UserProfileRepositoryFirestore.FIELD_HOSPITAL))
    assertEquals(
        before.getTimestamp("createdAt"),
        serverSnapshot(aliceUid).getTimestamp("createdAt"),
    )
  }

  /** Optional manual names round-trip on create and can subsequently be changed and cleared. */
  @Test
  fun hospitalCreateEditClearAndEmptyValuesRoundTrip(): Unit = runBlocking {
    val original = alice().copy(hospital = "Manual Hospital")
    repository.createProfile(original)
    awaitServerAck()
    assertSameContent(original, repository.getProfile(aliceUid))
    val createdAt = serverSnapshot(aliceUid).getTimestamp("createdAt")
    for (name in listOf("Another Hospital", "", null)) {
      repository.updateProfile(original.copy(hospital = name))
      awaitServerAck()
      assertSameContent(original.copy(hospital = name), repository.getProfile(aliceUid))
      val snapshot = serverSnapshot(aliceUid)
      assertEquals(name, snapshot.get(UserProfileRepositoryFirestore.FIELD_HOSPITAL))
      assertEquals("PATIENT", snapshot.getString("role"))
      assertEquals(createdAt, snapshot.getTimestamp("createdAt"))
    }
  }

  /** The repository validates the same hospital boundary as the model and security rules. */
  @Test
  fun hospitalLimitIsAcceptedAndOversizedWritesAreRejectedLocally(): Unit = runBlocking {
    val allowed = alice().copy(hospital = "h".repeat(UserProfile.MAX_HOSPITAL_LENGTH))
    repository.createProfile(allowed)
    awaitServerAck()
    assertSameContent(allowed, repository.getProfile(aliceUid))
    val invalid = allowed.copy(hospital = "h".repeat(UserProfile.MAX_HOSPITAL_LENGTH + 1))
    for (create in listOf(true, false)) {
      try {
        if (create) repository.createProfile(invalid) else repository.updateProfile(invalid)
        fail("Oversized hospital must be rejected before writing")
      } catch (_: IllegalArgumentException) {
        /* Expected local validation. */
      }
    }
    assertSameContent(allowed, repository.getProfile(aliceUid))
  }

  /** Offline hospital edits and clearing complete locally and sync when connectivity returns. */
  @Test
  fun offlineHospitalEditsAndClearingKeepOtherProfileData(): Unit = runBlocking {
    val original = alice().copy(hospital = "Saved hospital")
    repository.createProfile(original)
    awaitServerAck()
    db.disableNetwork().await()
    try {
      assertReturnsWithoutServer("updateProfile") {
        repository.updateProfile(original.copy(hospital = "Offline hospital"))
      }
      assertSameContent(
          original.copy(hospital = "Offline hospital"),
          repository.getCachedProfile(aliceUid),
      )
      assertReturnsWithoutServer("updateProfile") {
        repository.updateProfile(original.copy(hospital = null))
      }
      assertSameContent(original.copy(hospital = null), repository.getCachedProfile(aliceUid))
    } finally {
      db.enableNetwork().await()
    }
    awaitServerAck()
    assertSameContent(original.copy(hospital = null), repository.getProfile(aliceUid))
  }
}
