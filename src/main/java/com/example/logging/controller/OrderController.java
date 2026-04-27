package com.example.logging.controller;

import com.example.logging.model.Order;
import com.example.logging.service.OrderService;
import io.micrometer.core.annotation.Timed;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/orders")
@Timed(value = "api.orders", description = "Order API endpoints")
public class OrderController {

    private static final Logger log = LoggerFactory.getLogger(OrderController.class);

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping
    public ResponseEntity<List<Order>> listOrders() {
        log.info("Received request to list all orders");
        // TRACE for very verbose output, only visible when TRACE is enabled
        log.trace("TRACE-level detail: listing orders with full store scan");

        List<Order> orders = orderService.getAllOrders();
        log.debug("Returning {} orders", orders.size());
        return ResponseEntity.ok(orders);
    }

    @GetMapping("/{id}")
    public ResponseEntity<Order> getOrder(@PathVariable Long id) {
        // Use MDC for contextual information
        MDC.put("userId", "user-" + id);
        MDC.put("action", "GET_ORDER");
        try {
            log.info("Fetching order: id={}", id);
            Order order = orderService.getOrderById(id);
            return ResponseEntity.ok(order);
        } finally {
            MDC.remove("userId");
            MDC.remove("action");
        }
    }

    @PostMapping
    public ResponseEntity<Order> createOrder(@RequestBody Order order) {
        MDC.put("action", "CREATE_ORDER");
        try {
            log.info("Creating order: product={}, quantity={}", order.getProductName(), order.getQuantity());

            if (order.getQuantity() <= 0) {
                log.warn("Invalid order quantity: {}, rejecting request", order.getQuantity());
                return ResponseEntity.badRequest().build();
            }

            Order created = orderService.createOrder(order);
            log.info("Order created successfully: id={}", created.getId());
            return ResponseEntity.status(HttpStatus.CREATED).body(created);
        } finally {
            MDC.remove("action");
        }
    }

    @GetMapping("/slow")
    public ResponseEntity<Order> slowEndpoint() {
        log.warn("Slow endpoint invoked — this will take 1-3 seconds");
        Order result = orderService.simulateSlowOperation();
        return ResponseEntity.ok(result);
    }
}
