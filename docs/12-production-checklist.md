# Chương 12: Production Checklist & Tổng kết

## 12.1 Production-Ready Logging Checklist

Sử dụng checklist dưới đây trước khi deploy lên production. Mỗi item đều quan trọng — đừng bỏ qua bất kỳ mục nào.

### 📋 Core Logging

- [ ] **Structured JSON logging** đã bật cho tất cả services
- [ ] **Log format thống nhất** cross tất cả microservices
- [ ] **LogstashEncoder** hoặc structured encoder đã cấu hình
- [ ] **Log message** rõ ràng, có context, không chứa magic strings
- [ ] **Logger naming** theo convention (`LoggerFactory.getLogger(ClassName.class)`)

### 📋 Tracing & Correlation

- [ ] **TraceId / SpanId** xuất hiện trong mọi log entry
- [ ] **MDC context propagation** hoạt động đúng
- [ ] **B3 Propagation headers** được truyền giữa services
- [ ] **Custom MDC fields** (userId, requestId, clientIp) đã thêm
- [ ] **Micrometer Tracing** đã cấu hình với sampling phù hợp

### 📋 Log Levels & Configuration

- [ ] **Log levels phù hợp** cho từng environment (dev/staging/prod)
- [ ] **Production log level** = INFO cho app code, WARN cho frameworks
- [ ] **Actuator loggers endpoint** exposed và secured
- [ ] **Không có hardcoded log levels** — tất cả cấu hình qua external config
- [ ] **springProfile** được sử dụng trong logback-spring.xml

### 📋 Centralized Log Aggregation

- [ ] **ELK/EFK Stack** hoặc tương đương đã setup
- [ ] **Log shipping** từ tất cả services tới central storage
- [ ] **Elasticsearch indices** có naming convention rõ ràng
- [ ] **Kibana dashboards** cho các use cases chính
- [ ] **Log pipeline** (Logstash/Fluentd) được monitor

### 📋 Security

- [ ] **Sensitive data masking** — passwords, tokens, SSN, credit cards
- [ ] **PII compliance** — đảm bảo tuân thủ GDPR/PDPA
- [ ] **Actuator endpoints** được bảo vệ bởi authentication
- [ ] **Log files permissions** — chỉ app user mới đọc được
- [ ] **Audit logging** cho security-sensitive operations
- [ ] **Không log** request/response body chứa sensitive data

### 📋 Performance

- [ ] **AsyncAppender** được sử dụng cho file và network appenders
- [ ] **Queue size** phù hợp (1024-8192)
- [ ] **includeCallerData = false** trong AsyncAppender
- [ ] **Log level guard** cho expensive operations (`if (log.isDebugEnabled())`)
- [ ] **Benchmark** đã chạy để confirm logging không ảnh hưởng latency

### 📋 Log Rotation & Storage

- [ ] **Log rotation** cấu hình (size + time based)
- [ ] **maxFileSize** hợp lý (50-100MB)
- [ ] **maxHistory** phù hợp (30-90 ngày)
- [ ] **totalSizeCap** đặt giới hạn tổng dung lượng
- [ ] **Compression** (.gz) cho archived logs
- [ ] **Log retention policy** documented và implemented

### 📋 Distributed Tracing

- [ ] **Zipkin/Jaeger** đã setup và hoạt động
- [ ] **Sampling rate** phù hợp cho production (0.01-0.1)
- [ ] **Dependency graph** hiển thị đúng trong Zipkin UI
- [ ] **Custom spans** cho business-critical operations
- [ ] **Span tags** bao gồm business context

### 📋 Monitoring & Alerting

- [ ] **Health check endpoints** cho logging infrastructure
- [ ] **Alerting** trên error rate tăng đột biến
- [ ] **Alerting** khi log pipeline bị lag/down
- [ ] **Dashboard** cho log volume, error rate, latency
- [ ] **Runbook** cho on-call team khi nhận alerts

### 📋 Operational Readiness

- [ ] **Runbook** cho common debugging scenarios
- [ ] **Team đã được train** cách dùng Kibana/Zipkin
- [ ] **Incident response process** có bao gồm log analysis
- [ ] **Log search cheat sheet** cho on-call engineers
- [ ] **Backup & Restore** procedure cho Elasticsearch

---

## 12.2 Roadmap: Từ Junior đến Senior Logging Skills

### 🟢 Junior Level (Tháng 1-3)

```
✅ Hiểu log levels (TRACE → ERROR)
✅ Sử dụng SLF4J + Logback cơ bản
✅ Biết dùng parameterized logging: log.info("User {}", userId)
✅ Đọc stack trace, debug lỗi từ log
✅ Cấu hình log output (console, file)
```

**Chương tham khảo:** Chương 1-3

### 🟡 Mid Level (Tháng 3-6)

