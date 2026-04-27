# Chương 10: Logging chuẩn trong Microservices

## 10.1 Challenges of Logging in Microservices

Khi chuyển từ monolith sang microservices, logging trở nên phức tạp hơn rất nhiều:

| Thách thức | Monolith | Microservices |
|-----------|----------|---------------|
| **Số lượng log files** | 1 app = 1-2 file | 20 services = 40+ files |
| **Tracing request** | Trong cùng process | Qua nhiều services, nhiều servers |
| **Log format** | Thống nhất | Mỗi team có thể dùng format khác |
| **Debugging** | Đọc 1 file log | Phải correlate logs từ nhiều services |
| **Storage** | Vài GB | Hàng TB mỗi ngày |
| **Thời gian** | Đồng bộ (cùng server) | Clock skew giữa các servers |

> ⚠️ **Thực tế đau thương:** Một request lỗi 500 trong microservices có thể đi qua 8 services. Không có centralized logging = bạn phải SSH vào 8 servers để đọc log. Đó là ác mộng lúc 2h sáng.

---

## 10.2 Logging Architecture cho Microservices

### Centralized Logging Pattern

```
┌──────────┐  ┌──────────┐  ┌──────────┐
│Service A │  │Service B │  │Service C │
│  (logs)  │  │  (logs)  │  │  (logs)  │
└────┬─────┘  └────┬─────┘  └────┬─────┘
     │             │             │
     ▼             ▼             ▼
┌────────────────────────────────────────┐
│        Log Aggregation Layer           │
│   (Logstash / Fluentd / Fluent Bit)   │
└───────────────────┬────────────────────┘
                    │
                    ▼
┌────────────────────────────────────────┐
│          Storage & Indexing            │
│      (Elasticsearch / OpenSearch)      │
└───────────────────┬────────────────────┘
                    │
                    ▼
┌────────────────────────────────────────┐
│          Visualization & Alerting      │
│        (Kibana / Grafana / Loki)       │
└────────────────────────────────────────┘
```

### Nguyên tắc thiết kế

1. **Tách biệt concerns**: Service chỉ ghi log → hệ thống khác thu thập, lưu trữ, phân tích
2. **Không blocking**: Việc gửi log không được ảnh hưởng performance của service
3. **Fault tolerant**: Nếu log aggregator down, service vẫn hoạt động bình thường
4. **Scalable**: Hệ thống log phải scale được cùng số lượng services

---

## 10.3 Chuẩn hóa Log Format

### Tại sao cần chuẩn hóa?

Nếu mỗi service log theo format khác nhau, việc query và phân tích sẽ rất khó. Tất cả services nên dùng **cùng một structured format**.

### Standard Log Fields

Mỗi log entry nên bao gồm các fields sau:

```json
{
  "@timestamp": "2024-01-15T10:30:45.123Z",
  "level": "INFO",
  "service": "order-service",
  "version": "1.2.3",
  "environment": "production",
  "traceId": "463ac35c9f6413ad48485a3953bb6124",
  "spanId": "a2fb4a1d1a96d312",
  "thread": "http-nio-8080-exec-1",
  "logger": "com.example.OrderService",
  "message": "Order created successfully",
  "context": {
    "orderId": "ORD-12345",
    "userId": "USR-67890",
    "amount": 150.00
  }
}
```

### Bảng Standard Fields

| Field | Bắt buộc | Mô tả |
|-------|----------|--------|
| `@timestamp` | ✅ | Thời gian (ISO-8601, UTC) |
| `level` | ✅ | Log level (ERROR, WARN, INFO, DEBUG) |
| `service` | ✅ | Tên service |
| `version` | ✅ | Version đang chạy |
| `environment` | ✅ | dev / staging / production |
| `traceId` | ✅ | Distributed trace ID |
| `spanId` | ✅ | Span ID |
| `thread` | ⬜ | Thread name |
| `logger` | ⬜ | Logger class name |
| `message` | ✅ | Log message |
| `exception` | ⬜ | Stack trace (nếu có) |
| `context` | ⬜ | Business context (key-value pairs) |

> 💡 **Tip:** Tạo một shared library (ví dụ: `company-logging-starter`) chứa Logback config chuẩn. Tất cả services chỉ cần import dependency là có log format thống nhất.

---

## 10.4 Correlation: TraceId Flow qua nhiều Services

### Cách traceId được truyền

