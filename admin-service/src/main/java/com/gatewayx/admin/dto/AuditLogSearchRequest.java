package com.gatewayx.admin.dto;

import java.time.Instant;

/**
 * 감사 로그 검색 필터 DTO.
 * 모든 필드 nullable -- null이면 해당 조건 무시 (동적 필터).
 */
public record AuditLogSearchRequest(
        Instant startDate,
        Instant endDate,
        String method,
        String path,
        Integer statusCode,
        Long userId
) {
}
