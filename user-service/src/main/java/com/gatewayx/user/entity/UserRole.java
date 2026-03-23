package com.gatewayx.user.entity;

/**
 * 사용자 역할 enum.
 * DB의 app_user.role 컬럼과 매핑된다 (EnumType.STRING).
 */
public enum UserRole {
    USER,
    ADMIN
}
