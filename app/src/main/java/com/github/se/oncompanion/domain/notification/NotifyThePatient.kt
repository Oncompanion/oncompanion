// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.domain.notification

import android.util.Log
import com.github.se.oncompanion.model.notification.CircleNotification
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.model.notification.NotificationRepository
import com.github.se.oncompanion.model.notification.NotificationRepositoryProvider
import java.time.Instant
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

/**
 * Tells a patient what a caregiver just did for them (added a prescription, logged a symptom, added
 * an appointment, confirmed an event registration), so it shows in their "Your circle" sheet.
 *
 * Sent right after the item is saved, as its own write: the server applies a phone's writes in
 * order, and its rules only accept a notification about an item it already has. The item is saved
 * whatever happens here: a notification that can't be written is only logged, as the repository
 * does when the server refuses one, so the caregiver's save never fails because of it. A caller
 * that saves the item through a suspending call goes through [saveThenNotify], so that closing the
 * screen between the two can't leave the item without its notification.
 *
 * @property notificationRepository where the notification is written
 */
class NotifyThePatient(
    private val notificationRepository: NotificationRepository =
        NotificationRepositoryProvider.repository
) {

  /**
   * Saves an item with [save], which returns its ID, then tells [patientUid] that the caregiver
   * [caregiverUid], named [caregiverFirstName], did [kind] about it, and returns the ID. Once
   * [save] starts, neither step is interrupted, even if the caller is cancelled (the caregiver
   * closes the form while it saves): the item is written before [save] returns, so stopping in
   * between would leave it without its notification. The cancellation then takes effect once both
   * are written. A save that fails throws, and nobody is notified; so does a save that signing out
   * stops, as signing out cancels the save itself.
   */
  suspend fun saveThenNotify(
      patientUid: String,
      kind: NotificationKind,
      caregiverUid: String,
      caregiverFirstName: String,
      save: suspend () -> String,
  ): String {
    // Caught inside and thrown again outside, so the caller gets the very same exception
    val saved =
        withContext(NonCancellable) {
          runCatching {
            val itemId = save()
            invoke(patientUid, kind, itemId, caregiverUid, caregiverFirstName)
            itemId
          }
        }
    return saved.getOrThrow()
  }

  /**
   * Tells [patientUid] that the caregiver [caregiverUid], named [caregiverFirstName], did [kind]
   * about their item [itemId], already saved. Returns once the notification is saved on the device,
   * also offline. Once started it isn't interrupted, even if the caller is cancelled (the caregiver
   * closes the form right after saving): the cancellation then takes effect once it is written.
   */
  suspend operator fun invoke(
      patientUid: String,
      kind: NotificationKind,
      itemId: String,
      caregiverUid: String,
      caregiverFirstName: String,
  ) {
    // The item is already saved: closing the screen now must not lose its notification. A
    // cancellation is caught inside and thrown again outside; any other failure is only logged
    val failure: Exception? =
        withContext(NonCancellable) {
          try {
            notificationRepository.notify(
                patientUid,
                CircleNotification(
                    kind = kind,
                    itemId = itemId,
                    actorUid = caregiverUid,
                    actorFirstName = caregiverFirstName,
                    // Ignored: the server sets it
                    createdAt = Instant.now(),
                ),
            )
            null
          } catch (e: Exception) {
            e
          }
        }
    if (failure is CancellationException) throw failure
    // Not the message: it can hold the document path
    if (failure != null) {
      Log.w(TAG, "Couldn't notify the patient of $kind $itemId: ${failure.javaClass.simpleName}")
    }
  }

  private companion object {
    const val TAG = "NotifyThePatient"
  }
}
