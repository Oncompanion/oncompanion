// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.notification

import com.github.se.oncompanion.model.appointment.Appointment
import com.github.se.oncompanion.model.appointment.AppointmentRepository
import com.github.se.oncompanion.model.appointment.AppointmentType
import com.github.se.oncompanion.model.appointment.FakeAppointmentRepository
import com.github.se.oncompanion.model.event.Event
import com.github.se.oncompanion.model.event.EventLookup
import com.github.se.oncompanion.model.event.EventRepository
import com.github.se.oncompanion.model.event.FakeEventRepository
import com.github.se.oncompanion.model.medication.FakeMedicationRepository
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.note.FakeNoteRepository
import com.github.se.oncompanion.model.note.Note
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.symptom.FakeSymptomRepository
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomRepository
import com.github.se.oncompanion.model.symptom.SymptomType
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/** Tests of [ObserveCircleItems]. */
@OptIn(ExperimentalCoroutinesApi::class)
class ObserveCircleItemsTest {

  private val uid = "alex"
  private val now = Instant.parse("2026-10-03T07:30:00Z")
  private val day = LocalDate.of(2026, 10, 10)

  private val medications = FakeMedicationRepository()
  private val symptoms = FakeSymptomRepository(clock = { now })
  private val appointments = FakeAppointmentRepository()
  private val yoga =
      Event(
          id = "yoga",
          title = "Gentle yoga for patients",
          place = "Wellness center",
          startDateTime = LocalDateTime.of(day, LocalTime.of(10, 0)),
          summary = "Yoga",
          description = "Gentle yoga",
      )
  private val events = FakeEventRepository(events = listOf(yoga))
  private val notes = FakeNoteRepository()

  private fun notification(kind: NotificationKind, itemId: String) =
      CircleNotification(
          kind = kind,
          itemId = itemId,
          actorUid = "marc",
          actorFirstName = "Marc",
          createdAt = now,
      )

  private val prescription =
      Prescription(id = "presc-1", prescribedOn = day, medications = emptyList(), addedBy = "marc")
  private val nausea =
      SymptomEntry(id = "sym-1", types = listOf(SymptomType.NAUSEA), occurredAt = now)
  private val bloodTest =
      Appointment(
          id = "appt-1",
          title = "Blood test",
          scheduledAt = now,
          type = AppointmentType.CONSULTATION,
      )

  private val all =
      listOf(
          notification(NotificationKind.PRESCRIPTION_ADDED, "presc-1"),
          notification(NotificationKind.SYMPTOM_LOGGED, "sym-1"),
          notification(NotificationKind.APPOINTMENT_ADDED, "appt-1"),
          notification(NotificationKind.EVENT_CONFIRMED, "yoga"),
      )

  private fun observe(
      notifications: Flow<List<CircleNotification>>,
      symptoms: SymptomRepository = this.symptoms,
      appointments: AppointmentRepository = this.appointments,
      events: EventRepository = this.events,
  ) = ObserveCircleItems(medications, symptoms, appointments, events, notes)(uid, notifications)

  @Test
  fun eachNotification_getsItsOwnItem_byItsId() = runTest {
    medications.seed(uid, prescription)
    symptoms.seed(uid, nausea)
    appointments.seed(uid, bloodTest)

    val (shown, items) = observe(MutableStateFlow(all)).first()

    assertEquals(all, shown)
    assertEquals(
        mapOf(
            all[0].id to CircleItem.OfPrescription(medications.prescriptionsOf(uid).single()),
            all[1].id to CircleItem.OfSymptom(symptoms.symptoms(uid).single()),
            all[2].id to CircleItem.OfAppointment(appointments.appointments(uid).single()),
            all[3].id to CircleItem.OfEvent(yoga),
        ),
        items,
    )
  }

  /**
   * The item is found by its section, whatever was done to it: an edit's item as it is now, a
   * deletion's while it is still on the phone, a removed registration's event from the catalogue.
   */
  @Test
  fun anEditADeletionOrARemoval_getsItsItem_asAnAdditionDoes() = runTest {
    medications.seed(uid, prescription)
    symptoms.seed(uid, nausea)
    appointments.seed(uid, bloodTest)
    val news =
        listOf(
            notification(NotificationKind.PRESCRIPTION_EDITED, "presc-1"),
            notification(NotificationKind.SYMPTOM_EDITED, "sym-1"),
            notification(NotificationKind.APPOINTMENT_EDITED, "appt-1"),
            notification(NotificationKind.PRESCRIPTION_DELETED, "presc-1"),
            notification(NotificationKind.SYMPTOM_DELETED, "sym-1"),
            notification(NotificationKind.APPOINTMENT_DELETED, "appt-1"),
            notification(NotificationKind.REGISTRATION_REMOVED, "yoga"),
        )

    val (_, items) = observe(MutableStateFlow(news)).first()

    val prescribed = CircleItem.OfPrescription(medications.prescriptionsOf(uid).single())
    val logged = CircleItem.OfSymptom(symptoms.symptoms(uid).single())
    val planned = CircleItem.OfAppointment(appointments.appointments(uid).single())
    assertEquals(
        listOf(prescribed, logged, planned, prescribed, logged, planned, CircleItem.OfEvent(yoga)),
        news.map { items[it.id] },
    )
  }

