# 12 — Interview question bank (103 câu)

Ngân hàng câu hỏi luyện phỏng vấn Java Backend/Software Engineer, lấy BizLedger làm ví dụ. Câu trả lời mẫu tách **ngắn** (dùng khi mở đầu) và **đào sâu** (khi interviewer hỏi tiếp). Bằng chứng chỉ đường tới code đã kiểm tra; không suy ra rằng cấu hình đó đang được deploy hoặc chạy đúng. Các câu về nguyên lý chung dùng code làm case study, không khẳng định mọi nguyên lý đã được triển khai. Phần Ngắn là dàn ý để nói trong 30–60 giây; phần Đào sâu là các ý để mở rộng trong 2–3 phút khi được hỏi tiếp.

## 1. Project overview

### Q01. Hãy giới thiệu BizLedger trong 60 giây. *(Junior–Senior)*
- **Kiểm tra:** Tóm lược domain, kiến trúc, flow và mức độ trung thực với code.
- **Ngắn:** BizLedger là backend quản lý catalog, tồn kho, đơn hàng và thanh toán theo tenant. Java Spring Boot chia thành các service; Gateway và Kafka hỗ trợ định tuyến và xử lý bất đồng bộ. Notification viết bằng .NET.
- **Đào sâu:** Luồng quan trọng là tạo draft order, submit để chờ kiểm tra tồn kho, cập nhật trạng thái qua event, rồi tạo invoice/payment. Đây là kiến trúc thể hiện trong source; Compose hiện chỉ bật infrastructure, nên tôi không tuyên bố cả hệ thống đang khởi động end-to-end.
- **Bằng chứng:** `order-service/.../OrderController.java`, `OrderService.java`; `inventory-service/.../OrderEventConsumer.java`; `payment-service/.../OrderApprovedConsumer.java`; `infra/docker-compose.yml`.
- **Hỏi tiếp:** Phần nào bạn trực tiếp xây dựng? Service nào là nguồn sự thật cho trạng thái đơn?
- **Tránh:** Nói mọi service đều deploy được, hoặc tự nhận đóng góp chưa có căn cứ.

### Q02. Vì sao chọn BizLedger để trình bày khi phỏng vấn? *(Level: Junior)*
- **Kiểm tra:** Khả năng chọn một câu chuyện kỹ thuật cụ thể và nêu giới hạn.
- **Ngắn:** Dự án có nhiều chủ đề backend thực tế: tenant isolation, Kafka, outbox, Saga, JWT và vận hành đa service.
- **Đào sâu:** Giá trị học tập là có thể đối chiếu ý tưởng kiến trúc với cách code hiện thực và các phần còn hở. Tôi sẽ trình bày cả luồng đã có lẫn giới hạn, ví dụ scheduler outbox chưa được bật ở một số service.
- **Bằng chứng:** `04_SAGA_PATTERN.md`, `05_TRANSACTIONAL_OUTBOX.md`, `08_SECURITY_AND_MULTITENANCY.md`; source được dẫn trong `14_SOURCE_CODE_EVIDENCE.md`.
- **Hỏi tiếp:** Bạn sẽ ưu tiên cải thiện gì nếu nhận ownership?
- **Tránh:** Biến danh sách công nghệ thành thành tích cá nhân.

### Q03. BizLedger có những service/module nào thực sự? *(Level: Junior)*
- **Kiểm tra:** Đọc repository thay vì lặp lại README.
- **Ngắn:** Gateway, Identity, Catalog, Inventory, Order, Payment, Audit, Notification (.NET), Config Server, Service Registry và common.
- **Đào sâu:** Bên cạnh app service còn có `infra` với Postgres, Kafka, Redis, MongoDB, Elasticsearch, Prometheus và Zipkin. Một số module hoặc service được nhắc trong config/README không có app implementation tương ứng, như reporting.
- **Bằng chứng:** Thư mục root; `infra/docker-compose.yml`; `infra/postgres/init-databases.sql`; solution/project .NET.
- **Hỏi tiếp:** Module nào sở hữu dữ liệu nào?
- **Tránh:** Gọi database hoặc topic là một microservice.

### Q04. Mô tả một request tạo và submit order. *(Level: Junior)*
- **Kiểm tra:** Trace luồng HTTP và bất đồng bộ.
- **Ngắn:** API tạo draft; client gọi submit riêng. Order chuyển sang trạng thái chờ xử lý và ghi event vào outbox để inventory kiểm tra.
- **Đào sâu:** Khi tạo line item, Order gọi đồng bộ Product qua gRPC; trong repo chưa thấy gRPC server/proto nên endpoint thực tế cần xác minh. Submit ghi trạng thái/outbox trong service transaction. Kafka consumer inventory xử lý event, nhưng kết quả cuối còn phụ thuộc publisher, consumer và callback chạy được.
- **Bằng chứng:** `order-service/.../OrderController.java`, `OrderService.java`; `inventory-service/.../OrderEventConsumer.java`; config gateway active ở `config-server/.../api-gateway-service.yml`.
- **Hỏi tiếp:** Nếu catalog gRPC timeout thì sao? Event nào đưa order sang APPROVED?
- **Tránh:** Mô tả một endpoint submit duy nhất hoặc khẳng định có gRPC server trong repo.

### Q05. README và source khác nhau ở điểm nào đáng kể? *(Level: Junior)*
- **Kiểm tra:** Tư duy xác minh và giao tiếp rủi ro.
- **Ngắn:** Có chênh lệch về đường dẫn, stack/deployment, database Audit, rate limit Gateway, route notification và trạng thái triển khai service.
- **Đào sâu:** README ghi .NET 8/EF nhưng project target net8 và dùng MongoDB.Driver; Audit code dùng Mongo; app stanzas Compose đang comment; Gateway có active routes nhưng Redis limiter chưa được cấu hình. Tôi sẽ dùng code/config/migration làm bằng chứng chính.
- **Bằng chứng:** `README.md`; `notification-service/*.csproj`, `Program.cs`; `audit-service/...`; `infra/docker-compose.yml`; `GatewayConfig.java`.
- **Hỏi tiếp:** Bạn sẽ xử lý tài liệu lệch source như thế nào?
- **Tránh:** Xem tài liệu cũ là bằng chứng runtime.

## 2. Java và Spring

### Q06. Spring quản lý dependency trong service này như thế nào? *(Level: Mid)*
- **Kiểm tra:** IoC, dependency injection, wiring thực tế.
- **Ngắn:** Các component được Spring tạo qua stereotype/configuration rồi inject vào controller, service, repository và consumer.
- **Đào sâu:** Điều đó tạo ranh giới rõ để thay adapter hoặc test từng lớp. Tuy nhiên component ở `common` không tự động được bảo đảm quét vì package nằm ngoài package root của từng app; cần kiểm tra explicit import/autoconfiguration.
- **Bằng chứng:** `*ServiceApplication.java`; ví dụ `ProductController`, `ProductService`, `ProductRepository`; `common/.../IdempotentInboxAspect.java`.
- **Hỏi tiếp:** Bean nào được tạo bởi component scan, bean nào qua `@Bean`?
- **Tránh:** Giả định code trong common chắc chắn được wire chỉ vì dependency có mặt.

### Q07. `@Transactional` đảm bảo điều gì ở Inventory? *(Level: Mid)*
- **Kiểm tra:** Transaction boundary và rollback semantics.
- **Ngắn:** Nó gom các thay đổi DB tham gia cùng transaction manager vào một transaction cục bộ.
- **Đào sâu:** Nó không bao trùm Kafka hay database của service khác. Trong `reserveStock`, nhánh lỗi ghi outbox rồi rethrow trong cùng transaction; theo semantics rollback thông thường, bản ghi lỗi đó cũng bị rollback.
- **Bằng chứng:** `InventoryServiceImpl.reserveStock`; `OutboxHelper`; `OutboxPublisher`.
- **Hỏi tiếp:** Làm sao giữ failure record khi business transaction phải rollback?
- **Tránh:** Nói `@Transactional` tạo distributed transaction.

### Q08. Vì sao chia Controller, Service, Repository? *(Level: Mid)*
- **Kiểm tra:** Separation of concerns và khả năng duy trì.
- **Ngắn:** Controller chuyển HTTP thành use case; service xử lý nghiệp vụ; repository đóng gói truy cập dữ liệu.
- **Đào sâu:** Ví dụ tạo product đi từ controller sang `ProductService.createProduct`, lưu relational data, đồng bộ ES best-effort và ghi event outbox. Bằng chứng luồng gọi giúp xác định nơi đặt transaction và lỗi.
- **Bằng chứng:** `catalog-service/.../ProductController.java`, `ProductService.java`, `ProductRepository.java`, `ProductSearchService.java`.
- **Hỏi tiếp:** Logic validation nào ở boundary, logic nào trong domain service?
- **Tránh:** Để controller thao tác repository và chứa toàn bộ nghiệp vụ.

### Q09. Khi nào dùng DTO thay vì trả JPA entity? *(Level: Mid)*
- **Kiểm tra:** API boundary và persistence coupling.
- **Ngắn:** DTO giữ contract API độc lập với schema và tránh lộ field nội bộ.
- **Đào sâu:** Có thể validate input, kiểm soát tenant/permission metadata và thay đổi response mà không kéo theo entity relation/lazy-loading. Cần mapping tường minh để không vô tình expose dữ liệu nhạy cảm.
- **Bằng chứng:** DTO/controller ở `catalog-service/.../dto`, `order-service/.../dto`; entity tương ứng trong `entity`.
- **Hỏi tiếp:** Bạn xử lý versioning và backward compatibility ra sao?
- **Tránh:** Dùng entity làm DTO vì “đỡ viết mapper”.

### Q10. Spring Security được áp dụng giữa Identity và downstream ra sao? *(Level: Mid)*
- **Kiểm tra:** Hiểu boundary bảo mật, không chỉ annotation.
- **Ngắn:** Identity parse JWT; Gateway cũng xác minh token rồi forward identity headers; common filter downstream đọc các header đó.
- **Đào sâu:** Shared filter tin `X-User-Id`, `X-Tenant-Id`, roles và permissions mà không có chữ ký nội bộ. Vì vậy cần bảo vệ đường mạng để chỉ Gateway gọi downstream, hoặc ký/xác thực assertion nội bộ; nếu service lộ trực tiếp, header spoofing là rủi ro.
- **Bằng chứng:** `identity-service/.../JwtAuthenticationFilter.java`; `api-gateway-service/.../AuthenticationFilter.java`; `common/.../InternalGatewayAuthenticationFilter.java`.
- **Hỏi tiếp:** mTLS hoặc signed internal token thay đổi trust boundary thế nào?
- **Tránh:** Cho rằng JWT ở Gateway đủ bảo vệ service gọi trực tiếp.

