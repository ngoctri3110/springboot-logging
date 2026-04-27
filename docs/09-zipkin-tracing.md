# Chương 9: Zipkin - Distributed Tracing Visualization

## 9.1 Zipkin là gì?

**Zipkin** là một hệ thống distributed tracing mã nguồn mở, ban đầu được phát triển bởi Twitter dựa trên ý tưởng từ Google Dapper paper. Zipkin giúp thu thập dữ liệu timing cần thiết để troubleshoot vấn đề latency trong các kiến trúc microservices.

> 💡 **Tại sao cần Distributed Tracing?**
> Trong microservices, một request từ user có thể đi qua 5-10 services khác nhau. Khi có lỗi hoặc chậm, bạn cần biết chính xác service nào gây ra vấn đề. Đó là lúc distributed tracing phát huy tác dụng.

### Các khái niệm cốt lõi

| Khái niệm | Mô tả |
|-----------|-------|
| **Trace** | Toàn bộ hành trình của một request qua hệ thống (tập hợp nhiều spans) |
| **Span** | Một đơn vị công việc (ví dụ: gọi API, query DB) |
| **TraceId** | ID duy nhất cho toàn bộ trace |
| **SpanId** | ID duy nhất cho từng span |
| **Parent SpanId** | SpanId của span cha (tạo ra cấu trúc cây) |
| **Annotation** | Sự kiện đánh dấu thời điểm (client send, server receive...) |

---

## 9.2 Zipkin Architecture

Zipkin có 4 thành phần chính:

```
┌─────────────────────────────────────────────────────┐
│                    Zipkin Server                     │
│                                                     │
│  ┌─────────────┐  ┌─────────────┐  ┌─────────────┐ │
│  │  Collector   │  │   Storage   │  │    Query    │ │
│  │  (nhận data) │─▶│ (lưu trữ)  │◀─│  (truy vấn) │ │
│  └─────────────┘  └─────────────┘  └──────┬──────┘ │
│                                           │        │
│                                    ┌──────▼──────┐ │
│                                    │   Web UI    │ │
│                                    │ (hiển thị)  │ │
│                                    └─────────────┘ │
└─────────────────────────────────────────────────────┘
```

| Component | Chức năng |
|-----------|-----------|
| **Collector** | Nhận trace data từ các services (qua HTTP hoặc Kafka) |
| **Storage** | Lưu trữ traces (in-memory, MySQL, Cassandra, Elasticsearch) |
| **Query Service** | API để truy vấn traces |
| **Web UI** | Giao diện trực quan để xem traces, dependency graph |

---

## 9.3 Setup Zipkin với Docker

Project đã cấu hình sẵn Zipkin trong `docker-compose.yml`:

```yaml
# Trích từ docker-compose.yml
zipkin:
  image: openzipkin/zipkin:latest
  container_name: zipkin
  ports:
    - "9411:9411"
  healthcheck:
    test: ["CMD-SHELL", "wget -qO- http://localhost:9411/health || exit 1"]
    interval: 10s
    timeout: 5s
    retries: 5
    start_period: 10s
  networks:
    - elk
```

> ⚠️ **Lưu ý:** Zipkin mặc định dùng in-memory storage. Dữ liệu sẽ mất khi restart container. Trong production, hãy cấu hình Elasticsearch hoặc Cassandra làm storage.

---

## 9.4 Cấu hình Spring Boot gửi Traces tới Zipkin

### Dependencies (pom.xml)

Project sử dụng **Micrometer Tracing** với **Brave** bridge và **Zipkin Reporter**:

```xml
<!-- Micrometer Tracing with Zipkin -->
<dependency>
    <groupId>io.micrometer</groupId>
    <artifactId>micrometer-tracing-bridge-brave</artifactId>
</dependency>
<dependency>
    <groupId>io.zipkin.reporter2</groupId>
    <artifactId>zipkin-reporter-brave</artifactId>
</dependency>
```

### Application Configuration (application.yml)

```yaml
management:
  tracing:
    sampling:
      probability: 1.0          # 100% requests được trace (dev only!)

  zipkin:
    tracing:
      endpoint: http://localhost:9411/api/v2/spans
```

| Property | Mô tả | Giá trị khuyến nghị |
|----------|--------|---------------------|
| `sampling.probability` | Tỷ lệ sampling (0.0 - 1.0) | Dev: `1.0`, Prod: `0.1` (10%) |
| `zipkin.tracing.endpoint` | URL Zipkin nhận spans | Tùy môi trường |

