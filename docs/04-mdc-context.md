# Chương 4: MDC (Mapped Diagnostic Context)

[← Chương 3: Best Practices](./03-logging-best-practices.md) | [Về trang chính →](./README.md)

---

## 4.1 MDC là gì?

**MDC (Mapped Diagnostic Context)** là một cơ chế của SLF4J/Logback cho phép bạn **đính kèm thông tin context** vào mọi log message trong cùng một thread, mà không cần truyền thông tin đó qua từng method.

Hãy tưởng tượng: Bạn có 100 request chạy đồng thời trên server. Khi đọc log, làm sao phân biệt log nào thuộc request nào?

```
# Không có MDC — không biết log nào thuộc request nào
INFO  OrderService - Order created: id=42
INFO  OrderService - Order created: id=43
ERROR OrderService - Order processing failed
INFO  UserService  - User found: id=1
```

```
# Có MDC — rõ ràng từng request
INFO  [req=a1b2c3d4] [ip=192.168.1.100] OrderService - Order created: id=42
INFO  [req=e5f6g7h8] [ip=10.0.0.5]      OrderService - Order created: id=43
ERROR [req=i9j0k1l2] [ip=172.16.0.1]    OrderService - Order processing failed
INFO  [req=a1b2c3d4] [ip=192.168.1.100] UserService  - User found: id=1
```

Bây giờ bạn có thể filter tất cả log của request `a1b2c3d4` để debug!

## 4.2 Cách MDC hoạt động — ThreadLocal

MDC sử dụng `ThreadLocal<Map<String, String>>` bên trong:

```
┌──────────────────────────────────────────────────────┐
│                    JVM                                │
│                                                      │
│  Thread-1 (request A)          Thread-2 (request B)  │
│  ┌─────────────────┐          ┌─────────────────┐    │
│  │ MDC Map:        │          │ MDC Map:        │    │
│  │ requestId=abc   │          │ requestId=xyz   │    │
│  │ userId=user-1   │          │ userId=user-2   │    │
│  │ clientIp=1.2.3  │          │ clientIp=4.5.6  │    │
│  └─────────────────┘          └─────────────────┘    │
│                                                      │
│  Mỗi thread có MDC map riêng — không ảnh hưởng nhau │
└──────────────────────────────────────────────────────┘
```

Cách sử dụng cơ bản:

```java
import org.slf4j.MDC;

// Thêm giá trị vào MDC
MDC.put("requestId", "a1b2c3d4");
MDC.put("userId", "user-42");

// Log — MDC tự động được include theo pattern
log.info("Order created");  // output: [req=a1b2c3d4] [user=user-42] Order created

// Xóa khi xong
MDC.remove("requestId");
MDC.remove("userId");

// Hoặc xóa tất cả
MDC.clear();
```

## 4.3 Thêm Custom Fields vào MDC

Các field phổ biến nên thêm vào MDC:

| Field | Mục đích | Ví dụ |
|-------|----------|-------|
| `requestId` | Định danh request unique | `a1b2c3d4` |
| `traceId` | Distributed tracing ID | `abc123def456789` |
| `spanId` | Span trong trace | `789xyz` |
| `userId` | Người dùng hiện tại | `user-42` |
| `sessionId` | Session ID | `sess-abc` |
| `clientIp` | IP client | `192.168.1.100` |
| `action` | Hành động đang thực hiện | `CREATE_ORDER` |

Trong project, MDC được set ở nhiều nơi:

**1. MDCFilter — set requestId và clientIp cho mọi request:**

```java
// Từ file: src/main/java/com/example/logging/filter/MDCFilter.java
MDC.put("requestId", requestId);
MDC.put("clientIp", request.getRemoteAddr());
```

**2. Controller — set userId và action cho business logic cụ thể:**

```java
// Từ file: src/main/java/com/example/logging/controller/OrderController.java
MDC.put("userId", "user-" + id);
MDC.put("action", "GET_ORDER");
```

**3. Micrometer Tracing — tự động set traceId và spanId.**

## 4.4 MDC trong Servlet Filter

Đây là pattern quan trọng nhất — thiết lập MDC context ở **đầu request lifecycle** và cleanup ở **cuối**.

Xem [`MDCFilter.java`](../src/main/java/com/example/logging/filter/MDCFilter.java) trong project:

