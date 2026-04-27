# Chương 13: Prometheus & Grafana — Metrics, P95/P99 và Monitoring chuẩn Microservice

## Mục lục
- [1. Tổng quan: Tại sao cần Metrics?](#1-tổng-quan-tại-sao-cần-metrics)
- [2. Bộ ba vàng: Logs vs Traces vs Metrics](#2-bộ-ba-vàng-logs-vs-traces-vs-metrics)
- [3. Prometheus là gì?](#3-prometheus-là-gì)
- [4. Grafana là gì?](#4-grafana-là-gì)
- [5. Kiến trúc tổng quan](#5-kiến-trúc-tổng-quan)
- [6. Step-by-Step: Setup từ đầu](#6-step-by-step-setup-từ-đầu)
- [7. Các Metrics chuẩn cho Microservice](#7-các-metrics-chuẩn-cho-microservice)
- [8. Hiểu Percentile: P50, P90, P95, P99](#8-hiểu-percentile-p50-p90-p95-p99)
- [9. RED Method — Metrics chuẩn doanh nghiệp](#9-red-method--metrics-chuẩn-doanh-nghiệp)
- [10. USE Method — Metrics hạ tầng](#10-use-method--metrics-hạ-tầng)
- [11. Custom Business Metrics](#11-custom-business-metrics)
- [12. Grafana Dashboard chi tiết](#12-grafana-dashboard-chi-tiết)
- [13. PromQL — Ngôn ngữ query Prometheus](#13-promql--ngôn-ngữ-query-prometheus)
- [14. Alerting — Cảnh báo tự động](#14-alerting--cảnh-báo-tự-động)
- [15. Triển khai cho doanh nghiệp](#15-triển-khai-cho-doanh-nghiệp)
- [16. Tổng kết](#16-tổng-kết)

---

## 1. Tổng quan: Tại sao cần Metrics?

Trong production, bạn cần trả lời các câu hỏi:

| Câu hỏi | Tool |
|----------|------|
| "API `/api/orders` P99 latency là bao nhiêu?" | **Prometheus + Grafana** |
| "Có bao nhiêu request/giây đang vào hệ thống?" | **Prometheus + Grafana** |
| "Error rate đang tăng lên không?" | **Prometheus + Grafana** |
| "Request này đi qua service nào, chậm ở đâu?" | **Zipkin** |
| "Error message cụ thể là gì? Stack trace?" | **ELK** |

> **💡 Metrics trả lời "CÓ vấn đề không?", Traces trả lời "Ở đâu?", Logs trả lời "Tại sao?"**

---

## 2. Bộ ba vàng: Logs vs Traces vs Metrics

```
┌─────────────────────────────────────────────────────────────────┐
│                    OBSERVABILITY (Khả năng quan sát)             │
│                                                                  │
│  ┌──────────────┐  ┌──────────────┐  ┌───────────────────────┐  │
│  │    LOGS      │  │   TRACES     │  │      METRICS          │  │
│  │              │  │              │  │                       │  │
│  │ • Chi tiết   │  │ • Luồng      │  │ • Tổng hợp (P95/P99) │  │
│  │ • Text/JSON  │  │   request    │  │ • Số liệu real-time  │  │
│  │ • Nguyên nhân│  │ • Bottleneck │  │ • Alerting            │  │
│  │              │  │ • Dependency │  │ • Dashboard           │  │
│  │ ELK Stack    │  │ Zipkin       │  │ Prometheus + Grafana  │  │
│  └──────────────┘  └──────────────┘  └───────────────────────┘  │
│         ↑                  ↑                    ↑                │
│         └──────── traceId ─┴────────────────────┘                │
│                   (kết nối cả 3 hệ thống)                       │
└─────────────────────────────────────────────────────────────────┘
```

| Đặc điểm | Logs | Traces | Metrics |
|-----------|------|--------|---------|
| Dữ liệu | Events (text/JSON) | Spans (timing) | Numbers (counter, gauge, histogram) |
| Volume | Cao nhất | Trung bình | Thấp nhất |
| Chi phí lưu trữ | Cao | Trung bình | Thấp |
| Real-time | ❌ Phải search | ❌ Phải query | ✅ Dashboard live |
| Aggregate | Khó | Khó | ✅ Native (P95/P99) |
| Alert | Chậm | ❌ | ✅ Nhanh |

---

## 3. Prometheus là gì?

**Prometheus** là hệ thống monitoring open-source, được tạo bởi SoundCloud, hiện là dự án CNCF.

### Đặc điểm chính:
- **Pull model**: Prometheus chủ động pull metrics từ ứng dụng (khác với push model)
- **Time series database**: Lưu trữ metrics theo thời gian
- **PromQL**: Ngôn ngữ query mạnh mẽ
- **Multi-dimensional**: Mỗi metric có labels (tags) để filter
- **Alertmanager**: Tích hợp alerting

### Các loại Metrics trong Prometheus:

| Type | Mô tả | Ví dụ |
|------|--------|-------|
| **Counter** | Chỉ tăng, không giảm | Tổng số requests, tổng số errors |
| **Gauge** | Tăng hoặc giảm | Số threads hiện tại, memory usage |
| **Histogram** | Phân bố giá trị (buckets) | Latency distribution → P95/P99 |
| **Summary** | Giống histogram, tính percentile phía client | Response time percentiles |

---

## 4. Grafana là gì?

**Grafana** là nền tảng visualization và dashboard:
- Kết nối nhiều datasource: Prometheus, Elasticsearch, Loki, InfluxDB, ...
- Dashboard drag-and-drop
- Alerting tích hợp
- Sharing và embedding

---

## 5. Kiến trúc tổng quan

```
┌─────────────────────────────────────────────────────────┐
│                  SPRING BOOT APP                         │
│                                                          │
│  ┌─────────────────────────────────────────────┐        │
│  │            Micrometer                        │        │
│  │  (Abstraction layer cho metrics)             │        │
│  │                                              │        │
│  │  Counter  │  Timer  │  Gauge  │  Histogram   │        │
│  └──────────────────────┬──────────────────────┘        │
│                          │                               │
│           /actuator/prometheus                           │
│                          │                               │
└──────────────────────────┼───────────────────────────────┘
                           │  HTTP GET (pull every 5s)
                    ┌──────▼──────┐
                    │             │
                    │ PROMETHEUS  │  ← Scrape, store, query
                    │   :9090     │
                    │             │
                    └──────┬──────┘
                           │  PromQL queries
                    ┌──────▼──────┐
                    │             │
                    │   GRAFANA   │  ← Visualize, alert, dashboard
                    │   :3000     │
                    │             │
                    └─────────────┘
```

> **Micrometer** là SLF4J cho metrics — nó là facade, Prometheus registry là implementation. Giống như SLF4J là facade, Logback là implementation.

---

## 6. Step-by-Step: Setup từ đầu

### Step 1: Thêm Dependencies

Trong [`pom.xml`](../pom.xml):

```xml
<!-- Spring Boot Actuator — expose endpoints -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-actuator</artifactId>
</dependency>

<!-- Micrometer Prometheus Registry — format metrics cho Prometheus -->
<dependency>
    <groupId>io.micrometer</groupId>
    <artifactId>micrometer-registry-prometheus</artifactId>
</dependency>
```

> **💡 Giải thích**: `spring-boot-starter-actuator` expose các management endpoints. `micrometer-registry-prometheus` tự động format metrics theo Prometheus format.

### Step 2: Cấu hình Application

Trong [`application.yml`](../src/main/resources/application.yml):

```yaml
management:
  endpoints:
    web:
      exposure:
        include: health,info,metrics,prometheus,loggers
  endpoint:
    health:
      show-details: always
  metrics:
    distribution:
      # Bật histogram cho HTTP requests → cần thiết cho P95/P99
      percentiles-histogram:
        http.server.requests: true
      # Tính sẵn các percentile phía application
      percentiles:
        http.server.requests: 0.5,0.75,0.90,0.95,0.99
      # SLO buckets — đếm requests theo ngưỡng thời gian
      slo:
        http.server.requests: 100ms,200ms,500ms,1s,2s,5s
    tags:
      # Tag tất cả metrics với tên application
      application: ${spring.application.name}
```

**Giải thích từng config:**

| Config | Ý nghĩa |
|--------|---------|
| `percentiles-histogram: true` | Tạo histogram buckets → Prometheus tính P95/P99 server-side |
| `percentiles: 0.5,0.95,0.99` | Tính sẵn P50/P95/P99 phía app (client-side) |
| `slo: 100ms,200ms,500ms,...` | Đếm bao nhiêu requests dưới 100ms, 200ms, ... |
| `tags.application` | Gắn label `application` vào mọi metric |

### Step 3: Verify Metrics Endpoint

Chạy ứng dụng:
```bash
.\mvnw.cmd spring-boot:run
```

Kiểm tra endpoint:
```bash
# Xem tất cả metrics có sẵn
curl http://localhost:8080/actuator/metrics

# Xem chi tiết 1 metric
curl http://localhost:8080/actuator/metrics/http.server.requests

# Xem Prometheus format (đây là endpoint Prometheus sẽ scrape)
curl http://localhost:8080/actuator/prometheus
```

Output mẫu từ `/actuator/prometheus`:
```
# HELP http_server_requests_seconds Duration of HTTP server request handling
# TYPE http_server_requests_seconds histogram
http_server_requests_seconds_bucket{application="springboot-logging-demo",method="GET",status="200",uri="/api/orders",le="0.1"} 45.0
http_server_requests_seconds_bucket{application="springboot-logging-demo",method="GET",status="200",uri="/api/orders",le="0.2"} 48.0
http_server_requests_seconds_bucket{application="springboot-logging-demo",method="GET",status="200",uri="/api/orders",le="0.5"} 50.0
http_server_requests_seconds_bucket{application="springboot-logging-demo",method="GET",status="200",uri="/api/orders",le="1.0"} 50.0
http_server_requests_seconds_bucket{application="springboot-logging-demo",method="GET",status="200",uri="/api/orders",le="+Inf"} 50.0
http_server_requests_seconds_count{application="springboot-logging-demo",method="GET",status="200",uri="/api/orders"} 50.0
http_server_requests_seconds_sum{application="springboot-logging-demo",method="GET",status="200",uri="/api/orders"} 2.345
```

### Step 4: Enable @Timed Annotation

Tạo [`MetricsConfig.java`](../src/main/java/com/example/logging/config/MetricsConfig.java):

```java
@Configuration
public class MetricsConfig {
    @Bean
    public TimedAspect timedAspect(MeterRegistry registry) {
        return new TimedAspect(registry);
    }
}
```

Sử dụng trên Controller:
```java
@Timed(value = "api.orders", description = "Order API endpoints")
@RestController
@RequestMapping("/api/orders")
public class OrderController {
    // ...
}
```

> **💡 `TimedAspect` bean** cho phép `@Timed` hoạt động trên bất kỳ Spring bean nào (không chỉ web endpoints).

### Step 5: Setup Prometheus với Docker

Tạo [`prometheus/prometheus.yml`](../prometheus/prometheus.yml):

```yaml
global:
  scrape_interval: 15s      # Pull metrics mỗi 15 giây
  evaluation_interval: 15s  # Đánh giá rules mỗi 15 giây

scrape_configs:
  - job_name: 'spring-boot-app'
    metrics_path: '/actuator/prometheus'  # Endpoint để scrape
    scrape_interval: 5s                   # Override: pull mỗi 5 giây
    static_configs:
      - targets: ['app:8080']             # Hostname trong Docker network
        labels:
          application: 'springboot-logging-demo'
```

### Step 6: Thêm Prometheus vào Docker Compose

Trong [`docker-compose.yml`](../docker-compose.yml):

```yaml
prometheus:
  image: prom/prometheus:latest
  container_name: prometheus
  ports:
    - "9090:9090"
  volumes:
    - ./prometheus/prometheus.yml:/etc/prometheus/prometheus.yml:ro
    - prometheus-data:/prometheus
  command:
    - '--config.file=/etc/prometheus/prometheus.yml'
    - '--storage.tsdb.path=/prometheus'
    - '--storage.tsdb.retention.time=15d'   # Giữ data 15 ngày
    - '--web.enable-lifecycle'              # Cho phép reload config
```

### Step 7: Khởi động toàn bộ hệ thống

```bash
# Khởi động tất cả services
docker-compose up -d

# Verify Prometheus
curl http://localhost:9090/-/healthy

# Verify targets (Spring Boot app)
# Mở browser: http://localhost:9090/targets
# → spring-boot-app target phải ở trạng thái "UP"
```

### Step 8: Generate Traffic

```bash
# Windows
scripts\test-apis.bat

# Hoặc manual
for i in $(seq 1 100); do
  curl -s http://localhost:8080/api/orders > /dev/null
  curl -s http://localhost:8080/api/orders/1 > /dev/null
  curl -s http://localhost:8080/api/orders/slow > /dev/null
done
```

### Step 9: Mở Grafana Dashboard

1. Mở **http://localhost:3000**
2. Login: `admin` / `admin`
3. Vào **Dashboards** → **Spring Boot** → **Spring Boot Microservice Metrics**
4. Dashboard đã được tự động provision với các panels:
   - Request Rate (req/sec)
   - Response Time Percentiles (P50/P90/P95/P99)
   - Error Rate (%)
   - JVM Memory Usage
   - Business Metrics (Orders Created, Order Errors)

---

## 7. Các Metrics chuẩn cho Microservice

Spring Boot + Micrometer tự động tạo sẵn các metrics sau:

### HTTP Metrics (tự động)

| Metric | Type | Mô tả |
|--------|------|--------|
| `http_server_requests_seconds` | Histogram | Latency của HTTP requests |
| `http_server_requests_seconds_count` | Counter | Tổng số requests |
| `http_server_requests_seconds_sum` | Counter | Tổng thời gian xử lý |

Labels tự động: `method`, `uri`, `status`, `exception`, `outcome`

### JVM Metrics (tự động)

| Metric | Type | Mô tả |
|--------|------|--------|
| `jvm_memory_used_bytes` | Gauge | Memory đang dùng |
| `jvm_memory_max_bytes` | Gauge | Memory tối đa |
| `jvm_gc_pause_seconds` | Timer | GC pause time |
| `jvm_threads_live_threads` | Gauge | Số threads đang sống |
| `jvm_threads_daemon_threads` | Gauge | Số daemon threads |
| `jvm_classes_loaded_classes` | Gauge | Số classes đã load |

### System Metrics (tự động)

| Metric | Type | Mô tả |
|--------|------|--------|
| `system_cpu_usage` | Gauge | CPU usage (0-1) |
| `process_cpu_usage` | Gauge | Process CPU usage |
| `system_cpu_count` | Gauge | Số CPU cores |
| `process_uptime_seconds` | Gauge | Uptime |

### Connection Pool Metrics (tự động nếu có datasource)

| Metric | Type | Mô tả |
|--------|------|--------|
| `hikaricp_connections_active` | Gauge | Active DB connections |
| `hikaricp_connections_idle` | Gauge | Idle DB connections |
| `hikaricp_connections_pending` | Gauge | Pending connections |

---

## 8. Hiểu Percentile: P50, P90, P95, P99

### Percentile là gì?

**P95 = 200ms** nghĩa là: **95% requests được xử lý trong 200ms hoặc nhanh hơn**.

```
Ví dụ: 100 requests với latency (ms):
5, 8, 10, 12, 15, 18, 20, 25, 30, 35, ... , 150, 200, 500, 2000

P50 (Median) =  25ms  → 50% requests ≤ 25ms
P90           = 100ms  → 90% requests ≤ 100ms
P95           = 200ms  → 95% requests ≤ 200ms
P99           = 500ms  → 99% requests ≤ 500ms
P99.9         = 2000ms → 99.9% requests ≤ 2000ms
```

### Tại sao P99 quan trọng hơn Average?

```
Scenario: 100 requests
- 99 requests: 10ms mỗi request
- 1 request:   5000ms (timeout)

Average = (99 × 10 + 5000) / 100 = 59.9ms   ← Trông "ổn"
P99     = 5000ms                               ← Thực tế có vấn đề!
```

> **⚠️ Average che giấu vấn đề. P99 phơi bày sự thật.**

### SLO (Service Level Objectives) dựa trên Percentile

| Tier | SLO | Ví dụ |
|------|-----|-------|
| **Tier 1** (Critical) | P99 < 200ms | Payment API, Auth API |
| **Tier 2** (Important) | P99 < 500ms | Order API, Search API |
| **Tier 3** (Normal) | P99 < 2s | Report API, Admin API |
| **Tier 4** (Background) | P99 < 10s | Batch jobs, Export |

### Cấu hình SLO trong Spring Boot

```yaml
management:
  metrics:
    distribution:
      slo:
        http.server.requests: 100ms,200ms,500ms,1s,2s,5s
```

Prometheus sẽ tạo metrics:
```
http_server_requests_seconds_bucket{le="0.1"}  45   ← 45 requests ≤ 100ms
http_server_requests_seconds_bucket{le="0.2"}  48   ← 48 requests ≤ 200ms
http_server_requests_seconds_bucket{le="0.5"}  50   ← 50 requests ≤ 500ms
```

→ Bạn có thể tính: **SLO compliance = requests ≤ 200ms / total = 48/50 = 96%**

---

## 9. RED Method — Metrics chuẩn doanh nghiệp

**RED Method** là framework monitoring cho microservices, đo 3 thứ cho MỖI service:

| Metric | Ý nghĩa | PromQL |
|--------|---------|--------|
| **R**ate | Requests per second | `rate(http_server_requests_seconds_count[5m])` |
| **E**rrors | Error rate (%) | `rate(errors[5m]) / rate(total[5m]) * 100` |
| **D**uration | Latency (P50/P95/P99) | `histogram_quantile(0.99, rate(http_server_requests_seconds_bucket[5m]))` |

### PromQL cho RED:

```promql
# Rate: Requests per second
rate(http_server_requests_seconds_count{
  application="springboot-logging-demo"
}[5m])

# Errors: Error percentage
rate(http_server_requests_seconds_count{
  application="springboot-logging-demo",
  status=~"5.."
}[5m])
/
rate(http_server_requests_seconds_count{
  application="springboot-logging-demo"
}[5m]) * 100

# Duration: P99 latency
histogram_quantile(0.99,
  rate(http_server_requests_seconds_bucket{
    application="springboot-logging-demo"
  }[5m])
)
```

---

## 10. USE Method — Metrics hạ tầng

**USE Method** dùng cho resources (CPU, Memory, Disk, Network):

| Metric | Ý nghĩa | PromQL |
|--------|---------|--------|
| **U**tilization | % resource đang dùng | `process_cpu_usage` |
| **S**aturation | Queue length, pending | `hikaricp_connections_pending` |
| **E**rrors | Resource errors | `jvm_gc_pause_seconds_count` |

### Kết hợp RED + USE

```
┌─────────────────────────────────────────┐
│         Monitoring Strategy              │
│                                          │
│  Microservice (RED)    Infrastructure    │
│  ┌─────────────┐      (USE)             │
│  │ Rate        │      ┌──────────────┐  │
│  │ Errors      │      │ Utilization  │  │
│  │ Duration    │      │ Saturation   │  │
│  └──────┬──────┘      │ Errors       │  │
│         │             └──────┬───────┘  │
│         └────────┬───────────┘          │
│                  │                       │
│           ┌──────▼──────┐                │
│           │  Dashboard  │                │
│           │  Alerting   │                │
│           └─────────────┘                │
└─────────────────────────────────────────┘
```

---

## 11. Custom Business Metrics

Ngoài metrics kỹ thuật, cần thêm **business metrics** — đây là điều phân biệt Junior và Senior.

### Tạo Custom Metrics

Xem [`CustomMetrics.java`](../src/main/java/com/example/logging/config/CustomMetrics.java):

```java
@Component
public class CustomMetrics {
    private final Counter orderCreatedCounter;
    private final Counter orderErrorCounter;
    private final Timer orderProcessingTimer;

    public CustomMetrics(MeterRegistry registry) {
        // Counter: đếm số orders tạo thành công
        this.orderCreatedCounter = Counter.builder("business.orders.created")
                .description("Total number of orders created")
                .tag("type", "order")
                .register(registry);

        // Counter: đếm số order errors
        this.orderErrorCounter = Counter.builder("business.orders.errors")
                .description("Total number of order errors")
                .tag("type", "order")
                .register(registry);

        // Timer: đo thời gian xử lý order (với percentiles)
        this.orderProcessingTimer = Timer.builder("business.orders.processing.duration")
                .description("Time taken to process an order")
                .publishPercentiles(0.5, 0.75, 0.9, 0.95, 0.99)  // ← P95/P99
                .publishPercentileHistogram()                       // ← Histogram buckets
                .tag("type", "order")
                .register(registry);
    }
}
```

### Sử dụng trong Service

Xem [`OrderService.java`](../src/main/java/com/example/logging/service/OrderService.java):

```java
public Order createOrder(Order order) {
    // ... business logic ...
    customMetrics.incrementOrderCreated();  // ← Tăng counter
    return order;
}

public Order simulateSlowOperation() {
    Timer.Sample sample = customMetrics.startTimer();  // ← Bắt đầu đo
    try {
        // ... slow operation ...
        return result;
    } finally {
        customMetrics.stopTimer(sample);  // ← Ghi nhận duration
    }
}
```

### Business Metrics nên có

| Metric | Type | Ví dụ |
|--------|------|-------|
| Orders created | Counter | `business.orders.created` |
| Orders failed | Counter | `business.orders.errors` |
| Payment amount | DistributionSummary | `business.payment.amount` |
| Active users | Gauge | `business.users.active` |
| Queue size | Gauge | `business.queue.size` |
| Processing time | Timer | `business.orders.processing.duration` |

---

## 12. Grafana Dashboard chi tiết

Project đã có dashboard tự động provision tại:
📁 [`grafana/provisioning/dashboards/json/spring-boot-metrics.json`](../grafana/provisioning/dashboards/json/spring-boot-metrics.json)

### Dashboard Layout

```
┌─────────────────────────────────────────────────────────────┐
│           Spring Boot Microservice Metrics                   │
├─────────────────────────────┬───────────────────────────────┤
│  📊 Request Rate (req/sec)  │  📈 Percentiles P50/P90/P95/P99│
│  rate(http_server_requests  │  histogram_quantile(0.99,     │
│  _seconds_count[1m])        │  rate(http_server_requests    │
│                             │  _seconds_bucket[5m]))        │
├─────────────────────────────┼───────────────────────────────┤
│  🔴 Error Rate (%)          │  📊 P95 by Endpoint           │
│  5xx / total * 100          │  Per URI breakdown            │
├─────────────────────────────┼───────────────────────────────┤
│  💾 JVM Memory Usage        │  🗑️ GC Pause Duration         │
│  Heap Used vs Max           │  GC pause seconds             │
├──────────┬──────────┬───────┴──────┬────────────────────────┤
│ Threads  │ Total    │ Orders      │ Order Errors            │
│  42      │ Requests │ Created: 156│ Errors: 3               │
│          │  1,234   │             │                         │
├──────────┴──────────┴──────────────┴────────────────────────┤
│  📊 Order Processing Duration (P50/P95/P99) — Business      │
│  Custom timer từ CustomMetrics.java                         │
└─────────────────────────────────────────────────────────────┘
```

### Cách tự tạo panel trong Grafana

1. Mở **http://localhost:3000** → Dashboard → **Edit**
2. Click **Add** → **Visualization**
3. Chọn datasource: **Prometheus**
4. Nhập PromQL query
5. Chọn visualization type
6. Save

---

## 13. PromQL — Ngôn ngữ query Prometheus

### Cơ bản

```promql
# Instant vector: giá trị hiện tại
http_server_requests_seconds_count

# Range vector: giá trị trong 5 phút
http_server_requests_seconds_count[5m]

# Filter bằng label
http_server_requests_seconds_count{method="GET", uri="/api/orders"}

# Regex filter
http_server_requests_seconds_count{status=~"5.."}   # 5xx errors
http_server_requests_seconds_count{uri!~"/actuator.*"}  # Exclude actuator
```

### Rate và Increase

```promql
# Rate: requests per second (trung bình trong 5 phút)
rate(http_server_requests_seconds_count[5m])

# Increase: tổng số requests tăng thêm trong 5 phút
increase(http_server_requests_seconds_count[5m])
```

### Percentile (quan trọng nhất!)

```promql
# P50 (median)
histogram_quantile(0.50,
  rate(http_server_requests_seconds_bucket[5m])
)

# P95
histogram_quantile(0.95,
  rate(http_server_requests_seconds_bucket[5m])
)

# P99
histogram_quantile(0.99,
  rate(http_server_requests_seconds_bucket[5m])
)

# P99 theo từng endpoint
histogram_quantile(0.99,
  sum(rate(http_server_requests_seconds_bucket[5m])) by (le, uri)
)
```

### Aggregation

```promql
# Tổng requests tất cả endpoints
sum(rate(http_server_requests_seconds_count[5m]))

# Trung bình latency
rate(http_server_requests_seconds_sum[5m])
/
rate(http_server_requests_seconds_count[5m])

# Top 5 endpoints chậm nhất
topk(5,
  histogram_quantile(0.99,
    sum(rate(http_server_requests_seconds_bucket[5m])) by (le, uri)
  )
)
```

### Queries thường dùng trong doanh nghiệp

```promql
# 1. SLO compliance: % requests dưới 200ms
sum(rate(http_server_requests_seconds_bucket{le="0.2"}[5m]))
/
sum(rate(http_server_requests_seconds_count[5m])) * 100

# 2. Error budget: % errors (target < 0.1%)
sum(rate(http_server_requests_seconds_count{status=~"5.."}[5m]))
/
sum(rate(http_server_requests_seconds_count[5m])) * 100

# 3. Throughput per service
sum by (application) (rate(http_server_requests_seconds_count[5m]))

# 4. Apdex score (satisfied < 0.5s, tolerating < 2s)
(
  sum(rate(http_server_requests_seconds_bucket{le="0.5"}[5m]))
  +
  sum(rate(http_server_requests_seconds_bucket{le="2.0"}[5m]))
) / 2
/
sum(rate(http_server_requests_seconds_count[5m]))
```

---

## 14. Alerting — Cảnh báo tự động

### Prometheus Alert Rules

Tạo file `prometheus/alert-rules.yml`:

```yaml
groups:
  - name: spring-boot-alerts
    rules:
      # Alert khi P99 > 2 giây trong 5 phút
      - alert: HighLatency
        expr: histogram_quantile(0.99, rate(http_server_requests_seconds_bucket[5m])) > 2
        for: 5m
        labels:
          severity: warning
        annotations:
          summary: "High P99 latency detected"
          description: "P99 latency is {{ $value }}s (threshold: 2s)"

      # Alert khi error rate > 5%
      - alert: HighErrorRate
        expr: |
          rate(http_server_requests_seconds_count{status=~"5.."}[5m])
          / rate(http_server_requests_seconds_count[5m]) * 100 > 5
        for: 5m
        labels:
          severity: critical
        annotations:
          summary: "High error rate detected"
          description: "Error rate is {{ $value }}% (threshold: 5%)"

      # Alert khi app down
      - alert: AppDown
        expr: up{job="spring-boot-app"} == 0
        for: 1m
        labels:
          severity: critical
        annotations:
          summary: "Spring Boot application is down"

      # Alert khi JVM memory > 80%
      - alert: HighMemoryUsage
        expr: |
          jvm_memory_used_bytes{area="heap"}
          / jvm_memory_max_bytes{area="heap"} * 100 > 80
        for: 5m
        labels:
          severity: warning
        annotations:
          summary: "High JVM heap memory usage: {{ $value }}%"
```

### Grafana Alerting (UI)

1. Mở panel → Edit → **Alert** tab
2. Tạo rule: `WHEN avg() OF query(A) IS ABOVE 2`
3. Notification channel: Email, Slack, PagerDuty, Teams

---

## 15. Triển khai cho doanh nghiệp

### Kiến trúc Production

```
┌──────────────────────────────────────────────────────────────┐
│                     KUBERNETES CLUSTER                        │
│                                                               │
│  ┌─────────┐ ┌─────────┐ ┌─────────┐ ┌─────────┐           │
│  │Service A│ │Service B│ │Service C│ │Service D│  ...       │
│  │ /prom   │ │ /prom   │ │ /prom   │ │ /prom   │           │
│  └────┬────┘ └────┬────┘ └────┬────┘ └────┬────┘           │
│       └──────┬─────┴──────┬────┘           │                 │
│              │            │                │                 │
│  ┌───────────▼────────────▼────────────────▼──────────┐     │
│  │              PROMETHEUS (Federation)                │     │
│  │  Service Discovery (Kubernetes SD)                  │     │
│  │  → Tự động discover pods có annotation prometheus   │     │
│  └──────────────────────┬─────────────────────────────┘     │
│                         │                                    │
│  ┌──────────────────────▼─────────────────────────────┐     │
│  │              GRAFANA                                │     │
│  │  Dashboards │ Alerting │ Teams notification         │     │
│  └────────────────────────────────────────────────────┘     │
└──────────────────────────────────────────────────────────────┘
```

### Checklist triển khai

| # | Hạng mục | Chi tiết |
|---|----------|----------|
| 1 | **Metrics endpoint** | Mọi service expose `/actuator/prometheus` |
| 2 | **Percentile histogram** | Bật cho `http.server.requests` |
| 3 | **Custom metrics** | Business metrics (orders, payments, users) |
| 4 | **Labels chuẩn** | `application`, `environment`, `version` |
| 5 | **Prometheus scrape** | Service discovery hoặc static config |
| 6 | **Retention** | 15-30 ngày local, long-term → Thanos/Cortex |
| 7 | **Dashboard** | RED metrics cho mỗi service |
| 8 | **Alerting** | P99 latency, error rate, app down, memory |
| 9 | **Notification** | Slack/Teams/PagerDuty/Email |
| 10 | **Runbook** | Mỗi alert có link tới runbook hướng dẫn xử lý |

### SLO Dashboard cho Management

| KPI | Target | PromQL |
|-----|--------|--------|
| Availability | 99.9% | `avg(up{job="spring-boot"})` |
| P99 Latency | < 500ms | `histogram_quantile(0.99, ...)` |
| Error Rate | < 0.1% | `rate(5xx) / rate(total)` |
| Throughput | > 1000 rps | `sum(rate(count[5m]))` |
| Apdex | > 0.95 | `(satisfied + tolerating/2) / total` |

---

## 16. Tổng kết

### Toàn bộ Observability Stack

| Layer | Tool | Chức năng | Port |
|-------|------|-----------|------|
| **Metrics** | Prometheus + Grafana | P95/P99, dashboard, alerting | 9090, 3000 |
| **Tracing** | Zipkin | Request flow, bottleneck | 9411 |
| **Logging** | ELK Stack | Log search, root cause | 5601 |

### Lệnh khởi động

```bash
# Khởi động toàn bộ hệ thống
docker-compose up -d

# Generate traffic
scripts\test-apis.bat

# Xem các UI
# Grafana:      http://localhost:3000  (admin/admin)
# Prometheus:   http://localhost:9090
# Kibana:       http://localhost:5601
# Zipkin:       http://localhost:9411
# App:          http://localhost:8080
```

### Workflow xử lý sự cố trong doanh nghiệp

```
1. Grafana alert: "P99 latency > 2s cho /api/orders"
   ↓
2. Grafana dashboard → xác nhận P99 tăng, xem Error Rate
   ↓
3. Zipkin → search traces chậm → thấy OrderService mất 3s
   ↓
4. Kibana → search traceId → thấy "Database connection pool exhausted"
   ↓
5. Fix: tăng connection pool size, deploy, verify P99 giảm
```

> **📖 Tiếp theo**: Quay lại [README](./README.md) để xem tổng quan tất cả các chương.
