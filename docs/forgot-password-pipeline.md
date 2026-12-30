# Forgot Password Pipeline
How a password reset works across pages, spring and flask: the primary verified path, the legacy paths and the security mechanisms.
- permalink: /spring/forgot-password-pipeline/

How password reset works across `pages`, `spring`, and `flask` — the three independently-versioned pieces of the same full-stack app. Current as of 2026-12-29.

> ### Before you deploy
>
> Check these in the target environment:
>
> - Flask's `users` table and Spring's `person` table each have a `token_version` column (see "Session/token invalidation" below). Flask's `scripts/db_upgrade.py` adds its column when it is missing. Spring runs with `ddl-auto=none`, so a database without the column needs `ALTER TABLE person ADD COLUMN token_version bigint NOT NULL DEFAULT 0;`.
> - Both `.env` files hold the same `RESET_TOKEN_SECRET`. Without it neither backend can sign or check a reset token.

## Summary

There are **three distinct reset paths** live in the system today. Only one of them is the advertised, primary path; the other two remain reachable but unlinked from the main UI.

| Path | Verifies identity via | User picks own password? | Status |
|---|---|---|---|
| OAuth + Student ID (primary) | Google Sign-In + student ID digit match | Yes | Live, advertised everywhere |
| Email code (legacy) | Emailed one-time code | No — reset to `DEFAULT_PASSWORD` | Live, reachable only by direct link |
| Admin reset | Admin's own session | No — reset to `DEFAULT_PASSWORD` | Live, admin portal only |

**Before treating any of this as hardened:** see "Known gaps" below. Session/token invalidation on password change (the most significant item) has since been fixed on both backends' JWT paths and on Flask's session path — see "Security mechanisms." Spring's separate MVC session path (`HttpSession`, form login under `/mvc/**`) is ended by the OAuth reset only; other password changes leave it open.

## System roles

- **`pages`** — the only frontend. Owns the reset wizard UI (`navigation/authentication/support.md`) and the two "Forgot Password?" entry points (its own `login.md`, plus Spring's server-rendered `login.html`).
- **`spring`** — the identity authority. Verifies who's requesting a reset, issues signed reset tokens, and is the only system that decides whether a reset is allowed.
- **`flask`** — the system of record for the password itself. It doesn't decide *whether* a reset is allowed (Spring's OAuth+student-ID check remains the only gate) but it's the first of the two backends to actually write the new password, verifying the frontend's reset token itself rather than trusting a call from Spring. See "Architecture: no backend-to-backend sync" below.

## Primary flow: OAuth + Student ID verified reset

```mermaid
sequenceDiagram
    participant U as User (browser)
    participant P as pages (support.md)
    participant S as spring
    participant G as Google
    participant F as flask

    U->>P: Click "Forgot Password?"
    P->>U: Step 1 — enter GitHub uid
    U->>P: Submit uid
    P->>U: Step 2 — "Sign in with school account"
    U->>G: Google Identity Services sign-in
    G-->>P: idToken (credential)
    P->>S: POST /mvc/person/reset/oauth/verify {uid, idToken}
    S->>S: Check rate limit (3 / 15 min)
    S->>G: Verify idToken server-side (tokeninfo)
    S->>S: Match email domain + last 5 digits vs sid
    alt verified
        S-->>P: {verified: true, resetToken}
        P->>U: Step 3 — choose new password
        U->>P: Submit new password
        P->>F: POST /api/reset-password {uid, resetToken, newPassword}
        F->>F: Verify + consume token, PBKDF2-hash, save
        F-->>P: 200 OK
        P->>S: POST /mvc/person/reset/oauth/complete {uid, resetToken, newPassword}
        S->>S: Validate + consume token, BCrypt-hash, save
        S-->>P: 200 OK
        P->>U: Redirect to /login
    else denied or rate-limited
        S-->>P: 403 / 429 (identical body either way)
        P->>U: Generic failure message
    end
```

### Step by step

1. **Entry points** — `pages/_layouts/profile.html` and `pages/navigation/authentication/login.md` both link to `/support?topic=reset`, which deep-links straight into the wizard. Spring's own `login.html` (served at `/login` on the Spring origin) links to the same wizard cross-origin, resolving the `pages` host from `localhost:4000` or `pages.opencodingsociety.com` depending on environment.

