// Co-authored-by: Codex <noreply@openai.com>
// Co-authored-by: ChatGPT <noreply@openai.com>
// Co-authored-by: Claude Code <noreply@anthropic.com>

package com.github.se.oncompanion

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.text.AnnotatedString
import androidx.navigation.compose.ComposeNavigator
import androidx.navigation.testing.TestNavHostController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.se.oncompanion.model.carecircle.CarePermission
import com.github.se.oncompanion.model.medication.Medication
import com.github.se.oncompanion.model.medication.MedicationRepositoryFirestore
import com.github.se.oncompanion.model.medication.Prescription
import com.github.se.oncompanion.model.medication.PrescriptionConfirmation
import com.github.se.oncompanion.model.notification.NotificationKind
import com.github.se.oncompanion.resources.C
import com.github.se.oncompanion.ui.navigation.Route
import com.github.se.oncompanion.ui.navigation.Tab
import com.github.se.oncompanion.utils.CareCircleJourney
import com.github.se.oncompanion.utils.EmulatorTestData
import com.github.se.oncompanion.utils.EndToEndTestDriver
import com.github.se.oncompanion.utils.FirebaseEmulator
import com.github.se.oncompanion.utils.assertReturnsOffline
import com.github.se.oncompanion.utils.awaitScrolledTo
import com.google.firebase.firestore.Source
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The journeys of a patient and a caregiver, on two accounts, through real screens and Firebase
 * emulators. Only Google's account picker is replaced. Each journey creates its own accounts and
 * reuses the same sign-in helpers and cleanup rather than relying on another test running first.
 */
@RunWith(AndroidJUnit4::class)
class M2EndToEndTest {
  @get:Rule val compose = createAndroidComposeRule<AppHostActivity>()

  private val ui = EndToEndTestDriver(compose)

  private val journey = CareCircleJourney(compose, ui, "m2")
  private val run = journey.run
  private val ligueEvent = "m2-event-$run"
  private val patient = journey.patient
  private val caregiver = journey.caregiver
  private val circleName = journey.circleName
  private val credentials = journey.credentials
  private val patientNotes = "Patient entry $run"
  private val caregiverNotes = "Caregiver entry $run"
  private val editedNotes = "Edited by the caregiver $run"

  /** Starts signed out and tracks only this run's newly created identities. */
  @Before fun setUp() = journey.start()

  /** Clears the local session, then removes every account and event owned by this run. */
  @After
  fun tearDown() =
      journey.cleanUp({ runBlocking { EmulatorTestData.deleteRawDocument("events/$ligueEvent") } })

