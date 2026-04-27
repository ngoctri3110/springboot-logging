package com.example.logging.service;

import com.example.logging.config.CustomMetrics;
import com.example.logging.exception.OrderNotFoundException;
import com.example.logging.model.Order;
import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class OrderService {

    private static final Logger log = LoggerFactory.getLogger(OrderService.class);

    private final Map<Long, Order> orderStore = new ConcurrentHashMap<>();
    private final AtomicLong idGenerator = new AtomicLong(1);
    private final CustomMetrics customMetrics;

    public OrderService(CustomMetrics customMetrics) {
        this.customMetrics = customMetrics;
        // Seed some sample data
        createOrder(Order.builder().productName("Laptop").quantity(1).price(new BigDecimal("999.99")).build());
        createOrder(Order.builder().productName("Mouse").quantity(3).price(new BigDecimal("29.99")).build());
        createOrder(Order.builder().productName("Keyboard").quantity(2).price(new BigDecimal("79.99")).build());
    }

    public List<Order> getAllOrders() {
        log.debug("Fetching all orders, current store size={}", orderStore.size());
        return List.copyOf(orderStore.values());
    }

    public Order getOrderById(Long id) {
        // Best practice: parameterized logging, no string concatenation
        log.debug("Looking up order by id={}", id);

        Order order = orderStore.get(id);
        if (order == null) {
            // WARN level for expected-but-notable situations
            log.warn("Order not found: id={}, requestId={}", id, MDC.get("requestId"));
            customMetrics.incrementOrderError();
            throw new OrderNotFoundException(id);
        }

        log.debug("Found order: id={}, productName={}, status={}", order.getId(), order.getProductName(), order.getStatus());
        return order;
    }

    public Order createOrder(Order order) {
        long id = idGenerator.getAndIncrement();
        order.setId(id);
        order.setStatus("CREATED");
        order.setCreatedAt(LocalDateTime.now());
        orderStore.put(id, order);

        // Structured logging with key-value pairs for easy parsing
        log.info("Order created: id={}, product={}, quantity={}, price={}, status={}",
                id, order.getProductName(), order.getQuantity(), order.getPrice(), order.getStatus());

        customMetrics.incrementOrderCreated();
        return order;
    }

    public Order simulateSlowOperation() {
        Timer.Sample sample = customMetrics.startTimer();
        long sleepTime = 1000 + (long) (Math.random() * 2000);
        log.info("Starting slow operation, estimated duration={}ms", sleepTime);

        try {
            Thread.sleep(sleepTime);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            // ERROR level with exception for stack trace
            log.error("Slow operation interrupted after planned {}ms sleep", sleepTime, e);
            throw new RuntimeException("Operation interrupted", e);
        }

        log.info("Slow operation completed, actual duration={}ms", sleepTime);
        Order result = orderStore.values().stream().findFirst().orElse(null);
        customMetrics.stopTimer(sample);
        return result;
    }

    public void demonstrateExceptionLogging() {
        try {
            // Simulate a processing failure
            throw new IllegalStateException("Simulated processing failure");
        } catch (IllegalStateException e) {
            // Best practice: log exception with context, let logback handle the stack trace
            log.error("Order processing failed: reason={}, requestId={}", e.getMessage(), MDC.get("requestId"), e);
        }
    }
}
