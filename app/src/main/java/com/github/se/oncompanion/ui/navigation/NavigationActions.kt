// Co-authored-by: ChatGPT <noreply@openai.com>

// Co-authored-by: Claude Code <noreply@anthropic.com>
// Co-authored-by: Codex <noreply@openai.com>

package com.github.se.oncompanion.ui.navigation

import android.net.Uri
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavHostController
import com.github.se.oncompanion.model.symptom.SymptomType
import com.github.se.oncompanion.model.user.Role
import com.github.se.oncompanion.ui.symptom.PickedSymptoms
import java.time.LocalDate

/**
 * Top-level navigation graphs. Navigating to a route opens the graph at its start screen.
 *
 * To add a feature: add a route here, its screens in [Screen], and a `navigation(...)` block in
 * [AppNavHost].
 */
object Route {
  const val AUTH = "auth"
  const val ACCOUNT_CHECK = "account_check"
  const val ONBOARDING = "onboarding"
  const val JOIN_CIRCLE = "join_circle"
  const val WHOSE_CARE = "whose_care"
  const val OVERVIEW = "overview"
  const val PLANNING = "planning"
  const val EVENTS = "events"
  const val SYMPTOMS = "symptoms"
  const val PRESCRIPTIONS = "prescriptions"
  const val CARE_CIRCLE = "care_circle"
  const val PROFILE = "profile"
  const val SETTINGS = "settings"
}

/** Individual screens, grouped by the [Route] they belong to. */
object Screen {
  // Route.AUTH
  const val SIGN_IN = "sign_in"

  // Route.ACCOUNT_CHECK
  const val ACCOUNT_CHECK = "account_check_home"

  // Route.ONBOARDING
  const val ONBOARDING_ROLE = "onboarding_role"
  const val ONBOARDING_INFORMATION = "onboarding_information"

  // The guided tour: one screen, outside the graphs, opened after onboarding or from Settings
  /** The [Role] whose tour shows, argument of [TOUR]. */
  const val TOUR_ROLE = "role"
  /** Whether the tour was opened from Settings, so it returns there, argument of [TOUR]. */
  const val TOUR_FROM_SETTINGS = "fromSettings"
  const val TOUR = "tour/{$TOUR_ROLE}?$TOUR_FROM_SETTINGS={$TOUR_FROM_SETTINGS}"

  /** The [TOUR] of [role]'s, opened [fromSettings] or right after onboarding. */
  fun tour(role: Role, fromSettings: Boolean = false) =
      "tour/${role.name}?$TOUR_FROM_SETTINGS=$fromSettings"

  // Route.JOIN_CIRCLE
  const val JOIN_CIRCLE = "join_circle_home"

  // Route.WHOSE_CARE
  /** Whether "Whose care?" chooses the only patient by itself, argument of [WHOSE_CARE]. */
  const val WHOSE_CARE_AUTO_SELECT = "autoSelect"
  const val WHOSE_CARE = "whose_care_home?$WHOSE_CARE_AUTO_SELECT={$WHOSE_CARE_AUTO_SELECT}"

  /** "Whose care?" opened to switch patient on purpose: the list shows even with one patient. */
  const val WHOSE_CARE_SWITCH = "whose_care_home?$WHOSE_CARE_AUTO_SELECT=false"

  // Route.OVERVIEW
  const val OVERVIEW = "overview_home"

  // Route.PLANNING
  const val PLANNING = "planning_home"
  /** Argument identifying the appointment owned by the current patient. */
  const val APPOINTMENT_ID = "appointmentId"
  const val APPOINTMENT_DETAIL = "appointment_detail/{$APPOINTMENT_ID}"

  /** Opens one appointment without changing the originating calendar selection. */
  fun appointmentDetail(id: String) = "appointment_detail/${Uri.encode(id)}"

  const val APPOINTMENT_EDIT = "appointment_edit/{$APPOINTMENT_ID}"

  /** Opens the shared form to correct an existing appointment. */
  fun appointmentEdit(id: String) = "appointment_edit/${Uri.encode(id)}"

  const val APPOINTMENT_DATE = "appointmentDate"
  const val APPOINTMENT_ADD = "appointment_add?date={$APPOINTMENT_DATE}"
  /**
   * The day Planning selects when it shows next: the day an appointment was just saved on, or today
   * from the Overview ([NavigationActions.navigateToPlanningOn]).
   */
  const val APPOINTMENT_SAVED_DATE = "appointmentSavedDate"

  /** Opens a new appointment on the selected calendar day. */
  fun appointmentAdd(date: LocalDate) = "appointment_add?date=$date"

