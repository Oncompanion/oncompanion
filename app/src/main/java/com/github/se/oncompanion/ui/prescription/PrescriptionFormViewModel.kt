// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.prescription

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.se.oncompanion.domain.carecircle.CareSection
import com.github.se.oncompanion.domain.carecircle.CaregiverEditSession
import com.github.se.oncompanion.domain.carecircle.CaregiverName
import com.github.se.oncompanion.domain.carecircle.ObserveCareSection
import com.github.se.oncompanion.domain.carecircle.ResolveCareCircleAccess
import com.github.se.oncompanion.domain.carecircle.ResolveSectionAccess
import com.github.se.oncompanion.domain.medication.ManageMedicationSchedule
import com.github.se.oncompanion.domain.medication.MedicationDraft
import com.github.se.oncompanion.domain.medication.PrescriptionDraft
import com.github.se.oncompanion.domain.medication.ReminderTimes
import com.github.se.oncompanion.domain.medication.SimilarPrescription
import com.github.se.oncompanion.domain.medication.scan.MedicationDetail
import com.github.se.oncompanion.domain.medication.scan.ScannedField
import com.github.se.oncompanion.domain.medication.scan.ScannedPrescription
import com.github.se.oncompanion.domain.medication.similarPrescription
import com.github.se.oncompanion.domain.medication.toDraft
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.auth.signedInUid
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.MedicationRepository
import com.github.se.oncompanion.model.medication.MedicationRepositoryProvider
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.medication.PrescriptionConfirmation
import com.github.se.oncompanion.model.medication.visible
import com.github.se.oncompanion.model.user.UserProfileRepository
import com.github.se.oncompanion.model.user.UserProfileRepositoryProvider
import com.github.se.oncompanion.ui.common.SavePhase
import java.time.Clock
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Why saving the prescription failed, so the screen can show the right message. */
enum class PrescriptionFormError {
  /** Nobody is signed in (e.g. the session expired): the user has to sign in again. */
  NOT_SIGNED_IN,
  /**
   * Saving failed on the device. Never a refusal by the server, see
   * [PrescriptionFormViewModel.save].
   */
  SAVE_FAILED,
  /** Rejecting a prescription a caregiver added failed on the device. */
  REJECT_FAILED,
  /**
   * The prescription to reject was confirmed meanwhile (e.g. on another device): nothing changed.
   */
  ALREADY_CONFIRMED,
}

/**
 * Whether the form has the prescription it works on, so the screen can show the form, a progress
 * indicator, or why there is nothing to edit.
 */
enum class PrescriptionFormLoad {
  /** The form can be filled in: a new prescription, or the saved one once it is read. */
  READY,
  /** The saved prescription is being read. */
  LOADING,
  /**
   * There is no such prescription: it was deleted (e.g. from another device), or the device is
   * offline and has never loaded it.
   */
  NOT_FOUND,
  /** Nobody is signed in (e.g. the session expired): the user has to sign in again. */
  NOT_SIGNED_IN,
  /** Reading the prescription failed. Not a connection problem: offline, the cache answers. */
  FAILED,
  /** The patient does not allow this caregiver to edit prescriptions. */
  NOT_ALLOWED,
}

/** Where the patient is in reviewing a prescription that a caregiver added for them. */
enum class PrescriptionReview {
  /** Nothing to review: a new prescription, the patient's own, or one a caregiver is editing. */
  NONE,
  /**
   * Added by a caregiver and waiting for the patient: saving confirms it, or it can be rejected.
   */
  TO_CONFIRM,
  /** The patient asked to reject it and hasn't confirmed or cancelled yet. */
  CONFIRMING_REJECTION,
  /** The patient rejected it, which ends the form: it no longer exists, not even its detail. */
  REJECTED,
}

/**
 * What the prescription form shows.
 *
 * @property draft the prescription as typed so far
 * @property openMedication position in the draft of the medication open for editing
 * @property startDateChosen for each medication of the draft, in order: whether the user chose its
 *   start date. Until then it follows the date of the prescription.
 * @property nameTouched for each medication of the draft, in order: whether the user edited its
 *   name or left it for another medication. A missing name is only flagged from then on.
 * @property save where saving the prescription is; once [SavePhase.SAVED], the form is done
 * @property error why the last save failed, until it has been shown
 * @property isEditing the form corrects a saved prescription instead of adding a new one
 * @property load whether the form can be filled in. Until it is [PrescriptionFormLoad.READY],
 *   [draft] isn't the saved prescription and must not be shown.
 * @property isScanned the draft was read from a scan: the patient reviews it before saving
 * @property toCheck the details read from the scan the patient should check, until they edit them
 * @property leftOut how many medications the scan read beyond what a prescription can hold
 * @property dateFound whether the scan read a date; if not, the date is today's
 * @property renewalOf a saved prescription with the same medications on another date: this one
 *   looks like its renewal, said above the form
 * @property alreadySaved a saved prescription this one is the same as: Save asked first whether to
 *   save it anyway
 * @property review where the patient is in reviewing a prescription a caregiver added
 * @property canChange whether editing and saving are currently authorized
 * @property pendingAddedByName who added a pending prescription the caregiver is editing; this
 *   keeps its status visible without offering patient-only Confirm or Reject
 */
