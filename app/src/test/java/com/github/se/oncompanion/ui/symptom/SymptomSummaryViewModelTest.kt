// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.symptom

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.domain.symptom.SummaryPeriod
import com.github.se.oncompanion.model.appointment.Appointment
import com.github.se.oncompanion.model.appointment.AppointmentType
import com.github.se.oncompanion.model.appointment.FakeAppointmentRepository
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CareCircleMember
import com.github.se.oncompanion.model.carecircle.FakeCareCircleRepository
import com.github.se.oncompanion.model.symptom.FakeSymptomRepository
import com.github.se.oncompanion.model.symptom.SymptomEntry
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.model.user.FakeUserProfileRepository
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.model.user.UserProfile
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowLooper

// Robolectric provides the main dispatcher used by viewModelScope
/** Tests of [SymptomSummaryViewModel]. */
@RunWith(AndroidJUnit4::class)
class SymptomSummaryViewModelTest {

  private val zurich = ZoneId.of("Europe/Zurich")

  /** Saturday 7 November 2026, 09:00 in Zurich. */
  private val now = Instant.parse("2026-11-07T08:00:00Z")
  private val clock = Clock.fixed(now, zurich)

  private val symptoms = FakeSymptomRepository(clock = { now })
  private val appointments = FakeAppointmentRepository()
  private val circle = FakeCareCircleRepository()
  private val profiles = FakeUserProfileRepository()

  private val blood =
      Appointment(
          id = "blood",
          title = "Blood test",
          scheduledAt = Instant.parse("2026-10-12T08:00:00Z"),
          type = AppointmentType.OTHER,
      )

  private fun entry(id: String, occurredAt: String) =
      SymptomEntry(
          id = id,
          types = listOf(SymptomType.FATIGUE),
          occurredAt = Instant.parse(occurredAt),
      )

  private fun signedIn(user: AuthUser = AuthUser(uid = "alice")) =
      FakeAuthRepository(onSignIn = { user }).also { runBlocking { it.signInWithGoogle("token") } }

  private fun viewModel(appointmentId: String? = null, auth: AuthRepository = signedIn()) =
      SymptomSummaryViewModel(
          appointmentId = appointmentId,
          authRepository = auth,
          symptomRepository = symptoms,
          appointmentRepository = appointments,
          clock = clock,
          careCircleRepository = circle,
          profileRepository = profiles,
      )

  private fun SymptomSummaryViewModel.state(): SymptomSummaryUiState {
    ShadowLooper.idleMainLooper()
    return uiState.value
  }

  private fun SymptomSummaryViewModel.shown() = state() as SymptomSummaryUiState.Shown

  @Test
  fun summary_isSinceTheLastAppointment_withTheEntriesByDay_inTheClocksTimeZone() {
    appointments.seed("alice", blood)
    // 23:30 UTC on Friday is already Saturday 00:30 in Zurich
    val late = entry("late", "2026-11-06T23:30:00Z")
    val morning = entry("morning", "2026-11-06T08:00:00Z")
    symptoms.seed("alice", late, morning, entry("before", "2026-10-01T08:00:00Z"))
    symptoms.seed("bob", entry("bob's", "2026-11-06T09:00:00Z"))

    val state = viewModel().shown()

    assertEquals(blood, state.summary.range.previousAppointment)
    assertEquals(LocalDate.of(2026, 11, 7), state.today)
    assertEquals(
        listOf(
            JournalDay(
                LocalDate.of(2026, 11, 6),
                listOf(JournalEntry(morning, LocalTime.of(9, 0))),
            ),
            JournalDay(LocalDate.of(2026, 11, 7), listOf(JournalEntry(late, LocalTime.of(0, 30)))),
        ),
        state.days,
    )
  }

  @Test
  fun summaryForAnAppointment_showsIt_inThePhonesTimeZone() {
    val checkUp =
        Appointment(
            id = "check-up",
            title = "Oncology check-up",
            scheduledAt = Instant.parse("2026-11-07T08:30:00Z"),
            type = AppointmentType.CONSULTATION,
            location = "HUG",
        )
    appointments.seed("alice", blood, checkUp)

    assertEquals(
        SummaryAppointment("Oncology check-up", LocalDateTime.of(2026, 11, 7, 9, 30), "HUG"),
        viewModel("check-up").shown().appointment,
    )
    assertNull(viewModel().shown().appointment)
  }

  @Test
  fun choosingAPeriod_updatesTheSummaryRightAway() {
    appointments.seed("alice", blood)
    symptoms.seed(
        "alice",
        entry("week", "2026-11-05T08:00:00Z"),
        entry("month", "2026-10-20T08:00:00Z"),
    )
    val vm = viewModel()

    vm.choose(SummaryPeriod.LastSevenDays)

    val summary = vm.shown().summary
    assertEquals(SummaryPeriod.LastSevenDays, summary.range.period)
    assertEquals(listOf("week"), summary.entries.map { it.id })
  }

  @Test
  fun chosenDates_showTheSummaryFromTheStartToTheEndDay() {
    val vm = viewModel()

    vm.chooseDates(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 3))

