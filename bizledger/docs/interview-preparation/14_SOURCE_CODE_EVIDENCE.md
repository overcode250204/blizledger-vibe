# 14 — Source code evidence index

This index is for interview follow-up: name the file/class/method and explain the behavior. Line numbers are from the checkout analyzed. A source reference proves code exists; it does not prove runtime deployment or correctness.

## Repository/build/runtime

| Path | Symbol/config | Why it matters |
|---|---|---|
| `README.md` | Architecture, Saga, tech versions, start guide | Claims to compare against checked-in source; paths use `serivces/` |
| `infra/docker-compose.yml` | services, topic initializer, commented app stanzas | Infrastructure only is active; application service definitions are commented |
| `infra/postgres/init-databases.sql` | `CREATE DATABASE` statements | Logical DB inventory incl. unimplemented reporting/job DBs |
| `infra/prometheus.yml` | scrape targets 8080–8086 | Static host targets; some services lack matching exporter dependencies |
| `service-registry/src/main/java/.../ServiceRegistryApplication.java:7–13` | `@EnableEurekaServer` | Registry bootstrap |
| `service-registry/src/main/resources/application.yaml:1–34` | port 8761, single-node Eureka | Registry runtime config |
| `config-server/src/main/java/.../ConfigServerApplication.java:7–13` | `@EnableConfigServer` | Config Server bootstrap |
| `config-server/src/main/resources/application.yaml:1–35` | native profile, classpath config repo, Bus/Kafka | Central config and refresh setup |
| `config-server/src/main/resources/config-repo/application.yml:6–56` | Eureka/tracing/shared defaults | Shared service defaults |
| `config-server/src/main/resources/config-repo/api-gateway-service.yml:233–396` | live routes | Active routes after earlier commented duplicate block |

## Gateway and shared module

| Path | Symbol/method | Evidence |
|---|---|---|
| `api-gateway-service/src/main/java/com/overcode250204/apigatewayservice/filter/AuthenticationFilter.java:57–114` | `apply` | JWT parse and identity header forwarding |
| `api-gateway-service/src/main/java/com/overcode250204/apigatewayservice/filter/LoggingFilter.java:20–89` | `filter`, trace generation | `X-Trace-Id`, response header, request logging |
| `api-gateway-service/src/main/java/com/overcode250204/apigatewayservice/filter/AccessLogFilter.java:12–60` | `filter` | Per-route GatewayFilter; not attached in active route YAML |
| `api-gateway-service/src/main/java/com/overcode250204/apigatewayservice/filter/PublicUrlFilter.java:12–39` | `filter` | Public URL marker; no bean registration/route attachment found |
| `api-gateway-service/src/main/java/com/overcode250204/apigatewayservice/config/GatewayConfig.java:12–22` | `userKeyResolver` | Rate-limit key selection only; no limiter found |
| `common/src/main/java/com/overcode250204/common/security/InternalGatewayAuthenticationFilter.java:17–75` | `doFilterInternal` | Treats incoming identity headers as authenticated principal |
| `common/src/main/java/com/overcode250204/common/web/RequestLoggingFilter.java:15–57` | `doFilterInternal` | Copies trace/user/tenant headers into MDC |
| `common/src/main/java/com/overcode250204/common/aspect/IdempotentInboxAspect.java:42–95` | `enforceIdempotency` | Shared inbox query/proceed/insert algorithm and plural table SQL |
| `common/src/main/java/com/overcode250204/common/aspect/AuditLogAspect.java:29–84` | `auditAroundMethod` | Structured AUDIT log interceptor; component scanning not shown |
| `common/src/main/java/com/overcode250204/common/event/EventEnvelope.java:26–85` | record/factory/accessors | Cross-language event envelope |
| `common/src/main/java/com/overcode250204/common/web/ApiResponse.java:12–32` | `ApiResponse` record | Shared response wrapper |
| `common/pom.xml:1–36` | artifact ID/version | In-tree module coordinates differ from service `bizledger-common` dependency |

## Identity

