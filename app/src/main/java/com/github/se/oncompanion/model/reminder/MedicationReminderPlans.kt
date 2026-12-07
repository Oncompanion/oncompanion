// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.reminder

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.core.content.edit
import com.github.se.oncompanion.model.session.SessionAccess
import java.time.Instant
import java.time.format.DateTimeParseException
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/**
 * A medication reminder the scheduler accepted: when it rings, and a hash of its text, so the phone
 * never keeps a second copy of the medication's name or dosage.
 */
data class MedicationReminderPlan(val due: Instant, val content: String)

/**
 * The medication reminders scheduled on this phone, per account: a removed one can then be
 * cancelled, and an unchanged one isn't scheduled again.
 */
interface MedicationReminderPlans {
  /** This account's reminders by ID; unreadable ones are forgotten, so they're scheduled again. */
  fun read(ownerUid: String): Map<String, MedicationReminderPlan>

  /** Replaces this account's reminders; none removes the account's entry. */
  fun write(ownerUid: String, plans: Map<String, MedicationReminderPlan>)
}

/**
 * [MedicationReminderPlans] in the app's preferences, closed with the session at sign-out.
 *
 * @param name the preferences file: [PATIENT_STORE] for the patient's own reminders,
 *   [CAREGIVER_STORE] for the reminders of the patients a caregiver follows
 */
class MedicationReminderPlansPreferences(context: Context, name: String = PATIENT_STORE) :
    MedicationReminderPlans {
  private val preferences =
      context.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)

  override fun read(ownerUid: String): Map<String, MedicationReminderPlan> =
      SessionAccess.immediate {
        val saved = preferences.getString(ownerUid, null) ?: return@immediate emptyMap()
        try {
          decode(saved)
        } catch (_: JSONException) {
          forget(ownerUid)
        } catch (_: DateTimeParseException) {
          forget(ownerUid)
        }
      }

  // Each reminder is stored as [due, content hash]
  private fun decode(saved: String): Map<String, MedicationReminderPlan> {
    val data = JSONObject(saved)
    return data.keys().asSequence().associateWith { id ->
      val plan = data.getJSONArray(id)
      MedicationReminderPlan(Instant.parse(plan.getString(0)), plan.getString(1))
    }
  }

  // Scheduling again replaces an alarm with the same key, so forgetting them only costs a write
  private fun forget(ownerUid: String): Map<String, MedicationReminderPlan> {
    write(ownerUid, emptyMap())
    return emptyMap()
  }

  override fun write(ownerUid: String, plans: Map<String, MedicationReminderPlan>) =
      SessionAccess.immediate {
        preferences.edit {
          if (plans.isEmpty()) remove(ownerUid)
          else {
            val data = JSONObject()
            plans.forEach { (id, plan) ->
              data.put(id, JSONArray().put(plan.due.toString()).put(plan.content))
            }
            putString(ownerUid, data.toString())
          }
          // KTX returns Unit: check the commit before its final no-op apply
          check(commit()) { "Could not save the medication reminders" }
        }
      }

  /** The preferences files of the two stores, which sign-out clears. */
  companion object {
    /** The patient's own medication reminders. */
    const val PATIENT_STORE = "medication_reminder_plans"

    /** The medication reminders of the patients a caregiver follows. */
    const val CAREGIVER_STORE = "caregiver_medication_reminder_plans"
  }
}

/**
 * Gives the use cases their [MedicationReminderPlans]; the app installs them with its context. The
 * caregiver's store is apart, so the patient's reminders, which follow the account's own
 * medications, never cancel the ones of a followed patient.
 */
object MedicationReminderPlansProvider {
  @Volatile private var current: MedicationReminderPlans? = null
  @Volatile private var currentCaregiver: MedicationReminderPlans? = null

  /** The installed store, or the shared fake in tests. */
  var repository: MedicationReminderPlans
    get() = checkNotNull(current) { "MedicationReminderPlansProvider.install() wasn't called" }
    set(value) {
      current = value
    }

  /** The caregiver's installed store, or the shared fake in tests. */
  var caregiver: MedicationReminderPlans
    get() =
        checkNotNull(currentCaregiver) { "MedicationReminderPlansProvider.install() wasn't called" }
    set(value) {
      currentCaregiver = value
    }

  /** Installs the preferences stores once, keeping a fake a test already set. */
  @Synchronized
  fun install(context: Context) {
    if (current == null) current = MedicationReminderPlansPreferences(context)
    if (currentCaregiver == null)
        currentCaregiver =
            MedicationReminderPlansPreferences(
                context,
                MedicationReminderPlansPreferences.CAREGIVER_STORE,
            )
  }

  /** Puts the provider back as before [install], between tests. */
  @VisibleForTesting
  internal fun reset() {
    current = null
    currentCaregiver = null
  }
}
