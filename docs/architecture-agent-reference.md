<!-- Co-authored-by: Claude Code <noreply@anthropic.com> -->
<!-- Co-authored-by: ChatGPT <noreply@openai.com> -->
<!-- Co-authored-by: Codex <noreply@openai.com> -->

# Architecture reference for coding agents

This is the detailed implementation reference for coding agents and developers changing the app.
Start with the [architecture overview](architecture.md), then read the sections relevant to the
feature and its shared dependencies. [AGENTS.md](../AGENTS.md) defines the project conventions.
The feature diagrams and their short explanations are in the overview.

- [Layers](#layers)
- [Overview and navigation](#overview-and-navigation)
- [Domain operations](#domain-operations)
- [Account startup](#account-startup)
- [Offline mode](#offline-mode)
- [Sign-out](#sign-out)
- [Firestore layout](#firestore-layout)
- [Care circle invitations](#care-circle-invitations)
- [Caregiver edit sessions](#caregiver-edit-sessions)
- [External hospital search](#external-hospital-search)
- [Shared hospital search proxy](#shared-hospital-search-proxy)
- [Reusable hospital field](#reusable-hospital-field)
- [Optional profile hospital](#optional-profile-hospital)
- [Appointment form](#appointment-form)
- [Appointment details](#appointment-details)
- [Appointment storage](#appointment-storage)
- [Prescription scan](#prescription-scan)
- [Medication details](#medication-details)
- [Prescription list groups](#prescription-list-groups)
- [Medication reminders](#medication-reminders)
- [Device settings](#device-settings)
- [Replacement messages on short windows](#replacement-messages-on-short-windows)
- [Compact-height Profile, Planning and prescriptions](#compact-height-profile-planning-and-prescriptions)
- [Reminders (device foundation)](#reminders-device-foundation)
- [Caregiver appointment reminder policy](#caregiver-appointment-reminder-policy)
- [Editing diagrams](#editing-diagrams)

## Layers

**UI layer** (`ui/<feature>/`). Each screen is a stateless composable plus a ViewModel that exposes a `StateFlow<UiState>`. ViewModels take their repositories and use cases in the constructor, so tests pass fakes; the defaults come from one provider object per repository (`XRepositoryProvider.repository`), the only place that names an implementation. No Firebase or Android `Context` here.

**Domain layer** (`domain/<feature>/`, optional). One class per use case, usually with a single `operator fun invoke(...)`. Only add one when the logic combines several repositories or device services, or is worth unit-testing on its own. Plain reads and writes (events, appointments list) go straight from the ViewModel to the repository.

**Data layer** (`model/<feature>/`). Data classes, a repository interface, and its Firestore implementation (`SymptomRepository` / `SymptomRepositoryFirestore`). Ligue events have their own `EventRepository`. The directory of the Ligue's contacts and programs is not in Firestore: `LigueDirectory` (`model/directory/`) is a list shipped with the app, copied from the verified `docs/ligue-directory.md`, with its words in `strings.xml` so it shows in the phone's language. Its hours are `LocalTime`s (`DirectoryText`), so the page writes them on the clock the user chose, like every other time. The patient's confirmations that they registered for an event with its organizer are in `EventRegistrationRepository`: one document per event, keyed by the event's id, so confirming twice never creates a duplicate. Oncompanion only records what the patient says; registering stays on the organizer's website, linked from the event's `websiteUrl`. Device services (`TextRecognizer`, `SpeechRecognizer`, `ReminderScheduler`) follow the same interface + implementation pattern, so domain code never touches ML Kit or Android APIs directly.

## Overview and navigation

`NavigationActions.forEntry(entry)` binds every destination's actions to its back-stack entry.
User actions run only while that entry is current and resumed, so another tap from a departing
screen cannot pop or open another destination. `perform` accepts an intentional sequence once,
including its side effects. `complete` applies an asynchronous result only while its source entry
is current, without requiring the entry animation to have finished. The unscoped host instance
handles startup, session replacement and notification delivery. Tabs retain their saved stacks.
The scan hands its draft to the graph-scoped holder and replaces itself with the prescription
form in one accepted completion; manual entry uses the same replacement without a draft.
Prescription and symptom forms use a back arrow to return without saving. Close dismisses sheets,
dialogs and temporary scan or voice modes.


Overview, Planning, Prescriptions and Events are the patient's bottom-bar tabs. When the window is short, they show in a 96 dp navigation rail on the start side instead: `TopLevelNavigation` picks one with `isCompactHeight()`, both read the same `BottomBarUiState`, and the screen keeps its state when the window changes. The tabs differ by role (a caregiver's bar has only Overview and Events: the patient's planning, journal and prescriptions open from the patient's day as pages titled for them, e.g. "Alex's planning" with a back arrow, under the Overview tab; on those pages the Overview tab goes back to the day, `NavigationActions.navigateToTabFromPage`); `BottomBarViewModel`, built once in `AppNavHost`, counts the prescriptions waiting for the patient for the badge on the Prescriptions tab. Overview shows what comes next from `ObservePlanning`: for the patient, "Next up" (the next appointment or Ligue event the patient registered for, today or on a later day) and today's medications with their frequency, said in the Overview's words when `DoseCount.describe` can ("Once a day" for `1-0-0`, "3 times a day if nauseous" for `1-1-1 si nausées`), and the doses the patient ticked (`TakenDosesRepository`, a bar per medication from `DoseCount`; one taken several times a day opens a sheet to correct the count, saved only on Done; a prescription a caregiver added shows only once the patient confirms it), then the check-in, "How do you feel?", whose tiles open the check-in's sheet ("What do you feel?", `CheckInSheet.kt`) with that symptom picked, and whose "Journal" opens the journal. The sheet logs through `AddSymptomViewModel`, the symptom form's own ViewModel, so the rules stay in one place: the Overview creates it on the first tile tapped (an Overview whose sheet never opens doesn't need the speech recognizer) and keeps it across a rotation, and `startCheckIn` gives each opening a fresh entry; a caregiver gets their own Overview (`ui/overview/caregiver/`, `CaregiverOverviewViewModel`, one per followed patient): "Good morning, Marc", then "Alex's day" with the patient's "Next up" while they share their planning, and a locked card ("Planning · Alex keeps this private") for each section of the day they keep private, which turns private at once when the patient withdraws it. While they share their symptoms, a "Journal" card shows their newest entry ("Yesterday at 18:10" and "Nausea 7/10 · Fatigue 6/10", or "No entries yet"), read through `ObserveCareSection` like the journal, and "Full journal ›" opens the journal; it takes the place of the Symptoms shortcut. While they share their prescriptions, "Medications today" shows the patient's card read-only: the same rows (`MedicationsCard` without `DoseActions`), with "1 of 3" also for a medication taken once a day and no button, read from the patient's prescriptions alone (`PlanningRepositoryProvider.medications`, over `MedicationPlanningSource`, so a caregiver who doesn't see the planning still gets them) and from `TakenDosesRepository`, both only while the section is shared; doses that can't be read, or aren't known yet (`observeDayIfKnown`: offline, the caregiver's phone has no copy of the patient's day), leave the medications without a bar rather than the day in an error or a wrong "0 of 3". "Prescriptions ›" also stays a tile whenever the card isn't shown, as when the rest of the day failed to load. "Prescriptions ›" opens the shared list, and the card takes the place of the Prescriptions shortcut whenever the prescriptions are shared and the day is loaded, also on a day without any, where it says "No medications to take today". Beside "Alex's day", "+ Help Alex" opens a sheet (`HelpSheet.kt`): first "Send a gentle note", which any member of the circle may do (see Gentle notes), then what the patient lets the caregiver add (`helpActions`, from `CareAccess.Granted.addable`, the same test as the rules' `canAddTo`): log a symptom, add a prescription (its row opens the patient's own two buttons under it, Scan and Enter manually, and the patient confirms it) or add an appointment today, each opening the add form for the patient. The pill shows only once the day is loaded without an error, while the caregiver is in the patient's circle, and its heart opens the note at once; a permission taken back while the sheet is open removes its row. Like "Whose care?", it slides down before it opens the form (`ActionSheet`, `ui/common`). Both ViewModels compute "Next up" and today's medications, and refresh the day at each change and at midnight, with the same internal functions (`OverviewDay.kt`). `OverviewViewModel` also retains a caregiver branch; caregiver-specific navigation uses `CaregiverOverviewViewModel`. Once the patient logged something today, the check-in becomes "Saved to your journal" (`OverviewSavedCheckIn.kt`): `OverviewViewModel` reads `SymptomRepository` for the newest entry the patient wrote themselves that day (`savedToday`, summarised like the caregiver's Journal card with `LatestEntry`), with Undo, Edit and "Log another symptom or note"; it stays until the next day. Overview saves the dose ticks and corrections, and deletes that entry on Undo (put back with a message if the delete fails); symptoms are saved by the symptom form's ViewModel, from the form or the check-in's sheet.

## Domain operations

### Symptom entry and dictation

Logging a symptom has no use case: the add symptom form, and the Overview's check-in sheet with the same ViewModel, save through `SymptomRepository` directly. For a caregiver logging for the patient, it also reads `AuthRepository` and `UserProfileRepository` to sign the entry with their uid and first name. A symptom can also be dictated in the same form, opened listening from the Overview ("Speak how you feel", or the check-in sheet's Speak instead, which passes what was picked there as `PickedSymptoms`): its ViewModel listens with `SpeechRecognizer`, and the pure function `parseSpokenSymptom` (`domain/symptom`, no repository) turns the transcript into a `SymptomDraft`. The draft only fills the fields still empty, and the patient checks it before saving. The rule for when a symptom was felt (`occurredAt`) stays in `AddSymptomViewModel.kt`, since every symptom, dictated or typed, is saved by the form.

### Prescription duplicate detection

`similarPrescription` compares a new prescription with the saved ones, by name and dosage of its medications (ignoring case, accents, spaces and order): the same date and prescriber make it the **same** prescription, and the prescription form asks before saving it again; another date makes it a likely **renewal**, said above the form without blocking. It is a plain function, not a use case: the form already reads the saved prescriptions (`observePrescriptions`, from the cache when offline), and only compares a new prescription, never a correction.

### Dose counts and ticks

`DoseCount` (`domain/medication`) reads how many doses a day a medication's frequency says, in English, French and German: the Swiss scheme (`1-0-1`), a number of times (`3x/jour`), words (`twice a day`), every few hours, or the times of day it names. It answers no count rather than guess: for a medication taken only if needed, up to a maximum or as a range, less often than daily, when two wordings disagree, when the time is a meal, or for anything it doesn't understand. It is a plain object with no repository. The Overview builds the bar of doses to tick from it, so the patient can't tick more doses than it counts, and a medication without a count has no bar. The ticks go through `DoseTicks` (`ui/common`): the counts of the day, unknown until read so nothing is ticked from a wrong 0, a tick shown at once, then saved, and the sheet correcting them, saved only on Done and closed on a new day. The dose row (`MedicationDoses`) and its sheet (`MedicationDosesSheet`) are there too, so every screen where the patient ticks doses follows the same rules. Planning's List ticks today's medications through it too: in the patient's own planning, `PlanningViewModel` follows today's counts (again at midnight), and each of today's medication rows shows the Overview's line (frequency in words, bar, "1 of 3") and its dose button, while tapping the row still opens the medication.

### Medication reminder time suggestions

`ReminderTimes` (`domain/medication`) suggests a medication's reminder times in the prescription form from `DoseCount`: one per dose (09:00, then 18:00, then 13:00; 08:00, 12:00, 16:00 and 20:00 for four), or one a day when the frequency says no count, in which case the patient adds or removes times, up to 4. A frequency changed later keeps the patient's times up to the new count. Like `DoseCount`, it is a plain object; the times only help to remember and never change the prescription. Only the patient chooses them: a caregiver's form says the patient will, after checking it.

### Prescription mutations

`ManageMedicationSchedule` saves and changes prescriptions through `MedicationRepository`, including patient confirmation or rejection of a caregiver-added prescription. It uses `NotifyThePatient` for a caregiver's addition and edit; a caregiver's deletion carries its notification to `MedicationRepository.deletePrescription`, which writes both in one batch. Reminder scheduling belongs to `ReconcileMedicationReminders`, which observes confirmed medications independently of the form.

### Caregiver notifications

`NotifyThePatient` (`domain/notification`) tells a patient what a caregiver just did for them, right after the item is saved: one notification, written on the device, a failure only logged (by its type, as the path can be in the message) so the caregiver's save never fails because of it. A caller whose save suspends hands the save to it (`saveThenNotify`): from the start of the save to the written notification, closing the form interrupts neither, so an item is never left without its notification (the save's write happens before it returns). Every caregiver writer goes through it, so they all behave the same.

### Prescription scan drafts

`DraftPrescriptionFromScan` reads the photo of a scan with the `TextRecognizer`, then returns a `ScanOutcome`: the *draft* with the details to check flagged (`readPrescription`), no text (nothing read, or reading failed), or not a prescription (text read surely but no medication, like a label), so the screen tells the patient which. Nothing is saved until the patient confirms the draft in the form. It is in `domain/` because it builds a `PrescriptionDraft`, while the reading steps it relies on (below, "Prescription scan") are in `model/`.

### Symptom summary

`GenerateAppointmentSummary` (`domain/symptom`) gathers the symptoms a patient logged over a period into a `SymptomSummary`, which `SymptomSummaryViewModel` shows for them to hand to their doctor; the symptom journal's "Symptoms summary" button opens it, for the patient only. It combines `SymptomRepository` and `AppointmentRepository`, both read from the cache when offline. By default the period starts at the previous appointment, whatever its type, and runs up to the end of today, or up to the appointment the summary is for once it has started; an entry dated later today (a caregiver's phone a few minutes ahead) still counts, one dated tomorrow doesn't; with no previous appointment it is the last 30 days. The patient can also pick the last 7 or 30 days, or two days, and a period covers at most its last 90 days, so the chart keeps one readable bar per day. It counts each symptom once per entry that names it (an older entry's single intensity counts for each of its symptoms, and each name of "Other" is its own symptom), keeps the highest and latest strength given, the strongest of each day for the chart, and the entries oldest first. It only counts and lists what they logged: it never interprets a symptom or flags a value. Its PDF says the same, for the patient to share: `toPdf` (`ui/symptom/pdf`) writes its text with the screen's `Resources`, because below Android 13 only an activity follows the language chosen in Settings; `SummaryPdfLayout` lays it out on A4 pages, cutting only an entry taller than a page, between its lines, and repeating the table's header or the day's heading where they continue; and `SummaryPdfMaker` (`SummaryPdfMakerProvider`) writes it with `PdfDocument` in the app's cache, the only PDF there, and reads its first page back for the preview. The summary's share icon, shown only when the period has entries, opens "Share as PDF" (`SummaryShareScreen`, `SummaryShareViewModel`), a mode of the summary screen like the doctor's view, so Back returns to the same period: it previews the PDF, offers Retry when it can't be made, and hands it to Android's share sheet through the app's `FileProvider`, which shares only `cache/summary_pdf/`, with a read grant. The app can't know when the receiving app has read the file (a cloud drive may upload it after the patient leaves), so it stays in the cache until the next PDF replaces it, and sign-out deletes it (a `SessionMemory` the provider registers with `SignOut`). Its "Show to my doctor" button opens a larger, read-only view of the same period for the patient to hand over: a mode of the summary screen, closed with ✕ or Back, that says who logged the entries (the patient's first name from `UserProfileRepository`, or else their Google account's, then the caregivers who added entries) and shows a table of the symptoms. The journal and an appointment detail card open the summary. The optional appointment ID bounds its period. An appointment card is offered only to the patient when eligible logged symptoms exist.

### Planning sources

`ObservePlanning` merges the Planning sources into one list sorted by day and time: appointments (`AppointmentPlanningSource`) and the Ligue events the patient confirmed (`EventPlanningSource`), which combines that person's confirmations (`EventRegistrationRepository`) with the events of the displayed range (`EventRepository`), past weeks included. Medications use `MedicationPlanningSource`. Ligue events are optional: `PlanningRepositoryProvider` wraps them in `OptionalPlanningSource`, so if they fail to load they are left out and Planning still shows the rest. Medications and events also belong to a section of the patient's data: `PlanningRepositoryProvider` wraps them in `SectionPlanningSource` (`PRESCRIPTIONS`, `EVENTS`), and `observeItems(ownerUid, range, sections)` reads only the sections given, so a caregiver gets them only when the patient also shares that section, and the others aren't read at all instead of failing on the rules. Appointments and medications are essential: if one of them fails, the whole list fails and Planning offers a retry, rather than a calendar that silently misses a medical appointment. `PlanningRepository.observeItems(ownerUid, range)` reads one person's planning; `AppointmentPlanningSource` and `MedicationPlanningSource` adapt that person's cached appointments and medications to the requested date range, and `EventPlanningSource` reads that person's confirmations, so a caregiver sees the events their patient confirmed. Production Planning uses `ObservePlanning` over all three sources through `PlanningRepositoryProvider`.

### Shared section observations

`ObserveCarePlanning` decides whose planning Planning and the Overview show, so caregiver mode is the same code path. It asks `ResolveSectionAccess`, which every screen showing one section of patient data uses: the user's own data is `Readable` and editable once they are signed in (also offline before their profile is on the device), and a followed patient's goes through `ResolveCareCircleAccess`, `Readable` but not editable when the patient shares the section, `NotShared` otherwise. It then reads the planning of that `ownerUid`, limited to the sections the user may see (`withSharedSections`: all of them for the user's own planning). The symptom journal and detail, the prescriptions list and detail, the caregiver's appointment page and the registration on the event page read their section through `ObserveCareSection`, so none maps the access to its own flags: it emits `Loading` (with whether adding may be offered already), `Shown(data, canEdit, canAdd, canEditEntries)`, `NotShared`, `NoAccess` or `Failed`. A read failure doesn't end it, so a later access change still applies, e.g. "not shared" when the server refuses the open read before the patient's change arrives. The symptom journal and detail use it for `SYMPTOMS`: a caregiver reads the patient's symptoms, adds one only if the patient allows it (`canAdd`), and edits or deletes one only if they allow that too (`canEditAndDelete`), sees "Anne doesn't share Symptoms with you" otherwise, and gets the Symptoms shortcut, or on their own Overview the journal card, only when it is shared. The prescriptions list and detail do the same for `PRESCRIPTIONS`: adding needs `canAdd`, while the existing detail actions and edit form use `canEditEntries` for caregiver edits and deletion. The appointment page shows the patient's appointment when they share `PLANNING`, with editing/deleting only where allowed, and the event page shows the patient's registration when they share `EVENTS`, offering confirmation or removal according to the member's permissions (`EventDetailViewModel` with the patient's uid). It emits `Loading` (access or entries not known yet), `Shown(items)`, `NotShared` (the followed patient doesn't share their planning: the screens say "Anne doesn't share Planning with you"), `NoAccess` (signed out, or not in the circle) or `Failed` (a read error, with Retry). An account or access change starts over from `Loading`, so the previous person's entries never show for the next one, and a read failure doesn't stop it: the next account still loads. `PlanningViewModel` and `OverviewViewModel` take it with the chosen patient's uid from navigation (null for the user's own planning), and `CaregiverOverviewViewModel` with the chosen patient's uid, keyed by it in navigation so switching patient never reuses the previous one's; their clock and display zone default to the system settings. `PlanningViewModel` loads, in List, a window of days around the selected day (`PlanningListWindow`, `ui/planning`): 4 weeks before and 8 after, which `showEarlier()` / `showLater()` grow by 4 weeks as the endless List nears an edge (in List only); it never shrinks, and a day picked outside it gets a new window around it. The grids load the period of their view (`PlanningPeriod`): the selected day's week for Week, three days from the selected day (which stay put while the picked day is inside them), or the whole weeks that cover the month for Month. Both are calendar days within years 1 to 9999 (a source whose store has its own limits, like Firestore timestamps, clamps the instants itself). It reads again only when those days change; meanwhile the entries of the days that stay loaded remain (a wider window, or a grid within the List's days), with `isLoadingMore` so the List shows them with a small loader rather than its first-load one, and `readDays` tells which days are read, so a day not read yet isn't shown as empty. It keeps the selected day, view and period across rotation (the List's window is rebuilt around the day), and gives every loaded entry under its start day (`itemsByDay`) next to the selected day's lists. A grid opens a day in the List with `openInList(date, keys)`: it selects that day in List and sets `pendingJump` (a `PlanningListJump`) so the List scrolls to those entries and flashes them, then calls `jumpShown()`. The jump stays in the state until then, so a List rebuilt meanwhile (a rotation) neither loses nor replays it; a newer jump replaces it, leaving the List drops it, and it isn't saved. Planning has no store of its own: each `PlanningSource` references the feature that owns the data and handles editing.
  - `PlanningTiming.Timed` holds an instant for an appointment or event. `DateOnly` holds a calendar date for an active medication; it is not a scheduled intake, and its day does not shift with the display zone. Medication frequency is recorded free text and is never interpreted into times or doses.
  - `PlanningRange` specifies inclusive/exclusive calendar dates and a display zone, with derived instant boundaries for timed queries. Adapters emit only occurrences in that range. Medication expansion must be bounded to it, using `startDate` and `durationDays`; a row describes the recorded active period, not a claim that a dose is due on that day. Non-daily free-text frequency remains visible without interpreting it.
  - The selected-day agenda shows date-only medications first under “No set time”, then appointments/events under “Scheduled” in time order. Keys include source IDs and occurrence date/time, independent of editable text. Frequency is separate from appointment/event subtitle text.
  - `MedicationPlanningSource` reads `MedicationRepository.observePrescriptions(uid)`, never Firestore directly, so each medication says who added its prescription and whether the patient confirmed it; a rejected one isn't listed. Each snapshot replaces the occurrences within the requested range: start date included, duration end excluded, and missing duration bounded by the range. Editing or deleting a prescription updates these derived rows without a second store. The Overview reads the same planning data: the patient's "Next up" and today's medications (each with its dosage, which `PlanningItem` carries for this), the caregiver's next appointment and today's entries, date-only ones without a time or a status. No fake medication time or overdue status is introduced: a dose is taken only when the patient ticks it on the Overview or in Planning, never inferred.
  - Repositories are injected through the existing screen/ViewModel boundary. Tests and previews can supply mixed entries; production supplies appointments and medications through their respective sources. No new collection, layer or dependency is introduced by the mixed-entry contract.

### Care-circle access resolution

`ResolveCareCircleAccess` decides whose data the current user is looking at (their own, or a patient who shared with them) and what they are allowed to see. Every screen that shows patient data asks it for the target `uid`, so caregiver mode is not a separate code path. It combines `AuthRepository`, `UserProfileRepository` and `CareCircleRepository`, and is called with the chosen patient's uid (`null`, or the user's own uid, for their own data). The profile role limits what may be asked: a patient only sees their own data, and a caregiver only a patient whose circle they are in. It returns a live `Flow<CareAccess>`:
  - `Granted(ownerUid, sections, isOwn)`: the uid to read and the `CarePermission` sections that may be shown. The patient's own data has every section and `canEdit`; a caregiver gets the sections in their member document (`/users/{patientUid}/circle/{uid}`) and never `canEdit`.
  - `Denied` when the caregiver isn't in the patient's circle (removed, never added, or their member document is malformed), or the role doesn't allow it (a caregiver asking for their own data, a patient asking for someone else's), or nobody is signed in.
    In caregiver mode, `CaregiverModeViewModel` follows the access to the chosen patient: once it is `Denied` while someone is signed in (the patient removed the caregiver), it leaves caregiver mode and the app opens "Whose care?" with the patients left, or "Join a care circle" when the server confirmed there is none, saying "You're no longer in Anne's care circle.". It also follows the patient's first name, so a new one shows while their care is open. A read error only ends the follow of that patient. From the caregiver's Overview, the header's "Whose care?" button opens the same list as a sheet over the day (`WhoseCareSheet`, with `WhoseCareViewModel` like the full screen, created only in caregiver mode, with the Overview, so the list is confirmed by the time it opens): the same messages as the full screen when nobody is confirmed yet or nobody is left, the person shown now is ticked and only closes it, the sheet slides down before it acts, choosing someone else gives the Overview their day, and "Follow someone new" (under every state, so a list that can't load never blocks it) opens Join, from which Back returns to the Overview; the full screen stays for the start and after a removal. Under each name the sheet says what that person did last and when ("Nausea 3/10 · 09:15", or "Accepted your prescription · 10:05"): `WhoseCareViewModel` follows each one's newest entry the caregiver didn't write, for those who share their journal, and their newest answer to a prescription this caregiver added (`answeredAt`, accepted or rejected), for those who share their prescriptions; the newer of the two is their news. It calls it new, with "New ·" and a dot, when it was done after the caregiver last had that day open, or, if they never had it open, after the caregiver joined that circle (`JoinedCareCircle.joinedAt`), so a person's first entry has its dot even after an empty answer from the cache. When the day was last open is kept on Firestore under the caregiver's own account, so it is the same on every phone of theirs (`LastOpened`, `LastOpenedFirestore` by default in `LastOpenedProvider`; offline, a mark shows at once and syncs later), as the server's time of the newest entry or answer seen: the Overview calls `show` for the day on screen, so what that person logs or answers then is seen at once. Only the server's times are compared, so a phone clock behind or ahead of the server's changes nothing; a time is never moved back. While the server doesn't have the join yet, what someone logged before the phone first heard of them is seen. The header's button has a dot while something is new, and its glow pulses five times when new news arrives (only the dot with Remove animations). The caregiver's header is the taller "lifted" lake (`PaperLakeHeader(lifted = true)`), with a boat for each person (`CaregiverLake`): the day shown sails in front, the next person behind on the right (a tap shows their day, as in the sheet) and, when there are more, a far boat on the left saying "N more" that opens the sheet. `WhoseCareUiState.lakeBoats` picks the boats, people with news first; a tapped boat sails to the front. Held sideways the header is a thin band without boats, and the button stays the way to switch. Prescriptions answered before `answeredAt` existed have no time, so they are never news; opening the day only sees an answer, it neither hides its outcome card nor deletes a rejected prescription. "Whose care?" reads each circle with `observeMembership`, so a removal the device still remembers right after joining again isn't taken for following nobody. An empty list of circles from the cache (e.g. a circle joined on another phone) waits for the server too, with Join offered meanwhile; at startup offline, such a list opens "Whose care?" rather than Join (`hasJoinedCircle`). Known limit: a list from the cache that has patients can still miss one joined on another phone, so auto-select may open Anne before the server adds Paul; the caregiver then switches to see Paul, and the app stays usable offline.
  - `Unconfirmed` when this device has no record of the user's profile, or of the caregiver's member document, and the server hasn't confirmed it yet (e.g. just joined, a second phone, or signed in again). It shows no patient data and becomes `Granted` or `Denied` once the server confirms. Screens show it as "checking access". The caregiver's access comes from `CareCircleRepository.observeMembership`, which tells a missing document confirmed by the server (`NotMember`) from one the server hasn't confirmed yet (`Unconfirmed`); `observeMember`, used by the care circle screens, is unchanged.
  - It re-emits when the user signs in or out, or the patient changes this member's permissions or removes them, so open screens follow. An account change cancels the previous account's member listener. A member document this device has a record of answers right away from the local cache. Known limit: the Firestore cache can't tell a deleted member document from one it never fetched, so a removal this device already saw also shows `Unconfirmed`, not `Denied`, until the server answers; no data is shown meanwhile. It fails like the repositories' flows when the profile or the circle can't be read, so screens keep their usual retry. It only decides what the UI shows and offers: `firestore.rules` are the real gate on what can be read and written.

## Account startup

`StartViewModel` never guesses a role: if the profile can't be read in time (nothing saved on the phone, no server yet), it opens the account check ("Couldn't check your account") instead of the patient's Overview. Retry decides the start again, and "Use another account" signs out (`AccountSwitchViewModel`, as in onboarding), so nobody is stuck there.

## Offline mode

Firestore's local cache is the offline store: writes are applied locally right away and synced when the connection returns, and repositories expose `Flow`s from snapshot listeners so the UI updates either way. No separate Room database is needed. Text recognition, reminders and on-device speech work without a network.

**Rejected writes.** Because writes return once saved on the device, the server can still reject one later (security rules, revoked access). Firestore then undoes it on the device: a deleted item comes back, an edit is reverted. Every repository that writes this way (symptoms, medications, the doses taken, appointments, the user profile, the care circle, its invites, event registrations, notification preferences and gentle notes) reports each rejection to `RejectedWrites` (`model/session/`, held by `RejectedWritesProvider`), a count of rejections the user hasn't been told about. Redeeming an invite (`CareCircleInviteRepository.redeem()`) doesn't report: it is a transaction that only runs on the server, so nothing was saved on the device to undo, and its failure is shown directly on the join screen. `RejectedWriteSnackbar` (`ui/common/`), placed once over the navigation graph in `AppNavHost`, shows "A change couldn't be saved and was undone" while that count is above zero, then acknowledges what it showed. A count rather than an event stream means a rejection that arrives while the app is in the background, or while the message is showing, isn't lost. Sign-out clears the count again after Firestore termination and cache cleanup succeed, before reopening the session. The coordinator owns this final reset independently of the snackbar ViewModel, so rejections delivered during cleanup do not carry into the next account. Failed cleanup keeps the session blocked; a successful retry performs the reset.

## Sign-out

`ProfileViewModel` delegates to the process-scoped `SignOut` coordinator, and so does
`OnboardingViewModel` for **Use another account**, which signs out before any profile is
saved so the user can pick another Google account; both show the same `SignOutDialog`
(`ui/auth/`) when changes may be discarded, and onboarding only follows a sign-out it started itself. Confirmation freezes
repository entry points and cancels/drains their active child jobs, including operations that
suspended before enqueueing a write. A call stopped this way fails with an
`IllegalStateException`, like one started during sign-out, not with a cancellation: the screen
that waited on it shows its usual error and can try again after **Stay signed in**, so a
ViewModel only rethrows `CancellationException` (its own scope ending). A server transaction may
still finish after its wait was stopped, so a retry can answer "already joined" rather than create a
duplicate. SDK transactions are tracked separately because cancelling
`Task.await()` does not cancel the task. The coordinator waits for transactions, then calls
`waitForPendingWrites()` with a 10-second deadline while authentication is unchanged. This is an
acknowledgement barrier for a closed queue, including writes from previous processes, rather
than a pending-write query or a connectivity check. Freezing the gate (`SessionAccess.block()`)
also resets `SyncStatus`, the app-wide "waiting to sync" state each `SessionAccess` call refreshes:
a wait that answers after sign-out never shows on the next account's tabs. Only a successful wait
clears it: a failed or cancelled one (Firestore cancels waits when the signed-in user changes)
keeps it pending and checks once more.

Timeouts and failures preserve local changes and show **Stay signed in** (also Back/outside
dismissal) and **Discard changes and sign out**. Staying reopens the operation gate and retains
the session, listeners and mutations. Only acknowledgements or explicit discard consent authorize
cleanup. Each attempt creates a fresh acknowledgement barrier; a previous timeout is never reused.
The cleanup journal records interrupted cleanup only. Installation history (`managed_cache` in
older development builds) is not evidence of pending writes and must not force a discard warning
after successful acknowledgement. The public barrier covers the current authenticated user's queue,
including writes restored from disk; it cannot certify queues belonging to other SDK users.
Older versions only called Firebase Auth sign-out, leaving cached documents and per-user mutation
queues on disk. Consequently, `SignOut.initialize()` asks
`LocalSessionRepositoryFirestore.prepare()` to read the default database's persisted mutation
**owners** before any SDK operations start. The read-only `FirestoreMutationQueue` helper retains
only a set of uids in process memory, never document contents. Firestore holds an exclusive SQLite
lock while running, so the cache must not be inspected live. After each successful public barrier,
the adapter removes the acknowledged active uid from that set. Any remaining legacy owner, or
an inspection failure, requires explicit discard consent. A synchronized legacy cache does not.
Restarting the process reconstructs this set from the actual disk queue; no app migration marker
or historical account list is needed. The SDK remains live on cancellation, preserving listeners
and offline changes. Successful cleanup resets the owner set for the next session.

This compatibility helper deliberately depends on Firebase's SQLite filename and schema versions
16–18 because the public API has no all-user queue query. A new installation has no cache file;
an unknown schema, missing table or unreadable existing cache fails closed. Only confirmed
file absence is treated as a fresh installation; inaccessible paths remain uncertainty. The reader overrides
Android's default corruption handler so a failed read cannot delete the SDK database. Firebase
dependency updates must revalidate this helper and run the migration emulator tests. Initialization must stay
before all Firestore operations. Do not replace this check with snapshot metadata: snapshots show
the current user's overlays and cannot enumerate another user's pending writes or deletes.
The emulator tests seed raw SDK writes without app metadata, terminate/reopen the persistent SDK,
and cover both the active-user and a previous-user queue before sign-out. This simulates a cache
left by the old app; it is not an APK-to-APK or older-SDK binary compatibility test.

**Alternatives reviewed:** the supported `waitForPendingWrites()` API remains the normal
synchronization barrier, but only certifies the active user. Snapshot metadata cannot enumerate
other users' queues. Clearing persistence on upgrade or switching to a fresh cache would abandon
legacy mutations; a blanket first-upgrade consent prompt would warn even for fully synchronized
caches. The SQLite helper is retained as a migration compatibility risk requiring team review,
not a supported Firebase API. The dialog explicitly explains that older local changes may
be unverifiable even when nothing is pending, and that discard covers accounts used on this device.
`legacyOwners == null` is uncertainty rather than proof of pending writes; it intentionally requires
consent on every attempt until explicit cleanup succeeds or a later process can inspect the cache.
A locked/live or unreadable file is never retried by terminating the SDK during cancellation.
It assumes the default database and stable SDK filename, must run
before SDK startup, and cannot generically interpret future storage layouts.

Before cleanup, a checked synchronous SharedPreferences commit records a recovery flag. KTX's
editor returns Unit, so the commit result is checked inside the edit block before its final no-op
apply. A failed commit throws before apply and keeps cleanup blocked. `SessionBoundary`
removes personal screens and registers an activity-retained `SessionStores` ViewModel for synchronous clearing,
including saved tabs, before the operation gate can reopen. Cancelled consumers also check
coroutine cancellation before accessing Firestore.
The holder retains navigation and drafts across activity recreation. Its `onCleared` releases the
store on final activity destruction; composition disposal during rotation never clears it. Root
caregiver saved state belongs to the holder and is wiped together with the store. A user-id change
also replaces authenticated memory. The session's composition is keyed by a random key saved in the
holder's root state, not by the store, so after process death the same user's navigation and its
entries' saved state (e.g. a typed invite code) come back; a cleared or new session gets a new key. Signing in promotes the fresh unauthenticated graph so its
post-sign-in navigation callback remains valid; distinct authenticated users never share a store.
A session generation counter also destroys the store if a fast cleanup completes between UI
observations, including signing back into the same account. Listener jobs are cancelled and joined before SDK termination. Old flows reject
recollection in another session. SDK authentication tasks are drained so a late sign-in result
cannot reopen authentication after sign-out.

Cleanup signs out Firebase Authentication, clears Credential Manager state and awaits Firestore
`terminate()` followed by `clearPersistence()`. Independent stages are attempted even when another
fails. Every failure keeps the privacy boundary closed, offers retry, and retains the recovery
flag across process death. Credential clearing and SDK cleanup have bounded waits. The adapter
retains SDK tasks across timeouts so retries await the original termination. The recovery flag is
removed only after every stage succeeds. Android does not restore authenticated navigation while
recovery is pending or authentication is absent.

Repositories resolve Firestore lazily on each use through `SessionAccess`, rather than retaining
a terminated instance. The next session obtains a fresh `getInstance()` with normal persistent
offline caching. No remote documents are deleted. `ForgetCaregiverCaches` runs after listeners have stopped and the
cleanup journal has retained the ending account. It clears that account's `LastOpenedFirestore`
process map and durably removes its `SeenPrescriptions` and `ClearedNotifications` preference entries. An unknown owner during
interrupted cleanup clears every local owner; known-owner cleanup preserves other accounts' entries.
`LastOpened`'s server records remain intact. A failed preference commit keeps sign-out blocked and
retry uses the journal's owner even after credentials are gone. `SeenPrescriptionsPreferences` and
`ClearedNotificationsPreferences` observations and writes use `SessionAccess`, so closing consumers
cannot recreate those entries.
Other repositories hold no additional patient caches;
screen drafts and lists belong to the destroyed ViewModels. Scan photos retain their existing
disposal cleanup.
The Planning view each account used last is kept in the phone's preferences
(`PlanningViewRepositoryPreferences`), read and saved through `SessionAccess.immediate`;
`ForgetPlanningViews`, a `SessionMemory` MainActivity registers with `SignOut`, clears it during
cleanup, so Planning opens on the List after any sign-out. A view it can't forget never stops
the sign-out: `clearMemory()` stops at a memory that throws, skipping the later stages.

The Account diagram includes `SignOut` and `LocalSessionRepository`; the overview shows `SignOut` and the session. Normal persistence uses the SDK cache. Firestore repositories must use
`SessionAccess.operation`, `snapshots` and the shared instance accessor. Server transactions must
also use the tracker; non-suspending local enqueues use `immediate`, under the same gate lock.
Bypassing the fence invalidates the acknowledgement barrier. The session fence covers
appointment update/delete/detail, prescription detail/list/medications, joined-circle reads and
refresh after tracked redemption, member observations for Whose care, and event registrations.
Collection/document references are resolved inside fenced operations/listener registration, never
retained by a provider across SDK termination.

**Limits:** Firebase's `clearPersistence()` drops SDK data but does not securely overwrite disk
bytes. This prevents subsequent app sessions from accessing the old cache; forensic erasure would
need a separate storage/encryption design compatible with offline persistence. Discard cannot
retract writes already accepted by the server. Failed cleanup keeps the app locked until retry
succeeds and never reports completion.

See the [Firebase Android lifecycle reference](https://firebase.google.com/docs/reference/android/com/google/firebase/firestore/FirebaseFirestore).

## Firestore layout

```
/users/{uid}                          profile (owner only)
/users/{uid}/symptoms/{id}            symptoms felt together, a strength per symptom, notes, and
                                      the name of an "Other" symptom (otherName)
/users/{uid}/prescriptions/{id}       doctor, date and the list of its medications; who added it,
                                      whether the patient confirmed it and when (answeredAt); the
                                      reminder times the patient chose, by medication; an
                                      optional note (at most 500 characters)
/users/{uid}/rejectedPrescriptions/{id}
                                      a caregiver's prescription the patient rejected, for that
                                      caregiver to see
/users/{uid}/takenDoses/{yyyy-MM-dd}  how many doses of each medication the patient ticked that
                                      day; only the patient writes
/users/{uid}/appointments/{id}
/users/{uid}/circle/{memberUid}       permissions granted to a care-circle member
/users/{uid}/patients/{patientUid}    circles this caregiver joined, with their reminder choices for
                                      that patient (remindAppointments, remindEvents, remindMedications)
/users/{uid}/lastOpened/{patientUid}  when this caregiver last had that person's day open (the
                                      server's time of the newest entry seen); only they read and
                                      write it, and a time only moves forward
/users/{uid}/eventRegistrations/{eventId}   events the user says they registered for (addedBy, addedByName when a caregiver confirmed it)
/users/{uid}/notes/{noteId}           gentle notes from the care circle (text, addedBy, sentAt), any
                                      member creates one, only the user reads it, nobody edits it;
                                      deleted after 7 days (TTL on expiresAt)
/users/{uid}/notifications/{kind}_{itemId}  what the care circle did for the user, written by
                                      the caregiver's phone, deleted after 7 days (TTL on expiresAt);
                                      a deletion's keeps the item's title and date
/users/{uid}/notificationsSent/{kind}_{itemId}  marker that this notification was sent, kept
                                      after it expires so it is never sent again; for news that can
                                      come again, when it was last sent (sentAt)
/users/{uid}/preferences/notifications  which kinds of reminders the patient wants (appointments,
                                      events, medications) and whether the Overview offers the
                                      symptoms summary card (summaryCard), all on until changed;
                                      owner only
/invites/{inviteCode}                 pending care-circle members (invitations), deleted when redeemed
/events/{id}                          Ligue events, read: signed in, write: nobody from the app
```

Care-circle members read a patient's data through rules that check `/users/{uid}/circle/{request.auth.uid}`.

**What each permission unlocks.** Each `CarePermission` the patient turns on for a member lets that member read exactly one collection of the patient's, with `get` and with queries (`canRead` in `firestore.rules`):

| Permission | Shown to the patient as | The member can read |
|---|---|---|
| `PLANNING` | Planning: Treatments & appointments | `/users/{uid}/appointments` |
| `EVENTS` | Events: Activities you join | `/users/{uid}/eventRegistrations` |
| `SYMPTOMS` | Symptoms: Your symptom log | `/users/{uid}/symptoms` |
| `PRESCRIPTIONS` | Prescriptions: Your saved prescriptions | `/users/{uid}/prescriptions`, and the doses ticked in `/users/{uid}/takenDoses` |

**Adding for the patient.** The patient can also let a member add to a section they see: `canAdd` on the invite and the member, a list of `CarePermission` names copied when the invite is redeemed. It is empty by default and for members saved before it existed, and the rules refuse a section that isn't also in `permissions`. The member form only offers it where a story lets a caregiver write (`CareCircleMemberDetails.ADDABLE_SECTIONS`: Symptoms, Planning, Events and Prescriptions), as "Allow adding symptoms" under Symptoms. In `firestore.rules`, `canAddTo(uid, section)` lets such a member **create** a document in that section, never edit or delete one. A caregiver's symptom is signed: `addedBy` must be their own uid and `addedByName` their first name, the patient's own entries carry neither, and an update never changes them. `ResolveSectionAccess` gives screens `canAdd`, so the caregiver's journal shows "Add"; the form saves in the patient's journal, and the journal and detail show "Added by Sam" (`ui/common/AddedBy`). The patient sees the first name they gave that member in their circle (`observeMemberNames`, so a rename shows), and the stored `addedByName` once the member is removed; a caregiver always sees the stored name, never what the patient calls them. Appointments work the same way: "Allow adding appointments" under Planning, a member allowed to can create an appointment signed the same way (`Appointment.addedBy`, `addedByName`), and the patient or a caregiver with `canEditAndDelete` for `PLANNING` can edit or delete it, keeping who added it. `ObserveCarePlanning` gives Planning `canAdd`, so the caregiver's Planning shows "+"; the form ("Add an appointment for Anne") saves in the patient's planning, and Planning and the appointment page show "Added by Sam", with the name the patient gave that member. Confirming an event works the same way: "Allow confirming events" under Events, and the caregiver's event page offers "Anne signed up · Add to Planning", saying above it that it only goes on the patient's record. The confirmation (`EventRegistration.addedBy`, `addedByName`) can only be **created** by the caregiver, for an upcoming event: it never replaces an existing one. Removal has its own permission. The patient's own confirmation is unsigned, and confirming over a caregiver's can't take their name off it. The page shows "Added by Sam" under the "Registration confirmed" chip. All three sign with `CaregiverName` (`domain/carecircle`): the caregiver's profile first name, else their Google first name. Another section adds its rule with `canAddTo`, its section to `ADDABLE_SECTIONS` and its form.

**A caregiver's prescription waits for the patient**. It is signed like a symptom, and also has a `confirmation`: `PENDING` when a caregiver adds it, then `CONFIRMED` or `REJECTED` once the patient decides (`PrescriptionConfirmation`). The rules let a caregiver create it only as `PENDING`, and only the patient changes it (`decidesConfirmation`): a patient saving a pending prescription confirms it, while an authorized caregiver's edit keeps its current confirmation state; a decided one keeps its state. The patient's own prescriptions, and those saved before this field existed, are `CONFIRMED`: a missing field reads as confirmed. Until the patient confirms it, a prescription reads "Added by Sam · Not confirmed" (`AddedBy`, `ui/common`) in the list, its detail, Planning and the Overview; the list shows it first, under "Added by a caregiver" for the patient and "Added by you" for the caregiver who added it (`PrescriptionsUiState.waiting`), and none of its medications may be reminded: `observeMedications`, what reminders read, gives only `confirmedMedications()`. The patient reviews it from the list: tapping its Dawn card opens the form ("Review the prescription"), where Confirm saves it as confirmed, keeping who added it (`ManageMedicationSchedule.update`, through `MedicationRepository.confirmPrescription`), and Reject asks first, then moves it, in one write, to `/users/{uid}/rejectedPrescriptions` as `REJECTED` (`ManageMedicationSchedule.reject`). Both record when the patient answered, by the server's clock (`answeredAt`): the rules require it to be the server's time when the patient confirms or rejects, and never let it change afterwards or anyone else write it. A rejected prescription then shows nowhere for the patient's other members, and for the patient only as rejected on its card in the "Your circle" sheet, and is never reminded. The caregiver who added it sees their own under "Added by you": "Waiting for Anne to check it", with why under it while it waits ("Anne checks it before it counts. Until then, Anne gets no reminders for it, and its medications show as not confirmed."), "Accepted by Anne" or "Rejected by Anne" (`PrescriptionsUiState.waiting`). The rules let only the patient and that caregiver read a rejected one (the caregiver's query filters on `addedBy`, so the rules can prove it), and only that caregiver delete it, even without seeing the patient's prescriptions any more. The patient reads all of theirs, whoever added them, with their prescriptions (`observePrescriptionsWithRejected`, which the rules let only the owner read); it sends both only once Firestore says its listeners have caught up (`addSnapshotsInSyncListener`), so a prescription being rejected never reads as in neither. Once decided, a close button (×) deletes a rejected one (`ManageMedicationSchedule.dismissRejected`), or hides the state of an accepted one, which is remembered on the phone only (`SeenPrescriptions`, one entry per account, holding record IDs). The Overview's Prescriptions shortcut shows how many wait (`OverviewUiState.prescriptionsToConfirm`). A caregiver the patient lets add prescriptions ("Allow adding prescriptions" under Prescriptions) sees Scan and Add on the patient's list, and uses the same scan and form ("Add a prescription for Anne"): `PrescriptionFormViewModel` saves it in the patient's prescriptions through `ManageMedicationSchedule.add`, signed with `CaregiverName`, and warns about a duplicate among the patient's prescriptions, confirmed or not. Only the patient can confirm or reject a saved one. An authorized caregiver uses the existing edit form to correct it without confirming or rejecting it; its pending status stays visible and Save keeps that status.

**Editing and deleting for the patient**. When editing a member, the patient can also let them edit and delete in a section they add to: `canEditAndDelete` on the member only, a list of `CarePermission` names. The edit-member form shows "Allow editing and deleting symptoms" (for Events, "Allow removing confirmations") under each section's "Allow adding", off by default and grayed out ("Allow adding first") while adding is off; turning adding or sharing off also turns it off. The member view shows it. The add-member form and invites never offer it, so a new member never starts with it: the rules refuse the field on an invite and when redeeming, accept it only in the patient's update of a member, and only for sections also in `canAdd` (`isValidCanEditAndDelete`). A member saved before it existed has none. In `firestore.rules`, `canEditIn(uid, section)`, next to `canAddTo`, lets such a member update and delete any document of that section, the patient's included. Their edit is signed like an addition: `editedBy` must be their own uid and `editedByName` their first name (`isValidEditor`), a new document has neither, and who added it never changes. A symptom's, appointment's or prescription's edit may also say when it was made, `editedAt`, which must then be the server's time; it is optional, so an app that doesn't write it can still edit, and an edit merges its fields, keeping the previous time. The patient's own edit removes the editor, since it is then the last one, or keeps it unchanged; it never sets `editedAt` but may leave it in place, as today's app does, and a rejected prescription keeps it or leaves it out. `ResolveSectionAccess` gives screens `canEditEntries`, from `CareAccess.editable`. Appointments accept it: the caregiver's appointment page shows Edit and Delete, the form ("Edit Anne's appointment") signs the edit with `CaregiverName`, deleting asks "Delete Anne's appointment?", and the page shows "Edited by Sam" (`ui/common/EditedBy`) under "Added by", with the name the patient gave that member. Prescriptions also accept signed caregiver updates and deletes in the data layer: `Prescription.editedBy` / `editedByName` round-trip through `MedicationRepositoryFirestore`, and `ManageMedicationSchedule.update` preserves confirmation when a caregiver signs the edit. Caregiver writes omit confirmation, so an offline correction preserves a patient confirmation made before synchronization. Patient edits still confirm a pending prescription and clear the last caregiver editor. `addedBy`, `addedByName`, `createdAt` and existing medication IDs are retained. The prescription detail and form use `canEditEntries` too: the detail offers Delete as the trash in its top bar and Edit in its dock at the bottom (`DetailWithActions`), `EditedBy` shows the last caregiver editor, and `DeleteConfirmation` / `DeleteConfirmationDialog` ask before removing the patient's prescription and all its medications. Navigation passes the chosen patient into the edit form, whose title names them; the form signs updates with `CaregiverName` and never offers caregiver Confirm/Reject. Permission revocation removes the actions and disables the form; account/access changes prevent stale saves. Prescription deletion targets the patient through the shared `DeleteConfirmation`; completed deletion reaches `DELETED` without prescription-specific account checks. Cross-feature live edit-permission handling is separate. Symptoms also support caregiver edits and deletion. For Events, the same permission lets a caregiver remove a registration confirmation. Event detail names the patient in the confirmation dialog and explains that registration with the organizer remains in place.

**What the care circle did for the patient**. The "Your circle" sheet, opened by the care circle button in the patient's Overview header, lists what members did for the user, e.g. "Marc added a prescription" to review. It opens as tall as its content and takes at most 80 % of the window, the navigation bar below it aside (`CircleSheet`): beyond that, the title and "Manage" stay above the cards, which scroll. In a window under 480 dp tall (`isCompactHeight`), or under 290 dp times the font scale (580 dp at 200 %), it has no limit and scrolls whole, so a whole card always shows. The patient clears a card with its ✕, or every card shown with "Clear all" after a dialog. Clearing is kept on the phone only (`ClearedNotifications`, preferences per account), so it works offline and the notification stays in Firestore for their other phones; clearing marks nothing seen, though the tab that lists its item still does. A card is named by its ID and `createdAt` (its key): the same item sent again (an edit) has a new time and shows again. "Clear all" clears the cards on screen when it was tapped, so a card arriving during its dialog stays, and a deletion not shown yet still shows once its item is gone from the phone. Below that button, the patient's own boat sails on the header's lake (`PatientLakeBoat`, from `CircleSheetUiState.lakeBoat`): in color once someone joined the circle, grey while nobody has, and none while the circle loads or fails, nor on the band (sideways or large font); it is only a hint, so it does nothing when tapped and screen readers skip it. Each event is one `CircleNotification` at `/users/{uid}/notifications/{kind}_{itemId}`, under the person it is for: the rules let only them read it, by the path, and only mark it `seen`. Its ID is the kind and the item, so one addition or decision is stored once however often it is sent. It holds who acted (`actorUid`, `actorFirstName`), what (`kind`; its section and its action, `NotificationAction`, follow from it and aren't stored), the item's ID and `createdAt`, **not the item's content**: the sheet reads each card's item as it is now. Only a deletion copies its item's title and date, since the item is gone (see below). **The caregiver's phone writes it** through `NotifyThePatient` (`domain/notification`), as its own write right after the item, never in the same batch, so a refused notification can't block saving the item: `ManageMedicationSchedule.add` when a caregiver adds a prescription, the symptom form when a caregiver logs a new symptom, the appointment form when a caregiver adds an appointment, and the event's page when a caregiver confirms a registration for the patient. Tapping it opens the screen that fits the prescription at that moment (`CircleNotification.route`): the review form while it waits, otherwise its page, which shows it as it is now or says it doesn't exist anymore. The other kinds (`SYMPTOM_LOGGED`, `APPOINTMENT_ADDED`, `EVENT_CONFIRMED`) open their item's page, which shows a message when it can't be found. The rules let a caregiver create one only about their own item (`addedBy`) in the collection of the notification's kind, while they may add to that kind's section (one table, `kinds()`, kept in sync with `NotificationKind`), and a prescription must still be `PENDING`; it is signed with their uid, with the server's `createdAt`. The server applies a phone's writes in order, so the item is there when the notification arrives. It is sent once, ever: the phone writes it in one batch with an empty marker at `/users/{uid}/notificationsSent/{kind}_{itemId}`, and the rules accept a notification only if its marker doesn't exist yet and arrives with it. A registration is the exception (`NotificationKind.canBeSentAgain`): it can be removed and confirmed again under the same ID, the event's, so its marker keeps when it was last sent (`sentAt`, the server's time), and the rules accept it again when the registration's `confirmedAt` is later; the new notification replaces the old one, unseen again, and a retry of the same confirmation is still refused. Nobody reads or deletes a marker, only news that can come again changes it, and the TTL leaves it, so a resend is refused and ignored, also after the notification expired: a retry can't bring a notification back or make it unseen. Nobody deletes a notification: Firestore does, through a TTL policy on `expiresAt` (`firestore.indexes.json`). The phone sets `expiresAt` from its own clock, 7 days on; after an offline save that syncs days later it expires sooner, which the rules accept: they only refuse a later one (beyond 8 days, a day of margin for the phone's clock). `NotificationRepository.observeRecent` also leaves out notifications older than 7 days, since TTL deletion can take a day, and removes each one the moment it turns 7 days old while the feed stays open (`keepRecent`), offline too. The sheet drops an invitation from its "invited" names the same way, the moment it expires (`keepUntilExpired`, `model/common`, which both use). A prescription still waiting after that stays visible through the Prescriptions tab's badge and the list. `markSeen` writes each notification on its own, offline too, so one already deleted doesn't stop the others. **What marks a notification seen**: the open sheet marks every notification it shows (`CircleSheetViewModel.markSeenWhileShown`), the patient's Prescriptions and Planning tabs mark those about the prescriptions, appointments and confirmed events they list (`PrescriptionsViewModel.markSeenWhileShown`, `PlanningViewModel.markSeenWhileShown`, through `unseenListedIn`, each section's news about its own items), and an event's page marks its event's news while it shows the patient's registration: a confirmation while it shows the registration as confirmed, a removal once it shows it as not confirmed (`EventDetailViewModel.markSeenWhileShown`, through `unseenAmong`, which takes the notifications' own IDs). A tab never marks a deletion or a removal: it lists what exists, and their news can reach the phone before the item leaves the list; the Events tab doesn't, as it lists the catalogue, not registrations. Each marks only while it is on screen, so the care circle button's dot goes once everything has been seen. Both pass the exact IDs on screen to `markSeenWhileShown` (`domain/notification`): a notification the phone hasn't received yet, offline, stays unseen, and a refused write only leaves it unseen, so nothing is ever marked seen that the person didn't see. Just reading the circle for its button marks nothing. The sheet, not only the tabs, clears the dot because the sheet's Figma frames also draw kinds that have no tab (a note, a symptom logged for the patient). The Prescriptions tab's badge doesn't count notifications: it counts the prescriptions still waiting for the patient, so it stays until they confirm or reject them, even once seen.

**Edits, deletions and removals.** Besides additions, a notification can say that a caregiver changed (`SYMPTOM_EDITED`, `APPOINTMENT_EDITED`, `PRESCRIPTION_EDITED`) or deleted (`…_DELETED`) one of the patient's symptoms, appointments or prescriptions, or removed their event registration (`REGISTRATION_REMOVED`). In `kinds()`, each kind has a third element, its action, which says what the caregiver must be allowed: adding needs `canAddTo` (a note, membership), the others `canEditIn` for that section. An edit is accepted when the caregiver made the item's last edit (`editedBy`) and the edit has its `editedAt`; it is written right after the edit. The notification of a deletion or a removal is written in the same batch as the deletion, and the rules refuse it while the item is still there after the write (`existsAfter`), so it never announces a deletion that didn't happen and a refused deletion takes its notification with it. A deletion's `title` and `date` must be the item's as it was before the write (an appointment's title and time; a symptom's types, then, when "Other" is one of them, its name, or "" for an older symptom without one, so the name is always last and an unnamed "Other" tapped first can't read as "Other" named after the next type; and when it occurred; a prescription's medications' names, in order, and its date), so they can't be faked, and only a deletion carries them. Like a registration's confirmation, an edit and a removed registration can be news again (`canBeSentAgain`): their marker keeps `sentAt`, and they are accepted again when the item's `editedAt`, or the registration's `confirmedAt`, is later; a retry is refused. A deletion and an addition are sent once. `ObserveCircleItems` finds each card's item by its section, whatever was done to it, and the card's icon and the message once its item is gone follow the section too. Tapping an edit or a removal opens its item as an addition does (a removed registration, its event); a deletion opens nothing and shows the title and date it copied. The sheet shows a deletion only once its item is gone from the phone (`CircleSheetViewModel`): the deletion and its notification are one write, but they reach the patient's phone through different listeners, so the card waits for the deletion, and doesn't count as new until then. For prescriptions, `ManageMedicationSchedule.update` tells the patient after a caregiver's edit, which writes `editedAt` (the server's time); `ManageMedicationSchedule.delete`, signed with the caregiver's uid and `CaregiverName` by the prescription's page, copies the prescription's medications' names and date into the notification and deletes it with the notification in one batch (`NotificationRepositoryFirestore.addNotification`, which `notify` uses too). For symptoms, the symptom form tells the patient after a caregiver's edit, which writes `editedAt` (the server's time); the symptom's page, signing a caregiver's deletion with `CaregiverName`, copies the symptom's types, the name of its "Other" and when it occurred into the notification, and `SymptomRepository.deleteSymptom` deletes it with the notification in one batch. For appointments, the appointment form tells the patient after a caregiver's edit, which writes `editedAt` (the server's time); the appointment's page, signing a caregiver's deletion with `CaregiverName`, copies the appointment's title and time into the notification, and `AppointmentRepository.deleteAppointment` deletes it with the notification in one batch. While it reads the name and the appointment, the page follows the caregiver's account and permission to delete, and drops the deletion, before anything is queued, if either changes. For registrations, the event's page, signing a caregiver's removal with `CaregiverName` once it has checked again that they may still remove it (its own `CaregiverEditSession`, as for a confirmation), gives the notification to `EventRegistrationRepository.remove`, which removes the registration with the notification in one batch; it copies nothing, as the card reads the event from the catalogue. The patient's own edits, deletions and removals tell nobody. The Prescriptions and Planning tabs mark an edit seen as they do an addition; a deleted prescription or appointment isn't listed, so only the sheet marks its notification.

**Gentle notes**. `NoteRepository` supplies create-only storage for a short note from a circle
member to the patient, independent of section-sharing permissions. `Note` (`model/note`) holds
its text, sender uid and server send time. `newId(patientUid)` creates one stable ID per note on
the sender's phone. `send` queues the write locally, and server rules reject a repeated send to
that same ID as an update. A member must sign `addedBy` with their uid and submit 1 to 300
characters; only the patient may read the note, and client updates and deletes are denied.
`sentAt` is a server timestamp. Firestore TTL on `expiresAt` removes notes after seven days.
A write refused after membership revocation is rolled back and reported to `RejectedWrites`.

`NOTE_SENT` is the notification kind for a note. Its item ID is the note ID, its section is
`null`, and notification authorization requires circle membership rather than `canAddTo`.
`NotifyThePatient.saveThenNotify` supplies the shared save-then-notify contract. The repository
is called by the note sheet (below). `ObserveCircleItems` observes notes through
`NoteRepository.observeNotes` and maps them to `CircleItem.OfNote`. The sheet shows the full
text, or a pending message while the note arrives; its route is `null`.
Only the sheet marks that notification kind seen.

**Sending one** (`GentleNoteSheet.kt`, `GentleNoteViewModel`, one per followed patient, in `ui/overview/caregiver/`): "A note for Alex" offers five ready-made notes (`NotePhrase`, sent in the caregiver's language) or the caregiver's own words, at most 300 characters. Sending returns once the note is saved on the phone, so it also works offline; the sheet closes and the Overview says "Note sent to Alex at 09:12" with "Send another", kept across a rotation and forgotten once the caregiver leaves the Overview. A send that fails keeps the note's ID, so a retry can't make a second note, and "Send another" starts a new one.

**How the sheet reads each card's item** (`ObserveCircleItems`, `domain/notification`). The patient's prescriptions (with the rejected ones, `observePrescriptionsWithRejected`, so a rejected one shows as rejected), symptoms, appointments and notes (`NoteRepository.observeNotes`) are listened to from the start, like the Overview, not once a notification arrives: a caregiver's item reaches the phone with its notification and is still there if the connection drops right after. A note is saved just before its notification, so a note not on the phone is normally one still arriving: `CircleSheetViewModel` makes it `CircleItem.NotePending` and its card says it is on its way. Firestore deletes an expired note and its notification each on its own, up to a day apart, so a note still missing an hour after its notification (`NOTE_ON_ITS_WAY`) counts as gone (`null`), and its card then says the note is no longer available; it changes at that moment while the sheet stays open, and a note arriving later still shows. An event's title, date and place are not the patient's data but the shared catalogue's, so each event a notification names is followed on its own (`EventRepository.observeEvent`): offline, one never read on this phone is `EventLookup.NotOnPhone`, and its card says its details will show once back online, never that it no longer exists; only the server says an event is gone. An item that no longer exists shows as gone. Each kind has its card (design: M3, "Overview · Patient · Care circle · Note and prescription"), (design: M3, "Overview · Patient · Care circle · Event states"); a note's card shows its whole text, as there is no page with every note.

It is read only, except adding where `canAdd` allows it, and editing and deleting appointments, symptoms and prescriptions, or removing event registration confirmations, where `canEditAndDelete` allows it. The profile (`/users/{uid}`) is never shared; the caregiver gets the patient's first name from their own `patients/{patientUid}` link. The rule reads the member doc on every request, so removing the member or turning a permission off stops the next server read and ends open listeners with `PERMISSION_DENIED`. Rules can't reach what is already cached on the caregiver's phone: the screens must stop showing a patient's section as soon as it is no longer shared or the caregiver is removed, and never fall back to the cache for it.

A prescription is one document: the prescribing doctor and the date, stored once, and the list of its medications, each with its own ID, start date and duration. A prescription and its medications are always written together (one form, one use case), so keeping them in one document makes saving, replacing or deleting a prescription a single write. It can't be half saved, and its medications can't be partly known by a device that is offline, mixed when two devices edit at once, or left behind after a deletion. Planning and reminders still work on single medications: the repository reads them out of the prescriptions, so they never deal with a prescription. What is recorded per intake goes in its own collection, not in the prescription: the doses the patient ticks each day are in `takenDoses`.

## Care circle invitations

`JoinCareCircleScreen` offers Back when opened from an existing destination, returning to Whose care
or the caregiver Overview. First-time joining keeps Profile available without a back arrow.
The optional Back and Profile actions share the scrolling header, so both remain reachable in short
windows. Navigation ignores repeated Back taps while leaving the screen.

A patient adds someone to their circle before that person has an account, but member documents are keyed by the member's uid (`/users/{uid}/circle/{memberUid}`), which only exists once they sign in. So **a pending member is an invitation, and a member is someone who accepted one**:

- `/invites/{inviteCode}` holds what the patient decided about the person (first name, family name, relationship, permissions) and the email to send the invitation to. The patient creates it, offline if needed.
- `/users/{patientUid}/circle/{caregiverUid}` is created **only when the caregiver redeems the code**, as a copy of the invite, and the invite is deleted in the same write. `memberUid` keeps meaning the member's uid, so rules can still check `circle/{request.auth.uid}` with a single `get()`.
- `/users/{caregiverUid}/patients/{patientUid}` is the caregiver's own list of the circles they joined, created in the same write.

Keying accepted members by their uid lets each collection's rules check membership with one document lookup.

**What each side sees.** Each user can only read their own profile, so what the other side needs is copied:

| When | What is copied | From → to | Why |
|---|---|---|---|
| Invite created | the patient's first name | profile → `invites/{inviteCode}.ownerFirstName` | The caregiver must know whose circle they are joining, and can't read the patient's profile |
| Code redeemed | name, relationship and permissions | invite → `circle/{caregiverUid}` | The patient keeps seeing the name they typed, like a phone contact |
| Code redeemed | the caregiver's account email | `request.auth.token.email` → `circle/{caregiverUid}.email` | A reliable contact that the rules check, so it can't be faked |
| Code redeemed | `ownerFirstName` | invite → `patients/{patientUid}.patientFirstName` | The caregiver lists their patients without reading their profiles |
| Patient's profile saved | the patient's first name | profile → each caregiver's `patients/{patientUid}.patientFirstName` and each unused invite's `ownerFirstName` | Caregivers see the patient's new name |

**A patient's new first name.** `EditProfileViewModel` saves the profile, then `CareCircleInviteRepository.updateOwnerFirstName` queues one `update` per caregiver in the circle and per unused invite, expired ones included, so a renewed invite has the new name too. It takes them from the phone's cache, which the Overview keeps up to date, so saving never waits for the network. Firestore sends queued writes in order, offline ones included, so the server has the new profile by the time the rules compare each copy with it: they accept only `patientFirstName` (or `ownerFirstName`) and only the profile's current first name. The writes are separate, not a batch: one that is refused, such as an invite used meanwhile, is logged and leaves the profile and the other copies alone. Every save sends the name, changed or not, so saving the profile again repairs a copy that is out of date. On the caregiver's phone, "Whose care?", the reminders and `CaregiverModeViewModel` (the patient whose care is open) follow the link. The name the patient gave a caregiver, and the names entries are signed with, don't change.

There are two emails: `invites/{inviteCode}.email` is where the patient sends the invitation (typed, optional, editable while pending), and `circle/{memberUid}.email` is the caregiver's Google account email, set when they join and read-only for the patient. Before joining there is no account to read it from, and after joining the account email is the one to trust. The caregiver's join screen tells them that the patient will see their email.

**Invite codes.** The code is the document ID: 10 characters from an alphabet without 0, O, 1, I and L (they are read aloud and typed), generated on the phone with `SecureRandom`, and shown as `ABCDE-FGHJK`. Anyone signed in may `get` an invite by its code while it is valid; once it has expired, only the patient can, so they can still renew or cancel it. This means that while an invite is pending, anyone holding the code can read its details. Only the patient may `list` their invites, so codes can't be enumerated. A code is valid for 7 days from the **server** `createdAt`. Redeeming deletes the invite, so a code works once, and a removed caregiver can't rejoin with their old one. Invalid, used and expired codes look the same to a caregiver: the app shows one error, and Firestore refuses to read all three (a used invite is deleted, an expired one is readable only by the patient). Joining requires a profile with role `CAREGIVER`.

**The invite code screen and sending the code.** It shows the invite code until the person uses it. There is no server to send email, so the invite code screen hands the invitation to the patient's own apps: "Send by email" opens their email app (`ACTION_SENDTO`) with the code and the steps to join, "Share" opens the share sheet, and "Copy" copies the code. While the invite only exists on the phone (`isSynced` false), the screen says the code works once the invitation has synced (not that the phone is offline: waiting for the server also happens online). A used invite is deleted, so it looks like a cancelled one; the screen tells them apart with the circle's members: someone whose `inviteCode` is this code has joined.

**Redeeming is the one write that needs the network.** Only the server knows whether a code is valid, unused and unexpired, and a local "you joined" that the server later rejects would show someone's data and then take it away. So redeeming is one `runTransaction`, not a batch: a batch is applied to the local cache first, so a dropped connection could show the circle and then take it away. A transaction needs the network and is never queued offline: if it fails, nothing is written to the phone's local storage, and the join screen says why (no connection, or the code can't be used). It reads the invite and the caregiver's `circle/{caregiverUid}` doc (to detect an existing member), then creates the `circle/{caregiverUid}` and `patients/{patientUid}` docs and deletes the invite. The rules check the invite as it was before the transaction (`get`) and the new docs after it (`existsAfter`). Everything else (creating, editing or cancelling an invite, editing or removing a member) works offline. An invite created offline only exists on the patient's phone until it syncs, so the app says the code will work once the phone reconnects (`hasPendingWrites()`).

**Removing a member** is one batch written by the patient: it deletes `circle/{memberUid}` and the caregiver's `patients/{patientUid}` doc, so no stale link is left behind (the invite was already deleted when they joined). Besides their first name in that doc, this is the only write a patient makes into another user's data, allowed because a patient must always be able to take themselves off a caregiver's list: the rules let a patient delete exactly the `patients/{patientUid}` doc about themselves, nothing else. A caregiver leaves a circle the same way: one batch deleting their `circle/{caregiverUid}` doc in the patient's circle and their own `patients/{patientUid}` doc. Cancelling a pending invite deletes it; renewing an expired one creates a new invite with the same details and deletes the old one.

**Inviting the same person twice**. The add form compares the typed email with the circle's members (their account email) and pending invitations, trimmed and ignoring case, using the same listeners as the rest of the app, so it works from the cache when offline. A match refuses the invitation, and the form never writes for it: for an invitation, pending or expired, it links to the invite code screen, which shows the access already given and renews an expired code. Among several matching invitations (made before this check existed), it picks the newest. An invitation that expires while the form is open is shown as expired at once, as on the circle's list. People without an email are never matched. The patient's own account email is refused as well: a patient account can't join a circle, so that invitation could never be used. This check is on the phone only: invite codes are random, so the rules can't cheaply detect a duplicate.

Known limitations:
- Revoking access while the patient is offline only takes effect once their phone syncs.
- The duplicate check can miss someone: two phones can invite the same email at once, and nothing is checked if the circle can't be read, since not being able to check must not stop an invitation. Sending waits for the circle's first read, from the cache when offline, for 3 seconds at most: a slower read sends without the check. A read error stops the check of that list until the form is reopened: Firestore reconnects by itself after a network drop, so only rare errors, such as a permission error, do this. The result is an extra invitation, which the patient can cancel. If the person uses it with the account they already joined with, `AlreadyMember` refuses it; with another Google account, they join as a second member, whom the patient can remove.
- A patient's new first name only reaches the caregivers and invites their phone knows about: someone who joined but isn't on the patient's phone yet (e.g. while it was offline) keeps the old name until the patient saves their profile again.
- The patient can learn a caregiver's reminder choices for them, which they can't read: the rules check the document as it would be after the write, so an update of the first name that also sends a reminder choice is accepted only when it equals the stored one. The rules can't tell a field sent unchanged from one left out, so this is accepted: it is only the caregiver's reminder setting about that patient.
- Someone with a patient account can't join a circle; they would need to sign in with another Google account.
- An expired invite stays in the patient's list until they cancel or renew it, since there is no server code to clean it up.
- A refused write on an invite puts its code in the phone's log: the Firestore SDK logs the document's path (`invites/<code>`), and no public API silences it. It is accepted because the line stays on the phone, and the code it names almost never works: a refused creation never existed, and a used or cancelled invite is deleted. The exceptions are a refused edit or cancellation of a pending invite, which only happen if the rules refuse what a released app sends. So **a change to the invite rules, or to `detailKeys()` / `isValidCareCircleMemberDetails()` that members share, must keep accepting the edits and cancellations that released apps send**: rules apply to every user at once, while the app updates later.
- A removal that a caregiver's device already saw shows as "checking access" (`CareAccess.Unconfirmed`), not `Denied`, until the server confirms it: the Firestore cache can't tell a deleted member document from one it never fetched. No patient data is shown meanwhile.

## Caregiver edit sessions

Caregiver edits use a shared `CaregiverEditSession` with live access from `ObserveCareSection`.
The prescription, appointment and symptom forms discard drafts when permission is lost and load
the saved record again on regrant. Symptom deletion and event registration also discard pending
actions when their grants change. The symptom editor distinguishes unavailable edit access from a missing record.
The caregiver symptom and appointment add forms use the same live access and session guard for `canAdd`.
Rechecks and permission loss clear their drafts and stop symptom dictation; regrant starts empty forms. Access is checked
again after the caregiver name is read, before the repository write begins.
A stale mutation cannot report a result in a later session.
Writes already queued offline are still subject to Firestore rules when they sync.

## External hospital search

`model/hospital/HospitalRepository` accepts explicitly submitted search text and returns
`HospitalSearchResult`: a list of hospitals (possibly empty), or a typed network, service,
rate-limit or invalid-response error. Field ViewModels inject this interface; screens never
access HTTP. The configured provider selects `HospitalRepositoryProxy`. The legacy
`HospitalRepositoryNominatim` uses platform `HttpURLConnection` on the IO dispatcher and Android JSON parsing. `FakeHospitalRepository` in
`app/src/test/.../model/hospital` supplies configurable outcomes and records submitted queries.
Hospital identities use OSM object type and ID rather than provider-specific place IDs.

`HospitalRepositoryProvider` follows the providers' replaceable `@Volatile repository` convention.
Deployment wiring can call `configure(searchEndpoint)` before creating field ViewModels to install
one shared `HospitalRepositoryProxy`, preserving its cache and retry gate across consumers. There is no public
service URL or placeholder URL by default: until configured, blank searches return an empty success
and other searches return the existing service error without HTTP. Tests replace `repository` with
`FakeHospitalRepository` and restore the original in `@After`. Configuring the provider does not
implement or deploy the required proxy.

The [official Nominatim usage policy](https://operations.osmfoundation.org/policies/nominatim/)
prohibits autocomplete. `HospitalField` uses an explicit Search button, with no
keystroke, background, periodic or automatic nearest-hospital requests. Only public hospital
names and locations may be submitted; never include patient details or confidential data.
Every results view must display `© OpenStreetMap contributors`, linked to
[the copyright and ODbL information](https://www.openstreetmap.org/copyright), including cached
results. The repository exposes attribution constants for consumers.

The legacy `HospitalRepositoryNominatim` implementation, no longer selected by the provider,
identifies itself as `Oncompanion/1.0` with the project URL, sets
10-second connection/read timeouts, disables redirects and automatic retries, and bounds
response size. All repository instances share a process-wide mutex with a conservative
one-second gap after a request completes (including failures). Each instance caches the last
50 successful distinct queries, including empty results, for its lifetime. Failures are not
cached and cancellation propagates. Cache misses require connectivity; this is not a Firestore
store and does not change essential offline features.

**Proxy requirement:** the public service's maximum of one request per second applies
to aggregate traffic across all app users, not each device. A local throttle cannot enforce
that limit. The constructor therefore requires an HTTPS search endpoint instead of defaulting
to the public service. The configured
proxy enforces the aggregate limit, caches requests and can switch its upstream provider
without an app update. Profile search uses that proxy, described in
[Shared hospital search proxy](#shared-hospital-search-proxy).

## Shared hospital search proxy

`functions/` implements the hospital-only JSON v2 endpoint using TypeScript and second-generation
Firebase Functions. The HTTP adapter validates the existing Android request contract, verifies
Firebase Authentication and App Check, and calls a provider-independent `HospitalSearchService`.
The service depends on a shared-store interface and an upstream-client interface; the Firestore
adapter implements caching and global coordination, and `NominatimClient` owns the fixed upstream.
Before global acquisition, a transaction
enforces ten initial shared-cache misses per rolling hour and fifty per rolling day per user.
`hospitalSearchQuota/{HMAC-SHA256}` retains bounded miss timestamps with one-day TTL using a
server-only Secret Manager key; raw UIDs never enter search storage. Cache expiry also has a
deployable TTL policy; logical expiry remains enforced.
The Account, Appointments and overview diagrams identify the deployed backend. The
repository-to-proxy path is enabled for debug and release Profile searches through one shared URL
in the main string resources. Release uses Play Integrity; if attestation is unavailable or rejected
(for example, without Google Play services or on a device that fails integrity), Search reports its
existing error and manual entry remains usable. Verification evidence and outstanding checks live in
[LIVE_VERIFICATION.md](../functions/LIVE_VERIFICATION.md).

`hospitalSearchCache/{sha256}` stores only projected hospital results and a seven-day expiry;
`hospitalSearchControl/nominatim` holds the exclusive owner or server-timestamp cooldown. Both
collections remain inaccessible to mobile clients under the existing default-deny rules. They
contain no user IDs or raw search queries. They are backend stores, independent of Android's
in-memory repository cache and Firestore's offline SDK cache.

A transaction admits only one upstream owner, with no automatic lock expiry. After completion,
a server timestamp starts a minimum one-second cooldown, measured using Firestore read timestamps.
Idempotent release retries recover transient storage failures without sending HTTP again.
A crashed owner or persistent release failure blocks further misses until safe operator recovery.
This deliberately trades
availability for compliance under paused instances and overlapping revisions. See the
[backend runbook](../functions/README.md) for the guarantee, recovery procedure, tests and setup.

`HospitalRepositoryProxy` adapts `HospitalProxyClient` to the existing `HospitalRepository`
contract. It shares the last 50 trimmed successful queries (including empty results), deduplicates
OSM identities, coalesces identical concurrent searches and returns cached public results offline.
Uncached requests use only the authenticated proxy, with no direct-provider fallback. Typed client
network/timeout, invalid-response and rate-limit failures map to the matching existing repository
errors; authentication, App Check, configuration and other server failures map to SERVICE and the
existing manual-entry feedback. Unexpected recoverable transport exceptions become UNAVAILABLE,
then SERVICE, without retaining exception details or triggering a retry. Cancellation is checked
before this fallback and still propagates; JVM errors are not converted into service failures.
HTTP/JSON/token handling remains entirely in the client.

A monotonic retry gate blocks all uncached queries in the shared adapter for the full parsed
Retry-After delay; cache hits remain available. No timer sends another request. BeyondLimit retains
the block for that adapter's lifetime instead of shortening the provider wait. Configure the provider
once before creating field ViewModels; endpoint changes/disable require recreating existing consumers.
The prior local HTTP repository remains legacy code for its tests, not an integrated search path.

`MainActivity` passes the shared `hospital_proxy_endpoint` resource to
`HospitalRepositoryProvider.configureAtStartup` before creating fields. An installed adapter is
reused across activity recreation, keeping its cache and retry gate. Both builds inherit the deployed
HTTPS endpoint from main resources; release uses Play Integrity and debug uses private debug enrollment.
Debug requires a dedicated signed-in test account and separately authorized App Check enrollment
before live verification. `FirebaseHospitalProxyTokens` obtains Auth/App Check tokens lazily.
Profile Search is enabled only for an installed proxy adapter. The existing
HospitalFieldViewModel owns explicit Search actions and stale-result cancellation, while edits,
selection, saving and leaving Profile clear obsolete feedback. Rate-limited searches show a distinct
wait/manual-entry message; errors and empty results announce updates through a polite live region.
No countdown, automatic retry or queue is introduced. Calls join `SessionAccess.operation`.
See [Android proxy setup](hospital-proxy-client.md) for registration and the opt-in configuration API.
The backend CI job runs type, format, unit and demo Firestore tests. The Android integration
uses the existing HTTP contract. The deployed service has a scoped platform request-log
exclusion; application logs remain sanitized.
See the backend runbook and verification record for the remaining live/token/monitoring checks.
Deployment is manual; no automatic Functions deployment workflow is included.

## Reusable hospital field

`ui/common/HospitalField` is an outlined free-text location field with an explicit Search button.
The form owns its text and structured selection. `onValueChange(String)` supports unrestricted
manual entry. Selecting a result sends its name through `onValueChange`, then the complete existing
`Hospital` through `onHospitalSelected(Hospital?)`. Manual edits send `null` before the text callback
so the parent clears any previous structured selection, including for empty or unmatched text.
Parents also clear their selection when changing text externally and decide which hospital details
to persist. Search outcomes never replace text or emit a selection. `HospitalFieldContent` renders
idle, loading, results, empty and error states without a service. `HospitalFieldViewModel` exposes one state flow and
receives a `HospitalRepository`, defaulting to `HospitalRepositoryProvider.repository`. Tests can
still inject a fake directly. Each field needs its own lifecycle-scoped ViewModel, which retains the
repository captured at construction so later provider replacements do not discard its cache. It never
checks connectivity before searching, so repository cache hits remain available offline. Cache misses report a short error while manual entry stays usable.

Editing, external text changes, disabling or removing the field cancels obsolete requests and
clears feedback. A generation check discards late responses. Successful lookups show linked
OpenStreetMap attribution, including empty and cached results. The field has no screen-specific
navigation, patient data or persistence. Profile supplies the stateful HospitalField through a composable slot in its stateless form;
The appointment form uses manual location entry. Search uses the configured, aggregate-rate-limited proxy.

The Account and Appointments diagrams show the reusable HospitalField (with its
HospitalFieldViewModel) → HospitalRepositoryProxy path; the overview shows it from the profile. Edit Profile's search ViewModel connection is implemented behind provider configuration;
The appointment form has no hospital-search connection.

## Optional profile hospital

`UserProfile.hospital` is nullable text, limited to `MAX_HOSPITAL_LENGTH = 100`. Firestore's
`hospital` field is optional: missing, null and empty strings are accepted, with non-string and
oversized values denied by `isValidProfile`. Repository validation uses the same model limit.
Missing fields deserialize to null. As with family name and cancer type, new and updated profiles
write a null field when no hospital is supplied. Edit Profile trims text and saves blank input as
null; updating uses `update()` and retains role, creation time and unrelated document fields.

Profile displays only a nonblank saved hospital. Patient Edit Profile drafts initialize from the
saved hospital, track hospital edits separately from incoming snapshots, and allow adding, editing
or clearing it. Empty hospital text never makes Save unavailable. Input is bounded by the shared
model limit like the existing fields. Caregivers gain no hospital editor.

Edit Profile reuses `HospitalField` with its existing HospitalFieldViewModel; the shared field owns
search state and lifecycle cancellation. The stateless form accepts a field slot and defaults to manual entry. `HospitalRepositoryProvider.isConfigured` enables Search only for the proxy
adapter. With no configured endpoint, Search remains visible and disabled and manual text stays
editable. Content defaults remain manual-only for standalone callers/tests. `MainActivity` calls `configureAtStartup` with the shared proxy endpoint resource before field ViewModels are built. Profile retains its existing validation, persistence and navigation.

The Account, Appointments and overview diagrams identify the proxy adapter/client path. Profile search depends on provider configuration; appointment location is manual text.

## Appointment form

Planning's Add action opens `AppointmentFormScreen` on the selected day. The Screen collects one
`AppointmentFormUiState` and delegates to stateless `AppointmentFormContent`. Title and explicit
time are required; date is prefilled. Type, optional location and notes are recorded without
interpreting treatment. The form reuses shared date/Save components and keyboard handling.

Location is an ordinary optional text field. The form makes no hospital requests. Blank location
is saved as null; entered text is trimmed and respects the existing 200-character limit. The
form does not use the reusable `HospitalField`, so it has no hospital-search dependency.

AppointmentFormViewModel takes appointment/auth repositories from their providers by default;
tests can still inject fakes directly. PlanningViewModel follows the same provider convention,
uses system clock/zone defaults and always observes a non-null authentication repository.
AppNavHost passes only saved state, the initial date or a clock, never repositories. The clock
defaults to the system one; tests pass a fixed one (`PlannedDay.clock` in Robolectric tests,
`noonOn(day)` in connected ones) so Overview, Planning, the event page and the appointment form
agree on "now".

A local save returns a saved-day result to the existing Planning entry, selects that day (including
another week), consumes the result and removes the form. The live appointment source supplies the
row; no duplicate Planning write is made. Cancel preserves the original calendar selection.
Immediate failures retain the draft; completion means enqueue, not server acknowledgement.

Local times are resolved in the display zone: spring gaps require correction, autumn repeated
times require an offset choice. Account changes clear private input and suppress stale completion.
Drafts survive rotation via their ViewModel, but process-death restoration is not implemented.

The same form edits an appointment when given its ID. It first reads the signed-in owner's cached
appointment, then fills every field, including the original repeated-hour offset and time precision.
Untouched drafts follow saved changes; edited drafts survive later snapshots and read retries.
Unavailable appointments cannot be saved. Account changes clear private input and cancel old reads;
stale saves cannot navigate. Save updates the existing ID and retains creation metadata, without
waiting for server acknowledgement. Unchanged times preserve the exact original instant.

Editing returns to the existing detail destination; its observation refreshes it. Back then returns
to the originating screen/day. Only creation sends the saved-day result to Planning. Detail uses
shared `DetailWithActions` and `DetailActions`: supported actions stay visible in normal windows
and scroll after the content in compact windows. Edit mode reuses the form's keyboard handling.

### Appointment reminder integration

`domain/reminder/ReconcileAppointmentReminders` combines the signed-in patient's profile and appointment snapshots with `ReminderScheduler` and `AppointmentReminderPlans`. `MainActivity` installs the adapters and owns `RemindersViewModel`, which collects this coordinator and the medication one across rotation and refreshes them on resume. Account changes cancel the old observation; each scheduling batch rechecks the current uid inside `SessionAccess.immediate`.

The saved reminder choice determines the offset: None, 15 minutes, one hour (including legacy defaults), three hours or one day. Offsets are elapsed durations; display text uses the phone's locale and zone. Past appointments get no alarm, and an elapsed reminder time for a future appointment schedules immediately. Caregiver changes arrive through the same patient repository. Notes/attribution changes do not reschedule. Before due time, title/location changes replace content; once due, unchanged timing never triggers another immediate alarm. Appointment-time or reminder-choice changes constitute a new timing. None/deletion cancels only that appointment. Read failures never stand for an empty/deleted list.

`AppointmentReminderPlansPreferences` stores accepted scheduling receipts per account/item: the original due instant and SHA-256 timing/content identifiers, without title, location, notes or credentials. Reads and checked synchronous commits join the session fence; malformed JSON or due instants reset only the affected account's receipts with a checked commit, allowing its current appointments to rebuild them. That exceptional reset may replay eligible immediate reminders; failed resets and closed sessions still fail closed. Its provider preserves injected fakes. Receipts survive normal collector/process recreation; blocked schedules are not recorded as accepted and can be retried by recollection. A failed observation stops following appointment updates until the caller recollects (or an account change starts a new patient observation). Notification display time zones are resolved at formatting time so a long-lived coordinator follows phone zone changes.

Receipts acknowledge **scheduling**, not notification display. Preferences, AlarmManager and notification posting are not atomic: process death between a device-service action and its receipt/consumed-marker commit has no exactly-once guarantee. Reboot recovery and account cleanup use the same durable scheduling and delivery identities. Resume deliberately recollects the account/profile/appointment observations to retry failed reads and blocked notification access as well as repair exact-alarm loss. Even when access did not change, accepted but unconsumed plans are replaced by the same key, repairing alarms removed when exact-alarm access was revoked. A consumed marker prevents replay after normal reopening; permission-blocked delivery is not consumed. Sign-out cancels the account's alarms and clears its scheduling receipts through `ReminderCleanup`; a reboot recovery job restores cached choices; the persisted cleanup/account/version checks still protect the receiver. The Activity-owned ViewModel registers pending tap memory with SignOut; cleanup clears it and pauses scheduling. Notification content intents carry only the owner/item URI. Fresh cold and warm taps wait for sign-in and a patient profile, discard another account's request, and recheck the live account/session gate before one-shot navigation. Intents relaunched from Android history are ignored so Recents cannot replay an old notification tap. The existing detail screen handles missing/deleted appointments. Back returns to the prior app destination. The existing detail screen owns record display and editing.

### Appointment reminder choices

Appointments store one shared `reminder` enum name: `NONE`, `FIFTEEN_MINUTES`, `ONE_HOUR`,
`THREE_HOURS`, or `ONE_DAY`. Missing legacy fields read as `ONE_HOUR`. Unknown choices (including
ones introduced by a newer app) and explicit non-string or null values read as `NONE`: the
appointment remains visible without enabling an unintended reminder. Other malformed appointment
fields still follow the existing document validation. Patient and authorized caregiver writes use
the same strict schema and existing permissions. Ordinary form edits preserve the
stored choice. This data layer does not schedule or deliver notifications; form controls and
notification delivery are described under "Appointment reminder controls" and "Appointment reminder integration".

Clients writing `reminder` require Firestore rules whose appointment field allowlist accepts it.

### Appointment reminder controls

The shared Add/Edit form exposes `AppointmentFormUiState.reminder`, defaulting to `ONE_HOUR`.
The read-only **Remind me** field opens a single-choice `LakeDialog`; selecting an option changes
only the draft, while Cancel, Back and outside dismissal keep the previous choice. The dialog
scrolls on short windows. Its open state uses `rememberSaveable`; the chosen draft stays in the
ViewModel across activity recreation. Loaded appointments prefill the choice, and a reminder-only
edit counts as a dirty draft so later snapshots cannot replace it. Account changes reset it with
the rest of the private draft.

Detail displays the saved value after date/time and before location, including **No reminder**.
The same form and wording apply to patients and authorized caregivers. Saving records the choice
locally, including offline; it never asks for Android notification permission or claims delivery.
Scheduling is described under "Appointment reminder integration", and permission handling under
"Reminders (device foundation)".

Approved implementation reference: [reminder-choice proposal](https://www.figma.com/design/LoQ2CmgkxNQhODegJmo7wd/OnCompanion?node-id=1818-5693).

## Appointment details

`AppointmentDetailScreen` collects one `AppointmentDetailUiState`; its stateless Content follows
Figma's entry-detail layout using the recorded type, title, start date/time and optional location
and notes. No end time or reminder is inferred. `AppointmentDetailViewModel` reads the appointment
repository directly for the owner and through `ObserveCareSection` for a caregiver. It cancels old observations and clears private content on account changes.
An unavailable cached snapshot does not confirm server-side deletion; read errors offer retry.
Retry also restarts authentication observation after an auth failure. Both entry points share
the shared entry-scoped navigation guard. Dates and times use the shared format preferences, app locale and phone display zone.
Planning appointment rows and the appointment in Overview's "Next up" open the same detail destination.
Overview preserves the source appointment ID rather than deriving it from display text. Back pops
the destination to its origin, retaining Planning's selected day and saved agenda scroll position.
Medication rows open MedicationDetailScreen, then the containing prescription through View prescription. Unsupported Planning rows do not expose a clickable action. Edit opens the shared form; Delete asks for confirmation.

### Appointment edit recovery

The edit form offers Retry only for a failed load. An unavailable appointment keeps its
message and Back without Retry. When authentication is lost, the resumed form opens sign-in
and clears active and saved navigation stacks, matching Join and Whose care. A covered form
waits until it resumes before redirecting.

Appointment deletion reuses `DeleteState`, `DeleteConfirmation`, `DeleteConfirmationDialog`
and the shared adaptive detail actions. Cancel changes nothing. Confirmation queues repository deletion
for the displayed owner, stops the detail listener to avoid an unavailable-state flash, and returns to
its originating screen. Immediate failure retains the detail/dialog with retry and resumes its listener.
Account/session guards suppress stale success and failure. Completion is delivered on resume only while
this detail is current; Planning keeps its selected day and both calendars update through observations.
A successful enqueue, also offline, does not confirm server acceptance; a later rejection is reported
to the user by the app-wide snackbar (see "Rejected writes" under Offline mode).

## Appointment storage

Appointments are stored under `/users/{uid}/appointments/{id}` and observed through Firestore's local cache. `scheduledAt` represents an actual instant rather than a calendar-only date; callers must cancel or replace patient-specific observations when the account changes.

`AppointmentRepository.updateAppointment` updates editable fields on an existing document without
changing its ID or stored `createdAt`. It uses Firestore `update`, never an upsert: a missing document
is not recreated. Writes are queued locally, including offline, without waiting for server acknowledgement.
A later server rejection rolls back local changes and is reported to `RejectedWrites`.
Updates by the owner or a caregiver with `canEditAndDelete` for `PLANNING` validate the resulting
document and preserve creation metadata. `deleteAppointment` queues deletion for either authorized
caller, also offline. Repeated deletion is harmless. Both operations flow through existing
list/detail observations, with no second Planning write. Detail, editing and confirmed deletion are built.

## Prescription scan

Capture failures replace the camera framing hint with a shared `LakeBanner` above the shutter.
The ViewModel clears the error when another capture starts or the camera becomes unavailable.
Camera loss also invalidates late capture failures; restarting for rotation preserves feedback.
The banner participates in layout and announces its message politely, so it cannot intercept the
shutter in portrait or landscape.

The scan screen (`ui/prescription/scan/`) uses the camera through CameraX. The camera stays in the UI layer, behind a small `ScanCamera` interface so the screen can be tested with a fake: its preview has to be drawn inside the screen, so it can't sit behind a device service like `TextRecognizer`. Only its result, the photo file, leaves the screen. Each scan screen gets its camera from `ScanCameraProvider`, so tests can also give a fake one through the app's navigation.

Before the upright tip or camera permission, `ScanNoticeContent` explains the app's limits and asks
for acknowledgment. `ScanViewModel` keeps this gate across rotation. `ScanNoticeSettings` stores
acknowledgment on the phone per signed-in account, using `SessionAccess.immediate` and checking the
captured account against current authentication. A failed write keeps the notice visible with Retry;
Back leaves without accepting. The same scan route serves patients and caregivers. MainActivity
registers `ScanNoticeSettingsProvider` with `SignOut`: cleanup clears all acknowledgment entries
synchronously, so the notice shows again after signing out, even for the same account. This is
independent of the upright tip's preference. No camera permission, preview or camera styling is
created behind the notice. The localized limits are kept in one body resource.

Before the camera is asked for or opened, the scan shows a tip to hold the phone upright, since a prescription photographed sideways is read less well and its lines can come out in the wrong order. Its "Don't show this again" is kept on the phone, not in the account, but for each user: `ScanTipSettings` (`model/medication/scan/`) keeps it in the app's `SharedPreferences` under the signed-in user's uid, so one user hiding it doesn't hide it for another on the same phone, and `ScanViewModel` reads it when the screen opens and writes it when the tip is closed with the box ticked. Android's permission dialog and the camera wait until the tip is closed, so the two dialogs never show at once.

Under its top bar, the camera and the photo show where the person is in the scan, "Photo · Check · Review" (`ScanSteps`): the camera is Photo, the photo to check and a photo nothing could be read on are Check, and the photo being read is Review, which leads to the form. `ScanUiState.step` gives the step from the screen's state, and none while the camera is refused, unavailable or being asked for. Screen readers hear the steps as one sentence, "Step 2 of 3: Check". On a short screen (`isCompactHeight`, a phone held sideways), the steps stand one under the other in a column at the start, beside the camera or the photo, so the photo keeps its whole height.

The photo of a prescription is a medical document, so it is never uploaded and never kept: `ScanPhotoStore` (`model/medication/scan/`) writes it to a `scans/` folder of the app's private cache, which is never backed up. There is at most one photo at a time. It is first shown on the same screen for the user to check (Retake deletes it and shows the camera again), and it is deleted when the scan screen is closed or destroyed, including when the screen is left while the photo is still being written. Photos left behind by an interrupted scan (e.g. the app was killed) are deleted the next time the scan screen opens. "Use this photo" reads it with `DraftPrescriptionFromScan`. When a prescription is read, the form opens with it in place of the scan screen, as for manual entry: screens only pass text routes to each other, so `ScanHandoffViewModel`, shared by the prescriptions screens, holds the scanned prescription in memory and owns the photo from then on. The photo is deleted when the form is saved or closed, or when the user leaves the prescriptions screens, with the handoff responsible for disposal. When no prescription can be read, the screen says why ("Couldn't read" when there is no text, "Not a prescription" when there is text but no medication) and the photo stays until the user retakes it or enters the prescription manually. Closing the scan screen while it is read deletes it too.

The text on the photo is read by a `TextRecognizer` (`model/medication/scan/`), a device service behind an interface like the repositories, with its `TextRecognizerProvider` and a `FakeTextRecognizer` for tests. Its implementation, `MlKitTextRecognizer`, uses ML Kit's Latin text recognition (French, German and English) with the model bundled in the app, so it works offline from the first scan. The photo and its text never leave the phone; ML Kit only sends usage metrics to Google. It returns a `RecognizedText`: plain Kotlin lines, each with its text, its box on the upright photo and ML Kit's confidence, so the prescription parser can be tested without Android or ML Kit. ML Kit doesn't know what a prescription is: it only reads lines, in no guaranteed order, and turning them into a doctor, a date and medications is the parser's job. The photo is read at full size (up to 4096 px), because scaling a page down makes ML Kit misread small print. The recognizer never deletes the photo; whoever owns it does.

Reading a prescription from those lines is plain Kotlin in `model/medication/scan/` (it uses no repository, so it isn't a domain use case), in steps that are tested on their own with what ML Kit read on phone photos of eleven fictional prescriptions (`src/test/resources/scan/`):
1. `readingOrder` puts the lines back in reading order: ML Kit returns them in no guaranteed order and splits a table row into cells. Each line joins the row of its left neighbor at about the same height, which follows a slightly tilted photo.
2. `cleanedOcr` undoes the mistakes ML Kit predictably makes (O for 0 inside a number, a bar for 1 before a dose form, spaces inside a date) without touching words; `comparable` gives the lowercase, accent-free form text is matched in.
3. `PrescriptionLexicon` holds the French, German and English words and patterns: dates read day first (05/11/2026 is 5 November), birth-date clues, doctor titles, strengths, dose quantities, frequencies (with abbreviations like "bid" or "x 2/j"), durations, headings, labels, contact details and the dates of something later (validity, next check-up), which are never the prescription's. Durations, cycles ("tous les 21 jours") and the check for a duration left unread share one list of day, week and month words. A new format means a new word there, not new logic.
4. `classify` says what each line is: the prescribing doctor, another doctor, the patient, the date, a medication, its dosing, a heading, a label or noise. A label ("PATIENT", "Médecin traitant") applies to the lines just below it in its column, so the family doctor isn't taken for the prescriber and the birth date isn't taken for the prescription's. Unsure lines touching the photo's edge are scraps of other sheets in the background. Doctor and patient lines are recognized before contact details, since they often end with an address.
5. `readPrescription` (`domain/medication/scan/`) builds the `PrescriptionDraft` and the set of details to check (`ScannedPrescription`). Each medication starts at a name with its strength, or at an item of a list with a short name before its dosing ("- Movicol sachets : 1 sachet par jour", its name to check), and takes the dosing below it or beside it in a table row; a note or footnote in the list ends it. Name, dosage and frequency are kept as written and never guessed; the one deduction is a Swiss scheme with the same dose each time and a form on the line ("1-0-0" and "comprimés" is "1 comprimé"), which is to check. A box's size ("30 comprimés") and renewals aren't how to take it, and a combination keeps all its strengths in its name. Every medication starts on the prescription's date. Weeks and months are counted as 7 and 30 days. A detail is to check when ML Kit was unsure of its line (below 0.8), when it is missing, converted, a maximum or cut to fit, when the doctor or the date is missing, duplicated or improbable, or when ML Kit seems to have split a name ("Métoclopram ide"). No medication read means nothing to review: the patient enters the prescription by hand. A prescription holds 20 medications at most: those read beyond are counted (`leftOut`) so the review can tell the patient, never dropped silently.

The rule the tests hold it to, on the sheets: **every detail is right or to check**. `ScanAccuracyTest` also counts, sheet by sheet, the details read right, flagged, wrong without a flag and missed, and fails if the score gets worse. The eleven fixtures include sheets used to tune the parser. Accuracy on those fixtures is regression evidence; an independent batch is needed to measure generalization. A wrong detail that isn't flagged is the one the patient would trust. The sheets read right have nothing to check, so flagging everything doesn't pass either, and shuffled lines, unsure readings and digits read as letters must keep the rule.

The patient reviews the draft in the prescription form, which starts from the `ScannedPrescription` the handoff holds. Each detail to check is a field in its Check state (`LakeTextField`'s `isCheck`): a dawn box with a secondary border, with why below it ("it may not be what's on the paper", or "not found on the scan"), and an icon so it doesn't rely on the color alone. Red stays for what blocks Save, and a detail to check doesn't, since the patient may find it right. A detail is no longer to check once the patient edits it; a removed medication takes its details with it. The form view model only keeps this set beside the draft: nothing about the scan is saved with the prescription.

## Medication details

Planning passes the prescription and medication IDs to `MedicationDetailViewModel`. It observes
one prescription through `ObserveCareSection(PRESCRIPTIONS)` and selects that medication by ID,
so cached reads, edits, deletion and access changes all use the existing repository boundary.
Rejected prescriptions and missing medications are unavailable; a cache miss never claims a
server-confirmed deletion. A read error hides stale content and offers Retry. Pending prescriptions
keep their attribution and explicit confirmation state; the patient sees their circle member's
current name, while a caregiver sees the stored name.

The read-only page follows the prescription detail: the lake top bar on the stone page, and the
same medication card (`MedicationCard`), with a last row for the prescription it is on (its
prescriber and date, then who added it). The card's chip says where the medication is today, or
"Not confirmed" while the patient hasn't confirmed its prescription. It shows recorded fields only,
with no inferred intake times or unsaved Notes field. View prescription, alone in the dock, pushes
the prescription detail, and Back pops to the medication and then the original Planning day and
scroll position.

## Prescription list groups

`PrescriptionsUiState` groups the list from each medication's recorded start date and duration
(`MedicationStatus`, `ui/prescription`), counting the start day: 5 days from 29 September end on
3 October. After the prescriptions waiting for the patient, **Active** holds every prescription that
is not completed, with no cutoff ahead: one whose medications all start later is Active too, and a
medication without a duration keeps its prescription Active until it is edited. **Completed** holds
those whose medications have all ended. The groups describe the recorded dates, not whether doses
were taken. The list regroups with each change the repository sends, so an edited duration moves a
prescription at once, and while it is shown the ViewModel moves the date forward at midnight
(`followToday`).

## Medication reminders

`domain/reminder/ReconcileMedicationReminders` follows the signed-in account's medications
(`observeMedications`: confirmed prescriptions only, so a caregiver's waits for the patient)
and schedules one reminder per reminder time with the `ReminderScheduler`, every day from the start
date to the end of the duration. Each alarm rings once, so only the next 3 days are scheduled:
collecting `observe()` again, when the app opens, or the daily renewal job (see
[Android reboot integration](#android-reboot-integration)) adds the following days. A time already passed is
never caught up, and a time rings where the patient is (the phone's time zone). The notification
says the medication's name, dosage and frequency as recorded. While the patient turns medication
reminders off in their notification preferences, no reminder is wanted, so the scheduled ones are
cancelled.

`MedicationReminderPlans` keeps, per account and on the phone only, each scheduled reminder's time
and a hash of its text (never the medication's name). After a change, an unchanged reminder isn't
scheduled again, a removed one is cancelled, and one that already rang keeps its notification.
Unreadable entries are forgotten: scheduling again replaces the alarm with the same key.

`RemindersViewModel` collects appointments, medications and events independently, so a failure
of one never stops the other categories. On each resume it collects again with `repairUndelivered`: every reminder
still to come is scheduled again, as Android removes the app's alarms when it loses the exact alarm
access and the plans can't tell. A reminder's ID starts with its prescription's
(`rx/med@2030-01-01T18:00`), so a tap opens that prescription's detail, after the same account
and patient checks as an appointment reminder (`ReminderTarget`). Sign-out cleanup cancels the account's alarms and clears its receipts, and cache-only reboot recovery rebuilds eligible alarms.
The same cache-only pass runs once a day, so the medication reminders keep ringing for a whole
prescription while the app stays closed. A renewal schedules only times still to come, and keeps
one alarm per reminder key.

## Device settings

Profile opens the Settings nested graph and Back returns to the same Profile entry.
Only implemented preference categories appear. The Settings body scrolls at large text sizes and in landscape.

`SettingsRepository` is the device-local contract, provided by `SettingsRepositoryProvider`.
`SettingsRepositoryDataStore` persists `DeviceSettings` in one application-scoped Preferences
DataStore (`device_settings`). Appearance defaults to `FOLLOW_DEVICE`; explicit Light and Dark
values are chosen on the Appearance screen. Unknown values fall back to the
device default without deleting unrelated preferences. Read/write errors propagate to callers;
no corrupt-file reset silently discards preferences.

The Activity installs the application context before any settings consumer is created.
The provider creates its store lazily and can be replaced with the shared fake in tests.
Settings are independent of Firebase and uid: sign-out and account changes do not clear them,
and local reads/writes work offline. This store contains no patient/session data and intentionally
does not join SessionAccess cleanup. The Notifications settings are saved with the account instead,
by `NotificationPreferencesRepository` (see the reminders section).

### Text size

Settings reads the font scale from Android's current configuration and opens the phone's
text reading settings. On devices without that destination it opens Accessibility settings.
Android applies the new size and the row reads the updated configuration when the user returns.
The Account diagram shows the system setting alongside the existing device preferences.

### Appearance

Settings shows the saved Appearance choice next to its entry. `SettingsViewModel` observes the same
repository in both settings destinations; the shared repository keeps them synchronized.
`AppearanceContent` uses selectable rows with a trailing checkmark for Follow device, Light and Dark. Writes disable
selection until complete without shifting the list with a save spinner; failures retain the last confirmed choice and allow another attempt.
Read failures offer Retry. No patient record or appointment time changes.

`AppAppearanceViewModel` observes device settings independently of the authenticated session.
`MainActivity` keeps the existing splash until routing and the first appearance read are ready.
A failed initial read releases startup using Follow device without overwriting saved preferences;
IO failures are retried; failures after a successful read preserve the last resolved appearance. `AppAppearanceTheme` resolves Follow device from Compose's system-dark
configuration before applying the override and otherwise uses the existing explicit light/dark
palettes. A ContextThemeWrapper supplies matching Android night resources while retaining Activity
access for scanning and sign-in. Distinct empty light/dark overlays keep Compose vector-cache
entries separate, so changing appearance redraws existing illustrations without replacing screen state. Updating that choice
does not recreate navigation or discard screen state. The Google-branded button retains its
prescribed colors but follows the same effective app appearance. MainActivity and emulator journeys share AppAppearanceRoot, which collects the preference,
resolves the effective theme once and applies the root surface and system bars. System-bar icon
contrast follows the app override; navigation bars retain AndroidX default contrast scrims on API 28. Android-owned permission dialogs and the initial OS splash retain OS behavior.

Both destinations use theme colors, shapes, typography and spacing, and scroll at large text
sizes and in landscape. Rotation tests recreate the Activity and restore content with the same
ViewModel; startup tests also exercise the root Activity recreation.

### App language

Settings opens the Language picker. Both screens refresh their LanguageViewModel on resume.
The ViewModel reads and writes the override through the AppCompat locale adapter.
AppCompat persists the locale on older Android versions
and delegates to Android's app locale service where available. Follow device clears the
override. The Activity and Compose read Android's localized resources, and the authenticated
navigation stack is restored during a language change. The Account diagram shows the locale
handoff. The French catalog covers the existing screens and uses the app locale for
textual dates, including the date in care circle invitation messages.

### Date and time formats

Settings opens Date and time, with an appointment preview and separate Time format and Date format
choice screens. The repository saves each preference under its own key in the existing device
DataStore. Missing or unknown preferences default to Follow device independently. Confirmed
selections update when the write succeeds. A failed write leaves the last saved choices visible.

The preview uses one fixed example appointment and shares its formatting with the app root.
`AppAppearanceViewModel` observes the date and time choices alongside appearance.
`AppAppearanceRoot` supplies the resolved formatter to Compose screens and shared pickers.
Follow device uses the phone's date order and rereads the system clock mode on resume.
Textual month names and AM/PM labels use the app locale.

Planning and Overview format full dates and clock labels while keeping period labels at their
calendar precision. The Overview day heading keeps the localized weekday alongside the date.

Ligue event ranges include the end date when they cross days.
Profile uses the selected date format for the saved birth date. The edit field uses the selected
numeric order or the phone's numeric order for a text format. A complete edit keeps its calendar
day across format changes. Unfinished input keeps its original date order until it parses or is
cleared. Care Circle uses the date format for invite expiry and the shared message. Recent
activity in the Your circle and Whose care? sheets uses both preferences. The language preview
uses the same preferences when demonstrating French calendar text.

Symptom dates and times, including the Overview check-in, use the shared formatter. The journal
keeps Today and Yesterday as relative headings. Other day headings use the selected date format,
omit the weekday and always include the year.

Prescription dates and medication reminder labels use the same preferences. The form keeps the
selected dates and times when saving.

Appointment fields and the time picker use the selected formats. Appointment details convert the
saved start to the phone time zone before formatting it.

## Replacement messages on short windows

`ui/common/MessageArea` gives replacement content a bounded scroll area. It centers short messages
and lets taller messages scroll to the final line or Retry. `LakeMessageState` supplies the message
styling. Screens with an existing scroll container, such as Events and Overview, put their messages
in that container.

## Guided tour

`ui/tour` shows a tour over a screen, step by step: `TourScreen(steps, onSkip, onFinish) { content
}` dims `content`, rings the part each `TourStep` names and puts a card with "n of N", a title, a
short text and Skip / Back / Next beside it, on the side with room. A part says it is a step's
target with `Modifier.tourTarget(key)`, which records where it is drawn through `LocalTourTargets`
and does nothing outside a tour, so the tour rings the real component rather than a copy of it. A
target that isn't drawn gets no ring, and the card stands in the middle. The part the step shown
points at scrolls into view (`TourTargets.shown`), so a step never points below the fold. `content`
is only a picture: taps and screen readers never reach it. `TourViewModel` keeps the step in its
`SavedStateHandle`, so it survives a rotation; Back, from the card or the system, goes one step back
and leaves the tour on the first step, and once the tour ended nothing moves it, so `onSkip` or
`onFinish` runs once.

`PatientTour` is the patient's 10 steps (`PATIENT_TOUR`) over a sample Overview: the stateless
`OverviewContent` with a fixed sample day, read from no repository, so the tour works offline and
never shows or changes the person's own data. The markers are the components' own test tags
(`C.Tag.overview_next_up`, the tabs', the care circle button's...), one `tourTarget` line each. The
step inside the circle draws the "Your circle" sheet open with `SheetPicture`, since a real sheet
opens in its own window, out of the tour's reach.

`CaregiverTour` is the caregiver's 8 steps (`CAREGIVER_TOUR`) over `CaregiverOverviewContent`: Marc
follows Alex, whose day is shown, and Anne on the boat behind. Both tours share the sample day in
`TourSample.kt`. Its markers: the lake's boats (`caregiver_lake_boats`, an area placed like the
boats, nothing to see or tap), the day's shared cards together (`caregiver_overview_shared_day`),
"Help Alex", the Events tab, the profile button and, on the "Whose care?" step drawn with
`SheetPicture`, its people and "Follow someone new" (`whose_care_people`). Sideways or at large
text the header is a band with no lake, so the boats step rings nothing and its card stands in the
middle.

Both tours sit on one route, `Screen.TOUR` (`tour/{role}?fromSettings=`), outside the graphs.
Onboarding's save opens it with the back stack cleared; Skip or Finish then clears it again to
`firstRouteOf(role)` (Overview, or Join a circle for a caregiver), so Back can't return to the tour.
Settings › Help › Take the tour opens it with `fromSettings=true`, and leaving goes back to
Settings. Settings learns the role from Profile (`Screen.settings(role)` fills `tourRole`); opened
without it, Settings shows no Help row. Reminders wait while the tour shows (`canOpenReminder`).

## Compact-height Profile, Planning and prescriptions

Profile and Edit profile use the shared Paper lake top app bar. Profile puts its visible personal
information in one card, with values above labels and inset dividers. The identity uses the shared
member boat; Settings remains a separate card. On normal-height windows their actions stay below
the scrolling content, with Edit profile keeping its fields and actions above the keyboard. On
compact windows the lake toolbar and actions scroll with the content; a fixed sky strip protects
the status bar. Form fields, draft state and save callbacks keep their existing owners.

These screens reuse `isCompactHeight()` (window height below 480 dp). Edit profile excludes the
keyboard from this height, so its toolbar and actions also scroll on a short portrait viewport.
Planning puts its shared calendar header in the agenda's lazy list on compact windows and keeps its
fixed header otherwise.
Calendar selection remains in PlanningViewModel; scroll positions use saveable state. Navigation,
access rules and repositories are unchanged. The Account and Planning feature diagrams document
the layout behavior.

The prescriptions list uses it for its Scan and Enter manually buttons: on compact windows they end
the list instead of being pinned above the tab bar, so the prescriptions keep the room. Its loading,
empty and error messages are short and scroll already, so they keep the buttons pinned.

Settings → About opens the scan notice for rereading. Both entry points use `ScanNoticeContent`
and the same localized `prescription_scan_notice_body` resource. The Settings route supplies no
acceptance action: it reads no acknowledgment store, creates no scan ViewModel and never opens a
camera. Back returns to About, then Settings. The notice's header, body and Back action share a
saveable scroll state so large text and short windows remain usable.

## Reminders (device foundation)

`model/reminder/ReminderScheduler` is the replaceable device-service contract. Its
`AlarmReminderScheduler` implementation uses one-shot `RTC_WAKEUP` exact alarms that may run
while idle. `ReminderSchedulerProvider.install` retains only the application context and preserves
an injected fake; installing it starts no alarms and requests no permission. A `ReminderKey` includes owner, feature and item ID in an encoded URI, rather than a hash, so
repeated scheduling replaces one alarm and different accounts/features cannot collide.
Cancellation removes both the alarm and its displayed notification.

The shared channel is created idempotently, preserving user settings. Scheduling returns
`NOTIFICATIONS_BLOCKED` or `EXACT_ALARMS_BLOCKED` when access is missing, cancelling any obsolete
alarm instead of silently delivering an inexact replacement. The non-exported `ReminderReceiver`
checks current authentication and `SessionAccess.immediate` before showing private notification
content, including the persisted cleanup journal when an alarm starts the process without an
Activity. A checked synchronous preferences commit stores only the current random delivery version
or a consumed marker per account/feature/item key. Alarm payloads carry that version; cancellation/replacement invalidates
it before touching Android, and the receiver checks and consumes it under the same process-wide
lock as cancellation and posting. Queued obsolete or duplicate deliveries cannot show. Scheduling
and delivery also pass through `SessionAccess.immediate`. Appointment display text remains only in
the system-owned PendingIntent, never this version store or logs. No network access is needed.
The receiver ignores another account's alarm and fails closed during cleanup.

Permission UI lives on Planning. `ReminderPermissionViewModel` observes
all appointments of the signed-in patient, including caregiver additions, independently of the
selected day. Only future appointments with a reminder other than None qualify. Account changes,
missing/caregiver profiles and read failures hide the invitation; resume retries failed reads.
The last eligible appointment expiring also hides it without user interaction.

The view rechecks Android app/channel notification access and exact-alarm access on resume.
`LakeBanner` supplies the approved quiet invitation and blocked notices inside the scrolling
agenda. Only an explicit Enable tap requests Android 13+ notification permission. After one
request, future taps open Android settings, avoiding repeated refusals or prompts on saves/edits.
`ReminderPermissionHistory` separates OS request history from the screen. Its shared provider
resolves the SharedPreferences adapter once using only the application context and preserves test
fakes. The existing `reminder_permission_history/notifications_requested` key is retained, so an
upgrade cannot cause another prompt. The local flag survives sign-out and records an OS request
only, not an account preference or health data;
Android notification access itself is device/app-wide. Channel blocking opens that channel's
settings; exact-alarm access opens Alarms & reminders separately. The patient's choice of which
kinds of reminders they want is saved with their account by `NotificationPreferencesRepository`
(`/users/{uid}/preferences/notifications`, three Booleans, all on while nothing is saved, and a
malformed field stays on). Each change writes only its own category, merged, so choices made on
two phones for different categories both survive. `ReconcileAppointmentReminders` and
`ReconcileMedicationReminders` follow it: while a category is off, its scheduled reminders are
cancelled and none is scheduled, and turning it on again schedules only the times still to come.
Turning a category off cancels the reminders saved on the phone without waiting for the
appointments or medications, which may load late or fail to load, and also cancels one whose time
passed that Android hasn't rung yet (it can ring late); one that rang keeps its notification.
An appointment reminder keeps a paused plan while off, and still after it is on again while its time
has passed, so it never rings late, also after the app restarts and checks the undelivered
reminders. A failed read of the preferences cancels
nothing. The Events switch controls `ReconcileEventReminders` through the same account preferences. A caregiver has their own choices for each patient they follow, saved in the
document of that joined circle (`observeFollowed`, `setFollowed`): the patient's choices never
change them, and the patient removing the caregiver deletes them with the document. An update, not
a set, so a choice made offline after that removal is rejected instead of bringing it back. A patient changes them in Settings →
Notifications (`NotificationSettingsScreen`), one switch per kind. In caregiver mode the same row
opens `CaregiverNotificationSettingsScreen`: one group of switches per patient who still has the
caregiver in their circle (`CaregiverNotificationSettingsViewModel` follows the joined circles and
each one's `observeMembership`, like "Whose care?"), and a kind whose section the patient doesn't
share (Planning for appointments, Events, Prescriptions for medications) is disabled and says so. Turning one on asks Android for the notification permission the first time; once refused,
the screen says notifications are blocked and opens Android's settings. Layouts reuse Planning, without its unrelated Figma restyle.

Scheduling from appointment saves, the saved reminder choices and notification-tap navigation are
described under "Appointment reminder integration" and "Appointment reminder controls". [Cached reminder restoration](#cached-reminder-restoration) and
[Reminder sign-out cleanup](#reminder-sign-out-cleanup) describe reboot recovery and account cleanup.
Granting permissions does not claim delivery. The "Appointment reminders enabled"
confirmation belongs after successful scheduling, not permission
grants alone. The invitation uses timing-neutral wording, following the saved appointment
choice. Exact-alarm
access is separate from notification permission; there is no inexact fallback.

### Reminder sign-out cleanup

`SignOut` persists the owner with the cleanup flag before clearing authentication.
`ReminderCleanupPreferences` snapshots that owner’s delivery identities into a durable cancellation
queue, cancels pending alarms and displayed notifications, then removes appointment, medication
and event receipts. It bypasses the already closed session gate only for cleanup. The queue survives partial
cancellation and is removed last; retry after process death uses the journal’s owner even when Auth
is empty. With a known owner, other accounts’ alarms and receipts are untouched. Staying signed in
never invokes cleanup.

A pending cleanup record without an owner recovers only while authentication is empty: it gathers
owner IDs from delivery records, cancellation queues and appointment, medication and event receipts, then runs
the durable cancellation for each. It rechecks authentication before each account, and leaves the
recovery flag pending on failure. A queue still identifies an alarm if a failed cancellation already
invalidated its delivery record. A cleanup service that was not installed throws rather than silently
succeeding; MainActivity installs it before initializing sign-out recovery.
The existing signed-in observers rebuild eligible reminders from saved choices after data is read
again; Firestore cache deletion still means sign-in needs data to synchronize first.

### Cached reminder restoration

`RestoreReminders` reads the signed-in patient's profile and data exclusively from the device cache.
Appointment, medication, event-registration and event repositories expose bounded cached reads
using `Source.CACHE`, sharing their existing decoders and confirmed-prescription filtering.
No network response or live listener is required. The use case attempts appointment, medication
and event restoration independently using their reconciliation rules with repair enabled. It
preserves consumed deliveries, skips elapsed medication times and rechecks the live account
before scheduling. A read failure never stands for deletion and does not prevent restoration of
the other reminder categories. Missing profiles and signed-out sessions schedule nothing. Caregiver
profiles use the separate cached appointment recovery pass.

Cache-only passes preserve scheduling and delivery records for entries missing from the cache: absence
is not proof of deletion. Entries actually read still apply explicit reminder changes, while live
reconciliation removes records for deleted entries. Restoration distinguishes completed work, Android
permission blocks, unavailable sessions and retryable failures. Permission blocks wait for the user to
restore access and return to the app; transient failures request a background retry.

Cached restoration applies the account's notification-category choices to appointments, medications
and events. Disabled appointment and medication categories cancel or pause their saved alarms
without requiring those records to be readable. Event restoration reads cached confirmations and
event documents before applying the Events choice, as described in [Cached event recovery](#cached-event-recovery).
Missing required preference data requests retry rather than enabling reminders. Re-enabling
appointments preserves pause receipts so missed times are not replayed.

### Android reboot integration

`ReminderBootReceiver` handles `BOOT_COMPLETED` after the device is unlocked and queues one
`ReminderRecoveryJob` through Android's built-in JobScheduler. The receiver never starts a screen,
requests permissions or waits for Firestore. The finite job installs the same device adapters as
Activity startup through `installReminderRuntime`, with the use-case provider in `domain/reminder`,
and calls `RestoreReminders` with a 20-second bound and Android-managed retry for
failures. No network constraint is required: repository reads use only `Source.CACHE`. Signed-out
accounts, unknown cached profiles and incomplete sign-out journals schedule nothing. Android
notification and exact-alarm access are still checked by the scheduler. A blocked result does not
request repeated background attempts: restoring permission and resuming the app retries through
the live observers.

Foreground startup and resume cancel pending recovery work and stop any cached pass still
running in the process before the live observers take over, so a delayed cached pass does not
compete with current screen-driven observations (it could schedule again the alarms of a
medication deleted meanwhile). From `MainActivity`'s creation to its destruction, while its live
observers run, a job that starts reads no cache (`ReminderRecovery.opened` / `closed`): it asks
those observers to collect again (`ReminderRecovery.renewals`, which `RemindersViewModel` combines
with its refreshes), so the next days are scheduled from the live data even while the Activity
stays alive in the background (Home pressed, screen locked) for days. Both jobs
run in one `ReminderRecoveryJob` instance, which keeps the work of each job ID apart, so starting
or stopping one never cancels the other. Android job interruption cancels its coroutine and never
reports successful completion. Sign-in is handled by
the auth observers, not by a receiver.

`ReminderRecovery.renewDaily`, called at Activity startup, also queues a periodic, persisted run of
`ReminderRecoveryJob` once a day, with its own job ID. Foreground startup and resume leave it
queued, and one already queued is kept, so opening the app never pushes it back. Each run moves
the medication reminders' three-day window forward while the app stays unopened; for a caregiver
or a signed-out phone it schedules nothing. A force-stop clears the alarms,
and Android sends the app no broadcast until the user opens it again, so they come back then.
`PreferencesCleanupJournal.from(context)` opens the same persisted sign-out fence in all three paths.

### Event reminder policy

`ReconcileEventReminders` supplies the one-hour policy for a complete successful snapshot of
confirmed events. It is collected by the Activity-owned reminder model alongside appointments and
medications. The start is interpreted in the phone zone, as provided by `EventRepository`; the
offset is an elapsed hour. An event already started is excluded; a future event inside the hour
gets one immediate reminder. Stable account/feature/event keys prevent duplicates. Title/place
changes replace pending content without replaying a reminder whose time passed. Changing the
start creates a new timing. Removing a confirmation or event cancels its pending alarm. When an
event starts, its receipt is removed without dismissing a notification already shown; an
undelivered alarm is cancelled instead. The saved due time plus one hour identifies a started
event even when the upcoming-event read omits it, provided its ID is still confirmed. An
explicitly removed confirmation cancels the reminder instead.

Unchanged events do not rewrite scheduling receipts, and notification text is formatted once per pass.

Event receipts reuse the single-occurrence `AppointmentReminderPlan` format and checked preference
adapter in their own `event_reminder_plans` namespace. Only due times and timing/content hashes
are retained. `EventReminderPlansProvider` preserves injected stores. A disabled Events category
keeps pause receipts, and re-enabling skips a reminder whose time passed while disabled. This also
applies when an event moved while the device was not observing it. Read failures never represent
empty snapshots. Sign-out cancels account alarms before clearing its receipts; interrupted cleanup
is retryable. Event confirmation requests a one-hour reminder, subject to category and Android
access. There is no per-event reminder offset or opt-out independent of registration.

### Event reminder activation

A patient profile is required before event data is observed. The coordinator watches the Events
preference independently of the upcoming-event and registration streams. Disabling the category
pauses saved alarms immediately, even before data arrives or after a data listener fails. Data
failures report FAILED without stopping preference observation; a category change, app resume or
account change retries the data reads. Rejected offline confirmations emit their rollback and
cancel the alarm. `RemindersViewModel` collects all three categories independently and repairs
undelivered plans on resume. `EventRemindersProvider` installs the formatter and event receipts
before that model starts. Event reminders also participate in cache-only reboot recovery.

A notification's event identity maps to the existing event detail route. The shared saved request
retains only owner/kind/id through sign-in and rotation, rejects another account or caregiver role,
and consumes once before navigating. A deleted event uses the existing unavailable detail state.
Notification taps reuse the existing event detail screen.

### Cached event recovery

`RestoreReminders` attempts appointments, medications and events independently. It reads cached
confirmations, their event documents and notification preferences through `SessionAccess`, without
waiting for a server or starting listeners. Unavailable cache data requests retry without treating
it as deletion. An existing cached event with missing or invalid required fields also requests
retry and preserves its receipts; only a confirmed missing document represents deletion. Missing
cached confirmations preserve their scheduling records; explicit cached changes still apply. Android permission blocks remain distinct from retryable read failures.
Sign-in and resume restore events through the live patient observations. Sign-out cancels the
account's alarms before clearing event scheduling receipts. The boot recovery job installs the
event adapters before its bounded pass.

Default category choices are usable offline after normal foreground observation caches the absence
of a preferences document. No settings change is required. An unknown preference cache still
requests retry rather than assuming that reminders are enabled. Signing back into the same account
restores events through live observers without calling the bounded recovery helper.

## Caregiver appointment reminder policy

The Activity-owned `RemindersViewModel` collects `ReconcileCaregiverAppointmentReminders`. It follows
joined patients and reads appointments through `ObserveCareSection`, requiring confirmed Planning
access. Patient names come from joined-circle links rather than private patient profiles. The
caregiver's per-patient appointment preference controls only that patient's alarms.

`AppointmentReminderReconciliation` shares timing, deduplication, pause and delivery-receipt rules
with the patient coordinator. Complete live snapshots remove obsolete plans; cache repair preserves
records absent from cache while applying explicit cached changes. Ended appointments keep already
shown notifications. Confirmed Planning access with data still loading preserves existing alarms
and receipts, including when observation restarts or another patient is followed. Unknown access
or failed reads suspend that patient's delivery; explicit revocation cancels it. Other patients
continue updating. Turning a patient's reminders off also pauses pending alarms while data loads,
without dismissing shown notifications or replaying a missed time when enabled again.
Caregiver keys contain the caregiver account, a separate feature namespace and slash-separated
patient/appointment IDs. Firestore document IDs cannot contain a slash, so patient prefixes cannot
overlap and matching appointment IDs from two patients remain distinct.

`CaregiverAppointmentRemindersProvider` installs a separate caregiver appointment receipt store.
Sign-out cancels its delivery identities before clearing those receipts. Resume repairs undelivered
alarms on each patient's first readable snapshot, without repeatedly replacing other patients' alarms.
`CaregiverReminderAccess` shares the caregiver account, membership, followed-circle and category
choice checks. Appointments use Planning/APPOINTMENTS; events use Events/EVENTS and then check the
private registration and event eligibility. The receiver waits at most five seconds for a confirmed
allowed answer. An initial unknown answer may become confirmed within that bound; a refusal or
continued uncertainty posts nothing at the deadline. Suppressed delivery remains unconsumed and
repairable on resume.
Authentication, the cleanup journal and delivery version are rechecked at posting.
These checks use the device's available data; remote revocation takes effect when synchronized.
A tap retains only account and patient/appointment identifiers through sign-in and rotation.
Live access resolves the patient's name; navigation selects that patient's mode before opening the
existing detail screen and clears another patient's back stack. A different account cannot consume it.
Disabling reminders does not prohibit opening an already delivered notification while access remains.
`RestoreCaregiverAppointmentReminders` participates in the existing bounded reboot job. It reads
followed circles, membership, per-patient choices and appointments through cache-only repository
methods inside `SessionAccess`. Only readable Planning membership and an available enabled choice
allow scheduling. Explicit Off or revoked sharing pauses that patient's receipts without reading
appointments; unknown access/choices request retry. Each patient is attempted independently.
Missing cached patients/appointments preserve receipts rather than proving deletion. Repair reuses
the live timing, consumed-delivery and pause rules, rechecks the current account before enqueueing,
and remains blocked by incomplete sign-out. Foreground sign-in/resume uses the live coordinator. Android formatting supplies localized time and optional location, with the
patient's name prefixed and notes excluded.

## Caregiver event reminder activation

`CaregiverEventRemindersProvider` installs a separate caregiver-event receipt store before the
Activity's `RemindersViewModel` starts. Its independent collector repairs undelivered alarms on
sign-in and resume, observing Events sharing, registration confirmations and per-patient choices.
Sign-out cancels tracked alarms before clearing those account-scoped receipts.

`CaregiverEventReminderAccess` checks caregiver role, confirmed Events membership and followed
identity before reading the patient's registration. Delivery also requires that patient's Events
preference and a known upcoming event. The receiver waits up to five seconds for confirmed allowed
access; unknown, missing or
revoked access posts nothing at the deadline, and failed reads also suppress the post without
consuming it. Account identity, sign-out cleanup and delivery version are checked again at posting.
Remote changes apply once synchronized to the device, including its offline cache.

A tap retains only caregiver and patient/event identifiers through sign-in and rotation. It checks
live access and the registration; the notification category preference does not block an already
shown notification's tap. Navigation selects that patient, clears the previous patient's screens,
and opens the existing event detail. Historical taps can open a started event; delivery cannot.
`RestoreCaregiverReminders` attempts appointment and event recovery independently through the existing
bounded boot/daily job. `RestoreCaregiverEventReminders` reads only cached caregiver profile, followed
patients, Events membership, per-patient choices, confirmations and catalogue entries. Explicit Off
pauses receipts before private reads. Unknown access, missing choices or unreadable content returns
RETRY; one patient's failure does not stop another. An absent cached registration list is not proof
that a saved event was removed. Known cached deleted/started events use the shared event policy.
Recovery preserves consumed delivery and pause receipts, so repair cannot duplicate a shown reminder
or catch up a time missed while Events was off. BLOCKED waits for permission repair through the
foreground observers; cancellation propagates. Existing session fences protect account changes and
unfinished sign-out cleanup. Cached authorization reflects the last synchronized state; delivery
still uses the access checks above.

## Editing diagrams

To edit a diagram, open its `.excalidraw` file on [excalidraw.com](https://excalidraw.com) (Menu → Open), make your changes, then save it back to the same file and export it with *Export image → SVG* (keep "Embed scene" off) to overwrite its `.svg`. Coding agents edit the `.excalidraw` JSON directly instead (see [AGENTS.md](../AGENTS.md)) and regenerate the `.svg` files with `npm ci && npm run export` in `scripts/diagrams` (Node 20 or later), which gives the same result as excalidraw.com. Commit both files in the same PR as the code change, and give a planned box its layer's color once it is built.

Follow the element, label and binding rules in [AGENTS.md](../AGENTS.md#pull-requests).

## Form focus

The prescription, symptom, appointment, Edit profile, onboarding Information, member and join
forms apply `ui/common/clearFocusOnTapOutside` at their Content Scaffold root. It observes final
pointer events without consuming them: only an unhandled short tap within touch slop clears
focus. Fields, controls, scrolling, long presses and cancelled gestures keep their behavior.
Draft state stays in each form's ViewModel; clearing focus performs no persistence or navigation.
Existing IME padding and compact-window layouts remain responsible for keyboard visibility.
