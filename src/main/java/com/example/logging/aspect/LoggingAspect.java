package com.example.logging.aspect;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Aspect
@Component
public class LoggingAspect {

    private static final Logger log = LoggerFactory.getLogger(LoggingAspect.class);

    @Around("execution(* com.example.logging.controller..*(..)) || execution(* com.example.logging.service..*(..))")
    public Object logMethodExecution(ProceedingJoinPoint joinPoint) throws Throwable {
        String className = joinPoint.getTarget().getClass().getSimpleName();
        String methodName = joinPoint.getSignature().getName();

        log.debug("→ Entering {}.{}()", className, methodName);
        long start = System.currentTimeMillis();

        try {
            Object result = joinPoint.proceed();
            long duration = System.currentTimeMillis() - start;
            log.debug("← Exiting {}.{}(), duration={}ms", className, methodName, duration);

            if (duration > 1000) {
                log.warn("Slow method detected: {}.{}() took {}ms", className, methodName, duration);
            }

            return result;
        } catch (Throwable ex) {
            long duration = System.currentTimeMillis() - start;
            log.error("✗ Exception in {}.{}() after {}ms: {}", className, methodName, duration, ex.getMessage());
            throw ex;
        }
    }

    @Around("@annotation(tracker)")
    public Object trackLatency(ProceedingJoinPoint joinPoint, ApiLatencyTracker tracker) throws Throwable {
        String operationName = tracker.value().isEmpty()
                ? joinPoint.getSignature().toShortString()
                : tracker.value();

        long start = System.nanoTime();
        try {
            Object result = joinPoint.proceed();
            long durationMs = (System.nanoTime() - start) / 1_000_000;

            String latencyBucket;
            if (durationMs < 100) {
                latencyBucket = "fast (<100ms)";
            } else if (durationMs < 500) {
                latencyBucket = "normal (100-500ms)";
            } else if (durationMs < 2000) {
                latencyBucket = "slow (500ms-2s)";
            } else {
                latencyBucket = "critical (>2s)";
            }

            log.info("API Latency: operation={}, duration={}ms, bucket={}",
                    operationName, durationMs, latencyBucket);
            return result;
        } catch (Throwable ex) {
            long durationMs = (System.nanoTime() - start) / 1_000_000;
            log.error("API Latency (FAILED): operation={}, duration={}ms, error={}",
                    operationName, durationMs, ex.getMessage());
            throw ex;
        }
    }
}
