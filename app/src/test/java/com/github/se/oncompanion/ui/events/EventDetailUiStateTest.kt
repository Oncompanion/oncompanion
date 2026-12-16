// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.events

import com.github.se.oncompanion.model.event.Event
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

/** Tests of what [EventDetailUiState] lets the patient and a caregiver do with an event. */
class EventDetailUiStateTest {

  private val noWebsite =
      Event(
          id = "yoga",
          title = "Gentle yoga",
          place = "Geneva",
          startDateTime = LocalDateTime.of(2026, 10, 3, 10, 0),
          summary = "Summary",
          description = "Description",
      )

  /** Someone looking at the page: the patient, or a caregiver with what the patient allows. */
  private enum class Viewer(
      val caregiverOf: String?,
      val canConfirm: Boolean = false,
      val canRemove: Boolean = false,
  ) {
    PATIENT(null),
    LOOKS_ONLY("Alex"),
    CONFIRMS("Alex", canConfirm = true),
    CONFIRMS_AND_REMOVES("Alex", canConfirm = true, canRemove = true),
    // Removing without confirming isn't enough to act
    REMOVES_ONLY("Alex", canRemove = true),
  }

  private fun stateFor(viewer: Viewer, registration: RegistrationStatus) =
      EventDetailUiState(
          event = noWebsite,
          isLoading = false,
          registration = registration,
          caregiverCanConfirm = viewer.canConfirm,
          caregiverCanRemove = viewer.canRemove,
      )

  /** The viewers for whom [rule] holds in the state [registration]. */
  private fun viewersWho(
      registration: RegistrationStatus,
      rule: EventDetailUiState.(String?) -> Boolean,
  ) = Viewer.entries.filter { stateFor(it, registration).rule(it.caregiverOf) }.toSet()

  @Test
  fun onlyACaregiverWhoCantConfirm_isReadOnly() {
    for (status in RegistrationStatus.entries) {
      assertEquals(
          "$status",
          setOf(Viewer.LOOKS_ONLY, Viewer.REMOVES_ONLY),
          viewersWho(status) { isReadOnly(it) },
      )
    }
  }

  @Test
  fun thePatient_andACaregiverAllowedToConfirmAndRemove_canRemove() {
    for (status in RegistrationStatus.entries) {
      assertEquals(
          "$status",
          setOf(Viewer.PATIENT, Viewer.CONFIRMS_AND_REMOVES),
          viewersWho(status) { canRemove(it) },
      )
    }
  }

  @Test
  fun withoutAWebsite_theActionsDependOnTheRegistrationAndTheViewer() {
    val canConfirm = setOf(Viewer.PATIENT, Viewer.CONFIRMS, Viewer.CONFIRMS_AND_REMOVES)
    val expected =
        mapOf(
            RegistrationStatus.LOADING to emptySet(),
            RegistrationStatus.CAN_CONFIRM to canConfirm,
            RegistrationStatus.CONFIRMED to setOf(Viewer.PATIENT, Viewer.CONFIRMS_AND_REMOVES),
            RegistrationStatus.CLOSED to canConfirm,
            RegistrationStatus.ERROR to canConfirm,
            RegistrationStatus.NOT_SHARED to emptySet(),
            RegistrationStatus.HIDDEN to emptySet(),
        )
    val actual =
        RegistrationStatus.entries.associateWith { status ->
          viewersWho(status) { hasActions(noWebsite, it) }
        }
    assertEquals(expected, actual)
  }

  @Test
  fun aWebsite_isAnActionForEveryone_inEveryState() {
    val website = noWebsite.copy(websiteUrl = "https://example.org/yoga")
    for (status in RegistrationStatus.entries) {
      assertEquals(
          "$status",
          Viewer.entries.toSet(),
          viewersWho(status) { hasActions(website, it) },
      )
    }
  }
}
