# Releasing Cairn

Current version: **1.6.0** (`versionCode 12`) — Recents rows are one
number + one direction + one day (incoming and outgoing never sum),
archive catalog with per-number day/week/month/year insights, dialpad
swipe-up/scroll-to-hide. Before it, 1.5.2 grouped Recents by number
with separate Phone entry; 1.5.0/1.5.1 fixed backup restore, saving
numbers, account cloud backup on Render, and incoming-call alerts;
1.4.2 fixed the call screen (no duplicated audio-route control,
centered icon, deep vignette, proximity blanking, quiet ongoing-call
notification with incoming-only heads-up banner). 1.4.1 (`versionCode 7`)
— Icon H launcher/default
avatar/branding in light+dark variants, accent-recoloured in-app exactly
and on the home screen via preset activity-aliases (custom accents map
to the nearest preset there; Android has no runtime launcher tint).
1.4.0 (`versionCode 6`) — device-test fixes
(invisible names, insets, greeting/name, Search, role-first permissions,
lock gating, animated onboarding/cards, new icon, call recording,
default-avatar system) on top of 1.3.0 (reference-faithful layout/transitions and
start-route setting) and 1.2.0
(Recents|Contacts tabs, dual-SIM selection, Cairn-native editor,
Call/Contacts settings, dark/day themes + accent colour, flagship
call screen with picture/video wallpaper). The v1.0.0 base compiles, lints, and
passes tests locally and in CI (verified 2026-12-16: `assembleDebug`,
`assembleRelease`, `lintDebug`, Android JVM unit tests, 9 backend tests,
backend Docker build) and was confirmed working on a real device. Before
tagging v1.4.2, re-run the same checks on the 1.4.2 tree (CI does this on
every push/PR) and smoke-test the dialer, default-phone-app flow, and
widget on a real device with real calls — telecom behavior varies by OEM.

This doc is the exact sequence to go from verified code to "a signed APK
someone can install," and to get the backend live on Render. The
remaining steps need your accounts and secrets, which is why they are
not automated. Nothing is published to the Play Store and no backend is
deployed yet.

## 1. CI

**Android CI** and **Backend CI** (`.github/workflows/android-ci.yml`,
`backend-ci.yml`) run automatically on every push/PR touching their
paths: lint, unit tests, debug APK, release APK (Android); pytest +
Docker build (backend). Both are green as of 2026-12-16. Toolchain is
pinned: Gradle 8.14.9, AGP 8.13.2, Kotlin 2.3.20, KSP 2.3.15, JDK 17.

Note: `android/gradle/wrapper/gradle-wrapper.jar` is not in the repo (see
`android/gradle/wrapper/README.txt`); CI provisions Gradle 8.14.9 and
`gradlew` execs it. For local builds use Android Studio or a system
Gradle 8.14.9.

## 2. Generate a real signing keystore (one time)

Do this locally — never let the keystore itself touch the repo.

```bash
keytool -genkeypair -v \
  -keystore cairn-release.keystore \
  -alias cairn \
  -keyalg RSA -keysize 2048 -validity 10000
```

You'll be prompted for a keystore password and a key password — remember
both, and remember the alias (`cairn` above). Losing this keystore means
you can never publish an update under the same app identity again, so
back it up somewhere durable (a password manager's file storage, not just
this machine).

## 3. Add the keystore to GitHub as secrets

```bash
base64 -i cairn-release.keystore | pbcopy   # macOS; use `base64 -w0` on Linux
```

In your GitHub repo → **Settings → Secrets and variables → Actions → New
repository secret**, add all four:

| Secret name | Value |
|---|---|
| `CAIRN_KEYSTORE_BASE64` | the base64 output above |
| `CAIRN_KEYSTORE_PASSWORD` | your keystore password |
| `CAIRN_KEY_ALIAS` | `cairn` (or whatever alias you used) |
| `CAIRN_KEY_PASSWORD` | your key password |

Without these, `android-release.yml` still runs and still produces an
installable APK — it just falls back to debug signing, which is fine for
testing but shouldn't be treated as a real production build.

## 4. Cut a release

