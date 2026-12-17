// Co-authored-by: Claude Code <noreply@anthropic.com>
// Co-authored-by: Codex <noreply@openai.com>

package com.github.se.oncompanion.ui.planning

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.testing.TestNavHostController
import androidx.test.core.app.ApplicationProvider
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.planning.AppointmentPlanningSource
import com.github.se.oncompanion.domain.planning.MedicationPlanningSource
import com.github.se.oncompanion.domain.planning.ObservePlanning
import com.github.se.oncompanion.domain.planning.ownPlanning
import com.github.se.oncompanion.model.appointment.Appointment
import com.github.se.oncompanion.model.appointment.AppointmentType
import com.github.se.oncompanion.model.appointment.FakeAppointmentRepository
import com.github.se.oncompanion.model.auth.AuthUser
import com.github.se.oncompanion.model.medication.FakeMedicationRepository
import com.github.se.oncompanion.model.medication.FakeTakenDosesRepository
import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.FakeNotificationRepository
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.planning.FakePlanningRepository
import com.github.se.oncompanion.model.planning.PlanningItem
import com.github.se.oncompanion.model.planning.PlanningSource
import com.github.se.oncompanion.model.planning.PlanningTiming
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.auth.FakeAuthRepository
import com.github.se.oncompanion.ui.navigation.NavigationActions
import com.github.se.oncompanion.ui.navigation.Route
import com.github.se.oncompanion.ui.navigation.Tab
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Tests of Planning with its real ViewModel: selecting days and weeks, opening an entry, retrying a
 * failed read and the bottom bar.
 */
@RunWith(RobolectricTestRunner::class)
class PlanningScreenIntegrationTest {
  @get:Rule val compose = createComposeRule()
  private val date = LocalDate.of(2026, 10, 2)
  private val zone = ZoneId.of("Europe/Zurich")

