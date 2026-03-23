package com.gatewayx.gateway.filter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gatewayx.common.dto.ApiResponse;
import com.gatewayx.gateway.config.RateLimitProperties;
import com.gatewayx.gateway.ratelimit.RateLimitService;
import com.gatewayx.gateway.ratelimit.RateLimitService.RateLimitResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

@Component
public class RateLimitFilter implements GlobalFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(RateLimitFilter.class);

    private final RateLimitService rateLimitService;
    private final RateLimitProperties rateLimitProperties;
    private final ObjectMapper objectMapper;

    public RateLimitFilter(RateLimitService rateLimitService,
                           RateLimitProperties rateLimitProperties,
                           ObjectMapper objectMapper) {
        this.rateLimitService = rateLimitService;
        this.rateLimitProperties = rateLimitProperties;
        this.objectMapper = objectMapper;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest();

        String userId = request.getHeaders().getFirst("X-User-Id");
        String apiKeyPrefix = request.getHeaders().getFirst("X-Api-Key-Prefix");
        String clientIp = resolveClientIp(request);

        String key = rateLimitService.resolveKey(userId, apiKeyPrefix, clientIp);

        return rateLimitService.isAllowed(key, null, null, 1)
                .flatMap(result -> {
                    if (result.allowed()) {
                        addRateLimitHeaders(exchange, result);
                        return chain.filter(exchange);
                    } else {
                        return onRateLimited(exchange, result);
                    }
                });
    }

    @Override
    public int getOrder() {
        return 20;
    }

    private void addRateLimitHeaders(ServerWebExchange exchange, RateLimitResult result) {
        HttpHeaders headers = exchange.getResponse().getHeaders();
        headers.set("X-RateLimit-Remaining", String.valueOf(result.remainingTokens()));
        headers.set("X-RateLimit-Limit", String.valueOf(result.burstCapacity()));
    }

    private Mono<Void> onRateLimited(ServerWebExchange exchange, RateLimitResult result) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(HttpStatus.TOO_MANY_REQUESTS);
        response.getHeaders().setContentType(MediaType.APPLICATION_JSON);
        response.getHeaders().set("X-RateLimit-Remaining", "0");
        response.getHeaders().set("X-RateLimit-Limit", String.valueOf(result.burstCapacity()));

        int retryAfter = Math.max(1, (int) Math.ceil(1.0 / rateLimitProperties.getDefaultReplenishRate()));
        response.getHeaders().set("Retry-After", String.valueOf(retryAfter));

        ApiResponse<Void> body = ApiResponse.error("RATE_LIMITED", "Too many requests. Please retry later.");
        byte[] bytes;
        try {
            bytes = objectMapper.writeValueAsBytes(body);
        } catch (JsonProcessingException e) {
            bytes = "{\"success\":false,\"error\":{\"code\":\"RATE_LIMITED\",\"message\":\"Too many requests\"}}"
                    .getBytes(StandardCharsets.UTF_8);
        }

        DataBuffer buffer = response.bufferFactory().wrap(bytes);
        return response.writeWith(Mono.just(buffer));
    }

    private String resolveClientIp(ServerHttpRequest request) {
        String xForwardedFor = request.getHeaders().getFirst("X-Forwarded-For");
        if (xForwardedFor != null && !xForwardedFor.isBlank()) {
            return xForwardedFor.split(",")[0].trim();
        }
        InetSocketAddress remoteAddress = request.getRemoteAddress();
        if (remoteAddress != null) {
            InetAddress address = remoteAddress.getAddress();
            return address != null ? address.getHostAddress() : remoteAddress.getHostString();
        }
        return "unknown";
    }
}
