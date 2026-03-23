package com.gatewayx.gateway.filter;

import com.gatewayx.common.jwt.JwtProvider;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.http.HttpStatus;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import reactor.core.publisher.Mono;
import reactor.test.StepVerifier;

import java.util.Date;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * AuthFilter 단위 테스트 (QA 관점: Sad path 우선)
 *
 * 의심 포인트:
 * - 제외 경로(/api/v1/auth/login) 매칭이 prefix가 아닌 exact match인가?
 *   → /api/v1/auth/login/extra 는 제외 경로가 아니어야 함.
 * - "Bearer " 접두사가 있어야 하는데 "bearer " (소문자)로 오면?
 *   → 대소문자 처리 방식 확인.
 * - X-User-Role이 null이면 downstream 서비스에 null 헤더가 주입되는가?
 *   → Claims에 role이 없는 경우 처리.
 * - filter getOrder()가 10인지 확인 — 설계서 기준.
 */
@DisplayName("AuthFilter 단위 테스트")
class AuthFilterTest {

    private JwtProvider jwtProvider;
    private AuthFilter authFilter;

    private static final String VALID_USER_ID = "42";
    private static final String VALID_USER_ROLE = "USER";

    @BeforeEach
    void setUp() {
        jwtProvider = mock(JwtProvider.class);
        // AuthFilter는 ObjectMapper도 주입받는다
        com.fasterxml.jackson.databind.ObjectMapper objectMapper =
                new com.fasterxml.jackson.databind.ObjectMapper();
        authFilter = new AuthFilter(jwtProvider, objectMapper);
    }

    // =========================================================================
    // Happy Path
    // =========================================================================

    @Nested
    @DisplayName("유효한 JWT 처리")
    class ValidJwtTest {

        @Test
        @DisplayName("유효한 JWT로 요청 시 X-User-Id 헤더가 downstream으로 주입된다")
        void filter_validJwt_injectsXUserIdHeader() {
            // given
            Claims claims = mockClaims(VALID_USER_ID, VALID_USER_ROLE);
            given(jwtProvider.validateAndGetClaims("valid.jwt.token")).willReturn(claims);

            MockServerWebExchange exchange = buildExchange("GET", "/api/v1/orders", "Bearer valid.jwt.token");
            GatewayFilterChain chain = ex -> {
                // then: X-User-Id 헤더 확인
                String userId = ex.getRequest().getHeaders().getFirst("X-User-Id");
                assertThat(userId).isEqualTo(VALID_USER_ID);
                return Mono.empty();
            };

            // when & then
            StepVerifier.create(authFilter.filter(exchange, chain))
                    .verifyComplete();
        }

        @Test
        @DisplayName("유효한 JWT로 요청 시 X-User-Role 헤더가 downstream으로 주입된다")
        void filter_validJwt_injectsXUserRoleHeader() {
            // given
            Claims claims = mockClaims(VALID_USER_ID, VALID_USER_ROLE);
            given(jwtProvider.validateAndGetClaims("valid.jwt.token")).willReturn(claims);

            MockServerWebExchange exchange = buildExchange("GET", "/api/v1/orders", "Bearer valid.jwt.token");
            GatewayFilterChain chain = ex -> {
                String role = ex.getRequest().getHeaders().getFirst("X-User-Role");
                assertThat(role).isEqualTo(VALID_USER_ROLE);
                return Mono.empty();
            };

            // when & then
            StepVerifier.create(authFilter.filter(exchange, chain))
                    .verifyComplete();
        }

        @Test
        @DisplayName("ADMIN 역할 JWT로 요청 시 X-User-Role이 ADMIN으로 주입된다")
        void filter_adminJwt_injectsAdminRole() {
            // given
            Claims claims = mockClaims("1", "ADMIN");
            given(jwtProvider.validateAndGetClaims("admin.jwt.token")).willReturn(claims);

            MockServerWebExchange exchange = buildExchange("GET", "/api/v1/admin/routes", "Bearer admin.jwt.token");
            GatewayFilterChain chain = ex -> {
                String role = ex.getRequest().getHeaders().getFirst("X-User-Role");
                assertThat(role).isEqualTo("ADMIN");
                return Mono.empty();
            };

            StepVerifier.create(authFilter.filter(exchange, chain))
                    .verifyComplete();
        }
    }

    // =========================================================================
    // 제외 경로 (Excluded Paths)
    // =========================================================================

    @Nested
    @DisplayName("제외 경로 처리")
    class ExcludedPathTest {

        @Test
        @DisplayName("토큰 없는 요청이 /api/v1/auth/login 경로에 해당하면 통과한다")
        void filter_noToken_loginPath_passesThrough() {
            // given: Authorization 헤더 없음
            MockServerWebExchange exchange = buildExchangeWithoutAuth("POST", "/api/v1/auth/login");
            GatewayFilterChain chain = ex -> Mono.empty();

            // when & then
            StepVerifier.create(authFilter.filter(exchange, chain))
                    .verifyComplete();

            // JWT 검증이 수행되면 안 된다
            verify(jwtProvider, never()).validateAndGetClaims(anyString());
        }

