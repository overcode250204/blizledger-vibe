# 04 — Saga pattern in BizLedger

## Short answer

The repository implements an **orchestration-style, event-driven order workflow**: Order owns order status and makes the decisions after Inventory and Payment events. Inventory and Payment are participants. It is not a dedicated Saga framework: there is no Saga table, saga ID/state machine engine or retry dashboard. Order rows plus status history are the durable business state. The pattern is present in code, but the end-to-end flow is only partial because outbox scheduling is disabled in Order/Inventory/Payment, inbox annotations are not shown as wired, and failure paths have transaction/ack gaps.

## Why Saga is relevant here

A single local ACID transaction cannot atomically update Order DB, Inventory DB, Payment DB and Kafka. Holding a distributed lock/transaction coordinator across all participants would add coupling and failure sensitivity. A Saga models a business operation as local commits and messages; if a later step fails, participants execute compensating business actions. That provides eventual consistency, not one instantaneous global rollback.

This is a conceptual explanation. The repository does not implement 2PC, distributed locking or a Saga library; do not claim it proved those approaches impossible or benchmarked them.

## Source-backed happy path

| Step | Source behavior | Evidence / status |
|---|---|---|
| 1. Create order | `OrderController.createOrder` calls `OrderService.createOrder`; service synchronously queries Catalog gRPC for every line, snapshots name/SKU/price and saves DRAFT | **VERIFIED IN CODE**; gRPC server not found, so integration is unresolved |
| 2. Submit order | `submitOrder` requires DRAFT, sets `PENDING_APPROVAL`, writes history, adds `order.approval_requested` to Order outbox | **VERIFIED IN CODE** |
| 3. Reserve stock | Inventory `OrderEventConsumer` handles `order.approval_requested`; `reserveStock` decrements available and increases reserved, saves reservations | **VERIFIED IN CODE** for method logic |
| 4. Report result | Inventory calls outbox for `inventory.reserved`; intended failure event is `inventory.reserve_failed` | Success event path present; failure event is rolled back when exception escapes the same transaction |
| 5. Approve order | Order consumes inventory event; `handleInventoryReserved` moves PENDING_APPROVAL → APPROVED and emits `order.approved` | **VERIFIED IN CODE** |
| 6. Create invoice | Payment consumes `order.approved`; `createInvoice` stores PENDING_PAYMENT invoice and emits `invoice.created` | **VERIFIED IN CODE**, but Payment migration location is wrong/unset in Config Server YAML |
| 7. Mark paid | Payment API processes a manual payment request, sets invoice and transaction to PAID/SUCCESS, publishes `payment.succeeded`; Order moves APPROVED → PAID | **VERIFIED IN CODE**, payment provider is simulated |
| 8. Compensate | Order failure handler sets APPROVAL_FAILED and emits `order.cancelled`; Inventory handles cancellation with `releaseStock` | **PARTIALLY IMPLEMENTED**; inventory failure event publication rolls back, and no `payment.failed` compensation flow exists |

Main implementation: `OrderService.submitOrder` (`order-service/.../service/impl/OrderService.java:105–133`); Inventory consumer and service (`inventory-service/.../messaging/OrderEventConsumer.java:31–71`, `.../service/impl/InventoryServiceImpl.java:34–116`); Order event consumers/state transitions (`order-service/.../messaging/InventoryEventConsumer.java:29–58`, `.../service/impl/OrderService.java:135–198`); Payment consumer/service (`payment-service/.../messaging/OrderApprovedConsumer.java:30–57`, `.../service/impl/PaymentService.java:34–92`).

## Orchestration vs choreography

- **Choreography:** participants react to domain events and no central coordinator chooses the next action.
- **Orchestration:** a coordinator holds workflow state, decides the next command/event, and handles outcomes.
- **BizLedger:** Order is the central decision point for order statuses and emits `order.approved` only after inventory success; it emits `order.cancelled` after inventory failure. This makes the workflow orchestration-style. Participants are still event consumers, so transport looks event-driven and has choreographic aspects. The most precise interview phrasing is: “Order acts as a lightweight orchestrator through the order status and event handlers; this is not a dedicated orchestration engine.”

The state is stored in `orders.status` plus `order_status_history`. There is no explicit `saga_instance`/`saga_step` table, retry schedule, timeout state, or recovery scanner. The Order DB schema uses a different table name than the JPA entity (`orders` migration vs quoted `order` entity), so the deployed state table may be created by Hibernate update separately from the Flyway table.

