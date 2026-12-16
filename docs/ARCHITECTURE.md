# Cairn — Local-First Contacts & Call History Archive
## Master Specification

This document covers the parts of the system that are architecture/process
rather than code: product spec, UX strategy, IA, search design, encryption
design, backup design, API spec, and deployment. The `android/` and
`backend/` folders contain the actual buildable code for the load-bearing
pieces (schema, FTS, crypto, repos, ViewModels, nav graph, key screens,
FastAPI service).

---

## 1. Product Specification

**One-line pitch:** A private, offline archive of your contacts and calls
that never expires, never phones home, and never asks you to trust a server
with your data.

**Non-goals:** caller-ID lookup of strangers, ads, analytics, social
features, cloud-as-default. The optional backend (Render) only ever stores
opaque encrypted blobs for backup/restore between a user's own devices.

**Target scale:** 100K → 5M call records on-device, 10+ years of history,
sub-100ms search on a mid-range phone.

**Platforms:** Android 8.0+ (API 26+), Compose Material 3, single APK,
no Play Services dependency for core function.

---

## 2. UX Strategy

Design language (1.1): **bold, friendly, thumb-first**. Confident
black/white color blocking with one vivid green (`#00D632`), huge tight
typography, pill geometry everywhere (tabs, buttons, search, indicators),
big circular avatars, chunky 28dp-radius cards, colored icon circles, and
springy press/transition motion. The *feel* is inspired by modern money
apps; no brand assets or identity are copied. Dark theme is true AMOLED
black; light theme is paper white; dynamic color remains an opt-in that
overrides the green. Shared components live in
`ui/components/CairnUi.kt` (`CairnAvatar`, `PillTabs`, `SearchPill`,
`CairnHeader`, `SectionHeader`, `EmptyState`, `PillButton`, `RoundAction`,
`CairnCard`, `ContactRow`, `CallHistoryRow`, `pressScale`) on top of the
theme in `ui/theme/Theme.kt`. No screen is plain text: every list is
grouped (contacts A–Z; history Today/Yesterday/this week/earlier), every
empty/loading state is a designed card, and grouping/matching logic is
pure and unit-tested in `domain/PhoneGrouping.kt`.

Principles:
1. **Search is the front door.** Home screen surfaces a search bar first;
   typing immediately live-filters contacts + calls in one unified list.
2. **Time is a first-class dimension.** Every list can be scrubbed by a
   year rail (like a scrollbar that shows "2019 … 2024") for instant jump.
3. **One-handed, thumb-reachable.** Primary actions live in the bottom
   third; navigation is a minimal 4-item bottom bar + FAB for search.
4. **No modal dead-ends.** Everything opens as a bottom sheet or shared-
   element transition, never a blocking full-screen dialog.
5. **Numbers are honest.** Dashboard shows exact counts, not "1.2K+" —
   this is a vault, precision is the point.
6. **A real phone app first.** Dialer, contacts, and history are the
   product; the archive is what makes them permanent.

### Telephony / default phone app (1.1)

Cairn can hold Android's `ROLE_DIALER` (requested via `RoleManager` on
API 29+, `ACTION_CHANGE_DEFAULT_DIALER` fallback below that; entry points
on Home and Settings → Phone app, status refreshed on resume). As the
default phone app it provides the in-call UI (`InCallService`) and
incoming-call notifications (`POST_NOTIFICATIONS` on API 33+); outgoing
calls go through `TelecomManager.placeCall` when Cairn is default and
`CALL_PHONE` is granted, otherwise `ACTION_CALL`/`ACTION_DIAL` fall back
to the system dialer (`telephony/CallActions.kt`). The dialer does T9
name matching plus number-substring matching (`PhoneGrouping.dialerMatches`).
Becoming default is always optional and reversible in device settings;
without it Cairn is still a full archive/search app.

### Home-screen widget (1.1)

An app widget surfaces favorites and recent calls for one-tap dialing,
reading from the same local archive (no network, no extra permissions
beyond what the app already holds). Users add it the standard way:
long-press home screen → Widgets → Cairn → drag/resize. The widget is a
shortcut surface only — all data and actions route back into the app.

---

## 3. Information Architecture

