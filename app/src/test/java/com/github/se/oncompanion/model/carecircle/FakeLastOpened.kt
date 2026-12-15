// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.carecircle

import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * In-memory [LastOpened] shared by the tests: like Firestore's, a time is kept per caregiver and
 * person and never moves back.
 */
class FakeLastOpened : LastOpened {
  private val opened = MutableStateFlow<Map<String, Map<String, Instant>>>(emptyMap())

  override fun observe(caregiverUid: String): Flow<Map<String, Instant>> = opened.map {
    it[caregiverUid].orEmpty()
  }

  override fun clear(caregiverUid: String?) {
    opened.update { if (caregiverUid == null) emptyMap() else it - caregiverUid }
  }

  override fun markOpened(caregiverUid: String, patientUid: String, at: Instant) {
    opened.update {
      val theirs = it[caregiverUid].orEmpty()
      val latest = theirs[patientUid]?.let { before -> maxOf(before, at) } ?: at
      it + (caregiverUid to theirs + (patientUid to latest))
    }
  }
}
