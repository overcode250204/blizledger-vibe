# Recovery and external provider boundaries

Updated: 2026-11-13 (Asia/Saigon)

## Kafka consumer recovery

Order, Inventory and Payment use the shared `KafkaRecoveryAutoConfiguration` when `bizledger.messaging.recovery.enabled=true` (enabled in the service configurations). Listener failures receive four retries after the original attempt, with exponential delays starting at 1 second and capped at 30 seconds. Failed records are published to a service-specific dead-letter topic. KafkaAdmin creates those topics with three partitions, replication factor one for the local single-broker stack, and a configurable 30-day retention (`retention-ms`). Production values must match the broker's partition and replication policy.

DLT topics are:

- `bizledger.order-service.dlt.inventory.events`
- `bizledger.order-service.dlt.payment.events`
- `bizledger.inventory-service.dlt.order.events`
- `bizledger.payment-service.dlt.order.events`

Replay is available through the authenticated Gateway route for each service:

```text
POST /{order-service|inventory-service|payment-service}/api/v1/messaging/dead-letters/{sourceTopic}/{partition}/{offset}/replay
GET  /{order-service|inventory-service|payment-service}/api/v1/messaging/dead-letters/history?limit=50
```

Only Owner/Admin identities with `messaging:replay` can use these routes. The service reads one DLT record, validates the event envelope and exact signed tenant, then republishes the original key and payload to the configured source topic. Replay attempts and broker offsets are recorded in `dead_letter_replay_audit`; `UNKNOWN` means the send timed out and the broker result could not be confirmed. Inbox deduplication makes repeated publication of the same event idempotent at the consumer boundary; Kafka delivery is still at-least-once.

The replay endpoint intentionally cannot re-drive malformed payloads or records without a valid tenant envelope. Those records require restricted broker-operator inspection and correction. Keep DLT ACLs and retention controls aligned with the sensitivity of the source event payloads. Migrations must be applied before starting the three services with recovery enabled.

Outbox recovery is separate: `GET /api/v1/outbox/failed` and `POST /api/v1/outbox/{eventId}/replay` expose tenant-scoped, permission-protected replay of producer events.

## Payment, FX and bank-feed providers

`PaymentGateway`, `FxRateProvider` and `BankFeedProvider` are integration ports. The default payment and FX implementations fail closed with HTTP 503 when no provider is supplied. The bank-feed API returns `NOT_CONFIGURED`/503 until a provider adapter is supplied. No payment approval, market rate or bank transaction is synthesized by a production backend path.

The FX port returns normalized quotes with base currency, source and provider timestamp. `fx_rate` remains a persistence schema, not a source of live data. Static FX sample values remain available only when the frontend's explicit mock mode is selected and are labeled `Mock sample`.

The Billing page selects successful tenant payment transactions and requests full-amount refunds, matching the current backend refund contract. It reports the provider reference returned by the backend; it does not claim to create a double-entry ledger row.

Production provider work remains blocked until the provider is selected and its documented authentication, signatures, idempotency, timestamp/replay and refund contracts are supplied. No endpoint or signature scheme has been guessed.
