# Gate report (blueprint Phase 0 and 1)

**Nothing below has been run.** The source was written on a computer without Java, Gradle or the Android
SDK, so it has not been compiled. Statuses change only after a GitHub Actions run. Update this file with
the real results of the first run.

| Gate | What it checks | How | Status |
|---|---|---|---|
| Build | both flavors compile and package | CI `assemble*Debug` | not run |
| S01 | no forbidden permissions (INTERNET is now allowed: one APK includes the opt-in AI feature) | CI `checkManifests` | not run |
| S17 | no device admin, accessibility, overlay | CI `checkManifests` | not run |
| S10 | no exported components except the launcher | CI `checkManifests` | not run |
| Gate self-test | checker rejects a bad manifest | CI fixtures | not run |
| Dependencies | only approved groups | CI `checkDependencies` | not run |
| S06 | no network traffic with AI off | static check in CI; traffic capture is manual | partial |
| S04 | hostile import file rejected | unit tests | not run |
| S08 | prompt-injection reply rejected | unit tests (router) | not run |
| S23 | no secrets or content in logs | static check in CI | partial |
| S05, S13 | app works with no network and with all optional permissions refused | design; manual device check | not run |
| S18 | crash during an exam, score computed once | design (single-row state change); needs a device test | not run |
| S20 | failed migration never erases data | no destructive fallback in Room; no migration test yet | partial |
| S02, S03 | no folder or multi-file picking | design (`OpenDocument` only); manual check | not run |
| S09, S11, S12, S21 | intents, recents privacy, auth fallback, export | not automated | not run |
| Unit tests | planner, scoring, recall, parser, router, redaction | CI `testOfflineDebugUnitTest` | not run |

School features added in this round are also not yet compiled or tested. New unit tests cover the simulator
(32 classmates, replay, rank), attendance, busy time and export encryption. The migration from database
version 1 to 2 is untested on a device: if the app shows "database could not be opened" after an update,
uninstall it and install again (study data on that phone is lost, nothing else).

Known gaps against the blueprint:

- One Gradle module instead of the multi-module layout in section 10.
- No Room migration or instrumented tests. No export feature (not required in Phase 1).
- `TeacherInteraction` is not stored. Teacher chats are not kept.
- Blocked time slots are supported by the planner code, but the screen only lets you choose study days.
- The diagnostic is a quiz from the question bank, so it is only as good as the questions you add.
- Dependency pinning is by version string. There is no lock file and no SBOM file beyond the resolved lists.
- Default AI model names may be retired by the providers. Enter a current one.