## 3. OOP, SOLID và design patterns

### Q11. Nêu một ví dụ về Single Responsibility trong code. *(Level: Mid)*
- **Kiểm tra:** Áp dụng nguyên lý vào code cụ thể.
- **Ngắn:** Controller nhận request, service điều phối nghiệp vụ, repository làm persistence.
- **Đào sâu:** `ProductSearchService` tập trung adapter Elasticsearch trong khi `ProductService` điều phối tạo/sửa sản phẩm. Ranh giới chưa hoàn hảo vì product service còn điều phối nhiều side effect; cần cân bằng abstraction với nhu cầu thực tế.
- **Bằng chứng:** `catalog-service/.../ProductService.java`; `ProductSearchService.java`.
- **Hỏi tiếp:** Khi nào tách search index thành consumer riêng?
- **Tránh:** Khẳng định mọi class chỉ có đúng một lý do thay đổi.

### Q12. Dependency Inversion xuất hiện ở đâu, và có thể cải thiện chỗ nào? *(Level: Mid)*
- **Kiểm tra:** Tách policy khỏi adapter.
- **Ngắn:** Repository interface giúp service không phụ thuộc trực tiếp vào chi tiết SQL provider.
- **Đào sâu:** Nhưng Order gọi Product qua một gRPC client/địa chỉ hardcode (`static://localhost:9090`), và không thấy abstraction/adaptor server trong repo. Có thể đặt port cho product lookup, inject adapter theo môi trường và khai báo timeout/retry rõ ràng.
- **Bằng chứng:** `order-service/.../OrderService.java`; `ProductRepository`/`OrderRepository`.
- **Hỏi tiếp:** Port này thuộc domain hay application layer?
- **Tránh:** Dùng interface khắp nơi mà không tạo ranh giới hữu ích.

### Q13. Outbox là ví dụ của pattern nào? *(Level: Mid)*
- **Kiểm tra:** Pattern nhận diện đúng và phân biệt implementation.
- **Ngắn:** Transactional Outbox là pattern tích hợp để lưu business change và message record cùng DB transaction.
- **Đào sâu:** Publisher riêng poll bảng outbox và gửi Kafka. Đây là poller, không phải CDC/Debezium; delivery thực tế ít nhất một lần khi worker được bật và cần consumer idempotent.
- **Bằng chứng:** `catalog-service/.../OutboxHelper.java`, `OutboxPublisher.java`; các bản tương tự ở Inventory/Order/Payment.
- **Hỏi tiếp:** Polling và CDC khác nhau về latency/ops thế nào?
- **Tránh:** Nói pattern tự đảm bảo exactly-once.

### Q14. Consumer inbox thể hiện pattern gì? *(Level: Mid)*
- **Kiểm tra:** Idempotent consumer và giới hạn giao dịch.
- **Ngắn:** Inbox lưu message ID đã xử lý để nhận diện delivery lặp.
- **Đào sâu:** Aspect hiện query count, chạy business method rồi insert ID; correctness phụ thuộc unique constraint, transaction scope và aspect được wire. Một số consumer truyền `String message` trong khi annotation expression tham chiếu `payload.eventId()`.
- **Bằng chứng:** `common/.../IdempotentInboxAspect.java`; `inventory-service/.../OrderEventConsumer.java`; migrations từng service.
- **Hỏi tiếp:** Làm sao tránh race giữa hai consumer xử lý cùng event?
- **Tránh:** Cho rằng annotation tự có hiệu lực nếu aspect chưa được scan.

### Q15. Strategy pattern có phù hợp cho payment provider không? *(Level: Mid)*
- **Kiểm tra:** Thiết kế mở rộng có căn cứ.
- **Ngắn:** Có, nếu có nhiều provider hoặc quy tắc thanh toán thay đổi độc lập.
- **Đào sâu:** Source hiện chưa gọi provider; API ghi transaction `SUCCESS` trực tiếp. Có thể định nghĩa `PaymentProvider` với adapter theo gateway, nhưng cần thêm trạng thái pending/failed, idempotency key, xác minh webhook và ledger trước khi lựa chọn abstraction.
- **Bằng chứng:** `payment-service/.../PaymentService.java`; `PaymentController.java`.
- **Hỏi tiếp:** Làm sao chống retry tạo charge hai lần?
- **Tránh:** Trình bày Strategy như tính năng đã tồn tại.

## 4. Microservices

### Q16. Vì sao chọn microservices cho BizLedger? *(Level: Senior)*
- **Kiểm tra:** Động cơ kiến trúc và trade-off.
- **Ngắn:** Domain catalog, inventory, order, payment có thể cần ownership và scale riêng.
- **Đào sâu:** Đổi lại là network failure, eventual consistency, schema/version coordination, observability và triển khai phức tạp hơn. Repository cho thấy ranh giới service, nhưng Compose hiện chưa deploy các app cùng nhau; cần chứng minh nhu cầu tổ chức/scale trước khi gọi đây là lựa chọn tối ưu.
- **Bằng chứng:** Service folders; `infra/docker-compose.yml`.
- **Hỏi tiếp:** Khi nào modular monolith tốt hơn?
- **Tránh:** Nói microservices luôn scale tốt hơn.

### Q17. Làm sao xác định service ownership? *(Level: Senior)*
- **Kiểm tra:** Bounded context và data ownership.
- **Ngắn:** Catalog sở hữu product, Inventory stock/reservation, Order lifecycle, Payment transaction/invoice.
- **Đào sâu:** Mỗi service có schema/database logic riêng, nên không nên query chéo database để thực hiện nghiệp vụ. API/event là contract; cần ownership rõ cho trạng thái và migration.
- **Bằng chứng:** entity/migration trong `catalog-service`, `inventory-service`, `order-service`, `payment-service`.
- **Hỏi tiếp:** Product price snapshot nên thuộc Order hay Catalog?
- **Tránh:** Cho phép service khác sửa bảng sở hữu.

### Q18. Hệ thống dùng sync và async giao tiếp khi nào? *(Level: Senior)*
- **Kiểm tra:** Đánh đổi latency/consistency.
- **Ngắn:** gRPC product lookup là synchronous; order/inventory/payment dùng Kafka event cho các bước sau submit.
- **Đào sâu:** Sync tiện lấy dữ liệu tức thời nhưng kéo availability/latency phụ thuộc; async tách thời gian xử lý và cho eventual consistency nhưng đòi hỏi retry, idempotency, observability và recovery.
- **Bằng chứng:** `order-service/.../OrderService.java`; Kafka listeners ở Inventory, Order, Payment.
- **Hỏi tiếp:** Dữ liệu nào cần đọc đồng bộ trước khi tạo order?
- **Tránh:** Dùng Kafka cho mọi truy vấn hoặc sync cho toàn bộ workflow.

### Q19. Database-per-service có được tuân thủ không? *(Level: Senior)*
- **Kiểm tra:** Physical database so với logical ownership.
- **Ngắn:** Có database/schema logic tách theo service, nhưng chúng cùng một Postgres container local.
- **Đào sâu:** Container chung giảm chi phí local nhưng không tạo failure isolation vật lý. Cần phân quyền credentials/schema riêng, backup/restore theo ownership và tránh cross-service FK.
- **Bằng chứng:** `infra/postgres/init-databases.sql`; datasource ở `config-server/.../config-repo/*-service.yml`.
- **Hỏi tiếp:** Tách sang cluster riêng có lợi và tốn gì?
- **Tránh:** Đồng nhất database riêng logic với cluster riêng.

### Q20. Microservices làm consistency khó hơn thế nào? *(Level: Senior)*
- **Kiểm tra:** Local transaction và distributed workflow.
- **Ngắn:** Mỗi service commit độc lập; Order, Inventory và Payment không có một ACID transaction chung.
- **Đào sâu:** Hệ thống dùng event và trạng thái trung gian để hội tụ. Nếu consumer/outbox/scheduler chưa chạy hoặc compensation không có, trạng thái có thể treo; cần retry, reconciliation và workflow observability.
- **Bằng chứng:** `OrderService.java`; `InventoryServiceImpl.java`; `PaymentService.java`; `04_SAGA_PATTERN.md`.
- **Hỏi tiếp:** Bạn định nghĩa invariant nào phải giữ mọi lúc?
- **Tránh:** Gọi “eventual consistency” là cách xử lý đầy đủ.

### Q21. Có service nào là single point of failure không? *(Level: Senior)*
- **Kiểm tra:** HA và mức độ deploy được chứng minh.
- **Ngắn:** Local config cho thấy single-node Kafka/registry và không có topology HA; deployment thật chưa được kiểm chứng.
- **Đào sâu:** Nếu các thành phần đó chỉ chạy một node, lỗi node làm giảm broker/registry availability. Compose hiện chủ yếu bật infra, nên tôi sẽ phân biệt cấu hình local nhìn thấy với production topology chưa có trong repo.
- **Bằng chứng:** `infra/docker-compose.yml`; `service-registry/.../application.yaml`; Kafka KRaft broker config.
- **Hỏi tiếp:** Kafka replication, Eureka peer nodes và config server HA sẽ thiết kế ra sao?
- **Tránh:** Khẳng định production có SPOF khi không có deployment manifest.

## 5. Gateway, service discovery và config

### Q22. Gateway làm gì trong BizLedger? *(Level: Senior)*
- **Kiểm tra:** Edge routing và security boundary.
- **Ngắn:** Gateway route request tới service, xác minh JWT và chuyển một số identity context headers.
- **Đào sâu:** Route definitions đang nằm trong Config Server repo và có route active cho nhiều service. Gateway giảm việc client biết topology, nhưng downstream vẫn phải xác thực request và hạn chế truy cập trực tiếp.
- **Bằng chứng:** `api-gateway-service/.../AuthenticationFilter.java`; `config-server/.../api-gateway-service.yml:233+`.
- **Hỏi tiếp:** Vì sao service vẫn cần authorization riêng?
- **Tránh:** Nói Gateway không có route hoặc là lớp bảo mật duy nhất.

