// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.carecircle

import org.junit.Assert.assertTrue
import org.junit.Test

/** Checks which [LastOpened] the app uses unless a test replaces it. */
class LastOpenedProviderTest {

  /**
   * The app keeps when each day was last open on Firestore, the same on every phone; building the
   * store reaches no Firebase.
   */
  @Test
  fun keepsTheTimesOnFirestoreByDefault() {
    assertTrue(LastOpenedProvider.store is LastOpenedFirestore)
  }
}
