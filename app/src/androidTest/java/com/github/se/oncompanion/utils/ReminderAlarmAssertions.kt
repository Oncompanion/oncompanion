// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.utils

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.github.se.oncompanion.model.reminder.ReminderKey
import com.github.se.oncompanion.model.reminder.uri

/** Checks Android's pending alarm table, rather than the app's scheduling receipts. */
internal fun hasRegisteredAlarm(key: ReminderKey): Boolean {
  val instrumentation = InstrumentationRegistry.getInstrumentation()
  val device = UiDevice.getInstance(instrumentation)
  val packageName = instrumentation.targetContext.packageName
  // Resolve the URI to its system token; a PendingIntent alone is not proof of a registered alarm.
  val records = device.executeShellCommand("dumpsys activity intents $packageName")
  val pattern =
      Regex(
          "PendingIntentRecord\\{([0-9a-f]+) ${Regex.escape(packageName)} broadcastIntent\\}([\\s\\S]*?)(?=PendingIntentRecord\\{|\\z)"
      )
  val token =
      pattern
          .findAll(records)
          .firstOrNull { it.groupValues[2].contains("dat=${key.uri()}") }
          ?.groupValues
          ?.get(1) ?: return false
  val alarms = device.executeShellCommand("dumpsys alarm")
  return alarms.contains("PendingIntentRecord{$token $packageName broadcastIntent}")
}
