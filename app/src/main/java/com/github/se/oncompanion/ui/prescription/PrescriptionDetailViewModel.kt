// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.prescription

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.se.oncompanion.domain.carecircle.CareSection
import com.github.se.oncompanion.domain.carecircle.CaregiverName
import com.github.se.oncompanion.domain.carecircle.ObserveCareSection
import com.github.se.oncompanion.domain.carecircle.ResolveCareCircleAccess
import com.github.se.oncompanion.domain.carecircle.ResolveSectionAccess
import com.github.se.oncompanion.domain.medication.ManageMedicationSchedule
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.auth.signedInUid
import com.github.se.oncompanion.model.carecircle.CareCircleRepository
import com.github.se.oncompanion.model.carecircle.CareCircleRepositoryProvider
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.observeMemberNames
import com.github.se.oncompanion.model.medication.MedicationRepository
import com.github.se.oncompanion.model.medication.MedicationRepositoryProvider
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.user.UserProfileRepository
import com.github.se.oncompanion.model.user.UserProfileRepositoryProvider
import com.github.se.oncompanion.ui.common.DeleteConfirmation
import com.github.se.oncompanion.ui.common.DeletePhase
import com.github.se.oncompanion.ui.common.HasDeletePhase
import com.github.se.oncompanion.ui.common.currentDay
import java.time.Clock
import java.time.LocalDate
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * What the prescription detail shows.
 *
 * @property prescription the prescription, or `null` while loading, after an error, or if it
 *   doesn't exist
 * @property load where reading it is at: shown with no [prescription] means it doesn't exist
 * @property delete where the deletion of the prescription is at
 * @property canChange whether edit and delete are allowed in this section
 * @property today the current date, which says where each medication is; `null` when unknown
 */
data class PrescriptionDetailUiState(
    val prescription: Prescription? = null,
    val load: PrescriptionsLoad = PrescriptionsLoad.LOADING,
    override val delete: DeletePhase = DeletePhase.IDLE,
    val canChange: Boolean = true,
    val today: LocalDate? = null,
) : HasDeletePhase {
  /**
   * The prescription is shown and can be corrected: not after a read error, when what is on screen
   * may be out of date.
   */
  val canEdit: Boolean
    get() =
        canChange && prescription != null && load == PrescriptionsLoad.SHOWN && !delete.isUnderWay

  /** The prescription is shown and can be deleted. */
  override val canDelete: Boolean
    get() = canEdit
}

/**
 * What the detail shows while the prescription is read again, with the access known: the
 * prescription kept from before, a read error over it, or a spinner while nothing is kept. After
 * the access was lost, the read has to show the prescription again first, even if one were still
 * held.
 */
internal fun PrescriptionDetailUiState.loadWhileReading(): PrescriptionsLoad =
    when (load) {
      PrescriptionsLoad.SHOWN,
      PrescriptionsLoad.LOADING ->
          if (prescription == null) PrescriptionsLoad.LOADING else PrescriptionsLoad.SHOWN
      // A read error stays shown over the prescription kept from before it; with none kept, the
      // new read is under way
      PrescriptionsLoad.FAILED ->
          if (prescription == null) PrescriptionsLoad.LOADING else PrescriptionsLoad.FAILED
      PrescriptionsLoad.NOT_SHARED,
      PrescriptionsLoad.NOT_SIGNED_IN,
      PrescriptionsLoad.NO_ACCESS -> PrescriptionsLoad.LOADING
    }

/**
 * Loads one prescription of the signed-in user and keeps it up to date, so a correction saved in
 * the form shows when the user comes back. The repository reads from the local cache, so the detail
 * also works offline. Deletes the prescription once the user confirms. In caregiver mode, the
 * prescription is the followed patient's when shared; editing and deleting require the patient's
 * permission for Prescriptions.
 *
 * @param patientUid in caregiver mode, the patient whose prescription is shown; null for the user's
 *   own
 * @param profileRepository the caregiver's profile, for the first name the patient is told deleted
 *   it
 * @param clock the current date, which says where each medication is
 */