2. **Step 1 — identify the account.** User enters their GitHub `uid` in `support.md`. Nothing is sent to the server yet.

3. **Step 2 — prove ownership via Google.** Google Identity Services renders a sign-in button. On success, the browser gets an `idToken` and the frontend POSTs `{uid, idToken}` to `spring`'s `POST /mvc/person/reset/oauth/verify`.

   Server-side, in order:
   - Rejects unknown uids, admin accounts, and seeded default accounts.
   - Checks the shared rate limiter (`ResetCode.canIssueResetCode`) — 3 requests per rolling 15-minute window per uid, plus one active token at a time. Fails with `429` if exceeded.
   - Verifies the Google ID token server-side against Google's tokeninfo endpoint (`GoogleIdTokenVerifier`) — checks `aud`, `iss`, and `email_verified`.
   - Regex-matches the verified email against the school domain pattern and extracts the trailing 5 digits.
   - Compares those digits to the last 5 digits of the account's `sid` on file.
   - On success, issues a single-use, HMAC-SHA256-signed reset token (5-minute TTL) via `ResetCode.GenerateResetCode`.

   **Every denial path returns an identical response body** (`{"verified":false}`), regardless of which check failed — this is deliberate, so the endpoint can't be used to enumerate valid uid/sid pairs. The specific reason is only ever written to the server log.

4. **Step 3 — set the new password, Flask first.** Flask is the system of record for identity (see "Architecture: no backend-to-backend sync" below), so the frontend calls it directly, before Spring: `POST {uid, resetToken, newPassword}` to `flask`'s `POST /api/reset-password`. Flask verifies the token's HMAC-SHA256 signature and expiry itself — no network call back to Spring — using `RESET_TOKEN_SECRET`, which both `.env` files must hold identically, and enforces single-use locally too. On success Flask hashes the password (PBKDF2-SHA256) and saves it — this is the authoritative write.

5. **Step 4 — sync Spring.** Only after Flask confirms success, the frontend POSTs the *same* `{uid, resetToken, newPassword}` to Spring's `POST /mvc/person/reset/oauth/complete`. Spring validates and consumes its own copy of the token (single-use — a second attempt with the same token fails), requires the password be at least 8 characters, BCrypt-hashes it, and saves it. If this call fails after Flask already succeeded, the reset is still reported as successful to the user; Spring's copy just falls behind until their next successful reset syncs it again.

### Architecture: no backend-to-backend sync

**Changed 2026-09-08.** An earlier version of this flow had Spring call Flask directly after completing its own reset (`FlaskPasswordSync.syncPassword`, a server-to-server POST to `flask`'s `/api/internal/sync-password`, gated by a static shared secret). `jm1021` closed the PR that introduced it (spring #169) as banned by design: *"Flask is the System of Record for user identity. Spring is a synchronized replica and should not independently become the source of truth... This avoids creating a new privileged Flask → Spring or Spring → Flask communication path."* His prescribed shape is frontend-mediated in both directions — `Frontend → Flask` to obtain/apply the authoritative state, `Frontend → Spring` to apply the synchronized state — the same pattern the logged-in profile-password-change path already uses (`profile.html`'s `saveChanges()` calls Flask and Spring separately with the same plaintext password; each backend hashes its own copy independently).

Steps 3–4 above implement that: the frontend calls Flask first (authoritative write) and Spring second (sync), never one backend calling the other. Both backends are independently configured with the same `RESET_TOKEN_SECRET` and each verifies the token's HMAC locally, so no request ever crosses between `spring` and `flask` directly — the token is only ever carried by the frontend, exactly like the `uid`/`newPassword` it travels alongside.

## Reset tickets (not built in Spring)

