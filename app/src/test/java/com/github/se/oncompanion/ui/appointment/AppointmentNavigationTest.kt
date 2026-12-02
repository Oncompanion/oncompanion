// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.appointment

import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.testing.TestNavHostController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.domain.planning.PatientProfiles
import com.github.se.oncompanion.domain.planning.PlanningRepositoryProvider
import com.github.se.oncompanion.model.appointment.Appointment
import com.github.se.oncompanion.model.appointment.AppointmentRepositoryProvider
import com.github.se.oncompanion.model.appointment.AppointmentType
import com.github.se.oncompanion.model.appointment.FakeAppointmentRepository
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.medication.FakeMedicationRepository
import com.github.se.oncompanion.model.medication.MedicationRepositoryProvider
import com.github.se.oncompanion.model.user.UserProfileRepositoryProvider
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.PlannedDay
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.navigation.*
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Checks the create flow with actual navigation, form and live Planning adapter. */
@RunWith(AndroidJUnit4::class)
class AppointmentNavigationTest {
  @get:Rule val compose = createComposeRule()
  private val repository = FakeAppointmentRepository()
  private val auth = FakeAuthRepository()
  private lateinit var nav: TestNavHostController

  private val originalAuth = AuthRepositoryProvider.repository
  private val originalAppointments = AppointmentRepositoryProvider.repository
  private val originalProfile = UserProfileRepositoryProvider.repository
  private val originalPlanning = PlanningRepositoryProvider.repository
  private val originalMedications = MedicationRepositoryProvider.repository

  /** Provider overrides never leak into another test. */
  @After
  fun restoreProviders() {
    AuthRepositoryProvider.repository = originalAuth
    AppointmentRepositoryProvider.repository = originalAppointments
    PlanningRepositoryProvider.repository = originalPlanning
    UserProfileRepositoryProvider.repository = originalProfile
    MedicationRepositoryProvider.repository = originalMedications
  }

  private fun show(startRoute: String = Route.PLANNING) {
    UserProfileRepositoryProvider.repository = PatientProfiles
    AuthRepositoryProvider.repository = auth
    AppointmentRepositoryProvider.repository = repository
    MedicationRepositoryProvider.repository = FakeMedicationRepository()
    runTest { auth.signInWithGoogle("patient") }
    compose.setContent {
      val context = LocalContext.current
      nav = remember {
        TestNavHostController(context).apply { navigatorProvider.addNavigator(ComposeNavigator()) }
      }
      AppNavHost(
          navController = nav,
          startRoute = startRoute,
          clock = PlannedDay.clock,
      )
    }
  }

  private fun fill(title: String = "Visit") {
    compose.onNodeWithTag(C.Tag.appointment_title).performTextInput(title)
    compose.onNodeWithTag(C.Tag.appointment_time).performClick()
    compose.onNodeWithTag(C.Tag.appointment_confirm).performClick()
  }

