// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.domain.carecircle.FollowedPatient
import com.github.se.oncompanion.domain.carecircle.followedPatientAccess
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CareCircleMember
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.carecircle.FakeCareCircleRepository
import com.github.se.oncompanion.model.symptom.FakeSymptomRepository
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomRepositoryProvider
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.ui.VirtualClock
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowLooper

// Robolectric provides the main dispatcher used by viewModelScope
/** Tests of [SymptomJournalViewModel]. */
@RunWith(AndroidJUnit4::class)
class SymptomJournalViewModelTest {

  /** The time the ViewModel sees; starts on Monday 5 October 2026, 12:00 in UTC. */
  private var current: Clock = Clock.fixed(Instant.parse("2026-10-05T12:00:00Z"), ZoneOffset.UTC)

  /** Follows [current], so a test can move the time after creating the ViewModel. */
  private val clock =
      object : Clock() {
        override fun getZone(): ZoneId = current.zone

        override fun withZone(zone: ZoneId): Clock = current.withZone(zone)

        override fun instant(): Instant = current.instant()
      }

  /** Uses the same time as the ViewModel, as it rejects symptoms dated after it. */
  private val repository = FakeSymptomRepository(clock = { current.instant() })

  /** The IDs of each day of [state], by date. */
  private fun idsByDay(state: SymptomJournalUiState) =
      state.days.map { day -> day.date to day.entries.map { it.entry.id } }

  private fun entry(id: String, occurredAt: String) =
      SymptomEntry(
          id = id,
          types = listOf(SymptomType.FATIGUE),
          intensity = 5,
          occurredAt = Instant.parse(occurredAt),
      )

  private fun signedIn(uid: String = "alice") =
      FakeAuthRepository(onSignIn = { AuthUser(uid = uid) }).also {
        runBlocking { it.signInWithGoogle("token") }
      }

  /** The signed-in patient's care circle. */
  private val circle = FakeCareCircleRepository()

  private fun viewModel(auth: AuthRepository = signedIn()) =
      SymptomJournalViewModel(auth, repository, clock, careCircleRepository = circle)

  /** Who the only entry of the journal shows as having added it. */
  private fun SymptomJournalViewModel.shownAddedBy(): String? {
    ShadowLooper.idleMainLooper()
    return uiState.value.days.single().entries.single().addedByName
  }

  @Test
  fun emptyJournal_isLoadedWithoutError() {
    val state = viewModel().uiState.value

    assertEquals(emptyList<JournalDay>(), state.days)
    assertEquals(LocalDate.of(2026, 10, 5), state.today)
    assertFalse(state.isLoading)
    assertFalse(state.hasError)
    assertTrue(state.canOpenSummary)
  }

  @Test
  fun entries_areTheSignedInUsersOnes_groupedByDay_newestFirst() {
    repository.seed(
        "alice",
        entry("monMorning", "2026-10-05T08:00:00Z"),
        entry("sunEvening", "2026-10-04T21:30:00Z"),
        entry("monNoon", "2026-10-05T12:00:00Z"),
        entry("thu", "2026-10-01T09:05:00Z"),
        entry("sunMorning", "2026-10-04T07:00:00Z"),
    )
    repository.seed("bob", entry("bob", "2026-10-05T10:00:00Z"))

    assertEquals(
        listOf(
            LocalDate.of(2026, 10, 5) to listOf("monNoon", "monMorning"),
            LocalDate.of(2026, 10, 4) to listOf("sunEvening", "sunMorning"),
            LocalDate.of(2026, 10, 1) to listOf("thu"),
        ),
        idsByDay(viewModel().uiState.value),
    )
  }

  @Test
  fun deletedEntry_disappearsFromTheJournal() {
    repository.seed(
        "alice",
        entry("kept", "2026-10-05T08:00:00Z"),
        entry("deleted", "2026-10-04T21:30:00Z"),
    )
    val vm = viewModel()

    runBlocking { repository.deleteSymptom("alice", "deleted") }
    ShadowLooper.idleMainLooper()

    assertEquals(listOf(LocalDate.of(2026, 10, 5) to listOf("kept")), idsByDay(vm.uiState.value))
  }

