// Co-authored-by: Codex <noreply@openai.com>

package com.github.se.oncompanion.ui.appointment

import com.github.se.oncompanion.domain.carecircle.FollowedPatient
import com.github.se.oncompanion.model.appointment.FakeAppointmentRepository
import com.github.se.oncompanion.model.carecircle.CarePermission.PLANNING
import com.github.se.oncompanion.model.notification.FakeNotificationRepository
import com.github.se.oncompanion.model.user.UserProfileRepository
import com.github.se.oncompanion.ui.common.SavePhase
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

/** Tests of caregiver add access in [AppointmentFormViewModel]. */
@OptIn(ExperimentalCoroutinesApi::class)
class AppointmentAddAccessTest {
  private val dispatcher = StandardTestDispatcher()
  private val appointments = FakeAppointmentRepository()
  private val notifications = FakeNotificationRepository()

  @Before
  fun setup() {
    Dispatchers.setMain(dispatcher)
  }

  @After
  fun teardown() {
    Dispatchers.resetMain()
  }

  private fun patient() = FollowedPatient(PLANNING, canAdd = setOf(PLANNING))

  private fun form(patient: FollowedPatient, profiles: UserProfileRepository = patient.profiles) =
      AppointmentFormViewModel(
          LocalDate.of(2026, 12, 6),
          repository = appointments,
          authRepository = patient.auth,
          patientUid = "patient",
          profileRepository = profiles,
          notificationRepository = notifications,
          resolveSection = patient.sectionAccess,
      )

  private fun fill(form: AppointmentFormViewModel) {
    form.onTitleChange("Blood test")
    form.onTimeChange(LocalTime.NOON)
  }

  @Test
  fun discardedDraftFeedbackRequiresActualInput() =
      runTest(dispatcher) {
        for (input in
            listOf("empty", "title", "notes", "location", "time", "date", "type", "reminder")) {
          val patient = patient()
          patient.shares(PLANNING)
          val form = form(patient)
          advanceUntilIdle()
          assertFalse(input, form.uiState.value.discardedDraft)
          patient.shares(PLANNING, canAdd = setOf(PLANNING))
          advanceUntilIdle()
          when (input) {
            "title" -> form.onTitleChange("Draft")
            "notes" -> form.onNotesChange("Draft")
            "location" -> form.onLocationChange("Clinic")
            "time" -> form.onTimeChange(LocalTime.NOON)
            "date" -> form.onDateChange(LocalDate.of(2026, 12, 7))
            "type" ->
                form.onTypeChange(
                    com.github.se.oncompanion.model.appointment.AppointmentType.CONSULTATION
                )
            "reminder" ->
                form.onReminderChange(
                    com.github.se.oncompanion.model.appointment.AppointmentReminder.NONE
                )
          }
          patient.isUnconfirmed()
          advanceUntilIdle()
          assertEquals(input, input != "empty", form.uiState.value.discardedDraft)
          patient.shares(PLANNING)
          advanceUntilIdle()
          assertEquals(input, input != "empty", form.uiState.value.discardedDraft)
          patient.circle.unconfirmedMembers = emptySet()
          patient.shares(PLANNING, canAdd = setOf(PLANNING))
          advanceUntilIdle()
          assertFalse(input, form.uiState.value.discardedDraft)
        }
      }

  @Test
  fun cachedGrantEnablesAddingAndDoesNotRequireEditAccess() =
      runTest(dispatcher) {
        val form = form(patient())
        assertFalse(form.uiState.value.canSave)
        assertFalse(form.uiState.value.editable)
        assertEquals(AppointmentFormLoad.LOADING, form.uiState.value.load)
        assertTrue(form.uiState.value.isAddingForPatient)
        form.onTitleChange("Before access")
        assertEquals("", form.uiState.value.title)
        advanceUntilIdle()
        fill(form)
        assertTrue(form.uiState.value.canSave)
        form.save()
        advanceUntilIdle()
        assertEquals(SavePhase.SAVED, form.uiState.value.save)
        assertEquals("Sam", appointments.appointments("patient").single().addedByName)
        assertEquals(1, notifications.notifyCalls)
      }

