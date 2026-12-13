// Co-authored-by: ChatGPT <noreply@openai.com>
package com.github.se.oncompanion.ui.prescription.scan

import com.github.se.oncompanion.model.medication.scan.ScanNoticeSettings

/**
 * Scan acknowledgment in memory; camera tests start after acknowledgment by default.
 *
 * @property accepted whether the account has acknowledged the notice
 */
class FakeScanNoticeSettings(override var accepted: Boolean = true) : ScanNoticeSettings {
  /** Whether saving succeeds. */
  var canSave = true

  override fun accept(): Boolean {
    if (canSave) accepted = true
    return canSave
  }
}
