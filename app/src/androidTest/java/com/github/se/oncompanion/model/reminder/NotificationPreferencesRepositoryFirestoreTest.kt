// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.reminder

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.assertEachRejectionIsReported
import com.github.se.oncompanion.utils.assertReturnsWithoutServer
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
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
  fun theAppsRepository_savesInFirestore(): Unit = runBlocking {
    val off = NotificationPreferences(medications = false)
    NotificationPreferencesRepositoryProvider.repository.set(aliceUid, off)
    assertEquals(off, withTimeout(10_000) { repository.observe(aliceUid).first { it == off } })
  }

  @Test
  fun nothingSaved_meansEverythingOn(): Unit = runBlocking {
    assertEquals(NotificationPreferences(), current())
  }

  @Test
  fun eachChoice_isSavedOnItsOwn_andReadBack(): Unit = runBlocking {
    val cases =
        listOf(
            NotificationPreferences(appointments = false),
            NotificationPreferences(events = false),
            NotificationPreferences(medications = false),
            NotificationPreferences(),
        )
    for (preferences in cases) {
      repository.set(aliceUid, preferences)
      withTimeout(10_000) { db.waitForPendingWrites().await() }
      assertEquals(preferences, current())
    }
  }

  @Test
  fun aMissingOrMalformedField_staysOn(): Unit = runBlocking {
    // As an older or newer app version could have written, bypassing the app's repository
    EmulatorTestData.replaceRawDocument(
        "users/$aliceUid/${NotificationPreferencesRepositoryFirestore.COLLECTION}",
        NotificationPreferencesRepositoryFirestore.DOCUMENT,
        """{"appointments": {"booleanValue": false}, "events": {"stringValue": "no"}}""",
    )
    assertEquals(NotificationPreferences(appointments = false), current())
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
      assertReturnsWithoutServer("set") { repository.set(aliceUid, off) }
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
                  repository.set(bobUid, NotificationPreferences(appointments = false))
                }
        ),
    )

    EmulatorTestData.signIn("prefs-repo-bob")
    val server = withTimeout(10_000) { document(bobUid).get(Source.SERVER).await() }
    assertFalse("the rejected write must not be on the server", server.exists())
  }
}
