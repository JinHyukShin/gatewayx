package com.gatewayx.admin.repository;

import com.gatewayx.admin.entity.RouteDefinitionEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

/**
 * RouteDefinitionEntity 리포지토리.
 *
 * N+1 방지 전략:
 *   predicates, filters는 @OneToMany LAZY 선언.
 *   아래 두 가지 상황에서 N+1 발생 가능:
 *     1) findAllByEnabledTrue() 후 predicates/filters 접근
 *        → findAllByEnabledTrueWithGraph() 사용
 *     2) findByRouteId() 후 predicates/filters 접근
 *        → findByRouteIdWithGraph() 사용
 *
 * @EntityGraph: LEFT JOIN FETCH를 단일 쿼리로 처리.
 *   attributePaths에 "predicates", "filters" 모두 지정
 *   → 카테시안 곱 주의: predicates x filters 수만큼 행 증가.
 *     Hibernate distinct projection으로 중복 제거 자동 처리.
 *
 * 인덱스 활용:
 *   - findAllByEnabledTrue     : idx_route_definition_enabled
 *   - findByRouteId            : idx_route_definition_route_id (UNIQUE)
 */
public interface RouteDefinitionRepository extends JpaRepository<RouteDefinitionEntity, Long> {

    /**
     * 활성화된 라우트 목록 조회 (predicates/filters 미포함).
     * predicates/filters 접근 시 N+1 발생 → findAllByEnabledTrueWithGraph() 사용 권장.
     */
    List<RouteDefinitionEntity> findAllByEnabledTrue();

    /**
     * 활성화된 라우트 목록 + predicates + filters 단일 쿼리 조회.
     * @EntityGraph: LEFT JOIN FETCH predicates, filters.
     * 기동/캐시 갱신 시 모든 라우트 로딩 경로에서 사용.
     */
    @EntityGraph(attributePaths = {"predicates", "filters"})
    List<RouteDefinitionEntity> findAllWithGraphByEnabledTrue();

    /**
     * routeId로 단건 조회 (predicates/filters 미포함).
     * idx_route_definition_route_id UNIQUE → Index Scan.
     */
    Optional<RouteDefinitionEntity> findByRouteId(String routeId);

    /**
     * routeId로 단건 조회 + predicates + filters 단일 쿼리.
     * @EntityGraph: Gateway 캐시 미스 시 라우트 전체 구조 로딩.
     */
    @EntityGraph(attributePaths = {"predicates", "filters"})
    Optional<RouteDefinitionEntity> findWithGraphByRouteId(String routeId);
}
