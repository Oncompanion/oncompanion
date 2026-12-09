// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.appointment

import androidx.lifecycle.ViewModelStore
import com.github.se.oncompanion.domain.carecircle.caregiverAddAccess
import com.github.se.oncompanion.model.appointment.*
import com.github.se.oncompanion.model.carecircle.CarePermission.PLANNING
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.FakeNotificationRepository
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.notification.NotificationRepository
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.model.user.FakeUserProfileRepository
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.model.user.UserProfile
import com.github.se.oncompanion.model.user.UserProfileRepository
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.common.SavePhase
import java.io.IOException
import java.time.*
import kotlinx.coroutines.*
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*

/** Exercises confirmed creation and exact local-time validation without Firebase. */
@OptIn(ExperimentalCoroutinesApi::class)
class AppointmentFormViewModelTest {
  /** Every choice can be saved on a new appointment without notification permission APIs. */
  @Test
  fun createsEveryReminderChoiceAndFreezesItAfterSave() =
      runTest(dispatcher) {
        for (choice in AppointmentReminder.entries) {
          val form = AppointmentFormViewModel(day, ZoneId.of("Europe/Zurich"), repo, auth)
          advanceUntilIdle()
          assertEquals(AppointmentReminder.ONE_HOUR, form.uiState.value.reminder)
          form.onTitleChange("Visit")
          form.onTimeChange(LocalTime.NOON)
          form.onReminderChange(choice)
          form.save()
          advanceUntilIdle()
          assertEquals(choice, repo.appointments("uid-patient").last().reminder)
          form.onReminderChange(AppointmentReminder.ONE_DAY)
          assertEquals(choice, form.uiState.value.reminder)
        }
      }

  /** Switching accounts clears the previous patient's unsaved reminder choice. */
  @Test
  fun accountChangeClearsReminderDraft() =
      runTest(dispatcher) {
        advanceUntilIdle()
        vm.onReminderChange(AppointmentReminder.NONE)
        auth.signOut()
        auth.signInWithGoogle("another")
        advanceUntilIdle()
        assertEquals(AppointmentReminder.ONE_HOUR, vm.uiState.value.reminder)
      }

  private val dispatcher = StandardTestDispatcher()
  private val day = LocalDate.of(2026, 10, 15)
  private val repo = FakeAppointmentRepository()
  private val auth = FakeAuthRepository()
  private val notifications = FakeNotificationRepository()
  private lateinit var vm: AppointmentFormViewModel

  /** Supplies deterministic dispatching and an authenticated patient. */
  @Before
  fun setup() {
    Dispatchers.setMain(dispatcher)
    runTest(dispatcher) { auth.signInWithGoogle("patient") }
    vm =
        AppointmentFormViewModel(
            day,
            ZoneId.of("Europe/Zurich"),
            repo,
            auth,
            notificationRepository = notifications,
        )
  }

  /** Restores the process dispatcher for other tests. */
  @After
  fun teardown() {
    Dispatchers.resetMain()
    SessionAccess.reopen()
  }

  private fun valid() {
    vm.onTitleChange(" Consultation ")
    vm.onTimeChange(LocalTime.of(10, 30))
  }

  /** Required values must be explicit and respect storage bounds. */
  @Test
  fun requiredInputAndLengthLimitsBlockSave() {
    assertEquals(day, vm.uiState.value.date)
    vm.save()
    assertFalse(vm.uiState.value.canSave)
    vm.onTitleChange("   ")
    vm.onTimeChange(LocalTime.NOON)
    assertFalse(vm.uiState.value.canSave)
    valid()
    assertTrue(vm.uiState.value.canSave)
    for ((field, rule) in
        listOf<Pair<Int, (String) -> Unit>>(
                Appointment.MAX_TITLE_LENGTH to vm::onTitleChange,
                Appointment.MAX_LOCATION_LENGTH to vm::onLocationChange,
                Appointment.MAX_NOTES_LENGTH to vm::onNotesChange,
            )
            .withIndex()) {
      val (limit, change) = rule
      change("a".repeat(limit))
      assertTrue(vm.uiState.value.canSave)
      assertEquals(
          listOf(false, false, false),
          vm.uiState.value.run { listOf(titleTooLong, locationTooLong, notesTooLong) },
      )
      change("a".repeat(limit + 1))
      assertFalse(vm.uiState.value.canSave)
      assertEquals(
          listOf(field == 0, field == 1, field == 2),
          vm.uiState.value.run { listOf(titleTooLong, locationTooLong, notesTooLong) },
      )
      change("valid")
    }
  }

