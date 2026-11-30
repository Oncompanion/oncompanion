// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.carecircle

import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * When a caregiver last had each person's day open, as the server's time of the newest entry they
 * saw there: what the person logged since is "new" in "Whose care?". The app keeps it on Firestore
 * ([LastOpenedFirestore]), under the caregiver's own account, so it is the same on every phone.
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

  companion object {
    /**
     * How a store tells one caregiver's time for one person from another's. A uid never holds a
     * "/": it names a Firestore document (`/users/{uid}`).
     */
    fun key(caregiverUid: String, patientUid: String) = "$caregiverUid/$patientUid"
  }
}

/** [LastOpened] in memory, until MainActivity installs Firestore's. Tests use it as it is. */
class LastOpenedInMemory : LastOpened {
  private val opened = MutableStateFlow<Map<String, Map<String, Instant>>>(emptyMap())

  override fun observe(caregiverUid: String): Flow<Map<String, Instant>> = opened.map {
    it[caregiverUid].orEmpty()
  }

  override fun markOpened(caregiverUid: String, patientUid: String, at: Instant) {
    opened.update {
      val theirs = it[caregiverUid].orEmpty()
      val latest = theirs[patientUid]?.let { before -> maxOf(before, at) } ?: at
      it + (caregiverUid to theirs + (patientUid to latest))
    }
  }
}

/** Holds the app's [LastOpened]; MainActivity installs Firestore's. */
object LastOpenedProvider {
  @Volatile var store: LastOpened = LastOpenedInMemory()
}
