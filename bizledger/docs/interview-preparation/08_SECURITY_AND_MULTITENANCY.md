# 08 — Security and multi-tenancy

## Authentication path

1. Identity `AuthService.login` finds the user by normalized email, checks active status, compares BCrypt password hash, loads roles/permissions and asks `JwtTokenService` to sign an access token.
2. JWT includes issuer, subject, user ID, tenant ID, email, roles, permissions, issue time and expiry. Config Server identity config sets issuer `bizledger` and access expiration 60 minutes. There is no implemented refresh-token endpoint/controller in this repository despite Gateway route/README references.
3. Gateway `AuthenticationFilter` verifies the token signature with the same configured HMAC secret and expiration parsing, then writes identity claims into `X-*` headers for downstream services.
4. Catalog, Inventory, Order, Payment and Audit `InternalGatewayAuthenticationFilter` read those headers and create a Spring `Authentication` principal/authorities. They do **not** independently validate JWT or a cryptographic signature on the headers.

Evidence: `AuthService.login` (`identity-service/.../service/impl/AuthService.java:138–158`); `JwtTokenService` (`.../JwtTokenService.java:28–68`); Gateway `AuthenticationFilter.java:84–108`; common `InternalGatewayAuthenticationFilter.java:21–65`.

## Authorization and role permission mismatch

Spring method security is enabled in Identity, Catalog, Inventory, Order, Payment and Audit. Protected business controllers use authorities such as `product:read`, `product:write`, `inventory:read`, `order:write`, `payment:read`.

Regular tenant registration creates permissions named `product.manage`, `inventory.manage`, `order.create`, `order.approve`, `payment.manage`, `report.view`, and `user.manage` (`AuthService.java:32–39`). Those values do not satisfy the colon-form `@PreAuthorize` requirements. Also, the regular registration loop calls `assignPermissionToRole(owner.getId(), permission.getId())`; the repository's first argument maps to `role_permission.role_id`. The SSO registration path uses `ownerRole.getId()` correctly. These are concrete signs that newly registered tenants may fail to receive the roles/authorities needed to call product/order/inventory/payment APIs.

Audit endpoints have no `@PreAuthorize` authority check beyond requiring an authenticated principal; tenant header filtering is the main data scope. Category endpoints also do not specify fine-grained authority annotations, though service Security requires an authenticated user.

## Security issues to prioritize

### 1. Unsigned identity headers are treated as authentication

`InternalGatewayAuthenticationFilter` trusts client-provided `X-User-Id`, `X-Tenant-Id`, `X-Roles`, and `X-Permissions`; any request with those headers is converted to an authenticated principal. The intended assumption is “only Gateway can set them,” but there is no mTLS, shared HMAC assertion or network isolation policy in source. If a service port is reachable directly, a caller can forge identity and tenant/permission values. This is **High severity** if service ports are externally reachable.

### 2. API Gateway is not the only security boundary

Several services expose `server.port` locally and Docker Compose application stanzas are commented. The README does not establish a private-only network for direct service access. Downstream services should validate signed credentials or accept only authenticated internal traffic; Gateway filtering alone is not a durable boundary.

### 3. Notification tenant group is client-controlled

`NotificationHub.OnConnectedAsync` reads tenant ID from query or header and adds the socket to that SignalR group. No authentication/authorization scheme is configured in `Program.cs`; `UseAuthorization` is called without a configured authentication provider. A client can choose a tenant group and receive that group's broadcasts. This is **High severity** for multi-tenant notification privacy.

### 4. OIDC validator has fail-open signature paths

`OidcTokenValidator.parseAndValidateToken` explicitly returns claims for the mock signature string `signature`; it also logs and continues if a `kid` is absent or no matching JWKS key is found. It checks expiration only when `exp` exists, uses substring issuer checks for some providers, and does not check audience/nonce here. If the SSO login endpoint is exposed, these are **Critical/High** authentication risks; this is a source review finding, not a live exploit test.

### 5. Compliance endpoints do not enforce target tenant

`requestDataExport(subjectId)` and `requestErasure(subjectId)` search by any UUID/email globally and never compare target user tenant with authenticated caller tenant. The controller checks a compliance authority, but a privileged user in one tenant may target a different tenant if granted that permission. **High** cross-tenant authorization risk.

### 6. Authenticated `/me` is not wired correctly

