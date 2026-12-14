# 03 — Service deep dive

## Shared conventions and caveats

Most Java services use Controller → Service interface/implementation → Spring Data repository → local DB, and wrap HTTP bodies in `common.web.ApiResponse`. DTO/entity mapping is mostly handwritten; Order, Payment and Inventory controllers expose some entities directly. Local exception enums/exceptions exist. `common.web.GlobalExceptionHandler` exists in the common module, but the app packages are rooted at `com.overcode250204.<service>` and no global scan/import of all `com.overcode250204.common` components was found. Treat common AOP/exception components as **unverified wiring** unless the external `bizledger-common` artifact supplies auto-configuration.

There is no explicit Mapper library. Most services map in private `mapToResponse` methods or directly serialize entities. Interfaces are used for many service contracts (`IOrderService`, `IInventoryService`, etc.), while repository interfaces extend Spring Data repositories.

## API Gateway

**Responsibility:** route client calls using Eureka service IDs, validate JWT for protected route groups, and attach identity/trace headers.

- Active routes are in `config-server/src/main/resources/config-repo/api-gateway-service.yml` around lines 233–396. They include Identity, Catalog, Inventory, Order, Payment, Audit, Notification and a Reporting route. Reporting has no service in this repo.
- Protected routes attach `AuthenticationFilter`; `apply` checks the `Bearer ` scheme, parses a signed JWT with the configured shared HMAC key, then forwards `X-User-Id`, `X-Tenant-Id`, `X-Roles`, `X-Permissions`, `X-Trace-Id` (`api-gateway-service/.../AuthenticationFilter.java:57–114`). Public login/register routes omit it.
- `LoggingFilter` is a `GlobalFilter` and generates/forwards trace IDs. `AccessLogFilter` is only a per-route `GatewayFilter` bean and is not attached by the active YAML. `PublicUrlFilter` is neither annotated as a bean nor attached by the route config.
- `GatewayConfig.userKeyResolver()` picks tenant, Authorization, remote address or `unknown`; no `RequestRateLimiter` filter or `RedisRateLimiter` configuration uses it. README rate limiting is not verified.
- Route `/notification-service/...` uses `lb://notification-service`; the .NET app has no Eureka registration. That route cannot be resolved from source-configured Eureka alone.
- Config import is optional in Gateway's local `application.yaml`; without Config Server route definitions are absent. Compose does not start Config Server, Gateway or Eureka.

## Identity Service

**Business boundary:** tenant and user identity, password login, JWT generation, user-role-permission data, API-key records, feature flags, SSO/MFA and compliance operations.

**Representative flow — password login:**

`POST /api/v1/auth/login` → `AuthController.login` → `IAuthService.login` / `AuthService.login` → `UserRepository.findByEmail` → BCrypt `PasswordEncoder.matches` → role/permission queries → `JwtTokenService.generateAccessToken` → `AuthResponse`.

Evidence: `identity-service/.../controller/AuthController.java:15–35`; `.../service/impl/AuthService.java:135–161`; `.../service/impl/JwtTokenService.java:28–49`; `.../config/security/SecurityConfig.java:24–84`.

**Tenant registration:** `AuthService.registerTenant` normalizes tenant code/email, saves tenant, owner user and role, creates/looks up permission records, links role and permissions, writes `tenant.created` and `user.created` via `IOutboxService`, then returns an access token. The role-permission link passes `owner.getId()` at `AuthService.java:97–102`; `UserRoleRepository.assignPermissionToRole(roleId, permissionId)` inserts that argument into `role_permission.role_id`. It should correspond to `ownerRole.getId()`, as the SSO path correctly uses `ownerRole.getId()` at `SsoMfaComplianceService.java:122–131`. With the schema FKs, this is a concrete registration failure candidate and should be described as a likely bug, not a design choice.

**Data:** PostgreSQL `identity_db`; V1 contains tenant, user, role, permission, link tables, outbox, API keys, feature flags and CDC subscription table. `V2` alters columns; `V3` seeds an admin. Password uses BCrypt. API-key service hashes/generated keys for storage, but there is no API-key authentication filter/interceptor in the repository; “M2M API-key authentication” is therefore not verified.