### Docker Profile (application-docker.yml)

```yaml
management:
  zipkin:
    tracing:
      endpoint: http://zipkin:9411/api/v2/spans  # dùng Docker service name
  tracing:
    sampling:
      probability: 1.0
```

### Cách Micrometer Tracing hoạt động

```
┌──────────────┐    ┌──────────────┐    ┌──────────┐    ┌────────┐
│ Spring Boot  │───▶│  Micrometer  │───▶│  Brave   │───▶│ Zipkin │
│   App        │    │  Tracing     │    │ Reporter │    │ Server │
└──────────────┘    └──────────────┘    └──────────┘    └────────┘
```

1. **Micrometer Tracing**: Abstraction layer, tự động instrument Spring MVC, WebClient, JDBC...
2. **Brave Bridge**: Implementation cụ thể (có thể thay bằng OpenTelemetry)
3. **Zipkin Reporter**: Gửi spans tới Zipkin server qua HTTP

---

## 9.5 Step-by-Step: Trải nghiệm Zipkin

### Bước 1: Start Zipkin

```bash
docker-compose up -d zipkin
```

Kiểm tra Zipkin đã sẵn sàng:

```bash
curl http://localhost:9411/health
# Kết quả: {"status":"UP"}
```

### Bước 2: Chạy Spring Boot App

```bash
./mvnw spring-boot:run
```

Hoặc chạy toàn bộ stack:

```bash
docker-compose up -d
```

### Bước 3: Gọi APIs để tạo Traces

```bash
# Tạo vài requests
curl http://localhost:8080/api/products
curl http://localhost:8080/api/products/1
curl http://localhost:8080/api/orders
```

### Bước 4: Mở Zipkin UI

Truy cập: **http://localhost:9411**

### Bước 5: Tìm Traces

1. Chọn **Service name** từ dropdown (ví dụ: `springboot-logging-demo`)
2. Chọn khoảng thời gian (lookback)
3. Nhấn **Run Query**
4. Danh sách traces sẽ hiển thị

### Bước 6: Xem chi tiết Span

Click vào một trace để xem:
- **Timeline view**: Thời gian mỗi span
- **Span details**: Tags, annotations, duration
- **Cấu trúc cây**: Parent-child relationships

### Bước 7: Dependency Graph

Nhấn tab **Dependencies** để xem biểu đồ quan hệ giữa các services:
- Mũi tên chỉ hướng gọi
- Số lượng requests giữa các services
- Phát hiện bottleneck trực quan

---

## 9.6 Đọc hiểu Zipkin UI

### Trace Timeline

```
Service A ──────|████████████████████|──────────────────  200ms
Service B       ────|████████|─────────────────────────   80ms
Database             ───|██|──────────────────────────    20ms
```

- **Chiều dài thanh** = thời gian span kéo dài
- **Vị trí ngang** = thời điểm bắt đầu relative
- **Các spans xếp chồng** = thể hiện quan hệ parent-child

### Span Tags thường gặp

| Tag | Ý nghĩa |
|-----|---------|
| `http.method` | GET, POST, PUT, DELETE |
| `http.url` | URL endpoint được gọi |
| `http.status_code` | Response status code |
| `error` | true nếu span có lỗi |
| `mvc.controller.class` | Controller class xử lý request |
| `mvc.controller.method` | Method trong controller |

### Annotations

| Annotation | Ý nghĩa |
|------------|---------|
| `cs` (Client Send) | Client gửi request |
| `sr` (Server Receive) | Server nhận request |
| `ss` (Server Send) | Server gửi response |
| `cr` (Client Receive) | Client nhận response |

---

## 9.7 Tìm Bottleneck với Zipkin

### Cách phát hiện service chậm

1. **Sort by Duration**: Sắp xếp traces theo thời gian, tìm traces chậm nhất
2. **Xem span tree**: Span nào chiếm nhiều thời gian nhất?
3. **So sánh**: Cùng endpoint, tại sao lúc nhanh lúc chậm?

### Ví dụ phân tích

```
GET /api/orders   ─── 500ms total
  ├── OrderController.getOrders()   ── 500ms
  │   ├── OrderService.findAll()    ── 480ms  ← 🔴 Bottleneck!
  │   │   ├── DB Query              ── 450ms  ← 🔴 Slow query!
  │   │   └── Mapping               ── 30ms
  │   └── Response serialization    ── 20ms
```

