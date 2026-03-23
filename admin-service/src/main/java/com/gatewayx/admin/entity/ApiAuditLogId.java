package com.gatewayx.admin.entity;

import java.io.Serializable;
import java.time.Instant;
import java.util.Objects;

/**
 * api_audit_log 복합 키: (id, created_at).
 * PostgreSQL 파티셔닝 제약으로 PK에 파티션 키(created_at) 포함 필수.
 */
public class ApiAuditLogId implements Serializable {

    private Long id;
    private Instant createdAt;

    public ApiAuditLogId() {
    }

    public ApiAuditLogId(Long id, Instant createdAt) {
        this.id = id;
        this.createdAt = createdAt;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        ApiAuditLogId that = (ApiAuditLogId) o;
        return Objects.equals(id, that.id) && Objects.equals(createdAt, that.createdAt);
    }

    @Override
    public int hashCode() {
        return Objects.hash(id, createdAt);
    }
}
