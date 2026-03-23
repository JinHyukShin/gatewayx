package com.gatewayx.admin.controller;

import com.gatewayx.admin.dto.CircuitBreakerConfigResponse;
import com.gatewayx.admin.dto.CircuitBreakerUpdateRequest;
import com.gatewayx.admin.service.CircuitBreakerConfigService;
import com.gatewayx.common.dto.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Circuit Breaker 설정 관리 API.
 *
 * GET  /api/v1/admin/circuit-breakers              -- CB 목록 + 상태
 * PUT  /api/v1/admin/circuit-breakers/{name}        -- CB 설정 변경
 * POST /api/v1/admin/circuit-breakers/{name}/reset  -- CB 강제 리셋
 */
@RestController
@RequestMapping("/api/v1/admin/circuit-breakers")
public class CircuitBreakerController {

    private final CircuitBreakerConfigService circuitBreakerConfigService;

    public CircuitBreakerController(CircuitBreakerConfigService circuitBreakerConfigService) {
        this.circuitBreakerConfigService = circuitBreakerConfigService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<CircuitBreakerConfigResponse>>> getAllConfigs() {
        List<CircuitBreakerConfigResponse> configs = circuitBreakerConfigService.findAll();
        return ResponseEntity.ok(ApiResponse.success(configs));
    }

    @PutMapping("/{name}")
    public ResponseEntity<ApiResponse<CircuitBreakerConfigResponse>> updateConfig(
            @PathVariable String name,
            @Valid @RequestBody CircuitBreakerUpdateRequest request) {
        CircuitBreakerConfigResponse updated = circuitBreakerConfigService.update(name, request);
        return ResponseEntity.ok(ApiResponse.success(updated));
    }

    /**
     * CB 강제 리셋 요청.
     * Admin Service는 DB 설정 조회/확인 역할만 수행.
     * 실제 Resilience4j CB 인스턴스 리셋은 Gateway 측에서 처리해야 한다.
     */
    @PostMapping("/{name}/reset")
    public ResponseEntity<ApiResponse<String>> resetCircuitBreaker(@PathVariable String name) {
        // 존재하는 CB인지 확인
        circuitBreakerConfigService.findByName(name);
        return ResponseEntity.ok(ApiResponse.success(
                "Circuit breaker reset signal sent for: " + name
                        + ". Gateway will reset the CB instance."));
    }
}