**Security gaps:** `JwtAuthenticationFilter` skips all `/api/v1/auth...` paths; `SecurityConfig` permits `/api/v1/auth/**`. Yet `AuthController.me` expects a principal via `@CurrentUser`. The custom `CurrentUserArgumentResolver` throws when the principal is missing, and no MVC config registering that resolver was found. So `/me` is not a verified authenticated route. Additionally, registration emits permissions such as `product.manage` and `order.create`, while Catalog/Order/etc. require `product:read`/`order:write`; the resulting owner token lacks the exact authorities those controllers check.

**SSO/MFA/compliance:** `OidcTokenValidator` fetches JWKS for Google/Okta-like providers, but accepts explicit mock signature tokens and allows signature verification to be bypassed when `kid` is absent or no matching public key can be fetched. It manually checks `exp` only if present, checks issuer partly with substring matching, and does not validate audience/client ID or nonce in this code. MFA can enroll and verify TOTP, but `AuthService.login` does not require MFA when `mfaEnabled` is true. `requestDataExport`/`requestErasure` lookup a user globally by ID/email without verifying the caller's tenant against the target; this is a cross-tenant authorization risk for privileged compliance endpoints. The in-memory rate limiter is a local `ConcurrentHashMap` bucket and only the `/rate-limit` endpoint consumes it; it is not a distributed login/API limiter.

## Catalog Service

**Responsibility:** tenant-scoped product and category CRUD, quantity-tier pricing, product search.

**Representative flow — create product:**

`POST /api/v1/products` → `ProductController.createProduct` (validates request, passes `X-Tenant-Id`) → `ProductService.createProduct` (SKU duplicate check, category existence check, save `Product`) → `ProductSearchService.sync` → save `catalog.product.created` in local outbox → API response.

Evidence: `catalog-service/.../controller/ProductController.java:64–72`; `.../service/impl/ProductService.java:67–105`; `.../service/impl/ProductSearchService.java:31–72`.

**Data/integrations:** PostgreSQL `catalog_db`, `product`, `product_category`, `product_pricing_tier`, outbox/inbox; Elasticsearch index document `ProductDocument`; Redis cache manager configuration. Product search filters on tenant and active status (`ProductSearchService.search`, lines 74–113). Pricing selects the tier with the greatest `minQuantity <= qty` (`ProductService.calculatePrice`, lines 131–154).

**Important limitations:** category validation calls `existsById(categoryId)` without tenant (`ProductService.java:74–76`), so cross-tenant category association is not prevented by that service check; the DB FK only proves category existence. `sync` catches Elasticsearch exceptions and continues, so SQL can succeed while search remains stale. Product listing is unpaged. `autocomplete`, recommendations, analytics and reindex return hardcoded/sample values (`ProductService.java:156–193`). Cache annotations exist but there is no `@EnableCaching`; effective caching is unverified.

**Events:** product create/deactivate/status and category create/deactivate create `catalog.events` outbox rows. The scheduled publisher is active in this module because `CatalogServiceApplication` has `@EnableScheduling`.

## Inventory Service

**Responsibility:** tenant stock counters, movement/reservation records, and Saga participant for order events.

**Representative event flow:** `OrderEventConsumer.consumeOrderEvents` listens to `order.events`, parses the `EventEnvelope`, then for `order.approval_requested` calls `InventoryServiceImpl.reserveStock`; for `order.cancelled` it releases; for `order.approved` it calls `commitStock` (`inventory-service/.../messaging/OrderEventConsumer.java:31–71`). `reserveStock` checks available stock, decrements available/increments reserved, writes reservations, and intends to emit `inventory.reserved`; on exception it intends to emit `inventory.reserve_failed` (`.../service/impl/InventoryServiceImpl.java:34–90`).

**Data:** `inventory_item`, `stock_movement`, `stock_reservation`, outbox and inbox in `inventory_db`; indexes/constraints are in `migration/inventory/V1__init_inventory.sql`. Unique `(order_id, product_id)` reservation index exists. The config repo points Flyway to `classpath:migration/payment`, not `migration/inventory`, so the checked-in inventory migration is not selected by that config. `ddl-auto:update` may create entity tables, but does not make the checked-in migration path correct.

