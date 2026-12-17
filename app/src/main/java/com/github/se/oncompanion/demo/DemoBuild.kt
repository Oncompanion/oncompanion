// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.demo

import android.content.Context
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine

/**
 * The BOTA demo build's shortcuts, on the demo/bota branch only (never merged): one fixed invite
 * code, a filled-in Join field and appointment form; the scan shows no notice or tip.
 */
object DemoBuild {
  /** The invite code every invitation gets: letters and digits allowed in invite codes only. */
  const val INVITE_CODE = "SWENTDEMV2"

  /**
   * The seeded prescription's ID: Today's medications hides it once the patient confirmed another
   * one, so the medication to tick on stage is the one just scanned.
   */
  const val SEED_PRESCRIPTION_ID = "demo-seed-prescription"

  private const val PREFERENCES = "demo_build"
  private const val RESET_AT = "reset_at"

  private val resetAt = MutableStateFlow<Instant?>(null)

  /** Reads when the demo was last reset on this phone. Call once, as the app starts. */
  fun init(context: Context) {
    val millis =
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).getLong(RESET_AT, 0)
    resetAt.value = millis.takeIf { it > 0 }?.let(Instant::ofEpochMilli)
  }

  /** Remembers [at] as the last reset: what the circle did before it no longer shows. */
  fun markReset(context: Context, at: Instant) {
    context
        .getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        .edit()
        .putLong(RESET_AT, at.toEpochMilli())
        .apply()
    resetAt.value = at
  }

  /**
   * When the circle's history starts on this phone: the last reset, `null` if none. The rules let
   * nobody delete the circle's news, so the reset can only hide what came before it.
   */
  fun historyStart(): Instant? = resetAt.value

  /**
   * [news] without what the circle did before the last reset, again at each reset: a sheet already
   * open when the demo is reset empties at once.
   */
  fun <T> sinceLastReset(news: Flow<List<T>>, createdAt: (T) -> Instant): Flow<List<T>> =
      combine(news, resetAt) { all, start ->
        if (start == null) all else all.filter { createdAt(it) > start }
      }

  /**
   * Today's [items] without the seeded prescription's medications once another prescription's are
   * among them, so they don't show beside the one just scanned. [prescriptionId] is `null` for an
   * item that isn't a medication, which stays.
   */
  fun <T> withoutSeedOnceReplaced(items: List<T>, prescriptionId: (T) -> String?): List<T> {
    val replaced = items.any {
      prescriptionId(it).let { id -> id != null && id != SEED_PRESCRIPTION_ID }
    }
    return if (replaced) items.filter { prescriptionId(it) != SEED_PRESCRIPTION_ID } else items
  }

  const val APPOINTMENT_TITLE = "Oncology follow-up"
  const val APPOINTMENT_LOCATION = "HUG"

  /** The next quarter hour at least 30 minutes from now, so it is still upcoming on stage. */
  fun appointmentStart(zoneId: ZoneId): LocalDateTime {
    val earliest = LocalDateTime.now(zoneId).plusMinutes(30).truncatedTo(ChronoUnit.MINUTES)
    val extra = (15 - earliest.minute % 15) % 15
    return earliest.plusMinutes(extra.toLong())
  }
}