  @Test
  fun eachEntry_hasItsLocalTime() {
    val entry = entry("s1", "2026-10-04T21:30:00Z")
    repository.seed("alice", entry)

    val day = viewModel().uiState.value.days.single()

    assertEquals(
        JournalDay(LocalDate.of(2026, 10, 4), listOf(JournalEntry(entry, LocalTime.of(21, 30)))),
        day,
    )
  }

  @Test
  fun days_areCountedInTheClocksTimeZone() {
    // 23:30 UTC on Sunday is already Monday 01:30 in Zurich (summer time)
    current = Clock.fixed(Instant.parse("2026-10-05T12:00:00Z"), ZoneId.of("Europe/Zurich"))
    repository.seed("alice", entry("late", "2026-10-04T23:30:00Z"))

    val day = viewModel().uiState.value.days.single()

    assertEquals(LocalDate.of(2026, 10, 5), day.date)
    assertEquals(LocalTime.of(1, 30), day.entries.single().time)
  }

  /**
   * Runs [test] with `viewModelScope` on the test's virtual time, so the date alarm, which runs
   * there, can be fast-forwarded.
   */
  @OptIn(ExperimentalCoroutinesApi::class)
  private fun runTestOnVirtualMain(test: suspend TestScope.() -> Unit) = runTest {
    Dispatchers.setMain(StandardTestDispatcher(testScheduler))
    try {
      test()
    } finally {
      Dispatchers.resetMain()
    }
  }

  @Test
  fun followToday_refreshesTheDateRightAway() = runTestOnVirtualMain {
    val vm = viewModel()

    // The date changed while the journal was in the background
    current = Clock.fixed(Instant.parse("2026-10-06T00:05:00Z"), ZoneOffset.UTC)
    val following = vm.followToday()
    runCurrent()

    assertEquals(LocalDate.of(2026, 10, 6), vm.uiState.value.today)
    following.cancel()
  }

  @Test
  fun followToday_movesToTheNewDayAtMidnight() = runTestOnVirtualMain {
    val clock = VirtualClock(testScheduler, Instant.parse("2026-10-05T23:59:00Z"), ZoneOffset.UTC)
    repository.seed("alice", entry("evening", "2026-10-05T20:00:00Z"))
    val vm = SymptomJournalViewModel(signedIn(), repository, clock)
    val following = vm.followToday()
    runCurrent()
    assertEquals(LocalDate.of(2026, 10, 5), vm.uiState.value.today)

    advanceTimeBy(1.minutes)
    runCurrent()

    // The entry stays on its day, which is now "Yesterday"
    assertEquals(LocalDate.of(2026, 10, 6), vm.uiState.value.today)
    assertEquals(LocalDate.of(2026, 10, 5), vm.uiState.value.days.single().date)
    following.cancel()
  }

  @Test
  fun newEntry_appearsAtTheTop() = runBlocking {
    repository.seed("alice", entry("old", "2026-10-01T08:00:00Z"))
    val vm = viewModel()

    val id = repository.addSymptom("alice", entry("", "2026-10-05T08:00:00Z"))
    ShadowLooper.idleMainLooper()

    assertEquals(
        listOf(
            LocalDate.of(2026, 10, 5) to listOf(id),
            LocalDate.of(2026, 10, 1) to listOf("old"),
        ),
        idsByDay(vm.uiState.value),
    )
  }

  @Test
  fun loadError_showsTheError_andThePatientCanStillAdd() {
    repository.observeError = IllegalStateException("no cache")

    val state = viewModel().uiState.value

    assertTrue(state.hasError)
    assertFalse(state.isLoading)
    assertTrue(state.canAdd)
  }

  @Test
  fun retryAfterError_loadsTheJournal() {
    repository.observeError = IllegalStateException("no cache")
    repository.seed("alice", entry("s1", "2026-10-05T08:00:00Z"))
    val vm = viewModel()

    repository.observeError = null
    vm.load()

    assertFalse(vm.uiState.value.hasError)
    assertEquals(listOf(LocalDate.of(2026, 10, 5) to listOf("s1")), idsByDay(vm.uiState.value))
  }

  @Test
  fun signedOut_showsAnError() {
    val state = viewModel(FakeAuthRepository()).uiState.value

    assertTrue(state.hasError)
    assertFalse(state.isLoading)
  }

