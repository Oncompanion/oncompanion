// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion.resources

/** The app's own constants, as `R` holds its resources. */
object C {
  /**
   * The test tag of every element a test needs to find, named `<feature>_<element>` and grouped in
   * one commented section per feature. A new tag goes at the end of its feature's section.
   */
  object Tag {
    // Appointment detail
    const val appointment_detail_screen = "appointment_detail_screen"
    const val appointment_detail_loading = "appointment_detail_loading"
    const val appointment_detail_feedback = "appointment_detail_feedback"
    const val appointment_detail_retry = "appointment_detail_retry"
    const val appointment_detail_content = "appointment_detail_content"
    const val appointment_detail_edit_button = "appointment_detail_edit_button"
    const val appointment_detail_delete_button = "appointment_detail_delete_button"
    const val appointment_delete_dialog = "appointment_delete_dialog"
    const val appointment_delete_confirm = "appointment_delete_confirm"
    const val appointment_delete_cancel = "appointment_delete_cancel"
    const val appointment_delete_error = "appointment_delete_error"
    const val appointment_summary_card = "appointment_summary_card"
    // Appointment form
    const val appointment_screen = "appointment_screen"
    const val appointment_back = "appointment_back"
    const val appointment_title = "appointment_title"
    const val appointment_date = "appointment_date"
    const val appointment_time = "appointment_time"
    const val appointment_location = "appointment_location"
    const val appointment_notes = "appointment_notes"
    const val appointment_save = "appointment_save"
    const val appointment_saving = "appointment_saving"
    const val appointment_picker = "appointment_picker"
    const val appointment_confirm = "appointment_confirm"
    const val appointment_cancel = "appointment_cancel"

    /** Identifies the recorded appointment category choice. */
    fun appointmentType(type: String) = "appointment_type_$type"

    const val appointment_form_feedback = "appointment_form_feedback"
    const val appointment_form_loading = "appointment_form_loading"
    const val appointment_reminder = "appointment_reminder"
    const val appointment_reminder_detail = "appointment_reminder_detail"
    const val appointment_reminder_dialog = "appointment_reminder_dialog"
    const val appointment_reminder_cancel = "appointment_reminder_cancel"

    /** One accessible radio option in the appointment reminder picker. */
    fun appointmentReminder(choice: String) = "appointment_reminder_$choice"

    const val appointment_form_retry = "appointment_form_retry"

    // Hospital field
    const val hospital_field = "hospital_field"
    const val hospital_search = "hospital_search"
    const val hospital_loading = "hospital_loading"
    const val hospital_results = "hospital_results"
    const val hospital_result = "hospital_result"
    const val hospital_empty = "hospital_empty"
    const val hospital_error = "hospital_error"
    const val hospital_attribution = "hospital_attribution"

    // Planning
    const val planning_no_set_time = "planning_no_set_time"
    const val planning_scheduled = "planning_scheduled"
    const val planning_week = "planning_week"
    const val planning_list = "planning_list"
    const val planning_previous = "planning_previous"
    const val planning_next = "planning_next"
    const val planning_today = "planning_today"
    const val planning_heading = "planning_heading"
    const val planning_empty = "planning_empty"
    const val planning_loading = "planning_loading"
    const val planning_error = "planning_error"
    const val planning_retry = "planning_retry"
    const val planning_add = "planning_add"
    const val planning_view_switcher = "planning_view_switcher"
    const val planning_view_list = "planning_view_list"
    const val planning_view_three_days = "planning_view_three_days"
    const val planning_view_week = "planning_view_week"
    const val planning_view_month = "planning_view_month"
    const val planning_shared_only = "planning_shared_only"
    const val planning_skeleton = "planning_skeleton"
    const val planning_error_hint = "planning_error_hint"

    fun planningDay(date: String) = "planning_day_$date"

    fun planningItem(key: String) = "planning_item_$key"

    const val planning_today_chip = "planning_today_chip"

    fun planningDayLine(date: String) = "planning_day_line_$date"

    fun planningDoses(date: String) = "planning_doses_$date"

    fun planningMonth(month: String) = "planning_month_$month"

    const val planning_grid = "planning_grid"

    fun planningGridDay(date: String) = "planning_grid_day_$date"

    fun planningGridDayHeader(date: String) = "planning_grid_day_header_$date"

    fun planningGridBlock(key: String, date: String) = "planning_grid_block_${key}_$date"

    fun planningGridMore(key: String, date: String) = "planning_grid_more_${key}_$date"

    const val planning_grid_now = "planning_grid_now"

    const val planning_grid_empty = "planning_grid_empty"

    const val planning_period_title = "planning_period_title"

    fun planningListFlash(key: String) = "planning_list_flash_$key"

    const val planning_month_grid = "planning_month_grid"

    fun planningMonthDay(date: String) = "planning_month_day_$date"

    fun planningMonthAppointments(date: String) = "planning_month_appointments_$date"

    fun planningMonthEvents(date: String) = "planning_month_events_$date"

    const val main_screen_container = "main_screen_container"

