# Chương 11: Advanced Topics (Senior Level)

## 11.1 Dynamic Log Level Change với Actuator

Trong production, đôi khi bạn cần tạm thời bật DEBUG cho một package cụ thể để troubleshoot — mà **không cần restart** application.

### Xem log level hiện tại

```bash
# Xem tất cả loggers
curl http://localhost:8080/actuator/loggers | jq .

# Xem logger cụ thể
curl http://localhost:8080/actuator/loggers/com.example | jq .
```

Response:

```json
{
  "configuredLevel": "DEBUG",
  "effectiveLevel": "DEBUG"
}
```

### Thay đổi log level runtime

```bash
# Đổi sang DEBUG
curl -X POST http://localhost:8080/actuator/loggers/com.example \
  -H "Content-Type: application/json" \
  -d '{"configuredLevel": "DEBUG"}'

# Đổi lại INFO sau khi debug xong
curl -X POST http://localhost:8080/actuator/loggers/com.example \
  -H "Content-Type: application/json" \
  -d '{"configuredLevel": "INFO"}'
```

### Cấu hình expose endpoint

```yaml
# application.yml
management:
  endpoints:
    web:
      exposure:
        include: health,info,metrics,loggers  # thêm loggers
```

> ⚠️ **Security Warning:** Trong production, endpoint `/actuator/loggers` phải được bảo vệ bởi authentication. Nếu không, attacker có thể bật TRACE level và đọc sensitive data từ logs.

### Script tiện ích cho production

```bash
#!/bin/bash
# scripts/change-log-level.sh
SERVICE_URL=$1
LOGGER=$2
LEVEL=$3

echo "Changing $LOGGER to $LEVEL on $SERVICE_URL"
curl -s -X POST "$SERVICE_URL/actuator/loggers/$LOGGER" \
  -H "Content-Type: application/json" \
  -d "{\"configuredLevel\": \"$LEVEL\"}"
echo ""
echo "Done. Remember to revert after debugging!"
```

---

## 11.2 Log Masking Sensitive Data

### Vấn đề

Logs có thể vô tình chứa dữ liệu nhạy cảm:

```
INFO  UserService - Creating user: {"name":"John","email":"john@example.com","ssn":"123-45-6789","creditCard":"4111-1111-1111-1111"}
```

### Giải pháp: Custom Logback Converter

```java
package com.example.logging.masking;

import ch.qos.logback.classic.pattern.ClassicConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;
import java.util.regex.Pattern;

public class SensitiveDataMaskingConverter extends ClassicConverter {

    private static final Pattern[] SENSITIVE_PATTERNS = {
        // Credit card numbers
        Pattern.compile("\\b(\\d{4})[- ]?(\\d{4})[- ]?(\\d{4})[- ]?(\\d{4})\\b"),
        // SSN
        Pattern.compile("\\b(\\d{3})[- ]?(\\d{2})[- ]?(\\d{4})\\b"),
        // Email
        Pattern.compile("([a-zA-Z0-9._%+-]+)@([a-zA-Z0-9.-]+\\.[a-zA-Z]{2,})"),
        // Password fields in JSON
        Pattern.compile("\"password\"\\s*:\\s*\"[^\"]*\""),
    };

    private static final String[] REPLACEMENTS = {
        "$1-****-****-$4",
        "***-**-$3",
        "***@$2",
        "\"password\":\"***MASKED***\"",
    };

    @Override
    public String convert(ILoggingEvent event) {
        String message = event.getFormattedMessage();
        for (int i = 0; i < SENSITIVE_PATTERNS.length; i++) {
            message = SENSITIVE_PATTERNS[i]
                .matcher(message)
                .replaceAll(REPLACEMENTS[i]);
        }
        return message;
    }
}
```

### Đăng ký trong logback-spring.xml

```xml
<configuration>
    <!-- Đăng ký custom converter -->
    <conversionRule conversionWord="maskedMsg"
        converterClass="com.example.logging.masking.SensitiveDataMaskingConverter"/>

    <appender name="CONSOLE" class="ch.qos.logback.core.ConsoleAppender">
        <encoder>
            <pattern>%d{yyyy-MM-dd HH:mm:ss.SSS} %-5level %logger{36} - %maskedMsg%n</pattern>
        </encoder>
    </appender>
</configuration>
```

### Kết quả

```
# Trước masking:
INFO  UserService - User data: ssn=123-45-6789, card=4111-1111-1111-1111

# Sau masking:
INFO  UserService - User data: ssn=***-**-6789, card=4111-****-****-1111
```

