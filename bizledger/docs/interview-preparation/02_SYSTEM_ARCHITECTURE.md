# 02 — System architecture

## Current implementation note (2026-11-13)

- Java services target Java 21 and Spring Boot 3.5.6; the shared `common` library retains Spring Boot 3.3.9 metadata. Notification targets .NET 8.
- `infra/docker-compose.yml` supplies infrastructure. `docker-compose.dev.yml` defines the application services and `docker-compose.prod.yml` defines the production image overlay. Compose configuration was parsed, but the Docker Desktop engine is unavailable, so image/runtime health is NOT VERIFIED.
- The reporting service is present and owns tenant-scoped projections in its own PostgreSQL database. Identity, Catalog, Inventory, Order and Payment own their respective PostgreSQL data; Audit and Notification use MongoDB. Catalog and Audit use Elasticsearch; Redis supports session revocation and cache paths; Kafka carries service events.
- Order's Catalog gRPC client and Catalog's gRPC server share the protobuf contract. The dev overlay points the client to the Catalog container; live gRPC communication remains NOT VERIFIED.
- Identity signs first-party RS256 access tokens with a `kid`; Gateway verifies against a public-key ring. Identity alone receives the PKCS#8 private key. Production Notification trusts only Gateway's short-lived HMAC-signed `X-BizLedger-Identity` context and requires the shared secret; its JWT verifier is limited to the isolated Testing host. Notification app and test-project compilation passed on .NET 8 with warnings-as-errors, but no tests ran. Direct network isolation and deployed Gateway/Kestrel behavior remain unverified.
- Current route/test/acceptance evidence is in [`IMPLEMENTATION_PROGRESS.md`](../../IMPLEMENTATION_PROGRESS.md) and [`AI_HANDOFF.md`](../../AI_HANDOFF.md). The older diagrams and detailed baseline notes below are retained as historical evidence and are not a current runtime description.

## Architecture at a glance

The repository is organized as independently bootable services. The Gateway routes are held in Config Server's native classpath repo. The diagrams below preserve an earlier checkout snapshot; the current implementation note above supersedes its stale deployment and gRPC claims.

```mermaid
flowchart LR
    C[Client]
    GW[API Gateway :8080<br/>JWT filter + routes in Config Server]
    ID[Identity :8081]
    CAT[Catalog :8082]
    INV[Inventory :8083]
    ORD[Order :8084<br/>state coordinator]
    PAY[Payment :8085]
    AUD[Audit :8086]
    NOT[Notification .NET<br/>SignalR / Mongo]
    K[(Kafka topics<br/>single-node local KRaft)]
    PG[(PostgreSQL<br/>logical DB per Java service)]
    M[(MongoDB<br/>audit_db + notification_db)]
    ES[(Elasticsearch)]
    R[(Redis)]
    EUR[Eureka :8761]
    CFG[Config Server :8888<br/>native classpath config]
    Z[Zipkin :9411]
    PR[Prometheus :9090]
    GR[Grafana :3000]

    C --> GW
    GW --> ID
    GW --> CAT
    GW --> INV
    GW --> ORD
    GW --> PAY
    GW --> AUD
    GW -. notification route needs Eureka registration .-> NOT

    ID --> PG
    CAT --> PG
    INV --> PG
    ORD --> PG
    PAY --> PG
    AUD --> M
    NOT --> M
    CAT --> ES
    AUD --> ES
    CAT -. configured cache manager; active caching unproven .-> R

    ORD -->|order.events| K
    K -->|order.approval_requested / cancelled / approved| INV
    K -->|inventory.events| ORD
    K -->|order.approved| PAY
    K -->|payment.events| ORD
    K --> AUD
    K --> NOT
    CAT -->|catalog.events| K
    ID -->|identity.events| K
    INV -->|inventory.events| K
    PAY -->|payment.events| K

    ORD -. shared gRPC contract; runtime unverified .-> CAT
    GW --> EUR
    CFG --> K
    CFG --> EUR
    ID -. tracing config .-> Z
    ORD -. tracing config .-> Z
    PAY -. tracing config .-> Z
    PR --> GR
```

Solid arrows are evidenced routes/topic subscriptions or configured data dependencies. Dashed arrows are partial or unverified. Order's gRPC client and Catalog's `ProductGrpcService` use the shared protobuf contract; Docker runtime could not verify the connection.

## Service dependency diagram