```
✅ Structured logging (JSON format)
✅ MDC context (requestId, userId)
✅ Log rotation và file management
✅ ELK Stack cơ bản (Kibana search)
✅ Distributed tracing concepts (traceId, spanId)
✅ Logback XML configuration nâng cao
✅ Log patterns: request/response, error, performance
```

**Chương tham khảo:** Chương 4-7

### 🔴 Senior Level (Tháng 6-12)

```
✅ Thiết kế logging architecture cho microservices
✅ Zipkin/Jaeger deep dive
✅ Dynamic log level change (production debugging)
✅ Log masking sensitive data
✅ Async logging & performance optimization
✅ Alerting based on log patterns
✅ Cost optimization cho log infrastructure
✅ OpenTelemetry migration planning
✅ Incident debugging workflow sử dụng logs + traces
```

**Chương tham khảo:** Chương 8-11

### 🟣 Staff/Principal Level

```
✅ Thiết kế observability strategy (logs + metrics + traces)
✅ Xây dựng shared logging library cho toàn công ty
✅ Define logging standards và governance
✅ Evaluate và chọn tooling (ELK vs Loki vs Datadog)
✅ Cost modeling và capacity planning
✅ Mentor team về logging best practices
```

---

## 12.3 Bảng tóm tắt Tools và khi nào dùng

### Logging Frameworks

| Tool | Mục đích | Khi nào dùng |
|------|---------|--------------|
| **SLF4J** | Logging facade (API) | Luôn luôn — đây là API chuẩn |
| **Logback** | Logging implementation | Default trong Spring Boot, dùng mặc định |
| **Log4j2** | Logging implementation | Khi cần async logging native hoặc plugin system |
| **LogstashEncoder** | JSON structured logging | Khi cần gửi logs tới ELK Stack |

### Log Aggregation

| Tool | Mục đích | Khi nào dùng |
|------|---------|--------------|
| **Logstash** | Log processing pipeline | Cần transform/enrich logs phức tạp |
| **Fluentd** | Log collector (CNCF) | Kubernetes, cần plugin ecosystem |
| **Fluent Bit** | Lightweight log collector | Kubernetes (default), resource constrained |
| **Filebeat** | Log shipper | Đơn giản, chỉ cần ship file logs |

### Storage & Search

| Tool | Mục đích | Khi nào dùng |
|------|---------|--------------|
| **Elasticsearch** | Full-text search & analytics | Cần search mạnh, phân tích phức tạp |
| **OpenSearch** | Elasticsearch fork (AWS) | Dùng AWS, muốn tránh license issues |
| **Grafana Loki** | Log aggregation (label-based) | Tiết kiệm chi phí, đã dùng Grafana |

### Visualization

| Tool | Mục đích | Khi nào dùng |
|------|---------|--------------|
| **Kibana** | Elasticsearch UI | Đi cùng Elasticsearch |
| **Grafana** | Multi-source dashboards | Cần dashboard tổng hợp (logs + metrics) |

### Distributed Tracing

| Tool | Mục đích | Khi nào dùng |
|------|---------|--------------|
| **Zipkin** | Trace visualization | Java ecosystem, setup đơn giản |
| **Jaeger** | Trace visualization | Kubernetes native, cần adaptive sampling |
| **Micrometer Tracing** | Tracing abstraction | Luôn luôn với Spring Boot 3.x |
| **OpenTelemetry** | Unified observability | Project mới, muốn vendor-neutral |

### Spring Boot Integration

| Tool | Mục đích | Khi nào dùng |
|------|---------|--------------|
| **Spring Boot Actuator** | Health, metrics, loggers | Luôn luôn |
| **Micrometer** | Metrics collection | Luôn luôn (đi cùng Actuator) |
| **micrometer-tracing-bridge-brave** | Zipkin tracing | Dùng Zipkin |
| **micrometer-tracing-bridge-otel** | OpenTelemetry tracing | Dùng OTel Collector |

---

## 12.4 Quick Reference: Cấu hình chính trong Project

### File cấu hình quan trọng

| File | Mục đích |
|------|---------|
| `pom.xml` | Dependencies (Micrometer, Zipkin, Logstash Encoder) |
| `application.yml` | Spring Boot config (tracing, log levels) |
| `application-docker.yml` | Docker-specific overrides |
| `logback-spring.xml` | Logback configuration (appenders, patterns, profiles) |
| `docker-compose.yml` | ELK Stack + Zipkin infrastructure |
| `logstash/pipeline/*.conf` | Logstash pipeline configuration |

### Ports Reference

| Service | Port | URL |
|---------|------|-----|
| Spring Boot App | 8080 | http://localhost:8080 |
| Elasticsearch | 9200 | http://localhost:9200 |
| Logstash (TCP input) | 5000 | tcp://localhost:5000 |
| Kibana | 5601 | http://localhost:5601 |
| Zipkin | 9411 | http://localhost:9411 |
| Grafana | 3000 | http://localhost:3000 |

### Logback Pattern Reference

