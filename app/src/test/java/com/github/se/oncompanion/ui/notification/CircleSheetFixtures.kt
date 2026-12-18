// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.notification

import com.github.se.oncompanion.domain.notification.ObserveCircleItems
import com.github.se.oncompanion.model.appointment.FakeAppointmentRepository
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CareCircleMember
import com.github.se.oncompanion.model.carecircle.FakeCareCircleInviteRepository
import com.github.se.oncompanion.model.carecircle.FakeCareCircleRepository
import com.github.se.oncompanion.model.event.FakeEventRepository
import com.github.se.oncompanion.model.medication.FakeMedicationRepository
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.note.FakeNoteRepository
import com.github.se.oncompanion.model.note.Note
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.ClearedNotifications
import com.github.se.oncompanion.model.notification.ClearedNotificationsInMemory
import com.github.se.oncompanion.model.notification.FakeNotificationRepository
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.symptom.FakeSymptomRepository
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.runBlocking

/** The patient whose circle [circleSheetViewModel] reads. */
internal const val CIRCLE_PATIENT = "alex"

/**
 * A "Your circle" ViewModel on fakes, for [CIRCLE_PATIENT] signed in: [members] in the circle, and
 * each prescription in [added] added by Marc, each symptom entry in [logged] logged by Sophie and
 * each note in [sent] sent by Marc, a minute before [now], not seen yet; [notes] holds the notes.
 * Read on a [clock] at [now] unless given, with the cards cleared in [cleared], empty unless given.
 */
internal fun circleSheetViewModel(
    now: Instant,
    clock: Clock = Clock.fixed(now, ZoneId.systemDefault()),
    members: List<CareCircleMember> = listOf(CareCircleMember("marc", "Marc")),
    added: List<Prescription> = emptyList(),
    medications: FakeMedicationRepository = FakeMedicationRepository(),
    logged: List<SymptomEntry> = emptyList(),
    sent: List<Note> = emptyList(),
    notes: FakeNoteRepository = FakeNoteRepository(),
    cleared: ClearedNotifications = ClearedNotificationsInMemory(),
): CircleSheetViewModel {
  val auth = FakeAuthRepository(onSignIn = { AuthUser(uid = it) })
  runBlocking { auth.signInWithGoogle(CIRCLE_PATIENT) }
  val circle = FakeCareCircleRepository()
  circle.setMembers(CIRCLE_PATIENT, members)
  val notifications = FakeNotificationRepository { now }
  for (prescription in added) {
    medications.seed(CIRCLE_PATIENT, prescription)
    notifications.deliver(
        CIRCLE_PATIENT,
        CircleNotification(
            kind = NotificationKind.PRESCRIPTION_ADDED,
            itemId = prescription.id,
            actorUid = "marc",
            actorFirstName = "Marc",
            createdAt = now.minusSeconds(60),
        ),
    )
  }
  val symptoms = FakeSymptomRepository()
  for (entry in logged) {
    symptoms.seed(CIRCLE_PATIENT, entry)
    notifications.deliver(
        CIRCLE_PATIENT,
        CircleNotification(
            kind = NotificationKind.SYMPTOM_LOGGED,
            itemId = entry.id,
            actorUid = "sophie",
            actorFirstName = "Sophie",
            createdAt = now.minusSeconds(60),
        ),
    )
  }
  for (note in sent) {
    notes.seed(CIRCLE_PATIENT, note)
    notifications.deliver(
        CIRCLE_PATIENT,
        CircleNotification(
            kind = NotificationKind.NOTE_SENT,
            itemId = note.id,
            actorUid = "marc",
            actorFirstName = "Marc",
            createdAt = now.minusSeconds(60),
        ),
    )
  }
  return CircleSheetViewModel(
      notifications,
      circle,
      FakeCareCircleInviteRepository(),
      ObserveCircleItems(
          medications,
          symptoms,
          FakeAppointmentRepository(),
          FakeEventRepository(events = emptyList()),
          notes,
      ),
      auth,
      clock,
      cleared,
  )
}
