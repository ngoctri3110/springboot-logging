package com.example.logging.controller;

import com.example.logging.model.Order;
import com.example.logging.model.User;
import com.example.logging.service.OrderService;
import com.example.logging.service.UserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private static final Logger log = LoggerFactory.getLogger(UserController.class);

    private final UserService userService;
    private final OrderService orderService;

    public UserController(UserService userService, OrderService orderService) {
        this.userService = userService;
        this.orderService = orderService;
    }

    @GetMapping
    public ResponseEntity<List<User>> listUsers() {
        log.info("Received request to list all users");
        List<User> users = userService.getAllUsers();
        log.debug("Returning {} users", users.size());
        return ResponseEntity.ok(users);
    }

    @GetMapping("/{id}")
    public ResponseEntity<Map<String, Object>> getUser(@PathVariable Long id) {
        log.info("Fetching user with id={}", id);

        User user = userService.getUserById(id);
        if (user == null) {
            log.warn("User not found: id={}", id);
            return ResponseEntity.notFound().build();
        }

        // Simulate inter-service call: fetch orders for this user
        log.debug("Simulating inter-service call to fetch orders for userId={}", id);
        List<Order> orders = orderService.getAllOrders();
        log.info("Inter-service call completed: fetched {} orders for userId={}", orders.size(), id);

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("user", user);
        response.put("orders", orders);
        return ResponseEntity.ok(response);
    }
}
