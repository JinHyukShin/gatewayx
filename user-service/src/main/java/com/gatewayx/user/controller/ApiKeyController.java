package com.gatewayx.user.controller;

import com.gatewayx.common.dto.ApiResponse;
import com.gatewayx.user.dto.ApiKeyRequest;
import com.gatewayx.user.dto.ApiKeyResponse;
import com.gatewayx.user.service.ApiKeyService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/api-keys")
public class ApiKeyController {

    private final ApiKeyService apiKeyService;

    public ApiKeyController(ApiKeyService apiKeyService) {
        this.apiKeyService = apiKeyService;
    }

    @PostMapping
    public ResponseEntity<ApiResponse<ApiKeyResponse>> create(
            @RequestHeader("X-User-Id") Long userId,
            @Valid @RequestBody ApiKeyRequest request) {
        ApiKeyResponse response = apiKeyService.create(userId, request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(response));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<ApiKeyResponse>>> list(
            @RequestHeader("X-User-Id") Long userId) {
        List<ApiKeyResponse> keys = apiKeyService.findAll(userId);
        return ResponseEntity.ok(ApiResponse.success(keys));
    }

    @PutMapping("/{id}/revoke")
    public ResponseEntity<ApiResponse<Void>> revoke(
            @RequestHeader("X-User-Id") Long userId,
            @PathVariable Long id) {
        apiKeyService.revoke(userId, id);
        return ResponseEntity.ok(ApiResponse.success());
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(
            @RequestHeader("X-User-Id") Long userId,
            @PathVariable Long id) {
        apiKeyService.delete(userId, id);
        return ResponseEntity.noContent().build();
    }
}