```mermaid
flowchart TD
    Client -->|HTTP through configured route| Gateway
    Gateway -->|lb:// via Eureka| Identity
    Gateway -->|lb:// via Eureka| Catalog
    Gateway -->|lb:// via Eureka| Inventory
    Gateway -->|lb:// via Eureka| Order
    Gateway -->|lb:// via Eureka| Payment
    Gateway -->|lb:// via Eureka| Audit
    Gateway -. lb://notification-service but no Eureka client .-> Notification

    Order -->|blocking gRPC call while creating draft| Catalog
    Order -->|publish/consume events| Kafka
    Inventory -->|consume order, publish result| Kafka
    Payment -->|consume order.approved, publish payment| Kafka
    Audit -->|consume catalog/inventory/order/payment/identity| Kafka
    Notification -->|consume order/inventory/payment| Kafka
    Identity -->|publish tenant/user events| Kafka
    Catalog -->|publish product/category events| Kafka
```

No synchronous REST client from one Java business service to another was found. The explicit synchronous inter-service call is the Order-to-Catalog gRPC client. Event participants communicate through Kafka topics. Gateway routing uses Eureka service IDs; the Notification process does not implement Eureka registration.

## Synchronous HTTP request flow

Example: product creation, based on `ProductController.createProduct` and `ProductService.createProduct`.

1. Client calls `/catalog-service/api/v1/products` at the Gateway route defined in `config-server/src/main/resources/config-repo/api-gateway-service.yml` (active route block around lines 331–341).
2. Gateway strips the first path segment, applies `AuthenticationFilter`, verifies a bearer JWT and writes `X-User-Id`, `X-Tenant-Id`, `X-Roles`, `X-Permissions`, and `X-Trace-Id` (`AuthenticationFilter.apply`, lines 84–108).
3. Eureka `lb://catalog-service` resolves the registered service.
4. `ProductController.createProduct` validates the request and reads `X-Tenant-Id`; `ProductService.createProduct` checks duplicate tenant SKU, saves `Product`, attempts Elasticsearch sync, and stores a `catalog.product.created` outbox event.
5. The HTTP response returns a `ProductResponse` wrapped in `ApiResponse`.

The code path is present. End-to-end runtime depends on Config Server and Eureka being up. Compose does not start them or the application services. Product Elasticsearch sync is caught/logged on failure and is not atomic with PostgreSQL.

Example: Order draft creation makes a synchronous gRPC call for each requested line. `OrderService.createOrder` calls `productGrpcServiceStub.getProductInfo` and uses price/SKU/name from the response. The classpath default points to `static://localhost:9090`; the dev Compose overlay overrides it with the Catalog service address. This remains **NOT VERIFIED operationally**.

## Asynchronous Saga event flow

```mermaid
sequenceDiagram
    participant U as Client
    participant O as Order Service
    participant K as Kafka
    participant I as Inventory Service
    participant P as Payment Service

    U->>O: POST /api/v1/orders
    O-->>U: DRAFT
    U->>O: POST /api/v1/orders/{id}/submit
    O->>O: PENDING_APPROVAL + history + outbox
    O-->>U: PENDING_APPROVAL
    O->>K: order.approval_requested (intended poller)
    K->>I: order.events
    I->>I: reserve stock transaction
    I->>K: inventory.reserved or inventory.reserve_failed (outbox)
    K->>O: inventory.events
    O->>O: APPROVED or APPROVAL_FAILED
    O->>K: order.approved or order.cancelled
    K->>P: order.events
    P->>P: create pending invoice
    P->>K: invoice.created
    U->>P: POST /api/v1/payments/pay
    P->>P: set invoice and transaction to success
    P->>K: payment.succeeded
    K->>O: payment.events
    O->>O: PAID
```

This is the **intended code path**, not a guarantee that the sequence currently completes. Only Identity and Catalog applications have `@EnableScheduling`; Order, Inventory and Payment each declare scheduled OutboxPublisher methods but do not enable scheduling. Inventory/Payment/Order consumers also use a shared idempotency annotation whose registration and expression are not demonstrated. See [04_SAGA_PATTERN.md](04_SAGA_PATTERN.md) and [05_TRANSACTIONAL_OUTBOX.md](05_TRANSACTIONAL_OUTBOX.md).

## Service discovery and configuration

