package com.gatewayx.user.service;

import com.gatewayx.common.exception.BusinessException;
import com.gatewayx.common.exception.ErrorCode;
import com.gatewayx.user.dto.ApiKeyRequest;
import com.gatewayx.user.dto.ApiKeyResponse;
import com.gatewayx.user.entity.ApiKey;
import com.gatewayx.user.entity.AppUser;
import com.gatewayx.user.entity.RateLimitTier;
import com.gatewayx.user.repository.ApiKeyRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

@Service
@Transactional
public class ApiKeyService {

    private final ApiKeyRepository apiKeyRepository;
    private final UserService userService;

    public ApiKeyService(ApiKeyRepository apiKeyRepository, UserService userService) {
        this.apiKeyRepository = apiKeyRepository;
        this.userService = userService;
    }

    public ApiKeyResponse create(Long userId, ApiKeyRequest request) {
        AppUser user = userService.findById(userId);

        String rawKey = "gx_" + UUID.randomUUID().toString().replace("-", "");
        String keyPrefix = rawKey.substring(0, 10);
        String keyHash = sha256(rawKey);

        RateLimitTier tier = (request.rateLimitTier() != null)
                ? RateLimitTier.valueOf(request.rateLimitTier())
                : RateLimitTier.STANDARD;

        ApiKey entity = ApiKey.create(user, request.name(), request.description(),
                keyHash, keyPrefix, tier, null);
        apiKeyRepository.save(entity);

        return ApiKeyResponse.withRawKey(entity, rawKey);
    }

    @Transactional(readOnly = true)
    public List<ApiKeyResponse> findAll(Long userId) {
        return apiKeyRepository.findAllByUserId(userId).stream()
                .map(ApiKeyResponse::from)
                .toList();
    }

    public void revoke(Long userId, Long keyId) {
        ApiKey key = apiKeyRepository.findById(keyId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "API key not found"));
        verifyOwnership(userId, key);
        key.disable();
    }

    public void delete(Long userId, Long keyId) {
        ApiKey key = apiKeyRepository.findById(keyId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "API key not found"));
        verifyOwnership(userId, key);
        apiKeyRepository.delete(key);
    }

    private void verifyOwnership(Long userId, ApiKey key) {
        if (!key.getUserId().equals(userId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN, "API key does not belong to the requesting user");
        }
    }

    private String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException("SHA-256 algorithm not available", e);
        }
    }
}
