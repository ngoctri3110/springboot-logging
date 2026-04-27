# Chương 2: SLF4J và Logback trong Spring Boot

[← Chương 1: Cơ bản về Logging](./01-logging-basics.md) | [Chương 3: Best Practices →](./03-logging-best-practices.md)

---

## 2.1 SLF4J + Logback — Default của Spring Boot

Spring Boot chọn **SLF4J** làm logging API và **Logback** làm implementation mặc định. Khi bạn thêm bất kỳ `spring-boot-starter-*` nào, dependency `spring-boot-starter-logging` được tự động kéo về, bao gồm:

- `slf4j-api` — SLF4J API
- `logback-classic` — Logback implementation
- `logback-core` — Logback core
- `log4j-to-slf4j` — Bridge Log4j → SLF4J
- `jul-to-slf4j` — Bridge JUL → SLF4J

Xem trong [`pom.xml`](../pom.xml) của project:

```xml
<!-- Chỉ cần khai báo starter-web, logging đã đi kèm -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-web</artifactId>
</dependency>

<!-- Thêm Logstash encoder cho structured JSON logging -->
<dependency>
    <groupId>net.logstash.logback</groupId>
    <artifactId>logstash-logback-encoder</artifactId>
    <version>7.4</version>
</dependency>
```

## 2.2 Cách Spring Boot Auto-Configure Logging

Spring Boot tự động cấu hình logging theo thứ tự ưu tiên:

```
1. logback-spring.xml     ← ưu tiên cao nhất (khuyến nghị)
2. logback.xml            ← classic Logback config
3. application.yml        ← cấu hình đơn giản
4. Default Spring Boot    ← fallback mặc định
```

> 💡 **Tip**: Luôn dùng `logback-spring.xml` thay vì `logback.xml` vì file `-spring` hỗ trợ Spring Profile (`<springProfile>`), tính năng rất hữu ích.

## 2.3 Cấu hình Logging trong application.yml

Cấu hình đơn giản nhất qua [`application.yml`](../src/main/resources/application.yml):

```yaml
# Từ file: src/main/resources/application.yml
logging:
  level:
    root: INFO                    # Level mặc định cho tất cả logger
    com.example: DEBUG            # Level cho package com.example
```

### Các property hay dùng

| Property | Mô tả | Ví dụ |
|----------|--------|-------|
| `logging.level.<logger>` | Set log level cho logger cụ thể | `logging.level.com.example: DEBUG` |
| `logging.file.name` | Ghi log ra file | `logging.file.name: app.log` |
| `logging.file.path` | Thư mục chứa log file | `logging.file.path: /var/log/app` |
| `logging.pattern.console` | Pattern cho console output | `%d{HH:mm:ss} %-5level %msg%n` |
| `logging.pattern.file` | Pattern cho file output | `%d %-5level [%thread] %logger - %msg%n` |
| `logging.logback.rollingpolicy.max-file-size` | Kích thước tối đa mỗi file | `50MB` |
| `logging.logback.rollingpolicy.max-history` | Số ngày giữ log | `30` |

> ⚠️ **Lưu ý**: Khi có `logback-spring.xml`, các property `logging.pattern.*` trong `application.yml` sẽ bị **ghi đè** bởi cấu hình trong file XML.

## 2.4 Logback Architecture

Logback có 3 thành phần chính:

```
┌──────────────────────────────────────────────────┐
│                   Logger                          │
│  (tạo log event, gắn với tên class/package)      │
└──────────┬───────────────────────────────────────┘
           │ gửi LoggingEvent
┌──────────▼───────────────────────────────────────┐
│                  Appender                         │
│  (quyết định log đi đâu: console, file, network) │
└──────────┬───────────────────────────────────────┘
           │ format message
┌──────────▼───────────────────────────────────────┐
│              Encoder / Layout                     │
│  (quyết định log trông như thế nào)               │
└──────────────────────────────────────────────────┘
```

### Logger

- Mỗi Logger có một **tên** (thường là fully-qualified class name)
- Logger được tổ chức theo **hierarchy**: `com.example.logging.service` kế thừa từ `com.example.logging`, kế thừa từ `com.example`, kế thừa từ `root`
- Logger có thể **kế thừa level** từ parent (trừ khi được set tường minh)

### Appender

- Quyết định **đích đến** của log: console, file, TCP socket, database
- Một Logger có thể có **nhiều Appender** (ghi log ra nhiều nơi cùng lúc)
- `additivity="false"` ngăn log bị ghi trùng lên parent appender

### Encoder

