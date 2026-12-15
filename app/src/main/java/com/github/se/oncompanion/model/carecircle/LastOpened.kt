// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.carecircle

import java.time.Instant
import kotlinx.coroutines.flow.Flow

/**
 * When a caregiver last had each person's day open, as the server's time of the newest entry or
 * prescription answer they saw there: what the person logged or answered since is "new" in "Whose
 * care?". The app keeps it on Firestore ([LastOpenedFirestore]), under the caregiver's own account,
 * so it is the same on every phone.
 */
interface LastOpened {

  /**
   * When [caregiverUid] last had each person's day open, by patient uid, now and at each change.
   */
  fun observe(caregiverUid: String): Flow<Map<String, Instant>>

  /**
   * [caregiverUid] had [patientUid]'s day open at [at]. A time before the one remembered is
   * ignored: a phone clock behind the server's must not make what was seen new again.
   */
  fun markOpened(caregiverUid: String, patientUid: String, at: Instant)

  /**
   * Forgets [caregiverUid]'s process cache, or all owners when unknown; never deletes server data.
   */
  fun clear(caregiverUid: String?)

  companion object {
    /**
     * How a store tells one caregiver's time for one person from another's. A uid never holds a
     * "/": it names a Firestore document (`/users/{uid}`).
     */
    fun key(caregiverUid: String, patientUid: String) = "$caregiverUid/$patientUid"
  }
}

/**
 * Holds the [LastOpened] the app uses, so ViewModels name the interface and never the Firestore
 * implementation. Tests replace [store] with a fake.
 */
object LastOpenedProvider {
  /** Firestore by default; Firebase is only reached when the store is first used. */
  @Volatile var store: LastOpened = LastOpenedFirestore()
}
