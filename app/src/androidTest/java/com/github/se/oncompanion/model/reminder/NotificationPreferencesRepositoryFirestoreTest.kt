// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.reminder

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.carecircle.joined
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.assertEachRejectionIsReported
import com.github.se.oncompanion.utils.assertReturnsWithoutServer
import com.github.se.oncompanion.utils.retryAuthEmulator
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Tests of [NotificationPreferencesRepositoryFirestore]. */
@RunWith(AndroidJUnit4::class)
class NotificationPreferencesRepositoryFirestoreTest {

  private lateinit var repository: NotificationPreferencesRepositoryFirestore
  private lateinit var rejectedWrites: RejectedWrites
  private lateinit var aliceUid: String

  private val db
    get() = FirebaseEmulator.firestore

  @Before
  fun setUp(): Unit = runBlocking {
    EmulatorTestData.signOut()
    db.enableNetwork().await()
    aliceUid = EmulatorTestData.createUser("prefs-repo-alice")
    rejectedWrites = RejectedWrites()
    repository = NotificationPreferencesRepositoryFirestore({ db }, rejectedWrites)
  }

  @After
  fun tearDown(): Unit = runBlocking {
    db.enableNetwork().await()
    FirebaseEmulator.auth.signOut()
  }

  private fun document(uid: String = aliceUid) =
      db.collection(NotificationPreferencesRepositoryFirestore.USERS_COLLECTION)
          .document(uid)
          .collection(NotificationPreferencesRepositoryFirestore.COLLECTION)
          .document(NotificationPreferencesRepositoryFirestore.DOCUMENT)

  private suspend fun current(uid: String = aliceUid) =
      withTimeout(10_000) { repository.observe(uid).first() }

  @Test
  fun cachedDisabledCategoriesReturnWithoutServer(): Unit = runBlocking {
    repository.set(aliceUid, NotificationCategory.APPOINTMENTS, false)
    repository.set(aliceUid, NotificationCategory.MEDICATIONS, false)
    db.waitForPendingWrites().await()
    db.disableNetwork().await()
    try {
      assertReturnsWithoutServer("cached notification choices") {
        assertEquals(
            NotificationPreferences(appointments = false, medications = false),
            repository.getCached(aliceUid),
        )
      }
    } finally {
      db.enableNetwork().await()
    }
  }

  @Test
  fun theAppsRepository_savesInFirestore(): Unit = runBlocking {
    val off = NotificationPreferences(medications = false)
    NotificationPreferencesRepositoryProvider.repository.set(
        aliceUid,
        NotificationCategory.MEDICATIONS,
        false,
    )
    assertEquals(off, withTimeout(10_000) { repository.observe(aliceUid).first { it == off } })
  }

  @Test
  fun nothingSaved_meansEverythingOn(): Unit = runBlocking {
    assertEquals(NotificationPreferences(), current())
  }

  @Test
  fun eachChoice_isSavedOnItsOwn_andKeepsTheOthers(): Unit = runBlocking {
    val cases =
        listOf(
            Triple(NotificationCategory.APPOINTMENTS, false, NotificationPreferences(false)),
            Triple(NotificationCategory.EVENTS, false, NotificationPreferences(false, false)),
            Triple(
                NotificationCategory.MEDICATIONS,
                false,
                NotificationPreferences(false, false, false),
            ),
            Triple(
                NotificationCategory.APPOINTMENTS,
                true,
                NotificationPreferences(true, false, false),
            ),
        )
    for ((category, enabled, expected) in cases) {
      repository.set(aliceUid, category, enabled)
      withTimeout(10_000) { db.waitForPendingWrites().await() }
      assertEquals(expected, current())
    }
  }

  @Test
  fun twoPhonesChangingDifferentCategories_keepBothChoices(): Unit = runBlocking {
    // Both phones start from the same saved preferences, all on
    repository.set(aliceUid, NotificationCategory.EVENTS, true)
    withTimeout(10_000) { db.waitForPendingWrites().await() }
    db.disableNetwork().await()
    try {
      assertReturnsWithoutServer("set") {
        repository.set(aliceUid, NotificationCategory.EVENTS, false)
      }
      // Meanwhile, the other phone turns appointments off on the server
      EmulatorTestData.replaceRawDocument(
          "users/$aliceUid/${NotificationPreferencesRepositoryFirestore.COLLECTION}",
          NotificationPreferencesRepositoryFirestore.DOCUMENT,
          """{"appointments": {"booleanValue": false}, "events": {"booleanValue": true}}""",
      )
    } finally {
      db.enableNetwork().await()
    }
    withTimeout(10_000) { db.waitForPendingWrites().await() }

    val server = withTimeout(10_000) { document().get(Source.SERVER).await() }
    assertEquals(false, server.getBoolean("appointments"))
    assertEquals(false, server.getBoolean("events"))
    assertEquals(NotificationPreferences(appointments = false, events = false), current())
  }