### Q23. Gateway có Redis rate limiting không? *(Level: Senior)*
- **Kiểm tra:** Phân biệt dependency với feature đang chạy.
- **Ngắn:** Chưa thấy limiter được gắn vào route; chỉ thấy Redis dependency và KeyResolver.
- **Đào sâu:** `KeyResolver` chọn key không tự giới hạn request. Cần `RequestRateLimiter`/`RedisRateLimiter` hoặc filter tương đương, policy, quota và observability. Identity có token bucket riêng cho endpoint rate-limit response.
- **Bằng chứng:** `GatewayConfig.java`; active `api-gateway-service.yml`; `SsoMfaComplianceService.getRateLimit`.
- **Hỏi tiếp:** Key theo user, tenant hay API key?
- **Tránh:** Suy ra tính năng từ dependency trong POM.

### Q24. Eureka service discovery có tác dụng gì? *(Level: Senior)*
- **Kiểm tra:** Registry semantics và giới hạn.
- **Ngắn:** Service đăng ký endpoint; client có thể resolve logical service name thay vì hardcode host.
- **Đào sâu:** Repo có Eureka server và shared client config. Nhưng Compose không bật app stack đầy đủ, nên discovery path và readiness cần xác minh lúc runtime; registry đơn node cũng cần HA strategy.
- **Bằng chứng:** `service-registry/.../ServiceRegistryApplication.java`; shared `application.yml`; service POM/config.
- **Hỏi tiếp:** Eureka client cache xử lý registry outage ra sao?
- **Tránh:** Gọi registry là load balancer duy nhất.

### Q25. Config Server đang tải config từ đâu? *(Level: Senior)*
- **Kiểm tra:** Externalized configuration.
- **Ngắn:** Native profile đọc repository cấu hình nằm trên classpath trong Config Server.
- **Đào sâu:** Đây là config versioned cùng source, không phải Git backend riêng đang chạy. Service import Config Server optional; compose hiện không bật config server. Secret trong config cần chuyển sang secret manager/environment phù hợp.
- **Bằng chứng:** `config-server/src/main/resources/application.yaml`; `config-repo/*.yml`; `infra/docker-compose.yml`.
- **Hỏi tiếp:** Refresh config có an toàn với mọi property không?
- **Tránh:** Nói central config tự động reload mọi bean.

### Q26. Route notification hoạt động thế nào, và giới hạn ở đâu? *(Level: Senior)*
- **Kiểm tra:** Route resolution và compatibility giữa Java/.NET.
- **Ngắn:** Gateway YAML có `lb://notification-service`, nhưng .NET notification app không thấy Eureka client.
- **Đào sâu:** Nếu muốn route đó chạy, cần register/discover .NET service hoặc dùng endpoint tĩnh/sidecar/service mesh. Hub route và HTTP API cũng phải được ánh xạ rõ; Compose service hiện đang comment.
- **Bằng chứng:** `config-repo/api-gateway-service.yml`; `notification-service/Program.cs`, `.csproj`; `infra/docker-compose.yml`.
- **Hỏi tiếp:** Bạn sẽ tích hợp C# vào discovery thế nào?
- **Tránh:** Giả định prefix `lb://` tự tìm được mọi container.

## 6. Kafka và event-driven

### Q27. Event envelope có những field gì và tại sao? *(Level: Senior)*
- **Kiểm tra:** Event contract và evolution.
- **Ngắn:** Envelope có event ID, type, version, time, source, trace, tenant và data.
- **Đào sâu:** ID hỗ trợ dedupe; version hỗ trợ schema evolution; tenant/trace hỗ trợ routing/observability. Consumer cần tolerate unknown fields, validate schema và không phụ thuộc vào implementation class serialization.
- **Bằng chứng:** `common/.../EventEnvelope.java`; .NET event model/JSON attributes.
- **Hỏi tiếp:** Khi event version đổi thì tương thích thế nào?
- **Tránh:** Đặt entity JPA trực tiếp làm event contract.

### Q28. Kafka producer key hiện nay đảm bảo thứ tự theo order không? *(Level: Senior)*
- **Kiểm tra:** Partition ordering.
- **Ngắn:** Outbox publisher dùng event ID làm key, nên không bảo đảm mọi event cùng order vào cùng partition.
- **Đào sâu:** Kafka chỉ giữ thứ tự trong một partition. Để có per-order ordering cần key theo aggregate/order ID, rồi vẫn cần xử lý duplicate và event đến trễ ở consumer.
- **Bằng chứng:** module `OutboxPublisher`/`EventEnvelope`; `infra/docker-compose.yml` topic partitions.
- **Hỏi tiếp:** Thay đổi key có tác động gì khi tăng partition?
- **Tránh:** Nói Kafka giữ global order giữa mọi partition.

### Q29. Consumer xử lý duplicate như thế nào? *(Level: Senior)*
- **Kiểm tra:** At-least-once, idempotency.
- **Ngắn:** Inbox aspect định dùng event ID để bỏ qua message đã ghi nhận.
- **Đào sâu:** Cần xác minh aspect được wire, biểu thức event ID khớp parameter, bảng/unique constraint và transaction bao quanh business effect. Hiện các điểm này chưa đồng nhất; do đó không tuyên bố exactly-once.
- **Bằng chứng:** `common/.../IdempotentInboxAspect.java`; `OrderEventConsumer.java`; các migration inbox.
- **Hỏi tiếp:** Nếu side effect ở provider ngoài DB thì idempotency ở đâu?
- **Tránh:** Dựa riêng vào Kafka offset để loại duplicate business event.

### Q30. Consumer exception hiện được xử lý thế nào? *(Level: Senior)*
- **Kiểm tra:** Retry, ack và poison message.
- **Ngắn:** Nhiều listener catch exception, log rồi return; retry/DLT policy không được cấu hình rõ.
- **Đào sâu:** Khi exception bị nuốt, container có thể coi handler thành công và commit offset tùy ack mode. Cần xác minh container config, phân loại lỗi retryable, backoff, DLT và replay procedure.
- **Bằng chứng:** `OrderEventConsumer.java`; `OrderApprovedConsumer.java`; Kafka config classes.
- **Hỏi tiếp:** Làm sao tránh retry vô hạn message không hợp lệ?
- **Tránh:** Cho rằng topic DLT trong Compose đồng nghĩa message tự được chuyển tới đó.

### Q31. Làm sao giữ schema event tương thích giữa Java và C#? *(Level: Senior)*
- **Kiểm tra:** Cross-language serialization contract.
- **Ngắn:** Dùng field JSON ổn định, version rõ và contract test/schema registry.
- **Đào sâu:** Java envelope và .NET JSON attributes phải thống nhất casing, timestamp, enum/type, nullability và event version. Repo có mô hình tương ứng nhưng không thấy schema registry enforcement.
- **Bằng chứng:** `common/.../EventEnvelope.java`; notification-service event records/models.
- **Hỏi tiếp:** Bạn xử lý field rename/add/remove thế nào?
- **Tránh:** Phụ thuộc vào tên class hoặc default serializer riêng của một ngôn ngữ.

### Q32. Vì sao consumer C# ghi inbox trước notification? *(Level: Senior)*
- **Kiểm tra:** Crash window trong side effects nhiều bước.
- **Ngắn:** Notification consumer lưu event ID trong Mongo rồi mới tạo notification; crash giữa hai bước có thể mất thông báo.
- **Đào sâu:** Retry sau đó thấy inbox duplicate và bỏ qua, dù side effect chưa xảy ra. Có thể gộp inbox và notification vào cùng Mongo transaction nếu topology hỗ trợ, hoặc dùng state machine/outbox để side effect có thể retry.
- **Bằng chứng:** `notification-service/.../NotificationBackgroundService.cs` (consumer/inbox flow); `Program.cs` Mongo registration.
- **Hỏi tiếp:** Transaction Mongo cần replica set gì?
- **Tránh:** Gọi thứ tự inbox-first là tự động bảo đảm exactly-once.

## 7. Saga

### Q33. Saga giải quyết vấn đề gì? *(Level: Senior)*
- **Kiểm tra:** Distributed transaction fundamentals.
- **Ngắn:** Saga điều phối các local transaction qua service và bù trừ khi workflow không hoàn tất.
- **Đào sâu:** Không có một ACID transaction bao phủ nhiều database; mỗi bước commit riêng nên có trạng thái trung gian. Saga chấp nhận eventual consistency và đòi hỏi retry, idempotency, timeout, compensation và recovery.
- **Bằng chứng:** Order/Inventory/Payment event handlers; `04_SAGA_PATTERN.md`.
- **Hỏi tiếp:** Invariant nào không thể eventual-consistent?
- **Tránh:** Mô tả compensation như rollback vật lý của transaction cũ.

### Q34. BizLedger dùng orchestration hay choreography? *(Level: Senior)*
- **Kiểm tra:** Đọc workflow từ code.
- **Ngắn:** Nó là flow lai: Order điều phối trạng thái nghiệp vụ, còn các participant phản ứng qua Kafka; chưa có Saga engine/state table rõ.
- **Đào sâu:** Order phát yêu cầu approval và cập nhật trạng thái khi nhận callback/event. Không thấy workflow runtime hoặc persistent saga instance độc lập. Gọi là “orchestration-style coordinator” chính xác hơn khẳng định orchestration hoàn chỉnh.
- **Bằng chứng:** `OrderService.java`; `OrderEventConsumer.java`; `OrderApprovedConsumer.java`.
- **Hỏi tiếp:** Khi nào chuyển sang workflow engine?
- **Tránh:** Gắn nhãn pattern chỉ vì có service Order.

### Q35. Trace luồng submit order trong Saga. *(Level: Senior)*
- **Kiểm tra:** Thứ tự event và state transition.
- **Ngắn:** Submit đổi order sang pending và ghi approval event; Inventory nhận, reserve stock và phát kết quả; Order cập nhật trạng thái.
- **Đào sâu:** Event phát qua outbox nếu publisher chạy. Sau `order.approved`, Payment tiêu thụ để tạo invoice. Scheduler chưa bật ở nhiều publisher, nên sequence này mô tả intended code flow chứ không xác nhận runtime end-to-end.
- **Bằng chứng:** `OrderService.submitOrder`; `InventoryServiceImpl.reserveStock`; `OrderEventConsumer`; `PaymentService.createInvoice`.
- **Hỏi tiếp:** Order có persistent saga state và timeout recovery không?
- **Tránh:** Bỏ qua điều kiện publisher scheduler.

