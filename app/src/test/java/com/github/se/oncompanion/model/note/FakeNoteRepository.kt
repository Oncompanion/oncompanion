// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.note

/**
 * In-memory [NoteRepository] for tests: it keeps each patient's notes by ID, as the rules do, so
 * sending the same note again doesn't add a second one.
 *
 * @property failure thrown by [send] instead of saving, e.g. to test what a screen shows then
 */
class FakeNoteRepository(var failure: Exception? = null) : NoteRepository {

  private var lastId = 0

  /** The notes sent to each patient, by note ID. */
  val notes = mutableMapOf<String, MutableMap<String, Note>>()

  /** How many times [send] was called, failed ones included. */
  var sends = 0
    private set

  override fun newId(patientUid: String): String = "note-${++lastId}"

  override suspend fun send(patientUid: String, note: Note) {
    sends++
    failure?.let { throw it }
    require(note.isValid()) { "Invalid note" }
    notes.getOrPut(patientUid) { mutableMapOf() }.putIfAbsent(note.id, note)
  }
}