```java
@Component
@Order(Ordered.HIGHEST_PRECEDENCE)   // chạy đầu tiên trong filter chain
public class MDCFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        try {
            // 1. Tạo requestId unique cho mỗi request
            String requestId = UUID.randomUUID().toString().substring(0, 8);
            MDC.put("requestId", requestId);

            // 2. Lấy IP client
            MDC.put("clientIp", request.getRemoteAddr());

            // 3. traceId/spanId tự động set bởi Micrometer Tracing
            // Tiếp tục filter chain — mọi log trong request này sẽ có MDC context
            filterChain.doFilter(request, response);
        } finally {
            // 4. QUAN TRỌNG: cleanup MDC để tránh memory leak
            MDC.remove("requestId");
            MDC.remove("clientIp");
            MDC.remove("userId");
            MDC.remove("action");
        }
    }
}
```

### Tại sao dùng `@Order(Ordered.HIGHEST_PRECEDENCE)`?

MDCFilter phải chạy **đầu tiên** để mọi filter/controller/service sau đó đều có MDC context. Xem thứ tự:

```
Request → MDCFilter (order=HIGHEST) → RequestLoggingFilter (order=HIGHEST+1) → Controller → Service
          ↑ set MDC                    ↑ sử dụng MDC                           ↑ sử dụng MDC
```

[`RequestLoggingFilter.java`](../src/main/java/com/example/logging/filter/RequestLoggingFilter.java) dùng MDC.get() vì MDCFilter đã set trước:

```java
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)  // chạy SAU MDCFilter
public class RequestLoggingFilter extends OncePerRequestFilter {
    @Override
    protected void doFilterInternal(...) {
        log.info(">>> Incoming request: method={}, uri={}, queryParams={}, requestId={}",
                method, uri, queryString, MDC.get("requestId"));  // requestId đã có!
        // ...
    }
}
```

## 4.5 MDC Pattern trong logback-spring.xml

Để MDC value xuất hiện trong log output, thêm `%X{key}` vào pattern:

```xml
<!-- Từ file: src/main/resources/logback-spring.xml -->
<property name="CONSOLE_PATTERN"
          value="%d{yyyy-MM-dd HH:mm:ss.SSS} [%thread] [%X{traceId:-}] [%X{spanId:-}] %-5level %logger{36} - %msg%n"/>
```

| Syntax | Ý nghĩa |
|--------|---------|
| `%X{traceId}` | Giá trị MDC key "traceId" |
| `%X{traceId:-}` | Giá trị MDC key "traceId", nếu null thì **để trống** |
| `%X{traceId:-N/A}` | Giá trị MDC key "traceId", nếu null thì hiển thị "N/A" |
| `%X` | **Tất cả** MDC key-value pairs |

### Với LogstashEncoder (JSON output)

`LogstashEncoder` tự động include MDC fields vào JSON. Bạn có thể chọn chỉ include những key cần thiết:

```xml
<!-- Từ file: src/main/resources/logback-spring.xml -->
<encoder class="net.logstash.logback.encoder.LogstashEncoder">
    <includeMdcKeyName>traceId</includeMdcKeyName>
    <includeMdcKeyName>spanId</includeMdcKeyName>
    <includeMdcKeyName>requestId</includeMdcKeyName>
    <includeMdcKeyName>userId</includeMdcKeyName>
    <includeMdcKeyName>clientIp</includeMdcKeyName>
    <includeMdcKeyName>action</includeMdcKeyName>
</encoder>
```

Output JSON:
```json
{
  "@timestamp": "2024-01-15T10:30:45.123+07:00",
  "message": "Order created: id=42",
  "level": "INFO",
  "traceId": "abc123def456",
  "requestId": "a1b2c3d4",
  "userId": "user-42",
  "clientIp": "192.168.1.100",
  "action": "CREATE_ORDER"
}
```

## 4.6 MDC với Async Processing — Vấn đề

MDC dùng `ThreadLocal`, nên **khi đổi thread, MDC context bị mất**!

```java
// Thread chính — có MDC context
MDC.put("requestId", "abc123");
log.info("Before async");  // requestId=abc123 ✅

// Thread khác — MDC trống!
executor.submit(() -> {
    log.info("In async task");  // requestId=null ❌
});

CompletableFuture.runAsync(() -> {
    log.info("In CompletableFuture");  // requestId=null ❌
});
```

Vấn đề này xảy ra với:
- `@Async` methods
- `CompletableFuture.runAsync()` / `supplyAsync()`
- `ExecutorService.submit()`
- `parallelStream()`
- Reactive programming (WebFlux)

## 4.7 Giải pháp 1: Copy MDC thủ công

