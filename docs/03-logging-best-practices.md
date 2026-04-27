# Chương 3: Best Practices Logging (Junior → Senior)

[← Chương 2: SLF4J và Logback](./02-slf4j-logback.md) | [Chương 4: MDC →](./04-mdc-context.md)

---

Chương này chia best practices theo **cấp độ kinh nghiệm** — từ Junior đến Senior. Mỗi phần đều có ví dụ code thực tế từ project.

---

## 🟢 Junior Level

### 3.1 Dùng Parameterized Messages `{}` thay vì String Concatenation

Đây là best practice **quan trọng nhất** và **dễ áp dụng nhất**.

```java
// ❌ KHÔNG NÊN — String luôn bị tạo dù log level tắt
log.debug("Processing order " + orderId + " for user " + userId);

// ✅ NÊN — SLF4J parameterized message
log.debug("Processing order {} for user {}", orderId, userId);
```

**Tại sao?** Với string concatenation, Java phải:
1. Gọi `orderId.toString()`
2. Tạo StringBuilder
3. Nối chuỗi
4. Tạo String mới

Tất cả xảy ra **trước khi** method `debug()` được gọi — dù log level là INFO (tức DEBUG bị tắt).

Với parameterized message, SLF4J chỉ format khi thực sự cần ghi log.

Ví dụ thực tế trong project:

```java
// Từ file: src/main/java/com/example/logging/service/OrderService.java
log.info("Order created: id={}, product={}, quantity={}, price={}, status={}",
        id, order.getProductName(), order.getQuantity(), order.getPrice(), order.getStatus());

log.debug("Looking up order by id={}", id);
log.warn("Order not found: id={}, requestId={}", id, MDC.get("requestId"));
```

### 3.2 Chọn đúng Log Level

| Tình huống | Level | Ví dụ |
|-----------|-------|-------|
| Flow chi tiết, loop iteration | TRACE | `log.trace("Processing item {} of {}", i, total)` |
| Giá trị biến, internal state | DEBUG | `log.debug("Found user: id={}", id)` |
| Business event, request đến | INFO | `log.info("Order created: id={}", id)` |
| Bất thường nhưng xử lý được | WARN | `log.warn("Slow method: {}ms", duration)` |
| Lỗi nghiêm trọng | ERROR | `log.error("DB connection failed", e)` |

> ⚠️ **Sai lầm phổ biến**: Dùng `ERROR` cho mọi thứ → alert fatigue (cảnh báo quá nhiều, không ai quan tâm nữa).

```java
// ❌ KHÔNG NÊN — user not found không phải ERROR
log.error("User not found: id={}", id);

// ✅ NÊN — đây là tình huống bình thường, dùng WARN
log.warn("User not found: id={}", id);
```

### 3.3 Log ở đầu vào và đầu ra Method

Xem ví dụ AOP logging trong project — log tự động cho mọi method:

```java
// Từ file: src/main/java/com/example/logging/aspect/LoggingAspect.java
@Around("execution(* com.example.logging.controller..*(..)) || execution(* com.example.logging.service..*(..))")
public Object logMethodExecution(ProceedingJoinPoint joinPoint) throws Throwable {
    String className = joinPoint.getTarget().getClass().getSimpleName();
    String methodName = joinPoint.getSignature().getName();

    log.debug("→ Entering {}.{}()", className, methodName);      // đầu vào
    long start = System.currentTimeMillis();

    try {
        Object result = joinPoint.proceed();
        long duration = System.currentTimeMillis() - start;
        log.debug("← Exiting {}.{}(), duration={}ms",            // đầu ra
                className, methodName, duration);
        return result;
    } catch (Throwable ex) {
        long duration = System.currentTimeMillis() - start;
        log.error("✗ Exception in {}.{}() after {}ms: {}",       // khi lỗi
                className, methodName, duration, ex.getMessage());
        throw ex;
    }
}
```

