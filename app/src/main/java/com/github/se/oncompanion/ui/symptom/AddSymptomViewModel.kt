// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.se.oncompanion.domain.carecircle.CareSection
import com.github.se.oncompanion.domain.carecircle.CaregiverEditSession
import com.github.se.oncompanion.domain.carecircle.CaregiverName
import com.github.se.oncompanion.domain.carecircle.ObserveCareSection
import com.github.se.oncompanion.domain.carecircle.ResolveSectionAccess
import com.github.se.oncompanion.domain.notification.NotifyThePatient
import com.github.se.oncompanion.domain.symptom.SymptomDraft
import com.github.se.oncompanion.domain.symptom.parseSpokenSymptom
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.auth.signedInUid
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.notification.NotificationRepository
import com.github.se.oncompanion.model.notification.NotificationRepositoryProvider
import com.github.se.oncompanion.model.speech.DeclinedDownloads
import com.github.se.oncompanion.model.speech.DeclinedDownloadsProvider
import com.github.se.oncompanion.model.speech.OfflineSpeech
import com.github.se.oncompanion.model.speech.SpeechError
import com.github.se.oncompanion.model.speech.SpeechEvent
import com.github.se.oncompanion.model.speech.SpeechLanguage
import com.github.se.oncompanion.model.speech.SpeechRecognizer
import com.github.se.oncompanion.model.speech.SpeechRecognizerProvider
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomRepository
import com.github.se.oncompanion.model.symptom.SymptomRepositoryProvider
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.model.symptom.sameName
import com.github.se.oncompanion.model.user.UserProfileRepository
import com.github.se.oncompanion.model.user.UserProfileRepositoryProvider
import com.github.se.oncompanion.ui.common.SavePhase
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Why saving the symptom failed, so the screen can show the right message. */
enum class AddSymptomError {
  /** Nobody is signed in (e.g. the session expired): the user has to sign in again. */
  NOT_SIGNED_IN,
  /** Saving failed on the device. Never a refusal by the server, see [AddSymptomViewModel.save]. */
  SAVE_FAILED,
}

/**
 * The symptom being edited, as it was loaded, with its day and time in the phone's time zone: what
 * the form started from.
 */
data class EditedSymptom(val entry: SymptomEntry, val date: LocalDate, val time: LocalTime)

/**
 * What the symptom form shows, when logging a new symptom or editing one.
 *
 * @property now the current day and time, in the phone's time zone, kept up to date by
 *   [AddSymptomViewModel.refreshNow]: the day "Today" and "Yesterday" are counted from, and the
 *   latest day that can be picked
 * @property startedAt when the form opened, or the check-in sheet started a new check-in: the day
 *   and time the symptom is logged at until the user picks others. It doesn't move while the form
 *   is open, so the time shown is the one saved. Zoned, so a form opened in the hour repeated when
 *   the clocks go back saves the moment it opened
 * @property types the symptoms picked, in the order the user picked them
 * @property strengths how strong each picked symptom was, for those the user gave a strength
 *   (optional, so logging takes as few taps as possible)
 * @property strengthOf the picked symptom the slider sets: the last one picked, or another the user
 *   chose; `null` when none is picked
 * @property unpickedStrengths the strengths of symptoms the user unpicked, given back if they pick
 *   them again (a mistaken tap doesn't lose a strength); never saved
 * @property intensity the single intensity of an entry logged before strengths, while it is edited:
 *   kept as it was until a symptom is given a strength, then dropped (the form says it is replaced,
 *   see [isOverallReplaced]), never copied onto the symptoms (it said how bad the whole entry
 *   felt). It comes back once no symptom has a strength again, so clearing a strength undoes it.
 *   `null` otherwise
 * @property date the day the user chose, or `null` for [startedAt]'s. Choosing only a time sets it
 *   to [startedAt]'s day, the one the form shows, also if the form stays open past midnight
 * @property time the time the user chose, or `null` for [startedAt]'s
 * @property otherName which symptom [SymptomType.OTHER] is ("Hiccups"); required when it is picked
 * @property otherNameListedAs the symptom of the list [otherName] already names ("Nausea"), if any:
 *   it is picked there, so one entry never names it twice
 * @property notes free text
 * @property isInFuture the chosen day and time are later than now, which can't be saved
 * @property save where saving the symptom is; once [SavePhase.SAVED], the form is done
 * @property error why the last save failed, until the screen has shown it
 * @property isEditing the form edits a symptom already logged instead of logging a new one
 * @property edited the symptom being edited, once it is loaded
 * @property isLoading the symptom to edit is loading
 * @property hasLoadError the symptom to edit couldn't be loaded (or nobody is signed in)
 * @property isEditUnavailable the caregiver cannot currently add or edit symptoms
 * @property discardedDraft unsaved add input was cleared when access changed
 * @property isAddingForPatient whether live caregiver add access protects this draft
 * @property isNotFound the symptom to edit doesn't exist (e.g. deleted on another device)
 * @property canDictate the phone has a speech recognizer, so the symptom can be dictated
 * @property voice where dictating is, shown instead of the form; `null` while the form shows
 * @property isDrafted the form was filled from what the patient said, so they should check it
 * @property leavesOnClose the form was opened to speak ("Speak how you feel" on the Overview) and
 *   hasn't been shown yet, so closing the voice screen leaves instead of showing an empty form
 */