---

## 11.3 Custom Logback Appender

Khi cần gửi logs đến hệ thống đặc biệt (Slack, webhook, custom database...):

```java
package com.example.logging.appender;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import ch.qos.logback.classic.Level;

public class SlackAlertAppender extends AppenderBase<ILoggingEvent> {

    private String webhookUrl;
    private String channel;

    @Override
    protected void append(ILoggingEvent event) {
        if (event.getLevel().isGreaterOrEqual(Level.ERROR)) {
            sendSlackNotification(event);
        }
    }

    private void sendSlackNotification(ILoggingEvent event) {
        String message = String.format(
            ":rotating_light: *ERROR* in `%s`\n```%s```\nThread: %s\nTime: %s",
            event.getLoggerName(),
            event.getFormattedMessage(),
            event.getThreadName(),
            event.getTimeStamp()
        );
        // HTTP POST to Slack webhook
        // Sử dụng HttpClient gửi message
    }

    // Getter/Setter cho Logback XML config
    public void setWebhookUrl(String webhookUrl) {
        this.webhookUrl = webhookUrl;
    }

    public void setChannel(String channel) {
        this.channel = channel;
    }
}
```

Cấu hình:

```xml
<appender name="SLACK" class="com.example.logging.appender.SlackAlertAppender">
    <webhookUrl>https://hooks.slack.com/services/YOUR/WEBHOOK/URL</webhookUrl>
    <channel>#alerts-production</channel>
</appender>

<root level="ERROR">
    <appender-ref ref="SLACK"/>
</root>
```

---

## 11.4 Async Logging - Performance Optimization

### Vấn đề: Synchronous Logging

Mặc định, mỗi lần gọi `log.info()` sẽ block thread cho đến khi log được ghi xong. Với file I/O hoặc network appender, điều này ảnh hưởng performance.

### Giải pháp: AsyncAppender

```xml
<!-- logback-spring.xml -->
<appender name="JSON_FILE" class="ch.qos.logback.core.rolling.RollingFileAppender">
    <file>${LOG_PATH}/app.json</file>
    <rollingPolicy class="ch.qos.logback.core.rolling.SizeAndTimeBasedRollingPolicy">
        <fileNamePattern>${LOG_PATH}/app-%d{yyyy-MM-dd}.%i.json</fileNamePattern>
        <maxFileSize>50MB</maxFileSize>
        <maxHistory>30</maxHistory>
    </rollingPolicy>
    <encoder class="net.logstash.logback.encoder.LogstashEncoder"/>
</appender>

<!-- Wrap với AsyncAppender -->
<appender name="ASYNC_JSON" class="ch.qos.logback.classic.AsyncAppender">
    <queueSize>1024</queueSize>              <!-- Buffer size -->
    <discardingThreshold>0</discardingThreshold> <!-- 0 = không discard bất kỳ log nào -->
    <neverBlock>true</neverBlock>             <!-- Không block nếu queue đầy -->
    <includeCallerData>false</includeCallerData> <!-- false = nhanh hơn -->
    <appender-ref ref="JSON_FILE"/>
</appender>

<root level="INFO">
    <appender-ref ref="ASYNC_JSON"/>  <!-- Dùng ASYNC thay vì trực tiếp -->
</root>
```

### Giải thích tham số

| Tham số | Mô tả | Khuyến nghị |
|---------|--------|-------------|
| `queueSize` | Số log events trong buffer | 1024 - 8192 |
| `discardingThreshold` | Drop logs khi queue còn X% | 0 (không drop) |
| `neverBlock` | Không block thread khi queue đầy | `true` cho production |
| `includeCallerData` | Lưu caller info (file, line) | `false` (tiết kiệm CPU) |

> ⚠️ **Trade-off:** `neverBlock=true` nghĩa là logs có thể bị mất khi hệ thống quá tải. Nếu không chấp nhận mất logs (audit, financial), đặt `neverBlock=false`.

---

## 11.5 Log Compression và Archival

### Logback Rolling Policy với Compression

```xml
<rollingPolicy class="ch.qos.logback.core.rolling.SizeAndTimeBasedRollingPolicy">
    <!-- .gz extension = tự động nén bằng GZIP -->
    <fileNamePattern>${LOG_PATH}/app-%d{yyyy-MM-dd}.%i.log.gz</fileNamePattern>
    <maxFileSize>100MB</maxFileSize>
    <maxHistory>90</maxHistory>        <!-- Giữ 90 ngày -->
    <totalSizeCap>10GB</totalSizeCap>  <!-- Tổng tối đa 10GB -->
    <cleanHistoryOnStart>true</cleanHistoryOnStart>
</rollingPolicy>
```

