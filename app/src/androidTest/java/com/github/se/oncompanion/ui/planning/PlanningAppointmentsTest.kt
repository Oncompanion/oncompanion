// Co-authored-by: Claude Code <noreply@anthropic.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.ui.planning

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.github.se.oncompanion.model.appointment.Appointment
import com.github.se.oncompanion.model.appointment.AppointmentRepositoryFirestore
import com.github.se.oncompanion.model.appointment.AppointmentType
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.navigation.AppNavHost
import com.github.se.oncompanion.ui.navigation.Route
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.awaitDisplayed
import com.github.se.oncompanion.utils.awaitScrolledTo
import com.github.se.oncompanion.utils.noonOn
import com.google.firebase.firestore.Source
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Checks that production calendar wiring displays the appointment repository's offline cache. */
@RunWith(AndroidJUnit4::class)
class PlanningAppointmentsTest {
  @get:Rule val compose = createComposeRule()

  /** Restores the shared emulator connection after exercising offline observation. */
  @After
  fun tearDown(): Unit = runBlocking {
    FirebaseEmulator.firestore.enableNetwork().await()
    EmulatorTestData.signOut()
  }

  /** Reads and confirms deletion offline through production wiring, then synchronizes removal. */
  @Test
  fun cachedAppointmentAppearsThroughDefaultPlanningWiringOffline() {
    val db = FirebaseEmulator.firestore
    val repository = AppointmentRepositoryFirestore(db)
    val today = LocalDate.now()
    // Planning starts from this clock, so a run crossing midnight can't open it on another day
    val clock = noonOn(today)
    runBlocking {
      withTimeout(10_000) {
        db.enableNetwork().await()
        val uid = EmulatorTestData.createUser("planning-appointment-owner")
        repository.addAppointment(
            uid,
            Appointment(
                title = "Offline consultation",
                type = AppointmentType.CONSULTATION,
                scheduledAt = today.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant(),
                location = "HUG",
                notes = "Bring appointment documents",
            ),
        )
        db.waitForPendingWrites().await()
        // Prime the same ordered query used by appointment observation before disconnecting.
        db.collection("users")
            .document(uid)
            .collection("appointments")
            .orderBy("scheduledAt")
            .get(Source.SERVER)
            .await()
        db.disableNetwork().await()
      }
    }
    // No provider is replaced: the app's own repositories read the emulator
    compose.setContent {
      OncompanionTheme { AppNavHost(startRoute = Route.PLANNING, clock = clock) }
    }
    awaitPlanning()
    awaitRow("Offline consultation")
    compose.onNodeWithText("Offline consultation").assertIsDisplayed()
    // The clock says noon, when it starts: its row says so instead of its place
    compose.onNodeWithText("Happening now", substring = true).assertIsDisplayed()
    // Keep the populated offline agenda as a device-rendered artifact for the PR review.
    val context = ApplicationProvider.getApplicationContext<Context>()
    File(context.cacheDir, "planning-appointments-offline.png").outputStream().use {
      compose
          .onRoot()
          .captureToImage()
          .asAndroidBitmap()
          .compress(Bitmap.CompressFormat.PNG, 100, it)
    }
    // The same cached document remains readable in details without reconnecting.
    compose.onNodeWithText("Offline consultation").performClick()
    compose.awaitDisplayed(hasText("Bring appointment documents"))
    compose.onNodeWithTag(C.Tag.appointment_detail_screen).assertIsDisplayed()
    compose.onNodeWithText("Bring appointment documents").assertIsDisplayed()
    File(context.cacheDir, "appointment-details-offline.png").outputStream().use {
      compose
          .onRoot()
          .captureToImage()
          .asAndroidBitmap()
          .compress(Bitmap.CompressFormat.PNG, 100, it)
    }
    compose.onNodeWithTag(C.Tag.appointment_back).performClick()
    awaitPlanning()
    awaitRow("Offline consultation")
    compose.onNodeWithText("Offline consultation").assertIsDisplayed()
    compose.onNodeWithText("Offline consultation").performClick()
    compose.awaitDisplayed(hasTestTag(C.Tag.appointment_detail_delete_button))
    compose.onNodeWithTag(C.Tag.appointment_detail_delete_button).performClick()
    compose.awaitDisplayed(hasTestTag(C.Tag.appointment_delete_dialog))
    compose.onNodeWithTag(C.Tag.appointment_delete_dialog).assertIsDisplayed()
    // Keep an unmodified native screenshot of the destructive-action confirmation for review.
    File(context.cacheDir, "appointment-delete-confirmation.png").outputStream().use {
      InstrumentationRegistry.getInstrumentation()
          .uiAutomation
          .takeScreenshot()
          .compress(Bitmap.CompressFormat.PNG, 100, it)
    }
    compose.onNodeWithTag(C.Tag.appointment_delete_cancel).performClick()
    compose.awaitDisplayed(hasText("Bring appointment documents"))
    compose.onNodeWithText("Bring appointment documents").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.appointment_detail_delete_button).performClick()
    compose.awaitDisplayed(hasTestTag(C.Tag.appointment_delete_confirm))
    compose.onNodeWithTag(C.Tag.appointment_delete_confirm).performClick()
    awaitPlanning()
    compose.waitUntil("the deleted appointment to leave Planning", 10_000) {
      compose.onAllNodes(hasText("Offline consultation")).fetchSemanticsNodes().isEmpty()
    }
    compose.onNodeWithTag(C.Tag.planning_screen).assertIsDisplayed()
    compose.onNodeWithText("Offline consultation").assertDoesNotExist()
    runBlocking {
      withTimeout(10_000) {
        val uid = requireNotNull(FirebaseEmulator.auth.currentUser).uid
        val documents = db.collection("users").document(uid).collection("appointments")
        assertEquals(0, documents.get(Source.CACHE).await().size())
        db.enableNetwork().await()
        db.waitForPendingWrites().await()
        assertEquals(0, documents.get(Source.SERVER).await().size())
      }
    }
  }

  /** Confirms the actual form enqueues offline and its new row appears before reconnecting. */
  @Test
  fun formCreatesAppointmentAndReturnsToPlanningOffline() {
    val db = FirebaseEmulator.firestore
    val uid = runBlocking {
      withTimeout(10_000) {
        db.enableNetwork().await()
        val patient = EmulatorTestData.createUser("appointment-form-owner")
        db.collection("users")
            .document(patient)
            .collection("appointments")
            .orderBy("scheduledAt")
            .get(Source.SERVER)
            .await()
        db.disableNetwork().await()
        patient
      }
    }
    // Planning starts from noon, when the form's time picker starts too: the new row's status is
    // known whenever the test runs
    val clock = noonOn(LocalDate.now())
    compose.setContent {
      OncompanionTheme { AppNavHost(startRoute = Route.PLANNING, clock = clock) }
    }
    awaitPlanning()
    compose.onNodeWithTag(C.Tag.planning_add).performClick()
    compose.awaitDisplayed(hasTestTag(C.Tag.appointment_title))
    compose.onNodeWithTag(C.Tag.appointment_title).performTextInput("Offline form visit")
    compose.onNodeWithTag(C.Tag.appointment_time).performClick()
    compose.awaitDisplayed(hasTestTag(C.Tag.appointment_confirm))
    compose.onNodeWithTag(C.Tag.appointment_confirm).performClick()
    compose.onNodeWithTag(C.Tag.appointment_location).performScrollTo().performTextInput("Room 12")
    // The form scrolls above the IME; avoid Espresso's separate window-focus-dependent dismissal.
    compose.onNodeWithTag(C.Tag.appointment_save).performScrollTo().performClick()
    awaitPlanning()
    compose.awaitDisplayed(hasText("Offline form visit"))
    compose.onNodeWithText("Offline form visit").assertIsDisplayed()
    // Its row says "Happening now" in place of the place; the place is checked saved below
    compose.onNodeWithText("Happening now", substring = true).assertIsDisplayed()
    runBlocking {
      withTimeout(10_000) {
        val query = db.collection("users").document(uid).collection("appointments")
        val local = query.get(Source.CACHE).await().documents.single()
        assertEquals("Room 12", local.getString("location"))
        // Offline completion is already verified; now check synchronization to emulator only.
        db.enableNetwork().await()
        db.waitForPendingWrites().await()
        assertEquals(local.id, query.get(Source.SERVER).await().documents.single().id)
      }
    }
  }

  // On a small phone the header can leave the row half under the bottom bar, where a tap misses
  // it: scroll it fully into the list before waiting for it.
  private fun awaitRow(title: String) {
    compose.awaitScrolledTo(C.Tag.planning_list, hasText(title))
    compose.awaitDisplayed(hasText(title))
  }

  // An empty agenda is meaningful only after observation finishes without an error.
  private fun awaitPlanning() {
    compose.waitUntil("Planning to finish loading successfully", 10_000) {
      compose.onNodeWithTag(C.Tag.planning_screen).isDisplayed() &&
          compose.onAllNodes(hasTestTag(C.Tag.planning_loading)).fetchSemanticsNodes().isEmpty() &&
          compose.onAllNodes(hasTestTag(C.Tag.planning_error)).fetchSemanticsNodes().isEmpty()
    }
  }
}