class PrescriptionDetailViewModel(
    private val prescriptionId: String,
    private val authRepository: AuthRepository = AuthRepositoryProvider.repository,
    private val medicationRepository: MedicationRepository =
        MedicationRepositoryProvider.repository,
    private val manageMedicationSchedule: ManageMedicationSchedule =
        ManageMedicationSchedule(medicationRepository),
    private val patientUid: String? = null,
    resolveSection: ResolveSectionAccess =
        ResolveSectionAccess(ResolveCareCircleAccess(auth = authRepository), authRepository),
    private val careCircleRepository: CareCircleRepository =
        CareCircleRepositoryProvider.repository,
    profileRepository: UserProfileRepository = UserProfileRepositoryProvider.repository,
    private val clock: Clock = Clock.systemDefaultZone(),
) : ViewModel() {

  private val caregiverName = CaregiverName(profileRepository, authRepository)

  private val observeSection = ObserveCareSection(resolveSection)

  private val _uiState = MutableStateFlow(PrescriptionDetailUiState(today = LocalDate.now(clock)))
  val uiState: StateFlow<PrescriptionDetailUiState> = _uiState.asStateFlow()

  private var observation: Job? = null

  private val deletion =
      DeleteConfirmation(
          uiState = _uiState,
          scope = viewModelScope,
          tag = TAG,
          item = "the prescription $prescriptionId",
          withDelete = { state, delete -> state.copy(delete = delete) },
      )

  init {
    load()
  }

  /**
   * Keeps [PrescriptionDetailUiState.today] the current date: now, then at each midnight, until the
   * returned job is cancelled. The screen runs it while it is shown.
   */
  fun followToday(): Job = viewModelScope.launch {
    currentDay(clock).collect { today -> _uiState.update { it.copy(today = today) } }
  }

  /** Starts (or, after an error, restarts) observing the prescription. */
  fun load() {
    _uiState.update { it.copy(load = PrescriptionsLoad.LOADING) }
    observe()
  }

  /** Observes the prescription in place of the current observation, keeping what is shown. */
  private fun observe() {
    // Only one read at a time, so a second retry doesn't add a second listener
    observation?.cancel()
    observation = viewModelScope.launch {
      var hasShown = false
      observeSection(CarePermission.PRESCRIPTIONS, patientUid) { ownerUid ->
            // A rejected prescription is gone for everyone, as a deleted one
            val prescription =
                medicationRepository.observePrescription(ownerUid, prescriptionId).map {
                  it?.takeUnless(Prescription::isRejected)
                }
            // The patient sees the name they gave the member who added it; a caregiver the stored
            // one
            if (patientUid != null) prescription
            else
                prescription.combine(careCircleRepository.observeMemberNames(ownerUid)) { it, names
                  ->
                  it?.namedBy(names)
                }
          }
          .collect { section ->
            _uiState.update {
              val next = it.showing(section)
              // A changed access must be checked again before offering an old action.
              if (hasShown && section is CareSection.Loading && section.accessKnown)
                  next.copy(canChange = false, delete = next.delete.afterRead(false))
              else next
            }
            if (section is CareSection.Shown) hasShown = true
          }
    }
  }

  /**
   * The detail for [section]. Without a prescription to show, the delete confirmation is dropped,
   * so it doesn't reopen by itself once the prescription is back.
   */
  private fun PrescriptionDetailUiState.showing(
      section: CareSection<Prescription?>
  ): PrescriptionDetailUiState =
      when (section) {
        // What is shown stays until the prescription arrives (e.g. after a failed deletion), but
        // not while the access itself isn't known: then nothing of it may show
        is CareSection.Loading ->
            if (section.accessKnown) copy(load = loadWhileReading())
            else
                copy(
                    prescription = null,
                    load = PrescriptionsLoad.LOADING,
                    canChange = false,
                    delete = delete.afterRead(false),
                )
        // Nothing to read: not shared, or nobody to read it for
        CareSection.NoAccess,
        CareSection.NotShared ->
            copy(
                prescription = null,
                load =
                    if (section == CareSection.NotShared) PrescriptionsLoad.NOT_SHARED
                    else noAccessLoad(authRepository),
                canChange = false,
                delete = delete.afterRead(false),
            )
        is CareSection.Failed ->
            copy(
                load = PrescriptionsLoad.FAILED,
                delete = delete.afterRead(false),
            )
        // A prescription deleted elsewhere can't be deleted here: the confirmation is dropped
        is CareSection.Shown ->
            copy(
                prescription = section.data,
                load = PrescriptionsLoad.SHOWN,
                canChange = section.canEditEntries,
                delete =
                    delete.afterRead(deletable = section.data != null && section.canEditEntries),
            )
      }

  /** Asks the user to confirm the deletion. Nothing is deleted before [confirmDelete]. */
  fun requestDelete() = deletion.request()

  /** Closes the confirmation and keeps the prescription. Ignored while it is being deleted. */
  fun cancelDelete() = deletion.cancel()

  /**
   * Deletes the prescription with its medications, through [ManageMedicationSchedule] like every
   * medication write; a caregiver's deletion tells the patient. Returns once it is deleted on the
   * device, also offline: the list no longer shows it and the server deletes it when there is a
   * connection.
   */
  fun confirmDelete() =
      deletion.confirm(
          signedInUid = { authRepository.signedInUid(TAG) },
          stopObserving = { observation?.cancel() },
          delete = { uid ->
            // The actor authenticates the write; the prescription belongs to the followed patient,
            // who is told who deleted it
            if (patientUid == null) manageMedicationSchedule.delete(uid, prescriptionId)
            else
                manageMedicationSchedule.delete(
                    patientUid,
                    prescriptionId,
                    deletedBy = uid,
                    deletedByName = caregiverName(uid),
                )
          },
          onFailure = { observe() },
      )

  private companion object {
    const val TAG = "PrescriptionDetailViewModel"
  }
}