### Archival Script cho S3

```bash
#!/bin/bash
# scripts/archive-logs.sh
LOG_DIR="/app/logs"
S3_BUCKET="s3://company-logs/springboot-logging"
ARCHIVE_AFTER_DAYS=7

find "$LOG_DIR" -name "*.log.gz" -mtime +$ARCHIVE_AFTER_DAYS | while read file; do
    aws s3 cp "$file" "$S3_BUCKET/$(date -r "$file" +%Y/%m/%d)/"
    rm "$file"
    echo "Archived: $file"
done
```

---

## 11.6 Correlation across Message Queues

Khi dùng Kafka hoặc RabbitMQ, traceId không tự động truyền qua message headers. Bạn cần xử lý thủ công:

### Kafka Producer - Gửi traceId trong Header

```java
@Service
public class OrderEventPublisher {

    private final KafkaTemplate<String, OrderEvent> kafkaTemplate;
    private final Tracer tracer;

    public void publishOrderCreated(Order order) {
        var span = tracer.currentSpan();
        String traceId = span != null ? span.context().traceId() : "unknown";
        String spanId = span != null ? span.context().spanId() : "unknown";

        OrderEvent event = new OrderEvent(order);

        ProducerRecord<String, OrderEvent> record = new ProducerRecord<>(
            "order-events", order.getId(), event);
        record.headers().add("traceId", traceId.getBytes());
        record.headers().add("spanId", spanId.getBytes());

        kafkaTemplate.send(record);
    }
}
```

### Kafka Consumer - Đọc traceId từ Header

```java
@KafkaListener(topics = "order-events")
public void handleOrderEvent(ConsumerRecord<String, OrderEvent> record) {
    String traceId = getHeader(record, "traceId");
    String spanId = getHeader(record, "spanId");

    // Đặt vào MDC để xuất hiện trong logs
    MDC.put("traceId", traceId);
    MDC.put("spanId", spanId);

    try {
        log.info("Processing order event: {}", record.value());
        // Business logic...
    } finally {
        MDC.clear();
    }
}

private String getHeader(ConsumerRecord<?, ?> record, String key) {
    var header = record.headers().lastHeader(key);
    return header != null ? new String(header.value()) : "unknown";
}
```

> 💡 **Tip:** Với Spring Cloud Stream + Micrometer Tracing, trace propagation qua Kafka/RabbitMQ được xử lý tự động. Xem xét dùng nếu project đã dùng Spring Cloud.

---

## 11.7 Logging trong Reactive Applications (WebFlux)

### Vấn đề với MDC trong Reactive

MDC dùng ThreadLocal, nhưng reactive applications (WebFlux) chuyển thread liên tục. MDC values sẽ bị **mất** giữa các operators.

### Giải pháp: Reactor Context

```java
@RestController
public class ReactiveOrderController {

    private static final Logger log = LoggerFactory.getLogger(
        ReactiveOrderController.class);

    @GetMapping("/api/reactive/orders/{id}")
    public Mono<Order> getOrder(@PathVariable String id) {
        return Mono.just(id)
            .doOnEach(signal -> {
                if (!signal.isOnComplete()) {
                    // Lấy context từ Reactor Context → MDC
                    var ctx = signal.getContextView();
                    ctx.getOrEmpty("traceId")
                        .ifPresent(t -> MDC.put("traceId", t.toString()));
                }
            })
            .flatMap(orderId -> {
                log.info("Fetching order: {}", orderId);
                return orderService.findById(orderId);
            })
            .contextWrite(Context.of("traceId", generateTraceId()));
    }
}
```

### Hook tự động cho toàn bộ app

```java
@Configuration
public class ReactiveLoggingConfig {

    @PostConstruct
    public void setupReactorContext() {
        Hooks.onEachOperator("mdc",
            Operators.lift((scannable, subscriber) ->
                new MdcContextLifter<>(subscriber)));
    }
}
```

> 💡 **Spring Boot 3.x + Micrometer Tracing** đã tự động xử lý context propagation cho WebFlux. Bạn chỉ cần thêm dependency `context-propagation`:
>
> ```xml
> <dependency>
>     <groupId>io.micrometer</groupId>
>     <artifactId>context-propagation</artifactId>
> </dependency>
> ```

---

## 11.8 OpenTelemetry Integration (Future Direction)

OpenTelemetry (OTel) đang trở thành **chuẩn mực** cho observability. Nó thống nhất tracing, metrics, và logging.

