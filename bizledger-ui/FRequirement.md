# BizLedger Microservices — Advanced Enterprise FRD (Elasticsearch & Zipkin Integrated)

> This document establishes the strict Functional Requirements (FR) and complete API Matrix for the BizLedger platform. It details over 40 production-grade APIs spanning transactional microservices, distributed choreography, centralized searching, and observability tracing.

---

## 1. System-Wide Infrastructure Requirements (Observability & Search Layer)

### FR-INF-001: Centralized High-Performance Search (Elasticsearch)
- **Description:** All high-frequency read operations, multi-faceted product filtering, and deep text analytics must be decoupled from transactional databases and routed through an Elasticsearch cluster.
- **Data Synchronization:** Changes in PostgreSQL (Catalog Service) trigger real-time domain events via Kafka, which are consumed to update the Elasticsearch indexes incrementally.

### FR-INF-002: Distributed Request Tracing (Zipkin)
- **Description:** Every incoming request at the API Gateway must be injected with a unique `X-Correlation-Id` (Trace ID) and `Span ID`.
- **Propagation Rule:** These tracing metadata contexts must be strictly propagated through all downstream HTTP headers and Kafka message envelopes, enabling end-to-end visualization in Zipkin for performance bottleneck analysis and failure isolation.

---

## 2. Complete Enterprise API Matrix (Over 40 APIs)

### 2.1 Module 1: Identity, Multi-Tenant Boundary & RBAC (Port 8081)
Manage system onboarding, isolated cryptographic user sessions, and fine-grained authorization matrices.

1. `POST /api/v1/auth/register-tenant` - Onboard a new business entity, initialize an isolated organization partition.
2. `POST /api/v1/auth/login` - Authenticate primary credentials, return a cryptographically signed tenant-scoped JWT token.
3. `POST /api/v1/auth/refresh-token` - Renew expired access tokens using secure HttpOnly refresh tokens.
4. `POST /api/v1/auth/logout` - Invalidate active session tokens and clear client caching context.
5. `GET  /api/v1/auth/me` - Retrieve authenticated identity profiling data, role mappings, and explicit capability claims.
6. `GET  /api/v1/users` - Paginated fetch of all corporate accounts belonging exclusively to the requesting tenant partition.
7. `POST /api/v1/users` - Provision a new enterprise team member with specific administrative access.
8. `PUT  /api/v1/users/{id}` - Modify existing internal employee identity contexts, contact references, and settings.
9. `POST /api/v1/users/{id}/lock` - Instantly freeze a security account, blocking system authentication.
10. `POST /api/v1/users/{id}/unlock` - Restore regular access privileges to a previously suspended user account.
11. `GET  /api/v1/roles` - Query the custom dictionary of organizational security roles configured by the tenant.
12. `POST /api/v1/roles` - Instantiate a new administrative role with tailored authorization attributes.
13. `PUT  /api/v1/roles/{id}/permissions` - Mutate permission arrays mapped to a specific internal role code.

### 2.2 Module 2: Advanced Catalog & Tiered Pricing System (Port 8082)
Handles base definitions of products alongside dynamic pricing engines routed through Elasticsearch.

14. `POST /api/v1/categories` - Create a new high-level product classification partition.
15. `GET  /api/v1/categories` - Fetch all category matrices configured within the active tenant space.
16. `POST /api/v1/products` - Instantiate a new product master record and emit synchronization events to Kafka.
17. `PUT  /api/v1/products/{id}` - Update metadata descriptions, tracking configurations, or tags of a product.
18. `POST /api/v1/products/{id}/activate` - Restore a product listing to an active state, pushing updates to search indexes.
19. `POST /api/v1/products/{id}/deactivate` - Soft-delete a product, removing visibility across client storefronts.
20. `POST /api/v1/products/{id}/pricing-tiers` - Configure a dynamic price tier (e.g., Wholesale pricing models based on volume).
21. `GET  /api/v1/products/{id}/calculate-price` - Backend price engine calculating cost based on customer rank and bulk size.
22. `GET  /api/v1/products/search` - **[Elasticsearch Routed]** Full-text fuzzy search utilizing faceted taxonomy filters.

### 2.3 Module 3: Concurrency-Protected Inventory & TTL Reservation (Port 8083)
Manages warehouse balances, physical asset movements, and time-bounded stock locking mechanisms.

