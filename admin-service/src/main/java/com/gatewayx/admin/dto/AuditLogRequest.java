package com.gatewayx.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * Gateway AuditFilter에서 전송하는 감사 로그 생성 요청 DTO.
 */
public record AuditLogRequest(
        @NotBlank String requestId,
        @NotBlank String clientIp,
        @NotBlank String method,
        @NotBlank String path,
        String queryParams,
        @NotNull Integer statusCode,
        @NotNull Long responseTimeMs,
        Long userId,
        Long apiKeyId,
        String serviceId,
        String userAgent,
        String errorMessage
) {
}
