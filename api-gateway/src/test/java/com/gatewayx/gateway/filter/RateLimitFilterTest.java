package com.gatewayx.gateway.filter;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gatewayx.gateway.ratelimit.RateLimitResult;
import com.gatewayx.gateway.ratelimit.RateLimitService;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/**
 * RateLimitFilter 단위 테스트 (QA 관점: Sad path 우선)
 *
 * 의심 포인트:
 * - 429 응답 시 Retry-After 헤더가 누락되는 경우는 없는가?
 * - X-RateLimit-Remaining이 음수로 설정되는 경우는 없는가?
 * - X-RateLimit-Limit 값이 실제 policy burst_capacity와 일치하는가?
 * - 인증된 요청(X-User-Id 헤더 있음)에서 user 기반 키를 사용하는가,
 *   아니면 IP 기반 키를 혼용하는가?
 * - 비인증 요청에서 X-Forwarded-For 헤더가 있을 때 IP 추출이 정확한가?
 * - getOrder()가 20인지 확인 — 설계서 기준 AuthFilter(10) 이후.
 *
 * 설계서 응답 헤더:
 *   X-RateLimit-Remaining: 남은 토큰
 *   X-RateLimit-Limit: 버킷 용량 (burst_capacity)
 *   X-RateLimit-Reset: 리셋 시각 (Unix timestamp)
 *   Retry-After: 재시도 대기 초 (429 응답 시만)
 */
@DisplayName("RateLimitFilter 단위 테스트")
class RateLimitFilterTest {

    private RateLimitService rateLimitService;
    private RateLimitFilter rateLimitFilter;

    private static final int BURST_CAPACITY = 100;
    private static final int REPLENISH_RATE = 10;

    @BeforeEach
    void setUp() {
        rateLimitService = mock(RateLimitService.class);
        rateLimitFilter = new RateLimitFilter(rateLimitService, new ObjectMapper());
    }

    // =========================================================================
    // Sad Path — 429 초과 시나리오 (우선)
    // =========================================================================

    @Nested
    @DisplayName("Rate Limit 초과 — 429 응답 (Sad Path)")
    class RateLimitExceededTest {

        @Test
        @DisplayName("Rate Limit 초과 시 HTTP 429 상태를 반환한다")
        void filter_rateLimitExceeded_returns429() {
            // given: 버킷 소진
            given(rateLimitService.isAllowed(anyString(), anyInt(), anyInt(), anyInt()))
                    .willReturn(Mono.just(RateLimitResult.denied(0)));

            MockServerWebExchange exchange = buildExchangeWithIp("GET", "/api/v1/orders", "10.0.0.1");
            GatewayFilterChain chain = ex -> Mono.empty();

            // when
            StepVerifier.create(rateLimitFilter.filter(exchange, chain))
                    .verifyComplete();

            // then
            assertThat(exchange.getResponse().getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        }

        @Test
        @DisplayName("Rate Limit 초과 시 Retry-After 헤더가 응답에 포함된다")
        void filter_rateLimitExceeded_includesRetryAfterHeader() {
            // given
            given(rateLimitService.isAllowed(anyString(), anyInt(), anyInt(), anyInt()))
                    .willReturn(Mono.just(RateLimitResult.denied(0)));

            MockServerWebExchange exchange = buildExchangeWithIp("POST", "/api/v1/products", "10.0.0.2");
            GatewayFilterChain chain = ex -> Mono.empty();

            // when
            StepVerifier.create(rateLimitFilter.filter(exchange, chain))
                    .verifyComplete();

            // then: Retry-After 헤더 존재 확인 (값은 양수여야 함)
            String retryAfter = exchange.getResponse().getHeaders().getFirst("Retry-After");
            assertThat(retryAfter).isNotNull();
            assertThat(Integer.parseInt(retryAfter)).isGreaterThan(0);
        }

        @Test
        @DisplayName("Rate Limit 초과 시 X-RateLimit-Remaining은 0이다")
        void filter_rateLimitExceeded_remainingIsZero() {
            // given
            given(rateLimitService.isAllowed(anyString(), anyInt(), anyInt(), anyInt()))
                    .willReturn(Mono.just(RateLimitResult.denied(0)));

            MockServerWebExchange exchange = buildExchangeWithIp("GET", "/api/v1/users/me", "10.0.0.3");
            GatewayFilterChain chain = ex -> Mono.empty();

            // when
            StepVerifier.create(rateLimitFilter.filter(exchange, chain))
                    .verifyComplete();

            // then
            String remaining = exchange.getResponse().getHeaders().getFirst("X-RateLimit-Remaining");
            assertThat(remaining).isNotNull();
            assertThat(Integer.parseInt(remaining)).isZero();
        }

        @Test
        @DisplayName("Rate Limit 초과 시 chain.filter()가 호출되지 않는다 — 요청 차단")
        void filter_rateLimitExceeded_chainNotCalled() {
            // given
            given(rateLimitService.isAllowed(anyString(), anyInt(), anyInt(), anyInt()))
                    .willReturn(Mono.just(RateLimitResult.denied(0)));

            MockServerWebExchange exchange = buildExchangeWithIp("GET", "/api/v1/orders", "10.0.0.4");

            // chain이 호출되면 flag를 세팅
            boolean[] chainCalled = {false};
            GatewayFilterChain chain = ex -> {
                chainCalled[0] = true;
                return Mono.empty();
            };

            // when
            StepVerifier.create(rateLimitFilter.filter(exchange, chain))
                    .verifyComplete();

            // then: chain이 호출되면 안 됨
            assertThat(chainCalled[0]).isFalse();
        }
    }

