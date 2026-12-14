# BizLedger — Extended FRD Addendum (30 Additional APIs)

> Companion document to `FRequirement.md`. Adds **7 new modules (FR-EXT-01 → FR-EXT-07)**
> and **30 APIs** that push BizLedger from "solid CRUD microservices" toward the kind of
> platform-engineering surface area that reads well on a senior/staff-level CV: real-time
> systems, identity federation, ML-assisted search, resilience engineering, data compliance,
> and payment lifecycle depth.
>
> Each module lists: the FR, the APIs, **why it matters**, and the **concrete tech** to name
> on a CV if you implement it — not just "worked with APIs," but the specific pattern/tool.

---

## Module 8: Real-Time Communication & Event Fan-out (Port 8087)

**FR-EXT-01 — Push, don't poll.** Order status, inventory TTL countdowns, and approval
requests should reach the client the instant they change, and third-party systems should be
able to subscribe to BizLedger events without polling the REST API.

| # | Method & Path | Description |
|---|---|---|
| 46 | `GET /api/v1/realtime/ws` | WebSocket upgrade endpoint (SignalR-equivalent) streaming order status, inventory, and notification events scoped to the authenticated tenant. |
| 47 | `GET /api/v1/realtime/events/stream` | Server-Sent Events fallback for clients/proxies that can't hold a WebSocket open. |
| 48 | `POST /api/v1/webhooks/subscriptions` | Register an outbound webhook (URL + event types) for a customer's own integration. |
| 49 | `GET /api/v1/webhooks/subscriptions` | List a tenant's active webhook subscriptions and their recent delivery health. |
| 50 | `DELETE /api/v1/webhooks/subscriptions/{id}` | Revoke a webhook subscription. |
| 51 | `POST /api/v1/webhooks/subscriptions/{id}/test` | Send a signed test payload so the customer can verify their receiver before going live. |

**Implementation notes:** erasure redacts Identity and revokes credentials/sessions; Notification removes recipient-bound messages in the event tenant and acknowledges completion to Identity. Other service work remains pending, and financial retention requires a tenant-approved policy. Export currently includes the Identity profile only and reports the services still missing.

**CV-worthy tech:** WebSocket / SignalR, Server-Sent Events, Kafka consumer fan-out to per-tenant topics, webhook signing (HMAC), retry/backoff + dead-letter queue design.

---

## Module 9: Identity Federation, MFA & Machine-to-Machine Access (Port 8088)

**FR-EXT-02 — Enterprise customers don't want another password.** Support SSO into existing
corporate identity providers, add a second authentication factor, and let integrations
authenticate without a human in the loop.

