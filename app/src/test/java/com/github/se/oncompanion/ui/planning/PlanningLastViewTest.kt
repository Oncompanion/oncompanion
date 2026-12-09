// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.planning

import androidx.lifecycle.SavedStateHandle
import com.github.se.oncompanion.domain.auth.SessionMemory
import com.github.se.oncompanion.domain.auth.SignOut
import com.github.se.oncompanion.domain.auth.SignOutState
import com.github.se.oncompanion.domain.planning.ForgetPlanningViews
import com.github.se.oncompanion.domain.planning.ownPlanning
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.planning.FakePlanningRepository
import com.github.se.oncompanion.model.planning.FakePlanningViewRepository
import com.github.se.oncompanion.model.planning.PlanningViewNotKept
import com.github.se.oncompanion.model.planning.PlanningViewRepository
import com.github.se.oncompanion.model.planning.PlanningViewRepositoryProvider
import com.github.se.oncompanion.model.reminder.FakeReminderCleanup
import com.github.se.oncompanion.model.session.FakeCleanupJournal
import com.github.se.oncompanion.model.session.FakeLocalSessionRepository
import com.github.se.oncompanion.model.session.SessionAccess
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Tests that [PlanningViewModel] opens on the view the account used last, and List otherwise. */
@OptIn(ExperimentalCoroutinesApi::class)
class PlanningLastViewTest {
  private val dispatcher = StandardTestDispatcher()
  private val zone = ZoneId.of("Europe/Zurich")
  private val clock = Clock.fixed(Instant.parse("2026-10-02T10:00:00Z"), zone)
  private val today = LocalDate.of(2026, 10, 2)
  private val views = FakePlanningViewRepository()
  private val auth = FakeAuthRepository { AuthUser(it) }.also { signIn(it, "anne") }
  private val originalViews = PlanningViewRepositoryProvider.repository

  @Before
  fun setMain() {
    Dispatchers.setMain(dispatcher)
  }

  @After
  fun restore() {
    PlanningViewRepositoryProvider.repository = originalViews
    SessionAccess.reopen()
    Dispatchers.resetMain()
  }

  private fun signIn(auth: FakeAuthRepository, uid: String) = runBlocking {
    auth.signInWithGoogle(uid)
  }

  private fun planning(
      saved: SavedStateHandle = SavedStateHandle(),
      repository: PlanningViewRepository = views,
  ) =
      PlanningViewModel(
          ownPlanning(FakePlanningRepository(), auth),
          clock,
          zone,
          saved,
          authRepository = auth,
          planningViewRepository = repository,
      )

  @Test
  fun opensOnTheAccountsLastView_andOnTheListWithoutOneItKnows() {
    // What the account saved, to the view Planning opens on
    val cases =
        listOf(
            null to PlanningView.LIST,
            "LIST" to PlanningView.LIST,
            "THREE_DAYS" to PlanningView.THREE_DAYS,
            "WEEK" to PlanningView.WEEK,
            "MONTH" to PlanningView.MONTH,
            // A view the app doesn't know (removed, or saved by a newer version)
            "YEAR" to PlanningView.LIST,
            "" to PlanningView.LIST,
        )
    for ((saved, expected) in cases) {
      views.views.clear()
      saved?.let { views.views["anne"] = it }
      val state = planning().uiState.value
      assertEquals("saved $saved", expected, state.view)
      assertEquals("saved $saved", today, state.selectedDate)
      assertEquals("saved $saved", PlanningPeriod.of(expected, today), state.period)
    }
  }

  @Test
  fun anotherAccountsView_orNobodySignedIn_opensOnTheList() {
    views.views["paul"] = "WEEK"
    assertEquals(PlanningView.LIST, planning().uiState.value.view)

    views.views["anne"] = "WEEK"
    auth.signOut()
    assertEquals(PlanningView.LIST, planning().uiState.value.view)
  }

  @Test
  fun eachViewPickedInTheSwitcher_isSavedForTheAccount_butNotAChangeOfDay() {
    val vm = planning()
    vm.selectView(PlanningView.WEEK)
    vm.selectDate(today.plusDays(10))
    vm.nextPeriod()
    vm.selectView(PlanningView.MONTH)
    vm.selectView(PlanningView.LIST)

    assertEquals(listOf("anne" to "WEEK", "anne" to "MONTH", "anne" to "LIST"), views.saves)
    assertEquals(PlanningView.LIST, planning().uiState.value.view)
  }