```
Splash
 └─ Onboarding (3 full-bleed pages: Supercharged / Private by design / Make Cairn your phone app)
     └─ Permissions (Contacts, Call Log, Phone state, Make calls, Notifications)
         └─ Security Setup (PIN + optional biometric)
             └─ Home
                 ├─ Search (FAB, full-screen overlay)
                 ├─ Contacts (list, A–Z rail)
                 │   └─ Contact Detail
                 │       ├─ Call history for contact
                 │       ├─ Notes / Tags
                 │       └─ Edit
                 ├─ Timeline (Year → Month → Day drill-down)
                 │   └─ Call Detail
                 ├─ Dashboard (stats, heatmap)
                 ├─ Favorites
                 ├─ Tags (smart groups)
                 ├─ Archive Explorer (raw table browser w/ filters)
                 └─ Settings
                     ├─ Backup & Restore
                     ├─ Security
                     ├─ Appearance
                     └─ Database Health
```

Bottom nav: **Home · Timeline · Dashboard · Settings**, with a floating
center Search action (Cash App–style pill).

---

## 4. Database Schema (see `android/.../entity` for Kotlin source of truth)

Core tables:

- `contacts` (id, display_name, first_name, last_name, photo_uri,
  is_favorite, created_at, updated_at)
- `phone_numbers` (id, contact_id FK, number, normalized_number,
  label [mobile/home/work/other])
- `emails` (id, contact_id FK, address, label)
- `addresses` (id, contact_id FK, street, city, region, postal, country, label)
- `tags` (id, name, color)
- `contact_tags` (contact_id, tag_id) — join table
- `notes` (id, owner_type [contact/call], owner_id, body, created_at)
- `call_logs` (id, contact_id FK nullable, raw_number, normalized_number,
  call_type [incoming/outgoing/missed/rejected/blocked/unknown],
  timestamp_epoch, duration_seconds, sim_slot, sim_label, note, created_at)
- `call_logs_fts` — FTS4/5 virtual table mirroring searchable columns
  (contact_name, raw_number, note, tag_names) with `content=call_logs`
- `backup_metadata` (id, filename, created_at, size_bytes, device_name,
  schema_version, uploaded, remote_id)

Indexes (see `Migrations.kt` / DAO annotations):
- `call_logs(timestamp_epoch)` — timeline & range queries
- `call_logs(normalized_number)` — number search / grouping
- `call_logs(contact_id)` — contact detail joins
- `call_logs(call_type, timestamp_epoch)` — "missed calls in March"
- Composite covering index for pagination: `(timestamp_epoch DESC, id DESC)`

Partitioning strategy for 5M+ rows: no physical sharding needed — SQLite
with proper indexes + `LIMIT/OFFSET` keyset pagination handles this on
device flash storage. We avoid `OFFSET` for deep pages and use **keyset
pagination** (`WHERE timestamp_epoch < :lastSeen ORDER BY timestamp_epoch
DESC LIMIT 50`) via Room `PagingSource`.

---

## 5. Search Architecture

- Room + **FTS4** virtual table (`call_logs_fts`) content-linked to
  `call_logs` for zero-copy search over name/number/note.
- A lightweight **query parser** (`SearchQueryParser.kt`, see domain layer)
  turns natural phrases into structured filters before hitting SQL:
  - Numeric run of 4+ digits at end → "ends with" filter on
    `normalized_number`
  - `missed|incoming|outgoing|rejected` token → call_type filter
  - Month name / year token → timestamp range filter
  - `longer than N min` / `> N min` → duration filter
  - Remaining free text → FTS `MATCH` against name/note
- All filters compose into one Room `@RawQuery` / SupportSQLite query
  built with a query-builder, executed against covering indexes.
- Search-as-you-type is debounced 120ms and run on `Dispatchers.IO`,
  results streamed via `Flow` + Paging 3 so the UI never blocks.
- Target: <50ms for indexed exact/range filters, <150ms for FTS MATCH
  against 5M rows on a mid-range device (Snapdragon 6-series class).

---

## 6. Encryption Architecture

Two independent layers:

**A. At-rest DB encryption (SQLCipher)**
- Room opens the DB through `SupportFactory(passphrase)` from
  `net.zetetic:android-database-sqlcipher`.