| Path | Symbol/method | Evidence |
|---|---|---|
| `identity-service/src/main/java/com/overcode250204/identityservice/controller/AuthController.java:15–36` | `login`, `registerTenant`, `me` | Public auth endpoints and current-user dependency |
| `identity-service/src/main/java/com/overcode250204/identityservice/service/impl/AuthService.java:32–39` | `DEFAULT_OWNER_PERMISSIONS` | Permission vocabulary differs from downstream colon authorities |
| `.../AuthService.java:52–133` | `registerTenant` | Tenant/owner/role, permission assignment, outbox events, JWT response |
| `.../AuthService.java:97–102` | `assignPermissionToRole` call | Passes owner user ID as role ID |
| `.../AuthService.java:135–161` | `login` | BCrypt match and role/permission lookups |
| `identity-service/src/main/java/com/overcode250204/identityservice/repository/UserRoleRepository.java:19–30` | role/permission native inserts | Method argument semantics and FK-backed inserts |
| `identity-service/src/main/java/com/overcode250204/identityservice/service/impl/JwtTokenService.java:28–68` | generate/parse | JWT claims, expiry, issuer requirement in Identity parser |
| `identity-service/src/main/java/com/overcode250204/identityservice/filter/JwtAuthenticationFilter.java:21–75` | `doFilterInternal` | Skips auth endpoints and parses tokens elsewhere |
| `identity-service/src/main/java/com/overcode250204/identityservice/config/security/SecurityConfig.java:24–84` | `securityFilterChain` | Public path list, method security, password encoder |
| `identity-service/src/main/java/com/overcode250204/identityservice/aspect/CurrentUserArgumentResolver.java:15–34` | `resolveArgument` | Requires an authenticated `AuthenticatedUser`; registration not found |
| `identity-service/src/main/java/com/overcode250204/identityservice/util/OidcTokenValidator.java:25–98` | `parseAndValidateToken` | Expiry/issuer checks and signature fail-open branches |
| `identity-service/src/main/java/com/overcode250204/identityservice/util/OidcTokenValidator.java:100–170` | `getPublicKey` | JWKS fetch/cache and null return on failure |
| `identity-service/src/main/java/com/overcode250204/identityservice/service/impl/SsoMfaComplianceService.java:47–149` | `ssoLogin` | SSO auto-onboarding and different role link behavior |
| `.../SsoMfaComplianceService.java:161–203` | `enrollMfa`, `verifyMfa` | TOTP setup/verification; login does not enforce MFA |
| `.../SsoMfaComplianceService.java:205–242` | in-memory `TokenBucket`, `getRateLimit` | Local limiter only for endpoint response |
| `.../SsoMfaComplianceService.java:244–330` | data export/erasure | Global subject lookup without tenant comparison |
| `identity-service/src/main/resources/migration/identity/V1__init_identity.sql:6–129` | relational schema | Identity ownership/constraints/outbox/API key/feature flags |
| `config-server/src/main/resources/config-repo/identity-service.yml:41–46` | JWT properties | `bizledger` issuer, 60-minute access token, secret stored in config |

## Catalog

| Path | Symbol/method | Evidence |
|---|---|---|
| `catalog-service/src/main/java/com/overcode250204/catalogservice/controller/ProductController.java:21–135` | Product endpoints | Tenant headers, authority names, search/pricing/reindex routes |
| `.../ProductService.java:47–64` | `getProducts`, `getProductById` | Tenant query and cache annotation |
| `.../ProductService.java:67–105` | `createProduct` | SQL save, category check, direct ES sync and outbox |
| `.../ProductService.java:131–154` | `calculatePrice` | Quantity-tier selection |
| `.../ProductService.java:156–193` | autocomplete/recommendations/analytics/reindex | Hardcoded/sample responses |
| `catalog-service/src/main/java/com/overcode250204/catalogservice/service/impl/ProductSearchService.java:31–72` | `sync` | Best-effort Elasticsearch write; catches errors |
| `.../ProductSearchService.java:74–113` | `search` | Tenant + active filter and optional query/range |
| `catalog-service/src/main/java/com/overcode250204/catalogservice/config/redis/RedisConfig.java:17–46` | `cacheManager` | TTL config without `@EnableCaching` |
| `catalog-service/src/main/java/com/overcode250204/catalogservice/CatalogServiceApplication.java:7–13` | `@EnableScheduling` | Catalog OutboxPublisher scheduler enabled |
| `catalog-service/src/main/resources/migration/catalog/V1__init_catalog.sql:6–67` | category/product/outbox/inbox schema | `inbox_event` singular |
| `catalog-service/src/main/resources/migration/catalog/V2__add_pricing_tiers.sql:6–18` | pricing tiers | Tier schema |