  /**
   * Checks shared symptoms and attribution, then revokes access and checks a fresh caregiver
   * session.
   */
  @Test
  fun patientAndCaregiver_shareLogAndRevokeSymptoms() {
    shareSymptomsWithTheCaregiver()
    openSymptoms(asPatient = false)
    assertSymptom("FATIGUE", patientNotes)
    assertReadOnly(patientNotes)
    ui.tag(C.Tag.symptom_journal_add).assertIsDisplayed().assertIsEnabled()
    logSymptom("NAUSEA", caregiverNotes, offline = true)
    assertCaregiverAttribution()
    assertSymptom("FATIGUE", patientNotes)
    ui.open(C.Tag.symptom_back_button, journey.caregiverTitle())
    journey.signOutThroughProfile()

    // Sign-out clears local data: an existing circle must be found again through Whose care.
    journey.signIn(caregiver, journey.caregiverTitle())
    openSymptoms(asPatient = false)
    assertSymptom("FATIGUE", patientNotes)
    assertSymptom("NAUSEA", caregiverNotes)
    assertReadOnly(patientNotes)
    assertCaregiverAttribution()
    ui.open(C.Tag.symptom_back_button, journey.caregiverTitle())
    journey.signOutThroughProfile()

    journey.signIn(patient, journey.patientGreeting())
    assertTheCaregiversSymptomIsNews()
    openSymptoms(asPatient = true)
    assertSymptom("FATIGUE", patientNotes)
    val addedBy = compose.activity.getString(R.string.symptom_added_by, circleName)
    val caregiverRow = symptomRow(caregiverNotes)
    ui.tag(C.Tag.symptom_journal_list).performScrollToNode(caregiverRow)
    ui.waitFor(caregiverRow and journey.text(addedBy)).assertIsDisplayed()
    // Detail proves the full notes and attribution belong to this exact saved entry.
    ui.open(caregiverRow, hasTestTag(C.Tag.symptom_detail_content))
    // The restyled detail puts notes and attribution after the recorded symptom fields.
    ui.waitFor(hasText(caregiverNotes)).reveal().assertIsDisplayed()
    ui.waitFor(hasTestTag(C.Tag.symptom_detail_notes) and journey.text(caregiverNotes))
        .assertIsDisplayed()
    ui.waitFor(hasTestTag(C.Tag.added_by) and hasText(addedBy), unmerged = true)
        .reveal()
        .assertIsDisplayed()
    ui.open(C.Tag.symptom_back_button, hasTestTag(C.Tag.symptom_journal_list))
    ui.open(C.Tag.symptom_back_button, journey.patientGreeting())
    journey.assertAcceptedMember()
    revokeSymptomSharing()
    leaveMember()
    journey.signOutThroughProfile()

    journey.signIn(caregiver, journey.caregiverTitle())
    // The medications card and the journal card use the same shared-sections snapshot; Planning's
    // spinner is independent. The journal is private now, so its card says so and has no "Full
    // journal". Both cards come after the medications card, below the fold on a small screen
    ui.tag(C.Tag.caregiverOverviewPrivate(CarePermission.SYMPTOMS.name))
        .reveal()
        .assertIsDisplayed()
    ui.tag(C.Tag.overview_medications).reveal().assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.caregiver_overview_full_journal).assertDoesNotExist()
    // Recompose without recreating the activity: its SessionStores retains the session's
    // CaregiverModeViewModel and chosen patient. Inject only now: retaining an external controller
    // across sign-out would interfere with the session boundary's navigation-store cleanup.
    lateinit var navigation: TestNavHostController
    compose.runOnUiThread { AppHostActivity.content.value = {} }
    compose.waitForIdle()
    compose.runOnUiThread {
      navigation =
          TestNavHostController(compose.activity).apply {
            navigatorProvider.addNavigator(ComposeNavigator())
          }
    }
    ui.startApp(credentials, navigation)
    ui.waitFor(journey.caregiverTitle()).assertIsDisplayed()
    // The shortcut is hidden; opening the guarded route must still show no symptom data.
    compose.runOnUiThread { navigation.navigate(Route.SYMPTOMS) }
    val notShared =
        compose.activity.getString(
            R.string.not_shared_title,
            patient.firstName,
            compose.activity.getString(R.string.permission_symptoms),
        )
    ui.waitFor(hasTestTag(C.Tag.not_shared) and journey.text(notShared)).assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.symptom_journal_list).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.symptom_journal_add).assertDoesNotExist()
  }

  /**
   * The patient lets the caregiver edit and delete symptoms, the caregiver edits the patient's
   * entry and deletes their own, which the patient is told of, then the patient takes back editing
   * and deleting but keeps sharing and adding.
   */
  @Test
  fun patientLetsTheCaregiverEditAndDeleteSymptoms_thenTakesItBack() {
    shareSymptomsWithTheCaregiver()
    // The caregiver logs an entry, which they can't change yet
    openSymptoms(asPatient = false)
    logSymptom("NAUSEA", caregiverNotes)
    assertReadOnly(caregiverNotes)
    ui.open(C.Tag.symptom_back_button, journey.caregiverTitle())
    journey.signOutThroughProfile()

    // An invitation can't let edit and delete: the patient turns it on for the member
    journey.signIn(patient, journey.patientGreeting())
    journey.assertAcceptedMember()
    setEditing(on = true)
    leaveMember()
    journey.signOutThroughProfile()

    journey.signIn(caregiver, journey.caregiverTitle())
    openSymptoms(asPatient = false)
    // The patient's own entry, so who edited it differs from who added it
    editNotes("FATIGUE", patientNotes, editedNotes)
    assertEditedByOwnName(editedNotes)
    deleteAfterCancellingOnce(caregiverNotes)
    ui.open(C.Tag.symptom_back_button, journey.caregiverTitle())
    journey.signOutThroughProfile()

    // The patient sees the edit, signed with the name they gave the member, on their own entry
    journey.signIn(patient, journey.patientGreeting())
    // They learn of both in "Your circle": the deleted entry by its symptom, with nothing to open,
    // and the edited one as it is now, with its link
    val deleted = cardOf(NotificationKind.SYMPTOM_DELETED)
    ui.open(C.Tag.circle_button, deleted)
    ui.waitFor(
            hasText(compose.activity.getString(R.string.symptom_type_nausea)) and
                hasAnyAncestor(deleted)
        )
        .assertIsDisplayed()
    compose.onNode(opensNewsOf(NotificationKind.SYMPTOM_DELETED), true).assertDoesNotExist()
    ui.waitFor(
        hasText(compose.activity.getString(R.string.symptom_type_fatigue), substring = true) and
            hasAnyAncestor(cardOf(NotificationKind.SYMPTOM_EDITED))
    )
    compose.onNode(opensNewsOf(NotificationKind.SYMPTOM_EDITED), true).assertExists()
    androidx.test.espresso.Espresso.pressBack()
    ui.waitFor(hasTestTag(C.Tag.circle_sheet), gone = true)
    openSymptoms(asPatient = true)
    // Once the journal has loaded, the deleted entry is gone for the patient too
    assertSymptom("FATIGUE", editedNotes)
    ui.waitFor(symptomRow(caregiverNotes), gone = true)
    ui.open(symptomRow(editedNotes), hasTestTag(C.Tag.symptom_detail_content))
    ui.waitFor(hasTestTag(C.Tag.symptom_detail_notes) and journey.text(editedNotes))
        .reveal()
        .assertIsDisplayed()
    val editedBy = compose.activity.getString(R.string.edited_by, circleName)
    ui.waitFor(hasTestTag(C.Tag.edited_by) and hasText(editedBy), unmerged = true)
        .reveal()
        .assertIsDisplayed()
    // The patient logged it: editing it doesn't make the caregiver its author
    compose.onNodeWithTag(C.Tag.added_by, useUnmergedTree = true).assertDoesNotExist()
    ui.open(C.Tag.symptom_back_button, hasTestTag(C.Tag.symptom_journal_list))
    ui.open(C.Tag.symptom_back_button, journey.patientGreeting())
    journey.assertAcceptedMember()
    setEditing(on = false)
    leaveMember()
    journey.signOutThroughProfile()

    // A fresh session still sees and adds symptoms, but can no longer edit or delete them
    journey.signIn(caregiver, journey.caregiverTitle())
    openSymptoms(asPatient = false)
    assertSymptom("FATIGUE", editedNotes)
    ui.tag(C.Tag.symptom_journal_add).assertIsDisplayed().assertIsEnabled()
    assertReadOnly(editedNotes)
  }

  /**
   * The caregiver adds an appointment for the patient from "+ Help": the patient finds it as news
   * in the "Your circle" sheet, and its card opens the appointment. Once the patient lets them, the
   * caregiver edits and then deletes it, and the patient is told of both.
   */
  @Test
  fun caregiversAppointment_isNewsThePatientCanOpen() {
    journey.inviteAndJoin(addPlanning = true)

    val title = "Blood test $run"
    val addAppointment = C.Tag.caregiverHelpAction("ADD_APPOINTMENT")
    ui.open(C.Tag.caregiver_overview_help, hasTestTag(addAppointment))
    ui.open(addAppointment, hasTestTag(C.Tag.appointment_title)).replaceText(title)
    ui.tag(C.Tag.appointment_time).performClick()
    ui.tag(C.Tag.appointment_confirm).performClick()
    runBlocking {
      assertReturnsOffline(FirebaseEmulator.firestore, "Caregiver appointment save") {
        ui.open(C.Tag.appointment_save, journey.caregiverTitle())
      }
    }
    journey.signOutThroughProfile()

    journey.signIn(patient, journey.patientGreeting())
    val opensIt = opensNewsOf(NotificationKind.APPOINTMENT_ADDED)
    ui.open(C.Tag.circle_button, opensIt)
    ui.waitFor(hasText(title) and hasAnyAncestor(cardOf(NotificationKind.APPOINTMENT_ADDED)))
        .assertIsDisplayed()
    ui.open(opensIt, hasTestTag(C.Tag.appointment_detail_content))
    ui.waitFor(hasText(title)).assertIsDisplayed()
    ui.open(C.Tag.appointment_back, journey.patientGreeting())

    // The patient lets the caregiver edit and delete in Planning: the caregiver renames the
    // appointment, then deletes it
    journey.assertAcceptedMember()
    setEditing(on = true, section = "PLANNING")
    leaveMember()
    journey.signOutThroughProfile()
    journey.signIn(caregiver, journey.caregiverTitle())
    val renamed = "Blood test moved $run"
    ui.open(
        hasTestTag(C.Tag.overview_next_up_planning_link) or
            hasTestTag(C.Tag.overview_nothing_planned),
        hasTestTag(C.Tag.planning_screen),
    )
    compose.awaitScrolledTo(C.Tag.planning_list, hasText(title), timeoutMillis = 15_000)
    ui.open(hasText(title), hasTestTag(C.Tag.appointment_detail_content))
    ui.open(C.Tag.appointment_detail_edit_button, hasTestTag(C.Tag.appointment_title))
        .replaceText(renamed)
    ui.open(C.Tag.appointment_save, hasTestTag(C.Tag.appointment_detail_content))
    ui.waitFor(hasText(renamed)).assertIsDisplayed()
    ui.open(C.Tag.appointment_detail_delete_button, hasTestTag(C.Tag.appointment_delete_dialog))
    ui.open(C.Tag.appointment_delete_confirm, hasTestTag(C.Tag.planning_screen))
    ui.open(C.Tag.planning_back, journey.caregiverTitle())
    journey.signOutThroughProfile()

    // The patient learns of both: the deletion by the title it had, with nothing to open
    journey.signIn(patient, journey.patientGreeting())
    val deleted = cardOf(NotificationKind.APPOINTMENT_DELETED)
    ui.open(C.Tag.circle_button, deleted)
    ui.waitFor(hasText(renamed, substring = true) and hasAnyAncestor(deleted)).assertIsDisplayed()
    compose.onNode(opensNewsOf(NotificationKind.APPOINTMENT_DELETED), true).assertDoesNotExist()
    compose.onNode(cardOf(NotificationKind.APPOINTMENT_EDITED), true).assertExists()
    androidx.test.espresso.Espresso.pressBack()
    ui.waitFor(hasTestTag(C.Tag.circle_sheet), gone = true)
  }

  /**
   * The patient changes their first name offline: the caregiver sees the new one once it synced,
   * then the next one live, while the patient's day is open.
   */
  @Test
  fun patientsNewFirstName_reachesTheCaregiver() {
    fun dayOf(name: String) =
        hasTestTag(C.Tag.caregiver_overview_day_title) and
            journey.text(compose.activity.getString(R.string.caregiver_overview_day, name))
    journey.inviteAndJoin()
    journey.signOutThroughProfile()

    journey.signIn(patient, journey.patientGreeting())
    ui.open(C.Tag.overview_shortcut_profile, hasTestTag(C.Tag.profile_edit))
    ui.open(C.Tag.profile_edit, hasTestTag(C.Tag.edit_profile_first_name)).replaceText("Samuel")
    runBlocking {
      assertReturnsOffline(FirebaseEmulator.firestore, "Renaming the patient") {
        ui.open(C.Tag.edit_profile_save, hasTestTag(C.Tag.profile_screen))
      }
    }
    ui.open(C.Tag.profile_sign_out, hasTestTag(C.Tag.profile_sign_out_confirm))
    ui.open(C.Tag.profile_sign_out_confirm, hasTestTag(C.Tag.sign_in_screen))

    journey.signIn(caregiver, dayOf("Samuel"))
    // As the patient's phone writes it on another rename
    runBlocking {
      EmulatorTestData.updateRawFields(
          "users/${caregiver.uid}/patients/${patient.uid}",
          """{"patientFirstName": {"stringValue": "Sammy"}}""",
          "patientFirstName",
      )
    }
    ui.waitFor(dayOf("Sammy")).assertIsDisplayed()
  }

  @Test
  fun openCaregiverAddForms_followRevocationAndRegrant() {
    journey.inviteAndJoin(addPlanning = true)
    assertAddRevocation(
        "LOG_SYMPTOM",
        C.Tag.symptom_add_notes,
        C.Tag.symptom_add_save,
        C.Tag.symptom_add_back,
        R.string.symptom_add_unavailable_hint,
    )
    assertAddRevocation(
        "ADD_APPOINTMENT",
        C.Tag.appointment_title,
        C.Tag.appointment_save,
        C.Tag.appointment_back,
        R.string.appointment_add_unavailable_hint,
    )
  }

  private fun assertAddRevocation(
      action: String,
      field: String,
      save: String,
      back: String,
      message: Int,
  ) {
    val add = C.Tag.caregiverHelpAction(action)
    ui.open(C.Tag.caregiver_overview_help, hasTestTag(add))
    ui.open(add, hasTestTag(field)).reveal().replaceText("Unsaved draft")
    changeAddAccess(false)
    ui.waitFor(hasText(compose.activity.getString(message), substring = true))
        .reveal()
        .assertIsDisplayed()
    compose.onNodeWithTag(field).assertDoesNotExist()
    compose.onNodeWithTag(save).assertDoesNotExist()
    // System Back removes the revoked form; the normal Add entry is hidden until regrant.
    androidx.test.espresso.Espresso.pressBack()
    ui.waitFor(journey.caregiverTitle())
    ui.tag(C.Tag.caregiver_overview_help).performClick()
    compose.onNodeWithTag(add).assertDoesNotExist()
    androidx.test.espresso.Espresso.pressBack()
    changeAddAccess(true)
    ui.open(C.Tag.caregiver_overview_help, hasTestTag(add))
    ui.open(add, hasTestTag(field))
    ui.waitFor(hasTestTag(field))
        .reveal()
        .assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
    ui.open(back, journey.caregiverTitle())
  }

  /** Updates only the member's add rights, as the patient's other device would. */
  private fun changeAddAccess(granted: Boolean) = runBlocking {
    val values =
        if (granted) """[{"stringValue":"SYMPTOMS"},{"stringValue":"PLANNING"}]""" else "[]"
    EmulatorTestData.replaceRawDocument(
        "users/${checkNotNull(patient.uid)}/circle",
        "${checkNotNull(caregiver.uid)}?updateMask.fieldPaths=canAdd",
        """{"canAdd":{"arrayValue":{"values":$values}}}""",
    )
  }

  /**
   * The caregiver confirms the patient's registration to a Ligue event: the patient's page of the
   * event, showing it confirmed, clears the news from the care circle button, and its card in the
   * "Your circle" sheet opens the event. Once the patient lets them, the caregiver removes it, and
   * the patient is told.
   */
  @Test
  fun caregiversConfirmation_isNewsThePatientCanOpen() {
    val title = "Gentle yoga $run"
    val startAt =
        LocalDate.now().plusDays(1).atTime(15, 0).atZone(ZoneId.systemDefault()).toInstant()
    runBlocking {
      EmulatorTestData.createRawDocument(
          "events",
          ligueEvent,
          """{"title": {"stringValue": "$title"}, "place": {"stringValue": "Ligue, Geneva"},
             "summary": {"stringValue": "A gentle class"},
             "description": {"stringValue": "Gentle yoga for patients."},
             "startAt": {"timestampValue": "$startAt"}}""",
      )
    }
    journey.inviteAndJoin(addEvents = true)

    // The list only composes the cards on screen: scroll to ours first
    ui.open(C.Tag.bottom_navigation_tab_events, hasTestTag(C.Tag.events_list))
        .performScrollToKey(ligueEvent)
    ui.open(
        hasTestTag(C.Tag.eventCard(ligueEvent)),
        hasTestTag(C.Tag.event_detail_event_title) and hasText(title),
    )
    ui.waitFor(hasTestTag(C.Tag.event_detail_confirm)).reveal().performClick()
    ui.waitFor(hasTestTag(C.Tag.event_detail_registration_confirmed))
    ui.open(C.Tag.event_detail_back, hasTestTag(C.Tag.events_list))
    ui.open(C.Tag.bottom_navigation_tab_overview, journey.caregiverTitle())
    journey.signOutThroughProfile()

    journey.signIn(patient, journey.patientGreeting())
    ui.waitFor(hasTestTag(C.Tag.circle_button_dot), unmerged = true)
    // The sheet marks what it shows seen: open the event from the Events tab first
    ui.open(C.Tag.bottom_navigation_tab_events, hasTestTag(C.Tag.events_list))
        .performScrollToKey(ligueEvent)
    ui.open(
        hasTestTag(C.Tag.eventCard(ligueEvent)),
        hasTestTag(C.Tag.event_detail_registration_confirmed),
    )
    ui.open(C.Tag.event_detail_back, hasTestTag(C.Tag.events_list))
    ui.open(C.Tag.bottom_navigation_tab_overview, journey.patientGreeting())
    ui.waitFor(hasTestTag(C.Tag.circle_button_dot), unmerged = true, gone = true)

    val opensIt = opensNewsOf(NotificationKind.EVENT_CONFIRMED)
    ui.open(C.Tag.circle_button, opensIt)
    ui.waitFor(hasText(title) and hasAnyAncestor(cardOf(NotificationKind.EVENT_CONFIRMED)))
        .assertIsDisplayed()
    // A small screen opens the sheet half expanded, the card's link below its edge: drag it up,
    // as a user would
    ui.tag(C.Tag.circle_sheet).performTouchInput { swipeUp() }
    ui.open(opensIt, hasTestTag(C.Tag.event_detail_registration_confirmed))
    ui.open(C.Tag.event_detail_back, journey.patientGreeting())

    // The patient lets the caregiver remove confirmations, and the caregiver removes this one
    journey.assertAcceptedMember()
    setEditing(on = true, section = "EVENTS")
    leaveMember()
    journey.signOutThroughProfile()
    journey.signIn(caregiver, journey.caregiverTitle())
    ui.open(C.Tag.bottom_navigation_tab_events, hasTestTag(C.Tag.events_list))
        .performScrollToKey(ligueEvent)
    ui.open(
        hasTestTag(C.Tag.eventCard(ligueEvent)),
        hasTestTag(C.Tag.event_detail_registration_confirmed),
    )
    ui.waitFor(hasTestTag(C.Tag.event_detail_remove)).reveal()
    ui.open(C.Tag.event_detail_remove, hasTestTag(C.Tag.event_detail_remove_dialog))
    ui.open(C.Tag.event_detail_remove_confirm, hasTestTag(C.Tag.event_detail_confirm))
    ui.open(C.Tag.event_detail_back, hasTestTag(C.Tag.events_list))
    ui.open(C.Tag.bottom_navigation_tab_overview, journey.caregiverTitle())
    journey.signOutThroughProfile()

    // The patient is told; their page of the event, no longer confirmed, clears the news
    journey.signIn(patient, journey.patientGreeting())
    ui.waitFor(hasTestTag(C.Tag.circle_button_dot), unmerged = true)
    ui.open(C.Tag.bottom_navigation_tab_events, hasTestTag(C.Tag.events_list))
        .performScrollToKey(ligueEvent)
    ui.open(hasTestTag(C.Tag.eventCard(ligueEvent)), hasTestTag(C.Tag.event_detail_confirm))
    ui.open(C.Tag.event_detail_back, hasTestTag(C.Tag.events_list))
    ui.open(C.Tag.bottom_navigation_tab_overview, journey.patientGreeting())
    ui.waitFor(hasTestTag(C.Tag.circle_button_dot), unmerged = true, gone = true)
    val removed = cardOf(NotificationKind.REGISTRATION_REMOVED)
    ui.open(C.Tag.circle_button, removed)
    ui.waitFor(hasText(title) and hasAnyAncestor(removed)).assertIsDisplayed()
    androidx.test.espresso.Espresso.pressBack()
    ui.waitFor(hasTestTag(C.Tag.circle_sheet), gone = true)
  }

  /**
   * Caregiver edits target the patient, keep confirmation pending and delete only after consent;
   * the patient is told of the edit and of the deletion.
   */
  @Test
  fun caregiver_editsAndDeletesThePatientsPrescription() {
    journey.inviteAndJoin(addPrescriptions = true)
    val patientUid = checkNotNull(patient.uid)
    val caregiverUid = checkNotNull(caregiver.uid)
    val prescriptionId = "m2-prescription-$run"
    val confirmedId = "m2-confirmed-$run"
    // Edit/delete permission is granted only after the invitation has been accepted.
    journey.signOutThroughProfile()
    credentials.select(patient)
    ui.open(C.Tag.google_sign_in_button, journey.patientGreeting())
    journey.assertAcceptedMember()
    ui.open(C.Tag.careCircleMember(caregiverUid), hasTestTag(C.Tag.care_circle_member_details))
    val edit = C.Tag.careCircleFormCanEditAndDelete("PRESCRIPTIONS")
    ui.open(C.Tag.care_circle_member_edit_button, hasTestTag(edit))
        .reveal()
        .assertIsOff()
        .performClick()
    ui.tag(edit).assertIsOn()
    ui.open(C.Tag.care_circle_form_save_button, hasTestTag(C.Tag.care_circle_member_details))
    ui.open(C.Tag.care_circle_member_back_button, hasTestTag(C.Tag.care_circle_member_list))
    ui.open(C.Tag.care_circle_back_button, journey.patientGreeting())
    runBlocking {
      MedicationRepositoryFirestore(FirebaseEmulator.firestore)
          .addPrescription(patientUid, prescriptionFixture(confirmedId))
      withTimeout(10_000) { FirebaseEmulator.firestore.waitForPendingWrites().await() }
    }
    journey.signOutThroughProfile()
    credentials.select(caregiver)
    ui.open(C.Tag.google_sign_in_button, journey.caregiverTitle())
    // Seed a pending prescription; edits, account switches and deletion use real screens.
    runBlocking {
      val repository = MedicationRepositoryFirestore(FirebaseEmulator.firestore)
      repository.addPrescription(patientUid, prescriptionFixture(prescriptionId, caregiverUid))
      withTimeout(10_000) { FirebaseEmulator.firestore.waitForPendingWrites().await() }
    }
    // The patient takes the confirmed medication today: its card opens the prescriptions
    ui.open(C.Tag.caregiver_overview_prescriptions_link, hasTestTag(C.Tag.prescriptions_list))
    ui.open(C.Tag.prescriptionsItem(prescriptionId), hasTestTag(C.Tag.prescription_detail_content))
    ui.waitFor(
        hasTestTag(C.Tag.added_by) and
            hasText(compose.activity.getString(R.string.added_by_not_confirmed, "Julie"))
    )
    ui.open(
            C.Tag.prescription_detail_edit_button,
            hasTestTag(C.Tag.prescription_form_prescribed_by_field),
        )
        .replaceText("Dr Updated")
    // Editing a pending entry never exposes the patient's Confirm or Reject actions.
    compose.onNodeWithTag(C.Tag.prescription_form_reject_button).assertDoesNotExist()
    compose
        .onNodeWithText(compose.activity.getString(R.string.prescription_confirm_save))
        .assertDoesNotExist()
    ui.tag(C.Tag.prescription_form_save_button)
        .assertTextEquals(compose.activity.getString(R.string.prescription_form_save))
    ui.open(C.Tag.prescription_form_save_button, hasTestTag(C.Tag.prescription_detail_content))
    ui.waitFor(hasText("Dr Updated")).assertIsDisplayed()
    ui.waitFor(
            hasTestTag(C.Tag.edited_by) and
                hasText(compose.activity.getString(R.string.edited_by, "Julie"))
        )
        .assertIsDisplayed()
    ui.waitFor(
        hasTestTag(C.Tag.added_by) and
            hasText(compose.activity.getString(R.string.added_by_not_confirmed, "Julie"))
    )
    runBlocking {
      withTimeout(10_000) { FirebaseEmulator.firestore.waitForPendingWrites().await() }
      val stored =
          FirebaseEmulator.firestore
              .collection("users")
              .document(patientUid)
              .collection("prescriptions")
              .document(prescriptionId)
              .get(Source.SERVER)
              .await()
      assertEquals("Dr Updated", stored.getString("prescribedBy"))
      assertEquals("PENDING", stored.getString("confirmation"))
      assertEquals(caregiverUid, stored.getString("editedBy"))
      assertEquals(caregiverUid, stored.getString("addedBy"))
      assertTrue(
          FirebaseEmulator.firestore
              .collection("users")
              .document(caregiverUid)
              .collection("prescriptions")
              .get(Source.SERVER)
              .await()
              .isEmpty
      )
    }
    // A confirmed entry opens its detail for the patient; pending entries open the review form.
    ui.open(C.Tag.prescription_detail_back_button, hasTestTag(C.Tag.prescriptions_list))
    ui.open(C.Tag.prescriptionsItem(confirmedId), hasTestTag(C.Tag.prescription_detail_content))
    ui.open(
            C.Tag.prescription_detail_edit_button,
            hasTestTag(C.Tag.prescription_form_prescribed_by_field),
        )
        .replaceText("Dr Confirmed Updated")
    ui.open(C.Tag.prescription_form_save_button, hasTestTag(C.Tag.prescription_detail_content))
    ui.waitFor(hasText("Dr Confirmed Updated")).assertIsDisplayed()
    runBlocking {
      withTimeout(10_000) { FirebaseEmulator.firestore.waitForPendingWrites().await() }
      val stored =
          FirebaseEmulator.firestore
              .collection("users")
              .document(patientUid)
              .collection("prescriptions")
              .document(confirmedId)
              .get(Source.SERVER)
              .await()
      assertEquals("CONFIRMED", stored.getString("confirmation"))
      assertEquals(caregiverUid, stored.getString("editedBy"))
    }
    // The patient sees their private contact name for the caregiver who edited the entry.
    returnToOverviewFromPrescription()
    journey.signOutThroughProfile()
    credentials.select(patient)
    ui.open(C.Tag.google_sign_in_button, journey.patientGreeting())
    // The patient's prescriptions are a tab; the caregiver's card links to them from their Overview
    ui.open(Tab.PRESCRIPTIONS.testTag, hasTestTag(C.Tag.prescriptions_list))
    ui.open(C.Tag.prescriptionsItem(confirmedId), hasTestTag(C.Tag.prescription_detail_content))
    ui.waitFor(
            hasTestTag(C.Tag.edited_by) and
                hasText(compose.activity.getString(R.string.edited_by, circleName)),
            unmerged = true,
        )
        .reveal()
        .assertIsDisplayed()
    ui.waitFor(hasText("Dr Confirmed Updated")).assertIsDisplayed()
    ui.open(C.Tag.prescription_detail_back_button, hasTestTag(C.Tag.prescriptions_list))
    ui.open(C.Tag.prescriptionsItem(prescriptionId), hasTestTag(C.Tag.prescription_confirm_notice))
    ui.waitFor(hasText("Dr Updated")).assertIsDisplayed()
    // The patient accepts the caregiver's prescription: the server records when
    ui.open(C.Tag.prescription_form_save_button, hasTestTag(C.Tag.prescriptions_list))
    runBlocking {
      withTimeout(10_000) { FirebaseEmulator.firestore.waitForPendingWrites().await() }
      val stored =
          FirebaseEmulator.firestore
              .collection("users")
              .document(patientUid)
              .collection("prescriptions")
              .document(prescriptionId)
              .get(Source.SERVER)
              .await()
      assertEquals("CONFIRMED", stored.getString("confirmation"))
      assertNotNull(stored.getTimestamp("answeredAt"))
    }
    ui.open(Tab.OVERVIEW.testTag, journey.patientGreeting())
    journey.signOutThroughProfile()
    credentials.select(caregiver)
    ui.open(C.Tag.google_sign_in_button, journey.caregiverTitle())
    // The caregiver who added it learns it was accepted, in "Whose care?"
    ui.open(C.Tag.overview_whose_care, hasTestTag(C.Tag.whose_care_sheet))
    ui.waitFor(
            hasTestTag(C.Tag.whoseCareNews(patientUid)) and
                hasText(
                    compose.activity.getString(R.string.whose_care_news_accepted),
                    substring = true,
                ),
            unmerged = true,
        )
        .assertIsDisplayed()
    ui.open(C.Tag.whoseCarePatient(patientUid), journey.caregiverTitle())
    // The patient takes the confirmed medication today: its card opens the prescriptions
    ui.open(C.Tag.caregiver_overview_prescriptions_link, hasTestTag(C.Tag.prescriptions_list))
    ui.open(C.Tag.prescriptionsItem(prescriptionId), hasTestTag(C.Tag.prescription_detail_content))
    ui.open(C.Tag.prescription_detail_delete_button, hasTestTag(C.Tag.prescription_delete_dialog))
    ui.waitFor(
        hasText(
            compose.activity.getString(R.string.prescription_delete_title_for, patient.firstName)
        )
    )
    ui.open(C.Tag.prescription_delete_cancel, hasTestTag(C.Tag.prescription_detail_content))
    ui.waitFor(hasText("Dr Updated")).assertIsDisplayed()
    ui.open(C.Tag.prescription_detail_delete_button, hasTestTag(C.Tag.prescription_delete_dialog))
    ui.open(C.Tag.prescription_delete_confirm, hasTestTag(C.Tag.prescriptions_list))
    ui.waitFor(hasTestTag(C.Tag.prescriptionsItem(prescriptionId)), gone = true)
    ui.waitFor(hasTestTag(C.Tag.prescriptionsItem(confirmedId))).assertIsDisplayed()
    runBlocking {
      withTimeout(10_000) { FirebaseEmulator.firestore.waitForPendingWrites().await() }
      assertFalse(
          FirebaseEmulator.firestore
              .collection("users")
              .document(patientUid)
              .collection("prescriptions")
              .document(prescriptionId)
              .get(Source.SERVER)
              .await()
              .exists()
      )
    }
    // The patient learns of both in "Your circle": the deleted one by its medication, with
    // nothing to open, and the edited one as it is now, with its link
    ui.open(C.Tag.prescriptions_back_button, journey.caregiverTitle())
    journey.signOutThroughProfile()
    journey.signIn(patient, journey.patientGreeting())
    val deleted = C.Tag.circleSheetCard("PRESCRIPTION_DELETED_$prescriptionId")
    ui.open(C.Tag.circle_button, hasTestTag(deleted))
    ui.waitFor(hasText("Fictional medication") and hasAnyAncestor(hasTestTag(deleted)))
        .assertIsDisplayed()
    compose
        .onNodeWithTag(C.Tag.circleSheetOpen("PRESCRIPTION_DELETED_$prescriptionId"))
        .assertDoesNotExist()
    val edited = C.Tag.circleSheetCard("PRESCRIPTION_EDITED_$confirmedId")
    ui.waitFor(hasText("Dr Confirmed Updated") and hasAnyAncestor(hasTestTag(edited)))
    compose
        .onNodeWithTag(C.Tag.circleSheetOpen("PRESCRIPTION_EDITED_$confirmedId"), true)
        .assertExists()
  }

  /** Fictional data covers both pending caregiver additions and confirmed patient prescriptions. */
  private fun prescriptionFixture(id: String, addedBy: String? = null) =
      Prescription(
          id = id,
          prescribedBy = "Dr Martin",
          prescribedOn = LocalDate.now(),
          medications =
              listOf(
                  Medication(
                      id = "$id-medication",
                      prescriptionId = id,
                      name = "Fictional medication",
                      startDate = LocalDate.now(),
                  )
              ),
          addedBy = addedBy,
          addedByName = addedBy?.let { caregiver.firstName },
          confirmation =
              if (addedBy == null) PrescriptionConfirmation.CONFIRMED
              else PrescriptionConfirmation.PENDING,
      )

  private fun returnToOverviewFromPrescription() {
    ui.open(C.Tag.prescription_detail_back_button, hasTestTag(C.Tag.prescriptions_list))
    ui.open(C.Tag.prescriptions_back_button, hasTestTag(C.Tag.overview_shortcut_profile))
  }

  /**
   * The start of both symptom journeys: the patient logs an entry and invites the caregiver, who
   * signs up and joins, up to their Overview.
   */
  private fun shareSymptomsWithTheCaregiver() {
    ui.startApp(credentials)
    journey.signInAndOnboard(patient, C.Tag.onboarding_role_patient, journey.patientGreeting())
    openSymptoms(asPatient = true)
    logSymptom("FATIGUE", patientNotes)
    ui.open(C.Tag.symptom_back_button, journey.patientGreeting())
    journey.inviteCaregiver()
    ui.open(C.Tag.care_circle_back_button, journey.patientGreeting())
    journey.signOutThroughProfile()

    credentials.select(caregiver)
    journey.signInAndOnboard(
        caregiver,
        C.Tag.onboarding_role_caregiver,
        hasTestTag(C.Tag.join_circle_screen),
    )
    assertNotEquals("Each person must have their own account", patient.uid, caregiver.uid)
    journey.joinCareCircle()
  }

  /**
   * The patient opens the journal from the check-in's "Journal ›", a caregiver from "Full journal
   * ›".
   */
  private fun openSymptoms(asPatient: Boolean) =
      ui.open(
          if (asPatient) C.Tag.overview_journal_link else C.Tag.caregiver_overview_full_journal,
          hasTestTag(C.Tag.symptom_journal_add),
      )

  /**
   * The patient's "Your circle" sheet shows the caregiver's entry as news ("… logged for you",
   * "Nausea"), and its row opens that entry.
   */
  private fun assertTheCaregiversSymptomIsNews() {
    val loggedForYou = hasText("logged for you", substring = true)
    ui.open(C.Tag.circle_button, loggedForYou)
    val opensTheEntry = opensNewsOf(NotificationKind.SYMPTOM_LOGGED)
    ui.waitFor(
        opensTheEntry and
            hasText(compose.activity.getString(R.string.symptom_type_nausea), substring = true)
    )
    ui.open(opensTheEntry, hasTestTag(C.Tag.symptom_detail_content))
    ui.waitFor(hasText(caregiverNotes)).reveal().assertIsDisplayed()
    ui.open(C.Tag.symptom_back_button, journey.patientGreeting())
  }

  /**
   * The link of a "Your circle" card about news of [kind]. Its notification's ID holds the item's,
   * which the test doesn't know: the card is found by its kind.
   */
  private fun opensNewsOf(kind: NotificationKind) = taggedFor(kind, C.Tag::circleSheetOpen)

  /** A "Your circle" card about news of [kind], found by its kind as [opensNewsOf] is. */
  private fun cardOf(kind: NotificationKind) = taggedFor(kind, C.Tag::circleSheetCard)

  private fun taggedFor(kind: NotificationKind, tag: (String) -> String) =
      SemanticsMatcher("$kind news") {
        it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith(tag("${kind}_")) == true
      }

  private fun logSymptom(type: String, notes: String, offline: Boolean = false) {
    ui.open(C.Tag.symptom_journal_add, hasTestTag(C.Tag.symptomAddType(type))).performClick()
    ui.tag(C.Tag.symptom_add_notes).reveal().replaceText(notes)
    if (offline)
        runBlocking {
          assertReturnsOffline(FirebaseEmulator.firestore, "Caregiver symptom save") {
            ui.open(C.Tag.symptom_add_save, hasTestTag(C.Tag.symptom_journal_list))
          }
        }
    else ui.open(C.Tag.symptom_add_save, hasTestTag(C.Tag.symptom_journal_list))
    assertSymptom(type, notes)
  }

  private fun assertSymptom(type: String, notes: String) {
    val title =
        compose.activity.getString(
            if (type == "FATIGUE") R.string.symptom_type_fatigue else R.string.symptom_type_nausea
        )
    val row = symptomRow(notes)
    ui.tag(C.Tag.symptom_journal_list).performScrollToNode(row)
    ui.waitFor(row and journey.text(title)).assertIsDisplayed()
  }

  /** A caregiver can read a patient's recorded entry without being offered changes. */
  private fun assertReadOnly(notes: String) {
    ui.open(symptomRow(notes), hasTestTag(C.Tag.symptom_detail_content))
    ui.waitFor(hasTestTag(C.Tag.symptom_detail_notes) and journey.text(notes))
        .reveal()
        .assertIsDisplayed()
    compose.onNodeWithTag(C.Tag.symptom_detail_edit).assertDoesNotExist()
    compose.onNodeWithTag(C.Tag.symptom_detail_delete).assertDoesNotExist()
    ui.open(C.Tag.symptom_back_button, hasTestTag(C.Tag.symptom_journal_list))
  }

  /** The caregiver sees their own name, never the patient's private contact name. */
  private fun assertCaregiverAttribution() {
    val ownName = compose.activity.getString(R.string.symptom_added_by, caregiver.firstName)
    val row = symptomRow(caregiverNotes)
    ui.tag(C.Tag.symptom_journal_list).performScrollToNode(row)
    ui.waitFor(row and journey.text(ownName)).assertIsDisplayed()
    assertPrivateNameAbsent()
    ui.open(row, hasTestTag(C.Tag.symptom_detail_content))
    ui.waitFor(hasTestTag(C.Tag.symptom_detail_notes) and journey.text(caregiverNotes))
        .reveal()
        .assertIsDisplayed()
    ui.waitFor(hasTestTag(C.Tag.added_by) and hasText(ownName), unmerged = true)
        .reveal()
        .assertIsDisplayed()
    assertPrivateNameAbsent()
    ui.open(C.Tag.symptom_back_button, hasTestTag(C.Tag.symptom_journal_list))
  }

  private fun assertPrivateNameAbsent() {
    assertFalse(
        "The caregiver must never see what the patient calls them",
        ui.exists(hasText(circleName, substring = true), unmerged = true),
    )
  }

  /** Revokes the accepted member's symptom access using the same form a patient uses. */
  private fun revokeSymptomSharing() {
    ui.open(
        C.Tag.careCircleMember(checkNotNull(caregiver.uid)),
        hasTestTag(C.Tag.care_circle_member_details),
    )
    val permission = C.Tag.careCircleFormPermission("SYMPTOMS")
    ui.open(C.Tag.care_circle_member_edit_button, hasTestTag(permission))
        .reveal()
        .assertIsOn()
        .performClick()
    ui.tag(permission).assertIsOff()
    ui.tag(C.Tag.careCircleFormCanAdd("SYMPTOMS")).reveal().assertIsOff()
    ui.open(C.Tag.care_circle_form_save_button, hasTestTag(C.Tag.care_circle_member_details))
    ui.waitFor(hasTestTag(C.Tag.careCircleMemberPermission("SYMPTOMS")), gone = true)
    ui.waitFor(hasTestTag(C.Tag.careCircleMemberCanAdd("SYMPTOMS")), gone = true)
  }

  /**
   * Turns "Allow editing and deleting" in [section] [on] or off for the caregiver, through the form
   * the patient uses, keeping sharing and adding.
   */
  private fun setEditing(on: Boolean, section: String = "SYMPTOMS") {
    ui.open(
        C.Tag.careCircleMember(checkNotNull(caregiver.uid)),
        hasTestTag(C.Tag.care_circle_member_details),
    )
    val editing = C.Tag.careCircleFormCanEditAndDelete(section)
    ui.open(C.Tag.care_circle_member_edit_button, hasTestTag(editing))
    ui.tag(C.Tag.careCircleFormPermission(section)).reveal().assertIsOn()
    ui.tag(C.Tag.careCircleFormCanAdd(section)).reveal().assertIsOn()
    val switch = ui.tag(editing).reveal().assertIsEnabled()
    if (on) switch.assertIsOff() else switch.assertIsOn()
    switch.performClick()
    if (on) ui.tag(editing).assertIsOn() else ui.tag(editing).assertIsOff()
    ui.open(C.Tag.care_circle_form_save_button, hasTestTag(C.Tag.care_circle_member_details))
    // The member's saved rights, read back from the circle
    val saved = hasTestTag(C.Tag.careCircleMemberCanEditAndDelete(section))
    ui.waitFor(saved, gone = !on)
    if (on) ui.tag(C.Tag.careCircleMemberCanEditAndDelete(section)).reveal().assertIsDisplayed()
    ui.waitFor(hasTestTag(C.Tag.careCircleMemberPermission(section)))
    ui.waitFor(hasTestTag(C.Tag.careCircleMemberCanAdd(section)))
  }

  private fun leaveMember() {
    ui.open(C.Tag.care_circle_member_back_button, hasTestTag(C.Tag.care_circle_member_list))
    ui.open(C.Tag.care_circle_back_button, journey.patientGreeting())
  }

  /** Edits the notes of the [type] entry showing [from] through its detail, and saves. */
  private fun editNotes(type: String, from: String, to: String) {
    ui.open(symptomRow(from), hasTestTag(C.Tag.symptom_detail_content))
    ui.open(C.Tag.symptom_detail_edit, hasTestTag(C.Tag.symptom_add_notes))
    ui.tag(C.Tag.symptom_add_notes).reveal().replaceText(to)
    // Back on the detail once saved, with the new notes
    ui.open(
        C.Tag.symptom_add_save,
        hasTestTag(C.Tag.symptom_detail_notes) and journey.text(to),
    )
    ui.open(C.Tag.symptom_back_button, hasTestTag(C.Tag.symptom_journal_list))
    assertSymptom(type, to)
  }

  /** The caregiver sees their own name on their edit, never the patient's private contact name. */
  private fun assertEditedByOwnName(notes: String) {
    ui.open(symptomRow(notes), hasTestTag(C.Tag.symptom_detail_content))
    val ownName = compose.activity.getString(R.string.edited_by, caregiver.firstName)
    ui.waitFor(hasTestTag(C.Tag.edited_by) and hasText(ownName), unmerged = true)
        .reveal()
        .assertIsDisplayed()
    assertPrivateNameAbsent()
    ui.open(C.Tag.symptom_back_button, hasTestTag(C.Tag.symptom_journal_list))
  }

  /** Cancels the deletion of the entry showing [notes] once, then deletes it. */
  private fun deleteAfterCancellingOnce(notes: String) {
    ui.open(symptomRow(notes), hasTestTag(C.Tag.symptom_detail_content))
    ui.open(C.Tag.symptom_detail_delete, hasTestTag(C.Tag.symptom_delete_dialog))
    ui.open(C.Tag.symptom_delete_cancel, hasTestTag(C.Tag.symptom_detail_content))
    ui.waitFor(hasTestTag(C.Tag.symptom_delete_dialog), gone = true)
    ui.waitFor(hasTestTag(C.Tag.symptom_detail_notes) and journey.text(notes)).assertIsDisplayed()
    ui.open(C.Tag.symptom_detail_delete, hasTestTag(C.Tag.symptom_delete_dialog))
    ui.open(C.Tag.symptom_delete_confirm, hasTestTag(C.Tag.symptom_journal_list))
    ui.waitFor(symptomRow(notes), gone = true)
  }

  private fun symptomRow(notes: String) =
      SemanticsMatcher("a symptom row") {
        it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("symptom_journal_item_") ==
            true
      } and journey.text(notes)

  // Keep fluent journey steps while sharing all interaction behavior with [M1EndToEndTest].
  private fun SemanticsNodeInteraction.replaceText(value: String) = ui.replaceText(this, value)

  private fun SemanticsNodeInteraction.reveal() = ui.reveal(this)
}
