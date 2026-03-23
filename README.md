# GatewayX -- API Gateway & Monitoring Platform

Spring Cloud Gateway 기반의 마이크로서비스 API Gateway 플랫폼입니다.
인증/인가, Rate Limiting, Circuit Breaker, 실시간 모니터링, 동적 라우트 관리 등
엔터프라이즈급 기능을 갖춘 게이트웨이 시스템을 직접 설계하고 구현했습니다.

DB 기반 동적 라우트 관리를 통해 서비스 무중단 라우팅 변경을 지원하며,
Prometheus + Grafana + SSE 대시보드를 통한 실시간 시스템 모니터링을 제공합니다.

---

## 기술 스택

| 구분 | 기술 | 버전 |
|------|------|------|
| Language | Java (OpenJDK) | 25 |
| Framework | Spring Boot | 3.4.4 |
| Gateway | Spring Cloud Gateway (WebFlux) | 2024.0.1 |
| Service Discovery | Eureka Server/Client | 2024.0.1 |
| Database | PostgreSQL | 17 |
| Cache | Redis | 7.4 |
| Resilience | Resilience4j | - |
| Monitoring | Prometheus + Grafana | latest |
| Auth | Spring Security + JWT | - |
| Build | Gradle (Kotlin DSL) | - |
| API Docs | Springdoc OpenAPI | 2.8.6 |
| Frontend | React 19 + TypeScript + Vite + Tailwind CSS | - |
| Infra | Docker, Docker Compose | - |
| Reverse Proxy | Nginx | alpine |

---

## 아키텍처

```
                            +------------------+
                            |   React Admin    |
                            |   Console UI     |
                            +--------+---------+
                                     |
                                     v
+----------+     +-------+     +-----------+     +-------------------+
|  Client  | --> | Nginx | --> |    API    | --> | Backend Services  |
|          |     |  :80  |     |  Gateway  |     | user    :8081     |
+----------+     +-------+     |   :8080   |     | admin   :8082     |
                               +-----+-----+     | order   :8083     |
                                     |            | product :8084     |
                         +-----------+-----------+ +--------+---------+
                         |           |           |          ^
                         v           v           v          |
                   +---------+ +----------+ +---------+     |
                   |  Redis  | |PostgreSQL| | Eureka  |-----+
                   | :6379   | |  :5432   | |  :8761  |
                   +---------+ +----------+ +---------+
                                     |
                         +-----------+-----------+
                         v                       v
                   +------------+          +---------+
                   | Prometheus | -------> | Grafana |
                   |   :9090    |          |  :3000  |
                   +------------+          +---------+
```

---

## 모듈 구성

```
gatewayx/
├── gateway-common/       # 공통 라이브러리 (JWT util, 공통 DTO 등)
├── discovery-server/     # Eureka Server (서비스 디스커버리)
├── api-gateway/          # Spring Cloud Gateway (라우팅, 필터 체인)
├── user-service/         # 사용자 관리, 인증, API Key 관리
├── admin-service/        # 라우트/정책 관리, 감사 로그, SSE 모니터링
├── order-service/        # 주문 관리 서비스
├── product-service/      # 상품 관리 서비스
├── admin-console/        # React Admin Console UI
├── database/             # DB 마이그레이션 스크립트
└── docker/               # Docker Compose, Nginx, Prometheus 설정
```

---

## 실행 방법

### 사전 요구사항

- Docker & Docker Compose
- (로컬 빌드 시) JDK 25, Gradle

### Docker Compose로 전체 시스템 실행

```bash
# 1. 전체 서비스 빌드
cd gatewayx
./gradlew clean build -x test

# 2. Docker Compose 실행
cd docker
docker compose up --build -d

# 3. 상태 확인
docker compose ps
```

### 개별 서비스 로컬 실행

```bash
# PostgreSQL, Redis 먼저 실행
cd docker
docker compose up postgres redis -d

# 디스커버리 서버
./gradlew :discovery-server:bootRun

# API Gateway
./gradlew :api-gateway:bootRun

# 개별 서비스
./gradlew :user-service:bootRun
./gradlew :admin-service:bootRun
./gradlew :order-service:bootRun
./gradlew :product-service:bootRun
```

### 환경 변수 설정

`docker/.env.example`을 복사하여 `docker/.env`로 만들고 값을 수정합니다.

```bash
cp docker/.env.example docker/.env
```

---

## API 문서 (Swagger UI)

각 서비스는 Springdoc OpenAPI를 통해 Swagger UI를 제공합니다.

| 서비스 | Swagger UI | API Docs (JSON) |
|--------|-----------|-----------------|
| User Service | http://localhost:8081/swagger-ui.html | http://localhost:8081/v3/api-docs |
| Admin Service | http://localhost:8082/swagger-ui.html | http://localhost:8082/v3/api-docs |
| Order Service | http://localhost:8083/swagger-ui.html | http://localhost:8083/v3/api-docs |
| Product Service | http://localhost:8084/swagger-ui.html | http://localhost:8084/v3/api-docs |

---

## 핵심 기능

### API Gateway
- Spring Cloud Gateway 기반 요청 라우팅
- JWT / API Key 기반 인증 필터
- Redis Token Bucket Rate Limiting
- Resilience4j Circuit Breaker
- MDC 기반 요청 추적 (Request ID)
- 요청/응답 로깅 필터

### 동적 라우트 관리
- DB 기반 라우트 정의 (CRUD)
- Rate Limit 정책 관리
- Circuit Breaker 설정 관리
- 무중단 라우트 변경

### 모니터링
- Prometheus 메트릭 수집
- Grafana 대시보드 시각화
- SSE 기반 실시간 메트릭 스트리밍
- API 감사 로그 (파티셔닝 적용)

### 사용자 관리
- 회원가입 / 로그인
- JWT Access/Refresh Token
- API Key 발급 및 관리
- Rate Limit 티어 관리

---

## 주요 엔드포인트

| Method | Endpoint | 설명 |
|--------|----------|------|
| POST | `/api/v1/auth/signup` | 회원가입 |
| POST | `/api/v1/auth/login` | 로그인 (JWT 발급) |
| POST | `/api/v1/auth/refresh` | 토큰 갱신 |
| GET | `/api/v1/api-keys` | API Key 목록 조회 |
| POST | `/api/v1/api-keys` | API Key 생성 |
| GET | `/api/v1/admin/routes` | 라우트 목록 조회 |
| POST | `/api/v1/admin/routes` | 라우트 생성 |
| GET | `/api/v1/admin/audit-logs` | 감사 로그 조회 |
| GET | `/api/v1/admin/monitoring/stream` | SSE 메트릭 스트림 |

---

## 모니터링 대시보드

| 서비스 | URL |
|--------|-----|
| Eureka Dashboard | http://localhost:8761 |
| Prometheus | http://localhost:9090 |
| Grafana | http://localhost:3000 (admin / admin123) |

---

## 스크린샷

<!-- TODO: 스크린샷 추가 -->
> 추후 Grafana 대시보드, Admin Console, Swagger UI 스크린샷을 추가할 예정입니다.

---

## 라이선스

이 프로젝트는 학습 및 포트폴리오 목적으로 제작되었습니다.