    const val sign_in_screen = "sign_in_screen"
    const val google_sign_in_button = "google_sign_in_button"
    const val sign_in_loading = "sign_in_loading"
    const val sign_in_logo = "sign_in_logo"
    const val sign_in_scene = "sign_in_scene"
    const val account_check_screen = "account_check_screen"
    const val account_check_retry = "account_check_retry"
    const val account_check_loading = "account_check_loading"
    const val account_check_use_another_account = "account_check_use_another_account"
    const val onboarding_role_screen = "onboarding_role_screen"
    const val onboarding_band = "onboarding_band"
    const val onboarding_back = "onboarding_back"
    const val onboarding_status_bar = "onboarding_status_bar"
    const val onboarding_role_patient = "onboarding_role_patient"
    const val onboarding_role_caregiver = "onboarding_role_caregiver"
    const val onboarding_continue_button = "onboarding_continue_button"
    const val onboarding_information_screen = "onboarding_information_screen"
    const val onboarding_first_name_field = "onboarding_first_name_field"
    const val onboarding_family_name_field = "onboarding_family_name_field"
    const val onboarding_save_button = "onboarding_save_button"
    const val onboarding_saving = "onboarding_saving"
    const val onboarding_signed_in_as = "onboarding_signed_in_as"
    const val onboarding_use_another_account = "onboarding_use_another_account"
    const val overview_screen = "overview_screen"
    const val overview_shortcut_symptoms = "overview_shortcut_symptoms"
    const val overview_shortcut_prescriptions = "overview_shortcut_prescriptions"
    const val overview_shortcut_profile = "overview_shortcut_profile"
    const val overview_header = "overview_header"
    const val overview_status_bar = "overview_status_bar"
    const val paper_lake_open_water = "paper_lake_open_water"
    const val overview_greeting = "overview_greeting"
    const val overview_date = "overview_date"
    const val overview_loading = "overview_loading"
    const val overview_error = "overview_error"
    const val overview_retry = "overview_retry"
    const val overview_next_appointment = "overview_next_appointment"
    const val overview_no_appointment = "overview_no_appointment"
    const val overview_see_planning = "overview_see_planning"
    const val overview_today_list = "overview_today_list"
    const val overview_today_empty = "overview_today_empty"
    const val overview_shortcuts = "overview_shortcuts"
    const val overview_whose_care = "overview_whose_care"
    const val overview_next_up = "overview_next_up"
    const val overview_next_up_planning_link = "overview_next_up_planning_link"
    const val overview_medications = "overview_medications"
    const val overview_planning_link = "overview_planning_link"
    const val overview_more_medications = "overview_more_medications"
    // The sheet to correct a medication's doses
    const val overview_doses_sheet = "overview_doses_sheet"
    const val overview_doses_count = "overview_doses_count"
    const val overview_doses_less = "overview_doses_less"
    const val overview_doses_more = "overview_doses_more"
    const val overview_doses_done = "overview_doses_done"
    const val overview_nothing_planned = "overview_nothing_planned"
    const val overview_check_in = "overview_check_in"
    const val overview_check_in_more = "overview_check_in_more"
    const val overview_journal_link = "overview_journal_link"
    const val overview_speak = "overview_speak"
    // The check or empty ring of a tile in the check-in's sheet
    const val overview_tile_mark = "overview_tile_mark"
    const val overview_check_in_sheet = "overview_check_in_sheet"
    const val overview_check_in_sheet_close = "overview_check_in_sheet_close"
    const val overview_check_in_sheet_when = "overview_check_in_sheet_when"
    const val overview_check_in_sheet_note = "overview_check_in_sheet_note"
    const val overview_check_in_sheet_error = "overview_check_in_sheet_error"
    const val overview_check_in_sheet_save = "overview_check_in_sheet_save"
    const val overview_check_in_sheet_saving = "overview_check_in_sheet_saving"
    const val overview_check_in_sheet_speak = "overview_check_in_sheet_speak"
    const val overview_check_in_sheet_symptoms = "overview_check_in_sheet_symptoms"
    const val overview_saved = "overview_saved"
    const val overview_saved_entry = "overview_saved_entry"
    const val overview_saved_undo = "overview_saved_undo"
    const val overview_saved_edit = "overview_saved_edit"
    const val overview_saved_log_another = "overview_saved_log_another"
    // The patient's boat on their lake, a hint of their care circle
    const val overview_lake_boat = "overview_lake_boat"
    // The symptoms summary card around an appointment
    const val overview_summary_card = "overview_summary_card"
    const val overview_summary_card_dismiss = "overview_summary_card_dismiss"

    // Caregiver Overview
    const val caregiver_overview_screen = "caregiver_overview_screen"
    const val caregiver_overview_day = "caregiver_overview_day"
    const val caregiver_overview_day_title = "caregiver_overview_day_title"
    const val caregiver_overview_no_medications = "caregiver_overview_no_medications"
    const val caregiver_overview_shared_only = "caregiver_overview_shared_only"
    /** The day's cards, together, as the guided tour rings them. */
    const val caregiver_overview_shared_day = "caregiver_overview_shared_day"
    const val caregiver_overview_loading = "caregiver_overview_loading"
    const val caregiver_overview_error = "caregiver_overview_error"
    const val caregiver_overview_retry = "caregiver_overview_retry"
    const val caregiver_overview_journal = "caregiver_overview_journal"
    const val caregiver_overview_full_journal = "caregiver_overview_full_journal"
    const val caregiver_overview_prescriptions_link = "caregiver_overview_prescriptions_link"
    const val caregiver_overview_help = "caregiver_overview_help"
    const val caregiver_help_sheet = "caregiver_help_sheet"
    const val caregiver_overview_note = "caregiver_overview_note"
    const val gentle_note_sheet = "gentle_note_sheet"
    const val gentle_note_close = "gentle_note_close"
    const val gentle_note_own = "gentle_note_own"
    const val gentle_note_send = "gentle_note_send"
    const val gentle_note_failed = "gentle_note_failed"
    const val gentle_note_sent = "gentle_note_sent"
    const val gentle_note_send_another = "gentle_note_send_another"

    const val bottom_navigation_bar = "bottom_navigation_bar"
    const val bottom_navigation_tab_overview = "bottom_navigation_tab_overview"
    const val bottom_navigation_tab_planning = "bottom_navigation_tab_planning"
    const val bottom_navigation_tab_events = "bottom_navigation_tab_events"
    const val bottom_navigation_tab_prescriptions = "bottom_navigation_tab_prescriptions"
    const val bottom_navigation_prescriptions_badge = "bottom_navigation_prescriptions_badge"
    const val navigation_rail = "navigation_rail"
    const val planning_screen = "planning_screen"
    const val planning_back = "planning_back"
    const val events_screen = "events_screen"
    const val events_title = "events_title"
    const val events_empty_state = "events_empty_state"
    const val events_list = "events_list"
    const val events_loading = "events_loading"
    const val events_error = "events_error"
    const val events_retry = "events_retry"
    const val event_detail_screen = "event_detail_screen"
    const val event_detail_back = "event_detail_back"
    const val event_detail_loading = "event_detail_loading"
    const val event_detail_error = "event_detail_error"
    const val event_detail_retry = "event_detail_retry"
    const val event_detail_not_found = "event_detail_not_found"
    const val event_detail_category = "event_detail_category"
    const val event_detail_event_title = "event_detail_event_title"
    const val event_detail_date_time = "event_detail_date_time"
    const val event_detail_location = "event_detail_location"
    const val event_detail_description = "event_detail_description"
    const val events_refresh_error = "events_refresh_error"
    const val events_refresh_retry = "events_refresh_retry"

    fun eventCard(eventId: String) = "event_card_$eventId"

