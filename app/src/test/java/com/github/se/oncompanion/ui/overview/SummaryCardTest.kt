// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.overview

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.domain.carecircle.FollowedPatient
import com.github.se.oncompanion.domain.planning.followedPlanning
import com.github.se.oncompanion.domain.planning.ownPlanning
import com.github.se.oncompanion.model.auth.AuthRepository
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.medication.FakeTakenDosesRepository
import com.github.se.oncompanion.model.planning.FakePlanningRepository
import com.github.se.oncompanion.model.planning.PlanningItem
import com.github.se.oncompanion.model.planning.PlanningSource
import com.github.se.oncompanion.model.planning.PlanningTiming
import com.github.se.oncompanion.model.reminder.FakeNotificationPreferencesRepository
import com.github.se.oncompanion.model.reminder.NotificationPreferencesRepository
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.model.symptom.DismissedSummaryCards
import com.github.se.oncompanion.model.symptom.DismissedSummaryCardsInMemory
import com.github.se.oncompanion.model.symptom.DismissedSummaryCardsPreferences
import com.github.se.oncompanion.model.symptom.FakeSymptomRepository
import com.github.se.oncompanion.model.user.FakeUserProfileRepository
import com.github.se.oncompanion.ui.VirtualClock
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowLooper

/** Tests of the symptoms summary card of [OverviewViewModel], with a clock the tests set. */
@RunWith(AndroidJUnit4::class)
class SummaryCardTest {

  private val zone = ZoneOffset.UTC

  /** Saturday 3 October 2026, 10:00: when the appointment "a" starts. */
  private val start = LocalDateTime.of(2026, 10, 3, 10, 0)

