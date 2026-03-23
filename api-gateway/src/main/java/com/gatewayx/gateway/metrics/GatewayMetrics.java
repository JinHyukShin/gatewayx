package com.gatewayx.gateway.metrics;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 커스텀 게이트웨이 메트릭 등록/관리.
 * <p>
 * 등록 메트릭:
 * <ul>
 *   <li>gateway_requests_total (Counter, tags: service, method, status)</li>
 *   <li>gateway_request_duration (Timer, tags: service)</li>
 *   <li>gateway_rate_limit_rejected (Counter)</li>
 *   <li>gateway_circuit_breaker_state (Gauge per service, 0=CLOSED, 1=OPEN, 2=HALF_OPEN)</li>
 *   <li>gateway_active_connections (Gauge)</li>
 * </ul>
 */
@Component
public class GatewayMetrics {

    private final MeterRegistry meterRegistry;
    private final CircuitBreakerRegistry circuitBreakerRegistry;
    private final AtomicInteger activeConnections = new AtomicInteger(0);
    private final ConcurrentMap<String, Timer> timerCache = new ConcurrentHashMap<>();

    public GatewayMetrics(MeterRegistry meterRegistry,
                          CircuitBreakerRegistry circuitBreakerRegistry) {
        this.meterRegistry = meterRegistry;
        this.circuitBreakerRegistry = circuitBreakerRegistry;

        // gateway_active_connections gauge
        Gauge.builder("gateway_active_connections", activeConnections, AtomicInteger::get)
                .description("Number of currently active gateway connections")
                .register(meterRegistry);

        // gateway_rate_limit_rejected counter (pre-register with 0)
        Counter.builder("gateway_rate_limit_rejected")
                .description("Total number of rate-limited requests")
                .register(meterRegistry);

        // CB state gauges: 레지스트리 이벤트 리스너로 새 CB 등록 시 gauge 자동 등록
        circuitBreakerRegistry.getAllCircuitBreakers()
                .forEach(this::registerCircuitBreakerGauge);

        circuitBreakerRegistry.getEventPublisher()
                .onEntryAdded(event -> registerCircuitBreakerGauge(event.getAddedEntry()));
    }

    /**
     * 요청 완료 시 카운터 증가.
     */
    public void recordRequest(String service, String method, int status) {
        Counter.builder("gateway_requests_total")
                .description("Total gateway requests")
                .tag("service", service)
                .tag("method", method)
                .tag("status", String.valueOf(status))
                .register(meterRegistry)
                .increment();
    }

    /**
     * 요청 처리 시간 기록용 Timer 반환.
     */
    public Timer getRequestDurationTimer(String service) {
        return timerCache.computeIfAbsent(service, s ->
                Timer.builder("gateway_request_duration")
                        .description("Gateway request duration")
                        .tag("service", s)
                        .register(meterRegistry));
    }

    /**
     * Rate limit 거부 카운터 증가.
     */
    public void recordRateLimitRejection() {
        meterRegistry.counter("gateway_rate_limit_rejected").increment();
    }

    /**
     * 활성 커넥션 수 증가.
     */
    public void incrementActiveConnections() {
        activeConnections.incrementAndGet();
    }

    /**
     * 활성 커넥션 수 감소.
     */
    public void decrementActiveConnections() {
        activeConnections.decrementAndGet();
    }

    public int getActiveConnectionCount() {
        return activeConnections.get();
    }

    private void registerCircuitBreakerGauge(CircuitBreaker cb) {
        Gauge.builder("gateway_circuit_breaker_state", cb, circuitBreaker -> {
                    CircuitBreaker.State state = circuitBreaker.getState();
                    return switch (state) {
                        case CLOSED -> 0;
                        case OPEN -> 1;
                        case HALF_OPEN -> 2;
                        default -> -1;
                    };
                })
                .description("Circuit breaker state: 0=CLOSED, 1=OPEN, 2=HALF_OPEN")
                .tag("service", cb.getName())
                .register(meterRegistry);
    }
}
