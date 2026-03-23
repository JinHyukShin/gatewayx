package com.gatewayx.gateway.metrics;

import io.micrometer.core.instrument.Timer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.core.Ordered;
import org.springframework.http.HttpStatusCode;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

/**
 * 메트릭 수집 필터 (order=100, 가장 마지막).
 * 각 요청의 시작/종료 시점에 gateway_requests_total, gateway_request_duration,
 * gateway_active_connections 메트릭을 기록한다.
 */
@Component
public class MetricsFilter implements GlobalFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(MetricsFilter.class);

    private final GatewayMetrics gatewayMetrics;

    public MetricsFilter(GatewayMetrics gatewayMetrics) {
        this.gatewayMetrics = gatewayMetrics;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String service = resolveServiceId(exchange);
        String method = exchange.getRequest().getMethod().name();

        Timer.Sample sample = Timer.start();
        gatewayMetrics.incrementActiveConnections();

        return chain.filter(exchange)
                .doFinally(signalType -> {
                    gatewayMetrics.decrementActiveConnections();

                    HttpStatusCode statusCode = exchange.getResponse().getStatusCode();
                    int status = statusCode != null ? statusCode.value() : 0;

                    gatewayMetrics.recordRequest(service, method, status);
                    sample.stop(gatewayMetrics.getRequestDurationTimer(service));

                    if (status == 429) {
                        gatewayMetrics.recordRateLimitRejection();
                    }

                    log.debug("Metrics recorded: service={}, method={}, status={}", service, method, status);
                });
    }

    @Override
    public int getOrder() {
        return 100;
    }

    private String resolveServiceId(ServerWebExchange exchange) {
        Route route = exchange.getAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
        if (route != null) {
            return route.getId();
        }
        return "unknown";
    }
}
