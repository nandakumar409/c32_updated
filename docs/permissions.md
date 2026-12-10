# Permissions

Expected merged-manifest permissions (checked by the `checkManifests` Gradle task in CI):

| APK | Permissions |
|---|---|
| the app | `INTERNET` (used only for the AI provider you approve, after you agree), `USE_BIOMETRIC`, `USE_FINGERPRINT` (added by the biometric library), `POST_NOTIFICATIONS` (asked only when you turn the daily bell on, refusing it changes nothing else), `RECEIVE_BOOT_COMPLETED` (to set the bell again after a restart), plus the app-specific `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` that AndroidX adds |


The gate fails on any permission that is not in that list. It also fails on the forbidden list from
blueprint section 1.2 (media, storage, contacts, SMS, call log, location, microphone, camera, calendar,
accounts, phone state, usage access, query-all-packages, overlay, accessibility, device admin, VPN,
notification listener).

Other manifest rules checked: `allowBackup="false"`, no cleartext traffic, and every component
`exported="false"` except `MainActivity`. The profile-installer receiver, which AndroidX exports by default,
is removed with `tools:node="remove"`.

The app also shows the permissions of the installed build on Settings > Privacy and permissions.

## Decision table (blueprint section 7)

| Capability | In this build |
|---|---|
| Core study, reports | on, private storage only |
| Biometric app lock | optional, off by default |
| Single-file import | built: one file picked with `ACTION_OPEN_DOCUMENT`, read once, URI not kept |
| Cloud AI | online build only, off until consent |
| Learning links | built: https links only, opened with `ACTION_VIEW`; no scraping or monitoring |
| Focus timer | built: voluntary, keeps the screen on, can be ended at once |
| Do Not Disturb | opens the system sound settings only. The app cannot change DND |
| Hide apps, lock apps | not supported and not requested (needs device-owner rights) |
| Export | built: you pick the destination with `ACTION_CREATE_DOCUMENT`, passphrase-encrypted, re-authentication first |
| App usage history, contacts, SMS, photos, location, microphone, broad files | never |
