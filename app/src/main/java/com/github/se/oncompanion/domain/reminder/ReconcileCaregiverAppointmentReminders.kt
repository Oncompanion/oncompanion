// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.domain.reminder

import com.github.se.oncompanion.domain.carecircle.*
import com.github.se.oncompanion.model.appointment.*
import com.github.se.oncompanion.model.auth.*
import com.github.se.oncompanion.model.carecircle.*
import com.github.se.oncompanion.model.reminder.*
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.model.user.*
import java.time.Clock
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*

/**
 * Reconciles the signed-in caregiver's alarms with appointments of patients who share Planning,
 * following per-patient choices. Nothing starts until [observe] is collected.
 *
 * @property text formats appointment notifications with the patient's recorded name
 * @param scheduler registers caregiver alarms on this device
 * @property plans a receipt store used only by caregiver reminders
 * @property auth identifies the signed-in caregiver
 * @property profiles supplies the caregiver role
 * @property circles observes the patients whose circles the caregiver joined
 * @property appointments observes patient appointments after access is confirmed
 * @property preferences supplies the caregiver's per-patient choices
 * @param circle checks membership and Planning sharing
 * @param clock supplies the current time for reminder decisions
 * @param zoneId the display zone, or null for the device zone
 */
class ReconcileCaregiverAppointmentReminders(
    private val text: CaregiverAppointmentReminderText,
    scheduler: ReminderScheduler,
    private val plans: AppointmentReminderPlans,
    private val auth: AuthRepository = AuthRepositoryProvider.repository,
    private val profiles: UserProfileRepository = UserProfileRepositoryProvider.repository,
    private val circles: CareCircleInviteRepository = CareCircleInviteRepositoryProvider.repository,
    private val appointments: AppointmentRepository = AppointmentRepositoryProvider.repository,
    private val preferences: NotificationPreferencesRepository =
        NotificationPreferencesRepositoryProvider.repository,
    circle: CareCircleRepository = CareCircleRepositoryProvider.repository,
    clock: Clock = Clock.systemDefaultZone(),
    zoneId: ZoneId? = null,
) {
  private val sections =
      ObserveCareSection(
          ResolveSectionAccess(ResolveCareCircleAccess(auth, circle, profiles), auth)
      )
  private val reconciliation =
      AppointmentReminderReconciliation(
          scheduler,
          plans,
          clock,
          zoneId,
          CaregiverAppointmentReminderAccess.FEATURE,
      )

  /** Repairs one cached patient's alarms without interpreting other cached gaps as deletions. */
  fun restore(
      caregiver: String,
      patient: JoinedCareCircle,
      entries: List<Appointment>,
      enabled: Boolean,
  ): AppointmentReminderSync = SessionAccess.immediate {
    if (auth.currentUser?.uid != caregiver) return@immediate AppointmentReminderSync.IDLE
    val prefix = prefix(patient.patientUid)
    val saved = plans.read(caregiver).keys.filter { it.startsWith(prefix) }.toSet()
    if (!enabled) reconciliation.pauseSaved(caregiver, saved)
    val byId = entries.associateBy { "$prefix${it.id}" }
    reconciliation.reconcile(
        caregiver,
        AppointmentReminderReconciliation.Snapshot(
            byId.map { (id, appointment) -> appointment.copy(id = id) },
            complete = false,
        ),
        true,
        true,
        AppointmentReminderText { appointment, zone ->
          text.format(patient.patientFirstName, byId.getValue(appointment.id), zone)
        },
        disabled = if (enabled) emptySet() else byId.keys,
    )
  }

  /**
   * Follows accessible Planning snapshots and per-patient switches, cancelling old subscriptions.
   * With [repairUndelivered], repairs each patient's undelivered alarms on their first readable
   * snapshot in this collection; subsequent snapshots keep unchanged alarms intact.
   */
  @OptIn(ExperimentalCoroutinesApi::class)
  fun observe(repairUndelivered: Boolean = false): Flow<AppointmentReminderSync> =
      auth
          .observeCurrentUser()
          .flatMapLatest { user ->
            if (user == null) flowOf(AppointmentReminderSync.IDLE)
            else
                profiles
                    .observeProfile(user.uid)
                    .map { it?.role }
                    .distinctUntilChanged()
                    .flatMapLatest { role ->
                      if (role != Role.CAREGIVER) flowOf(AppointmentReminderSync.IDLE)
                      else observePatients(user.uid, repairUndelivered)
                    }
          }
          .catch { error ->
            if (error is CancellationException) throw error
            emit(AppointmentReminderSync.FAILED)
          }

  @OptIn(ExperimentalCoroutinesApi::class)
  private fun observePatients(caregiver: String, repair: Boolean): Flow<AppointmentReminderSync> =
      flow {
        val repaired = mutableSetOf<String>()
        val updates: Flow<AppointmentReminderSync> =
            circles
                .observeJoinedCircles(caregiver)
                .map { it.circles.distinctBy { patient -> patient.patientUid } }
                .distinctUntilChanged()
                .flatMapLatest { patients ->
                  val sources = patients.map { patient ->
                    sections(
                            CarePermission.PLANNING,
                            patient.patientUid,
                            appointments::observeAppointments,
                        )
                        .map { PatientAppointments(patient, it) }
                  }
                  val entries =
                      if (sources.isEmpty()) flowOf(emptyList())
                      else combine(sources) { it.toList() }
                  combine(entries, preferences.observeFollowed(caregiver)) { snapshots, choices ->
                    val fresh =
                        if (repair)
                            snapshots.filter {
                              it.section is CareSection.Shown && it.patient.patientUid !in repaired
                            }
                        else emptyList()
                    reconcile(
                            caregiver,
                            snapshots,
                            choices,
                            fresh.map { it.patient.patientUid }.toSet(),
                        )
                        .also { repaired += fresh.map { it.patient.patientUid } }
                  }
                }
        emitAll(
            updates.catch { error ->
              if (error is CancellationException) throw error
              SessionAccess.immediate {
                if (auth.currentUser?.uid == caregiver) reconciliation.suspendDelivery(caregiver)
              }
              emit(AppointmentReminderSync.FAILED)
            }
        )
      }

  private fun reconcile(
      caregiver: String,
      snapshots: List<PatientAppointments>,
      choices: Map<String, NotificationPreferences>,
      repair: Set<String>,
  ): AppointmentReminderSync = SessionAccess.immediate {
    if (auth.currentUser?.uid != caregiver) return@immediate AppointmentReminderSync.IDLE
    // Unconfirmed access/read failures suspend only this patient's alarms, never other patients.
    val uncertain =
        snapshots
            .filter {
              (it.section as? CareSection.Loading)?.accessKnown == false ||
                  it.section is CareSection.Failed
            }
            .map { prefix(it.patient.patientUid) }
    val savedIds = plans.read(caregiver).keys
    val loading =
        snapshots
            .filter { (it.section as? CareSection.Loading)?.accessKnown == true }
            .map { prefix(it.patient.patientUid) }
    val retained = savedIds.filter { id -> loading.any { id.startsWith(it) } }.toSet()
    val suspended = savedIds.filter { id -> uncertain.any { id.startsWith(it) } }.toSet()
    val sources = snapshots.flatMap { snapshot ->
      val shown = snapshot.section as? CareSection.Shown ?: return@flatMap emptyList()
      shown.data
          .filter { it.id.isNotBlank() }
          .map { appointment ->
            val patient = snapshot.patient
            Source(
                patient,
                appointment,
                "${prefix(patient.patientUid)}${appointment.id}",
            )
          }
    }
    val byId = sources.associateBy { it.id }
    val disabledPrefixes =
        snapshots
            .filter { choices[it.patient.patientUid]?.appointments == false }
            .map { prefix(it.patient.patientUid) }
    val disabled =
        (byId.keys + retained).filter { id -> disabledPrefixes.any { id.startsWith(it) } }.toSet()
    // An explicit off choice must apply even while this patient's data is loading.
    if (disabled.any { it in retained })
        reconciliation.pauseSaved(caregiver, disabled intersect retained)
    val formatted = AppointmentReminderText { appointment, zone ->
      val source = byId.getValue(appointment.id)
      text.format(source.patient.patientFirstName, source.appointment, zone)
    }
    val result =
        reconciliation.reconcile(
            caregiver,
            AppointmentReminderReconciliation.Snapshot(
                sources.map { it.appointment.copy(id = it.id) },
                complete = true,
                retained = retained,
                repairIds =
                    byId.keys.filter { id -> repair.any { id.startsWith(prefix(it)) } }.toSet(),
            ),
            true,
            repair.isNotEmpty(),
            formatted,
            disabled,
            suspended,
        )
    if (snapshots.any { it.section is CareSection.Failed }) AppointmentReminderSync.FAILED
    else result
  }

  // Firestore document IDs cannot contain a slash, so patient prefixes never overlap.
  private fun prefix(patient: String) = "$patient/"

  private data class PatientAppointments(
      val patient: JoinedCareCircle,
      val section: CareSection<List<Appointment>>,
  )

  private data class Source(
      val patient: JoinedCareCircle,
      val appointment: Appointment,
      val id: String,
  )
}