  @Test
  fun revocationAndRecheckingClearTheDraftAndBlockWrites() =
      runTest(dispatcher) {
        for (reason in listOf("add", "view", "membership", "recheck", "account")) {
          val patient = patient()
          val form = form(patient)
          advanceUntilIdle()
          fill(form)
          when (reason) {
            "add" -> patient.shares(PLANNING)
            "view" -> patient.shares()
            "membership" -> patient.removesTheCaregiver()
            "recheck" -> patient.isUnconfirmed()
            else -> patient.auth.signOut()
          }
          advanceUntilIdle()
          assertFalse(reason, form.uiState.value.canSave)
          assertEquals(reason, "", form.uiState.value.title)
          assertEquals(
              reason,
              if (reason == "recheck") AppointmentFormLoad.LOADING
              else if (reason == "account") AppointmentFormLoad.NOT_SIGNED_IN
              else AppointmentFormLoad.UNAVAILABLE,
              form.uiState.value.load,
          )
          fill(form)
          form.save()
          advanceUntilIdle()
          assertTrue(reason, appointments.appointments("patient").isEmpty())
        }
      }

  @Test
  fun editPermissionChangesDoNotDiscardAnAuthorizedAddDraft() =
      runTest(dispatcher) {
        val patient = patient()
        val form = form(patient)
        advanceUntilIdle()
        fill(form)
        patient.shares(PLANNING, canAdd = setOf(PLANNING), canEditAndDelete = setOf(PLANNING))
        advanceUntilIdle()
        assertEquals("Blood test", form.uiState.value.title)
        assertTrue(form.uiState.value.canSave)
      }

  @Test fun revokedGrantCannotResumeANameLookupAfterRegrant() = staleLookup(false)

  @Test fun failedOldNameLookupCannotAlterTheFreshDraft() = staleLookup(true)

  private fun staleLookup(fails: Boolean) =
      runTest(dispatcher) {
        val patient = patient()
        val requested = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val profiles =
            object : UserProfileRepository by patient.profiles {
              override fun observeProfile(uid: String) = flow {
                requested.complete(Unit)
                release.await()
                // Name lookup failures intentionally fall back to the account name.
                if (fails) error("Profile lookup failed")
                emit(patient.profiles.getProfile(uid))
              }
            }
        val form = form(patient, profiles)
        advanceUntilIdle()
        fill(form)
        form.save()
        advanceUntilIdle()
        assertTrue(requested.isCompleted)
        patient.shares(PLANNING)
        advanceUntilIdle()
        patient.shares(PLANNING, canAdd = setOf(PLANNING))
        advanceUntilIdle()
        assertEquals("", form.uiState.value.title)
        fill(form)
        release.complete(Unit)
        advanceUntilIdle()
        assertTrue(appointments.appointments("patient").isEmpty())
        assertEquals(0, notifications.notifyCalls)
        assertEquals(SavePhase.EDITING, form.uiState.value.save)
        assertNull(form.uiState.value.error)
        assertTrue(form.uiState.value.canSave)
        form.save()
        advanceUntilIdle()
        assertEquals(1, appointments.appointments("patient").size)
      }

  @Test
  fun failedAccessCheckCanBeRetriedWithoutRestoringTheDraft() =
      runTest(dispatcher) {
        val patient = patient()
        patient.circle.observeError = IllegalStateException("unavailable")
        val form = form(patient)
        advanceUntilIdle()
        assertEquals(AppointmentFormLoad.FAILED, form.uiState.value.load)
        patient.circle.observeError = null
        form.load()
        advanceUntilIdle()
        assertEquals(AppointmentFormLoad.READY, form.uiState.value.load)
        assertEquals("", form.uiState.value.title)
      }
}
