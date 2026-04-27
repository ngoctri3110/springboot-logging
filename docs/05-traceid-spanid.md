# Chương 5: TraceId và SpanId — Distributed Tracing

[← Chương 4: MDC Context](./04-mdc-context.md) | [Chương 6: API Latency →](./06-api-latency-tracking.md)

---

## 5.1 Distributed Tracing là gì?

Trong kiến trúc microservices, một request thường đi qua **nhiều service**. Khi xảy ra lỗi hoặc chậm, câu hỏi đặt ra là: **lỗi ở service nào?**

**Distributed Tracing** giải quyết vấn đề này bằng cách gắn một **định danh duy nhất** vào mỗi request, theo dõi nó xuyên suốt qua tất cả các service.

| Vấn đề | Không có Tracing | Có Tracing |
|--------|------------------|------------|
| Debug lỗi | Tìm log thủ công từng service | Search bằng traceId → thấy toàn bộ flow |
| Xác định bottleneck | Không biết service nào chậm | Thấy duration từng span |
| Incident response | Mất hàng giờ tìm root cause | Tìm được trong vài phút |

---

## 5.2 Các khái niệm cốt lõi

### Trace

Đại diện cho **toàn bộ hành trình** của một request qua hệ thống. Mỗi trace có một **TraceId** duy nhất — chuỗi hex 32 ký tự.

### Span

Đại diện cho **một đơn vị công việc** trong trace. Mỗi span có: **SpanId** (16 ký tự hex), **ParentSpanId** (ID span cha, `null` nếu root), **Operation name**, **Duration**, và **Tags**.

### Mối quan hệ Trace — Span

```
Trace (traceId: 6b7c8d9e0f1a2b3c4d5e6f7a8b9c0d1e)
├── Span A  (spanId: 001, parentSpanId: null)       ← root span
│   ├── Span B  (spanId: 002, parentSpanId: 001)
│   │   └── Span D  (spanId: 004, parentSpanId: 002)
│   └── Span C  (spanId: 003, parentSpanId: 001)
```

> 🔑 **Quy tắc:** Tất cả spans trong cùng một request chia sẻ **cùng traceId**, nhưng mỗi span có **spanId riêng**.

---

## 5.3 Luồng request qua nhiều services

```
                      TraceId: abc123def456...  (KHÔNG ĐỔI)
                      ═════════════════════════════════════

┌────────┐   ┌─────────────┐   ┌─────────────┐   ┌─────────────┐   ┌──────────┐
│ Client │──▶│ API Gateway │──▶│ Service A   │──▶│ Service B   │──▶│ Database │
│        │   │ Span: s001  │   │ Span: s002  │   │ Span: s003  │   │ Span:s004│
│        │   │ Parent:null │   │ Parent:s001 │   │ Parent:s002 │   │ Par:s003 │
└────────┘   └─────────────┘   └─────────────┘   └─────────────┘   └──────────┘

TraceId giữ nguyên xuyên suốt. SpanId thay đổi tại mỗi service/operation.
```

---

## 5.4 Spring Boot 3.x + Micrometer Tracing

Từ Spring Boot 3.x, **Spring Cloud Sleuth không còn được hỗ trợ**. Thay vào đó, sử dụng **Micrometer Tracing** — đã tích hợp sẵn trong Spring Boot Actuator.

| | Spring Boot 2.x | Spring Boot 3.x |
|---|---|---|
| Thư viện tracing | Spring Cloud Sleuth | **Micrometer Tracing** |
| Tracer bridge | Sleuth tích hợp Brave | `micrometer-tracing-bridge-brave` |
| Auto-config | `spring-cloud-sleuth-autoconfigure` | Tích hợp trong Actuator |
| MDC injection | Tự động | Tự động |

### Dependencies trong project (`pom.xml`)

```xml
<!-- Micrometer Tracing with Zipkin — từ file: pom.xml -->
<dependency>
    <groupId>io.micrometer</groupId>
    <artifactId>micrometer-tracing-bridge-brave</artifactId>
</dependency>
<dependency>
    <groupId>io.zipkin.reporter2</groupId>
    <artifactId>zipkin-reporter-brave</artifactId>
</dependency>
```

- **`micrometer-tracing-bridge-brave`** — Bridge giữa Micrometer Tracing API và Brave (tracer)
- **`zipkin-reporter-brave`** — Gửi trace data tới Zipkin server

---

## 5.5 Cấu hình

