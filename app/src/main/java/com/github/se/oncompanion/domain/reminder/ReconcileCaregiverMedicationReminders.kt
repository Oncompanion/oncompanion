// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.reminder

import com.github.se.oncompanion.domain.carecircle.*
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.carecircle.*
import com.github.se.oncompanion.model.medication.*
import com.github.se.oncompanion.model.reminder.*
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.model.user.*
import java.time.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*

/**
 * Keeps the signed-in caregiver's alarms in step with the medications of each patient who shares
 * their Prescriptions with them, at the times the patient chose, with the timing of the patient's
 * own reminders ([ReconcileMedicationReminders]). The caregiver turns them off for each patient
 * ([NotificationPreferencesRepository.observeFollowed]). Removing the caregiver from the circle, or
 * no longer sharing Prescriptions, cancels that patient's reminders; a patient whose access isn't
 * known yet, or whose read failed, keeps them as they are.
 *
 * @property text the words of each reminder: the patient's name, then the medication
 * @property scheduler registers the caregiver's alarms on this phone
 * @property plans the caregiver's own store of scheduled reminders, apart from the patient's
 * @property auth identifies the signed-in caregiver
 * @property profiles tells whether the signed-in account is a caregiver
 * @property circles the patients whose circles the caregiver joined
 * @property medications the patients' medications, read once the access is confirmed
 * @property preferences the caregiver's choices for each patient
 * @param circle checks the membership and what each patient shares
 * @property clock the current time
 * @property zoneId the zone the times ring in, or `null` for the phone's
 */