data class AddSymptomUiState(
    val now: LocalDateTime,
    val startedAt: ZonedDateTime = now.atZone(ZoneId.systemDefault()),
    val types: List<SymptomType> = emptyList(),
    val strengths: Map<SymptomType, Int> = emptyMap(),
    val strengthOf: SymptomType? = null,
    val unpickedStrengths: Map<SymptomType, Int> = emptyMap(),
    val intensity: Int? = null,
    val date: LocalDate? = null,
    val time: LocalTime? = null,
    val otherName: String = "",
    val otherNameListedAs: SymptomType? = null,
    val notes: String = "",
    val isInFuture: Boolean = false,
    val save: SavePhase = SavePhase.EDITING,
    val error: AddSymptomError? = null,
    val isEditing: Boolean = false,
    val isAddingForPatient: Boolean = false,
    val discardedDraft: Boolean = false,
    val edited: EditedSymptom? = null,
    val isLoading: Boolean = false,
    val hasLoadError: Boolean = false,
    val isNotFound: Boolean = false,
    val isEditUnavailable: Boolean = false,
    val canDictate: Boolean = false,
    val voice: VoiceUiState? = null,
    val isDrafted: Boolean = false,
    val leavesOnClose: Boolean = false,
) {
  /** Fields are shown only after access is confirmed and any existing entry is loaded. */
  val isFormShown: Boolean
    get() =
        !isLoading &&
            !hasLoadError &&
            !isNotFound &&
            !isEditUnavailable &&
            (!isEditing || edited != null)

  /** The day or time differs from the symptom being edited; always true when logging. */
  val isWhenChanged: Boolean
    get() = edited == null || date != edited.date || time != edited.time

  /**
   * Something differs from the symptom being edited; always true when logging. The order of the
   * types doesn't count, so unticking and re-ticking one isn't a change.
   */
  val hasChanges: Boolean
    get() =
        edited == null ||
            isWhenChanged ||
            types.toSet() != edited.entry.types.toSet() ||
            strengths != edited.entry.strengths ||
            intensity != edited.entry.overallIntensity() ||
            savedOtherName != edited.entry.otherName ||
            notes.trim().ifEmpty { null } != edited.entry.notes

  /**
   * The single intensity of the entry being edited, if it was logged before strengths: the form
   * keeps saying it while the user sets strengths, so its line doesn't vanish under their finger.
   */
  val overallFromBefore: Int?
    get() = edited?.entry?.overallIntensity()

  /** The strengths now set replace [overallFromBefore]: saving drops it. */
  val isOverallReplaced: Boolean
    get() = overallFromBefore != null && intensity == null

  /** "Other" is picked, so the user names it: the form asks "Which symptom?". */
  val isOtherPicked: Boolean
    get() = SymptomType.OTHER in types

  /** "Other" is picked but not named yet. */
  val isMissingOtherName: Boolean
    get() = isOtherPicked && otherName.isBlank()

  /** "Other" is named after a symptom of the list, which can't be saved: it's picked there. */
  val isOtherNameListed: Boolean
    get() = isOtherPicked && otherNameListedAs != null

  /** The name saved with the symptom: only with "Other", without the spaces around it. */
  val savedOtherName: String?
    get() = otherName.trim().ifEmpty { null }?.takeIf { isOtherPicked }

  /** Neither a day nor a time is chosen: the symptom happens "now". */
  val isNow: Boolean
    get() = date == null && time == null

  /**
   * The symptom can be saved: something is picked, nothing is missing or being saved, and when
   * editing, something changed.
   */
  val canSave: Boolean
    get() =
        isFormShown &&
            types.isNotEmpty() &&
            !isMissingOtherName &&
            !isOtherNameListed &&
            !isInFuture &&
            save == SavePhase.EDITING &&
            hasChanges
}

/**
 * The symptom form. Without [symptomId], it logs a new symptom: the user picks one or more symptoms
 * and saves them, optionally with how bad they felt, when, and notes. With [symptomId], it edits
 * that symptom: the form starts from what was logged and every field can be changed. Nothing is
 * saved before the user taps Save.
 *
 * In caregiver mode, it logs the symptom in the journal of [patientUid], signed with the
 * caregiver's uid and first name; the rules only accept it if the patient lets them add symptoms.
 * It edits one of the patient's the same way, signed as its last editor, if the patient lets them
 * edit and delete symptoms. A new symptom a caregiver logs also tells the patient, in their "Your
 * circle" sheet; an edit doesn't.
 *
 * @param clock the current time, and the time zone the day and time are chosen in
 * @param symptomId the symptom to edit, or `null` to log a new one
 * @param patientUid in caregiver mode, the patient whose journal gets the new or edited symptom;
 *   null for the user's own
 * @param profileRepository the caregiver's profile, for the first name the symptom is signed with
 * @param speechRecognizer listens when the symptom is dictated
 * @param locale the phone's language: a symptom is dictated in French on a French phone, in English
 *   otherwise
 * @param symptomName the name of each symptom of the list, as the form shows it, so "Other" isn't
 *   named after one of them
 * @param picked what is already filled in when logging a new one: what was chosen in the Overview's
 *   check-in sheet before Speak instead (the symptoms and their strengths, when, the note and the
 *   name of "Other"); the user can still change it. Ignored when editing
 * @param declinedDownloads the languages the patient said Not now to downloading for offline
 *   dictation, so they aren't offered again in the next forms
 * @param speakOnOpen the form is opened to speak ("Speak how you feel" on the Overview, or Speak
 *   instead in its check-in sheet): it shows the voice screen at once and starts dictating in
 *   [onOpened]. Ignored when editing or when the phone can't listen
 * @param notificationRepository where the patient is told of a symptom a caregiver logged for them
 */
