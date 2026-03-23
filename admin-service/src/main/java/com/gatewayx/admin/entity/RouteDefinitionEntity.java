package com.gatewayx.admin.entity;

import jakarta.persistence.*;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * route_definition 테이블 매핑 엔티티.
 *
 * 인덱스 전략 (DDL 기반):
 *   - idx_route_definition_route_id : route_id UNIQUE → Gateway 캐시 미스 시 단건 조회
 *   - idx_route_definition_enabled  : enabled → 기동/캐시 갱신 시 활성 라우트 전체 조회
 *
 * N+1 방지 전략:
 *   - predicates, filters: fetch=LAZY (기본)
 *   - RouteDefinitionRepository에 @EntityGraph 메서드 제공
 *     → findAllByEnabledTrue() 단독 호출 시 N+1 발생 위험 존재,
 *        반드시 withPredicatesAndFilters 변형 메서드 사용 권장.
 *
 * orphanRemoval=true: 컬렉션에서 제거된 Predicate/Filter는 자동 DELETE.
 */
@Entity
@Table(
        name = "route_definition",
        uniqueConstraints = @UniqueConstraint(name = "uq_route_definition_route_id", columnNames = "route_id"),
        indexes = {
                @Index(name = "idx_route_definition_route_id", columnList = "route_id"),
                @Index(name = "idx_route_definition_enabled",  columnList = "enabled")
        }
)
public class RouteDefinitionEntity extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 라우트 고유 식별자 (예: user-service-route) */
    @Column(name = "route_id", nullable = false, length = 100)
    private String routeId;

    /** lb://service-name 또는 직접 URL */
    @Column(nullable = false, length = 500)
    private String uri;

    /** 낮을수록 먼저 매칭 */
    @Column(name = "route_order", nullable = false)
    private int routeOrder = 0;

    @Column(nullable = false)
    private boolean enabled = true;

    @Column(length = 500)
    private String description;

    /**
     * LAZY: 라우트 목록 조회 시 predicate를 즉시 로딩하면 IN 쿼리 또는
     * N+1 SELECT 발생. @EntityGraph 메서드로 필요할 때만 EAGER 처리.
     */
    @OneToMany(
            mappedBy = "routeDefinition",
            cascade = CascadeType.ALL,
            orphanRemoval = true,
            fetch = FetchType.LAZY
    )
    @OrderBy("predicateOrder ASC")
    private List<RoutePredicateEntity> predicates = new ArrayList<>();

    /**
     * LAZY: 동일 이유로 필요 시 @EntityGraph로 EAGER 전환.
     */
    @OneToMany(
            mappedBy = "routeDefinition",
            cascade = CascadeType.ALL,
            orphanRemoval = true,
            fetch = FetchType.LAZY
    )
    @OrderBy("filterOrder ASC")
    private List<RouteFilterEntity> filters = new ArrayList<>();

    protected RouteDefinitionEntity() {
        // JPA 전용
    }

    private RouteDefinitionEntity(String routeId, String uri, int routeOrder,
                                  boolean enabled, String description) {
        this.routeId     = routeId;
        this.uri         = uri;
        this.routeOrder  = routeOrder;
        this.enabled     = enabled;
        this.description = description;
    }

    public static RouteDefinitionEntity create(String routeId, String uri,
                                               int routeOrder, String description) {
        return new RouteDefinitionEntity(routeId, uri, routeOrder, true, description);
    }

    // -------------------------------------------------------------------------
    // 컬렉션 관리 메서드 (양방향 연관관계 일관성 유지)
    // -------------------------------------------------------------------------

    public void addPredicate(RoutePredicateEntity predicate) {
        this.predicates.add(predicate);
    }

    public void clearPredicates() {
        this.predicates.clear(); // orphanRemoval=true → 자동 DELETE
    }

    public void addFilter(RouteFilterEntity filter) {
        this.filters.add(filter);
    }

    public void clearFilters() {
        this.filters.clear(); // orphanRemoval=true → 자동 DELETE
    }

    // -------------------------------------------------------------------------
    // 상태 변경 메서드
    // -------------------------------------------------------------------------

    public void changeUri(String newUri) {
        this.uri = newUri;
    }

    public void changeOrder(int newOrder) {
        this.routeOrder = newOrder;
    }

    public void disable() {
        this.enabled = false;
    }

    public void enable() {
        this.enabled = true;
    }

    public void updateDescription(String description) {
        this.description = description;
    }

    // -------------------------------------------------------------------------
    // Getters
    // -------------------------------------------------------------------------

    public Long getId() {
        return id;
    }

    public String getRouteId() {
        return routeId;
    }

    public String getUri() {
        return uri;
    }

    public int getRouteOrder() {
        return routeOrder;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public String getDescription() {
        return description;
    }

    /** 불변 뷰 반환: 외부 직접 조작 방지 */
    public List<RoutePredicateEntity> getPredicates() {
        return Collections.unmodifiableList(predicates);
    }

    /** 불변 뷰 반환: 외부 직접 조작 방지 */
    public List<RouteFilterEntity> getFilters() {
        return Collections.unmodifiableList(filters);
    }
}
