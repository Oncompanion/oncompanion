// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.model.reminder

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.net.toUri
import com.github.se.oncompanion.MainActivity
import com.github.se.oncompanion.R
import com.github.se.oncompanion.domain.reminder.CaregiverAppointmentReminderAccess
import com.github.se.oncompanion.domain.reminder.CaregiverEventReminderAccess
import com.github.se.oncompanion.domain.reminder.CaregiverMedicationReminderAccess
import com.github.se.oncompanion.domain.reminder.ReconcileCaregiverEventReminders
import com.github.se.oncompanion.domain.reminder.ReconcileCaregiverMedicationReminders
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.session.PreferencesCleanupJournal
import com.github.se.oncompanion.model.session.SessionAccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Delivers only this account's reminders; permission loss and incomplete sign-out fail closed. */
class ReminderReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    val uri = intent.data ?: return
    if (uri.scheme != "oncompanion-reminder" || uri.authority != "local") return
    val parts = uri.pathSegments.toList()
    if (parts.size != 3) return
    val title = intent.getStringExtra(AlarmReminderScheduler.TITLE) ?: return
    val text = intent.getStringExtra(AlarmReminderScheduler.TEXT) ?: return
    val version = intent.getStringExtra(AlarmReminderScheduler.VERSION) ?: return
    try {
      if (
          parts[1] in
              setOf(
                  CaregiverAppointmentReminderAccess.FEATURE,
                  ReconcileCaregiverEventReminders.FEATURE,
                  ReconcileCaregiverMedicationReminders.FEATURE,
              )
      ) {
        deliverCaregiver(context.applicationContext, uri, parts, title, text, version)
      } else deliver(context, uri, parts[0], title, text, version)
    } catch (_: IllegalStateException) {
      // Session cleanup or unavailable authentication must not reveal patient content.
    } catch (_: SecurityException) {
      // Android can revoke notification access between the check and notify.
    }
  }

  // A bounded asynchronous access read also works when an alarm cold-starts the process.
  private fun deliverCaregiver(
      context: Context,
      uri: Uri,
      parts: List<String>,
      title: String,
      text: String,
      version: String,
  ) {
    val pending = goAsync()
    CoroutineScope(Dispatchers.Main.immediate).launch {
      try {
        val allowed =
            withTimeoutOrNull(5_000) {
              val access =
                  when (parts[1]) {
                    ReconcileCaregiverEventReminders.FEATURE ->
                        CaregiverEventReminderAccess().observe(parts[0], parts[2], delivery = true)
                    ReconcileCaregiverMedicationReminders.FEATURE -> {
                      // The alarm is for one medication's time; access is the prescription's
                      val prescription =
                          ReconcileCaregiverMedicationReminders.prescriptionOf(parts[2])
                              ?: return@withTimeoutOrNull false
                      CaregiverMedicationReminderAccess()
                          .observe(parts[0], prescription, delivery = true)
                    }
                    else ->
                        CaregiverAppointmentReminderAccess()
                            .observe(parts[0], parts[2], delivery = true)
                  }
              access.filterNotNull().first()
              true
            }
        if (allowed == true) deliver(context, uri, parts[0], title, text, version)
      } catch (_: Exception) {
        // Unknown access and session changes must not expose patient details.
      } finally {
        pending.finish()
      }
    }
  }

  // Keep every privacy check and the accepted post inside the same session and delivery locks.
  private fun deliver(
      context: Context,
      uri: Uri,
      owner: String,
      title: String,
      text: String,
      version: String,
  ) {
    SessionAccess.immediate {
      synchronized(ReminderDeliveries.lock) {
        // Alarms can cold-start the process without MainActivity restoring the cleanup gate.
        val journal = PreferencesCleanupJournal.from(context)
        if (journal.pending) return@immediate
        val deliveries = ReminderDeliveries(context)
        if (!deliveries.isCurrent(uri.toString(), version)) return@immediate
        if (AuthRepositoryProvider.repository.currentUser?.uid != owner) return@immediate
        val notifications = ReminderNotifications(context)
        notifications.createChannel()
        // Consume only after an accepted post; permission loss must remain retryable.
        if (notifications.show(uri.toString(), title, text)) deliveries.delivered(uri.toString())
      }
    }
  }
}

/**
 * The query parameter a reminder notification's action adds to the reminder's URI, and its value
 * for the appointment reminder's "Open symptoms summary": the URI then differs from the tap's, so
 * Android keeps both intents apart.
 */
internal const val REMINDER_OPEN = "open"
internal const val REMINDER_OPEN_SYMPTOM_SUMMARY = "symptoms-summary"

/** Shared channel and posting boundary, independent of the alarm implementation. */
internal class ReminderNotifications(private val context: Context) {
  private val manager = context.getSystemService(NotificationManager::class.java)

  fun createChannel() {
    // Recreating a channel preserves the user's existing importance and sound settings.
    manager.createNotificationChannel(
        NotificationChannel(
            AlarmReminderScheduler.CHANNEL,
            context.getString(R.string.reminder_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        )
    )
  }

  fun enabled(): Boolean =
      NotificationManagerCompat.from(context).areNotificationsEnabled() &&
          manager.getNotificationChannel(AlarmReminderScheduler.CHANNEL)?.importance !=
              NotificationManager.IMPORTANCE_NONE

  fun cancel(tag: String) {
    manager.cancel(tag, 0)
  }

  /**
   * Closes the notification whose action sent [action]: unlike a tap on the notification, an action
   * leaves it in the shade. Its tag is the reminder's URI, without the action's query.
   */
  fun closeAfterAction(action: Uri) {
    cancel(action.buildUpon().clearQuery().build().toString())
  }

  // enabled checks both app permission and channel access immediately before notify.
  @SuppressLint("MissingPermission")
  fun show(tag: String, title: String, text: String): Boolean {
    if (!enabled()) return false
    val reminder = tag.toUri()
    val builder =
        NotificationCompat.Builder(context, AlarmReminderScheduler.CHANNEL)
            .setSmallIcon(R.drawable.ic_reminder)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            // The locked screen hides the content and the action: unlocking comes first
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setContentIntent(open(reminder))
    // Only the patient's own appointments have a summary: a caregiver's reminder has no action
    if (reminder.pathSegments.getOrNull(1) == APPOINTMENT_FEATURE) {
      builder.addAction(
          0,
          context.getString(R.string.reminder_open_symptoms_summary),
          open(
              reminder
                  .buildUpon()
                  .appendQueryParameter(REMINDER_OPEN, REMINDER_OPEN_SYMPTOM_SUMMARY)
                  .build()
          ),
      )
    }
    manager.notify(tag, 0, builder.build())
    return true
  }

  // Each URI is its own PendingIntent, so the tap and the action never replace each other
  private fun open(uri: Uri): PendingIntent =
      PendingIntent.getActivity(
          context,
          0,
          Intent(context, MainActivity::class.java)
              .setAction(Intent.ACTION_VIEW)
              .setData(uri)
              .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
          PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

  private companion object {
    // The patient's appointment reminders; a caregiver's are "caregiver-appointment"
    const val APPOINTMENT_FEATURE = "appointment"
  }
}