  @Test
  fun defaultRepositories_canBeCreatedWithoutFirebase() {
    // Like the app's NavHost does: without Firebase, the journal shows the error state
    assertTrue(SymptomJournalViewModel().uiState.value.hasError)
  }

  @Test
  fun defaultRepositories_areTheOnesOfTheProviders() {
    val auth = AuthRepositoryProvider.repository
    val symptoms = SymptomRepositoryProvider.repository
    try {
      AuthRepositoryProvider.repository = signedIn()
      SymptomRepositoryProvider.repository = repository
      repository.seed("alice", entry("monNoon", "2026-10-05T12:00:00Z"))

      // Only the clock is passed: the repositories come from the providers
      val state = SymptomJournalViewModel(clock = clock).uiState.value

      assertEquals(listOf(LocalDate.of(2026, 10, 5) to listOf("monNoon")), idsByDay(state))
    } finally {
      AuthRepositoryProvider.repository = auth
      SymptomRepositoryProvider.repository = symptoms
    }
  }

  // ----- Caregiver mode -----

  private fun caregiverViewModel(vararg shared: CarePermission) =
      SymptomJournalViewModel(
          signedIn("caregiver"),
          repository,
          clock,
          patientUid = "patient",
          resolveSection = followedPatientAccess(*shared),
      )

  @Test
  fun caregiver_symptomsShared_showsThePatientsJournal_withoutAdding() {
    repository.seed("patient", entry("p1", clock.instant().toString()))
    repository.seed("caregiver", entry("own", clock.instant().toString()))

    val state = caregiverViewModel(CarePermission.SYMPTOMS).uiState.value

    assertEquals(listOf("p1"), state.days.flatMap { day -> day.entries.map { it.entry.id } })
    assertFalse(state.canAdd)
    assertFalse(state.isNotShared)
    // The summary is the patient's, to show their doctor
    assertFalse(state.canOpenSummary)
  }

  @Test
  fun caregiver_symptomsNotShared_isNotShared_withNoEntries() {
    repository.seed("patient", entry("p1", clock.instant().toString()))

    val state = caregiverViewModel(CarePermission.PLANNING).uiState.value

    assertTrue(state.isNotShared)
    assertTrue(state.days.isEmpty())
    assertFalse(state.isLoading)
    assertFalse(state.hasError)
    assertFalse(state.canAdd)
  }

  private fun caregiverViewModel(patient: FollowedPatient) =
      SymptomJournalViewModel(
          patient.auth,
          repository,
          clock,
          patientUid = "patient",
          resolveSection = patient.sectionAccess,
      )

  @Test
  fun caregiver_neverGetsTheAddButton_whateverTheAccess() {
    // Each way a caregiver can be without the patient's symptoms, and what the journal shows
    val cases =
        listOf<Pair<String, (FollowedPatient) -> Unit>>(
            "not confirmed yet" to { it.isUnconfirmed() },
            "removed from the circle" to { it.removesTheCaregiver() },
            "symptoms not shared" to { it.shares(CarePermission.PLANNING) },
            "circle unreadable" to { it.circle.observeError = IllegalStateException("offline") },
        )
    for ((case, setUp) in cases) {
      val patient = FollowedPatient(CarePermission.SYMPTOMS).also(setUp)

      assertFalse(case, caregiverViewModel(patient).uiState.value.canAdd)
    }
  }

  @Test
  fun caregiver_readRefusedBeforeTheAccessChange_stillEndsOnNotShared() {
    // The patient stops sharing: the server refuses the open read before the access change
    // arrives. The journal must not stay on the error
    val patient = FollowedPatient(CarePermission.SYMPTOMS)
    repository.observeError = IllegalStateException("PERMISSION_DENIED")
    val vm = caregiverViewModel(patient)
    ShadowLooper.idleMainLooper()
    assertTrue(vm.uiState.value.hasError)

    patient.shares(CarePermission.PLANNING)
    ShadowLooper.idleMainLooper()

    assertFalse(vm.uiState.value.hasError)
    assertTrue(vm.uiState.value.isNotShared)
  }