On a `429` the wizard in `support.md` shows a **"Request a Ticket Instead"** button that calls `POST /mvc/person/reset/ticket`. The Spring side of that (spring #171) was closed without being merged, so the route does not exist and the button always ends in an error. A rate-limited user has to wait out the 15-minute window or ask an admin for a reset.

## Legacy paths (still live, no longer advertised)

**"Unlinked" is not "disabled."** Nothing below has been removed or gated off — de-linking the old "Forgot Password?" button only stops people from *discovering* these routes through the UI. Anyone who already has the URL, or finds it in browser history / an old bookmark / this document, can still hit them directly and they work exactly as before. That's security through obscurity, not a control. If these flows are genuinely no longer needed, actually disabling the endpoints (403 them, or delete the code) would be the stronger fix; that hasn't been done.

**Email-code reset** (`Flow A`) — `GET /mvc/person/reset` → `POST /mvc/person/reset/start` emails a signed code via FormSubmit.co → `POST /mvc/person/reset/check` verifies it. On success, the account's password is set to the env-configured `DEFAULT_PASSWORD`, **not** a user-chosen password — the user is expected to log in and change it. This flow shares the same `ResetCode` rate limiter and token machinery as the OAuth flow. It's no longer linked from any "Forgot Password?" button (Spring's `login.html` was repointed to the OAuth wizard), but the routes themselves are untouched and still work for anyone with a direct link.

This flow also routes the reset code through **FormSubmit.co**, a third-party form-relay service — the code is effectively a bearer credential in transit through infrastructure this project doesn't control. Their logging/retention policy hasn't been reviewed here; worth checking before treating this path as low-risk.

**Admin reset** (`Flow B`) — two independent implementations, both admin-only, both reset straight to `DEFAULT_PASSWORD` with no token involved:
- Spring: `POST /mvc/person/reset/admin/{id}` (the "Reset Password" button in the person-admin table).
- Flask: `POST /users/reset_password/<int:user_id>`.

They don't call each other — an admin using Spring's button does not sync to Flask, and vice versa.

## Security mechanisms

- **Token signing** — `ResetCode` signs tokens as `base64(uid).expiresAt.nonce.HMAC-SHA256(uid.expiresAt.nonce)`, keyed by `RESET_TOKEN_SECRET`. The signing key is resolved the same way as other cross-service secrets in this codebase (env var, then `.env` via the Dotenv library) and the app **refuses to sign tokens** if it's unset, rather than falling back to a randomly generated key — an earlier version of this code did fall back silently, which meant every restart silently invalidated all outstanding tokens without anyone noticing.
- **Rate limiting** — 3 requests per rolling 15-minute window per uid, shared between the OAuth and email-code flows, tracked in-process (acceptable given this deploys as a single Spring instance, per its `docker-compose.yml`).
- **Enumeration resistance** — the OAuth verify endpoint's failure responses are indistinguishable regardless of cause (unknown uid vs. sid mismatch vs. bad token all return the same shape).
- **Password storage** — Spring hashes with BCrypt; Flask hashes independently with PBKDF2-SHA256. They're separate hashes of the same plaintext, computed at sync time — not shared or convertible between the two backends.
- **Inter-service auth (superseded 2026-09-08 — see "Architecture: no backend-to-backend sync" above)** — there is no longer a Spring → Flask network call for this flow at all, so there's no shared-secret-gated endpoint and no plaintext-password-in-transit-between-backends question to mitigate. Both backends instead independently verify the same HMAC-signed `resetToken` the frontend carries between them (`RESET_TOKEN_SECRET`, held identically in each repo's `.env`).
- **API hardening** — Flask's general-purpose user endpoints (`GET /api/user`, create/update/delete responses) previously included the PBKDF2 password hash in their JSON bodies, readable by any logged-in user, not just admins. Fixed by stripping the `password` field before those responses go out; the admin-only backup/export endpoints still include it, since restoring from a backup needs the hash to round-trip.
- **Session/token invalidation on password change.** It needs the `token_version` columns listed at the top of this document. Previously neither backend tied an issued credential to a specific password: Spring's JWT embedded only `sub` + `roles` and was checked for username-match + a static 12h expiry, nothing password-derived, no revocation registry; Flask's JWT had **no `exp` claim at all**, and Flask-Login sessions carried only a bare user id. A stolen JWT or Flask session cookie kept working indefinitely after the legitimate user reset their password specifically because they suspected compromise. **Fixed on both backends**, at the single funnel every password-change path already goes through (`PersonDetailsService.save`/`User.set_password`): a `tokenVersion`/`token_version` counter is bumped on every real password change (not on idempotent re-saves of the same hash) and embedded in issued JWTs (both backends) and in Flask-Login's session id (`get_id()` returns `"id:token_version"`, checked in `load_user`). Verified live end to end on both: fresh JWT/session → 200, password reset → the old JWT gets `401` (with an explicit "password has changed" message on Flask), the old Flask session gets redirected to `/login`, fresh login after the reset works again. **Scope note:** this covers `/api/**` on Spring (the JWT-validated surface — `JwtRequestFilter` only runs JWT checks for `/api/**` requests) and both auth paths on Flask. Spring's separate MVC session (`HttpSession`, form login under `/mvc/**`, e.g. the admin portal) is not tied to the counter. The OAuth reset ends those sessions itself (`ActiveSessions.expire` in `/reset/oauth/complete`); the email-code reset, the admin reset and a profile password change do not.

## Known gaps (not yet addressed)

These are real, open issues — not by-design tradeoffs:

- **Spring's MVC `HttpSession` path is invalidated only by the OAuth reset** (see the scope note above). Any other password change ends the JWTs but not those sessions.
- **`DEFAULT_PASSWORD`'s exposure window is unbounded.** There is no forced-password-change flag or mechanism anywhere in `Person`/`PersonDetailsService` — confirmed by grepping for it. An account reset via the email-code or admin-reset flow sits at the shared, guessable `DEFAULT_PASSWORD` indefinitely, until the user happens to log in and manually changes it. Being env-configured rather than hardcoded (see below) limits *some* exposure, but doesn't bound the window in time — an attacker who can trigger a reset (or knows one already happened) has an open account-takeover race against the legitimate user for as long as that user hasn't logged back in.

## Deliberate non-issues

A few things that look like gaps but are intentional:

- **`DEFAULT_PASSWORD` is shared and predictable** across the email-code and admin-reset flows. This is by design — it's environment-configured per deployment, not hardcoded. (The fact that it's env-configured is the intentional part; the unbounded exposure window above is not — see "Known gaps.")
- **Flask has no reset logic of its own.** It's meant to be a pure mirror of whatever Spring decides — adding independent verification to Flask would duplicate the trust boundary, not strengthen it.
- **Rate-limit state is in-memory**, not database-backed. This means a Spring restart clears everyone's rate-limit counters and any in-flight (≤5 min old) tokens. Acceptable given the single-instance deployment; would need revisiting if this ever runs behind a load balancer with multiple instances.

