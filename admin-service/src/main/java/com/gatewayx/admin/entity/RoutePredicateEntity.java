package com.gatewayx.admin.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.Map;

/**
 * route_predicate 테이블 매핑 엔티티.
 *
 * 조회 패턴: 항상 route_definition_id로 일괄 조회(JOIN).
 * → idx_route_predicate_route_id 인덱스 활용.
 *
 * args(JSONB): Hibernate 6 @JdbcTypeCode(SqlTypes.JSON) 사용.
 * @ManyToOne fetch=LAZY 필수: RouteDefinitionEntity 로딩 분리.
 */
@Entity
@Table(
        name = "route_predicate",
        indexes = @Index(name = "idx_route_predicate_route_id", columnList = "route_definition_id")
)
public class RoutePredicateEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * LAZY 필수: predicate 단독 조회 시 route_definition 전체 즉시 로딩 방지.
     * RouteDefinitionEntity의 @OneToMany와 함께 사용 시 @EntityGraph로 제어.
     */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "route_definition_id", nullable = false)
    private RouteDefinitionEntity routeDefinition;

    /** Path | Method | Header | Host | Query */
    @Column(nullable = false, length = 50)
    private String name;

    /**
     * JSONB 컬럼: Hibernate 6 네이티브 JSON 타입 매핑.
     * GIN 인덱스는 DDL에 미선언 (조회 빈도 낮음).
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, String> args;

    @Column(name = "predicate_order", nullable = false)
    private int predicateOrder = 0;

    protected RoutePredicateEntity() {
        // JPA 전용
    }

    private RoutePredicateEntity(RouteDefinitionEntity routeDefinition,
                                 String name, Map<String, String> args, int predicateOrder) {
        this.routeDefinition = routeDefinition;
        this.name            = name;
        this.args            = args;
        this.predicateOrder  = predicateOrder;
    }

    public static RoutePredicateEntity create(RouteDefinitionEntity routeDefinition,
                                              String name, Map<String, String> args,
                                              int predicateOrder) {
        return new RoutePredicateEntity(routeDefinition, name, args, predicateOrder);
    }

    public void updateArgs(Map<String, String> newArgs) {
        this.args = newArgs;
    }

    public void updateOrder(int order) {
        this.predicateOrder = order;
    }

    // -------------------------------------------------------------------------
    // Getters
    // -------------------------------------------------------------------------

    public Long getId() {
        return id;
    }

    public RouteDefinitionEntity getRouteDefinition() {
        return routeDefinition;
    }

    public String getName() {
        return name;
    }

    public Map<String, String> getArgs() {
        return args;
    }

    public int getPredicateOrder() {
        return predicateOrder;
    }
}