data class PrescriptionFormUiState(
    val draft: PrescriptionDraft,
    val openMedication: Int = 0,
    val startDateChosen: List<Boolean> = draft.medications.map { true },
    val nameTouched: List<Boolean> = draft.medications.map { true },
    val save: SavePhase = SavePhase.EDITING,
    val error: PrescriptionFormError? = null,
    val isEditing: Boolean = false,
    val load: PrescriptionFormLoad = PrescriptionFormLoad.READY,
    val isScanned: Boolean = false,
    val toCheck: Set<ScannedField> = emptySet(),
    val leftOut: Int = 0,
    val dateFound: Boolean = true,
    val renewalOf: Prescription? = null,
    val alreadySaved: Prescription? = null,
    val review: PrescriptionReview = PrescriptionReview.NONE,
    val canChange: Boolean = true,
    val pendingAddedByName: String? = null,
) {
  /** The prescription was added by a caregiver and the patient is reviewing it. */
  val isToConfirm: Boolean
    get() = review != PrescriptionReview.NONE

  /** The patient asked to reject the prescription and hasn't confirmed or cancelled yet. */
  val isConfirmingRejection: Boolean
    get() = review == PrescriptionReview.CONFIRMING_REJECTION

  /** Another medication can be added: the prescription isn't full. */
  val canAddMedication: Boolean
    get() = draft.medications.size < Prescription.MAX_MEDICATIONS

  /** A medication can be removed: a prescription keeps at least one. */
  val canRemoveMedication: Boolean
    get() = draft.medications.size > 1

  /**
   * Positions of the medications that can't be saved as they are, so the screen can show which ones
   * block Save, also when they aren't open.
   */
  val invalidMedications: Set<Int>
    get() = draft.medications.indices.filterNot { draft.medications[it].isValid() }.toSet()

  /**
   * The prescription can be saved: the form has its prescription, the draft is valid and nothing is
   * being saved.
   */
  val canSave: Boolean
    get() =
        canChange &&
            load == PrescriptionFormLoad.READY &&
            draft.isValid() &&
            save == SavePhase.EDITING

  /**
   * The scan read only part of the prescription: it didn't find one of the details still to check.
   */
  val isPartlyRead: Boolean
    get() = toCheck.any { isNotFound(it) }

  /** Whether the scan didn't find [field], rather than read it unsurely. */
  fun isNotFound(field: ScannedField): Boolean =
      when (field) {
        ScannedField.PrescribedBy -> draft.prescribedBy.isBlank()
        // A prescription always has a date: without one, the scan used today's
        ScannedField.PrescribedOn -> !dateFound
        is ScannedField.OfMedication ->
            draft.medications.getOrNull(field.position)?.isEmpty(field.detail) ?: false
      }
}

/** Whether this medication has nothing for [detail]. */
internal fun MedicationDraft.isEmpty(detail: MedicationDetail) =
    when (detail) {
      MedicationDetail.NAME -> name.isBlank()
      MedicationDetail.DOSAGE -> dosage.isBlank()
      MedicationDetail.FREQUENCY -> frequency.isBlank()
      MedicationDetail.DURATION -> durationDays == null
    }

/**
 * The prescription form: the user types a prescription and its medications, one open for editing at
 * a time, then saves it. Nothing is saved before the user confirms with Save.
 *
 * Given a [prescriptionId], the form corrects that saved prescription instead: it reads it (see
 * [load]), starts from what was saved, and Save replaces it. The fields and their validation are
 * the same as for a new prescription.
 *
 * @param medicationRepository reads the prescription to correct. Writes go through
 *   [manageMedicationSchedule].
 * @param manageMedicationSchedule saves the prescription; by default through
 *   [medicationRepository], so the form never reads from one repository and writes to another
 * @param clock the current date, which a new prescription starts with
 * @param initialDraft what the form starts with; `null` for an empty form. Replaced by the saved
 *   prescription when [prescriptionId] is given.
 * @param prescriptionId the saved prescription to correct; `null` to add a new one
 * @param scan the prescription read from a scan, which the form starts from instead of
 *   [initialDraft]: the patient reviews it, with the details to check marked
 * @param patientUid in caregiver mode, the patient whose prescriptions get the new one; null for
 *   the user's own. It is saved waiting for the patient to confirm it, signed with the caregiver's
 *   first name, and the rules only accept it if the patient lets them add prescriptions. A saved
 *   one may be edited with the patient's edit permission, preserving its confirmation status.
 * @param profileRepository the caregiver's profile, for the first name their prescription is signed
 *   with
 */
