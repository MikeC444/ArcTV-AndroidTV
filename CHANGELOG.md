# Changelog

Development log for the MangoTV account, authentication, and cloud
synchronization system. One entry per milestone.

## Milestone 0 — Codebase Audit & Implementation Plan

**Status:** Complete.

**Changes:** None to application code (audit-only milestone, as required).

**Files added:**
- `docs/milestone-0-audit-and-plan.md` — full architecture audit, data
  inventory, and implementation plan.
- `CHANGELOG.md` — this file.

**Tests performed:** N/A (no code changed). Verified findings by reading
every persistence/network/navigation/DI source file directly rather than
inferring from naming.

**Issues discovered:**
- The app has no backend, database, or authentication today — this is a
  greenfield build for all three, not a retrofit.
- Continue Watching / Watch History has UI plumbing (`WatchProgress`,
  `RowStyle.CONTINUE_WATCHING`) but zero writer anywhere in the app; it
  will be built new in Milestone 8, not migrated.
- A local-network-only QR pairing flow already exists for adding addons
  from a phone (`AddonPairingServer` + NanoHTTPD). It is unrelated to
  accounts and must not be confused with, or broken by, the new
  cloud-backed account QR-auth flow in Milestone 4.
- This execution sandbox has no Android SDK (Android build verification
  relies on the existing `build-apk.yml` GitHub Actions workflow) and can
  reach only HTTPS egress, not raw Postgres TCP to a remote Neon instance
  (local Postgres 16 is available and will be used to rehearse migrations).

**Issues fixed:** N/A (audit-only milestone).

## Milestone 1 — Neon Database Foundation

**Status:** Complete pending one external step (see below).

**Stack decisions (confirmed with the user before starting):** Node.js +
TypeScript + Express + `pg` (plain node-postgres, no ORM) for the backend;
hand-written SQL migrations with a small custom runner instead of a
migration-framework dependency.

**Changes:** None to the existing Android app. New `server/` directory
(backend foundation, not yet wired to any HTTP framework — that's
Milestone 2):

- `server/migrations/0001`–`0011` — 11 forward-only SQL migrations
  creating `users`, `devices`, `sessions`, `qr_auth_sessions`,
  `user_settings`, `user_addons`, `addon_settings`, `watchlist_items`,
  `watch_history`, `continue_watching`, each with UUID primary keys,
  foreign keys, indexes on every FK column, `created_at`/`updated_at`,
  `deleted_at` where soft-delete is meaningful, and unique constraints
  matching real product semantics (see each file's header comment for the
  reasoning, especially `watch_history`'s generated `episode_key` column,
  which works around a NULL-uniqueness edge case for movies).
- `server/src/db/migrate.ts` — the migration runner (`npm run migrate`):
  applies pending `.sql` files in order, each in its own transaction,
  tracked in a `schema_migrations` table. Idempotent — safe to re-run.
- `server/scripts/verify-schema.ts` — schema verification (`npm run
  verify-schema`): confirms every expected table/index exists, then
  proves foreign keys, unique constraints, and `ON DELETE CASCADE` behave
  correctly by actually attempting inserts/deletes that must succeed or
  fail. Runs inside one transaction that's always rolled back, so it's
  safe to run repeatedly against a real database.
- `server/.env.example` — placeholders only (`DATABASE_URL`, `JWT_SECRET`,
  `QR_AUTH_SECRET`, `API_BASE_URL`, `NODE_ENV`, `PORT`). No real secrets.
- `server/package.json`, `tsconfig.json`, `README.md`, `.gitignore`.

**Files changed:** None outside the new `server/` directory and this
CHANGELOG.

**Tests performed:**
- `npm run typecheck` — clean.
- `npm audit` — 0 vulnerabilities (bumped `vitest` to v5 after the initial
  install flagged moderate/high advisories in its transitive `esbuild`/
  `vite` dev-dependency tree).
- Dropped and recreated a local PostgreSQL 16 database from scratch, ran
  `npm run migrate` — all 11 migrations applied cleanly; ran it again —
  correctly reported "Already up to date" (idempotency confirmed).
- `npm run verify-schema` against that freshly-migrated database — 56/56
  checks passed: every table and every index present; foreign keys reject
  orphaned rows; unique constraints reject duplicates (including the
  movie/null-season-episode edge case); `ON DELETE CASCADE` correctly
  removes every dependent row (devices, sessions, user_settings,
  user_addons, addon_settings, watchlist_items, watch_history,
  continue_watching) when a user is deleted; the verification's own use of
  a rolled-back transaction was confirmed to leave zero residual rows.
- Confirmed via `git status`/`git show` that only `.env.example`
  (placeholders) is tracked — `.env`, `node_modules/`, and `dist/` are
  git-ignored and were not staged.

**Issues discovered (self-review before marking complete):**
- `qr_auth_sessions.session_id` (a nullable FK with `ON DELETE SET NULL`)
  was missing its explicit index, inconsistent with every other FK column
  in the schema.
- Initial `vitest ^2.1.8` pulled in `esbuild`/`vite` versions with known
  moderate/high advisories (dev-tooling only, never shipped, but still
  worth clearing).

**Issues fixed:**
- Added `qr_auth_sessions_session_id_idx`; added a comment explaining why
  `device_identifier` on that table is intentionally *not* a foreign key
  (a QR session exists before any user — and therefore any `devices`
  row — does).
- Bumped `vitest` to `^5.0.0`; `npm audit` now reports 0 vulnerabilities.

**Neon connectivity — diagnosed and resolved via CI:** the user created a
Neon project and shared its pooled connection string. Confirmed
empirically (DNS resolves fine, TCP to the same IP on port 443 connects
instantly, TCP to port 5432 times out) that this development sandbox's
network policy blocks outbound non-443 TCP entirely — not a Neon,
credentials, or IPv6 issue. Rather than build a second, HTTP-driver-based
code path just to route around that restriction from inside the sandbox
(Neon's WebSocket driver is also blocked here — proxied WebSocket upgrades
aren't supported — and its plain HTTP driver doesn't support the
interactive multi-statement transactions `migrate`/`verify-schema` rely
on), added `.github/workflows/server-ci.yml`: it runs the exact same
`npm run migrate` / `npm run verify-schema` from GitHub's runners (normal,
unrestricted network access) against `secrets.DATABASE_URL`, gated so it
skips cleanly instead of failing red if that secret isn't configured yet.
This is a durable addition, not a one-off — it re-verifies every future
migration in Milestones 6-11 automatically on every push touching
`server/**`, using production's real code path rather than a sandbox
workaround.

Local `.env` holding the live credential was deleted after confirming it
couldn't be used from here — nothing sandbox-side retains it.

**Confirmed against the real Neon database.** The user added the
`DATABASE_URL` repository secret. Run #1 (the automatic push trigger, before
the secret existed) correctly skipped both DB steps with conclusion
`skipped`, not a failure — proving the graceful-skip path works. Run #2
(manually dispatched after the secret was added,
[run 34388148221](https://github.com/MikeC444/MangoTV-Live-TV/actions/runs/34388148221))
ran for real:

- `npm run migrate` applied all 11 migrations to the live Neon database in
  ~9 seconds.
- `npm run verify-schema` reported **56 passed, 0 failed** — every table,
  every index, every FK/unique constraint, and every cascade delete,
  exercised against the actual Neon Postgres instance, not just the local
  rehearsal.

This satisfies Milestone 1's "verify against a fresh Neon database"
criterion for real.

**One more issue caught from the CI log itself:** node-postgres emitted a
deprecation warning — `sslmode=require`/`prefer`/`verify-ca` are currently
treated as aliases for `verify-full` (full certificate verification, the
secure behavior already in effect), but a future major version of
`pg`/`pg-connection-string` will drop `require` to weaker libpq-standard
semantics. Updated `.env.example`'s example connection string and
`pool.ts`'s comment to recommend `sslmode=verify-full` explicitly, so this
connection's security guarantee doesn't silently change on a future
dependency bump. Not urgent (current behavior is already secure) — the
user's existing secret value doesn't need to change today, just next time
it's convenient to touch it.

**Milestone 1 is complete.**

## Milestone 2 — Backend/API Foundation

**Status:** Complete.

**Changes:** No changes to the existing Android app or Milestone 1's
schema/migrations. Adds the Express application itself on top of
Milestone 1's database layer:

- `src/app.ts` / `src/index.ts` — `createApp()` assembles the Express app
  (exported unbound for tests); `index.ts` is the real process entrypoint,
  including SIGTERM/SIGINT handling that stops accepting new connections,
  lets in-flight ones finish, then closes the DB pool before exiting —
  needed for clean deploys on any platform that sends SIGTERM (Render,
  Railway, Fly, etc. all do on every restart/redeploy).
- `src/middleware/auth.ts` (`requireAuth`) — the authentication layer.
  Verifies `Authorization: Bearer <token>` against `sessions` (hashing the
  presented token and looking up by hash, never comparing raw secrets),
  rejecting missing/malformed/unknown/expired/revoked tokens and tokens
  belonging to a soft-deleted user with the same generic 401 in every
  case, so a response can't be used to distinguish *why* a token failed.
  Attaches `req.user`/`req.session` — the only source of "who is making
  this request" anywhere in the API; no route reads an id from a
  param/query/body.
- `src/middleware/errorHandler.ts` — centralized error handling. Anything
  that isn't a deliberately-thrown `HttpError` (`src/lib/httpError.ts`) is
  treated as unexpected and never exposes its real message to the client
  (full detail goes to the server log only; a short `detail` field is
  added back only outside production, for local debugging).
- `src/middleware/rateLimit.ts` — one global limiter (120 req/min/IP) for
  now; login/QR endpoints get their own, stricter one once Milestones 3-4
  add them.
- `src/middleware/validate.ts` — a generic Zod-based validation middleware
  factory. No route needs it yet (`/health` and `/user/me` take no client
  input) — covered by its own unit test in the meantime; its first real
  caller is Milestone 3's account creation/login bodies.
- `src/middleware/requestLogger.ts` — structured JSON request logs
  (method/path/status/duration/user id, no bodies/headers/query strings)
  with a per-request id echoed as `X-Request-Id` and included in error
  responses for support correlation.
- `src/routes/health.ts` (`GET /health`, unauthenticated) and
  `src/routes/me.ts` (`GET /user/me`, authenticated) — the first two real
  endpoints, chosen specifically to exercise the auth middleware and
  prove cross-user isolation without depending on any feature from a
  later milestone.
- `src/security/tokens.ts` — shared `generateToken`/`hashToken` (random
  256-bit tokens, SHA-256 hashed at rest), used by both the auth
  middleware and the test fixtures; will be reused by Milestone 3's
  login/refresh and Milestone 4's QR tokens.
- Test infrastructure: `vitest.config.ts`, `tests/setup.ts`,
  `tests/helpers/{db,auth}.ts`, and three test files (16 tests). Tests
  require a dedicated `TEST_DATABASE_URL` (never `DATABASE_URL`) — see
  `.env.test.example` — so the suite's between-test `TRUNCATE` can never
  land on a real database by accident.
- `.github/workflows/server-ci.yml` — added a second job, `test`, running
  the suite against a throwaway `postgres:16` service container (separate
  from the `db` job's real-Neon migration check). Needs no secret at all,
  so full test coverage runs the same way on every push.

**Tests performed:**
- `npm run typecheck` — clean throughout.
- `npm audit` — 0 vulnerabilities after adding express/helmet/
  express-rate-limit/zod/supertest.
- `npm test` locally against a dedicated local `mangotv_test` database —
  **16/16 passed**, covering: no/malformed/empty/unknown/expired/revoked
  token, a soft-deleted user's token, a valid token, cross-user isolation
  (a spoofed `?id=` query param has no effect; two users' tokens never
  cross), the 404 handler, rate-limit headers, and the validate()
  middleware's accept/reject paths.
- Manual smoke test against a *real* running server (not just supertest's
  in-process simulation): started `npm run dev`, confirmed `GET /health`,
  an unauthenticated `GET /user/me` (401), an unknown route (404), and —
  after seeding a real session directly into the local dev database — a
  valid token successfully authenticating over actual HTTP, all with
  Helmet's security headers present. Seeded row deleted immediately after.

**Issues discovered (self-review before marking complete):**
- No graceful shutdown handling in `index.ts` — a SIGTERM (sent by every
  major deploy platform on restart/redeploy) would have killed in-flight
  requests and left DB connections to time out on their own instead of
  closing cleanly.
- `trust proxy` is set to trust exactly one hop, which is correct for a
  single reverse proxy in front (true of every deployment target being
  considered) but would need revisiting — not tightening blindly, actually
  reconsidering — if a future deployment adds a second hop (e.g. a
  separate CDN) in front of that, since over-trusting `X-Forwarded-For`
  makes the rate limiter spoofable.

**Issues fixed:**
- Added the SIGTERM/SIGINT handler described above.
- Documented the `trust proxy` assumption explicitly in `app.ts` as
  something to re-check at actual deployment time (Milestone 17), rather
  than leaving it an unstated assumption.

**Deliberately not built yet (belongs to later milestones, not scope creep):**
account creation/login endpoints (Milestone 3), QR auth (Milestone 4),
CORS (no browser-facing page exists until Milestone 4's activation page,
and no CORS policy is the secure default until then), and the
settings/watchlist/history/addon endpoints (Milestones 6-9).

**Milestone 2 is complete.**

## Milestone 3 — User Account System

**Status:** Complete.

**Changes:** No changes to the Android app or Milestone 1's schema. Adds
real account creation, login, logout, refresh, and session management on
top of Milestone 2's foundation:

- `src/security/password.ts` — Argon2id hashing (`argon2` package), with
  OWASP/RFC 9106's recommended interactive-login parameters (19 MiB
  memory, t=2, p=1) pinned explicitly rather than relying on the
  library's own default in case it ever changes.
- `src/schemas/auth.ts` — Zod schemas for register/login/refresh bodies:
  email normalized (trimmed, lowercased) to match the `users` table's
  `email = lower(email)` constraint, password length-only requirements
  (min 8, no forced complexity — modern NIST guidance), `deviceId`
  required as a UUID. This is validate()'s first real caller since
  Milestone 2 built it ahead of having one.
- `src/services/authService.ts` — the actual account logic:
  - `register` — hashes the password, then inserts the user + device +
    session as one transaction (all-or-nothing).
  - `login` — verifies the password and returns the same generic
    "Invalid email or password" whether the email doesn't exist or the
    password is wrong. Also closes a timing side-channel found during
    self-review: an unknown email used to skip the argon2 verify
    entirely, making that response measurably faster than a
    known-email-wrong-password one — now it always runs exactly one
    verify (against a dummy hash when there's no real user), so response
    timing can't be used to enumerate which emails have accounts.
  - `refresh` — a single atomic `UPDATE ... FROM ... WHERE ... RETURNING`
    that validates (unexpired/unrevoked session, non-deleted user,
    non-revoked device) and rotates both tokens in one statement, so
    there's no separate check-then-act race window. Rotating the access
    token turned out to invalidate the *previous* access token
    immediately too (one `access_token_hash` column per session, simply
    overwritten) — confirmed via a manual smoke test, then locked in with
    its own automated test, since it's a stricter and better property
    than what the original design comment assumed.
  - `logout` — revokes only `req.session.id` (never a client-supplied
    session id).
  - `listSessions` / `revokeSession` — list/revoke a user's own sessions;
    revoking a session id that exists but belongs to someone else returns
    404 (not 403), so the response can't confirm another user's session
    id is real. `listSessions` also excludes sessions on a
    remotely-revoked device, matching `requireAuth`'s own check
    (self-review catch — it hadn't originally).
- `src/middleware/auth.ts` — `requireAuth` now also joins `devices` and
  rejects a session whose device has been remotely revoked (the
  `devices.revoked_at` column existed since Milestone 1 but nothing read
  it until now).
- `src/middleware/rateLimit.ts` / `src/routes/auth.ts` — a stricter
  10-req/min-per-IP limiter on the whole `/auth` router (on top of the
  general 120/min one). Refactored both rate limiters and `authRouter`
  from module-level singletons into factories constructed fresh inside
  `createApp()` — the limiters carry in-memory counters, and a shared
  singleton meant one test's auth calls silently ate into another test's
  budget (found by running the test suite, not by inspection).
- New endpoints: `POST /auth/register`, `POST /auth/login`,
  `POST /auth/refresh`, `POST /auth/logout` (authenticated),
  `GET /auth/sessions` (authenticated), `DELETE /auth/sessions/:id`
  (authenticated).

**Tests performed:**
- `npm run typecheck` — clean throughout, including working around two
  real TS friction points: `argon2`'s named (not default) exports needing
  a namespace import, and its `HashOptions` type (not `Options`).
- `npm audit` — 0 vulnerabilities after adding `argon2`.
- `npm test` locally against `mangotv_test` — **43/43 passed**: account
  creation (including password never stored in plaintext, duplicate-email
  rejection, weak-password/bad-email/bad-deviceId rejection), login
  (correct credentials, case-insensitive email, wrong password, unknown
  email producing an identical response, independent sessions per
  device), refresh (rotation, the new access token working, the *old*
  access token immediately failing, replay of an already-used refresh
  token failing, expired refresh token, revoked session, revoked device),
  logout (revokes the current session, that session's access *and*
  refresh tokens both stop working immediately after), session listing
  and revocation (never shows or revokes another user's sessions, 404 —
  not a leak — on someone else's session id, 400 on a malformed one).
- Manual smoke test against a real running server: register → /user/me →
  /auth/sessions → /auth/refresh → /auth/logout → confirmed the
  now-revoked session's access token stops working, all over actual HTTP.
  This smoke test is what surfaced the "refresh invalidates the old
  access token too" behavior in the first place, before it became an
  automated test. Seeded data deleted immediately after.

**Issues discovered (self-review before marking complete):**
- The login timing side-channel described above.
- `listSessions` not excluding a revoked device's session.
- The rate-limiter/router singleton-sharing bug the test suite itself
  surfaced (test isolation issue, not a production bug, but the
  underlying "shared mutable state across app instances" pattern was a
  real architectural smell worth fixing rather than working around).

**Issues fixed:** all three, described above alongside where they were found.

**Milestone 3 is complete.**

## Milestone 4 — QR Authentication

**Status:** Complete.

**Changes:** No changes to the Android app yet (that's Milestone 5 —
this milestone is the backend flow and the phone/web side of it only).

- `migrations/0012_qr_auth_sessions_device_info.sql` — adds
  `device_name`/`platform` to `qr_auth_sessions`, captured at creation
  time so the eventual `devices` row gets a real name instead of falling
  back to generic defaults. Added as a new migration rather than editing
  0005, since 0005 is already applied to the real Neon project.
- `src/services/authService.ts` refactored to export three reusable
  pieces — `insertUser`, `verifyCredentials` (including the timing-safe
  dummy-hash check), `createSessionForDevice` — so register/login and
  the new QR flow share the same account/session logic instead of
  duplicating it.
- `src/services/qrAuthService.ts` — the actual flow:
  - `createQrSession` — random 256-bit token, hashed at rest, 10-minute
    expiry.
  - `resolveQrSession` — a read-only status peek for the activation page.
    Deliberately separate from the TV's poll endpoint: if the same
    endpoint both checked status *and* issued tokens, the web page
    loading and checking status could itself consume the one-time token
    issuance meant for the TV.
  - `completeQrSession` — called once the activation page submits
    credentials. Resolves the account (create or verify) and marks the
    QR session completed, all in one transaction — a failure partway
    through (e.g. a duplicate-email conflict) rolls back cleanly and
    leaves the QR session still usable for another attempt (tested).
    Deliberately does **not** create the real device/session/tokens at
    this point.
  - `pollQrSession` — the TV's endpoint, and the *only* place that ever
    creates the real device/session and issues tokens: it does so at the
    moment of consumption via one atomic `UPDATE ... WHERE status =
    'completed' ... RETURNING`, which can match a given token at most
    once. This is also why raw tokens are never persisted anywhere even
    transiently — they're generated and handed to the caller in the same
    request that creates their (hashed-at-rest) session row.
- `src/routes/qr.ts` mounted at `/auth/qr` as its **own** router, not
  nested under the existing auth router — that router's blanket 10/min
  limiter is right for register/login but would break legitimate TV
  polling (a TV checking every 2-3s would exhaust it in seconds).
  `/create` and `/complete` share the strict limiter (they're exactly as
  much a credential-guessing/account-spam surface as register/login);
  `/status` gets its own 40/min limiter sized for polling;
  `/resolve` relies on the general limiter (called once per page load).
- `public/activate.html` + `activate.js` — the activation page, served by
  this same backend (co-hosting means its `fetch()` calls to `/auth/qr/*`
  are same-origin, so no CORS configuration was needed at all). No
  external scripts/styles/fonts, so Helmet's default CSP needed no
  changes. Sign-in/create-account tabs, a pre-check against `/resolve` so
  an expired/used code shows a clear message instead of a live form,
  `.textContent` everywhere a message is rendered (no `innerHTML`, so no
  reflected-content XSS surface).
- `.env.example` / `config/env.ts` cleanup: removed `JWT_SECRET` and
  `QR_AUTH_SECRET`, both listed in the original spec as expected
  placeholders but never actually needed — this design uses opaque,
  random, hashed-at-rest bearer tokens throughout (sessions *and* QR
  alike), never JWTs or HMAC-signed values, so neither secret ever found
  a real job. `API_BASE_URL` is now genuinely required, but scoped as a
  lazily-evaluated `getApiBaseUrl()` rather than a field on the shared
  `env` object — that object is imported by `db/pool.ts`, and therefore
  by `migrate.ts`/`verify-schema.ts`, which have nothing to do with QR
  auth and shouldn't need it set just to run a migration.

**Tests performed:**
- `npm run typecheck` / `npm audit` — clean.
- `npm test` locally against `mangotv_test` — **60/60 passed** (up from
  43): QR generation, resolve status transitions (pending/expired/
  not_found, and confirmed non-mutating), the full create→complete→poll
  flow for both account creation and existing-account sign-in, wrong
  password leaving the QR session still usable, expiration, replay
  prevention (a second poll after consumption reports expired, never
  hands out tokens twice), completing an already-completed or expired
  session failing cleanly (410), a duplicate-email QR registration
  failing the same way direct registration does, two fully independent
  simultaneous QR sessions on different devices never cross-contaminating
  tokens or accounts, and the activation page itself being served at the
  exact URL the QR code encodes.
- Manual smoke test against a real running server, over actual HTTP:
  create → resolve (pending) → status (pending) → complete (204) →
  status (delivers real tokens) → second status (expired) → the returned
  access token working on `/user/me`. This is what caught a real gap
  before it reached CI: the new migration had only been applied to the
  test database automatically (via `pretest`), not to the local dev
  database, so the first smoke-test attempt failed with a clear "column
  does not exist" error — not a code bug, but a reminder that automated
  tests and manual smoke tests exercise different databases and both are
  worth running.

**Issues discovered (self-review before marking complete):** none required
a code fix beyond one minor robustness gap — `activationUrl()` didn't
strip a trailing slash from `API_BASE_URL`, which would have produced a
broken double-slash URL for anyone who configured it with one.

**Issues fixed:** added the trailing-slash strip.

**Deliberately not built yet:** a periodic cleanup job for expired/consumed
`qr_auth_sessions` rows — they're small, inert, and harmless to accumulate
at this scale, and a scheduled job is real infrastructure this milestone
doesn't otherwise need. The actual Fire TV screens that call these
endpoints (QR display, polling from the app, navigation gating) are
Milestone 5, not this one.

**Milestone 4 is complete.**

## Milestone 5 — Fire TV App Integration (Auth Screens)

**Status:** Complete.

**Changes:** First milestone touching the Android app. Wires the existing
backend/QR flow (Milestones 3-4) into real Fire TV screens — every new
network call the TV makes goes through `AuthApiClient`, which only ever
calls `/auth/qr/create`, `/auth/qr/status`, `/auth/refresh`, and
`/auth/logout`. The TV never collects or transmits a password; account
creation and sign-in happen exclusively on the phone/web activation page
from Milestone 4.

- `gradle/libs.versions.toml` / `app/build.gradle.kts` — added
  `tink-android:1.19.0` (session encryption), `junit:4.13.2` +
  `kotlinx-coroutines-test` (unit tests, `testImplementation` only).
  `API_BASE_URL` is read from the gitignored `local.properties` into a
  `BuildConfig` field, with a deliberately-invalid fallback
  (`https://not-configured.invalid`) so a missing config fails loudly
  instead of silently pointing nowhere.
- `data/auth/TokenCipher.kt` — encrypts the session blob at rest via Tink
  (`AndroidKeysetManager` + Android Keystore-backed `AES256_GCM`), not
  the now-deprecated (2025) `androidx.security.crypto`
  `EncryptedSharedPreferences`. This matters concretely because the
  manifest sets `allowBackup="true"`: without it, an `adb backup`
  extraction or a rooted-device file read would hand over a live bearer
  token in plain text.
- `data/auth/DeviceIdentity.kt` — a locally-generated, non-secret
  per-install UUID (plain, unencrypted DataStore) sent as `deviceId` on
  QR-session creation. Not a hardware serial/ANDROID_ID/MAC address, per
  the project's no-invasive-fingerprinting requirement.
- `data/auth/Session.kt` — `Session`/`AuthenticatedUser` data classes.
  Expiry is stored as epoch millis (converted once at the network
  boundary) rather than re-parsing ISO-8601 strings on every check.
  `isAccessTokenValid()` builds in a 30-second safety margin so a request
  starting just before expiry doesn't race the clock and arrive
  server-side already expired.
- `data/auth/SessionManager.kt` — persists the current `Session`,
  encrypted via `TokenCipher`, in its own DataStore file. `TokenCipher` is
  constructed lazily, not inline, because its `init` does real synchronous
  Android Keystore work; deferring it to first actual use (always inside
  `Dispatchers.IO`) keeps that work off the main thread despite
  `AuthRepository` being constructed eagerly in `AppContainer` during
  `Application.onCreate()`.
- `util/Iso8601.kt` — a hand-rolled `ThreadLocal<SimpleDateFormat>` parser
  for the server's UTC timestamps. minSdk 23 predates `java.time` and no
  desugaring is configured, so a date library or `java.time` weren't
  options.
- `data/network/{ApiException,AuthDtos,AuthApiClient}.kt` — OkHttp +
  kotlinx.serialization, mirroring `StremioAddonClient`'s existing style.
  `ApiException` carries a real HTTP status code, distinct from a plain
  `IOException` for network-level failures — callers rely on this
  distinction, since only a confirmed 401 should ever clear a locally
  stored session.
- `data/auth/AuthRepository.kt` — the single seam the rest of the app
  talks to: `createQrSession`, `pollQrSession` (maps the server's
  `pending`/`completed`/anything-else to a `QrPollOutcome` sealed type),
  `ensureFreshSession` (silently refreshes when the access token is
  stale; a confirmed 401 clears the session, a bare `IOException` leaves
  it alone so a dead network connection can't look like a revoked
  credential), and `logout` (best-effort server call, unconditional local
  clear).
- `AppContainer.kt` — `authRepository` added as an eager singleton
  (same rationale as the existing `addonRepository`): the auth gate is
  the first screen shown and needs an immediate answer, which is safe now
  that the expensive Keystore step is deferred inside `SessionManager`.
- `navigation/{MangoRoutes,MangoNavHost}.kt` — new routes
  `auth/gate`, `auth/start`, `auth/qr/{intent}`, `settings/account`;
  `AUTH_GATE` is now the nav graph's `startDestination`. Added a
  `navigateClearingBackStack()` helper
  (`popUpTo(navController.graph.id) { inclusive = true }`) used both by
  the auth gate (so neither branch it resolves to is reachable via Back)
  and by sign-out (so the app can't be backed into a signed-out user's
  screens).
- `ui/auth/{AuthGateViewModel,AuthGateScreen}.kt` — a local-only,
  fast check (no network round trip gates navigation): a session is
  treated as good enough to proceed on as long as its refresh token
  hasn't expired, since the access token can always be silently renewed
  afterwards. If a session that looked usable locally turns out to be
  dead server-side, the next call that actually needs the network (from
  Milestone 6 onward) is what discovers that, not this screen.
- `ui/auth/AuthStartScreen.kt` — "Sign In" / "Create Account", both
  leading to the same QR flow; the distinction is display-only, since the
  activation page always lets the user pick regardless.
- `ui/auth/{QrSignInViewModel,QrSignInScreen}.kt` — requests a QR
  session, polls it every 2.5s, and transparently swaps in a fresh session
  if the current one expires while still waiting (the "QR
  expiration"/"QR refresh" requirements, satisfied without user action).
  Deliberately splits `uiState` (Loading/Ready/Error — only for "can't
  create a session at all") from a separate `pollingDegraded` flag (a
  small inline "still trying…" indicator after 4 consecutive poll
  failures) so a transient network hiccup mid-poll can't yank a
  perfectly valid, already-displayed QR code off screen.
- `ui/settings/{SettingsScreen,AccountViewModel,AccountScreen}.kt` — a
  new "Account" row at the top of Settings. `AccountScreen` is
  deliberately minimal (signed-in identity + Sign Out only) — device
  management (Milestone 3's `/auth/sessions`), "sync existing data"
  prompts, and account switching are later milestones. What's here exists
  so a signed-in build is actually re-testable (create account → sign out
  → sign in again) without clearing app data.
- `.github/workflows/build-apk.yml` — added a `Run unit tests`
  (`./gradlew testDebugUnitTest`) step before `assembleDebug`, so JVM
  unit tests run in CI going forward, not just for this milestone.

**Tests performed:**
- New JVM unit tests (no Android SDK/emulator exists in this sandbox, so
  these are the only automated Android-side checks available):
  `SessionTest` (access-token safety margin, both tokens' expiry
  boundaries — 5 cases) and `Iso8601Test` (parses date/time/millisecond
  components correctly, and cross-checked against an independently
  computed epoch value for `2024-01-01T00:00:00.000Z`, not just
  round-tripped through the same parser).
- Full manual re-read of every new/modified file after writing them all
  (this sandbox cannot compile Kotlin locally), specifically checking:
  wire-format field names in `AuthDtos.kt`/`AuthApiClient.kt` against the
  actual server schemas/routes (`schemas/qr.ts`, `routes/qr.ts`,
  `routes/auth.ts`) field-by-field — `deviceId`/`deviceName`/`platform`,
  the `pending`/`completed`/`expired` status strings, and the
  refresh/token-pair response shape all match exactly; every new
  composable's callback signature against its actual call site in
  `MangoNavHost.kt`; and the `SessionManager`/`AppContainer`
  construction-order/threading argument above.
- `build-apk.yml` (`testDebugUnitTest` + `assembleDebug`) is the first
  real compilation of all this Kotlin — pending CI confirmation post-push.

**Issues discovered (self-review before marking complete):**
- `QrSignInViewModel`/`QrSignInScreen`'s first draft used one combined
  error state, which would have replaced a valid, already-displayed QR
  code with a full-screen error on a single transient poll failure.
- `TokenCipher`/`SessionManager`/`AuthRepository` being constructed
  eagerly in `AppContainer` (main thread, during `Application.onCreate()`)
  combined with `TokenCipher`'s synchronous Keystore/Tink `init` work
  risked janking app startup.
- `androidx.security.crypto`'s `EncryptedSharedPreferences` — the more
  obvious choice for encrypted local storage — is deprecated as of 2025.

**Issues fixed:**
- Split `QrSignInViewModel`'s state into `uiState` (Loading/Ready/Error)
  and a separate `pollingDegraded` flag, only surfaced after 4 consecutive
  poll failures, leaving a displayed QR code on screen throughout.
- Made `SessionManager`'s `cipher` property `by lazy`, deferring
  `TokenCipher`'s Keystore work to first actual use, which always happens
  inside `Dispatchers.IO`.
- Used Tink directly (`AndroidKeysetManager` + Android Keystore) instead
  of `EncryptedSharedPreferences`.
- **CI caught a real compile error** the manual re-read missed:
  `AuthGateScreen.kt`, `QrSignInScreen.kt`, and `AccountScreen.kt` all use
  Kotlin property-delegate syntax (`by`) on the `State<T>` returned from
  `collectAsStateWithLifecycle()`, which requires
  `import androidx.compose.runtime.getValue` to resolve — present in
  every other screen in the app, missed in these three new ones. Fixed by
  adding the import to all three; confirmed against the rest of the
  codebase that this is the established convention every existing screen
  already follows, not a one-off workaround.
- Reworked `AuthStartScreen.kt`'s visual design (see below) to match a
  reference mockup the user provided after this milestone's first push.

**Post-push design revision:** the user supplied a reference mockup for
the sign-in landing screen after the first push (logo, a two-tone
"Your Entertainment, Your Way" headline, a description line, a full-width
filled "Log In" button and a full-width outlined "Sign Up" button — both
with a leading icon and a trailing chevron — and a "Scan a QR code..."
hint with a QR icon at the bottom). Applied to `AuthStartScreen.kt`:
- `MangoButton` gained an optional `trailingIcon` parameter (defaults to
  `null`, so every other existing caller is unaffected) — when set, the
  button's internal `Row` switches to `fillMaxWidth()` +
  `Arrangement.SpaceBetween` so the trailing icon pins to the button's far
  edge; otherwise its layout is byte-for-byte what it was before.
  Repurposed for full-width, list-item-style buttons only.
  `AuthStartScreen`'s two buttons are otherwise unchanged functionally —
  "Log In" and "Sign Up" both still lead to the same QR flow.
- Content lives in a `Column` inside a `Box` (mirroring `HeroSection`'s
  existing `widthIn(max = ...)`-capped-column-inside-a-filled-`Box`
  pattern) rather than chaining `fillMaxSize()` and `widthIn()` directly
  on one node — the latter would let the column's own reported size
  shrink to its capped width and stop the background from painting the
  rest of the screen, since a single-node modifier chain's outer
  `fillMaxSize()` ultimately reports back whatever size bubbles up from
  its innermost child. Caught and corrected during this same review
  before it ever reached CI.

**Not yet verifiable in this sandbox:** actual on-device behavior (fresh
install → QR scan → sign-in on phone → TV proceeds; existing authenticated
user skipping straight to Home; an expired-refresh-token user landing back
on `AuthStartScreen`) requires a physical Fire TV device or a working
Android emulator, neither of which exists here — see `build-apk.yml`'s
removed smoke-test job note for why a GitHub-hosted emulator isn't a
substitute. Code-level correctness (compilation via CI, wire-format
matching against the real backend, unit-tested pure logic) is as far as
this sandbox can verify; real end-to-end verification is on the user's own
hardware.

**Milestone 5 is complete.**

## Milestone 6 — User Settings Cloud Sync

**Status:** Complete.

**Changes:** The first real data-sync domain, covering the two settings
domains that already existed locally (Home Rows order/hidden state, and
Player autoplay/skip-intro) — establishes the pull-on-login/push-on-change
pattern later milestones (watchlist, addons, watch history) will reuse,
without yet building a generic SyncManager/retry-queue abstraction for a
second domain that doesn't exist yet.

Backend:
- `schemas/settings.ts` — Zod schema for the PUT body, mirroring
  `user_settings`' columns (already created in Milestone 1) exactly.
  `updatedAt` is validated as an ISO-8601 UTC string via `z.iso.datetime()`.
- `services/settingsService.ts` — `getUserSettings` (returns the column
  defaults, not an error, for an account that's never synced) and
  `upsertUserSettings`, which implements **last-write-wins keyed on the
  client's own local mutation timestamp**, not receive order — comparing
  by receive order instead would let a device that was offline for a
  while overwrite a genuinely newer change from elsewhere just by
  reconnecting later. The comparison and the write happen in one atomic
  `INSERT ... ON CONFLICT DO UPDATE ... WHERE EXCLUDED.updated_at >
  user_settings.updated_at` statement (the same atomic-SQL shape used
  throughout the auth/QR flows), so two concurrent pushes can't race each
  other into an inconsistent result. Always returns the row's current
  authoritative state afterward — the caller's own write if it won, or
  whatever was already there if it lost — so a client can just persist the
  response as its new local cache either way.
- `routes/settings.ts` — `GET`/`PUT /user/settings`, both `requireAuth`,
  mounted alongside the existing `/user/me` router in `app.ts`.

Android:
- `data/network/{SettingsDtos,SettingsApiClient}.kt` — mirrors
  `AuthApiClient`'s existing OkHttp+kotlinx.serialization style. Every call
  here is authenticated (no unauthenticated path through this client at
  all), so the access token is a required parameter on every method.
- `util/Iso8601.kt` — gained `nowString()` (the same `SimpleDateFormat`
  instance already used for parsing can format too), for stamping a local
  mutation's `updatedAt` before pushing it.
- `data/provider/HomeRowPreferencesRepository.kt` and
  `data/player/PlayerPreferencesRepository.kt` — each gained an
  `applyRemote(...)` method (persists a server value locally) and an
  `onLocalChange` hook fired only after a genuine local mutation, never
  from `applyRemote` — this is what stops a value just pulled down from
  the server from immediately triggering a redundant push right back up.
- `data/sync/SettingsSyncRepository.kt` (new) — `pullFromServer()` (called
  once per launch when the auth gate finds an already-usable session, and
  once right after a fresh QR sign-in) and a `pushToServer()` wired to
  both repositories' `onLocalChange` hooks. Both are fire-and-forget:
  pulling must never delay getting the user into the app, and a failed
  push isn't queued — the next local change, or the next login's
  pull-then-reconcile, is what recovers from a transient failure.
- `AppContainer.kt` — `homeRowPreferencesRepository` and
  `playerPreferencesRepository` changed from lazy to eager, and
  `settingsSyncRepository` added as eager alongside them. Cloud sync means
  a pull has to write into both local caches on every launch regardless of
  whether the user has visited Home Rows settings or started playback yet
  that session, so the previous "only construct when that specific screen
  is first visited" laziness no longer reflects how these are actually
  used — see the file's own updated doc comment for the full reasoning.
- `AuthGateViewModel.kt` / `QrSignInViewModel.kt` — call
  `settingsSyncRepository.pullFromServer()` (fire-and-forget, after the
  navigation decision) on an already-usable session and right after a
  fresh sign-in, respectively.

**Tests performed:**
- `npm run typecheck` / `npm audit` — clean.
- `npm test` locally against `mangotv_test` — **72/72 passed** (up from
  60): defaults for a never-synced account, first-push creates the row and
  echoes it back, a later GET reflects a push, a strictly-newer `updatedAt`
  overwrites, an older `updatedAt` is rejected (the response is the
  still-current *newer* settings, not the stale write), an **equal**
  `updatedAt` is also rejected (proving the comparison is strictly-greater,
  not greater-or-equal), validation failures (missing fields, wrong types,
  a non-ISO-8601 `updatedAt`), 401s with no Authorization header, and
  cross-user isolation (one account's settings invisible to and unaffected
  by another's).
- Android: no new pure-logic unit tests this milestone (no new branching
  logic that isn't already exercised by the backend tests above or by
  Milestone 5's existing `SessionTest`/`Iso8601Test`); verified instead by
  a full manual re-read of every new/changed file, cross-checking every
  wire-format field name against the actual backend schema/routes, and the
  `build-apk.yml` CI compile below.

**Issues discovered (self-review before marking complete):**
- `AuthRepository.ensureFreshSession()` had a latent concurrent-refresh
  race that Milestone 5 never exercised hard enough to hit, but Milestone
  6 makes a real risk: the backend rotates the refresh token on every use,
  so two overlapping callers (now plausible — a settings pull on launch, a
  settings push right after, the gate's own fire-and-forget refresh, all
  independently calling this) sharing the same still-valid refresh token
  would race. The first to land rotates it; the second then gets a genuine
  401 for a token that was fine microseconds earlier, which the function
  would otherwise (correctly, in isolation) read as "this refresh token is
  dead" and spuriously sign the user out.

**Issues fixed:**
- Wrapped `ensureFreshSession()`'s body in a `Mutex`, so overlapping
  callers queue instead of racing — a second caller now always waits for
  the first and sees its already-refreshed result instead of colliding
  with it.

**Deliberately not built yet:** a generic `SyncManager`/retry-queue
abstraction (mentioned in Milestone 0's plan as introduced "incrementally
across milestones") — with only one sync domain built so far, generalizing
now would be guessing at its shape rather than factoring out something
proven; periodic/foreground re-sync beyond login and app-launch, which the
original plan's "Sync architecture" section also mentions — login and
cold-start-with-a-valid-session are the two triggers this milestone
covers, and a background periodic scheduler is real infrastructure this
milestone doesn't otherwise need yet.

**Milestone 6 is complete.**

## Milestone 7 — Watchlist / My List Sync

**Status:** Complete.

**Changes:** The second cloud-sync domain, and the first genuinely
item-level one — `watchlist_items` (created in Milestone 1, untouched
since) already had the right shape for this (natural key on `(user_id,
provider_id, content_id, content_type)`, `deleted_at` for soft-delete), so
this milestone needed no new migration, only the API and sync layers on
top of it.

Backend:
- `schemas/watchlist.ts` — `watchlistItemBodySchema` (POST body) and
  `watchlistDeleteQuerySchema` (DELETE query params — a DELETE request has
  no body across every HTTP client the two sides here actually use, so the
  natural key + `updatedAt` travel as query params instead, validated by
  the same `validate()` middleware Milestone 3 built, extended here to
  cover `req.query` for the first time).
- `services/watchlistService.ts` — `listActiveWatchlist` (the pull path);
  `upsertWatchlistItem` and `removeWatchlistItem`, both the same atomic
  `INSERT/UPDATE ... WHERE EXCLUDED.updated_at > watchlist_items.updated_at
  ... RETURNING` shape Milestone 6 established for settings, applied per
  item instead of per account. `upsertWatchlistItem` never touches
  `added_at` in its `DO UPDATE` — removing and re-adding the same title is
  a metadata update to one durable slot (clearing `deleted_at`), not a
  fresh row, matching migration 0009's own header comment.
  `removeWatchlistItem` returns `null` only when the row never existed for
  this user at all (a pre-Milestone-7 local-only item this device never
  pushed) — nothing server-side to reconcile in that case; when a row does
  exist, it always returns the item's current state, whether this call
  actually removed it or lost a last-write-wins race to a newer write
  elsewhere (surfaced to the caller as a still-`null` `deletedAt`).
- `routes/watchlist.ts` — `GET`/`POST`/`DELETE /user/watchlist`, all
  `requireAuth`, mounted alongside settings/me in `app.ts`. `POST` and a
  successful/raced `DELETE` both return `200` + the item's current state
  (including `deletedAt`, so the caller can tell "active" apart from "was
  removed since I last knew" from the same response shape either endpoint
  returns); `DELETE` returns a bare `204` only for the never-existed case.
  Deliberately does **not** expose `watchlist_items.id` (the server-side
  UUID) anywhere in the API — the client identifies an item by its natural
  key, which it already has, so there was never a reason to round-trip a
  server-generated id back down first.

Android:
- `data/network/{WatchlistDtos,WatchlistApiClient}.kt` — mirrors
  `SettingsApiClient`'s OkHttp+kotlinx.serialization style.
  `removeItem()`'s DELETE carries its four params via `HttpUrl.Builder`
  (correct percent-encoding for a `contentId` that might contain colons or
  other reserved characters — some Stremio-addon ids do), returning `null`
  on `204` and the decoded item otherwise.
- `data/provider/MyListRepository.kt` — `SavedListItem` gained `updatedAt`
  (defaulted, so a JSON blob persisted by a pre-Milestone-7 build still
  decodes); a new `WatchlistChange` sealed interface (`Added`/`Removed`)
  carries exactly what changed to a new `onLocalChange` hook, fired only
  from `toggle()`, never from the new `applyRemote(items)` (same
  never-fired-from-applyRemote rule Milestone 6 established, so a
  server-pulled list can't turn around and trigger a redundant push right
  back up). `applyRemote` replaces the local list wholesale on pull — safe
  here specifically because *push* stays item-level; pull legitimately
  does mean "here is the whole current list."
- `data/sync/WatchlistSyncRepository.kt` (new) — `pullFromServer()` (same
  two call sites as `SettingsSyncRepository`: an already-usable session at
  the auth gate, and right after a fresh QR sign-in) and a
  `pushToServer(change)` wired to `onLocalChange`, dispatching to
  `addOrUpdateItem`/`removeItem` by the change's type. A `reconcile(dto)`
  step applies each push's *authoritative* response back into the local
  list — the common case is a no-op (the server just echoed this device's
  own write back), but it's what correctly restores an item locally if
  this device's remove lost a last-write-wins race to a near-simultaneous
  change elsewhere, or drops one if an add lost to a near-simultaneous
  remove elsewhere. Both `pullFromServer` and `reconcile` defensively skip
  (rather than crash on) any item whose `contentType` this build's
  `ContentType` enum doesn't recognize — a forward-compat safety net for
  build/backend version skew, not a case that can happen today.
- `AppContainer.kt` — `myListRepository` changed from lazy to eager (see
  below) and `watchlistSyncRepository` added as eager, for the same
  reasons Milestone 6 gave `settingsSyncRepository`/its two repositories.
- `AuthGateViewModel.kt` / `QrSignInViewModel.kt` — call
  `watchlistSyncRepository.pullFromServer()` alongside the existing
  settings pull, at the same two call sites, same fire-and-forget posture.

**Tests performed:**
- `npm run typecheck` / `npm audit` — clean.
- `npm test` locally against `mangotv_test` — **92/92 passed** (up from
  72; 20 new): empty list for a never-synced account, add-and-echo,
  a later GET reflecting an add, a strictly-newer `updatedAt` overwriting
  metadata, an older `updatedAt` losing (current state returned, not the
  stale write), re-adding a removed item clears `deletedAt` and it
  reappears in GET, two different `providerId`s with the same `contentId`
  are distinct items (natural key includes `providerId`), remove-then-GET
  no longer shows the item, a stale-timestamped remove losing to a newer
  add (item stays active, response reflects that), an equal `updatedAt`
  not removing (strictly-greater-than, not greater-or-equal), a `204` for
  an item that was never synced, validation failures (missing fields, bad
  `contentType`, non-ISO-8601 `updatedAt`, missing/invalid DELETE query
  params), 401s with no Authorization header on all three endpoints, and
  cross-user isolation — including a dedicated test for bob attempting to
  remove alice's item by guessing her exact `(providerId, contentId,
  contentType)` with a far-future `updatedAt` engineered to win any
  last-write-wins race, confirmed scoped away entirely (every query/update
  in `watchlistService.ts` filters on `user_id` from the authenticated
  session, never a client-supplied value) rather than merely losing a
  race.
- Manual smoke test against a real running server, over actual HTTP (not
  just supertest): seeded a real session, then GET (empty) → POST (add) →
  GET (shows it) → DELETE (200, `deletedAt` set) → GET (empty again) →
  unauthenticated GET (401) — matching the exact request/response shapes
  above. Seeded data deleted immediately after.
- Android: no new pure-logic unit tests this milestone (same rationale as
  Milestone 6 — the branching logic that matters is exercised by the
  backend tests above); verified instead by a full manual re-read of every
  new/changed file, cross-checking wire-format field names against the
  actual backend schema/routes (`providerId`/`contentId`/`contentType`/
  `updatedAt`/`deletedAt` match exactly, including that `contentType`
  travels as the same `MOVIE`/`TV_SHOW` strings on both sides), confirming
  `return@withContext` from inside `WatchlistApiClient.removeItem`'s
  nested `.use { }` block is valid Kotlin (both `withContext` and `use`
  are inline, so the labeled non-local return correctly targets the outer
  `withContext` lambda — the same shape already used one level shallower
  elsewhere in this codebase, e.g. `DeviceIdentity.kt`), and the
  `build-apk.yml` CI compile below.

**Issues discovered (self-review before marking complete):**
- First draft made `watchlistSyncRepository` eager while leaving
  `myListRepository` as `by lazy` (to preserve its pre-existing
  laziness). That combination is self-defeating: `watchlistSyncRepository`
  reads `myListRepository` inside its own eager constructor call (to wire
  `onLocalChange`), which forces the lazy delegate to initialize
  immediately anyway — so the property would already read `by lazy` in
  the source while actually behaving fully eager at runtime, silently
  contradicting its own declaration.
- A pre-existing race, shared with (not introduced or worsened by) this
  milestone's design: each repository's own `init` block loads its
  persisted DataStore value asynchronously, and `applyRemote()` can in
  principle be called before that load finishes, letting the slower of
  the two "win" the `_items`/`_preferences` write. This already existed
  for Settings since Milestone 6; Milestone 7 extends the same pattern to
  My List rather than fixing it, since a real fix (e.g. awaiting the
  initial load before any pull is allowed to apply) is a change to the
  shared repository-initialization shape all synced domains use, not
  something scoped to watchlist specifically — a local DataStore read is
  reliably much faster than the network round trip(s) `pullFromServer()`
  needs first (`ensureFreshSession()`, then the actual GET), so this is
  believed low-probability in practice, but it is not proven eliminated.
  Flagged here rather than silently carried forward; worth fixing once,
  for every synced domain at once, alongside Milestone 10's
  `SyncManager`.

**Issues fixed:** the `myListRepository`/`watchlistSyncRepository`
laziness contradiction — `myListRepository` is now genuinely eager (its
declaration matches its actual runtime behavior), with `AppContainer`'s
doc comment updated to explain why, mirroring exactly how Milestone 6
documents the same tradeoff for `homeRowPreferencesRepository`/
`playerPreferencesRepository`.

**Deliberately not built yet:** bulk-pushing whatever is already sitting
in `MyListRepository` the first time this ships to an existing install —
until Milestone 11 ships, a pull always wins, so an existing local list
gets replaced by the (empty, for a brand new account) cloud state on first
sync, and only *future* toggles get pushed from that point on. This is the
same "migrating pre-existing local-only data is Milestone 11's job, not
this domain's sync layer's" boundary Milestone 0's plan and Milestone 6's
changelog both already established — repeated here explicitly rather than
left implicit, since unlike settings (where "empty" and "defaults" look
similar), a My List that appears to have been wiped is a much more visible
regression if a user hits it before Milestone 11 ships. The retry-queue/
DataStore-load-ordering race noted above is the other explicitly deferred
item.

**Milestone 7 is complete.**

## Milestone 8 — Watch History & Continue Watching

**Status:** Complete.

**Changes:** The first genuinely greenfield sync domain — per Milestone
0's audit, Continue Watching had UI display plumbing (`WatchProgress`,
`RowStyle.CONTINUE_WATCHING`, `ContentCard`'s progress-bar rendering) but
*zero* writer anywhere in the app before this milestone; the
`watch_history`/`continue_watching` tables (Milestone 1) existed but were
never written to either. This milestone builds the writer, the local
cache, and cloud sync together, as Milestone 0's plan always intended
("with sync as a first-class part of its design from the start, not
bolted on after a local-only version already shipped").

Backend:
- `schemas/watchProgress.ts` — `watchProgressBodySchema` (one playback
  report, validated for a matched season/episode pair — both present or
  both absent, since a half-null pair would silently produce a
  nonsensical `episode_key`) and `historyQuerySchema` (`limit` + `before`,
  a keyset cursor on `watched_at` rather than `OFFSET`, since
  `watch_history` — unlike settings/watchlist — has no bound on how large
  it grows for an active account).
- `services/continueWatchingService.ts` — `listActiveContinueWatching`
  (the GET read backing Home's row).
- `services/playbackProgressService.ts` — `recordProgress`, the actual
  write: one DB transaction that upserts `watch_history` (keyed by the
  existing `episode_key` generated column) and then either upserts
  `continue_watching` (not completed — same atomic
  `WHERE EXCLUDED.updated_at > ...` last-write-wins shape as
  settings/watchlist) or soft-deletes it (completed — a finished title
  isn't resumable, exactly matching migration 0011's own header comment
  about how `continue_watching` is maintained from application logic, not
  a trigger). Both tables are gated by the same client-supplied
  `watchedAt`, evaluated independently per row since a per-episode fact
  and a per-title pointer are different things that merely share a cause.
  Also `listWatchHistory` (paginated).
- `routes/history.ts` — `POST /user/watch-progress`,
  `GET /user/continue-watching`, `GET /user/history`, all `requireAuth`,
  mounted alongside settings/watchlist in `app.ts`. One write endpoint,
  not two, so a client never risks the two tables landing inconsistently
  across separate requests for what is really one playback event.

Android:
- `data/network/{ContinueWatchingDtos,PlaybackProgressApiClient}.kt` —
  mirrors `WatchlistApiClient`'s style. No client method for
  `GET /user/history` — the app has no History browse screen for it to
  feed (see "Deliberately not built" below), so only the two endpoints
  Home's Continue Watching row actually needs are wired up.
- `data/history/ContinueWatchingRepository.kt` (new) — DataStore-backed
  local cache, same JSON persistence pattern as `MyListRepository`.
  Deliberately has **no** `onLocalChange` hook: unlike My List/Settings
  (mutated from several independent UI call sites that each need to
  notify a sync layer), this domain has exactly one writer —
  `ContinueWatchingSyncRepository.reportProgress()`, called only by the
  player — so there's no separate "something changed locally, now tell
  sync" step to hook; that class *is* the step.
- `data/sync/ContinueWatchingSyncRepository.kt` (new) —
  `pullFromServer()` (same two call sites as the other two sync
  repositories) and `reportProgress(...)`, deliberately **not** `suspend`:
  the final "stopped playback" report fires from `PlayerScreen`'s
  `DisposableEffect.onDispose{}`, which is not a coroutine context, so
  this owns its own long-lived `CoroutineScope` and fires the local write
  + network push from there (the same shape `WatchlistSyncRepository`
  already uses for its push, just applied to a plain function called
  directly from Compose disposal rather than from a repository's
  `onLocalChange`). A `reconcile()` step applies the server's
  authoritative post-write item back into the local cache — usually a
  no-op, but what correctly restores or drops a locally-optimistic entry
  if a report lost a last-write-wins race to a near-simultaneous one from
  another device.
- `ui/player/PlayerViewModel.kt` — `resumePositionMs()` (a synchronous
  local-cache lookup, guarded on season/episode matching, used once when
  building the Ready state) and `reportProgress(positionMs, durationMs,
  completed)` (forwards to `ContinueWatchingSyncRepository`, after a
  `MIN_REPORTABLE_POSITION_MS` = 10s guard — resuming from a few seconds
  in isn't useful, and without it a Continue Watching entry would appear
  the instant playback merely starts).
- `ui/player/PlayerScreen.kt` — the actual "sensible update strategy"
  Milestone 8 calls for, instead of a report per position tick: a
  `LaunchedEffect(phase)` reports periodically (every 30s) while
  `Playing`, once on `Paused`, once on `Ended` (`completed = true`); the
  existing `DisposableEffect`'s `onDispose{}` gained one final report
  (read before `exoPlayer.release()`, since position/duration stop being
  meaningful after). `startPlayback()` now calls
  `exoPlayer.setMediaItem(mediaItem, resumePositionMs)` (ExoPlayer's
  standard "start at this position" overload) when a stored resume point
  exists for the exact title/episode being opened.
- `ui/home/HomeViewModel.kt` — a third independent `init{}` trigger
  (alongside the provider-fetch and Home-Rows-preferences ones) collects
  `continueWatchingRepository.items` and folds a `Continue Watching`
  `HomeSection` (`RowStyle.CONTINUE_WATCHING`) into the section list,
  always first, omitted entirely when empty. No changes needed to
  `ContentRow`/`ContentCard`/navigation at all — this `RowStyle` and its
  progress-bar/S·E-label rendering, and clicking through to Detail, were
  already fully built (display-only, per Milestone 0's audit); this
  milestone only had to start actually populating the row with real data.
  Deliberately **not** subject to Home Rows' order/hidden-state
  preferences (those exist for addon-supplied catalog rows).
- `AppContainer.kt` — `continueWatchingRepository`/
  `continueWatchingSyncRepository` added as eager singletons, same
  self-defeating-if-lazy reasoning as Milestone 7's `myListRepository`
  fix (documented directly in `AppContainer`'s own comment this time,
  rather than re-discovering it mid-review).
- `AuthGateViewModel.kt` / `QrSignInViewModel.kt` — call
  `continueWatchingSyncRepository.pullFromServer()` alongside the
  existing settings/watchlist pulls, same two call sites, same
  fire-and-forget posture.

**Tests performed:**
- `npm run typecheck` / `npm audit` — clean.
- `npm test` locally against `mangotv_test` — **112/112 passed** (up from
  92; 20 new): a movie report populates both tables; a later GET reflects
  it; `completed: true` clears `continue_watching` but keeps the
  `watch_history` row with `completed: true`; completing a title with no
  prior `continue_watching` row returns `continueWatching: null` rather
  than erroring; re-watching after completion (newer `watchedAt`)
  recreates an active row; switching episodes on the same show updates
  the *one* `continue_watching` row while creating a *second*
  `watch_history` row (proving the two tables' different keys behave as
  designed); a strictly-newer `watchedAt` overwrites and an older one
  loses to current state; `GET /user/history` pagination (`limit` +
  `before`, newest-first, exact-page-boundary assertions); validation
  failures (missing fields, invalid `contentType`, a half-null
  season/episode pair, negative `positionMs`, an out-of-range `limit`);
  401s with no Authorization header on all three endpoints; cross-user
  isolation, including a dedicated test confirming bob cannot mark
  alice's title completed by guessing her exact content id with a
  far-future `watchedAt` (his report lands as his own, separate, empty
  row set — alice's is untouched, since every query is scoped to
  `req.user!.id`, never a client-supplied id).
- Manual smoke test against a real running server, over actual HTTP:
  POST progress (in-progress) → GET continue-watching (shows it) → POST
  progress (`completed: true`) → GET continue-watching (empty) → GET
  history (shows the completed entry) → unauthenticated GET (401).
  Seeded data deleted immediately after.
- Android: no new pure-logic unit tests this milestone (same rationale as
  Milestones 6-7 — the branching logic that matters is exercised by the
  backend tests above); verified instead by a full manual re-read of
  every new/changed file, cross-checking wire-format field names against
  the actual backend schema/routes, confirming
  `exoPlayer.setMediaItem(mediaItem, resumePositionMs)` is the standard
  (not `@UnstableApi`) ExoPlayer overload for starting playback at a
  position, confirming `LaunchedEffect(phase)`'s periodic-while-`Playing`
  loop is correctly cancelled (not left running concurrently) on every
  phase transition since `phase` is a plain re-passed parameter value,
  and the `build-apk.yml` CI compile below.

**Issues discovered (self-review before marking complete):**
- First draft of `ContinueWatchingSyncRepository.reportProgress()` did
  the local `ContinueWatchingRepository.upsert()`/`remove()` call
  *outside* the `try`/`catch` that wraps the network push — a genuine gap,
  not just a style nit: Jetpack DataStore surfaces a write failure as a
  plain `IOException`, and an uncaught exception escaping a bare
  `scope.launch { }` block crashes the app. A rare disk hiccup during a
  routine progress report should degrade quietly (the same way a network
  hiccup already does), not crash the player.
- Backend: `positionMs`/`durationMs` had a lower bound (`min(0)`) but no
  upper one, so a malformed client value large enough to overflow
  Postgres' `bigint` range would have reached the database and surfaced
  as an opaque 500 instead of a clean, expected 400.
- Confirmed `HomeViewModel`'s pre-existing `providers.isEmpty()` early
  return (unrelated code, predates this milestone) still bypasses
  `applyPreferences()` entirely, so a Continue Watching row would not
  render on the rare device that has active continue-watching entries
  (e.g. freshly pulled from the cloud) but zero addons currently
  installed. Not fixed — see "Deliberately not built" below.

**Issues fixed:**
- Restructured `reportProgress()` so the local write and the network push
  share one `try`/`catch`; the existing `IOException` handling ("transient,
  the next report or pull recovers") already correctly covers a local
  storage failure as well as a network one, so no new catch clause was
  needed, just the right scope.
- Added `.max(1_000_000_000_000)` (a generous, effectively-unlimited but
  `bigint`-safe bound) to both `positionMs` and `durationMs` in
  `watchProgressBodySchema`.

**Deliberately not built yet:**
- **A History browse screen.** The backend and its tests fully support
  `GET /user/history`; nothing on the Fire TV side calls it, because no
  such screen exists in the app today and the milestone's own completion
  criteria only require Continue Watching to match across devices, not a
  new browsing UI. Matches Milestone 7's identical "don't invent new
  screens the milestone didn't ask for" precedent for My List.
- **Auto-selecting the in-progress episode in Detail's season picker.**
  Continue Watching's Home row correctly shows the right title, episode
  label, and progress bar, and resuming *does* work correctly once the
  player opens for that exact title/episode (`PlayerViewModel
  .resumePositionMs()` matches by natural key regardless of navigation
  path) — what's not built is Detail automatically pre-selecting that
  episode when reached via the Continue Watching card, so a multi-episode
  show still requires manually picking the right episode in Seasons
  first. This is a UI convenience beyond what the completion criteria
  require, not a sync-correctness gap.
- **The `providers.isEmpty()` / continue-watching-with-zero-addons edge
  case** noted above — `HomeEmptyScreen` doesn't currently know how to
  render any `ContentRow`s at all (just a "Browse Addons" CTA), so
  correctly handling this would mean changing that screen's layout, not
  just this milestone's data plumbing. Narrow and low-probability (it
  needs an active continue-watching entry pulled from the cloud onto a
  device with literally zero addons installed) but not proven impossible,
  so recorded rather than silently accepted.
- **A generic `SyncManager`/retry queue and clearing local caches on
  logout** — both remain out of scope for the same reasons given in
  Milestones 6/7 (not enough proven domains yet to generalize from;
  cross-account data isolation is explicitly Milestone 12's job). This
  milestone's un-pushed-change and pull-always-wins behavior on failure
  matches the identical, already-accepted pattern the other two sync
  repositories use — not a new gap unique to Continue Watching.

**Milestone 8 is complete.**

## Milestone 9 — Addon Synchronization

**Status:** Complete.

**Changes:** Structurally the same item-level shape as Milestone 7's
watchlist sync (`user_addons`, created in Milestone 1, already had the
right columns — `manifest_url` as the natural key, `deleted_at` for
soft-delete — so no new migration was needed), but with one real
architectural wrinkle none of the previous three domains had: addons are
never actually empty locally. `AddonRepository` auto-installs Cinemeta on
first launch, unconditionally, before the auth gate even exists — so a
naive pull-always-wins policy would have silently uninstalled that
default the moment *every single* brand-new account signed in for the
first time. Confirmed `addon_settings` (reserved in Milestone 1 for
per-addon configurable state) is still genuinely unused — this app has no
addon configurability beyond enabled/order today, matching that
migration's own header comment — so this milestone's sync target is
`user_addons` alone.

Backend:
- `schemas/addons.ts` — `addonBodySchema` (`manifestJson` validated only
  as "a JSON object" via `z.record(z.string(), z.unknown())" — its real
  shape is entirely addon-defined, the same "opaque JSONB" treatment
  `addon_settings.config` already got in Milestone 1) and
  `addonDeleteQuerySchema` (`manifestUrl` + `updatedAt` as query params,
  same reasoning as watchlist's DELETE).
- `services/addonService.ts` — `listActiveAddons`, `upsertAddon` (the
  same atomic `INSERT/DO UPDATE ... WHERE EXCLUDED.updated_at > ...`
  last-write-wins shape as watchlist, on a single-column natural key
  instead of a three-column one; `installed_at` is left untouched by the
  `DO UPDATE`, same "durable slot" reasoning as watchlist's `added_at`),
  `removeAddon` (soft-delete, `null` only when the addon never existed
  for this user at all).
- `routes/addons.ts` — `GET`/`POST`/`DELETE /user/addons`, all
  `requireAuth`, mounted alongside history/watchlist/settings in
  `app.ts`.

Android:
- `data/network/{AddonSyncDtos,AddonSyncApiClient}.kt` — mirrors
  `WatchlistApiClient`'s style; `manifestJson` travels as a plain
  `JsonObject` rather than being decoded into `AddonManifest` at this
  layer, so `AddonSyncRepository` owns the one place that converts
  between the wire shape and the local model.
- `data/addon/AddonRepository.kt` — a new `AddonChange` sealed type
  (`Upserted` — carrying the addon's own list-position `sortOrder`, since
  `AddonRepository` already knows it at the moment of mutation, cheaper
  than having the sync layer re-derive it — and `Removed`) and an
  `onLocalChange` hook, fired from `installAddon`/`removeAddon`/
  `setEnabled`, same shape as `MyListRepository`'s `WatchlistChange`
  hook. A new `applyRemote(remoteAddons)` — unlike
  `MyListRepository`/`ContinueWatchingRepository`'s own `applyRemote`,
  this one has a real side effect to reconcile: it unregisters every
  addon this device previously knew about from `ProviderRegistry`, then
  registers whichever of the new list is enabled — the same
  "clear-and-rebuild-from-a-fresh-list" shape `restoreFromDisk()` already
  uses at app startup, rather than diffing old vs. new.
- `data/sync/AddonSyncRepository.kt` (new) — `pullFromServer()` and
  `pushToServer(change)`/`reconcile(...)`, same fire-and-forget,
  no-suspend-push shape as `WatchlistSyncRepository`. The one real
  addition: when a pull's response is an **empty** list, this device's
  current local addons are pushed *up* as the account's initial set
  instead of the empty cloud state being pulled *down* over them (see
  the class's own kdoc for the full reasoning) — deliberately narrow and
  safe-by-construction (it only ever pushes local state up, never
  discards it), not an attempt at Milestone 11's general "reconcile
  pre-existing local data, with an explicit user choice" design, which
  stays exactly as out of scope here as for every other sync repository.
  A non-empty cloud response still always wins outright (Device B
  signing into an *existing* account correctly replaces its own
  bootstrapped Cinemeta with that account's real addons — the
  empty-cloud exception only ever protects a genuinely new account's
  very first sync).
- `AppContainer.kt` — `addonSyncRepository` added as an eager singleton
  (same onLocalChange-wiring reason as `settingsSyncRepository`/
  `watchlistSyncRepository`); `addonRepository` itself needed no
  laziness change since it was already eager, for its own pre-existing,
  unrelated reason (registering enabled addons into `ProviderRegistry`
  at startup).
- `AuthGateViewModel.kt` / `QrSignInViewModel.kt` — call
  `addonSyncRepository.pullFromServer()` alongside the existing three
  pulls, same two call sites, same fire-and-forget posture.

**Tests performed:**
- `npm run typecheck` / `npm audit` — clean.
- `npm test` locally against `mangotv_test` — **131/131 passed** (up from
  112; 19 new): install-and-echo with `manifestJson` round-tripping
  intact through JSONB; a later GET reflecting an install; GET ordering
  by `sortOrder`; enabling/disabling with a strictly newer `updatedAt`
  overwriting; an older `updatedAt` losing to current state;
  re-installing a removed addon (newer `updatedAt`) clearing `deletedAt`
  and reappearing in GET; a stale-timestamped remove losing to a newer
  install; a `204` for an addon that was never synced; validation
  failures (missing fields, `manifestJson` that isn't a JSON object,
  non-ISO-8601 `updatedAt`, missing DELETE query params); 401s with no
  Authorization header on all three endpoints; cross-user isolation,
  including a dedicated test confirming bob cannot remove alice's addon
  by guessing her exact `manifestUrl` with a far-future `updatedAt`
  (scoped away entirely — every query filters on `user_id` from the
  authenticated session, never a client-supplied value).
- Manual smoke test against a real running server, over actual HTTP:
  POST install → GET (shows it) → DELETE (200, `deletedAt` set) → GET
  (empty) → unauthenticated GET (401). Seeded data deleted immediately
  after.
- Android: no new pure-logic unit tests this milestone (same rationale
  as Milestones 6-8); verified instead by a full manual re-read of every
  new/changed file, cross-checking wire-format field names against the
  actual backend schema/routes, confirming `AddonManifest`'s
  round-trip through `Json.encodeToJsonElement`/`decodeFromJsonElement`
  correctly carries its nested `resources: List<JsonElement>` field
  (kotlinx.serialization handles this recursively — no hand-written
  field mapping to go stale if `AddonManifest` gains fields later), and
  the `build-apk.yml` CI compile below.

**Issues discovered (self-review before marking complete):**
- The Cinemeta-auto-install-vs-empty-cloud-pull collision described
  above — caught by working through Milestone 16's own "TEST 1 — NEW
  USER" flow by hand (install app → auth screen → create account via QR)
  before writing any sync code, not discovered after the fact. This is
  the reason `pullFromServer()`'s empty-list branch exists at all, not a
  bug fixed after shipping a naive version.
- Migration 0007's own comment says `manifest_json` caches the addon's
  manifest.json "verbatim." In practice it can't be byte-identical to
  the addon's original HTTP response: `StremioAddonClient.fetchManifest()`
  (pre-existing, untouched by this milestone) decodes straight into
  `AddonManifest` and never retains the raw response text anywhere, so
  the *only* thing this milestone's client code has to serialize back up
  is that already-normalized `AddonManifest` — not a regression this
  milestone introduced, but worth stating plainly rather than letting
  "verbatim" imply something the system was never actually capable of.

**Issues fixed:**
- The empty-cloud design decision itself was built correctly from the
  start once identified, not patched in after.
- **CI caught a real compile error** the manual re-read missed:
  `AddonSyncRepository.kt` imported `decodeFromJsonElement`/
  `encodeToJsonElement` from `kotlinx.serialization` (the package
  `decodeFromString`/`encodeToString` live in, used correctly elsewhere
  in this file and across the codebase) instead of
  `kotlinx.serialization.json` (where the JSON-`JsonElement`-specific
  overloads actually live) — two genuinely different packages in the
  same library that happen to export similarly-named functions. Fixed
  by correcting both imports; consistent with `kotlinx-serialization-json`
  1.7.3's own package layout (pinned in `gradle/libs.versions.toml`).
  Pushed as a second commit; `build-apk.yml` re-ran and came back green
  ([run 34420205936](https://github.com/MikeC444/MangoTV-Live-TV/actions/runs/34420205936)).
  `server-ci.yml` did not need to re-run for this commit — it's
  path-filtered to `server/**`, and this fix touched only Android code;
  it had already passed 131/131 on the commit that actually contains the
  server changes.

**Deliberately not built yet:**
- **Reordering addons.** There is no reorder UI anywhere in the app
  today (confirmed: `AddonsViewModel` only exposes `setEnabled`/`remove`,
  unlike Home Rows' own drag-to-reorder) — `sortOrder` is populated from
  each addon's position in the local list at install/seed time and
  faithfully round-trips, so the column is ready for a future reorder
  feature, but this milestone didn't build one that doesn't exist to
  sync in the first place.
- **`addon_settings` (per-addon configuration).** Confirmed still
  genuinely unused by the app — nothing here to sync yet. If a future
  milestone adds Stremio "configurable" addon support, that config JSONB
  lands in this reserved table exactly as migration 0008 anticipated.
- **A generic `SyncManager`/retry queue and clearing local caches on
  logout** — out of scope for the same reasons given in Milestones 6-8;
  this domain's failure/retry behavior matches the already-established
  pattern the other three sync repositories use.

**Milestone 9 is complete.**

## Milestone 10 — Complete Account Data Synchronization

**Status:** Complete.

**Changes:** Not a new sync domain — this milestone combines the four
already-shipped ones (Settings, Watchlist, Continue Watching, Addons)
into one coherent system, and builds the one piece every one of their
changelogs had explicitly and repeatedly deferred: a durable retry
queue for failed pushes. Milestones 6-9 each accepted "a failed push
isn't queued — the next local change, or the next login's pull, is
what recovers" as a stated, reasoned limitation, on the grounds that
generalizing a shared retry mechanism from a single example would be
guessing at its shape. With four real, shipped examples now in hand,
that's no longer true, and this is the milestone that explicitly asks
for the result to be combined into one system — so this is where that
generalization belongs, not a milestone earlier or later.

Pure Android-side change — no backend endpoints needed adding, since
retrying a failed push just means replaying the exact same
`POST`/`DELETE`/`PUT` request against the same already-built,
already-tested endpoints.

- `data/sync/PendingChangeStore.kt` (new) — a small generic, durable
  "hasn't successfully synced yet" outbox, one instance per domain, each
  with its own uniquely-named backing DataStore file (constructed via
  `PreferenceDataStoreFactory.create(...)` directly rather than this
  codebase's usual `by preferencesDataStore(name = ...)` delegate sugar,
  since that delegate is meant for one static property per store name
  and this class is instead instantiated once per domain with a
  dynamic name). Keyed by each domain's own natural key, so a later
  failure for the same key simply replaces the earlier pending entry —
  the outbox always holds each key's *latest* intended state, never a
  growing log of superseded attempts. `put()`/`remove()` do their
  read-modify-write inside DataStore's own `edit{}` transform, so
  concurrent calls for different keys can't race each other into a lost
  update.
- `data/sync/{Watchlist,Addon,ContinueWatching}SyncRepository.kt` — each
  gained a `retryPending()` and now persists to its own
  `PendingChangeStore` on push failure (cleared on success), reusing
  each domain's own existing wire DTO as the outbox's payload type
  rather than inventing a parallel serializable type per domain:
  `WatchlistItemDto`/`AddonSyncDto` (a pending *removal* is stored as a
  DTO with `deletedAt` set to its own `updatedAt` as a marker, since
  both already carry that field) and `WatchProgressRequest`
  (`completed` already tells the single `POST /user/watch-progress`
  endpoint everything it needs either way — no marker required).
  `retryPending()`'s loop treats a confirmed 401 as "stop entirely, the
  session is dead" (every remaining item would fail identically), a
  non-401 `ApiException` as "leave this one queued, try the rest of the
  batch" (a rejection for one payload doesn't predict the others), and
  an `IOException` as "leave everything queued and stop" (still
  offline, the rest of the batch would fail identically right now).
- `data/sync/SettingsSyncRepository.kt` — same `retryPending()`
  addition, but simpler: a single-document domain only ever needs one
  outbox entry under a fixed key, and since every local change already
  re-reads current state fresh before pushing, retrying just means
  replaying whatever's currently queued rather than needing to
  re-read local state itself.
- `data/sync/SyncManager.kt` (new) — the actual "coherent system": one
  `syncAll()` that pulls all four domains in parallel, then drains all
  four retry queues in parallel (pull first to establish fresh ground
  truth; drain after so a not-yet-synced local change doesn't get
  silently clobbered by a pull that runs after it) — replacing the four
  separate `pullFromServer()` calls `AuthGateViewModel`/
  `QrSignInViewModel` each made by hand through Milestone 9. Also
  registers a `ConnectivityManager.NetworkCallback` for the process's
  whole lifetime that calls `retryPendingAll()` (draining only, not a
  full pull — unnecessary network traffic otherwise) the moment the
  network transitions from unavailable to available, so an offline
  change doesn't sit queued until the user happens to relaunch the app
  or make another change of the same kind. A failed callback
  registration (some OEM/OS variants restrict this) degrades silently
  to "no proactive reconnect retry" rather than crashing — `syncAll()`
  on the next login/launch still recovers a queued change either way.
- `AppContainer.kt` — every sync repository now takes a `Context`
  (needed to construct its own `PendingChangeStore`); `syncManager`
  added as an eager singleton constructed last, once every repository
  it orchestrates already exists.
- `AuthGateViewModel.kt` / `QrSignInViewModel.kt` — both call
  `syncManager.syncAll()` once, replacing four individual
  `pullFromServer()` calls each. At the QR sign-in call site this is a
  genuine improvement, not just a refactor: the four pulls used to run
  *sequentially* there (unlike the auth gate's own four parallel
  `launch{}` calls) — `syncAll()`'s internal `coroutineScope{}` now
  parallelizes them everywhere.

**Tests performed:**
- `npm run typecheck` / `npm test` (backend) — clean, 131/131 (sanity
  check only; no backend files changed this milestone).
- Android: no new pure-logic unit tests this milestone (same rationale
  as Milestones 6-9); verified instead by a full manual re-read of
  every new/changed file, cross-checking constructor argument order at
  every `AppContainer` call site against each class's actual updated
  signature, and the `build-apk.yml` CI compile below.

**Issues discovered (self-review before marking complete):**
- **`PendingChangeStore.kt` itself didn't compile** — it called
  `json.decodeFromString(mapSerializer, raw)` /
  `json.encodeToString(mapSerializer, map)` without importing either
  function. This is the exact same class of mistake CI caught in
  Milestone 9 (a kotlinx.serialization extension living in a
  different package than expected — here, the *core*
  `kotlinx.serialization.decodeFromString`/`encodeToString`, not the
  JSON-specific ones), except this time it was caught by deliberately
  re-reading every new file's imports line-by-line against its actual
  usage *before* pushing, specifically because Milestone 9 had just
  demonstrated this sandbox's manual-review blind spot for this exact
  category of error. Fixed before the first push, not after a red CI
  run.

**Issues fixed:** the missing imports above.

**Deliberately not built yet:**
- **A download queue**, in the literal sense the milestone's
  "Initial sync / Incremental sync / Upload queue / Download queue"
  list names it. Every domain's pull is already a single, complete,
  on-demand fetch of "this account's current state for this domain" —
  there's nothing to *queue* on the download side the way there is on
  the upload side (a queue implies work waiting to be dispatched in
  order; a pull is just "ask the server, right now, what's true").
  `GET /user/history`'s existing keyset pagination (Milestone 8) is the
  closest thing to a "download queue" concept this system actually
  needs, and it already exists.
- **Exponential backoff / scheduled periodic retry.** Retry currently
  fires at three points: login/launch, network reconnect, and (per
  domain) the next unrelated local change. This covers the realistic
  offline scenarios (a device with no network at all, later regaining
  it) without adding a background job scheduler (WorkManager or
  similar) this project doesn't otherwise need yet. A device that's
  online but the API is unreachable for an extended stretch has no
  proactive retry between those three triggers — flagged, not fixed,
  since building a scheduled background sync job is real
  infrastructure a milestone that's explicitly about *combining
  existing pieces* shouldn't introduce on its own initiative.
- **Clearing pending queues / local caches on logout** — still
  Milestone 12's job, unchanged from every prior milestone's own note
  on this.

**Milestone 10 is complete.**

## Milestone 11 — First-Login Local Data Migration

**Status:** Complete.

**Changes:** Pure Android-side change — no backend endpoints needed
adding, since the "sync up" path replays each domain's existing push
endpoints and the "start fresh" path is just `SyncManager.syncAll()`,
both already built and tested in earlier milestones. What was missing
was the decision layer in front of them: through Milestone 10, a QR
sign-in always called `syncAll()` unconditionally, meaning a device with
real pre-existing local data (a re-install, or a second device an
account is being added to for the first time) would have had that data
silently overwritten by whatever the cloud already had, the first time
this milestone's SYNC/START FRESH prompt was actually needed.

- `data/sync/FirstSyncState.kt` (new) — a device-scoped (not
  account-scoped) DataStore boolean flag: has this device ever resolved
  the migration decision? Deliberately device-, not account-scoped:
  Milestone 5's Sign Out doesn't clear local caches yet (Milestone 12's
  job), so scoping this per-account would risk a second, different
  account signing in on the same device being asked to "sync" the
  *previous* account's leftover local data into its own cloud account.
  Once set, a later sign-in as a different account just pulls and
  overwrites local state as normal — safe, since nothing is ever pushed
  from a state this flag hasn't vetted.
- `data/sync/{Settings,Watchlist,ContinueWatching,Addon}SyncRepository.kt`
  — each gained two additions: `isCloudEmpty(): Boolean?` (a read-only
  peek at whether this account has any data at all for that domain from
  any device, returning `null` — never a guessed `true`/`false` — when
  the check itself couldn't complete) and `pushAllLocalUp()` (pushes
  every item currently in that domain's local cache, suspending until
  done, reusing each domain's existing per-item push/reconcile logic
  rather than a new bulk endpoint).
- `data/sync/AddonSyncRepository.kt` — also a real architectural fix, not
  just the two additions above: through Milestone 10, `pullFromServer()`
  special-cased an empty cloud response by pushing this device's local
  addons up as a seed, on *every* pull, to protect a brand-new account's
  auto-installed Cinemeta default from being silently uninstalled on
  first sign-in. Milestone 11 found the real bug in doing that
  unconditionally: a user who deliberately clears every addon on one
  device would have it silently resurrected the next time a second,
  already-signed-in device happened to pull with a (correctly) empty
  cloud response. That seed-from-local behavior is still needed, but
  only belongs at first login — it now lives here only as the public
  `pushAllLocalUp()` above, called by `FirstLoginMigrationCoordinator`
  and gated by `FirstSyncState`; an ordinary pull now follows the same
  plain "cloud is the source of truth" rule every other domain's
  `pullFromServer()` already does.
- `data/addon/AddonRepository.kt` — new `isJustDefaultAddon()`: true only
  when the installed list is exactly the untouched first-launch default
  (just Cinemeta, enabled), so the migration decision below can tell
  "genuinely customized" apart from "never touched since install"
  without leaking the Cinemeta URL constant outside this class.
- `data/sync/FirstLoginMigrationCoordinator.kt` (new) — the actual
  decision layer, called once per QR sign-in completion. In order: (1)
  already resolved on this device before → proceed normally, nothing
  rechecked; (2) no meaningful local data across any of the four domains
  (including Home Row order/hidden rows and non-default player
  preferences, not just the three domains with their own sync
  repository) → proceed normally, and mark first-sync done, since
  there's nothing here ever worth asking about again; (3) local data
  exists and every domain's cloud peek confirms empty → auto-push,
  no prompt needed, since there's no actual disagreement to resolve; (4)
  local data exists and the cloud has something too → the real
  SYNC/START FRESH prompt. A cloud peek that fails outright (offline,
  server error) is never treated as empty — that would risk silently
  pushing local data over cloud state this device just couldn't see —
  it falls back to "proceed normally" and deliberately leaves first-sync
  *not* marked done, so a later sign-in gets a genuine chance to resolve
  this properly instead of the question being silently skipped forever
  because of one transient failure.
- `AppContainer.kt` — `firstLoginMigrationCoordinator` added, `by lazy`
  (unlike most of this file's other singletons): nothing else constructs
  it as an eager constructor argument, and it has no `init{}` side effect
  of its own to arm early — `QrSignInViewModel` is its only caller, and
  only right after a fresh sign-in completes.
- `ui/auth/QrSignInViewModel.kt` — a completed QR session no longer
  authenticates immediately. It first asks
  `FirstLoginMigrationCoordinator.decide()` — almost always "proceed
  normally," which authenticates exactly as before (fire-and-forget
  sync, instant navigation, no perceptible change for the common case).
  Only a genuine local-vs-cloud conflict surfaces the new
  `QrUiState.MigrationChoice` and waits for the user's explicit choice
  (`onSyncChosen()`/`onStartFreshChosen()`) before authenticating —
  unlike the automatic paths, this one deliberately does wait for the
  chosen push/pull to finish first, since it's a rare, user-initiated
  action that deserves visible confirmation rather than the screen
  instantly vanishing on tap.
- `ui/auth/QrSignInScreen.kt` — a new `MigrationChoice` branch rendering
  the prompt ("Sync existing MangoTV data to your account?") and two
  `MangoButton`s (SYNC / START FRESH), focus-chained and TV-remote
  navigable like every other auth screen in this app, matching
  `AuthStartScreen`'s own filled/glass two-button styling.

**Tests performed:**
- `npm run typecheck` / `npm test` (backend) — clean, 131/131 (sanity
  check only; no backend files changed this milestone, confirmed via
  `git status` before starting).
- Android: no new pure-logic unit tests this milestone (same rationale
  as Milestones 6-10); verified instead by a full manual re-read of
  every new/changed file — with particular attention to imports on the
  two files this milestone's `AddonSyncRepository.kt` touches directly,
  given Milestones 9 and 10 both caught real compile errors from
  confusing `kotlinx.serialization` (core `decodeFromString`/
  `encodeToString`) with `kotlinx.serialization.json`
  (`decodeFromJsonElement`/`encodeToJsonElement`) — this milestone's new
  files don't call either family of function directly, so the risk
  didn't actually apply here, but the check was made deliberately rather
  than assumed — and the `build-apk.yml` CI compile below.

**Issues discovered (self-review before marking complete):**
- `FirstLoginMigrationCoordinator.hasLocalData()`'s addon check would
  have been wrong if written as `!addonRepository.isJustDefaultAddon()`
  alone — true for a genuinely *empty* addon list too (size `0` isn't
  size `1`), which would have meant a device with zero addons installed
  incorrectly counted as "has customized addon data worth protecting."
  Fixed by requiring `addons.isNotEmpty() &&
  !addonRepository.isJustDefaultAddon()` — caught during design, before
  the file was ever written in its buggy form.

**Issues fixed:** the `hasLocalData()` bug above.

**Deliberately not built yet:**
- **A `viewModelScope` cancellation race** on the automatic (no-prompt)
  paths: if navigation away from `QrSignInScreen` happens to cancel
  `QrSignInViewModel` before its fire-and-forget `syncManager.syncAll()`/
  `resolveSync()` calls finish, the sync could be interrupted mid-flight.
  This risk pre-dates Milestone 11 (the same shape existed for
  `syncAll()` through Milestone 10) and is deliberately left unchanged
  for those paths, to avoid altering already-shipped, already-verified
  behavior as a side effect of this milestone. The new interactive path
  (`onSyncChosen()`/`onStartFreshChosen()`) sidesteps it by construction
  — the screen only flips `authenticated` (which triggers navigation)
  *after* awaiting the chosen operation, not before.
- **Clearing local caches on logout** — still Milestone 12's job,
  unchanged from every prior milestone's own note on this.

**Milestone 11 is complete.**

## Milestone 12 — Account Switching

**Status:** Complete.

**Scope note:** this milestone's original spec text predates this
session's own context (the work resumed mid-project from an earlier
Claude Code session, per this project's own established process — see
Milestone 0). Rather than guess, scope was reconstructed from this
codebase's own explicit, repeated notes: migration `0003_devices.sql`'s
header comment names "Milestone 12's account switching" directly (the
same physical device — `device_identifier` — can carry multiple
accounts' own `devices` rows); `AccountScreen.kt`'s Milestone 5 kdoc
separately named "device management" (Milestone 3's `/auth/sessions`:
viewing/revoking this account's *other* sessions) as its own distinct
later milestone; and `FirstSyncState.kt`'s Milestone 11 kdoc explicitly
deferred "whether logging out should reset this flag once it actually
clears local caches on logout" to this milestone by name. All three
agree on the same scope: making sign-out actually safe for a different
account to sign in after — not building a device/session-management
screen, which stays out of scope here on the same evidence.

**Changes:** Pure Android-side change — no backend endpoints needed;
account switching is a purely local-data-hygiene problem, not a server
one (the server already scopes every query to the authenticated
session's own `user_id`; nothing server-side needed to change). Through
Milestone 11, Sign Out revoked this device's session but left every
local cache exactly as it was. Two real, concrete problems fell out of
that once accounted for:

1. A *different* account signing in on the same device right after
   would have briefly rendered the *previous* account's watchlist,
   continue watching, addons, and settings on screen — during the
   window between authenticating and the first `syncAll()` pull
   overwriting that stale local cache with the new account's own data.
2. A queued-but-not-yet-pushed change from the previous account (in any
   of the four `PendingChangeStore` outboxes) could have been retried
   later under the *new* account's own access token — actually writing
   the wrong account's data into the new account's cloud storage, not
   just a display glitch.

- `data/provider/MyListRepository.kt`, `data/history/ContinueWatchingRepository.kt`,
  `data/addon/AddonRepository.kt`, `data/provider/HomeRowPreferencesRepository.kt`,
  `data/player/PlayerPreferencesRepository.kt` — each gained a `clear()`
  that wipes/resets its local cache and persists that, deliberately
  without notifying that domain's `onLocalChange` push hook (the account
  being signed out of still owns this data server-side; the device is
  only forgetting its own local copy, not asking the server to delete or
  reset anything — the same reasoning `applyRemote()` already documented
  for pulls, extended to this new local-only case). `AddonRepository.clear()`
  also unregisters every addon from `ProviderRegistry`, mirroring
  `applyRemote()`'s own cleanup step, and deliberately leaves the
  Cinemeta auto-bootstrap flag untouched — that flag is a device-scoped
  "has this install ever shown default content" concept (matching
  `FirstSyncState`'s own device-scoping precedent from Milestone 11), so
  a second account signing in on the same device is treated the same as
  a user who deliberately removed every addon: no auto-reinstall.
- `data/sync/PendingChangeStore.kt` — gained `clear()`, dropping every
  pending entry outright. `data/sync/{Settings,Watchlist,ContinueWatching,Addon}SyncRepository.kt`
  each gained a `clearPending()` wrapper around it, following the same
  encapsulation pattern `retryPending()`/`pushAllLocalUp()`/
  `isCloudEmpty()` already established (the private `pendingStore` field
  itself is never reached into from outside its owning repository).
- `data/sync/FirstSyncState.kt` — gained `reset()`, clearing the
  device's "first-login migration already resolved" flag. Resolves the
  question that class's own Milestone 11 kdoc explicitly left open:
  logging out now does reset it, so a genuinely different account's own
  first sign-in on this device gets evaluated fresh instead of being
  skipped as "already resolved" for a question a *previous* account, not
  this one, actually resolved.
- `data/sync/AccountSwitchCoordinator.kt` (new) — the actual orchestrator,
  mirroring `SyncManager`'s "one coordinator, one parallel `coroutineScope`
  sweep across every domain" shape. `signOut()` launches
  `authRepository.logout()` (unconditional local session clear regardless
  of the server call's outcome, unchanged from Milestone 5) alongside all
  five domain `clear()` calls, all four `clearPending()` calls, and
  `firstSyncState.reset()`, all in parallel, and doesn't return until
  every one of them has finished — so by the time `AccountViewModel`
  flips `signedOut` and navigation carries the user back to
  `AuthStartScreen`, the device is genuinely blank, not just
  session-less.
- `AppContainer.kt` — `firstSyncState` promoted from an inline
  `FirstSyncState(context)` constructed inside `firstLoginMigrationCoordinator`'s
  own lazy block to its own shared, eager `val`, so
  `firstLoginMigrationCoordinator` and the new `accountSwitchCoordinator`
  read and write the exact same instance instead of each wrapping the
  same underlying DataStore file independently. `accountSwitchCoordinator`
  added as a lazy singleton, same "no eager constructor argument forces
  it, no init{} side effect, only needed the moment its one caller
  actually runs" reasoning as `firstLoginMigrationCoordinator`.
- `ui/settings/AccountViewModel.kt` — `signOut()` now calls
  `accountSwitchCoordinator.signOut()` instead of `authRepository.logout()`
  directly; found and confirmed (via `grep`) as the only call site of
  `AuthRepository.logout()` outside its own class, so no other path could
  still bypass the new local-cache clearing.
- `ui/settings/AccountScreen.kt` — updated its own Milestone 5 kdoc,
  which had gone stale after Milestone 11 (sync prompts) and now this
  milestone (account switching) — both no longer belong on its "later
  milestones" list; only device/session management still does.

**Tests performed:**
- `npm run typecheck` / `npm test` (backend) — clean, 131/131 (sanity
  check only; no backend files changed this milestone, confirmed via
  `git status` before starting — account switching is local-data hygiene
  only, nothing server-side needed to change).
- Android: no new pure-logic unit tests this milestone (same rationale as
  Milestones 6-11); verified instead by a full manual re-read of every
  new/changed file, a `grep` sweep confirming every new `clear()`/`reset()`/
  `clearPending()` method actually exists where `AccountSwitchCoordinator`
  calls it and takes the exact parameter names `AppContainer` passes by
  name, a `grep` confirming `AuthRepository.logout()` has exactly the one
  call site now routed through the coordinator, and the `build-apk.yml`
  CI compile below.

**Issues discovered (self-review before marking complete):**
- None required a code fix — the one real design risk (whether
  `PlayerPreferencesRepository.clear()` could reuse its existing private
  `update()` helper the way `HomeRowPreferencesRepository.clear()` reuses
  its own) was caught by reading `update()`'s body *before* writing
  `clear()`, not after: `PlayerPreferencesRepository.update()`
  unconditionally calls `onLocalChange?.invoke()`, unlike
  `HomeRowPreferencesRepository.update()`, which doesn't (callers there
  invoke it themselves) — so `PlayerPreferencesRepository.clear()` was
  written with its own standalone body from the start, mirroring
  `applyRemote()`'s shape instead, rather than being written the
  shortcut way and then found broken.

**Issues fixed:** none required — see above.

**Deliberately not built yet:**
- **Device/session management** — viewing or revoking this account's
  *other* active sessions via the already-built, already-tested (since
  Milestone 3) `GET`/`DELETE /auth/sessions` endpoints. Confirmed still
  genuinely unused by the Android app (no caller anywhere in
  `data/network/AuthApiClient.kt`). Out of scope on the same evidence
  this milestone's own scope was reconstructed from — `AccountScreen.kt`'s
  Milestone 5 kdoc named it as its own separate later milestone, distinct
  from account switching, and nothing found while building this one
  changed that.
- **Re-bootstrapping Cinemeta for a second account on the same device.**
  A brand-new second account, signing in on a device that already
  auto-installed Cinemeta for a first account, will see an empty addon
  list (until their own cloud sync brings in whatever they actually have)
  rather than Cinemeta being re-installed for them — `restoreFromDisk()`'s
  bootstrap logic only ever runs once per process (`AddonRepository`'s own
  `init{}`), and its bootstrapped flag is deliberately device-, not
  account-scoped (see `AddonRepository.clear()`'s own note above). A minor
  onboarding rough edge for the less common "same device, second account,
  same process" path, not a correctness or data-safety issue — flagged
  rather than fixed, since re-bootstrapping per-account would be new
  onboarding polish this milestone wasn't asked to build.

**Milestone 12 is complete.**

## Milestone 13 — Offline Mode & Recovery

**Status:** Complete.

**Scope note:** this milestone's spec text ("app continues using cached
account data", "local change -> pending sync queue -> network returns ->
backend synchronization", "handle network/API/database outage, partial
sync, failed requests, retry, session expiration", "don't unnecessarily
log out on a temporary network failure") describes behavior Milestones
5-10 already built most of: `AuthGateViewModel`'s session check is
local-only, `ensureFreshSession()` already distinguished a confirmed 401
from a network failure, and Milestone 10 already built a durable
per-domain retry outbox plus a `ConnectivityManager` reconnect trigger. A
pre-implementation audit (done before writing any code, at the user's
request, to establish how far Milestones 0-12 actually held up under
adversarial reading rather than at face value) is what this milestone
actually acted on, not a rebuild of that machinery.

**Changes:** No backend changes — confirmed via `git status` before
starting; every issue found was a client-side gap in how failures already
flow through the existing sync layer, not a missing server capability.

The audit found two real, concrete gaps, both traced to actual code, not
hypothetical:

1. **A crash risk, not just a missed retry.** Every sync repository's
   `pullFromServer()`/`retryPending()`/`pushToServer()` already caught
   `ApiException` and `IOException` — but several call sites left a
   preamble (`pendingStore.all()`, or the `token == null` branch's
   `pendingStore.put()`) *outside* that try block, and none of them
   caught anything else. A malformed/unexpected response body from a
   degraded backend or database — which surfaces as a
   `SerializationException`, not an `IOException` — or a `DataStore` read
   failure at exactly the wrong moment, would have propagated uncaught
   out of a fire-and-forget `scope.launch { }` and crashed the app. This
   is precisely an "API outage"/"database outage" scenario, not an
   exotic one: a degraded backend is at least as likely to return a
   malformed body as a clean connection-refused.
2. **Partial sync wasn't actually isolated.** `SyncManager.syncAll()`/
   `retryPendingAll()` and `FirstLoginMigrationCoordinator.resolveSync()`
   ran their four domains' calls inside `coroutineScope { launch { } }` —
   structured concurrency means one child's uncaught exception cancels
   every sibling and rethrows. Combined with gap 1, one domain's
   hiccup could have silently killed the other three domains' pulls too,
   the opposite of the milestone's explicit "partial sync" requirement.

Fixes:

- `data/auth/AuthRepository.kt` — `ensureFreshSession()` gained a
  `CancellationException`-safe catch-all after its existing
  `ApiException`/`IOException` handling, treating any other unexpected
  failure the same permissive way: session stays usable, never
  conflated with a confirmed rejection. This matters more than it looks
  — `freshAccessTokenOrNull()` (every sync repository's own entry point)
  calls this *before* entering its own try block, so this was the one
  place a fix here closes the gap for every domain at once.
- `data/sync/{Settings,Watchlist,ContinueWatching,Addon}SyncRepository.kt`
  — every `pullFromServer()`, `retryPending()`, `isCloudEmpty()`,
  `pushAllLocalUp()`, and `pushToServer()`/`doPush()` now has its entire
  body (not just the network-call subset) inside one try block, with the
  existing `ApiException`/`IOException` handling preserved and two new
  catches appended: `CancellationException` is rethrown (never swallow
  coroutine cancellation), everything else degrades exactly like the
  existing `IOException` case (leave local state as last-known-good, or
  queue the item for retry, depending on the method).
- `data/sync/SyncManager.kt` — `syncAll()`/`retryPendingAll()` switched
  from `coroutineScope` to `supervisorScope`: one domain's pull or retry
  can no longer cancel the other three. Combined with the leaf-level
  fixes above (which mean nothing should actually reach this level
  uncaught in practice), this is deliberate defense in depth for
  whatever a future fifth sync domain's author forgets to handle as
  exhaustively — not a workaround for a gap proven to exist here today.
  Also added a periodic `retryPendingAll()` timer (every 5 minutes, for
  the process's lifetime, alongside the existing `NetworkCallback`),
  closing the gap Milestone 10 explicitly flagged and deferred: the
  `NetworkCallback` only fires on an unavailable-to-available
  *transition*, never for a device that stayed online the whole time
  while the backend/database itself was down for an extended stretch.
  Each domain's own `retryPending()` already no-ops on a fast local
  DataStore read when its outbox is empty, so this timer costs nothing
  in the common case.
- `data/sync/FirstLoginMigrationCoordinator.kt` — `resolveSync()` (the
  four parallel `pushAllLocalUp()` calls) got the same
  `coroutineScope` -> `supervisorScope` fix, for the same reason: one
  domain's push failing during a first-login migration (already handled
  internally — queued for retry) must never cancel the other three
  mid-migration, which is exactly the moment losing three domains' worth
  of local data to one domain's hiccup would hurt most. `decide()`'s own
  four parallel `isCloudEmpty()` peeks were left on `coroutineScope`
  (unchanged) — safe by construction now that `isCloudEmpty()` itself
  can no longer throw.

**Verifying "temporary backend outage -> app continues using cached
data" holds:** confirmed by re-reading `HomeViewModel` — Home, My List,
and Continue Watching all read from each repository's local `StateFlow`
(populated from on-disk DataStore caches), never from a live network
call, so this was already structurally true since Milestones 6-9
established "local storage is a cache, the backend is the source of
truth, UI reads local" as the standing rule. Nothing needed to change
there; this milestone's audit confirmed it rather than assumed it.

**Tests performed:**
- `npm run typecheck` / `npm test` (backend) — clean, 131/131 (sanity
  check only; confirmed via `git status` before starting that no backend
  files changed this milestone — every fix is client-side exception
  handling).
- Android: no new pure-logic unit tests this milestone (the change is
  exception-handling structure, not new branching logic distinct from
  what Milestones 6-12's own tests already exercise); verified instead
  by a full manual re-read of all seven changed files after editing
  (confirming every new catch clause is reachable, correctly ordered —
  `CancellationException` before the generic `Exception` catch, never
  after, so cancellation is never accidentally swallowed — and that
  moving each preamble inside its try block didn't change any
  successful-path behavior), a brace-balance check across all seven
  files, and the `build-apk.yml` CI compile (this sandbox still has no
  Android SDK to compile locally, the same limitation stated since
  Milestone 5).

**Issues discovered:** both described in detail above (uncaught
exceptions from unexpected failure types; structured-concurrency
cancellation defeating partial-sync isolation). Found via a
pre-implementation adversarial audit at the user's explicit request,
not via a test failure or a crash report.

**Issues fixed:** both, as described above.

**Deliberately not built yet:**
- **A `CoroutineExceptionHandler` or logging on the new catch-all
  branches.** This codebase has no `android.util.Log` usage anywhere
  today (confirmed by grep) — every existing catch block in this file
  set silently degrades with a comment, no logging. Adding a new
  logging convention just for this milestone's catch-all branches would
  be inventing infrastructure the rest of the codebase doesn't use,
  rather than matching its existing style.
- **WorkManager or another background-job scheduler** for the periodic
  retry. A plain coroutine loop on `SyncManager`'s own
  process-lifetime scope is consistent with how the existing
  `NetworkCallback` is already registered (same class, same lifetime,
  same "best-effort, never crashes if it can't set up" posture) and
  needs no new dependency; a Fire TV app that isn't killed by app-standby
  the way a phone's Doze mode would kill a phone app has no strong
  reason to need `WorkManager`'s guarantees for a same-process timer.
- **A user-visible "you're offline" indicator.** The milestone's own
  spec text doesn't ask for one (it asks for correct behavior — cached
  data keeps working, changes queue silently, no spurious logout — not a
  new UI surface), and every prior milestone since 7 has held the line
  on not inventing UI beyond what's asked; `QrSignInViewModel`'s existing
  `pollingDegraded` flag remains the only precedent for this kind of
  indicator, scoped to the one screen (QR sign-in) that already had it
  before this milestone.

**Milestone 13 is complete.**

## Milestone 14 — Security Audit

**Status:** Complete.

**Approach:** A dedicated adversarial pass over the whole system against
the spec's own checklist, run in two stages: first an independent review
(at the user's request, before starting Milestone 13) that read the
actual code for every high-risk area rather than trusting prior
milestones' own changelog claims at face value, then this milestone's own
follow-up pass closing the one concrete gap that review found and
explicitly confirming the remaining checklist items against real evidence
(code read directly, or an existing automated test that proves it) rather
than re-asserting what earlier milestones already said about themselves.
No backend changes were needed — every backend-side item below was
already correct when read directly.

**Checklist, evidence-first:**
- **Hardcoded secrets / Neon credentials in the APK** — grepped the
  entire `app/` tree for `postgres://`, `postgresql://`, `neon.tech`,
  `jdbc:postgresql`: zero matches. The Android app only ever holds
  `BuildConfig.API_BASE_URL`; `server/.env.example`/`.env.test.example`
  contain placeholders only, `.env`/`.env.test` are gitignored and
  confirmed never staged (`git status`/`git show`).
- **Weak authentication / weak password hashing** — Argon2id with
  explicit OWASP-recommended parameters (`security/password.ts`), never
  the library default. Login returns an identical error and always runs
  exactly one argon2 verify (against a dummy hash for an unknown email)
  whether the account exists or not — closes the timing side-channel
  Milestone 3 originally found and fixed.
- **Token leakage / session hijacking / refresh token problems** — every
  bearer token (session access/refresh, QR activation) is a random
  256-bit value, SHA-256-hashed before it ever touches storage
  (`security/tokens.ts`); the raw value is never persisted anywhere, even
  transiently. `requireAuth` joins `devices` and rejects a session whose
  device was remotely revoked. `refresh()` is one atomic
  `UPDATE ... WHERE ... RETURNING` that validates and rotates in the same
  statement — no separate check-then-act window — and rotating
  invalidates the *previous* access token immediately too (Milestone 3's
  own test-derived finding).
- **QR token replay / QR token guessing** — `pollQrSession`'s claim is a
  single atomic `UPDATE qr_auth_sessions SET status='consumed' WHERE
  status='completed'`, which can match a given token at most once by
  construction (re-verified by reading `qrAuthService.ts` directly, not
  just trusting Milestone 4's own tests); 256 bits of entropy makes
  guessing infeasible.
- **Missing authorization checks / user ID manipulation** — read every
  route file (`watchlist.ts`, `addons.ts`, `history.ts`, `settings.ts`,
  `auth.ts`, `me.ts`) directly: every one requires `requireAuth` and
  scopes its query to `req.user!.id`, the value `requireAuth` itself
  derived from the verified session — never a param/query/body value.
  Grepped for `req.(params|query|body).(userId|user_id|id)` across
  `server/src`: zero matches.
- **SQL injection** — grepped every service file for a template-literal
  query containing `${`: zero matches. Every query uses `$1`/`$2`
  parameterization throughout.
- **Input validation problems** — every mutating route is behind the
  shared Zod `validate()` middleware (body *and*, since Milestone 7,
  query params); confirmed by reading the schemas directly, not just
  their existence.
- **Excessive API permissions** — `AndroidManifest.xml` requests exactly
  `INTERNET` and `ACCESS_NETWORK_STATE`, nothing else.
- **Sensitive information in logs** — `requestLogger.ts` logs only
  method/path/status/duration/user id, explicitly never bodies, headers,
  or query strings (read directly, not assumed from its own comment).
  The Android app has zero `android.util.Log` calls anywhere (confirmed
  by grep) — there is no logging call site that could leak a token even
  by mistake.
- **Insecure local storage** — the one genuinely sensitive local value
  (the session, carrying both bearer tokens) is encrypted at rest via
  Tink + Android Keystore (`TokenCipher`/`SessionManager`, read directly:
  encrypt-before-write and decrypt-after-read both confirmed, with a
  corrupted/undecryptable blob safely treated as signed-out rather than
  crashing). Every other local DataStore cache (watchlist, continue
  watching, addon list, settings, pending-change outboxes) holds no
  credential material, so plaintext storage there is correct, not an
  oversight.
- **Account data leakage / cross-user access** — the spec's own explicit
  test ("User A attempting to access User B's Settings, Watchlist,
  History, Continue Watching, Addons — every attempt must fail") already
  exists as real, passing automated tests, not something this milestone
  had to write from scratch: `tests/settings.test.ts`,
  `tests/watchlist.test.ts`, `tests/addons.test.ts`,
  `tests/watch-progress.test.ts` each include a dedicated cross-user
  test (confirmed by reading `settings.test.ts`'s own "cross-user
  isolation" block directly: alice's write is invisible to bob's GET),
  several going further than a passive check — a dedicated attack
  simulation where bob attempts to remove/complete alice's exact item by
  guessing her natural key with a far-future `updatedAt` engineered to
  win any last-write-wins race, and is still scoped away entirely
  because every query filters on `user_id` from the authenticated
  session. `tests/auth-sessions.test.ts`/`tests/me.test.ts` cover
  sessions and `/user/me` the same way. All still pass: 131/131.
- **Improper logout / expired sessions** — Milestone 12's
  `AccountSwitchCoordinator.signOut()` clears every local cache and
  pending-change outbox in parallel with the session revoke, so a
  different account signing in right after starts genuinely blank.
  Access tokens expire in 1 hour, refresh in 30 days, both enforced
  server-side (`auth-refresh.test.ts`); a session revoked from another
  device is rejected by `requireAuth` immediately.

**Issue found and fixed this milestone:** `AndroidManifest.xml` sets
`android:usesCleartextTraffic="true"` globally (present since the
Initial commit — confirmed via `git log`, so this predates the account
system entirely; it exists for the pre-existing, unrelated addon
ecosystem, which fetches arbitrary user-supplied `http://`/`https://`
addon manifest URLs by design — `AddonUrl.kt` explicitly accepts both).
Left unscoped, nothing at the OS level would stop the account API's own
traffic (a bearer token on nearly every request) from going out over
plaintext if `API_BASE_URL` were ever misconfigured without `https://`.
A `network_security_config.xml` was the first idea, but doesn't actually
work here: it's a static XML resource and can't reference
`API_BASE_URL`, which only exists as a value read from the gitignored,
deployment-specific `local.properties` at build time. Fixed at the
source instead — `app/build.gradle.kts` now does
`require(apiBaseUrl.startsWith("https://"))` right where `apiBaseUrl` is
computed, failing the *build* (not just discovered at runtime) if it's
ever misconfigured with a non-`https://` scheme. This is a strictly
stronger guarantee than a network security config could give anyway,
since it can't be bypassed by anything the running app does — there's no
build to ship. The manifest flag itself is left as `true` (removing it
would break the addon ecosystem, not fix anything the account API
actually needed) with a comment explaining both why it's intentional and
where the account API's own transport security actually lives, so a
future pass doesn't "fix" it again by breaking addons instead.

**Tests performed:**
- `npm run typecheck` / `npm test` (backend) — clean, 131/131 (sanity
  check only; no backend files changed this milestone).
- The build-time `require()` fix has no `local.properties` in CI (it's
  gitignored, never checked out), so `apiBaseUrl` falls back to
  `"https://not-configured.invalid"`, which itself starts with
  `https://` — confirmed by reading the fallback value directly before
  relying on it, so this fix cannot break CI's existing build.
- Android: no new pure-logic unit tests this milestone (the fix is a
  build-time `require()`, not app logic); verified by re-reading both
  changed files in full and confirming the `require()` block sits before
  any use of `apiBaseUrl.toString()`-style interpolation into
  `buildConfigField`, so a real misconfiguration fails before ever
  reaching the generated `BuildConfig`. `build-apk.yml` — see below.

**Issues discovered (CI, not self-review):** the manifest comment
explaining the `usesCleartextTraffic` decision used `--` as a sentence
separator twice. XML forbids `--` anywhere inside a comment body (only
the opening `<!--`/closing `-->` delimiters may contain it), so
`:app:processDebugMainManifest` failed with a `ManifestMerger2` parse
error — caught by CI, not by the manual re-read that preceded the first
push (this sandbox has no XML validator wired into that review step).

**Issues fixed:** replaced both `--` occurrences with plain punctuation;
verified with `xmllint --noout` (available in this sandbox) that the
file is well-formed *before* pushing the fix, rather than re-pushing on
faith. Re-ran `build-apk.yml`
([run 34515773634](https://github.com/MikeC444/MangoTV-Live-TV/actions/runs/34515773634)):
`testDebugUnitTest` and `assembleDebug` both green.

**Deliberately not re-litigated:** items already covered by an existing,
passing automated test (see the checklist above) were verified by
reading that test's actual assertions, not rewritten — this milestone's
job was confirming the existing claims hold up and closing the one gap
that didn't, not duplicating test coverage that already exists.

**Milestone 14 is complete.**

## Milestone 15 — Performance & Fire TV Optimization

**Status:** Complete.

**Approach:** Read the implementation specifically looking for what the
spec's checklist names (auth screen startup speed, QR generation speed,
unnecessary startup blocking, async sync, large-list freezing, efficient
DB/API requests, batching, pagination, local caching, UI responsiveness
during sync), verifying each claim against actual code rather than
assuming. No Android emulator/device exists in this sandbox (stated since
Milestone 5) — Fire TV Stick-specific claims below (memory pressure,
decode cost) are verified by reading the reasoning already recorded in
the code's own comments and confirming the implementation matches that
reasoning, not by profiling on real hardware, which the spec itself
correctly points out this kind of environment cannot substitute for.

**Findings — already solid, verified rather than assumed:**
- **Auth gate / startup:** `AuthGateViewModel`'s session check is local
  DataStore-only (Milestone 5) — no network round trip gates navigation.
  Grepped the entire `app/` tree for `runBlocking`: zero matches, so
  nothing here can block a thread waiting on a coroutine. `SessionManager`
  defers `TokenCipher`'s synchronous Android Keystore setup to first
  actual use on `Dispatchers.IO` (Milestone 5), never to `AppContainer`
  construction on the main thread. `AddonRepository`'s disk restore and
  every other `init{}` side effect in `AppContainer` dispatch through
  `scope.launch` on `Dispatchers.IO`, confirmed by reading each one, not
  assumed from the class's own doc comment.
- **QR generation:** `createQrSession()` is one network round trip with
  no extra work before or after it.
- **Sync stays async / UI responsive during sync:** every sync entry
  point is fire-and-forget from its caller, hardened against ever
  blocking or crashing the caller in Milestone 13.
- **Large lists don't freeze the UI:** `ContentRow` (the shared component
  behind Home, Genre Results, Search, My List, and Detail's Similar/Cast
  rows) already uses `LazyRow` with a stable `key = { _, content ->
  content.id }`, and `RowsBrowseScreen`'s outer list of rows is itself a
  `LazyColumn` — confirmed by reading both files directly, not inferred
  from the presence of an import. `AddonsScreen` is a `LazyColumn` too.
  Grepped all 18 files under `ui/` that reference a lazy list component;
  every screen rendering a list backed by user data or a catalog uses
  one. Watch History has no browse screen to freeze in the first place
  (unchanged since Milestone 8); `GET /user/history`'s existing keyset
  pagination is there if one is ever built.
- **Image loading:** `MangoTvApplication.newImageLoader()` is a
  hand-tuned Coil `ImageLoader`, not the library default — a 35% memory
  cache (deliberately raised above Coil's ~20% default, with the reasoning
  for why recorded in the file's own comment: denser poster grids and more
  genre-fanned rows outgrew the default), a disk cache bounded to
  50-250MB regardless of device storage size, and `rememberOpaqueImageRequest`
  forces `RGB_565` for photographic art specifically to halve per-pixel
  decode/memory cost on low-RAM Fire TV Stick hardware. Already correct;
  nothing changed here.
- **Backend query efficiency:** grepped every file under `server/src/services`
  for a query call inside a loop; none found — every write is the single
  atomic statement pattern established since Milestone 6. Every FK column
  has an explicit index (verified against real Postgres in Milestone 1).

**Two real, concrete inefficiencies found and fixed:**
1. **Five separate `OkHttpClient` instances for one backend.**
   `AuthApiClient`, `SettingsApiClient`, `WatchlistApiClient`,
   `PlaybackProgressApiClient`, and `AddonSyncApiClient` each built their
   own `OkHttpClient.Builder()` with identical timeouts (confirmed
   byte-for-byte identical across all five before touching anything) —
   five separate connection pools and five separate dispatcher thread
   pools all talking to the exact same `API_BASE_URL` host, pure overhead
   with no upside. New `data/network/AccountApiHttpClient.kt` holds one
   shared instance; all five now reference it instead of building their
   own, with unused `OkHttpClient`/`TimeUnit` imports cleaned up from each.
   Deliberately scoped to just these five — `StremioAddonClient` (arbitrary,
   often slower self-hosted addon servers) and `PlayerEngine`'s
   `OkHttpDataSource` client (streaming media) stay on their own clients,
   since that's genuinely different traffic with different performance
   characteristics, not the same duplication.
2. **Backend connection pool had no `connectionTimeoutMillis`.**
   `server/src/db/pool.ts` relied entirely on `pg`'s own defaults, and
   `pg`'s default `connectionTimeoutMillis` is `0` — wait forever for a
   free pool client. Under real saturation (a traffic spike, or hitting
   Neon's own connection ceiling on a pooled/serverless plan) a request
   would hang indefinitely instead of failing fast with a clear error the
   client's own retry/offline handling (Milestone 13) already knows how
   to recover from. Added explicit `max: 10` and `idleTimeoutMillis:
   30_000` (pg's existing defaults, made explicit rather than left
   implicit — no measured need to change them) and `connectionTimeoutMillis:
   5_000` (the one that actually changes behavior).

**Tests performed:**
- `npm run typecheck` — clean.
- `npm test` (backend) — **131/131 passed** against a real local
  Postgres, confirmed *after* the pool.ts change, not just before it —
  the test suite imports the same `pool` used in production code
  (`tests/helpers/db.ts`), so this is a real, not just theoretical,
  check that the new timeout values don't break normal operation.
  `fileParallelism: false` (all test files share one database
  sequentially) means the suite never approaches the new `max: 10`
  connection ceiling regardless.
- Android: no new pure-logic unit tests this milestone (the changes are
  a shared-client wiring change with no new branching logic); verified
  by re-reading all six touched/created network files in full, a grep
  confirming zero stray `OkHttpClient`/`TimeUnit` references remain in
  the five client files, and a brace-balance check across all six.
  `build-apk.yml` CI compile — see below.

**Deliberately not built:** WorkManager or any other background-job
scheduler for prefetching/precaching (no measured stutter or slow path
to justify it — the existing Coil cache and per-screen concurrent fetch
already cover the cases this milestone's checklist names); reducing
`AppContainer`'s eager-singleton list (every one already has a
documented, load-bearing reason for its own eagerness, recorded milestone
by milestone in that file's own kdoc — this pass confirmed each reason
still holds rather than second-guessing settled design).

**Milestone 15 is complete.**

## Milestone 16 — Full End-to-End Test

**Status:** Complete for everything determinable without real Fire TV
hardware; the remainder is a documented, ready-to-run hardware pass, not
yet executed (this sandbox has no Android SDK, emulator, or physical
device — stated since Milestone 0, unchanged here).

**Approach:** Rather than mark this complete on the strength of the 131
existing unit/integration tests alone (each of which verifies one endpoint
or one milestone's slice in isolation), built a genuine end-to-end
script — `server/scripts/e2e-full-flow.ts` (`npm run e2e`) — that drives a
**real, running** server instance over **real HTTP**, no `supertest`, no
in-process shortcuts, no direct database access, through all eight named
scenarios from the spec in one continuous multi-device session, the same
way the Fire TV app's own `AuthApiClient`/`SettingsApiClient`/etc. talk to
it. This is a different, and genuinely additional, kind of verification
than the existing test suite: it proves the *whole flow* holds together in
sequence — register, populate data, a second device converging on that
exact state, cross-device edits propagating, logout, a third completely
separate account, replay-safety, and cross-account attacks — not just that
each endpoint is correct on its own.

**What the script covers and how it was actually run:**
- Created a fresh local Postgres database (`mangotv_dev`), ran `npm run
  migrate` against it (12/12 migrations applied cleanly, same as every
  prior milestone's own rehearsal), started the real `npm run dev` server
  against it, and ran `npm run e2e` against that live server — genuinely
  live, not simulated.
- **40/40 checks passed**, run twice in a row to confirm the script is
  safely re-runnable against a persistent (non-truncated) database — each
  run uses a timestamp-unique email per account, so it never collides with
  a previous run's data, matching how a real smoke test against a shared
  dev/staging deployment would actually need to behave.
- TEST 1 (New User): QR create → resolve (pending) → complete (register) →
  status delivers real tokens → a second status call proves the token
  can't be claimed twice (replay prevention, re-verified live, not just
  trusted from Milestone 4's own tests) → `/user/me` confirms the new
  identity.
- TEST 2 (Data Creation): watchlist adds, a watch-progress report
  (confirmed it populates Continue Watching), a settings change, an addon
  install.
- TEST 3 (Second Device): a second QR session with a different `deviceId`,
  logging into the *same* account, receiving *different* session tokens
  than Device A's own (proving independent per-device sessions, not one
  shared credential), and seeing Device A's exact watchlist/continue-
  watching/settings/addons.
- TEST 4 (Cross-Device Changes): Device B removes an item and changes a
  setting; Device A's next `GET` reflects both.
- TEST 5 (Logout): Device B's access token is confirmed rejected
  immediately after logout, while Device A's own session is confirmed
  still valid throughout — sessions are per-device, not account-wide.
- TEST 6 (Account Switch): a third device registers a completely different
  account; its watchlist/addons are confirmed empty and its settings are
  confirmed to be untouched defaults (`updatedAt: null`), not a leak of
  the first account's state.
- TEST 7 (Offline): honestly scoped to what a backend-only script can
  actually prove — replaying an identical "queued" write after a simulated
  reconnect is safe (no duplicate, no error), and a stale-timestamped
  replay correctly loses to the already-applied newer write (last-write-
  wins holds under replay). The script's own console output states plainly
  that local cache continuity and automatic queued-change replay on a real
  device are Milestone 13's Android-side behaviors and require real
  hardware to verify — not glossed over as covered when it isn't.
- TEST 8 (Security): Bob's attempt to delete Alice's exact watchlist item
  (natural key guessed, `updatedAt` engineered far into the future to try
  to win any last-write-wins race) affects nothing of Alice's; an
  unauthenticated request, a malformed token, and an attempt to revoke a
  session id Bob doesn't own (404, not a confirmation it exists) all fail
  exactly as designed.

**Deliberately scoped out of the script, staying real endpoint coverage
rather than exhaustive:** an addon removal round trip and the paginated
`GET /user/history` endpoint aren't exercised here — both already have
dedicated tests in the existing 131 (`addons.test.ts`,
`watch-progress.test.ts`), and this script's job is proving the eight
*named scenarios* hold end-to-end, not re-covering ground the unit suite
already owns.

**New:** `docs/milestone-16-e2e-test-plan.md` — the hardware-dependent half
of this milestone: the same eight scenarios, broken into concrete steps
for a human running two or more real Fire TV devices against a real
deployment, each one clearly marked with what to expect, plus instructions
for running `npm run e2e` yourself. Explicitly separates what's already
proven (this changelog entry, and the script itself) from what still
needs a human on real hardware (QR scanning with a real camera, D-pad
navigation, actually disabling Wi-Fi, on-device performance) — TEST 8 in
that document is marked as already exhaustively covered without hardware,
since nothing about the real Android app changes a server-side
authorization guarantee.

**Tests performed:**
- `npm run typecheck` — clean.
- `npm test` (backend) — 131/131, unaffected (no existing file changed
  behavior this milestone, only a new script and one new `package.json`
  script entry added).
- `npm run e2e` against a real local server + real local Postgres —
  **40/40**, twice.
- Android: no changes this milestone.

**Issues discovered (at the time this milestone was written):** none in
the system under test — every one of the 40 checks passed on the first
run. The value of building this was confirmatory, not corrective:
Milestones 6-15 already worked correctly end-to-end, this is what
actually proves that claim, in sequence, against a live process, rather
than each milestone's own isolated test slice standing in for it.

**Issues fixed (at the time):** N/A — see above.

**Update — real deployment attempt (post-Milestone-17):** the user's own
first real deploy to Render caught something this project's own
end-to-end script and CI genuinely could not have: `npm run build`
failed with a wall of TypeScript errors (`@types/express`/`@types/node`/
`@types/pg` all "cannot find" errors) because Render sets
`NODE_ENV=production` *during the build step*, and `npm ci` skips
`devDependencies` — which is exactly where TypeScript itself and every
`@types/*` package live — whenever `NODE_ENV=production` is set in its
environment. GitHub Actions never sets `NODE_ENV=production` during
`npm ci`, and this sandbox's own local builds never had a reason to
either, so this gap was invisible to every automated check that existed
before a human actually tried deploying to a real host.

**Fixed:** added `server/.npmrc` (`production=false`), which forces
`devDependencies` to install regardless of `NODE_ENV` — portable to any
host (Render, Railway, Heroku, ...) rather than a Render-dashboard-
specific workaround. Verified by reproducing the exact failure condition
locally (`rm -rf node_modules && NODE_ENV=production npm ci && NODE_ENV=production npm run build`,
which failed identically to the Render log before the fix) and
confirming it now succeeds, then re-running the full 131-test suite
after the clean reinstall to confirm nothing else regressed.

**A second, different failure surfaced immediately after** — the build
itself now succeeded, but `npm start` on Render failed with `Cannot find
module '.../dist/index.js'`. Root cause: `tsconfig.json`'s `rootDir` is
`"."` (the `server/` directory itself), not `"src"` — deliberately, so
one tsconfig can typecheck both `src/` and the sibling `scripts/`
directory — and `tsc` preserves that root when emitting, so the real
compiled entrypoint lands at `dist/src/index.js`, not `dist/index.js`.
`package.json`'s own `"start": "node dist/index.js"` never matched that.
**This is also on this session**, not just a pre-existing gap passively
inherited: the very verification just described (`npm run build`
succeeding) was incomplete — it checked that the build produced *a*
`dist/` directory, not that `npm start` could actually run from it, so
this second bug was sitting right next to the first one and the first
round of verification didn't catch it. Fixed by pointing `start` at
`node dist/src/index.js` (the actual emitted path, confirmed with `find
dist -name '*.js'` rather than assumed), then verified properly this
time: a full clean rebuild followed by actually running `npm start`
under `NODE_ENV=production` and confirming `curl /health` returns `200`
from the real running process — not just that the build step exits 0.

Together, both are a genuine, if narrow, illustration of exactly what
Milestone 16's hardware/real-deployment pass is for: proving the system
against reality, not just against its own test suite — and a reminder
that "the build succeeded" and "the app actually starts and serves
traffic" are two different claims that both need checking.

**Milestone 16 is complete for the code-verifiable half**, and the
backend is now confirmed to actually build on a real deployment target.
The remaining hardware pass in `docs/milestone-16-e2e-test-plan.md` is
ready to run on real Fire TV devices whenever they're available; its
result should be appended to this entry when it is, the same way every
other milestone records its test results.

## Milestone 17 — Final Documentation

**Status:** Complete.

**Scope note:** the spec frames this as coming "once all milestones are
complete." Milestone 16's hardware pass is still open (see above) — this
milestone proceeded anyway, at the user's explicit direction, since
writing accurate reference documentation for a system whose code and
behavior are already finished and verified doesn't depend on a human
having since run it on physical Fire TV hardware. Nothing in this
milestone claims the hardware pass happened; every document below states
plainly that it hasn't.

**Changes:** No application code touched — documentation only. Rather
than write from memory, every fact below was re-verified against current
source immediately before writing it: all 12 migration files read fresh
in full (not recalled from earlier in this session), every route file's
actual response shape, `.env.example`'s exact variable names, and
`server/README.md`'s existing (already-accurate) endpoint reference cross-
checked rather than duplicated.

**New:**
- `docs/ARCHITECTURE.md` — the centerpiece: a system overview (with an
  ASCII diagram of the Fire TV → API → Neon path and what each layer owns
  and never touches), a full table-by-table database reference (purpose +
  key design decisions for all 10 application tables, drawn from each
  migration's own header comments but reorganized as a lookup table
  rather than 12 separate chronological files), the QR/session/token-
  expiration/device-association/logout authentication flow with a
  sequence diagram, and the synchronization architecture (what syncs, how
  often, conflict resolution, offline behavior, retry behavior) distilled
  from Milestones 6-13's own reasoning into one current-state reference
  instead of scattered across per-milestone changelog entries.
- `docs/DEPLOYMENT.md` — Neon setup (including the pooled-vs-direct
  connection string distinction migrations need), backend deployment
  (graceful shutdown, health check, `trust proxy`'s single-hop assumption
  and when to revisit it), every environment variable on both the backend
  and Android sides, domain configuration, why HTTPS here is load-bearing
  rather than incidental (tied directly to Milestone 14/15's build-time
  `require(apiBaseUrl.startsWith("https://"))` check), and how the QR
  activation URL is actually constructed.
- `docs/TESTING.md` — the durable, non-milestone-numbered testing guide:
  running the 131 backend unit tests, running the automated
  `npm run e2e` end-to-end script, and the eight-scenario real-hardware
  test plan (moved here from `docs/milestone-16-e2e-test-plan.md`, which
  now points here instead of carrying its own now-duplicate copy, so the
  steps exist in exactly one place rather than two that could drift).

**Changed:**
- `docs/milestone-16-e2e-test-plan.md` — its "What still needs real
  hardware" section (the eight step-by-step scenarios) replaced with a
  pointer to `docs/TESTING.md`'s canonical copy; the historical "what was
  verified, 40/40" record from Milestone 16 itself is untouched.
- `server/README.md` — removed the stale "Milestone 9 (current)"
  framing (the file was last edited when addon sync was in progress; the
  system has since reached Milestone 16) in favor of linking
  `docs/ARCHITECTURE.md`/`docs/DEPLOYMENT.md`; added the `npm run e2e`
  section. Its existing endpoint-by-endpoint reference was left as-is —
  already accurate, already thorough, no reason to duplicate it into
  `ARCHITECTURE.md` as well.
- `README.md` (repo root) — replaced the "Step 1 of the rebuild: Home
  screen" status line (accurate when written, badly stale after 16
  milestones of feature and account-system work since) with the app's
  actual current feature set, and expanded the project-structure listing
  to include every package added since (`data/auth`, `data/network`,
  `data/sync`, `data/history`, `data/player`, `ui/auth`, plus the
  `server/` subproject) — the previous listing only ever described the
  original home-screen-only rebuild.

**Tests performed:** N/A for the documentation itself (no code changed to
test); every factual claim inside the new documents was checked against
its actual source (migration SQL, route handlers, schema files, kdoc
comments) at write time rather than assumed correct from memory —
documented as an explicit step in "Changes" above rather than left
implicit, since inaccurate documentation would be a real defect in a
milestone whose entire deliverable *is* documentation.

**Issues discovered:** none in the underlying system — this milestone
read and organized what Milestones 0-16 already built and verified, it
didn't uncover new application behavior.

**Issues fixed:** N/A — see above.

**Milestone 17 is complete.** All 18 milestones (0-17) are now done. The
one open item across the whole project remains Milestone 16's hardware
pass — see `docs/TESTING.md` §3 to run it, and append the result to
Milestone 16's entry above when it happens, per that section's own
"Recording a hardware run" note.

## Post-Milestone-17 — Direct Password Sign-In on the Fire TV Remote

**Status:** Complete.

**Context:** Not one of the original 18 milestones — added afterward, at
the user's explicit request, once the QR flow was confirmed working on a
real deployed backend and a real device: "I still want the ability to
signup or sign in using the firestick, so the user isn't forced to use
the QR code if they don't want to." Milestones 4/5 deliberately routed
every TV sign-in through the QR/activation-page flow specifically because
the Fire TV has no on-device keyboard entry point built for it at the
time; this doesn't revisit that decision so much as add a second, fully
independent path alongside it — the QR flow is untouched and remains the
default first two buttons on `AuthStartScreen`.

**Changes:** Entirely additive on the Android side; the backend needed no
changes at all. `POST /auth/register` and `POST /auth/login` were built
and fully tested back in Milestone 3, but nothing on the TV had ever
called them — every prior sign-in path went through the QR/activation
flow's own `POST /auth/qr/complete` instead. This feature is simply the
first caller of those two endpoints from the Fire TV app itself.

**New:**
- `PasswordSignInViewModel.kt` — `validateCredentials()` (a small,
  unit-tested, plain top-level function: catches a missing `@`, a missing
  domain dot, or a too-short password before spending a network round
  trip, without trying to out-validate the server's own zod schema,
  which remains the real authority), plus a ViewModel that deliberately
  duplicates, rather than shares, `QrSignInViewModel`'s post-auth
  migration-decision handling — two real call sites isn't yet enough to
  justify guessing at a shared abstraction's shape.
- `PasswordSignInScreen.kt` — the on-device form: email, an optional
  display name (register mode only), a password field with a show/hide
  toggle, and a login/register mode switch, all wired into one D-pad
  focus chain. The form stays on screen through a failed attempt (a typo,
  a wrong password) rather than clearing, so the user never has to
  re-type an email address they already got right.
- `app/src/test/java/com/mangotv/app/ui/auth/PasswordSignInViewModelTest.kt`
  — 11 JVM unit tests covering every `validateCredentials()` branch
  (blank/whitespace-only email, missing `@`, missing domain dot, embedded
  whitespace, surrounding whitespace trimmed, password below/at the
  8-character minimum, and that email is checked before password).

**Changed:**
- `AuthDtos.kt` — added `RegisterRequest`/`LoginRequest`/
  `AuthResultResponse`, matching `server/src/schemas/auth.ts`'s
  `registerSchema`/`loginSchema` and the response shape assembled in
  `routes/auth.ts` field-for-field (re-verified directly against current
  server source, not assumed from memory).
- `AuthApiClient.kt` — added `register()`/`login()`, reusing the existing
  `post()`/`execute()` helpers (already handle both 200 and 201 via
  `response.isSuccessful`).
- `AuthRepository.kt` — added `registerWithPassword()`/
  `loginWithPassword()`, sharing a private `authenticateWithPassword()`
  helper. Both reuse the same `DeviceIdentity.getOrCreate()` the QR flow
  uses, so a device recognized via one path is recognized the same way
  via the other.
- `AuthStartScreen.kt` — added a third, lower-emphasis, fully
  D-pad-focusable option below the existing QR hint text ("Prefer to
  type on your remote instead?"), wired into the existing Log In/Sign Up
  focus chain. The original two buttons and their behavior are unchanged.
- `MangoRoutes.kt` / `MangoNavHost.kt` — new `auth/password` route.
- `docs/ARCHITECTURE.md` §3 — restructured to document both paths: 3.1
  (QR flow) reworded to stop claiming the app "never collects or
  transmits a password" *unconditionally* (now scoped to that path
  specifically), and a new §3.2 added describing the direct-entry flow,
  its sequence diagram, and why it's additive rather than a replacement.
  Later subsections renumbered (old 3.2-3.5 → 3.3-3.6); checked for
  cross-references first — none existed outside this file.

**Tests performed:**
- 11 new JVM unit tests for `validateCredentials()`, covering every
  branch and the email-before-password ordering.
- Manual brace/paren-balance check across all 9 touched/created Kotlin
  files (a small script counting `{`/`}` and `(`/`)` per file) — all
  balanced.
- Manual import-completeness and duplicate-import check on every touched
  file.
- Manual field-by-field cross-check of the new DTOs and the actual
  request/response wire shape against current server source: `email`,
  `password`, `displayName`, `deviceId`, `deviceName`, `platform` on the
  way in (`server/src/schemas/auth.ts`), and `accessToken`/
  `accessTokenExpiresAt`/`refreshToken`/`refreshTokenExpiresAt`/`user`
  (`{id, email, displayName}`) on the way back
  (`routes/auth.ts`'s `serializeTokens`, `authService.ts`'s
  `insertUser`/`verifyCredentials`) — confirmed to match exactly in both
  directions.
- **Not performed:** an actual Kotlin/Gradle compile. This sandbox has no
  Android SDK and no pre-populated Gradle/Maven cache (confirmed by
  checking for both directly), and fetching a full Android SDK plus AGP's
  dependency graph from scratch isn't realistic here — the same
  constraint noted since Milestone 0. `build-apk.yml` (manual-dispatch
  only on this branch) is the actual compile verification and needs to be
  triggered after this is pushed.

**Issues discovered:** none in existing code — this is new, additive
functionality, not a fix.

**Issues fixed:** N/A — see above.

**Update — hero image + reworked into a method-choice screen:** two rounds
of direct user feedback on the shipped UI, both addressed in the same
working session before any of this had been reviewed elsewhere:

1. **Living room hero image.** The user supplied a template mockup and a
   background photo (a TV in a living room, extracted directly from the
   conversation's own image attachments and added as
   `res/drawable-nodpi/auth_hero_living_room.webp`). `AuthStartScreen` now
   draws it full-bleed on the right, with a `drawWithCache` gradient scrim
   that's solid `MangoBackground` for the left half and fades linearly to
   fully transparent by the right edge — alpha-only, so the RGB channel
   stays constant through the fade instead of muddying through black the
   way interpolating to `Color.Transparent` would.
2. **Layout/copy fixes once that image was in place:** the left column's
   `widthIn` was 620dp — comfortably past the fade's start at the screen's
   own horizontal midpoint (~480dp on this app's 960dp reference width;
   see `ui/theme/Dimens.kt`'s "1080p/4K screens" convention) — so the
   Log In/Sign Up buttons and the body paragraph could visibly
   run into the image. Reduced to 400dp, which clears the fade with margin
   to spare. Also dropped "live TV" from the body copy per the user's
   request ("Stream the latest movies, TV shows and more.").
3. **The third "Prefer to type on your remote instead?" button is gone.**
   Not because direct password entry was removed — because where the
   choice lives moved. `AuthStartScreen` is back to exactly two buttons;
   both now lead to a new `AuthMethodScreen` (`auth/method/{intent}`) that
   asks "Scan a QR Code" or "Type on My Remote" before committing to
   either path. This is a UX reshuffle, not a functional one:
   `QrSignInScreen` and `PasswordSignInScreen` are otherwise unchanged,
   and the `intent` ("login"/"register") argument threads through
   `AuthMethodScreen` to whichever one is chosen exactly as it did before
   — still display-only, still never sent to the backend.
4. **`PasswordSignInViewModel` now takes a `SavedStateHandle`**, mirroring
   `QrSignInViewModel`'s existing pattern exactly, so its initial
   Login/Register mode matches whichever button the user pressed on
   `AuthStartScreen` two screens back, instead of always defaulting to
   Login. The in-screen mode toggle still overrides it either way.

**Tests performed (this update):** re-ran the same manual verification as
the original entry on every newly touched/created file (`AuthStartScreen.kt`,
the new `AuthMethodScreen.kt`, `PasswordSignInViewModel.kt`,
`MangoRoutes.kt`, `MangoNavHost.kt`) — brace/paren balance, duplicate-import
check, and a full-codebase grep for stale references to the removed
`MangoRoutes.AUTH_PASSWORD` constant and `onUsePassword`/
`usePasswordFocusRequester` (none found). Same Kotlin-compile caveat as
before: `build-apk.yml` triggered fresh after pushing, not verified locally.

**Issues discovered (this update):** `QrSignInScreen`'s own kdoc still said
"Reached from either AuthStartScreen button," which stopped being exactly
true once `AuthMethodScreen` was inserted in between. Corrected it while
in the area.

**Issues fixed (this update):** see above (kdoc correction) — nothing
functional.

## Post-Milestone-18 — Auto-Remove Movies from Continue Watching Past 85% Watched

**Status:** Complete.

**Context:** User request: "automatically remove a movie from continue
watching if user has watched more than 85% of the movie." Continue
Watching was previously only ever cleared for a title when a report
carried `completed: true`, and `PlayerScreen`'s reporting loop only sends
that on ExoPlayer's natural `STATE_ENDED` event (`PlaybackPhase.Ended`).
A user who backs out of a movie during the credits, or leaves the player
a few minutes before the stream's own end, never triggers that event, so
the title lingered in Continue Watching indefinitely despite being
effectively finished.

**Changes:**
- `server/src/services/playbackProgressService.ts` — `recordProgress` now
  derives its own `completed` value instead of trusting `input.completed`
  outright: for `contentType === "MOVIE"`, crossing 85% of `durationMs`
  (`positionMs / durationMs > 0.85`) counts as completed even when the
  client reported `completed: false`, clearing (soft-deleting) the
  title's `continue_watching` row and marking its `watch_history` row
  `completed` the same way a natural end-of-playback report already did.
  Scoped to movies only — an episode's own completed flag stays
  per-episode, so being mostly through one episode never clears the
  parent show's Continue Watching card out from under the next episode.
  No client changes were needed: every existing report site (periodic
  while playing, on pause, on stop/dispose, and on natural completion)
  already sends real `positionMs`/`durationMs`, and the Android app's
  `ContinueWatchingSyncRepository.reconcile()` already applies whatever
  `continueWatching` state the server's response carries back, including
  a non-null `deletedAt`.
- `server/README.md`, `docs/ARCHITECTURE.md` — updated the
  `POST /user/watch-progress` and `continue_watching` descriptions to
  document the 85% rule alongside the existing `completed: true` one.

**Tests added (`server/tests/watch-progress.test.ts`):**
- A movie past 85% of its duration is cleared from Continue Watching (and
  its `watch_history` row marked `completed`) even though the report
  itself said `completed: false`.
- A movie at exactly 85% is not yet cleared — the rule is "more than,"
  not "at least."
- An episode past 85% of its own runtime does not clear the parent show's
  Continue Watching row (contentType-scoping check).

**Tests performed:** Ran the full backend suite locally against a
throwaway local Postgres 16 database (started for this session; not the
project's Neon instance) — `npm test`: 134/134 passed. `npm run
typecheck`: clean.

**Issues discovered:** none beyond the one described in Context.

**Issues fixed:** see Changes above.

## Post-Milestone-19 — Faster Source Selection (Progressive Loading)

**Status:** Complete.

**Context:** User report: the "Select a Source" screen was slow to load.
`SourcesViewModel.load()` queried every active addon's `getStreams()` in
parallel but sat on `awaitAll()` before showing anything, so the whole
screen stayed on its loading skeleton for as long as the single slowest
installed addon took to answer — even when every other addon had already
responded in milliseconds. Real Stremio-style "stream" addons commonly
scrape live sources and can genuinely take several seconds (unlike
catalog/meta endpoints), so the picker felt sluggish with more than one
addon installed, or even with just one that's a little slow.

**Changes:**
- `SourcesViewModel.kt` — `load()` now branches in two directions after a
  purely local (no-network) check of whether this load can end in the
  existing Continue-Watching "resume" shortcut:
  - The resume path (an exact season/episode match whose last-used source
    is still available skips straight to Player) is unchanged: it still
    waits for every provider before deciding, since it needs the full
    merged stream list to know whether to skip the picker at all, and
    must never flash the interactive list first.
  - The normal "show the picker" path now fans out every provider's
    `getStreams()` call and publishes results as each one completes (via
    a `Channel`, drained in completion order rather than launch order)
    instead of waiting for `awaitAll()`. A fast addon's sources appear
    immediately; slower addons' results are appended as they arrive.
  - Added `SourcesUiState.Loaded.isSearchingMore`, true while any
    provider is still outstanding.
- `SourcesScreen.kt` — while `isSearchingMore` is true: an empty list
  shows a new `SourcesSearchingState` ("Searching for sources…") instead
  of the "No sources found, try installing more addons" empty state
  (misleading before slower addons have had a chance to reply); a
  non-empty list shows whatever's arrived so far plus a small inline
  "Looking for more sources…" indicator, reusing the same amber
  `CircularProgressIndicator` style `SearchScreen` already uses for its
  own in-progress state.

**Tests performed:** This sandbox has no Android SDK configured (no
`ANDROID_HOME`, no `local.properties`), and per every prior milestone's
own notes, fetching one from scratch here isn't realistic — so, matching
this project's established fallback for Kotlin-only changes: a
script-based brace/paren/bracket-balance check on both touched files; a
full manual re-read of the new `load()` control flow (the resume-vs-picker
split, the channel's send/receive count matching exactly, Compose
recomposition/focus behavior around a streams list that now grows across
multiple emissions); confirmed both `SourcesUiState.Loaded(...)`
construction sites already use named arguments (a positional call is what
a new field with a default value could otherwise silently break) and that
no existing test references `SourcesViewModel`/`SourcesUiState` — this
app has exactly one ViewModel unit test in the whole project
(`PasswordSignInViewModelTest`), and it covers a pure function, not a
provider-fan-out ViewModel like this one, so no existing coverage needed
updating. **Not performed:** an actual Kotlin/Gradle compile or on-device
verification — `build-apk.yml` (manual-dispatch only on this branch) is
the real compile check and needs to be triggered after this is pushed.

**Issues discovered:** none beyond the one described in Context.

**Issues fixed:** see Changes above.

## Post-Milestone-20 — Watched Tick Mark on Every Poster, Not Just My List

**Status:** Complete.

**Context:** The prior milestone ("Add watched tick mark and My List
auto-add at 85% movie completion", commit `abe0b75`) added
`Content.watched`, `ContentCard`'s green checkmark badge, and
`MyListRepository.markWatched()` — but only `MyListViewModel.toContent()`
ever set `watched = true` on a `Content` instance. Every other screen
(Home, Movies, TV Shows, Genre Results, Search, Detail's Similar row)
built its `Content` items with the field left at its `false` default, so a
watched movie's tick only ever appeared once the user opened My List
itself, not on the same poster anywhere else in the app.

**Changes:**
- `HomeViewModel.kt` — added a `watchedIds` field kept in sync via a new
  `myListRepository.items` collector (mirroring the existing
  `continueWatchingRepository.items` one already there), applied to
  `rawSections` and `continueWatchingSection` inside `applyPreferences()`
  via new `HomeSection.withWatchedFlags()` / `Content.withWatchedFlag()`
  helpers.
- `TypeBrowseViewModel.kt` (backs Movies/TV Shows), `GenreResultsViewModel.kt`
  — same `watchedIds` + collector pattern; both now rebuild their
  published `HomeSection` from the pristine `allItems` list (via a new
  `currentSection()`) whenever watched status changes, not only on their
  own `load()`/`loadMore()`.
- `SearchViewModel.kt` — added `rawMovies`/`rawTvShows` fields (search
  results previously lived only inside the already-emitted
  `SearchUiState.Results`, leaving nothing pristine to re-stamp from) plus
  the same collector, re-publishing via a new `currentResults()`.
- `DetailViewModel.kt` — added `rawContent`/`rawSimilar` fields (the two
  inline `DetailUiState.Success(...)` constructions in `load()` now go
  through a new `publish()`) plus the same collector, so the Similar row's
  cards get the tick too.
- Every one of the above always re-derives its published list from a
  pristine, never-stamped source (the raw fetched items, never the last
  emitted UI state): `SavedListItem.watched` only ever flips false-to-true,
  but a title can still leave `watchedIds` entirely if the user manually
  removes it from My List, and re-stamping an already-stamped list can't
  represent that going back to unwatched — re-deriving from pristine data
  each time can.
- Each new collector only republishes while the current UI state is
  already a "loaded" one (`Loaded`/`Success`/`Results`), so it never
  overwrites a `Loading` or `Error` state with stale data.

**Tests performed:** This sandbox still has no route to `dl.google.com`
(the same limitation every prior milestone's own notes describe), so a
Gradle/AGP build isn't possible here — reconfirmed this session:
`:app:compileDebugKotlin` fails resolving the `com.android.application`
plugin itself, before any Kotlin source is even compiled. Fell back to
this project's established substitute for a Kotlin-only change: a
script-based brace/paren/bracket balance check on all five touched files
(all clean), plus a full manual re-read of each ViewModel's control flow
and every call site of the helpers introduced. **Not performed:** an
actual Gradle/Kotlin compile or on-device check — `build-apk.yml` CI is
the real compile check and should be triggered after this is pushed, then
verified on-device (watch a movie past ~85%, confirm the tick now also
shows on Home, Movies, TV Shows, Genre Results, Search, and Detail's
Similar row, not only My List).

**Issues discovered:** none beyond the one described in Context.

**Issues fixed:** see Changes above.

## Post-Milestone-21 — Backfill Watched Status From Existing Watch History

**Status:** Complete.

**Context:** User question: would a movie finished *before* the
Post-Milestone-19/20 "watched" work existed also get the tick and a My
List entry, or only ones finished from now on? Tracing every call site of
`markWatched()` confirmed the latter -- it fires only from
`PlayerViewModel.reportProgress()` during live playback, and nothing (not
`FirstLoginMigrationCoordinator`, not any sync repository) ever reads past
watch history to backfill it. Asked the user whether that gap should be
closed; they said yes.

**Changes:**
- `server/src/routes/history.ts`'s existing `GET /user/history` endpoint
  is unchanged -- it already returned everything needed (`completed`,
  `contentType`, `contentId`, `providerId`, `title`, `posterUrl`,
  keyset-paginated on `watched_at`) and simply had no client consumer yet.
  This entire milestone is client-only.
- `ContinueWatchingDtos.kt` -- added `WatchHistoryListResponse`; updated
  its file comment, which previously said `/user/history` had "no client
  here yet."
- `PlaybackProgressApiClient.kt` -- added `getHistory(accessToken, limit,
  before)`, keyset-paginated the same way the server's own
  `historyQuerySchema`/`listWatchHistory` already do (`limit` capped at
  200 to match the schema's own max; `before` is the previous page's
  oldest item's own `watchedAt`, matching the server's "give me rows
  watched before this timestamp" contract exactly).
- New `WatchedBackfillState.kt` -- a device-scoped one-time-done flag,
  the same shape as `FirstSyncState` (`isDone()`/`markDone()`/`reset()`
  over a boolean DataStore key), for the same reason: this needs to run
  once, not on every sync.
- `WatchlistSyncRepository.kt` -- new
  `backfillWatchedFromHistoryIfNeeded()`: pages through `/user/history`
  newest-first, filters to `contentType == MOVIE && completed == true`
  (the server already re-derives `completed` from its own >85% rule, so
  this matches PlayerViewModel's live threshold check exactly, not a
  separately-invented rule), and replays each match through the existing
  `MyListRepository.markWatched()` -- already idempotent (no-ops once an
  item is watched=true) and already wired to push to `watchlist_items`
  via `onLocalChange`, so no new server-side write path was needed either.
  Only marks `WatchedBackfillState` done after a full, uninterrupted
  pass; a network failure mid-scan leaves it not-done so the next
  `syncAll()` simply starts over from the newest entry, rather than
  resuming from a partial cursor.
- `SyncManager.kt` -- `syncAll()` now calls
  `watchlistSyncRepository.backfillWatchedFromHistoryIfNeeded()` right
  after its existing pull+retry `.join()`, but deliberately NOT inside
  that joined block -- fire-and-forget, so a long watch history can't add
  perceptible delay to an otherwise-fast app launch, and it always runs
  against the account's just-pulled My List state rather than a stale
  local cache.
- `AccountSwitchCoordinator.kt` -- resets `WatchedBackfillState` on
  sign-out, mirroring `FirstSyncState`'s own reset, so a different
  account signing in on the same device gets its own fresh backfill pass
  instead of inheriting the previous account's "already done."
- `AppContainer.kt` -- wires the new `WatchedBackfillState` singleton into
  both `WatchlistSyncRepository` and `AccountSwitchCoordinator`.

**Tests performed:** Same sandbox limitation as every recent milestone
(no route to `dl.google.com`, so no Gradle/AGP build is possible here): a
script-based brace/paren/bracket balance check on all seven touched/added
files (all clean), a full manual re-read of the pagination loop (cursor
direction, page-size-based termination, the idempotent replay), and
confirmed no other call site constructs `WatchlistSyncRepository` or
`AccountSwitchCoordinator` that would break from their new constructor
parameter (only `AppContainer.kt` constructs either, already updated).
Confirmed `GET /user/history`'s actual route mounting
(`app.use("/user", historyRouter)` + `historyRouter.get("/history", ...)`)
matches the URL the new client call uses. **Not performed:** an actual
Gradle/Kotlin compile, or an on-device/server-integration check --
`build-apk.yml` CI is the real compile check; on-device verification
should specifically confirm that a movie finished *before* this shipped
(and not rewatched since) gets its tick and a My List entry after the
next app launch or sign-in, without noticeably slowing that launch down.

**Issues discovered:** none beyond the one described in Context.

**Issues fixed:** see Changes above.

## Post-Milestone-22 — Wire Up Detail's "Mark As Watched" Button

**Status:** Complete.

**Context:** User request: the three-dot menu on a movie/TV show's Detail
page already had a "Mark as watched" button (`DetailHeroSection`'s
`Icons.Outlined.CheckCircle` `HeroIconButton`, revealed by tapping the
three-dot "More options" button next to Play) -- but `DetailScreen.kt`
wired its `onWatched` callback to a literal no-op (`onWatched = {}`), so
tapping it did nothing. This button predates every "watched" work this
session did.

**Changes:**
- `DetailViewModel.kt` -- added `markWatched()`: reads the current
  `DetailUiState.Success.content` and calls the existing
  `MyListRepository.markWatched(content)` directly (non-suspend, since
  `markWatched()` already fires fire-and-forget on its own scope --
  no `viewModelScope.launch` needed, unlike `toggleMyList()`). Works for a
  TV show, not just a movie: `markWatched()` itself has no type
  restriction -- the movie-only scoping the rest of this feature uses
  lives in `PlayerViewModel`'s own auto-detection logic (a single episode
  crossing 85% shouldn't auto-mark a whole show), which doesn't apply to
  a user's own explicit, deliberate choice here.
- `DetailScreen.kt` -- threaded a new `onMarkWatched: () -> Unit` through
  `DetailContent` (wired to `viewModel::markWatched`), replacing the
  `onWatched = {}` stub with `onWatched = onMarkWatched`, and passing the
  already-available `content.watched` through as `DetailHeroSection`'s
  new `isWatched` parameter.
- `DetailHeroSection.kt` -- added `isWatched: Boolean = false`; the
  button's icon/description now swap to a filled checkmark / "Watched"
  once true, the same way its neighboring Watchlist button already swaps
  Add/Check on `isInMyList` -- without this, a tap would silently update
  `MyListRepository` with no visible confirmation on a button whose
  neighbor already sets that visual-feedback expectation. Deliberately
  stays a one-way action (no "unmark" tap), matching
  `MyListRepository.markWatched()`'s own false-to-true-only contract used
  everywhere else this session.

**Tests performed:** Same sandbox limitation as every recent milestone
(no route to `dl.google.com`): brace/paren/bracket balance check on all
three touched files (clean), full manual re-read, and confirmed
`DetailHeroSection` has exactly one call site (`DetailScreen.kt`) so no
other caller needed updating. `Icons.Filled.CheckCircle` was added
alongside the file's existing `Icons.Outlined.CheckCircle` import --
confident (not verified by compiling) this doesn't collide, since Kotlin
resolves same-named extension properties by their differing receiver
type (`Icons.Filled` vs `Icons.Outlined`), the same pattern already used
elsewhere in this codebase (e.g. `Icons.Filled.Check` alongside other
icon families). **Not performed:** an actual Gradle/Kotlin compile or
on-device check -- `build-apk.yml` CI is the real compile check; on-device
verification should open a movie and a TV show's Detail page, tap the
three dots, tap "Mark as watched," and confirm the icon switches to
filled immediately and the title appears in My List's Watched filter.

**Issues discovered:** none beyond the one described in Context.

**Issues fixed:** see Changes above.

## Post-Milestone-23 — "Mark As Watched" On The Long-Press Menu Too

**Status:** Complete.

**Context:** User request: add the same "Mark as watched" action to a
poster's long-press quick-actions menu (`CardActionsMenu.kt`), not only
Detail's three-dot menu (Post-Milestone-22). This menu already renders
once at the NavHost root for every `ContentCard` in the app (Home's rows,
My List, Movies/TV Shows/Genre grids, Detail's Similar row -- see its own
kdoc), so this one change reaches every poster, not just certain screens.

**Changes:**
- `CardActionsMenu.kt` -- added a `CardActionRow` for "Mark as watched"
  right after the existing "Add/Remove My List" row (both concern My
  List status), calling `myListRepository.markWatched(content)` directly
  (non-suspend -- no `coroutineScope.launch` needed, unlike the
  neighboring "Add/Remove My List" row's `toggle()` call, which is
  suspend). Works for a movie or TV show, same reasoning as
  Post-Milestone-22's Detail button: `markWatched()` itself has no type
  restriction.
- Added a new `isWatched` local val, derived from the already-collected
  `savedIds` (`myListRepository.items`) the exact same way the existing
  `isInMyList` is -- not from `content.watched` -- so the row's
  icon/label are correct regardless of which screen's `Content` this menu
  happened to be opened from (some screens stamp `watched` onto `Content`
  by now; this reads the single source of truth directly instead of
  trusting that every caller does). Filled `CheckCircle` + "Watched" once
  true, outlined `CheckCircle` + "Mark as watched" otherwise -- same
  swap Post-Milestone-22 already established for Detail's own button.
  Every row here already calls `state.dismiss()` right after its action,
  so (unlike Detail's button) there's no expectation of watching the icon
  change live in an still-open menu -- it just closes immediately either
  way.

**Tests performed:** Same sandbox limitation as every recent milestone
(no route to `dl.google.com`): brace/paren/bracket balance check (clean)
and a full manual re-read. `Icons.Filled.CheckCircle` alongside
`Icons.Outlined.CheckCircle` in the same file -- confident (not
compiled) this doesn't collide, same reasoning and precedent as
Post-Milestone-22. **Not performed:** an actual Gradle/Kotlin compile or
on-device check -- on-device verification should long-press a poster on
Home (or any grid), tap "Mark as watched," and confirm the poster's own
watched tick appears and the title shows up in My List's Watched filter.

**Issues discovered:** none beyond the one described in Context.

**Issues fixed:** see Changes above.

## Post-Milestone-24 — My List Becomes a Grid Catalogue Like Movies/TV Shows

**Status:** Complete.

**Context:** User request: My List should look like the Movies tab -- a
scrollable multi-column catalogue -- instead of a single horizontal row
you scroll sideways through (`RowsBrowseLayout.ROWS`, `My List`'s only
consumer of that layout since it was introduced).

**Changes:**
- `RowsBrowseScreen.kt` -- `RowsBrowseGridContent` (Movies/TV Shows/Genre
  Results' grid) gained optional `filterOptions`/`selectedFilterIndex`/
  `onFilterSelected` params. When non-empty, they replace `CatalogSortBar`
  in the exact same "sort_bar" LazyColumn slot with a row of `FilterPill`s,
  rather than adding a second bar above/below it -- sort reorders an
  unchanging set of items, filter narrows which items exist at all, and My
  List has no use for the other today, so this is a slot swap. Every
  index offset that assumes exactly one bar item between the title and the
  first grid row (`targetRowIndex + 2`, etc.) needed no changes, since the
  slot itself still holds exactly one item either way -- this is what kept
  the change small against a screen whose focus/scroll machinery has
  already been tuned through several rounds of real stutter bugs (see the
  file's own doc comments). Added a `filterChipFocusRequesters` list
  (mirroring `RowsBrowseLoadedContent`'s own, one per chip so returning
  from the nav bar lands on whichever filter is selected) alongside the
  existing single `sortBarFocusRequester`, and made `contentFocusRequester`/
  the nav bar's `onNavigateDown` pick whichever the active layout needs.
  `RowsBrowseContent`'s GRID dispatch branch now threads filterOptions
  through to this function (previously ROWS-only).
- `FilterPill.kt` -- added optional `focusUp`/`focusDown` params (default
  null, so existing callers are unaffected), mirroring `CatalogSortPill`'s
  own, so a filter pill embedded in the grid's fixed bar slot can wire the
  same explicit up/down handoff the sort bar already needed there.
- `MyListScreen.kt` -- passes `layout = RowsBrowseLayout.GRID`. No
  `MyListViewModel`/data changes needed: it already produces exactly one
  `HomeSection`, and `RowsBrowseContent` already flattens every section's
  items before handing them to the grid, so the existing All/Watched
  filtering logic carries over unchanged.
- `RowsBrowseLayout.ROWS` and `RowsBrowseLoadedContent` (the original
  horizontal-shelf renderer) are now unused -- My List was their only
  caller. Left in place rather than deleted: removing ~140 lines of
  focus/scroll logic I can't compile-test felt like a separate cleanup
  decision from the layout change actually requested, not a call to make
  unilaterally in the same pass. Updated the stale doc comments that used
  to say "My List keeps this" so they don't mislead a future reader.

**Tests performed:** Same sandbox limitation as every recent milestone (no
route to `dl.google.com`): brace/paren/bracket balance check on all three
touched files (clean), and a full manual re-read confirming every index
offset in `RowsBrowseGridContent` (the two `+ 2` `LaunchedEffect`s, the
initial-focus effect, `onNavigateDown`'s scroll target) still holds given
the bar slot always contains exactly one item regardless of which content
it renders. Confirmed `RowsBrowseGridContent` has no other call sites
needing the same treatment (Movies/TV Shows/Genre Results never pass
`filterOptions`, so they're unaffected) and that `FilterPill`'s two new
optional params don't change its existing callers (`RowsBrowseLoadedContent`'s
own filter bar, which doesn't pass them). **Not performed:** an actual
Gradle/Kotlin compile or on-device check -- on-device verification should
open My List, confirm it now scrolls as a multi-column grid, confirm the
All/Watched filter pills still work and still restore focus correctly via
the nav bar's DOWN key and UP from the first grid row, and confirm Movies/
TV Shows/Genre Results are visually and behaviorally unchanged.

**Issues discovered:** none beyond the one described in Context.

**Issues fixed:** see Changes above.

## Post-Milestone-25 — Remove-From-Watched, and Newest-Added-First in My List

**Status:** Complete.

**Context:** User request: two follow-ups to the watched-tracking work.
(1) Every "Mark as watched" surface (Post-Milestone-22/23) only ever set
`watched=true` -- there was no way to undo a mis-tap or change of mind,
short of manually editing the account's data. (2) My List's new grid
(Post-Milestone-24) still rendered items in `myListRepository.items`' own
storage order (oldest-added first, inherited from the server's
`added_at ASC`), rather than newest-first.

**Changes:**
- `MyListRepository.kt` -- added `toggleWatched(content)`, a bidirectional
  sibling to the existing one-way `markWatched(content)`: adds the item
  (watched=true) if untracked, otherwise flips `watched` in whichever
  direction it wasn't already. `markWatched()` itself is unchanged and
  still the only thing `PlayerViewModel`'s live auto-detection and the
  history backfill call -- neither should ever be capable of *unwatching*
  something just because of how a playback report or a historical row
  happened to read, only a deliberate user action should. Only ever flips
  the `watched` flag, never removes the item from My List entirely, which
  stays the separate, existing `toggle()`'s job.
- `DetailViewModel.kt` -- renamed `markWatched()` to `toggleWatched()` and
  pointed it at the new repository method (the old name was actively
  misleading once tapping it again could unmark); threaded the rename
  through `DetailScreen.kt`'s `onMarkWatched` -> `onToggleWatched` param.
- `CardActionsMenu.kt` -- its "Mark as watched" row now calls
  `myListRepository.toggleWatched()` instead of `markWatched()`.
- `DetailHeroSection.kt` / `CardActionsMenu.kt` -- both watched
  buttons/rows now say "Remove from Watched" once already watched
  (previously just "Watched"), matching the action-oriented phrasing the
  neighboring "Add to My List"/"Remove from My List" control already uses,
  rather than only describing the current state.
- `Content.kt` -- updated `watched`'s own doc comment, which had drifted
  stale twice over (still said "the player has marked watched," and still
  said "always false outside of My List's own cards today" from before
  Post-Milestone-20 stamped it everywhere else too).
- `MyListViewModel.kt` -- `toSections()` now reverses the item list before
  building the displayed `HomeSection`. `myListRepository.items` itself
  stays oldest-first end to end (`toggle()`/`markWatched()`/
  `toggleWatched()` all append a new item to the end and never reorder an
  existing one in place; `WatchlistSyncRepository.pullFromServer()`/
  `reconcile()` mirror the server's own `added_at ASC` order the same
  way) -- reversing at display time was the only change needed, and
  every other reader of `myListRepository.items` (`savedIds`,
  `isInMyList`, the sync repository's own push/pull logic) is unaffected
  since none of them depend on its order. Deliberately not sorted by
  `SavedListItem.addedAtMillis`: that field isn't part of `WatchlistItemDto`
  at all, so it gets reset to "now" on every server pull for every item in
  the response -- sorting by it would have looked fine locally and then
  silently reshuffled toward "arbitrary" after the next app launch or sync.

**Tests performed:** Same sandbox limitation as every recent milestone (no
route to `dl.google.com`): brace/paren/bracket balance check on all eight
touched files (clean), and a full manual re-read. Specifically traced
every existing call site of `markWatched()` (`PlayerViewModel`,
`WatchlistSyncRepository`'s backfill) to confirm neither was accidentally
repointed at `toggleWatched()`, and traced `myListRepository.items`'
write sites (`toggle`, `markWatched`, `toggleWatched`,
`WatchlistSyncRepository.reconcile`/`pullFromServer`) to confirm the
"append new, never reorder existing" invariant the reversed display
depends on actually holds everywhere the list is written. **Not
performed:** an actual Gradle/Kotlin compile or on-device check --
on-device verification should mark a title watched, confirm the tick
appears, tap the same control again, confirm the tick disappears and the
title drops out of My List's Watched filter (while staying in All); and
should add several titles to My List and confirm the most recently added
one appears first in the grid.

**Issues discovered:** none beyond the one described in Context.

**Issues fixed:** see Changes above.

## Post-Milestone-26 — Removed Titles Stay Removed (Watched-History Catch-Up Guard)

**Status:** Complete, not compiled (see Tests performed).

**Context:** Ported from the web app's fix of the same name (MangotvWebb
commits 826c753 and b641b28). The one-time watched-history catch-up
(`WatchlistSyncRepository.backfillWatchedFromHistoryIfNeeded()`) replays
every finished movie through `markWatched()`. Its done-flag is reset on
sign-out (`AccountSwitchCoordinator`) and is device-scoped, and a title the
person removed from My List is gone from the server's active list, so
nothing distinguished "removed on purpose" from "never added". Signing out
and in, or signing in on a second device, therefore put removed movies
back with a watched tick. Un-watching a title that stayed in the list was
undone the same way.

**Changes:**
- `WatchlistSyncRepository.kt` -- the catch-up now exits early (and marks
  itself done) when My List already has any titles; it only runs for an
  account whose list is empty. The decision is the small
  `shouldRunWatchedBackfill(myListSize)` function so it can be unit tested.
  `pullFromServer()` now returns whether the list was actually read.
- `SyncManager.kt` -- `syncAll()` runs the catch-up only when that pull
  succeeded, because a list that failed to load looks empty and would make
  a long-used account look brand new.
- `WatchedBackfillTest.kt` -- unit tests for the empty / non-empty rule.
- `RELEASE_NOTES.md` -- user-facing line under Unreleased.

**Tests performed:** Same sandbox limitation as every recent milestone (no
route to `dl.google.com`): unit tests written for the guard but not run
here, a re-read of the touched files, and a trace of every caller of
`pullFromServer()` (only `SyncManager.syncAll()` uses it, so the new
Boolean return breaks nothing). **Not performed:** a Gradle build, the unit
tests, or an on-device check -- on-device, remove a watched movie, sign out
and back in, and confirm it stays gone.

**Issues discovered:** An account whose My List is completely empty (every
title removed) still gets the catch-up on a fresh device, since there is
nothing left to tell removed titles apart from never-added ones; the web
app has the same limit. Making it fully airtight needs a synced record of
removed titles, which is a backend change and out of scope here.
Separately, an account that already had titles but never ran the catch-up
(upgraded from before it existed) now has it skipped for good.

**Issues fixed:** Removed or un-watched titles reappearing after sign-in.

## Post-Milestone-27 — Home Rows Without Repeats, Recommended Source Always First

**Status:** Complete, not compiled (see Tests performed).

**Context:** Ported from three web-app changes (MangotvWebb b7566d5 "Show
each title in only one Home row", 29a638f "Continue Watching without
repeats", 127d207 "Recommended source always first"). Before this, a title
could appear in several Home rows, Continue Watching could repeat a title
already shown below it, and the "Recommended" badge on Select a Source sat on
whatever row the current sort and filter placed it -- or vanished when the
filter hid it.

**Changes:**
- `HomeRowLogic.kt` (new) -- `dedupeSections()` keeps a title in the first
  row displayed that holds it and drops rows left empty;
  `withoutShownTitles()` removes from Continue Watching any title a
  catalogue row already shows, and returns null when nothing is left.
- `HomeViewModel.kt` -- `applyPreferences()` dedupes after the hidden rows
  are removed (so a hidden row never uses up a title) and before the hero
  pool is drawn, so the hero's ten titles follow the same rule. Continue
  Watching goes through `withoutShownTitles()` against the visible rows.
- `SourceOrdering.kt` (new) -- `sortSources()` (the previous inline sort,
  unchanged) and `orderSources()`, which puts the recommended source first
  and the filtered, sorted rest after it, listing it once.
- `SourcesScreen.kt` -- uses `orderSources()`. The recommended source stays
  first even when the active resolution filter would otherwise hide it, which
  is what the web does.
- `HomeRowLogicTest.kt`, `SourceOrderingTest.kt` -- unit tests for all of the
  above, including that inputs are never mutated and untouched rows are
  returned as the same objects.
- `RELEASE_NOTES.md` -- two user-facing lines under Unreleased.

**Tests performed:** Same sandbox limitation as every recent milestone (no
Android SDK, no route to `dl.google.com`): unit tests written but not run
here, brace/paren balance check on every touched Kotlin file (clean), and a
manual re-read. **Not performed:** a Gradle compile, the unit tests, or an
on-device check -- on-device, confirm no title repeats across Home rows,
Continue Watching shows only titles absent from the rows below it, and the
Recommended source is on top after switching filter and sort.

**Issues discovered:** Continue Watching now hides a half-watched title
whenever any catalogue row also lists it, so that title loses its progress
bar on Home. This matches the web exactly, but on a TV, where Continue
Watching is the main way back into a show, it may not be wanted -- flipping
it is a one-line change in `applyPreferences()`.

**Issues fixed:** see Changes above.

## Post-Milestone-28 — My List "Sort by"

**Status:** Complete, not compiled (see Tests performed). Revised in place
after review: it first shipped as a row of pills, and was changed to the web's
drop-down (see Post-Milestone-37 for the shared drop-down component).

**Context:** Ported from the web app (MangotvWebb 800068e "Add sort-by options
to My List", restyled as a drop-down in bc71264). My List could only show
newest-added first, with no way to reorder it.

**Changes:**
- `MyListSort.kt` (new) -- `MyListSort` (Recently Added, A-Z, Highest Rated,
  Newest) and `sortSavedItems()`. Every sort starts from the newest-added-first
  reading of the repository's oldest-first list, so ties (same rating or year)
  stay in recently-added order, and a title with no rating or year goes last.
  A-Z uses a primary-strength `Collator`, so it ignores case and accents.
- `MyListViewModel.kt` -- holds the selected sort and sorts after the
  All/Watched filter. `toSections()` no longer reverses; the order now comes
  from `sortSavedItems()`. `myListRepository.items` itself is untouched, so
  every other reader still sees the oldest-first list.
- `MyListScreen.kt` -- a "Sort by: Recently Added" drop-down beside the "My List"
  title, as on the web, built on `DropdownPicker`. The All / Watched pills stay
  below it. It is left out while the list is empty, since there is nothing to
  sort.
- `MyListSortTest.kt` -- unit tests for each order, tie-breaking, missing values
  and that the stored list is never mutated.
- `RELEASE_NOTES.md` -- user-facing line under Unreleased.

**Tests performed:** Same sandbox limitation as every recent milestone (no
Android SDK): unit tests for the sorting run on GitHub Actions, brace/paren
balance check on every touched Kotlin file (clean), and a manual re-read.
**Not performed:** an on-device check -- see Post-Milestone-37 for what to check
on the drop-down itself.

**Issues discovered:** none.

**Issues fixed:** see Changes above.

## Post-Milestone-29 — CI: Android SDK Setup Step Fixed

**Status:** Complete (verified by a green "Set up Android SDK" step and a
green unit-test step on GitHub Actions, run 121).

**Context:** Not a port. `build-apk.yml`'s "Set up Android SDK" step started
failing on 2026-10-02 with `Failed to find package 'tools'` before Gradle ever
ran, so no branch could be built or tested. It had last passed on 2026-09-14
(run 119 on `main`). The hosted runner image already ships the SDK; the
`android-actions/setup-android@v3` default package list asks `sdkmanager` for
the retired `tools` package.

**Changes:**
- `.github/workflows/build-apk.yml` -- `packages: ""` on the setup step, so it
  installs nothing extra. The workflow also only triggers on `main` and
  `claude/**` pushes, so a branch like `other_fixes` has to be built with the
  manual "Run workflow" button (`workflow_dispatch`).

**Tests performed:** Dispatched the workflow on `other_fixes`: SDK setup and
`testDebugUnitTest` passed.

**Issues discovered:** None beyond the above.

**Issues fixed:** The SDK setup failure.

## Post-Milestone-30 — Home Returns To The Exact Poster On BACK

**Status:** Complete, not compiled (see Tests performed).

**Context:** Ported from the web app's "Back buttons that return to the exact
place" (MangotvWebb 29a638f). The Firestick already did this on Movies, TV
Shows, Genre Results and My List (`RowsBrowseScreen`), but not on Home. Opening
a title from a Home row and pressing BACK reset Home's own remembered state:
focus went to the nav bar, `heroRegionFocused` started true, and the
top-pinning watchdog snapped the list back to the top.

**Changes:**
- `HomeScreen.kt` -- `HomeContent` now remembers the focused poster's row id and
  title id with `rememberSaveable` (ids, not indexes), updated through
  `ContentRow`'s existing `onItemFocusChanged`. On re-entry it reads them once,
  starts with the hero lock off, scrolls the row and the poster into view if the
  restored positions left them off screen, and focuses that exact poster through
  `ContentRow`'s existing `firstItemFocusRequester` / `targetItemIndex`. The
  remembered poster is cleared whenever focus returns to the nav bar or hero, so
  BACK from the hero's More Info still lands where it did before.
- `HomeRowLogic.kt` -- `findFocusRestoreTarget()`, the id-based lookup, kept pure
  so it can be tested. It returns nothing when the row or title is gone.
- `HomeRowLogicTest.kt` -- tests for a moved row, a missing title and a missing row.
- `RELEASE_NOTES.md` -- user-facing line under Unreleased.

**Tests performed:** The lookup is covered by unit tests, not run here (no
Android SDK in this sandbox); run on GitHub Actions afterwards, see the commit's
build. Brace/paren balance check on touched files (clean) and a manual re-read.
**Not performed:** an on-device check -- open a title from the third row, press
BACK, and confirm focus is on that poster, the row is centred, and the row's
horizontal position is where it was.

**Issues discovered:** BACK from the hero's More Info still lands on the nav bar,
not the hero button. Not looked at on the web side; a possible follow-up rather
than part of this change.

**Issues fixed:** Home losing its place on BACK.

## Post-Milestone-31 — Cast Photos And Characters (TMDB Lookup)

**Status:** Server side verified (typecheck plus its tests run against a local
Postgres). App side complete but not compiled here (see Tests performed).
**Needs a backend redeploy before it has any visible effect.**

**Context:** Ported from the web app (MangotvWebb 3d714f5, 9cf3490, 701095f).
`CastRow` already drew a photo and a character line, but the Stremio base
protocol gives cast as plain names, so `StremioMapper` only ever produced
`CastMember(name = ...)` and every avatar was the placeholder icon. TV shows
with season data also never showed a cast at all.

**Changes:**
- Server: `schemas/cast.ts`, `services/castService.ts`, `routes/cast.ts`
  (mounted in `app.ts`) -- `GET /user/cast?imdbId=tt...&type=MOVIE|TV_SHOW`,
  authenticated like every route under `/user`. It finds the title on TMDB by
  IMDb id, then reads its credits: up to 20 people with the character played and
  a `w185` photo address. Same pattern as the release-date lookup: the existing
  `TMDB_READ_ACCESS_TOKEN`, a 24 hour in-memory cache of hits and misses, and an
  empty list instead of an error when TMDB is unconfigured, has no match or
  fails. The IMDb id is matched against `^tt\d{1,10}$` before it is placed in
  the TMDB path, so nothing else a caller sends reaches TMDB.
- Server: `tests/cast.test.ts` -- auth, id validation, unconfigured, movie and TV
  paths, no match, caching and a TMDB error.
- App: `CastApiClient`, `CastDtos`, `CastRepository` (wired lazily in
  `AppContainer`), and `mergeCast()`. The merge fills photos and characters into
  the addon's own list by name (ignoring case, accents and punctuation), never
  overwrites anything the addon sent, keeps the addon's order, and uses TMDB's
  list when the addon sent none.
- App: `DetailViewModel.loadCast()` runs as its own coroutine alongside the
  trailer and release-date lookups, never delaying the page, and republishes the
  enriched cast. A late answer for a title the person has already left is dropped.
- App: `DetailScreen` shows the cast under the episodes for a TV show with season
  data, as the web does.
- App: `CastMergeTest.kt`.
- `RELEASE_NOTES.md` -- user-facing line under Unreleased.

**Tests performed:** Server: `tsc --noEmit` clean; `npm test` for `cast.test.ts`
and `releaseDates.test.ts` -- 15 of 15 passing against a local Postgres 16 with
all 14 migrations applied. App: same sandbox limitation as every recent
milestone (no Android SDK); unit tests written and run on GitHub Actions
afterwards, brace/paren balance check on touched files, manual re-read.
**Not performed:** an on-device check -- open a movie and a show whose addon
sends names only, and confirm photos and character lines appear a moment after
the page, and that a show lists its cast under the episodes.

**Deployment note:** the app only calls the new endpoint. Until the backend is
redeployed with this change, the call returns 404, which the app treats as "no
photos", so the page looks exactly as before. No new setting is needed; it reuses
the TMDB token the trailer and release-date lookups already use.

**Issues discovered:** The lookup only runs for ids that are IMDb ids (`tt...`),
which is what Cinemeta uses; an addon with other id schemes keeps plain names.
Cast is capped at 20 people.

**Issues fixed:** Cast avatars always showing the placeholder; TV shows with
episodes showing no cast.

## Post-Milestone-32 — Arc TV Colours

**Status:** Complete, not compiled (see Tests performed). First of three
commits for the Arc TV rebrand (colours, then name, then artwork).

**Context:** Ported from the web app (MangotvWebb 08bc73a "Recolour the UI to
the Arc TV logo palette"). The app's accent was amber with a
tangerine/coral gradient; the Arc TV logo is cyan, blue and violet.

**Changes:**
- `Color.kt` -- the brand set is now `ArcCyan` (#19E6FF), `ArcBlue` (#2F80FF)
  and `ArcViolet` (#9B5CFF), the same values the web uses. `ArcAccent` is the
  single accent role (what `MangoAmber` was). `ArcWarn` (amber) is for warning
  text only and `ErrorCoral` (red) for errors and destructive actions only, so
  those still read as a warning and an error. `ArcBrandGradient` runs
  cyan-blue-violet. `FocusGlow` follows the accent, `FocusBorder` is #8CF3FF
  and `ProgressFill` is the accent, as on the web. Neutral surfaces, the text
  colours, the watched-tick green and the azure/teal source-tier colours are
  unchanged.
- All users of the old names were renamed mechanically (`MangoAmber` to
  `ArcAccent`, `MangoCoral` to `ErrorCoral`, `MangoBrandGradient` to
  `ArcBrandGradient`, `mangoBrandGradient` to `arcBrandGradient`).
  Behaviour changes beyond the colour itself: the update banner's error line is
  now `ArcWarn` rather than the accent so it still reads as a warning, 4K
  source badges take the accent as on the web, the Genres card accents are
  cyan/blue/violet/azure/teal, and Material's `secondary`/`tertiary` are
  violet/blue.
- `AddonPairingServer.kt` -- the phone page's button gradient is
  cyan-blue-violet to match. Comments that said "amber" were updated.

**Tests performed:** Same sandbox limitation as every recent milestone (no
Android SDK): a search confirming no reference to a removed name or an old
orange hex value remains outside `Color.kt`, brace/paren balance on every
touched file, and a manual re-read. The change is names and colour values only,
so the GitHub Actions compile is what proves the renames are complete.
**Not performed:** an on-device look -- check text on the gradient buttons is
legible, the focus highlight is visible against posters, and no orange is left.

**Issues discovered:** The boot video (`BootVideoScreen`) is an asset, not code;
if it has orange or the old logo baked in it still shows the old look.

**Issues fixed:** none beyond the colour change itself.

## Post-Milestone-33 — Mango TV Becomes Arc TV (Name)

**Status:** Complete, not compiled (see Tests performed). Second of three
commits for the Arc TV rebrand.

**Context:** Ported from the web app (MangotvWebb bc1a55c, 53757a8: "Rebrand
visible text from Mango TV to Arc TV"). The web changed visible text only and
left identifiers, storage keys and environment variables alone; this does the
same.

**Changes:**
- `strings.xml` -- `app_name` is "Arc TV", so the launcher label, the Fire TV
  home tile caption and the system's app list show it.
- User-visible strings: the empty-state and Add Addon hints, the Account row's
  description in Settings, the "Sync existing ... data to your account?" prompt
  on both sign-in screens, the update banner's install-permission text, and the
  phone page the QR add-addon flow serves (title, heading and button).
- `README.md` and `RELEASE_NOTES.md` -- titled Arc TV, with a note that code
  names are unchanged.

**Deliberately not changed:** the package name `com.mangotv.app` (changing it
would make Android treat the next build as a different app, so installed copies
could not update in place and their saved data and sign-in would be lost);
class, theme and resource names such as `MangoTvApplication` and
`Theme.MangoTV`; the GitHub repository name in `UpdateRepository.kt` (the app
finds updates by it); the APK/release asset names; the Gradle project name.
Internal comments still say Mango. Fully renaming any of these is a separate,
larger change.

**Tests performed:** A search of every quoted string and XML resource for
"Mango"; what remains is identifiers and the repository name listed above. A
manual re-read of each edited string. **Not performed:** an on-device check of
the launcher label and each screen.

**Issues discovered:** The in-app wordmark is still the old "MANGO TV" text and
the launcher icon and banner are still the mango artwork; both change in the
next commit.

**Issues fixed:** none beyond the rename itself.

## Post-Milestone-34 — Arc TV Artwork And Logo

**Status:** Complete, not compiled (see Tests performed). Last of three commits
for the Arc TV rebrand.

**Context:** Artwork supplied for this change (ArcTV Fire TV / Android assets),
matching the logo the web app already uses (MangotvWebb 590b5d8, 6c51e99,
6c818e6). The app still showed the mango launcher icon and TV banner, and drew
its in-app logo as the text "MANGO TV" in a gradient, not from an image.

**Changes:**
- Replaced `drawable-xhdpi/banner.png` (640x360, the Fire TV home tile; black
  background, full logo and name) and `mipmap-xxxhdpi/ic_launcher*.png`
  (foreground 432x432 with the mark inside the adaptive-icon safe area, solid
  black background, and the 192x192 legacy square and round icons). The
  adaptive-icon XML and manifest already point at these files, so they needed no
  change.
- Added `drawable-nodpi/logo_arctv.png` (2232x676, transparent, white lettering,
  about 3.3:1) and removed the old `drawable-xhdpi/logo_mango.png`, which nothing
  in the code referenced.
- `MangoLogo.kt` became `ArcLogo.kt`: it draws that image instead of two text
  runs. Only the height is set, so the wide logo is never stretched to the old
  tall proportions; the height is the old `fontSize` times 1.3, so all four call
  sites (top nav, both sign-in screens, the player's top bar) keep their size
  parameters and the wordmark lands at about the height the old text had.
- `README.md` -- component list updated.

**Tests performed:** Opened the supplied files and checked their pixel sizes
against the spec (all six match), confirmed no remaining reference to the
removed drawable or the old composable, and a manual re-read. The artwork was
supplied already sized to the Fire TV requirements. **Not performed:** a Gradle
resource build or any on-device look. On a Fire TV, check: the home-screen tile
shows the banner without cropping the name, the app-list icon is not cut off,
the logo fits the top bar without moving the nav items, and it is not too small
or large on the sign-in screens and in the player.

**Issues discovered:** The boot video (`BootVideoScreen`) is a video asset, so
if it has the old logo or colours baked in it will still show them until the
video is replaced.

**Issues fixed:** none beyond the artwork itself.

## Post-Milestone-35 — Debrid Cached Badges And What Each Addon Answered

**Status:** Complete, not compiled (see Tests performed). Last phase of the web
parity port.

**Context:** Ported from the web app (MangotvWebb ee990c9 "Show whether debrid
sources are cached; rank and explain the ones that aren't", and 7164349 "Show
what each addon answered on Select a Source"). Two gaps: a Torrentio-style source
that the debrid service hasn't stored yet (`[RD download]`) looked identical to a
ready one (`[RD+]`) but made the player sit for minutes, and every failure on
Select a Source was swallowed (`getStreams` turned any error into an empty list),
so "an addon timed out", "no addons provide streams" and "nothing for this title"
all read as the same "No sources found".

**Changes:**
- Debrid state: `Stream.debrid` (`DebridState(service, cached)`), parsed from the
  leading tag of the stream name by `parseDebridTag()` in `StremioMapper.kt`
  (`[RD+]` is cached, `[RD download]` is not). `DEBRID_NAMES` turns the code into
  the service's name (RD is Real-Debrid and so on); an unknown code is shown as is.
- `SourceRow.kt` -- a line under each debrid source: "Cached on Real-Debrid"
  (teal, bolt) or "Not cached on Real-Debrid -- may take minutes" (amber,
  hourglass). Sources that aren't debrid links show nothing.
- `SourceOrdering.kt` -- the "Quality" order and the "Recommended" pick now put
  sources that start at once ahead of uncached debrid ones, then resolution, then
  seeders, so a ready 720p beats a 4K that makes you wait. Seeders and Size sorts
  are untouched. `recommendedStreamId()` moved here from the view model so the
  two share one comparator. (The web ranks cache state below its device-playability
  level; the Firestick has no such level, so cache state comes first.)
- Per-addon answers: `StreamLookup` (Ok, None, Unsupported, Failed) and
  `StreamReport` in `data/model/StreamReport.kt`; `CatalogProvider.getStreamReport()`
  (default wraps `getStreams`) overridden by `StremioAddonProvider`, which skips an
  addon whose manifest lists resources without "stream" (Cinemeta), treats a 404 as
  "no streams for this title", and otherwise records why it failed.
  `AddonHttpException` (still an `IllegalStateException`, as the old bare `check`
  was) carries the status; `describeAddonError()` turns it into a short reason that
  never includes the address, which can hold an account key.
- `SourcesViewModel.kt` -- `Loaded.addons` lists every addon with its answer, filled
  in as each one replies (and all at once on the resume path).
- `SourcesScreen.kt` / `SourcesHints.kt` -- the empty state now names the cause,
  lists each addon's answer (first five), and offers Try Again when something
  failed; if sources were found but some addons failed, a one-line note says the
  list may be incomplete.
- Tests: `DebridAndErrorsTest`, `ManifestOffersStreamsTest`, `SourcesHintsTest`, and
  new cases in `SourceOrderingTest`.
- `RELEASE_NOTES.md` -- two user-facing lines under Unreleased.

**Not ported (web-only or deferred):** the "can this device play it" badges and
device-capability panel (a browser concern; ExoPlayer plays far more), a
collapsible "Addon results" panel (a TV list is shown inline instead, to avoid a
new focus target), the "quality filter hides everything" message (the recommended
source always stays listed, so the list can't empty that way), and the web player's
"waiting on the debrid service" explanation for a stalled start.

**Tests performed:** Same sandbox limitation as every recent milestone (no Android
SDK): unit tests written, run on GitHub Actions afterwards; brace/paren balance
check on every touched Kotlin file; a manual re-read. The addon-classification
code in `StremioAddonProvider` is not unit tested, because the addon client is a
concrete OkHttp class with no seam to fake. **Not performed:** an on-device check
with a real debrid addon: confirm cached and uncached badges show, an uncached
source lists below ready ones and is not "Recommended", and with the network off or
an addon removed the empty state says the right thing and Try Again works.

**Issues discovered:** `AddonHttpException` is thrown for every non-2xx answer from
an addon, not just streams, so manifest, catalog and meta failures now carry a
status too; none of those call sites read it, so nothing changes for them.

**Issues fixed:** Uncached debrid sources looking identical to ready ones; every
Select a Source failure reading as "No sources found".

## Post-Milestone-36 — Boot Video Removed

**Status:** Complete, not compiled (see Tests performed).

**Context:** User request, matching the web app, which dropped its boot video
(MangotvWebb 71c7ce6). The cold-boot screen played `assets/newboot1.mp4` over the
real nav graph and held the whole app, with every key swallowed, until both the
video and Home's first batch of live rows had finished (bounded by a 10 second
timeout), preloading six card images meanwhile.

**Changes:**
- Deleted `BootVideoScreen.kt` and `assets/newboot1.mp4`.
- `MangoNavHost.kt` -- removed the overlay, the `isAppReady`/`dataReady` flag, the
  key-swallowing modifier on the root `Box` and the comments that explained them.
  `HomeViewModel` stays scoped to the Activity, as before, so Home still keeps its
  rows across tab switches.
- `HomeViewModel.kt` -- removed `liveDataReady`, which only the boot screen read.
- Comments in `PlayerSurface.kt` and `SoundPreferencesRepository.kt` that mentioned
  the boot video were updated.

**Behaviour change to know about:** nothing now covers the very start. The app
opens on the dark window background, the auth gate redirects to sign-in or Home as
soon as its local check resolves, and Home shows its own loading skeleton while rows
arrive, instead of staying hidden until the first batch was ready. The first six
poster images are no longer preloaded, so they may pop in as they download. If the
redirect shows a visible flash on a real device, a plain static cover (no video) is
the fix to reach for.

**Tests performed:** A search confirming nothing still references the deleted screen,
the asset or `liveDataReady`, brace/paren balance on the two edited Kotlin files, and
a manual re-read. **Not performed:** a Gradle build or a cold start on a device.

**Issues discovered:** none.

**Issues fixed:** none beyond the removal.

## Post-Milestone-37 — "All genres" Drop-Down On Movies And TV Shows, And A Shared Drop-Down

**Status:** Complete, not compiled (see Tests performed).

**Context:** User request, ported from the web app (MangotvWebb e6db839 "genre
drop-down on Movies and TV Shows"; the My List sort drop-down, bc71264, uses the
same component). Movies and TV Shows could only be reordered (Featured / Highest
Rated / Newest); there was no way to look at one genre.

**Changes:**
- `DropdownPicker.kt` (new) -- a pill showing a label and a chevron that opens a
  list of options under it, like the web's. OK on the pill opens it with focus on
  the chosen option, UP/DOWN move through the list, OK picks and closes, BACK closes
  without changing anything and returns focus to the pill. The list is a `Popup`
  window of its own, so opening it never disturbs the focus handling of the screen
  behind it, and it scrolls when it is long. The popup inherits the browse grids'
  `LocalBringIntoViewSpec = DisabledBringIntoViewSpec` (they switch off automatic
  scroll-to-focus so the page doesn't shake), which left the list stuck on its first
  rows while the remote moved focus below them; the list now restores the normal
  behaviour for itself and also scrolls explicitly to any option that isn't fully
  on screen when it gains focus.
- `RowsBrowseScreen.kt` -- `RowsBrowseContent` takes an optional `headerAction`
  (replacing the My List-only sort-pill parameters from Post-Milestone-28). It is
  drawn beside the screen title and handed its focus wiring (`BrowseHeaderFocus`):
  UP goes to the nav bar, DOWN to the filter or sort pills (or the grid). The nav
  bar's DOWN now lands on it, and the pills' UP comes back to it. If a genre has no
  titles, the title and drop-down stay on screen with the empty message, so another
  genre can be picked. Every other screen passes nothing and is unchanged.
- `GenreOptions.kt` (new) -- the genre list: exactly the genres Cinemeta's "top"
  catalogue lists, read from the bundled `cinemeta_manifest.json`, with years
  dropped (19 for Movies; TV Shows adds Reality-TV, Talk-Show and Game-Show), the
  same list the web uses. Also `emptyBrowseMessage()` ("No Sci-Fi movies found right
  now.").
- `CatalogProvider` / `StremioAddonProvider` -- `getSectionsByType` and
  `getMoreItemsByType` take an optional `genre`. With one, only that type's
  catalogues that list the genre are asked, so Movies never gets series mixed in,
  and an addon that doesn't list it answers with nothing without a request.
- `TypeBrowseViewModel.kt` -- holds the chosen genre and `selectGenre()`. Choosing
  one keeps the current grid on screen until the new one arrives (so the drop-down
  never loses focus), pages with the same genre, and drops an answer that arrives
  after the genre changed again. A chosen genre keeps the providers' popularity
  order; "All genres" keeps the existing shuffle.
- `GenreOptionsTest.kt` -- reads the real bundled manifest: 19 and 22 genres, no
  years, TV equals Movies plus three, and the empty-message text.
- `RELEASE_NOTES.md` -- user-facing line under Unreleased.

**Differences from the web:** the web keeps the genre in the page address so Back
returns to it; here the choice lives in the screen's view model, which survives
leaving and coming back to the tab. The web has a Blocked Genres setting that hides
genres from this list; the Firestick has none. The drop-down is a single scrolling
column rather than two columns, to suit a D-pad.

**Tests performed:** Same sandbox limitation as every recent milestone (no Android
SDK): the genre-list and message tests run on GitHub Actions; brace/paren balance
on every touched Kotlin file; a manual re-read. **Not performed:** an on-device
check -- on a Fire TV: OK on "All genres" opens a list with the current choice
focused; UP/DOWN scroll it; OK picks a genre and the grid changes; BACK closes it
without changing anything and focus returns to the pill; nav bar DOWN lands on the
pill and UP from the pills comes back to it; a genre with no titles still shows the
drop-down. Same checks for My List's "Sort by" drop-down.

**Issues discovered:** The genre is held in memory only, so it resets to "All
genres" when the app restarts. Picking a genre in the list leaves the old grid up
for a moment on a slow connection before the new one replaces it.

**Issues fixed:** none beyond the new feature.

## Post-Milestone-38 — Update Pop-Up, And Release Notes The Remote Can Scroll

**Status:** Complete, not compiled (see Tests performed).

**Context:** User request. Two problems with the update flow. (1) The "What's new"
overlay showed the release notes in a `Text` with `verticalScroll`, but that is not
focusable and the only focusable thing on the overlay was the Close button, so a
remote could never move it: with 13 bullets in Unreleased, only the first screenful
(about 9 lines) was readable on a TV. (2) The update offer was a banner that pushed
the whole screen down, reached through an info button to a second overlay.

**Changes:**
- `UpdatePopup.kt` (new) -- one pop-up, styled like the old "What's new" overlay
  (dimmed screen, rounded card), that shows "Update available", the version and APK
  size, download progress (a progress bar and percentage), "Ready to install" or the
  error message, the release notes, and the Update / Install / Retry button plus
  "Not now". It replaces `UpdateBanner.kt` and the separate release-notes overlay.
- It is a real dialog window, so the remote stays inside it and BACK means "Not now".
  While a download is running BACK is ignored and "Not now" is hidden, as the old
  banner hid its close button then.
- `ScrollableNotes` (in `UpdatePopup.kt`) -- the notes sit in a focusable box. UP from
  the buttons selects it (it gets the focus border); DOWN and UP then scroll it, and
  once it is at its end DOWN (or at its start UP) is left alone so focus moves on to
  the buttons as normal. A thin scroll bar shows how far through you are, and a hint
  line says the notes can be scrolled when they don't fit.
- `UpdatePromptHost.kt` (was `UpdateBannerHost.kt`) -- shows the pop-up over the app
  instead of a bar above it. It is still hidden while the video player is active and
  steps aside while the "allow installing updates" prompt is up. `MangoNavHost.kt`
  updated for the rename.
- `UpdateViewModel` is unchanged: the same once-per-launch check, the same
  "ignore this version" memory when dismissed, and the same download, install and
  permission flow.
- `RELEASE_NOTES.md` -- user-facing line under Unreleased.

**Behaviour to know about:** the pop-up appears over whatever screen you are on as soon
as the check finishes (a few seconds after launch), which is more noticeable than the
bar was. Dismissing it, with Not now or BACK, remembers that version so it does not
return until a newer one is released.

**Tests performed:** Same sandbox limitation as every recent milestone (no Android
SDK): brace/paren balance on the touched Kotlin files, a search for leftover references
to the removed banner and overlay (none), and a manual re-read. There is no unit test
for the scrolling: it is key handling and layout. **Not performed:** a Gradle compile
or an on-device check. The update check only runs in release builds
(`BuildConfig.DEBUG` skips it), so the CI debug APK will never show this pop-up; seeing
it needs a release build and a newer published release, or a temporary debug override.
On a Fire TV, check: it opens with Update focused; UP selects the notes (border
appears) and DOWN/UP scroll all 13 bullets; at the end DOWN moves to the buttons; Not
now and BACK close it; during a download the progress bar moves and BACK does nothing;
Install and the permission prompt still work.

**Issues discovered:** none beyond the above.

**Issues fixed:** Release notes beyond the first screenful being unreadable with a remote.

## Post-Milestone-39 — Home Hero: Trailer Button, Sharper Backdrops, Preloading

**Status:** Complete, not compiled (see Tests performed).

**Context:** Ported from the web app (MangotvWebb 8f0a884, 1bc2db2, 8d02693 "Trailer
button on the Home hero"; cb140e2 "largest hero background"; 060d440 "preload the Home
hero pictures"). The Firestick's hero had no trailer shortcut (only Detail did), asked
addons for whatever size they listed, and loaded each slide's picture only when its
turn came.

**Changes:**
- `HeroSection.kt` -- a "Trailer" button between Play and My List, looked up once per
  title as its slide comes round (`HomeViewModel.findTrailer`, the same server lookup
  Detail uses) and opened with the same `TrailerLauncher` hand-off to whichever app the
  person picks. It stays focusable but dimmed until a trailer is found; pressing it then
  shows a short message ("Looking for a trailer..." or "No trailer found for this title").
- `HeroImages.kt` (new) -- `sharpBackdrop()` asks Metahub (Cinemeta) for `large` instead
  of `small`/`medium` and TMDB for `original` instead of `w300`..`w1280`, and leaves any
  other address alone; `heroImages()` lists the hero's pictures in rotation order, each
  title's backdrop then its logo, once each. Same rules as the web.
- `HeroSection.kt` -- the Ken Burns backdrop requests the sharper address and falls back
  to the original one if it fails to load; every hero picture is fetched ahead through
  Coil as soon as the hero's titles are known (the cold-boot screen used to preload
  images; removing it left nothing doing this).
- `HomeScreen.kt` / `HomeViewModel.kt` -- plumbing for the trailer lookup.
- `HeroImagesTest.kt` -- the address rules and the preload order.
- `RELEASE_NOTES.md` -- user-facing line under Unreleased.

**Not ported:** "Home hero pictures are no longer cropped" (3317cc8) and "Detail hero
matches the Home hero" (1853db5) fix web-layout problems: the browser shows backdrops of
any shape in windows of any shape, while the TV is always 16:9 and its backdrops are too,
so there is nothing being cropped away to fix.

**Tests performed:** Same sandbox limitation as every recent milestone (no Android SDK):
unit tests for the address and preload rules run on GitHub Actions, brace/paren balance
on touched files, and a manual re-read. **Not performed:** an on-device check: confirm
the Trailer button sits between Play and the plus button, is dim at first and bright once
found, opens the trailer, and that D-pad LEFT/RIGHT still moves across all four buttons.

**Issues discovered:** none.

**Issues fixed:** none beyond the new behaviour.

## Post-Milestone-40 — Trailer Button Always Shown On Detail, Sources Poster And Default Sort

**Status:** Complete, not compiled (see Tests performed).

**Context:** Ported from the web app (MangotvWebb e6db839 "Trailer button always shown",
bfa7a0f "Sources: bigger poster ... default sort by size"). Detail's Trailer button only
appeared once the lookup had found a trailer, so the row of buttons shifted when it did.

**Changes:**
- `DetailHeroSection.kt` / `DetailScreen.kt` -- the Trailer button is drawn from the first
  frame and dimmed (still focusable) until a trailer is found (`trailerReady`); pressed
  early it shows "Looking for a trailer..." and after a lookup that found nothing it shows
  "No trailer found for this title". `DetailViewModel`'s `TrailerState` doc updated.
- `SourcesInfoPanel.kt` -- the poster is 120x180 (was 84x126).
- `SourcesScreen.kt` -- the list starts sorted by size, biggest first, as on the web.
  "Recommended" is unaffected (it still follows the Quality order, including ready debrid
  sources ahead of uncached ones) and always sits on top.
- `RELEASE_NOTES.md` -- two user-facing lines under Unreleased.

**Not ported:** "no play button on 'What are sources?'": the Firestick's equivalent
("How it works" in the footer) never had one.

**Tests performed:** Same sandbox limitation as every recent milestone (no Android SDK):
brace/paren balance on touched files and a manual re-read. There is no new logic to unit
test; this is layout and wiring. **Not performed:** an on-device check: Detail's Trailer
button is present and dim at first, brightens when found and opens the trailer; the Sources
info panel still fits its title, genres and description at the bigger poster size.

**Issues discovered:** With "Size" as the default, an uncached debrid file that is large
can sit just under "Recommended" ahead of smaller ready ones; the Quality sort ranks ready
sources first. The web behaves the same.

**Issues fixed:** none beyond the above.

## Post-Milestone-41 — Browse Without An Account

**Status:** Complete, not compiled (see Tests performed). The largest port in this run;
on-device testing of the sign-in round trip matters most here.

**Context:** User request, ported from the web app (MangotvWebb 637d1a0 "Let visitors
browse without an account; ask for one only on Play"). The Firestick opened on a Log In /
Sign Up screen on every launch without a session, so nothing could be seen before signing
in.

**Changes:**
- `AuthGateViewModel.kt` / `AuthGateScreen.kt` -- every launch goes to Home
  (`GateDestination.AuthStart` is gone). With a usable session nothing else changes (the
  token refresh and full sync still run). Without one, the person is a guest, and the
  bundled Cinemeta is put back first if no addon is installed.
- `GuestGate.kt` (new) -- `isGuest` (a stored session that has been read and is missing or
  can no longer be renewed; `SessionManager.loaded` was added so a null session can be told
  from "not read yet", and until it is read nobody counts as a guest, so a signed-in person
  is never bounced to sign-in during start-up) and `requireAccount { }`, which runs an action
  for a signed-in person and otherwise raises a sign-in request. Wired in `AppContainer`.
- `MangoNavHost.kt` -- `navigateTo()` sends a guest to the sign-in screens for Play (the
  source picker and the player), My List, Settings and the Sign In tab itself
  (`routeNeedsAccount()` in `MangoRoutes.kt`); the sign-in screens are pushed on top, and
  `finishSignIn()` pops back to where the guest was and carries on to what they asked for
  (going straight to it rather than through the guest check, which could still see the old
  state for a moment). Reached any other way (after signing out) the sign-in screens still
  start fresh at Home. Sign-in requests from saving a title are handled the same way.
- Saving needs an account: `requireAccount` wraps My List and Watched in `HomeViewModel`
  (hero +), `DetailViewModel` (title page buttons) and `CardActionsMenu` (long-press menu).
- `TopNavBar.kt` -- a guest sees "Sign In" where Settings would be (`navItemsForGuest`, same
  position), and it routes to the sign-in screens.
- `AuthStartScreen.kt` -- a "Browse without an account" button, shown only when the screen is
  the first thing on the stack (right after signing out); inside the app BACK does the job.
- `AddonRepository.ensureDefaultAddon()` -- restores the bundled Cinemeta when nothing is
  installed (signing out wipes the device's addons and the first-launch default only installs
  once). Signing in later replaces the list with the account's own, as it always has.
- Tests: `GuestGateTest`, `GuestRoutesTest`.
- `RELEASE_NOTES.md` -- user-facing line under Unreleased.

**What a guest gets:** everything that doesn't need the server: Home, Movies, TV Shows,
Genres, Search and title pages with the default addon. The trailer, release-date and cast
lookups need an account, so they quietly come back empty (dimmed Trailer button, plain
names) until signing in.

**Tests performed:** Same sandbox limitation as every recent milestone (no Android SDK):
unit tests for the guest rule and the route and nav-label rules run on GitHub Actions;
brace/paren balance on touched files; a manual re-read, including the ordering of the local
functions in `MangoNavHost` (Kotlin needs them declared before use). **Not performed:** an
on-device run of any of this. Check on a Fire TV: (1) a launch with no account opens Home with
Movies / TV Shows / Search working and the last tab reading "Sign In"; (2) pressing Play on a
title, opening My List, pressing the + on a title, or Sign In shows the sign-in screens; BACK
returns; (3) signing in by QR code or password lands back on that title and carries on to the
sources list; (4) signing out offers "Browse without an account" and that works; (5) a signed-in
launch is unchanged and never shows "Sign In".

**Issues discovered:** After signing in, the guest's browsing screens are rebuilt from the
account's own addon list, which may differ from the default Cinemeta; that is the existing
sync behaviour, not something this adds. Process death while on the sign-in screens forgets
where the guest was heading (the return target is held in memory only), so sign-in then starts
fresh at Home.

**Issues fixed:** none beyond the new behaviour.

## Post-Milestone-42 — Arc TV Plus Tab (Hidden Until Launch)

**Status:** Complete, not compiled (see Tests performed). No release-notes line: the tab is
hidden in release builds, so nothing user-visible ships.

**Context:** User request, ported from the web app (MangotvWebb fbcd56b, 4cdd012, fa77604
"ArcTV Plus tab"). The web shows the tab only to a private preview (the "Picked for you"
commit later hid it for everyone) because Plus is not on sale yet.

**Changes:**
- `PlusPlans.kt` (new) -- everything the tab shows, in one place, as on the web: the three
  plans (Monthly, Yearly, Lifetime) with `price` and `checkoutUrl` to fill in at launch
  (a blank checkout page reads "Opens soon", a null price "Price announced soon"), four
  "coming soon" perks, and the two notes (what stays free; proceeds go back into the app).
  The perks are the web's with Blocked Genres and relay-allowance wording swapped for what
  exists on the Firestick. `PLUS_TAB_VISIBLE` is `BuildConfig.DEBUG`: the tab appears in debug
  builds (such as the CI APK used for testing) and not in release builds. Showing it to
  everyone at launch is changing that one line.
- `PlusSettingsScreen.kt` (new) -- the pane: a "Free plan" badge, the notes, "What Plus adds"
  (focusable perk rows with a "Coming soon" tag), "How to subscribe", and three plan cards.
  Plain text can't be focused, so the perk rows and plan cards are focusable, which is what
  lets the remote move down the whole tab. A plan with a checkout page opens it in whichever
  app the person picks (nothing is paid for on the TV); without one it shows "Plus isn't on
  sale yet".
- `SettingsScreen.kt` -- an "Arc TV Plus" category, listed only while `PLUS_TAB_VISIBLE`. With six
  categories the sidebar no longer fit the height under the nav bar on a TV and the last row was
  squeezed (reported after the first on-device look), so the sidebar now scrolls with the remote
  and its rows are tighter (10dp vertical padding and 6dp gaps, down from 14dp and 10dp), with a
  little padding inside the scroll area so a focused row's scale-up isn't clipped.
- `PlusPlansTest.kt` -- the plan list, the on-sale rule and that every perk and plan is filled in.

**Not ported:** the web's per-account "Plus status" (there is none yet), and a checkout flow:
there is no backend for subscriptions.

**Tests performed:** Same sandbox limitation as every recent milestone (no Android SDK): unit
tests run on GitHub Actions; brace/paren balance on touched files; a manual re-read.
**Not performed:** an on-device look. In a debug build: Settings lists "Arc TV Plus" last; RIGHT
from it reaches the first perk, DOWN steps through the perks and the plan cards and scrolls the
tab, LEFT returns to the sidebar, and pressing a plan says it isn't on sale. A release build must
not show the tab.

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-43 — Hero Slide And Edge Shading, TV Show Detail Spacing

**Status:** Complete, not compiled (see Tests performed). The Detail change is a blind layout
tweak and needs an on-device look.

**Context:** User request (the "smaller web updates" left from the parity list), ported from
MangotvWebb 3c512ff (hero edge shading), a8dd936 (hero slide transition) and 11a20b6 (TV show
Detail spacing).

**Changes:**
- `HeroSection.kt` -- edge shading: a second horizontal gradient dark at the very edges (88%,
  55% at 4% of the width, clear by 10%, mirrored on the right), on top of the existing
  left-to-right assist. The same numbers as the web.
- `HeroSection.kt` -- slide transition: the backdrop (with its Ken Burns zoom) and the title,
  details and description now slide in from the right while the old ones slide out to the left,
  650 ms, each travelling the full screen width so they cross together (`MangoMotion.HeroSlideMillis`
  replaces the 900 ms crossfade constant). Both are keyed by the title's id, so a watched-flag
  refresh that hands the hero an equal copy of the same title doesn't replay the slide. The
  Play / Trailer / My List / Info buttons are deliberately not part of the slide: they stay put,
  so the remote's focus is undisturbed by the rotation every nine seconds.
- `HeroSection.kt` -- page dots: one small dot per hero title at the bottom right, the current
  one a longer, brighter pill (24 x 8 dp against 8 dp circles at 40% white) whose width animates
  as the hero moves on, as on the web. They only show where you are: unlike the web's clickable
  dots they are not focusable, so the remote's movement between the buttons and the rows below
  is unchanged.
- `DetailHeroSection.kt` -- TV show pages (the non-compact layout): the hero's minimum height is
  60% of the screen (was 82%) and its bottom padding 24 dp (was 56 dp), so the seasons start
  right below the Play row, and the rating badge is centred on the Play row's buttons (padded up
  half a button and slid down half its own height, so its own height need not be known). Movie
  pages are unchanged.
- `RELEASE_NOTES.md` -- two user-facing lines under Unreleased.

**Not ported:** making the dots clickable (a mouse control; on a TV they only show position).

**Tests performed:** Same sandbox limitation as every recent milestone (no Android SDK): brace/paren
balance on touched files and a manual re-read. Animation and layout can't be unit tested.
**Not performed:** an on-device look. Check on a Fire TV: Home's hero slides smoothly with picture
and text together and the Play row doesn't flicker or lose focus as it rotates; the edge shading
looks right; on a TV show page the seasons are visible without scrolling much, the title block
still fits above the Play row, and the rating is level with the buttons. The 60% height is a
starting point; it is one number to adjust.

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-44 — Faster First Boot

**Status:** Complete, not compiled or timed on a device (see Tests performed).

**Context:** User report: the app is very slow for the first 5-10 seconds after launching.

**Changes:**
- `StremioAddonProvider.getHomeSections` -- the base row is now its own first batch and the genre
  rows follow in batches of 8 (was 4), so the first rows no longer wait on the slowest genre
  request and the last row is reached in about half as many sequential waves. The hero pool is now
  drawn from the base row, which is the first thing to arrive, rather than from the first four rows.
- `MangoTvApplication.warmUp` -- loads the UI sounds (`SoundPool`) and reads Home's cached rows on a
  background thread at launch, so the first frame no longer waits on them.
- `app/src/main/baseline-prof.txt` plus the `profileinstaller` dependency -- a baseline profile for
  the app's own code (wildcard rules), so release builds start precompiled rather than interpreted.

**Not changed:** the debug APKs the CI builds for sideloading do not use baseline profiles and run
unoptimised Compose, so they will always feel slower than a release build on a Fire TV Stick.

**Tests performed:** None runnable here; relies on the CI build. Needs a timed launch on a Fire TV
(debug vs release) to confirm the improvement.

## Post-Milestone-45 — Audio Decoder Fallback

**Status:** Complete, not compiled or tried on a device (see Tests performed).

**Context:** User report: a source fails on Fire TV with `MediaCodecAudioRenderer error, ... audio/mp4a-latm, mp4a.40.1 ... format_supported=YES`. `mp4a.40.1` is AAC Main profile, which a hardware decoder can claim to support and then fail on.

**Changes:**
- `PlayerEngine.buildExoPlayer` -- uses a `DefaultRenderersFactory` with decoder fallback on, so a decoder that fails to start is replaced by the next one the device offers (usually software).
- `PlayerListenerBridge` / `describePlaybackError` -- the error screen now appends the underlying cause and the ExoPlayer error code name.
- `PlayerListenerBridge.switchToOtherAudioTrack` -- the first on-device failure showed the decoder was already the software one
  (`c2.android.aac.decoder`, `ERROR_CODE_DECODING_FAILED`), so fallback alone did not help. On an audio decode/track failure the
  player now overrides the selection to the next supported audio track in the file (each failed track is remembered, so it
  cannot loop) and re-prepares from the same position. Shows the error only when no other audio track is left.

**Limits:** a file with only one audio track, all of it undecodable, still fails. The real fix for AAC "Main" or similar would be an FFmpeg audio decoder, but the Jellyfin build of it has no release matching Media3 1.4.1, so that needs a Media3 upgrade first.

**Tests performed:** None runnable here; relies on the CI build and the same source on a Fire TV.

## Post-Milestone-46 — Blocked Genres (synced to the account)

**Status:** Complete, not compiled or tried on a device (see Tests performed). The backend half is tested.

**Context:** User request: port the web app's Blocked Genres, stored on the account so it syncs across devices.

**Backend (`server/`):** migration `0015` adds `user_settings.blocked_genres` (jsonb, default `[]`); `PUT/GET /user/settings` carry `blockedGenres`, optional on `PUT` so an older client leaves the stored list alone; same last-write-wins as the rest of the row. `settings.test.ts` extended (round trip, omitted list preserved, stale push ignored, validation, per-account isolation).

**App:**
- `BlockedGenresRepository` (DataStore + a StateFlow) with `onLocalChange`, hooked by `SettingsSyncRepository`, which now sends the list on every settings push and applies it on pull (a backend without the field never wipes the local list). Cleared on account switch; counts as local data for the first-login migration choice.
- `BlockedGenres.kt` -- the pure matching rules (trim / lower-case, a title with no genres is never hidden), unit-tested in `BlockedGenresTest`.
- Applied in `HomeViewModel` (rows and so the hero), `TypeBrowseViewModel` (grid and genre drop-down), `SearchViewModel`, `GenresViewModel`, `GenreResultsViewModel` and `DetailViewModel.loadSimilar`; blocking or unblocking re-filters what is already loaded without a re-fetch.
- Settings > Blocked Genres (`BlockedGenresScreen`, `BlockedGenresViewModel`): a toggle row per genre the addons offer (a blocked one an addon no longer lists stays visible so it can be unblocked) and a Clear all button.

**Not changed:** the web app keeps its list in the browser; it would need a small change there to read and write `blockedGenres` on the account.

**Tests performed:** server `vitest` (all passing, locally against Postgres) and schema verification. The Kotlin has not been compiled here; it relies on the CI build.

## Post-Milestone-47 — Picked For You (the web recommendation algorithm) And Like / Not For Me Sync

**Status:** Complete, not compiled or tried on a device (see Tests performed). The backend half is tested.

**Context:** User request: implement the web app's "Picked for you" algorithm fully on the Firestick, with Like / Not for me kept on the account.

**Backend (`server/`):** migration `0016` adds `movie_feedback` (per user, profile, addon, movie; soft-deleted like the watchlist); `GET / POST / DELETE /user/feedback` with last-write-wins on the client's timestamp. The route and wire shape match what the web app already calls, so the web's feedback sync works against this backend unchanged. `tests/feedback.test.ts` covers auth, round trip, newer / older writes, clear, re-set after clear, 204 for a never-existing slot, profile and account isolation, validation.

**Algorithm (`data/recommend/`)**, a line-for-line port of the web's `domain/recommend`: `RecommendConfig` (every number, same values), `Signals` (strongest signal per movie: like 5, Not for me -5, finished 2, saved 1), `Features`, `Preferences` (a movie's weight split equally over its genres / directors / cast), `Score` (weighted cosine, 0.6 / 0.25 / 0.15, renormalised when a category is missing), `Explain` (the movie that contributed most, or "More from directors you enjoy"), `Diversity` (no movie explains more than 3 picks), `RecommendEngine` (shortlist from catalogue genres, round-robin over the profile's own movies, detail lookups bounded to 40 + 60, a candidate that is itself one of the profile's movies is scored without its own signal, popular fallback under 3 interactions). `FeatureCache` keeps looked-up features for 30 days (800 entries). `RecommendTest` ports the web's test file case for case.

**App:** `FeedbackRepository` (local + sync, outbox for offline pushes, last-write-wins pull like the web store), wired into `SyncManager` (pull, retry) and sign-out. `HomeViewModel` recomputes the row (debounced, only when the pool, signals or exclusions change) and places it after Continue Watching; Not for me hides a title immediately. `ContentCard` shows the reason in place of the year. Like / Not for me are in the long-press menu and the Detail page's three-dot group, for movies.

**Gating:** ArcTV Plus is in early access. The Plus tab, the row, Like / Not for me and their sync are on for everyone (`PLUS_EARLY_ACCESS` in `PlusPlans.kt`, which `PLUS_TAB_VISIBLE` follows) and labelled as Plus features: the row titles end "· ArcTV Plus", and the Plus tab says "Early access" and lists "Picked for you" as included. They still need a signed-in account. The web app does the same (its `?plusPreview` flag is removed). When subscriptions launch, make the flag read the account's status.

**Tests performed:** server `vitest` (all passing, locally against Postgres). The Kotlin has not been compiled here; it relies on the CI build, including `RecommendTest`.

## Post-Milestone-48 — Update Pop-Up Shows All The Notes

**Status:** Complete, not compiled or tried on a device (see Tests performed).

**Context:** User request: the update pop-up must be able to show all the patch notes, and never tell people to go to GitHub.

**Changes:**
- `UpdateNotes.kt` -- `combineReleaseNotes` builds the pop-up text from every published release newer than the installed version up to the one on offer, newest first, each under "Version x" when there is more than one (drafts and pre-releases ignored). `plainNotes` turns the Markdown into plain text (dots for bullets, no `**` / backticks / link syntax) and drops lines that only point elsewhere ("Full Changelog", "see commit history", github.com links).
- `GitHubUpdateApiClient.listReleases` and `UpdateRepository.getLatestUpdate(installedVersion)` fetch the last 30 releases for that; if the list can't be read, the newest release's own notes are used.
- The pop-up's empty-notes text and the release workflow's fallback (which wrote "See commit history for changes in this release.") are now "Bug fixes and improvements."
- The notes box already scrolls with the remote and has no length limit, so nothing is cut off.

**Tests performed:** `UpdateNotesTest` (Markdown clean-up, pointer lines, one / several / ignored releases, fallback) -- not run here; relies on the CI build.

## Post-Milestone-49 — ArcTV Plus Paywall (Stripe)

**Status:** Complete, off by default. Backend tested (`server/tests/plus.test.ts`, 16 cases, plus the whole suite); the Kotlin has not been compiled here or tried on a device, so it relies on the CI build.

**Context:** User request: set up the paywall. Decisions: Stripe; Picked for you and Like / Not for me are the gated features; non-subscribers see no Plus features (the Plus tab stays, since that is where they subscribe); on the TV, pay by scanning a QR code with a phone.

**Backend (`server/`):**
- Migration `0017_user_plus`: one row per paying account (`plan`, `status`, `valid_until`, Stripe customer / subscription ids, `last_event_at`), written only by the webhook.
- `GET /user/plus` -> `{ active, plan, validUntil, paywall }`. `PLUS_PAYWALL` off (the default): everyone is active with plan `early_access`. On: only paying accounts. `computeEntitlement` is pure and tested.
- `POST /user/plus/checkout { plan }` creates a Stripe Checkout Session (subscription mode for monthly / yearly, payment mode for lifetime) with the account id as `client_reference_id`, and returns its URL. 503 when the paywall is off or Stripe isn't configured; 409 for someone who already has Lifetime.
- `POST /stripe/webhook`: mounted before the JSON parser, signature checked against the raw body (HMAC-SHA256, 5 minute tolerance, constant-time compare). `checkout.session.completed` switches Plus on (Lifetime only once `payment_status` is `paid`); `customer.subscription.updated` moves the paid period; `.deleted` ends it. Writes are keyed on the event's own time, so repeats and late deliveries can't undo a newer event; a Lifetime owner is never changed by a subscription event.
- `docs/PAYWALL.md` has the Stripe setup and the environment variables; `.env.example` lists them.

**App:**
- `PlusRepository` keeps the last status from `GET /user/plus` (pulled by `SyncManager` on launch / sign-in, cleared on account switch). Picked for you (`HomeViewModel`), the long-press menu and the Detail page's Like / Not for me read it instead of a build flag; `PLUS_TAB_VISIBLE` / `PLUS_EARLY_ACCESS` are gone.
- Settings > Arc TV Plus: "Early access" while the paywall is off; "Arc TV Plus" with plan and period when owned; "Free plan" plus plan cards otherwise. Choosing a plan shows the checkout URL as a QR code and asks every 4 seconds (up to 10 minutes) whether the payment went through, closing itself when it did.

**Switching it on:** see `docs/PAYWALL.md`. Until `PLUS_PAYWALL=on` is set on the host nothing changes for anyone.

## Post-Milestone-50 — Full-Screen Plus Checkout Page (Firestick)

**Context:** User request: the plan-then-QR step looked cramped inline; replace it with a proper page (reference: a "Finish payment on your phone" screen). Firestick only.

**Backend:** `POST /user/plus/checkout` now also returns `amountTotal` (smallest currency unit) and `currency` from the Stripe session, so the TV can show the real price; older apps ignore the extra fields.

**App:** new `PlusCheckoutPage` (full-screen `Dialog`): logo, three-step indicator (Choose plan / Pay on phone / Start watching), "YOUR PLAN" card (plan, price from Stripe, included perks, billing, due today, note, "Change plan") and a large QR with a mm:ss countdown and "Waiting for payment…"; a thank-you screen for 3 seconds when the payment lands, then it closes. Back or "Change plan" returns to the plans. `PlusSettingsViewModel` now ticks every second and checks the payment every 4th tick over the same 10-minute window. `PlusPrice.kt` holds the price/countdown/billing text helpers, unit-tested. If the backend hasn't been redeployed the price reads "Shown on your phone".

## Post-Milestone-50 refinement — Plus tab scrolling and instant checkout

The Arc TV Plus tab's top block (plan status) is now a focusable surface and the first stop for the remote, so Up from the perks scrolls back to it (plain text can't take focus, which stranded the list scrolled down). Choosing a plan opens the full-screen checkout page at once, with the plan card and a same-size blank QR placeholder until the link arrives; the inline "Getting your checkout ready…" text is gone. "Change plan" during that moment now cancels the pending request. Errors still show under the plans.

## Post-Milestone-50 refinement — Plus tab focus, jitter and order

Plan cards are now equal height (`IntrinsicSize.Min` row, `fillMaxHeight` cards): uneven heights made the taller card count as "below" its neighbours, so Down moved sideways. The tab's footer note is focusable so Down has a target and the tab scrolls to its end. The plan block no longer scales on focus, and the Settings category list has more vertical padding, to stop the scroll area nudging a scaled focused row back and forth (the slight shake). Arc TV Plus is now second in the Settings list, between Account and Addons.

## Post-Milestone-50 refinement — Plus tab: no selectable footer, invisible top focus

The footer note is plain text again (equal-height plan cards already stop Down jumping sideways, so it no longer needs to be a focus target). The plan summary at the top stays the first focus stop, which is what lets the remote scroll back up, but its focus border, scale and shadow are all off, so nothing is drawn when it is selected.

## Post-Milestone-50 refinement — Faster Home hero on first boot

**Cause:** on a cold start the hero was drawn at random from the cached rows, then drawn again from the live rows once the network answered, so its pictures (large backdrops and logos) were only requested after the live fetch and the slide changed under the viewer; all ~20 hero pictures were also requested at once, competing with the first slide and the poster rows.

**Change:** the hero for the *next* launch is drawn once per session from the live catalogue, saved in `HomeCacheRepository` (as the cached `hero`), and its pictures are downloaded in the background (`prefetchHeroImages`, same RGB_565 request config as the hero). The next cold boot paints that hero from the cache, keeps it when live data arrives (filtered through Blocked Genres), and `MangoTvApplication.warmUp` loads its first three pictures into Coil's memory cache before Home is composed. `HeroSection` requests its first four pictures at once and the rest after 2.5 s. With no cache (first install) behaviour is as before. Titles still differ each launch.

## Post-Milestone-51 — Profiles (backend)

**Status:** Backend complete and tested; **no app change** (the Firestick does not use profiles yet), and nothing visible changes for anyone until a client sends `X-ArcTV-Profile` or calls `/user/profiles`.

**Context:** User request: ArcTV Plus profiles, built on the web app first (repo `MangotvWebb`, `docs/PROFILES.md`) and "don't update the Firestick yet". Decisions: Plus only; everything separate per profile; at most 5 profiles per account in any adult / kids mix; PINs allowed. This is the backend half that the web app (and later the Firestick) needs.

**Changes (`server/`):**
- Migration `0018_profiles`: new `profiles` table (`id` `main` or `p_<hex>`, `name`, `avatar`, `kind`, argon2id `pin_hash`, `pin_failed_attempts` / `pin_locked_until`, `is_default`; database checks keep `main` the only default, always an adult profile) and a `profile_id text NOT NULL DEFAULT 'main'` on `user_settings` (primary key is now `(user_id, profile_id)`), `user_addons`, `watchlist_items`, `watch_history` and `continue_watching`, with their unique keys and "active" indexes widened to include it (`movie_feedback` already had it). Every existing row therefore belongs to `main`; the migration moves nothing. Library rows have no foreign key to `profiles` (`main` needs no row), so removing a profile deletes its rows from all six tables itself, in one transaction.
- `GET/POST /user/profiles`, `PUT/DELETE /user/profiles/:id`, `POST /user/profiles/:id/verify-pin` (`services/profileService.ts`, `routes/profiles.ts`). The account's own profile is created on first listing, named after the account. The limit of 5 is checked under a lock on the account's row, so simultaneous creates can't pass it. Create / change / remove need Plus (`getEntitlement`); listing and verifying do not, so nothing is hidden or deleted if Plus lapses. `verify-pin` is 204 / 403 (never 401, which the web server reads as "session over") / 429 + `Retry-After`; five wrong PINs in a row lock the profile for five minutes whatever address they come from, counted under a row lock so parallel guesses can't each get a free try, and a new PIN clears a lock. A per-address limit (30/min) sits on top. `HttpError` gained an optional `Retry-After`.
- `middleware/profile.ts` `resolveProfile`: reads `X-ArcTV-Profile`, checks the id belongs to the caller (404 otherwise) and, for any profile but `main`, that the account has Plus (403). Applied to every library route (settings, watchlist, watch-progress, history, continue-watching, addons, feedback); all their services take the profile id and filter / key on it. On `/user/feedback` the header wins over a `profileId` in the body or query, which still works without one (older clients).
- `scripts/verify-schema.ts` expects the new table.

**Tests performed:** `server/tests/profiles.test.ts` (27 cases, real Postgres): first-use default profile, create / change / remove, the limit of 5 including 7 simultaneous creates, validation, the PIN never leaving the server, Plus gating (and that a lapsed account keeps its data), PIN success / 403 / lockout / parallel guesses / reset / expiry, each of the six libraries kept apart by the header, a removed profile taking its library with it, other accounts' profiles being invisible, pre-profiles rows reading as `main`, and the database constraints. Whole suite: 220 passing (193 before). `npm run verify-schema`: 59 passed. The web repo's integration suite (real web server -> this backend, `MANGOTV_BACKEND_DIR=... scripts/run-backend-integration.sh`) passes, including its new `profiles` cases and all older ones, which run unchanged against the widened schema. The Kotlin was not touched or compiled.

**Not done (on purpose):** the Firestick app. When it adopts profiles it needs `X-ArcTV-Profile` on every `/user/*` call, a picker / manage / PIN screens, per-profile local caches and the kids rules; the list is in the web repo's `docs/PROFILES.md` and `docs/FIRESTICK_PARITY.md`.

**Deploy order:** run the migration, then deploy the backend, then deploy the web app. The web app treats a backend that answers 404 on `/user/profiles` as "no profiles", so the web app can also go first without harm.

## Post-Milestone-52 — Profiles (Firestick app)

**Status:** Written, **not compiled or run here** (see Tests performed); built by CI on this branch. Needs the backend from Post-Milestone-51 (merged) deployed: migration `0018`, then the server.

**Context:** User request: profiles on the Firestick, matching the web app (MangotvWebb `docs/PROFILES.md`). Plus only; up to 5 per account in any adult / kids mix; a separate library per profile; optional 4-digit PIN.

**Changes (`app/`):**
- `data/profile/`: `Profiles.kt` (the `Profile` model, the 12 avatar ids shared with the web app, `KIDS_BLOCKED_GENRES`, `needsProfilePicker`, `visibleProfiles`, `isValidPin`, `PinChange`), `ActiveProfile` (process-wide active profile id + a `kids` flow) and `ProfileRepository` (the profile list and active id kept per account in DataStore; `restoreFromDisk` at launch, `pullFromServer(plus)` from `SyncManager.syncAll`, create / update / remove / `verifyPin` against the backend; without Plus only the account's own profile is usable and a device left on another goes back to it; a backend answering 404 on the list means "no profiles" and the app behaves as before).
- `AccountApiHttpClient` gets an interceptor that adds `X-ArcTV-Profile` to every `/user/*` request except the account-level ones (`/user/me`, `/user/plus`, `/user/profiles…`), and none at all for the account's own profile, so an older backend and every existing account are untouched (`profileHeaderValue`, unit-tested).
- `ProfileSwitcher` (new): a profile switch flushes what is queued (5 s), forgets every local cache and queue (the account-switch sweep without the sign-out, plus the cached Home rows, whose new `HomeCacheRepository.clear` it uses), records the new profile and pulls its library; a profile with no addons gets the default one (`AddonRepository.bootstrapDefaultForNewProfile`, pushed to the account). Caches are emptied before the new profile is recorded, so a kill half-way comes back on the old profile and re-pulls. The account's first-sync state is left alone; the watched-history catch-up is reset per profile. If the active profile vanishes underneath the device (removed elsewhere, Plus lapsed), `SyncManager.onActiveProfileLost` forgets the caches before the pull. Signing out also clears the profiles (`AccountSwitchCoordinator`).
- `FeedbackRepository` files Likes under the active profile instead of a fixed `main`.
- Kids: `BlockedGenresRepository.effectiveGenres` (own list + `KIDS_BLOCKED_GENRES` while a kids profile is active) is what Home, Movies, TV Shows, Genres, Search and "More like this" now hide; `genres` stays the profile's own list (what Settings shows and syncs). The nav bar drops Settings and `navigateTo` refuses Settings on a kids profile.
- UI (`ui/profiles/`): "Who's watching?" (D-pad tiles, the profile name as the last nav item, `profiles` route, shown at launch once Plus and more than one profile are known and none has been picked since the app started), a D-pad PIN pad, Manage profiles with an editor (name, picture, Adult / Kids, set / change / remove PIN entered twice, remove with a confirmation). Locked profiles ask for the PIN to open, and the current PIN to change or remove. Settings > Account says "Watching as ..." with a "Switch or manage profiles" button. Plus tab lists Profiles as included.
- The PIN is a household gate on a TV: the backend counts wrong tries per profile and locks guessing (429), but, unlike the web app (where the server keeps the active profile in a cookie), the TV talks to the backend directly, so the backend can't make every request depend on the PIN.

**Tests performed:** `ProfilesTest` (header rule for library vs account-level paths and a path prefix, the active profile and kids flag, the picker rule, Plus-less visibility, PIN shape, avatar ids, kids genres against `isBlockedBy`) and `PlusPlansTest` updated for the Profiles perk, **not run locally**: this sandbox has no Android SDK and no route to `dl.google.com`, so Gradle can't build here. The Kotlin was re-read and checked against the call sites it touches; compiling and running the unit tests is left to CI (`build-apk.yml`, which runs `testDebugUnitTest` then `assembleDebug` on this branch). Nothing was tried on a device.

**Issues discovered:** none yet (not run).

## Post-Milestone-53 — Profile picture in the top bar, and a reason when profiles don't load

**Context:** User report after 0.1.5: profiles were not visible on the TV, and profiles must be switched from the top bar like on the web (profile picture at the top right, pressing it opens "Who's watching?"), not from Settings.

**Changes (`app/`):**
- `TopNavBar`: the profile's picture (`ProfileNavButton`) is at the far right of the bar and opens the profile screen; the profile-name item at the end of the list is gone. The item list now fills the space between the logo and the picture. Shown only when the account has Plus and profiles loaded, as before.
- `ProfilesState.problem` (new): why the profile list isn't available (no Plus status, a 404 from an older service, another HTTP status, no connection, an unreadable answer). `SyncManager.syncAll` records "couldn't read whether this account has ArcTV Plus" when the Plus read fails. Settings > Account shows it as "Profiles: ..." in place of the "Watching as" block, so a missing profile list is explained on screen instead of silently hiding every profile control.

**Tests performed:** none new (UI and error text only); **not compiled or run locally** (no Android SDK here), CI (`build-apk.yml`) builds this branch. Not tried on a device.

**Issues discovered:** the cause of profiles not showing on the user's TV with 0.1.5 is not known yet; the on-screen reason is there to find it.

## Post-Milestone-55 — Profile name beside the picture in the top bar, smaller

**Context:** User request: show the profile's name next to its picture at the top right of the top bar (web and Firestick) and make the Firestick's smaller.

**Changes (`app/`):** `ProfileNavButton` is one focusable surface holding a 28 dp picture (6 dp corners) and the profile's name (`labelMedium`, one line, ellipsised at 120 dp), where it was a 42 dp picture alone. `ProfileAvatarTile` gets an optional `cornerRadius`.

**Tests performed:** none new (layout only); **not compiled or run locally** (no Android SDK here), CI (`build-apk.yml`) builds this branch. Not tried on a device.

## Post-Milestone-56 — "Picked for you": the web app's three recent changes (liked titles, genre split + rotation, Remove from Picked for you)

**Status:** Written; CI builds and tests it. Not run on a device here.

**Context:** User request: port the three "Picked for you" changes that were only on the web app (MangotvWebb PRs #4, #7-#10; recorded in its `docs/FIRESTICK_PARITY.md`) to the Firestick, value for value (`docs/RECOMMENDATIONS.md` in the web repo has the design).

**Changes (`app/`):**
- Liked titles are not offered: `excludedFromPicks` now excludes every title with feedback (Like or Not for me), as well as finished, Continue Watching and hand-removed ones; `pickedSection` drops a title the moment it is rated or removed.
- Genre split + rotation: new `Taste.kt` (`primaryGenre`, `tasteShares`) and `Rotation.kt` (`seededRandom`, a mulberry32 that gives the web app's numbers for the same seed, and `compose`: the 5 best picks stay, the other places are given out by Sainte-Lague in proportion to the profile's genre shares, each drawn with a seeded weighted draw from that genre's scored picks within 60% of its best, a pick shown last launch counting 0.15x). `recommend` shortlists a quota per taste genre (`SHORTLIST_GENRE_BUDGET` 36, at least 4), carries each pick's genre, composes before the diversity step, and takes `seed` / `previousShown` inputs; `CANDIDATE_DETAIL_FETCH_LIMIT` is 60 like the web. `HomeViewModel` uses one random seed per launch and passes the ids the last launch showed.
- Remove from Picked for you: new `PickedStateRepository` (per account and profile, follows both by itself; holds the hand-removed titles and the ids the last launch showed; cleared on sign-out), `Content.pickedForYou`, and a long-press menu item on Picked for you cards. Removing is not feedback: no taste signal, no sync, no score change.

**Tests performed:** `RotationTest` (new, ported from the web's `rotation.test.ts`: the genre split of a horror-heavy row, anchors kept, repeatability, most of the row swapped on the next launch, nothing at or below zero or far below its genre's best, running short, the PRNG against the web's own values for three seeds, taste shares, the engine on a mostly-horror profile, liked/removed titles excluded and dropped from the row). **Not run locally**: no Android SDK here. CI (`build-apk.yml`, `testDebugUnitTest` then `assembleDebug`) runs it on this branch. Not tried on a device.

## Post-Milestone-57 — Repository renamed to ArcTV-AndroidTV

**Context:** The product is now Arc TV and the app is a standard Android TV app (it declares the leanback launcher and no touchscreen), not only a Fire TV one, so the repository `MangoTV-Live-TV` was renamed `ArcTV-AndroidTV` on GitHub (the owner did the rename; GitHub redirects the old address).

**Changes:** `UpdateRepository.GITHUB_REPO` (the repository the in-app update check reads releases from) now names `ArcTV-AndroidTV`. Installed apps keep updating either way: until this ships they follow GitHub's redirect from the old name, which keeps working as long as no new repository takes the old name. Nothing else in this repository named the old repository. The Android package id (`com.mangotv.app`) is deliberately unchanged, because changing it would make Android treat the app as a different one and block updating existing TVs. The web repository was renamed `ArcTV-Web` at the same time (a code comment now points at it). Older entries in this file keep the old names (`MangoTV-Live-TV`, `MangotvWebb`), since those were the names at the time, and the applied migration `0018_profiles.sql` keeps its comment as written.

**Tests performed:** none new (one string constant); not compiled or run locally (no Android SDK here), CI builds this branch. The release update check was not exercised.

## Post-Milestone-58 — Fix the failing `RotationTest` on main (a wrong test, not wrong code)

**Cause:** CI on `main` failed after Post-Milestone-56 on one unit test I wrote, `aRefreshSwapsMostOfTheRowWhenToldWhatTheLastLaunchShowed`, because it expected a refresh to swap most of the row on a tiny profile (4 liked movies, 42 candidates). There the "one liked movie explains at most 3 picks" rule leaves almost no room to rotate; the web app's engine does the same on that data (it kept all 20 titles each time). Merged before CI had finished, at the owner's request.

**Change:** the test now uses a realistic profile (12 liked movies, 210 candidates), where the web engine keeps about 6 of 20 between launches, and asserts fewer than 10 are kept (and at least the 5 anchors). No app code changed.

**Tests performed:** the same scenario run through the web engine (about 6 kept per launch for 12 and for 20 liked movies). The Kotlin test itself is run by CI (`build-apk.yml`); not run locally (no Android SDK here).

## Post-Milestone-59 — Fix: sync cancelled before it pulled the library (introduced in 0.1.5)

**Status:** Fix written; CI builds and tests it. Not run on a device here.

**Cause:** Post-Milestone-52 put the profile / Plus step at the start of `SyncManager.syncAll`, in the *caller's* coroutine, before the work launched onto the manager's own scope. `syncAll`'s own kdoc explains why that matters: AuthGateViewModel, QrSignInViewModel and PasswordSignInViewModel call it and navigate away at once, which cancels their `viewModelScope`. A step running in that coroutine is cancelled mid-request and `syncAll` ends before it ever launches the pulls: settings, My List, Continue Watching, addons and feedback were never pulled, and `ProfileRepository` never became ready ("Profiles: still loading"). A device with a filled cache hid it; a fresh install / sign-in showed an empty My List.

**Change:** the profile / Plus step now runs inside the `scope.launch { ... }` that `syncAll` joins, before the parallel pulls, bounded by `PROFILE_STEP_TIMEOUT_MS` (12 s) so a slow answer can't hold the library back (a timeout is recorded as the profile problem shown in Settings > Account).

**Tests performed:** none new: `SyncManager` needs an Android `Context` and real repositories, and this failure is about coroutine cancellation at the caller. CI compiles it and runs the existing unit tests. Not tried on a device. (This is the change first made on `claude/fix-sync-cancel`, whose pull request #22 was closed unmerged; it is re-applied here on top of the current `main`.)


## Post-Milestone-60 — TV sign-in page (`/activate`) restyled to ArcTV

**Change:** `server/public/activate.html` / `activate.js` now use the ArcTV look (logo, cyan → blue → violet gradient, dark glow background, same as `plus-thanks.html`) instead of the old orange MangoTV page: "Sign in to your TV" heading, a "Fire TV · Waiting to connect" status card (turns "Connected" once the code is used), Sign In / Create Account switch, email and password fields with icons and a show-password button, "Sign in & connect TV", and a "New to ArcTV? Create an account" link. The form ids and the `/auth/qr/*` calls are unchanged. Not added from the reference mock: Continue with Google / Apple and Forgot password, because the backend has no such sign-in or reset routes. No app release needed (server page; goes live when Render deploys).

**Tests performed:** `node --check activate.js`; page rendered in headless Chromium at phone width (sign-in and create-account states) and checked by eye. The submit flow against a live backend was not run.

## Post-Milestone-61 — TV sign-in page: display name required when creating an account

**Change:** on `/activate`, the display name field is now required in Create Account mode (the browser blocks an empty submit; the page always sends it). Page only: the backend schema still treats `displayName` as optional so other clients are unaffected.

**Tests performed:** `node --check activate.js`. Not run against a live backend.

## Post-Milestone-62 — Fix: Server CI failed on the restyled sign-in page

**Cause:** `tests/qr-auth.test.ts` checked that `/activate` contains the word "MangoTV"; the restyled page says ArcTV. Test expectation only, no app or server code was wrong.

**Change:** the test now expects "ArcTV".

**Tests performed:** read the CI log: 219 of 220 passed, this was the only failure. The fixed test is run by Server CI.


## Post-Milestone-63 — README rewritten in a friendlier, more encouraging tone

**Status:** Done (docs only).

**Context:** The README read as a dry status report. Requested: make it more welcoming, in the style of Stremio Web's GitHub README.

**Changes:** `README.md` is centered under the Arc TV banner logo and a home-screen screenshot (`docs/images/screenshot-home.webp`) under the intro (banner copied to `docs/images/arctv-banner.png`; the in-app logo is white-on-transparent and would vanish on GitHub's light theme). It now opens with a one-line pitch, adds a "Features" list, a short "How it works" section and a "Contributing" note, and adds emoji section headings. The install section now leads with the Downloader code (2368012) for Firestick users, with the ADB steps kept below it. Project structure, build instructions and the doc links are unchanged. No release-notes bullet: the change isn't visible in the app.

**Tests performed:** manual re-read. No Gradle/Android build was possible or needed (docs only).

**Issues discovered:** none.

**Issues fixed:** none.


## Post-Milestone-64 — Bring the Firestick level with the web app (Genres, top bar, Search, Settings, Plus popup)

**Status:** Written and unit tests added; not built or run here (no Android SDK in this sandbox).

**Context:** Five web changes had not been made on the Firestick (`docs/FIRESTICK_PARITY.md` in `MikeC444/ArcTV-Web`). They are ported with the same look and rules, adapted for a TV remote.

**Changes:**
- **Genres removed.** The Genres tab, `GenresScreen`, `GenreResultsScreen` and their view models and routes are gone (the Movies / TV Shows genre drop-downs stay). `MangoNavItems` is now Home, Movies, TV Shows, Search, My List, Settings.
- **Top bar.** The links sit in a frosted pill centred between the logo and the profile chip (logo and chip in two equal-width side boxes); the open page is a filled pill with a small cyan-blue-violet underline; the focus ring stays but nothing scales on focus, so the ring is never clipped by the scrolling row; the profile chip is a pill with a round picture. Over Home / Detail the dark band behind the bar is gone (it is the page colour on the other screens). The Home hero's dark edge shading (left and right) is removed; the soft left-to-right shade behind the text stays. The logo is not focusable, so it never has an outline.
- **Search.** A rounded bar with an icon and a clear button; results appear as you type (250 ms pause, from 2 letters; Enter on the keyboard searches at once); every addon is asked at once (it was one after another) and each answer, and each catalog of an addon, shows as it arrives, with a 6 s cut-off per addon and a "Still checking other addons…" line (`CatalogProvider.search` takes an optional `onPartial`); results are a poster grid under Movies / TV Shows headings with counts; **Recent searches** (last 8, per account, `SearchHistoryRepository`, wiped on sign-out) with Clear, one press to search again and hold OK to remove one. The web's title-suggestions dropdown is not ported (on a TV the results already show as posters).
- **Settings.** A rounded side panel of grouped categories (You / Content / Playback & sound, Subtitles before Sounds as on the web) with an icon tile per row, a filled open row with a gradient bar and gradient icon; the open category's settings sit in a rounded card with an icon, title and subtitle header. The side panel has a fixed 230 dp width and compact rows (32 dp icon tiles) so all seven categories show without scrolling on a 540 dp tall screen; the big "Settings" title is left out (the nav bar already shows the open tab) and the margins are slim (`SettingsScaffold` takes optional `horizontalPadding` / `verticalPadding` / `titleGap` / `showTitle`), and the scaffold's body takes all the height under the bar (`weight(1f)`), so the card has the most height possible for the open category's settings. (A first attempt drew the whole body 1.2x bigger; that made the panes cramped, because the screen is only 540 dp tall, so it was dropped.)
- **Arc TV Plus popup** (`PlusPromoHost`, `PlusPromoRepository`). On Home, a few seconds after landing, once per launch, for a signed-in adult without Plus once the paywall is on (never in early access, on a kids profile, or for Plus owners). Take me there opens Settings on the Arc TV Plus tab (`PendingSettingsTab`) and counts as answered; Close (or BACK) hides it for 7 days; Don't show me again ends it for the account. It is a dialog window so the remote stays inside it. It is a small card (340 dp wide, about 60% of the screen height, one short line per benefit, compact buttons centred under them) so it doesn't cover the screen.

**Tests performed:** unit tests added for the recent-searches list (`SearchHistoryTest`), the search merge (`SearchMergeTest`) and the popup rules (`PlusPromoRulesTest`); `GuestRoutesTest` updated for the removed routes. None of it was compiled or run here: no Android SDK in this sandbox. A structural check (brace/paren balance, unused imports) was run over every changed file, and each change was re-read against the code it touches. CI builds it.

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-65 — Fix: UP from the first row of Movies / TV Shows skipped the sort bar and the genre drop-down

**Status:** Fix written; CI builds and tests it. Not run on a device here.

**Cause:** on the Movies and TV Shows grid, DOWN from the top bar walks drop-down ("All genres") -> bar ("Featured") -> first row, but UP from the first row was intercepted in `RowsBrowseGridContent` and sent straight to the top bar (`navFocusRequester`), skipping the two in between.

**Change:** UP from the first grid row now scrolls the list to the top and focuses the bar just above the grid (the selected filter chip, or "Featured"). That bar's existing UP goes on to the drop-down and then the top bar, so the way back is the way down. `navRegionFocused` is left as it was (false), since the bar and drop-down are part of the same list.

**Tests performed:** none new: this is remote-focus behaviour in Compose and the repo has no UI tests for it. Brace/paren balance checked and the change re-read against the focus wiring it relies on (the bar's `focusUp`, the header and chip requesters). Not tried on a device. CI builds it.

## Post-Milestone-66 — Fix: focus outline cut off on the Trailer button (Home hero, movie Detail)

**Status:** Fix written; CI builds and tests it. Not run on a device here.

**Cause:** the Trailer button is dimmed until a trailer is found, and it was dimmed by wrapping it in `Box(Modifier.alpha(0.45f))`. `Modifier.alpha` (for any value other than 1) draws the Box into a graphics layer that is *clipped* to the Box's own bounds, and the focused button scales up and draws its outline outside those bounds, so the outline looked cut out. With a trailer found the alpha was 1 (no layer), so it only showed while the button was dimmed.

**Change:** `MangoButton` gets a `dimmed` parameter that fades the button's own fill, icon and text (never the focus ring); `HeroSection` and `DetailHeroSection` use it and no longer wrap the button in an alpha Box.

**Tests performed:** none new (a draw-time clipping issue, no UI tests in this repo). Brace/paren balance checked and the change re-read. Not tried on a device. CI builds it.

## Post-Milestone-67 — Smoother Home hero slide on a Fire TV

**Status:** Change written; CI builds and tests it. Not run on a device here, so how much smoother it is has not been measured.

**Context:** the Home hero's slide between titles looked jittery on a Fire TV.

**Likely causes found in the code, and what changed (`HeroSection.kt`):**
- *The next picture was decoded at the moment the slide started.* The warm-up only downloaded the pictures (default request: full-size, 32-bit), but the slide shows them with a different request (screen-sized, 16-bit), so each slide change was a memory-cache miss and a full-screen decode, and the picture popped in late. The next two slides' pictures are now decoded ahead of time into Coil's memory cache with the very same request (`heroBackdropRequest`: same size and bitmap format, so the same cache key) the slide uses. Only two ahead, to keep the cache for the poster rows.
- *Both full-screen pictures were zooming while they slid.* The slow zoom ran forever (back and forth) on the incoming and outgoing picture. It now starts from 1x each time a slide settles, zooms to 1.06x over the slide's time on screen, and does not run during the slide; the outgoing picture keeps the zoom it had reached.
- *The slide curve.* A very fast start with a long tail (650 ms) moved the pictures a long way in the first frames, which reads as a jolt when frames drop. It is now a gentle ease-in-out over 750 ms.

**Tests performed:** none new (animation and image-cache behaviour, no UI tests in this repo). Brace/paren balance and unused imports checked; the changes re-read against the Compose APIs they use. Not tried on a device. CI builds it.

**Issues discovered:** none.

## Post-Milestone-68 — Update pop-up restyled as a small card (like the Plus pop-up)

**Status:** Change written; not built or run here (no Android SDK in this sandbox).

**Context:** the in-app "Update available" pop-up was 680 dp wide and almost the height of the screen; the Plus pop-up had just been made a small card.

**Changes (`UpdatePopup.kt`):** the card is now about 380 dp wide in the same style as the Plus pop-up (elevated background, soft blue / violet glows in the top corners, thin edge, round icon badge), the title and version are smaller, the release-notes box is shorter (120 dp, 11 sp text, scroll step halved to match) and the Update / Install / Retry and Not now buttons are the compact size, centred under the notes. Behaviour is unchanged (download progress, Install, Retry, Back = Not now, notes scroll with the remote).

**Tests performed:** none new (layout only). Brace/paren balance and unused/duplicate imports checked; the change re-read against the Compose APIs it uses. Not tried on a device.

## Post-Milestone-69 — Release notes now attach themselves to each release

**Status:** Workflow change written; not run here (it only runs when a release is cut).

**Cause:** v0.1.7 was released while its bullets were still under `## Unreleased`. The release workflow looked for a `## 0.1.7` section, found none and wrote "Bug fixes and improvements." as the release description, which is what the in-app update pop-up shows.

**Changes:**
- `release.yml` now takes the notes from `## <version>` if there is one, otherwise from `## Unreleased` (the normal case), and only falls back to "Bug fixes and improvements." if both are empty. A section holding only blank lines counts as empty.
- After publishing, the workflow files the shipped notes under `## <version>` on `main` and leaves a fresh empty `## Unreleased` above it, with a small bot commit. It only does this if `main`'s Unreleased still holds exactly what was published (otherwise it leaves the file alone), and a failure in that step (for example a protected `main`) does not fail the already-published release.
- `RELEASE_NOTES.md`: the 0.1.7 bullets are filed under `## 0.1.7` (the fix for that release's file), and the header now says releasing needs nothing done to the file.
- v0.1.7's GitHub release description was edited by hand to carry its real notes (the workflow can't re-run for an existing tag).

**Tests performed:** the awk / grep logic of the new steps was run locally against a copy of `RELEASE_NOTES.md` (extract from a version, fall back to Unreleased, fall back to the fixed line, and the rename with the identical-notes check). The workflow itself has not run.

## Post-Milestone-70 — Backend accepts the web app's new profile pictures

**Status:** Done; type-checked and the profile tests pass against a throwaway Postgres.

**Context:** the web app replaced its 12 colour-tile profile avatars with 16 illustrated pictures (fox, cat, dog, panda, frog, owl, ghost, robot, alien, astronaut, raccoon, penguin, octopus, dragon, retro-tv, lion). The backend only accepted the old 12 ids, so changing a profile picture on the web failed with "Invalid body: Invalid option: expected one of sunrise|ocean|…" (only fox and robot, which exist in both lists, worked).

**Changes (`schemas/profiles.ts`):** `AVATAR_IDS` is now the 16 new ids plus the 10 old ids that are not in the new set (sunrise, ocean, forest, violet, ember, mint, astro, monster, wave, bolt). The old ones stay valid so existing profiles and the Firestick app, which still draws the old set, keep working. No migration: the column is free text. The default profile is still created with `sunrise` (the web app draws it as the fox). New test: the illustrated ids and a legacy id are all accepted on create.

**Tests performed:** `tsc --noEmit` on the server; `tests/profiles.test.ts` against a throwaway local Postgres with all 18 migrations applied (28 passed, including the new one). The Android app was not touched or built.

**Issues discovered:** none beyond the cause above. The Firestick app does not know the new ids yet (it falls back to its first avatar), so a profile given one of the new pictures on the web shows as Sunrise on the TV until the app gets the same pictures.

**Issues fixed:** the web app's picture change error.

## Post-Milestone-71 — Cancel a Plus subscription (backend)

**Status:** Done; type-checked, linted-by-tsc, and the whole server suite passes (226 tests) against a throwaway Postgres. Needs to be deployed, with migration 0019, before the web app's new Cancel button works.

**Context:** the web app's Settings → Account needed a way for a monthly or yearly Plus subscriber to cancel. There was no cancel endpoint, and nothing recorded that a subscription was already set to end.

**Changes:**
- `POST /user/plus/cancel` (signed-in): tells Stripe `cancel_at_period_end=true` for the account's subscription and records it locally straight away, then answers with the entitlement. 409 for Lifetime, 404 with no active subscription, 503 while the paywall is off, 500 (no Stripe detail leaked) if Stripe fails, and a second cancel does not call Stripe again.
- `GET /user/plus` has a new `cancelAtPeriodEnd` boolean (true only for an active subscription that will not renew). Always false for Lifetime, early access and no Plus.
- Migration `0019`: `user_plus.cancel_at_period_end boolean NOT NULL DEFAULT false`. The Stripe webhook now keeps it in step (`cancel_at_period_end` or `cancel_at` on `customer.subscription.updated`), so cancelling or resuming in Stripe's own dashboard shows up too.
- `docs/PAYWALL.md` describes the endpoint.

**Tests performed:** new `POST /user/plus/cancel` tests (sign-in needed, nothing to cancel, paywall off, cancels at period end and is idempotent, follows Stripe's updates both ways, Lifetime refused, Stripe failure leaves the account unchanged). Whole server suite 226 passed. The Android app was not touched or built.

**Issues discovered:** none. The Firestick app has no cancel screen yet; Stripe's customer emails and dashboard still work for TV-only subscribers.

**Issues fixed:** none.

## Post-Milestone-72 — Developer panel data and app-version tracking

**Status:** Backend done and tested; the Kotlin change is written but not built or run here (no Android SDK in this sandbox).

**Context:** the developer wanted to see every account, its addons and Continue Watching, and which Fire TV app version each device is on, updating when someone updates.

**Changes:**
- Migration `0020`: `users.is_admin boolean NOT NULL DEFAULT false` (set by hand in the database; nothing in the API can set it) and an index on `devices.last_seen_at`.
- `requireAuth` now loads `is_admin` (`req.user.isAdmin`; `GET /user/me` returns `isAdmin`) and keeps `devices.app_version` / `last_seen_at` current from the `X-ArcTV-App-Version` header, written only when the version changed or the last write is over five minutes old.
- New read-only `/admin/*` routes for admins (everyone else gets 404): `/summary` (user counts, activity, plans, devices per app version), `/users` (search, paging and filters by plan, app version, has addons, has Continue Watching and last seen, with the total following the filter; each row has plan, devices, addon / Continue Watching counts) and `/users/:id` (profiles, devices, addons, Continue Watching, recent history). Addon addresses are reduced to host and debrid-service name; password, token and PIN hashes are never selected.
- Fire TV app: `AccountApiHttpClient` adds `X-ArcTV-App-Version: BuildConfig.VERSION_NAME` to every account request (one interceptor).
- `docs/ADMIN.md` describes the panel, how to make yourself an admin, and what it never shows.

**Tests performed:** new `tests/admin.test.ts` (admin-only access, search, every filter and the filtered total, secrets never returned, version recorded and updated straight away, junk header ignored, summary of versions); the whole server suite (235) passes against a throwaway Postgres; `tsc --noEmit`. The Kotlin interceptor edit was re-read only (no Gradle build here).

**Issues discovered:** versions only appear once a TV runs a build that sends the header; until then its devices show "unknown".

**Issues fixed:** none.

## Post-Milestone-73 — Catching up with the web app

**Status:** Written; the compile check is the branch's CI build (no Android SDK in this sandbox). Not tried on a TV.

**Context:** the web app had eight user-visible changes the Fire TV app lacked (docs/FIRESTICK_PARITY.md in ArcTV-Web). All are ported to behave the same way.

**Changes:**
- Player: a loading screen (backdrop, logo or name, "S1 E2 • title", spinner) until the first picture plays; a part-watched title carries on from its saved spot (a spot within 10 s of the end starts over; the "Pick up where you left off?" card was tried and removed again); a "Next episode" button for the last 60 s and after the end, plus the 5-second "Up next" countdown when Auto Play Next Episode is on (the setting existed but did nothing, and the bottom-row Next episode button was a no-op); Next episode goes to Sources with `?auto=true`, which takes the remembered or recommended source by itself and replaces the player; playback speed and "time left / total" are remembered on this device (`DevicePlayerPrefs`); the right-hand time is a pressable "−12:34" / total; Settings always has an Audio row (the track's name, or an explanation when there is one track or none). Volume is not remembered: on a TV it is the TV's own.
- Continue Watching: the first position is saved 4 s into playback, then every 15 s, on pause and when leaving; anything past 1 s counts (was 10 s); Home no longer hides a Continue Watching title because a catalogue row also holds it (`withoutShownTitles` removed).
- Cancel Plus: `PlusStatus.cancelAtPeriodEnd`, `PlusApiClient.cancelSubscription` (`POST /user/plus/cancel`), a "renews on / won't renew" row and a confirmation dialog (Keep Plus focused first) on Settings > Arc TV Plus, with the web app's wording for each failure.
- Debrid note under the Addons intro; the Trailer button is a pill (`MangoButton(pill = true)`); recent searches are kept per profile (the account's own profile keeps its old list); the 16 illustrated profile pictures replace the 12 colour tiles (old ids map to the nearest new one).

**Tests performed:** unit tests added for the next-episode rule, the offer and resume rules and the time text (`PlayerLogicTest`); the avatar test updated; the old Continue Watching filter tests removed with the function. The code was re-read; the build is the CI compile of this branch. Nothing was run on a TV.

**Issues discovered:** the Firestick's Next episode button and Auto Play setting were placeholders.

**Issues fixed:** the above.

## Post-Milestone-74 — Debug builds know the server address

**Status:** Written; the proof is the next run of this workflow on the branch. Not tried on a TV.

**Context:** a Fire TV app installed from the "Build debug APK" artifact said "unable to resolve host not-configured.invalid" on sign-in. `API_BASE_URL` is a repository secret that only the release workflow passed to Gradle, so every debug build used the placeholder address.

**Changes:** `build-apk.yml` passes `API_BASE_URL: ${{ secrets.API_BASE_URL }}` to the debug build step.

**Tests performed:** none by hand. The workflow run shows whether the build still succeeds; the sign-in itself has to be tried on a device.

**Issues discovered:** a branch built from a fork or by Dependabot has no access to the secret and would still get the placeholder (it is only for sign-in, not for compiling).

**Issues fixed:** the above.

## Post-Milestone-75 — No resume question

**Status:** Written; the compile check is the CI build of main. Not tried on a TV.

**Context:** the "Pick up where you left off?" card (Resume / Start over / Choose a different source) added in Post-Milestone-73 was not wanted, on the web or here.

**Changes:** `PlayerScreen` carries on from the saved position again, as before Post-Milestone-73 (a position within 10 s of the end starts over); `ResumeCard` is removed and the release-notes bullet for it is dropped.

**Tests performed:** none by hand; the build is the compile check.

**Issues discovered:** none.

**Issues fixed:** the above.

## Post-Milestone-76 — Easier scrubbing and a player that remembers the cursor

**Status:** Written; the compile check is the CI build of the branch. Not tried on a TV.

**Context:** holding Left / Right on the player timeline sped up and stopped at 2 minutes, and the cursor always went back to Play / Pause after a menu or when the controls reappeared.

**Changes:**
- `PlayerScreen`: holding Left / Right while the timeline is selected adds one 10-second step every 250 ms for as long as the key is held (no acceleration, no 2-minute cap, only the ends of the video); the jump is still made on release, and the pill reads "m min s s" past a minute.
- `PlayerBottomControls` reports which control has focus (`onControlFocused`; the right-hand time button now has its own focus requester); `PlayerScreen` keeps it in `lastControlFocus` and uses it when the controls reappear and when the last menu closes (Play / Pause only when nothing was focused yet or that control is gone).
## Post-Milestone-77 — Profile editor fits the screen

**Status:** Written; the compile check is the CI build of the branch. Not tried on a TV.

**Context:** on a Fire TV the add / edit profile window was taller than the screen (16 pictures made it worse), so Create / Save could not be reached, and the on-screen keyboard opened whenever focus passed over the name field.

**Changes:** the editor's height is capped to the screen (`screenHeightDp - 80`); the fields scroll, with the error line and the Create / Save / Cancel / Remove row pinned below; the picture grid is 8 across at 52 dp (was 6 at 64 dp) and the preview 64 dp; the name field is read-only until OK is pressed on it (a new profile starts in edit mode), shows the keyboard only then and closes it when focus moves on or Done is pressed.

**Tests performed:** none by hand; the build is the compile check.

**Issues discovered:** none.

**Issues fixed:** the above.

## Post-Milestone-78 — Continue Watching carries on with the same source

**Status:** Written; the compile check is the CI build of the branch. Not tried on a TV.

**Context:** a part-watched title could land on the source list instead of carrying on, because the remembered source is matched by its stream id and an addon can hand out new ids between two fetches; pressing a Continue Watching poster also went by way of the title page first.

**Changes:**
- `LastSourceRepository` now also remembers the source's addon, release name and info hash (`LastSource`, `setLastSource`, `findLastSource`; old id-only entries still work), and `matchLastSource` finds it again: same id, else same info hash, else same release from the same addon, else same release name. Select a Source's auto-continue and the player (when the requested id is no longer offered) both use it; nothing is guessed when the source is gone, and the usual list or the player's "Choose a Different Source" shows then.
- Pressing a Continue Watching poster on Home goes straight to playback (`resolvePlayRoute`: the player on the remembered source, or Select a Source the first time) instead of the title page; long-press still opens the poster's menu, and the title page is one press away from any other row.

**Tests performed:** `MatchLastSourceTest` added (same id, changed id by hash, same release by addon, nothing guessed); the build is the compile check. Nothing was run on a TV.

**Issues discovered:** none.

**Issues fixed:** the above.


## Post-Milestone-79 — Play in an external player, with a usage tracker

**Status:** Written; the server's tests pass; the app is not built or tried on a TV.

**Context:** some sources (e.g. 4K Dolby Vision HEVC on a device whose HEVC decoder can't take it, as on the emulator's `c2.goldfish.hevc.decoder`) end in "Unable to play this source" with no way forward. Stremio's answer is handing the stream to another player app. This adds that, always behind a confirmation, and records each use so the developer panel can show whether people are leaving because the built-in player fails.

**Changes:**
- App: a "choose player" icon beside the timeline (first in the icon cluster, only for a source with a direct link), and an "Other Players" button on the "Unable to play this source" screen. Both open the Choose player card (`PlayerChoiceCard`, `PlayerOverlay.PLAYER_CHOICE`; BACK closes it): built-in player, VLC engine (see Post-Milestone-84) or another app. Pressing a row only selects it; nothing happens, and nothing leaves ArcTV, until Play is pressed. Another app opens via `ACTION_VIEW` with `video/*` (`ExternalPlayerLauncher`); with no player app installed that row is left out and a note says so (a `<queries>` entry in the manifest lets the app see that). Playback is paused when it hands over. From the error screen the card starts on VLC (the built-in row there means "try again"), from the icon on the built-in player.
- Tracker: `PlayerViewModel.recordExternalPlayer` -> `ExternalPlayerRepository` -> `POST /user/player-events/external` (`PlayerEventsApiClient`), fire-and-forget and dropped if offline. It sends the title, release name, resolution, codec, where it was asked from (`button` or `error`), the outcome (`opened` or `no_player`), which player was chosen (`engine`: `external` or `vlc`, migration `0023_player_events_engine.sql`) and, from the error screen, the player's error text. Choosing the built-in player is not reported. Never the stream address (it can carry a debrid key).
- Server: migration `0021_external_player_events.sql`, `routes/playerEvents.ts`, `playerEventService.ts`, `schemas/playerEvents.ts`; `GET /admin/summary` gains `externalPlayer` (opens of another app, VLC-engine choices (`vlc7d`), people, after-error and from-button counts and no-player count for 7 days, all-time opens, the 50 latest events with their engine).

**Tests performed:** server: `tests/player-events.test.ts` added (needs sign-in, stores and shows in the admin summary, rejects a bad trigger); the full server suite (239 tests) passes against a scratch Postgres, and `tsc` is clean outside `scripts/`. App: this sandbox cannot reach `dl.google.com`, so no Gradle/Android build was run; the Kotlin was only re-read by hand and nothing was run on a TV or emulator.

**Issues discovered:** the screenshot's error comes from the emulator's own decoder, so it may not happen on a real TV. The developer panel screen in the app does not show the new numbers yet (they are in `/admin/summary`).

**Issues fixed:** the above.

## Post-Milestone-80 — Audio Passthrough switch

**Status:** Written; not built or tried on a TV.

**Context:** a 4K file whose only audio was DTS-HD MA played silently in VLC (via the external-player button); VLC's fix is turning its passthrough off. The built-in player had no such switch and, by default, offers the TV the raw Dolby/DTS stream whenever the HDMI device says it can take it.

**Changes:**
- Player > Settings > Advanced has an "Audio Passthrough" toggle (on by default), kept per device in `DevicePlayerPrefs`. Off makes the player's audio output (`SwitchableAudioSink` in `PlayerEngine.kt`, a `ForwardingAudioSink` built by `SwitchableRenderersFactory`) refuse every non-PCM format, so the TV is never sent a stream it can't really play. The switch (`AudioPassthroughSwitch`) is read live: flipping it in the player re-prepares playback from the same position (a brief rebuffer), so it takes effect at once, on the video that is playing.
- Settings > Audio (new category under "Playback & sound", `AudioSettingsScreen.kt`, `SettingsCategory.AUDIO`) has the same switch with a one-line hint ("Turn it off if a source plays with no sound."); it reads and writes the same `DevicePlayerPrefs` value as the player's, so the two agree, and a change there applies to the next video (the player's own switch applies instantly).

**Tests performed:** none; this sandbox cannot reach `dl.google.com`, so no Gradle build was run, and nothing was tried on a TV. The code was re-read by hand against the Media3 API (`DefaultRenderersFactory.buildAudioSink`, `ForwardingAudioSink.supportsFormat` / `getFormatSupport`).

**Issues discovered:** turning passthrough off does not by itself make a DTS-HD track playable on a device with no DTS decoder (the FFmpeg decoder added in the next entry does). It helps where the TV or receiver claims support it doesn't have (typically Dolby Digital Plus / Atmos).

**Issues fixed:** the above.

## Post-Milestone-81 — FFmpeg audio decoder in the built-in player

**Status:** Written; not built or tried on a TV. The first build is the real test.

**Context:** a 4K file with only a DTS-HD MA audio track was silent in VLC with passthrough on and, for the same reason, would be in the built-in player: it only used the device's own audio decoders, and most TV boxes have none for DTS/TrueHD. VLC works because it ships FFmpeg's decoders.

**Changes:**
- Added `org.jellyfin.media3:media3-ffmpeg-decoder` (Jellyfin's LGPL build of the Media3 FFmpeg extension; its AAR carries the `dca` (DTS, DTS-HD core), `truehd`/`mlp`, AC3/E-AC3, FLAC and other audio decoders for arm64-v8a, armeabi-v7a, x86 and x86_64, about 6 MB). `PlayerEngine` now sets `EXTENSION_RENDERER_MODE_ON`, so the FFmpeg audio renderer is tried only after the device's own decoders; nothing changes for tracks the device already plays. Audio passthrough (previous entry) still works as before, and turning it off simply sends the FFmpeg-decoded sound as plain PCM.
- Media3 moved 1.4.1 -> 1.5.0 because the decoder build is versioned to the Media3 release it was compiled against (there is no 1.4.1 build); `compileSdk` 34 -> 35 (`targetSdk` stays 34) with `android.suppressUnsupportedCompileSdk=35` in `gradle.properties`, since the AGP in use was tested up to 34.

**Tests performed:** checked the published AAR directly: its native library contains the `ff_dca_decoder` and `ff_truehd_decoder`, and it depends on Media3 1.5.0. No Gradle build was run (this sandbox cannot reach `dl.google.com`), and nothing was tried on a TV, so the Media3 1.5.0 / compileSdk 35 combination is unverified here.

**Issues discovered:** the decoder is software, so DTS-HD MA plays as its DTS core (lossy 5.1), as in VLC, not the lossless layer. FFmpeg is LGPL; the AAR bundles it as a shared library, which keeps the app's own code separate.

**Issues fixed:** DTS / DTS-HD / TrueHD sources with no other audio track should now play with sound on devices lacking those decoders.

## Post-Milestone-82 — Audio language and speaker layout in Settings > Audio

**Status:** Written; the server's tests pass; the app is not built or tried on a TV.

**Context:** a file with several audio tracks played whichever one the player chose first, and a stereo TV or soundbar had no way to ask for surround to be mixed down.

**Changes:**
- Default audio language: `PlayerPreferences.defaultAudioLanguage` (an ISO 639-1 code or null = automatic), set in Settings > Audio (`AudioSettingsViewModel`, `AudioLanguageOptions` = the subtitle list with "Automatic" first) and applied in `buildExoPlayer` with `setPreferredAudioLanguage`. Synced like the subtitle language: migration `0022_user_settings_audio_language.sql`, `defaultAudioLanguage` in the `/user/settings` schema, service and route (optional on `PUT`, so an older client leaves the stored value alone; `null` clears it), and in `SettingsRequest`/`SettingsResponse`. The app treats a response without the field (`AUDIO_LANGUAGE_ABSENT`, for an older server) as "keep the local value", so deploying the app before the server cannot wipe the choice.
- Speakers: Auto / Stereo / 5.1 / 7.1 / Dolby Atmos (`AudioChannelMode`, per device in `DevicePlayerPrefs`; 7.1 and Atmos send up to 8 channels, so nothing is mixed down; Atmos only reaches a receiver through passthrough, otherwise its 5.1/7.1 base plays). `buildExoPlayer` asks track selection for a track within the limit (`setMaxAudioChannelCount`), and `DownmixAudioProcessor` (in the audio sink) mixes 5.1/7.1 16-bit sound down to stereo, or 7.1 to 5.1. A raw (passthrough) stream can't be mixed, so it is only passed through when it fits the limit (`SwitchableAudioSink`); stereo therefore never passes through. `AudioPassthroughSwitch` became `AudioOutputSettings` (passthrough + channel mode). A change applies to the next video.
- Source filter: the Speakers setting also filters Select a Source (`AudioFilter.kt`). `Stream.audioChannels` is read from the release text by `detectAudioChannels` ("DDP5.1", "DTS-HD.MA.7.1", "AAC2.0", "6CH", "stereo"; the highest wins; a bare "Atmos" counts as 7.1; "1.5.1"-style numbers are ignored). `Stream.audioAtmos` comes from `detectAtmos`. `pickByAudio` (over `AudioKind`: stereo, 5.1, 7.1, Atmos) lists only the sources of the wanted kind, else the next best (`kindsFor`): stereo wants stereo, then 5.1, then 7.1; 5.1 wants 5.1, then 7.1, then stereo; 7.1 wants 7.1, then 5.1, then stereo; Atmos wants Atmos, then 7.1, 5.1, stereo; sources that don't name a layout are listed only when nothing at all names one. The first item in the filter bar is an Audio drop-down (`DropdownPicker`, now with `compact` and `highlighted` options): its pill reads "Audio: 5.1" ("Audio: 7.1 (no 5.1 found)" when the next best is used, "Audio: All") and it opens a list built from this title's own sources (`AudioChoice`, `audioChoices`): "Match my speakers" (the Speakers setting with the next-best fallback; the starting choice unless Automatic), "All audio", then each kind some source is (Stereo / 5.1 / 7.1 / Atmos) and "Not listed" for the ones that don't say, each with its source count. The pill is hidden when no source names its layout, and is filled while it filters anything. The choice lasts for that visit. The recommended source, and the source Next episode takes by itself, are chosen from the listed ones; a remembered (resumed) source still plays whatever the filter says.
- `server/README.md` documents the new settings field.

**Tests performed:** `AudioFilterTest` and `DetectAudioChannelsTest` added (covering 7.1 and Atmos too) (not run: no Gradle here; the regex was checked against sample release names in Python, whose engine treats these patterns the same way). Server: `tests/settings.test.ts` extended (round trip, clear with `null`, an omitted field keeps the stored value, a too-short code is rejected, the defaults include it); the full suite (241 tests) passes against a scratch Postgres and `tsc` is clean outside `scripts/`. App: no Gradle build (this sandbox cannot reach `dl.google.com`) and nothing tried on a TV; the downmix has no unit test because the Media3 `AudioProcessor` flow could not be compiled here.

**Note:** the Speakers description in Settings > Audio says it automatically filters the source list to that audio type, and that a future auto source picker will choose it too (that picker does not exist yet; Next episode already takes the matching source).

**Issues discovered:** many release names say nothing about their audio, so with a filter on they are hidden whenever any source does name one; the pill turns the filter off. The downmix uses fixed gains (centre and surrounds -3 dB, overall 0.7, bass dropped from stereo) and only handles 16-bit 5.1/7.1 PCM; other layouts and 24-bit/float PCM are sent as they are. A release can be two kinds (an Atmos 5.1 release is both). 7.1 and Atmos differ from Automatic mainly in which sources they list; Automatic already sends up to 7.1 when the TV supports it.

**Issues fixed:** the above.

## Post-Milestone-83 — Source filter bar: pill clipping and shadow

**Status:** Written; not built or tried on a TV.

**Context:** on Select a Source the first pill (the Audio drop-down) had its focus ring cut off at the left edge, and the pills showed a faint dark outline when focused.

**Changes:** `SourceFilterBar`'s `LazyRow` now has `contentPadding` (6 dp sides, 4 dp top and bottom) so the first pill's focus ring and scale-up are not clipped by the row's bounds. The dark outline was the default 18 dp focus shadow of `TvFocusSurface`, which reads as a halo on a small pill: `FilterPill`, `DropdownPicker`'s button and the Sort pill now pass `focusedElevation = 0f`. `FilterPill` and `DropdownPicker` are shared, so My List's filter pills and the Movies / TV Shows / My List drop-downs lose that shadow too.

**Tests performed:** none; no Gradle build here (no route to `dl.google.com`) and nothing seen on a TV. The cause of the outline was read from `TvFocusSurface`'s own note on `focusedElevation`.

**Issues discovered:** none.

**Issues fixed:** the above.

## Post-Milestone-84 — VLC's player engine as a fallback

**Status:** Written; not built or tried on a TV. The first build (and a real device) is the real test: this is the largest unverified change so far.

**Context:** VLC plays sources the built-in player cannot (e.g. 4K Dolby Vision HEVC on a device with no matching decoder) because it ships FFmpeg's software decoders instead of relying on the device's. The built-in player (Media3 / ExoPlayer) only has the device's decoders (plus the FFmpeg audio decoder added earlier).

**Changes:**
- Added `org.videolan.android:libvlc-all` 3.6.5 (LibVLC 3, LGPL 2.1; the API used was checked against the 3.6.2 AAR with `javap`).
- `VlcPlayerScreen.kt` (`VlcPlaybackContent`): a small player of its own on LibVLC: play / pause, 10-second seeks, a timeline, Audio and Subtitles track lists, Change Source and Back. It starts where the built-in player was (or at the saved resume point), reports progress to Continue Watching the same way (`onReportProgress`), applies the account's preferred audio language, subtitle on/off and subtitle language by matching a track's name to the language's English name, and releases LibVLC off the main thread.
- Polish of the VLC screen: the controls are one row like the built-in player's (play / pause, back and forward 10 s, elapsed time, a timeline the cursor can move past (pressing OK on it starts scrubbing: the bar turns accent-coloured with a knob, LEFT / RIGHT then seek 10 s a press, and OK, UP, DOWN or moving off ends it), time left, then Audio, Subtitles, Speed (0.75x to 2x) and Change Source icons) over a soft fade, with the title and speed above them and a "+10s" / "−10s" pill when seeking. To keep the picture clean on a device too slow for the video, VLC no longer drops or skips late frames (`--no-drop-late-frames`, `--no-skip-frames`; playback may lag instead of breaking up), and the start position is opened with the file (`:start-time`) rather than a jump after it starts playing.
- The VLC controls were redrawn in the style of a streaming-app TV player (`VlcControlsNetflix.kt`): back and the two 10-second seeks top left, the title's logo and episode top right, and along the bottom a round white Play / Pause button (48 dp), elapsed time, a thin timeline and time left, with a centred row of pills under it (Audio, Subtitles, Next episode, Player, Sources; the Speed pill was dropped from this layout, the classic one keeps its Speed icon). The previous layout is kept unchanged in `VlcControlsClassic.kt`; both draw from the same `VlcControlsModel` / `VlcControlFocus` (`VlcControls.kt`), and `USE_CLASSIC_VLC_CONTROLS` there switches back.
- Seeking in the VLC screen no longer asks VLC to jump on every key press (holding LEFT / RIGHT queued a backlog of blocking seeks, which froze the screen and left the "+10s" pill stuck up): each press moves a target (the timeline follows at once, and the pill shows the running total, e.g. "+1 min 20 s"), and VLC jumps once, 350 ms after the last press.
- BACK with the controls showing hides them on the key press itself (`Key.Back` handled in the screen's key handler; the system back handler needed a second press), and with them hidden it leaves the player.
- The VLC screen behaves like the built-in player where it differed: OK with the controls hidden only brings them up (`revealingKeyHeld` keeps the rest of that press from clicking the button it lands on), so pausing is a second press on Play / Pause; after the Audio or Subtitles list (or the Choose player card) closes the cursor returns to the control that opened it (`lastFocus`), and starts on Play / Pause again whenever the controls had gone away; the loading screen (backdrop and logo, `PlayerLoadingScreen`) covers the video until the first picture plays; and the title at the bottom left of the controls is the title's logo (its name when there is none), with "S1 E2 • title" for an episode (`VlcTitle`).
- `PlayerScreen`: VLC is one of the three rows of the Choose player card (see Post-Milestone-79), reached from the icon beside the timeline or the error screen's "Other Players" button. Picking it (then Play) hands over from the current position (or the saved resume point). Nothing switches by itself: a format failure (`isFormatFailure`: decoder init / decoding failed, format exceeds capabilities or unsupported, container unsupported/malformed) is only classed `UNSUPPORTED_SOURCE`, and the card then starts on VLC. The switch is one-way: if VLC fails too, it shows its own error with Change Source / Back.
- Build: `abiFilters` arm64-v8a, armeabi-v7a, x86_64 (LibVLC is 40-50 MB per chip type), `jniLibs.useLegacyPackaging = true` so the native libraries stay compressed in the APK, and `pickFirsts` for `libc++_shared.so`. Expect the APK to grow by roughly 60 MB.

**Tests performed:** `FormatFailureTest` added (not run). No Gradle build (no route to `dl.google.com`) and nothing tried on a device; the libVLC calls were matched to the real class signatures but not compiled.

**Issues discovered:** VLC's engine always uses the device's hardware video decoder (`setHWDecoderEnabled(true, false)`, so VLC itself still falls back to software when the hardware decoder cannot take the video); there is no setting for it. On the emulator used for testing, the hardware decoder showed a blocky grey picture (the software decoder did too, so frame skipping was suspected, see the polish bullet above), and software decoding of 4K HEVC is slow on a typical TV box, which is why hardware is the default. The VLC screen is simpler than the built-in player: no passthrough or speaker settings, no external-player button, no next-episode offer, and subtitle choices are not remembered. Dolby Vision plays as its HDR10 base layer.

**Issues fixed:** sources the device's own decoders reject can now play, in software if need be.

## Post-Milestone-85 — Dolby Vision fallback and switch

**Status:** Written; not built or tried on a TV.

**Context:** a 4K Dolby Vision (profile 8, HDR10-compatible) file failed in the built-in player. Media3 already lists plain HEVC decoders after the Dolby Vision ones for such a file (the failing decoder in that report was the HEVC one, `c2.goldfish.hevc.decoder`, which rejected the 4K level, so this change would not have fixed that exact case), but there was no retry without the Dolby Vision decoder.

**Changes:**
- `PlayerEngine`: a `MediaCodecSelector` (`dolbyVisionAwareSelector`) for Dolby Vision files: the device's Dolby Vision decoders first, then its plain HEVC decoders (so the HDR10 base layer plays), or only the HEVC decoders while `DolbyVisionSwitch` is off. All other formats are untouched. (A Dolby Vision on/off toggle in the player's Advanced settings was tried and removed again: the retry below does the job without a setting.)
- `PlayerListenerBridge.retryWithoutDolbyVision`: when a Dolby Vision video track fails with a format error (`isFormatFailure`), it turns the switch off for that playback (not saved) and prepares again from the same spot, once, before any error screen or other player is offered.

**Tests performed:** none; no Gradle build here (no route to `dl.google.com`) and nothing tried on a device. Written against the Media3 1.5.0 API (`MediaCodecSelector`, `Tracks.Group`).

**Issues discovered:** after the retry, profile 5 files (which have no HDR10 base layer) will show wrong colours; there is no setting to opt out.

**Issues fixed:** the above.

## Post-Milestone-86 — Default player and a remembered choice per title

**Status:** Written; not built or tried on a TV.

**Context:** the Choose player card (Post-Milestone-79 / 84) was asked again for every title, and the VLC engine was only reachable from the built-in player's error screen or icon.

**Changes:**
- Settings > Player (new, first in "Playback & sound", `PlayerSettingsScreen.kt`): the default player, VLC engine (the default, recommended) or the built-in player, kept on this device (`DevicePlayerPrefs.defaultPlayer`).
- Each title remembers the player picked for it: playing the card's built-in or VLC row saves it for that title (`DevicePlayerPrefs.titlePlayer`, keyed by `PlayerViewModel.titleKey` = provider, id and type, so all episodes of a show share it). A title starts in its own pick, else the default (`playerFor`), so Continue Watching reopens the same player. Another app is a one-off and is never remembered or started automatically.
- `PlayerScreen` picks the player before composing either (no built-in player is started and thrown away); VLC is only used on a chip LibVLC runs on (`VLCUtil.hasCompatibleCPU`), and for a source with a direct link. Switching carries the position over in both directions; the VLC screen's progress reports keep Continue Watching current, and the built-in player resumes from it.
- The VLC screen gets a "Choose player" icon opening the same card (`PlayerChoiceCard` now takes `vlcAvailable`): built-in (back from the current position), VLC, or another app. Without it, making VLC the default would have left no way to the built-in player or another app.
- The VLC screen now carries the built-in player's next-episode handling and the saved audio settings: a "Next episode" button in the last minute (Down reaches it, and a SkipNext icon sits in the controls) and, after the end with Auto Play Next Episode on, the "Up next" countdown (`NextEpisodeOffer` / `UpNextCard` reused; the episode after comes from `nextEpisodeAfter`); Audio Passthrough from Settings > Audio goes to `MediaPlayer.setAudioDigitalOutputEnabled`, and the Stereo speaker mode switches VLC's audio output to OpenSL ES (`setAudioOutput("opensles_android")`), which plays two channels so surround is mixed down. Read when playback starts, like the other VLC options.
- `LanguageOptionRow` takes the pane's optional focus requesters so the new tab's first row is wired like the others.

**Tests performed:** none; no Gradle build here (no route to `dl.google.com`) and nothing tried on a device. `hasCompatibleCPU` was checked against the real LibVLC class with `javap`.

**Issues discovered:** the VLC screen still has no quality menu (single-file sources have nothing to choose) and no skip intro (no addon supplies intro timestamps, so it does nothing in the built-in player either). VLC cannot cap its output at 5.1 or 7.1, so those speaker modes play at the file's layout, and Atmos only reaches a receiver through passthrough; the passthrough and Stereo calls were matched to the real LibVLC class (`javap`) and the audio module's strings but not run on a device, and VLC reads them when playback starts, so a change in Settings > Audio applies to the next video. The OpenSL ES output name is the one VLC for Android uses; if a device rejects it, VLC falls back to its default output.

**Issues fixed:** the above.

## Post-Milestone-87 — Next episode switches inside the player

**Status:** Written; not built or tried on a TV.

**Context:** "Next episode" went by way of the source list (Sources with `auto=true`, which replaced the player), so the person saw the source selector flash up before the next episode started.

**Changes:**
- `PlayerViewModel.playNextEpisode` moves to the next episode inside the same player: the screen shows the loading screen (backdrop, logo and "S1 E3 • title", `PlayerScreenUiState.Switching`) at once, finds the episode's sources, and starts the one it was last watched on, else the recommended one for the Speakers setting (`recommendedStreamId(pickByAudio(...))`, the same pick Sources made). With no sources it shows the error screen, whose "Choose a Different Source" opens the list for that episode. Both players (built-in and VLC) use it, and the Up next countdown too; the navigation route no longer handles Next episode (`onNextEpisode` is gone from `PlayerScreen` and the nav host).
- The route's season and episode go stale once the next episode starts, so `PlayerScreen.onChangeSource` now takes the season and episode being played (`currentSeason` / `currentEpisode`) and the nav host builds the Sources route from them.
- Progress is filed under the episode on screen (`activeReady`, `activeSeason`, `activeEpisodeNumber`, moved on only when the next episode's player is ready), so the old player's last report, sent as it is removed, still goes to the episode it was playing, not the next one.

- Next episode button (both players): it stays on screen from the start of the last minute until the episode ends (in the VLC screen also while the controls are showing, a little higher then; it goes only for the Up next card, a menu or an error). A few seconds (`OFFER_FOCUS_DELAY_MS`, 3 s) after it appears with the controls hidden, the cursor lands on it by itself, so one OK plays the next episode (the wait keeps an OK pressed for something else from skipping). While it has the cursor LEFT / RIGHT still seek 10 s, UP brings up the controls, BACK goes on as usual and the play / pause key still pauses. A dismiss option (UP / BACK) was tried and removed: it made the button vanish. VLC reports its position as 0 once playback has stopped at the end, which would also have dropped the button before the end, so the VLC screen keeps the last real position then. The built-in player used to hand an OK on the focused button to its "reveal the controls" handling instead of clicking it; the focused button now handles OK itself.

- Episode selector (`EpisodePanel`, `overlay/EpisodePanel.kt`): for a show with seasons, an "Episodes" pill in the VLC controls (it replaces the Next episode pill there; the classic layout keeps its Next episode icon) and an Episodes icon in the built-in player's bottom row (in place of its Next episode icon) open a panel on the right of the player: a pill per season and the season's episodes under it, each with thumbnail, number, title, runtime and a two-line description, the cursor starting on the episode playing now. Picking one calls `PlayerViewModel.playEpisode` (the former `playNextEpisode`, now for any episode, and a no-op for the one already playing), so it starts inside the player with the loading screen. The last-minute Next episode button and the Up next countdown are unchanged.
- VLC controls (Post-Milestone-84 layout): the Play / Pause button and timeline row sits right above the pills (the gap went from 14 dp to 4 dp).

**Tests performed:** none; no Gradle build here (no route to `dl.google.com`) and nothing tried on a device.

**Issues discovered:** the Sources screen's `auto` (autoPlay) route is no longer used by the app (left in place). The pending-resume position and remembered source for a title are per episode, as before. If the app is killed after the switch, the saved route still names the first episode.

**Issues fixed:** the flash of the source selector between episodes.

## Post-Milestone-88 — Player popups keep the cursor

**Status:** Written; not built or tried on a TV.

**Context:** with a popup open (Subtitles, Audio, Episodes, Settings, the Choose player card) the player's controls stayed on screen behind it and stayed focusable, so scrolling past the popup's edge moved the cursor onto a control behind it, and pressing OK there acted on the player.

**Changes:** the controls are no longer composed while a popup is open (`AnimatedVisibility(visible = controlsVisible && activeOverlay == null)` in the built-in player, and `menu == null && !showChoice` in the VLC screen), so nothing behind a popup can take focus. When a popup closes, the controls come back and a `LaunchedEffect(activeOverlay)` puts the cursor on the control it came from (`focusLastControl`; the VLC screen already restored it the same way). The controls are covered by the popup's dimmed backdrop either way, so little changes on screen.

**Tests performed:** none; no Gradle build here (no route to `dl.google.com`) and nothing tried on a device.

**Issues discovered:** none.

**Issues fixed:** the above.

## Post-Milestone-89 — A better-looking update pop-up

**Status:** Written; not built or tried on a TV.

**Context:** the update pop-up was a small (380 dp) card whose notes box showed about three notes before it had to be scrolled, and the notes were one block of grey text with a blank line between bullets.

**Changes:** `UpdatePopup.kt`: the card is 560 dp wide with more padding, a larger header (44 dp icon, a bigger title, the version as an accent pill on the right, and "Download size …" under the title instead of repeating the version), a divider above "What's new in …", and full-size buttons (no longer compact). The notes box is up to 220 dp tall and draws the notes as a list: an accent dot and the line for each bullet (blank lines dropped, the gap comes from spacing), a bold line for a "Version x" heading when several releases were missed, 14 sp-ish body text (`bodyMedium`, 20 sp line height) in a lighter colour, so about five notes show before scrolling. Scrolling with the remote and the scroll hint are unchanged.

- The screen behind the pop-up dims instead of blacking out: the dialog window's own dimming (`setDimAmount(0f)`, which stacked on the backdrop's 85% black) is switched off, the backdrop is 55% black (`BACKDROP_DIM`), and the backdrop and card fade in together (260 ms, the card also scaling up from 97%) rather than the screen going dark before the card appears.

**Tests performed:** none; no Gradle build here (no route to `dl.google.com`) and nothing tried on a device. The pop-up was drawn as an HTML mockup to judge the layout, which is not the real rendering.

**Issues discovered:** the taller card plus a download-progress line is close to the 540 dp screen height; the notes box is capped at 220 dp for that reason.

**Issues fixed:** the above.

## Post-Milestone-90 -- Built-in torrent streaming

**Status:** Built (debug APK) and unit-tested; not tried on a TV or emulator.

**Context:** Sources that were only a BitTorrent info hash could not play ("torrent streaming isn't supported yet"). Magnet links and .torrent files had no way in at all.

**Changes:**
- Engine: libtorrent4j 2.1.0-39 (MIT bindings of libtorrent, BSD; Maven Central; native libs for arm64-v8a, armeabi-v7a, x86_64, 16 KB aligned). Nuvio's TorrServer integration (GPL-3.0, drives an external TorrServer process) was used as an architectural reference only; no code was copied. Only its file listing was read.
- `data/torrent/`: magnet parsing (hex/base32, trackers, `x.pe`), video file selection for multi-file torrents (addon `fileIdx`, file name, season/episode, else largest non-sample), piece window + deadlines, loopback-only HTTP server (GET/HEAD, 200/206/416), `TorrentEngine` (metadata fetch, hash-verified pieces, bounded storage, idle pause, cleanup), `platform/` Android glue (`TorrentStreamManager`, `CustomTorrentRepository`).
- Storage bound: only a read-ahead window is requested; over the cap, the torrent is re-added from its metadata at the playhead and its files deleted (one re-buffer per cap of playing). Posix disk I/O is used so a full disk is an error, not SIGBUS.
- Player: `TorrentSourceHost` starts the engine, shows progress/errors on the loading screen, then hands the unchanged ExoPlayer/VLC paths the local URL. Direct, HLS, DASH and debrid links never reach it. The torrent is closed whenever the screen leaves (exit, source change, next episode, retry).
- Sources: "+ Torrent" pill to paste a magnet link / .torrent address or pick a .torrent file. Settings > Player: torrent buffer and storage limit.

**Tests performed:** `gradle :app:assembleDebug` succeeded (SDK installed from dl.google.com). `:app:testDebugUnitTest`: 244 passed, 7 skipped. `TorrentEngineSwarmTest` (real libtorrent seeder and engine on loopback, synthetic data): 7/7 pass when run with `java` and `-Djava.library.path` set to the desktop `libtorrent4j.so`; under Gradle's test worker that JVM crashes natively (cause not found), so the test skips by default and `-PtorrentNativeDir` is not reliable.

**Issues discovered:** the libtorrent build has no TLS library string, so https trackers/web seeds may not work. Seeds close connections to peers that want nothing, so the engine keeps a window wanted and sets a short reconnect delay.

**Not verified:** playback on a device; real swarms (trackers/DHT); ExoPlayer/VLC against the local URL; D-pad use of the Add dialog; Fire TV storage behaviour.

**Issues fixed:** none beyond those found during development.

**Follow-up:** a magnet link with no trackers is given five public UDP trackers (`DEFAULT_TRACKERS`) so peers are found quickly; links that list their own are untouched. The loopback server now logs each request (tag ArcTorrent).

**Follow-up 2:** one-off "Addons now support torrents" pop-up on Home (`TorrentIntroHost`), for accounts that were already signed in when this version was first opened on the device (there is no account-creation date to compare): shown until that user clicks it away once, never again for them, surviving sign-out. Guests and accounts that sign in later never see it. The Plus invitation waits while it is up.

**Follow-up 3:** the "Waiting for the torrent" note over the picture now shows only while the player is itself frozen or buffering (`TorrentSourceHost(playerBuffering)`; VLC reports it through `onBufferingChanged`), not whenever the engine is merely fetching ahead. Compiles; not tried on a device.

**Follow-up 4:** the app reports a "Got it" click (`POST /user/feature-intros/ack`, retried until it gets through) and the backend stores it (`feature_intro_acks`, migration 0024) and lists it for admins (`GET /admin/feature-intros/torrent_intro`). Backend tests: 248 pass against a local Postgres 16. The panel's screen itself lives in the separate web app and is not in this repository.

**Follow-up 5 (in progress):** subtitle sidecar files in a torrent (`.srt`, `.ass`, `.ssa`, `.vtt` beside the video, in a `Subs` folder, or matching the episode of a season pack) are found (`SubtitleFiles.kt`), always downloaded, and served by the local server; `TorrentStreamState.Playing.subtitles` lists them. The players do not use them yet (ExoPlayer / VLC wiring still to do). The engine now puts the torrent session to sleep (DHT stopped, loopback-only listening) after the last stream instead of destroying it; `shutdown()` still destroys it. Known issue: the desktop swarm test crashes natively about 1 run in 6 (usually at teardown); the cause is not found.

**Follow-up 6:** the Addons screen banner no longer says torrents can't be played (it now reads "Torrent sources play inside Arc TV. A debrid service (Real-Debrid, TorBox) is still faster and needs no downloading."), and the unused `PlaybackErrorType.TORRENT_UNSUPPORTED` is gone (the no-link fallback now uses `UNSUPPORTED_SOURCE`).

**Follow-up 7:** the Addons tab's debrid note has a selectable "Click here for help" that opens a QR code (`DebridHelpDialog`) for https://web.arctv.org/guides/debrid, to scan with a phone.

**Follow-up 8:** Settings' side panel ends with the app's version (small text) and a "Check for updates" button (`UpdateCheckRow`; `UpdateViewModel.checkNow()`), with the result under it (checking / latest version / `<tag>` available / couldn't check). A newer release brings up the usual update pop-up, even if that release was dismissed before. Works in debug builds too. Compiles; not tried on a device.

**Follow-up 9:** the update check's result line ("v0.2.0 is available.") was cut off at the bottom of Settings' side panel; the version, button and result are now pinned below the scrolling category list instead of inside it.

**Follow-up 11:** follow-up 10 (opening surround-sound sources in the built-in player) was reverted: the goal is for VLC's engine itself to play surround. VLC still gives no rear sound on the tested TV; the cause is not found.

**Follow-up 12:** VLC's engine now picks its audio output outright (`VlcAudio.kt`). Reading LibVLC 3.6.5's `MediaPlayer` showed it starts on a two-channel "stereo" device and only moves to "pcm" (up to 8 channels) or "encoded:<formats>" (passthrough) when the HDMI sink reports its formats the way it expects, which is why the Passthrough setting changed nothing on the tested TV. Anything but the Stereo setting now selects "pcm", or, with Passthrough on, "encoded" with the formats Media3's `AudioCapabilities` says the TV takes (it also knows Fire TV's own surround setting). Logged under tag `ArcAudio`. Compiles and unit-tested (the choice logic only); NOT tried on a TV, so whether rear speakers now work is unverified.

**Follow-up 13:** Settings > Audio > Speakers now only filters the source list; it no longer limits playback. Both players always run with the automatic (no cap, no downmix) layout, so choosing Stereo no longer switches VLC to OpenSL ES or mixes the built-in player down. Settings text updated to say so. Edited in place only: the Gradle build could not run this time (Maven Central returned 429 for dependencies), so this change is NOT compiled or tested; it is a small same-package edit re-read by hand. Not tried on a TV.

**Follow-up 14 (fixed):** confirmed on a Fire TV Stick 4K Max (Fire OS 7, MediaTek): rear speakers now work in the VLC engine. Root cause, found with temporary diagnostics: LibVLC's logs showed `too low audio sample frequency (0)` / `module not functional`, then a 2-channel OpenSL ES output (`channels:2`), so the device-level pcm/encoded choice in follow-up 12 never took effect (those devices belong to the AudioTrack output only). Fix: LibVLC is created with `--aout=audiotrack`, so the AudioTrack output is used and the follow-up 12 device choice applies. The temporary on-screen toast, `-vv` logging are removed. Not compiled here (no route to Maven Central earlier); only the user's TV run of the diagnostic build, which had the same `--aout=audiotrack` option, verified it. Passthrough off (Pcm) path was not tested. Known risk: other devices where AudioTrack fails will now have no fallback to OpenSL ES.

**Follow-up 15:** follow-up 14 did not hold: 5.1 was missing on some sources. The user then noticed that VLC plays stereo until the built-in player has played something, after which VLC's surround works (also with Passthrough off). Reading: the TV/soundbar's HDMI output is only switched to surround once something opens a multichannel output. `primeSurroundOutput()` (`VlcAudio.kt`) now opens a silent 5.1 `AudioTrack` for 400 ms once per app run, off the main thread, before VLC loads the media. Confirmed by the user on the Fire TV Stick 4K Max: after a full app relaunch, the first VLC playback now has surround. Not compiled here (no route to Maven Central). Adds about 0.4 s to the first VLC playback after launch.

## Post-Milestone-91 -- 5-day free trial for ArcTV Plus

**Status:** Done in code and backend tests; not deployed.

**Context:** the Plus paywall is on (`PLUS_PAYWALL=on`); a free trial was wanted on the monthly and yearly plans.

**Changes:**
- `POST /user/plus/checkout` now adds `subscription_data[trial_period_days]=5` (and `metadata[trial_days]`) for Monthly/Yearly when the account has no `user_plus` row, i.e. has never had Plus. A cancelled trial leaves a row, so the offer is once per account. Lifetime has no trial. Stripe takes the card at checkout and bills when the trial ends.
- The response gains `trialDays` (0 when not offered), and `GET /user/plus` now carries `trialDays` too (5 only with the paywall on and no Plus ever), so apps can say so before checkout.
- The checkout webhook gives provisional access of trial + 1 day (was 33/368 days) until Stripe's subscription event brings the real period end; the existing handler already treats `trialing` as active.
- Web app: shows the trial on the Plus plans (separate repo).
- Firestick: the Plus tab shows "5 days free" on the Monthly and Yearly cards, a "Start 5-day free trial" button, a step-1 line and a footer note; the "Finish payment on your phone" page shows "Free for 5 days", Due today "Free" and a trial billing note instead of Stripe's £0.00 first charge. `trialDays` is read from `GET /user/plus` and the checkout response (older backends: 0). Release note added.

**Tests performed:** full backend suite against a local Postgres: 21 files, 249 tests pass, including a new test for trial offer, once-only rule and provisional access. `tsc --noEmit` clean. Firestick: `:app:compileDebugKotlin` succeeds and `PlusPriceTest`/`PlusPlansTest` pass (6 tests, including the new trial helpers); the screens were NOT run on a TV. NOT tested against real Stripe.

**Issues discovered:** Stripe's checkout `amount_total` is 0 during a trial, so the TV page would have shown £0.00; it now shows the trial instead. The Stripe dashboard's own product text is separate.

**Issues fixed:** none.

## Post-Milestone-92 -- Change plan button no longer cut off

**Status:** Done; not run on a TV.

**Context:** on the Firestick's "Finish payment on your phone" page, the Change plan button at the bottom of the plan panel was squeezed to a sliver with its label cut off (user screenshot).

**Changes:** the plan panel (`PlanCardPanel`, `PlusCheckoutPage.kt`) now scrolls (`verticalScroll`), so its content is no longer forced into the height left on screen and the last child keeps its full height; the focused button scrolls into view.

**Tests performed:** `:app:compileDebugKotlin` succeeds. The layout was NOT run on a TV, so whether the button now shows in full is unverified.

**Issues discovered:** none.

**Issues fixed:** the clipped Change plan button.

## Post-Milestone-93 -- Smart source picking, Your stats and the setup-guide QR (web parity)

**Status:** Done in code; unit tests pass; not run on a TV.

**Context:** three web features were missing on the Firestick: Smart source picking (Plus), Your stats (Plus) and the setup guide link on the "No sources found" page.

**Changes:**
- Smart source picking: a per-device switch in a new "Plus settings" tab in the You group (locked without Plus, like Your stats; `PlusFeatureSettingsScreen.kt`). When on, the Sources screen waits for the addons (up to a short grace period), then plays the best source that surely plays (`isSurePick`: the recommended one with a "Should play here" verdict); otherwise the list shows with a note (`smartMissed`).
- Your stats: new Settings tab in the You group after Arc TV Plus (`STATS`), built from `GET /user/history` (up to 25 pages of 200) by `WatchStats.kt`/`WatchStatsRepository`; same maths as the web `stats.ts`. Without Plus the row is shown but locked, with a Plus tag. Every weekday bar, its hours and its day name glow in Arc TV colours.
- No sources found: a "New to this?" guide button opens a dialog with a QR code for https://web.arctv.org/guides/debrid.
- `SettingsScreen` split into `SettingsLayout` so the screen can be rendered on its own; `StatsScreenshotTest` renders it to a PNG when `-PscreenshotOut=<file>` is given (adds Robolectric and Compose UI-test test dependencies).

**Tests performed:** `:app:compileDebugKotlin` and the unit tests pass (including new `WatchStatsTest`, `SurePickTest`, updated `PlusPlansTest`). `StatsScreenshotTest` drew the real Your stats screen at 1920x1080 on the desktop (Robolectric) and the picture was checked by eye. NOT run on a real Fire TV: focus movement with the remote, the live history load and the QR dialog are unverified on a device.

**Issues discovered:** Compose's `captureToImage` times out under Robolectric, so the test draws the window to a bitmap instead.

**Issues fixed:** none.

## Post-Milestone-94 -- Settings and episode list no longer shake

**Status:** Done in code; not run on a TV.

**Context:** reports of Settings "shivering" and the TV show episode row shaking while moving along the thumbnails.

**Changes:** the cause matches the one already fixed on Home: a focused card scales up, so the focus rect it reports changes by a few dp each frame, and the default bring-into-view scrolled the whole page by that sliver on every move. Added `TolerantBringIntoView` (`MangoMotion.tolerantBringIntoViewSpec`): a container only scrolls once the focused item is more than a few dp outside the visible area, and then leaves a 10 dp margin so the item ends fully visible (the first version's 16-24 dp slack left the last Settings row half cut off; fixed, with `TolerantBringIntoViewTest`). Applied to the Settings layout and the detail page's list; the episode row also uses the existing edge-safe spec (`EdgeSafeBringIntoView`) so the scaled card isn't clipped at the row's edge.

**Tests performed:** `:app:compileDebugKotlin` and the unit tests pass. The shaking itself could not be reproduced or measured here (no TV, no device), so the fix is from reading the code and matches how Home was fixed; unverified on hardware.

**Issues discovered:** none.

**Issues fixed:** the page nudge on focus scale-up in Settings and on the detail page.

## Post-Milestone-95 -- Updates is its own Settings tab

**Status:** Done in code; not run on a TV.

**Context:** the version and "Check for updates" button sat at the foot of Settings' side panel, so scrolling down in any tab ended with the cursor jumping onto it.

**Changes:** removed the side panel footer (`SettingsLayout` no longer takes one); new `UPDATES` category in an "App" group, whose pane (`UpdatesSettingsContent`) shows the version, the Check for updates button and the result.

**Tests performed:** `:app:compileDebugKotlin`, the unit-test sources and the unit tests pass; the Settings page was drawn on the desktop to check the side panel. Not run on a TV, so the focus behaviour while scrolling is unverified on hardware.

**Issues discovered:** none.

**Issues fixed:** focus jumping to Check for updates.

## Post-Milestone-96 -- Settings side panel keeps the focus outline whole

**Status:** Done in code; not run on a TV.

**Context:** the white outline of the focused category (e.g. Account) was cut off at the top and sides of the side panel.

**Changes:** the side panel's padding moved inside its scrolling column, so the scroll area no longer clips a focused row's outline and scale-up at its edges.

**Tests performed:** `:app:compileDebugKotlin` and the unit tests pass. Not run on a TV, so the outline is unverified on hardware.

**Issues discovered:** none.

**Issues fixed:** the clipped focus outline.

## Post-Milestone-97 -- Settings lists reach the card's edge; rows no longer cut mid-card

**Status:** Done in code; not run on a TV.

**Context:** rows in Settings tabs looked cut off: they were chopped by an invisible line about 20 dp above the card's bottom edge, and Addons, Home Rows and Blocked Genres lists had no room at all for a focused row's outline and scale-up.

**Changes:** the Settings card no longer has bottom padding; every Settings list now uses one shared `SettingsListPadding` (8 dp at the sides and top, 24 dp at the bottom), so lists run to the card's edge and a row is cut by the card itself, never by a line inside it; the three lists that had no padding now have it.

**Tests performed:** `:app:compileDebugKotlin` and the unit tests pass; the Settings page was drawn on the desktop to check the card and lists. Moving focus with the remote could not be driven in that desktop harness (focus never took), so scrolling to the last row is unverified, here and on a TV.

**Issues discovered:** none.

**Issues fixed:** the mid-card cut line and unpadded lists.

## Post-Milestone-98 -- Arc TV Plus tab lists the new Plus features correctly

**Status:** Done; not run on a TV.

**Context:** the Plus tab's feature list should describe the new Plus additions (Smart source picking, Your stats) as they work now.

**Changes:** the list already carried both; Smart source picking now says where its switch lives (Settings > Plus settings, no longer "below"), and the free-features note includes Blocked Genres, matching the web app.

**Tests performed:** `:app:compileDebugKotlin` and the unit tests pass. Not run on a TV.

**Issues discovered:** none.

**Issues fixed:** the stale "Turn it on below" wording.

## Post-Milestone-99 -- "Finish payment on your phone" page fits the TV screen

**Status:** Done; checked in a desktop render at TV size, not run on a TV.

**Context:** with four Plus perks the plan panel was taller than the screen: its top was scrolled out of view and the Change plan button was cut off (user screenshot).

**Changes:** the page's content is now `CheckoutPageContent` (so it can be drawn on its own); the plan panel is compact (plan name and trial/price on one line, perks in two columns, tighter spacing), the QR panel sizes its code to the height left, and the page's own margins are smaller. `CheckoutScreenshotTest` draws the page at 1920x1080.

**Tests performed:** `:app:compileDebugKotlin` and the unit tests pass. The desktop render at 960x540 dp shows the plan, billing lines, note, Change plan button and QR code all on screen. Not run on a TV.

**Issues discovered:** the previous layout only fit with three or fewer perks.

**Issues fixed:** the cut-off plan panel and Change plan button.

## Post-Milestone-100 -- Cancel subscription button can be reached with the remote

**Status:** Done in code; not run on a TV.

**Context:** on the Arc TV Plus tab, the Cancel subscription button (above the status block) could not be selected with the remote.

**Changes:** the status block, where focus lands, pointed Up straight at the nav bar, skipping the button above it. Up from the status block now goes to the Cancel subscription button (when it is shown), and the button links Up to the nav bar and Down to the status block.

**Tests performed:** `:app:compileDebugKotlin` and the unit tests pass. Not run on a TV, so the remote path is unverified on hardware.

**Issues discovered:** none.

**Issues fixed:** the unreachable Cancel subscription button.

## Post-Milestone-101 -- Settings: no crash going back into a scrolled tab

**Status:** Done in code; not run on a TV. The reported "random" crashes came with no log, so this fixes the one crash path found by reading the code, not a reproduced crash.

**Context:** the app crashes at random times on the Firestick.

**Changes:** every Settings side-panel row pinned Right on the open pane's first-item `FocusRequester` as a focus property. When that item is not composed (the tab was scrolled down, the person went Left to the side panel, then pressed Right; or Your stats while loading/empty, or a locked tab), Compose throws "FocusRequester is not initialized" and the app crashes. The rows now try that focus themselves on Right, and when it can't be reached the normal focus search picks what is on screen.

**Tests performed:** `:app:compileDebugKotlin` and the unit tests pass. The crash itself was not reproduced (no TV or device here), so the fix is unverified on hardware.

**Issues discovered:** the same class of crash is documented in several existing comments (Home rows, Subtitles tab), so it is a known weak spot.

**Issues fixed:** the Settings Right-key crash.

## Post-Milestone-102 -- Black Arc TV logo screen held at cold start

**Status:** Done in code; not run on a TV.

**Context:** at a cold start the app's half-loaded screens showed faintly behind the logo while it loaded; the logo should stay up longer on an all-black screen, hiding the load.

**Changes:** new `StartupSplash` (`ui/components/StartupSplash.kt`), drawn over the whole app by `MainActivity`: a fully black screen with only the Arc TV logo, held for 3 seconds and then faded out over 0.45 s. The app composes and loads behind it. Only a cold start gets it (a process flag), not a rotation or reopened screen. While it is up, the root swallows remote presses and the overlay swallows touches, so nothing reaches the app behind.

**Tests performed:** `:app:compileDebugKotlin` and the unit tests pass. Not run on a TV: how it looks and whether 3 seconds is the right length are unverified (the hold is `STARTUP_SPLASH_HOLD_MS`).

**Issues discovered:** the app had no splash of its own; the screenshot's logo was a fade over the live app.

**Issues fixed:** none.

## Post-Milestone-103 -- Cancel subscription failures now say why in the server log

**Status:** Done in code; not deployed. The cause of the failure itself is not yet known.

**Context:** cancelling a subscription shows "Couldn't cancel your subscription" on the Firestick and web. The app only gets a generic server error back.

**Changes:** when Stripe refuses the cancel request, the server error now carries Stripe's error type, code and message (for example a key without permission to update subscriptions, a subscription id from the other test/live mode, or one already ended). The key is never logged. `POST /user/plus/cancel` is otherwise unchanged.

**Tests performed:** `tsc --noEmit` clean. The backend test suite was not run (it needs a local Postgres); no new test was added.

**Issues discovered:** the failing call is Stripe's update-subscription request; the HTTP status alone cannot tell the likely causes apart.

**Issues fixed:** none yet; the next occurrence will log the reason.

## Post-Milestone-104 -- Accounts with no catalogue addon get Cinemeta

**Status:** Done in code; not run on a TV or against real accounts.

**Context:** some accounts ended up with no Cinemeta, so Home had no catalogue. The default was installed only once per device, locally; a guest's untouched default counts as "nothing to upload" at first sign-in, so the new account started with an empty addon list and the empty list then replaced the device's.

**Changes:** when the addon list is pulled from the server and none of its enabled addons offers a catalogue (an empty list, or only stream addons such as Torrentio, so Home would be empty), and this account has never been seeded (a per-device record of account ids, set once an account has been seen with a catalogue addon or has been seeded), the bundled Cinemeta is added (`addDefaultIfNoCatalog`) and pushed to the account. After that an empty list is left alone, so someone who removes every addon on purpose does not get Cinemeta back. It also covers existing accounts that have none, the next time they launch the new version.

**Tests performed:** `:app:compileDebugKotlin` and the unit tests pass. Not run against a real account: the "seen once" record is per device, so an account that emptied its list on purpose on another device could get Cinemeta back once on a new one.

**Issues discovered:** none beyond the above.

**Issues fixed:** accounts with no Cinemeta.

## Post-Milestone-105 -- The server gives a profile with nothing to browse Cinemeta (fixes old app versions)

**Status:** Done in code and backend tests; not deployed. The database migration (`0025_addon_seed_marks.sql`) runs with the normal migration step when the server is deployed.

**Context:** the apps installed Cinemeta only once per device, locally. An account that first signed in without it (a guest's untouched default is never uploaded; a device that had already run the app) had an empty Home, and old app versions (0.1.8 and the like, still being installed) can't be fixed from the client. Those apps do replace their addon list with the account's list from the server on every sync.

**Changes:**
- `GET /user/addons` (`addonService.listActiveAddons`) now calls `seedDefaultAddon`: when a profile's active addons offer no catalogue (none at all, or only stream addons such as Torrentio) and the profile has not been looked at before, Cinemeta (bundled in `src/data/cinemetaManifest.ts`, a copy of the apps' own) is added to it and returned in the same response. A row in the new `addon_seed_marks` table is written either way (also when the profile already had a catalogue addon), so it happens once per profile and a later removal is respected.
- A brand-new account is seeded at its very first sync too (an earlier version waited 3 minutes so the first sign-in could compare the device's addons with the account's; guests cannot add addons, so that case is rare and at worst shows the one-time "sync or start fresh?" question), so nobody starts with an empty Home.
- A stale Cinemeta row that was soft-deleted earlier is revived once instead of creating a duplicate.
- Stripe's cancel failure reason is now written to the server log only (the previous change had put it in the thrown error, which a non-production response echoes as `detail`, and `plus.test.ts` caught that).

**Tests performed:** `tests/addon-seed.test.ts` (7 new: older account with no addons, stream-only account keeping Torrentio, catalogue addon left alone and never added later, deliberate removal respected, brand-new account untouched then seeded once older, per-profile, revived soft-deleted row without a duplicate); the full backend suite passes against a local Postgres (22 files, 256 tests); `tsc --noEmit` clean. Not tried with a real 0.1.8 device: it relies on that app version replacing its list from `GET /user/addons`, which the 0.1.8 source does.

**Issues discovered:** the Post-Milestone-103 change put Stripe's message into the thrown error, and `plus.test.ts` ("a Stripe failure ... not a leaked message") failed because of it; it had been merged without running the backend suite.

**Issues fixed:** that test, by logging the reason instead.

## Post-Milestone-106 -- Home rows match the web app: Popular, New, Top rated, nine genres, a different mix each day

**Status:** Done in code; compiles and the unit tests pass; not run on a TV.

**Context:** the web app's new Home layout (docs/PARITY.md in the web repo) was missing on the Firestick: one merged top row plus every genre, the same first 100 titles for everyone, and titles you had already dealt with still shown.

**Changes:**
- For Cinemeta (and any addon with `top`, `year` and `imdbRating` catalogues) Home is now Popular, New (this year's releases) and Top rated, each movies and series together, then only Action, Comedy, Drama, Thriller, Horror, Sci-Fi, Crime, Animation and Documentary (`StremioAddonProvider.rankedHomeSections`). Other addons keep the old layout. The other genres stay on the Movies and TV Shows pages.
- Each row reads a different page of its ranking (mostly page 1, sometimes 2 or 3; New 1 or 2) chosen by account + day, and is reshuffled gently favouring better ranks (`HomeVariety.kt`: same maths as the web `homeVariety.ts`), so rows are steady all day and differ tomorrow.
- Titles that are watched, in My List or rated (Like / Not for me) are left out of the catalogue rows (`HomeViewModel.applyPreferences`); they stay in My List and Continue Watching and still feed Picked for you. A title still shows in only one row.
- Row order (`HomeRowPreferences.applyOrder`): New and Top rated that the person has not placed go above the rows they chose (after any Popular / New / Top rated they placed); once moved in Settings they stay where put. Default priority is now popular, new, top rated.
- `StremioAddonClient` and its `fetchCatalog` are `open` so tests can use a fake.

**Tests performed:** `HomeVarietyTest` (11): steadiness, day/person change, no title lost, rank favouring, page odds, curated genres, the three row-order cases, Cinemeta's rows through the real manifest and a fake client (titles and order, New asks for a year, one title per row, different page and order on other days, same all day). The full unit suite passes. NOT run on a TV: how Home looks and loads with the new rows is unverified.

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-107 -- Titles removed from "Picked for you" sync across devices (server)

**Status:** Done in code and backend tests; not deployed. The migration (`0026_picked_dismissals.sql`) runs with the normal migration step when the server is deployed. Nothing changes in the Firestick app: this is for the web app (which hides a removed pick for 5 days) and, later, the phone and Firestick.

**Context:** a title removed from the web app's Picked for you row was remembered in that one browser only, so another device kept showing it. The backend had no place for it: `movie_feedback` is taste (Like / Not for me) and a removal must not count as taste.

**Changes:**
- New table `picked_dismissals` (account, profile, title, when it was removed) and `GET /user/picked-dismissals?profileId=` / `POST /user/picked-dismissals`, the same shape as `/user/feedback` (`pickedDismissalService`, `routes/pickedDismissals.ts`, `schemas/pickedDismissals.ts`). `POST` is last-write-wins on the client's own timestamp and returns the current state; `GET` returns the last 30 days; older rows are dropped when a new one is saved.
- A removed profile takes its removals with it (`picked_dismissals` added to the profile library tables).

**Tests performed:** `tests/picked-dismissals.test.ts` (6: sign-in required, stores and returns on another device, later removal wins and an older one gets the current state back, per profile and per account, 30-day cut-off and tidy-up, bad bodies rejected); `tests/profiles.test.ts` extended (removals deleted with a profile, `main` untouched); `tests/feedback.test.ts` and `tests/profiles.test.ts` pass against a local Postgres; `tsc --noEmit` clean. Checked end to end with the web app on this server (a removal made in one browser is gone from Picked for you in a second browser signed in to the same account). The whole backend suite was run (see below). Not run on a TV or phone.

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-108 -- The developer panel can count who is online and who is watching (server)

**Status:** Done in code and backend tests; not deployed. The migration (`0027_devices_last_progress.sql`) runs with the normal migration step when the server is deployed. Nothing changes in the apps.

**Context:** the developer panel showed activity over 7 days but not who is using ArcTV right now.

**Changes:**
- `GET /admin/summary` now also returns `live`: `online` and `watching`, each `{ users, byPlatform }` (distinct accounts, in total and per platform; an account on two platforms counts once in the total), plus the two windows used (`onlineWindowSeconds` 300, `watchingWindowSeconds` 45).
- Online = a live session made any request in the last 5 minutes (every signed-in request already stamps `sessions.last_used_at`). It means "active", not "has the app open": an idle app that makes no requests drops out after 5 minutes.
- Watching = the device saved playback progress in the last 45 seconds. `POST /user/watch-progress` now stamps `devices.last_progress_at` with the server's clock when the report is not the closing "finished" one (the apps report about every 15 seconds while playing), so a device with a wrong clock cannot skew it. Counts only, never titles.

**Tests performed:** four new tests in `tests/admin.test.ts` (online window and per-platform split, one account on two devices counted once, watching = recent progress and not a finished report, a stopped device, or a revoked device, and the server's clock is used rather than the device's); the full backend suite passes against a local Postgres (23 files, 266 tests); `tsc --noEmit` clean. Not run on a TV or phone.

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-109 -- Removing a title from Continue Watching no longer marks it watched (server)

**Status:** Done in code and backend tests; not deployed. No migration. The web app uses it; the Firestick and phone apps still remove with a "finished" report and are unchanged.

**Context:** the only way the server could take a title out of Continue Watching was a progress report with `completed: true`, which also records the title as finished (it then counts as watched and as a finished title for "Picked for you").

**Changes:**
- New `DELETE /user/continue-watching` (`playbackProgressService.removeFromContinueWatching`): soft-deletes the Continue Watching row with its position reset to 0 and resets the position of the title's unfinished `watch_history` entries to 0, in one transaction. Finished entries are untouched, so removing never un-watches or watches anything. Last-write-wins on the client's own `updatedAt`; per profile; answers the row's current state, or 204 when there never was one. Watching the title again simply creates a new entry from the new position.

**Tests performed:** `tests/continue-watching-remove.test.ts` (7: sign-in required; removed without being marked watched and position forgotten; a later playback starts fresh; finished episodes kept and only unfinished ones reset; an older removal loses to a newer playback; 204 for a title never watched and an unknown profile is 404; bad requests 400). The full backend suite is run before merging (see the merge note). Not run on a TV or phone.

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-110 -- Firestick: Picked for you takes TV shows, removed picks and Continue Watching removals sync, and a Recommendations tab

**Status:** Done in code; compiles, and the unit tests below pass; not run on a TV. The first two items need the server changes that are already on `main` (`DELETE /user/continue-watching`, `/user/picked-dismissals`) to be deployed: until then the app keeps working and queues what it could not send.

**Context:** the web app gained four things (docs/PARITY.md in the web repo) that the Firestick lacked. Each is done here in the way the TV works (remote, one scrolling list per Settings tab, the app's own stores and outboxes), not copied screen for screen.

**Changes:**
- **Remove from Continue Watching no longer marks the title watched.** The card menu used a "finished" progress report, which also recorded the title as finished. `ContinueWatchingSyncRepository.removeEntry` now drops the local entry at once and calls the new `DELETE /user/continue-watching` (`PlaybackProgressApiClient.removeContinueWatching`), so the server forgets the position and playing it again starts from the beginning. A removal that cannot be sent waits in its own outbox (`mango_continue_watching_removals`), drops any queued progress report for the same title, keeps the title hidden through a pull, and is retried with the other queues.
- **Removed picks are hidden for 5 days, then the algorithm decides again, and they sync.** `PickedStateRepository` keeps a time per removal (`removedAt`; the old plain list of ids is kept, each starting its 5 days when first read), drops expired ones, and saves each removal on the account through `PickedDismissalsApiClient` (`/user/picked-dismissals`): pushed at once, queued in `mango_picked_dismissals_pending`, merged on login/launch (later removal wins, one only this device has is sent up), retried by SyncManager / ProfileSwitcher / AccountSwitchCoordinator like Like / Not for me.
- **Picked for you takes TV shows.** Shows in My List or rated now count as signals, shows from the Home rows are candidates, and their details are looked up as shows (`MovieRef` and `Candidate` carry the type). Like / Not for me appear for shows in the card menu and on the details page; `FeedbackEntry` keeps the type (and the poster, on this device) and the feedback sync no longer drops show rows.
- **Settings > Recommendations (Plus).** Two tabs of rated titles (OK on a poster removes its rating), what shapes your picks with the points each kind of title adds (counted the way the engine counts, `RecommendationSummary`), the notes on the 60-title limit and the three-signal minimum, how it works, and Reset preferences with a confirm step. Sidebar widened from 230 to 252 dp so "Recommendations" fits.

**Tests performed:** `RecommendationSummaryTest` (5: counts and points, a rated title counts once, the three-signal and one-positive rule, the 60-title limit, the points wording), `PickedRemovalTest` (3: the 5-day cut-off to the minute, each removal's own time, the old list of ids), two new `RecommendTest` cases (a show can be picked from a movie taste and is looked up as a show; a liked show shapes the taste like a liked movie), `RecommendationsScreenshotTest` (the tab composes with its tabs and point lines, and Reset asks first and then clears all seven ratings, movies and shows alike); the existing recommendation tests still pass. A desktop render of the new tab was looked at. NOT done: no test drives `removeEntry`, the removal outbox, `PickedStateRepository`'s sync or the new API client against a server or fake (they need a Context and an auth session); not run on a Fire TV.

**Issues discovered:** the sidebar row for "Recommendations" wrapped at 230 dp.

**Issues fixed:** that, by widening the sidebar.

## Post-Milestone-111 -- Firestick: the poster (long-press) menu is laid out like the web app's

**Status:** Done in code; compiles, and the unit tests below pass; not run on a TV.

**Context:** the web app's poster menu was redesigned (docs/PARITY.md in the web repo). The Firestick's was a poster beside a long list of equal rows.

**Changes:**
- `CardActionsMenuOverlay` keeps the state, focus and actions and hands them to a new stateless `CardActionsMenuPanel`: a small poster with the title beside it, one big Play (or "Resume from 25m") button that takes focus first, a two-by-two grid of My List / Watched / Like / Not for me (the two Plus rows only for Plus members; a set state shows a lighter cell), a divider, then Remove from Picked for you, View Details, Remove from Continue Watching and Choose Source (View Details and Choose Source with a chevron). Every action does what it did before, and the menu still closes after each. Sized to fit the 540 dp screen with every row showing.
- Not part of this change (still open in docs/PARITY.md): the menu staying open after a press, and the backdrop and logo at the top.

**Tests performed:** `CardActionsMenuScreenshotTest` (3: the full Plus menu with Resume, a set My List and a Like composes with its labels; the free menu has no Like / Not for me / Remove from Picked; every button reaches its own action, nine of them). The existing unit tests still pass. A desktop render of the menu was looked at. NOT done: D-pad navigation between the grid cells and the rows is not tested (it uses the app's normal focus search), and not run on a Fire TV.

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-112 -- Firestick: the poster menu stays open after My List, Watched, Like and Not for me, and has the title's backdrop and logo on top

**Status:** Done in code; compiles, and the unit tests below pass; not run on a TV.

**Context:** the last two open items of the web app's poster menu redesign (docs/PARITY.md in the web repo), after the layout (Post-Milestone-111).

**Changes:**
- **Stays open.** My List, Watched, Like and Not for me no longer close the menu; the button that was pressed shows it. A set state has a teal fill and outline, a bold label and a tick (or filled thumb): "In My List" / "Add to My List", "Watched" / "Mark as watched", Like, Not for me. Pressing it again undoes it, and Like and Not for me still switch each other over. A guest, who is sent to sign in instead, has the menu closed so it does not sit in front of the sign-in. Everything else (Play, Remove from Picked for you, View Details, Remove from Continue Watching, Choose Source) closes it as before.
- **Backdrop and logo.** When the title has a backdrop, the top of the menu is that picture across the full width, fading into the card, with the title's logo over it at the bottom left (`MenuBanner`). With no logo, or one that fails to load, the title shows as bold text; with no backdrop it is the small poster with the title beside it, as before.

**Tests performed:** `CardActionsMenuScreenshotTest` now has 6 (the earlier three, now expecting the new labels; a backdrop with its logo; a backdrop with the title as text and every state set; and a test that My List and Watched labels flip when pressed and flip back when pressed again). The full unit suite passes and the debug app builds. A desktop render of each variant was looked at. NOT done: the "stays open" behaviour itself lives in the overlay's own actions (they no longer call dismiss) and is not exercised by a test, because it needs the app's repositories; D-pad navigation was not tested; not run on a Fire TV. In the screenshot test the pictures needed the clock moved on, because they fade in.

**Issues discovered:** none in the app. (The screenshot test needed extra frames and clock time before the pictures showed.)

**Issues fixed:** none.

**Follow-up (same entry):** the backdrop is now 190dp tall, cropped like the web app (centre, a quarter of the way down) with the web's darker fade so the faces and artwork sit centred and the logo or title stays readable. Menu screenshot tests re-run and pass; full suite not re-run after this tweak, not run on a Fire TV.

## Post-Milestone-113 -- Firestick: the poster menu is narrower and shorter

**Status:** Done on branch `claude/firestick-menu-shape`, not merged.

**Context:** The menu was too wide and, with a backdrop and the Picked-for-you rows, filled about nine tenths of the screen's height.

**Changes:** Width 560dp to 440dp, backdrop 190dp to 160dp, smaller logo, smaller Play and button padding, tighter rows, and a smaller poster in the no-backdrop header.

**Tests performed:** The six menu screenshot tests re-run and pass, and desktop renders were looked at (backdrop with logo, and the no-backdrop Picked-for-you menu). NOT done: the full unit suite, a debug build, a run on a Fire TV, D-pad focus checks.

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-114 -- Firestick: the poster menu keeps the D-pad inside it, Home remembers its place better, and the Recommendations tab is easier to move through

**Status:** Done on branch `claude/firestick-menu-focus`, not merged.

**Context:** Pressing Up past the menu's Play button moved focus onto the nav bar and rows behind it; after using the menu and coming back, focus went to the hero's Play button instead of the Picked for you poster; and the Recommendations tab's text sections could not be reached with the remote.

**Changes:**
- Poster menu: the overlay is now a focus group that cancels any focus move out of it.
- Home: the restore of the remembered poster now waits for the rows to load if they were not there yet, and tries a second time if the poster was not placed on the first frame.
- Recommendations tab: each block of reading (what shapes your picks, each how-it-works step, the notes, the reset text) is focusable so Down steps through and scrolls; Left from the first poster, the blocks and the reset buttons goes back to the settings list.

**Tests performed:** The full unit suite passes and the debug app builds (the Recommendations screenshot test now scrolls the lazy list to the reset block first). NOT done: any of this on a Fire TV or the emulator, so the focus trap and the Home restore are untested in practice. The Home restore change is a best guess at the cause: I could not reproduce it here.

**Issues discovered:** none beyond the above.

**Issues fixed:** the three focus problems above, as far as can be said without a device.

## Post-Milestone-115 -- Firestick: closing the poster menu puts the cursor back on the poster, not the hero's Play button

**Status:** Done on branch `claude/firestick-menu-back-focus`, not merged.

**Context:** Pressing Back on the poster menu (or closing it after Like / Not for me) left the cursor on Home's hero Play button instead of the poster it was opened from.

**Changes:** Closing the menu no longer asks the poster for focus while the menu is still on screen; the overlay does it two frames after the menu has gone. If that poster no longer exists (a pick rated away or removed), Home puts focus on the poster now at the same place in the same row. Leaving for View Details, Play, Choose Source or a sign-in prompt skips this.

**Tests performed:** The full unit suite passes and the debug app builds. NOT done: any of this on a Fire TV or the emulator. The cause is inferred (focus requested mid-removal falls back to the first thing on the page), not reproduced, and a poster that only leaves the row after the menu has closed is not covered.

**Issues discovered:** none.

**Issues fixed:** none confirmed on a device.

## Post-Milestone-116 -- Firestick: the one-time "Everything in Arc TV Plus" welcome popup

**Status:** Done on branch `claude/firestick-plus-welcome`.

**Context:** The web app greets Plus members once with a tour of what Plus includes. The Firestick had no equivalent (parity row of 2026-10-10).

**Changes:**
- A new popup on Home for Plus members (signed in, not a kids profile), four short lines (Picked for you, Up to 5 profiles, Smart source picking, Your stats) and "See my Plus settings" / Close. Shown about 4 seconds after landing on Home, once per account on this device (same tour id as web, so a revised tour shows once more); waits while the older "torrents" pop-up is up. "See my Plus settings" opens Settings on the Plus settings tab.
- (An emulator-only "show on every launch" rule was added with it and removed again at the user's request: it is now once per account everywhere.)

**Tests performed:** New unit tests for when it is due (once, not twice per launch, the emulator rule) and for both buttons reaching their action. The full unit suite passes and the debug app builds. A desktop render of the card was looked at. NOT done: running it on the emulator or a Fire TV, so the 4-second timing, the dialog focus and the emulator detection are untested in practice.

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-117 -- Firestick: the Plus invitation card matches the Plus member popup's size and spacing

**Status:** Done on branch `claude/firestick-welcome-no-emulator-force`, not merged.

**Context:** The invitation for people without Plus was a smaller card than the Plus member popup.

**Changes:** The invitation card is now the same width (380dp), padding and row spacing as the member popup; its words and buttons are unchanged. The card was pulled out of its dialog so a test can draw it. Also removes the emulator "show on every launch" rule from Post-Milestone-116.

**Tests performed:** The full unit suite passes and the debug app builds; new test for the invitation's three buttons; a desktop render of both cards side by side was looked at. NOT done: a run on the emulator or a Fire TV.

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-118 -- Firestick: the Plus member popup shows once ever; the Plus invitation comes back every 5 days

**Status:** Done on branch `claude/firestick-welcome-no-emulator-force`, not merged.

**Context:** The member popup was remembered per account (and per tour version), and Close on the invitation hid it for a week.

**Changes:** The Plus member popup is now remembered once for the whole device (any account, surviving sign-out): after it has been closed or followed once it never shows again. The invitation's Close / "Take me there" snooze is 5 days instead of 7; "Don't show me again" still ends it for good. A different tour id no longer brings the member popup back. (This differs from web, which snoozes for a week and re-shows a revised tour.)

**Tests performed:** The full unit suite passes and the debug app builds (the rules test now checks the 5-day snooze, the welcome test checks once ever). NOT done: a run on the emulator or a Fire TV. The same account on a second device sees the member popup once there, because nothing is stored on the server.

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-119 -- Firestick: the Plus status card in Settings shows a white outline when selected

**Status:** Done on branch `claude/firestick-plus-card-focus`, not merged.

**Context:** The card at the top of Settings > Arc TV Plus ("You have Arc TV Plus ...") takes focus (it is where focus lands and lets the remote step back up) but its outline was transparent, so nothing showed it was selected.

**Changes:** The card's focus border is now the same white as the other rows in that tab.

**Tests performed:** The full unit suite passes and the debug app builds. NOT done: looking at it on the emulator or a Fire TV (no render of this screen was made).

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-120 -- The Plus free trial is for new yearly subscribers only (server and Firestick)

**Status:** Done on branch `claude/trial-yearly-only`, not merged or deployed.

**Context:** The 5-day Plus free trial was offered on both the monthly and the yearly plan. It should be for new yearly subscribers only.

**Changes:**
- Server: `POST /plus/checkout` only sets the trial (and its metadata) for the yearly plan, still only for an account that has never had Plus. Monthly and Lifetime checkouts have no trial. `trialDays` in the status is still the offer on the account (it now applies to the yearly plan only).
- Firestick: only the yearly plan card shows the trial (button, "5 days free" pill, checkout page); monthly shows its normal wording; the "How to subscribe" and footer text say the trial is for yearly.

**Tests performed:** The whole server suite passes (273 tests, against a local Postgres), including a new check that monthly gets no trial even for a new account and that yearly does. The Firestick unit suite passes and the debug app builds. NOT done: a real Stripe checkout, or the Firestick on a device.

**Issues discovered:** a subscription already started on a monthly trial keeps its trial; nothing here changes existing subscriptions. The server must be redeployed for the change to take effect (older app versions would show "free trial" on monthly until updated, though Stripe will no longer give it).

**Issues fixed:** none.

## Post-Milestone-121 -- Developer panel: the summary carries daily user growth

**Status:** Done on branch `claude/admiring-keller-jxwjw7`, not merged or deployed.

**Context:** The web developer panel is getting a live graph of how the number of users grows. It needs one point per day.

**Changes:** `GET /admin/summary` now also returns `userGrowth`: the last 180 days (`GROWTH_DAYS`), one point per day ending today (UTC), each `{ date, newUsers, total }`, where `total` is the running number of accounts that still exist. Days with no sign-ups are listed too, so the chart has no gaps; accounts older than the window are the starting total; deleted accounts are counted on no day. `buildGrowth` builds the series from a baseline and per-day counts and is pure, so it is tested without a database.

**Tests performed:** The admin suite passes (16 tests, against a local Postgres), including a new check of the series builder and one that the summary's last point equals the user count and leaves out an account over a year old from the daily counts and a deleted one entirely; `tsc --noEmit` is clean. NOT done: the web panel against a deployed backend.

**Issues discovered:** the series is built from `created_at`, so deleting an account removes it from every day's total (the graph shows how many current accounts had signed up by then, not the historic count). The server must be redeployed before the panel can show the graph; until then the panel hides it (the web client treats `userGrowth` as optional).

**Issues fixed:** none.

## Post-Milestone-122 -- Developer panel: web users counted by system

**Status:** Done on branch `claude/web-systems`, not merged or deployed.

**Context:** The web developer panel is getting a card (and a user-list filter) showing how many web users are on Android, iOS, macOS, Windows and so on. The web app already saves a device name like "Chrome on Android (Web)" when someone signs in, so the system can be read from it.

**Changes:** `GET /admin/summary` also returns `webSystems`: `{ system, users, devices }` per operating system for signed-in web devices only (platform `web`, not signed out, account not deleted), most people first; a name without a system counts as "Other". `GET /admin/users` accepts `webSystem` (letters, digits and spaces, up to 30) and returns only people with a web browser on that system.

**Tests performed:** The admin suite passes (17 tests, against a local Postgres), including a new check that only web devices are counted per system, that the user list filters by one, and that a malformed value is refused with 400. A `tsc` type check is clean. No Android or Gradle build is involved. The server must be redeployed; until then the web panel simply leaves the card out.

**Issues discovered:** the system comes from the cosmetic device name, so a browser that hides its user agent counts as "Other". Phones asking for the desktop site count as the desktop system.

**Issues fixed:** none.

## Post-Milestone-123 -- Playback health: how each viewing ended, reported to the developer panel

**Status:** Done on branch `claude/playback-health`, not merged, released or deployed.

**Context:** Many users' Continue Watching showed titles stopped a few seconds in. It couldn't be told whether people were leaving because playback failed (a device that can't decode a source, a black screen, no audio, constant buffering) or for other reasons (trying several sources, sampling). The panel only counted hand-offs to another player, not how ordinary viewings ended.

**Changes:**
- Server: `migrations/0028_playback_outcomes.sql` adds `playback_outcomes` (device model, player, resolution, codec, HDR, time to first picture, time actually played, outcome, error text, how many sources were tried; no title, content id or stream address). `POST /user/player-events/playback` stores one row per viewing (any signed-in user; fire and forget). `GET /admin/summary` now returns `playback`: viewings, people, early exits (short / error / never started), the median time to the first picture, viewings that were not the first source tried, and the same split by device model, player and quality. Rows older than 90 days are cleared now and then by the report endpoint.
- App: `PlaybackHealthTracker` (`ui/player/PlaybackHealth.kt`) is created for each viewing, fed from VLC's events and the built-in player's phases, and reports once as the player closes: "ok" (played 30 s or more, or to the end), "short" (left sooner after the picture appeared), "error" (the player failed first) or "never_started". `SourceAttempts` counts sources opened for the same title in a sitting. Reports are best-effort and never get in the way of playing.

**Tests performed:** The whole server suite passes (280 tests, against a local Postgres), including new checks that the endpoint refuses nonsense, stores nothing about what was watched, and that the summary splits by device, player and quality and is hidden from non-admins; `tsc` is clean. The app change could not be built here (no route to `dl.google.com`, and Maven Central rate-limited the Kotlin build); the new `PlaybackHealthTest` unit tests (outcome rules, pause handling, double finish, HDR label, sources tried) and the compile are left to the Build workflow. The app code was re-read and its braces and parentheses checked. Not run on a device. The reports only appear once an app release containing this is installed, and the server needs redeploying and migrating first.

**Issues discovered:** a viewing is only reported when the player screen closes, so if the app is killed mid-playback (the Home button followed by Android reclaiming it) that viewing is not reported. Time played counts playing time and ignores buffering pauses inside VLC.

**Issues fixed:** none.

## Post-Milestone-124 -- Picking a source plays that exact source (fixes "This source is no longer available" with some addons)

**Status:** Done on branch `claude/source-handoff`, not merged, released or deployed.

**Context:** A user of an addon that changes its source ids on every request got "Something went wrong: This source is no longer available." for every source, and nothing showed in their Continue Watching because nothing ever played. The player screen did not use the source the person had picked: it asked every addon for its sources again and looked the pick up by its id (an id made from the source's address, or its name when it has none). An addon that gives out new ids or addresses on every request, as some addons do, was never found the second time, and the fallback ("the last source for this title") only exists after something has played.

**Changes:**
- `StreamHandoff` (`data/player/StreamHandoff.kt`) carries the picked source from the source list (a click, or Smart source picking) to the player in memory. `PlayerViewModel.load` uses it when it is the pick with that id and then does not ask the addons again, which also starts playing sooner. A resume from the details page, which only has the remembered id, still looks it up as before.
- The three ways a viewing can end before any player opens (details did not load, the source could not be found, no sources for the next episode) are now reported to the playback health card as "never started" with the engine "none" (server: `migrations/0029_playback_outcomes_engine_none.sql`, the schema accepts "none").

**Tests performed:** Server suite for the player-events endpoint passes against a local Postgres (9 tests, including a viewing with the engine "none"); `tsc` is clean. The app change could not be built here (no route to `dl.google.com`): the new `StreamHandoffTest` and the compile are left to the Build workflow, and the code was re-read with braces and parentheses checked. Not run on a device or against an affected addon: the cause comes from reading the code and the screenshot, not from reproducing it.

**Issues discovered:** the id of a source is a hash of its address, so any addon that changes addresses between requests breaks anything that finds a source again by id. Resume from the details page (and the next episode's own pick) still match by remembered id, then by release name, so they are better but not immune.

**Issues fixed:** the failure above.

## Post-Milestone-125 -- A "not ready yet" slate from a debrid addon is recognised, not played as the title

**Status:** Done on branch `claude/source-handoff` (with Post-Milestone-124), not merged, released or deployed.

**Context:** Picking a source that isn't cached on the person's debrid service made an addon answer with a short video saying "Not ready yet ... MEDIA_NOT_CACHED_YET". The player treated it as the title: it played for a few seconds, left a short Continue Watching entry and, when it ended, counted as finishing the title.

**Changes:** `isPlaceholderVideo` (`ui/player/PlaceholderVideo.kt`): a source whose length is under two minutes and under a tenth of the title's known runtime (runtime at least 10 minutes) is a placeholder. Both players check it as soon as the length is known (VLC's length event, the built-in player's ready state): playback pauses, the error screen says the source isn't ready yet and to try again or choose another, nothing is saved as progress and its end doesn't count as finished (`PlayerViewModel.onPlaceholderVideo` guards `reportProgress`; Try Again judges the source afresh, so once the file is ready it plays and saves normally). The playback health card counts it as an error ("placeholder video"). Without a known runtime nothing is assumed.

**Tests performed:** Not built here (no route to `dl.google.com`); the new `PlaceholderVideoTest` and the compile are left to the Build workflow. Code re-read, braces and parentheses checked. Not run on a device or against an affected addon

**Issues discovered:** Some addons' own names for uncached sources are not read (only the `[RD+]`-style tag is), so such sources still show no "not cached" warning and Smart source picking can still choose one; it needs a sample of the addon's source names.

**Issues fixed:** the slate playing as the title, and a possible false "watched".

## Post-Milestone-126 -- Subtitles from addons in the VLC player

**Status:** Done on branch `claude/project-thread-9iakkh`, not merged or released.

**Context:** The player only offered the subtitle tracks inside the video file. Addons that offer subtitles (the Stremio protocol's "subtitles" resource) were never asked. The phone app already had this; this ports it.

**Changes:**
- `AddonSubtitles.kt` / `SubtitleFinder.kt` / `StremioAddonClient.fetchSubtitles` (same as the phone app): every enabled addon whose manifest lists a "subtitles" resource (honouring its types and id prefixes) is asked `/subtitles/{type}/{id}.json`, with the release or file name as a `filename` extra. Answers are reduced to files with a web address, one per address, preferred language first.
- VLC player: the Subtitles menu lists the file's own tracks then the addons' files ("English · Addon name"); choosing one loads it next to the video (`MediaPlayer.addSlave`). With subtitles on and a preferred language, when the file has no subtitle of its own selected, the addons' file in that language is loaded once. The Subtitles control also shows when only addon files exist.

- The server now adds the official OpenSubtitles addon (`opensubtitles-v3.strem.io`) to every profile once, new and existing, whatever app version asks (`addonService.seedSubtitlesAddon`, table `subtitles_addon_marks`, migration 0030). The mark is written either way, and a row for the addon that was removed (even before this existed) counts as a decision, so a removal sticks on every device. The app only reads it from the account's addon list; there is no per-device install. `AddonRepository.isJustDefaultAddon` ignores the OpenSubtitles row.

**Server tests:** `npm test` in `server/` against a local Postgres: 285 pass, including new `addon-subtitles-seed.test.ts` (added for a new and an existing account, not twice, a removal sticks, an earlier install or removal is respected). The older addon tests were adjusted to ignore the extra row.

**Tests performed:** Not built here (no route to `dl.google.com`). The ported `AddonSubtitlesTest` and the compile are left to the Build workflow. Code re-read; not run on a device.

**Issues discovered:** the built-in (Media3) player does not use addon subtitles yet (its list is fixed when playback starts); only the VLC player does, as on the phone app.

**Issues fixed:** none.

**Subtitle languages:** Serbian, Croatian, Bosnian and Macedonian (sr, hr, bs, mk) are added to the Settings > Subtitles language list, and their three-letter codes (srp, hrv, bos, mkd) are recognised when matching addon subtitles and subtitle file names. Not built or run here.

## Post-Milestone-127 -- Subtitle size and colour (Fire TV / Android TV)

**Status:** Done on branch `claude/tv-subtitle-style`, not merged or released.

**Context:** The apps had no say over how subtitles look: size and colour were whatever the player defaulted to. The phone app gained Settings > Subtitles > Size and Colour with a preview; this ports it (the TV's Subtitles settings screen was the same screen).

**Changes:**
- `ui/player/SubtitleStyle.kt` (same as the phone app): `SubtitleSize` (small, medium, large, extra large) and `SubtitleColor` (white, yellow, cyan, green) with the numbers each player needs, and `subtitleVlcOptions`. `DevicePlayerPrefs` keeps both on this device (defaults medium and white).
- Settings > Subtitles: Size and Colour lists (focus rows, selected one ticked) above the language list, with a preview pinned beside them (not in the list, so it stays in view while the focus moves down the rows and each choice shows at once). The preview is a 16:9 frame with a real frame from the open film Tears of Steel (CC-BY, Blender Foundation; credited under it), the sample two-line subtitle sized as the same share of the frame's height the players use, updating as you move through the choices. It sits in a 320dp column on the right, so the choices keep the rest of the pane.
- VLC player: `--freetype-rel-fontsize` and `--freetype-color` are added when VLC is created, so a change applies from the next video started. Built-in player: `PlayerView`'s subtitle view gets the text size (share of the picture's height) and the colour, with a dark outline kept.

**Tests performed:** None run here (no route to `dl.google.com`); the `SubtitleStyleTest` unit tests (copied from the phone app) and the compile are left to the Build workflow. Code re-read. Not run on a TV: the VLC option values are VLC's documented ones and are untested on a device, so the sizes may need adjusting after a look on a TV.

**Issues discovered:** a change takes effect from the next video, not the one playing, because VLC reads these when it starts. The preview picture adds about 80 KB to the app.

**Issues fixed:** none.

## Post-Milestone-128 -- A setting changed on this device is no longer flipped back by an older one on the account

**Status:** Done on branch `claude/tv-subtitle-toggle`, not merged or released.

**Context:** Turning Subtitles on in Settings instantly switched it back off. Settings are sent to the account stamped with the device's own clock, and the account keeps the write with the later timestamp (`WHERE EXCLUDED.updated_at > user_settings.updated_at`). When the account holds a later time than the change was stamped with (this device's clock behind, or another device's clock ahead), the change is refused and the answer carries the old values, which `applyRemote` then wrote straight back over what the person had just pressed.

**Changes:**
- `SettingsSyncRepository` remembers the latest settings time the account has reported (from a pull or any push answer) and stamps a change with `SettingsStamp.next(now, thatTime)`: now, but never at or before it.
- When the answer still shows the account kept a later write (`SettingsStamp.refused`), the change is sent once more stamped after the account's time and that answer is applied instead, so a change the person has just made wins. `SettingsStamp.kt` holds the two small rules.
- The same code is in the phone app, which gets the same change.

**Tests performed:** None run here (no route to `dl.google.com`); the new `SettingsStampTest` unit tests and the compile are left to the Build workflow. Code re-read, braces and parentheses checked. The cause is read from the code and the server query, not reproduced on a device, so it is the likely cause rather than a confirmed one.

**Issues discovered:** the same last-write-wins-by-device-clock rule is used by the other synced lists (My List, Continue Watching, addons, feedback), so a badly wrong clock can affect those too; only Settings is changed here. A change made while offline is queued with its original stamp and is still subject to the rule when it is sent later.

**Issues fixed:** a setting flipping back right after it was changed.

## Post-Milestone-129 -- Subtitle languages listed A to Z

**Status:** Done, on main.

**Context:** The subtitle language list (Settings > Subtitles) was in a hand-picked order. It is now System Default, English, then the other languages A to Z (the web app and the Mac app got the same change).

**Changes:** `SubtitleLanguageOptions` is built as System Default, English, then the rest sorted by label, so a language added later lands in the right place by itself. New test `SubtitleLanguageOptionsTest`.

**Tests performed:** None run here (no route to `dl.google.com`); the new test and the compile are left to the Build workflow. Code re-read.

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-130 -- Watched ticks, progress bars and "Mark watched" on episodes (Fire TV / Android TV)

**Status:** Done, on main. Not compiled here (see below).

**Context:** The show page's episode cards said nothing about what had been watched, and there was no way to mark an episode or a season watched; the web, phone and Mac apps have both, and Play there starts the next unwatched episode.

**Changes:**
- `EpisodeHistoryRepository` (`data/history`): `episodeStatuses` turns watch-history rows into one `EpisodeStatus` per episode (finished, or how far in; an episode never started has none), `nextEpisodeAfterWatched` finds the episode after the furthest one watched (a caught-up season moves on to the next; none when nothing is watched), and `statuses()` reads the profile's history (`GET /user/history`, up to 25 pages of 200). `DetailViewModel` holds the result as `episodeStatuses`, reads it when the page opens and again whenever the page comes back into view (an episode may have just finished), and keeps the page's own marks on top.
- Episode cards: a green tick on a finished episode's picture, a progress bar along the bottom of one part-way. Holding OK on an episode opens a small menu (`EpisodeActionsDialog`): Play, Mark as (not) watched, Mark season as (not) watched. Focus moves into the menu a moment after it opens, and the menu ignores OK/Enter until the key that opened it has been let go (its release, or a short quiet spell if the release went to the card underneath), so the held key's repeat and release are not pressed on the first row (which used to jump straight to the source picker).
- `ContinueWatchingSyncRepository.setEpisodeWatched` (the same as the phone app): watched is a finished report for the episode (a completed row in the watch history); not watched writes it back to the start. The account has one Continue Watching pointer per show and a finished report clears it, so the episode the person is partway through is put back afterwards (or, when un-marking with nothing to put back, the pointer is cleared). The steps run in order in one coroutine, each stamped a millisecond after the last. `reportProgress` and `removeEntry` were split into suspend helpers (`deliver`, `removeNow`); their behaviour is unchanged.
- Play (and the season list's opening season) uses the episode after the furthest one watched, with Continue Watching still first and the first episode when nothing is watched.

**Tests performed:** None run here (no route to `dl.google.com`); the new `EpisodeStatusesTest` and the compile are left to the Build workflow. Code re-read, braces and parentheses checked. Not run on a TV: how the hold-OK menu feels with a remote, and whether the marks reach the account, were not tried.

**Issues discovered:** the account has no "forget this episode" call, so marking not watched stores the episode as not finished at the start (it still counts as an episode at 0 minutes in Your stats). A mark made while the TV is offline can be lost (one retry slot per show). An episode without a listed length is recorded as 45 minutes.

**Issues fixed:** none.

## Post-Milestone-131 -- The show page scrolls to the seasons, episodes and cast as one screen

**Status:** Done, on main. Not compiled here (see below).

**Context:** Pressing Down off the Play button scrolled the show page just far enough to reveal the focused item, which cut the episode row off at the bottom, and Down again to the cast cut the cast off.

**Changes:**
- The seasons / episodes / cast block of a TV show's page (`DetailScreen`) is now exactly one screen tall (`fillParentMaxHeight`, with the nav bar's height as top padding). As soon as focus moves into it the list scrolls that block to the top (`animateScrollToItem(1)`), so the season pills, the episode row and the cast are all in view at once; Up from the seasons returns to the Play screen as before (`returnToHero`).
- To fit three rows in the screen under the nav bar (about 468 dp on a 540 dp-high TV screen) `SeasonsSection` and `CastRow` take a compact layout here: smaller season pills (44 dp), tighter spacing and headings, 224 dp-wide episode pictures (16:9) with smaller title and description text, and the cast's existing compact avatars. The Play screen's own look is unchanged.

**Tests performed:** None run here (no route to `dl.google.com`). Code re-read, braces and parentheses checked. Not run on a TV: the heights were worked out from the layout code (about 440 dp of content in 468 dp), so on a screen shorter than that the last row could still be cut off, and the scroll animation was not seen.

**Issues discovered:** a show with a very long episode description or many rows of text can still push the cast down; the three rows are sized for the usual 540 dp-high TV screen.

**Issues fixed:** the episodes and cast being cut off when scrolling down the show page.

## Post-Milestone-132 -- Developer panel: web Download use

**Status:** Done, on main. Backend and web client written together; not run against a database or in a browser here (see below).

**Context:** There was no way to see how many people press Download on the web app, how many are stopped by the Plus popup, and how many go on to pick a file.

**Changes:**
- Migration `0031_download_events.sql`: `download_events` (user, kind `popup` / `opened` / `file`, movie or show, whether it was an episode, and for a pressed file its quality label and whether the debrid service had it cached). No title, content id, release name or file address is stored.
- `POST /user/player-events/download` (sign-in required, 204, same fire-and-forget shape as the other player events) and `downloadEventService` (`recordDownloadEvent`, `downloadsSummary`, with the same occasional clean-up of rows older than 90 days).
- `GET /admin/summary` gains `downloads`: for the last 7 days, people who tried / saw the popup / opened the panel / pressed a file, press counts, episode and uncached shares, and the top qualities.
- Web client (`ArcTV-Web`): the Detail page reports the three events; the developer panel shows a "Downloads" card under Playback health. A pressed file is the last thing the web app can know (the browser does the download), so it is counted as started. The web server's proxy only forwards allow-listed paths, so the report route is on that list (without it every report was refused with a 404 and the card stayed empty). The phone and Mac apps do not report yet.

**Tests performed:** `tsc --noEmit` on the server is clean; the web client's type check, lint and unit tests pass (`DownloadStats`, `DownloadPanel`). The new route tests in `player-events.test.ts` were written but not run: there is no database in this sandbox, so the Server CI run (migrate, `verify-schema`, tests) is the check. Not seen in a browser.

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-133 -- Developer panel: what each of a user's addons offers

**Status:** Done, on main. Not run against a database or in a browser here (see below).

**Context:** The developer panel listed a user's addons by name and host only, so it could not answer how a given addon would look in the apps: whether it adds Home rows, only gives sources or subtitles, or is a catalogue of a type the apps do not show (anime catalogues, for example).

**Changes:**
- `describeManifest` (`adminService`): reads the addon's stored manifest (`user_addons.manifest_json`, as the app sent it; nothing is fetched) and reports what it offers (catalogues, details, sources, subtitles), how many catalogues the apps use (movie and series only) and ignore (and their types), about how many Home rows the used ones make (one merged row plus one per listed genre, up to the apps' ceiling of 30), and any non-IMDb id prefixes (`kitsu:`, `mal:`), whose titles may not open or play. It is safe on a missing or odd manifest.
- `GET /admin/users/:id` returns that as `capabilities` on each addon. The manifest itself and the addon address are still never returned.
- Web (`ArcTV-Web`): under each addon in a user's detail, small pills for what it offers (for example "Home rows ≈4", "Sources") and short amber pills for ignored catalogue types ("78 AdultVideo catalogues not shown") or non-IMDb ids ("Other ids: kitsu, mal", naming the first three and counting the rest), with the full explanation on hover. Admin only; nothing user-visible changes.

**Tests performed:** `tsc --noEmit` on the server is clean and `describeManifest` was checked directly against the new cases (catalogue-and-stream addon, ignored anime catalogues with `kitsu:` ids, subtitles-only, and odd or missing manifests). The new `admin.test.ts` cases (including the user-detail check that no manifest or address is returned) were written but not run: there is no database in this sandbox, so Server CI is the check. The web type check, lint and all unit tests pass. Not seen in a browser.

**Issues discovered:** the row count is an estimate from the manifest, not what the app finally shows: Cinemeta-style addons use a different layout (Popular, New, Top rated and only wide-appeal genres), so their real row count is lower than the estimate.

**Issues fixed:** none.

## Post-Milestone-134 -- A launch check on Android emulators (workflow, run by hand)

**Status:** Written; first run pending. Nothing in the app changed.

**Context:** Two people reported the 0.5.0 Fire TV / Android TV app failing to install on a Mi Box 2, or opening and closing at once (still after clearing its data). There was no log, and a read of the 0.4.1 to 0.5.0 changes found no start-up crash.

**Changes:**
- `.github/workflows/launch-check.yml` (manual only, never publishes): for Android 6, 8, 9, 10 and 14 emulators it downloads the chosen release APKs (default `v0.5.0 v0.4.1`), installs each in turn, opens `MainActivity`, waits (25 s by default) and reports "OK", "CRASHED" with the first `FATAL EXCEPTION` or "INSTALL FAILED" with the installer's message, in the run summary, and keeps the full logcat per version as an artifact.
- `scripts/launch-check.sh`: the install, launch and check steps the workflow runs on each emulator.

**Tests performed:** The workflow YAML parses and the script passes `bash -n`. Not run yet, so whether the emulators boot on the runner and what they show is unknown. The emulators are x86_64, so they cover the app's Kotlin and Compose code on each Android version, not a 32-bit ARM box's own libraries or the Mi Box's hardware.

**Issues discovered:** none yet.

**Issues fixed:** none.

## Post-Milestone-135 -- The app closed on Android 6 and 7 as soon as Home loaded (java.time)

**Status:** Fixed on main; not released. Compiled and checked by the Build workflow, not by hand.

**Context:** Two people reported the 0.5.0 app failing to install on a Mi Box 2, and closing at once after opening (still after clearing its data). The new launch check (Post-Milestone-134) reproduced a crash on an Android 6 (API 23) emulator, in **both 0.5.0 and 0.4.1**: `NoClassDefFoundError: Failed resolution of: Ljava/time/LocalDate;` in `HomeVariety.seedFor`, called as Home loads. The same check on Android 8, 9, 10 and 14 emulators ran both versions without a crash.

**Changes:**
- `java.time` only exists from Android 8 (API 26), but the app supports Android 6 and up (minSdk 23). Home's daily variety (`HomeVariety`, from 0.4.0), the Cinemeta-style "New" row (`StremioAddonProvider`) and the stats screen (`WatchStats`, `WatchStatsRepository`) all use it, so Android 6 and 7 closed on the first Home load. Core library desugaring is now on (`isCoreLibraryDesugaringEnabled`, `coreLibraryDesugaring(desugar_jdk_libs 2.0.4)`), which brings `java.time` to those versions for all of it, including anything added later.
- Comments in `Iso8601` and `DetailHeroSection` that said desugaring was not set up are updated.
- The launch check workflow can also test a debug build (`build_run_id`), so a fix can be tried on the emulators before it is released.

**Tests performed:** None run here (no route to `dl.google.com`); the unit tests and compile are left to the Build workflow, then the launch check on the Android 6 emulator against the fixed debug build.

**Issues discovered:** the 0.4.0 and 0.4.1 releases have the same crash, so Android 6 and 7 devices have been unable to open the app since 0.4.0 (reports of "0.4 and 0.5" fit). The phone app shares the code and has the same problem. The Mi Box 2 "installation fails" report may be a separate problem and is not explained by this; it is still waiting on the reporter's details.

**Issues fixed:** the Android 6 and 7 start-up crash (pending the verification above).


## Post-Milestone-136 -- Developer dashboard: server numbers for the new Addons view and activity

**Status:** Done on main (backend); the web dashboard that reads it is in `ArcTV-Web`. Admin-only, so nothing for RELEASE_NOTES.md. Not deployed until the backend is redeployed.

**Context:** The developer panel was rebuilt as a dashboard (ArcTV-Web). Two parts of it need numbers the summary did not carry: how many people were active in the last day and 30 days, and what people have installed across every account.

**Changes:**
- `adminService.ts`: `activitySummary()` (`active1d`, `active30d`: distinct accounts with a signed-in device seen in that time) and `addonsSummary()` / `addonsFromRows()` (people with addons, with a debrid service and with an addon whose catalogues are all of a type the apps ignore; the 25 most-installed addon sites with their manifest's ignored types and non-IMDb id prefixes; people per debrid service). Only the host and the debrid service's name come out, never an address or key. Reading every stored manifest is the heaviest thing the panel does, so the addons numbers are reused for five minutes (`resetAddonsCache()` for tests).
- `summary()` returns them as `activity` and `addons`; both are optional on the web side, so an older backend just hides those parts.
- `docs/ADMIN.md` describes the new fields.

**Tests performed:** `tests/admin.test.ts` gains `addonsFromRows` cases (counts, no key leaks, empty) and a summary test for `activity` and `addons`. Run against a throwaway local Postgres 16 with all 31 migrations: the whole server suite passed (25 files, 295 tests) and `tsc --noEmit` is clean. No Gradle/Android build was involved (server only).

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-137 -- Developer dashboard: who is watching right now

**Status:** Done on main (backend); the web dashboard tab that reads it is in `ArcTV-Web`. Admin-only, so nothing for RELEASE_NOTES.md. Not live until the backend is redeployed.

**Context:** The dashboard's live strip only counted people watching. A new Watching tab lists them.

**Changes:**
- `adminService.watchingNow()` and `GET /admin/watching` (admins only, 404 for everyone else): one row per signed-in device that saved playback progress in the last 45 seconds (the same rule as the "watching" count), newest first, up to 200, with the account, platform, device name, app version, and what it is playing. The title, season and episode, position and profile come from the account's Continue Watching row saved closest to the device's last progress, only when within 3 minutes of it; otherwise they are null rather than a guess (finishing a title removes it from Continue Watching).
- `docs/ADMIN.md` describes the endpoint.

**Tests performed:** `tests/admin.test.ts` gains tests (someone playing is listed with title, platform and position; someone who stopped 50 seconds ago is not; a device is listed once even though every account has a profile called `main`; admins only). Run against a local Postgres 16 with all migrations: the admin tests pass (27) and `tsc --noEmit` is clean. The "listed once" test fails (4 rows instead of 1) with the join below put back to its first form. No Gradle/Android build was involved.

**Issues discovered:** the first version of the query joined `profiles` on the profile id alone. Profile ids are only unique per account (every account's own profile is `main`), so each device was repeated once for every account's `main` profile: on the real data one person showed up as 200 devices (the query's limit) with other people's profile names. Reported from the dashboard.

**Issues fixed:** the join now also matches the account (`pr.user_id = d.user_id`), and the dashboard shows one card per device even if the backend ever repeats one.

## Post-Milestone-138 -- Developer dashboard: who is trying to download, and a day-by-day view

**Status:** Done on main (backend); the Downloads view that reads it is in `ArcTV-Web`. Admin-only, so nothing for RELEASE_NOTES.md. Not live until the backend is redeployed.

**Context:** The Downloads card only had totals, and its funnel read as a sequence when popup (no Plus) and file list (Plus) are two separate paths. The dashboard now explains each number and shows who is trying.

**Changes:**
- `downloadEventService.downloadsDetail()` and `GET /admin/downloads` (admins only): the last 7 days per UTC day (popups, lists opened, files pressed), movies against shows, files cached against not, one row per person (plan, counts, the last action and when, the quality they pressed most; up to 100, most recent first) and the 60 latest events with the person. From the existing `download_events` rows (no migration); still no title, content id, release name or file address.
- `docs/ADMIN.md` describes it.

**Tests performed:** `tests/player-events.test.ts` gains a test (an admin who opened the list and pressed two files and an account that only saw the popup: seven days, today's counts, movie and show split, cached split, per-person rows and their order, the latest events, no secrets, 404 for a non-admin). Run against a local Postgres 16 with all migrations: that file passes (13), and `tsc --noEmit` is clean. No Gradle/Android build was involved.

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-139 -- Developer dashboard: web users offered the Mac or Windows app

**Status:** Done on main (backend); the "App popups" view and the reporting from the popups are in `ArcTV-Web`. Admin-only, so nothing for RELEASE_NOTES.md. Not live until the backend is redeployed (the migration runs then).

**Context:** The web app now offers the Mac app and the Windows app in a one-time popup, and nothing showed how many people see it or take it.

**Changes:**
- `migrations/0032_app_promo_events.sql` (`app_promo_events`: user, `app` mac/windows, `kind` shown/download/closed, time), `schemas/appPromoEvents.ts`, `services/appPromoEventService.ts` (`recordAppPromoEvent`, `appPromosSummary`, `appPromosDetail`), `POST /user/player-events/app-promo` (signed in, fire-and-forget), `GET /admin/app-promos` (admins only: per UTC day, per person with what they did, latest events) and `appPromos` in `GET /admin/summary` (per app, 7 days, people and counts).

**Tests performed:** `tests/player-events.test.ts` gains four tests (sign-in required; counts per app for an admin and another account across shown / pressed / closed; the day-by-day and per-person view and a 404 for a non-admin; an unknown app or kind is a 400). The whole backend suite passed against a local Postgres 16 (303 tests), with the new migration applied. No Android build (not relevant to this change).

**Issues discovered:** the web app cannot see whether a download finished, so "pressed Get the app" is the last thing counted.

**Issues fixed:** none.

## Post-Milestone-140 -- Search: reach the results with the remote after typing

**Status:** Done on the branch; not built or run on a device.

**Context:** Reported: after typing a title in Search, the remote could not get down to the results; focus stayed in the field or jumped to the top Search tab.

**Changes:**
- `SearchScreen.kt`: DOWN on the search field and on its clear button is now handled in code: it closes the keyboard, leaves typing mode and focuses the first result. It is consumed while results are showing or loading, so focus can't drift to the top bar; on the start page DOWN still moves to the recent searches. This replaces the old focus link that only existed in the exact `Results` state.
- `SearchViewModel.kt`: while a refined search has no answers yet, the previous results stay on screen (still marked as checking) instead of being replaced by a spinner.

**Tests performed:** manual re-read of both files only. No Gradle/Android build was possible here (no route to dl.google.com) and nothing was run on a device.

**Issues discovered:** while the keyboard is open the system keyboard may take D-pad keys before the app sees them; DOWN on the field is handled once the keyboard is closed or passes the key through. Needs a check on a real TV device.

**Issues fixed:** DOWN from Search going nowhere or to the top bar.

## Post-Milestone-141 -- Plus: the plan prices in GET /user/plus

**Status:** Done on the branch (backend); the web app's anchored plan cards that use it are in `ArcTV-Web`. Not live until the backend is redeployed. Nothing for RELEASE_NOTES.md (the Fire TV app doesn't show it yet).

**Context:** No endpoint told an app what the Plus plans cost, so the plan cards could only say "Price at checkout" and could not compare plans.

**Changes:**
- `services/stripe.ts`: `getPlanPrices()` reads each configured plan's list price from Stripe (`GET /v1/prices/{id}`), keeps it for six hours, serves the last good answer if a refresh fails and never throws. `StripeFetch`'s `body` is now optional (the price reads are GETs).
- `routes/plus.ts`: `GET /user/plus` answers with `prices` (`{ monthly, yearly, lifetime }`, each `{ amount, currency }` in the smallest unit), or `null` with the paywall off or when unavailable.
- `docs/PAYWALL.md` describes the field.

**Tests performed:** `tests/plus.test.ts` gains tests for the field (present with the paywall on and null off), one Stripe read per plan across two requests, a Stripe outage leaving the request a 200 with `prices: null`, the last good prices kept when a refresh fails, and nothing shown when a plan has no price id; the existing "GET /user/plus" test now expects the field. The whole backend suite passed against a local Postgres 16 (305 tests). No Android build (not relevant to this change); the Fire TV and phone plan screens don't use `prices` yet.

**Issues discovered:** promo codes (`allow_promotion_codes`) mean the list price may differ from what is charged, so apps should say it is a list price.

**Issues fixed:** none.

## Post-Milestone-142 -- Settings: a stats reset time on the account

**Status:** Done on the branch (backend); the Reset stats button that uses it is in `ArcTV-Web`. Not live until the backend is redeployed (the migration runs then). Nothing for RELEASE_NOTES.md (no Fire TV screen uses it yet).

**Context:** Your stats counts everything in the watch history. To let someone start counting again without deleting that history (which Continue Watching, the watched ticks and Picked for you also use), the account needs to remember when they pressed Reset stats, on every device. A reset is final: the app has no way back to the old numbers.

**Changes:**
- `migrations/0033_user_settings_stats_reset.sql`: `user_settings.stats_reset_at` (timestamptz, null = count everything). Settings are per profile, so a reset is per profile.
- `schemas/settings.ts`, `services/settingsService.ts`, `routes/settings.ts`: `statsResetAt` on GET and PUT `/user/settings`. Optional on PUT like `defaultAudioLanguage`: a client that omits it (the Fire TV app today) leaves the stored value alone. It only ever moves forward: a later time replaces it, while an earlier time or a null leaves it alone, so a stale device or an old copy of the settings cannot undo a reset. The old history rows are not erased.

**Tests performed:** `tests/settings.test.ts` gains three tests (null until a reset, round-trips as a time; only moves forward: a later time replaces it, an earlier one, a null or an omitted field leave it; per account, and a non-time is a 400) and the existing expectations include the new field. The whole backend suite passed against a local Postgres 16 (308 tests). No Android build (the Fire TV app does not read the field yet: its Your stats still counts everything).

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-143 -- Watch history: which reports were marked by hand

**Status:** Done on the branch (backend); the web app uses it so Your stats counts only what was played. Not live until the backend is redeployed (the migration runs then). Nothing for RELEASE_NOTES.md (no Fire TV screen uses it yet).

**Context:** Marking an episode or a whole season as watched writes a progress report that says "watched the whole episode" (the listed runtime as both position and length), so Your stats counted it as hours really watched, and as episodes watched, days and streak.

**Changes:**
- `migrations/0034_watch_history_marked_manually.sql`: `watch_history.marked_manually` (boolean, default false).
- `schemas/watchProgress.ts`, `services/playbackProgressService.ts`, `routes/history.ts`: `markedManually` is optional on `POST /user/watch-progress` (omitted reads as played, so older clients are unaffected), is stored with the row (a newer report replaces it, so playing an episode that was ticked makes it count, and a later tick makes it a tick again) and comes back on `GET /user/history` and in the report's answer.

**Tests performed:** `tests/watch-progress.test.ts` gains four tests (reads as played unless flagged, and history says which; playing a ticked episode makes it count and a newer tick flips it back; an older report loses and the flag stays; a non-boolean is a 400). The whole backend suite passed against a local Postgres 16. No Android build; the Fire TV app does not send or read the field yet, so its own Your stats still counts hand-marked episodes.

**Issues discovered:** rows written before this have no way to say they were hand-marked; the web app recognises the old ones by their shape (an episode whose length is a whole number of minutes with the position exactly at the end), which real playback almost never has.

**Issues fixed:** hand-marked episodes inflating Your stats.

## Post-Milestone-144 -- Sign-up: a display name is required, and it is the default profile

**Status:** Done on the branch. The backend and the phone sign-up page are tested; the Fire TV app change is not built or run. New accounts on the Mac, Windows and phone apps are refused until those apps ask for a name (see Issues discovered).

**Context:** The display name was optional at sign-up, so many accounts had none and their default profile was just "Me". The name is wanted on every account and is what the default profile is called.

**Changes:**
- `schemas/auth.ts`: `displayName` is required on `POST /auth/register` (trimmed, 1 to 24 characters, the same limit as a profile name so the two are always identical); the error says "Enter a display name" or "Display name can be at most 24 characters". `DISPLAY_NAME_MAX` and the `displayName` schema are shared.
- `schemas/qr.ts`: creating an account through the phone page (`mode: "register"`) needs the same name; signing in (`mode: "login"`) does not.
- The default profile already took its name from the display name (`profileService.ensureDefaultProfile`, cut to 24 characters, "Me" only when there was none), so with a required name it is always the name the person typed.
- `public/activate.html`: the phone page's name field is limited to 24 characters and says it is also the profile name (it was already required in the page).
- Fire TV app: `PasswordSignInViewModel.kt` refuses to create an account without a display name (`validateDisplayName`: blank, or over 24 characters) and trims it; `PasswordSignInScreen.kt` no longer says "(optional)".
- `RELEASE_NOTES.md`: one bullet.

**Tests performed:** backend: every test that signs up now sends a name; new tests for a missing, empty or blank name (400, nothing created), 25 vs 24 characters, a trimmed name stored and becoming the default profile, and the QR sign-up needing a name while sign-in does not. The whole suite passed against a local Postgres 16 (316 tests). Fire TV: `PasswordSignInViewModelTest.kt` gains two tests for `validateDisplayName`; a manual re-read and a structural brace/paren balance check of the three Kotlin files only. No Gradle/Android build was possible here (no route to dl.google.com), so the Kotlin changes and the new tests were not compiled or run.

**Issues discovered:** accounts that already exist without a display name are not touched (their default profile stays "Me"). The Mac, Windows and phone apps' sign-up forms do not ask for a name and will get "Enter a display name" from the server until they are updated.

**Issues fixed:** none.

## Post-Milestone-145 -- Plus: an opt-in supporters board for Lifetime members

**Status:** Done on the branch (backend). The Settings switch, the web server route and the landing page section that use it are in `ArcTV-Web`. Not live until the backend is redeployed (the migration runs then). Nothing for RELEASE_NOTES.md (no Fire TV screen uses it yet).

**Context:** The landing page should thank Lifetime supporters by name. Putting a person's name on a public page has to be their choice, so it is opt-in: nobody is listed unless they say Yes to a question on the Lifetime payment page or switch it on in Settings.

**Changes:**
- `migrations/0035_user_plus_supporter_board.sql`: `user_plus.supporter_board` (false by default) and `supporter_since` (when they first joined, so the list keeps people in the order they joined, and coming back keeps their place).
- `PUT /user/plus/supporter { show }` (`routes/plus.ts`, `plusService.setSupporterBoard`): an active Lifetime member switches it; anyone else gets 409. `GET /user/plus` returns `supporterBoard` (`true`/`false` for Lifetime, `null` otherwise).
- `GET /supporters` (public, `Cache-Control: public, max-age=300`): `{ supporters: [{ name, avatar, since }], total }`: the display name (cut at 24 characters; "Anonymous supporter" when there is none), the picture id of the account's own profile (null if none yet) and the month they joined; deleted accounts left out, at most 500. Nothing else about a member leaves the backend.
- The Lifetime Stripe Checkout page asks a required drop-down, "Put my name on the supporters board?" (`custom_fields`, key `supporters_board`, "No thanks" first, nothing pre-selected), with a line under it (`custom_text.submit.message`). The webhook reads the answer back and only a **Yes** puts the buyer on the board (`writePlus` `joinBoard`: set when an account becomes Lifetime, never on a retry, so a later choice is not undone). If Stripe answers 400 to the question, the Lifetime checkout is created again without it (and with a note that the board is chosen in Settings), so a purchase is never blocked.
- A member can be listed as **Anonymous** instead: `migrations/0036_user_plus_supporter_anonymous.sql` adds `supporter_anonymous`; `PUT /user/plus/supporter { show, anonymous? }` sets it, `GET /user/plus` returns `supporterAnonymous`, and an anonymous entry in `GET /supporters` is `{ name: "Anonymous", avatar: null, since }` (the real name and picture never leave the server). The checkout drop-down has a third answer, "Yes, but list me as Anonymous" (`anonymous`), which the webhook maps the same way ("No thanks" still lists nobody).
- `docs/PAYWALL.md` describes it.

**Tests performed:** (Anonymous option: one more test in `tests/plus.test.ts` for checkout answer, masking, switching to name and back; backend suite 332 passing against a throwaway Postgres.) `tests/plus.test.ts` gains eight tests (public and empty at first; buying without saying Yes does not list anyone; opting in lists the display name, profile picture and month and nothing else; no display name and long names; earliest to join first and keeping a place; off and on again; subscribers, free accounts and non-booleans refused; a Stripe retry leaves the choice alone; deleted accounts not shown; the checkout line for Lifetime only) plus five more for the question: its shape (required, No first, no default, label within Stripe's 50 characters, Lifetime only), Yes / No / no answer / junk answers, a retry never undoing a later choice, an upgrade from a subscription, and the fallback when Stripe refuses it and the entitlement expectations include `supporterBoard`. The whole backend suite passed against a local Postgres 16. No Android build (the Fire TV app does not use it yet). Five more cover the checkout question: its shape (required, No first, no default, label within Stripe's 50 characters, Lifetime only), Yes / No / no answer / junk answers, a retry never undoing a later choice, an upgrade from a subscription, and the fallback when Stripe refuses it. The whole backend suite passed against a local Postgres 16 (331 tests).

**Issues discovered:** the question could not be tried against the live Stripe page from here (no route to it), so its shape follows Stripe's documentation and the fallback above protects the purchase if Stripe disagrees; please check the Lifetime checkout page once. Display names are chosen freely (up to 24 characters now), so a name on a public page could be rude; there is no filter or review step. Removing someone from the board by hand needs a database update (`supporter_board = false`).

**Issues fixed:** none.

## Post-Milestone-146 -- TV: Settings -> Addons is easier to navigate

**Status:** Done on the branch; not built or run here.

**Context:** On the Fire TV the addon on/off switch was a bare Material switch, so the remote's cursor showed only as a faint ring and was hard to find, and with a long addon list the last rows could be cut off at the bottom of the page.

**Changes:**
- `ui/settings/AddonsScreen.kt`: each addon row is now a single `TvFocusSurface` (the same bordered, slightly scaled-up focus every other Settings row has) that toggles the addon; the switch inside is display-only, with high-contrast colours and an On/Off label, and a disabled addon's text is dimmed. The Remove button stays a separate stop to its right. Left from any row goes straight back to the category list.
- Down from Add Addon now goes to the help link and then to the first addon's on/off row (not its bin, which the default focus search picked); Right from a row reaches the bin. Done with explicit Down handling that falls back to the default search if the target is not on screen.
- Descriptions are one line so more addons fit on screen, and the focused addon's description scrolls sideways (clipped instead of "..." while it does) so all of it can be read; the list has 96dp of bottom padding (was 24dp) so the last row, with its outline and scale-up, scrolls fully clear of the screen edge.
- RELEASE_NOTES.md: one bullet.

**Tests performed:** a manual re-read and a brace/paren balance check of the edited file. No Gradle/Android build or on-device check was possible here (no route to `dl.google.com`), so the layout and focus behaviour are unverified until it is built and tried on a Fire TV.

**Issues discovered:** none.

**Issues fixed:** the hard-to-see cursor on addon switches and the cut-off bottom of long addon lists.

## Post-Milestone-147 -- TV: the Plus pop-ups on Home are removed

**Status:** Done on the branch; not built or run here.

**Context:** The "Get more from every movie night" Arc TV Plus invitation appeared over Home on the Fire TV and was not wanted there.

**Changes:**
- `navigation/MangoNavHost.kt`: Home no longer hosts `PlusPromoHost`, so the pop-up never shows. The popup code and `PlusPromoRepository` are left in place (unused, still cleared on account switch), so it can be brought back by re-adding the one call. Plus is still reachable in Settings -> Arc TV Plus; 
- The members' "Everything in Arc TV Plus" welcome tour is removed from Home too (`PlusWelcomeHost` is no longer called either; its code is left in place, unused).
- RELEASE_NOTES.md: one bullet.

**Tests performed:** a manual re-read of the edit and a check that nothing else references the removed import. No Gradle/Android build was possible here (no route to `dl.google.com`).

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-148 -- TV: an addon switch could flip straight back

**Status:** Done on the branch; not built or run here.

**Context:** Reported on the Fire TV: switching an addon off in Settings -> Addons (all were on) made it spring straight back on.

**Changes:**
- `data/sync/AddonSyncRepository.kt`: addon pushes run concurrently, and each one applied the server's echo of its own write to the local list. With several quick toggles, an older push's echo could land after a newer local change and put the switch back. Each push now has a sequence number per addon and only the latest one applies its echo, clears the pending entry or queues a retry.
- The likelier cause of the report, a single press reverting at once: the server keeps the write with the newer `updatedAt` (last-write-wins) and a TV's clock is often behind, so the toggle lost and the server's echo restored the old value. `upsertWinning` sends the write once more, stamped just after the stored time, when the answer is newer than what was sent and disagrees with it (also on the offline retry path), so a deliberate change from this device wins.
- RELEASE_NOTES.md: one bullet.

**Tests performed:** a manual re-read and a brace balance check. No Gradle/Android build or on-device run was possible here (no route to `dl.google.com`), and the failure was not reproduced, so both fixes are diagnoses from the code rather than confirmed.

**Issues discovered:** a device whose clock is behind the server's could never change an addon that was last written by the server or a faster-clocked device.

**Issues fixed:** the out-of-order echo overwriting a newer toggle, and a toggle losing to the server's newer stored time.

## Post-Milestone-149 -- TV: a Refresh addons button on Settings -> Addons

**Status:** Done on the branch; not built or run here.

**Context:** Addons added or changed on another device (the phone) only reached an already-open TV app at the next launch or sign-in.

**Changes:**
- `ui/settings/AddonsScreen.kt`: a "Refresh addons" button as the last item of the Addons list (Left goes back to the category list), with a line beside it saying what it found ("2 new addons added.", "Your addons are up to date.", or that it couldn't refresh).
- `ui/settings/AddonsViewModel.kt`: `refresh()` sends any change this TV still has queued (`retryPending`), then pulls the account's list (`pullFromServer`), so the pull can't wipe a change that hadn't reached the server; it ignores a second press while running.
- `data/sync/AddonSyncRepository.kt`: `pullFromServer()` now returns whether it pulled and applied the list (existing callers ignore it).
- RELEASE_NOTES.md: one bullet.

**Tests performed:** a manual re-read and a brace/paren balance check of the three files. No Gradle/Android build or on-device run was possible here (no route to `dl.google.com`).

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-150 -- TV: Settings pages were cut off at the bottom

**Status:** Done on the branch; not built or run here.

**Context:** On the Fire TV, scrolling any Settings tab to its end left the last item (e.g. the Plus plan buttons) cut by the card's bottom edge, and the cards sat close to the bottom of the screen.

**Changes:**
- `ui/settings/SettingsScreen.kt`: `SettingsListPadding`, used by every Settings tab's list, now has 72dp at the bottom (was 24dp), so the last item and its focus outline scroll fully clear of the card's edge. The side panel and the open card now stop 24dp above the bottom of the screen (was 8dp), via `SettingsCardBottomGap`.
- That alone was not enough (reported again with a focused row flush against the bottom edge): the scroll logic (`TolerantBringIntoView` / `MangoMotion.tolerantBringIntoViewSpec`) treats a row that is fully inside the card as already visible, so a row stopped right at the edge with its scale-up and outline cut by it. It now takes an optional `bottomInsetDp` (Settings passes 64: enough for the small notes under the last row, such as "Changes are saved automatically" and the yearly-trial line, which cannot be focused and so were never scrolled into view, to show beneath it; it was 28 at first, which only cleared the focus outline) that counts the bottom of the card as outside, so a focused row is scrolled up clear of the edge; the padding above is what gives the last row room to get there. Other users of it (the detail page) pass no inset and behave as before. `TolerantBringIntoViewTest` covers it.
- The same at the top: `tolerantBringIntoViewSpec` / `TolerantBringIntoView` also take `topInsetDp` (Settings passes 14), so a focused row, such as Account at the top of the side panel, is scrolled down clear of the top edge instead of resting flush against it with its outline cut; the side panel's inner top padding is 16dp (was 12dp). Covered in `TolerantBringIntoViewTest`.
- Landing on the first category (Account) scrolls the side panel all the way back to its top (`SettingsScreen.kt`, `onFocused` on the first row), so the "You" heading above it is shown instead of being scrolled half out of view by the top inset.
- RELEASE_NOTES.md: one bullet.

**Tests performed:** a manual re-read of the edit. No Gradle/Android build, on-device check or screenshot-test run was possible here (no route to `dl.google.com`); a Settings screenshot test, if it has stored images, will need them re-recorded because the card is 16dp shorter.

**Issues discovered:** none.

**Issues fixed:** the cut-off bottom of Settings tabs.

## Post-Milestone-151 -- TV: smaller text in Settings

**Status:** Done on the branch; not built or run here.

**Context:** Settings on the 540dp-tall TV screen showed too little at once.

**Changes:**
- `ui/theme/Type.kt`: `Typography.scaled(factor, minSp = 10f)` multiplies every text size and line height by a factor, never taking a size below 10sp (sizes already below that are left alone), so small print stays readable.
- `ui/settings/SettingsScreen.kt`: the page below the nav bar (the side panel, every tab and their dialogs) is wrapped in a `MaterialTheme` whose typography is scaled by `SettingsTextScale` = 0.88, so no individual screen changed (none sets its own font size). The nav bar and the rest of the app keep their sizes.
- RELEASE_NOTES.md: one bullet.

**Tests performed:** a manual re-read and a brace/paren balance check. No Gradle/Android build, on-device check or screenshot-test run was possible here (no route to `dl.google.com`); the Settings screenshot tests, if they compare stored images, need re-recording. Rows keep their padding, so text is smaller but rows are only slightly shorter: if more still needs to fit, tighten the row padding next.

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-152 -- TV: Smart source picking is a switch; Your stats drawn smaller

**Status:** Done on the branch; not built or run here.

**Context:** Smart source picking (Settings -> Plus settings) was two radio rows, "Off" and "On"; and Your stats still did not fit much on the TV screen.

**Changes:**
- `ui/settings/PlusFeatureSettingsScreen.kt`: Smart source picking is one row with a switch and an On/Off label (new reusable `SettingsSwitchRow`: the whole row is the focus target, bordered and slightly scaled up, and pressing it flips the switch); the saved setting is the same.
- `ui/settings/StatsSettingsScreen.kt`: the stats page is drawn at 80% (`StatsScale`) of the rest of Settings, by providing a `LocalDensity` scaled to 0.8 around `StatsPanel`, so text, tiles, charts, padding and spacing all shrink together (on top of the 0.88 text scale all of Settings has).
- RELEASE_NOTES.md: one bullet.

**Tests performed:** a manual re-read and a brace/paren balance check. No Gradle/Android build, on-device check or screenshot-test run was possible here (no route to `dl.google.com`); `StatsScreenshotTest`, if it compares stored images, needs re-recording.

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-153 -- TV: real prices on the Plus plan cards (phase 1 of the Plus catch-up with the web app)

**Status:** Done on the branch; not built or run here.

**Context:** The web app's Settings -> Arc TV Plus plan cards show the real list prices, with Yearly's monthly equivalent struck against Monthly and a per-day figure. The TV's cards said "Price at checkout" and only learnt a price after a plan was picked. The backend already sends `prices` on `GET /user/plus` (Post-Milestone-140s); the TV ignored it.

**Changes:**
- `data/network/PlusDtos.kt`, `data/plus/PlusRepository.kt`: `PlusStatus.prices` (`PlanPrices` of monthly, yearly, lifetime), read defensively by `parsePlanPrices` (all three present, positive amounts, 3-letter currencies, else null) and kept with the rest of the status.
- `ui/settings/PlusPrice.kt`: `planPriceText` works out each card's lines the same way the web app does: Yearly shows its price, "Save N%" and the monthly price struck through only when Yearly really is cheaper per month, and "$x/mo billed yearly, about $y a day"; Lifetime shows its price and "One payment instead of $z every year" when both are in one currency; whole amounts drop their zero cents. `formatPlusPrice` gains `dropWholeCents`.
- `ui/settings/PlusSettingsScreen.kt`: the cards show these lines (struck-through text via `LineThrough`), falling back to "Price at checkout" with no prices; the footer says "List prices; promo codes can be applied at checkout."
- RELEASE_NOTES.md: one bullet.

**Tests performed:** `PlusPriceTest` gains tests for the yearly card, monthly/lifetime, no saving when Yearly is not cheaper, mixed currencies, whole amounts and no prices, and the defensive read of the backend's prices. Not run: no Gradle/Android build was possible here (no route to `dl.google.com`); a manual re-read and brace/paren balance check only. `CheckoutScreenshotTest` / any Plus screenshot test may need re-recording.

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-154 -- TV: Plus plans screen drops "How to subscribe", Lifetime gets the supporters-board tag

**Status:** Done on the branch; not built or run here.

**Changes:**
- `ui/settings/PlusSettingsScreen.kt`: the "How to subscribe" steps above the plan cards are removed (the cards explain themselves; the web app dropped them too). The Lifetime card gets a "Join the supporters board" tag, as on the web app: the supporters board is for Lifetime members only, so it is not on Yearly.
- `ui/settings/PlusCheckoutPage.kt`: the Lifetime payment page (the QR screen) says, under the plan details, that Lifetime supporters can choose to be on the supporters board on arctv.org, by name or as Anonymous, and are asked on the payment page. Shown for Lifetime only.
- RELEASE_NOTES.md: one bullet.

**Tests performed:** a manual re-read and brace/paren balance check. No Gradle/Android build was possible here (no route to `dl.google.com`).

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-155 -- TV: "What Plus adds" as icon tiles

**Status:** Done on the branch; not built or run here.

**Context:** The Plus tab listed each perk as a full-width text panel, five tall panels of small text to scroll through.

**Changes:**
- `ui/settings/PlusSettingsScreen.kt`: `PerkRow` is replaced by `PerkTile`, laid out two to a row with equal heights (so Down moves along the page): a gradient icon tile (grey for a perk that is coming soon), the name, the Plus / Coming soon / Included in early access tag under it, and the description. Left from the first column returns to the category list. The wording of every perk is unchanged.
- `ui/settings/PlusPlans.kt`: perks that are coming soon (Parental controls) are listed last, as on the web app; a new Download tile says Plus lets you download from your debrid service on the web, Mac and Windows apps, (`otherDevicesOnly`, tagged "Web, Mac and Windows"; the checkout screen's list of what you get skips it). Phone is not named because the phone app has no downloads.
- The plan cards (Monthly, Yearly, Lifetime) sit 14dp lower, so there is a clear gap between them and the perk tiles above.
- RELEASE_NOTES.md: one bullet.

**Tests performed:** a manual re-read and brace/paren balance check. No Gradle/Android build or on-device look was possible here (no route to `dl.google.com`); any screenshot test of the Plus tab needs re-recording.

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-156 -- TV: a roomier checkout plan card with every Plus perk ticked

**Status:** Done on the branch; not built or run here.

**Context:** The "Your plan" card on the Plus payment screen (every plan) was squeezed: it was only as tall as its content and everything was packed together; it also listed just four perks.

**Changes:**
- `ui/settings/PlusCheckoutPage.kt`: the card is now as tall as the QR panel beside it, with 12dp between its sections and thin dividers: plan name and price; then every Plus perk, two to a row, each with a tick (Download carries "Web, Mac and Windows" under it because it is not on the TV; Parental controls, still coming soon, is dimmed with a clock and "Coming soon" instead of a tick); then Billing, Due today and the billing note; the supporters-board line (Lifetime only); and Change plan. It still scrolls as a safety net if a screen is shorter.
- RELEASE_NOTES.md: one bullet.

**Tests performed:** a manual re-read and brace/paren balance check. No Gradle/Android build or on-device look was possible here (no route to `dl.google.com`); `CheckoutScreenshotTest`, if it compares stored images, needs re-recording.

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-157 -- TV: Like / Not for me for people without Plus (phase 2 of the Plus catch-up with the web app)

**Status:** Done on the branch; not built or run here.

**Context:** The web app shows Like and Not for me to people without Plus, tagged Plus, and pressing one opens a Plus invitation instead of hiding the buttons. The TV hid them completely.

**Changes:**
- `ui/plus/PlusAsk.kt` (new): `PlusAskDialog`, the invitation as a dialog opened only by pressing something (never on a timer); `PICKED_ASK` is its wording ("Rate movies to tune your Home row."); `rememberPlusAskEligible()` says whether it may show: signed in, Plus is a paid tier (not early access), no Plus on the account, and not a kids profile.
- `ui/plus/PlusPromoPopup.kt`: the popup's card is now `PlusInviteCard` with its headline and line handed in and "Don't show me again" only when asked for, so the Home popup's card (`PlusPromoCard`, unchanged to its callers) and the ask share it. The Home popup itself is still not shown (Post-Milestone-147).
- `ui/detail/DetailScreen.kt`, `DetailHeroSection.kt`: on a title's page, Like and Not for me show for an eligible account without Plus, each with a small Plus tag, and pressing one opens the ask.
- `ui/components/CardActionsMenu.kt`: the same in the poster's long-press menu: both buttons show with a Plus tag; pressing one closes the menu and opens the ask. "Take me there" opens Settings -> Arc TV Plus.
- Nothing is saved for someone without Plus when they press either. Accounts with Plus, guests and kids profiles see what they saw before.
- The Plus tag is now `PlusBadge` (`ui/components/PlusBadge.kt`): the same cyan-to-violet gradient PLUS badge as the invitation's logo, instead of a flat cyan pill; used on the poster menu's buttons and the title page's buttons. The invitation card is 580dp wide with all the perks in two columns (Picked for you, Profiles, Smart source picking, Your stats, Downloads on web/Mac/Windows, and Parental controls marked coming soon).
- `PlusBadge` is kept tiny: its own text style with the line height equal to the font size (it had inherited the surrounding text's tall line height, which made it far bigger than its letters), 8sp in the poster menu and 7sp on the title page, with 4dp / 1dp padding.
- Closing the Plus invitation that was opened from the poster menu hands focus back to the poster the menu was opened from (`CardActionsMenuState.origin()`, `restoreCardFocus`), as closing the menu itself does; before it went to the nav bar's Home tab and the page jumped to the top.
- The invitation's benefit rows have a fixed minimum height (40dp) and one wording is shorter ("Own My List, kids profiles, PINs"), so a wrapped line no longer makes one row taller than the rest and the gaps between rows are even.
- RELEASE_NOTES.md: one bullet.

**Tests performed:** a manual re-read and brace/paren balance check of every edited file, and a check that each file imports what it uses. No Gradle/Android build or on-device run was possible here (no route to `dl.google.com`); the existing `PlusPromoRenderTest` still draws `PlusPromoCard`, whose signature is unchanged.

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-158 -- TV: closing a poster's menu on Home returns to that poster

**Status:** Done on the branch; not built or run here, and not reproduced: a best-effort hardening.

**Context:** Reported on the Fire TV: after holding OK on a Home poster and closing the menu with Back, the highlight went to the hero's Play button instead of the poster.

**Changes:**
- `ui/components/CardActionsMenu.kt` (`CardActionsMenuOverlay`): the focus restore already asked the poster for focus two frames after the menu left the screen. It now asks again a few frames later and once more shortly after, in case the page hands focus to its first button (the hero's Play) as the menu's own focused row finishes leaving; a no-op when the poster already has focus. When the poster cannot be asked at all, the existing fall back (focus the poster now at that place in the same row) still runs.
- RELEASE_NOTES.md: one bullet.

**Tests performed:** a manual re-read and brace/paren balance check. No Gradle/Android build or on-device run was possible here (no route to `dl.google.com`), and the failure could not be reproduced, so this is a diagnosis from the code rather than a confirmed fix.

**Issues discovered:** none.

**Issues fixed:** none confirmed.

## Post-Milestone-159 -- TV: a show's title and Play sit right above Seasons

**Status:** Done on the branch; not built or run here.

**Context:** On a TV show's page the title block (title or logo, details, description, buttons) sat about 100dp above Seasons, and its top ran up under the Arc TV logo in the nav bar.

**Changes:**
- `ui/detail/DetailHeroSection.kt`: new `contentDrop` parameter moves the hero's content, and the rating beside the buttons, down by that much (drawing only, not the page's layout).
- `ui/detail/DetailScreen.kt`: for a show with seasons it passes the nav bar's height plus 4dp, exactly the empty room the seasons block keeps at its top so that it clears the bar once the page scrolls up. The hero's content now fills that room: the gap between Play and Seasons closes (to the hero's own bottom padding) and the title starts below the nav bar. Movies and shows without season data are unchanged.
- RELEASE_NOTES.md: one bullet.

**Tests performed:** a manual re-read and brace/paren balance check. No Gradle/Android build or on-device look was possible here (no route to `dl.google.com`).

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-160 -- TV: Add profile for people without Plus (phase 3 of the Plus catch-up with the web app)

**Status:** Done on the branch; not built or run here.

**Context:** The web app shows an Add profile entry to people without Plus, which opens a Plus invitation, in place of a static "More profiles come with ArcTV Plus" paragraph. The TV's Profiles screen showed only that paragraph.

**Changes:**
- `ui/profiles/ProfilesScreen.kt`: without Plus (and when the Plus asks may show: signed in, Plus a paid tier, not a kids profile) the row of profiles ends with an Add profile tile (no badge); pressing it opens the invitation (`PROFILES_ASK`, "Give everyone their own profile."). Closing it puts the highlight back on that tile. The static paragraph is gone. "Take me there" goes to Settings -> Arc TV Plus through the new `onOpenPlus` parameter, wired in `navigation/MangoNavHost.kt`. People with Plus see the same Add profile tile as before.
- `ui/plus/PlusAsk.kt`: `PROFILES_ASK`.
- The tile carries no Plus badge, just the plain "Add profile" label (asked for after a first version had one).
- "Take me there" first opens the account's own profile (the only one without Plus; if it has a PIN the PIN pad comes first), then goes to Settings -> Arc TV Plus on top of Home. Before it went straight to Settings, and at launch, before any profile has been picked, the app sends everyone back to Who's watching, so it looked as if the button did nothing.
- The Add profile tile shows for any account without Plus, without also waiting for the Plus asks' own checks (signed in, Plus a paid tier, not a kids profile). "Who's watching?" now opens at every launch, often before the Plus status has been read, and the tile was missing then.
- RELEASE_NOTES.md: one bullet.

**Tests performed:** a manual re-read and brace/paren balance check, and a check that each edited file imports what it uses. No Gradle/Android build or on-device run was possible here (no route to `dl.google.com`).

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-161 -- TV: the profile chip in the top bar for everyone (phase 4 of the Plus catch-up with the web app)

**Status:** Done on the branch; not built or run here.

**Context:** The web app shows the profile (picture and name) at the top right of the bar for everyone signed in. The TV showed it only for Plus members.

**Changes:**
- `ui/home/TopNavBar.kt`: the profile button now shows for any signed-in account where profiles are supported. With Plus it is the profile in use as before; without Plus it is the account's own (default) profile, the only one they can use. Pressing it opens the Profiles screen, which for someone without Plus shows their profile and the Add profile tile (Post-Milestone-160). Guests still see Sign In and no chip; kids profiles are unchanged.
- `ui/settings/AccountScreen.kt`: Settings -> Account used the same Plus-only rule, so it said "Profiles: ArcTV Plus isn't active on this account" for a free account. It now shows "Watching as <name>" and the Switch or manage profiles button for the account's own profile too, and that message is only for an older service or a list that could not be read.
- RELEASE_NOTES.md: one bullet.

**Tests performed:** a manual re-read and brace/paren balance check. No Gradle/Android build or on-device look was possible here (no route to `dl.google.com`).

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-162 -- TV: "Who's watching?" at every launch, for everyone

**Status:** Done on the branch; not built or run here.

**Context:** Only an account with Plus and more than one profile was asked which profile to use when the app opened. Asked for: everyone, Plus or not.

**Changes:**
- `data/profile/Profiles.kt`: `needsProfilePicker(supported, profileCount, chosen)` no longer needs Plus or more than one profile: any signed-in account whose backend supports profiles, with at least one to pick, is taken to "Who's watching?" until it has chosen since launch. `navigation/MangoNavHost.kt` calls it without the Plus argument. Guests, older backends and the sign-in screens are as before.
- `ui/profiles/ProfilesScreen.kt`: Back is only offered once something has been picked (it was also offered without Plus, which would now skip the question and be sent straight back to it). Without Plus the screen shows the account's own profile and the Add profile tile that opens the Plus invitation.
- `ProfilesTest`: the picker test is rewritten for the new rule.
- RELEASE_NOTES.md: one bullet.

**Tests performed:** a manual re-read and brace/paren balance check; the unit test was updated but not run. No Gradle/Android build or on-device run was possible here (no route to `dl.google.com`).

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-163 -- TV: capped Plus asks, after a watch and on locked Settings tabs (phase 5 of the Plus catch-up with the web app)

**Status:** Done on the branch; not built or run here.

**Context:** The web app asks about Plus at moments of use, never more than once every three days and each kind at most three times, and opens an ask whenever a Plus-only button is pressed (those presses are not capped). Like / Not for me and Add profile already open asks on the TV (phases 2 and 3). This adds the unprompted one, after a watch, and the locked Settings tabs.

**Changes:**
- `data/plus/PlusNudgeRepository.kt` (new): per account on this device, when the last unprompted ask was shown and how many of each kind; `nudgeDue` (pure): not before the record is read, at least `NUDGE_GAP_MS` (3 days) since any earlier ask, and the kind under `NUDGE_CAP` (3). Cleared on sign-out (`AccountSwitchCoordinator`). Created in `AppContainer`. It also carries the in-memory request `afterWatchPending`.
- `ui/player/PlayerViewModel.kt`: `reportProgress`, which both players report through, raises that request when a movie, or the last episode of a show, has been watched through (finished, or past the 85% completion point).
- `ui/plus/PlusNudgeHost.kt` (new), placed at the root in `navigation/MangoNavHost.kt`: once the person is back on a screen where an ask may open (not the player, the sign-in screens or Who's watching), it checks they are eligible (signed in, Plus a paid tier, no Plus, not a kids profile) and that `nudgeDue` allows it; if so it opens `AFTER_WATCH_ASK` and counts it. Either way the request is then used up. "Take me there" opens Settings -> Arc TV Plus.
- `ui/settings/SettingsScreen.kt`: pressing the locked Your stats, Plus settings or Recommendations tab without Plus (it used to do nothing) opens an ask for it (`STATS_ASK`, `PLUS_SETTINGS_ASK`, `PICKED_ASK`); "Take me there" opens the Arc TV Plus tab. These presses are not capped.
- `ui/plus/PlusAsk.kt`: the three new asks.
- `PlusNudgeRulesTest`: the rules above.
- Debug log lines under the tag `PlusNudge` (the player's progress and whether it counts as watched through; the root's decision: blocked, record read, eligible, due), added when the after-watch ask did not open on a real TV, to see which condition stopped it.
- RELEASE_NOTES.md: one bullet.

**Not done:** the web app's blurred stats preview for free accounts (a separate piece of work: the TV's Your stats tab still stays locked), and an ask after rating a title (pressing Like / Not for me already opens one).

**Tests performed:** a manual re-read and brace/paren balance check of every edited file; the new unit test was written but not run. No Gradle/Android build or on-device run was possible here (no route to `dl.google.com`).

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-164 -- TV: the Anime tab (like the web app): the tab and its grid, and playing anime

**Status:** All steps done (tab and grid merged; playing and Search on the branch); not built or run here.

**Context:** The web app has an Anime tab while an installed addon has catalogues of type `anime`. The TV had nothing for it.

**Changes:**
- `data/model/Addon.kt`: `AddonCatalogDef` also reads the older `extraSupported` / `extraRequired` manifest fields (`allExtras`), so addons written that way work.
- `data/provider/CatalogProvider.kt`, `StremioAddonProvider.kt`: `hasAnime` (an `anime` catalogue that asks for nothing but, at most, a genre), `animeGenres()`, `getAnimeItems(genre)` and `getMoreAnimeItems(page, genre)` (the addon's own ranking: the catalogues that need nothing, or for a genre the ones that list it; later pages by `skip`), `hasAnimeSearch` and `searchAnime` (used by the search step). `data/addon/StremioMapper.kt`: an `anime` title is a show.
- `data/provider/ProviderRegistry.kt`: `hasAnime(providers)`.
- `ui/home/TopNavBar.kt`: the nav bar gets an Anime item after TV Shows while an enabled addon has anime catalogues (`navItemsWithAnime`), and comes and goes with the addons. The bar now highlights the open tab by label (`selectedLabel`) instead of by position, which would have shifted; Search, Settings and the browse screens pass their label.
- `navigation/MangoRoutes.kt`, `MangoNavHost.kt`: the `anime` route and tab root; `ui/browse/RowsBrowseScreen.kt`, `TypeBrowseViewModel.kt`: `AnimeScreen` reuses the Movies / TV Shows grid with a genre drop-down built from the anime addons' genres (A to Z, minus blocked genres), in the addons' own order (not shuffled), with the messages "No <genre> anime found right now." and "Your anime addons didn't return any titles right now."; opening it with no anime addon goes Home. Shown to every profile, kids included, and needs no Plus (as on the web).
- Playing (`data/provider/StremioAddonProvider.kt`, same rules as the web app's `provider.ts`): a show is asked of an addon (details and streams) as `anime` when the addon declares only `anime` for that resource ("meta" / "stream", its own types list or else the manifest's), else as `series` as before. A stream addon is asked for an episode by `streamRequestId`: IMDb titles keep `tt:season:episode`; other titles use the episode's own video id from the title's details when it was read (`kitsu:7442:3`, remembered by `rememberEpisodeIds` when details load); else for `kitsu`/`mal`/`anilist`/`anidb` ids `id:episode`; else `id:season:episode` as before. `StremioAddonClient.fetchStreams` / `fetchMeta` are now `open` so tests can stand in for them.
- Search (`ui/search/SearchViewModel.kt`, `SearchScreen.kt`): an Anime line, first on the page and before Movies and TV Shows. It is asked only of the addons that have anime catalogues (`hasAnimeSearch`: their own search where a catalogue has one, else a title match over their ranked lists), alongside the normal search, each answer showing as it arrives and a slow addon left behind after the usual 6 seconds. Without such an addon there is never an anime line. With one, a search that finds no anime still shows the line, saying "No anime matched "<query>" in your anime addons." or, when every one failed, "Your anime addons didn't answer. Try again in a moment." (as on the web app). The first result row on the page, for the up-to-the-search-bar jump, is the anime row when there is one.
- RELEASE_NOTES.md: one bullet.

**Tests performed:** `AnimeSearchMergeTest` and the anime search tests in `AnimeCatalogsTest`, `AnimePlaybackIdsTest` (the ids for IMDb, anime and other titles, the remembered video ids, and the type a show is asked as), `AnimeCatalogsTest` (detection, the older manifest fields, genres, the ranked and genre catalogues and paging, anime as a show, the tab's place in the bar), written but not run; a manual re-read and brace/paren balance check. No Gradle/Android build or on-device run was possible here (no route to `dl.google.com`), and the sandbox cannot reach a live anime addon either (Cloudflare blocks it), so the ids follow the web app's rules and the tests rather than a real addon's answers: worth one real try on a TV.

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-165 -- TV: Your stats counts real plays only, and can be reset (step 1 of the stats catch-up with the web app)

**Status:** Step 1 done; not built or run here. Step 2 (layout, Most watched, free preview) not started.

**Context:** The web app ignores episodes ticked as watched by hand (they have no real watch time) and has a Reset stats button. The TV counted ticks and had no reset.

**Changes:**
- `data/stats/WatchStats.kt`: `isMarkedByHand`, `afterReset`, `laterReset`; `computeStats` skips hand-ticked rows.
- `data/stats/StatsResetRepository.kt` (new): the reset time, cleared on sign-out and profile switch; synced through `SettingsRequest.statsResetAt` (only sent once reset) and read back, taking the later of local and remote.
- `WatchProgressRequest.markedManually` is sent when an episode is ticked by hand; `ContinueWatchingSyncRepository` and the history DTOs read it back.
- `StatsViewModel` / `StatsSettingsScreen`: Reset stats button with a confirmation dialog.
- `AccountSwitchCoordinator`, `ProfileSwitcher`, `AppContainer`: wiring.

**Tests performed:** `WatchStatsTest` (hand ticks, older whole-minute ticks, reset only counting later plays, reset moving only forward; old episode fixtures changed to non-whole-minute durations) and `StatsScreenshotTest` fixtures, written but not run; brace balance check. No Gradle/Android build or on-device run was possible here (no route to `dl.google.com`).

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-166 -- TV: Your stats layout, Most watched, recap and the free preview (step 2 of the stats catch-up with the web app)

**Status:** Done; not built or run here.

**Context:** After step 1 (real plays only, Reset stats) the TV's Your stats still lacked the web app's clearer wording, Most watched, the recap and the blurred preview for people without Plus.

**Changes:**
- `data/stats/WatchStats.kt`: `HistoryItem` carries title and poster; `WatchStats` gains `prev30DaysMs`, `topShow`, `topMovie`; new `TopTitle`, `streakNote`, `weekdayLine`, `recapOf`.
- `StatsSettingsScreen.kt`: "On days you watch" / "N days watched", the 30-day comparison, streak note ("best 9 · 2 days to match it"), "You watch most on ...", Most watched and Your recap blocks, and `StatsPreview` (streak in plain text, the rest blurred behind a dark cover and a "See Arc TV Plus" button; the button sits at the top of the blurred part and takes focus, so it is on screen when the tab opens).
- `StatsViewModel.kt`: reads the history for paywall accounts without Plus too (the history is not Plus-gated). `SettingsScreen.kt`: the Your stats row has no lock or Plus tag any more (the invitation is inside it, as on the web) and opens; the button goes to the Arc TV Plus tab.

**Tests performed:** `WatchStatsTest` (most watched, streak and weekday wording) written but not run; brace/paren balance check. No Gradle/Android build or on-device run was possible here (no route to `dl.google.com`). The blur needs Android 12+; older TVs show only the dark cover.

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-167 -- TV: the supporters board (Lifetime note and the member's switches)

**Status:** Done; not built or run here.

**Context:** The web app lets Lifetime members opt in to the supporters board on arctv.org (backend `supporterBoard`, `PUT /user/plus/supporter`, already live). The TV had only the Lifetime tag and the checkout note.

**Changes:**
- `PlusDtos.kt`, `PlusApiClient.kt`, `PlusRepository.kt`: `supporterBoard` / `supporterAnonymous` on the status (kept on the device); `setSupporterBoard(show, anonymous)` calls the PUT and takes the returned status.
- `PlusSettingsViewModel.kt`, `PlusSettingsScreen.kt`: for a Lifetime member, a "Supporters board" switch (off until turned on) and, once on, "List me as Anonymous"; a saving error line. Under the plan cards for people who can buy, the board note (`LIFETIME_BOARD_NOTE`, same words as the web app).

**Tests performed:** manual re-read and brace/paren balance check only. No Gradle/Android build or on-device run was possible here (no route to `dl.google.com`); no unit test added (the new code is wiring around the network call).

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-168 -- Server: every adult profile is given the Streaming Catalogs addon once

**Status:** Done on a branch; not merged or deployed. Needs the owner's go-ahead because, once deployed, it adds an addon to every existing account.

**Context:** The web app now shows streaming-service tiles (Netflix, Disney+ ...) on Home while an installed addon has catalogues for those services. The owner asked for the Streaming Catalogs addon to be a default like Cinemeta, for new and existing accounts on all apps, and the addon's author agreed. The server already does this for Cinemeta and OpenSubtitles (once per profile, so every app and device agrees and a removal sticks), so it is done the same way here and no app needs to change for the addon itself to appear.

**Changes:**
- `src/data/streamingCatalogsManifest.ts` (new): the addon's id, the owner's configured link (35 platforms, region GB) and its manifest (catalogue-only: resources are just `catalog`, ids are IMDb ids).
- `migrations/0037_streaming_catalogs_addon_marks.sql` (new): one row per (account, profile) once it has been dealt with.
- `src/services/addonService.ts`: `seedStreamingCatalogsAddon`, chained after Cinemeta and OpenSubtitles in `listActiveAddons`. Added once per profile, after the addons it already has. Not added, and not marked, for a kids profile. An account that already has the addon (any link: the addon id decides), or had it and removed it, is left alone and marked.
- Tests: new `tests/addon-streaming-catalogs-seed.test.ts` (brand-new account, existing account, removal sticks, own link / removed before, each profile and kids). The older seed and profile tests were adjusted to leave this row out of what they compare, as they already do for OpenSubtitles.

**Tests performed:** the whole server suite against a local disposable Postgres (26 files, 337 tests, all passing) and `tsc --noEmit`. The addon's live manifest was fetched once to build the data file; not tried against a deployed server.

**Issues discovered:** on an app that does not show the tiles yet (the Fire TV, phone, Mac and Windows apps for now) the addon appears as one extra merged Home row of titles from every service. The web app shows the tiles for it.

**Issues fixed:** none.

## Post-Milestone-169 -- Server: `GET /user/streaming-titles` (more titles for a streaming service than its addon lists)

**Status:** Done on a branch; not merged or deployed.

**Context:** The Streaming Catalogs addon returns at most about 100 titles per catalogue and has no paging, so a web service page (Netflix, Disney+ ...) held about 200 titles. The server already has a TMDB token (`TMDB_READ_ACCESS_TOKEN`) for trailers, release dates and cast.

**Changes:**
- `src/services/streamingTitlesService.ts` (new): one page (about 20) of what a service carries in a country, most popular first, from TMDB discover with the service's watch-provider id (`TMDB_PROVIDER_IDS`, 20 services), each result given its IMDb id (the apps open titles by IMDb id; ones without are left out). Pages are cached 6 hours, IMDb ids 30 days. Returns null when TMDB isn't configured, doesn't answer, or the service has no provider id.
- `src/routes/streamingTitles.ts`, `src/schemas/streamingTitles.ts`: `GET /user/streaming-titles?service=&type=MOVIE|TV_SHOW&page=&region=`, signed-in only; answers `{ available, items, page, totalPages }` (`available: false` with no items when there is no TMDB source, so an app keeps to the addon's titles). Registered in `src/app.ts`.
- Tests: new `tests/streaming-titles.test.ts` (auth, bad input never reaches TMDB, no token / unknown service, a page with IMDb ids and the dropped ones, series and the cache, TMDB failing).

**Tests performed:** the new test file against a local disposable Postgres (6 tests, passing) and `tsc --noEmit`. The TMDB provider ids were written from memory and **not checked against live TMDB** (no TMDB key in this sandbox); a wrong id would show as a service whose extra titles are the wrong service's or empty.

**Issues discovered:** none.

**Issues fixed:** none.

## Post-Milestone-170 -- TV: titles open again (details from any addon) and a streaming-catalogue addon is no longer one giant row

**Status:** Done on a branch; not built here, not merged.

**Context:** After the server began giving every adult profile the Streaming Catalogs addon (Post-Milestone-168), clicking posters on the Fire TV showed "Something went wrong · Couldn't load details for this title." The TV asked only the addon a poster came from for its details (`DetailViewModel`, `SourcesViewModel`, `PlayerViewModel`), and Streaming Catalogs is catalogue-only (no `meta` resource), so every title it listed failed. With no service tiles on the TV yet, its ~70 catalogues were also merged into one Home row named after the first ("Netflix", about 2,400 mixed titles). Cause read from the code; not reproduced on a device.

**Changes:**
- `data/provider/DetailSource.kt` (new): `detailOrder` (Cinemeta first for an IMDb id while installed and on, then the owning addon, then the rest in the person's order) and `loadDetails` (first addon to answer wins; a failure moves on; the result stays filed under the owner so Continue Watching, last source and My List are unchanged). Same rule as the web app's `domain/detailSource.ts`.
- `DetailViewModel`, `SourcesViewModel`, `PlayerViewModel` use `loadDetails`. The Detail screen's "This addon is no longer installed" now shows only when no addon is installed at all; its "You may also like" row uses the owner, else the first addon.
- `data/provider/StreamingServices.kt` (new): the web app's service word list and matching (`serviceOfCatalog`) and `streamingServiceCatalogs` (an addon with catalogues for three or more services). `StremioAddonProvider` leaves those catalogues out of its rows, so no merged row. The service tiles themselves are not part of this change.
- Tests: new `DetailSourceTest.kt` (order, falling through a null and a throw, owner kept, none answering) and `StreamingServicesTest.kt` (matching, no rows for a three-service addon, a lone "Netflix Originals" catalogue keeps its row).
- `RELEASE_NOTES.md`: one bullet under Unreleased.

**Tests performed:** manual re-read of the diff and a structural brace / paren / bracket balance check of every changed Kotlin file. No Gradle/Android build or unit-test run was possible here (no route to `dl.google.com`), so the Kotlin is uncompiled and the new tests have not run.

**Issues discovered:** for a title whose owner is the catalogue-only addon, "You may also like" is empty (that addon has no rows now); it fills in once the TV has service tiles.

**Issues fixed:** posters from a catalogue-only addon failing to open.

## Post-Milestone-171 -- Server: a server-given addon is only listed to apps that can cope with it

**Status:** Done on a branch; not merged or deployed.

**Context:** Deploying Post-Milestone-168 gave every adult profile the Streaming Catalogs addon, a catalogue-only addon whose titles an app can only open if it looks details up in other addons. The Fire TV 0.6.0 app does not (fixed in 0.6.1, Post-Milestone-170), so every poster from it failed to open. The server changes for everyone at once, while an app changes only when its user updates.

**Changes:**
- `src/services/addonCompatibility.ts` (new): `ADDON_SUPPORT` says, per addon id, which platforms can cope with it and from which app version (Streaming Catalogs: `web` any, `fire_tv` 0.6.1); `addonSupportedBy` and `compareVersions`. An addon not in the table is listed to everyone; a platform not named, or a version not known, is not sent it.
- `src/routes/addons.ts`: `GET /user/addons` leaves out the addons the device's app can't cope with, using the platform on record and the app version the request sends (else the one on record). A device that already has such an addon drops it on its next pull, so Fire TVs on 0.6.0 are repaired without updating. The seeding itself is unchanged, so the addon appears for a device the moment its app qualifies.
- Tests: new `tests/addon-compatibility.test.ts`; `createTestSession` can set a device's platform and app version (default Fire TV, as the table does); the Streaming Catalogs seed tests sign in as web.
- `CLAUDE.md`: a rule to gate any new server-given default by app version before deploying.

**Tests performed:** the whole server suite against a local disposable Postgres (28 files, 351 tests, all passing) and `tsc --noEmit`.

**Issues discovered:** the phone, Mac and Windows apps send other platform names (not checked here), so they do not get the addon until their platform is added to the table, which is the safe default. The web app's device is "web".

**Issues fixed:** none beyond the above.

## Post-Milestone-172 -- TV: streaming-service tiles on Home, switched and ordered in Home Rows, and a page per service

**Status:** Done on a branch; not built here, not merged. The web app's tiles, ported.

**Context:** The web app shows a "Streaming services" row on Home (Netflix, Disney+ ...): one tile per service an installed addon has a catalogue for, with default order and on/off rules, switches and ordering in Settings > Home Rows, a page per service and a glass 3D look. The Fire TV had none of it, so the Streaming Catalogs addon (given to every account by the server) showed nothing there. This copies the web app's behaviour (`domain/streamingServices.ts`, `StreamingTiles.tsx`, `.row--streaming` in `components.css`, `Settings.tsx` HomeRowsPane, `StreamingServiceScreen`).

**Changes:**
- `data/provider/StreamingServices.kt`: the 36 services with names, default order and `off` flags, plus the rules (`isServiceVisible`, `withServiceVisible`, `visibleServices`, `inUserOrder`, `moveService`, `withServiceOrder`, `orderServices`, `orderKeepingServices`) and `serviceCatalogsByService`. Same ids in the same synced lists as the web app (`streaming:<id>` hidden or ordered, `streaming-on:<id>` turned on), so the choices follow the account to the web app and back with no backend change.
- `CatalogProvider` / `StremioAddonProvider` / `ProviderRegistry`: `streamingServices()`, `getServiceItems(service)`, `getMoreServiceItems(page, service)` (more pages only from a catalogue that declares `skip`, as on the web).
- `HomeRowPreferencesRepository`: `setServiceVisible`, `setServiceOrder`; reordering rows no longer drops the `streaming:` entries of the order list.
- Home: a `RowStyle.STREAMING_SERVICES` row (`ui/home/StreamingTilesRow.kt`, `streamingTilesSection`) between Continue Watching and Picked for you, with no heading; a tile opens `streaming/{service}`.
- `ui/components/StreamingTile.kt` (+ `ui/home/StreamingLogos.kt`, 17 logo files in `res/drawable-nodpi`): five tiles across, each service's own colour or gradient, logo tinted white or black where the web does, the glass overlay and bright top rim, a coloured light beneath at the web's per-service strengths (quiet at rest, full when focused), and a lift and scale on focus (the lift is drawn only, the tile's place does not move, so the remote's focus search is not thrown off; the web's slight tip back is left out for the same reason). The light is drawn (radial gradient), not a blurred shadow, because of minSdk 23.
- Settings > Home Rows: a "Streaming services" group above the rows with a switch and the reorder handle for each service (the screen's own control in place of the web's arrows).
- `StreamingScreen` / `StreamingViewModel` (`ui/browse`): the service's page, a grid that loads more as it scrolls, back to Home when no addon has the service. Route `streaming/{service}`.
- Server guard (`addonCompatibility.ts`): Streaming Catalogs is sent to the Fire TV from **0.7.0** (was 0.6.1), the version assumed to ship these tiles; the 0.6.x apps have no tiles, so they are not sent it. Change the number to match the real release before deploying the server.
- Tests: `StreamingServicesTest` (rules, provider methods), `StreamingTilesRowTest`; server `addon-compatibility.test.ts` updated.
- `RELEASE_NOTES.md`: one bullet under Unreleased.

**Tests performed:** the server suite parts touched (13 tests passing against a local Postgres) and `tsc --noEmit`. For the app: manual re-read of every diff against the web files and a structural brace / paren / bracket balance check of each changed Kotlin file. No Gradle/Android build or unit-test run was possible here (no route to `dl.google.com`), so the Kotlin is uncompiled, the new tests have not run, and the tile look has not been seen on a screen.

**Issues discovered:** the web app's pointer tilt (mouse only) has no TV equivalent and was left out. Not done in this change: the web app's continuation past the addon's ~200 titles with TMDB (`GET /user/streaming-titles`) and grey placeholders, which the owner asked to follow in a second step.

**Issues fixed:** none beyond the above.

## Post-Milestone-173 -- TV: service pages carry on past the addon's titles, the title logo on Continue Watching, and Home polish

**Status:** Done on a branch (the same one as Post-Milestone-172); not built here, not merged. Ports of the web app's PRs for the same.

**Context:** Three more pieces of the web app's Home, after the streaming-service tiles (Post-Milestone-172): a service page that goes on past the ~200 titles its addon lists, the title's logo on Continue Watching posters, and the Home polish (poster rim and lift, the hero's colour wash).

**Changes:**
- Service pages: `StreamingViewModel.loadMore` carries on with `GET /user/streaming-titles` (movies and series, a page of each at a time, most popular first, for the device's country, else GB) once the addons have no more, stops at the last page, and exposes `moreComing`; new `data/network/StreamingTitlesApiClient.kt` and `data/streaming/StreamingTitlesRepository.kt` (never throws: signed out or an error means "not available" and the page stops at the addon's titles). The grid (`RowsBrowseGridContent`) shows grey poster shapes (`PosterPlaceholder`: a poster and two caption lines) in the cells right after the last title and three rows more while `moreComing`; the next page starts loading as they come into view.
- Continue Watching posters: `ui/components/TitleLogo.kt` looks a title's logo up once through `loadDetails` (Cinemeta first, as the details page; remembered for the session, nothing remembered while addons are loading or when the look-up fails) and `ContentCard` draws it small (at most a third of the width and 18% of the height) in the top left over a soft darkening.
- Home polish: posters get a faint light rim at rest (gone while focused) and lift 4dp when focused (drawn only, the card's place does not move), as well as the existing growth (`ContentCard`); the hero's colour wash: `ui/home/WashColor.kt` takes the title's artwork down to one colour (port of the web's `washColor.ts`, decoded small through Coil) and `HomeScreen` draws it as one wide eased ellipse from the hero's lower edge onto the first rows, fading over 0.9 s between titles; none when the picture has no colour. The "Streaming services" heading was already left out (Post-Milestone-172).
- Tests: `WashColorTest`, `StreamingTitlesRepositoryTest`.
- `RELEASE_NOTES.md`: the tiles bullet now says the pages hold far more titles; two new bullets (logos; Home look).

**Tests performed:** manual re-read against the web files and a structural brace / paren / bracket balance check of each changed Kotlin file. No Gradle/Android build or unit-test run was possible here (no route to `dl.google.com`), so the Kotlin is uncompiled, the new tests have not run, and none of it has been seen on a screen. The TMDB continuation needs the server's `/user/streaming-titles`, which is deployed (Post-Milestone-169), and its TMDB provider ids are unchecked against live TMDB.

**Issues discovered:** the wash is drawn from the hero's list item beyond its own bounds (the rows are drawn after it); if the list clips that, it will show only over the hero's lower part.

**Issues fixed:** none beyond the above.

## Post-Milestone-174 -- TV: Remove from Continue Watching no longer comes straight back

**Status:** Done on a branch (the same one as Post-Milestone-172 / 173); not built here, not merged.

**Context:** Pressing Remove from Continue Watching on the TV made the poster flash away and come straight back. The server takes a removal only when its timestamp is later than the entry's own (`UPDATE ... WHERE updated_at < $5`, last write wins) and otherwise answers with the entry unchanged; `ContinueWatchingSyncRepository.reconcile` then put that entry back. The removal is stamped with the TV's clock, so a clock behind the time the entry was last written (the entry's `updated_at` is the `watchedAt` of its last progress report) loses every time. Cause read from the code and the server query, not reproduced on a device.

**Changes:**
- `ContinueWatchingSyncRepository.sendRemoval`: when the server's answer still holds the entry, the removal is sent once more, stamped just after that entry's `lastWatchedAt` (and never earlier than now), through the new pure `removalRetryTime`. Used for a fresh removal and for queued ones retried later. A play on another device after the press is still beaten only by the person's own, newer press; the server's rule is unchanged.
- Test: `RemovalRetryTimeTest`. `RELEASE_NOTES.md`: one bullet.

**Tests performed:** manual re-read and a structural brace / paren check of the changed Kotlin; no Gradle/Android build or unit-test run was possible here (no route to `dl.google.com`), so it is uncompiled, the test has not run and the fix has not been tried on a device.

**Issues discovered:** the web app stamps removals with `monotonicIso` (strictly after its own previous stamp for the entry), which does not help when the clock itself is behind the entry; it would fail the same way on a browser with a wrong clock.

**Issues fixed:** the removal coming back.

**Addendum to Post-Milestone-172 (streaming tiles, same branch):** going UP from the first Home row to the hero used to snap (`scrollToItem(0, 0)` with `heroRegionFocused` already set, which also makes the list's watchdog jump it at once). `HomeScreen` now glides with `animateScrollToItem(0, 0)` first and sets `heroRegionFocused` and focuses Play afterwards. Not built or tried here, as above.

## Post-Milestone-175 -- TV: a held up / down key scrolls at a limited speed

**Status:** Done on a branch (the same one as Post-Milestone-172 to 174); not built here, not merged.

**Context:** Holding the D-pad up or down on Home or a catalogue grid fires a focus move every few milliseconds, so the page flew past rows and, on a Fire TV, stalled.

**Changes:**
- `ui/components/KeyRepeatLimit.kt`: `Modifier.limitVerticalKeyRepeat()` swallows the repeats of a held up / down key that come less than 120 ms after the last move it let through (a fresh press, and left / right, are never held back); the rule is the pure `allowVerticalMove`. Applied to Home's root (`HomeScreen`) and the catalogue grid (`RowsBrowseGridContent`: Movies, TV Shows, Anime, a streaming service's page, My List).
- Test: `KeyRepeatLimitTest`. `RELEASE_NOTES.md`: one bullet.

**Tests performed:** manual re-read and a structural brace / paren check of the changed Kotlin; no Gradle/Android build or unit-test run was possible here (no route to `dl.google.com`), so it is uncompiled, the test has not run and the speed has not been felt on a device. The interval (120 ms, about eight rows a second; 220 ms felt too slow) is a guess to be tuned by hand.

**Issues discovered:** none.

**Issues fixed:** none beyond the above.

## Post-Milestone-176 -- TV: Home Rows as a short hub with a page for the streaming tiles and one for each addon

**Status:** Done on a branch (the same one as Post-Milestone-172 to 175); not built here, not merged.

**Context:** Settings > Home Rows had become one very long list (the streaming services, then every addon's rows, 60-odd lines), hard to move through with a remote. The owner picked a hub layout from a mock-up and asked that any addon installed later get its own page.

**Changes:**
- `HomeRowsScreen.kt` rewritten: a short hub with a card for "Streaming tiles" and one card per installed addon that has rows (an addon installed later gets its own card by itself; one with no rows, such as a stream-only addon, has none). A card opens a page with a Back pill and every item in one list, in its order: each line is compact (about 28dp, so roughly twice as many fit on screen) and has its place number, a name with a small custom switch (OK turns it on or off; one that is off is dimmed) and two buttons, ▲ and ▼, that move it up or down one place (dimmed at the ends; the cursor stays on the button pressed, so a row can be moved several places by pressing again). One line says how many are on and what OK does; the cursor starts on the first item (not on the top bar the page was opened from). The remote's Back goes from a page to the hub, which re-focuses the card that was opened; an addon removed while its page is open sends the page back to the hub; an item stays in its place when switched, so focus is never lost.
- `HomeRowsViewModel`: `AddonRows` (rows kept per addon), `moveRowWithin`, `moveServiceWithin`; a service turned on stays where it is in the list.
- `reorderWithin` (pure) moves an item among a page's items while every other row keeps its place in Home's single order list; `HomeRowPreferencesRepository.setRowOrder` saves it (the `streaming:` entries are kept). `FilterPill` gained `focusLeft`.
- Test: `ReorderWithinTest`. `RELEASE_NOTES.md`: one bullet.

**Tests performed:** manual re-read and a structural brace / paren check of the changed Kotlin; no Gradle/Android build or unit-test run was possible here (no route to `dl.google.com`), so it is uncompiled, the test has not run and the pages have not been tried with a remote.

**Issues discovered:** a row switched back on keeps its old place in Home's order (only a streaming service goes to the end), since rows have no fixed default end.

**Issues fixed:** none beyond the above.

## Post-Milestone-177 -- Server: an older app's sign-up and settings no longer fail or reset things

**Status:** Done on a branch (the same one as Post-Milestone-171 to 176); not merged or deployed.

**Context:** An audit of the API against every app: the web app, the Fire TV app (0.6.x and the new build), the phone app (0.5.x, platform `android_mobile`), the Mac app (0.2.x, `macos`) and the Windows app (`windows`). Two ways a server that is ahead already hurt apps that are behind:
1. `POST /auth/register` required a `displayName` (#59), but the phone, Mac and Windows sign-up forms still say "Display name (optional)" and send none when it is empty, so a new account could not be created on those three ("Enter a display name").
2. The streaming tiles' order is stored in `homeRowOrder` as `streaming:<id>` entries. Every older app rewrites that list from just the rows it knows when the person reorders rows, so the order set on the web or the Fire TV was silently reset.

**Changes:**
- `schemas/auth.ts`: `displayName` is optional on register; one that is sent must still be real (empty or blank is refused). `services/authService.ts`: `defaultDisplayName` takes the name from the email (first word before the @, capitalised, at most 24 characters, else "Me") when none is sent; it is also the default profile's name.
- `services/settingsService.ts`: `keepServiceOrder`: when a pushed `homeRowOrder` has no `streaming:` entries the stored ones are kept (after the rows); one that has any replaces them.
- Tests: `auth-register.test.ts` updated (missing name now works, blank still refused), new `auth-default-name.test.ts` and `settings-streaming-order.test.ts`.

**Tests performed:** the whole server suite against a local disposable Postgres (30 files, 360 tests, all passing) and `tsc --noEmit`.

**Issues discovered (nothing to change on the server):** every route the phone, Mac, Windows and Fire TV apps call exists with the same shape; unknown JSON keys are ignored by all of them (Kotlin `ignoreUnknownKeys`, Swift `Codable`, `System.Text.Json` Web defaults), so added response fields are safe; every app sends `X-ArcTV-App-Version` and its platform at sign-in, which the guard (Post-Milestone-171) keys on, and the Streaming Catalogs addon is therefore held back from `android_mobile`, `macos` and `windows` until they are added to `ADDON_SUPPORT`; `PUT /user/settings` limits (500 entries of 200 characters) leave plenty of room for the tiles' entries. Devices that signed in before the `platform` column existed have the column's default (`fire_tv`); the phone is on 0.5.x so the version check still holds them back, but a phone that reached 0.7.0 under that default would be sent the addon. The web app's `app-promo` reports were never forwarded by the web server (fixed in the web repo).

**Issues fixed:** the two above.

## Post-Milestone-178 -- TV: bigger Settings side panel and card

**Status:** Done on a branch (the same one as Post-Milestone-171 to 177); not built here, not merged.

**Context:** The owner asked for the two Settings boxes (side menu, then the settings card) to be bigger.

**Changes:**
- `SettingsScreen.kt`: side panel 252dp to 300dp; screen margins 32dp/8dp to 16dp/4dp; gap under the boxes 24dp to 10dp; card inner padding 22/16dp to 28/20dp.

**Tests performed:** manual re-read; no Gradle/Android build was possible here (no route to `dl.google.com`), so it is uncompiled and the layout has not been seen on a screen.

**Issues discovered:** the lists' bottom padding and the focus bring-into-view insets were sized for the old 24dp gap; the last row may sit a little closer to the card edge.

**Issues fixed:** none beyond the above.

## Post-Milestone-179 -- TV: Your stats marks today on the busiest-day bars

**Status:** Done on a branch (the same one as Post-Milestone-171 to 178); not built here, not merged.

**Context:** The parity log listed "weekday bars mark today" (web, 16 Oct) as open for the TV; the other parts of that row were already on the TV.

**Changes:** `StatsSettingsScreen.kt` `WeekdayBlock`: today's weekday name is bold and bright with a small dot after it (the web's marker).

**Tests performed:** manual re-read and a brace / paren balance check; no Gradle/Android build was possible here (no route to `dl.google.com`), so it is uncompiled and not seen on a screen.

**Issues discovered:** none.

**Issues fixed:** none beyond the above.

## Post-Milestone-180 -- Server: Streaming Catalogs is also given to the phone app from 0.6.0

**Status:** Done on branch `claude/phone-addon-guard`; not merged or deployed.

**Context:** The phone app (`android_mobile`) had no entry in `ADDON_SUPPORT`, so `GET /user/addons` never listed Streaming Catalogs to it and a phone that had it dropped it on sync (the owner's account has it, and it showed on web and the TV but not on the phone). The phone now has the tiles and service pages (`ArcTV-MobileAPK` branch `claude/brave-davinci-fig1jp`).

**Changes:** `addonCompatibility.ts`: `android_mobile: "0.6.0"` added to the Streaming Catalogs entry (the first phone release with the tiles; 0.5.x has no tiles and would show it as one giant row); a test for it.

**Tests performed:** `tsc` clean; `addon-compatibility.test.ts` passes (9 tests) against the local Postgres. The rest of the suite was not re-run for this one-line table change.

**Issues discovered:** a hand-built or CI debug phone APK reports versionName 0.1.0, so it will not be sent the addon whatever the minimum is; a person testing before the release has to install it by link, and a sync would then drop it (the list is replaced by the server's).

**Issues fixed:** none beyond the above. Deploy only with or after the phone release; the number must match the real release (0.6.0 assumed).

## Post-Milestone-181 -- Server: the admin summary carries hourly user growth

**Status:** Done on branch `claude/hourly-growth`; not merged or deployed. The developer panel's chart is in `ArcTV-Web`.

**Context:** The developer panel's User growth chart is one point per day. An hourly view shows the rate of sign-ups as they happen (launch days, release spikes).

**Changes:**
- `adminService.ts`: `buildHourlyGrowth(baseline, perHour, now, hours)` (pure: a continuous hourly series ending at the current hour, quiet hours listed, running total) and `userGrowthHourly()` (the count before the window and the per-hour counts, deleted accounts left out); `summary()` returns it as `userGrowthHourly` (the last `HOURLY_GROWTH_HOURS` = 72 hours, `hour` as `YYYY-MM-DDTHH:00Z`).
- Tests in `admin.test.ts`: the builder (gaps filled, midnight, outside-window sign-ups ignored) and the summary field.

**Tests performed:** `tsc` clean; the whole server suite against a local Postgres (30 files, 364 tests passing).

**Issues discovered:** none. The field is additive and read only by the admin panel, so no app version is affected.

**Issues fixed:** none beyond the above.

## Post-Milestone-182 -- Server: a lost refresh reply no longer signs the person out

**Status:** Done on branch `claude/refresh-grace`; not merged or deployed. Needs the server deploy (one migration).

**Context:** `POST /auth/refresh` replaces the refresh token on every use and kills the old one. When the reply carrying the new token never reached the app (a dropped connection, the web server restarting or running as two instances, an app closed mid-request), the app kept the old token, the next refresh got a 401, and both the apps and the web server read that as "signed out". The owner is signed out of the web app often and the TV now and then. This cause comes from reading the code; it has not been confirmed on the live servers.

**Changes:**
- Migration `0038_sessions_prev_refresh_token.sql`: `prev_refresh_token_hash` and `prev_refresh_expires_at` on `sessions`, with a partial index.
- `authService.ts` `refresh()`: each rotation records the token it replaces for `REFRESH_GRACE_MS` (2 minutes); a refresh with that token is answered with new tokens too, and the token that was current becomes the new "previous". Still one atomic UPDATE; revoked sessions, deleted users and revoked devices stay rejected.
- Tests in `auth-refresh.test.ts`: the old replay test now uses a token replaced two rotations ago; new tests for one retry inside the window, the earlier reply's token still working, the window ending, and a revoked session staying revoked.

**Tests performed:** `tsc` clean; the whole server suite against a local Postgres (30 files, 367 tests passing, migration applied).

**Issues discovered:** none beyond the cause above. Token theft is a little easier for 2 minutes after each rotation (a stolen old token works once in that window); the stolen token's use rotates the real owner's next refresh into the new "previous" slot, so both stay usable until the window ends.

**Issues fixed:** the sign-outs above, if that is their cause. No app or web change, so no release is needed; apps that are behind benefit as soon as the server is deployed.

## Post-Milestone-183 -- Server: the Plus free trial is removed

**Status:** Done on branch `claude/remove-trial`; not merged or deployed. The web side is in `ArcTV-Web` (same branch name).

**Context:** Monthly already had no trial; the owner wants the 5-day yearly trial gone too, with no app release. Every app (any version) shows trial wording only when `GET /user/plus` or the checkout answer reports `trialDays` above 0, so the server alone hides it everywhere.

**Changes:**
- `plus.ts`: `GET /user/plus` and the checkout answer always report `trialDays: 0` (the field stays for apps built while the trial existed); checkout no longer works out a trial.
- `stripe.ts`: `PLUS_TRIAL_DAYS` and the `trialDays` input are gone, so Stripe is never asked for a trial period.
- `stripeWebhook.ts`: still reads `trial_days` from a checkout opened before this deploy, so someone who started a trial just before still gets the access they were promised (comment updated).
- `plus.test.ts`: the trial tests now check that no plan gets a trial and that an old trial checkout is still honoured.

**Tests performed:** `tsc` clean; `plus.test.ts` passes (41 tests); the full suite is run before merging (see the pull request).

**Issues discovered:** subscriptions already in a Stripe trial are not touched; they convert to paid as Stripe planned. Apps keep their now-unreachable trial code until a later release removes it.

**Issues fixed:** none beyond the above.

## Post-Milestone-184 -- CI no longer migrates the production database

**Status:** Done on branch `claude/security-ci-migrations`; not merged. Merge only after the Render API service's Pre-Deploy Command is set to `npm run migrate` (see below), then delete the `DATABASE_URL` GitHub secret.

**Context:** Security audit finding. `server-ci.yml`'s `db` job ran `npm run migrate` and `verify-schema` against the real Neon database, with the production connection string as a GitHub secret, on every push touching `server/**` to `main`, `Account-Test` or any `claude/**` branch. An unmerged branch's migration could therefore change production data with no review, and npm packages run in that step had the production credential.

**Changes:**
- `.github/workflows/server-ci.yml`: the `db` job is gone; its `Typecheck` step moved into the `test` job. The `test` job still applies every migration from scratch to a throwaway Postgres (`pretest`), so a migration that fails to apply still fails CI.
- `docs/DEPLOYMENT.md`: migrations now run on Render as the API service's Pre-Deploy Command (`npm run migrate`, or `cd server && npm run migrate` if the service's root directory is the repo root), after each build and before the new version takes traffic; a failing migration stops the deploy and the running version keeps serving. CI must not hold the production connection string.

**Tests performed:** YAML parsed (one job, `test`); `npm run typecheck` clean; `npm run migrate` run against a local Postgres 16 (already migrated: "Already up to date"). The workflow itself was not run here; it runs on the next push of this branch. Render's Pre-Deploy Command was not set or seen from here (no dashboard access).

**Issues discovered:** the pooled `DATABASE_URL` is used for pre-deploy migrations; each migration is one transaction on one connection, which Neon's pooler keeps on one session. A future migration needing `CREATE INDEX CONCURRENTLY` (not allowed in a transaction) would need the runner changed either way.

**Issues fixed:** branch pushes no longer touch production; production database credentials no longer need to be in GitHub. Server behaviour and API responses are unchanged, so no app version is affected.

## Post-Milestone-185 -- Server: change password, and reset it by email

**Status:** Done on branch `claude/password-reset`; not merged or deployed. The web pages are in `ArcTV-Web` (same branch name). Reset emails need `RESEND_API_KEY` set on Render (and arctv.org verified in Resend); until then "Forgot password" answers 503 and change password works on its own.

**Context:** Security audit finding M7: there was no way to change a password or recover an account. The owner chose Resend for email.

**Changes:**
- Migration `0039_password_reset_tokens.sql`: one-time reset tokens (hash only), expiring after an hour.
- `services/email.ts`: sends through Resend's API, read per call so setting the key needs no deploy; swappable fetch for tests.
- `services/passwordService.ts` and three routes on the `/auth` router (its 10/min per-address limit applies):
  - `POST /auth/password/change` (signed in): checks the current password (wrong is 403, not 401), signs every OTHER session out, cancels waiting reset links.
  - `POST /auth/password/forgot`: always 204, so it can't reveal which addresses have accounts; the email goes out in the background; at most 3 per account per hour and one a minute; a new link cancels the older one.
  - `POST /auth/password/reset`: the link works once, sets the password and signs every session out.
- The emailed link is `https://web.arctv.org/reset-password#token=…` (the token in the fragment never reaches a server log).
- The email (`resetEmailHtml`): from `Arc TV <no-reply@arctv.org>`, subject "Reset your Arc TV password"; branded HTML (the landing site's logo on a dark bar, a heading, one teal button, the 1-hour note, a footer with the Privacy Policy link; tables and inline styles only) plus a plain-text version.
- `public/activate.html`/`.js`: a "Forgot your password?" link on the phone sign-in page (sign-in mode only), to the web app's page.
- `.env.example`, `docs/DEPLOYMENT.md`: `RESEND_API_KEY`, `MAIL_FROM`, `PASSWORD_RESET_URL`.

**Tests performed:** `tsc` clean; new `tests/password.test.ts` (9 tests, the email's sender, subject, button link and logo included: change with other sessions signed out, wrong / same / short password, 503 without a key, unknown address, the full reset flow, expired and made-up links, the one-a-minute limit and newer link replacing the older, deleted account); the whole suite against a local Postgres 16 (31 files, 376 tests passing). No real email was sent (Resend is stubbed in tests).

**Issues discovered:** two "forgot" requests arriving at the same instant could both pass the one-a-minute check and send two emails; harmless. Accounts registered with a mistyped address can't use reset (there is no email verification).

**Issues fixed:** M7 (no password change or recovery). New routes only: no app version is affected; older apps simply don't show the options.

## Post-Milestone-186 -- Crash reports to the developer panel

**Status:** Done on branch `claude/crash-reports`; not merged or deployed. The panel view is in `ArcTV-Web` (same branch name). TV app: reaches people only in the next release.

**Context:** Issue #122: the TV app closes after 20-30 s on an NVIDIA Shield (Android 11) and nothing in the code or an Android 11 emulator run (signed out, no addons) reproduced it. Without a crash log the cause can't be found. The owner wants crash reports in the developer panel, not by email.

**Changes:**
- Migration `0040_crash_reports.sql`; `POST /crash-reports` (signed in or not: a crash can come before sign-in; the account is kept when the token is live; 20/min per address; the trace cut at 16,000 characters); `GET /admin/crashes` (the last 30 days grouped by crash, with count, people, versions and devices, plus the latest reports with traces). Reports are kept 90 days. Nothing is emailed.
- A crash's signature (for grouping): its kind, the error's class and the first trace line in the app's own code.
- TV app `data/crash/CrashReporter.kt`: an uncaught error is saved to a small file before the app closes (at most 5 kept); a few seconds after the next start the files go to `/crash-reports` (with the account when signed in) and are deleted once answered. On Android 11+ it also reports how the app last ended from the system's own record (`ApplicationExitInfo`): a native crash (VLC, torrents), a freeze (ANR, with its trace) or being closed for memory while on screen; background housekeeping is ignored. `MangoTvApplication` installs it first thing.

**Tests performed:** `tsc` clean; new `tests/crash-reports.test.ts` (5 tests: with and without an account, malformed and overlong reports, grouping, the admin list and its 404 for non-admins); the whole suite against a local Postgres 16 (32 files, 381 tests passing). The TV app was not built here (no Android SDK): the branch's **Build debug APK** run is the compile check, and the reporter was not run on a device.

**Issues discovered:** the first start after installing reports the system's earlier exits too (up to 10), labelled with the reporting version, as the system's record carries no version. A native crash's tombstone is binary on newer Android and is left out (the reason, memory and description still come through). Continue Watching does not remove duplicate titles (the same title through two addons); its row keys cards by title id, which crashes. Not fixed here.

**Issues fixed:** none yet; this is how #122's cause will be found once a Shield runs a build with it. New route only: no app version is affected.

## Post-Milestone-187 -- TV: Change password in Settings, through a QR code for this account

**Status:** Done on `main` (merged in #128, then changed again on `main`); the TV part is not built here. The server part needs deploying first (migration 0041 runs as Render's pre-deploy step).

**Context:** The web app has a Change password page (ArcTV-Web `docs/PARITY.md`, 19 Oct). The TV has no browser, so the owner asked for a QR code. A plain link to `/change-password` does not know the TV's account (it changes whoever is signed in on the phone), so the owner asked for the code to lead to the account the TV is signed in to, and chose a one-time link.

**Changes:**
- Server `POST /auth/password/change-link` (signed in): makes a one-time token for the signed-in account, valid 15 minutes (`CHANGE_LINK_TTL_MS`), and returns the web app's existing reset-page link with the token in the #fragment (`https://web.arctv.org/reset-password#token=...`) and `expiresAt`. It is the emailed "forgot password" token without the email, so no web change is needed and it works while email is not set up. It works once; a newer link (or a reset email) replaces an older one; setting the password signs every device out, this TV included. Migration `0041_password_reset_token_source.sql` adds `source` ('email' or 'tv') so these links never count towards the three reset emails an hour.
- TV: `AuthApiClient.createPasswordChangeLink`, `AuthRepository.passwordChangeLink` (refreshes the session first, never signs anyone out on a failure); Settings > Account has a "Change password" button (`AccountScreen.kt`) that opens `ChangePasswordDialog` (`DebridHelpDialog.kt`): "Getting your link...", then the QR code with a note that the link works once for 15 minutes and signs every device out, or "Couldn't get a link right now" with Try again. The QR dialog is shared with the debrid help (`ScanWithPhoneDialog`).

**Tests performed:** server: `tsc` clean; four new tests in `tests/password.test.ts` (needs sign-in; the link sets a new password for exactly the signed-in account, signs every device out, leaves another account alone and works once; expires after 15 minutes and a newer link replaces the older; five links do not use up the reset emails); the whole server suite against a local Postgres 16 (32 files, 385 tests passing). TV: manual re-read only; no Gradle/Android build or on-device run was possible here (no route to `dl.google.com`), so it is uncompiled and not seen on a TV.

**Issues discovered:** the link stands in for the current password (the signed-in TV is the proof), so anyone who can see the QR code within 15 minutes could scan it and change the password; the web page's own "Change password" (current password asked) is unchanged. The server must be deployed before the TV button works: on an older server the dialog says it couldn't get a link. New route and column only, so no app version that is behind is affected.

**Issues fixed:** none beyond the above.

## Post-Milestone-188 -- TV: a refused request no longer signs the person out unless the sign-in is really dead

**Status:** Done on branch `claude/great-volta-v7xvmz`; not built here, not merged.

**Context:** The owner's TV is "always" signed out (a screenshot shows the top bar's Sign In and Addons' "Couldn't refresh"). No device log was available, so the cause is inferred from the code, not reproduced. One real way to be signed out for nothing: the server replaces the access token on every refresh, and about thirty sync and API callers cleared the whole session on any 401 from their own request (`clearSessionOnConfirmedUnauthorized`). A request that left with the old access token just before another caller's refresh landed got a 401 and signed out a perfectly good session.

**Changes:** `data/auth/AuthRepository.kt`: `clearSessionOnConfirmedUnauthorized` no longer clears at once. Under the same lock as `ensureFreshSession` it tries the refresh token: only a 401 on that (or an expired refresh token) clears the session; a refresh that works saves the new tokens; a network or other failure changes nothing. A refresh done in the last 10 seconds counts as the answer, so a burst of 401s rotates the tokens once. No call site changed.

**Tests performed:** manual re-read only; no Gradle/Android build or on-device run was possible here (no route to `dl.google.com`), so it is uncompiled and not seen on a TV. No unit test (the class needs a Context and the network client).

**Issues discovered:** other possible causes remain open and were not changed: a session that cannot be decrypted (the Android Keystore key lost or regenerated, e.g. after a power cycle or system update) is read as "signed out" with nothing logged (`SessionManager.readPersisted`); and the 30-day refresh token expiring on a TV left unused. If it still happens, a log line saying which path cleared the session would settle it.

**Issues fixed:** the 401-race sign-out described above (inferred cause).

## Post-Milestone-189 -- TV: Netflix's page like the web app's (Top 10 Today, wide pictures with logos)

**Status:** Done on `main`; not built or run on a TV here (CI is the compile check).

**Context:** The web app redesigned Netflix's streaming-service page on 19 Oct (`docs/PARITY.md` in ArcTV-Web: about 15 rows). The TV's page was the same poster grid as every other service. The owner asked for it to be copied.

**Changes:** (Netflix only, as on the web; other services keep the grid)
- `data/streaming/TopTen.kt` (new): `rankedPool` / `topTen` (series and movies taken in turn from TMDB's popularity list, ten kept), `pickUnblocked` (blocked genres left out: each candidate's genres are looked up through the addons, 30 candidates, ten at a time; a title whose genres cannot be found is kept) and `TopTenState`.
- `StreamingViewModel`: for Netflix the Top 10 starts loading the moment the page opens, one answer is kept per service, country and set of blocked genres for the session, the title list waits for it up to 6 seconds and leaves its ten titles out of the list under it, and it is worked out again when the blocked genres change.
- `StreamingTitlesRepository.regionOf`: a device with no country now asks for the US (was the UK), as the web app.
- `ui/browse/TopTenRow.kt` (new): the "Top 10 Today" row (a big outlined number behind each poster, the red N on its corner; ten grey posters with their numbers while it loads; nothing when there is no list) and `NetflixN`.
- `ContentCard`: an optional `ServiceCardStyle` (exact width, 2:3 poster or 16:9 wide picture, 4dp corners, no caption, the red N top left, the watched tick top right). A wide card shows the title's logo at its bottom left on a soft shade, straight from Metahub (`images.metahub.space/logo/medium/<IMDb id>/img`) and through the details lookup only when Metahub has none. Every other card is unchanged.
- `RowsBrowseScreen` (`RowsBrowseGridContent`): the page is five wide pictures across with 9dp gaps, no sort pills, and the Top 10 in the pills' place (so every offset in the grid code holds). While the page loads it shows the Top 10's grey posters and grey wide cells; after the last title, grey wide cells carry on. Focus: the nav bar's DOWN lands on the Top 10 (on the last poster that had focus), DOWN goes on to the titles, UP from the first row returns to the Top 10, UP from the Top 10 to the nav bar, and coming back from a title lands where focus was.

- The "Netflix" title and the Top 10 row sit 36dp higher than on the other pages (the list's top margin is the bar's height less 12dp, not plus 24dp), so more of the page shows.
- Top 10: the number "10" had a big gap between its 1 and its 0 (every digit of the font has the same width, and a 1 is narrow); each digit now gets a box as wide as its own shape (a 1 is narrower).
- Top 10: moving back to the first poster (or any whose number is cut off at the left) scrolls the whole item, big number included, into view; before, only the poster was brought on screen and the number stayed cut off.
- The page's posters (the Top 10 and the wide pictures) start 24dp from each side of the screen instead of the usual 56dp margin, so they reach further to either side (`SERVICE_SIDE_PADDING` in `RowsBrowseScreen`); the title and the top bar keep the usual margin.

**Tests performed:** `TopTenTest` (ranking, no repeats, blocked genres, an unknown genre kept), `TopTenRowTest` (Robolectric: the row and its numbers, the loading row, pressing a poster, no captions on service cards), the region test updated to the US. Written here, not run: this sandbox cannot reach the Android build (no route to `dl.google.com`). The CI run on the push compiles and runs them.

**Issues discovered:** the layout of the big numbers (their size, and how far down they sit) is by calculation from the web app's, not seen on a screen; they may need a nudge on a real TV. Not copied: the web app's mouse tilt and its 3D poster edges (no pointer on a TV), and its time-zone guess of the country (the device's country is used).

**Issues fixed:** none beyond the above.
## Post-Milestone-190 -- TV: Back from the player no longer loops with Smart source picking, and Play goes straight to the player

**Status:** Done on branch `claude/auto-source-fix`; not built or run on a TV here (CI is the compile check).

**Context:** With Smart source picking on, pressing Back in the player showed the source list for a moment and then went straight back into the player, again and again. Play also showed a skeleton of the source list while the sources were being asked for. Cause (read from the code, not run on a TV): Play opens the Sources screen, which picks the source and opens the player on top of itself, so Sources stayed on the back stack; Back from the player returned to Sources, which picked the same source again (`LaunchedEffect(autoSelectStream.id)` runs on every re-entry) and opened the player again.

**Changes:**
- `MangoNavHost`: Sources gets `onPlayInstead`, which opens the player with `popUpTo(SOURCES_PATTERN) { inclusive = true }`, so a source chosen for the person (Smart source picking, the last-used source, "Next episode") replaces Sources on the back stack. Back from the player then returns to where Play was pressed (the title page). A source the person picks by hand still leaves the picker below the player, as before.
- `SourcesViewModel`: `autoFlow` (Sources is only a stop on the way to the player: not after "Choose a different source") and `loadingContent` (the title's details as soon as they are in).
- `SourcesScreen`: in that case it shows the player's own loading screen (the title's backdrop and logo with the loading symbol; a plain dark screen with the symbol until the details are in) instead of the skeleton of the source list, so Play looks like one step into the player. When Smart source picking finds no sure source the picker still shows, as before.

**Tests performed:** manual re-read only; no Gradle/Android build or on-device run was possible here (no route to `dl.google.com`). No unit test: the screen and view model need the app's repositories.

**Issues discovered:** the app still has to ask the addons for sources before it can pick one, so there is a short wait after Play (now on the player's loading screen); starting the player before the source is known would need the player itself to pick. Not changed.

**Issues fixed:** the Back loop.
## Post-Milestone-191 -- TV: no dark band behind the top bar on Home and title pages

**Status:** Done on branch `claude/nav-no-scrim`; not built or run on a TV here (CI is the compile check).

**Context:** Once Home (or a title page) was scrolled, the top bar got a near-opaque page-coloured band that faded out below it (`TopNavBar`'s `scrimAlpha`, 0.96 when `transparentBackground` was false), darkening the picture and the buttons under it. The owner asked for it gone.

**Changes:** `HomeScreen` and `DetailScreen` now always pass `transparentBackground = true` (their "has the page scrolled" state is removed, as nothing else used it). The pill and the profile chip keep their own frosted background. Other screens (Movies, TV Shows, Search, My List, Settings) keep the band, since a grid scrolling up under a bar with nothing behind it would be unreadable.

**Tests performed:** manual re-read only; no Gradle/Android build or on-device run was possible here (no route to `dl.google.com`).

**Issues discovered:** with no band, the logo (which has no background of its own) can sit over bright artwork once Home is scrolled. Not changed.

**Issues fixed:** none beyond the above.

## Post-Milestone-192 -- Server: developer accounts are listed every addon, so a debug build still has Streaming Catalogs

**Status:** Done on `main`; needs the server deployed. No migration.

**Context:** `GET /user/addons` holds Streaming Catalogs back from a Fire TV below 0.7.0 (`ADDON_SUPPORT`). A debug build or emulator run from source reports version 0.1.0, so the addon disappeared from the owner's emulator.

**Changes:** `routes/addons.ts`: an account with `users.is_admin` (the developer panel accounts) is listed every addon whatever its app, platform or version; every other account is filtered as before. Note in `services/addonCompatibility.ts`.

**Tests performed:** `tsc` clean; a new test in `tests/addon-compatibility.test.ts` (a developer account gets it on a Fire TV at 0.1.0 and on Windows, an ordinary account on 0.1.0 does not); `addon-compatibility` and `addons` suites pass (29 tests) against a local Postgres 16. The whole suite was not re-run.

**Issues discovered:** none. Only developer accounts are affected, so no app that is behind sees anything new; a developer on an old app would see the addon as one giant Home row.

**Issues fixed:** the addon missing on a developer's emulator.

## Post-Milestone-193 -- TV: the navigation tick no longer repeats while a direction is held

**Status:** Done on `main`; not built or run on a TV here (CI is the compile check).

**Context:** Holding left, right, up or down on the remote repeats the key-down event many times a second, and the app-wide listener played the navigation tick on every one of them.

**Changes:** `MangoNavHost`: the tick plays only on the first press (`repeatCount == 0`), not on the repeats while the button is held. `UiSoundPlayer.playNav`: a second tick within 120 ms of the last is dropped, so fast separate presses cannot turn into a buzz either. The click and back sounds are unchanged (they play on a press of OK or Back, not on a held direction).

**Tests performed:** manual re-read only; no Gradle/Android build or on-device run was possible here (no route to `dl.google.com`). No unit test (the sound player needs a device's sound pool).

**Issues discovered:** the 120 ms gap is a guess; very quick separate presses faster than that now share one tick.

**Issues fixed:** the repeating tick.

## Post-Milestone-194 -- TV: posters scroll to the top of the screen (no black cut-off under the top bar)

**Status:** Done on `main`; not built or run on a TV here (CI is the compile check).

**Context:** On Movies, TV Shows, Anime, Netflix's page, My List, genre results and Search the list started below the top bar, so posters scrolling up were cut off in a hard line where the list began, with a black band above. The owner asked for the posters to go all the way to the top of the screen.

**Changes:** `RowsBrowseScreen` (the rows layout and the poster grid) and `SearchScreen`: the top margin below the bar is now `contentPadding` inside the list instead of padding outside it, so the list spans the screen and posters scroll up under the bar. The top bar passes `transparentBackground = true` on those screens (no page-coloured band over the posters; the pill and the profile chip keep their own background). The explicit row-centering effects take the middle of the part of the list below the margin from `viewportStartOffset`, `beforeContentPadding` and `viewportEndOffset`, so rows are centred where they were before. Settings keeps its band (panels, not posters).

**Tests performed:** manual re-read only; no Gradle/Android build or on-device run was possible here (no route to `dl.google.com`).

**Issues discovered:** the centring formula is from reading the API (item offsets in a padded list are relative to the content start), not seen on a TV: if rows now sit a little high or low when focus moves down, that line is the place to adjust. With no band, the logo sits over any bright poster scrolled under it.

**Issues fixed:** the hard cut-off line.

## Post-Milestone-195 -- TV: a long row of seasons scrolls

**Status:** Done on `main`; not built or run on a TV here (CI is the compile check).

**Context:** On a show with many seasons the season pills ran off the screen and focus could not follow them. The title page switches the automatic scroll-into-view off (`DisabledBringIntoViewSpec`), and only the episode row below had its own edge-safe spec; the season row (a `LazyRow`) had none. Cause read from the code, not run on a TV.

**Changes:** `SeasonsSection`: the season row is wrapped in `EdgeSafeBringIntoView` like the episode row, so it scrolls as focus moves along it, and it opens scrolled so the selected season (Play's season, or the one picked) is in view (`rememberLazyListState(initialFirstVisibleItemIndex = selected - 2)`).

**Tests performed:** manual re-read only; no Gradle/Android build or on-device run was possible here (no route to `dl.google.com`).

**Issues discovered:** none.

**Issues fixed:** the season row not following focus.

## Post-Milestone-196 -- TV: the top bar hides while scrolling down and comes back at once when scrolling up

**Status:** Done on `main`; not built or run on a TV here (CI is the compile check).

**Context:** The owner asked for the top bar to get out of the way while scrolling down a page and to show again the instant the page scrolls up.

**Changes:** `TopNavBar` has a `visible` parameter: false slides the bar up and out, true (or focus on the bar, e.g. UP from the first row) slides it back down, both smoothly (450 ms, fast-out-slow-in) and the slide back starts the moment the page scrolls up. `rememberNavBarVisible(listState)` works it out from the page's own list: hidden once the page is scrolled down past 120 px and still moving down, shown again by any scroll up (more than 2 px) and whenever the page is at its top. Used on Home, Movies / TV Shows / Anime / My List / genre results / Netflix's page (both layouts), Search and the title page. Settings keeps its bar.

**Tests performed:** manual re-read only; no Gradle/Android build or on-device run was possible here (no route to `dl.google.com`). No unit test (it needs a scrolling list under a real focus).

**Issues discovered:** on a TV, "scrolling" is focus moving between rows, so the bar goes when focus moves down a row or two and returns when it moves up; if the first row sits just past the 120 px line the bar may hide a little early or late. The hidden bar is still in the focus order (invisible), so a stray UP can land on it, which shows it.

**Issues fixed:** none beyond the above.

## Post-Milestone-197 -- Server: the Mac app (0.3.0 and up) is sent the Streaming Catalogs addon

**Status:** Done on `main`; the server still has to be deployed for it to take effect (I cannot see the deploy setup from here).

**Context:** The Streaming Catalogs addon is only listed to a device whose platform is named in `ADDON_SUPPORT` and whose app version is high enough, so an app that cannot show it never sees it. Mac 0.3.0 (published 19 Oct) has the streaming tiles and service pages, but "macos" was not in the table, so Mac devices were not sent the addon and their tiles stayed empty (a Mac that already had it dropped it on its next sync).

**Changes:** `addonCompatibility.ts`: `macos: "0.3.0"` added to the Streaming Catalogs entry (the Mac app signs in with the platform "macos"; the comments are updated). `addon-compatibility.test.ts`: the version rule (0.3.0 and 0.10.0 yes; 0.2.0 and an unknown version no) and the listing for a Mac on 0.3.0 and on 0.2.0.

**What an app that is behind does:** a Mac on 0.2.0 or earlier is still not sent the addon and does not see it, as before; web, Fire TV and phone are not affected.

**Tests performed:** `tsc --noEmit` is clean, and the version rule was run directly (`addonSupportedBy` for macos 0.3.0 / 0.10.0 true, 0.2.0 / no version false; Fire TV 0.7.0 true, 0.6.1 false). The Vitest suite itself was not run: it needs `TEST_DATABASE_URL` (a Postgres), which this sandbox does not have, so the two new listing tests have not been run here; the server CI is the check.

**Issues discovered:** a Mac that was already on 0.3.0 will get the addon back on its next addon sync, once the server is deployed.

**Issues fixed:** the Mac's empty streaming tiles.

## Post-Milestone-198 -- TV: two crashes from the crash reports (a negative tile size, and two oversized sign-in pictures)

**Status:** Done on `main`; not built or run on a TV here (CI is the compile check). The memory kills and the freezes in the same batch of reports are NOT fixed (see Issues discovered).

**Context:** The owner pasted a batch of crash reports from the developer panel (all 0.7.1): two `OutOfMemoryError` crashes on a RockChip TV box (API 25) on the sign-in screen, one `IllegalArgumentException: Padding must be non-negative` in `StreamingTile` on an onn 4K Pro (API 34), several "low memory" exits on Fire TV Stick (AFTKM) and several freezes (ANR).

**Changes:**
- `StreamingTile`: the tile's width is never below zero. It is worked out from the row's measured width (five tiles across), and while the row is first measured (or re-measured by a scroll-to-item, as in the report's trace) that width can be zero or small, which made a negative width, a negative padding and a crash.
- The two pictures the sign-in screen decodes are smaller. The OOM sizes in the reports match them exactly: `auth_hero_living_room.webp` was 1672 x 940 (6,286,720 bytes decoded, the report says a 6,286,732-byte allocation) and `logo_arctv.png` 2232 x 676 with alpha (6,035,328 bytes, the report says 6,035,340). The hero is now 1280 x 720 (3.7 MB decoded, 55 KB file) and the logo 960 x 291 (1.1 MB, 129 KB file); both were looked at after the resize. The logo is shown about 42 dp high and the hero is a faded background, so neither should look different on a TV.

**Tests performed:** manual re-read only; no Gradle/Android build or on-device run was possible here (no route to `dl.google.com`). No unit test for the tile size (it is a layout-time value).

**Issues discovered:** (1) The "low memory" exits (Fire TV Stick 4K-class devices, 800 to 900 MB PSS, on screen) and the ANRs with 0 to 5 percent heap free and constant GC point at memory use during normal browsing, not at one bug; one ANR's main thread was in the accessibility tree walk (a screen reader or similar service on, with a large tree), another in Coil releasing images while Compose recomposed, another with Home's cache write on a worker thread. Not investigated further or changed here. (2) 4K and large pictures elsewhere are probably decoded at more than the size shown; not checked. (3) Those reports from signed-out devices include the memory ones; they are all from one person's devices plus a few testers.

**Issues fixed:** the negative-padding crash; the sign-in screen's out-of-memory crash on small-heap devices (should be; not seen on one).

**Follow-up (same crash-report batch): Home was decoding its hero pictures at full size.** Looking for what fills the memory on the Fire TV Stick (the "low memory" exits and the freezes with 0 to 5 percent heap free), three places asked Coil for the hero's pictures with no size: `HeroSection`'s warm-up of every picture the hero will show (about 20, on every Home composition), `HomeViewModel.prefetchHeroImages` (after every refresh) and the launch warm-up in `MangoTvApplication`. With no size and no target Coil decodes a picture at its full original size, and `sharpBackdrop` deliberately asks for the biggest size an addon has (a TMDB "original", often 3840 x 2160, about 16 MB decoded even as RGB_565), so these filled the heap and the 35 percent memory cache with pictures nothing drew. They only needed the download. They are now decoded no bigger than the screen, and the HeroSection and prefetch ones are kept out of the memory cache (the slides ahead are still warmed properly, at the screen size with the slide's own request, by the existing effect). This is my reading of the code and the traces, not a measured result: I could not run it on a device or see a heap, so whether it removes the low-memory exits is unconfirmed. Not built here.

**Follow-up (same crash-report batch): "FocusRequester is not initialized" (3 reports, one person, an Android 7-era device).** The trace has no app frames: it runs from the framework's key dispatch through `AndroidComposeView.keyInputModifier` into `FocusOwnerImpl.focusSearch` and `FocusRequester.findFocusTargetNode`, which is Compose's own focus move for a D-pad press following a pinned target (`focusProperties { up/down/left/right = <a FocusRequester> }`, which `TvFocusSurface`, the sign-in, search, add-addon, detail and browse screens all use) to a FocusRequester that is not attached to anything at that moment (for example one scrolled out of a lazy list). I could not tell which screen from the trace, and there are too many pinned targets to audit blind. So `MainActivity.dispatchKeyEvent` now catches exactly that exception, drops that one key press (focus stays where it was) and logs it, and rethrows anything else. This stops the crash; it does not fix why a target was missing, so the press that triggered it does nothing. If the reports keep naming a screen (the device's screen is in the panel), the target should be fixed there. Not built or run here.

## Post-Milestone-199 -- TV: the new Home (featured card, streaming tiles, posters that open in place, trailers in them) and the new top bar

**Status:** Done on `main`. Built and unit-tested; Home was driven with remote key presses in a Robolectric test and looked at in screenshots. Not run on a real Fire TV.

**Context:** The web app had a Netflix-style Home and header that the TV app did not. The owner asked for all four parts on Fire TV, from the same reference photos: the top bar on every page, the Home layout, rows that open in place, and trailers that play by themselves on the poster with the remote. Also asked: the featured card's description only while the remote is on the card, the streaming services (not genres) as the strip under it, and trailer sound on by default with a setting.

**Changes:**
- `TopNavBar`: profile on the left, Search as an icon in front of the links, the logo on the right, and one pill that glides between the links: white while the remote is in the bar, a soft grey on the current page when it is not. Its public API is the same, so every page has it without changes.
- `HeroSection`: one rounded card. At rest it shows the logo, the facts and two chips; with the remote on it, a white outline, the description and the buttons. It stops moving on to the next title while it is open. The folded-away buttons are laid out *above* the fold, not below: they stay focusable, and hanging below the card they were what DOWN found from the tiles.
- `HomeRows.kt` (new): `HomeTilesRow` (the streaming services, right under the card and before Continue Watching) and `HomePanelRow`. A poster opens from 2:3 to 16:9 when the remote has rested on it for 170 ms, with its logo, a chip (rating, why it was picked, or "S2 E4 · 23m left") and the facts and description under the row. The focused poster is always the first at the left unless the whole row fits. `LazyListState.glideToStart` corrects its course every frame because the posters change width on the way. Opening is read in layout and draw only, so it does not recompose per frame.
- `PanelDetails.kt` (new): what an open poster needs that its row does not have, fetched when it opens and kept for the last 150 titles.
- `TrailerPlayer` (new) and `assets/trailer_player.html` (new): one web view for the whole of Home, made the first time a trailer is wanted, let go after 45 s without one, when Home is left and when the app is paused. The earlier in-app player failed with YouTube error 152/153 because its page did not say which site it was; this page is loaded from an https address that the app answers itself, so the player gets a referrer and an origin. `mediaPlaybackRequiresUserGesture = false` lets it start with sound. A trailer starts 800 ms after its poster has opened, plays its first 4 s unseen and silent (YouTube's title and icon), then the picture fades to it. The addon's own trailers are tried first (`Content.trailerIds`, new), then the account's look-up. If none plays, or the device has no web view or little memory, the picture simply stays.
- Settings, Home Rows: "Autoplay trailers" and "Trailer sound" (`TrailerPreferencesRepository`, on this device), both on by default.
- The Home loading skeleton has the new shapes. `ContentRow` and `ContentCard` lost their streaming-tile branches; the other pages' rows look as before.

**Tests performed:** `:app:assembleDebug` and the whole unit test suite. New: `HomeRemoteTest` (the real `HomeContent` driven with remote keys: bar, card, tiles, rows, back up, the last poster, the pill) and `PanelDetailsTest` (facts, chip, trailer ids, bar order). The trailer page was run in desktop Chromium at its real address against live YouTube, with a Fire TV user agent as well: it skipped videos that may not be embedded, played with the sound on, stopped, and reported failure when nothing played. The real `TrailerPlayer` was also run in an Android 9 emulator (WebView 83 and 101): the page loads at its address, YouTube's player starts in it, and the 152/153 error does not come up. **No trailer was seen playing on Android**: the software-emulated CPU gets checksums wrong, which crashes WebView 101 and corrupts the player's requests in WebView 83 (YouTube answers 400); with those requests repaired from outside, YouTube accepted them and sent video data, but the player still gave up. The app survived WebView's process crashing and went back to the picture. Playback with sound therefore still has to be seen on a real Fire TV.

**Issues discovered:** (1) Some videos may not be embedded, by their owner's choice, or not from some networks; when all of a title's trailers are like that it has none on Home. (2) On a real Fire TV Stick, how smooth the opening is, how fast a trailer starts and what the web view does to the low-memory exits of Post-Milestone-198 are unmeasured. If trailers prove too heavy, the setting's default is one line in `TrailerPreferencesRepository`. (3) The logo check in `CardActionsMenuScreenshotTest.backdropWithLogoOverIt` can fail when it is run with a local picture folder (`-PposterDir`), as it looks before the logo has loaded; without the folder, as in CI, it passes. Not changed.

**Issues fixed:** none beyond the above.

## Post-Milestone-200 -- TV: VLC's surround sound no longer needs an app restart to come back

**Status:** Done, built and unit-tested; not yet heard on a Fire TV.

**Context:** The owner reported that 5.1 in the VLC player sometimes turns into stereo, on the same source as well, and only comes back after the app is restarted. `primeSurroundOutput()` (the silent 5.1 output that puts the TV or soundbar into surround before VLC starts, confirmed on the owner's Fire TV Stick 4K Max to be what VLC needs) ran once per run of the app, so once the output had fallen back to stereo nothing woke it again until a restart. That matches the report exactly, but it was found by reading the code, not by catching it on the device.

**Changes:**
- `primeSurroundOutput()` runs before every VLC playback. It adds about 0.4 s to each start, under the loading screen.
- `closeVlcPlayer` / `awaitClosedVlcPlayers` (new, `VlcAudio.kt`): a VLC player is still shut down in the background, but the next one now waits for it (3 s at most) before it opens the sound output. Before, a next episode or a new source could start while the last one still held the only surround output.

**Tests performed:** `:app:assembleDebug` and the whole unit test suite. `VlcSurroundTest` (new): the 5.1 output is opened for every playback, the next video waits for the last one to close, and one that hangs does not hold it up. LibVLC 3.6.5's `MediaPlayer` was also read: the output the app picks is kept, and HDMI changes do not override it.

**Issues discovered:** if the TV or soundbar drops to stereo in the middle of a video (e.g. it was switched off while paused), that video stays in stereo until it is opened again. The built-in player and separate player apps are not changed.

**Issues fixed:** VLC stuck in stereo until the app was restarted (to be confirmed on the TV).

## Post-Milestone-201 -- TV: "Picked for you" and "You May Also Like" from the web app's "More like this" data

**Status:** Done on a branch, built and unit-tested; not merged and not run on a real Fire TV.

**Context:** First group of bringing the TV app in line with the web app's new design (two rows of `docs/PARITY.md` in ArcTV-Web, both of 2026-12-26). "You May Also Like" listed whatever in the Home rows shared one genre with the title, in Home's order; "Picked for you" only compared the genres, directors and cast of what the Home rows happened to hold.

**Changes:**
- `SimilarTitlesApiClient` / `SimilarTitlesRepository` (new): `GET https://web.arctv.org/api/similar`, which needs no sign-in. Answers are kept in the cache folder for 5 days, one file a title, the newest 80; three requests at once. A late answer is still kept for the next time. Never throws.
- `MoreLikeThis.kt` (new): the title page's row: the server's list, without blocked genres, up to 15. With fewer than 6 it is completed with the addon's own titles that share the most genres, two at least, of the same kind. The addon's whole catalogue is now only read then, not on every title page.
- Title page: grey boxes the size of the cards while the row is looked up (`SimilarRowPlaceholder`; still ones, as many shimmering boxes stalled the Fire TV), and no row when nothing is found. The cards ask TMDB for its 500-pixel pictures, about a third of the download. A show with a list of episodes does not show the row (as before), so nothing is asked for there.
- `data/recommend`: the web app's engine again, value for value. `Related.kt` (new) works out how close a title is to up to 12 liked and 3 disliked titles of the profile's; the score is closeness 0.6 + taste 0.4, then up to 40 percent for the rating; films and series are shared out as the profile likes them; nothing unreleased, unrated or below 5.5. Candidates now include titles that are on no Home row; those open through Cinemeta, or the first addon without it.
- `HomeViewModel`: waits 4.5 s at most for the lists, and not at all with five kept. Blocked genres and the installed addons are part of what makes the row be worked out again. The ranking runs off the main thread.
- Settings, Recommendations: "How it works" says so.

**Tests performed:** `:app:assembleDebug` and the whole unit test suite. New or changed: `RelatedTest` and `RecommendTest` (the web app's own tests), `MoreLikeThisTest`, `SimilarTitlesRepositoryTest`, and `SimilarOnDetailTest` (the real title page driven with remote keys while loading, loaded and with nothing found). Once, not kept as a test: this engine and the web app's were given the same 738 real titles for three made-up profiles, with and without the lists and with three seeds; all 18 rows were the same, order, score and reason. The new client was also run against the live server.

**Issues discovered:** on the first launch after this update "Picked for you" can appear a few seconds later than before, as nothing is kept yet. How long the lists take on a Fire TV Stick's own Wi-Fi is unmeasured.

**Issues fixed:** on a movie's page, RIGHT on the last cast member with no row beside it jumped up to the top bar; it now stays.

## Post-Milestone-202 -- TV: Home finished like the web app's, and a Modern / Original layout switch

**Status:** Done on a branch, built and unit-tested; not merged and not run on a real Fire TV.

**Context:** Second group of bringing the TV app in line with the web app's new design (`docs/PARITY.md` in ArcTV-Web: round buttons, the light around the featured card, six tiles, the featured title sooner, the Layout setting). The owner asked to keep the switch between the new and the old look.

**Changes:**
- Settings, Layout (new, under "Appearance"): two cards with a small drawing of Home. `LayoutPreferencesRepository` keeps the choice on this device, not in the account; Modern is the default and a change shows at once. `isOriginalLayout()` is what a page asks.
- Original is Home and the top bar as released in 0.7.1 (`ui/home/original`): the full-width picture, Continue Watching first, posters and tiles with names, the bar that slides away. The bar changes on every page; the other pages are the same in both until they get a modern version. How the remote moves through Home is one code for both (`HomeContent(original = ...)`). Nothing plays by itself in Original, no web view is made for it, and its two trailer switches are hidden.
- The featured card's buttons (`HeroButtons.kt`): Play, then round More Info, Trailer and My List buttons that turn white and open to their name when the remote is on them.
- `AmbientLight.kt` replaces the one-colour wash in Modern: a 64 by 40 picture made once from the smallest copy of the artwork, off the main thread, softened there and then only stretched, so there is no live blur. The next title's is made ahead; two are cross-faded. Scrolling only moves and fades the layer.
- Streaming tiles: exactly six across, and the row always rests on whole tiles.
- Featured titles (`HeroTitles.kt`): chosen as soon as three titles with a wide picture are in, added to as other addons answer, never replaced on the screen. Until then a grey block keeps the card's place.

**Tests performed:** `:app:assembleDebug` and the whole unit test suite (496 tests, 8 skipped, none failed). New: `HeroTitlesTest`, `AmbientLightTest`, `LayoutSettingsTest` (the real page and switches, with remote keys), and in `HomeRemoteTest` the round buttons, the tiles, Home without a featured title and a walk through the original Home. Pictures are desktop renders. Not measured: how smooth the light, the opening buttons and the trailers are on a Fire TV Stick.

**Issues discovered:** none open.

**Issues fixed:**
- On a first start without a saved Home, the featured titles could be settled on before any row had arrived; the featured card then stayed away until the next start.
- RIGHT on the featured title's last button jumped up to the top bar; it now stays.

## Post-Milestone-203 -- TV: Movies, TV Shows and My List as a wall of posters, and a menu beside the poster

**Status:** Done on a branch, built and unit-tested; not merged and not run on a real Fire TV.

**Context:** Third group of bringing the TV app in line with the web app's new design (`docs/PARITY.md` in ArcTV-Web: the poster wall, the light behind it, the sliding choices, the small menu of a poster). Modern layout only: with Original chosen the old pages and the old menu are what shows.

**Changes:**
- `WallPage.kt` (new), used by Movies, TV Shows (`TypeWall.kt`) and My List: heading, sort, one line of genres (My List: All / Watched), then posters six across without names. The poster with the remote grows by 5 percent and shows its name and facts; what the catalogue leaves out is looked up once the remote rests there. The row it is on stops right under the top bar. Up and down follow set paths (bar, sort, genres, posters), left and right end at the edges, and Back from a title finds the same poster.
- The page's light comes from the whole poster the remote rests on, after 0.6 s without scrolling. `AmbientLight.kt` can now fall off differently per page (`LightFall`) and be drawn twice: the same light covers the posters that pass under the top bar.
- `SlideTabs.kt` (new): choices with a white pill that slides to the chosen one. OK chooses; moving along only looks.
- While another genre is fetched the heading and genres stay and still grey boxes take the posters' place (`TypeBrowseViewModel.fetching`). Empty and error pages keep the heading too and have one button.
- `PosterMenu.kt` (new): what holding OK opens in Modern, everywhere a card has a menu. It opens beside the card (`CardPlace`), at its left without room at the right; the card stays lit. The entries and what they do are as before (`CardActions`).
- The remote's Menu button opens a card's menu at once and closes it again, in both layouts.
- The Anime page is unchanged, as in the web app.

**Tests performed:** `:app:assembleDebug` and the whole unit test suite. New: `WallRemoteTest` and `WallPagesTest` (the pages and the menu, on made-up titles and on the real view models, with the keys of a remote), `MenuPositionTest`, and more in `AmbientLightTest`, `HomeRemoteTest` and `CardActionsMenuScreenshotTest`. Pictures are desktop renders. Not measured: how smooth the wall and its light are on a Fire TV Stick.

**Issues discovered:** none open.

**Issues fixed:** none that were in a released version.

## Post-Milestone-204 -- TV: a page of its own for every streaming service

**Status:** Done on a branch, built and unit-tested; not merged and not run on a real Fire TV.

**Context:** Fourth group of bringing the TV app in line with the web app's new design (`docs/PARITY.md` in ArcTV-Web: service pages as a poster wall, the row only one service has, their light). Modern layout only: with Original chosen the service pages of 0.7.1 are what shows, Netflix's wide pictures included.

**Changes:**
- `ServicePage.kt` (new) on `WallPage`, which can now have a `WallTop`: the service's logo, All / Movies / TV Shows and the sort on one line, one row of its own (`WallBand`), a heading and the posters. The remote starts on "All". Down goes to the row and then to the posters, Up back the same way ("See all" sits between the row and the choices); the first row of posters comes to rest with its heading under the top bar. Back from a title finds the same place again, the chosen kind and group included.
- The row (`ServiceBands.kt`): Netflix's Top 10, Disney+'s brands, HBO Max's originals and DC, Paramount+'s universes, Prime's spotlight, Apple's carousel, Peacock's box sets, BBC iPlayer's channels, Shudder's fears, Crunchyroll's week and Hulu's latest episodes. It is there as a grey box while it is fetched (the remote passes over it), and left out when it cannot be had, when a blocked genre leaves too little of it, or when the page is set to the other kind of title. A pressed tile or "See all" lists its titles below, pressing again brings everything back.
- For a TV: Prime's list shows what the remote is on and stops moving on by itself once it has been used; Apple's pictures turn with left and right under an edge that stays where it is; there is no Back button on the page.
- Data: `ServiceGroupsApiClient` / `ServiceGroupsRepository` read the web app's own open server (`/api/service-titles`, `/api/service-episodes`), as "More like this" does; nothing on the backend changes. Answers are kept while the app is open (episodes 30 minutes), failures are not. TVmaze is credited beside its air times and JustWatch under a finished group list, as their terms ask.
- The page's light is the service's colour until the remote has rested on a picture; a quarter of it is mixed into the picture's light after that. It is made into the same tiny picture as the other lights, so nothing more is drawn than on Movies.
- `StreamingViewModel` also gives every title read (`titles`), as the Top 10's ten are only left out of the list while the Top 10 is showing.

**Tests performed:** `:app:assembleDebug` and the whole unit test suite. New: `ServicePageTest` (every kind of row, the choices, a chosen group, coming back, Retry, a server that is down and the original page, with the keys of a remote) and `ServiceGroupsTest`. The pictures were made with the real answers of both servers and are desktop renders. Not measured: how smooth the pages, the carousel and the spotlight are on a Fire TV Stick.

**Issues discovered:** in tests, a list that looks ahead spins until the test's clock has caught up with the real one; `ServicePageTest` sets its clock ahead, which took it from minutes to seconds. The older screen tests could do the same.

**Issues fixed:** none that were in a released version.

## Post-Milestone-205 -- TV: a title's page with its menu at the left and its episodes or picture at the right

**Status:** Done on a branch, built and unit-tested; not merged and not run on a real Fire TV.

**Context:** Fifth group of bringing the TV app in line with the web app's new design (`docs/PARITY.md` in ArcTV-Web: the title page's two columns, "More like this" on shows). Modern layout only: with Original chosen the title page of 0.7.1 is what shows.

**Changes:**
- `TitlePage.kt` (new): the column at the left stays while the part at the right scrolls. Right from the menu goes to the episode Play would start (a film: to the first of "More like this"), left goes back to where the menu was left; the episode before the one with the remote stays in sight. Back from an episode or another title finds the same place and season again.
- `TitleMenu.kt` (new): logo, facts, description, the menu (the rows of the poster menu) and the cast under Like and Not for me. A film's release date comes last in its line, so nothing moves when it arrives. When the cast does not fit, the column moves up for it. Names without photos or parts are a line of text the remote passes over.
- `TitleEpisodes.kt` (new): seasons in one line, "Mark season watched", and a row for each episode with its own watched button. The menu for an episode (hold OK, or Menu) is the one the original page has.
- Shows with episodes have "More like this" too, after the last episode. As that can be a long way down, their menu has an entry that goes straight to it. `DetailViewModel` only asks for it when the layout is Modern.
- `WideTile.kt` (new): the 16:9 picture with a logo, also meant for Search. `SoftBackdrop.kt` (new): the soft picture behind the page is softened once at a tiny size and then only drawn large, so there is no blur while the page is shown.
- `TitlePageSkeleton`: while a title is looked up its page shows its own picture and logo, when known, with still grey boxes.
- `SlideTabs` can have other room after its last name than before its first.
- Not taken over from the web: Download and the on-screen Back button (the remote has one), and the trailer that starts by itself in a film's picture. That one waits until the trailers on Home are known to run smoothly on a real Fire TV Stick; the Trailer button works as before.

**Tests performed:** `:app:assembleDebug` and the whole unit test suite. New: `TitlePageTest` (a film, a show, very many seasons, ticking off, Resume, coming back, nothing like it, no Plus, no pictures, with the keys of a remote). The pictures were made with real titles and are desktop renders. Not measured: how smooth the page is on a Fire TV Stick. Not tested: the whole way from Home through the page to playback on a device.

**Issues discovered:** none in released code.

**Issues fixed:** none that were in a released version.

## Post-Milestone-206 -- TV: Search with names at the left and pictures at the right, and searches that name a streaming service

**Status:** Done on a branch, built and unit-tested; not merged and not run on a real Fire TV.

**Context:** Sixth group of bringing the TV app in line with the web app's new design (`docs/PARITY.md` in ArcTV-Web: the Search page's two columns, "Search understands streaming services"). The new page is for the Modern layout; with Original chosen Search looks as in 0.7.1. Searches that name a service work in both.

**Changes:**
- `SearchPage.kt` / `SearchSide.kt` (new): the field with a list under it at the left, `WideTile`s three across at the right. Before a search the list has the last five searches and the streaming services, and the wall has Home's Popular row; then the names of the first ten results, and all of them in one wall, best match first. A name and its picture light up together. Right from a name goes to its picture and left back to it; Back from a title finds the same place again.
- The page opens with the remote on the field, and the keyboard still only opens on OK. A recent search is removed by holding OK, as before; "Clear recent searches" is a line of the list.
- When a slower addon's answer moves the title the remote is on, the remote goes along; when it goes away, to what is in its place.
- `ServiceQuery.kt` (new) finds a service at the start or end of a search, with the web app's rules: "netflix" and "netflix movies" list what is on it, "stranger things netflix" looks for the title and puts what is on Netflix first. Words that are also ordinary ones ("max", "discovery") first check whether the whole search is a title.
- `WhereToWatchRepository` (new) asks the web app's own open server (`/api/where-to-watch`; nothing on the backend changes) and keeps the answers while the app is open. When it cannot say, the installed addons' lists decide. JustWatch is credited under the results, as its terms ask.
- `TitleSearch.kt` (new) has the asking of the addons that was in `SearchViewModel`, which now only turns what was found into what shows. `WideTile` can be `lit` from elsewhere.

**Tests performed:** `:app:assembleDebug` and the whole unit test suite. New: `ServiceSearchTest` (the web app's own cases for services and best matches, and searches with made-up addons), `SearchPageTest` (the page with the keys of a remote) and `SearchScreenTest` (from typing to results in both layouts). Two older tests only got an import, as the functions they test moved. The pictures were made with real titles and are desktop renders. Not tested: the Fire TV's own on-screen keyboard and voice typing, and how smooth the page is on a Fire TV Stick.

**Issues discovered:** in the original layout, coming back to Search from a title shows the results with an empty field. It was so before and is left as it is.

**Issues fixed:** none that were in a released version.

## Post-Milestone-207 -- TV: sources as quality tiles, and one floating bar in the built-in player

**Status:** Done on a branch, built and unit-tested; not merged and not run on a real Fire TV.

**Context:** Seventh group of bringing the TV app in line with the web app's new design (`docs/PARITY.md` in ArcTV-Web: the modern sources page, the player's floating bar, and the removed "scanned for your safety" line). The new page and bar are for the Modern layout; with Original chosen both look as in 0.7.1. VLC's player keeps its original controls in both layouts, by the owner's choice.

**Changes:**
- `SourcesPage.kt` (new): a tile per picture quality and every version in the chosen one under it. Being on a tile chooses it and OK plays its best version, so there is no second button in a tile as on the web. The remote starts on the recommended source's tile and goes along when a better one arrives, until a key is pressed. The Audio drop-down, adding a torrent, and what each addon answered are kept. There is no "Plays here only": this app does not know that about a source.
- Both layouts: "All sources are scanned for your safety" is gone, and "How it works", which did nothing, opens a short explanation.
- `PlayerBar.kt` and `PlayerPanel.kt` (new) are the controls of the built-in player. Settings has the web app's lines plus audio passthrough, the time shown, and Choose player. The bar's left end names the button the remote is on. The timeline has a line of its own, so left and right seek without pressing OK first, and OK on it is Play / Pause.
- With the bar hidden, left and right now seek 10 seconds, as they do in VLC's player (Modern only).
- Subtitles move above the bar while it shows, with a larger bottom margin.
- When a source fails, the remote is put on Try Again (Modern only).

**Tests performed:** `:app:assembleDebug` and the whole unit test suite. New: `SourcesPageTest` and `PlayerBarTest`, with the keys of a remote; the second runs the built-in player's own screen without a video. Not tested on a real Fire TV: any real playback, moving subtitles, and speed.

**Issues discovered:** subtitles that are pictures, or that say themselves where they go, do not move.

**Issues fixed:** the "How it works" button that did nothing.

## Post-Milestone-208 -- TV: Who's watching, Settings as tiles, and one sign-in page

**Status:** Done on a branch, built and unit-tested; not merged and not run on a real Fire TV.

**Context:** Eighth and last group of bringing the TV app in line with the web app's new design (`docs/PARITY.md` in ArcTV-Web: the sign-in page, "Who's watching?", the Settings tiles, "Forgot your password?" and the privacy policy). Who's watching and Settings are for the Modern layout; with Original chosen they look as in 0.7.1. The sign-in page is the same in both, as on the web.

**Changes:**
- `ProfilesPage.kt`, `ProfileWindows.kt`, `AvatarTone.kt` (new): a card per profile in the colours of its picture, and the PIN and the profile's form as windows over the page. `ProfilesScreen` chooses between this and the old page.
- `SettingsHub.kt` (new): the tiles, each with what is chosen now, and the frame of the page a tile opens. Back returns to the tile. `SettingsLook.kt` (new) has the colours of both layouts, so the panes themselves are shared and not copied.
- Account (both layouts) has "Privacy policy": the address and a QR code, as a TV has no browser to open it in.
- `SignInScreen.kt` replaces `AuthStartScreen`, `AuthMethodScreen` and `PasswordSignInScreen`, three pages that asked one thing each. "Use your phone" comes first (on the web it is last), as typing with a remote is slow. What is typed stays when switching between Log In and Sign Up; the password is not in the saved state. `QrSignInScreen` keeps its own route, so it stops polling when left.
- `PosterWall.kt` (new): the posters Home already has, decoded small, without the ones hidden by the form. "Picked for you" is left out, as the wall also shows after signing out. The old photo is removed.
- "Too many requests" from the server is now said in plain words.
- `TvFocusSurface` reads the focus itself rather than its interactions.
- `PagePieces.kt` (new): the buttons, text field and windows these pages share.

**Tests performed:** `:app:assembleDebug` and the whole unit test suite. New: `ProfilesPageTest`, `SettingsHubTest` and `SignInScreenTest`, with the keys of a remote, on made-up accounts. The pictures are desktop renders. Not tested: a real sign-in or a real scan, the Fire TV's on-screen keyboard over the fields, the whole way through the app's navigation on a device, and speed on a Fire TV Stick.

**Issues discovered:** none in released code beyond the one fixed below.

**Issues fixed:** something that had the focus from its very first moment (the only item of a page that just opened) could show no outline.

## Post-Milestone-209 -- TV: fixes from the first try of the new design

**Status:** On main. Built and unit-tested.

**Context:** The owner ran the new design (Post-Milestones 201 to 208) from Android Studio and asked for these. All are in the Modern layout.

**Changes:**
- Home's featured card is wider (26 dp from the sides instead of 56; its writing now starts where the rows do) and taller. Of the row under it only the top shows, so the streaming tiles are one press away instead of in full view. Its logo is a little larger. ArcTV's symbol in its corner is gone: the logo is right above it now.
- Home's posters wait 1.8 s before they open (it was 0.17; 0.6 and 1 were tried first) and take 0.74 s for it (it was 0.3). The wide picture is fetched while they wait, and for at most 0.7 s more. The room for the description stays while the remote moves along a row, so the rows below do not fold up and down each time.
- The bar at the top: the logo is at the left and who is watching at the right (they were the other way round), so the profile is reached with Right, past Settings. The small drawing of Home in Settings, Layout follows. The web app has the same change.
- A title's page: the left column is 30 dp from the side instead of 56, and the picture or episodes have the room.
- Movies, TV Shows and My List: a poster's name and facts rise from behind its lower edge. They were meant to fade in, but the animation was made with its end value and so never ran.
- Prime Video's page: the large picture has a white outline while the remote is on Play or More info.
- Apple TV+'s page: the large pictures go on by themselves every 3 seconds, also with the remote on them; 7 seconds after a press, and not while a title's menu is open. OK opens the one that is in the middle at that moment. The page's light only follows the ones that were chosen, as following each would redraw the whole screen all the time.

**Tests performed:** `:app:assembleDebug` and the whole unit test suite. New: pictures taken half way through a movement, which check that the outline of a profile's card and the ring around Play are whole; both failed before the fix. Also new: the poster's name rising, Apple's pictures going on, the way down from them (it failed before the fix too), and Home without streaming tiles. The test that wanted the tiles in full view under the card now asks for their top, and the title page's test allows for the new side margin.

**Issues discovered:** a debug build calls itself 0.1.0, so the server does not list the Streaming Catalogs addon to it (0.7.0 and up) and Home has no streaming tiles, unless the account is a developer's. A release is not affected.

**Issues fixed:** The top bar: when another page opened, the old page's bar let its white pill glide back to its own link while it faded, so a grey shape lay over the names on its way, and the name on the pill was grey on grey half way. The white now fades where it is, stays on the link that was pressed until the next page has it, and the name on it is white or black, never in between. The bars of choices (All / Movies / TV Shows, Log In / Sign Up): the ring was drawn around the button and lay over the white pill beside it; it is inside the button's own edge now, with 4 dp between the buttons. `BarHighlightTest` looks at both while they move, and failed before. Settings, Arc TV Plus: the text under the plans was cut off at the foot of the screen (nothing in it takes the focus, so the page never went that far). With the remote on the page's last row, the page now goes up until the rest fits, and never past the top of that row. "Who's watching?": the outline of the card the remote comes to was cut off while the card was still lighting up. Home: the ring around Play was cut off at the left and the foot while the card was opening. Both had the same cause: a layer that is see-through is cut off at its own edges, and the outline was outside them. Apple TV+: down from the large pictures the wall came too far up and then back down; the first posters are just below the screen there, and the page jumped to them before it went to the heading. Home: the tall poster showed in the middle of the frame while that grew; the wide picture now covers it first (`HomePanel`, with a test that failed before). All streaming services' pages: up from the second row of posters the page jumped to the first in one frame, as the heading it rests on was not laid out yet; its height is known, so it now glides like the other rows (`glideToStart(height)`, with a test that failed before). Settings, Recommendations: the thumb on a rated poster was white on its white circle, as it took the surface's grey, which is a see-through white in the modern look (`SettingsLook.onAccent` now, with a test that looks at the picture).

## Post-Milestone-210 -- TV: a film's trailer plays in the picture on its page

**Status:** On main. The owner saw none on the page at first, so a slow start is now waited for. Built and unit-tested. Not seen playing there yet; Home's trailers play on the owner's emulator.

**Context:** The owner reported that trailers do not work on a film's page. They were left out there on purpose (Post-Milestone-201 to 208) until Home's were known to play.

**Changes:**
- `BigPicture` in `TitlePage.kt`: after 1.2 s the trailer is fetched, unseen, and fades in over the picture and its logo as on Home. When more than half of the picture is out of sight, or the Plus question or a poster's menu is over it, the trailer is put aside: silent and at a quarter of its speed for up to a minute, then paused. Back in sight it is there at once, without the page's wait, a new load and YouTube's title (about 4 s when it had been paused). Its item of the list is pinned meanwhile, as a web view that leaves the window stops. It stops when the page is left, and goes on from there if the page is opened again within 45 s. It follows "Autoplay trailers" and "Trailer sound". A show with episodes has no picture there, so it has no trailer either. Original is as before.
- `PanelTrailer` and `rememberHomeTrailers` are shared by Home and this page. The addon's trailers come first, then what the Trailer button's look-up found, which is not asked twice.
- One player for the whole app (`LocalTrailerPlayer`, made in `MangoNavHost`) instead of one for each page: a film opened from Home finds YouTube's player loaded. It is let go 45 s after its last trailer, in the background, and when the sources or the video player open. `stop` names its box, so a page that is leaving can't stop the next one's trailer.
- A poster on Home is pressed while its trailer plays (or is still starting): the trailer comes along to the film's page (`TrailerPlayer.carry`, `arcCarry`). It goes back to its start, silent and at a quarter of its speed, and waits in a box under the pages (`wings`, in `MangoNavHost`) until that page plays it. Nothing is loaded again and the page's own wait is left out, but the jump to the start makes YouTube lay its title, pause sign and "More videos" over the picture for 4 s, so it comes on screen when those are gone: 4.6 s after the press, or at once on a page that took longer to open. About a second of the trailer has gone by then. It is stopped when no page took it within 12 s. A web view that leaves the window pauses its video, so `TrailerBox` hands it over without that.
- Settings, Home Rows: "Trailer volume", 10 to 100 % of YouTube's own volume in steps of 10 (100 until changed), for Home and a film's page; `arcPlay` is given the volume instead of sound or no sound. Trailers are not equally loud and the app can't hear them, so it can't even them out. A press is added to what is stored, so quick ones are not lost. The slider is the one of the navigation sounds (`VolumeRow`).
- `trailer_player.html`: the last trailer to try, and YouTube's own player, get 60 s instead of 20 to start. After a stall the unseen first seconds are 1.2 s, not 4 in one go again.
- `trailer_player.html`: `goOn`, and it gives up when YouTube's script or player never loads; before, it waited for ever. Why a trailer does not play is in the log (tag `TrailerPlayer`).

**Tests performed:** `:app:assembleDebug` and the whole unit test suite. New: the page with the real `TrailerPlayer` and remote keys (starts, is put aside out of sight, is back, starts again once over, the account's trailer when the addon's does not play, off by the setting, none for a show). The trailer page in desktop Chromium with a stand-in for YouTube: where it goes on from, how soon it is back (at once; 4.3 s after two minutes; it was nearly 7 s), and slow starts and stalls (never shown before, now after 10 to 35 s). `DetailTrailerTest`: the film's page through navigation, with its own view model, and the player handed from page to page.

The same for a trailer that comes along, also with a slow page, another film's page and a trailer that was still starting. YouTube's real player page, given a test clip of our own in place of a film (it refuses films here), showed when its buttons are over the picture: for 4.0 to 4.2 s after a start, a jump, a pause and a tap, and not after a change of speed or size or a stall. In every one of these cases the trailer now comes on screen 0.2 s or more after they are gone.

**Issues discovered:** the page had one try with a player made from nothing, where Home's next poster finds it loaded; whether that is what the owner saw is not confirmed. YouTube refuses the network this was made on ("Sign in to confirm you're not a bot"), also for the web app's way of embedding, so real playback cannot be tested there. How smoothly it runs on a real Fire TV Stick is still not known, nor what the slow trailer out of sight costs it while scrolling.

**Issues fixed:** YouTube's pause sign and buttons were on the trailer of a film's page opened from its playing poster on Home (it was shown right after the jump to its start). A tap or a pointer on a trailer no longer brings them up either, and every trailer is kept unseen 0.3 s longer, as the last of them was still fading. Every trailer, on Home too, was started twice: the effect saw its box before its key had changed. A trailer may now come a little sooner.

## Post-Milestone-211 -- TV: on Amazon's devices trailers play in a window of their own

**Status:** On a branch, not released. (main still has the first answer to this: trailers off on Amazon's devices until turned on. This takes its place.) It plays on the owner's Firestick.

**Context:** After 0.8.0 the owner's Firestick showed a grey box where trailers should play, with their sound. Others report the same of apps that use Amazon's web view since about 11 October 2026 (community.amazondeveloper.com/t/29748); there is no answer from Amazon. A test page with the same trailer shown in 19 ways, on that Firestick, showed what matters: inside the app's page it never had a picture (bare, cropped, rounded, see-through, as a hardware layer, after another video, as large as the screen), and in a window of its own always (any size, cropped, rounded, see-through until it plays, with other windows on it, moving).

**Changes:**
- `trailersNeedWindow` (the maker is Amazon): `TrailerPlayer` puts its web view in a `TrailerPane`, a panel window that never takes the remote's focus, instead of in the page's `TrailerBox`. Everywhere else nothing has changed.
- The window is where the picture is: inside the white line of a poster on Home, with the same round corners, cut off under the top bar. It does not move with the page: moved on every frame it made the owner's Firestick stutter while a film's page scrolled. It is gone at the first movement (the page's own picture is under it), and put at its new place once all has been at rest for 0.2 s. It is see-through until the trailer plays, and at once when the page is left, another poster is chosen, a poster's menu opens, or the trailer ends or is put aside.
- The page can't draw on it, so the film's picture that fades away, and on Home the logo, labels, tick and progress bar, are in one more window above it (`WindowedTrailer`, a `Popup`).
- A trailer that comes along from Home to the film's page stays in its window, unseen.
- Test versions only (`app/src/debug`, in no release): `TrailerTestActivity`, the second page of the two used for this. `adb shell am start -n com.mangotv.app/.debug.TrailerTestActivity`, then Left / Right.

**Tests performed:** `TrailerWindowTest`: Home and a film's page with a remote (where the windows are, their order, when they are seen, the menu, the next poster, the end, the way to the film's page, scrolling, nothing left behind). The test page's keys and windows, and that the release manifest has none of it. The whole unit test suite.

**Issues discovered:** the app can't tell that a picture is missing: YouTube's page is closed to it. The checks before 0.8.0 were on Google's web view only. Only one model of Fire TV was tried.

**Issues fixed:** the grey box in place of trailers on a Firestick.
