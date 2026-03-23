package com.gatewayx.admin.repository;

import com.gatewayx.admin.entity.ApiAuditLog;
import com.gatewayx.admin.entity.ApiAuditLogId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

/**
 * ApiAuditLog 리포지토리.
 *
 * JpaSpecificationExecutor: 동적 필터 (startDate, endDate, method, path, statusCode, userId).
 *
 * 인덱스 활용:
 *   - Specification에서 created_at 범위 조건 → idx_audit_log_created_at + 파티션 프루닝
 *   - user_id 조건 → idx_audit_log_user_id
 *   - path 조건 → idx_audit_log_path
 *   - status_code + created_at 복합 → idx_audit_log_status_created_at
 */
public interface AuditLogRepository extends JpaRepository<ApiAuditLog, ApiAuditLogId>,
        JpaSpecificationExecutor<ApiAuditLog> {
}