    const val event_detail_go_back = "event_detail_go_back"
    const val event_detail_visit_website = "event_detail_visit_website"
    const val event_detail_confirm = "event_detail_confirm"
    const val event_detail_registration_note = "event_detail_registration_note"
    const val event_detail_registration_closed = "event_detail_registration_closed"
    const val event_detail_registration_confirmed = "event_detail_registration_confirmed"
    const val event_detail_remove = "event_detail_remove"
    const val event_detail_remove_dialog = "event_detail_remove_dialog"
    const val event_detail_remove_cancel = "event_detail_remove_cancel"
    const val event_detail_remove_confirm = "event_detail_remove_confirm"
    const val event_detail_registration_error = "event_detail_registration_error"
    const val event_detail_registration_retry = "event_detail_registration_retry"
    const val events_next_days = "events_next_days"
    const val events_later = "events_later"
    const val event_detail_started = "event_detail_started"
    const val event_detail_date = "event_detail_date"
    const val event_detail_dock = "event_detail_dock"

    const val symptoms_screen = "symptoms_screen"
    const val symptom_back_button = "symptom_back_button"
    const val symptom_journal_loading = "symptom_journal_loading"
    const val symptom_journal_error = "symptom_journal_error"
    const val symptom_journal_retry = "symptom_journal_retry"
    const val symptom_journal_empty = "symptom_journal_empty"
    const val symptom_journal_list = "symptom_journal_list"
    const val symptom_journal_week = "symptom_journal_week"
    const val symptom_detail_screen = "symptom_detail_screen"
    const val symptom_detail_loading = "symptom_detail_loading"
    const val symptom_detail_error = "symptom_detail_error"
    const val symptom_detail_retry = "symptom_detail_retry"
    const val symptom_detail_not_found = "symptom_detail_not_found"
    const val symptom_detail_content = "symptom_detail_content"
    const val symptom_detail_when = "symptom_detail_when"
    const val symptom_detail_intensity = "symptom_detail_intensity"
    const val symptom_detail_notes = "symptom_detail_notes"
    const val symptom_add_screen = "symptom_add_screen"
    const val symptom_add_back = "symptom_add_back"
    const val symptom_add_intensity = "symptom_add_intensity"
    const val symptom_add_intensity_value = "symptom_add_intensity_value"
    const val symptom_add_intensity_clear = "symptom_add_intensity_clear"
    const val symptom_add_intensity_track = "symptom_add_intensity_track"
    const val symptom_add_strengths = "symptom_add_strengths"
    const val symptom_add_overall = "symptom_add_overall"
    const val symptom_add_when = "symptom_add_when"
    const val symptom_add_notes = "symptom_add_notes"
    const val symptom_add_other_name = "symptom_add_other_name"
    const val symptom_add_save = "symptom_add_save"
    const val symptom_add_saving = "symptom_add_saving"
    const val symptom_add_date_picker = "symptom_add_date_picker"
    const val symptom_add_time_picker = "symptom_add_time_picker"
    const val symptom_add_picker_confirm = "symptom_add_picker_confirm"
    const val symptom_add_picker_cancel = "symptom_add_picker_cancel"
    const val symptom_journal_add = "symptom_journal_add"
    const val symptom_detail_delete = "symptom_detail_delete"
    const val symptom_delete_dialog = "symptom_delete_dialog"
    const val symptom_delete_confirm = "symptom_delete_confirm"
    const val symptom_delete_cancel = "symptom_delete_cancel"
    const val symptom_delete_error = "symptom_delete_error"
    const val symptom_edit_loading = "symptom_edit_loading"
    const val symptom_edit_error = "symptom_edit_error"
    const val symptom_edit_retry = "symptom_edit_retry"
    const val symptom_edit_unavailable = "symptom_edit_unavailable"
    const val symptom_edit_not_found = "symptom_edit_not_found"
    const val symptom_detail_edit = "symptom_detail_edit"
    const val symptom_detail_symptoms = "symptom_detail_symptoms"

    const val symptom_add_speak = "symptom_add_speak"
    const val symptom_add_drafted = "symptom_add_drafted"
    const val symptom_voice_screen = "symptom_voice_screen"
    const val symptom_voice_close = "symptom_voice_close"
    const val symptom_voice_lake = "symptom_voice_lake"
    const val symptom_voice_headline = "symptom_voice_headline"
    const val symptom_voice_transcript = "symptom_voice_transcript"
    const val symptom_voice_picked_up = "symptom_voice_picked_up"
    const val symptom_voice_done = "symptom_voice_done"
    const val symptom_voice_start_over = "symptom_voice_start_over"
    const val symptom_voice_try_again = "symptom_voice_try_again"
    const val symptom_voice_type_instead = "symptom_voice_type_instead"
    const val symptom_voice_allow = "symptom_voice_allow"
    const val symptom_voice_open_settings = "symptom_voice_open_settings"
    const val symptom_voice_download = "symptom_voice_download"
    const val symptom_voice_not_now = "symptom_voice_not_now"
    const val symptom_voice_downloading = "symptom_voice_downloading"
    const val symptom_voice_online_only = "symptom_voice_online_only"
    const val symptom_add_intensity_scale = "symptom_add_intensity_scale"
    const val symptom_add_types = "symptom_add_types"
    // Symptoms summary
    const val symptom_summary_screen = "symptom_summary_screen"
    const val symptom_summary_loading = "symptom_summary_loading"
    const val symptom_summary_error = "symptom_summary_error"
    const val symptom_summary_retry = "symptom_summary_retry"
    const val symptom_summary_list = "symptom_summary_list"
    const val symptom_summary_appointment = "symptom_summary_appointment"
    const val symptom_summary_period = "symptom_summary_period"
    const val symptom_summary_headline = "symptom_summary_headline"
    const val symptom_summary_chart = "symptom_summary_chart"
    const val symptom_summary_empty = "symptom_summary_empty"
    const val symptom_journal_summary = "symptom_journal_summary"
    const val symptom_summary_change_period = "symptom_summary_change_period"
    const val symptom_summary_sheet = "symptom_summary_sheet"
    const val symptom_summary_picker = "symptom_summary_picker"
    const val symptom_summary_picker_confirm = "symptom_summary_picker_confirm"
    const val symptom_summary_picker_cancel = "symptom_summary_picker_cancel"
    const val symptom_summary_show_doctor = "symptom_summary_show_doctor"
    const val symptom_summary_doctor = "symptom_summary_doctor"
    const val symptom_summary_doctor_close = "symptom_summary_doctor_close"
    const val symptom_summary_doctor_list = "symptom_summary_doctor_list"
    const val symptom_summary_doctor_heading = "symptom_summary_doctor_heading"
    const val symptom_summary_doctor_table = "symptom_summary_doctor_table"
    const val symptom_summary_doctor_empty = "symptom_summary_doctor_empty"
    const val symptom_summary_share = "symptom_summary_share"
    const val symptom_share_screen = "symptom_share_screen"
    const val symptom_share_making = "symptom_share_making"
    const val symptom_share_preview = "symptom_share_preview"
    const val symptom_share_pages = "symptom_share_pages"
    const val symptom_share_error = "symptom_share_error"
    const val symptom_share_note = "symptom_share_note"
    const val symptom_share_button = "symptom_share_button"
    const val symptom_share_retry = "symptom_share_retry"
    const val prescriptions_screen = "prescriptions_screen"
    const val care_circle_screen = "care_circle_screen"
    // Settings
    const val settings_appearance = "settings_appearance"
    const val settings_retry = "settings_retry"
    const val settings_loading = "settings_loading"
    const val settings_save_error = "settings_save_error"
    const val appearance_screen = "appearance_screen"
    const val appearance_device = "appearance_device"
    const val appearance_light = "appearance_light"
    const val appearance_dark = "appearance_dark"
    const val appearance_selected = "appearance_selected"
    const val settings_screen = "settings_screen"
    const val settings_back = "settings_back"
    const val profile_settings = "profile_settings"
    const val settings_language = "settings_language"
    const val language_screen = "language_screen"
    const val language_device = "language_device"
    const val language_english = "language_english"
    const val language_french = "language_french"
    const val settings_date_time = "settings_date_time"
    const val settings_date_time_screen = "settings_date_time_screen"
    const val settings_time_format = "settings_time_format"
    const val settings_time_format_screen = "settings_time_format_screen"
    const val settings_date_format = "settings_date_format"
    const val settings_date_format_screen = "settings_date_format_screen"
    const val settings_format_preview = "settings_format_preview"
    const val settings_text_size = "settings_text_size"
    const val settings_notifications = "settings_notifications"
    const val settings_care_circle = "settings_care_circle"
    const val settings_tour = "settings_tour"
    const val notification_settings_screen = "notification_settings_screen"
    const val notification_settings_access = "notification_settings_access"
    const val notification_settings_access_action = "notification_settings_access_action"
    const val notification_settings_summary_card = "notification_settings_summary_card"