### Q36. Compensation nào được triển khai? *(Level: Senior)*
- **Kiểm tra:** Compensating action thực tế.
- **Ngắn:** Có release reservation khi order cancelled; khả năng bù trừ thanh toán và mọi nhánh lỗi chưa đầy đủ.
- **Đào sâu:** Inventory có `releaseStock`; payment refund chỉ đổi transaction status thành `REFUNDED`, chưa phản ánh ledger/provider. Compensation phải idempotent và có trạng thái riêng để retry.
- **Bằng chứng:** `InventoryServiceImpl.releaseStock`; `PaymentService.refund`.
- **Hỏi tiếp:** Compensation thất bại thì retry/reconcile ra sao?
- **Tránh:** Gọi update status là hoàn tiền thật.

### Q37. Inventory thiếu hàng thì order ra sao? *(Level: Senior)*
- **Kiểm tra:** Business failure và transaction rollback.
- **Ngắn:** Inventory bắt lỗi, cố ghi `inventory.reserve_failed` rồi rethrow; vì cùng transaction, event ghi lỗi có thể rollback cùng thay đổi.
- **Đào sâu:** Listener bắt exception và return, nên không rõ retry hoặc Order có được báo thất bại hay không. Cần có failure event ngoài transaction rollback boundary hoặc transaction riêng, và workflow timeout/reconciliation.
- **Bằng chứng:** `InventoryServiceImpl.reserveStock`; `OrderEventConsumer.consumeOrderEvents`.
- **Hỏi tiếp:** Làm sao báo lỗi đồng bộ cho client trong async workflow?
- **Tránh:** Nói order chắc chắn chuyển `APPROVAL_FAILED`.

### Q38. Vì sao không dùng 2PC cho order/inventory/payment? *(Level: Senior)*
- **Kiểm tra:** Trade-off giữa atomic commit và autonomy.
- **Ngắn:** 2PC cần coordinator và resource manager tham gia prepare/commit; cross-service Kafka/DB/provider khó tham gia và availability giảm khi coordinator lỗi.
- **Đào sâu:** Saga đổi atomicity toàn cục lấy local commit, eventual consistency và business compensation. Lựa chọn phụ thuộc invariant, latency và khả năng compensate; Saga không phải mặc định tốt hơn.
- **Bằng chứng:** Các transaction local trong `OrderService`, `InventoryServiceImpl`, `PaymentService`.
- **Hỏi tiếp:** Có bước nào cần giữ tiền trước approval không?
- **Tránh:** Nói 2PC không bao giờ dùng được.

## 8. Transactional Outbox

### Q39. Dual-write problem là gì? *(Level: Senior)*
- **Kiểm tra:** Atomicity giữa DB và broker.
- **Ngắn:** Lưu DB rồi gửi Kafka có thể thành công một bên và thất bại bên kia.
- **Đào sâu:** Nếu DB commit trước rồi process chết, event mất; nếu publish trước rồi DB rollback, consumer thấy sự kiện không hợp lệ. Outbox lưu intent trong cùng DB transaction với business update.
- **Bằng chứng:** `OutboxHelper` và `OutboxPublisher` trong Catalog/Inventory/Order/Payment.
- **Hỏi tiếp:** CDC giải quyết vấn đề nào khác polling?
- **Tránh:** Chỉ retry send mà bỏ qua cửa sổ crash.

### Q40. Outbox row được tạo ở đâu? *(Level: Senior)*
- **Kiểm tra:** Tìm transaction boundary cụ thể.
- **Ngắn:** Service ghi outbox cùng transaction khi thay đổi trạng thái hoặc nghiệp vụ cần phát event.
- **Đào sâu:** Ví dụ `OrderService.submitOrder` và Catalog product mutation gọi helper; publisher đọc bản ghi pending sau đó. Nếu outbox helper chạy ngoài transaction, atomicity mục tiêu mất.
- **Bằng chứng:** `OrderService.java`; `catalog-service/.../ProductService.java`; từng `OutboxHelper.java`.
- **Hỏi tiếp:** Làm sao chứng minh business row và outbox cùng transaction manager?
- **Tránh:** Giả định mọi event được lưu outbox.

### Q41. Outbox publisher poll và publish thế nào? *(Level: Senior)*
- **Kiểm tra:** Worker lifecycle và state transition.
- **Ngắn:** Scheduled publisher đọc pending rows, gửi Kafka rồi đánh dấu published; retry hữu hạn rồi failed.
- **Đào sâu:** `send(...).get()` chờ broker ack trước khi cập nhật trạng thái DB. Crash sau ack nhưng trước update có thể phát lại. Scheduling chỉ bật rõ trong Identity/Catalog app; các publisher khác cần kiểm tra.
- **Bằng chứng:** Các `OutboxPublisher.java`; `CatalogServiceApplication`; `IdentityServiceApplication`; Inventory/Order/Payment bootstrap.
- **Hỏi tiếp:** Làm sao đo backlog và replay FAILED?
- **Tránh:** Cho rằng mọi `@Scheduled` method tự hoạt động.

### Q42. Outbox đảm bảo delivery semantics nào? *(Level: Senior)*
- **Kiểm tra:** At-least-once so với exactly-once.
- **Ngắn:** Khi poller hoạt động, mô hình này thường at-least-once; consumer phải idempotent.
- **Đào sâu:** Ack Kafka rồi crash trước khi mark published tạo duplicate; không có transaction chung DB+Kafka. Exactly-once Kafka transaction cũng không tự atomically bao trùm DB của producer.
- **Bằng chứng:** `OutboxPublisher.publishPendingEvents`; inbox aspect.
- **Hỏi tiếp:** Duplicate side effect ngoài DB xử lý ra sao?
- **Tránh:** Hứa exactly-once end-to-end.

### Q43. Có race giữa nhiều OutboxPublisher không? *(Level: Senior)*
- **Kiểm tra:** Claiming/locking và concurrency.
- **Ngắn:** Có nguy cơ hai instance đọc cùng pending row vì chưa thấy claim lock hoặc `SKIP LOCKED`.
- **Đào sâu:** Khi scale worker, cần atomic claim (`FOR UPDATE SKIP LOCKED`, lease/status update) cùng transaction ngắn, rồi publish ngoài lock; idempotency vẫn cần để xử lý crash.
- **Bằng chứng:** local `OutboxRepository` và `OutboxPublisher` trong các service.
- **Hỏi tiếp:** Bạn xử lý lease hết hạn thế nào?
- **Tránh:** Tăng replica mà không điều chỉnh cách poll.

### Q44. Vì sao event key nên là aggregate ID? *(Level: Senior)*
- **Kiểm tra:** Ordering và partitioning.
- **Ngắn:** Key theo order ID đưa các event cùng order vào partition tương ứng và giữ thứ tự partition.
- **Đào sâu:** Event ID là key hiện tại; nó phân tán cùng order qua partition. Khi đổi partition count, mapping key-to-partition cũng có thể đổi; consumer vẫn cần version/sequence hoặc state transition guard nếu thứ tự nghiệp vụ quan trọng.
- **Bằng chứng:** `OutboxPublisher`; `EventEnvelope`; Kafka topic initializer.
- **Hỏi tiếp:** Có cần sequence number cho từng aggregate không?
- **Tránh:** Cho rằng cùng key đảm bảo order qua mọi topic.

## 9. Database và SQL

### Q45. Service ownership với database được tổ chức ra sao? *(Level: Mid)*
- **Kiểm tra:** Logical isolation và coupling.
- **Ngắn:** Các service dùng logical databases riêng trên cùng PostgreSQL container local; Audit/Notification dùng Mongo.
- **Đào sâu:** Chia logical DB giảm truy cập chéo nhưng cùng host là shared failure domain. Không nên đặt cross-service FK; trao đổi qua API/event.
- **Bằng chứng:** `infra/postgres/init-databases.sql`; datasource config; Audit Mongo repository; .NET `Program.cs`.
- **Hỏi tiếp:** Khi nào tách database cluster?
- **Tránh:** Nói mọi data nằm chung một schema.

### Q46. Bạn phát hiện schema drift giữa Order migration và entity thế nào? *(Level: Mid)*
- **Kiểm tra:** Migration-first discipline.
- **Ngắn:** So tên bảng/cột trong migration với `@Table`/`@Column`; Order migration dùng `orders`, entity map `"order"`.
- **Đào sâu:** `order_items`/`outbox_events` so với `order_item`/`outbox_event` cũng cần đối chiếu. `ddl-auto:update` có thể tạo thêm cấu trúc thay vì làm rõ drift; không chạy app để kiểm chứng trong phạm vi phân tích.
- **Bằng chứng:** `order-service/.../migration/order/V1__init_order.sql`; entity classes; config `ddl-auto`.
- **Hỏi tiếp:** Làm sao rollout migration an toàn?
- **Tránh:** Chạy production bằng `ddl-auto:update` như migration strategy.

### Q47. Inventory và Payment có lỗi cấu hình Flyway nào? *(Level: Mid)*
- **Kiểm tra:** Config/schema bootstrapping.
- **Ngắn:** Inventory config trỏ Flyway vào `classpath:migration/payment`; Payment Flyway bật nhưng không chỉ rõ path trong khi script nằm dưới `migration/payment`.
- **Đào sâu:** Đây là config/source observation, không phải kết quả startup đã xác nhận. Cần kiểm tra default locations theo resource layout và startup logs/DB migration history trước khi kết luận runtime.
- **Bằng chứng:** `config-repo/inventory-service.yml`, `payment-service.yml`; `src/main/resources/migration/*`.
- **Hỏi tiếp:** Flyway và Hibernate validate/update phối hợp thế nào?
- **Tránh:** Khẳng định chắc chắn schema lỗi mà chưa chạy service.

### Q48. Tenant isolation nên được thực hiện ở tầng nào? *(Level: Mid)*
- **Kiểm tra:** Defense in depth.
- **Ngắn:** Tenant phải được xác thực từ principal và áp dụng trong query/service; không tin tenant do client tự gửi.
- **Đào sâu:** Repo thường truyền `X-Tenant-Id` xuống service và filter tin header. Cần signed/authenticated context, tenant-qualified repository query, authorization, và test truy cập chéo tenant. Một số export/erasure query hiện lookup subject toàn cục.
- **Bằng chứng:** `InternalGatewayAuthenticationFilter`; repositories; `SsoMfaComplianceService` export/erasure.
- **Hỏi tiếp:** Row-level security PostgreSQL có bổ sung được gì?
- **Tránh:** Dựa duy nhất vào controller header hoặc frontend.

