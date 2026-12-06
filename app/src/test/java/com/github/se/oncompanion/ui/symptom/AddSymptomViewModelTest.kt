// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import androidx.lifecycle.ViewModelStore
import com.github.se.oncompanion.domain.carecircle.FollowedPatient
import com.github.se.oncompanion.domain.carecircle.caregiverAddAccess
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CarePermission.SYMPTOMS
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.FakeNotificationRepository
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.notification.NotificationRepository
import com.github.se.oncompanion.model.session.RejectedWrites
import com.github.se.oncompanion.model.speech.DeclinedDownloads
import com.github.se.oncompanion.model.speech.FakeSpeechRecognizer
import com.github.se.oncompanion.model.speech.OfflineSpeech
import com.github.se.oncompanion.model.speech.SpeechError
import com.github.se.oncompanion.model.speech.SpeechEvent
import com.github.se.oncompanion.model.speech.SpeechLanguage
import com.github.se.oncompanion.model.speech.SpeechRecognizerProvider
import com.github.se.oncompanion.model.symptom.FakeSymptomRepository
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomRepository
import com.github.se.oncompanion.model.symptom.SymptomRepositoryProvider
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.model.user.FakeUserProfileRepository
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.model.user.UserProfile
import com.github.se.oncompanion.model.user.UserProfileRepository
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.common.SavePhase
import java.io.IOException
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Tests of [AddSymptomViewModel]. */
@OptIn(ExperimentalCoroutinesApi::class)
class AddSymptomViewModelTest {

  /** The symptoms' names as the form shows them (`strings.xml`). */
  private fun listedName(type: SymptomType): String =
      when (type) {
        SymptomType.FATIGUE -> "Fatigue"
        SymptomType.NAUSEA -> "Nausea"
        SymptomType.PAIN -> "Pain"
        SymptomType.FEVER -> "Fever"
        SymptomType.HEADACHE -> "Headache"
        SymptomType.APPETITE_LOSS -> "Loss of appetite"
        SymptomType.SLEEP_PROBLEMS -> "Sleep problems"
        SymptomType.BREATHLESSNESS -> "Breathlessness"
        SymptomType.OTHER -> "Other"
      }

  private val dispatcher = StandardTestDispatcher()
  private val uid = "patient-1"
  private val zurich = ZoneId.of("Europe/Zurich")
  private val today = LocalDate.of(2026, 10, 5)
  /** Monday 5 October 2026 at 14:00 in Zurich. */
  private val now = at(today, 14, 0)

  /** The time the ViewModel sees; a test can move it after creating the ViewModel. */
  private var current: Instant = now

  private val clock =
      object : Clock() {
        override fun getZone(): ZoneId = zurich

        override fun withZone(zone: ZoneId): Clock = Clock.fixed(current, zone)

        override fun instant(): Instant = current
      }

  /** Uses the same time as the ViewModel, as it rejects symptoms dated after it. */
  private val repository = FakeSymptomRepository(clock = { current })

  private fun at(date: LocalDate, hour: Int, minute: Int): Instant =
      date.atTime(hour, minute).atZone(zurich).toInstant()

  private lateinit var auth: FakeAuthRepository

  /** The phone's speech recognizer, which the test speaks through. */
  private val speech = FakeSpeechRecognizer()

  /** The notifications a caregiver's form sends the patient. */
  private val notifications = FakeNotificationRepository(clock = { current })

  @Before
  fun setUp() {
    Dispatchers.setMain(dispatcher)
    auth = FakeAuthRepository(onSignIn = { AuthUser(uid = uid) })
    runBlocking { auth.signInWithGoogle("token") }
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private fun viewModel(locale: Locale = Locale.ENGLISH) =
      AddSymptomViewModel(
          auth,
          repository,
          clock,
          speechRecognizer = speech,
          locale = locale,
          symptomName = ::listedName,
          declinedDownloads = declined,
          notificationRepository = notifications,
      )

  /** The downloads declined since the app started, shared by every form of a test. */
  private val declined = DeclinedDownloads()

  private val AddSymptomViewModel.state
    get() = uiState.value

  /** The only entry saved for [uid]. */
  private fun savedEntry(): SymptomEntry = repository.symptoms(uid).single()

  // ----- Picking symptoms -----

  @Test
  fun newForm_isEmpty_andCantBeSaved() {
    val state = viewModel().state

    assertEquals(today.atTime(14, 0), state.now)
    assertTrue(state.isNow)
    assertEquals(emptyList<SymptomType>(), state.types)
    assertNull(state.intensity)
    assertEquals(emptyMap<SymptomType, Int>(), state.strengths)
    assertNull(state.date)
    assertNull(state.time)
    assertEquals("", state.notes)
    assertFalse(state.canSave)
  }

  @Test
  fun pickingASymptom_enablesSave_andPickingItAgainUnpicksIt() {
    val viewModel = viewModel()

    viewModel.toggleType(SymptomType.FATIGUE)
    assertEquals(listOf(SymptomType.FATIGUE), viewModel.state.types)
    assertTrue(viewModel.state.canSave)

    viewModel.toggleType(SymptomType.FATIGUE)
    assertEquals(emptyList<SymptomType>(), viewModel.state.types)
    assertFalse(viewModel.state.canSave)
  }

  @Test
  fun aPickedSymptom_startsTicked_andCanBeJoinedOrUnticked() {
    // A check-in tile on the Overview opens the form with its symptom picked
    val viewModel =
        AddSymptomViewModel(
            auth,
            repository,
            clock,
            speechRecognizer = speech,
            picked = PickedSymptoms(listOf(SymptomType.FEVER)),
            symptomName = ::listedName,
        )
    assertEquals(listOf(SymptomType.FEVER), viewModel.state.types)
    assertTrue(viewModel.state.canSave)

    viewModel.toggleType(SymptomType.PAIN)
    viewModel.toggleType(SymptomType.FEVER)
    assertEquals(listOf(SymptomType.PAIN), viewModel.state.types)
    assertTrue(repository.symptoms(uid).isEmpty())
  }

  @Test
  fun severalSymptoms_keepTheOrderTheyWerePicked() {
    val viewModel = viewModel()

    viewModel.toggleType(SymptomType.PAIN)
    viewModel.toggleType(SymptomType.FATIGUE)
    viewModel.toggleType(SymptomType.NAUSEA)
    viewModel.toggleType(SymptomType.FATIGUE)

    assertEquals(listOf(SymptomType.PAIN, SymptomType.NAUSEA), viewModel.state.types)
  }

  // ----- Strengths -----

  @Test
  fun strengths_areOptional_andTheSliderIsOnTheLastPickedSymptom() {
    val viewModel = viewModel()
    assertNull(viewModel.state.strengthOf)

    viewModel.toggleType(SymptomType.NAUSEA)
    viewModel.toggleType(SymptomType.FATIGUE)

    assertEquals(emptyMap<SymptomType, Int>(), viewModel.state.strengths)
    assertEquals(SymptomType.FATIGUE, viewModel.state.strengthOf)
    assertTrue(viewModel.state.canSave)
  }

  @Test
  fun changingTheStrength_setsItForTheSelectedSymptom_evenToTheSameValue_andClearRemovesIt() {
    val viewModel = viewModel()
    viewModel.toggleType(SymptomType.NAUSEA)
    viewModel.toggleType(SymptomType.FATIGUE)

    viewModel.onStrengthChange(4)
    viewModel.selectStrengthOf(SymptomType.NAUSEA)
    viewModel.onStrengthChange(8)
    // Dragging the slider reports the same value several times: it stays set
    viewModel.onStrengthChange(8)
    assertEquals(
        mapOf(SymptomType.FATIGUE to 4, SymptomType.NAUSEA to 8),
        viewModel.state.strengths,
    )

    viewModel.clearStrength()
    assertEquals(mapOf(SymptomType.FATIGUE to 4), viewModel.state.strengths)
  }

  @Test
  fun strengthOutsideTheScale_orWithNoSymptomPicked_isIgnored() {
    val viewModel = viewModel()
    viewModel.onStrengthChange(5)
    assertEquals(emptyMap<SymptomType, Int>(), viewModel.state.strengths)

    viewModel.toggleType(SymptomType.PAIN)
    viewModel.onStrengthChange(5)
    viewModel.onStrengthChange(0)
    viewModel.onStrengthChange(11)

    assertEquals(mapOf(SymptomType.PAIN to 5), viewModel.state.strengths)
  }

  @Test
  fun selectingASymptomThatIsNotPicked_keepsTheSliderWhereItIs() {
    val viewModel = viewModel()
    viewModel.toggleType(SymptomType.PAIN)

    viewModel.selectStrengthOf(SymptomType.FEVER)

    assertEquals(SymptomType.PAIN, viewModel.state.strengthOf)
  }

  @Test
  fun unpickingASymptom_putsItsStrengthAside_untilItIsPickedAgain() {
    val viewModel = viewModel()
    viewModel.toggleType(SymptomType.NAUSEA)
    viewModel.toggleType(SymptomType.PAIN)
    viewModel.onStrengthChange(6)
    viewModel.selectStrengthOf(SymptomType.NAUSEA)
    viewModel.onStrengthChange(3)

    viewModel.toggleType(SymptomType.NAUSEA)
    // The slider moves to a symptom still picked
    assertEquals(mapOf(SymptomType.PAIN to 6), viewModel.state.strengths)
    assertEquals(SymptomType.PAIN, viewModel.state.strengthOf)

    // A mistaken tap doesn't lose it
    viewModel.toggleType(SymptomType.NAUSEA)
    assertEquals(mapOf(SymptomType.PAIN to 6, SymptomType.NAUSEA to 3), viewModel.state.strengths)
    assertEquals(SymptomType.NAUSEA, viewModel.state.strengthOf)
    // Once given back, clearing it isn't undone by unpicking and picking it again
    viewModel.clearStrength()
    viewModel.toggleType(SymptomType.NAUSEA)
    viewModel.toggleType(SymptomType.NAUSEA)
    assertNull(viewModel.state.strengths[SymptomType.NAUSEA])

    viewModel.toggleType(SymptomType.NAUSEA)
    viewModel.toggleType(SymptomType.PAIN)
    assertNull(viewModel.state.strengthOf)
  }

  @Test
  fun unpicking_movesTheSliderOnlyIfItWasOnThatSymptom() {
    val viewModel = viewModel()
    viewModel.toggleType(SymptomType.FATIGUE)
    viewModel.toggleType(SymptomType.NAUSEA)
    viewModel.toggleType(SymptomType.PAIN)
    // The slider was on Pain: it goes to the last symptom still picked
    viewModel.toggleType(SymptomType.PAIN)
    assertEquals(SymptomType.NAUSEA, viewModel.state.strengthOf)
    // Back to an empty form
    viewModel.toggleType(SymptomType.FATIGUE)
    viewModel.toggleType(SymptomType.NAUSEA)

    // With the slider on Nausea, unpicking another symptom leaves it there
    viewModel.toggleType(SymptomType.NAUSEA)
    viewModel.toggleType(SymptomType.PAIN)
    viewModel.toggleType(SymptomType.FEVER)
    viewModel.selectStrengthOf(SymptomType.NAUSEA)

    viewModel.toggleType(SymptomType.PAIN)

    assertEquals(SymptomType.NAUSEA, viewModel.state.strengthOf)
  }

  // ----- Notes -----

  @Test
  fun other_needsItsName_beforeSaving_notesDontSayIt() {
    val viewModel = viewModel()

    viewModel.toggleType(SymptomType.OTHER)
    assertTrue(viewModel.state.isOtherPicked)
    assertTrue(viewModel.state.isMissingOtherName)
    assertFalse(viewModel.state.canSave)

    viewModel.onNotesChange("Hiccups")
    viewModel.onOtherNameChange("   ")
    assertFalse(viewModel.state.canSave)

    viewModel.onOtherNameChange("Hiccups")
    assertFalse(viewModel.state.isMissingOtherName)
    assertTrue(viewModel.state.canSave)
  }

  @Test
  fun withoutOther_noNameIsAsked_andNotesAreOptional() {
    val viewModel = viewModel()
    viewModel.toggleType(SymptomType.PAIN)

    assertFalse(viewModel.state.isOtherPicked)
    assertFalse(viewModel.state.isMissingOtherName)
    assertTrue(viewModel.state.canSave)
  }

  @Test
  fun theName_isCutAt40Characters_andSavedWithoutTheSpacesAround() =
      runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.toggleType(SymptomType.OTHER)

        viewModel.onOtherNameChange("h".repeat(41))
        assertEquals("h".repeat(40), viewModel.state.otherName)
        // The spaces before it don't use up the 40 characters
        val name = "Burning feeling in both hands and feet"
        viewModel.onOtherNameChange("     $name")
        assertEquals(name, viewModel.state.otherName)
        viewModel.onOtherNameChange(" ".repeat(40) + "a")
        assertEquals("a", viewModel.state.otherName)

        viewModel.onOtherNameChange("  Hiccups ")
        viewModel.save()
        advanceUntilIdle()
        assertEquals("Hiccups", savedEntry().otherName)
      }

