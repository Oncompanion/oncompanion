// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.appointment

import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.model.session.RejectingServer
import java.time.Clock
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update

/**
 * Shared in-memory appointment storage for unit tests, separated by patient uid. It follows the
 * repository's validation, identity and ordering contract; it does not simulate disk persistence or
 * server acknowledgement. [serverRejectsWrites] and [rejectPendingWrites] simulate a server that
 * rejects writes after they returned.
 *
 * @param clock deterministic creation time used in place of the server timestamp
 * @param rejectedWrites where [rejectPendingWrites] reports the writes it undoes
 */
class FakeAppointmentRepository(
    private val clock: Clock = Clock.systemUTC(),
    rejectedWrites: RejectedWrites = RejectedWrites(),
) : AppointmentRepository {
  private val store = MutableStateFlow<Map<String, Map<String, Appointment>>>(emptyMap())
  private var nextId = 1
  private val activeFailures = MutableSharedFlow<Exception>(extraBufferCapacity = 1)

  /** Fails active appointment-list listeners without affecting subsequent observations. */
  fun failActiveObservations(error: Exception) {
    check(activeFailures.tryEmit(error)) { "An observation failure is already pending" }
  }

  /** When set, either observation fails with this exception when collection starts. */
  var observeError: Exception? = null

  /** When set, writing an appointment fails without changing storage. */
  var writeError: Exception? = null

  /** Holds a mutation in flight until a test explicitly completes the gate. */
  var writeGate: CompletableDeferred<Unit>? = null

  /** Update attempts, including failed attempts, for duplicate-submission assertions. */
  val updateRequests = mutableListOf<Pair<String, Appointment>>()

  /** Owner and appointment ID of each validated deletion request. */
  val deleteRequests = mutableListOf<Pair<String, String>>()

  private val server = RejectingServer<Map<String, Map<String, Appointment>>>(rejectedWrites)

  /** When true, writes still return as usual, until [rejectPendingWrites] undoes them. */
  var serverRejectsWrites by server::rejectsWrites

  /**
   * The server rejects the writes saved since [serverRejectsWrites]: they are undone and reported.
   */
  fun rejectPendingWrites() = server.reject { store.value = it }

  /** Returns a snapshot of [uid]'s stored appointments, without imposing an order. */
  fun appointments(uid: String): List<Appointment> = store.value[uid].orEmpty().values.toList()

  /**
   * Inserts or replaces [appointments] with their supplied nonblank IDs, bypassing patient-field
   * validation for test setup.
   *
   * @throws IllegalArgumentException if any appointment ID is blank; storage remains unchanged
   */
  fun seed(uid: String, vararg appointments: Appointment) {
    require(appointments.all { it.id.isNotBlank() }) {
      "Seeded appointments must have nonblank IDs"
    }
    store.update { current ->
      current + (uid to (current[uid].orEmpty() + appointments.associateBy { it.id }))
    }
  }

  override fun observeAppointments(uid: String): Flow<List<Appointment>> {
    requirePathSegment(uid)
    return flow {
      observeError?.let { throw it }
      emitAll(
          merge(
              activeFailures.map { throw it },
              store
                  .map {
                    it[uid]
                        .orEmpty()
                        .values
                        .sortedWith(
                            compareBy<Appointment> { entry -> entry.scheduledAt }
                                .thenBy { entry -> entry.id }
                        )
                  }
                  .distinctUntilChanged(),
          )
      )
    }
  }

  override fun observeAppointment(uid: String, id: String): Flow<Appointment?> {
    requirePathSegment(uid)
    requirePathSegment(id)
    return flow {
      observeError?.let { throw it }
      emitAll(store.map { it[uid]?.get(id) }.distinctUntilChanged())
    }
  }

  override suspend fun addAppointment(uid: String, appointment: Appointment): String {
    requirePathSegment(uid)
    require(appointment.isValid()) { "Invalid appointment" }
    writeError?.let { throw it }
    // Seeded fixtures must not be overwritten by a generated ID.
    var id: String
    do {
      id = "appointment-${nextId++}"
    } while (store.value.values.any { id in it })
    server.saving(store.value)
    seed(uid, appointment.copy(id = id, createdAt = clock.instant()))
    return id
  }

  override suspend fun updateAppointment(uid: String, appointment: Appointment) {
    requirePathSegment(uid)
    requirePathSegment(appointment.id)
    require(appointment.isValid()) { "Invalid appointment" }
    updateRequests += uid to appointment
    writeGate?.await()
    writeError?.let { throw it }
    server.saving(store.value)
    // An absent record stays absent; serverRejectsWrites simulates the server rejecting the update
    store.update { current ->
      val existing = current[uid]?.get(appointment.id)
      if (existing == null) current
      else
          current +
              (uid to
                  (current.getValue(uid) +
                      (appointment.id to
                          // Like Firestore: who added it stays, the editor is the new one's
                          appointment.copy(
                              createdAt = existing.createdAt,
                              addedBy = existing.addedBy,
                              addedByName = existing.addedByName,
                              editedByName =
                                  appointment.editedByName.takeIf { appointment.editedBy != null },
                          ))))
    }
  }

  /** The notices sent with each deletion, in order: the patient's uid and the notice. */
  val deletionNotices = mutableListOf<Pair<String, CircleNotification>>()

  override suspend fun deleteAppointment(uid: String, id: String, notice: CircleNotification?) {
    requirePathSegment(uid)
    requirePathSegment(id)
    require(
        notice == null ||
            (notice.isValid() &&
                notice.kind == NotificationKind.APPOINTMENT_DELETED &&
                notice.itemId == id)
    ) {
      "Invalid deletion notice"
    }
    deleteRequests += uid to id
    notice?.let { deletionNotices += uid to it }
    writeGate?.await()
    writeError?.let { throw it }
    server.saving(store.value)
    store.update { current ->
      val appointments = current[uid]
      if (appointments == null || id !in appointments) current
      else current + (uid to (appointments - id))
    }
  }

  private fun requirePathSegment(value: String) {
    require(value.isNotBlank() && '/' !in value) { "Invalid document path segment" }
  }
}