Identity permits `/api/v1/auth/**`, and `JwtAuthenticationFilter` skips any path starting with `/api/v1/auth`. `AuthController.me` expects an `AuthenticatedUser` through `@CurrentUser`. A custom resolver exists but no `WebMvcConfigurer` registration was found; its implementation throws when there is no authenticated user. Gateway's route may require JWT, but the downstream Identity filter still skips this path. Treat the `/me` endpoint as nonfunctional/unverified.

## JWT, expiry, revocation and secrets

- Passwords use BCrypt (`SecurityConfig.passwordEncoder`).
- Identity sets an issuer and 60-minute access lifetime via Config Server; local `application.yaml` has a differently named `bizledger.jwt.expiration` property that does not match `JwtProperties.accessTokenExpirationMinutes`.
- Token is self-contained with roles/permissions. Permission changes do not invalidate already issued tokens until expiration; there is no token denylist/revocation store in the repository.
- `AuthResponse` returns only access token. Config/Gateway mention refresh-token paths but no refresh token logic/controller was found.
- JWT secret, DB credentials and Elasticsearch credentials appear in checked-in YAML/Compose values. They look like development secrets; no Vault/KMS/secret manager wiring is present. Do not expose the literal values in interview materials.
- Gateway verifies signature but does not call `requireIssuer(...)` in its parser, while Identity `JwtTokenService.parseToken` does require issuer. This is a validation-policy difference worth aligning.

## API keys and rate limiting

- Identity has API-key CRUD and an `api_key` table with tenant/user, key hash, scopes, expiry and last-used fields. `ApiKeyService` stores/revokes records. No servlet filter/handler authenticates an incoming API key against this table; call it “API-key records/management,” not verified M2M authentication.
- Gateway has Redis reactive dependency and a `KeyResolver`, but no active `RequestRateLimiter` route configuration was found. Catalog defines a Redis cache manager but no `@EnableCaching` exists. `SsoMfaComplianceService` also has a per-process in-memory token bucket only for a rate-limit inspection endpoint; it is not an enforcement layer on login or all requests.

## CORS and request validation

- Gateway Config Server allows only `http://localhost:5173`, standard methods and all headers. This is dev-oriented configuration.
- .NET uses `SetIsOriginAllowed(_ => true).AllowCredentials()`, meaning any Origin is allowed with credentials. This is a risky production policy.
- Order request DTO has `@Min(1)` for line quantity and is called with `@Valid`; Inventory direct adjustment/reserve inputs are plain request params with no equivalent `@Positive` validation. `reserveStock` uses quantity from event payload without a positive check.
- SignalR route and Notification API lack an authentication policy; the controller itself is empty.

## Tenant isolation pattern

The normal Java pattern is shared tables with `tenant_id` columns and tenant-qualified repository methods. Gateway derives tenant from JWT and forwards it; DB indexes often include tenant. This is row-level tenancy, not the “UUID partitioning” claimed by README: no PostgreSQL `PARTITION BY` statements were found.

Tenant scoping is uneven in code: see [07_DATABASE_AND_CONSISTENCY.md](07_DATABASE_AND_CONSISTENCY.md). Strong interview answer: “We apply tenant predicates in the data access layer where demonstrated, and the Gateway claims are the source for tenant context; I would harden the boundary by validating signed identity at each service or enforcing private network/mTLS, and would close the specific tenant predicate gaps.”

## Interview answer: “Is the Gateway the security boundary?”

**Short:** “It validates JWT and forwards identity headers, but the services trust those headers. Without private network isolation or signed internal assertions, the Gateway is not a sufficient security boundary.”

**Deep:** “Gateway parsing removes repeated token work and centralizes external authentication. The trade-off is that downstream services become dependent on trusted headers. Here the common filter constructs a Spring principal from those headers without verifying their origin. I would either validate the bearer token in each service, or have the Gateway create a signed short-lived internal assertion and restrict service ingress through private networking/mTLS. I would also align permissions and enforce tenant predicates on every repository lookup. The .NET hub needs authenticated tenant claims rather than a query parameter.”

**Evidence:** Gateway `AuthenticationFilter`, common internal filter, service SecurityConfig, NotificationHub. **Follow-up:** “What if a service is accessed directly?” **Avoid:** saying headers are trustworthy because they start with `X-`.
