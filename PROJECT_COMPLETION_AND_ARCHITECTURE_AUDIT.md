# PROJECT COMPLETION & ARCHITECTURE AUDIT

Current implementation and build status are maintained in [`bizledger/PROJECT_COMPLETION_AND_ARCHITECTURE_AUDIT.md`](bizledger/PROJECT_COMPLETION_AND_ARCHITECTURE_AUDIT.md) and [`bizledger/IMPLEMENTATION_PROGRESS.md`](bizledger/IMPLEMENTATION_PROGRESS.md). The root copy is a historical audit snapshot; use those current sections for status after the 2026-11-13 implementation updates.

> Cập nhật implementation ngày 2026-11-13. Phần “Implementation update — current status” dưới đây supersedes nhận định thời điểm audit ban đầu. Các section đánh dấu baseline snapshot được giữ làm bằng chứng lịch sử; xem `IMPLEMENTATION_PROGRESS.md` để biết trạng thái hiện tại.

> Các bảng/nhận định audit gốc ở §§3–14 là baseline snapshot trước các implementation delta được ghi ở đầu báo cáo; khi có khác biệt, dùng phần current status và `IMPLEMENTATION_PROGRESS.md` làm trạng thái hiện hành.

## Implementation update — current status

**Verdict: chưa hoàn thành; chưa demo-ready end-to-end; chưa production-ready.**

### Status update (2026-11-13)

### Current session delta (2026-11-13; implementation and build only)

- Compliance queries now derive tenant scope from the authenticated service identity and push it into repository/database queries. Export and erasure report partial processing until cross-service records and legally retained financial data are handled.
- API key management/authentication now uses random 256-bit keys, one-time reveal, HMAC-SHA-256 at rest with configured pepper, tenant/user owner binding, current-permission scopes, expiry/revocation and Gateway-to-Identity validation. Legacy raw keys are revoked and scrubbed by V11. Runtime and key provisioning remain unverified.
- Password login now enforces an expiring single-use MFA challenge, rate-limits attempts, encrypts TOTP secrets with AES-GCM and persists TOTP replay counters. Refresh sessions retain MFA assurance. Migration and browser runtime remain unverified.
- Order approval now supports configured amount bands and sequential role stages, distinct approvers, no creator self-approval for orders whose `created_by` is known, a row-locked transition, and persisted approval/status history. The checked-in default is one MANAGER-or-higher approval because concrete business thresholds were not provided.
- Order, Inventory and Payment outbox polling now delays retries with capped exponential backoff and stores terminal failure type/state. Order V2 renames the V1 plural inbox/outbox tables to match the entity/native-query names. Protected replay/DLT tools and live Kafka/PostgreSQL recovery remain unimplemented/unverified.
- Builds passed with tests skipped for common, Identity, Gateway, Order, Inventory, Payment, and the frontend. No test suite was run or created in this session. Computer-use visual review could not start because the native pipe was unavailable; no live app stack was started.
- Notification webhooks now have tenant-derived CRUD/disable/test/history routes, AES-GCM encrypted secrets with one-time reveal, HMAC-signed payloads, idempotent Mongo enqueue, capped retries and terminal dead-letter state. Outbound HTTPS requires public DNS addresses, each socket pins a freshly checked public IP, and redirects/proxies are disabled. The UI exposes the one-time secret and delivery history. Source is implemented, but current `dotnet build` is BLOCKED before compilation by SDK 8.0.424 versus target `net10.0` (NETSDK1045); Mongo/Kafka/network runtime remains NOT VERIFIED.
- Notification canonical Gateway routes now include unread count and Mongo-backed realtime snapshot. `recipientUserId` events are recipient-filtered in the service and delivered to a signed user-specific SignalR group; permission policies cover notification read/write and webhook read/manage, with Owner grants in Identity V13. Current Java producers do not yet populate a recipient, so those events remain tenant-wide.
- Dev/prod Compose require `BIZLEDGER_WEBHOOK_SECRET_ENCRYPTION_KEY` (Base64 32-byte independent key); no key value is present in the workspace. SDK 10 is also required to compile the Notification `net10.0` source.
- The immediate next task is to build this Notification source with .NET SDK 10, fix any compile errors, then verify encrypted secret persistence, delivery idempotency/retry and tenant isolation against Mongo/Kafka. No tests were run in this build-only session; other external/runtime blockers remain as listed below.

- The prior F-13 finding about browser access JWTs in `localStorage` is fixed in the current frontend source: access tokens remain in memory, page restore uses the HttpOnly refresh cookie, and mock mode stores only a non-secret session flag. Frontend tests pass 11/11; lint and production build pass. Real-browser behavior remains NOT VERIFIED.
- Earlier source findings that are now resolved include the missing Catalog gRPC server/shared proto and missing application-service Compose definitions: both are present in the current tree. Compose parsing/source presence do not verify gRPC or service startup; Docker runtime remains NOT VERIFIED.
- Current local verification for this JWT slice: common 21/21, Identity Maven tests 59/59, Gateway tests 8/8; Notification's .NET 10 tests are NOT VERIFIED because SDK 10 is unavailable. Frontend Vitest remains 11/11. No live browser-to-Gateway, PostgreSQL/Kafka/Redis stack or Docker runtime was exercised.
- First-party JWT signing now uses RS256 with a `kid`. The private PKCS#8 key is parsed only by Identity; Identity, Gateway and Notification use public-key rings. Java tests verify issuance, issuer/audience/expiry/required claims, unknown-kid rejection, unsupported-algorithm rejection, invalid signatures and rotation with previous keys. Notification source and tests were migrated to RS256, but its .NET 10 test suite is NOT VERIFIED in this environment because only SDK 8.0.424 is installed; it cannot target the existing net10.0 project. HS256 access tokens are rejected at cutover; existing refresh-token sessions can mint RS256 tokens.
- Gitleaks findings in repository history remain unclassified; no real credential rotation was verified. Strict baseline acceptance remains 0/45 (0%) because end-to-end application-stack evidence is absent.
- Payment subscriptions now persist with tenant-scoped list/create/cancel operations at `/api/v1/subscriptions`; the UI and Gateway use that canonical route and legacy `/api/v1/payments/subscriptions` routes remain compatible. H2 integration tests cover create/list isolation, validation and repeat-safe immediate or period-end cancellation. Recurring charge scheduling/proration, real provider integration and PostgreSQL behavior remain NOT VERIFIED.
- Compliance data erasure exposes canonical `POST /api/v1/compliance/data-erasure`, retains `/api/v1/compliance/erasure` as an alias, and the frontend calls the canonical route. Controller route tests pass for both mappings; cross-service anonymization is not implemented/verified by this route alignment.
- Tenant rate-limit status exposes canonical `GET /api/v1/rate-limits/{tenantId}` with a signed-tenant equality check, retains `/api/v1/rate-limit` as a compatibility route and is used by the frontend. Identity controller and UI tests cover the route. Its current token bucket remains process-local; distributed Redis enforcement is NOT VERIFIED.
- SSO exposes canonical provider-specific `GET /api/v1/auth/sso/{provider}/authorize` and `POST /api/v1/auth/sso/{provider}/callback`; old challenge/login paths remain compatible. Gateway and frontend use the canonical routes. Provider-path/body equality and existing state-cookie/PKCE checks are enforced. Compile/build pass; no new route unit test was added per the user's instruction, and live provider flow is NOT VERIFIED.
- Search uses canonical `GET /api/v1/search/analytics` and `POST /api/v1/search/reindex`; old Product paths remain compatible. Analytics persists tenant-scoped search events and returns top-ten seven-day query/search/result/zero-result aggregates. CTR is null until click events exist. Reindex synchronously reconciles tenant products against Elasticsearch and removes stale tenant documents. Catalog compile and UI build pass; no tests were created/modified/run for this slice. Durable job progress, large-tenant paging, retention and datastore runtime are NOT VERIFIED.
- Audit now streams tenant-scoped events as NDJSON at `GET /api/v1/audit-logs/export`, paged from Mongo in batches of 500 and protected by `audit:read`. Gateway routing and frontend authenticated download use the canonical endpoint. MockMvc covers the streamed body and tenant query; live Mongo/Gateway and high-volume behavior remain NOT VERIFIED.

Đã triển khai phần lớn biện pháp P0 trong source: OIDC fail-closed với JWKS/issuer/audience/expiry/nonce, authorization code + PKCE và backend token exchange; identity context ký HMAC giữa gateway và service; JWT gateway kiểm tra issuer/audience; SignalR xác thực JWT, lấy tenant từ claim và chuẩn hóa group; secret chuyển sang cấu hình môi trường và bỏ mật khẩu mặc định trong seeder/UI. JWKS cache miss với key ID mới refresh trước khi reject; forced refresh được giới hạn 15 giây/provider; identity có 14 OIDC validator tests. Common security filters không còn đăng ký hai lần. MockMvc security-chain tests trong Catalog, Inventory, Order, Audit, Payment và Reporting đều từ chối spoof không chữ ký (401) và tenant header xung đột (403); Payment còn xác minh signed identity hợp lệ trả 200. Notification có chín auth/hub unit tests cùng năm TestServer HTTP/SignalR integration tests, gồm WebSocket tenant A/B group isolation. Gitleaks 8.30.1 đã quét lịch sử local không shallow: 11 commit backend có 6 detection tiềm năng và 2 commit frontend có 3 detection; các detection chưa được phân loại là credential thật hay fixture và chưa xác minh đã thu hồi/xoay. Còn thiếu live SSO provider, fleet-wide/direct network isolation, .NET direct-call boundary, deployed Kestrel/Gateway/CORS và Kafka-to-Hub runtime, cùng xác nhận credential rotation.

Đã khôi phục gRPC contract/server giữa order và catalog, sửa dependency/build blocker cụ thể, bỏ compile dependency inventory → catalog, và triển khai TTL cho public stock reservation cùng job hết hạn, pessimistic lock, tenant scoping và replay guard cho order reservation. Lát cắt Saga mới cấu hình TTL cho reservation do Order tạo, ghi movement, phát expiry event, và lưu lỗi nghiệp vụ `inventory.reserve_failed` trong `REQUIRES_NEW` để sự kiện tồn tại khi transaction stock rollback; lỗi DB tạm thời được ném lại cho broker retry mà không phát failure event. Order approval yêu cầu permission cùng role MANAGER/DIRECTOR/OWNER; xử lý expiry/payment failure bằng cách hủy đơn unpaid và phát `order.cancelled`; Payment ghi nhận provider decline, hủy invoice pending và hoàn khoản đã capture khi có callback thành công muộn. Consumer routing được kiểm thử trực tiếp. Inventory 15, Order 14 và Payment 35 test đều pass, gồm H2 kiểm chứng outbox rollback, không oversell, capture/cancel race và subscription persistence. Amount-based approval thresholds, Kafka/PostgreSQL/E2E và idempotency của provider refund vẫn NOT VERIFIED nên acceptance PARTIAL.

Đã bổ sung lát cắt Identity: user/role tenant-scoped; login/register/SSO phát refresh token opaque 256-bit qua cookie HttpOnly/SameSite=Lax, DB chỉ lưu SHA-256, refresh xoay token dưới pessimistic lock và replay thu hồi toàn family. Access JWT mang `sid` là family ID; logout, refresh-token replay, user lock/update/erasure và role-permission update ghi revocation marker vào Redis. Gateway và Identity kiểm tra marker; Gateway trả 401 cho session đã thu hồi và 503 khi Redis không thể kiểm tra; Identity filter cũng fail closed với 503. Redis adapter chuyển lỗi read/write thành `AuthSessionRevocationUnavailableException`, được shared handler ánh xạ sang 503. Bằng chứng source: `identity-service/.../AuthSessionService.java:41-119`, `identity-service/.../RedisAuthSessionRevocationStore.java:20-37`, `identity-service/.../exception/AuthSessionRevocationUnavailableException.java:5-9`, `identity-service/.../filter/JwtAuthenticationFilter.java:49-83`, `common/.../GlobalExceptionHandler.java:76-84`, `api-gateway-service/.../AuthenticationFilter.java:120-177`; unit tests Identity 59 pass và Gateway 8 pass. UI tự refresh một lần trên 401 và khởi tạo lại phiên từ cookie. Logout vẫn PARTIAL vì luồng browser qua cùng Redis/PostgreSQL chưa được xác minh runtime; UI build pass.

Notification REST list/read/read-all hiện lấy tenant từ JWT claim tại `notification-service/notification-service/Controllers/NotificationController.cs:20-70`, trả typed DTO và cập nhật theo tenant tại `Services/impl/NotificationService.cs:16-38`; UI dùng đúng POST và chuyển DTO tại `bizledger-ui/src/lib/mockApi.ts:484-536`. `INotificationService` chỉ còn notification operations; webhook và metrics được tách interface/service. `notification-service.tests` có tổng 21 test pass, gồm năm HTTP pipeline tests và WebSocket tenant-group integration test tại `NotificationHttpPipelineTests.cs:31-113,115-141`: 401 không token, 403 thiếu tenant claim, chống `X-Tenant-Id` spoof, query token chỉ ở hub path, CORS chỉ echo origin cấu hình và broadcast tới tenant A nhưng không B. TestServer evidence chưa xác minh deployed Kestrel/Gateway, MongoDB runtime, Kafka-to-Hub delivery, browser behavior, delivery history hoặc webhook routes.