### So sánh hiện tại vs tương lai

```
Hiện tại (project này):
  Micrometer Tracing → Brave → Zipkin Reporter → Zipkin

Tương lai (OpenTelemetry):
  Micrometer Tracing → OTel Bridge → OTel Collector → Zipkin/Jaeger/Any Backend
```

### Chuyển sang OpenTelemetry

Thay đổi dependencies:

```xml
<!-- Thay thế Brave bridge -->
<!-- Xóa: micrometer-tracing-bridge-brave -->
<!-- Xóa: zipkin-reporter-brave -->

<!-- Thêm: OTel bridge -->
<dependency>
    <groupId>io.micrometer</groupId>
    <artifactId>micrometer-tracing-bridge-otel</artifactId>
</dependency>
<dependency>
    <groupId>io.opentelemetry</groupId>
    <artifactId>opentelemetry-exporter-otlp</artifactId>
</dependency>
```

```yaml
# application.yml
management:
  otlp:
    tracing:
      endpoint: http://otel-collector:4318/v1/traces
```

> 💡 **Khuyến nghị:** Nếu đang bắt đầu project mới, hãy dùng OpenTelemetry. Nếu project đang chạy với Brave/Zipkin, chỉ migrate khi có kế hoạch rõ ràng.

---

## 11.9 Grafana Loki - Alternative to ELK

### Tại sao Grafana Loki?

| Tiêu chí | ELK Stack | Grafana Loki |
|----------|-----------|--------------|
| **Indexing** | Full-text indexing (tốn CPU/RAM) | Chỉ index labels (tiết kiệm) |
| **Storage cost** | Cao (index + data) | Thấp (S3/GCS compatible) |
| **Query** | Lucene query syntax | LogQL (giống PromQL) |
| **Setup** | Phức tạp (3+ components) | Đơn giản (single binary) |
| **Khi nào dùng** | Cần full-text search mạnh | Cần tiết kiệm chi phí |

### Docker Compose cho Loki

```yaml
loki:
  image: grafana/loki:latest
  ports:
    - "3100:3100"
  command: -config.file=/etc/loki/local-config.yaml

promtail:
  image: grafana/promtail:latest
  volumes:
    - /var/log:/var/log
  command: -config.file=/etc/promtail/config.yml
```

### LogQL Query ví dụ

```logql
# Tìm tất cả ERROR logs từ order-service
{service="order-service"} |= "ERROR"

# Đếm errors per minute
rate({service="order-service"} |= "ERROR" [1m])

# Tìm slow requests (> 1000ms)
{service="order-service"} | json | duration > 1000
```

---

## 11.10 Alerting Based on Log Patterns

### Elasticsearch Watcher (ELK)

```json
{
  "trigger": {
    "schedule": { "interval": "1m" }
  },
  "input": {
    "search": {
      "request": {
        "indices": ["app-logs-*"],
        "body": {
          "query": {
            "bool": {
              "must": [
                { "match": { "level": "ERROR" } },
                { "range": { "@timestamp": { "gte": "now-1m" } } }
              ]
            }
          }
        }
      }
    }
  },
  "condition": {
    "compare": { "ctx.payload.hits.total": { "gt": 10 } }
  },
  "actions": {
    "slack_alert": {
      "webhook": {
        "url": "https://hooks.slack.com/services/...",
        "body": "🔴 {{ctx.payload.hits.total}} errors in last minute!"
      }
    }
  }
}
```

### Grafana Alerting (với Loki)

```yaml
# Grafana alert rule
- alert: HighErrorRate
  expr: |
    rate({service="order-service"} |= "ERROR" [5m]) > 0.1
  for: 2m
  labels:
    severity: critical
  annotations:
    summary: "High error rate in order-service"
```

---

## 11.11 Log-based Metrics

### Đếm errors và tracking patterns với Micrometer

```java
@Component
public class LogMetricsAspect {

    private final MeterRegistry meterRegistry;

    public LogMetricsAspect(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    @Around("execution(* com.example..*.*(..)) && @annotation(LogMetric)")
    public Object trackMetric(ProceedingJoinPoint joinPoint) throws Throwable {
        Timer.Sample sample = Timer.start(meterRegistry);
        String methodName = joinPoint.getSignature().getName();

        try {
            Object result = joinPoint.proceed();
            sample.stop(Timer.builder("method.execution")
                .tag("method", methodName)
                .tag("status", "success")
                .register(meterRegistry));
            return result;
        } catch (Exception e) {
            sample.stop(Timer.builder("method.execution")
                .tag("method", methodName)
                .tag("status", "error")
                .register(meterRegistry));

            meterRegistry.counter("method.errors",
                "method", methodName,
                "exception", e.getClass().getSimpleName())
                .increment();

            throw e;
        }
    }
}
```

