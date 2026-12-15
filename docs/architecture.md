<!-- Co-authored-by: Claude Code <noreply@anthropic.com> -->
<!-- Co-authored-by: ChatGPT <noreply@openai.com> -->
<!-- Co-authored-by: Codex <noreply@openai.com> -->

# Architecture

oncompanion is an Android app for organizing care during cancer treatment. Patients record
appointments, symptoms and prescriptions, follow events, and choose what to share with caregivers.
Automatically prepared entries are drafts the user checks before saving. The app reports recorded
information and never diagnoses or changes a treatment.

This page explains the structure and links to each feature's diagram. The
[agent reference](architecture-agent-reference.md) documents implementation contracts, storage paths,
access checks and device-service behavior. [AGENTS.md](../AGENTS.md) defines contribution rules.

## Architecture overview

![Architecture overview with feature dependencies and two core flows](architecture-overview.svg)

The overview identifies the main dependencies of each feature and follows two core flows.
Violet represents screens and ViewModels, yellow domain logic, green repositories and device
services, and gray Firebase or Android services. Arrows point from a caller to its dependency.
Feature diagrams also use gray dashed boxes for planned components and dotted arrows for planned calls.

## Layers

- **UI — `ui/<feature>/`.** A screen collects its ViewModel's state and passes user actions to it.
  Its Content composable is stateless, so tests can render loading, error and filled states directly.
  The ViewModel owns screen state and uses repository interfaces or domain operations.
- **Domain — `domain/<feature>/`.** Use cases coordinate several data sources or services.
  `ObservePlanning` combines agenda sources, while `GenerateAppointmentSummary` combines symptoms
  and appointments. Simple reads and writes can go directly from a ViewModel to a repository.
- **Data — `model/<feature>/`.** Repository interfaces hide Firebase or local storage. Providers
  supply implementations, and tests inject shared fakes. Device services such as text recognition
  and reminder scheduling also sit behind interfaces.

Navigation supplies callbacks and destination state. Screen actions belong to their back-stack
entry and ignore repeated taps while leaving; host-owned redirects remain available during startup
and session changes. Prescription and symptom forms return through back arrows, and the scanned
prescription form replaces the scan so Back returns to its origin. The top-level screens (Overview, Planning,
Prescriptions, Events) share their tabs through `TopLevelNavigation`: a bottom bar, or a navigation
rail on the start side when the window is short (`isCompactHeight()`, e.g. a phone held sideways).
Personal drafts belong to ViewModels scoped to the authenticated session. Account changes replace
that session's UI state and observations.

## Two core flows

**1. Save offline, then synchronize.** A form saves through its feature's repository. Firestore
applies the write to its cache on the phone, and live observations update the UI. Synchronization
with Cloud Firestore follows when connectivity allows. A server refusal rolls the local write back.
Repositories report these rejections through `RejectedWrites`, and an app-wide snackbar tells the
user a change was undone. While a change still waits for the server, `SyncStatus` shows a calm
line under the title of the main tabs. Invite redemption is a server transaction and requires
connectivity.

**2. Read a patient's shared data.** Caregiver screens use `ObserveCareSection`, or
`ObserveCarePlanning` for an agenda. `ResolveSectionAccess` and `ResolveCareCircleAccess` check the
account, followed patient and section permissions before observing that patient's records.
Unknown access hides patient data while it is checked. Access changes update open screens and
invalidate pending edits. Firestore security rules independently enforce the permissions when
requests reach the server.

## Offline changes and sync

What happens to a change made on the phone, from the moment it is saved until the server has it,
as the repositories in `model/` do it. Each case below is checked by the test named in brackets.

**Save.** A write returns as soon as Firestore has it in its cache on the phone; the repositories
never wait for the server. Firestore keeps the queue of writes on disk, so closing the app loses
nothing, and sends them in order once the phone is back online
(`NotificationPreferencesRepositoryFirestoreTest.anOfflineChoice_isKeptAfterReopeningTheApp_beforeItSyncs`).
While the queue isn't empty, `SyncStatus` is `PENDING` and the main tabs say "Saved on this phone.
It will sync when you're online." (`SyncStatusFirestoreOfflineTest`).

**Conflicts.** There is no merge of two people's edits: the last write to reach the server wins.
- A new item gets a new ID and is written whole (`set`), so two new items never collide.
- An edit (`update`) sends **every editable field** of the item, not only the ones changed. When two
  phones edit the same symptom, appointment or prescription offline, the edit that syncs last
  replaces all those fields, even the ones its author didn't touch
  (`SymptomOfflineConflictsTest.twoEditsOfDifferentFields_theLastToSyncWinsForBoth`). What the edit
  doesn't send, such as when the item was created and who added it, stays as it was.
- Taken doses and notification preferences are merged (`SetOptions.merge`): one key per medication
  or per category, so ticks of different medications and choices of different categories all
  survive, and only the same key keeps the last value
  (`NotificationPreferencesRepositoryFirestoreTest.twoPhonesChangingDifferentCategories_keepBothChoices`,
  `TakenDosesRepositoryFirestoreTest.tickingOneMedication_keepsTheOthers_andZeroUnticks`).