class ReconcileCaregiverMedicationReminders(
    private val text: CaregiverMedicationReminderText,
    private val scheduler: ReminderScheduler = ReminderSchedulerProvider.scheduler,
    private val plans: MedicationReminderPlans = MedicationReminderPlansProvider.caregiver,
    private val auth: AuthRepository = AuthRepositoryProvider.repository,
    private val profiles: UserProfileRepository = UserProfileRepositoryProvider.repository,
    private val circles: CareCircleInviteRepository = CareCircleInviteRepositoryProvider.repository,
    private val medications: MedicationRepository = MedicationRepositoryProvider.repository,
    private val preferences: NotificationPreferencesRepository =
        NotificationPreferencesRepositoryProvider.repository,
    circle: CareCircleRepository = CareCircleRepositoryProvider.repository,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val zoneId: ZoneId? = null,
) {
  private val sections =
      ObserveCareSection(
          ResolveSectionAccess(ResolveCareCircleAccess(auth, circle, profiles), auth)
      )

  /**
   * Follows the patients the signed-in caregiver joined, their shared medications and the
   * caregiver's choices, and schedules or cancels the reminders after each change. Nothing happens
   * for a patient's account.
   *
   * @param repairUndelivered schedule again, on each patient's first snapshot, every reminder still
   *   to come: Android removes the app's alarms when it loses the exact alarm access, and the saved
   *   list can't tell
   */
  @OptIn(ExperimentalCoroutinesApi::class)
  fun observe(repairUndelivered: Boolean = false): Flow<MedicationReminderSync> =
      auth
          .observeCurrentUser()
          .flatMapLatest { user ->
            if (user == null) flowOf(MedicationReminderSync.IDLE)
            else
                profiles
                    .observeProfile(user.uid)
                    .map { it?.role }
                    .distinctUntilChanged()
                    .flatMapLatest { role ->
                      if (role != Role.CAREGIVER) flowOf(MedicationReminderSync.IDLE)
                      else observePatients(user.uid, repairUndelivered)
                    }
          }
          // A failure ends this observation, but cancelling it (the account changed) is not one
          .catch { error ->
            if (error is CancellationException) throw error
            emit(MedicationReminderSync.FAILED)
          }

  /**
   * Schedules again, after the phone restarts or the app stays closed, [patient]'s reminders still
   * to come from the [entries] in the phone's cache, or cancels them all unless [enabled]. A
   * reminder whose medication isn't in the cache keeps its record, since a cache can miss what the
   * server still has; one whose time passed is never caught up.
   */
  fun restore(
      caregiver: String,
      patient: JoinedCareCircle,
      entries: List<Medication>,
      enabled: Boolean,
  ): MedicationReminderSync = SessionAccess.immediate {
    // A restore that outlives a sign-out can't schedule for the account that left
    if (auth.currentUser?.uid != caregiver) return@immediate MedicationReminderSync.IDLE
    val saved = plans.read(caregiver).toMutableMap()
    val ofPatient = saved.keys.filter { it.startsWith(prefix(patient.patientUid)) }
    if (!enabled) {
      cancelAll(caregiver, ofPatient, saved)
      plans.write(caregiver, saved)
      return@immediate MedicationReminderSync.SYNCHRONIZED
    }
    val now = clock.instant()
    val zone = zoneId ?: ZoneId.systemDefault()
    val wanted =
        entries
            .flatMap { upcoming(caregiver, patient, it, now, zone) }
            .associateBy { it.key.itemId }
    val known =
        entries.mapTo(mutableSetOf()) {
          prefix(patient.patientUid) + "${it.prescriptionId}/${it.id}"
        }
    for (id in ofPatient.filter { it !in wanted && it.substringBeforeLast('@') in known }) {
      if (saved.getValue(id).due > now) scheduler.cancel(key(caregiver, id))
      saved.remove(id)
    }
    val blocked = scheduler.scheduleWanted(wanted, saved, repair = true)
    plans.write(caregiver, saved)
    if (blocked) MedicationReminderSync.BLOCKED else MedicationReminderSync.SYNCHRONIZED
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  private fun observePatients(
      caregiver: String,
      repairUndelivered: Boolean,
  ): Flow<MedicationReminderSync> {
    // The patients already repaired in this collection, each once
    val repaired = if (repairUndelivered) mutableSetOf<String>() else null
    // The latest list and whether the server sent it; the same list from the server after the
    // cache only updates it, without reading each patient again
    val latest = MutableStateFlow<Pair<List<JoinedCareCircle>, Boolean>?>(null)
    return circles
        .observeJoinedCircles(caregiver)
        .map { joined -> joined.circles.distinctBy { it.patientUid } to !joined.isFromCache }
        .onEach { latest.value = it }
        .map { (patients, _) -> patients }
        .distinctUntilChanged()
        .flatMapLatest { patients ->
          val sources = patients.map { patient ->
            sections(
                    CarePermission.PRESCRIPTIONS,
                    patient.patientUid,
                    medications::observeMedications,
                )
                .map { PatientMedications(patient, it) }
          }
          val snapshots =
              if (sources.isEmpty()) flowOf(emptyList()) else combine(sources) { it.toList() }
          // Only the server's copy of this same list is complete
          val complete =
              latest.map { it != null && it.first == patients && it.second }.distinctUntilChanged()
          combine(snapshots, preferences.observeFollowed(caregiver), complete) {
              shown,
              choices,
              fromServer ->
            reconcile(caregiver, shown, choices, repaired, fromServer)
          }
        }
  }

  private fun reconcile(
      caregiver: String,
      snapshots: List<PatientMedications>,
      choices: Map<String, NotificationPreferences>,
      repaired: MutableSet<String>?,
      complete: Boolean,
  ): MedicationReminderSync = SessionAccess.immediate {
    // A late snapshot can't schedule for an account that signed out in the meantime
    if (auth.currentUser?.uid != caregiver) return@immediate MedicationReminderSync.IDLE
    val now = clock.instant()
    val zone = zoneId ?: ZoneId.systemDefault()
    val saved = plans.read(caregiver).toMutableMap()
    var blocked = false
    // A patient no longer in the list removed the caregiver; a list from the cache may miss some
    if (complete) cancelUnfollowed(caregiver, snapshots, saved)
    for (snapshot in snapshots) {
      val enabled = choices[snapshot.patient.patientUid]?.medications != false
      if (reconcilePatient(caregiver, snapshot, enabled, saved, repaired, now, zone)) blocked = true
    }
    plans.write(caregiver, saved)
    when {
      snapshots.any { it.section is CareSection.Failed } -> MedicationReminderSync.FAILED
      blocked -> MedicationReminderSync.BLOCKED
      else -> MedicationReminderSync.SYNCHRONIZED
    }
  }

  /**
   * Brings the reminders of [snapshot]'s patient in [saved] up to date, all cancelled unless they
   * share their medications and the caregiver [enabled] them; whether Android blocked any.
   */
  private fun reconcilePatient(
      caregiver: String,
      snapshot: PatientMedications,
      enabled: Boolean,
      saved: MutableMap<String, MedicationReminderPlan>,
      repaired: MutableSet<String>?,
      now: Instant,
      zone: ZoneId,
  ): Boolean {
    val (patient, section) = snapshot
    val ofPatient = saved.keys.filter { it.startsWith(prefix(patient.patientUid)) }
    if (!enabled || section == CareSection.NotShared || section == CareSection.NoAccess) {
      // No reminder is wanted: they are cancelled without waiting for the medications
      cancelAll(caregiver, ofPatient, saved)
      return false
    }
    // Access not known yet or a failed read: the reminders stay as they are
    val shown = section as? CareSection.Shown ?: return false
    val wanted =
        shown.data
            .flatMap { upcoming(caregiver, patient, it, now, zone) }
            .associateBy { it.key.itemId }
    for (id in ofPatient.filter { it !in wanted }) {
      // One that already rang keeps its notification
      if (saved.getValue(id).due > now) scheduler.cancel(key(caregiver, id))
      saved.remove(id)
    }
    val repair = repaired?.add(patient.patientUid) == true
    return scheduler.scheduleWanted(wanted, saved, repair)
  }

  /** Cancels the reminders of the patients no longer in [snapshots]: they removed the caregiver. */
  private fun cancelUnfollowed(
      caregiver: String,
      snapshots: List<PatientMedications>,
      saved: MutableMap<String, MedicationReminderPlan>,
  ) {
    val followed = snapshots.map { prefix(it.patient.patientUid) }
    cancelAll(caregiver, saved.keys.filter { id -> followed.none(id::startsWith) }, saved)
  }

  /** Cancels the reminders [ids]; one that already rang keeps its notification. */
  private fun cancelAll(
      caregiver: String,
      ids: List<String>,
      saved: MutableMap<String, MedicationReminderPlan>,
  ) {
    for (id in ids) {
      val key = key(caregiver, id)
      // Android can ring late, so one whose time passed may still be waiting
      if (!scheduler.wasDelivered(key)) scheduler.cancel(key)
      saved.remove(id)
    }
  }

  /** The reminders of [patient]'s [medication] still to ring in the next days. */
  private fun upcoming(
      caregiver: String,
      patient: JoinedCareCircle,
      medication: Medication,
      now: Instant,
      zone: ZoneId,
  ): List<Reminder> {
    val words = text.format(patient.patientFirstName, medication)
    return ReconcileMedicationReminders.upcomingTimes(medication, now, zone).map { (id, at) ->
      Reminder(key(caregiver, prefix(patient.patientUid) + id), at, words.title, words.text)
    }
  }

  private fun key(caregiver: String, id: String) = ReminderKey(caregiver, FEATURE, id)

  // Firestore document IDs can't contain a slash, so one patient's prefix never starts another's
  private fun prefix(patient: String) = "$patient/"

  private data class PatientMedications(
      val patient: JoinedCareCircle,
      val section: CareSection<List<Medication>>,
  )

  companion object {
    /**
     * Apart from the patient's [ReconcileMedicationReminders.FEATURE], so their keys never meet.
     */
    const val FEATURE = "caregiver-medication"

    /**
     * The patient and prescription, as `patient/prescription`, that a caregiver's medication
     * reminder's [ReminderKey.itemId] is about, or `null` when it isn't one.
     */
    fun prescriptionOf(itemId: String): String? =
        itemId
            .substringBefore('@')
            .split('/')
            .takeIf { it.size == 3 && it.none(String::isBlank) }
            ?.let { (patient, prescription) -> "$patient/$prescription" }
  }
}
