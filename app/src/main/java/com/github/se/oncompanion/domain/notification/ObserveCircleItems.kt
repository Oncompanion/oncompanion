// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.notification

import com.github.se.oncompanion.model.appointment.Appointment
import com.github.se.oncompanion.model.appointment.AppointmentRepository
import com.github.se.oncompanion.model.appointment.AppointmentRepositoryProvider
import com.github.se.oncompanion.model.event.Event
import com.github.se.oncompanion.model.event.EventLookup
import com.github.se.oncompanion.model.event.EventRepository
import com.github.se.oncompanion.model.event.EventRepositoryProvider
import com.github.se.oncompanion.model.medication.MedicationRepository
import com.github.se.oncompanion.model.medication.MedicationRepositoryProvider
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.note.Note
import com.github.se.oncompanion.model.note.NoteRepository
import com.github.se.oncompanion.model.note.NoteRepositoryProvider
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomRepository
import com.github.se.oncompanion.model.symptom.SymptomRepositoryProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/** What a notification of the "Your circle" sheet is about, as it is now. */
sealed interface CircleItem {
  /**
   * A prescription a caregiver added: its [Prescription.confirmation] says whether it waits for the
   * patient, was confirmed or was rejected (a rejected one is read from where it was moved).
   */
  data class OfPrescription(val prescription: Prescription) : CircleItem

  /** A symptom a caregiver logged for the patient. */
  data class OfSymptom(val entry: SymptomEntry) : CircleItem

  /** An appointment a caregiver added for the patient. */
  data class OfAppointment(val appointment: Appointment) : CircleItem

  /** An event a caregiver confirmed the patient's registration to. */
  data class OfEvent(val event: Event) : CircleItem

  /** A gentle note a member of the circle sent the patient. */
  data class OfNote(val note: Note) : CircleItem

  /**
   * An event whose details haven't reached the phone yet: they come from the shared catalogue, not
   * from the patient's own data, so offline they may never have been read here. It isn't gone.
   */
  data object EventPending : CircleItem

  /**
   * A note not on the phone yet, less than an hour after its notification: it is still coming, not
   * gone. Set by the "Your circle" sheet, which has the clock; this use case reports it missing.
   */
  data object NotePending : CircleItem
}

/**
 * Reads the item of each notification of the "Your circle" sheet, so each card shows it as it is
 * now and no health detail is ever copied into a notification.
 *
 * The patient's prescriptions, symptoms, appointments and notes are listened to from the start, not
 * once a notification arrives: a caregiver's item then reaches the phone with its notification, and
 * is still there if the connection drops right after. An event's details live in the shared
 * catalogue, so each event a notification names is followed on its own, and is
 * [CircleItem.EventPending] until it reaches the phone.
 */
class ObserveCircleItems(
    private val medications: MedicationRepository = MedicationRepositoryProvider.repository,
    private val symptoms: SymptomRepository = SymptomRepositoryProvider.repository,
    private val appointments: AppointmentRepository = AppointmentRepositoryProvider.repository,
    private val events: EventRepository = EventRepositoryProvider.repository,
    private val notes: NoteRepository = NoteRepositoryProvider.repository,
) {

  /**
   * Each list of [notifications] of [uid] with the item of each one, keyed by
   * [CircleNotification.id]: `null` once it no longer exists (deleted, or an event the server
   * doesn't have). Emits again each time a notification or an item changes, and fails when a read
   * fails.
   */
  @OptIn(ExperimentalCoroutinesApi::class)
  operator fun invoke(
      uid: String,
      notifications: Flow<List<CircleNotification>>,
  ): Flow<Pair<List<CircleNotification>, Map<String, CircleItem?>>> {
    // The rejected ones included, in step (see the repository)
    val prescriptions =
        medications.observePrescriptionsWithRejected(uid).map { all -> all.associateBy { it.id } }
    val journal = symptoms.observeSymptoms(uid).map { all -> all.associateBy { it.id } }
    val planning = appointments.observeAppointments(uid).map { all -> all.associateBy { it.id } }
    val sent = notes.observeNotes(uid).map { all -> all.associateBy { it.id } }
    val own = combine(prescriptions, journal, planning, sent, ::OwnItems)
    val eventsNamed =
        notifications
            .map { all ->
              all.filter { it.kind == NotificationKind.EVENT_CONFIRMED }.map { it.itemId }.toSet()
            }
            .distinctUntilChanged()
            .flatMapLatest(::eventsOf)
    return combine(notifications, own, eventsNamed) {
        shown,
        (prescribed, logged, planned, sent),
        confirmed ->
      shown to
          shown.associate { notification ->
            val id = notification.itemId
            notification.id to
                when (notification.kind) {
                  NotificationKind.PRESCRIPTION_ADDED ->
                      prescribed[id]?.let(CircleItem::OfPrescription)
                  NotificationKind.SYMPTOM_LOGGED -> logged[id]?.let(CircleItem::OfSymptom)
                  NotificationKind.APPOINTMENT_ADDED -> planned[id]?.let(CircleItem::OfAppointment)
                  // An event not answered for yet (just named) is pending; a null answer is gone
                  NotificationKind.EVENT_CONFIRMED ->
                      if (id in confirmed) confirmed[id] else CircleItem.EventPending
                  NotificationKind.NOTE_SENT -> sent[id]?.let(CircleItem::OfNote)
                }
          }
    }
  }

  /** The patient's own items each kind of notification can be about, by ID. */
  private data class OwnItems(
      val prescriptions: Map<String, Prescription>,
      val symptoms: Map<String, SymptomEntry>,
      val appointments: Map<String, Appointment>,
      val notes: Map<String, Note>,
  )

  /**
   * The events [ids] by ID, as the phone knows them: the event, `null` once the server says it
   * doesn't exist, or [CircleItem.EventPending] while it isn't on the phone.
   */
  private fun eventsOf(ids: Set<String>): Flow<Map<String, CircleItem?>> {
    if (ids.isEmpty()) return flowOf(emptyMap())
    val each = ids.map { id ->
      events.observeEvent(id).map { lookup ->
        id to
            when (lookup) {
              is EventLookup.Found -> CircleItem.OfEvent(lookup.event)
              EventLookup.Gone -> null
              EventLookup.NotOnPhone -> CircleItem.EventPending
            }
      }
    }
    return combine(each) { it.toMap() }
  }
}
