package com.gatewayx.gateway.route;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cloud.gateway.event.RefreshRoutesEvent;
import org.springframework.cloud.gateway.route.RouteDefinition;
import org.springframework.cloud.gateway.route.RouteDefinitionLocator;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * DB(admin-service API) 기반 동적 라우트 정의 로케이터.
 * <p>
 * 30초마다 admin-service /api/v1/admin/routes API에서 라우트 정의를 로드하고,
 * AtomicReference로 캐시한 뒤 RefreshRoutesEvent를 발행하여 Gateway 라우트를 갱신한다.
 */
@Component
public class DatabaseRouteDefinitionLocator implements RouteDefinitionLocator {

    private static final Logger log = LoggerFactory.getLogger(DatabaseRouteDefinitionLocator.class);

    private final WebClient webClient;
    private final ApplicationEventPublisher eventPublisher;
    private final AtomicReference<List<RouteDefinition>> cachedRoutes = new AtomicReference<>(List.of());

    public DatabaseRouteDefinitionLocator(WebClient.Builder webClientBuilder,
                                          ApplicationEventPublisher eventPublisher) {
        this.webClient = webClientBuilder
                .baseUrl("http://ADMIN-SERVICE")
                .build();
        this.eventPublisher = eventPublisher;
    }

    @Override
    public Flux<RouteDefinition> getRouteDefinitions() {
        return Flux.fromIterable(cachedRoutes.get());
    }

    /**
     * 30초마다 admin-service에서 라우트 정의를 새로고침한다.
     */
    @Scheduled(fixedDelay = 30_000, initialDelay = 10_000)
    public void refreshRoutes() {
        try {
            List<RouteDTO> routeDtos = webClient.get()
                    .uri("/api/v1/admin/routes")
                    .retrieve()
                    .bodyToMono(new ParameterizedTypeReference<ApiResponseWrapper<List<RouteDTO>>>() {})
                    .map(ApiResponseWrapper::data)
                    .block(java.time.Duration.ofSeconds(10));

            if (routeDtos == null) {
                log.warn("No route definitions received from admin-service");
                return;
            }

            List<RouteDefinition> routes = routeDtos.stream()
                    .map(this::toRouteDefinition)
                    .toList();

            cachedRoutes.set(routes);
            eventPublisher.publishEvent(new RefreshRoutesEvent(this));
            log.info("Refreshed {} dynamic route(s) from admin-service", routes.size());
        } catch (Exception e) {
            log.warn("Failed to refresh routes from admin-service: {}", e.getMessage());
        }
    }

    /**
     * Admin API에서 즉시 리로드 호출 시 사용.
     */
    public void forceRefresh() {
        refreshRoutes();
    }

    private RouteDefinition toRouteDefinition(RouteDTO dto) {
        RouteDefinition rd = new RouteDefinition();
        rd.setId(dto.routeId());
        rd.setUri(URI.create(dto.uri()));
        rd.setOrder(dto.order());

        if (dto.predicates() != null) {
            rd.setPredicates(dto.predicates().stream()
                    .map(this::toPredicateDefinition)
                    .toList());
        }

        if (dto.filters() != null) {
            rd.setFilters(dto.filters().stream()
                    .map(this::toFilterDefinition)
                    .toList());
        }

        return rd;
    }

    private org.springframework.cloud.gateway.handler.predicate.PredicateDefinition toPredicateDefinition(
            PredicateDTO dto) {
        org.springframework.cloud.gateway.handler.predicate.PredicateDefinition pd =
                new org.springframework.cloud.gateway.handler.predicate.PredicateDefinition();
        pd.setName(dto.name());
        if (dto.args() != null) {
            pd.setArgs(new LinkedHashMap<>(dto.args()));
        }
        return pd;
    }

    private org.springframework.cloud.gateway.filter.FilterDefinition toFilterDefinition(FilterDTO dto) {
        org.springframework.cloud.gateway.filter.FilterDefinition fd =
                new org.springframework.cloud.gateway.filter.FilterDefinition();
        fd.setName(dto.name());
        if (dto.args() != null) {
            fd.setArgs(new LinkedHashMap<>(dto.args()));
        }
        return fd;
    }

    // ---- Internal DTOs for admin-service API response ----

    record ApiResponseWrapper<T>(boolean success, T data) {}

    record RouteDTO(
            Long id,
            String routeId,
            String uri,
            int order,
            boolean enabled,
            String description,
            List<PredicateDTO> predicates,
            List<FilterDTO> filters
    ) {}

    record PredicateDTO(String name, Map<String, String> args) {}

    record FilterDTO(String name, Map<String, String> args) {}
}
