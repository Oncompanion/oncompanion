// Co-authored-by: Codex <noreply@openai.com>

package com.github.se.oncompanion.ui.symptom

import com.github.se.oncompanion.domain.carecircle.FollowedPatient
import com.github.se.oncompanion.model.carecircle.CarePermission.SYMPTOMS
import com.github.se.oncompanion.model.notification.FakeNotificationRepository
import com.github.se.oncompanion.model.speech.FakeSpeechRecognizer
import com.github.se.oncompanion.model.speech.OfflineSpeech
import com.github.se.oncompanion.model.symptom.FakeSymptomRepository
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.model.user.UserProfileRepository
import com.github.se.oncompanion.ui.common.SavePhase
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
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

/** Tests of caregiver add access in [AddSymptomViewModel]. */
@OptIn(ExperimentalCoroutinesApi::class)
class SymptomAddAccessTest {
  private val dispatcher = StandardTestDispatcher()
  private val symptoms = FakeSymptomRepository()
  private val notifications = FakeNotificationRepository()
  private val speech = FakeSpeechRecognizer(offline = OfflineSpeech.READY)
  private val clock = Clock.fixed(Instant.parse("2026-12-06T10:00:00Z"), ZoneId.of("Europe/Zurich"))

  @Before
  fun setup() {
    Dispatchers.setMain(dispatcher)
  }

  @After
  fun teardown() {
    Dispatchers.resetMain()
  }

  private fun patient() = FollowedPatient(SYMPTOMS, canAdd = setOf(SYMPTOMS))

  private fun form(
      patient: FollowedPatient,
      profiles: UserProfileRepository = patient.profiles,
      speak: Boolean = false,
      picked: PickedSymptoms = PickedSymptoms(),
  ) =
      AddSymptomViewModel(
          patient.auth,
          symptoms,
          clock,
          patientUid = "patient",
          profileRepository = profiles,
          notificationRepository = notifications,
          resolveSection = patient.sectionAccess,
          speechRecognizer = speech,
          symptomName = { it.name },
          speakOnOpen = speak,
          picked = picked,
      )

  @Test
  fun discardedDraftFeedbackRequiresActualInput() =
      runTest(dispatcher) {
        for (input in listOf("empty", "type", "notes", "other", "date", "time")) {
          val patient = patient()
          patient.shares(SYMPTOMS)
          val form = form(patient)
          advanceUntilIdle()
          assertFalse(input, form.uiState.value.discardedDraft)
          patient.shares(SYMPTOMS, canAdd = setOf(SYMPTOMS))
          advanceUntilIdle()
          when (input) {
            "type" -> form.toggleType(SymptomType.NAUSEA)
            "notes" -> form.onNotesChange("Draft")
            "other" -> form.onOtherNameChange("Hiccups")
            "date" -> form.onDateChange(java.time.LocalDate.of(2026, 12, 5))
            "time" -> form.onTimeChange(java.time.LocalTime.NOON)
          }
          patient.isUnconfirmed()
          advanceUntilIdle()
          assertEquals(input, input != "empty", form.uiState.value.discardedDraft)
          patient.shares(SYMPTOMS)
          advanceUntilIdle()
          assertEquals(input, input != "empty", form.uiState.value.discardedDraft)
          patient.circle.unconfirmedMembers = emptySet()
          patient.shares(SYMPTOMS, canAdd = setOf(SYMPTOMS))
          advanceUntilIdle()
          assertFalse(input, form.uiState.value.discardedDraft)
        }
      }

  @Test
  fun cachedGrantPreservesInitialPicksAndAllowsAddingWithoutEditAccess() =
      runTest(dispatcher) {
        val form = form(patient(), picked = PickedSymptoms(types = listOf(SymptomType.NAUSEA)))
        assertFalse(form.uiState.value.canSave)
        advanceUntilIdle()
        assertTrue(form.uiState.value.canSave)
        form.save()
        advanceUntilIdle()
        assertEquals(SavePhase.SAVED, form.uiState.value.save)
        assertEquals("Sam", symptoms.symptoms("patient").single().addedByName)
        assertEquals(1, notifications.notifyCalls)
      }

  @Test
  fun revocationAndRecheckingClearTheDraftAndBlockWrites() =
      runTest(dispatcher) {
        for (reason in listOf("add", "view", "membership", "recheck", "account")) {
          val patient = patient()
          val form = form(patient)
          advanceUntilIdle()
          form.toggleType(SymptomType.NAUSEA)
          form.onNotesChange("Draft")
          assertTrue(form.uiState.value.canSave)
          when (reason) {
            "add" -> patient.shares(SYMPTOMS)
            "view" -> patient.shares()
            "membership" -> patient.removesTheCaregiver()
            "recheck" -> patient.isUnconfirmed()
            else -> patient.auth.signOut()
          }
          advanceUntilIdle()
          assertFalse(reason, form.uiState.value.isFormShown)
          assertFalse(reason, form.uiState.value.canSave)
          assertTrue(reason, form.uiState.value.types.isEmpty())
          assertEquals(reason, "", form.uiState.value.notes)
          form.toggleType(SymptomType.PAIN)
          form.startCheckIn(SymptomType.PAIN)
          form.save()
          advanceUntilIdle()
          assertTrue(reason, symptoms.symptoms("patient").isEmpty())
        }
      }

