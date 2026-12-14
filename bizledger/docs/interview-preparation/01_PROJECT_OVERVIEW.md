# 01 — BizLedger project overview

## How to read the claims

This guide distinguishes source evidence from runtime assumptions:

- **VERIFIED IN CODE**: a class, method, schema or configuration entry exists in this checkout.
- **PARTIALLY IMPLEMENTED**: some pieces exist, but wiring, failure behavior or operational setup is incomplete.
- **DOCUMENTED ONLY**: README/specification says it exists, but no corresponding executable implementation was found.
- **NOT IMPLEMENTED**: a focused search of the repository found no implementation.
- **INFERRED**: a reasonable interpretation of code, not an explicit design record.

“Verified in code” does not mean the service was built or run. The request explicitly forbids running tests; no automated tests or builds were run for this analysis.

## What this repository is

BizLedger is a multi-tenant business application organized as several Java/Spring services plus a C#/.NET notification process. The source models identity and tenant registration, product catalog, inventory, orders, invoices/payments, audit search, and realtime notifications. That business framing is **INFERRED** from controller routes, entities and event names; the repository contains no separate product requirements document.

At checkout, `rg --files` listed 320 files (excluding build output): 218 Java, 12 C#, 10 SQL migrations, 16 YAML, 10 YML, and the remaining Maven wrappers, XML, JSON and docs. The top-level directories are actual service folders; there is no `serivces/` directory and no root Maven aggregator POM.

## Module inventory

| Module | Language/framework evidence | Responsibility evidenced in source | Data / integration |
|---|---|---|---|
| `api-gateway-service` | Java 21, Spring Cloud Gateway/WebFlux; `api-gateway-service/pom.xml` | Routes, JWT filter, trace/access logging; live route definitions are in Config Server config | Eureka `lb://` routes; Redis `KeyResolver` exists, but no active rate-limiter filter was found |
| `identity-service` | Java 21, Spring MVC/Security/JPA/Flyway | Tenant registration, login, JWT claims, roles/permissions, API-key records, feature flags, MFA/SSO/compliance endpoints | PostgreSQL `identity_db`, Kafka outbox |
| `catalog-service` | Java 21, Spring MVC/JPA, Elasticsearch, Redis client | Product/category endpoints, pricing tiers, Elasticsearch search | PostgreSQL `catalog_db`, Elasticsearch, configured Redis cache manager, Kafka outbox |
| `inventory-service` | Java 21, Spring MVC/JPA/Kafka | Stock adjustments, reservation records, Kafka participant for order events | PostgreSQL `inventory_db`, Kafka |
| `order-service` | Java 21, Spring MVC/JPA/Kafka, gRPC client dependency | Draft/submit order, status history, central event-driven order decisions | PostgreSQL `order_db`, Kafka; gRPC Catalog stub points at `localhost:9090`, but no server implementation is present in this repository |
| `payment-service` | Java 21, Spring MVC/JPA/Kafka | Invoice, payment transaction, refund endpoint; subscription/FX endpoints return sample data | PostgreSQL `payment_db`, Kafka |
| `audit-service` | Java 21, Spring MVC, MongoDB, Elasticsearch, Kafka | Kafka event aggregation, tenant-filtered audit listing and Elasticsearch search | MongoDB `audit_db`, Elasticsearch; no PostgreSQL repository here |
| `notification-service/notification-service` | C# targeting `net8.0`, ASP.NET Core, SignalR, Confluent.Kafka, MongoDB.Driver | Kafka background consumer, notification storage and SignalR groups; controller implements tenant-scoped notification APIs | MongoDB `notification_db`, topics `order.events`, `inventory.events`, `payment.events` |
| `config-server` | Java 21, Spring Cloud Config Server + Bus | Serves classpath-native configuration in `config-repo` | Kafka Bus configured for refresh notifications |
| `service-registry` | Java 21, Eureka Server | Service registry | Eureka clients use `lb://` routes |
| `common` | Java 21 shared Maven module | API response/error types, event envelope, request filters, annotations/aspects | Consumers also contain local duplicated outbox classes; runtime scanning/wiring of common aspects is not demonstrated |
| `infra` | Docker Compose | Local infrastructure containers and topic bootstrap | PostgreSQL, MongoDB, Redis, Kafka, Zipkin, Prometheus, Grafana, Elasticsearch, Kibana, Kafka UI |

The Java services use separate logical PostgreSQL databases (created by `infra/postgres/init-databases.sql`) in one Compose PostgreSQL container. Audit and Notification use MongoDB, while Catalog and Audit also use Elasticsearch. “Database per service” is implemented as database-name separation on one PostgreSQL instance, not separate physical database servers.

## Actual repository structure

```text
api-gateway-service/  audit-service/  catalog-service/  common/
config-server/        identity-service/ inventory-service/ notification-service/
order-service/        payment-service/ service-registry/ infra/
README.md
```

There is no reporting service, job service, API-key authentication filter, CI workflow, deployment manifest for AWS, or root Maven multi-module build in the tracked tree. `infra/postgres/init-databases.sql` does create `reporting_db` and `job_db`; that alone does not implement those services.

## Features by implementation status

