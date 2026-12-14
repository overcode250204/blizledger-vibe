# 13 — Interview cheat sheet

## Project introduction (about 90 seconds)

> “BizLedger is a multi-tenant business platform split across Java Spring services for identity, catalog, inventory, orders and payments, with Kafka events feeding audit and a .NET notification worker. Order owns the order lifecycle: it creates a draft, submits it for stock reservation, moves to approved after Inventory responds, then creates an invoice and becomes paid after Payment reports success. The Java services use separate logical PostgreSQL databases; Audit and Notification use MongoDB, and Catalog/Audit use Elasticsearch. The repository includes a Spring Cloud Gateway, Eureka, Config Server and local infrastructure in Docker Compose. I describe its Saga and Outbox as partial implementations: the intended event flow is visible, but several outbox pollers are not enabled, consumer idempotency has wiring/schema mismatches, and the local Compose file does not launch the app services. I can explain these source-level trade-offs, while being precise about which parts I personally contributed.”

Replace the last sentence only with your verified personal contribution. The repository does not show authorship responsibility.

## Architecture in one breath

- **Edge:** Gateway routes by Eureka service ID, validates JWT on protected routes, forwards user/tenant/roles/permissions/trace headers.
- **Identity:** issues access tokens and owns tenant/user/role/permission data.
- **Core domains:** Catalog owns products/pricing; Inventory owns stock; Order owns status/history and coordinates; Payment owns invoices/transactions.
- **Events:** `{domain}.events`, shared envelope with event ID/type/version/tenant/trace/data; intended outbox pollers publish.
- **Read/search:** Catalog and Audit index to Elasticsearch; Audit consumes domain events; .NET worker persists notifications and broadcasts via SignalR.
- **Local runtime:** Docker Compose starts infrastructure only; app services, Config Server and Eureka are not active Compose services.

See [02_SYSTEM_ARCHITECTURE.md](02_SYSTEM_ARCHITECTURE.md) for actual/deployment Mermaid diagrams.

## Order flow summary

```text
POST /api/v1/orders                 -> DRAFT (Catalog gRPC price lookup)
POST /api/v1/orders/{id}/submit     -> PENDING_APPROVAL + order.approval_requested
Inventory order.events consumer    -> reserve -> inventory.reserved / reserve_failed
Order inventory.events consumer    -> APPROVED + order.approved, or APPROVAL_FAILED + order.cancelled
Payment order.events consumer      -> create PENDING_PAYMENT invoice
POST /api/v1/payments/pay           -> simulated SUCCESS + payment.succeeded
Order payment.events consumer      -> PAID
```

Truthful qualification: the source contains these handlers, but Order/Inventory/Payment lack `@EnableScheduling`, so their local outboxes are not proven to publish. Inventory failure event is saved then rolled back by rethrowing. No payment-failure Saga/compensation exists.

## Key decisions to explain

| Decision | Strong source-grounded explanation |
|---|---|
| Services/domain boundaries | Separate service apps, logical DBs and local schemas; benefits ownership, adds event/ops complexity. No ADR proves original rationale. |
| Saga | Local transactions across service-owned data; Order is lightweight coordinator; only stock release compensation is present. |
| Outbox | Local DB write + event row are intended to commit together; polling avoids direct dual write; still at-least-once and partial. |
| Kafka | Async inventory/payment/audit/notification flows; eventual consistency and duplicate handling needed. One local partition limits throughput. |
| Gateway/Eureka | Client-facing route surface and service-ID lookup; direct service security still matters. Notification route has no Eureka registration. |
| Tenant model | Row-level tenant UUID predicates and some tenant-aware unique indexes; not physical partitioning. |
| Redis | Manager/annotations and resolver exist, but cache/rate-limiter activation is not verified. |
| Polyglot Notification | C# worker consumes shared JSON envelope and pushes SignalR; repo targets net8 and does not configure secure tenant authorization. |

## Five weaknesses likely to be challenged

1. **Saga delivery:** scheduling is not enabled for Order, Inventory or Payment pollers.
2. **Idempotency:** Java inbox aspect not demonstrably registered; `#payload` does not match `String message`; plural query table mismatches singular migrations.
3. **Schema startup:** Payment Flyway path is absent; Inventory Flyway path points to Payment; Order JPA/migration table names disagree.
4. **Security:** internal services trust unsigned identity headers; owner permissions do not match controller authorities; .NET SignalR group is chosen by client.
5. **Realism:** payment always succeeds, refund/subscription/FX features are partly mock; no CI pipeline or app stack in Compose.

## Questions you should answer carefully

- Which components did you personally implement? (The repo cannot answer that.)
- Was `bizledger-common:1.0.0` supplied externally? In-tree common publishes `common:1.0-SNAPSHOT`.
- Was another branch/repo used for Docker application services or CI?
- Was the current checkout intentionally a prototype or expected to run end-to-end?
- Were the permission and migration mismatches known and tracked?

## Common traps

- Do not call the Outbox exactly-once. It is at-least-once with a duplicate window.
- Do not say every event consumer is idempotent; the annotation exists, but wiring is unverified and contracts mismatch.
- Do not say Payment has a provider or failure workflow; current code records success directly.
- Do not say Audit uses PostgreSQL; it uses MongoDB.
- Notification targets .NET 8 and uses MongoDB.Driver, not EF.
- Do not say Gateway rate limiting is live because a KeyResolver exists.
- Do not say the entire stack runs with `docker-compose up`; app stanzas are commented.
- Do not claim original design motivation or personal ownership unless you know it independently.

## Good senior-level framing

> “The design intent is clear in the domain split and event envelope, but I would not ship this exact checkout as a production Saga. First I would make the bootstrap reproducible, align Flyway/entity mappings, enable and monitor pollers, fix consumer idempotency and failure acknowledgement, and harden the tenant trust boundary. Then I would add reconciliation/DLT and verify failure scenarios under load.”

## Quick reference links

- Project/system structure: [01_PROJECT_OVERVIEW.md](01_PROJECT_OVERVIEW.md)
- Service internals: [03_SERVICE_DEEP_DIVE.md](03_SERVICE_DEEP_DIVE.md)
- Saga: [04_SAGA_PATTERN.md](04_SAGA_PATTERN.md)
- Outbox: [05_TRANSACTIONAL_OUTBOX.md](05_TRANSACTIONAL_OUTBOX.md)
- Kafka: [06_KAFKA_EVENT_DRIVEN.md](06_KAFKA_EVENT_DRIVEN.md)
- Data/consistency: [07_DATABASE_AND_CONSISTENCY.md](07_DATABASE_AND_CONSISTENCY.md)
- Security: [08_SECURITY_AND_MULTITENANCY.md](08_SECURITY_AND_MULTITENANCY.md)
- Infrastructure: [09_INFRASTRUCTURE_AND_OBSERVABILITY.md](09_INFRASTRUCTURE_AND_OBSERVABILITY.md)
- Decisions: [10_ARCHITECTURAL_DECISIONS.md](10_ARCHITECTURAL_DECISIONS.md)
- Failures/review: [11_FAILURE_SCENARIOS.md](11_FAILURE_SCENARIOS.md)
- 100+ question practice: [12_INTERVIEW_QUESTION_BANK.md](12_INTERVIEW_QUESTION_BANK.md)
- Source index: [14_SOURCE_CODE_EVIDENCE.md](14_SOURCE_CODE_EVIDENCE.md)
