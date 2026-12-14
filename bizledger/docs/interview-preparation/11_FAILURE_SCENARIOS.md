# 11 — Failure scenarios and production review

Severity guide: **Critical** can undermine authentication/data confidentiality or block core startup; **High** can stall or corrupt a core flow; **Medium** affects completeness/operability/performance. Severity is based on code impact, not a runtime incident.

## Prioritized findings

| Priority | Finding | Evidence | Impact | Remediation direction |
|---|---|---|---|---|
| Critical if exposed | .NET SignalR tenant group is client-selected; no auth scheme configured | `NotificationHub.OnConnectedAsync`; `Program.cs` pipeline | Cross-tenant realtime data disclosure | Authenticate socket and derive group from validated tenant claim; authorize hub and API |
| Critical if SSO enabled | OIDC signature verification can fail open (mock signature, missing `kid`, JWKS miss) | `OidcTokenValidator.parseAndValidateToken` | Forged token can create/login user | Remove mock bypass from production; fail closed; validate issuer/audience/nonce/exp and key rotation |
| High | Downstream Java services trust unsigned identity headers | `InternalGatewayAuthenticationFilter` | Direct caller can forge user/tenant/permissions if service reachable | Private network + mTLS/signed internal token or local JWT validation |
| High | New tenant role permissions do not match controller authority strings; role link uses user UUID | `AuthService.registerTenant`, `UserRoleRepository`, controllers | Registration likely fails FK insertion and owner access denied | Link permission to ownerRole; unify permission catalog/authority names |
| High | Outbox pollers in Order/Inventory/Payment are never scheduled | `@Scheduled` publisher classes; only Identity/Catalog `@EnableScheduling` | Core Kafka Saga does not progress from those outboxes | Enable scheduling/configure poller and readiness/metrics |
| High | Inbox advice is not proven wired; SpEL and table names mismatch; listeners swallow errors | common aspect + listener signatures + migrations | Duplicate/lost processing or listener startup/runtime errors | Explicit auto-config/import, parse envelope before dedupe, use matching schema and fail listener on transient error |
| High | Inventory failure result is saved then rolled back when reservation method rethrows | `InventoryServiceImpl.reserveStock` transaction/catch | Order can remain pending; no failure/compensation event | Commit failure outcome and outbox atomically without rethrowing, or move failure recording to independent transaction with careful semantics |
| High | Payment Flyway config has no matching migration location; JPA validates | payment Config Server YAML vs migration file path | Fresh payment DB likely fails startup/schema validation | Set exact location; use Flyway-only schema ownership and verify migration before release |
| High | Inventory Flyway points to payment migration directory | inventory Config Server YAML vs `migration/inventory` | Inventory migration/constraints not applied; schema drift | Correct location and validate clean DB bootstrap |
| High | Ongoing Saga has no durable timeout/reconciliation/DLQ operator path | no Saga scanner/table; publisher marks FAILED, consumer catches | Stuck orders and silent event loss; no recovery visibility | Track attempts/age, retries/DLT, reconciliation worker and operator replay |
| High | Compliance export/erasure targets users globally with no caller-tenant check | `SsoMfaComplianceService.requestDataExport/requestErasure` | Cross-tenant data export/anonymization | Bind subject lookup to authenticated tenant; audit and validate permission |
| High | Order/Payload outbox and JPA table mappings disagree | Order V1 SQL vs Order/OrderItem/OutboxEvent `@Table`; config `ddl-auto:update` | Duplicate tables, runtime schema drift and migration surprises | Align mappings/migration; remove automatic schema update in production |
| Medium/High | Catalog category association existence check is not tenant-qualified | `ProductService.createProduct` | One tenant may attach product to another tenant's category | Query by `(categoryId, tenantId)` and enforce composite FK/constraint |
| Medium/High | Order callbacks ignore tenant in lookup; manual approve can bypass reservation | `OrderService.handleInventoryReserved/Failed/PaymentSucceeded`, `approveOrder` | Wrong/misrouted event may change another order; approval without stock | Verify tenant and event/order relationship; remove or restrict manual path; enforce transition CAS |
| Medium/High | Stock updates lack explicit lock/version/conditional decrement; negative adjustment possible | Inventory entity/repo/service; no `@Version` or locking | Overselling/race or negative counters under concurrent requests | Atomic `UPDATE ... WHERE available_qty >= qty`, check constraints/version and reconciliation |
| Medium | Payment always reports success; no amount/provider validation; refund is mock | `PaymentService.processPayment/refundPayment` | Not a real payment implementation; accounting incorrect for refunds | Integrate provider, validate amount/currency, idempotency/refund ledger and webhook reconciliation |
| Medium | Redis features are configured but not active | `RedisConfig`, Product cache annotations, Gateway KeyResolver | README implies cache/rate-limit controls not actually wired | Explicit `@EnableCaching`; configure RequestRateLimiter; validate cache invalidation |
| Medium | Audit/Notification data persistence and external indexing are not atomic | Audit Mongo save + best-effort ES; .NET inbox then notification separate writes | Missing search index or permanent missing notification in crash window | Retryable indexing/outbox, Mongo transaction or order writes for idempotency and notification |
| Medium | Service build graph includes unexplained common artifact coordinates and version matrix | service POMs vs checked-in common POM; Boot/Cloud versions differ | Clean build may require external artifact; compatibility not verified | Align artifact ID/version/build parent; document supported matrix and CI |
| Medium | POM and README version claims disagree | `.csproj` net8; Java POMs mixed; README says Boot 3.3.9/.NET 8 | Reproducibility/interview credibility issue | Update docs/manifests or consolidate versions |
| Low/Medium | Hardcoded development credentials and secrets | Config repo, application YAML, Compose | Secret leakage if reused outside local development | External secret manager/env injection and rotation |
| Low/Medium | Notification/webhook API surface is not wired | empty controller, service interface methods | README route claims are unavailable; webhooks have no delivery worker | Implement authenticated controller and actual delivery worker or document as stub |
| Low/Medium | Prometheus scrape targets exceed verified exporter coverage | Prometheus config vs POM dependencies | Targets appear down and monitoring gives incomplete picture | Expose metrics consistently and provision dashboards/alerts |

