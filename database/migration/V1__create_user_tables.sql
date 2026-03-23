-- =============================================================================
-- V1__create_user_tables.sql
-- User Service 핵심 테이블 생성
-- =============================================================================

-- -----------------------------------------------------------------------------
-- app_user: 사용자 계정
-- 조회 패턴: email(로그인), id(PK 조회), role+enabled(관리 쿼리)
-- email은 UNIQUE 제약으로 인해 별도 인덱스는 불필요하나, 명시적 idx 추가
-- -----------------------------------------------------------------------------
CREATE TABLE app_user (
    id              BIGSERIAL    PRIMARY KEY,
    email           VARCHAR(255) NOT NULL UNIQUE,
    password_hash   VARCHAR(255) NOT NULL,
    name            VARCHAR(100) NOT NULL,
    role            VARCHAR(20)  NOT NULL DEFAULT 'USER',   -- USER | ADMIN
    enabled         BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMP    NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMP    NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_app_user_role CHECK (role IN ('USER', 'ADMIN'))
);

-- idx_app_user_email 제거: email 컬럼의 UNIQUE 제약이 이미 인덱스를 생성함

COMMENT ON TABLE  app_user              IS '사용자 계정';
COMMENT ON COLUMN app_user.role         IS 'USER | ADMIN';
COMMENT ON COLUMN app_user.enabled      IS 'false이면 로그인 차단';

-- -----------------------------------------------------------------------------
-- refresh_token: JWT Refresh Token 저장소
-- 조회 패턴:
--   1) token 값으로 유효성 검증 (가장 빈번)
--   2) user_id로 해당 사용자 토큰 전체 무효화 (로그아웃/탈퇴)
-- expires_at은 만료 정리 배치에서 사용하나, 별도 인덱스는 배치 주기상 불필요
-- -----------------------------------------------------------------------------
CREATE TABLE refresh_token (
    id          BIGSERIAL    PRIMARY KEY,
    user_id     BIGINT       NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    token       VARCHAR(512) NOT NULL UNIQUE,
    expires_at  TIMESTAMP    NOT NULL,
    created_at  TIMESTAMP    NOT NULL DEFAULT NOW()
);

-- idx_refresh_token_token 제거: token 컬럼의 UNIQUE 제약이 이미 인덱스를 생성함
-- user_id로 해당 사용자 토큰 일괄 삭제/조회
CREATE INDEX idx_refresh_token_user_id ON refresh_token (user_id);
-- 만료 토큰 배치 정리: expires_at 스캔 범위 최소화
CREATE INDEX idx_refresh_token_expires_at ON refresh_token (expires_at);

COMMENT ON TABLE  refresh_token            IS 'JWT Refresh Token 저장소';
COMMENT ON COLUMN refresh_token.token      IS 'SHA-256 해시된 토큰 값';
COMMENT ON COLUMN refresh_token.expires_at IS '토큰 만료 시각';

-- -----------------------------------------------------------------------------
-- api_key: API Key 관리
-- 조회 패턴:
--   1) key_hash로 인증 (Gateway 필터 레이어, 가장 빈번)
--   2) user_id로 사용자 소유 키 목록 조회
-- last_used_at은 UPDATE 빈도가 높아 인덱스 제외 (쓰기 오버헤드 방지)
-- -----------------------------------------------------------------------------
CREATE TABLE api_key (
    id              BIGSERIAL    PRIMARY KEY,
    user_id         BIGINT       NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    name            VARCHAR(100) NOT NULL,
    description     VARCHAR(500),
    key_hash        VARCHAR(255) NOT NULL UNIQUE,
    key_prefix      VARCHAR(20)  NOT NULL,              -- 식별용 접두사 (ex: gx_live_)
    rate_limit_tier VARCHAR(20)  NOT NULL DEFAULT 'STANDARD',
    enabled         BOOLEAN      NOT NULL DEFAULT TRUE,
    last_used_at    TIMESTAMP,                          -- NULL 허용 (미사용 상태)
    expires_at      TIMESTAMP,                          -- NULL = 무기한
    created_at      TIMESTAMP    NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_api_key_tier CHECK (rate_limit_tier IN ('FREE', 'STANDARD', 'PREMIUM'))
);

-- idx_api_key_key_hash 제거: key_hash 컬럼의 UNIQUE 제약이 이미 인덱스를 생성함
-- 사용자 키 목록 조회
CREATE INDEX idx_api_key_user_id  ON api_key (user_id);
-- enabled + tier 복합: 활성화된 특정 tier 키 관리 쿼리용
CREATE INDEX idx_api_key_enabled_tier ON api_key (enabled, rate_limit_tier);

COMMENT ON TABLE  api_key                  IS 'API Key 관리';
COMMENT ON COLUMN api_key.key_hash         IS 'SHA-256 해시된 API Key 값';
COMMENT ON COLUMN api_key.key_prefix       IS '사용자에게 노출하는 식별 접두사 (예: gx_live_abc123)';
COMMENT ON COLUMN api_key.rate_limit_tier  IS 'FREE | STANDARD | PREMIUM';
COMMENT ON COLUMN api_key.expires_at       IS 'NULL이면 무기한 유효';
