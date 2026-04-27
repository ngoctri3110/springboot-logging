package com.example.logging.service;

import com.example.logging.model.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class UserService {

    private static final Logger log = LoggerFactory.getLogger(UserService.class);

    private final Map<Long, User> userStore = new ConcurrentHashMap<>();

    public UserService() {
        userStore.put(1L, User.builder().id(1L).name("Alice").email("alice@example.com").build());
        userStore.put(2L, User.builder().id(2L).name("Bob").email("bob@example.com").build());
    }

    public List<User> getAllUsers() {
        log.debug("Fetching all users, count={}", userStore.size());
        return List.copyOf(userStore.values());
    }

    public User getUserById(Long id) {
        log.debug("Looking up user by id={}", id);
        User user = userStore.get(id);
        if (user == null) {
            log.warn("User not found: id={}", id);
            return null;
        }
        log.debug("Found user: id={}, name={}", user.getId(), user.getName());
        return user;
    }
}