    /** Identifies a clock-format option by its stable preference name. */
    fun settingsTimeChoice(name: String) = "settings_time_choice_$name"

    /** Identifies a date-format option by its stable preference name. */
    fun settingsDateChoice(name: String) = "settings_date_choice_$name"

    /**
     * Identifies a Notifications settings switch by its reminder category's name, preceded on a
     * caregiver's screen by the patient's uid and `_`.
     */
    fun notificationSettingsSwitch(name: String) = "notification_settings_switch_$name"

    const val settings_about = "settings_about"
    const val settings_about_screen = "settings_about_screen"
    const val settings_scan_notice = "settings_scan_notice"

    // Profile
    const val profile_edit = "profile_edit"
    const val edit_profile_screen = "edit_profile_screen"
    const val edit_profile_back = "edit_profile_back"
    const val edit_profile_cancel = "edit_profile_cancel"
    const val edit_profile_first_name = "edit_profile_first_name"
    const val edit_profile_family_name = "edit_profile_family_name"
    const val edit_profile_save = "edit_profile_save"
    const val edit_profile_saving = "edit_profile_saving"
    const val edit_profile_save_error = "edit_profile_save_error"
    const val edit_profile_loading = "edit_profile_loading"
    const val edit_profile_unavailable = "edit_profile_unavailable"
    const val edit_profile_load_error = "edit_profile_load_error"
    const val edit_profile_retry = "edit_profile_retry"
    const val profile_screen = "profile_screen"
    const val profile_back = "profile_back"
    const val profile_loading = "profile_loading"
    const val profile_signed_out = "profile_signed_out"
    const val profile_missing = "profile_missing"
    const val profile_error = "profile_error"
    const val profile_retry = "profile_retry"
    const val profile_header = "profile_header"
    const val profile_initial = "profile_initial"
    const val profile_name = "profile_name"
    const val profile_member_since = "profile_member_since"
    const val profile_information = "profile_information"
    const val profile_first_name = "profile_first_name"
    const val profile_family_name = "profile_family_name"
    const val profile_email = "profile_email"
    const val profile_cancer_type = "profile_cancer_type"
    const val profile_sign_out = "profile_sign_out"
    const val auth_cleanup = "auth_cleanup"
    const val auth_cleanup_retry = "auth_cleanup_retry"
    const val profile_sign_out_dialog = "profile_sign_out_dialog"
    const val profile_sign_out_confirm = "profile_sign_out_confirm"
    const val profile_sign_out_cancel = "profile_sign_out_cancel"
    const val profile_sign_out_error = "profile_sign_out_error"
    const val profile_hospital = "profile_hospital"
    const val profile_date_of_birth = "profile_date_of_birth"
    const val edit_profile_date_of_birth = "edit_profile_date_of_birth"
    const val edit_profile_date_of_birth_pick = "edit_profile_date_of_birth_pick"
    const val edit_profile_date_of_birth_picker = "edit_profile_date_of_birth_picker"
    const val edit_profile_date_of_birth_confirm = "edit_profile_date_of_birth_confirm"
    const val edit_profile_date_of_birth_cancel = "edit_profile_date_of_birth_cancel"
    const val cancer_type_field = "cancer_type_field"
    const val cancer_type_suggestions = "cancer_type_suggestions"
    const val cancer_type_suggestion = "cancer_type_suggestion"
    const val profile_top_bar = "profile_top_bar"
    const val edit_profile_top_bar = "edit_profile_top_bar"
    const val profile_information_card = "profile_information_card"

    fun overviewTodayItem(itemId: String) = "overview_today_item_$itemId"

    fun overviewMedication(key: String) = "overview_medication_$key"

    fun overviewDoseButton(key: String) = "overview_dose_button_$key"

    fun overviewDoseBar(key: String) = "overview_dose_bar_$key"

    /** A check-in tile on the Overview, by its symptom type's name. */
    fun overviewCheckIn(type: String) = "overview_check_in_$type"

    /** A symptom tile of the check-in's sheet, by its symptom type's name. */
    fun overviewCheckInSheet(type: String) = "overview_check_in_sheet_$type"

    /** The locked card of a section the patient keeps private, by its [CarePermission] name. */
    fun caregiverOverviewPrivate(section: String) = "caregiver_overview_private_$section"

    /** A row of "Help Alex", by its [HelpAction] name. */
    fun caregiverHelpAction(action: String) = "caregiver_help_action_$action"