**Lợi ích**: Khi có lỗi, bạn biết chính xác method nào fail, mất bao lâu, và lỗi gì.

### 3.4 Không Log Sensitive Data

```java
// ❌ TUYỆT ĐỐI KHÔNG — vi phạm bảo mật
log.info("User login: username={}, password={}", username, password);
log.info("Payment: card={}", creditCardNumber);
log.debug("JWT token: {}", token);
log.info("User data: {}", user);  // nếu User.toString() chứa email, phone

// ✅ NÊN
log.info("User login: username={}", username);
log.info("Payment: card=****{}", lastFourDigits);
log.debug("JWT token present: {}", token != null);
log.info("User data: id={}, name={}", user.getId(), user.getName());
```

> 🔒 **Lưu ý**: Trong project này, [`UserService.java`](../src/main/java/com/example/logging/service/UserService.java) chỉ log `id` và `name`, không log `email`:
> ```java
> log.debug("Found user: id={}, name={}", user.getId(), user.getName());
> ```

---

## 🟡 Mid Level

### 3.5 Structured Logging (Key-Value Pairs)

Thay vì viết prose (câu văn), hãy viết **key-value pairs** để log dễ parse bằng máy:

```java
// ❌ Khó parse bằng máy
log.info("Created order number 42 for product Laptop with quantity 1 at price 999.99");

// ✅ Structured — dễ search, filter, aggregate
log.info("Order created: id={}, product={}, quantity={}, price={}, status={}",
        id, order.getProductName(), order.getQuantity(), order.getPrice(), order.getStatus());
```

Kết hợp với `LogstashEncoder` trong [`logback-spring.xml`](../src/main/resources/logback-spring.xml), output JSON sẽ chứa đầy đủ thông tin để query trong Kibana:

```json
{
  "message": "Order created: id=42, product=Laptop, quantity=1, price=999.99, status=CREATED",
  "traceId": "abc123",
  "requestId": "a1b2c3d4"
}
```

### 3.6 Contextual Logging — Thêm Context cho Log Message

Log message nên trả lời được: **Ai? Làm gì? Với cái gì? Kết quả thế nào?**

```java
// ❌ Thiếu context
log.info("Order created");
log.error("Failed");

// ✅ Đủ context
log.info("Order created: id={}, product={}, quantity={}, price={}, status={}",
        id, product, quantity, price, status);
log.error("Order processing failed: orderId={}, reason={}, requestId={}",
        orderId, e.getMessage(), MDC.get("requestId"), e);
```

Ví dụ thực tế — xem [`RequestLoggingFilter.java`](../src/main/java/com/example/logging/filter/RequestLoggingFilter.java):

```java
// Log request đến với đầy đủ context
log.info(">>> Incoming request: method={}, uri={}, queryParams={}, requestId={}",
        method, uri, queryString, MDC.get("requestId"));

// Log response với status và duration
log.info("<<< Request completed: method={}, uri={}, status={}, duration={}ms, requestId={}",
        method, uri, status, duration, MDC.get("requestId"));
```

### 3.7 Exception Logging đúng cách

**Quy tắc vàng**: Truyền exception object làm **tham số cuối cùng** của `log.error()`.

```java
// ❌ Mất stack trace
log.error("Error: " + e.getMessage());
log.error("Error: {}", e.getMessage());

// ❌ toString() không có stack trace đầy đủ
log.error("Error: {}", e);

// ✅ ĐÚNG — exception object là tham số cuối, SLF4J tự in stack trace
log.error("Order processing failed: reason={}", e.getMessage(), e);
```

Ví dụ thực tế trong project:

```java
// Từ file: src/main/java/com/example/logging/service/OrderService.java
public void demonstrateExceptionLogging() {
    try {
        throw new IllegalStateException("Simulated processing failure");
    } catch (IllegalStateException e) {
        // Best practice: log context + exception object
        log.error("Order processing failed: reason={}, requestId={}",
                e.getMessage(), MDC.get("requestId"), e);
    }
}
```

