package com.gatewayx.admin.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;

/**
 * Circuit Breaker 설정 변경 요청 DTO.
 * 모든 필드 nullable -- null이면 기존 값 유지.
 */
public record CircuitBreakerUpdateRequest(
        @DecimalMin(value = "0.0", message = "failureRateThreshold must be >= 0")
        @DecimalMax(value = "100.0", message = "failureRateThreshold must be <= 100")
        Double failureRateThreshold,

        @DecimalMin(value = "0.0", message = "slowCallRateThreshold must be >= 0")
        @DecimalMax(value = "100.0", message = "slowCallRateThreshold must be <= 100")
        Double slowCallRateThreshold,

        @Min(value = 1, message = "slowCallDurationMs must be > 0")
        Long slowCallDurationMs,

        @Min(value = 1, message = "slidingWindowSize must be > 0")
        Integer slidingWindowSize,

        @Min(value = 1, message = "minimumNumberOfCalls must be > 0")
        Integer minimumNumberOfCalls,

        @Min(value = 1, message = "waitDurationInOpenMs must be > 0")
        Long waitDurationInOpenMs,

        @Min(value = 1, message = "permittedCallsInHalfOpen must be > 0")
        Integer permittedCallsInHalfOpen,

        Boolean enabled
) {
}