> 💡 **Tip:** Nếu thấy DB query chậm, kết hợp với Kibana logs để xem SQL query cụ thể đang chạy.

---

## 9.8 Multi-Service Tracing

Trong kiến trúc microservices, traceId được truyền qua HTTP headers:

```
┌───────────┐  traceId=abc123  ┌───────────┐  traceId=abc123  ┌───────────┐
│ Service A │ ───────────────▶ │ Service B │ ───────────────▶ │ Service C │
│           │  B3 Headers      │           │  B3 Headers      │           │
└───────────┘                  └───────────┘                  └───────────┘
```

**B3 Propagation Headers:**

```
X-B3-TraceId: 463ac35c9f6413ad48485a3953bb6124
X-B3-SpanId: a2fb4a1d1a96d312
X-B3-ParentSpanId: 0020000000000001
X-B3-Sampled: 1
```

Spring Boot + Micrometer tự động xử lý propagation này. Bạn không cần code thêm gì.

---

## 9.9 So sánh Zipkin vs Jaeger

| Tiêu chí | Zipkin | Jaeger |
|----------|--------|--------|
| **Nguồn gốc** | Twitter | Uber |
| **Ngôn ngữ** | Java | Go |
| **Storage** | In-memory, MySQL, Cassandra, ES | Cassandra, ES, Kafka |
| **UI** | Đơn giản, dễ dùng | Phong phú hơn |
| **Adaptive Sampling** | Không | Có |
| **OpenTelemetry** | Hỗ trợ (receiver) | Native support |
| **Khi nào dùng** | Project nhỏ-vừa, Java ecosystem | Project lớn, cần adaptive sampling |

> 💡 **Xu hướng:** OpenTelemetry đang trở thành chuẩn chung. Cả Zipkin và Jaeger đều hỗ trợ nhận data từ OpenTelemetry Collector.

---

## 9.10 Tips and Tricks

### 1. Sampling Strategy cho Production

```yaml
# KHÔNG BAO GIỜ dùng 1.0 trong production!
management:
  tracing:
    sampling:
      probability: 0.1  # Chỉ trace 10% requests
```

### 2. Custom Span Tags

```java
import io.micrometer.tracing.Tracer;

@Service
public class OrderService {

    private final Tracer tracer;

    public Order processOrder(OrderRequest request) {
        var span = tracer.currentSpan();
        if (span != null) {
            span.tag("order.type", request.getType());
            span.tag("order.items.count", String.valueOf(request.getItems().size()));
        }
        // business logic...
    }
}
```

### 3. Tạo Custom Span

```java
public void complexBusinessLogic() {
    var newSpan = tracer.nextSpan().name("complex-calculation");
    try (var ws = tracer.withSpan(newSpan.start())) {
        // logic phức tạp ở đây
        newSpan.tag("result", "success");
    } finally {
        newSpan.end();
    }
}
```

### 4. Filter Traces trong Zipkin

- **By service name**: Chọn service cụ thể
- **By span name**: Tìm endpoint cụ thể (ví dụ: `GET /api/orders`)
- **By duration**: Tìm requests chậm hơn X ms
- **By annotation**: Tìm theo tag cụ thể

### 5. Kết hợp TraceId với Logs

Nhờ cấu hình trong `logback-spring.xml`, mỗi dòng log đều chứa `traceId`:

```
2024-01-15 10:30:45.123 [http-nio-8080-exec-1] [463ac35c9f6413ad] [a2fb4a1d1a96d312] INFO  OrderController - Processing order request
```

Bạn có thể copy `traceId` từ log → paste vào Zipkin search để xem trace tương ứng, và ngược lại.

---

## 9.11 Tổng kết

| Bạn học được | Chi tiết |
|-------------|----------|
| Zipkin concepts | Trace, Span, TraceId, SpanId |
| Architecture | Collector, Storage, Query, Web UI |
| Setup | Docker + Spring Boot configuration |
| UI Navigation | Tìm traces, đọc timeline, dependency graph |
| Bottleneck detection | Phân tích span duration |
| Best practices | Sampling, custom tags, log correlation |

> 📖 **Tiếp theo:** [Chương 10 - Logging chuẩn trong Microservices](10-microservice-logging.md) sẽ hướng dẫn cách thiết kế logging strategy cho kiến trúc microservices.