  // Route.EVENTS
  const val EVENTS = "events_home"
  /** The event's id, argument of [EVENT_DETAIL]. */
  const val EVENT_ID = "eventId"
  const val EVENT_DETAIL = "event_detail/{$EVENT_ID}"

  /** The [EVENT_DETAIL] route of the event [eventId]. */
  fun eventDetail(eventId: String) = "event_detail/${Uri.encode(eventId)}"

  // Route.SYMPTOMS
  const val SYMPTOMS = "symptoms_home"
  const val SYMPTOM_DETAIL_ID = "symptomId"
  const val SYMPTOM_DETAIL = "symptoms_detail/{$SYMPTOM_DETAIL_ID}"

  /** The [SYMPTOM_DETAIL] screen of the symptom [symptomId]. */
  fun symptomDetail(symptomId: String) = "symptoms_detail/$symptomId"

  const val SYMPTOM_PICKED = "picked"
  const val SYMPTOM_DAY = "day"
  const val SYMPTOM_TIME = "time"
  const val SYMPTOM_NOTE = "note"
  const val SYMPTOM_OTHER = "other"
  const val SYMPTOM_SPEAK = "speak"
  const val SYMPTOM_ADD =
      "symptoms_add?$SYMPTOM_PICKED={$SYMPTOM_PICKED}&$SYMPTOM_DAY={$SYMPTOM_DAY}" +
          "&$SYMPTOM_TIME={$SYMPTOM_TIME}&$SYMPTOM_NOTE={$SYMPTOM_NOTE}" +
          "&$SYMPTOM_OTHER={$SYMPTOM_OTHER}&$SYMPTOM_SPEAK={$SYMPTOM_SPEAK}"

  /** The [SYMPTOM_ADD] screen, with [type] already picked if given. */
  fun symptomAdd(type: SymptomType? = null) =
      if (type == null) "symptoms_add"
      else "symptoms_add?$SYMPTOM_PICKED=${PickedSymptoms(listOf(type)).toArg()}"

  /**
   * The [SYMPTOM_ADD] screen already listening: "Speak how you feel" on the Overview, or Speak
   * instead in its check-in sheet with what was [picked] there kept: the symptoms and their
   * strengths, when, the note and the name of "Other".
   */
  fun symptomSpeak(picked: PickedSymptoms = PickedSymptoms()): String {
    // Only what was filled in; the texts are encoded, since they can hold any character
    val args =
        listOfNotNull(
            picked.toArg().ifEmpty { null }?.let { "$SYMPTOM_PICKED=$it" },
            picked.date?.let { "$SYMPTOM_DAY=$it" },
            picked.time?.let { "$SYMPTOM_TIME=$it" },
            picked.notes.ifEmpty { null }?.let { "$SYMPTOM_NOTE=${Uri.encode(it)}" },
            picked.otherName.ifEmpty { null }?.let { "$SYMPTOM_OTHER=${Uri.encode(it)}" },
            "$SYMPTOM_SPEAK=true",
        )
    return "symptoms_add?" + args.joinToString("&")
  }

  const val SYMPTOM_EDIT = "symptoms_edit/{$SYMPTOM_DETAIL_ID}"

  /** The [SYMPTOM_EDIT] screen of the symptom [symptomId]. */
  fun symptomEdit(symptomId: String) = "symptoms_edit/$symptomId"

  /** The appointment a summary is for, optional argument of [SYMPTOM_SUMMARY]. */
  const val SYMPTOM_SUMMARY_APPOINTMENT = "appointmentId"
  const val SYMPTOM_SUMMARY = "symptoms_summary?appointmentId={$SYMPTOM_SUMMARY_APPOINTMENT}"

  /**
   * The symptoms summary since the last appointment: for [appointmentId] when opened from that
   * appointment, or `null` from the journal.
   */
  fun symptomSummary(appointmentId: String? = null) =
      if (appointmentId == null) "symptoms_summary"
      else "symptoms_summary?$SYMPTOM_SUMMARY_APPOINTMENT=${Uri.encode(appointmentId)}"

  // Route.PRESCRIPTIONS
  const val PRESCRIPTIONS = "prescriptions_home"
  const val PRESCRIPTION_ADD = "prescriptions_add"
  const val PRESCRIPTION_SCAN = "prescriptions_scan"

  /** The argument of [PRESCRIPTION_DETAIL] and [PRESCRIPTION_EDIT]: the prescription's ID. */
  const val PRESCRIPTION_ID = "prescriptionId"