### Q49. Có optimistic locking/concurrency control cho stock không? *(Level: Mid)*
- **Kiểm tra:** Lost update và inventory invariant.
- **Ngắn:** Không thấy `@Version`, row lock hoặc `FOR UPDATE` rõ ràng; cần xem atomic update/constraint cụ thể.
- **Đào sâu:** Hai reservation cùng đọc tồn rồi trừ có thể oversell nếu cập nhật không conditional. Thiết kế có thể dùng conditional SQL `available >= qty`, version/lock hoặc reservation ledger với unique idempotency key.
- **Bằng chứng:** `InventoryServiceImpl.reserveStock`; `Stock` entity/repository; migration inventory.
- **Hỏi tiếp:** Chọn pessimistic hay optimistic lock theo contention nào?
- **Tránh:** Kết luận race chắc chắn xảy ra nếu chưa xem isolation/SQL thực tế.

### Q50. Vì sao nên phân trang danh sách lớn? *(Level: Mid)*
- **Kiểm tra:** Query scalability.
- **Ngắn:** Giới hạn memory, response size và database work; hỗ trợ latency ổn định.
- **Đào sâu:** Một số list/filter lấy toàn bộ rồi lọc trong Java. Dùng keyset pagination cho dữ liệu lớn có sort ổn định; thêm index theo tenant, trạng thái và sort key.
- **Bằng chứng:** Inventory query/filter services; catalog/product controllers; repository interfaces.
- **Hỏi tiếp:** Offset pagination suy giảm ở page sâu thế nào?
- **Tránh:** Trả collection vô hạn từ API.

## 10. Redis và caching

### Q51. Redis cache có đang hoạt động ở Catalog không? *(Level: Mid)*
- **Kiểm tra:** Cache configuration thực tế.
- **Ngắn:** Có `CacheManager` và `@Cacheable`, nhưng không tìm thấy `@EnableCaching`; activation chưa được chứng minh.
- **Đào sâu:** Cần kiểm tra auto-configuration/version/config runtime. Nếu bật, cần eviction khi product update, tenant-aware cache key, TTL và cache stampede handling.
- **Bằng chứng:** `catalog-service/.../RedisConfig.java`; `ProductService.getProducts/getProductById`; app bootstrap.
- **Hỏi tiếp:** Cache-aside hay write-through phù hợp?
- **Tránh:** Nói Redis đang cache chỉ vì có dependency.

### Q52. Cache key phải bao gồm tenant không? *(Level: Mid)*
- **Kiểm tra:** Data isolation trong cache.
- **Ngắn:** Có, nếu kết quả khác nhau theo tenant hoặc quyền truy cập.
- **Đào sâu:** Key chỉ chứa product ID có thể trả kết quả tenant khác nếu ID không globally unique hoặc query visibility khác nhau. Bao gồm tenant ID/filters trong key và invalidation; không đưa secret vào key.
- **Bằng chứng:** `ProductService` tenant query và cache annotations.
- **Hỏi tiếp:** Làm sao invalidate nhiều key sau update?
- **Tránh:** Dùng cùng namespace cache cho mọi tenant mà không chứng minh ID global.

## 11. Security, JWT và authorization

### Q53. JWT được kiểm tra ở những đâu? *(Level: Senior)*
- **Kiểm tra:** Token validation và ranh giới trust.
- **Ngắn:** Gateway và Identity đều parse JWT; downstream nhận identity qua header từ shared filter.
- **Đào sâu:** Identity parser yêu cầu issuer trong khi Gateway parser chủ yếu kiểm tra token/signature/expiry. Cần thống nhất issuer, audience, key rotation, clock skew và error behavior. **English:** “The gateway validates the bearer token and propagates identity context, while each service still needs an authenticated internal boundary.”
- **Bằng chứng:** `JwtTokenService.parseToken`; `AuthenticationFilter.apply`; `JwtAuthenticationFilter.doFilterInternal`.
- **Hỏi tiếp:** Khi signing key rotate, overlap key thế nào?
- **Tránh:** Nói chỉ một thành phần duy nhất xác minh token.

### Q54. RBAC và permission model nào đang dùng? *(Level: Senior)*
- **Kiểm tra:** Roles, authorities và enforcement.
- **Ngắn:** Identity đưa roles/permissions vào token; downstream controllers bảo vệ endpoint bằng authority.
- **Đào sâu:** Owner permission mặc định dùng dạng `product.manage`; controller dùng dạng `product:read`/`order:write`. Vocabulary mismatch có thể khiến quyền dự kiến không khớp. Chuẩn hóa permission catalog và test mapping end-to-end.
- **Bằng chứng:** `AuthService.DEFAULT_OWNER_PERMISSIONS`; `ProductController`; `OrderController`.
- **Hỏi tiếp:** Nên dùng role hay permission trong token?
- **Tránh:** Cho rằng role assignment bảo đảm controller authorization pass.

### Q55. Đăng ký tenant có điểm gì cần rà về authorization? *(Level: Senior)*
- **Kiểm tra:** Ownership và foreign key semantics.
- **Ngắn:** Luồng tạo owner rồi gán permission có vẻ truyền owner user ID vào tham số role ID.
- **Đào sâu:** Repository insert vào cột role_id; nếu vậy có thể FK failure hoặc gán sai. Cần xác minh ý định và dùng role ID đã tạo. SSO path có cách gán role/permission khác.
- **Bằng chứng:** `AuthService.registerTenant`; `UserRoleRepository.assignPermissionToRole`; migration identity.
- **Hỏi tiếp:** Làm sao bảo đảm transaction bao phủ tenant, user và grant?
- **Tránh:** Khẳng định user ID luôn bằng role ID.

### Q56. Làm sao bảo vệ multi-tenancy? *(Level: Senior)*
- **Kiểm tra:** Tenant context, query scoping và data leakage.
- **Ngắn:** Xác thực tenant trong principal, truyền context tin cậy, rồi lọc mọi query theo tenant. **English:** “Tenant isolation must be enforced by the service on every data access; a client-supplied tenant header is not authorization.”
- **Đào sâu:** Header forwarding hiện tạo trust boundary đáng kể; cần chặn đường truy cập trực tiếp, kiểm tra ownership tại repository/service và audit cross-tenant access. Export/erasure paths cần tenant-aware lookup.
- **Bằng chứng:** `InternalGatewayAuthenticationFilter`; Catalog/Inventory repositories; `SsoMfaComplianceService`.
- **Hỏi tiếp:** Làm sao test tenant A không đọc được tenant B?
- **Tránh:** Tin tenant ID chỉ vì nó nằm trong JWT/header.

### Q57. SSO token validator có rủi ro gì? *(Level: Senior)*
- **Kiểm tra:** OIDC validation đầy đủ.
- **Ngắn:** Có nhánh bypass signature và thiếu điều kiện reject rõ khi không tìm được JWKS key; kiểm tra expiry có điều kiện.
- **Đào sâu:** Cần bắt buộc signature, issuer chính xác, audience, expiry, key ID và thuật toán cho phép; cache JWKS có refresh/rotation. Không dùng mock bypass trong production.
- **Bằng chứng:** `OidcTokenValidator.parseAndValidateToken`; `getPublicKey`.
- **Hỏi tiếp:** JWKS endpoint tạm down thì fail closed hay dùng cache?
- **Tránh:** Gọi token OIDC hợp lệ chỉ vì parse được claims.

### Q58. MFA đã được enforce ở login chưa? *(Level: Senior)*
- **Kiểm tra:** Enrollment so với authentication enforcement.
- **Ngắn:** Có enrollment/verify TOTP, nhưng login thường không thấy yêu cầu MFA khi user bật MFA.
- **Đào sâu:** Secret TOTP còn được lưu dạng plain trong code path được xem. Enforcement cần bước challenge sau password, recovery codes, rate limiting, encrypted secret storage và audit.
- **Bằng chứng:** `SsoMfaComplianceService.enrollMfa/verifyMfa`; `AuthService.login`; migration identity.
- **Hỏi tiếp:** Làm sao tránh brute-force TOTP?
- **Tránh:** Đồng nhất có API enroll với MFA đã bảo vệ login.

### Q59. Vì sao API key chưa được coi là authentication? *(Level: Senior)*
- **Kiểm tra:** Data model vs enforcement.
- **Ngắn:** Có CRUD/storage cho API key nhưng chưa tìm thấy inbound API-key authentication filter.
- **Đào sâu:** Cần xác minh hashing-at-rest, scope, tenant binding, rotation, expiry, revoke và constant-time comparison trước khi cho key truy cập API.
- **Bằng chứng:** identity API key entity/controller/repository; filter/security config.
- **Hỏi tiếp:** Lưu hash key có thể validate request thế nào?
- **Tránh:** Nói tính năng auth đã hoàn chỉnh chỉ vì bảng tồn tại.

## 12. Distributed systems

### Q60. Eventual consistency có nghĩa gì ở đây? *(Level: Senior)*
- **Kiểm tra:** Trạng thái trung gian và convergence.
- **Ngắn:** Order có thể ở trạng thái chờ trong khi Inventory và Payment xử lý độc lập.
- **Đào sâu:** Hệ thống chỉ hội tụ nếu event được publish/consume, lỗi được retry hoặc bù và workflow có timeout/reconciliation. “Eventual” là giả định liveness, không phải bảo đảm tự động.
- **Bằng chứng:** Order status transitions; Inventory/Payment listeners; outbox publishers.
- **Hỏi tiếp:** Client theo dõi order progress bằng polling hay push?
- **Tránh:** Gọi mọi trạng thái bất nhất là eventual consistency có kiểm soát.

### Q61. Bạn chọn timeout và retry cho service call thế nào? *(Level: Senior)*
- **Kiểm tra:** Latency budget và retry safety.
- **Ngắn:** Đặt timeout hữu hạn theo SLA, retry chỉ lỗi transient và chỉ cho thao tác idempotent.
- **Đào sâu:** Exponential backoff với jitter, retry budget, circuit breaker và bulkhead ngăn khuếch đại tải. gRPC Product lookup cần deadline; chưa thấy resilience policy cụ thể trong code.
- **Bằng chứng:** `OrderService` gRPC lookup; HTTP/gRPC configuration classes.
- **Hỏi tiếp:** Retry POST tạo payment có nguy cơ gì?
- **Tránh:** Retry vô hạn hoặc nhân retry ở nhiều tầng.