## Inventory

| Path | Symbol/method | Evidence |
|---|---|---|
| `inventory-service/src/main/java/com/overcode250204/inventoryservice/controller/InventoryController.java:14–79` | inventory routes | Tenant header, read/write authorities, unused `ttlSeconds` |
| `.../messaging/OrderEventConsumer.java:31–71` | `consumeOrderEvents` | Event switch and broad catch |
| `.../service/impl/InventoryServiceImpl.java:34–90` | `reserveStock` | Reservation transaction and failure outbox rollback risk |
| `.../InventoryServiceImpl.java:92–116` | `releaseStock` | Stock compensation |
| `.../InventoryServiceImpl.java:118–137` | `commitStock` | Mark reservations completed on order.approved |
| `.../InventoryServiceImpl.java:139–153` | `adjustStock` | No explicit lower bound |
| `.../InventoryServiceImpl.java:223–300` | direct reserve/release | Random order ID and tenant checks |
| `inventory-service/src/main/resources/migration/inventory/V1__init_inventory.sql:6–75` | inventory schema | Unique stock/reservation constraints; singular `inbox_event` |
| `config-server/src/main/resources/config-repo/inventory-service.yml` | `spring.flyway.locations` | Points to `classpath:migration/payment`, not inventory |
| `inventory-service/src/main/java/com/overcode250204/inventoryservice/InventoryServiceApplication.java:6–12` | app bootstrap | No `@EnableScheduling` |

## Order

| Path | Symbol/method | Evidence |
|---|---|---|
| `order-service/src/main/java/com/overcode250204/orderservice/controller/OrderController.java:17–76` | order routes | Actual create-then-submit URLs and authorities |
| `.../service/impl/OrderService.java:41–42` | Catalog `@GrpcClient` | Static gRPC stub field |
| `.../OrderService.java:58–103` | `createOrder` | Per-item gRPC lookup, DRAFT save, snapshots |
| `.../OrderService.java:105–133` | `submitOrder` | PENDING_APPROVAL and approval request event |
| `.../OrderService.java:135–198` | event state handlers | APPROVED/APPROVAL_FAILED/PAID assignments |
| `.../OrderService.java:200–223` | manual approve/cancel | Approve path calls reservation handler; cancel lacks allowed-state check |
| `order-service/src/main/java/com/overcode250204/orderservice/messaging/InventoryEventConsumer.java:29–58` | inventory listener | Event ID annotation and event branches |
| `.../messaging/PaymentEventConsumer.java:29–55` | payment listener | Payment success handler and broad catch |
| `order-service/src/main/java/com/overcode250204/orderservice/entity/Order.java:12–66` | Order entity | Quoted `order` table; eager items |
| `.../entity/OrderItem.java:10–49` | OrderItem entity | `order_item` mapping |
| `order-service/src/main/resources/migration/order/V1__init_order.sql:6–73` | order schema | plural `orders`, `order_items`, `outbox_events`, `inbox_events` |
| `config-server/src/main/resources/config-repo/order-service.yml:22–41` | Flyway and gRPC | Migration path and `static://localhost:9090` Catalog client |
| `order-service/src/main/java/com/overcode250204/orderservice/OrderServiceApplication.java:6–12` | app bootstrap | No `@EnableScheduling` |

## Payment