```yaml
# src/main/resources/application.yml
management:
  tracing:
    sampling:
      probability: 1.0                              # 100% requests được trace
    propagation:
      type: [w3c, b3]                               # Hỗ trợ cả W3C và B3

  zipkin:
    tracing:
      endpoint: http://localhost:9411/api/v2/spans   # Zipkin server URL
```

| Property | Mô tả | Giá trị mặc định |
|----------|--------|-------------------|
| `management.tracing.sampling.probability` | Tỷ lệ request được trace | `0.1` (10%) |
| `management.tracing.propagation.type` | Chuẩn propagation header | `[w3c, b3]` |
| `management.zipkin.tracing.endpoint` | URL Zipkin server | `http://localhost:9411/api/v2/spans` |

---

## 5.6 Tự động inject vào MDC

Khi dùng Micrometer Tracing + Brave, **traceId** và **spanId** được **tự động inject** vào MDC — bạn không cần viết code thủ công.

Trong [`MDCFilter.java`](../src/main/java/com/example/logging/filter/MDCFilter.java), chỉ set `requestId` và `clientIp` — traceId/spanId do Micrometer tự xử lý:

```java
// src/main/java/com/example/logging/filter/MDCFilter.java
try {
    MDC.put("requestId", UUID.randomUUID().toString().substring(0, 8));
    MDC.put("clientIp", request.getRemoteAddr());
    // traceId, spanId → tự động set bởi Micrometer Tracing / Brave
    filterChain.doFilter(request, response);
} finally {
    MDC.clear();
}
```

Để hiển thị trong log, dùng `%X{traceId}` và `%X{spanId}` trong log pattern:

```xml
<!-- src/main/resources/logback-spring.xml -->
<property name="CONSOLE_PATTERN"
          value="%d{yyyy-MM-dd HH:mm:ss.SSS} [%thread] [%X{traceId:-}] [%X{spanId:-}] %-5level %logger{36} - %msg%n"/>
```

---

## 5.7 Propagation Headers

Propagation là cơ chế **truyền trace context** từ service này sang service khác qua HTTP headers.

### B3 Propagation (Zipkin format)

```http
X-B3-TraceId: 6b7c8d9e0f1a2b3c4d5e6f7a8b9c0d1e
X-B3-SpanId: 1a2b3c4d5e6f7a8b
X-B3-ParentSpanId: 0000000000000000
X-B3-Sampled: 1
```

### W3C TraceContext (mặc định Spring Boot 3.x)

```http
traceparent: 00-6b7c8d9e0f1a2b3c4d5e6f7a8b9c0d1e-1a2b3c4d5e6f7a8b-01
tracestate: congo=t61rcWkgMzE
```

| Tiêu chí | B3 | W3C TraceContext |
|----------|-----|------------------|
| Nguồn gốc | Zipkin | W3C Standard |
| Spring Boot 3 default | ❌ | ✅ |
| Multi-vendor support | Hạn chế | Tốt (chuẩn chung) |

---

## 5.8 RestTemplate/WebClient auto-propagation

Khi sử dụng Micrometer Tracing, `RestTemplate` và `WebClient` **tự động propagate** trace context — chỉ cần tạo bean qua Spring (không `new` trực tiếp).

### RestTemplate

```java
@Configuration
public class RestConfig {
    @Bean
    public RestTemplate restTemplate(RestTemplateBuilder builder) {
        return builder.build(); // Micrometer tự động thêm interceptor
    }
}

@Service
public class ExternalServiceClient {
    private final RestTemplate restTemplate;

    public String callPaymentService(Long orderId) {
        log.info("Calling Payment Service for orderId={}", orderId);
        // traceId/spanId tự động được thêm vào request headers
        return restTemplate.getForObject(
            "http://payment-service/api/payments/{orderId}",
            String.class, orderId);
    }
}
```

### WebClient (Reactive)

```java
@Bean
public WebClient webClient(WebClient.Builder builder) {
    return builder.baseUrl("http://notification-service").build();
    // Micrometer tự động thêm filter cho tracing
}
```

> ⚠️ Nếu bạn tạo `new RestTemplate()` thay vì dùng Spring bean, tracing headers **sẽ KHÔNG** được tự động inject.

---

## 5.9 Cấu hình Sampling Rate

**Sampling rate** quyết định bao nhiêu phần trăm request sẽ được trace và gửi tới Zipkin.