    /** A ready-made note in "A note for Alex", by its `NotePhrase` name. */
    fun gentleNotePhrase(phrase: String) = "gentle_note_phrase_$phrase"

    fun symptomJournalItem(symptomId: String) = "symptom_journal_item_$symptomId"

    /** The header of a day of the journal; [date] is ISO, e.g. `2026-10-05`. */
    fun symptomJournalDay(date: String) = "symptom_journal_day_$date"

    /** The bar of a day in the journal's "This week" chart; [date] is ISO. */
    fun symptomJournalWeekDay(date: String) = "symptom_journal_week_day_$date"

    /** The drawn bar (or dot, or baseline) of a day in the "This week" chart; [date] is ISO. */
    fun symptomJournalWeekBar(date: String) = "symptom_journal_week_bar_$date"

    /** The chip of a symptom type on the add screen; [type] is its enum name, e.g. `FATIGUE`. */
    fun symptomAddType(type: String) = "symptom_add_type_$type"

    /** The chip choosing which picked symptom the slider sets; [type] is its enum name. */
    fun symptomAddStrengthChip(type: String) = "symptom_add_strength_chip_$type"

    /**
     * The strength bar of a symptom on its detail, by
     * [com.github.se.oncompanion.model.symptom.SymptomType] name.
     */
    fun symptomDetailStrengthBar(type: String) = "symptom_detail_strength_bar_$type"

    /**
     * The icon of a symptom in a journal row or on its detail, by
     * [com.github.se.oncompanion.model.symptom.SymptomType] name.
     */
    fun symptomIcon(type: String) = "symptom_icon_$type"

    /** The "+2" on the icon of a journal entry with several symptoms, by entry id. */
    fun symptomJournalMore(symptomId: String) = "symptom_journal_more_$symptomId"

    /**
     * A choice of the summary's period sheet, by
     * [com.github.se.oncompanion.domain.symptom.SummaryPeriod] name, e.g. `LastSevenDays`.
     */
    fun symptomSummaryChoice(period: String) = "symptom_summary_choice_$period"

    /** The drawn bar (or dot) of a day in the summary's chart; [date] is ISO. */
    fun symptomSummaryBar(date: String) = "symptom_summary_bar_$date"

    /** A symptom of the summary, by its type's name, and for "Other" its name too. */
    fun symptomSummarySymptom(key: String) = "symptom_summary_symptom_$key"

    /** The header of a day of the summary's entries; [date] is ISO. */
    fun symptomSummaryDay(date: String) = "symptom_summary_day_$date"

    /** An entry of the summary, by its ID. */
    fun symptomSummaryEntry(symptomId: String) = "symptom_summary_entry_$symptomId"

    /** The chevron at the end of a journal entry's row, by entry id. */
    fun symptomJournalChevron(symptomId: String) = "symptom_journal_chevron_$symptomId"

    // Care circle
    const val care_circle_back_button = "care_circle_back_button"
    const val care_circle_loading = "care_circle_loading"
    const val care_circle_empty = "care_circle_empty"
    const val care_circle_empty_add_button = "care_circle_empty_add_button"
    const val care_circle_error = "care_circle_error"
    const val care_circle_retry_button = "care_circle_retry_button"
    const val care_circle_member_list = "care_circle_member_list"
    const val care_circle_members_count = "care_circle_members_count"
    const val care_circle_add_member_fab = "care_circle_add_member_fab"

    fun careCircleMember(uid: String) = "care_circle_member_$uid"

    const val care_circle_pending_section = "care_circle_pending_section"
    const val care_circle_pending_label = "care_circle_pending_label"

    /** The row of the invitation whose invite code is [inviteCode]. */
    fun careCircleInvite(inviteCode: String) = "care_circle_invite_$inviteCode"

    // Care circle member details
    const val care_circle_member_screen = "care_circle_member_screen"
    const val care_circle_member_back_button = "care_circle_member_back_button"
    const val care_circle_member_loading = "care_circle_member_loading"
    const val care_circle_member_not_found = "care_circle_member_not_found"
    const val care_circle_member_error = "care_circle_member_error"
    const val care_circle_member_retry_button = "care_circle_member_retry_button"
    const val care_circle_member_details = "care_circle_member_details"
    const val care_circle_member_initial = "care_circle_member_initial"
    const val care_circle_member_name = "care_circle_member_name"
    const val care_circle_member_subtitle = "care_circle_member_subtitle"
    const val care_circle_member_email = "care_circle_member_email"
    const val care_circle_member_edit_button = "care_circle_member_edit_button"
    const val care_circle_member_remove_button = "care_circle_member_remove_button"
    const val care_circle_member_remove_dialog = "care_circle_member_remove_dialog"
    const val care_circle_member_remove_confirm = "care_circle_member_remove_confirm"
    const val care_circle_member_remove_dismiss = "care_circle_member_remove_dismiss"
    const val care_circle_member_remove_error = "care_circle_member_remove_error"

    /** The row showing whether the member can see [permissionName], e.g. "PLANNING". */
    fun careCircleMemberPermission(permissionName: String) =
        "care_circle_member_permission_$permissionName"

    /** Whether the member can add to [permissionName], read-only, e.g. "SYMPTOMS". */
    fun careCircleMemberCanAdd(permissionName: String) =
        "care_circle_member_can_add_$permissionName"

    /** Whether the member can edit and delete in [permissionName], read-only. */
    fun careCircleMemberCanEditAndDelete(permissionName: String) =
        "care_circle_member_can_edit_and_delete_$permissionName"

    const val care_circle_member_no_permissions = "care_circle_member_no_permissions"

    // Add a care circle member
    const val care_circle_form_screen = "care_circle_form_screen"
    const val care_circle_form_back_button = "care_circle_form_back_button"
    const val care_circle_form_first_name = "care_circle_form_first_name"
    const val care_circle_form_family_name = "care_circle_form_family_name"
    const val care_circle_form_relationship = "care_circle_form_relationship"
    const val care_circle_form_email = "care_circle_form_email"
    const val care_circle_form_can_see = "care_circle_form_can_see"
    const val care_circle_form_save_button = "care_circle_form_save_button"
    const val care_circle_form_saving = "care_circle_form_saving"
    const val care_circle_form_missing = "care_circle_form_missing"
    const val care_circle_form_save_error = "care_circle_form_save_error"
    const val care_circle_form_loading = "care_circle_form_loading"
    const val care_circle_form_not_found = "care_circle_form_not_found"
    const val care_circle_form_load_error = "care_circle_form_load_error"