## State and event map

```mermaid
stateDiagram-v2
    [*] --> DRAFT: createOrder
    DRAFT --> PENDING_APPROVAL: submitOrder / order.approval_requested
    PENDING_APPROVAL --> APPROVED: inventory.reserved / order.approved
    PENDING_APPROVAL --> APPROVAL_FAILED: inventory.reserve_failed / order.cancelled
    APPROVED --> PAID: payment.succeeded
    DRAFT --> CANCELLED: cancelOrder / order.cancelled
    PENDING_APPROVAL --> CANCELLED: cancelOrder / order.cancelled
    APPROVED --> CANCELLED: cancelOrder / order.cancelled
```

The diagram reflects the methods, not guarded valid transitions. `cancelOrder` does not validate allowed source statuses, and the direct `approveOrder` endpoint calls `handleInventoryReserved` itself. `handleInventoryReserved` and other event handlers load by order ID but do not verify tenant ID against the stored order. Treat the status diagram as actual assignments plus intended business meaning, not a rigorously enforced state machine.

## Compensation actually present

The concrete compensating action is stock release:

1. Order emits `order.cancelled` with `orderId`, `reason`, `tenantId`.
2. Inventory consumes it and calls `releaseStock`.
3. Inventory adds each reservation quantity back to available stock, decrements reserved quantity and marks each reservation `RELEASED`.
4. It publishes `inventory.released`.

Evidence: `OrderService.handleInventoryFailed` and `cancelOrder` (`order-service/.../service/impl/OrderService.java:161–180`, `209–223`); Inventory `OrderEventConsumer` and `releaseStock` (`inventory-service/.../messaging/OrderEventConsumer.java:53–56`, `.../service/impl/InventoryServiceImpl.java:92–116`).

There is no `payment.failed` listener branch in Order and no compensation that cancels/refunds an invoice. Also, Inventory consumes `order.approved` and calls `commitStock` immediately, before payment (`OrderEventConsumer.java:57–61`), despite its comment saying “and paid.” If a later payment failure were added, the stock would already be marked COMPLETED and the current release logic would still try to release it unless the state contract were changed.

## Failure scenarios

| Scenario | Current code effect / inconsistency risk | Design direction to discuss |
|---|---|---|
| Inventory has insufficient stock | `reserveStock` throws after constructing `inventory.reserve_failed`; same transaction rollback removes the failure outbox row and rolls back earlier item reservations. Inventory listener catches exception and returns. Order can remain PENDING_APPROVAL. | Commit a failure result rather than throwing after recording it, or use a separate transaction/outbox strategy; define consumer retry/DLQ semantics. |
| Inventory service down | Kafka record waits for consumer availability; Order status remains PENDING_APPROVAL. No Saga timeout/reconciliation scanner is shown. | Add a persisted deadline, retry policy, alerting and a safe timeout/compensation transition. |
| Payment service down | `order.approved` remains in Kafka until a consumer recovers if record is retried; Order stays APPROVED. No Saga timeout/dead-letter/recovery UI is shown. | Durable retries, DLQ with operator replay, timeout handling; don't blindly cancel after an ambiguous payment result. |
| Kafka down | APIs that write outbox can still commit local changes if database is healthy; publishers block/fail and retry. In Order/Inventory/Payment the scheduler is not enabled, so their outboxes do not publish at all. | Enable poller, monitor pending age and FAILED count, bound waits and use operator recovery. |
| Message delivered twice | Intended inbox annotation; however aspect registration, parameter SpEL and table names are inconsistent. Unique invoice `(tenant_id, order_id)` and stock reservation `(order_id, product_id)` provide some last-line constraints but can turn duplicates into errors. | Use an actual unique inbox key in same local transaction as business update; listener must surface failed work for retry. |
| Consumer succeeds then dies before offset commit | If local DB commit completed but offset did not, Kafka can redeliver. A working idempotent inbox should make repeat a no-op; current Java inbox path is unverified. | At-least-once + durable idempotency; make side effects transactionally coupled or replay-safe. |
| Orchestrator restarts | Order status/history are durable in DB, but there is no scan for stuck orders or persisted step cursor beyond status. | Startup/reconciliation job should find old PENDING_APPROVAL/APPROVED orders and consult event/payment/inventory state safely. |
| Compensation fails | No retry table/compensation state or DLQ is implemented for `inventory.released`; if consumer failure is swallowed, stock and order status can disagree. | Track compensation attempts as first-class state; retry idempotently and alert/manual-repair terminal cases. |
| Two clients submit same order concurrently | Both can observe DRAFT and write pending state/event; no version column or request idempotency key is evident. | Add optimistic version/conditional state update plus idempotency key and unique event/transition constraints. |
| Events arrive out of order | Handlers ignore events if current status is not the expected state, but there is no retry/reconciliation once ignored. Publisher key is event ID, not order ID; current topic has one partition, but expanding partitions would not preserve same-order grouping. | Key by aggregate/order ID and make transitions version-aware; retain late events for reconciliation. |

