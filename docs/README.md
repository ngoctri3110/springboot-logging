# 📘 Spring Boot Logging Tutorial — Từ Cơ Bản Đến Senior

## Giới thiệu

Chào mừng bạn đến với **Spring Boot Logging Tutorial** — một bộ tài liệu hướng dẫn toàn diện về logging trong Java/Spring Boot, được viết hoàn toàn bằng tiếng Việt.

Tutorial này sử dụng một project Spring Boot thực tế với đầy đủ các thành phần: REST API, Service layer, Filter, AOP, MDC, và tích hợp ELK Stack + Zipkin để bạn có thể học logging qua code thật.

## 🎯 Mục tiêu

| Đối tượng | Bạn sẽ học được |
|-----------|----------------|
| **Junior** | Hiểu log level, dùng SLF4J đúng cách, tránh anti-pattern |
| **Mid-level** | Structured logging, exception logging, MDC, contextual logging |
| **Senior** | Correlation ID, log aggregation, audit logging, compliance, cost optimization |

## 📚 Danh sách các chương

| # | Chương | Nội dung chính |
|---|--------|---------------|
| 1 | [Cơ bản về Logging trong Java](./01-logging-basics.md) | Log level, SLF4J, so sánh framework, anti-patterns |
| 2 | [SLF4J và Logback trong Spring Boot](./02-slf4j-logback.md) | Auto-config, logback-spring.xml, Appender, Rolling Policy, Profile |
| 3 | [Best Practices Logging](./03-logging-best-practices.md) | Junior → Senior: parameterized msg, structured logging, correlation ID, audit |
| 4 | [MDC (Mapped Diagnostic Context)](./04-mdc-context.md) | MDC Filter, requestId/userId, async propagation, cleanup |
| 5 | [TraceId và SpanId](./05-traceid-spanid.md) | Distributed Tracing, Micrometer, Brave, Propagation |
| 6 | [API Latency Tracking](./06-api-latency-tracking.md) | Filter, AOP, @TrackLatency, Micrometer Timer |
| 7 | [Structured Logging (JSON)](./07-structured-logging.md) | LogstashEncoder, StructuredArguments, Markers |
| 8 | [ELK Stack](./08-elk-stack.md) | Elasticsearch, Logstash, Kibana — step-by-step |
| 9 | [Zipkin Tracing](./09-zipkin-tracing.md) | Zipkin UI, trace timeline, dependency graph |
| 10 | [Logging chuẩn Microservices](./10-microservice-logging.md) | Centralized logging, log patterns, 12-Factor |
| 11 | [Advanced Topics](./11-advanced-topics.md) | Dynamic levels, masking, async, OpenTelemetry |
| 12 | [Production Checklist](./12-production-checklist.md) | Checklist, roadmap Junior→Senior |
| 13 | [Prometheus & Grafana](./13-prometheus-grafana.md) | **P95/P99**, RED/USE Method, PromQL, Alerting, SLO |

## 🏗️ Cấu trúc Project

```
springboot-logging/
├── src/main/java/com/example/logging/
│   ├── LoggingDemoApplication.java          # Main class
│   ├── controller/
│   │   ├── OrderController.java             # REST API cho Order
│   │   └── UserController.java              # REST API cho User
│   ├── service/
│   │   ├── OrderService.java                # Business logic + logging examples
│   │   └── UserService.java                 # Service với log levels
│   ├── filter/
│   │   ├── MDCFilter.java                   # MDC setup (requestId, clientIp)
│   │   └── RequestLoggingFilter.java        # Request/Response logging
│   ├── aspect/
│   │   ├── LoggingAspect.java               # AOP-based method logging
│   │   └── ApiLatencyTracker.java           # Custom annotation cho latency tracking
│   ├── config/
│   │   └── LoggingConfig.java               # CommonsRequestLoggingFilter config
│   ├── model/
│   │   ├── Order.java                       # Order model
│   │   └── User.java                        # User model
│   └── exception/
│       ├── GlobalExceptionHandler.java      # Centralized error handling + logging
│       └── OrderNotFoundException.java      # Custom exception
├── src/main/resources/
│   ├── application.yml                      # Spring Boot config
│   ├── application-docker.yml               # Docker profile config
│   └── logback-spring.xml                   # Logback configuration
├── docker-compose.yml                       # ELK + Zipkin + Grafana
├── Dockerfile
└── pom.xml                                  # Maven dependencies
```

## ⚙️ Yêu cầu

| Công cụ | Phiên bản | Ghi chú |
|---------|-----------|---------|
| JDK | 17+ | Project sử dụng Java 17 |
| Maven | 3.8+ | Hoặc dùng Maven Wrapper (`./mvnw`) |
| Docker & Docker Compose | Latest | Cho ELK Stack, Zipkin, Grafana |
| IDE | IntelliJ IDEA / VS Code | Khuyến nghị IntelliJ |

## 🚀 Cách chạy Project

### Chạy ứng dụng Spring Boot (local)

```bash
# Sử dụng Maven Wrapper
./mvnw spring-boot:run

# Hoặc build JAR rồi chạy
./mvnw clean package -DskipTests
java -jar target/springboot-logging-0.0.1-SNAPSHOT.jar
```

### Chạy toàn bộ hệ thống với Docker Compose

```bash
# Khởi động ELK Stack + Zipkin + Grafana + App
docker-compose up -d

# Xem logs
docker-compose logs -f app
```

### Các URL sau khi chạy

| Service | URL | Mô tả |
|---------|-----|-------|
| Spring Boot App | http://localhost:8080 | REST API |
| Kibana | http://localhost:5601 | Log visualization |
| Zipkin | http://localhost:9411 | Distributed tracing |
| Grafana | http://localhost:3000 | Dashboards & Metrics (admin/admin) |
| Prometheus | http://localhost:9090 | Metrics collection, PromQL |
| Elasticsearch | http://localhost:9200 | Search engine |

### Thử nghiệm API

```bash
# Lấy danh sách orders
curl http://localhost:8080/api/orders

# Lấy order theo ID
curl http://localhost:8080/api/orders/1

# Tạo order mới
curl -X POST http://localhost:8080/api/orders \
  -H "Content-Type: application/json" \
  -d '{"productName":"Monitor","quantity":2,"price":299.99}'

# Test slow endpoint
curl http://localhost:8080/api/orders/slow

# Lấy danh sách users
curl http://localhost:8080/api/users

# Lấy user theo ID (kèm orders)
curl http://localhost:8080/api/users/1
```

## 📖 Cách đọc Tutorial

1. **Đọc theo thứ tự** — Các chương được sắp xếp từ cơ bản đến nâng cao
2. **Xem code thật** — Mỗi chương đều reference đến file code trong project
3. **Chạy và quan sát** — Chạy project, gọi API, và xem log output
4. **Thử thay đổi** — Thay đổi log level, pattern, thêm MDC field để hiểu sâu hơn

---

> 💡 **Tip**: Bắt đầu từ [Chương 1: Cơ bản về Logging](./01-logging-basics.md) nếu bạn mới làm quen với logging, hoặc nhảy thẳng đến [Chương 3: Best Practices](./03-logging-best-practices.md) nếu bạn đã có kinh nghiệm.
