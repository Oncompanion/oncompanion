<!-- Co-authored-by: Codex <noreply@openai.com> -->
<!-- Co-authored-by: Claude Code <noreply@anthropic.com> -->
<!-- Co-authored-by: ChatGPT <noreply@openai.com> -->

<p align="center">
  <img src="docs/banner.png" alt="oncompanion" width="100%">
</p>

<h1 align="center">oncompanion</h1>

<p align="center">
  <b>Cancer care, kept in one place with as little effort as possible, and shared with the people who help.</b>
</p>

<p align="center">
  <a href="https://github.com/Oncompanion/Oncompanion/actions/workflows/ci.yml"><img src="https://github.com/Oncompanion/Oncompanion/actions/workflows/ci.yml/badge.svg" alt="CI"></a>
  <a href="https://sonarcloud.io/summary/new_code?id=Oncompanion_Oncompanion"><img src="https://sonarcloud.io/api/project_badges/measure?project=Oncompanion_Oncompanion&metric=alert_status" alt="Quality gate"></a>
  <a href="https://sonarcloud.io/summary/new_code?id=Oncompanion_Oncompanion"><img src="https://sonarcloud.io/api/project_badges/measure?project=Oncompanion_Oncompanion&metric=coverage" alt="Coverage"></a>
  <a href="https://github.com/Oncompanion/Oncompanion/releases/latest"><img src="https://img.shields.io/github/v/release/Oncompanion/Oncompanion?label=APK" alt="Latest APK"></a>
</p>

## About

People in active cancer therapy live with exhaustion, "chemo brain" and complicated medication schedules. Too often they rely on memory or scattered paper notes, on exactly the days they have the least energy for it. oncompanion keeps today's care in one place: what's coming up, how they've been feeling, what they take, and who helps them. Relatives in the patient's care circle can follow what the patient shares and, if allowed, log symptoms or add prescriptions for them. Logging takes a tap or two, so it still works on a bad day.

> [!NOTE]
> oncompanion is an organizational tool, **not a medical device**. It makes no diagnosis, gives no medical advice and never changes a treatment. Anything drafted for the patient, such as a scanned prescription, is only used once they have checked and confirmed it.

## Screenshots

<p align="center">
  <img src="docs/readme/overview.png" alt="Overview: the next appointment, today's medications and today's symptoms" width="30%">
  <img src="docs/readme/planning.png" alt="Planning: today's medications and appointments" width="30%">
  <img src="docs/readme/log-symptoms.png" alt="Log symptoms: tap what you feel and how strong each one is" width="30%">
</p>
<p align="center">
  <img src="docs/readme/prescriptions.png" alt="My prescriptions, with Scan and Enter manually" width="30%">
  <img src="docs/readme/events.png" alt="Upcoming events" width="30%">
  <img src="docs/readme/care-circle.png" alt="Care circle: a member, an invitation waiting, and what each one can see" width="30%">
</p>

<p align="center"><sub>Screenshots of the app, with a fictional patient.</sub></p>

## Features

- **Your day at a glance.** The Overview shows the next appointment, today's medications and the events organized by the [Ligue genevoise contre le cancer](https://geneve.liguecancer.ch/) you signed up for.
- **Planning.** Appointments, active medications and confirmed events as a list, or over 3 days, a week or a month. Appointments can be added, edited and deleted.
- **Symptom journal.** Tap what you feel or say it out loud, choose how bad it is, add a note if you want, and look back over your history. What you said is drafted into the form for you to check before saving.
- **Prescriptions without retyping.** Photograph a prescription and on-device text recognition (ML Kit) drafts it. You check every field before anything is saved. The app warns you when a prescription is already saved or looks like a renewal.
- **Ligue events.** Browse the Ligue genevoise's events and note that you registered with the organizer.
- **Reminders.** Appointments, events and medications remind you at the time you choose, even offline. A relative in your circle can be reminded of them too.
- **A summary for your doctor.** See how you've been since your last appointment or over a period you choose, ready when the next one starts, and share it as a PDF.
- **Care circle.** Invite relatives with a code and choose which sections each one can see: planning, symptoms, prescriptions, events. You can also let a relative add entries for you, signed with their name. A prescription a relative adds stays unconfirmed until you have checked it.
- **Find your hospital.** Search explicitly from Edit profile, select a hospital suggestion, or enter the location manually. New searches need connectivity and valid app attestation; manual entry remains available if search fails.
- **Works offline.** Everything is saved on the phone first and syncs once you're back online ([what happens to offline changes](docs/architecture.md#offline-changes-and-sync)). Prescription scanning works offline too, and so does voice once the phone has your language: on Android 13 and later, the app offers to download it. The app keeps only the words you said, never the recording, so nothing is sent for transcription once you're back online.
- **Made for tired days.** Light and dark themes, landscape, and text that stays usable at 200% font size.

