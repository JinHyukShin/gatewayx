package com.gatewayx.user.entity;

import jakarta.persistence.*;

import java.time.Instant;

/**
 * api_key 테이블 매핑 엔티티.
 *
 * 인덱스 전략 (DDL 기반):
 *   - idx_api_key_key_hash      : key_hash UNIQUE → Gateway 인증 시 findByKeyHash() 최빈 경로
 *   - idx_api_key_user_id       : user_id → 사용자 키 목록 조회
 *   - idx_api_key_enabled_tier  : (enabled, rate_limit_tier) → 복합 관리 쿼리
 *
 * last_used_at에 인덱스 미부여: UPDATE 빈도가 매우 높아 쓰기 오버헤드 > 읽기 이점.
 * @ManyToOne fetch=LAZY 필수.
 */
@Entity
@Table(
        name = "api_key",
        uniqueConstraints = @UniqueConstraint(name = "uq_api_key_key_hash", columnNames = "key_hash"),
        indexes = {
                @Index(name = "idx_api_key_key_hash",    columnList = "key_hash"),
                @Index(name = "idx_api_key_user_id",     columnList = "user_id"),
                @Index(name = "idx_api_key_enabled_tier",columnList = "enabled, rate_limit_tier")
        }
)
public class ApiKey extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * LAZY 필수: key_hash 인증 경로에서 AppUser를 즉시 로딩하면
     * Gateway 인증 레이어마다 불필요한 JOIN 쿼리 발생.
     */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private AppUser user;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(length = 500)
    private String description;

    @Column(name = "key_hash", nullable = false, length = 255)
    private String keyHash;

    /** 사용자에게 노출하는 식별 접두사 (예: gx_live_abc123) */
    @Column(name = "key_prefix", nullable = false, length = 20)
    private String keyPrefix;

    /** FREE | STANDARD | PREMIUM */
    @Enumerated(EnumType.STRING)
    @Column(name = "rate_limit_tier", nullable = false, length = 20)
    private RateLimitTier rateLimitTier = RateLimitTier.STANDARD;

    @Column(nullable = false)
    private boolean enabled = true;

    /** NULL 허용: 미사용 상태. 인덱스 미부여(쓰기 오버헤드). */
    @Column(name = "last_used_at")
    private Instant lastUsedAt;

    /** NULL = 무기한 유효 */
    @Column(name = "expires_at")
    private Instant expiresAt;

    protected ApiKey() {
        // JPA 전용
    }

    private ApiKey(AppUser user, String name, String description,
                   String keyHash, String keyPrefix, RateLimitTier rateLimitTier, Instant expiresAt) {
        this.user          = user;
        this.name          = name;
        this.description   = description;
        this.keyHash       = keyHash;
        this.keyPrefix     = keyPrefix;
        this.rateLimitTier = rateLimitTier;
        this.enabled       = true;
        this.expiresAt     = expiresAt;
    }

    public static ApiKey create(AppUser user, String name, String description,
                                String keyHash, String keyPrefix, RateLimitTier rateLimitTier,
                                Instant expiresAt) {
        return new ApiKey(user, name, description, keyHash, keyPrefix, rateLimitTier, expiresAt);
    }

    /** STANDARD 티어, 무기한 키 생성 편의 팩토리 */
    public static ApiKey createStandard(AppUser user, String name, String keyHash, String keyPrefix) {
        return new ApiKey(user, name, null, keyHash, keyPrefix, RateLimitTier.STANDARD, null);
    }

    // -------------------------------------------------------------------------
    // 상태 변경 메서드
    // -------------------------------------------------------------------------

    public void recordUsage() {
        this.lastUsedAt = Instant.now();
    }

    public void disable() {
        this.enabled = false;
    }

    public void enable() {
        this.enabled = true;
    }

    public void changeTier(RateLimitTier newTier) {
        this.rateLimitTier = newTier;
    }

    public void updateDescription(String description) {
        this.description = description;
    }

    // -------------------------------------------------------------------------
    // Getters
    // -------------------------------------------------------------------------

    public Long getId() {
        return id;
    }

    public AppUser getUser() {
        return user;
    }

    public Long getUserId() {
        return user.getId();
    }

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public String getKeyHash() {
        return keyHash;
    }

    public String getKeyPrefix() {
        return keyPrefix;
    }

    public RateLimitTier getRateLimitTier() {
        return rateLimitTier;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public Instant getLastUsedAt() {
        return lastUsedAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public boolean isExpired() {
        return expiresAt != null && Instant.now().isAfter(expiresAt);
    }
}