- Passphrase = 256-bit key generated on first launch, stored in the
  **Android Keystore** (hardware-backed where available) wrapped with a
  key that requires biometric/PIN unlock (`BiometricPrompt` +
  `CryptoObject`).
- PIN fallback: PIN is never stored — it's used to derive/unwrap the
  Keystore-protected key via `BiometricManager.Authenticators.DEVICE_
  CREDENTIAL`.

**B. Backup encryption (client-side, before any network call)**
- Export DB → single file → compress (zstd/gzip) →
  **AES-256-GCM** encrypt with a key derived from a user backup
  passphrase via **Argon2id** (via `libsodium` bindings) or PBKDF2-SHA256
  (600k iterations) as a fallback.
- Random salt + nonce stored in a small unencrypted header alongside the
  encrypted blob (salt/nonce are not secret).
- The server (Render) receives only: `header + ciphertext`. It cannot
  decrypt — it never sees the passphrase, the derived key, or plaintext.
- Restoring on a new device re-derives the key from the same passphrase
  the user enters, decrypts locally, and rehydrates Room.

**Key non-negotiable:** if the user loses their backup passphrase, the
backup is unrecoverable by design (zero-knowledge). This is stated
explicitly in onboarding and the Backup screen.

---

## 7. Backup Architecture

1. `BackupWorker` (WorkManager, user-triggered or scheduled) exports the
   Room DB, encrypts it (see §6B), writes to app-private storage.
2. If "cloud backup" is enabled and network is available, uploads the
   encrypted blob via `POST /backup/upload` with a bearer JWT.
3. Local encrypted backups are always kept regardless of cloud settings
   (share-to-Drive/Files as a manual escape hatch requires no backend).
4. Restore flow: pick a backup (local file or `GET /backup/list` +
   `GET /backup/download/{id}`) → enter passphrase → decrypt → validate
   schema version → migrate if needed → replace/merge into Room inside a
   transaction with a pre-restore safety snapshot.
5. Sync (future): last-write-wins per-record sync using
   `updated_at` timestamps; out of scope for v1, backend schema leaves
   room for it (`backup_metadata.schema_version`).

---

## 8. Backend Architecture (Render free tier)

FastAPI, SQLite (upgradeable to Postgres via `DATABASE_URL`), JWT auth,
stores **opaque encrypted files only**. No decryption capability exists
anywhere in the backend code — this is a design invariant, not just a
policy.

See `backend/` for the runnable service, `Dockerfile`, and `render.yaml`.

Responsibilities: register/login, issue/verify JWT, accept/list/download/
delete encrypted backup blobs + metadata, health check. Nothing else.

---

## 9. API Specification

```
POST   /auth/register        { email, password }            -> 201
POST   /auth/login           { email, password }             -> { access_token }
GET    /auth/me              (Bearer)                        -> { id, email, created_at }

POST   /backup/upload        multipart: file, device_name    -> BackupMeta
GET    /backup/list          (Bearer)                        -> [BackupMeta]
GET    /backup/download/{id} (Bearer)                        -> binary stream
DELETE /backup/{id}          (Bearer)                        -> 204

GET    /health                                                -> { status: "ok" }
```

`BackupMeta = { id, filename, device_name, size_bytes, schema_version,
created_at }`

All endpoints except `/auth/*` and `/health` require
`Authorization: Bearer <jwt>`. Passwords hashed with bcrypt. JWT signed
HS256 with `JWT_SECRET` env var, 7-day expiry, refresh via re-login (kept
intentionally simple for a backup-only service).

---

## 10. Performance Plan by Scale

| Records | Strategy |
|---|---|
| 100K | Room + basic indexes, no special handling needed |
| 500K | Add covering index for timeline pagination, enable `PRAGMA journal_mode=WAL` |
| 1M | Paging 3 keyset pagination everywhere, FTS content table, batch-insert archival (500 rows/txn) |
| 5M | Above + periodic `PRAGMA optimize` / incremental vacuum via `DbMaintenanceWorker`, avoid `COUNT(*)` on hot paths (maintain a `stats_cache` table updated incrementally), avoid full-table `OFFSET` scans |

Database Health screen surfaces: DB file size, last vacuum date,
integrity check (`PRAGMA integrity_check`) result, and a "repair" flow that
restores from the most recent local encrypted backup if corruption is
detected.

