package com.example.logging.config;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

import java.util.concurrent.TimeUnit;

@Component
public class CustomMetrics {

    private final MeterRegistry registry;
    private final Counter orderCreatedCounter;
    private final Counter orderErrorCounter;
    private final Timer orderProcessingTimer;

    public CustomMetrics(MeterRegistry registry) {
        this.registry = registry;

        this.orderCreatedCounter = Counter.builder("business.orders.created")
                .description("Total number of orders created")
                .tag("type", "order")
                .register(registry);

        this.orderErrorCounter = Counter.builder("business.orders.errors")
                .description("Total number of order errors")
                .tag("type", "order")
                .register(registry);

        this.orderProcessingTimer = Timer.builder("business.orders.processing.duration")
                .description("Time taken to process an order")
                .publishPercentiles(0.5, 0.75, 0.9, 0.95, 0.99)
                .publishPercentileHistogram()
                .tag("type", "order")
                .register(registry);
    }

    public void incrementOrderCreated() {
        orderCreatedCounter.increment();
    }

    public void incrementOrderError() {
        orderErrorCounter.increment();
    }

    public Timer.Sample startTimer() {
        return Timer.start(registry);
    }

    public void stopTimer(Timer.Sample sample) {
        sample.stop(orderProcessingTimer);
    }

    public void recordDuration(long durationMs) {
        orderProcessingTimer.record(durationMs, TimeUnit.MILLISECONDS);
    }
}
