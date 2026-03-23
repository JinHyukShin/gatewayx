package com.gatewayx.admin.entity;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * api_audit_log 테이블 매핑 엔티티.
 *
 * DDL: V3__create_audit_log.sql (월별 파티셔닝)
 * PRIMARY KEY (id, created_at) -- 파티션 키 포함 필수.
 *
 * 인덱스 전략:
 *   - idx_audit_log_created_at       : 시간 범위 조회 + 파티션 프루닝
 *   - idx_audit_log_request_id       : 분산 추적 단건 조회
 *   - idx_audit_log_user_id          : 사용자별 요청 이력
 *   - idx_audit_log_path             : 엔드포인트별 트래픽 분석
 *   - idx_audit_log_status_created_at: 에러 분석 복합 인덱스
 *   - idx_audit_log_service_id       : 서비스별 트래픽 분석
 *
 * 연관 엔티티 없음 → N+1 위험 없음.
 * FK 없음 (비동기 고성능 삽입, 파티션간 FK 지원 안 됨).
 */
@Entity
@Table(name = "api_audit_log")
@IdClass(ApiAuditLogId.class)
public class ApiAuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Id
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "request_id", nullable = false, length = 36)
    private String requestId;

    @Column(name = "client_ip", nullable = false, length = 45)
    private String clientIp;

    @Column(nullable = false, length = 10)
    private String method;

    @Column(nullable = false, length = 500)
    private String path;

    @Column(name = "query_params", columnDefinition = "TEXT")
    private String queryParams;

    @Column(name = "status_code", nullable = false)
    private int statusCode;

    @Column(name = "response_time_ms", nullable = false)
    private long responseTimeMs;

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "api_key_id")
    private Long apiKeyId;

    @Column(name = "service_id", length = 100)
    private String serviceId;

    @Column(name = "user_agent", length = 500)
    private String userAgent;

    @Column(name = "error_message", columnDefinition = "TEXT")
    private String errorMessage;

    protected ApiAuditLog() {
        // JPA 전용
    }

    private ApiAuditLog(String requestId, String clientIp, String method, String path,
                         String queryParams, int statusCode, long responseTimeMs,
                         Long userId, Long apiKeyId, String serviceId,
                         String userAgent, String errorMessage) {
        this.requestId     = requestId;
        this.clientIp      = clientIp;
        this.method        = method;
        this.path          = path;
        this.queryParams   = queryParams;
        this.statusCode    = statusCode;
        this.responseTimeMs = responseTimeMs;
        this.userId        = userId;
        this.apiKeyId      = apiKeyId;
        this.serviceId     = serviceId;
        this.userAgent     = userAgent;
        this.errorMessage  = errorMessage;
        this.createdAt     = Instant.now();
    }

    public static ApiAuditLog create(String requestId, String clientIp, String method,
                                      String path, String queryParams, int statusCode,
                                      long responseTimeMs, Long userId, Long apiKeyId,
                                      String serviceId, String userAgent, String errorMessage) {
        return new ApiAuditLog(requestId, clientIp, method, path, queryParams,
                statusCode, responseTimeMs, userId, apiKeyId, serviceId,
                userAgent, errorMessage);
    }

    // -------------------------------------------------------------------------
    // Getters
    // -------------------------------------------------------------------------

    public Long getId() {
        return id;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public String getRequestId() {
        return requestId;
    }

    public String getClientIp() {
        return clientIp;
    }

    public String getMethod() {
        return method;
    }

    public String getPath() {
        return path;
    }

    public String getQueryParams() {
        return queryParams;
    }

    public int getStatusCode() {
        return statusCode;
    }

    public long getResponseTimeMs() {
        return responseTimeMs;
    }

    public Long getUserId() {
        return userId;
    }

    public Long getApiKeyId() {
        return apiKeyId;
    }

    public String getServiceId() {
        return serviceId;
    }

    public String getUserAgent() {
        return userAgent;
    }

    public String getErrorMessage() {
        return errorMessage;
    }
}