---

## 11. Deployment (Android)

- `app/build.gradle.kts`: `minSdk 26`, `targetSdk 34`, R8 full mode,
  resource shrinking, `signingConfigs` from env-injected keystore for CI.
- Release build strips all logging (`Timber` no-op tree in release),
  no crash/analytics SDKs included at all.

## 12. Deployment (Backend, Render)

See `backend/render.yaml` — one-click Blueprint deploy:
1. Push `backend/` to a GitHub repo.
2. Render → New → Blueprint → point at repo → it reads `render.yaml`.
3. Set `JWT_SECRET` in the Render dashboard (marked `sync: false`).
4. Free tier Postgres or the bundled SQLite volume both work; `DATABASE_URL`
   env var switches between them automatically.

---

## 13. Implementation status (verified 2026-12-16)

**Implemented and verified:** Room entities + DAOs + FTS, SQLCipher with
Keystore-wrapped key, idempotent contacts import and deduplicated call
archival, natural-language search, onboarding/permissions, biometric /
device-credential lock with auto-lock, Tags, Archive Explorer filters,
Settings (Backup/Security/Appearance/Database Health), passphrase-encrypted
backup (AES-256-GCM, PBKDF2-HMAC-SHA256, 600k iterations, `CAIRN1` format)
with local + cloud restore, full FastAPI backend with auth/backup routers,
Dockerfile, render.yaml, GitHub Actions CI.

Verification: `assembleDebug` + `assembleRelease` (R8) build, `lintDebug`
0 errors, 12 Android JVM unit tests and 9 backend pytest tests pass,
backend Docker image builds in CI. Toolchain: Gradle 8.14.9, AGP 8.13.2,
Kotlin 2.3.20, KSP 2.3.15, JDK 17, SDK 36/26.

**Still owner-only / future work:** production signing keystore and GitHub
secrets, Render deployment, on-device testing with real data, Play Store
submission, instrumented (on-device) tests, and polish such as heatmap
chart rendering. See `RELEASE.md` for the exact remaining steps.

**1.4.0 (device-test fixes):** `CairnTheme` provides `LocalContentColor`
from `onBackground` (names were black-on-black in dark mode); insets on
onboarding/lock/permissions and IME-aware editor/detail/settings;
time-aware greeting with a user-chosen `profileName` (onboarding/My
Profile/Settings, blank = no name) and full date; Search list-state
reset, always-visible filter tabs, centred compact empty state, IME
padding on the bottom pill only; role-first permissions with deferred
call-log prompt and unused permissions removed from the manifest; lock
gates the session (allowlisted external routes stashed while locked,
elapsedRealtime auto-lock, authenticate-to-toggle in Security).
Animated onboarding illustrations/page transforms and animated-gradient
home cards; new stacked-stones launcher icon; call recording via
VOICE_COMMUNICATION with MIC fallback in `CallRecorder` (auto-record on
ACTIVE in the in-call service + manual Record button, files+sidecar
metadata in `filesDir/recordings/`, playback/share/delete in call
detail; no accessibility service); call screen is Infinix/iPhone-style: clear contact-photo/wallpaper/custom-avatar backdrop or blue-grey gradient with gradient-masked frosted lower layer, no avatar/glowing icon, name/number|carrier/timer/feature pill, labelled control grid, speaker|end|keypad;
default-avatar style (cairn/initials/custom) provided through
`CairnTheme` composition locals, contact photo always wins.
**1.3.0 (reference-faithful layout/transition pass, start-route setting) on top of 1.2.0 (merged PR #3):** compact bottom-left pill + round action button, All|Missed underline tabs, no-scrim sliding dialpad sheet, status-bar insets fixed. **1.2.0 (Recents|Contacts tabs, SIM selection, native editor, dual settings, themes/accent, flagship call screen) on top of 1.1.0 (merged PR #2):**
full black/white/green redesign of every screen, dialer with T9 search,
default-phone-app (telecom) integration, home-screen widget, grouped
contacts/history/detail, and `PhoneGrouping` unit tests. Version is
1.4.0 / versionCode 6. Signing, Render deployment, and any Play listing
remain owner steps — none of them are done.
