// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.appointment.*
import com.github.se.oncompanion.model.event.Event
import com.github.se.oncompanion.model.medication.*
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.appointment.*
import com.github.se.oncompanion.ui.common.DeletePhase
import com.github.se.oncompanion.ui.events.*
import com.github.se.oncompanion.ui.navigation.BottomNavigationBar
import com.github.se.oncompanion.ui.navigation.Tab
import com.github.se.oncompanion.ui.prescription.*
import com.github.se.oncompanion.ui.theme.OncompanionTheme
import java.time.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Large-text actions, recorded content and pickers on care screens. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CareScreensLargeTextTest {
  @get:Rule val compose = createComposeRule()
  private val day = LocalDate.of(2026, 11, 10)
  private val appointment =
      Appointment(
          "visit",
          "Follow-up consultation",
          Instant.parse("2026-11-10T09:00:00Z"),
          AppointmentType.CONSULTATION,
          "Hospital outpatient department",
          "Bring the appointment documents",
      )
  private val event =
      Event(
          "yoga",
          "Gentle yoga for patients",
          "Wellness center",
          LocalDateTime.of(2026, 11, 10, 10, 0),
          summary = "A relaxing session adapted to people in treatment.",
          description = "Session details",
      )

  private fun show(content: @Composable () -> Unit) {
    compose.setContent {
      CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
        OncompanionTheme(darkTheme = false, content = content)
      }
    }
  }

  private fun action(tag: String): SemanticsNodeInteraction {
    val node = compose.onNodeWithTag(tag)
    if (
        compose
            .onAllNodes(hasTestTag(tag) and hasAnyAncestor(hasScrollAction()))
            .fetchSemanticsNodes()
            .isNotEmpty()
    )
        node.performScrollTo()
    node.assertIsFullyVisible()
    val texts =
        compose.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult) and
                (hasTestTag(tag) or hasAnyAncestor(hasTestTag(tag))),
            useUnmergedTree = true,
        )
    for (index in 0 until texts.fetchSemanticsNodes().size) texts[index].assertTextIsNotClipped()
    return node
  }

  private fun form(
      onSave: () -> Unit = {},
      onBack: () -> Unit = {},
      onDate: (LocalDate) -> Unit = {},
      onTime: (LocalTime) -> Unit = {},
      onReminder: (AppointmentReminder) -> Unit = {},
  ) {
    show {
      AppointmentFormContent(
          state =
              AppointmentFormUiState(day, ZoneId.of("Europe/Zurich"))
                  .copy(title = "Follow-up", time = LocalTime.NOON),
          onTitleChange = {},
          onDateChange = onDate,
          onTimeChange = onTime,
          onLocationChange = {},
          onTypeChange = {},
          onNotesChange = {},
          onOffsetChange = {},
          onSave = onSave,
          onErrorShown = {},
          onBack = onBack,
          onReminderChange = onReminder,
      )
    }
  }

  private fun formActions(keyboardHeight: Int) {
    var saves = 0
    var backs = 0
    form(onSave = { saves++ }, onBack = { backs++ })
    action(C.Tag.appointment_back).performClick()
    compose.showKeyboard(keyboardHeight)
    for (tag in
        listOf(
            C.Tag.appointment_title,
            C.Tag.appointment_date,
            C.Tag.appointment_time,
            C.Tag.appointment_location,
            C.Tag.appointment_notes,
            C.Tag.appointment_save,
        )) {
      action(tag).assertIsAboveKeyboard(keyboardHeight)
    }
    compose.assertNoTextIsClipped()
    action(C.Tag.appointment_save).performClick()
    assertEquals(1, saves)
    assertEquals(1, backs)
  }

  @Test
  @Config(qualifiers = PHONE)
  fun portraitFormAt200Percent_keepsFieldsAndSaveAboveKeyboard() = formActions(600)

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscapeFormAt200Percent_keepsFieldsAndSaveAboveKeyboard() = formActions(240)

  @Test
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun datePickerAt200Percent_keepsBothActionsReachable() {
    var picked: LocalDate? = null
    form(onDate = { picked = it })
    action(C.Tag.appointment_date).performClick()
    action(C.Tag.appointment_confirm).performClick()
    assertEquals(day, picked)
    action(C.Tag.appointment_date).performClick()
    action(C.Tag.appointment_cancel).performClick()
    compose.onNodeWithTag(C.Tag.appointment_picker).assertDoesNotExist()
  }

  @Test
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun timePickerAt200Percent_keepsInputAndBothActionsReachable() {
    var picked: LocalTime? = null
    form(onTime = { picked = it })
    action(C.Tag.appointment_time).performClick()
    val dialogTexts =
        compose.onAllNodes(
            SemanticsMatcher.keyIsDefined(SemanticsActions.GetTextLayoutResult) and
                hasAnyAncestor(isDialog()),
            useUnmergedTree = true,
        )
    for (index in 0 until dialogTexts.fetchSemanticsNodes().size) dialogTexts[index]
        .assertTextIsNotClipped()
    action(C.Tag.appointment_confirm).performClick()
    assertEquals(LocalTime.NOON, picked)
    action(C.Tag.appointment_time).performClick()
    action(C.Tag.appointment_cancel).performClick()
    compose.onNodeWithTag(C.Tag.appointment_picker).assertDoesNotExist()
  }

  @Test
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun reminderPickerAt200Percent_keepsEveryChoiceAndCancelReachable() {
    var picked: AppointmentReminder? = null
    form(onReminder = { picked = it })
    for (choice in AppointmentReminder.entries) {
      action(C.Tag.appointment_reminder).performClick()
      action(C.Tag.appointment_reminder_cancel)
      val option = action(C.Tag.appointmentReminder(choice.name))
      compose.assertNoTextIsClipped()
      option.performClick()
      assertEquals(choice, picked)
    }
    action(C.Tag.appointment_reminder).performClick()
    action(C.Tag.appointment_reminder_cancel).performClick()
    compose.onNodeWithTag(C.Tag.appointment_reminder_dialog).assertDoesNotExist()
  }

  private fun detailActions() {
    var edits = 0
    var deletes = 0
    var summaries = 0
    var backs = 0
    show {
      AppointmentDetailContent(
          AppointmentDetailUiState.Loaded(appointment),
          { backs++ },
          {},
          onEdit = { edits++ },
          onDelete = { deletes++ },
          onOpenSummary = { summaries++ },
      )
    }
    for (text in listOf(appointment.title, appointment.location!!, appointment.notes!!)) {
      compose.onNodeWithText(text).performScrollTo().assertIsFullyVisible()
      compose.onNodeWithText(text, useUnmergedTree = true).assertTextIsNotClipped()
    }
    action(C.Tag.appointment_summary_card).performClick()
    action(C.Tag.appointment_detail_edit_button).performClick()
    action(C.Tag.appointment_detail_delete_button).performClick()
    compose.assertNoTextIsClipped()
    compose.onNodeWithTag(C.Tag.appointment_back).assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.appointment_back).performClick()
    assertEquals(1, edits)
    assertEquals(1, deletes)
    assertEquals(1, summaries)
    assertEquals(1, backs)
  }

  @Test
  @Config(qualifiers = PHONE)
  fun portraitAppointmentAt200Percent_keepsRecordedFieldsAndActionsReachable() = detailActions()

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscapeAppointmentAt200Percent_keepsRecordedFieldsAndActionsReachable() = detailActions()

  @Test
  @Config(qualifiers = SMALL_LANDSCAPE_PHONE)
  fun appointmentDeleteAt200Percent_keepsConfirmAndCancelReachable() {
    var confirms = 0
    var cancels = 0
    show {
      AppointmentDetailContent(
          AppointmentDetailUiState.Loaded(appointment, DeletePhase.FAILED),
          {},
          {},
          onConfirmDelete = { confirms++ },
          onCancelDelete = { cancels++ },
          caregiverOf = "Anne",
      )
    }
    action(C.Tag.appointment_delete_confirm).performClick()
    action(C.Tag.appointment_delete_cancel).performClick()
    compose.assertNoTextIsClipped()
    assertEquals(1, confirms)
    assertEquals(1, cancels)
  }

  private fun eventsActions() {
    var state by mutableStateOf(EventsUiState(isLoading = false, hasError = true))
    var retries = 0
    var opened = ""
    show {
      EventsContent(
          state,
          { retries++ },
          onEventClick = { opened = it.id },
          bottomBar = { BottomNavigationBar(selectedTab = Tab.EVENTS, onTabSelected = {}) },
      )
    }
    action(C.Tag.events_retry).performClick()
    compose.assertNoTextIsClipped()
    compose.runOnIdle { state = state.copy(events = listOf(event), hasError = false) }
    compose
        .onNodeWithTag(C.Tag.events_list)
        .performScrollToNode(hasTestTag(C.Tag.eventCard(event.id)))
    compose.onNodeWithText(event.title, useUnmergedTree = true).assertIsFullyVisible()
    compose.onNodeWithText(event.title, useUnmergedTree = true).assertTextIsNotClipped()
    compose.onNodeWithTag(C.Tag.eventCard(event.id)).performClick()
    assertEquals(event.id, opened)
    compose.runOnIdle { state = state.copy(hasError = true) }
    action(C.Tag.events_refresh_retry).performClick()
    assertEquals(2, retries)
    compose.runOnIdle { state = EventsUiState(isLoading = false) }
    compose.onNodeWithText("No events yet").assertIsFullyVisible()
    compose.onNodeWithText("Events organized by the Ligue will appear here.").assertIsFullyVisible()
    compose.assertNoTextIsClipped()
  }

  @Test
  @Config(qualifiers = PHONE)
  fun portraitEventsAt200Percent_keepsCardsAndRetryReachable() = eventsActions()

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscapeEventsAt200Percent_keepsCardsAndRetryReachable() = eventsActions()

  private fun medicationActions() {
    val medication =
        Medication(
            "m",
            "p",
            "Recorded medication name",
            "One tablet",
            "As recorded on the prescription",
            day,
            5,
        )
    val prescription = Prescription("p", "Dr. Example", day, listOf(medication))
    var state by
        mutableStateOf<MedicationDetailUiState>(
            MedicationDetailUiState.Loaded(medication, prescription, today = day)
        )
    var opened = ""
    var retries = 0
    var backs = 0
    show { MedicationDetailContent(state, { backs++ }, { retries++ }, { opened = it }) }
    compose.onNodeWithText(medication.name).performScrollTo().assertIsFullyVisible()
    action(C.Tag.medication_detail_prescription).performClick()
    compose.assertNoTextIsClipped()
    assertEquals("p", opened)
    compose.runOnIdle { state = MedicationDetailUiState.Error }
    action(C.Tag.medication_detail_retry).performClick()
    compose.assertNoTextIsClipped()
    compose.onNodeWithTag(C.Tag.medication_detail_back).assertIsFullyVisible()
    compose.onNodeWithTag(C.Tag.medication_detail_back).performClick()
    assertEquals(1, retries)
    assertEquals(1, backs)
  }

  @Test
  @Config(qualifiers = PHONE)
  fun portraitMedicationAt200Percent_keepsPrescriptionAndRetryReachable() = medicationActions()

  @Test
  @Config(qualifiers = LANDSCAPE_PHONE)
  fun landscapeMedicationAt200Percent_keepsPrescriptionAndRetryReachable() = medicationActions()
}