| Capability | Status | Evidence / limit |
|---|---|---|
| Separate service applications and databases | **VERIFIED IN CODE** | Per-service POMs, application classes, DB URLs and migrations. Runtime deployment is not proven. |
| API Gateway routing and JWT validation | **PARTIALLY IMPLEMENTED** | Active `lb://` route config and `AuthenticationFilter` exist; gateway only works with Config Server + Eureka available. A route to .NET Notification uses Eureka even though .NET does not register there. |
| Tenant-aware JWT + Spring method security | **PARTIALLY IMPLEMENTED** | Identity creates JWTs; gateway maps claims to headers; downstream services trust those headers. Permission names emitted at registration do not match the colon-delimited authorities required by service controllers. |
| Order/inventory/payment Saga-style event flow | **PARTIALLY IMPLEMENTED** | Consumers and state handlers exist, but several publishers have `@Scheduled` with no `@EnableScheduling`; consumer inbox wiring and transaction behavior have gaps. |
| Transactional Outbox | **PARTIALLY IMPLEMENTED** | JPA entities/helpers/pollers exist. Poller scheduling is enabled only in Identity and Catalog; Order migration names differ from the mapped entity; failed events stop after five attempts without a repair/DLQ path. |
| Inbox idempotency | **PARTIALLY IMPLEMENTED / UNVERIFIED WIRING** | Annotation/aspect exist in `common`, but default component scanning excludes the sibling common package and no explicit aspect import was found. If wired, annotation SpEL refers to `payload` while listener methods accept `String message`, and several migrations use singular `inbox_event` while the aspect queries plural `inbox_events`. |
| Product and audit search | **VERIFIED IN CODE** | Elasticsearch repositories and search services exist. Catalog writes are direct fire-and-forget sync, not transactionally coupled to PostgreSQL. |
| Redis caching | **PARTIALLY IMPLEMENTED** | Catalog has `RedisCacheManager` and cache annotations, but no `@EnableCaching` was found, so active cache interception is not established. |
| Gateway Redis rate limiting | **DOCUMENTED ONLY / NOT WIRED** | A `KeyResolver` and Redis dependency exist; no `RequestRateLimiter` route filter or `RedisRateLimiter` bean was found. |
| .NET notification consumer and SignalR hub | **PARTIALLY IMPLEMENTED** | Background worker, Mongo writes and hub are present. No authentication is configured; clients choose tenant group from a query/header. Controller has no endpoints; Compose service is commented out. |
| CI/CD and AWS deployment | **DOCUMENTED ONLY** | README describes `.github/workflows/ci.yml` and AWS services; `.github` has no tracked workflow and there are no IaC/deployment files. |

## README claims versus source

The README is useful as intent, not as an implementation inventory. Key differences:

1. README paths use `serivces/...`; actual directories are top-level (`order-service/`, etc.). The README's manual commands therefore point to nonexistent paths.
2. `infra/docker-compose.yml` actively defines infrastructure only. All application-service Compose entries, including Java services and Notification, are commented. Service Dockerfiles exist but Compose does not build/run them.
3. README claims a CI workflow at `.github/workflows/ci.yml`; `git ls-files .github` returned no tracked files.
4. The project targets .NET 8 (`net8.0`), references MongoDB.Driver, and uses a hand-written Mongo context rather than EF.
5. README says Audit stores in PostgreSQL; source uses `MongoRepository<AuditEvent, UUID>` and Mongo collection `audit_log`; `audit-service/DEV_SPEC.md` is stale on this point.
6. README advertises a gateway rate limiter, but the repository only has a rate-limit key resolver; no route applies the limiter.
7. README gives Notification hub path `/hubs/notification`; `Program.cs` maps `/hubs/notifications`.
8. README shows `POST /api/v1/orders/submit`; the controller actually exposes `POST /api/v1/orders` followed by `POST /api/v1/orders/{id}/submit`.
9. README describes reporting routes and databases, but there is no reporting module.
10. Java build versions are mixed: most services use Spring Boot 3.5.6 / Cloud 2025.0.0, `common` uses Boot 3.3.9 / Cloud 2023.0.3, while Config Server and Eureka POMs use Boot 4.1.0 / Cloud 2025.1.2. Do not repeat README's single-version claim as the checked-in build truth.

## Truthful 90-second introduction

> “BizLedger is a multi-tenant business platform split into Java Spring services for identity, catalog, inventory, orders and payments, with Kafka events feeding an audit service and a .NET notification worker. The order flow is modeled with the Order service coordinating state changes: an order is created as a draft, submitted for inventory reservation, approved after an inventory event, then invoiced and marked paid after a payment event. Each PostgreSQL-backed service has its own logical database, while audit and notifications use MongoDB and search uses Elasticsearch. The repository includes a Gateway, Eureka, Config Server and local infrastructure Compose file. I describe the Saga and Outbox as partial implementations: the poller is not enabled in all services, inbox wiring needs verification, and deployment/CI claims in the README are ahead of the checked-in configuration. I can explain the code paths and would be precise about which parts I personally contributed.”

This script describes source, not personal ownership. The repository alone does not establish what you designed or implemented; replace the last sentence with your own verified contribution.

## Questions to settle before claiming ownership

- Which service(s), features or migrations did you personally implement or review?
- Was there an external `com.overcode250204:bizledger-common:1.0.0` artifact in your build environment? The checked-in `common/pom.xml` publishes `common:1.0-SNAPSHOT`, so the two coordinates are not explained by this repository.
- Was the intended Gateway/Compose configuration deployed from another branch or repository?
- Were the code-level gaps in this report already known, or should we treat this checkout as the interview subject?
