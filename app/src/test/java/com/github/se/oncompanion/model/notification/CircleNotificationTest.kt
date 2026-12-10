// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.notification

import com.github.se.oncompanion.model.carecircle.CarePermission
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Tests what [CircleNotification] derives from what the server stored. */
class CircleNotificationTest {

  private fun added(itemId: String) =
      CircleNotification(
          kind = NotificationKind.PRESCRIPTION_ADDED,
          itemId = itemId,
          actorUid = "bob-uid",
          actorFirstName = "Bob",
          createdAt = Instant.parse("2026-11-17T09:00:00Z"),
      )

  /** One addition or decision has one ID, so the server can't store it twice. */
  @Test
  fun itsIdIsTheKindAndTheItem() {
    assertEquals("PRESCRIPTION_ADDED_presc-1", added("presc-1").id)
  }

  /**
   * The section isn't stored: it follows from the kind, so the two never disagree. A note belongs
   * to none: any member may send one, and no tab lists it.
   */
  @Test
  fun eachKindBelongsToTheSectionOfItsItem() {
    val cases =
        mapOf<NotificationKind, CarePermission?>(
            NotificationKind.PRESCRIPTION_ADDED to CarePermission.PRESCRIPTIONS,
            NotificationKind.SYMPTOM_LOGGED to CarePermission.SYMPTOMS,
            NotificationKind.APPOINTMENT_ADDED to CarePermission.PLANNING,
            NotificationKind.EVENT_CONFIRMED to CarePermission.EVENTS,
            NotificationKind.NOTE_SENT to null,
            NotificationKind.PRESCRIPTION_EDITED to CarePermission.PRESCRIPTIONS,
            NotificationKind.SYMPTOM_EDITED to CarePermission.SYMPTOMS,
            NotificationKind.APPOINTMENT_EDITED to CarePermission.PLANNING,
            NotificationKind.PRESCRIPTION_DELETED to CarePermission.PRESCRIPTIONS,
            NotificationKind.SYMPTOM_DELETED to CarePermission.SYMPTOMS,
            NotificationKind.APPOINTMENT_DELETED to CarePermission.PLANNING,
            NotificationKind.REGISTRATION_REMOVED to CarePermission.EVENTS,
        )
    assertEquals(NotificationKind.entries.toSet(), cases.keys)
    for ((kind, section) in cases) {
      assertEquals("$kind", section, added("item-1").copy(kind = kind).section)
    }
  }

  /**
   * What the caregiver did, as firestore.rules' kinds() says it, and whether the same item can be
   * news again: a newer edit, a registration confirmed or removed again. An addition and a deletion
   * happen once.
   */
  @Test
  fun eachKind_saysWhatWasDone_andWhetherItCanBeNewsAgain() {
    val added = NotificationAction.ADDED
    val edited = NotificationAction.EDITED
    val deleted = NotificationAction.DELETED
    val cases =
        mapOf(
            NotificationKind.PRESCRIPTION_ADDED to (added to false),
            NotificationKind.SYMPTOM_LOGGED to (added to false),
            NotificationKind.APPOINTMENT_ADDED to (added to false),
            NotificationKind.EVENT_CONFIRMED to (added to true),
            NotificationKind.NOTE_SENT to (added to false),
            NotificationKind.PRESCRIPTION_EDITED to (edited to true),
            NotificationKind.SYMPTOM_EDITED to (edited to true),
            NotificationKind.APPOINTMENT_EDITED to (edited to true),
            NotificationKind.PRESCRIPTION_DELETED to (deleted to false),
            NotificationKind.SYMPTOM_DELETED to (deleted to false),
            NotificationKind.APPOINTMENT_DELETED to (deleted to false),
            NotificationKind.REGISTRATION_REMOVED to (NotificationAction.REMOVED to true),
        )
    assertEquals(NotificationKind.entries.toSet(), cases.keys)
    for ((kind, expected) in cases) {
      assertEquals("$kind", expected, kind.action to kind.canBeSentAgain)
    }
  }

  /** The app refuses what the rules would: a blank or too long name, a blank item. */
  @Test
  fun isValid_mirrorsTheRules() {
    val cases =
        listOf(
            added("presc-1") to true,
            added("presc-1").copy(actorFirstName = "a".repeat(50)) to true,
            added("presc-1").copy(actorFirstName = " ") to false,
            added("presc-1").copy(actorFirstName = "a".repeat(51)) to false,
            added(" ") to false,
            added("presc-1").copy(actorUid = "") to false,
        )
    for ((notification, expected) in cases) {
      assertEquals(notification.toString(), expected, notification.isValid())
    }
  }

  /**
   * Only a deletion copies its item's title and date, and it needs both: the patient will no longer
   * find the item to read them.
   */
  @Test
  fun isValid_wantsATitleAndADate_onlyForADeletion() {
    val date = Instant.parse("2026-10-08T08:00:00Z")
    val deleted =
        added("appt-1")
            .copy(
                kind = NotificationKind.APPOINTMENT_DELETED,
                title = listOf("Blood test"),
                date = date,
            )
    val cases =
        listOf(
            deleted to true,
            deleted.copy(title = emptyList()) to false,
            deleted.copy(title = listOf(" ")) to false,
            deleted.copy(date = null) to false,
            added("presc-1").copy(title = listOf("Ondansetron")) to false,
            added("presc-1").copy(date = date) to false,
            deleted.copy(kind = NotificationKind.APPOINTMENT_EDITED) to false,
            deleted.copy(kind = NotificationKind.REGISTRATION_REMOVED) to false,
        )
    for ((notification, expected) in cases) {
      assertEquals(notification.toString(), expected, notification.isValid())
    }
  }

  @Test
  fun isValid_acceptsAnEmptyName_onlyForADeletedSymptomsUnnamedOther() {
    val symptom =
        added("symptom-1")
            .copy(
                kind = NotificationKind.SYMPTOM_DELETED,
                date = Instant.parse("2026-10-08T08:00:00Z"),
            )
    val cases =
        listOf(
            listOf("OTHER", "NAUSEA", "") to true,
            listOf("NAUSEA", "OTHER", "") to true,
            listOf("NAUSEA", "OTHER", "Hiccups") to true,
            // A name is never only spaces, and "" is the name of "Other" only
            listOf("NAUSEA", "OTHER", " ") to false,
            listOf("NAUSEA", "") to false,
            listOf("OTHER", "", "") to false,
            listOf("") to false,
        )
    for ((title, expected) in cases) {
      assertEquals(title.toString(), expected, symptom.copy(title = title).isValid())
    }
    // Another kind's title has no name of "Other"
    assertFalse(
        symptom
            .copy(kind = NotificationKind.APPOINTMENT_DELETED, title = listOf("OTHER", ""))
            .isValid()
    )
  }
}
