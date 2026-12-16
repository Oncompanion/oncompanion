// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.demo

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * The BOTA demo build's shortcuts, on the demo/bota branch only (never merged): one fixed invite
 * code, a filled-in Join field and appointment form; the scan shows no notice or tip.
 */
object DemoBuild {
  /** The invite code every invitation gets: letters and digits allowed in invite codes only. */
  const val INVITE_CODE = "SWENTDEMV2"

  const val APPOINTMENT_TITLE = "Oncology follow-up"
  const val APPOINTMENT_LOCATION = "HUG"

  /** The next quarter hour at least 30 minutes from now, so it is still upcoming on stage. */
  fun appointmentStart(zoneId: ZoneId): LocalDateTime {
    val earliest = LocalDateTime.now(zoneId).plusMinutes(30).truncatedTo(ChronoUnit.MINUTES)
    val extra = (15 - earliest.minute % 15) % 15
    return earliest.plusMinutes(extra.toLong())
  }
}