**Coming next:** the Ligue's emergency contacts and support programs; past events on the Events tab; logging anxiety and low mood; and a summary of the patient's symptoms for their relatives.

## Design

The theme is called *Morning on the lake*. It is warm and quiet, and Lake Geneva is drawn in cut paper behind each screen title, colored for the time of day. Everyone in the care circle is a small paper boat on the lake. The tokens, components and rules are in [DESIGN.md](DESIGN.md), and every screen with its states is in [Figma](https://www.figma.com/design/LoQ2CmgkxNQhODegJmo7wd/OnCompanion).

## Download

The signed APK is on the [Releases](https://github.com/Oncompanion/Oncompanion/releases) page, and [this link](https://github.com/Oncompanion/Oncompanion/releases/latest/download/oncompanion.apk) always downloads the newest one. A new one is published every Thursday. It requires Android 9 or later.

## For developers

### Tech stack

| | |
| --- | --- |
| App | Kotlin, Jetpack Compose, Material 3, MVVM with manual dependency injection |
| Backend | Firebase Authentication (Google Sign-In), Cloud Firestore with its offline cache, Cloud Functions in TypeScript with App Check |
| On device | ML Kit text recognition, Android speech recognition |
| Tests | JUnit, Robolectric, Compose UI tests, Kaspresso, Firebase emulators |
| Quality | ktfmt, Android lint, JaCoCo, SonarCloud (≥ 95% line coverage on `main`) |

### Architecture

Each feature has a UI layer (screens and their ViewModels), an optional domain layer (use cases combining several repositories) and a data layer (repositories that hide Firebase behind an interface). A caregiver uses the same screens as the patient: every read of patient data goes through one access check, and `firestore.rules` enforces the same check on the server.

![Architecture overview](docs/architecture-overview.svg)

The layers and feature diagrams are in [docs/architecture.md](docs/architecture.md).
Implementation contracts and the Firestore layout are in the
[agent reference](docs/architecture-agent-reference.md).

### Getting started

1. Clone the repository and open it in Android Studio.
2. Build. Gradle runs on Java 25 and downloads it on the first build ([gradle-daemon-jvm.properties](gradle/gradle-daemon-jvm.properties)). The Firebase client config, `app/google-services.json`, is committed on purpose.
3. For tests that touch Firestore or Auth, start the Firebase emulators from the repository root (Node 22 and the [Firebase CLI](https://firebase.google.com/docs/cli)):

   ```bash
   NODE_OPTIONS="--require $PWD/.github/scripts/emulator-keep-alive.cjs" \
     firebase emulators:start --only auth,firestore --project oncompanion-c4144
   ```

   Tests always use the emulators (Auth on port 9099, Firestore on 8080), never the production project. `NODE_OPTIONS` keeps the Auth emulator's idle connections open while the app may reuse them: without it, a sign-in can sometimes get no answer and its test fails.

### Build and test

```bash
./gradlew ktfmtFormat      # format Kotlin sources (CI fails on ktfmtCheck otherwise)
./gradlew check            # unit + Robolectric tests, lint
./gradlew connectedCheck   # instrumented tests, needs an emulator or device and the Firebase emulators
```

The hospital search proxy in [functions/](functions/) has its own checks and tests; see [functions/README.md](functions/README.md).

### CI and releases

Every pull request runs these jobs ([ci.yml](.github/workflows/ci.yml)), all at the same time:
- **Hospital proxy** checks and tests `functions/`.
- **Checks** runs ktfmt and the unit and Robolectric tests.
- **Lint** runs Android lint.
- **Release build** builds the release APK, so a change that breaks it shows before the weekly release.
- **Build APKs** builds the app and its connected tests once.
- **Connected tests (1/6 to 6/6)** each run a sixth of the connected tests on their own emulator with the Firebase emulators, on those APKs. The tests are shared out by their recorded time, so the six shards end together.
- **SonarCloud analysis** waits for the tests, then merges the coverage of all of them and uploads it, with the lint report, to SonarCloud.

Every Thursday, [release.yml](.github/workflows/release.yml) publishes the signed APK built from the latest green commit on `main`. Its version is `<milestone>.<release number>`.

### Contributing

Start with [CONTRIBUTING.md](CONTRIBUTING.md): how to go from an issue to a merged pull request. The rules behind each step, for people and coding agents alike, are in [AGENTS.md](AGENTS.md).

## Acknowledgements

Thanks to the staff of the Ligue genevoise contre le cancer for validating the problem with us and organizing testing sessions with patients and relatives.
