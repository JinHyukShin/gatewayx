package com.gatewayx.user.entity;

import jakarta.persistence.*;

/**
 * app_user 테이블 매핑 엔티티.
 *
 * 인덱스 전략 (DDL 기반):
 *   - idx_app_user_email : email UNIQUE 인덱스 → findByEmail() 단건 조회
 *   - role + enabled 복합 인덱스는 DDL에 없으므로 별도 미선언
 *
 * setter 미사용: 정적 팩토리 메서드(create) 및 개별 update 메서드 제공.
 */
@Entity
@Table(
        name = "app_user",
        uniqueConstraints = @UniqueConstraint(name = "uq_app_user_email", columnNames = "email")
)
public class AppUser extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 255)
    private String email;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Column(nullable = false, length = 100)
    private String name;

    /** USER | ADMIN */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserRole role = UserRole.USER;

    @Column(nullable = false)
    private boolean enabled = true;

    protected AppUser() {
        // JPA 전용
    }

    private AppUser(String email, String passwordHash, String name, UserRole role, boolean enabled) {
        this.email        = email;
        this.passwordHash = passwordHash;
        this.name         = name;
        this.role         = role;
        this.enabled      = enabled;
    }

    /** 신규 USER 역할 사용자 생성 팩토리 */
    public static AppUser create(String email, String passwordHash, String name) {
        return new AppUser(email, passwordHash, name, UserRole.USER, true);
    }

    /** 역할까지 명시하는 생성 팩토리 (관리자 계정 등) */
    public static AppUser createWithRole(String email, String passwordHash, String name, UserRole role) {
        return new AppUser(email, passwordHash, name, role, true);
    }

    // -------------------------------------------------------------------------
    // 상태 변경 메서드 (setter 대체)
    // -------------------------------------------------------------------------

    public void changePassword(String newPasswordHash) {
        this.passwordHash = newPasswordHash;
    }

    public void changeName(String newName) {
        this.name = newName;
    }

    public void changeRole(UserRole newRole) {
        this.role = newRole;
    }

    public void disable() {
        this.enabled = false;
    }

    public void enable() {
        this.enabled = true;
    }

    // -------------------------------------------------------------------------
    // Getters
    // -------------------------------------------------------------------------

    public Long getId() {
        return id;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getName() {
        return name;
    }

    public UserRole getRole() {
        return role;
    }

    public boolean isEnabled() {
        return enabled;
    }
}
