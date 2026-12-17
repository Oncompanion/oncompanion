// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.github.se.oncompanion.domain.auth.SignOutProvider
import com.github.se.oncompanion.domain.planning.ForgetPlanningViews
import com.github.se.oncompanion.domain.reminder.installReminderRuntime
import com.github.se.oncompanion.model.auth.AuthRepositoryProvider
import com.github.se.oncompanion.model.hospital.HospitalRepositoryProvider
import com.github.se.oncompanion.model.medication.SeenPrescriptionsPreferences
import com.github.se.oncompanion.model.medication.SeenPrescriptionsProvider
import com.github.se.oncompanion.model.medication.scan.ScanNoticeSettingsProvider
import com.github.se.oncompanion.model.notification.ClearedNotificationsPreferences
import com.github.se.oncompanion.model.notification.ClearedNotificationsProvider
import com.github.se.oncompanion.model.planning.PlanningViewRepositoryPreferences
import com.github.se.oncompanion.model.planning.PlanningViewRepositoryProvider
import com.github.se.oncompanion.model.reminder.ReminderNotifications
import com.github.se.oncompanion.model.reminder.ReminderRecovery
import com.github.se.oncompanion.model.settings.SettingsRepositoryProvider
import com.github.se.oncompanion.model.speech.SpeechRecognizerProvider
import com.github.se.oncompanion.model.symptom.DismissedSummaryCardsPreferences
import com.github.se.oncompanion.model.symptom.DismissedSummaryCardsProvider
import com.github.se.oncompanion.ui.navigation.AppNavHost
import com.github.se.oncompanion.ui.navigation.StartViewModel
import com.github.se.oncompanion.ui.reminder.ReminderTarget
import com.github.se.oncompanion.ui.reminder.RemindersViewModel
import com.github.se.oncompanion.ui.reminder.reminderTarget
import com.github.se.oncompanion.ui.symptom.pdf.SummaryPdfMakerProvider
import com.github.se.oncompanion.ui.theme.AppAppearanceRoot
import com.github.se.oncompanion.ui.theme.AppAppearanceViewModel

/** Installs session recovery before authenticated navigation or Firestore operations start. */
class MainActivity : AppCompatActivity() {

  private val startViewModel: StartViewModel by viewModels()
  private val appearanceViewModel: AppAppearanceViewModel by viewModels()

  private val reminders: RemindersViewModel by viewModels()

  override fun onCreate(savedInstanceState: Bundle?) {
    // Android's splash screen stays until we know where to start (sign-in, onboarding or Overview)
    val splashScreen = installSplashScreen()
    // Its reminder collectors keep the alarms up to date until it is destroyed: no cached pass runs
    ReminderRecovery.opened()
    ReminderRecovery.foreground(applicationContext)
    val journal = installReminderRuntime(applicationContext)
    // Medication reminders are scheduled a few days ahead: a daily job schedules the next days
    ReminderRecovery.renewDaily(applicationContext)
    // The phone's speech recognizer keeps the app's context, so ViewModels never handle one
    SpeechRecognizerProvider.install(applicationContext)
    // The symptoms summary PDF is written in the app's cache, so ViewModels never handle a context
    SummaryPdfMakerProvider.install(applicationContext)
    // Which accepted prescriptions a caregiver closed is kept on the phone
    SeenPrescriptionsProvider.store =
        SeenPrescriptionsPreferences(getSharedPreferences("seen_prescriptions", MODE_PRIVATE))
    // So are the "Your circle" notifications the patient cleared, which sign-out forgets
    ClearedNotificationsProvider.store =
        ClearedNotificationsPreferences(getSharedPreferences("cleared_notifications", MODE_PRIVATE))
    // So are the symptoms summary cards the patient dismissed on the Overview
    DismissedSummaryCardsProvider.store =
        DismissedSummaryCardsPreferences(
            getSharedPreferences("dismissed_summary_cards", MODE_PRIVATE)
        )
    // And the Planning view each account used last, which sign-out forgets
    PlanningViewRepositoryProvider.repository =
        PlanningViewRepositoryPreferences(getSharedPreferences("planning_view", MODE_PRIVATE))
    SignOutProvider.signOut.register(ForgetPlanningViews)
    ScanNoticeSettingsProvider.install(applicationContext)
    SignOutProvider.signOut.register(ScanNoticeSettingsProvider)
    // Never restore an authenticated navigation stack after interrupted or completed sign-out.
    val restore =
        !journal.pending &&
            runCatching { AuthRepositoryProvider.repository.currentUser != null }
                .getOrDefault(false)
    SettingsRepositoryProvider.install(applicationContext)
    super.onCreate(if (restore) savedInstanceState else null)
    if (savedInstanceState == null) acceptReminder(intent)
    // Install the shared search adapter before fields capture it; blank configuration stays manual.
    HospitalRepositoryProvider.configureAtStartup(getString(R.string.hospital_proxy_endpoint))
    splashScreen.setKeepOnScreenCondition {
      startViewModel.startRoute.value == null ||
          appearanceViewModel.uiState.value.appearance == null
    }
    // Start edge-to-edge layout; the shared appearance root sets icon contrast and keeps the
    // default navigation-bar scrims. Screens use Scaffold to keep controls clear of the bars.
    enableEdgeToEdge()
    setContent {
      AppAppearanceRoot(this, appearanceViewModel) {
        val startRoute by startViewModel.startRoute.collectAsStateWithLifecycle()
        val reminderState by reminders.uiState.collectAsStateWithLifecycle()
        startRoute?.let {
          AppNavHost(
              startRoute = it,
              reminderTarget = reminderState.target,
              onReminderHandled = reminders::consume,
              onReminderAccessChanged = reminders::refresh,
          )
        }
      }
    }
  }

  override fun onResume() {
    super.onResume()
    ReminderRecovery.foreground(applicationContext)
    reminders.refresh()
  }

  override fun onDestroy() {
    ReminderRecovery.closed()
    super.onDestroy()
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    acceptReminder(intent)
  }

  private fun acceptReminder(intent: Intent) {
    // Recents may reuse the original notification intent after Back finished the root Activity.
    if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
    intent.reminderTarget()?.let { (owner, target) ->
      if (target.kind == ReminderTarget.Kind.SYMPTOM_SUMMARY) {
        intent.data?.let { ReminderNotifications(applicationContext).closeAfterAction(it) }
      }
      reminders.open(owner, target)
    }
  }
}