  /** Limits apply to stored text while whitespace-only titles remain invalid. */
  @Test
  fun surroundingWhitespaceDoesNotConsumeStoredLimits() =
      runTest(dispatcher) {
        advanceUntilIdle()
        vm.onTitleChange("  " + "t".repeat(Appointment.MAX_TITLE_LENGTH) + "  ")
        vm.onTimeChange(LocalTime.NOON)
        vm.onLocationChange("  " + "l".repeat(Appointment.MAX_LOCATION_LENGTH) + "  ")
        vm.onNotesChange("  " + "n".repeat(Appointment.MAX_NOTES_LENGTH) + "  ")
        assertTrue(vm.uiState.value.canSave)
        assertEquals(
            listOf(false, false, false),
            vm.uiState.value.run { listOf(titleTooLong, locationTooLong, notesTooLong) },
        )
        vm.save()
        advanceUntilIdle()
        val saved = repo.appointments("uid-patient").single()
        assertEquals(Appointment.MAX_TITLE_LENGTH, saved.title.length)
        assertEquals(Appointment.MAX_LOCATION_LENGTH, saved.location!!.length)
        assertEquals(Appointment.MAX_NOTES_LENGTH, saved.notes!!.length)
      }

  /** A save records normalized text and the exact Zurich instant only once. */
  @Test
  fun saveRecordsAllFieldsAndBlocksRepeatedSubmission() =
      runTest(dispatcher) {
        advanceUntilIdle()
        valid()
        vm.onLocationChange(" HUG ")
        vm.onNotesChange(" Bring documents ")
        vm.onTypeChange(AppointmentType.CONSULTATION)
        vm.save()
        vm.save()
        vm.onTitleChange("Changed during save")
        assertEquals(SavePhase.SAVING, vm.uiState.value.save)
        advanceUntilIdle()
        vm.save()
        advanceUntilIdle()
        val saved = repo.appointments("uid-patient").single()
        assertEquals("Consultation", saved.title)
        assertEquals("HUG", saved.location)
        assertEquals("Bring documents", saved.notes)
        assertEquals(AppointmentType.CONSULTATION, saved.type)
        assertEquals(Instant.parse("2026-10-15T08:30:00Z"), saved.scheduledAt)
        assertEquals(saved.scheduledAt, vm.uiState.value.savedAt)
        assertEquals(SavePhase.SAVED, vm.uiState.value.save)
      }

  /** Optional whitespace is omitted and immediate failures permit a deliberate retry. */
  @Test
  fun failureRetainsInputAndRetrySavesOptionalBlanksAsNull() =
      runTest(dispatcher) {
        advanceUntilIdle()
        valid()
        vm.onLocationChange("  ")
        vm.onNotesChange("  ")
        repo.writeError = IOException()
        vm.save()
        advanceUntilIdle()
        assertEquals(AppointmentFormError.SAVE_FAILED, vm.uiState.value.error)
        assertEquals(SavePhase.EDITING, vm.uiState.value.save)
        assertEquals(" Consultation ", vm.uiState.value.title)
        assertTrue(vm.uiState.value.canSave)
        vm.clearError()
        assertNull(vm.uiState.value.error)
        repo.writeError = null
        vm.save()
        advanceUntilIdle()
        val saved = repo.appointments("uid-patient").single()
        assertNull(saved.location)
        assertNull(saved.notes)
      }