    /** The relationship [relationshipName] in the relationship menu, e.g. "DAUGHTER". */
    fun careCircleFormRelationshipOption(relationshipName: String) =
        "care_circle_form_relationship_$relationshipName"

    /** The switch giving access to [permissionName], e.g. "PLANNING". */
    fun careCircleFormPermission(permissionName: String) =
        "care_circle_form_permission_$permissionName"

    /** The switch letting the member add to [permissionName], e.g. "SYMPTOMS". */
    fun careCircleFormCanAdd(permissionName: String) = "care_circle_form_can_add_$permissionName"

    /** The switch letting the member edit and delete in [permissionName]. */
    fun careCircleFormCanEditAndDelete(permissionName: String) =
        "care_circle_form_can_edit_and_delete_$permissionName"

    /** Under the email warning: opens the invitation that already has this email. */
    const val care_circle_form_open_invite = "care_circle_form_open_invite"

    // Join a care circle
    const val join_circle_header = "join_circle_header"
    const val join_circle_screen = "join_circle_screen"
    const val join_circle_code_field = "join_circle_code_field"
    const val join_circle_join_button = "join_circle_join_button"
    const val join_circle_no_code_hint = "join_circle_no_code_hint"
    const val join_circle_profile = "join_circle_profile"
    const val join_circle_joining = "join_circle_joining"
    const val join_circle_joined = "join_circle_joined"
    const val join_circle_continue = "join_circle_continue"
    const val join_circle_back = "join_circle_back"

    // Whose care?
    const val whose_care_screen = "whose_care_screen"
    const val whose_care_back = "whose_care_back"
    const val whose_care_loading = "whose_care_loading"
    const val whose_care_error = "whose_care_error"
    const val whose_care_empty = "whose_care_empty"
    const val whose_care_action = "whose_care_action"
    const val whose_care_join_another = "whose_care_join_another"
    const val whose_care_unconfirmed = "whose_care_unconfirmed"
    const val whose_care_secondary_action = "whose_care_secondary_action"

    /** The row of the followed patient [uid] in "Whose care?". */
    fun whoseCarePatient(uid: String) = "whose_care_patient_$uid"

    /** The "Whose care?" sheet over the caregiver's Overview, and its "Follow someone new" row. */
    const val whose_care_sheet = "whose_care_sheet"
    const val whose_care_follow_new = "whose_care_follow_new"

    /** What [uid] logged last, under their name in the sheet. */
    fun whoseCareNews(uid: String) = "whose_care_news_$uid"

    /** The dot after [uid]'s name when they logged something the caregiver hasn't seen. */
    fun whoseCareNewDot(uid: String) = "whose_care_new_dot_$uid"

    // The caregiver header's "Whose care?" button when something is new
    const val overview_whose_care_dot = "overview_whose_care_dot"
    const val overview_whose_care_glow = "overview_whose_care_glow"

    /** The sheet's "You can also tap a boat on the lake." */
    const val whose_care_lake_hint = "whose_care_lake_hint"

    /** The sheet's people, or what stands in their place, and "Follow someone new". */
    const val whose_care_people = "whose_care_people"

    /** [uid]'s boat on the caregiver's lake, wherever it sails. */
    fun caregiverLakeBoat(uid: String) = "caregiver_lake_boat_$uid"

    /** The label of the person shown now, under the notch's boat. */
    const val caregiver_lake_shown = "caregiver_lake_shown"

    /** What tapping [uid]'s boat behind does: show their day. */
    fun caregiverLakeSwitch(uid: String) = "caregiver_lake_switch_$uid"

    /** The small far boat that opens "Whose care?", for the people without a boat. */
    const val caregiver_lake_more = "caregiver_lake_more"

    /** Around the boat shown and the one behind it, as the guided tour rings them. */
    const val caregiver_lake_boats = "caregiver_lake_boats"

    const val removed_from_circle_snackbar = "removed_from_circle_snackbar"

    // Caregiver mode: a section the patient doesn't share
    const val not_shared = "not_shared"
    // Caregiver mode: who added an entry for the patient
    const val added_by = "added_by"
    // Who last edited an entry for the patient
    const val edited_by = "edited_by"

    // Care circle invite code
    const val care_circle_invite_screen = "care_circle_invite_screen"
    const val care_circle_invite_back_button = "care_circle_invite_back_button"
    const val care_circle_invite_loading = "care_circle_invite_loading"
    const val care_circle_invite_error = "care_circle_invite_error"
    const val care_circle_invite_retry_button = "care_circle_invite_retry_button"
    const val care_circle_invite_not_found = "care_circle_invite_not_found"
    const val care_circle_invite_code = "care_circle_invite_code"
    const val care_circle_invite_valid = "care_circle_invite_valid"
    const val care_circle_invite_sync_warning = "care_circle_invite_sync_warning"
    const val care_circle_invite_expired = "care_circle_invite_expired"
    const val care_circle_invite_email_button = "care_circle_invite_email_button"
    const val care_circle_invite_share_button = "care_circle_invite_share_button"
    const val care_circle_invite_copy_button = "care_circle_invite_copy_button"
    const val care_circle_invite_renew_button = "care_circle_invite_renew_button"
    const val care_circle_invite_cancel_button = "care_circle_invite_cancel_button"
    const val care_circle_invite_cancel_dialog = "care_circle_invite_cancel_dialog"
    const val care_circle_invite_cancel_confirm = "care_circle_invite_cancel_confirm"
    const val care_circle_invite_cancel_dismiss = "care_circle_invite_cancel_dismiss"
    const val care_circle_invite_action_error = "care_circle_invite_action_error"
    const val care_circle_invite_joined = "care_circle_invite_joined"
    const val care_circle_invite_back_to_circle_button = "care_circle_invite_back_to_circle_button"

    // Prescriptions
    const val prescription_form_screen = "prescription_form_screen"
    const val prescription_form_band = "prescription_form_band"
    const val prescription_form_back_button = "prescription_form_back_button"
    const val prescription_form_prescribed_by_field = "prescription_form_prescribed_by_field"
    const val prescription_form_date_field = "prescription_form_date_field"
    const val prescription_form_medication_title = "prescription_form_medication_title"
    const val prescription_form_medication_name_field = "prescription_form_medication_name_field"
    const val prescription_form_dosage_field = "prescription_form_dosage_field"
    const val prescription_form_frequency_field = "prescription_form_frequency_field"
    const val prescription_form_start_date_field = "prescription_form_start_date_field"
    const val prescription_form_duration_field = "prescription_form_duration_field"
    const val prescription_form_remove_medication_button =
        "prescription_form_remove_medication_button"
    const val prescription_form_add_medication_button = "prescription_form_add_medication_button"
    const val prescription_form_save_button = "prescription_form_save_button"
    const val prescription_form_saving = "prescription_form_saving"
    const val prescription_form_date_picker = "prescription_form_date_picker"
    const val prescription_form_date_picker_confirm = "prescription_form_date_picker_confirm"
    const val prescription_form_date_picker_cancel = "prescription_form_date_picker_cancel"
    const val prescription_form_loading = "prescription_form_loading"
    const val prescription_form_not_found = "prescription_form_not_found"
    const val prescription_form_not_signed_in = "prescription_form_not_signed_in"
    const val prescription_form_load_error = "prescription_form_load_error"
    const val prescription_form_retry_button = "prescription_form_retry_button"