**Potential problems:** `reserveStock` writes a failure outbox event then rethrows inside the same `@Transactional` method; a runtime exception rolls that event and earlier stock writes back. The listener catches exceptions and returns, which can make a failed record look successfully handled to Kafka. No explicit optimistic/pessimistic locking or `@Version` is present for stock updates. The direct reserve endpoint accepts `ttlSeconds` but never passes it to the service; that API creates a reservation with a random order ID. `adjustStock`/`adjust` permit negative deltas without a lower-bound check. `StockMovement` is constructed in the Saga reserve path but not saved there.

## Order Service

**Responsibility:** own order status and history and coordinate the event workflow.

**Representative flow:** `OrderController.createOrder` → `OrderService.createOrder` queries Catalog via blocking gRPC for every item, verifies active flag, snapshots price/SKU/name, creates a DRAFT order and history. `submitOrder` validates DRAFT, sets `PENDING_APPROVAL`, records history and saves `order.approval_requested` to outbox. `InventoryEventConsumer` later calls `handleInventoryReserved` or `handleInventoryFailed`; these update status and emit `order.approved` or `order.cancelled`. `PaymentEventConsumer` on `payment.succeeded` sets `PAID`.

Evidence: `order-service/.../controller/OrderController.java:42–75`; `.../service/impl/OrderService.java:58–133`, `137–198`, `202–223`; consumers under `.../messaging/`.

**Data:** migration has `orders`, `order_items`, `order_status_history`, `outbox_events`, `inbox_events`. JPA entities instead map Order to quoted `"order"`, OrderItem to `order_item`, and OutboxEvent to `outbox_event`. `order-service.yml` sets `ddl-auto:update`, so Hibernate may create a second set of tables; code and migration schema disagree. `Order.items` is `EAGER`; a paginated list can become expensive.

**Security:** Order has `SecurityConfig` and method security. Downstream auth is based on `InternalGatewayAuthenticationFilter`, which turns unsigned `X-User-Id`, `X-Tenant-Id`, role and permission headers into an authenticated principal. This is only safe when network access is restricted to a trusted gateway; no signed internal assertion or mTLS is shown.

**State transition gaps:** `handleInventoryReserved`, `handleInventoryFailed`, and `handlePaymentSucceeded` query by order ID without tenant in the query or checking stored `tenantId` against event tenant. The HTTP `approveOrder` path calls `handleInventoryReserved` directly and can advance a pending order without evidence of reservation. `cancelOrder` accepts any current status. No client idempotency key or explicit order aggregate version is present.

**gRPC gap:** POM includes a gRPC client and `OrderService` injects a Catalog blocking stub with address `static://localhost:9090`; no in-repo proto/server implementation was found. Treat product lookup as an unresolved external integration, not a fully verified end-to-end call.

## Payment Service

**Responsibility:** create pending invoices after approval, record simulated payment, and emit success.

`OrderApprovedConsumer` listens to `order.events`; when it sees `order.approved`, it calls `PaymentService.createInvoice`. `PaymentService.processPayment` tenant-scopes invoice lookup, returns if already paid, creates a `SUCCESS` transaction, marks invoice `PAID`, and emits `payment.succeeded`.

Evidence: `payment-service/.../messaging/OrderApprovedConsumer.java:30–57`; `.../service/impl/PaymentService.java:34–92`.

**Data/config:** migrations are under `src/main/resources/migration/payment`. The Config Server Payment YAML enables Flyway and `ddl-auto:validate` but does not set `spring.flyway.locations`; default Flyway location does not match this directory. On an empty `payment_db`, the migration/schema setup is therefore likely to fail. This was established by file comparison, not by running the service.

**Limitations:** payment is a simulation: no payment provider client is present, supplied amount is not compared with invoice amount, and transaction is always created as `SUCCESS`. Refund only marks the original transaction `REFUNDED`; it ignores the supplied refund amount for accounting and returns a random refund ID. Subscription/FX endpoints return hardcoded data and do not use the `subscription`/`fx_rate` tables created in V2. Invoice uniqueness `(tenant_id, order_id)` is present, but consumer idempotency must work to avoid duplicate inserts.

## Audit Service

**Responsibility:** consume domain events, persist searchable audit rows, and serve tenant-scoped list/search APIs.