  /** A save sign-out stops unlocks the form; once the user stays signed in, it saves. */
  @Test
  fun aSaveSignOutStopsUnlocksTheFormAndSavesOnceStillSignedIn() =
      runTest(dispatcher) {
        var stop = true
        // Waits in the real session fence, like a write sign-out catches in flight
        val stoppable =
            object : AppointmentRepository by repo {
              override suspend fun addAppointment(uid: String, appointment: Appointment): String =
                  SessionAccess.operation {
                    if (stop) awaitCancellation() else repo.addAppointment(uid, appointment)
                  }
            }
        vm =
            AppointmentFormViewModel(
                day,
                ZoneId.of("Europe/Zurich"),
                stoppable,
                auth,
                notificationRepository = notifications,
            )
        advanceUntilIdle()
        valid()
        vm.save()
        advanceUntilIdle()
        assertEquals(SavePhase.SAVING, vm.uiState.value.save)

        SessionAccess.freeze()
        advanceUntilIdle()

        assertEquals(SavePhase.EDITING, vm.uiState.value.save)
        assertEquals(AppointmentFormError.SAVE_FAILED, vm.uiState.value.error)
        // "Stay signed in"
        SessionAccess.resume()
        stop = false
        vm.save()
        advanceUntilIdle()
        assertEquals(SavePhase.SAVED, vm.uiState.value.save)
        assertEquals("Consultation", repo.appointments("uid-patient").single().title)
      }

  /** Sign-out clears private input and cannot write under the previous patient. */
  @Test
  fun accountChangesClearDraftAndSignedOutSaveFails() =
      runTest(dispatcher) {
        advanceUntilIdle()
        valid()
        auth.signOut()
        advanceUntilIdle()
        assertEquals("", vm.uiState.value.title)
        valid()
        vm.save()
        advanceUntilIdle()
        assertEquals(AppointmentFormError.NOT_SIGNED_IN, vm.uiState.value.error)
        assertTrue(repo.appointments("uid-patient").isEmpty())
        auth.signInWithGoogle("other")
        advanceUntilIdle()
        assertEquals("", vm.uiState.value.title)
      }

  /** Spring clock gaps cannot be silently moved to another time. */
  @Test
  fun nonexistentTimeCannotSave() {
    valid()
    vm.onDateChange(LocalDate.of(2026, 3, 29))
    vm.onTimeChange(LocalTime.of(2, 30))
    assertFalse(vm.uiState.value.canSave)
    assertNull(vm.uiState.value.instant)
  }

  /** Repeated autumn times require a valid explicit occurrence and resolve differently. */
  @Test
  fun repeatedTimeRequiresChoiceAndResetsWhenDateChanges() {
    valid()
    vm.onDateChange(LocalDate.of(2026, 10, 25))
    vm.onTimeChange(LocalTime.of(2, 30))
    assertFalse(vm.uiState.value.canSave)
    vm.onOffsetChange(ZoneOffset.UTC)
    assertFalse(vm.uiState.value.canSave)
    vm.onOffsetChange(ZoneOffset.ofHours(2))
    assertEquals(Instant.parse("2026-10-25T00:30:00Z"), vm.uiState.value.instant)
    vm.onOffsetChange(ZoneOffset.ofHours(1))
    assertEquals(Instant.parse("2026-10-25T01:30:00Z"), vm.uiState.value.instant)
    vm.onDateChange(day)
    assertNull(vm.uiState.value.chosenOffset)
  }

  /** The injected display zone also supports appointments outside Switzerland. */
  @Test
  fun nonZurichZoneUsesItsOwnOffset() {
    val state =
        AppointmentFormUiState(
            day,
            ZoneId.of("America/New_York"),
            title = "Past visit",
            time = LocalTime.of(10, 30),
        )
    assertEquals(Instant.parse("2026-10-15T14:30:00Z"), state.instant)
  }

