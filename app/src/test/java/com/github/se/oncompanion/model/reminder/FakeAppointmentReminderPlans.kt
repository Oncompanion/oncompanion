// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.model.reminder

/**
 * Shared account-scoped receipts; preserves accepted plans across coordinator instances in tests.
 */
class FakeAppointmentReminderPlans : AppointmentReminderPlans {
  private val owners = mutableMapOf<String, Map<String, AppointmentReminderPlan>>()

  /** Number of persistence requests, including writes of unchanged data. */
  var writeCount = 0
    private set

  override fun read(ownerUid: String) = owners[ownerUid].orEmpty()

  override fun write(ownerUid: String, plans: Map<String, AppointmentReminderPlan>) {
    writeCount++
    owners[ownerUid] = plans.toMap()
  }
}