Payment invoice list/detail contract hiện có ở `payment-service/src/main/java/com/overcode250204/paymentservice/controller/InvoiceController.java:20-36`; payment create dùng provider port, khóa invoice, so amount chính xác, kiểm tra trạng thái và reference idempotency. Provider mặc định trả unavailable; sandbox adapter và `/api/v1/payments/mock-create` chỉ hoạt động khi `payment.sandbox.enabled=true`, mặc định false; bật sandbox yêu cầu HMAC secret tối thiểu 32 byte. Sandbox có `/webhook/mock-success` và `/webhook/mock-failure`; cả hai là HMAC simulation nội bộ, tenant-check, lock, duplicate suppression và outbox, chưa phải webhook provider thật. Provider decline lưu transaction FAILED, invoice PAYMENT_FAILED và `payment.failed` outbox trước khi exception 402 được trả; `PaymentDeclineTransactionIntegrationTest` xác nhận các thay đổi commit trên H2. Payment suite hiện 35 tests pass. Payment xử lý `order.cancelled` để hủy invoice pending hoặc refund khoản đã capture; callback success đến muộn được ghi nhận để chạy bù trừ. Subscription records được lưu trong bảng `subscription`, tenant-scoped qua `/api/v1/subscriptions`; H2 route tests cover create/list/cancel and tenant isolation. Refund chuyển trạng thái transaction/invoice chỉ sau provider authorization và ghi outbox, dùng reference ổn định nhưng provider idempotency chưa được xác minh. Provider thật, chữ ký do provider gửi, recurring billing scheduler/proration, reconciliation, PostgreSQL/Kafka runtime vẫn NOT VERIFIED.

Finding HIGH hiện hành: payment writes chưa có provider thật; default adapter fail-closed, nhưng endpoint sandbox sẽ mô phỏng authorization nếu cấu hình bật. UI ghi rõ đây là sandbox; production phải giữ sandbox disabled. Subscription persistence is implemented, but recurring billing is not scheduled and FX rates remain hard-coded; do not use the FX data or sandbox responses as production financial data.

Finding HIGH hiện hành về secret history: Gitleaks 8.30.1 `git --redact=100` báo 6 pattern trong lịch sử backend (`config-server/src/main/resources/config-repo/api-gateway-service.yml:77,200`, `config-server/src/main/resources/config-repo/identity-service-java.yml:32`, `identity-service/src/main/resources/application.yaml:18`, `api-gateway-service/src/main/resources/application.yaml:124`, `infra/docker-compose.yml:218`) và 3 trong frontend (`bizledger-ui/src/lib/mockApi.ts:346-348`). Working tree scan có thêm pattern ở test fixtures và Compose mock config (`bizledger/infra/docker-compose.yml:212`, frontend `src/lib/mockApi.ts:737-739`); report không in giá trị. Gitleaks phát hiện pattern, không chứng minh credential còn active. Credential inventory, account/provider rotation và remote history review vẫn NOT VERIFIED; không tuyên bố secret đã được xoay.

Catalog đã bổ sung các baseline contract còn thiếu: `PUT /api/v1/products/{id}`, `POST .../{id}/activate`, `POST .../{id}/deactivate`, `POST .../{id}/pricing-tiers` và `GET .../{id}/calculate-price` (giữ `/{id}/price` làm alias tương thích). Routes nằm tại `bizledger/catalog-service/.../ProductController.java:80-117,140-147`; service implementation tại `bizledger/catalog-service/.../ProductService.java:111-224,278-284`. Product update kiểm tra SKU trùng trong tenant, category thuộc tenant và còn active; tier kiểm tra product ownership, quantity dương và ngưỡng trùng; các thay đổi ghi outbox. Product pricing tier tự tạo ID/timestamp. Bảy `ProductServiceTest` tại `bizledger/catalog-service/src/test/java/com/overcode250204/catalogservice/service/ProductServiceTest.java:54-161` cover update, category tenant boundary, activate event, tier create/duplicate, invalid quantity and volume price selection. PostgreSQL/HTTP/Elasticsearch runtime chưa VERIFIED; index sync hiện vẫn best-effort.

SSO browser flow đã đổi sang authorization code + PKCE S256. Challenge endpoint trả public client ID, authorization URI và exact redirect URI từ backend config; verifier ở sessionStorage của tab, code/verifier gửi tới identity-service, token exchange dùng backend-only client secret, sau đó backend xác thực ID token với issuer/audience/JWKS/nonce. JWKS cache miss với kid mới refresh trước khi reject; forced refresh có cooldown 15 giây/provider để tránh khuếch đại request khi gặp kid/chữ ký không hợp lệ. 14 OIDC validator tests gồm key rotation sang kid mới, refresh throttling và required-claim rejection. `/api/v1/auth/sso/login` không còn nhận raw `id_token`. Identity suite hiện 59 test pass; live Google/Okta callback và provider configuration chưa VERIFIED.

Đã nối common inbox aspect bằng Spring Boot auto-configuration có điều kiện JPA; payload String/JSON được phân giải event ID, SpEL dùng `#p0`, table name được cấu hình theo schema service, và duplicate check + handler + insert chạy trong cùng transaction. Consumer lỗi được rethrow để giữ retry semantics; audit Mongo consumer dùng ID xác định từ `eventId`. Scheduling được bật cho inventory/order/payment. Đây mới là source/unit/context evidence, Kafka delivery/replay và PostgreSQL transaction behavior vẫn NOT VERIFIED.

Test profiles H2 cho Inventory, Order, Payment và Catalog cho phép chạy context/security checks không cần PostgreSQL; Catalog mock Elasticsearch repository vì Spring Data khởi tạo index khi tạo repository. Các assembled-chain negative identity tests hiện chạy cho sáu downstream Java services. Order gRPC dependency được đồng bộ với shared contract ở 1.65.1. Audit test dùng mock repository cho Mongo/Elasticsearch, nên không xác minh datastore integration. Notification có 21 .NET tests tổng cộng, gồm sáu TestServer HTTP/SignalR integration checks; external service runtime, MongoDB hoặc Kafka integration chưa chạy.

Deployment source đã được cập nhật: Java Dockerfiles dùng root build context, cài `common` trong builder stage, BuildKit Maven cache và runtime JRE non-root; Config Server/Eureka cũng tự build từ Maven source. `docker-compose.dev.yml` khai báo app services, healthchecks, dependency ordering và chỉ publish Gateway cùng loopback admin ports. `docker-compose.prod.yml` dùng image references bắt buộc, external network, secure cookie, disabled seeder/sandbox và read-only/non-root containers. Notification có `/healthz`; route Gateway hỗ trợ URI trực tiếp vì .NET service không đăng ký Eureka. `infra/DEPLOYMENT.md` và README mô tả lệnh mới. Cả dev/prod Compose config parse và 9 Java module package pass, nhưng Docker daemon không chạy nên image build, `up`, health status và flow runtime đều NOT VERIFIED.

Audit service hiện expose baseline list/detail `/api/v1/audit-logs` song song với `/api/v1/audits`; controller và `audit:read` authorization ở `bizledger/audit-service/src/main/java/com/overcode250204/auditservice/controller/AuditController.java:23,34-50,70-71`. `AuditQueryService.java:18-29` truy vấn list theo tenant và detail bằng cặp event ID + tenant; event không tồn tại/khác tenant trả typed 404. `GET /api/v1/audit-logs/export` streams tenant events as NDJSON using Mongo slices of 500. Full module suite hiện có 7 tests pass, bao gồm async stream/security coverage. Mongo/Gateway runtime, large-export behavior và Elasticsearch recovery vẫn NOT VERIFIED.

Inventory adjustment hiện có route baseline `POST /api/v1/inventory/{productId}/adjust` tại `bizledger/inventory-service/src/main/java/com/overcode250204/inventoryservice/controller/InventoryController.java:68-76`; route cũ `/adjust?productId=...` vẫn giữ. `bizledger-ui/src/lib/mockApi.ts` gọi path mới. Full Inventory suite hiện có 15 tests pass, gồm Saga TTL, failure outbox, retry classification, expiry, H2 concurrent no-oversell và assembled-chain security checks. PostgreSQL/network/restart runtime chưa VERIFIED.

Reporting Service is now present at bizledger/reporting-service. It consumes tenant-scoped order/payment events into its own Postgres read model; the dashboard groups settled revenue by currency and returns unavailable inventory/tracing metrics as null. Revenue export is an agile-encrypted XLSX with a caller-selected password. Reconciliation compares order approvals with invoice events and explicitly returns bankFeedStatus=NOT_CONFIGURED because no bank feed exists. `mvn -q -ntp test` passed 13/13 tests, including decimal/currency projection and two assembled-chain identity rejection checks; package succeeded, frontend build passed, and both Compose overlays parse. PostgreSQL/Kafka/Gateway/browser runtime remains NOT VERIFIED; dashboard aggregation currently loads the tenant's relevant event history.

### Frontend and quality-gate update — 2026-11-11

- The Login form no longer claims that credentials are prefilled or that the console always uses mock data. Email and password initialize as empty values in `bizledger-ui/src/pages/auth/Login.tsx:23-25`; the helper text directs the user to tenant credentials at line 327.
- `bizledger-ui/src/lib/mockApi.ts:72-74` reads `VITE_GATEWAY_URL` and trims a trailing slash; `.env.example` documents the local default `http://localhost:8080`. `USE_REAL_BE` remains a separate persisted mode switch at lines 95-100: backend mode is the default and `false` selects in-memory fallback.
- Added ESLint 9 flat configuration and Vitest API/auth tests. `npm run lint` exits 0 with zero warnings/errors; `npm test -- --reporter=verbose` exits 0 with 5/5 tests for identity login URL/method/body/envelope, backend/mock-mode selection, in-memory login fallback, configured Gateway URL and 401 refresh/retry. This is unit evidence, not browser-to-service acceptance.
- `npm ci` exits 0 from the lockfile (338 packages). Dependencies include Vite 7.3.8, React Router 7.18.5 and Vitest 5.1.0; npm reports Recharts 2.15.4 as deprecated/unmaintained. Route components now load lazily in `bizledger-ui/src/App.tsx:8-25,43-70`; latest build exits 0 (2242 modules), with a 251.06 kB raw / 80.91 kB gzip entry and 382.30 kB raw / 105.61 kB gzip chart chunk. No chunk crosses the 500 kB warning threshold.
- `npm audit` and `npm audit --omit=dev` exit 0 with 0 advisories after a scoped override pins `@typescript-eslint/typescript-estree`'s `minimatch` to 11.0.7. `npm ls minimatch` and the lint/test/build gates pass with this override.
- The baseline API verdict remains 0/45 fully accepted: frontend unit coverage does not supply the missing live stack, database, Kafka, browser, or end-to-end evidence.

### .NET target and CI update — 2026-11-11