| Chiến lược | Giá trị `probability` | Khi nào dùng |
|------------|----------------------|---------------|
| **Always** | `1.0` (100%) | Development, testing |
| **Probability** | `0.1` (10%) | Production — low traffic |
| **Low rate** | `0.01` (1%) | Production — high traffic |
| **Never** | `0.0` (0%) | Tắt tracing hoàn toàn |

```yaml
# Production — chỉ trace 10% requests
management:
  tracing:
    sampling:
      probability: 0.1
```

> 💡 Sampling chỉ ảnh hưởng đến việc **gửi data tới Zipkin**. TraceId/spanId vẫn được tạo và inject vào MDC cho **tất cả** requests, bất kể sampling rate.

---

## 5.10 Xem traceId trong log output

### Console output

```
2024-03-15 10:30:15.123 [http-nio-8080-exec-1] [6b7c8d9e0f1a2b3c] [1a2b3c4d5e6f] INFO  OrderController  - Received request to list all orders
2024-03-15 10:30:15.125 [http-nio-8080-exec-1] [6b7c8d9e0f1a2b3c] [1a2b3c4d5e6f] DEBUG OrderService     - Fetching all orders, current store size=3
2024-03-15 10:30:15.126 [http-nio-8080-exec-1] [6b7c8d9e0f1a2b3c] [1a2b3c4d5e6f] DEBUG OrderController  - Returning 3 orders
                                                ^^^^^^^^^^^^^^^^    ^^^^^^^^^^^^
                                                    traceId            spanId
```

### JSON log output (`logs/app.json`)

```json
{
  "@timestamp": "2024-03-15T10:30:15.123+07:00",
  "level": "INFO",
  "logger_name": "com.example.logging.controller.OrderController",
  "message": "Received request to list all orders",
  "traceId": "6b7c8d9e0f1a2b3c",
  "spanId": "1a2b3c4d5e6f",
  "requestId": "a1b2c3d4"
}
```

### Tìm kiếm log theo traceId

```bash
# Tìm trong log file
grep "6b7c8d9e0f1a2b3c" logs/app.log

# Trong Kibana
# Search: traceId:"6b7c8d9e0f1a2b3c"

# Trong Zipkin UI: http://localhost:9411 → paste traceId → xem toàn bộ spans
```

---

## 5.11 Tips

### Trả traceId trong API response header

Khi user gặp lỗi, họ chỉ cần gửi traceId cho team dev để debug nhanh chóng.

```java
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 2)
public class TraceIdResponseFilter extends OncePerRequestFilter {
    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        filterChain.doFilter(request, response);
        String traceId = MDC.get("traceId");
        if (traceId != null) {
            response.setHeader("X-Trace-Id", traceId);
        }
    }
}
```

### Trả traceId trong error response body

Trong project, [`GlobalExceptionHandler.java`](../src/main/java/com/example/logging/exception/GlobalExceptionHandler.java) đã include traceId trong error response:

```java
// src/main/java/com/example/logging/exception/GlobalExceptionHandler.java
body.put("traceId", MDC.get("traceId"));       // ← traceId trong response!
body.put("requestId", MDC.get("requestId"));
```

### Dùng traceId để search trong Kibana / Zipkin

| Công cụ | Cách search | Kết quả |
|---------|-------------|---------|
| **Kibana** | `traceId:"6b7c8d9e..."` | Tất cả log entries của request đó |
| **Zipkin** | Paste traceId vào search bar | Trace tree với toàn bộ spans + duration |
| **grep** | `grep "6b7c8d9e" logs/app.log` | Log lines trên server hiện tại |

> 🎯 **Workflow debug production:** User report lỗi → cung cấp traceId → search trong Kibana/Zipkin → tìm root cause

---

## Tóm tắt

| Khái niệm | Mô tả |
|------------|--------|
| **TraceId** | ID duy nhất cho toàn bộ request flow qua nhiều services |
| **SpanId** | ID cho một đơn vị công việc trong trace |
| **ParentSpanId** | ID span cha — dùng để xây dựng trace tree |
| **Micrometer Tracing** | Thay thế Spring Cloud Sleuth từ Spring Boot 3.x |
| **Brave** | Tracer implementation (OpenZipkin) |
| **Propagation** | B3 hoặc W3C TraceContext headers |
| **Sampling** | Tỷ lệ request được gửi tới Zipkin (`1.0` = 100%) |

---

> 👉 **Tiếp theo:** [Chương 6: Theo dõi API Latency](./06-api-latency-tracking.md)