| Path | Symbol/method | Evidence |
|---|---|---|
| `payment-service/src/main/java/com/overcode250204/paymentservice/messaging/OrderApprovedConsumer.java:30–57` | `consumeOrderApproved` | Invoice creation on order.approved |
| `.../service/impl/PaymentService.java:34–54` | `createInvoice` | PENDING_PAYMENT invoice and invoice.created event |
| `.../PaymentService.java:56–92` | `processPayment` | Always SUCCESS, marks invoice PAID, emits event |
| `.../PaymentService.java:106–124` | `refundPayment` | Marks original transaction REFUNDED, supplied amount not applied to accounting |
| `.../PaymentService.java:126–161` | subscriptions/FX | Hardcoded/sample values |
| `payment-service/src/main/resources/migration/payment/V1__init_payment.sql:6–60` | invoice/transaction/outbox/inbox schema | Singular inbox table |
| `payment-service/src/main/resources/migration/payment/V2__add_subscriptions_and_fx.sql:6–36` | subscription/FX schema | Tables not used by sample APIs |
| `config-server/src/main/resources/config-repo/payment-service.yml:10–25` | JPA/Flyway/Kafka | Flyway location omitted while JPA validates |
| `payment-service/src/main/java/com/overcode250204/paymentservice/PaymentServiceApplication.java:6–12` | app bootstrap | No `@EnableScheduling` |

## Audit and Notification

| Path | Symbol/method | Evidence |
|---|---|---|
| `audit-service/src/main/java/com/overcode250204/auditservice/messaging/AuditConsumer.java:37–83` | `consumeAuditEvent` | Topic list, Mongo save, best-effort ES, exception swallowing |
| `audit-service/src/main/java/com/overcode250204/auditservice/entity/AuditEvent.java:14–48` | Mongo `audit_log` document | TTL and indexes |
| `audit-service/src/main/java/com/overcode250204/auditservice/repository/AuditEventRepository.java:10–12` | Mongo repository | Tenant pageable list |
| `audit-service/src/main/java/com/overcode250204/auditservice/service/impl/AuditSearchService.java:45–99` | search/index | Elasticsearch criteria and swallowed index error |
| `audit-service/src/main/java/com/overcode250204/auditservice/DEV_SPEC.md:3–37` | old documentation | PostgreSQL claim contradicts actual Mongo repository |
| `notification-service/notification-service/Program.cs:22–95` | app setup | Mongo, SignalR, worker and hub path |
| `.../Messaging/KafkaConsumerService.cs:10–82` | `ExecuteAsync` | topics, group, manual offset commit, error loop |
| `.../KafkaConsumerService.cs:84–142` | dedupe/notification | inbox-before-notification write, SignalR broadcast |
| `notification-service/notification-service/NotificationHub.cs:5–38` | connection groups | Client-provided tenant ID |
| `notification-service/notification-service/Controllers/NotificationController.cs:6–14` | controller | Empty action surface |
| `notification-service/notification-service/notification-service.csproj:3–16` | target/dependencies | net8, MongoDB.Driver, Confluent.Kafka; no EF |

## Cross-cutting evidence of missing wiring

| Claim | Evidence |
|---|---|
| Scheduling only enabled in Identity and Catalog | `rg` found `@EnableScheduling` only in their application classes; `@Scheduled` publishers exist also in Order/Inventory/Payment |
| No distributed locks/version columns | Search for `@Version`, `@Lock`, `PESSIMISTIC`, `OPTIMISTIC`, `FOR UPDATE` found none in the business entities/repositories |
| No tracked CI workflow | `git ls-files .github` returned no paths |
| No API-key authentication filter | API-key entity/service/controller exist; no request authentication component references `key_hash` validation |
| No gRPC server | `@GrpcClient` appears in Order; no `.proto` or `@GrpcService` implementation was found |
| Mixed Spring versions | module POMs show Boot 3.3.9, 3.5.6 and 4.1.0; Cloud 2023.0.3, 2025.0.0 and 2025.1.2 |

## Who did what?

Not determinable from source structure alone. Git history, file authorship metadata or project-specific statements may help, but do not claim that you designed or implemented all services unless you can substantiate it independently.
