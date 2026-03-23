package com.gatewayx.admin.dto;

import com.gatewayx.admin.entity.RouteDefinitionEntity;
import com.gatewayx.admin.entity.RouteFilterEntity;
import com.gatewayx.admin.entity.RoutePredicateEntity;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * 라우트 응답 DTO.
 */
public record RouteResponse(
        Long id,
        String routeId,
        String uri,
        int order,
        boolean enabled,
        String description,
        List<PredicateResponse> predicates,
        List<FilterResponse> filters,
        Instant createdAt,
        Instant updatedAt
) {
    public record PredicateResponse(String name, Map<String, String> args) {}
    public record FilterResponse(String name, Map<String, String> args) {}

    public static RouteResponse from(RouteDefinitionEntity entity) {
        List<PredicateResponse> predicates = entity.getPredicates().stream()
                .map(p -> new PredicateResponse(p.getName(), p.getArgs()))
                .toList();

        List<FilterResponse> filters = entity.getFilters().stream()
                .map(f -> new FilterResponse(f.getName(), f.getArgs()))
                .toList();

        return new RouteResponse(
                entity.getId(),
                entity.getRouteId(),
                entity.getUri(),
                entity.getRouteOrder(),
                entity.isEnabled(),
                entity.getDescription(),
                predicates,
                filters,
                entity.getCreatedAt(),
                entity.getUpdatedAt()
        );
    }
}
