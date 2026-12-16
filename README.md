# Cairn — Your Phone Book, Supercharged

A private, offline-first Android **phone app** that archives your contacts
and call history permanently, encrypted, on your own device — with an
optional Cairn account for zero-knowledge encrypted cloud backup
(preconfigured — no server address to type; the service in `backend/`
deploys to Render from this repo).

No ads. No analytics. No telemetry. No phone-number lookup service. No
cloud dependency for normal use.

```
cairn/
├── android/     Kotlin/Compose app — the whole product, works fully offline
├── backend/     Optional FastAPI backup/restore service (Render-deployable)
├── docs/        Full architecture & product spec
└── .github/     CI for both android/ and backend/
```

## Start here

- **Product spec, UX strategy, database schema, search/encryption/backup
  architecture, API spec** → [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)
- **Run the Android app locally** → open `android/` in Android Studio
  (Koala+), let it sync, run on a device/emulator running API 26+.
- **Get a real, installable release build** → see [`RELEASE.md`](RELEASE.md)
  for the exact keystore → secrets → tag → installable-APK steps.
- **Run the backend** (optional, only needed for cross-device encrypted
  backup) → see [`backend/README.md`](backend/README.md).

## What's in 1.5.0

Version 1.5.0 fixes the hot bugs from device testing and finishes the
account/cloud-backup setup:

- **Backup restore works.** Restore used to run `PRAGMA rekey` on the
  plaintext export, which SQLCipher rejects; it now converts via
  `ATTACH … KEY` + `sqlcipher_export`. Backups made by earlier versions
  still restore. New backups use a versioned format (contacts, notes,
  tags, call history, recordings, photos and settings) with a checksum
  that tells a wrong passphrase apart from a damaged file, a summary
  before you confirm, and atomic restore (nothing changes on failure).
  Passphrase fields are masked by default and cleared after use; errors
  are plain-language, never raw exceptions.
- **Saving a new number works.** System-contacts save now tries the
  device-local account, then accounts already on the phone (some OEM
  providers reject null-account contacts), and stays on screen with a
  retry if the provider still refuses.
- **Unknown callers can be saved from call details** — prominent
  "Create new contact" and "Add to existing contact" actions, mirrored
  in the Recents long-press sheet. Saved names show in history at once.
- **Cairn account + cloud backup, zero setup.** Sign up in the app;
  backups upload encrypted under your backup passphrase (the server only
  stores ciphertext). No URL to enter — the service address is built in.
  `backend/Dockerfile` + `backend/render.yaml` deploy it to Render
  automatically on merge to `main` (see `backend/README.md`).

## What's in 1.4.1

Version 1.4.1 ships the chosen **Icon H** — a bold C holding a handset,
transparent with no baked background, in both variants (accent/green C
for light, white C for dark) — as the launcher icon (adaptive +
monochrome themed icon), the default avatar, onboarding/splash/lock/
About branding, the widget mark, and a faint call-screen watermark when
no photo/wallpaper is set. Changing the accent colour recolours the
icon: exactly everywhere in-app (custom colours included), and on the
home screen via per-preset launcher aliases — Android cannot tint a
launcher icon to an arbitrary colour, so a custom accent maps the
home-screen icon to the nearest preset while staying exact in-app.

## What's in 1.3

Version 1.4.0 fixes what device testing of 1.3.0 surfaced: contact names
invisible in dark mode (the theme never provided a default content
colour), onboarding/lock/permissions flowing under the status bar, a
truncated greeting/date on Home (now a full time-aware greeting using
the name *you* choose in onboarding/My Profile/Settings — never
hard-coded — plus the full date), a messy Search screen (stable filter
tabs, centred empty state, search pill anchored above the keyboard),
role-first permissions (make Cairn your phone app first, then only the
missing runtime permissions, with an honest restricted-settings guide
for sideloaded builds), and an app lock that gates every entry path
(cold start, widget/dialer intents, auto-lock) instead of only the
normal launch. It also adds animated onboarding and animated-gradient
cards, a new Cairn launcher icon (stacked-stones mark), real call
recording (auto-record toggle + in-call Record button; recordings play,
share, and delete from call detail — microphone/voice-communication
path, so the far side may be quiet and speakerphone helps; check local
consent rules), an Infinix/iPhone-style call screen (clear photo/wallpaper/gradient backdrop with frosted lower buttons zone, no avatar or glowing icon, labelled Record/Mute/Hold grid, speaker | red end circle | keypad), and a
default-avatar system (Cairn icon by default, or initials — letters
only, never number digits — or your own picture, in Appearance).
1.3.0 is a pixel-faithful layout/transition pass matching the
stock dialer: compact bottom-left Recents|Contacts pill with a separate
round dialpad/+ button, centered All | Missed Calls underline tabs,
avatar-free Recents rows, a no-scrim dialpad sheet that slides over
Recents with plain keys and one combined SIM1|SIM2 pill, reference-style
Contacts and Search (history chips, bottom search pill), a user-chosen
start screen (Recents/Contacts/Home/Dialpad), and status-bar insets
fixed everywhere. 1.2.0 makes Cairn feel like the phone app it replaces: Recents |
Contacts pill tabs with a pull-up dialpad, dual-SIM selection on every
call, swipe + long-press actions in Recents, a Cairn-native contact
editor that writes through to the system address book, separate Call
Settings and Contacts Settings, dark/day/system themes with a
customizable accent colour, and a flagship full-screen call screen
(contact photo, or your own picture/video wallpaper, vignette, buttons
in the bottom quarter). 1.1.0 added the dialer/default-phone-app/widget
base described below.