  @Test
  fun anOfflineChoice_isKeptAfterReopeningTheApp_beforeItSyncs(): Unit = runBlocking {
    // A separate Firebase app, so its Firestore can be stopped and started again like after the
    // app is closed, without touching the instance the other tests share
    val email = FirebaseEmulator.auth.currentUser!!.email!!
    val app =
        FirebaseApp.initializeApp(
            FirebaseApp.getInstance().applicationContext,
            FirebaseApp.getInstance().options,
            "prefs-reopen-${UUID.randomUUID()}",
        )
    val auth =
        FirebaseAuth.getInstance(app).apply {
          useEmulator(FirebaseEmulator.HOST, FirebaseEmulator.AUTH_PORT)
        }
    try {
      retryAuthEmulator("Sign in") { auth.signInWithEmailAndPassword(email, "password123").await() }
      val before = connectedFirestore(app)
      before.disableNetwork().await()
      assertReturnsWithoutServer("set") {
        NotificationPreferencesRepositoryFirestore({ before }, rejectedWrites)
            .set(aliceUid, NotificationCategory.MEDICATIONS, false)
      }

      // "Close the app" while the change still waits to sync: only the disk cache remains
      before.terminate().await()
      val after = connectedFirestore(app)
      after.disableNetwork().await()
      val reopened = NotificationPreferencesRepositoryFirestore({ after }, rejectedWrites)
      assertEquals(
          NotificationPreferences(medications = false),
          withTimeout(10_000) { reopened.observe(aliceUid).first() },
      )

      // Back online, the change still reaches the server
      after.enableNetwork().await()
      withTimeout(10_000) { after.waitForPendingWrites().await() }
      val server = withTimeout(10_000) { document().get(Source.SERVER).await() }
      assertEquals(false, server.getBoolean("medications"))
    } finally {
      auth.signOut()
      runCatching {
        val db = FirebaseFirestore.getInstance(app)
        db.terminate().await()
        db.clearPersistence().await()
      }
      // Auth retains named apps in its emulator registry; deleting one breaks later emulator tests.
    }
  }

  /** Creates [caregiverUid]'s joined circle of [patientUid], as redeeming an invite leaves it. */
  private suspend fun joined(caregiverUid: String, patientUid: String, extra: String = "") {
    EmulatorTestData.replaceRawDocument(
        db.joined(caregiverUid, patientUid).parent.path,
        patientUid,
        """{"patientFirstName": {"stringValue": "Fictional"},
            "inviteCode": {"stringValue": "ABCDEFGHJK"},
            "joinedAt": {"timestampValue": "2030-01-01T12:00:00Z"}$extra}""",
    )
  }

  private suspend fun followed(caregiverUid: String = aliceUid) =
      withTimeout(10_000) { repository.observeFollowed(caregiverUid).first() }

  @Test
  fun aCaregiversChoices_areAllOnByDefault_andEachIsSavedForItsPatientOnly(): Unit = runBlocking {
    joined(aliceUid, "patient-b")
    joined(aliceUid, "patient-c", """, "remindEvents": {"stringValue": "no"}""")
    assertEquals(
        mapOf("patient-b" to NotificationPreferences(), "patient-c" to NotificationPreferences()),
        followed(),
    )
    repository.setFollowed(aliceUid, "patient-b", NotificationCategory.MEDICATIONS, false)
    repository.setFollowed(aliceUid, "patient-b", NotificationCategory.APPOINTMENTS, false)
    withTimeout(10_000) { db.waitForPendingWrites().await() }
    assertEquals(
        mapOf(
            "patient-b" to NotificationPreferences(appointments = false, medications = false),
            "patient-c" to NotificationPreferences(),
        ),
        followed(),
    )
    // The patient's own choices are separate
    assertEquals(NotificationPreferences(), current())
  }

  @Test
  fun aCaregiversOfflineChoice_returnsAtOnce_andSyncsWhenBackOnline(): Unit = runBlocking {
    joined(aliceUid, "patient-b")
    followed()
    db.disableNetwork().await()
    try {
      assertReturnsWithoutServer("setFollowed") {
        repository.setFollowed(aliceUid, "patient-b", NotificationCategory.EVENTS, false)
      }
      assertEquals(NotificationPreferences(events = false), followed()["patient-b"])
    } finally {
      db.enableNetwork().await()
    }
    withTimeout(10_000) { db.waitForPendingWrites().await() }
    val server = withTimeout(10_000) { db.joined(aliceUid, "patient-b").get(Source.SERVER).await() }
    assertEquals(false, server.getBoolean("remindEvents"))
  }

