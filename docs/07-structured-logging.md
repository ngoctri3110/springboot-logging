# Chương 7: Structured Logging (JSON Logging)

## Mục lục
- [1. Plain Text vs Structured Logging](#1-plain-text-vs-structured-logging)
- [2. Tại sao Microservices cần Structured Logging](#2-tại-sao-microservices-cần-structured-logging)
- [3. Logstash Logback Encoder](#3-logstash-logback-encoder)
- [4. Cấu hình JSON Output](#4-cấu-hình-json-output)
- [5. Custom Fields](#5-custom-fields)
- [6. Markers](#6-markers)
- [7. StructuredArguments](#7-structuredarguments)
- [8. Log Format chuẩn cho Microservices](#8-log-format-chuẩn-cho-microservices)
- [9. Filtering và Searching](#9-filtering-và-searching)
- [10. Performance Impact](#10-performance-impact)
- [11. Example Output](#11-example-output)

---

## 1. Plain Text vs Structured Logging

### Plain Text Log
```
2024-01-15 10:30:45.123 [http-nio-8080-exec-1] [abc123] [def456] INFO  c.e.l.service.OrderService - Order created successfully for userId=user-42, orderId=ORD-001, amount=150.00
```

### Structured (JSON) Log
```json
{
  "@timestamp": "2024-01-15T10:30:45.123Z",
  "level": "INFO",
  "thread": "http-nio-8080-exec-1",
  "logger": "com.example.logging.service.OrderService",
  "message": "Order created successfully",
  "traceId": "abc123",
  "spanId": "def456",
  "userId": "user-42",
  "orderId": "ORD-001",
  "amount": 150.00,
  "service": "springboot-logging-demo"
}
```

### So sánh

| Tiêu chí | Plain Text | Structured (JSON) |
|----------|-----------|-------------------|
| Đọc bằng mắt | ✅ Dễ đọc | ❌ Khó đọc hơn |
| Parse bằng máy | ❌ Cần regex | ✅ JSON.parse() |
| Search/Filter | ❌ Grep text | ✅ Query theo field |
| Aggregation | ❌ Rất khó | ✅ Dễ dàng |
| Schema evolution | ❌ Dễ broken | ✅ Thêm field linh hoạt |
| Storage | ✅ Nhỏ hơn | ❌ Lớn hơn ~30-50% |
| Integration tools | ❌ Hạn chế | ✅ ELK, Splunk, Datadog |

> **💡 Quy tắc**: Dùng Plain Text cho development (console), JSON cho production (gửi tới ELK/Splunk).

---

## 2. Tại sao Microservices cần Structured Logging

Trong kiến trúc microservices, bạn có **hàng chục services**, mỗi service tạo ra **hàng nghìn log lines/giây**. Để có thể:

1. **Tìm kiếm nhanh**: Query `traceId = "abc123"` thay vì grep text
2. **Phân tích tự động**: Đếm số lỗi, tính latency trung bình
3. **Tương quan (correlation)**: Kết nối logs từ nhiều services qua traceId
4. **Alerting**: Tạo alert khi `level = "ERROR" AND service = "payment-service"`
5. **Dashboard**: Visualize log patterns (error rate, latency distribution)

```
┌──────────┐     ┌──────────┐     ┌──────────┐
│ Service A │     │ Service B │     │ Service C │
│  (JSON)   │     │  (JSON)   │     │  (JSON)   │
└────┬──────┘     └────┬──────┘     └────┬──────┘
     │                  │                  │
     └──────────┬───────┴──────────────────┘
                │
         ┌──────▼──────┐
         │   Logstash   │  ← Parse JSON, enrich
         └──────┬──────┘
                │
         ┌──────▼──────┐
         │Elasticsearch│  ← Index, search
         └──────┬──────┘
                │
         ┌──────▼──────┐
         │   Kibana     │  ← Visualize, alert
         └─────────────┘
```

---

## 3. Logstash Logback Encoder

Thêm dependency vào `pom.xml`:

```xml
<dependency>
    <groupId>net.logstash.logback</groupId>
    <artifactId>logstash-logback-encoder</artifactId>
    <version>7.4</version>
</dependency>
```

Thư viện này cung cấp:
- **`LogstashEncoder`**: Encode log events thành JSON
- **`LogstashTcpSocketAppender`**: Gửi JSON logs qua TCP tới Logstash
- **`StructuredArguments`**: Thêm key-value pairs vào JSON output
- **`Markers`**: Gắn tag/category cho log events

> 📁 Xem file [`pom.xml`](../pom.xml) của project.

---

## 4. Cấu hình JSON Output

### File Appender với JSON (Production)

Trong [`logback-spring.xml`](../src/main/resources/logback-spring.xml):

```xml
<!-- JSON File Appender cho production -->
<appender name="JSON_FILE" class="ch.qos.logback.core.rolling.RollingFileAppender">
    <file>logs/app.json</file>
    <rollingPolicy class="ch.qos.logback.core.rolling.SizeAndTimeBasedRollingPolicy">
        <fileNamePattern>logs/app-%d{yyyy-MM-dd}.%i.json.gz</fileNamePattern>
        <maxFileSize>50MB</maxFileSize>
        <maxHistory>30</maxHistory>
        <totalSizeCap>1GB</totalSizeCap>
    </rollingPolicy>
    <encoder class="net.logstash.logback.encoder.LogstashEncoder">
        <includeMdcKeyName>traceId</includeMdcKeyName>
        <includeMdcKeyName>spanId</includeMdcKeyName>
        <includeMdcKeyName>requestId</includeMdcKeyName>
        <includeMdcKeyName>userId</includeMdcKeyName>
        <customFields>{"service":"springboot-logging-demo","env":"prod"}</customFields>
    </encoder>
</appender>
```

### TCP Appender cho Logstash (Docker)

```xml
<springProfile name="docker">
    <appender name="LOGSTASH" class="net.logstash.logback.appender.LogstashTcpSocketAppender">
        <destination>logstash:5000</destination>
        <encoder class="net.logstash.logback.encoder.LogstashEncoder">
            <customFields>{"service":"springboot-logging-demo"}</customFields>
        </encoder>
    </appender>
</springProfile>
```

### LogstashEncoder Options

| Option | Mô tả | Ví dụ |
|--------|--------|-------|
| `customFields` | Thêm fields cố định | `{"service":"my-app"}` |
| `includeMdcKeyName` | Chỉ include MDC keys cụ thể | `traceId`, `userId` |
| `excludeMdcKeyName` | Loại bỏ MDC keys | `password` |
| `includeCallerData` | Thêm file/line info | `true` (tốn performance) |
| `shortenedLoggerNameLength` | Rút gọn logger name | `36` |
| `timestampPattern` | Format timestamp | `yyyy-MM-dd'T'HH:mm:ss.SSS` |

---

## 5. Custom Fields

### Static Custom Fields (cấu hình)

```xml
<encoder class="net.logstash.logback.encoder.LogstashEncoder">
    <customFields>{
        "service": "order-service",
        "version": "1.2.3",
        "environment": "production",
        "team": "backend"
    }</customFields>
</encoder>
```

### Dynamic Custom Fields (trong code)

Sử dụng MDC để thêm fields runtime:

```java
import org.slf4j.MDC;

// Trong Filter hoặc Interceptor
MDC.put("userId", currentUser.getId());
MDC.put("tenantId", currentTenant.getId());
MDC.put("action", "CREATE_ORDER");

// Log message - MDC fields tự động xuất hiện trong JSON
log.info("Processing order");

// Cleanup
MDC.remove("userId");
MDC.remove("tenantId");
MDC.remove("action");
```

Output JSON:
```json
{
  "message": "Processing order",
  "userId": "user-42",
  "tenantId": "tenant-abc",
  "action": "CREATE_ORDER",
  "service": "order-service"
}
```

---

## 6. Markers

Markers cho phép **phân loại** log events:

```java
import org.slf4j.Marker;
import org.slf4j.MarkerFactory;

public class OrderService {
    private static final Marker AUDIT = MarkerFactory.getMarker("AUDIT");
    private static final Marker SECURITY = MarkerFactory.getMarker("SECURITY");
    private static final Marker PERFORMANCE = MarkerFactory.getMarker("PERFORMANCE");

    public void createOrder(Order order) {
        // Audit log
        log.info(AUDIT, "Order created: orderId={}, userId={}", 
                order.getId(), order.getUserId());
    }

    public void login(String username) {
        // Security log
        log.info(SECURITY, "User login attempt: username={}", username);
    }

    public void processPayment(Order order) {
        long start = System.currentTimeMillis();
        // ... process
        long duration = System.currentTimeMillis() - start;
        
        // Performance log
        log.info(PERFORMANCE, "Payment processed in {}ms", duration);
    }
}
```

JSON output sẽ có field `"tags": ["AUDIT"]`:
```json
{
  "message": "Order created: orderId=ORD-001, userId=user-42",
  "tags": ["AUDIT"],
  "level": "INFO"
}
```

### Filter theo Marker trong Kibana:
```
tags: "AUDIT"           → Tất cả audit logs
tags: "SECURITY"        → Tất cả security logs
tags: "PERFORMANCE"     → Tất cả performance logs
```

---

## 7. StructuredArguments

`StructuredArguments` từ thư viện logstash-logback-encoder cho phép thêm **key-value pairs** vào JSON output:

```java
import static net.logstash.logback.argument.StructuredArguments.*;

public class OrderService {
    
    public void createOrder(Order order) {
        // keyValue() - thêm key-value vào JSON, hiển thị "orderId=ORD-001" trong message
        log.info("Order created: {}", keyValue("orderId", order.getId()));
        
        // value() - chỉ hiển thị value trong message, nhưng vẫn thêm vào JSON
        log.info("Processing order {}", value("orderId", order.getId()));
        
        // entries() - thêm nhiều fields từ Map
        Map<String, Object> orderInfo = Map.of(
            "orderId", order.getId(),
            "amount", order.getAmount(),
            "status", order.getStatus()
        );
        log.info("Order details: {}", entries(orderInfo));
        
        // kv() - shorthand cho keyValue
        log.info("Order {} with amount {}", 
                kv("orderId", order.getId()),
                kv("amount", order.getAmount()));
    }
}
```

### Output comparison

**Plain text message**: `Order created: orderId=ORD-001`

**JSON output**:
```json
{
  "message": "Order created: orderId=ORD-001",
  "orderId": "ORD-001",
  "level": "INFO"
}
```

> **💡 Tip**: `StructuredArguments` là cách tốt nhất để thêm searchable fields vào JSON log mà không cần MDC.

### So sánh MDC vs StructuredArguments

| Tiêu chí | MDC | StructuredArguments |
|----------|-----|---------------------|
| Scope | Toàn bộ thread/request | Chỉ 1 log statement |
| Cleanup | Cần MDC.remove() | Tự động |
| Use case | requestId, userId, traceId | Business data per log |
| Thread safety | ThreadLocal | Method parameter |

---

## 8. Log Format chuẩn cho Microservices

Đề xuất **JSON schema chuẩn** cho tất cả microservices:

```json
{
  "@timestamp": "2024-01-15T10:30:45.123Z",
  "level": "INFO",
  "logger": "com.example.service.OrderService",
  "thread": "http-nio-8080-exec-1",
  "message": "Order created successfully",
  
  "traceId": "64f8e8b2a1c3d4e5f6a7b8c9",
  "spanId": "a1b2c3d4e5f6",
  "parentSpanId": "f6e5d4c3b2a1",
  
  "service": "order-service",
  "version": "1.2.3",
  "environment": "production",
  "host": "order-service-pod-abc123",
  
  "requestId": "req-uuid-here",
  "userId": "user-42",
  "tenantId": "tenant-abc",
  
  "exception": {
    "class": "java.lang.RuntimeException",
    "message": "Connection timeout",
    "stackTrace": "..."
  }
}
```

### Quy tắc đặt tên fields
- Dùng **camelCase**: `traceId`, `spanId`, `userId`
- Prefix cho business fields: `order.id`, `payment.amount`
- Timestamp luôn ở **ISO 8601** format
- Service name phải **unique** across cluster

---

## 9. Filtering và Searching

### Với Kibana KQL (Kibana Query Language)

```
# Tìm tất cả errors của order-service
level: "ERROR" AND service: "order-service"

# Tìm theo traceId
traceId: "64f8e8b2a1c3d4e5f6a7b8c9"

# Tìm orders của user cụ thể
userId: "user-42" AND message: "Order created"

# Tìm slow requests (latency > 1000ms)
duration: > 1000

# Audit logs trong 24h qua
tags: "AUDIT" AND @timestamp > now-24h
```

### Với Elasticsearch Query DSL

```json
{
  "query": {
    "bool": {
      "must": [
        { "match": { "level": "ERROR" } },
        { "match": { "service": "order-service" } }
      ],
      "filter": [
        { "range": { "@timestamp": { "gte": "now-1h" } } }
      ]
    }
  }
}
```

> **💡 Structured logging biến việc tìm log từ "grep cầu may" thành "query chính xác".**

---

## 10. Performance Impact

### Benchmarks (approximate)

| Appender | Throughput (events/sec) | Overhead |
|----------|------------------------|----------|
| Console (plain text) | ~500,000 | Baseline |
| Console (JSON) | ~350,000 | -30% |
| File (plain text) | ~450,000 | -10% |
| File (JSON) | ~300,000 | -40% |
| TCP → Logstash (JSON) | ~200,000 | -60% |
| Async + TCP (JSON) | ~400,000 | -20% |

### Tối ưu performance

```xml
<!-- Sử dụng AsyncAppender để giảm impact -->
<appender name="ASYNC_JSON" class="ch.qos.logback.classic.AsyncAppender">
    <queueSize>1024</queueSize>
    <discardingThreshold>0</discardingThreshold>
    <neverBlock>true</neverBlock>
    <appender-ref ref="JSON_FILE" />
</appender>
```

> **⚠️ Cảnh báo**: `neverBlock=true` có thể **mất log** khi queue đầy. Chỉ dùng khi throughput quan trọng hơn log completeness.

### Recommendations
- **Development**: Console plain text (dễ đọc, nhanh)
- **Production**: Async + JSON file hoặc Async + TCP Logstash
- **High-throughput**: Sampling + Async + JSON

---

## 11. Example Output

### Console (Development)
```
2024-01-15 10:30:45.123 [http-nio-8080-exec-1] [64f8e8b2a1c3d4e5] [a1b2c3d4e5f6] INFO  c.e.l.controller.OrderController - Received request to create order
2024-01-15 10:30:45.156 [http-nio-8080-exec-1] [64f8e8b2a1c3d4e5] [a1b2c3d4e5f6] INFO  c.e.l.service.OrderService - Order created: orderId=ORD-001, amount=150.00
2024-01-15 10:30:45.189 [http-nio-8080-exec-1] [64f8e8b2a1c3d4e5] [a1b2c3d4e5f6] INFO  c.e.l.filter.RequestLoggingFilter - POST /api/orders 201 66ms
```

### JSON (Production)
```json
{
  "@timestamp": "2024-01-15T10:30:45.123+07:00",
  "@version": "1",
  "message": "Order created: orderId=ORD-001, amount=150.00",
  "logger_name": "com.example.logging.service.OrderService",
  "thread_name": "http-nio-8080-exec-1",
  "level": "INFO",
  "level_value": 20000,
  "traceId": "64f8e8b2a1c3d4e5f6a7b8c9",
  "spanId": "a1b2c3d4e5f6",
  "requestId": "req-550e8400-e29b-41d4-a716-446655440000",
  "userId": "user-42",
  "orderId": "ORD-001",
  "amount": 150.00,
  "service": "springboot-logging-demo",
  "env": "prod"
}
```

---

## Tổng kết

| Concept | Khi nào dùng |
|---------|-------------|
| Plain text log | Development, debugging local |
| JSON log (file) | Production, log rotation |
| JSON log (TCP) | Gửi tới ELK/Splunk |
| MDC fields | Request-scoped data (traceId, userId) |
| StructuredArguments | Per-log business data |
| Markers | Phân loại logs (AUDIT, SECURITY) |
| AsyncAppender | High-throughput production |

> **📖 Tiếp theo**: [Chương 8: ELK Stack](./08-elk-stack.md) - Tập trung hóa và visualize structured logs.