    /** The row of a medication that isn't open; [position] is its position in the form. */
    fun prescriptionFormMedicationRow(position: Int) = "prescription_form_medication_row_$position"

    const val prescriptions_back_button = "prescriptions_back_button"
    const val prescriptions_loading = "prescriptions_loading"
    const val prescriptions_error = "prescriptions_error"
    const val prescriptions_retry_button = "prescriptions_retry_button"
    const val prescriptions_empty = "prescriptions_empty"
    const val prescriptions_list = "prescriptions_list"
    const val prescriptions_active_header = "prescriptions_active_header"
    const val prescriptions_completed_header = "prescriptions_completed_header"
    const val prescriptions_add_dock = "prescriptions_add_dock"
    const val prescriptions_enter_manually_button = "prescriptions_enter_manually_button"
    const val prescriptions_scan_button = "prescriptions_scan_button"
    const val prescriptions_waiting_header = "prescriptions_waiting_header"

    /** One prescription of the list. */
    fun prescriptionsItem(prescriptionId: String) = "prescriptions_item_$prescriptionId"

    /** The close button of a prescription the caregiver added, once decided. */
    fun prescriptionsDismiss(prescriptionId: String) = "prescriptions_dismiss_$prescriptionId"

    /** Under "Waiting for Anne to check it": why the prescription waits for the patient. */
    fun prescriptionsWaitingWhy(prescriptionId: String) =
        "prescriptions_waiting_why_$prescriptionId"

    /** Where a medication of the list is today, e.g. "Active · until Oct 3". */
    fun prescriptionsMedicationStatus(medicationId: String) =
        "prescriptions_medication_status_$medicationId"

    const val prescription_detail_screen = "prescription_detail_screen"
    const val prescription_detail_back_button = "prescription_detail_back_button"
    const val prescription_detail_loading = "prescription_detail_loading"
    const val prescription_detail_error = "prescription_detail_error"
    const val prescription_detail_retry_button = "prescription_detail_retry_button"
    const val prescription_detail_not_found = "prescription_detail_not_found"
    const val prescription_detail_content = "prescription_detail_content"
    const val prescription_detail_prescribed_by = "prescription_detail_prescribed_by"
    const val prescription_detail_date = "prescription_detail_date"
    const val prescription_detail_medications_header = "prescription_detail_medications_header"
    const val prescription_detail_edit_button = "prescription_detail_edit_button"
    const val prescription_detail_delete_button = "prescription_detail_delete_button"
    const val prescription_delete_dialog = "prescription_delete_dialog"
    const val prescription_delete_confirm = "prescription_delete_confirm"
    const val prescription_delete_cancel = "prescription_delete_cancel"
    const val prescription_delete_error = "prescription_delete_error"

    const val prescription_already_saved_dialog = "prescription_already_saved_dialog"
    const val prescription_already_saved_keep_editing = "prescription_already_saved_keep_editing"
    const val prescription_already_saved_save_anyway = "prescription_already_saved_save_anyway"
    const val prescription_renewal_notice = "prescription_renewal_notice"
    const val prescription_confirm_notice = "prescription_confirm_notice"
    const val prescription_form_reject_button = "prescription_form_reject_button"
    const val prescription_reject_dialog = "prescription_reject_dialog"
    const val prescription_reject_confirm = "prescription_reject_confirm"
    const val prescription_reject_cancel = "prescription_reject_cancel"
    const val prescriptions_no_access = "prescriptions_no_access"
    const val prescription_detail_no_access = "prescription_detail_no_access"

    /** One medication of the prescription detail. */
    fun prescriptionDetailMedication(medicationId: String) =
        "prescription_detail_medication_$medicationId"

    /** Where one medication of the prescription detail is today. */
    fun prescriptionDetailMedicationStatus(medicationId: String) =
        "prescription_detail_medication_status_$medicationId"

    /** How many of the prescription's medications are active today, under its date. */
    const val prescription_detail_status = "prescription_detail_status"

    /** The dock at the bottom of the prescription detail, with Edit. */
    const val prescription_detail_dock = "prescription_detail_dock"

    const val prescription_form_not_allowed = "prescription_form_not_allowed"
    const val prescription_form_prescription_card = "prescription_form_prescription_card"
    const val prescription_form_medications_heading = "prescription_form_medications_heading"
    const val prescription_form_medication_card = "prescription_form_medication_card"
    const val prescription_form_save_bar = "prescription_form_save_bar"
    const val prescription_form_note_card = "prescription_form_note_card"
    const val prescription_form_note_field = "prescription_form_note_field"
    const val prescription_form_note_counter = "prescription_form_note_counter"
    const val prescription_detail_note = "prescription_detail_note"

    // Medication detail
    const val medication_detail_screen = "medication_detail_screen"
    const val medication_detail_back = "medication_detail_back"
    const val medication_detail_content = "medication_detail_content"
    const val medication_detail_prescription = "medication_detail_prescription"
    const val medication_detail_loading = "medication_detail_loading"
    const val medication_detail_feedback = "medication_detail_feedback"
    const val medication_detail_retry = "medication_detail_retry"
    const val medication_detail_card = "medication_detail_card"
    const val medication_detail_status = "medication_detail_status"
    const val medication_detail_dock = "medication_detail_dock"

