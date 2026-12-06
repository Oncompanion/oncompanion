// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.overview.caregiver

import android.util.Log
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.carecircle.CaregiverName
import com.github.se.oncompanion.domain.notification.NotifyThePatient
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.auth.signedInUid
import com.github.se.oncompanion.model.note.Note
import com.github.se.oncompanion.model.note.NoteRepository
import com.github.se.oncompanion.model.note.NoteRepositoryProvider
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.ui.common.SavePhase
import java.time.Clock
import java.time.LocalTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** A ready-made note, in the order the sheet offers them, sent in the caregiver's language. */
enum class NotePhrase(@StringRes val text: Int) {
  THINKING_OF_YOU(R.string.gentle_note_thinking_of_you),
  PROUD_OF_YOU(R.string.gentle_note_proud_of_you),
  HERE_IF_YOU_NEED_ME(R.string.gentle_note_here_if_you_need_me),
  REST_WELL(R.string.gentle_note_rest_well),
  CALL_ME_ANYTIME(R.string.gentle_note_call_me_anytime),
}

/**
 * The note a caregiver is writing for the patient, and the last one they sent.
 *
 * @property isWriting the sheet "A note for Alex" is open
 * @property phrase the ready-made note ticked, `null` once the caregiver writes their own
 * @property ownText what the caregiver wrote; sent instead of [phrase] when not blank
 * @property save where sending the note is; once [SavePhase.SAVED], the sheet slides down and
 *   closes
 * @property failed the last send failed: nothing was sent, and the note is still there to retry
 * @property sentAt when the last note was sent, for "Note sent to Alex at 09:12"; `null` until then
 */
data class GentleNoteUiState(
    val isWriting: Boolean = false,
    val phrase: NotePhrase? = NotePhrase.THINKING_OF_YOU,
    val ownText: String = "",
    val save: SavePhase = SavePhase.EDITING,
    val failed: Boolean = false,
    val sentAt: LocalTime? = null,
) {
  /** Whether "Send" can be tapped: the note is being written and there is something to send. */
  val canSend: Boolean
    get() = save == SavePhase.EDITING && (ownText.isNotBlank() || phrase != null)
}

/**
 * Writes and sends a gentle note to [patientUid] from the caregiver signed in, saved through
 * [notes] then announced to the patient through [notifyThePatient], like everything a caregiver
 * adds. One ViewModel per patient, so a note never goes to another one.
 *
 * Each note is sent once: its ID is made the first time it is sent and kept until it is, as the
 * server refuses a second send of the same note. A send that fails wrote nothing, so a retry reuses
 * that ID; "Send another" starts a new note.
 *
 * @param clock the current time, for when the note was sent
 */
class GentleNoteViewModel(
    private val patientUid: String,
    private val notes: NoteRepository = NoteRepositoryProvider.repository,
    private val notifyThePatient: NotifyThePatient = NotifyThePatient(),
    private val authRepository: AuthRepository = AuthRepositoryProvider.repository,
    private val caregiverName: CaregiverName = CaregiverName(auth = authRepository),
    private val clock: Clock = Clock.systemDefaultZone(),
) : ViewModel() {

  private val _uiState = MutableStateFlow(GentleNoteUiState())
  /** The note being written, and the last one sent. */
  val uiState: StateFlow<GentleNoteUiState> = _uiState.asStateFlow()

  /** The ID of the note being written, once a send was tried: a retry is the same note. */
  private var noteId: String? = null

  /** Opens the sheet on a new note, e.g. from "Send another": the default phrase ticked. */
  fun open() {
    if (_uiState.value.save == SavePhase.SAVING) return
    noteId = null
    _uiState.update { GentleNoteUiState(isWriting = true, sentAt = it.sentAt) }
  }

  /**
   * Closes the sheet without sending. A send already started still goes; if it fails, the sheet
   * opens again with the note, so a failure is never silent.
   */
  fun close() = _uiState.update { it.copy(isWriting = false, failed = false) }

  /** Ticks [phrase], in place of anything the caregiver wrote. */
  fun pick(phrase: NotePhrase) = _uiState.update { it.copy(phrase = phrase, ownText = "") }

  /**
   * The caregiver's own words, cut at [Note.MAX_LENGTH]; writing something unticks the phrase, so
   * the sheet shows what will be sent.
   */
  fun edit(text: String) = _uiState.update {
    val own = text.take(Note.MAX_LENGTH)
    it.copy(ownText = own, phrase = if (own.isBlank()) it.phrase else null)
  }

  /** The "Note sent" line has been left behind (the caregiver left the Overview). */
  fun forgetSent() = _uiState.update { it.copy(sentAt = null) }

  /**
   * Sends the caregiver's own text, or else the ticked phrase in the words [textOf] gives; does
   * nothing while a note is being sent or when there is nothing to send. Returns at once: the note
   * is saved on the phone, and leaves when there is a connection.
   */
  fun send(textOf: (NotePhrase) -> String) {
    val state = _uiState.value
    if (state.save != SavePhase.EDITING) return
    // Nothing written and nothing ticked: nothing to send
    val text = state.ownText.trim().ifEmpty { state.phrase?.let(textOf) ?: return }
    _uiState.update { it.copy(save = SavePhase.SAVING, failed = false) }
    viewModelScope.launch {
      val sent =
          try {
            store(text)
          } catch (e: CancellationException) {
            // Only leaving the Overview ends the send: a sign-out stops just the repository's call,
            // and if the caregiver stays signed in the note must be sendable again
            if (!currentCoroutineContext().isActive) throw e
            false
          } catch (e: Exception) {
            // Not the message: it can hold the document path
            Log.w(TAG, "Couldn't send the note: ${e.javaClass.simpleName}")
            false
          }
      if (sent) noteId = null
      _uiState.update {
        // The note stays, locked, while the sheet slides down; a sheet closed meanwhile stays
        // closed
        if (sent) it.copy(save = SavePhase.SAVED, sentAt = LocalTime.now(clock))
        // Back in the sheet with the note, also when it was closed meanwhile
        else it.copy(isWriting = true, save = SavePhase.EDITING, failed = true)
      }
    }
  }

  /**
   * Saves [text] as the note being written, then tells the patient; false if nobody is signed in.
   */
  private suspend fun store(text: String): Boolean {
    val uid = authRepository.signedInUid(TAG) ?: return false
    val name = caregiverName(uid)
    // Reading the name can take a while: the account may have changed meanwhile
    currentCoroutineContext().ensureActive()
    if (authRepository.signedInUid(TAG) != uid) return false
    val id = noteId ?: notes.newId(patientUid).also { noteId = it }
    notifyThePatient.saveThenNotify(patientUid, NotificationKind.NOTE_SENT, uid, name) {
      notes.send(patientUid, Note(id = id, text = text, senderUid = uid))
      id
    }
    return true
  }

  private companion object {
    const val TAG = "GentleNoteViewModel"
  }
}