  /** Cancel retains the selected week and creates no record. */
  @Test
  fun selectedDayPrefillsFormAndCancelReturnsWithoutWriting() {
    show()
    compose.onNodeWithTag(C.Tag.planning_next).performClick()
    val day = PlannedDay.today.plusWeeks(1)
    compose.onNodeWithTag(C.Tag.planning_add).performClick()
    compose
        .onNodeWithTag(C.Tag.appointment_date)
        .assertTextContains(day.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)))
    compose.onNodeWithTag(C.Tag.bottom_navigation_bar).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.appointment_title).performTextInput("Discarded")
    compose.onNodeWithTag(C.Tag.appointment_back).performClick()
    compose.onNodeWithTag(C.Tag.planning_heading).assertTextContains(planningDisplayDate(day))
    assertTrue(repository.appointments("uid-patient").isEmpty())
  }

  /** A new appointment without a usable day starts on today, as the app's clock gives it. */
  @Test
  fun addWithoutUsableDayStartsOnToday() {
    show()
    val today = PlannedDay.today.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    // No day, not a date, and years the form can't show
    for (date in listOf(null, "not-a-date", "0000-06-03", "%2B10000-06-03")) {
      val route = if (date == null) "appointment_add" else "appointment_add?date=$date"
      compose.runOnIdle { NavigationActions(nav).navigateTo(route) }
      compose.onNodeWithTag(C.Tag.appointment_date).assertTextContains(today)
      compose.onNodeWithTag(C.Tag.appointment_back).performClick()
      compose.onNodeWithTag(C.Tag.planning_screen).assertIsDisplayed()
    }
  }

  /** Local save updates the live agenda once and a reopened form starts empty. */
  @Test
  fun manualLocationSaveReturnsToExistingPlanningAndReopensFresh() {
    show()
    compose.onNodeWithTag(C.Tag.planning_add).performClick()
    compose.onNodeWithTag(C.Tag.hospital_search).assertDoesNotExist()
    fill()
    compose.onNodeWithTag(C.Tag.appointment_location).performScrollTo().performTextInput("Room 12")
    compose.onNodeWithTag(C.Tag.appointment_save).performScrollTo().performClick()
    compose.onNodeWithText("Visit").assertIsDisplayed()
    // The app's clock says noon, when the visit starts: its row says "Happening now", which
    // replaces the place, so the place is checked on the saved appointment
    compose.onNodeWithText("Happening now", substring = true).assertIsDisplayed()
    assertEquals("Room 12", repository.appointments("uid-patient").single().location)
    compose.runOnIdle { assertEquals(Screen.PLANNING, nav.currentDestination?.route) }
    compose.onNodeWithTag(C.Tag.planning_add).performClick()
    assertEquals(
        "",
        compose
            .onNodeWithTag(C.Tag.appointment_title)
            .fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.EditableText]
            .text,
    )
    compose.onNodeWithTag(C.Tag.appointment_save).performScrollTo().assertIsNotEnabled()
  }

  /** A changed date returns to its week rather than hiding the newly saved appointment. */
  @Test
  fun savedDateResultChangesSelectionAndIsConsumed() {
    show()
    val savedDay = PlannedDay.today.plusWeeks(2)
    // Exercise the same dated route used by Add, starting from an existing Planning entry.
    compose.runOnIdle { NavigationActions(nav).navigateTo(Screen.appointmentAdd(savedDay)) }
    fill("Later visit")
    compose.onNodeWithTag(C.Tag.appointment_save).performScrollTo().performClick()
    compose.onNodeWithTag(C.Tag.planning_heading).assertTextContains(planningDisplayDate(savedDay))
    compose.onNodeWithText("Later visit").assertIsDisplayed()
    compose.runOnIdle {
      assertNull(
          nav.currentBackStackEntry?.savedStateHandle?.get<String>(Screen.APPOINTMENT_SAVED_DATE)
      )
    }
  }

  /** Add stays usable when the agenda's read fails; writing is independent of that read. */
  @Test
  fun agendaReadErrorDoesNotPreventOpeningForm() {
    repository.observeError = IllegalStateException("read failed")
    show()
    compose.onNodeWithTag(C.Tag.planning_error).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_add).performClick()
    compose.onNodeWithTag(C.Tag.appointment_screen).assertIsDisplayed()
  }

  /** Detail navigation retains the selected non-current day and the existing calendar entry. */
  @Test
  fun planningDetailBackKeepsSelectedDay() {
    val day = PlannedDay.today.plusWeeks(1)
    repository.seed(
        "uid-patient",
        Appointment(
            "visit",
            "Future visit",
            day.atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant(),
            AppointmentType.CONSULTATION,
        ),
    )
    show()
    compose.onNodeWithTag(C.Tag.planning_next).performClick()
    compose.onNodeWithText("Future visit").performClick()
    compose.onNodeWithTag(C.Tag.appointment_detail_screen).assertIsDisplayed()
    compose.onNodeWithText("Future visit").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.appointment_back).performClick()
    compose.onNodeWithTag(C.Tag.planning_heading).assertTextContains(planningDisplayDate(day))
    compose.onNodeWithText("Future visit").assertIsDisplayed()
    compose.runOnIdle { assertEquals(Screen.PLANNING, nav.currentDestination?.route) }
  }

  /** The Overview card opens the same appointment, and Back returns directly to Overview. */
  @Test
  fun overviewDetailBackReturnsToOverview() {
    repository.seed(
        "uid-patient",
        Appointment(
            "overview-visit",
            "Overview visit",
            PlannedDay.today.plusDays(1).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant(),
            AppointmentType.TREATMENT,
        ),
    )
    show(Route.OVERVIEW)
    compose.onNodeWithTag(C.Tag.overview_next_up).performClick()
    compose.onNodeWithTag(C.Tag.appointment_detail_screen).assertIsDisplayed()
    compose.onNodeWithText("Overview visit").assertIsDisplayed()
    compose.runOnIdle {
      assertEquals(
          "overview-visit",
          nav.currentBackStackEntry?.arguments?.getString(Screen.APPOINTMENT_ID),
      )
    }
    compose.onNodeWithTag(C.Tag.appointment_back).performClick()
    compose.onNodeWithTag(C.Tag.overview_screen).assertIsDisplayed()
  }

  /** A stale appointment link is recoverable, and repeated navigation does not stack details. */
  @Test
  fun unavailableDetailBackAndRepeatedOpen() {
    show()
    compose.runOnIdle {
      NavigationActions(nav).navigateTo(Screen.appointmentDetail("missing"))
      NavigationActions(nav).navigateTo(Screen.appointmentDetail("missing"))
    }
    compose.onNodeWithText("This appointment is unavailable.").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.appointment_back).performClick()
    compose.onNodeWithTag(C.Tag.planning_screen).assertIsDisplayed()
  }

  /** Returning from details retains a scrolled agenda instead of jumping to its first row. */
  @Test
  fun detailBackKeepsAgendaScroll() {
    val day = PlannedDay.today
    repository.seed(
        "uid-patient",
        *Array(25) { index ->
          Appointment(
              "visit-$index",
              "Agenda visit $index",
              day.atStartOfDay(ZoneId.systemDefault()).plusMinutes(index.toLong()).toInstant(),
              AppointmentType.OTHER,
          )
        },
    )
    show()
    compose.onNodeWithTag(C.Tag.planning_list).performScrollToNode(hasText("Agenda visit 20"))
    compose.onNodeWithText("Agenda visit 20").performClick()
    compose.onNodeWithTag(C.Tag.appointment_detail_screen).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.appointment_back).performClick()
    compose.onNodeWithText("Agenda visit 20").assertIsDisplayed()
    compose.onNodeWithText("Agenda visit 0").assertDoesNotExist()
  }

  /** Editing returns to live details; Back keeps the originating day and Overview also updates. */
  @Test
  fun editSaveReturnsToDetailsAndPreservesPlanningDay() {
    val day = PlannedDay.today.plusWeeks(1)
    repository.seed(
        "uid-patient",
        Appointment(
            "edit-visit",
            "Original visit",
            day.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant(),
            AppointmentType.CONSULTATION,
            "Room 3",
            "Documents",
        ),
    )
    show()
    compose.onNodeWithTag(C.Tag.planning_next).performClick()
    compose.onNodeWithText("Original visit").performClick()
    compose.onNodeWithTag(C.Tag.appointment_detail_edit_button).performClick()
    compose.onNodeWithTag(C.Tag.appointment_title).assertTextContains("Original visit")
    compose.onNodeWithTag(C.Tag.appointment_location).assertTextContains("Room 3")
    compose.onNodeWithTag(C.Tag.appointment_title).performTextClearance()
    compose.onNodeWithTag(C.Tag.appointment_title).performTextInput("Updated visit")
    compose.onNodeWithTag(C.Tag.appointment_save).performScrollTo().performClick()
    compose.onNodeWithTag(C.Tag.appointment_detail_screen).assertIsDisplayed()
    compose.onNodeWithText("Updated visit").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.appointment_back).performClick()
    compose.onNodeWithTag(C.Tag.planning_heading).assertTextContains(planningDisplayDate(day))
    compose.onNodeWithText("Updated visit").assertIsDisplayed()
    compose.runOnIdle { NavigationActions(nav).navigateToTab(Route.OVERVIEW) }
    compose.onNodeWithTag(C.Tag.overview_next_up).assertTextContains("Updated visit")
    assertEquals("edit-visit", repository.appointments("uid-patient").single().id)
  }

  /** Cancelling an invalid edit writes nothing and Back still returns directly to Overview. */
  @Test
  fun overviewEditCancelKeepsAppointment() {
    val day = PlannedDay.today.plusDays(1)
    repository.seed(
        "uid-patient",
        Appointment(
            "cancel-visit",
            "Original visit",
            day.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant(),
            AppointmentType.TREATMENT,
        ),
    )
    show(Route.OVERVIEW)
    compose.onNodeWithTag(C.Tag.overview_next_up).performClick()
    compose.onNodeWithTag(C.Tag.appointment_detail_edit_button).performClick()
    compose.onNodeWithTag(C.Tag.appointment_title).performTextClearance()
    compose.onNodeWithTag(C.Tag.appointment_save).performScrollTo().assertIsNotEnabled()
    compose.runOnIdle { assertEquals(Screen.APPOINTMENT_EDIT, nav.currentDestination?.route) }
    compose.onNodeWithTag(C.Tag.appointment_back).performClick()
    compose.onNodeWithText("Original visit").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.appointment_back).performClick()
    compose.onNodeWithTag(C.Tag.overview_screen).assertIsDisplayed()
    assertTrue(repository.updateRequests.isEmpty())
  }

  /** A save completed beneath another destination is consumed only when the edit form resumes. */
  @Test
  fun backgroundEditCompletionWaitsForItsOwnDestination() {
    val day = PlannedDay.today
    repository.seed(
        "uid-patient",
        Appointment(
            "background-visit",
            "Background visit",
            day.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant(),
            AppointmentType.OTHER,
        ),
    )
    show()
    compose.onNodeWithText("Background visit").performClick()
    compose.onNodeWithTag(C.Tag.appointment_detail_edit_button).performClick()
    val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
    repository.writeGate = gate
    compose.onNodeWithTag(C.Tag.appointment_title).performTextClearance()
    compose.onNodeWithTag(C.Tag.appointment_title).performTextInput("Completed in background")
    compose.onNodeWithTag(C.Tag.appointment_save).performScrollTo().performClick()
    compose.runOnIdle { NavigationActions(nav).navigateTo(Screen.PROFILE) }
    compose.onNodeWithTag(C.Tag.profile_screen).assertIsDisplayed()
    compose.runOnIdle { gate.complete(Unit) }
    compose.onNodeWithTag(C.Tag.profile_screen).assertIsDisplayed()
    compose.runOnIdle { assertEquals(Screen.PROFILE, nav.currentDestination?.route) }
    compose.runOnIdle { NavigationActions(nav).goBack() }
    compose.onNodeWithTag(C.Tag.appointment_detail_screen).assertIsDisplayed()
    compose.onNodeWithText("Completed in background").assertIsDisplayed()
    assertEquals(1, repository.updateRequests.size)
  }

  /** Losing authentication removes the edit flow and its private back stack. */
  @Test
  fun signedOutEditClearsPrivateBackStack() {
    show()
    compose.runOnIdle { NavigationActions(nav).navigateTo(Screen.appointmentEdit("missing")) }
    compose.onNodeWithText("This appointment is unavailable.").assertIsDisplayed()
    compose.runOnIdle { auth.signOut() }
    compose.onNodeWithTag(C.Tag.sign_in_screen).assertIsDisplayed()
    compose.runOnIdle {
      assertEquals(Screen.SIGN_IN, nav.currentDestination?.route)
      assertNull(nav.previousBackStackEntry)
      assertFalse(nav.popBackStack())
    }
    compose.onNodeWithTag(C.Tag.appointment_screen).assertDoesNotExist()
  }

  /** The session boundary clears even covered private forms immediately after sign-out. */
  @Test
  fun backgroundEditSignOutClearsPrivateHistoryImmediately() {
    show()
    compose.runOnIdle { NavigationActions(nav).navigateTo(Screen.appointmentEdit("missing")) }
    compose.onNodeWithText("This appointment is unavailable.").assertIsDisplayed()
    compose.runOnIdle { NavigationActions(nav).navigateTo(Screen.PLANNING) }
    compose.onNodeWithTag(C.Tag.planning_screen).assertIsDisplayed()
    compose.runOnIdle { auth.signOut() }
    compose.onNodeWithTag(C.Tag.sign_in_screen).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_screen).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.appointment_screen).assertDoesNotExist()
    compose.runOnIdle {
      assertEquals(Screen.SIGN_IN, nav.currentDestination?.route)
      assertNull(nav.previousBackStackEntry)
      assertFalse(nav.popBackStack())
    }
  }

  /** Rescheduling across weeks keeps Back on the original day and moves exactly one stored row. */
  @Test
  @OptIn(ExperimentalMaterial3Api::class)
  fun rescheduledAppointmentKeepsOriginAndMovesToChosenDay() {
    val originalDay = PlannedDay.today.plusWeeks(1)
    // Pick a different week in the displayed month so this works across month/year boundaries.
    val movedDay =
        if (originalDay.dayOfMonth <= 14) originalDay.plusWeeks(2) else originalDay.minusWeeks(2)
    repository.seed(
        "uid-patient",
        Appointment(
            "moved-visit",
            "Rescheduled visit",
            originalDay.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant(),
            AppointmentType.CONSULTATION,
        ),
    )
    show()
    compose.onNodeWithTag(C.Tag.planning_next).performClick()
    val origin = compose.runOnIdle { nav.currentBackStackEntry }
    compose.onNodeWithText("Rescheduled visit").performClick()
    compose.onNodeWithTag(C.Tag.appointment_detail_edit_button).performClick()
    compose.onNodeWithTag(C.Tag.appointment_date).performClick()
    val pickedDayDescription =
        requireNotNull(
            DatePickerDefaults.dateFormatter()
                .formatDate(
                    movedDay.atStartOfDay(java.time.ZoneOffset.UTC).toInstant().toEpochMilli(),
                    Locale.getDefault(),
                    forContentDescription = true,
                )
        )
    compose
        .onNode(
            hasText(pickedDayDescription) and hasAnyAncestor(hasTestTag(C.Tag.appointment_picker))
        )
        .performClick()
    compose.onNodeWithTag(C.Tag.appointment_confirm).performClick()
    compose.onNodeWithTag(C.Tag.appointment_save).performScrollTo().performClick()
    compose.onNodeWithTag(C.Tag.appointment_detail_screen).assertIsDisplayed()
    compose.runOnIdle {
      val saved = repository.appointments("uid-patient").single()
      assertEquals("moved-visit", saved.id)
      assertEquals(
          movedDay.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant(),
          saved.scheduledAt,
      )
      assertEquals(1, repository.updateRequests.size)
    }
    compose.onNodeWithTag(C.Tag.appointment_back).performClick()
    compose
        .onNodeWithTag(C.Tag.planning_heading)
        .assertTextContains(planningDisplayDate(originalDay))
    compose.onNodeWithText("Rescheduled visit").assertDoesNotExist()
    compose.runOnIdle {
      assertSame(origin, nav.currentBackStackEntry)
      assertNull(
          nav.currentBackStackEntry?.savedStateHandle?.get<String>(Screen.APPOINTMENT_SAVED_DATE)
      )
    }
    val direction = if (movedDay > originalDay) C.Tag.planning_next else C.Tag.planning_previous
    repeat(2) { compose.onNodeWithTag(direction).performClick() }
    compose.onNodeWithTag(C.Tag.planning_heading).assertTextContains(planningDisplayDate(movedDay))
    compose.onNodeWithText("Rescheduled visit").assertIsDisplayed()
  }

  /** Cancel preserves storage; confirmation returns to the same selected Planning day. */
  @Test
  fun deleteFromPlanningKeepsSelectionAndRemovesRow() {
    val day = PlannedDay.today.plusWeeks(1)
    val appointment =
        Appointment(
            "delete-visit",
            "Cancelled visit",
            day.atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant(),
            AppointmentType.CONSULTATION,
        )
    repository.seed("uid-patient", appointment)
    show()
    compose.onNodeWithTag(C.Tag.planning_next).performClick()
    compose.onNodeWithText(appointment.title).performClick()
    compose.onNodeWithTag(C.Tag.appointment_detail_delete_button).performClick()
    compose.onNodeWithTag(C.Tag.appointment_delete_cancel).performClick()
    assertEquals(listOf(appointment), repository.appointments("uid-patient"))
    compose.onNodeWithTag(C.Tag.appointment_detail_delete_button).performClick()
    compose.onNodeWithTag(C.Tag.appointment_delete_confirm).performClick()
    compose.onNodeWithTag(C.Tag.planning_screen).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_heading).assertTextContains(planningDisplayDate(day))
    compose.onNodeWithText(appointment.title).assertDoesNotExist()
    compose.runOnIdle { assertEquals(Screen.PLANNING, nav.currentDestination?.route) }
  }

  /** Deleting one appointment preserves the other appointment on the selected Planning day. */
  @Test
  fun deleteFromPlanningKeepsOtherAppointmentOnSameDay() {
    val day = PlannedDay.today.plusWeeks(1)
    val first =
        Appointment(
            "first-visit",
            "First visit",
            day.atTime(10, 0).atZone(ZoneId.systemDefault()).toInstant(),
            AppointmentType.CONSULTATION,
        )
    val second =
        Appointment(
            "second-visit",
            "Second visit",
            day.atTime(11, 0).atZone(ZoneId.systemDefault()).toInstant(),
            AppointmentType.OTHER,
        )
    repository.seed("uid-patient", first, second)
    show()
    compose.onNodeWithTag(C.Tag.planning_next).performClick()
    compose.onNodeWithText(first.title).assertIsDisplayed()
    compose.onNodeWithText(second.title).assertIsDisplayed()
    compose.onNodeWithText(first.title).performClick()
    compose.onNodeWithTag(C.Tag.appointment_detail_screen).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.appointment_detail_delete_button).performClick()
    compose.onNodeWithTag(C.Tag.appointment_delete_confirm).performClick()
    compose.onNodeWithTag(C.Tag.planning_screen).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_heading).assertTextContains(planningDisplayDate(day))
    compose.onNodeWithText(first.title).assertDoesNotExist()
    compose.onNodeWithText(second.title).assertIsDisplayed()
    compose.runOnIdle {
      assertEquals(Screen.PLANNING, nav.currentDestination?.route)
      assertEquals(listOf(second), repository.appointments("uid-patient"))
    }
  }

  /** Overview immediately chooses the next remaining appointment after confirmed deletion. */
  @Test
  fun deleteFromOverviewRefreshesNextAppointment() {
    val time = PlannedDay.today.plusDays(1).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant()
    repository.seed(
        "uid-patient",
        Appointment("first", "First visit", time, AppointmentType.CONSULTATION),
        Appointment("second", "Second visit", time.plusSeconds(3600), AppointmentType.OTHER),
    )
    show(Route.OVERVIEW)
    compose.onNodeWithTag(C.Tag.overview_next_up).performClick()
    compose.onNodeWithTag(C.Tag.appointment_detail_delete_button).performClick()
    compose.onNodeWithTag(C.Tag.appointment_delete_confirm).performClick()
    compose.onNodeWithTag(C.Tag.overview_screen).assertIsDisplayed()
    compose.onNodeWithText("First visit").assertDoesNotExist()
    compose.onNodeWithText("Second visit").assertIsDisplayed()
    compose.runOnIdle { assertEquals(Screen.OVERVIEW, nav.currentDestination?.route) }
  }

  /** A paused detail cannot pop another destination; returning delivers completion once. */
  @Test
  fun delayedDeletionDoesNotPopAnotherScreen() {
    val time = PlannedDay.today.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant()
    repository.seed(
        "uid-patient",
        Appointment("visit", "Delayed visit", time, AppointmentType.OTHER),
    )
    repository.writeGate = kotlinx.coroutines.CompletableDeferred()
    show()
    compose.onNodeWithText("Delayed visit").performClick()
    compose.onNodeWithTag(C.Tag.appointment_detail_delete_button).performClick()
    compose.onNodeWithTag(C.Tag.appointment_delete_confirm).performClick()
    compose.runOnIdle { NavigationActions(nav).navigateTo(Screen.PROFILE) }
    compose.runOnIdle { repository.writeGate!!.complete(Unit) }
    compose.runOnIdle { assertEquals(Screen.PROFILE, nav.currentDestination?.route) }
    compose.runOnIdle { NavigationActions(nav).goBack() }
    compose.onNodeWithTag(C.Tag.planning_screen).assertIsDisplayed()
    compose.onNodeWithText("Delayed visit").assertDoesNotExist()
    compose.runOnIdle { assertEquals(Screen.PLANNING, nav.currentDestination?.route) }
  }

  /** Edit and confirmed deletion cooperate on the same refreshed detail and Planning entry. */
  @Test
  fun editedAppointmentCanBeDeletedFromRefreshedDetails() {
    repository.seed(
        "uid-patient",
        Appointment(
            "combined-visit",
            "Original visit",
            PlannedDay.today.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant(),
            AppointmentType.OTHER,
        ),
    )
    show()
    compose.onNodeWithText("Original visit").performClick()
    compose.onNodeWithTag(C.Tag.appointment_detail_edit_button).assertIsDisplayed().performClick()
    compose.onNodeWithTag(C.Tag.appointment_title).performTextClearance()
    compose.onNodeWithTag(C.Tag.appointment_title).performTextInput("Updated visit")
    compose.onNodeWithTag(C.Tag.appointment_save).performScrollTo().performClick()
    compose.onNodeWithText("Updated visit").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.appointment_detail_edit_button).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.appointment_detail_delete_button).performClick()
    compose.onNodeWithTag(C.Tag.appointment_delete_confirm).performClick()
    compose.onNodeWithTag(C.Tag.planning_screen).assertIsDisplayed()
    compose.onNodeWithText("Updated visit").assertDoesNotExist()
    compose.runOnIdle {
      assertTrue(repository.appointments("uid-patient").isEmpty())
      assertEquals("combined-visit", repository.updateRequests.single().second.id)
      assertEquals("uid-patient" to "combined-visit", repository.deleteRequests.single())
    }
  }

  private fun planningDisplayDate(date: LocalDate): String =
      date.format(DateTimeFormatter.ofPattern("MMM d, y", Locale.US))
}