- Eureka server is enabled by `@EnableEurekaServer` and listens on 8761 (`service-registry/.../ServiceRegistryApplication.java`, `application.yaml`).
- Shared Config Server defaults enable Eureka registration and define a tracing endpoint (`config-repo/application.yml`). Per-service YAML supplies DB/Kafka settings.
- Config Server uses Spring's native/classpath backend (`application.yaml`, `search-locations: classpath:/config-repo`), not a Git-backed config repository.
- Gateway destinations use `lb://identity-service`, etc. This depends on Eureka and client registration.
- Local Java services import `optional:configserver:http://localhost:8888`; Identity additionally sets Config Client fail-fast. Config Server and Eureka application definitions are in the development overlay; container startup remains NOT VERIFIED.
- `config-repo/api-gateway-service.yml` contains live route definitions after a preceding commented duplicate block. The active block has public login/register routes, protected routes, API docs and actuator routes.

## Earlier base-Compose deployment snapshot

```mermaid
flowchart TB
    subgraph DockerCompose[infra/docker-compose.yml — active services]
        PG[(PostgreSQL :5432)]
        MG[(Mongo :27017)]
        RD[(Redis :6379)]
        KF[(Kafka KRaft :9092 host / :19092 network)]
        KI[Kafka UI :8090]
        Z[Zipkin :9411]
        PM[Prometheus :9090]
        GF[Grafana :3000]
        ES[(Elasticsearch :9200)]
        KB[Kibana :5601]
    end
    subgraph Host[Manually launched processes described by README, paths currently misspelled]
        SR[Eureka :8761]
        CS[Config Server :8888]
        APP[Java service processes :8080–8086]
        DOT[.NET process; launchSettings HTTP :5260]
    end
    APP --> PG
    APP --> KF
    APP --> ES
    APP --> RD
    APP --> SR
    APP --> CS
    DOT --> MG
    DOT --> KF
    PM --> APP
```

Compose runs Kafka with one broker/controller, one partition and replication factor one for the initialized topics. It also creates Kafka UI, Zipkin, Prometheus, Grafana, Elasticsearch, Kibana, PostgreSQL and MongoDB. Its application-service stanzas are commented. Compose requires external environment variables for DB/Mongo/Redis/Kafka ports; no tracked `.env` was found. Docker's Mongo root user/password is configured, but the supplied Audit Mongo URI omits credentials; the Notification app profile/Compose wiring also does not match the Mongo connection expected by `Program.cs`.

## Synchronous vs asynchronous trade-off for this code

- Synchronous Gateway HTTP gives a direct response for reads and writes, but a downstream outage affects the request. Order draft creation additionally waits on Catalog gRPC for each item.
- Kafka separates the order workflow participants and allows independent consumption. The repository's intended consistency is eventual, using order status/history plus local outbox rows.
- A Kafka event does not make an external side effect atomic with the local database. The current OutboxPublisher still has an at-least-once duplicate window and an unenabled scheduler in three services.
- The local Kafka topology is deliberately small for development, but one partition per topic limits consumer parallelism and one broker has no replica failover.

## Single points and outage effects

| Component down | Expected source-level effect | Evidence / caveat |
|---|---|---|
| Gateway | Calls through the single public entry point fail | Gateway is one app; no HA config. Direct service ports can bypass it if exposed. |
| Eureka | Gateway `lb://` routing cannot resolve instances reliably | One Eureka server is configured; no cluster peers. |
| Config Server | Clients configured optional may start with local defaults; Identity sets fail-fast true, so startup is more sensitive | Config Server is native classpath-backed and not in active Compose. |
| Kafka | Event progression and outbox publication stall; APIs may still write local DB/outbox | No Kafka HA in local Compose; producer send waits for acknowledgement. |
| PostgreSQL | Identity/catalog/inventory/order/payment DB operations fail | One Compose PostgreSQL instance hosts multiple logical DBs. |
| Elasticsearch | Catalog sync logs and continues; search may be stale/unavailable; Audit search is affected | Catalog `ProductSearchService.sync` catches errors; Audit search directly queries Elasticsearch. |
| MongoDB | Audit/Notification persistence and queries fail | Both Mongo consumers use Mongo repositories/driver. |
| Redis | Catalog Redis cache manager cannot serve cache if caching is activated; gateway resolver alone has no Redis call | Active cache/rate-limit interception is not proven. |
| Order service | No coordinator transition from events; other participant work can be left waiting | Order consumes inventory/payment results. |

## Why microservices? What can be defended

The current code demonstrates distinct domain modules, separate logical databases, independent Java apps, Kafka topic boundaries and a separate .NET notification app. That supports a description of *what the decomposition enables*. It does not establish why the original author selected microservices over a modular monolith. There is no ADR, capacity plan, team structure, traffic data or independent deployment pipeline in this checkout. In an interview, say the split is an implementation choice visible in the repository and discuss its costs (network failures, schema/event contracts, local setup, observability) instead of claiming “it scales better” without evidence.