```
User Request
    │
    ▼ traceId=abc123
┌──────────┐  Header: X-B3-TraceId=abc123  ┌──────────┐
│  API      │ ─────────────────────────────▶│  Order   │
│  Gateway  │  spanId=span1                 │  Service │
└──────────┘                                └────┬─────┘
                                                 │
                    Header: X-B3-TraceId=abc123  │
                    spanId=span2                 ▼
                                           ┌──────────┐
                                           │ Payment  │
                                           │ Service  │
                                           └────┬─────┘
                                                │
                    Header: X-B3-TraceId=abc123  │
                    spanId=span3                 ▼
                                           ┌──────────┐
                                           │Inventory │
                                           │ Service  │
                                           └──────────┘
```

Tất cả logs từ 4 services trên đều có cùng `traceId=abc123`. Trong Kibana, bạn chỉ cần search:

```
traceId: "abc123"
```

→ Hiển thị toàn bộ log liên quan đến request đó, từ tất cả services.

### Cấu hình trong Spring Boot

Với Micrometer Tracing (đã có trong project), propagation tự động khi dùng:
- `RestTemplate` (với `RestTemplateBuilder`)
- `WebClient`
- `FeignClient`
- `@Async` methods

```java
// TraceId tự động truyền khi gọi service khác
@Service
public class OrderService {

    private final RestTemplate restTemplate;

    public OrderService(RestTemplateBuilder builder) {
        this.restTemplate = builder.build();
    }

    public PaymentResult processPayment(Order order) {
        // traceId tự động thêm vào request headers
        return restTemplate.postForObject(
            "http://payment-service/api/payments",
            order,
            PaymentResult.class
        );
    }
}
```

---

## 10.5 Log Levels Strategy theo Environment

| Level | Development | Staging | Production |
|-------|-------------|---------|------------|
| `TRACE` | Có thể bật | ❌ | ❌ |
| `DEBUG` | ✅ Mặc định | Selective | ❌ |
| `INFO` | ✅ | ✅ Mặc định | ✅ Mặc định |
| `WARN` | ✅ | ✅ | ✅ |
| `ERROR` | ✅ | ✅ | ✅ + Alert |

### Cấu hình theo profile

```yaml
# application-dev.yml
logging:
  level:
    root: INFO
    com.example: DEBUG
    org.springframework.web: DEBUG

# application-staging.yml
logging:
  level:
    root: INFO
    com.example: DEBUG

# application-prod.yml
logging:
  level:
    root: WARN
    com.example: INFO
    org.springframework.web: WARN
    org.hibernate.SQL: WARN
```

> ⚠️ **Quan trọng:** Trong production, DEBUG logs có thể tạo ra hàng GB dữ liệu mỗi giờ. Chỉ bật DEBUG cho package cụ thể khi cần troubleshoot, và nhớ tắt lại sau khi xong.

---

## 10.6 Logging Patterns

### Pattern 1: Request/Response Logging

```java
@Component
public class RequestResponseLoggingFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(
        RequestResponseLoggingFilter.class);

    @Override
    protected void doFilterInternal(HttpServletRequest request,
            HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {

        long startTime = System.currentTimeMillis();

        log.info("Incoming request: {} {} from {}",
            request.getMethod(),
            request.getRequestURI(),
            request.getRemoteAddr());

        filterChain.doFilter(request, response);

        long duration = System.currentTimeMillis() - startTime;

        log.info("Outgoing response: {} {} - status={} duration={}ms",
            request.getMethod(),
            request.getRequestURI(),
            response.getStatus(),
            duration);
    }
}
```

### Pattern 2: Error Logging with Context

```java
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(
        GlobalExceptionHandler.class);

    @ExceptionHandler(OrderNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(
            OrderNotFoundException ex, HttpServletRequest request) {

        log.warn("Resource not found: uri={} message={}",
            request.getRequestURI(), ex.getMessage());

        return ResponseEntity.status(404)
            .body(new ErrorResponse("NOT_FOUND", ex.getMessage()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleGeneral(
            Exception ex, HttpServletRequest request) {

        log.error("Unhandled exception: uri={} method={}",
            request.getRequestURI(), request.getMethod(), ex);

        return ResponseEntity.status(500)
            .body(new ErrorResponse("INTERNAL_ERROR", "Unexpected error"));
    }
}
```

### Pattern 3: Audit Logging

```java
@Aspect
@Component
public class AuditLoggingAspect {

    private static final Logger auditLog = LoggerFactory.getLogger("AUDIT");

    @AfterReturning("@annotation(auditable)")
    public void logAuditEvent(JoinPoint joinPoint, Auditable auditable) {
        auditLog.info("AUDIT action={} user={} resource={} result=SUCCESS",
            auditable.action(),
            SecurityContextHolder.getContext().getAuthentication().getName(),
            joinPoint.getSignature().getName());
    }
}
```

### Pattern 4: Performance Logging