  const val PRESCRIPTION_DETAIL = "prescriptions_detail/{$PRESCRIPTION_ID}"

  /** The [PRESCRIPTION_DETAIL] screen of the prescription [prescriptionId]. */
  fun prescriptionDetail(prescriptionId: String) = "prescriptions_detail/$prescriptionId"

  /** Identifies one medication inside the prescription document. */
  const val MEDICATION_ID = "medicationId"
  const val MEDICATION_DETAIL = "medication_detail/{$PRESCRIPTION_ID}/{$MEDICATION_ID}"

  /** Opens the recorded medication, without replacing the originating Planning destination. */
  fun medicationDetail(prescriptionId: String, medicationId: String) =
      "medication_detail/${Uri.encode(prescriptionId)}/${Uri.encode(medicationId)}"

  const val PRESCRIPTION_EDIT = "prescriptions_edit/{$PRESCRIPTION_ID}"

  /** The [PRESCRIPTION_EDIT] screen of the prescription [prescriptionId]. */
  fun prescriptionEdit(prescriptionId: String) = "prescriptions_edit/$prescriptionId"

  // Route.CARE_CIRCLE
  const val CARE_CIRCLE = "care_circle_home"
  /** Name of the [CARE_CIRCLE_MEMBER] argument holding the member's uid. */
  const val CARE_CIRCLE_MEMBER_ARG = "memberUid"
  /** One member's details. Navigate with [careCircleMember], not this pattern. */
  const val CARE_CIRCLE_MEMBER = "care_circle_member/{$CARE_CIRCLE_MEMBER_ARG}"

  /** The [CARE_CIRCLE_MEMBER] screen of [memberUid]. Firebase uids are safe in a route. */
  fun careCircleMember(memberUid: String) = "care_circle_member/$memberUid"

  /** The form adding someone to the circle. */
  const val CARE_CIRCLE_ADD = "care_circle_add"
  /** Name of the [CARE_CIRCLE_INVITE] argument holding the invite code. */
  const val CARE_CIRCLE_INVITE_ARG = "inviteCode"
  /** One invitation and its invite code. Navigate with [careCircleInvite], not this pattern. */
  const val CARE_CIRCLE_INVITE = "care_circle_invite/{$CARE_CIRCLE_INVITE_ARG}"

  /**
   * The [CARE_CIRCLE_INVITE] screen of [inviteCode]. Invite codes use [A-Z2-9], safe in a route.
   */
  fun careCircleInvite(inviteCode: String) = "care_circle_invite/$inviteCode"

  /** The form editing a member. Navigate with [careCircleEditMember], not this pattern. */
  const val CARE_CIRCLE_EDIT_MEMBER = "care_circle_edit_member/{$CARE_CIRCLE_MEMBER_ARG}"

  /** The [CARE_CIRCLE_EDIT_MEMBER] form of [memberUid]. */
  fun careCircleEditMember(memberUid: String) = "care_circle_edit_member/$memberUid"

  /** Set on the [CARE_CIRCLE_MEMBER] back stack entry once its member was edited, to say so. */
  const val CARE_CIRCLE_MEMBER_UPDATED = "memberUpdated"

  // Route.SETTINGS
  /** The [Role] whose tour Settings reopens, optional argument of [SETTINGS]. */
  const val SETTINGS_TOUR_ROLE = "tourRole"
  const val SETTINGS = "settings_home?$SETTINGS_TOUR_ROLE={$SETTINGS_TOUR_ROLE}"

  /** [SETTINGS], offering [role]'s tour under Help. */
  fun settings(role: Role) = "settings_home?$SETTINGS_TOUR_ROLE=${role.name}"

  const val APPEARANCE = "appearance"
  const val LANGUAGE = "language"
  const val DATE_TIME_SETTINGS = "settings_date_time"
  const val TIME_FORMAT_SETTINGS = "settings_time_format"
  const val DATE_FORMAT_SETTINGS = "settings_date_format"
  const val NOTIFICATION_SETTINGS = "settings_notifications"
  const val HELP_CONTACTS = "settings_help_contacts"

  /** App information reached from Settings. */
  const val ABOUT = "settings_about"

  /** Read-only scan explanation reached from About. */
  const val SCAN_NOTICE = "settings_scan_notice"

  // Route.PROFILE
  const val PROFILE = "profile_home"
  const val EDIT_PROFILE = "edit_profile"
}

/**
 * Navigation helpers shared by all screens, so screens never use the NavController directly.
 *
 * @property navController the host whose stack is changed
 * @property source the originating screen, or null for host-owned redirects
 */
