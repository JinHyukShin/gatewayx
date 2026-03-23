package com.gatewayx.admin.service;

import com.gatewayx.admin.dto.AuditLogRequest;
import com.gatewayx.admin.dto.AuditLogResponse;
import com.gatewayx.admin.dto.AuditLogSearchRequest;
import com.gatewayx.admin.entity.ApiAuditLog;
import com.gatewayx.admin.repository.AuditLogRepository;
import jakarta.persistence.criteria.Predicate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;

/**
 * 감사 로그 서비스.
 *
 * save: Gateway AuditFilter에서 fire-and-forget으로 호출 → 비동기 저장.
 * search: JPA Specification 기반 동적 필터 + 페이징 조회.
 */
@Service
@Transactional(readOnly = true)
public class AuditLogService {

    private static final Logger log = LoggerFactory.getLogger(AuditLogService.class);

    private final AuditLogRepository auditLogRepository;

    public AuditLogService(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    /**
     * 감사 로그 저장.
     */
    @Transactional
    public AuditLogResponse save(AuditLogRequest request) {
        ApiAuditLog entity = ApiAuditLog.create(
                request.requestId(),
                request.clientIp(),
                request.method(),
                request.path(),
                request.queryParams(),
                request.statusCode(),
                request.responseTimeMs(),
                request.userId(),
                request.apiKeyId(),
                request.serviceId(),
                request.userAgent(),
                request.errorMessage()
        );

        ApiAuditLog saved = auditLogRepository.save(entity);
        log.debug("Audit log saved: requestId={}, path={}", saved.getRequestId(), saved.getPath());
        return AuditLogResponse.from(saved);
    }

    /**
     * 동적 필터 기반 감사 로그 검색.
     * null 필드는 조건에서 제외된다 (동적 쿼리).
     *
     * 인덱스 활용:
     *   - startDate/endDate → idx_audit_log_created_at (파티션 프루닝)
     *   - userId → idx_audit_log_user_id
     *   - path → idx_audit_log_path (LIKE prefix 검색 시 인덱스 활용)
     *   - statusCode + created_at → idx_audit_log_status_created_at
     */
    public Page<AuditLogResponse> search(AuditLogSearchRequest searchRequest, Pageable pageable) {
        Specification<ApiAuditLog> spec = buildSpecification(searchRequest);
        return auditLogRepository.findAll(spec, pageable)
                .map(AuditLogResponse::from);
    }

    /**
     * 전체 검색 결과 (CSV 내보내기용 -- 페이징 없음).
     */
    public List<AuditLogResponse> searchAll(AuditLogSearchRequest searchRequest) {
        Specification<ApiAuditLog> spec = buildSpecification(searchRequest);
        return auditLogRepository.findAll(spec).stream()
                .map(AuditLogResponse::from)
                .toList();
    }

    private Specification<ApiAuditLog> buildSpecification(AuditLogSearchRequest req) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();

            if (req.startDate() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), req.startDate()));
            }
            if (req.endDate() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), req.endDate()));
            }
            if (req.method() != null && !req.method().isBlank()) {
                predicates.add(cb.equal(root.get("method"), req.method().toUpperCase()));
            }
            if (req.path() != null && !req.path().isBlank()) {
                predicates.add(cb.like(root.get("path"), req.path() + "%"));
            }
            if (req.statusCode() != null) {
                predicates.add(cb.equal(root.get("statusCode"), req.statusCode()));
            }
            if (req.userId() != null) {
                predicates.add(cb.equal(root.get("userId"), req.userId()));
            }

            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}
