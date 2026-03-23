package com.gatewayx.admin.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.util.List;
import java.util.Map;

/**
 * 라우트 생성 요청 DTO.
 */
public record RouteCreateRequest(
        @NotBlank(message = "routeId is required")
        String routeId,

        @NotBlank(message = "uri is required")
        String uri,

        List<PredicateRequest> predicates,

        List<FilterRequest> filters,

        int order,

        boolean enabled,

        String description
) {
    public record PredicateRequest(
            @NotBlank String name,
            @NotNull Map<String, String> args
    ) {}

    public record FilterRequest(
            @NotBlank String name,
            @NotNull Map<String, String> args
    ) {}
}
