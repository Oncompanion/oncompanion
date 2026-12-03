// Co-authored-by: ChatGPT <noreply@openai.com>

package com.github.se.oncompanion.utils

import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import com.github.se.oncompanion.model.reminder.ReminderKey
import com.github.se.oncompanion.model.reminder.uri

/** Checks Android's pending alarm table, rather than the app's scheduling receipts. */
internal fun hasRegisteredAlarm(key: ReminderKey): Boolean = registeredAlarmCount(key) > 0

/** Counts actual Android alarms for [key], including any duplicate pending-intent identities. */
internal fun registeredAlarmCount(key: ReminderKey): Int {
  val instrumentation = InstrumentationRegistry.getInstrumentation()
  val device = UiDevice.getInstance(instrumentation)
  val packageName = instrumentation.targetContext.packageName
  // Resolve the URI to its system token; a PendingIntent alone is not proof of a registered alarm.
  val records = device.executeShellCommand("dumpsys activity intents $packageName")
  val pattern =
      Regex(
          "PendingIntentRecord\\{([0-9a-f]+) ${Regex.escape(packageName)} broadcastIntent\\}([\\s\\S]*?)(?=PendingIntentRecord\\{|\\z)"
      )
  val tokens =
      pattern
          .findAll(records)
          .filter { it.groupValues[2].contains("dat=${key.uri()}") }
          .map { it.groupValues[1] }
          .toList()
  val alarms = device.executeShellCommand("dumpsys alarm")
  return tokens.sumOf { token ->
    Regex(Regex.escape("PendingIntentRecord{$token $packageName broadcastIntent}"))
        .findAll(alarms)
        .count()
  }
}
