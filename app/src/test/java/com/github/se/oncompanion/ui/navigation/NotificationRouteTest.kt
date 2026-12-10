// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.navigation

import com.github.se.oncompanion.domain.notification.CircleItem
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.medication.PrescriptionConfirmation
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.NotificationKind
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Tests of where tapping a notification leads: the review of a prescription while it waits, its
 * page otherwise, and the page of any other item.
 */
class NotificationRouteTest {

  private val added =
      CircleNotification(
          kind = NotificationKind.PRESCRIPTION_ADDED,
          itemId = "presc-1",
          actorUid = "sam",
          actorFirstName = "Sam",
          createdAt = Instant.EPOCH,
      )

  private fun prescription(confirmation: PrescriptionConfirmation) =
      Prescription(
          id = "presc-1",
          prescribedOn = LocalDate.of(2026, 11, 23),
          medications = emptyList(),
          addedBy = "sam",
          addedByName = "Sam",
          confirmation = confirmation,
      )

  @Test
  fun anAddedPrescription_opensTheReviewOnlyWhileItWaits_elseItsPage() {
    // The prescription as it is when the patient taps, and where the tap leads
    val cases =
        listOf(
            prescription(PrescriptionConfirmation.PENDING) to Screen.prescriptionEdit("presc-1"),
            // Reviewed meanwhile, e.g. on another phone: its page shows it as it is now
            prescription(PrescriptionConfirmation.CONFIRMED) to
                Screen.prescriptionDetail("presc-1"),
            // Rejected or deleted: its page says it doesn't exist anymore
            prescription(PrescriptionConfirmation.REJECTED) to Screen.prescriptionDetail("presc-1"),
            null to Screen.prescriptionDetail("presc-1"),
        )
    for ((current, expected) in cases) {
      assertEquals(
          "${current?.confirmation}",
          expected,
          added.route(current?.let(CircleItem::OfPrescription)),
      )
    }
  }

  @Test
  fun theOtherKinds_openTheirItemsPage() {
    val cases =
        listOf(
            NotificationKind.SYMPTOM_LOGGED to Screen.symptomDetail("item-1"),
            NotificationKind.APPOINTMENT_ADDED to Screen.appointmentDetail("item-1"),
            NotificationKind.EVENT_CONFIRMED to Screen.eventDetail("item-1"),
        )
    for ((kind, expected) in cases) {
      assertEquals("$kind", expected, added.copy(kind = kind, itemId = "item-1").route(null))
    }
  }

  /**
   * An edit opens its item's page as an addition does, a prescription waiting for the patient its
   * review; a removed registration opens its event, which still exists in the catalogue.
   */
  @Test
  fun anEditOrARemoval_opensItsItem_asAnAdditionDoes() {
    val cases =
        listOf(
            NotificationKind.SYMPTOM_EDITED to Screen.symptomDetail("item-1"),
            NotificationKind.APPOINTMENT_EDITED to Screen.appointmentDetail("item-1"),
            NotificationKind.PRESCRIPTION_EDITED to Screen.prescriptionDetail("item-1"),
            NotificationKind.REGISTRATION_REMOVED to Screen.eventDetail("item-1"),
        )
    for ((kind, expected) in cases) {
      assertEquals("$kind", expected, added.copy(kind = kind, itemId = "item-1").route(null))
    }
    val waiting = prescription(PrescriptionConfirmation.PENDING)
    assertEquals(
        Screen.prescriptionEdit("presc-1"),
        added
            .copy(kind = NotificationKind.PRESCRIPTION_EDITED)
            .route(CircleItem.OfPrescription(waiting)),
    )
  }

  /** A deleted item has no page left: its card says what it was. */
  @Test
  fun aDeletion_leadsNowhere() {
    val deletions =
        listOf(
            NotificationKind.SYMPTOM_DELETED,
            NotificationKind.APPOINTMENT_DELETED,
            NotificationKind.PRESCRIPTION_DELETED,
        )
    for (kind in deletions) assertNull("$kind", added.copy(kind = kind).route(null))
  }

  /** A note has no page: its card shows it all. */
  @Test
  fun aNote_leadsNowhere() {
    assertNull(added.copy(kind = NotificationKind.NOTE_SENT, itemId = "note-1").route(null))
  }
}