        @Test
        @DisplayName("토큰 없는 요청이 /api/v1/auth/signup 경로에 해당하면 통과한다")
        void filter_noToken_signupPath_passesThrough() {
            // given
            MockServerWebExchange exchange = buildExchangeWithoutAuth("POST", "/api/v1/auth/signup");
            GatewayFilterChain chain = ex -> Mono.empty();

            // when & then
            StepVerifier.create(authFilter.filter(exchange, chain))
                    .verifyComplete();

            verify(jwtProvider, never()).validateAndGetClaims(anyString());
        }

        @Test
        @DisplayName("토큰 없는 요청이 /api/v1/auth/refresh 경로에 해당하면 통과한다")
        void filter_noToken_refreshPath_passesThrough() {
            // given
            MockServerWebExchange exchange = buildExchangeWithoutAuth("POST", "/api/v1/auth/refresh");
            GatewayFilterChain chain = ex -> Mono.empty();

            // when & then
            StepVerifier.create(authFilter.filter(exchange, chain))
                    .verifyComplete();

            verify(jwtProvider, never()).validateAndGetClaims(anyString());
        }

        @Test
        @DisplayName("/api/v1/auth/login/extra는 정확한 경로 매칭이므로 제외 경로가 아니다 — 401 반환")
        void filter_noToken_loginSubPath_returns401_becauseExactMatch() {
            // given: equals 매칭이므로 /api/v1/auth/login/extra 는 제외 경로가 아님
            MockServerWebExchange exchange = buildExchangeWithoutAuth("POST", "/api/v1/auth/login/extra");

            // when & then: 토큰이 없으므로 401 반환
            StepVerifier.create(authFilter.filter(exchange, mockChain()))
                    .verifyComplete();

            assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }

        @Test
        @DisplayName("/api/v1/orders (비제외 경로)에 토큰 없이 요청 시 401을 반환한다")
        void filter_noToken_ordersPath_returns401() {
            // given: 제외 경로가 아닌 일반 API 경로
            MockServerWebExchange exchange = buildExchangeWithoutAuth("GET", "/api/v1/orders");

            // when
            StepVerifier.create(authFilter.filter(exchange, mockChain()))
                    .verifyComplete();

            // then: 401 반환
            assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }
    }

    // =========================================================================
    // Sad Path — 토큰 오류
    // =========================================================================

    @Nested
    @DisplayName("Authorization 헤더 오류 (Sad Path)")
    class AuthorizationHeaderErrorTest {

        @Test
        @DisplayName("Authorization 헤더 없이 비제외 경로 요청 시 401을 반환한다")
        void filter_noAuthHeader_nonExcludedPath_returns401() {
            // given
            MockServerWebExchange exchange = buildExchangeWithoutAuth("GET", "/api/v1/orders");

            // when
            StepVerifier.create(authFilter.filter(exchange, mockChain()))
                    .verifyComplete();

            // then
            assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
            verify(jwtProvider, never()).validateAndGetClaims(anyString());
        }

        @Test
        @DisplayName("'Bearer ' 접두사 없는 토큰 전송 시 401을 반환한다")
        void filter_tokenWithoutBearerPrefix_returns401() {
            // given: "Bearer " 없이 토큰만 전송
            MockServerWebExchange exchange = buildExchange("GET", "/api/v1/orders", "valid.jwt.token");

            // when
            StepVerifier.create(authFilter.filter(exchange, mockChain()))
                    .verifyComplete();

            // then
            assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
            verify(jwtProvider, never()).validateAndGetClaims(anyString());
        }

        @Test
        @DisplayName("'Bearer'만 있고 토큰 없는 경우 401을 반환한다")
        void filter_bearerWithoutToken_returns401() {
            // given
            MockServerWebExchange exchange = buildExchange("GET", "/api/v1/orders", "Bearer ");

            // when
            StepVerifier.create(authFilter.filter(exchange, mockChain()))
                    .verifyComplete();

            // then
            assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }

        @Test
        @DisplayName("빈 문자열 Authorization 헤더 시 401을 반환한다")
        void filter_emptyAuthorizationHeader_returns401() {
            // given
            MockServerWebExchange exchange = buildExchange("GET", "/api/v1/orders", "");

            // when
            StepVerifier.create(authFilter.filter(exchange, mockChain()))
                    .verifyComplete();

            // then
            assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }
    }

    @Nested
    @DisplayName("JWT 서명/만료 오류 (Sad Path)")
    class JwtValidationErrorTest {

