// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.common

import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.AppHostActivity
import com.github.se.oncompanion.R
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomRepositoryFirestore
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.navigation.AppNavHost
import com.github.se.oncompanion.ui.navigation.Route
import com.github.se.oncompanion.ui.navigation.Tab
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.EndToEndTestDriver
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.assertReturnsWithoutServer
import com.google.firebase.firestore.Source
import java.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Tests of [SyncStatusLine] in the real app on the Firebase emulators: a change saved offline
 * through a repository shows the line on every main tab, through the app's own sync status and
 * navigation, until the server has it.
 */
@RunWith(AndroidJUnit4::class)
class SyncStatusLineAppTest {
  // AppHostActivity sets its content again when Android relaunches it, so the app comes back
  @get:Rule val compose = createAndroidComposeRule<AppHostActivity>()

  // The screens read Firestore's cache on its own threads, which Compose's idling doesn't wait for
  private val ui = EndToEndTestDriver(compose)
  private val db
    get() = FirebaseEmulator.firestore

  private lateinit var uid: String

  @Before
  fun setUp(): Unit = runBlocking {
    EmulatorTestData.signOut()
    db.enableNetwork().await()
    uid = EmulatorTestData.createUser("sync-line")
    EmulatorTestData.createProfile("PATIENT", "Sam")
  }

  @After
  fun tearDown(): Unit = runBlocking {
    db.enableNetwork().await()
    AppHostActivity.content.value = {}
    EmulatorTestData.signOut()
  }

  @Test
  fun aChangeSavedOffline_showsTheLineOnEachMainTab_untilTheServerHasIt() {
    val message = compose.activity.getString(R.string.sync_status_pending)
    val line = hasTestTag(C.Tag.sync_status_line) and hasText(message)
    compose.runOnUiThread {
      AppHostActivity.content.value = {
        OncompanionTheme { AppNavHost(startRoute = Route.OVERVIEW) }
      }
    }
    ui.tag(Tab.OVERVIEW.testTag)
    assertTrue("Nothing waits to sync yet", !ui.exists(hasTestTag(C.Tag.sync_status_line)))

    val id = runBlocking {
      db.disableNetwork().await()
      var id = ""
      assertReturnsWithoutServer("addSymptom") {
        id =
            SymptomRepositoryFirestore(db, RejectedWrites())
                .addSymptom(
                    uid,
                    SymptomEntry(
                        types = listOf(SymptomType.FATIGUE),
                        occurredAt = Instant.parse("2026-10-05T08:00:00Z"),
                        notes = "Tired",
                    ),
                )
      }
      id
    }
    ui.waitFor(line, failure = "On Overview:")
    for (tab in listOf(Tab.PLANNING, Tab.PRESCRIPTIONS, Tab.EVENTS, Tab.OVERVIEW)) {
      ui.tag(tab.testTag).performClick()
      ui.waitFor(line, failure = "On ${tab.name}:")
    }

    runBlocking { db.enableNetwork().await() }
    ui.waitFor(hasTestTag(C.Tag.sync_status_line), gone = true, failure = "Once back online:")
    val onServer = runBlocking {
      withTimeout(10_000) {
        db.collection("users")
            .document(uid)
            .collection("symptoms")
            .document(id)
            .get(Source.SERVER)
            .await()
      }
    }
    assertTrue("The line went away before the server had the symptom", onServer.exists())
  }
}
