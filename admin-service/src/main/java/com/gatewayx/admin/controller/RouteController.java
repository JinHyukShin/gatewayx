package com.gatewayx.admin.controller;

import com.gatewayx.admin.dto.RouteCreateRequest;
import com.gatewayx.admin.dto.RouteResponse;
import com.gatewayx.admin.dto.RouteUpdateRequest;
import com.gatewayx.admin.service.RouteService;
import com.gatewayx.common.dto.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * 라우트 CRUD + 즉시 리로드 관리 API.
 */
@RestController
@RequestMapping("/api/v1/admin/routes")
public class RouteController {

    private final RouteService routeService;

    public RouteController(RouteService routeService) {
        this.routeService = routeService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<RouteResponse>>> getAllRoutes() {
        List<RouteResponse> routes = routeService.findAll();
        return ResponseEntity.ok(ApiResponse.success(routes));
    }

    @GetMapping("/{routeId}")
    public ResponseEntity<ApiResponse<RouteResponse>> getRoute(@PathVariable String routeId) {
        RouteResponse route = routeService.findByRouteId(routeId);
        return ResponseEntity.ok(ApiResponse.success(route));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<RouteResponse>> createRoute(
            @Valid @RequestBody RouteCreateRequest request) {
        RouteResponse created = routeService.create(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(created));
    }

    @PutMapping("/{routeId}")
    public ResponseEntity<ApiResponse<RouteResponse>> updateRoute(
            @PathVariable String routeId,
            @Valid @RequestBody RouteUpdateRequest request) {
        RouteResponse updated = routeService.update(routeId, request);
        return ResponseEntity.ok(ApiResponse.success(updated));
    }

    @DeleteMapping("/{routeId}")
    public ResponseEntity<Void> deleteRoute(@PathVariable String routeId) {
        routeService.delete(routeId);
        return ResponseEntity.noContent().build();
    }

    /**
     * POST /api/v1/admin/routes/reload
     * Gateway의 DatabaseRouteDefinitionLocator에 즉시 리로드를 요청하는 엔드포인트.
     * 실제 리로드는 Gateway가 admin-service API를 다시 호출하는 방식으로 수행된다.
     * 이 엔드포인트는 "리로드 요청 수신 확인" 역할을 한다.
     */
    @PostMapping("/reload")
    public ResponseEntity<ApiResponse<String>> reload() {
        return ResponseEntity.ok(ApiResponse.success(
                "Route reload signal sent. Gateway will refresh routes on next poll or via event."));
    }
}