- Chuyển đổi `LoggingEvent` thành **byte array** để ghi ra output
- `PatternLayoutEncoder` — format text theo pattern
- `LogstashEncoder` — output JSON cho structured logging

## 2.5 File logback-spring.xml chi tiết

Hãy phân tích từng phần trong [`logback-spring.xml`](../src/main/resources/logback-spring.xml) của project:

### Property — Biến dùng lại

```xml
<!-- Từ file: src/main/resources/logback-spring.xml -->
<property name="LOG_PATH" value="logs"/>
<property name="CONSOLE_PATTERN"
          value="%d{yyyy-MM-dd HH:mm:ss.SSS} [%thread] [%X{traceId:-}] [%X{spanId:-}] %-5level %logger{36} - %msg%n"/>
```

| Phần | Ý nghĩa |
|------|---------|
| `LOG_PATH` | Thư mục chứa log file, dùng `${LOG_PATH}` để tham chiếu |
| `CONSOLE_PATTERN` | Pattern format cho log message (giải thích bên dưới) |

### Console Appender

```xml
<appender name="CONSOLE" class="ch.qos.logback.core.ConsoleAppender">
    <encoder>
        <pattern>${CONSOLE_PATTERN}</pattern>
    </encoder>
</appender>
```

Output ra `System.out` với pattern đã định nghĩa. Đơn giản nhất, dùng cho development.

### JSON File Appender (Structured Logging)

```xml
<appender name="JSON_FILE" class="ch.qos.logback.core.rolling.RollingFileAppender">
    <file>${LOG_PATH}/app.json</file>
    <rollingPolicy class="ch.qos.logback.core.rolling.SizeAndTimeBasedRollingPolicy">
        <fileNamePattern>${LOG_PATH}/app-%d{yyyy-MM-dd}.%i.json</fileNamePattern>
        <maxFileSize>50MB</maxFileSize>
        <maxHistory>30</maxHistory>
        <totalSizeCap>1GB</totalSizeCap>
    </rollingPolicy>
    <encoder class="net.logstash.logback.encoder.LogstashEncoder">
        <includeMdcKeyName>traceId</includeMdcKeyName>
        <includeMdcKeyName>spanId</includeMdcKeyName>
        <includeMdcKeyName>requestId</includeMdcKeyName>
        <includeMdcKeyName>userId</includeMdcKeyName>
        <includeMdcKeyName>clientIp</includeMdcKeyName>
        <includeMdcKeyName>action</includeMdcKeyName>
    </encoder>
</appender>
```

| Cấu hình | Ý nghĩa |
|-----------|---------|
| `file` | File log hiện tại: `logs/app.json` |
| `fileNamePattern` | File xoay vòng: `app-2024-01-15.0.json`, `.1.json`, ... |
| `maxFileSize` | Mỗi file tối đa 50MB, sau đó tạo file mới (`.i` tăng lên) |
| `maxHistory` | Giữ log 30 ngày |
| `totalSizeCap` | Tổng dung lượng tối đa 1GB, xóa file cũ nhất khi vượt |
| `LogstashEncoder` | Output JSON format, tự động include MDC fields |
| `includeMdcKeyName` | Chỉ include các MDC key được liệt kê |

Output JSON trông như thế này:
```json
{
  "@timestamp": "2024-01-15T10:30:45.123+07:00",
  "@version": "1",
  "message": "Order created: id=1, product=Laptop",
  "logger_name": "com.example.logging.service.OrderService",
  "thread_name": "http-nio-8080-exec-1",
  "level": "INFO",
  "traceId": "abc123def456",
  "spanId": "789xyz",
  "requestId": "a1b2c3d4",
  "userId": "user-1",
  "clientIp": "192.168.1.100",
  "action": "CREATE_ORDER"
}
```

### Plain Text File Appender

```xml
<appender name="FILE" class="ch.qos.logback.core.rolling.RollingFileAppender">
    <file>${LOG_PATH}/app.log</file>
    <rollingPolicy class="ch.qos.logback.core.rolling.SizeAndTimeBasedRollingPolicy">
        <fileNamePattern>${LOG_PATH}/app-%d{yyyy-MM-dd}.%i.log</fileNamePattern>
        <maxFileSize>50MB</maxFileSize>
        <maxHistory>30</maxHistory>
        <totalSizeCap>1GB</totalSizeCap>
    </rollingPolicy>
    <encoder>
        <pattern>${CONSOLE_PATTERN}</pattern>
    </encoder>
</appender>
```

Tương tự JSON File nhưng output text format, dùng cho đọc bằng mắt hoặc `grep`.