### Q62. Kafka bị down thì hệ thống xử lý thế nào? *(Level: Senior)*
- **Kiểm tra:** Broker outage, buffering và recovery.
- **Ngắn:** Business transaction có thể ghi outbox, rồi publisher chờ broker phục hồi nếu worker tiếp tục retry. **English:** “The outbox preserves the intent in the service database; delivery resumes after Kafka recovers, provided the publisher is running and retries are configured.”
- **Đào sâu:** Cần xác minh scheduler, retry/failure status, backlog limits, disk capacity và alert. Hiện một số scheduler chưa bật và retry policy không đồng nhất.
- **Bằng chứng:** module `OutboxPublisher`; `@EnableScheduling` app classes; Kafka config/Compose.
- **Hỏi tiếp:** Khi backlog lớn, ưu tiên drain hay serve traffic?
- **Tránh:** Giả sử broker outage không ảnh hưởng latency/storage.

### Q63. Backpressure và overload được quản lý thế nào? *(Level: Senior)*
- **Kiểm tra:** Capacity protection.
- **Ngắn:** Hạn chế concurrency, bound queues, pause consumption, quota và shed load có kiểm soát.
- **Đào sâu:** Kafka lag là buffer hữu hạn theo retention/disk; consumer không nên kéo quá khả năng DB. API cần per-tenant rate limits và bounded thread pools. Repo có Kafka/Redis dependencies nhưng chưa có rate limiter Gateway được wire.
- **Bằng chứng:** `infra/docker-compose.yml`; `GatewayConfig`; Kafka listener configs.
- **Hỏi tiếp:** Từ metric nào quyết định tăng consumer?
- **Tránh:** Tăng concurrency nếu partition count không đủ.

### Q64. Vì sao “exactly-once” khó end-to-end? *(Level: Senior)*
- **Kiểm tra:** Scope của transactional guarantees.
- **Ngắn:** Kafka exactly-once không bao trùm tự động external DB hoặc payment provider.
- **Đào sâu:** Producer/outbox, broker, consumer side effect và offset commit là nhiều failure boundary. Thực tế thường thiết kế at-least-once plus idempotent business operation, unique key và reconciliation.
- **Bằng chứng:** `OutboxPublisher`; `IdempotentInboxAspect`; payment endpoint/service.
- **Hỏi tiếp:** Idempotency key nên gắn với command hay event?
- **Tránh:** Đánh đồng “một lần xử lý” với “một lần giao message”.

## 13. Concurrency

### Q65. Hai request cùng tạo order có thể gây gì? *(Level: Senior)*
- **Kiểm tra:** Duplicate submission và idempotency.
- **Ngắn:** Có thể tạo hai order nếu không có client idempotency key hoặc uniqueness guard.
- **Đào sâu:** Cần define key scope theo tenant/user, lưu kết quả request atomically và trả lại cùng order khi retry. Event consumer cũng phải idempotent để tránh reserve lặp.
- **Bằng chứng:** `OrderController.createOrder`; `OrderService.createOrder`; order migrations.
- **Hỏi tiếp:** TTL và retention của idempotency record là bao lâu?
- **Tránh:** Dùng event dedupe thay cho HTTP command dedupe.

### Q66. Làm sao ngăn overselling stock? *(Level: Senior)*
- **Kiểm tra:** Atomic invariant dưới concurrent transactions.
- **Ngắn:** Trừ tồn bằng conditional atomic update hoặc reservation lock/ledger; kiểm tra affected row count.
- **Đào sâu:** Có thể dùng version column hoặc `SELECT FOR UPDATE`, kết hợp idempotent reservation ID và unique constraint. Chọn theo contention/throughput và test concurrent reservations.
- **Bằng chứng:** `InventoryServiceImpl.reserveStock`; stock/reservation repositories and migration.
- **Hỏi tiếp:** Reservation TTL hết hạn thì release thế nào an toàn?
- **Tránh:** Đọc rồi trừ bằng hai statement không có guard.

### Q67. Isolation level nào cần thiết cho reserve? *(Level: Senior)*
- **Kiểm tra:** Database isolation trade-off.
- **Ngắn:** Không nên chọn isolation cao hơn mức cần; invariant cần được enforce atomically.
- **Đào sâu:** Read committed cộng conditional update/row lock thường đủ cho stock counter. Serializable có chi phí abort/retry; constraint là lớp bảo vệ cuối. Phải xem transaction manager/config DB thật trước khi kết luận.
- **Bằng chứng:** `InventoryServiceImpl`; datasource config; inventory migration.
- **Hỏi tiếp:** Phantom read có ảnh hưởng query nào?
- **Tránh:** Cho rằng serializable luôn là lựa chọn an toàn nhất về throughput.

### Q68. Có thể tăng số Outbox worker bằng cách nào? *(Level: Senior)*
- **Kiểm tra:** Work claiming và parallelism.
- **Ngắn:** Claim batch atomically, dùng `SKIP LOCKED`/lease và phân chia workload.
- **Đào sâu:** Marking claim cần có lease timeout cho worker chết; publish ngoài transaction lock lâu; unique event ID và consumer idempotency vẫn giữ. Theo dõi age/backlog, không chỉ số lượng row.
- **Bằng chứng:** service `OutboxRepository`, `OutboxPublisher`, outbox migrations.
- **Hỏi tiếp:** Làm sao tránh starvation của row cũ?
- **Tránh:** Nhiều instance cùng findPending rồi publish tự do.

### Q69. JPA eager collection có thể gây vấn đề gì? *(Level: Senior)*
- **Kiểm tra:** Query shape và memory.
- **Ngắn:** Quan hệ eager có thể kéo nhiều row, gây over-fetching hoặc Cartesian result khi load order list.
- **Đào sâu:** Dùng lazy loading, projection/fetch join có kiểm soát, batch loading và pagination. Cần tránh N+1 khi đọc order items và đo SQL/latency.
- **Bằng chứng:** Order entity/item mapping; order repositories/services.
- **Hỏi tiếp:** Vì sao pagination với collection fetch join phức tạp?
- **Tránh:** Chuyển toàn bộ sang lazy mà không xử lý session boundary.

## 14. Docker, CI/CD và startup

### Q70. Compose khởi động toàn bộ ứng dụng không? *(Level: Senior)*
- **Kiểm tra:** Deployment truth.
- **Ngắn:** Không; compose bật infrastructure và application stanzas phần lớn đang comment.
- **Đào sâu:** Config Server, Eureka, Gateway, service apps và .NET notification chưa được bật ở compose hiện tại. Cần profile/manifest triển khai khác để kết luận app runtime.
- **Bằng chứng:** `infra/docker-compose.yml`.
- **Hỏi tiếp:** Bạn sẽ thêm health/readiness dependencies thế nào?
- **Tránh:** Nói docker compose up chạy toàn bộ BizLedger.

### Q71. Cấu hình local cần secret/environment nào? *(Level: Senior)*
- **Kiểm tra:** Config externalization.
- **Ngắn:** Compose tham chiếu các environment variables; không thấy tracked .env mẫu đầy đủ trong scan.
- **Đào sâu:** Có dev credential/secret hardcode trong config. Cần .env.example không chứa secret thật, secret manager cho deploy, rotation và tránh log giá trị.
- **Bằng chứng:** `infra/docker-compose.yml`; `config-repo/*.yml`; compose env references.
- **Hỏi tiếp:** Secret rotation không downtime làm thế nào?
- **Tránh:** Commit credential môi trường production.

### Q72. Có CI pipeline nào được kiểm chứng không? *(Level: Senior)*
- **Kiểm tra:** CI claim vs repository files.
- **Ngắn:** Scan không tìm thấy tracked GitHub workflow; README nhắc CI nhưng chưa có cấu hình tương ứng ở checkout.
- **Đào sâu:** CI provider khác vẫn có thể tồn tại ngoài repo, nên chỉ kết luận rằng workflow không có trong source tree đã kiểm tra. Build matrix phải xử lý nhiều phiên bản Spring và project .NET net8.
- **Bằng chứng:** danh sách file repository; `README.md`; Maven POMs; .csproj.
- **Hỏi tiếp:** Pipeline nên chạy static analysis, migration check và image scan nào?
- **Tránh:** Khẳng định không có CI ở bất kỳ hệ thống ngoài repo nào.

### Q73. Version drift giữa các module gây rủi ro gì? *(Level: Senior)*
- **Kiểm tra:** Dependency/platform alignment.
- **Ngắn:** Boot/Cloud version lệch giữa common, service và infra modules; có service dùng Boot 4/Cloud 2025.1 trong khi đa số dùng Boot 3.5/Cloud 2025.0.
- **Đào sâu:** Có thể gây incompatibility hoặc vận hành khó đồng bộ; cần BOM/platform version policy và build matrix. Một số service còn khai báo common coordinates không khớp artifactId/version in-tree.
- **Bằng chứng:** root/service `pom.xml`; `common/pom.xml`.
- **Hỏi tiếp:** Bạn chọn nâng đồng loạt hay theo service?
- **Tránh:** Kết luận compile fail nếu chưa build (không chạy build trong phân tích này).

### Q74. Startup order và readiness nên thiết kế ra sao? *(Level: Senior)*
- **Kiểm tra:** Dependency orchestration.
- **Ngắn:** Healthcheck cho infra, retry với backoff, readiness chỉ true khi dependency thiết yếu sẵn sàng.
- **Đào sâu:** Compose service app chưa active nên startup chain chưa được chứng minh. Config Server import optional có thể cho app chạy thiếu config; cần readiness criteria khác liveness và migration strategy.
- **Bằng chứng:** Compose; service application.yaml; Config Server import settings.
- **Hỏi tiếp:** Liveness probe có nên phụ thuộc database không?
- **Tránh:** Chỉ dựa vào container start order.

## 15. Observability và production operations

### Q75. Metrics hiện có độ phủ ra sao? *(Level: Senior)*
- **Kiểm tra:** Instrumentation và scrape coverage.
- **Ngắn:** Prometheus scrape tĩnh 8080–8086; Actuator/registry dependency không đồng đều giữa các service.
- **Đào sâu:** Inventory thiếu một số actuator/prometheus dependency trong POM; config server/Eureka/.NET không nằm trong target list đã thấy. Cần xác minh endpoint exposure, labels và cardinality.
- **Bằng chứng:** `infra/prometheus.yml`; service POMs; actuator configuration.
- **Hỏi tiếp:** Bạn chọn RED hay USE metrics cho API/DB?
- **Tránh:** Đồng nhất scrape target với metrics có sẵn.

