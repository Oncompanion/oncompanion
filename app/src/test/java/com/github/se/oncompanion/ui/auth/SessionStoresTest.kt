// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.auth

import androidx.lifecycle.SavedStateHandle
import com.github.se.oncompanion.domain.auth.SignOut
import com.github.se.oncompanion.model.reminder.FakeReminderCleanup
import com.github.se.oncompanion.model.session.FakeLocalSessionRepository
import org.junit.Assert.*
import org.junit.Test

/** Root saved state must follow the same privacy boundary as retained navigation ViewModels. */
class SessionStoresTest {
  private val signOut =
      SignOut(FakeAuthRepository(), FakeLocalSessionRepository(), reminders = FakeReminderCleanup())

  @Test
  fun sameUserProcessRestorationKeepsChoiceButNextGenerationClearsIt() {
    val state = SavedStateHandle(mapOf("session_uid" to "one", "patient" to "private"))
    val stores = SessionStores(signOut, state)
    val first = stores.owner(0, "one")
    assertEquals("private", state.get<String>("patient"))
    assertSame(first, stores.owner(0, "one"))
    val next = stores.owner(1, "one")
    assertNotSame(first, next)
    assertNull(state.get<String>("patient"))
  }

  @Test
  fun anotherUsersRestoredStateAndExplicitCleanupCannotLeakIntoFreshStore() {
    val state = SavedStateHandle(mapOf("session_uid" to "one", "patient" to "private"))
    val stores = SessionStores(signOut, state)
    val first = stores.owner(0, "two")
    assertNull(state.get<String>("patient"))
    state["patient"] = "second private choice"
    stores.clear()
    assertTrue(state.keys().isEmpty())
    assertNotSame(first, stores.owner(0, "two"))
  }

  @Test
  fun compositionKey_comesBackForTheSameUser_andChangesAfterClearingOrForAnotherAccount() {
    val state = SavedStateHandle()
    val stores = SessionStores(signOut, state)
    stores.owner(0, null)
    val key = stores.compositionKey
    // Signing in keeps the graph the user signed in from
    stores.owner(0, "one")
    assertEquals(key, stores.compositionKey)

    // Android stops the app: a new holder, given only what was saved
    val restored = SavedStateHandle(state.keys().associateWith { state.get<Any>(it) })
    val afterRestore = SessionStores(signOut, restored)
    afterRestore.owner(0, "one")
    assertEquals(key, afterRestore.compositionKey)

    val forAnother =
        SessionStores(
            signOut,
            SavedStateHandle(restored.keys().associateWith { restored.get<Any>(it) }),
        )
    forAnother.owner(0, "two")
    assertNotEquals(key, forAnother.compositionKey)

    afterRestore.clear()
    afterRestore.owner(1, "one")
    assertNotEquals(key, afterRestore.compositionKey)
  }

  @Test
  fun compositionKey_isOnlyThereOnceTheSessionHasAStore() {
    val stores = SessionStores(signOut, SavedStateHandle())
    assertThrows(IllegalStateException::class.java) { stores.compositionKey }

    stores.owner(0, "one")
    stores.clear()
    // Cleared for sign-out: the next session gets its key with its store
    assertThrows(IllegalStateException::class.java) { stores.compositionKey }
  }

  @Test
  fun freshSignInRetainsItsNavigationWhileDistinctAuthenticatedUsersNeverShare() {
    val stores = SessionStores(signOut, SavedStateHandle())
    val login = stores.owner(0, null)
    assertSame(login, stores.owner(0, "one"))
    val nextLogin = stores.owner(0, null)
    assertNotSame(login, nextLogin)
    assertSame(nextLogin, stores.owner(0, "two"))
    assertNotSame(nextLogin, stores.owner(0, "one"))
  }
}
