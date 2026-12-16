// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.demo

import android.content.Context
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * The BOTA demo build's shortcuts, on the demo/bota branch only (never merged): one fixed invite
 * code, a filled-in Join field and appointment form, and a hidden reset of the scan's one-time
 * notices so the demo can be rehearsed.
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

  /** Shows the "Before you scan" notice and the "Hold your phone upright" tip to [uid] again. */
  fun resetScanNotices(context: Context, uid: String?): Boolean {
    if (uid == null) return false
    val notice =
        context.getSharedPreferences("scan_notice", Context.MODE_PRIVATE).edit().remove(uid)
    val tip =
        context
            .getSharedPreferences("scan_settings", Context.MODE_PRIVATE)
            .edit()
            .remove("show_upright_tip_$uid")
    return notice.commit() && tip.commit()
  }
}