    assertEquals(
        SummaryPeriod.Dates(LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 3)),
        vm.shown().summary.range.period,
    )
  }

  @Test
  fun aCaregiversEntry_saysWhoAddedIt_withTheNameThePatientGaveThem() {
    circle.setMembers("alice", listOf(CareCircleMember(uid = "bob", firstName = "Robert")))
    symptoms.seed(
        "alice",
        entry("bob's", "2026-11-05T08:00:00Z").copy(addedBy = "bob", addedByName = "Bob"),
        entry("sam's", "2026-11-06T08:00:00Z").copy(addedBy = "sam", addedByName = "Sam"),
    )

    val state = viewModel().shown()

    assertEquals(
        listOf("Robert", "Sam"),
        state.days.flatMap { day -> day.entries.map { it.addedByName } },
    )
  }

  @Test
  fun loggedBy_isThePatientsProfileName_thenEachCaregiverInTheOrderOfTheirFirstEntry() {
    profiles.seed(UserProfile(uid = "alice", role = Role.PATIENT, firstName = "Alex"))
    symptoms.seed(
        "alice",
        entry("sam's", "2026-11-03T08:00:00Z").copy(addedBy = "sam", addedByName = "Sam"),
        entry("own", "2026-11-04T08:00:00Z"),
        entry("marc's", "2026-11-05T08:00:00Z").copy(addedBy = "marc", addedByName = "Marc"),
        entry("sam's again", "2026-11-06T08:00:00Z").copy(addedBy = "sam", addedByName = "Sam"),
    )

    assertEquals(listOf("Alex", "Sam", "Marc"), viewModel().shown().loggedBy)
  }

  @Test
  fun loggedBy_leavesThePatientOut_whenOnlyCaregiversLoggedEntries() {
    profiles.seed(UserProfile(uid = "alice", role = Role.PATIENT, firstName = "Alex"))
    symptoms.seed(
        "alice",
        entry("marc's", "2026-11-05T08:00:00Z").copy(addedBy = "marc", addedByName = "Marc"),
    )

    val shown = viewModel().shown()
    assertEquals(listOf("Marc"), shown.loggedBy)
    // The PDF still says whose record it is
    assertEquals("Alex", shown.patientName)
  }

  @Test
  fun loggedBy_listsEachPersonOnce_byUidRatherThanName() {
    profiles.seed(UserProfile(uid = "alice", role = Role.PATIENT, firstName = "Alex"))
    symptoms.seed(
        "alice",
        entry("own", "2026-11-02T08:00:00Z"),
        // Two caregivers with the same name, and one with the patient's name
        entry("marc's", "2026-11-03T08:00:00Z").copy(addedBy = "marc", addedByName = "Marc"),
        entry("marco's", "2026-11-04T08:00:00Z").copy(addedBy = "marco", addedByName = "Marc"),
        entry("alexis's", "2026-11-05T08:00:00Z").copy(addedBy = "alexis", addedByName = "Alex"),
        // A removed caregiver whose name changed between their entries
        entry("sam's", "2026-11-06T08:00:00Z").copy(addedBy = "sam", addedByName = "Sam"),
        entry("samuel's", "2026-11-07T08:00:00Z").copy(addedBy = "sam", addedByName = "Samuel"),
    )

    assertEquals(listOf("Alex", "Marc", "Marc", "Alex", "Sam"), viewModel().shown().loggedBy)
  }

  @Test
  fun loggedBy_usesTheAccountsName_withoutAProfileName_orWhenTheProfileCantBeRead() {
    symptoms.seed("alice", entry("own", "2026-11-05T08:00:00Z"))
    val alex = signedIn(AuthUser(uid = "alice", displayName = "Alex Martin"))

    // No profile yet, then a profile that can't be read: the summary still shows, with the
    // account's first name
    assertEquals(listOf("Alex"), viewModel(auth = alex).shown().loggedBy)
    profiles.getProfileError = IllegalStateException("no cache")
    assertEquals(listOf("Alex"), viewModel(auth = alex).shown().loggedBy)
    // Without any name, the patient is left out rather than named wrongly
    assertEquals(emptyList<String>(), viewModel().shown().loggedBy)
  }

  @Test
  fun loggedBy_followsAProfileNameChange() {
    profiles.seed(UserProfile(uid = "alice", role = Role.PATIENT, firstName = "Alex"))
    symptoms.seed("alice", entry("own", "2026-11-05T08:00:00Z"))
    val vm = viewModel()
    assertEquals(listOf("Alex"), vm.shown().loggedBy)

    profiles.seed(UserProfile(uid = "alice", role = Role.PATIENT, firstName = "Alexandra"))

    assertEquals(listOf("Alexandra"), vm.shown().loggedBy)
  }

  @Test
  fun aReadFailure_showsAnError_untilARetryReadsTheSymptoms() {
    symptoms.seed("alice", entry("week", "2026-11-05T08:00:00Z"))
    symptoms.observeError = IllegalStateException("no cache")
    val vm = viewModel()
    assertEquals(SymptomSummaryUiState.Error, vm.state())

    symptoms.observeError = null
    vm.load()

    assertEquals(listOf("week"), vm.shown().summary.entries.map { it.id })
  }

  @Test
  fun signedOut_showsAnError() {
    assertEquals(SymptomSummaryUiState.Error, viewModel(auth = FakeAuthRepository()).state())
  }
}
