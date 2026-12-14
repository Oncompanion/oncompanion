// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.session

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.model.user.UserProfile
import com.github.se.oncompanion.model.user.UserProfileRepositoryFirestore
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.assertReturnsWithoutServer
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests of [SyncStatusFirestore] on the Firestore emulator: a change saved offline through a
 * repository (so through [SessionAccess]) is pending until the network is back and the server has
 * it, and the end of the session forgets it.
 */
@RunWith(AndroidJUnit4::class)
class SyncStatusFirestoreOfflineTest {
  private val db
    get() = FirebaseEmulator.firestore

  private val appSyncStatus = SyncStatusProvider.syncStatus
  private lateinit var status: SyncStatusFirestore
  private lateinit var profiles: UserProfileRepositoryFirestore
  private lateinit var uid: String

  @Before
  fun setUp(): Unit = runBlocking {
    EmulatorTestData.signOut()
    db.enableNetwork().await()
    uid = EmulatorTestData.createUser("sync")
    status = SyncStatusFirestore(db)
    SyncStatusProvider.syncStatus = status
    profiles = UserProfileRepositoryFirestore(db)
  }

  @After
  fun tearDown(): Unit = runBlocking {
    SessionAccess.reopen()
    SyncStatusProvider.syncStatus = appSyncStatus
    db.enableNetwork().await()
    FirebaseEmulator.auth.signOut()
  }

  private suspend fun saveOffline() {
    db.disableNetwork().await()
    assertReturnsWithoutServer("createProfile") {
      profiles.createProfile(UserProfile(uid, Role.PATIENT, "Sam"))
    }
  }

  @Test
  fun aChangeSavedOfflineIsPendingUntilTheServerHasIt(): Unit = runBlocking {
    saveOffline()
    assertEquals(SyncState.PENDING, status.state.value)

    db.enableNetwork().await()
    withTimeout(10_000) { status.state.first { it == SyncState.SYNCED } }
    assertEquals("Sam", profiles.getProfile(uid)?.firstName)
  }

  @Test
  fun endingTheSessionForgetsTheChangeStillWaiting(): Unit = runBlocking {
    saveOffline()
    assertEquals(SyncState.PENDING, status.state.value)

    SessionAccess.block()
    assertEquals(SyncState.SYNCED, status.state.value)
  }
}
