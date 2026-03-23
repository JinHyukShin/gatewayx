package com.gatewayx.user.repository;

import com.gatewayx.user.entity.ApiKey;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/**
 * ApiKey 리포지토리.
 *
 * 인덱스 활용:
 *   - findByKeyHash             : idx_api_key_key_hash (UNIQUE) → Gateway 인증 최빈 경로
 *   - findAllByUserId           : idx_api_key_user_id → 사용자 키 목록
 *   - findAllByUserIdAndEnabled : idx_api_key_user_id + enabled 필터링
 *
 * findAllByUserId: @ManyToOne LAZY이므로 AppUser 조인 불필요.
 *   user.id (FK 컬럼)으로 직접 WHERE 절 생성.
 */
public interface ApiKeyRepository extends JpaRepository<ApiKey, Long> {

    /**
     * SHA-256 key_hash로 ApiKey 단건 조회.
     * idx_api_key_key_hash UNIQUE 인덱스 → Gateway 인증 레이어 핵심 경로.
     */
    Optional<ApiKey> findByKeyHash(String keyHash);

    /**
     * 특정 사용자의 모든 ApiKey 목록 조회.
     * idx_api_key_user_id → Range Scan.
     * JPQL로 user.id 비교하여 AppUser LAZY 프록시 초기화 없이 처리.
     */
    @Query("SELECT k FROM ApiKey k WHERE k.user.id = :userId")
    List<ApiKey> findAllByUserId(@Param("userId") Long userId);

    /**
     * 특정 사용자의 활성화된 ApiKey 목록 조회.
     * idx_api_key_user_id + enabled=true 필터 → Range Scan 후 필터.
     * idx_api_key_enabled_tier 복합 인덱스보다 user_id 선두 인덱스가 선택도 높음.
     */
    @Query("SELECT k FROM ApiKey k WHERE k.user.id = :userId AND k.enabled = true")
    List<ApiKey> findAllByUserIdAndEnabledTrue(@Param("userId") Long userId);
}