```java
// Copy MDC context trước khi tạo async task
Map<String, String> mdcContext = MDC.getCopyOfContextMap();

CompletableFuture.runAsync(() -> {
    // Set MDC trong thread mới
    if (mdcContext != null) {
        MDC.setContextMap(mdcContext);
    }
    try {
        log.info("Async task with MDC: requestId={}",
                MDC.get("requestId"));  // requestId=abc123 ✅
    } finally {
        MDC.clear();  // cleanup trong thread mới
    }
});
```

## 4.8 Giải pháp 2: TaskDecorator Pattern (khuyến nghị cho Spring)

`TaskDecorator` là cách tốt nhất để propagate MDC trong Spring `@Async`:

```java
import org.slf4j.MDC;
import org.springframework.core.task.TaskDecorator;

public class MDCTaskDecorator implements TaskDecorator {

    @Override
    public Runnable decorate(Runnable runnable) {
        // Capture MDC context từ calling thread
        Map<String, String> contextMap = MDC.getCopyOfContextMap();

        return () -> {
            try {
                // Set MDC context trong worker thread
                if (contextMap != null) {
                    MDC.setContextMap(contextMap);
                }
                runnable.run();
            } finally {
                MDC.clear();  // cleanup
            }
        };
    }
}
```

Đăng ký TaskDecorator với Spring:

```java
@Configuration
@EnableAsync
public class AsyncConfig implements AsyncConfigurer {

    @Override
    public Executor getAsyncExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(5);
        executor.setMaxPoolSize(10);
        executor.setQueueCapacity(25);
        executor.setThreadNamePrefix("async-");

        // Đăng ký MDCTaskDecorator
        executor.setTaskDecorator(new MDCTaskDecorator());

        executor.initialize();
        return executor;
    }
}
```

Bây giờ mọi `@Async` method sẽ tự động có MDC context:

```java
@Async
public CompletableFuture<String> processAsync(Long orderId) {
    // MDC context tự động được propagate!
    log.info("Async processing: orderId={}, requestId={}",
            orderId, MDC.get("requestId"));  // requestId=abc123 ✅
    return CompletableFuture.completedFuture("done");
}
```

## 4.9 MDC với @Async và CompletableFuture

### Pattern: Wrapper cho CompletableFuture

```java
public class MDCAwareCompletableFuture {

    public static CompletableFuture<Void> runAsync(Runnable runnable) {
        Map<String, String> mdcContext = MDC.getCopyOfContextMap();
        return CompletableFuture.runAsync(() -> {
            if (mdcContext != null) {
                MDC.setContextMap(mdcContext);
            }
            try {
                runnable.run();
            } finally {
                MDC.clear();
            }
        });
    }

    public static <U> CompletableFuture<U> supplyAsync(Supplier<U> supplier) {
        Map<String, String> mdcContext = MDC.getCopyOfContextMap();
        return CompletableFuture.supplyAsync(() -> {
            if (mdcContext != null) {
                MDC.setContextMap(mdcContext);
            }
            try {
                return supplier.get();
            } finally {
                MDC.clear();
            }
        });
    }
}
```

Sử dụng:

```java
// Thay vì CompletableFuture.runAsync(...)
MDCAwareCompletableFuture.runAsync(() -> {
    log.info("MDC preserved: requestId={}", MDC.get("requestId"));  // ✅
});
```

## 4.10 Ví dụ thực tế từ Project

### Flow hoàn chỉnh của một request

```
1. Request đến: GET /api/orders/1
   │
2. MDCFilter.doFilterInternal()
   │  MDC.put("requestId", "a1b2c3d4")
   │  MDC.put("clientIp", "192.168.1.100")
   │
3. RequestLoggingFilter.doFilterInternal()
   │  log.info(">>> Incoming request: method=GET, uri=/api/orders/1, requestId=a1b2c3d4")
   │
4. OrderController.getOrder(1)
   │  MDC.put("userId", "user-1")
   │  MDC.put("action", "GET_ORDER")
   │  log.info("Fetching order: id=1")
   │
5. LoggingAspect.logMethodExecution()
   │  log.debug("→ Entering OrderController.getOrder()")
   │
6. OrderService.getOrderById(1)
   │  log.debug("Looking up order by id=1")
   │  log.debug("Found order: id=1, productName=Laptop, status=CREATED")
   │
7. LoggingAspect.logMethodExecution()
   │  log.debug("← Exiting OrderController.getOrder(), duration=15ms")
   │
8. OrderController finally block
   │  MDC.remove("userId")
   │  MDC.remove("action")
   │
9. RequestLoggingFilter
   │  log.info("<<< Request completed: method=GET, uri=/api/orders/1, status=200, duration=20ms")
   │
10. MDCFilter finally block
      MDC.remove("requestId")
      MDC.remove("clientIp")
      MDC.remove("userId")
      MDC.remove("action")
```

