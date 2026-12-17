// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.domain.auth

import com.github.se.oncompanion.model.carecircle.LastOpenedProvider
import com.github.se.oncompanion.model.medication.SeenPrescriptionsProvider

/** Removes caregiver activity IDs from local caches before the session can reopen. */
fun interface CaregiverCacheCleanup {
  /** Clears [ownerUid]'s local records, or every owner when recovery has no saved identity. */
  fun clear(ownerUid: String?)
}

/** Resolves installed stores at cleanup time, including recovery before a screen is opened. */
object ForgetCaregiverCaches : CaregiverCacheCleanup {
  override fun clear(ownerUid: String?) {
    LastOpenedProvider.store.clear(ownerUid)
    SeenPrescriptionsProvider.store.clear(ownerUid)
  }
}
