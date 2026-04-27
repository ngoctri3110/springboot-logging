# Chương 1: Cơ Bản Về Logging Trong Java

[← Về trang chính](./README.md) | [Chương 2: SLF4J và Logback →](./02-slf4j-logback.md)

---

## 1.1 Logging là gì?

**Logging** là quá trình ghi lại các sự kiện, thông tin, và lỗi xảy ra trong ứng dụng khi nó đang chạy. Log giúp developer:

- **Debug**: Tìm và sửa lỗi trong quá trình phát triển
- **Monitor**: Theo dõi hệ thống trong production
- **Audit**: Ghi lại các hành động quan trọng (ai làm gì, khi nào)
- **Troubleshoot**: Phân tích sự cố khi hệ thống gặp vấn đề
- **Performance**: Phát hiện bottleneck và slow operation

## 1.2 Tại sao cần Logging?

Hãy tưởng tượng ứng dụng của bạn đang chạy trên production lúc 3 giờ sáng và khách hàng báo lỗi. Bạn không thể:
- Attach debugger vào production server
- Reproduce lỗi trên môi trường local
- Hỏi người dùng "bạn đã làm gì?"

**Log chính là đôi mắt của bạn trong production.** Không có log, bạn "mù" hoàn toàn.

## 1.3 Các Log Level

Logging framework định nghĩa các **log level** để phân loại mức độ quan trọng của thông điệp. Từ thấp đến cao:

### TRACE (Mức thấp nhất)

Thông tin rất chi tiết, thường chỉ dùng khi debug sâu. Không bao giờ bật trong production.

```java
// Từ file: src/main/java/com/example/logging/controller/OrderController.java
log.trace("TRACE-level detail: listing orders with full store scan");
```

**Khi nào dùng**: Theo dõi flow của chương trình từng bước, dump biến, loop iteration.

### DEBUG

Thông tin hữu ích cho developer khi debug. Bật trong môi trường dev, tắt trong production.

```java
// Từ file: src/main/java/com/example/logging/service/UserService.java
log.debug("Fetching all users, count={}", userStore.size());
log.debug("Looking up user by id={}", id);
log.debug("Found user: id={}, name={}", user.getId(), user.getName());
```

**Khi nào dùng**: Input/output của method, giá trị biến quan trọng, trạng thái internal.

### INFO

Thông tin về hoạt động bình thường của hệ thống. Đây là level mặc định cho production.

```java
// Từ file: src/main/java/com/example/logging/service/OrderService.java
log.info("Order created: id={}, product={}, quantity={}, price={}, status={}",
        id, order.getProductName(), order.getQuantity(), order.getPrice(), order.getStatus());
```

**Khi nào dùng**: Startup/shutdown, request đến, business event quan trọng, kết quả operation.

### WARN

Cảnh báo về tình huống bất thường nhưng ứng dụng vẫn hoạt động được.

```java
// Từ file: src/main/java/com/example/logging/service/OrderService.java
log.warn("Order not found: id={}, requestId={}", id, MDC.get("requestId"));

// Từ file: src/main/java/com/example/logging/aspect/LoggingAspect.java
log.warn("Slow method detected: {}.{}() took {}ms", className, methodName, duration);
```

**Khi nào dùng**: Resource gần cạn kiệt, deprecated API được gọi, retry operation, input không hợp lệ nhưng có fallback.

### ERROR (Mức cao nhất thường dùng)

Lỗi nghiêm trọng ảnh hưởng đến chức năng, cần được xử lý.

```java
// Từ file: src/main/java/com/example/logging/service/OrderService.java
log.error("Order processing failed: reason={}, requestId={}",
        e.getMessage(), MDC.get("requestId"), e);

// Từ file: src/main/java/com/example/logging/exception/GlobalExceptionHandler.java
log.error("Unhandled exception: traceId={}, spanId={}",
        MDC.get("traceId"), MDC.get("spanId"), ex);
```

**Khi nào dùng**: Exception không mong đợi, mất kết nối database, external service down, data corruption.

### Bảng tổng hợp Log Level

| Level | Mục đích | Production | Ví dụ |
|-------|----------|-----------|-------|
| TRACE | Chi tiết flow | ❌ Tắt | Loop iteration, method entry/exit chi tiết |
| DEBUG | Thông tin debug | ❌ Tắt | Giá trị biến, SQL query, internal state |
| INFO | Hoạt động bình thường | ✅ Bật | Request đến, order created, service started |
| WARN | Cảnh báo | ✅ Bật | Retry, resource thấp, slow operation |
| ERROR | Lỗi nghiêm trọng | ✅ Bật | Exception, connection failed, data error |

> ⚠️ **Lưu ý**: Khi bật một level, tất cả level cao hơn cũng được bật. Ví dụ: bật `INFO` sẽ hiển thị `INFO`, `WARN`, `ERROR` nhưng ẩn `DEBUG` và `TRACE`.

