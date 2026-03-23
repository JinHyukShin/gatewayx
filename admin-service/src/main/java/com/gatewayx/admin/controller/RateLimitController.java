package com.gatewayx.admin.controller;

import com.gatewayx.admin.dto.RateLimitPolicyRequest;
import com.gatewayx.admin.dto.RateLimitPolicyResponse;
import com.gatewayx.admin.service.RateLimitPolicyService;
import com.gatewayx.common.dto.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Rate Limit 정책 관리 API.
 *
 * GET    /api/v1/admin/rate-limits      -- 정책 목록
 * POST   /api/v1/admin/rate-limits      -- 정책 생성
 * PUT    /api/v1/admin/rate-limits/{id} -- 정책 수정
 * DELETE /api/v1/admin/rate-limits/{id} -- 정책 삭제
 */
@RestController
@RequestMapping("/api/v1/admin/rate-limits")
public class RateLimitController {

    private final RateLimitPolicyService rateLimitPolicyService;

    public RateLimitController(RateLimitPolicyService rateLimitPolicyService) {
        this.rateLimitPolicyService = rateLimitPolicyService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<RateLimitPolicyResponse>>> getAllPolicies() {
        List<RateLimitPolicyResponse> policies = rateLimitPolicyService.findAll();
        return ResponseEntity.ok(ApiResponse.success(policies));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<RateLimitPolicyResponse>> createPolicy(
            @Valid @RequestBody RateLimitPolicyRequest request) {
        RateLimitPolicyResponse created = rateLimitPolicyService.create(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(created));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<RateLimitPolicyResponse>> updatePolicy(
            @PathVariable Long id,
            @Valid @RequestBody RateLimitPolicyRequest request) {
        RateLimitPolicyResponse updated = rateLimitPolicyService.update(id, request);
        return ResponseEntity.ok(ApiResponse.success(updated));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deletePolicy(@PathVariable Long id) {
        rateLimitPolicyService.delete(id);
        return ResponseEntity.noContent().build();
    }
}