23. `GET  /api/v1/inventory` - Review stock item metrics, alerting indicators, and system version tokens.
24. `GET  /api/v1/inventory/{productId}` - Fetch single product balance configurations alongside real-time quantities.
25. `POST /api/v1/inventory/{productId}/adjust` - Apply transactional inventory corrections (e.g., cycle counts, damage logs).
26. `GET  /api/v1/inventory/low-stock` - Poll immediate system anomalies matching or falling below designated thresholds.
27. `POST /api/v1/inventory/reserve` - Request temporary stock isolation (Soft Lock) mapped to a strict Time-To-Live duration.
28. `POST /api/v1/inventory/release` - Explicitly trigger stock remediation, freeing reserved assets back into inventory availability.

### 2.4 Module 4: Enterprise Order Lifecycle & Multi-Level Workflow (Port 8084)
Orchestrates complex order states and approval hierarchies based on transaction size.

29. `POST /api/v1/orders` - Initialize a mutable order document under a temporary `DRAFT` status.
30. `GET  /api/v1/orders` - Paginated review of historically captured corporate orders filtered by status or value.
31. `GET  /api/v1/orders/{id}` - Comprehensive inspection of an order context, line items, and current Saga lifecycle phase.
32. `POST /api/v1/orders/{id}/submit` - Advance a draft order to a formal state, executing transactional validity constraints.
33. `POST /api/v1/orders/{id}/approve` - Execute multi-level workflow confirmation (Requires specific Manager/Director roles).
34. `POST /api/v1/orders/{id}/cancel` - Trigger order abandonment and fire asynchronous compensating events to clear stock.

### 2.5 Module 5: Idempotent Billing & Payment Webhooks (Port 8085)
Handles commercial invoices and secure integration channels for digital processing providers.

35. `GET  /api/v1/invoices` - Query all commercial invoice states generated through approved system fulfillment workflows.
36. `GET  /api/v1/invoices/{id}` - Fetch targeted breakdown itemization metrics and balance statements for a specific invoice.
37. `POST /api/v1/payments/mock-create` - Simulate an transaction routing link targeted toward external processors.
38. `POST /api/v1/payments/webhook/mock-success` - **[Idempotent Enforced]** Cryptographically safe callback reception endpoint.

### 2.6 Module 6: Centralized System Auditing & System Logs (Port 8086)
Provides unalterable history logs capturing critical organizational workflows for forensic review.

39. `GET  /api/v1/audit-logs` - Query global system events based on date distributions, tenant keys, or trace context strings.
40. `GET  /api/v1/audit-logs/{id}` - Inspect structural raw JSON payload changes mapped to a specific system operation.

### 2.7 Module 7: Live Pushing & Operational Intelligence (Ports 8091 - 8093)
Driven by .NET supporting worker processes providing real-time client alerts, job triggers, and exports.

41. `GET  /api/v1/notifications` - Pull personal situational alerts historical list.
42. `POST /api/v1/notifications/{id}/read` - Update explicit message state tokens to read.
43. `GET  /api/v1/reports/dashboard` - Fetch aggregate real-time revenue performance models and operational trends.
44. `GET  /api/v1/reports/revenue/export-excel` - Generate an encrypted operational data grid exported via stream binary files.
45. `POST /api/v1/jobs/trigger-reconciliation` - Manually invoke standard system integrity checks matching ledgers to bank logs.

---

## 3. Distributed Flow Mapping & Observability Integration

### 3.1 Trace Flow Sample: End-to-End Order Creation
The following matrix charts exactly how a user execution maps through the distributed landscape, highlighting the verification points for Elasticsearch, database writes, and trace correlation metrics:

```text
[Client Request] 
      │
      ▼
[AWS API Gateway] ──(Injects Correlation/Trace ID)
      │
      ├──> [catalog-service-java]: Executes Product verification using Elasticsearch.
      │
      ├──> [order-service-java]: Commits Order details to PostgreSQL as PENDING_APPROVAL.
      │                          Inserts transactional event block into outbox_events table.
      │
      ├──> [Kafka Event Bus]: Transmits order.approval_requested message with Trace ID envelope.
      │
      ├──> [inventory-service-java]: Consumes message, logs identity via inbox_events, 
      │                              modifies stock balance via Optimistic Locking.
      │
      ▼
[Zipkin Dashboard] ──(Aggregates Span metrics across all network hops for visualization)