# 📊 BizLedger — Polyglot Microservices Platform

![Java](https://img.shields.io/badge/Java-21-orange?logo=openjdk) ![Spring Boot](https://img.shields.io/badge/Spring_Boot-3.5.6-brightgreen?logo=springboot) ![.NET](https://img.shields.io/badge/.NET-8-blueviolet?logo=dotnet) ![Kafka](https://img.shields.io/badge/Kafka-3.7.2-black?logo=apachekafka) ![PostgreSQL](https://img.shields.io/badge/PostgreSQL-15-blue?logo=postgresql) ![Docker](https://img.shields.io/badge/Docker-Compose-blue?logo=docker)

> An **enterprise-grade, cloud-native polyglot microservices** platform demonstrating the **Saga Orchestrator Pattern**, **Transactional Outbox**, distributed tracing, structured logging, and multi-language service design (Java + C#).

---

## 🏗️ Order Approval and Saga Flow

```text
Client submits POST /api/v1/orders/{id}/submit
        |
        v
Order Service stores PENDING_APPROVAL and the approval-role sequence
        |  POST /api/v1/orders/{id}/approve (one distinct eligible approver per stage)
        |  creator self-approval is denied when created_by is available
        v
Final approval stores APPROVED_PENDING_INVENTORY
Publishes order.manager_approved
        |
        v Kafka topic: order.events
Inventory Service reserves stock
        |-- success --> inventory.reserved
        `-- failure --> inventory.reserve_failed
        |
        v Kafka topic: inventory.events
Order Service moves to APPROVED and publishes order.approved
        |-- Payment Service creates a tenant-scoped invoice
        |-- Payment emits payment.succeeded or payment.failed after processing
        v Kafka topic: payment.events
Order Service moves to PAID or cancels/releases stock; late payment requests refund compensation
```

### Outbound webhooks

Webhook subscriptions are tenant-scoped. The raw signing secret is returned once and stored encrypted; each payload is signed with `X-BizLedger-Signature` and carries an `Idempotency-Key`. Delivery is persisted before dispatch, retries use capped exponential backoff (up to 8 attempts), and exhausted deliveries remain in `DEAD_LETTER`. Destinations must use HTTPS and resolve only to public addresses; delivery rechecks and pins DNS results, disables proxies and does not follow redirects. Notification source targets .NET 8; its .NET 8 build succeeds with SDK 8.0.424; Mongo/Kafka runtime remains unverified.

---



---

## 🧰 Tech Stack — Why Each Choice

| Technology | Version | Why |
|---|---|---|
| **Java / Spring Boot** | 21 / 3.5.6 for services | Industry standard, virtual threads (Loom), strong ecosystem |
| **C# / .NET** | 10 | Demonstrates polyglot: best-in-class SignalR real-time support |
| **Apache Kafka (KRaft)** | 3.7 | High-throughput decoupled event streaming, no ZooKeeper overhead |
| **Spring Cloud Gateway** | 2025.0.0 | Reactive gateway, integrates with Eureka, easy filter DSL |
| **PostgreSQL** | 15 | ACID compliance, multi-tenant UUID partitioning |
| **Flyway** | Managed by SB | Versioned schema migration, reproducible DB state |
| **Micrometer + Zipkin** | — | Distributed tracing — see full request flow across services |
| **Redis** | 7.2 | Rate limiting (token bucket) at API Gateway level |
| **ELK / Logstash-JSON** | — | Structured JSON logs for CloudWatch Logs Insights / Grafana Loki |
| **Eureka + Config Server** | Spring Cloud | Service discovery + centralized ENV config |

### 🤔 Câu hỏi phỏng vấn quan trọng

**Q: Tại sao dùng Saga Pattern thay vì 2-Phase Commit (2PC)?**
> 2PC requires a distributed lock — services block waiting for coordinator. Under failure, it can leave resources locked indefinitely. Saga uses compensating transactions: each step publishes an event and if a later step fails, compensating events roll back previous steps asynchronously. This gives us **eventual consistency without distributed locking.**

**Q: Tại sao dùng Transactional Outbox Pattern?**
> If we publish to Kafka inside a transaction and the service crashes after DB commit but before Kafka send — the event is lost. The Outbox pattern writes the event to a local DB table atomically with the business data. A separate poller (or CDC like Debezium) guarantees at-least-once delivery to Kafka. **Database transaction = source of truth.**

**Q: Tại sao dùng Java cho core + C# cho notification?**
> Java's Spring ecosystem is the standard for complex business domains (JPA, Security, Saga). C# excels at real-time via SignalR — its bidirectional WebSocket hub model is first-class in .NET. Using both demonstrates polyglot maturity and the ability to choose the right tool per bounded context.

---

## 🗺️ Service Port Map

| Service | Port | URL |
|---|---|---|
| API Gateway | 8080 | `http://localhost:8080` (loopback in local Compose) |
| Identity Service | 8081 | Container-only; route through Gateway |
| Catalog Service | 8082 | Container-only; route through Gateway |
| Inventory Service | 8083 | Container-only; route through Gateway |
| Order Service | 8084 | Container-only; route through Gateway |
| Payment Service | 8085 | Container-only; route through Gateway |
| Audit Service | 8086 | Container-only; route through Gateway |
| Reporting Service | 8087 | Container-only; consumes order/payment events and serves tenant reports |
| Config Server | 8888 | `http://localhost:8888/identity-service/docker` (loopback in local Compose) |
| Service Registry | 8761 | `http://localhost:8761` (Eureka; loopback in local Compose) |
| Notification (.NET) | 8080 | Container-only; Gateway route `/notification-service/...` |
| Kafka UI | 8089 | `http://localhost:8089` |
| Zipkin | 9411 | `http://localhost:9411` |
| Prometheus | 9090 | `http://localhost:9090` |
| Grafana | 3000 | `http://localhost:3000` (password from `GRAFANA_ADMIN_PASSWORD`) |
| PostgreSQL | 5432 | — |
| Redis | 6379 | — |

---

## 🚀 Getting Started

### Prerequisites
- Java 21+, Maven 3.9+
- Docker Desktop
- .NET 8 SDK (out of support since 2026-11-11; [Microsoft lifecycle dates](https://learn.microsoft.com/en-us/lifecycle/products/microsoft-net-and-net-core))

### 1. Start Infrastructure and application services

Follow [infra/DEPLOYMENT.md](infra/DEPLOYMENT.md). The local application stack requires a configured `infra/.env` file; the checked-in `.env.example` contains placeholders only.

```bash
cd infra
docker compose --env-file .env -f docker-compose.yml -f docker-compose.dev.yml up --build -d
```

### 2. Start the frontend

From the sibling `bizledger-ui/` repository, run `npm run dev`. The API client targets the local Gateway at `http://localhost:8080`.

---

## 🧪 Running Tests

```bash
Notification targets .NET 8. To compile the application and test project without executing tests:

```bash
cd notification-service && dotnet build notification-service.sln --nologo --verbosity minimal --warnaserror
```

# Java common library
cd common && mvn -B -ntp install

# Run the suite for one service
cd ../identity-service && mvn -B -ntp test

# C# services
cd ../notification-service && dotnet test notification-service.tests/notification-service.tests.csproj
```

---

## ☁️ AWS Free Tier Deployment

| AWS Service | Usage | Free Tier |
|---|---|---|
| **EC2 t2.micro** | Run services | 750h/month |
| **RDS PostgreSQL** | Managed DB | 750h/month (db.t3.micro) |
| **MSK Serverless** | Kafka | Pay-per-use (low cost) |
| **ECR** | Docker images | 500MB free |
| **CloudWatch Logs** | Log aggregation | 5GB free |
| **X-Ray** | Distributed traces | 100k traces/month free |
| **ElastiCache** | Redis for rate limit | 750h free (cache.t3.micro) |

---

## 📁 Project Structure

```
bizledger-microservices/
├── infra/
│   ├── docker-compose.yml       # Local infrastructure
│   ├── docker-compose.dev.yml   # Build and run local application images
│   ├── docker-compose.prod.yml  # Digest-pinned images on external production network
│   ├── DEPLOYMENT.md            # Development and production commands
│   ├── prometheus.yml           # Metrics scraping config
│   └── postgres/init-databases.sql
├── common/                      # Shared library: EventEnvelope, outbox/inbox and security
├── api-gateway-service/         # Spring Cloud Gateway
├── identity-service/            # Authentication, RBAC and tenant identity
├── catalog-service/             # Product and category APIs
├── inventory-service/           # Inventory and reservations
├── order-service/               # Order lifecycle and Saga coordination
├── payment-service/             # Invoice and payment APIs
├── audit-service/               # Audit event ingestion and search
├── config-server/               # Spring Cloud Config Server
├── service-registry/            # Eureka service registry
└── notification-service/        # .NET 8 SignalR and notification APIs
└── .github/workflows/
    └── ci.yml                   # CI: build + test all services
```
