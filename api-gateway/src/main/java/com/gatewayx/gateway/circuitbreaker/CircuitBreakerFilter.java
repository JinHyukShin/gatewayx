package com.gatewayx.gateway.circuitbreaker;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gatewayx.common.dto.ApiResponse;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.reactor.circuitbreaker.operator.CircuitBreakerOperator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.Set;

@Component
public class CircuitBreakerFilter implements GlobalFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(CircuitBreakerFilter.class);

    private static final String DEFAULT_CB_NAME = "default";

    /**
     * 허용된 서비스 화이트리스트.
     * 이 목록에 없는 서비스는 "default" CB 인스턴스를 공유하여
     * 알 수 없는 서비스명으로 무한히 CB 인스턴스가 생성되는 것을 방지한다.
     */
    private static final Set<String> ALLOWED_SERVICES = Set.of(
            "order-service",
            "product-service",
            "user-service",
            "auth-service",
            "api-keys-service",
            "admin-service"
    );

    private final CircuitBreakerRegistry circuitBreakerRegistry;
    private final ObjectMapper objectMapper;

    public CircuitBreakerFilter(CircuitBreakerRegistry circuitBreakerRegistry,
                                ObjectMapper objectMapper) {
        this.circuitBreakerRegistry = circuitBreakerRegistry;
        this.objectMapper = objectMapper;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        String serviceId = resolveServiceId(exchange);
        if (serviceId == null) {
            return chain.filter(exchange);
        }

        String cbName = resolveCbName(serviceId);
        CircuitBreaker circuitBreaker = circuitBreakerRegistry.circuitBreaker(cbName);

        return chain.filter(exchange)
                .transformDeferred(CircuitBreakerOperator.of(circuitBreaker))
                .onErrorResume(CallNotPermittedException.class, e -> {
                    log.warn("Circuit breaker OPEN for service {} (cb={}): {}",
                            serviceId, cbName, e.getMessage());
                    return onServiceUnavailable(exchange, serviceId);
                })
                .onErrorResume(Exception.class, e -> {
                    log.error("Error during circuit breaker filtered call to service {} (cb={}): {}",
                            serviceId, cbName, e.getMessage());
                    return Mono.error(e);
                });
    }

    @Override
    public int getOrder() {
        return 30;
    }

    /**
     * 화이트리스트에 등록된 서비스는 전용 CB 인스턴스를 사용하고,
     * 그 외에는 "default" CB 인스턴스를 공유한다.
     */
    private String resolveCbName(String serviceId) {
        if (ALLOWED_SERVICES.contains(serviceId)) {
            return serviceId;
        }
        log.debug("Unknown service '{}', using default circuit breaker", serviceId);
        return DEFAULT_CB_NAME;
    }

    private String resolveServiceId(ServerWebExchange exchange) {
        Route route = exchange.getAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
        if (route != null) {
            return route.getId();
        }
        return null;
    }

    private Mono<Void> onServiceUnavailable(ServerWebExchange exchange, String serviceId) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.SERVICE_UNAVAILABLE);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);

        ApiResponse<Void> body = ApiResponse.error(
                "SERVICE_UNAVAILABLE",
                "Service '" + serviceId + "' is temporarily unavailable. Please try again later."
        );
        byte[] bytes;
        try {
            bytes = objectMapper.writeValueAsBytes(body);
        } catch (JsonProcessingException e) {
            bytes = ("{\"success\":false,\"error\":{\"code\":\"SERVICE_UNAVAILABLE\"," +
                    "\"message\":\"Service temporarily unavailable\"}}")
                    .getBytes(StandardCharsets.UTF_8);
        }

        DataBuffer buffer = response.bufferFactory().wrap(bytes);
        return response.writeWith(Mono.just(buffer));
    }
}