| # | Method & Path | Description |
|---|---|---|
| 52 | `GET /api/v1/auth/sso/{provider}/authorize` | Start a configured OIDC authorization-code flow. Returns state, nonce, client ID, authorization URI and redirect URI; sets an HttpOnly state cookie. |
| 53 | `POST /api/v1/auth/sso/{provider}/callback` | Exchange the IdP authorization code using state, nonce and PKCE verifier for a BizLedger session. Requires the matching state cookie; SAML assertion flow is not implemented. |
| 54 | `POST /api/v1/auth/mfa/enroll` | Enroll a user in TOTP-based multi-factor authentication (returns a provisioning QR secret). |
| 55 | `POST /api/v1/auth/mfa/verify` | Verify a TOTP code and elevate the session's authentication assurance level. |
| 56 | `POST /api/v1/api-keys` | Issue a scoped, tenant-bound API key for server-to-server integrations. |
| 57 | `DELETE /api/v1/api-keys/{id}` | Revoke an API key immediately (propagates to the gateway's key cache within seconds). |

**Implementation notes:** erasure redacts Identity and revokes credentials/sessions; Notification removes recipient-bound messages in the event tenant and acknowledges completion to Identity. Other service work remains pending, and financial retention requires a tenant-approved policy. Export currently includes the Identity profile only and reports the services still missing.

**CV-worthy tech:** OAuth 2.0 / OIDC, SAML 2.0, TOTP/MFA (RFC 6238), API key lifecycle management, Redis-backed auth caching.

---

## Module 10: Intelligent Search & Recommendations (Port 8082 ext. + 8089 ML service)

**FR-EXT-03 — Search should finish your sentence, and the catalog should sell itself.**
Extend the existing Elasticsearch integration from "search" to "search intelligence."

| # | Method & Path | Description |
|---|---|---|
| 58 | `GET /api/v1/products/autocomplete` | Type-ahead suggestions via an Elasticsearch completion suggester (sub-50ms). |
| 59 | `GET /api/v1/products/{id}/recommendations` | "Customers who bought this also bought…" via collaborative filtering. |
| 60 | `POST /api/v1/search/reindex` | Synchronously reconcile the signed tenant's products with Elasticsearch in 500-record pages; response includes indexed/deleted counts and duration. Requires OWNER/ADMIN with `product:write`. No durable job/progress endpoint yet. |
| 61 | `GET /api/v1/search/analytics` | Tenant-scoped PostgreSQL aggregates for the top ten queries over seven days: search count, result items served, and zero-result events. CTR is null until click tracking is implemented. |

**Implementation notes:** erasure redacts Identity and revokes credentials/sessions; Notification removes recipient-bound messages in the event tenant and acknowledges completion to Identity. Other service work remains pending, and financial retention requires a tenant-approved policy. Export currently includes the Identity profile only and reports the services still missing.

**CV-worthy tech:** Elasticsearch completion suggester & relevance tuning, batch recommendation pipelines (Spark/Flink), async job orchestration with progress polling.

---

## Module 11: Platform Resilience & Feature Delivery (Port 8090)

**FR-EXT-04 — Ship safely, degrade gracefully.** Kubernetes needs real health probes, product
needs to ship behind flags, and every tenant needs a fair, enforced quota.

| # | Method & Path | Description |
|---|---|---|
| 62 | `GET /api/v1/health/liveness` | Kubernetes liveness probe — "is the process alive." |
| 63 | `GET /api/v1/health/readiness` | Readiness probe — checks DB, Kafka, Elasticsearch, and Redis connectivity before accepting traffic. |
| 64 | `GET /api/v1/feature-flags` | Resolve the flag set active for the current tenant/user (percentage rollout, tenant allow-list, kill switch). |
| 65 | `PUT /api/v1/feature-flags/{key}` | Update a flag's rollout rules (admin-only, audited). |
| 66 | `GET /api/v1/rate-limits/{tenantId}` | Current token-bucket consumption and remaining quota for a tenant, surfaced back to the customer's own dashboard. |

**Implementation notes:** erasure redacts Identity and revokes credentials/sessions; Notification removes recipient-bound messages in the event tenant and acknowledges completion to Identity. Other service work remains pending, and financial retention requires a tenant-approved policy. Export currently includes the Identity profile only and reports the services still missing.

**CV-worthy tech:** Kubernetes liveness/readiness probes, circuit breaker pattern (Resilience4j/Polly), feature-flag systems (LaunchDarkly-style), distributed rate limiting (token bucket in Redis).

---

## Module 12: Data Compliance & Governance (Port 8094)

**FR-EXT-05 — GDPR/CCPA aren't optional, and your SIEM team needs the audit trail too.**

| # | Method & Path | Description |
|---|---|---|
| 67 | `POST /api/v1/compliance/data-export` | Tenant-scoped Identity profile export. Response reports included and missing services; this is not yet a full cross-service archive. |
| 68 | `POST /api/v1/compliance/data-erasure` | Tenant-scoped request redacts Identity credentials/profile, revokes sessions/API keys and publishes `compliance.data-erasure.requested`; Notification removes recipient-bound records and acknowledges completion, while other services remain pending. |
| 69 | `GET /api/v1/compliance/data-erasure/{requestId}` | Reads a persisted erasure request and service status within the signed tenant. |
| 70 | `GET /api/v1/compliance/data-erasure` | Lists the latest 50 erasure requests for the signed tenant. |
| 71 | `GET /api/v1/audit-logs/export` | Streams audit events as NDJSON for ingestion into an external SIEM (Splunk, Elastic Security). |
| 72 | `POST /api/v1/cdc/subscriptions` | Register a change-data-capture consumer (Debezium-style) for a downstream data warehouse sync. |

**Implementation notes:** erasure redacts Identity and revokes credentials/sessions; Notification removes recipient-bound messages in the event tenant and acknowledges completion to Identity. Other service work remains pending, and financial retention requires a tenant-approved policy. Export currently includes the Identity profile only and reports the services still missing.

**CV-worthy tech:** GDPR/CCPA DSAR workflows, Debezium/CDC pipelines, event-driven data-warehouse sync, SIEM integration (Splunk HEC / Elastic Security).

---

## Module 13: Extended Payments & Subscription Lifecycle (Port 8085 ext.)

**FR-EXT-06 — Real billing means refunds, multi-currency, and recurring revenue, not just
"charge once."**

| # | Method & Path | Description |
|---|---|---|
| 71 | `GET /api/v1/fx-rates` | Live multi-currency conversion table used for cross-border order pricing. |
| 72 | `POST /api/v1/payments/{id}/refund` | Partial or full refund, writing a reversal entry to the ledger rather than mutating the original transaction. |
| 73 | `GET /api/v1/subscriptions` | List recurring billing subscriptions for the tenant. |
| 74 | `POST /api/v1/subscriptions` | Create a recurring subscription plan tied to a customer and payment method. |
| 75 | `POST /api/v1/subscriptions/{id}/cancel` | Cancel a subscription (immediate or at period end), triggering a final prorated invoice. |

**Implementation notes:** erasure redacts Identity and revokes credentials/sessions; Notification removes recipient-bound messages in the event tenant and acknowledges completion to Identity. Other service work remains pending, and financial retention requires a tenant-approved policy. Export currently includes the Identity profile only and reports the services still missing.

**CV-worthy tech:** double-entry ledger design, idempotent refund handling, subscription/dunning workflows (Temporal, Quartz), multi-currency pricing.

---

## Cross-cutting: Observability upgrade (applies to all modules above)

**FR-EXT-07 — Zipkin gets you traces; OpenTelemetry gets you traces + metrics + logs in one
vendor-neutral pipeline.** If you're already implementing FR-INF-002, migrating the
instrumentation layer to the OpenTelemetry SDK (still exporting to Zipkin, or to
Grafana Tempo/Jaeger) is one of the highest-leverage single changes for a CV: it's the
current industry-standard answer to "how do you do observability," and it plugs into the same
correlation-id propagation this project already models.

**CV-worthy tech:** OpenTelemetry SDK/Collector, distributed tracing (Zipkin/Jaeger/Tempo), structured logging correlated to trace id, RED/USE-method dashboards (Grafana + Prometheus).

---

## Summary table — module → primary CV keyword

| Module | Headline technology to put on your CV |
|---|---|
| 8. Real-Time & Webhooks | WebSocket / SSE, Kafka fan-out, HMAC-signed webhooks |
| 9. Identity Federation | OIDC, SAML 2.0, TOTP MFA, API key lifecycle |
| 10. Search & Recommendations | Elasticsearch relevance tuning, collaborative filtering |
| 11. Resilience & Feature Delivery | K8s probes, circuit breaker, feature flags, rate limiting |
| 12. Compliance & Governance | GDPR/DSAR, Debezium/CDC, SIEM export |
| 13. Payments & Subscriptions | Double-entry ledger, dunning workflows, multi-currency |
| Cross-cutting | OpenTelemetry |

**Suggested order to implement (highest CV signal per hour of work):** Module 11 (health
probes + feature flags are a day of work each and instantly recognizable to any interviewer)
→ Module 9 API keys → Module 8 webhooks → OpenTelemetry migration → the rest as time allows.