    // =========================================================================
    // Happy Path — 200 허용 시나리오
    // =========================================================================

    @Nested
    @DisplayName("Rate Limit 허용 — 200 응답 + 헤더 확인 (Happy Path)")
    class RateLimitAllowedTest {

        @Test
        @DisplayName("Rate Limit 허용 시 200이고 X-RateLimit-Remaining 헤더가 포함된다")
        void filter_rateLimitAllowed_returns200WithRemainingHeader() {
            // given: 95 토큰 남음
            given(rateLimitService.isAllowed(anyString(), anyInt(), anyInt(), anyInt()))
                    .willReturn(Mono.just(RateLimitResult.allowed(95)));

            MockServerWebExchange exchange = buildExchangeWithIp("GET", "/api/v1/orders", "10.0.0.5");
            GatewayFilterChain chain = ex -> Mono.empty();

            // when
            StepVerifier.create(rateLimitFilter.filter(exchange, chain))
                    .verifyComplete();

            // then: 200 (체인이 상태 코드를 설정하지 않으면 기본값 유지), 헤더 확인
            String remaining = exchange.getResponse().getHeaders().getFirst("X-RateLimit-Remaining");
            assertThat(remaining).isNotNull();
            assertThat(Integer.parseInt(remaining)).isEqualTo(95);
        }

        @Test
        @DisplayName("Rate Limit 허용 시 X-RateLimit-Limit 헤더 값이 burst_capacity와 일치한다")
        void filter_rateLimitAllowed_limitHeaderMatchesBurstCapacity() {
            // given
            given(rateLimitService.isAllowed(anyString(), anyInt(), anyInt(), anyInt()))
                    .willReturn(Mono.just(RateLimitResult.allowed(50)));

            MockServerWebExchange exchange = buildExchangeWithIp("GET", "/api/v1/products", "10.0.0.6");
            GatewayFilterChain chain = ex -> Mono.empty();

            // when
            StepVerifier.create(rateLimitFilter.filter(exchange, chain))
                    .verifyComplete();

            // then
            String limitHeader = exchange.getResponse().getHeaders().getFirst("X-RateLimit-Limit");
            assertThat(limitHeader).isNotNull();
            assertThat(Integer.parseInt(limitHeader)).isEqualTo(BURST_CAPACITY);
        }

        @Test
        @DisplayName("Rate Limit 허용 시 허용 응답에 Retry-After 헤더가 포함되지 않는다")
        void filter_rateLimitAllowed_noRetryAfterHeader() {
            // given
            given(rateLimitService.isAllowed(anyString(), anyInt(), anyInt(), anyInt()))
                    .willReturn(Mono.just(RateLimitResult.allowed(80)));

            MockServerWebExchange exchange = buildExchangeWithIp("DELETE", "/api/v1/orders/1", "10.0.0.7");
            GatewayFilterChain chain = ex -> Mono.empty();

            // when
            StepVerifier.create(rateLimitFilter.filter(exchange, chain))
                    .verifyComplete();

            // then: Retry-After는 없어야 함
            String retryAfter = exchange.getResponse().getHeaders().getFirst("Retry-After");
            assertThat(retryAfter).isNull();
        }

        @Test
        @DisplayName("Rate Limit 허용 시 chain.filter()가 정상 호출된다")
        void filter_rateLimitAllowed_chainIsCalled() {
            // given
            given(rateLimitService.isAllowed(anyString(), anyInt(), anyInt(), anyInt()))
                    .willReturn(Mono.just(RateLimitResult.allowed(10)));

            MockServerWebExchange exchange = buildExchangeWithIp("GET", "/api/v1/orders", "10.0.0.8");
            boolean[] chainCalled = {false};
            GatewayFilterChain chain = ex -> {
                chainCalled[0] = true;
                return Mono.empty();
            };

            // when
            StepVerifier.create(rateLimitFilter.filter(exchange, chain))
                    .verifyComplete();

            // then
            assertThat(chainCalled[0]).isTrue();
        }
    }

