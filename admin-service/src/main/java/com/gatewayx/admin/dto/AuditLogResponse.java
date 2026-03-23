package com.gatewayx.admin.dto;

import com.gatewayx.admin.entity.ApiAuditLog;

import java.time.Instant;

/**
 * 감사 로그 조회 응답 DTO.
 */
public record AuditLogResponse(
        Long id,
        String requestId,
        String clientIp,
        String method,
        String path,
        String queryParams,
        int statusCode,
        long responseTimeMs,
        Long userId,
        Long apiKeyId,
        String serviceId,
        String userAgent,
        String errorMessage,
        Instant createdAt
) {
    public static AuditLogResponse from(ApiAuditLog entity) {
        return new AuditLogResponse(
                entity.getId(),
                entity.getRequestId(),
                entity.getClientIp(),
                entity.getMethod(),
                entity.getPath(),
                entity.getQueryParams(),
                entity.getStatusCode(),
                entity.getResponseTimeMs(),
                entity.getUserId(),
                entity.getApiKeyId(),
                entity.getServiceId(),
                entity.getUserAgent(),
                entity.getErrorMessage(),
                entity.getCreatedAt()
        );
    }
}
