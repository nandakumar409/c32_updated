# Threat model (Phase 0 and 1)

Goal: a compromised study app must not reach other phone data, and the user's study records must stay
private and truthful. No app can promise absolute security. If the phone, its operating system or the user's
account is compromised, this app cannot protect its own data either.

## Assets

Study records (goal, topics, scores, schedule), the optional AI API key, consent records.
Forbidden data (never collected): contacts, messages, photos, location, microphone, camera, calendar,
accounts, installed-app lists, device identifiers.

## Threats and mitigations

| Threat | Mitigation | Verified by |
|---|---|---|
| Over-broad permissions | no dangerous permissions; manifest gate | CI `checkManifests` (S01, S17) |
| Unwanted network traffic | one APK with INTERNET, but network code exists only in `integration/ai` and runs only after a provider, key and consent are set (static check in CI) | CI static policy, S06 manual traffic check |
| Hostile import file | one file, size cap, signature and UTF-8 checks, row validation, link-scheme rejection | unit tests (S04) |
| Component hijacking, hostile deep links | everything `exported=false` except the launcher; the launcher has no data-handling intent filters | CI gate (S10) |
| Leaked AI key | Android Keystore AES-GCM ciphertext, never logged, never in backups | code review, log policy check (S23) |
| Malicious or wrong AI output | strict JSON schema, action allowlist, no links, injection phrases rejected, text shown only, no state changes | unit tests (S08) |
| AI-generated or sample questions inflating scores | such questions are always unverified and excluded from official scores | unit tests |
| Double submit or crash during an exam | answers saved on every change; submit changes state once in a transaction | unit tests on scoring; S18 needs a device test |
| Data in backups | `allowBackup=false` plus data-extraction rules | CI gate (backup flag); device-transfer behavior is untested |
| Shoulder-surfing in recent apps | `FLAG_SECURE` by default | manual |
| Lock-out | app lock is optional; if no authenticator is available the lock releases | manual |
| Logs leaking content | only `SafeLog` writes to Logcat and it redacts | CI static policy |

## Added with the school features

| Threat | Mitigation |
|---|---|
| Notification leaks schedule or scores on the lock screen | the bell text is fixed ("The bell has rung...") and marked private |
| Malicious link in the lesson list | https only, plain `ACTION_VIEW`, no WebView, no JavaScript bridge; links are never sent to AI |
| Fake or rigged class rank | the simulator takes no input from the user's results; ids are fixed, so replays give the same numbers |
| Readable export file | AES-256-GCM with a PBKDF2 key from your passphrase; no passphrase is stored |
| Database upgrade failure | explicit migration 1 to 2 and no destructive fallback; a failure shows an error and leaves data unchanged |

## Residual risks

- The Room database is protected by the Android sandbox, not by a separate database key.
- The Keystore key is not bound to biometric use. The app lock guards the interface only.
- A rooted phone or a user with an unlocked phone can read the app's data.
- Data sent to an AI provider cannot be recalled. HTTPS protects the connection only.
- A provider chosen by the user is trusted with the text sent to it. The consent screen says so.
- Dependency vulnerabilities are monitored by Dependabot, not by a CI scanner.
- The instrumented tests S02, S03, S09, S11, S12, S18, S20 and S21 are not automated yet.
