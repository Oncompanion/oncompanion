// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.overview.caregiver

import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.domain.carecircle.CaregiverName
import com.github.se.oncompanion.domain.carecircle.FollowedPatient
import com.github.se.oncompanion.domain.notification.NotifyThePatient
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.note.FakeNoteRepository
import com.github.se.oncompanion.model.note.Note
import com.github.se.oncompanion.model.note.NoteRepository
import com.github.se.oncompanion.model.note.NoteRepositoryProvider
import com.github.se.oncompanion.model.notification.FakeNotificationRepository
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.notification.NotificationRepositoryProvider
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.model.user.UserProfile
import com.github.se.oncompanion.model.user.UserProfileRepository
import com.github.se.oncompanion.model.user.UserProfileRepositoryProvider
import com.github.se.oncompanion.ui.common.SavePhase
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneOffset
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowLooper

/** Tests of [GentleNoteViewModel]. */
@RunWith(AndroidJUnit4::class)
class GentleNoteViewModelTest {

  /** "Sam", signed in as "caregiver", in Alex's ("patient") circle. */
  private val alex = FollowedPatient()
  private val notes = FakeNoteRepository()
  private val notifications = FakeNotificationRepository()
  private val nineTwelve = Instant.parse("2026-10-03T09:12:00Z")

  /** The words of each ready-made note, as the sheet gives them. */
  private val words: (NotePhrase) -> String = { it.name.lowercase() }

  private fun viewModel(
      repository: NoteRepository = notes,
      profiles: UserProfileRepository = alex.profiles,
  ) =
      GentleNoteViewModel(
          patientUid = "patient",
          notes = repository,
          notifyThePatient = NotifyThePatient(notifications),
          authRepository = alex.auth,
          caregiverName = CaregiverName(profiles, alex.auth),
          clock = Clock.fixed(nineTwelve, ZoneOffset.UTC),
      )

  /** [notes], whose sends wait for [gate]: a note still being saved. */
  private fun slow(gate: CompletableDeferred<Unit>) =
      object : NoteRepository by notes {
        override suspend fun send(patientUid: String, note: Note) {
          gate.await()
          notes.send(patientUid, note)
        }
      }

  private fun sent() = notes.notes["patient"].orEmpty()

  private fun idle() = ShadowLooper.idleMainLooper()

  // ----- Sending -----

  @Test
  fun aReadyMadeNote_isSentInTheCaregiversWords_thePatientIsTold_andTheSheetSaysWhen() {
    val vm = viewModel()
    vm.open()
    assertEquals(NotePhrase.THINKING_OF_YOU, vm.uiState.value.phrase)

    vm.send(words)
    idle()

    val note = sent().values.single()
    assertEquals(Note(note.id, "thinking_of_you", "caregiver"), note)
    val told = notifications.notificationsOf("patient").single()
    assertEquals(NotificationKind.NOTE_SENT, told.kind)
    assertEquals(note.id, told.itemId)
    assertEquals("Sam", told.actorFirstName)
    // Sent: the sheet slides down with the note locked, then closes; the Overview says when
    assertEquals(
        GentleNoteUiState(isWriting = true, save = SavePhase.SAVED, sentAt = LocalTime.of(9, 12)),
        vm.uiState.value,
    )
    assertFalse(vm.uiState.value.canSend)
    vm.close()
    assertEquals(
        GentleNoteUiState(save = SavePhase.SAVED, sentAt = LocalTime.of(9, 12)),
        vm.uiState.value,
    )
  }

  @Test
  fun theCaregiversOwnWords_areSentTrimmed_insteadOfThePhrase() {
    val cases =
        listOf(
            // What they wrote, without the spaces around it
            Triple(NotePhrase.REST_WELL, "  Soup on Thursday?  ", "Soup on Thursday?"),
            // Spaces only: the phrase stays ticked and is sent
            Triple(NotePhrase.CALL_ME_ANYTIME, "   ", "call_me_anytime"),
        )
    for ((phrase, own, expected) in cases) {
      val vm = viewModel()
      vm.open()
      vm.pick(phrase)
      vm.edit(own)
      vm.send(words)
      idle()
      assertEquals(own, expected, sent().values.last().text)
    }
  }

  @Test
  fun aDoubleTap_sendsOneNote_andTheSheetCantBeReopenedMeanwhile() {
    val gate = CompletableDeferred<Unit>()
    val vm = viewModel(slow(gate))
    vm.open()
    vm.edit("See you tonight")

    vm.send(words)
    idle()
    assertEquals(SavePhase.SAVING, vm.uiState.value.save)
    assertFalse(vm.uiState.value.canSend)
    vm.send(words)
    // "Send another" while it's still sending: the note being sent stays on screen
    vm.open()
    assertEquals("See you tonight", vm.uiState.value.ownText)

    gate.complete(Unit)
    idle()
    assertEquals(1, notes.sends)
    assertEquals(1, notifications.notifyCalls)
  }