class AddSymptomViewModel(
    private val authRepository: AuthRepository = AuthRepositoryProvider.repository,
    private val symptomRepository: SymptomRepository = SymptomRepositoryProvider.repository,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val symptomId: String? = null,
    private val patientUid: String? = null,
    private val profileRepository: UserProfileRepository = UserProfileRepositoryProvider.repository,
    private val speechRecognizer: SpeechRecognizer = SpeechRecognizerProvider.recognizer,
    private val locale: Locale = Locale.getDefault(),
    picked: PickedSymptoms = PickedSymptoms(),
    private val symptomName: (SymptomType) -> String,
    private val declinedDownloads: DeclinedDownloads = DeclinedDownloadsProvider.declined,
    speakOnOpen: Boolean = false,
    notificationRepository: NotificationRepository = NotificationRepositoryProvider.repository,
    resolveSection: ResolveSectionAccess = ResolveSectionAccess(auth = authRepository),
) : ViewModel() {

  /** The first name a caregiver's symptom is signed with. */
  private val caregiverName = CaregiverName(profileRepository, authRepository)

  private val notifyThePatient = NotifyThePatient(notificationRepository)
  private val caregiverForm = patientUid != null
  private var addGrantSeen = false
  private val editingActor = if (caregiverForm) authRepository.signedInUid(TAG) else null
  private val editAccess = CaregiverEditSession()
  private val observeSection = ObserveCareSection(resolveSection)
  private var editObservation: Job? = null

  private val canDictate = speechRecognizer.isAvailable()

  /** Opened to speak, and dictating hasn't started yet: [onOpened] starts it. */
  private var speakPending = speakOnOpen && symptomId == null && canDictate

  /** What is ticked when the form opens: [picked] when logging a new symptom, nothing to edit. */
  private val startPicks = picked.takeIf { symptomId == null } ?: PickedSymptoms()

  private val _uiState =
      MutableStateFlow(
          startedNow()
              .copy(
                  types = startPicks.types,
                  // Only the picked symptoms' strengths, within what can be saved
                  strengths =
                      startPicks.strengths.filter { (type, strength) ->
                        type in startPicks.types &&
                            strength in SymptomEntry.MIN_INTENSITY..SymptomEntry.MAX_INTENSITY
                      },
                  // The slider on the last one picked, as after tapping it
                  strengthOf = startPicks.types.lastOrNull(),
                  date = startPicks.date,
                  time = startPicks.time,
                  otherName = startPicks.otherName,
                  otherNameListedAs = listedAs(startPicks.otherName),
                  notes = startPicks.notes,
                  isEditing = symptomId != null,
                  isAddingForPatient = caregiverForm && symptomId == null,
                  isLoading = caregiverForm,
                  canDictate = canDictate,
                  // The voice screen from the start, so the empty form never flashes before it
                  voice = VoiceUiState.Preparing.takeIf { speakPending && !caregiverForm },
                  leavesOnClose = speakPending,
              )
              // A time chosen in the sheet that is later than now is flagged here too
              .withFutureCheck()
      )
  val uiState: StateFlow<AddSymptomUiState> = _uiState.asStateFlow()

  init {
    load()
  }

  /**
   * Loads the symptom to edit (again, after an error) and fills the form with it. Loaded once: a
   * change made on another device meanwhile doesn't replace what the user is typing. Does nothing
   * for a patient logging a new symptom. Caregiver additions recheck live access.
   */
  fun load() {
    if (caregiverForm) {
      observeCaregiverForm(symptomId)
      return
    }
    val id = symptomId ?: return
    _uiState.update { it.copy(isLoading = true, hasLoadError = false, isNotFound = false) }
    val uid = authRepository.signedInUid(TAG)
    if (uid == null) {
      _uiState.update { it.copy(isLoading = false, hasLoadError = true) }
      return
    }
    viewModelScope.launch {
      // Null when the symptom no longer exists (e.g. deleted on another device)
      val entry: SymptomEntry? =
          try {
            // A caregiver edits the patient's symptom
            symptomRepository.observeSymptom(patientUid ?: uid, id).first()
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            Log.e(TAG, "Failed to load the symptom $id", e)
            _uiState.update { it.copy(isLoading = false, hasLoadError = true) }
            return@launch
          }
      _uiState.update {
        if (entry == null) it.copy(isLoading = false, isNotFound = true)
        else it.filledWith(entry).withFutureCheck()
      }
    }
  }

  private fun observeCaregiverForm(id: String?) {
    editObservation?.cancel()
    if (id != null || addGrantSeen) clearCaregiverDraft(EditFeedback.LOADING)
    editObservation = viewModelScope.launch {
      observeSection(CarePermission.SYMPTOMS, patientUid) { owner ->
            if (id == null) flowOf(null) else symptomRepository.observeSymptom(owner, id)
          }
          .collect { section -> applyCaregiverAccess(id, section) }
    }
  }

  private fun applyCaregiverAccess(id: String?, section: CareSection<SymptomEntry?>) {
    val actor = editingActor
    if (actor == null || authRepository.currentUser?.uid != actor) {
      clearCaregiverDraft(EditFeedback.FAILED)
      return
    }
    when (section) {
      is CareSection.Shown ->
          if (if (id == null) section.canAdd else section.canEditEntries)
              showCaregiverDraft(actor, id, section.data)
          else clearCaregiverDraft(EditFeedback.UNAVAILABLE)
      is CareSection.Loading -> showCaregiverLoading(id, section)
      is CareSection.Failed -> clearCaregiverDraft(EditFeedback.FAILED)
      else -> clearCaregiverDraft(EditFeedback.UNAVAILABLE)
    }
  }

  private fun showCaregiverLoading(id: String?, section: CareSection.Loading) {
    // A change in edit rights does not invalidate a still-confirmed add grant.
    if (id == null && section.accessKnown && section.canAdd) return
    if (id == null && !addGrantSeen) _uiState.update { it.copy(isLoading = true) }
    else clearCaregiverDraft(EditFeedback.LOADING)
  }

  private fun showCaregiverDraft(actor: String, id: String?, entry: SymptomEntry?) {
    if (editAccess.permits(actor)) return
    if (id != null && entry == null) {
      clearCaregiverDraft(EditFeedback.NOT_FOUND)
      return
    }
    editAccess.grant(actor)
    addGrantSeen = true
    _uiState.update {
      if (entry != null) it.filledWith(entry).withFutureCheck()
      else
          it.copy(
              isLoading = false,
              hasLoadError = false,
              isEditUnavailable = false,
              discardedDraft = false,
              voice = VoiceUiState.Preparing.takeIf { speakPending },
          )
    }
  }

  private enum class EditFeedback {
    LOADING,
    FAILED,
    NOT_FOUND,
    UNAVAILABLE,
  }

  // Permission loss clears typed and dictated details and invalidates pending saves.
  private fun clearCaregiverDraft(feedback: EditFeedback) {
    val old = _uiState.value
    val discarded =
        old.discardedDraft ||
            (old.isAddingForPatient &&
                (old.types.isNotEmpty() ||
                    old.notes.isNotBlank() ||
                    old.otherName.isNotBlank() ||
                    old.date != null ||
                    old.time != null))
    editAccess.invalidate()
    addGrantSeen = true
    cancelVoice()
    _uiState.value =
        startedNow()
            .copy(
                isEditing = symptomId != null,
                isAddingForPatient = caregiverForm && symptomId == null,
                discardedDraft = discarded,
                canDictate = canDictate,
                isLoading = feedback == EditFeedback.LOADING,
                hasLoadError = feedback == EditFeedback.FAILED,
                isNotFound = feedback == EditFeedback.NOT_FOUND,
                isEditUnavailable = feedback == EditFeedback.UNAVAILABLE,
            )
  }

  private fun canFinishMutation(uid: String, attempt: Int): Boolean =
      !caregiverForm || editAccess.permitsCurrent(authRepository.signedInUid(TAG), uid, attempt)

  /** The form showing [entry], the symptom being edited. */
  private fun AddSymptomUiState.filledWith(entry: SymptomEntry): AddSymptomUiState {
    val at = entry.occurredAt.atZone(clock.zone)
    val edited = EditedSymptom(entry, at.toLocalDate(), at.toLocalTime())
    return copy(
        isLoading = false,
        edited = edited,
        types = entry.types,
        strengths = entry.strengths,
        strengthOf = entry.types.firstOrNull(),
        intensity = entry.overallIntensity(),
        date = edited.date,
        time = edited.time,
        otherName = entry.otherName.orEmpty(),
        otherNameListedAs = listedAs(entry.otherName.orEmpty()),
        notes = entry.notes.orEmpty(),
    )
  }

  /**
   * Starts a new check-in from the Overview's sheet: an empty form with [picked] ticked, or nothing
   * for "More…", whatever the last check-in left (saved, or closed without saving). Ignored when
   * editing, and while a symptom is being saved, so a save in progress is never lost.
   */
  fun startCheckIn(picked: SymptomType?) {
    _uiState.update { state ->
      if (state.isEditing || !state.isFormShown || state.save == SavePhase.SAVING) state
      else
          startedNow()
              .copy(
                  types = listOfNotNull(picked),
                  strengthOf = picked,
                  canDictate = canDictate,
              )
    }
  }

  /**
   * Picks [type], so the slider asks how strong it was, or unpicks it if it is already picked: its
   * strength is put aside, not saved, and comes back if it is picked again; the slider moves to the
   * last symptom still picked.
   */
  fun toggleType(type: SymptomType) {
    edit { state ->
      if (type in state.types) {
        val types = state.types - type
        val strength = state.strengths[type]
        state
            .copy(
                types = types,
                strengthOf = state.strengthOf.takeIf { it != type } ?: types.lastOrNull(),
                unpickedStrengths =
                    strength?.let { state.unpickedStrengths + (type to it) }
                        ?: state.unpickedStrengths,
            )
            .withStrengths(state.strengths - type)
      } else {
        val strength = state.unpickedStrengths[type]
        state
            .copy(
                types = state.types + type,
                strengthOf = type,
                unpickedStrengths = state.unpickedStrengths - type,
            )
            .withStrengths(strength?.let { state.strengths + (type to it) } ?: state.strengths)
      }
    }
  }

  /** Lets the slider set the strength of [type], if it is picked. */
  fun selectStrengthOf(type: SymptomType) {
    edit { if (type in it.types) it.copy(strengthOf = type) else it }
  }

  /**
   * Sets the strength of the symptom the slider is on. Values outside
   * [SymptomEntry.MIN_INTENSITY]..[SymptomEntry.MAX_INTENSITY] are ignored. The intensity of an
   * entry from before is hidden: the symptoms now say how strong they were.
   */
  fun onStrengthChange(strength: Int) {
    if (strength !in SymptomEntry.MIN_INTENSITY..SymptomEntry.MAX_INTENSITY) return
    edit { state ->
      val type = state.strengthOf ?: return@edit state
      state.withStrengths(state.strengths + (type to strength))
    }
  }

  /**
   * Takes the strength off the symptom the slider is on, so none is saved for it. Once no symptom
   * has one, an entry from before gets its intensity back.
   */
  fun clearStrength() {
    edit { state -> state.strengthOf?.let { state.withStrengths(state.strengths - it) } ?: state }
  }

  /**
   * The form with [strengths], and the intensity of an entry from before shown only while no
   * symptom has a strength (see [AddSymptomUiState.intensity]).
   */
  private fun AddSymptomUiState.withStrengths(strengths: Map<SymptomType, Int>): AddSymptomUiState =
      copy(
          strengths = strengths,
          intensity = edited?.entry?.overallIntensity().takeIf { strengths.isEmpty() },
      )

  /** Chooses the day the symptom was felt. */
  fun onDateChange(date: LocalDate) {
    edit { it.copy(date = date).withFutureCheck() }
  }

  /**
   * Chooses the time the symptom was felt, on the day the form shows: the day chosen, or the day it
   * opened.
   */
  fun onTimeChange(time: LocalTime) {
    edit { it.copy(date = it.date ?: it.startedAt.toLocalDate(), time = time).withFutureCheck() }
  }

  /**
   * Updates [AddSymptomUiState.now] and checks again whether the chosen day and time are later than
   * now, since time passes while the form is open. The time the symptom is logged at stays at
   * [AddSymptomUiState.startedAt]. Returns how long until the next minute starts, when the screen
   * should call it again.
   */
  fun refreshNow(): Duration {
    val now = LocalDateTime.now(clock)
    _uiState.update { it.copy(now = now).withFutureCheck() }
    return Duration.between(now, now.truncatedTo(ChronoUnit.MINUTES).plusMinutes(1))
  }

  /**
   * Names the "Other" symptom; a name longer than an entry can store is cut, after the spaces
   * before it, which aren't saved.
   */
  fun onOtherNameChange(name: String) {
    val otherName = name.trimStart().take(SymptomEntry.MAX_OTHER_NAME_LENGTH)
    edit { it.copy(otherName = otherName, otherNameListedAs = listedAs(otherName)) }
  }

  /** Text longer than an entry can store is cut, after the spaces before it, which aren't saved. */
  fun onNotesChange(notes: String) {
    edit { it.copy(notes = notes.trimStart().take(SymptomEntry.MAX_NOTES_LENGTH)) }
  }

  /** The symptom of the list called [name], however it's typed ("nausea", " Nausea "). */
  private fun listedAs(name: String): SymptomType? =
      SymptomType.entries.firstOrNull {
        it != SymptomType.OTHER && sameName(symptomName(it)) == sameName(name)
      }

  /**
   * Saves the symptom for the signed-in user, if [AddSymptomUiState.canSave]: a new one, or the
   * changes to the one being edited. Without a chosen day or time, it is when the form opened, as
   * the form shows; an edit that doesn't change the day and time keeps the exact moment it had.
   * Saving returns as soon as the symptom is stored on the device, also offline.
   *
   * [AddSymptomError.SAVE_FAILED] only covers what fails before that, on the device. If the server
   * refuses the symptom later, the form isn't told: Firestore undoes the write.
   */
  fun save() {
    // Time passes while the form is open: a chosen time can only be checked now
    val state = _uiState.updateAndGet { it.copy(now = LocalDateTime.now(clock)).withFutureCheck() }
    if (!state.canSave) return
    val uid = authRepository.signedInUid(TAG)
    if (uid == null) {
      _uiState.update { it.copy(error = AddSymptomError.NOT_SIGNED_IN) }
      return
    }
    val attempt = editAccess.generation
    val entry =
        SymptomEntry(
            id = symptomId.orEmpty(),
            types = state.types,
            occurredAt = state.effectiveOccurredAt(),
            intensity = state.intensity,
            strengths = state.strengths,
            notes = state.notes.trim().ifEmpty { null },
            otherName = state.savedOtherName,
        )
    _uiState.update { it.copy(save = SavePhase.SAVING, error = null) }
    viewModelScope.launch {
      try {
        if (!canFinishMutation(uid, attempt)) return@launch
        val stored = store(uid, entry, attempt)
        if (!canFinishMutation(uid, attempt)) return@launch
        if (!stored) {
          _uiState.update {
            it.copy(save = SavePhase.EDITING, error = AddSymptomError.NOT_SIGNED_IN)
          }
          return@launch
        }
        _uiState.update { it.copy(save = SavePhase.SAVED) }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        if (!canFinishMutation(uid, attempt)) return@launch
        Log.e(TAG, "Failed to save the symptom", e)
        _uiState.update { it.copy(save = SavePhase.EDITING, error = AddSymptomError.SAVE_FAILED) }
      }
    }
  }

  /** The session listening to the patient, if one is running. */
  private var listening: Job? = null

  /**
   * The patient wants to dictate the symptom. Without the microphone ([hasMicrophone] false), the
   * app first says why it needs it; the screen then asks Android and calls [onMicrophoneAnswer].
   */
  fun onSpeak(hasMicrophone: Boolean) {
    if (!_uiState.value.canStartDictating) return
    if (hasMicrophone) startDictating()
    else _uiState.update { it.copy(voice = VoiceUiState.ExplainingMicrophone) }
  }

  /**
   * The screen is shown. Opened to speak ("Speak how you feel" on the Overview), it starts
   * dictating as if the patient tapped Speak instead, only once: showing the screen again after a
   * rotation doesn't restart it.
   */
  fun onOpened(hasMicrophone: Boolean) {
    if (!speakPending || !_uiState.value.isFormShown) return
    speakPending = false
    onSpeak(hasMicrophone)
  }

  /**
   * Android's answer when asked for the microphone: listens if [granted]. An answer that comes
   * after the patient left dictating (cancelled, or the app was restarted meanwhile) is ignored.
   */
  fun onMicrophoneAnswer(granted: Boolean) {
    val state = _uiState.value
    if (state.voice != VoiceUiState.ExplainingMicrophone || !state.canStartDictating) return
    if (granted) startDictating()
    else _uiState.update { it.copy(voice = VoiceUiState.MicrophoneRefused) }
  }

  /**
   * The patient allowed the microphone in the phone's settings after refusing it: listens right
   * away. Only while the form still says the microphone is off, so it never starts listening after
   * they left dictating.
   */
  fun onMicrophoneAllowedInSettings() {
    val state = _uiState.value
    if (state.voice == VoiceUiState.MicrophoneRefused && state.canStartDictating) startDictating()
  }

  /**
   * The patient accepted the offer: asks the phone to download their language, then listens. The
   * phone may ask them to confirm in its own dialog first; the app waits until it closes, then asks
   * the phone again, so it only says the language is downloading if the patient confirmed. A dialog
   * cancelled is a no, like [onNotNow]: not offered again until the app restarts.
   */
  fun onDownloadForOffline() {
    val offer = _uiState.value.voice as? VoiceUiState.OfferingOffline ?: return
    speechRecognizer.downloadForOffline(offer.language)
    _uiState.update { it.copy(voice = VoiceUiState.Preparing) }
    // Cancelled by cancelVoice, like the first question to the phone
    checkingOffline = viewModelScope.launch {
      // Waits for the phone's dialog (a phone may show none), then until the patient closed it
      val dialogShown =
          withTimeoutOrNull(DOWNLOAD_DIALOG_DELAY) { isOnScreen.first { !it } } != null
      isOnScreen.first { it }
      val support = askPhone(offer.language)
      // Still downloadable once the phone's dialog closed: the patient cancelled it
      if (dialogShown && support == OfflineSpeech.DOWNLOADABLE) {
        declinedDownloads.decline(offer.language)
      }
      continueDictating(offer = null)
    }
  }

  /** Whether the screen is in front; not while the phone's download dialog covers it. */
  private val isOnScreen = MutableStateFlow(true)

  /** The screen is in front again, e.g. after the phone's download dialog closed. */
  fun onScreenShown() {
    isOnScreen.value = true
  }

  /** Something covers the screen, e.g. the phone's download dialog, or the patient left it. */
  fun onScreenHidden() {
    isOnScreen.value = false
  }

  /**
   * The patient declined the offer: listens without downloading, and it isn't offered again until
   * the app restarts.
   */
  fun onNotNow() {
    val offer = _uiState.value.voice as? VoiceUiState.OfferingOffline ?: return
    declinedDownloads.decline(offer.language)
    startListening()
  }

  /** Drops what was heard and listens again. */
  fun restartListening() {
    startListening()
  }

  /** Back to the form without using what was said; it is dropped. */
  fun cancelVoice() {
    speakPending = false
    checkingOffline?.cancel()
    listening?.cancel()
    listening = null
    _uiState.update { it.copy(voice = null, leavesOnClose = false) }
  }

  /**
   * The patient is done: fills the form with what was heard, for them to check before saving. While
   * listening, it stops first and fills the form once the phone has the whole text. Only fields
   * still empty are filled: nothing they already entered is replaced.
   */
  fun onDone() {
    when (val voice = _uiState.value.voice) {
      is VoiceUiState.Heard -> useDraft(voice.draft)
      is VoiceUiState.Listening ->
          if (!voice.isFinishing) {
            _uiState.update { it.copy(voice = voice.copy(isFinishing = true)) }
            speechRecognizer.stop()
          }
      else -> Unit
    }
  }

  /** Fills the form with [draft] and goes back to it. */
  private fun useDraft(draft: SymptomDraft) {
    edit {
      it.filledFrom(draft)
          .copy(voice = null, isDrafted = true, leavesOnClose = false)
          .withFutureCheck()
    }
  }

  /** Asks the phone whether it understands the patient's language offline, before listening. */
  private var checkingOffline: Job? = null

  /**
   * What the phone last said about understanding the patient's language without a connection;
   * `null` until it said something. Kept outside the UI state because it outlives each dictation: a
   * phone that can't answer next time still has the download it started.
   */
  private var phone: OfflineSpeech? = null

  /**
   * Starts dictating: shows the voice screen at once while the phone is asked whether it
   * understands the patient's language offline, then offers the download when it could get it and
   * the patient hasn't declined it, or listens. A phone slow to answer isn't waited for: the
   * patient came to speak.
   */
  private fun startDictating() {
    if (checkingOffline?.isActive == true) return
    val language = SpeechLanguage.of(locale)
    _uiState.update { it.copy(voice = VoiceUiState.Preparing) }
    // Cancelled by cancelVoice, so it never listens after the patient left
    checkingOffline = viewModelScope.launch {
      val support = askPhone(language)
      val canOffer = support == OfflineSpeech.DOWNLOADABLE && language !in declinedDownloads
      continueDictating(offer = language.takeIf { canOffer })
    }
  }

  /**
   * Asks the phone whether it understands [language] without a connection, and remembers it in
   * [phone]. Returns its answer, or `null` if it took too long.
   */
  private suspend fun askPhone(language: SpeechLanguage): OfflineSpeech? {
    val support =
        withTimeoutOrNull(OFFLINE_CHECK_TIMEOUT) { speechRecognizer.offlineSupport(language) }
    // Without an answer, keep what the phone said last time
    if (support != null && support != OfflineSpeech.UNKNOWN) phone = support
    return support
  }

  /** After asking the phone: offers to download [offer] if not `null`, else listens. */
  private fun continueDictating(offer: SpeechLanguage?) {
    when {
      // A form saved meanwhile goes back to the form instead of listening
      !_uiState.value.canStartDictating -> _uiState.update { it.copy(voice = null) }
      offer != null -> _uiState.update { it.copy(voice = VoiceUiState.OfferingOffline(offer)) }
      else -> startListening()
    }
  }

  /** What to say while listening about using voice without a connection; see [phone]. */
  private fun connectionNote(language: SpeechLanguage): ConnectionNote? =
      when (phone) {
        OfflineSpeech.DOWNLOADING -> ConnectionNote.Downloading(language)
        OfflineSpeech.ONLINE_ONLY -> ConnectionNote.OnlineOnly
        else -> null
      }

  /** Listens to the patient in the phone's language, replacing any session already running. */
  private fun startListening() {
    // Stale voice actions must not restart recording after access or editability changes.
    if (!_uiState.value.canStartDictating) return
    listening?.cancel()
    val language = SpeechLanguage.of(locale)
    _uiState.update {
      it.copy(voice = VoiceUiState.Listening(connection = connectionNote(language)))
    }
    // The language is on the phone: listen with the recognizer that has it, so it works offline
    val onDevice = phone == OfflineSpeech.READY
    listening = viewModelScope.launch {
      speechRecognizer.listen(language, onDevice).collect { event ->
        if (event is SpeechEvent.Level) hearLevel(event.level)
        else voiceAfter(event, language)?.let(::show)
      }
    }
  }

  /**
   * Shows [next], unless the patient already tapped Done: then the whole text goes straight into
   * the form, and text still coming keeps Done tapped.
   */
  private fun show(next: VoiceUiState) {
    val current = _uiState.value.voice as? VoiceUiState.Listening
    when {
      current?.isFinishing == true && next is VoiceUiState.Heard -> useDraft(next.draft)
      // New words keep how loud the patient is, whether Done was tapped and the connection note
      current != null && next is VoiceUiState.Listening ->
          _uiState.update {
            it.copy(
                voice =
                    next.copy(
                        isFinishing = current.isFinishing,
                        level = current.level,
                        connection = current.connection,
                    )
            )
          }
      else -> _uiState.update { it.copy(voice = next) }
    }
  }

  /** How loud the patient is, shown while listening. */
  private fun hearLevel(level: Float) {
    _uiState.update { state ->
      val listening = state.voice as? VoiceUiState.Listening ?: return@update state
      state.copy(voice = listening.copy(level = level))
    }
  }

  /** What dictating shows after [event], or `null` if it doesn't change. */
  private fun voiceAfter(event: SpeechEvent, language: SpeechLanguage): VoiceUiState? =
      when (event) {
        SpeechEvent.Listening,
        is SpeechEvent.Level -> null
        is SpeechEvent.PartialText ->
            VoiceUiState.Listening(event.text, draftOf(event.text, language))
        is SpeechEvent.FinalText -> VoiceUiState.Heard(event.text, draftOf(event.text, language))
        is SpeechEvent.Failed ->
            if (event.error == SpeechError.NO_PERMISSION) VoiceUiState.MicrophoneRefused
            else VoiceUiState.Failed(event.error)
      }

  /** The form drafted from [text], parsed in the language it was heard in, not the phone's. */
  private fun draftOf(text: String, language: SpeechLanguage): SymptomDraft =
      parseSpokenSymptom(text, Locale.forLanguageTag(language.tag), ZonedDateTime.now(clock))

  /**
   * The form with [draft] in the fields still empty: its symptoms after those picked, the strength
   * said for each symptom that has none yet, its day and time if the symptom is still "now", and
   * the transcript after the notes. The slider shows the first strength filled.
   */
  private fun AddSymptomUiState.filledFrom(draft: SymptomDraft): AddSymptomUiState {
    val saysWhen = isNow && (draft.date != null || draft.time != null)
    val types = types + (draft.types - types.toSet())
    val said = draft.strengths.filterKeys { it !in strengths }
    return withStrengths(strengths + said)
        .copy(
            types = types,
            strengthOf = said.keys.firstOrNull() ?: strengthOf ?: types.firstOrNull(),
            // A time said without a day is today, as when the patient picks only a time
            date = if (saysWhen) draft.date ?: LocalDate.now(clock) else date,
            time = if (saysWhen) draft.time else time,
            notes =
                listOf(notes.trimEnd(), draft.notes)
                    .filter { it.isNotBlank() }
                    .joinToString("\n")
                    .take(SymptomEntry.MAX_NOTES_LENGTH),
        )
  }

  /**
   * Logs or updates [entry] in the journal it belongs to. A caregiver's goes in the patient's
   * journal, signed with who added or edited it, and tells the patient once saved. Returns false,
   * saving nothing, if the account changed while the caregiver's name was read.
   */
  private suspend fun store(uid: String, entry: SymptomEntry, attempt: Int): Boolean {
    val patient = patientUid
    if (patient == null) {
      // The patient's own entry is news to nobody
      if (symptomId != null) symptomRepository.updateSymptom(uid, entry)
      else symptomRepository.addSymptom(uid, entry)
      return true
    }
    val name = caregiverName(uid)
    // Reading the name can take a while: the account may have changed meanwhile
    currentCoroutineContext().ensureActive()
    val currentUid = authRepository.signedInUid(TAG)
    val canWrite =
        if (caregiverForm) editAccess.permitsCurrent(currentUid, uid, attempt)
        else currentUid == uid
    if (!canWrite) return false
    if (symptomId != null) {
      val edited = entry.copy(editedBy = uid, editedByName = name)
      notifyThePatient.saveThenNotify(patient, NotificationKind.SYMPTOM_EDITED, uid, name) {
        symptomRepository.updateSymptom(patient, edited)
        symptomId
      }
    } else {
      val added = entry.copy(addedBy = uid, addedByName = name)
      notifyThePatient.saveThenNotify(patient, NotificationKind.SYMPTOM_LOGGED, uid, name) {
        symptomRepository.addSymptom(patient, added)
      }
    }
    return true
  }

  /** The error has been shown. */
  fun clearError() {
    _uiState.update { it.copy(error = null) }
  }

  /**
   * Applies a change the user made to the form. Ignored while the symptom is being saved and once
   * it is saved: the form would no longer show what was saved. Also ignored before the symptom to
   * edit is loaded, as loading it would replace the change.
   */
  private fun edit(transform: (AddSymptomUiState) -> AddSymptomUiState) {
    _uiState.update { state ->
      if (state.save != SavePhase.EDITING || !state.isFormShown) state else transform(state)
    }
  }

  /** The phone can dictate and the form can still change: not saving, and loaded when editing. */
  private val AddSymptomUiState.canStartDictating: Boolean
    get() = canDictate && save == SavePhase.EDITING && isFormShown

  private fun AddSymptomUiState.withFutureCheck(): AddSymptomUiState =
      copy(isInFuture = effectiveOccurredAt().isAfter(clock.instant()))

  /**
   * When the symptom was felt, as the form says: [occurredAt] from the chosen day and time,
   * completed with [AddSymptomUiState.startedAt], except that an edit leaving them as they were
   * keeps the exact moment logged. Rebuilding it from the day and time shown could move it (by its
   * seconds, or by an hour when the clocks go back).
   */
  private fun AddSymptomUiState.effectiveOccurredAt(): Instant =
      if (edited != null && !isWhenChanged) edited.entry.occurredAt
      else occurredAt(date, time, startedAt)

  /** An empty form, started now. */
  private fun startedNow(): AddSymptomUiState {
    val now = ZonedDateTime.now(clock)
    return AddSymptomUiState(now = now.toLocalDateTime(), startedAt = now)
  }

  private companion object {
    const val TAG = "AddSymptomViewModel"

    /** How long the phone may take to say whether it understands the language offline. */
    const val OFFLINE_CHECK_TIMEOUT = 2_000L

    /**
     * How long the phone may take to show its own dialog after a download is asked for; a slow or
     * busy phone can take more than a second. Only a phone that shows no dialog waits this long.
     */
    const val DOWNLOAD_DIALOG_DELAY = 3_000L
  }
}

/**
 * When a symptom was felt, from the day and the time the user chose (in [now]'s time zone): [now]
 * when they chose neither, and today's date or the current time for the one they didn't choose.
 * Kept apart from the form so other ways of logging a symptom can share it.
 */
internal fun occurredAt(date: LocalDate?, time: LocalTime?, now: ZonedDateTime): Instant =
    if (date == null && time == null) now.toInstant()
    else
        ZonedDateTime.of(date ?: now.toLocalDate(), time ?: now.toLocalTime(), now.zone).toInstant()