  private class TestClock(var time: LocalDateTime) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId?): Clock = this

    override fun instant(): Instant = time.toInstant(ZoneOffset.UTC)
  }

  private fun appointment(id: String, time: LocalDateTime) =
      PlanningItem(
          PlanningSource.Appointment(id),
          PlanningTiming.Timed(time.toInstant(zone)),
          "Appointment $id",
      )

  private fun planning(vararg items: PlanningItem) =
      FakePlanningRepository().apply { this.items.value = items.toList() }

  private val patient = AuthUser(uid = "patient", displayName = "Alex Martin")

  private fun signedIn() =
      FakeAuthRepository(onSignIn = { patient }).also {
        runBlocking { it.signInWithGoogle("token") }
      }

  private fun viewModel(
      planning: FakePlanningRepository,
      clock: Clock,
      dismissed: DismissedSummaryCards = DismissedSummaryCardsInMemory(),
      auth: AuthRepository = signedIn(),
      preferences: NotificationPreferencesRepository = FakeNotificationPreferencesRepository(),
  ) =
      OverviewViewModel(
          auth,
          FakeUserProfileRepository(),
          ownPlanning(planning),
          clock,
          zone,
          takenDosesRepository = FakeTakenDosesRepository(),
          symptomRepository = FakeSymptomRepository(),
          dismissedSummaryCards = dismissed,
          notificationPreferences = preferences,
      )

  private fun OverviewViewModel.card() = uiState.value.summaryCard?.appointmentId

  @After
  fun reopenSession() {
    SessionAccess.reopen()
  }

  @Test
  fun theCard_isOnByDefault_turningItOffHidesIt_andOnAgainBringsItBack() = runBlocking {
    val preferences = FakeNotificationPreferencesRepository()
    val vm =
        viewModel(planning(appointment("a", start)), TestClock(start), preferences = preferences)
    ShadowLooper.idleMainLooper()
    assertEquals("a", vm.card())

    preferences.setSummaryCard("patient", false)
    ShadowLooper.idleMainLooper()
    assertNull(vm.card())

    preferences.setSummaryCard("patient", true)
    ShadowLooper.idleMainLooper()
    assertEquals("a", vm.card())
  }

  @Test
  fun choicesThatCantBeRead_leaveTheCardOn() {
    val preferences =
        FakeNotificationPreferencesRepository().apply { readFailure = IllegalStateException() }
    val vm =
        viewModel(planning(appointment("a", start)), TestClock(start), preferences = preferences)
    ShadowLooper.idleMainLooper()
    assertEquals("a", vm.card())
  }

  @Test
  fun theCard_showsFromAnHourBefore_untilTwoHoursAfterTheStart() {
    val cases =
        listOf(
            start.minusHours(1).minusSeconds(1) to null,
            start.minusHours(1) to "a",
            start to "a",
            start.plusHours(2).minusSeconds(1) to "a",
            start.plusHours(2) to null,
        )
    for ((time, expected) in cases) {
      val vm = viewModel(planning(appointment("a", start)), TestClock(time))
      ShadowLooper.idleMainLooper()
      assertEquals("at $time", expected, vm.card())
    }
  }

  @Test
  fun anAppointmentLateYesterday_keepsItsCardAfterMidnight() {
    val lateEvening = start.withHour(23).withMinute(30)
    val item = appointment("a", lateEvening)
    // Like Firestore, only what the Overview asks for: the appointment must be in its range
    val planning =
        FakePlanningRepository().apply {
          observation = { range ->
            val at = (item.timing as PlanningTiming.Timed).instant
            flowOf(
                listOfNotNull(item.takeIf { at >= range.startInclusive && at < range.endExclusive })
            )
          }
        }
    val vm = viewModel(planning, TestClock(lateEvening.plusHours(1)))
    ShadowLooper.idleMainLooper()

    assertEquals("a", vm.card())
    assertEquals("Appointment a", vm.uiState.value.summaryCard?.title)
  }

  @Test
  fun withTwoAppointmentsInTheWindow_theCardIsTheNextToStart_orElseTheOneThatStartedLast() {
    // "a" at 10:00 and "b" at 10:30, listed in either order
    val a = appointment("a", start)
    val b = appointment("b", start.plusMinutes(30))
    val cases =
        listOf(
            // Neither has started: the next one to start
            start.minusMinutes(15) to "a",
            // "a" started, "b" is still to come
            start.plusMinutes(15) to "b",
            // Both started: the one that started last
            start.plusMinutes(45) to "b",
            // "b" is still in its window after "a"'s ended
            start.plusHours(2).plusMinutes(15) to "b",
        )
    for ((time, expected) in cases) {
      for (items in listOf(arrayOf(a, b), arrayOf(b, a))) {
        val vm = viewModel(planning(*items), TestClock(time))
        ShadowLooper.idleMainLooper()
        assertEquals("at $time", expected, vm.card())
      }
    }
  }

  @Test
  fun theCard_followsAnEditedTime_andADeletedAppointment() {
    val planning = planning(appointment("a", start.plusHours(3)))
    val vm = viewModel(planning, TestClock(start))
    ShadowLooper.idleMainLooper()
    assertNull(vm.card())

    // Moved to 10:30: now in its window
    planning.items.value = listOf(appointment("a", start.plusMinutes(30)))
    ShadowLooper.idleMainLooper()
    assertEquals("a", vm.card())

    // Postponed beyond the window: the visible card disappears
    planning.items.value = listOf(appointment("a", start.plusHours(3)))
    ShadowLooper.idleMainLooper()
    assertNull(vm.card())

    planning.items.value = listOf(appointment("a", start.plusMinutes(30)))
    ShadowLooper.idleMainLooper()
    assertEquals("a", vm.card())

    planning.items.value = emptyList()
    ShadowLooper.idleMainLooper()
    assertNull(vm.card())
  }

  @Test
  fun aDismissedCard_neverComesBackForItsAppointment_evenRescheduled_butAnotherOneShows() {
    val dismissed = DismissedSummaryCardsInMemory()
    val clock = TestClock(start)
    val a = appointment("a", start)
    val vm = viewModel(planning(a), clock, dismissed)
    ShadowLooper.idleMainLooper()

    vm.dismissSummaryCard("a")
    ShadowLooper.idleMainLooper()
    assertNull(vm.card())

    // Rescheduled to the next day: it stays dismissed in its new window
    clock.time = start.plusDays(1)
    val rescheduled = viewModel(planning(appointment("a", start.plusDays(1))), clock, dismissed)
    ShadowLooper.idleMainLooper()
    assertNull(rescheduled.card())

    // The Overview opened again, later in the window, with another appointment coming
    clock.time = start.plusMinutes(90)
    val reopened = viewModel(planning(a, appointment("b", start.plusHours(2))), clock, dismissed)
    ShadowLooper.idleMainLooper()
    assertEquals("b", reopened.card())

    // Dismissing that one too leaves no card: both stay dismissed
    reopened.dismissSummaryCard("b")
    ShadowLooper.idleMainLooper()
    assertNull(reopened.card())
  }

  @Test
  fun dismissals_stayWithTheirAccountAcrossSignOut_areNotSavedDuringIt_norShownToTheNextAccount() {
    val dismissed =
        DismissedSummaryCardsPreferences(
            ApplicationProvider.getApplicationContext<Context>()
                .getSharedPreferences("summary_card_test", Context.MODE_PRIVATE)
                .also { it.edit().clear().commit() }
        )
    // "a" at 10:00 and "b" at 10:30: at 9:45, the card is for "a"
    val planning = planning(appointment("a", start), appointment("b", start.plusMinutes(30)))
    val clock = TestClock(start.minusMinutes(15))
    val auth = FakeAuthRepository(onSignIn = { AuthUser(uid = it) })
    val signIn = { uid: String ->
      runBlocking { auth.signInWithGoogle(uid) }
      viewModel(planning, clock, dismissed, auth).also { ShadowLooper.idleMainLooper() }
    }
    val anne = signIn("anne")
    anne.dismissSummaryCard("a")
    ShadowLooper.idleMainLooper()
    assertEquals("b", anne.card())

    // Signing out: the screen still open saves no dismissal, and one opening then doesn't crash
    SessionAccess.block()
    anne.dismissSummaryCard("b")
    viewModel(planning, clock, dismissed, auth)
    ShadowLooper.idleMainLooper()
    auth.signOut()
    SessionAccess.reopen()

    // Anne again: only "a" is dismissed
    assertEquals("b", signIn("anne").card())
    // Paul has an appointment of the same ID: his card shows, none of Anne's choices
    auth.signOut()
    assertEquals("a", signIn("paul").card())
  }

  @Test
  fun onlyAnAppointment_hasACard_notAnEventOrAMedicationOfTheDay() {
    val event =
        PlanningItem(
            PlanningSource.Event("walk"),
            PlanningTiming.Timed(start.toInstant(zone)),
            "Morning walk",
        )
    val medication =
        PlanningItem(
            PlanningSource.Medication("prescription", "m"),
            PlanningTiming.DateOnly(start.toLocalDate()),
            "Ondansetron",
        )
    val vm = viewModel(planning(event, medication), TestClock(start))
    ShadowLooper.idleMainLooper()

    assertNull(vm.card())
  }

  @Test
  fun signedOut_dismissingDoesNothing() {
    val dismissed = DismissedSummaryCardsInMemory()
    val vm =
        viewModel(
            planning(appointment("a", start)),
            TestClock(start),
            dismissed,
            FakeAuthRepository(),
        )
    ShadowLooper.idleMainLooper()

    vm.dismissSummaryCard("a")
    ShadowLooper.idleMainLooper()

    assertEquals("a", vm.card())
  }

  @Test
  fun aCaregiver_neverSeesTheCard() {
    val patient = FollowedPatient(CarePermission.PLANNING)
    val vm =
        OverviewViewModel(
            authRepository = patient.auth,
            observePlanning =
                followedPlanning(planning(appointment("a", start)), setOf(CarePermission.PLANNING)),
            clock = TestClock(start),
            zoneId = zone,
            patientUid = "patient",
            resolveAccess = patient.careAccess,
        )
    ShadowLooper.idleMainLooper()

    // The day itself is shown, only without the card
    assertEquals(listOf("Appointment a"), vm.uiState.value.todayEntries.map { it.title })
    assertNull(vm.uiState.value.summaryCard)
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  @Test
  fun whileTheOverviewIsOpen_theCardAppearsAndGoesAwayOnItsOwn() = runTest {
    Dispatchers.setMain(StandardTestDispatcher(testScheduler))
    try {
      val clock = VirtualClock(testScheduler, start.minusHours(2).toInstant(zone), zone)
      val vm = viewModel(planning(appointment("a", start)), clock)
      val following = vm.followToday()
      runCurrent()
      assertNull(vm.card())

      advanceTimeBy(1.hours)
      runCurrent()
      assertEquals("a", vm.card())

      advanceTimeBy(3.hours - 1.minutes)
      runCurrent()
      assertEquals("a", vm.card())

      advanceTimeBy(1.minutes)
      runCurrent()
      assertNull(vm.card())
      following.cancel()
    } finally {
      Dispatchers.resetMain()
    }
  }
}