  @Test
  fun caregiver_noAccessThenNotShared_saysNotShared_insteadOfTheError() {
    val patient = FollowedPatient().apply { removesTheCaregiver() }
    val vm = caregiverViewModel(patient)
    assertTrue(vm.uiState.value.hasError)

    // The patient adds the caregiver back, without their symptoms
    patient.shares(CarePermission.PLANNING)
    ShadowLooper.idleMainLooper()

    assertFalse(vm.uiState.value.hasError)
    assertTrue(vm.uiState.value.isNotShared)
  }

  @Test
  fun caregiver_notSharedThenRemoved_showsTheError_only() {
    val patient = FollowedPatient(CarePermission.PLANNING)
    val vm = caregiverViewModel(patient)
    assertTrue(vm.uiState.value.isNotShared)

    patient.removesTheCaregiver()
    ShadowLooper.idleMainLooper()

    assertTrue(vm.uiState.value.hasError)
    assertFalse(vm.uiState.value.isNotShared)
  }

  @Test
  fun caregiver_allowedToAdd_getsTheAddButton() {
    val state =
        SymptomJournalViewModel(
                signedIn("caregiver"),
                repository,
                clock,
                patientUid = "patient",
                resolveSection =
                    followedPatientAccess(
                        CarePermission.SYMPTOMS,
                        canAdd = setOf(CarePermission.SYMPTOMS),
                    ),
            )
            .uiState
            .value

    assertTrue(state.canAdd)
  }

  // ----- Who added an entry -----

  /** Added by "bob", whose own profile says "Bob". */
  private val addedByBob =
      entry("s1", "2026-10-05T08:00:00Z").copy(addedBy = "bob", addedByName = "Bob")

  private fun inAlicesCircle(firstName: String) =
      circle.setMembers("alice", listOf(CareCircleMember(uid = "bob", firstName = firstName)))

  @Test
  fun patient_seesTheNameTheyGaveTheMember_untilTheyAreRemoved() {
    repository.seed("alice", addedByBob)
    inAlicesCircle("Robert")
    val vm = viewModel()

    assertEquals("Robert", vm.shownAddedBy())
    // Renamed in the circle
    inAlicesCircle("Rob")
    assertEquals("Rob", vm.shownAddedBy())
    // Removed from the circle: the name stored with the entry
    circle.setMembers("alice", emptyList())
    assertEquals("Bob", vm.shownAddedBy())
  }

  @Test
  fun patient_circleUnreadableOrSilent_stillSeesTheEntry_withTheStoredName() {
    repository.seed("alice", addedByBob)
    // The circle fails, or never answers (offline, never read on this device)
    val cases =
        listOf<Pair<String, () -> Unit>>(
            "unreadable" to { circle.observeError = IllegalStateException("denied") },
            "silent" to { circle.membersNeverAnswer = true },
        )
    for ((name, breakCircle) in cases) {
      circle.observeError = null
      circle.membersNeverAnswer = false
      breakCircle()

      val vm = viewModel()

      assertEquals(name, "Bob", vm.shownAddedBy())
      assertFalse(name, vm.uiState.value.hasError)
    }
  }

  @Test
  fun caregiver_seesTheStoredName_neverWhatThePatientCallsThem() {
    val patient = FollowedPatient(CarePermission.SYMPTOMS)
    // The patient calls the caregiver "Sam" in their circle; the entry stored "Bob"
    repository.seed("patient", addedByBob.copy(addedBy = "caregiver"))

    val vm =
        SymptomJournalViewModel(
            patient.auth,
            repository,
            clock,
            patientUid = "patient",
            resolveSection = patient.sectionAccess,
            careCircleRepository = patient.circle,
        )

    assertEquals("Bob", vm.shownAddedBy())
  }

  @Test
  fun caregiver_readFails_losesTheAddButton() {
    repository.observeError = IllegalStateException("denied")

    val vm =
        SymptomJournalViewModel(
            signedIn("caregiver"),
            repository,
            clock,
            patientUid = "patient",
            resolveSection =
                followedPatientAccess(
                    CarePermission.SYMPTOMS,
                    canAdd = setOf(CarePermission.SYMPTOMS),
                ),
        )
    ShadowLooper.idleMainLooper()

    assertTrue(vm.uiState.value.hasError)
    assertFalse(vm.uiState.value.canAdd)
  }
}
