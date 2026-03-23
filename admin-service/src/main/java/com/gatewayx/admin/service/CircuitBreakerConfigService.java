package com.gatewayx.admin.service;

import com.gatewayx.admin.dto.CircuitBreakerConfigResponse;
import com.gatewayx.admin.dto.CircuitBreakerUpdateRequest;
import com.gatewayx.admin.entity.CircuitBreakerConfigEntity;
import com.gatewayx.admin.repository.CircuitBreakerConfigRepository;
import com.gatewayx.common.exception.BusinessException;
import com.gatewayx.common.exception.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Circuit Breaker 설정 관리 서비스.
 */
@Service
@Transactional(readOnly = true)
public class CircuitBreakerConfigService {

    private static final Logger log = LoggerFactory.getLogger(CircuitBreakerConfigService.class);

    private final CircuitBreakerConfigRepository circuitBreakerConfigRepository;

    public CircuitBreakerConfigService(CircuitBreakerConfigRepository circuitBreakerConfigRepository) {
        this.circuitBreakerConfigRepository = circuitBreakerConfigRepository;
    }

    /**
     * 전체 CB 설정 목록 조회.
     */
    public List<CircuitBreakerConfigResponse> findAll() {
        return circuitBreakerConfigRepository.findAll().stream()
                .map(CircuitBreakerConfigResponse::from)
                .toList();
    }

    /**
     * CB 설정 변경 (부분 업데이트 -- null 필드는 기존 값 유지).
     */
    @Transactional
    public CircuitBreakerConfigResponse update(String name, CircuitBreakerUpdateRequest request) {
        CircuitBreakerConfigEntity entity = circuitBreakerConfigRepository.findByName(name)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND,
                        "Circuit breaker config not found: " + name));

        if (request.failureRateThreshold() != null || request.slowCallRateThreshold() != null) {
            entity.updateThresholds(
                    request.failureRateThreshold() != null
                            ? request.failureRateThreshold() : entity.getFailureRateThreshold(),
                    request.slowCallRateThreshold() != null
                            ? request.slowCallRateThreshold() : entity.getSlowCallRateThreshold()
            );
        }

        if (request.slowCallDurationMs() != null || request.waitDurationInOpenMs() != null) {
            entity.updateTimings(
                    request.slowCallDurationMs() != null
                            ? request.slowCallDurationMs() : entity.getSlowCallDurationMs(),
                    request.waitDurationInOpenMs() != null
                            ? request.waitDurationInOpenMs() : entity.getWaitDurationInOpenMs()
            );
        }

        if (request.slidingWindowSize() != null || request.minimumNumberOfCalls() != null
                || request.permittedCallsInHalfOpen() != null) {
            entity.updateWindowConfig(
                    request.slidingWindowSize() != null
                            ? request.slidingWindowSize() : entity.getSlidingWindowSize(),
                    request.minimumNumberOfCalls() != null
                            ? request.minimumNumberOfCalls() : entity.getMinimumNumberOfCalls(),
                    request.permittedCallsInHalfOpen() != null
                            ? request.permittedCallsInHalfOpen() : entity.getPermittedCallsInHalfOpen()
            );
        }

        if (request.enabled() != null) {
            if (request.enabled()) {
                entity.enable();
            } else {
                entity.disable();
            }
        }

        CircuitBreakerConfigEntity saved = circuitBreakerConfigRepository.save(entity);
        log.info("Updated circuit breaker config: name={}", saved.getName());
        return CircuitBreakerConfigResponse.from(saved);
    }

    /**
     * CB 강제 리셋 -- DB 설정은 유지하고 "리셋 요청 수신" 확인만 반환.
     * 실제 Resilience4j CB 인스턴스 리셋은 Gateway 측에서 수행.
     */
    public CircuitBreakerConfigResponse findByName(String name) {
        CircuitBreakerConfigEntity entity = circuitBreakerConfigRepository.findByName(name)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND,
                        "Circuit breaker config not found: " + name));
        return CircuitBreakerConfigResponse.from(entity);
    }
}