  @Test
  fun aDayAGridOpensInTheList_keepsTheGridForTheNextLaunch_untilTheSwitcherPicksTheList() {
    for (grid in listOf(PlanningView.THREE_DAYS, PlanningView.WEEK, PlanningView.MONTH)) {
      views.views.clear()
      val vm = planning()
      vm.selectView(grid)
      // Tapping an entry of the grid shows its day in the List
      vm.openInList(today, emptySet())
      assertEquals(PlanningView.LIST, vm.uiState.value.view)
      assertEquals("$grid", grid, planning().uiState.value.view)

      // List, picked in the switcher while it's already shown, is the user's choice
      vm.selectView(PlanningView.LIST)
      assertEquals("$grid", PlanningView.LIST, planning().uiState.value.view)
    }
  }

  @Test
  fun aRotation_keepsItsOwnViewAndDay_overTheLastViewSaved() {
    views.views["anne"] = "MONTH"
    val saved = SavedStateHandle()
    planning(saved).apply {
      selectView(PlanningView.WEEK)
      selectDate(today.plusDays(1))
    }
    // Another screen changed the view meanwhile: the recreated one still shows its own
    views.views["anne"] = "THREE_DAYS"

    val restored = planning(saved).uiState.value
    assertEquals(PlanningView.WEEK, restored.view)
    assertEquals(today.plusDays(1), restored.selectedDate)
  }

  // The app's sign-out, with ForgetPlanningViews registered as MainActivity does
  private fun TestScope.signOut(
      local: FakeLocalSessionRepository = FakeLocalSessionRepository(),
      reminders: FakeReminderCleanup = FakeReminderCleanup(),
  ) =
      SignOut(
              auth,
              local,
              backgroundScope,
              reminders = reminders,
          )
          .apply {
            initialize(FakeCleanupJournal())
            register(ForgetPlanningViews)
          }

  @Test
  fun afterSignOut_planningOpensOnTheList_alsoForTheSameAccount() =
      runTest(dispatcher) {
        PlanningViewRepositoryProvider.repository = views
        val signOut = signOut()
        planning().selectView(PlanningView.MONTH)

        signOut.begin {}
        runCurrent()
        assertEquals(SignOutState.COMPLETE, signOut.state.value)

        signIn(auth, "anne")
        assertEquals(PlanningView.LIST, planning().uiState.value.view)
      }

  @Test
  fun aViewThatCantBeForgotten_neverStopsTheSignOut() =
      runTest(dispatcher) {
        PlanningViewRepositoryProvider.repository = views
        val local = FakeLocalSessionRepository()
        val reminders = FakeReminderCleanup()
        // Registered first, as MainActivity does before the session's ViewModels
        val signOut = signOut(local, reminders)
        var laterMemoryCleared = false
        signOut.register(SessionMemory { laterMemoryCleared = true })
        planning().selectView(PlanningView.WEEK)
        views.clearFails = true

        signOut.begin {}
        runCurrent()

        // Every stage after it still ran: the session's memory, reminders, credentials, the cache
        assertEquals(SignOutState.COMPLETE, signOut.state.value)
        assertTrue(laterMemoryCleared)
        assertEquals(listOf<String?>("anne"), reminders.owners)
        assertNull(auth.currentUser)
        assertTrue("clear" in local.calls)
        // The view it couldn't forget only opens again at that account's next launch
        signIn(auth, "anne")
        assertEquals(PlanningView.WEEK, planning().uiState.value.view)
      }

  @Test
  fun beforeThePhonesStoreIsInstalled_noViewIsKept_andSignOutStillCompletes() =
      runTest(dispatcher) {
        PlanningViewRepositoryProvider.repository = PlanningViewNotKept
        val signOut = signOut()
        planning(repository = PlanningViewNotKept).selectView(PlanningView.WEEK)
        assertEquals(
            PlanningView.LIST,
            planning(repository = PlanningViewNotKept).uiState.value.view,
        )

        signOut.begin {}
        runCurrent()
        assertEquals(SignOutState.COMPLETE, signOut.state.value)
      }
}
