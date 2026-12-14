// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.appointment

import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.NotificationKind
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

/**
 * Reads and writes a patient's appointments, independently of Firebase. Callers resolve the patient
 * uid and cancel their observations when the account changes.
 *
 * Writes return once saved on the device, without waiting for the server. If the server later
 * rejects one, the change is undone on the device and reported through
 * [com.github.se.oncompanion.model.session.RejectedWrites], which tells the user.
 */
interface AppointmentRepository {

  /** Reads only device-cached appointments, without waiting for the network. */
  suspend fun getCachedAppointments(uid: String): List<Appointment> =
      observeAppointments(uid).first()

  /**
   * Emits locally available appointments for [uid], then each change, ordered by scheduled time
   * ascending and by ID for equal times. An empty cache can initially emit an empty list. Read
   * failures propagate through the flow; stopping collection releases its listener.
   *
   * @throws IllegalArgumentException if [uid] is blank or contains a path separator
   */
  fun observeAppointments(uid: String): Flow<List<Appointment>>

  /**
   * Emits the locally available appointment [id] for [uid], then each change. Emits null when the
   * snapshot has no readable appointment, including missing or malformed documents and an empty
   * offline cache; null does not confirm server-side deletion. Cached appointments remain available
   * offline. Listener failures propagate through the flow; stopping collection releases its
   * listener.
   *
   * @throws IllegalArgumentException if [uid] or [id] is blank or contains a path separator
   */
  fun observeAppointment(uid: String, id: String): Flow<Appointment?>

  /**
   * Enqueues changes to the existing [appointment] for [uid], preserving its stored creation time
   * and who added it. Its `editedBy` signs a caregiver's edit; without it, the edit is the
   * patient's and no caregiver shows as the last editor. Returns without waiting for server
   * acknowledgement, including offline. An absent document is never created; its deferred update
   * rejection is reported, not thrown to the caller.
   *
   * Validation and immediate enqueue failures are thrown. Later server rejection may roll back
   * locally visible changes; completion does not confirm server acceptance or a disk flush.
   *
   * @throws IllegalArgumentException if editable fields are invalid, or [uid] or the appointment ID
   *   is blank or contains a path separator
   */
  suspend fun updateAppointment(uid: String, appointment: Appointment)

  /**
   * Enqueues deletion of appointment [id] for [uid], including offline. Deleting an absent document
   * is harmless. Returns without server acknowledgement or an independently verified disk flush.
   * Immediate enqueue failures are thrown; deferred server rejection is reported and may restore
   * the locally removed appointment.
   *
   * A caregiver deleting it for [uid] gives the [notice] that tells them, an
   * [NotificationKind.APPOINTMENT_DELETED] about [id]: it is written in the same write as the
   * deletion, so the server accepts or refuses the two together.
   *
   * @throws IllegalArgumentException if [uid] or [id] is blank or contains a path separator, or if
   *   [notice] isn't a valid deletion notice of [id]
   */
  suspend fun deleteAppointment(uid: String, id: String, notice: CircleNotification? = null)

  /**
   * Enqueues a new appointment for [uid] and returns its generated ID without waiting for server
   * acknowledgement, including offline. The supplied ID and creation timestamp are ignored.
   *
   * Validation and immediate enqueue failures are thrown. A later server rejection is reported by
   * the storage implementation and may roll back the locally visible entry; returning an ID does
   * not confirm server acceptance or an independently verified disk flush.
   *
   * @throws IllegalArgumentException if the appointment is invalid, or [uid] is blank or contains a
   *   path separator
   */
  suspend fun addAppointment(uid: String, appointment: Appointment): String
}