**Edit vs. delete.** An edit can only change an item that still exists. If someone deleted it
while this phone was offline, the server refuses the edit: Firestore rolls it back, the item
disappears from the phone, and the repository reports the rejection to `RejectedWrites`, so the
app-wide snackbar says "A change couldn't be saved and was undone"
(`SymptomOfflineConflictsTest.anEditOfAnEntryDeletedElsewhere_isUndone_andReportsOneRejection`).
The other way around, a deletion that syncs after someone else's edit removes the item, edit
included (`SymptomOfflineConflictsTest.aDeleteThatSyncsAfterAnEditElsewhere_removesTheEntry`).

**Revoked access.** A caregiver's offline write that reaches the server after the patient removed
them, or stopped sharing that section, is refused by the security rules. Firestore rolls it back
(what they added disappears, what they removed comes back) and the snackbar tells them the change
was undone (`CaregiverOfflineTest.additionsWithCachedGrantsRollBackAfterServerRevocation`,
`CaregiverEventRegistrationSecurityRulesTest.caregiverRemovalWhileOffline_isRestoredIfPermissionIsRevokedBeforeSync`).

**Online only.** Joining a care circle with an invite code is a server transaction: offline it
saves nothing, and the screen says "You need a connection to join a care circle. Please try again
online." (`CareCircleInviteRedeemTest.redeem_offline_isOffline_andSavesNothing`,
`JoinCareCircleScreenTest.content_eachError_showsItsMessageUnderTheField`).

## Feature diagrams

### Account and settings

![Account, profile, settings and sign-out](architecture-account.svg)

Sign-in uses `AuthRepository`; onboarding and Profile use `UserProfileRepository`.
Sign-in's welcome scrolls when text grows, keeping the lake and sign-in action reachable.
Planning scrolls its calendar with the agenda on short windows and at 180% text or larger.
`SignOut` coordinates local-session cleanup so cached patient data and pending operations cannot
leak into another account. Appearance and date/time preferences use a device-local DataStore through
`SettingsRepository`. Language and text size use Android's locale and accessibility facilities.
Notification preferences belong to the account. Profile hospital search uses `HospitalRepository`
through the authenticated hospital proxy, while manual entry stays available.
The guided tour opens once after onboarding, where Skip or Finish clears the back stack to the role's
first screen, and again from Settings › Help; Profile passes the role to Settings, so the Help row
shows only once the role is known, and that tour returns to Settings.
The same role shows a patient a Care circle row, a shortcut to the care circle screen reached
from the Overview; Back returns to Settings.

### Care circle

![Care-circle membership and access](architecture-care-circle.svg)

`CareCircleInviteRepository` owns invitations, and `CareCircleRepository` owns accepted memberships,
permissions and the caregiver's followed-patient links. Joining redeems an invitation atomically.
Member and invitation details share a read-only list of granted permissions; switches belong to
the member form, which keeps its draft in its ViewModel across rotation.
`LastOpened` records which activity a caregiver has seen. Shared access operations provide the same
permission decisions to journals, prescriptions, appointments and caregiver Overview.
The patient's "Your circle" sheet lists care-circle activity. Symptom, appointment, event
and prescription writers record it through `NotifyThePatient` and `NotificationRepository`.
`ObserveCircleItems` loads each card's item from its owning repository. `NoteRepository` provides
gentle-note storage and observation. The sheet shows each note's full text, or a pending message
while it arrives. No screen sends notes.
The caregiver Overview's Help sheet opens the forms allowed by the patient's add permissions.
Joining another care circle offers Back to the previous screen; first-time joining keeps Profile
available without a back arrow.

### Symptoms

![Symptom journal, forms and voice input](architecture-symptoms.svg)

The journal and forms use `SymptomRepository`. Overview's check-in reuses the symptom form's
ViewModel, so both entry points apply the same validation. A caregiver's new entry or edit tells the
patient through `NotifyThePatient`; their deletion carries its notification to
`SymptomRepository.deleteSymptom`, which writes both in one batch. Dictation uses `SpeechRecognizer`
and a plain Kotlin parser to fill a draft for the user to check. The symptom summary reads symptoms
and appointments through `GenerateAppointmentSummary` and displays what was recorded.

### Prescriptions and medications

![Prescriptions, scan drafts and medications](architecture-medications.svg)