  /** Switching accounts before observer delivery cannot save the old patient's draft. */
  @Test
  fun accountSwitchBeforeFlowDeliveryRejectsOldDraft() =
      runTest(dispatcher) {
        advanceUntilIdle()
        valid()
        auth.signInWithGoogle("other")
        vm.save()
        advanceUntilIdle()
        assertTrue(repo.appointments("uid-patient").isEmpty())
        assertTrue(repo.appointments("uid-other").isEmpty())
        assertEquals("", vm.uiState.value.title)
      }

  /** Default parameters use the shared providers while callers can still supply fakes directly. */
  @Test
  fun defaultsReadRepositoryProviders() =
      runTest(dispatcher) {
        val oldAppointments =
            com.github.se.oncompanion.model.appointment.AppointmentRepositoryProvider.repository
        val oldAuth = com.github.se.oncompanion.model.auth.AuthRepositoryProvider.repository
        try {
          com.github.se.oncompanion.model.appointment.AppointmentRepositoryProvider.repository =
              repo
          com.github.se.oncompanion.model.auth.AuthRepositoryProvider.repository = auth
          val form = AppointmentFormViewModel(day, ZoneId.of("Europe/Zurich"))
          advanceUntilIdle()
          form.onTitleChange("Provider visit")
          form.onTimeChange(LocalTime.NOON)
          form.save()
          advanceUntilIdle()
          assertEquals("Provider visit", repo.appointments("uid-patient").single().title)
        } finally {
          com.github.se.oncompanion.model.appointment.AppointmentRepositoryProvider.repository =
              oldAppointments
          com.github.se.oncompanion.model.auth.AuthRepositoryProvider.repository = oldAuth
        }
      }

  /**
   * A caregiver the patient lets add appointments adds one to the patient's planning, signed with
   * their uid and first name; nothing goes in their own planning.
   */
  @Test
  fun caregiver_addsToThePatientsPlanning_signedWithTheirUidAndFirstName() =
      runTest(dispatcher) {
        val profiles =
            FakeUserProfileRepository().apply {
              seed(UserProfile("uid-patient", Role.CAREGIVER, firstName = "Sam"))
            }
        val form =
            AppointmentFormViewModel(
                day,
                ZoneId.of("Europe/Zurich"),
                repo,
                auth,
                patientUid = "anne",
                resolveSection = caregiverAddAccess(auth, "anne", PLANNING),
                profileRepository = profiles,
            )
        advanceUntilIdle()
        form.onTitleChange("Oncology check-up")
        form.onTimeChange(LocalTime.of(9, 0))

        form.save()
        advanceUntilIdle()

        assertEquals(SavePhase.SAVED, form.uiState.value.save)
        assertTrue(repo.appointments("uid-patient").isEmpty())
        val added = repo.appointments("anne").single()
        assertEquals("Oncology check-up", added.title)
        assertEquals("uid-patient", added.addedBy)
        assertEquals("Sam", added.addedByName)
      }

  /**
   * The signed-in caregiver Sam's form for Anne's planning, saving through [appointments] and
   * telling her through [notifier].
   */
  private fun samsForm(
      notifier: NotificationRepository = notifications,
      appointments: AppointmentRepository = repo,
  ) =
      AppointmentFormViewModel(
          day,
          ZoneId.of("Europe/Zurich"),
          appointments,
          auth,
          patientUid = "anne",
          resolveSection = caregiverAddAccess(auth, "anne", PLANNING),
          profileRepository =
              FakeUserProfileRepository().apply {
                seed(UserProfile("uid-patient", Role.CAREGIVER, firstName = "Sam"))
              },
          notificationRepository = notifier,
      )