## Exactly-once and eventual consistency answer

Do not claim exactly-once. The publisher waits for Kafka acknowledgement and then marks the DB row PUBLISHED. A crash after Kafka accepts the event but before the DB status commits causes the same event to be published again. The realistic delivery model is **at-least-once** if the poller is enabled, combined with a durable idempotent consumer. In this checkout, the consumer deduplication layer is not verified as active and has concrete mismatches.

Eventual consistency would mean every participant eventually processes/reconciles an event and the order reaches a terminal state. Kafka plus an Outbox is a mechanism toward that goal; the current source lacks fully wired pollers, observable stuck-Saga recovery and a complete compensation path, so it does not prove the guarantee.

## Interview questions to practice

### “Why Saga instead of 2PC?”

**Short:** “Each service owns its database, so a single ACID transaction would cross service boundaries. Saga uses local transactions and compensations, which avoids holding distributed locks but accepts eventual consistency. In this code, Order coordinates status changes via Kafka.”

**Deep:** “Order, Inventory and Payment each write their own state. A distributed prepare/commit protocol would require participants and a coordinator to remain available together and would block resources during uncertainty. The repository instead persists local state and sends events. The benefit is loose runtime coupling and local database transactions; the cost is duplicate delivery, stuck workflows and compensation complexity. The code is only a partial Saga: Order is the lightweight coordinator, Inventory releases stock on cancellation, but the failure result can roll back and there is no payment-failure compensation or stuck-Saga recovery job.”

**Evidence:** `OrderService`, Inventory `reserveStock/releaseStock`, Payment `createInvoice/processPayment` cited above. **Follow-up:** “What if the payment provider succeeded but its response was lost?” **Avoid:** claiming automatic rollback or exactly-once.

### “Why orchestration instead of choreography?”

**Short:** “Order owns the workflow decision: it consumes inventory outcomes and emits `order.approved` or `order.cancelled`. That central decision point is orchestration-style, though there is no workflow engine.”

**Deep:** “Pure choreography would let each participant react to all domain events without one service owning progression. Here Order has explicit callback methods and state transitions, then publishes the next event to Payment. That keeps the decision in one business boundary and makes the path easier to narrate, but concentrates coordination and recovery responsibility in Order. There is no Saga-specific persisted state beyond order status/history, and Kafka participant listeners still create event-driven/choreographic characteristics.”

**Evidence:** `OrderService.handleInventoryReserved/Failed`, `InventoryEventConsumer`, `OrderApprovedConsumer`. **Follow-up:** “How would you add timeouts and operator replay?” **Avoid:** claiming the code uses a third-party Saga orchestrator.

### “How do you recover an incomplete Saga?”

**Short:** “The order row and status history are durable, but I do not see an automatic recovery scanner. I would identify stale pending states, inspect the participant outcome, then retry or compensate idempotently.”

**Deep:** “First distinguish an unconsumed message from an ambiguous external side effect. Use event IDs and an inbox for replay safety, expose pending outbox age and consumer lag, and persist deadlines/attempts. A reconciliation worker can scan stale PENDING_APPROVAL or APPROVED orders, query authoritative participant state or replay a command, and record a recovery decision. If payment outcome is uncertain, do not blindly refund or release stock; reconcile with the payment provider. None of that recovery machinery is present in this checkout.”

**Evidence:** no saga table/scanner in Order; outbox entities and status history only. **Follow-up:** “How do you avoid double capture?” **Avoid:** saying restart automatically resumes from a Saga engine.
