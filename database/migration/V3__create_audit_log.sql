-- =============================================================================
-- V3__create_audit_log.sql
-- API 감사 로그 테이블 (월별 파티셔닝)
-- =============================================================================
-- 설계 결정:
--   - PARTITION BY RANGE(created_at): 월별 파티션으로 오래된 데이터 DROP 비용 최소화
--   - PRIMARY KEY에 파티션 키(created_at) 포함 필수 (PostgreSQL 파티션 제약)
--   - 인덱스는 파티션 테이블에 생성하면 각 자식 파티션에 자동 복제됨
--   - request_id: UUID (36자) -- 분산 추적용
--   - user_id / api_key_id: 참조 FK 없음 (비동기 고성능 삽입, 파티션간 FK 지원 안 됨)
-- =============================================================================

CREATE TABLE api_audit_log (
    id               BIGSERIAL    NOT NULL,
    request_id       VARCHAR(36)  NOT NULL,              -- UUID
    client_ip        VARCHAR(45)  NOT NULL,              -- IPv6 대응 45자
    method           VARCHAR(10)  NOT NULL,              -- GET | POST | PUT | DELETE | PATCH
    path             VARCHAR(500) NOT NULL,
    query_params     TEXT,
    status_code      INT          NOT NULL,
    response_time_ms BIGINT       NOT NULL,
    user_id          BIGINT,                             -- NULL = 비인증 요청
    api_key_id       BIGINT,                             -- NULL = JWT 인증 또는 비인증
    service_id       VARCHAR(100),                       -- 라우팅된 서비스명
    user_agent       VARCHAR(500),
    error_message    TEXT,
    created_at       TIMESTAMP    NOT NULL DEFAULT NOW(),
    PRIMARY KEY (id, created_at)                         -- 파티션 키 포함 필수
) PARTITION BY RANGE (created_at);

-- =============================================================================
-- 2026년 3~6월 파티션 생성
-- 파티션 범위: [FROM, TO) -- TO는 포함하지 않음
-- =============================================================================

CREATE TABLE api_audit_log_2026_03
    PARTITION OF api_audit_log
    FOR VALUES FROM ('2026-03-01') TO ('2026-04-01');

CREATE TABLE api_audit_log_2026_04
    PARTITION OF api_audit_log
    FOR VALUES FROM ('2026-04-01') TO ('2026-05-01');

CREATE TABLE api_audit_log_2026_05
    PARTITION OF api_audit_log
    FOR VALUES FROM ('2026-05-01') TO ('2026-06-01');

CREATE TABLE api_audit_log_2026_06
    PARTITION OF api_audit_log
    FOR VALUES FROM ('2026-06-01') TO ('2026-07-01');

-- =============================================================================
-- 인덱스 전략
-- 부모 테이블에 생성 → 각 파티션에 자동 적용
--
-- created_at : 월별 파티션 프루닝 + 시간 범위 조회 (가장 빈번)
-- request_id : 분산 추적 -- 특정 요청 단건 조회
-- user_id    : 사용자별 요청 이력 조회 (Admin/감사)
-- path       : 엔드포인트별 트래픽 분석
--
-- status_code 단독 인덱스는 제외:
--   카디널리티 낮아 풀스캔이 오히려 유리, 필요 시 복합 인덱스로 대체
-- =============================================================================

CREATE INDEX idx_audit_log_created_at  ON api_audit_log (created_at);
CREATE INDEX idx_audit_log_request_id  ON api_audit_log (request_id);
CREATE INDEX idx_audit_log_user_id     ON api_audit_log (user_id);
CREATE INDEX idx_audit_log_path        ON api_audit_log (path);

-- 에러 분석용: 특정 시간대 에러 응답만 조회 (status_code 500대 등)
-- 복합 인덱스로 카디널리티 문제 해결
CREATE INDEX idx_audit_log_status_created_at ON api_audit_log (status_code, created_at);

-- service_id 기반 서비스별 트래픽 분석 (Grafana 대시보드용)
CREATE INDEX idx_audit_log_service_id  ON api_audit_log (service_id);

COMMENT ON TABLE  api_audit_log                  IS 'API 요청 감사 로그 (월별 파티셔닝)';
COMMENT ON COLUMN api_audit_log.request_id       IS 'MDCFilter에서 생성하는 분산 추적 UUID';
COMMENT ON COLUMN api_audit_log.client_ip        IS 'X-Forwarded-For 또는 실제 클라이언트 IP (IPv6 포함 45자)';
COMMENT ON COLUMN api_audit_log.user_id          IS 'JWT 인증된 사용자 ID (비인증 요청은 NULL)';
COMMENT ON COLUMN api_audit_log.api_key_id       IS 'API Key 인증 시 해당 키 ID (NULL 가능)';
COMMENT ON COLUMN api_audit_log.response_time_ms IS '게이트웨이 처리 + 백엔드 응답 시간 합계 (ms)';