  @Test
  fun anItemThatNoLongerExists_isNull_forEachKind() = runTest {
    // Nothing seeded: every item was deleted, the server says the event doesn't exist, and the
    // note expired
    val gone =
        (all + notification(NotificationKind.NOTE_SENT, "note-1")).map {
          if (it.kind == NotificationKind.EVENT_CONFIRMED) it.copy(itemId = "x") else it
        }

    val (_, items) = observe(MutableStateFlow(gone)).first()

    assertEquals(gone.associate { it.id to null }, items)
  }

  @Test
  fun anItemChanging_orDeleted_isFollowedLive() = runTest {
    symptoms.seed(uid, nausea)
    appointments.seed(uid, bloodTest)
    val seen = mutableListOf<Map<String, CircleItem?>>()
    backgroundScope.launch {
      observe(MutableStateFlow(all.subList(1, 3))).collect { seen += it.second }
    }
    runCurrent()

    appointments.updateAppointment(uid, appointments.appointments(uid).single().copy(title = "MRI"))
    runCurrent()
    symptoms.deleteSymptom(uid, "sym-1")
    runCurrent()

    val last = seen.last()
    assertEquals(null, last[all[1].id])
    assertEquals("MRI", (last[all[2].id] as CircleItem.OfAppointment).appointment.title)
  }

  @Test
  fun thePatientsItems_areReadFromTheStart_notOnceANotificationArrives() = runTest {
    // So a caregiver's symptom reaches the phone with its notification, as a prescription does
    var symptomReads = 0
    var appointmentReads = 0
    val countingSymptoms =
        object : SymptomRepository by symptoms {
          override fun observeSymptoms(uid: String) =
              symptoms.observeSymptoms(uid).also { symptomReads++ }
        }
    val countingAppointments =
        object : AppointmentRepository by appointments {
          override fun observeAppointments(uid: String) =
              appointments.observeAppointments(uid).also { appointmentReads++ }
        }
    val notifications = MutableStateFlow(emptyList<CircleNotification>())
    backgroundScope.launch {
      observe(notifications, countingSymptoms, countingAppointments).collect {}
    }
    runCurrent()
    assertEquals(1 to 1, symptomReads to appointmentReads)

    symptoms.seed(uid, nausea)
    notifications.value = listOf(all[1])
    runCurrent()
    notifications.value = all.subList(1, 3)
    runCurrent()

    // The same reads go on: none starts again for a new notification
    assertEquals(1 to 1, symptomReads to appointmentReads)
  }

  @Test
  fun anEventNotOnThePhoneYet_isPending_notGone_untilItArrives() = runTest {
    val lookup = MutableStateFlow<EventLookup>(EventLookup.NotOnPhone)
    val offline =
        object : EventRepository by events {
          override fun observeEvent(id: String) = lookup
        }
    val seen = mutableListOf<CircleItem?>()
    backgroundScope.launch {
      observe(MutableStateFlow(listOf(all[3])), events = offline).collect {
        seen += it.second[all[3].id]
      }
    }
    runCurrent()
    assertEquals(CircleItem.EventPending, seen.last())

    // The connection returns
    lookup.value = EventLookup.Found(yoga)
    runCurrent()
    assertEquals(CircleItem.OfEvent(yoga), seen.last())
  }

  @Test
  fun noNotification_isAnEmptyMap() = runTest {
    val (_, items) = observe(MutableStateFlow(emptyList())).first()

    assertEquals(emptyMap<String, CircleItem?>(), items)
  }

  @Test
  fun aReadThatFails_failsTheFlow() = runTest {
    symptoms.observeError = IOException("refused")

    assertThrows(IOException::class.java) {
      runBlocking { observe(MutableStateFlow(listOf(all[1]))).first() }
    }
  }

  @Test
  fun aNote_showsOnceItArrives_andIsGoneOnceItExpires() = runTest {
    val note = Note(id = "note-1", text = "Thinking of you today", senderUid = "marc", sentAt = now)
    val sent = notification(NotificationKind.NOTE_SENT, note.id)
    // Another kind's item with the same ID is not the note
    val logged = notification(NotificationKind.SYMPTOM_LOGGED, note.id)
    val seen = mutableListOf<Map<String, CircleItem?>>()
    backgroundScope.launch {
      observe(MutableStateFlow(listOf(sent, logged))).collect { seen += it.second }
    }
    runCurrent()
    // Its notification came first: the note is on its way
    assertEquals(null, seen.last()[sent.id])

    notes.seed(uid, note)
    runCurrent()
    assertEquals(CircleItem.OfNote(note), seen.last()[sent.id])
    assertEquals(null, seen.last()[logged.id])

    notes.expire(uid, note.id)
    runCurrent()
    assertEquals(null, seen.last()[sent.id])
  }

  @Test
  fun aNotesReadThatFails_failsTheFlow() = runTest {
    notes.observeError = IOException("refused")

    assertThrows(IOException::class.java) { runBlocking { observe(MutableStateFlow(all)).first() } }
  }
}
