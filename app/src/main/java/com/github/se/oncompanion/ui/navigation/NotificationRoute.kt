// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.ui.navigation

import com.github.se.oncompanion.domain.notification.CircleItem
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.medication.PrescriptionConfirmation
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.NotificationAction

/**
 * Where tapping this notification leads, given its [item] as it is now, or `null` if it no longer
 * exists. It is decided at the tap, not when the notification was sent: the notification stays in
 * the "Your circle" sheet for days, and the patient may have reviewed the prescription elsewhere
 * since.
 *
 * An addition, an edit or a removed registration opens its item, by its section. A prescription
 * still waiting opens its review form. Otherwise its page shows it as it is now, or that it doesn't
 * exist anymore when it was rejected or deleted: never a review that is over. The tap only opens a
 * screen; confirming or rejecting stays the patient's choice in the form.
 *
 * Any other item opens its page, which shows it as it is now, or a message when it can't be found
 * (deleted), so [item] only matters for a prescription. A removed registration opens its event,
 * which stays in the catalogue. A deletion's item and a note have no page: their card shows it all,
 * so they lead nowhere (`null`).
 */
fun CircleNotification.route(item: CircleItem?): String? =
    if (kind.action == NotificationAction.DELETED) null
    else
        when (section) {
          CarePermission.PRESCRIPTIONS ->
              if (
                  (item as? CircleItem.OfPrescription)?.prescription?.confirmation ==
                      PrescriptionConfirmation.PENDING
              ) {
                Screen.prescriptionEdit(itemId)
              } else Screen.prescriptionDetail(itemId)
          CarePermission.SYMPTOMS -> Screen.symptomDetail(itemId)
          CarePermission.PLANNING -> Screen.appointmentDetail(itemId)
          CarePermission.EVENTS -> Screen.eventDetail(itemId)
          null -> null
        }
