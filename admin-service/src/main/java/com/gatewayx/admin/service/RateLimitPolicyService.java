package com.gatewayx.admin.service;

import com.gatewayx.admin.dto.RateLimitPolicyRequest;
import com.gatewayx.admin.dto.RateLimitPolicyResponse;
import com.gatewayx.admin.entity.RateLimitPolicyEntity;
import com.gatewayx.admin.repository.RateLimitPolicyRepository;
import com.gatewayx.common.exception.BusinessException;
import com.gatewayx.common.exception.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Rate Limit 정책 CRUD 서비스.
 */
@Service
@Transactional(readOnly = true)
public class RateLimitPolicyService {

    private static final Logger log = LoggerFactory.getLogger(RateLimitPolicyService.class);

    private final RateLimitPolicyRepository rateLimitPolicyRepository;

    public RateLimitPolicyService(RateLimitPolicyRepository rateLimitPolicyRepository) {
        this.rateLimitPolicyRepository = rateLimitPolicyRepository;
    }

    /**
     * 전체 정책 목록 조회.
     */
    public List<RateLimitPolicyResponse> findAll() {
        return rateLimitPolicyRepository.findAll().stream()
                .map(RateLimitPolicyResponse::from)
                .toList();
    }

    /**
     * 정책 생성.
     */
    @Transactional
    public RateLimitPolicyResponse create(RateLimitPolicyRequest request) {
        rateLimitPolicyRepository.findByTier(request.tier())
                .ifPresent(existing -> {
                    throw new BusinessException(ErrorCode.DUPLICATE,
                            "Rate limit policy already exists for tier: " + request.tier());
                });

        RateLimitPolicyEntity entity = RateLimitPolicyEntity.create(
                request.name(),
                request.description(),
                request.tier(),
                request.replenishRate(),
                request.burstCapacity(),
                request.requestedTokens()
        );

        if (!request.enabled()) {
            entity.disable();
        }

        RateLimitPolicyEntity saved = rateLimitPolicyRepository.save(entity);
        log.info("Created rate limit policy: name={}, tier={}", saved.getName(), saved.getTier());
        return RateLimitPolicyResponse.from(saved);
    }

    /**
     * 정책 수정.
     */
    @Transactional
    public RateLimitPolicyResponse update(Long id, RateLimitPolicyRequest request) {
        RateLimitPolicyEntity entity = rateLimitPolicyRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND,
                        "Rate limit policy not found: id=" + id));

        entity.updatePolicy(request.replenishRate(), request.burstCapacity(), request.requestedTokens());
        entity.updateDescription(request.description());

        if (request.enabled()) {
            entity.enable();
        } else {
            entity.disable();
        }

        RateLimitPolicyEntity saved = rateLimitPolicyRepository.save(entity);
        log.info("Updated rate limit policy: id={}, name={}", saved.getId(), saved.getName());
        return RateLimitPolicyResponse.from(saved);
    }

    /**
     * 정책 삭제.
     */
    @Transactional
    public void delete(Long id) {
        RateLimitPolicyEntity entity = rateLimitPolicyRepository.findById(id)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND,
                        "Rate limit policy not found: id=" + id));
        rateLimitPolicyRepository.delete(entity);
        log.info("Deleted rate limit policy: id={}, name={}", id, entity.getName());
    }
}