### Q76. Distributed tracing được nối như thế nào? *(Level: Senior)*
- **Kiểm tra:** Trace context propagation.
- **Ngắn:** Một số Java service có Brave/Zipkin dependency và event envelope có trace ID.
- **Đào sâu:** Chưa phải mọi service đều có tracing dependency; LoggingFilter thao tác MDC trong reactive Gateway cần kiểm tra context propagation. Cần test traceparent/trace ID qua HTTP, Kafka và .NET.
- **Bằng chứng:** service POMs/config; Gateway `LoggingFilter`; `EventEnvelope`.
- **Hỏi tiếp:** Baggage nào an toàn để propagate?
- **Tránh:** Nói tracing end-to-end chỉ dựa vào Zipkin URL.

### Q77. Log cần correlation fields nào? *(Level: Senior)*
- **Kiểm tra:** Operational debugging và privacy.
- **Ngắn:** Trace ID, tenant ID đã xác thực, service, event/order ID và outcome.
- **Đào sâu:** Không log bearer token, secret hoặc payload nhạy cảm. MDC/thread context phải propagate đúng qua reactive/async boundary; structured log format hỗ trợ search/retention.
- **Bằng chứng:** Gateway `LoggingFilter`; common `RequestLoggingFilter`; `EventEnvelope`.
- **Hỏi tiếp:** Tenant ID có thể là high-cardinality metric label không?
- **Tránh:** Gắn user/token raw vào mọi log.

### Q78. Làm sao phát hiện Saga bị kẹt? *(Level: Senior)*
- **Kiểm tra:** Workflow SLI và reconciliation.
- **Ngắn:** Theo dõi tuổi trạng thái pending, event backlog, outbox age và tỷ lệ compensation.
- **Đào sâu:** Cần correlation theo order ID, deadline cho bước inventory/payment, dashboard và alert theo age/volume. Hiện không thấy saga state store/reconciler rõ, nên observability cho stuck workflow còn hạn chế.
- **Bằng chứng:** Order statuses; outbox publisher; Prometheus config.
- **Hỏi tiếp:** Alert dựa trên absolute count hay burn rate?
- **Tránh:** Chỉ alert khi service down; workflow có thể kẹt khi process vẫn healthy.

### Q79. SLO nào phù hợp cho order submission? *(Level: Senior)*
- **Kiểm tra:** User-facing reliability measurement.
- **Ngắn:** Tách API acceptance latency khỏi thời gian hoàn tất workflow.
- **Đào sâu:** Ví dụ đo p95 submit response, tỷ lệ accepted request, tỷ lệ order hội tụ trong deadline, và stale pending age. Đặt mục tiêu sau khi có baseline/product requirement, không bịa con số.
- **Bằng chứng:** Order API/status transitions; Kafka/outbox paths; Prometheus setup.
- **Hỏi tiếp:** Error budget dùng để quyết định release ra sao?
- **Tránh:** Một SLO cho toàn bộ flow bất đồng bộ.

## 16. System design

### Q80. Thiết kế order workflow cho 10x traffic. *(Level: Senior)*
- **Kiểm tra:** Bottleneck analysis và evolutionary design.
- **Ngắn:** Đo bottleneck trước; scale stateless API/consumer, partition theo order, bảo vệ DB và giới hạn downstream calls.
- **Đào sâu:** gRPC product lookup mỗi line có thể là latency multiplier; snapshot dữ liệu cần thiết, cache có tenant key, batch lookup. Tăng partition chỉ sau khi key/order semantics rõ; outbox workers claim atomically.
- **Bằng chứng:** `OrderService`; Kafka topic setup; `OutboxPublisher`; Product lookup client.
- **Hỏi tiếp:** Database connection pool sẽ nghẽn trước hay broker?
- **Tránh:** Đề xuất thêm replica mà bỏ qua partition/DB throughput.

### Q81. Thiết kế tenant-aware authorization cho SaaS. *(Level: Senior)*
- **Kiểm tra:** Authentication, authorization và isolation.
- **Ngắn:** Identity phát claim tenant/permission; edge xác minh token; service lấy principal tin cậy và tenant-scope từng query.
- **Đào sâu:** Dùng policy authorization, DB constraints/RLS tùy threat model, audit trail, cache partitioning, key management và negative cross-tenant tests. Không để client tự chọn tenant nếu không kiểm tra membership.
- **Bằng chứng:** Identity JWT/AuthService; Gateway filter; common downstream filter; repositories.
- **Hỏi tiếp:** User thuộc nhiều tenant thì tenant switch được authorize thế nào?
- **Tránh:** Tin các header identity không được xác thực nội bộ.

### Q82. Thiết kế payment flow có idempotency và reconciliation. *(Level: Senior)*
- **Kiểm tra:** Financial correctness.
- **Ngắn:** Lưu payment intent trước provider call; dùng idempotency key ổn định; cập nhật bằng webhook/provider query và ledger.
- **Đào sâu:** Trạng thái PENDING/SUCCEEDED/FAILED/REFUND_PENDING/REFUNDED, signature verification, retry/reconciliation job, immutable transaction records và audit. Repo hiện ghi success tĩnh, nên đây là đề xuất chứ không phải mô tả implementation.
- **Bằng chứng:** `PaymentService`; payment controller; payment migrations.
- **Hỏi tiếp:** Webhook đến trước response đồng bộ thì xử lý thế nào?
- **Tránh:** Tin response client để kết luận charge đã thành công.

### Q83. Thiết kế notification delivery bền vững. *(Level: Senior)*
- **Kiểm tra:** Async side effects và retry.
- **Ngắn:** Lưu notification intent/inbox có transaction, worker gửi với retry/backoff và trạng thái delivery.
- **Đào sâu:** Cần provider adapter, dedupe key, outbox, dead-letter/replay, tenant-aware authorization cho SignalR groups và delivery receipts. Current hub nhận tenant từ query/header; cần xác thực membership.
- **Bằng chứng:** .NET `NotificationBackgroundService`, hub class, `Program.cs`.
- **Hỏi tiếp:** SignalR scale-out cần backplane gì?
- **Tránh:** Coi broadcast vào group là đảm bảo người nhận đã nhận thông báo.

### Q84. Khi nào dùng Elasticsearch thay SQL search? *(Level: Senior)*
- **Kiểm tra:** Read model và consistency.
- **Ngắn:** Khi cần full-text/ranking/filtering ở quy mô phù hợp; index là projection có thể rebuild.
- **Đào sâu:** Catalog sync ES best-effort sau SQL write và có outbox event. Cần define eventual freshness, retry/reindex, tenant filter, mapping evolution và tránh ES làm source of truth.
- **Bằng chứng:** `ProductSearchService`; `ProductService`; catalog outbox.
- **Hỏi tiếp:** Làm sao rebuild index không làm quá tải DB?
- **Tránh:** Ghi trực tiếp ES rồi coi dual write là atomic.

## 17. Failure scenarios

### Q85. Inventory service down sau khi order submit thì sao? *(Level: Senior)*
- **Kiểm tra:** Durable intent và stuck workflow.
- **Ngắn:** Order có thể pending; event có thể chờ broker/consumer, nhưng retry/timeout/reconciliation hiện chưa được chứng minh đầy đủ.
- **Đào sâu:** Kiểm tra outbox publish status, Kafka lag, retry policy và order age. Khi hồi phục, consumer idempotency cần tránh reserve lặp.
- **Bằng chứng:** `OrderService.submitOrder`; `OutboxPublisher`; `OrderEventConsumer`.
- **Hỏi tiếp:** Client được báo progress thế nào?
- **Tránh:** Nói order tự chuyển failed ngay khi service down.

### Q86. Consumer xử lý xong nhưng chết trước commit offset? *(Level: Senior)*
- **Kiểm tra:** Redelivery window.
- **Ngắn:** Kafka có thể giao message lại; business side effect phải idempotent.
- **Đào sâu:** Inbox record và business update nên commit cùng local DB transaction, có unique event ID. Cần phân biệt auto/manual ack, listener error handler và external side effects.
- **Bằng chứng:** `IdempotentInboxAspect`; Java consumers; .NET manual commit consumer.
- **Hỏi tiếp:** Commit trước side effect gây loại lỗi nào?
- **Tránh:** Dựa trên “đã xử lý” trong memory.

### Q87. Outbox publish thành công nhưng DB update trạng thái thất bại? *(Level: Senior)*
- **Kiểm tra:** Duplicate delivery window.
- **Ngắn:** Publisher gửi lại row ở lần poll tiếp; đây là duplicate có thể xảy ra.
- **Đào sâu:** Consumer idempotency theo event ID là thiết yếu. Producer có thể transactional claim/state, nhưng không xóa được toàn bộ DB-broker atomicity; monitor FAILED/backlog.
- **Bằng chứng:** local `OutboxPublisher.publishPendingEvents`; inbox implementation.
- **Hỏi tiếp:** Nếu consumer side effect là charge tiền thì sao?
- **Tránh:** Gọi broker ack và outbox status update là một transaction.

### Q88. Payment thành công nhưng Order chưa thành PAID? *(Level: Senior)*
- **Kiểm tra:** Cross-service reconciliation.
- **Ngắn:** Hai service có thể lệch nếu payment event mất/consumer lỗi sau charge.
- **Đào sâu:** Payment cần durable provider reference, idempotency, event/outbox và reconcile với provider; Order cần dedupe và trạng thái chờ kết quả. Không được charge lại mù quáng.
- **Bằng chứng:** `PaymentService`; `OrderService` event/status handlers; payment/order outbox.
- **Hỏi tiếp:** Ai là nguồn sự thật của payment status?
- **Tránh:** Chỉ cập nhật trạng thái Order bằng client callback.

### Q89. Event đến sai thứ tự thì sao? *(Level: Senior)*
- **Kiểm tra:** Ordering assumptions.
- **Ngắn:** Consumer cần validate state transition/version và bỏ qua hoặc lưu event đến sớm theo policy.
- **Đào sâu:** Event ID làm Kafka key không giữ ordering theo order; tăng partition làm thay đổi mapping. Có thể key theo aggregate và dùng sequence/version, monotonic transition hoặc buffer.
- **Bằng chứng:** `OutboxPublisher`; event envelope; Order/Inventory state handlers.
- **Hỏi tiếp:** Làm sao phân biệt duplicate với stale event?
- **Tránh:** Giả định mọi topic có global order.

### Q90. Compensation thất bại thì phục hồi sao? *(Level: Senior)*
- **Kiểm tra:** Lỗi trong lỗi và human operations.
- **Ngắn:** Lưu trạng thái compensation pending/failed, retry có giới hạn và alert để reconciliation/manual resolution.
- **Đào sâu:** Không xóa lịch sử; dùng idempotency key và compensation attempt log. Tác động tài chính cần audit/approval. Source hiện chưa cho thấy một workflow recovery đầy đủ.
- **Bằng chứng:** `InventoryServiceImpl.releaseStock`; `PaymentService.refund`; order status history.
- **Hỏi tiếp:** Điều kiện nào cho phép replay compensation?
- **Tránh:** Giả định compensation luôn thành công.

