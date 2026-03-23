-- =============================================================================
-- V2__create_admin_tables.sql
-- Admin Service 핵심 테이블 생성 (동적 라우트, 정책)
-- =============================================================================

-- -----------------------------------------------------------------------------
-- route_definition: 동적 라우트 정의
-- 조회 패턴:
--   1) route_id(식별자)로 단건 조회/갱신 -- Gateway 캐시 미스 시
--   2) enabled=true 전체 목록 -- 기동/캐시 갱신 시
-- -----------------------------------------------------------------------------
CREATE TABLE route_definition (
    id          BIGSERIAL    PRIMARY KEY,
    route_id    VARCHAR(100) NOT NULL UNIQUE,
    uri         VARCHAR(500) NOT NULL,              -- lb://service-name 또는 http://...
    route_order INT          NOT NULL DEFAULT 0,
    enabled     BOOLEAN      NOT NULL DEFAULT TRUE,
    description VARCHAR(500),
    created_at  TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at  TIMESTAMP    NOT NULL DEFAULT NOW()
);

-- Gateway 캐시 미스 시 route_id 단건 조회
CREATE INDEX idx_route_definition_route_id ON route_definition (route_id);
-- 기동/갱신 시 활성 라우트 전체 스캔 최소화
CREATE INDEX idx_route_definition_enabled  ON route_definition (enabled);

COMMENT ON TABLE  route_definition             IS '동적 라우트 정의';
COMMENT ON COLUMN route_definition.route_id    IS '라우트 고유 식별자 (예: user-service-route)';
COMMENT ON COLUMN route_definition.uri         IS 'lb://service-name 또는 직접 URL';
COMMENT ON COLUMN route_definition.route_order IS '낮을수록 먼저 매칭';

-- -----------------------------------------------------------------------------
-- route_predicate: 라우트 Predicate 조건
-- 조회 패턴: 항상 route_definition_id로 일괄 조회 (JOIN)
-- JSONB args는 GIN 인덱스 대상이나, 조회 빈도가 낮아 제외
-- -----------------------------------------------------------------------------
CREATE TABLE route_predicate (
    id                  BIGSERIAL   PRIMARY KEY,
    route_definition_id BIGINT      NOT NULL REFERENCES route_definition(id) ON DELETE CASCADE,
    name                VARCHAR(50) NOT NULL,       -- Path | Method | Header | Host | Query
    args                JSONB       NOT NULL DEFAULT '{}',
    predicate_order     INT         NOT NULL DEFAULT 0
);

-- route_definition과 JOIN 시 route_definition_id 인덱스 필수
CREATE INDEX idx_route_predicate_route_id ON route_predicate (route_definition_id);

COMMENT ON TABLE  route_predicate                IS '라우트 Predicate 조건';
COMMENT ON COLUMN route_predicate.name           IS 'Path | Method | Header | Host | Query';
COMMENT ON COLUMN route_predicate.args           IS 'Predicate 파라미터 (JSONB)';
COMMENT ON COLUMN route_predicate.predicate_order IS '동일 라우트 내 평가 순서';

-- -----------------------------------------------------------------------------
-- route_filter: 라우트 Filter 설정
-- 조회 패턴: route_definition_id로 일괄 조회 (JOIN)
-- -----------------------------------------------------------------------------
CREATE TABLE route_filter (
    id                  BIGSERIAL   PRIMARY KEY,
    route_definition_id BIGINT      NOT NULL REFERENCES route_definition(id) ON DELETE CASCADE,
    name                VARCHAR(50) NOT NULL,       -- StripPrefix | AddRequestHeader | ...
    args                JSONB       NOT NULL DEFAULT '{}',
    filter_order        INT         NOT NULL DEFAULT 0
);

-- route_definition과 JOIN 시 route_definition_id 인덱스 필수
CREATE INDEX idx_route_filter_route_id ON route_filter (route_definition_id);

COMMENT ON TABLE  route_filter              IS '라우트 Filter 설정';
COMMENT ON COLUMN route_filter.name         IS 'StripPrefix | AddRequestHeader | RewritePath 등';
COMMENT ON COLUMN route_filter.args         IS 'Filter 파라미터 (JSONB)';
COMMENT ON COLUMN route_filter.filter_order IS '동일 라우트 내 실행 순서';

