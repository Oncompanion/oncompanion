// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.note

import org.junit.After
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks what [NoteRepositoryProvider] exposes by default and that it can be replaced. */
class NoteRepositoryProviderTest {
  private val original = NoteRepositoryProvider.repository

  @After
  fun restoreProvider() {
    NoteRepositoryProvider.repository = original
  }

  /** The app stores notes on Firestore unless told otherwise; building it needs no Firebase. */
  @Test
  fun exposesTheAppRepositoryByDefault() {
    assertTrue(original is NoteRepositoryFirestore)
  }

  /** The repository given to the provider is the one it hands out afterwards. */
  @Test
  fun exposesTheRepositoryItWasGiven() {
    val fake = FakeNoteRepository()
    NoteRepositoryProvider.repository = fake
    assertSame(fake, NoteRepositoryProvider.repository)
  }
}