Tất cả log messages từ bước 3-9 đều có chung `requestId=a1b2c3d4` → dễ filter và trace.

### Controller sử dụng MDC

```java
// Từ file: src/main/java/com/example/logging/controller/OrderController.java
@GetMapping("/{id}")
public ResponseEntity<Order> getOrder(@PathVariable Long id) {
    MDC.put("userId", "user-" + id);    // thêm context
    MDC.put("action", "GET_ORDER");     // thêm context
    try {
        log.info("Fetching order: id={}", id);
        Order order = orderService.getOrderById(id);
        return ResponseEntity.ok(order);
    } finally {
        MDC.remove("userId");           // cleanup trong finally
        MDC.remove("action");
    }
}
```

### Exception Handler sử dụng MDC

```java
// Từ file: src/main/java/com/example/logging/exception/GlobalExceptionHandler.java
@ExceptionHandler(OrderNotFoundException.class)
public ResponseEntity<Map<String, Object>> handleOrderNotFound(OrderNotFoundException ex) {
    // MDC values vẫn available trong exception handler
    log.warn("Order not found: traceId={}, spanId={}, message={}",
            MDC.get("traceId"), MDC.get("spanId"), ex.getMessage());
    // ...
}
```

## 4.11 Lưu ý Cleanup MDC — Tránh Memory Leak

> 🚨 **QUAN TRỌNG**: Nếu không cleanup MDC, giá trị cũ sẽ "dính" vào thread và xuất hiện trong request tiếp theo (vì Servlet container reuse thread từ thread pool).

### Vấn đề

```
Request A (Thread-1): MDC.put("userId", "alice")    → log với userId=alice
Request A xong — QUÊN MDC.remove("userId")

Request B (Thread-1): không set userId               → log VẪN có userId=alice! ❌
                       userId "alice" thuộc request A, không phải B
```

### Giải pháp: Luôn cleanup trong `finally` block

```java
// ✅ Pattern đúng — cleanup trong finally
try {
    MDC.put("userId", "alice");
    // business logic...
} finally {
    MDC.remove("userId");  // luôn cleanup, kể cả khi exception
}
```

Trong project, [`MDCFilter.java`](../src/main/java/com/example/logging/filter/MDCFilter.java) đã làm đúng:

```java
try {
    MDC.put("requestId", requestId);
    MDC.put("clientIp", request.getRemoteAddr());
    filterChain.doFilter(request, response);
} finally {
    MDC.remove("requestId");   // ✅ cleanup
    MDC.remove("clientIp");    // ✅ cleanup
    MDC.remove("userId");      // ✅ cleanup (set bởi controller)
    MDC.remove("action");      // ✅ cleanup (set bởi controller)
}
```

### Checklist MDC Cleanup

| Nơi set MDC | Nơi cleanup | Pattern |
|------------|-------------|---------|
| Filter | Cùng Filter (finally) | `try { put() ... } finally { remove() }` |
| Controller | Cùng Controller (finally) | `try { put() ... } finally { remove() }` |
| Interceptor | `afterCompletion()` | Spring MVC lifecycle |
| Async task | Cuối task (finally) | `try { setContextMap() ... } finally { clear() }` |
| TaskDecorator | Trong decorator (finally) | Tự động bởi decorator |

---

## Tóm tắt

| Bạn đã học | Chi tiết |
|-----------|---------|
| MDC là gì | Map<String, String> gắn vào thread, tự động include trong log |
| ThreadLocal | Mỗi thread có MDC riêng, không ảnh hưởng nhau |
| MDC trong Filter | Set ở đầu request, cleanup ở cuối (finally) |
| Pattern `%X{key}` | Hiển thị MDC value trong log output |
| Async problem | MDC dùng ThreadLocal → mất khi đổi thread |
| TaskDecorator | Giải pháp tốt nhất cho Spring @Async |
| Cleanup | **Bắt buộc** — tránh memory leak và data leak |

> 👉 Quay về [Trang chính](./README.md) để xem tổng quan tất cả các chương.

---

## Tài liệu tham khảo

- [SLF4J MDC Documentation](http://www.slf4j.org/api/org/slf4j/MDC.html)
- [Logback MDC Chapter](https://logback.qos.ch/manual/mdc.html)
- [Spring Boot Logging Reference](https://docs.spring.io/spring-boot/docs/current/reference/htmlsingle/#features.logging)
- [Micrometer Tracing](https://micrometer.io/docs/tracing)