        @Test
        @DisplayName("만료된 JWT로 요청 시 401을 반환한다")
        void filter_expiredJwt_returns401() {
            // given
            given(jwtProvider.validateAndGetClaims("expired.jwt.token"))
                    .willThrow(new ExpiredJwtException(null, null, "JWT expired"));

            MockServerWebExchange exchange = buildExchange("GET", "/api/v1/orders", "Bearer expired.jwt.token");

            // when
            StepVerifier.create(authFilter.filter(exchange, mockChain()))
                    .verifyComplete();

            // then
            assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }

        @Test
        @DisplayName("잘못된 서명의 JWT로 요청 시 401을 반환한다")
        void filter_invalidSignatureJwt_returns401() {
            // given
            given(jwtProvider.validateAndGetClaims("tampered.jwt.token"))
                    .willThrow(new io.jsonwebtoken.security.SignatureException("Invalid signature"));

            MockServerWebExchange exchange = buildExchange("GET", "/api/v1/orders", "Bearer tampered.jwt.token");

            // when
            StepVerifier.create(authFilter.filter(exchange, mockChain()))
                    .verifyComplete();

            // then
            assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }

        @Test
        @DisplayName("완전히 잘못된 형식의 JWT로 요청 시 401을 반환한다")
        void filter_malformedJwt_returns401() {
            // given
            given(jwtProvider.validateAndGetClaims("not.a.valid.jwt"))
                    .willThrow(new io.jsonwebtoken.MalformedJwtException("Malformed JWT"));

            MockServerWebExchange exchange = buildExchange("GET", "/api/v1/orders", "Bearer not.a.valid.jwt");

            // when
            StepVerifier.create(authFilter.filter(exchange, mockChain()))
                    .verifyComplete();

            // then
            assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }

        @Test
        @DisplayName("임의의 JwtException 발생 시 401을 반환한다 — 모든 JWT 오류는 401")
        void filter_anyJwtException_returns401() {
            // given
            given(jwtProvider.validateAndGetClaims("any.bad.token"))
                    .willThrow(new JwtException("Some JWT error") {});

            MockServerWebExchange exchange = buildExchange("GET", "/api/v1/users/me", "Bearer any.bad.token");

            // when
            StepVerifier.create(authFilter.filter(exchange, mockChain()))
                    .verifyComplete();

            // then
            assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        }

        @Test
        @DisplayName("JWT Claims에 role이 없어도 X-User-Id는 주입되어야 한다")
        void filter_jwtWithoutRoleClaim_userIdStillInjected() {
            // given: role 클레임이 없는 토큰
            Claims claimsWithoutRole = mock(Claims.class);
            given(claimsWithoutRole.getSubject()).willReturn("99");
            given(claimsWithoutRole.get("role", String.class)).willReturn(null);
            given(jwtProvider.validateAndGetClaims("no.role.token")).willReturn(claimsWithoutRole);

            MockServerWebExchange exchange = buildExchange("GET", "/api/v1/orders", "Bearer no.role.token");
            GatewayFilterChain chain = ex -> {
                assertThat(ex.getRequest().getHeaders().getFirst("X-User-Id")).isEqualTo("99");
                return Mono.empty();
            };

            // when & then
            StepVerifier.create(authFilter.filter(exchange, chain))
                    .verifyComplete();
        }
    }

    // =========================================================================
    // Filter 설정 확인
    // =========================================================================

    @Nested
    @DisplayName("Filter 설정 값 검증")
    class FilterConfigTest {

        @Test
        @DisplayName("getOrder()는 10을 반환해야 한다 — 설계서 기준 LoggingFilter(0) 이후 실행")
        void filter_getOrder_returns10() {
            assertThat(authFilter.getOrder()).isEqualTo(10);
        }
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private MockServerWebExchange buildExchange(String method, String path, String authHeader) {
        MockServerHttpRequest request = MockServerHttpRequest
                .method(org.springframework.http.HttpMethod.valueOf(method), "http://localhost" + path)
                .header("Authorization", authHeader)
                .build();
        return MockServerWebExchange.from(request);
    }

    private MockServerWebExchange buildExchangeWithoutAuth(String method, String path) {
        MockServerHttpRequest request = MockServerHttpRequest
                .method(org.springframework.http.HttpMethod.valueOf(method), "http://localhost" + path)
                .build();
        return MockServerWebExchange.from(request);
    }

    private GatewayFilterChain mockChain() {
        // 401 응답을 설정하는 chain (filter가 chain을 호출하지 않아야 함)
        return ex -> Mono.empty();
    }

    /**
     * Mockito로 Claims 객체를 모킹한다.
     * JwtProvider.validateAndGetClaims() 반환값을 대체한다.
     */
    private Claims mockClaims(String subject, String role) {
        Claims claims = mock(Claims.class);
        given(claims.getSubject()).willReturn(subject);
        given(claims.get("role", String.class)).willReturn(role);
        return claims;
    }
}
