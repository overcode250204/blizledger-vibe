# 10 — Architectural decisions and trade-offs

## How to present these decisions

There are no ADR files in this repository. The “Decision” column below describes what the source/config currently does. The “Reasoning” column is either an inference from the code's needs or a README claim; it is not proof of the original author's motivation. Be transparent in an interview: “The code demonstrates X; I infer the motivation may have been Y; the trade-off is Z.”

## 1. Microservices vs modular monolith

1. **Context:** identity, catalog, inventory, order and payment have distinct data and business responsibilities.
2. **Decision:** separate Spring Boot applications and logical databases; Kafka events connect workflow participants.
3. **Reasoning:** **INFERRED** domain boundaries allow independent ownership/deployment. README says enterprise/cloud-native, but no team/scale evidence or ADR explains the original choice.
4. **Alternatives:** modular monolith with domain modules and one deployable; split only the notification worker.
5. **Trade-offs:** current split gives ownership boundaries but creates network/config/CI/event/security complexity. Local Compose does not run the apps, and there is no deploy workflow.
6. **Failure handling:** local transactions + outbox/Saga are intended; pollers and recovery are incomplete.
7. **Evidence:** per-service `pom.xml`, `*Application.java`, DB configs and event consumers.
8. **Improvement:** document the bounded contexts and deployment ownership; first make a reliable local stack/CI, then justify any further service split with operational need.

## 2. Java core + C# Notification

1. **Context:** core domains are Java/Spring, while notification needs a realtime channel.
2. **Decision:** Java for business services; ASP.NET Core SignalR worker/API for notifications.
3. **Reasoning:** README claims SignalR is a strong realtime choice. Source proves SignalR use but not that it drove the language split.
4. **Alternatives:** Java WebSocket/STOMP, a Java notification service, or push provider integration.
5. **Trade-offs:** polyglot support and event contract maintenance; two package/build/security ecosystems.
6. **Failure handling:** .NET consumer uses manual offset commit and Mongo inbox; no DLT and Mongo writes are not atomic.
7. **Evidence:** `.csproj` targets net8.0, `Program.cs`, `KafkaConsumerService`, shared JSON envelope.
8. **Improvement:** secure tenant claims, fix deployment/config, wire controller endpoints, add schema contract tests/registry and poison-message handling.

## 3. API Gateway

1. **Context:** clients need one route surface and JWT claim forwarding.
2. **Decision:** Spring Cloud Gateway with Eureka `lb://` routes, route-specific JWT filter and trace header.
3. **Reasoning:** reduces client knowledge of service locations and centralizes external JWT parsing. This is a reasonable inference from the configured routes.
4. **Alternatives:** ingress/reverse proxy plus per-service JWT validation; BFF for frontend-specific composition.
5. **Trade-offs:** one chokepoint and a trust boundary; direct-service bypass must be prevented or independently secured.
6. **Failure handling:** Gateway health/replica behavior is not configured in deployment; a single Gateway outage blocks routed clients.
7. **Evidence:** active `api-gateway-service.yml` route block; `AuthenticationFilter`; `LoggingFilter`.
8. **Improvement:** validate internal assertions in services, add Gateway HA/rate limit, remove routes for nonexistent services and add route integration config checks.

## 4. Eureka service discovery

1. **Context:** Gateway routes refer to service IDs rather than host/port.
2. **Decision:** Eureka server and clients; Gateway uses `lb://identity-service` and similar.
3. **Reasoning:** service address changes can be resolved centrally. No scaling topology is evidenced.
4. **Alternatives:** DNS/service mesh, fixed URLs for a small local stack.
5. **Trade-offs:** another runtime dependency and registry availability concerns; local server is single-node.
6. **Failure handling:** no registry cluster/peer configuration. Gateway lookup can fail when registry is down.
7. **Evidence:** `ServiceRegistryApplication`, `service-registry/application.yaml`, `config-repo/application.yml`, Gateway route YAML.
8. **Improvement:** deploy multiple registry peers or choose platform DNS; make readiness and startup dependencies explicit. Add Eureka registration for .NET or use a direct URI.

## 5. Spring Cloud Config Server

1. **Context:** services share discovery, tracing and per-service DB/Kafka settings.
2. **Decision:** Config Server reads classpath `config-repo` in native profile; Bus/Kafka dependency is present.
3. **Reasoning:** centralized settings and refresh are plausible motivations; code has no remote config repo or rollout record.
4. **Alternatives:** env vars/config maps, Git-backed config, secrets manager.
5. **Trade-offs:** config server is another startup dependency; checked-in credentials/secret remain plaintext, and Config Server itself is absent from active Compose.
6. **Failure handling:** most imports are optional; Identity is fail-fast. Behavior differs by client.
7. **Evidence:** `config-server/application.yaml`, `ConfigServerApplication`, `config-repo/*.yml`.
8. **Improvement:** use environment-specific encrypted/secret-backed config, correct service paths and migration locations, define consistency/startup policy.

