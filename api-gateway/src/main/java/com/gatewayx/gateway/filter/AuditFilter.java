package com.gatewayx.gateway.filter;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.support.ServerWebExchangeUtils;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.HashMap;
import java.util.Map;

/**
 * 감사 로그 필터 (order=90, MetricsFilter 직전).
 *
 * 모든 요청의 감사 로그를 비동기로 admin-service에 전송한다.
 * WebClient로 POST /api/v1/admin/audit-logs 호출 (fire-and-forget).
 *
 * 수집 정보:
 *   - requestId, clientIp, method, path, queryParams
 *   - statusCode, responseTimeMs
 *   - userId (X-User-Id 헤더), userAgent, serviceName
 */
@Component
public class AuditFilter implements GlobalFilter, Ordered {

    private static final Logger log = LoggerFactory.getLogger(AuditFilter.class);
    private static final String START_TIME_ATTR = "auditFilterStartTime";

    private final WebClient auditWebClient;

    public AuditFilter(@Qualifier("auditWebClient") WebClient auditWebClient) {
        this.auditWebClient = auditWebClient;
    }

    @Override
    public int getOrder() {
        return 90;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        exchange.getAttributes().put(START_TIME_ATTR, System.currentTimeMillis());

        return chain.filter(exchange)
                .then(Mono.fromRunnable(() -> sendAuditLog(exchange)));
    }

    private void sendAuditLog(ServerWebExchange exchange) {
        try {
            ServerHttpRequest request = exchange.getRequest();

            // requestId -- LoggingFilter가 응답 헤더에 설정한 X-Request-Id
            String requestId = exchange.getResponse().getHeaders().getFirst("X-Request-Id");
            if (requestId == null) {
                requestId = request.getId();
            }

            // clientIp -- X-Forwarded-For 우선, 없으면 remoteAddress
            String clientIp = resolveClientIp(request);

            String method = request.getMethod().name();
            String path = request.getURI().getPath();
            String queryParams = request.getURI().getRawQuery();

            // statusCode
            HttpStatusCode statusCode = exchange.getResponse().getStatusCode();
            int status = statusCode != null ? statusCode.value() : 0;

            // responseTimeMs
            Long startTime = exchange.getAttribute(START_TIME_ATTR);
            long responseTimeMs = startTime != null ? System.currentTimeMillis() - startTime : 0;

            // userId -- AuthFilter가 설정한 X-User-Id 헤더
            Long userId = parseUserId(request.getHeaders().getFirst("X-User-Id"));

            // userAgent
            String userAgent = request.getHeaders().getFirst(HttpHeaders.USER_AGENT);
            if (userAgent != null && userAgent.length() > 500) {
                userAgent = userAgent.substring(0, 500);
            }

            // serviceName -- 라우팅된 서비스 ID
            String serviceName = resolveServiceId(exchange);

            Map<String, Object> body = new HashMap<>();
            body.put("requestId", requestId);
            body.put("clientIp", clientIp);
            body.put("method", method);
            body.put("path", path);
            body.put("queryParams", queryParams);
            body.put("statusCode", status);
            body.put("responseTimeMs", responseTimeMs);
            body.put("userId", userId);
            body.put("serviceId", serviceName);
            body.put("userAgent", userAgent);

            // fire-and-forget: subscribe하되 결과는 무시
            auditWebClient.post()
                    .uri("/api/v1/admin/audit-logs")
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(body)
                    .retrieve()
                    .bodyToMono(Void.class)
                    .subscribe(
                            unused -> {},
                            error -> log.warn("Failed to send audit log: requestId={}, error={}",
                                    body.get("requestId"), error.getMessage())
                    );
        } catch (Exception e) {
            log.warn("Error preparing audit log: {}", e.getMessage());
        }
    }

    private String resolveClientIp(ServerHttpRequest request) {
        String xff = request.getHeaders().getFirst("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            // X-Forwarded-For: client, proxy1, proxy2 -- 첫 번째가 실제 클라이언트
            return xff.split(",")[0].trim();
        }
        InetSocketAddress remoteAddress = request.getRemoteAddress();
        if (remoteAddress != null) {
            InetAddress address = remoteAddress.getAddress();
            return address != null ? address.getHostAddress() : remoteAddress.getHostString();
        }
        return "unknown";
    }

    private Long parseUserId(String userIdHeader) {
        if (userIdHeader == null || userIdHeader.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(userIdHeader);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String resolveServiceId(ServerWebExchange exchange) {
        Route route = exchange.getAttribute(ServerWebExchangeUtils.GATEWAY_ROUTE_ATTR);
        if (route != null) {
            return route.getId();
        }
        return "unknown";
    }
}