- **Real dialer** — a big, thumb-first keypad with T9 contact search
  (type `328` to find David), number matching, and one-tap call/message.
- **Default phone app** — make Cairn handle your calls end to end
  (incoming-call screen included), so every call lands in your archive
  automatically. See setup below.
- **Home-screen widget** — favorites and recent calls, one tap away.
- **Grouped everything** — contacts grouped A–Z with big avatars and
  quick call/message actions; call history grouped Today / Yesterday /
  this week / earlier, with call-type icons, durations, and call-back
  buttons; rich contact pages with grouped history.
- **The archive, unchanged and forever** — Android's system call log gets
  trimmed, cleared, or lost on a factory reset. Cairn reads it
  continuously and keeps every record, locally, encrypted with SQLCipher
  behind your biometric/PIN lock, indexed for instant full-text search
  (`"missed calls in March"`, `"calls ending in 4421"`, `"David 2023"`).

## Make Cairn your phone app

1. Install Cairn and finish onboarding. Permissions are role-first:
   make Cairn your phone app first, then grant only what's still missing
   (contacts, call log, phone state, make calls, notifications on
   Android 13+). Microphone access is only asked if you turn on call
   recording.
2. In Cairn, go to **Settings → Phone app** (or follow the prompt on
   Home) and tap **Set Cairn as default**.
3. Android shows a system confirmation — choose **Cairn** as the default
   phone app.
4. That's it: dialing, incoming calls, and call history now live in
   Cairn. You can switch back anytime in your device settings
   (Settings → Apps → Default apps → Phone app).

Skipping this is fine too — Cairn still archives and searches everything,
and call buttons fall back to your current phone app.

## Add the home-screen widget

1. Long-press an empty spot on your home screen.
2. Tap **Widgets**.
3. Find **Cairn** and drag the widget onto your home screen.
4. Resize it to fit — favorites and recent calls stay one tap away.

## Security model, briefly

- The on-device database is encrypted at rest (SQLCipher) with a key held
  in the Android Keystore, unlocked via biometrics/device credential.
- Backups are encrypted client-side (AES-256-GCM, PBKDF2-derived key from
  a passphrase you choose) *before* anything touches the network.
- The optional backend only ever stores that ciphertext — it has no key
  and no way to decrypt your data, ever. If you lose your backup
  passphrase, that backup is unrecoverable by design.

Full detail in [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md) §6–7.

## Project status

**v1.4.0 (versionCode 6) — names/insets/greeting/Search/permissions/lock
fixes on top of v1.3.0 (reference-faithful layout/transitions, start-route
setting) and v1.2.0 (merged PR #3, CI green).** v1.1.0 merged via PR #2 with
green Android CI. v1.0.0 was verified
end to end on 2026-12-16 (`assembleDebug`, `assembleRelease` with R8,
`lintDebug` 0 errors, JVM unit tests, backend pytest + Docker build, all
in CI) and confirmed working on a real device; 1.1 builds on that base:

- Android: contacts import (idempotent, by lookup key), call archival
  (deduplicated, watermark-persisted), FTS + natural-language search,
  onboarding/permissions, biometric/device-credential lock with auto-lock,
  Tags, Archive Explorer, Settings hub (Phone app / Backup / Security /
  Appearance / Database Health), passphrase-encrypted local + cloud
  backup with restore — plus the 1.1 dialer with T9 search, default
  phone-app (telecom) integration, home-screen widget, grouped
  contacts/history, and the black/white/green redesign. Grouping and
  dialer-matching logic is covered by JVM unit tests
  (`PhoneGroupingTest`).
- Backend: FastAPI zero-knowledge backup service; 19 pytest tests pass and
  the Docker image builds in CI. `JWT_SECRET` is required (no fallback).
  Deploys to Render from `backend/Dockerfile` on merge to `main`; the
  owner confirms the service settings once (see `backend/README.md`).
- Toolchain: Gradle 8.14.9, AGP 8.13.2, Kotlin 2.3.20, KSP 2.3.15,
  JDK 17, compile/target SDK 36, min SDK 26.

What is *not* done yet (needs the owner's accounts/device — see
[`RELEASE.md`](RELEASE.md)): production signing keystore + GitHub secrets,
Render deployment of the backend, on-device testing of the 1.1 dialer /
default-phone-app flow with real calls, and Play Store submission if
desired. Nothing is published to Play and no backend is live.

## License

MIT — see [`LICENSE`](LICENSE).