  @Test
  fun aSendThatFails_keepsTheNote_andARetry_sendsTheSameNoteOnce() {
    notes.failure = IOException("disk full")
    val vm = viewModel()
    vm.open()
    vm.edit("Thinking of you")
    vm.send(words)
    idle()

    val failed = vm.uiState.value
    assertTrue(failed.isWriting && failed.failed && failed.save == SavePhase.EDITING)
    assertEquals("Thinking of you", failed.ownText)
    assertTrue(sent().isEmpty())
    assertEquals(0, notifications.notifyCalls)

    // Retried: the same ID, so the server can't end up with two of the same note
    notes.failure = null
    vm.send(words)
    idle()
    assertEquals(listOf("note-1"), sent().keys.toList())
    assertEquals(SavePhase.SAVED, vm.uiState.value.save)
    assertFalse(vm.uiState.value.failed)
  }

  @Test
  fun sendAnother_isANewNote_andClosingAfterAFailure_forgetsTheFailure() {
    val vm = viewModel()
    vm.open()
    vm.send(words)
    idle()
    vm.open()
    // A new note: the default phrase, and the time of the last one still shown under it
    assertEquals(
        GentleNoteUiState(isWriting = true, sentAt = LocalTime.of(9, 12)),
        vm.uiState.value,
    )
    vm.pick(NotePhrase.PROUD_OF_YOU)
    vm.send(words)
    idle()
    assertEquals(listOf("note-1", "note-2"), sent().keys.toList())

    notes.failure = IOException("offline queue full")
    vm.open()
    vm.send(words)
    idle()
    assertTrue(vm.uiState.value.failed)
    vm.close()
    assertFalse(vm.uiState.value.isWriting)
    assertFalse(vm.uiState.value.failed)
  }

  @Test
  fun aSendStoppedBySignOut_canBeSentAgain() {
    // Sign-out stops just the repository's call; the caregiver may then stay signed in
    var stop = true
    val stoppable =
        object : NoteRepository by notes {
          override suspend fun send(patientUid: String, note: Note) = SessionAccess.operation {
            if (stop) awaitCancellation() else notes.send(patientUid, note)
          }
        }
    val vm = viewModel(stoppable)
    vm.open()
    vm.send(words)
    idle()
    val signOut = MainScope()
    try {
      signOut.launch { SessionAccess.freeze() }
      idle()

      val failed = vm.uiState.value
      assertTrue(failed.isWriting && failed.failed && failed.canSend)
      // "Stay signed in"
      SessionAccess.resume()
      stop = false
      vm.send(words)
      idle()
      assertEquals(1, sent().size)
      assertEquals(LocalTime.of(9, 12), vm.uiState.value.sentAt)
    } finally {
      signOut.cancel()
      SessionAccess.reopen()
    }
  }

  @Test
  fun aSendThatSucceedsAfterTheSheetWasClosed_leavesItClosed() {
    val gate = CompletableDeferred<Unit>()
    val vm = viewModel(slow(gate))
    vm.open()
    vm.send(words)
    idle()
    vm.close()

    gate.complete(Unit)
    idle()

    assertFalse(vm.uiState.value.isWriting)
    assertEquals(LocalTime.of(9, 12), vm.uiState.value.sentAt)
  }

  @Test
  fun aSendThatFailsAfterTheSheetWasClosed_opensItAgainWithTheNote() {
    val gate = CompletableDeferred<Unit>()
    val failing =
        object : NoteRepository by notes {
          override suspend fun send(patientUid: String, note: Note) {
            gate.await()
            throw IOException("refused")
          }
        }
    val vm = viewModel(failing)
    vm.open()
    vm.edit("See you tonight")
    vm.send(words)
    idle()
    vm.close()

    gate.complete(Unit)
    idle()

    val failed = vm.uiState.value
    assertTrue(failed.isWriting && failed.failed)
    assertEquals("See you tonight", failed.ownText)
  }

  @Test
  fun signedOut_nothingIsSent_andTheSheetSaysItFailed() {
    val vm = viewModel()
    vm.open()
    alex.auth.signOut()

    vm.send(words)
    idle()

    assertEquals(0, notes.sends)
    assertTrue(vm.uiState.value.failed)
    assertEquals(SavePhase.EDITING, vm.uiState.value.save)
  }

