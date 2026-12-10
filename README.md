# Classroom 32

A private, offline-first Android study coach for UPSC Civil Services (Prelims), NEET, SQL and Python.
It plans your week, quizzes you, brings topics back on a spaced schedule and reports your progress.
It also has an optional AI teacher that uses a provider you choose, with your own API key. AI is off until you agree on its consent screen.

Specification: `CLASSROOM 32_ Complete Secure Development Blueprint (.md).md`.
This repository implements **Phase 0 (security baseline) and Phase 1 (academic MVP)** of that blueprint.

> **Status:** the source was written without a local Android toolchain. It has **not been compiled or
> tested yet**. The first GitHub Actions run is the first real build. See `docs/gate-report.md`.

## Get the APK from GitHub (no Android Studio needed)

1. Create an empty repository on GitHub (private is fine).
2. In this folder (`classroom32`), run:
   ```
   git init
   git add .
   git commit -m "Classroom 32"
   git branch -M main
   git remote add origin https://github.com/<you>/<repo>.git
   git push -u origin main
   ```
3. Open the **Actions** tab. The **Build APK** workflow starts by itself. You can also run it with
   **Run workflow**.
4. When the run finishes, open it and download the artifacts at the bottom:
   - `classroom32-apk`: the app. It is a single APK that includes the AI option.
   - `gate-reports`: the permission lists, dependency lists and test reports (not an app).
5. Unzip, copy the `.apk` to your phone and install it (allow "install unknown apps" for your file manager).

If a step fails, open the failed step in the run log and send me the error text.

It is one APK. Installing a new one over the old one keeps your data.

## Add your own syllabus and questions

Put CSV or JSON files in `content/` (see `content/README.md`), push, and download the new APK.
Or import one file inside the app: **Settings > My Content**.
Only questions that say `VERIFIED` and give a `source` and `license` count toward official scores.
The bundled questions are original samples, labelled "sample, unverified". They are for trying the app.
They are **not** previous-year questions and are not a complete question bank.

## Use an AI provider (optional)

Settings > AI settings. Type a provider name (OpenAI, Claude, Gemini, Groq) or any other name for a
custom OpenAI-compatible server (needs an `https://` base URL and a model name). Paste your API key,
read the consent screen and agree. Default model names may be out of date. Replace them with a current one
from your provider. To add a provider in code, write one class that implements `AiProvider` and add it to
`aiProviders()` in `android/app/src/main/java/com/classroom32/app/integration/ai/AiBackend.kt`.

## What is in the build

| Area | Status |
|---|---|
| Onboarding, optional app lock, privacy pledge | built |
| Planner (weighted priority, prerequisites, buffer, reschedule of missed blocks) | built |
| Study timer with crash recovery | built |
| Daily, weekly and monthly quizzes, negative marking, crash-safe submit | built |
| Active recall and spaced review, mastery estimate | built |
| Daily and weekly reports with saved snapshots | built |
| Offline scripted teacher | built |
| Opt-in AI teacher, explanations, practice-question generation | built  |
| Virtual school: school map, morning assembly (attendance and streak), timetable, classroom with 32 fictional classmates, merit list, report card | built |
| Simulated classmates (32, seeded, replayable) and a simulated class rank, always labelled as fictional | built |
| Lesson links (PW, GUVI, any https link) with an "attended?" prompt and recall quiz on return | built |
| Study hall: voluntary focus timer, keeps the screen on, opens the sound settings for Do Not Disturb | built |
| Notice board: optional daily school bell (private text) | built |
| Teacher: accountability and encouragement modes, reply history | built |
| Busy-time blocks in the planner | built |
| Encrypted export of your study data | built (no restore screen yet) |
| Simple school icon | built |
| 3D classroom (Unity) | **not built**. The classroom is 2D. Unity cannot be built on GitHub's free runners |
| Hiding or locking other apps | **cannot be built**. Android only allows it with device-owner rights |
| Previous-year question bank, written-answer evaluation, extra exam types, signed release | left out on request |

## Layout

```
android/            Gradle project (module app)
content/            your syllabus and question files, bundled into the APK
docs/               threat model, permissions, dependencies, gate report
tests/security/     manifest fixtures used by the CI self-test
.github/workflows/  APK build and security gates
```

Unlike blueprint section 10, the code is one Gradle module with packages instead of many modules.
This keeps the build simple and the dependency list short.

## Build locally

Install JDK 17, the Android SDK and Gradle 8.9, then run in `android/`:
`gradle assembleDebug checkManifests checkDependencies testDebugUnitTest`.
No Gradle wrapper jar is committed. Run `gradle wrapper` once if you want one.