```bash
git tag v1.2.0
git push origin v1.2.0
```

Pushing a `v*.*.*` tag triggers `.github/workflows/android-release.yml`,
which: runs unit tests, builds `assembleRelease`, signs it with your
keystore secrets (or falls back to debug signing), and attaches the
resulting `.apk` directly to a new **GitHub Release** for that tag —
visible under your repo's **Releases** tab, with a direct download link
anyone can use to sideload it.

## 5. Install it

Download the `.apk` from the Release page on an Android device (or `adb
install app-release.apk` from a computer with the device connected), open
it, allow "install unknown apps" for the browser/file manager if prompted,
and install. First launch walks through onboarding and permissions
(contacts, call log, phone state, make calls, notifications on
Android 13+) and imports existing call history.

### Test-build checklist for 1.2.0

1. Tap a contact/recent to call on a dual-SIM device: SIM picker shows
   carrier names; test Ask / Always SIM1 / Always SIM2 / per-contact.
2. Recents: swipe right (call), swipe left (delete + undo), long-press
   bottom sheet (SIM1/SIM2, WhatsApp, message, view, block, delete).
3. Edit a contact in Cairn's editor; confirm the change appears in the
   stock contacts app too. Create a new contact the same way.
4. Appearance: switch Dark/Day/System and change the accent colour.
5. Call Settings: pick a picture and a video call wallpaper; receive a
   call and check the full-screen call UI + bottom-quarter buttons.
6. Screen-record Cairn: it should no longer be black (screenshot
   protection is off by default; toggle in Security settings).

### Earlier checklist (1.1.0)

On a real device (a debug or debug-signed APK is fine for this):

1. Onboarding → permissions: grant all; confirm contacts/history import.
2. **Settings → Phone app → Set Cairn as default**; confirm the system
   role dialog, then place an outgoing call from the Cairn dialer
   (try T9 search: type the first letters of a name as digits).
3. Receive an incoming call: Cairn's in-call screen should show, and the
   call should appear in history afterwards. Also test a missed call.
4. Long-press the home screen → Widgets → add the Cairn widget; tap a
   favorite/recent entry and confirm it dials or opens Cairn.
5. Lock/unlock with fingerprint/PIN, check auto-lock timing, and run a
   backup create + restore cycle with a throwaway passphrase.
6. Switch back to the previous default phone app in device settings and
   confirm calls still work (Cairn should degrade gracefully).

## 6. Deploy the backend (optional)

No separate "artifact" step needed here — Render builds the Docker image
itself directly from your GitHub repo (`backend/Dockerfile`). The app is
preconfigured with `https://cairn-backup-backend.onrender.com/`; users
never enter a URL, they just sign up/sign in under **Settings → Backup**.

If the Render service already exists and is connected to GitHub (the
current setup), there is nothing to create: confirm its name is
`cairn-backup-backend`, its root directory is `backend` (or Dockerfile
path `backend/Dockerfile`), **Auto-Deploy** is on, and `JWT_SECRET` /
`DATABASE_URL` are set in the dashboard. Every push to `main` then
redeploys automatically.

For a fresh setup instead: [render.com](https://render.com) →
**New → Blueprint** → connect the same GitHub repo and set
**Blueprint Path** to `backend/render.yaml` (it deliberately does not
live at the repo root), then set the `JWT_SECRET` secret when prompted
(`openssl rand -hex 32` for a real value). Full detail, including the
free-Postgres durability/expiry warning, is in `backend/README.md`.

Confirm it's alive: `curl https://cairn-backup-backend.onrender.com/health`
should return `{"status":"ok"}` (first request after idle can be slow
on the free tier — retry). Then register/sign in from the app's
**Settings → Backup** screen and run a create-and-upload + restore
cycle to verify end to end.

## What "done" looks like

- Actions tab: green checks on `Android CI`, `Backend CI`.
- Releases tab: a tagged release with a downloadable, installable `.apk`.
- Render dashboard: backend service status "Live", `/health` returns 200.

If any of those three aren't true yet, that's the next concrete thing to
fix — not a sign to start over.