## 6. Kafka vs REST for service communication

1. **Context:** order processing spans Order, Inventory, Payment and Audit.
2. **Decision:** Kafka events for workflow progression; blocking gRPC for product details at order creation; Gateway uses HTTP for client-facing APIs.
3. **Reasoning:** events decouple workflow participants; gRPC is used where Order needs price/name before responding. The code does not document measured latency/throughput.
4. **Alternatives:** synchronous REST/gRPC for the whole flow, or choreography on a broker without Order central decisions.
5. **Trade-offs:** eventual consistency, duplicate/order/contract complexity; synchronous gRPC couples draft creation to Catalog availability.
6. **Failure handling:** Outbox intended for Kafka; gRPC no resilience policy/server shown; consumer retry/DLT incomplete.
7. **Evidence:** consumer annotations, `OutboxHelper`, `OrderService.createOrder` `@GrpcClient` call.
8. **Improvement:** define contract/versioning, async timeouts/retries, gRPC deadline/circuit breaker and remove unimplemented endpoints.

## 7. Saga vs 2PC

1. **Context:** Inventory reservation and payment happen in separate service DBs.
2. **Decision:** local state transitions/events plus a stock-release compensation.
3. **Reasoning:** avoids a global distributed commit; eventual consistency fits a long-running order process. This is design inference, not an ADR.
4. **Alternatives:** 2PC/XA across stores, or a modular monolith transaction.
5. **Trade-offs:** no global atomic rollback; must handle duplicate, late events and compensation.
6. **Failure handling:** source has partial compensation; inventory failure outbox is rolled back and payment failure is not modeled.
7. **Evidence:** `OrderService` handlers, `InventoryServiceImpl.releaseStock`, consumer topology.
8. **Improvement:** persisted Saga attempts/deadlines, idempotent local transitions, reconciliation and explicit payment failure/refund policy.

## 8. Orchestration-style order coordinator vs pure choreography

1. **Context:** next step depends on whether stock reservation succeeded.
2. **Decision:** Order consumes outcome and emits `order.approved` / `order.cancelled`; it coordinates by order status.
3. **Reasoning:** a central decision point makes business sequence visible; no dedicated workflow engine exists.
4. **Alternatives:** participants react to events without central coordinator; external orchestration engine.
5. **Trade-offs:** Order is a coordination bottleneck and must own retries/recovery; event-driven participants are still decoupled.
6. **Failure handling:** no stale workflow scanner/operator recovery.
7. **Evidence:** `handleInventoryReserved`, `handleInventoryFailed`, consumers.
8. **Improvement:** explicit state machine/transition constraints and event correlation/timeout support.

## 9. Transactional Outbox

1. **Context:** a DB commit followed by Kafka send can lose one side of the change.
2. **Decision:** local outbox row + scheduled publisher.
3. **Reasoning:** keeps the business DB write and event record atomic without a distributed transaction.
4. **Alternatives:** direct dual-write, CDC/Debezium, Kafka transaction with a different state ownership model.
5. **Trade-offs:** polling latency, duplicate window, cleanup and operator burden.
6. **Failure handling:** 5 retries then FAILED; no DLT/requeue and three pollers lack scheduling enablement.
7. **Evidence:** local OutboxHelper/Publisher entities and migrations.
8. **Improvement:** enable scheduling, align table names, add claim/locking, alert/replay, retention and consumer inbox correctness.

## 10. Redis

1. **Context:** potential cache and request-rate control.
2. **Decision evidenced:** Catalog has a Redis cache manager with TTLs and `@Cacheable`; Gateway has a KeyResolver and reactive Redis dependency.
3. **Reasoning:** caching could reduce repeat product reads; rate limiting could control tenant request volume. Both are inference.
4. **Alternatives:** local Caffeine cache, DB indexes, API gateway quota service.
5. **Trade-offs:** invalidation/staleness and an additional dependency.
6. **Failure handling:** no cache resilience policy shown; no active limiter filter; `@EnableCaching` absent.
7. **Evidence:** `RedisConfig`, ProductService cache annotations, GatewayConfig/POM.
8. **Improvement:** explicitly enable caching and test tenant-key invalidation; wire a real shared rate limiter or remove the claim.

## 11. PostgreSQL

