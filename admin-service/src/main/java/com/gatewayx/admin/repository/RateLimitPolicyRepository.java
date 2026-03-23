package com.gatewayx.admin.repository;

import com.gatewayx.admin.entity.RateLimitPolicyEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * RateLimitPolicyEntity 리포지토리.
 *
 * 인덱스 활용:
 *   - findByTier        : idx_rate_limit_policy_tier → Gateway RateLimitFilter 핵심 경로
 *   - findAllByEnabledTrue: idx_rate_limit_policy_tier 불활용 (enabled 단독 인덱스 없음)
 *     → 전체 행 수가 적어(tier 종류 제한) Full Scan 비용 무시 가능.
 *   - name UNIQUE 인덱스(자동): findByName() 필요 시 추가 가능.
 *
 * RateLimitPolicyEntity는 연관 엔티티 없음 → N+1 위험 없음.
 */
public interface RateLimitPolicyRepository extends JpaRepository<RateLimitPolicyEntity, Long> {

    /**
     * tier로 RateLimitPolicy 단건 조회.
     * idx_rate_limit_policy_tier → Gateway RateLimitFilter에서 tier 기반 정책 로딩.
     * tier당 정책 1건 설계이나 Optional 반환으로 유연성 확보.
     */
    Optional<RateLimitPolicyEntity> findByTier(String tier);

    /**
     * 활성화된 모든 RateLimitPolicy 목록 조회 (Admin 관리 화면).
     * 정책 수 소규모(FREE/STANDARD/PREMIUM/CUSTOM) → Seq Scan 허용.
     */
    List<RateLimitPolicyEntity> findAllByEnabledTrue();
}