## 18. Architectural trade-offs

### Q91. Modular monolith hay microservices? *(Level: Senior)*
- **Kiểm tra:** Lựa chọn theo team/domain/release constraints.
- **Ngắn:** Modular monolith giảm network/ops cost; microservices hợp khi ownership và scale độc lập có giá trị rõ.
- **Đào sâu:** BizLedger minh họa domain boundaries nhưng local deployment chưa hoàn thiện. Tôi sẽ chọn theo team autonomy, release coupling, workload và failure isolation, không theo xu hướng.
- **Bằng chứng:** module layout; `infra/docker-compose.yml`.
- **Hỏi tiếp:** Dấu hiệu nào cho thấy monolith đã quá tải?
- **Tránh:** Dùng “scale” chung chung làm lý do duy nhất.

### Q92. Synchronous call hay event? *(Level: Senior)*
- **Kiểm tra:** Coupling vs freshness.
- **Ngắn:** Sync cho câu trả lời cần ngay; event cho workflow tách thời gian và fan-out.
- **Đào sâu:** Sync mang latency/failure propagation; async mang eventual consistency, retry và schema evolution. Catalog lookup hiện sync trước khi tạo line; bước reservation async.
- **Bằng chứng:** `OrderService`; Kafka consumers.
- **Hỏi tiếp:** Có thể snapshot product data thay vì gọi từng line không?
- **Tránh:** Chọn event vì nó “nhanh hơn” cho mọi use case.

### Q93. PostgreSQL hay MongoDB cho dữ liệu này? *(Level: Senior)*
- **Kiểm tra:** Data shape và consistency requirements.
- **Ngắn:** Relational phù hợp order/inventory/payment invariants; Mongo có thể phù hợp audit/notification document records.
- **Đào sâu:** Audit cần retention/search và immutability; code lưu Mongo với TTL, Elasticsearch làm search. Chọn theo query/transaction/index/backup needs, không chỉ schema linh hoạt.
- **Bằng chứng:** Audit repository/config; Notification Mongo context; Postgres migrations.
- **Hỏi tiếp:** Làm sao bảo vệ audit tampering?
- **Tránh:** Nói Mongo không có transaction hoặc SQL không scale.

### Q94. Polling outbox hay CDC? *(Level: Senior)*
- **Kiểm tra:** Operational and latency trade-off.
- **Ngắn:** Polling đơn giản hơn để sở hữu và debug; CDC giảm polling nhưng thêm connector/logging complexity.
- **Đào sâu:** Polling cần locking, batching, cleanup và latency tuning. CDC cần schema/connector ops, snapshot và recovery. Repository hiện dùng scheduled polling.
- **Bằng chứng:** `OutboxPublisher`; outbox schemas.
- **Hỏi tiếp:** Khi nào lượng polling đủ lớn để đổi CDC?
- **Tránh:** Gọi polling là sai pattern.

### Q95. SQL cache hay Elasticsearch cho catalog? *(Level: Senior)*
- **Kiểm tra:** Source of truth vs read model.
- **Ngắn:** PostgreSQL giữ dữ liệu canonical; Elasticsearch phục vụ search projection; Redis nếu cần cache hot reads.
- **Đào sâu:** Mỗi projection cần invalidation/rebuild và tenant filters. Direct best-effort indexing có thể lệch nếu ES lỗi; outbox-driven retry giúp cải thiện durability.
- **Bằng chứng:** `ProductService`; `ProductSearchService`; `RedisConfig`.
- **Hỏi tiếp:** Tìm kiếm read-your-writes cần xử lý ra sao?
- **Tránh:** Ghi vào nhiều datastore như thể chúng cùng atomic.

## 19. Senior engineer challenges

### Q96. Bạn ưu tiên cải thiện production readiness nào trước? *(Level: Senior)*
- **Kiểm tra:** Risk-based prioritization.
- **Ngắn:** Bắt đầu với auth/tenant boundary, rồi khôi phục workflow delivery/recovery và startup/deployment reproducibility.
- **Đào sâu:** Xếp hạng theo exploitability và business impact: downstream trust header, SSO validation/MFA gaps, outbox scheduling/retry, payment correctness, migration alignment. Tạo owner, measurable acceptance criteria và staged rollout.
- **Bằng chứng:** `08_SECURITY_AND_MULTITENANCY.md`; `05_TRANSACTIONAL_OUTBOX.md`; `09_INFRASTRUCTURE_AND_OBSERVABILITY.md`.
- **Hỏi tiếp:** Bạn chứng minh ưu tiên đó bằng dữ liệu nào?
- **Tránh:** Đề xuất rewrite toàn bộ trước khi phân loại rủi ro.

### Q97. Phát hiện bug tenant isolation ngay trước release, bạn làm gì? *(Level: Senior)*
- **Kiểm tra:** Incident judgment và rollback decision.
- **Ngắn:** Đánh giá khả năng cross-tenant exposure; chặn/rút release hoặc disable affected path, rồi xác định phạm vi dữ liệu.
- **Đào sâu:** Bảo toàn evidence/log, notify đúng incident owners theo quy trình, sửa server-side authorization, thêm regression coverage và audit affected access. Không tự ý xóa/chỉnh dữ liệu trước khi xác định impact.
- **Bằng chứng:** `InternalGatewayAuthenticationFilter`; compliance export/erasure; tenant queries.
- **Hỏi tiếp:** Khi nào cần revoke token/rotate key?
- **Tránh:** Chỉ sửa UI hoặc đổ lỗi cho caller.

### Q98. Làm sao đưa thay đổi schema không downtime? *(Level: Senior)*
- **Kiểm tra:** Expand/contract migration.
- **Ngắn:** Thêm field/table tương thích, deploy consumer/producer, backfill, chuyển traffic, rồi xóa phần cũ ở release sau.
- **Đào sâu:** Tách DDL khỏi code deploy khi cần; kiểm tra lock duration, index creation, rollback và migration ownership. Order đang có mismatch mapping/migration cần giải quyết trước.
- **Bằng chứng:** Order migration/entity; Flyway config; service POMs.
- **Hỏi tiếp:** Rename column online theo các bước nào?
- **Tránh:** Một deploy đồng thời đổi schema và mọi consumer.

### Q99. Bạn review một PR thêm Kafka event như thế nào? *(Level: Senior)*
- **Kiểm tra:** Contract, correctness, operability.
- **Ngắn:** Review transaction boundary, schema compatibility, idempotency, key/order, retry/DLT, security và observability.
- **Đào sâu:** Hỏi ai sở hữu event, semantics/version, PII retention, consumer lag, replay, duplicate side effect và deployment sequence. Yêu cầu trace end-to-end cùng failure test phù hợp.
- **Bằng chứng:** `EventEnvelope`; outbox helpers/publishers; consumer listeners; event migrations.
- **Hỏi tiếp:** Làm sao deprecate event version cũ?
- **Tránh:** Chỉ review JSON field names.

### Q100. Một incident order pending tăng mạnh; bạn debug ra sao? *(Level: Senior)*
- **Kiểm tra:** Structured diagnosis.
- **Ngắn:** Correlate order age với outbox state, Kafka lag, consumer errors và downstream health.
- **Đào sâu:** Theo trace/order ID từ submit tới Inventory; xem scheduler active, publisher FAILED rows, partition lag và DB contention. Giảm tác động trước, rồi replay an toàn bằng idempotency.
- **Bằng chứng:** Order states; OutboxPublisher; Kafka listeners; Prometheus/Logging configs.
- **Hỏi tiếp:** Dấu hiệu nào tách publisher issue khỏi consumer issue?
- **Tránh:** Restart toàn bộ hệ thống trước khi giữ bằng chứng.

### Q101. Làm sao thiết kế review/mentoring cho distributed systems change? *(Level: Senior)*
- **Kiểm tra:** Nâng chất lượng quyết định của team.
- **Ngắn:** Yêu cầu mô tả invariants, sequence/failure paths, ownership, rollout và rollback trước implementation.
- **Đào sâu:** Pair review event contracts, data migrations, authorization boundaries và operational dashboards; ghi quyết định/assumptions ngắn gọn. Chia việc theo vertical slice và giao ownership rõ.
- **Bằng chứng:** Architecture docs và source map trong bộ docs/interview-preparation.
- **Hỏi tiếp:** Làm sao giúp junior phản biện design an toàn?
- **Tránh:** Review chỉ theo style hoặc áp đặt pattern yêu thích.

### Q102. Làm sao cân bằng delivery speed và technical debt? *(Level: Senior)*
- **Kiểm tra:** Product prioritization và risk communication.
- **Ngắn:** Chấp nhận debt có giới hạn, chủ sở hữu và thời điểm trả; không trì hoãn rủi ro bảo mật/dữ liệu nghiêm trọng.
- **Đào sâu:** Định lượng user impact, incident likelihood, cost-to-change và cơ hội; chọn guardrail nhỏ nhất để release an toàn. Với BizLedger, auth trust boundary và payment correctness ưu tiên hơn cosmetic refactor.
- **Bằng chứng:** Security/payment findings trong `08_SECURITY_AND_MULTITENANCY.md`, `03_SERVICE_DEEP_DIVE.md`.
- **Hỏi tiếp:** Bạn trình bày trade-off với product manager ra sao?
- **Tránh:** Gọi mọi việc chưa làm là technical debt.

### Q103. Nếu được ownership dự án 90 ngày, bạn đặt mục tiêu nào? *(Level: Senior)*
- **Kiểm tra:** Lập kế hoạch có đo lường.
- **Ngắn:** Tuần đầu establish runtime truth và risk baseline; sau đó chốt critical fixes, deployment path và operational SLO.
- **Đào sâu:** Giai đoạn đầu xác minh boot/CI và auth; kế tiếp hoàn thiện outbox/consumer recovery/payment state; cuối cùng đo latency/lag, rehearsal incident và cập nhật docs. Mỗi giai đoạn có owner, metric và rollback.
- **Bằng chứng:** Compose, POM/config, security flows, outbox consumers, Prometheus setup.
- **Hỏi tiếp:** Bạn chọn ba metric thành công đầu tiên nào?
- **Tránh:** Cam kết rewrite/scale mục tiêu trước khi đo baseline.


