# Admin-assisted account recovery

V19 adds explicit assisted recovery without adding an email provider, SMS gateway, broker or scheduler. There is no public username/email reset-request endpoint because verified delivery addresses and an approved identity-verification process are not configured. An authorized operator must verify the person through the organization's process and hand the token over through an approved confidential channel. This implementation does not send messages or prove that manual handoff occurred.

## Issue and revoke

`POST /api/v1/users/{user}/password-reset-grants`

Body: `expectedVersion` (current target account version), `currentPassword` (operator's password), `reason`. Requires a current authenticated session, CSRF, organization `USER_MANAGE` **and** new `PASSWORD_RESET_ISSUE`, current-password reauthentication, and the existing user-delegation ceiling. Operators cannot issue recovery for themselves or take over an account whose retained permissions exceed their own organization capabilities. No automatic role grant is introduced. Deactivated targets must first go through the normal activation workflow; recovery never activates an account.

The 201 response contains `grantId`, `token`, `expiresAt`, and is marked `Cache-Control: no-store` / `Pragma: no-cache`. The token is returned only by issuance; there is no token retrieval/list/download endpoint. It contains 32 cryptographically random bytes encoded as 43 URL-safe characters. Only a SHA-256 token hash is stored, never the bearer token or a reset URL. Issuance does not change the target password, activation or sessions. A new grant revokes all prior unended grants for that target within the same transaction. Repeating issuance intentionally creates a replacement secret; no `Idempotency-Key` is supported because storing/replaying a plaintext secret would violate this boundary.

`POST /api/v1/users/{user}/password-reset-grants/{grant}/revocation` uses the same body, reauthentication, target version and authority checks. It records REVOKED and returns 204. It does not alter the target password or disable their normal login. Revocation is retained; an already-ended or mismatched grant returns 409.

## Redeem

`POST /api/v1/auth/password-resets`

Body: `token`, `newPassword`. This exact POST is accessible without login but requires a fresh anonymous-session CSRF token from `/api/v1/auth/csrf`. Use an anonymous browser/session for recovery; existing stale or temporary-password sessions remain subject to the normal session filter. Tokens are carried only in request bodies, not URLs/query strings or logging fields.

Redemption checks expiry, one-time state, target activation/current account and authorization versions, issuer activation/password setup/authorization version, current issuer organization capabilities, and the delegation ceiling again. A role/account/password change can invalidate a pending grant even before expiry. Issuer authority is not trusted merely because it existed at issuance. Unknown, malformed, expired, superseded, revoked, used or state-invalid tokens produce the same `INVALID_PASSWORD_RESET` response without revealing a login or target ID. Malformed request shapes and password-policy violations still use normal request validation errors. This is not a public account-enumeration service.

New passwords use the existing policy and PasswordEncoder: at least 12 characters, at most 72 UTF-8 bytes, no reuse of the current password. A weak/reused password does not consume a valid token. The selected password is permanent; successful recovery clears temporary-password setup, bumps authorization and optimistic account versions, and atomically records REDEEMED plus required audit. Existing sessions fail their normal fresh-version check on subsequent requests. Redemption does not create an authenticated session; its request session is invalidated and a normal login is required. No roles, assignments, financial records or account activation state are changed.

Unknown/ended/expired secrets are rejected before acquiring the global privileged-write lock. Valid candidates are reloaded and rechecked under that lock. Competing redemptions therefore commit only one credential rotation. Audit failure rolls back the password change and token ending, allowing a retry within validity/rate limits. Expiry is checked again after password encoding to avoid crossing the expiry boundary during hashing. Flyway V19 retains grant/endings as immutable metadata, prevents multiple unended grants per account, and defers a check that REDEEMED commits the expected account/version rotation. The plaintext token is not cached in idempotency records or audit data. Credential-bearing DTO string representations are redacted.

## Lifetime and throttling

`shg.security.reset-ttl-minutes` defaults to 15 and must be 1–60. Five-minute recovery rate buckets default to `shg.security.reset-key-limit=5` and `shg.security.reset-address-limit=20`, both positive. Issuance and redemption use separate purpose/key/address namespaces in the existing PostgreSQL rate-bucket store, without reusing login capacity or storing tokens/addresses as plaintext keys. Issuance keys identify the operator, so changing target accounts does not bypass the operator limit. Redemption keys use the submitted secret. Every attempt consumes capacity, including successful or invalid requests, and counters persist in a separate transaction despite later request rollback. Throttled calls return 429. Review deployment NAT/proxy load before choosing operational values; existing Nginx trusted-address controls still apply.

Actions `PASSWORD_RESET_ISSUED`, `PASSWORD_RESET_REVOKED` and `PASSWORD_RESET_COMPLETED` retain safe grant/issuer identifiers and timestamps, with normal actor authority snapshots. Tokens, hashes, current/new passwords and handoff channel contents are excluded from audit changes. User-supplied reasons should avoid secret/personal data. Old expired grant metadata remains retained; production retention/cleanup policy is separate work.

The token design follows the [OWASP Forgot Password guidance](https://cheatsheetseries.owasp.org/cheatsheets/Forgot_Password_Cheat_Sheet.html): strong random secrets, secure storage, short validity, single use, session invalidation and no automatic login. An operator-visible bearer grant is specifically an assisted support mechanism, not proof of a user's email/phone ownership.

## Remaining gates

Verified recovery contacts, automated delivery and notifications, MFA recovery, approved operator identity-verification procedures and sole-administrator emergency recovery remain pending. A sole Admin cannot bypass self-reset denial using this endpoint; use a separately approved operational recovery process, not a built-in default credential or public backdoor. Production acceptance must include secure handoff procedures, token redaction at proxies/monitoring, expiry/rate-limit settings and recovery audit monitoring. No external message is sent by this increment.
