// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.reminder

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/** In-memory [NotificationPreferencesRepository], shared by the tests of the code using it. */
class FakeNotificationPreferencesRepository : NotificationPreferencesRepository {
  /** The saved preferences, by account; an account missing has the defaults. */
  val saved = MutableStateFlow<Map<String, NotificationPreferences>>(emptyMap())

  /** A caregiver's choices for each patient they follow: by caregiver, then by patient. */
  val followed = MutableStateFlow<Map<String, Map<String, NotificationPreferences>>>(emptyMap())

  /** When set, [observe] and [observeFollowed] fail with it, as a Firestore read the rules deny. */
  var readFailure: Exception? = null

  override fun observe(uid: String): Flow<NotificationPreferences> {
    readFailure?.let { failure ->
      return flow { throw failure }
    }
    return saved.map { it[uid] ?: NotificationPreferences() }
  }

  override suspend fun set(uid: String, category: NotificationCategory, enabled: Boolean) {
    saved.update { all ->
      all + (uid to (all[uid] ?: NotificationPreferences()).with(category, enabled))
    }
  }

  override fun observeFollowed(caregiverUid: String): Flow<Map<String, NotificationPreferences>> {
    readFailure?.let { failure ->
      return flow { throw failure }
    }
    return followed.map { it[caregiverUid].orEmpty() }
  }

  override suspend fun setFollowed(
      caregiverUid: String,
      patientUid: String,
      category: NotificationCategory,
      enabled: Boolean,
  ) {
    followed.update { all ->
      val patients = all[caregiverUid].orEmpty()
      val current = patients[patientUid] ?: NotificationPreferences()
      all + (caregiverUid to patients + (patientUid to current.with(category, enabled)))
    }
  }

  private fun NotificationPreferences.with(category: NotificationCategory, enabled: Boolean) =
      when (category) {
        NotificationCategory.APPOINTMENTS -> copy(appointments = enabled)
        NotificationCategory.EVENTS -> copy(events = enabled)
        NotificationCategory.MEDICATIONS -> copy(medications = enabled)
      }
}