open class NavigationActions
private constructor(
    private val navController: NavHostController,
    private val source: NavBackStackEntry?,
) {
  /** Creates host-owned navigation for startup, session changes and notification delivery. */
  constructor(navController: NavHostController) : this(navController, null)

  /** Binds screen actions to [entry], so a departing screen cannot move the screen below it. */
  fun forEntry(entry: NavBackStackEntry): NavigationActions =
      NavigationActions(navController, entry)

  /** Runs a user [action], including its side effects, only while its screen is ready. */
  fun perform(action: NavigationActions.() -> Unit) {
    if (
        source == null || (isCurrent() && source.lifecycle.currentState == Lifecycle.State.RESUMED)
    ) {
      (if (source == null) this else NavigationActions(navController)).action()
    }
  }

  /** Applies a completed result [action] only to its originating screen, even during entry. */
  fun complete(action: NavigationActions.() -> Unit) {
    if (isCurrent()) (if (source == null) this else NavigationActions(navController)).action()
  }

  private fun isCurrent(): Boolean = source == null || navController.currentBackStackEntry == source

  /** Opens [screen] on top of the current one. Back returns to the current screen. */
  open fun navigateTo(screen: String) = perform {
    navController.navigate(screen) { launchSingleTop = true }
  }

  /**
   * Opens [screen] in place of the current one, so Back skips the current screen: e.g. after a form
   * is saved, Back from the result returns to where the form was opened, not to the filled form.
   * Does nothing before the graph is set: there is no screen to replace yet.
   */
  open fun navigateReplacing(screen: String) = perform {
    val current = navController.currentDestination?.id ?: return@perform
    navController.navigate(screen) { popUpTo(current) { inclusive = true } }
  }

  /**
   * Opens [route] and clears the whole back stack, so Back can't return to the previous flow (e.g.
   * after signing in or finishing onboarding). Not for switching between bottom-bar tabs, which
   * should keep each tab's state.
   */
  open fun navigateAndClearBackStack(route: String) = perform {
    // Saved tab stacks also own ViewModels; never carry them across authentication flows.
    Tab.entries.forEach { tab -> navController.clearBackStack(tab.route) }
    navController.navigate(route) {
      popUpTo(navController.graph.id) { inclusive = true }
      launchSingleTop = true
    }
  }

  /**
   * Switches to the bottom-bar tab [route] (a [Tab]'s). Tabs never stack: only Overview stays below
   * the current tab, so Back from another tab returns to Overview, and re-selecting the current tab
   * does nothing. Each tab keeps its state when you switch away.
   */
  open fun navigateToTab(route: String) = perform {
    navController.navigate(route) {
      popUpTo(Screen.OVERVIEW) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
  }

  /**
   * Opens a tab from a page of the patient's day, which belongs to the Overview tab: the page is
   * left first, so the tab opens as it would from the day, and Overview is the day again. Through
   * [navigateToTab] alone, the Overview tab's saved state would bring the page back.
   */
  open fun navigateToTabFromPage(route: String) = perform {
    navController.popBackStack(Screen.OVERVIEW, inclusive = false)
    navigateToTab(route)
  }

  /**
   * Opens the Planning tab on [date], whatever day it showed last: the Overview's links show the
   * day they're about, while the bottom bar's tab still returns to the last day seen.
   */
  open fun navigateToPlanningOn(date: LocalDate) = perform {
    navigateToTab(Route.PLANNING)
    navController
        .getBackStackEntry(Screen.PLANNING)
        .savedStateHandle[Screen.APPOINTMENT_SAVED_DATE] = date.toString()
  }

  /**
   * Returns to the previous screen. Does nothing on the first screen of the back stack, so the
   * NavHost is never left empty (blank screen).
   */
  open fun goBack() = perform {
    if (navController.previousBackStackEntry != null) navController.popBackStack()
  }

  /** Returns to the existing [screen] without recreating the destinations below it. */
  fun returnTo(screen: String) = perform { navController.popBackStack(screen, inclusive = false) }

  /** The current screen's [Screen] constant, or an empty string before the graph is set. */
  open fun currentRoute(): String = navController.currentDestination?.route ?: ""
}

/**
 * Where a new account starts once onboarding and its tour are done: a patient's Overview, or
 * joining a circle for a caregiver, who follows nobody yet.
 */
internal fun firstRouteOf(role: Role): String =
    if (role == Role.CAREGIVER) Route.JOIN_CIRCLE else Route.OVERVIEW
