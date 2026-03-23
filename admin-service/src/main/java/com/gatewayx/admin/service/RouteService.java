package com.gatewayx.admin.service;

import com.gatewayx.admin.dto.RouteCreateRequest;
import com.gatewayx.admin.dto.RouteResponse;
import com.gatewayx.admin.dto.RouteUpdateRequest;
import com.gatewayx.admin.entity.RouteDefinitionEntity;
import com.gatewayx.admin.entity.RouteFilterEntity;
import com.gatewayx.admin.entity.RoutePredicateEntity;
import com.gatewayx.admin.repository.RouteDefinitionRepository;
import com.gatewayx.common.exception.BusinessException;
import com.gatewayx.common.exception.ErrorCode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * RouteDefinitionEntity CRUD 서비스.
 */
@Service
@Transactional(readOnly = true)
public class RouteService {

    private static final Logger log = LoggerFactory.getLogger(RouteService.class);

    private final RouteDefinitionRepository routeDefinitionRepository;

    public RouteService(RouteDefinitionRepository routeDefinitionRepository) {
        this.routeDefinitionRepository = routeDefinitionRepository;
    }

    public List<RouteResponse> findAll() {
        return routeDefinitionRepository.findAllWithGraphByEnabledTrue().stream()
                .map(RouteResponse::from)
                .toList();
    }

    public RouteResponse findByRouteId(String routeId) {
        RouteDefinitionEntity entity = routeDefinitionRepository.findWithGraphByRouteId(routeId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND,
                        "Route not found: " + routeId));
        return RouteResponse.from(entity);
    }

    @Transactional
    public RouteResponse create(RouteCreateRequest request) {
        routeDefinitionRepository.findByRouteId(request.routeId())
                .ifPresent(existing -> {
                    throw new BusinessException(ErrorCode.DUPLICATE,
                            "Route already exists: " + request.routeId());
                });

        RouteDefinitionEntity entity = RouteDefinitionEntity.create(
                request.routeId(),
                request.uri(),
                request.order(),
                request.description()
        );

        if (!request.enabled()) {
            entity.disable();
        }

        if (request.predicates() != null) {
            for (int i = 0; i < request.predicates().size(); i++) {
                var p = request.predicates().get(i);
                RoutePredicateEntity predicate = RoutePredicateEntity.create(
                        entity, p.name(), p.args(), i);
                entity.addPredicate(predicate);
            }
        }

        if (request.filters() != null) {
            for (int i = 0; i < request.filters().size(); i++) {
                var f = request.filters().get(i);
                RouteFilterEntity filter = RouteFilterEntity.create(
                        entity, f.name(), f.args(), i);
                entity.addFilter(filter);
            }
        }

        RouteDefinitionEntity saved = routeDefinitionRepository.save(entity);
        log.info("Created route: {}", saved.getRouteId());

        return RouteResponse.from(
                routeDefinitionRepository.findWithGraphByRouteId(saved.getRouteId()).orElse(saved));
    }

    @Transactional
    public RouteResponse update(String routeId, RouteUpdateRequest request) {
        RouteDefinitionEntity entity = routeDefinitionRepository.findWithGraphByRouteId(routeId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND,
                        "Route not found: " + routeId));

        if (request.uri() != null) {
            entity.changeUri(request.uri());
        }
        if (request.order() != null) {
            entity.changeOrder(request.order());
        }
        if (request.enabled() != null) {
            if (request.enabled()) {
                entity.enable();
            } else {
                entity.disable();
            }
        }
        if (request.description() != null) {
            entity.updateDescription(request.description());
        }

        if (request.predicates() != null) {
            entity.clearPredicates();
            for (int i = 0; i < request.predicates().size(); i++) {
                var p = request.predicates().get(i);
                RoutePredicateEntity predicate = RoutePredicateEntity.create(
                        entity, p.name(), p.args(), i);
                entity.addPredicate(predicate);
            }
        }

        if (request.filters() != null) {
            entity.clearFilters();
            for (int i = 0; i < request.filters().size(); i++) {
                var f = request.filters().get(i);
                RouteFilterEntity filter = RouteFilterEntity.create(
                        entity, f.name(), f.args(), i);
                entity.addFilter(filter);
            }
        }

        RouteDefinitionEntity saved = routeDefinitionRepository.save(entity);
        log.info("Updated route: {}", saved.getRouteId());

        return RouteResponse.from(
                routeDefinitionRepository.findWithGraphByRouteId(saved.getRouteId()).orElse(saved));
    }

    @Transactional
    public void delete(String routeId) {
        RouteDefinitionEntity entity = routeDefinitionRepository.findByRouteId(routeId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND,
                        "Route not found: " + routeId));
        routeDefinitionRepository.delete(entity);
        log.info("Deleted route: {}", routeId);
    }
}