```java
@Aspect
@Component
public class PerformanceLoggingAspect {

    private static final Logger log = LoggerFactory.getLogger(
        PerformanceLoggingAspect.class);

    @Around("@annotation(com.example.logging.annotation.LogPerformance)")
    public Object logPerformance(ProceedingJoinPoint joinPoint)
            throws Throwable {

        long start = System.nanoTime();
        Object result = joinPoint.proceed();
        long durationMs = (System.nanoTime() - start) / 1_000_000;

        if (durationMs > 1000) {
            log.warn("SLOW method={}.{} duration={}ms",
                joinPoint.getTarget().getClass().getSimpleName(),
                joinPoint.getSignature().getName(),
                durationMs);
        } else {
            log.debug("PERF method={}.{} duration={}ms",
                joinPoint.getTarget().getClass().getSimpleName(),
                joinPoint.getSignature().getName(),
                durationMs);
        }

        return result;
    }
}
```

### Pattern 5: Security Logging

```java
@Component
public class SecurityEventLogger {

    private static final Logger secLog = LoggerFactory.getLogger("SECURITY");

    public void logLoginSuccess(String username, String ip) {
        secLog.info("LOGIN_SUCCESS user={} ip={}", username, ip);
    }

    public void logLoginFailure(String username, String ip, String reason) {
        secLog.warn("LOGIN_FAILURE user={} ip={} reason={}", username, ip, reason);
    }

    public void logAccessDenied(String username, String resource) {
        secLog.warn("ACCESS_DENIED user={} resource={}", username, resource);
    }

    public void logSuspiciousActivity(String ip, String detail) {
        secLog.error("SUSPICIOUS_ACTIVITY ip={} detail={}", ip, detail);
    }
}
```

---

## 10.7 Twelve-Factor App: Treat Logs as Event Streams