  @Test
  fun editPermissionChangesDoNotDiscardAnAuthorizedAddDraft() =
      runTest(dispatcher) {
        val patient = patient()
        val form = form(patient)
        advanceUntilIdle()
        form.toggleType(SymptomType.NAUSEA)
        patient.shares(SYMPTOMS, canAdd = setOf(SYMPTOMS), canEditAndDelete = setOf(SYMPTOMS))
        advanceUntilIdle()
        assertEquals(listOf(SymptomType.NAUSEA), form.uiState.value.types)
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
        form.toggleType(SymptomType.NAUSEA)
        form.save()
        advanceUntilIdle()
        assertTrue(requested.isCompleted)
        patient.shares(SYMPTOMS)
        advanceUntilIdle()
        patient.shares(SYMPTOMS, canAdd = setOf(SYMPTOMS))
        advanceUntilIdle()
        assertTrue(form.uiState.value.types.isEmpty())
        form.toggleType(SymptomType.PAIN)
        release.complete(Unit)
        advanceUntilIdle()
        assertTrue(symptoms.symptoms("patient").isEmpty())
        assertEquals(0, notifications.notifyCalls)
        assertEquals(SavePhase.EDITING, form.uiState.value.save)
        assertNull(form.uiState.value.error)
        assertEquals(listOf(SymptomType.PAIN), form.uiState.value.types)
        form.save()
        advanceUntilIdle()
        assertEquals(listOf(SymptomType.PAIN), symptoms.symptoms("patient").single().types)
      }

  @Test
  fun voiceWaitsForAccessAndStopsWhenItIsLost() =
      runTest(dispatcher) {
        val patient = patient()
        val form = form(patient, speak = true)
        form.onOpened(true)
        assertFalse(speech.isListening)
        advanceUntilIdle()
        form.onOpened(true)
        advanceUntilIdle()
        assertTrue(speech.isListening)
        patient.shares(SYMPTOMS)
        advanceUntilIdle()
        assertFalse(speech.isListening)
        assertNull(form.uiState.value.voice)
        assertFalse(form.uiState.value.isFormShown)
        form.restartListening()
        advanceUntilIdle()
        assertFalse(speech.isListening)
        assertNull(form.uiState.value.voice)
        assertFalse(form.uiState.value.isFormShown)
      }

  @Test
  fun lateMicrophoneApprovalCannotRestoreRevokedInput() =
      runTest(dispatcher) {
        val patient = patient()
        val form = form(patient, speak = true)
        advanceUntilIdle()
        form.onNotesChange("Discard me")
        form.onOpened(false)
        advanceUntilIdle()
        assertEquals(VoiceUiState.ExplainingMicrophone, form.uiState.value.voice)
        patient.shares(SYMPTOMS)
        advanceUntilIdle()
        form.onMicrophoneAnswer(true)
        advanceUntilIdle()
        assertFalse(speech.isListening)
        assertNull(form.uiState.value.voice)
        assertEquals("", form.uiState.value.notes)
        assertFalse(form.uiState.value.isFormShown)
      }

  @Test
  fun initiallyUnknownAccessBlocksInputUntilTheCachedGrantIsConfirmed() =
      runTest(dispatcher) {
        val patient = patient()
        patient.isUnconfirmed()
        val form = form(patient, picked = PickedSymptoms(types = listOf(SymptomType.NAUSEA)))
        advanceUntilIdle()
        assertTrue(form.uiState.value.isLoading)
        assertFalse(form.uiState.value.canSave)
        form.toggleType(SymptomType.PAIN)
        assertEquals(listOf(SymptomType.NAUSEA), form.uiState.value.types)
        patient.circle.unconfirmedMembers = emptySet()
        advanceUntilIdle()
        assertTrue(form.uiState.value.canSave)
        assertEquals(listOf(SymptomType.NAUSEA), form.uiState.value.types)
      }

  @Test
  fun failedAccessCheckCanBeRetried() =
      runTest(dispatcher) {
        val patient = patient()
        patient.circle.observeError = IllegalStateException("unavailable")
        val form = form(patient)
        advanceUntilIdle()
        assertTrue(form.uiState.value.hasLoadError)
        patient.circle.observeError = null
        form.load()
        advanceUntilIdle()
        assertTrue(form.uiState.value.isFormShown)
      }
}