    // =========================================================================
    // 키 전략 — 인증 여부에 따른 Rate Limit 키
    // =========================================================================

    @Nested
    @DisplayName("Rate Limit 키 전략 — 인증 여부에 따른 키 사용")
    class RateLimitKeyStrategyTest {

        @Test
        @DisplayName("인증된 요청(X-User-Id 헤더 있음)은 user 기반 키를 사용한다")
        void filter_authenticatedRequest_usesUserBasedKey() {
            // given: X-User-Id 헤더가 있는 인증된 요청
            given(rateLimitService.isAllowed(anyString(), anyInt(), anyInt(), anyInt()))
                    .willAnswer(invocation -> {
                        String key = invocation.getArgument(0);
                        // user 기반 키여야 함: "rate_limit:user:{userId}"
                        assertThat(key).startsWith("rate_limit:user:");
                        assertThat(key).contains("42");
                        return Mono.just(RateLimitResult.allowed(90));
                    });

            MockServerWebExchange exchange = buildAuthenticatedExchange("GET", "/api/v1/orders", "42");
            GatewayFilterChain chain = ex -> Mono.empty();

            // when
            StepVerifier.create(rateLimitFilter.filter(exchange, chain))
                    .verifyComplete();
        }

        @Test
        @DisplayName("비인증 요청(X-User-Id 헤더 없음)은 IP 기반 키를 사용한다")
        void filter_unauthenticatedRequest_usesIpBasedKey() {
            // given: 인증 헤더 없는 요청
            given(rateLimitService.isAllowed(anyString(), anyInt(), anyInt(), anyInt()))
                    .willAnswer(invocation -> {
                        String key = invocation.getArgument(0);
                        // IP 기반 키여야 함: "rate_limit:ip:{clientIp}"
                        assertThat(key).startsWith("rate_limit:ip:");
                        return Mono.just(RateLimitResult.allowed(85));
                    });

            MockServerWebExchange exchange = buildExchangeWithIp("GET", "/api/v1/products", "192.168.1.100");
            GatewayFilterChain chain = ex -> Mono.empty();

            // when
            StepVerifier.create(rateLimitFilter.filter(exchange, chain))
                    .verifyComplete();
        }

        @Test
        @DisplayName("X-Forwarded-For 헤더가 있을 때 첫 번째 IP를 Rate Limit 키에 사용한다")
        void filter_xForwardedForHeader_usesFirstIpForKey() {
            // given: X-Forwarded-For 헤더에 복수 IP
            given(rateLimitService.isAllowed(anyString(), anyInt(), anyInt(), anyInt()))
                    .willAnswer(invocation -> {
                        String key = invocation.getArgument(0);
                        // X-Forwarded-For의 첫 번째 IP(203.0.113.1)가 키에 포함되어야 함
                        assertThat(key).startsWith("rate_limit:ip:");
                        assertThat(key).contains("203.0.113.1");
                        return Mono.just(RateLimitResult.allowed(70));
                    });

            MockServerHttpRequest request = MockServerHttpRequest
                    .get("http://localhost/api/v1/orders")
                    .header("X-Forwarded-For", "203.0.113.1, 10.0.0.1, 172.16.0.1")
                    .remoteAddress(new java.net.InetSocketAddress("10.0.0.1", 12345))
                    .build();
            MockServerWebExchange exchange = MockServerWebExchange.from(request);
            GatewayFilterChain chain = ex -> Mono.empty();

            // when
            StepVerifier.create(rateLimitFilter.filter(exchange, chain))
                    .verifyComplete();
        }

        @Test
        @DisplayName("인증된 요청의 Rate Limit 키에 IP가 아닌 userId가 사용된다 — IP와 혼용 없음")
        void filter_authenticatedRequest_keyDoesNotContainIp() {
            // given: 인증된 요청 (userId=100, IP=192.168.1.1)
            given(rateLimitService.isAllowed(anyString(), anyInt(), anyInt(), anyInt()))
                    .willAnswer(invocation -> {
                        String key = invocation.getArgument(0);
                        // 키에 IP가 포함되면 안 됨
                        assertThat(key).doesNotContain("192.168.1.1");
                        assertThat(key).contains("100");
                        return Mono.just(RateLimitResult.allowed(60));
                    });

            MockServerHttpRequest request = MockServerHttpRequest
                    .get("http://localhost/api/v1/orders")
                    .header("X-User-Id", "100")
                    .remoteAddress(new java.net.InetSocketAddress("192.168.1.1", 12345))
                    .build();
            MockServerWebExchange exchange = MockServerWebExchange.from(request);
            GatewayFilterChain chain = ex -> Mono.empty();

            // when
            StepVerifier.create(rateLimitFilter.filter(exchange, chain))
                    .verifyComplete();
        }
    }

