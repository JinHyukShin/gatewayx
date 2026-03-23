package com.gatewayx.admin.entity;

import jakarta.persistence.*;

/**
 * rate_limit_policy 테이블 매핑 엔티티.
 *
 * 인덱스 전략 (DDL 기반):
 *   - name UNIQUE 인덱스 (자동) → Admin 단건 조회
 *   - idx_rate_limit_policy_tier : tier → Gateway RateLimitFilter 경로 findByTier()
 *
 * Token Bucket 파라미터:
 *   - replenishRate  : 초당 토큰 충전 수 (> 0 보장)
 *   - burstCapacity  : 버킷 최대 용량 (> 0 보장)
 *   - requestedTokens: 요청당 소모 토큰 (default 1)
 */
@Entity
@Table(
        name = "rate_limit_policy",
        uniqueConstraints = @UniqueConstraint(name = "uq_rate_limit_policy_name", columnNames = "name"),
        indexes = @Index(name = "idx_rate_limit_policy_tier", columnList = "tier")
)
public class RateLimitPolicyEntity extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(length = 500)
    private String description;

    /** FREE | STANDARD | PREMIUM | CUSTOM */
    @Column(nullable = false, length = 20)
    private String tier;

    /** 초당 토큰 충전 수 (Token Bucket). DDL CHECK: > 0 */
    @Column(name = "replenish_rate", nullable = false)
    private int replenishRate;

    /** 버킷 최대 용량. DDL CHECK: > 0 */
    @Column(name = "burst_capacity", nullable = false)
    private int burstCapacity;

    /** 요청당 소모 토큰. DDL CHECK: > 0, DEFAULT 1 */
    @Column(name = "requested_tokens", nullable = false)
    private int requestedTokens = 1;

    @Column(nullable = false)
    private boolean enabled = true;

    protected RateLimitPolicyEntity() {
        // JPA 전용
    }

    private RateLimitPolicyEntity(String name, String description, String tier,
                                  int replenishRate, int burstCapacity,
                                  int requestedTokens, boolean enabled) {
        this.name            = name;
        this.description     = description;
        this.tier            = tier;
        this.replenishRate   = replenishRate;
        this.burstCapacity   = burstCapacity;
        this.requestedTokens = requestedTokens;
        this.enabled         = enabled;
    }

    public static RateLimitPolicyEntity create(String name, String description, String tier,
                                               int replenishRate, int burstCapacity,
                                               int requestedTokens) {
        return new RateLimitPolicyEntity(name, description, tier,
                replenishRate, burstCapacity, requestedTokens, true);
    }

    // -------------------------------------------------------------------------
    // 상태 변경 메서드
    // -------------------------------------------------------------------------

    public void updatePolicy(int replenishRate, int burstCapacity, int requestedTokens) {
        this.replenishRate   = replenishRate;
        this.burstCapacity   = burstCapacity;
        this.requestedTokens = requestedTokens;
    }

    public void disable() {
        this.enabled = false;
    }

    public void enable() {
        this.enabled = true;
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

    public String getName() {
        return name;
    }

    public String getDescription() {
        return description;
    }

    public String getTier() {
        return tier;
    }

    public int getReplenishRate() {
        return replenishRate;
    }

    public int getBurstCapacity() {
        return burstCapacity;
    }

    public int getRequestedTokens() {
        return requestedTokens;
    }

    public boolean isEnabled() {
        return enabled;
    }
}