```java
// Từ file: src/main/java/com/example/logging/exception/GlobalExceptionHandler.java
@ExceptionHandler(Exception.class)
public ResponseEntity<Map<String, Object>> handleGenericException(Exception ex) {
    log.error("Unhandled exception: traceId={}, spanId={}",
            MDC.get("traceId"), MDC.get("spanId"), ex);  // ex ở cuối → có stack trace
    // ...
}
```

### 3.8 Performance: isDebugEnabled()

Với parameterized message, bạn **không cần** `isDebugEnabled()` trong hầu hết trường hợp:

```java
// Không cần guard — parameterized message đủ hiệu quả
log.debug("Order count: {}", orders.size());

// CẦN guard — khi tham số tốn chi phí tính toán
if (log.isDebugEnabled()) {
    String expensiveJson = objectMapper.writeValueAsString(largeObject);
    log.debug("Full payload: {}", expensiveJson);
}

// CẦN guard — khi gọi method tốn thời gian
if (log.isDebugEnabled()) {
    log.debug("Order details: {}", order.toDetailedString());  // method tốn 50ms
}
```

### 3.9 Logging trong Async Code

Khi dùng `@Async` hoặc `CompletableFuture`, MDC context **không tự động** truyền sang thread mới. Xem chi tiết ở [Chương 4: MDC](./04-mdc-context.md).

```java
// ❌ MDC bị mất trong async thread
@Async
public void processAsync(Long orderId) {
    log.info("Processing order: {}, requestId={}", orderId, MDC.get("requestId"));
    // requestId = null! vì khác thread
}

// ✅ Copy MDC trước khi chuyển thread
public void processAsync(Long orderId) {
    Map<String, String> mdcContext = MDC.getCopyOfContextMap();
    CompletableFuture.runAsync(() -> {
        MDC.setContextMap(mdcContext);
        try {
            log.info("Processing order: {}, requestId={}", orderId, MDC.get("requestId"));
        } finally {
            MDC.clear();
        }
    });
}
```

---

## 🔴 Senior Level

### 3.10 Correlation ID Pattern

Trong hệ thống microservices, một request có thể đi qua nhiều service. **Correlation ID** (hay **traceId**) giúp liên kết tất cả log lại với nhau.

```
User → API Gateway → Order Service → Payment Service → Notification Service
         ↓                ↓                ↓                   ↓
      traceId=abc      traceId=abc      traceId=abc        traceId=abc
```

Project này sử dụng **Micrometer Tracing + Brave** (xem [`pom.xml`](../pom.xml)):

```xml
<dependency>
    <groupId>io.micrometer</groupId>
    <artifactId>micrometer-tracing-bridge-brave</artifactId>
</dependency>
<dependency>
    <groupId>io.zipkin.reporter2</groupId>
    <artifactId>zipkin-reporter-brave</artifactId>
</dependency>
```

Và trong [`application.yml`](../src/main/resources/application.yml):

```yaml
management:
  tracing:
    sampling:
      probability: 1.0   # Trace 100% requests
  zipkin:
    tracing:
      endpoint: http://localhost:9411/api/v2/spans
```

`traceId` và `spanId` tự động được thêm vào MDC và xuất hiện trong log pattern:

```
%X{traceId:-}  %X{spanId:-}
```

### 3.11 Log Aggregation Strategy

Khi có nhiều instance/service, bạn cần **tập trung log** vào một nơi:

