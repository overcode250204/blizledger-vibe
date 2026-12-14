# 06 — Kafka and event-driven architecture

## Event envelope

Java producers use `common.event.EventEnvelope`: `eventId`, `eventType`, `eventVersion`, `occurredAt`, `source`, `traceId`, `tenantId`, and `data` (`Map<String,Object>`). `EventEnvelope.of(...)` creates a UUID, version 1 and current timestamp (`common/src/main/java/com/overcode250204/common/event/EventEnvelope.java:26–53`). Producers serialize the envelope as JSON string. The .NET side mirrors the names with `JsonPropertyName` and parses `data` as `JsonElement` (`notification-service/.../Messaging/EventEnvelope.cs:5–30`).

There is no schema registry, compatibility checker or event version migration found. `eventVersion` exists but producers always set 1. That is an envelope contract, not proof of managed schema evolution.

## Topics and consumers found

| Topic | Producer paths in source | Consumers in source |
|---|---|---|
| `identity.events` | Identity tenant registration (`tenant.created`, `user.created`) | Audit |
| `catalog.events` | Catalog product/category create/deactivate/activate | Audit |
| `order.events` | Order submit/approve/cancel | Inventory, Payment, Audit, .NET Notification |
| `inventory.events` | Inventory reserve/reserve_failed/released | Order, Audit, .NET Notification |
| `payment.events` | Payment `invoice.created`, `payment.succeeded` | Order, Audit, .NET Notification |
| `audit.events` | Topic created by Compose; no Java producer/consumer for it found | None found |
| `notification.events` | Topic created by Compose; no producer found | .NET does not subscribe to it |
| `reporting.events` | Topic created by Compose; no reporting service found | None found |
| `dead-letter.events` | Topic created by Compose; publisher does not route failures here | None found |

Java listener groups: Order uses `order-group` for inventory/payment; Inventory uses `inventory-group`; Payment uses `payment-group`; Audit uses `audit-aggregator-group`. .NET uses `notification-group` and only subscribes to order/inventory/payment. Exact annotations: `@KafkaListener` in the consumer classes listed in [14_SOURCE_CODE_EVIDENCE.md](14_SOURCE_CODE_EVIDENCE.md).

## Concrete event trace: order approval request

1. `OrderService.submitOrder` persists `PENDING_APPROVAL`, history and `order.approval_requested` envelope in Order outbox.
2. Order publisher should send the JSON to `order.events` with `eventId` as Kafka key.
3. Inventory `OrderEventConsumer.consumeOrderEvents` parses `EventEnvelope` and switches on `eventType`.
4. For `order.approval_requested`, it parses `orderId`, item list and tenant ID, then calls `reserveStock`.
5. On success, Inventory writes an `inventory.reserved` outbox row; Order consumes it, marks APPROVED and writes `order.approved` for Payment.
6. Audit consumes the original and resulting events; .NET Notification also consumes order/inventory/payment topics and maps only certain event types to persisted notifications.

Every handler exists, but the Java OutboxPublisher in Order/Inventory/Payment is not activated by `@EnableScheduling` in those application classes. The configured pipeline is therefore an intended sequence, not a verified running flow.

## Producer behavior and Kafka configuration

- `OutboxPublisher` calls `KafkaTemplate.send(topic, eventId, payload).get()`: waits for a broker acknowledgement and uses unique event ID as key. This is synchronous on the scheduler thread and inside a DB transaction.
- Compose uses Apache Kafka 3.7.2 KRaft mode; `KAFKA_PROCESS_ROLES=broker,controller`, one node, auto-topic creation disabled.
- `kafka-topic-init` creates the listed topics with one partition and replication factor 1. There is no redundancy/failover in this local topology, and each topic allows at most one active consumer per group to process in parallel at a time.
- Host apps are configured against `localhost:29092` or `localhost:9092` in different Config Server YAMLs, while the broker exposes an environment-selected host port and advertises `localhost:${KAFKA_EXTERNAL_PORT}`. Docker-internal apps would use `bizledger-kafka:19092`; those service containers are commented out.
- No explicit Java producer idempotence/transaction configuration was found. The outbox publisher itself is not configured as a Kafka transactional producer.

