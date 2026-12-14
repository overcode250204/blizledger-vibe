# 05 — Transactional Outbox

## What the code implements

Business services call a local `OutboxHelper` inside their write transaction. It creates a `common.event.EventEnvelope`, serializes JSON, and persists a service-local `OutboxEvent` row. A scheduled `OutboxPublisher` queries pending rows, sends to Kafka, waits for broker acknowledgement, then marks the row PUBLISHED. On send exception it increments retry count and marks FAILED at five attempts.

Representative evidence: `order-service/.../outbox/OutboxHelper.java:32–74`; `.../OutboxPublisher.java:44–76`; `.../outbox/OutboxEvent.java:34–84`; Order `submitOrder` is transactional at `OrderService.java:105–133`.

All services have local copies of Outbox helper/entity/repository/publisher; the common module defines `EventEnvelope` and cross-cutting helpers but does not contain one shared publisher implementation in the checked-in source.

## Dual-write problem and guarantee boundary

If code does `DB commit` then `Kafka send`, a crash between them leaves committed business data without a message. If it sends Kafka first and DB commit fails, consumers act on business state that never committed. The Outbox avoids that first gap by committing business row and outbox row in one local DB transaction, then publishing asynchronously.

It does **not** make Kafka and PostgreSQL one atomic transaction. The unavoidable duplicate window is:

```mermaid
sequenceDiagram
    participant DB as Service DB
    participant P as Outbox Publisher
    participant K as Kafka
    P->>K: send event
    K-->>P: broker ack
    Note over P: process crashes here
    P->>DB: mark outbox row PUBLISHED (never happens)
    P->>K: later retry sends duplicate
```

Therefore the honest guarantee is at-least-once **when the publisher is running and retries are available**, not exactly-once. A consumer must be idempotent.

## Schema and fields

Java `OutboxEvent` maps `id`, `event_id`, `event_type`, `topic`, `payload`, `status`, `retry_count`, `created_at`, `published_at`. Migrations create `outbox_event` in Identity/Catalog/Inventory/Payment and `outbox_events` in Order. The Order JPA entity maps singular `outbox_event`, so Order migration and entity disagree. Its `ddl-auto:update` may create the singular entity table in addition to Flyway's plural table.

Catalog/Inventory/Payment/Identity migration table names match the local JPA entity's `outbox_event`. The migration creates a unique `event_id` and an index on `(status, created_at)`. The repository `findPending` orders by creation time and limits to 100 (`OutboxEventRepository.java` in each module; query uses `status='PENDING'`).

## Flow and exact transaction boundary

```text
OrderService.submitOrder (@Transactional)
  -> update Order status + history
  -> OutboxHelper.saveEvent (REQUIRED transaction)
      -> EventEnvelope.of(eventType, source, traceId, tenantId, data)
      -> JSON serialize
      -> OutboxEventRepository.save(PENDING)
  -> local DB commit

OutboxPublisher.publishEvents (@Scheduled, @Transactional)
  -> findPending()
  -> KafkaTemplate.send(topic, eventId, payload).get()
  -> set PUBLISHED + publishedAt, save
```

The outbox helper is a separate Spring bean, so normal proxy invocation can join the existing transaction with REQUIRED propagation. The publisher keeps the DB transaction open while synchronously waiting on Kafka for each row; that can hold connections/locks longer than necessary.

## Publisher availability and retry behavior

`@Scheduled(fixedDelay=...)` is declared in all local publisher copies, but `@EnableScheduling` is only present on `CatalogServiceApplication` and `IdentityServiceApplication`. Order, Inventory and Payment application classes have no scheduling enablement. Their outbox polling is therefore not activated by the checked-in app configuration. This is a direct code/config gap, not a theory.

When active, publisher behavior is:

- Sends one event at a time and blocks on `.get()` for an acknowledgement.
- Uses `eventId` as Kafka key, not an aggregate/order ID.
- On success updates PUBLISHED and timestamp.
- On failure increments retry count; after 5 attempts sets FAILED. Before that it remains PENDING and is picked up on a later poll.
- Does not route exhausted events to `dead-letter.events`, despite that topic being created in Compose.
- Has no cleanup/purge job or admin requeue endpoint found.
- Has no row claim/lock. Multiple service replicas can read the same PENDING rows and publish duplicates.

## Failure matrix

