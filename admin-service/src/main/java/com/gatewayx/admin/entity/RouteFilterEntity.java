package com.gatewayx.admin.entity;

import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.util.Map;

/**
 * route_filter 테이블 매핑 엔티티.
 *
 * 조회 패턴: route_definition_id로 일괄 조회(JOIN).
 * → idx_route_filter_route_id 인덱스 활용.
 *
 * args(JSONB): Hibernate 6 @JdbcTypeCode(SqlTypes.JSON) 사용.
 * @ManyToOne fetch=LAZY 필수.
 */
@Entity
@Table(
        name = "route_filter",
        indexes = @Index(name = "idx_route_filter_route_id", columnList = "route_definition_id")
)
public class RouteFilterEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * LAZY 필수: filter 단독 조회 시 route_definition 즉시 로딩 방지.
     */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "route_definition_id", nullable = false)
    private RouteDefinitionEntity routeDefinition;

    /** StripPrefix | AddRequestHeader | RewritePath 등 */
    @Column(nullable = false, length = 50)
    private String name;

    /**
     * JSONB 컬럼: Hibernate 6 네이티브 JSON 타입 매핑.
     */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, columnDefinition = "jsonb")
    private Map<String, String> args;

    @Column(name = "filter_order", nullable = false)
    private int filterOrder = 0;

    protected RouteFilterEntity() {
        // JPA 전용
    }

    private RouteFilterEntity(RouteDefinitionEntity routeDefinition,
                              String name, Map<String, String> args, int filterOrder) {
        this.routeDefinition = routeDefinition;
        this.name            = name;
        this.args            = args;
        this.filterOrder     = filterOrder;
    }

    public static RouteFilterEntity create(RouteDefinitionEntity routeDefinition,
                                           String name, Map<String, String> args,
                                           int filterOrder) {
        return new RouteFilterEntity(routeDefinition, name, args, filterOrder);
    }

    public void updateArgs(Map<String, String> newArgs) {
        this.args = newArgs;
    }

    public void updateOrder(int order) {
        this.filterOrder = order;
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

    public int getFilterOrder() {
        return filterOrder;
    }
}