  @Test
  fun aChoiceForAPatientWhoRemovedTheCaregiver_isRejected_andReported(): Unit = runBlocking {
    joined(aliceUid, "patient-b")
    followed()
    EmulatorTestData.deleteRawDocument(db.joined(aliceUid, "patient-b").path)
    withTimeout(10_000) { repository.observeFollowed(aliceUid).first { it.isEmpty() } }
    assertEachRejectionIsReported(
        db,
        rejectedWrites,
        listOf(
            "a removed patient" to
                {
                  repository.setFollowed(aliceUid, "patient-b", NotificationCategory.EVENTS, false)
                }
        ),
    )
    assertEquals(emptyMap<String, NotificationPreferences>(), followed())
  }

  @Test
  fun readingAnotherCaregiversChoices_failsWithPermissionDenied(): Unit = runBlocking {
    val bobUid = EmulatorTestData.createUser("prefs-repo-bob")
    EmulatorTestData.signIn("prefs-repo-alice")
    try {
      followed(bobUid)
      fail("Expected PERMISSION_DENIED")
    } catch (e: FirebaseFirestoreException) {
      assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, e.code)
    }
  }

  /** A new Firestore instance of [app], connected to the emulator. */
  private fun connectedFirestore(app: FirebaseApp): FirebaseFirestore =
      FirebaseFirestore.getInstance(app).apply {
        useEmulator(FirebaseEmulator.HOST, FirebaseEmulator.FIRESTORE_PORT)
      }

  @Test
  fun aMissingOrMalformedField_staysOn(): Unit = runBlocking {
    // As an older or newer app version could have written, bypassing the app's repository
    EmulatorTestData.replaceRawDocument(
        "users/$aliceUid/${NotificationPreferencesRepositoryFirestore.COLLECTION}",
        NotificationPreferencesRepositoryFirestore.DOCUMENT,
        """{"appointments": {"booleanValue": false}, "events": {"stringValue": "no"},
            "summaryCard": {"stringValue": "off"}}""",
    )
    assertEquals(NotificationPreferences(appointments = false), current())
  }

  @Test
  fun theSummaryCard_isSavedOffline_withoutTouchingTheReminders(): Unit = runBlocking {
    repository.set(aliceUid, NotificationCategory.EVENTS, false)
    withTimeout(10_000) { db.waitForPendingWrites().await() }
    db.disableNetwork().await()
    try {
      assertReturnsWithoutServer("setSummaryCard") { repository.setSummaryCard(aliceUid, false) }
      assertEquals(NotificationPreferences(events = false, summaryCard = false), current())
    } finally {
      db.enableNetwork().await()
    }
    withTimeout(10_000) { db.waitForPendingWrites().await() }
    val server = withTimeout(10_000) { document().get(Source.SERVER).await() }
    assertEquals(false, server.getBoolean("summaryCard"))
    assertEquals(false, server.getBoolean("events"))
    assertEquals(null, server.get("appointments"))
  }

  @Test
  fun offlineChange_returnsAtOnce_showsRightAway_andSyncsWhenBackOnline(): Unit = runBlocking {
    val off = NotificationPreferences(events = false)
    db.disableNetwork().await()
    try {
      val observed =
          async(Dispatchers.IO) {
            withTimeout(10_000) { repository.observe(aliceUid).first { it == off } }
          }
      assertReturnsWithoutServer("set") {
        repository.set(aliceUid, NotificationCategory.EVENTS, false)
      }
      assertEquals(off, observed.await())
    } finally {
      db.enableNetwork().await()
    }
    withTimeout(10_000) { db.waitForPendingWrites().await() }
    val server = withTimeout(10_000) { document().get(Source.SERVER).await() }
    assertEquals(false, server.getBoolean("events"))
  }

  @Test
  fun readingAnotherUsersPreferences_failsWithPermissionDenied(): Unit = runBlocking {
    val bobUid = EmulatorTestData.createUser("prefs-repo-bob")
    EmulatorTestData.signIn("prefs-repo-alice")
    try {
      current(bobUid)
      fail("Expected PERMISSION_DENIED")
    } catch (e: FirebaseFirestoreException) {
      assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, e.code)
    }
  }

  @Test
  fun writingForAnotherUser_returns_isRejectedByTheServer_andReported(): Unit = runBlocking {
    val bobUid = EmulatorTestData.createUser("prefs-repo-bob")
    EmulatorTestData.signIn("prefs-repo-alice")

    assertEachRejectionIsReported(
        db,
        rejectedWrites,
        listOf(
            "bob's preferences" to
                {
                  repository.set(bobUid, NotificationCategory.APPOINTMENTS, false)
                }
        ),
    )

    EmulatorTestData.signIn("prefs-repo-bob")
    val server = withTimeout(10_000) { document(bobUid).get(Source.SERVER).await() }
    assertFalse("the rejected write must not be on the server", server.exists())
  }
}