- Notification now targets `net10.0`; its test project also targets `net10.0`. Microsoft lists .NET 8 support ending in November 2026 and .NET 10 LTS support through November 2028 ([release support policy](https://learn.microsoft.com/dotnet/core/releases-and-support), [lifecycle dates](https://learn.microsoft.com/en-us/lifecycle/products/microsoft-net-and-net-core)). The earlier verification used task-scoped SDK 10.0.404 with .NET/ASP.NET Core runtime 10.0.15; the service uses `Microsoft.AspNetCore.Authentication.JwtBearer` 10.0.4 and `MongoDB.Driver` 3.13.0. Test-only `Microsoft.AspNetCore.Mvc.Testing` and `Microsoft.AspNetCore.SignalR.Client` use 10.0.14. An initial 10.0.4 SignalR client brought in a high-severity affected package; it was upgraded to 10.0.14, above the advisory's patched 10.0.13 floor ([GHSA-334f-vvp4-7g6p](https://github.com/advisories/GHSA-334f-vvp4-7g6p)).
- Prior verification before the RS256 change: notification build passed with `--warnaserror`, 21 tests passed, both whitespace checks passed and NuGet reported no vulnerable packages. The .NET 10 SDK used for that run is not installed in the current environment; current RS256 source/tests are NOT VERIFIED until rerun with SDK 10. These results are not deployed MongoDB/Kafka/Gateway evidence.
- Both repositories now have GitHub Actions workflows: backend `.github/workflows/backend-ci.yml` and frontend `bizledger-ui/.github/workflows/frontend-ci.yml`. Backend workflow .NET paths were corrected to match the nested project layout and match the locally passing build/test/format commands. `js-yaml` parses both files and each has jobs; GitHub-hosted Actions execution remains NOT VERIFIED.
- Gitleaks 8.30.1 history scan (`git --redact=100`) reviewed locally available refs in non-shallow clones: backend 11 commits with 6 findings; frontend 2 commits with 3 findings. Current-directory scan found 5 backend source findings and 3 frontend source findings after excluding generated `target/` and `dist/`. Findings are redacted and may include test/sample placeholders; classify with account owners, rotate live credentials, and review remote history before closing this P0.

### Baseline API acceptance

| Kết quả trên 45 API baseline | Số lượng |
|---|---:|
| IMPLEMENTED đầy đủ theo tiêu chí implementation + tests + integration/runtime evidence | 0 |
| PARTIAL: route/code hiện diện nhưng contract, behavior hoặc acceptance evidence chưa đủ | 45 |
| MISSING: route/behavior baseline không có hoặc route contract không khớp | 0 |
| NOT VERIFIED | 0 |
| Acceptance completion | **0/45 = 0%** |

Runtime API status vẫn NOT VERIFIED cho toàn bộ 45 API: không có stack application/DB/Kafka được xác nhận đang chạy. Danh sách 45 dòng, path/test/runtime evidence và cách tính nằm trong [IMPLEMENTATION_PROGRESS.md](bizledger/IMPLEMENTATION_PROGRESS.md). Extended APIs được theo dõi riêng.

### Verification hiện có

| Command | Kết quả |
|---|---|
| `mvn -B -ntp install` — `bizledger/common` | Exit 0; 16 tests pass; generate Java/gRPC sources; includes event ID resolver, inbox duplicate/failure-path and signed gateway context tests |
| `mvn -B -ntp -DskipTests package` — all 9 Java modules (Gateway, Identity, Catalog, Inventory, Order, Payment, Audit, Config Server, Service Registry) | Exit 0 từng module sau common install; tests skipped; built JAR names khớp Dockerfile copy paths |
| Current `mvn -B -ntp test` (`identity-service`) | Exit 0; 59 tests pass, 0 failed/errors/skipped; includes RS256/kid issuance, previous-key overlap, HS256 cutover rejection, OIDC/session, user/role and canonical compliance/rate-limit route tests |
| Current `mvn -q -ntp -DskipTests compile` (`identity-service`, after SSO route alignment) | Exit 0; tests skipped; SSO canonical controller mappings compile |
| Current `mvn -q -ntp -DskipTests compile` (`catalog-service`, after search route alignment) | Exit 0; tests skipped; canonical search controller mappings compile |
| Current `mvn -B -ntp install` (`common`) | Exit 0; 21 tests pass; includes public-key-ring rotation, fail-closed header tests and async signed-identity redispatch |
| Current Gateway Maven suite | Exit 0; 8 tests pass, 0 failed/errors/skipped; includes current/previous RS256 verification, invalid signature, expiry, issuer/audience, kid/algorithm rejection, revoked `sid` and Redis-unavailable 503 cases |
| `mvn -B -ntp -Dtest=ProductGrpcServiceTest test` — `catalog-service` | Exit 0; 2 tests pass; full application context now uses H2, disables Config Server in test and mocks Elasticsearch repository access |
| `mvn -B -ntp '-Dtest=ProductServiceTest,ProductGrpcServiceTest' test` — `catalog-service` | Exit 0; 9 tests pass, 0 failed/errors/skipped; 7 ProductService cases cover update/category tenant boundary, activation event, pricing-tier creation/duplicate and volume price calculation |
| `mvn -q -ntp test` — `catalog-service` | Exit 0; 12 tests pass, 0 failed/errors/skipped; includes H2 context and two assembled-chain signed identity rejection tests |
| `mvn -q -ntp test` — `audit-service` | Exit 0; 7 tests pass, 0 failed/errors/skipped; includes tenant-scoped async NDJSON stream, three query tests, context and two assembled-chain security checks. Mongo/Gateway runtime NOT VERIFIED |
| `mvn -q -ntp test` — `inventory-service` | Exit 0; 15 tests pass, 0 failed/errors/skipped; includes Saga TTL/movement, expiry routing, transient DB retry behavior, durable failure outbox and H2 concurrent no-oversell proof |
| `mvn -q -ntp test` — `order-service` | Exit 0; 14 tests pass, 0 failed/errors/skipped; includes Manager/Director/Owner+permission approval authorization, tenant-scoped payment transition, expiry cancellation, payment-failure routing, late-success refund request and PAID cancellation rejection; gRPC dependency tree aligned at 1.65.1 |
| `mvn -q test` — `payment-service` | Exit 0; 35 tests pass, 0 failed/errors/skipped; includes sandbox success/failure/late-success replay, provider-decline state/outbox, pending cancellation/captured-payment refund routing, H2 commit-on-decline and capture/cancellation race integrations, persisted tenant-scoped subscription routes/cancellation and HTTP security-chain tests; no PostgreSQL/Kafka runtime |
| `mvn -q -ntp test` — `reporting-service` | Exit 0; 13 tests pass, 0 failed/errors/skipped; includes tenant query, decimal/currency event projection, amount/currency reconciliation, encrypted export, weak-password rejection and assembled-chain security checks; no live PostgreSQL/Kafka/Gateway proof |
| `mvn -B -ntp -DskipTests package` — inventory, order, payment, audit | Exit 0 từng module; tests skipped trong package commands. After the Saga changes, Inventory, Order and Payment were packaged again successfully with JAR names matching Compose/Dockerfile expectations |
| Prior .NET 10 build (before RS256 update) | Historical: build passed with 0 warnings/errors; current source requires rerun with SDK 10 |
| Current Notification .NET test attempt | NOT VERIFIED; NETSDK1045 because only SDK 8.0.424 is installed and project targets `net10.0`; earlier 21-test result predates RS256 |
| Prior .NET format verification (before RS256 update) | Historical formatting pass; rerun current source with SDK 10 |
| Prior .NET format verification (before RS256 update) | Historical formatting pass; rerun current source with SDK 10 |
| `dotnet list notification-service/notification-service/notification-service.csproj package --vulnerable --include-transitive` | Exit 0; no vulnerable packages reported by current NuGet sources |
| `dotnet list notification-service/notification-service.tests/notification-service.tests.csproj package --vulnerable --include-transitive` | Exit 0; no vulnerable packages reported after moving TestHost/SignalR test clients to 10.0.14 |
| `dotnet --list-runtimes` (task-scoped SDK 10.0.404) | Exit 0; Microsoft.NETCore.App and Microsoft.AspNetCore.App 10.0.15 |
| `go run github.com/zricethezav/gitleaks/v8@v8.30.1 git --no-banner --redact=100 --report-format json --report-path <temporary-report> .` (`bizledger`) | Gitleaks exit 1 because it detected 6 potential matches across 11 local commits; report was redacted and the temporary file removed; no credential values printed |
| Same redacted Gitleaks history command (`bizledger-ui`) | Gitleaks exit 1 because it detected 3 potential matches across 2 local commits; report was redacted and the temporary file removed; no credential values printed |
| `go run github.com/zricethezav/gitleaks/v8@v8.30.1 dir --no-banner --redact=100 --report-format json --report-path <temporary-report> .` (both worktrees) | Gitleaks exit 1: 16 backend and 6 frontend findings including generated `target/`/`dist/`; excluding generated output leaves 5 backend source/config/test and 3 frontend source matches; findings may include test/sample placeholders |
| `npm run lint` — `bizledger-ui` | Exit 0; ESLint 9 flat config; zero warnings/errors |
| `npm ci` — `bizledger-ui` | Exit 0; 338 packages installed from lockfile, 0 audit advisories; Recharts 2.15.4 deprecation warning |
| `npm test -- --reporter=verbose` — `bizledger-ui` | Exit 0; 5 passed, 0 failed; login URL/method/body/envelope, backend/mock-mode switch, mock login fallback, configured Gateway URL and 401 refresh/retry |
| `npm run build` — `bizledger-ui` (after SSO route alignment) | Exit 0; TypeScript + Vite 7.3.8, 2242 modules; route-split entry 251.07 kB raw / 80.91 kB gzip and chart chunk 382.30 kB raw / 105.61 kB gzip; no >500 kB warning |
| `npm run build` — `bizledger-ui` (after search route alignment) | Exit 0; 2242 modules; entry 251.06 kB raw / 80.91 kB gzip and chart chunk 382.30 kB raw / 105.61 kB gzip; canonical search URLs compile |
| `npm audit --omit=dev` — `bizledger-ui` | Exit 0; 0 production dependency vulnerabilities |
| `npm audit` — `bizledger-ui` | Exit 0; 0 advisories after scoped `minimatch@11.0.7` override under typescript-estree |
| `js-yaml` parse check for backend/frontend GitHub Actions workflows | Exit 0; both workflows parse and expose jobs; backend project paths match repository layout; remote Actions execution NOT VERIFIED |
| `docker compose --env-file .env.example config --quiet` — `bizledger/infra` | Exit 0; Compose syntax/interpolation pass using placeholders only; no services started. Redis requires `BIZLEDGER_REDIS_PASSWORD` |
| `docker compose --env-file .env.example -f docker-compose.yml -f docker-compose.dev.yml config --quiet` | Exit 0; dev app/infrastructure overlay parses; no containers started |
| `docker compose --env-file .env.prod.example -f docker-compose.prod.yml config --quiet` | Exit 0; production external-network/image overlay parses with placeholder digests; no images pulled or services started |
| `docker info --format '{{.ServerVersion}}'` | Exit 1; Docker Desktop Linux engine named pipe is unavailable, so image builds and stack runtime are NOT VERIFIED |

Không có database/Kafka/Elasticsearch/Redis/Docker runtime evidence hoặc E2E. Catalog full context test và inventory context smoke test vẫn có lỗi khi thiếu Config Server/database; unit tests chọn lọc không thay thế các test đó. Order approval shortcut đã được gỡ, nhưng asynchronous event chain chưa có integration test. Không chạy lệnh xóa volume/database/image.

### Milestone status

| Milestone | Status | Ghi chú |
|---|---|---|
| 0 — repository verification | IMPLEMENTED | Hai Git repo riêng, baseline 45 API và worktree được kiểm kê; audit được cập nhật |
| 1 — security | PARTIAL | P0 source mitigation và assembled-chain tests cho sáu downstream Java service; production/network/provider/.NET tenant SignalR verification còn thiếu |
| 2 — build foundation | PARTIAL | Các module đã nêu build được; chưa có clean checkout monorepo build hoặc Docker image proof |
| 3 — core business | PARTIAL | Inventory TTL/detail/lock/adjust, tenant-scoped Identity user/role, Catalog product update/status/tier/price and Audit list/detail source slices; remaining Catalog/Order/Payment acceptance incomplete |
| 4 — distributed workflows | PARTIAL | gRPC contract/server có; Saga/outbox/inbox/retry/compensation chưa đạt acceptance |
| 5 — supporting services | PARTIAL | Notification JWT/list/read source/unit evidence, tenant-scoped Audit list/detail routes/tests and Reporting read model exist; Mongo runtime, audit search recovery, bank reconciliation and reporting runtime remain incomplete |
| 6 — frontend | PARTIAL | User/role management now uses identity REST contracts; remaining API mapping, session/error handling and E2E are incomplete |
| 7 — DevOps | PARTIAL | Active dev/prod app overlays, multistage Dockerfiles, external secret placeholders, healthchecks and deployment docs exist; Compose config and Java package checks pass. Image build, stack health, production dependencies and start/stop remain NOT VERIFIED because Docker daemon is unavailable |
| 8 — final verification | NOT VERIFIED | Chưa có full integration/E2E/runtime acceptance |

Tracking chi tiết và backlog hiện hành: `bizledger/IMPLEMENTATION_PROGRESS.md`, `bizledger/IMPLEMENTATION_BACKLOG.md`, `bizledger/AI_HANDOFF.md`.

## 1. Thông tin đợt audit

| Trường | Giá trị |
|---|---|
| Ngày audit | 2026-11-10 (Asia/Saigon) |
| Phạm vi | Backend Java/Spring, notification .NET, React/TypeScript UI, infra/Compose, requirements và tài liệu kiến trúc trong workspace |
| Repository | Backend: bizledger, branch main, commit 4fe8026844a4fbb0aed0bfc9550a1eb9a1e974ad. Frontend: bizledger-ui, branch main, commit 54409e865ab80f56a3c41867acd7f6184e7b4d98 |
| Báo cáo chính | PROJECT_COMPLETION_AND_ARCHITECTURE_AUDIT.md ở workspace root; bản sao cùng nội dung tại bizledger/PROJECT_COMPLETION_AND_ARCHITECTURE_AUDIT.md |
| Cách audit | Đọc inventory, requirements, controller/service/repository/entity/config, consumer/publisher, Docker/Compose và test; chạy build/test/lint/format có thể chạy trong môi trường |
| Thay đổi source | Có; implementation và evidence mới được tóm tắt ở đầu báo cáo. Worktree backend/frontend còn uncommitted |
| Giới hạn runtime | Docker daemon không chạy; không thể khởi động DB, Kafka, Redis, Elasticsearch hoặc toàn stack. Không chạy thao tác xóa volume/database/image |

Phạm vi không bao gồm kiểm thử xâm nhập, tải, kiểm tra production cloud, xác minh dữ liệu thật hoặc xác nhận vận hành bên ngoài workspace. Các mục này được ghi NOT VERIFIED.

### Quy ước trạng thái

- IMPLEMENTED: Có implementation trực tiếp trong source/config đã đọc.
- PARTIAL: Có một phần code nhưng thiếu acceptance criteria, contract, tính nhất quán hoặc bằng chứng runtime.
- MISSING: Đã rà soát module/controller/config liên quan nhưng không tìm thấy implementation.
- NOT VERIFIED: Không đủ bằng chứng để xác nhận runtime hoặc hành vi; không suy diễn là đã hoạt động.

## 2. Baseline Executive Summary (pre-implementation snapshot)

> Nội dung section này là snapshot trước implementation; verdict và test counts hiện hành nằm ở “Implementation update — current status” đầu file và `bizledger/IMPLEMENTATION_PROGRESS.md`.

### Verdict

**Chưa hoàn thành requirements; chưa xác nhận demo-ready end-to-end; chưa production-ready.**

Có 8 module Java Spring, một service .NET, frontend React và hạ tầng Compose cho các dependency nền. UI build được; ba smoke test Java pass; notification .NET build được. Tuy nhiên, baseline backlog có nhiều API thiếu hoặc không khớp, một số flow quan trọng không thể chạy theo cấu hình hiện tại, security có lỗ hổng nghiêm trọng trong kiểm tra token/tenant, còn deployment Compose không khởi chạy application service. Không có test end-to-end hoặc runtime evidence cho flow đăng nhập, đặt hàng, giữ hàng, thanh toán, audit/search.

### Tóm tắt bằng chứng định lượng

| Hạng mục | Kết quả |
|---|---|
| Backend Java | 3 smoke test pass, 3 test error, 3 module không tới bước chạy test do dependency không resolve; một số module được build riêng với skip tests |
| Frontend | `npm ci`, lint, 5/5 Vitest, build and full audit pass (2242 modules; entry 249.56 kB raw / 80.50 kB gzip; chart chunk 382.30 kB raw / 105.61 kB gzip). Audit reports 0 advisories; Recharts 2 deprecation remains |
| .NET notification | Migrated to net10.0; latest SDK 10.0.404 is installed task-locally; migration build/test results are pending verification |
| Docker Compose | docker compose config --quiet exit 0 nhưng thiếu các biến môi trường bắt buộc; Docker daemon không sẵn nên không chạy stack |
| CI | Frontend workflow added for npm CI/audit/lint/test/build; local YAML parse passes. Backend/.NET workflow absent and remote Actions execution NOT VERIFIED |
| Runtime/E2E | NOT VERIFIED |
| Critical/high findings | Có vấn đề token verification/header trust, tenant isolation ở SignalR, hard-coded JWT secret, Saga/outbox và deployment |

### Các kết luận chính

1. Frontend chọn backend thật theo mặc định nhưng `USE_REAL_BE=false` bật được in-memory fallback (`bizledger-ui/src/lib/mockApi.ts:91-96`); target vẫn hard-coded `localhost:8080` tại dòng 70. Một số screen vẫn gọi endpoint không tồn tại hoặc contract khác backend. Build/lint/unit pass không chứng minh browser-to-service demo được.
2. Authentication có các đường tin cậy không an toàn: OIDC token có đường bypass chữ ký và bỏ qua xác minh khi thiếu kid; các service tin header tenant/role do gateway chuyển tiếp; notification hub cho phép chọn tenant từ request mà không thấy middleware authentication/authorization.
3. Order/Saga chưa được xác minh hoạt động: Order gọi gRPC đến catalog tại static://localhost:9090 nhưng không tìm thấy gRPC server/proto tương ứng; các outbox publisher ở order/inventory/payment có @Scheduled nhưng app entrypoint không bật scheduling; event consumers bắt lỗi rồi trả về.
4. Requirements baseline mô tả 45 API. Identity, inventory, payment, audit và notifications/reports có endpoint thiếu hoặc sai route. Không có source module reporting-service dù Compose/DB/topic có placeholder; điều này được ghi là missing trong scope đã rà soát, không kết luận dựa riêng vào Compose.
5. Compose chỉ bật dependency hạ tầng; khai báo application service đang comment. Đường build context của các stanza comment còn đánh sai chính tả serivces và không trỏ tới layout hiện tại. Không có bằng chứng deploy app.
6. Có sai khác schema/table giữa migration và entity; cache annotation chưa thấy @EnableCaching; Elasticsearch update không có cơ chế phục hồi được xác minh.
7. Chưa đủ evidence để chấp nhận critical flow hoặc production readiness. Không tuyên bố project hoàn chỉnh.

## 3. Repository & Module Inventory

### 3.1 Repository và entry point

| Module/repo | Công nghệ | Entry point / phạm vi | Build/test |
|---|---|---|---|
| bizledger/common | Java shared library | com.overcode250204.common; security filters, API response/exception, event/outbox/inbox/aspect | Maven module; không có test class được tìm thấy |
| bizledger/service-registry | Spring Boot / Eureka | ServiceRegistryApplication | 1 smoke test |
| bizledger/config-server | Spring Cloud Config | ConfigServerApplication; native config-repo | 1 smoke test; application services phụ thuộc config server |
| bizledger/api-gateway-service | Spring Cloud Gateway | ApiGatewayServiceApplication; routes, JWT filter, tracing/logging | 1 smoke test |
| bizledger/identity-service | Spring Boot | IdentityServiceApplication; auth, tenant, API key, feature flags, SSO/MFA/compliance endpoints | 1 smoke test nhưng test error do Config Server |
| bizledger/catalog-service | Spring Boot | CatalogServiceApplication; category/product/pricing/search/reindex | 1 smoke test; có thể install skip tests |
| bizledger/inventory-service | Spring Boot | InventoryServiceApplication; stock, adjustment, reservation | 1 smoke test error; POM phụ thuộc catalog-service |
| bizledger/order-service | Spring Boot | OrderServiceApplication; order state/workflow, gRPC lookup, Kafka/outbox | Maven test không tới test do dependency sai |
| bizledger/payment-service | Spring Boot | PaymentServiceApplication; invoice/payment/refund/subscription/FX | Maven test không tới test do dependency sai |
| bizledger/audit-service | Spring Boot | AuditServiceApplication; audit API, Kafka consumer, PostgreSQL/Elasticsearch | Maven test không tới test do dependency sai |
| bizledger/notification-service/notification-service | ASP.NET Core | Program.cs; NotificationHub, notification service/interface; NotificationController trống | csproj build được; không có test project |
| bizledger-ui | React, TypeScript, Vite | src/main.tsx → App.tsx; 17 routes trong App.tsx:40-58 | build pass; lint fail; không có test script/test suite |
| bizledger/infra | Docker Compose và cấu hình hạ tầng | docker-compose.yml, Prometheus/Grafana/Kafka/DB/Redis/ES config | Compose syntax/config pass có cảnh báo env; runtime không xác nhận |
| docs | Markdown/diagram/interview preparation | Architecture, Saga/outbox, Kafka, database, security, infra và decision docs | Tài liệu mô tả thiết kế; không thay thế bằng chứng runtime |

Không có root Maven aggregator pom.xml; các module build độc lập. Frontend và backend là hai Git repository riêng. Các service bị comment trong Compose vẫn có source tree tương ứng (Java services và notification); trạng thái comment chỉ cho biết Compose hiện không khởi chạy chúng. Không tìm thấy thư mục/module source reporting-service trong inventory đã rà soát.

### 3.2 Yêu cầu và nguồn đối chiếu

- bizledger-ui/FRequirement.md:1-15 ghi yêu cầu nền tảng ES đồng bộ, correlation/trace propagation; dòng 21 trở đi liệt kê 45 API baseline.
- Identity: FRequirement.md:24-36.
- Catalog: dòng 41-49.
- Inventory: dòng 54-59.
- Orders: dòng 64-69.
- Payments: dòng 74-77.
- Audit: dòng 82-83.
- Notifications/reports/dashboard/export/reconciliation: dòng 88-92.
- Flow map: từ dòng 96.
- BizLedger-Extended-APIs.md:3-10 xác định đây là backlog bổ sung/“if you implement”; các API mở rộng được đánh giá riêng, không dùng để thay acceptance criteria baseline.
- Backend README và docs mô tả Saga, outbox, tracing, nhưng có lệnh dùng path serivces/... không tồn tại trong layout hiện tại; xem §12.

## 4. Feature Completeness Audit

### 4.1 Baseline feature matrix

| Feature/acceptance group | Trạng thái | Bằng chứng và khoảng trống |
|---|---|---|
| FR-INF-001: đồng bộ Elasticsearch | PARTIAL | Catalog có index/search và thao tác cập nhật index, nhưng write/index không cùng transaction; ProductSearchService.sync bắt lỗi và chỉ log (bizledger/catalog-service/src/main/java/com/overcode250204/catalogservice/service/impl/ProductSearchService.java:32-71). Không tìm thấy consumer/outbox recovery đủ để bảo đảm DB–ES hội tụ. Search API có trong ProductController.java:48-52. Runtime chưa xác nhận. |
| FR-INF-002: correlation và trace/span propagation | PARTIAL | Gateway tạo/ghi X-Trace-Id và event có trace metadata theo code/docs; chưa thấy bằng chứng tạo Span ID phân tán end-to-end như acceptance. Zipkin và exporter runtime NOT VERIFIED. |
| Identity API 1-5: register/login/refresh/logout/me | PARTIAL | `AuthController.java:26-68` implements login/register/refresh/logout/me. `AuthSessionService.java:41-119` hashes refresh secrets, rotates under lock, rejects replay and writes Redis revocation markers; Gateway and Identity check `sid`. Identity 55-test suite covers Redis read/write failure mapping to 503, filter fail-closed behavior and H2 session behavior. Shared-Redis/PostgreSQL/browser logout-to-request runtime remains NOT VERIFIED. |
| Identity API 6-10: user list/create/update/lock/unlock | PARTIAL | UserManagementController and UserManagementService implement tenant-scoped routes using authenticated principal; `IdentityUserControllerIntegrationTest` verifies JWT tenant isolation and permission enforcement; service tests cover password hashing, role assignment and locking. PostgreSQL runtime remains NOT VERIFIED. |
| Identity API 11-13: roles/permissions | PARTIAL | RoleManagementController/RoleManagementService provide tenant-scoped list/create and known-code permission replacement; OWNER is immutable and mapping writes require `role:permissions:write`. Service and security tests exist; PostgreSQL runtime NOT VERIFIED. |
| Catalog API 14-22 | PARTIAL | Category/product CRUD cơ bản, search, status, price, autocomplete, recommendation, analytics, reindex hiện diện. Baseline update product, activate/deactivate, pricing tiers và calculate-price không khớp đầy đủ: ProductController.java:30-130 chỉ có PUT /{id}/status, DELETE, GET /{id}/price và các search/extended routes. Category delete có nhưng baseline không tương đương đầy đủ. |
| Inventory API 23-28 | PARTIAL | List, low-stock, adjustment, reserve, release có (InventoryController.java:21-74). Không thấy single-item GET. Reserve nhận ttlSeconds nhưng gọi inventoryService.reserve(tenantId, productId, qty) không truyền TTL (dòng 60-68); expiry/TTL acceptance chưa được implement theo controller contract. |
| Orders API 29-34 | PARTIAL | List/detail/create/submit/approve/cancel có; tạo/submit/approve liên quan stock, event và gRPC. Flow approval có direct endpoint và Saga không đủ bằng chứng; xem §5. |
| Payment API 35-38 | PARTIAL | Payment/invoice/refund/subscription/FX có một phần. UI gọi /api/v1/invoices, /invoices/{id}, /payments, /payments/webhook (mockApi.ts:390-410); backend PaymentController base là /api/v1/payments và không thấy các route invoice detail hoặc webhook mock-success theo baseline (PaymentController.java:16 trở đi). |
| Audit API 39-40 | PARTIAL | Backend có GET /api/v1/audits và /search (AuditController.java:22,33,59); UI yêu cầu /api/v1/audit-logs (mockApi.ts:430-434). Không thấy detail-by-id route. Consumer persist PostgreSQL/ES nhưng bắt lỗi. |
| Notifications API 41 | MISSING/PARTIAL | .NET NotificationController trống (Controllers/NotificationController.cs:6-14). Có service/hub code nhưng không thấy controller methods phục vụ REST routes. SignalR runtime/auth chưa xác nhận. |
| Reports/dashboard/export/reconciliation 42-45 | MISSING | Không thấy source reporting-service hoặc controller triển khai route /api/v1/reports/*; UI vẫn gọi dashboard, reconciliation, revenue export (mockApi.ts:453,469,475). Hạ tầng có database/topic names không phải implementation. |
| Authentication/authorization/tenant isolation | PARTIAL | Gateway validates JWT issuer/audience, checks Redis revocation by `sid`, and signs an identity context; Identity also checks revocation, downstream verifies HMAC. Gateway tests cover revoked sessions and Redis outage. Browser/provider runtime, shared Redis availability, direct-network isolation, active secret rotation and cross-service runtime are NOT VERIFIED. |
| Kafka/event flow | PARTIAL | Có producer/outbox/consumer code nhưng scheduler, schema mapping, ack/error behavior và Saga progression có khoảng trống; chưa có runtime evidence. |
| Cache | PARTIAL | Redis config và cache annotations có; không tìm thấy @EnableCaching. Cache hit/eviction chưa được xác minh. |
| Search | PARTIAL | Elasticsearch search/index code có; atomic consistency/reindex/recovery chưa được chứng minh. |
| Extended APIs | PARTIAL/MISSING | Có một số skeleton cho SSO/MFA/API key, flags, catalog search extras, compliance, subscription/refund/realtime; nhiều UI route không có server endpoint hoặc service chỉ trả stub. Đánh giá riêng, không làm thay đổi baseline verdict. |

### 4.2 Trace các critical flow

| Flow | UI/request | Backend | Persistence/message/response | Kết quả audit |
|---|---|---|---|---|
| Login | UI gọi POST /api/v1/auth/login; default password UI là password123, Login.tsx:17; token lưu localStorage, authStore.ts:22-23 | AuthController login, AuthService và OIDC validation | JWT trả UI; downstream xác thực qua gateway headers | PARTIAL, security critical; runtime NOT VERIFIED |
| Catalog search | UI gọi /api/v1/products/search | ProductController → ProductService → repository/Elasticsearch | DB và ES update có thể lệch; cache annotation không chắc active | PARTIAL; eventual consistency NOT VERIFIED |
| Reserve stock | UI gửi qty và ttlSeconds, mockApi.ts:324-332 | InventoryController nhận ttlSeconds nhưng chỉ truyền tenant/product/qty | Reservation được ghi; expiry behavior không có trong controller contract | PARTIAL; TTL acceptance không đạt |
| Create/approve order | UI gọi /api/v1/orders và /submit hoặc /approve | OrderController → OrderService; gRPC lookup catalog; outbox/events → consumers | Scheduler/publisher và gRPC target chưa xác nhận; consumer lỗi có thể bị nuốt | NOT VERIFIED end-to-end |
| Payment | UI gọi invoice/payment/webhook URLs | PaymentController có payment functions nhưng route contract khác UI/baseline | Invoice/payment state/event sequence không tương ứng hoàn chỉnh với Saga docs | PARTIAL; provider/webhook chưa xác nhận |
| Audit search | UI gọi audit route khác backend | AuditController → repository/ES; Kafka AuditConsumer | Persist/index exceptions bị bắt; retry/reconciliation chưa xác nhận | PARTIAL |
| Notifications/reports | UI gọi REST route | .NET NotificationController rỗng; không có reporting module/controller được tìm thấy | SignalR hub code có, nhưng auth/tenant boundary yếu | MISSING/PARTIAL |

## 5. System Design Implementation Audit

### 5.1 Service boundaries và dependency direction

- Có service registry, config server, gateway và các service nghiệp vụ tách module.
- Các service Java dùng package theo service name, controller/service/repository/entity/config. Đây là separation theo deployable module, nhưng application/domain boundary chưa rõ: service classes đồng thời chứa orchestration, event payload/state transitions hoặc tích hợp trực tiếp.
- inventory-service/pom.xml:98-101 khai báo compile dependency đến catalog-service. Không tìm thấy import package catalogservice trong inventory source scan. Đây là coupling giữa hai deployable service, không cần thiết nếu chỉ dùng giao tiếp API/event.
- order-service có concrete gRPC stub/client để gọi catalog. Config hiện trỏ static://localhost:9090 tại config-repo/order-service.yml:40; không tìm thấy .proto hoặc @GrpcService server trong catalog source. Client/contract hiện chưa có target server được xác minh.
- Không phát hiện vòng Maven dependency rõ ràng trong POM đã rà soát. Điều này không chứng minh không có package-level cycle: package cycle scan đầy đủ và compile toàn workspace NOT VERIFIED do Maven failures.
- Shared common module tập trung API response, security, aspects, events và exception handling. Một số module khai báo artifact common không đồng nhất, dẫn đến build failure.

### 5.2 Gateway, auth và tenant

- api-gateway AuthenticationFilter kiểm tra bearer token và chuyển X-User-Id/X-Tenant-Id/X-Roles/X-Permissions về service (AuthenticationFilter.java:25-33 và phần filter từ dòng 57 trở đi).
- InternalGatewayAuthenticationFilter đọc các identity headers, nhưng không kiểm tra JWT/chữ ký gateway (bizledger/common/src/main/java/com/overcode250204/common/security/InternalGatewayAuthenticationFilter.java:18-57). Nếu service port reachable trực tiếp, caller có thể spoof tenant/roles/permissions. Network isolation hoặc mTLS chưa được xác minh.
- Static JWT secret được commit trong bizledger/identity-service/src/main/resources/application.yaml:18; bizledger/config-server/src/main/resources/config-repo/identity-service.yml:43; bizledger/config-server/src/main/resources/config-repo/api-gateway-service.yml:456; bizledger/api-gateway-service/src/main/resources/application.yaml:17. Không ghi lại giá trị secret trong báo cáo. Đây là shared HMAC trust material nằm trong repository.
- OidcTokenValidator đọc claims trước khi verify signature; chỉ kiểm tra exp khi claim tồn tại (OidcTokenValidator.java:46-51); nhánh literal signature bypass ở dòng 72-73; thiếu kid có thể bypass verification ở dòng 90; lỗi JWKS/missing key có đường log-and-continue trong đoạn 104-169. Phải xem là authentication bypass cho SSO path đến khi được sửa và test.
- ApiKeyService lưu raw token vào trường tên keyHash trong dev path và trả raw key lúc tạo (ApiKeyService.java:53-76). Không tìm thấy API-key authentication integration tại gateway. Chức năng key chưa được chứng minh usable/secure.
- Identity DatabaseSeeder dùng password mặc định password123 (bizledger/identity-service/src/main/java/com/overcode250204/identityservice/config/seeder/DatabaseSeeder.java:65). Không xác minh được guard theo profile/environment. Login UI cũng khởi tạo cùng giá trị (Login.tsx:17).
- UI giữ access token và tenant ID trong localStorage (authStore.ts:22-23, 41-42, 60-61, 76-82). Nếu có XSS, bearer token bị đọc được; kiểm soát CSP/XSS chưa được kiểm chứng.

### 5.3 Kafka, outbox, inbox và Saga

- OutboxPublisher có @Scheduled trong order/inventory/payment (bizledger/order-service/src/main/java/com/overcode250204/orderservice/outbox/OutboxPublisher.java:44; bizledger/inventory-service/src/main/java/com/overcode250204/inventoryservice/outbox/OutboxPublisher.java:43; bizledger/payment-service/src/main/java/com/overcode250204/paymentservice/outbox/OutboxPublisher.java:45), nhưng OrderServiceApplication và InventoryServiceApplication chỉ có @SpringBootApplication; không tìm thấy @EnableScheduling trên các app này. Payment app cũng không thấy annotation. Poller do đó chưa được kích hoạt theo app config được đọc.
- Identity/Catalog app có scheduling enable theo source scan, nhưng vẫn có mapping mismatch và runtime NOT VERIFIED.
- Migration tạo bảng outbox_events trong khi một số OutboxEvent entity map outbox_event singular. Order migration tạo orders/outbox_events trong khi entity map tên quoted order và outbox_event. Ví dụ bizledger/order-service/src/main/resources/migration/order/V1__init_order.sql:6,49-73; bizledger/order-service/src/main/java/com/overcode250204/orderservice/entity/Order.java:13; bizledger/order-service/src/main/java/com/overcode250204/orderservice/outbox/OutboxEvent.java:35. Hibernate ddl-auto update có thể tạo bảng khác với migration; migration chưa phải schema source of truth.
- Inbox aspect dùng event ID SpEL, trong khi một số consumer nhận String message nhưng annotation dùng #payload.eventId(): inventory OrderEventConsumer.java:29-31,53-57; common IdempotentInboxAspect.java:53-87 lấy tham số theo tên/SpEL. Khả năng bind expression chưa chứng minh; cần test duplicate delivery.
- Inventory reserve failure phát event rồi rethrow trong transaction (InventoryServiceImpl.java:35-89). Nếu write event dùng cùng transaction, exception làm rollback cả failure event. Runtime transaction boundary NOT VERIFIED, nhưng source cho thấy failure event không có cơ chế durable độc lập.
- Consumer OrderEventConsumer và các consumer tương tự catch rồi return (inventory OrderEventConsumer.java:53-57; order consumer:50-54); chưa thấy retry/DLT publish handler tương ứng. Topic dead-letter.events được khai báo ở topic initializer không chứng minh consumer gửi event vào đó.
- Inventory reserve kiểm tra available < qty nhưng không thấy cấm qty âm hoặc optimistic/pessimistic locking; không tìm thấy @Version trên InventoryItem. Race/oversell và quantity validation cần test/fix.
- Payment OrderApprovedConsumer tạo invoice khi order.approved; payment success đòi explicit pay endpoint. Inventory consumer commit stock trên order.approved; chưa thấy chờ payment success hoặc compensation flow. Điều này lệch mô tả Saga backend README/docs (invoice → payment success → order completion) và không chứng minh order/payment consistency.
- OrderService gọi gRPC lấy giá trong createOrder (bizledger/order-service/src/main/java/com/overcode250204/orderservice/service/impl/OrderService.java:41,72-77), trong khi client target cấu hình static://localhost:9090 tại bizledger/config-server/src/main/resources/config-repo/order-service.yml:40; không tìm thấy server/proto tương ứng trong catalog. Route POST /{id}/approve gọi approveOrder (bizledger/order-service/src/main/java/com/overcode250204/orderservice/controller/OrderController.java:60-66); approveOrder gọi handleInventoryReserved trực tiếp (bizledger/order-service/src/main/java/com/overcode250204/orderservice/service/impl/OrderService.java:202-206), tức chuyển trạng thái như thể đã nhận inventory.reserved mà chưa xác minh stock đã reserve. Không có integration test xác nhận state machine.
- Saga, exactly-once, idempotency, retry, compensation và delivery guarantee: NOT VERIFIED runtime.

### 5.4 Database, migration và consistency

- Nhiều module có Flyway migration và JPA entities; mapping mismatch outbox/order nêu trên tạo nguy cơ shadow tables.
- config-repo/inventory-service.yml:24 trỏ Flyway classpath:migration/payment; source migration inventory đặt dưới migration/inventory. Config đường migration sai so với module source.
- Không có runtime DB để kiểm tra schema thực tế, migration sequence, FK/index, tenant scoping, transaction isolation hoặc rollback.
- Các event handlers handleInventoryReserved/handleInventoryFailed/handlePaymentSucceeded dùng orderRepository.findById(orderId) (bizledger/order-service/src/main/java/com/overcode250204/orderservice/service/impl/OrderService.java:137-138,161-163,184-186) thay vì findByIdAndTenantId; cần xác minh tenant của event và order trước khi transition. Có nguy cơ cross-tenant state mutation nếu event giả hoặc sai tenant.
- Inventory reserve không truyền TTL đến service và không thấy reservation expiry field/worker được xác nhận.

### 5.5 Cache và search

- ProductService có @Cacheable/@CacheEvict; RedisConfig định nghĩa cache manager, nhưng không tìm thấy @EnableCaching trong application configuration. Vì thế annotation cache chưa được chứng minh active.
- Catalog DB write và ES indexing không được gom trong một transaction; ProductSearchService.sync bắt exception rồi chỉ log warning, không rethrow/retry (bizledger/catalog-service/src/main/java/com/overcode250204/catalogservice/service/impl/ProductSearchService.java:32-71). Cache annotations ở ProductService.java:58,110,198. Không thấy consumer/outbox worker có retry/reindex checkpoint để đảm bảo eventual consistency.
- Audit search index lỗi bị bắt ở bizledger/audit-service/src/main/java/com/overcode250204/auditservice/service/impl/AuditSearchService.java:93-98; AuditConsumer cũng catch exception rồi return (bizledger/audit-service/src/main/java/com/overcode250204/auditservice/messaging/AuditConsumer.java:80-82). Chưa thấy dead-letter/reconciliation path.
- Cấu hình Redis/Elasticsearch có trong Compose nhưng application runtime chưa chạy; cache/search behavior NOT VERIFIED.

### 5.6 API error handling, observability và resilience

- common GlobalExceptionHandler là @RestControllerAdvice trong package common, trong khi Spring Boot component scan theo service package và không tìm thấy @ComponentScan/import chung áp dụng cho business services. Security config import filter một cách tường minh; handler/aspect không có bằng chứng được scan.
- AuditLogAspect và IdempotentInboxAspect ở common package; @AuditLog dùng trong OrderService nhưng không tìm thấy import/scan để kích hoạt aspect. Không đảm bảo annotation/aspect được đăng ký thành bean.
- Kafka consumer nuốt exception bằng catch/log; HTTP exception mapping không thống nhất nếu common advice chưa active.
- Gateway LoggingFilter tạo correlation/trace header theo code; FRD yêu cầu correlation và span propagation. Không chứng minh OpenTelemetry SDK, span context propagation, metrics exporter hay tracing end-to-end.
- Prometheus config target trỏ host.docker.internal:8080-8086 nhưng app containers không chạy trong Compose hiện tại; scrape runtime NOT VERIFIED.
- Redis config có key resolver, nhưng không thấy route filter rate limiter được bật trong gateway config. Không xác nhận rate limiting.

## 6. Package, Class & Interface Design Audit

### 6.1 Cấu trúc

Các module nghiệp vụ thường chia controller/service/impl/repository/entity/config/consumer/outbox. Cách chia này dễ tìm code, nhưng chưa có domain model/application use case boundary rõ ràng; nhiều entity persistence đi gần tới response/API. Review này chỉ kết luận trên source cụ thể, không yêu cầu thêm pattern vì mục đích hình thức.

### 6.2 Class/interface review

| Class/interface | Vấn đề cụ thể | Tác động |
|---|---|---|
| SsoMfaComplianceService / ISsoMfaComplianceService | Một service/interface gom SSO, MFA, rate-limit, compliance export/erasure, SIEM và CDC (bizledger/identity-service/src/main/java/com/overcode250204/identityservice/service/impl/SsoMfaComplianceService.java:49,152-184,234-391; ISsoMfaComplianceService.java:14 trở đi). Nhiều actor/capability khác nhau cùng đổi một abstraction. | Vi phạm SRP và ISP; thay đổi compliance có thể ảnh hưởng auth/MFA. |
| NotificationService / interface trong .NET | Interface gom notification, webhook, delivery và dashboard metrics (bizledger/notification-service/notification-service/Services/INotificationService.cs:5-14; implementation NotificationService.cs:16-86). | Interface rộng, caller phải phụ thuộc các method không cùng trách nhiệm; khó test/đổi provider độc lập. |
| OrderService | Vừa workflow/state transition, gRPC pricing lookup, dựng event payload và persistence/outbox (bizledger/order-service/src/main/java/com/overcode250204/orderservice/service/impl/OrderService.java:41,60-77,137-206). | SRP yếu; service bị coupling với catalog transport và event schema. |
| InternalGatewayAuthenticationFilter | Tin identity headers mà không tự xác thực signature/trust boundary (bizledger/common/src/main/java/com/overcode250204/common/security/InternalGatewayAuthenticationFilter.java:18-57). | Security boundary nằm ngoài class, nhưng class được dùng trong nhiều service như authentication. |
| OidcTokenValidator | Nhiều nhánh permissive: optional exp, mock signature bypass, missing kid/kid miss bypass, JWKS fetch failure có thể trả null (bizledger/identity-service/src/main/java/com/overcode250204/identityservice/util/OidcTokenValidator.java:46-51,72-96,100-169). | Không bảo đảm precondition xác minh token; authentication contract không an toàn. |
| ApiKeyService | Token raw lưu dưới keyHash trong dev database và được trả một lần khi tạo; token management chưa nối vào authentication middleware (bizledger/identity-service/src/main/java/com/overcode250204/identityservice/service/impl/ApiKeyService.java:53-76). | Tên abstraction/behavior không khớp; secret exposure và chức năng chưa hoàn chỉnh. |
| InventoryController.reserve | Nhận TTL nhưng không truyền vào service; chấp nhận contract không được thực thi (bizledger/inventory-service/src/main/java/com/overcode250204/inventoryservice/controller/InventoryController.java:60-74). | API response có thể hứa expiry nhưng nghiệp vụ không thực hiện. |
| OutboxEvent ở nhiều service | Publisher/entity/mapping lặp giữa identity/catalog/inventory/order/payment; riêng order entity/migration lệch plural/singular (bizledger/order-service/src/main/resources/migration/order/V1__init_order.sql:49-61; bizledger/order-service/src/main/java/com/overcode250204/orderservice/outbox/OutboxEvent.java:35). | Duplicate logic tạo drift, khó bảo đảm cùng semantics/schema. |
| Kafka consumers | Consumer inventory/order/audit nhận String nhưng annotation inbox khai báo #payload.eventId(); các handler catch exception rồi return (inventory OrderEventConsumer.java:32-33,65; order InventoryEventConsumer.java:30-31,53; audit AuditConsumer.java:39-40,80-82). | Idempotency/error contract chưa chắc chạy và message lỗi có thể bị ack. |
| GlobalExceptionHandler / AuditLogAspect / IdempotentInboxAspect | Nằm trong common package sibling với service packages; không thấy scan/import chung (bizledger/common/src/main/java/com/overcode250204/common/web/GlobalExceptionHandler.java:35; common/aspect/AuditLogAspect.java:31; common/aspect/IdempotentInboxAspect.java:46,53-87). | Code hiện diện nhưng có thể không được đăng ký thành bean/advice/aspect. |
| inventory-service → catalog-service dependency | Maven compile dependency giữa hai service; source import không thấy cần thiết (bizledger/inventory-service/pom.xml:98-101). | Vi phạm service boundary, build/deploy coupling. |

### 6.3 Dead code, TODO, placeholder và trùng lặp

- Không tìm thấy TODO/FIXME/XXX marker trong first-party source đã scan. Điều này không chứng minh mọi code đều được dùng.
- Không tìm thấy reporting-service source trong repo inventory; report endpoints có ở frontend và placeholder DB/topics ở infra.
- Frontend mock API có implementation in-memory, nhưng isRealBeEnabled() luôn trả true tại mockApi.ts:90-92; các mock branches không được chọn theo code path mặc định. Đây là dead/unreachable fallback behavior, không phải bằng chứng mock demo hoạt động.
- NotificationController rỗng; SSO/MFA/compliance/API key và extended endpoint có một số stub/placeholder behavior. Chỉ ghi nhận các route/service đã đọc; không kết luận toàn bộ extension chưa tồn tại ngoài scope.
- Duplicate outbox/inbox support lặp ở từng service. Không phát hiện duplicate business logic đầy đủ ngoài những trường hợp trên; toàn repo unused class/interface analysis NOT VERIFIED.
- README và compose comments có path cũ; không xem service comment là source missing.

## 7. SOLID Audit

Điểm dưới đây là đánh giá định tính trên code đã đọc (0 = không đạt, 4 = tương đối tốt), không phải kết quả static analyzer.

| Nguyên tắc | Điểm | Bằng chứng |
|---|---:|---|
| SRP | 1.5/4 | SsoMfaComplianceService gộp SSO/MFA/rate limit/compliance/SIEM/CDC (identity service implementation:49,152-184,234-391); OrderService làm orchestration, gRPC và outbox/event (OrderService.java:41,60-77,137-206); NotificationService gộp notification/webhook/metrics (INotificationService.cs:5-14). |
| OCP | 2/4 | Kafka event handling phân nhánh theo event type/string và behavior mở rộng tập trung sửa consumer/service; API routes tương đối hard-coded. Chưa có analyzer hoặc thay đổi use-case test để đánh giá sâu. |
| LSP | NOT VERIFIED | Không thấy hierarchy inheritance quan trọng đủ để kiểm chứng behavioral substitutability; interface implementation đơn giản không chứng minh LSP. |
| ISP | 1.5/4 | ISsoMfaComplianceService (identity service:14 trở đi) và INotificationService (notification service:5-14) có nhiều capability không liên quan, caller có thể phụ thuộc method không cần. |
| DIP | 2/4 | Controller thường dùng service interface, nhưng order dùng gRPC client cụ thể; inventory POM phụ thuộc catalog-service; service/common trust boundary và outbox implementations không thống nhất. |

**Đánh giá tổng hợp: khoảng 2/4, độ tin cậy trung bình-thấp** do đây là static review, một phần module không compile test được và không có runtime/test coverage cho domain flows. Ưu tiên sửa boundary có tác động cụ thể; không cần refactor chỉ để thêm pattern.

## 8. API & Contract Audit

| Nhóm | Contract UI/requirements | Backend source | Trạng thái |
|---|---|---|---|
| Auth | POST login/register, refresh, logout, me | AuthController exposes login/register/refresh/logout/me; refresh token stays in an HttpOnly cookie and server stores its hash; logout leaves issued access JWT valid until expiry | PARTIAL |
| Users/Roles | /users, /roles, permission mapping | Tenant-scoped controllers and DTOs are present; permission writes require a dedicated authority; UI list/create/update/lock and role create/edit flows call these routes | PARTIAL |
| Catalog | CRUD/status/tiers/calculate-price/search | ProductController có list/detail/search/create/status/delete/price/autocomplete/recommendations/analytics/reindex; contract update/tiers/calculate khác hoặc thiếu | PARTIAL |
| Inventory | item/list/adjust/low-stock/reserve TTL/release | list/low-stock/adjust/reserve/release; không thấy item GET, ttl không truyền service | PARTIAL |
| Orders | create/get/list/submit/approve/cancel | Có controller routes; Saga path và tenant checks chưa đủ | PARTIAL |
| Payments | invoice, create/pay/webhook, reconciliation | Payment controller có base /payments với một số action; invoice detail/mock webhook route không thấy, frontend gọi route mismatch | PARTIAL |
| Audit | list/search/detail | /api/v1/audits và /search; UI gọi /api/v1/audit-logs; detail route không thấy | PARTIAL |
| Notifications | list/read/webhook/realtime | .NET controller rỗng; SignalR hub code có nhưng auth chưa thấy | MISSING/PARTIAL |
| Reports | dashboard/export/reconciliation | Không thấy reporting module/controller | MISSING |
| Extended security/ops | SSO/MFA/API keys/health/flags/compliance/rate limit | Có một số controller/service code, nhưng endpoint/hardening/stub coverage không đồng đều | PARTIAL |

Contract audit chỉ dựa trên route và source đã đọc. Không gọi API runtime được vì application services không chạy.

## 9. Baseline Testing & Quality Gates (pre-implementation snapshot)

### 9.1 Java Maven

Các module được gọi độc lập bằng mvn -B -ntp test; một số test cần Config Server, datasource hoặc dependency install có trước. Kết quả cuối cùng:

| Module | Kết quả |
|---|---|
| service-registry | 1 test run, 1 pass, 0 failure/error/skip; exit 0 |
| config-server | 1 test pass; exit 0; log có TimeoutException dù test pass |
| api-gateway-service | 1 test pass; exit 0; log có TimeoutException dù test pass |
| identity-service | 1 test error; ConfigClientFailFastException/connection refused localhost:8888; exit 1 |
| catalog-service | 1 test error; Config Server localhost:8888 fail-fast; exit 1 |
| inventory-service | Sau khi cài catalog dependency skip-tests, 1 test error vì datasource/driver/config phù hợp không có; exit 1 |
| order-service | Không tới test discovery: dependency com.overcode250204:bizledger-common:1.0.0 không resolve |
| payment-service | Không tới test discovery: dependency com.overcode250204:bizledger-common:1.0.0 không resolve |
| audit-service | Không tới test discovery: dependency com.overcode250204:bizledger-common:1.0.0 không resolve |

Tổng lần chạy test cuối cùng ở 6 module: 6 test case được thực thi, 3 pass, 0 assertion failure, 3 error, 0 skipped. Ba module còn lại fail trước test do dependency. Không coi skip-tests install là test pass.

Bổ sung: mvn install -DskipTests tại common exit 0; catalog install -DskipTests exit 0 sau đó inventory mới tới test. Các module order/payment/audit khai báo artifact bizledger-common:1.0.0 không khớp common:1.0-SNAPSHOT đã cài. Không có root aggregator để chứng minh build toàn repo.

### 9.2 Frontend

| Command | Exit | Kết quả |
|---|---:|---|
| npm install --no-package-lock --no-save | 0 | Cài 282 packages; không tạo lockfile; audit output 10 vulnerabilities |
| npm run build | 0 | TypeScript + Vite thành công, 2214 modules transformed; JS bundle 750.17 kB raw / 206.29 kB gzip, vượt cảnh báo chunk 500 kB |
| npm run lint | 1 | ESLint 9.39.5 không tìm thấy eslint.config.* |
| npm audit --no-package-lock | 1 | 10 advisory: 9 moderate, 1 high (bao gồm esbuild, minimatch, react-router theo dependency tree vừa cài); không có lockfile để xác nhận cây dependency reproducible |

Không có test script/test suite frontend được khai báo/tìm thấy.

### 9.3 .NET

- dotnet build notification-service\notification-service.csproj --nologo --verbosity minimal: exit 0, target net8.0, 0 warning/0 error.
- dotnet test notification-service\notification-service.csproj --no-restore --nologo --verbosity minimal: exit 0 nhưng project không có test case/test project.
- dotnet format notification-service\notification-service\notification-service.csproj --verify-no-changes --no-restore --verbosity quiet: exit 1; có whitespace issue tại Program.cs:23.
- Thử dotnet build notification-service.slnx thất bại vì .NET SDK 8 trong môi trường không nhận định dạng solution .slnx. Build trực tiếp csproj thành công.

### 9.4 Static/quality automation

- Không tìm thấy CI workflow trong .github.
- Không thấy Checkstyle/SpotBugs/PMD/JaCoCo hoặc gate coverage cấu hình được.
- Không có integration/E2E/security test evidence cho critical flows.
- Test suite hiện tại là smoke/context-load mức thấp; không kiểm chứng auth, tenant boundary, Saga compensation, DB migration, Kafka idempotency hay search consistency.

## 10. Docker, Environment & Deployment Audit

- `docker-compose.yml` vẫn là infrastructure base; các application stanzas lịch sử trong file đó đang comment. App services hiện được khai báo riêng trong `docker-compose.dev.yml` và `docker-compose.prod.yml`.
- Các build contexts cũ trong comment không được dùng bởi overlay. Dev overlay dùng backend root context; các Java Dockerfiles build `common` trước service module. Tất cả 9 Java modules đã package được bằng Maven; Docker image build chưa được chạy.
- `docker compose --env-file .env.example config --quiet`, dev overlay config và prod overlay config đều exit 0 với template placeholders. Chưa container nào được khởi chạy.
- `docker info --format '{{.ServerVersion}}'`: exit 1, không kết nối được Docker daemon named pipe. Vì vậy image build, startup, health state và stop behavior NOT VERIFIED; không xóa volume/image/database.
- Java Dockerfiles hiện dùng root-context multistage Maven build, BuildKit cache, explicit `common` install và non-root JRE runtime. Config Server/Eureka cũng build từ source. JAR names match các Dockerfile copy patterns; Docker engine build vẫn NOT VERIFIED.
- README và CI hiện dùng .NET 10 LTS; notification Dockerfile dùng SDK/ASP.NET 10.0. Notification được route trực tiếp qua cấu hình Gateway URI vì .NET service chưa đăng ký Eureka.
- Production app overlay dùng digest-reference variables, external network và externally managed Postgres/Mongo/Redis/Kafka/Elasticsearch/Zipkin; Kubernetes manifest, secret-manager integration, external broker/TLS configuration và production runtime chưa được xác minh.

## 11. Frontend Audit

- Frontend là React/TypeScript/Vite; App.tsx khai báo 17 lazy-loaded routes. Build, lint và 5 API/auth tests pass theo delta ngày 2026-11-11.
- `mockApi.ts:95-100` đọc/ghi `USE_REAL_BE`; backend thật mặc định bật, còn giá trị `false` bật in-memory fallback. `mockApi.ts:72-74` đọc `VITE_GATEWAY_URL` và giữ localhost:8080 làm default.
- UI lưu access JWT/tenant trong localStorage; refresh credential dùng cookie HttpOnly. SSO transaction state/nonce/verifier được lưu theo tab trong sessionStorage và callback dùng authorization code + PKCE; browser/provider runtime vẫn NOT VERIFIED.
- Login input khởi tạo email/password rỗng ở Login.tsx:23-25; helper text không còn tuyên bố credentials được prefill hoặc luôn chạy mock.
- ESLint 9 flat config đang pass zero warnings/errors; 5 Vitest unit tests cover login API contract, backend/mock mode/fallback, configurable Gateway URL and 401 refresh/retry. Chưa có component, session-expiry UI, business-flow hoặc browser E2E coverage.
- Lockfile tồn tại; full and production-only npm audit đều có 0 advisory sau scoped minimatch 11.0.7 override cho typescript-estree. `npm ci` báo Recharts 2.15.4 deprecated/unmaintained. Full 45-route DTO/runtime acceptance remains PARTIAL in the tracker.
- Route-level code splitting đưa entry bundle xuống 249.56 kB raw / 80.50 kB gzip; chart chunk là 382.30 kB raw / 105.61 kB gzip. Không chunk nào vượt ngưỡng 500 kB.
- UX/runtime, CORS từ browser, login thực, navigation permission và responsive behavior NOT VERIFIED.

## 12. Documentation & System Design Artifacts

- Requirements chính là bizledger-ui/FRequirement.md; extended backlog nằm BizLedger-Extended-APIs.md. Nên giữ ranh giới baseline/extended khi nghiệm thu.
- Backend README và docs/interview-preparation mô tả service architecture, Saga, transactional outbox, Kafka, security, DB, infra và failure handling. Đây là design claims; đối chiếu source cho thấy một số điểm chưa khớp: gRPC target không có server được thấy; outbox polling không được scheduling bật ở các app nêu trên; order/payment/inventory state progression không thống nhất; notification/reporting routes chưa đủ.
- Backend README lệnh start/build có typo serivces/... (bizledger/README.md:145-169) và tên/layout module cũ; làm theo hướng dẫn hiện tại có thể không tìm thấy path.
- Compose mô tả application services trong comment; comment không được xem là bằng chứng source code thiếu. Source code Java/.NET hiện có trong inventory.
- Không tìm thấy architecture decision record xác nhận tiêu chuẩn secret, trust giữa gateway và service, DLQ/replay policy, schema evolution, hoặc mục tiêu production SLO. Các quyết định/diagrams hiện có chưa gắn acceptance test evidence.
- Tài liệu cần được cập nhật sau khi sửa kiến trúc và bổ sung lệnh build/run khớp workspace thực tế.

## 13. Code Smell & Risk Register

| ID | Mức độ | Finding và bằng chứng | Ảnh hưởng |
|---|---|---|---|
| F-01 | CRITICAL | OidcTokenValidator cho phép literal signature bypass (bizledger/identity-service/src/main/java/com/overcode250204/identityservice/util/OidcTokenValidator.java:72-73), bỏ qua signature nếu thiếu kid (dòng 90), exp optional (46-51), và JWKS fetch failure có thể trả null (100-169). | OIDC identity có thể chấp nhận token không được xác thực. |
| F-02 | CRITICAL | InternalGatewayAuthenticationFilter đọc X-User-Id/X-Tenant-Id/roles/permissions mà không xác thực token/gateway signature; bizledger/common/src/main/java/com/overcode250204/common/security/InternalGatewayAuthenticationFilter.java:18-57. | Caller truy cập thẳng service có thể giả tenant/role nếu network reachability tồn tại. Reachability runtime NOT VERIFIED. |
| F-03 | HIGH | Static shared JWT secret trong 4 YAML files nêu tại §5.2. | Người có quyền đọc repo có thể ký token theo shared secret; cần rotate và externalize. |
| F-04 | HIGH | NotificationHub lấy tenant từ query/header và join tenant group (bizledger/notification-service/notification-service/NotificationHub.cs:7-18); không thấy AddAuthentication/UseAuthentication; Program.cs:34-43 cho phép mọi origin cùng credentials. | Cross-tenant subscription/notification disclosure hoặc impersonation; runtime chưa xác nhận. |
| F-05 | HIGH | Outbox publishers ở order/inventory/payment có @Scheduled (order OutboxPublisher.java:44; inventory:43; payment:45), nhưng OrderServiceApplication, InventoryServiceApplication, PaymentServiceApplication chỉ khai báo @SpringBootApplication và không thấy @EnableScheduling (bizledger/order-service/src/main/java/com/overcode250204/orderservice/OrderServiceApplication.java:6; bizledger/inventory-service/src/main/java/com/overcode250204/inventoryservice/InventoryServiceApplication.java:6; bizledger/payment-service/src/main/java/com/overcode250204/paymentservice/PaymentServiceApplication.java:6); schema mapping order plural/singular lệch (bizledger/order-service/src/main/resources/migration/order/V1__init_order.sql:49-61; bizledger/order-service/src/main/java/com/overcode250204/orderservice/outbox/OutboxEvent.java:35). | Business events có thể không được phát; migration và entity có thể dùng các bảng khác. |
| F-06 | HIGH | Order gRPC trỏ localhost:9090 và không thấy server/proto tương ứng; Saga order/inventory/payment thiếu progression/compensation đã xác minh. | Critical order flow có thể fail hoặc commit trạng thái lệch. |
| F-07 | HIGH | Reporting/reconciliation routes remain missing and catalog/payment/audit route contracts still mismatch. Identity access-token revocation by `sid` is now implemented in Redis and checked by Gateway/Identity, with unit coverage; shared-Redis runtime behavior remains NOT VERIFIED. | Core acceptance remains incomplete; live workflows are NOT VERIFIED. |
| F-08 | HIGH | Inventory reserve bỏ TTL (bizledger/inventory-service/src/main/java/com/overcode250204/inventoryservice/controller/InventoryController.java:60-74), không thấy validation qty âm hoặc @Version/lock; failure event được ghi trong catch rồi rethrow bên trong @Transactional method (bizledger/inventory-service/src/main/java/com/overcode250204/inventoryservice/service/impl/InventoryServiceImpl.java:35-88). | Reservation không tự hết hạn; race/oversell và mất failure event có thể xảy ra. |
| F-09 | HIGH | Order/payment/audit POM khai báo dependency com.overcode250204:bizledger-common:1.0.0 không resolve trong test (bizledger/order-service/pom.xml:53-56; payment-service/pom.xml:53-56; audit-service/pom.xml:43-46); clean full build không đạt. | Không thể build/test các module critical độc lập như hiện trạng. |
| F-10 | HIGH | Dev/prod Compose overlays, application healthchecks, production image references và deployment docs hiện đã có; Compose config parse thành công. Docker daemon unavailable nên image build, service readiness, external dependency connectivity và full demo vẫn NOT VERIFIED. | Deployment source đã được bổ sung nhưng chưa có stack tái lập được chứng minh bằng runtime evidence. |
| F-11 | MEDIUM | Exception handler/aspect trong common không có evidence component scan/import; consumers catch rồi return. | Error response, auditing, inbox idempotency và retry có thể không kích hoạt/không đúng semantics. |
| F-12 | MEDIUM | Cache annotations không có @EnableCaching được tìm thấy; catalog ES update lỗi bị swallow, audit ES catch/log. | Cache chưa chắc hoạt động; search index có thể stale mà không được phục hồi. |
| F-13 | MEDIUM | UI token trong localStorage; no CSP/XSS test; npm audit có 10 advisory trong cây dependency hiện tại. | Tăng exposure nếu có XSS và dependency risk; mức khai thác cụ thể NOT VERIFIED. |
| F-14 | MEDIUM | API key raw token được ghi vào field keyHash ở dev path và chưa thấy gateway auth integration. | Credential storage semantics không an toàn/chức năng key chưa hoàn chỉnh. |
| F-15 | MEDIUM | Không có CI, E2E, frontend tests, .NET test project hoặc Java coverage/static analysis gate. | Regression và critical behavior chưa được kiểm soát tự động. |
| F-16 | LOW | inventory-service compile-depends catalog-service dù không thấy import cần thiết. | Build coupling và vi phạm ownership boundary. |
| F-17 | LOW | Frontend JS bundle 750.17 kB raw; dotnet format báo whitespace; README/framework/path sai khác. | Tăng tải frontend và gây nhầm lẫn khi build/onboard. |

TODO/FIXME/XXX: không tìm thấy marker first-party trong lượt scan. Dead code toàn repo: NOT VERIFIED; chỉ xác nhận mock branches frontend không được gọi khi isRealBeEnabled luôn true. Không có tuyên bố rằng những class khác là unused nếu chưa có usage graph/compile evidence.

## 14. Baseline Final Acceptance Matrix (pre-implementation snapshot)

| Gate | Kết quả | Acceptance |
|---|---|---|
| Requirements baseline 45 API | FAIL | Nhiều endpoint thiếu hoặc contract mismatch; xem §4 và §8 |
| Authentication/authorization | FAIL | OIDC bypass, downstream header trust, unauthenticated tenant hub |
| Critical order/payment/inventory flow | NOT VERIFIED / FAIL for acceptance | gRPC target/server mismatch, outbox scheduling/schema issues, no E2E |
| Database migrations/data consistency | PARTIAL | Migrations/entities mismatch; không có runtime DB verification |
| Kafka delivery/idempotency/retry | NOT VERIFIED | Consumer error handling, scheduling và inbox binding chưa kiểm chứng |
| Search/cache | PARTIAL | Có code, consistency và cache activation chưa được chứng minh |
| Observability | PARTIAL | Correlation/logging configs có; distributed spans/metrics runtime chưa xác nhận |
| Backend build/test | FAIL | Một số module test errors hoặc dependency resolution failure |
| Frontend build | PASS | npm run build exit 0 |
| Frontend quality/test | FAIL | lint fail, no tests, dependency audit warnings |
| .NET build | PASS | csproj build exit 0; không có tests |
| Docker/Compose deployment | FAIL / NOT VERIFIED | Config chỉ parse, required env missing, app services comment, daemon unavailable |
| Demo-ready end-to-end | FAIL | Không thể chạy full app stack; UI gọi backend thật và route mismatch |
| Production-ready | FAIL | Security/reliability/build/deployment gates không đạt |

## 15. Baseline Prioritized Remediation Backlog (pre-implementation snapshot)

### P0 — Bảo vệ authentication và tenant boundary

**P0.1 Sửa OIDC validation.** Xóa mọi mock/signature bypass khỏi production path; bắt buộc verify chữ ký bằng JWKS, issuer/audience/expiry/nonce theo provider; fail closed khi thiếu kid/JWKS/claim bắt buộc. Acceptance: unit tests cho valid, expired, forged, missing-kid, wrong-issuer, JWKS-timeout token; tất cả invalid bị reject.

**P0.2 Khóa trust gateway-service.** Service không chấp nhận identity headers từ caller tùy ý; xác thực JWT nội bộ hoặc ký header bằng channel/service credential, giới hạn network và kiểm tra tenant/role ở boundary. Acceptance: integration test gọi thẳng service với forged X-Tenant-Id/X-Roles trả 401/403; request hợp lệ qua gateway thành công.

**P0.3 Bỏ secret khỏi repo và rotate.** Đưa JWT signing secret ra secret store/env injection, rotate toàn bộ giá trị đã commit, tách dev/test/prod và fail khi thiếu secret production. Acceptance: secret scan sạch với history/working tree theo quy trình nhóm; startup prod không dùng default.

**P0.4 Bảo vệ notification hub.** Thêm authentication/authorization, lấy tenant từ verified claims thay vì query/header không xác thực, giới hạn CORS origin cụ thể. Acceptance: test client tenant A không thể subscribe/nhận tenant B; unauthenticated connection bị từ chối.

### P1 — Làm cho critical flow build/deploy/run được

**P1.1 Sửa dependency coordinates/version.** Đồng bộ common artifact/version ở order/payment/audit và dependency graph; loại bỏ catalog compile dependency không cần thiết khỏi inventory. Acceptance: clean Maven build từ checkout mới cho toàn bộ modules, không cần local artifact install thủ công.

**P1.2 Sửa Compose/dev stack.** Sửa build contexts, khai báo application services, healthchecks/dependency readiness, env example và port mapping; không dùng production secrets trong compose. Acceptance: trên Docker host sạch, lệnh Compose documented build/start tất cả service; health endpoints ready và full stack dừng sạch mà không xóa dữ liệu người dùng.

**P1.3 Hoàn tất Saga/outbox.** Bật scheduler đúng nơi, thống nhất table/entity mappings, inbox schema/event deserialization; xử lý lỗi bằng retry/backoff và DLT/replay; định nghĩa order→reserve→invoice/payment→completion và compensation rõ ràng. Acceptance: integration tests chứng minh event được publish sau commit, duplicate không nhân đôi tác động, broker failure được retry, payment failure release/compensate stock, restart không mất event.

**P1.4 Hoàn tất inventory reservation.** Truyền TTL đến domain/service/entity, worker giải phóng reservation hết hạn, validate qty > 0, thêm optimistic/pessimistic concurrency control. Acceptance: test TTL expiration, concurrent oversell, invalid quantity và rollback/failure event.

**P1.5 Sửa schema và DB config.** Đồng bộ Flyway locations với module migration; test migrations trên DB sạch và upgrade path; sửa table naming/mapping và tenant scoping. Acceptance: migration lên schema đúng, Hibernate validate pass, repository integration tests chứng minh tenant isolation và rollback.

**P1.6 Làm khớp API với baseline/UI.** Xác minh logout-to-request revocation qua browser, Gateway và shared Redis/PostgreSQL; bổ sung PostgreSQL proof cho Identity, rồi xử lý inventory item, payment/invoice/webhook, audit detail và reporting/reconciliation contracts. Cập nhật UI client theo contract nguồn chuẩn. Acceptance: contract tests cho 45 baseline endpoints và UI flow không còn gọi route 404/khác method.

### P2 — Độ tin cậy, quan sát và quality gates

**P2.1 Thêm integration/E2E tests.** Chạy auth→catalog→reserve→order→payment→audit/search bằng test DB/Kafka/ES hoặc testcontainers. Acceptance: pipeline lưu kết quả và chứng minh success/failure/compensation/idempotency/tenant isolation.

**P2.2 Khôi phục error handling.** Đảm bảo common advice/aspects được đăng ký tường minh; consumer lỗi không bị ack âm thầm; correlation/error schema nhất quán. Acceptance: test lỗi HTTP có status/error envelope ổn định; consumer failure retry hoặc DLT; audit aspect tạo record.

**P2.3 Bảo đảm ES/cache semantics.** Bật cache có chủ đích, định nghĩa key/eviction; dùng outbox/consumer hoặc reconciliation job cho ES và đo lag. Acceptance: test cache hit/evict và DB update cuối cùng phản ánh ở ES kể cả khi ES down tạm thời.

**P2.4 CI và static checks.** Thêm Maven test/build, frontend lint/test/audit policy, .NET build/test/format; cấu hình ESLint flat config và test suite. Acceptance: CI chạy trên clean checkout, fail với lỗi lint/test/dependency policy và báo coverage.

**P2.5 Observability.** Propagate trace/span context qua gateway, HTTP, Kafka; metrics/health readiness/exporters và dashboards scrape đúng service. Acceptance: E2E trace có trace ID/span cho ít nhất order flow; Prometheus target up và alert/error correlation có test.

### P3 — Hoàn thiện developer/demo experience

**P3.1 Đồng bộ tài liệu và framework version.** Sửa startup paths, .NET version, port/route/Compose docs; gắn design claims với test evidence. Acceptance: người mới làm theo README trên checkout sạch có thể build/run demo.

**P3.2 Cải thiện UI dependency/bundle.** Thêm lockfile, cập nhật dependency có advisory, chia chunk hoặc lazy-load route nặng. Acceptance: install reproducible; audit có policy/exception rõ; bundle warning được xử lý hoặc giới hạn được đặt có căn cứ.

**P3.3 Bổ sung demo mode an toàn nếu cần.** Tách backend thật và mock bằng cấu hình rõ, bỏ password mặc định điền sẵn khỏi UI, không lưu SSO secret/client configuration nhạy cảm trong localStorage nếu không cần. Acceptance: demo offline hoạt động có chủ ý; production build luôn dùng API thật và không có credential mặc định.

## 16. Hướng dẫn thực hiện audit cho AI Coding Agent

Implementation bắt đầu từ baseline hiện có, không chỉ sinh plan. Source changes, tests/build và trạng thái từng acceptance criterion được ghi trong tracking files. Không xóa dữ liệu hoặc volume; không nâng trạng thái nếu thiếu test/integration/runtime evidence.

## 17. Prompt để yêu cầu AI audit repository

Yêu cầu audit gốc đã được thực hiện theo nội dung phiên làm việc. Báo cáo này là kết quả chính; remediation trong §15 chỉ là backlog đề xuất, chưa được áp dụng. Mọi hạng mục cần chạy stack hoặc test tích hợp được ghi NOT VERIFIED cho tới khi có runtime evidence.

## 18. Audit Evidence Log

### Repository/source evidence

- Requirements: bizledger-ui/FRequirement.md:1-15, 21-92, 96 trở đi.
- Java entrypoint files: bizledger/service-registry/src/main/java/com/overcode250204/serviceregistry/ServiceRegistryApplication.java:6; bizledger/config-server/src/main/java/com/overcode250204/configserver/ConfigServerApplication.java:6; bizledger/api-gateway-service/src/main/java/com/overcode250204/apigatewayservice/ApiGatewayServiceApplication.java:6; bizledger/identity-service/src/main/java/com/overcode250204/identityservice/IdentityServiceApplication.java:7-8; bizledger/catalog-service/src/main/java/com/overcode250204/catalogservice/CatalogServiceApplication.java:7-8; bizledger/inventory-service/src/main/java/com/overcode250204/inventoryservice/InventoryServiceApplication.java:6; bizledger/order-service/src/main/java/com/overcode250204/orderservice/OrderServiceApplication.java:6; bizledger/payment-service/src/main/java/com/overcode250204/paymentservice/PaymentServiceApplication.java:6; bizledger/audit-service/src/main/java/com/overcode250204/auditservice/AuditServiceApplication.java:6.
- Extended backlog: bizledger-ui/BizLedger-Extended-APIs.md:3-10.
- UI routes: bizledger-ui/src/App.tsx:40-58.
- UI API routing/mode/Gateway config: bizledger-ui/src/lib/mockApi.ts:70-100,119-201; route groups 250 trở đi; frontend tests at bizledger-ui/src/lib/mockApi.test.ts:1-111; lazy route config at bizledger-ui/src/App.tsx:1-70; `VITE_GATEWAY_URL` template at bizledger-ui/.env.example:1.
- Auth controller: bizledger/identity-service/src/main/java/com/overcode250204/identityservice/controller/AuthController.java:21,26,33. API key: bizledger/identity-service/src/main/java/com/overcode250204/identityservice/service/impl/ApiKeyService.java:53-76. Seeder: bizledger/identity-service/src/main/java/com/overcode250204/identityservice/config/DatabaseSeeder.java:65.
- OIDC validation: bizledger/identity-service/src/main/java/com/overcode250204/identityservice/util/OidcTokenValidator.java:46-51,72-73,90,104-169.
- Shared header auth: bizledger/common/src/main/java/com/overcode250204/common/security/InternalGatewayAuthenticationFilter.java:18-57.
- Gateway auth: bizledger/api-gateway-service/src/main/java/com/overcode250204/apigatewayservice/filter/AuthenticationFilter.java:25-33,57-114.
- Inventory reserve contract/failure transaction: bizledger/inventory-service/src/main/java/com/overcode250204/inventoryservice/controller/InventoryController.java:60-74; bizledger/inventory-service/src/main/java/com/overcode250204/inventoryservice/service/impl/InventoryServiceImpl.java:35-88.
- Scheduled outbox: bizledger/order-service/src/main/java/com/overcode250204/orderservice/outbox/OutboxPublisher.java:44; bizledger/inventory-service/src/main/java/com/overcode250204/inventoryservice/outbox/OutboxPublisher.java:43; bizledger/payment-service/src/main/java/com/overcode250204/paymentservice/outbox/OutboxPublisher.java:45.
- Order workflow/gRPC: bizledger/order-service/src/main/java/com/overcode250204/orderservice/controller/OrderController.java:60-66; bizledger/order-service/src/main/java/com/overcode250204/orderservice/service/impl/OrderService.java:41,72-77,137-138,161-163,184-206; gRPC target bizledger/config-server/src/main/resources/config-repo/order-service.yml:40.
- Schema mappings: bizledger/order-service/src/main/resources/migration/order/V1__init_order.sql:6,49-73; bizledger/order-service/src/main/java/com/overcode250204/orderservice/entity/Order.java:13; bizledger/order-service/src/main/java/com/overcode250204/orderservice/outbox/OutboxEvent.java:35.
- SignalR tenant/CORS: bizledger/notification-service/notification-service/NotificationHub.cs:7-18; Program.cs:34-43,90-93.
- Empty notification controller: bizledger/notification-service/notification-service/Controllers/NotificationController.cs:6-14. Hub/CORS: bizledger/notification-service/notification-service/NotificationHub.cs:7-18; Program.cs:34-43,90-93.
- Compose active/commented services: bizledger/infra/docker-compose.yml:1-225,226-447.
- Inventory-to-catalog dependency: bizledger/inventory-service/pom.xml:98-101.
- Secret locations: identity-service application.yaml:18; config-repo identity-service.yml:43; config-repo api-gateway-service.yml:456; gateway application.yaml:17.
- Seeder/UI default password: identity DatabaseSeeder.java:65; UI Login.tsx:17.
- Token storage/default login: bizledger-ui/src/store/authStore.ts:22-23,41-42,60-61,76-82; bizledger-ui/src/pages/auth/Login.tsx:17.
- Cache/search: bizledger/catalog-service/src/main/java/com/overcode250204/catalogservice/service/impl/ProductService.java:58,110,198; bizledger/catalog-service/src/main/java/com/overcode250204/catalogservice/service/impl/ProductSearchService.java:32-71; audit search bizledger/audit-service/src/main/java/com/overcode250204/auditservice/service/impl/AuditSearchService.java:93-98.
- Shared advice/aspects: bizledger/common/src/main/java/com/overcode250204/common/web/GlobalExceptionHandler.java:35; common/aspect/AuditLogAspect.java:31; common/aspect/IdempotentInboxAspect.java:46,53-87.
- Consumer event parsing/error handling: bizledger/inventory-service/src/main/java/com/overcode250204/inventoryservice/messaging/OrderEventConsumer.java:32-33,65; bizledger/order-service/src/main/java/com/overcode250204/orderservice/messaging/InventoryEventConsumer.java:30-31,53; bizledger/audit-service/src/main/java/com/overcode250204/auditservice/messaging/AuditConsumer.java:39-40,80-82.
- App scheduling entrypoints: order-service/OrderServiceApplication.java:6; inventory-service/InventoryServiceApplication.java:6; payment-service/PaymentServiceApplication.java:6; identity/catalog application classes enable scheduling at lines 7-8.

### Commands and observed results

| Command / working directory | Exit | Output/evidence |
|---|---:|---|
| mvn install -DskipTests, bizledger/common | 0 | common local artifact installed; tests skipped |
| mvn -B -ntp test, service-registry | 0 | 1 run, 1 pass |
| mvn -B -ntp test, config-server | 0 | 1 pass; log included TimeoutException |
| mvn -B -ntp test, api-gateway-service | 0 | 1 pass; log included TimeoutException |
| mvn -B -ntp test, identity-service | 1 | 1 test error; Config Server localhost:8888 connection refused / fail-fast |
| mvn -B -ntp test, catalog-service | 1 | 1 test error; Config Server localhost:8888 connection refused / fail-fast |
| mvn install -DskipTests, catalog-service | 0 | Installed for inventory dependency; tests skipped |
| mvn -B -ntp test, inventory-service | 1 | 1 test error; no suitable datasource/driver config |
| mvn -B -ntp test, order-service | 1 | Dependency com.overcode250204:bizledger-common:1.0.0 unresolved; no tests run |
| mvn -B -ntp test, payment-service | 1 | Same unresolved dependency; no tests run |
| mvn -B -ntp test, audit-service | 1 | Same unresolved dependency; no tests run |
| npm install --no-package-lock --no-save, bizledger-ui | 0 | 282 packages installed; no lockfile created; audit reported 10 advisories |
| npm run build, bizledger-ui | 0 | tsc/Vite build succeeded; 2214 modules; chunk >500 kB warning |
| npm run lint, bizledger-ui | 1 | ESLint 9 cannot find eslint.config.* |
| npm audit --no-package-lock, bizledger-ui | 1 | 10 advisories: 9 moderate, 1 high; dependency tree not locked |
| dotnet build notification-service\notification-service.csproj --nologo --verbosity minimal | 0 | net8.0; 0 warnings, 0 errors |
| dotnet test notification-service\notification-service.csproj --no-restore --nologo --verbosity minimal | 0 | No test cases/project |
| dotnet format notification-service\notification-service\notification-service.csproj --verify-no-changes --no-restore --verbosity quiet | 1 | Whitespace issue Program.cs:23 |
| dotnet build notification-service.slnx --nologo --verbosity minimal | 1 | Installed .NET SDK 8 does not recognize .slnx |
| docker compose config --quiet, bizledger/infra | 0 | Config parse succeeds with required environment-variable warnings |
| docker info --format '{{.ServerVersion}}' | 1 | Docker daemon named pipe unavailable; no runtime/Compose startup attempted |