1. **Context:** identity, catalog, inventory, orders and payments have relational constraints and local transactional writes.
2. **Decision:** PostgreSQL per logical service database; Flyway migrations for schema.
3. **Reasoning:** transactions/FKs/unique indexes suit local business invariants. README says ACID; source has corresponding relational schema.
4. **Alternatives:** one shared DB/schema, document stores for all domains.
5. **Trade-offs:** cross-service joins unavailable; one Compose container is still a shared infrastructure failure domain; migrations/config are inconsistent.
6. **Failure handling:** local transactional rollback only; cross-service changes use Kafka/Saga.
7. **Evidence:** `init-databases.sql`, per-service DB config and migrations.
8. **Improvement:** fix migration locations/entity mappings, remove `ddl-auto:update` in favor of validated migrations, add concurrency constraints.

## 12. JWT and RBAC

1. **Context:** clients need identity/tenant context for service APIs.
2. **Decision:** Identity issues signed access token; Gateway validates and forwards claims; services enforce `@PreAuthorize` authorities.
3. **Reasoning:** stateless validation and centralized external auth are plausible. No refresh/revocation design is evidenced.
4. **Alternatives:** opaque token introspection, service-local JWT verification, OAuth2 resource server/JWKS.
5. **Trade-offs:** shared secret distribution, stale embedded permissions, trusted-header boundary.
6. **Failure handling:** expired token rejected at Gateway; no revoke/refresh flow found; mismatch in permission vocabulary blocks legitimate owner access.
7. **Evidence:** `JwtTokenService`, Gateway `AuthenticationFilter`, common filter, controllers.
8. **Improvement:** align authority names, sign internal assertions or verify JWT in every service, secret manager, add refresh/revocation if required.

## 13. Multi-tenancy

1. **Context:** multiple tenants share service tables.
2. **Decision:** UUID `tenant_id` row scoping; repositories/indexes include tenant in many reads/uniques.
3. **Reasoning:** shared database deployment is operationally compact. No row-level security policy or physical partitioning is present.
4. **Alternatives:** schema/database per tenant, PostgreSQL RLS, sharding.
5. **Trade-offs:** all query paths must include tenant; one missed predicate becomes cross-tenant access.
6. **Failure handling:** some service paths scope well, others query by ID/global subject.
7. **Evidence:** SQL tenant columns and `findByIdAndTenantId` repository methods; Gateway tenant claim extraction.
8. **Improvement:** enforce tenant in service principal and repository APIs; add composite tenant FKs/unique constraints and tests (tests would require separate authorization).

## 14. Distributed tracing

1. **Context:** request/event flows span services.
2. **Decision:** trace header + MDC + event envelope traceId; Brave/Micrometer/Zipkin dependencies/config in part of fleet.
3. **Reasoning:** correlation helps debugging. README claims full request tracing, but source coverage is partial.
4. **Alternatives:** OpenTelemetry context propagation, structured logs only.
5. **Trade-offs:** sampling cost and context consistency; custom `X-Trace-Id` is not automatically a distributed span.
6. **Failure handling:** trace still in event payload when set; several services lack bridge and Gateway reactive MDC wiring is uncertain.
7. **Evidence:** LoggingFilter, RequestLoggingFilter, EventEnvelope, Config Server tracing config, POM dependencies.
8. **Improvement:** standard W3C context propagation, instrumentation for all consumers, consistent trace/span IDs, dashboards and sampling policy.

## 15. SignalR

1. **Context:** push notification updates to connected tenant clients.
2. **Decision:** .NET `NotificationHub` groups connections by tenant ID and worker broadcasts `ReceiveNotification`.
3. **Reasoning:** SignalR provides hub-based client push, which is the README rationale; no comparison/benchmark exists.
4. **Alternatives:** SSE/WebSocket in Java, push/email provider, client polling.
5. **Trade-offs:** another runtime and realtime connection state; group auth must bind tenant to authenticated claims.
6. **Failure handling:** notification is stored before broadcast; if push fails after persistence, consumer retry sees inbox and may skip rebroadcast.
7. **Evidence:** `Program.cs`, `NotificationHub.cs`, `KafkaConsumerService.cs`.
8. **Improvement:** authenticate sockets, authorize group membership from trusted token, persist delivery state/retry and deploy with shared scale-out backplane if needed.

## 16. Database per service

1. **Context:** avoid shared table writes between business domains.
2. **Decision:** separate PostgreSQL DB names and separate service repository/entity packages; Audit/Notification use Mongo.
3. **Reasoning:** ownership/isolation is evident; operational independence is not—one local PostgreSQL container hosts several DBs.
4. **Alternatives:** schema per service or shared DB with strict module boundaries.
5. **Trade-offs:** local joins stay simple inside a service; global reporting needs events/read models and duplicated data.
6. **Failure handling:** logical service data remains isolated, but one PostgreSQL process remains a shared failure point in local infra.
7. **Evidence:** service config DB URLs, `init-databases.sql`, no cross-service FK in migrations.
8. **Improvement:** establish ownership contracts, backups/retention, schema migration automation and reporting read model.
