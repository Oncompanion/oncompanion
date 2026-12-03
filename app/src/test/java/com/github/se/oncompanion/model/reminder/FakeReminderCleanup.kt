// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.model.reminder

/** Records sign-out cleanup requests without accessing Android device services. */
class FakeReminderCleanup : ReminderCleanup {
  /** Account IDs requested for cleanup; null means ownerless recovery. */
  val owners = mutableListOf<String?>()

  override fun clear(ownerUid: String?) {
    owners += ownerUid
  }
}