```
%d{yyyy-MM-dd HH:mm:ss.SSS}  → Timestamp
[%thread]                      → Thread name
[%X{traceId:-}]               → TraceId từ MDC
[%X{spanId:-}]                → SpanId từ MDC
%-5level                       → Log level (padded)
%logger{36}                    → Logger name (max 36 chars)
%msg                           → Log message
%n                             → Newline
```

---

## 12.5 Troubleshooting Common Issues

| Vấn đề | Nguyên nhân | Giải pháp |
|--------|-------------|-----------|
| TraceId trống trong log | Micrometer chưa cấu hình | Kiểm tra dependencies trong pom.xml |
| Logs không tới Elasticsearch | Logstash pipeline lỗi | Kiểm tra Logstash logs, network connectivity |
| Kibana không thấy data | Index pattern chưa tạo | Tạo index pattern trong Kibana Management |
| Zipkin không nhận traces | Endpoint URL sai | Kiểm tra `management.zipkin.tracing.endpoint` |
| Log file quá lớn | Chưa cấu hình rotation | Thêm `SizeAndTimeBasedRollingPolicy` |
| App chậm khi log nhiều | Sync logging + network appender | Chuyển sang `AsyncAppender` |
| MDC bị mất trong @Async | ThreadLocal không truyền | Dùng `TaskDecorator` để copy MDC |
| Elasticsearch hết disk | Không có retention policy | Cấu hình ILM (Index Lifecycle Management) |

---

## 12.6 Resources và References

### Documentation chính thức

| Resource | URL |
|----------|-----|
| SLF4J Manual | https://www.slf4j.org/manual.html |
| Logback Documentation | https://logback.qos.ch/manual/ |
| Spring Boot Logging | https://docs.spring.io/spring-boot/docs/current/reference/html/features.html#features.logging |
| Micrometer Tracing | https://micrometer.io/docs/tracing |
| Elasticsearch Guide | https://www.elastic.co/guide/en/elasticsearch/reference/current/ |
| Zipkin Documentation | https://zipkin.io/ |
| OpenTelemetry Java | https://opentelemetry.io/docs/languages/java/ |
| Grafana Loki | https://grafana.com/docs/loki/latest/ |

### Sách khuyên đọc

| Sách | Tác giả | Nội dung |
|------|---------|---------|
| *Distributed Systems Observability* | Cindy Sridharan | Tổng quan observability |
| *Logging in Action* | Phil Wilkins | Logging patterns & practices |
| *Spring Boot in Action* | Craig Walls | Spring Boot fundamentals |

### Community

- **Stack Overflow**: Tags `spring-boot`, `logback`, `slf4j`, `elasticsearch`
- **GitHub**: Spring Boot, Micrometer, Logstash Logback Encoder repositories
- **Discord/Slack**: Spring Community, Elastic Community

---

## 12.7 Tổng kết Tutorial

### Hành trình bạn đã đi qua

```
Chương 1-2:  Fundamentals     → SLF4J, Log Levels, Logback cơ bản
Chương 3-4:  Configuration    → Logback XML, Structured JSON Logging
Chương 5-6:  Context          → MDC, TraceId/SpanId, Correlation
Chương 7-8:  Infrastructure   → ELK Stack, Kibana, Log Pipeline
Chương 9:    Tracing          → Zipkin, Distributed Tracing
Chương 10:   Architecture     → Microservice Logging Patterns
Chương 11:   Advanced         → Async, Masking, OTel, Loki
Chương 12:   Production       → Checklist, Roadmap, Tools Reference
```

### Key Takeaways

> 🎯 **1. Logging là kỹ năng nền tảng** — Không phải afterthought. Thiết kế logging cùng lúc với thiết kế hệ thống.

> 🎯 **2. Structured > Unstructured** — JSON logs cho phép search, filter, aggregate hiệu quả.

> 🎯 **3. Correlation là chìa khóa** — TraceId kết nối mọi thứ trong microservices.

> 🎯 **4. Centralized logging là bắt buộc** — Không ai SSH vào 20 servers để đọc log.

> 🎯 **5. Performance matters** — Async logging, sampling, retention policy đều ảnh hưởng hệ thống.

> 🎯 **6. Security first** — Mask sensitive data, secure endpoints, set proper permissions.

### Bước tiếp theo

1. **Thực hành** — Clone project, chạy `docker-compose up`, thử từng feature
2. **Áp dụng** — Implement logging patterns vào project thực tế của bạn
3. **Mở rộng** — Thử OpenTelemetry, Grafana Loki, custom appenders
4. **Chia sẻ** — Viết blog, thuyết trình cho team về logging best practices

---

> 🎓 **Chúc mừng bạn đã hoàn thành tutorial!** Bạn đã có đầy đủ kiến thức từ cơ bản đến nâng cao về logging trong Spring Boot và microservices. Hãy áp dụng vào thực tế và liên tục cải thiện hệ thống logging của mình.
