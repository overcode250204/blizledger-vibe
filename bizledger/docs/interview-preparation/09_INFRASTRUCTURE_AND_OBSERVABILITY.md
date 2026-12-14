# 09 — Infrastructure and observability

## What Compose actually starts

Active `infra/docker-compose.yml` services:

- PostgreSQL 15 with named volume and init script creating logical DBs.
- MongoDB 6 with root user/password configured from environment.
- Redis 7.2 Alpine with append-only persistence.
- Kafka 3.7.2 in single-node KRaft mode, Kafka UI, and one-shot topic initializer.
- Zipkin 3, Prometheus 2.51, Grafana 10.4, Elasticsearch/Kibana 8.13.4.

Java/.NET application stanzas—including Registry, Config Server, Gateway and all business services—are commented out later in the same Compose file. Their Dockerfiles exist separately. Compose requires environment variables such as `POSTGRES_USER`, `POSTGRES_PASSWORD`, `POSTGRES_PORT`, `MONGODB_USERNAME`, `MONGODB_PASSWORD`, `REDIS_PORT`, and `KAFKA_EXTERNAL_PORT`; no tracked `.env` file was found.

The README's startup commands use misspelled `serivces/...` paths; actual module folders are top-level. It also references a CI workflow that is not tracked.

## Docker networking/config inconsistencies

- Compose advertises Kafka to other containers at `bizledger-kafka:19092` and host apps at `localhost:${KAFKA_EXTERNAL_PORT}`. Java service config YAMLs mix `localhost:29092` and `localhost:9092`; the active Docker-profile overrides for Inventory/Audit use `bizledger-kafka:19092`, but those service containers are not active in Compose.
- MongoDB Compose creates a root account. Audit's Docker profile URI `mongodb://bizledger-mongodb:27017/audit_db` omits that account; native Audit config includes credentials. A container using the Docker URI may fail auth.
- Notification `Program.cs` requires `ConnectionStrings:MongoConnection`; the commented Notification Compose block sets a PostgreSQL `DefaultConnection` and no Mongo connection. It also points to PostgreSQL though the service uses Mongo.
- Notification Dockerfile exposes 8080/8081 and ASP.NET launch settings use localhost:5260 in local development. README says port 8091; Compose app stanza (commented) maps 5268.
- Gateway Config Server route points to `lb://notification-service`; the .NET project has no Eureka client registration.
- Compose has a fixed local Elasticsearch password and Grafana `admin/admin`. Treat these as development settings, not production secret management.

## Metrics and scraping

`infra/prometheus.yml` scrapes `/actuator/prometheus` at `host.docker.internal:8080` through `8086`. This assumes Spring apps run on the host while Prometheus runs in Docker. App containers are not started by the checked-in Compose file.

The Prometheus registry and Actuator dependencies are uneven:

- Gateway, Catalog, Order, Payment, Audit include Actuator/Prometheus dependencies in their POMs.
- Identity includes Actuator but no Prometheus registry dependency was found.
- Inventory's POM has no Actuator/Prometheus dependencies in the search performed.
- Config Server, Eureka and Notification are not Prometheus scrape targets in `prometheus.yml`.

Thus the scrape config is present, but not every listed endpoint is proven to exist. There is no Kafka exporter, consumer lag alert or DB pool dashboard configuration in the repository. Grafana has a volume but no datasource/dashboard provisioning files were found.

## Logs and traces

- Java services include per-module `logback-spring.xml` with JSON encoder configuration and MDC keys such as `traceId`, `spanId`, `userId`, `tenantId`.
- Gateway `LoggingFilter` accepts or generates `X-Trace-Id`, returns it to client and adds it downstream. Common `RequestLoggingFilter` copies trace/user/tenant headers into MDC.
- Event envelope carries `traceId`; some consumers set MDC from the envelope; OutboxHelper reads trace ID from MDC when no explicit value is passed. Inventory passes it explicitly from the event.
- Shared config sets tracing sample probability to 1.0 and Zipkin endpoint to `http://localhost:9411/api/v2/spans`.
- Brave/Micrometer tracing bridge dependencies exist in Gateway, Catalog, Order, Payment and Audit; Identity and Inventory do not show those dependencies. A trace config alone does not create propagation libraries.
- Gateway filter sets MDC in reactive code but uses ordinary `MDC.put/remove` around a Reactor chain; no explicit Reactor context propagation bridge is configured in that method. Treat correlation behavior as partial.
- Audit consumer does not set MDC trace context from the event before logging/persistence. Audit documents do retain `traceId` for searching.

Log vs trace: a log is a timestamped record emitted by one process; a distributed trace groups spans across instrumented calls. An `X-Trace-Id` header and event envelope field provide correlation metadata, but the source does not prove every HTTP/Kafka hop produces a connected Zipkin span.

## Detecting the production questions from available config

| Question | Evidence available | Missing operational signal |
|---|---|---|
| Which service is slow? | Actuator metrics and some Micrometer tracing dependencies; static Prometheus scrape targets | No dashboards/alerts, not all services expose scrape endpoint |
| Where did an order Saga stall? | Order history/status and event logs; outbox rows contain status/retry | No age/lag alert, no Saga monitor or reconciliation job |
| Is Kafka lag growing? | Kafka UI container exists | No exporter/alert/consumer lag metrics configuration |
| Is the connection pool exhausted? | Hikari settings in Config Server YAML include size/timeouts for Postgres services | No pool alert/dashboard; config is not a measured capacity choice |
| Did a consumer fail? | Logs in Java/.NET; some catch and log exceptions | No DLT routing or structured retry metrics; caught exceptions can be acknowledged |
| Is Elasticsearch unavailable? | Catalog logs sync failure; Audit indexing logs warning | No service health dashboard/alert rule found |

## Deployment/security posture

The Compose topology is a local development scaffold, not a production deployment: single-node Kafka, one PostgreSQL container, one Mongo container, fixed development credentials, no TLS/SASL for Kafka, no orchestration manifests, no autoscaling/rolling deployment config, no health checks for every service, and no CI workflow. README's AWS free-tier table is a proposal only; no Terraform/CloudFormation/Kubernetes files were found.

## Interview answer: “How do you trace an order across services?”

**Short:** “Gateway creates/forwards `X-Trace-Id`, common request logging puts it in MDC, and the event envelope includes trace ID so consumers can restore context. Zipkin dependencies/config are present in several services. I would call coverage partial because not every service has tracing dependencies and no code proves a connected span across every Kafka hop.”

**Deep:** “At the HTTP edge, LoggingFilter generates a trace header and returns it to the caller. Downstream servlet filters place trace/user/tenant values into MDC; outbox envelopes copy traceId; Inventory/Order/Payment listeners set MDC while processing. Micrometer/Brave/Zipkin dependencies and endpoint config exist for part of the fleet, and Zipkin runs in Compose. However, custom MDC correlation is not the same as a complete distributed trace. Identity/Inventory lack the tracing bridge in their POMs, reactive MDC propagation is not explicitly wired in Gateway, and the Java consumer errors are swallowed. I would verify context propagation and add lag, outbox-age and failure metrics before claiming operational tracing coverage.”

**Evidence:** Gateway `LoggingFilter`, common request filter, EventEnvelope, OutboxHelper, service POMs, Config Server defaults and Compose. **Follow-up:** “How do you debug a duplicate payment?” **Avoid:** promising a complete trace because Zipkin is present.