## 1.4 System.out.println vs Logging Framework

Nhiều developer mới bắt đầu dùng `System.out.println()` để debug. Đây là so sánh:

| Tiêu chí | System.out.println | Logging Framework |
|----------|-------------------|-------------------|
| Log Level | ❌ Không có | ✅ TRACE → ERROR |
| Bật/tắt linh hoạt | ❌ Phải xóa code | ✅ Thay đổi config |
| Timestamp | ❌ Không có | ✅ Tự động |
| Thread info | ❌ Không có | ✅ Tự động |
| Output đích | Chỉ console | Console, file, network, database |
| Performance | Chậm (synchronized) | Nhanh hơn (async, buffer) |
| Format chuẩn | ❌ Tùy ý | ✅ Pattern thống nhất |
| Xoay vòng file | ❌ Không | ✅ Rolling policy |
| Filter theo package | ❌ Không | ✅ Logger name hierarchy |

```java
// ❌ KHÔNG NÊN — dùng trong production code
System.out.println("Order created: " + order.getId());

// ✅ NÊN — dùng logging framework
log.info("Order created: id={}", order.getId());
```

## 1.5 Các Logging Framework trong Java

### Java Util Logging (JUL)

Có sẵn trong JDK, không cần thêm dependency. Nhưng API không thân thiện, config phức tạp, ít tính năng.

```java
import java.util.logging.Logger;
Logger logger = Logger.getLogger(MyClass.class.getName());
logger.info("Hello from JUL");
```

### Log4j (1.x) — ⚠️ End of Life

Framework logging đầu tiên phổ biến trong Java. Đã ngừng phát triển, **không nên dùng**.

### Log4j2

Thế hệ tiếp theo của Log4j, hiệu năng cao với Async Logger. Tuy nhiên, đã có CVE nghiêm trọng (Log4Shell — CVE-2021-44228).

### Logback

Được tạo bởi Ceki Gülcü (cũng là tác giả Log4j). Là implementation mặc định của SLF4J. **Spring Boot chọn Logback làm default**.

### SLF4J (Simple Logging Facade for Java)

**Không phải logging framework** — SLF4J là một **facade** (lớp trừu tượng) cho phép bạn viết code logging mà không phụ thuộc vào implementation cụ thể.

```
Your Code → SLF4J API → Logback (hoặc Log4j2, JUL)
```

## 1.6 SLF4J — Facade Pattern cho Logging

### Tại sao cần Facade?

Hãy tưởng tượng bạn viết một thư viện dùng Log4j2. Người dùng thư viện của bạn lại dùng Logback. Hai framework xung đột! SLF4J giải quyết vấn đề này:

```
┌─────────────────────┐
│   Application Code  │
│   (uses SLF4J API)  │
└─────────┬───────────┘
          │
┌─────────▼───────────┐
│     SLF4J API        │  ← Interface (slf4j-api.jar)
└─────────┬───────────┘
          │
┌─────────▼───────────┐
│   SLF4J Binding      │  ← Implementation tự chọn
│  (Logback / Log4j2)  │
└─────────────────────┘
```

### Cách sử dụng SLF4J

Trong project này ([`pom.xml`](../pom.xml)), Spring Boot tự động include SLF4J + Logback:

```xml
<!-- spring-boot-starter-web đã bao gồm spring-boot-starter-logging -->
<!-- spring-boot-starter-logging bao gồm: logback-classic, slf4j-api -->
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-web</artifactId>
</dependency>
```

Cách khai báo Logger trong code:

```java
// Từ file: src/main/java/com/example/logging/service/OrderService.java
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class OrderService {
    private static final Logger log = LoggerFactory.getLogger(OrderService.class);
    // ...
}
```

> 💡 **Tip**: Project này sử dụng Lombok, bạn cũng có thể dùng `@Slf4j` annotation để tự động tạo `log` field. Tuy nhiên, cách khai báo tường minh dễ hiểu hơn cho người mới.

## 1.7 Hello World Logging

Ví dụ đơn giản nhất — log ra các level khác nhau:

```java
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class HelloLogging {
    private static final Logger log = LoggerFactory.getLogger(HelloLogging.class);

    public static void main(String[] args) {
        log.trace("Đây là TRACE — chi tiết nhất");
        log.debug("Đây là DEBUG — thông tin debug");
        log.info("Đây là INFO — hoạt động bình thường");
        log.warn("Đây là WARN — cảnh báo");
        log.error("Đây là ERROR — lỗi nghiêm trọng");
    }
}
```

Output (với level INFO):
```
2024-01-15 10:30:45.123 [main] INFO  HelloLogging - Đây là INFO — hoạt động bình thường
2024-01-15 10:30:45.124 [main] WARN  HelloLogging - Đây là WARN — cảnh báo
2024-01-15 10:30:45.124 [main] ERROR HelloLogging - Đây là ERROR — lỗi nghiêm trọng
```