  @Test
  fun caregiver_addingAnAppointment_notifiesThePatientOnce_afterItIsSaved() =
      runTest(dispatcher) {
        var savedWhenNotified = -1
        val notifier =
            object : NotificationRepository by notifications {
              override suspend fun notify(recipientUid: String, notification: CircleNotification) {
                savedWhenNotified = repo.appointments("anne").size
                notifications.notify(recipientUid, notification)
              }
            }
        val form = samsForm(notifier)
        advanceUntilIdle()
        form.onTitleChange("Blood test")
        form.onTimeChange(LocalTime.of(9, 0))

        form.save()
        advanceUntilIdle()

        val added = repo.appointments("anne").single()
        val sent = notifications.notificationsOf("anne").single()
        assertEquals(NotificationKind.APPOINTMENT_ADDED, sent.kind)
        assertEquals(added.id, sent.itemId)
        assertEquals("uid-patient" to "Sam", sent.actorUid to sent.actorFirstName)
        assertEquals(1, notifications.notifyCalls)
        assertEquals(1, savedWhenNotified)
      }

  @Test
  fun caregiver_closingTheFormWhileTheAppointmentIsSaved_stillNotifiesThePatient() =
      runTest(dispatcher) {
        // Written, but saving takes a moment to return: the form closes meanwhile
        val returning = CompletableDeferred<Unit>()
        val slow =
            object : AppointmentRepository by repo {
              override suspend fun addAppointment(uid: String, appointment: Appointment): String {
                val id = repo.addAppointment(uid, appointment)
                returning.await()
                return id
              }
            }
        val store = ViewModelStore()
        val form = samsForm(appointments = slow).also { store.put("form", it) }
        advanceUntilIdle()
        form.onTitleChange("Blood test")
        form.onTimeChange(LocalTime.of(9, 0))
        form.save()
        advanceUntilIdle()

        store.clear()
        returning.complete(Unit)
        advanceUntilIdle()

        val added = repo.appointments("anne").single()
        assertEquals(added.id, notifications.notificationsOf("anne").single().itemId)
      }

  @Test
  fun caregiver_aNotificationThatCantBeSent_stillSavesTheAppointment() =
      runTest(dispatcher) {
        notifications.notifyError = IllegalStateException("refused")
        val form = samsForm()
        advanceUntilIdle()
        form.onTitleChange("Blood test")
        form.onTimeChange(LocalTime.of(9, 0))

        form.save()
        advanceUntilIdle()

        assertEquals(SavePhase.SAVED, form.uiState.value.save)
        assertNull(form.uiState.value.error)
        assertEquals(1, repo.appointments("anne").size)
      }

  @Test
  fun patient_ownAppointment_notifiesNobody() =
      runTest(dispatcher) {
        valid()

        vm.save()
        advanceUntilIdle()

        assertEquals(SavePhase.SAVED, vm.uiState.value.save)
        assertEquals(0, notifications.notifyCalls)
      }

  /**
   * The account changes while the caregiver's name is being read (e.g. the profile isn't on the
   * phone yet): the old account's appointment is never written.
   */
  @Test
  fun caregiver_accountChangesWhileTheNameIsRead_writesNothing() =
      runTest(dispatcher) {
        val nameRead = CompletableDeferred<Unit>()
        val profiles =
            object : UserProfileRepository by FakeUserProfileRepository() {
              override fun observeProfile(uid: String): Flow<UserProfile?> = flow {
                nameRead.await()
                emit(UserProfile(uid, Role.CAREGIVER, firstName = "Sam"))
              }
            }
        val form =
            AppointmentFormViewModel(
                day,
                ZoneId.of("Europe/Zurich"),
                repo,
                auth,
                patientUid = "anne",
                resolveSection = caregiverAddAccess(auth, "anne", PLANNING),
                profileRepository = profiles,
            )
        advanceUntilIdle()
        form.onTitleChange("Oncology check-up")
        form.onTimeChange(LocalTime.of(9, 0))
        form.save()
        advanceUntilIdle()

        auth.signOut()
        auth.signInWithGoogle("someone-else")
        nameRead.complete(Unit)
        advanceUntilIdle()

        assertTrue(repo.appointments("anne").isEmpty())
      }
}
