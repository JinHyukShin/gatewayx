package com.gatewayx.admin.sse;

import io.micrometer.core.instrument.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * SSE 기반 실시간 메트릭 스트림 엔드포인트.
 * 2초마다 MetricSnapshot을 발행한다.
 */
@RestController
@RequestMapping("/api/v1/admin/monitoring")
public class MonitoringController {

    private static final Logger log = LoggerFactory.getLogger(MonitoringController.class);

    private final MeterRegistry meterRegistry;

    public MonitoringController(MeterRegistry meterRegistry) {
        this.meterRegistry = meterRegistry;
    }

    @GetMapping(value = "/sse", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<MetricSnapshot>> streamMetrics() {
        return Flux.interval(Duration.ofSeconds(2))
                .map(seq -> ServerSentEvent.<MetricSnapshot>builder()
                        .id(String.valueOf(seq))
                        .event("metrics")
                        .data(collectSnapshot())
                        .build());
    }

    private MetricSnapshot collectSnapshot() {
        double totalRequests = getCounterValue("gateway_requests_total");
        double rateLimitRejections = getCounterValue("gateway_rate_limit_rejected");
        double avgResponseTime = getTimerMean("gateway_request_duration");
        double p99ResponseTime = getTimerPercentile("gateway_request_duration", 0.99);
        int activeConnections = (int) getGaugeValue("gateway_active_connections");
        double requestsPerSecond = getTimerThroughput("gateway_request_duration");
        Map<String, String> cbStates = getCircuitBreakerStates();

        return new MetricSnapshot(
                totalRequests,
                requestsPerSecond,
                avgResponseTime,
                p99ResponseTime,
                activeConnections,
                rateLimitRejections,
                cbStates,
                Instant.now()
        );
    }

    private double getCounterValue(String name) {
        double total = 0.0;
        for (Meter meter : meterRegistry.getMeters()) {
            if (meter.getId().getName().equals(name) && meter instanceof Counter counter) {
                total += counter.count();
            }
        }
        return total;
    }

    private double getGaugeValue(String name) {
        Gauge gauge = meterRegistry.find(name).gauge();
        return gauge != null ? gauge.value() : 0.0;
    }

    private double getTimerMean(String name) {
        double totalTime = 0.0;
        long totalCount = 0;
        for (Meter meter : meterRegistry.getMeters()) {
            if (meter.getId().getName().equals(name) && meter instanceof Timer timer) {
                totalTime += timer.totalTime(java.util.concurrent.TimeUnit.MILLISECONDS);
                totalCount += timer.count();
            }
        }
        return totalCount > 0 ? totalTime / totalCount : 0.0;
    }

    private double getTimerPercentile(String name, double percentile) {
        Timer timer = meterRegistry.find(name).timer();
        if (timer != null) {
            var snapshot = timer.takeSnapshot();
            for (var pv : snapshot.percentileValues()) {
                if (Math.abs(pv.percentile() - percentile) < 0.001) {
                    return pv.value(java.util.concurrent.TimeUnit.MILLISECONDS);
                }
            }
            // Fallback: max as rough p99
            return timer.max(java.util.concurrent.TimeUnit.MILLISECONDS);
        }
        return 0.0;
    }

    private double getTimerThroughput(String name) {
        double totalCount = 0;
        for (Meter meter : meterRegistry.getMeters()) {
            if (meter.getId().getName().equals(name) && meter instanceof Timer timer) {
                totalCount += timer.count();
            }
        }
        // Rough estimate: count / total-time-observed won't be accurate,
        // return mean rate from timer
        Timer timer = meterRegistry.find(name).timer();
        if (timer != null) {
            return timer.mean(java.util.concurrent.TimeUnit.SECONDS) > 0
                    ? timer.count() / timer.totalTime(java.util.concurrent.TimeUnit.SECONDS)
                    : 0.0;
        }
        return 0.0;
    }

    private Map<String, String> getCircuitBreakerStates() {
        Map<String, String> states = new HashMap<>();
        for (Meter meter : meterRegistry.getMeters()) {
            if (meter.getId().getName().equals("gateway_circuit_breaker_state")
                    && meter instanceof Gauge gauge) {
                String service = meter.getId().getTag("service");
                double value = gauge.value();
                String state = switch ((int) value) {
                    case 0 -> "CLOSED";
                    case 1 -> "OPEN";
                    case 2 -> "HALF_OPEN";
                    default -> "UNKNOWN";
                };
                if (service != null) {
                    states.put(service, state);
                }
            }
        }
        return states;
    }
}