class PrescriptionFormViewModel(
    private val authRepository: AuthRepository = AuthRepositoryProvider.repository,
    private val medicationRepository: MedicationRepository =
        MedicationRepositoryProvider.repository,
    private val manageMedicationSchedule: ManageMedicationSchedule =
        ManageMedicationSchedule(medicationRepository),
    clock: Clock = Clock.systemDefaultZone(),
    initialDraft: PrescriptionDraft? = null,
    private val prescriptionId: String? = null,
    scan: ScannedPrescription? = null,
    private val patientUid: String? = null,
    profileRepository: UserProfileRepository = UserProfileRepositoryProvider.repository,
    resolveSection: ResolveSectionAccess =
        ResolveSectionAccess(ResolveCareCircleAccess(auth = authRepository), authRepository),
) : ViewModel() {

  /** The first name a caregiver's prescription is signed with. */
  private val caregiverName = CaregiverName(profileRepository, authRepository)

  // A new form follows the date of the prescription; in a given draft every start date is chosen
  private val _uiState =
      MutableStateFlow(
          if (scan != null) {
            PrescriptionFormUiState(
                scan.draft.cutToLimits(),
                isScanned = true,
                toCheck = scan.toCheck,
                leftOut = scan.leftOut,
                dateFound = scan.dateFound,
            )
          } else if (initialDraft != null) PrescriptionFormUiState(initialDraft.cutToLimits())
          else
              emptyDraft(LocalDate.now(clock)).let {
                PrescriptionFormUiState(
                    it,
                    startDateChosen = listOf(false),
                    nameTouched = listOf(false),
                )
              }
      )
  val uiState: StateFlow<PrescriptionFormUiState> = _uiState.asStateFlow()

  private var observation: Job? = null
  private var saving: Job? = null
  private val observeSection = ObserveCareSection(resolveSection)
  private val caregiverEdit = patientUid != null && prescriptionId != null
  private val editingActor = authRepository.currentUser?.uid
  private val emptyDate = LocalDate.now(clock)
  private val editSession = CaregiverEditSession()

  // The draft the form last started from: while the form still shows it, the user changed nothing
  private var shownDraft: PrescriptionDraft? = null

  // The prescriptions already saved, which a new one is compared with
  private var saved: List<Prescription> = emptyList()

  init {
    // A saved prescription has to be read before the form can show it
    if (prescriptionId != null) {
      _uiState.update { it.copy(isEditing = true, load = PrescriptionFormLoad.LOADING) }
    } else observeSaved()
    load()
    if (caregiverEdit) followEditingAccount()
  }

  /**
   * Drops the patient's draft if the account changes or its authentication can no longer be read.
   */
  private fun followEditingAccount() {
    viewModelScope.launch {
      try {
        authRepository.observeCurrentUser().collect {
          if (it?.uid != editingActor) clearPatientEdit(PrescriptionFormLoad.NOT_SIGNED_IN)
        }
      } catch (e: CancellationException) {
        throw e
      } catch (_: Exception) {
        clearPatientEdit(PrescriptionFormLoad.FAILED)
      }
    }
  }

  /**
   * Follows the prescriptions already saved, from the device's cache when offline, so a new one can
   * be compared with them: the patient's, confirmed or not, also when a caregiver adds one. A
   * rejected prescription is no longer a duplicate, also for the patient, so it is left out, as the
   * list leaves it out. Comparing is only a warning: if they can't be read, the form works as
   * before.
   */
  private fun observeSaved() {
    val uid = authRepository.signedInUid(TAG) ?: return
    viewModelScope.launch {
      try {
        medicationRepository.observePrescriptions(patientUid ?: uid).collect { prescriptions ->
          saved = prescriptions.visible()
          _uiState.update { it.withRenewal() }
        }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.w(TAG, "Couldn't read the saved prescriptions to compare with", e)
      }
    }
  }

  /**
   * Starts (or, after an error, restarts) observing the saved prescription to correct, and starts
   * the form from it. The screen calls it to try again when the prescription couldn't be loaded.
   *
   * The form keeps following the saved prescription while it is open:
   * - A prescription that arrives later (e.g. once the connection is back on a device that had
   *   never loaded it) fills the form by itself.
   * - A change made elsewhere refreshes the form while it still shows what was saved (the user
   *   changed nothing, or undid their changes). Otherwise it is ignored, so nothing replaces what
   *   they are correcting. It is also ignored while saving and once saved.
   * - A deletion makes the form [PrescriptionFormLoad.NOT_FOUND] right away, also while saving, and
   *   what was typed is dropped: there is nothing left to correct.
   *
   * Does nothing for a new prescription, which has nothing to read, and once the form is
   * [PrescriptionFormLoad.READY]: it is already following the prescription.
   *
   * Every saved start date counts as chosen and every name as touched, as in a draft the form is
   * given. This is the only place the form reads a prescription.
   */
  fun load() {
    val id = prescriptionId ?: return
    if (_uiState.value.load == PrescriptionFormLoad.READY) return
    observation?.cancel()
    _uiState.update { it.copy(load = PrescriptionFormLoad.LOADING) }
    if (caregiverEdit) {
      followPatientEdit(id)
      return
    }
    val uid = authRepository.signedInUid(TAG)
    if (uid == null) {
      _uiState.update { it.copy(load = PrescriptionFormLoad.NOT_SIGNED_IN) }
      return
    }
    observation = viewModelScope.launch {
      try {
        medicationRepository.observePrescription(uid, id).collect(::show)
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.e(TAG, "Failed to load the prescription $id", e)
        _uiState.update { it.copy(load = PrescriptionFormLoad.FAILED) }
      }
    }
  }

  /** Follows the shared edit permission and cached record through the existing section boundary. */
  private fun followPatientEdit(id: String) {
    observation = viewModelScope.launch {
      observeSection(CarePermission.PRESCRIPTIONS, patientUid) { owner ->
            medicationRepository.observePrescription(owner, id)
          }
          .collect(::showPatientEdit)
    }
  }

  /** Applies the section result without retaining a draft after authorization is lost. */
  private fun showPatientEdit(section: CareSection<Prescription?>) {
    val actor = editingActor
    if (actor == null || authRepository.currentUser?.uid != actor) {
      clearPatientEdit(PrescriptionFormLoad.NOT_SIGNED_IN)
      return
    }
    when (section) {
      is CareSection.Shown -> {
        if (!section.canEditEntries) clearPatientEdit(PrescriptionFormLoad.NOT_ALLOWED)
        else {
          editSession.grant(actor)
          _uiState.update { it.copy(canChange = true) }
          show(section.data)
        }
      }
      is CareSection.Loading -> {
        if (!section.accessKnown) clearPatientEdit(PrescriptionFormLoad.LOADING)
        else {
          editSession.invalidate()
          saving?.cancel()
          _uiState.update { it.copy(canChange = false, save = SavePhase.EDITING) }
        }
      }
      is CareSection.Failed -> clearPatientEdit(PrescriptionFormLoad.FAILED)
      CareSection.NotShared,
      CareSection.NoAccess -> clearPatientEdit(PrescriptionFormLoad.NOT_ALLOWED)
    }
  }

  /**
   * Access/session loss drops private drafts and cancels writes that have not yet been enqueued.
   */
  private fun clearPatientEdit(load: PrescriptionFormLoad) {
    editSession.invalidate()
    saving?.cancel()
    shownDraft = null
    _uiState.value =
        PrescriptionFormUiState(
            emptyDraft(emptyDate),
            isEditing = true,
            load = load,
            canChange = false,
        )
  }

  /** A save completion still belongs to the account and permission that started it. */
  private fun isCurrentSave(uid: String, session: Int): Boolean =
      authRepository.currentUser?.uid == uid &&
          (!caregiverEdit || editSession.permits(uid, session))

  /**
   * Applies what is saved for the prescription to correct, `null` if it doesn't exist. Like every
   * change to the state, it runs on the main thread, so reading then writing the state can't lose
   * an update.
   */
  private fun show(saved: Prescription?) {
    val state = _uiState.value
    // Once saved, the form is done: what arrives next is its own save
    if (state.save == SavePhase.SAVED) return
    // The form's own rejection moves the prescription apart: it leaves before reject()
    // returns, which isn't a deletion
    val rejecting = state.save == SavePhase.SAVING && state.isConfirmingRejection
    if (saved == null && rejecting) return
    // A deletion ends the form at once, also while saving
    if (saved == null) {
      _uiState.value = state.copy(load = PrescriptionFormLoad.NOT_FOUND)
      return
    }
    // While saving, the form keeps showing what is being saved: also its own rejection, which
    // arrives before reject() returns
    if (state.save == SavePhase.SAVING) return
    // A prescription rejected elsewhere is gone for the patient, as a deleted one
    if (saved.isRejected) {
      _uiState.value = state.copy(load = PrescriptionFormLoad.NOT_FOUND)
      return
    }
    val draft = saved.toDraft().cutToLimits()
    val isPending = saved.confirmation == PrescriptionConfirmation.PENDING
    val pendingAddedByName = saved.addedByName.takeIf { patientUid != null && isPending }
    // A form in use is left alone if the user changed it, and also if the same content arrives
    // again (e.g. the server confirmed it), which would close the medication they opened
    val ready = state.load == PrescriptionFormLoad.READY
    if (ready && (state.draft != shownDraft || draft == state.draft)) {
      _uiState.value =
          state.copy(
              review = reviewOf(isPending, asked = state.isConfirmingRejection),
              pendingAddedByName = pendingAddedByName,
          )
      return
    }
    // Anything typed before a deletion or a failure is dropped: the form starts from what is saved
    shownDraft = draft
    _uiState.value =
        PrescriptionFormUiState(
            draft,
            isEditing = true,
            error = state.error,
            review = reviewOf(isPending, asked = false),
            pendingAddedByName = pendingAddedByName,
        )
  }

  /**
   * Where the patient is in reviewing the prescription, given whether it [isPending] and whether
   * they were [asked] about rejecting it. Only the patient reviews it; once it is confirmed (e.g.
   * on another device), nothing is left to reject, so a question they were asked closes too.
   */
  private fun reviewOf(isPending: Boolean, asked: Boolean): PrescriptionReview =
      when {
        patientUid != null || !isPending -> PrescriptionReview.NONE
        asked -> PrescriptionReview.CONFIRMING_REJECTION
        else -> PrescriptionReview.TO_CONFIRM
      }

  /** Text longer than the prescription can store is cut. */
  fun onPrescribedByChange(value: String) {
    edit { state ->
      state
          .withDraft { it.copy(prescribedBy = value.take(Prescription.MAX_PRESCRIBED_BY_LENGTH)) }
          .checked(ScannedField.PrescribedBy)
    }
  }

  /**
   * Changes the patient's note. It is kept as typed, also beyond what a prescription can store, so
   * the field can say why it can't be saved instead of cutting what was typed.
   */
  fun onNoteChange(value: String) {
    edit { state -> state.withDraft { it.copy(note = value) } }
  }

  /**
   * Changes the date of the prescription. The start date of a medication follows it as long as the
   * user hasn't chosen one.
   */
  fun onPrescribedOnChange(date: LocalDate) {
    edit { state ->
      state
          .withDraft { draft ->
            draft.copy(
                prescribedOn = date,
                medications =
                    draft.medications.mapIndexed { position, medication ->
                      if (state.startDateChosen[position]) medication
                      else medication.copy(startDate = date)
                    },
            )
          }
          .checked(ScannedField.PrescribedOn)
    }
  }

  /** Text longer than a medication can store is cut. */
  fun onMedicationNameChange(value: String) {
    edit { state ->
      state
          .withOpenMedication { it.copy(name = value.take(Medication.MAX_TEXT_LENGTH)) }
          .withOpenNameTouched()
          .openChecked(MedicationDetail.NAME)
    }
  }

  /** Text longer than a medication can store is cut. */
  fun onDosageChange(value: String) {
    editOpenMedication(MedicationDetail.DOSAGE) {
      it.copy(dosage = value.take(Medication.MAX_TEXT_LENGTH))
    }
  }

  /**
   * Text longer than a medication can store is cut. Reminders already on follow the new frequency:
   * one per dose it says, from the times the patient chose, so a frequency typed letter by letter
   * or changed and back keeps them. A caregiver's change leaves them as they are: only the patient
   * chooses them.
   */
  fun onFrequencyChange(value: String) {
    editOpenMedication(MedicationDetail.FREQUENCY) {
      val frequency = value.take(Medication.MAX_TEXT_LENGTH)
      if (patientUid != null) it.copy(frequency = frequency)
      else
          it.copy(
              frequency = frequency,
              reminderTimes = ReminderTimes.fit(it.chosenReminderTimes, frequency),
          )
    }
  }

  /**
   * Turns the open medication's reminders on, at the times suggested by its frequency, or off. A
   * frequency the app can't read suggests none: the patient chooses the first time
   * ([onReminderTimeChange]). Nothing is scheduled before the prescription is saved.
   */
  fun onRemindChange(on: Boolean) {
    editReminders { if (on) ReminderTimes.suggested(it.frequency) else emptyList() }
  }

  /**
   * Moves the open medication's reminder at [index] to [time], to the minute. With reminders off,
   * [time] is the first one the patient chose, for a frequency that suggests none.
   */
  fun onReminderTimeChange(index: Int, time: LocalTime) {
    val minute = time.truncatedTo(ChronoUnit.MINUTES)
    editReminders { medication ->
      if (medication.reminderTimes.isEmpty()) listOf(minute)
      else medication.reminderTimes.mapIndexed { i, old -> if (i == index) minute else old }
    }
  }

  /**
   * Adds a reminder to the open medication, when its frequency lets the patient choose how many.
   */
  fun addReminderTime() {
    editReminders {
      if (!ReminderTimes.canAdd(it.reminderTimes, it.frequency)) it.reminderTimes
      else it.reminderTimes + ReminderTimes.added(it.reminderTimes)
    }
  }

  /** Removes the open medication's reminder at [index], keeping one at least. */
  fun removeReminderTime(index: Int) {
    editReminders {
      if (!ReminderTimes.canRemove(it.reminderTimes, it.frequency)) it.reminderTimes
      else it.reminderTimes.filterIndexed { i, _ -> i != index }
    }
  }

  /**
   * Changes the first day of intake of the open medication. From then on it no longer follows the
   * date of the prescription, even if the user chose the same day.
   */
  fun onStartDateChange(date: LocalDate) {
    edit { state ->
      state
          .withOpenMedication { it.copy(startDate = date) }
          .copy(
              startDateChosen =
                  state.startDateChosen.mapIndexed { position, chosen ->
                    chosen || position == state.openMedication
                  }
          )
    }
  }

  /**
   * Keeps the digits of [value] as a number of days, [MAX_DURATION_DIGITS] at most; no digit means
   * no end.
   */
  fun onDurationChange(value: String) {
    val days = value.filter(Char::isDigit).take(MAX_DURATION_DIGITS).toIntOrNull()
    editOpenMedication(MedicationDetail.DURATION) { it.copy(durationDays = days) }
  }

  /**
   * Adds an empty medication at the end, starting on the date of the prescription, and opens it.
   * Does nothing if the prescription is full.
   */
  fun addMedication() {
    edit { state ->
      if (!state.canAddMedication) return@edit state
      val added = MedicationDraft(startDate = state.draft.prescribedOn)
      state.copy(
          draft = state.draft.copy(medications = state.draft.medications + added),
          openMedication = state.draft.medications.size,
          startDateChosen = state.startDateChosen + false,
          // The medication the user leaves counts as touched, the new one doesn't yet
          nameTouched = state.withOpenNameTouched().nameTouched + false,
      )
    }
  }

  /** Opens the medication at [position] for editing. Ignores a position that doesn't exist. */
  fun openMedication(position: Int) {
    _uiState.update { state ->
      // The medication the user leaves counts as touched: a missing name is flagged from then on
      if (position in state.draft.medications.indices) {
        state.withOpenNameTouched().copy(openMedication = position)
      } else state
    }
  }

  /**
   * Removes the medication at [position]. The medication that was open stays open; if it is the one
   * removed, the next one opens (or the previous one, if it was the last). Does nothing if it is
   * the only medication or if the position doesn't exist.
   */
  fun removeMedication(position: Int) {
    edit { state ->
      if (!state.canRemoveMedication || position !in state.draft.medications.indices) {
        return@edit state
      }
      val remaining = state.draft.medications.filterIndexed { index, _ -> index != position }
      // Medications after the removed one move up by one position
      val open =
          if (position < state.openMedication) state.openMedication - 1 else state.openMedication
      state.copy(
          draft = state.draft.copy(medications = remaining),
          openMedication = open.coerceAtMost(remaining.lastIndex),
          startDateChosen = state.startDateChosen.filterIndexed { index, _ -> index != position },
          nameTouched = state.nameTouched.filterIndexed { index, _ -> index != position },
          // The removed medication's details have nothing left to check; the others move with it
          toCheck =
              state.toCheck.mapNotNullTo(mutableSetOf()) { field ->
                when {
                  field !is ScannedField.OfMedication -> field
                  field.position == position -> null
                  field.position > position -> field.copy(position = field.position - 1)
                  else -> field
                }
              },
      )
    }
  }

  /**
   * Saves the prescription through [ManageMedicationSchedule]: a new one is added, a saved one
   * ([PrescriptionFormUiState.isEditing]) is replaced. Does nothing unless
   * [PrescriptionFormUiState.canSave]. Saving returns as soon as the prescription is stored on the
   * device, also offline.
   *
   * If the prescription to correct was deleted since the form was opened (e.g. from another
   * device), or while saving, nothing is saved and the form becomes
   * [PrescriptionFormLoad.NOT_FOUND] instead of saved. See [ManageMedicationSchedule.update] for
   * what this can't catch.
   *
   * [PrescriptionFormError.SAVE_FAILED] only covers what fails before that, on the device. If the
   * server refuses the prescription later, the form isn't told: it has already reported the save as
   * done, and Firestore then undoes the write. Don't rely on it for server errors.
   */
  fun save() = save(confirmed = false)

  /** Saves the prescription although it is the same as [PrescriptionFormUiState.alreadySaved]. */
  fun saveAnyway() {
    if (_uiState.value.alreadySaved == null) return
    _uiState.update { it.copy(alreadySaved = null) }
    save(confirmed = true)
  }

  /** Goes back to the form without saving: the patient keeps editing it. */
  fun keepEditing() {
    _uiState.update { it.copy(alreadySaved = null) }
  }

  /**
   * Saves, unless a new prescription is the same as a saved one and the patient hasn't [confirmed]
   * it: [PrescriptionFormUiState.alreadySaved] then asks first.
   */
  private fun save(confirmed: Boolean) {
    val state = _uiState.value
    if (!state.canSave) return
    val uid = authRepository.signedInUid(TAG)
    if (uid == null) {
      _uiState.update { it.copy(error = PrescriptionFormError.NOT_SIGNED_IN) }
      return
    }
    if (!confirmed && asksAboutTheSame(state.draft)) return
    _uiState.update { it.copy(save = SavePhase.SAVING, error = null) }
    val session = editSession.generation
    saving = viewModelScope.launch { saveDraft(uid, state.draft, session) }
  }

  /** Writes the submitted draft and reports its result only to the session that submitted it. */
  private suspend fun saveDraft(uid: String, draft: PrescriptionDraft, session: Int) {
    try {
      if (!isCurrentSave(uid, session)) return
      val stillExists = write(uid, draft, session)
      if (!isCurrentSave(uid, session)) return
      finishSaving(stillExists)
    } catch (e: CancellationException) {
      throw e
    } catch (_: NotSignedIn) {
      if (caregiverEdit && !isCurrentSave(uid, session)) return
      showSaveError(PrescriptionFormError.NOT_SIGNED_IN)
    } catch (e: Exception) {
      if (!isCurrentSave(uid, session)) return
      Log.e(TAG, "Failed to save the prescription: ${e.javaClass.simpleName}")
      showSaveError(PrescriptionFormError.SAVE_FAILED)
    }
  }

  /** A deletion observed during saving takes precedence over a successful local write. */
  private fun finishSaving(stillExists: Boolean) {
    _uiState.update {
      if (stillExists && it.load != PrescriptionFormLoad.NOT_FOUND) {
        it.copy(save = SavePhase.SAVED)
      } else it.copy(save = SavePhase.EDITING, load = PrescriptionFormLoad.NOT_FOUND)
    }
  }

  /** A local failure leaves the current draft available for correction or retry. */
  private fun showSaveError(error: PrescriptionFormError) {
    _uiState.update { it.copy(save = SavePhase.EDITING, error = error) }
  }

  /**
   * Writes [draft] for the signed-in [uid]: corrects the saved prescription, adds the user's own,
   * or adds it for the patient a caregiver follows.
   *
   * @return `false` if the prescription to correct no longer exists
   */
  private suspend fun write(uid: String, draft: PrescriptionDraft, session: Int): Boolean =
      when {
        caregiverEdit -> {
          val name = caregiverName(uid)
          currentCoroutineContext().ensureActive()
          if (!isCurrentSave(uid, session)) throw NotSignedIn()
          manageMedicationSchedule.update(
              requireNotNull(patientUid),
              requireNotNull(prescriptionId),
              draft,
              editedBy = uid,
              editedByName = name,
          )
        }
        prescriptionId != null -> manageMedicationSchedule.update(uid, prescriptionId, draft)
        patientUid != null -> addForThePatient(patientUid, uid, draft)
        else -> {
          manageMedicationSchedule.add(uid, draft)
          true
        }
      }

  /**
   * Adds [draft] to [patientUid]'s prescriptions, signed by the caregiver [uid] and waiting for the
   * patient. Reading the name can take a while: if the caregiver signed out meanwhile, nothing is
   * saved and the form says they have to sign in again.
   *
   * @return `true` once saved
   */
  private suspend fun addForThePatient(
      patientUid: String,
      uid: String,
      draft: PrescriptionDraft,
  ): Boolean {
    val name = caregiverName(uid)
    // Reading the name can take a while: the form may be gone, or the account changed, meanwhile
    currentCoroutineContext().ensureActive()
    if (authRepository.signedInUid(TAG) != uid) throw NotSignedIn()
    manageMedicationSchedule.add(patientUid, draft, addedBy = uid, addedByName = name)
    return true
  }

  /** The caregiver signed out while their prescription was being signed. */
  private class NotSignedIn : Exception()

  /**
   * Whether a new [draft] is the same as a saved prescription:
   * [PrescriptionFormUiState.alreadySaved] then asks the patient before saving it again.
   */
  private fun asksAboutTheSame(draft: PrescriptionDraft): Boolean {
    if (prescriptionId != null) return false
    val same = similarPrescription(draft, saved) as? SimilarPrescription.Same ?: return false
    _uiState.update { it.copy(alreadySaved = same.prescription) }
    return true
  }

  /**
   * Asks the patient to confirm the rejection of the prescription a caregiver added. Nothing is
   * rejected before [reject].
   */
  fun requestRejection() {
    if (patientUid != null) return
    _uiState.update {
      if (it.isToConfirm && it.load == PrescriptionFormLoad.READY && it.save == SavePhase.EDITING)
          it.copy(review = PrescriptionReview.CONFIRMING_REJECTION)
      else it
    }
  }

  /** Closes the rejection question: the patient keeps reviewing the prescription. */
  fun cancelRejection() {
    _uiState.update {
      if (it.isConfirmingRejection) it.copy(review = PrescriptionReview.TO_CONFIRM) else it
    }
  }

  /**
   * Rejects the prescription, once the patient confirmed it: it disappears from their
   * prescriptions, Planning and the Overview, and is never reminded. The form is then done, as
   * after saving. If it was deleted or decided elsewhere meanwhile, nothing is rejected: the form
   * then shows what is saved, as it follows the prescription.
   */
  fun reject() {
    if (patientUid != null) return
    val state = _uiState.value
    val id = prescriptionId
    if (!state.isConfirmingRejection || state.save != SavePhase.EDITING || id == null) return
    val uid = authRepository.signedInUid(TAG)
    if (uid == null) {
      _uiState.update {
        it.copy(review = PrescriptionReview.TO_CONFIRM, error = PrescriptionFormError.NOT_SIGNED_IN)
      }
      return
    }
    _uiState.update { it.copy(save = SavePhase.SAVING, error = null) }
    viewModelScope.launch {
      try {
        val rejected = manageMedicationSchedule.reject(uid, id)
        _uiState.update { if (rejected) it.rejected() else it.confirmedElsewhere() }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        Log.e(TAG, "Failed to reject the prescription", e)
        _uiState.update {
          it.copy(
              save = SavePhase.EDITING,
              review = PrescriptionReview.TO_CONFIRM,
              error = PrescriptionFormError.REJECT_FAILED,
          )
        }
      }
    }
  }

  /** The patient rejected the prescription: the form is done. */
  private fun PrescriptionFormUiState.rejected() =
      copy(save = SavePhase.SAVED, review = PrescriptionReview.REJECTED, error = null)

  /**
   * Nothing was rejected, as the prescription was confirmed elsewhere: the patient is told, unless
   * it was deleted meanwhile, which shows as not found by itself.
   */
  private fun PrescriptionFormUiState.confirmedElsewhere() =
      copy(
          save = SavePhase.EDITING,
          review = PrescriptionReview.NONE,
          error =
              PrescriptionFormError.ALREADY_CONFIRMED.takeIf { load == PrescriptionFormLoad.READY },
      )

  /** The error has been shown. */
  fun clearError() {
    _uiState.update { it.copy(error = null) }
  }

  /**
   * Applies a change the user made to the form. Ignored until the form has its prescription, while
   * the prescription is being saved and once it is saved: the form would no longer show what was
   * saved.
   */
  private fun edit(transform: (PrescriptionFormUiState) -> PrescriptionFormUiState) {
    _uiState.update { state ->
      val locked =
          !state.canChange ||
              state.load != PrescriptionFormLoad.READY ||
              state.save != SavePhase.EDITING
      if (locked) state else transform(state).withRenewal()
    }
  }

  private fun editOpenMedication(
      detail: MedicationDetail,
      transform: (MedicationDraft) -> MedicationDraft,
  ) {
    edit { it.withOpenMedication(transform).openChecked(detail) }
  }

  /**
   * Changes the reminder times of the open medication. Only the patient chooses them: a caregiver's
   * form leaves them as they are.
   */
  private fun editReminders(times: (MedicationDraft) -> List<LocalTime>) {
    if (patientUid != null) return
    edit { state ->
      state.withOpenMedication {
        val chosen = times(it)
        it.copy(reminderTimes = chosen, chosenReminderTimes = chosen)
      }
    }
  }

  /**
   * Sets [PrescriptionFormUiState.renewalOf] to the saved prescription with the same medications on
   * another date, or to null when there is none. A correction of a saved prescription is never
   * compared, so its renewalOf stays null.
   */
  private fun PrescriptionFormUiState.withRenewal() =
      copy(
          renewalOf =
              if (isEditing) null
              else (similarPrescription(draft, saved) as? SimilarPrescription.Renewal)?.prescription
      )

  /** The patient edited [field]: it is no longer to check. */
  private fun PrescriptionFormUiState.checked(field: ScannedField) = copy(toCheck = toCheck - field)

  /** The patient edited [detail] of the open medication: it is no longer to check. */
  private fun PrescriptionFormUiState.openChecked(detail: MedicationDetail) =
      checked(ScannedField.OfMedication(openMedication, detail))

  private fun PrescriptionFormUiState.withOpenNameTouched() =
      copy(
          nameTouched =
              nameTouched.mapIndexed { position, touched -> touched || position == openMedication }
      )

  private fun PrescriptionFormUiState.withDraft(
      transform: (PrescriptionDraft) -> PrescriptionDraft
  ) = copy(draft = transform(draft))

  private fun PrescriptionFormUiState.withOpenMedication(
      transform: (MedicationDraft) -> MedicationDraft
  ) = withDraft { draft ->
    draft.copy(
        medications =
            draft.medications.mapIndexed { position, medication ->
              if (position == openMedication) transform(medication) else medication
            }
    )
  }

  private companion object {
    const val TAG = "PrescriptionFormViewModel"

    /** Enough digits for [Medication.MAX_DURATION_DAYS]. */
    const val MAX_DURATION_DIGITS = 4

    /**
     * The draft with its text cut to what a prescription can store, as typed text is. A draft the
     * form is given (e.g. read from a scan) can be longer, and nothing on screen could say why Save
     * is disabled.
     */
    fun PrescriptionDraft.cutToLimits() =
        copy(
            prescribedBy = prescribedBy.take(Prescription.MAX_PRESCRIBED_BY_LENGTH),
            medications =
                medications.map {
                  it.copy(
                      name = it.name.take(Medication.MAX_TEXT_LENGTH),
                      dosage = it.dosage.take(Medication.MAX_TEXT_LENGTH),
                      frequency = it.frequency.take(Medication.MAX_TEXT_LENGTH),
                  )
                },
        )

    /** A prescription of [today] with one medication to fill in, starting the same day. */
    fun emptyDraft(today: LocalDate) =
        PrescriptionDraft(
            prescribedOn = today,
            medications = listOf(MedicationDraft(startDate = today)),
        )
  }
}
