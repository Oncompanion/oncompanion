// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.domain.reminder

import com.github.se.oncompanion.domain.carecircle.*
import com.github.se.oncompanion.model.auth.*
import com.github.se.oncompanion.model.carecircle.*
import com.github.se.oncompanion.model.event.*
import com.github.se.oncompanion.model.reminder.*
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.model.user.*
import java.time.Clock
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*

/**
 * Schedules confirmed shared events for a caregiver only while [observe] is collected.
 *
 * @property text formats the patient's name and recorded event details
 * @property scheduler registers device alarms
 * @property plans stores only caregiver-event receipts, qualified by patient ID
 * @property auth identifies the signed-in caregiver
 * @property profiles checks the account role
 * @property circles supplies followed patients and their recorded names
 * @property events supplies the public event catalogue
 * @property registrations supplies patient confirmations
 * @property preferences supplies per-patient Events choices
 * @param circle verifies membership and Events sharing
 * @property clock supplies the current time
 * @property zone interprets event local times, or null for the device zone
 */
class ReconcileCaregiverEventReminders(
    private val text: CaregiverEventReminderText,
    private val scheduler: ReminderScheduler,
    private val plans: AppointmentReminderPlans,
    private val auth: AuthRepository = AuthRepositoryProvider.repository,
    private val profiles: UserProfileRepository = UserProfileRepositoryProvider.repository,
    private val circles: CareCircleInviteRepository = CareCircleInviteRepositoryProvider.repository,
    private val events: EventRepository = EventRepositoryProvider.repository,
    private val registrations: EventRegistrationRepository =
        EventRegistrationRepositoryProvider.repository,
    private val preferences: NotificationPreferencesRepository =
        NotificationPreferencesRepositoryProvider.repository,
    circle: CareCircleRepository = CareCircleRepositoryProvider.repository,
    private val clock: Clock = Clock.systemUTC(),
    private val zone: ZoneId? = null,
) {
  private val sections =
      ObserveCareSection(
          ResolveSectionAccess(ResolveCareCircleAccess(auth, circle, profiles), auth)
      )

  /**
   * Repairs one cached patient's alarms without starting observations or deleting unknown events.
   */
  fun restore(
      caregiver: String,
      patient: JoinedCareCircle,
      entries: List<Event>,
      registeredIds: Set<String>,
      enabled: Boolean,
  ): EventReminderSync = SessionAccess.immediate {
    if (auth.currentUser?.uid != caregiver) return@immediate EventReminderSync.IDLE
    val engine = engine(patient.patientUid, patient.patientFirstName)
    if (!enabled) engine.pauseSaved(caregiver)
    engine.reconcile(caregiver, entries, enabled, repair = true, knownIds = registeredIds)
  }

  /**
   * Observes authorized confirmations; [repairUndelivered] repairs each patient's first snapshot.
   */
  @OptIn(ExperimentalCoroutinesApi::class)
  fun observe(repairUndelivered: Boolean = false): Flow<EventReminderSync> =
      auth
          .observeCurrentUser()
          .flatMapLatest { user ->
            if (user == null) flowOf(EventReminderSync.IDLE)
            else
                profiles
                    .observeProfile(user.uid)
                    .map { it?.role }
                    .distinctUntilChanged()
                    .flatMapLatest { role ->
                      if (role != Role.CAREGIVER) flowOf(EventReminderSync.IDLE)
                      else observePatients(user.uid, repairUndelivered)
                    }
          }
          .catch { error ->
            if (error is CancellationException) throw error
            auth.currentUser?.uid?.let { suspendAll(it) }
            emit(EventReminderSync.FAILED)
          }

  @OptIn(ExperimentalCoroutinesApi::class)
  private fun observePatients(owner: String, repair: Boolean): Flow<EventReminderSync> = flow {
    val needsRepair = mutableSetOf<String>()
    val repaired = mutableSetOf<String>()
    emitAll(
        circles
            .observeJoinedCircles(owner)
            .map { it.circles.distinctBy { patient -> patient.patientUid } }
            .distinctUntilChanged()
            .flatMapLatest { patients ->
              val sources = patients.map { patient ->
                sections(CarePermission.EVENTS, patient.patientUid) { uid ->
                      combine(
                          events.getUpcomingEvents(),
                          registrations.observeRegisteredEventIds(uid),
                      ) { entries, ids ->
                        ConfirmedEvents(entries.filter { it.id in ids }, ids)
                      }
                    }
                    .map { PatientEvents(patient, it) }
              }
              val snapshots =
                  if (sources.isEmpty()) flowOf(emptyList()) else combine(sources) { it.toList() }
              combine(snapshots, preferences.observeFollowed(owner)) { entries, choices ->
                reconcile(owner, entries, choices, Repair(repair, repaired, needsRepair))
              }
            }
    )
  }

  private fun reconcile(
      owner: String,
      entries: List<PatientEvents>,
      choices: Map<String, NotificationPreferences>,
      repair: Repair,
  ): EventReminderSync = SessionAccess.immediate {
    if (auth.currentUser?.uid != owner) return@immediate EventReminderSync.IDLE
    // A removed followed link invalidates only that patient's receipts.
    val followed = entries.map { it.patient.patientUid }.toSet()
    for (patient in savedPatients(owner) - followed) engine(patient, "")
        .reconcile(owner, emptyList(), true)
    val results = entries.map {
      reconcilePatient(owner, it, choices[it.patient.patientUid]?.events != false, repair)
    }
    when {
      EventReminderSync.FAILED in results -> EventReminderSync.FAILED
      EventReminderSync.BLOCKED in results -> EventReminderSync.BLOCKED
      else -> EventReminderSync.SYNCHRONIZED
    }
  }

  private fun reconcilePatient(
      owner: String,
      snapshot: PatientEvents,
      enabled: Boolean,
      repair: Repair,
  ): EventReminderSync {
    val patient = snapshot.patient.patientUid
    val engine = engine(patient, snapshot.patient.patientFirstName)
    // Off applies before data reads, so a failed or loading source cannot ignore it.
    if (!enabled) engine.pauseSaved(owner)
    return when (val section = snapshot.section) {
      is CareSection.Shown ->
          engine
              .reconcile(
                  owner,
                  section.data.entries,
                  enabled,
                  patient in repair.needed || (repair.requested && patient !in repair.completed),
                  section.data.ids,
              )
              .also {
                repair.completed += patient
                repair.needed -= patient
              }
      CareSection.NoAccess,
      CareSection.NotShared -> engine.reconcile(owner, emptyList(), true)
      else -> {
        if (section !is CareSection.Loading || !section.accessKnown) {
          engine.suspendSaved(owner)
          repair.needed += patient
        }
        if (section is CareSection.Failed) EventReminderSync.FAILED else EventReminderSync.IDLE
      }
    }
  }

  private data class Repair(
      val requested: Boolean,
      val completed: MutableSet<String>,
      val needed: MutableSet<String>,
  )

  private fun savedPatients(owner: String) =
      plans.read(owner).keys.map { it.substringBefore('/') }.toSet()

  private fun suspendAll(owner: String) = SessionAccess.immediate {
    for (patient in savedPatients(owner)) engine(patient, "").suspendSaved(owner)
  }

  private fun engine(patient: String, name: String) =
      ReconcileEventReminders(
          EventReminderText { event -> text.format(name, event) },
          auth,
          scheduler,
          PatientPlans(plans, "$patient/"),
          clock,
          zone,
          events,
          registrations,
          preferences,
          profiles,
          FEATURE,
          "$patient/",
      )

  private data class ConfirmedEvents(val entries: List<Event>, val ids: Set<String>)

  private data class PatientEvents(
      val patient: JoinedCareCircle,
      val section: CareSection<ConfirmedEvents>,
  )

  // Each invocation updates one patient's slice without replacing another patient's receipts.
  private class PatientPlans(
      private val plans: AppointmentReminderPlans,
      private val prefix: String,
  ) : AppointmentReminderPlans {
    override fun read(ownerUid: String) =
        plans
            .read(ownerUid)
            .filterKeys { it.startsWith(prefix) }
            .mapKeys { it.key.removePrefix(prefix) }

    override fun write(ownerUid: String, plans: Map<String, AppointmentReminderPlan>) {
      this.plans.write(
          ownerUid,
          this.plans.read(ownerUid).filterKeys { !it.startsWith(prefix) } +
              plans.mapKeys { prefix + it.key },
      )
    }
  }

  companion object {
    /** Keeps caregiver event alarms separate from patient events and caregiver appointments. */
    const val FEATURE = "caregiver-event"
  }
}