```
┌─────────────┐    ┌─────────────┐    ┌─────────────┐
│ Service A   │    │ Service B   │    │ Service C   │
│ (JSON logs) │    │ (JSON logs) │    │ (JSON logs) │
└──────┬──────┘    └──────┬──────┘    └──────┬──────┘
       │                  │                  │
       └──────────────────┼──────────────────┘
                          │
                ┌─────────▼─────────┐
                │     Logstash      │  ← Parse, transform
                └─────────┬─────────┘
                          │
                ┌─────────▼─────────┐
                │  Elasticsearch    │  ← Index, store
                └─────────┬─────────┘
                          │
                ┌─────────▼─────────┐
                │     Kibana        │  ← Search, visualize
                └───────────────────┘
```

Project này đã setup đầy đủ ELK Stack trong [`docker-compose.yml`](../docker-compose.yml).

### 3.12 Log Sampling cho High-Throughput Systems

Khi hệ thống xử lý hàng triệu request/giây, log 100% sẽ:
- Tốn ổ cứng khủng khiếp
- Làm chậm ứng dụng
- Elasticsearch bị quá tải

**Giải pháp**: Log sampling — chỉ log một phần request.

```java
// Sampling 1% requests cho DEBUG level
private final AtomicLong requestCounter = new AtomicLong(0);

public void processRequest(Request req) {
    boolean shouldLogDebug = requestCounter.incrementAndGet() % 100 == 0;
    if (shouldLogDebug) {
        log.debug("Sampled request details: {}", req);
    }
    log.info("Request processed: id={}", req.getId());  // luôn log INFO
}
```

Hoặc dùng Micrometer tracing sampling:

```yaml
# Từ file: src/main/resources/application.yml
management:
  tracing:
    sampling:
      probability: 1.0    # Production: đổi thành 0.1 (10%) hoặc 0.01 (1%)
```

### 3.13 Audit Logging vs Application Logging

| Tiêu chí | Application Logging | Audit Logging |
|----------|-------------------|---------------|
| Mục đích | Debug, monitor | Compliance, security |
| Ai đọc | Developer, DevOps | Auditor, security team |
| Retention | 7-30 ngày | 1-7 năm |
| Immutable | Không bắt buộc | **Bắt buộc** (không được sửa/xóa) |
| Nội dung | Technical details | Who did what, when |
| Level | TRACE → ERROR | Thường là INFO |

```java
// Application log
log.info("Order created: id={}, product={}", id, product);

// Audit log — dùng Logger riêng, output riêng
private static final Logger auditLog = LoggerFactory.getLogger("AUDIT");

auditLog.info("action=ORDER_CREATED, userId={}, orderId={}, ip={}, timestamp={}",
        MDC.get("userId"), orderId, MDC.get("clientIp"), Instant.now());
```

### 3.14 Security Logging

Các sự kiện security **luôn phải được log**:

```java
// Authentication events
log.info("Login successful: userId={}, ip={}", userId, clientIp);
log.warn("Login failed: username={}, ip={}, attempts={}", username, clientIp, failCount);
log.warn("Account locked: userId={}, reason=too_many_failed_attempts", userId);

// Authorization failures
log.warn("Access denied: userId={}, resource={}, action={}", userId, resource, action);

// Suspicious activity
log.error("Possible attack: ip={}, pattern=SQL_INJECTION, payload={}", clientIp, sanitized);
```

Trong project, [`GlobalExceptionHandler.java`](../src/main/java/com/example/logging/exception/GlobalExceptionHandler.java) log mọi exception kèm traceId:

```java
log.error("Unhandled exception: traceId={}, spanId={}",
        MDC.get("traceId"), MDC.get("spanId"), ex);
```

### 3.15 Compliance Logging (GDPR, PCI-DSS)

| Quy định | Yêu cầu về Logging |
|----------|-------------------|
| **GDPR** | Không log PII (Personally Identifiable Information) hoặc phải encrypt |
| **PCI-DSS** | Không log đầy đủ credit card number, CVV |
| **HIPAA** | Không log thông tin sức khỏe bệnh nhân |

