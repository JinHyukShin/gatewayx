package com.gatewayx.admin.repository;

import com.gatewayx.admin.entity.CircuitBreakerConfigEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * CircuitBreakerConfigEntity 리포지토리.
 *
 * 인덱스 활용:
 *   - findByName        : name UNIQUE 인덱스(자동) → Resilience4j 동적 설정 로딩 핵심 경로
 *   - findAllByEnabledTrue: enabled 단독 인덱스 없음. 설정 수 소규모 → Seq Scan 허용.
 *
 * CircuitBreakerConfigEntity는 연관 엔티티 없음 → N+1 위험 없음.
 */
public interface CircuitBreakerConfigRepository extends JpaRepository<CircuitBreakerConfigEntity, Long> {

    /**
     * 서비스명(name)으로 CircuitBreakerConfig 단건 조회.
     * name UNIQUE 인덱스 → Index Scan, Resilience4j 동적 설정 로딩 경로.
     */
    Optional<CircuitBreakerConfigEntity> findByName(String name);

    /**
     * 활성화된 모든 CircuitBreakerConfig 목록 조회 (Admin 관리 화면).
     * 서비스 수 소규모 → Seq Scan 허용. 필요 시 enabled 인덱스 DDL 추가 가능.
     */
    List<CircuitBreakerConfigEntity> findAllByEnabledTrue();
}