## 2.6 Appender Types

| Appender | Class | Mục đích |
|----------|-------|----------|
| Console | `ConsoleAppender` | Ghi ra stdout/stderr |
| File | `FileAppender` | Ghi ra 1 file cố định (không xoay vòng) |
| Rolling File | `RollingFileAppender` | Ghi ra file + xoay vòng theo thời gian/kích thước |
| TCP/Socket | `SocketAppender` | Gửi log qua network (ví dụ: đến Logstash) |
| Async | `AsyncAppender` | Wrap appender khác, ghi log bất đồng bộ |

### Khi nào dùng loại nào?

- **Development**: `ConsoleAppender` là đủ
- **Production**: `RollingFileAppender` + `LogstashEncoder` (JSON)
- **Microservices**: Thêm TCP appender gửi đến ELK Stack
- **High-throughput**: Wrap trong `AsyncAppender` để giảm blocking

## 2.7 Rolling Policies

### TimeBasedRollingPolicy

Xoay vòng theo **thời gian** (ngày, giờ, phút):

```xml
<rollingPolicy class="ch.qos.logback.core.rolling.TimeBasedRollingPolicy">
    <fileNamePattern>${LOG_PATH}/app-%d{yyyy-MM-dd}.log</fileNamePattern>
    <maxHistory>30</maxHistory>
</rollingPolicy>
```

- `%d{yyyy-MM-dd}` → xoay vòng mỗi **ngày**
- `%d{yyyy-MM-dd_HH}` → xoay vòng mỗi **giờ**
- `maxHistory=30` → giữ 30 file cũ

### SizeAndTimeBasedRollingPolicy

Xoay vòng theo **thời gian VÀ kích thước** — đây là policy được dùng trong project:

```xml
<!-- Từ file: src/main/resources/logback-spring.xml -->
<rollingPolicy class="ch.qos.logback.core.rolling.SizeAndTimeBasedRollingPolicy">
    <fileNamePattern>${LOG_PATH}/app-%d{yyyy-MM-dd}.%i.json</fileNamePattern>
    <maxFileSize>50MB</maxFileSize>
    <maxHistory>30</maxHistory>
    <totalSizeCap>1GB</totalSizeCap>
</rollingPolicy>
```

- `%d{yyyy-MM-dd}` → xoay mỗi ngày
- `%i` → index tăng khi file vượt `maxFileSize`
- Kết quả: `app-2024-01-15.0.json`, `app-2024-01-15.1.json`, ...
- `totalSizeCap=1GB` → tổng dung lượng tối đa, tự xóa file cũ

## 2.8 Encoder Patterns — Giải thích từng ký tự

Pattern trong project:
```
%d{yyyy-MM-dd HH:mm:ss.SSS} [%thread] [%X{traceId:-}] [%X{spanId:-}] %-5level %logger{36} - %msg%n
```

| Ký tự | Ý nghĩa | Ví dụ output |
|-------|---------|-------------|
| `%d{yyyy-MM-dd HH:mm:ss.SSS}` | Timestamp với format | `2024-01-15 10:30:45.123` |
| `%thread` | Tên thread | `http-nio-8080-exec-1` |
| `%X{traceId:-}` | MDC key "traceId", nếu null thì để trống (`:-`) | `abc123def456` |
| `%X{spanId:-}` | MDC key "spanId" | `789xyz` |
| `%-5level` | Log level, canh trái 5 ký tự | `INFO `, `DEBUG`, `ERROR` |
| `%logger{36}` | Logger name, tối đa 36 ký tự (viết tắt package) | `c.e.l.service.OrderService` |
| `%msg` | Log message | `Order created: id=1` |
| `%n` | Xuống dòng | `\n` |

### Các ký tự pattern khác hữu ích

| Ký tự | Ý nghĩa |
|-------|---------|
| `%C` | Fully-qualified class name (chậm, tránh trong production) |
| `%M` | Method name (chậm) |
| `%L` | Line number (chậm) |
| `%p` | Giống `%level` |
| `%t` | Giống `%thread` |
| `%ex` | Exception stack trace |
| `%highlight()` | Tô màu theo level (chỉ console) |
| `%cyan()`, `%red()` | Tô màu cụ thể |

> ⚠️ **Cảnh báo**: `%C`, `%M`, `%L` rất chậm vì phải tạo stack trace để lấy thông tin. **Không dùng trong production**.

## 2.9 Profile-based Logging

Một trong những tính năng quan trọng nhất của `logback-spring.xml` là hỗ trợ **Spring Profile**:

```xml
<!-- Từ file: src/main/resources/logback-spring.xml -->

<!-- ==================== PROFILE: dev ==================== -->
<springProfile name="dev | default">
    <root level="INFO">
        <appender-ref ref="CONSOLE"/>
    </root>
    <logger name="com.example" level="DEBUG" additivity="false">
        <appender-ref ref="CONSOLE"/>
    </logger>
</springProfile>

<!-- ==================== PROFILE: prod ==================== -->
<springProfile name="prod">
    <root level="INFO">
        <appender-ref ref="JSON_FILE"/>
        <appender-ref ref="FILE"/>
    </root>
    <logger name="com.example" level="DEBUG" additivity="false">
        <appender-ref ref="JSON_FILE"/>
        <appender-ref ref="FILE"/>
    </logger>
</springProfile>
```

### Phân tích

| Profile | Root Level | com.example Level | Output đích |
|---------|-----------|------------------|-------------|
| `dev` hoặc `default` | INFO | DEBUG | Console only |
| `prod` | INFO | DEBUG | JSON file + Text file |

### Keyword `additivity="false"`

Khi `additivity="true"` (mặc định), log từ `com.example` sẽ được ghi bởi:
1. Appender của logger `com.example` (ví dụ: CONSOLE)
2. **VÀ** appender của `root` (ví dụ: CONSOLE)

→ Log bị **duplicate**! Đặt `additivity="false"` để ngăn điều này.

### Cách chạy với profile

```bash
# Chạy với profile dev (mặc định)
./mvnw spring-boot:run

# Chạy với profile prod
./mvnw spring-boot:run -Dspring-boot.run.profiles=prod

# Hoặc set qua biến môi trường
SPRING_PROFILES_ACTIVE=prod java -jar app.jar
```

## 2.10 Ví dụ thực tế từ Project

### Logger khai báo trong Service

```java
// Từ file: src/main/java/com/example/logging/service/OrderService.java
private static final Logger log = LoggerFactory.getLogger(OrderService.class);

// Structured logging với key-value pairs
log.info("Order created: id={}, product={}, quantity={}, price={}, status={}",
        id, order.getProductName(), order.getQuantity(), order.getPrice(), order.getStatus());
```

### CommonsRequestLoggingFilter

```java
// Từ file: src/main/java/com/example/logging/config/LoggingConfig.java
@Bean
public FilterRegistrationBean<CommonsRequestLoggingFilter> springRequestLoggingFilter() {
    CommonsRequestLoggingFilter filter = new CommonsRequestLoggingFilter();
    filter.setIncludeQueryString(true);
    filter.setIncludePayload(true);
    filter.setMaxPayloadLength(10000);
    filter.setIncludeHeaders(false);
    filter.setAfterMessagePrefix("REQUEST DATA: ");
    // ...
}
```

Spring Boot cung cấp `CommonsRequestLoggingFilter` để log request details. Cần set level DEBUG cho `org.springframework.web.filter.CommonsRequestLoggingFilter`.

### AOP-based Logging

```java
// Từ file: src/main/java/com/example/logging/aspect/LoggingAspect.java
@Around("execution(* com.example.logging.controller..*(..)) || execution(* com.example.logging.service..*(..))")
public Object logMethodExecution(ProceedingJoinPoint joinPoint) throws Throwable {
    log.debug("→ Entering {}.{}()", className, methodName);
    // ...
    log.debug("← Exiting {}.{}(), duration={}ms", className, methodName, duration);

    if (duration > 1000) {
        log.warn("Slow method detected: {}.{}() took {}ms", className, methodName, duration);
    }
    // ...
}
```

AOP cho phép logging tự động cho mọi method trong controller và service mà không cần thêm code logging vào từng method.

---

## Tóm tắt

| Bạn đã học | Chi tiết |
|-----------|---------|
| Spring Boot default | SLF4J + Logback, auto-configured |
| logback-spring.xml | Hỗ trợ Spring Profile, ưu tiên cao nhất |
| Appender types | Console, File, RollingFile, JSON (LogstashEncoder) |
| Rolling Policy | TimeBasedRollingPolicy, SizeAndTimeBasedRollingPolicy |
| Pattern | `%d`, `%thread`, `%X{mdc}`, `%-5level`, `%logger`, `%msg`, `%n` |
| Profile | `<springProfile name="dev">` vs `<springProfile name="prod">` |

> 👉 Tiếp theo: [Chương 3: Best Practices Logging](./03-logging-best-practices.md) — Từ Junior đến Senior, học cách logging chuyên nghiệp.