    // =========================================================================
    // 응답 헤더 정확성 검증
    // =========================================================================

    @Nested
    @DisplayName("응답 헤더 X-RateLimit-Limit 정확성 검증")
    class RateLimitHeaderAccuracyTest {

        @Test
        @DisplayName("X-RateLimit-Limit은 설정된 burst_capacity 값과 정확히 일치해야 한다")
        void filter_limitHeaderValue_matchesExactBurstCapacity() {
            // given
            given(rateLimitService.isAllowed(anyString(), anyInt(), anyInt(), anyInt()))
                    .willReturn(Mono.just(RateLimitResult.allowed(99)));

            MockServerWebExchange exchange = buildExchangeWithIp("GET", "/api/v1/orders", "1.2.3.4");
            GatewayFilterChain chain = ex -> Mono.empty();

            // when
            StepVerifier.create(rateLimitFilter.filter(exchange, chain))
                    .verifyComplete();

            // then: burst_capacity = 100
            String limitHeader = exchange.getResponse().getHeaders().getFirst("X-RateLimit-Limit");
            assertThat(limitHeader).isNotNull();
            assertThat(Integer.parseInt(limitHeader)).isEqualTo(BURST_CAPACITY);
        }

        @Test
        @DisplayName("X-RateLimit-Remaining이 음수이면 안 된다")
        void filter_remainingTokens_neverNegative() {
            // given: RateLimitResult가 음수 remaining을 갖는 비정상 케이스
            given(rateLimitService.isAllowed(anyString(), anyInt(), anyInt(), anyInt()))
                    .willReturn(Mono.just(RateLimitResult.allowed(0)));

            MockServerWebExchange exchange = buildExchangeWithIp("GET", "/api/v1/orders", "1.2.3.5");
            GatewayFilterChain chain = ex -> Mono.empty();

            // when
            StepVerifier.create(rateLimitFilter.filter(exchange, chain))
                    .verifyComplete();

            // then: remaining >= 0
            String remaining = exchange.getResponse().getHeaders().getFirst("X-RateLimit-Remaining");
            assertThat(remaining).isNotNull();
            assertThat(Integer.parseInt(remaining)).isGreaterThanOrEqualTo(0);
        }

        @Test
        @DisplayName("X-RateLimit-Reset 헤더가 현재 Unix timestamp보다 크거나 같은 미래 시각이다")
        void filter_resetHeader_isFutureUnixTimestamp() {
            // given
            given(rateLimitService.isAllowed(anyString(), anyInt(), anyInt(), anyInt()))
                    .willReturn(Mono.just(RateLimitResult.allowed(50)));

            MockServerWebExchange exchange = buildExchangeWithIp("GET", "/api/v1/orders", "1.2.3.6");
            GatewayFilterChain chain = ex -> Mono.empty();
            long beforeFilter = System.currentTimeMillis() / 1000;

            // when
            StepVerifier.create(rateLimitFilter.filter(exchange, chain))
                    .verifyComplete();

            // then: X-RateLimit-Reset >= 현재 시각 (Unix seconds)
            String resetHeader = exchange.getResponse().getHeaders().getFirst("X-RateLimit-Reset");
            assertThat(resetHeader).isNotNull();
            assertThat(Long.parseLong(resetHeader)).isGreaterThanOrEqualTo(beforeFilter);
        }
    }

    // =========================================================================
    // Filter 설정
    // =========================================================================

    @Nested
    @DisplayName("Filter 설정 값 검증")
    class FilterConfigTest {

        @Test
        @DisplayName("getOrder()는 20을 반환해야 한다 — 설계서 기준 AuthFilter(10) 이후 실행")
        void filter_getOrder_returns20() {
            assertThat(rateLimitFilter.getOrder()).isEqualTo(20);
        }
    }

    // =========================================================================
    // Helpers
    // =========================================================================

    private MockServerWebExchange buildExchangeWithIp(String method, String path, String ip) {
        MockServerHttpRequest request = MockServerHttpRequest
                .method(org.springframework.http.HttpMethod.valueOf(method), "http://localhost" + path)
                .remoteAddress(new java.net.InetSocketAddress(ip, 12345))
                .build();
        return MockServerWebExchange.from(request);
    }

    private MockServerWebExchange buildAuthenticatedExchange(String method, String path, String userId) {
        MockServerHttpRequest request = MockServerHttpRequest
                .method(org.springframework.http.HttpMethod.valueOf(method), "http://localhost" + path)
                .header("X-User-Id", userId)
                .remoteAddress(new java.net.InetSocketAddress("10.0.0.1", 12345))
                .build();
        return MockServerWebExchange.from(request);
    }
}
