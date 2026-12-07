// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.note

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * In-memory [NoteRepository] for tests: it keeps each patient's notes by ID, as the rules do, so
 * sending the same note again doesn't add a second one.
 *
 * @property failure thrown by [send] instead of saving, e.g. to test what a screen shows then
 */
class FakeNoteRepository(var failure: Exception? = null) : NoteRepository {

  private var lastId = 0

  private val store = MutableStateFlow<Map<String, Map<String, Note>>>(emptyMap())

  /** The notes sent to each patient, by note ID. */
  val notes: Map<String, Map<String, Note>>
    get() = store.value

  /** How many times [send] was called, failed ones included. */
  var sends = 0
    private set

  /** Thrown by [observeNotes] when collection starts, like a read the rules refuse. */
  var observeError: Exception? = null

  override fun newId(patientUid: String): String = "note-${++lastId}"

  override suspend fun send(patientUid: String, note: Note) {
    sends++
    failure?.let { throw it }
    require(note.isValid()) { "Invalid note" }
    put(patientUid, note)
  }

  override fun observeNotes(patientUid: String): Flow<List<Note>> = flow {
    observeError?.let { throw it }
    emitAll(store.map { it[patientUid].orEmpty().values.toList() }.distinctUntilChanged())
  }

  /** Stores [note] for [patientUid] as the server would have it, e.g. with its [Note.sentAt]. */
  fun seed(patientUid: String, note: Note) = put(patientUid, note)

  /** Removes the note [noteId] of [patientUid], as Firestore's TTL does after a week. */
  fun expire(patientUid: String, noteId: String) = store.update { all ->
    all + (patientUid to all[patientUid].orEmpty() - noteId)
  }

  private fun put(patientUid: String, note: Note) = store.update { all ->
    val own = all[patientUid].orEmpty()
    if (note.id in own) all else all + (patientUid to own + (note.id to note))
  }
}