> Chú ý: TRACE và DEBUG không xuất hiện vì level mặc định là INFO.

## 1.8 Bảng so sánh các Logging Framework

| Tiêu chí | JUL | Log4j 1.x | Log4j2 | Logback | SLF4J |
|----------|-----|-----------|--------|---------|-------|
| Có sẵn trong JDK | ✅ | ❌ | ❌ | ❌ | ❌ |
| Performance | ⭐⭐ | ⭐⭐ | ⭐⭐⭐⭐⭐ | ⭐⭐⭐⭐ | N/A (facade) |
| Async logging | ❌ | ❌ | ✅ (Disruptor) | ✅ (AsyncAppender) | N/A |
| Auto reload config | ❌ | ❌ | ✅ | ✅ | N/A |
| Spring Boot default | ❌ | ❌ | ❌ | ✅ | ✅ (API) |
| Vẫn maintained | ✅ | ❌ EOL | ✅ | ✅ | ✅ |
| Parameterized msg | ❌ | ❌ | ✅ | ✅ | ✅ |

> 🏆 **Khuyến nghị**: Dùng **SLF4J** làm API + **Logback** làm implementation (đây là lựa chọn mặc định của Spring Boot).

## 1.9 Anti-patterns cần tránh

### ❌ String Concatenation trong Log

```java
// ❌ KHÔNG NÊN — tạo String dù log level bị tắt
log.debug("User " + user.getName() + " created order " + order.getId());

// ✅ NÊN — parameterized message, String chỉ tạo khi cần
log.debug("User {} created order {}", user.getName(), order.getId());
```

**Tại sao?** Khi log level là INFO, dòng `debug` sẽ không hiển thị. Nhưng với string concatenation, Java vẫn phải tạo String trước khi gọi method `debug()`. Với parameterized message (`{}`), SLF4J chỉ format string khi thực sự cần log.

### ❌ Log Sensitive Data

```java
// ❌ TUYỆT ĐỐI KHÔNG — log password, credit card, token
log.info("User login: username={}, password={}", username, password);
log.info("Payment: card={}", creditCardNumber);
log.debug("Auth token: {}", jwtToken);

// ✅ NÊN — mask hoặc không log
log.info("User login: username={}", username);
log.info("Payment: card=****{}", lastFourDigits);
log.debug("Auth token present: {}", token != null);
```

### ❌ Catch và chỉ Log rồi Re-throw

```java
// ❌ KHÔNG NÊN — log bị duplicate khi caller cũng log
try {
    process();
} catch (Exception e) {
    log.error("Error", e);  // log ở đây
    throw e;                 // caller cũng sẽ log → duplicate
}

// ✅ NÊN — chọn log HOẶC throw, không cả hai
try {
    process();
} catch (Exception e) {
    throw new BusinessException("Processing failed", e);
}
```

### ❌ Swallow Exception

```java
// ❌ KHÔNG NÊN — nuốt exception, mất stack trace
try {
    process();
} catch (Exception e) {
    log.error("Error: " + e.getMessage());  // mất stack trace!
}

// ✅ NÊN — truyền exception object làm tham số cuối
try {
    process();
} catch (Exception e) {
    log.error("Processing failed: reason={}", e.getMessage(), e);  // có stack trace
}
```

Xem ví dụ thực tế trong project:

```java
// Từ file: src/main/java/com/example/logging/service/OrderService.java
log.error("Order processing failed: reason={}, requestId={}",
        e.getMessage(), MDC.get("requestId"), e);
// ↑ Exception 'e' là tham số cuối — SLF4J tự in stack trace
```

### ❌ Log quá nhiều trong Loop

```java
// ❌ KHÔNG NÊN — 1 triệu dòng log
for (Order order : orders) {  // orders có 1 triệu phần tử
    log.debug("Processing order: {}", order.getId());
}

// ✅ NÊN — log tổng hợp
log.info("Processing {} orders", orders.size());
int processed = 0;
for (Order order : orders) {
    // process...
    processed++;
}
log.info("Processed {}/{} orders successfully", processed, orders.size());
```

---

## Tóm tắt

| Bạn đã học | Chi tiết |
|-----------|---------|
| Logging là gì | Ghi lại sự kiện khi ứng dụng chạy |
| 5 Log Levels | TRACE < DEBUG < INFO < WARN < ERROR |
| SLF4J | Facade pattern — viết code 1 lần, đổi implementation tùy ý |
| Anti-patterns | Không string concat, không log sensitive data, truyền exception object |

> 👉 Tiếp theo: [Chương 2: SLF4J và Logback trong Spring Boot](./02-slf4j-logback.md) — Tìm hiểu cách Spring Boot cấu hình logging, file `logback-spring.xml`, và các Appender.