`AuditConsumer` listens to `catalog.events`, `inventory.events`, `order.events`, `payment.events`, and `identity.events`, maps the envelope to `AuditEvent`, saves it to MongoDB, then best-effort indexes an `AuditDocument` into Elasticsearch (`audit-service/.../messaging/AuditConsumer.java:37–83`). `AuditController` queries Mongo for pageable tenant list and `AuditSearchService` builds Elasticsearch Criteria (`.../controller/AuditController.java:33–72`, `.../service/impl/AuditSearchService.java:45–86`).

The Mongo collection is `audit_log`; an index on `timestamp` expires docs after 90 days (`.../entity/AuditEvent.java:14–48`). Elasticsearch indexing errors are logged and swallowed (`AuditSearchService.index`, lines 92–99). There is no relational PostgreSQL audit schema in this module; `DEV_SPEC.md` claims PostgreSQL and is stale. `AuditConsumer` catches all exceptions and returns. Its shared `@IdempotentInbox` annotation uses the common aspect, but no in-repo relational inbox table exists for Audit and no aspect bean registration was found.

## Notification Service (.NET)

**Responsibility:** background Kafka consumer creates tenant notifications in MongoDB and sends SignalR group broadcasts.

- `Program.cs` registers Mongo, `INotificationService`, SignalR and `KafkaConsumerService`; maps hub at `/hubs/notifications`.
- `KafkaConsumerService` consumes only order/inventory/payment topics, with manual offset commits and a Mongo inbox collection. It writes an inbox record before notification, then sends to group named by `tenantId`.
- `NotificationHub.OnConnectedAsync` takes tenant from query string or `X-Tenant-Id` and adds the connection to that group. No authentication scheme or tenant claim validation is configured, so a client can choose another tenant ID.
- `NotificationController` is empty. Notification/webhook service methods exist but have no API endpoints wired in this controller. Webhook delivery is not implemented by a worker in this tree.
- Project targets .NET 8 (`net8.0`) and uses MongoDB.Driver with a hand-written Mongo context rather than EF.

Evidence: `notification-service/notification-service/Program.cs:22–95`; `Messaging/KafkaConsumerService.cs:10–82`, `84–142`; `NotificationHub.cs:5–38`; `Controllers/NotificationController.cs:6–14`.

## Infrastructure services

- **Config Server:** `@EnableConfigServer`, native `classpath:/config-repo`, Kafka Bus properties. No Git URI is configured.
- **Eureka:** `@EnableEurekaServer`, single-node configuration; clients register/fetch per shared config.
- **Common:** `ApiResponse`, `ApiError`, exception hierarchy, event envelope, filters, `@AuditLog`, `@IdempotentInbox`, and aspects. App component scanning starts beneath each service package, so common aspects require explicit registration/auto-configuration not shown here. Outbox entity/helper/repository/publisher are duplicated under service packages rather than centralized in this source module.

## Important request/event traces

### Catalog create → search index and event

```text
ProductController.createProduct
  -> ProductService.createProduct (@Transactional)
      -> ProductRepository.existsByTenantIdAndSku
      -> ProductRepository.save
      -> ProductSearchService.sync (caught ES errors; direct external write)
      -> OutboxHelper.saveEvent("catalog.events", "catalog.product.created", ...)
  -> ApiResponse<ProductResponse>
```

### Order submit → Inventory → Payment

```text
OrderController.submitOrder
  -> OrderService.submitOrder
      -> OrderRepository.findByIdAndTenantId
      -> status/history write
      -> OutboxHelper.saveEvent("order.events", "order.approval_requested", ...)
  -> OrderEventConsumer.consumeOrderEvents (Inventory)
      -> reserveStock -> inventory.reserved / reserve_failed outbox
  -> InventoryEventConsumer.consumeInventoryEvents (Order)
      -> update status and emit order.approved / order.cancelled
  -> OrderApprovedConsumer (Payment)
      -> createInvoice -> invoice.created outbox
  -> PaymentController.payInvoice (manual HTTP payment action)
      -> processPayment -> payment.succeeded outbox
  -> PaymentEventConsumer (Order)
      -> status PAID
```

Every arrow is evidenced by methods, but the full runtime chain is not proven because of outbox scheduling, inbox and migration gaps described above.
