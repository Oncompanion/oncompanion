// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.medication

import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.model.session.RejectingServer
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update

/**
 * In-memory [MedicationRepository] for ViewModel and use case unit tests (no Firebase).
 *
 * Follows the contract of [MedicationRepository]:
 * - [addPrescription] requires [Prescription.isValid] (else [IllegalArgumentException]) and stores
 *   the prescription with `createdAt = clock()`, ignoring the given `createdAt` and `answeredAt`.
 * - [updatePrescription] requires [Prescription.isValid] and replaces everything but `createdAt`
 *   and `answeredAt`. It does nothing if the prescription doesn't exist.
 * - [confirmPrescription] does the same, and sets `answeredAt = clock()`; [rejectPrescription] too.
 * - [deletePrescription] removes the prescription and its medications, and keeps the notice sent
 *   with it in [deletionNotices].
 * - [observePrescriptions], [observePrescription], [observeMedications],
 *   [observeRejectedPrescriptions] and [observePrescriptionsWithRejected] emit the current value,
 *   then every change.
 *
 * Test hooks: [readError], [failRunningReads] and [writeError] simulate unexpected failures,
 * [prescriptionsOf] exposes a snapshot of the stored data, [prescriptionObservers] counts the
 * running [observePrescription] collections, and [newId] returns "id-1", "id-2", ...
 * [serverRejectsWrites] and [rejectPendingWrites] simulate a server that rejects writes after they
 * returned.
 *
 * @param clock source of the `createdAt` timestamp set on creation (the "server time").
 * @param rejectedWrites where [rejectPendingWrites] reports the writes it undoes
 */