## Scenario-by-scenario failure analysis

### Kafka broker down

Local API transaction may still persist business state and an outbox row. When scheduled publisher attempts send, `.get()` fails, retry count increments. After five failures, row becomes FAILED and is no longer polled. In Order/Inventory/Payment the pollers are not scheduled at all, so the immediate behavior is no send regardless of broker health. No DLT or requeue endpoint is found.

### Broker accepted event but ack lost / publisher crash

The publisher may treat it as failed or crash before PUBLISHED state commits. A later attempt publishes the same `eventId`. This is the standard duplicate window and makes idempotent consumer required.

### Java consumer crashes after DB commit before offset commit

Kafka can redeliver. Intended Inbox would suppress a duplicate only if inserted atomically with business effect and active. Here Java aspect activation, SpEL parameter and table names are inconsistent. Consumer code also catches broad exceptions and can return successfully after failing work.

### Inventory reservation failure

Insufficient stock throws `InsufficientStockException`; catch writes `inventory.reserve_failed` then rethrows. Because `reserveStock` is transactional, the outbox insert rolls back. `OrderEventConsumer` catches the exception and returns. Order may stay PENDING_APPROVAL. A second issue is that Inventory's `inbox_event` schema does not match common aspect's `inbox_events` query if the aspect is activated.

### Payment unavailable / ambiguous payment result

Invoice creation is downstream of `order.approved`, and payment processing is a separate manual endpoint. There is no event for payment pending/failed in source; only `payment.succeeded`. There is no provider callback reconciliation, payment timeout or refund Saga. If a real gateway were added, an ambiguous response must be reconciled before retrying to avoid double charge.

### Orchestrator restart

Order data and history survive restart in its DB, but no scheduler scans stale pending orders, resumes missing commands, times out a step or repairs compensation. Replaying Kafka only helps if the outbox/consumer offset path is intact and idempotent.

### Duplicate submit/payment/inventory request

No HTTP idempotency key is shown for order creation/submission or payment request. Invoice unique `(tenant_id,order_id)` and transaction reference unique constraints offer partial protection. Stock reservation unique `(order_id,product_id)` can make a duplicate fail, but there is no retrieval of the prior result or key-based idempotent response.

### Out-of-order events

Order handlers guard current status and log/ignore unexpected state (e.g. payment success when status is not APPROVED). An ignored message is not queued for later reconciliation. Publisher key is event ID; one partition in local Compose currently serializes a topic, but does not make cross-topic ordering deterministic. If partitions increase, aggregate ordering can break.

### Schema migration/startup failure

Payment migration files live under `migration/payment`, but Config Server YAML omits that Flyway `locations` setting and JPA is set to validate. Inventory YAML points Flyway to `migration/payment` instead of `migration/inventory`. Order SQL/JPA table names differ. A clean-environment startup can fail or create shadow tables; these need clean bootstrap validation before production.

### Service discovery/config outage

Gateway's route YAML depends on Config Server and Eureka. If Config Server is unavailable on startup, Gateway imports it as optional and may load without remote routes; if Eureka is unavailable, `lb://` destinations cannot resolve. Config Server/Eureka are not active Compose services. Identity is more sensitive to Config Server due its fail-fast setting.

## Positive design choices worth acknowledging

- Separate service ownership and tenant columns are visible in schema/repositories.
- Outbox rows have stable event IDs, timestamps, status and retry count.
- Event envelope standardizes event metadata across Java and .NET.
- Order keeps status history, which helps explain business transitions.
- DB unique constraints exist for tenant SKU, invoice/order, payment reference and reservation keys.
- Audit search isolates write storage and full-text index; Elasticsearch failure is not allowed to undo audit DB persistence.

## Interview framing for gaps

Use “the code currently does…” followed by “the risk is…” and “I would improve by…”. Do not defend an incomplete flow as if it has production guarantees. A senior response earns trust by separating implemented control flow from unverified deployment and by naming a concrete recovery mechanism.