| Failure point | Result from code | Classification / follow-up |
|---|---|---|
| Business DB commit succeeds, app crashes before poll | Business row and PENDING outbox row commit together; later poll can publish if scheduler enabled | Outbox's principal recovery benefit |
| DB transaction fails | Business and outbox row roll back together if helper joined transaction | No event should be published from this local transaction |
| Kafka unavailable/send fails | Catch increments retry; record remains pending until max attempts, then FAILED | Current services have no automated/manual repair path in repo |
| Kafka accepts event but ack is lost | Publisher treats send as failed and retries; duplicate possible | At-least-once, downstream idempotency required |
| Kafka ack arrives, app crashes before status update/DB commit | Row remains PENDING and is sent again | Duplicate possible; no exactly-once |
| Two publishers select same pending row | Both can send because query does not claim/lock rows | Duplicate publication risk when scaled to multiple instances |
| Consumer repeats an event | Intended inbox annotation/aspect | In-repo aspect activation uncertain; expression and table names mismatch; see below |
| Retry attempt reaches 5 | Row becomes FAILED and no more automatic attempts | Requires alert, inspection and explicit requeue process (not present) |

## Inbox/idempotency caveats

`common.aspect.IdempotentInboxAspect.enforceIdempotency` does a `SELECT COUNT(*)`, runs the listener method, then inserts an inbox row in the same transaction. Its comments describe the right intent, but the current source has several problems:

1. Each Java listener's parameter is `String message`, yet annotations use `eventIdSpel = "#payload.eventId()"`. The aspect builds SpEL variables from actual method parameter names; there is no `payload` parameter, and the value is a serialized string before the listener parses JSON.
2. Aspect lives in `com.overcode250204.common`, outside each app's default component-scan root. No explicit import/configuration for `IdempotentInboxAspect` was found. It may be supplied by an external `bizledger-common` artifact, but that artifact is not in this repository.
3. Aspect SQL selects/inserts `inbox_events`. Catalog, Inventory and Payment migrations define singular `inbox_event`; Order uses plural `inbox_events`; Audit has no PostgreSQL inbox schema and does not include JPA starter directly.
4. Java listener methods catch and log all parse/business exceptions, then return normally. If the aspect were active, it could mark a failed event as processed after the catch; the broker listener would also see a normal return.
5. `SELECT COUNT` followed by business action then INSERT is not a safe concurrent claim. A unique constraint can force one transaction to roll back, but only if all effects are local and transactionally coupled.

The .NET consumer implements a separate Mongo inbox. It inserts the inbox row before inserting the notification and does those as separate writes. Crash after inbox insert but before notification insert means redelivery sees “already processed” and skips the missing notification. This is another reason not to claim end-to-end exactly-once.

## Delivery semantics, stated precisely

- **At-most-once:** a message is not retried after a processing attempt; loss is possible.
- **At-least-once:** failed/ambiguous delivery may be retried; duplicates are possible.
- **Exactly-once:** effects are observed once across producer, broker, DB and consumer. Requires a broader atomic/transactional design and idempotent effects; the Outbox alone does not prove this.
- **Idempotent consumer:** applying the same event ID more than once has the same durable result as one application. The intended common inbox is one approach, but this checkout's wiring is not verified.

## Interview answer: “Why Outbox?”

**Short:** “A local business write and Kafka publish are two independent writes. We store the event in the service's outbox in the same DB transaction, then a poller sends it. That closes the commit-then-crash message-loss gap, but the publish/mark-published gap can still duplicate, so consumers need idempotency.”

**Deep:** “The service DB is the source of truth for its aggregate. The transaction changes business state and persists an event envelope/outbox row atomically. A background publisher later sends it and marks the row. This avoids a distributed DB/Kafka transaction and lets a restart resume pending rows. It trades immediate delivery for polling delay and operational state. A broker acknowledgement followed by process/database failure can leave the row pending after Kafka has accepted the event, so delivery is at-least-once, not exactly-once. We need an inbox/unique event ID, retries, failed-row alerting, and a multi-instance claim strategy. In this repository the poller is not enabled in three core services and the shared inbox advice has parameter/table mismatches, so I would call it a partial implementation.”

**Evidence:** local `OutboxHelper`, `OutboxPublisher`, service migration and `@Scheduled` enablement. **Follow-up:** “How do you prevent two pollers from publishing the same row?” **Avoid:** “Outbox guarantees exactly once.”