class FakeMedicationRepository(
    private val clock: () -> Instant = Instant::now,
    rejectedWrites: RejectedWrites = RejectedWrites(),
) : MedicationRepository {

  /**
   * Everything stored, in one state so that rejecting moves a prescription in a single update, like
   * Firestore's single write: uid -> prescription ID -> prescription, with the rejected ones kept
   * apart.
   */
  private data class Stored(
      val kept: Map<String, Map<String, Prescription>> = emptyMap(),
      val rejected: Map<String, Map<String, Prescription>> = emptyMap(),
  )

  private val store = MutableStateFlow(Stored())
  private var lastId = 0

  /** When non-null, every read fails with it (checked when collection starts). */
  var readError: Exception? = null

  // Sent to the reads being collected when the test calls failRunningReads
  private val runningReadFailures = MutableSharedFlow<Exception>(extraBufferCapacity = 1)

  /**
   * Makes the reads being collected fail with [error], as Firestore does when it stops a listener
   * (e.g. the user lost access). Reads started afterwards work normally.
   */
  fun failRunningReads(error: Exception) {
    runningReadFailures.tryEmit(error)
  }

  /** How many [observePrescription] collections are running, to check a screen reads only once. */
  var prescriptionObservers = 0
    private set

  /** When non-null, every write throws it and stores nothing. */
  var writeError: Exception? = null

  private val server = RejectingServer<Stored>(rejectedWrites)

  /** When true, writes still return as usual, until [rejectPendingWrites] undoes them. */
  var serverRejectsWrites by server::rejectsWrites

  /**
   * The server rejects the writes saved since [serverRejectsWrites]: they are undone and reported.
   */
  fun rejectPendingWrites() = server.reject { store.value = it }

  /** Snapshot of the prescriptions [uid] rejected. */
  fun rejectedOf(uid: String): List<Prescription> =
      store.value.rejected[uid].orEmpty().values.toList()

  /** Snapshot of the prescriptions stored for [uid], in the order of [observePrescriptions]. */
  fun prescriptionsOf(uid: String): List<Prescription> = sorted(store.value.kept[uid])

  /** Inserts [prescription] as-is (including its `createdAt`), bypassing validation. Test setup. */
  fun seed(uid: String, prescription: Prescription) {
    put(uid, prescription)
  }

  override fun newId(): String = "id-${++lastId}"

  override fun observePrescriptions(uid: String): Flow<List<Prescription>> =
      read(store.map { sorted(it.kept[uid]) })

  override fun observePrescription(uid: String, id: String): Flow<Prescription?> =
      read(store.map { it.kept[uid]?.get(id) })
          .onStart { prescriptionObservers++ }
          .onCompletion { prescriptionObservers-- }

  override fun observeMedications(uid: String): Flow<List<Medication>> =
      read(store.map { it.kept[uid].orEmpty().values.toList().confirmedMedications() })

  override suspend fun addPrescription(uid: String, prescription: Prescription) {
    writeError?.let { throw it }
    require(prescription.isValid()) { "Invalid prescription: $prescription" }
    require(prescription.editedBy == null && prescription.editedByName == null) {
      "A new prescription cannot have an editor"
    }
    server.saving(store.value)
    put(uid, prescription.copy(createdAt = clock(), answeredAt = null))
  }

  override suspend fun updatePrescription(uid: String, prescription: Prescription) =
      update(uid, prescription, answered = false)

  override suspend fun confirmPrescription(uid: String, prescription: Prescription) {
    require(prescription.isConfirmed) { "A confirmation must confirm the prescription" }
    update(uid, prescription, answered = true)
  }

  private suspend fun update(uid: String, prescription: Prescription, answered: Boolean) {
    writeError?.let { throw it }
    require(prescription.isValid()) { "Invalid prescription: $prescription" }
    val existing = store.value.kept[uid]?.get(prescription.id) ?: return
    server.saving(store.value)
    // Like Firestore: a caregiver's edit leaves the patient's reminders as they are
    val medications =
        if (prescription.editedBy == null) prescription.medications
        else {
          val kept = existing.medications.associate { it.id to it.reminderTimes }
          prescription.medications.map { it.copy(reminderTimes = kept[it.id].orEmpty()) }
        }
    put(
        uid,
        prescription.copy(
            medications = medications,
            createdAt = existing.createdAt,
            addedBy = existing.addedBy,
            addedByName = existing.addedByName,
            // Like the rules: answered only when a waiting one is confirmed, never again after
            answeredAt =
                if (answered && existing.confirmation == PrescriptionConfirmation.PENDING) clock()
                else existing.answeredAt,
        ),
    )
  }

  /** The notices sent with each deletion, in order: the patient's uid and the notice. */
  val deletionNotices = mutableListOf<Pair<String, CircleNotification>>()

  override suspend fun deletePrescription(uid: String, id: String, notice: CircleNotification?) {
    writeError?.let { throw it }
    require(
        notice == null ||
            (notice.isValid() &&
                notice.kind == NotificationKind.PRESCRIPTION_DELETED &&
                notice.itemId == id)
    ) {
      "Invalid deletion notice"
    }
    notice?.let { deletionNotices += uid to it }
    server.saving(store.value)
    store.update { it.copy(kept = it.kept + (uid to it.kept[uid].orEmpty() - id)) }
  }

  override suspend fun rejectPrescription(uid: String, prescription: Prescription) {
    writeError?.let { throw it }
    val moved =
        prescription.copy(confirmation = PrescriptionConfirmation.REJECTED, answeredAt = clock())
    require(moved.isValid() && moved.addedBy != null) { "Invalid rejected prescription: $moved" }
    store.update {
      Stored(
          kept = it.kept + (uid to it.kept[uid].orEmpty() - prescription.id),
          rejected = it.rejected + (uid to it.rejected[uid].orEmpty() + (moved.id to moved)),
      )
    }
  }

  override fun observeRejectedPrescriptions(
      uid: String,
      addedBy: String,
  ): Flow<List<Prescription>> =
      read(store.map { all -> all.rejected[uid].orEmpty().values.filter { it.addedBy == addedBy } })

  override fun observePrescriptionsWithRejected(uid: String): Flow<List<Prescription>> =
      read(store.map { sorted(it.kept[uid]) + it.rejected[uid].orEmpty().values })

  override suspend fun deleteRejectedPrescription(uid: String, id: String) {
    writeError?.let { throw it }
    store.update { it.copy(rejected = it.rejected + (uid to it.rejected[uid].orEmpty() - id)) }
  }

  /**
   * Emits [values] when they change, failing with [readError] when collection starts and with what
   * [failRunningReads] sends while it runs.
   */
  private fun <T> read(values: Flow<T>): Flow<T> = flow {
    readError?.let { throw it }
    emitAll(
        merge(values.distinctUntilChanged(), runningReadFailures.map<Exception, T> { throw it })
    )
  }

  private fun put(uid: String, prescription: Prescription) {
    store.update {
      it.copy(kept = it.kept + (uid to it.kept[uid].orEmpty() + (prescription.id to prescription)))
    }
  }

  // Most recently prescribed first, then most recently saved
  private fun sorted(prescriptions: Map<String, Prescription>?): List<Prescription> =
      prescriptions
          .orEmpty()
          .values
          .sortedWith(
              compareByDescending<Prescription> { it.prescribedOn }
                  .thenByDescending { it.createdAt ?: Instant.MAX }
          )
}
