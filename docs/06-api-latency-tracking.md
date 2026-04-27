# Chương 6: Theo dõi API Latency

## 📋 Mục lục

1. [Tại sao cần theo dõi Latency?](#1-tại-sao-cần-theo-dõi-latency)
2. [Cách 1: Servlet Filter](#2-cách-1-servlet-filter)
3. [Cách 2: AOP Aspect](#3-cách-2-aop-aspect)
4. [Cách 3: Custom Annotation @TrackLatency](#4-cách-3-custom-annotation-tracklatency)
5. [Cách 4: Micrometer Metrics](#5-cách-4-micrometer-metrics)
6. [Cách 5: Spring Boot Actuator](#6-cách-5-spring-boot-actuator)
7. [So sánh các approach](#7-so-sánh-các-approach)
8. [Percentile Tracking](#8-percentile-tracking)
9. [Alert khi vượt ngưỡng](#9-alert-khi-vượt-ngưỡng)
10. [Slow Endpoint Detection](#10-slow-endpoint-detection)
11. [Đo latency từng layer](#11-đo-latency-từng-layer)

---

## 1. Tại sao cần theo dõi Latency?

**API Latency** là khoảng thời gian từ lúc server nhận request đến khi trả về response.

| Lý do | Giải thích |
|-------|------------|
| **Đảm bảo SLA** | Cam kết với khách hàng (ví dụ: p99 < 500ms) cần giám sát liên tục |
| **Trải nghiệm người dùng** | Latency > 1 giây khiến người dùng mất kiên nhẫn và rời đi |
| **Phát hiện bottleneck** | Biết chính xác layer nào, method nào đang chậm |
| **Phát hiện suy giảm** | Latency tăng dần = dấu hiệu cần tối ưu hoặc scale |
| **Lập kế hoạch mở rộng** | Dữ liệu latency giúp dự đoán khi nào cần thêm tài nguyên |

> 💡 **Nguyên tắc vàng:** Không đo lường = không nhận biết. Không nhận biết = không cải thiện được.

---

## 2. Cách 1: Servlet Filter

Đo latency ở **tầng HTTP** — bao trùm toàn bộ vòng đời xử lý request.

📁 `src/main/java/com/example/logging/filter/RequestLoggingFilter.java`

```java
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 1)
public class RequestLoggingFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(RequestLoggingFilter.class);

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        long startTime = System.currentTimeMillis();
        try {
            filterChain.doFilter(request, response);
        } finally {
            long duration = System.currentTimeMillis() - startTime;
            log.info("<<< method={}, uri={}, status={}, duration={}ms",
                    request.getMethod(), request.getRequestURI(), response.getStatus(), duration);
            if (duration > 2000) {
                log.warn("Slow request detected: uri={}, duration={}ms",
                        request.getRequestURI(), duration);
            }
        }
    }
}
```

```
Request → MDCFilter → RequestLoggingFilter → Controller → Service → Response
                       │← startTime                              │
                       │←──────────── duration ──────────────────→│
```

> 📌 Filter đo toàn bộ request nhưng không phân biệt được thời gian từng method bên trong.

---

## 3. Cách 2: AOP Aspect

Sử dụng `@Around` advice để đo thời gian từng method trong controller và service.

📁 `src/main/java/com/example/logging/aspect/LoggingAspect.java`

```java
@Aspect
@Component
public class LoggingAspect {
    private static final Logger log = LoggerFactory.getLogger(LoggingAspect.class);

    @Around("execution(* com.example.logging.controller..*(..)) || " +
            "execution(* com.example.logging.service..*(..))")
    public Object logMethodExecution(ProceedingJoinPoint joinPoint) throws Throwable {
        String className = joinPoint.getTarget().getClass().getSimpleName();
        String methodName = joinPoint.getSignature().getName();
        long start = System.currentTimeMillis();

        try {
            Object result = joinPoint.proceed();
            long duration = System.currentTimeMillis() - start;
            log.debug("← {}.{}(), duration={}ms", className, methodName, duration);
            if (duration > 1000) {
                log.warn("Slow method: {}.{}() took {}ms", className, methodName, duration);
            }
            return result;
        } catch (Throwable ex) {
            long duration = System.currentTimeMillis() - start;
            log.error("✗ {}.{}() after {}ms: {}", className, methodName, duration, ex.getMessage());
            throw ex;
        }
    }
}
```

| Pointcut | Ý nghĩa |
|----------|---------|
| `execution(*)` | Mọi kiểu trả về |
| `com.example.logging.controller..` | Package controller và sub-package |
| `*(..)` | Mọi method, mọi tham số |

---

## 4. Cách 3: Custom Annotation @TrackLatency

📁 `src/main/java/com/example/logging/aspect/ApiLatencyTracker.java`

```java
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface ApiLatencyTracker {
    String value() default "";
}
```

Aspect xử lý annotation (trong `LoggingAspect.java`):

```java
@Around("@annotation(tracker)")
public Object trackLatency(ProceedingJoinPoint joinPoint, ApiLatencyTracker tracker) throws Throwable {
    String operationName = tracker.value().isEmpty()
            ? joinPoint.getSignature().toShortString() : tracker.value();
    long start = System.nanoTime();
    try {
        Object result = joinPoint.proceed();
        long durationMs = (System.nanoTime() - start) / 1_000_000;
        String bucket = durationMs < 100 ? "fast" : durationMs < 500 ? "normal"
                       : durationMs < 2000 ? "slow" : "critical";
        log.info("API Latency: operation={}, duration={}ms, bucket={}", operationName, durationMs, bucket);
        return result;
    } catch (Throwable ex) {
        long durationMs = (System.nanoTime() - start) / 1_000_000;
        log.error("API Latency (FAILED): operation={}, duration={}ms", operationName, durationMs);
        throw ex;
    }
}
```

Sử dụng trên controller:

```java
@ApiLatencyTracker("list-orders")
@GetMapping
public ResponseEntity<List<Order>> listOrders() { /* ... */ }

@ApiLatencyTracker("create-order")
@PostMapping
public ResponseEntity<Order> createOrder(@RequestBody Order order) { /* ... */ }
```

| Bucket | Khoảng thời gian | Ý nghĩa |
|--------|-------------------|---------|
| `fast` | < 100ms | Đáp ứng tốt |
| `normal` | 100–500ms | Chấp nhận được |
| `slow` | 500ms–2s | Cần xem xét tối ưu |
| `critical` | > 2s | Cần xử lý ngay |

---

## 5. Cách 4: Micrometer Metrics

**Micrometer** cung cấp `Timer` để thu thập metrics dạng số, tích hợp trực tiếp với Grafana/Prometheus.

```java
// Annotation-based
@Timed(value = "api.orders.list", description = "Thời gian lấy danh sách đơn hàng",
       percentiles = {0.5, 0.9, 0.95, 0.99})
@GetMapping
public ResponseEntity<List<Order>> listOrders() { /* ... */ }
```

> ⚠️ Cần đăng ký bean `TimedAspect` để `@Timed` hoạt động:

```java
@Bean
public TimedAspect timedAspect(MeterRegistry registry) {
    return new TimedAspect(registry);
}
```

Hoặc dùng **Programmatic Timer** cho kiểm soát linh hoạt hơn:

```java
Timer.Sample sample = Timer.start(meterRegistry);
try {
    return findOrder(id);
} finally {
    sample.stop(Timer.builder("order.lookup")
        .tag("orderId", String.valueOf(id))
        .register(meterRegistry));
}
```

---

## 6. Cách 5: Spring Boot Actuator

Actuator **tự động** thu thập metric `http.server.requests` cho mọi HTTP endpoint.

```yaml
# application.yml
management:
  endpoints:
    web:
      exposure:
        include: health,info,metrics,prometheus
```

```bash
# Xem metric HTTP
curl http://localhost:8080/actuator/metrics/http.server.requests

# Lọc theo endpoint
curl "http://localhost:8080/actuator/metrics/http.server.requests?tag=uri:/api/orders"
```

Response mẫu chứa `COUNT`, `TOTAL_TIME`, `MAX` và các tag `method`, `uri`, `status`, `outcome` để lọc chi tiết.

---

## 7. So sánh các approach

| Tiêu chí | Servlet Filter | AOP Aspect | @ApiLatencyTracker | @Timed | Actuator |
|----------|---------------|------------|-------------------|--------|----------|
| **Phạm vi** | Toàn bộ request | Controller + Service | Method annotate | Method annotate | Tự động |
| **Mức chi tiết** | Request-level | Method-level | Method-level | Method-level | Endpoint-level |
| **Cần sửa code** | Không | Không | Thêm annotation | Thêm annotation | Không |
| **Đầu ra** | Log text | Log text | Log + bucket | Metrics (số) | Metrics (số) |
| **Percentile** | ❌ | ❌ | ❌ | ✅ | ✅ |
| **Dashboard** | ❌ | ❌ | ❌ | ✅ Grafana | ✅ Grafana |
| **Overhead** | Rất thấp | Thấp | Thấp | Rất thấp | Rất thấp |
| **Phù hợp** | Debug, audit | Debug chi tiết | API quan trọng | Production | Production |

> 💡 **Khuyến nghị:** Kết hợp **Servlet Filter** (logging) + **Actuator/@Timed** (metrics) để có cả log chi tiết lẫn dữ liệu giám sát.

---

## 8. Percentile Tracking

### Tại sao trung bình (average) không đủ?

```
100 requests: 99 × 10ms + 1 × 10.000ms
Average = 109.9ms   ← có vẻ ổn
P99     = 10.000ms  ← thực tế rất tệ!
```

| Percentile | Ý nghĩa | Mục tiêu phổ biến |
|------------|---------|-------------------|
| **p50** (median) | 50% request nhanh hơn giá trị này | < 100ms |
| **p90** | 90% request nhanh hơn | < 300ms |
| **p95** | 95% request nhanh hơn | < 500ms |
| **p99** | 99% request nhanh hơn | < 1000ms |

> 🎯 **Tại sao p99 quan trọng?** Ở quy mô 1 triệu request/ngày, p99 ảnh hưởng đến 10.000 người dùng — những trải nghiệm tệ nhất quyết định ấn tượng chung.

```yaml
management:
  metrics:
    distribution:
      percentiles:
        http.server.requests: 0.5, 0.9, 0.95, 0.99
      percentiles-histogram:
        http.server.requests: true
      slo:
        http.server.requests: 100ms, 300ms, 500ms, 1s
```

---

## 9. Alert khi vượt ngưỡng

Project đã triển khai cảnh báo dựa trên ngưỡng ở hai tầng:

```java
// RequestLoggingFilter.java — cảnh báo request > 2 giây
if (duration > 2000) {
    log.warn("Slow request detected: uri={}, duration={}ms", uri, duration);
}

// LoggingAspect.java — cảnh báo method > 1 giây
if (duration > 1000) {
    log.warn("Slow method detected: {}.{}() took {}ms", className, methodName, duration);
}
```

### Nâng cao: Custom Health Indicator

```java
@Component
public class LatencyHealthIndicator implements HealthIndicator {
    private final MeterRegistry meterRegistry;

    public LatencyHealthIndicator(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    @Override
    public Health health() {
        Timer timer = meterRegistry.find("http.server.requests").timer();
        if (timer != null && timer.max(TimeUnit.MILLISECONDS) > 5000) {
            return Health.down()
                .withDetail("message", "Latency tối đa vượt quá 5 giây").build();
        }
        return Health.up().build();
    }
}
```

> 📌 **Chiến lược:** WARN ở 1s (method), 2s (request). Health DOWN khi vượt 5s.

---

## 10. Slow Endpoint Detection

Project sử dụng ba tầng phát hiện endpoint chậm:

```
Tầng 1: RequestLoggingFilter  → request > 2s  → log.warn
Tầng 2: LoggingAspect         → method  > 1s  → log.warn
Tầng 3: ApiLatencyTracker     → bucket = "critical" khi > 2s
```

```bash
# Kiểm thử bằng slow endpoint
curl http://localhost:8080/api/orders/slow
```

Log output mẫu:

```
10:30:15.100 INFO  RequestLoggingFilter - >>> Incoming request: method=GET, uri=/api/orders/slow
10:30:17.200 WARN  LoggingAspect        - Slow method: OrderService.simulateSlowOperation() took 2100ms
10:30:17.201 INFO  LoggingAspect        - API Latency: operation=slow-endpoint, duration=2100ms, bucket=critical
10:30:17.202 WARN  RequestLoggingFilter - Slow request detected: uri=/api/orders/slow, duration=2102ms
```

> 🔍 **Mẹo:** Tìm keyword `Slow method detected` hoặc `Slow request detected` trong Kibana để xác định endpoint cần tối ưu.

---

## 11. Đo latency từng layer

### Controller → Service → Repository

```
HTTP Request
  │
  ├── Filter Layer (RequestLoggingFilter) ──── đo toàn bộ request
  │     ├── Controller Layer ──────────────── đo bởi AOP Aspect
  │     │     ├── Service Layer ───────────── đo bởi AOP Aspect
  │     │     │     └── Repository Layer ──── đo bởi @Timed
  │     │     └── trả response
  │     └── gửi response
  └── HTTP Response
```

### Ví dụ log một request hoàn chỉnh

```
10:30:15.100 INFO  RequestLoggingFilter - >>> method=GET, uri=/api/orders/1
10:30:15.101 DEBUG LoggingAspect - → Entering OrderController.getOrder()
10:30:15.102 DEBUG LoggingAspect - → Entering OrderService.getOrderById()
10:30:15.105 DEBUG LoggingAspect - ← OrderService.getOrderById(), duration=3ms
10:30:15.106 DEBUG LoggingAspect - ← OrderController.getOrder(), duration=5ms
10:30:15.107 INFO  RequestLoggingFilter - <<< status=200, duration=7ms
```

| Layer | Thời gian | Tỷ lệ |
|-------|-----------|--------|
| Filter overhead | 2ms | 29% |
| Controller logic | 2ms | 29% |
| Service logic | 3ms | 42% |
| **Tổng cộng** | **7ms** | **100%** |

> 🎯 Nếu service layer chiếm > 80% thời gian → tối ưu database query, thêm caching, hoặc xử lý async.

---

## 📝 Tóm tắt nhanh

```java
// Filter — đo toàn bộ request
long start = System.currentTimeMillis();
filterChain.doFilter(request, response);
long duration = System.currentTimeMillis() - start;

// AOP — đo từng method
long start = System.currentTimeMillis();
Object result = joinPoint.proceed();
long duration = System.currentTimeMillis() - start;

// Custom Annotation — đo có chọn lọc
@ApiLatencyTracker("operation-name")

// Micrometer — metrics với percentile
@Timed(value = "my.metric", percentiles = {0.5, 0.95, 0.99})

// Actuator — tự động
// GET /actuator/metrics/http.server.requests
```

### Checklist triển khai

- [ ] Cài đặt `RequestLoggingFilter` cho request-level latency
- [ ] Cấu hình `LoggingAspect` cho method-level latency
- [ ] Sử dụng `@ApiLatencyTracker` cho các API nghiệp vụ quan trọng
- [ ] Đặt ngưỡng phát hiện chậm (warn > 1s, alert > 2s)
- [ ] Bật Actuator metrics endpoint
- [ ] Cấu hình percentile tracking (p50, p90, p95, p99)

---

> **Tiếp theo:** [Chương 7: Structured Logging (JSON Logging)](07-structured-logging.md) — Chuyển từ plain text sang JSON logging cho môi trường microservices.
