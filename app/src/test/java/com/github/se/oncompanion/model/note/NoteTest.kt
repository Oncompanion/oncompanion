// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.note

import org.junit.Assert.assertEquals
import org.junit.Test

/** Tests that the app refuses a note the rules would. */
class NoteTest {

  private val note = Note(id = "n1", text = "Thinking of you today", senderUid = "carol")

  @Test
  fun isValid_mirrorsTheRules() {
    val cases =
        listOf(
            note to true,
            note.copy(text = "a".repeat(Note.MAX_LENGTH)) to true,
            note.copy(text = "a".repeat(Note.MAX_LENGTH + 1)) to false,
            note.copy(text = " \n ") to false,
            note.copy(senderUid = "") to false,
            note.copy(id = " ") to false,
            note.copy(id = "a/b") to false,
        )
    for ((candidate, expected) in cases) {
      assertEquals(candidate.toString(), expected, candidate.isValid())
    }
  }
}