  @Test
  fun aNameTyped_thenOtherUnpicked_isNotSaved() =
      runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.toggleType(SymptomType.OTHER)
        viewModel.onOtherNameChange("Hiccups")
        viewModel.toggleType(SymptomType.PAIN)
        viewModel.toggleType(SymptomType.OTHER)

        viewModel.save()
        advanceUntilIdle()
        assertEquals(listOf(SymptomType.PAIN), savedEntry().types)
        assertNull(savedEntry().otherName)
      }

  @Test
  fun notesLongerThanAnEntryCanStore_areCut() {
    val viewModel = viewModel()

    viewModel.onNotesChange("a".repeat(SymptomEntry.MAX_NOTES_LENGTH + 10))
    assertEquals(SymptomEntry.MAX_NOTES_LENGTH, viewModel.state.notes.length)

    // The spaces before them don't use up the limit
    viewModel.onNotesChange("   " + "b".repeat(SymptomEntry.MAX_NOTES_LENGTH))
    assertEquals("b".repeat(SymptomEntry.MAX_NOTES_LENGTH), viewModel.state.notes)
  }

  @Test
  fun other_namedAfterASymptomOfTheList_cantBeSaved_however_itsTyped() {
    listOf(
            "Nausea" to SymptomType.NAUSEA,
            " nausea " to SymptomType.NAUSEA,
            "LOSS  of appetite" to SymptomType.APPETITE_LOSS,
            "Fatigue" to SymptomType.FATIGUE,
            "Other" to null,
            "Nauseous" to null,
            "Hiccups" to null,
        )
        .forEach { (name, listed) ->
          val viewModel = viewModel()
          // Nausea is picked as well: one entry must never name it twice
          viewModel.toggleType(SymptomType.NAUSEA)
          viewModel.toggleType(SymptomType.OTHER)
          viewModel.onOtherNameChange(name)

          assertEquals(name, listed, viewModel.state.otherNameListedAs)
          assertEquals(name, listed != null, viewModel.state.isOtherNameListed)
          assertEquals(name, listed == null, viewModel.state.canSave)
        }
  }

  @Test
  fun aListedName_isntInTheWay_onceOtherIsUnpicked() {
    val viewModel = viewModel()
    viewModel.toggleType(SymptomType.OTHER)
    viewModel.onOtherNameChange("Fever")
    assertFalse(viewModel.state.canSave)

    viewModel.toggleType(SymptomType.FEVER)
    viewModel.toggleType(SymptomType.OTHER)

    assertFalse(viewModel.state.isOtherNameListed)
    assertTrue(viewModel.state.canSave)
  }

  // ----- When -----

  @Test
  fun aTimeLaterThanNow_cantBeSaved_untilAnEarlierDayIsChosen() {
    val viewModel = viewModel()
    viewModel.toggleType(SymptomType.FATIGUE)

    viewModel.onTimeChange(LocalTime.of(15, 0))
    assertTrue(viewModel.state.isInFuture)
    assertFalse(viewModel.state.canSave)

    viewModel.onDateChange(today.minusDays(1))
    assertFalse(viewModel.state.isInFuture)
    assertTrue(viewModel.state.canSave)
  }

  @Test
  fun aLaterDay_cantBeSaved() {
    val viewModel = viewModel()
    viewModel.toggleType(SymptomType.FATIGUE)

    viewModel.onDateChange(today.plusDays(1))

    assertTrue(viewModel.state.isInFuture)
    assertFalse(viewModel.state.canSave)
  }

  @Test
  fun pickingOnlyATime_isToday() {
    val viewModel = viewModel()

    viewModel.onTimeChange(LocalTime.of(9, 30))

    assertEquals(today, viewModel.state.date)
    assertFalse(viewModel.state.isNow)
  }

  @Test
  fun refreshNow_updatesTheTime_andSaysWhenTheNextMinuteStarts() {
    val viewModel = viewModel()
    current = now.plusSeconds(80)

    val untilNextMinute = viewModel.refreshNow()

    assertEquals(today.atTime(14, 1, 20), viewModel.state.now)
    assertEquals(Duration.ofSeconds(40), untilNextMinute)
  }

  @Test
  fun aTimeLaterThanNow_canBeSaved_onceThatTimeHasPassed() {
    val viewModel = viewModel()
    viewModel.toggleType(SymptomType.FATIGUE)
    viewModel.onTimeChange(LocalTime.of(14, 5))
    assertFalse(viewModel.state.canSave)

    current = at(today, 14, 6)
    viewModel.refreshNow()

    assertFalse(viewModel.state.isInFuture)
    assertTrue(viewModel.state.canSave)
  }

  // ----- Saving -----

  @Test
  fun save_checksTheTimeAgain_whenSaving() =
      runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.toggleType(SymptomType.FATIGUE)
        viewModel.onTimeChange(LocalTime.of(14, 5))

        // The time passed without the screen refreshing it
        current = at(today, 14, 6)
        viewModel.save()
        advanceUntilIdle()

        assertEquals(SavePhase.SAVED, viewModel.state.save)
        assertEquals(at(today, 14, 5), savedEntry().occurredAt)
      }

  @Test
  fun save_afterMidnight_keepsTheDayTheTimeWasPickedOn() =
      runTest(dispatcher) {
        current = at(today, 23, 59)
        val viewModel = viewModel()
        viewModel.toggleType(SymptomType.FATIGUE)
        viewModel.onTimeChange(LocalTime.of(23, 58))

        current = at(today.plusDays(1), 0, 1)
        viewModel.save()
        advanceUntilIdle()

        assertEquals(at(today, 23, 58), savedEntry().occurredAt)
      }

  @Test
  fun save_withoutDayOrTime_isTheMomentOfSaving() =
      runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.toggleType(SymptomType.FATIGUE)

        current = now.plusSeconds(200)
        viewModel.save()
        advanceUntilIdle()

        assertEquals(now.plusSeconds(200), savedEntry().occurredAt)
      }

  @Test
  fun save_storesWhatWasEntered_andFinishesTheForm() =
      runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.toggleType(SymptomType.FATIGUE)
        viewModel.onStrengthChange(3)
        viewModel.toggleType(SymptomType.HEADACHE)
        viewModel.onStrengthChange(6)
        viewModel.onNotesChange("  After the walk \n")

        viewModel.save()
        assertEquals(SavePhase.SAVING, viewModel.state.save)
        assertFalse(viewModel.state.canSave)
        advanceUntilIdle()

        assertEquals(SavePhase.SAVED, viewModel.state.save)
        val entry = savedEntry()
        assertEquals(listOf(SymptomType.FATIGUE, SymptomType.HEADACHE), entry.types)
        assertEquals(
            mapOf(SymptomType.FATIGUE to 3, SymptomType.HEADACHE to 6),
            entry.strengths,
        )
        // A new entry has no overall intensity: each symptom says how strong it was
        assertNull(entry.intensity)
        assertEquals("After the walk", entry.notes)
      }

  @Test
  fun save_withoutDayOrTime_isNow_withoutStrengthsOrNotes() =
      runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.toggleType(SymptomType.NAUSEA)
        viewModel.onNotesChange("  ")

        viewModel.save()
        advanceUntilIdle()

        val entry = savedEntry()
        assertEquals(now, entry.occurredAt)
        assertNull(entry.intensity)
        assertEquals(emptyMap<SymptomType, Int>(), entry.strengths)
        assertNull(entry.notes)
      }

  @Test
  fun save_usesTheChosenDayAndTime_inThePhonesTimeZone() =
      runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.toggleType(SymptomType.PAIN)
        viewModel.onDateChange(LocalDate.of(2026, 10, 3))
        viewModel.onTimeChange(LocalTime.of(8, 5))

        viewModel.save()
        advanceUntilIdle()

        assertEquals(
            LocalDate.of(2026, 10, 3).atTime(8, 5).atZone(zurich).toInstant(),
            savedEntry().occurredAt,
        )
      }

  @Test
  fun save_withOnlyATime_isTodayAtThatTime() =
      runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.toggleType(SymptomType.PAIN)
        viewModel.onTimeChange(LocalTime.of(9, 30))

        viewModel.save()
        advanceUntilIdle()

        assertEquals(today.atTime(9, 30).atZone(zurich).toInstant(), savedEntry().occurredAt)
      }

  @Test
  fun save_withOnlyADay_isThatDayAtTheCurrentTime() =
      runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.toggleType(SymptomType.PAIN)
        viewModel.onDateChange(today.minusDays(2))

        viewModel.save()
        advanceUntilIdle()

        assertEquals(
            today.minusDays(2).atTime(14, 0).atZone(zurich).toInstant(),
            savedEntry().occurredAt,
        )
      }

  @Test
  fun save_whenNothingIsPicked_doesNothing() =
      runTest(dispatcher) {
        val viewModel = viewModel()

        viewModel.save()
        advanceUntilIdle()

        assertEquals(SavePhase.EDITING, viewModel.state.save)
        assertTrue(repository.symptoms(uid).isEmpty())
      }

  @Test
  fun save_whenSignedOut_showsTheError_andSavesNothing() =
      runTest(dispatcher) {
        auth.signOut()
        val viewModel = viewModel()
        viewModel.toggleType(SymptomType.FATIGUE)

        viewModel.save()
        advanceUntilIdle()

        assertEquals(AddSymptomError.NOT_SIGNED_IN, viewModel.state.error)
        assertNotEquals(SavePhase.SAVED, viewModel.state.save)
        assertTrue(repository.symptoms(uid).isEmpty())

        viewModel.clearError()
        assertNull(viewModel.state.error)
      }

  @Test
  fun save_failure_keepsTheForm_andRetrySaves() =
      runTest(dispatcher) {
        repository.writeError = IOException("disk full")
        val viewModel = viewModel()
        viewModel.toggleType(SymptomType.FATIGUE)

        viewModel.save()
        advanceUntilIdle()

        assertEquals(AddSymptomError.SAVE_FAILED, viewModel.state.error)
        assertEquals(SavePhase.EDITING, viewModel.state.save)
        assertEquals(listOf(SymptomType.FATIGUE), viewModel.state.types)

        repository.writeError = null
        viewModel.save()
        advanceUntilIdle()

        assertNull(viewModel.state.error)
        assertEquals(SavePhase.SAVED, viewModel.state.save)
        assertEquals(listOf(SymptomType.FATIGUE), savedEntry().types)
      }

  @Test
  fun edits_areIgnored_whileSavingAndOnceSaved() =
      runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.toggleType(SymptomType.FATIGUE)

        viewModel.save()
        viewModel.toggleType(SymptomType.PAIN)
        advanceUntilIdle()
        viewModel.onStrengthChange(3)
        viewModel.clearStrength()
        viewModel.selectStrengthOf(SymptomType.FATIGUE)
        viewModel.onNotesChange("Late")
        viewModel.onDateChange(today.minusDays(1))
        viewModel.onTimeChange(LocalTime.of(8, 0))
        viewModel.save()
        advanceUntilIdle()

        assertEquals(
            AddSymptomUiState(
                now = today.atTime(14, 0),
                types = listOf(SymptomType.FATIGUE),
                strengthOf = SymptomType.FATIGUE,
                save = SavePhase.SAVED,
                canDictate = true,
            ),
            viewModel.state,
        )
        assertEquals(1, repository.symptoms(uid).size)
      }

  // ----- The Overview's check-in sheet -----

  /** A new check-in at the current time with [picked] ticked, as the sheet opens. */
  private fun freshCheckIn(picked: SymptomType?) =
      AddSymptomUiState(
          now = LocalDateTime.ofInstant(current, zurich),
          types = listOfNotNull(picked),
          strengthOf = picked,
          canDictate = true,
      )

  @Test
  fun startCheckIn_startsAFreshEntry_withTheTileTapped_whateverTheLastCheckInLeft() =
      runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.startCheckIn(SymptomType.NAUSEA)
        assertEquals(freshCheckIn(SymptomType.NAUSEA), viewModel.state)

        // Closed mid-edit: "More…" starts empty, with nothing of what was typed
        viewModel.toggleType(SymptomType.OTHER)
        viewModel.onOtherNameChange("Hiccups")
        viewModel.onStrengthChange(4)
        viewModel.onNotesChange("After lunch")
        viewModel.onTimeChange(LocalTime.of(9, 0))
        viewModel.startCheckIn(null)
        assertEquals(freshCheckIn(null), viewModel.state)

        // A failed save leaves its error behind
        viewModel.toggleType(SymptomType.FATIGUE)
        repository.writeError = IOException("disk full")
        viewModel.save()
        advanceUntilIdle()
        assertEquals(AddSymptomError.SAVE_FAILED, viewModel.state.error)
        viewModel.startCheckIn(SymptomType.PAIN)
        assertEquals(freshCheckIn(SymptomType.PAIN), viewModel.state)

        // Saved: the next check-in, an hour later, is at its own time
        repository.writeError = null
        viewModel.save()
        advanceUntilIdle()
        assertEquals(SavePhase.SAVED, viewModel.state.save)
        current = now.plusSeconds(3600)
        viewModel.startCheckIn(SymptomType.HEADACHE)
        assertEquals(freshCheckIn(SymptomType.HEADACHE), viewModel.state)
        assertEquals(listOf(SymptomType.PAIN), savedEntry().types)
      }

  @Test
  fun startCheckIn_isIgnored_whileSaving_andWhenEditing() =
      runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.toggleType(SymptomType.FATIGUE)
        viewModel.save()
        viewModel.startCheckIn(SymptomType.PAIN)
        assertEquals(SavePhase.SAVING, viewModel.state.save)
        assertEquals(listOf(SymptomType.FATIGUE), viewModel.state.types)
        advanceUntilIdle()
        assertEquals(listOf(SymptomType.FATIGUE), savedEntry().types)

        val edit = editing()
        advanceUntilIdle()
        val loaded = edit.state
        edit.startCheckIn(SymptomType.PAIN)
        assertEquals(loaded, edit.state)
      }

  @Test
  fun defaultRepositories_areTheOnesOfTheProviders() =
      runTest(dispatcher) {
        val previousAuth = AuthRepositoryProvider.repository
        val previousSymptoms = SymptomRepositoryProvider.repository
        try {
          AuthRepositoryProvider.repository = auth
          SymptomRepositoryProvider.repository = repository
          SpeechRecognizerProvider.recognizer = speech

          // Only the clock is passed: the repositories come from the providers
          val viewModel = AddSymptomViewModel(clock = clock, symptomName = ::listedName)
          viewModel.toggleType(SymptomType.NAUSEA)
          viewModel.save()
          advanceUntilIdle()

          assertEquals(listOf(SymptomType.NAUSEA), savedEntry().types)
        } finally {
          AuthRepositoryProvider.repository = previousAuth
          SymptomRepositoryProvider.repository = previousSymptoms
          SpeechRecognizerProvider.reset()
        }
      }

  // ----- Editing a symptom -----

  /** Logged yesterday at 09:12:37.5, with seconds the form doesn't show. */
  private val logged =
      SymptomEntry(
          id = "s1",
          types = listOf(SymptomType.FATIGUE),
          intensity = 4,
          occurredAt = at(today.minusDays(1), 9, 12).plusMillis(37_500),
          notes = "After lunch",
          createdAt = at(today.minusDays(1), 9, 15),
      )

  /** A ViewModel editing [entry], which is stored for [uid]. */
  private fun editing(entry: SymptomEntry = logged): AddSymptomViewModel {
    repository.seed(uid, entry)
    return AddSymptomViewModel(
        auth,
        repository,
        clock,
        symptomId = entry.id,
        speechRecognizer = speech,
        symptomName = ::listedName,
    )
  }

  @Test
  fun editing_loadsTheSymptom_andFillsTheForm_withSaveDisabled() =
      runTest(dispatcher) {
        val viewModel = editing()
        assertTrue(viewModel.state.isEditing)
        assertTrue(viewModel.state.isLoading)
        assertFalse(viewModel.state.isFormShown)
        advanceUntilIdle()

        val state = viewModel.state
        assertFalse(state.isLoading)
        assertTrue(state.isFormShown)
        assertEquals(listOf(SymptomType.FATIGUE), state.types)
        // An entry from before strengths keeps its overall intensity, shown as it was
        assertEquals(4, state.intensity)
        assertEquals(emptyMap<SymptomType, Int>(), state.strengths)
        assertEquals(SymptomType.FATIGUE, state.strengthOf)
        assertEquals(today.minusDays(1), state.date)
        assertEquals(LocalTime.of(9, 12, 37, 500_000_000), state.time)
        assertEquals("After lunch", state.notes)
        assertFalse(state.isNow)
        assertFalse(state.hasChanges)
        assertFalse(state.canSave)
      }

  @Test
  fun editing_ignoresAPickedSymptom() =
      runTest(dispatcher) {
        repository.seed(uid, logged)
        val viewModel =
            AddSymptomViewModel(
                auth,
                repository,
                clock,
                symptomId = logged.id,
                speechRecognizer = speech,
                picked = PickedSymptoms(listOf(SymptomType.PAIN), mapOf(SymptomType.PAIN to 3)),
                symptomName = ::listedName,
            )
        advanceUntilIdle()

        assertEquals(listOf(SymptomType.FATIGUE), viewModel.state.types)
        assertEquals(logged.strengths, viewModel.state.strengths)
        assertFalse(viewModel.state.hasChanges)
      }

  @Test
  fun editing_aSymptomThatNoLongerExists_isNotFound() =
      runTest(dispatcher) {
        val viewModel =
            AddSymptomViewModel(
                auth,
                repository,
                clock,
                symptomId = "missing",
                speechRecognizer = speech,
                symptomName = ::listedName,
            )
        advanceUntilIdle()

        assertTrue(viewModel.state.isNotFound)
        assertFalse(viewModel.state.isFormShown)
        assertFalse(viewModel.state.canSave)
      }

  @Test
  fun editing_whenLoadingFails_showsTheError_andRetryLoads() =
      runTest(dispatcher) {
        repository.observeError = IOException("no cache")
        val viewModel = editing()
        advanceUntilIdle()
        assertTrue(viewModel.state.hasLoadError)
        assertFalse(viewModel.state.isFormShown)

        repository.observeError = null
        viewModel.load()
        assertTrue(viewModel.state.isLoading)
        assertFalse(viewModel.state.hasLoadError)
        advanceUntilIdle()

        assertTrue(viewModel.state.isFormShown)
        assertEquals("After lunch", viewModel.state.notes)
      }

  @Test
  fun editing_whenSignedOut_showsTheLoadError() =
      runTest(dispatcher) {
        auth.signOut()
        val viewModel = editing()
        advanceUntilIdle()

        assertTrue(viewModel.state.hasLoadError)
        assertFalse(viewModel.state.isLoading)
      }

  @Test
  fun editing_changesBeforeTheSymptomIsLoaded_areIgnored() =
      runTest(dispatcher) {
        val viewModel = editing()
        viewModel.toggleType(SymptomType.PAIN)
        viewModel.onNotesChange("Typed too early")
        advanceUntilIdle()

        assertEquals(listOf(SymptomType.FATIGUE), viewModel.state.types)
        assertEquals("After lunch", viewModel.state.notes)
      }

  @Test
  fun editing_saveIsEnabledByAChange_andDisabledAgainWhenItIsUndone() =
      runTest(dispatcher) {
        val viewModel =
            editing(logged.copy(intensity = null, strengths = mapOf(SymptomType.FATIGUE to 4)))
        advanceUntilIdle()

        viewModel.toggleType(SymptomType.PAIN)
        assertTrue(viewModel.state.canSave)
        viewModel.toggleType(SymptomType.PAIN)
        assertFalse(viewModel.state.canSave)

        viewModel.onStrengthChange(7)
        assertTrue(viewModel.state.canSave)
        viewModel.onStrengthChange(4)
        assertFalse(viewModel.state.canSave)

        // Spaces around the notes aren't saved, so they aren't a change
        viewModel.onNotesChange("  After lunch ")
        assertFalse(viewModel.state.canSave)
        viewModel.onNotesChange("")
        assertTrue(viewModel.state.canSave)
      }

  @Test
  fun editing_untickingAndReTickingAType_isNotAChange() =
      runTest(dispatcher) {
        val viewModel = editing(logged.copy(types = listOf(SymptomType.FATIGUE, SymptomType.PAIN)))
        advanceUntilIdle()

        viewModel.toggleType(SymptomType.FATIGUE)
        viewModel.toggleType(SymptomType.FATIGUE)

        assertFalse(viewModel.state.hasChanges)
        assertFalse(viewModel.state.canSave)
      }

  @Test
  fun editing_everyField_updatesTheSymptom_keepingItsIdAndWhenItWasLogged() =
      runTest(dispatcher) {
        val viewModel = editing()
        advanceUntilIdle()
        viewModel.toggleType(SymptomType.FATIGUE)
        viewModel.toggleType(SymptomType.NAUSEA)
        viewModel.toggleType(SymptomType.HEADACHE)
        viewModel.onStrengthChange(5)
        viewModel.onDateChange(today.minusDays(2))
        viewModel.onTimeChange(LocalTime.of(20, 30))
        viewModel.onNotesChange("  Worse at night ")

        viewModel.save()
        advanceUntilIdle()

        assertEquals(SavePhase.SAVED, viewModel.state.save)
        assertEquals(
            SymptomEntry(
                id = "s1",
                types = listOf(SymptomType.NAUSEA, SymptomType.HEADACHE),
                intensity = null,
                strengths = mapOf(SymptomType.HEADACHE to 5),
                occurredAt = at(today.minusDays(2), 20, 30),
                notes = "Worse at night",
                createdAt = logged.createdAt,
            ),
            savedEntry(),
        )
      }

  @Test
  fun editing_keepsTheStrengthOfEachSymptomStillInTheEntry() =
      runTest(dispatcher) {
        val withStrengths =
            logged.copy(
                types = listOf(SymptomType.FATIGUE, SymptomType.NAUSEA),
                strengths = mapOf(SymptomType.FATIGUE to 6, SymptomType.NAUSEA to 3),
            )
        val viewModel = editing(withStrengths)
        advanceUntilIdle()
        // It opens with its strengths, and nothing to save yet
        assertEquals(withStrengths.strengths, viewModel.state.strengths)
        assertNull(viewModel.state.intensity)
        assertFalse(viewModel.state.canSave)
        // Only the notes change, then nausea is removed: its strength goes with it
        viewModel.onNotesChange("Better after a nap")
        viewModel.toggleType(SymptomType.NAUSEA)

        viewModel.save()
        advanceUntilIdle()

        assertEquals(mapOf(SymptomType.FATIGUE to 6), savedEntry().strengths)
      }

  @Test
  fun editing_withoutTouchingTheDayOrTime_keepsTheExactMoment() =
      runTest(dispatcher) {
        val viewModel = editing()
        advanceUntilIdle()
        viewModel.onStrengthChange(8)

        viewModel.save()
        advanceUntilIdle()

        assertEquals(logged.occurredAt, savedEntry().occurredAt)
        assertEquals(mapOf(SymptomType.FATIGUE to 8), savedEntry().strengths)
      }

  @Test
  fun editing_aMomentInTheRepeatedHour_whenTheClocksGoBack_keepsIt() =
      runTest(dispatcher) {
        // 02:30 happens twice in Zurich on 25 October 2026; this is the second one (winter time)
        current = Instant.parse("2026-10-26T12:00:00Z")
        val repeated = logged.copy(occurredAt = Instant.parse("2026-10-25T01:30:00Z"))
        val viewModel = editing(repeated)
        advanceUntilIdle()
        viewModel.onStrengthChange(8)

        viewModel.save()
        advanceUntilIdle()

        assertEquals(repeated.occurredAt, savedEntry().occurredAt)
      }

  @Test
  fun editing_onlyTheDay_keepsTheTime() =
      runTest(dispatcher) {
        val viewModel = editing()
        advanceUntilIdle()
        viewModel.onDateChange(today.minusDays(3))

        viewModel.save()
        advanceUntilIdle()

        assertEquals(at(today.minusDays(3), 9, 12).plusMillis(37_500), savedEntry().occurredAt)
        // An entry from before strengths, saved without one, keeps its overall intensity
        assertEquals(4, savedEntry().intensity)
        assertEquals(emptyMap<SymptomType, Int>(), savedEntry().strengths)
      }

  @Test
  fun editing_anOldEntry_aStrengthReplacesItsOverallIntensity_untilNoneIsLeft() =
      runTest(dispatcher) {
        val viewModel = editing()
        advanceUntilIdle()

        assertFalse(viewModel.state.isOverallReplaced)
        viewModel.onStrengthChange(6)
        assertNull(viewModel.state.intensity)
        // The form still says the old overall, now replaced
        assertEquals(4, viewModel.state.overallFromBefore)
        assertTrue(viewModel.state.isOverallReplaced)
        // Clearing the strength undoes it: the overall is back and nothing changed
        viewModel.clearStrength()
        assertEquals(4, viewModel.state.intensity)
        assertFalse(viewModel.state.isOverallReplaced)
        assertFalse(viewModel.state.canSave)
        // Unpicking the only symptom with a strength undoes it too
        viewModel.toggleType(SymptomType.NAUSEA)
        viewModel.onStrengthChange(3)
        assertNull(viewModel.state.intensity)
        viewModel.toggleType(SymptomType.NAUSEA)
        assertEquals(4, viewModel.state.intensity)

        viewModel.onStrengthChange(6)

        viewModel.save()
        advanceUntilIdle()

        assertNull(savedEntry().intensity)
        assertEquals(mapOf(SymptomType.FATIGUE to 6), savedEntry().strengths)
      }

  @Test
  fun editing_tickingOther_asksItsName_evenWithNotes_andSavesBoth() =
      runTest(dispatcher) {
        val viewModel = editing()
        advanceUntilIdle()

        viewModel.toggleType(SymptomType.OTHER)
        assertTrue(viewModel.state.isMissingOtherName)
        assertFalse(viewModel.state.canSave)
        viewModel.onOtherNameChange("Hiccups")
        viewModel.save()
        advanceUntilIdle()

        assertEquals(listOf(SymptomType.FATIGUE, SymptomType.OTHER), savedEntry().types)
        assertEquals("Hiccups", savedEntry().otherName)
        assertEquals("After lunch", savedEntry().notes)
      }

  @Test
  fun editing_anOtherFromBefore_asksItsName_keepingItsNotes() =
      runTest(dispatcher) {
        // Saved before "Other" could be named: the notes said which symptom it was
        val viewModel = editing(logged.copy(types = listOf(SymptomType.OTHER), notes = "Hiccups"))
        advanceUntilIdle()

        assertEquals("", viewModel.state.otherName)
        assertTrue(viewModel.state.isMissingOtherName)
        assertFalse(viewModel.state.canSave)
        assertEquals("Hiccups", viewModel.state.notes)
      }

  @Test
  fun editing_anEntryWhoseOtherNamesASymptomOfTheList_saysSo() =
      runTest(dispatcher) {
        val viewModel = editing(logged.copy(types = listOf(SymptomType.OTHER), otherName = "Pain"))
        advanceUntilIdle()

        assertEquals(SymptomType.PAIN, viewModel.state.otherNameListedAs)
        viewModel.onOtherNameChange("Cramps")
        assertNull(viewModel.state.otherNameListedAs)
        assertTrue(viewModel.state.canSave)
      }

  @Test
  fun editing_onlyTheName_isAChange_andClearingItCantBeSaved() =
      runTest(dispatcher) {
        val viewModel =
            editing(logged.copy(types = listOf(SymptomType.OTHER), otherName = "Hiccups"))
        advanceUntilIdle()
        assertEquals("Hiccups", viewModel.state.otherName)
        assertFalse("nothing changed yet", viewModel.state.canSave)

        viewModel.onOtherNameChange("Hiccups ")
        assertFalse("the same name once trimmed", viewModel.state.canSave)
        viewModel.onOtherNameChange("Cramps")
        assertTrue(viewModel.state.canSave)
        viewModel.onOtherNameChange(" ")
        assertFalse(viewModel.state.canSave)
      }

  @Test
  fun editing_removingOther_savesNoName() =
      runTest(dispatcher) {
        val viewModel =
            editing(
                logged.copy(
                    types = listOf(SymptomType.FATIGUE, SymptomType.OTHER),
                    otherName = "Hiccups",
                )
            )
        advanceUntilIdle()

        viewModel.toggleType(SymptomType.OTHER)
        viewModel.save()
        advanceUntilIdle()

        assertEquals(listOf(SymptomType.FATIGUE), savedEntry().types)
        assertNull(savedEntry().otherName)
      }

  @Test
  fun editing_toLaterThanItWasLogged_canBeSaved_butNotToTheFuture() =
      runTest(dispatcher) {
        val viewModel = editing()
        advanceUntilIdle()

        // Logged yesterday at 09:15, moved to today at 13:00 (now is 14:00)
        viewModel.onDateChange(today)
        viewModel.onTimeChange(LocalTime.of(15, 0))
        assertTrue(viewModel.state.isInFuture)
        assertFalse(viewModel.state.canSave)

        viewModel.onTimeChange(LocalTime.of(13, 0))
        assertFalse(viewModel.state.isInFuture)
        viewModel.save()
        advanceUntilIdle()

        assertEquals(at(today, 13, 0), savedEntry().occurredAt)
      }

  @Test
  fun editing_whenSavingFails_keepsTheChanges_andRetrySaves() =
      runTest(dispatcher) {
        val viewModel = editing()
        advanceUntilIdle()
        viewModel.onStrengthChange(9)
        repository.writeError = IOException("disk full")

        viewModel.save()
        advanceUntilIdle()
        assertEquals(AddSymptomError.SAVE_FAILED, viewModel.state.error)
        assertEquals(4, savedEntry().intensity)

        repository.writeError = null
        viewModel.save()
        advanceUntilIdle()

        assertEquals(SavePhase.SAVED, viewModel.state.save)
        assertEquals(mapOf(SymptomType.FATIGUE to 9), savedEntry().strengths)
        assertNull(savedEntry().intensity)
      }

  @Test
  fun loggingANewSymptom_neverLoads() =
      runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.load()
        advanceUntilIdle()

        assertFalse(viewModel.state.isEditing)
        assertFalse(viewModel.state.isLoading)
        assertTrue(viewModel.state.isFormShown)
      }

  // ----- When a symptom was felt -----

  private val zonedNow = today.atTime(14, 0).atZone(zurich)

  @Test
  fun occurredAt_withNeitherDayNorTime_isNow() {
    assertEquals(now, occurredAt(null, null, zonedNow))
  }

  @Test
  fun occurredAt_completesWhatWasntChosen_withTodayOrTheCurrentTime() {
    assertEquals(at(today.minusDays(2), 14, 0), occurredAt(today.minusDays(2), null, zonedNow))
    assertEquals(at(today, 9, 30), occurredAt(null, LocalTime.of(9, 30), zonedNow))
    assertEquals(
        at(today.minusDays(1), 8, 5),
        occurredAt(today.minusDays(1), LocalTime.of(8, 5), zonedNow),
    )
  }

  // ----- Caregiver mode -----

  /** The form of the signed-in caregiver [uid], logging in "patient"'s journal. */
  private fun caregiverViewModel(profiles: UserProfileRepository = FakeUserProfileRepository()) =
      AddSymptomViewModel(
          auth,
          repository,
          clock,
          patientUid = "patient",
          resolveSection = caregiverAddAccess(auth, "patient", SYMPTOMS),
          profileRepository = profiles,
          speechRecognizer = speech,
          symptomName = ::listedName,
          notificationRepository = notifications,
      )

  @Test
  fun caregiver_logsInThePatientsJournal_signedWithTheirUidAndFirstName() =
      runTest(dispatcher) {
        val profiles =
            FakeUserProfileRepository().apply {
              seed(UserProfile(uid, Role.CAREGIVER, firstName = "Sam"))
            }
        val viewModel = caregiverViewModel(profiles)
        advanceUntilIdle()
        viewModel.toggleType(SymptomType.NAUSEA)

        viewModel.save()
        advanceUntilIdle()

        assertEquals(SavePhase.SAVED, viewModel.state.save)
        assertTrue(repository.symptoms(uid).isEmpty())
        val entry = repository.symptoms("patient").single()
        assertEquals(listOf(SymptomType.NAUSEA), entry.types)
        assertEquals(uid, entry.addedBy)
        assertEquals("Sam", entry.addedByName)
      }

  @Test
  fun caregiver_withoutAProfileName_signsWithTheirGoogleName() =
      runTest(dispatcher) {
        auth = FakeAuthRepository(onSignIn = { AuthUser(uid = uid, displayName = "Sam Martin") })
        auth.signInWithGoogle("token")
        val viewModel = caregiverViewModel()
        advanceUntilIdle()
        viewModel.toggleType(SymptomType.NAUSEA)

        viewModel.save()
        advanceUntilIdle()

        assertEquals("Sam", repository.symptoms("patient").single().addedByName)
      }

  @Test
  fun caregiver_accountChangesWhileTheNameIsRead_writesNothing() =
      runTest(dispatcher) {
        // The profile isn't on the phone yet: reading the name waits
        val nameRead = CompletableDeferred<Unit>()
        val profiles =
            object : UserProfileRepository by FakeUserProfileRepository() {
              override fun observeProfile(uid: String): Flow<UserProfile?> = flow {
                nameRead.await()
                emit(UserProfile(uid, Role.CAREGIVER, firstName = "Sam"))
              }
            }
        val viewModel = caregiverViewModel(profiles)
        advanceUntilIdle()
        viewModel.toggleType(SymptomType.NAUSEA)
        viewModel.save()
        advanceUntilIdle()

        auth.signOut()
        auth.onSignIn = { AuthUser(uid = "someone-else") }
        auth.signInWithGoogle("token")
        nameRead.complete(Unit)
        advanceUntilIdle()

        assertTrue(repository.symptoms("patient").isEmpty())
        assertEquals(SavePhase.EDITING, viewModel.state.save)
        assertTrue(viewModel.state.hasLoadError)
      }

  /** A caregiver, Sam, signed in to log for "patient". */
  private fun sam() =
      FakeUserProfileRepository().apply {
        seed(UserProfile(uid, Role.CAREGIVER, firstName = "Sam"))
      }

  @Test
  fun caregiver_loggingASymptom_notifiesThePatientOnce_afterTheEntryIsSaved() =
      runTest(dispatcher) {
        var entriesWhenNotified = -1
        val notifier =
            object : NotificationRepository by notifications {
              override suspend fun notify(recipientUid: String, notification: CircleNotification) {
                entriesWhenNotified = repository.symptoms("patient").size
                notifications.notify(recipientUid, notification)
              }
            }
        val viewModel =
            AddSymptomViewModel(
                auth,
                repository,
                clock,
                patientUid = "patient",
                resolveSection = caregiverAddAccess(auth, "patient", SYMPTOMS),
                profileRepository = sam(),
                speechRecognizer = speech,
                symptomName = ::listedName,
                notificationRepository = notifier,
            )
        advanceUntilIdle()
        viewModel.toggleType(SymptomType.NAUSEA)

        viewModel.save()
        advanceUntilIdle()

        val entry = repository.symptoms("patient").single()
        val sent = notifications.notificationsOf("patient").single()
        assertEquals(NotificationKind.SYMPTOM_LOGGED, sent.kind)
        assertEquals(entry.id, sent.itemId)
        assertEquals(uid, sent.actorUid)
        assertEquals("Sam", sent.actorFirstName)
        assertEquals(1, notifications.notifyCalls)
        assertEquals(1, entriesWhenNotified)
      }

  @Test
  fun caregiver_closingTheFormWhileTheSymptomIsSaved_stillNotifiesThePatient() =
      runTest(dispatcher) {
        // The entry is written, but saving takes a moment to return: the form closes meanwhile
        val returning = CompletableDeferred<Unit>()
        val slow =
            object : SymptomRepository by repository {
              override suspend fun addSymptom(uid: String, entry: SymptomEntry): String {
                val id = repository.addSymptom(uid, entry)
                returning.await()
                return id
              }
            }
        val store = ViewModelStore()
        val viewModel =
            AddSymptomViewModel(
                    auth,
                    slow,
                    clock,
                    patientUid = "patient",
                    resolveSection = caregiverAddAccess(auth, "patient", SYMPTOMS),
                    profileRepository = sam(),
                    speechRecognizer = speech,
                    symptomName = ::listedName,
                    notificationRepository = notifications,
                )
                .also { store.put("form", it) }
        advanceUntilIdle()
        viewModel.toggleType(SymptomType.NAUSEA)
        viewModel.save()
        advanceUntilIdle()

        store.clear()
        returning.complete(Unit)
        advanceUntilIdle()

        val entry = repository.symptoms("patient").single()
        assertEquals(entry.id, notifications.notificationsOf("patient").single().itemId)
      }

  @Test
  fun caregiver_aNotificationThatCantBeSent_stillSavesTheSymptom() =
      runTest(dispatcher) {
        notifications.notifyError = IllegalStateException("refused")
        val viewModel = caregiverViewModel(sam())
        advanceUntilIdle()
        viewModel.toggleType(SymptomType.NAUSEA)

        viewModel.save()
        advanceUntilIdle()

        assertEquals(SavePhase.SAVED, viewModel.state.save)
        assertNull(viewModel.state.error)
        assertEquals(1, repository.symptoms("patient").size)
      }

  @Test
  fun patient_ownSymptom_notifiesNobody() =
      runTest(dispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.toggleType(SymptomType.NAUSEA)

        viewModel.save()
        advanceUntilIdle()

        assertEquals(SavePhase.SAVED, viewModel.state.save)
        assertEquals(0, notifications.notifyCalls)
      }

  @Test
  fun patient_ownSymptom_isNotSigned() =
      runTest(dispatcher) {
        val viewModel = viewModel()
        advanceUntilIdle()
        viewModel.toggleType(SymptomType.NAUSEA)

        viewModel.save()
        advanceUntilIdle()

        assertNull(savedEntry().addedBy)
        assertNull(savedEntry().addedByName)
      }

  // ----- Dictating a symptom -----

  /** A form listening to the patient, who has allowed the microphone. */
  private fun TestScope.listening(viewModel: AddSymptomViewModel = viewModel()) = viewModel.also {
    it.onSpeak(hasMicrophone = true)
    advanceUntilIdle()
  }

  /** The phone hears [events] in the session being listened to. */
  private fun TestScope.hear(vararg events: SpeechEvent) {
    speech.send(*events)
    advanceUntilIdle()
  }

  /** A form that has heard [transcript], ready to use it. */
  private fun TestScope.heard(transcript: String, viewModel: AddSymptomViewModel = viewModel()) =
      listening(viewModel).also { hear(SpeechEvent.FinalText(transcript)) }

  @Test
  fun dictating_isOfferedOnlyOnPhonesWithASpeechRecognizer() =
      runTest(dispatcher) {
        for (available in listOf(true, false)) {
          speech.available = available
          val viewModel = viewModel()

          assertEquals(available, viewModel.state.canDictate)
          viewModel.onSpeak(hasMicrophone = true)
          advanceUntilIdle()
          assertEquals(available, viewModel.state.voice != null)
          viewModel.cancelVoice()
        }
      }

  @Test
  fun withoutTheMicrophone_theAppExplainsBeforeAndroidAsks() =
      runTest(dispatcher) {
        val allowing = viewModel()
        allowing.onSpeak(hasMicrophone = false)
        advanceUntilIdle()
        assertEquals(VoiceUiState.ExplainingMicrophone, allowing.state.voice)
        assertFalse(speech.isListening)

        // Allowed in Android's dialog: listening starts
        allowing.onMicrophoneAnswer(granted = true)
        advanceUntilIdle()
        assertEquals(VoiceUiState.Listening(), allowing.state.voice)
        assertTrue(speech.isListening)
        allowing.cancelVoice()

        // Refused: the screen explains how to allow it
        val refusing = viewModel()
        refusing.onSpeak(hasMicrophone = false)
        refusing.onMicrophoneAnswer(granted = false)
        advanceUntilIdle()
        assertEquals(VoiceUiState.MicrophoneRefused, refusing.state.voice)
        assertFalse(speech.isListening)
      }

  @Test
  fun androidsAnswer_afterThePatientLeftDictating_isIgnored() =
      runTest(dispatcher) {
        // Cancelled while Android asked, or a new form after the app was restarted meanwhile
        val leftDictating: List<Pair<String, () -> AddSymptomViewModel>> =
            listOf(
                "cancelled" to
                    {
                      viewModel().also {
                        it.onSpeak(hasMicrophone = false)
                        it.cancelVoice()
                      }
                    },
                "restarted" to { viewModel() },
            )
        for ((how, form) in leftDictating) {
          for (granted in listOf(true, false)) {
            val viewModel = form()
            viewModel.onMicrophoneAnswer(granted)
            advanceUntilIdle()

            assertNull("$how, granted=$granted", viewModel.state.voice)
            assertEquals("$how, granted=$granted", emptyList<SpeechLanguage>(), speech.languages)
          }
        }
      }

  @Test
  fun allowedInTheSettings_listensOnlyWhileTheMicrophoneIsShownOff() =
      runTest(dispatcher) {
        // Refused, then allowed in the phone's settings: listens right away
        val refused = viewModel()
        refused.onSpeak(hasMicrophone = false)
        refused.onMicrophoneAnswer(granted = false)
        refused.onMicrophoneAllowedInSettings()
        advanceUntilIdle()
        assertTrue(refused.state.voice is VoiceUiState.Listening)
        assertTrue(speech.isListening)
        refused.cancelVoice()

        // Never asked, or back to the form: nothing starts
        val notRefused: List<Pair<String, () -> AddSymptomViewModel>> =
            listOf(
                "form" to { viewModel() },
                "explaining" to { viewModel().also { it.onSpeak(hasMicrophone = false) } },
                "cancelled" to
                    {
                      viewModel().also {
                        it.onSpeak(hasMicrophone = false)
                        it.onMicrophoneAnswer(granted = false)
                        it.cancelVoice()
                      }
                    },
            )
        for ((how, form) in notRefused) {
          val viewModel = form()
          val before = viewModel.state.voice
          viewModel.onMicrophoneAllowedInSettings()
          advanceUntilIdle()
          assertEquals(how, before, viewModel.state.voice)
          assertFalse(how, speech.isListening)
        }
      }

  @Test
  fun listening_showsTheWordsAsTheyAreSaid_thenWhatWasPickedUp() =
      runTest(dispatcher) {
        val viewModel = listening()
        assertEquals(listOf(SpeechLanguage.ENGLISH), speech.languages)

        // What is picked up shows while the patient speaks
        hear(SpeechEvent.Listening, SpeechEvent.PartialText("I feel sick"))
        val listening = viewModel.state.voice as VoiceUiState.Listening
        assertEquals("I feel sick", listening.text)
        assertEquals(listOf(SymptomType.NAUSEA), listening.draft.types)

        hear(SpeechEvent.FinalText("I feel sick 7/10"))
        val heard = viewModel.state.voice as VoiceUiState.Heard
        assertEquals("I feel sick 7/10", heard.transcript)
        assertEquals(listOf(SymptomType.NAUSEA), heard.draft.types)
        assertEquals(mapOf(SymptomType.NAUSEA to 7), heard.draft.strengths)
        // Nothing reaches the form before the patient uses it
        assertEquals(emptyList<SymptomType>(), viewModel.state.types)
      }

  @Test
  fun listening_showsHowLoudThePatientIs_acrossNewWords() =
      runTest(dispatcher) {
        val viewModel = listening()

        hear(SpeechEvent.Level(0.7f))
        assertEquals(0.7f, (viewModel.state.voice as VoiceUiState.Listening).level)
        // New words don't reset it
        hear(SpeechEvent.PartialText("I feel sick"))
        assertEquals(0.7f, (viewModel.state.voice as VoiceUiState.Listening).level)
        hear(SpeechEvent.Level(0.2f))
        assertEquals(0.2f, (viewModel.state.voice as VoiceUiState.Listening).level)

        // Once heard, the level no longer changes anything
        hear(SpeechEvent.FinalText("I feel sick"))
        hear(SpeechEvent.Level(0.9f))
        assertTrue(viewModel.state.voice is VoiceUiState.Heard)
      }

  @Test
  fun done_whileListening_stopsThenFillsTheFormWithTheWholeText() =
      runTest(dispatcher) {
        val viewModel = listening()
        hear(SpeechEvent.PartialText("I feel"))

        viewModel.onDone()
        assertEquals(1, speech.stops)
        assertTrue((viewModel.state.voice as VoiceUiState.Listening).isFinishing)
        // A second tap doesn't stop again, and text still coming keeps Done tapped
        viewModel.onDone()
        hear(SpeechEvent.PartialText("I feel sick"))
        assertEquals(1, speech.stops)
        assertTrue((viewModel.state.voice as VoiceUiState.Listening).isFinishing)

        hear(SpeechEvent.FinalText("I feel sick 7/10"))
        assertNull(viewModel.state.voice)
        assertTrue(viewModel.state.isDrafted)
        assertEquals(listOf(SymptomType.NAUSEA), viewModel.state.types)
        assertEquals(mapOf(SymptomType.NAUSEA to 7), viewModel.state.strengths)
      }

  @Test
  fun done_withNothingUnderstood_saysSo() =
      runTest(dispatcher) {
        val viewModel = listening()

        viewModel.onDone()
        hear(SpeechEvent.Failed(SpeechError.NO_SPEECH))

        assertEquals(VoiceUiState.Failed(SpeechError.NO_SPEECH), viewModel.state.voice)
        assertFalse(viewModel.state.isDrafted)
      }

  @Test
  fun cancel_andStartOver_controlTheSession() =
      runTest(dispatcher) {
        val viewModel = listening()
        hear(SpeechEvent.FinalText("I feel sick"))
        assertTrue(viewModel.state.voice is VoiceUiState.Heard)

        // Start over drops what was heard and listens again
        viewModel.restartListening()
        advanceUntilIdle()
        assertEquals(VoiceUiState.Listening(), viewModel.state.voice)
        assertEquals(2, speech.languages.size)
        hear(SpeechEvent.PartialText("my head"))

        // Cancel stops listening and goes back to the empty form
        viewModel.cancelVoice()
        advanceUntilIdle()
        assertNull(viewModel.state.voice)
        assertFalse(speech.isListening)
        assertEquals(emptyList<SymptomType>(), viewModel.state.types)
        assertFalse(viewModel.state.isDrafted)
      }

  @Test
  fun startingOver_whileListening_endsTheFirstSession() =
      runTest(dispatcher) {
        val viewModel = listening()
        hear(SpeechEvent.PartialText("my head"))

        // Even after Done: starting over listens afresh
        viewModel.onDone()
        viewModel.restartListening()
        advanceUntilIdle()
        hear(SpeechEvent.PartialText("I feel"))

        val listening = viewModel.state.voice as VoiceUiState.Listening
        assertEquals("I feel", listening.text)
        assertFalse(listening.isFinishing)
        assertEquals(2, speech.languages.size)
      }

  @Test
  fun aFailedListening_saysWhy_andARefusedMicrophoneSaysHowToAllowIt() =
      runTest(dispatcher) {
        val cases =
            SpeechError.entries.associateWith {
              if (it == SpeechError.NO_PERMISSION) VoiceUiState.MicrophoneRefused
              else VoiceUiState.Failed(it)
            }
        for ((error, expected) in cases) {
          val viewModel = listening()
          hear(SpeechEvent.Failed(error))
          assertEquals(error.name, expected, viewModel.state.voice)
        }
      }

  /** What a form shows after using [transcript], from a form that [before] filled. */
  private data class DraftCase(
      val transcript: String,
      val before: (AddSymptomViewModel) -> Unit = {},
      val types: List<SymptomType>,
      val strengthOf: SymptomType?,
      val strengths: Map<SymptomType, Int> = emptyMap(),
      val date: LocalDate? = null,
      val time: LocalTime? = null,
      val notes: String = transcript,
  )

  @Test
  fun usingWhatWasHeard_fillsOnlyTheFieldsStillEmpty() =
      runTest(dispatcher) {
        val yesterday = today.minusDays(1)
        val cases =
            listOf(
                // Everything understood
                DraftCase(
                    "headache 7 out of 10 yesterday at 9 am",
                    types = listOf(SymptomType.HEADACHE),
                    strengthOf = SymptomType.HEADACHE,
                    strengths = mapOf(SymptomType.HEADACHE to 7),
                    date = yesterday,
                    time = LocalTime.of(9, 0),
                ),
                // Only some fields understood: the rest stays empty
                DraftCase(
                    "I feel sick",
                    types = listOf(SymptomType.NAUSEA),
                    strengthOf = SymptomType.NAUSEA,
                ),
                // A time without a day is today, as when it is picked in the form
                DraftCase(
                    "headache at 9 am",
                    types = listOf(SymptomType.HEADACHE),
                    strengthOf = SymptomType.HEADACHE,
                    date = today,
                    time = LocalTime.of(9, 0),
                ),
                // Nothing understood: only the notes keep what was said
                DraftCase("hello there", types = emptyList(), strengthOf = null),
                // Each symptom gets its own strength; the slider is on the first one filled
                DraftCase(
                    "nausea is about 6 and headache 3 out of 10",
                    types = listOf(SymptomType.NAUSEA, SymptomType.HEADACHE),
                    strengthOf = SymptomType.NAUSEA,
                    strengths = mapOf(SymptomType.NAUSEA to 6, SymptomType.HEADACHE to 3),
                ),
                // A strength said for several symptoms isn't given to any of them; the slider is
                // on the first one said
                DraftCase(
                    "nausea and headache 7 out of 10",
                    types = listOf(SymptomType.NAUSEA, SymptomType.HEADACHE),
                    strengthOf = SymptomType.NAUSEA,
                ),
                // A symptom already given a strength keeps it
                DraftCase(
                    "headache 7 out of 10",
                    before = {
                      it.toggleType(SymptomType.HEADACHE)
                      it.onStrengthChange(3)
                    },
                    types = listOf(SymptomType.HEADACHE),
                    strengthOf = SymptomType.HEADACHE,
                    strengths = mapOf(SymptomType.HEADACHE to 3),
                ),
                // One symptom said beside another with a strength: each keeps its own, and the
                // slider shows the one just said
                DraftCase(
                    "headache 7 out of 10",
                    before = {
                      it.toggleType(SymptomType.FATIGUE)
                      it.onStrengthChange(2)
                    },
                    types = listOf(SymptomType.FATIGUE, SymptomType.HEADACHE),
                    strengthOf = SymptomType.HEADACHE,
                    strengths = mapOf(SymptomType.FATIGUE to 2, SymptomType.HEADACHE to 7),
                ),
                // What the patient entered is kept; new symptoms come after theirs
                DraftCase(
                    "nausea and headache 7 out of 10 yesterday at 9 am",
                    before = {
                      it.toggleType(SymptomType.HEADACHE)
                      it.onStrengthChange(3)
                      it.onTimeChange(LocalTime.of(11, 0))
                      it.onNotesChange("After lunch  ")
                    },
                    types = listOf(SymptomType.HEADACHE, SymptomType.NAUSEA),
                    strengthOf = SymptomType.HEADACHE,
                    strengths = mapOf(SymptomType.HEADACHE to 3),
                    date = today,
                    time = LocalTime.of(11, 0),
                    notes = "After lunch\nnausea and headache 7 out of 10 yesterday at 9 am",
                ),
            )
        for (case in cases) {
          val viewModel = viewModel().also(case.before)
          heard(case.transcript, viewModel)

          viewModel.onDone()
          val state = viewModel.state
          assertNull(case.transcript, state.voice)
          assertTrue(case.transcript, state.isDrafted)
          assertEquals(case.transcript, case.types, state.types)
          assertEquals(case.transcript, case.strengths, state.strengths)
          assertEquals(case.transcript, case.strengthOf, state.strengthOf)
          assertEquals(case.transcript, case.date, state.date)
          assertEquals(case.transcript, case.time, state.time)
          assertEquals(case.transcript, case.notes, state.notes)
        }
      }

  @Test
  fun dictatingWhileEditing_keepsWhatWasSaved_andAddsWhatWasSaid() =
      runTest(dispatcher) {
        val viewModel = editing()
        advanceUntilIdle()
        val said = "nausea 7 out of 10 today at 3 pm"
        heard(said, viewModel)

        viewModel.onDone()
        // The saved symptom, day and time stay; the new symptom, its strength and the words are
        // added. The strength said replaces the overall intensity of this entry from before
        val state = viewModel.state
        assertTrue(state.isDrafted)
        assertEquals(listOf(SymptomType.FATIGUE, SymptomType.NAUSEA), state.types)
        assertEquals(mapOf(SymptomType.NAUSEA to 7), state.strengths)
        assertNull(state.intensity)
        assertEquals(today.minusDays(1), state.date)
        assertEquals(LocalTime.of(9, 12, 37, 500_000_000), state.time)
        assertEquals("After lunch\n$said", state.notes)
        // Nothing changes in the journal until the patient saves
        advanceUntilIdle()
        assertEquals(logged, savedEntry())

        viewModel.save()
        advanceUntilIdle()
        val saved = savedEntry()
        assertEquals(listOf(SymptomType.FATIGUE, SymptomType.NAUSEA), saved.types)
        assertEquals(logged.occurredAt, saved.occurredAt)
        assertEquals("After lunch\n$said", saved.notes)
      }

  @Test
  fun aDictatedSymptom_isSavedOnlyWhenThePatientSaves() =
      runTest(dispatcher) {
        val viewModel = heard("headache 7 out of 10 yesterday at 9 am")
        viewModel.onDone()
        advanceUntilIdle()
        assertEquals(emptyList<SymptomEntry>(), repository.symptoms(uid))

        viewModel.save()
        advanceUntilIdle()

        val saved = savedEntry()
        assertEquals(listOf(SymptomType.HEADACHE), saved.types)
        assertEquals(mapOf(SymptomType.HEADACHE to 7), saved.strengths)
        assertEquals(at(today.minusDays(1), 9, 0), saved.occurredAt)
        assertEquals("headache 7 out of 10 yesterday at 9 am", saved.notes)
      }

  @Test
  fun aFrenchPhone_listensAndUnderstandsInFrench() =
      runTest(dispatcher) {
        val viewModel = heard("j'ai mal dormi cette nuit", viewModel(Locale.FRANCE))

        assertEquals(listOf(SpeechLanguage.FRENCH), speech.languages)
        viewModel.onDone()
        assertEquals(listOf(SymptomType.SLEEP_PROBLEMS), viewModel.state.types)
      }

  // ----- Speaking from the Overview -----

  /** A form opened from the Overview's mic to speak, with what was [picked] in its sheet. */
  private fun openedToSpeak(picked: PickedSymptoms = PickedSymptoms()) =
      AddSymptomViewModel(
          auth,
          repository,
          clock,
          speechRecognizer = speech,
          locale = Locale.ENGLISH,
          picked = picked,
          symptomName = ::listedName,
          declinedDownloads = declined,
          speakOnOpen = true,
      )

  @Test
  fun openedToSpeak_fromTheSheet_keepsWhatWasPicked_andTheDraftAddsToIt() =
      runTest(dispatcher) {
        // Nausea at 4 and fatigue without a strength in the sheet; a strength for a symptom not
        // picked, or one that can't be saved, is dropped
        val viewModel =
            openedToSpeak(
                PickedSymptoms(
                    listOf(SymptomType.NAUSEA, SymptomType.FATIGUE),
                    mapOf(
                        SymptomType.NAUSEA to 4,
                        SymptomType.FATIGUE to 11,
                        SymptomType.PAIN to 5,
                    ),
                )
            )
        assertEquals(listOf(SymptomType.NAUSEA, SymptomType.FATIGUE), viewModel.state.types)
        assertEquals(mapOf(SymptomType.NAUSEA to 4), viewModel.state.strengths)
        assertEquals(SymptomType.FATIGUE, viewModel.state.strengthOf)
        assertTrue(viewModel.state.leavesOnClose)

        viewModel.onOpened(hasMicrophone = true)
        advanceUntilIdle()
        hear(SpeechEvent.FinalText("I feel sick 7/10 and I have a headache"))
        viewModel.onDone()

        // The headache is added after them, and the nausea keeps the strength picked in the sheet
        assertEquals(
            listOf(SymptomType.NAUSEA, SymptomType.FATIGUE, SymptomType.HEADACHE),
            viewModel.state.types,
        )
        assertEquals(4, viewModel.state.strengths[SymptomType.NAUSEA])
        assertTrue(viewModel.state.isDrafted)
        assertTrue(repository.symptoms(uid).isEmpty())
      }

  @Test
  fun openedToSpeak_fromTheSheet_keepsItsTimeAndNote_andTheDraftDoesntReplaceThem() =
      runTest(dispatcher) {
        val yesterday = today.minusDays(1)
        val viewModel =
            openedToSpeak(
                PickedSymptoms(
                    listOf(SymptomType.OTHER),
                    date = yesterday,
                    time = LocalTime.of(21, 0),
                    notes = "After lunch",
                    otherName = "Hiccups",
                )
            )
        assertEquals(yesterday, viewModel.state.date)
        assertEquals(LocalTime.of(21, 0), viewModel.state.time)
        assertEquals("After lunch", viewModel.state.notes)
        assertEquals("Hiccups", viewModel.state.savedOtherName)
        assertFalse(viewModel.state.isInFuture)

        viewModel.onOpened(hasMicrophone = true)
        advanceUntilIdle()
        hear(SpeechEvent.FinalText("headache at 9 am"))
        viewModel.onDone()

        // The time chosen in the sheet stays; what was said follows the note
        assertEquals(yesterday, viewModel.state.date)
        assertEquals(LocalTime.of(21, 0), viewModel.state.time)
        assertEquals("After lunch\nheadache at 9 am", viewModel.state.notes)
        assertEquals(listOf(SymptomType.OTHER, SymptomType.HEADACHE), viewModel.state.types)
      }

  @Test
  fun openedToSpeak_fromTheSheet_checksItsTimeAndOtherName_asTheFormDoes() =
      runTest(dispatcher) {
        // 15:00 today is still to come at 14:00
        val later =
            openedToSpeak(
                PickedSymptoms(listOf(SymptomType.NAUSEA), date = today, time = LocalTime.of(15, 0))
            )
        assertTrue(later.state.isInFuture)
        assertFalse(later.state.canSave)

        val named =
            openedToSpeak(
                PickedSymptoms(
                    listOf(SymptomType.OTHER),
                    otherName = listedName(SymptomType.NAUSEA),
                )
            )
        assertEquals(SymptomType.NAUSEA, named.state.otherNameListedAs)
      }

  @Test
  fun openedToSpeak_showsTheVoiceScreenAtOnce_thenListensOnlyOnce() =
      runTest(dispatcher) {
        val viewModel = openedToSpeak()
        // The voice screen before the screen is even shown, so the empty form never flashes
        assertEquals(VoiceUiState.Preparing, viewModel.state.voice)
        assertTrue(viewModel.state.leavesOnClose)
        assertFalse(speech.isListening)

        viewModel.onOpened(hasMicrophone = true)
        advanceUntilIdle()
        assertEquals(VoiceUiState.Listening(), viewModel.state.voice)
        assertTrue(speech.isListening)

        // Shown again after a rotation: the session keeps going, none starts
        viewModel.onOpened(hasMicrophone = true)
        advanceUntilIdle()
        assertEquals(1, speech.languages.size)
        viewModel.cancelVoice()
      }

  @Test
  fun openedToSpeak_withoutTheMicrophone_explainsBeforeAndroidAsks() =
      runTest(dispatcher) {
        val viewModel = openedToSpeak()
        viewModel.onOpened(hasMicrophone = false)
        advanceUntilIdle()

        assertEquals(VoiceUiState.ExplainingMicrophone, viewModel.state.voice)
        assertTrue(viewModel.state.leavesOnClose)
        assertFalse(speech.isListening)
      }

  @Test
  fun openedToSpeak_closingLeavesUntilTheFormIsShown() =
      runTest(dispatcher) {
        // Type instead: the empty form
        val typing = openedToSpeak()
        typing.onOpened(hasMicrophone = true)
        advanceUntilIdle()
        typing.cancelVoice()
        assertNull(typing.state.voice)
        assertFalse(typing.state.leavesOnClose)
        assertTrue(typing.state.types.isEmpty())
        // Speaking again from the form: closing now goes back to it
        typing.onSpeak(hasMicrophone = true)
        advanceUntilIdle()
        assertFalse(typing.state.leavesOnClose)
        typing.cancelVoice()

        // Done: the form filled from what was said, to check, and nothing saved yet
        val done = openedToSpeak()
        done.onOpened(hasMicrophone = true)
        advanceUntilIdle()
        hear(SpeechEvent.FinalText("I feel sick"))
        done.onDone()
        assertNull(done.state.voice)
        assertFalse(done.state.leavesOnClose)
        assertTrue(done.state.isDrafted)
        assertEquals(listOf(SymptomType.NAUSEA), done.state.types)
        assertTrue(repository.symptoms(uid).isEmpty())
      }

  @Test
  fun notOpenedToSpeak_orOnAPhoneThatCantListen_showsTheForm() =
      runTest(dispatcher) {
        val cases = listOf(true to { viewModel() }, false to { openedToSpeak() })
        for ((available, create) in cases) {
          speech.available = available
          val form = create()
          form.onOpened(hasMicrophone = true)
          advanceUntilIdle()

          assertNull(form.state.voice)
          assertFalse(form.state.leavesOnClose)
          assertFalse(speech.isListening)
        }
      }

  // ----- Voice without a connection -----

  @Test
  fun beforeListening_theDownloadIsOfferedOnlyWhenThePhoneCanDownloadTheLanguage() =
      runTest(dispatcher) {
        // What the phone says about English offline → what Speak shows, and whether it listens
        // with the on-device recognizer (null: it doesn't listen yet)
        val cases =
            listOf(
                Triple(
                    OfflineSpeech.DOWNLOADABLE,
                    VoiceUiState.OfferingOffline(SpeechLanguage.ENGLISH),
                    null,
                ),
                Triple(
                    OfflineSpeech.DOWNLOADING,
                    VoiceUiState.Listening(
                        connection = ConnectionNote.Downloading(SpeechLanguage.ENGLISH)
                    ),
                    false,
                ),
                Triple(OfflineSpeech.READY, VoiceUiState.Listening(), true),
                Triple(
                    OfflineSpeech.ONLINE_ONLY,
                    VoiceUiState.Listening(connection = ConnectionNote.OnlineOnly),
                    false,
                ),
                Triple(OfflineSpeech.UNKNOWN, VoiceUiState.Listening(), false),
            )
        for ((support, expected, onDevice) in cases) {
          speech.offline = support
          val viewModel = listening()

          assertEquals("$support", expected, viewModel.state.voice)
          assertEquals("$support", onDevice != null, speech.isListening)
          if (onDevice != null) assertEquals("$support", onDevice, speech.onDevice.last())
          viewModel.cancelVoice()
          advanceUntilIdle()
        }
        assertEquals(emptyList<SpeechLanguage>(), speech.downloads)
      }

  @Test
  fun acceptingTheOffer_downloadsTheLanguage_andListensSayingItIsDownloading() =
      runTest(dispatcher) {
        speech.offline = OfflineSpeech.DOWNLOADABLE
        val viewModel = listening(viewModel(Locale.FRANCE))
        assertEquals(VoiceUiState.OfferingOffline(SpeechLanguage.FRENCH), viewModel.state.voice)

        viewModel.onDownloadForOffline()
        // The phone is asked again before listening: it now says it downloads
        assertEquals(VoiceUiState.Preparing, viewModel.state.voice)
        speech.offline = OfflineSpeech.DOWNLOADING
        advanceUntilIdle()

        assertEquals(listOf(SpeechLanguage.FRENCH), speech.downloads)
        assertTrue(speech.isListening)
        // The note stays while words come in and after starting over
        hear(SpeechEvent.PartialText("j'ai mal"))
        val downloading = ConnectionNote.Downloading(SpeechLanguage.FRENCH)
        assertEquals(downloading, (viewModel.state.voice as VoiceUiState.Listening).connection)
        viewModel.restartListening()
        advanceUntilIdle()
        assertEquals(VoiceUiState.Listening(connection = downloading), viewModel.state.voice)
        // Not on the phone yet: it listens with the default recognizer, which may go online
        assertEquals(listOf(false, false), speech.onDevice)
      }

  @Test
  fun howVoiceListens_followsWhatThePhoneSaysEachTimeSpeakIsTapped() =
      runTest(dispatcher) {
        speech.offline = OfflineSpeech.DOWNLOADABLE
        val viewModel = listening()
        viewModel.onDownloadForOffline()
        speech.offline = OfflineSpeech.DOWNLOADING
        advanceUntilIdle()
        val downloading = ConnectionNote.Downloading(SpeechLanguage.ENGLISH)
        // The phone's answer on each later Speak → the note shown while listening, and whether it
        // listens on the phone; no answer (a stuck phone, null here) or "can't tell" keeps what was
        // known
        val cases =
            listOf(
                Triple(OfflineSpeech.UNKNOWN, downloading, false),
                Triple(null, downloading, false),
                Triple(OfflineSpeech.READY, null, true),
                Triple(null, null, true),
                Triple(OfflineSpeech.DOWNLOADING, downloading, false),
                Triple(OfflineSpeech.ONLINE_ONLY, ConnectionNote.OnlineOnly, false),
                Triple(OfflineSpeech.DOWNLOADABLE, null, false),
            )
        for ((answer, note, onDevice) in cases) {
          viewModel.cancelVoice()
          speech.offlineHangs = answer == null
          answer?.let { speech.offline = it }
          viewModel.onSpeak(hasMicrophone = true)
          advanceUntilIdle()
          // A phone that could download offers it again; declining listens without the note
          if (viewModel.state.voice is VoiceUiState.OfferingOffline) viewModel.onNotNow()
          advanceUntilIdle()

          assertEquals(
              "$answer",
              note,
              (viewModel.state.voice as VoiceUiState.Listening).connection,
          )
          assertEquals("$answer", onDevice, speech.onDevice.last())
        }
      }

  @Test
  fun whileThePhoneIsAsked_theScreenShowsAtOnce_andDoneWaits() =
      runTest(dispatcher) {
        speech.offlineHangs = true
        val viewModel = viewModel()

        viewModel.onSpeak(hasMicrophone = true)
        assertEquals(VoiceUiState.Preparing, viewModel.state.voice)
        viewModel.onDone()

        assertEquals(0, speech.stops)
        assertEquals(VoiceUiState.Preparing, viewModel.state.voice)
        assertFalse(speech.isListening)
      }

  @Test
  fun savingWhileThePhoneIsAsked_goesBackToTheForm_withoutListening() =
      runTest(dispatcher) {
        speech.offlineHangs = true
        val viewModel = viewModel()
        viewModel.toggleType(SymptomType.PAIN)
        viewModel.onSpeak(hasMicrophone = true)

        viewModel.save()
        advanceUntilIdle()

        assertEquals(SavePhase.SAVED, viewModel.state.save)
        assertNull(viewModel.state.voice)
        assertEquals(emptyList<SpeechLanguage>(), speech.languages)
      }

  @Test
  fun notNow_listensWithoutDownloading() =
      runTest(dispatcher) {
        speech.offline = OfflineSpeech.DOWNLOADABLE
        val viewModel = listening()

        viewModel.onNotNow()
        advanceUntilIdle()

        assertEquals(VoiceUiState.Listening(), viewModel.state.voice)
        assertTrue(speech.isListening)
        assertEquals(emptyList<SpeechLanguage>(), speech.downloads)
      }

  @Test
  fun thePhonesOwnDialog_isWaitedFor_andTheNoteShowsOnlyIfThePatientConfirmed() =
      runTest(dispatcher) {
        // The phone's answer once its dialog closed → the note while listening, and whether it
        // listens on the phone; still downloadable means the patient cancelled in the dialog
        val cases =
            listOf(
                Triple(
                    OfflineSpeech.DOWNLOADING,
                    ConnectionNote.Downloading(SpeechLanguage.ENGLISH),
                    false,
                ),
                Triple(OfflineSpeech.READY, null, true),
                Triple(OfflineSpeech.DOWNLOADABLE, null, false),
            )
        for ((answer, note, onDevice) in cases) {
          speech.offline = OfflineSpeech.DOWNLOADABLE
          val viewModel = listening()
          viewModel.onDownloadForOffline()
          viewModel.onScreenHidden()
          advanceTimeBy(60_000)
          assertEquals("$answer", VoiceUiState.Preparing, viewModel.state.voice)
          assertFalse("$answer", speech.isListening)

          speech.offline = answer
          viewModel.onScreenShown()
          advanceUntilIdle()

          assertEquals("$answer", VoiceUiState.Listening(connection = note), viewModel.state.voice)
          assertEquals("$answer", onDevice, speech.onDevice.last())
          viewModel.cancelVoice()
          advanceUntilIdle()
        }
        assertEquals(List(3) { SpeechLanguage.ENGLISH }, speech.downloads)
      }

  @Test
  fun aPhoneSlowToShowItsDialog_isWaitedFor_beforeAskingItAgain() =
      runTest(dispatcher) {
        speech.offline = OfflineSpeech.DOWNLOADABLE
        val viewModel = listening()
        viewModel.onDownloadForOffline()

        // The dialog only comes up after 2.5 s: the app hasn't asked the phone or listened yet
        advanceTimeBy(2_500)
        assertFalse(speech.isListening)
        viewModel.onScreenHidden()
        advanceTimeBy(60_000)
        assertEquals(VoiceUiState.Preparing, viewModel.state.voice)
        assertFalse(speech.isListening)

        // The patient confirmed: the phone now says it downloads
        speech.offline = OfflineSpeech.DOWNLOADING
        viewModel.onScreenShown()
        advanceUntilIdle()
        assertEquals(
            VoiceUiState.Listening(connection = ConnectionNote.Downloading(SpeechLanguage.ENGLISH)),
            viewModel.state.voice,
        )
      }

  @Test
  fun aCancelledDialog_isNotOfferedAgain_butAPhoneWithoutDialogIs() =
      runTest(dispatcher) {
        speech.offline = OfflineSpeech.DOWNLOADABLE
        // English: the patient cancels the phone's dialog, still downloadable once it closed
        val cancelled = listening()
        cancelled.onDownloadForOffline()
        cancelled.onScreenHidden()
        advanceTimeBy(60_000)
        cancelled.onScreenShown()
        advanceUntilIdle()
        // French: the phone shows no dialog, and hasn't taken the request when asked again
        val noDialog = listening(viewModel(Locale.FRENCH))
        noDialog.onDownloadForOffline()
        advanceUntilIdle()

        // Next symptom: a no, like Not now, for English only
        assertEquals(VoiceUiState.Listening(), listening().state.voice)
        assertEquals(
            VoiceUiState.OfferingOffline(SpeechLanguage.FRENCH),
            listening(viewModel(Locale.FRENCH)).state.voice,
        )
      }

  @Test
  fun leavingWhileThePhonesDialogIsOpen_neverListens() =
      runTest(dispatcher) {
        speech.offline = OfflineSpeech.DOWNLOADABLE
        val viewModel = listening()
        viewModel.onDownloadForOffline()
        viewModel.onScreenHidden()
        advanceTimeBy(60_000)

        viewModel.cancelVoice()
        viewModel.onScreenShown()
        advanceUntilIdle()

        assertNull(viewModel.state.voice)
        assertEquals(emptyList<SpeechLanguage>(), speech.languages)
      }

  @Test
  fun notNow_isNotOfferedAgainInTheNextForms_onlyForThatLanguage() =
      runTest(dispatcher) {
        speech.offline = OfflineSpeech.DOWNLOADABLE
        listening().onNotNow()
        advanceUntilIdle()

        // The next symptom, in the same language: listens at once, without the offer
        val next = listening()
        assertEquals(VoiceUiState.Listening(), next.state.voice)
        assertEquals(emptyList<SpeechLanguage>(), speech.downloads)

        // On a phone switched to French, French is still offered
        val french = listening(viewModel(Locale.FRENCH))
        assertEquals(VoiceUiState.OfferingOffline(SpeechLanguage.FRENCH), french.state.voice)
      }

  @Test
  fun theOfferButtons_doNothingOnceTheOfferIsGone() =
      runTest(dispatcher) {
        val viewModel = listening()
        hear(SpeechEvent.PartialText("I feel sick"))

        viewModel.onDownloadForOffline()
        viewModel.onNotNow()
        advanceUntilIdle()

        assertEquals("I feel sick", (viewModel.state.voice as VoiceUiState.Listening).text)
        assertEquals(emptyList<SpeechLanguage>(), speech.downloads)
        assertEquals(1, speech.languages.size)
      }

  @Test
  fun aPhoneSlowToAnswer_isNotWaitedFor_andASecondTapDoesNotAskAgain() =
      runTest(dispatcher) {
        speech.offlineHangs = true
        val viewModel = viewModel()

        viewModel.onSpeak(hasMicrophone = true)
        viewModel.onSpeak(hasMicrophone = true)
        advanceTimeBy(1_900)
        assertFalse(speech.isListening)
        advanceUntilIdle()

        assertEquals(VoiceUiState.Listening(), viewModel.state.voice)
        assertEquals(1, speech.languages.size)
      }

  @Test
  fun goingBackWhileThePhoneIsAsked_neverStartsListening() =
      runTest(dispatcher) {
        speech.offlineHangs = true
        val viewModel = viewModel()
        viewModel.onSpeak(hasMicrophone = true)

        viewModel.cancelVoice()
        advanceUntilIdle()

        assertNull(viewModel.state.voice)
        assertFalse(speech.isListening)
      }

  @Test
  fun dictating_isIgnoredWhileSaving() =
      runTest(dispatcher) {
        val viewModel = heard("I feel sick 7/10")
        viewModel.toggleType(SymptomType.PAIN)
        viewModel.save()

        // Saving: the form no longer changes
        viewModel.onDone()
        viewModel.onSpeak(hasMicrophone = true)
        assertEquals(listOf(SymptomType.PAIN), viewModel.state.types)
        assertEquals(emptyMap<SymptomType, Int>(), viewModel.state.strengths)
        advanceUntilIdle()
        assertEquals(SavePhase.SAVED, viewModel.state.save)
        assertEquals(1, speech.languages.size)
      }

  @Test
  fun leavingTheForm_stopsListening_andDropsWhatWasSaid() =
      runTest(dispatcher) {
        val store = ViewModelStore()
        val viewModel = listening().also { store.put("form", it) }
        hear(SpeechEvent.PartialText("I feel sick"))
        assertTrue(speech.isListening)

        store.clear()
        advanceUntilIdle()

        assertFalse(speech.isListening)
        assertEquals(emptyList<SymptomEntry>(), repository.symptoms(uid))
        assertEquals(emptyList<SymptomType>(), viewModel.state.types)
      }

  // ----- A caregiver the patient lets edit and delete -----

  /** The signed-in caregiver Sam, editing [entry] in "patient"'s journal. */
  private fun caregiverEditing(
      entry: SymptomEntry = logged,
      symptoms: FakeSymptomRepository = repository,
      patient: FollowedPatient =
          FollowedPatient(
              SYMPTOMS,
              canAdd = setOf(SYMPTOMS),
              canEditAndDelete = setOf(SYMPTOMS),
          ),
      writes: SymptomRepository = symptoms,
      profiles: UserProfileRepository = patient.profiles,
  ): AddSymptomViewModel {
    symptoms.seed("patient", entry)
    return AddSymptomViewModel(
        patient.auth,
        writes,
        clock,
        symptomId = entry.id,
        patientUid = "patient",
        profileRepository = profiles,
        speechRecognizer = speech,
        symptomName = ::listedName,
        notificationRepository = notifications,
        resolveSection = patient.sectionAccess,
    )
  }

  /** Losing edit access during attribution prevents the symptom update. */
  @Test
  fun caregiverEditRevokedWhileReadingNameWritesNothing() =
      runTest(dispatcher) {
        val patient =
            FollowedPatient(
                SYMPTOMS,
                canAdd = setOf(SYMPTOMS),
                canEditAndDelete = setOf(SYMPTOMS),
            )
        val nameRequested = CompletableDeferred<Unit>()
        val releaseName = CompletableDeferred<Unit>()
        val profiles =
            object : UserProfileRepository by patient.profiles {
              override fun observeProfile(uid: String): Flow<UserProfile?> = flow {
                nameRequested.complete(Unit)
                releaseName.await()
                emit(UserProfile(uid, Role.CAREGIVER, firstName = "Sam"))
              }
            }
        val vm = caregiverEditing(patient = patient, profiles = profiles)
        advanceUntilIdle()
        vm.onNotesChange("Unsaved notes")
        vm.save()
        advanceUntilIdle()
        assertTrue(nameRequested.isCompleted)

        patient.shares(SYMPTOMS, canAdd = setOf(SYMPTOMS))
        advanceUntilIdle()
        assertTrue(vm.state.isEditUnavailable)
        releaseName.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf(logged), repository.symptoms("patient"))
      }

  /** A suspended save cannot restore its success or error after membership is removed. */
  @Test
  fun caregiverSaveResultAfterRemovalIsIgnored() =
      runTest(dispatcher) {
        for (fail in listOf(false, true)) {
          val patient =
              FollowedPatient(
                  SYMPTOMS,
                  canAdd = setOf(SYMPTOMS),
                  canEditAndDelete = setOf(SYMPTOMS),
              )
          val release = CompletableDeferred<Unit>()
          val started = CompletableDeferred<Unit>()
          val writes =
              object : SymptomRepository by repository {
                override suspend fun updateSymptom(uid: String, entry: SymptomEntry) {
                  started.complete(Unit)
                  release.await()
                  if (fail) throw IOException("Write failed")
                }
              }
          val vm = caregiverEditing(patient = patient, writes = writes)
          advanceUntilIdle()
          vm.onStrengthChange(6)
          vm.save()
          advanceUntilIdle()
          assertTrue(started.isCompleted)

          patient.removesTheCaregiver()
          advanceUntilIdle()
          release.complete(Unit)
          advanceUntilIdle()
          assertTrue(vm.state.types.isEmpty())
          assertEquals(SavePhase.EDITING, vm.state.save)
          assertNull(vm.state.error)
        }
      }

  /** A failed caregiver read can be retried, including when the record no longer exists. */
  @Test
  fun caregiverRetryAfterReadFailure() =
      runTest(dispatcher) {
        repository.observeError = IOException("Read failed")
        val viewModel = caregiverEditing()
        advanceUntilIdle()
        assertTrue(viewModel.state.hasLoadError)

        repository.observeError = null
        repository.deleteSymptom("patient", logged.id)
        viewModel.load()
        advanceUntilIdle()
        assertTrue(viewModel.state.isNotFound)
        assertTrue(viewModel.state.types.isEmpty())

        repository.seed("patient", logged)
        advanceUntilIdle()
        assertEquals(logged.types, viewModel.state.types)
      }

  /** A revoked edit grant clears the draft, and regrant loads the saved entry. */
  @Test
  fun caregiverEditRevocationShowsAccessFeedbackAndRegrantReloads() =
      runTest(dispatcher) {
        val patient =
            FollowedPatient(
                SYMPTOMS,
                canAdd = setOf(SYMPTOMS),
                canEditAndDelete = setOf(SYMPTOMS),
            )
        val vm = caregiverEditing(patient = patient)
        advanceUntilIdle()
        vm.onNotesChange("Unsaved notes")

        patient.shares(SYMPTOMS, canAdd = setOf(SYMPTOMS))
        advanceUntilIdle()
        assertTrue(vm.state.isEditUnavailable)
        assertFalse(vm.state.isNotFound)
        assertTrue(vm.state.notes.isEmpty())
        assertFalse(vm.state.canSave)
        vm.save()
        advanceUntilIdle()
        assertEquals(listOf(logged), repository.symptoms("patient"))

        patient.shares(SYMPTOMS, canAdd = setOf(SYMPTOMS), canEditAndDelete = setOf(SYMPTOMS))
        advanceUntilIdle()
        assertTrue(vm.state.isFormShown)
        assertFalse(vm.state.isEditUnavailable)
        assertEquals(logged.notes.orEmpty(), vm.state.notes)
      }

  /** Signing out while a caregiver draft is open clears the patient's details. */
  @Test
  fun caregiverSignOutClearsOpenDraft() =
      runTest(dispatcher) {
        val patient =
            FollowedPatient(
                SYMPTOMS,
                canAdd = setOf(SYMPTOMS),
                canEditAndDelete = setOf(SYMPTOMS),
            )
        val viewModel = caregiverEditing(patient = patient)
        advanceUntilIdle()
        viewModel.onStrengthChange(6)

        patient.auth.signOut()
        advanceUntilIdle()
        assertTrue(viewModel.state.hasLoadError)
        assertTrue(viewModel.state.types.isEmpty())
      }

  /** Removing membership clears the open symptom draft and prevents an update. */
  @Test
  fun caregiverMembershipRemovalClearsOpenDraft() =
      runTest(dispatcher) {
        val patient =
            FollowedPatient(
                SYMPTOMS,
                canAdd = setOf(SYMPTOMS),
                canEditAndDelete = setOf(SYMPTOMS),
            )
        val viewModel = caregiverEditing(patient = patient)
        advanceUntilIdle()
        viewModel.onStrengthChange(6)

        patient.removesTheCaregiver()
        advanceUntilIdle()
        assertTrue(viewModel.state.types.isEmpty())
        assertTrue(viewModel.state.isEditUnavailable)
        assertFalse(viewModel.state.isNotFound)
        viewModel.save()
        advanceUntilIdle()
        assertEquals(listOf(logged), repository.symptoms("patient"))
      }

  @Test
  fun caregiver_editsThePatientsSymptom_signedAsEditor_keepingWhoAddedIt() =
      runTest(dispatcher) {
        val viewModel = caregiverEditing(logged.copy(addedBy = "bob", addedByName = "Bob"))
        advanceUntilIdle()
        assertEquals(logged.types, viewModel.state.types)

        viewModel.onStrengthChange(6)
        viewModel.save()
        advanceUntilIdle()

        assertEquals(SavePhase.SAVED, viewModel.state.save)
        assertTrue(repository.symptoms(uid).isEmpty())
        val saved = repository.symptoms("patient").single()
        assertEquals(mapOf(SymptomType.FATIGUE to 6), saved.strengths)
        assertEquals("caregiver", saved.editedBy)
        assertEquals("Sam", saved.editedByName)
        assertEquals("bob", saved.addedBy)
        assertEquals("Bob", saved.addedByName)
      }

  @Test
  fun caregiver_editingThePatientsSymptom_notifiesNobody() =
      runTest(dispatcher) {
        val viewModel = caregiverEditing()
        advanceUntilIdle()

        viewModel.onStrengthChange(6)
        viewModel.save()
        advanceUntilIdle()

        assertEquals(SavePhase.SAVED, viewModel.state.save)
        assertEquals(0, notifications.notifyCalls)
      }

  @Test
  fun patientEdit_removesTheCaregiversName() =
      runTest(dispatcher) {
        val viewModel = editing(logged.copy(editedBy = "bob", editedByName = "Bob"))
        advanceUntilIdle()

        viewModel.onStrengthChange(2)
        viewModel.save()
        advanceUntilIdle()

        val saved = repository.symptoms(uid).single()
        assertEquals(mapOf(SymptomType.FATIGUE to 2), saved.strengths)
        assertNull(saved.editedBy)
        assertNull(saved.editedByName)
      }

  /** Access taken away before an offline edit synchronizes: the server undoes it, and says so. */
  @Test
  fun caregiverEditRejectedByTheServer_isUndoneAndReported() =
      runTest(dispatcher) {
        val rejectedWrites = RejectedWrites()
        val symptoms = FakeSymptomRepository(clock = { current }, rejectedWrites = rejectedWrites)
        symptoms.serverRejectsWrites = true
        val viewModel = caregiverEditing(symptoms = symptoms)
        advanceUntilIdle()

        viewModel.onStrengthChange(6)
        viewModel.save()
        advanceUntilIdle()
        // Saved on the phone before the server answers, as offline: the strength is written
        assertEquals(SavePhase.SAVED, viewModel.state.save)
        assertEquals(
            mapOf(SymptomType.FATIGUE to 6),
            symptoms.symptoms("patient").single().strengths,
        )
        symptoms.rejectPendingWrites()

        assertEquals(listOf(logged), symptoms.symptoms("patient"))
        assertEquals(1, rejectedWrites.unseen.value)
      }

  /**
   * The patient and the caregiver edit the same symptom: the form saves the whole entry it showed,
   * so the last save wins, as with the patient's own edits on two phones. Merging field by field
   * would need the server, which an offline save can't wait for.
   */
  @Test
  fun bothEditTheSameSymptom_theLastSaveWins() =
      runTest(dispatcher) {
        val viewModel = caregiverEditing()
        advanceUntilIdle()

        // The patient changes the intensity after the caregiver opened the form
        repository.updateSymptom("patient", logged.copy(intensity = 8))
        viewModel.onNotesChange("Slept badly")
        viewModel.save()
        advanceUntilIdle()

        val saved = repository.symptoms("patient").single()
        assertEquals("Slept badly", saved.notes)
        assertEquals(logged.intensity, saved.intensity)
        assertEquals("caregiver", saved.editedBy)
      }

  /** The patient deletes the symptom while the caregiver edits it: the save can't bring it back. */
  @Test
  fun symptomDeletedWhileTheCaregiverEditsIt_staysDeleted_andTheRejectionIsReported() =
      runTest(dispatcher) {
        val rejectedWrites = RejectedWrites()
        val symptoms = FakeSymptomRepository(clock = { current }, rejectedWrites = rejectedWrites)
        val viewModel = caregiverEditing(symptoms = symptoms)
        advanceUntilIdle()
        symptoms.deleteSymptom("patient", logged.id)

        // Saved on the phone, then refused by the server, which no longer has the symptom
        symptoms.serverRejectsWrites = true
        viewModel.onStrengthChange(6)
        viewModel.save()
        advanceUntilIdle()
        assertEquals(SavePhase.SAVED, viewModel.state.save)
        symptoms.rejectPendingWrites()

        assertTrue(symptoms.symptoms("patient").isEmpty())
        assertEquals(1, rejectedWrites.unseen.value)
      }
}
