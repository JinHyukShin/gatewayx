package com.gatewayx.admin.sse;

import java.time.Instant;
import java.util.Map;

/**
 * SSE로 전송되는 실시간 메트릭 스냅샷.
 */
public record MetricSnapshot(
        double totalRequests,
        double requestsPerSecond,
        double avgResponseTime,
        double p99ResponseTime,
        int activeConnections,
        double rateLimitRejections,
        Map<String, String> circuitBreakerStates,
        Instant timestamp
) {
}