    // Prescription scan
    const val prescription_scan_notice = "prescription_scan_notice"
    const val prescription_scan_notice_body = "prescription_scan_notice_body"
    const val prescription_scan_notice_accept = "prescription_scan_notice_accept"
    const val prescription_scan_notice_back = "prescription_scan_notice_back"
    const val prescription_scan_screen = "prescription_scan_screen"
    const val prescription_scan_tip = "prescription_scan_tip"
    const val prescription_scan_tip_dont_show_again = "prescription_scan_tip_dont_show_again"
    const val prescription_scan_tip_got_it = "prescription_scan_tip_got_it"
    const val prescription_scan_close_button = "prescription_scan_close_button"
    const val prescription_scan_permission_pending = "prescription_scan_permission_pending"
    const val prescription_scan_viewfinder = "prescription_scan_viewfinder"
    const val prescription_scan_camera_starting = "prescription_scan_camera_starting"
    const val prescription_scan_camera_off = "prescription_scan_camera_off"
    const val prescription_scan_enter_manually_button = "prescription_scan_enter_manually_button"
    const val prescription_scan_open_settings_button = "prescription_scan_open_settings_button"
    const val prescription_scan_capture_error = "prescription_scan_capture_error"
    const val prescription_scan_capture_button = "prescription_scan_capture_button"
    const val prescription_scan_capturing = "prescription_scan_capturing"
    const val prescription_scan_framing_guide = "prescription_scan_framing_guide"
    const val prescription_scan_photo_preview = "prescription_scan_photo_preview"
    const val prescription_scan_photo = "prescription_scan_photo"
    const val prescription_scan_photo_unreadable = "prescription_scan_photo_unreadable"
    const val prescription_scan_retake_button = "prescription_scan_retake_button"
    const val prescription_scan_use_photo_button = "prescription_scan_use_photo_button"
    const val prescription_scan_reading = "prescription_scan_reading"
    const val prescription_scan_nothing_read = "prescription_scan_nothing_read"
    const val prescription_scan_nothing_read_enter_manually_button =
        "prescription_scan_nothing_read_enter_manually_button"
    const val prescription_scan_nothing_read_retake_button =
        "prescription_scan_nothing_read_retake_button"
    const val prescription_scan_steps = "prescription_scan_steps"
    const val prescription_scan_step_done = "prescription_scan_step_done"

    fun prescriptionScanStep(step: Int) = "prescription_scan_step_$step"

    // Reviewing the scanned prescription in the prescription form
    const val prescription_review_notice = "prescription_review_notice"

    /** Why a field is to check; [field] is "prescribed_by", "prescribed_on", or a detail's name. */
    fun prescriptionReviewFieldCheck(field: String) = "prescription_review_field_check_$field"

    /** What to check on the row of the medication at [position], when it isn't open. */
    fun prescriptionReviewRowCheck(position: Int) = "prescription_review_row_check_$position"

    // A change the server rejected and was undone
    const val rejected_write_snackbar = "rejected_write_snackbar"

    // Changes saved on the phone that wait to sync
    const val sync_status_line = "sync_status_line"
    const val sync_status_icon = "sync_status_icon"

    // Local reminder permissions
    const val reminder_permission_notice = "reminder_permission_notice"
    const val reminder_permission_action = "reminder_permission_action"

    // Shared dialog: the spinner while its action is on its way
    const val dialog_progress = "dialog_progress"

    // Shared message state: its round info tile
    const val message_state_icon = "message_state_icon"

    // The "Your circle" sheet and the care circle button that opens it
    const val circle_button = "circle_button"
    const val circle_button_dot = "circle_button_dot"
    const val circle_button_glow = "circle_button_glow"
    const val circle_button_add = "circle_button_add"
    const val circle_sheet = "circle_sheet"
    const val circle_sheet_loading = "circle_sheet_loading"
    const val circle_sheet_error = "circle_sheet_error"
    const val circle_sheet_retry = "circle_sheet_retry"
    const val circle_sheet_manage = "circle_sheet_manage"
    // Its title row, the part the patient's tour rings inside the circle
    const val circle_sheet_header = "circle_sheet_header"
    const val circle_sheet_members = "circle_sheet_members"
    const val circle_sheet_nobody_yet = "circle_sheet_nobody_yet"
    const val circle_sheet_seats = "circle_sheet_seats"
    const val circle_sheet_add_someone = "circle_sheet_add_someone"
    const val circle_sheet_nothing_today = "circle_sheet_nothing_today"
    const val circle_sheet_clear_all = "circle_sheet_clear_all"
    const val circle_sheet_clear_all_dialog = "circle_sheet_clear_all_dialog"
    const val circle_sheet_clear_all_confirm = "circle_sheet_clear_all_confirm"
    const val circle_sheet_clear_all_cancel = "circle_sheet_clear_all_cancel"

    /** The card of the "Your circle" notification with this ID. */
    fun circleSheetCard(notificationId: String) = "circle_sheet_card_$notificationId"

    /** The ✕ that clears the card of the notification with this ID from the sheet. */
    fun circleSheetClear(notificationId: String) = "circle_sheet_clear_$notificationId"

    /** What opens the item of the notification with this ID: its link, or a symptom's row. */
    fun circleSheetOpen(notificationId: String) = "circle_sheet_open_$notificationId"

    /** The title of the deleted item the notification with this ID is about. */
    fun circleSheetDeletedTitle(notificationId: String) =
        "circle_sheet_deleted_title_$notificationId"

    // The guided tour: its dimmed screen, the ring, the card and its actions
    const val tour_overlay = "tour_overlay"
    const val tour_ring = "tour_ring"
    const val tour_card = "tour_card"
    const val tour_progress = "tour_progress"
    const val tour_next = "tour_next"
    const val tour_back = "tour_back"
    const val tour_skip = "tour_skip"

    // Medication reminders in the prescription form
    const val medication_reminders = "medication_reminders"
    const val medication_reminders_switch = "medication_reminders_switch"
    const val medication_reminders_add_time = "medication_reminders_add_time"
    const val medication_reminders_picker = "medication_reminders_picker"
    const val medication_reminders_picker_confirm = "medication_reminders_picker_confirm"
    const val medication_reminders_picker_cancel = "medication_reminders_picker_cancel"

    /** The field of the reminder at [index] of the open medication. */
    fun medicationReminderTime(index: Int) = "medication_reminder_time_$index"

    /** The button that removes the reminder at [index]. */
    fun medicationReminderRemove(index: Int) = "medication_reminder_remove_$index"

    // Help & contacts, and its row in Settings
    const val settings_help_contacts = "settings_help_contacts"
    const val help_contacts_screen = "help_contacts_screen"

    /** The card of the directory group named [group]. */
    fun helpContactsGroup(group: String) = "help_contacts_group_$group"

    /** The directory entry with this [id]. */
    fun helpContactsEntry(id: String) = "help_contacts_entry_$id"

    /** The Call button of the directory entry with this [id]. */
    fun helpContactsCall(id: String) = "help_contacts_call_$id"
  }
}
