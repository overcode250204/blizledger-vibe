# 07 — Database and consistency

## Ownership map

| Service | Store / database | Main data evidenced |
|---|---|---|
| Identity | PostgreSQL `identity_db` | tenants, users, roles, permissions, role/user joins, outbox, API key records, feature flags, CDC subscription records |
| Catalog | PostgreSQL `catalog_db` + Elasticsearch | categories, products, pricing tiers, outbox/inbox; product search documents in Elasticsearch |
| Inventory | PostgreSQL `inventory_db` | item quantities, stock movements, reservations, outbox/inbox |
| Order | PostgreSQL `order_db` | order header/items, status history, outbox/inbox |
| Payment | PostgreSQL `payment_db` | invoices, payment transactions, outbox/inbox, subscription and FX tables (tables exist; API data is currently sample) |
| Audit | MongoDB `audit_db` + Elasticsearch | `audit_log` collection and audit search documents |
| Notification | MongoDB `notification_db` | notifications, inbox events, webhook subscription and delivery-log collections |

`infra/postgres/init-databases.sql` creates logical databases for these services plus reporting/job. A single PostgreSQL container hosts them. There are no cross-service foreign keys; foreign keys are local to the owning service (for example Identity's user→tenant and role link tables, Order's order-item/history relations, Payment's transaction→invoice).

## Schema details and indexes

- **Identity V1:** tenant code unique; user email globally unique; user tenant FK; role tenant FK; composite PKs on user_role and role_permission; API key hash unique; feature flags unique by `(tenant_id,key)`. A nullable global-tenant flag combined with PostgreSQL unique semantics may permit more than one global null-tenant key; inspect before relying on global uniqueness.
- **Catalog V1/V2:** product SKU unique per tenant; product references category by category ID but there is no composite tenant/category constraint. Product indexes include tenant, category and `(tenant_id,is_active)`. Pricing tier unique `(product_id,min_quantity)`; tenant is stored in the tier but not part of that unique index.
- **Inventory V1:** unique `(tenant_id,sku)` and `(tenant_id,product_id)`; unique reservation index `(order_id,product_id)`. No check constraint enforces non-negative available/reserved quantity or positive reservation quantity.
- **Order V1:** indexes tenant and `(tenant,status)`; item/history FK to order. No idempotency/request key or optimistic version column. Migration table names disagree with JPA entity names: `orders` vs `"order"`, `order_items` vs `order_item`, `outbox_events` vs `outbox_event`.
- **Payment V1:** invoice unique `(tenant_id,order_id)`; transaction `reference_no` unique; invoice tenant index. `payment-service.yml` does not set the nested Flyway migration location used by checked-in files, while JPA is configured to validate.
- **Audit Mongo:** compound `(tenantId,timestamp)` and trace ID indexes, TTL index 90 days. This is not PostgreSQL despite README/DEV_SPEC claims.
- **Notification Mongo:** startup creates unique inbox event ID and tenant/read indexes. Data writes are separate Mongo operations, not a Mongo transaction.

## Transaction boundaries

Local `@Transactional` methods cover one service's own relational state. For example, `OrderService.submitOrder` updates order + status history + local outbox row in one intended transaction. `InventoryServiceImpl.reserveStock` changes item counters, reservations and intended outbox rows inside one method transaction. Payment invoice creation and payment processing are similarly local.

There is no distributed DB transaction across services. Kafka messages move state between independently owned databases. That means eventual consistency is expected; APIs can show different service states during the workflow (Order APPROVED while invoice/payment is still pending, for example).

The transaction boundaries are not enough to prove correct event delivery: Order/Inventory/Payment pollers are not scheduled; Inventory failure event is rolled back with its exception; consumer catch blocks can swallow errors. See [04_SAGA_PATTERN.md](04_SAGA_PATTERN.md) and [05_TRANSACTIONAL_OUTBOX.md](05_TRANSACTIONAL_OUTBOX.md).

## Concurrency and race conditions

No `@Version`, JPA `@Lock`, `PESSIMISTIC_WRITE`, `FOR UPDATE`, or SQL check-and-decrement update was found in the stock/order/payment entities and repositories. This creates design risks:

- Two Inventory transactions can read the same `available_qty` before either saves; both may believe stock is sufficient. Database row-level write conflict behavior at the selected isolation level can serialize some writes, but without a conditional update/version, there is no explicit invariant enforcement in source.
- Concurrent submits can both observe DRAFT, set PENDING_APPROVAL and emit different event IDs. There is no submit idempotency key or status compare-and-set.
- Duplicate stock reservation could hit the unique `(order_id, product_id)` constraint, but it may fail after a retry rather than return the prior reservation. The common inbox is intended to solve this but is not verified.
- Repeated same product lines in an order can attempt multiple reservations for the same `(order_id,product_id)` unique index unless request lines are normalized.
- Payment transaction reference is unique, but no duplicate request handling by reference is explicit before inserting; DB constraint becomes the backstop.

Isolation level is not explicitly set in service config; describe Spring/database defaults only if you verify the runtime/database version. No locking strategy should be claimed.

## Query and performance concerns

- `Order.items` uses `FetchType.EAGER`. Mapping paginated orders reads line collections; collection fetching can increase query count and memory use.
- `OrderService.createOrder` does one blocking gRPC lookup per order line rather than a batch lookup. This increases request latency and failure surface.
- Catalog and Inventory list endpoints return full lists for a tenant; Order alone exposes `Pageable` pagination in its repository/controller.
- Inventory `getLowStock` loads all tenant inventory then filters in Java.
- Audit Postgres-style pagination claims in `DEV_SPEC.md` are inaccurate: live implementation uses a Mongo repository pageable query.
- Search APIs return plain `List`, so page metadata is not returned even where Pageable is accepted.

## Tenant isolation

Tenant IDs are row-scoped, not physically partitioned. Repositories commonly use `findByTenantId`/`findByIdAndTenantId`, and product search always adds tenant and active filters. This is a good local ownership pattern, but it is not universal:

- Catalog product creation checks category existence by ID without tenant.
- Order event callbacks load by order ID only and do not compare event tenant to stored tenant.
- Catalog autocomplete/recommendation/search analytics return static/sample data and do not use tenant.
- Payment subscription/FX methods return sample data and ignore tenant.
- Compliance export/erasure look up Identity users globally without comparing caller tenant.
- Downstream Java services derive authentication from unsigned headers. If reachable outside a trusted private network, a caller can spoof both user and tenant.
- Notification SignalR hub lets the client select a tenant group via query/header.

## Migration/config mismatches to know

| Service | Migration resource | Config setting | Effect to discuss |
|---|---|---|---|
| Identity | `migration/identity` | matching location | Versioned schema path is configured |
| Catalog | `migration/catalog` | matching location | Versioned schema path is configured |
| Order | `migration/order` | matching location; `ddl-auto:update` | Migration and entities disagree on main/outbox/item table names; Hibernate update may create duplicate tables |
| Inventory | `migration/inventory` | Config Server says `classpath:migration/payment` | Wrong directory; `ddl-auto:update` may create tables but the intended Flyway migration/constraints are not applied from this path |
| Payment | `migration/payment` | Flyway enabled, no `locations`; JPA `ddl-auto:validate` | Fresh schema is likely not migrated before validation; not run to confirm startup failure |
| Audit | Mongo | Mongo config | No relational migration is expected |

## Interview answer: “Why database per service?”

**Short:** “The Java services have separate logical PostgreSQL databases and own their tables; cross-service state moves through Kafka. That prevents ordinary cross-service SQL joins and keeps writes local, while making reporting and consistency harder.”

**Deep:** “Identity owns tenants/users, Catalog owns product facts, Inventory owns quantities/reservations, Order owns order status, Payment owns invoices/transactions. Foreign keys are local; references such as product IDs or order IDs cross boundaries as UUID values/events. This reduces coupling to another service's schema and allows local transactions, but it requires event contracts, duplicate handling and read-model design. In this checkout all PostgreSQL DBs share one local PostgreSQL container, so it demonstrates logical ownership rather than independent infrastructure or separate failure domains.”

**Evidence:** DB URLs in Config Server YAML, migration ownership, service-local repositories. **Follow-up:** “How would you build a cross-domain report?” **Avoid:** claiming one physical DB instance means shared ownership.
