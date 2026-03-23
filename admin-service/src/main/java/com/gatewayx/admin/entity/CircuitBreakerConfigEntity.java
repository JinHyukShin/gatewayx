package com.gatewayx.admin.entity;

import jakarta.persistence.*;

/**
 * circuit_breaker_config 테이블 매핑 엔티티.
 *
 * 인덱스 전략 (DDL 기반):
 *   - name UNIQUE 인덱스 (자동) → Resilience4j 동적 설정 로딩 findByName()
 *   - 별도 인덱스 불필요 (name UNIQUE가 모든 조회 패턴 커버)
 *
 * Resilience4j 파라미터 매핑:
 *   - failureRateThreshold    : CLOSED→OPEN 전환 실패율 임계값 (%)
 *   - slowCallRateThreshold   : 느린 호출 비율 임계값 (%)
 *   - slowCallDurationMs      : 느린 호출 기준 시간 (ms)
 *   - slidingWindowSize       : 슬라이딩 윈도우 크기 (호출 수)
 *   - minimumNumberOfCalls    : 최소 호출 수 (통계 유효성)
 *   - waitDurationInOpenMs    : OPEN 상태 유지 후 HALF_OPEN 전환 대기 (ms)
 *   - permittedCallsInHalfOpen: HALF_OPEN 상태에서 허용 호출 수
 */
@Entity
@Table(
        name = "circuit_breaker_config",
        uniqueConstraints = @UniqueConstraint(name = "uq_circuit_breaker_config_name", columnNames = "name")
)
public class CircuitBreakerConfigEntity extends BaseEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 서비스명 기반 식별자 (예: user-service) */
    @Column(nullable = false, length = 100)
    private String name;

    /** CLOSED→OPEN 전환 실패율 임계값 (%). DDL CHECK: 0~100 */
    @Column(name = "failure_rate_threshold", nullable = false)
    private double failureRateThreshold = 50.0;

    /** 느린 호출 비율 임계값 (%). DDL CHECK: 0~100 */
    @Column(name = "slow_call_rate_threshold", nullable = false)
    private double slowCallRateThreshold = 80.0;

    /** 느린 호출 기준 시간 (ms) */
    @Column(name = "slow_call_duration_ms", nullable = false)
    private long slowCallDurationMs = 3000L;

    /** 슬라이딩 윈도우 크기. DDL CHECK: > 0 */
    @Column(name = "sliding_window_size", nullable = false)
    private int slidingWindowSize = 10;

    /** 통계 유효성 보장을 위한 최소 호출 수. DDL CHECK: > 0 */
    @Column(name = "minimum_number_of_calls", nullable = false)
    private int minimumNumberOfCalls = 5;

    /** OPEN 상태 유지 후 HALF_OPEN 전환 대기 (ms) */
    @Column(name = "wait_duration_in_open_ms", nullable = false)
    private long waitDurationInOpenMs = 30000L;

    /** HALF_OPEN 상태에서 허용 호출 수 */
    @Column(name = "permitted_calls_in_half_open", nullable = false)
    private int permittedCallsInHalfOpen = 3;

    @Column(nullable = false)
    private boolean enabled = true;

    protected CircuitBreakerConfigEntity() {
        // JPA 전용
    }

    private CircuitBreakerConfigEntity(String name,
                                       double failureRateThreshold,
                                       double slowCallRateThreshold,
                                       long slowCallDurationMs,
                                       int slidingWindowSize,
                                       int minimumNumberOfCalls,
                                       long waitDurationInOpenMs,
                                       int permittedCallsInHalfOpen,
                                       boolean enabled) {
        this.name                     = name;
        this.failureRateThreshold     = failureRateThreshold;
        this.slowCallRateThreshold    = slowCallRateThreshold;
        this.slowCallDurationMs       = slowCallDurationMs;
        this.slidingWindowSize        = slidingWindowSize;
        this.minimumNumberOfCalls     = minimumNumberOfCalls;
        this.waitDurationInOpenMs     = waitDurationInOpenMs;
        this.permittedCallsInHalfOpen = permittedCallsInHalfOpen;
        this.enabled                  = enabled;
    }

    /** 기본값으로 생성하는 팩토리 (name만 필수) */
    public static CircuitBreakerConfigEntity createWithDefaults(String name) {
        return new CircuitBreakerConfigEntity(
                name, 50.0, 80.0, 3000L, 10, 5, 30000L, 3, true
        );
    }

    public static CircuitBreakerConfigEntity create(String name,
                                                    double failureRateThreshold,
                                                    double slowCallRateThreshold,
                                                    long slowCallDurationMs,
                                                    int slidingWindowSize,
                                                    int minimumNumberOfCalls,
                                                    long waitDurationInOpenMs,
                                                    int permittedCallsInHalfOpen) {
        return new CircuitBreakerConfigEntity(
                name, failureRateThreshold, slowCallRateThreshold,
                slowCallDurationMs, slidingWindowSize, minimumNumberOfCalls,
                waitDurationInOpenMs, permittedCallsInHalfOpen, true
        );
    }

    // -------------------------------------------------------------------------
    // 상태 변경 메서드
    // -------------------------------------------------------------------------

    public void updateThresholds(double failureRateThreshold, double slowCallRateThreshold) {
        this.failureRateThreshold  = failureRateThreshold;
        this.slowCallRateThreshold = slowCallRateThreshold;
    }

    public void updateTimings(long slowCallDurationMs, long waitDurationInOpenMs) {
        this.slowCallDurationMs    = slowCallDurationMs;
        this.waitDurationInOpenMs  = waitDurationInOpenMs;
    }

    public void updateWindowConfig(int slidingWindowSize, int minimumNumberOfCalls,
                                   int permittedCallsInHalfOpen) {
        this.slidingWindowSize        = slidingWindowSize;
        this.minimumNumberOfCalls     = minimumNumberOfCalls;
        this.permittedCallsInHalfOpen = permittedCallsInHalfOpen;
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

    public String getName() {
        return name;
    }

    public double getFailureRateThreshold() {
        return failureRateThreshold;
    }

    public double getSlowCallRateThreshold() {
        return slowCallRateThreshold;
    }

    public long getSlowCallDurationMs() {
        return slowCallDurationMs;
    }

    public int getSlidingWindowSize() {
        return slidingWindowSize;
    }

    public int getMinimumNumberOfCalls() {
        return minimumNumberOfCalls;
    }

    public long getWaitDurationInOpenMs() {
        return waitDurationInOpenMs;
    }

    public int getPermittedCallsInHalfOpen() {
        return permittedCallsInHalfOpen;
    }

    public boolean isEnabled() {
        return enabled;
    }
}