  @Test
  fun signedOutWhileTheirNameIsRead_nothingIsSent() {
    // Reading the name is when the account can change under the send
    val signingOut =
        object : UserProfileRepository by alex.profiles {
          override fun observeProfile(uid: String): Flow<UserProfile?> = flow {
            alex.auth.signOut()
            emit(null)
          }
        }
    val vm = viewModel(profiles = signingOut)
    vm.open()
    vm.send(words)
    idle()

    assertEquals(0, notes.sends)
    assertTrue(vm.uiState.value.failed)
  }

  @Test
  fun leavingTheOverviewWhileSending_stillSendsTheNoteAndTellsThePatient() {
    val gate = CompletableDeferred<Unit>()
    val store = ViewModelStore()
    val vm = viewModel(slow(gate))
    store.put("note", vm)
    vm.open()
    vm.send(words)
    idle()

    // The ViewModel is cleared: its scope is cancelled while the note waits to be saved
    store.clear()
    gate.complete(Unit)
    idle()

    assertEquals(1, sent().size)
    assertEquals(1, notifications.notificationsOf("patient").size)
  }

  @Test
  fun leavingTheOverviewWhileTheirNameIsRead_sendsNothing() {
    val gate = CompletableDeferred<Unit>()
    val slowName =
        object : UserProfileRepository by alex.profiles {
          override fun observeProfile(uid: String): Flow<UserProfile?> = flow {
            gate.await()
            emitAll(alex.profiles.observeProfile(uid))
          }
        }
    val store = ViewModelStore()
    val vm = viewModel(profiles = slowName)
    store.put("note", vm)
    vm.open()
    vm.send(words)
    idle()

    // Nothing is saved yet, so leaving gives the note up
    store.clear()
    gate.complete(Unit)
    idle()

    assertEquals(0, notes.sends)
    assertTrue(notifications.notificationsOf("patient").isEmpty())
  }

  @Test
  fun byDefault_sendsThroughTheAppsRepositories() {
    val originals =
        Triple(
            NoteRepositoryProvider.repository,
            NotificationRepositoryProvider.repository,
            AuthRepositoryProvider.repository,
        )
    val originalProfiles = UserProfileRepositoryProvider.repository
    try {
      NoteRepositoryProvider.repository = notes
      NotificationRepositoryProvider.repository = notifications
      AuthRepositoryProvider.repository = alex.auth
      UserProfileRepositoryProvider.repository = alex.profiles
      val vm = GentleNoteViewModel(patientUid = "patient")
      vm.open()
      vm.send(words)
      idle()

      assertEquals(1, sent().size)
      assertEquals(1, notifications.notificationsOf("patient").size)
    } finally {
      NoteRepositoryProvider.repository = originals.first
      NotificationRepositoryProvider.repository = originals.second
      AuthRepositoryProvider.repository = originals.third
      UserProfileRepositoryProvider.repository = originalProfiles
    }
  }

  @Test
  fun aNotificationThatFails_stillCountsAsSent() {
    notifications.notifyError = IOException("refused")
    val vm = viewModel()
    vm.open()
    vm.send(words)
    idle()

    assertEquals(1, sent().size)
    assertEquals(LocalTime.of(9, 12), vm.uiState.value.sentAt)
    assertFalse(vm.uiState.value.failed)
  }

  // ----- Writing -----

  @Test
  fun writing_unticksThePhrase_pickingClearsTheWriting_andNothingLeftCantBeSent() {
    val vm = viewModel()
    vm.open()

    vm.edit("Hi")
    assertEquals(
        GentleNoteUiState(isWriting = true, phrase = null, ownText = "Hi"),
        vm.uiState.value,
    )
    // Erased: nothing ticked and nothing written, so nothing to send
    vm.edit("")
    assertFalse(vm.uiState.value.canSend)
    vm.send(words)
    idle()
    assertEquals(0, notes.sends)

    vm.edit("Back soon")
    vm.pick(NotePhrase.REST_WELL)
    assertEquals(NotePhrase.REST_WELL, vm.uiState.value.phrase)
    assertEquals("", vm.uiState.value.ownText)
  }

  @Test
  fun aLongNote_isCutAtTheLongestTheServerTakes() {
    val vm = viewModel()
    vm.open()
    vm.edit("a".repeat(Note.MAX_LENGTH + 20))
    assertEquals(Note.MAX_LENGTH, vm.uiState.value.ownText.length)

    vm.send(words)
    idle()
    assertEquals(Note.MAX_LENGTH, sent().values.single().text.length)
  }

  @Test
  fun forgetSent_hidesNoteSent_andANewSheet_keepsItUntilThen() {
    val vm = viewModel()
    vm.open()
    vm.send(words)
    idle()
    vm.open()
    vm.close()
    assertEquals(LocalTime.of(9, 12), vm.uiState.value.sentAt)

    vm.forgetSent()
    assertNull(vm.uiState.value.sentAt)
  }
}