`MedicationRepository` stores prescriptions containing their medications. `ManageMedicationSchedule`
coordinates prescription mutations and the notifications of a caregiver's addition, edit or deletion
(the deletion's in the same write); reminder scheduling observes the saved data separately. A prescription
added by a caregiver appears in Planning marked "Not confirmed." Its reminders wait for patient
confirmation.
Scanning uses CameraX, a private temporary photo and on-device ML Kit recognition. The prescription
form lets the user check the extracted draft before saving it. Capture errors appear inline above
the shutter until retry starts or the camera becomes unavailable, so retry stays available in either orientation.

### Planning and Overview

![Planning aggregation and patient and caregiver Overview](architecture-planning.svg)

`PlanningRepositoryProvider` supplies `ObservePlanning` over appointment, medication and event
sources. These adapt `AppointmentRepository`, `MedicationRepository`, `EventRepository` and
`EventRegistrationRepository`; Planning has no separate saved copy of an appointment or medication.
`ObserveCarePlanning` filters shared sections for caregivers. Overview also reads symptoms and
`TakenDosesRepository`; patients can record dose ticks, while caregivers see shared counts read-only.
A failed optional event source leaves the essential agenda available.
Planning's Week grid (`PlanningGrid`) and Month (`PlanningMonth`: the month's weeks with a bar per
kind of entry, above the selected day's List rows) open a day in the List with `openInList`.
Planning opens on the view the account used last: `PlanningViewRepository`
(`PlanningViewRepositoryProvider`) keeps its name in the phone's preferences, one entry per uid,
so it works offline. Only a view picked in the switcher is saved: a day a grid opens in the List
keeps the grid for the next launch. It goes through `SessionAccess`, and sign-out clears it
(`ForgetPlanningViews`, registered with `SignOut`), so the first launch and every session after
a sign-out open on the List. A saved name the app doesn't know opens the List too, so a new view
needs no change to it. Within one launch, `SavedStateHandle` keeps the selected day and view
across rotation.

### Appointments and summaries

![Appointment forms, details and symptom summaries](architecture-appointments.svg)

Appointment forms and details use `AppointmentRepository`. A caregiver's new appointment or edit
tells the patient through `NotifyThePatient`; their deletion carries its notification to
`AppointmentRepository.deleteAppointment`, which writes both in one batch. The shared Add/Edit form
composes private header, feedback, field and time-dialog sections; draft state and save callbacks
keep their existing owners. The form state supplies the trimmed length checks to both field errors
and Save eligibility. Planning and Overview open the same saved appointment, and live observations
reflect edits and deletion. Appointment times represent instants displayed in the phone's time zone.
The journal and eligible appointment detail cards open the symptom summary. It combines appointment
dates and logged symptoms to summarize a period without medical interpretation.

### Ligue events and directory

![Ligue events, registration confirmations and directory](architecture-ligue.svg)

`EventRepository` supplies public event information. `EventRegistrationRepository` records the
patient's confirmation that they registered with the organizer; the app links out for registration.
Confirmed events feed Planning and event reminders. A caregiver's confirmation tells the patient
through `NotifyThePatient`; their removal carries its notification to
`EventRegistrationRepository.remove`, which writes both in one batch. The directory of the Ligue's
contacts and support programs, `LigueDirectory`, ships with the app rather than living in Firestore,
so the Help & contacts page works offline from its first visit; it copies the verified list in
[ligue-directory.md](ligue-directory.md), and updates reach phones with each release.

### Reminders

![Reminder scheduling, delivery and recovery](architecture-reminders.svg)

An Activity-owned `RemindersViewModel` independently collects appointment, medication and event
reconciliation. These use saved records, notification preferences and `ReminderScheduler` to keep
Android alarms synchronized. Device-local receipts and delivery identities prevent ordinary
replay. Taps are checked against the signed-in patient before opening a record. Sign-out clears
account reminders, and a bounded cache-only job restores eligible alarms after reboot and runs
once a day to schedule the next days’ medication reminders while the app stays closed.
Caregiver appointment reminders use shared Planning access and per-patient choices. Delivery and
taps recheck access; a tap selects the matching patient. Their bounded cache-only reboot recovery
checks cached Planning membership and per-patient choices.
`ReconcileCaregiverEventReminders` is collected for Events-sharing patients and per-patient choices,
with separate receipts and sign-out cleanup. Before delivery, current access, registration, preference
and an upcoming event are required. Taps select the matching patient and reuse the event detail screen.
Cache-only caregiver event reboot recovery checks cached Events membership, per-patient choices and
registration confirmations before repairing alarms. It does not start live observations.
Caregiver medication reminders use shared Prescriptions access and per-patient choices. Before
delivery, current access and the choice are required; a tap rechecks access, selects the matching
patient and opens the prescription. Reboot recovery checks cached Prescriptions membership and choices.

## Storage and external services

Personal records live below `/users/{uid}` in Cloud Firestore. Security rules distinguish ownership
and each caregiver permission. Firestore's persistent cache supports ordinary offline reads and
queued writes. Device preferences have separate storage and survive sign-out. Scan photos stay in
the app's private cache and are deleted when their owning flow ends.

The hospital proxy runs in Firebase Cloud Functions with Authentication and App Check. It enforces
shared caching and request limits before contacting Nominatim. Mobile clients cannot access its
server-only collections. [The backend runbook](../functions/README.md) documents deployment and recovery.

The [Firestore layout](architecture-agent-reference.md#firestore-layout),
[sign-out boundary](architecture-agent-reference.md#sign-out) and
[reminder contracts](architecture-agent-reference.md#reminders-device-foundation) are in the agent
reference. To change a diagram, follow its
[editing and export instructions](architecture-agent-reference.md#editing-diagrams).
