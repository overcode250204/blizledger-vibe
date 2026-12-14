# SSO setup

BizLedger accepts OpenID Connect authorization-code sign-in with PKCE (`S256`). The browser stores the PKCE verifier in the current tab's `sessionStorage`; identity-service exchanges the authorization code and validates the returned ID token. Provider client secrets stay on the backend.

## Google

Create an OAuth **Web application** client. Register the exact application callback URI, for example `https://app.example.com/login`, as an authorized redirect URI. Google recommends the authorization-code model for web applications; see [Google's code-flow guide](https://developers.google.com/identity/oauth2/web/guides/use-code-model). Configure the identity-service environment:

```text
BIZLEDGER_SSO_GOOGLE_ENABLED=true
BIZLEDGER_SSO_GOOGLE_CLIENT_ID=<web-client-id>
BIZLEDGER_SSO_GOOGLE_CLIENT_SECRET=<web-client-secret>
BIZLEDGER_SSO_GOOGLE_REDIRECT_URI=https://app.example.com/login
```

The default authorization, token, and JWKS endpoints target Google's OIDC endpoints. Set `BIZLEDGER_SSO_GOOGLE_AUTHORIZATION_URI` or `BIZLEDGER_SSO_GOOGLE_TOKEN_URI` only when the provider configuration requires a different endpoint.

## Okta

Use the exact issuer for the Okta authorization server. Register the application callback URI and enable authorization-code grant. Configure:

```text
BIZLEDGER_SSO_OKTA_ENABLED=true
BIZLEDGER_SSO_OKTA_ISSUER=https://<tenant>.okta.com/oauth2/default
BIZLEDGER_SSO_OKTA_CLIENT_ID=<oidc-client-id>
BIZLEDGER_SSO_OKTA_CLIENT_SECRET=<oidc-client-secret>
BIZLEDGER_SSO_OKTA_JWKS_URI=https://<tenant>.okta.com/oauth2/default/v1/keys
BIZLEDGER_SSO_OKTA_AUTHORIZATION_URI=https://<tenant>.okta.com/oauth2/default/v1/authorize
BIZLEDGER_SSO_OKTA_TOKEN_URI=https://<tenant>.okta.com/oauth2/default/v1/token
BIZLEDGER_SSO_OKTA_REDIRECT_URI=https://app.example.com/login
```

The client ID and secret must belong to the same provider application. The redirect URI must exactly match the value registered at the provider and returned by the challenge endpoint. The backend rejects non-HTTPS provider endpoints and non-loopback HTTP redirect URIs.

## Secret handling

Keep `BIZLEDGER_SSO_*_CLIENT_SECRET` in the backend's secret manager or runtime environment. Do not put it in Vite variables, browser storage, source files, or frontend configuration. `infra/.env.example` contains placeholders only. HTTP callback URIs are allowed only on loopback for local development; use HTTPS for deployed environments.

SSO requires a provider registration and matching redirect URI. The automated tests use a local token-endpoint stub; they do not prove a live Google or Okta login.

## Browser session after authentication

Password login, tenant registration, and SSO return an access JWT in the JSON response and set `BIZLEDGER_REFRESH_TOKEN` as an HttpOnly, SameSite=Lax cookie. The cookie defaults to `Secure` and is scoped to `/identity-service/api/v1/auth`; configure `BIZLEDGER_AUTH_REFRESH_COOKIE_SECURE=false` only for local HTTP development, and override `BIZLEDGER_AUTH_REFRESH_COOKIE_PATH` only when the gateway path changes. Refresh lifetime defaults to seven days and can be changed with `BIZLEDGER_JWT_REFRESH_TOKEN_EXPIRATION_DAYS`.

`POST /api/v1/auth/refresh-token` rotates the cookie. The database stores only a SHA-256 hash of each opaque refresh secret; reuse of a rotated token revokes its token family. Access JWTs carry that family ID as `sid`. Logout writes a Redis revocation marker for the family and expires the browser cookie; Gateway and Identity reject access JWTs with a revoked `sid`. Source and unit tests cover this path, but a live shared-Redis logout-to-request flow has not been verified.

Protected requests require the Gateway and Identity service to reach the same Redis instance. Both read the `BIZLEDGER_REDIS_HOST`, `BIZLEDGER_REDIS_PORT`, and `BIZLEDGER_REDIS_PASSWORD` settings. The Redis Compose service requires a password; use the same generated value for the service and both applications. Gateway and Identity fail closed when Redis cannot check the revocation marker.
