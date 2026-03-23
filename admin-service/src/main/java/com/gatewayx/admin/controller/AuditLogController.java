package com.gatewayx.admin.controller;

import com.gatewayx.admin.dto.AuditLogRequest;
import com.gatewayx.admin.dto.AuditLogResponse;
import com.gatewayx.admin.dto.AuditLogSearchRequest;
import com.gatewayx.admin.service.AuditLogService;
import com.gatewayx.common.dto.ApiResponse;
import com.gatewayx.common.dto.PageResponse;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.io.PrintWriter;
import java.time.Instant;
import java.util.List;

/**
 * 감사 로그 관리 API.
 *
 * POST /api/v1/admin/audit-logs        -- 감사 로그 저장 (Gateway AuditFilter 호출)
 * GET  /api/v1/admin/audit-logs        -- 조회 (페이징 + 동적 필터)
 * GET  /api/v1/admin/audit-logs/export -- CSV 내보내기
 */
@RestController
@RequestMapping("/api/v1/admin/audit-logs")
public class AuditLogController {

    private final AuditLogService auditLogService;

    public AuditLogController(AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
    }

    /**
     * 감사 로그 저장 -- Gateway AuditFilter에서 fire-and-forget으로 호출.
     */
    @PostMapping
    public ResponseEntity<ApiResponse<AuditLogResponse>> save(
            @Valid @RequestBody AuditLogRequest request) {
        AuditLogResponse saved = auditLogService.save(request);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success(saved));
    }

    /**
     * 감사 로그 조회 -- 페이징 + 동적 필터.
     *
     * Query Params:
     *   - startDate, endDate: ISO-8601 (예: 2026-03-01T00:00:00Z)
     *   - method: GET | POST | PUT | DELETE | PATCH
     *   - path: 엔드포인트 경로 prefix (예: /api/v1/orders)
     *   - statusCode: HTTP 상태 코드 (예: 200, 500)
     *   - userId: 사용자 ID
     *   - page, size, sort: Spring Pageable 표준
     */
    @GetMapping
    public ResponseEntity<ApiResponse<PageResponse<AuditLogResponse>>> search(
            @RequestParam(required = false) Instant startDate,
            @RequestParam(required = false) Instant endDate,
            @RequestParam(required = false) String method,
            @RequestParam(required = false) String path,
            @RequestParam(required = false) Integer statusCode,
            @RequestParam(required = false) Long userId,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {

        AuditLogSearchRequest searchRequest = new AuditLogSearchRequest(
                startDate, endDate, method, path, statusCode, userId);

        Page<AuditLogResponse> page = auditLogService.search(searchRequest, pageable);
        PageResponse<AuditLogResponse> pageResponse = new PageResponse<>(
                page.getContent(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages()
        );

        return ResponseEntity.ok(ApiResponse.success(pageResponse));
    }

    /**
     * 감사 로그 CSV 내보내기.
     * 동일한 필터 조건을 사용하되 페이징 없이 전체 결과를 CSV로 내보낸다.
     */
    @GetMapping("/export")
    public void export(
            @RequestParam(required = false) Instant startDate,
            @RequestParam(required = false) Instant endDate,
            @RequestParam(required = false) String method,
            @RequestParam(required = false) String path,
            @RequestParam(required = false) Integer statusCode,
            @RequestParam(required = false) Long userId,
            HttpServletResponse response) throws IOException {

        AuditLogSearchRequest searchRequest = new AuditLogSearchRequest(
                startDate, endDate, method, path, statusCode, userId);

        List<AuditLogResponse> logs = auditLogService.searchAll(searchRequest);

        response.setContentType("text/csv");
        response.setHeader("Content-Disposition", "attachment; filename=audit-logs.csv");
        response.setCharacterEncoding("UTF-8");

        try (PrintWriter writer = response.getWriter()) {
            // CSV Header
            writer.println("id,requestId,clientIp,method,path,queryParams,statusCode,"
                    + "responseTimeMs,userId,apiKeyId,serviceId,userAgent,errorMessage,createdAt");

            for (AuditLogResponse log : logs) {
                writer.printf("%d,%s,%s,%s,%s,%s,%d,%d,%s,%s,%s,%s,%s,%s%n",
                        log.id(),
                        escapeCsv(log.requestId()),
                        escapeCsv(log.clientIp()),
                        log.method(),
                        escapeCsv(log.path()),
                        escapeCsv(log.queryParams()),
                        log.statusCode(),
                        log.responseTimeMs(),
                        log.userId() != null ? log.userId() : "",
                        log.apiKeyId() != null ? log.apiKeyId() : "",
                        escapeCsv(log.serviceId()),
                        escapeCsv(log.userAgent()),
                        escapeCsv(log.errorMessage()),
                        log.createdAt()
                );
            }
        }
    }

    private String escapeCsv(String value) {
        if (value == null) {
            return "";
        }
        if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }
}