```java
// ❌ Vi phạm GDPR
log.info("User: name={}, email={}, phone={}, address={}", name, email, phone, address);

// ✅ Tuân thủ — mask hoặc hash
log.info("User: id={}, email={}***@{}", userId, email.substring(0, 2), domain);

// ✅ Hoặc dùng pattern logging — không log PII
log.info("User action: userId={}, action={}", userId, action);
```

### 3.16 Cost Optimization — Quản lý Log Volume

Log tốn tiền! Đặc biệt khi dùng cloud log services (Datadog, Splunk, CloudWatch).

| Chiến lược | Mô tả | Tiết kiệm |
|-----------|-------|----------|
| Đúng log level | Production chỉ bật INFO+ | ~60-80% |
| Log sampling | Chỉ log 10% DEBUG | ~90% DEBUG |
| Rolling policy | `totalSizeCap=1GB` | Giới hạn disk |
| Structured logging | JSON nhỏ gọn hơn prose | ~20-30% |
| Exclude noisy loggers | Tắt framework debug log | ~40-50% |
| Log retention | Xóa log cũ sau 30 ngày | Giới hạn storage |

```xml
<!-- Từ file: src/main/resources/logback-spring.xml — đã áp dụng -->
<rollingPolicy class="ch.qos.logback.core.rolling.SizeAndTimeBasedRollingPolicy">
    <maxFileSize>50MB</maxFileSize>    <!-- giới hạn mỗi file -->
    <maxHistory>30</maxHistory>        <!-- giữ 30 ngày -->
    <totalSizeCap>1GB</totalSizeCap>  <!-- tổng tối đa 1GB -->
</rollingPolicy>
```

---

## 📋 Bảng Do's and Don'ts

### ✅ DO (Nên làm)

| # | Practice | Ví dụ |
|---|---------|-------|
| 1 | Dùng parameterized messages | `log.info("id={}", id)` |
| 2 | Chọn đúng log level | WARN cho "not found", ERROR cho exception |
| 3 | Truyền exception object làm param cuối | `log.error("msg", e)` |
| 4 | Thêm context (who, what, result) | `log.info("Order created: id={}, user={}", id, userId)` |
| 5 | Dùng MDC cho cross-cutting context | `MDC.put("requestId", uuid)` |
| 6 | Structured key-value format | `action=CREATE, orderId=42, status=OK` |
| 7 | Log ở boundary (entry/exit) | AOP hoặc Filter logging |
| 8 | Set `additivity="false"` | Tránh duplicate log |
| 9 | Dùng Rolling Policy | `SizeAndTimeBasedRollingPolicy` |
| 10 | Log security events | Login success/failure, access denied |

### ❌ DON'T (Không nên làm)

| # | Anti-pattern | Lý do |
|---|-------------|-------|
| 1 | String concatenation | Performance waste |
| 2 | `System.out.println()` | Không có level, timestamp, thread |
| 3 | Log sensitive data | Bảo mật, compliance |
| 4 | Log + re-throw | Duplicate log |
| 5 | Catch và swallow exception | Mất stack trace |
| 6 | Log trong tight loop | Performance, disk space |
| 7 | Dùng `%C`, `%M`, `%L` trong production | Tạo stack trace → chậm |
| 8 | Dùng ERROR cho expected case | Alert fatigue |
| 9 | Log quá nhiều ở INFO level | Tốn disk, khó tìm thông tin quan trọng |
| 10 | Quên cleanup MDC | Memory leak |

---

## Tóm tắt

| Level | Bạn cần biết |
|-------|-------------|
| **Junior** | Parameterized `{}`, đúng log level, không log sensitive data |
| **Mid** | Structured logging, exception đúng cách, contextual logging |
| **Senior** | Correlation ID, audit log, compliance, cost optimization, sampling |

> 👉 Tiếp theo: [Chương 4: MDC (Mapped Diagnostic Context)](./04-mdc-context.md) — Tìm hiểu MDC để thêm requestId, userId vào mọi log message.
