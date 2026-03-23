package com.gatewayx.admin.dto;

import java.util.List;
import java.util.Map;

/**
 * 라우트 수정 요청 DTO.
 */
public record RouteUpdateRequest(
        String uri,

        List<PredicateRequest> predicates,

        List<FilterRequest> filters,

        Integer order,

        Boolean enabled,

        String description
) {
    public record PredicateRequest(
            String name,
            Map<String, String> args
    ) {}

    public record FilterRequest(
            String name,
            Map<String, String> args
    ) {}
}