## Key files

| System | File | Role |
|---|---|---|
| pages | `navigation/authentication/support.md` | Reset wizard UI |
| pages | `navigation/authentication/login.md` | "Forgot Password?" entry point |
| pages | `_layouts/profile.html` | "Forgot Password?" entry point (profile page) |
| pages | `assets/js/api/config.js` | Shared `javaURI`, `GOOGLE_CLIENT_ID` |
| spring | `mvc/person/PersonViewController.java` | All reset endpoints (OAuth, email-code, admin) |
| spring | `mvc/person/Email/ResetCode.java` | Token signing, rate limiting |
| spring | `mvc/person/GoogleIdTokenVerifier.java` | Server-side Google ID token verification |
| flask | `api/user.py` (`_ResetPasswordVerified`) | Frontend-facing reset-password endpoint, local token verification |
| spring | `security/MvcSecurityConfig.java` | `permitAll()` list |
| spring | `templates/person/read.html` | Admin portal — reset-password button |
| spring | `templates/login.html` | Server-rendered login page |
| spring | `security/JwtTokenUtil.java` | JWT issuance/validation, `tokenVersion` claim |
| spring | `security/JwtRequestFilter.java` | JWT validation on `/api/**` only — see MVC-session scope note |
| spring | `security/RateLimitFilter.java` | Global per-request rate limiter (not endpoint-specific) |
| flask | `api/user.py` (`_Security`) | JWT issuance, `token_version` + `exp` claims |
| flask | `api/authorize.py` | Session/JWT validation (`auth_required`), `token_version` check |
| flask | `main.py` (`load_user`, `reset_password`) | Flask-Login session validation, admin reset-to-default route |
| flask | `model/user.py` | Password hashing, `token_version`, `get_id()` |