  /** Saved medications flow through the actual source, week selection and live screen updates. */
  @Test
  fun savedMedicationsFollowDayAndWeekSelectionAndLocalEdits() {
    val auth = FakeAuthRepository { AuthUser(it) }
    runTest { auth.signInWithGoogle("patient") }
    val medications = FakeMedicationRepository()
    val medication =
        Medication(
            "m",
            "p",
            "Recorded medication",
            frequency = "Mondays and Thursdays",
            startDate = date,
            durationDays = 8,
        )
    val prescription = Prescription("p", prescribedOn = date, medications = listOf(medication))
    val appointments = FakeAppointmentRepository()
    appointments.seed(
        "patient",
        Appointment(
            "a",
            "Consultation",
            date.atTime(14, 0).atZone(zone).toInstant(),
            AppointmentType.CONSULTATION,
        ),
    )
    runTest { medications.addPrescription("patient", prescription) }
    val vm =
        PlanningViewModel(
            ownPlanning(
                ObservePlanning(
                    MedicationPlanningSource(medications),
                    AppointmentPlanningSource(appointments),
                ),
                auth,
            ),
            Clock.fixed(date.atTime(12, 0).atZone(zone).toInstant(), zone),
            zone,
            SavedStateHandle(),
        )
    val navigation =
        NavigationActions(TestNavHostController(ApplicationProvider.getApplicationContext()))
    compose.setContent {
      OncompanionTheme {
        PlanningScreen(
            navigation,
            vm,
            onOpenAppointment = {},
            onOpenEvent = {},
            onOpenMedication = { _, _ -> },
        )
      }
    }
    compose.onNodeWithText("Recorded medication").assertIsDisplayed()
    compose.onNodeWithText("Frequency: Mondays and Thursdays").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_no_set_time).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_scheduled).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_next).performClick()
    compose.runOnIdle { assertEquals(date.plusWeeks(1), vm.uiState.value.selectedDate) }
    compose.onNodeWithText("Recorded medication").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_scheduled).assertDoesNotExist()
    compose.runOnIdle {
      runTest {
        medications.updatePrescription(
            "patient",
            prescription.copy(
                medications = listOf(medication.copy(name = "Updated medication", frequency = null))
            ),
        )
      }
    }
    compose.onNodeWithText("Recorded medication").assertDoesNotExist()
    compose.onNodeWithText("Updated medication").assertIsDisplayed()
    compose.onNodeWithText("Frequency not specified").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planningDay(date.plusDays(8).toString())).performClick()
    compose.onNodeWithText("Updated medication").assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.planning_empty).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planningDay(date.plusDays(7).toString())).performClick()
    compose.onNodeWithText("Updated medication").assertIsDisplayed()
    compose.runOnIdle { runTest { medications.deletePrescription("patient", "p") } }
    compose.onNodeWithText("Updated medication").assertDoesNotExist()
    compose.runOnIdle { runTest { medications.addPrescription("patient", prescription) } }
    compose.onAllNodesWithText("Recorded medication").assertCountEquals(1)
    compose.runOnIdle { runTest { auth.signOut() } }
    compose.onNodeWithText("Recorded medication").assertDoesNotExist()
  }

  /** While shown, the patient's Planning marks seen Sophie's news about an appointment it lists. */
  @Test
  fun shown_marksSeenTheNewsAboutAListedAppointment() {
    val auth = FakeAuthRepository { AuthUser(it) }
    runTest { auth.signInWithGoogle("patient") }
    val noon = date.atTime(12, 0).atZone(zone).toInstant()
    val appointments = FakeAppointmentRepository()
    appointments.seed(
        "patient",
        Appointment("a", "Blood test", noon.plusSeconds(7200), AppointmentType.CONSULTATION),
    )
    val notifications = FakeNotificationRepository { noon }
    notifications.deliver(
        "patient",
        CircleNotification(
            kind = NotificationKind.APPOINTMENT_ADDED,
            itemId = "a",
            actorUid = "sophie",
            actorFirstName = "Sophie",
            createdAt = noon.minusSeconds(60),
        ),
    )
    val vm =
        PlanningViewModel(
            ownPlanning(AppointmentPlanningSource(appointments), auth),
            Clock.fixed(noon, zone),
            zone,
            SavedStateHandle(),
            authRepository = auth,
            notificationRepository = notifications,
        )
    compose.setContent {
      OncompanionTheme {
        PlanningScreen(
            NavigationActions(TestNavHostController(ApplicationProvider.getApplicationContext())),
            vm,
            onOpenAppointment = {},
            onOpenEvent = {},
            onOpenMedication = { _, _ -> },
        )
      }
    }

    compose.onNodeWithText("Blood test").assertIsDisplayed()
    compose.waitUntil { notifications.notificationsOf("patient").single().seen }
  }

  @Test
  fun screenConnectsCalendarAndBottomBarWithoutUnavailableActions() {
    val vm =
        PlanningViewModel(
            ownPlanning(FakePlanningRepository()),
            Clock.fixed(Instant.parse("2026-10-02T10:00:00Z"), zone),
            zone,
            SavedStateHandle(),
        )
    var selectedRoute: String? = null
    val navigation =
        object :
            NavigationActions(TestNavHostController(ApplicationProvider.getApplicationContext())) {
          override fun navigateToTab(route: String) {
            selectedRoute = route
          }
        }
    compose.setContent {
      OncompanionTheme {
        PlanningScreen(
            navigation,
            vm,
            onOpenAppointment = {},
            onOpenEvent = {},
            onOpenMedication = { _, _ -> },
        )
      }
    }
    compose.onNodeWithTag(C.Tag.planning_empty).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_add).assertDoesNotExist()
    val addHint =
        ApplicationProvider.getApplicationContext<Context>().getString(R.string.planning_empty_hint)
    compose.onNodeWithText(addHint).assertDoesNotExist()
    compose.onNodeWithTag(Tab.PLANNING.testTag).assertIsSelected()
    compose.onNodeWithTag(C.Tag.planningDay(date.minusDays(1).toString())).performClick()
    compose.runOnIdle { assertEquals(date.minusDays(1), vm.uiState.value.selectedDate) }
    compose.onNodeWithTag(C.Tag.planning_next).performClick()
    compose.runOnIdle {
      assertEquals(date.minusDays(1).plusWeeks(1), vm.uiState.value.selectedDate)
    }
    compose.onNodeWithTag(C.Tag.planning_previous).performClick()
    compose.onNodeWithTag(C.Tag.planning_today).performClick()
    compose.runOnIdle { assertEquals(date, vm.uiState.value.selectedDate) }
    compose.onNodeWithTag(Tab.OVERVIEW.testTag).performClick()
    compose.runOnIdle { assertEquals(Route.OVERVIEW, selectedRoute) }
  }

  @Test
  fun tappingAnEntryOpensItsOwnPage_includingTheExactMedication() {
    val timing = PlanningTiming.Timed(date.atTime(14, 0).atZone(zone).toInstant())
    val appointment = PlanningItem(PlanningSource.Appointment("a"), timing, "Consultation")
    val event = PlanningItem(PlanningSource.Event("e"), timing, "Workshop")
    val medication =
        PlanningItem(
            PlanningSource.Medication("p", "m"),
            PlanningTiming.DateOnly(date),
            "Medication",
        )
    val repository =
        FakePlanningRepository().apply { items.value = listOf(appointment, event, medication) }
    val vm =
        PlanningViewModel(
            ownPlanning(repository),
            Clock.fixed(date.atTime(10, 0).atZone(zone).toInstant(), zone),
            zone,
            SavedStateHandle(),
        )
    val openedAppointments = mutableListOf<String>()
    val openedEvents = mutableListOf<String>()
    val openedMedications = mutableListOf<Pair<String, String>>()
    val navigation =
        NavigationActions(TestNavHostController(ApplicationProvider.getApplicationContext()))
    compose.setContent {
      OncompanionTheme {
        PlanningScreen(
            navigation,
            vm,
            onOpenAppointment = { openedAppointments += it },
            onOpenEvent = { openedEvents += it },
            onOpenMedication = { p, m -> openedMedications += p to m },
        )
      }
    }

    compose.onNodeWithTag(C.Tag.planningItem(event.key)).performClick()
    compose.runOnIdle {
      assertEquals(listOf("e"), openedEvents)
      assertEquals(emptyList<String>(), openedAppointments)
    }
    compose.onNodeWithTag(C.Tag.planningItem(appointment.key)).performClick()
    compose.runOnIdle { assertEquals(listOf("a"), openedAppointments) }
    compose.onNodeWithTag(C.Tag.planningItem(medication.key)).performClick()
    compose.runOnIdle { assertEquals(listOf("p" to "m"), openedMedications) }
  }

  @Test
  fun screenRetriesRepositoryFailure() {
    val repository = FakePlanningRepository().apply { fail = true }
    val vm =
        PlanningViewModel(
            ownPlanning(repository),
            Clock.fixed(Instant.parse("2026-10-02T10:00:00Z"), zone),
            zone,
            SavedStateHandle(),
        )
    val navigation =
        NavigationActions(TestNavHostController(ApplicationProvider.getApplicationContext()))
    compose.setContent {
      OncompanionTheme {
        PlanningScreen(
            navigation,
            vm,
            onOpenAppointment = {},
            onOpenEvent = {},
            onOpenMedication = { _, _ -> },
        )
      }
    }
    compose.onNodeWithTag(C.Tag.planning_error).assertIsDisplayed()
    compose.runOnIdle { repository.fail = false }
    compose.onNodeWithTag(C.Tag.planning_retry).performClick()
    compose.onNodeWithTag(C.Tag.planning_empty).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_error).assertDoesNotExist()
  }

  @Test
  fun mixedSourceUpdatesReachTheScreenThroughTheViewModel() {
    val medication =
        PlanningItem(
            PlanningSource.Medication("p", "m"),
            PlanningTiming.DateOnly(date),
            "Medication",
            frequency = "Twice a day",
        )
    val event =
        PlanningItem(
            PlanningSource.Event("e"),
            PlanningTiming.Timed(date.atTime(14, 0).atZone(zone).toInstant()),
            "Workshop",
            "Geneva",
        )
    val repository = FakePlanningRepository().apply { items.value = listOf(event, medication) }
    val vm =
        PlanningViewModel(
            ownPlanning(repository),
            Clock.fixed(date.atTime(12, 0).atZone(zone).toInstant(), zone),
            zone,
            SavedStateHandle(),
        )
    val navigation =
        NavigationActions(TestNavHostController(ApplicationProvider.getApplicationContext()))
    compose.setContent {
      OncompanionTheme {
        PlanningScreen(
            navigation,
            vm,
            onOpenAppointment = {},
            onOpenEvent = {},
            onOpenMedication = { _, _ -> },
        )
      }
    }
    compose.onNodeWithText("Frequency: Twice a day").assertIsDisplayed()
    compose.onNodeWithText("Workshop").assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_add).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.planningItem(medication.key)).performClick()

    compose.runOnIdle { repository.items.value = listOf(medication.copy(frequency = "As needed")) }
    compose.onNodeWithText("Frequency: As needed").assertIsDisplayed()
    compose.onNodeWithText("Workshop").assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.planning_scheduled).assertDoesNotExist()
  }

  /** Checks appointment updates, retry and sign-out through the screen and its ViewModel. */
  @Test
  fun appointmentSourceUpdatesAgendaAndRetryRecoversReadFailure() {
    val auth = FakeAuthRepository()
    runTest { auth.signInWithGoogle("patient") }
    val uid = auth.currentUser!!.uid
    val appointments =
        FakeAppointmentRepository().apply { observeError = IllegalStateException("Read failed") }
    val vm =
        PlanningViewModel(
            ownPlanning(AppointmentPlanningSource(appointments), auth),
            Clock.fixed(date.atTime(12, 0).atZone(zone).toInstant(), zone),
            zone,
            SavedStateHandle(),
        )
    val navigation =
        NavigationActions(TestNavHostController(ApplicationProvider.getApplicationContext()))
    compose.setContent {
      OncompanionTheme {
        PlanningScreen(
            navigation,
            vm,
            onOpenAppointment = {},
            onOpenEvent = {},
            onOpenMedication = { _, _ -> },
        )
      }
    }
    compose.onNodeWithTag(C.Tag.planning_error).assertIsDisplayed()
    compose.runOnIdle { appointments.observeError = null }
    compose.onNodeWithTag(C.Tag.planning_retry).performClick()
    compose.onNodeWithTag(C.Tag.planning_empty).assertIsDisplayed()
    compose.runOnIdle {
      appointments.seed(
          uid,
          Appointment(
              id = "consultation",
              title = "Oncology consultation",
              scheduledAt = date.atTime(14, 0).atZone(zone).toInstant(),
              type = AppointmentType.CONSULTATION,
              location = "HUG",
          ),
      )
    }
    compose.onNodeWithText("Oncology consultation").assertIsDisplayed()
    compose.onNodeWithText("HUG", substring = true).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_empty).assertDoesNotExist()
    compose.runOnIdle {
      appointments.seed(
          uid,
          Appointment(
              id = "treatment",
              title = "Treatment appointment",
              scheduledAt = date.atTime(15, 0).atZone(zone).toInstant(),
              type = AppointmentType.TREATMENT,
          ),
      )
    }
    compose.onNodeWithText("Treatment appointment").assertIsDisplayed()
    compose.runOnIdle {
      appointments.failActiveObservations(IllegalStateException("Live read failed"))
    }
    compose.onNodeWithTag(C.Tag.planning_error).assertIsDisplayed()
    compose.runOnIdle { auth.signOut() }
    compose.onNodeWithText("Oncology consultation").assertDoesNotExist()
    compose.onNodeWithText("Treatment appointment").assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.planning_empty).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.planning_error).assertDoesNotExist()
  }

  @Test
  fun aDoseTickedInPlanning_isSavedForTheOverview_andShowsOnItsRow() {
    // A dose ticked in Planning is saved where the Overview reads it, and shows on the row
    val auth = FakeAuthRepository { AuthUser(it) }
    runTest { auth.signInWithGoogle("patient") }
    val medications = FakeMedicationRepository()
    val medication = Medication("m", "p", "Ondansetron", "8 mg", "Twice a day", date, 10)
    runTest {
      medications.addPrescription(
          "patient",
          Prescription("p", prescribedOn = date, medications = listOf(medication)),
      )
    }
    val doses = FakeTakenDosesRepository()
    val vm =
        PlanningViewModel(
            ownPlanning(ObservePlanning(MedicationPlanningSource(medications)), auth),
            Clock.fixed(date.atTime(12, 0).atZone(zone).toInstant(), zone),
            zone,
            SavedStateHandle(),
            authRepository = auth,
            takenDosesRepository = doses,
        )
    compose.setContent {
      OncompanionTheme {
        PlanningScreen(
            NavigationActions(TestNavHostController(ApplicationProvider.getApplicationContext())),
            vm,
            onOpenAppointment = {},
            onOpenEvent = {},
            onOpenMedication = { _, _ -> },
        )
      }
    }
    val key = vm.uiState.value.untimedItems.single().key

    compose.onNodeWithTag(C.Tag.overviewDoseButton(key)).performClick()

    compose.onNodeWithText("Twice a day").assertIsDisplayed()
    compose.onNodeWithText("1 of 2").assertIsDisplayed()
    compose.runOnIdle {
      assertEquals(listOf(FakeTakenDosesRepository.Write("patient", date, "m", 1)), doses.writes)
    }
  }
}
