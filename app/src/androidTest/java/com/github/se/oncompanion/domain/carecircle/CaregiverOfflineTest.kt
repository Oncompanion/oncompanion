// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.carecircle

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.domain.notification.NotifyThePatient
import com.github.se.oncompanion.model.appointment.Appointment
import com.github.se.oncompanion.model.appointment.AppointmentRepositoryFirestore
import com.github.se.oncompanion.model.appointment.AppointmentType
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryFirestore
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.notification.NotificationRepositoryFirestore
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomRepositoryFirestore
import com.github.se.oncompanion.model.symptom.SymptomRepositoryProvider
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.assertReturnsWithoutServer
import com.google.firebase.firestore.Source
import java.time.Instant
import java.util.UUID
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Checks on the Firebase emulators that a caregiver keeps what a patient shares with them while
 * offline: the access and the data already read come from the device, and the patient's changes
 * arrive once the connection is back. What the caregiver adds offline after losing the right to is
 * undone and reported once back online, so they are told it wasn't saved.
 */
@RunWith(AndroidJUnit4::class)
class CaregiverOfflineTest {

  private val db
    get() = FirebaseEmulator.firestore

  private val runId = UUID.randomUUID().toString()
  private val firstSymptom = "offline-first-$runId"
  private val laterSymptom = "offline-later-$runId"
  private lateinit var aliceUid: String
  private lateinit var carolUid: String

  @Before
  fun setUp(): Unit = runBlocking {
    EmulatorTestData.signOut()
    db.enableNetwork().await()
    aliceUid = EmulatorTestData.createUser("offline-alice")
    // Carol, the caregiver, stays signed in
    carolUid = EmulatorTestData.createUser("offline-carol")
    EmulatorTestData.createProfile("CAREGIVER", "Carol")
    // Alice logged a symptom and shares Symptoms with carol (from her own device)
    createSymptom(firstSymptom)
    aliceSharesSymptoms(canAdd = false)
  }

  /** Alice shares Symptoms with carol, and lets her add to them when [canAdd] (bypassing rules). */
  private suspend fun aliceSharesSymptoms(canAdd: Boolean) =
      EmulatorTestData.replaceRawDocument(
          "users/$aliceUid/${CareCircleRepositoryFirestore.COLLECTION}",
          carolUid,
          """{"firstName": {"stringValue": "Carol"},
              "relationship": {"stringValue": "SISTER"},
              "permissions": {"arrayValue": {"values": [{"stringValue": "SYMPTOMS"},{"stringValue": "PLANNING"}]}},
              "canAdd": {"arrayValue": {"values": [${if (canAdd) """{"stringValue": "SYMPTOMS"},{"stringValue": "PLANNING"}""" else ""}]}},
              "addedAt": {"timestampValue": "2026-08-14T09:30:00Z"}}""",
      )

  @After
  fun tearDown(): Unit = runBlocking {
    db.enableNetwork().await()
    EmulatorTestData.signOut()
  }

  private suspend fun createSymptom(id: String) =
      EmulatorTestData.createRawDocument(
          "users/$aliceUid/${SymptomRepositoryFirestore.COLLECTION}",
          id,
          """{"types": {"arrayValue": {"values": [{"stringValue": "FATIGUE"}]}},
              "occurredAt": {"timestampValue": "2026-08-14T09:00:00Z"},
              "createdAt": {"timestampValue": "2026-08-14T09:30:00Z"}}""",
      )

  /** Waits until carol may read alice's symptoms and sees the symptom [id] in them. */
  private suspend fun carolSees(id: String) {
    ResolveSectionAccess()(CarePermission.SYMPTOMS, aliceUid).first { it is SectionAccess.Readable }
    SymptomRepositoryProvider.repository.observeSymptoms(aliceUid).first { entries ->
      entries.any { it.id == id }
    }
  }

  @Test
  fun sharedSymptoms_stayReadableOffline_andRefreshOnceOnline(): Unit = runBlocking {
    // Read once online, so the access and the journal are on the device
    withTimeout(10.seconds) { carolSees(firstSymptom) }

    db.disableNetwork().await()
    // Offline: the same access and entries, from the device only
    withTimeout(5.seconds) { carolSees(firstSymptom) }

    // Alice logs another symptom meanwhile; carol gets it once back online
    createSymptom(laterSymptom)
    db.enableNetwork().await()
    withTimeout(10.seconds) { carolSees(laterSymptom) }
  }

  @Test
  fun additionsWithCachedGrantsRollBackAfterServerRevocation(): Unit = runBlocking {
    aliceSharesSymptoms(canAdd = true)
    val rejectedWrites = RejectedWrites()
    val symptoms = SymptomRepositoryFirestore(db, rejectedWrites)
    val appointments = AppointmentRepositoryFirestore(db, rejectedWrites)
    val notify = NotifyThePatient(NotificationRepositoryFirestore(db))
    // Confirm the add grant reached the cache before disconnecting.
    withTimeout(10.seconds) {
      ResolveSectionAccess()(CarePermission.SYMPTOMS, aliceUid).first {
        it is SectionAccess.Readable && it.canAdd
      }
    }
    db.disableNetwork().await()
    // This REST update finishes before either write can reach the server.
    aliceSharesSymptoms(canAdd = false)
    val ids = mutableListOf<Pair<String, String>>()
    assertReturnsWithoutServer("Revoked caregiver additions") {
      for (kind in listOf(NotificationKind.SYMPTOM_LOGGED, NotificationKind.APPOINTMENT_ADDED)) {
        val id =
            notify.saveThenNotify(aliceUid, kind, carolUid, "Carol") {
              if (kind == NotificationKind.SYMPTOM_LOGGED)
                  symptoms.addSymptom(
                      aliceUid,
                      SymptomEntry(
                          types = listOf(SymptomType.NAUSEA),
                          occurredAt = Instant.now(),
                          addedBy = carolUid,
                          addedByName = "Carol",
                      ),
                  )
              else
                  appointments.addAppointment(
                      aliceUid,
                      Appointment(
                          title = "Blood test",
                          scheduledAt = Instant.now(),
                          type = AppointmentType.CONSULTATION,
                          addedBy = carolUid,
                          addedByName = "Carol",
                      ),
                  )
            }
        val collection = if (kind == NotificationKind.SYMPTOM_LOGGED) "symptoms" else "appointments"
        ids += collection to id
        org.junit.Assert.assertTrue(
            db.document("users/$aliceUid/$collection/$id").get(Source.CACHE).await().exists()
        )
      }
    }
    db.enableNetwork().await()
    withTimeout(10.seconds) { rejectedWrites.unseen.first { it == 2 } }
    db.waitForPendingWrites().await()
    for ((collection, id) in ids) {
      assertFalse(
          db.collection("users/$aliceUid/$collection").get(Source.CACHE).await().documents.any {
            it.id == id
          }
      )
    }
    // Check as the patient so notification reads are authorized by the real rules.
    EmulatorTestData.signIn("offline-alice")
    for ((collection, id) in ids) {
      assertFalse(
          db.document("users/$aliceUid/$collection/$id").get(Source.SERVER).await().exists()
      )
      val kind =
          if (collection == "symptoms") NotificationKind.SYMPTOM_LOGGED
          else NotificationKind.APPOINTMENT_ADDED
      val notification = db.document("users/$aliceUid/notifications/${kind.name}_$id")
      assertFalse(notification.get(Source.SERVER).await().exists())
    }
  }
}
