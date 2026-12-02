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

  /** When set, [observe] fails with it, as a Firestore read the rules deny. */
  var readFailure: Exception? = null

  override fun observe(uid: String): Flow<NotificationPreferences> {
    readFailure?.let { failure ->
      return flow { throw failure }
    }
    return saved.map { it[uid] ?: NotificationPreferences() }
  }

  override suspend fun set(uid: String, category: NotificationCategory, enabled: Boolean) {
    saved.update { all ->
      val current = all[uid] ?: NotificationPreferences()
      all +
          (uid to
              when (category) {
                NotificationCategory.APPOINTMENTS -> current.copy(appointments = enabled)
                NotificationCategory.EVENTS -> current.copy(events = enabled)
                NotificationCategory.MEDICATIONS -> current.copy(medications = enabled)
              })
    }
  }
}
