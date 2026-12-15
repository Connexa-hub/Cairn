# Cairn — Local-First Contacts & Call History Archive

A private, offline-first Android app that archives your contacts and call
history permanently, encrypted, on your own device — with an optional,
zero-knowledge encrypted backup service you can self-host for free on
Render.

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
  for the exact keystore → secrets → tag → installable-APK steps. The app
  compiles, lints, and passes its unit tests both locally and in GitHub
  Actions (see Project status below).
- **Run the backend** (optional, only needed for cross-device encrypted
  backup) → see [`backend/README.md`](backend/README.md).

## Why this exists

Android's system call log is not an archive — it gets trimmed, cleared,
or lost on a factory reset. Cairn reads it continuously and keeps every
record forever, locally, encrypted with SQLCipher behind your device's
biometric/PIN lock, indexed for instant full-text search
(`"missed calls in March"`, `"calls ending in 4421"`, `"David 2023"`)
even across millions of rows and a decade of history.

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

**v1.0.0, deployment-ready pending signing + device testing.** As of
2026-12-16 the full stack is implemented and verified:

- Android: contacts import (idempotent, by lookup key), call archival
  (deduplicated, watermark-persisted), FTS + natural-language search,
  onboarding/permissions, biometric/device-credential lock with auto-lock,
  Tags (create/assign/delete), Archive Explorer (type/year filters),
  Settings hub (Backup/Security/Appearance/Database Health), and
  passphrase-encrypted local + cloud backup with restore. Verified by a
  real build: `assembleDebug`, `assembleRelease` (R8), `lintDebug`
  (0 errors), and 11 JVM unit tests all pass; CI runs the same checks.
- Backend: FastAPI zero-knowledge backup service; 9 pytest tests pass and
  the Docker image builds in CI. `JWT_SECRET` is required (no fallback).
- Toolchain: Gradle 8.14.9, AGP 8.13.2, Kotlin 2.3.20, KSP 2.3.15,
  JDK 17, compile/target SDK 36, min SDK 26.

What is *not* done yet (needs the owner's accounts/device — see
[`RELEASE.md`](RELEASE.md)): production signing keystore + GitHub secrets,
Render deployment of the backend, on-device testing with real
contacts/call history, and Play Store submission if desired.

## License

MIT — see [`LICENSE`](LICENSE).