## Consumer behavior

Java consumers receive a raw String, then parse JSON into `EventEnvelope`. They use `@IdempotentInbox(eventIdSpel="#payload.eventId()")`, but listener method argument is `String message`; the shared aspect expects a `payload` variable before parsing. The aspect is also not shown as a scanned bean and queries a plural table name that does not match several migrations. Do not say Java consumers are definitely idempotent.

Order, Inventory, Payment and Audit listeners catch broad exceptions and only log. For Kafka, a listener that returns normally after swallowing an error may be treated as successfully handled depending on container acknowledgement configuration. The Java config sets `auto-offset-reset: earliest`, but no explicit manual acknowledgement mode, backoff policy, `DefaultErrorHandler`, retry topic or DLT routing was found. The exact offset commit point is consequently framework-default behavior, not a custom guarantee in this code.

The .NET worker sets `EnableAutoCommit=false`, calls `ProcessEnvelopeWithDeduplicationAsync`, then `consumer.Commit(result)`. On an exception it logs and waits two seconds without committing that record, but continues its consume loop. It has no dead-letter publisher or bounded retry count. Mongo inbox insertion and notification insertion are separate writes.

## Ordering, partitioning, idempotency and backpressure

- Current local topics use one partition; Kafka therefore has one partition order per topic in the Compose setup. This serializes all aggregates on each topic and limits parallel consumption.
- Publisher key is `eventId`; when a topic is expanded to multiple partitions, events from the same order may hash to different partitions. Use an aggregate key (typically `orderId`) to preserve per-order order.
- `eventId` uniqueness in outbox and intended inbox supports duplicate detection, but no exactly-once boundary spans DB and Kafka.
- No schema registry or explicit event compatibility policy exists. Unknown event types are ignored by several switch statements; this can silently discard a future event type.
- Java handlers are synchronous; .NET consumes serially in one hosted worker. No consumer concurrency, pause/resume, lag-triggered throttling or explicit backpressure controls were found.
- A DLQ topic exists only as infrastructure. Producers do not route failed messages there and no consumer reads it.

## Kafka vs REST/gRPC in this project

Use request/response for data needed before returning, such as Order's product details/price lookup (implemented as a blocking gRPC call). Use events when a participant can update independently after a local commit, such as Inventory reservation outcome and Payment success. Kafka decouples service availability and makes replay possible, but introduces eventual consistency, duplicate delivery and event-contract ownership. The repository does not show a measured decision record; say this is an architectural interpretation of the current code.

## Interview answer: “How do you handle duplicate or failed events?”

**Short:** “The intended design is at-least-once with an inbox keyed by event ID. The publisher can duplicate after broker ack if the DB status update is lost, so consumers must be idempotent. In this checkout, the shared Java inbox advice has wiring/parameter/table mismatches, and the .NET inbox writes separately from the notification, so I would not claim exactly-once.”

**Deep:** “An event envelope carries event ID/type/version, tenant, source and trace ID. Outbox publisher uses event ID as key and waits for acknowledgement. If an ack is ambiguous, it retries; the consumer should record the event ID and business effect in one local transaction. A duplicate then becomes a no-op. Invalid messages need bounded retries and DLT/operator replay; neither Java nor .NET has a complete DLT flow. I would also key by aggregate ID for ordering, define schema compatibility policy, alert on lag/pending age, and make poison-message handling explicit.”

**Evidence:** EventEnvelope, OutboxPublisher, Java listeners and .NET `KafkaConsumerService`. **Follow-up:** “What if DB commits but offset commit fails?” **Avoid:** claiming Kafka producer idempotence makes consumer-side DB writes exactly once.
