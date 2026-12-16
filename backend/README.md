# Cairn Backup Service

Minimal FastAPI backend for the Cairn Android app. It does exactly four
things: register/login users, and store/list/retrieve/delete **already
encrypted** backup blobs. It has no code path that can decrypt a backup —
the encryption key never leaves the user's device (see `BackupCrypto.kt`
in the Android app).

## Run locally

```bash
python3 -m venv venv
source venv/bin/activate
pip install -r requirements.txt
cp .env.example .env          # edit JWT_SECRET at minimum
uvicorn app.main:app --reload
```

Or with Docker:

```bash
docker compose up --build
```

Visit `http://localhost:8000/docs` for interactive OpenAPI docs.

## Run tests

```bash
pip install pytest httpx
pytest app/tests -v
```

## Deploy to Render (free tier)

The Android app is preconfigured with the production backend URL
(`https://cairn-backup-backend.onrender.com/`, derived from the Render
service name below) — users never type a URL. Sign-up/sign-in happens
in-app under **Settings → Backup**, and backups attach to that account.
There is deliberately no root `render.yaml`: the blueprint lives at
`backend/render.yaml` so it cannot clash with the rest of the repo.

### If the Render service already exists (manually connected to GitHub)

This is the current setup. No blueprint step is needed — just make sure
the existing service is configured so pushes redeploy it:

1. Service name is `cairn-backup-backend` (the app's preconfigured URL
   depends on it; renaming the service breaks the app).
2. **Settings → Root Directory** is `backend`, *or* the Dockerfile path
   is set to `backend/Dockerfile` with Docker context `backend`.
3. **Settings → Auto-Deploy** is on. Every push to `main` then rebuilds
   and redeploys automatically.
4. Environment variables are set (see table below). In particular
   `JWT_SECRET` must be set once by hand if it isn't already — the app
   refuses to start without it. Generate one with `openssl rand -hex 32`
   and paste it into the dashboard; never commit it.
5. `DATABASE_URL` points at the Render Postgres database
   (`cairn-backup-db`).

### Fresh setup via Blueprint (alternative)

1. Push the whole repo (not just `backend/`) to GitHub.
2. In the Render dashboard: **New → Blueprint**, connect the repo, and
   set **Blueprint Path** to `backend/render.yaml`. Render provisions
   the web service (`cairn-backup-backend`, Docker runtime, root
   directory `backend`, auto-deploy on, health check `GET /health`)
   plus a free Postgres database — no persistent disk needed, since
   backups are stored as rows in that database.
3. Set `JWT_SECRET` in the dashboard when prompted (`sync: false` in
   the blueprint, so it is never committed).
4. Deploy, then confirm `curl https://cairn-backup-backend.onrender.com/health`
   returns `{"status":"ok"}`. On the free tier the first request after
   an idle period can take a while (cold start) — retry before assuming
   it is down.

### Free-tier durability warning

Backups live in the free Postgres database, so they survive redeploys —
but check Render's current free-tier limits before relying on this for
real users: free Postgres instances have historically had a limited
lifetime (expiring unless upgraded) and a small storage cap (~1GB).
If the database expires or is deleted, every account and cloud backup
goes with it. Upgrading the database to a paid plan is the fix when
this stops being a test deployment. Local (on-device) backups are
unaffected either way.

### Environment variables

| Variable | Purpose | Default |
|---|---|---|
| `JWT_SECRET` | Signs auth tokens — set a real random value | *(required; app won't start without it)* |
| `DATABASE_URL` | Postgres connection string (SQLite for local dev) | `sqlite:///./cairn_backend.db` |
| `MAX_UPLOAD_MB` | Per-backup size cap (kept modest — see note below) | `50` |
| `ACCESS_TOKEN_EXPIRE_MINUTES` | JWT lifetime | `10080` (7 days) |
| `AUTH_RATE_LIMIT_ATTEMPTS` | Login/register attempts per IP+email per window | `10` |
| `AUTH_RATE_LIMIT_WINDOW_SECONDS` | Rate-limit window | `300` |
| `AUTH_RATE_LIMIT_ENABLED` | Set `false` to disable auth rate limiting | `true` |

## API

See `docs/ARCHITECTURE.md` §9 in the repo root for the full spec, or just
open `/docs` once running — FastAPI generates it from the route
definitions in `app/routers/`.

## Security notes

- Passwords are hashed with bcrypt, never stored or logged in plaintext.
- Backup blobs are stored as `bytea` rows in Postgres, not on disk.
  This is deliberate, not incidental: Render's free-tier web services
  don't support persistent disks at all, but the free Postgres database
  does persist — so this is what keeps backups durable across redeploys
  on the free tier without needing a paid plan. It does mean
  `MAX_UPLOAD_MB` should stay modest, since free-tier Postgres caps out
  around 1GB of total storage. Beyond the 6-byte format magic (below),
  nothing about a blob's contents is ever parsed — it's opaque
  ciphertext either way.
- CORS origins are permissive (`*`) because auth is bearer-token based,
  not cookie based — there's no ambient session a cross-site page could
  ride, and a caller still needs the user's token. Methods/headers are
  narrowed to what the app uses, credentials are off, and every response
  carries security headers (`nosniff`, frame denial, `no-referrer`,
  `Cache-Control: no-store`). Pin origins if a cookie-based web
  dashboard is ever added.
- `/auth/login` and `/auth/register` are rate limited (sliding window
  per IP+email, in-memory — correct for a single instance; move to a
  shared store if this ever scales out). Passwords are 8–128 chars,
  emails are normalized to lowercase, and login latency does not reveal
  whether an account exists.
- Uploads must start with the `CAIRN1`/`CAIRN2` format magic — only
  that 6-byte prefix is inspected (to refuse arbitrary file storage and
  record `schema_version`); the rest of the blob stays opaque.
- This service is optional. The Android app is fully functional offline
  without ever talking to it.