Theo [The Twelve-Factor App](https://12factor.net/logs):

> **"A twelve-factor app never concerns itself with routing or storage of its output stream."**

### Nguyên tắc

1. **Ghi ra stdout/stderr** — không ghi vào file trong app
2. **Execution environment** quyết định nơi logs đi đến
3. **App không biết** logs được lưu ở đâu, xử lý thế nào

### Áp dụng với Docker/Kubernetes

```
Container stdout ──▶ Docker logging driver ──▶ Fluentd ──▶ Elasticsearch
```

```xml
<!-- logback-spring.xml cho container environment -->
<springProfile name="docker">
    <root level="INFO">
        <appender-ref ref="CONSOLE"/>  <!-- Chỉ ghi ra stdout -->
    </root>
</springProfile>
```

---

## 10.8 Log Routing Architecture

### Agent Pattern

```
┌─────────────────────────────────────────┐
│              Host / VM                  │
│  ┌───────────┐  ┌───────────┐          │
│  │ Service A │  │ Service B │          │
│  │  stdout   │  │  stdout   │          │
│  └─────┬─────┘  └─────┬─────┘          │
│        └──────┬────────┘               │
│               ▼                        │
│        ┌─────────────┐                 │
│        │ Log Agent   │                 │  ← 1 agent per host
│        │ (Fluent Bit)│                 │
│        └──────┬──────┘                 │
└───────────────┼────────────────────────┘
                ▼
         Elasticsearch
```

### Sidecar Pattern (Kubernetes)

```
┌─────────────────────────────────────┐
│              Pod                    │
│  ┌──────────┐  ┌─────────────────┐ │
│  │   App    │  │  Log Sidecar    │ │
│  │Container │──│  (Fluent Bit)   │ │
│  └──────────┘  └────────┬────────┘ │
└──────────────────────────┼──────────┘
                           ▼
                    Elasticsearch
```

---

## 10.9 EFK Stack Alternative

Ngoài ELK (Elasticsearch, Logstash, Kibana), **EFK Stack** là lựa chọn phổ biến:

| Component | ELK Stack | EFK Stack |
|-----------|-----------|-----------|
| **Collector** | Logstash (nặng, ~1GB RAM) | Fluentd / Fluent Bit (nhẹ, ~50MB RAM) |
| **Storage** | Elasticsearch | Elasticsearch |
| **Visualization** | Kibana | Kibana |

### Khi nào dùng EFK?

- Kubernetes environments (Fluent Bit là default log collector)
- Cần tiết kiệm resources
- Không cần transform phức tạp

### Fluent Bit Configuration ví dụ

```ini
[INPUT]
    Name              tail
    Path              /var/log/containers/*.log
    Parser            docker
    Refresh_Interval  5

[FILTER]
    Name              kubernetes
    Match             *
    Kube_URL          https://kubernetes.default.svc:443

[OUTPUT]
    Name              es
    Match             *
    Host              elasticsearch
    Port              9200
    Index             k8s-logs
```

---

## 10.10 Log Retention & Cost Management

### Retention Policies

| Loại log | Hot (SSD) | Warm (HDD) | Cold (S3/Archive) | Delete |
|----------|-----------|------------|---------------------|--------|
| Error/Critical | 30 ngày | 90 ngày | 1 năm | Sau 1 năm |
| Application (INFO) | 7 ngày | 30 ngày | 90 ngày | Sau 90 ngày |
| Debug | 3 ngày | ❌ | ❌ | Sau 3 ngày |
| Audit | 30 ngày | 365 ngày | 7 năm | Theo compliance |
| Access logs | 7 ngày | 30 ngày | 90 ngày | Sau 90 ngày |

### Cost Optimization Tips

1. **Giảm log volume**: Không log healthcheck endpoints, static resources
2. **Sampling**: Chỉ log 10% debug logs trong production
3. **Compression**: Elasticsearch ILM tự động compress old indices
4. **Index lifecycle management (ILM)**: Tự động move/delete theo policy
5. **Chọn fields để index**: Không phải field nào cũng cần full-text search

> ⚠️ **Cost Alert:** Elasticsearch cluster cho 50 microservices có thể tốn $5,000-$20,000/tháng trên cloud. Hãy cân nhắc kỹ retention policy và log volume.

---

## 10.11 Microservice Logging Architecture Diagram

```
┌─────────────────────────────────────────────────────────────────────┐
│                         Client Requests                             │
└──────────────────────────────┬──────────────────────────────────────┘
                               │
                               ▼
┌──────────────────────────────────────────────────────────────────────┐
│                        API Gateway                                   │
│  • Generate traceId (nếu chưa có)                                   │
│  • Access logging                                                    │
│  • Rate limiting logs                                                │
└────────┬──────────────┬──────────────┬──────────────┬────────────────┘
         │              │              │              │
    ┌────▼────┐   ┌────▼────┐   ┌────▼────┐   ┌────▼────┐
    │User Svc │   │Order Svc│   │Pay Svc  │   │Notify   │
    │ INFO+   │   │ INFO+   │   │ WARN+   │   │ INFO+   │
    │ JSON    │   │ JSON    │   │ JSON    │   │ JSON    │
    └────┬────┘   └────┬────┘   └────┬────┘   └────┬────┘
         │              │              │              │
         └──────────────┴──────┬───────┴──────────────┘
                               │ stdout (JSON)
                               ▼
┌──────────────────────────────────────────────────────────────────────┐
│                    Log Collection Layer                               │
│              Fluent Bit / Logstash / Filebeat                        │
│  • Parse JSON  • Add metadata  • Filter  • Buffer                   │
└──────────────────────────────┬───────────────────────────────────────┘
                               │
                               ▼
┌──────────────────────────────────────────────────────────────────────┐
│                    Elasticsearch Cluster                              │
│  • Index: service-{name}-{date}                                      │
│  • ILM: hot → warm → cold → delete                                  │
└───────────────┬──────────────────────────┬───────────────────────────┘
                │                          │
         ┌──────▼──────┐           ┌───────▼───────┐
         │   Kibana    │           │   Grafana     │
         │ (Search &   │           │ (Dashboards   │
         │  Discover)  │           │  & Alerting)  │
         └─────────────┘           └───────────────┘
```

---

## 10.12 Production-Ready Logging Checklist

- [ ] Tất cả services dùng chung structured JSON log format
- [ ] TraceId/SpanId có trong mọi log entry
- [ ] Centralized log aggregation đã setup (ELK/EFK)
- [ ] Log levels phù hợp theo environment
- [ ] Sensitive data không xuất hiện trong logs
- [ ] Request/Response logging cho tất cả API endpoints
- [ ] Error logs có đầy đủ context (request info, stack trace)
- [ ] Audit logging cho security-sensitive operations
- [ ] Performance logging cho slow operations
- [ ] Log retention policy đã cấu hình
- [ ] Alerting rules cho ERROR patterns
- [ ] Dashboard cho log metrics (error rate, latency)
- [ ] Healthcheck endpoints cho logging infrastructure
- [ ] Runbook cho on-call team khi nhận alerts

---

## 10.13 Tổng kết

| Chủ đề | Key Takeaway |
|--------|-------------|
| Centralized logging | Bắt buộc cho microservices |
| Chuẩn hóa format | JSON structured, thống nhất cross-services |
| Correlation | TraceId là sợi dây kết nối tất cả |
| Log levels | Khác nhau theo environment |
| 12-Factor | Logs = event streams, ghi ra stdout |
| Cost | Cân nhắc retention, sampling, compression |

> 📖 **Tiếp theo:** [Chương 11 - Advanced Topics](11-advanced-topics.md) sẽ đi sâu vào các kỹ thuật logging nâng cao dành cho Senior Developer.
