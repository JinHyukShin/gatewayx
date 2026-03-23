-- =============================================================================
-- V4__insert_initial_data.sql
-- 초기 데이터 삽입 (관리자 계정, Rate Limit 정책, Circuit Breaker 기본 설정)
-- =============================================================================

-- =============================================================================
-- 1. 기본 관리자 계정 (임시 비밀번호)
--    email    : admin@gatewayx.com
--    password : CHANGE_ME_ON_FIRST_LOGIN  (BCrypt, cost=12)
--    생성 명령 : BCryptPasswordEncoder().encode("CHANGE_ME_ON_FIRST_LOGIN")
--
--    [보안 권장사항]
--    이 초기 비밀번호는 임시값입니다. 운영 환경에서는 다음을 권장합니다:
--    1. 애플리케이션 기동 시 환경변수(ADMIN_INITIAL_PASSWORD)로 관리자 비밀번호 생성
--    2. 초기 로그인 후 반드시 비밀번호를 변경하도록 password_change_required 패턴 적용
--    3. 이 SQL의 하드코딩된 해시를 운영 환경에서 사용하지 마십시오.
-- =============================================================================
INSERT INTO app_user (email, password_hash, name, role, enabled)
VALUES (
    'admin@gatewayx.com',
    '$2a$12$LJ3m4yst2NQTM.VcGDeVVOPwNs0YR0.vHbMOVfBxX8Bq1fLYZ9gKy',
    'GatewayX Admin',
    'ADMIN',
    TRUE
);
-- TODO: 운영 환경에서는 password_change_required = true 컬럼 추가 후 초기 관리자에 적용 권장

-- =============================================================================
-- 2. Rate Limit 정책 3종
--    - FREE     : 10 req/s  버스트 20
--    - STANDARD : 50 req/s  버스트 100
--    - PREMIUM  : 200 req/s 버스트 400
-- =============================================================================
INSERT INTO rate_limit_policy (name, description, tier, replenish_rate, burst_capacity, requested_tokens, enabled)
VALUES
    (
        'FREE_TIER',
        '무료 플랜 기본 정책. 초당 10개 요청, 버스트 최대 20개.',
        'FREE',
        10,
        20,
        1,
        TRUE
    ),
    (
        'STANDARD_TIER',
        '표준 플랜 정책. 초당 50개 요청, 버스트 최대 100개.',
        'STANDARD',
        50,
        100,
        1,
        TRUE
    ),
    (
        'PREMIUM_TIER',
        '프리미엄 플랜 정책. 초당 200개 요청, 버스트 최대 400개.',
        'PREMIUM',
        200,
        400,
        1,
        TRUE
    );

-- =============================================================================
-- 3. Circuit Breaker 기본 설정 (default)
--    - failure_rate_threshold       : 50%  -- 절반 이상 실패 시 OPEN
--    - slow_call_rate_threshold     : 80%  -- 80% 이상이 느린 호출이면 OPEN
--    - slow_call_duration_ms        : 3000 -- 3초 초과 = 느린 호출
--    - sliding_window_size          : 10   -- 최근 10번 호출 기준
--    - minimum_number_of_calls      : 5    -- 최소 5번 이후 통계 적용
--    - wait_duration_in_open_ms     : 30000 -- OPEN 유지 30초 후 HALF_OPEN
--    - permitted_calls_in_half_open : 3    -- HALF_OPEN 상태에서 3번 테스트
-- =============================================================================
INSERT INTO circuit_breaker_config (
    name,
    failure_rate_threshold,
    slow_call_rate_threshold,
    slow_call_duration_ms,
    sliding_window_size,
    minimum_number_of_calls,
    wait_duration_in_open_ms,
    permitted_calls_in_half_open,
    enabled
)
VALUES
    (
        'default',
        50.0,
        80.0,
        3000,
        10,
        5,
        30000,
        3,
        TRUE
    ),
    (
        'user-service',
        50.0,
        80.0,
        3000,
        10,
        5,
        30000,
        3,
        TRUE
    ),
    (
        'order-service',
        50.0,
        80.0,
        3000,
        10,
        5,
        30000,
        3,
        TRUE
    ),
    (
        'product-service',
        50.0,
        80.0,
        3000,
        10,
        5,
        30000,
        3,
        TRUE
    );
