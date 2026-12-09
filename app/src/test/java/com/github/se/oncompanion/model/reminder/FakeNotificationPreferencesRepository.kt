// Co-authored-by: ChatGPT <noreply@openai.com>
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

  /**
   * A caregiver's choices for each patient they follow: by caregiver, then by patient. Only a
   * patient they [join]ed is there, as Firestore keeps the choices in the joined circle's document.
   */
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

  override suspend fun getCachedFollowed(
      caregiverUid: String
  ): Map<String, NotificationPreferences> {
    readFailure?.let { throw it }
    return followed.value[caregiverUid].orEmpty()
  }

  override suspend fun setSummaryCard(uid: String, enabled: Boolean) {
    saved.update { all ->
      all + (uid to (all[uid] ?: NotificationPreferences()).copy(summaryCard = enabled))
    }
  }

  override fun observeFollowed(caregiverUid: String): Flow<Map<String, NotificationPreferences>> {
    readFailure?.let { failure ->
      return flow { throw failure }
    }
    return followed.map { it[caregiverUid].orEmpty() }
  }

  /**
   * [caregiverUid] joins [patientUid]'s care circle: the patient is followed, with every reminder
   * on until the caregiver changes it. Joining again keeps the choices.
   */
  fun join(caregiverUid: String, patientUid: String) {
    followed.update { all ->
      val patients = all[caregiverUid].orEmpty()
      if (patientUid in patients) all
      else all + (caregiverUid to patients + (patientUid to NotificationPreferences()))
    }
  }

  /** Changes the choice only for a patient [caregiverUid] joined, as Firestore rejects the rest. */
  override suspend fun setFollowed(
      caregiverUid: String,
      patientUid: String,
      category: NotificationCategory,
      enabled: Boolean,
  ) {
    followed.update { all ->
      val patients = all[caregiverUid].orEmpty()
      val current = patients[patientUid] ?: return@update all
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
