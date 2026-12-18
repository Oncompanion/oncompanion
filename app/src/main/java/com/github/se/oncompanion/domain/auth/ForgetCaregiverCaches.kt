// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.domain.auth

import com.github.se.oncompanion.model.carecircle.LastOpenedProvider
import com.github.se.oncompanion.model.medication.SeenPrescriptionsProvider
import com.github.se.oncompanion.model.notification.ClearedNotificationsProvider

/**
 * Removes care-circle activity IDs from local caches before the session can reopen: the caregiver's
 * and the "Your circle" notifications the patient cleared.
 */
fun interface CaregiverCacheCleanup {
  /** Clears [ownerUid]'s local records, or every owner when recovery has no saved identity. */
  fun clear(ownerUid: String?)
}

/** Resolves installed stores at cleanup time, including recovery before a screen is opened. */
object ForgetCaregiverCaches : CaregiverCacheCleanup {
  override fun clear(ownerUid: String?) {
    LastOpenedProvider.store.clear(ownerUid)
    SeenPrescriptionsProvider.store.clear(ownerUid)
    ClearedNotificationsProvider.store.forget(ownerUid)
  }
}