-- -----------------------------------------------------------------------------
-- rate_limit_policy: Rate Limit 정책 정의
-- 조회 패턴:
--   1) tier로 정책 조회 (Gateway RateLimitFilter 경로)
--   2) name으로 단건 조회 (Admin 관리)
-- -----------------------------------------------------------------------------
CREATE TABLE rate_limit_policy (
    id               BIGSERIAL    PRIMARY KEY,
    name             VARCHAR(100) NOT NULL UNIQUE,
    description      VARCHAR(500),
    tier             VARCHAR(20)  NOT NULL,
    replenish_rate   INT          NOT NULL,          -- 초당 토큰 충전 수
    burst_capacity   INT          NOT NULL,          -- 버킷 최대 용량
    requested_tokens INT          NOT NULL DEFAULT 1, -- 요청당 소모 토큰
    enabled          BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at       TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at       TIMESTAMP    NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_rate_limit_tier             CHECK (tier IN ('FREE', 'STANDARD', 'PREMIUM', 'CUSTOM')),
    CONSTRAINT chk_rate_limit_replenish_rate   CHECK (replenish_rate > 0),
    CONSTRAINT chk_rate_limit_burst_capacity   CHECK (burst_capacity > 0),
    CONSTRAINT chk_rate_limit_requested_tokens CHECK (requested_tokens > 0)
);

-- tier로 정책 조회 (RateLimitFilter에서 tier 기반 조회)
CREATE INDEX idx_rate_limit_policy_tier ON rate_limit_policy (tier);

COMMENT ON TABLE  rate_limit_policy                IS 'Rate Limit 정책';
COMMENT ON COLUMN rate_limit_policy.tier           IS 'FREE | STANDARD | PREMIUM | CUSTOM';
COMMENT ON COLUMN rate_limit_policy.replenish_rate IS '초당 토큰 충전 수 (Token Bucket)';
COMMENT ON COLUMN rate_limit_policy.burst_capacity IS '버킷 최대 용량';

-- -----------------------------------------------------------------------------
-- circuit_breaker_config: Circuit Breaker 설정
-- 조회 패턴: name(서비스명)으로 단건 조회 -- Resilience4j 설정 동적 로딩
-- -----------------------------------------------------------------------------
CREATE TABLE circuit_breaker_config (
    id                           BIGSERIAL    PRIMARY KEY,
    name                         VARCHAR(100) NOT NULL UNIQUE,   -- 서비스명 기반
    failure_rate_threshold       FLOAT        NOT NULL DEFAULT 50.0,  -- % 단위
    slow_call_rate_threshold     FLOAT        NOT NULL DEFAULT 80.0,  -- % 단위
    slow_call_duration_ms        BIGINT       NOT NULL DEFAULT 3000,
    sliding_window_size          INT          NOT NULL DEFAULT 10,
    minimum_number_of_calls      INT          NOT NULL DEFAULT 5,
    wait_duration_in_open_ms     BIGINT       NOT NULL DEFAULT 30000,
    permitted_calls_in_half_open INT          NOT NULL DEFAULT 3,
    enabled                      BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at                   TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at                   TIMESTAMP    NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_cb_failure_rate_threshold   CHECK (failure_rate_threshold   BETWEEN 0 AND 100),
    CONSTRAINT chk_cb_slow_call_rate_threshold CHECK (slow_call_rate_threshold BETWEEN 0 AND 100),
    CONSTRAINT chk_cb_sliding_window_size      CHECK (sliding_window_size > 0),
    CONSTRAINT chk_cb_minimum_number_of_calls  CHECK (minimum_number_of_calls > 0)
);

-- name으로 단건 조회 (UNIQUE 인덱스 자동 생성, 별도 인덱스 불필요)

COMMENT ON TABLE  circuit_breaker_config                          IS 'Circuit Breaker 설정 (Resilience4j 동적 로딩)';
COMMENT ON COLUMN circuit_breaker_config.name                     IS '서비스명 기반 식별자 (예: user-service)';
COMMENT ON COLUMN circuit_breaker_config.failure_rate_threshold   IS 'CLOSED→OPEN 전환 실패율 임계값 (%)';
COMMENT ON COLUMN circuit_breaker_config.slow_call_duration_ms    IS '느린 호출 기준 시간 (ms)';
COMMENT ON COLUMN circuit_breaker_config.wait_duration_in_open_ms IS 'OPEN 상태 유지 시간 후 HALF_OPEN 전환 (ms)';
