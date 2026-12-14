# Secret Rotation Runbook

Use this runbook if a BizLedger credential may have been exposed. Never put active credentials in Git, tickets, screenshots or logs. `infra/.env.example` contains placeholders and must not be used as a production secret file.

## First-party JWT signing keys

Identity signs first-party access tokens with RS256 and an explicit `kid`. Only Identity receives `BIZLEDGER_JWT_PRIVATE_KEY_PKCS8_BASE64`; Identity and Gateway receive `BIZLEDGER_JWT_PUBLIC_KEYS_JSON`, a JSON object mapping each `kid` to a Base64 DER SubjectPublicKeyInfo RSA public key. The private key is PKCS#8 DER encoded then Base64 encoded. Use RSA keys of at least 2048 bits; 3072 bits is preferred for a new production key. Gateway has verification-only code and must never receive the private key. In production, Notification authenticates the short-lived HMAC identity context signed by Gateway instead of validating client access JWTs directly. Its Testing host retains JWT authentication for isolated tests.

For routine rotation, publish a ring containing both the current and next public keys to Identity and Gateway first. Confirm both have loaded it. Then update Identity's active `kid` and matching private key and issue a token signed by that key. Keep the previous public key in the ring until the maximum access-token lifetime plus Gateway clock skew has elapsed after the last token signed by it. BizLedger's configured default access lifetime is 60 minutes; retain the old key for at least 61 minutes after the last old-key issuance, then remove it from both rings. If the access-token lifetime or skew is configured higher, retain it longer. Never remove a key while tokens carrying its `kid` can still be valid.

The active `kid` must exist in the public ring and its public key must match Identity's private key; Identity fails startup if either check fails. Unknown `kid`, unsupported algorithm and invalid signatures fail closed. Keep the private key in the Identity secret manager or a protected Identity-only secret mount. The Compose development environment passes it only to the Identity container. Do not place it in Config Server's repository, Gateway, Notification, source control, or logs.

### HS256 migration behavior

The cutover is a hard verifier switch: Gateway rejects HS256 access tokens immediately. Notification does not accept client access tokens in production; requests must pass through Gateway and carry its valid signed identity context. Existing opaque refresh-token sessions are independent of the access-token signing key and remain valid; a client with a valid HttpOnly refresh cookie can obtain a new RS256 token. A client without a valid refresh session must authenticate again. Keep the refresh-token database rows; no database cleanup is part of this migration.

### Key generation and deployment inputs

Generate the RSA pair in the approved secret-management environment. Export the private key as unencrypted PKCS#8 DER/Base64 for Identity and the public key as SPKI DER/Base64 for the public ring. Use a stable, unique `BIZLEDGER_JWT_ACTIVE_KID` such as `bizledger-2026-11`; include the matching public key in `BIZLEDGER_JWT_PUBLIC_KEYS_JSON`, for example `{"bizledger-2026-11":"<base64-spki-public-key>"}`. Add previous public keys as additional JSON entries during rotation. Keep the production private value in the Identity secret injection mechanism rather than `infra/.env.prod`.

## Gateway-to-service signing secret

Generate a separate value of at least 32 random bytes. Update the Gateway and every service that validates `X-BizLedger-Identity` (Java services and production Notification) from the same secret provider, then restart them as a coordinated change. Verify a signed request through the gateway and verify that a direct request with unsigned or old-key identity headers is rejected. Dev and production Compose require `BIZLEDGER_GATEWAY_SHARED_SECRET` for Notification as well as Gateway and the Java validators. Revoke the old key after all validators have moved. Do not reuse the JWT signing secret.

## Database and search credentials

Rotate PostgreSQL, MongoDB and Elasticsearch credentials with their owning service/provider procedure. Update the corresponding secret-store entries and dependent connection strings together; restart dependent services and verify readiness before revoking the prior credentials. For zero-downtime production rotation, provision a replacement database principal first, deploy the new principal, confirm all clients have switched, then disable the old principal. Do not delete databases or volumes as part of credential rotation.

## OIDC provider credentials

Treat OAuth client IDs as identifiers, not passwords. If a confidential client secret exists in the identity provider, rotate it in that provider and update the server-side secret store. The browser flow uses Authorization Code + PKCE S256 and the backend holds confidential client secrets. Live Google/Okta exchange still needs registered provider credentials and runtime verification.

## Verification and incident handling

1. Record which secret types and services may be affected without copying secret values into the incident record.
2. Generate new values in the approved secret manager or protected deployment environment; keep `.env` local and excluded from Git.
3. Roll out all dependent services and verify health/readiness plus authentication and tenant-isolation checks.
4. Revoke prior credentials after dependent services have switched. During the HS256 cutover, old access tokens expire immediately while valid refresh sessions can reissue RS256 tokens.
5. Scan the current tree and repository history with the organization’s secret scanner. Source placeholder scans do not prove old Git history is clean.

Actual credential rotation is an operator action and has not been performed or verified by this implementation work.