---

## 11.12 Performance Benchmarking: Sync vs Async Logging

### Benchmark kết quả (tham khảo)

| Scenario | Throughput (ops/sec) | Latency (p99) |
|----------|---------------------|----------------|
| No logging | 50,000 | 2ms |
| Sync Console | 35,000 | 8ms |
| Sync File | 30,000 | 12ms |
| **Async File** | **48,000** | **3ms** |
| Sync JSON File | 25,000 | 15ms |
| **Async JSON File** | **47,000** | **3ms** |
| Sync Network (Logstash) | 15,000 | 30ms |
| **Async Network** | **45,000** | **4ms** |

> 💡 **Kết luận:** Async logging gần như **không ảnh hưởng** performance. Luôn dùng `AsyncAppender` trong production, đặc biệt với network appender.

### Chạy benchmark đơn giản

```java
@SpringBootTest
public class LoggingBenchmark {

    private static final Logger log = LoggerFactory.getLogger(
        LoggingBenchmark.class);

    @Test
    void benchmarkLogging() {
        int iterations = 100_000;

        long start = System.nanoTime();
        for (int i = 0; i < iterations; i++) {
            log.info("Benchmark log message iteration={} data={}",
                i, "some-data-" + i);
        }
        long durationMs = (System.nanoTime() - start) / 1_000_000;

        System.out.printf("Logged %d messages in %dms (%.0f ops/sec)%n",
            iterations, durationMs,
            (double) iterations / durationMs * 1000);
    }
}
```

---

## 11.13 Production Incident Debugging Workflow

```
┌───────────────────────────────────────────────────┐
│  1. ALERT: "High error rate in order-service"     │
└───────────────────────┬───────────────────────────┘
                        │
                        ▼
┌───────────────────────────────────────────────────┐
│  2. Kibana: Search level=ERROR, last 15 min       │
│     → Tìm pattern: NullPointerException ×500     │
└───────────────────────┬───────────────────────────┘
                        │
                        ▼
┌───────────────────────────────────────────────────┐
│  3. Copy traceId từ một error log                 │
│     → Search traceId trong Kibana                 │
│     → Xem toàn bộ request flow                    │
└───────────────────────┬───────────────────────────┘
                        │
                        ▼
┌───────────────────────────────────────────────────┐
│  4. Zipkin: Paste traceId → xem trace timeline    │
│     → Phát hiện: payment-service timeout 30s      │
└───────────────────────┬───────────────────────────┘
                        │
                        ▼
┌───────────────────────────────────────────────────┐
│  5. Bật DEBUG cho payment-service (Actuator)      │
│     → Thấy DB connection pool exhausted           │
└───────────────────────┬───────────────────────────┘
                        │
                        ▼
┌───────────────────────────────────────────────────┐
│  6. FIX: Tăng connection pool + fix slow query    │
│     → Tắt DEBUG, verify error rate giảm           │
└───────────────────────────────────────────────────┘
```

### Các bước chi tiết

1. **Nhận alert** → Xác nhận severity
2. **Kibana search** → Xác định error pattern
3. **Trace correlation** → Tìm root cause service
4. **Zipkin analysis** → Xác định bottleneck
5. **Dynamic DEBUG** → Thu thập thêm thông tin
6. **Fix & verify** → Deploy fix, monitor

> 💡 **Tip cho on-call:** Luôn ghi lại timeline của incident. Sau khi fix, viết postmortem và cập nhật runbook.

---

## 11.14 Tổng kết

| Topic | Khi nào cần |
|-------|-------------|
| Dynamic log levels | Troubleshoot production issues |
| Data masking | Bất cứ khi nào log chứa PII/sensitive data |
| Custom appender | Gửi logs đến hệ thống đặc thù |
| Async logging | **Luôn luôn** trong production |
| Message queue correlation | Khi dùng Kafka/RabbitMQ |
| Reactive logging | Khi dùng WebFlux |
| OpenTelemetry | Project mới hoặc kế hoạch migration |
| Grafana Loki | Khi cần tiết kiệm chi phí storage |

> 📖 **Tiếp theo:** [Chương 12 - Production Checklist & Tổng kết](12-production-checklist.md) — tổng hợp mọi thứ thành checklist thực tế cho production.
